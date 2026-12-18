package dev.saberlights.core

import dev.saberlights.core.map.CoverColors
import dev.saberlights.core.map.EnvironmentCatalog
import dev.saberlights.core.map.InfoDat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class EnvironmentCatalogTest {

    @Test
    fun catalogHas24OfficialEnvironments() {
        assertEquals(24, EnvironmentCatalog.ALL.size)
        assertEquals(24, EnvironmentCatalog.IDS.size)
        assertEquals(InfoDat.OFFICIAL_ENVIRONMENTS, EnvironmentCatalog.IDS)
        // Los clásicos de siempre siguen los primeros.
        assertEquals("BigMirrorEnvironment", EnvironmentCatalog.ALL.first().id)
        assertEquals("GlassDesertEnvironment", EnvironmentCatalog.ALL.last().id)
        assertEquals("K/DA", EnvironmentCatalog.labelFor("KDAEnvironment"))
        assertEquals("Spooky", EnvironmentCatalog.labelFor("HalloweenEnvironment"))
    }

    @Test
    fun everyEnvironmentHasBundledPreview() {
        // Los tests corren desde la raíz del módulo app.
        val assets = listOf(
            File("src/main/assets"),
            File("app/src/main/assets"),
        ).firstOrNull { it.isDirectory }
        assertNotNull("No se encontró la carpeta assets", assets)
        for (env in EnvironmentCatalog.ALL) {
            val file = File(assets, EnvironmentCatalog.previewAsset(env.id))
            assertTrue("Falta la vista previa de ${env.id}", file.isFile && file.length() > 1000)
        }
    }

    @Test
    fun savedScenarioResolvesBasePreview() {
        val chroma = SavedScenario(
            id = "x", name = "Mi escenario", sourceSong = "Canción",
            kind = ScenarioKind.CHROMA, baseEnvironment = "TriangleEnvironment",
        )
        assertTrue(chroma.baseEnvironment in EnvironmentCatalog.IDS)
        assertEquals(
            "env/TriangleEnvironment.b64",
            EnvironmentCatalog.previewAsset(chroma.baseEnvironment),
        )
    }

    private fun argb(r: Int, g: Int, b: Int): Int =
        (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    @Test
    fun coverColorsFromDominantHues() {
        // Mitad rojo, mitad azul: sables rojo y azul, visibles.
        val pixels = IntArray(64 * 64) { i ->
            if (i < 64 * 32) argb(220, 30, 40) else argb(30, 90, 230)
        }
        val colors = CoverColors.fromPixels(pixels)
        assertNotNull(colors)
        val (hueA, satA, valA) = colors!!.saberLeft.toHsv()
        val (hueB, _, _) = colors.saberRight.toHsv()
        // Los dos tonos de la portada, en el orden que mande su peso.
        val hues = listOf(hueA, hueB)
        assertTrue("un tono rojo en $hues", hues.any { it < 25f || it > 335f })
        assertTrue("un tono azul en $hues", hues.any { it in 200f..260f })
        assertTrue(satA >= 0.6f && valA >= 0.75f)
        assertEquals(colors.saberLeft, colors.lightLeft)
        assertEquals(colors.saberRight, colors.lightRight)
    }

    @Test
    fun coverColorsSingleHueUsesComplementary() {
        val pixels = IntArray(64 * 64) { argb(20, 200, 90) } // verde
        val colors = CoverColors.fromPixels(pixels)
        assertNotNull(colors)
        val hueA = colors!!.saberLeft.toHsv()[0]
        val hueB = colors.saberRight.toHsv()[0]
        val diff = kotlin.math.abs(hueA - hueB) % 360f
        assertTrue("complementario: $hueA vs $hueB", diff in 150f..210f)
    }

    @Test
    fun coverColorsRejectsGrayscale() {
        val pixels = IntArray(64 * 64) { i ->
            val v = 40 + (i % 180)
            argb(v, v, v)
        }
        assertNull(CoverColors.fromPixels(pixels))
        assertNull(CoverColors.fromPixels(IntArray(0)))
    }
}
