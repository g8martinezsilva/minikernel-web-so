package edu.udistrital.minikernel.file;

import java.util.ArrayList;
import java.util.List;

public class FileNode {
    public final int id;
    public int parentId;
    public String name;
    public final boolean dir;
    public int size;
    public long created, modified;
    public String owner, perms, content = "";
    public List<Integer> blocks = new ArrayList<>();
    public int indirect = -1;   // bloque de indices (solo tipo INODE con mas de 8 bloques)

    public FileNode(int id, int parentId, String name, boolean dir, String owner, String perms, long tick) {
        this.id = id; this.parentId = parentId; this.name = name; this.dir = dir; this.owner = owner; this.perms = perms;
        this.created = tick; this.modified = tick;
    }
}
