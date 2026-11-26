package edu.udistrital.minikernel.kernel;

import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.Queue;

/** Servidor en espacio de usuario: solo recibe mensajes del Kernel y responde por el Kernel. */
public abstract class Server {
    protected final String name;
    protected final Queue<IPCMessage> inbox = new ConcurrentLinkedQueue<>();
    protected Kernel kernel;

    protected Server(String name) { this.name = name; }

    public String name() { return name; }
    void attach(Kernel k) { this.kernel = k; }
    void deliver(IPCMessage m) { inbox.add(m); }
    boolean hasPending() { return !inbox.isEmpty(); }

    void processAll() {
        IPCMessage m;
        while ((m = inbox.poll()) != null) handle(m);
    }

    /** Se invoca en cada tick del reloj (temporizadores propios del servidor). */
    public void onTick(long clock) { }

    public abstract void handle(IPCMessage m);

    protected void send(String to, String type, Map<String, Object> payload) {
        kernel.send(new IPCMessage(name, to, type, payload));
    }

    protected void reply(IPCMessage req, Map<String, Object> payload) {
        IPCMessage r = new IPCMessage(name, req.sender, req.type + "_REPLY", payload);
        r.corr = req.id;
        kernel.send(r);
    }

    protected void log(String text) { kernel.log(name, text); }
}
