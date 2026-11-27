package edu.udistrital.minikernel.process;

import edu.udistrital.minikernel.kernel.IPCMessage;
import edu.udistrital.minikernel.kernel.PCB;
import edu.udistrital.minikernel.kernel.Server;
import static edu.udistrital.minikernel.kernel.IPCMessage.map;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Servidor de Procesos: tabla de PCB, IPC entre procesos, semaforos y Banquero. */
public class ProcessServer extends Server {
    private final Map<Integer, PCB> pcbTable = new LinkedHashMap<>();
    private final Map<Integer, IPCMessage> pendingCreate = new HashMap<>();
    private final Map<Integer, Deque<String>> mailboxes = new HashMap<>();
    private final Map<String, Semaphore> semaphores = new LinkedHashMap<>();
    private final BankerAlgorithm banker = new BankerAlgorithm();
    private static final int MAX_PROCESOS = 20;
    private int nextPid = 1;

    public ProcessServer() { super("ProcessServer"); }

    @Override
    public void handle(IPCMessage m) {
        if (forwarded.containsKey(m.corr) && m.type.endsWith("_REPLY")) { relay(m); return; }
        switch (m.type) {
            case "PROC_CREATE": guard(m, "PROC", "create", null, null, r -> create(m, r.getStr("user", "?"))); break;
            case "MEM_ALLOC_REPLY": memReply(m); break;
            case "PROC_KILL": ownerGuard(m, "kill", () -> kill(m)); break;
            case "PROC_EXIT": finish(pcb(m.getInt("pid", -1)), "Finalizo su rafaga"); break;
            case "PROC_IO": ioBlock(m); break;
            case "PROC_BLOCK": ownerGuard(m, "block", () -> manualBlock(m)); break;
            case "PROC_WAKE": ownerGuard(m, "wake", () -> manualWake(m)); break;
            case "IPC_SEND": syncGuard(m, () -> ipcSend(m)); break;
            case "IPC_RECV": syncGuard(m, () -> ipcRecv(m)); break;
            case "SEM_CREATE": syncGuard(m, () -> semCreate(m)); break;
            case "SEM_WAIT": syncGuard(m, () -> semWait(m)); break;
            case "SEM_SIGNAL": syncGuard(m, () -> semSignal(m)); break;
            case "BANKER_CONFIG": syncGuard(m, () -> bankerConfig(m)); break;
            case "BANKER_REGISTER": syncGuard(m, () -> bankerRegister(m)); break;
            case "BANKER_REQUEST": syncGuard(m, () -> bankerRequest(m)); break;
            case "BANKER_RELEASE": syncGuard(m, () -> bankerRelease(m)); break;
            case "PROC_DMA": dma(m); break;
            case "PROC_NET_BIND": net(m, "NET_BIND"); break;
            case "PROC_NET_SEND": net(m, "NET_SEND"); break;
            case "PROC_NET_RECV": net(m, "NET_RECV"); break;
            case "IO_DONE": ioDone(m); break;
            case "PROC_STATE": reply(m, state()); break;
            default: log("Mensaje no soportado: " + m.type);
        }
    }

    // ---- Seguridad y pasarela hacia E/S -----------------------------------------------
    private void syncGuard(IPCMessage m, Runnable r) { guard(m, "PROC", "sync", null, null, x -> r.run()); }

    private void ownerGuard(IPCMessage m, String op, Runnable r) {
        PCB p = live(m.getInt("pid", -1));
        if (p == null) { fail(m, "PID inexistente o ya terminado"); return; }
        guard(m, "PROC", op, p.owner, null, x -> r.run());
    }

    private static final class Fwd {
        final IPCMessage orig; final java.util.function.Consumer<IPCMessage> hook;
        Fwd(IPCMessage orig, java.util.function.Consumer<IPCMessage> hook) { this.orig = orig; this.hook = hook; }
    }
    private final Map<Long, Fwd> forwarded = new HashMap<>();

    private void forward(IPCMessage orig, String to, String type, Map<String, Object> payload, java.util.function.Consumer<IPCMessage> hook) {
        IPCMessage fm = new IPCMessage(name, to, type, payload);
        kernel.send(fm);
        forwarded.put(fm.id, new Fwd(orig, hook));
    }

    private void relay(IPCMessage r) {
        Fwd f = forwarded.remove(r.corr);
        if (f.hook != null) f.hook.accept(r);
        reply(f.orig, r.payload);
    }

