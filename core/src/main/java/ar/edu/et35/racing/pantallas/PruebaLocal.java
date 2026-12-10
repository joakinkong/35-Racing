package ar.edu.et35.racing.pantallas;

import ar.edu.et35.racing.Main;
import ar.edu.et35.racing.juego.Catalogo;
import ar.edu.et35.racing.juego.InfoCircuito;
import ar.edu.et35.racing.juego.ModoGrilla;
import ar.edu.et35.racing.juego.NivelBot;
import ar.edu.et35.racing.juego.OrganizadorPartida;
import ar.edu.et35.racing.juego.OrganizadorPartida.Competidor;
import ar.edu.et35.racing.juego.PartidaLocal;
import ar.edu.et35.racing.util.Config;
import ar.edu.et35.racing.util.Paleta;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input.Keys;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.ui.Image;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton.TextButtonStyle;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;

/**
 * Configuración de una partida sin red, con las mismas opciones que la sala de espera de "Crear partida":
 * personas (1 o 2) y sus pilotos, cantidad de autos, qué bots y de qué nivel, circuito o calendario, vueltas,
 * modo de grilla y carrera o torneo. Todo se guarda en un {@link OrganizadorPartida}, el mismo que usa el servidor.
 */
public class PruebaLocal extends PantallaBase {
    private static final float ANCHO_COLUMNA_IZQUIERDA = 540f;
    private static final float ANCHO_COLUMNA_DERECHA = 660f;
    private static final float SEPARACION_COLUMNAS = 16f;
    private static final float PADDING_TARJETA = 18f;
    private static final float ANCHO_DENTRO_IZQUIERDA = ANCHO_COLUMNA_IZQUIERDA - 2 * PADDING_TARJETA;
    private static final float ANCHO_DENTRO_DERECHA = ANCHO_COLUMNA_DERECHA - 2 * PADDING_TARJETA;
    private static final float ALTO_FILA_AUTO = 26f;
    private static final float ALTO_LISTA_AUTOS = 150f;
    private static final float ANCHO_NIVEL_BOT = 92f;
    private static final float ANCHO_QUITAR_BOT = 28f;
    private static final float ALTO_BOTON_BOT = 25f;
    private static final float ANCHO_NOMBRE_CON_FLECHAS = 160f;
    private static final float ANCHO_LUGAR = 28f;
    private static final float ANCHO_FLECHA_GRILLA = 24f;
    private static final float ANCHO_SORTEO = 150f;
    private static final float ANCHO_CODIGO = 60f;
    private static final float ALTO_FILA_PILOTO = 32f;
    private static final float ANCHO_ESCUDERIA = 122f;
    private static final float ANCHO_FRANJA = 5f;
    private static final float ANCHO_BOTON_PILOTO = 236f;
    private static final float ANCHO_PESTANIA = 150f;
    private static final float BORDE_PILOTO = 2f;
    private static final float ALTO_BOTON = 48f;
    private static final float ALTO_SELECTOR = 30f;
    private static final float ANCHO_FLECHA = 48f;
    private static final float ANCHO_ETIQUETA_SELECTOR = 150f;
    private static final int COLUMNAS_CALENDARIO = 4;
    private static final float ALTO_FILA_CALENDARIO = 24f;
    private static final float SEPARACION_CALENDARIO = 2f;
    private static final float ANCHO_CELDA_CALENDARIO = ANCHO_DENTRO_DERECHA / COLUMNAS_CALENDARIO - SEPARACION_CALENDARIO;
    private static final int MAX_PERSONAS_LOCALES = PartidaLocal.MAX_JUGADORES_LOCALES;

    private final OrganizadorPartida organizador;
    private final Table panelAutos = tarjeta(Paleta.SECUNDARIO);
    private final Table panelCarrera = tarjeta();
    private final Table panelPilotos = tarjeta();
    private final Table panelBotones = new Table();
    private final Label mensajeError = new Label("", skin, "alerta");
    private ScrollPane listaAutos;
    private float desplazamientoLista;
    private boolean verCalendario;
    private boolean agregandoBots;
    private int personaElegida;
    private NivelBot nivelNuevoBot = NivelBot.MEDIO;

    public PruebaLocal(Main juego) {
        this(juego, Config.CIRCUITO);
    }

    public PruebaLocal(Main juego, String archivo) {
        this(juego, archivo, null);
    }

