package dev.saberlights.core.lights

import dev.saberlights.core.audio.AudioFeatures
import dev.saberlights.core.audio.AudioAnalyzer
import dev.saberlights.core.map.BoostEvent
import dev.saberlights.core.map.EventType
import dev.saberlights.core.map.LightColor
import dev.saberlights.core.map.LightEvent
import dev.saberlights.core.map.LightShow
import dev.saberlights.core.map.LightValue
import dev.saberlights.core.map.NoteRef
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random

enum class Intensity(
    val label: String,
    /** Separación mínima entre destellos en un mismo grupo de luces, en beats. */
    val minGapBeats: Double,
    /** Separación mínima entre giros de los anillos, en beats. */
    val spinGapBeats: Double,
    val useBoost: Boolean,
    /** Desde qué nivel de sección los láseres se quedan encendidos tras el destello (si no, se apagan). */
    val laserFlashFromLevel: Int,
    /** Brillo general. */
    val brightness: Double,
    /** En los subidones, cada golpe de notas dispara también las luces centrales. */
    val centerOnNotes: Boolean,
) {
    SUAVE("Suave", 1.0, 8.0, false, laserFlashFromLevel = 4, brightness = 0.75, centerOnNotes = false),
    NORMAL("Normal", 0.5, 4.0, true, laserFlashFromLevel = 3, brightness = 1.0, centerOnNotes = false),
    INTENSO("Intenso", 0.25, 2.0, true, laserFlashFromLevel = 2, brightness = 1.0, centerOnNotes = true),
}

data class LightOptions(
    val intensity: Intensity = Intensity.NORMAL,
    val seed: Long = 7L,
)

/**
 * Tramo de la canción con un nivel de energía: 0 silencio, 1 tranquilo, 2 medio, 3 subidón.
 * [energy] es la energía media del tramo (volumen y densidad de notas, 0..~1).
 */
data class Section(val startBeat: Double, val endBeat: Double, val level: Int, val energy: Double = 0.0)

/** Patrón de fondo que llevan las luces al ritmo en las partes con energía. */
enum class Pattern {
    /** Los anillos laten en cada beat. */
    PULSE,
    /** Anillos y láseres de fondo se turnan. */
    ALTERNATE,
    /** La luz recorre fondo → anillos → centro → anillos. */
    CHASE,
    /** Barridos: los anillos giran y se apagan poco a poco en cada compás. */
    SWEEP,
}

/** Aspecto de una frase de 8 compases: color principal, patrón y velocidad de los láseres. */
data class Look(val primary: LightColor, val pattern: Pattern, val speedOffset: Int) {
    val accent get() = primary.other()
}

/** Subida hacia un subidón: de [startBeat] hasta el drop en [dropBeat]. */
data class BuildUp(val startBeat: Double, val dropBeat: Double)

/**
 * Genera un show de luces clásico a partir de las notas del mapa y de la energía del audio.
 *
 * Idea:
 *  1. Divide la canción en secciones por energía (compases de 4 beats) y en frases de 8 compases.
 *     Cada frase tiene su «look» (color, patrón de fondo, velocidad de láseres); si repite el
 *     ritmo de otra frase (un estribillo), repite también su look.
 *  2. Cada sección fija una base: qué luces están encendidas y con qué brillo. Las partes
 *     tranquilas «respiran» con transiciones suaves.
 *  3. Antes de cada subidón hay una subida: estrobo que se acelera, láseres cada vez más rápidos,
 *     un apagón justo antes y un golpe con todas las luces en el drop.
 *  4. Encima, cada nota hace destellar los láseres de su lado (rojo izquierda, azul derecha),
 *     los golpes fuertes del audio disparan el fondo, el centro y los giros de anillos, y en las
 *     partes con energía el patrón de la frase mantiene las luces moviéndose al ritmo.
 */
class LightShowGenerator(private val options: LightOptions = LightOptions()) {

    private val beatsPerBar = 4
    private val barsPerPhrase = 8
    private val phraseBeats get() = (beatsPerBar * barsPerPhrase).toDouble()

