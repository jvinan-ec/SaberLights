package dev.saberlights.core.mapping

import dev.saberlights.core.audio.AudioFeatures
import java.util.TreeSet
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.random.Random

/** Direcciones de corte de Beat Saber. */
object Cut {
    const val UP = 0
    const val DOWN = 1
    const val LEFT = 2
    const val RIGHT = 3
    const val UP_LEFT = 4
    const val UP_RIGHT = 5
    const val DOWN_LEFT = 6
    const val DOWN_RIGHT = 7
    /** Nota de punto: se puede cortar en cualquier dirección. */
    const val ANY = 8

    fun isAny(d: Int) = d == ANY

    val ALL = intArrayOf(UP, DOWN, LEFT, RIGHT, UP_LEFT, UP_RIGHT, DOWN_LEFT, DOWN_RIGHT)

    fun isDiagonal(d: Int) = d in 4..7
    fun isHorizontal(d: Int) = d == LEFT || d == RIGHT
    fun isPure(d: Int) = d == UP || d == DOWN

    /**
     * Golpe "de derecha" (forehand) para esa mano: hacia abajo, o hacia dentro en horizontal
     * (la mano roja hacia la derecha, la azul hacia la izquierda). El resto es revés (backhand).
     * Cada mano alterna forehand y revés: eso es el "flow".
     */
    fun isForehand(color: Int, d: Int): Boolean = when (d) {
        DOWN, DOWN_LEFT, DOWN_RIGHT -> true
        LEFT -> color == 1
        RIGHT -> color == 0
        else -> false
    }

    /** Ángulo en grados (0 = derecha, 90 = arriba). */
    fun angle(d: Int) = when (d) {
        RIGHT -> 0.0; UP_RIGHT -> 45.0; UP -> 90.0; UP_LEFT -> 135.0
        LEFT -> 180.0; DOWN_LEFT -> 225.0; DOWN -> 270.0; else -> 315.0
    }

    fun angleDiff(a: Double, b: Double): Double {
        val d = abs(a - b) % 360.0
        return min(d, 360.0 - d)
    }

    /** Vector de la estocada en la rejilla (x a la derecha, y hacia arriba). */
    fun dx(d: Int) = when (d) { LEFT, UP_LEFT, DOWN_LEFT -> -1; RIGHT, UP_RIGHT, DOWN_RIGHT -> 1; else -> 0 }
    fun dy(d: Int) = when (d) { UP, UP_LEFT, UP_RIGHT -> 1; DOWN, DOWN_LEFT, DOWN_RIGHT -> -1; else -> 0 }

    /** Espejo izquierda-derecha (para dobles simétricos). */
    fun mirror(d: Int) = when (d) {
        LEFT -> RIGHT; RIGHT -> LEFT
        UP_LEFT -> UP_RIGHT; UP_RIGHT -> UP_LEFT
        DOWN_LEFT -> DOWN_RIGHT; DOWN_RIGHT -> DOWN_LEFT
        else -> d
    }

    /** Hacia dentro (hacia la otra mano): se evita en los dobles para que los sables no choquen. */
    fun isInward(color: Int, d: Int) = if (color == 0) dx(d) > 0 else dx(d) < 0
}

/** Nota de color: color 0 = roja (mano izquierda), 1 = azul (mano derecha). */
data class ColorNote(val beat: Double, val x: Int, val y: Int, val color: Int, val dir: Int)

enum class MapDifficulty(
    val label: String,
    /** Nombre que usa el juego. */
    val key: String,
    val rank: Int,
    val njs: Double,
    /** Notas por segundo objetivo en las partes con energía media. */
    val nps: Double,
    /** Separación mínima entre dos notas cualesquiera (s). */
    val minGapSec: Double,
    /** Separación mínima entre dos cortes de la misma mano (s). */
    val handGapSec: Double,
    /** Subdivisiones del beat que se pueden usar. */
    val sub: Int,
    /** Parte de los golpes más fuertes que se convierten en dobles. */
    val doubleShare: Double,
    /** Peso de las diagonales frente a los cortes rectos. */
    val diagonalProb: Double,
    /** Peso de los cortes laterales. */
    val horizontalProb: Double,
    /** Parte de las notas simples que se convierten en torres de dos notas. */
    val stackShare: Double,
    /** Hueco máximo sin notas en una parte con música (s). */
    val maxEmptySec: Double,
    /** Tras esta pausa (s), la mano vuelve a cortar hacia abajo. */
    val restSec: Double,
) {
    EASY("Fácil", "Easy", 1, 10.0, 0.9, 0.85, 1.4, 1, 0.0, 0.0, 0.0, 0.0, 3.5, 2.0),
    NORMAL("Normal", "Normal", 3, 10.0, 1.6, 0.45, 0.8, 2, 0.0, 0.12, 0.0, 0.0, 2.8, 1.6),
    HARD("Difícil", "Hard", 5, 12.0, 2.4, 0.34, 0.42, 2, 0.07, 0.30, 0.14, 0.0, 2.2, 1.3),
    EXPERT("Experto", "Expert", 7, 16.0, 3.4, 0.22, 0.36, 4, 0.10, 0.38, 0.18, 0.05, 1.8, 1.1),
    EXPERT_PLUS("Experto+", "ExpertPlus", 9, 18.0, 4.6, 0.15, 0.26, 4, 0.14, 0.42, 0.20, 0.08, 1.5, 1.0);

    val fileName: String get() = "${key}Standard.dat"
    /** Archivo de la misma dificultad en el modo de un solo sable. */
    val oneSaberFileName: String get() = "${key}OneSaber.dat"
}

