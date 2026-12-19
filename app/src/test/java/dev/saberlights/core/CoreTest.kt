package dev.saberlights.core

import dev.saberlights.core.audio.AudioAnalyzer
import dev.saberlights.core.json.Json
import dev.saberlights.core.json.JsonObject
import dev.saberlights.core.lights.Intensity
import dev.saberlights.core.lights.LightOptions
import dev.saberlights.core.lights.LightShowGenerator
import dev.saberlights.core.map.ColorSlot
import dev.saberlights.core.map.DifficultyFile
import dev.saberlights.core.map.MapColors
import dev.saberlights.core.map.Rgb
import dev.saberlights.core.audio.TempoTracker
import dev.saberlights.core.mapping.MapBuilder
import dev.saberlights.core.mapping.MapDifficulty
import dev.saberlights.core.mapping.NoteGenerator
import dev.saberlights.core.mapping.SongMeta
import dev.saberlights.core.map.EventType
import dev.saberlights.core.map.MapFormat
import dev.saberlights.core.map.MapPackage
import dev.saberlights.core.map.NoteRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

class CoreTest {

    // ---------- JSON ----------

    @Test
    fun jsonRoundTripKeepsUntouchedNumbersAndOrder() {
        val src = """{"_version":"2.0.0","_notes":[{"_time":1.50,"_type":0}],"x":1e2,"s":"a\"bé"}"""
        val out = Json.write(Json.parse(src))
        assertEquals("""{"_version":"2.0.0","_notes":[{"_time":1.50,"_type":0}],"x":1e2,"s":"a\"bé"}""", out)
    }

    // ---------- Mapas ----------

    private val v2Diff = """
        {"_version":"2.0.0",
         "_notes":[{"_time":1,"_lineIndex":1,"_lineLayer":0,"_type":0,"_cutDirection":1},
                   {"_time":2,"_lineIndex":2,"_lineLayer":0,"_type":1,"_cutDirection":1},
                   {"_time":3,"_lineIndex":0,"_lineLayer":0,"_type":3,"_cutDirection":8}],
         "_obstacles":[],
         "_events":[{"_time":0,"_type":1,"_value":1},{"_time":4,"_type":14,"_value":3}]}
    """.trimIndent()

    private val v3Diff = """
        {"version":"3.2.0","colorNotes":[{"b":1,"x":1,"y":0,"c":0,"d":1},{"b":2,"x":2,"y":0,"c":1,"d":1}],
         "bombNotes":[],"basicBeatmapEvents":[{"b":0,"et":4,"i":1,"f":1},{"b":0,"et":100,"i":0,"f":0}],
         "colorBoostBeatmapEvents":[]}
    """.trimIndent()

    private val info = """
        {"_version":"2.0.0","_songName":"Prueba","_songAuthorName":"Yo","_beatsPerMinute":120,
         "_songFilename":"song.egg","_environmentName":"DefaultEnvironment",
         "_difficultyBeatmapSets":[{"_beatmapCharacteristicName":"Standard","_difficultyBeatmaps":[
           {"_difficulty":"Expert","_difficultyRank":7,"_beatmapFilename":"Expert.dat"},
           {"_difficulty":"Hard","_difficultyRank":5,"_beatmapFilename":"Hard.dat"}]}]}
    """.trimIndent()

    @Test
    fun readsNotesFromV2AndV3WithoutBombs() {
        val a = DifficultyFile.parse(v2Diff)
        assertEquals(MapFormat.V2, a.format)
        assertEquals(listOf(NoteRef(1.0, 0), NoteRef(2.0, 1)), a.notes())
        assertEquals(1, a.existingLightCount())

        val b = DifficultyFile.parse(v3Diff)
        assertEquals(MapFormat.V3, b.format)
        assertEquals(2, b.notes().size)
        assertEquals(1, b.existingLightCount())
    }

