package edu.udistrital.minikernel.persistence;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Persistencia relacional con JDBC sobre H2 (modo archivo o en memoria). Esquema en el informe, seccion de modelo relacional. */
public class JdbcPersistence implements Persistence, AutoCloseable {
    private final Connection conn;

    /** @param url por ejemplo jdbc:h2:file:./data/minikernel o jdbc:h2:mem:test;DB_CLOSE_DELAY=-1 */
    public JdbcPersistence(String url) {
        try {
            conn = DriverManager.getConnection(url, "sa", "");
            createSchema();
        } catch (SQLException e) {
            throw new IllegalStateException("No se pudo abrir la base de datos: " + e.getMessage(), e);
        }
    }

    private void createSchema() throws SQLException {
        String[] ddl = {
            "CREATE TABLE IF NOT EXISTS users(session_id VARCHAR(64) NOT NULL, username VARCHAR(32) NOT NULL,"
                + " salt VARCHAR(32) NOT NULL, pass_hash VARCHAR(64) NOT NULL,"
                + " role VARCHAR(10) NOT NULL CHECK (role IN ('ROOT','STANDARD','GUEST')), PRIMARY KEY(session_id, username))",
            "CREATE TABLE IF NOT EXISTS audit_log(id BIGINT AUTO_INCREMENT PRIMARY KEY, session_id VARCHAR(64) NOT NULL,"
                + " tick BIGINT NOT NULL, username VARCHAR(32), event VARCHAR(40) NOT NULL, resource VARCHAR(160), outcome VARCHAR(16) NOT NULL)",
            "CREATE INDEX IF NOT EXISTS idx_audit_session ON audit_log(session_id, id)",
            "CREATE TABLE IF NOT EXISTS disk_config(session_id VARCHAR(64) PRIMARY KEY, cylinders INT NOT NULL CHECK (cylinders > 1),"
                + " heads INT NOT NULL CHECK (heads > 0), sectors INT NOT NULL CHECK (sectors > 0), rpm INT NOT NULL CHECK (rpm > 0),"
                + " seek_ms DOUBLE NOT NULL, algorithm VARCHAR(10) NOT NULL, head_pos INT NOT NULL)",
            "CREATE TABLE IF NOT EXISTS fs_config(session_id VARCHAR(64) PRIMARY KEY, fs_type VARCHAR(10) NOT NULL CHECK (fs_type IN ('FAT','INODE')),"
                + " block_size INT NOT NULL CHECK (block_size > 0), total_blocks INT NOT NULL CHECK (total_blocks > 0))",
            "CREATE TABLE IF NOT EXISTS fs_node(session_id VARCHAR(64) NOT NULL, id INT NOT NULL, parent_id INT, name VARCHAR(32) NOT NULL,"
                + " type VARCHAR(4) NOT NULL CHECK (type IN ('FILE','DIR')), size INT NOT NULL, created_tick BIGINT NOT NULL, modified_tick BIGINT NOT NULL,"
                + " owner_name VARCHAR(32) NOT NULL, perms VARCHAR(9) NOT NULL, content CLOB, indirect_block INT,"
                + " PRIMARY KEY(session_id, id),"
                + " FOREIGN KEY(session_id, parent_id) REFERENCES fs_node(session_id, id) ON DELETE CASCADE)",
            "CREATE TABLE IF NOT EXISTS fs_node_block(session_id VARCHAR(64) NOT NULL, node_id INT NOT NULL, seq INT NOT NULL, block_no INT NOT NULL,"
                + " PRIMARY KEY(session_id, node_id, seq),"
                + " FOREIGN KEY(session_id, node_id) REFERENCES fs_node(session_id, id) ON DELETE CASCADE)"
        };
        try (Statement st = conn.createStatement()) { for (String s : ddl) st.execute(s); }
    }

    @Override public Store forSession(String sessionId) { return new JdbcStore(sessionId); }

    @Override public void close() throws SQLException { conn.close(); }

    private final class JdbcStore implements Store {
        private final String sid;
        JdbcStore(String sid) { this.sid = sid; }

        private RuntimeException wrap(SQLException e) { return new IllegalStateException("Error de base de datos: " + e.getMessage(), e); }