    private void dma(IPCMessage m) {
        PCB p = live(m.getInt("pid", -1));
        int size = m.getInt("size", 0), off = m.getInt("offset", 0);
        if (p == null || p.memBase < 0) { fail(m, "PID inexistente, terminado o sin memoria"); return; }
        if (p.state == PCB.State.BLOQUEADO) { fail(m, "El proceso ya esta bloqueado"); return; }
        if (size < 1 || off < 0) { fail(m, "Tamano y desplazamiento invalidos"); return; }
        if (off + size > p.memLimit) {
            audit("MEM_VIOLACION", "DMA PID " + p.pid + " " + size + " KB en +" + off + " excede su region de " + p.memLimit + " KB", "DENEGADO");
            reply(m, map("ok", false, "violation", true, "error", "Violacion de memoria: la transferencia excede la region del proceso (" + p.memLimit + " KB)"));
            return;
        }
        forward(m, "IOServer", "IO_DMA", map("pid", p.pid, "device", m.getStr("device", "DISCO"), "addr", p.memBase + off, "size", size),
                r -> { if (Boolean.TRUE.equals(r.payload.get("ok")) && live(p.pid) != null) block(p, "DMA"); });
    }

    private void net(IPCMessage m, String type) {
        PCB p = live(m.getInt("pid", -1));
        if (p == null) { fail(m, "PID inexistente o terminado"); return; }
        forward(m, "IOServer", type, new LinkedHashMap<>(m.payload), null);
    }

    private void ioDone(IPCMessage m) {
        PCB p = pcb(m.getInt("pid", -1));
        if (p != null && p.state == PCB.State.BLOQUEADO && "DMA".equals(p.blockedOn)) {
            log("PID " + p.pid + " desbloqueado por interrupcion de " + m.getStr("device", "E/S"));
            makeReady(p);
        }
    }

    private PCB pcb(int pid) { return pcbTable.get(pid); }
    private PCB live(int pid) { PCB p = pcb(pid); return p == null || p.state == PCB.State.TERMINADO ? null : p; }
    private void fail(IPCMessage m, String why) { reply(m, map("ok", false, "error", why)); }

    private void create(IPCMessage m, String user) {
        int burst = m.getInt("burst", 0), prio = m.getInt("priority", 5), mem = m.getInt("memory", 0);
        int ioAt = m.getInt("ioAt", 0), ioTicks = m.getInt("ioTicks", 0);
        if (burst < 1 || burst > 500) { fail(m, "La rafaga debe estar entre 1 y 500 ticks"); return; }
        if (mem < 1) { fail(m, "La memoria solicitada debe ser mayor que 0"); return; }
        if (prio < 0 || prio > 9) { fail(m, "La prioridad debe estar entre 0 (alta) y 9 (baja)"); return; }
        if (ioAt < 0 || ioAt >= burst || ioTicks < 0 || (ioAt > 0 && ioTicks < 1)) {
            fail(m, "E/S invalida: ioAt debe ser menor que la rafaga y ioTicks >= 1"); return;
        }
        int alive = 0;
        for (PCB q : pcbTable.values()) if (q.state != PCB.State.TERMINADO) alive++;
        if (alive >= MAX_PROCESOS) { fail(m, "Maximo " + MAX_PROCESOS + " procesos simultaneos (RF-01)"); return; }
        int pid = nextPid++;
        String name = m.getStr("name", "").trim();
        PCB p = new PCB(pid, name.isEmpty() ? "app" + pid : name, burst, prio, mem, ioAt, ioTicks, kernel.clock());
        p.owner = user;
        pcbTable.put(pid, p);
        pendingCreate.put(pid, m);
        log("Crea PID " + pid + " (" + p.name + "), solicita " + mem + " KB");
        send("MemoryServer", "MEM_ALLOC", map("pid", pid, "size", mem, "owner", user));
    }

    private void memReply(IPCMessage r) {
        int pid = r.getInt("pid", -1);
        PCB p = pcb(pid);
        IPCMessage orig = pendingCreate.remove(pid);
        if (p == null || orig == null) return;
        if (Boolean.TRUE.equals(r.payload.get("ok"))) {
            p.memBase = r.getInt("base", -1); p.memLimit = r.getInt("limit", 0);
            reply(orig, map("ok", true, "pid", pid));
            makeReady(p);
        } else {
            p.state = PCB.State.TERMINADO; p.endReason = r.getStr("error", "Sin memoria"); p.finish = kernel.clock();
            reply(orig, map("ok", false, "pid", pid, "error", p.endReason));
        }
    }

