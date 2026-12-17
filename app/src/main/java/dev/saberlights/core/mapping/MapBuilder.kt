package dev.saberlights.core.mapping

import dev.saberlights.core.audio.AudioFeatures
import dev.saberlights.core.json.Json
import dev.saberlights.core.json.jsonObj
import dev.saberlights.core.lights.LightOptions
import dev.saberlights.core.lights.LightShowGenerator
import dev.saberlights.core.map.DifficultyFile
import dev.saberlights.core.map.InfoDat
import dev.saberlights.core.map.MapColors
import dev.saberlights.core.map.MapFormat
import dev.saberlights.core.map.MapPackage
import dev.saberlights.core.map.NoteRef

data class DifficultyStats(
    val difficulty: MapDifficulty,
    val notes: Int,
    val nps: Double,
    val walls: Int = 0,
    val bombs: Int = 0,
    val arcs: Int = 0,
    val chains: Int = 0,
)

/** Elementos opcionales que el usuario puede activar o no, cada uno por separado. */
data class MapExtras(
    val walls: Boolean = true,
    val bombs: Boolean = true,
    val arcsAndChains: Boolean = true,
)

class GeneratedMap(val pkg: MapPackage, val stats: List<DifficultyStats>)

data class SongMeta(val title: String, val artist: String)

/**
 * Monta un mapa completo a partir de audio ya alineado (el beat k suena en k * 60 / bpm).
 */
object MapBuilder {

    const val SONG_FILE = "song.egg"
    const val COVER_FILE = "cover.png"

    fun build(
        meta: SongMeta,
        bpm: Double,
        features: AudioFeatures,
        oggBytes: ByteArray,
        coverPng: ByteArray?,
        difficulties: Collection<MapDifficulty>,
        lightOptions: LightOptions,
        environment: String,
        colors: MapColors?,
        extras: MapExtras = MapExtras(),
        seed: Long = 11L,
    ): GeneratedMap {
        require(difficulties.isNotEmpty()) { "Elige al menos una dificultad." }
        val pkg = MapPackage.empty()
        val notesGen = NoteGenerator(seed)
        val lightsGen = LightShowGenerator(lightOptions)
        val flowGen = ArcChainGenerator(seed + 1)
        val hazardGen = ObstacleGenerator(seed + 2)
        val stats = ArrayList<DifficultyStats>()
        val ordered = difficulties.sortedBy { it.rank }

        for (d in ordered) {
            val notes = notesGen.generate(features, bpm, d)
            val diff = DifficultyFile.empty(MapFormat.V3)
            diff.setNotes(notes)
            // Primero arcos y cadenas: los eslabones ocupan celdas que paredes y bombas respetan
            val flow = if (extras.arcsAndChains) flowGen.generate(notes, bpm, features, d) else ArcsAndChains.NONE
            val hazards = if (extras.walls || extras.bombs) {
                hazardGen.generate(
                    notes, bpm, features, d,
                    occupied = flow.chains.flatMap { it.links() },
                    includeWalls = extras.walls,
                    includeBombs = extras.bombs,
                )
            } else Hazards.NONE
            diff.setArcsAndChains(flow)
            diff.setHazards(hazards)
            val show = lightsGen.generate(notes.map { NoteRef(it.beat, it.color) }, bpm, features, features.durationSec)
            diff.replaceLights(show)
            pkg.putText(d.fileName, diff.toJsonString())
            stats += DifficultyStats(
                d, notes.size, NoteGenerator.nps(notes, bpm),
                walls = hazards.obstacles.size, bombs = hazards.bombs.size,
                arcs = flow.arcs.size, chains = flow.chains.size,
            )
        }

        val info = jsonObj(
            "_version" to "2.0.0",
            "_songName" to meta.title.ifBlank { "Sin título" },
            "_songSubName" to "",
            "_songAuthorName" to meta.artist,
            "_levelAuthorName" to "SaberLights",
            "_beatsPerMinute" to bpm,
            "_shuffle" to 0,
            "_shufflePeriod" to 0.5,
            "_previewStartTime" to previewStart(features),
            "_previewDuration" to 10,
            "_songFilename" to SONG_FILE,
            "_coverImageFilename" to if (coverPng != null) COVER_FILE else "",
            "_environmentName" to environment,
            "_allDirectionsEnvironmentName" to "GlassDesertEnvironment",
            "_songTimeOffset" to 0,
            "_difficultyBeatmapSets" to listOf(
                jsonObj(
                    "_beatmapCharacteristicName" to "Standard",
                    "_difficultyBeatmaps" to ordered.map { d ->
                        jsonObj(
                            "_difficulty" to d.key,
                            "_difficultyRank" to d.rank,
                            "_beatmapFilename" to d.fileName,
                            "_noteJumpMovementSpeed" to d.njs,
                            "_noteJumpStartBeatOffset" to 0,
                        )
                    },
                )
            ),
        )
        val infoDat = InfoDat.parse(Json.write(info))
        if (colors != null) infoDat.applyColors(colors)
        pkg.putText("Info.dat", infoDat.toJsonString())
        pkg.put(SONG_FILE, oggBytes)
        if (coverPng != null) pkg.put(COVER_FILE, coverPng)
        return GeneratedMap(pkg, stats)
    }

    /** Vista previa en el menú: empieza en la parte con más energía. */
    fun previewStart(f: AudioFeatures): Double {
        if (f.durationSec < 20) return 0.0
        var best = 0.0
        var bestE = -1.0
        var t = 5.0
        while (t < f.durationSec - 12) {
            val e = f.meanIn(f.rms, t, t + 10).toDouble()
            if (e > bestE) { bestE = e; best = t }
            t += 1.0
        }
        return Math.round(best * 10) / 10.0
    }
}