    @Test
    fun replaceLightsKeepsNonLightEvents() {
        val gen = LightShowGenerator()
        for (src in listOf(v2Diff, v3Diff)) {
            val d = DifficultyFile.parse(src)
            d.replaceLights(gen.generate(d.notes(), 120.0, null))
            val again = DifficultyFile.parse(d.toJsonString())
            val root = Json.parseObject(d.toJsonString())
            if (again.format == MapFormat.V2) {
                val types = root.array("_events")!!.map { (it as JsonObject).int("_type") }
                assertTrue("se conserva la rotación", 14 in types)
            } else {
                val types = root.array("basicBeatmapEvents")!!.map { (it as JsonObject).int("et") }
                assertTrue("se conserva el evento 100", 100 in types)
            }
            assertTrue(again.existingLightCount() > 5)
            assertEquals(2, again.notes().size)
        }
    }

    @Test
    fun zipInSubfolderIsFlattenedAndLit() {
        val zipBytes = zipOf(
            "Mi Cancion/Info.dat" to info,
            "Mi Cancion/Expert.dat" to v2Diff,
            "Mi Cancion/Hard.dat" to v3Diff,
            "Mi Cancion/song.egg" to "audio",
        )
        val pkg = MapPackage.fromZip(zipBytes)
        assertTrue(pkg.has("Info.dat"))
        val summary = LightPipeline.inspect(pkg)
        assertEquals(2, summary.difficulties.size)
        assertTrue(summary.classicEnvironment)

        val results = LightPipeline.applyLights(pkg, null, LightOptions(), environment = "BigMirrorEnvironment")
        assertEquals(2, results.size)
        val reread = MapPackage.fromZip(pkg.toZip())
        assertEquals(setOf("Info.dat", "Expert.dat", "Hard.dat", "song.egg"), reread.fileNames)
        assertEquals("BigMirrorEnvironment", reread.readInfo().environment)
    }

    @Test
    fun customColorsAreWrittenToInfoDat() {
        val zipBytes = zipOf("Info.dat" to info, "Expert.dat" to v2Diff, "Hard.dat" to v3Diff)
        val pkg = MapPackage.fromZip(zipBytes)
        val colors = MapColors.PRESETS.first { it.first == "Neón" }.second
        LightPipeline.applyLights(pkg, null, LightOptions(), environment = "NiceEnvironment", colors = colors)

        val root = Json.parseObject(MapPackage.fromZip(pkg.toZip()).text("Info.dat"))
        assertEquals("2.1.0", root.string("_version"))
        assertEquals("NiceEnvironment", root.string("_environmentName"))
        assertEquals("NiceEnvironment", (root.array("_environmentNames")!![0] as dev.saberlights.core.json.JsonString).value)
        val scheme = (root.array("_colorSchemes")!![0] as JsonObject)
        assertEquals(true, scheme.bool("useOverride"))
        val saberA = scheme.obj("colorScheme")!!.obj("saberAColor")!!
        assertEquals(1.0, saberA.double("r")!!, 1e-4)   // #FF00D4
        assertEquals(0.0, saberA.double("g")!!, 1e-4)
        assertEquals(1.0, saberA.double("a")!!, 1e-4)

        val diffs = (root.array("_difficultyBeatmapSets")!![0] as JsonObject).array("_difficultyBeatmaps")!!
        assertEquals(2, diffs.size)
        for (d in diffs) {
            d as JsonObject
            assertEquals(0, d.int("_beatmapColorSchemeIdx"))
            assertEquals(0, d.int("_environmentNameIdx"))
            assertTrue(d.obj("_customData")!!.containsKey("_envColorLeft"))
        }
        // Cambiar el entorno después mantiene la lista coherente
        val info2 = MapPackage.fromZip(pkg.toZip()).readInfo()
        info2.environment = "OriginsEnvironment"
        assertEquals("OriginsEnvironment", (info2.root.array("_environmentNames")!![0] as dev.saberlights.core.json.JsonString).value)
    }