    private void makeReady(PCB p) {
        p.state = PCB.State.LISTO; p.blockedOn = null;
        send("KERNEL", "SCHED_ENQUEUE", map("pcb", p));
    }

    private void block(PCB p, String why) {
        send("KERNEL", "SCHED_REMOVE", map("pid", p.pid));
        p.state = PCB.State.BLOQUEADO; p.blockedOn = why;
    }

    private void finish(PCB p, String reason) {
        if (p == null || p.state == PCB.State.TERMINADO) return;
        p.state = PCB.State.TERMINADO; p.endReason = reason; p.blockedOn = null;
        if (p.finish < 0) p.finish = kernel.clock();
        mailboxes.remove(p.pid);
        for (Semaphore s : semaphores.values()) s.waiting.remove(p);
        banker.release(p.pid);
        send("MemoryServer", "MEM_FREE", map("pid", p.pid));
        send("IOServer", "IO_CLOSE", map("pid", p.pid));
        log("PID " + p.pid + " terminado: " + reason);
    }

    private void kill(IPCMessage m) {
        PCB p = live(m.getInt("pid", -1));
        if (p == null) { fail(m, "PID inexistente o ya terminado"); return; }
        send("KERNEL", "SCHED_REMOVE", map("pid", p.pid));
        finish(p, "Terminado manualmente");
        reply(m, map("ok", true));
    }

    private void ioBlock(IPCMessage m) {
        PCB p = pcb(m.getInt("pid", -1));
        if (p == null) return;
        p.state = PCB.State.BLOQUEADO; p.blockedOn = "E/S"; p.ioRemaining = m.getInt("ticks", 1);
        log("PID " + p.pid + " se bloquea por E/S (" + p.ioRemaining + " ticks)");
    }

    @Override
    public void onTick(long clock) {
        for (PCB p : new ArrayList<>(pcbTable.values())) {
            if (p.state == PCB.State.BLOQUEADO && "E/S".equals(p.blockedOn) && --p.ioRemaining <= 0) {
                log("PID " + p.pid + " completa E/S");
                makeReady(p);
            }
        }
    }

    private void manualBlock(IPCMessage m) {
        PCB p = live(m.getInt("pid", -1));
        if (p == null || p.state == PCB.State.BLOQUEADO || p.state == PCB.State.NUEVO) { fail(m, "No se puede bloquear ese PID"); return; }
        block(p, "manual");
        reply(m, map("ok", true));
    }

    private void manualWake(IPCMessage m) {
        PCB p = live(m.getInt("pid", -1));
        if (p == null || p.state != PCB.State.BLOQUEADO) { fail(m, "El PID no esta bloqueado"); return; }
        for (Semaphore s : semaphores.values()) s.waiting.remove(p);
        makeReady(p);
        reply(m, map("ok", true));
    }

    // ---- IPC entre procesos -------------------------------------------------
    private void ipcSend(IPCMessage m) {
        PCB src = live(m.getInt("pid", -1)), dst = live(m.getInt("dst", -1));
        if (src == null || dst == null) { fail(m, "Emisor o destino inexistente/terminado"); return; }
        mailboxes.computeIfAbsent(dst.pid, k -> new ArrayDeque<>()).add("PID " + src.pid + ": " + m.getStr("data", ""));
        log("PID " + src.pid + " envia mensaje a PID " + dst.pid);
        if (dst.state == PCB.State.BLOQUEADO && "IPC".equals(dst.blockedOn)) makeReady(dst);
        reply(m, map("ok", true));
    }

    private void ipcRecv(IPCMessage m) {
        PCB p = live(m.getInt("pid", -1));
        if (p == null) { fail(m, "PID inexistente o terminado"); return; }
        Deque<String> box = mailboxes.get(p.pid);
        if (box != null && !box.isEmpty()) { reply(m, map("ok", true, "blocked", false, "data", box.poll())); return; }
        if (p.state == PCB.State.BLOQUEADO) { fail(m, "El PID ya esta bloqueado"); return; }
        block(p, "IPC");
        reply(m, map("ok", true, "blocked", true));
    }

    // ---- Semaforos -----------------------------------------------------------
    private void semCreate(IPCMessage m) {
        String n = m.getStr("name", "").trim();
        int v = m.getInt("value", 1);
        if (n.isEmpty() || v < 0) { fail(m, "Nombre vacio o valor negativo"); return; }
        if (semaphores.containsKey(n)) { fail(m, "El semaforo ya existe"); return; }
        semaphores.put(n, new Semaphore(n, v));
        reply(m, map("ok", true));
    }

