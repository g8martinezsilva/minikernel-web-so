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
        switch (m.type) {
            case "PROC_CREATE": create(m); break;
            case "MEM_ALLOC_REPLY": memReply(m); break;
            case "PROC_KILL": kill(m); break;
            case "PROC_EXIT": finish(pcb(m.getInt("pid", -1)), "Finalizo su rafaga"); break;
            case "PROC_IO": ioBlock(m); break;
            case "PROC_BLOCK": manualBlock(m); break;
            case "PROC_WAKE": manualWake(m); break;
            case "IPC_SEND": ipcSend(m); break;
            case "IPC_RECV": ipcRecv(m); break;
            case "SEM_CREATE": semCreate(m); break;
            case "SEM_WAIT": semWait(m); break;
            case "SEM_SIGNAL": semSignal(m); break;
            case "BANKER_CONFIG": bankerConfig(m); break;
            case "BANKER_REGISTER": bankerRegister(m); break;
            case "BANKER_REQUEST": bankerRequest(m); break;
            case "BANKER_RELEASE": bankerRelease(m); break;
            case "PROC_STATE": reply(m, state()); break;
            default: log("Mensaje no soportado: " + m.type);
        }
    }

    private PCB pcb(int pid) { return pcbTable.get(pid); }
    private PCB live(int pid) { PCB p = pcb(pid); return p == null || p.state == PCB.State.TERMINADO ? null : p; }
    private void fail(IPCMessage m, String why) { reply(m, map("ok", false, "error", why)); }

    private void create(IPCMessage m) {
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
        pcbTable.put(pid, p);
        pendingCreate.put(pid, m);
        log("Crea PID " + pid + " (" + p.name + "), solicita " + mem + " KB");
        send("MemoryServer", "MEM_ALLOC", map("pid", pid, "size", mem));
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