    @Test
    fun colorsSerializeAndConvert() {
        val c = MapColors.PRESETS[3].second.with(ColorSlot.LIGHT_LEFT, Rgb.fromHsv(200f, 0.8f, 0.9f))
        // Se guarda con 8 bits por canal: la ida y vuelta conserva el mismo texto
        assertEquals(c.serialize(), MapColors.deserialize(c.serialize())!!.serialize())
        val hsv = Rgb.fromHex("#3366CC")!!.toHsv()
        assertEquals(220f, hsv[0], 0.5f)
        assertEquals("#3366CC", Rgb.fromHsv(hsv[0], hsv[1], hsv[2]).hex)
    }

    @Test
    fun beatSaberDefaultPalettesArePresent() {
        val byName = MapColors.PRESETS.toMap()
        // «Clásico» es The First del juego, con las luces exactas.
        assertEquals("#D91616", byName.getValue("Clásico").lightLeft.hex)
        assertEquals("#30ACFF", byName.getValue("Clásico").lightRight.hex)
        val game = listOf(
            "Origins", "K/DA", "Crab Rave", "Rocket", "Green Day", "Timbaland",
            "FitBeat", "Linkin Park", "BTS", "Kaleidoscope", "Interscope",
            "Skrillex", "Billie Eilish", "Spooky", "Lady Gaga", "Noir",
        )
        assertTrue(byName.keys.containsAll(game))
        // Sin duplicados y con boost propio donde el juego lo tiene.
        assertEquals(MapColors.PRESETS.size, byName.size)
        assertEquals("#E68AFF", byName.getValue("BTS").boostLeft.hex)
        assertEquals("#59CEFF", byName.getValue("BTS").boostRight.hex)
        // Todas se guardan y se recuperan igual (preferencias intactas).
        for ((_, preset) in MapColors.PRESETS) {
            assertEquals(preset.serialize(), MapColors.deserialize(preset.serialize())!!.serialize())
        }
    }

    // ---------- Mapas desde cero ----------

    @Test
    fun tempoTrackerFindsBpmAndPhase() {
        val sr = 22050
        val bpm = 123.0
        val offset = 0.37
        val f = AudioAnalyzer.analyze(drumLoop(bpm, offset, sr, 60.0), sr)
        val grid = TempoTracker.track(f, AudioAnalyzer.estimateBpm(f))
        assertEquals(bpm, grid.bpm, 0.01)
        assertEquals(offset, grid.offsetSec, 0.03)
        // tras añadir el silencio, el primer beat cae en un beat entero
        val shifted = (offset + grid.paddingSec) / grid.periodSec
        assertEquals(Math.round(shifted).toDouble(), shifted, 0.06)
    }

    @Test
    fun generatedNotesArePlayableAndScaleWithDifficulty() {
        val sr = 22050
        val bpm = 128.0
        val f = AudioAnalyzer.analyze(drumLoop(bpm, 0.0, sr, 90.0), sr)
        var lastCount = 0
        for (d in MapDifficulty.entries) {
            val notes = NoteGenerator().generate(f, bpm, d)
            assertTrue("${d.label}: sin notas", notes.isNotEmpty())
            assertEquals("${d.label}: ${NoteGenerator.validate(notes, bpm, d)}", emptyList<String>(), NoteGenerator.validate(notes, bpm, d))
            assertTrue("${d.label} debería tener más notas que la anterior", notes.size >= lastCount)
            // ninguna nota en los primeros 1.5 s ni en los 3 s de silencio del final
            assertTrue(notes.all { it.beat * 60 / bpm >= 1.5 - 1e-6 && it.beat * 60 / bpm <= 87.5 })
            lastCount = notes.size
        }
    }

    @Test
    fun hardAndExpertHaveVariety() {
        val sr = 22050
        val bpm = 128.0
        val f = AudioAnalyzer.analyze(drumLoop(bpm, 0.0, sr, 120.0), sr)
        for (d in listOf(MapDifficulty.HARD, MapDifficulty.EXPERT, MapDifficulty.EXPERT_PLUS)) {
            val notes = NoteGenerator().generate(f, bpm, d)
            val v = NoteGenerator.variety(notes)
            assertTrue("${d.label}: usa pocas casillas $v", v["celdas"]!! >= 9.0)
            assertTrue("${d.label}: notas poco variadas $v", v["entropíaNotas"]!! >= 4.6)
            assertTrue("${d.label}: sin cortes laterales $v", v["laterales%"]!! > 0.0)
            assertTrue("${d.label}: sin fila de arriba $v", v["filaArriba%"]!! >= 10.0)
            assertEquals(emptyList<String>(), NoteGenerator.validate(notes, bpm, d))
        }
    }

