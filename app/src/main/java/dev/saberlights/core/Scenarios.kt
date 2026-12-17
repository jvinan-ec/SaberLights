package dev.saberlights.core

import dev.saberlights.core.json.Json
import dev.saberlights.core.json.JsonArray
import dev.saberlights.core.json.JsonObject
import dev.saberlights.core.json.JsonValue
import dev.saberlights.core.json.deepCopy
import dev.saberlights.core.json.jsonObj
import dev.saberlights.core.map.MapFormat

/** De dónde sale un escenario guardado y qué necesita para verse. */
enum class ScenarioKind {
    /** Solo un entorno oficial del juego: se ve siempre, sin mods. */
    OFFICIAL,

    /**
     * Escenario de comunidad hecho con Chroma: los comandos que remodelan
     * el entorno base viajan dentro de cada archivo de dificultad
     * (customData.environment/materials en v3, _customData._environment/
     * _materials en v2) y solo se ven si Chroma está activo.
     */
    CHROMA,

    /**
     * Plataforma .plat de PC (CustomPlatforms): se referencia en el
     * Info.dat (_customData._customEnvironment). En Quest no hay cargador
     * verificado, así que allí se verá el entorno base oficial.
     */
    PLATFORM,
}

/**
 * Un escenario de la lista propia del usuario, copiado de una canción
 * instalada o guardado como favorito oficial.
 *
 * [environmentData] y [materialsData] son los subárboles JSON de Chroma
 * tal cual venían en la dificultad de origen (copia profunda), y
 * [chromaFormat] guarda su formato: al aplicar solo se escriben en
 * dificultades del mismo formato, porque la conversión v2↔v3 del array
 * de entorno no está verificada.
 */
data class SavedScenario(
    val id: String,
    val name: String,
    /** Canción de la que se copió (o «Favorito» si es oficial guardado a mano). */
    val sourceSong: String,
    val kind: ScenarioKind,
    /** Entorno oficial base sobre el que trabaja el escenario. */
    val baseEnvironment: String,
    val allDirectionsEnvironment: String? = null,
    val chromaFormat: MapFormat? = null,
    val environmentData: JsonValue? = null,
    val materialsData: JsonValue? = null,
    /** _environmentRemoval legado (deprecado), si el mapa de origen lo traía. */
    val environmentRemoval: JsonValue? = null,
    val customEnvironment: String? = null,
    val customEnvironmentHash: String? = null,
    /** Avisos detectados al copiar (animaciones, variantes, mods…). */
    val warnings: List<String> = emptyList(),
) {
    val isChroma get() = kind == ScenarioKind.CHROMA && environmentData != null

    /** Qué hace falta para verlo, en una frase para la lista. */
    val requirementLabel: String
        get() = when (kind) {
            ScenarioKind.OFFICIAL -> "Oficial · sin mods"
            ScenarioKind.CHROMA -> "Chroma · requiere el mod Chroma"
            ScenarioKind.PLATFORM -> "Plataforma .plat · solo PC, en Quest se ve la base"
        }

    companion object {
        /** Escenario oficial suelto (selector o favorito), sin datos de comunidad. */
        fun official(
            environment: String,
            name: String,
            id: String = "official:$environment",
            sourceSong: String = "Favorito",
        ) = SavedScenario(
            id = id,
            name = name,
            sourceSong = sourceSong,
            kind = ScenarioKind.OFFICIAL,
            baseEnvironment = environment,
            allDirectionsEnvironment = "GlassDesertEnvironment",
        )
    }
}

/** Quita un escenario de la colección por id (borrado de la lista propia). */
fun List<SavedScenario>.withoutScenario(id: String): List<SavedScenario> =
    filterNot { it.id == id }

/**
 * Codec puro de la colección de escenarios: JSON con versión, usando el
 * parser propio para que los subárboles Chroma se conserven tal cual.
 * Lo que no se reconoce se ignora en vez de romper la lista entera.
 */
object ScenariosCodec {

    private const val VERSION = 1

    fun encode(scenarios: List<SavedScenario>): String {
        val items = scenarios.map { s ->
            jsonObj(
                "id" to s.id,
                "name" to s.name,
                "sourceSong" to s.sourceSong,
                "kind" to s.kind.name,
                "baseEnvironment" to s.baseEnvironment,
                "allDirectionsEnvironment" to s.allDirectionsEnvironment,
                "chromaFormat" to s.chromaFormat?.name,
                "environmentData" to s.environmentData?.deepCopy(),
                "materialsData" to s.materialsData?.deepCopy(),
                "environmentRemoval" to s.environmentRemoval?.deepCopy(),
                "customEnvironment" to s.customEnvironment,
                "customEnvironmentHash" to s.customEnvironmentHash,
                "warnings" to s.warnings,
            )
        }
        return Json.write(jsonObj("version" to VERSION, "scenarios" to items))
    }

    fun decode(text: String): List<SavedScenario> {
        val root = try {
            Json.parseObject(text)
        } catch (e: Exception) {
            return emptyList()
        }
        if (root.int("version") != VERSION) return emptyList()
        val arr = root.array("scenarios") ?: return emptyList()
        return arr.mapNotNull { item -> (item as? JsonObject)?.let(::decodeOne) }
    }

    private fun decodeOne(o: JsonObject): SavedScenario? {
        val id = o.string("id")?.takeIf { it.isNotBlank() } ?: return null
        val base = o.string("baseEnvironment")?.takeIf { it.isNotBlank() } ?: return null
        val kind = ScenarioKind.entries.firstOrNull { it.name == o.string("kind") }
            ?: ScenarioKind.OFFICIAL
        val format = MapFormat.entries.firstOrNull { it.name == o.string("chromaFormat") }
        val warnings = (o.array("warnings") ?: JsonArray())
            .mapNotNull { (it as? dev.saberlights.core.json.JsonString)?.value }
        return SavedScenario(
            id = id,
            name = o.string("name")?.takeIf { it.isNotBlank() } ?: base,
            sourceSong = o.string("sourceSong") ?: "",
            kind = kind,
            baseEnvironment = base,
            allDirectionsEnvironment = o.string("allDirectionsEnvironment"),
            chromaFormat = format,
            environmentData = o["environmentData"]?.takeUnless { it is dev.saberlights.core.json.JsonNull }?.deepCopy(),
            materialsData = o["materialsData"]?.takeUnless { it is dev.saberlights.core.json.JsonNull }?.deepCopy(),
            environmentRemoval = o["environmentRemoval"]?.takeUnless { it is dev.saberlights.core.json.JsonNull }?.deepCopy(),
            customEnvironment = o.string("customEnvironment"),
            customEnvironmentHash = o.string("customEnvironmentHash"),
            warnings = warnings,
        )
    }
}
