package ar.edu.et35.racing.juego;

/** Carga un circuito a partir del nombre de su archivo. Lo pone quien usa la partida: el servidor en red o el modo local. */
@FunctionalInterface
public interface ProveedorCircuitos {
    Circuito cargar(String archivo) throws Exception;
}
