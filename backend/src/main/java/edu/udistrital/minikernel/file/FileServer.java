package edu.udistrital.minikernel.file;

import static edu.udistrital.minikernel.kernel.IPCMessage.map;

import edu.udistrital.minikernel.kernel.IPCMessage;
import edu.udistrital.minikernel.kernel.Server;
import edu.udistrital.minikernel.persistence.Store;
import java.util.List;
import java.util.Map;

/** Servidor de Archivos: unico dueno del FileManager. Cada operacion pasa por el control de acceso. */
public class FileServer extends Server {
    private final FileManager fm = new FileManager();
    private final Store store;

    public FileServer(Store store) {
        super("FileServer");
        this.store = store;
        Map<String, Object> cfg = store.loadFsConfig();
        List<Map<String, Object>> rows = store.loadFsNodes();
        if (cfg != null && !rows.isEmpty()) fm.load(cfg, rows);
        else persist();
    }

    private void persist() { store.saveFs(fm.config(), fm.rows()); }

    @Override
    public void handle(IPCMessage m) {
        String path = m.getStr("path", "");
        switch (m.type) {
            case "FS_CREATE": create(m, path); break;
            case "FS_READ": onNode(m, path, "read", false, n -> reply(m, map("ok", true, "path", path, "dir", n.dir, "content", fm.read(path)))); break;
            case "FS_WRITE": onNode(m, path, "write", false, n -> {
                String err = fm.write(path, m.getStr("data", ""), kernel.clock());
                done(m, err);
            }); break;
            case "FS_RENAME": onNode(m, path, "rename", true, n -> done(m, fm.rename(path, m.getStr("name", ""), kernel.clock()))); break;
            case "FS_DELETE": onNode(m, path, "delete", true, n -> done(m, fm.delete(path, kernel.clock()))); break;
            case "FS_CHMOD": onNode(m, path, "chmod", false, n -> done(m, fm.chmod(path, m.getStr("perms", ""), kernel.clock()))); break;
            case "FS_FORMAT": guard(m, "FILE", "format", null, null, r -> {
                int bs = m.getInt("blockSize", -1), tb = m.getInt("totalBlocks", -1);
                done(m, fm.format(m.getStr("type", "FAT"), bs, tb, kernel.clock()));
            }); break;
            case "FS_STATE": reply(m, fm.state()); break;
            default: log("Mensaje no soportado: " + m.type);
        }
    }

    private void create(IPCMessage m, String path) {
        FileNode parent = fm.parentOf(path);
        if (parent == null || !parent.dir) { reply(m, map("ok", false, "error", "El directorio padre no existe")); return; }
        guard(m, "FILE", "create", parent.owner, parent.perms, r -> {
            boolean dir = "DIR".equalsIgnoreCase(m.getStr("type", "FILE"));
            String owner = r.getStr("user", "?");
            done(m, fm.create(path, dir, owner, m.getStr("perms", dir ? "rwxr-xr-x" : "rw-r--r--"), kernel.clock()));
        });
    }

    /** Resuelve el nodo (o su padre si {@code onParent}) y solicita el permiso antes de operar. */
    private void onNode(IPCMessage m, String path, String op, boolean onParent, java.util.function.Consumer<FileNode> action) {
        FileNode n = fm.resolve(path);
        if (n == null) { reply(m, map("ok", false, "error", "No existe: " + path)); return; }
        FileNode target = onParent && n.id != 0 ? fm.parentOf(path) : n;
        guard(m, "FILE", op, target.owner, target.perms, r -> action.accept(n));
    }

    private void done(IPCMessage m, String err) {
        if (err != null) { reply(m, map("ok", false, "error", err)); return; }
        persist();
        reply(m, map("ok", true));
    }
}
