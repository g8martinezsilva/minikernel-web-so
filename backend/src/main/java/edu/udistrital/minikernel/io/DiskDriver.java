package edu.udistrital.minikernel.io;

/** Controlador del disco magnetico (IRQ 14). */
public final class DiskDriver extends DeviceDriver {
    public DiskDriver(int kbPerTick) { super("DISCO", 14, kbPerTick); }
    @Override public String description() { return "Disco magnetico: cilindros, cabezas, sectores y brazo"; }
}
