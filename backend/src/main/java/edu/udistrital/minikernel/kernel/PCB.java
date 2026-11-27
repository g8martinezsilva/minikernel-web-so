package edu.udistrital.minikernel.kernel;

import java.util.LinkedHashMap;
import java.util.Map;

/** Bloque de control de proceso. */
public class PCB {
    public enum State { NUEVO, LISTO, EJECUCION, BLOQUEADO, TERMINADO }

    public final int pid;
    public final String name;
    public State state = State.NUEVO;
    public int pc, sp, acc;
    public int priority;      // 0 = mayor prioridad
    public int cpuTime;       // ticks de CPU consumidos
    public final int burst;   // rafaga total
    public int remaining;
    public int memBase = -1, memLimit = 0, memRequested;
    public int ioAt, ioTicks, ioRemaining;
    public boolean ioDone;
    public String blockedOn;
    public String endReason;
    public String owner = "?";
    public long arrival, finish = -1;
    public int waitTicks;
    private int savedPc, savedAcc;

    public PCB(int pid, String name, int burst, int priority, int memRequested, int ioAt, int ioTicks, long arrival) {
        this.pid = pid; this.name = name; this.burst = burst; this.remaining = burst;
        this.priority = priority; this.memRequested = memRequested;
        this.ioAt = ioAt; this.ioTicks = ioTicks; this.arrival = arrival;
        this.sp = 0xFFFF - pid * 0x100;
    }

    public void saveContext() { savedPc = pc; savedAcc = acc; }
    public void restoreContext() { pc = savedPc; acc = savedAcc; }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("pid", pid); m.put("name", name); m.put("state", state.name());
        m.put("pc", pc); m.put("sp", sp); m.put("acc", acc);
        m.put("priority", priority); m.put("cpuTime", cpuTime); m.put("burst", burst); m.put("remaining", remaining);
        m.put("memBase", memBase); m.put("memLimit", memLimit); m.put("memRequested", memRequested);
        m.put("owner", owner); m.put("blockedOn", blockedOn); m.put("endReason", endReason);
        m.put("arrival", arrival); m.put("finish", finish); m.put("waitTicks", waitTicks);
        m.put("turnaround", finish >= 0 ? finish - arrival : null);
        return m;
    }
}
