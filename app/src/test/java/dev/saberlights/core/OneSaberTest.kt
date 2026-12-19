package dev.saberlights.core

import dev.saberlights.core.audio.AudioAnalyzer
import dev.saberlights.core.audio.AudioFeatures
import dev.saberlights.core.json.Json
import dev.saberlights.core.json.JsonObject
import dev.saberlights.core.lights.Intensity
import dev.saberlights.core.lights.LightOptions
import dev.saberlights.core.map.MapColors
import dev.saberlights.core.map.MapPackage
import dev.saberlights.core.mapping.ArcChainGenerator
import dev.saberlights.core.mapping.MapBuilder
import dev.saberlights.core.mapping.MapDifficulty
import dev.saberlights.core.mapping.MapExtras
import dev.saberlights.core.mapping.NoteGenerator
import dev.saberlights.core.mapping.ObstacleGenerator
import dev.saberlights.core.mapping.SaberMode
import dev.saberlights.core.mapping.SongMeta
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/** Niveles con un solo sable (OneSaber). */
class OneSaberTest {

    @Test
    fun oneSaberNotesAreSingleColorPlayableAndLessDense() {
        val bpm = 128.0
        val f = song(bpm)
        for (d in MapDifficulty.entries) {
            val two = NoteGenerator().generate(f, bpm, d)
            val one = NoteGenerator(oneSaber = true).generate(f, bpm, d)
            val where = d.label
            assertTrue("$where: sin notas de un sable", one.isNotEmpty())
            assertTrue("$where: hay notas rojas", one.all { it.color == 1 })
            assertTrue(
                "$where: dobles o torres con un sable",
                one.groupBy { it.beat }.values.all { it.size == 1 },
            )
            assertEquals(
                "$where: ${NoteGenerator.validate(one, bpm, d, oneSaber = true)}",
                emptyList<String>(),
                NoteGenerator.validate(one, bpm, d, oneSaber = true),
            )
            assertTrue(
                "$where: un sable (${one.size}) no es menos denso que dos (${two.size})",
                one.size < two.size,
            )
            // Extras de un solo color y jugables sobre las notas de un sable.
            val flow = ArcChainGenerator().generate(one, bpm, f, d)
            assertTrue(flow.arcs.all { it.color == 1 } && flow.chains.all { it.color == 1 })
            assertEquals(
                "$where arcos/cadenas",
                emptyList<String>(),
                ArcChainGenerator.validate(one, flow, bpm, d),
            )
            val hz = ObstacleGenerator().generate(
                one, bpm, f, d, occupied = flow.chains.flatMap { it.links() },
            )
            val all = ArcChainGenerator.withLinks(one, flow)
            assertEquals(
                "$where paredes/bombas",
                emptyList<String>(),
                ObstacleGenerator.validate(all, hz, bpm),
            )
        }
    }