    fun generate(
        notes: List<NoteRef>,
        bpm: Double,
        features: AudioFeatures?,
        songDurationSec: Double? = null,
    ): LightShow {
        require(bpm > 0) { "BPM no válido" }
        val rng = Random(options.seed)
        val intensity = options.intensity
        val lastNoteBeat = notes.maxOfOrNull { it.beat } ?: 0.0
        val durationSec = songDurationSec ?: features?.durationSec
        val totalBeats = max(
            lastNoteBeat + beatsPerBar,
            if (durationSec != null) durationSec * bpm / 60.0 else 0.0,
        )

        val sections = computeSections(notes, bpm, features, totalBeats)
        val looks = computeLooks(notes, totalBeats, rng)
        val buildUps = computeBuildUps(sections)
        val out = Builder()

        fun lookAt(beat: Double) = looks[floor(beat / phraseBeats).toInt().coerceIn(0, looks.size - 1)]
        fun inBuildUp(beat: Double) = buildUps.any { beat >= it.startBeat - 1e-6 && beat < it.dropBeat - 1e-6 }
        // Medio beat de apagón antes de cada drop: ahí no se enciende nada
        val blackouts = buildUps.map { (it.dropBeat - 0.5) to it.dropBeat }
        fun inBlackout(beat: Double) = blackouts.any { (a, b) -> beat >= a - 1e-6 && beat < b - 1e-6 }

        // --- Base: cada sección, partida en las fronteras de frase ---
        var boostOn = false
        var prevLevel = -1
        for (seg in segments(sections)) {
            val s = seg.section
            val look = lookAt(seg.startBeat)
            val primary = look.primary
            val accent = look.accent
            val b = seg.startBeat
            val sectionStart = abs(b - s.startBeat) < 1e-6

            // Un cambio de frase en mitad de una subida no toca nada: manda la subida
            if (!sectionStart && inBuildUp(b)) continue

            when (s.level) {
                0 -> EventType.LIGHT_LANES.forEach { out.add(b, it, LightValue.OFF) }
                1 -> {
                    out.add(b, EventType.BACK_LASERS, LightValue.on(primary), 0.35 * intensity.brightness)
                    if (sectionStart) {
                        out.add(b, EventType.CENTER_LIGHTS, LightValue.OFF)
                        out.add(b, EventType.LEFT_LASERS, LightValue.OFF)
                        out.add(b, EventType.RIGHT_LASERS, LightValue.OFF)
                    }
                    breathe(out, seg.startBeat, seg.endBeat, primary)
                }
                2 -> {
                    out.add(b, EventType.RING_LIGHTS, LightValue.on(primary), 0.8 * intensity.brightness)
                    out.add(b, EventType.BACK_LASERS, LightValue.on(accent), 0.7 * intensity.brightness)
                    out.add(b, EventType.CENTER_LIGHTS, LightValue.on(primary), 0.6 * intensity.brightness)
                }
                3 -> {
                    out.add(b, EventType.RING_LIGHTS, LightValue.on(primary), 1.0)
                    out.add(b, EventType.BACK_LASERS, LightValue.flash(accent), 1.0)
                    out.add(b, EventType.CENTER_LIGHTS, LightValue.flash(accent), 1.0)
                }
            }

            if (s.level > 0) {
                val speed = LASER_SPEED[s.level] + look.speedOffset
                out.add(b, EventType.LEFT_LASER_SPEED, speed.coerceIn(0, 8))
                out.add(b, EventType.RIGHT_LASER_SPEED, (speed + rng.nextInt(0, 2)).coerceIn(0, 8))
            }
            // Los anillos se acercan o se alejan al cambiar de sección o de frase con energía
            if (s.level > 0 && (s.level != prevLevel || s.level >= 2)) out.add(b, EventType.RING_ZOOM, 0)

            // Al subir de golpe sin subida previa (por ejemplo, de tranquilo a medio): un destello de entrada
            if (sectionStart && s.level >= 2 && prevLevel in 0..1 && buildUps.none { abs(it.dropBeat - b) < 1e-6 }) {
                out.addLimited(b, EventType.RING_LIGHTS, LightValue.flash(primary), intensity.brightness, 0.0)
                out.addLimited(b, EventType.BACK_LASERS, LightValue.flash(accent), intensity.brightness, 0.0)
            }

            val wantBoost = intensity.useBoost && s.level == 3
            if (wantBoost != boostOn) {
                out.boost(b, wantBoost)
                boostOn = wantBoost
            }

            // Giro de anillos en cada compás dentro de las secciones con energía
            if (s.level >= 2) {
                var bar = ceil(seg.startBeat / beatsPerBar) * beatsPerBar
                while (bar < seg.endBeat - 1e-6) {
                    if (bar > s.startBeat + 1e-6 && !inBlackout(bar)) out.spin(bar, intensity.spinGapBeats)
                    bar += beatsPerBar
                }
            }
            prevLevel = s.level
        }

        // --- Subidas y drops (antes que las notas, para que el estrobo tenga prioridad) ---
        for (bu in buildUps) buildUpAndDrop(out, bu, lookAt(bu.startBeat), lookAt(bu.dropBeat))

        // --- Destellos con las notas ---
        val groups = groupNotes(notes)
        for (g in groups) {
            if (inBlackout(g.beat)) continue
            val s = sectionAt(sections, g.beat)
            val level = max(1, s.level)
            val gap = if (level == 1) max(1.0, intensity.minGapBeats) else intensity.minGapBeats
            val bright = (if (level == 1) 0.7 else 1.0) * intensity.brightness

            for (color in g.colors) {
                val lane = if (color == 0) EventType.LEFT_LASERS else EventType.RIGHT_LASERS
                var c = if (color == 0) LightColor.RED else LightColor.BLUE
                if (level == 3 && rng.nextDouble() < 0.2) c = c.other()
                val value = if (level >= intensity.laserFlashFromLevel) LightValue.flash(c) else LightValue.fade(c)
                out.addLimited(g.beat, lane, value, bright, gap)
            }
            if (intensity.centerOnNotes && level == 3) {
                val c = if (g.colors.contains(0)) LightColor.RED else LightColor.BLUE
                out.addLimited(g.beat, EventType.CENTER_LIGHTS, LightValue.flash(c), bright, gap)
            }
            // Las dos manos a la vez: golpe de fondo
            if (g.colors.size == 2 && level >= 2) {
                val c = if (rng.nextBoolean()) LightColor.RED else LightColor.BLUE
                out.addLimited(g.beat, EventType.BACK_LASERS, LightValue.flash(c), bright, gap)
            }
        }

        // --- Golpes fuertes del audio ---
        if (features != null) {
            val noteBeats = groups.map { it.beat }
            for (t in strongOnsets(features)) {
                val beat = snap(t * bpm / 60.0, 0.25)
                if (beat > lastNoteBeat + 1 || inBlackout(beat)) continue
                val s = sectionAt(sections, beat)
                if (s.level < 2) continue
                val nearNote = noteBeats.binarySearchClosest(beat)?.let { abs(it - beat) < 0.125 } ?: false
                val lane = if (nearNote) EventType.CENTER_LIGHTS else EventType.BACK_LASERS
                val c = if (rng.nextBoolean()) LightColor.RED else LightColor.BLUE
                out.addLimited(beat, lane, LightValue.flash(c), intensity.brightness, max(intensity.minGapBeats, 0.5))
                if (s.level == 3 && !inBuildUp(beat)) out.spin(beat, intensity.spinGapBeats)
            }
        }

        // --- Patrón de fondo de cada frase, al ritmo ---
        val patternEnd = min(lastNoteBeat + 1.0, totalBeats)
        var beat = 0.0
        var step = 0
        while (beat < patternEnd - 1e-6) {
            val s = sectionAt(sections, beat)
            val rate = patternStep(s.level)
            if (rate != null && !inBuildUp(beat) && !inBlackout(beat) && abs(beat % rate) < 1e-6) {
                playPattern(out, lookAt(beat), beat, step++, s.level)
            }
            beat += 1.0
        }

        // --- Final: fundido y apagado ---
        val fadeAt = snap(min(lastNoteBeat + 2.0, totalBeats), 1.0)
        val offAt = fadeAt + 4.0
        val lastLook = lookAt(max(0.0, lastNoteBeat))
        EventType.LIGHT_LANES.forEach { out.add(fadeAt, it, LightValue.fade(lastLook.primary), 0.6 * intensity.brightness) }
        EventType.LIGHT_LANES.forEach { out.add(offAt, it, LightValue.OFF) }
        if (boostOn) out.boost(fadeAt, false)

        return out.build(maxBeat = offAt)
    }

