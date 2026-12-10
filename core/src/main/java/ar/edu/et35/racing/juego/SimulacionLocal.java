package ar.edu.et35.racing.juego;

import ar.edu.et35.racing.juego.OrganizadorPartida.Competidor;
import ar.edu.et35.racing.juego.OrganizadorPartida.Fase;
import ar.edu.et35.racing.util.Config;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * La carrera en curso de una partida local. Las reglas (bots, clasificación, torneo) las lleva el
 * {@link OrganizadorPartida}; esta clase solo lo hace avanzar a paso fijo y se lo muestra a la pantalla.
 */
public class SimulacionLocal implements FuenteCarrera {
    private static final float PASO = 1f / Config.TICKS_POR_SEGUNDO;
    private static final float MAX_TIEMPO_CUADRO = 0.25f;

    private final OrganizadorPartida organizador;
    private final Carrera carrera;
    private final List<Integer> ids = new ArrayList<>();
    private float acumulador;
    private float alfa;

    public SimulacionLocal(Circuito circuito, int jugadores) {
        this(circuito, new PartidaLocal(jugadores == 1 ? List.of(0) : List.of(0, 2), 0, NivelBot.MEDIO));
    }

    public SimulacionLocal(Circuito circuito, PartidaLocal partida) {
        this(arrancar(partida.organizar(archivo -> circuito)));
    }

    /** La partida tiene que estar ya iniciada: la simulación toma la carrera que el organizador acaba de armar. */
    public SimulacionLocal(OrganizadorPartida organizador) {
        this.organizador = organizador;
        this.carrera = organizador.carrera();
        for (Competidor c : organizador.competidores()) {
            if (!c.esBot()) {
                ids.add(c.id);
            }
        }
    }

    private static OrganizadorPartida arrancar(OrganizadorPartida organizador) {
        try {
            organizador.iniciar();
        } catch (Exception e) {
            throw new IllegalStateException("No se pudo iniciar la partida local", e);
        }
        return organizador;
    }

    @Override
    public void avanzar(float delta, Map<Integer, EntradaAuto> entradasLocales) {
        acumulador += Math.min(delta, MAX_TIEMPO_CUADRO);
        while (acumulador >= PASO) {
            if (organizador.fase() == Fase.CUENTA_REGRESIVA || organizador.fase() == Fase.CARRERA) {
                entradasLocales.forEach(organizador::ponerEntrada);
                organizador.avanzar();
            }
            acumulador -= PASO;
        }
        alfa = acumulador / PASO;
    }

    @Override
    public FotoCarrera foto() {
        return carrera.foto(alfa);
    }

    @Override
    public List<Integer> idsLocales() {
        return ids;
    }

    @Override
    public String nombre(int id) {
        Participante p = carrera.participante(id);
        return p != null ? p.nombre() : "?";
    }

    @Override
    public int piloto(int id) {
        Competidor c = organizador.competidor(id);
        return c != null ? c.piloto : 0;
    }

    @Override
    public int lugarDeLargada(int id) {
        return Math.max(0, organizador.grillaDeLargada().indexOf(id));
    }

    @Override
    public int vueltasTotales() {
        return carrera.vueltasTotales();
    }

    @Override
    public List<ResultadoJugador> resultados() {
        return carrera.estado() == EstadoCarrera.TERMINADA ? carrera.resultados() : null;
    }
}
