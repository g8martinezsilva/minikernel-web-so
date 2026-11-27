package edu.udistrital.minikernel.io;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Canal DMA: transfiere datos dispositivo -> RAM sin ocupar la CPU y avisa al terminar con una interrupcion. */
public class DMAController {
    public static final class Transfer {
        public final int pid, addr, size; public final String device; public int remaining;
        Transfer(int pid, String device, int addr, int size, int ticks) { this.pid = pid; this.device = device; this.addr = addr; this.size = size; this.remaining = ticks; }
        Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("pid", pid); m.put("device", device); m.put("addr", addr); m.put("size", size); m.put("remaining", remaining);
            return m;
        }
    }

    private Transfer current;
    private final Deque<Transfer> queue = new ArrayDeque<>();
    private long completed, busyTicks, transferredKb;

    /** @param kbPerTick velocidad del canal en KB por tick de reloj */
    public int enqueue(int pid, String device, int addr, int size, int kbPerTick) {
        int ticks = Math.max(1, (size + kbPerTick - 1) / kbPerTick);
        queue.add(new Transfer(pid, device, addr, size, ticks));
        return ticks;
    }

    /** Un tick de reloj; devuelve la transferencia terminada (para levantar la IRQ) o null. */
    public Transfer tick() {
        if (current == null) current = queue.poll();
        if (current == null) return null;
        busyTicks++;
        if (--current.remaining > 0) return null;
        Transfer done = current;
        current = null;
        completed++; transferredKb += done.size;
        return done;
    }

    public void cancel(int pid) {
        queue.removeIf(t -> t.pid == pid);
        if (current != null && current.pid == pid) current = null;
    }

    public Map<String, Object> state() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("busy", current != null); m.put("current", current == null ? null : current.toMap());
        List<Object> q = new ArrayList<>();
        for (Transfer t : queue) q.add(t.toMap());
        m.put("queue", q); m.put("completed", completed); m.put("busyTicks", busyTicks); m.put("transferredKb", transferredKb);
        return m;
    }
}