    public PruebaLocal(Main juego, String archivo, PartidaLocal partida) {
        this(juego, crear(juego, archivo, partida));
    }

    /** Vuelve a configurar una partida ya armada (al salir de una carrera o de los resultados): conserva todo lo elegido. */
    public PruebaLocal(Main juego, OrganizadorPartida organizador) {
        super(juego);
        this.organizador = organizador;

        panelBotones.top();
        Table izquierda = new Table();
        izquierda.top();
        izquierda.add(panelAutos).width(ANCHO_COLUMNA_IZQUIERDA).padBottom(SEPARACION_COLUMNAS).row();
        izquierda.add(panelCarrera).width(ANCHO_COLUMNA_IZQUIERDA).left();
        Table derecha = new Table();
        derecha.top();
        derecha.add(panelPilotos).width(ANCHO_COLUMNA_DERECHA).padBottom(SEPARACION_COLUMNAS).row();
        derecha.add(panelBotones).width(ANCHO_COLUMNA_DERECHA);

        contenido.add(titular("SIN RED  ·  MISMA PC", "PRUEBA LOCAL")).left().padBottom(10).row();
        Table cuerpo = new Table();
        cuerpo.add(izquierda).width(ANCHO_COLUMNA_IZQUIERDA).top().padRight(SEPARACION_COLUMNAS);
        cuerpo.add(derecha).width(ANCHO_COLUMNA_DERECHA).top();
        contenido.add(cuerpo).row();
        Table pie = new Table();
        pie.add(mensajeError).left().expandX();
        pie.add(new Label("J1: WASD   ·   J2: FLECHAS   ·   ESC: MENÚ", skin, "etiqueta")).right();
        contenido.add(pie).growX().height(24).padTop(6);

        reconstruir();
    }

    private static OrganizadorPartida crear(Main juego, String archivo, PartidaLocal partida) {
        PartidaLocal inicial = partida != null ? partida : PartidaLocal.dosJugadoresSinBots();
        OrganizadorPartida organizador = inicial.organizar(juego::cargarCircuitoLocal);
        organizador.elegirCircuito(Math.max(0, Catalogo.indiceDeCircuito(archivo)));
        return organizador;
    }

    // ---- Lectura del estado ----

    private List<Competidor> personas() {
        List<Competidor> personas = new ArrayList<>();
        for (Competidor c : organizador.competidores()) {
            if (!c.esBot()) {
                personas.add(c);
            }
        }
        return personas;
    }

    private Competidor personaActual() {
        List<Competidor> personas = personas();
        return personas.get(Math.min(personaElegida, personas.size() - 1));
    }

    // ---- Armado de la pantalla ----

    private void reconstruir() {
        if (listaAutos != null) {
            desplazamientoLista = listaAutos.getScrollY();
        }
        panelAutos.clearChildren();
        panelCarrera.clearChildren();
        panelPilotos.clearChildren();
        panelBotones.clearChildren();
        mensajeError.setText("");
        armarAutos();
        armarCarrera();
        if (organizador.modoTorneo() && verCalendario) {
            armarCalendario();
        } else {
            armarPilotos();
        }
        armarBotones();
    }

    private void cambiar(Runnable accion) {
        accion.run();
        reconstruir();
    }

    private Label etiqueta(String texto, String estilo) {
        Label label = new Label(texto, skin, estilo);
        label.setEllipsis(true);
        return label;
    }

    private Table selector(String nombre, String valor, Runnable menos, Runnable mas) {
        Table fila = new Table();
        fila.add(etiqueta(nombre, "etiqueta")).width(ANCHO_ETIQUETA_SELECTOR).left();
        fila.add(boton("<", () -> cambiar(menos))).width(ANCHO_FLECHA).height(ALTO_SELECTOR);
        fila.add(new Label(valor, skin, "numeros")).expandX();
        fila.add(boton(">", () -> cambiar(mas))).width(ANCHO_FLECHA).height(ALTO_SELECTOR);
        return fila;
    }

