package edu.udistrital.minikernel.kernel;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

/** Gestion basica de interrupciones: vector de manejadores y cola de pendientes. */
public class InterruptController {
    public static final int IRQ_TIMER = 0;
    private final Map<Integer, Runnable> vector = new HashMap<>();
    private final Deque<Integer> pending = new ArrayDeque<>();

    public void register(int irq, Runnable handler) { vector.put(irq, handler); }
    public void raise(int irq) { pending.add(irq); }

    public void dispatch() {
        Integer irq;
        while ((irq = pending.poll()) != null) {
            Runnable h = vector.get(irq);
            if (h != null) h.run();
        }
    }
}