    // ---------------- Frases y looks ----------------

    /**
     * Un look por frase de 8 compases. El color principal se alterna y el patrón no repite el de
     * la frase anterior; una frase con el mismo ritmo de notas que otra anterior hereda su look.
     */
    fun computeLooks(notes: List<NoteRef>, totalBeats: Double, rng: Random = Random(options.seed)): List<Look> {
        val phrases = max(1, ceil(totalBeats / phraseBeats).toInt())
        val slots = (phraseBeats * 4).toInt() // rejilla de 1/4 de beat
        val rhythm = List(phrases) { java.util.BitSet(slots) }
        for (n in notes) {
            val p = floor(n.beat / phraseBeats).toInt()
            if (p !in 0 until phrases) continue
            val slot = ((n.beat - p * phraseBeats) * 4).roundToInt().coerceIn(0, slots - 1)
            rhythm[p].set(slot)
        }

        val looks = ArrayList<Look>(phrases)
        var lastNew: Look? = null
        for (p in 0 until phrases) {
            val copyFrom = (0 until p).lastOrNull { q -> similar(rhythm[p], rhythm[q]) }
            if (copyFrom != null) {
                looks += looks[copyFrom]
                continue
            }
            val primary = when (lastNew) { null -> LightColor.BLUE; else -> lastNew.accent }
            val previousPattern = looks.lastOrNull()?.pattern
            val choices = Pattern.entries.filter { it != previousPattern }
            val look = Look(primary, choices[rng.nextInt(choices.size)], rng.nextInt(-1, 2))
            looks += look
            lastNew = look
        }
        return looks
    }