    private void armarAutos() {
        boolean armaLaGrilla = organizador.modoGrilla() == ModoGrilla.MANUAL;
        int autos = organizador.cantidadDeAutos();
        int personas = personas().size();
        Table cabecera = new Table();
        cabecera.add(etiqueta("AUTOS  " + autos + " / " + organizador.capacidad() + "   ·   PERSONAS  " + personas + " / " + MAX_PERSONAS_LOCALES,
            "etiqueta")).left().expandX();
        if (armaLaGrilla) {
            cabecera.add(boton("SORTEAR GRILLA", () -> cambiar(organizador::sortearGrilla))).size(ANCHO_SORTEO, ALTO_BOTON_BOT);
        }
        panelAutos.add(cabecera).width(ANCHO_DENTRO_IZQUIERDA).padBottom(4).row();
        panelAutos.add(selector("PERSONAS", String.valueOf(personas), () -> cambiarPersonas(personas - 1), () -> cambiarPersonas(personas + 1)))
            .width(ANCHO_DENTRO_IZQUIERDA).padBottom(2).row();
        panelAutos.add(selector("AUTOS", String.valueOf(autos), () -> cambiarAutos(autos - 1), () -> cambiarAutos(autos + 1)))
            .width(ANCHO_DENTRO_IZQUIERDA).padBottom(4).row();
        panelAutos.add(etiqueta(textoDeGrilla(), "apagado")).width(ANCHO_DENTRO_IZQUIERDA).left().padBottom(4).row();

        Table lista = new Table();
        lista.top();
        List<Competidor> orden = organizador.enOrdenDeGrilla();
        for (int lugar = 0; lugar < orden.size(); lugar++) {
            Competidor auto = orden.get(lugar);
            lista.add(new Image(recursos.color(Paleta.colorDePiloto(auto.piloto)))).size(ANCHO_FRANJA, 20).padRight(10);
            lista.add(etiqueta(String.valueOf(lugar + 1), "etiqueta")).width(ANCHO_LUGAR).height(ALTO_FILA_AUTO).left();
            lista.add(etiqueta(auto.nombre, "default")).width(ANCHO_NOMBRE_CON_FLECHAS).height(ALTO_FILA_AUTO).left();
            lista.add(etiqueta(Catalogo.piloto(auto.piloto).codigo(), "suave")).width(ANCHO_CODIGO).height(ALTO_FILA_AUTO).left();
            if (armaLaGrilla) {
                Table flechas = new Table();
                TextButton sube = boton("^", () -> cambiar(() -> organizador.moverEnGrilla(auto.id, -1)));
                sube.setDisabled(lugar == 0);
                TextButton baja = boton("v", () -> cambiar(() -> organizador.moverEnGrilla(auto.id, 1)));
                baja.setDisabled(lugar == orden.size() - 1);
                flechas.add(sube).size(ANCHO_FLECHA_GRILLA, ALTO_BOTON_BOT).padRight(2);
                flechas.add(baja).size(ANCHO_FLECHA_GRILLA, ALTO_BOTON_BOT);
                lista.add(flechas).padRight(6);
            }
            if (auto.esBot()) {
                lista.add(controlDeBot(auto)).right().expandX().padRight(12).row();
            } else {
                lista.add(new Label("PERSONA", skin, "etiqueta")).right().expandX().padRight(12).row();
            }
        }
        ScrollPane desplazable = new ScrollPane(lista, skin);
        desplazable.setScrollingDisabled(true, false);
        desplazable.setFadeScrollBars(false);
        desplazable.setOverscroll(false, false);
        panelAutos.add(desplazable).width(ANCHO_DENTRO_IZQUIERDA).height(ALTO_LISTA_AUTOS).top();
        desplazable.setSize(ANCHO_DENTRO_IZQUIERDA, ALTO_LISTA_AUTOS);
        desplazable.layout();
        desplazable.setScrollY(desplazamientoLista);
        desplazable.updateVisualScroll();
        this.listaAutos = desplazable;
    }

    private String textoDeGrilla() {
        switch (organizador.modoGrilla()) {
            case CLASIFICACION:
                return "Largada: el orden de la clasificación";
            case AL_AZAR:
                return "Largada: se sortea antes de cada carrera";
            default:
                return "Largada: la de esta lista. Subí y bajá con ^ y v, o sorteá";
        }
    }

    private Table controlDeBot(Competidor bot) {
        NivelBot siguiente = NivelBot.values()[(bot.nivelBot.ordinal() + 1) % NivelBot.values().length];
        Table control = new Table();
        control.add(boton(bot.nivelBot.nombre(), () -> cambiar(() -> bot.nivelBot = siguiente))).size(ANCHO_NIVEL_BOT, ALTO_BOTON_BOT).padRight(3);
        control.add(boton("X", () -> cambiar(() -> organizador.quitar(bot.id)))).size(ANCHO_QUITAR_BOT, ALTO_BOTON_BOT);
        return control;
    }

