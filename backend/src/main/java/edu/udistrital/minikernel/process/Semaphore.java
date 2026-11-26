package edu.udistrital.minikernel.process;

import edu.udistrital.minikernel.kernel.PCB;
import java.util.ArrayDeque;
import java.util.Deque;

public class Semaphore {
    public final String name;
    public int value;
    public final Deque<PCB> waiting = new ArrayDeque<>();
    public Semaphore(String name, int value) { this.name = name; this.value = value; }
}
