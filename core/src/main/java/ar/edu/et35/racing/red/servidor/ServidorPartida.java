package ar.edu.et35.racing.red.servidor;

import ar.edu.et35.racing.juego.Catalogo;
import ar.edu.et35.racing.juego.EntradaAuto;
import ar.edu.et35.racing.juego.ModoGrilla;
import ar.edu.et35.racing.juego.NivelBot;
import ar.edu.et35.racing.juego.OrganizadorPartida;
import ar.edu.et35.racing.juego.OrganizadorPartida.Competidor;
import ar.edu.et35.racing.juego.OrganizadorPartida.Fase;
import ar.edu.et35.racing.juego.OrganizadorPartida.Suceso;
import ar.edu.et35.racing.juego.ProveedorCircuitos;
import ar.edu.et35.racing.red.ConexionTcp;
import ar.edu.et35.racing.red.EstadoLobby;
import ar.edu.et35.racing.red.EstadoLobby.JugadorLobby;
import ar.edu.et35.racing.red.EstadoTorneo;
import ar.edu.et35.racing.red.PaquetesUdp;
import ar.edu.et35.racing.red.PerdidaSimulada;
import ar.edu.et35.racing.red.Protocolo;
import ar.edu.et35.racing.red.Protocolo.Mensaje;
import ar.edu.et35.racing.red.RegistroRed;
import ar.edu.et35.racing.util.Config;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketAddress;
import java.net.SocketTimeoutException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReferenceArray;

public class ServidorPartida {
    private static final String ORIGEN = "SERVIDOR";
    private static final long NANOS_POR_TICK = 1_000_000_000L / Config.TICKS_POR_SEGUNDO;
    private static final float PASO = 1f / Config.TICKS_POR_SEGUNDO;
    private static final int TICKS_POR_ESTADO = Math.max(1, Config.TICKS_POR_SEGUNDO / Config.ENVIOS_ESTADO_POR_SEGUNDO);
    private static final long MAX_ATRASO_NANOS = TimeUnit.MILLISECONDS.toNanos(250);
    private static final long TIMEOUT_ENTRADA_NANOS = TimeUnit.MILLISECONDS.toNanos(Config.TIMEOUT_ENTRADA_UDP_MS);

    private static final class Cliente {
        final ConexionTcp conexion;
        volatile Jugador jugador;

        Cliente(ConexionTcp conexion) {
            this.conexion = conexion;
        }

        String nombreParaLog() {
            Jugador j = jugador;
            return j != null ? "#" + j.id + " " + j.nombre : conexion.direccionRemota();
        }
    }

    /** Un competidor de la partida más lo que el servidor sabe de su conexión (TCP, UDP). */
    private static final class Jugador extends Competidor {
        final Cliente cliente;
        final EntradaRemota udp;
        boolean avisoUdpDado;

        Jugador(int id, String nombre, Cliente cliente, EntradaRemota udp, int piloto) {
            super(id, nombre, piloto);
            this.cliente = cliente;
            this.udp = udp;
        }

        static Jugador bot(int id, int piloto, NivelBot nivel) {
            Jugador bot = new Jugador(id, Catalogo.piloto(piloto).apellido(), null, null, piloto);
            bot.nivelBot = nivel;
            bot.listo = true;
            return bot;
        }
    }

    private static final class EntradaRemota {
        final int token;
        volatile int botones;
        volatile long ultimaLlegadaNanos;
        volatile SocketAddress direccion;
        boolean recibioAlguna;
        int ultimaSecuencia;
        int descartados;

        EntradaRemota(int token) {
            this.token = token;
        }
    }

    private interface Evento {
    }

    private record Recibido(Cliente cliente, Mensaje mensaje) implements Evento {
    }

    private record Desconectado(Cliente cliente, String motivo) implements Evento {
    }

    private final ServerSocket socketTcp;
    private final DatagramSocket socketUdp;
    private final OrganizadorPartida organizador;
    private final BlockingQueue<Evento> eventos = new LinkedBlockingQueue<>();
    private final List<Cliente> conexiones = new CopyOnWriteArrayList<>();
    private final AtomicReferenceArray<EntradaRemota> remotas = new AtomicReferenceArray<>(Config.MAX_JUGADORES);
    private final AtomicBoolean activo = new AtomicBoolean(true);
    private final SecureRandom azar = new SecureRandom();

