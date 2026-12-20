package dev.saberlights.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsTest {

    @Test
    fun parsesLrcWithOffsetAndWordTags() {
        val lines = LyricsLogic.parseLyrics(
            """
            [ti:Rosas]
            [offset:+500]
            [00:12.00]Primera <00:12.50>frase
            [00:16.50][01:16.50]Estribillo
            """.trimIndent(),
            durationSec = 200.0,
        )
        assertEquals(3, lines.size)
        assertEquals(11.5, lines[0].timeSec, 0.001)
        assertEquals("Primera frase", lines[0].text)
        assertEquals("Estribillo", lines[1].text)
        assertEquals(76.0, lines[2].timeSec, 0.001)
    }

    @Test
    fun plainTextIsSpreadOverTheSong() {
        val lines = LyricsLogic.parseLyrics("Uno\nDos\nTres", durationSec = 62.0)
        assertEquals(3, lines.size)
        assertTrue(lines[0].timeSec < lines[1].timeSec)
        assertTrue(lines[2].timeSec < 62.0)
    }

    @Test
    fun wrapsLongLinesToTwelveChars() {
        val parts = LyricsLogic.wrapLine("Quisiera ser el aire que respiras")
        assertTrue(parts.all { it.length <= LyricsLogic.MAX_CHARS_PER_LINE })
        assertEquals("Quisiera ser el aire que respiras", parts.joinToString(" "))
    }

    @Test
    fun lrclibOnlyAppliesWhenDurationFits() {
        val json = """
            [{"trackName":"Rosas","artistName":"La Oreja de Van Gogh","duration":261,
              "syncedLyrics":"[00:10.00]Primera frase\n[00:14.00]Segunda frase"}]
        """.trimIndent()
        val ok = LyricsLogic.parseLrclib(json, "Rosas", "La Oreja de Van Gogh", 263.0)
        assertNotNull(ok.lines)
        assertEquals(2, ok.lines!!.size)

        val remix = LyricsLogic.parseLrclib(json, "Rosas", "La Oreja de Van Gogh", 180.0)
        assertNull(remix.lines)
        assertTrue(remix.notice.contains("no encaja"))
    }

    @Test
    fun lrclibWithoutSyncedLyricsAppliesNothing() {
        val json = """
            [{"trackName":"Rosas","artistName":"La Oreja de Van Gogh","duration":261,
              "syncedLyrics":null,"plainLyrics":"letra sin tiempos"}]
        """.trimIndent()
        val result = LyricsLogic.parseLrclib(json, "Rosas", "La Oreja de Van Gogh", 261.0)
        assertNull(result.lines)
        assertTrue(result.notice.contains("sin letra sincronizada"))
    }

    @Test
    fun obstaclesAreUninteractableAndWithinView() {
        val options = LyricsOptions(
            enabled = true,
            lines = listOf(
                LyricLine(2.0, "Oye chiquita bonita"),
                LyricLine(6.0, "Oye guambrita querida"),
                LyricLine(10.0, "Besar tu boca quisiera"),
            ),
        )
        val obstacles = LyricsLogic.obstacles(options, bpm = 132.3, durationSec = 40.0)
        assertTrue(obstacles.isNotEmpty())
        for (o in obstacles) {
            val cd = o.obj("customData")!!
            assertEquals(true, cd.bool("uninteractable"))
            val coords = cd.array("coordinates")!!
            val x = (coords[0] as dev.saberlights.core.json.JsonNumber).double
            val y = (coords[1] as dev.saberlights.core.json.JsonNumber).double
            // Por defecto «Arriba al fondo» a z=36: las coordenadas
            // absolutas crecen con la distancia (ancho máx. 12,5,
            // centros y=6,4/4,9), pero en ángulo ocupan menos que
            // antes a z=18 (x=±6,25 a z=36 son ~±9,9°, frente a
            // ±4,3 a z=18, ~±13,4°) y quedan por encima de las notas.
            assertTrue("x fuera de vista: $x", x in -6.3..6.3)
            assertTrue("y fuera de vista: $y", y in 4.3..7.0)
        }
        // Sin activar, no se genera nada.
        assertTrue(
            LyricsLogic.obstacles(options.copy(enabled = false), 132.3, 40.0).isEmpty()
        )
    }

    @Test
    fun handwrittenStyleAlsoGeneratesObstacles() {
        val options = LyricsOptions(
            enabled = true,
            style = LyricsStyle.HANDWRITTEN,
            lines = listOf(LyricLine(2.0, "Hola Jonathan")),
        )
        val obstacles = LyricsLogic.obstacles(options, bpm = 120.0, durationSec = 30.0)
        assertTrue(obstacles.size > 50)
    }
}

class LyricsPositionTest {

    @Test
    fun phrasesDoNotOverlapAndBackgroundIsStatic() {
        val options = LyricsOptions(
            enabled = true,
            lines = listOf(
                LyricLine(2.0, "Primera frase"),
                LyricLine(6.0, "Segunda frase"),
                LyricLine(10.0, "Tercera frase"),
            ),
        )
        val bpm = 120.0
        val obstacles = LyricsLogic.obstacles(options, bpm, durationSec = 30.0)
        assertTrue(obstacles.isNotEmpty())
        // Por defecto arriba al fondo: definitePosition fija y muy lejos
        // (z=36, casi donde aparecen las notas; antes z=18 quedaba muy
        // cerca y grande según la prueba de Jonathan con Amaral).
        val first = obstacles.first().obj("customData")!!
        assertNotNull(first.obj("animation"))
        for (o in obstacles) {
            val pos = o.obj("customData")!!.obj("animation")!!
                .array("definitePosition")!![0] as dev.saberlights.core.json.JsonArray
            assertEquals(36.0, (pos[2] as dev.saberlights.core.json.JsonNumber).double, 0.001)
        }
        // Ningún segmento invade el inicio de la frase siguiente:
        // b + d queda antes del siguiente inicio menos la pausa limpia.
        val starts = listOf(2.0, 6.0, 10.0).map { it * bpm / 60.0 }
        for (o in obstacles) {
            val b = o.double("b")!!
            val d = o.double("d")!!
            val nextStart = starts.firstOrNull { it > b + 0.01 } ?: continue
            assertTrue("solape: b=$b d=$d siguiente=$nextStart", b + d < nextStart)
        }
    }

    @Test
    fun sidesAndApproachingAlsoGenerate() {
        val lines = listOf(LyricLine(2.0, "Hola Jonathan"), LyricLine(6.0, "Segunda frase"))
        for (position in LyricsPosition.entries) {
            val obstacles = LyricsLogic.obstacles(
                LyricsOptions(enabled = true, position = position, lines = lines),
                bpm = 120.0, durationSec = 30.0,
            )
            assertTrue("$position sin obstáculos", obstacles.isNotEmpty())
        }
    }
}