    private void armarCarrera() {
        if (organizador.modoTorneo()) {
            armarResumenCalendario();
        } else {
            armarCircuito();
        }
        panelCarrera.add(selector("VUELTAS", String.valueOf(organizador.vueltasElegidas()),
            () -> organizador.elegirVueltas(organizador.vueltasElegidas() - 1),
            () -> organizador.elegirVueltas(organizador.vueltasElegidas() + 1))).width(ANCHO_DENTRO_IZQUIERDA).padBottom(4).row();
        panelCarrera.add(selector("GRILLA", organizador.modoGrilla().nombre(),
            () -> organizador.elegirModoGrilla(organizador.modoGrilla().anterior()),
            () -> organizador.elegirModoGrilla(organizador.modoGrilla().siguiente()))).width(ANCHO_DENTRO_IZQUIERDA).padBottom(4).row();
        Runnable cambiarModo = () -> organizador.elegirModoTorneo(!organizador.modoTorneo());
        panelCarrera.add(selector("MODO", organizador.modoTorneo() ? "TORNEO" : "CARRERA", cambiarModo, cambiarModo))
            .width(ANCHO_DENTRO_IZQUIERDA).row();
    }

    private void armarCircuito() {
        int actual = organizador.circuitoElegido();
        InfoCircuito info = Catalogo.circuito(actual);
        panelCarrera.add(etiqueta(info.gp() + " - " + info.ciudad(), "subtitulo")).width(ANCHO_DENTRO_IZQUIERDA).left().row();
        panelCarrera.add(etiqueta(String.valueOf(info.km()).replace('.', ',') + " km  ·  " + info.curvas() + " curvas", "suave"))
            .width(ANCHO_DENTRO_IZQUIERDA).left().padBottom(8).row();
        int total = Catalogo.CIRCUITOS.size();
        panelCarrera.add(selector("CIRCUITO", (actual + 1) + " / " + total,
            () -> organizador.elegirCircuito(Math.floorMod(actual - 1, total)),
            () -> organizador.elegirCircuito(Math.floorMod(actual + 1, total)))).width(ANCHO_DENTRO_IZQUIERDA).padBottom(4).row();
    }

    private void armarResumenCalendario() {
        int carreras = organizador.calendario().size();
        panelCarrera.add(etiqueta("Torneo de " + carreras + (carreras == 1 ? " carrera" : " carreras"), "subtitulo"))
            .width(ANCHO_DENTRO_IZQUIERDA).left().row();
        StringJoiner nombres = new StringJoiner(" · ");
        for (int circuito : organizador.calendario()) {
            nombres.add(Catalogo.circuito(circuito).gpCorto());
        }
        panelCarrera.add(etiqueta(nombres.toString(), "suave")).width(ANCHO_DENTRO_IZQUIERDA).left().padBottom(8).row();
        Table fila = new Table();
        fila.add(etiqueta("CALENDARIO", "etiqueta")).width(ANCHO_ETIQUETA_SELECTOR).left();
        fila.add(boton(verCalendario ? "ELEGIR PILOTO" : "ARMAR CALENDARIO", () -> cambiar(() -> verCalendario = !verCalendario)))
            .growX().height(ALTO_SELECTOR);
        panelCarrera.add(fila).width(ANCHO_DENTRO_IZQUIERDA).padBottom(4).row();
    }

    private void armarCalendario() {
        panelPilotos.add(etiqueta("CALENDARIO  ·  TOCÁ UNA CARRERA PARA SACARLA", "etiqueta"))
            .colspan(COLUMNAS_CALENDARIO).left().padBottom(6).row();
        List<Integer> calendario = organizador.calendario();
        for (int i = 0; i < calendario.size(); i++) {
            int lugar = i;
            TextButton carrera = botonChico((i + 1) + ". " + Catalogo.circuito(calendario.get(i)).gpCorto(), ANCHO_CELDA_CALENDARIO,
                () -> cambiar(() -> organizador.quitarCircuito(lugar)));
            carrera.setDisabled(calendario.size() == 1);
            agregarCeldaCalendario(carrera, i);
        }
        panelPilotos.row();
        boolean hayLugar = calendario.size() < Config.MAX_CARRERAS_TORNEO;
        panelPilotos.add(etiqueta("CIRCUITOS  ·  TOCÁ UNO PARA SUMARLO; SE PUEDEN REPETIR", "etiqueta"))
            .colspan(COLUMNAS_CALENDARIO).left().padTop(12).padBottom(6).row();
        for (int i = 0; i < Catalogo.CIRCUITOS.size(); i++) {
            int circuito = i;
            TextButton agregar = botonChico(Catalogo.circuito(i).gpCorto(), ANCHO_CELDA_CALENDARIO,
                () -> cambiar(() -> organizador.agregarCircuito(circuito)));
            agregar.setDisabled(!hayLugar);
            agregarCeldaCalendario(agregar, i);
        }
    }

