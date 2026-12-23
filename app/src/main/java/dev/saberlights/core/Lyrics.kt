package dev.saberlights.core

import dev.saberlights.core.json.Json
import dev.saberlights.core.json.JsonArray
import dev.saberlights.core.json.JsonObject
import dev.saberlights.core.json.jsonObj
import dev.saberlights.core.map.Rgb
import java.net.URLEncoder
import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

/**
 * Dónde va la letra flotante. Por defecto arriba al fondo del escenario,
 * quieta y sin tapar las notas, como pidió Jonathan tras el prototipo 7.
 */
enum class LyricsPosition(val label: String) {
    TOP_BACKGROUND("Arriba al fondo"),
    APPROACHING_TOP("Viniendo hacia ti"),
    SIDES("Laterales");

    companion object {
        fun fromName(name: String?): LyricsPosition =
            entries.firstOrNull { it.name == name } ?: TOP_BACKGROUND
    }
}

/** Aspecto de la letra: pixel legible o trazos tipo escrito a mano. */
enum class LyricsStyle(val label: String) {
    LEGIBLE("Legible"),
    HANDWRITTEN("Escrito a mano");

    companion object {
        fun fromName(name: String?): LyricsStyle =
            entries.firstOrNull { it.name == name } ?: LEGIBLE
    }
}

/**
 * Efecto de entrada de la letra flotante. Los cuatro salen del
 * Prototipo-Efectos que Jony probó en Quest (descartados el 2026-12-20
 * y recuperados por él el 2026-12-23 porque le gustan todos).
 * [NONE] es el diseño validado de siempre, sin tocar.
 */
enum class LyricsEffect(val label: String) {
    NONE("Sin efecto"),
    EXPLOSION("Explosión"),
    RISE("Subida"),
    WORD_BY_WORD("Palabra por palabra"),
    APPROACHING("Viniendo hacia ti");

    companion object {
        fun fromName(name: String?): LyricsEffect =
            entries.firstOrNull { it.name == name } ?: NONE
    }
}

/** Una línea de letra con el segundo en que empieza a cantarse. */
data class LyricLine(val timeSec: Double, val text: String)

/**
 * Opciones de letra flotante al crear el mapa. Las líneas van en segundos
 * de la canción original; quien crea el mapa aplica recorte, silencio
 * inicial y [offsetSec] antes de generar los obstáculos.
 */
data class LyricsOptions(
    val enabled: Boolean = false,
    val position: LyricsPosition = LyricsPosition.TOP_BACKGROUND,
    val style: LyricsStyle = LyricsStyle.LEGIBLE,
    /** Efecto de entrada; sin efecto = diseño validado intacto. */
    val effect: LyricsEffect = LyricsEffect.NONE,
    /** Color de la frase que se canta (por defecto amarillo fuerte validado). */
    val currentColor: Rgb = Rgb(1.0f, 0.857f, 0.043f),
    /** Color de la frase siguiente (por defecto gris oscuro validado). */
    val nextColor: Rgb = Rgb(0.45f, 0.45f, 0.5f),
    /** Ajuste fino: positivo retrasa la letra, negativo la adelanta. */
    val offsetSec: Double = 0.0,
    val lines: List<LyricLine> = emptyList(),
    /** De dónde salió la letra («LRCLIB», «Archivo .lrc», «Pegada a mano»). */
    val sourceLabel: String? = null,
) {
    val active: Boolean get() = enabled && lines.isNotEmpty()
}

/** Resultado de buscar en LRCLIB: coincidencia segura o motivo claro. */
data class LrclibResult(
    val lines: List<LyricLine>?,
    val notice: String,
)

object LyricsLogic {

    /** Caracteres cómodos por línea sin salirse del campo de visión. */
    const val MAX_CHARS_PER_LINE = 12

    // ---------------------------------------------------------------
    // Letra sincronizada: LRC, texto pegado y LRCLIB
    // ---------------------------------------------------------------

    private val timeTag = Regex("""\[(\d{1,3}):(\d{1,2}(?:[.,]\d{1,3})?)\]""")
    private val wordTag = Regex("""<\d{1,3}:\d{1,2}(?:[.,]\d{1,3})?>""")
    private val metaTag = Regex("""^\s*\[[a-zA-Z#][^\]]*\]\s*$""")

