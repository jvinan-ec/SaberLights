# SaberLights — v0.4.0

App Android (Kotlin + Jetpack Compose) para crear mapas de Beat Saber desde el móvil
(pensada para un S24 Ultra) o desde la propia Quest 3, y jugarlos en la Quest 3.

## Pestaña «Crear mapa»

1. Elige una canción del móvil (mp3, ogg, m4a, wav…).
2. La app lee el título y el artista, y detecta el BPM. Si las notas van al doble o a la
   mitad de la música, usa **÷2** o **×2**, o escribe el BPM exacto.
3. Elige dificultades (Fácil, Normal, Difícil, Experto, Experto+), intensidad de luces,
   entorno y colores.
4. **Crear mapa**: convierte el audio a OGG, genera las notas, el show de luces, los colores
   y una portada.
5. **Guardar .zip**.

### Cómo se generan las notas

- **Ritmo**: autocorrelación de los golpes para el BPM aproximado. Después se recorre la
  canción entera para afinar BPM y fase (prefiere BPM enteros). Se añade un silencio
  inicial de menos de un beat para que los golpes caigan en beats enteros del mapa.
- **Cuándo**: se puntúa cada posición de la rejilla (1, 1/2 o 1/4 de beat según la
  dificultad) por la fuerza del golpe y la energía de la parte. Se eligen las mejores
  respetando una separación mínima y unas notas por segundo objetivo. Los silencios
  quedan sin notas y se rellenan los huecos largos mientras suena música.
- **Flow**: cada mano alterna golpe de derecha (abajo, o lateral hacia dentro) y revés
  (arriba, o lateral hacia fuera). Cada corte vuelve por el camino contrario al anterior
  o se desvía como mucho 45° (90° en Experto+). Tras una pausa, la mano vuelve a cortar
  hacia abajo.
- **Posiciones**: cada nota aparece cerca de donde quedó la mano tras el corte anterior
  (después de un corte hacia abajo, la siguiente sale abajo; después de uno hacia arriba,
  arriba). Rojo siempre a la izquierda y azul a la derecha. La fila del medio solo se usa
  en las columnas exteriores.
- **Estilos por frase** (8 compases): centro, amplio, vertical, diagonal, lateral y
  saltos, elegidos según la energía y sin repetir el de la frase anterior. Si una frase
  repite el ritmo de otra (un estribillo), hereda su estilo.
- **Dobles** simétricos y nunca hacia dentro. **Torres** (dos notas de la misma mano en
  una estocada) en Experto y Experto+.

| Dificultad | Notas/s objetivo | Rejilla | Diagonales | Laterales | Torres | NJS |
|---|---|---|---|---|---|---|
| Fácil | 0.9 | 1 | no | no | no | 10 |
| Normal | 1.6 | 1/2 | pocas | no | no | 10 |
| Difícil | 2.4 | 1/2 | sí | sí | no | 12 |
| Experto | 3.4 | 1/4 | sí | sí | sí | 16 |
| Experto+ | 4.6 | 1/4 | sí | sí | sí | 18 |

Pendiente: paredes y bombas.

## Pestaña «Luces»

Añade un show de luces (y, si quieres, tus colores) a un mapa existente, por ejemplo de
BeatSage. Solo se sustituyen las luces clásicas (tipos 0-13): notas, obstáculos y datos de
mods se conservan. Los mapas v2 anteriores a la 2.5.0 se marcan como 2.6.0 para que el
juego entienda las transiciones de brillo.

### Cómo se generan las luces

- **Secciones**: cada compás se puntúa por volumen, graves y densidad de notas. Los niveles
  (silencio, tranquilo, medio, subidón) se fijan dentro del rango de energía de la propia
  canción, no por porcentajes, así que da igual cuánto duren los drops. Las secciones vecinas
  con energía parecida se unen (una parte fuerte constante no parpadea entre medio y subidón)
  y el inicio de cada subidón se alinea con el salto de volumen, no con el redoble que lo
  anuncia.
- **Frases** (8 compases): cada una tiene su color principal, un patrón de fondo y una
  velocidad de láseres. Si una frase repite el ritmo de notas de otra (un estribillo), repite
  también su aspecto.
- **Patrones de fondo** al ritmo en las partes con energía: pulso, alterno, persecución y
  barrido. Así hay movimiento aunque haya pocas notas.