    private void agregarCeldaCalendario(Actor celda, int indice) {
        panelPilotos.add(celda).width(ANCHO_CELDA_CALENDARIO).height(ALTO_FILA_CALENDARIO).pad(SEPARACION_CALENDARIO / 2f).left();
        if ((indice + 1) % COLUMNAS_CALENDARIO == 0) {
            panelPilotos.row();
        }
    }

    private void armarPilotos() {
        Table modos = new Table();
        List<Competidor> personas = personas();
        for (int i = 0; i < personas.size(); i++) {
            int indice = i;
            String texto = personas.size() == 1 ? "MI PILOTO" : "PILOTO J" + (i + 1);
            modos.add(botonModo(texto, !agregandoBots && personaElegida == i, () -> cambiar(() -> {
                agregandoBots = false;
                personaElegida = indice;
            }))).width(ANCHO_PESTANIA).height(ALTO_SELECTOR).padRight(4);
        }
        modos.add(botonModo("AGREGAR BOTS", agregandoBots, () -> cambiar(() -> agregandoBots = true)))
            .width(ANCHO_PESTANIA).height(ALTO_SELECTOR).padRight(12);
        if (agregandoBots) {
            NivelBot siguiente = NivelBot.values()[(nivelNuevoBot.ordinal() + 1) % NivelBot.values().length];
            modos.add(etiqueta("NIVEL", "etiqueta")).padRight(6);
            modos.add(boton(nivelNuevoBot.nombre(), () -> cambiar(() -> nivelNuevoBot = siguiente))).size(ANCHO_NIVEL_BOT, ALTO_SELECTOR);
        }
        panelPilotos.add(modos).colspan(4).left().padBottom(8).row();
        if (agregandoBots) {
            panelPilotos.add(etiqueta(organizador.hayLugar() ? "TOCÁ UN PILOTO LIBRE PARA SUMARLO COMO BOT; TOCÁ UN BOT PARA SACARLO"
                : "LA PARTIDA ESTÁ LLENA: SACÁ UN BOT PARA SUMAR OTRO", "apagado")).colspan(4).left().padBottom(6).row();
        }
        for (int escuderia = 0; escuderia < Catalogo.ESCUDERIAS.size(); escuderia++) {
            panelPilotos.add(new Image(recursos.color(Paleta.colorDeEscuderia(escuderia)))).size(ANCHO_FRANJA, ALTO_FILA_PILOTO - 8).padRight(8);
            panelPilotos.add(etiqueta(Catalogo.ESCUDERIAS.get(escuderia).nombre(), "suave")).width(ANCHO_ESCUDERIA)
                .height(ALTO_FILA_PILOTO).left();
            for (int k = 0; k < 2; k++) {
                panelPilotos.add(botonPiloto(escuderia * 2 + k)).width(ANCHO_BOTON_PILOTO + 2 * BORDE_PILOTO).height(ALTO_FILA_PILOTO);
            }
            panelPilotos.row();
        }
    }

    private TextButton botonModo(String texto, boolean activo, Runnable accion) {
        return activo ? botonPrimario(texto, accion) : boton(texto, accion);
    }

