package edu.udistrital.minikernel.security;

import edu.udistrital.minikernel.persistence.Store;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Usuarios, roles y matriz de control de acceso (ACL). Persiste usuarios en el Store. */
public final class SecurityController {
    public enum Role { ROOT, STANDARD, GUEST }

    public static final class User {
        public final String username, salt, hash; public final Role role;
        User(String username, String salt, String hash, Role role) { this.username = username; this.salt = salt; this.hash = hash; this.role = role; }
    }

    public static final class Decision {
        public final boolean allowed; public final String reason;
        Decision(boolean allowed, String reason) { this.allowed = allowed; this.reason = reason; }
    }

    /** Columnas de la matriz ACL (recurso:operacion). */
    public static final List<String> OPS = List.of(
            "PROC:create", "PROC:kill", "PROC:block", "PROC:wake", "PROC:sync", "PROC:io", "PROC:config",
            "MEM:access", "MEM:config",
            "FILE:read", "FILE:write", "FILE:create", "FILE:delete", "FILE:rename", "FILE:chmod", "FILE:format",
            "IO:disk", "IO:dma", "IO:net", "IO:config", "SEC:users", "SEC:audit");

    private static final Map<Role, Set<String>> MATRIX = new LinkedHashMap<>();
    static {
        MATRIX.put(Role.ROOT, new HashSet<>(OPS));
        MATRIX.put(Role.STANDARD, new HashSet<>(Arrays.asList("PROC:create", "PROC:kill", "PROC:block", "PROC:wake", "PROC:sync", "PROC:io",
                "MEM:access", "FILE:read", "FILE:write", "FILE:create", "FILE:delete", "FILE:rename", "FILE:chmod", "IO:disk", "IO:dma", "IO:net")));
        MATRIX.put(Role.GUEST, new HashSet<>(List.of("FILE:read")));
    }

    private final Store store;
    private final Map<String, User> users = new LinkedHashMap<>();
    private final SecureRandom rnd = new SecureRandom();

    public SecurityController(Store store) {
        this.store = store;
        for (Map<String, Object> m : store.loadUsers())
            users.put((String) m.get("username"), new User((String) m.get("username"), (String) m.get("salt"), (String) m.get("hash"), Role.valueOf((String) m.get("role"))));
        if (users.isEmpty()) {
            create("root", "root123", Role.ROOT);
            create("user", "user123", Role.STANDARD);
            create("guest", "guest", Role.GUEST);
        }
    }

    static String hash(String salt, String password) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest((salt + password).getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    public String create(String username, String password, Role role) {
        if (username == null || !username.matches("[A-Za-z0-9_]{3,32}")) return "Usuario: 3 a 32 caracteres (letras, numeros o _)";
        if (password == null || password.length() < 4) return "La contrasena debe tener al menos 4 caracteres";
        if (users.containsKey(username)) return "El usuario ya existe";
        byte[] s = new byte[8]; rnd.nextBytes(s);
        StringBuilder salt = new StringBuilder();
        for (byte b : s) salt.append(String.format("%02x", b));
        User u = new User(username, salt.toString(), hash(salt.toString(), password), role);
        users.put(username, u);
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("username", username); row.put("salt", u.salt); row.put("hash", u.hash); row.put("role", role.name());
        store.saveUser(row);
        return null;
    }

    public User authenticate(String username, String password) {
        User u = users.get(username == null ? "" : username);
        if (u == null || password == null) return null;
        return u.hash.equals(hash(u.salt, password)) ? u : null;
    }

    public User user(String name) { return users.get(name); }

    /** Verifica un permiso. {@code owner} y {@code perms} (rwxrwxrwx) son opcionales. */
    public Decision check(User u, String resource, String op, String owner, String perms) {
        if (u == null) return new Decision(false, "No autenticado: inicie sesion");
        String key = resource + ":" + op;
        if (!MATRIX.get(u.role).contains(key)) return new Decision(false, "El rol " + u.role + " no tiene permiso " + key);
        if (u.role == Role.ROOT) return new Decision(true, "");
        if (perms != null && owner != null) {
            int base = u.username.equals(owner) ? 0 : (u.role == Role.STANDARD ? 3 : 6);
            char need = op.equals("read") ? 'r' : 'w';
            if (op.equals("chmod")) {
                if (!u.username.equals(owner)) return new Decision(false, "Solo el propietario o root puede cambiar permisos");
            } else if (perms.charAt(base + (need == 'r' ? 0 : 1)) != need) {
                return new Decision(false, "Permisos del archivo (" + perms + ") no permiten '" + need + "' a " + u.username);
            }
        } else if (owner != null && !u.username.equals(owner)) {
            return new Decision(false, "El recurso pertenece a " + owner + "; solo el propietario o root pueden operarlo");
        }
        return new Decision(true, "");
    }

    public List<Map<String, Object>> userList() {
        List<Map<String, Object>> l = new ArrayList<>();
        for (User u : users.values()) { Map<String, Object> m = new LinkedHashMap<>(); m.put("username", u.username); m.put("role", u.role.name()); l.add(m); }
        return l;
    }

    public Map<String, Object> matrix() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("columns", OPS);
        Map<String, Object> rows = new LinkedHashMap<>();
        for (Role r : Role.values()) { List<Boolean> row = new ArrayList<>(); for (String o : OPS) row.add(MATRIX.get(r).contains(o)); rows.put(r.name(), row); }
        m.put("roles", rows);
        return m;
    }
}
