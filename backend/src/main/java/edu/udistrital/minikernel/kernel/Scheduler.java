package edu.udistrital.minikernel.kernel;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Planificador del nucleo: RR, Prioridades apropiativas, SJF (no apropiativo) y SRTF. */
public class Scheduler {
    public enum Algorithm { RR, PRIORIDAD, SJF, SRTF }
    private static final int GANTT_MAX = 150;
    public static final int IDLE = 0, CTX = -1;

    private Algorithm algorithm = Algorithm.RR;
    private int quantum = 4;
    private int ctxSwitchTicks = 1;
    private final List<PCB> readyQueue = new ArrayList<>();
    private PCB running, lastRun, switchTarget;
    private int quantumLeft, switchLeft;
    private long overheadTicks, busyTicks, totalTicks, contextSwitches;
    private final Deque<Integer> gantt = new ArrayDeque<>();
    private final Kernel kernel;

    public Scheduler(Kernel kernel) { this.kernel = kernel; }

    public void configure(Algorithm a, int quantum, int ctxSwitchTicks) {
        this.algorithm = a;
        this.quantum = Math.max(1, quantum);
        this.ctxSwitchTicks = Math.max(0, ctxSwitchTicks);
    }
    public Algorithm algorithm() { return algorithm; }

    public void enqueue(PCB p) {
        if (p.state == PCB.State.TERMINADO || readyQueue.contains(p) || p == running || p == switchTarget) return;
        p.state = PCB.State.LISTO;
        readyQueue.add(p);
    }

    /** Saca un proceso de la CPU o de la cola de listos (bloqueo, kill). */
    public void remove(int pid) {
        readyQueue.removeIf(p -> p.pid == pid);
        if (running != null && running.pid == pid) { running.saveContext(); running = null; }
        if (switchTarget != null && switchTarget.pid == pid) { switchTarget = null; switchLeft = 0; }
    }

    private PCB selectNext() {
        if (readyQueue.isEmpty()) return null;
        PCB best = readyQueue.get(0);
        if (algorithm == Algorithm.RR) return best;
        for (PCB p : readyQueue) {
            if (better(p, best)) best = p;
        }
        return best;
    }

    private boolean better(PCB a, PCB b) {
        switch (algorithm) {
            case PRIORIDAD: return a.priority < b.priority;
            case SJF: return a.burst < b.burst;
            case SRTF: return a.remaining < b.remaining;
            default: return false;
        }
    }

    private void dispatch(PCB p) {
        running = p; p.state = PCB.State.EJECUCION; p.restoreContext();
        quantumLeft = quantum; lastRun = p; switchTarget = null;
        kernel.log("Kernel", "Despacha PID " + p.pid + " (" + p.name + ")");
    }

    private void record(int v) {
        gantt.add(v);
        while (gantt.size() > GANTT_MAX) gantt.poll();
    }

    /** Un tick de CPU. */
    public void step(long clock) {
        totalTicks++;
        for (PCB p : readyQueue) p.waitTicks++;
        if (switchLeft > 0) { contextTick(); return; }
        if (running == null) {
            PCB n = selectNext();
            if (n == null) { record(IDLE); return; }
            readyQueue.remove(n);
            if (n != lastRun) contextSwitches++;
            if (ctxSwitchTicks > 0 && n != lastRun) {
                switchTarget = n; switchLeft = ctxSwitchTicks;
                kernel.log("Kernel", "Cambio de contexto hacia PID " + n.pid + " (" + ctxSwitchTicks + " ticks)");
                contextTick();
                return;
            }
            dispatch(n);
        }
        execute(clock);
    }

    private void contextTick() {
        overheadTicks++; record(CTX);
        if (--switchLeft == 0 && switchTarget != null) dispatch(switchTarget);
    }

    private void execute(long clock) {
        PCB p = running;
        busyTicks++; record(p.pid);
        p.cpuTime++; p.remaining--; p.pc++; p.acc += p.pid; quantumLeft--;
        if (p.remaining <= 0) {
            running = null; p.finish = clock;
            kernel.send(new IPCMessage("Kernel", "ProcessServer", "PROC_EXIT", IPCMessage.map("pid", p.pid)));
            return;
        }
        if (p.ioAt > 0 && !p.ioDone && p.cpuTime >= p.ioAt) {
            p.ioDone = true; p.saveContext(); running = null;
            kernel.send(new IPCMessage("Kernel", "ProcessServer", "PROC_IO", IPCMessage.map("pid", p.pid, "ticks", p.ioTicks)));
            return;
        }
        PCB cand = selectNext();
        boolean preempt = false;
        if (cand != null) {
            if (algorithm == Algorithm.RR) preempt = quantumLeft <= 0;
            else if (algorithm == Algorithm.PRIORIDAD || algorithm == Algorithm.SRTF) preempt = better(cand, p);
        }
        if (preempt) {
            p.saveContext(); p.state = PCB.State.LISTO; readyQueue.add(p); running = null;
            kernel.log("Kernel", "Expropia PID " + p.pid + " (" + algorithm + ")");
        } else if (algorithm == Algorithm.RR && quantumLeft <= 0) {
            quantumLeft = quantum;
        }
    }

    public void reset() {
        readyQueue.clear(); running = lastRun = switchTarget = null;
        quantumLeft = switchLeft = 0; overheadTicks = busyTicks = totalTicks = contextSwitches = 0; gantt.clear();
    }

    public Map<String, Object> state() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("algorithm", algorithm.name()); m.put("quantum", quantum); m.put("ctxSwitchTicks", ctxSwitchTicks);
        m.put("running", running != null ? running.pid : (switchTarget != null ? -switchTarget.pid : 0));
        m.put("switching", switchLeft > 0);
        m.put("quantumLeft", running != null && algorithm == Algorithm.RR ? quantumLeft : null);
        List<Integer> ready = new ArrayList<>();
        for (PCB p : readyQueue) ready.add(p.pid);
        m.put("ready", ready);
        m.put("contextSwitches", contextSwitches); m.put("overheadTicks", overheadTicks); m.put("busyTicks", busyTicks); m.put("totalTicks", totalTicks);
        m.put("gantt", new ArrayList<>(gantt));
        return m;
    }
}
