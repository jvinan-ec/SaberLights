package dev.saberlights.core

import dev.saberlights.core.json.Json
import dev.saberlights.core.json.JsonObject
import dev.saberlights.core.map.MapPackage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsManagerTest {

    private fun installedSong(): MapPackage {
        val info = """
            {"_version":"2.0.0","_songName":"Rosas","_songAuthorName":"La Oreja de Van Gogh",
             "_beatsPerMinute":120,"_songFilename":"song.egg","_coverImageFilename":"cover.jpg",
             "_environmentName":"OriginsEnvironment","_songTimeOffset":0,
             "_difficultyBeatmapSets":[{"_beatmapCharacteristicName":"Standard",
               "_difficultyBeatmaps":[
                 {"_difficulty":"Normal","_difficultyRank":3,"_beatmapFilename":"NormalStandard.dat",
                  "_noteJumpMovementSpeed":12,"_noteJumpStartBeatOffset":0,
                  "_customData":{"_requirements":["Mapping Extensions"]}},
                 {"_difficulty":"Expert","_difficultyRank":7,"_beatmapFilename":"ExpertStandard.dat",
                  "_noteJumpMovementSpeed":16,"_noteJumpStartBeatOffset":0}
               ]}]}
        """.trimIndent()
        fun diff(notes: Int) = """
            {"version":"3.3.0","bpmEvents":[],"rotationEvents":[],
             "colorNotes":[${(0 until notes).joinToString(",") { """{"b":${it * 2},"x":1,"y":0,"a":0,"c":0,"d":1}""" }}],
             "bombNotes":[],"obstacles":[],"sliders":[],"burstSliders":[],"waypoints":[],
             "basicBeatmapEvents":[{"b":0,"et":0,"i":5,"f":1}],
             "colorBoostBeatmapEvents":[],"lightColorEventBoxGroups":[],
             "lightRotationEventBoxGroups":[],"lightTranslationEventBoxGroups":[],
             "basicEventTypesWithKeywords":{},"useNormalEventsAsCompatibleEvents":true,
             "customData":{"environment":[{"id":"Ring","lookupMethod":"Contains","track":"escenario"}],
                           "materials":{"matEscenario":{"color":[1,0,0,1],"shader":"Standard","track":"escenario"}}}}
        """.trimIndent()
        return MapPackage.fromFiles(
            mapOf(
                "Info.dat" to info.toByteArray(),
                "NormalStandard.dat" to diff(3).toByteArray(),
                "ExpertStandard.dat" to diff(5).toByteArray(),
                "song.egg" to byteArrayOf(1, 2, 3),
                "cover.jpg" to byteArrayOf(4, 5),
            )
        )
    }

    private fun options(text: String = "Quisiera ser el aire") = LyricsOptions(
        enabled = true,
        lines = listOf(LyricLine(2.0, text), LyricLine(6.0, "Que respiras cada día")),
    )

    private fun requirements(pkg: MapPackage): List<List<String>> {
        val root = Json.parseObject(pkg.text("Info.dat"))
        return root.array("_difficultyBeatmapSets")!!.flatMap { set ->
            (set as JsonObject).array("_difficultyBeatmaps")!!.map { d ->
                (d as JsonObject).obj("_customData")?.array("_requirements")
                    ?.mapNotNull { (it as? dev.saberlights.core.json.JsonString)?.value }
                    .orEmpty()
            }
        }
    }

    @Test
    fun applyToInstalledKeepsNotesLightsAndScenario() {
        val pkg = installedSong()
        assertFalse(LyricsManager.hasLyrics(pkg))
        val result = LyricsManager.apply(pkg, options(), durationSec = 40.0)
        assertEquals(listOf("Normal", "Expert"), result.applied)
        assertTrue(result.skippedV2.isEmpty())
        assertFalse(result.hadPrevious)
        assertTrue(LyricsManager.hasLyrics(pkg))
        for (file in listOf("NormalStandard.dat", "ExpertStandard.dat")) {
            val diff = Json.parseObject(pkg.text(file))
            assertTrue(diff.array("colorNotes")!!.isNotEmpty())
            assertEquals(1, diff.array("basicBeatmapEvents")!!.size)
            val cd = diff.obj("customData")!!
            // El escenario que ya tenía sigue ahí junto a la letra.
            assertTrue(cd.array("environment")!!.any {
                (it as JsonObject).string("track") == "escenario"
            })
            assertTrue(cd.obj("materials")!!.containsKey("matEscenario"))
            assertTrue(cd.array("customEvents")!!.isNotEmpty())
        }
        // Requisitos declarados sin perder los que ya hubiera.
        val reqs = requirements(pkg)
        assertTrue(reqs.all { "Chroma" in it && "Noodle Extensions" in it })
        assertTrue("Mapping Extensions" in reqs[0])
    }

    @Test
    fun reapplyReplacesWithoutDuplicatingAndRemoveCleans() {
        val pkg = installedSong()
        LyricsManager.apply(pkg, options(), durationSec = 40.0)
        val firstEvents = Json.parseObject(pkg.text("ExpertStandard.dat"))
            .obj("customData")!!.array("customEvents")!!.size
        val again = LyricsManager.apply(pkg, options("Otra frase distinta"), durationSec = 40.0)
        assertTrue(again.hadPrevious)
        val secondEvents = Json.parseObject(pkg.text("ExpertStandard.dat"))
            .obj("customData")!!.array("customEvents")!!.size
        assertTrue(secondEvents <= firstEvents * 2)
        val envTracks = Json.parseObject(pkg.text("ExpertStandard.dat"))
            .obj("customData")!!.array("environment")!!
            .mapNotNull { (it as JsonObject).string("track") }
        assertEquals(envTracks.size, envTracks.distinct().size)

        val removed = LyricsManager.remove(pkg)
        assertEquals(listOf("Normal", "Expert"), removed.applied)
        assertFalse(LyricsManager.hasLyrics(pkg))
        val reqs = requirements(pkg)
        assertTrue(reqs.none { "Chroma" in it || "Noodle Extensions" in it })
        assertTrue("Mapping Extensions" in reqs[0])
        // Notas, luces y escenario intactos tras quitar.
        val diff = Json.parseObject(pkg.text("ExpertStandard.dat"))
        assertEquals(5, diff.array("colorNotes")!!.size)
        assertEquals(1, diff.array("basicBeatmapEvents")!!.size)
        assertTrue(diff.obj("customData")!!.array("environment")!!.any {
            (it as JsonObject).string("track") == "escenario"
        })
    }
}
