# Etapa 22: Versión web para PIT WALL

## Objetivo

Sumar 35 Racing como minijuego de PIT WALL, la página de estadísticas de F1 (repositorio `Pitwall-F1`, publicada en GitHub Pages). Un navegador no puede abrir sockets TCP ni UDP, así que el juego de red no se puede llevar tal cual; lo que sí se puede es la parte local: de 1 a 2 personas en la misma PC, con pantalla dividida, contra bots. El juego web vive entero dentro del repositorio de PIT WALL (`docs/juego/`) y no toca este repositorio: el juego de escritorio sigue igual.

## Qué se hizo

La versión web es JavaScript sin frameworks ni paso de compilación (módulos ES y un `<canvas>`), como el resto de PIT WALL. Es un port del código Java, clase por clase.

| Archivo web (`docs/juego/js/`) | Port de | Qué hace |
|---|---|---|
| `config.js`, `catalogo.js` | `Config`, `ParametrosAuto`, `Catalogo`, `NivelBot`, `ModoGrilla` | Constantes, escuderías, 22 pilotos, 24 circuitos y niveles de bot |
| `circuito.js` | `Circuito`, `CargadorCircuito`, `ZonaCruce` | Lee el JSON vectorial, arma la grilla de colisión de 4 px y resuelve los cruces |
| `auto.js` | `Auto`, `EntradaAuto` | La física arcade, con los mismos parámetros |
| `carrera.js` | `Carrera`, `Participante` | Puntos de control, vueltas, choques entre autos, cierre y clasificación |
| `bots.js` | `RecorridoBot`, `PilotoBot` | Trazada ideal, perfil de velocidades y piloto con errores según el nivel |
| `torneo.js`, `organizador.js` | `Torneo`, `OrganizadorPartida` | Las reglas de la partida: grilla, clasificación, torneo y fases |
| `vista.js`, `entorno.js` | `VistaCircuito`, `Pianos`, `VistaAuto`, `DisposicionEntorno`, `VistaEntorno` | Dibujo de la pista, los pianos, los autos y el entorno con los sprites |
| `hud.js` | `TorreHud`, `MiniMapa`, paneles de `PantallaCarrera` | Torre de tiempos, mapa en vivo, paneles de cada jugador y carteles |
| `ui.js`, `main.js` | `PruebaLocal`, `PantallaGrilla`, `Resultados`, `PantallaCarrera` | Menú con las mismas opciones que la prueba local, grilla, resultados, bucle a paso fijo y pantalla dividida |

Además, un botón con el logo de 35 Racing en la barra superior de PIT WALL lleva al juego, y el menú principal del juego tiene el logo de PIT WALL, que vuelve a la página.

## Decisiones

**Solo local.** Para jugar en red desde el navegador haría falta WebSocket o WebRTC y un servidor aparte; es otro proyecto y queda fuera. La versión web no tiene red.

**Mismo código, no una reescritura.** Se portó la lógica línea por línea (mismos nombres, mismas constantes) para que el juego se comporte igual. Las reglas de partida son las del `OrganizadorPartida` de la etapa 21, así que el menú web ofrece exactamente lo mismo que la prueba local de escritorio.

**Un circuito se carga cuando se elige.** Los 24 JSON suman 1,7 MB; se piden uno por uno y se guardan en memoria.

**Dibujo con transformaciones del canvas.** El mundo se dibuja con el eje Y hacia arriba, como en LibGDX, con una transformación por panel; cada jugador tiene su cámara y su recorte. La interfaz se dibuja a 1280x720 y se escala a la ventana. El circuito se arma en bloques de 256 muestras que se descartan si quedan fuera de cámara.

**Teclado únicamente.** J1 con WASD y J2 con flechas (con un solo jugador sirven las dos). En celulares el menú avisa que hace falta teclado.

**Créditos.** Los trazados vienen de f1-circuits-svg (Jules Roy, CC BY 4.0) y el menú lo indica. Los sprites del entorno son de Modern Exteriors de LimeZu, un pack pago; se incluyen igual que en el juego de escritorio, y conviene revisar su licencia antes de publicar el sitio.

## Diferencias con la versión de escritorio

- El azar de los bots no es el de `java.util.Random`: usa otra función con semilla. Los errores de los bots "fácil" y "medio" ocurren en otros momentos, pero con la misma frecuencia y duración.
- Java calcula con `float` y usa tablas para seno y coseno; JavaScript usa `double`. Con las mismas teclas apretadas, el auto coincide al centésimo durante unos 3 segundos y después se separa de a décimas de grado (medido: 0,6° a los 6 segundos, después de un rebote contra el muro). No se nota al jugar.
- Los círculos de la pista son círculos exactos y no polígonos de 24 lados. La disposición del entorno es distinta (otra función de azar), pero con las mismas reglas de ubicación.

## Verificación

Pruebas con Node en `docs/juego/tests/` (`node tests/prueba_*.mjs` desde `docs/juego`):

- **Contra Java.** Mejor vuelta de un bot solo en Monza (`PruebaBots` del juego de escritorio contra `prueba_niveles`): fácil 69,27 s contra 69,07 s, medio 61,75 s contra 61,95 s, difícil 57,90 s contra 57,92 s. Diferencia menor al 0,3 %.
- **Los 24 circuitos** (`prueba_circuitos`): se cargan y los bots difícil y medio dan una vuelta completa en todos, incluido el puente de Suzuka.
- **Reglas de partida** (`prueba_organizador`): carrera, clasificación → grilla → carrera, torneo de 2 carreras con grilla al azar y puntos acumulados, revancha, y que una persona que reemplaza a un bot largue antes que los bots.
- **Entorno** (`prueba_entorno`): se ubica en menos de 25 ms por circuito.
- **En el navegador integrado:** menú, configuración con 2 personas, carrera en pantalla dividida en Zandvoort, Las Vegas y Suzuka (sobre el puente), clasificación → grilla → carrera, torneo de 2 carreras con la tabla acumulada y "Siguiente". Las teclas de J1 y J2 se simularon con eventos de teclado y movieron cada auto.

**Sin verificar:**
- **A mano con teclado real y dos personas:** el manejo se probó con eventos simulados, no con las manos; falta juzgar cómo se siente.
- **Rendimiento en PC modestas:** el navegador de prueba iba a pocos cuadros por segundo por estar oculto; no se midió la fluidez real, sobre todo con 22 autos.
- **Otros navegadores:** solo se vio en el navegador integrado (Chromium).
- **En GitHub Pages:** se probó con un servidor local; falta publicarlo.

## Cómo probarlo

Desde la carpeta `docs` del repositorio de PIT WALL:

```powershell
python -m http.server 8765
```

y abrir `http://localhost:8765/` (la página, con el botón de 35 Racing arriba) o `http://localhost:8765/juego/` (el juego). Los módulos ES no andan abriendo el archivo con doble clic: hace falta un servidor.

## Commits y pull request

Los cambios del juego están en el repositorio de PIT WALL (`docs/juego/` y la barra de `docs/index.html`), commiteados directo a `main` sin pull request. Este repositorio solo suma la documentación de la etapa.
