package edu.udistrital.minikernel.file;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Sistema de archivos jerarquico sobre bloques: asignacion tipo FAT o tipo inodos (8 punteros directos + 1 indirecto). */
public final class FileManager {
    public static final int DIRECT = 8;
    private String fsType = "FAT";
    private int blockSize = 256, totalBlocks = 64, nextId = 1;
    private int[] blockOwner = new int[64];    // 0 libre; en otro caso id del nodo
    private final Map<Integer, FileNode> nodes = new LinkedHashMap<>();

    public FileManager() { format("FAT", 256, 64, 0); }

    public String fsType() { return fsType; }
    public int blockSize() { return blockSize; }
    public int totalBlocks() { return totalBlocks; }

    /** Formatea: borra todo y crea la estructura inicial. */
    public String format(String type, int blockSize, int totalBlocks, long tick) {
        if (!type.equals("FAT") && !type.equals("INODE")) return "Tipo de sistema de archivos invalido (FAT o INODE)";
        if (Arrays.binarySearch(new int[]{64, 128, 256, 512, 1024, 2048, 4096}, blockSize) < 0) return "Tamano de bloque: 64, 128, 256, 512, 1024, 2048 o 4096 bytes";
        if (totalBlocks < 8 || totalBlocks > 4096) return "Numero de bloques entre 8 y 4096";
        this.fsType = type; this.blockSize = blockSize; this.totalBlocks = totalBlocks;
        blockOwner = new int[totalBlocks]; nodes.clear(); nextId = 1;
        nodes.put(0, new FileNode(0, -1, "", true, "root", "rwxr-xr-x", tick));
        mk("/", "home", true, "root", "rwxr-xr-x", tick);
        mk("/home", "user", true, "user", "rwxr-x---", tick);
        mk("/", "tmp", true, "root", "rwxrwxrwx", tick);
        mk("/", "readme.txt", false, "root", "rw-r--r--", tick);
        write("/readme.txt", "Minikernel Web: simulador de microkernel (Sistemas Operativos, Universidad Distrital).", tick);
        return null;
    }

    private void mk(String parent, String name, boolean dir, String owner, String perms, long tick) {
        FileNode p = resolve(parent);
        FileNode n = new FileNode(nextId++, p.id, name, dir, owner, perms, tick);
        nodes.put(n.id, n);
    }

    // ---- rutas ---------------------------------------------------------------------------
    public FileNode resolve(String path) {
        if (path == null || !path.startsWith("/")) return null;
        FileNode cur = nodes.get(0);
        for (String part : path.split("/")) {
            if (part.isEmpty()) continue;
            FileNode next = null;
            for (FileNode n : nodes.values()) if (n.parentId == cur.id && n.name.equals(part)) { next = n; break; }
            if (next == null || !cur.dir) return null;
            cur = next;
        }
        return cur;
    }

    public String pathOf(FileNode n) {
        if (n.id == 0) return "/";
        StringBuilder sb = new StringBuilder();
        for (FileNode c = n; c.id != 0; c = nodes.get(c.parentId)) sb.insert(0, "/" + c.name);
        return sb.toString();
    }

    public FileNode parentOf(String path) {
        int i = path.lastIndexOf('/');
        if (i < 0) return null;
        return resolve(i == 0 ? "/" : path.substring(0, i));
    }

    public static String baseName(String path) { return path.substring(path.lastIndexOf('/') + 1); }

    static boolean validName(String n) { return n.matches("[A-Za-z0-9._-]{1,32}") && !n.equals(".") && !n.equals(".."); }

    // ---- operaciones -----------------------------------------------------------------------
    public String create(String path, boolean dir, String owner, String perms, long tick) {
        FileNode parent = parentOf(path);
        String name = baseName(path);
        if (parent == null || !parent.dir) return "El directorio padre no existe";
        if (!validName(name)) return "Nombre invalido (1-32 caracteres: letras, numeros, . _ -)";
        if (resolve(path) != null) return "Ya existe: " + path;
        if (!perms.matches("[r-][w-][x-][r-][w-][x-][r-][w-][x-]")) return "Permisos invalidos (formato rwxr-xr-x)";
        FileNode n = new FileNode(nextId++, parent.id, name, dir, owner, perms, tick);
        nodes.put(n.id, n);
        parent.modified = tick;
        return null;
    }

