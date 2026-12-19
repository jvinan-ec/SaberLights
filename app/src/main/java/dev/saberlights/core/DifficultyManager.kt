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

/** Qué dificultades tiene un mapa en cada modo, cuáles faltan y qué otros conjuntos trae. */
data class DifficultyPlan(
    val present: List<MapDifficulty>,
    val missing: List<MapDifficulty>,
    /** Conjuntos especiales (360, 90, Lawless…): no se tocan. */
    val otherCharacteristics: List<String>,
    /** Dificultades de un solo sable presentes y que faltan. */
    val oneSaberPresent: List<MapDifficulty> = emptyList(),
    val oneSaberMissing: List<MapDifficulty> = MapDifficulty.entries,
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
        fun keys(characteristic: String) = info.difficulties
            .filter { it.characteristic.equals(characteristic, ignoreCase = true) }
            .map { it.difficulty.lowercase() }
            .toSet()
        val standardKeys = keys("Standard")
        val oneSaberKeys = keys("OneSaber")
        return DifficultyPlan(
            present = MapDifficulty.entries.filter { it.key.lowercase() in standardKeys },
            missing = MapDifficulty.entries.filter { it.key.lowercase() !in standardKeys },
            otherCharacteristics = info.otherCharacteristics,
            oneSaberPresent = MapDifficulty.entries.filter { it.key.lowercase() in oneSaberKeys },
            oneSaberMissing = MapDifficulty.entries.filter { it.key.lowercase() !in oneSaberKeys },
        )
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
            mid = features.mid,
            high = features.high,
            centroid = features.centroid,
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
        oneSaber: Boolean = false,
    ): List<DifficultyStats> {
        val info = pkg.readInfo()
        val plan = plan(info)
        val present = if (oneSaber) plan.oneSaberPresent else plan.present
        val characteristic = if (oneSaber) "OneSaber" else "Standard"
        val wanted = toAdd.distinct().sortedBy { it.rank }
        require(wanted.isNotEmpty()) { "Elige al menos una dificultad para añadir." }
        val already = wanted.filter { it in present }
        require(already.isEmpty()) {
            "El mapa ya tiene: ${already.joinToString(", ") { it.label }}."
        }
        val stats = mutableListOf<DifficultyStats>()
        for (d in wanted) {
            val (text, stat) = MapBuilder.generateDifficulty(
                features, info.bpm, d, lightOptions, extras, oneSaber = oneSaber,
            )
            val fileName = freeFileName(pkg, d, oneSaber)
            pkg.putText(fileName, text)
            info.addDifficulty(characteristic, d.key, d.rank, fileName, d.njs)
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
        oneSaber: Boolean = false,
    ): List<String> {
        val info = pkg.readInfo()
        val plan = plan(info)
        val present = if (oneSaber) plan.oneSaberPresent else plan.present
        val characteristic = if (oneSaber) "OneSaber" else "Standard"
        val wanted = toRemove.distinct()
        require(wanted.isNotEmpty()) { "Elige al menos una dificultad para quitar." }
        val notPresent = wanted.filter { it !in present }
        require(notPresent.isEmpty()) {
            "El mapa no tiene: ${notPresent.joinToString(", ") { it.label }}."
        }
        // Nunca dejar la canción sin ninguna dificultad entre los dos modos.
        val totalLeft = plan.present.size + plan.oneSaberPresent.size - wanted.size
        if (totalLeft < 1) {
            throw UnsupportedMapException(
                "No se pueden quitar todas las dificultades: debe quedar al menos una."
            )
        }
        val removedFiles = mutableListOf<String>()
        for (d in wanted) {
            val fileName = info.removeDifficulty(characteristic, d.key)
            if (fileName != null) {
                pkg.remove(fileName)
                removedFiles += fileName
            }
        }
        pkg.putText(pkg.infoFileName, info.toJsonString())
        return removedFiles
    }

    /** Nombre libre para el .dat nuevo: nunca sobrescribe un archivo huérfano. */
    private fun freeFileName(pkg: MapPackage, d: MapDifficulty, oneSaber: Boolean = false): String {
        val base = if (oneSaber) d.oneSaberFileName else d.fileName
        if (!pkg.has(base)) return base
        val stem = base.removeSuffix(".dat")
        var n = 2
        while (pkg.has("$stem$n.dat")) n++
        return "$stem$n.dat"
    }
}
