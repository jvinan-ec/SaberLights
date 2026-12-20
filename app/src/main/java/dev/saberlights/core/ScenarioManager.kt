package dev.saberlights.core

import dev.saberlights.core.json.Json
import dev.saberlights.core.json.JsonArray
import dev.saberlights.core.json.JsonObject
import dev.saberlights.core.json.JsonString
import dev.saberlights.core.json.JsonValue
import dev.saberlights.core.json.deepCopy
import dev.saberlights.core.json.jsonObj
import dev.saberlights.core.map.DifficultyFile
import dev.saberlights.core.map.InfoDat
import dev.saberlights.core.map.MapFormat
import dev.saberlights.core.map.MapPackage
import dev.saberlights.core.map.UnsupportedMapException

/** Resultado de aplicar un escenario a un mapa: qué se tocó y qué avisar. */
data class ScenarioApplyResult(
    val warnings: List<String>,
    /** Dificultades que recibieron los datos Chroma (vacío si no es Chroma). */
    val chromaAppliedTo: List<String>,
    /** Dificultades que no recibieron Chroma por ser de otro formato (v2/v3). */
    val chromaSkipped: List<String>,
)

/**
 * Copiar el escenario de un mapa a la lista propia y aplicarlo a otro.
 *
 * Un escenario de comunidad no es un nombre: es un entorno oficial base
 * (Info.dat) más, si es Chroma, los comandos que lo remodelan dentro de
 * cada archivo de dificultad. Por eso copiar = guardar base + esos
 * subárboles JSON, y aplicar = escribir la base en el Info.dat y los
 * comandos en cada dificultad del mismo formato (v2/v3) sin tocar
 * notas ni luces. Nunca se escribe un nombre no oficial en
 * _environmentName.
 */
object ScenarioManager {

    private data class Variant(
        val entry: Entry,
        val format: MapFormat,
        val environment: JsonValue?,
        val materials: JsonValue?,
        val key: String,
    )

    private data class Entry(
        val characteristic: String,
        val difficulty: String,
        val rank: Int,
        val fileName: String,
        val obj: JsonObject,
    ) {
        val label get() = if (characteristic == "Standard") difficulty else "$difficulty ($characteristic)"
    }

    private fun entries(info: InfoDat): List<Entry> = buildList {
        info.root.array("_difficultyBeatmapSets")?.forEach { set ->
            val s = set as? JsonObject ?: return@forEach
            val ch = s.string("_beatmapCharacteristicName") ?: "Standard"
            s.array("_difficultyBeatmaps")?.forEach { d ->
                val o = d as? JsonObject ?: return@forEach
                val file = o.string("_beatmapFilename") ?: return@forEach
                add(
                    Entry(
                        characteristic = ch,
                        difficulty = o.string("_difficulty") ?: "?",
                        rank = o.int("_difficultyRank") ?: 0,
                        fileName = file,
                        obj = o,
                    )
                )
            }
        }
    }

    /** Entorno efectivo de una dificultad: _environmentNames[idx] manda sobre el global. */
    private fun effectiveEnvironment(info: InfoDat, entry: Entry): String {
        val names = info.root.array("_environmentNames")
        val idx = entry.obj.int("_environmentNameIdx")
        if (names != null && idx != null) {
            (names.getOrNull(idx) as? JsonString)?.value?.let { return it }
        }
        return info.environment
    }

    private fun customDataKey(format: MapFormat) = if (format == MapFormat.V3) "customData" else "_customData"
    private fun environmentKey(format: MapFormat) = if (format == MapFormat.V3) "environment" else "_environment"
    private fun materialsKey(format: MapFormat) = if (format == MapFormat.V3) "materials" else "_materials"

    private fun isNonEmpty(v: JsonValue?): Boolean = when (v) {
        null -> false
        is JsonArray -> v.isNotEmpty()
        is JsonObject -> v.fields.isNotEmpty()
        else -> true
    }

