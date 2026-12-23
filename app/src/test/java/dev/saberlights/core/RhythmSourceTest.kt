package dev.saberlights.core

import dev.saberlights.core.audio.AudioAnalyzer
import dev.saberlights.core.audio.AudioFeatures
import dev.saberlights.core.mapping.MapDifficulty
import dev.saberlights.core.mapping.NoteGenerator
import dev.saberlights.core.mapping.RhythmSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

/**
 * Ritmo de voz/batería (v1.3.0): los cubitos caen en los picos del
 * instrumento sin cuantizar ni rellenar, la voz respira entre frases y
 * la batería no para. Golpes fuertes no cambia.
 */
class RhythmSourceTest {

    private val sr = 22050
    private val hop = 512
    private val frameSec = hop.toDouble() / sr

    private fun features(
        durationSec: Double,
        voice: (Double) -> Float = { 0f },
        drums: (Double) -> Float = { 0f },
        onset: (Double) -> Float = { 0f },
    ): AudioFeatures {
        val frames = (durationSec / frameSec).toInt()
        fun arr(f: (Double) -> Float) = FloatArray(frames) { f(it * frameSec) }
        return AudioFeatures(
            sampleRate = sr, hopSize = hop,
            onset = arr(onset), rms = arr { 0.8f }, low = FloatArray(frames),
            durationSec = durationSec, latencySec = 0.0,
            mid = FloatArray(frames), high = FloatArray(frames),
            centroid = arr { 0.5f }, voice = arr(voice), drums = arr(drums),
        )
    }

    private fun peaks(period: Double, from: Double, to: Double, value: Float): (Double) -> Float = { t ->
        val k = Math.round(t / period)
        if (k * period in from..to && kotlin.math.abs(t - k * period) < frameSec) value else 0f
    }

    @Test
    fun voiceBreathesBetweenPhrasesAndDrumsDoNotStop() {
        val bpm = 120.0
        // Voz solo en dos frases (5-15 s y 25-35 s); batería todo el rato.
        val f = features(
            durationSec = 40.0,
            voice = { t ->
                if ((t in 5.0..15.0 || t in 25.0..35.0) &&
                    kotlin.math.abs(t - Math.round(t / 0.4) * 0.4) < frameSec
                ) 0.9f else 0f
            },
            drums = peaks(0.5, 2.0, 38.0, 0.9f),
        )
        val voiceNotes = NoteGenerator(rhythmSource = RhythmSource.VOICE)
            .generate(f, bpm, MapDifficulty.EXPERT)
        val voiceTimes = voiceNotes.map { it.beat * 60 / bpm }
        assertTrue("voz sin notas", voiceTimes.isNotEmpty())
        assertTrue(
            "notas de voz en el silencio entre frases: $voiceTimes",
            voiceTimes.none { it in 16.5..23.5 },
        )
        assertEquals(
            emptyList<String>(),
            NoteGenerator.validate(voiceNotes, bpm, MapDifficulty.EXPERT),
        )

        val drumNotes = NoteGenerator(rhythmSource = RhythmSource.DRUMS)
            .generate(f, bpm, MapDifficulty.EXPERT)
        val drumTimes = drumNotes.map { it.beat * 60 / bpm }.sorted()
        assertTrue("batería sin notas", drumTimes.isNotEmpty())
        val maxGap = drumTimes.zipWithNext().maxOf { (a, b) -> b - a }
        assertTrue("hueco de batería de $maxGap s", maxGap < 2.0)
        assertEquals(
            emptyList<String>(),
            NoteGenerator.validate(drumNotes, bpm, MapDifficulty.EXPERT),
        )
    }

    @Test
    fun instrumentNotesAreNotQuantizedToGrid() {
        val bpm = 120.0
        // Picos de voz fuera de la rejilla (desplazados 0,13 s).
        val f = features(
            durationSec = 30.0,
            voice = { t ->
                val shifted = t - 0.13
                if (shifted in 3.0..27.0 &&
                    kotlin.math.abs(shifted - Math.round(shifted / 0.45) * 0.45) < frameSec
                ) 0.9f else 0f
            },
        )
        val notes = NoteGenerator(rhythmSource = RhythmSource.VOICE)
            .generate(f, bpm, MapDifficulty.EXPERT_PLUS)
        assertTrue(notes.isNotEmpty())
        val offGrid = notes.count { kotlin.math.abs(it.beat * 4 - Math.round(it.beat * 4)) > 0.05 }
        assertTrue("notas cuantizadas a la rejilla: $offGrid/${notes.size}", offGrid > notes.size / 2)
    }

    @Test
    fun hitsModeUnchangedAndMissingCurveFallsBack() {
        val bpm = 120.0
        val f = features(durationSec = 40.0, onset = peaks(0.5, 2.0, 38.0, 0.85f))
        val hits = NoteGenerator().generate(f, bpm, MapDifficulty.HARD)
        val hitsExplicit = NoteGenerator(rhythmSource = RhythmSource.HITS)
            .generate(f, bpm, MapDifficulty.HARD)
        assertEquals(hits, hitsExplicit)
        // Sin curva de voz (audio mono) cae a golpes fuertes, no a vacío.
        val fallback = NoteGenerator(rhythmSource = RhythmSource.VOICE)
            .generate(f, bpm, MapDifficulty.HARD)
        assertEquals(hits, fallback)
    }

