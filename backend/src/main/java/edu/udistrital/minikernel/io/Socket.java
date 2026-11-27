package edu.udistrital.minikernel.io;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.Map;

/** Socket simulado con buffers de entrada y salida acotados. */
public class Socket {
    public static final int CAPACITY = 8;
    public final int pid, port;
    public final Deque<String> in = new ArrayDeque<>();
    public final Deque<String[]> out = new ArrayDeque<>();   // {puerto destino, datos}
    public long sent, received, dropped;

    public Socket(int pid, int port) { this.pid = pid; this.port = port; }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("pid", pid); m.put("port", port); m.put("inBuffer", in.size()); m.put("outBuffer", out.size()); m.put("capacity", CAPACITY);
        m.put("sent", sent); m.put("received", received); m.put("dropped", dropped);
        return m;
    }
}
