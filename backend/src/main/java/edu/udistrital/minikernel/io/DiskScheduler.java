package edu.udistrital.minikernel.io;

import java.util.ArrayList;
import java.util.List;

/** Planificacion del brazo del disco: FCFS, SSTF, SCAN y C-SCAN (convenio del libro de Silberschatz). */
public final class DiskScheduler {
    private DiskScheduler() { }

    public static final class Result {
        public final String algorithm; public final List<Integer> path = new ArrayList<>(); public int movement;
        Result(String a) { algorithm = a; }
        void go(int from, int to) { movement += Math.abs(to - from); path.add(to); }
    }

    /** @param up sentido inicial del brazo (SCAN y C-SCAN) */
    public static Result schedule(String alg, List<Integer> reqs, int head, int cylinders, boolean up) {
        Result r = new Result(alg);
        r.path.add(head);
        int pos = head, last = cylinders - 1;
        switch (alg) {
            case "FCFS":
                for (int c : reqs) { r.go(pos, c); pos = c; }
                break;
            case "SSTF": {
                List<Integer> left = new ArrayList<>(reqs);
                while (!left.isEmpty()) {
                    int best = 0;
                    for (int i = 1; i < left.size(); i++) if (Math.abs(left.get(i) - pos) < Math.abs(left.get(best) - pos)) best = i;
                    int c = left.remove(best);
                    r.go(pos, c); pos = c;
                }
                break;
            }
            case "SCAN": case "C-SCAN": {
                List<Integer> sorted = new ArrayList<>(reqs);
                java.util.Collections.sort(sorted);
                List<Integer> ahead = new ArrayList<>(), behind = new ArrayList<>();
                for (int c : sorted) {
                    if (up ? c >= head : c <= head) ahead.add(c); else behind.add(c);
                }
                if (!up) java.util.Collections.reverse(ahead);       // hacia 0: de mayor a menor
                for (int c : ahead) { if (c != pos) { r.go(pos, c); pos = c; } }
                if (behind.isEmpty()) break;
                int edge = up ? last : 0;
                if (pos != edge) { r.go(pos, edge); pos = edge; }
                if (alg.equals("SCAN")) {
                    if (up) java.util.Collections.reverse(behind);   // regreso: de mayor a menor
                    for (int c : behind) { r.go(pos, c); pos = c; }
                } else {
                    int other = up ? 0 : last;                       // salto al extremo opuesto (cuenta como movimiento)
                    r.go(pos, other); pos = other;
                    if (!up) java.util.Collections.reverse(behind);
                    for (int c : behind) { if (c != pos) { r.go(pos, c); pos = c; } }
                }
                break;
            }
            default: throw new IllegalArgumentException("Algoritmo desconocido: " + alg);
        }
        return r;
    }
}
