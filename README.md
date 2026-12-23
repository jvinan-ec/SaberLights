# SaberLights — v1.3.0 (en rama, sin publicar)

App Android (Kotlin + Jetpack Compose) para crear mapas de Beat Saber desde el móvil
(pensada para un S24 Ultra) o desde la propia Quest 3, y jugarlos en la Quest 3.

La app se organiza en siete secciones —**Crear mapas**, **Música**,
**Modificar música**, **Escenarios**, **Mis músicas**, **WiFi** y **Ajustes**—,
sin barra inferior ni lateral: se cambia de sección desde el menú de tres
rayitas del encabezado, junto a la ayuda ℹ️ de la sección.

La interfaz sigue de verdad la imagen prototipo de Jonathan, no la
apariencia anterior: una sola columna continua sobre negro casi puro
(#0B0D10), sin tarjetas flotantes azul marino. Encabezado negro plano con
casa, «Crear mapas», ayuda y menú de tres rayitas; bloque de escenario a
todo el ancho, pegado a los bordes, con nombre sobre la foto, flechas en
círculos translúcidos, puntitos de paginación y miniaturas; bloque de
música a todo el ancho, de borde a borde y sin esquinas redondas ni margen
lateral, con degradado de los colores dominantes de la carátula como fondo
(celeste a violeta de reserva si no hay carátula), carátula grande sin el
texto «CANCIÓN» y con play en el centro, título/artista, duración/tiempo,
onda tocable debajo y fila inferior con un solo botón verde ✎ (ventana
única de título, artista y carátula), el ✂ de recortar y «Elegir otra
canción»;
bloques oscuros separados por líneas finas para dificultad, intensidad de
luces (texto arriba y selección debajo, como sables) y sables, con la
opción elegida en verde menta; **Colores** en tarjeta
interior gris muy oscura tipo publicación; **Extras** como avanzado
desplegable (con el estilo de baile dentro; apagado, todo en normal) y botón
verde menta grande **«Crear mapa»** tipo «Post», con el aviso de CustomLevels
en una línea encima. El resto de la app comparte fondo negro, bloques planos
y verde menta. Todo el texto va en claro y las pastillas caben en una línea
sin partir palabras.

## Sección «Crear mapas»

1. Elige una canción del móvil (mp3, ogg, m4a, wav…). La franja de canción
   del prototipo muestra título, artista y
   duración, la carátula y la onda de audio: toca o arrastra la onda para
   avanzar y pulsa **«▶ Escuchar»** para oírla. Con el **lápiz** junto al
   título modificas canción (arriba) y artista (abajo) directamente en la
   tarjeta, sin formulario aparte, y confirmas con **✓ Guardar**.
2. Para modificar el audio, toca el icono **♫** de la tarjeta: se abre una
   ventana flotante oscura, sin carátula, solo con la onda y los controles del
   recorte. Activa **«Recortar»** y mueve los marcadores de inicio y fin sobre la
   propia onda (sin pista lineal) o escribe los tiempos (minutos:segundos), marca
   desde la posición actual del reproductor, elige un fundido corto (sin fundido,
   1 s o 2 s) y escucha el trozo con **«Escuchar recorte»**. El mapa se crea solo
   de esa parte, con las notas sincronizadas desde su primer segundo. Tu archivo
   original no se modifica nunca: el recorte solo afecta al mapa creado. En la
   misma ventana puedes **elegir otra canción**.
3. La app lee el título y el artista, y detecta el BPM sola por dentro al crear
   el mapa (ya no hay tarjeta Ritmo/BPM en la pantalla).
4. Al elegir la música, la app la busca sola en Deezer e iTunes y, solo si
   la coincidencia es clara y segura, actualiza automáticamente la
   **carátula**, el **título** y el **artista** (la tarjeta de música toma
   el degradado de la nueva carátula). Si hay varias parecidas no toca nada
   y eliges tú con el botón **+** en la ventana flotante (ver «Buscador de
   carátulas»); sin conexión deja los datos como estaban. Nunca pisa un
   título, artista o carátula editados a mano. Se apaga en **Ajustes →
   Carátula automática**.
5. Elige el **estilo de baile** (ver abajo), extras (cuánto de notas de punto,
   paredes, bombas, arcos y cadenas) y colores. En la tarjeta **«Escenario»**
   eliges el escenario con su foto en grande y las miniaturas desplazables
   (los 24 oficiales, ver «Escenarios»), para ver el fondo antes de decidir;
   debajo van la **intensidad de luces**, la **dificultad** (Fácil, Normal,
   Difícil, Experto, Experto +) y los **sables** (dos, un solo sable o ambos,
   ver abajo). En la tarjeta **«Colores»**, el interruptor
   **«Colores de la carátula»** aplica a sables, luces y paredes los colores
   detectados de la portada elegida; al desactivarlo vuelven tus colores
   manuales o la paleta elegida (Clásico, Neón, Synthwave, Fuego, Carátula y,
   deslizando la fila, el resto de paletas propias y las que trae Beat Saber
   por defecto), y tocando una fila cambias ese color.
6. **Crear mapa**: convierte el audio a OGG, genera las notas, el show de luces, los colores
   y la portada (la elegida en el buscador o la generada).
7. Si has elegido la carpeta **CustomLevels** (ver abajo), el mapa se instala solo:
   el .zip se descomprime automáticamente en una carpeta nueva dentro de CustomLevels
   y el zip temporal se borra. Si no, **Guardar .zip** y descomprímelo a mano.

### Un solo sable

En **«Sables»** eliges **Dos sables** (el modo de siempre), **Un solo sable**
o **Ambos**. El modo de un solo sable es el oficial del juego (`OneSaber` en
`Info.dat`): notas de un solo color por toda la rejilla, con flujo de una
mano, sin dobles ni torres y algo menos de densidad que con dos sables, para
que una mano pueda seguir el ritmo. Lleva los mismos extras (notas de punto,
paredes, bombas, arcos y cadenas de un solo color), escenario, colores y
luces. Con **Ambos**, la misma carpeta de canción lleva los dos modos y en el
juego eliges cuál jugar, sin duplicar audio ni carátula. La elección se
recuerda. En **«Modificar música»** también puedes añadir o quitar
dificultades de un solo sable a una canción instalada, igual que las de dos.


### Ritmo de los cubitos (v1.3.0)

En Crear, la fila **«Ritmo de»** elige a qué salen los cubitos:
**Golpes fuertes** (el de siempre, por defecto), **Voz** (solo cuando
canta, con pausas entre frases; si hay letra aplicada, las frases de
la letra marcan dónde hay voz) o **Batería** (bombo y caja sin
pausas). Se probó primero en Quest con separación por IA en PC y la
voz salió la mejor y la batería al ritmo a ratos (la guitarra se
descartó por no ir en ritmo). En el móvil/Quest no hay esa IA: la voz
se estima por el canal central estéreo y la batería por bombo y caja,
validado contra la prueba de PC, así que se nota la diferencia aunque
no sea idéntico. La elección se recuerda.

### Letra flotante (v1.2.0, efectos en v1.3.0)

En la tarjeta **«Letra flotante»** de Crear puedes añadir la letra de la
canción flotando en el escenario mientras juegas, tipo karaoke. Desde la
v1.2.0 el texto es **lineal y redondeado** (geometría Chroma con curvas
suaves, la O es una circunferencia completa), validado en Quest: la
**frase entera actual arriba al fondo en amarillo fuerte con contorno
oscuro** y la **próxima frase entera debajo en gris oscuro con contorno**,
para leerla antes de que se cante. Lleva acentos y ñ y carga rápido
porque las cápsulas del texto se
reutilizan en un pool. Las frases largas se parten en dos filas
equilibradas dentro del bloque. Eliges **posición**: **Arriba al fondo**
(por defecto, quieta muy atrás en el escenario, para leerla de lejos
viendo las notas), **Viniendo hacia ti** (se acerca por arriba, sin tapar
la cara) o **Laterales** (alternando lado), y **estilo** (Legible o
Escrito a mano, inclinado y con subrayado) y los **colores del karaoke**:
un color para la frase que se canta y otro para la siguiente, a tu gusto
(por defecto amarillo fuerte y gris oscuro); la elección se recuerda.
Desde la v1.3.0 puedes elegir además un **efecto** de entrada (en Crear
y en Modificar): **Sin efecto** (el diseño validado, por defecto),
**Explosión** (la frase nace expandida y se asienta), **Subida** (sube
de abajo arriba), **Palabra por palabra** (cada palabra aparece en su
turno y la frase sale hacia arriba) o **Viniendo hacia ti** (llega
desde el fondo y se queda cerca). Son los del prototipo que Jonathan
probó en Quest; usan el mismo pool de cápsulas, sin objetos extra.
Si la letra viene troceada en fragmentos cortos (LRCLIB o un .lrc por
palabras), la app los fusiona en la frase que canta el cantante antes
de dibujarla, sin cruzar pausas largas. Al
cambiar de frase, la anterior desaparece antes de que aparezca la
siguiente, con una pequeña pausa limpia, para que no se mezclen las
letras.

Al activarla, la app busca sola la **letra sincronizada en LRCLIB**
(gratuito, sin clave) por título y artista, y solo la aplica si la duración
de esa versión encaja con tu canción; si no la encuentra o no encaja (otra
versión, un remix), avisa claro y no aplica nada en silencio. Nunca pisa una
letra puesta a mano. Si no hay letra automática puedes **importar un archivo
.lrc**, **pegar la letra** (con tiempos LRC o solo el texto, que se reparte
por la canción) y ajustar el **desplazamiento de tiempo** en pasos de medio
segundo. Sin letra aplicada no se puede crear el mapa con la opción activa,
para no generar mapas sin texto sin darte cuenta. Con recorte, la letra se
desplaza sola al trozo elegido.

También puedes **añadir o cambiar la letra de una canción ya instalada**:
en **Modificar**, abre la canción de «Mis músicas» y en la sección
**«Letra flotante»** busca la letra en LRCLIB por su título y artista (solo
se aplica si la duración encaja con el audio instalado), importa un **.lrc**
o pégala a mano, elige posición, estilo y colores actual/siguiente, y pulsa
**«Aplicar letra a la canción»**. Se aplica a las dificultades existentes
sin tocar notas, luces ni escenario, con respaldo previo de los originales
para poder restaurar, y declara Chroma y Noodle Extensions. Si ya tenía
letra, la nueva la sustituye sin duplicarla, y con **«Quitar la letra de la
canción»** se retira del todo.

La letra se dibuja con geometría de **Chroma** animada con **Noodle
Extensions**: el mapa los declara como requisitos solo cuando la letra
está activa, así que el juego avisa si faltan esos mods (se instalan una
vez desde ModsBeforeFriday). Sin ellos, el resto del mapa se juega igual
pero sin letra. La sincronización por toques (marcar cada línea
escuchando la canción) queda apuntada para una versión siguiente.

### Estilos de baile

En **Extras** (avanzado), **«Estilo de baile»** eliges a mano cómo te hace moverte el mapa, en
tarjetas: **Sin estilo** (el mapa de siempre, sin ritmo impuesto; es la
opción por defecto), **Fluido**, **Latino**, **Boxeo** y **Agresivo**. La
elección se recuerda entre sesiones. La app **no recomienda estilo** al
seleccionar la canción: en la v0.15.0/0.15.5 lo hacía («Automático» con
recomendación según género/BPM/energía), pero al probarlo en las Quest no
combinaba bien al jugar, así que desde la v0.15.6 el estilo solo se aplica
si lo eliges tú. Si tenías «Automático» guardado, pasa solo a «Sin estilo».

Cada estilo cambia de verdad la generación, sobre el generador de siempre y
respetando dificultades, extras y recorte:

- **Fluido**: movimientos amplios y suaves con cruces elegantes. Más diagonales
  y laterales, columnas exteriores, menos densidad, menos dobles/torres, casi
  sin paredes de agacharse, menos bombas y más arcos que unen el gesto.
- **Latino**: pasos laterales marcados (fuera en los beats enteros, dentro en
  los medios), agacharse y levantarse con el ritmo. Más cortes laterales y
  paredes de agacharse/esquivar; pensado para cumbia y reguetón.
- **Boxeo**: golpes cortos y rápidos al frente (cortes rectos en columnas
  interiores, fila baja) y esquivas laterales con paredes frecuentes; algo más
  de densidad.
- **Agresivo**: cortes grandes y partes fuertes cargadas. Más densidad
  percibida, más dobles y torres, fila alta, más bombas y cadenas. Las
  separaciones mínimas de cada dificultad siguen mandando, así que no se rompe
  la jugabilidad.

La vista previa del mapa creado refleja el estilo, porque dibuja el mapa ya
generado con él.

### Cómo se generan las notas

- **Ritmo**: autocorrelación de los golpes para el BPM aproximado. Después se recorre la
  canción entera para afinar BPM y fase (prefiere BPM enteros). Se añade un silencio
  inicial de menos de un beat para que los golpes caigan en beats enteros del mapa.
- **Cuándo** (cortes más al ritmo, v1.0.1): el oído escucha por bandas —golpe
  total, melodía/voz (~250-3400 Hz, normalizada por su cuenta) y agudos—, así
  una nota cantada también es momento de corte aunque no haya golpe fuerte.
  Cada posición de la rejilla (1, 1/2 o 1/4 de beat según la dificultad) se
  puntúa por esa fuerza, la energía de la sección, el acento del compás (el
  primer tiempo manda; la síncopa de cuarto de beat solo entra si la música
  la marca) y el principio de frase (entrada tras pausa o subida clara de
  energía). El cupo de notas se reparte por frases de 4 compases según su
  energía: la parte suave respira y el estribillo aprieta. Los silencios y
  los colchones suaves sin golpes quedan sin notas inventadas; los huecos
  largos solo se rellenan donde la música marca algo.
- **Flow**: cada mano alterna golpe de derecha (abajo, o lateral hacia dentro) y revés
  (arriba, o lateral hacia fuera). Cada corte vuelve por el camino contrario al anterior
  o se desvía como mucho 45° (90° en Experto+). Tras una pausa, la mano vuelve a cortar
  hacia abajo.
- **Posiciones**: la mano sigue a la melodía (centroide espectral de la banda
  media): si la línea sube, el corte tiende a la fila de arriba; si baja, a
  la de abajo. Cada nota aparece cerca de donde quedó la mano tras el corte anterior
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

### Extras opcionales

En **Extras** avanzado de «Crear mapas» cada cosa tiene su
interruptor y, debajo, una barra de cantidad **Pocas**, **Normales** (por
defecto) o **Muchas**, para **notas de punto**, **paredes**, **bombas**,
**arcos** y **cadenas**. Interruptor apagado = ninguno de ese extra (por eso
la barra no lleva «Ninguno», tampoco en arcos); al volver a encenderlo se
recupera la última cantidad elegida. **Pocas** es suave, pensado para ritmos tranquilos: casi no impone
extras (sin raíles, sin inventar paredes donde la dificultad no las pone, cadenas
cortas y espaciadas). **Muchas** carga las partes fuertes sin pasar de lo jugable.
La elección se recuerda entre sesiones y migra los interruptores antiguos
(apagado = Nada, encendido = Normales). En Fácil no hay paredes, bombas, arcos
ni cadenas.

**Notas de punto**
- Notas con punto que se pueden **cortar en cualquier dirección**, como en el
  juego. Nacen sobre todo tras pausas o en huecos, para que sean suaves, y nunca
  en dobles ni torres. En Fácil y Normal salen menos, para aprender primero la
  dirección. En la vista previa se ven sin flecha.

**Paredes**
- **Paredes laterales** en las columnas exteriores durante las partes con energía: pilares
  cortos al ritmo o raíles continuos que forman un pasillo en los drops. Nunca tapan una nota
  de esa columna (0.15 s de margen). Los sables las atraviesan; solo son visuales.
- **Paredes de agacharse** (desde Difícil) y **de esquivar** (columna central, desde Experto)
  solo en pausas sin notas, como el corte antes de un drop, con 0.3 s libres antes y después.
  En una pausa larga van al final, justo antes de que vuelva la música.
**Bombas**
- **Bombas** (desde Difícil) en celdas por las que no pasa ningún sable: se calcula el
  recorrido de cada mano entre su nota anterior y la siguiente, y nunca en el centro de la vista.

**Arcos y cadenas**
- **Arcos** (desde Normal): unen una nota con la siguiente de la misma mano cuando hay de 1 a
  4 beats entre ellas. Salen más en las partes tranquilas. Su cantidad se regula
  como el resto de extras (Pocas/Normales/Muchas, sin «Ninguno»: para eso está
  el interruptor) y su forma se elige aparte en dos pastillas pequeñas:
  **Curvos** (como siempre) o **Lineales** (casi rectos entre las dos notas).
- **Cadenas** (desde Difícil): una nota cabeza y 2 a 4 eslabones en la dirección del corte,
  en las partes con energía, solo donde la mano tiene tiempo y los eslabones caen en celdas
  libres. Nunca en dobles, torres ni notas de punto. Su cantidad se regula aparte
  de los arcos.

Cada cosa tiene su validador y los tests comprueban cientos de mapas generados.

| Dificultad | Laterales | Agacharse | Esquivar | Bombas | Arcos | Cadenas |
|---|---|---|---|---|---|---|
| Fácil | no | no | no | no | no | no |
| Normal | en subidones | no | no | no | sí | no |
| Difícil | sí | sí | no | pocas | sí | pocas |
| Experto | sí | sí | sí | sí | sí | sí |
| Experto+ | sí | sí | sí | más | sí | más |

Los arcos y cadenas solo existen en el formato v3, que es el que usa la app.

## Vista previa del mapa

Al crear un mapa (debajo de «Mapa listo») y en «Modificar música» (al abrir un mapa y
después de generar las luces) aparece una **imagen de todo el mapa**, con un selector de
dificultad (por defecto, la más alta). La leyenda completa está tras el ℹ️ de la sección:

- La canción se parte en líneas de varios compases (8 en el móvil, más en el panel ancho de
  la Quest); el número a la izquierda es el compás donde empieza cada línea.
- Arriba de cada línea, una **franja con las luces**: su color y lo encendidas que están.
- Debajo, **4 carriles**, uno por columna de la rejilla (los dos de arriba son la mano
  izquierda). Cada nota es un cuadrado del color de su sable con una **flecha** en la
  dirección del corte; la altura dentro del carril indica la fila.
- **Bombas** (círculos grises), **paredes** (bloques; rayadas las de agacharse), **arcos**
  (curvas) y **cadenas** (puntos en fila).

La imagen la dibuja el núcleo en Kotlin puro (`core/preview`), así que se prueba en el PC
igual que el resto. Lee mapas v2 (BeatSage) y v3.

## Sección «Música» (biblioteca del dispositivo)

Las canciones de tu dispositivo, estilo Poweramp: lista con carátula, título,
artista/álbum, duración y formato, buscador (sin importar acentos) e índice
alfabético lateral para saltar por letra en listas largas. Orden alfabético por
título.

Las carpetas se eligen en **Ajustes → Biblioteca** con el selector del sistema
(SAF, permiso persistente; puedes elegir varias, por ejemplo tu carpeta «Musica»
en el móvil o «Descargas» en las Quest). **Guardar y escanear** recorre también
las subcarpetas buscando audio que la app sabe decodificar (**mp3, ogg, egg,
opus, m4a, aac, wav y flac**). El escaneo solo lee nombre, formato y carpeta de
cada archivo —nunca abre los audios—, así que miles de canciones se escanean en
segundos, con progreso y botón de cancelar, y la lista queda **guardada en la
app**: al abrir no se reescanea. **Volver a escanear** actualiza la lista cuando
añadas canciones nuevas. La duración, el artista/álbum reales y la carátula se
leen bajo demanda solo de las filas visibles, con caché, para que la primera
lista aparezca al instante.

Al tocar una canción **empieza a sonar automáticamente** y se despliega su
**reproductor** (play/pausa y barra deslizable; tocar de nuevo la misma
canción pausa/reanuda sin reiniciarla) y el botón **«Crear mapa con esta
canción»**, que la lleva a «Crear mapas» ya seleccionada, con su título y
artista y la detección de BPM de siempre. Solo suena una canción a la vez.

Ojo con los nombres: **«Música»** es la música de tu dispositivo; **«Mis
músicas»** son los mapas ya instalados en CustomLevels.

## Sección «Mis músicas»

Las canciones instaladas en la carpeta **CustomLevels**, en mosaico de carátulas con
título, artista y dificultades presentes. Solo se lee el `Info.dat` y la carátula de cada
carpeta, nunca el audio ni los mapas completos. Hay buscador por título o artista (sin
importar acentos), filtro por dificultad, orden por título, artista o recientes, y
detección de **duplicadas** (mismo título y artista en varias carpetas, con marca en la
carátula y filtro «Solo duplicadas»).

Al tocar una canción se abre su **ficha** en «Modificar música»: carátula, datos,
dificultades, botón para escuchar el audio del mapa y la vista previa, antes de tocar
nada.

## Sección «Modificar música»

Añade un show de luces (y, si quieres, tus colores) a un mapa existente, por ejemplo de
BeatSage. Se puede abrir desde «Mis músicas», eligiendo la carpeta de una canción
instalada o abriendo un mapa .zip. Solo se sustituyen las luces clásicas (tipos 0-13): notas, obstáculos y datos de
mods se conservan. Los mapas v2 anteriores a la 2.5.0 se marcan como 2.6.0 para que el
juego entienda las transiciones de brillo.

### Desde la carpeta de una canción instalada (sin .zip)

No hace falta cargar ningún .zip: eliges la canción en «Mis músicas» (o cualquier
carpeta de canción suelta con el selector del sistema) y se abre su ficha. Al generar las luces, el botón
**«Guardar en la carpeta»** reescribe solo los archivos modificados (los `.dat` de
dificultades y `Info.dat` si cambian colores o entorno) dentro de la misma carpeta: ni
se crea un .zip ni aparece una carpeta duplicada. El audio y la carátula no se tocan.

Antes de escribir, los originales de los archivos que se van a tocar se copian a
`SaberLights-backup/<fecha-hora>/` dentro de la carpeta de la canción (una subcarpeta
que SongCore no interpreta como mapa). Si el respaldo falla, no se escribe nada. Con
**«Restaurar original (respaldo)»** vuelves a los archivos de antes de guardar. El
flujo .zip de siempre sigue disponible para mapas que aún no tengas instalados, y
guardar como .zip queda como opción secundaria también desde una carpeta.

### Añadir o quitar dificultades

En la ficha de una canción instalada, la sección **«Dificultades»** muestra las cinco
de dos sables y las cinco de un solo sable (Fácil, Normal, Difícil, Experto,
Experto+) y cuáles faltan en cada modo. Puedes **añadir
las seleccionadas** o **todas las que faltan**: se generan con el generador propio usando
el audio de la carpeta y el BPM del mapa, con la fase detectada en la canción para que
queden sincronizadas, tus extras de paredes/bombas/arcos y luces. Las dificultades que
ya tienes no se tocan, y los conjuntos especiales (360, 90, Lawless…) tampoco. También
puedes **quitar** dificultades que sobren, con confirmación; siempre debe quedar al
menos una. Todo se guarda en la misma carpeta con respaldo previo en
`SaberLights-backup/` y botón de restaurar. Solo funciona desde la carpeta instalada,
no desde un .zip.

### Buscador de carátulas

En «Crear mapas», al seleccionar la música (desde archivo o desde «Música»)
la búsqueda es **automática**: con el título/artista leídos, el nombre del
archivo si falta alguno y la duración, se consulta Deezer/iTunes y solo se
aplica sola una coincidencia clara y segura (título y artista encajan muy
bien, la duración acompaña, no es un remix/directo/karaoke de la original y
no hay otra canción distinta casi igual de probable). Entonces se ponen la
carátula (JPEG cuadrado 512×512, como la ventana manual), el título y el
artista correctos, con un aviso discreto de una línea bajo la tarjeta. Si
hay duda no se toca nada; sin resultados o sin conexión tampoco, sin error
bloqueante. Lo editado a mano en esa canción nunca se sobrescribe. El
interruptor está en **Ajustes → Carátula automática** (activado por defecto
y recordado entre sesiones).

En «Crear mapas» hay un solo botón verde **✎** en el bloque de música: abre
una **ventana flotante única** con título, artista y búsqueda de carátula.
Escribir título/artista se guarda automáticamente en la canción (sin botón
Guardar) y la búsqueda usa esos mismos campos, sin escribir el nombre dos
veces; elegir una carátula la aplica y el degradado del bloque se actualiza
con sus colores. En la ficha de una canción instalada («Modificar música»),
tocar la **carátula junto al audio** (con un ✎) abre la misma ventana solo
para buscar la portada (los campos sirven para buscar, no renombran la
canción instalada). La búsqueda es en los catálogos públicos de **Deezer**
(fuente principal, imagen de 1000×1000) e **iTunes** (respaldo), sin cuentas
ni claves API, y muestra 4 resultados cada vez con flechas. Los resultados se
muestran en mosaico con álbum, artista y fuente; al tocar uno se ve grande junto
a la portada actual.

Con **«Usar esta carátula»** la imagen se descarga y se valida antes de tocar
nada, se recorta a cuadrado **512×512** sin deformarla y se guarda como JPEG
sustituyendo el archivo de portada que declara `Info.dat`
(`_coverImageFilename`); si el mapa no declaraba portada, se crea `cover.jpg` y
se actualiza `Info.dat`. Antes se guarda respaldo de la portada anterior y de
`Info.dat` en `SaberLights-backup/`, con **«Restaurar original (respaldo)»**
disponible, y la ficha y «Mis músicas» muestran la nueva. Si no hay conexión, no
hay resultados o la descarga falla, la app lo dice y la portada actual queda
intacta. En «Crear mapas» la carátula elegida entra en el mapa nuevo como
`cover.jpg`; con «Usar portada generada», dentro de la misma ventana, vuelves a la de colores.

La descarga de mapas de BeatSaver desde la app queda **descartada**: no forma
parte de la hoja de ruta.

Al elegir una carátula (en el buscador, o la portada que ya trae la canción),
la tarjeta **«Colores»** de Crear puede aplicar una paleta a juego con sus
colores dominantes: sable izquierdo y luces A con el tono principal, sable
derecho y luces B con el segundo tono (o el complementario si la portada es
de un solo color) y paredes con un tercer tono si lo hay. Los colores se
hacen vivos aunque la portada sea oscura, para que se vean en el juego. Se
activan con el interruptor **«Colores de la carátula»** (o tocando la paleta
**Carátula**); al desactivarlo recuperas los colores manuales o la paleta
que tenías. Las paletas se eligen en la misma tarjeta, en una fila
deslizable: primero **Clásico**, **Neón**, **Synthwave**, **Fuego** y
**Carátula**, y deslizando, el resto de paletas propias (**Hielo**,
**Matrix**, **Atardecer**, **Oro y plata**) y las que trae Beat Saber por
defecto con sus colores exactos de sables, luces, paredes y boost
(**Origins**, **K/DA**, **Crab Rave**, **Rocket**, **Green Day**,
**Timbaland**, **FitBeat**, **Linkin Park**, **BTS**, **Kaleidoscope**,
**Interscope**, **Skrillex**, **Billie Eilish**, **Spooky**, **Lady Gaga** y
**Noir**; **Clásico** ya es **The First** del juego, con las luces corregidas
a sus valores). En Modificar están las mismas paletas. Tocando una fila
(Sable izquierdo, Sable derecho, Luces A, Luces B, Paredes) cambias ese
color.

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

## Sección «Escenarios»

Tu **lista propia de escenarios**: los oficiales que guardes como favoritos y los que
copies de canciones de la comunidad. La lista se guarda en la app y sobrevive entre
sesiones; cada escenario muestra su foto, su tipo, su entorno base, la canción de la
que salió y sus avisos, y se puede borrar con confirmación.

Los selectores de escenario (en «Crear mapas», en la ficha de «Modificar
música» y en esta sección) ofrecen **los 24 entornos oficiales** del juego
—Big Mirror, The First, Nice, Triangle, Origins, Kaleidoscope, Monstercat,
Crab Rave, Imagine Dragons, K/DA, Panic! at the Disco, Rocket League, Green
Day, Green Day Grenade, Timbaland, FitBeat, Linkin Park, BTS, Interscope,
Skrillex, Billie Eilish, Spooky, Lady Gaga y Glass Desert (90/360)— en un
**mosaico con la foto de cada escenario**, para ver el fondo y los colores
antes de elegirlo, no solo el nombre. Las miniaturas van empaquetadas en la
app (unos 180 KB en total, en `assets/env/`), así que la vista previa funciona sin conexión en
las Quest. Un escenario guardado de comunidad muestra la foto de su entorno
base con distintivo «Chroma» o «.plat · solo PC».

Capturas de entornos: BSMG Wiki (https://bsmg.wiki/mapping/basic-lighting.html).
Beat Saber es de Beat Games.

### Copiar un escenario

Abre una canción instalada en «Modificar música» y, en la sección **«Escenario»** de su
ficha, pulsa **«Copiar este escenario»**. Se guarda con el nombre que elijas (por defecto
el de la canción, o el del entorno si es oficial). Un escenario de comunidad hecho con
**Chroma** no es un nombre: es un entorno oficial base más los comandos que lo remodelan
dentro de cada archivo de dificultad, y eso es lo que se copia. Si las dificultades
traen variantes distintas, se guarda la de la dificultad más alta y queda avisado. Las
**animaciones** del escenario (track/customEvents) no se copian: se verá quieto.

### Aplicar un escenario

- **Al modificar**: en la ficha de una canción instalada, elige un escenario de tu lista
  (u oficial) y pulsa **«Aplicar escenario»**. Antes se guarda respaldo de todo lo que se
  toca en `SaberLights-backup/` y puedes restaurar el original. Notas y luces no se tocan.
- **Al crear**: el selector de entorno de «Crear mapas» incluye tu lista junto a los
  oficiales, y la elección se recuerda entre canciones y sesiones. Si además usas colores
  propios, pisan el esquema de colores del mapa y pueden cambiar el aspecto del escenario
  (la app lo avisa).

### Avisos importantes

- **Chroma**: un escenario de comunidad solo se ve si tienes el mod **Chroma** activo en
  las Quest. Al aplicarlo, SaberLights declara «Chroma» en `_suggestions` (no en
  requisitos), así que sin el mod el mapa se juega con el entorno base oficial.
- **Formato v2/v3**: los datos Chroma solo se escriben en dificultades del mismo formato
  del que se copiaron (la conversión v2↔v3 no está verificada). En las demás solo cambia
  el entorno base, con aviso. Los mapas que crea la app son v3.
- **Plataformas .plat**: son de PC (CustomPlatforms). Se copian solo como referencia;
  en Quest no tienen efecto y se verá el entorno base oficial.
- **Vivify/NoodleExtensions y Group Lighting (Weave/GLS)**: si el mapa de origen los
  requiere, la copia puede quedar incompleta o las luces clásicas pueden no encender
  igual; la app lo avisa al copiar y al aplicar.
- Nunca se escribe un nombre no oficial en `_environmentName`.

## Sección «WiFi»: enviar mapas a las Quest sin cables

Pasa un mapa del móvil a las Quest por la WiFi de casa, directo a
CustomLevels, sin cables, sin cuentas y sin nube: el mapa viaja de un
dispositivo al otro dentro de tu red local.

1. En las **Quest**, abre la sección **WiFi** y pulsa **«Recibir mapas»**.
   Verás un código de 6 dígitos y la dirección del dispositivo. (Antes hay
   que haber elegido la carpeta **CustomLevels** en Ajustes.)
2. En el **móvil**, elige el mapa: el que acabas de crear (**«Enviar a mis
   Quest por WiFi»** en Crear), uno de **Mis músicas** desde su ficha en
   Modificar, o un **.zip** cualquiera desde la propia sección WiFi.
3. Pulsa **«Buscar mis Quest»** y toca tu dispositivo en la lista. La
   primera vez te pedirá el código de 6 dígitos que se ve en las Quest;
   después el emparejamiento queda guardado y ya no hará falta. Si el
   emparejamiento guardado deja de valer, la app lo olvida y te pide el
   código nuevo: al teclearlo se empareja otra vez. Los dispositivos
   guardados no se duplican aunque cambien de dirección o Android
   renombre el anuncio; en **«Dispositivos guardados»** puedes enviar a
   uno directamente o eliminarlo de la lista con **«Eliminar»** (pide
   confirmación y olvida su emparejamiento). Si la búsqueda no encuentra
   nada en unos segundos, se para y te lo dice en vez de buscar sin fin.
4. El envío muestra el progreso y, al terminar, las Quest confirman la
   instalación con el título y el artista. El mapa queda instalado en una
   carpeta nueva de CustomLevels, listo para jugar.

Si tus Quest no aparecen en la lista (algunos routers bloquean el
descubrimiento mDNS o aíslan los clientes WiFi), escribe a mano en el móvil
la dirección que se ve en las Quest, por ejemplo `192.168.1.50:47821` (el puerto es fijo, así la dirección guardada sigue valiendo).
Ambos dispositivos tienen que estar en la **misma WiFi**.

### Avisos con sonido y notificación

Al terminar, los dos lados avisan para que sepas que ha salido bien sin
mirar la pantalla:

- **En el móvil**, cuando las Quest confirman la instalación: sonido de
  éxito, notificación **«Mapa instalado en tus Quest»** con el título y el
  artista, y el mensaje en pantalla de siempre. Si el envío falla,
  notificación de error con un tono distinto y el motivo.
- **En las Quest**, al recibir e instalar el mapa en CustomLevels: sonido
  de éxito, notificación **«Mapa recibido e instalado»** con el título y
  el artista, y el aviso en pantalla. Si la instalación falla, aviso de
  error.

El sonido es el de notificación del sistema (canal de importancia alta)
más un tono breve dentro de la app, para oírlo aunque la notificación pase
desapercibida. Respeta el silencio, la vibración y el «No molestar» del
dispositivo: en esos modos el tono en la app no suena y la notificación
sigue las reglas del sistema.

En Android 13 o más hay que dar el **permiso de notificaciones**: la app lo
pide al activar «Recibir mapas» o al enviar por primera vez. Si lo
deniegas, todo sigue funcionando con el aviso en pantalla y el sonido en
la app. En **Ajustes → Notificaciones** puedes apagar por separado las
notificaciones y el sonido (activados por defecto).

Limitación en Quest: Horizon OS puede no mostrar las notificaciones de
apps 2D como un móvil, así que en las gafas la garantía es el aviso en
pantalla y el sonido dentro de la app; la notificación del sistema es un
extra cuando el sistema la permite.

Seguridad: el receptor solo escucha mientras la pantalla «Recibir mapas»
está abierta; el código caduca al salir de la sección y admite pocos
intentos. Sin código válido la primera vez (o sin el emparejamiento
guardado después) no se acepta ningún mapa. Cada .zip recibido pasa la
misma validación que la instalación automática (Info.dat en la raíz,
anti-zip-slip, límites de tamaño —máximo 100 MB por WiFi—, carpeta única
sin sobrescribir) y nunca se ejecuta contenido recibido. El tráfico va en
claro dentro de tu WiFi: el código/emparejamiento evita que otro
dispositivo de la red instale mapas sin tu permiso, pero no cifra la
conexión. Permisos: estado de la WiFi y bloqueo multicast, solo
para descubrir/anunciar el dispositivo por mDNS (sin permiso de ubicación),
y notificaciones para los avisos de envío/recepción.

## Sección «Ajustes»

Carpeta **CustomLevels** (elegir o cambiar, con su estado) e instalación automática,
**Biblioteca** (carpetas de música del dispositivo para la sección «Música»:
añadir, quitar, **Guardar y escanear** y **Volver a escanear**, con el conteo de
carpetas y canciones escaneadas), **Notificaciones** (avisos y sonido al
enviar/recibir mapas por WiFi, cada uno con su interruptor) y **Actualizaciones**. Todo se recuerda entre sesiones.
La intensidad de luces, los colores, los extras y el estilo de baile se editan
en «Crear mapas» (antes se repetían aquí como «Estilo por defecto» y «Extras al
crear mapas»; se quitaron de Ajustes en la v0.15.10 y los valores guardados se
conservan).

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

### Instalación automática en CustomLevels

Android y Horizon OS no dejan escribir libremente en las carpetas de otra app,
así que la app usa el selector del sistema (SAF):

1. En **Ajustes → «Carpeta CustomLevels»**, pulsa
   **«Seleccionar CustomLevels (SongCore, actual)»** —la ruta principal por
   defecto— o, solo si tu mod es el heredado,
   **«Seleccionar CustomLevels (SongLoader, heredada)»**. El selector se abre
   en la ruta elegida si existe; si no, navega hasta ella a mano. La ruta
   correcta depende del mod instalado:
   - Actual, con **ModsBeforeFriday / SongCore**:
     `/sdcard/ModData/com.beatgames.beatsaber/Mods/SongCore/CustomLevels/`
   - Heredada, con **BMBF / SongLoader**:
     `/sdcard/ModData/com.beatgames.beatsaber/Mods/SongLoader/CustomLevels/`

   Confirma el acceso a esa carpeta.
2. La app recuerda la carpeta con un permiso persistente y la **detecta** en
   cada apertura: la sección muestra si está detectada, sin elegir o sin acceso
   (por ejemplo si se revocó el permiso; en ese caso elígela de nuevo).
3. Con **«Instalar automáticamente en CustomLevels»** activado, al crear un mapa
   (o al generar luces) el .zip se descomprime automáticamente en una carpeta
   nueva dentro de CustomLevels —si ya existe una con ese nombre se usa un
   sufijo «(2)», «(3)»…, nunca se sobrescribe un mapa instalado— y, tras
   verificar la instalación, el zip temporal se borra. Abre Beat Saber y busca
   la canción en los niveles personalizados.
4. Si la instalación falla, el mapa no se pierde: la app avisa del error y
   puedes guardar el .zip manualmente como siempre. El botón «Guardar .zip»
   sigue disponible en todo momento para compartir el mapa.

En el móvil sin carpeta elegida todo sigue como antes; si eliges una carpeta
también en el móvil, la instalación automática funciona igual. Limitación:
el selector de carpetas de Horizon OS puede variar según la versión; si no te
deja llegar a `ModData/...`, guarda el .zip en Descargas y descomprímelo a mano
en una carpeta nueva dentro de CustomLevels.
- Escribir título/artista/BPM con el teclado virtual es lento: la app rellena título
  y artista desde los metadatos de la canción siempre que puede.

## Actualizaciones

La app se actualiza desde **GitHub Releases** del repo público, sin tokens: en
**Ajustes → «Actualizaciones»** pulsa **«Buscar actualización»**. Si hay una versión más nueva publicada, la app descarga
su `.apk`, lo verifica (tamaño y sha256 si GitHub lo publica) y abre el instalador
del sistema. Nunca se instala en silencio: la primera vez hay que permitir a
SaberLights **instalar apps desconocidas** (la propia app te lleva a ese ajuste;
en Quest está en la configuración del sistema y, si no aparece, se puede seguir
instalando con SideQuest) y confirmar cada instalación. Como la firma es fija
(`app/debug.keystore`), la versión nueva se instala encima sin borrar datos ni mapas.

### Publicar una versión nueva

1. Sube `versionCode` (siempre mayor que el anterior) y `versionName` en
   `app/build.gradle.kts`, por ejemplo a `0.7.0`, y actualiza el título de este README.
2. Fusiona el cambio en `main` y crea una etiqueta con esa misma versión:
   `git tag v0.7.0 && git push origin v0.7.0` (o créala desde GitHub en
   *Releases → Draft a new release*, eligiendo la etiqueta `v0.7.0`).
3. GitHub Actions compila, comprueba que la etiqueta coincide con `versionName`
   (si no, falla sin publicar nada) y publica la release con
   `SaberLights-v0.7.0.apk` como asset directo, **sin .zip**. Desde ese momento,
   la app lo ofrecerá al buscar actualización.

El workflow que publica las releases (`.github/workflows/build.yml`) ya está
aplicado en la rama: en pushes sin etiqueta solo compila y sube el artefacto;
el trabajo de release se ejecuta únicamente con etiquetas `v*`.

## Compilar

El APK lo compila GitHub Actions desde el repositorio en cada push; el artefacto
`SaberLights-apk` se descarga envuelto en un .zip (así entrega GitHub los
artefactos), mientras que las releases llevan el `.apk` suelto. La app tiene una
firma fija (`app/debug.keystore`), así que las versiones nuevas se instalan encima
de las anteriores.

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
    mapping/       Notas, arcos y cadenas, paredes y bombas, estilos de baile
                   (elección manual, sin recomendación) y el constructor del mapa
    DeviceProfile  Detección de Meta Quest (lógica pura, con tests)
    UpdateCheck    Comparación de versiones y asset .apk de la release (con tests)
    CustomLevels   Nombre seguro, nombre único y anti zip-slip (con tests)
    Library        Buscador, filtros, duplicadas y orden de «Mis músicas» (con tests)
    Scenarios      Escenarios guardados: modelo y codec de la lista propia (con tests)
    ScenarioManager Copiar/aplicar escenarios oficiales, Chroma y .plat (con tests)
    MusicLibrary   Formatos, orden, buscador e índice de «Música» (con tests)
    CoverSearch    Consultas y parseo del buscador de carátulas Deezer/iTunes (con tests)
    TransferAlerts Qué notificación y sonido tocan al enviar/recibir por WiFi (con tests)
    lights/        Generador del show de luces
    preview/       Lectura del mapa y dibujo de la vista previa
  android/         Decodificación (MediaCodec), codificador OGG (JNI), portada,
                   guardado en Descargas, instalación en CustomLevels (SAF),
                   biblioteca de música del dispositivo (SAF) y actualización
                   desde GitHub Releases
  ui/              Pantallas (Compose) y ViewModels
app/src/main/cpp/  Codificador Ogg Vorbis en C
app/src/test/      Tests del núcleo
```


La pantalla Crear se ve como la imagen prototipo de Jonathan: columna continua negra sin tarjetas flotantes, encabezado plano «Crear mapas» con casa, ayuda y menú de tres rayitas sin barra inferior, escenario a todo el ancho pegado a los bordes con nombre sobre la foto, flechas translúcidas, puntitos y miniaturas, bloque de música a todo el ancho sin esquinas redondas, con degradado de los colores de la carátula y carátula grande con play en el centro, onda tocable, un solo botón ✎ para título/artista/carátula, bloques con líneas finas para dificultad, intensidad de luces en dos filas y sables, Colores en tarjeta interior tipo publicación, Extras avanzado desplegable con estilo de baile dentro y botón verde menta grande «Crear mapa».

