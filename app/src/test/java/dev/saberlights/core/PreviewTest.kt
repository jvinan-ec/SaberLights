package dev.saberlights.core

import dev.saberlights.core.lights.LightOptions
import dev.saberlights.core.map.DifficultyFile
import dev.saberlights.core.map.DifficultyRef
import dev.saberlights.core.map.MapColors
import dev.saberlights.core.map.MapPackage
import dev.saberlights.core.mapping.MapBuilder
import dev.saberlights.core.mapping.MapDifficulty
import dev.saberlights.core.mapping.SongMeta
import dev.saberlights.core.preview.MapPreviewReader
import dev.saberlights.core.preview.PreviewRenderer
import dev.saberlights.core.audio.AudioAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

class PreviewTest {

    @Test
    fun readsEverythingTheAppWrites() {
        val bpm = 128.0
        val f = AudioAnalyzer.analyze(beat(bpm, 50.0), 22050)
        val map = MapBuilder.build(
            SongMeta("Prueba", "Yo"), bpm, f, byteArrayOf(1), null, MapDifficulty.entries,
            LightOptions(), "BigMirrorEnvironment", MapColors.DEFAULT,
        )
        val previews = MapPreviewReader.read(MapPackage.fromZip(map.pkg.toZip()))
        assertEquals(5, previews.size)
        for ((p, s) in previews.zip(map.stats)) {
            assertEquals(s.notes, p.notes.size)
            assertEquals(listOf(s.walls, s.bombs, s.arcs, s.chains), listOf(p.walls.size, p.bombs.size, p.arcs.size, p.chains.size))
            assertTrue("sin luces en ${p.label}", p.lights.any { it.level > 0.3f })
            assertTrue(p.totalBeats >= p.notes.maxOf { it.beat })
        }
    }

    @Test
    fun readsV2MapsLikeBeatSage() {
        val d = DifficultyFile.parse(
            """
            {"_version":"2.0.0",
             "_notes":[
               {"_time":4,"_lineIndex":0,"_lineLayer":0,"_type":0,"_cutDirection":1},
               {"_time":5,"_lineIndex":3,"_lineLayer":2,"_type":1,"_cutDirection":8},
               {"_time":6,"_lineIndex":1,"_lineLayer":0,"_type":3,"_cutDirection":0},
               {"_time":7,"_lineIndex":1500,"_lineLayer":0,"_type":0,"_cutDirection":1}],
             "_obstacles":[
               {"_time":8,"_lineIndex":0,"_type":1,"_duration":2,"_width":4},
               {"_time":12,"_lineIndex":3,"_type":0,"_duration":1,"_width":1}],
             "_events":[
               {"_time":0,"_type":1,"_value":1},
               {"_time":4,"_type":2,"_value":6},
               {"_time":4,"_type":5,"_value":1},
               {"_time":10,"_type":1,"_value":0},
               {"_time":10,"_type":2,"_value":0}]}
            """.trimIndent()
        )
        val p = MapPreviewReader.read(DifficultyRef("Standard", "Expert", "Expert.dat"), d, 120.0)
        assertEquals(2, p.notes.size) // la nota con columna 1500 (extensión) se omite
        assertEquals(8, p.notes[1].dir) // nota de punto
        assertEquals(1, p.bombs.size)
        assertEquals(listOf(true, false), p.walls.map { it.isCrouch })
        assertTrue(p.lights.first { it.beat == 0.0 }.level > 0)
        assertTrue(p.lights.first { it.beat == 4.0 }.let { it.boost && it.red > 0 })
        // Un destello deja la luz encendida hasta que se apaga
        assertTrue(p.lights.first { it.beat == 8.0 }.level > 0)
        assertTrue(p.lights.first { it.beat == 11.0 }.level < 0.01f)
    }

    @Test
    fun rendersAnImageThatFitsTheWidth() {
        val bpm = 128.0
        val f = AudioAnalyzer.analyze(beat(bpm, 50.0), 22050)
        val map = MapBuilder.build(
            SongMeta("Prueba", "Yo"), bpm, f, byteArrayOf(1), null, listOf(MapDifficulty.EXPERT_PLUS),
            LightOptions(), "BigMirrorEnvironment", MapColors.DEFAULT,
        )
        val p = MapPreviewReader.read(MapPackage.fromZip(map.pkg.toZip())).single()
        for ((w, density) in listOf(1080 to 3f, 1960 to 2f, 400 to 1f)) {
            val img = PreviewRenderer.render(p, MapColors.DEFAULT, w, density)
            assertEquals(w, img.width)
            assertEquals(PreviewRenderer.heightFor(p, w, density), img.height)
            assertEquals(w * img.height, img.pixels.size)
            // Hay píxeles de los dos colores de notas
            val left = MapColors.DEFAULT.saberLeft
            val red = img.pixels.count { px -> ((px shr 16) and 0xFF) > 150 && (px and 0xFF) < 100 }
            val blue = img.pixels.count { px -> (px and 0xFF) > 150 && ((px shr 16) and 0xFF) < 100 }
            assertTrue("sin rojo ($left) a $w px", red > 100)
            assertTrue("sin azul a $w px", blue > 100)
        }
        // Más compases por línea en un panel ancho
        assertTrue(PreviewRenderer.barsPerLine(980f) > PreviewRenderer.barsPerLine(360f))
        assertEquals(8, PreviewRenderer.barsPerLine(360f))
    }

    /** Bombo en cada beat con un poco de fondo. */
    private fun beat(bpm: Double, seconds: Double, sr: Int = 22050): FloatArray {
        val n = (seconds * sr).toInt()
        val x = FloatArray(n)
        var t = 0.0
        while (t < seconds) {
            val s = (t * sr).toInt()
            for (i in 0 until (0.1 * sr).toInt()) {
                if (s + i >= n) break
                val tt = i.toDouble() / sr
                x[s + i] += (0.9 * exp(-tt * 30) * sin(2 * PI * 60 * tt)).toFloat()
            }
            t += 60.0 / bpm
        }
        for (i in 0 until n) x[i] += (0.05 * sin(2 * PI * 220 * i / sr)).toFloat()
        return x
    }
}
