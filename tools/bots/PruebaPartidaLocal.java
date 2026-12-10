import ar.edu.et35.racing.juego.CargadorCircuito;
import ar.edu.et35.racing.juego.Catalogo;
import ar.edu.et35.racing.juego.ModoGrilla;
import ar.edu.et35.racing.juego.NivelBot;
import ar.edu.et35.racing.juego.OrganizadorPartida;
import ar.edu.et35.racing.juego.OrganizadorPartida.Competidor;
import ar.edu.et35.racing.juego.OrganizadorPartida.Fase;
import ar.edu.et35.racing.juego.OrganizadorPartida.Suceso;
import ar.edu.et35.racing.juego.PartidaLocal;
import ar.edu.et35.racing.juego.ResultadoJugador;
import ar.edu.et35.racing.util.Config;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Recorre sin ventana y sin red lo que hace el modo local con el organizador: carrera, clasificación con grilla,
 * torneo con sorteo y revancha. Las personas no tocan nada: corren los bots y la carrera cierra sola.
 */
public class PruebaPartidaLocal {
    private static final int MAX_PASOS = Config.TICKS_POR_SEGUNDO * 60 * 12;
    private static int fallas;

    public static void main(String[] args) throws Exception {
        Path carpeta = Path.of(args[0]);
        String circuito = "monza";

        carreraSimple(carpeta, circuito);
        clasificacion(carpeta, circuito);
        torneo(carpeta, circuito);
        revancha(carpeta, circuito);
        personaEntraConLaSalaLlena(carpeta, circuito);

        System.out.println(fallas == 0 ? "TODO OK" : fallas + " FALLAS");
        System.exit(fallas == 0 ? 0 : 1);
    }

    private static OrganizadorPartida armar(Path carpeta, String circuito, int personas, int bots) {
        List<Integer> pilotos = personas == 1 ? List.of(0) : List.of(0, 2);
        OrganizadorPartida organizador = new PartidaLocal(pilotos, bots, NivelBot.DIFICIL).organizar(archivo ->
            CargadorCircuito.cargarDesdeTexto(Files.readString(carpeta.resolve(archivo + ".json")), Config.MAX_JUGADORES));
        organizador.elegirCircuito(Catalogo.indiceDeCircuito(circuito));
        organizador.elegirVueltas(1);
        return organizador;
    }

    private static void comprobar(boolean bien, String texto) {
        System.out.println((bien ? "OK: " : "FALLA: ") + texto);
        if (!bien) {
            fallas++;
        }
    }

    /** Avanza hasta que ocurra el suceso pedido. Devuelve los sucesos que pasaron, en orden. */
    private static List<Suceso> avanzarHasta(OrganizadorPartida organizador, Suceso buscado) {
        List<Suceso> vistos = new ArrayList<>();
        for (int paso = 0; paso < MAX_PASOS; paso++) {
            Suceso suceso = organizador.avanzar();
            if (suceso != Suceso.NINGUNO) {
                vistos.add(suceso);
            }
            if (suceso == buscado) {
                return vistos;
            }
        }
        vistos.add(null);
        return vistos;
    }

    private static boolean llego(List<Suceso> vistos, Suceso suceso) {
        return !vistos.contains(null) && vistos.get(vistos.size() - 1) == suceso;
    }

    private static void carreraSimple(Path carpeta, String circuito) throws Exception {
        OrganizadorPartida o = armar(carpeta, circuito, 2, 4);
        o.iniciar();
        comprobar(o.fase() == Fase.CUENTA_REGRESIVA && o.carrera().participantes().size() == 6, "una carrera de 2 personas y 4 bots largan 6 autos");
        List<Suceso> vistos = avanzarHasta(o, Suceso.FIN_CARRERA);
        comprobar(vistos.contains(Suceso.LARGADA) && llego(vistos, Suceso.FIN_CARRERA), "la carrera pasa por la largada y termina");
        comprobar(o.fase() == Fase.RESULTADOS && o.carrera().resultados().size() == 6, "los resultados tienen los 6 autos");
        comprobar(o.torneo() == null && !o.hayMasCarreras(), "una carrera suelta no es un torneo");
    }

