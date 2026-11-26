package edu.udistrital.minikernel.web;

import static edu.udistrital.minikernel.kernel.IPCMessage.map;

import edu.udistrital.minikernel.kernel.IPCMessage;
import edu.udistrital.minikernel.web.Json;
import edu.udistrital.minikernel.kernel.Kernel;
import edu.udistrital.minikernel.memory.MemoryServer;
import edu.udistrital.minikernel.process.ProcessServer;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Capa de API (sin framework): traduce cada peticion HTTP en un IPCMessage que
 * entrega al Kernel. La UI nunca invoca a los servidores directamente.
 */
public class Api {
    public static final class Result {
        public final int status; public final String json;
        Result(int status, String json) { this.status = status; this.json = json; }
    }

    private static final int MAX_SESIONES = 50;
    /** Un Kernel (con sus servidores) por sesion del navegador (RNF-10). */
    private final Map<String, Kernel> sessions = new LinkedHashMap<String, Kernel>(16, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Kernel> e) { return size() > MAX_SESIONES; }
    };
    private Kernel kernel;
    private String sessionId;

    public Api() { }

    private static Kernel newKernel() {
        Kernel k = new Kernel();
        k.register(new ProcessServer());
        k.register(new MemoryServer());
        return k;
    }

    private void reset() { kernel = newKernel(); sessions.put(sessionId, kernel); }

    public Result handle(String method, String path, String body) { return handle(method, path, body, null); }

    public synchronized Result handle(String method, String path, String body, String session) {
        try {
            sessionId = session == null || session.isBlank() ? "default" : session;
            kernel = sessions.get(sessionId);
            if (kernel == null) reset();
            Map<String, Object> b = Json.parseFlat(body);
            String p = path.endsWith("/") && path.length() > 1 ? path.substring(0, path.length() - 1) : path;
            if (method.equals("GET") && p.equals("/api/state")) return ok(snapshot());
            if (!method.equals("POST")) return err(404, "Ruta no encontrada");
            switch (p) {
                case "/api/reset": reset(); return ok(snapshot());
                case "/api/tick": {
                    int n = Math.max(1, Math.min(500, num(b, "n", 1)));
                    for (int i = 0; i < n; i++) kernel.tick();
                    return ok(snapshot());
                }
                case "/api/scheduler": {
                    String alg = str(b, "algorithm", "RR");
                    if (!alg.matches("RR|PRIORIDAD|SJF|SRTF")) return err(400, "Algoritmo invalido");
                    int q = num(b, "quantum", 4), c = num(b, "ctx", 1);
                    if (q < 1 || q > 50 || c < 0 || c > 10) return err(400, "Quantum 1-50 y cambio de contexto 0-10");
                    kernel.send(new IPCMessage("UI", "KERNEL", "SCHED_CONFIG", map("algorithm", alg, "quantum", q, "ctx", c)));
                    kernel.pump();
                    return ok(snapshot());
                }
                case "/api/process": return forward("ProcessServer", "PROC_CREATE", b);
                case "/api/process/kill": return forward("ProcessServer", "PROC_KILL", b);
                case "/api/process/block": return forward("ProcessServer", "PROC_BLOCK", b);
                case "/api/process/wake": return forward("ProcessServer", "PROC_WAKE", b);
                case "/api/ipc/send": return forward("ProcessServer", "IPC_SEND", b);
                case "/api/ipc/recv": return forward("ProcessServer", "IPC_RECV", b);
                case "/api/sem/create": return forward("ProcessServer", "SEM_CREATE", b);
                case "/api/sem/wait": return forward("ProcessServer", "SEM_WAIT", b);
                case "/api/sem/signal": return forward("ProcessServer", "SEM_SIGNAL", b);
                case "/api/banker/config": return forward("ProcessServer", "BANKER_CONFIG", b);
                case "/api/banker/register": return forward("ProcessServer", "BANKER_REGISTER", b);
                case "/api/banker/request": return forward("ProcessServer", "BANKER_REQUEST", b);
                case "/api/banker/release": return forward("ProcessServer", "BANKER_RELEASE", b);
                case "/api/memory/config": return forward("MemoryServer", "MEM_CONFIG", b);
                default: return err(404, "Ruta no encontrada");
            }
        } catch (RuntimeException e) {
            return err(500, "Error interno: " + e.getMessage());
        }
    }

    private Result forward(String server, String type, Map<String, Object> b) {
        IPCMessage r = kernel.request(server, type, new LinkedHashMap<>(b));
        Map<String, Object> out = new LinkedHashMap<>();
        if (r != null) out.putAll(r.payload);
        out.put("state", snapshot());
        boolean good = r != null && Boolean.TRUE.equals(r.payload.get("ok"));
        return new Result(good || (r != null && r.payload.containsKey("granted")) ? 200 : 422, Json.write(out));
    }

    private Map<String, Object> snapshot() {
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("clock", kernel.clock());
        s.put("scheduler", kernel.scheduler().state());
        s.put("processes", kernel.request("ProcessServer", "PROC_STATE", null).payload);
        s.put("memory", kernel.request("MemoryServer", "MEM_STATE", null).payload);
        s.put("ipcLog", kernel.ipcLog());
        s.put("log", kernel.eventLog());
        return s;
    }

    private Result ok(Object o) { return new Result(200, Json.write(o)); }
    private Result err(int code, String msg) { return new Result(code, Json.write(map("ok", false, "error", msg))); }
    private static int num(Map<String, Object> b, String k, int d) {
        Object v = b.get(k);
        if (v instanceof Number) return ((Number) v).intValue();
        try { return v == null ? d : Integer.parseInt(v.toString().trim()); } catch (NumberFormatException e) { return d; }
    }
    private static String str(Map<String, Object> b, String k, String d) { Object v = b.get(k); return v == null ? d : v.toString(); }
}