    /** Dos frases tienen el mismo ritmo si comparten al menos el 75 % de sus notas (y tienen suficientes). */
    private fun similar(a: java.util.BitSet, b: java.util.BitSet): Boolean {
        val ca = a.cardinality()
        val cb = b.cardinality()
        if (ca < 8 || cb < 8) return false
        val inter = (a.clone() as java.util.BitSet).apply { and(b) }.cardinality()
        val union = (a.clone() as java.util.BitSet).apply { or(b) }.cardinality()
        return inter.toDouble() / union >= 0.75
    }

    // ---------------- Subidas y drops ----------------

    /**
     * Antes de cada subidón que llega desde una parte más tranquila (no desde el silencio) hay una
     * subida (si la energía sube de verdad): la segunda mitad de la sección anterior, de 2 a 4 compases.
     */
    fun computeBuildUps(sections: List<Section>): List<BuildUp> {
        val out = ArrayList<BuildUp>()
        for (i in 1 until sections.size) {
            val s = sections[i]
            val prev = sections[i - 1]
            if (s.level != 3 || prev.level !in 1..2) continue
            // Solo si de verdad sube la energía
            if (s.energy < prev.energy * MIN_DROP_RISE) continue
            val prevBars = ((prev.endBeat - prev.startBeat) / beatsPerBar).roundToInt()
            if (prevBars < 4) continue
            val bars = (prevBars / 2).coerceIn(2, 4)
            out += BuildUp(s.startBeat - bars * beatsPerBar, s.startBeat)
        }
        return out
    }

