package edu.udistrital.minikernel.kernel;

import java.util.HashMap;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;

/** Servidor en espacio de usuario: solo recibe mensajes del Kernel y responde por el Kernel. */
public abstract class Server {
    protected final String name;
    protected final Queue<IPCMessage> inbox = new ConcurrentLinkedQueue<>();
    protected Kernel kernel;
    private final Map<Long, Pending> pendingChecks = new HashMap<>();

    private static final class Pending {
        final IPCMessage request; final Consumer<IPCMessage> onAllow;
        Pending(IPCMessage request, Consumer<IPCMessage> onAllow) { this.request = request; this.onAllow = onAllow; }
    }

    protected Server(String name) { this.name = name; }

    public String name() { return name; }
    void attach(Kernel k) { this.kernel = k; }
    void deliver(IPCMessage m) { inbox.add(m); }
    boolean hasPending() { return !inbox.isEmpty(); }

    void processAll() {
        IPCMessage m;
        while ((m = inbox.poll()) != null) {
            if (m.type.equals("SEC_CHECK_REPLY") && resolveCheck(m)) continue;
            handle(m);
        }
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

    /**
     * Pide permiso al SecurityServer (SEC_CHECK) por IPC y ejecuta {@code onAllow} cuando llega la
     * respuesta afirmativa; si se deniega, responde al solicitante con el motivo.
     * La respuesta de SEC_CHECK incluye el usuario autenticado en el campo "user".
     */
    protected void guard(IPCMessage req, String resource, String op, String owner, String perms, Consumer<IPCMessage> onAllow) {
        IPCMessage chk = new IPCMessage(name, "SecurityServer", "SEC_CHECK",
                IPCMessage.map("resource", resource, "op", op, "owner", owner, "perms", perms));
        kernel.send(chk);
        pendingChecks.put(chk.id, new Pending(req, onAllow));
    }

    private boolean resolveCheck(IPCMessage m) {
        Pending p = pendingChecks.remove(m.corr);
        if (p == null) return false;
        if (Boolean.TRUE.equals(m.payload.get("allow"))) p.onAllow.accept(m);
        else reply(p.request, IPCMessage.map("ok", false, "denied", true, "error", m.getStr("reason", "Acceso denegado")));
        return true;
    }

    /** Registra un evento de auditoria en el SecurityServer (SEC_AUDIT). */
    protected void audit(String event, String resource, String result) {
        send("SecurityServer", "SEC_AUDIT", IPCMessage.map("event", event, "resource", resource, "result", result));
    }
}
