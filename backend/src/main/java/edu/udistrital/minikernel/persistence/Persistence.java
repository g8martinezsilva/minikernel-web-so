package edu.udistrital.minikernel.persistence;

/** Fabrica de almacenes: un almacen logico por sesion del navegador (RNF-10). */
public interface Persistence {
    Store forSession(String sessionId);
}
