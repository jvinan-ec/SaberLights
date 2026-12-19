package dev.saberlights.core

import dev.saberlights.core.audio.AudioAnalyzer
import dev.saberlights.core.audio.AudioFeatures
import dev.saberlights.core.mapping.MapDifficulty
import dev.saberlights.core.mapping.NoteGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

/**
 * Cortes más al ritmo (v1.0.1): la densidad respira en lo suave y aprieta
 * en el estribillo, los cortes caen en acentos/frases y no en silencios, y
 * una línea melódica sin golpes fuertes también genera cortes con sentido.
 */
class RhythmTest {

    private val sr = 22050
    private val hop = 512
    private val frameSec = hop.toDouble() / sr

    /** Rasgos sintéticos: se rellenan por tiempo con las lambdas dadas. */
    private fun features(
        durationSec: Double,
        rms: (Double) -> Float,
        onset: (Double) -> Float = { 0f },
        mid: (Double) -> Float = { 0f },
        centroid: (Double) -> Float = { 0.5f },
    ): AudioFeatures {
        val frames = (durationSec / frameSec).toInt()
        fun arr(f: (Double) -> Float) = FloatArray(frames) { f(it * frameSec) }
        return AudioFeatures(
            sampleRate = sr, hopSize = hop,
            onset = arr(onset), rms = arr(rms), low = FloatArray(frames),
            durationSec = durationSec, latencySec = 0.0,
            mid = arr(mid), high = FloatArray(frames), centroid = arr(centroid),
        )
    }

    /** Pico estrecho en cada tiempo de la rejilla dada. */
    private fun peaks(period: Double, from: Double, to: Double, value: Float): (Double) -> Float = { t ->
        val k = Math.round(t / period)
        if (k * period in from..to && kotlin.math.abs(t - k * period) < frameSec) value else 0f
    }

    @Test
    fun quietPartBreathesAndChorusPushes() {
        // Mismo patrón de golpes en toda la canción; la primera mitad suave
        // (verso) y la segunda fuerte (estribillo).
        val bpm = 120.0
        val f = features(
            durationSec = 80.0,
            rms = { t -> if (t < 40.0) 0.18f else 0.95f },
            onset = peaks(0.5, 2.0, 78.0, 0.85f),
        )
        val notes = NoteGenerator().generate(f, bpm, MapDifficulty.HARD)
        val quiet = notes.count { it.beat * 60 / bpm < 40.0 }
        val chorus = notes.count { it.beat * 60 / bpm >= 40.0 }
        assertTrue("verso $quiet, estribillo $chorus", chorus > quiet * 1.35)
        assertTrue("el verso no se queda vacío: $quiet", quiet >= 12)
        assertEquals(emptyList<String>(), NoteGenerator.validate(notes, bpm, MapDifficulty.HARD))
    }

    @Test
    fun noNotesInventedInSilenceOrSoftPadAndPhraseStartIsCut() {
        // Frase 10-20 s, silencio 20-30 s, colchón suave sin golpes 30-40 s
        // y otra frase 40-55 s.
        val bpm = 120.0
        val f = features(
            durationSec = 60.0,
            rms = { t ->
                when {
                    t in 10.0..20.0 -> 0.8f
                    t in 30.0..40.0 -> 0.22f
                    t in 40.0..55.0 -> 0.85f
                    else -> 0f
                }
            },
            onset = { t -> maxOf(peaks(0.5, 10.0, 20.0, 0.9f)(t), peaks(0.5, 40.0, 55.0, 0.9f)(t)) },
        )
        val notes = NoteGenerator().generate(f, bpm, MapDifficulty.HARD)
        val times = notes.map { it.beat * 60 / bpm }
        assertTrue("notas en el silencio: ${times.filter { it in 20.5..29.5 }}",
            times.none { it in 20.5..29.5 })
        assertTrue("notas inventadas en el colchón: ${times.filter { it in 30.5..39.0 }}",
            times.count { it in 30.5..39.0 } <= 1)
        // La entrada de la segunda frase se corta en su primer tiempo.
        assertTrue("sin corte en la entrada de frase (40 s): $times",
            times.any { it in 39.9..40.6 })
        assertEquals(emptyList<String>(), NoteGenerator.validate(notes, bpm, MapDifficulty.HARD))
    }

