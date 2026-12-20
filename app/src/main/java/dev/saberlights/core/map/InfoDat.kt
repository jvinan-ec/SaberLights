package dev.saberlights.core.map

import dev.saberlights.core.json.Json
import dev.saberlights.core.json.JsonArray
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
    val label: String
        get() = when (characteristic) {
            "Standard" -> difficulty
            "OneSaber" -> "$difficulty · un sable"
            else -> "$difficulty ($characteristic)"
        }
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

        /**
         * Entornos oficiales conocidos que se pueden escribir en
         * _environmentName: los clásicos y el de 90/360. Nunca se escribe
         * un nombre que no esté aquí (un escenario de comunidad viaja como
         * datos Chroma sobre una de estas bases, no como nombre propio).
         */
        val OFFICIAL_ENVIRONMENTS: Set<String> = EnvironmentCatalog.IDS

        fun isOfficialEnvironment(name: String?): Boolean = name in OFFICIAL_ENVIRONMENTS
    }

    val songName: String get() = root.string("_songName") ?: "Sin título"
    val songSubName: String get() = root.string("_songSubName") ?: ""
    val songAuthor: String get() = root.string("_songAuthorName") ?: ""
    val levelAuthor: String get() = root.string("_levelAuthorName") ?: ""
    val bpm: Double get() = root.double("_beatsPerMinute") ?: 120.0
    /** Desplazamiento del audio respecto a los beats, en segundos. */
    val songTimeOffset: Double get() = root.double("_songTimeOffset") ?: 0.0
    val songFileName: String get() = root.string("_songFilename") ?: "song.egg"
    var coverImageFileName: String
        get() = root.string("_coverImageFilename") ?: ""
        set(value) { root["_coverImageFilename"] = JsonString(value) }

    var environment: String
        get() = root.string("_environmentName") ?: "DefaultEnvironment"
        set(value) {
            root["_environmentName"] = JsonString(value)
            // En v2.1 la lista _environmentNames manda sobre _environmentName: la dejamos coherente
            if (root.containsKey("_environmentNames")) useSingleEnvironmentList(value)
        }

    /** Entorno para 90/360 (_allDirectionsEnvironmentName); null si no declara. */
    var allDirectionsEnvironment: String?
        get() = root.string("_allDirectionsEnvironmentName")
        set(value) {
            if (value == null) root.remove("_allDirectionsEnvironmentName")
            else root["_allDirectionsEnvironmentName"] = JsonString(value)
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

    /**
     * Características especiales que no tratamos (360, 90, Lawless…):
     * ni el conjunto estándar ni el de un solo sable.
     */
    val otherCharacteristics: List<String>
        get() = root.array("_difficultyBeatmapSets")
            ?.mapNotNull { (it as? JsonObject)?.string("_beatmapCharacteristicName") }
            ?.filter {
                !it.equals("Standard", ignoreCase = true) &&
                    !it.equals("OneSaber", ignoreCase = true)
            }
            ?.distinct()
            ?: emptyList()

    private fun characteristicSet(
        characteristic: String,
        create: Boolean = false,
    ): JsonObject? {
        val sets = root.array("_difficultyBeatmapSets") ?: return null
        val existing = sets.firstOrNull {
            (it as? JsonObject)?.string("_beatmapCharacteristicName")
                ?.equals(characteristic, ignoreCase = true) == true
        } as? JsonObject
        if (existing != null || !create) return existing
        val created = jsonObj(
            "_beatmapCharacteristicName" to characteristic,
            "_difficultyBeatmaps" to emptyList<Any>(),
        )
        // El estándar va primero; los demás conjuntos, detrás.
        if (characteristic.equals("Standard", ignoreCase = true)) sets.add(0, created)
        else sets.add(created)
        return created
    }

    /**
     * Añade una dificultad al conjunto estándar, ordenada por rango y
     * heredando índices de entorno/color de una dificultad estándar ya
     * presente si los hubiera. Los demás conjuntos no se tocan.
     */
    fun addStandardDifficulty(difficulty: String, rank: Int, fileName: String, njs: Double) =
        addDifficulty("Standard", difficulty, rank, fileName, njs)

    fun addDifficulty(
        characteristic: String,
        difficulty: String,
        rank: Int,
        fileName: String,
        njs: Double,
    ) {
        val set = characteristicSet(characteristic, create = true)
            ?: throw UnsupportedMapException("El Info.dat no tiene conjuntos de dificultad.")
        val beatmaps = set.array("_difficultyBeatmaps")
            ?: JsonArray().also { set["_difficultyBeatmaps"] = it }
        require(beatmaps.none {
            (it as? JsonObject)?.string("_difficulty")?.equals(difficulty, ignoreCase = true) == true
        }) { "La dificultad $difficulty ya está en el mapa." }
        val entry = jsonObj(
            "_difficulty" to difficulty,
            "_difficultyRank" to rank,
            "_beatmapFilename" to fileName,
            "_noteJumpMovementSpeed" to njs,
            "_noteJumpStartBeatOffset" to 0,
        )
        val donor = (beatmaps.firstOrNull() as? JsonObject)
            ?: root.array("_difficultyBeatmapSets")
                ?.flatMap { ((it as? JsonObject)?.array("_difficultyBeatmaps") ?: emptyList()) }
                ?.firstOrNull() as? JsonObject
        donor?.get("_environmentNameIdx")?.let { entry["_environmentNameIdx"] = it }
        donor?.get("_beatmapColorSchemeIdx")?.let { entry["_beatmapColorSchemeIdx"] = it }
        val insertAt = beatmaps.indexOfFirst {
            ((it as? JsonObject)?.int("_difficultyRank") ?: Int.MAX_VALUE) > rank
        }.let { if (it < 0) beatmaps.size else it }
        beatmaps.add(insertAt, entry)
    }

    /**
     * Quita una dificultad del conjunto estándar y devuelve su archivo.
     * Los demás conjuntos quedan intactos.
     */
    fun removeStandardDifficulty(difficulty: String): String? =
        removeDifficulty("Standard", difficulty)

    fun removeDifficulty(characteristic: String, difficulty: String): String? {
        val set = characteristicSet(characteristic) ?: return null
        val beatmaps = set.array("_difficultyBeatmaps") ?: return null
        val index = beatmaps.indexOfFirst {
            (it as? JsonObject)?.string("_difficulty")?.equals(difficulty, ignoreCase = true) == true
        }
        if (index < 0) return null
        val removed = beatmaps.removeAt(index) as? JsonObject
        return removed?.string("_beatmapFilename")
    }

    /**
     * Declara (o retira) Chroma y Noodle Extensions en _requirements de
     * cada dificultad, conservando los demás requisitos que hubiera.
     * Con letra flotante el juego avisa si faltan los mods.
     */
    fun setLyricsRequirements(active: Boolean) {
        val mods = listOf("Chroma", "Noodle Extensions")
        forEachDifficulty { d ->
            val cd = d.obj("_customData") ?: JsonObject().also { d["_customData"] = it }
            val current = cd.array("_requirements")
                ?.mapNotNull { (it as? JsonString)?.value }
                .orEmpty()
            val updated = if (active) {
                current + mods.filter { m -> current.none { it.equals(m, ignoreCase = true) } }
            } else {
                current.filter { c -> mods.none { it.equals(c, ignoreCase = true) } }
            }
            if (updated.isEmpty()) cd.remove("_requirements")
            else cd["_requirements"] = toJson(updated)
        }
    }

    fun toJsonString(): String = Json.write(root)
}
