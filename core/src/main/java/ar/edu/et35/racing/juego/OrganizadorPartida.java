package ar.edu.et35.racing.juego;

import ar.edu.et35.racing.util.Config;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Las reglas de una partida, sin red ni gráficos: quiénes corren, cómo se arma la grilla, la clasificación,
 * el torneo y el paso de una fase a la otra. Lo usan el servidor (que además atiende las conexiones) y el
 * modo local (que no tiene red), así los dos juegan con las mismas reglas.
 */
public final class OrganizadorPartida {
    public enum Fase { LOBBY, CUENTA_REGRESIVA, CARRERA, GRILLA, RESULTADOS }

    /** Lo que pasó en un paso de la simulación y a quien lo maneja le toca avisar o mostrar. */
    public enum Suceso { NINGUNO, LARGADA, FIN_CLASIFICACION, FIN_CARRERA, CUENTA }

    /** Un auto de la partida: una persona o un bot. El servidor lo extiende con los datos de la conexión. */
    public static class Competidor {
        public final int id;
        public String nombre;
        public int piloto;
        public boolean listo;
        public NivelBot nivelBot;

        public Competidor(int id, String nombre, int piloto) {
            this.id = id;
            this.nombre = nombre;
            this.piloto = piloto;
        }

        public static Competidor crearBot(int id, int piloto, NivelBot nivel) {
            Competidor bot = new Competidor(id, Catalogo.piloto(piloto).apellido(), piloto);
            bot.nivelBot = nivel;
            bot.listo = true;
            return bot;
        }

        public boolean esBot() {
            return nivelBot != null;
        }

        public void cambiarPiloto(int nuevo) {
            piloto = nuevo;
            if (esBot()) {
                nombre = Catalogo.piloto(nuevo).apellido();
            }
        }
    }

    private static final float PASO = 1f / Config.TICKS_POR_SEGUNDO;

    private final ProveedorCircuitos proveedor;
    private final Random azar;
    private final int capacidad;
    private final Map<Integer, Competidor> competidores = new LinkedHashMap<>();
    private final List<Integer> ordenGrilla = new ArrayList<>();
    private final List<Integer> calendario = new ArrayList<>();
    private final Map<Integer, PilotoBot> pilotosBot = new HashMap<>();
    private final Map<Integer, EntradaAuto> entradas = new HashMap<>();
    private final List<Integer> grillaDeLargada = new ArrayList<>();
    private String archivoCargado;
    private Circuito circuitoCargado;

    private Fase fase = Fase.LOBBY;
    private int circuitoElegido;
    private int vueltasElegidas = Config.VUELTAS;
    private ModoGrilla modoGrilla = ModoGrilla.MANUAL;
    private boolean modoTorneo;
    private Torneo torneo;
    private int circuitoEnCurso;
    private int vueltasEnCurso;
    private boolean enClasificacion;
    private List<Integer> ordenClasificacion = List.of();
    private int ticksDeGrilla;
    private Carrera carrera;
    private boolean simuloCarrera;
    private boolean cambioDeEstado;

    public OrganizadorPartida(ProveedorCircuitos proveedor, int capacidad, Random azar) {
        this.proveedor = proveedor;
        this.capacidad = Math.max(1, Math.min(Config.MAX_JUGADORES, capacidad));
        this.azar = azar;
        int inicial = Catalogo.indiceDeCircuito(Config.CIRCUITO);
        this.circuitoElegido = inicial >= 0 ? inicial : 0;
    }

    public OrganizadorPartida(ProveedorCircuitos proveedor, int capacidad) {
        this(proveedor, capacidad, new Random());
    }

    // ---- Configuración de la carrera ----

    public void elegirCircuito(int circuito) {
        circuitoElegido = circuito;
    }

    public void elegirVueltas(int vueltas) {
        vueltasElegidas = Math.max(Config.MIN_VUELTAS, Math.min(Config.MAX_VUELTAS, vueltas));
    }

    public void elegirModoGrilla(ModoGrilla modo) {
        modoGrilla = modo;
    }

    /** Pasar a torneo con el calendario vacío lo arranca con el circuito elegido. */
    public void elegirModoTorneo(boolean torneo) {
        modoTorneo = torneo;
        if (modoTorneo && calendario.isEmpty()) {
            calendario.add(circuitoElegido);
        }
    }

