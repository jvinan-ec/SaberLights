package dev.saberlights.core

import dev.saberlights.core.map.DifficultyFile
import dev.saberlights.core.map.MapFormat
import dev.saberlights.core.map.MapPackage

/** Resultado de aplicar/quitar la letra en una canción ya instalada. */
data class LyricsApplyResult(
    /** Dificultades (etiquetas) que recibieron la letra nueva. */
    val applied: List<String>,
    /** Dificultades v2 que no admiten la geometría Chroma v3. */
    val skippedV2: List<String>,
    /** true si alguna dificultad ya traía letra de SaberLights. */
    val hadPrevious: Boolean,
)

/**
 * Letra flotante sobre una canción instalada en CustomLevels (Modificar):
 * sustituye la geometría anterior por la nueva en cada dificultad v3,
 * sin tocar notas, luces ni escenario, y declara Chroma + Noodle
 * Extensions en Info.dat. Quien llama guarda con respaldo previo.
 */
object LyricsManager {

    /** ¿Alguna dificultad del mapa ya lleva letra de SaberLights? */
    fun hasLyrics(pkg: MapPackage): Boolean {
        val info = pkg.readInfo()
        return info.difficulties.filter { pkg.has(it.fileName) }.any { ref ->
            try {
                DifficultyFile.parse(pkg.text(ref.fileName)).hasLyricsGeometry()
            } catch (e: Exception) {
                false
            }
        }
    }

    /**
     * Aplica [options] a todas las dificultades v3 existentes. La letra
     * va en segundos del audio; el desplazamiento del mapa
     * (_songTimeOffset) se compensa para que caiga en su beat.
     */
    fun apply(pkg: MapPackage, options: LyricsOptions, durationSec: Double): LyricsApplyResult {
        require(options.active) { "No hay letra aplicada para poner en la canción." }
        require(durationSec > 0) { "No se pudo saber la duración del audio de la canción." }
        val info = pkg.readInfo()
        val geometry = LyricsLogic.geometry(
            options, info.bpm, durationSec,
            timeShiftSec = -info.songTimeOffset,
        ) ?: throw IllegalStateException(
            "La letra no encaja en la duración de la canción; no se ha tocado nada."
        )
        val applied = ArrayList<String>()
        val skipped = ArrayList<String>()
        var hadPrevious = false
        for (ref in info.difficulties) {
            if (!pkg.has(ref.fileName)) continue
            val diff = DifficultyFile.parse(pkg.text(ref.fileName))
            if (diff.format != MapFormat.V3) {
                skipped += ref.label
                continue
            }
            if (diff.removeLyricsGeometry()) hadPrevious = true
            diff.addLyricsGeometry(geometry)
            pkg.putText(ref.fileName, diff.toJsonString())
            applied += ref.label
        }
        if (applied.isEmpty()) {
            throw IllegalStateException(
                "Las dificultades de esta canción son de formato v2 y no admiten " +
                    "la letra flotante; no se ha tocado nada."
            )
        }
        info.setLyricsRequirements(active = true)
        pkg.putText(pkg.infoFileName, info.toJsonString())
        return LyricsApplyResult(applied, skipped, hadPrevious)
    }

    /** Quita la letra de todas las dificultades y retira los requisitos. */
    fun remove(pkg: MapPackage): LyricsApplyResult {
        val info = pkg.readInfo()
        val cleaned = ArrayList<String>()
        val skipped = ArrayList<String>()
        for (ref in info.difficulties) {
            if (!pkg.has(ref.fileName)) continue
            val diff = DifficultyFile.parse(pkg.text(ref.fileName))
            if (diff.format != MapFormat.V3) {
                skipped += ref.label
                continue
            }
            if (diff.removeLyricsGeometry()) {
                pkg.putText(ref.fileName, diff.toJsonString())
                cleaned += ref.label
            }
        }
        if (cleaned.isNotEmpty()) {
            info.setLyricsRequirements(active = false)
            pkg.putText(pkg.infoFileName, info.toJsonString())
        }
        return LyricsApplyResult(cleaned, skipped, hadPrevious = cleaned.isNotEmpty())
    }
}
