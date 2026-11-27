package edu.udistrital.minikernel.memory;

import edu.udistrital.minikernel.kernel.IPCMessage;
import edu.udistrital.minikernel.kernel.Server;
import static edu.udistrital.minikernel.kernel.IPCMessage.map;

/** Servidor de Memoria: unico dueno del MemoryManager; se usa solo por mensajes. */
public class MemoryServer extends Server {
    private final MemoryManager manager = new MemoryManager();

    public MemoryServer() { super("MemoryServer"); }

    @Override
    public void handle(IPCMessage m) {
        switch (m.type) {
            case "MEM_ALLOC": requestAlloc(m); break;
            case "MEM_ACCESS": access(m); break;
            case "MEM_FREE": requestFree(m); break;
            case "MEM_CONFIG": guard(m, "MEM", "config", null, null, r -> config(m)); break;
            case "MEM_STATE": reply(m, manager.state()); break;
            default: log("Mensaje no soportado: " + m.type);
        }
    }

    private void requestFree(IPCMessage m) {
        manager.free(m.getInt("pid", -1));
        log("Libera memoria de PID " + m.getInt("pid", -1));
    }

    private void requestAlloc(IPCMessage m) {
        int pid = m.getInt("pid", -1), size = m.getInt("size", 0);
        Partition p = manager.allocate(pid, size, m.payload.get("owner") == null ? null : m.getStr("owner", null));
        if (p != null) {
            log("Asigna " + size + " KB a PID " + pid + " en [" + p.start + "," + (p.start + p.size) + ")");
            reply(m, map("ok", true, "pid", pid, "base", p.start, "limit", p.size));
        } else {
            int free = manager.freeTotal(), big = manager.largestFree();
            String why = size > free ? "memoria libre insuficiente (" + free + " KB)"
                    : "fragmentacion externa: " + free + " KB libres pero el mayor hueco es de " + big + " KB";
            log("Rechaza " + size + " KB para PID " + pid + ": " + why);
            reply(m, map("ok", false, "pid", pid, "error", "Sin memoria: " + why));
        }
    }

    /** Acceso a una direccion: debe caer en la region del proceso y el usuario debe poder operarla. */
    private void access(IPCMessage m) {
        int pid = m.getInt("pid", -1), addr = m.getInt("addr", -1);
        Partition p = manager.findByPid(pid);
        if (p == null) { reply(m, map("ok", false, "error", "El PID no tiene memoria asignada")); return; }
        if (addr < p.start || addr >= p.start + p.size) {
            audit("MEM_VIOLACION", "PID " + pid + " direccion " + addr + " fuera de [" + p.start + "," + (p.start + p.size) + ")", "DENEGADO");
            reply(m, map("ok", false, "violation", true, "error", "Violacion de segmento: la direccion " + addr + " esta fuera de la region [" + p.start + "," + (p.start + p.size) + ") del PID " + pid));
            return;
        }
        guard(m, "MEM", "access", p.owner, null,
                r -> reply(m, map("ok", true, "message", "Acceso permitido a la direccion " + addr + " del PID " + pid)));
    }

    private void config(IPCMessage m) {
        if (manager.hasAllocations()) {
            reply(m, map("ok", false, "error", "Hay procesos con memoria asignada; termine o reinicie primero"));
            return;
        }
        try {
            MemoryManager.Mode mode = MemoryManager.Mode.valueOf(m.getStr("mode", "DINAMICA"));
            MemoryManager.Fit fit = MemoryManager.Fit.valueOf(m.getStr("fit", "FIRST"));
            int total = m.getInt("total", 1024);
            int[] sizes = null;
            if (mode == MemoryManager.Mode.ESTATICA) {
                String[] parts = m.getStr("partitions", "").split("[,\\s]+");
                sizes = new int[parts.length];
                for (int i = 0; i < parts.length; i++) sizes[i] = Integer.parseInt(parts[i]);
                for (int s : sizes) if (s <= 0) throw new IllegalArgumentException("Particion invalida");
            } else if (total < 16) throw new IllegalArgumentException("Memoria total minima: 16 KB");
            manager.configure(mode, fit, total, sizes);
            log("Memoria configurada: " + mode + " / " + fit);
            reply(m, map("ok", true));
        } catch (RuntimeException e) {
            reply(m, map("ok", false, "error", "Configuracion invalida: " + e.getMessage()));
        }
    }
}
