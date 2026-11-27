package edu.udistrital.minikernel.io;

/** Controlador de la tarjeta de red simulada (IRQ 11). */
public final class NetworkDriver extends DeviceDriver {
    public NetworkDriver(int kbPerTick) { super("RED", 11, kbPerTick); }
    @Override public String description() { return "Tarjeta de red: sockets con buffers de entrada y salida"; }
}
