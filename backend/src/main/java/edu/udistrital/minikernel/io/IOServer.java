package edu.udistrital.minikernel.io;

import static edu.udistrital.minikernel.kernel.IPCMessage.map;

import edu.udistrital.minikernel.kernel.IPCMessage;
import edu.udistrital.minikernel.kernel.Server;
import edu.udistrital.minikernel.persistence.Store;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Servidor de E/S: disco y planificacion del brazo, DMA con interrupciones y red simulada por sockets. */
public class IOServer extends Server {
    private final Map<String, DeviceDriver> drivers = new LinkedHashMap<>();

    private final Store store;
    private int cylinders = 200, heads = 4, sectors = 32, rpm = 7200, headPos = 53;
    private double seekMs = 0.2;
    private String algorithm = "SSTF";
    private final DMAController dma = new DMAController();
    private final Map<Integer, Socket> sockets = new TreeMap<>();
    private long packetsDelivered, packetsDropped;
    private Map<String, Object> lastSchedule;

    public IOServer(Store store) {
        super("IOServer");
        drivers.put("DISCO", new DiskDriver(8));
        drivers.put("RED", new NetworkDriver(2));
        this.store = store;
        Map<String, Object> d = store.loadDisk();
        if (d != null) {
            cylinders = ((Number) d.get("cylinders")).intValue(); heads = ((Number) d.get("heads")).intValue();
            sectors = ((Number) d.get("sectors")).intValue(); rpm = ((Number) d.get("rpm")).intValue();
            seekMs = ((Number) d.get("seekMs")).doubleValue(); algorithm = (String) d.get("algorithm"); headPos = ((Number) d.get("headPos")).intValue();
        } else saveDisk();
    }

    private void saveDisk() { store.saveDisk(diskMap()); }