    @Test
    fun stereoVoiceCurveFollowsCenteredSinger() {
        // Voz centrada (seno 440 Hz en ambos canales) en frases, guitarra
        // panoramizada a la izquierda todo el rato, bombo centrado grave.
        val duration = 12.0
        val n = (duration * sr).toInt()
        val left = FloatArray(n)
        val right = FloatArray(n)
        for (i in 0 until n) {
            val t = i.toDouble() / sr
            val singing = t in 2.0..5.0 || t in 8.0..11.0
            // Sílabas: la voz entra y sale cada 0,2 s, como al cantar.
            val syllable = if (t % 0.4 < 0.25) 1.0 else 0.0
            val voice = if (singing) 0.8 * sin(2 * PI * 440 * t) * syllable else 0.0
            val guitar = 0.4 * sin(2 * PI * 880 * t)
            // Charles agudo centrado: alimenta la curva de batería sin
            // meterse en la banda de voz (300-3400 Hz).
            val hat = if (t % 0.5 < 0.03) 0.5 * sin(2 * PI * 6000 * t) else 0.0
            left[i] = (voice + guitar + hat).toFloat()
            right[i] = (voice + hat).toFloat()
        }
        val f = AudioAnalyzer.analyze(left, sr, rightSamples = right)
        assertTrue(f.voice.isNotEmpty() && f.drums.isNotEmpty())
        fun meanIn(arr: FloatArray, a: Double, b: Double) = f.meanIn(arr, a, b)
        val voiceSinging = meanIn(f.voice, 2.5, 4.5)
        val voiceSilent = meanIn(f.voice, 5.5, 7.5)
        assertTrue(
            "voz cantando $voiceSinging vs silencio $voiceSilent",
            voiceSinging > voiceSilent * 1.5f,
        )
        assertTrue("batería sin curva", meanIn(f.drums, 2.0, 11.0) > 0.02f)
    }

    @Test
    fun analyzePcmMatchesFloatAnalysisWithoutCopies() {
        // Arreglo del OOM creando mapas con ritmo Voz: el análisis lee el
        // PCM de 16 bits al vuelo, sin materializar la canción en Float.
        // Debe dar exactamente las mismas curvas que el camino anterior
        // (convertir a Float a mitad de frecuencia + silencio inicial).
        val sourceRate = 44100
        val seconds = 6
        val frames = sourceRate * seconds
        val pcm = ShortArray(frames * 2)
        for (i in 0 until frames) {
            val t = i.toDouble() / sourceRate
            val singing = if (t % 0.4 < 0.25) 0.8 * sin(2 * PI * 440 * t) else 0.0
            val guitar = 0.4 * sin(2 * PI * 880 * t)
            val kick = if (t % 0.5 < 0.03) 0.6 * sin(2 * PI * 60 * t) else 0.0
            pcm[2 * i] = ((singing + guitar + kick) * 16000).toInt().toShort()
            pcm[2 * i + 1] = ((singing + kick) * 16000).toInt().toShort()
        }
        // Conversión anterior (AudioDecoder.toAnalysisStereo + padding).
        val halfLen = frames / 2
        val pad = 8159 // (0,37 s * 22050).roundToInt(), como en analyzePcm
        fun channel(frame: Int, ch: Int) = pcm[2 * frame + ch] / 32768f
        val left = FloatArray(pad + halfLen)
        val right = FloatArray(pad + halfLen)
        for (i in 0 until halfLen) {
            left[pad + i] = (channel(2 * i, 0) + channel(2 * i + 1, 0)) * 0.5f
            right[pad + i] = (channel(2 * i, 1) + channel(2 * i + 1, 1)) * 0.5f
        }
        val expected = AudioAnalyzer.analyze(left, sourceRate / 2, rightSamples = right)
        val actual = AudioAnalyzer.analyzePcm(
            pcm, channels = 2, sampleRate = sourceRate, stereo = true, leadingPadSec = 0.37,
        )
        assertEquals(expected.frameCount, actual.frameCount)
        assertEquals(expected.durationSec, actual.durationSec, 1e-9)
        for ((name, a, b) in listOf(
            Triple("onset", expected.onset, actual.onset),
            Triple("voice", expected.voice, actual.voice),
            Triple("drums", expected.drums, actual.drums),
            Triple("mid", expected.mid, actual.mid),
            Triple("rms", expected.rms, actual.rms),
        )) {
            for (i in a.indices) assertEquals("$name[$i]", a[i].toDouble(), b[i].toDouble(), 1e-6)
        }
        // Y en mono (golpes fuertes) igual que toAnalysisMono + padding.
        fun monoFrame(frame: Int) = (pcm[2 * frame] + pcm[2 * frame + 1]) / 65536f
        val mono = FloatArray(pad + halfLen)
        for (i in 0 until halfLen) {
            mono[pad + i] = (monoFrame(2 * i) + monoFrame(2 * i + 1)) * 0.5f
        }
        val expectedMono = AudioAnalyzer.analyze(mono, sourceRate / 2)
        val actualMono = AudioAnalyzer.analyzePcm(
            pcm, channels = 2, sampleRate = sourceRate, stereo = false, leadingPadSec = 0.37,
        )
        assertEquals(expectedMono.frameCount, actualMono.frameCount)
        for (i in expectedMono.onset.indices) {
            assertEquals(expectedMono.onset[i].toDouble(), actualMono.onset[i].toDouble(), 1e-6)
        }
        assertTrue(actualMono.voice.isEmpty())
    }
}