    private fun buildUpAndDrop(out: Builder, bu: BuildUp, look: Look, dropLook: Look) {
        val intensity = options.intensity
        val len = bu.dropBeat - bu.startBeat
        val bars = (len / beatsPerBar).roundToInt()

        // Arranque de la subida: fondo tenue, anillos se recogen
        out.add(bu.startBeat, EventType.RING_LIGHTS, LightValue.on(look.primary), 0.3 * intensity.brightness)
        out.add(bu.startBeat, EventType.BACK_LASERS, LightValue.on(look.accent), 0.25 * intensity.brightness)
        out.add(bu.startBeat, EventType.RING_ZOOM, 0)

        // Láseres cada vez más rápidos y un giro de anillos por compás
        for (k in 0 until bars) {
            val b = bu.startBeat + k * beatsPerBar
            val speed = (3 + (5 * (k + 1)) / bars).coerceAtMost(8)
            out.add(b, EventType.LEFT_LASER_SPEED, speed)
            out.add(b, EventType.RIGHT_LASER_SPEED, speed)
            if (k > 0) out.spin(b, 0.0)
        }

        // Estrobo en el centro que se acelera: beats, luego medios, luego cuartos
        val strobeEnd = bu.dropBeat - 0.5
        var t = bu.startBeat
        var i = 0
        while (t < strobeEnd - 1e-6) {
            val progress = (t - bu.startBeat) / len
            val c = if (i % 2 == 0) look.primary else look.accent
            val f = (0.3 + 0.7 * progress) * intensity.brightness
            out.addLimited(t, EventType.CENTER_LIGHTS, LightValue.flash(c), f, 0.0)
            val want = when {
                progress < 0.5 -> 1.0
                progress < 0.75 -> 0.5
                else -> 0.25
            }
            t += max(want, intensity.minGapBeats)
            i++
        }

        // Apagón de medio beat
        EventType.LIGHT_LANES.forEach { out.add(strobeEnd, it, LightValue.OFF) }

        // El drop: todo a la vez
        val d = bu.dropBeat
        out.addLimited(d, EventType.RING_LIGHTS, LightValue.flash(dropLook.primary), 1.0, 0.0)
        out.addLimited(d, EventType.BACK_LASERS, LightValue.flash(dropLook.accent), 1.0, 0.0)
        out.addLimited(d, EventType.CENTER_LIGHTS, LightValue.flash(dropLook.accent), 1.0, 0.0)
        out.addLimited(d, EventType.LEFT_LASERS, LightValue.flash(LightColor.RED), 1.0, 0.0)
        out.addLimited(d, EventType.RIGHT_LASERS, LightValue.flash(LightColor.BLUE), 1.0, 0.0)
        out.add(d, EventType.LEFT_LASER_SPEED, 8)
        out.add(d, EventType.RIGHT_LASER_SPEED, 8)
        out.add(d, EventType.RING_ZOOM, 0)
        out.spin(d, 0.0)
    }

    // ---------------- Partes tranquilas ----------------

    /** Los anillos suben y bajan de brillo suavemente cada 2 compases. */
    private fun breathe(out: Builder, from: Double, to: Double, c: LightColor) {
        val k = options.intensity.brightness
        out.add(from, EventType.RING_LIGHTS, LightValue.on(c), 0.3 * k)
        var t = from + 2 * beatsPerBar
        var up = true
        while (t < to - 1e-6) {
            out.add(t, EventType.RING_LIGHTS, LightValue.transition(c), (if (up) 0.75 else 0.3) * k)
            up = !up
            t += 2 * beatsPerBar
        }
    }

    // ---------------- Patrones de fondo ----------------

    /** Cada cuántos beats suena el patrón en una sección de ese nivel (null = no suena). */
    private fun patternStep(level: Int): Double? = when (options.intensity) {
        Intensity.SUAVE -> if (level == 3) 2.0 else null
        Intensity.NORMAL -> when (level) { 3 -> 1.0; 2 -> 2.0; else -> null }
        Intensity.INTENSO -> when (level) { 3 -> 1.0; 2 -> 1.0; else -> null }
    }

    private fun playPattern(out: Builder, look: Look, beat: Double, step: Int, level: Int) {
        val gap = options.intensity.minGapBeats
        val k = options.intensity.brightness * (if (level == 3) 1.0 else 0.8)
        val p = look.primary
        val a = look.accent
        when (look.pattern) {
            Pattern.PULSE -> {
                val f = if (step % 2 == 0) 1.0 else 0.7
                out.addLimited(beat, EventType.RING_LIGHTS, LightValue.flash(p), f * k, gap)
            }
            Pattern.ALTERNATE -> {
                if (step % 2 == 0) out.addLimited(beat, EventType.RING_LIGHTS, LightValue.flash(p), k, gap)
                else out.addLimited(beat, EventType.BACK_LASERS, LightValue.flash(a), k, gap)
            }
            Pattern.CHASE -> {
                val lane = CHASE_LANES[step % CHASE_LANES.size]
                val c = if ((step / CHASE_LANES.size) % 2 == 0) p else a
                out.addLimited(beat, lane, LightValue.flash(c), k, gap)
            }
            Pattern.SWEEP -> {
                val onBar = abs(beat % beatsPerBar) < 1e-6
                if (onBar) out.addLimited(beat, EventType.RING_LIGHTS, LightValue.fade(p), k, gap)
                else if (level == 3 && step % 2 == 1) out.spin(beat, options.intensity.spinGapBeats)
                if (onBar && abs(beat % (2 * beatsPerBar)) < 1e-6) out.add(beat, EventType.RING_ZOOM, 0)
            }
        }
    }