    private void semWait(IPCMessage m) {
        PCB p = live(m.getInt("pid", -1));
        Semaphore s = semaphores.get(m.getStr("name", ""));
        if (p == null || s == null) { fail(m, "PID o semaforo inexistente"); return; }
        if (p.state == PCB.State.BLOQUEADO) { fail(m, "El PID ya esta bloqueado"); return; }
        if (--s.value < 0) {
            s.waiting.add(p);
            block(p, "SEM:" + s.name);
            reply(m, map("ok", true, "blocked", true));
        } else reply(m, map("ok", true, "blocked", false));
    }

    private void semSignal(IPCMessage m) {
        Semaphore s = semaphores.get(m.getStr("name", ""));
        if (s == null) { fail(m, "Semaforo inexistente"); return; }
        s.value++;
        Integer woken = null;
        if (s.value <= 0 && !s.waiting.isEmpty()) {
            PCB p = s.waiting.poll();
            woken = p.pid;
            makeReady(p);
        }
        reply(m, map("ok", true, "woken", woken));
    }

    // ---- Banquero --------------------------------------------------------------
    private int[] ints(String csv) {
        String[] t = csv.trim().split("[,\\s]+");
        int[] r = new int[t.length];
        for (int i = 0; i < t.length; i++) r[i] = Integer.parseInt(t[i]);
        return r;
    }

    private void bankerConfig(IPCMessage m) {
        try {
            int[] r = ints(m.getStr("available", ""));
            for (int v : r) if (v < 0) throw new NumberFormatException("negativo");
            banker.configure(r);
            reply(m, map("ok", true));
        } catch (NumberFormatException e) { fail(m, "Use enteros separados por coma, p. ej. 10,5,7"); }
    }

    private void bankerRegister(IPCMessage m) {
        PCB p = live(m.getInt("pid", -1));
        if (p == null) { fail(m, "PID inexistente o terminado"); return; }
        if (banker.types() == 0) { fail(m, "Configure primero los recursos"); return; }
        try {
            String err = banker.register(p.pid, ints(m.getStr("max", "")));
            if (err != null) fail(m, err); else reply(m, map("ok", true));
        } catch (NumberFormatException e) { fail(m, "Max invalido"); }
    }

    private void bankerRequest(IPCMessage m) {
        try {
            int pid = m.getInt("pid", -1);
            String err = banker.request(pid, ints(m.getStr("req", "")));
            log("Banquero PID " + pid + ": " + (err == null ? "concedido" : "denegado - " + err));
            reply(m, map("ok", err == null, "granted", err == null, "error", err));
        } catch (NumberFormatException e) { fail(m, "Solicitud invalida"); }
    }

    private void bankerRelease(IPCMessage m) {
        banker.release(m.getInt("pid", -1));
        reply(m, map("ok", true));
    }

    public Map<String, Object> state() {
        Map<String, Object> s = new LinkedHashMap<>();
        List<Map<String, Object>> list = new ArrayList<>();
        List<Object> blocked = new ArrayList<>();
        double wait = 0, turn = 0; int done = 0;
        for (PCB p : pcbTable.values()) {
            list.add(p.toMap());
            if (p.state == PCB.State.BLOQUEADO) blocked.add(map("pid", p.pid, "on", p.blockedOn));
            if (p.state == PCB.State.TERMINADO && p.endReason != null && p.endReason.startsWith("Finalizo")) {
                wait += p.waitTicks; turn += p.finish - p.arrival; done++;
            }
        }
        s.put("pcbs", list); s.put("blocked", blocked);
        s.put("avgWait", done == 0 ? null : Math.round(wait / done * 100) / 100.0);
        s.put("avgTurnaround", done == 0 ? null : Math.round(turn / done * 100) / 100.0);
        s.put("completed", done);
        Map<String, Object> mb = new LinkedHashMap<>();
        for (Map.Entry<Integer, Deque<String>> e : mailboxes.entrySet()) mb.put(String.valueOf(e.getKey()), new ArrayList<>(e.getValue()));
        s.put("mailboxes", mb);
        List<Object> sems = new ArrayList<>();
        for (Semaphore sm : semaphores.values()) {
            List<Integer> w = new ArrayList<>();
            for (PCB p : sm.waiting) w.add(p.pid);
            sems.add(map("name", sm.name, "value", sm.value, "waiting", w));
        }
        s.put("semaphores", sems);
        s.put("banker", banker.state());
        return s;
    }
}