/**
 * Genera notas a partir del audio. La rejilla debe estar alineada: el beat k suena en k * 60 / bpm.
 */
class NoteGenerator(
    private val seed: Long = 11L,
    /** Estilo de baile: cambia densidad, cortes, posiciones, dobles y torres. */
    private val danceStyle: DanceStyle = DanceStyle.NONE,
    /** Cuántas notas de punto (cualquier dirección) se mezclan. */
    private val dotAmount: ExtraAmount = ExtraAmount.NORMAL,
    /**
     * Un solo sable (OneSaber): notas de un solo color (azul, mano derecha)
     * por toda la rejilla, flujo de una mano, sin dobles ni torres y algo
     * menos de densidad que con dos sables.
     */
    private val oneSaber: Boolean = false,
    /** A qué ritmo salen los cubitos: golpes fuertes, voz o batería. */
    private val rhythmSource: RhythmSource = RhythmSource.HITS,
    /**
     * Frases cantadas (inicio, fin en segundos ya alineados con el audio)
     * para la puerta de voz: fuera de frase, la voz casi no pone cubitos.
     * Vacío = sin puerta (no hay letra aplicada).
     */
    private val lyricPhrases: List<Pair<Double, Double>> = emptyList(),
) {
    private val dance = DanceParams.of(danceStyle)

    internal class Candidate(
        val beat: Double,
        val time: Double,
        val weight: Double,
        /** Subida melódica alrededor del corte (-1 baja, +1 sube); 0 sin dato. */
        val rise: Double = 0.0,
    )

    fun generate(features: AudioFeatures, bpm: Double, d: MapDifficulty): List<ColorNote> {
        val times = pickTimes(features, bpm, d)
        return assignNotes(times, d, bpm, features)
    }

    // ------------------------------------------------------------------
    // 1. Cuándo poner notas
    // ------------------------------------------------------------------

    /** Energía suavizada (0-1) alrededor de un instante. */
    private fun energy(f: AudioFeatures, t: Double, radius: Double) = f.meanIn(f.rms, t - radius, t + radius).toDouble()

    private fun isSilent(f: AudioFeatures, t: Double) = energy(f, t, 0.4) < 0.06

    internal fun pickTimes(f: AudioFeatures, bpm: Double, d: MapDifficulty): List<Candidate> {
        if (rhythmSource != RhythmSource.HITS) {
            val curve = if (rhythmSource == RhythmSource.VOICE) f.voice else f.drums
            // Sin curva del instrumento (audio mono sin estéreo, mapas
            // antiguos) se cae al ritmo de siempre en vez de fallar.
            if (curve.isNotEmpty() && curve.max() >= 0.08f) {
                return pickInstrumentTimes(f, bpm, d, curve)
            }
        }
        val period = 60.0 / bpm
        val step = period / d.sub

        // Zona jugable: desde que empieza a sonar (mín. 1.5 s) hasta poco antes de acabar
        var start = 1.5
        while (start < f.durationSec && isSilent(f, start)) start += 0.1
        var end = f.durationSec - 0.5
        while (end > start && isSilent(f, end)) end -= 0.1
        if (end - start < 2.0) return emptyList()

        val cands = ArrayList<Candidate>()
        var activeSec = 0.0
        var k = ceil(start / step).toLong()
        while (k * step <= end) {
            val t = k * step
            if (!isSilent(f, t)) {
                activeSec += step
                val beat = k.toDouble() / d.sub
                // Oído por bandas: el golpe total manda, pero una nota de la
                // melodía o la voz (banda media, normalizada por su cuenta)
                // también es momento de corte aunque no haya golpe fuerte.
                val hit = f.maxIn(f.onset, t - 0.035, t + 0.035).toDouble()
                val melodic = f.maxIn(f.mid, t - 0.035, t + 0.035).toDouble()
                val bright = f.maxIn(f.high, t - 0.035, t + 0.035).toDouble()
                val strength = min(1.15, max(hit, 0.82 * melodic) + 0.18 * min(hit, melodic) + 0.08 * bright)
                val e = energy(f, t, 1.5)
                // Energía de la sección (ventana ancha): el estribillo aprieta
                // y la parte suave respira, sin apagarla del todo.
                val section = energy(f, t, 3.0)
                val onBeat = k % d.sub == 0L
                val halfBeat = d.sub >= 2 && (k * 2) % d.sub == 0L
                // Acentos: el primer tiempo del compás manda; la síncopa
                // (cuarto de beat) solo entra si la música la marca de verdad.
                val beatInBar = ((beat % 4.0) + 4.0) % 4.0
                val accent = when {
                    beatInBar < 1e-6 -> 1.20
                    abs(beatInBar - 2.0) < 1e-6 -> 1.10
                    onBeat -> 1.0
                    halfBeat -> 0.92
                    strength >= 0.45 -> 0.95
                    else -> 0.50
                }
                val bonus = when { onBeat -> 0.12; halfBeat -> 0.04; else -> 0.0 }
                // Frases: entrada tras pausa o subida clara de energía en un
                // tiempo fuerte = principio de frase, corte con sentido.
                var phraseBonus = 0.0
                if (onBeat) {
                    val before = energy(f, t - 1.1, 0.55)
                    val after = energy(f, t + 0.55, 0.55)
                    val lift = after - before
                    if (lift > 0.14) phraseBonus += (lift - 0.14) * 0.55
                    if (before < 0.07 && e > 0.14) phraseBonus += 0.16
                    phraseBonus *= 0.4 + 0.6 * e
                }
                val rise = if (f.centroid.isEmpty()) 0.0 else
                    ((f.valueAt(f.centroid, t + 0.18) - f.valueAt(f.centroid, t - 0.18)).toDouble() * 4.0)
                        .coerceIn(-1.0, 1.0)
                cands += Candidate(
                    beat, t,
                    strength * (0.30 + 0.70 * section) * accent + bonus * e * min(1.0, strength * 2.5) + phraseBonus,
                    rise,
                )
            }
            k++
        }
        if (cands.isEmpty()) return emptyList()

        // Número de notas según la energía media de la canción
        val meanEnergy = cands.sumOf { energy(f, it.time, 1.5) } / cands.size
        // Con un solo sable, una mano no sigue el ritmo de dos: menos notas
        // y separación mínima de una mano entre cortes seguidos.
        val densityFactor = if (oneSaber) 0.78 else 1.0
        val noteGap = if (oneSaber) d.handGapSec else d.minGapSec
        val target = (d.nps * dance.density * densityFactor * activeSec * (0.6 + 0.8 * meanEnergy)).toInt().coerceAtLeast(4)

        val chosenTimes = TreeSet<Double>()
        val chosen = ArrayList<Candidate>()
        fun fits(t: Double, gap: Double): Boolean {
            val a = chosenTimes.floor(t)
            val b = chosenTimes.ceiling(t)
            return (a == null || t - a >= gap - 1e-6) && (b == null || b - t >= gap - 1e-6)
        }
        val byWeight = cands.sortedWith(compareByDescending<Candidate> { it.weight }.thenBy { it.time })
        val windowBeats = 16.0
        val windowTaken = HashMap<Int, Int>()
        fun take(c: Candidate): Boolean {
            if (chosen.size >= target || c.weight < 0.05 || c.time in chosenTimes) return false
            if (!fits(c.time, noteGap)) return false
            chosenTimes += c.time; chosen += c
            val w = (c.beat / windowBeats).toInt()
            windowTaken[w] = (windowTaken[w] ?: 0) + 1
            return true
        }
        // Reparto por frases de 4 compases: cada ventana recibe notas según
        // su energía, así la densidad respira en lo suave y aprieta en el
        // estribillo en vez de gastar todo el cupo en la parte fuerte.
        val windows = cands.groupBy { (it.beat / windowBeats).toInt() }
        val windowShare = windows.mapValues { (_, cs) ->
            val e = cs.sumOf { energy(f, it.time, 3.0) } / cs.size
            cs.size * (0.15 + 0.85 * e)
        }
        val totalShare = windowShare.values.sum()
        val windowQuota = if (totalShare > 0) windows.keys.associateWith {
            (target * windowShare.getValue(it) / totalShare).toInt()
        } else emptyMap()
        for ((w, cs) in windows) {
            val quota = windowQuota[w] ?: 0
            var taken = 0
            for (c in cs.sortedWith(compareByDescending<Candidate> { it.weight }.thenBy { it.time })) {
                if (taken >= quota) break
                if (take(c)) taken++
            }
        }
        // El cupo que sobre va a los momentos más fuertes que queden, pero
        // sin rellenar una ventana suave por encima de su cuota: si no, el
        // reparto por energía se deshace y todo vuelve a sonar igual de denso.
        for (c in byWeight) {
            if (chosen.size >= target) break
            if (c.weight < 0.05) break
            val w = (c.beat / windowBeats).toInt()
            val quota = windowQuota[w] ?: Int.MAX_VALUE
            if ((windowTaken[w] ?: 0) >= quota + 1) continue
            take(c)
        }

        // Relleno: no dejar huecos largos mientras suena música
        val byBeat = cands.associateBy { it.beat }
        val fillStepBeats = max(1.0, floor(1.0 / d.nps / period)).coerceAtMost(4.0)
        val sorted = chosen.sortedBy { it.time }
        val bounds = listOf(start - 0.01) + sorted.map { it.time } + listOf(end + 0.01)
        for (i in 0 until bounds.size - 1) {
            val a = bounds[i]; val b = bounds[i + 1]
            if (b - a <= d.maxEmptySec) continue
            var beat = ceil(a / period) + fillStepBeats.coerceAtMost(1.0)
            while (beat * period < b - noteGap) {
                val t = beat * period
                val c = byBeat[beat]
                // Rellenar solo donde la música marca algo: nada de notas
                // inventadas en un colchón suave o un silencio con eco.
                if (c != null && c.weight >= 0.12 && fits(t, max(noteGap, 0.5))) { chosenTimes += t; chosen += c }
                beat += fillStepBeats
            }
        }
        return chosen.sortedBy { it.time }
    }


    /**
     * Ritmo de voz o batería: los cubitos caen en los picos reales del
     * instrumento, sin cuantizar a la rejilla del tempo ni rellenar
     * huecos (cuantizar y rellenar fue lo que igualó la primera prueba
     * por bandas, rechazada en Quest). La voz respira entre frases y la
     * batería no para: ese contraste es lo que se nota al jugar.
     */
    private fun pickInstrumentTimes(
        f: AudioFeatures, bpm: Double, d: MapDifficulty, curve: FloatArray,
    ): List<Candidate> {
        val period = 60.0 / bpm
        var start = 1.5
        while (start < f.durationSec && isSilent(f, start)) start += 0.1
        var end = f.durationSec - 0.5
        while (end > start && isSilent(f, end)) end -= 0.1
        if (end - start < 2.0) return emptyList()

        // Densidad calibrada con la prueba Demucs de 1 minuto que Jony
        // validó (voz 38/55/75/95/118 y batería 52/72/96/122/150 notas
        // por dificultad): menos notas que con golpes fuertes, porque
        // un solo instrumento marca menos momentos que toda la mezcla.
        val densityFactor = when (rhythmSource) {
            RhythmSource.VOICE -> doubleArrayOf(0.70, 0.57, 0.52, 0.47, 0.43)
            RhythmSource.DRUMS -> doubleArrayOf(0.96, 0.75, 0.67, 0.60, 0.54)
            RhythmSource.HITS -> doubleArrayOf(1.0, 1.0, 1.0, 1.0, 1.0)
        }[d.ordinal]
        val oneSaberFactor = if (oneSaber) 0.78 else 1.0
        val noteGap = if (oneSaber) d.handGapSec else d.minGapSec

        // Picos locales de la curva del instrumento.
        val cands = ArrayList<Candidate>()
        var activeSec = 0.0
        val firstFrame = f.frameAt(start)
        val lastFrame = min(f.frameAt(end), curve.size - 1)
        for (i in firstFrame..lastFrame) {
            val t = f.timeOf(i)
            if (!isSilent(f, t)) activeSec += f.frameSec
            val v = curve[i].toDouble()
            if (v < 0.08) continue
            var isPeak = true
            for (j in max(0, i - 2)..min(curve.size - 1, i + 2)) {
                if (j != i && curve[j] > curve[i]) { isPeak = false; break }
            }
            if (!isPeak || isSilent(f, t)) continue
            var weight = v
            if (rhythmSource == RhythmSource.VOICE && lyricPhrases.isNotEmpty()) {
                // Puerta por frases de la letra sincronizada: fuera de
                // frase casi no hay voz que seguir.
                val singing = lyricPhrases.any { (a, b) -> t >= a - 0.1 && t <= b }
                if (!singing) weight *= 0.15
            }
            val rise = if (f.centroid.isEmpty()) 0.0 else
                ((f.valueAt(f.centroid, t + 0.18) - f.valueAt(f.centroid, t - 0.18)).toDouble() * 4.0)
                    .coerceIn(-1.0, 1.0)
            cands += Candidate(t / period, t, weight, rise)
        }
        if (cands.isEmpty()) return emptyList()

        val meanEnergy = cands.sumOf { energy(f, it.time, 1.5) } / cands.size
        val target = (d.nps * dance.density * densityFactor * oneSaberFactor *
            activeSec * (0.6 + 0.8 * meanEnergy)).toInt().coerceAtLeast(4)

        // Reparto por ventanas de 16 beats según la masa de picos de cada
        // ventana: el estribillo recibe más que la intro sin gastar todo
        // el cupo en la parte fuerte.
        val windowBeats = 16.0
        val windows = cands.groupBy { (it.beat / windowBeats).toInt() }
        val windowShare = windows.mapValues { (_, cs) -> cs.sumOf { it.weight } }
        val totalShare = windowShare.values.sum()
        val chosenTimes = TreeSet<Double>()
        val chosen = ArrayList<Candidate>()
        fun fits(t: Double): Boolean {
            val a = chosenTimes.floor(t)
            val b = chosenTimes.ceiling(t)
            return (a == null || t - a >= noteGap - 1e-6) && (b == null || b - t >= noteGap - 1e-6)
        }
        fun take(c: Candidate): Boolean {
            if (chosen.size >= target || c.time in chosenTimes || !fits(c.time)) return false
            chosenTimes += c.time; chosen += c
            return true
        }
        if (totalShare > 0) {
            for ((w, cs) in windows) {
                val quota = (target * windowShare.getValue(w) / totalShare).toInt()
                var taken = 0
                for (c in cs.sortedWith(compareByDescending<Candidate> { it.weight }.thenBy { it.time })) {
                    if (taken >= quota) break
                    if (take(c)) taken++
                }
            }
        }
        // El cupo que sobre, a los picos más fuertes que queden.
        for (c in cands.sortedWith(compareByDescending<Candidate> { it.weight }.thenBy { it.time })) {
            if (chosen.size >= target) break
            take(c)
        }
        return chosen.sortedBy { it.time }
    }

    // ------------------------------------------------------------------
    // 2. Estilo de cada frase (8 compases)
    // ------------------------------------------------------------------

    /** Cómo se mapea una frase: pesos que cambian el tipo de cortes y la zona de la rejilla. */
    internal enum class Style(
        val label: String,
        val pure: Double,
        val diagonal: Double,
        val horizontal: Double,
        /** >1 favorece columnas exteriores, <1 las interiores. */
        val outer: Double,
        /** >1 favorece fila de arriba, <1 la de abajo. */
        val top: Double,
        val doubles: Double,
        val stacks: Double,
    ) {
        CENTRO("centro", 1.6, 0.6, 0.3, 0.6, 0.7, 0.6, 0.5),
        AMPLIO("amplio", 0.8, 1.3, 1.2, 1.8, 1.0, 0.8, 1.0),
        VERTICAL("vertical", 1.8, 0.5, 0.2, 1.0, 1.6, 1.0, 1.6),
        DIAGONAL("diagonal", 0.6, 2.2, 0.5, 1.2, 1.1, 1.0, 0.6),
        LATERAL("lateral", 0.7, 1.0, 2.4, 1.5, 0.9, 0.8, 0.8),
        SALTOS("saltos", 1.2, 1.2, 0.6, 1.2, 1.2, 2.6, 1.2);
    }

    private class Phrase(val startBeat: Double, val style: Style)

    /**
     * Divide la canción en frases de 8 compases y les asigna estilo según la energía.
     * Si una frase tiene el mismo patrón rítmico que otra anterior (un estribillo que se repite),
     * hereda su estilo: así las partes repetidas se reconocen al jugar.
     */
    private fun phrases(times: List<Candidate>, f: AudioFeatures?, bpm: Double, rng: Random): List<Phrase> {
        val phraseBeats = 32.0
        val last = times.lastOrNull()?.beat ?: return emptyList()
        val count = (last / phraseBeats).toInt() + 1
        val period = 60.0 / bpm

        val energy = DoubleArray(count) { i ->
            if (f == null) 0.5 else f.meanIn(f.rms, i * phraseBeats * period, (i + 1) * phraseBeats * period).toDouble()
        }
        val sorted = energy.sorted()
        val lowCut = sorted[(sorted.size - 1) / 3]
        val highCut = sorted[(2 * (sorted.size - 1)) / 3]

        // Huella rítmica: dónde caen las notas dentro de la frase (en medios beats)
        val prints = Array(count) { DoubleArray(64) }
        for (c in times) {
            val i = (c.beat / phraseBeats).toInt().coerceIn(0, count - 1)
            val slot = ((c.beat - i * phraseBeats) * 2).toInt().coerceIn(0, 63)
            prints[i][slot] += 1.0
        }

        val out = ArrayList<Phrase>()
        var prev: Style? = null
        for (i in 0 until count) {
            val twin = (0 until i).firstOrNull { j ->
                energy[j] > 0 && abs(energy[j] - energy[i]) < 0.15 && cosine(prints[i], prints[j]) > 0.85
            }
            val style = if (twin != null && out[twin].style != prev) {
                out[twin].style
            } else {
                val basePool = when {
                    energy[i] <= lowCut -> listOf(Style.CENTRO, Style.AMPLIO, Style.VERTICAL)
                    energy[i] >= highCut -> listOf(Style.SALTOS, Style.DIAGONAL, Style.LATERAL, Style.VERTICAL)
                    else -> listOf(Style.VERTICAL, Style.DIAGONAL, Style.LATERAL, Style.AMPLIO)
                }
                // El estilo de baile inclina las frases: Latino pide laterales,
                // Fluido amplias/diagonales, Boxeo centro/vertical y Agresivo saltos.
                val dancePool = when (danceStyle) {
                    DanceStyle.LATIN -> listOf(Style.LATERAL, Style.LATERAL, Style.AMPLIO)
                    DanceStyle.FLUID -> listOf(Style.AMPLIO, Style.DIAGONAL, Style.CENTRO)
                    DanceStyle.BOXING -> listOf(Style.CENTRO, Style.VERTICAL, Style.CENTRO)
                    DanceStyle.AGGRESSIVE -> listOf(Style.SALTOS, Style.VERTICAL, Style.DIAGONAL)
                    DanceStyle.NONE -> emptyList()
                }
                val pool = (basePool + dancePool).filter { it != prev }
                pool[rng.nextInt(pool.size)]
            }
            out += Phrase(i * phraseBeats, style)
            prev = style
        }
        return out
    }

    private fun cosine(a: DoubleArray, b: DoubleArray): Double {
        var ab = 0.0; var aa = 0.0; var bb = 0.0
        for (k in a.indices) { ab += a[k] * b[k]; aa += a[k] * a[k]; bb += b[k] * b[k] }
        return if (aa == 0.0 || bb == 0.0) 0.0 else ab / sqrt(aa * bb)
    }

    // ------------------------------------------------------------------
    // 3. Qué nota poner (manos, flow y posiciones)
    // ------------------------------------------------------------------

    private class Hand(val color: Int, private val fullGrid: Boolean = false) {
        var lastDir: Int? = null
        var lastTime = Double.NEGATIVE_INFINITY
        var lastX = -1
        var lastY = -1
        /** Dónde ha quedado la mano tras el último corte (en coordenadas de la rejilla). */
        var endX = if (color == 0) 1.0 else 2.0
        var endY = 0.0

        fun rested(t: Double, rest: Double) = lastDir == null || t - lastTime >= rest - 1e-6

        /** true = toca forehand (abajo / hacia dentro). Tras una pausa, siempre forehand. */
        fun nextForehand(t: Double, rest: Double): Boolean =
            if (rested(t, rest)) true else !Cut.isForehand(color, lastDir!!)

        fun minX() = if (fullGrid || color == 0) 0 else 2
        fun maxX() = if (fullGrid || color == 1) 3 else 1

        fun swing(dir: Int, x: Int, y: Int, t: Double) {
            lastDir = dir; lastTime = t; lastX = x; lastY = y
            endX = (x + Cut.dx(dir)).toDouble().coerceIn(minX().toDouble(), maxX().toDouble())
            endY = (y + Cut.dy(dir)).toDouble().coerceIn(0.0, 2.0)
        }
    }

    /** Celdas válidas: la fila del medio solo en columnas exteriores (no tapar la vista). */
    private fun allowedCell(x: Int, y: Int) = !(y == 1 && (x == 1 || x == 2))

    /** Peso de una dirección para una mano: tipo de corte (dificultad × estilo) y continuidad del gesto. */
    private fun dirWeight(d: MapDifficulty, style: Style, hand: Hand, dir: Int, t: Double): Double {
        if (Cut.isForehand(hand.color, dir) != hand.nextForehand(t, d.restSec)) return 0.0
        val typeW = when {
            Cut.isPure(dir) -> max(0.05, 1.0 - d.diagonalProb - d.horizontalProb) * style.pure * dance.pure
            Cut.isDiagonal(dir) -> d.diagonalProb / 2 * style.diagonal * dance.diagonal
            else -> d.horizontalProb * style.horizontal * dance.horizontal
        }
        if (typeW <= 0) return 0.0
        val last = hand.lastDir
        val flowW = if (last == null || hand.rested(t, d.restSec)) {
            // Tras una pausa se entra con un corte hacia abajo
            when (dir) { Cut.DOWN -> 1.0; Cut.DOWN_LEFT, Cut.DOWN_RIGHT -> 0.4; else -> 0.0 }
        } else {
            // Lo natural es volver por el camino contrario; desviarse 45° está bien, 90° solo en Experto+
            when (Cut.angleDiff(Cut.angle(dir), Cut.angle(last) + 180.0)) {
                in 0.0..1.0 -> 1.0
                in 44.0..46.0 -> 0.6
                in 89.0..91.0 -> if (d == MapDifficulty.EXPERT_PLUS) 0.1 else 0.0
                else -> 0.0
            }
        }
        return typeW * flowW
    }

    /** Peso de una celda para un corte: cerca de donde quedó la mano, estilo de la frase y que el gesto quepa. */
    private fun cellWeight(style: Style, hand: Hand, dir: Int, x: Int, y: Int, beat: Double = 0.0, rise: Double = 0.0): Double {
        if (x < hand.minX() || x > hand.maxX() || !allowedCell(x, y)) return 0.0
        val outerCol = x == 0 || x == 3
        var w = if (outerCol) style.outer * dance.outer else 1.0
        w *= when (y) { 2 -> 0.55 * style.top * dance.top; 1 -> 0.6; else -> 1.0 / (style.top * dance.top) }
        // La mano sigue a la melodía: si la línea sube, el corte tiende a
        // la fila de arriba; si baja, a la de abajo. Suave, sin romper flow.
        if (rise != 0.0) w *= exp(rise * (y - 1) * 2.6)
        if (dance.sideSteps) {
            // Latino: paso fuera en los beats enteros, dentro en los medios.
            val onBeat = abs(beat - Math.round(beat)) < 1e-6
            w *= if (onBeat == outerCol) 1.6 else 0.7
        }
        // Cerca de donde quedó la mano tras el último corte
        val dist = abs(x - hand.endX) + abs(y - hand.endY)
        w *= exp(-0.8 * dist)
        // Que la estocada no lleve la mano al terreno de la otra
        val endX = x + Cut.dx(dir)
        if (endX < hand.minX() || endX > hand.maxX()) w *= 0.15
        // Un corte hacia abajo desde abajo del todo, o hacia arriba desde arriba, es incómodo
        if (Cut.dy(dir) < 0 && y == 0) w *= 0.6
        if (Cut.dy(dir) > 0 && y == 2) w *= 0.35
        // Moverse: misma celda que la nota anterior de esta mano, menos peso
        if (x == hand.lastX && y == hand.lastY) w *= 0.5
        return w
    }

    private fun <T> weighted(rng: Random, items: List<Pair<T, Double>>): T? {
        val total = items.sumOf { it.second }
        if (total <= 0) return null
        var r = rng.nextDouble() * total
        for ((v, w) in items) { r -= w; if (r <= 0) return v }
        return items.last().first
    }

    /** Parte de las notas simples que nacen de punto según la cantidad elegida. */
    private fun dotShare(d: MapDifficulty): Double {
        val base = when (dotAmount) {
            ExtraAmount.NONE -> 0.0
            ExtraAmount.FEW -> 0.04
            ExtraAmount.NORMAL -> 0.08
            ExtraAmount.MANY -> 0.16
        }
        // En Fácil/Normal, menos: que se aprenda primero la dirección.
        return base * when (d) {
            MapDifficulty.EASY -> 0.5
            MapDifficulty.NORMAL -> 0.75
            else -> 1.0
        }
    }

    internal fun assignNotes(times: List<Candidate>, d: MapDifficulty, bpm: Double, f: AudioFeatures?): List<ColorNote> {
        val rng = Random(seed + d.ordinal * 101)
        val hands = arrayOf(Hand(0), Hand(1, fullGrid = oneSaber))
        val out = ArrayList<ColorNote>()
        if (times.isEmpty()) return out
        val phraseList = phrases(times, f, bpm, Random(seed * 7 + 3))
        fun styleAt(beat: Double) = phraseList.lastOrNull { it.startBeat <= beat + 1e-6 }?.style ?: Style.VERTICAL

        // Umbral de los golpes más fuertes, candidatos a doble
        val weights = times.map { it.weight }.sorted()
        fun threshold(share: Double) =
            if (share <= 0) Double.MAX_VALUE else weights[((weights.size - 1) * (1 - share.coerceAtMost(0.5))).toInt()]
        val doubleGap = d.minGapSec

        var nextHand = 1 // empieza la mano derecha, como la mayoría de mapas
        for ((i, c) in times.withIndex()) {
            val t = c.time
            val style = styleAt(c.beat)
            val prevT = times.getOrNull(i - 1)?.time ?: Double.NEGATIVE_INFINITY
            val bothFree = hands.all { t - it.lastTime >= d.handGapSec }

            // ---- Doble ----
            // Las dos manos deben estar libres (cada una respeta su tiempo mínimo entre cortes);
            // la nota siguiente, si cae demasiado pronto para la mano que le toca, se omite.
            if (!oneSaber && c.weight >= threshold(d.doubleShare * style.doubles * dance.doubles) && t - prevT >= doubleGap &&
                bothFree && hands[0].nextForehand(t, d.restSec) == hands[1].nextForehand(t, d.restSec)
            ) {
                val red = hands[0]; val blue = hands[1]
                val dirOptions = Cut.ALL.filter { !Cut.isInward(0, it) }.map { dir ->
                    dir to dirWeight(d, style, red, dir, t) * dirWeight(d, style, blue, Cut.mirror(dir), t)
                }
                val dir = weighted(rng, dirOptions)
                if (dir != null) {
                    val cells = (0..1).flatMap { x -> (0..2).map { y -> x to y } }.map { (x, y) ->
                        (x to y) to cellWeight(style, red, dir, x, y, c.beat, c.rise) * cellWeight(style, blue, Cut.mirror(dir), 3 - x, y, c.beat, c.rise)
                    }
                    val cell = weighted(rng, cells)
                    if (cell != null) {
                        val (x, y) = cell
                        out += ColorNote(c.beat, x, y, 0, dir)
                        out += ColorNote(c.beat, 3 - x, y, 1, Cut.mirror(dir))
                        red.swing(dir, x, y, t)
                        blue.swing(Cut.mirror(dir), 3 - x, y, t)
                        nextHand = rng.nextInt(2)
                        continue
                    }
                }
            }

            // ---- Nota simple (o torre) ----
            var h = if (oneSaber) 1 else nextHand
            if (!oneSaber && t - hands[h].lastTime < d.handGapSec) h = 1 - h
            if (t - hands[h].lastTime < d.handGapSec) continue
            val hand = hands[h]
            val dir = weighted(rng, Cut.ALL.map { it to dirWeight(d, style, hand, it, t) }) ?: continue
            val cells = (hand.minX()..hand.maxX()).flatMap { x -> (0..2).map { y -> x to y } }
                .map { it to cellWeight(style, hand, dir, it.first, it.second, c.beat, c.rise) }
            val (x, y) = weighted(rng, cells) ?: continue

            // Torre: dos notas de la misma mano en la misma columna exterior, cortadas en una sola estocada
            val stack = !oneSaber && Cut.isPure(dir) && (x == 0 || x == 3) && d.stackShare > 0 &&
                rng.nextDouble() < d.stackShare * style.stacks * dance.stacks
            if (stack) {
                // Hacia abajo: filas 2-1 o 1-0; hacia arriba: 0-1 o 1-2. La primera nota es la que se toca antes.
                val pair = if (rng.nextBoolean()) (0 to 1) else (1 to 2)
                out += ColorNote(c.beat, x, pair.first, h, dir)
                out += ColorNote(c.beat, x, pair.second, h, dir)
                val endRow = if (dir == Cut.DOWN) pair.first else pair.second
                hand.swing(dir, x, endRow - Cut.dy(dir), t)
            } else {
                // Nota de punto: se corta en cualquier dirección. Nace sobre
                // todo tras una pausa o en huecos, para que sea suave; el
                // gesto interno sigue siendo el corte calculado, así el
                // flow de la mano no se rompe.
                val dot = dotShare(d) > 0 && rng.nextDouble() < dotShare(d) &&
                    (hand.rested(t, d.restSec) || rng.nextDouble() < 0.35)
                out += ColorNote(c.beat, x, y, h, if (dot) Cut.ANY else dir)
                hand.swing(dir, x, y, t)
            }
            nextHand = 1 - h
        }
        return out
    }

    companion object {
        /** Resumen para mostrar: notas por segundo en la parte jugable. */
        fun nps(notes: List<ColorNote>, bpm: Double): Double {
            if (notes.size < 2) return 0.0
            val first = notes.minOf { it.beat } * 60 / bpm
            val last = notes.maxOf { it.beat } * 60 / bpm
            return if (last > first) notes.size / (last - first) else 0.0
        }

        /** Comprueba reglas de jugabilidad. Devuelve la lista de problemas (vacía = todo bien). */
        fun validate(
            notes: List<ColorNote>, bpm: Double, d: MapDifficulty,
            oneSaber: Boolean = false,
        ): List<String> {
            val problems = ArrayList<String>()
            val period = 60.0 / bpm
            for (n in notes) {
                if (n.x !in 0..3 || n.y !in 0..2) problems += "fuera de la rejilla: $n"
                if (oneSaber && n.color != 1) problems += "nota que no es del sable único: $n"
                if (!oneSaber && n.color == 0 && n.x > 1) problems += "roja en el lado derecho: $n"
                if (!oneSaber && n.color == 1 && n.x < 2) problems += "azul en el lado izquierdo: $n"
                if (n.y == 1 && n.x in 1..2) problems += "tapa la vista: $n"
                if (n.dir !in 0..8) problems += "dirección no válida: $n"
            }
            for (color in 0..1) {
                // Notas a la vez de la misma mano = una sola estocada (torre)
                val swings = notes.filter { it.color == color }.groupBy { it.beat }.toSortedMap().values.toList()
                for (g in swings) {
                    if (g.map { it.dir }.toSet().size > 1) problems += "torre con direcciones distintas en beat ${g[0].beat}"
                    if (g.size > 1 && g.map { it.x }.toSet().size > 1) problems += "torre torcida en beat ${g[0].beat}"
                }
                for ((a, b) in swings.zipWithNext()) {
                    val gap = (b[0].beat - a[0].beat) * period
                    if (gap < d.handGapSec - 1e-6) problems += "mano $color demasiado rápida (${"%.3f".format(gap)} s) en beat ${b[0].beat}"
                    if (gap < d.restSec - 1e-6 && !Cut.isAny(a[0].dir) && !Cut.isAny(b[0].dir)) {
                        if (Cut.isForehand(color, a[0].dir) == Cut.isForehand(color, b[0].dir)) {
                            problems += "flow roto (dos golpes del mismo lado) en beat ${b[0].beat}"
                        }
                        val turn = Cut.angleDiff(Cut.angle(b[0].dir), Cut.angle(a[0].dir) + 180.0)
                        val maxTurn = if (d == MapDifficulty.EXPERT_PLUS) 90.0 else 45.0
                        if (turn > maxTurn + 1e-6) problems += "giro de muñeca de ${turn.toInt()}° en beat ${b[0].beat}"
                    }
                }
            }
            for ((beat, group) in notes.groupBy { it.beat }) {
                if (group.map { it.x to it.y }.toSet().size != group.size) problems += "notas superpuestas en beat $beat"
                if (oneSaber && group.size > 1) problems += "doble o torre con un solo sable en beat $beat"
                val reds = group.filter { it.color == 0 }
                val blues = group.filter { it.color == 1 }
                if (reds.isNotEmpty() && blues.isNotEmpty()) {
                    if (!Cut.isAny(reds[0].dir) && !Cut.isAny(blues[0].dir) &&
                        (Cut.isInward(0, reds[0].dir) || Cut.isInward(1, blues[0].dir))) problems += "doble con sables hacia dentro en beat $beat"
                }
            }
            return problems
        }

        /** Métricas de variedad (para pruebas y ajustes). */
        fun variety(notes: List<ColorNote>): Map<String, Double> {
            if (notes.isEmpty()) return emptyMap()
            val cells = notes.groupingBy { it.x to it.y }.eachCount()
            val combos = notes.groupingBy { Triple(it.x, it.y, it.dir) }.eachCount()
            // Racha más larga de la misma nota (celda+dirección) en una mano
            var longest = 1
            for (color in 0..1) {
                val seq = notes.filter { it.color == color }.sortedBy { it.beat }.map { Triple(it.x, it.y, it.dir) }
                var run = 1
                for (k in 1 until seq.size) { run = if (seq[k] == seq[k - 2.coerceAtMost(k)]) run + 1 else 1; longest = max(longest, run) }
            }
            fun entropy(counts: Collection<Int>): Double {
                val n = counts.sum().toDouble()
                return -counts.sumOf { c -> val p = c / n; p * kotlin.math.ln(p) } / kotlin.math.ln(2.0)
            }
            return mapOf(
                "celdas" to cells.size.toDouble(),
                "entropíaCeldas" to entropy(cells.values),
                "entropíaNotas" to entropy(combos.values),
                "diagonales%" to 100.0 * notes.count { Cut.isDiagonal(it.dir) } / notes.size,
                "laterales%" to 100.0 * notes.count { Cut.isHorizontal(it.dir) } / notes.size,
                "filaArriba%" to 100.0 * notes.count { it.y == 2 } / notes.size,
                "rachaRepetida" to longest.toDouble(),
            )
        }
    }
}
