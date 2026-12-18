package dev.saberlights.core

import dev.saberlights.core.audio.AudioAnalyzer
import dev.saberlights.core.lights.LightOptions
import dev.saberlights.core.mapping.Cut
import dev.saberlights.core.mapping.DanceParams
import dev.saberlights.core.mapping.DanceStyle
import dev.saberlights.core.mapping.MapBuilder
import dev.saberlights.core.mapping.MapDifficulty
import dev.saberlights.core.mapping.NoteGenerator
import dev.saberlights.core.mapping.ObstacleGenerator
import dev.saberlights.core.mapping.SongMeta
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

class DanceStyleTest {

    // ---------- Sin recomendación automática: elección manual ----------

    @Test
    fun savedAutomaticMigratesToNone() {
        // «AUTOMATIC» guardado por la v0.15.0/0.15.5 pasa a Sin estilo.
        assertEquals(DanceStyle.NONE, DanceStyle.fromName("AUTOMATIC"))
        assertEquals(DanceStyle.NONE, DanceStyle.fromName(null))
        assertEquals(DanceStyle.NONE, DanceStyle.fromName("no-existe"))
        assertEquals(DanceStyle.LATIN, DanceStyle.fromName("LATIN"))
        assertEquals(DanceStyle.NONE, DanceStyle.fromName("NONE"))
    }

    // ---------- Cada estilo cambia la generación ----------

    @Test
    fun paramsDifferPerStyle() {
        val fluid = DanceParams.of(DanceStyle.FLUID)
        val latin = DanceParams.of(DanceStyle.LATIN)
        val boxing = DanceParams.of(DanceStyle.BOXING)
        val aggressive = DanceParams.of(DanceStyle.AGGRESSIVE)
        assertTrue(fluid.crouchWalls < latin.crouchWalls)
        assertTrue(latin.horizontal > boxing.horizontal)
        assertTrue(latin.sideSteps)
        assertTrue(boxing.dodgeWalls > fluid.dodgeWalls)
        assertTrue(boxing.pure > fluid.pure)
        assertTrue(aggressive.density > fluid.density)
        assertTrue(aggressive.doubles > fluid.doubles)
        assertTrue(aggressive.stacks > boxing.stacks)
        assertEquals(DanceParams(), DanceParams.of(DanceStyle.NONE))
    }

    @Test
    fun stylesChangeNotesMeasurablyAndStayPlayable() {
        val sr = 22050
        val bpm = 128.0
        val f = AudioAnalyzer.analyze(drumLoop(bpm, sr, 90.0), sr)
        val d = MapDifficulty.EXPERT

        fun notes(style: DanceStyle) = NoteGenerator(11L, style).generate(f, bpm, d)
        val none = notes(DanceStyle.NONE)
        val fluid = notes(DanceStyle.FLUID)
        val latin = notes(DanceStyle.LATIN)
        val boxing = notes(DanceStyle.BOXING)
        val aggressive = notes(DanceStyle.AGGRESSIVE)

        for ((style, ns) in listOf(
            DanceStyle.NONE to none, DanceStyle.FLUID to fluid,
            DanceStyle.LATIN to latin, DanceStyle.BOXING to boxing,
            DanceStyle.AGGRESSIVE to aggressive,
        )) {
            assertTrue("${style.label}: sin notas", ns.isNotEmpty())
            assertEquals(
                "${style.label}: ${NoteGenerator.validate(ns, bpm, d)}",
                emptyList<String>(), NoteGenerator.validate(ns, bpm, d),
            )
        }

        // Densidad percibida: Agresivo pone más notas que Fluido.
        assertTrue(
            "agresivo ${aggressive.size} debería superar a fluido ${fluid.size}",
            aggressive.size > fluid.size,
        )
        // Latino: más cortes laterales que Boxeo.
        fun laterals(ns: List<dev.saberlights.core.mapping.ColorNote>) =
            ns.count { Cut.isHorizontal(it.dir) }.toDouble() / ns.size
        assertTrue(
            "latino laterales ${laterals(latin)} vs boxeo ${laterals(boxing)}",
            laterals(latin) > laterals(boxing),
        )
        // Boxeo: más cortes rectos y columnas interiores que Fluido.
        fun pure(ns: List<dev.saberlights.core.mapping.ColorNote>) =
            ns.count { Cut.isPure(it.dir) }.toDouble() / ns.size
        fun outer(ns: List<dev.saberlights.core.mapping.ColorNote>) =
            ns.count { it.x == 0 || it.x == 3 }.toDouble() / ns.size
        assertTrue("boxeo rectos ${pure(boxing)} vs fluido ${pure(fluid)}", pure(boxing) > pure(fluid))
        assertTrue("fluido exterior ${outer(fluid)} vs boxeo ${outer(boxing)}", outer(fluid) > outer(boxing))
        // Agresivo: más dobles (instantes con las dos manos) que Fluido.
        fun doubles(ns: List<dev.saberlights.core.mapping.ColorNote>) =
            ns.groupBy { it.beat }.values.count { g -> g.map { it.color }.toSet().size == 2 }
        assertTrue(
            "agresivo dobles ${doubles(aggressive)} vs fluido ${doubles(fluid)}",
            doubles(aggressive) > doubles(fluid),
        )
    }

