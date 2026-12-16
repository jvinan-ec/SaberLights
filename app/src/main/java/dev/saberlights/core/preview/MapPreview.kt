package dev.saberlights.core.preview

import dev.saberlights.core.json.JsonArray
import dev.saberlights.core.json.JsonObject
import dev.saberlights.core.map.DifficultyFile
import dev.saberlights.core.map.DifficultyRef
import dev.saberlights.core.map.EventType
import dev.saberlights.core.map.MapFormat
import dev.saberlights.core.map.MapPackage
import dev.saberlights.core.mapping.Arc
import dev.saberlights.core.mapping.Bomb
import dev.saberlights.core.mapping.Chain
import dev.saberlights.core.mapping.ColorNote
import dev.saberlights.core.mapping.Obstacle
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * Cómo están las luces en un instante: [level] 0 (apagado) a 1 (todo encendido),
 * [red] parte roja de la luz (0 azul, 1 roja) y si hay boost.
 */
data class LightSample(val beat: Double, val level: Float, val red: Float, val boost: Boolean)

/** Todo lo que hace falta para dibujar una dificultad. */
data class MapPreview(
    val ref: DifficultyRef,
    val bpm: Double,
    val notes: List<ColorNote>,
    val bombs: List<Bomb>,
    val walls: List<Obstacle>,
    val arcs: List<Arc>,
    val chains: List<Chain>,
    val lights: List<LightSample>,
) {
    /** Hasta dónde dibujar: lo último que pasa en el mapa, redondeado al compás. */
    val totalBeats: Double = run {
        val last = listOfNotNull(
            notes.maxOfOrNull { it.beat },
            bombs.maxOfOrNull { it.beat },
            walls.maxOfOrNull { it.endBeat },
            lights.lastOrNull { it.level > 0 }?.beat,
        ).maxOrNull() ?: 0.0
        max(4.0, ceil((last + 1) / 4) * 4)
    }

    val label get() = ref.label
}

/** Lee las dificultades de un mapa (v2 o v3) para la vista previa. */
object MapPreviewReader {

    /** Una vista previa por dificultad que se pueda leer; las que fallan se omiten. */
    fun read(pkg: MapPackage): List<MapPreview> {
        val info = pkg.readInfo()
        return info.difficulties.filter { pkg.has(it.fileName) }.mapNotNull { ref ->
            try {
                read(ref, DifficultyFile.parse(pkg.text(ref.fileName)), info.bpm)
            } catch (e: Exception) {
                null
            }
        }
    }

    fun read(ref: DifficultyRef, d: DifficultyFile, bpm: Double): MapPreview {
        val root = d.root
        return when (d.format) {
            MapFormat.V3 -> MapPreview(
                ref, bpm,
                notes = objs(root, "colorNotes").mapNotNull { o ->
                    note(o.double("b"), o.int("x"), o.int("y"), o.int("c"), o.int("d"))
                },
                bombs = objs(root, "bombNotes").mapNotNull { o -> bomb(o.double("b"), o.int("x"), o.int("y")) },
                walls = objs(root, "obstacles").mapNotNull { o ->
                    wall(o.double("b"), o.double("d"), o.int("x"), o.int("y") ?: 0, o.int("w") ?: 1, o.int("h") ?: 5)
                },
                arcs = objs(root, "sliders").mapNotNull { o ->
                    val b = o.double("b") ?: 0.0
                    val tb = o.double("tb") ?: return@mapNotNull null
                    Arc(
                        b, o.int("c") ?: 0, col(o.int("x")) ?: return@mapNotNull null, row(o.int("y")) ?: return@mapNotNull null,
                        o.int("d") ?: 0, tb, col(o.int("tx")) ?: return@mapNotNull null, row(o.int("ty")) ?: return@mapNotNull null,
                        o.int("tc") ?: 0,
                    )
                },
                chains = objs(root, "burstSliders").mapNotNull { o ->
                    val b = o.double("b") ?: 0.0
                    Chain(
                        b, o.int("c") ?: 0, col(o.int("x")) ?: return@mapNotNull null, row(o.int("y")) ?: return@mapNotNull null,
                        o.int("d") ?: 0, o.double("tb") ?: b, col(o.int("tx")) ?: return@mapNotNull null,
                        row(o.int("ty")) ?: return@mapNotNull null, max(2, o.int("sc") ?: 3),
                    )
                },
                lights = lights(
                    objs(root, "basicBeatmapEvents").map { o ->
                        RawEvent(o.double("b") ?: 0.0, o.int("et") ?: 0, o.int("i") ?: 0, o.double("f") ?: 1.0)
                    },
                    objs(root, "colorBoostBeatmapEvents").map { o -> (o.double("b") ?: 0.0) to (o.bool("o") ?: false) },
                ),
            )
            MapFormat.V2 -> {
                val rawNotes = objs(root, "_notes")
                val events = objs(root, "_events").map { o ->
                    RawEvent(o.double("_time") ?: 0.0, o.int("_type") ?: -1, o.int("_value") ?: 0, o.double("_floatValue") ?: 1.0)
                }
                MapPreview(
                    ref, bpm,
                    notes = rawNotes.filter { (it.int("_type") ?: 0) in 0..1 }.mapNotNull { o ->
                        note(o.double("_time"), o.int("_lineIndex"), o.int("_lineLayer"), o.int("_type"), o.int("_cutDirection"))
                    },
                    bombs = rawNotes.filter { it.int("_type") == 3 }.mapNotNull { o ->
                        bomb(o.double("_time"), o.int("_lineIndex"), o.int("_lineLayer"))
                    },
                    // v2: _type 1 es de agacharse; el resto, de suelo a techo
                    walls = objs(root, "_obstacles").mapNotNull { o ->
                        val crouch = o.int("_type") == 1
                        wall(
                            o.double("_time"), o.double("_duration"), o.int("_lineIndex"),
                            if (crouch) 2 else 0, o.int("_width") ?: 1, if (crouch) 3 else 5,
                        )
                    },
                    arcs = emptyList(),
                    chains = emptyList(),
                    lights = lights(
                        events.filter { it.type != EventType.BOOST_V2 },
                        events.filter { it.type == EventType.BOOST_V2 }.map { it.beat to (it.value == 1) },
                    ),
                )
            }
        }
    }