    public boolean agregarCircuito(int circuito) {
        if (calendario.size() >= Config.MAX_CARRERAS_TORNEO) {
            return false;
        }
        calendario.add(circuito);
        return true;
    }

    /** El calendario nunca queda vacío: no deja sacar la última carrera. */
    public boolean quitarCircuito(int lugar) {
        if (lugar < 0 || lugar >= calendario.size() || calendario.size() == 1) {
            return false;
        }
        calendario.remove(lugar);
        return true;
    }

    public int circuitoElegido() {
        return circuitoElegido;
    }

    public int vueltasElegidas() {
        return vueltasElegidas;
    }

    public ModoGrilla modoGrilla() {
        return modoGrilla;
    }

    public boolean modoTorneo() {
        return modoTorneo;
    }

    public List<Integer> calendario() {
        return Collections.unmodifiableList(calendario);
    }

    public int capacidad() {
        return capacidad;
    }

    // ---- Quiénes corren ----

    public void agregar(Competidor competidor) {
        competidores.put(competidor.id, competidor);
    }

    /** También lo saca de la grilla: si no, quien tome ese id después heredaría el lugar del anterior. */
    public Competidor quitar(int id) {
        ordenGrilla.remove(Integer.valueOf(id));
        return competidores.remove(id);
    }

    public Competidor competidor(int id) {
        return competidores.get(id);
    }

    public Collection<Competidor> competidores() {
        return Collections.unmodifiableCollection(competidores.values());
    }

    public int cantidadDeAutos() {
        return competidores.size();
    }

    public boolean hayLugar() {
        return competidores.size() < capacidad;
    }

    public int cantidadDePersonas() {
        int personas = 0;
        for (Competidor c : competidores.values()) {
            personas += c.esBot() ? 0 : 1;
        }
        return personas;
    }

    public int primerIdLibre() {
        int id = 0;
        while (competidores.containsKey(id)) {
            id++;
        }
        return id;
    }

    public Competidor duenioDelPiloto(int piloto) {
        for (Competidor c : competidores.values()) {
            if (c.piloto == piloto) {
                return c;
            }
        }
        return null;
    }

    /** Prefiere una escudería entera libre, para que los pilotos de un equipo no queden repartidos sin necesidad. */
    public int primerPilotoLibre() {
        for (int piloto = 0; piloto < Catalogo.PILOTOS.size(); piloto += 2) {
            if (duenioDelPiloto(piloto) == null && duenioDelPiloto(piloto + 1) == null) {
                return piloto;
            }
        }
        for (int piloto = 0; piloto < Catalogo.PILOTOS.size(); piloto++) {
            if (duenioDelPiloto(piloto) == null) {
                return piloto;
            }
        }
        return 0;
    }

    public Competidor ultimoBot() {
        Competidor ultimo = null;
        for (Competidor c : competidores.values()) {
            if (c.esBot()) {
                ultimo = c;
            }
        }
        return ultimo;
    }

    /** Suma un bot. Con piloto -1 toma el primero libre. Devuelve null si no hay lugar o el piloto ya está en la partida. */
    public Competidor sumarBot(NivelBot nivel, int piloto) {
        if (!hayLugar()) {
            return null;
        }
        int elegido = piloto == -1 ? primerPilotoLibre() : piloto;
        if (!Catalogo.pilotoValido(elegido) || duenioDelPiloto(elegido) != null) {
            return null;
        }
        Competidor bot = Competidor.crearBot(primerIdLibre(), elegido, nivel);
        agregar(bot);
        return bot;
    }

    // ---- Grilla ----

    /** Deja el orden de la grilla al día con quienes hay: las personas primero y los bots al final, sin pisar lo ya armado. */
    public void sincronizarGrilla() {
        ordenGrilla.removeIf(id -> !competidores.containsKey(id));
        for (Competidor c : competidores.values()) {
            if (ordenGrilla.contains(c.id)) {
                continue;
            }
            int lugar = ordenGrilla.size();
            if (!c.esBot()) {
                lugar = 0;
                for (int i = 0; i < ordenGrilla.size(); i++) {
                    lugar = competidores.get(ordenGrilla.get(i)).esBot() ? lugar : i + 1;
                }
            }
            ordenGrilla.add(lugar, c.id);
        }
    }