    /**
     * Extrae el escenario del mapa [pkg] como borrador para guardar en la
     * lista propia (el nombre se puede editar antes de guardar).
     *
     * Si las dificultades traen variantes Chroma distintas, se guarda la
     * de la dificultad más alta presente y queda avisado en el escenario.
     */
    fun extract(pkg: MapPackage, id: String, name: String? = null): SavedScenario {
        val info = pkg.readInfo()
        val entries = entries(info)
        val warnings = mutableListOf<String>()

        // Datos Chroma por dificultad, deduplicados por su JSON exacto.
        val variants = mutableListOf<Variant>()
        var hasAnimationEvents = false
        for (entry in entries) {
            if (!pkg.has(entry.fileName)) continue
            val diff = try {
                DifficultyFile.parse(pkg.text(entry.fileName))
            } catch (e: Exception) {
                continue
            }
            val cd = diff.root.obj(customDataKey(diff.format)) ?: continue
            if (isNonEmpty(cd["customEvents"]) || isNonEmpty(cd["_customEvents"])) {
                hasAnimationEvents = true
            }
            val env = cd[environmentKey(diff.format)]?.takeIf(::isNonEmpty)
            val mat = cd[materialsKey(diff.format)]?.takeIf(::isNonEmpty)
            if (env == null && mat == null) continue
            val key = Json.write(jsonObj("e" to env, "m" to mat))
            variants += Variant(entry, diff.format, env?.deepCopy(), mat?.deepCopy(), key)
        }
        val distinct = variants.distinctBy { it.key }
        val chosen = variants.maxByOrNull { it.entry.rank }
        if (distinct.size > 1 && chosen != null) {
            warnings += "Las dificultades traían ${distinct.size} variantes del escenario; " +
                "se guardó la de ${chosen.entry.label} (la dificultad más alta)."
        }

        // Base oficial: la de la dificultad elegida (o la más alta si no hay Chroma).
        val baseEntry = chosen?.entry ?: entries.maxByOrNull { it.rank }
        val base = baseEntry?.let { effectiveEnvironment(info, it) } ?: info.environment
        val allBases = entries.map { effectiveEnvironment(info, it) }.distinct()
        if (allBases.size > 1) {
            warnings += "El mapa usa varios entornos base (${allBases.joinToString(", ")}); " +
                "se guardó «$base»."
        }
        if (!InfoDat.isOfficialEnvironment(base)) {
            warnings += "La base «$base» no es un entorno oficial conocido: " +
                "SaberLights no la escribirá en otro mapa."
        }

        // Plataforma .plat y _environmentRemoval legado.
        val rootCd = info.root.obj("_customData")
        val customEnvironment = rootCd?.string("_customEnvironment")
        val customEnvironmentHash = rootCd?.string("_customEnvironmentHash")
        val removal = (chosen?.entry ?: baseEntry)?.obj?.obj("_customData")?.get("_environmentRemoval")
            ?: entries.firstNotNullOfOrNull { it.obj.obj("_customData")?.get("_environmentRemoval") }

        // Requisitos declarados que limitan la copia en Quest.
        val requirements = entries.flatMap { entry ->
            (entry.obj.obj("_customData")?.array("_requirements") ?: JsonArray())
                .mapNotNull { (it as? JsonString)?.value }
        }.distinct()
        for (req in requirements) {
            when {
                req.equals("Vivify", ignoreCase = true) ||
                    req.equals("NoodleExtensions", ignoreCase = true) ->
                    warnings += "El mapa requiere $req: en Quest puede no verse igual y la copia " +
                        "del escenario puede quedar incompleta."
                req.contains("GroupLighting", ignoreCase = true) ||
                    req.equals("GLS", ignoreCase = true) ->
                    warnings += "El escenario usa Group Lighting (GLS): las luces clásicas " +
                        "pueden no encender igual que en el mapa original."
            }
        }
        if (base.contains("Weave", ignoreCase = true)) {
            warnings += "Escenario tipo Weave (Group Lighting): las luces clásicas " +
                "pueden no encender igual que en el mapa original."
        }

        // Animaciones del entorno: no viajan con environment+materials.
        val envData = chosen?.environment
        val usesTrack = envData != null &&
            (containsKey(envData, "track") || containsKey(envData, "_track"))
        if (chosen != null && (usesTrack || hasAnimationEvents)) {
            warnings += "El escenario original tiene animaciones (track/customEvents) que " +
                "no se copian: se verá el escenario quieto, sin moverse."
        }
        if (customEnvironment != null) {
            warnings += "Es una plataforma .plat de PC ($customEnvironment): en Quest no " +
                "tendrá efecto y se verá el entorno base oficial."
        }

        val kind = when {
            chosen != null -> ScenarioKind.CHROMA
            customEnvironment != null -> ScenarioKind.PLATFORM
            else -> ScenarioKind.OFFICIAL
        }
        val defaultName = when (kind) {
            ScenarioKind.OFFICIAL -> base.removeSuffix("Environment")
            else -> info.songName
        }
        return SavedScenario(
            id = id,
            name = name?.takeIf { it.isNotBlank() } ?: defaultName,
            sourceSong = info.songName,
            kind = kind,
            baseEnvironment = base,
            allDirectionsEnvironment = info.allDirectionsEnvironment,
            chromaFormat = chosen?.format,
            environmentData = chosen?.environment,
            materialsData = chosen?.materials,
            environmentRemoval = removal?.deepCopy(),
            customEnvironment = customEnvironment,
            customEnvironmentHash = customEnvironmentHash,
            warnings = warnings,
        )
    }

