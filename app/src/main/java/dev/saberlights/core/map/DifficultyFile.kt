package dev.saberlights.core.map

import dev.saberlights.core.json.Json
import dev.saberlights.core.json.JsonArray
import dev.saberlights.core.json.JsonNumber
import dev.saberlights.core.json.JsonObject
import dev.saberlights.core.json.JsonValue
import dev.saberlights.core.json.jsonObj

enum class MapFormat { V2, V3 }

class UnsupportedMapException(message: String) : Exception(message)

/**
 * Un archivo de dificultad (por ejemplo ExpertPlusStandard.dat).
 * Solo toca las luces: el resto del JSON se reescribe tal cual.
 */
class DifficultyFile private constructor(val root: JsonObject, val format: MapFormat) {

    companion object {
        fun parse(text: String): DifficultyFile {
            val root = Json.parseObject(text)
            val v3 = root.string("version")
            val v2 = root.string("_version")
            val format = when {
                v3 != null && v3.startsWith("3") -> MapFormat.V3
                v3 != null && v3.startsWith("4") -> throw UnsupportedMapException(
                    "Este mapa usa el formato v4, que todavía no está soportado."
                )
                v2 != null || root.containsKey("_notes") -> MapFormat.V2
                root.containsKey("colorNotes") -> MapFormat.V3
                else -> throw UnsupportedMapException("No reconozco el formato de esta dificultad.")
            }
            return DifficultyFile(root, format)
        }

        /** Dificultad vacía (para la fase 3, cuando generemos mapas desde cero). */
        fun empty(format: MapFormat = MapFormat.V3): DifficultyFile = when (format) {
            MapFormat.V3 -> DifficultyFile(
                jsonObj(
                    "version" to "3.3.0",
                    "bpmEvents" to emptyList<Any>(),
                    "rotationEvents" to emptyList<Any>(),
                    "colorNotes" to emptyList<Any>(),
                    "bombNotes" to emptyList<Any>(),
                    "obstacles" to emptyList<Any>(),
                    "sliders" to emptyList<Any>(),
                    "burstSliders" to emptyList<Any>(),
                    "waypoints" to emptyList<Any>(),
                    "basicBeatmapEvents" to emptyList<Any>(),
                    "colorBoostBeatmapEvents" to emptyList<Any>(),
                    "lightColorEventBoxGroups" to emptyList<Any>(),
                    "lightRotationEventBoxGroups" to emptyList<Any>(),
                    "lightTranslationEventBoxGroups" to emptyList<Any>(),
                    "basicEventTypesWithKeywords" to jsonObj(),
                    "useNormalEventsAsCompatibleEvents" to true,
                ),
                MapFormat.V3,
            )
            MapFormat.V2 -> DifficultyFile(
                jsonObj(
                    "_version" to "2.6.0",
                    "_notes" to emptyList<Any>(),
                    "_obstacles" to emptyList<Any>(),
                    "_events" to emptyList<Any>(),
                    "_waypoints" to emptyList<Any>(),
                ),
                MapFormat.V2,
            )
        }
    }

    /** Notas de color (sin bombas), ordenadas por tiempo. */
    fun notes(): List<NoteRef> {
        val out = ArrayList<NoteRef>()
        when (format) {
            MapFormat.V2 -> root.array("_notes")?.forEach { n ->
                val o = n as? JsonObject ?: return@forEach
                val type = o.int("_type") ?: return@forEach
                val time = o.double("_time") ?: return@forEach
                if (type == 0 || type == 1) out += NoteRef(time, type)
            }
            MapFormat.V3 -> root.array("colorNotes")?.forEach { n ->
                val o = n as? JsonObject ?: return@forEach
                // En v3 un campo ausente vale 0
                out += NoteRef(o.double("b") ?: 0.0, o.int("c") ?: 0)
            }
        }
        out.sortBy { it.beat }
        return out
    }

    /** Cuántos eventos de luz clásicos tiene ya el mapa. */
    fun existingLightCount(): Int = when (format) {
        MapFormat.V2 -> root.array("_events")?.count { e ->
            (e as? JsonObject)?.int("_type")?.let { it in EventType.REPLACED } == true
        } ?: 0
        MapFormat.V3 -> {
            val basic = root.array("basicBeatmapEvents")?.count { e ->
                ((e as? JsonObject)?.int("et") ?: 0) in EventType.REPLACED
            } ?: 0
            basic + (root.array("colorBoostBeatmapEvents")?.size ?: 0)
        }
    }