    // ---------------- Tramos ----------------

    /** Trozo de una sección que no cruza ninguna frontera de frase. */
    private class Segment(val section: Section, val startBeat: Double, val endBeat: Double)

    private fun segments(sections: List<Section>): List<Segment> {
        val out = ArrayList<Segment>()
        for (s in sections) {
            var a = s.startBeat
            while (a < s.endBeat - 1e-6) {
                val nextPhrase = (floor(a / phraseBeats + 1e-9) + 1) * phraseBeats
                val b = min(s.endBeat, nextPhrase)
                out += Segment(s, a, b)
                a = b
            }
        }
        return out
    }

    // ---------------- Secciones ----------------

    fun computeSections(
        notes: List<NoteRef>,
        bpm: Double,
        features: AudioFeatures?,
        totalBeats: Double,
    ): List<Section> {
        val bars = max(1, ceil(totalBeats / beatsPerBar).toInt())
        val secPerBeat = 60.0 / bpm

        // Densidad de notas por compás
        val density = DoubleArray(bars)
        for (n in notes) {
            val i = floor(n.beat / beatsPerBar).toInt()
            if (i in 0 until bars) density[i] += 1.0
        }
        val maxDensity = density.maxOrNull()?.takeIf { it > 0 } ?: 1.0

        // Energía por compás: mezcla de volumen del audio y densidad de notas
        val raw = DoubleArray(bars) { i ->
            val d = density[i] / maxDensity
            if (features != null) {
                val a = i * beatsPerBar * secPerBeat
                val b = (i + 1) * beatsPerBar * secPerBeat
                val rms = features.meanIn(features.rms, a, b).toDouble()
                val low = features.meanIn(features.low, a, b).toDouble()
                0.55 * rms + 0.15 * low + 0.30 * d
            } else d
        }
        // Mediana de 3 compases: quita los picos sueltos pero respeta los saltos bruscos (un drop)
        val smooth = DoubleArray(bars) { i ->
            val w = (max(0, i - 1)..min(bars - 1, i + 1)).map { raw[it] }.sorted()
            w[w.size / 2]
        }

        val active = smooth.filterIndexed { i, _ -> density[i] > 0 || raw[i] > 0.05 }
            .map { it.toFloat() }.toFloatArray()
        // Umbrales dentro del rango de energía de la propia canción (de lo más suave a lo más
        // fuerte), que no dependen de cuánto dure cada parte. En una canción casi plana el rango
        // no dice nada y se reparten por percentiles.
        val lo = AudioAnalyzer.percentileOf(active, 0.10).toDouble()
        val hi = AudioAnalyzer.percentileOf(active, 0.95).toDouble()
        val (midFrom, loudFrom) = if (hi > 0 && (hi - lo) / hi >= FLAT_SONG) {
            (lo + MID_AT * (hi - lo)) to (lo + LOUD_AT * (hi - lo))
        } else {
            AudioAnalyzer.percentileOf(active, 0.40).toDouble() to AudioAnalyzer.percentileOf(active, 0.78).toDouble()
        }

        val levels = IntArray(bars) { i ->
            val e = smooth[i]
            when {
                density[i] == 0.0 && raw[i] < 0.08 -> 0
                e < midFrom -> 1
                e < loudFrom -> 2
                else -> 3
            }
        }
        // Una sección no puede durar menos de 2 compases: se une a la anterior
        mergeShortRuns(levels, minLen = 2)

        val sections = ArrayList<Section>()
        var start = 0
        for (i in 1..bars) {
            if (i == bars || levels[i] != levels[start]) {
                sections += Section(
                    startBeat = (start * beatsPerBar).toDouble(),
                    endBeat = (i * beatsPerBar).toDouble(),
                    level = levels[start],
                    energy = (start until i).sumOf { raw[it] } / (i - start),
                )
                start = i
            }
        }
        mergeSimilar(sections)
        // Para alinear los drops vale más el volumen solo: los redobles y risers de una subida
        // llevan muchos graves y muchas notas, pero el volumen salta de verdad en el drop.
        val loudness = if (features == null) raw else DoubleArray(bars) { i ->
            features.meanIn(features.rms, i * beatsPerBar * secPerBeat, (i + 1) * beatsPerBar * secPerBeat).toDouble()
        }
        alignDrops(sections, raw, loudness)
        return sections
    }