    public String read(String path) {
        FileNode n = resolve(path);
        if (n == null) return null;
        if (n.dir) {
            StringBuilder sb = new StringBuilder();
            for (FileNode c : nodes.values()) if (c.parentId == n.id) sb.append(c.dir ? c.name + "/" : c.name).append('\n');
            return sb.toString();
        }
        return n.content;
    }

    /** Reemplaza el contenido; si no hay bloques suficientes no cambia nada. */
    public String write(String path, String data, long tick) {
        FileNode n = resolve(path);
        if (n == null) return "No existe: " + path;
        if (n.dir) return "Es un directorio";
        int bytes = data.getBytes(StandardCharsets.UTF_8).length;
        int need = (bytes + blockSize - 1) / blockSize;
        boolean needIndex = fsType.equals("INODE") && need > DIRECT;
        int total = need + (needIndex ? 1 : 0);
        int freeAfterRelease = free() + n.blocks.size() + (n.indirect >= 0 ? 1 : 0);
        if (total > freeAfterRelease) return "Disco lleno: se necesitan " + total + " bloques y hay " + freeAfterRelease + " disponibles";
        release(n);
        n.blocks = alloc(n.id, need);
        n.indirect = needIndex ? alloc(n.id, 1).get(0) : -1;
        n.content = data; n.size = bytes; n.modified = tick;
        return null;
    }

    public String rename(String path, String newName, long tick) {
        FileNode n = resolve(path);
        if (n == null || n.id == 0) return "No existe o no se puede renombrar";
        if (!validName(newName)) return "Nombre invalido";
        for (FileNode c : nodes.values()) if (c.parentId == n.parentId && c.name.equals(newName) && c != n) return "Ya existe un elemento con ese nombre";
        n.name = newName; n.modified = tick;
        return null;
    }

    public String delete(String path, long tick) {
        FileNode n = resolve(path);
        if (n == null || n.id == 0) return "No existe o no se puede eliminar";
        if (n.dir) for (FileNode c : nodes.values()) if (c.parentId == n.id) return "El directorio no esta vacio";
        release(n);
        nodes.remove(n.id);
        FileNode p = nodes.get(n.parentId);
        if (p != null) p.modified = tick;
        return null;
    }

    public String chmod(String path, String perms, long tick) {
        FileNode n = resolve(path);
        if (n == null) return "No existe: " + path;
        if (!perms.matches("[r-][w-][x-][r-][w-][x-][r-][w-][x-]")) return "Permisos invalidos (formato rwxr-xr-x)";
        n.perms = perms; n.modified = tick;
        return null;
    }

    // ---- bloques ---------------------------------------------------------------------------
    public int free() { int f = 0; for (int o : blockOwner) if (o == 0) f++; return f; }

    private List<Integer> alloc(int owner, int count) {
        List<Integer> l = new ArrayList<>();
        for (int i = 0; i < totalBlocks && l.size() < count; i++) if (blockOwner[i] == 0) { blockOwner[i] = owner; l.add(i); }
        return l;
    }

    private void release(FileNode n) {
        for (int b : n.blocks) blockOwner[b] = 0;
        if (n.indirect >= 0) blockOwner[n.indirect] = 0;
        n.blocks = new ArrayList<>(); n.indirect = -1;
    }

    /** Numero de archivos cuyos bloques no son contiguos. */
    public int fragmentedFiles() {
        int f = 0;
        for (FileNode n : nodes.values()) {
            for (int i = 1; i < n.blocks.size(); i++) if (n.blocks.get(i) != n.blocks.get(i - 1) + 1) { f++; break; }
        }
        return f;
    }

    public long internalWaste() {
        long w = 0;
        for (FileNode n : nodes.values()) if (!n.dir && !n.blocks.isEmpty()) w += (long) n.blocks.size() * blockSize - n.size;
        return w;
    }