    @Test
    fun stylesChangeWallsAndBombs() {
        val sr = 22050
        val bpm = 128.0
        val f = AudioAnalyzer.analyze(drumLoop(bpm, sr, 120.0), sr)
        val d = MapDifficulty.EXPERT_PLUS
        val notes = NoteGenerator(11L, DanceStyle.NONE).generate(f, bpm, d)

        fun hazards(style: DanceStyle) =
            ObstacleGenerator(23L, style).generate(notes, bpm, f, d)
        val fluid = hazards(DanceStyle.FLUID)
        val latin = hazards(DanceStyle.LATIN)
        val boxing = hazards(DanceStyle.BOXING)
        val aggressive = hazards(DanceStyle.AGGRESSIVE)

        for ((style, hz) in listOf(
            DanceStyle.FLUID to fluid, DanceStyle.LATIN to latin,
            DanceStyle.BOXING to boxing, DanceStyle.AGGRESSIVE to aggressive,
        )) {
            assertEquals(
                "${style.label}: ${ObstacleGenerator.validate(notes, hz, bpm)}",
                emptyList<String>(), ObstacleGenerator.validate(notes, hz, bpm),
            )
        }
        fun crouch(hz: dev.saberlights.core.mapping.Hazards) = hz.obstacles.count { it.isCrouch }
        fun dodge(hz: dev.saberlights.core.mapping.Hazards) =
            hz.obstacles.count { !it.isCrouch && (it.covers(1) || it.covers(2)) }
        assertTrue(
            "latino agacharse ${crouch(latin)} vs fluido ${crouch(fluid)}",
            crouch(latin) >= crouch(fluid),
        )
        assertTrue(
            "boxeo esquivar ${dodge(boxing)} vs fluido ${dodge(fluid)}",
            dodge(boxing) >= dodge(fluid),
        )
        assertTrue(
            "agresivo bombas ${aggressive.bombs.size} vs fluido ${fluid.bombs.size}",
            aggressive.bombs.size > fluid.bombs.size,
        )
    }

    @Test
    fun mapBuilderCarriesDanceStyleToAllDifficulties() {
        val sr = 22050
        val bpm = 128.0
        val f = AudioAnalyzer.analyze(drumLoop(bpm, sr, 40.0), sr)
        fun build(style: DanceStyle) = MapBuilder.build(
            SongMeta("Mi canción", "Yo"), bpm, f, byteArrayOf(1, 2, 3), byteArrayOf(9),
            MapDifficulty.entries, LightOptions(), "BigMirrorEnvironment", null,
            danceStyle = style,
        )
        val fluid = build(DanceStyle.FLUID)
        val aggressive = build(DanceStyle.AGGRESSIVE)
        assertEquals(5, aggressive.stats.size)
        assertTrue(aggressive.stats.all { it.notes > 0 })
        assertTrue(
            "agresivo debería dar más notas en total que fluido",
            aggressive.stats.sumOf { it.notes } > fluid.stats.sumOf { it.notes },
        )
    }

    private fun drumLoop(bpm: Double, sr: Int, seconds: Double): FloatArray {
        val n = (seconds * sr).toInt()
        val x = FloatArray(n)
        val rnd = java.util.Random(5)
        val half = 60.0 / bpm / 2
        var k = 0
        while (k * half < seconds - 3.0) {
            val start = ((k * half) * sr).toInt()
            for (i in 0 until (0.2 * sr).toInt()) {
                val idx = start + i
                if (idx >= n) break
                val t = i.toDouble() / sr
                var v = 0.3 * exp(-t * 120) * rnd.nextGaussian()
                if (k % 2 == 0) v += 0.9 * exp(-t * 30) * sin(2 * PI * 70 * t)
                if (k % 4 == 2) v += 0.6 * exp(-t * 25) * rnd.nextGaussian()
                x[idx] += v.toFloat()
            }
            k++
        }
        for (i in 0 until (n - 3 * sr)) x[i] += (0.05 * sin(2 * PI * 220 * i / sr)).toFloat()
        return x
    }
}