    /**
     * El final de una subida (redobles, risers) suena casi tan fuerte como el drop, así que el
     * subidón suele detectarse uno o dos compases antes. El drop empieza en el primer compás que
     * ya está en la meseta de volumen de la sección; los compases anteriores pasan a la subida.
     */
    private fun alignDrops(sections: MutableList<Section>, raw: DoubleArray, loudness: DoubleArray) {
        for (i in 1 until sections.size) {
            val s = sections[i]
            val prev = sections[i - 1]
            if (s.level != 3 || prev.level !in 1..2) continue
            val first = (s.startBeat / beatsPerBar).roundToInt()
            val last = (s.endBeat / beatsPerBar).roundToInt() - 1
            val plateau = (first..last).map { loudness[it] }.sorted().let { it[it.size / 2] }
            var k = first
            while (k < min(first + MAX_DROP_SHIFT_BARS, last - 1) && loudness[k] < PLATEAU * plateau) k++
            if (k == first) continue
            val cut = (k * beatsPerBar).toDouble()
            fun mean(a: Int, b: Int) = (a until b).sumOf { raw[it] } / max(1, b - a)
            val prevFirst = (prev.startBeat / beatsPerBar).roundToInt()
            sections[i - 1] = prev.copy(endBeat = cut, energy = mean(prevFirst, k))
            sections[i] = s.copy(startBeat = cut, energy = mean(k, last + 1))
        }
    }

    /**
     * Une secciones vecinas con casi la misma energía, para que el ruido del umbral no parta en
     * trozos una parte constante:
     *  - mismo nivel: se unen siempre;
     *  - medio y subidón: queda subidón (una parte fuerte constante es toda subidón);
     *  - tranquilo y medio: gana el nivel que ocupe más tiempo.
     * El silencio no se une con nada.
     */
    private fun mergeSimilar(sections: MutableList<Section>) {
        var i = 0
        while (i < sections.size - 1) {
            val a = sections[i]
            val b = sections[i + 1]
            val la = a.endBeat - a.startBeat
            val lb = b.endBeat - b.startBeat
            val top = max(a.energy, b.energy)
            val similar = top > 0 && abs(a.energy - b.energy) / top < SIMILAR_ENERGY
            val level = when {
                a.level == 0 || b.level == 0 -> null
                a.level == b.level -> a.level
                !similar -> null
                min(a.level, b.level) >= 2 -> 3
                else -> if (la >= lb) a.level else b.level
            }
            if (level != null) {
                sections[i] = Section(a.startBeat, b.endBeat, level, (a.energy * la + b.energy * lb) / (la + lb))
                sections.removeAt(i + 1)
                if (i > 0) i-- // la sección unida puede parecerse ahora a la anterior
            } else {
                i++
            }
        }
    }

    private fun mergeShortRuns(levels: IntArray, minLen: Int) {
        var changed = true
        var guard = 0
        while (changed && guard++ < 10) {
            changed = false
            var i = 0
            while (i < levels.size) {
                var j = i
                while (j < levels.size && levels[j] == levels[i]) j++
                val len = j - i
                if (len < minLen && levels.size > minLen) {
                    val replacement = when {
                        i > 0 -> levels[i - 1]
                        j < levels.size -> levels[j]
                        else -> levels[i]
                    }
                    if (replacement != levels[i]) {
                        for (k in i until j) levels[k] = replacement
                        changed = true
                    }
                }
                i = j
            }
        }
    }

    private fun sectionAt(sections: List<Section>, beat: Double): Section =
        sections.lastOrNull { it.startBeat <= beat + 1e-6 } ?: sections.first()

    // ---------------- Notas y onsets ----------------

    private class NoteGroup(val beat: Double, val colors: Set<Int>)

    private fun groupNotes(notes: List<NoteRef>): List<NoteGroup> {
        val out = ArrayList<NoteGroup>()
        var i = 0
        val sorted = notes.sortedBy { it.beat }
        while (i < sorted.size) {
            val b = sorted[i].beat
            val colors = HashSet<Int>()
            var j = i
            while (j < sorted.size && sorted[j].beat - b < 1.0 / 32) { colors += sorted[j].color; j++ }
            out += NoteGroup(b, colors)
            i = j
        }
        return out
    }