    /** Mismos objetos que los del organizador, vistos con sus datos de conexión. Se mantienen juntos con agregarJugador/quitarJugador. */
    private final Map<Integer, Jugador> jugadores = new LinkedHashMap<>();
    private int idHost = -1;
    private int tickInicioCarrera;
    private int tick;

    private final int capacidad;

    private ServidorPartida(ServerSocket socketTcp, DatagramSocket socketUdp, ProveedorCircuitos proveedor, int capacidad) {
        this.capacidad = capacidad;
        this.socketTcp = socketTcp;
        this.socketUdp = socketUdp;
        this.organizador = new OrganizadorPartida(proveedor, capacidad);
    }

    private Fase fase() {
        return organizador.fase();
    }

    private void agregarJugador(Jugador jugador) {
        jugadores.put(jugador.id, jugador);
        organizador.agregar(jugador);
    }

    private void quitarJugador(int id) {
        jugadores.remove(id);
        organizador.quitar(id);
    }

    public static ServidorPartida crear(int puertoTcp, int puertoUdp, int capacidad, ProveedorCircuitos proveedor) throws IOException {
        ServerSocket tcp = new ServerSocket(puertoTcp);
        DatagramSocket udp;
        try {
            udp = new DatagramSocket(puertoUdp);
        } catch (IOException e) {
            tcp.close();
            throw e;
        }
        ServidorPartida servidor = new ServidorPartida(tcp, udp, proveedor,
            Math.max(Config.MIN_JUGADORES, Math.min(Config.MAX_JUGADORES, capacidad)));
        servidor.iniciarHilos();
        RegistroRed.log(ORIGEN, "Escuchando TCP en el puerto " + servidor.puerto() + " y UDP en el " + servidor.puertoUdp());
        return servidor;
    }

    public static ServidorPartida crear(int puertoTcp, int puertoUdp, ProveedorCircuitos proveedor) throws IOException {
        return crear(puertoTcp, puertoUdp, Config.MAX_JUGADORES, proveedor);
    }

    public int puerto() {
        return socketTcp.getLocalPort();
    }

    public int puertoUdp() {
        return socketUdp.getLocalPort();
    }

    public boolean activo() {
        return activo.get();
    }

    private void iniciarHilos() {
        hilo("servidor-aceptacion", this::aceptar);
        hilo("servidor-udp", this::recibirUdp);
        hilo("servidor-simulacion", this::correrSimulacion);
    }

    private static Thread hilo(String nombre, Runnable tarea) {
        Thread hilo = new Thread(tarea, nombre);
        hilo.setDaemon(true);
        hilo.start();
        return hilo;
    }

    private void aceptar() {
        while (activo.get()) {
            try {
                Socket socket = socketTcp.accept();
                Cliente cliente = new Cliente(new ConexionTcp(socket));
                conexiones.add(cliente);
                RegistroRed.log(ORIGEN, "Conexión entrante de " + cliente.conexion.direccionRemota());
                hilo("servidor-lector-" + cliente.conexion.direccionRemota(), () -> leer(cliente));
            } catch (IOException e) {
                if (activo.get() && !socketTcp.isClosed()) {
                    RegistroRed.log(ORIGEN, "Error al aceptar una conexión: " + e.getMessage());
                } else {
                    return;
                }
            } catch (RuntimeException e) {
                RegistroRed.log(ORIGEN, "Error inesperado al aceptar una conexión: " + e);
            }
        }
    }

    private void leer(Cliente cliente) {
        String motivo = "cerró la conexión";
        try {
            String linea;
            while ((linea = cliente.conexion.leerLinea()) != null) {
                Mensaje mensaje = Protocolo.leer(linea);
                if (mensaje == null) {
                    continue;
                }
                RegistroRed.log(ORIGEN, "<- " + cliente.nombreParaLog() + ": " + linea);
                if (mensaje.es(Protocolo.PING)) {
                    enviar(cliente, Protocolo.armar(Protocolo.PONG, mensaje.campo(0)));
                } else {
                    eventos.add(new Recibido(cliente, mensaje));
                }
            }
        } catch (SocketTimeoutException e) {
            motivo = "sin respuesta durante " + Config.TIMEOUT_TCP_MS / 1000 + " s";
        } catch (IOException e) {
            motivo = cliente.conexion.cerrada() ? "conexión cerrada" : "error de red: " + e.getMessage();
        } catch (RuntimeException e) {
            RegistroRed.log(ORIGEN, "Error inesperado con " + cliente.nombreParaLog() + ": " + e);
            motivo = "error interno";
        } finally {
            cliente.conexion.cerrar();
            eventos.add(new Desconectado(cliente, motivo));
        }
    }

