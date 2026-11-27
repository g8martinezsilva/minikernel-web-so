package edu.udistrital.minikernel.memory;

import java.util.LinkedHashMap;
import java.util.Map;

public class Partition {
    public int start, size, pid = -1, requested;
    public String owner;
    public Partition(int start, int size) { this.start = start; this.size = size; }
    public boolean isFree() { return pid < 0; }
    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("start", start); m.put("size", size); m.put("pid", pid); m.put("requested", requested); m.put("owner", owner);
        return m;
    }
}
