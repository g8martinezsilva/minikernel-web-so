package edu.udistrital.minikernel.memory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Memoria contigua: particiones fijas (ESTATICA) o variables (DINAMICA) con First/Best/Worst-Fit. */
public final class MemoryManager {
    public enum Mode { ESTATICA, DINAMICA }
    public enum Fit { FIRST, BEST, WORST }

    private Mode mode = Mode.DINAMICA;
    private Fit fit = Fit.FIRST;
    private int total = 1024;
    private final List<Partition> parts = new ArrayList<>();

    public MemoryManager() { configure(Mode.DINAMICA, Fit.FIRST, 1024, null); }

    public boolean hasAllocations() {
        for (Partition p : parts) if (!p.isFree()) return true;
        return false;
    }

    /** Reinicia el mapa de memoria. En modo ESTATICO, total = suma de las particiones. */
    public void configure(Mode mode, Fit fit, int total, int[] staticSizes) {
        this.mode = mode; this.fit = fit; parts.clear();
        if (mode == Mode.ESTATICA) {
            int at = 0;
            for (int s : staticSizes) { parts.add(new Partition(at, s)); at += s; }
            this.total = at;
        } else {
            this.total = total;
            parts.add(new Partition(0, total));
        }
    }

    public Partition allocate(int pid, int size) { return allocate(pid, size, null); }

    public Partition allocate(int pid, int size, String owner) {
        if (size <= 0 || findByPid(pid) != null) return null;
        Partition chosen = null;
        for (Partition p : parts) {
            if (!p.isFree() || p.size < size) continue;
            if (chosen == null) { chosen = p; if (fit == Fit.FIRST) break; continue; }
            if (fit == Fit.BEST && p.size < chosen.size) chosen = p;
            if (fit == Fit.WORST && p.size > chosen.size) chosen = p;
        }
        if (chosen == null) return null;
        if (mode == Mode.DINAMICA && chosen.size > size) {
            Partition rest = new Partition(chosen.start + size, chosen.size - size);
            parts.add(parts.indexOf(chosen) + 1, rest);
            chosen.size = size;
        }
        chosen.pid = pid; chosen.requested = size; chosen.owner = owner;
        return chosen;
    }

    public boolean free(int pid) {
        Partition p = findByPid(pid);
        if (p == null) return false;
        p.pid = -1; p.requested = 0; p.owner = null;
        if (mode == Mode.DINAMICA) coalesce();
        return true;
    }

    private void coalesce() {
        for (int i = 0; i + 1 < parts.size(); ) {
            Partition a = parts.get(i), b = parts.get(i + 1);
            if (a.isFree() && b.isFree()) { a.size += b.size; parts.remove(i + 1); } else i++;
        }
    }

    public Partition findByPid(int pid) {
        for (Partition p : parts) if (p.pid == pid) return p;
        return null;
    }

    public int internalFragmentation() {
        int f = 0;
        if (mode == Mode.ESTATICA) for (Partition p : parts) if (!p.isFree()) f += p.size - p.requested;
        return f;
    }

    public int freeTotal() { int f = 0; for (Partition p : parts) if (p.isFree()) f += p.size; return f; }
    public int largestFree() { int m = 0; for (Partition p : parts) if (p.isFree()) m = Math.max(m, p.size); return m; }
    public int holes() { int h = 0; for (Partition p : parts) if (p.isFree()) h++; return h; }

    /** Fragmentacion externa: memoria libre que no forma un unico bloque utilizable. */
    public int externalFragmentation() { return holes() <= 1 ? 0 : freeTotal() - largestFree(); }

    public Map<String, Object> state() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("mode", mode.name()); m.put("fit", fit.name()); m.put("total", total);
        List<Map<String, Object>> ps = new ArrayList<>();
        for (Partition p : parts) ps.add(p.toMap());
        m.put("partitions", ps);
        m.put("free", freeTotal()); m.put("used", total - freeTotal());
        m.put("largestFree", largestFree()); m.put("holes", holes());
        m.put("internalFrag", internalFragmentation()); m.put("externalFrag", externalFragmentation());
        m.put("internalPct", Math.round(1000.0 * internalFragmentation() / total) / 10.0);
        m.put("externalPct", Math.round(1000.0 * externalFragmentation() / total) / 10.0);
        return m;
    }
}
