package dev.saberlights.core.map

import dev.saberlights.core.json.Json
import dev.saberlights.core.json.JsonObject
import dev.saberlights.core.json.JsonNumber
import dev.saberlights.core.json.JsonString
import dev.saberlights.core.json.jsonObj
import dev.saberlights.core.json.toJson

data class DifficultyRef(
    val characteristic: String,
    val difficulty: String,
    val fileName: String,
) {
    val label get() = if (characteristic == "Standard") difficulty else "$difficulty ($characteristic)"
}

/** Info.dat en formato v2 (el que usan BeatSage y la mayoría de mapas v2/v3). */
class InfoDat private constructor(val root: JsonObject) {

    companion object {
        fun parse(text: String): InfoDat {
            val root = Json.parseObject(text)
            val v = root.string("version")
            if (v != null && v.startsWith("4")) {
                throw UnsupportedMapException("Este mapa usa Info.dat v4, que todavía no está soportado.")
            }
            if (!root.containsKey("_difficultyBeatmapSets")) {
                throw UnsupportedMapException("El Info.dat no tiene dificultades.")
            }
            return InfoDat(root)
        }

        /** Entornos que entienden las luces clásicas (tipos 0-13). */
        val CLASSIC_ENVIRONMENTS = listOf(
            "DefaultEnvironment", "OriginsEnvironment", "TriangleEnvironment", "NiceEnvironment",
            "BigMirrorEnvironment", "DragonsEnvironment", "KDAEnvironment", "MonstercatEnvironment",
            "CrabRaveEnvironment", "PanicEnvironment", "RocketEnvironment", "GreenDayEnvironment",
            "GreenDayGrenadeEnvironment", "TimbalandEnvironment", "FitBeatEnvironment",
            "LinkinParkEnvironment", "BTSEnvironment", "KaleidoscopeEnvironment",
            "InterscopeEnvironment", "SkrillexEnvironment", "BillieEnvironment",
            "HalloweenEnvironment", "GagaEnvironment",
        )
    }

    val songName: String get() = root.string("_songName") ?: "Sin título"
    val songSubName: String get() = root.string("_songSubName") ?: ""
    val songAuthor: String get() = root.string("_songAuthorName") ?: ""
    val levelAuthor: String get() = root.string("_levelAuthorName") ?: ""
    val bpm: Double get() = root.double("_beatsPerMinute") ?: 120.0
    val songFileName: String get() = root.string("_songFilename") ?: "song.egg"
    val coverImageFileName: String get() = root.string("_coverImageFilename") ?: ""

    var environment: String
        get() = root.string("_environmentName") ?: "DefaultEnvironment"
        set(value) {
            root["_environmentName"] = JsonString(value)
            // En v2.1 la lista _environmentNames manda sobre _environmentName: la dejamos coherente
            if (root.containsKey("_environmentNames")) useSingleEnvironmentList(value)
        }

    /** Hace que todas las dificultades usen un único entorno vía _environmentNames (v2.1). */
    private fun useSingleEnvironmentList(env: String) {
        root["_environmentNames"] = toJson(listOf(env))
        forEachDifficulty { it["_environmentNameIdx"] = JsonNumber(0) }
    }

    /**
     * Aplica colores propios a todas las dificultades:
     *  - Esquema oficial del juego (Info.dat 2.1: _colorSchemes + _beatmapColorSchemeIdx).
     *  - Campos de SongCore en _customData, para versiones con mods que los lean.
     */
    fun applyColors(colors: MapColors) {
        val v = root.string("_version")
        if (v == null || v.startsWith("2.0") || v == "2") root["_version"] = JsonString("2.1.0")
        if (!root.containsKey("_environmentNames")) useSingleEnvironmentList(environment)

        root["_colorSchemes"] = toJson(
            listOf(
                jsonObj(
                    "useOverride" to true,
                    "colorScheme" to jsonObj(
                        "colorSchemeId" to "SaberLights",
                        "saberAColor" to colorObj(colors.saberLeft, alpha = true),
                        "saberBColor" to colorObj(colors.saberRight, alpha = true),
                        "environmentColor0" to colorObj(colors.lightLeft, alpha = true),
                        "environmentColor1" to colorObj(colors.lightRight, alpha = true),
                        "obstaclesColor" to colorObj(colors.obstacles, alpha = true),
                        "environmentColor0Boost" to colorObj(colors.boostLeft, alpha = true),
                        "environmentColor1Boost" to colorObj(colors.boostRight, alpha = true),
                    ),
                )
            )
        )

        forEachDifficulty { d ->
            d["_beatmapColorSchemeIdx"] = JsonNumber(0)
            if (!d.containsKey("_environmentNameIdx")) d["_environmentNameIdx"] = JsonNumber(0)
            val cd = d.obj("_customData") ?: JsonObject().also { d["_customData"] = it }
            cd["_colorLeft"] = colorObj(colors.saberLeft)
            cd["_colorRight"] = colorObj(colors.saberRight)
            cd["_envColorLeft"] = colorObj(colors.lightLeft)
            cd["_envColorRight"] = colorObj(colors.lightRight)
            cd["_envColorLeftBoost"] = colorObj(colors.boostLeft)
            cd["_envColorRightBoost"] = colorObj(colors.boostRight)
            cd["_obstacleColor"] = colorObj(colors.obstacles)
        }
    }

    private fun colorObj(c: Rgb, alpha: Boolean = false): JsonObject {
        val o = jsonObj("r" to round(c.r), "g" to round(c.g), "b" to round(c.b))
        if (alpha) o["a"] = JsonNumber(1)
        return o
    }

    private fun round(v: Float) = Math.round(v.coerceIn(0f, 1f) * 10000.0) / 10000.0

    private fun forEachDifficulty(block: (JsonObject) -> Unit) {
        root.array("_difficultyBeatmapSets")?.forEach { set ->
            (set as? JsonObject)?.array("_difficultyBeatmaps")?.forEach { d -> (d as? JsonObject)?.let(block) }
        }
    }

    val usesClassicEnvironment: Boolean get() = environment in CLASSIC_ENVIRONMENTS

    val difficulties: List<DifficultyRef>
        get() = buildList {
            root.array("_difficultyBeatmapSets")?.forEach { set ->
                val s = set as? JsonObject ?: return@forEach
                val ch = s.string("_beatmapCharacteristicName") ?: "Standard"
                s.array("_difficultyBeatmaps")?.forEach { d ->
                    val o = d as? JsonObject ?: return@forEach
                    val file = o.string("_beatmapFilename") ?: return@forEach
                    add(DifficultyRef(ch, o.string("_difficulty") ?: "?", file))
                }
            }
        }

    fun toJsonString(): String = Json.write(root)
}
