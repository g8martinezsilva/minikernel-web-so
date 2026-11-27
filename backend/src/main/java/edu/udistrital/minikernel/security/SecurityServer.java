package edu.udistrital.minikernel.security;

import static edu.udistrital.minikernel.kernel.IPCMessage.map;

import edu.udistrital.minikernel.kernel.IPCMessage;
import edu.udistrital.minikernel.kernel.Server;
import edu.udistrital.minikernel.persistence.Store;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Servidor de Seguridad: sesion, roles, ACL y auditoria. Los demas servidores lo consultan por SEC_CHECK. */
public class SecurityServer extends Server {
    private final SecurityController controller;
    private final Store store;
    private SecurityController.User current;

    public SecurityServer(Store store) {
        super("SecurityServer");
        this.store = store;
        this.controller = new SecurityController(store);
    }

    @Override
    public void handle(IPCMessage m) {
        switch (m.type) {
            case "SEC_LOGIN": login(m); break;
            case "SEC_LOGOUT": logout(m); break;
            case "SEC_SU": su(m); break;
            case "SEC_CHECK": check(m); break;
            case "SEC_AUDIT": record(m.getStr("event", "?"), m.getStr("resource", ""), m.getStr("result", "")); break;
            case "SEC_AUDIT_QUERY": query(m); break;
            case "SEC_USER_CREATE": createUser(m); break;
            case "SEC_RESET": store.clear(); reply(m, map("ok", true)); break;
            case "SEC_STATE": reply(m, state()); break;
            default: log("Mensaje no soportado: " + m.type);
        }
    }

    private String who() { return current == null ? "anonimo" : current.username; }

    private void record(String event, String resource, String result) {
        Map<String, Object> e = new LinkedHashMap<>();
        e.put("tick", kernel.clock()); e.put("user", who()); e.put("event", event); e.put("resource", resource); e.put("result", result);
        store.appendAudit(e);
    }

    private void login(IPCMessage m) {
        SecurityController.User u = controller.authenticate(m.getStr("username", ""), m.getStr("password", ""));
        if (u == null) {
            Map<String, Object> e = new LinkedHashMap<>();
            e.put("tick", kernel.clock()); e.put("user", m.getStr("username", "?")); e.put("event", "LOGIN_FAIL"); e.put("resource", "sesion"); e.put("result", "DENEGADO");
            store.appendAudit(e);
            reply(m, map("ok", false, "error", "Credenciales invalidas"));
            return;
        }
        current = u;
        record("LOGIN_OK", "sesion", "PERMITIDO");
        reply(m, map("ok", true, "user", u.username, "role", u.role.name()));
    }

    private void logout(IPCMessage m) {
        if (current != null) record("LOGOUT", "sesion", "PERMITIDO");
        current = null;
        reply(m, map("ok", true));
    }

    /** Escalamiento de privilegios: un usuario autenticado pasa a root si conoce su contrasena. */
    private void su(IPCMessage m) {
        if (current == null) { reply(m, map("ok", false, "error", "No autenticado")); return; }
        SecurityController.User root = controller.authenticate("root", m.getStr("password", ""));
        if (root == null) {
            record("PRIV_ESCALATION_FAIL", "su root", "DENEGADO");
            reply(m, map("ok", false, "error", "Escalamiento de privilegios fallido"));
            return;
        }
        record("PRIV_ESCALATION", "su root (desde " + current.username + ")", "PERMITIDO");
        current = root;
        reply(m, map("ok", true, "user", root.username, "role", root.role.name()));
    }

    private void check(IPCMessage m) {
        String res = m.getStr("resource", ""), op = m.getStr("op", "");
        String owner = m.payload.get("owner") == null ? null : m.getStr("owner", null);
        String perms = m.payload.get("perms") == null ? null : m.getStr("perms", null);
        SecurityController.Decision d = controller.check(current, res, op, owner, perms);
        if (!d.allowed) record("ACCESO_DENEGADO", res + ":" + op, "DENEGADO");
        reply(m, map("allow", d.allowed, "reason", d.reason, "user", who(), "role", current == null ? null : current.role.name()));
    }

    private void createUser(IPCMessage m) {
        SecurityController.Decision d = controller.check(current, "SEC", "users", null, null);
        if (!d.allowed) { record("ACCESO_DENEGADO", "SEC:users", "DENEGADO"); reply(m, map("ok", false, "denied", true, "error", d.reason)); return; }
        SecurityController.Role role;
        try { role = SecurityController.Role.valueOf(m.getStr("role", "STANDARD")); }
        catch (IllegalArgumentException e) { reply(m, map("ok", false, "error", "Rol invalido")); return; }
        String err = controller.create(m.getStr("username", ""), m.getStr("password", ""), role);
        if (err != null) { reply(m, map("ok", false, "error", err)); return; }
        record("USUARIO_CREADO", m.getStr("username", "") + " (" + role + ")", "PERMITIDO");
        reply(m, map("ok", true));
    }

    private void query(IPCMessage m) {
        SecurityController.Decision d = controller.check(current, "SEC", "audit", null, null);
        if (!d.allowed) { record("ACCESO_DENEGADO", "SEC:audit", "DENEGADO"); reply(m, map("ok", false, "denied", true, "error", d.reason)); return; }
        String u = m.getStr("user", "").trim(), ev = m.getStr("event", "").trim(), res = m.getStr("result", "").trim();
        int limit = Math.max(1, Math.min(500, m.getInt("limit", 100)));
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> e : store.loadAudit(500)) {
            if (!u.isEmpty() && !String.valueOf(e.get("user")).equalsIgnoreCase(u)) continue;
            if (!ev.isEmpty() && !String.valueOf(e.get("event")).toUpperCase().contains(ev.toUpperCase())) continue;
            if (!res.isEmpty() && !String.valueOf(e.get("result")).equalsIgnoreCase(res)) continue;
            out.add(e);
        }
        out = out.subList(Math.max(0, out.size() - limit), out.size());
        reply(m, map("ok", true, "events", out));
    }

    private Map<String, Object> state() {
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("user", current == null ? null : current.username);
        s.put("role", current == null ? null : current.role.name());
        s.put("users", controller.userList());
        s.put("matrix", controller.matrix());
        s.put("audit", store.loadAudit(40));
        return s;
    }
}
