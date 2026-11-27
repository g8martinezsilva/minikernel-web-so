package edu.udistrital.minikernel.persistence;

import java.util.List;
import java.util.Map;

/**
 * Persistencia de los datos que deben sobrevivir al reinicio (RF-26 / RNF-06): usuarios, auditoria,
 * configuracion de disco y sistema de archivos. Cada servidor persiste solo sus propios datos.
 * Las filas se intercambian como mapas para no acoplar los servidores al almacenamiento.
 */
public interface Store {
    List<Map<String, Object>> loadUsers();
    void saveUser(Map<String, Object> user);

    void appendAudit(Map<String, Object> event);
    /** Ultimos {@code limit} eventos, en orden cronologico. */
    List<Map<String, Object>> loadAudit(int limit);

    Map<String, Object> loadDisk();
    void saveDisk(Map<String, Object> disk);

    Map<String, Object> loadFsConfig();
    List<Map<String, Object>> loadFsNodes();
    /** Reemplaza el sistema de archivos completo (configuracion y nodos con sus bloques). */
    void saveFs(Map<String, Object> config, List<Map<String, Object>> nodes);

    /** Borra todos los datos de la sesion (opcion de restablecer la base). */
    void clear();
}
