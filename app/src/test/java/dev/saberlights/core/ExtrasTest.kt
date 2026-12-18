package dev.saberlights.core

import dev.saberlights.core.audio.AudioAnalyzer
import dev.saberlights.core.audio.AudioFeatures
import dev.saberlights.core.json.Json
import dev.saberlights.core.json.JsonArray
import dev.saberlights.core.json.JsonObject
import dev.saberlights.core.lights.LightOptions
import dev.saberlights.core.map.DifficultyFile
import dev.saberlights.core.map.MapColors
import dev.saberlights.core.map.MapFormat
import dev.saberlights.core.map.MapPackage
import dev.saberlights.core.mapping.ArcChainGenerator
import dev.saberlights.core.mapping.ArcMode
import dev.saberlights.core.mapping.Cut
import dev.saberlights.core.mapping.ExtraAmount
import dev.saberlights.core.mapping.MapBuilder
import dev.saberlights.core.mapping.MapDifficulty
import dev.saberlights.core.mapping.MapExtras
import dev.saberlights.core.mapping.NoteGenerator
import dev.saberlights.core.mapping.ObstacleGenerator
import dev.saberlights.core.mapping.SongMeta
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/** Paredes, bombas, arcos y cadenas. */
class ExtrasTest {

    @Test
    fun everythingIsPlayableOnEveryDifficultyAndTempo() {
        for (bpm in listOf(100.0, 128.0, 174.0)) {
            val f = song(bpm)
            for (d in MapDifficulty.entries) {
                val notes = NoteGenerator().generate(f, bpm, d)
                val flow = ArcChainGenerator().generate(notes, bpm, f, d)
                val all = ArcChainGenerator.withLinks(notes, flow)
                val hz = ObstacleGenerator().generate(notes, bpm, f, d, occupied = flow.chains.flatMap { it.links() })
                val where = "${d.label} a $bpm BPM"
                assertEquals(where, emptyList<String>(), NoteGenerator.validate(notes, bpm, d))
                assertEquals(where, emptyList<String>(), ArcChainGenerator.validate(notes, flow, bpm, d))
                assertEquals(where, emptyList<String>(), ObstacleGenerator.validate(all, hz, bpm))
                when (d) {
                    MapDifficulty.EASY -> {
                        assertTrue(where, hz.obstacles.isEmpty() && hz.bombs.isEmpty())
                        assertTrue(where, flow.arcs.isEmpty() && flow.chains.isEmpty())
                    }
                    MapDifficulty.NORMAL -> {
                        assertTrue("$where: Normal no lleva bombas ni cadenas", hz.bombs.isEmpty() && flow.chains.isEmpty())
                        assertTrue("$where: sin pilares en los subidones", hz.obstacles.isNotEmpty())
                    }
                    MapDifficulty.EXPERT, MapDifficulty.EXPERT_PLUS -> {
                        assertTrue("$where: sin paredes ${hz.obstacles.size}", hz.obstacles.size >= 5)
                        assertTrue("$where: sin bombas", hz.bombs.isNotEmpty())
                        assertTrue("$where: sin arcos", flow.arcs.isNotEmpty())
                        assertTrue("$where: sin cadenas", flow.chains.isNotEmpty())
                        assertTrue("$where: sin paredes de agacharse o esquivar",
                            hz.obstacles.any { it.isCrouch || it.covers(1) || it.covers(2) })
                    }
                    else -> {}
                }
            }
        }
    }

    @Test
    fun sameInputGivesSameExtras() {
        val bpm = 128.0
        val f = song(bpm)
        val d = MapDifficulty.EXPERT_PLUS
        val notes = NoteGenerator().generate(f, bpm, d)
        assertEquals(ArcChainGenerator().generate(notes, bpm, f, d), ArcChainGenerator().generate(notes, bpm, f, d))
        assertEquals(ObstacleGenerator().generate(notes, bpm, f, d), ObstacleGenerator().generate(notes, bpm, f, d))
    }