    @Test
    fun bothModesShareSongWithTwoSetsInInfoDat() {
        val bpm = 128.0
        val f = song(bpm)
        val difficulties = listOf(MapDifficulty.HARD, MapDifficulty.EXPERT)
        fun build(mode: SaberMode) = MapBuilder.build(
            SongMeta("Prueba", "Yo"), bpm, f, byteArrayOf(1, 2, 3), byteArrayOf(9),
            difficulties, LightOptions(), "BigMirrorEnvironment", MapColors.DEFAULT,
            saberMode = mode,
        )

        val both = build(SaberMode.BOTH)
        val pkg = MapPackage.fromZip(both.pkg.toZip())
        val info = pkg.readInfo()
        assertEquals(
            listOf("Standard", "Standard", "OneSaber", "OneSaber"),
            info.difficulties.map { it.characteristic },
        )
        assertEquals(
            listOf(
                "HardStandard.dat", "ExpertStandard.dat",
                "HardOneSaber.dat", "ExpertOneSaber.dat",
            ),
            info.difficulties.map { it.fileName },
        )
        assertTrue(info.difficulties.all { pkg.has(it.fileName) })
        assertEquals(4, both.stats.size)
        assertEquals(
            listOf("Standard", "Standard", "OneSaber", "OneSaber"),
            both.stats.map { it.characteristic },
        )
        // Un solo audio y una sola carátula para los dos modos.
        assertEquals(1, pkg.fileNames.count { it == "song.egg" })
        assertEquals(1, pkg.fileNames.count { it == "cover.png" })
        // Las notas del archivo OneSaber son todas azules.
        val root = Json.parseObject(pkg.text("ExpertOneSaber.dat"))
        val notes = root.array("colorNotes")!!.map { it as JsonObject }
        assertTrue(notes.isNotEmpty() && notes.all { it.int("c") == 1 })

        // Solo un sable: un único conjunto OneSaber.
        val onlyOne = build(SaberMode.ONE)
        assertEquals(
            listOf("OneSaber", "OneSaber"),
            onlyOne.pkg.readInfo().difficulties.map { it.characteristic },
        )
        // Solo dos sables: como hasta ahora.
        val onlyTwo = build(SaberMode.TWO)
        assertEquals(
            listOf("Standard", "Standard"),
            onlyTwo.pkg.readInfo().difficulties.map { it.characteristic },
        )
    }

    @Test
    fun addAndRemoveOneSaberDifficultiesOnInstalledMap() {
        val bpm = 128.0
        val f = song(bpm)
        val map = MapBuilder.build(
            SongMeta("Prueba", "Yo"), bpm, f, byteArrayOf(1), null,
            listOf(MapDifficulty.HARD), LightOptions(), "BigMirrorEnvironment",
            MapColors.DEFAULT,
        )
        val pkg = MapPackage.fromZip(map.pkg.toZip())
        val stats = DifficultyManager.addDifficulties(
            pkg, listOf(MapDifficulty.HARD, MapDifficulty.EXPERT), f,
            MapExtras(), LightOptions(Intensity.NORMAL), oneSaber = true,
        )
        assertEquals(listOf("OneSaber", "OneSaber"), stats.map { it.characteristic })
        var plan = DifficultyManager.plan(pkg.readInfo())
        assertEquals(listOf(MapDifficulty.HARD), plan.present)
        assertEquals(listOf(MapDifficulty.HARD, MapDifficulty.EXPERT), plan.oneSaberPresent)
        assertTrue(pkg.has("HardOneSaber.dat") && pkg.has("ExpertOneSaber.dat"))
        // OneSaber no cuenta como conjunto especial.
        assertEquals(emptyList<String>(), plan.otherCharacteristics)

        val removed = DifficultyManager.removeDifficulties(
            pkg, listOf(MapDifficulty.HARD), oneSaber = true,
        )
        assertEquals(listOf("HardOneSaber.dat"), removed)
        plan = DifficultyManager.plan(pkg.readInfo())
        assertEquals(listOf(MapDifficulty.HARD), plan.present)
        assertEquals(listOf(MapDifficulty.EXPERT), plan.oneSaberPresent)
    }

    // ---------- canción de prueba ----------

    private fun song(bpm: Double, sr: Int = 22050): AudioFeatures {
        val seconds = 90.0
        val n = (seconds * sr).toInt()
        val x = FloatArray(n)
        val half = 60.0 / bpm / 2
        var k = 0
        while (k * half < seconds - 3) {
            val t = k * half
            val s = (t * sr).toInt()
            val gain = if (k % 2 == 0) 1.0 else 0.45
            for (i in 0 until (0.12 * sr).toInt()) {
                val idx = s + i
                if (idx >= n) break
                val tt = i.toDouble() / sr
                x[idx] += (gain * exp(-tt * 30.0) * sin(2 * PI * 60.0 * tt)).toFloat()
            }
            k++
        }
        return AudioAnalyzer.analyze(x, sr)
    }
}
