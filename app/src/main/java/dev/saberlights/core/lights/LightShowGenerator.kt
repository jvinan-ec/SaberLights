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

/** Tramo de la canción con un nivel de energía: 0 silencio, 1 tranquilo, 2 medio, 3 subidón. */
data class Section(val startBeat: Double, val endBeat: Double, val level: Int)

/**
 * Genera un show de luces clásico a partir de las notas del mapa y de la energía del audio.
 *
 * Idea:
 *  1. Divide la canción en secciones por energía (compases de 4 beats).
 *  2. Cada sección fija una "base": qué luces están encendidas, colores y velocidad de láseres.
 *  3. Encima, cada nota hace destellar los láseres de su lado (rojo izquierda, azul derecha),
 *     y los golpes fuertes del audio disparan el fondo, el centro y los giros de anillos.
 */
class LightShowGenerator(private val options: LightOptions = LightOptions()) {

    private val beatsPerBar = 4

    fun generate(
        notes: List<NoteRef>,
        bpm: Double,
        features: AudioFeatures?,
        songDurationSec: Double? = null,
    ): LightShow {
        require(bpm > 0) { "BPM no válido" }
        val rng = Random(options.seed)
        val lastNoteBeat = notes.maxOfOrNull { it.beat } ?: 0.0
        val durationSec = songDurationSec ?: features?.durationSec
        val totalBeats = max(
            lastNoteBeat + beatsPerBar,
            if (durationSec != null) durationSec * bpm / 60.0 else 0.0,
        )

        val sections = computeSections(notes, bpm, features, totalBeats)
        val out = Builder()

        // --- Base de cada sección ---
        var boostOn = false
        sections.forEachIndexed { idx, s ->
            val primary = if (idx % 2 == 0) LightColor.BLUE else LightColor.RED
            val accent = primary.other()
            val b = s.startBeat
            val prevLevel = if (idx > 0) sections[idx - 1].level else -1

            when (s.level) {
                0 -> EventType.LIGHT_LANES.forEach { out.add(b, it, LightValue.OFF) }
                1 -> {
                    out.add(b, EventType.RING_LIGHTS, LightValue.on(primary), 0.6)
                    out.add(b, EventType.BACK_LASERS, LightValue.on(primary), 0.4)
                    out.add(b, EventType.CENTER_LIGHTS, LightValue.OFF)
                    out.add(b, EventType.LEFT_LASERS, LightValue.OFF)
                    out.add(b, EventType.RIGHT_LASERS, LightValue.OFF)
                }
                2 -> {
                    out.add(b, EventType.RING_LIGHTS, LightValue.on(primary), 0.8)
                    out.add(b, EventType.BACK_LASERS, LightValue.on(accent), 0.7)
                    out.add(b, EventType.CENTER_LIGHTS, LightValue.on(primary), 0.6)
                }
                3 -> {
                    out.add(b, EventType.RING_LIGHTS, LightValue.on(primary), 1.0)
                    out.add(b, EventType.BACK_LASERS, LightValue.flash(accent), 1.0)
                    out.add(b, EventType.CENTER_LIGHTS, LightValue.flash(accent), 1.0)
                }
            }

            if (s.level > 0) {
                val speed = LASER_SPEED[s.level] + rng.nextInt(-1, 2)
                out.add(b, EventType.LEFT_LASER_SPEED, speed.coerceAtLeast(0))
                out.add(b, EventType.RIGHT_LASER_SPEED, (speed + rng.nextInt(0, 2)).coerceAtLeast(0))
            }
            if (s.level != prevLevel && s.level > 0) out.add(b, EventType.RING_ZOOM, 0)

            val wantBoost = options.intensity.useBoost && s.level == 3
            if (wantBoost != boostOn) {
                out.boost(b, wantBoost)
                boostOn = wantBoost
            }

            // Movimiento en cada compás dentro de las secciones con energía
            if (s.level >= 2) {
                var bar = ceil(s.startBeat / beatsPerBar) * beatsPerBar
                var barIdx = 0
                while (bar < s.endBeat - 1e-6) {
                    if (bar > s.startBeat + 1e-6) {
                        if (s.level == 3) {
                            val c = if (barIdx % 2 == 0) accent else primary
                            out.add(bar, EventType.RING_LIGHTS, LightValue.on(c), 1.0)
                        }
                        out.spin(bar, options.intensity.spinGapBeats)
                    }
                    bar += beatsPerBar
                    barIdx++
                }
            }
        }

        // --- Destellos con las notas ---
        val groups = groupNotes(notes)
        for (g in groups) {
            val s = sectionAt(sections, g.beat)
            val level = max(1, s.level)
            val gap = if (level == 1) max(1.0, options.intensity.minGapBeats) else options.intensity.minGapBeats
            val bright = (if (level == 1) 0.7 else 1.0) * options.intensity.brightness

            for (color in g.colors) {
                val lane = if (color == 0) EventType.LEFT_LASERS else EventType.RIGHT_LASERS
                var c = if (color == 0) LightColor.RED else LightColor.BLUE
                if (level == 3 && rng.nextDouble() < 0.2) c = c.other()
                val value = if (level >= options.intensity.laserFlashFromLevel) LightValue.flash(c) else LightValue.fade(c)
                out.addLimited(g.beat, lane, value, bright, gap)
            }
            if (options.intensity.centerOnNotes && level == 3) {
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
                if (beat > lastNoteBeat + 1) continue
                val s = sectionAt(sections, beat)
                if (s.level < 2) continue
                val nearNote = noteBeats.binarySearchClosest(beat)?.let { abs(it - beat) < 0.125 } ?: false
                val lane = if (nearNote) EventType.CENTER_LIGHTS else EventType.BACK_LASERS
                val c = if (rng.nextBoolean()) LightColor.RED else LightColor.BLUE
                out.addLimited(beat, lane, LightValue.flash(c), 1.0, max(options.intensity.minGapBeats, 0.5))
                if (s.level == 3) out.spin(beat, options.intensity.spinGapBeats)
            }
        }

        // --- Final: fundido y apagado ---
        val fadeAt = snap(min(lastNoteBeat + 2.0, totalBeats), 1.0)
        val offAt = fadeAt + 4.0
        EventType.LIGHT_LANES.forEach { out.add(fadeAt, it, LightValue.fade(LightColor.BLUE), 0.6) }
        EventType.LIGHT_LANES.forEach { out.add(offAt, it, LightValue.OFF) }
        if (boostOn) out.boost(fadeAt, false)

        return out.build(maxBeat = offAt)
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
        // Suavizado (±1 compás) para no cambiar de sección cada compás
        val smooth = DoubleArray(bars) { i ->
            var s = 0.0; var w = 0.0
            for (j in max(0, i - 1)..min(bars - 1, i + 1)) {
                val k = if (j == i) 2.0 else 1.0
                s += raw[j] * k; w += k
            }
            s / w
        }

        val active = smooth.filterIndexed { i, _ -> density[i] > 0 || raw[i] > 0.05 }
            .map { it.toFloat() }.toFloatArray()
        val p40 = AudioAnalyzer.percentileOf(active, 0.40)
        val p78 = AudioAnalyzer.percentileOf(active, 0.78)

        val levels = IntArray(bars) { i ->
            val e = smooth[i]
            when {
                density[i] == 0.0 && raw[i] < 0.08 -> 0
                e < p40 -> 1
                e < p78 -> 2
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
                )
                start = i
            }
        }
        return sections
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
    }
}