    private Map<String, Object> diskMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("cylinders", cylinders); m.put("heads", heads); m.put("sectors", sectors); m.put("rpm", rpm);
        m.put("seekMs", seekMs); m.put("algorithm", algorithm); m.put("headPos", headPos);
        return m;
    }

    @Override
    public void handle(IPCMessage m) {
        switch (m.type) {
            case "IO_CONFIG": guard(m, "IO", "config", null, null, r -> config(m)); break;
            case "IO_DISK": guard(m, "IO", "disk", null, null, r -> disk(m)); break;
            case "IO_DMA": guard(m, "IO", "dma", null, null, r -> dmaRequest(m)); break;
            case "NET_BIND": guard(m, "IO", "net", null, null, r -> bind(m)); break;
            case "NET_SEND": guard(m, "IO", "net", null, null, r -> netSend(m)); break;
            case "NET_RECV": guard(m, "IO", "net", null, null, r -> netRecv(m)); break;
            case "IO_CLOSE": close(m.getInt("pid", -1)); break;
            case "IO_STATE": reply(m, state()); break;
            default: log("Mensaje no soportado: " + m.type);
        }
    }

    // ---- Disco ---------------------------------------------------------------------------
    private void config(IPCMessage m) {
        try {
            int c = Integer.parseInt(m.getStr("cylinders", "").trim()), h = Integer.parseInt(m.getStr("heads", "").trim());
            int s = Integer.parseInt(m.getStr("sectors", "").trim()), r = Integer.parseInt(m.getStr("rpm", "").trim());
            double seek = Double.parseDouble(m.getStr("seekMs", "").trim().replace(',', '.'));
            int hp = m.getInt("headPos", headPos);
            String alg = m.getStr("algorithm", algorithm);
            if (c < 2 || c > 5000 || h < 1 || h > 16 || s < 1 || s > 256 || r < 1000 || r > 15000 || seek < 0.01 || seek > 5)
                throw new IllegalArgumentException("Rangos: cilindros 2-5000, pistas 1-16, sectores 1-256, rpm 1000-15000, busqueda 0,01-5 ms");
            if (hp < 0 || hp >= c) throw new IllegalArgumentException("La posicion inicial del brazo debe estar entre 0 y " + (c - 1));
            if (!alg.matches("FCFS|SSTF|SCAN|C-SCAN")) throw new IllegalArgumentException("Algoritmo invalido");
            cylinders = c; heads = h; sectors = s; rpm = r; seekMs = seek; headPos = hp; algorithm = alg;
            saveDisk();
            lastSchedule = null;
            log("Disco configurado: " + c + " cilindros, " + h + " pistas, " + s + " sectores, " + r + " rpm");
            reply(m, map("ok", true));
        } catch (NumberFormatException e) {
            reply(m, map("ok", false, "error", "Parametros numericos invalidos"));
        } catch (IllegalArgumentException e) {
            reply(m, map("ok", false, "error", e.getMessage()));
        }
    }

    private void disk(IPCMessage m) {
        List<Integer> reqs = new ArrayList<>();
        try {
            for (String t : m.getStr("requests", "").trim().split("[,\\s]+")) if (!t.isEmpty()) reqs.add(Integer.parseInt(t));
        } catch (NumberFormatException e) { reply(m, map("ok", false, "error", "Use cilindros enteros separados por coma")); return; }
        if (reqs.isEmpty() || reqs.size() > 64) { reply(m, map("ok", false, "error", "Ingrese entre 1 y 64 solicitudes")); return; }
        for (int c : reqs) if (c < 0 || c >= cylinders) { reply(m, map("ok", false, "error", "Cilindro fuera de rango (0 a " + (cylinders - 1) + ")")); return; }
        int head = m.getInt("head", headPos);
        if (head < 0 || head >= cylinders) { reply(m, map("ok", false, "error", "Posicion inicial fuera de rango")); return; }
        boolean up = !"down".equalsIgnoreCase(m.getStr("dir", "up"));
        String chosen = m.getStr("algorithm", algorithm);
        if (!chosen.matches("FCFS|SSTF|SCAN|C-SCAN")) { reply(m, map("ok", false, "error", "Algoritmo invalido")); return; }
        double rot = 30000.0 / rpm, xfer = 60000.0 / (rpm * (double) sectors);
        List<Object> all = new ArrayList<>();
        for (String alg : new String[]{"FCFS", "SSTF", "SCAN", "C-SCAN"}) {
            DiskScheduler.Result r = DiskScheduler.schedule(alg, reqs, head, cylinders, up);
            double total = r.movement * seekMs + reqs.size() * (rot + xfer);
            all.add(map("algorithm", alg, "movement", r.movement, "path", r.path, "seekMs", round(r.movement * seekMs),
                    "totalMs", round(total), "chosen", alg.equals(chosen)));
        }
        lastSchedule = map("requests", reqs, "head", head, "dir", up ? "up" : "down", "chosen", chosen, "rotationalMs", round(rot),
                "transferMsPerSector", round(xfer), "results", all);
        log("Planificacion de brazo " + chosen + " sobre " + reqs.size() + " solicitudes");
        Map<String, Object> out = new LinkedHashMap<>(lastSchedule);
        out.put("ok", true);
        reply(m, out);
    }

    private static double round(double v) { return Math.round(v * 1000) / 1000.0; }

    // ---- DMA -----------------------------------------------------------------------------
    private void dmaRequest(IPCMessage m) {
        String dev = m.getStr("device", "DISCO");
        DeviceDriver drv = drivers.get(dev);
        if (drv == null) { reply(m, map("ok", false, "error", "Dispositivo desconocido: " + dev)); return; }
        int size = m.getInt("size", 0);
        int rate = drv.kbPerTick();
        int ticks = dma.enqueue(m.getInt("pid", -1), dev, m.getInt("addr", 0), size, rate);
        log("DMA: " + size + " KB de " + dev + " a RAM[" + m.getInt("addr", 0) + "] para PID " + m.getInt("pid", -1) + " (" + ticks + " ticks)");
        reply(m, map("ok", true, "ticks", ticks, "device", dev));
    }

    @Override
    public void onTick(long clock) {
        DMAController.Transfer done = dma.tick();
        if (done != null) {
            int irq = drivers.get(done.device).irq();
            send("KERNEL", "IRQ", map("irq", irq, "pid", done.pid, "device", done.device));
        }
        // la tarjeta de red transmite un paquete por tick (primer socket con datos de salida)
        for (Socket s : sockets.values()) {
            if (s.out.isEmpty()) continue;
            String[] pkt = s.out.poll();
            Socket dst = sockets.get(Integer.parseInt(pkt[0]));
            s.sent++;
            if (dst == null || dst.in.size() >= Socket.CAPACITY) { s.dropped++; packetsDropped++; log("Paquete de :" + s.port + " descartado (destino saturado o inexistente)"); }
            else { dst.in.add("desde :" + s.port + " -> " + pkt[1]); dst.received++; packetsDelivered++; send("KERNEL", "IRQ", map("irq", drivers.get("RED").irq(), "pid", 0, "device", "RED")); }
            break;
        }
    }

    // ---- Red simulada ----------------------------------------------------------------------
    private void bind(IPCMessage m) {
        int pid = m.getInt("pid", -1), port = m.getInt("port", 0);
        if (port < 1024 || port > 65535) { reply(m, map("ok", false, "error", "Puerto entre 1024 y 65535")); return; }
        if (sockets.containsKey(port)) { reply(m, map("ok", false, "error", "El puerto " + port + " ya esta en uso")); return; }
        int mine = 0;
        for (Socket s : sockets.values()) if (s.pid == pid) mine++;
        if (mine >= 4) { reply(m, map("ok", false, "error", "Maximo 4 sockets por proceso")); return; }
        sockets.put(port, new Socket(pid, port));
        log("Socket :" + port + " abierto por PID " + pid);
        reply(m, map("ok", true, "port", port));
    }

    private void netSend(IPCMessage m) {
        int pid = m.getInt("pid", -1), src = m.getInt("port", 0), dst = m.getInt("dstPort", 0);
        Socket s = sockets.get(src);
        if (s == null || s.pid != pid) { reply(m, map("ok", false, "error", "El PID no es duenio de un socket en el puerto " + src)); return; }
        if (!sockets.containsKey(dst)) { reply(m, map("ok", false, "error", "No hay socket en el puerto destino " + dst)); return; }
        if (s.out.size() >= Socket.CAPACITY) { reply(m, map("ok", false, "error", "Buffer de salida lleno (" + Socket.CAPACITY + ")")); return; }
        s.out.add(new String[]{String.valueOf(dst), m.getStr("data", "")});
        reply(m, map("ok", true, "queued", s.out.size()));
    }

    private void netRecv(IPCMessage m) {
        int pid = m.getInt("pid", -1), port = m.getInt("port", 0);
        Socket s = sockets.get(port);
        if (s == null || s.pid != pid) { reply(m, map("ok", false, "error", "El PID no es duenio de un socket en el puerto " + port)); return; }
        if (s.in.isEmpty()) { reply(m, map("ok", true, "empty", true)); return; }
        reply(m, map("ok", true, "empty", false, "data", s.in.poll()));
    }

    private void close(int pid) {
        dma.cancel(pid);
        sockets.values().removeIf(s -> s.pid == pid);
    }

    private Map<String, Object> state() {
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("disk", diskMap());
        s.put("capacityMb", Math.round(cylinders * (double) heads * sectors * 512 / 1048576.0 * 100) / 100.0);
        s.put("lastSchedule", lastSchedule);
        s.put("dma", dma.state());
        s.put("dmaRates", map("DISCO", drivers.get("DISCO").kbPerTick(), "RED", drivers.get("RED").kbPerTick()));
        List<Object> socks = new ArrayList<>();
        for (Socket k : sockets.values()) socks.add(k.toMap());
        s.put("sockets", socks);
        s.put("packetsDelivered", packetsDelivered); s.put("packetsDropped", packetsDropped);
        return s;
    }
}
