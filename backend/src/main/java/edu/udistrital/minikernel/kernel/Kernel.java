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

    public Kernel() {
        irq.register(InterruptController.IRQ_TIMER, this::onTimer);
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
            default: log("Kernel", "Mensaje no soportado: " + m.type);
        }
    }

    private void onTimer() {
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
