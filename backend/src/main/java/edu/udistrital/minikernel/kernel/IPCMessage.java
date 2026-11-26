package edu.udistrital.minikernel.kernel;

import java.util.LinkedHashMap;
import java.util.Map;

/** Mensaje de IPC: unica forma de comunicacion entre servidores (RNF-01). */
public class IPCMessage {
    public long id;
    public final String sender;
    public final String receiver;
    public final String type;
    public final Map<String, Object> payload;
    public long tick;
    /** Id del mensaje al que responde (0 si no es respuesta). */
    public long corr;

    public IPCMessage(String sender, String receiver, String type, Map<String, Object> payload) {
        this.sender = sender;
        this.receiver = receiver;
        this.type = type;
        this.payload = payload == null ? new LinkedHashMap<>() : payload;
    }

    public static Map<String, Object> map(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    public int getInt(String k, int def) {
        Object v = payload.get(k);
        if (v instanceof Number) return ((Number) v).intValue();
        if (v instanceof String) try { return Integer.parseInt(((String) v).trim()); } catch (NumberFormatException e) { return def; }
        return def;
    }

    public String getStr(String k, String def) {
        Object v = payload.get(k);
        return v == null ? def : String.valueOf(v);
    }

    public Map<String, Object> summary() {
        return map("id", id, "tick", tick, "from", sender, "to", receiver, "type", type, "corr", corr);
    }
}