    @Test
    fun extrasAreWrittenOnlyWhenChosen() {
        val bpm = 128.0
        val f = song(bpm)
        fun build(extras: MapExtras) = MapBuilder.build(
            SongMeta("Prueba", "Yo"), bpm, f, byteArrayOf(1), null, listOf(MapDifficulty.EXPERT_PLUS),
            LightOptions(), "BigMirrorEnvironment", MapColors.DEFAULT, extras,
        )
        fun counts(extras: MapExtras): Map<String, Int> {
            val map = build(extras)
            val pkg = MapPackage.fromZip(map.pkg.toZip())
            val root = Json.parseObject(pkg.text("ExpertPlusStandard.dat"))
            assertEquals(MapFormat.V3, DifficultyFile.parse(pkg.text("ExpertPlusStandard.dat")).format)
            val s = map.stats.single()
            val out = listOf("obstacles", "bombNotes", "sliders", "burstSliders").associateWith { (root.array(it) ?: JsonArray()).size }
            assertEquals(listOf(s.walls, s.bombs, s.arcs, s.chains), out.values.toList())
            return out
        }
        val off = ExtraAmount.NONE
        val none = counts(MapExtras(off, off, off, ArcMode.NONE, off, off))
        assertTrue("$none", none.values.all { it == 0 })
        val wallsAndBombs = counts(MapExtras(off, ExtraAmount.NORMAL, ExtraAmount.NORMAL, ArcMode.NONE, off, off))
        assertTrue("$wallsAndBombs", wallsAndBombs["obstacles"]!! > 0 && wallsAndBombs["bombNotes"]!! > 0 && wallsAndBombs["sliders"] == 0 && wallsAndBombs["burstSliders"] == 0)
        // Paredes y bombas por separado: solo paredes, y solo bombas.
        val onlyWalls = counts(MapExtras(off, ExtraAmount.NORMAL, off, ArcMode.NONE, off, off))
        assertTrue("$onlyWalls", onlyWalls["obstacles"]!! > 0 && onlyWalls["bombNotes"] == 0)
        val onlyBombs = counts(MapExtras(off, off, ExtraAmount.NORMAL, ArcMode.NONE, off, off))
        assertTrue("$onlyBombs", onlyBombs["obstacles"] == 0 && onlyBombs["bombNotes"]!! > 0)
        val all = counts(MapExtras())
        assertTrue("$all", all.values.all { it > 0 })

        // Las cadenas se escriben con su cabeza como nota normal en la misma posición
        val root = Json.parseObject(MapPackage.fromZip(build(MapExtras()).pkg.toZip()).text("ExpertPlusStandard.dat"))
        val notes = root.array("colorNotes")!!.map { it as JsonObject }
        for (c in root.array("burstSliders")!!.map { it as JsonObject }) {
            assertTrue(notes.any { n -> listOf("b", "x", "y", "c", "d").all { k -> n.double(k) == c.double(k) } })
        }
    }

    @Test
    fun amountsChangeHowMuchOfEachExtra() {
        val bpm = 128.0
        val f = song(bpm)
        fun stats(extras: MapExtras) = MapBuilder.build(
            SongMeta("Prueba", "Yo"), bpm, f, byteArrayOf(1), null,
            listOf(MapDifficulty.EXPERT_PLUS), LightOptions(),
            "BigMirrorEnvironment", MapColors.DEFAULT, extras,
        ).stats.single()
        val few = stats(MapExtras(
            ExtraAmount.FEW, ExtraAmount.FEW, ExtraAmount.FEW,
            ArcMode.CURVED, ExtraAmount.FEW, ExtraAmount.FEW,
        ))
        val normal = stats(MapExtras())
        val many = stats(MapExtras(
            ExtraAmount.MANY, ExtraAmount.MANY, ExtraAmount.MANY,
            ArcMode.CURVED, ExtraAmount.MANY, ExtraAmount.MANY,
        ))
        assertTrue("punto pocas=${few.dotNotes} normales=${normal.dotNotes} muchas=${many.dotNotes}",
            few.dotNotes < normal.dotNotes && normal.dotNotes < many.dotNotes)
        assertTrue("paredes pocas=${few.walls} muchas=${many.walls}", few.walls < many.walls)
        assertTrue("bombas pocas=${few.bombs} muchas=${many.bombs}", few.bombs < many.bombs)
        assertTrue("arcos pocos=${few.arcs} muchos=${many.arcs}", few.arcs < many.arcs)
        assertTrue("cadenas pocas=${few.chains} muchas=${many.chains}", few.chains < many.chains)
        // Sin notas de punto si se elige Nada, y el mapa sigue jugable con Muchas.
        val noDots = stats(MapExtras(dotNotes = ExtraAmount.NONE))
        assertEquals(0, noDots.dotNotes)
        val notes = NoteGenerator(dotAmount = ExtraAmount.MANY).generate(f, bpm, MapDifficulty.EXPERT_PLUS)
        assertTrue(notes.any { it.dir == Cut.ANY })
        assertEquals(emptyList<String>(), NoteGenerator.validate(notes, bpm, MapDifficulty.EXPERT_PLUS))
    }

    @Test
    fun linearArcsAreWrittenStraightAndNoneWritesNoArcs() {
        val bpm = 128.0
        val f = song(bpm)
        fun sliders(mode: ArcMode): List<JsonObject> {
            val map = MapBuilder.build(
                SongMeta("Prueba", "Yo"), bpm, f, byteArrayOf(1), null,
                listOf(MapDifficulty.EXPERT_PLUS), LightOptions(),
                "BigMirrorEnvironment", MapColors.DEFAULT,
                MapExtras(arcMode = mode, arcs = ExtraAmount.MANY),
            )
            val root = Json.parseObject(MapPackage.fromZip(map.pkg.toZip()).text("ExpertPlusStandard.dat"))
            return (root.array("sliders") ?: JsonArray()).map { it as JsonObject }
        }
        assertTrue(sliders(ArcMode.NONE).isEmpty())
        val linear = sliders(ArcMode.LINEAR)
        assertTrue(linear.isNotEmpty())
        assertTrue(linear.all { (it.double("mu") ?: 1.0) < 0.5 && (it.double("tmu") ?: 1.0) < 0.5 })
        val curved = sliders(ArcMode.CURVED)
        assertTrue(curved.all { it.double("mu") == 1.0 && it.double("tmu") == 1.0 })
    }