    public List<Competidor> enOrdenDeGrilla() {
        sincronizarGrilla();
        List<Competidor> orden = new ArrayList<>();
        for (int id : ordenGrilla) {
            orden.add(competidores.get(id));
        }
        return orden;
    }

    public boolean moverEnGrilla(int id, int lugares) {
        sincronizarGrilla();
        int desde = ordenGrilla.indexOf(id);
        int hasta = desde + lugares;
        if (desde < 0 || Math.abs(lugares) != 1 || hasta < 0 || hasta >= ordenGrilla.size()) {
            return false;
        }
        Collections.swap(ordenGrilla, desde, hasta);
        return true;
    }

    public void sortearGrilla() {
        sincronizarGrilla();
        Collections.shuffle(ordenGrilla, azar);
    }

    // ---- Desarrollo de la partida ----

    public Fase fase() {
        return fase;
    }

    /** Carga el circuito y arranca la primera carrera (o la clasificación) con la cuenta regresiva. */
    public void iniciar() throws Exception {
        int primero = modoTorneo ? calendario.get(0) : circuitoElegido;
        cargarCircuito(primero);
        torneo = null;
        if (modoTorneo) {
            torneo = new Torneo(calendario);
            for (Competidor c : enOrdenDeGrilla()) {
                torneo.inscribir(c.id, c.nombre);
            }
        }
        empezarCarreraEn(primero);
    }

    public void siguienteCarrera() throws Exception {
        int siguiente = torneo.circuitoSiguiente();
        cargarCircuito(siguiente);
        torneo.pasarALaSiguiente();
        empezarCarreraEn(siguiente);
    }

    /** Termina la pantalla de la grilla y larga la carrera con el orden de la clasificación. */
    public void arrancarDesdeGrilla() {
        empezar(false);
    }

    public boolean hayMasCarreras() {
        return torneo != null && torneo.hayMasCarreras();
    }

    /** Vuelve a la sala de espera con los mismos competidores, para una revancha. */
    public void volverAlLobby() {
        carrera = null;
        torneo = null;
        enClasificacion = false;
        ordenClasificacion = List.of();
        fase = Fase.LOBBY;
        for (Competidor c : competidores.values()) {
            c.listo = c.esBot();
        }
    }

    public void marcarDesconectado(int id) {
        if (carrera != null) {
            carrera.marcarDesconectado(id);
        }
    }

    /** Carga las entradas de una persona para el próximo paso. Los bots deciden solos dentro de {@link #avanzar}. */
    public void ponerEntrada(int id, EntradaAuto entrada) {
        entradas.put(id, entrada);
    }

    public EntradaAuto entradaDe(int id) {
        return entradas.computeIfAbsent(id, i -> new EntradaAuto());
    }

    /** Un paso de 1/60 s: decide los bots, mueve la carrera y avisa si cambió de fase. */
    public Suceso avanzar() {
        simuloCarrera = false;
        cambioDeEstado = false;
        if (fase == Fase.GRILLA) {
            if (--ticksDeGrilla <= 0) {
                empezar(false);
                return Suceso.CUENTA;
            }
            return Suceso.NINGUNO;
        }
        if (carrera == null || (fase != Fase.CUENTA_REGRESIVA && fase != Fase.CARRERA)) {
            return Suceso.NINGUNO;
        }
        decidirBots();
        EstadoCarrera antes = carrera.estado();
        carrera.actualizar(entradas, PASO);
        EstadoCarrera despues = carrera.estado();
        simuloCarrera = true;
        cambioDeEstado = antes != despues;

        if (antes == EstadoCarrera.CUENTA_REGRESIVA && despues == EstadoCarrera.EN_CURSO) {
            fase = Fase.CARRERA;
            return Suceso.LARGADA;
        }
        if (despues == EstadoCarrera.TERMINADA && enClasificacion) {
            terminarClasificacion();
            return Suceso.FIN_CLASIFICACION;
        }
        if (despues == EstadoCarrera.TERMINADA) {
            fase = Fase.RESULTADOS;
            if (torneo != null) {
                torneo.sumarCarrera(carrera.resultados(), abandonaron());
            }
            return Suceso.FIN_CARRERA;
        }
        return Suceso.NINGUNO;
    }

    /** Si el último paso movió la carrera (en la grilla y en los resultados no hay nada que mover). */
    public boolean simuloCarrera() {
        return simuloCarrera;
    }