    /** Tiempos (s) de los picos de onset que destacan claramente. */
    private fun strongOnsets(f: AudioFeatures): List<Double> {
        val x = f.onset
        val out = ArrayList<Double>()
        val r = 3
        for (i in r until x.size - r) {
            val v = x[i]
            if (v < 0.6f) continue
            var isPeak = true
            for (k in i - r..i + r) if (x[k] > v) { isPeak = false; break }
            if (isPeak) out += f.timeOf(i)
        }
        return out
    }

    private fun snap(beat: Double, grid: Double) = (beat / grid).roundToInt() * grid

    private fun List<Double>.binarySearchClosest(v: Double): Double? {
        if (isEmpty()) return null
        var idx = binarySearch(v)
        if (idx >= 0) return this[idx]
        idx = -idx - 1
        val a = getOrNull(idx - 1)
        val b = getOrNull(idx)
        return when {
            a == null -> b
            b == null -> a
            v - a < b - v -> a
            else -> b
        }
    }

    // ---------------- Acumulador de eventos ----------------

    private class Builder {
        private val events = LinkedHashMap<Pair<Int, Long>, LightEvent>()
        private val boosts = ArrayList<BoostEvent>()
        /** Instantes en que ya se disparó cada grupo de luces (para respetar la separación mínima). */
        private val fired = HashMap<Int, java.util.TreeSet<Double>>()

        private fun key(beat: Double, type: Int) = type to Math.round(beat * 1000)

        /** Añade un evento; si ya hay otro del mismo tipo en el mismo instante, lo sustituye. */
        fun add(beat: Double, type: Int, value: Int, f: Double = 1.0) {
            val k = key(beat, type)
            events.remove(k)
            events[k] = LightEvent(beat, type, value, f)
        }

        /** Añade solo si este grupo de luces no se ha disparado hace menos de [gap] beats. */
        fun addLimited(beat: Double, type: Int, value: Int, f: Double, gap: Double) {
            val set = fired.getOrPut(type) { java.util.TreeSet() }
            val before = set.floor(beat)
            val after = set.ceiling(beat)
            if (before != null && beat - before < gap - 1e-6) return
            if (after != null && after - beat < gap - 1e-6) return
            set += beat
            add(beat, type, value, f)
        }

        fun spin(beat: Double, gap: Double) = addLimited(beat, EventType.RING_SPIN, 0, 1.0, gap)

        fun boost(beat: Double, on: Boolean) {
            boosts.removeAll { abs(it.beat - beat) < 1e-3 }
            boosts += BoostEvent(beat, on)
        }

        fun build(maxBeat: Double): LightShow = LightShow(
            events.values.filter { it.beat >= 0 && it.beat <= maxBeat + 1e-6 }
                .sortedWith(compareBy({ it.beat }, { it.type })),
            boosts.sortedBy { it.beat },
        )
    }

    companion object {
        /** Velocidad de los láseres giratorios según el nivel de la sección. */
        private val LASER_SPEED = intArrayOf(0, 2, 4, 7)

        /** Diferencia relativa de energía por debajo de la cual dos secciones vecinas se unen. */
        private const val SIMILAR_ENERGY = 0.15

        /** Cuánto tiene que subir la energía para que haya subida y drop. */
        private const val MIN_DROP_RISE = 1.2

        /** Dónde empiezan «medio» y «subidón» dentro del rango de energía de la canción (0..1). */
        private const val MID_AT = 0.30
        private const val LOUD_AT = 0.70

        /** Si lo más suave y lo más fuerte se diferencian menos que esto (relativo), la canción es plana. */
        private const val FLAT_SONG = 0.25

        /** Un compás está en la meseta del subidón si tiene al menos esta fracción de su energía típica. */
        private const val PLATEAU = 0.9

        /** Cuántos compases como mucho se retrasa el inicio de un subidón. */
        private const val MAX_DROP_SHIFT_BARS = 4

        /** Orden en que recorre las luces el patrón de persecución. */
        private val CHASE_LANES = listOf(
            EventType.BACK_LASERS, EventType.RING_LIGHTS, EventType.CENTER_LIGHTS, EventType.RING_LIGHTS,
        )
    }
}