    /**
     * Avisos a mostrar antes de aplicar [scenario] a un mapa cuyas
     * dificultades son de [targetFormats] (al crear, siempre v3).
     */
    fun warningsFor(scenario: SavedScenario, targetFormats: Collection<MapFormat>): List<String> {
        val warnings = scenario.warnings.toMutableList()
        if (!InfoDat.isOfficialEnvironment(scenario.baseEnvironment)) {
            warnings += "La base «${scenario.baseEnvironment}» no es un entorno oficial " +
                "conocido y no se puede aplicar."
        }
        if (scenario.isChroma) {
            warnings += "Requiere el mod Chroma para verse; sin Chroma se jugará con el " +
                "entorno base oficial."
            val mismatch = targetFormats.distinct().filter { it != scenario.chromaFormat }
            if (mismatch.isNotEmpty()) {
                warnings += "El escenario se copió de dificultades " +
                    "${scenario.chromaFormat?.name?.lowercase()} y no se puede convertir a " +
                    "${mismatch.joinToString(", ") { it.name.lowercase() }}: en esas " +
                    "dificultades solo se aplicará el entorno base, sin la parte Chroma."
            }
        }
        if (scenario.customEnvironment != null &&
            warnings.none { it.contains(".plat") }
        ) {
            warnings += "La plataforma .plat es de PC: en Quest no tendrá efecto y se " +
                "verá el entorno base oficial."
        }
        return warnings.distinct()
    }