        @Override public List<Map<String, Object>> loadUsers() {
            synchronized (conn) {
                List<Map<String, Object>> out = new ArrayList<>();
                try (PreparedStatement ps = conn.prepareStatement("SELECT username, salt, pass_hash, role FROM users WHERE session_id=? ORDER BY username")) {
                    ps.setString(1, sid);
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            Map<String, Object> m = new LinkedHashMap<>();
                            m.put("username", rs.getString(1)); m.put("salt", rs.getString(2)); m.put("hash", rs.getString(3)); m.put("role", rs.getString(4));
                            out.add(m);
                        }
                    }
                } catch (SQLException e) { throw wrap(e); }
                return out;
            }
        }

        @Override public void saveUser(Map<String, Object> u) {
            synchronized (conn) {
                try (PreparedStatement ps = conn.prepareStatement("MERGE INTO users(session_id, username, salt, pass_hash, role) KEY(session_id, username) VALUES(?,?,?,?,?)")) {
                    ps.setString(1, sid); ps.setString(2, (String) u.get("username")); ps.setString(3, (String) u.get("salt"));
                    ps.setString(4, (String) u.get("hash")); ps.setString(5, (String) u.get("role"));
                    ps.executeUpdate();
                } catch (SQLException e) { throw wrap(e); }
            }
        }

        @Override public void appendAudit(Map<String, Object> e) {
            synchronized (conn) {
                try (PreparedStatement ps = conn.prepareStatement("INSERT INTO audit_log(session_id, tick, username, event, resource, outcome) VALUES(?,?,?,?,?,?)")) {
                    ps.setString(1, sid); ps.setLong(2, ((Number) e.get("tick")).longValue()); ps.setString(3, (String) e.get("user"));
                    ps.setString(4, (String) e.get("event")); ps.setString(5, (String) e.get("resource")); ps.setString(6, (String) e.get("result"));
                    ps.executeUpdate();
                } catch (SQLException ex) { throw wrap(ex); }
            }
        }

        @Override public List<Map<String, Object>> loadAudit(int limit) {
            synchronized (conn) {
                List<Map<String, Object>> out = new ArrayList<>();
                try (PreparedStatement ps = conn.prepareStatement("SELECT tick, username, event, resource, outcome FROM audit_log WHERE session_id=? ORDER BY id DESC LIMIT ?")) {
                    ps.setString(1, sid); ps.setInt(2, limit);
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            Map<String, Object> m = new LinkedHashMap<>();
                            m.put("tick", rs.getLong(1)); m.put("user", rs.getString(2)); m.put("event", rs.getString(3));
                            m.put("resource", rs.getString(4)); m.put("result", rs.getString(5));
                            out.add(0, m);
                        }
                    }
                } catch (SQLException e) { throw wrap(e); }
                return out;
            }
        }

        @Override public Map<String, Object> loadDisk() {
            synchronized (conn) {
                try (PreparedStatement ps = conn.prepareStatement("SELECT cylinders, heads, sectors, rpm, seek_ms, algorithm, head_pos FROM disk_config WHERE session_id=?")) {
                    ps.setString(1, sid);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) return null;
                        Map<String, Object> m = new LinkedHashMap<>();
                        m.put("cylinders", rs.getInt(1)); m.put("heads", rs.getInt(2)); m.put("sectors", rs.getInt(3)); m.put("rpm", rs.getInt(4));
                        m.put("seekMs", rs.getDouble(5)); m.put("algorithm", rs.getString(6)); m.put("headPos", rs.getInt(7));
                        return m;
                    }
                } catch (SQLException e) { throw wrap(e); }
            }
        }

        @Override public void saveDisk(Map<String, Object> d) {
            synchronized (conn) {
                try (PreparedStatement ps = conn.prepareStatement("MERGE INTO disk_config(session_id, cylinders, heads, sectors, rpm, seek_ms, algorithm, head_pos) KEY(session_id) VALUES(?,?,?,?,?,?,?,?)")) {
                    ps.setString(1, sid); ps.setInt(2, ((Number) d.get("cylinders")).intValue()); ps.setInt(3, ((Number) d.get("heads")).intValue());
                    ps.setInt(4, ((Number) d.get("sectors")).intValue()); ps.setInt(5, ((Number) d.get("rpm")).intValue());
                    ps.setDouble(6, ((Number) d.get("seekMs")).doubleValue()); ps.setString(7, (String) d.get("algorithm")); ps.setInt(8, ((Number) d.get("headPos")).intValue());
                    ps.executeUpdate();
                } catch (SQLException e) { throw wrap(e); }
            }
        }

        @Override public Map<String, Object> loadFsConfig() {
            synchronized (conn) {
                try (PreparedStatement ps = conn.prepareStatement("SELECT fs_type, block_size, total_blocks FROM fs_config WHERE session_id=?")) {
                    ps.setString(1, sid);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) return null;
                        Map<String, Object> m = new LinkedHashMap<>();
                        m.put("fsType", rs.getString(1)); m.put("blockSize", rs.getInt(2)); m.put("totalBlocks", rs.getInt(3));
                        return m;
                    }
                } catch (SQLException e) { throw wrap(e); }
            }
        }

        @Override public List<Map<String, Object>> loadFsNodes() {
            synchronized (conn) {
                List<Map<String, Object>> out = new ArrayList<>();
                Map<Integer, Map<String, Object>> byId = new LinkedHashMap<>();
                try (PreparedStatement ps = conn.prepareStatement("SELECT id, parent_id, name, type, size, created_tick, modified_tick, owner_name, perms, content, indirect_block FROM fs_node WHERE session_id=? ORDER BY id")) {
                    ps.setString(1, sid);
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            Map<String, Object> m = new LinkedHashMap<>();
                            m.put("id", rs.getInt(1)); int pid = rs.getInt(2); m.put("parentId", rs.wasNull() ? -1 : pid);
                            m.put("name", rs.getString(3)); m.put("type", rs.getString(4)); m.put("size", rs.getInt(5));
                            m.put("created", rs.getLong(6)); m.put("modified", rs.getLong(7)); m.put("owner", rs.getString(8)); m.put("perms", rs.getString(9));
                            String c = rs.getString(10); m.put("content", c == null ? "" : c);
                            int ind = rs.getInt(11); m.put("indirect", rs.wasNull() ? -1 : ind);
                            m.put("blocks", new ArrayList<Integer>());
                            out.add(m); byId.put((Integer) m.get("id"), m);
                        }
                    }
                } catch (SQLException e) { throw wrap(e); }
                try (PreparedStatement ps = conn.prepareStatement("SELECT node_id, block_no FROM fs_node_block WHERE session_id=? ORDER BY node_id, seq")) {
                    ps.setString(1, sid);
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            @SuppressWarnings("unchecked")
                            List<Integer> bl = (List<Integer>) byId.get(rs.getInt(1)).get("blocks");
                            bl.add(rs.getInt(2));
                        }
                    }
                } catch (SQLException e) { throw wrap(e); }
                return out;
            }
        }

        @Override public void saveFs(Map<String, Object> cfg, List<Map<String, Object>> nodes) {
            synchronized (conn) {
                try {
                    conn.setAutoCommit(false);
                    try (PreparedStatement d1 = conn.prepareStatement("DELETE FROM fs_node_block WHERE session_id=?");
                         PreparedStatement d2 = conn.prepareStatement("DELETE FROM fs_node WHERE session_id=?");
                         PreparedStatement c = conn.prepareStatement("MERGE INTO fs_config(session_id, fs_type, block_size, total_blocks) KEY(session_id) VALUES(?,?,?,?)");
                         PreparedStatement n = conn.prepareStatement("INSERT INTO fs_node(session_id, id, parent_id, name, type, size, created_tick, modified_tick, owner_name, perms, content, indirect_block) VALUES(?,?,?,?,?,?,?,?,?,?,?,?)");
                         PreparedStatement b = conn.prepareStatement("INSERT INTO fs_node_block(session_id, node_id, seq, block_no) VALUES(?,?,?,?)")) {
                        d1.setString(1, sid); d1.executeUpdate(); d2.setString(1, sid); d2.executeUpdate();
                        c.setString(1, sid); c.setString(2, (String) cfg.get("fsType")); c.setInt(3, ((Number) cfg.get("blockSize")).intValue());
                        c.setInt(4, ((Number) cfg.get("totalBlocks")).intValue()); c.executeUpdate();
                        for (Map<String, Object> m : nodes) {
                            int id = ((Number) m.get("id")).intValue(), par = ((Number) m.get("parentId")).intValue(), ind = ((Number) m.get("indirect")).intValue();
                            n.setString(1, sid); n.setInt(2, id);
                            if (par < 0) n.setNull(3, java.sql.Types.INTEGER); else n.setInt(3, par);
                            n.setString(4, (String) m.get("name")); n.setString(5, (String) m.get("type")); n.setInt(6, ((Number) m.get("size")).intValue());
                            n.setLong(7, ((Number) m.get("created")).longValue()); n.setLong(8, ((Number) m.get("modified")).longValue());
                            n.setString(9, (String) m.get("owner")); n.setString(10, (String) m.get("perms")); n.setString(11, (String) m.get("content"));
                            if (ind < 0) n.setNull(12, java.sql.Types.INTEGER); else n.setInt(12, ind);
                            n.executeUpdate();
                            @SuppressWarnings("unchecked") List<Integer> bl = (List<Integer>) m.get("blocks");
                            for (int i = 0; i < bl.size(); i++) { b.setString(1, sid); b.setInt(2, id); b.setInt(3, i); b.setInt(4, bl.get(i)); b.executeUpdate(); }
                        }
                    }
                    conn.commit();
                } catch (SQLException e) {
                    try { conn.rollback(); } catch (SQLException ignored) { }
                    throw wrap(e);
                } finally {
                    try { conn.setAutoCommit(true); } catch (SQLException ignored) { }
                }
            }
        }

        @Override public void clear() {
            synchronized (conn) {
                String[] t = {"fs_node_block", "fs_node", "fs_config", "disk_config", "audit_log", "users"};
                try {
                    for (String s : t) try (PreparedStatement ps = conn.prepareStatement("DELETE FROM " + s + " WHERE session_id=?")) { ps.setString(1, sid); ps.executeUpdate(); }
                } catch (SQLException e) { throw wrap(e); }
            }
        }
    }
}