- **Subidas y drops**: antes de cada subidón que llega desde una parte más tranquila, el
  centro hace un estrobo que se acelera (beats, medios, cuartos) y sube de brillo, los
  láseres giran cada vez más rápido, todo se apaga medio beat y en el drop se encienden
  todas las luces a la vez, con giro, zoom y boost.
- **Partes tranquilas**: los anillos «respiran» subiendo y bajando de brillo cada 2 compases.
- **Notas y golpes**: cada nota hace destellar el láser de su lado (rojo izquierda, azul
  derecha) y los golpes fuertes del audio disparan el fondo, el centro y los giros.

| Intensidad | Separación mínima | Patrón en partes medias | Estrobo de subida | Boost |
|---|---|---|---|---|
| Suave | 1 beat | no | hasta 1 beat | no |
| Normal | 1/2 beat | cada 2 beats | hasta 1/2 beat | sí |
| Intenso | 1/4 beat | cada beat | hasta 1/4 beat | sí |

Intenso tiene estrobos rápidos; si molestan, el juego tiene su propia opción para reducir
los destellos.

## Colores

Se escriben en el Info.dat de dos formas, para que funcionen con y sin mods: el esquema
oficial del juego (formato 2.1) y los campos de SongCore en `_customData`.

## Móvil y Meta Quest 3

La misma app funciona en los dos sitios; no hay una versión «solo Quest».

- **En el móvil** todo sigue como siempre: eliges la canción o el .zip con el selector
  del sistema y guardas el resultado donde quieras.
- **En la Quest 3** se instala por sideload y se abre como **app 2D en un panel**
  (no es una app VR inmersiva). Al detectarse las gafas, la interfaz centra el
  contenido en un ancho legible y agranda botones, filas y campos para apuntar con
  el láser del mando.

### Instalar en la Quest 3 (sideload)

1. Activa el **modo desarrollador** en la app Meta Horizon del móvil y reinicia las gafas.
2. Instala el APK con **SideQuest** (botón «Install APK file from folder on computer»)
   o por ADB: `adb install SaberLights.apk`.
3. En las gafas, abre la biblioteca y busca SaberLights en **Orígenes desconocidos**
   (Unknown Sources). Se abrirá en un panel 2D que puedes mover y redimensionar.

### Limitaciones conocidas en Quest

- **Elegir archivos:** se usa el selector del sistema; si no responde bien en tu
  versión de Horizon OS, la app muestra en Quest un botón «Elegir/Abrir con otro
  selector». Copia antes las canciones (o el .zip de BeatSage) a las gafas, por
  ejemplo a la carpeta **Descargas**, con SideQuest o por USB.
- **Guardar el .zip:** además del selector de siempre, en Quest hay un botón
  «Guardar en Descargas de las Quest» que deja el mapa en `Descargas/SaberLights/`
  sin pedir permisos de almacenamiento.
- **Jugar el mapa:** la app no escribe en las carpetas de datos de Beat Saber.
  Descomprime el .zip en una carpeta nueva dentro de
  `ModData/com.beatgames.beatsaber/Mods/SongCore/CustomLevels/` (con el gestor de
  archivos de las gafas, SideQuest o por USB) y abre el juego.
- Escribir título/artista/BPM con el teclado virtual es lento: la app rellena título
  y artista desde los metadatos de la canción siempre que puede.

## Compilar

El APK lo compila GitHub Actions desde el repositorio: sube `SaberLights.zip` y descarga
el artefacto `SaberLights-apk`. La app tiene una firma fija (`app/debug.keystore`), así que
las versiones nuevas se instalan encima de las anteriores.

El codificador OGG es libvorbis compilado dentro de la app (`app/src/main/cpp`).
CMake descarga libogg 1.3.5 y libvorbis 1.3.7 de GitHub durante la compilación.
Solo se compila para arm64-v8a.

## Estructura

```
app/src/main/java/dev/saberlights/
  core/            Lógica pura de Kotlin (se prueba en el PC)
    json/          JSON que conserva el formato original
    map/           Info.dat, dificultades v2/v3, luces, colores, zip
    audio/         FFT, golpes, energía, BPM y rejilla de beats
    mapping/       Generador de notas y constructor del mapa completo
    DeviceProfile  Detección de Meta Quest (lógica pura, con tests)
    lights/        Generador del show de luces
  android/         Decodificación (MediaCodec), codificador OGG (JNI) y portada
  ui/              Pantallas (Compose) y ViewModels
app/src/main/cpp/  Codificador Ogg Vorbis en C
app/src/test/      Tests del núcleo
```
