package dev.saberlights.core

import dev.saberlights.core.json.Json
import dev.saberlights.core.map.InfoDat
import dev.saberlights.core.map.MapFormat
import dev.saberlights.core.map.MapPackage
import dev.saberlights.core.map.UnsupportedMapException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ScenarioManagerTest {

    private fun info(
        environment: String = "BigMirrorEnvironment",
        extraRoot: String = "",
        difficulties: String = """
            {"_difficulty":"Expert","_difficultyRank":7,"_beatmapFilename":"ExpertStandard.dat",
             "_noteJumpMovementSpeed":16,"_noteJumpStartBeatOffset":0}
        """,
    ): String = """
        {"_version":"2.0.0","_songName":"Canción comunidad","_songAuthorName":"Alguien",
         "_beatsPerMinute":120,"_songFilename":"song.egg","_coverImageFilename":"cover.jpg",
         "_environmentName":"$environment","_allDirectionsEnvironmentName":"GlassDesertEnvironment"
         $extraRoot,
         "_difficultyBeatmapSets":[
           {"_beatmapCharacteristicName":"Standard","_difficultyBeatmaps":[$difficulties]}
         ]}
    """.trimIndent()

    private fun pkg(infoText: String, vararg files: Pair<String, String>): MapPackage {
        val map = mutableMapOf<String, ByteArray>(
            "Info.dat" to infoText.toByteArray(),
            "song.egg" to ByteArray(8),
        )
        for ((name, text) in files) map[name] = text.toByteArray()
        return MapPackage.fromFiles(map)
    }

    private val v3Chroma = """
        {"version":"3.3.0","colorNotes":[{"b":1,"x":1,"y":0,"c":0,"d":1}],
         "basicBeatmapEvents":[{"b":2,"et":1,"i":5,"f":1}],
         "customData":{"environment":[{"id":"Ring","lookupMethod":"Contains","active":false}],
                       "materials":{"mat":{"shader":"Standard"}}}}
    """.trimIndent()

    private val v2Chroma = """
        {"_version":"2.6.0","_notes":[{"_time":1,"_lineIndex":1,"_lineLayer":0,"_type":0,"_cutDirection":1}],
         "_events":[],
         "_customData":{"_environment":[{"_id":"Ring","_lookupMethod":"Contains","_active":false}],
                        "_materials":{"mat":{"_shader":"Standard"}}}}
    """.trimIndent()

    @Test
    fun `extrae escenario oficial como favorito`() {
        val p = pkg(info(), "ExpertStandard.dat" to """{"version":"3.3.0","colorNotes":[]}""")
        val s = ScenarioManager.extract(p, id = "1")
        assertEquals(ScenarioKind.OFFICIAL, s.kind)
        assertEquals("BigMirrorEnvironment", s.baseEnvironment)
        assertEquals("GlassDesertEnvironment", s.allDirectionsEnvironment)
        assertEquals("Canción comunidad", s.sourceSong)
        assertNull(s.environmentData)
        assertTrue(s.warnings.isEmpty())
    }

    @Test
    fun `extrae escenario Chroma v3 con materiales`() {
        val p = pkg(info(), "ExpertStandard.dat" to v3Chroma)
        val s = ScenarioManager.extract(p, id = "1")
        assertEquals(ScenarioKind.CHROMA, s.kind)
        assertEquals(MapFormat.V3, s.chromaFormat)
        assertEquals("Canción comunidad", s.name)
        assertTrue(Json.write(s.environmentData!!).contains("Ring"))
        assertTrue(Json.write(s.materialsData!!).contains("Standard"))
    }

    @Test
    fun `extrae escenario Chroma v2 y avisa animaciones y Vivify`() {
        val difficulties = """
            {"_difficulty":"Expert","_difficultyRank":7,"_beatmapFilename":"ExpertStandard.dat",
             "_noteJumpMovementSpeed":16,"_noteJumpStartBeatOffset":0,
             "_customData":{"_requirements":["Vivify"],"_environmentRemoval":["Ring"]}}
        """
        val animated = v2Chroma.replace(
            "\"_active\":false", "\"_active\":false,\"_track\":\"anim\""
        )
        val p = pkg(info(difficulties = difficulties), "ExpertStandard.dat" to animated)
        val s = ScenarioManager.extract(p, id = "1")
        assertEquals(ScenarioKind.CHROMA, s.kind)
        assertEquals(MapFormat.V2, s.chromaFormat)
        assertTrue(Json.write(s.environmentRemoval!!).contains("Ring"))
        assertTrue(s.warnings.any { it.contains("animaciones") })
        assertTrue(s.warnings.any { it.contains("Vivify") })
    }

    @Test
    fun `extrae plataforma plat con aviso de PC`() {
        val p = pkg(
            info(
                extraRoot = ""","_customData":{"_customEnvironment":"MiPlataforma","_customEnvironmentHash":"abc"}"""
            ),
            "ExpertStandard.dat" to """{"version":"3.3.0","colorNotes":[]}""",
        )
        val s = ScenarioManager.extract(p, id = "1")
        assertEquals(ScenarioKind.PLATFORM, s.kind)
        assertEquals("MiPlataforma", s.customEnvironment)
        assertEquals("abc", s.customEnvironmentHash)
        assertTrue(s.warnings.any { it.contains(".plat") && it.contains("Quest") })
    }

    @Test
    fun `deduplica variantes y guarda la de la dificultad mas alta`() {
        val difficulties = """
            {"_difficulty":"Hard","_difficultyRank":5,"_beatmapFilename":"HardStandard.dat",
             "_noteJumpMovementSpeed":12,"_noteJumpStartBeatOffset":0},
            {"_difficulty":"ExpertPlus","_difficultyRank":9,"_beatmapFilename":"ExpertPlusStandard.dat",
             "_noteJumpMovementSpeed":18,"_noteJumpStartBeatOffset":0},
            {"_difficulty":"Expert","_difficultyRank":7,"_beatmapFilename":"ExpertStandard.dat",
             "_noteJumpMovementSpeed":16,"_noteJumpStartBeatOffset":0}
        """
        val variantA = v3Chroma
        val variantB = v3Chroma.replace("Ring", "Tunnel")
        val p = pkg(
            info(difficulties = difficulties),
            "HardStandard.dat" to variantA,
            "ExpertStandard.dat" to variantA,
            "ExpertPlusStandard.dat" to variantB,
        )
        val s = ScenarioManager.extract(p, id = "1")
        assertTrue(Json.write(s.environmentData!!).contains("Tunnel"))
        assertTrue(s.warnings.any { it.contains("2 variantes") && it.contains("ExpertPlus") })
    }

    @Test
    fun `aplica Chroma v3 a Info y dificultades sin tocar notas ni luces`() {
        val source = pkg(info(), "ExpertStandard.dat" to v3Chroma)
        val scenario = ScenarioManager.extract(source, id = "1")

        val target = pkg(
            info(environment = "NiceEnvironment"),
            "ExpertStandard.dat" to """
                {"version":"3.3.0","colorNotes":[{"b":4,"x":2,"y":1,"c":1,"d":0}],
                 "basicBeatmapEvents":[{"b":4,"et":0,"i":1,"f":1}],
                 "customData":{"environment":[{"id":"Viejo"}]}}
            """.trimIndent(),
        )
        val result = ScenarioManager.apply(target, scenario)

        val info = target.readInfo()
        assertEquals("BigMirrorEnvironment", info.environment)
        assertEquals("GlassDesertEnvironment", info.allDirectionsEnvironment)
        assertEquals(listOf("Expert"), result.chromaAppliedTo)
        assertTrue(result.chromaSkipped.isEmpty())
        assertTrue(result.warnings.any { it.contains("Chroma") })

        val diff = Json.parseObject(target.text("ExpertStandard.dat"))
        val cd = diff.obj("customData")!!
        assertTrue(Json.write(cd["environment"]!!).contains("Ring"))
        assertFalse(Json.write(cd["environment"]!!).contains("Viejo"))
        assertTrue(Json.write(cd["materials"]!!).contains("Standard"))
        // Notas y luces intactas
        assertEquals(1, diff.array("colorNotes")!!.size)
        assertEquals(4.0, diff.array("colorNotes")!![0].let {
            (it as dev.saberlights.core.json.JsonObject).double("b")
        })
        assertEquals(1, diff.array("basicBeatmapEvents")!!.size)

        // Chroma en _suggestions, una sola vez aunque se aplique dos veces
        ScenarioManager.apply(target, scenario)
        val entry = target.readInfo().root.array("_difficultyBeatmapSets")!![0]
            .let { it as dev.saberlights.core.json.JsonObject }
            .array("_difficultyBeatmaps")!![0]
            .let { it as dev.saberlights.core.json.JsonObject }
        val suggestions = entry.obj("_customData")!!.array("_suggestions")!!
        assertEquals(1, suggestions.size)
        assertEquals(
            "Chroma",
            (suggestions[0] as dev.saberlights.core.json.JsonString).value,
        )
    }

    @Test
    fun `formato distinto solo aplica la base y avisa`() {
        val source = pkg(info(), "ExpertStandard.dat" to v2Chroma)
        val scenario = ScenarioManager.extract(source, id = "1")
        assertEquals(MapFormat.V2, scenario.chromaFormat)

        val target = pkg(
            info(environment = "NiceEnvironment"),
            "ExpertStandard.dat" to """{"version":"3.3.0","colorNotes":[]}""",
        )
        val result = ScenarioManager.apply(target, scenario)
        assertEquals("BigMirrorEnvironment", target.readInfo().environment)
        assertTrue(result.chromaAppliedTo.isEmpty())
        assertEquals(listOf("Expert"), result.chromaSkipped)
        assertTrue(result.warnings.any { it.contains("otro formato") })
        val diff = Json.parseObject(target.text("ExpertStandard.dat"))
        assertNull(diff.obj("customData")?.get("environment"))

        val preWarnings = ScenarioManager.warningsFor(scenario, listOf(MapFormat.V3))
        assertTrue(preWarnings.any { it.contains("no se puede convertir") })
    }

    @Test
    fun `aplicar oficial quita el Chroma anterior y la plataforma`() {
        val target = pkg(
            info(extraRoot = ""","_customData":{"_customEnvironment":"Plat","_customEnvironmentHash":"x"}"""),
            "ExpertStandard.dat" to v3Chroma,
        )
        val official = SavedScenario.official("TriangleEnvironment", "Triangle")
        ScenarioManager.apply(target, official)
        val info = target.readInfo()
        assertEquals("TriangleEnvironment", info.environment)
        assertNull(info.root.obj("_customData")?.string("_customEnvironment"))
        val diff = Json.parseObject(target.text("ExpertStandard.dat"))
        assertNull(diff.obj("customData")?.get("environment"))
        assertNull(diff.obj("customData")?.get("materials"))
    }

    @Test
    fun `nunca escribe una base no oficial`() {
        val target = pkg(info(), "ExpertStandard.dat" to """{"version":"3.3.0","colorNotes":[]}""")
        val bad = SavedScenario(
            id = "x", name = "Raro", sourceSong = "?", kind = ScenarioKind.CHROMA,
            baseEnvironment = "MiEntornoInventado",
            chromaFormat = MapFormat.V3,
            environmentData = Json.parse("""[{"id":"Ring"}]"""),
        )
        try {
            ScenarioManager.apply(target, bad)
            fail("debió rechazar la base no oficial")
        } catch (e: UnsupportedMapException) {
            assertTrue(e.message!!.contains("no es un entorno oficial"))
        }
        assertEquals("BigMirrorEnvironment", target.readInfo().environment)
        assertFalse(InfoDat.isOfficialEnvironment("MiEntornoInventado"))
    }

    @Test
    fun `codec de la coleccion ida y vuelta y borrado`() {
        val source = pkg(info(), "ExpertStandard.dat" to v3Chroma)
        val chroma = ScenarioManager.extract(source, id = "a", name = "Mi escenario")
        val official = SavedScenario.official("NiceEnvironment", "Nice", id = "b")
        val list = listOf(chroma, official)

        val decoded = ScenariosCodec.decode(ScenariosCodec.encode(list))
        assertEquals(2, decoded.size)
        assertEquals("Mi escenario", decoded[0].name)
        assertEquals(ScenarioKind.CHROMA, decoded[0].kind)
        assertEquals(MapFormat.V3, decoded[0].chromaFormat)
        assertEquals(
            Json.write(chroma.environmentData!!),
            Json.write(decoded[0].environmentData!!),
        )
        assertEquals("NiceEnvironment", decoded[1].baseEnvironment)

        val afterDelete = decoded.withoutScenario("a")
        assertEquals(listOf("b"), afterDelete.map { it.id })
        assertTrue(ScenariosCodec.decode("no es json").isEmpty())
        assertTrue(ScenariosCodec.decode("""{"version":99,"scenarios":[]}""").isEmpty())
    }

    @Test
    fun `clonado profundo aisla el escenario del mapa de origen`() {
        val source = pkg(info(), "ExpertStandard.dat" to v3Chroma)
        val scenario = ScenarioManager.extract(source, id = "1")
        val target = pkg(info(), "ExpertStandard.dat" to """{"version":"3.3.0","colorNotes":[]}""")
        ScenarioManager.apply(target, scenario)
        // Mutar el mapa destino no toca el escenario guardado
        val diff = Json.parseObject(target.text("ExpertStandard.dat"))
        val env = diff.obj("customData")!!.array("environment")!!
        (env[0] as dev.saberlights.core.json.JsonObject)["id"] =
            dev.saberlights.core.json.JsonString("Cambiado")
        assertTrue(Json.write(scenario.environmentData!!).contains("Ring"))
        assertFalse(Json.write(scenario.environmentData!!).contains("Cambiado"))
    }
}
