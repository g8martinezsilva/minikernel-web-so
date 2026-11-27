package edu.udistrital.minikernel.persistence;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Implementacion en memoria (pruebas y modo sin base de datos). */
public class MemoryPersistence implements Persistence {
    private final Map<String, Store> stores = new HashMap<>();

    @Override public synchronized Store forSession(String sessionId) {
        return stores.computeIfAbsent(sessionId, k -> new MemoryStore());
    }

    static final class MemoryStore implements Store {
        private final Map<String, Map<String, Object>> users = new LinkedHashMap<>();
        private final List<Map<String, Object>> audit = new ArrayList<>();
        private Map<String, Object> disk, fsConfig;
        private List<Map<String, Object>> nodes = new ArrayList<>();

        @Override public List<Map<String, Object>> loadUsers() { return copy(new ArrayList<>(users.values())); }
        @Override public void saveUser(Map<String, Object> u) { users.put(String.valueOf(u.get("username")), new LinkedHashMap<>(u)); }
        @Override public void appendAudit(Map<String, Object> e) { audit.add(new LinkedHashMap<>(e)); }
        @Override public List<Map<String, Object>> loadAudit(int limit) {
            return copy(audit.subList(Math.max(0, audit.size() - limit), audit.size()));
        }
        @Override public Map<String, Object> loadDisk() { return disk == null ? null : new LinkedHashMap<>(disk); }
        @Override public void saveDisk(Map<String, Object> d) { disk = new LinkedHashMap<>(d); }
        @Override public Map<String, Object> loadFsConfig() { return fsConfig == null ? null : new LinkedHashMap<>(fsConfig); }
        @Override public List<Map<String, Object>> loadFsNodes() { return copy(nodes); }
        @Override public void saveFs(Map<String, Object> c, List<Map<String, Object>> n) { fsConfig = new LinkedHashMap<>(c); nodes = copy(n); }
        @Override public void clear() { users.clear(); audit.clear(); disk = null; fsConfig = null; nodes = new ArrayList<>(); }

        private static List<Map<String, Object>> copy(List<Map<String, Object>> in) {
            List<Map<String, Object>> out = new ArrayList<>();
            for (Map<String, Object> m : in) out.add(new LinkedHashMap<>(m));
            return out;
        }
    }
}