    /**
     * Lee letra en formato LRC (con tiempos) o texto plano pegado.
     * Sin tiempos, las líneas se reparten por la canción para poder
     * ajustarlas después con el desplazamiento.
     */
    fun parseLyrics(text: String, durationSec: Double): List<LyricLine> {
        var offsetMs = 0.0
        val timed = ArrayList<LyricLine>()
        val plain = ArrayList<String>()
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            val offset = Regex("""\[offset:\s*([+-]?\d+)\s*\]""", RegexOption.IGNORE_CASE)
                .find(line)?.groupValues?.get(1)?.toDoubleOrNull()
            if (offset != null) {
                offsetMs = offset
                continue
            }
            val tags = timeTag.findAll(line).toList()
            val content = wordTag.replace(timeTag.replace(line, ""), "").trim()
            if (tags.isNotEmpty()) {
                if (content.isNotEmpty()) {
                    for (tag in tags) {
                        val t = tag.groupValues[1].toDouble() * 60 +
                            tag.groupValues[2].replace(',', '.').toDouble()
                        timed += LyricLine(t, content)
                    }
                }
            } else if (!metaTag.matches(line)) {
                plain += content
            }
        }
        if (timed.isNotEmpty()) {
            // En LRC un offset positivo adelanta la letra.
            val shift = -offsetMs / 1000.0
            return timed.map { it.copy(timeSec = max(0.0, it.timeSec + shift)) }
                .sortedBy { it.timeSec }
        }
        if (plain.isEmpty() || durationSec <= 0) return emptyList()
        val start = min(2.0, durationSec * 0.05)
        val end = max(start + 1.0, durationSec - 2.0)
        val step = (end - start) / plain.size
        return plain.mapIndexed { i, s -> LyricLine(start + i * step, s) }
    }

    /** URL de búsqueda en LRCLIB (gratuito, sin clave). */
    fun lrclibSearchUrl(title: String, artist: String): String {
        fun enc(s: String) = URLEncoder.encode(s.trim(), "UTF-8")
        val base = "https://lrclib.net/api/search?track_name=${enc(title)}"
        return if (artist.isBlank()) base else "$base&artist_name=${enc(artist)}"
    }

    /**
     * Elige de la respuesta de LRCLIB solo una letra sincronizada cuya
     * duración encaje con el MP3. Si no encaja (remix, otra versión) o no
     * hay letra sincronizada, no aplica nada y explica el motivo.
     */
    fun parseLrclib(
        jsonText: String,
        title: String,
        artist: String,
        durationSec: Double,
    ): LrclibResult {
        val root = try {
            Json.parse(jsonText)
        } catch (e: Exception) {
            return LrclibResult(null, "LRCLIB devolvió una respuesta no válida; no se aplicó ninguna letra.")
        }
        val items = (root as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()
        if (items.isEmpty()) {
            return LrclibResult(
                null,
                "Sin letra en LRCLIB para «$title». Importa un .lrc o pega la letra a mano.",
            )
        }
        data class Candidate(
            val lines: List<LyricLine>, val track: String, val singer: String,
            val duration: Double, val score: Int,
        )
        val candidates = items.mapNotNull { item ->
            val synced = item.string("syncedLyrics")?.takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            val lines = parseLyrics(synced, durationSec)
            if (lines.isEmpty()) return@mapNotNull null
            val track = item.string("trackName").orEmpty()
            val singer = item.string("artistName").orEmpty()
            var score = 0
            if (similar(track, title)) score += 2
            if (artist.isBlank() || similar(singer, artist)) score += 1
            Candidate(lines, track, singer, item.double("duration") ?: 0.0, score)
        }
        if (candidates.isEmpty()) {
            return LrclibResult(
                null,
                "LRCLIB tiene la canción pero sin letra sincronizada; no se aplicó nada. " +
                    "Importa un .lrc o pega la letra a mano.",
            )
        }
        val tolerance = max(10.0, durationSec * 0.06)
        val best = candidates
            .filter { it.duration > 0 }
            .minWithOrNull(compareBy({ -it.score }, { abs(it.duration - durationSec) }))
            ?: candidates.maxByOrNull { it.score }!!
        val diff = abs(best.duration - durationSec)
        if (best.duration <= 0 || diff > tolerance) {
            val diffText = if (best.duration > 0) {
                "la suya dura ${best.duration.toInt()} s y tu canción ${durationSec.toInt()} s"
            } else "no consta su duración"
            return LrclibResult(
                null,
                "La letra de LRCLIB no encaja con tu canción ($diffText); " +
                    "puede ser otra versión o un remix. No se aplicó nada.",
            )
        }
        return LrclibResult(
            best.lines,
            "Letra sincronizada de LRCLIB aplicada (${best.lines.size} líneas, " +
                "duración encaja con tu canción).",
        )
    }

    private fun normalize(s: String): String {
        val noAccents = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
        return noAccents.replace(Regex("[^a-z0-9ñ ]"), " ")
            .replace(Regex("\\s+"), " ").trim()
    }

    private fun similar(a: String, b: String): Boolean {
        val na = normalize(a)
        val nb = normalize(b)
        if (na.isEmpty() || nb.isEmpty()) return false
        if (na == nb || na.contains(nb) || nb.contains(na)) return true
        val wordsA = na.split(' ').filter { it.length > 2 }.toSet()
        val wordsB = nb.split(' ').filter { it.length > 2 }.toSet()
        if (wordsA.isEmpty() || wordsB.isEmpty()) return false
        return wordsA.intersect(wordsB).size * 2 >= min(wordsA.size, wordsB.size)
    }

    // ---------------------------------------------------------------
    // De líneas a pantalla: trozos cortos, dos líneas, resaltado
    // ---------------------------------------------------------------

    /** Un trozo mostrable: línea actual y la siguiente apagada debajo. */
    data class DisplayEvent(
        val timeSec: Double,
        val endSec: Double,
        val current: String,
        val next: String?,
    )

    /** Parte una línea en trozos de [MAX_CHARS_PER_LINE] caracteres. */
    fun wrapLine(text: String): List<String> {
        val clean = text.trim().replace(Regex("\\s+"), " ")
        if (clean.isEmpty()) return emptyList()
        val out = ArrayList<String>()
        var current = StringBuilder()
        for (word in clean.split(' ')) {
            var w = word
            while (w.length > MAX_CHARS_PER_LINE) {
                if (current.isNotEmpty()) {
                    out += current.toString()
                    current = StringBuilder()
                }
                out += w.substring(0, MAX_CHARS_PER_LINE)
                w = w.substring(MAX_CHARS_PER_LINE)
            }
            when {
                current.isEmpty() -> current.append(w)
                current.length + 1 + w.length <= MAX_CHARS_PER_LINE ->
                    current.append(' ').append(w)
                else -> {
                    out += current.toString()
                    current = StringBuilder(w)
                }
            }
        }
        if (current.isNotEmpty()) out += current.toString()
        return out
    }

    /**
     * Fusiona líneas cortas consecutivas en la frase que canta el
     * cantante. LRCLIB y muchos .lrc traen la letra troceada en
     * fragmentos de pocas palabras (a veces palabra a palabra): mostrar
     * cada fragmento solo es lo que Jony vio como «palabras cortas».
     * Se fusiona cuando la frase acumulada aún es corta o el fragmento
     * siguiente llega casi seguido, sin pasar de un tamaño legible en
     * dos filas y sin cruzar pausas largas entre frases. Las frases
     * normales quedan como vienen.
     */
    fun mergePhrases(lines: List<LyricLine>): List<LyricLine> {
        val sorted = lines.filter { it.text.isNotBlank() }.sortedBy { it.timeSec }
        val out = ArrayList<LyricLine>()
        var lastFragmentSec = Double.NEGATIVE_INFINITY
        for (line in sorted) {
            val text = line.text.trim().replace(Regex("\\s+"), " ")
            val last = out.lastOrNull()
            if (last == null) {
                out += LyricLine(line.timeSec, text)
                lastFragmentSec = line.timeSec
                continue
            }
            // Duplicada exacta seguida (LRC mejorado): una sola vez.
            if (text.equals(last.text, ignoreCase = true) &&
                line.timeSec - lastFragmentSec < 1.0
            ) continue
            val gap = line.timeSec - lastFragmentSec
            val combined = last.text.length + 1 + text.length
            val lastWords = last.text.split(' ').size
            val shouldMerge = combined <= 44 && gap <= 3.0 &&
                (last.text.length < 20 || lastWords <= 3 || gap < 1.3)
            if (shouldMerge) {
                out[out.size - 1] = last.copy(text = "${last.text} $text")
            } else {
                out += LyricLine(line.timeSec, text)
            }
            lastFragmentSec = line.timeSec
        }
        return out
    }

    /**
     * Convierte las líneas con tiempos en eventos de pantalla: la frase
     * entera actual y la siguiente entera debajo, para leerla antes
     * (diseño validado en Quest el 2026-12-20, sin trocear ni karaoke
     * por palabra). Antes fusiona los fragmentos cortos en frases con
     * [mergePhrases], venga la letra de LRCLIB, de un .lrc o pegada.
     */
    fun displayEvents(lines: List<LyricLine>, durationSec: Double): List<DisplayEvent> {
        val sorted = mergePhrases(lines)
        return sorted.mapIndexed { i, line ->
            val nextTime = sorted.getOrNull(i + 1)?.timeSec
            DisplayEvent(
                timeSec = line.timeSec,
                endSec = min(nextTime ?: (line.timeSec + 4.0), durationSec),
                current = line.text.trim().replace(Regex("\\s+"), " "),
                next = sorted.getOrNull(i + 1)?.text?.trim()?.replace(Regex("\\s+"), " "),
            )
        }.filter { it.timeSec < durationSec - 0.3 && it.endSec > it.timeSec }
    }

    // ---------------------------------------------------------------
    // Geometría Chroma: texto lineal redondeado (validado en Quest
    // el 2026-12-20: «perfecto, así sí se lee mejor», carga rápida).
    // Cada trazo es una cápsula de un pool reutilizado animado con
    // AnimateTrack; las curvas son arcos suaves (la O es una
    // circunferencia completa), no píxeles. Frase entera arriba al
    // fondo en amarillo fuerte con contorno oscuro, próxima frase
    // entera abajo en gris oscuro con contorno, acentos y ñ, sin
    // karaoke por palabra y sin efectos.
    // ---------------------------------------------------------------

    /** Geometría lista para el customData v3 de una dificultad. */
    data class LyricsGeometry(
        val materials: JsonObject,
        val environment: List<JsonObject>,
        val customEvents: List<JsonObject>,
    )

    private data class Stroke(
        val x1: Double, val y1: Double, val x2: Double, val y2: Double,
        val color: List<Double>, val thickness: Double, val z: Double,
        val zEnd: Double,
        /** Fracción del evento en que esta palabra aparece (-1 = siempre visible). */
        val revealStart: Double = -1.0,
    )

    fun geometry(
        options: LyricsOptions,
        bpm: Double,
        durationSec: Double,
        timeShiftSec: Double = 0.0,
    ): LyricsGeometry? {
        if (!options.active || bpm <= 0) return null
        val shifted = options.lines.map {
            it.copy(timeSec = it.timeSec + options.offsetSec + timeShiftSec)
        }
        val events = displayEvents(shifted, durationSec)
        if (events.isEmpty()) return null
        val handwritten = options.style == LyricsStyle.HANDWRITTEN
        // Trazos por evento; el pool se dimensiona al evento mayor y se
        // reutiliza en todos (carga rápida, pocos objetos vivos).
        val perEvent = ArrayList<Triple<Double, Double, List<Stroke>>>()
        for ((index, event) in events.withIndex()) {
            // Aparece un poco antes de la voz y se va antes de la
            // siguiente: cambio limpio, sin frases pisadas.
            val startSec = max(0.0, event.timeSec - 0.15)
            val endSec = min(durationSec, event.endSec - 0.18)
            if (endSec <= startSec + 0.25) continue
            val strokes = ArrayList<Stroke>()
            val side = if (index % 2 == 0) -1.0 else 1.0
            val centerX = if (options.position == LyricsPosition.SIDES) side * 8.5 else 0.0
            val maxWidth = if (options.position == LyricsPosition.SIDES) 9.0 else 12.6
            val zStart = if (options.position == LyricsPosition.APPROACHING_TOP) 90.0 else 72.0
            // Distancia 8 / tamaño 7 / altura baja validados: z=72,
            // bloque actual centrado ~y=8,5 y próximo ~y=6,3.
            strokes += phraseStrokes(
                event.current, centerX, 8.5, maxWidth, 1.0,
                // HDR x3,5: el amarillo por defecto queda [3.5, 3.0, 0.15].
                listOf(
                    options.currentColor.r * 3.5, options.currentColor.g * 3.5,
                    options.currentColor.b * 3.5, 0.0,
                ), handwritten, zStart,
                revealWords = options.effect == LyricsEffect.WORD_BY_WORD,
            )
            event.next?.let { next ->
                strokes += phraseStrokes(
                    next, centerX, 6.3, maxWidth, 0.82,
                    listOf(
                        options.nextColor.r.toDouble(), options.nextColor.g.toDouble(),
                        options.nextColor.b.toDouble(), 0.0,
                    ), handwritten, zStart,
                )
            }
            if (strokes.isNotEmpty()) {
                perEvent += Triple(
                    startSec * bpm / 60.0,
                    (endSec - startSec) * bpm / 60.0,
                    strokes,
                )
            }
        }
        if (perEvent.isEmpty()) return null
        val pool = perEvent.maxOf { it.third.size }
        val materials = JsonObject()
        val environment = ArrayList<JsonObject>()
        for (i in 0 until pool) {
            materials["geoMat$i"] = jsonObj(
                "color" to listOf(3.5, 3.0, 0.15, 0.0),
                "shader" to "Standard",
                "shaderKeywords" to emptyList<String>(),
                "track" to "geoPool$i",
            )
            materials["geoOutMat$i"] = jsonObj(
                "color" to listOf(0.01, 0.01, 0.05, 0.0),
                "shader" to "Standard",
                "shaderKeywords" to emptyList<String>(),
                "track" to "geoOutPool$i",
            )
            environment += poolObject("geoMat$i", "geoPool$i")
            environment += poolObject("geoOutMat$i", "geoOutPool$i")
        }
        val customEvents = ArrayList<JsonObject>()
        for ((beat, durationBeats, strokes) in perEvent) {
            for ((i, st) in strokes.withIndex()) {
                customEvents += animateStroke(
                    "geoOutPool$i", beat, durationBeats, st,
                    thickness = st.thickness * 1.7,
                    color = listOf(0.01, 0.01, 0.05, 0.0), zOffset = 0.35,
                    effect = options.effect,
                )
                customEvents += animateStroke(
                    "geoPool$i", beat, durationBeats, st,
                    thickness = st.thickness, color = st.color, zOffset = 0.0,
                    effect = options.effect,
                )
            }
        }
        return LyricsGeometry(materials, environment, customEvents)
    }

    private fun poolObject(material: String, track: String): JsonObject = jsonObj(
        "geometry" to jsonObj(
            "type" to "Capsule", "material" to material, "collision" to false,
        ),
        "position" to listOf(0.0, -20.0, 72.0),
        "scale" to listOf(0.0, 0.0, 0.0),
        "track" to track,
    )

    private fun animateStroke(
        track: String, beat: Double, durationBeats: Double, st: Stroke,
        thickness: Double, color: List<Double>, zOffset: Double,
        effect: LyricsEffect = LyricsEffect.NONE,
    ): JsonObject {
        val mx = (st.x1 + st.x2) / 2.0
        val my = (st.y1 + st.y2) / 2.0
        val len = hypot(st.x2 - st.x1, st.y2 - st.y1)
        val angle = Math.toDegrees(kotlin.math.atan2(st.y2 - st.y1, st.x2 - st.x1)) - 90.0
        val scaleY = max(len / 2.0, thickness / 2.0)
        // Keyframes [x, y, z, fracción] y escala [grosor, largo, grosor,
        // fracción]. Sin efecto: exactamente los de la v1.2.0. Los
        // efectos reproducen los parámetros del Prototipo-Efectos que
        // Jony probó en Quest, sobre el mismo pool de cápsulas (ni un
        // objeto vivo más).
        val centerY = 6.7
        val (position, scale) = when (effect) {
            LyricsEffect.NONE -> listOf(
                listOf(round3(mx), round3(my), round3(st.z + zOffset), 0.0),
                listOf(round3(mx), round3(my), round3(st.zEnd + zOffset), 1.0),
            ) to listOf(
                listOf(round3(thickness), round3(scaleY), round3(thickness), 0.0),
                listOf(round3(thickness), round3(scaleY), round3(thickness), 0.999),
                listOf(0.0, 0.0, 0.0, 1.0),
            )
            // Explosión: la frase nace expandida x1,7 desde el centro,
            // se recoge a x0,92 y se asienta en su sitio al 30 %.
            LyricsEffect.EXPLOSION -> listOf(
                listOf(round3(mx * 1.7), round3(centerY + (my - centerY) * 1.7), round3(st.zEnd + zOffset), 0.0),
                listOf(round3(mx * 0.92), round3(centerY + (my - centerY) * 0.92), round3(st.zEnd + zOffset), 0.16),
                listOf(round3(mx), round3(my), round3(st.zEnd + zOffset), 0.3),
                listOf(round3(mx), round3(my), round3(st.zEnd + zOffset), 0.999),
            ) to listOf(
                listOf(round3(thickness * 1.7), round3(scaleY * 1.7), round3(thickness * 1.7), 0.0),
                listOf(round3(thickness * 0.92), round3(scaleY * 0.92), round3(thickness * 0.92), 0.16),
                listOf(round3(thickness), round3(scaleY), round3(thickness), 0.3),
                listOf(round3(thickness), round3(scaleY), round3(thickness), 0.999),
                listOf(0.0, 0.0, 0.0, 1.0),
            )
            // Subida: la frase entera sube de abajo arriba durante todo
            // el evento, pasando por su sitio a mitad de frase.
            LyricsEffect.RISE -> listOf(
                listOf(round3(mx), round3(my - 1.7), round3(st.zEnd + zOffset), 0.0),
                listOf(round3(mx), round3(my), round3(st.zEnd + zOffset), 0.5),
                listOf(round3(mx), round3(my + 1.7), round3(st.zEnd + zOffset), 0.999),
            ) to listOf(
                listOf(round3(thickness), round3(scaleY), round3(thickness), 0.0),
                listOf(round3(thickness), round3(scaleY), round3(thickness), 0.999),
                listOf(0.0, 0.0, 0.0, 1.0),
            )
            // Viniendo hacia ti: nace lejos (z=110, altura escalada en
            // perspectiva) y llega a z=64 al 60 %, donde se queda.
            LyricsEffect.APPROACHING -> listOf(
                listOf(round3(mx), round3(my * 110.0 / 64.0), round3(110.0 + zOffset), 0.0),
                listOf(round3(mx), round3(my), round3(64.0 + zOffset), 0.6),
                listOf(round3(mx), round3(my), round3(64.0 + zOffset), 0.999),
            ) to listOf(
                listOf(round3(thickness), round3(scaleY), round3(thickness), 0.0),
                listOf(round3(thickness), round3(scaleY), round3(thickness), 0.999),
                listOf(0.0, 0.0, 0.0, 1.0),
            )
            // Palabra por palabra: cada palabra de la frase actual
            // aparece subiendo en su turno y al final la frase sale
            // hacia arriba; la siguiente frase se queda quieta.
            LyricsEffect.WORD_BY_WORD -> if (st.revealStart < 0) {
                listOf(
                    listOf(round3(mx), round3(my), round3(st.zEnd + zOffset), 0.0),
                    listOf(round3(mx), round3(my), round3(st.zEnd + zOffset), 0.999),
                ) to listOf(
                    listOf(round3(thickness), round3(scaleY), round3(thickness), 0.0),
                    listOf(round3(thickness), round3(scaleY), round3(thickness), 0.999),
                    listOf(0.0, 0.0, 0.0, 1.0),
                )
            } else {
                val revealFull = min(0.9, st.revealStart + 0.14)
                listOf(
                    listOf(round3(mx), round3(my - 2.6), round3(st.zEnd + zOffset), 0.0),
                    listOf(round3(mx), round3(my - 2.6), round3(st.zEnd + zOffset), round3(st.revealStart)),
                    listOf(round3(mx), round3(my), round3(st.zEnd + zOffset), round3(revealFull)),
                    listOf(round3(mx), round3(my), round3(st.zEnd + zOffset), 0.9),
                    listOf(round3(mx), round3(my + 2.2), round3(st.zEnd + zOffset), 0.999),
                ) to listOf(
                    listOf(0.0, 0.0, 0.0, 0.0),
                    listOf(0.0, 0.0, 0.0, round3(st.revealStart)),
                    listOf(round3(thickness), round3(scaleY), round3(thickness), round3(revealFull)),
                    listOf(round3(thickness), round3(scaleY), round3(thickness), 0.9),
                    listOf(0.0, 0.0, 0.0, 0.999),
                    listOf(0.0, 0.0, 0.0, 1.0),
                )
            }
        }
        return jsonObj(
            "b" to round3(beat),
            "t" to "AnimateTrack",
            "d" to jsonObj(
                "track" to track,
                "duration" to round3(durationBeats),
                "position" to position,
                "rotation" to listOf(
                    listOf(0.0, 0.0, round3(angle), 0.0),
                    listOf(0.0, 0.0, round3(angle), 1.0),
                ),
                "scale" to scale,
                "color" to listOf(
                    color + 0.0,
                    color + 1.0,
                ),
            ),
        )
    }

    /**
     * Trazos de una frase entera: una fila si cabe (≤19 caracteres) o
     * dos filas equilibradas por palabras si es larga, encogiendo un
     * poco para que entre entera.
     */
    private fun phraseStrokes(
        text: String, centerX: Double, centerY: Double, maxWidth: Double,
        maxHeight: Double, color: List<Double>, handwritten: Boolean,
        zStart: Double, revealWords: Boolean = false,
    ): List<Stroke> {
        val rows = splitRows(text.uppercase())
        val longest = rows.maxOf { it.length }
        val advance = 0.66
        val height = min(maxHeight, maxWidth / max(1.0, longest * advance))
            .coerceAtLeast(0.45)
        val out = ArrayList<Stroke>()
        val rowGap = height * 1.25
        // Palabra por palabra: cada palabra entra en su turno, repartido
        // entre el 5 % y el 75 % del evento (como el prototipo).
        val wordCount = rows.sumOf { it.split(' ').count { w -> w.isNotEmpty() } }
        var wordIndex = 0
        for ((rowIndex, row) in rows.withIndex()) {
            val rowCenterY = centerY + (rows.size - 1) * rowGap / 2.0 - rowIndex * rowGap
            val width = row.length * advance * height
            var x = centerX - width / 2.0
            for (ch in row) {
                if (ch == ' ') wordIndex++
                val revealStart = if (revealWords && wordCount > 0) {
                    0.05 + wordIndex * 0.7 / wordCount
                } else -1.0
                for (polyline in glyphStrokes(ch)) {
                    for (i in 0 until polyline.size - 1) {
                        val (gx1, gy1) = polyline[i]
                        val (gx2, gy2) = polyline[i + 1]
                        fun px(gx: Double, gy: Double) =
                            x + gx * height + if (handwritten) (gy - 0.5) * height * 0.18 else 0.0
                        fun py(gy: Double) = rowCenterY + (gy - 0.5) * height
                        out += Stroke(
                            px(gx1, gy1), py(gy1), px(gx2, gy2), py(gy2),
                            color, 0.105 * height, zStart, 72.0, revealStart,
                        )
                    }
                }
                x += advance * height
            }
            wordIndex++
            if (handwritten) {
                out += Stroke(
                    centerX - width / 2.0, rowCenterY - height * 0.68,
                    centerX + width / 2.0, rowCenterY - height * 0.68,
                    color, 0.07 * height, zStart, 72.0,
                )
            }
        }
        return out
    }

    private fun splitRows(text: String): List<String> {
        val clean = text.trim().replace(Regex("\\s+"), " ")
        if (clean.length <= 19) return listOf(clean)
        val words = clean.split(' ')
        var best = 1
        var bestDiff = Int.MAX_VALUE
        for (i in 1 until words.size) {
            val a = words.subList(0, i).joinToString(" ").length
            val b = words.subList(i, words.size).joinToString(" ").length
            if (abs(a - b) < bestDiff) {
                bestDiff = abs(a - b)
                best = i
            }
        }
        if (words.size == 1) {
            val mid = clean.length / 2
            return listOf(clean.substring(0, mid), clean.substring(mid))
        }
        return listOf(
            words.subList(0, best).joinToString(" "),
            words.subList(best, words.size).joinToString(" "),
        )
    }

    private fun round3(v: Double): Double = round(v * 1000) / 1000.0

    // Fuente vectorial redondeada: caja x 0..0,6, y 0..1 por letra.
    // Las curvas son arcos de muchos segmentos suaves.
    private fun ln(vararg pts: Pair<Double, Double>) = listOf(*pts)
    private fun arc(
        cx: Double, cy: Double, rx: Double, ry: Double,
        fromDeg: Double, toDeg: Double,
    ): List<Pair<Double, Double>> {
        val steps = max(4, (abs(toDeg - fromDeg) / 15.0).toInt())
        return (0..steps).map { i ->
            val a = Math.toRadians(fromDeg + (toDeg - fromDeg) * i / steps)
            (cx + rx * kotlin.math.cos(a)) to (cy + ry * kotlin.math.sin(a))
        }
    }

    private fun glyphStrokes(ch: Char): List<List<Pair<Double, Double>>> {
        val (base, accent) = when (ch) {
            'Á' -> 'A' to listOf(ln(0.18 to 1.14, 0.42 to 1.3))
            'É' -> 'E' to listOf(ln(0.18 to 1.14, 0.42 to 1.3))
            'Í' -> 'I' to listOf(ln(0.18 to 1.14, 0.42 to 1.3))
            'Ó' -> 'O' to listOf(ln(0.18 to 1.14, 0.42 to 1.3))
            'Ú' -> 'U' to listOf(ln(0.18 to 1.14, 0.42 to 1.3))
            'Ü' -> 'U' to listOf(
                ln(0.14 to 1.2, 0.2 to 1.2), ln(0.4 to 1.2, 0.46 to 1.2),
            )
            'Ñ' -> 'N' to listOf(
                ln(0.02 to 1.16, 0.18 to 1.3, 0.34 to 1.16, 0.5 to 1.3, 0.6 to 1.2),
            )
            'À', 'Ä', 'Â' -> 'A' to emptyList()
            'È', 'Ë', 'Ê' -> 'E' to emptyList()
            'Ì', 'Ï', 'Î' -> 'I' to emptyList()
            'Ò', 'Ö', 'Ô' -> 'O' to emptyList()
            'Ù', 'Û' -> 'U' to emptyList()
            else -> ch to emptyList()
        }
        return (vectorFont[base] ?: emptyList()) + accent
    }

    private val vectorFont: Map<Char, List<List<Pair<Double, Double>>>> = mapOf(
        'A' to listOf(ln(0.0 to 0.0, 0.3 to 1.0, 0.6 to 0.0), ln(0.13 to 0.36, 0.47 to 0.36)),
        'B' to listOf(
            ln(0.05 to 0.0, 0.05 to 1.0, 0.32 to 1.0),
            arc(0.32, 0.75, 0.2, 0.25, 90.0, -90.0),
            ln(0.32 to 0.5, 0.05 to 0.5),
            arc(0.32, 0.25, 0.23, 0.25, 90.0, -90.0),
            ln(0.32 to 0.0, 0.05 to 0.0),
        ),
        'C' to listOf(arc(0.32, 0.5, 0.28, 0.5, 55.0, 305.0)),
        'D' to listOf(
            ln(0.05 to 0.0, 0.05 to 1.0, 0.22 to 1.0),
            arc(0.22, 0.5, 0.36, 0.5, 90.0, -90.0),
            ln(0.22 to 0.0, 0.05 to 0.0),
        ),
        'E' to listOf(
            ln(0.55 to 1.0, 0.05 to 1.0, 0.05 to 0.0, 0.55 to 0.0),
            ln(0.05 to 0.52, 0.45 to 0.52),
        ),
        'F' to listOf(ln(0.55 to 1.0, 0.05 to 1.0, 0.05 to 0.0), ln(0.05 to 0.52, 0.42 to 0.52)),
        'G' to listOf(
            arc(0.32, 0.5, 0.28, 0.5, 55.0, 330.0),
            ln(0.6 to 0.42, 0.36 to 0.42),
        ),
        'H' to listOf(
            ln(0.05 to 0.0, 0.05 to 1.0), ln(0.55 to 0.0, 0.55 to 1.0),
            ln(0.05 to 0.5, 0.55 to 0.5),
        ),
        'I' to listOf(
            ln(0.3 to 0.0, 0.3 to 1.0), ln(0.12 to 1.0, 0.48 to 1.0),
            ln(0.12 to 0.0, 0.48 to 0.0),
        ),
        'J' to listOf(
            ln(0.52 to 1.0, 0.52 to 0.22),
            arc(0.3, 0.22, 0.22, 0.22, 0.0, -160.0),
        ),
        'K' to listOf(
            ln(0.05 to 0.0, 0.05 to 1.0),
            ln(0.55 to 1.0, 0.08 to 0.45), ln(0.22 to 0.6, 0.55 to 0.0),
        ),
        'L' to listOf(ln(0.05 to 1.0, 0.05 to 0.0, 0.55 to 0.0)),
        'M' to listOf(ln(0.02 to 0.0, 0.02 to 1.0, 0.3 to 0.42, 0.58 to 1.0, 0.58 to 0.0)),
        'N' to listOf(ln(0.05 to 0.0, 0.05 to 1.0, 0.55 to 0.0, 0.55 to 1.0)),
        'O' to listOf(arc(0.3, 0.5, 0.29, 0.5, 0.0, 360.0)),
        'P' to listOf(
            ln(0.05 to 0.0, 0.05 to 1.0, 0.3 to 1.0),
            arc(0.3, 0.74, 0.24, 0.26, 90.0, -90.0),
            ln(0.3 to 0.48, 0.05 to 0.48),
        ),
        'Q' to listOf(
            arc(0.3, 0.5, 0.29, 0.5, 0.0, 360.0),
            ln(0.38 to 0.24, 0.62 to -0.04),
        ),
        'R' to listOf(
            ln(0.05 to 0.0, 0.05 to 1.0, 0.3 to 1.0),
            arc(0.3, 0.74, 0.24, 0.26, 90.0, -90.0),
            ln(0.3 to 0.48, 0.05 to 0.48), ln(0.3 to 0.48, 0.58 to 0.0),
        ),
        'S' to listOf(
            arc(0.32, 0.74, 0.24, 0.26, 55.0, 270.0),
            arc(0.28, 0.26, 0.24, 0.26, 90.0, -125.0),
        ),
        'T' to listOf(ln(0.0 to 1.0, 0.6 to 1.0), ln(0.3 to 1.0, 0.3 to 0.0)),
        'U' to listOf(
            ln(0.05 to 1.0, 0.05 to 0.3),
            arc(0.3, 0.3, 0.25, 0.3, 180.0, 360.0),
            ln(0.55 to 0.3, 0.55 to 1.0),
        ),
        'V' to listOf(ln(0.0 to 1.0, 0.3 to 0.0, 0.6 to 1.0)),
        'W' to listOf(ln(0.0 to 1.0, 0.14 to 0.0, 0.3 to 0.62, 0.46 to 0.0, 0.6 to 1.0)),
        'X' to listOf(ln(0.02 to 1.0, 0.58 to 0.0), ln(0.02 to 0.0, 0.58 to 1.0)),
        'Y' to listOf(
            ln(0.0 to 1.0, 0.3 to 0.52, 0.6 to 1.0), ln(0.3 to 0.52, 0.3 to 0.0),
        ),
        'Z' to listOf(ln(0.02 to 1.0, 0.58 to 1.0, 0.02 to 0.0, 0.58 to 0.0)),
        '0' to listOf(arc(0.3, 0.5, 0.27, 0.5, 0.0, 360.0)),
        '1' to listOf(ln(0.14 to 0.78, 0.34 to 1.0, 0.34 to 0.0), ln(0.14 to 0.0, 0.52 to 0.0)),
        '2' to listOf(
            arc(0.3, 0.72, 0.26, 0.28, 180.0, -30.0),
            ln(0.52 to 0.58, 0.05 to 0.0, 0.56 to 0.0),
        ),
        '3' to listOf(
            arc(0.3, 0.74, 0.24, 0.26, 130.0, -90.0),
            arc(0.3, 0.25, 0.26, 0.25, 90.0, -140.0),
        ),
        '4' to listOf(ln(0.42 to 0.0, 0.42 to 1.0, 0.02 to 0.34, 0.6 to 0.34)),
        '5' to listOf(
            ln(0.54 to 1.0, 0.08 to 1.0, 0.08 to 0.56, 0.3 to 0.56),
            arc(0.3, 0.28, 0.26, 0.28, 90.0, -140.0),
        ),
        '6' to listOf(
            arc(0.32, 0.52, 0.27, 0.48, 60.0, 235.0),
            arc(0.3, 0.26, 0.26, 0.26, 0.0, 360.0),
        ),
        '7' to listOf(ln(0.02 to 1.0, 0.58 to 1.0, 0.28 to 0.0)),
        '8' to listOf(
            arc(0.3, 0.74, 0.22, 0.26, 0.0, 360.0),
            arc(0.3, 0.25, 0.26, 0.25, 0.0, 360.0),
        ),
        '9' to listOf(
            arc(0.3, 0.74, 0.26, 0.26, 0.0, 360.0),
            arc(0.28, 0.48, 0.27, 0.48, -120.0, 55.0),
        ),
        '¡' to listOf(ln(0.3 to 0.34, 0.3 to 0.86), ln(0.3 to 0.06, 0.3 to 0.12)),
        '!' to listOf(ln(0.3 to 0.3, 0.3 to 1.0), ln(0.3 to 0.0, 0.3 to 0.08)),
        '¿' to listOf(
            arc(0.3, 0.26, 0.24, 0.26, 180.0, 430.0),
            ln(0.3 to 0.52, 0.3 to 0.66), ln(0.3 to 0.9, 0.3 to 0.98),
        ),
        '?' to listOf(
            arc(0.3, 0.72, 0.26, 0.28, 180.0, -90.0),
            ln(0.3 to 0.44, 0.3 to 0.3), ln(0.3 to 0.0, 0.3 to 0.08),
        ),
        '\'' to listOf(ln(0.34 to 1.0, 0.26 to 0.78)),
        '-' to listOf(ln(0.1 to 0.5, 0.5 to 0.5)),
        '.' to listOf(ln(0.3 to 0.0, 0.3 to 0.07)),
        ',' to listOf(ln(0.34 to 0.08, 0.24 to -0.08)),
        ':' to listOf(ln(0.3 to 0.62, 0.3 to 0.7), ln(0.3 to 0.0, 0.3 to 0.08)),
        '(' to listOf(arc(0.42, 0.5, 0.24, 0.52, 60.0, 300.0)),
        ')' to listOf(arc(0.18, 0.5, 0.24, 0.52, -60.0, -300.0)),
    )
}
