package dev.saberlights.core.audio

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Rejilla de beats: el beat k suena en [offsetSec] + k * 60 / [bpm].
 * [offsetSec] está siempre en [0, periodo).
 */
data class BeatGrid(val bpm: Double, val offsetSec: Double) {
    val periodSec: Double get() = 60.0 / bpm

    /** Silencio a añadir al principio para que los beats caigan en beats enteros del mapa. */
    val paddingSec: Double get() = ((periodSec - offsetSec) % periodSec).let { if (it > periodSec - 1e-4) 0.0 else it }
}

object TempoTracker {

    /**
     * Afina BPM y fase recorriendo la canción entera: busca la combinación cuyos beats
     * coinciden con más golpes. Si un BPM entero encaja casi igual de bien, lo prefiere
     * (la mayoría de canciones tienen BPM entero y así no se acumula deriva).
     *
     * @param bpmHint BPM aproximado (detectado o escrito por el usuario)
     * @param exact si es true, no toca el BPM y solo busca la fase
     */
    fun track(features: AudioFeatures, bpmHint: Double, exact: Boolean = false): BeatGrid {
        require(bpmHint > 0) { "BPM no válido" }
        if (features.frameCount < 16) return BeatGrid(bpmHint, 0.0)

        if (exact) return BeatGrid(bpmHint, bestPhase(features, bpmHint).first)

        var bestBpm = bpmHint
        var bestPhase = 0.0
        var bestScore = Double.NEGATIVE_INFINITY
        var bpm = bpmHint - 1.0
        while (bpm <= bpmHint + 1.0 + 1e-9) {
            val (ph, sc) = bestPhase(features, bpm)
            if (sc > bestScore) { bestScore = sc; bestBpm = bpm; bestPhase = ph }
            bpm += 0.02
        }

        val rounded = bestBpm.roundToInt().toDouble()
        if (abs(rounded - bestBpm) <= 0.35) {
            val (ph, sc) = bestPhase(features, rounded)
            if (sc >= 0.97 * bestScore) return BeatGrid(rounded, ph)
        }
        return BeatGrid(Math.round(bestBpm * 100) / 100.0, bestPhase)
    }

    /** Mejor fase (s) para un BPM y su puntuación (media del onset en los beats). */
    private fun bestPhase(f: AudioFeatures, bpm: Double): Pair<Double, Double> {
        val period = 60.0 / bpm
        val dur = f.durationSec
        var best = 0.0
        var bestScore = Double.NEGATIVE_INFINITY
        var ph = 0.0
        while (ph < period) {
            val sc = comb(f, period, ph, dur)
            if (sc > bestScore) { bestScore = sc; best = ph }
            ph += 0.005
        }
        return best to bestScore
    }

    private fun comb(f: AudioFeatures, period: Double, phase: Double, dur: Double): Double {
        var s = 0.0
        var n = 0
        var t = phase
        while (t < dur) {
            s += f.valueAt(f.onset, t)
            // Los medios beats también suelen tener golpe (charles, caja): suman un poco
            s += 0.25 * f.valueAt(f.onset, t + period / 2)
            n++
            t += period
        }
        return if (n == 0) 0.0 else s / n
    }

    /** Beat (posición en el mapa) de un instante, con la rejilla ya alineada a beats enteros. */
    fun beatOf(timeSec: Double, bpm: Double) = timeSec * bpm / 60.0

    fun snap(beat: Double, sub: Int) = floor(beat * sub + 0.5) / sub
}
