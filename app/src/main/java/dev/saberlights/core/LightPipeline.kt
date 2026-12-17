package dev.saberlights.core

import dev.saberlights.core.audio.AudioFeatures
import dev.saberlights.core.lights.LightOptions
import dev.saberlights.core.lights.LightShowGenerator
import dev.saberlights.core.map.DifficultyFile
import dev.saberlights.core.map.DifficultyRef
import dev.saberlights.core.map.MapColors
import dev.saberlights.core.map.MapFormat
import dev.saberlights.core.map.MapPackage

data class DifficultySummary(
    val ref: DifficultyRef,
    val format: MapFormat,
    val noteCount: Int,
    val existingLights: Int,
)

data class MapSummary(
    val songName: String,
    val songAuthor: String,
    val bpm: Double,
    val environment: String,
    val classicEnvironment: Boolean,
    val songFileName: String,
    val difficulties: List<DifficultySummary>,
    /** Dificultades estándar presentes/faltantes y conjuntos especiales. */
    val difficultyPlan: DifficultyPlan,
)

data class LightResult(val difficulty: DifficultyRef, val eventCount: Int)

/** Une las piezas: lee el mapa, genera luces para cada dificultad y las escribe. */
object LightPipeline {

    fun inspect(pkg: MapPackage): MapSummary {
        val info = pkg.readInfo()
        val diffs = info.difficulties.filter { pkg.has(it.fileName) }.map { ref ->
            val d = DifficultyFile.parse(pkg.text(ref.fileName))
            DifficultySummary(ref, d.format, d.notes().size, d.existingLightCount())
        }
        return MapSummary(
            songName = info.songName,
            songAuthor = info.songAuthor,
            bpm = info.bpm,
            environment = info.environment,
            classicEnvironment = info.usesClassicEnvironment,
            songFileName = info.songFileName,
            difficulties = diffs,
            difficultyPlan = DifficultyManager.plan(info),
        )
    }

    /**
     * @param selectedFiles dificultades a iluminar (nombre de archivo); vacío = todas
     * @param environment si no es null, cambia el entorno del mapa
     * @param colors si no es null, aplica esos colores a todo el mapa
     */
    fun applyLights(
        pkg: MapPackage,
        features: AudioFeatures?,
        options: LightOptions,
        selectedFiles: Set<String> = emptySet(),
        environment: String? = null,
        colors: MapColors? = null,
    ): List<LightResult> {
        val info = pkg.readInfo()
        val generator = LightShowGenerator(options)
        val results = ArrayList<LightResult>()
        for (ref in info.difficulties) {
            if (selectedFiles.isNotEmpty() && ref.fileName !in selectedFiles) continue
            if (!pkg.has(ref.fileName)) continue
            val diff = DifficultyFile.parse(pkg.text(ref.fileName))
            val show = generator.generate(diff.notes(), info.bpm, features)
            diff.replaceLights(show)
            pkg.putText(ref.fileName, diff.toJsonString())
            results += LightResult(ref, show.size)
        }
        var infoChanged = false
        if (environment != null && environment != info.environment) {
            info.environment = environment
            infoChanged = true
        }
        if (colors != null) {
            info.applyColors(colors)
            infoChanged = true
        }
        if (infoChanged) pkg.putText(pkg.infoFileName, info.toJsonString())
        return results
    }
}