    private void recibirUdp() {
        byte[] bufer = new byte[PaquetesUdp.LARGO_MAXIMO + 64];
        DatagramPacket paquete = new DatagramPacket(bufer, bufer.length);
        while (activo.get()) {
            try {
                paquete.setLength(bufer.length);
                socketUdp.receive(paquete);
            } catch (IOException e) {
                return;
            }
            try {
                procesarPaqueteUdp(bufer, paquete);
            } catch (RuntimeException e) {
                RegistroRed.log(ORIGEN, "Paquete UDP ignorado por error: " + e);
            }
        }
    }

    private void procesarPaqueteUdp(byte[] bufer, DatagramPacket paquete) {
        if (PerdidaSimulada.descartar()) {
            return;
        }
        PaquetesUdp.Entrada entrada = PaquetesUdp.leerEntrada(bufer, paquete.getLength());
        if (entrada == null || entrada.id() >= Config.MAX_JUGADORES) {
            return;
        }
        EntradaRemota remota = remotas.get(entrada.id());
        if (remota == null || remota.token != entrada.token()) {
            return;
        }
        if (remota.recibioAlguna && entrada.secuencia() <= remota.ultimaSecuencia) {
            remota.descartados++;
            return;
        }
        remota.recibioAlguna = true;
        remota.ultimaSecuencia = entrada.secuencia();
        SocketAddress origen = paquete.getSocketAddress();
        if (!origen.equals(remota.direccion)) {
            RegistroRed.log(ORIGEN, "UDP del jugador #" + entrada.id() + " desde " + origen);
            remota.direccion = origen;
        }
        remota.botones = entrada.botones();
        remota.ultimaLlegadaNanos = System.nanoTime();
    }