    private Table botonPiloto(int piloto) {
        int escuderia = Catalogo.piloto(piloto).escuderia();
        Competidor duenio = organizador.duenioDelPiloto(piloto);
        Competidor yo = personaActual();
        boolean esMio = duenio == yo;
        boolean deOtraPersona = duenio != null && !duenio.esBot() && !esMio;
        boolean modoBots = agregandoBots;

        Color color = Paleta.colorDeEscuderia(escuderia);
        TextButtonStyle estilo = new TextButtonStyle(recursos.color(color), recursos.color(color.cpy().mul(0.7f, 0.7f, 0.7f, 1f)),
            null, skin.getFont("chico"));
        estilo.over = recursos.color(color.cpy().lerp(Color.WHITE, 0.3f));
        estilo.disabled = recursos.color(Paleta.SUPERFICIE_ALTA);
        estilo.fontColor = Paleta.textoSobre(color);
        estilo.disabledFontColor = Paleta.TEXTO_APAGADO;

        String texto = Catalogo.piloto(piloto).apellido();
        if (duenio != null) {
            texto += "  ·  " + (duenio.esBot() ? "BOT" : "J" + (personas().indexOf(duenio) + 1));
        }
        TextButton boton = new TextButton(texto, estilo);
        boton.getLabel().setEllipsis(true);
        boton.getLabelCell().width(ANCHO_BOTON_PILOTO - 16);
        boolean desactivado = modoBots ? (duenio != null && !duenio.esBot()) || (duenio == null && !organizador.hayLugar()) : deOtraPersona;
        boton.setDisabled(desactivado);
        boton.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent evento, Actor actor) {
                cambiar(() -> {
                    if (modoBots) {
                        if (duenio == null) {
                            organizador.sumarBot(nivelNuevoBot, piloto);
                        } else if (duenio.esBot()) {
                            organizador.quitar(duenio.id);
                        }
                    } else if (!esMio) {
                        int anterior = yo.piloto;
                        yo.piloto = piloto;
                        if (duenio != null) {
                            duenio.cambiarPiloto(anterior);
                        }
                    }
                });
            }
        });

        Table marco = new Table();
        if (duenio != null && !duenio.esBot() && (esMio || modoBots)) {
            marco.setBackground(recursos.color(Paleta.PRIMARIO));
        }
        marco.add(boton).width(ANCHO_BOTON_PILOTO).height(ALTO_FILA_PILOTO - 2 * BORDE_PILOTO).pad(BORDE_PILOTO);
        return marco;
    }

    private void armarBotones() {
        float ancho = (ANCHO_COLUMNA_DERECHA - 8f) / 2f;
        panelBotones.add(botonPrimario(organizador.modoTorneo() ? "INICIAR TORNEO" : "INICIAR CARRERA", this::iniciar))
            .width(ancho).height(ALTO_BOTON).padRight(8);
        panelBotones.add(boton("VOLVER", this::volver)).width(ancho).height(ALTO_BOTON);
    }

    // ---- Acciones ----

    /** Con 2 personas, la segunda toma un piloto libre; si la partida está llena, deja su lugar un bot. */
    private void cambiarPersonas(int cantidad) {
        List<Competidor> personas = personas();
        int deseada = Math.max(1, Math.min(MAX_PERSONAS_LOCALES, cantidad));
        if (deseada > personas.size()) {
            if (!organizador.hayLugar()) {
                Competidor bot = organizador.ultimoBot();
                if (bot == null) {
                    return;
                }
                organizador.quitar(bot.id);
            }
            Competidor nueva = new Competidor(organizador.primerIdLibre(), "Jugador " + (personas.size() + 1), organizador.primerPilotoLibre());
            nueva.listo = true;
            organizador.agregar(nueva);
        } else if (deseada < personas.size()) {
            organizador.quitar(personas.get(personas.size() - 1).id);
            personaElegida = 0;
        }
        reconstruir();
    }

    /** Suma o saca bots del final hasta llegar a la cantidad de autos pedida; nunca baja de la cantidad de personas. */
    private void cambiarAutos(int total) {
        int deseado = Math.max(personas().size(), Math.min(organizador.capacidad(), total));
        while (organizador.cantidadDeAutos() < deseado && organizador.sumarBot(nivelNuevoBot, -1) != null) {
        }
        while (organizador.cantidadDeAutos() > deseado) {
            Competidor bot = organizador.ultimoBot();
            if (bot == null) {
                break;
            }
            organizador.quitar(bot.id);
        }
        reconstruir();
    }

    private void iniciar() {
        try {
            organizador.iniciar();
        } catch (Exception e) {
            mensajeError.setText("No se pudo cargar el circuito");
            return;
        }
        juego.setPartidaLocal(organizador);
        juego.irA(new PantallaCarrera(juego, organizador));
    }

    @Override
    protected void actualizar(float delta) {
        if (Gdx.input.isKeyJustPressed(Keys.ENTER)) {
            iniciar();
        }
    }

    @Override
    protected void volver() {
        juego.irA(new MenuPrincipal(juego));
    }
}