    public boolean cambioDeEstado() {
        return cambioDeEstado;
    }

    private void decidirBots() {
        for (Competidor c : competidores.values()) {
            EntradaAuto entrada = entradas.computeIfAbsent(c.id, id -> new EntradaAuto());
            if (!c.esBot()) {
                continue;
            }
            Participante participante = carrera.participante(c.id);
            if (carrera.estado() == EstadoCarrera.EN_CURSO && !participante.terminado()) {
                pilotosBot.get(c.id).decidir(participante, enClasificacion ? List.of(participante) : carrera.participantes(), entrada, PASO);
            }
        }
    }

    /** Quienes figuran en los resultados pero ya no están en la partida y no terminaron: no suman puntos. */
    private Set<Integer> abandonaron() {
        Set<Integer> ids = new HashSet<>();
        for (ResultadoJugador resultado : carrera.resultados()) {
            if (!competidores.containsKey(resultado.id()) && Float.isNaN(resultado.tiempoTotal())) {
                ids.add(resultado.id());
            }
        }
        return ids;
    }

    private void terminarClasificacion() {
        List<Integer> orden = new ArrayList<>();
        for (ResultadoJugador resultado : carrera.resultados()) {
            orden.add(resultado.id());
        }
        ordenClasificacion = orden;
        fase = Fase.GRILLA;
        ticksDeGrilla = Config.SEGUNDOS_GRILLA * Config.TICKS_POR_SEGUNDO;
    }

    private void empezarCarreraEn(int circuito) {
        circuitoEnCurso = circuito;
        ordenClasificacion = List.of();
        if (modoGrilla == ModoGrilla.AL_AZAR) {
            sortearGrilla();
        }
        empezar(modoGrilla == ModoGrilla.CLASIFICACION);
    }

    private void empezar(boolean clasificacion) {
        Circuito circuito = circuitoCargado;
        enClasificacion = clasificacion;
        vueltasEnCurso = clasificacion ? Config.VUELTAS_CLASIFICACION : vueltasElegidas;
        carrera = new Carrera(circuito, vueltasEnCurso, clasificacion);
        Map<NivelBot, RecorridoBot> recorridos = new EnumMap<>(NivelBot.class);
        pilotosBot.clear();
        grillaDeLargada.clear();
        for (Competidor c : ordenDeLargada()) {
            carrera.agregarAuto(c.id, c.nombre);
            grillaDeLargada.add(c.id);
            if (c.esBot()) {
                RecorridoBot recorrido = recorridos.computeIfAbsent(c.nivelBot, nivel -> new RecorridoBot(circuito, nivel));
                pilotosBot.put(c.id, new PilotoBot(recorrido, c.nivelBot, azar.nextLong()));
            }
        }
        entradas.clear();
        fase = Fase.CUENTA_REGRESIVA;
    }

    private List<Competidor> ordenDeLargada() {
        if (ordenClasificacion.isEmpty()) {
            return enOrdenDeGrilla();
        }
        List<Competidor> orden = new ArrayList<>();
        for (int id : ordenClasificacion) {
            Competidor competidor = competidores.get(id);
            if (competidor != null) {
                orden.add(competidor);
            }
        }
        return orden;
    }

    private void cargarCircuito(int indice) throws Exception {
        String archivo = Catalogo.circuito(indice).archivo();
        if (!archivo.equals(archivoCargado)) {
            circuitoCargado = proveedor.cargar(archivo);
            archivoCargado = archivo;
        }
    }

    // ---- Lo que se consulta de la carrera en curso ----

    public Carrera carrera() {
        return carrera;
    }

    public Circuito circuitoCargado() {
        return circuitoCargado;
    }

    public Torneo torneo() {
        return torneo;
    }

    public boolean enClasificacion() {
        return enClasificacion;
    }

    public int circuitoEnCurso() {
        return circuitoEnCurso;
    }

    public String archivoCircuitoEnCurso() {
        return Catalogo.circuito(circuitoEnCurso).archivo();
    }

    public int vueltasEnCurso() {
        return vueltasEnCurso;
    }

    /** Ids en el orden de largada de la carrera en curso. */
    public List<Integer> grillaDeLargada() {
        return Collections.unmodifiableList(grillaDeLargada);
    }
}
