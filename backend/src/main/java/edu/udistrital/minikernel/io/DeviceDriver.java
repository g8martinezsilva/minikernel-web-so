package edu.udistrital.minikernel.io;

/** Controlador de dispositivo simulado: nombre, linea de interrupcion y velocidad de su canal DMA. */
public abstract class DeviceDriver {
    private final String name;
    private final int irq, kbPerTick;

    protected DeviceDriver(String name, int irq, int kbPerTick) { this.name = name; this.irq = irq; this.kbPerTick = kbPerTick; }

    public String name() { return name; }
    /** Numero de IRQ que levanta al terminar una operacion. */
    public int irq() { return irq; }
    /** KB que el canal DMA transfiere por tick de reloj. */
    public int kbPerTick() { return kbPerTick; }
    public abstract String description();
}
