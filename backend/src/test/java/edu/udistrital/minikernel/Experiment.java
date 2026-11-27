package edu.udistrital.minikernel;

import static edu.udistrital.minikernel.kernel.IPCMessage.map;

import edu.udistrital.minikernel.kernel.*;
import edu.udistrital.minikernel.memory.*;
import edu.udistrital.minikernel.process.*;
import edu.udistrital.minikernel.web.Api;
import java.util.List;
import java.util.Map;

/** Experimentos del Avance 2. Salida CSV: java edu.udistrital.minikernel.Experiment */
public class Experiment {
    // burst, prioridad, llegada (tick)
    static final int[][] WORK = {{8, 3, 0}, {4, 1, 1}, {9, 4, 2}, {5, 2, 3}, {3, 5, 4}};

    @SuppressWarnings("unchecked")
    public static void main(String[] a) {
        System.out.println("#SCHED alg,quantum,ctx,espera,retorno,conmutaciones,overhead,util");
        String[][] cfg = {{"RR", "2"}, {"RR", "4"}, {"PRIORIDAD", "4"}, {"SJF", "4"}, {"SRTF", "4"}};
        for (int ctx : new int[]{0, 1}) {
            for (String[] c : cfg) {
                Kernel k = SelfCheck.kernel();
                k.send(new IPCMessage("UI", "KERNEL", "SCHED_CONFIG", map("algorithm", c[0], "quantum", Integer.parseInt(c[1]), "ctx", ctx))); k.pump();
                for (int t = 0; t < 200; t++) {
                    for (int[] w : WORK) if (w[2] == t) k.request("ProcessServer", "PROC_CREATE", map("burst", w[0], "priority", w[1], "memory", 50, "ioAt", 0, "ioTicks", 0));
                    k.tick();
                }
                Map<String, Object> pr = k.request("ProcessServer", "PROC_STATE", null).payload;
                Map<String, Object> sc = k.scheduler().state();
                long busy = ((Number) sc.get("busyTicks")).longValue(), end = 0;
                for (Map<String, Object> p : (List<Map<String, Object>>) pr.get("pcbs")) end = Math.max(end, ((Number) p.get("finish")).longValue());
                System.out.println(c[0] + "," + c[1] + "," + ctx + "," + pr.get("avgWait") + "," + pr.get("avgTurnaround") + "," + sc.get("contextSwitches")
                        + "," + sc.get("overheadTicks") + "," + Math.round(100.0 * busy / end));
            }
        }
        System.out.println("#MEM fit,aceptadas,rechazadas,hueco_mayor,libre,externa_kb,externa_pct,huecos");
        int[] sizes = {200, 300, 150, 100, 200};
        int[] reqs = {90, 280, 95, 45, 130};
        for (MemoryManager.Fit f : MemoryManager.Fit.values()) {
            MemoryManager m = new MemoryManager();
            m.configure(MemoryManager.Mode.DINAMICA, f, 1000, null);
            for (int i = 0; i < sizes.length; i++) m.allocate(i + 1, sizes[i]);
            m.free(2); m.free(4);
            int ok = 0, bad = 0;
            for (int i = 0; i < reqs.length; i++) if (m.allocate(10 + i, reqs[i]) != null) ok++; else bad++;
            System.out.println(f + "," + ok + "," + bad + "," + m.largestFree() + "," + m.freeTotal() + "," + m.externalFragmentation()
                    + "," + (m.externalFragmentation() / 10.0) + "," + m.holes());
        }
        System.out.println("#STATIC  particiones 64,128,256,512; solicitudes 50,120,200,300,600");
        for (MemoryManager.Fit f : MemoryManager.Fit.values()) {
            MemoryManager m = new MemoryManager();
            m.configure(MemoryManager.Mode.ESTATICA, f, 0, new int[]{64, 128, 256, 512});
            int ok = 0, bad = 0, i = 1;
            for (int r : new int[]{50, 120, 200, 300, 600}) if (m.allocate(i++, r) != null) ok++; else bad++;
            System.out.println("STATIC," + f + "," + ok + "," + bad + "," + m.internalFragmentation() + "," + m.externalFragmentation());
        }
        // RNF-03: ticks por segundo con 20 procesos a traves de la capa Api (sin red)
        Api api = new Api();
        api.handle("POST", "/api/login", "{\"username\":\"root\",\"password\":\"root123\"}", "perf");
        for (int i = 0; i < 20; i++) api.handle("POST", "/api/process", "{\"burst\":\"500\",\"priority\":\"5\",\"memory\":\"10\"}", "perf");
        long t0 = System.nanoTime(); int n = 2000;
        for (int i = 0; i < n; i += 100) api.handle("POST", "/api/tick", "{\"n\":\"100\"}", "perf");
        double secs = (System.nanoTime() - t0) / 1e9;
        long l0 = System.nanoTime();
        for (int i = 0; i < 200; i++) api.handle("POST", "/api/tick", "{\"n\":\"1\"}", "perf");
        double lat = (System.nanoTime() - l0) / 200.0 / 1e6;
        System.out.println("#PERF ticks_por_s," + Math.round(n / secs) + ",latencia_ms_por_peticion," + String.format(java.util.Locale.US, "%.2f", lat));
    }
}
