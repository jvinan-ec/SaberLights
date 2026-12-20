package dev.saberlights.core

import dev.saberlights.core.json.Json
import dev.saberlights.core.json.JsonArray
import dev.saberlights.core.json.JsonObject
import dev.saberlights.core.json.jsonObj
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

    /** Convierte las líneas con tiempos en eventos de pantalla. */
    fun displayEvents(lines: List<LyricLine>, durationSec: Double): List<DisplayEvent> {
        val sorted = lines.filter { it.text.isNotBlank() }.sortedBy { it.timeSec }
        val chunks = ArrayList<Pair<Double, String>>()
        for ((i, line) in sorted.withIndex()) {
            val lineEnd = sorted.getOrNull(i + 1)?.timeSec
                ?: min(durationSec, line.timeSec + 4.0)
            val parts = wrapLine(line.text)
            if (parts.isEmpty()) continue
            val span = max(0.8, lineEnd - line.timeSec)
            for ((j, part) in parts.withIndex()) {
                chunks += (line.timeSec + span * j / parts.size) to part
            }
        }
        return chunks.mapIndexed { i, (time, text) ->
            val nextTime = chunks.getOrNull(i + 1)?.first
            DisplayEvent(
                timeSec = time,
                endSec = min(nextTime ?: (time + 4.0), time + 6.0),
                current = text,
                next = chunks.getOrNull(i + 1)?.second,
            )
        }.filter { it.timeSec < durationSec - 0.3 }
    }

    // ---------------------------------------------------------------
    // Obstáculos de Noodle: método probado en los prototipos 5 y 6
    // ---------------------------------------------------------------

    /**
     * Obstáculos no interactuables con píxeles uniformes. Tres posiciones:
     * arriba al fondo quieta (definitePosition muy lejos, z=36, casi donde
     * aparecen las notas), viniendo
     * hacia ti por arriba (método de los prototipos 5/6, lento) y a los
     * laterales alternando lado. En todas, cada frase vive en segmentos
     * que terminan antes de que empiece la siguiente, con una pequeña
     * pausa limpia: la anterior desaparece y no se mezcla con la nueva
     * (feedback de Jonathan tras el prototipo 7).
     */
    fun obstacles(
        options: LyricsOptions,
        bpm: Double,
        durationSec: Double,
        timeShiftSec: Double = 0.0,
    ): List<JsonObject> {
        if (!options.active || bpm <= 0) return emptyList()
        val shifted = options.lines.map {
            it.copy(timeSec = it.timeSec + options.offsetSec + timeShiftSec)
        }
        val events = displayEvents(shifted, durationSec)
        if (events.isEmpty()) return emptyList()
        val out = ArrayList<JsonObject>()
        val manyEvents = events.size > 70
        val gapSec = 0.45
        for ((eventIndex, event) in events.withIndex()) {
            val interval = max(0.8, event.endSec - event.timeSec)
            val segments = when {
                manyEvents -> 1
                interval >= 4.2 -> 3
                interval >= 2.2 -> 2
                else -> 1
            }
            val words = event.current.split(' ').filter { it.isNotEmpty() }
            val segLen = interval / segments
            for (segment in 0 until segments) {
                val segStart = event.timeSec + segLen * segment
                // La frase (o su segmento) termina antes de la siguiente:
                // pausa limpia de [gapSec] sin letras mezcladas.
                val segEnd = min(event.endSec, segStart + segLen) - gapSec
                if (segEnd <= segStart + 0.25) continue
                if (segStart < 0.2 || segStart > durationSec - 0.3) continue
                val beat = segStart * bpm / 60.0
                val durationBeats = (segEnd - segStart) * bpm / 60.0
                val highlight = if (words.isEmpty()) -1
                else min(words.size - 1, (words.size * (segment + 0.5) / segments).toInt())
                val baseColor = if (options.style == LyricsStyle.HANDWRITTEN)
                    listOf(0.95, 0.40, 0.65, 1.0) else listOf(1.0, 1.0, 1.0, 1.0)
                when (options.position) {
                    LyricsPosition.TOP_BACKGROUND -> {
                        // Muy al fondo (z=36, el doble que antes), casi a
                        // la distancia donde aparecen los cuadritos, para
                        // leer de lejos sin perder de vista las notas.
                        // La escala crece solo ×1,45 y no ×2: en pantalla
                        // el texto ocupa ~27 % menos de ángulo que antes
                        // (antes muy cerca y grande, feedback de Jonathan
                        // con Amaral), pero sigue leyéndose bien de lejos.
                        out += renderLine(
                            event.current, beat, options,
                            centerX = 0.0, centerY = 6.4,
                            maxWidth = 12.5, unitCap = 0.195,
                            baseColor = baseColor, highlightWord = highlight,
                            staticDepth = 36.0, durationBeats = durationBeats,
                        )
                        event.next?.let { next ->
                            out += renderLine(
                                next, beat, options,
                                centerX = 0.0, centerY = 4.9,
                                maxWidth = 12.5, unitCap = 0.195,
                                baseColor = listOf(0.35, 0.50, 0.95, 1.0),
                                highlightWord = -1,
                                staticDepth = 36.0, durationBeats = durationBeats,
                            )
                        }
                    }
                    LyricsPosition.APPROACHING_TOP -> {
                        out += renderLine(
                            event.current, beat, options,
                            centerX = 0.0, centerY = 3.05,
                            maxWidth = 7.4, unitCap = 0.105,
                            baseColor = baseColor, highlightWord = highlight,
                            staticDepth = null, durationBeats = 1.0,
                        )
                        event.next?.let { next ->
                            out += renderLine(
                                next, beat, options,
                                centerX = 0.0, centerY = 2.12,
                                maxWidth = 7.4, unitCap = 0.105,
                                baseColor = listOf(0.35, 0.50, 0.95, 1.0),
                                highlightWord = -1,
                                staticDepth = null, durationBeats = 1.0,
                            )
                        }
                    }
                    LyricsPosition.SIDES -> {
                        // Actual a un lado y siguiente al otro, alternando
                        // por frase; texto más estrecho para no tapar la cara.
                        val side = if (eventIndex % 2 == 0) -1.0 else 1.0
                        out += renderLine(
                            event.current, beat, options,
                            centerX = side * 4.35, centerY = 2.75,
                            maxWidth = 3.9, unitCap = 0.075,
                            baseColor = baseColor, highlightWord = highlight,
                            staticDepth = null, durationBeats = 1.0,
                        )
                        event.next?.let { next ->
                            out += renderLine(
                                next, beat, options,
                                centerX = -side * 4.35, centerY = 2.75,
                                maxWidth = 3.9, unitCap = 0.075,
                                baseColor = listOf(0.35, 0.50, 0.95, 1.0),
                                highlightWord = -1,
                                staticDepth = null, durationBeats = 1.0,
                            )
                        }
                    }
                }
            }
        }
        return out
    }

    private fun renderLine(
        text: String,
        beat: Double,
        options: LyricsOptions,
        centerX: Double,
        centerY: Double,
        maxWidth: Double,
        unitCap: Double,
        baseColor: List<Double>,
        highlightWord: Int,
        staticDepth: Double?,
        durationBeats: Double,
    ): List<JsonObject> {
        val words = text.split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        val handwritten = options.style == LyricsStyle.HANDWRITTEN
        val advanceUnits = if (handwritten) 5.0 else 6.0
        val totalUnits = text.length * advanceUnits - 1.0
        val unit = min(unitCap, maxWidth / max(1.0, totalUnits))
        val pixel = unit * 0.92
        val startX = centerX - totalUnits * unit / 2.0
        val out = ArrayList<JsonObject>()
        var charIndex = 0
        for ((wordIndex, word) in words.withIndex()) {
            val color = if (wordIndex == highlightWord)
                listOf(1.05, 0.85, 0.15, 1.0) else baseColor
            for (ch in word) {
                val points = glyphPoints(ch, handwritten)
                for ((gx, gy) in points) {
                    val shear = if (handwritten) gy * unit * 0.18 else 0.0
                    val x = startX + (charIndex * advanceUnits + gx) * unit + shear
                    val y = centerY + (gy - 3.0) * unit
                    out += obstacle(beat, x, y, pixel, color, staticDepth, durationBeats)
                }
                charIndex++
            }
            charIndex++ // espacio entre palabras
        }
        if (handwritten) {
            // Subrayado de rotulador bajo la línea, como en el prototipo 6.
            val y = centerY - 3.9 * unit
            var x = startX
            while (x < centerX + totalUnits * unit / 2.0) {
                out += obstacle(
                    beat, x, y, pixel * 0.7, baseColor, staticDepth, durationBeats,
                )
                x += unit * 0.9
            }
        }
        return out
    }

    private fun obstacle(
        beat: Double, x: Double, y: Double, size: Double, color: List<Double>,
        staticDepth: Double?, durationBeats: Double,
    ): JsonObject {
        val custom = jsonObj(
            "coordinates" to listOf(round3(x), round3(y)),
            "size" to listOf(round3(size), round3(size), 0.15),
            "uninteractable" to true,
            "color" to color,
            // Quieta al fondo: salto rápido y definitePosition fija lejos.
            // Viniendo hacia ti: lenta (NJS 6,5) y con poca anticipación
            // de aparición, para que la frase siguiente no se vea venir
            // mientras la anterior aún está en pantalla.
            "noteJumpMovementSpeed" to if (staticDepth != null) 18.0 else 6.5,
            "noteJumpStartBeatOffset" to if (staticDepth != null) -1.0 else 0.5,
        )
        if (staticDepth != null) {
            custom["animation"] = jsonObj(
                "definitePosition" to listOf(
                    listOf(round3(x), round3(y), staticDepth, 0),
                    listOf(round3(x), round3(y), staticDepth, 1),
                ),
            )
        }
        return jsonObj(
            "b" to round3(beat),
            "x" to 0,
            "y" to 0,
            "d" to round3(durationBeats),
            "w" to 1,
            "h" to 5,
            "customData" to custom,
        )
    }

    private fun round3(v: Double): Double = round(v * 1000) / 1000.0

    /** Puntos de una letra en rejilla 5×7 (pixel) o trazos (a mano). */
    private fun glyphPoints(ch: Char, handwritten: Boolean): List<Pair<Double, Double>> {
        val up = ch.uppercaseChar()
        if (handwritten) {
            strokeFont[up]?.let { strokes ->
                val seen = HashSet<Pair<Int, Int>>()
                val out = ArrayList<Pair<Double, Double>>()
                for (stroke in strokes) {
                    for (i in 0 until stroke.size - 1) {
                        val (x1, y1) = stroke[i]
                        val (x2, y2) = stroke[i + 1]
                        val steps = max(1, ceil(hypot(x2 - x1, y2 - y1) / 0.42).toInt())
                        for (s in 0..steps) {
                            val x = x1 + (x2 - x1) * s / steps
                            val y = y1 + (y2 - y1) * s / steps
                            val key = round(x * 4).toInt() to round(y * 4).toInt()
                            if (seen.add(key)) out += x to y
                        }
                    }
                }
                return out
            }
        }
        val glyph = pixelFont[normalizeChar(up)] ?: return emptyList()
        val out = ArrayList<Pair<Double, Double>>()
        for ((row, line) in glyph.withIndex()) {
            for ((col, c) in line.withIndex()) {
                if (c == '#') out += col.toDouble() to (6 - row).toDouble()
            }
        }
        return out
    }

    private fun normalizeChar(ch: Char): Char = when (ch) {
        'Á', 'À', 'Ä', 'Â' -> 'A'
        'É', 'È', 'Ë', 'Ê' -> 'E'
        'Í', 'Ì', 'Ï', 'Î' -> 'I'
        'Ó', 'Ò', 'Ö', 'Ô' -> 'O'
        'Ú', 'Ù', 'Ü', 'Û' -> 'U'
        else -> ch
    }

    // Fuente pixel 5×7 legible (mayúsculas, dígitos y signos básicos).
    private val pixelFont: Map<Char, List<String>> = mapOf(
        'A' to listOf(".###.", "#...#", "#...#", "#####", "#...#", "#...#", "#...#"),
        'B' to listOf("####.", "#...#", "#...#", "####.", "#...#", "#...#", "####."),
        'C' to listOf(".####", "#....", "#....", "#....", "#....", "#....", ".####"),
        'D' to listOf("###..", "#..#.", "#...#", "#...#", "#...#", "#..#.", "###.."),
        'E' to listOf("#####", "#....", "#....", "####.", "#....", "#....", "#####"),
        'F' to listOf("#####", "#....", "#....", "####.", "#....", "#....", "#...."),
        'G' to listOf(".####", "#....", "#....", "#.###", "#...#", "#...#", ".###."),
        'H' to listOf("#...#", "#...#", "#...#", "#####", "#...#", "#...#", "#...#"),
        'I' to listOf(".###.", "..#..", "..#..", "..#..", "..#..", "..#..", ".###."),
        'J' to listOf("..###", "...#.", "...#.", "...#.", "...#.", "#..#.", ".##.."),
        'K' to listOf("#...#", "#..#.", "#.#..", "##...", "#.#..", "#..#.", "#...#"),
        'L' to listOf("#....", "#....", "#....", "#....", "#....", "#....", "#####"),
        'M' to listOf("#...#", "##.##", "#.#.#", "#.#.#", "#...#", "#...#", "#...#"),
        'N' to listOf("#...#", "##..#", "#.#.#", "#..##", "#...#", "#...#", "#...#"),
        'Ñ' to listOf(".#.#.", "#...#", "##..#", "#.#.#", "#..##", "#...#", "#...#"),
        'O' to listOf(".###.", "#...#", "#...#", "#...#", "#...#", "#...#", ".###."),
        'P' to listOf("####.", "#...#", "#...#", "####.", "#....", "#....", "#...."),
        'Q' to listOf(".###.", "#...#", "#...#", "#...#", "#.#.#", "#..#.", ".##.#"),
        'R' to listOf("####.", "#...#", "#...#", "####.", "#.#..", "#..#.", "#...#"),
        'S' to listOf(".####", "#....", "#....", ".###.", "....#", "....#", "####."),
        'T' to listOf("#####", "..#..", "..#..", "..#..", "..#..", "..#..", "..#.."),
        'U' to listOf("#...#", "#...#", "#...#", "#...#", "#...#", "#...#", ".###."),
        'V' to listOf("#...#", "#...#", "#...#", "#...#", "#...#", ".#.#.", "..#.."),
        'W' to listOf("#...#", "#...#", "#...#", "#.#.#", "#.#.#", "##.##", "#...#"),
        'X' to listOf("#...#", ".#.#.", "..#..", "..#..", "..#..", ".#.#.", "#...#"),
        'Y' to listOf("#...#", "#...#", ".#.#.", "..#..", "..#..", "..#..", "..#.."),
        'Z' to listOf("#####", "....#", "...#.", "..#..", ".#...", "#....", "#####"),
        '0' to listOf(".###.", "#..##", "#.#.#", "##..#", "#...#", "#...#", ".###."),
        '1' to listOf("..#..", ".##..", "..#..", "..#..", "..#..", "..#..", ".###."),
        '2' to listOf(".###.", "#...#", "....#", "...#.", "..#..", ".#...", "#####"),
        '3' to listOf("####.", "....#", "....#", ".###.", "....#", "....#", "####."),
        '4' to listOf("...#.", "..##.", ".#.#.", "#..#.", "#####", "...#.", "...#."),
        '5' to listOf("#####", "#....", "####.", "....#", "....#", "#...#", ".###."),
        '6' to listOf(".###.", "#....", "#....", "####.", "#...#", "#...#", ".###."),
        '7' to listOf("#####", "....#", "...#.", "..#..", "..#..", "..#..", "..#.."),
        '8' to listOf(".###.", "#...#", "#...#", ".###.", "#...#", "#...#", ".###."),
        '9' to listOf(".###.", "#...#", "#...#", ".####", "....#", "....#", ".###."),
        '¡' to listOf("..#..", "..#..", "..#..", "..#..", ".....", ".##..", ".##.."),
        '!' to listOf(".##..", ".##..", ".##..", ".##..", ".....", ".##..", ".##.."),
        '¿' to listOf(".##..", ".##..", ".....", "..#..", "..#..", "..#..", "..#.."),
        '?' to listOf(".###.", "#...#", "....#", "...#.", "..#..", ".....", "..#.."),
        '\'' to listOf("..#..", "..#..", ".#...", ".....", ".....", ".....", "....."),
        '-' to listOf(".....", ".....", ".....", ".###.", ".....", ".....", "....."),
        '.' to listOf(".....", ".....", ".....", ".....", ".....", ".##..", ".##.."),
        ',' to listOf(".....", ".....", ".....", ".....", ".##..", ".##..", ".#..."),
    )

    // Trazos tipo escrito a mano en rejilla 4×6 (x 0..4, y 0..6).
    private fun s(vararg pts: Pair<Double, Double>) = listOf(*pts)
    private val strokeFont: Map<Char, List<List<Pair<Double, Double>>>> = mapOf(
        'A' to listOf(s(0.0 to 0.0, 2.0 to 6.0, 4.0 to 0.0), s(1.0 to 2.0, 3.0 to 2.0)),
        'B' to listOf(
            s(0.0 to 0.0, 0.0 to 6.0, 2.4 to 6.0, 3.6 to 4.6, 2.4 to 3.2, 0.0 to 3.2),
            s(2.4 to 3.2, 3.8 to 1.6, 2.4 to 0.0, 0.0 to 0.0),
        ),
        'C' to listOf(s(4.0 to 5.0, 2.0 to 6.0, 0.2 to 4.6, 0.2 to 1.4, 2.0 to 0.0, 4.0 to 1.0)),
        'D' to listOf(s(0.0 to 0.0, 0.0 to 6.0, 2.0 to 6.0, 4.0 to 3.0, 2.0 to 0.0, 0.0 to 0.0)),
        'E' to listOf(s(4.0 to 6.0, 0.0 to 6.0, 0.0 to 0.0, 4.0 to 0.0), s(0.0 to 3.0, 3.0 to 3.0)),
        'F' to listOf(s(4.0 to 6.0, 0.0 to 6.0, 0.0 to 0.0), s(0.0 to 3.0, 3.0 to 3.0)),
        'G' to listOf(
            s(4.0 to 5.0, 2.0 to 6.0, 0.2 to 4.6, 0.2 to 1.4, 2.0 to 0.0, 4.0 to 0.6, 4.0 to 2.6, 2.6 to 2.6),
        ),
        'H' to listOf(s(0.0 to 0.0, 0.0 to 6.0), s(4.0 to 0.0, 4.0 to 6.0), s(0.0 to 3.0, 4.0 to 3.0)),
        'I' to listOf(s(2.0 to 0.0, 2.0 to 6.0), s(0.8 to 6.0, 3.2 to 6.0), s(0.8 to 0.0, 3.2 to 0.0)),
        'J' to listOf(s(4.0 to 6.0, 4.0 to 1.2, 2.4 to 0.0, 0.6 to 0.8)),
        'K' to listOf(s(0.0 to 0.0, 0.0 to 6.0), s(4.0 to 6.0, 0.4 to 2.8), s(1.4 to 3.6, 4.0 to 0.0)),
        'L' to listOf(s(0.0 to 6.0, 0.0 to 0.0, 4.0 to 0.0)),
        'M' to listOf(s(0.0 to 0.0, 0.0 to 6.0, 2.0 to 2.6, 4.0 to 6.0, 4.0 to 0.0)),
        'N' to listOf(s(0.0 to 0.0, 0.0 to 6.0, 4.0 to 0.0, 4.0 to 6.0)),
        'Ñ' to listOf(
            s(0.0 to 0.0, 0.0 to 5.2, 4.0 to 0.0, 4.0 to 5.2),
            s(0.4 to 6.2, 1.6 to 6.7, 2.8 to 6.2, 4.0 to 6.7),
        ),
        'O' to listOf(s(2.0 to 6.0, 0.4 to 5.0, 0.0 to 3.0, 0.4 to 1.0, 2.0 to 0.0, 3.6 to 1.0, 4.0 to 3.0, 3.6 to 5.0, 2.0 to 6.0)),
        'P' to listOf(s(0.0 to 0.0, 0.0 to 6.0, 2.6 to 6.0, 4.0 to 4.6, 2.6 to 3.0, 0.0 to 3.0)),
        'Q' to listOf(
            s(2.0 to 6.0, 0.4 to 5.0, 0.0 to 3.0, 0.4 to 1.0, 2.0 to 0.0, 3.6 to 1.0, 4.0 to 3.0, 3.6 to 5.0, 2.0 to 6.0),
            s(2.6 to 1.4, 4.2 to -0.2),
        ),
        'R' to listOf(
            s(0.0 to 0.0, 0.0 to 6.0, 2.6 to 6.0, 4.0 to 4.6, 2.6 to 3.0, 0.0 to 3.0),
            s(2.2 to 3.0, 4.0 to 0.0),
        ),
        'S' to listOf(s(4.0 to 5.2, 2.2 to 6.2, 0.4 to 5.0, 0.8 to 3.6, 3.4 to 2.4, 3.8 to 1.0, 2.0 to 0.0, 0.0 to 0.8)),
        'T' to listOf(s(0.0 to 6.0, 4.0 to 6.0), s(2.0 to 6.0, 2.0 to 0.0)),
        'U' to listOf(s(0.0 to 6.0, 0.2 to 1.2, 2.0 to 0.0, 3.8 to 1.2, 4.0 to 6.0)),
        'V' to listOf(s(0.0 to 6.0, 2.0 to 0.0, 4.0 to 6.0)),
        'W' to listOf(s(0.0 to 6.0, 1.0 to 0.0, 2.0 to 3.6, 3.0 to 0.0, 4.0 to 6.0)),
        'X' to listOf(s(0.0 to 6.0, 4.0 to 0.0), s(0.0 to 0.0, 4.0 to 6.0)),
        'Y' to listOf(s(0.0 to 6.0, 2.0 to 3.2, 4.0 to 6.0), s(2.0 to 3.2, 2.0 to 0.0)),
        'Z' to listOf(s(0.0 to 6.0, 4.0 to 6.0, 0.0 to 0.0, 4.0 to 0.0)),
    )
}