    /** Sustituye las luces clásicas por las del show, conservando el resto de eventos. */
    fun replaceLights(show: LightShow) {
        when (format) {
            MapFormat.V2 -> {
                val kept = (root.array("_events") ?: JsonArray()).filter { e ->
                    val t = (e as? JsonObject)?.int("_type") ?: return@filter true
                    t !in EventType.REPLACED
                }
                val generated = show.events.map {
                    jsonObj(
                        "_time" to it.beat,
                        "_type" to it.type,
                        "_value" to it.value,
                        "_floatValue" to it.floatValue,
                    )
                } + show.boosts.map {
                    jsonObj(
                        "_time" to it.beat,
                        "_type" to EventType.BOOST_V2,
                        "_value" to (if (it.on) 1 else 0),
                        "_floatValue" to 1.0,
                    )
                }
                root["_events"] = sortedArray(kept + generated, "_time")
                // Las transiciones de brillo (valores 4 y 8) y _floatValue llegaron con la 2.5.0
                if (versionBelow(root.string("_version"), 2, 5)) {
                    root["_version"] = dev.saberlights.core.json.JsonString("2.6.0")
                }
            }
            MapFormat.V3 -> {
                val kept = (root.array("basicBeatmapEvents") ?: JsonArray()).filter { e ->
                    ((e as? JsonObject)?.int("et") ?: 0) !in EventType.REPLACED
                }
                val generated = show.events.map {
                    jsonObj("b" to it.beat, "et" to it.type, "i" to it.value, "f" to it.floatValue)
                }
                root["basicBeatmapEvents"] = sortedArray(kept + generated, "b")
                root["colorBoostBeatmapEvents"] = sortedArray(
                    show.boosts.map { jsonObj("b" to it.beat, "o" to it.on) }, "b"
                )
                // Sin esto, algunos entornos v3 ignoran los eventos clásicos
                root["useNormalEventsAsCompatibleEvents"] = dev.saberlights.core.json.JsonBool(true)
            }
        }
    }

    /** Sustituye todas las notas de color (para mapas generados desde cero). */
    fun setNotes(notes: List<dev.saberlights.core.mapping.ColorNote>) {
        val sorted = notes.sortedWith(compareBy({ it.beat }, { it.color }))
        when (format) {
            MapFormat.V3 -> root["colorNotes"] = JsonArray(sorted.map {
                jsonObj("b" to it.beat, "x" to it.x, "y" to it.y, "a" to 0, "c" to it.color, "d" to it.dir)
            }.toMutableList<JsonValue>())
            MapFormat.V2 -> root["_notes"] = JsonArray(sorted.map {
                jsonObj("_time" to it.beat, "_lineIndex" to it.x, "_lineLayer" to it.y, "_type" to it.color, "_cutDirection" to it.dir)
            }.toMutableList<JsonValue>())
        }
    }

    /** Sustituye paredes y bombas. Llamar después de [setNotes] (en v2 las bombas van con las notas). */
    fun setHazards(h: dev.saberlights.core.mapping.Hazards) {
        val walls = h.obstacles.sortedBy { it.beat }
        val bombs = h.bombs.sortedBy { it.beat }
        when (format) {
            MapFormat.V3 -> {
                root["obstacles"] = JsonArray(walls.map {
                    jsonObj("b" to it.beat, "x" to it.x, "y" to it.y, "d" to it.duration, "w" to it.width, "h" to it.height)
                }.toMutableList<JsonValue>())
                root["bombNotes"] = JsonArray(bombs.map {
                    jsonObj("b" to it.beat, "x" to it.x, "y" to it.y)
                }.toMutableList<JsonValue>())
            }
            MapFormat.V2 -> {
                // v2 solo tiene paredes de suelo a techo (_type 0) y de agacharse (_type 1)
                root["_obstacles"] = JsonArray(walls.map {
                    jsonObj(
                        "_time" to it.beat, "_lineIndex" to it.x, "_type" to (if (it.isCrouch) 1 else 0),
                        "_duration" to it.duration, "_width" to it.width,
                    )
                }.toMutableList<JsonValue>())
                val kept = (root.array("_notes") ?: JsonArray()).filter { (it as? JsonObject)?.int("_type") != 3 }
                val generated = bombs.map {
                    jsonObj("_time" to it.beat, "_lineIndex" to it.x, "_lineLayer" to it.y, "_type" to 3, "_cutDirection" to 0)
                }
                root["_notes"] = sortedArray(kept + generated, "_time")
            }
        }
    }