    @Test
    fun amountsMigrateOldSwitches() {
        assertEquals(ExtraAmount.NONE, ExtraAmount.fromName(null, legacyOn = false))
        assertEquals(ExtraAmount.NORMAL, ExtraAmount.fromName(null, legacyOn = true))
        assertEquals(ExtraAmount.FEW, ExtraAmount.fromName("FEW", legacyOn = false))
        assertEquals(ArcMode.NONE, ArcMode.fromName(null, legacyOn = false))
        assertEquals(ArcMode.LINEAR, ArcMode.fromName("LINEAR"))
    }

    @Test
    fun v2MapsGetWallsAndBombsButNoChains() {
        val d = DifficultyFile.empty(MapFormat.V2)
        d.setHazards(
            dev.saberlights.core.mapping.Hazards(
                listOf(
                    dev.saberlights.core.mapping.Obstacle(8.0, 2.0, 0, 2, 4, 3),
                    dev.saberlights.core.mapping.Obstacle(4.0, 1.0, 3, 0, 1, 5),
                ),
                listOf(dev.saberlights.core.mapping.Bomb(6.0, 0, 0)),
            )
        )
        d.setArcsAndChains(dev.saberlights.core.mapping.ArcsAndChains.NONE)
        val root = Json.parseObject(d.toJsonString())
        val walls = root.array("_obstacles")!!.map { it as JsonObject }
        assertEquals(listOf(0, 1), walls.map { it.int("_type") })
        assertEquals(3, root.array("_notes")!!.map { it as JsonObject }.single().int("_type"))
    }

    // ---------- canción de prueba ----------

    /** Intro suave, estrofa, subida con redoble, corte, drop, puente, estrofa, subida corta, corte, drop y final. */
    private fun song(bpm: Double, sr: Int = 22050): AudioFeatures {
        // tipo 4: un compás de silencio antes de cada drop, como en muchas canciones
        val plan = listOf(4 to 0, 8 to 1, 4 to 2, 1 to 4, 8 to 3, 4 to 0, 4 to 1, 2 to 2, 1 to 4, 8 to 3, 4 to 0)
        val spb = 60.0 / bpm
        val n = (plan.sumOf { it.first } * 4 * spb * sr).toInt() + sr
        val x = FloatArray(n)
        val rnd = Random(1)
        fun hit(at: Double, gain: Double, freq: Double, decay: Double, noise: Boolean) {
            val s = (at * sr).toInt()
            for (i in 0 until (0.12 * sr).toInt()) {
                val idx = s + i
                if (idx >= n) break
                val tt = i.toDouble() / sr
                val v = if (noise) rnd.nextDouble(-1.0, 1.0) else sin(2 * PI * freq * tt)
                x[idx] += (gain * exp(-tt * decay) * v).toFloat()
            }
        }
        var bar0 = 0
        for ((bars, kind) in plan) {
            for (b in 0 until bars * 4) {
                if (kind == 4) continue
                val t0 = (bar0 * 4 + b) * spb
                val prog = b / (bars * 4.0)
                hit(t0, when (kind) { 0 -> 0.12; 1 -> 0.45; 2 -> 0.35 + 0.3 * prog; else -> 1.0 }, 60.0, 30.0, false)
                if (kind == 3) { hit(t0 + spb / 2, 0.4, 0.0, 80.0, true); if (b % 2 == 1) hit(t0, 0.6, 200.0, 25.0, true) }
                if (kind == 1 && b % 2 == 1) hit(t0, 0.3, 200.0, 25.0, true)
                // En las estrofas, un silencio de notas cada 4 compases (huecos para paredes)
                if (kind == 1 && b % 16 >= 12) continue
                if (kind == 2) {
                    val sub = if (prog < 0.5) 1 else if (prog < 0.75) 2 else 4
                    for (k in 0 until sub) hit(t0 + k * spb / sub, 0.15 + 0.4 * prog, 0.0, 60.0, true)
                }
                val pad = when (kind) { 0 -> 0.03; 3 -> 0.1; else -> 0.06 }
                for (i in (t0 * sr).toInt() until minOf(n, ((t0 + spb) * sr).toInt())) x[i] += (pad * sin(2 * PI * 220 * i / sr)).toFloat()
            }
            bar0 += bars
        }
        return AudioAnalyzer.analyze(x, sr)
    }
}
