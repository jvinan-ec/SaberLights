package dev.saberlights.core.mapping

import dev.saberlights.core.SavedScenario
import dev.saberlights.core.ScenarioManager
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
    val dotNotes: Int = 0,
    val arcs: Int = 0,
    val chains: Int = 0,
)

/**
 * Elementos opcionales y cuánto de cada uno, por separado: notas de punto,
 * paredes, bombas, arcos (cantidad y forma) y cadenas. «Pocas» es suave
 * para ritmos tranquilos; «Muchas» carga las partes fuertes.
 */
data class MapExtras(
    val dotNotes: ExtraAmount = ExtraAmount.NORMAL,
    val walls: ExtraAmount = ExtraAmount.NORMAL,
    val bombs: ExtraAmount = ExtraAmount.NORMAL,
    val arcMode: ArcMode = ArcMode.CURVED,
    val arcs: ExtraAmount = ExtraAmount.NORMAL,
    val chains: ExtraAmount = ExtraAmount.NORMAL,
)

class GeneratedMap(
    val pkg: MapPackage,
    val stats: List<DifficultyStats>,
    /** Avisos del escenario aplicado al crear (Chroma, .plat, formato…). */
    val scenarioWarnings: List<String> = emptyList(),
)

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
        scenario: SavedScenario? = null,
        coverFileName: String = COVER_FILE,
        danceStyle: DanceStyle = DanceStyle.NONE,
    ): GeneratedMap {
        require(difficulties.isNotEmpty()) { "Elige al menos una dificultad." }
        val pkg = MapPackage.empty()
        val stats = ArrayList<DifficultyStats>()
        val ordered = difficulties.sortedBy { it.rank }

        for (d in ordered) {
            val (text, stat) = generateDifficulty(features, bpm, d, lightOptions, extras, seed, danceStyle)
            pkg.putText(d.fileName, text)
            stats += stat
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
            "_coverImageFilename" to if (coverPng != null) coverFileName else "",
            "_environmentName" to (scenario?.baseEnvironment ?: environment),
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
        pkg.putText("Info.dat", Json.write(info))
        // Escenario guardado: base + datos Chroma en las dificultades v3
        // recién generadas (si el escenario es v2, solo la base, con aviso).
        // Los colores propios se aplican después: pisan el esquema de
        // colores del mapa, así que pueden cambiar el aspecto del
        // escenario; la pantalla de Crear lo avisa antes.
        val scenarioWarnings = if (scenario != null) {
            ScenarioManager.apply(pkg, scenario).warnings
        } else emptyList()
        if (colors != null) {
            val infoDat = pkg.readInfo()
            infoDat.applyColors(colors)
            pkg.putText("Info.dat", infoDat.toJsonString())
        }
        pkg.put(SONG_FILE, oggBytes)
        if (coverPng != null) pkg.put(coverFileName, coverPng)
        return GeneratedMap(pkg, stats, scenarioWarnings)
    }

    /**
     * Genera una sola dificultad (notas, extras y luces) sobre audio ya
     * alineado con la rejilla de beats. Lo usan Crear mapas y añadir
     * dificultades a un mapa instalado.
     */
    fun generateDifficulty(
        features: AudioFeatures,
        bpm: Double,
        d: MapDifficulty,
        lightOptions: LightOptions,
        extras: MapExtras = MapExtras(),
        seed: Long = 11L,
        danceStyle: DanceStyle = DanceStyle.NONE,
    ): Pair<String, DifficultyStats> {
        val notes = NoteGenerator(seed, danceStyle, extras.dotNotes).generate(features, bpm, d)
        val diff = DifficultyFile.empty(MapFormat.V3)
        diff.setNotes(notes)
        // Primero arcos y cadenas: los eslabones ocupan celdas que paredes y bombas respetan
        val flow = ArcChainGenerator(seed + 1, danceStyle, extras.arcMode, extras.arcs, extras.chains)
            .generate(notes, bpm, features, d)
        val hazards = if (extras.walls != ExtraAmount.NONE || extras.bombs != ExtraAmount.NONE) {
            ObstacleGenerator(seed + 2, danceStyle, extras.walls, extras.bombs).generate(
                notes, bpm, features, d,
                occupied = flow.chains.flatMap { it.links() },
                includeWalls = extras.walls != ExtraAmount.NONE,
                includeBombs = extras.bombs != ExtraAmount.NONE,
            )
        } else Hazards.NONE
        diff.setArcsAndChains(flow)
        diff.setHazards(hazards)
        val show = LightShowGenerator(lightOptions)
            .generate(notes.map { NoteRef(it.beat, it.color) }, bpm, features, features.durationSec)
        diff.replaceLights(show)
        val stats = DifficultyStats(
            d, notes.size, NoteGenerator.nps(notes, bpm),
            walls = hazards.obstacles.size, bombs = hazards.bombs.size,
            dotNotes = notes.count { it.dir == Cut.ANY },
            arcs = flow.arcs.size, chains = flow.chains.size,
        )
        return diff.toJsonString() to stats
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
