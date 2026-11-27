package edu.udistrital.minikernel;

import static edu.udistrital.minikernel.kernel.IPCMessage.map;

import edu.udistrital.minikernel.kernel.*;
import edu.udistrital.minikernel.memory.*;
import edu.udistrital.minikernel.process.*;
import edu.udistrital.minikernel.file.FileServer;
import edu.udistrital.minikernel.io.IOServer;
import edu.udistrital.minikernel.persistence.*;
import edu.udistrital.minikernel.security.SecurityServer;
import edu.udistrital.minikernel.web.Api;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/** Verificaciones del Avance 2 sin dependencias: java edu.udistrital.minikernel.SelfCheck */
public class SelfCheck {
    static int ok, bad;

    static void check(String name, boolean cond) {
        if (cond) ok++; else bad++;
        System.out.println((cond ? "  OK  " : " FALLA ") + name);
    }

    static Kernel kernel() { return kernel(new MemoryPersistence().forSession("t"), "root", "root123"); }

    static Kernel kernel(Store st, String user, String pass) {
        Kernel k = new Kernel();
        k.register(new SecurityServer(st));
        k.register(new ProcessServer());
        k.register(new MemoryServer());
        k.register(new FileServer(st));
        k.register(new IOServer(st));
        if (user != null) k.request("SecurityServer", "SEC_LOGIN", map("username", user, "password", pass));
        return k;
    }

    static Map<String, Object> rq(Kernel k, String to, String type, Object... kv) { return k.request(to, type, map(kv)).payload; }
    static boolean good(Map<String, Object> p) { return Boolean.TRUE.equals(p.get("ok")); }
    static boolean denied(Map<String, Object> p) { return Boolean.TRUE.equals(p.get("denied")); }

    static int create(Kernel k, int burst, int prio, int mem, int ioAt, int ioTicks) {
        IPCMessage r = k.request("ProcessServer", "PROC_CREATE",
                map("burst", burst, "priority", prio, "memory", mem, "ioAt", ioAt, "ioTicks", ioTicks));
        return Boolean.TRUE.equals(r.payload.get("ok")) ? ((Number) r.payload.get("pid")).intValue() : -1;
    }

    static void sched(Kernel k, String alg, int q, int ctx) {
        k.send(new IPCMessage("UI", "KERNEL", "SCHED_CONFIG", map("algorithm", alg, "quantum", q, "ctx", ctx)));
        k.pump();
    }

    static void run(Kernel k, int n) { for (int i = 0; i < n; i++) k.tick(); }

    @SuppressWarnings("unchecked")
    static Map<String, Object> pcb(Kernel k, int pid) {
        Map<String, Object> s = k.request("ProcessServer", "PROC_STATE", null).payload;
        for (Map<String, Object> p : (List<Map<String, Object>>) s.get("pcbs")) if (((Number) p.get("pid")).intValue() == pid) return p;
        return null;
    }

    static String st(Kernel k, int pid) { return (String) pcb(k, pid).get("state"); }
    static int num(Map<String, Object> m, String key) { return ((Number) m.get(key)).intValue(); }

    @SuppressWarnings("unchecked")
    static List<Integer> gantt(Kernel k) { return (List<Integer>) k.scheduler().state().get("gantt"); }

    static List<Integer> trace() {
        Kernel k = kernel(); sched(k, "PRIORIDAD", 3, 1);
        create(k, 7, 3, 20, 0, 0); create(k, 5, 1, 20, 2, 2); create(k, 6, 4, 20, 0, 0);
        run(k, 30);
        return gantt(k);
    }

    static void finalChecks() throws Exception {
        FinalChecks.all();
    }