    @Test
    fun mapBuilderProducesCompleteMap() {
        val sr = 22050
        val bpm = 128.0
        val f = AudioAnalyzer.analyze(drumLoop(bpm, 0.0, sr, 40.0), sr)
        val map = MapBuilder.build(
            SongMeta("Mi canción", "Yo"), bpm, f, byteArrayOf(1, 2, 3), byteArrayOf(9),
            MapDifficulty.entries, LightOptions(), "BigMirrorEnvironment", MapColors.DEFAULT,
        )
        val pkg = MapPackage.fromZip(map.pkg.toZip())
        val summary = LightPipeline.inspect(pkg)
        assertEquals("Mi canción", summary.songName)
        assertEquals(5, summary.difficulties.size)
        assertEquals(listOf("Easy", "Normal", "Hard", "Expert", "ExpertPlus"), summary.difficulties.map { it.ref.difficulty })
        assertTrue(summary.difficulties.all { it.noteCount > 0 && it.existingLights > 0 && it.format == MapFormat.V3 })
        assertTrue(pkg.has("song.egg") && pkg.has("cover.png"))
        val root = Json.parseObject(pkg.text("Info.dat"))
        assertEquals("2.1.0", root.string("_version"))
        assertEquals(5, map.stats.size)
    }

    private fun drumLoop(bpm: Double, offset: Double, sr: Int, seconds: Double): FloatArray {
        val n = (seconds * sr).toInt()
        val x = FloatArray(n)
        val rnd = java.util.Random(5)
        val half = 60.0 / bpm / 2
        var k = 0
        while (offset + k * half < seconds - 3.0) {
            val start = ((offset + k * half) * sr).toInt()
            for (i in 0 until (0.2 * sr).toInt()) {
                val idx = start + i
                if (idx >= n) break
                val t = i.toDouble() / sr
                var v = 0.3 * exp(-t * 120) * rnd.nextGaussian()                       // charles
                if (k % 2 == 0) v += 0.9 * exp(-t * 30) * sin(2 * PI * 70 * t)          // bombo
                if (k % 4 == 2) v += 0.6 * exp(-t * 25) * rnd.nextGaussian()             // caja
                x[idx] += v.toFloat()
            }
            k++
        }
        for (i in 0 until (n - 3 * sr)) x[i] += (0.05 * sin(2 * PI * 220 * i / sr)).toFloat()
        return x
    }

    // ---------- Audio ----------

    @Test
    fun detectsTempoOfClickTrack() {
        for (bpm in listOf(95.0, 128.0, 150.0)) {
            val sr = 22050
            val samples = clickTrack(bpm, sr, seconds = 30.0)
            val f = AudioAnalyzer.analyze(samples, sr)
            val est = AudioAnalyzer.estimateBpm(f)
            assertTrue("esperaba ~$bpm y salió $est", abs(est - bpm) < 1.5)
        }
    }

    // ---------- Luces ----------

