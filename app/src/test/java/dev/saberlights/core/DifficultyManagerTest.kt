package dev.saberlights.core

import dev.saberlights.core.audio.AudioFeatures
import dev.saberlights.core.lights.Intensity
import dev.saberlights.core.lights.LightOptions
import dev.saberlights.core.map.MapPackage
import dev.saberlights.core.mapping.MapDifficulty
import dev.saberlights.core.mapping.MapExtras
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class DifficultyManagerTest {

    private fun infoJson(standard: List<String>, extraSets: String = ""): String {
        val ranks = mapOf("Easy" to 1, "Normal" to 3, "Hard" to 5, "Expert" to 7, "ExpertPlus" to 9)
        val beatmaps = standard.joinToString(",") { d ->
            """{"_difficulty":"$d","_difficultyRank":${ranks[d]},"_beatmapFilename":"${d}Standard.dat","_noteJumpMovementSpeed":12,"_noteJumpStartBeatOffset":0,"_environmentNameIdx":0}"""
        }
        return """
            {"_version":"2.1.0","_songName":"Prueba","_songAuthorName":"Alguien",
             "_beatsPerMinute":120,"_songTimeOffset":0,"_songFilename":"song.egg",
             "_coverImageFilename":"cover.jpg","_environmentName":"BigMirrorEnvironment",
             "_environmentNames":["BigMirrorEnvironment"],
             "_difficultyBeatmapSets":[
               {"_beatmapCharacteristicName":"Standard","_difficultyBeatmaps":[$beatmaps]}
               $extraSets
             ]}
        """.trimIndent()
    }

    private fun pkgWith(standard: List<String>, extraSets: String = ""): MapPackage {
        val files = mutableMapOf<String, ByteArray>(
            "Info.dat" to infoJson(standard, extraSets).toByteArray(),
            "song.egg" to ByteArray(16),
        )
        for (d in standard) files["${d}Standard.dat"] = """{"version":"3.0.0"}""".toByteArray()
        return MapPackage.fromFiles(files)
    }

    private fun silentFeatures(): AudioFeatures {
        val frames = 4000
        return AudioFeatures(
            sampleRate = 22050,
            hopSize = 512,
            onset = FloatArray(frames) { if (it % 43 == 0) 1f else 0.01f },
            rms = FloatArray(frames) { 0.5f },
            low = FloatArray(frames) { 0.5f },
            durationSec = frames * 512.0 / 22050,
        )
    }

    @Test
    fun planDetectsPresentMissingAndOtherSets() {
        val pkg = pkgWith(
            listOf("Hard", "Expert"),
            extraSets = """,{"_beatmapCharacteristicName":"360Degree","_difficultyBeatmaps":[
                {"_difficulty":"Expert","_difficultyRank":7,"_beatmapFilename":"Expert360.dat",
                 "_noteJumpMovementSpeed":16,"_noteJumpStartBeatOffset":0}]}""",
        )
        val plan = DifficultyManager.plan(pkg.readInfo())
        assertEquals(listOf(MapDifficulty.HARD, MapDifficulty.EXPERT), plan.present)
        assertEquals(
            listOf(MapDifficulty.EASY, MapDifficulty.NORMAL, MapDifficulty.EXPERT_PLUS),
            plan.missing,
        )
        assertEquals(listOf("360Degree"), plan.otherCharacteristics)
    }

    @Test
    fun addDifficultiesUpdatesInfoAndKeepsExistingAndOtherSets() {
        val pkg = pkgWith(
            listOf("Hard", "Expert"),
            extraSets = """,{"_beatmapCharacteristicName":"Lawless","_difficultyBeatmaps":[
                {"_difficulty":"ExpertPlus","_difficultyRank":9,"_beatmapFilename":"ExpertPlusLawless.dat",
                 "_noteJumpMovementSpeed":18,"_noteJumpStartBeatOffset":0}]}""",
        )
        val hardBefore = pkg.bytes("HardStandard.dat").copyOf()
        val stats = DifficultyManager.addDifficulties(
            pkg,
            listOf(MapDifficulty.EASY, MapDifficulty.EXPERT_PLUS),
            silentFeatures(),
            MapExtras(),
            LightOptions(Intensity.NORMAL),
        )
        assertEquals(2, stats.size)
        val info = pkg.readInfo()
        val plan = DifficultyManager.plan(info)
        assertEquals(
            listOf(
                MapDifficulty.EASY, MapDifficulty.HARD,
                MapDifficulty.EXPERT, MapDifficulty.EXPERT_PLUS,
            ),
            plan.present,
        )
        assertEquals(listOf(MapDifficulty.NORMAL), plan.missing)
        assertEquals(listOf("Lawless"), plan.otherCharacteristics)
        assertTrue(pkg.has("EasyStandard.dat"))
        assertTrue(pkg.has("ExpertPlusStandard.dat"))
        assertTrue(hardBefore.contentEquals(pkg.bytes("HardStandard.dat")))
        // La entrada nueva hereda el índice de entorno de una existente.
        assertTrue(info.toJsonString().contains("\"_environmentNameIdx\":0"))
    }

    @Test
    fun addExistingDifficultyIsRejected() {
        val pkg = pkgWith(listOf("Hard"))
        try {
            DifficultyManager.addDifficulties(
                pkg, listOf(MapDifficulty.HARD), silentFeatures(),
                MapExtras(), LightOptions(Intensity.NORMAL),
            )
            fail("Debería rechazar una dificultad ya presente")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("ya tiene"))
        }
    }

    @Test
    fun removeDifficultiesUpdatesInfoAndDeletesFiles() {
        val pkg = pkgWith(listOf("Easy", "Hard", "Expert"))
        val removed = DifficultyManager.removeDifficulties(pkg, listOf(MapDifficulty.EASY))
        assertEquals(listOf("EasyStandard.dat"), removed)
        assertFalse(pkg.has("EasyStandard.dat"))
        val plan = DifficultyManager.plan(pkg.readInfo())
        assertEquals(listOf(MapDifficulty.HARD, MapDifficulty.EXPERT), plan.present)
    }

    @Test
    fun removeAllDifficultiesIsRejected() {
        val pkg = pkgWith(listOf("Hard", "Expert"))
        try {
            DifficultyManager.removeDifficulties(
                pkg, listOf(MapDifficulty.HARD, MapDifficulty.EXPERT),
            )
            fail("Debería impedir quitar todas las dificultades")
        } catch (e: Exception) {
            assertTrue(e.message!!.contains("al menos una"))
        }
        // Y el mapa queda como estaba.
        assertEquals(2, DifficultyManager.plan(pkg.readInfo()).present.size)
        assertTrue(pkg.has("HardStandard.dat"))
    }

    @Test
    fun phaseShiftAndBpmReliability() {
        // 120 BPM: periodo 0,5 s. Golpe en 0,3 y offset del mapa 0,1 → fase 0,2.
        assertEquals(0.2, DifficultyManager.phaseShiftSec(0.3, 0.1, 120.0), 1e-9)
        assertEquals(0.4, DifficultyManager.phaseShiftSec(0.1, 0.2, 120.0), 1e-9)
        assertTrue(DifficultyManager.bpmLooksReliable(128.0, 127.0))
        assertTrue(DifficultyManager.bpmLooksReliable(128.0, 64.0))
        assertFalse(DifficultyManager.bpmLooksReliable(128.0, 100.0))
    }
}