    private static void clasificacion(Path carpeta, String circuito) throws Exception {
        OrganizadorPartida o = armar(carpeta, circuito, 1, 5);
        o.elegirModoGrilla(ModoGrilla.CLASIFICACION);
        o.iniciar();
        comprobar(o.enClasificacion() && o.vueltasEnCurso() == Config.VUELTAS_CLASIFICACION, "la clasificación es de una vuelta");
        List<Suceso> vistos = avanzarHasta(o, Suceso.FIN_CLASIFICACION);
        comprobar(llego(vistos, Suceso.FIN_CLASIFICACION) && o.fase() == Fase.GRILLA, "la clasificación termina en la grilla");
        List<Integer> orden = new ArrayList<>();
        for (ResultadoJugador r : o.carrera().resultados()) {
            orden.add(r.id());
        }
        o.arrancarDesdeGrilla();
        comprobar(!o.enClasificacion() && o.vueltasEnCurso() == 1 && o.fase() == Fase.CUENTA_REGRESIVA, "después de la grilla arranca la carrera");
        comprobar(o.grillaDeLargada().equals(orden), "largan en el orden de la clasificación");
        vistos = avanzarHasta(o, Suceso.FIN_CARRERA);
        comprobar(llego(vistos, Suceso.FIN_CARRERA), "la carrera después de clasificar termina");
    }

    private static void torneo(Path carpeta, String circuito) throws Exception {
        OrganizadorPartida o = armar(carpeta, circuito, 2, 3);
        o.elegirModoGrilla(ModoGrilla.AL_AZAR);
        o.elegirModoTorneo(true);
        o.agregarCircuito(Catalogo.indiceDeCircuito(circuito));
        comprobar(o.calendario().size() == 2, "el calendario tiene 2 carreras");
        o.iniciar();
        comprobar(o.torneo() != null && o.torneo().numeroCarrera() == 1 && o.torneo().tabla().size() == 5, "el torneo inscribe a los 5 autos");
        avanzarHasta(o, Suceso.FIN_CARRERA);
        comprobar(o.hayMasCarreras(), "después de la primera carrera falta una");
        int puntos = 0;
        for (var fila : o.torneo().tabla()) {
            puntos += fila.puntos();
        }
        comprobar(puntos > 0, "la primera carrera suma puntos");
        o.siguienteCarrera();
        comprobar(o.torneo().numeroCarrera() == 2 && o.fase() == Fase.CUENTA_REGRESIVA, "arranca la segunda carrera");
        avanzarHasta(o, Suceso.FIN_CARRERA);
        comprobar(!o.hayMasCarreras() && o.fase() == Fase.RESULTADOS, "el torneo termina en la segunda");
        int puntosFinales = 0;
        for (var fila : o.torneo().tabla()) {
            puntosFinales += fila.puntos();
        }
        comprobar(puntosFinales > puntos, "la segunda carrera suma más puntos");
    }

    private static void revancha(Path carpeta, String circuito) throws Exception {
        OrganizadorPartida o = armar(carpeta, circuito, 1, 3);
        o.iniciar();
        avanzarHasta(o, Suceso.FIN_CARRERA);
        o.volverAlLobby();
        comprobar(o.fase() == Fase.LOBBY && o.carrera() == null, "la revancha vuelve a la sala de espera");
        o.iniciar();
        List<Suceso> vistos = avanzarHasta(o, Suceso.FIN_CARRERA);
        comprobar(llego(vistos, Suceso.FIN_CARRERA), "se puede correr de nuevo con la misma partida");
    }

    /** Un bot que se va y una persona que entra con su mismo id tienen que quedar antes que los bots en la grilla. */
    private static void personaEntraConLaSalaLlena(Path carpeta, String circuito) {
        OrganizadorPartida o = armar(carpeta, circuito, 1, Config.MAX_JUGADORES - 1);
        o.enOrdenDeGrilla();
        Competidor ultimo = o.ultimoBot();
        o.quitar(ultimo.id);
        Competidor nueva = new Competidor(o.primerIdLibre(), "Jugador 2", o.primerPilotoLibre());
        o.agregar(nueva);
        int lugar = o.enOrdenDeGrilla().indexOf(nueva);
        comprobar(lugar == 1 && o.cantidadDeAutos() == Config.MAX_JUGADORES, "la persona que reemplaza a un bot largan segunda, antes que los bots");
    }
}
