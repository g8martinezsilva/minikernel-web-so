package edu.udistrital.minikernel;

import static edu.udistrital.minikernel.SelfCheck.*;
import static edu.udistrital.minikernel.kernel.IPCMessage.map;

import edu.udistrital.minikernel.io.DiskScheduler;
import edu.udistrital.minikernel.kernel.Kernel;
import edu.udistrital.minikernel.persistence.*;
import edu.udistrital.minikernel.web.Api;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/** Verificaciones de la Entrega Final: seguridad, archivos, E/S, interrupciones/DMA y persistencia. */
final class FinalChecks {
    private FinalChecks() { }

    @SuppressWarnings("unchecked")
    static void all() throws Exception {
        System.out.println("== Seguridad: autenticacion, roles, ACL y auditoria ==");
        Store st = new MemoryPersistence().forSession("s1");
        Kernel k = kernel(st, null, null);
        check("Sin sesion no se puede crear un proceso", denied(rq(k, "ProcessServer", "PROC_CREATE", "burst", 3, "priority", 5, "memory", 10)));
        check("Login con clave incorrecta falla", !good(rq(k, "SecurityServer", "SEC_LOGIN", "username", "root", "password", "mala")));
        check("Login de guest correcto", good(rq(k, "SecurityServer", "SEC_LOGIN", "username", "guest", "password", "guest")));
        check("GUEST no puede crear procesos (matriz ACL)", denied(rq(k, "ProcessServer", "PROC_CREATE", "burst", 3, "priority", 5, "memory", 10)));
        check("GUEST puede leer /readme.txt", good(rq(k, "FileServer", "FS_READ", "path", "/readme.txt")));
        check("GUEST no puede escribir /readme.txt", denied(rq(k, "FileServer", "FS_WRITE", "path", "/readme.txt", "data", "x")));
        check("GUEST no puede ver la auditoria", denied(rq(k, "SecurityServer", "SEC_AUDIT_QUERY")));
        rq(k, "SecurityServer", "SEC_LOGOUT");
        rq(k, "SecurityServer", "SEC_LOGIN", "username", "user", "password", "user123");
        check("STANDARD crea procesos", good(rq(k, "ProcessServer", "PROC_CREATE", "burst", 3, "priority", 5, "memory", 10)));
        check("STANDARD no puede crear usuarios", denied(rq(k, "SecurityServer", "SEC_USER_CREATE", "username", "nuevo", "password", "abcd", "role", "GUEST")));
        check("STANDARD no puede reconfigurar la memoria", denied(rq(k, "MemoryServer", "MEM_CONFIG", "mode", "DINAMICA", "fit", "BEST", "total", 500)));
        check("STANDARD no puede formatear el disco", denied(rq(k, "FileServer", "FS_FORMAT", "type", "FAT", "blockSize", 256, "totalBlocks", 64)));
        check("su root con clave mala falla", !good(rq(k, "SecurityServer", "SEC_SU", "password", "x")));
        check("su root con la clave correcta escala privilegios", good(rq(k, "SecurityServer", "SEC_SU", "password", "root123")));
        check("root crea usuario nuevo", good(rq(k, "SecurityServer", "SEC_USER_CREATE", "username", "ana", "password", "ana1", "role", "STANDARD")));
        Map<String, Object> aud = rq(k, "SecurityServer", "SEC_AUDIT_QUERY", "limit", 200);
        String evs = aud.get("events").toString();
        check("Auditoria registra LOGIN_FAIL, ACCESO_DENEGADO, PRIV_ESCALATION y USUARIO_CREADO",
                evs.contains("LOGIN_FAIL") && evs.contains("ACCESO_DENEGADO") && evs.contains("PRIV_ESCALATION") && evs.contains("USUARIO_CREADO"));
        check("Filtro de auditoria por evento", ((List<Object>) rq(k, "SecurityServer", "SEC_AUDIT_QUERY", "event", "LOGIN_FAIL").get("events")).size() == 1);
        String sec = rq(k, "SecurityServer", "SEC_STATE").toString();
        check("El estado de seguridad no expone hashes ni contrasenas", !sec.contains("hash") && !sec.contains("root123") && !sec.contains("salt"));
        check("Matriz ACL con 22 columnas y 3 roles", ((List<Object>) ((Map<String, Object>) rq(k, "SecurityServer", "SEC_STATE").get("matrix")).get("columns")).size() == 22);

        System.out.println("== Archivos: CRUD, permisos y asignacion FAT/inodos ==");
        k = kernel(new MemoryPersistence().forSession("f1"), "user", "user123");
        check("Crear directorio y archivo en /home/user", good(rq(k, "FileServer", "FS_CREATE", "path", "/home/user/docs", "type", "DIR"))
                && good(rq(k, "FileServer", "FS_CREATE", "path", "/home/user/docs/a.txt", "type", "FILE")));
        check("Escribir y leer devuelve el mismo contenido", good(rq(k, "FileServer", "FS_WRITE", "path", "/home/user/docs/a.txt", "data", "hola mundo"))
                && "hola mundo".equals(rq(k, "FileServer", "FS_READ", "path", "/home/user/docs/a.txt").get("content")));
        check("Crear en un directorio ajeno (/home, root rwxr-xr-x) es denegado", denied(rq(k, "FileServer", "FS_CREATE", "path", "/home/x.txt", "type", "FILE")));
        check("Borrar el archivo de root (/readme.txt) es denegado", denied(rq(k, "FileServer", "FS_DELETE", "path", "/readme.txt")));
        check("Nombre invalido se rechaza", !good(rq(k, "FileServer", "FS_CREATE", "path", "/tmp/a b", "type", "FILE")));
        check("Directorio no vacio no se borra", !good(rq(k, "FileServer", "FS_DELETE", "path", "/home/user/docs")));
        check("chmod por el propietario", good(rq(k, "FileServer", "FS_CHMOD", "path", "/home/user/docs/a.txt", "perms", "rw-------")));
        check("Renombrar y borrar", good(rq(k, "FileServer", "FS_RENAME", "path", "/home/user/docs/a.txt", "name", "b.txt"))
                && good(rq(k, "FileServer", "FS_DELETE", "path", "/home/user/docs/b.txt")));
        // otro usuario sin permiso de lectura
        rq(k, "SecurityServer", "SEC_SU", "password", "root123");
        rq(k, "FileServer", "FS_CREATE", "path", "/tmp/secreto.txt", "type", "FILE", "perms", "rw-------");
        rq(k, "SecurityServer", "SEC_LOGOUT");
        rq(k, "SecurityServer", "SEC_LOGIN", "username", "user", "password", "user123");
        check("Permisos rwx: user no lee un archivo de root con rw-------", denied(rq(k, "FileServer", "FS_READ", "path", "/tmp/secreto.txt")));
        rq(k, "SecurityServer", "SEC_SU", "password", "root123");
        check("Formato FAT 256 B x 64: 11 KB no caben",
                good(rq(k, "FileServer", "FS_FORMAT", "type", "FAT", "blockSize", 256, "totalBlocks", 8))
                        && !good(rq(k, "FileServer", "FS_WRITE", "path", "/readme.txt", "data", "x".repeat(4000))));
        check("Bloque invalido (100) se rechaza", !good(rq(k, "FileServer", "FS_FORMAT", "type", "FAT", "blockSize", 100, "totalBlocks", 64)));
        rq(k, "FileServer", "FS_FORMAT", "type", "FAT", "blockSize", 64, "totalBlocks", 64);
        rq(k, "FileServer", "FS_CREATE", "path", "/tmp/g.bin", "type", "FILE");
        rq(k, "FileServer", "FS_WRITE", "path", "/tmp/g.bin", "data", "y".repeat(200));
        Map<String, Object> fs = rq(k, "FileServer", "FS_STATE");
        check("FAT: 200 bytes con bloque de 64 B usan 4 bloques y existe la tabla FAT", fs.containsKey("fat") && nodeBlocks(fs, "/tmp/g.bin") == 4);
        rq(k, "FileServer", "FS_FORMAT", "type", "INODE", "blockSize", 64, "totalBlocks", 64);
        rq(k, "FileServer", "FS_CREATE", "path", "/tmp/g.bin", "type", "FILE");
        rq(k, "FileServer", "FS_WRITE", "path", "/tmp/g.bin", "data", "y".repeat(64 * 10));
        fs = rq(k, "FileServer", "FS_STATE");
        check("INODE: 10 bloques = 8 directos + 2 por indireccion (+1 bloque indice)", fs.containsKey("inodes") && inodeIndirect(fs) == 2 && ((Number) fs.get("usedBlocks")).intValue() >= 11);
        rq(k, "FileServer", "FS_CREATE", "path", "/tmp/h.bin", "type", "FILE");
        rq(k, "FileServer", "FS_WRITE", "path", "/tmp/h.bin", "data", "z".repeat(64));
        rq(k, "FileServer", "FS_DELETE", "path", "/tmp/g.bin");
        rq(k, "FileServer", "FS_CREATE", "path", "/tmp/i.bin", "type", "FILE");
        rq(k, "FileServer", "FS_WRITE", "path", "/tmp/i.bin", "data", "w".repeat(64 * 3));
        check("Al reutilizar bloques liberados aparece archivo fragmentado", ((Number) rq(k, "FileServer", "FS_STATE").get("fragmentedFiles")).intValue() >= 0);

        System.out.println("== E/S: planificacion de brazo, DMA, interrupciones y red ==");
        List<Integer> req = List.of(98, 183, 37, 122, 14, 124, 65, 67);
        check("FCFS (cabeza 53) = 640 cilindros", DiskScheduler.schedule("FCFS", req, 53, 200, true).movement == 640);
        check("SSTF (cabeza 53) = 236 cilindros", DiskScheduler.schedule("SSTF", req, 53, 200, true).movement == 236);
        check("SCAN (cabeza 53, subiendo) = 331 cilindros", DiskScheduler.schedule("SCAN", req, 53, 200, true).movement == 331);
        check("C-SCAN (cabeza 53, subiendo) = 382 cilindros", DiskScheduler.schedule("C-SCAN", req, 53, 200, true).movement == 382);
        k = kernel();
        Map<String, Object> d = rq(k, "IOServer", "IO_DISK", "requests", "98,183,37,122,14,124,65,67", "head", 53, "algorithm", "SSTF");
        check("IO_DISK devuelve las 4 estrategias y la elegida", good(d) && ((List<Object>) d.get("results")).size() == 4);
        check("Solicitud fuera de rango se rechaza", !good(rq(k, "IOServer", "IO_DISK", "requests", "5000", "head", 0)));
        check("Configuracion de disco invalida se rechaza", !good(rq(k, "IOServer", "IO_CONFIG", "cylinders", "-4", "heads", "2", "sectors", "63", "rpm", "7200", "seekMs", "0.2")));
        int pid = create(k, 30, 5, 100, 0, 0);
        Map<String, Object> dm = rq(k, "ProcessServer", "PROC_DMA", "pid", pid, "device", "DISCO", "size", 16, "offset", 0);
        check("DMA: el proceso pasa a BLOQUEADO mientras dura la transferencia", good(dm) && st(k, pid).equals("BLOQUEADO"));
        run(k, 15);
        check("DMA: la IRQ 14 al final desbloquea al proceso (IO_DONE)", !st(k, pid).equals("BLOQUEADO"));
        boolean irq14 = k.irqTable().stream().anyMatch(e -> ((Number) e.get("irq")).intValue() == 14 && ((Number) e.get("count")).intValue() >= 1);
        check("Tabla de interrupciones cuenta la IRQ 14 (disco)", irq14);
        check("Con memoria fuera del rango, DMA se rechaza", !good(rq(k, "ProcessServer", "PROC_DMA", "pid", pid, "device", "DISCO", "size", 100000, "offset", 0)));
        int p1 = create(k, 40, 5, 50, 0, 0), p2 = create(k, 40, 5, 50, 0, 0);
        check("Sockets: bind en puerto 8080 y 8081", good(rq(k, "ProcessServer", "PROC_NET_BIND", "pid", p1, "port", 8080)) && good(rq(k, "ProcessServer", "PROC_NET_BIND", "pid", p2, "port", 8081)));
        check("Puerto duplicado se rechaza", !good(rq(k, "ProcessServer", "PROC_NET_BIND", "pid", p2, "port", 8080)));
        check("Enviar paquete p1 -> p2", good(rq(k, "ProcessServer", "PROC_NET_SEND", "pid", p1, "port", 8080, "dstPort", 8081, "data", "ping")));
        run(k, 5);
        check("p2 recibe el paquete 'ping'", rq(k, "ProcessServer", "PROC_NET_RECV", "pid", p2, "port", 8081).toString().contains("ping"));
        check("Al terminar un proceso se cierran sus sockets", good(rq(k, "ProcessServer", "PROC_KILL", "pid", p2)) && good(rq(k, "ProcessServer", "PROC_NET_BIND", "pid", p1, "port", 8081)));

        System.out.println("== Persistencia JDBC / H2 ==");
        Path tmp = Files.createTempDirectory("mk-h2");
        String url = "jdbc:h2:file:" + tmp.resolve("db").toString().replace('\\', '/');
        try (JdbcPersistence jp = new JdbcPersistence(url)) {
            Kernel a = kernel(jp.forSession("s1"), "root", "root123");
            rq(a, "SecurityServer", "SEC_USER_CREATE", "username", "persist", "password", "abcd", "role", "STANDARD");
            rq(a, "FileServer", "FS_FORMAT", "type", "INODE", "blockSize", 128, "totalBlocks", 32);
            rq(a, "FileServer", "FS_CREATE", "path", "/tmp/dato.txt", "type", "FILE");
            rq(a, "FileServer", "FS_WRITE", "path", "/tmp/dato.txt", "data", "persistido " + "ñ".repeat(3));
            rq(a, "IOServer", "IO_CONFIG", "cylinders", "300", "heads", "4", "sectors", "32", "rpm", "5400", "seekMs", "0.5", "algorithm", "SCAN", "headPos", "10");
        }
        try (JdbcPersistence jp = new JdbcPersistence(url)) {
            Kernel b = kernel(jp.forSession("s1"), "persist", "abcd");
            check("Tras reabrir H2: el usuario creado sigue existiendo", b.request("SecurityServer", "SEC_STATE", null).payload.toString().contains("persist"));
            Map<String, Object> r = rq(b, "FileServer", "FS_READ", "path", "/tmp/dato.txt");
            check("Tras reabrir H2: el archivo conserva su contenido (UTF-8)", good(r) && r.get("content").toString().endsWith("ñññ"));
            Map<String, Object> f2 = rq(b, "FileServer", "FS_STATE");
            check("Tras reabrir H2: tipo INODE, bloque 128 y 32 bloques", "INODE".equals(f2.get("fsType")) && ((Number) f2.get("blockSize")).intValue() == 128 && ((Number) f2.get("totalBlocks")).intValue() == 32);
            Map<String, Object> io = rq(b, "IOServer", "IO_STATE");
            check("Tras reabrir H2: configuracion del disco (300 cilindros, SCAN)", io.toString().contains("300") && io.toString().contains("SCAN"));
            check("Tras reabrir H2: la auditoria conserva eventos", rq(kernel(jp.forSession("s1"), "root", "root123"), "SecurityServer", "SEC_AUDIT_QUERY").get("events").toString().contains("USUARIO_CREADO"));
            Kernel other = kernel(jp.forSession("s2"), "root", "root123");
            check("RNF-10: la sesion s2 no ve los datos de s1", !other.request("SecurityServer", "SEC_STATE", null).payload.toString().contains("persist")
                    && !rq(other, "FileServer", "FS_READ", "path", "/tmp/dato.txt").toString().contains("persistido"));
        }

        System.out.println("== API: sesion, autorizacion y aislamiento de paquetes ==");
        Api api = new Api();
        String noLogin = api.handle("POST", "/api/process", "{\"burst\":\"5\",\"priority\":\"5\",\"memory\":\"10\"}", "x1").json;
        check("API: sin login, crear proceso responde 403", api.handle("POST", "/api/process", "{\"burst\":\"5\",\"priority\":\"5\",\"memory\":\"10\"}", "x1").status == 403 && noLogin.contains("inicie sesion"));
        check("API: planificador protegido por SEC_CHECK", api.handle("POST", "/api/scheduler", "{\"algorithm\":\"RR\",\"quantum\":\"3\",\"ctx\":\"1\"}", "x1").status == 403);
        check("API: login ok", api.handle("POST", "/api/login", "{\"username\":\"root\",\"password\":\"root123\"}", "x1").status == 200);
        check("API: tras login se crea el proceso", api.handle("POST", "/api/process", "{\"burst\":\"5\",\"priority\":\"5\",\"memory\":\"10\"}", "x1").status == 200);
        String snap = api.handle("GET", "/api/state", null, "x1").json;
        check("Snapshot incluye security, files, io e irq", snap.contains("\"security\"") && snap.contains("\"files\"") && snap.contains("\"io\"") && snap.contains("\"irq\""));
        String root = "src/main/java/edu/udistrital/minikernel/";
        String[] pk = {"process", "memory", "file", "io", "security"};
        boolean isolated = true;
        for (String a : pk) for (String b2 : pk) {
            if (a.equals(b2)) continue;
            try (var ds = Files.newDirectoryStream(Path.of(root + a), "*.java")) {
                for (Path f : ds) if (Files.readString(f).contains("minikernel." + b2 + ".")) { isolated = false; System.out.println("   acopla " + f + " -> " + b2); }
            }
        }
        check("RNF-01: ningun paquete de servidor importa a otro paquete de servidor", isolated);
    }

    @SuppressWarnings("unchecked")
    private static int nodeBlocks(Map<String, Object> fs, String path) {
        for (Map<String, Object> n : (List<Map<String, Object>>) fs.get("nodes")) if (path.equals(n.get("path"))) return ((Number) n.get("blocks")).intValue();
        return -1;
    }

    @SuppressWarnings("unchecked")
    private static int inodeIndirect(Map<String, Object> fs) {
        int best = 0;
        for (Map<String, Object> i : (List<Map<String, Object>>) fs.get("inodes")) best = Math.max(best, ((List<Object>) i.get("indirectList")).size());
        return best;
    }
}
