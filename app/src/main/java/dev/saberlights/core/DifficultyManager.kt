package dev.saberlights.core

import dev.saberlights.core.audio.AudioFeatures
import dev.saberlights.core.lights.LightOptions
import dev.saberlights.core.map.InfoDat
import dev.saberlights.core.map.MapPackage
import dev.saberlights.core.map.UnsupportedMapException
import dev.saberlights.core.mapping.DifficultyStats
import dev.saberlights.core.mapping.MapBuilder
import dev.saberlights.core.mapping.MapDifficulty
import dev.saberlights.core.mapping.MapExtras
import kotlin.math.abs

/** Qué dificultades estándar tiene un mapa, cuáles faltan y qué otros conjuntos trae. */
data class DifficultyPlan(
    val present: List<MapDifficulty>,
    val missing: List<MapDifficulty>,
    /** Conjuntos no estándar (360, 90, Lawless…): no se tocan. */
    val otherCharacteristics: List<String>,
)

/**
 * Añadir las dificultades estándar que falten a un mapa ya creado y quitar
 * las que sobren, sin tocar las existentes ni los conjuntos especiales.
 *
 * Las nuevas se generan con el generador propio sobre el audio del mapa,
 * usando el BPM del Info.dat (es el que usa el juego para convertir beats a
 * tiempo) y la fase detectada en el audio, para que queden sincronizadas
 * con las que ya trae.
 */
object DifficultyManager {

    fun plan(info: InfoDat): DifficultyPlan {
        val presentKeys = info.difficulties
            .filter { it.characteristic.equals("Standard", ignoreCase = true) }
            .map { it.difficulty.lowercase() }
            .toSet()
        val present = MapDifficulty.entries.filter { it.key.lowercase() in presentKeys }
        val missing = MapDifficulty.entries.filter { it.key.lowercase() !in presentKeys }
        return DifficultyPlan(present, missing, info.otherCharacteristics)
    }

    /**
     * Desplaza los rasgos de audio [shiftSec] en el tiempo: el generador,
     * que supone el beat k en k·60/bpm, produce así notas cuyo beat lleva
     * la fracción de fase real de la canción instalada.
     */
    fun shiftedFeatures(features: AudioFeatures, shiftSec: Double): AudioFeatures =
        AudioFeatures(
            sampleRate = features.sampleRate,
            hopSize = features.hopSize,
            onset = features.onset,
            rms = features.rms,
            low = features.low,
            durationSec = features.durationSec + shiftSec,
            latencySec = features.latencySec + shiftSec,
        )

    /**
     * Fase a aplicar a las notas generadas, en segundos dentro del beat:
     * el primer golpe de la rejilla detectada menos el desplazamiento que ya
     * declare el mapa, módulo el periodo.
     */
    fun phaseShiftSec(gridOffsetSec: Double, songTimeOffsetSec: Double, bpm: Double): Double {
        val period = 60.0 / bpm
        val raw = (gridOffsetSec - songTimeOffsetSec) % period
        return if (raw < 0) raw + period else raw
    }

    /** ¿El BPM detectado en el audio encaja con el del mapa (salvo octava)? */
    fun bpmLooksReliable(infoBpm: Double, detectedBpm: Double): Boolean {
        if (infoBpm <= 0 || detectedBpm <= 0) return false
        return listOf(1.0, 2.0, 0.5).any { factor ->
            abs(detectedBpm * factor - infoBpm) / infoBpm < 0.06
        }
    }

    /**
     * Genera [toAdd] dentro de [pkg] y actualiza su Info.dat. Las
     * dificultades existentes y los conjuntos especiales no se tocan.
     * [features] debe venir ya desplazado con [shiftedFeatures] según la
     * fase del mapa. Devuelve las estadísticas de lo generado.
     */
    fun addDifficulties(
        pkg: MapPackage,
        toAdd: Collection<MapDifficulty>,
        features: AudioFeatures,
        extras: MapExtras,
        lightOptions: LightOptions,
    ): List<DifficultyStats> {
        val info = pkg.readInfo()
        val plan = plan(info)
        val wanted = toAdd.distinct().sortedBy { it.rank }
        require(wanted.isNotEmpty()) { "Elige al menos una dificultad para añadir." }
        val already = wanted.filter { it in plan.present }
        require(already.isEmpty()) {
            "El mapa ya tiene: ${already.joinToString(", ") { it.label }}."
        }
        val stats = mutableListOf<DifficultyStats>()
        for (d in wanted) {
            val (text, stat) = MapBuilder.generateDifficulty(
                features, info.bpm, d, lightOptions, extras,
            )
            val fileName = freeFileName(pkg, d)
            pkg.putText(fileName, text)
            info.addStandardDifficulty(d.key, d.rank, fileName, d.njs)
            stats += stat
        }
        pkg.putText(pkg.infoFileName, info.toJsonString())
        return stats
    }

    /**
     * Quita [toRemove] del paquete y de su Info.dat. Devuelve los archivos
     * eliminados. Nunca deja el mapa sin ninguna dificultad estándar.
     */
    fun removeDifficulties(
        pkg: MapPackage,
        toRemove: Collection<MapDifficulty>,
    ): List<String> {
        val info = pkg.readInfo()
        val plan = plan(info)
        val wanted = toRemove.distinct()
        require(wanted.isNotEmpty()) { "Elige al menos una dificultad para quitar." }
        val notPresent = wanted.filter { it !in plan.present }
        require(notPresent.isEmpty()) {
            "El mapa no tiene: ${notPresent.joinToString(", ") { it.label }}."
        }
        if (plan.present.size - wanted.size < 1) {
            throw UnsupportedMapException(
                "No se pueden quitar todas las dificultades: debe quedar al menos una."
            )
        }
        val removedFiles = mutableListOf<String>()
        for (d in wanted) {
            val fileName = info.removeStandardDifficulty(d.key)
            if (fileName != null) {
                pkg.remove(fileName)
                removedFiles += fileName
            }
        }
        pkg.putText(pkg.infoFileName, info.toJsonString())
        return removedFiles
    }

    /** Nombre libre para el .dat nuevo: nunca sobrescribe un archivo huérfano. */
    private fun freeFileName(pkg: MapPackage, d: MapDifficulty): String {
        if (!pkg.has(d.fileName)) return d.fileName
        var n = 2
        while (pkg.has("${d.key}Standard$n.dat")) n++
        return "${d.key}Standard$n.dat"
    }
}