    // ---- vista y persistencia ----------------------------------------------------------------
    public Map<String, Object> state() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("fsType", fsType); m.put("blockSize", blockSize); m.put("totalBlocks", totalBlocks);
        m.put("freeBlocks", free()); m.put("usedBlocks", totalBlocks - free());
        m.put("fragmentedFiles", fragmentedFiles()); m.put("internalWasteBytes", internalWaste());
        List<Object> list = new ArrayList<>();
        List<FileNode> sorted = new ArrayList<>(nodes.values());
        sorted.sort((a, b) -> pathOf(a).compareTo(pathOf(b)));
        for (FileNode n : sorted) {
            Map<String, Object> e = new LinkedHashMap<>();
            String p = pathOf(n);
            e.put("id", n.id); e.put("path", p); e.put("name", n.id == 0 ? "/" : n.name); e.put("type", n.dir ? "DIR" : "FILE");
            e.put("depth", n.id == 0 ? 0 : p.split("/").length - 1);
            e.put("size", n.size); e.put("blocks", n.blocks.size()); e.put("owner", n.owner); e.put("perms", n.perms);
            e.put("created", n.created); e.put("modified", n.modified);
            list.add(e);
        }
        m.put("nodes", list);
        m.put("blockMap", Arrays.stream(blockOwner).boxed().toArray());
        if (fsType.equals("FAT")) {
            int[] fat = new int[totalBlocks];
            Arrays.fill(fat, -2);   // -2 libre, -1 fin de cadena
            for (FileNode n : nodes.values()) for (int i = 0; i < n.blocks.size(); i++) fat[n.blocks.get(i)] = i + 1 < n.blocks.size() ? n.blocks.get(i + 1) : -1;
            m.put("fat", Arrays.stream(fat).boxed().toArray());
        } else {
            List<Object> inodes = new ArrayList<>();
            for (FileNode n : nodes.values()) {
                if (n.dir && n.blocks.isEmpty()) { inodes.add(IPCMapHelper.of("inode", n.id, "direct", List.of(), "indirect", -1, "indirectList", List.of())); continue; }
                List<Integer> direct = new ArrayList<>(n.blocks.subList(0, Math.min(DIRECT, n.blocks.size())));
                List<Integer> ind = n.blocks.size() > DIRECT ? new ArrayList<>(n.blocks.subList(DIRECT, n.blocks.size())) : new ArrayList<>();
                inodes.add(IPCMapHelper.of("inode", n.id, "direct", direct, "indirect", n.indirect, "indirectList", ind));
            }
            m.put("inodes", inodes);
        }
        return m;
    }

    public Map<String, Object> config() {
        Map<String, Object> c = new LinkedHashMap<>();
        c.put("fsType", fsType); c.put("blockSize", blockSize); c.put("totalBlocks", totalBlocks);
        return c;
    }

    public List<Map<String, Object>> rows() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (FileNode n : nodes.values()) {
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("id", n.id); r.put("parentId", n.parentId); r.put("name", n.name); r.put("type", n.dir ? "DIR" : "FILE"); r.put("size", n.size);
            r.put("created", n.created); r.put("modified", n.modified); r.put("owner", n.owner); r.put("perms", n.perms); r.put("content", n.content);
            r.put("indirect", n.indirect); r.put("blocks", new ArrayList<>(n.blocks));
            out.add(r);
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    public void load(Map<String, Object> cfg, List<Map<String, Object>> rows) {
        fsType = (String) cfg.get("fsType"); blockSize = ((Number) cfg.get("blockSize")).intValue(); totalBlocks = ((Number) cfg.get("totalBlocks")).intValue();
        blockOwner = new int[totalBlocks]; nodes.clear(); nextId = 1;
        for (Map<String, Object> r : rows) {
            int id = ((Number) r.get("id")).intValue();
            FileNode n = new FileNode(id, ((Number) r.get("parentId")).intValue(), (String) r.get("name"), "DIR".equals(r.get("type")),
                    (String) r.get("owner"), (String) r.get("perms"), ((Number) r.get("created")).longValue());
            n.size = ((Number) r.get("size")).intValue(); n.modified = ((Number) r.get("modified")).longValue();
            n.content = (String) r.get("content"); n.indirect = ((Number) r.get("indirect")).intValue();
            n.blocks = new ArrayList<>((List<Integer>) r.get("blocks"));
            for (int b : n.blocks) blockOwner[b] = id;
            if (n.indirect >= 0) blockOwner[n.indirect] = id;
            nodes.put(id, n);
            nextId = Math.max(nextId, id + 1);
        }
    }

    /** Pequena utilidad para construir mapas ordenados sin depender de otros paquetes. */
    static final class IPCMapHelper {
        static Map<String, Object> of(Object... kv) {
            Map<String, Object> m = new LinkedHashMap<>();
            for (int i = 0; i + 1 < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
            return m;
        }
    }
}