    @Test
    fun melodicLineWithoutStrongHitsStillGetsCuts() {
        // Sin golpes (onset casi a cero): solo notas de melodía en la banda
        // media, una por tiempo. Antes esto apenas generaba cortes.
        val bpm = 120.0
        val melodic = features(
            durationSec = 44.0,
            rms = { 0.5f },
            onset = { 0.04f },
            mid = peaks(0.5, 2.0, 42.0, 0.9f),
        )
        val plain = features(
            durationSec = 44.0,
            rms = { 0.5f },
            onset = { 0.04f },
        )
        val withMelody = NoteGenerator().generate(melodic, bpm, MapDifficulty.HARD)
        val without = NoteGenerator().generate(plain, bpm, MapDifficulty.HARD)
        assertTrue("melodía sin golpes: ${withMelody.size} notas", withMelody.size >= 30)
        assertTrue("sin melodía ni golpes sobran: ${without.size}", without.size < withMelody.size / 3)
        // Los cortes caen en los tiempos de la melodía, no entre ellos.
        val onGrid = withMelody.count { kotlin.math.abs(it.beat - Math.round(it.beat)) < 1e-6 }
        assertTrue("cortes fuera de la melodía: $onGrid/${withMelody.size}",
            onGrid >= withMelody.size * 0.8)
        assertEquals(emptyList<String>(), NoteGenerator.validate(withMelody, bpm, MapDifficulty.HARD))
    }

    @Test
    fun accentsWinOverWeakSyncopation() {
        // Golpes iguales en tiempos y contratiempos de cuarto: los acentos
        // del compás deben llevarse los cortes y la síncopa débil, no.
        val bpm = 120.0
        val f = features(
            durationSec = 44.0,
            rms = { 0.6f },
            onset = peaks(0.125, 2.0, 42.0, 0.55f),
        )
        val notes = NoteGenerator().generate(f, bpm, MapDifficulty.EXPERT)
        val onBeat = notes.count { kotlin.math.abs(it.beat - Math.round(it.beat)) < 1e-6 }
        val quarter = notes.count {
            val frac = it.beat - Math.floor(it.beat)
            kotlin.math.abs(frac - 0.25) < 1e-6 || kotlin.math.abs(frac - 0.75) < 1e-6
        }
        assertTrue("en tiempo $onBeat, síncopa $quarter", onBeat > quarter * 2)
        assertEquals(emptyList<String>(), NoteGenerator.validate(notes, bpm, MapDifficulty.EXPERT))
    }

    @Test
    fun risingMelodyCutsHigherThanFalling() {
        val bpm = 120.0
        fun song(centroid: (Double) -> Float) = features(
            durationSec = 64.0,
            rms = { 0.6f },
            onset = peaks(0.5, 2.0, 62.0, 0.8f),
            mid = peaks(0.5, 2.0, 62.0, 0.8f),
            centroid = centroid,
        )
        // Línea que sube y baja en frases de 8 s, frente a su espejo.
        val rising = NoteGenerator().generate(
            song { t -> (0.15 + 0.7 * ((t % 16.0) / 16.0)).toFloat() }, bpm, MapDifficulty.EXPERT)
        val falling = NoteGenerator().generate(
            song { t -> (0.85 - 0.7 * ((t % 16.0) / 16.0)).toFloat() }, bpm, MapDifficulty.EXPERT)
        val avgRise = rising.map { it.y }.average()
        val avgFall = falling.map { it.y }.average()
        assertTrue("sube $avgRise, baja $avgFall", avgRise > avgFall + 0.08)
        assertEquals(emptyList<String>(), NoteGenerator.validate(rising, bpm, MapDifficulty.EXPERT))
        assertEquals(emptyList<String>(), NoteGenerator.validate(falling, bpm, MapDifficulty.EXPERT))
    }

    @Test
    fun analyzerHearsMelodyBandAndCentroid() {
        // Melodía de senos que sube de nota cada medio segundo, sin percusión:
        // la banda media debe marcar las entradas y el centroide subir.
        val seconds = 16.0
        val samples = FloatArray((seconds * sr).toInt())
        val notesHz = listOf(330.0, 392.0, 494.0, 587.0, 784.0, 988.0, 1175.0, 1568.0)
        for (i in samples.indices) {
            val t = i.toDouble() / sr
            val hz = notesHz[((t / 2.0).toInt()).coerceIn(0, notesHz.size - 1)]
            samples[i] = (0.5 * sin(2 * PI * hz * t)).toFloat()
        }
        val f = AudioAnalyzer.analyze(samples, sr)
        assertEquals(f.frameCount, f.mid.size)
        assertEquals(f.frameCount, f.centroid.size)
        // Entrada de nota a los 6 s: pico en la banda media.
        assertTrue("sin pico melódico a los 6 s: ${f.maxIn(f.mid, 5.9, 6.2)}",
            f.maxIn(f.mid, 5.9, 6.2) > 0.3f)
        // El centroide del final (nota aguda) supera al del principio.
        val early = f.meanIn(f.centroid, 1.0, 1.8)
        val late = f.meanIn(f.centroid, 14.0, 15.5)
        assertTrue("centroide $early -> $late", late > early + 0.15f)
    }
}