    /**
     * Aplica [scenario] sobre [pkg] en memoria: base y 90/360 en el
     * Info.dat, datos Chroma en cada dificultad del mismo formato,
     * «Chroma» en _suggestions de las dificultades que lo reciben y
     * plataforma .plat solo como referencia. Sustituye el escenario que
     * hubiera (quita environment/materials anteriores) sin tocar notas,
     * luces ni conjuntos especiales más allá de su escenario.
     */
    fun apply(pkg: MapPackage, scenario: SavedScenario): ScenarioApplyResult {
        if (!InfoDat.isOfficialEnvironment(scenario.baseEnvironment)) {
            throw UnsupportedMapException(
                "La base «${scenario.baseEnvironment}» no es un entorno oficial conocido: " +
                    "no se escribe en _environmentName para no romper el mapa."
            )
        }
        val info = pkg.readInfo()
        val entries = entries(info)
        val warnings = scenario.warnings.toMutableList()

        info.environment = scenario.baseEnvironment
        val allDir = scenario.allDirectionsEnvironment
        if (allDir != null) {
            if (InfoDat.isOfficialEnvironment(allDir)) {
                info.allDirectionsEnvironment = allDir
            } else {
                warnings += "El entorno 90/360 «$allDir» no es oficial conocido: no se ha escrito."
            }
        }

        // _environmentRemoval legado: el del escenario, o fuera si no trae.
        for (entry in entries) {
            val cd = entry.obj.obj("_customData")
            if (scenario.environmentRemoval != null) {
                val target = cd ?: JsonObject().also { entry.obj["_customData"] = it }
                target["_environmentRemoval"] = scenario.environmentRemoval.deepCopy()
            } else {
                cd?.remove("_environmentRemoval")
            }
        }

        // Plataforma .plat: referencia en el Info.dat, con su aviso.
        val rootCd = info.root.obj("_customData")
        if (scenario.customEnvironment != null) {
            val target = rootCd ?: JsonObject().also { info.root["_customData"] = it }
            target["_customEnvironment"] = JsonString(scenario.customEnvironment)
            if (scenario.customEnvironmentHash != null) {
                target["_customEnvironmentHash"] = JsonString(scenario.customEnvironmentHash)
            } else {
                target.remove("_customEnvironmentHash")
            }
            if (warnings.none { it.contains(".plat") }) {
                warnings += "La plataforma .plat es de PC: en Quest no tendrá efecto y se " +
                    "verá el entorno base oficial."
            }
        } else {
            rootCd?.remove("_customEnvironment")
            rootCd?.remove("_customEnvironmentHash")
        }

        // Dificultades: fuera el escenario anterior, dentro el nuevo si encaja el formato.
        val appliedFiles = mutableSetOf<String>()
        val skippedLabels = mutableListOf<String>()
        val touched = LinkedHashMap<String, String>()
        for (fileName in entries.map { it.fileName }.distinct()) {
            if (!pkg.has(fileName)) continue
            val diff = DifficultyFile.parse(pkg.text(fileName))
            // La geometría de la letra flotante (pool geoPool/geoOutPool)
            // no es parte del escenario: se aparta y se devuelve al
            // final para que aplicar un escenario no borre la letra.
            val lyricEnv = mutableListOf<JsonValue>()
            val lyricMats = LinkedHashMap<String, JsonValue>()
            for (format in MapFormat.entries) {
                diff.root.obj(customDataKey(format))?.let { cd ->
                    (cd[environmentKey(format)] as? JsonArray)?.filterTo(lyricEnv) { item ->
                        val track = (item as? JsonObject)?.string("track").orEmpty()
                        track.startsWith("geoPool") || track.startsWith("geoOutPool")
                    }
                    (cd[materialsKey(format)] as? JsonObject)?.fields?.forEach { (name, mat) ->
                        if (name.startsWith("geoMat") || name.startsWith("geoOutMat")) {
                            lyricMats[name] = mat
                        }
                    }
                    cd.remove(environmentKey(format))
                    cd.remove(materialsKey(format))
                }
            }
            if (scenario.isChroma) {
                if (diff.format == scenario.chromaFormat) {
                    val cd = diff.root.obj(customDataKey(diff.format))
                        ?: JsonObject().also { diff.root[customDataKey(diff.format)] = it }
                    scenario.environmentData?.let {
                        cd[environmentKey(diff.format)] = it.deepCopy()
                    }
                    scenario.materialsData?.let {
                        cd[materialsKey(diff.format)] = it.deepCopy()
                    }
                    appliedFiles += fileName.lowercase()
                } else {
                    skippedLabels += entries.filter { it.fileName == fileName }.map { it.label }
                }
            }
            if (lyricEnv.isNotEmpty() || lyricMats.isNotEmpty()) {
                val cd = diff.root.obj(customDataKey(diff.format))
                    ?: JsonObject().also { diff.root[customDataKey(diff.format)] = it }
                val env = cd.array(environmentKey(diff.format))
                    ?: JsonArray().also { cd[environmentKey(diff.format)] = it }
                env.addAll(lyricEnv)
                val mats = cd.obj(materialsKey(diff.format))
                    ?: JsonObject().also { cd[materialsKey(diff.format)] = it }
                for ((name, mat) in lyricMats) mats[name] = mat
            }
            touched[fileName] = diff.toJsonString()
        }

        // Sin «Chroma» declarado el mod no se activa: a _suggestions (no a
        // _requirements, para que sin Chroma se juegue con la base).
        val appliedLabels = mutableListOf<String>()
        if (appliedFiles.isNotEmpty()) {
            for (entry in entries) {
                if (entry.fileName.lowercase() !in appliedFiles) continue
                appliedLabels += entry.label
                val cd = entry.obj.obj("_customData")
                    ?: JsonObject().also { entry.obj["_customData"] = it }
                val suggestions = cd.array("_suggestions")
                    ?: JsonArray().also { cd["_suggestions"] = it }
                val already = suggestions.any {
                    (it as? JsonString)?.value?.equals("Chroma", ignoreCase = true) == true
                }
                if (!already) suggestions.add(JsonString("Chroma"))
            }
            warnings += "Requiere el mod Chroma para verse; sin Chroma se jugará con el " +
                "entorno base oficial."
        }
        if (scenario.isChroma && skippedLabels.isNotEmpty()) {
            warnings += "En ${skippedLabels.joinToString(", ")} solo se aplicó el entorno " +
                "base: el escenario es ${scenario.chromaFormat?.name?.lowercase()} y esas " +
                "dificultades son de otro formato (la conversión v2↔v3 no está verificada)."
        }

        // Validar el Info.dat resultante reparseándolo antes de escribir nada.
        val infoText = info.toJsonString()
        val reparsed = InfoDat.parse(infoText)
        check(reparsed.environment == scenario.baseEnvironment) {
            "El Info.dat resultante no conserva el entorno base."
        }
        for ((fileName, text) in touched) pkg.putText(fileName, text)
        pkg.putText(pkg.infoFileName, infoText)

        return ScenarioApplyResult(
            warnings = warnings.distinct(),
            chromaAppliedTo = appliedLabels,
            chromaSkipped = skippedLabels,
        )
    }

    private fun containsKey(v: JsonValue, key: String): Boolean = when (v) {
        is JsonObject -> v.containsKey(key) || v.fields.values.any { containsKey(it, key) }
        is JsonArray -> v.any { containsKey(it, key) }
        else -> false
    }
}