    // ---------------- Elementos ----------------

    private fun objs(root: JsonObject, key: String): List<JsonObject> =
        (root.array(key) ?: JsonArray()).mapNotNull { it as? JsonObject }

    /** Mapas con extensiones (columnas 1000+, etc.) se quedan fuera de la rejilla: se omiten. */
    private fun col(x: Int?) = (x ?: 0).takeIf { it in 0..3 }
    private fun row(y: Int?) = (y ?: 0).takeIf { it in 0..2 }

    private fun note(b: Double?, x: Int?, y: Int?, c: Int?, d: Int?): ColorNote? {
        val cx = col(x) ?: return null
        val cy = row(y) ?: return null
        val color = (c ?: 0).takeIf { it in 0..1 } ?: return null
        // 8 = nota de punto (cualquier dirección)
        val dir = (d ?: 0).takeIf { it in 0..8 } ?: 8
        return ColorNote(b ?: 0.0, cx, cy, color, dir)
    }

    private fun bomb(b: Double?, x: Int?, y: Int?): Bomb? {
        return Bomb(b ?: 0.0, col(x) ?: return null, row(y) ?: return null)
    }

    private fun wall(b: Double?, d: Double?, x: Int?, y: Int, w: Int, h: Int): Obstacle? {
        val dur = d ?: return null
        val cx = x ?: return null
        if (dur <= 0 || w <= 0) return null
        // Se recorta a la rejilla
        val left = max(0, cx)
        val right = min(4, cx + w)
        if (right <= left) return null
        return Obstacle(b ?: 0.0, dur, left, y.coerceIn(0, 2), right - left, h.coerceIn(1, 5))
    }

    // ---------------- Luces ----------------

    private class RawEvent(val beat: Double, val type: Int, val value: Int, val f: Double)

    /** Estado de un grupo de luces. */
    private class Lane {
        var value = 0
        var beat = 0.0
        var f = 1.0
    }

    /** Muestra el estado de las 5 luces clásicas cada medio beat. */
    private fun lights(events: List<RawEvent>, boosts: List<Pair<Double, Boolean>>): List<LightSample> {
        val light = events.filter { it.type in EventType.LIGHT_LANES }.sortedBy { it.beat }
        if (light.isEmpty()) return emptyList()
        val sortedBoosts = boosts.sortedBy { it.first }
        val end = light.last().beat + 4
        val lanes = EventType.LIGHT_LANES.associateWith { Lane() }
        val out = ArrayList<LightSample>()
        var i = 0
        var t = 0.0
        while (t <= end) {
            val windowEnd = t + STEP
            var flashes = 0
            while (i < light.size && light[i].beat < windowEnd) {
                val e = light[i]
                lanes[e.type]?.let { it.value = e.value; it.beat = e.beat; it.f = e.f }
                if (e.value == 2 || e.value == 6) flashes++
                i++
            }
            var lit = 0.0
            var red = 0.0
            for (lane in lanes.values) {
                val v = lane.value
                if (v == 0) continue
                val since = t + STEP / 2 - lane.beat
                val k = lane.f.coerceIn(0.0, 1.5) * when (v) {
                    2, 6 -> if (since < 0.5) 1.0 else 0.85
                    3, 7 -> max(0.0, 1.0 - since / FADE_BEATS)
                    else -> 1.0
                }
                lit += k
                if (v in 5..8) red += k
            }
            val level = (lit / lanes.size + flashes * 0.12).coerceIn(0.0, 1.0)
            val boost = sortedBoosts.lastOrNull { it.first <= t + 1e-6 }?.second ?: false
            out += LightSample(t, level.toFloat(), if (lit > 0) (red / lit).toFloat() else 0.5f, boost)
            t += STEP
        }
        return out
    }

    /** Medio beat entre muestras de luz. */
    const val STEP = 0.5
    /** Un «fundido» se apaga en este tiempo (beats). */
    private const val FADE_BEATS = 1.5
}
