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
    fun geometryIsRoundedWholePhraseWithOutline() {
        val options = LyricsOptions(
            enabled = true,
            lines = listOf(
                LyricLine(2.0, "Si eres el ángel que cuida mi camino"),
                LyricLine(6.0, "Oye guambrita querida, cariño"),
                LyricLine(10.0, "Besar tu boca quisiera"),
            ),
        )
        val geo = LyricsLogic.geometry(options, bpm = 132.3, durationSec = 40.0)!!
        // Pool reutilizado: pocos objetos, eventos con contorno + relleno.
        assertTrue(geo.environment.isNotEmpty())
        assertTrue(geo.environment.size < 1200)
        assertEquals(geo.environment.size, geo.materials.fields.size)
        assertTrue(geo.customEvents.isNotEmpty())
        assertEquals(0, geo.customEvents.size % 2)
        val colors = geo.customEvents.map {
            val c = it.obj("d")!!.array("color")!![0] as dev.saberlights.core.json.JsonArray
            (c[0] as dev.saberlights.core.json.JsonNumber).double
        }.toSet()
        // Amarillo fuerte actual, gris oscuro próxima y contorno casi negro.
        assertTrue(3.5 in colors)
        assertTrue(0.45 in colors)
        assertTrue(0.01 in colors)
        for (e in geo.customEvents) {
            val d = e.obj("d")!!
            val pos = d.array("position")!![0] as dev.saberlights.core.json.JsonArray
            val x = (pos[0] as dev.saberlights.core.json.JsonNumber).double
            val y = (pos[1] as dev.saberlights.core.json.JsonNumber).double
            val z = (pos[2] as dev.saberlights.core.json.JsonNumber).double
            assertTrue("x fuera de vista: $x", x in -6.6..6.6)
            assertTrue("y fuera de vista: $y", y in 5.0..10.2)
            assertTrue("z no es el fondo validado: $z", z == 72.0 || z == 72.35)
        }
        // Colores personalizados: cian actual y rosa siguiente.
        val custom = LyricsLogic.geometry(
            options.copy(
                currentColor = dev.saberlights.core.map.Rgb(0f, 1f, 1f),
                nextColor = dev.saberlights.core.map.Rgb(1f, 0f, 0.5f),
            ),
            bpm = 132.3, durationSec = 40.0,
        )!!
        val customColors = custom.customEvents.map {
            val c = it.obj("d")!!.array("color")!![0] as dev.saberlights.core.json.JsonArray
            (c[0] as dev.saberlights.core.json.JsonNumber).double to
                (c[2] as dev.saberlights.core.json.JsonNumber).double
        }.toSet()
        assertTrue((0.0 to 3.5) in customColors)
        assertTrue((1.0 to 0.5) in customColors)
        // Sin activar, no se genera nada.
        assertNull(
            LyricsLogic.geometry(options.copy(enabled = false), 132.3, 40.0)
        )
    }

    @Test
    fun handwrittenStyleAlsoGeneratesGeometry() {
        val options = LyricsOptions(
            enabled = true,
            style = LyricsStyle.HANDWRITTEN,
            lines = listOf(LyricLine(2.0, "Hola Jonathan")),
        )
        val geo = LyricsLogic.geometry(options, bpm = 120.0, durationSec = 30.0)!!
        assertTrue(geo.customEvents.size > 50)
    }
}

class LyricsPositionTest {

    @Test
    fun phrasesDoNotOverlapAndBackgroundIsStatic() {
        val options = LyricsOptions(
            enabled = true,
            lines = listOf(
                LyricLine(2.0, "Primera frase entera"),
                LyricLine(6.0, "Segunda frase entera"),
                LyricLine(10.0, "Tercera frase entera"),
            ),
        )
        val bpm = 120.0
        val geo = LyricsLogic.geometry(options, bpm, durationSec = 30.0)!!
        assertTrue(geo.customEvents.isNotEmpty())
        // Ningún evento invade el inicio de la frase siguiente.
        val starts = listOf(2.0, 6.0, 10.0).map { it * bpm / 60.0 }
        for (e in geo.customEvents) {
            val b = e.double("b")!!
            val d = e.obj("d")!!.double("duration")!!
            val nextStart = starts.firstOrNull { it > b + 0.5 } ?: continue
            assertTrue("solape: b=$b d=$d siguiente=$nextStart", b + d < nextStart)
        }
        // Frase entera, sin trocear: el evento lleva la frase completa
        // como actual y la siguiente completa debajo.
        val events = LyricsLogic.displayEvents(options.lines, 30.0)
        assertEquals("Primera frase entera", events[0].current)
        assertEquals("Segunda frase entera", events[0].next)
    }

    @Test
    fun sidesAndApproachingAlsoGenerate() {
        val lines = listOf(LyricLine(2.0, "Hola Jonathan"), LyricLine(6.0, "Segunda frase"))
        for (position in LyricsPosition.entries) {
            val geo = LyricsLogic.geometry(
                LyricsOptions(enabled = true, position = position, lines = lines),
                bpm = 120.0, durationSec = 30.0,
            )
            assertTrue("$position sin geometría", geo != null && geo.customEvents.isNotEmpty())
        }
    }
}