    @Test
    fun quietThenLoudSongGetsCalmThenDropSections() {
        val bpm = 120.0
        val sr = 22050
        // 32 s tranquilos (clics suaves) + 32 s fuertes
        val samples = clickTrack(bpm, sr, 64.0) { t -> if (t < 32) 0.15f else 1.0f }
        val f = AudioAnalyzer.analyze(samples, sr)
        val notes = (0 until 120).flatMap { i ->
            val beat = 2.0 + i
            listOf(NoteRef(beat, i % 2)) + if (beat > 64 && i % 4 == 0) listOf(NoteRef(beat, (i + 1) % 2)) else emptyList()
        }
        val gen = LightShowGenerator(LightOptions(Intensity.NORMAL))
        val sections = gen.computeSections(notes, bpm, f, 128.0)
        val firstHalf = sections.filter { it.endBeat <= 64 }.maxOf { it.level }
        val secondHalf = sections.filter { it.startBeat >= 64 }.maxOf { it.level }
        assertTrue("la parte suave debería ser tranquila: $sections", firstHalf <= 2)
        assertEquals("la parte fuerte debería ser un subidón: $sections", 3, secondHalf)

        val show = gen.generate(notes, bpm, f)
        assertTrue(show.boosts.any { it.on })
        assertTrue(show.events.any { it.type == EventType.RING_SPIN })
        // Respeta la separación mínima entre destellos de un mismo láser
        for (lane in listOf(EventType.LEFT_LASERS, EventType.RIGHT_LASERS)) {
            val flashes = show.events.filter { it.type == lane && it.value != 0 }.map { it.beat }
            flashes.zipWithNext().forEach { (a, b) -> assertTrue(b - a >= 0.5 - 1e-6) }
        }
        // Todo ordenado y dentro de la canción
        assertEquals(show.events.map { it.beat }.sorted(), show.events.map { it.beat })
        assertTrue(show.events.all { it.beat >= 0 })
    }

    @Test
    fun sameInputGivesSameShow() {
        val notes = (0 until 64).map { NoteRef(it * 0.5, it % 2) }
        val a = LightShowGenerator(LightOptions(seed = 3)).generate(notes, 140.0, null)
        val b = LightShowGenerator(LightOptions(seed = 3)).generate(notes, 140.0, null)
        assertEquals(a, b)
    }

    @Test
    fun buildUpLeadsIntoTheDrop() {
        val bpm = 120.0
        val sr = 22050
        // 32 s tranquilos + 32 s fuertes: el drop cae en el beat 64
        val samples = clickTrack(bpm, sr, 64.0) { t -> if (t < 32) 0.15f else 1.0f }
        val f = AudioAnalyzer.analyze(samples, sr)
        val notes = (0 until 124).map { i -> NoteRef(2.0 + i, i % 2) }
        val gen = LightShowGenerator(LightOptions(Intensity.NORMAL))
        val sections = gen.computeSections(notes, bpm, f, 128.0)
        val buildUps = gen.computeBuildUps(sections)
        assertEquals("esperaba una subida: $sections", 1, buildUps.size)
        val bu = buildUps[0]
        val drop = sections.first { it.level == 3 }.startBeat
        assertEquals("$sections", drop, bu.dropBeat, 1e-6)
        assertTrue(bu.dropBeat - bu.startBeat in 8.0..16.0)

        val show = gen.generate(notes, bpm, f)
        // Estrobo del centro que se acelera durante la subida
        val strobe = show.events.filter {
            it.type == EventType.CENTER_LIGHTS && it.value != 0 && it.beat >= bu.startBeat && it.beat < drop - 0.5
        }.map { it.beat }
        val gaps = strobe.zipWithNext { a, b -> b - a }
        assertTrue("estrobo: $strobe", gaps.size >= 8 && gaps.first() > gaps.last())
        // Apagón justo antes y todas las luces en el drop
        for (lane in EventType.LIGHT_LANES) {
            assertTrue(show.events.any { it.type == lane && it.value == 0 && abs(it.beat - (drop - 0.5)) < 1e-6 })
            assertTrue(show.events.any { it.type == lane && it.value != 0 && abs(it.beat - drop) < 1e-6 })
            assertTrue(show.events.none { it.type == lane && it.value != 0 && it.beat > drop - 0.5 + 1e-6 && it.beat < drop - 1e-6 })
        }
        assertTrue(show.events.any { it.type == EventType.RING_SPIN && abs(it.beat - drop) < 1e-6 })
        assertTrue(show.boosts.any { it.on && abs(it.beat - drop) < 1e-6 })
    }

