# Etapa 21: Prueba local completa y reglas compartidas

## Objetivo

Que la prueba local (sin red, en una sola PC, de 1 o 2 personas) tenga las mismas opciones que la sala de "Crear partida": cantidad de autos, qué bots y de qué nivel, circuito o calendario, vueltas, modo de grilla y carrera o torneo. Para eso hacía falta que el modo local también supiera de clasificación, grilla y torneo, que hasta ahora solo existían dentro del servidor. En lugar de copiar esa lógica, se la sacó del servidor a una clase que usan los dos.

## Qué se hizo

| Pieza | Qué cambió |
|---|---|
| `juego/OrganizadorPartida` (nueva) | Las reglas de una partida sin red ni gráficos: quiénes corren, orden de la grilla, circuito, vueltas, modo de grilla, calendario, clasificación, torneo y el paso de una fase a la otra (`LOBBY`, `CUENTA_REGRESIVA`, `CARRERA`, `GRILLA`, `RESULTADOS`). `avanzar()` da un paso de 1/60 s, decide los bots y avisa qué pasó (`LARGADA`, `FIN_CLASIFICACION`, `FIN_CARRERA`, `CUENTA`) |
| `juego/ProveedorCircuitos` (nueva) | La interfaz que carga un circuito por nombre; estaba anidada en `ServidorPartida` |
| `ServidorPartida` | Delega las reglas en el organizador y conserva lo de red: conexiones, mensajes, permisos del host, UDP y difusión. Cada `Jugador` es un `Competidor` con los datos de su conexión |
| `SimulacionLocal` | Ya no tiene reglas propias: hace avanzar al organizador a paso fijo y le pasa las teclas de las personas |
| `PartidaLocal` | Suma `organizar()`, que arma el organizador con esas personas y bots. Se conserva para las herramientas |
| `PruebaLocal` | Pantalla nueva con el diseño de la sala: personas (1 o 2) y su piloto, cantidad de autos, lista de autos en el orden de la grilla con el nivel de cada bot, elegir o sacar bots tocando pilotos, circuito o calendario, vueltas, grilla y modo |
| `PantallaCarrera`, `PantallaGrilla`, `Resultados` | Siguen el torneo local: cartel "Carrera n de m", grilla de la clasificación con cuenta de 10 s, "Siguiente", "Revancha" y "Volver a la configuración" |
| `Main` | Guarda la partida local en curso, como guarda la sesión de red |
| `tools/bots/PruebaPartidaLocal` | Prueba el flujo local sin ventana |

## Decisiones

**Una clase compartida y no una copia.** La alternativa era escribir un orquestador local aparte y dejar intacto el servidor. Se eligió extraer: si las reglas de grilla o de torneo cambian, cambian en un solo lugar y el modo local no puede quedar distinto del juego en red. A cambio se tocó código de red ya probado, así que se lo volvió a probar entero (ver verificación).

**El protocolo no cambia.** El organizador no sabe nada de mensajes. El servidor sigue armando y mandando las mismas líneas, en el mismo orden (por ejemplo `TORNEO` antes de `CUENTA_REGRESIVA`). La versión del protocolo sigue en 9.

**Un solo objeto para el servidor y para el menú.** Los `Competidor` son los mismos objetos que ve el servidor; el servidor los extiende con su conexión. Elegir piloto, cambiar el nivel de un bot o marcar "listo" siguen siendo cambios directos sobre el objeto; lo que toca el orden de la grilla, el calendario o las fases pasa por el organizador.

**En local, la grilla "a mano" es la que arma el menú.** Se ordena con las flechas de la lista de autos, como en el lobby. Sin tocar nada, las personas largan primero y los bots detrás.

**El menú no tiene "listo".** En red cada uno confirma; en local las personas siempre están listas.

## Problemas y cómo se resolvieron

| Problema | Causa | Solución |
|---|---|---|
| `PruebaSalaBots` fallaba ("la persona queda antes que los bots en la grilla"), también con el código anterior | Cuando entra una persona a una sala llena, sale el último bot y la persona toma su mismo id. El orden de la grilla guardaba ese id en el último lugar, así que la persona heredaba el lugar del bot | Al quitar un competidor se lo saca también del orden de la grilla (`OrganizadorPartida.quitar`). La prueba pasa completa |
| El método nuevo `Main.cargarCircuito` chocaba con uno privado de `CapturaPantallas`, que extiende `Main` | Mismo nombre y firma | Se llama `cargarCircuitoLocal` |

## Verificación

- **Red, contra el servidor real, sobre el código ya refactorizado:** `PruebaCapacidad`, `PruebaSalaBots`, `PruebaClasificacion` y `PruebaTorneo` terminan en "TODO OK". Antes del arreglo de la grilla, `PruebaSalaBots` fallaba igual con el código original.
- **Flujo local sin ventana (`PruebaPartidaLocal`):** carrera con 2 personas y 4 bots; clasificación → grilla → carrera, largando en el orden de la clasificación; torneo de 2 carreras con grilla al azar y puntos acumulados; revancha; y que una persona que reemplaza a un bot largue antes que los bots.
- **Pantallas reales, con ventana oculta:** `CapturaPantallas` completo (incluye la sala y la carrera en red) y un recorrido local de torneo de 2 carreras con clasificación (11 autos, 2 personas): menú, clasificación, grilla, carrera, resultados, "Siguiente", otra vez clasificación, grilla, carrera y resultados finales. Se revisaron las capturas del menú y de los resultados.

**Sin verificar:**
- **A mano con el mouse:** los botones del menú nuevo (flechas de la grilla, quitar bot, calendario) se vieron en captura pero no se hizo clic en ellos.
- **Dos personas jugando de verdad:** en las pruebas las personas no tocan el teclado; no se probó la pantalla dividida en un torneo.
- **Red entre varias PC:** no se repitió.

## Cómo probarlo en Eclipse

Correr `Lwjgl3Launcher`, entrar a **Prueba local** y probar: 1 y 2 personas, subir la cantidad de autos, tocar "Agregar bots", cambiar el nivel de un bot, grilla "a mano" con las flechas, clasificación y torneo con calendario ("Armar calendario"). Para la red, crear una partida con un segundo cliente como siempre.

## Commits y pull request

Tres commits directos a `main`, sin pull request: `Refactor: Extrae las reglas de la partida a OrganizadorPartida` (4f59221), `Feat: Prueba local con las opciones de la sala` (d1e4305) y `Docs: Etapa 21, prueba local completa y reglas compartidas` (9ac0cc3).