    private void correrSimulacion() {
        long siguiente = System.nanoTime();
        try {
            while (activo.get()) {
                long espera;
                while ((espera = siguiente - System.nanoTime()) > 0 && activo.get()) {
                    Evento evento = eventos.poll(espera, TimeUnit.NANOSECONDS);
                    if (evento != null) {
                        procesar(evento);
                    }
                }
                Evento evento;
                while ((evento = eventos.poll()) != null) {
                    procesar(evento);
                }
                if (!activo.get()) {
                    return;
                }
                simularTick();
                siguiente += NANOS_POR_TICK;
                if (System.nanoTime() - siguiente > MAX_ATRASO_NANOS) {
                    siguiente = System.nanoTime();
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException | Error e) {
            RegistroRed.log(ORIGEN, "Error inesperado en la simulación: " + e);
            e.printStackTrace();
            cerrar("Error interno del servidor (" + e.getClass().getSimpleName() + ")");
        }
    }

    private void simularTick() {
        tick++;
        if (fase() == Fase.CUENTA_REGRESIVA || fase() == Fase.CARRERA) {
            cargarEntradasDePersonas();
        }
        Suceso suceso = organizador.avanzar();
        if (organizador.simuloCarrera()) {
            avisarSiNoLlegaUdp();
            if (tick % TICKS_POR_ESTADO == 0 || organizador.cambioDeEstado()) {
                enviarEstado();
            }
        }
        switch (suceso) {
            case LARGADA:
                difundir(Protocolo.armar(Protocolo.LARGADA));
                break;
            case FIN_CLASIFICACION:
                difundir(Protocolo.armarGrilla(organizador.carrera().resultados()));
                break;
            case FIN_CARRERA:
                if (organizador.torneo() != null) {
                    difundir(EstadoTorneo.armar(organizador.torneo()));
                }
                difundir(Protocolo.armarResultados(organizador.carrera().resultados()));
                break;
            case CUENTA:
                tickInicioCarrera = tick;
                difundirCuenta();
                break;
            default:
                break;
        }
    }

    private void avisarSiNoLlegaUdp() {
        if (tick - tickInicioCarrera < Config.TIMEOUT_RED * Config.TICKS_POR_SEGUNDO) {
            return;
        }
        for (Jugador j : jugadores.values()) {
            if (!j.esBot() && !j.avisoUdpDado && j.udp.ultimaLlegadaNanos == 0) {
                j.avisoUdpDado = true;
                RegistroRed.log(ORIGEN, "AVISO: no llegó ninguna ENTRADA UDP de " + j.nombre
                    + ". Probablemente el firewall bloquea el UDP " + puertoUdp() + " en esta PC");
            }
        }
    }

    /** Las personas mandan sus botones por UDP; los bots los decide el organizador. Sin paquetes recientes, el auto queda sin tocar nada. */
    private void cargarEntradasDePersonas() {
        long ahora = System.nanoTime();
        for (Jugador jugador : jugadores.values()) {
            if (jugador.esBot()) {
                continue;
            }
            long llegada = jugador.udp.ultimaLlegadaNanos;
            boolean reciente = llegada != 0 && ahora - llegada <= TIMEOUT_ENTRADA_NANOS;
            PaquetesUdp.aEntrada(reciente ? jugador.udp.botones : 0, organizador.entradaDe(jugador.id));
        }
    }

    private void enviarEstado() {
        byte[] datos = PaquetesUdp.armarEstado(tick, organizador.carrera().foto(1f));
        for (Jugador jugador : jugadores.values()) {
            if (jugador.esBot()) {
                continue;
            }
            SocketAddress direccion = jugador.udp.direccion;
            if (direccion == null) {
                continue;
            }
            try {
                socketUdp.send(new DatagramPacket(datos, datos.length, direccion));
            } catch (IOException e) {
                RegistroRed.log(ORIGEN, "No se pudo mandar el ESTADO a " + jugador.nombre + ": " + e.getMessage());
            }
        }
    }

    private void procesar(Evento evento) {
        if (evento instanceof Desconectado d) {
            Jugador jugador = d.cliente().jugador;
            if (jugador != null) {
                RegistroRed.log(ORIGEN, "Se desconectó " + jugador.nombre + " (" + d.motivo() + ")");
                quitar(jugador);
            }
            conexiones.remove(d.cliente());
        } else if (evento instanceof Recibido r) {
            procesarMensaje(r.cliente(), r.mensaje());
        }
    }

    private void procesarMensaje(Cliente cliente, Mensaje mensaje) {
        Jugador jugador = cliente.jugador;
        if (jugador == null) {
            if (mensaje.es(Protocolo.UNIRSE)) {
                unir(cliente, mensaje);
            } else {
                RegistroRed.log(ORIGEN, "Se ignora " + mensaje.nombre() + " de una conexión que todavía no se unió");
            }
            return;
        }
        switch (mensaje.nombre()) {
            case Protocolo.ELEGIR_PILOTO:
                elegirPiloto(jugador, mensaje);
                break;
            case Protocolo.ELEGIR_CIRCUITO:
                elegirCircuito(jugador, mensaje);
                break;
            case Protocolo.ELEGIR_VUELTAS:
                elegirVueltas(jugador, mensaje);
                break;
            case Protocolo.ELEGIR_GRILLA:
                elegirGrilla(jugador, mensaje);
                break;
            case Protocolo.MOVER_GRILLA:
                moverEnGrilla(jugador, mensaje);
                break;
            case Protocolo.GRILLA_AL_AZAR:
                sortearGrilla(jugador);
                break;
            case Protocolo.ELEGIR_MODO:
                elegirModo(jugador, mensaje);
                break;
            case Protocolo.AGREGAR_CIRCUITO:
                agregarCircuito(jugador, mensaje);
                break;
            case Protocolo.QUITAR_CIRCUITO:
                quitarCircuito(jugador, mensaje);
                break;
            case Protocolo.SIGUIENTE_CARRERA:
                siguienteCarrera(jugador);
                break;
            case Protocolo.AGREGAR_BOT:
                agregarBot(jugador, mensaje);
                break;
            case Protocolo.QUITAR_BOT:
                quitarBot(jugador, mensaje);
                break;
            case Protocolo.NIVEL_BOT:
                cambiarNivelBot(jugador, mensaje);
                break;
            case Protocolo.LISTO:
                marcarListo(jugador, mensaje);
                break;
            case Protocolo.INICIAR:
                iniciar(jugador);
                break;
            case Protocolo.REVANCHA:
                revancha(jugador);
                break;
            case Protocolo.SALIR:
                quitar(jugador);
                break;
            default:
                RegistroRed.log(ORIGEN, "Mensaje desconocido de " + jugador.nombre + ": " + mensaje.nombre());
                break;
        }
    }

    private void unir(Cliente cliente, Mensaje mensaje) {
        int version = mensaje.entero(0, -1);
        String nombre = mensaje.campo(1);
        if (version != Config.VERSION_PROTOCOLO) {
            rechazar(cliente, Protocolo.VERSION_DISTINTA,
                "Tu juego es de otra versión (" + version + ", la de la partida es " + Config.VERSION_PROTOCOLO + ")");
        } else if (fase() != Fase.LOBBY) {
            rechazar(cliente, Protocolo.CARRERA_EN_CURSO, "La carrera ya empezó");
        } else if (organizador.cantidadDePersonas() >= Math.min(organizador.capacidad(), Config.MAX_PERSONAS)) {
            rechazar(cliente, Protocolo.PARTIDA_LLENA, "La partida está llena");
        } else if (!Protocolo.nombreValido(nombre)) {
            rechazar(cliente, Protocolo.NOMBRE_INVALIDO,
                "El nombre debe tener de 1 a " + Config.LARGO_MAXIMO_NOMBRE + " letras, números o espacios");
        } else if (nombreEnUso(nombre)) {
            rechazar(cliente, Protocolo.NOMBRE_REPETIDO, "Ya hay un jugador con ese nombre");
        } else {
            aceptar(cliente, nombre);
        }
    }

    private void aceptar(Cliente cliente, String nombre) {
        boolean esHost = jugadores.isEmpty();
        if (!organizador.hayLugar()) {
            sacarUltimoBot();
        }
        int id = organizador.primerIdLibre();
        EntradaRemota udp = new EntradaRemota(azar.nextInt());
        Jugador jugador = new Jugador(id, nombre, cliente, udp, organizador.primerPilotoLibre());
        agregarJugador(jugador);
        remotas.set(id, udp);
        cliente.jugador = jugador;
        if (esHost) {
            idHost = id;
        }
        RegistroRed.log(ORIGEN, nombre + " se unió con el id " + id + (esHost ? " (anfitrión)" : ""));
        enviar(cliente, Protocolo.armar(Protocolo.BIENVENIDA, id, udp.token, esHost ? 1 : 0, puertoUdp()));
        difundirLobby();
    }

    private void elegirPiloto(Jugador jugador, Mensaje mensaje) {
        if (fase() != Fase.LOBBY) {
            error(jugador.cliente, Protocolo.NO_PERMITIDO, "Ya no se puede cambiar de piloto");
            return;
        }
        int piloto = mensaje.entero(0, -1);
        if (!Catalogo.pilotoValido(piloto)) {
            RegistroRed.log(ORIGEN, "Piloto inválido de " + jugador.nombre + ": " + mensaje.campo(0));
            return;
        }
        Jugador duenio = duenioDelPiloto(piloto);
        if (duenio == jugador) {
            return;
        }
        if (duenio != null && !duenio.esBot()) {
            error(jugador.cliente, Protocolo.PILOTO_OCUPADO, "Ese piloto ya lo eligió otro jugador");
            return;
        }
        int anterior = jugador.piloto;
        jugador.piloto = piloto;
        if (duenio != null) {
            duenio.cambiarPiloto(anterior);
        }
        difundirLobby();
    }

    private void elegirCircuito(Jugador jugador, Mensaje mensaje) {
        if (jugador.id != idHost || fase() != Fase.LOBBY) {
            error(jugador.cliente, Protocolo.NO_PERMITIDO, "Solo el anfitrión puede elegir el circuito, y solo desde el lobby");
            return;
        }
        int circuito = mensaje.entero(0, -1);
        if (!Catalogo.circuitoValido(circuito)) {
            RegistroRed.log(ORIGEN, "Circuito inválido de " + jugador.nombre + ": " + mensaje.campo(0));
            return;
        }
        organizador.elegirCircuito(circuito);
        difundirLobby();
    }

    private void elegirVueltas(Jugador jugador, Mensaje mensaje) {
        if (jugador.id != idHost || fase() != Fase.LOBBY) {
            error(jugador.cliente, Protocolo.NO_PERMITIDO, "Solo el anfitrión puede elegir las vueltas, y solo desde el lobby");
            return;
        }
        int vueltas = mensaje.entero(0, -1);
        if (vueltas < Config.MIN_VUELTAS || vueltas > Config.MAX_VUELTAS) {
            RegistroRed.log(ORIGEN, "Vueltas inválidas de " + jugador.nombre + ": " + mensaje.campo(0));
            return;
        }
        organizador.elegirVueltas(vueltas);
        difundirLobby();
    }

    private void elegirGrilla(Jugador jugador, Mensaje mensaje) {
        if (!esHostEnLobby(jugador, "elegir cómo se arma la grilla")) {
            return;
        }
        int numero = mensaje.entero(0, -1);
        if (numero < 0 || numero >= ModoGrilla.values().length) {
            RegistroRed.log(ORIGEN, "Modo de grilla inválido de " + jugador.nombre + ": " + mensaje.campo(0));
            return;
        }
        organizador.elegirModoGrilla(ModoGrilla.desde(numero));
        difundirLobby();
    }

    private void moverEnGrilla(Jugador jugador, Mensaje mensaje) {
        if (!esHostEnLobby(jugador, "mover la grilla") || !grillaAMano(jugador)) {
            return;
        }
        if (!organizador.moverEnGrilla(mensaje.entero(0, -1), mensaje.entero(1, 0))) {
            RegistroRed.log(ORIGEN, "MOVER_GRILLA inválido de " + jugador.nombre + ": " + mensaje.campo(0) + ", " + mensaje.campo(1));
            return;
        }
        difundirLobby();
    }

    private void sortearGrilla(Jugador jugador) {
        if (!esHostEnLobby(jugador, "sortear la grilla") || !grillaAMano(jugador)) {
            return;
        }
        organizador.sortearGrilla();
        difundirLobby();
    }

    private boolean grillaAMano(Jugador jugador) {
        if (organizador.modoGrilla() != ModoGrilla.MANUAL) {
            error(jugador.cliente, Protocolo.NO_PERMITIDO, "La grilla solo se arma a mano cuando no hay clasificación ni sorteo");
            return false;
        }
        return true;
    }

    private void elegirModo(Jugador jugador, Mensaje mensaje) {
        if (!esHostEnLobby(jugador, "elegir el modo")) {
            return;
        }
        organizador.elegirModoTorneo(mensaje.campo(0).equals("1"));
        difundirLobby();
    }

    private void agregarCircuito(Jugador jugador, Mensaje mensaje) {
        if (!esHostEnLobby(jugador, "armar el calendario")) {
            return;
        }
        int circuito = mensaje.entero(0, -1);
        if (!Catalogo.circuitoValido(circuito)) {
            RegistroRed.log(ORIGEN, "Circuito inválido de " + jugador.nombre + ": " + mensaje.campo(0));
            return;
        }
        if (!organizador.agregarCircuito(circuito)) {
            error(jugador.cliente, Protocolo.NO_PERMITIDO, "El calendario admite hasta " + Config.MAX_CARRERAS_TORNEO + " carreras");
            return;
        }
        difundirLobby();
    }

    private void quitarCircuito(Jugador jugador, Mensaje mensaje) {
        if (!esHostEnLobby(jugador, "armar el calendario")) {
            return;
        }
        if (!organizador.quitarCircuito(mensaje.entero(0, -1))) {
            RegistroRed.log(ORIGEN, "QUITAR_CIRCUITO inválido de " + jugador.nombre + ": " + mensaje.campo(0));
            return;
        }
        difundirLobby();
    }

    private void agregarBot(Jugador jugador, Mensaje mensaje) {
        if (!esHostEnLobby(jugador, "agregar bots")) {
            return;
        }
        NivelBot nivel = NivelBot.desde(mensaje.entero(0, -1));
        if (nivel == null) {
            RegistroRed.log(ORIGEN, "Nivel de bot inválido: " + mensaje.campo(0));
            return;
        }
        if (!organizador.hayLugar()) {
            error(jugador.cliente, Protocolo.PARTIDA_LLENA, "La sala es de " + organizador.capacidad() + " autos y ya están todos");
            return;
        }
        int piloto = mensaje.entero(1, -1);
        if (piloto == -1) {
            piloto = organizador.primerPilotoLibre();
        } else if (!Catalogo.pilotoValido(piloto) || duenioDelPiloto(piloto) != null) {
            error(jugador.cliente, Protocolo.PILOTO_OCUPADO, "Ese piloto ya está en la sala");
            return;
        }
        Jugador bot = Jugador.bot(organizador.primerIdLibre(), piloto, nivel);
        agregarJugador(bot);
        difundirLobby();
    }

    private void quitarBot(Jugador jugador, Mensaje mensaje) {
        if (!esHostEnLobby(jugador, "quitar bots")) {
            return;
        }
        Jugador bot = jugadores.get(mensaje.entero(0, -1));
        if (bot == null || !bot.esBot()) {
            RegistroRed.log(ORIGEN, "QUITAR_BOT de algo que no es un bot: " + mensaje.campo(0));
            return;
        }
        quitarJugador(bot.id);
        difundirLobby();
    }

    private void cambiarNivelBot(Jugador jugador, Mensaje mensaje) {
        if (!esHostEnLobby(jugador, "cambiar el nivel de los bots")) {
            return;
        }
        Jugador bot = jugadores.get(mensaje.entero(0, -1));
        NivelBot nivel = NivelBot.desde(mensaje.entero(1, -1));
        if (bot == null || !bot.esBot() || nivel == null) {
            RegistroRed.log(ORIGEN, "NIVEL_BOT inválido: " + mensaje.campo(0) + ", " + mensaje.campo(1));
            return;
        }
        bot.nivelBot = nivel;
        difundirLobby();
    }

    private boolean esHostEnLobby(Jugador jugador, String accion) {
        if (jugador.id != idHost || fase() != Fase.LOBBY) {
            error(jugador.cliente, Protocolo.NO_PERMITIDO, "Solo el anfitrión puede " + accion + ", y solo desde el lobby");
            return false;
        }
        return true;
    }

    private void sacarUltimoBot() {
        Competidor ultimo = organizador.ultimoBot();
        if (ultimo != null) {
            quitarJugador(ultimo.id);
        }
    }

    private List<Jugador> enOrdenDeGrilla() {
        List<Jugador> orden = new ArrayList<>();
        for (Competidor c : organizador.enOrdenDeGrilla()) {
            orden.add(jugadores.get(c.id));
        }
        return orden;
    }

    private void marcarListo(Jugador jugador, Mensaje mensaje) {
        if (fase() != Fase.LOBBY) {
            error(jugador.cliente, Protocolo.NO_PERMITIDO, "La partida ya empezó");
            return;
        }
        jugador.listo = mensaje.campo(0).equals("1");
        difundirLobby();
    }

    private void iniciar(Jugador jugador) {
        if (jugador.id != idHost || fase() != Fase.LOBBY) {
            error(jugador.cliente, Protocolo.NO_PERMITIDO, "Solo el anfitrión puede iniciar, y solo desde el lobby");
            return;
        }
        if (!estadoLobby().sePuedeIniciar()) {
            error(jugador.cliente, Protocolo.FALTAN_JUGADORES,
                "Hacen falta al menos " + Config.MIN_JUGADORES + " autos y que todos estén listos");
            return;
        }
        try {
            organizador.iniciar();
        } catch (Exception e) {
            falloLaCarga(jugador, e);
            return;
        }
        if (organizador.torneo() != null) {
            difundir(EstadoTorneo.armar(organizador.torneo()));
        }
        empezoLaCarrera();
    }

    private void siguienteCarrera(Jugador jugador) {
        if (jugador.id != idHost || fase() != Fase.RESULTADOS || !organizador.hayMasCarreras()) {
            error(jugador.cliente, Protocolo.NO_PERMITIDO, "Solo el anfitrión puede largar la carrera siguiente, y solo desde los resultados");
            return;
        }
        try {
            organizador.siguienteCarrera();
        } catch (Exception e) {
            falloLaCarga(jugador, e);
            return;
        }
        difundir(EstadoTorneo.armar(organizador.torneo()));
        empezoLaCarrera();
    }

    private void falloLaCarga(Jugador quienPide, Exception e) {
        RegistroRed.log(ORIGEN, "No se pudo cargar el circuito: " + e);
        error(quienPide.cliente, Protocolo.CIRCUITO_NO_CARGO, "No se pudo cargar el circuito");
    }

    /** El organizador ya armó la carrera: se avisa a los clientes y se empieza a contar el tiempo sin paquetes UDP. */
    private void empezoLaCarrera() {
        tickInicioCarrera = tick;
        difundirCuenta();
    }

    private void difundirCuenta() {
        boolean clasificacion = organizador.enClasificacion();
        difundir(Protocolo.armarCuenta(organizador.archivoCircuitoEnCurso(), organizador.vueltasEnCurso(), Config.SEGUNDOS_CUENTA_REGRESIVA,
            clasificacion, clasificacion ? List.of() : organizador.grillaDeLargada()));
    }

    private void revancha(Jugador jugador) {
        if (jugador.id != idHost || fase() != Fase.RESULTADOS || organizador.hayMasCarreras()) {
            error(jugador.cliente, Protocolo.NO_PERMITIDO, "Solo el anfitrión puede pedir revancha, y solo en los resultados finales");
            return;
        }
        organizador.volverAlLobby();
        difundirLobby();
    }

    private void quitar(Jugador jugador) {
        if (!jugadores.containsKey(jugador.id)) {
            return;
        }
        quitarJugador(jugador.id);
        remotas.set(jugador.id, null);
        jugador.cliente.jugador = null;
        jugador.cliente.conexion.cerrar();
        organizador.marcarDesconectado(jugador.id);
        if (jugador.id == idHost) {
            cerrar("El anfitrión abandonó la partida");
        } else if (fase() == Fase.LOBBY) {
            difundirLobby();
        } else {
            difundir(Protocolo.armar(Protocolo.SALIO, jugador.id));
        }
    }

    private EstadoLobby estadoLobby() {
        List<JugadorLobby> lista = new ArrayList<>();
        for (Jugador j : enOrdenDeGrilla()) {
            lista.add(new JugadorLobby(j.id, j.nombre, j.piloto, j.listo, j.esBot() ? j.nivelBot.ordinal() : -1));
        }
        return new EstadoLobby(idHost, organizador.circuitoElegido(), organizador.vueltasElegidas(), organizador.modoGrilla(),
            organizador.modoTorneo(), List.copyOf(organizador.calendario()), organizador.capacidad(), lista);
    }

    private void difundirLobby() {
        difundir(estadoLobby().aLinea());
    }

    private void difundir(String linea) {
        for (Jugador jugador : jugadores.values()) {
            if (!jugador.esBot()) {
                enviar(jugador.cliente, linea);
            }
        }
    }

    private void error(Cliente cliente, String codigo, String detalle) {
        enviar(cliente, Protocolo.armar(Protocolo.ERROR, codigo, Protocolo.limpiarTexto(detalle)));
    }

    private void rechazar(Cliente cliente, String codigo, String detalle) {
        error(cliente, codigo, detalle);
        cliente.conexion.cerrar();
    }

    private void enviar(Cliente cliente, String linea) {
        try {
            cliente.conexion.enviar(linea);
            RegistroRed.log(ORIGEN, "-> " + cliente.nombreParaLog() + ": " + linea);
        } catch (IOException e) {
            RegistroRed.log(ORIGEN, "No se pudo enviar a " + cliente.nombreParaLog() + ": " + e.getMessage());
            cliente.conexion.cerrar();
        }
    }

    private Jugador duenioDelPiloto(int piloto) {
        Competidor duenio = organizador.duenioDelPiloto(piloto);
        return duenio == null ? null : jugadores.get(duenio.id);
    }

    private boolean nombreEnUso(String nombre) {
        for (Jugador j : jugadores.values()) {
            if (!j.esBot() && j.nombre.equalsIgnoreCase(nombre)) {
                return true;
            }
        }
        return false;
    }

    public void cerrar() {
        cerrar("El anfitrión cerró la partida");
    }

    private void cerrar(String motivo) {
        if (!activo.compareAndSet(true, false)) {
            return;
        }
        RegistroRed.log(ORIGEN, "Cerrando la partida: " + motivo);
        String linea = Protocolo.armar(Protocolo.CERRADA, Protocolo.limpiarTexto(motivo));
        for (Cliente cliente : conexiones) {
            try {
                cliente.conexion.enviar(linea);
            } catch (IOException e) {
            }
            cliente.conexion.cerrar();
        }
        try {
            socketTcp.close();
        } catch (IOException e) {
        }
        socketUdp.close();
    }
}
