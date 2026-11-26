package edu.udistrital.minikernel.process;

import edu.udistrital.minikernel.kernel.IPCMessage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Algoritmo del Banquero con matrices Allocation, Max y Need por PID. */
public class BankerAlgorithm {
    private int[] total = new int[0];
    private int[] available = new int[0];
    private final Map<Integer, int[]> max = new LinkedHashMap<>();
    private final Map<Integer, int[]> allocation = new LinkedHashMap<>();

    public void configure(int[] resources) {
        total = resources.clone(); available = resources.clone();
        max.clear(); allocation.clear();
    }
    public int types() { return total.length; }
    public boolean isRegistered(int pid) { return max.containsKey(pid); }

    public String register(int pid, int[] m) {
        if (m.length != total.length) return "Se esperan " + total.length + " valores";
        for (int i = 0; i < m.length; i++) if (m[i] < 0 || m[i] > total[i]) return "Max excede el total del recurso " + i;
        max.put(pid, m.clone()); allocation.put(pid, new int[total.length]);
        return null;
    }

    public int[] need(int pid) {
        int[] n = new int[total.length];
        for (int i = 0; i < n.length; i++) n[i] = max.get(pid)[i] - allocation.get(pid)[i];
        return n;
    }

    /** @return null si se concede; mensaje de motivo si se deniega */
    public String request(int pid, int[] req) {
        if (!max.containsKey(pid)) return "PID no registrado en el Banquero";
        if (req.length != total.length) return "Se esperan " + total.length + " valores";
        int[] need = need(pid);
        for (int i = 0; i < req.length; i++) {
            if (req[i] < 0) return "Solicitud negativa";
            if (req[i] > need[i]) return "La solicitud excede la necesidad maxima declarada";
            if (req[i] > available[i]) return "Recursos insuficientes: el proceso debe esperar";
        }
        for (int i = 0; i < req.length; i++) { available[i] -= req[i]; allocation.get(pid)[i] += req[i]; }
        if (safeSequence() == null) {
            for (int i = 0; i < req.length; i++) { available[i] += req[i]; allocation.get(pid)[i] -= req[i]; }
            return "Estado inseguro: la solicitud se deniega para evitar interbloqueo";
        }
        return null;
    }

    public void release(int pid) {
        int[] a = allocation.remove(pid);
        max.remove(pid);
        if (a != null) for (int i = 0; i < a.length; i++) available[i] += a[i];
    }

    /** Secuencia segura de PIDs o null si el estado es inseguro. */
    public List<Integer> safeSequence() {
        int[] work = available.clone();
        List<Integer> pending = new ArrayList<>(max.keySet()), seq = new ArrayList<>();
        boolean progress = true;
        while (!pending.isEmpty() && progress) {
            progress = false;
            for (int i = 0; i < pending.size(); i++) {
                int pid = pending.get(i);
                int[] n = need(pid);
                boolean ok = true;
                for (int r = 0; r < n.length; r++) if (n[r] > work[r]) { ok = false; break; }
                if (ok) {
                    for (int r = 0; r < n.length; r++) work[r] += allocation.get(pid)[r];
                    seq.add(pid); pending.remove(i); progress = true; break;
                }
            }
        }
        return pending.isEmpty() ? seq : null;
    }

    public Map<String, Object> state() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("configured", total.length > 0);
        m.put("total", Arrays.stream(total).boxed().toArray());
        m.put("available", Arrays.stream(available).boxed().toArray());
        Map<String, Object> rows = new LinkedHashMap<>();
        for (int pid : max.keySet())
            rows.put(String.valueOf(pid), IPCMessage.map("max", max.get(pid), "allocation", allocation.get(pid), "need", need(pid)));
        m.put("processes", rows);
        List<Integer> s = safeSequence();
        m.put("safe", s != null); m.put("safeSequence", s);
        return m;
    }
}