    /** Sustituye arcos y cadenas (solo v3: v2 no tiene cadenas). */
    fun setArcsAndChains(ac: dev.saberlights.core.mapping.ArcsAndChains) {
        if (format != MapFormat.V3) return
        root["sliders"] = JsonArray(ac.arcs.sortedBy { it.beat }.map {
            jsonObj(
                // Arco lineal: multiplicadores casi a cero, la curva va recta.
                "b" to it.beat, "c" to it.color, "x" to it.x, "y" to it.y, "d" to it.dir,
                "mu" to if (it.linear) 0.15 else 1.0,
                "tb" to it.tailBeat, "tx" to it.tailX, "ty" to it.tailY, "tc" to it.tailDir,
                "tmu" to if (it.linear) 0.15 else 1.0, "m" to 0,
            )
        }.toMutableList<JsonValue>())
        root["burstSliders"] = JsonArray(ac.chains.sortedBy { it.beat }.map {
            jsonObj(
                "b" to it.beat, "x" to it.x, "y" to it.y, "c" to it.color, "d" to it.dir,
                "tb" to it.tailBeat, "tx" to it.tailX, "ty" to it.tailY, "sc" to it.segments, "s" to 1.0,
            )
        }.toMutableList<JsonValue>())
    }

    /**
     * Añade obstáculos ya montados en JSON v3 (letra flotante de Noodle)
     * a las paredes existentes, ordenados por tiempo. Solo v3.
     */
    fun addObstacles(extra: List<JsonObject>) {
        if (format != MapFormat.V3 || extra.isEmpty()) return
        val kept = (root.array("obstacles") ?: JsonArray()).toList()
        root["obstacles"] = sortedArray(kept + extra, "b")
    }

    /**
     * Añade la geometría Chroma de la letra flotante (materiales,
     * cápsulas del pool y eventos AnimateTrack) al customData v3,
     * conservando lo que ya hubiera. Solo v3.
     */
    fun addLyricsGeometry(geo: dev.saberlights.core.LyricsLogic.LyricsGeometry) {
        if (format != MapFormat.V3) return
        val cd = root.obj("customData")
            ?: JsonObject().also { root["customData"] = it }
        val materials = cd.obj("materials")
            ?: JsonObject().also { cd["materials"] = it }
        for ((name, material) in geo.materials.fields) materials[name] = material
        val environment = cd.array("environment") ?: JsonArray().also { cd["environment"] = it }
        environment.addAll(geo.environment)
        val events = cd.array("customEvents") ?: JsonArray().also { cd["customEvents"] = it }
        events.addAll(geo.customEvents)
    }

    /** ¿Ya lleva la geometría de letra flotante de SaberLights? */
    fun hasLyricsGeometry(): Boolean {
        if (format != MapFormat.V3) return false
        val cd = root.obj("customData") ?: return false
        val mats = cd.obj("materials")?.fields?.keys.orEmpty()
        if (mats.any { it.startsWith("geoMat") || it.startsWith("geoOutMat") }) return true
        return cd.array("environment")?.any {
            val track = (it as? JsonObject)?.string("track").orEmpty()
            track.startsWith("geoPool") || track.startsWith("geoOutPool")
        } == true
    }

    /**
     * Quita solo la geometría de letra anterior (pool geoPool/geoOutPool):
     * notas, luces, escenario y demás customData quedan intactos.
     * Devuelve true si había letra que quitar.
     */
    fun removeLyricsGeometry(): Boolean {
        if (format != MapFormat.V3) return false
        val cd = root.obj("customData") ?: return false
        var removed = false
        cd.obj("materials")?.let { mats ->
            val names = mats.fields.keys.filter {
                it.startsWith("geoMat") || it.startsWith("geoOutMat")
            }
            names.forEach { mats.remove(it) }
            if (names.isNotEmpty()) removed = true
            if (mats.fields.isEmpty()) cd.remove("materials")
        }
        fun isLyricTrack(track: String?) =
            track != null && (track.startsWith("geoPool") || track.startsWith("geoOutPool"))
        cd.array("environment")?.let { env ->
            val kept = env.filter { !isLyricTrack((it as? JsonObject)?.string("track")) }
            if (kept.size != env.size) removed = true
            if (kept.isEmpty()) cd.remove("environment")
            else cd["environment"] = JsonArray(kept.toMutableList())
        }
        cd.array("customEvents")?.let { events ->
            val kept = events.filter {
                val d = (it as? JsonObject)?.obj("d")
                !isLyricTrack(d?.string("track"))
            }
            if (kept.size != events.size) removed = true
            if (kept.isEmpty()) cd.remove("customEvents")
            else cd["customEvents"] = JsonArray(kept.toMutableList())
        }
        return removed
    }

    fun toJsonString(): String = Json.write(root)

    private fun versionBelow(v: String?, major: Int, minor: Int): Boolean {
        val parts = v?.split('.')?.mapNotNull { it.toIntOrNull() } ?: return true
        val ma = parts.getOrElse(0) { 0 }
        val mi = parts.getOrElse(1) { 0 }
        return ma < major || (ma == major && mi < minor)
    }

    private fun sortedArray(items: List<JsonValue>, timeKey: String): JsonArray {
        val sorted = items.sortedBy { ((it as? JsonObject)?.get(timeKey) as? JsonNumber)?.double ?: 0.0 }
        return JsonArray(sorted.toMutableList())
    }
}
