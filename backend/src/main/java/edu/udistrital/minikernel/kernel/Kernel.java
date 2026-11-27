package edu.udistrital.minikernel.kernel;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Microkernel: reloj, planificacion basica, ruteo de IPC e interrupciones. Nada mas. */
public final class Kernel {
    private long clock;
    private long seq;
    private final Map<String, Server> servers = new LinkedHashMap<>();
    private final Deque<IPCMessage> kernelInbox = new ArrayDeque<>();
    private final Map<Long, IPCMessage> replies = new HashMap<>();
    private final Deque<Map<String, Object>> ipcLog = new ArrayDeque<>();
    private final Deque<String> eventLog = new ArrayDeque<>();
    private final Scheduler scheduler = new Scheduler(this);
    private final InterruptController irq = new InterruptController();
    private final Map<Integer, String> irqNames = new LinkedHashMap<>();
    private final Map<Integer, Integer> irqCount = new HashMap<>();
    private IPCMessage currentIrq;

    public Kernel() {
        irq.register(InterruptController.IRQ_TIMER, this::onTimer);
        irqNames.put(InterruptController.IRQ_TIMER, "TEMPORIZADOR");
        irqNames.put(11, "RED"); irqNames.put(14, "DISCO");
        irq.register(11, this::onDeviceIrq);
        irq.register(14, this::onDeviceIrq);
    }

    public void register(Server s) { s.attach(this); servers.put(s.name(), s); }
    public long clock() { return clock; }
    public Scheduler scheduler() { return scheduler; }

    public void log(String who, String text) {
        eventLog.add("[t=" + clock + "] " + who + ": " + text);
        while (eventLog.size() > 200) eventLog.poll();
    }

    /** Punto unico de envio de mensajes. */
    public void send(IPCMessage m) {
        m.id = ++seq; m.tick = clock;
        if (!m.type.contains("_STATE")) {   // las consultas de la UI para pintar no se muestran
            ipcLog.add(m.summary());
            while (ipcLog.size() > 80) ipcLog.poll();
        }
        route(m);
    }

    private void route(IPCMessage m) {
        if (m.receiver.equals("KERNEL")) kernelInbox.add(m);
        else if (m.receiver.equals("UI")) replies.put(m.corr, m);
        else {
            Server s = servers.get(m.receiver);
            if (s == null) log("Kernel", "Receptor desconocido: " + m.receiver);
            else s.deliver(m);
        }
    }

    /** Entrega mensajes hasta que no quede ninguno pendiente. */
    public void pump() {
        for (int guard = 0; guard < 100000; guard++) {
            boolean any = false;
            IPCMessage k;
            while ((k = kernelInbox.poll()) != null) { handleKernel(k); any = true; }
            for (Server s : servers.values()) if (s.hasPending()) { s.processAll(); any = true; }
            if (!any) return;
        }
        throw new IllegalStateException("IPC no converge (posible bucle de mensajes)");
    }

    /** Envia un mensaje desde la UI y devuelve la respuesta del servidor. */
    public IPCMessage request(String to, String type, Map<String, Object> payload) {
        IPCMessage m = new IPCMessage("UI", to, type, payload);
        send(m);
        pump();
        return replies.remove(m.id);
    }

    private void handleKernel(IPCMessage m) {
        switch (m.type) {
            case "SCHED_ENQUEUE": scheduler.enqueue((PCB) m.payload.get("pcb")); break;
            case "SCHED_REMOVE": scheduler.remove(m.getInt("pid", -1)); break;
            case "SCHED_CONFIG":
                scheduler.configure(Scheduler.Algorithm.valueOf(m.getStr("algorithm", "RR")),
                        m.getInt("quantum", 4), m.getInt("ctx", 1));
                log("Kernel", "Planificador: " + m.getStr("algorithm", "RR"));
                break;
            case "IRQ":   // un controlador de dispositivo levanta una interrupcion
                currentIrq = m;
                irq.raise(m.getInt("irq", -1));
                irq.dispatch();
                currentIrq = null;
                break;
            default: log("Kernel", "Mensaje no soportado: " + m.type);
        }
    }

    /** Manejador de interrupciones de dispositivo: registra la IRQ y avisa al proceso que esperaba (IO_DONE). */
    private void onDeviceIrq() {
        if (currentIrq == null) return;
        int n = currentIrq.getInt("irq", -1), pid = currentIrq.getInt("pid", 0);
        irqCount.merge(n, 1, Integer::sum);
        log("Kernel", "IRQ " + n + " (" + irqNames.getOrDefault(n, "?") + ") atendida" + (pid > 0 ? " para PID " + pid : ""));
        if (pid > 0) send(new IPCMessage("KERNEL", "ProcessServer", "IO_DONE", IPCMessage.map("pid", pid, "device", irqNames.getOrDefault(n, "E/S"))));
    }

    /** Vector de interrupciones con el numero de veces atendida cada una. */
    public List<Map<String, Object>> irqTable() {
        List<Map<String, Object>> l = new ArrayList<>();
        for (Map.Entry<Integer, String> e : irqNames.entrySet())
            l.add(IPCMessage.map("irq", e.getKey(), "device", e.getValue(), "count", irqCount.getOrDefault(e.getKey(), 0)));
        return l;
    }

    private void onTimer() {
        irqCount.merge(InterruptController.IRQ_TIMER, 1, Integer::sum);
        for (Server s : servers.values()) s.onTick(clock);
        pump();
        scheduler.step(clock);
        pump();
    }

    /** Avanza el reloj un tick: la interrupcion de temporizador dispara el planificador. */
    public void tick() {
        clock++;
        irq.raise(InterruptController.IRQ_TIMER);
        irq.dispatch();
    }

    public void reset() {
        clock = 0; seq = 0; kernelInbox.clear(); replies.clear(); ipcLog.clear(); eventLog.clear(); scheduler.reset();
    }

    public List<Map<String, Object>> ipcLog() { return new ArrayList<>(ipcLog); }
    public List<String> eventLog() { return new ArrayList<>(eventLog); }
}