    @Test
    fun repeatedPhraseReusesItsLook() {
        // Frases de 32 beats: la 0 y la 2 tienen el mismo ritmo, la 1 y la 3 otro distinto cada una
        val chorus = (0 until 32).map { it.toDouble() } + (0 until 8).map { it * 4 + 0.5 }
        val verse = (0 until 16).map { it * 2.0 }
        val bridge = (0 until 32).map { it + 0.25 }
        val notes = listOf(chorus to 0.0, verse to 32.0, chorus to 64.0, bridge to 96.0).flatMap { (beats, off) ->
            beats.mapIndexed { i, b -> NoteRef(off + b, i % 2) }
        }
        val looks = LightShowGenerator().computeLooks(notes, 128.0)
        assertEquals(4, looks.size)
        assertEquals(looks[0], looks[2])
        assertTrue(looks[1] != looks[0] && looks[3] != looks[2])
        // Un patrón nuevo nunca repite el de la frase anterior
        looks.zipWithNext().forEachIndexed { i, (a, b) -> if (i + 1 != 2) assertTrue(a.pattern != b.pattern) }
    }

    @Test
    fun calmSectionsBreatheAndBusyOnesKeepMoving() {
        val bpm = 120.0
        val sr = 22050
        val samples = clickTrack(bpm, sr, 64.0) { t -> if (t < 32) 0.15f else 1.0f }
        val f = AudioAnalyzer.analyze(samples, sr)
        // Pocas notas en la parte fuerte: el patrón de fondo tiene que mantener el movimiento
        val notes = (0 until 32).map { i -> NoteRef(2.0 + i * 4, i % 2) }
        val show = LightShowGenerator(LightOptions(Intensity.NORMAL)).generate(notes, bpm, f)
        val calm = show.events.filter { it.beat < 48 && it.type == EventType.RING_LIGHTS }
        assertTrue("sin transiciones: $calm", calm.any { it.value == 4 || it.value == 8 })
        val loudRings = show.events.filter { it.beat in 70.0..120.0 && it.type in listOf(EventType.RING_LIGHTS, EventType.BACK_LASERS, EventType.CENTER_LIGHTS) && it.value != 0 }
        assertTrue("poco movimiento en el subidón: ${loudRings.size}", loudRings.size >= 25)
    }

    @Test
    fun oldV2MapsAreUpgradedForTransitions() {
        val d = DifficultyFile.parse("""{"_version":"2.0.0","_notes":[{"_time":4,"_lineIndex":1,"_lineLayer":0,"_type":0,"_cutDirection":1}],"_obstacles":[],"_events":[]}""")
        d.replaceLights(LightShowGenerator().generate(d.notes(), 120.0, null))
        assertTrue(d.toJsonString().contains("\"2.6.0\""))
        val keep = DifficultyFile.parse("""{"_version":"2.6.0","_notes":[],"_events":[]}""")
        keep.replaceLights(LightShowGenerator().generate(emptyList(), 120.0, null))
        assertTrue(keep.toJsonString().contains("\"2.6.0\""))
    }

    // ---------- utilidades ----------

    private fun clickTrack(
        bpm: Double, sr: Int, seconds: Double, gain: (Double) -> Float = { 1f },
    ): FloatArray {
        val n = (seconds * sr).toInt()
        val out = FloatArray(n)
        val period = 60.0 / bpm
        var t = 0.0
        while (t < seconds) {
            val start = (t * sr).toInt()
            val g = gain(t)
            for (i in 0 until (0.05 * sr).toInt()) {
                val idx = start + i
                if (idx >= n) break
                val tt = i.toDouble() / sr
                out[idx] += (g * 0.8 * exp(-tt * 60) * sin(2 * PI * 110 * tt)).toFloat()
            }
            t += period
        }
        // un poco de "música" de fondo con el mismo volumen relativo
        for (i in 0 until n) out[i] += gain(i.toDouble() / sr) * 0.05f * sin(2 * PI * 440 * i / sr).toFloat()
        return out
    }

    private fun zipOf(vararg files: Pair<String, String>): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { z ->
            for ((name, text) in files) {
                z.putNextEntry(ZipEntry(name)); z.write(text.toByteArray()); z.closeEntry()
            }
        }
        return bos.toByteArray()
    }
}