    public static void main(String[] args) throws Exception {
        System.out.println("== Planificacion ==");
        Kernel k = kernel(); sched(k, "RR", 2, 0);
        int a = create(k, 4, 5, 100, 0, 0), b = create(k, 4, 5, 100, 0, 0);
        run(k, 8);
        check("RR q=2: secuencia 1 1 2 2 1 1 2 2", gantt(k).equals(List.of(1, 1, 2, 2, 1, 1, 2, 2)));
        check("RR: ambos terminan y liberan memoria", st(k, a).equals("TERMINADO") && st(k, b).equals("TERMINADO")
                && num(k.request("MemoryServer", "MEM_STATE", null).payload, "used") == 0);

        k = kernel(); sched(k, "RR", 2, 1);
        create(k, 4, 5, 100, 0, 0); create(k, 4, 5, 100, 0, 0);
        run(k, 12);
        check("Cambio de contexto: se registran ticks de overhead", ((Number) k.scheduler().state().get("overheadTicks")).intValue() >= 4);
        check("Cambio de contexto aparece en el Gantt (-1)", gantt(k).contains(-1));

        k = kernel(); sched(k, "PRIORIDAD", 4, 0);
        int low = create(k, 10, 8, 50, 0, 0);
        run(k, 2);
        int high = create(k, 3, 1, 50, 0, 0);
        run(k, 2);   // el primer tick expropia al final; el siguiente despacha al de mayor prioridad
        check("Prioridades: el proceso de mayor prioridad expropia", st(k, high).equals("EJECUCION") && st(k, low).equals("LISTO"));

        k = kernel(); sched(k, "SJF", 4, 0);
        int big = create(k, 6, 5, 50, 0, 0); run(k, 1);
        int small = create(k, 2, 5, 50, 0, 0); run(k, 1);
        check("SJF no apropiativo: el largo sigue en CPU", st(k, big).equals("EJECUCION") && st(k, small).equals("LISTO"));

        k = kernel(); sched(k, "SRTF", 4, 0);
        big = create(k, 6, 5, 50, 0, 0); run(k, 1);
        small = create(k, 2, 5, 50, 0, 0); run(k, 2);
        check("SRTF apropiativo: el corto expropia", st(k, small).equals("EJECUCION") && st(k, big).equals("LISTO"));

        k = kernel(); sched(k, "RR", 4, 0);
        int io = create(k, 6, 5, 50, 2, 3);
        run(k, 2);
        check("E/S: se bloquea al alcanzar ioAt", st(k, io).equals("BLOQUEADO"));
        run(k, 3);
        check("E/S: vuelve a LISTO/EJECUCION al terminar", !st(k, io).equals("BLOQUEADO"));
        run(k, 10);
        check("E/S: el proceso termina", st(k, io).equals("TERMINADO"));

        System.out.println("== PCB ==");
        k = kernel(); sched(k, "RR", 4, 0);
        int p = create(k, 5, 3, 64, 0, 0); run(k, 3);
        check("PCB: PC y tiempo de CPU avanzan", num(pcb(k, p), "pc") == 3 && num(pcb(k, p), "cpuTime") == 3);
        check("PCB: punteros a memoria asignados", num(pcb(k, p), "memBase") == 0 && num(pcb(k, p), "memLimit") == 64);

        System.out.println("== IPC y semaforos ==");
        k = kernel(); sched(k, "RR", 4, 0);
        int s1 = create(k, 20, 5, 10, 0, 0), s2 = create(k, 20, 5, 10, 0, 0);
        IPCMessage r = k.request("ProcessServer", "IPC_RECV", map("pid", s2));
        check("IPC_RECV sin mensajes bloquea al receptor", Boolean.TRUE.equals(r.payload.get("blocked")) && st(k, s2).equals("BLOQUEADO"));
        k.request("ProcessServer", "IPC_SEND", map("pid", s1, "dst", s2, "data", "hola"));
        check("IPC_SEND despierta al receptor bloqueado", !st(k, s2).equals("BLOQUEADO"));
        r = k.request("ProcessServer", "IPC_RECV", map("pid", s2));
        check("IPC_RECV entrega el mensaje", "PID 1: hola".equals(r.payload.get("data")));

        k.request("ProcessServer", "SEM_CREATE", map("name", "mutex", "value", 1));
        r = k.request("ProcessServer", "SEM_WAIT", map("pid", s1, "name", "mutex"));
        check("Semaforo: primer wait adquiere", Boolean.FALSE.equals(r.payload.get("blocked")));
        r = k.request("ProcessServer", "SEM_WAIT", map("pid", s2, "name", "mutex"));
        check("Semaforo: segundo wait bloquea", Boolean.TRUE.equals(r.payload.get("blocked")) && st(k, s2).equals("BLOQUEADO"));
        r = k.request("ProcessServer", "SEM_SIGNAL", map("name", "mutex"));
        check("Semaforo: signal despierta al bloqueado", ((Number) r.payload.get("woken")).intValue() == s2 && !st(k, s2).equals("BLOQUEADO"));

        System.out.println("== Banquero ==");
        k = kernel(); sched(k, "RR", 4, 0);
        int[] pids = new int[5];
        for (int i = 0; i < 5; i++) pids[i] = create(k, 50, 5, 10, 0, 0);
        k.request("ProcessServer", "BANKER_CONFIG", map("available", "10,5,7"));
        String[] max = {"7,5,3", "3,2,2", "9,0,2", "2,2,2", "4,3,3"}, al = {"0,1,0", "2,0,0", "3,0,2", "2,1,1", "0,0,2"};
        for (int i = 0; i < 5; i++) {
            k.request("ProcessServer", "BANKER_REGISTER", map("pid", pids[i], "max", max[i]));
            k.request("ProcessServer", "BANKER_REQUEST", map("pid", pids[i], "req", al[i]));
        }
        @SuppressWarnings("unchecked") Map<String, Object> bk = (Map<String, Object>) k.request("ProcessServer", "PROC_STATE", null).payload.get("banker");
        check("Banquero: estado inicial del libro de Silberschatz es seguro", Boolean.TRUE.equals(bk.get("safe")));
        r = k.request("ProcessServer", "BANKER_REQUEST", map("pid", pids[1], "req", "1,0,2"));
        check("Banquero: solicitud segura (P1 pide 1,0,2) se concede", Boolean.TRUE.equals(r.payload.get("granted")));
        r = k.request("ProcessServer", "BANKER_REQUEST", map("pid", pids[0], "req", "0,2,0"));
        check("Banquero: solicitud insegura (P0 pide 0,2,0) se deniega", Boolean.FALSE.equals(r.payload.get("granted")));
        r = k.request("ProcessServer", "BANKER_REQUEST", map("pid", pids[0], "req", "9,9,9"));
        check("Banquero: exceder Need se deniega", Boolean.FALSE.equals(r.payload.get("granted")));

        System.out.println("== Memoria ==");
        MemoryManager mm = new MemoryManager();
        mm.configure(MemoryManager.Mode.DINAMICA, MemoryManager.Fit.FIRST, 1000, null);
        mm.allocate(1, 100); mm.allocate(2, 200); mm.allocate(3, 300); mm.allocate(4, 100);
        mm.free(2); mm.free(4);   // huecos: [100,300) y [700,1000) mas el final
        check("Dinamica: externa = libre total - mayor hueco", mm.holes() == 2 && mm.externalFragmentation() == mm.freeTotal() - mm.largestFree()
                && mm.externalFragmentation() > 0);
        mm.free(1);
        check("Dinamica: se fusionan huecos adyacentes", mm.holes() == 2);
        for (MemoryManager.Fit f : MemoryManager.Fit.values()) {
            mm.configure(MemoryManager.Mode.DINAMICA, f, 1000, null);
            mm.allocate(1, 100); mm.allocate(2, 300); mm.allocate(3, 100); mm.allocate(4, 200); mm.allocate(5, 100);
            mm.free(2); mm.free(4);   // huecos: 300@100, 200@500, 200@800
            Partition x = mm.allocate(6, 150);
            int expected = f == MemoryManager.Fit.BEST ? 500 : 100;
            check(f + "-Fit con huecos 300@100, 200@500, 200@800 y solicitud 150 -> inicio " + expected, x != null && x.start == expected);
        }
        mm.configure(MemoryManager.Mode.DINAMICA, MemoryManager.Fit.WORST, 1000, null);
        mm.allocate(1, 100); mm.allocate(2, 100); mm.allocate(3, 100); mm.free(2);
        Partition worst = mm.allocate(4, 50);
        check("Worst-Fit usa el hueco mas grande (final)", worst.start == 300);
        mm.configure(MemoryManager.Mode.DINAMICA, MemoryManager.Fit.BEST, 1000, null);
        mm.allocate(1, 100); mm.allocate(2, 100); mm.allocate(3, 100); mm.free(2);
        Partition bf = mm.allocate(4, 50);
        check("Best-Fit usa el hueco que sobra menos ([100,200))", bf.start == 100);
        mm.configure(MemoryManager.Mode.ESTATICA, MemoryManager.Fit.FIRST, 0, new int[]{64, 128, 256});
        mm.allocate(1, 50);
        check("Estatica: fragmentacion interna = particion - solicitado", mm.internalFragmentation() == 14);
        check("Estatica: no cabe mas que la particion mayor", mm.allocate(2, 300) == null);
        check("Dinamica: sin fragmentacion interna", new MemoryManager().internalFragmentation() == 0);

        System.out.println("== Integracion proceso-memoria por IPC ==");
        k = kernel();
        k.request("MemoryServer", "MEM_CONFIG", map("mode", "DINAMICA", "fit", "FIRST", "total", 200));
        int m1 = create(k, 5, 5, 150, 0, 0);
        int m2 = create(k, 5, 5, 100, 0, 0);
        check("Proceso sin memoria suficiente queda TERMINADO con motivo", m1 > 0 && m2 < 0 && pcb(k, 2).get("endReason").toString().contains("Sin memoria"));
        check("MEM_CONFIG se rechaza con memoria asignada",
                Boolean.FALSE.equals(k.request("MemoryServer", "MEM_CONFIG", map("mode", "DINAMICA", "fit", "BEST", "total", 500)).payload.get("ok")));
        boolean viaKernel = k.ipcLog().stream().anyMatch(x -> "MEM_ALLOC".equals(x.get("type")) && "ProcessServer".equals(x.get("from")) && "MemoryServer".equals(x.get("to")));
        check("La peticion MEM_ALLOC viajo como IPCMessage ProcessServer -> MemoryServer", viaKernel);
        Map<String, Object> pr = k.request("ProcessServer", "PROC_CREATE", map("burst", 0, "priority", 5, "memory", 10)).payload;
        check("Validacion: rafaga 0 se rechaza", Boolean.FALSE.equals(pr.get("ok")));

        System.out.println("== Aislamiento microkernel (RNF-01, RNF-08) ==");
        String root = "src/main/java/edu/udistrital/minikernel/";
        String ps = Files.readString(Path.of(root + "process/ProcessServer.java")), ms = Files.readString(Path.of(root + "memory/MemoryServer.java"));
        check("El paquete process no importa al paquete memory", !Files.readString(Path.of(root + "process/ProcessServer.java")).contains("minikernel.memory")
                && !Files.readString(Path.of(root + "process/BankerAlgorithm.java")).contains("minikernel.memory"));
        check("El paquete memory no importa al paquete process", !ms.contains("minikernel.process") && !ms.contains("PCB"));
        check("ProcessServer no instancia ni referencia MemoryServer/MemoryManager como tipo", !ps.matches("(?s).*(new\\s+Memory(Server|Manager)|Memory(Server|Manager)\\s+\\w+\\s*[;=]).*"));
        check("Ningun servidor usa ScriptEngine, Runtime.exec ni reflexion (RNF-07)", !ps.contains("ScriptEngine") && !ms.contains("Runtime.getRuntime")
                && !ps.contains("java.lang.reflect"));

        System.out.println("== Reproducibilidad, limites y sesiones ==");
        List<Integer> t1 = trace(), t2 = trace();
        check("RNF-04: la misma carga produce la misma traza (Gantt)", t1.equals(t2) && !t1.isEmpty());
        k = kernel(); int created = 0;
        for (int i = 0; i < 25; i++) if (create(k, 5, 5, 1, 0, 0) > 0) created++;
        check("RF-01: maximo 20 procesos simultaneos", created == 20);
        Api api = new Api();
        api.handle("POST", "/api/login", "{\"username\":\"root\",\"password\":\"root123\"}", "ses-A");
        api.handle("POST", "/api/process", "{\"burst\":\"5\",\"priority\":\"5\",\"memory\":\"10\"}", "ses-A");
        api.handle("POST", "/api/tick", "{\"n\":\"3\"}", "ses-A");
        String stA = api.handle("GET", "/api/state", null, "ses-A").json, stB = api.handle("GET", "/api/state", null, "ses-B").json;
        check("RNF-10: la sesion A tiene proceso y ticks; la sesion B esta vacia e independiente",
                stA.contains("\"clock\":3") && stA.contains("\"pid\":1") && stB.contains("\"clock\":0") && !stB.contains("\"pid\":1"));
        k = kernel(); sched(k, "RR", 2, 1);
        create(k, 4, 5, 10, 0, 0); create(k, 4, 5, 10, 0, 0); run(k, 12);
        check("RF-09: se cuentan las conmutaciones de contexto", ((Number) k.scheduler().state().get("contextSwitches")).intValue() >= 4);
        Map<String, Object> ms2 = new MemoryManager().state();
        check("RF-12: la fragmentacion se informa tambien en porcentaje", ms2.containsKey("internalPct") && ms2.containsKey("externalPct"));

        finalChecks();

        System.out.println("\n" + ok + " correctas, " + bad + " fallidas");
        if (bad > 0) System.exit(1);
    }
}
