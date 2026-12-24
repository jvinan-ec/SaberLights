package dev.saberlights.core.mapping

import dev.saberlights.core.LyricsLogic
import dev.saberlights.core.LyricsOptions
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

/** Con qué sables se crea el mapa: dos, uno solo o ambos modos en la misma canción. */
enum class SaberMode(val label: String, val detail: String) {
    TWO("Dos sables", "El modo de siempre, rojo y azul"),
    ONE("Un solo sable", "Un solo color, flujo de una mano"),
    BOTH("Ambos", "Dos sables y un solo sable en la misma canción");

    val characteristics: List<String>
        get() = when (this) {
            TWO -> listOf("Standard")
            ONE -> listOf("OneSaber")
            BOTH -> listOf("Standard", "OneSaber")
        }

    companion object {
        fun fromName(name: String?): SaberMode =
            entries.firstOrNull { it.name == name } ?: TWO
    }
}

data class DifficultyStats(
    val difficulty: MapDifficulty,
    /** Conjunto al que pertenece: "Standard" (dos sables) u "OneSaber". */
    val characteristic: String = "Standard",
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
        saberMode: SaberMode = SaberMode.TWO,
        lyrics: LyricsOptions = LyricsOptions(),
        lyricsTimeShiftSec: Double = 0.0,
        rhythmSource: RhythmSource = RhythmSource.HITS,
        onProgress: (Float) -> Unit = {},
    ): GeneratedMap {
        require(difficulties.isNotEmpty()) { "Elige al menos una dificultad." }
        val pkg = MapPackage.empty()
        val stats = ArrayList<DifficultyStats>()
        val ordered = difficulties.sortedBy { it.rank }
        // La geometría de la letra es idéntica en todas las
        // dificultades: se calcula UNA vez y se comparte (antes se
        // regeneraba 5-10 veces y crear el mapa tardaba minutos).
        // Compartir las referencias es seguro: cada dificultad solo
        // las lee al serializar su JSON.
        val lyricsGeometry = if (lyrics.active) {
            LyricsLogic.geometry(lyrics, bpm, features.durationSec, lyricsTimeShiftSec)
        } else null
        val total = saberMode.characteristics.size * ordered.size
        var done = 0
        for (characteristic in saberMode.characteristics) {
            val oneSaber = characteristic == "OneSaber"
            for (d in ordered) {
                val (text, stat) = generateDifficulty(
                    features, bpm, d, lightOptions, extras, seed, danceStyle, oneSaber,
                    lyrics, lyricsTimeShiftSec, rhythmSource,
                    precomputedLyricsGeometry = lyricsGeometry,
                )
                pkg.putText(if (oneSaber) d.oneSaberFileName else d.fileName, text)
                stats += stat
                done++
                onProgress(done.toFloat() / total)
            }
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
            "_difficultyBeatmapSets" to saberMode.characteristics.map { characteristic ->
                jsonObj(
                    "_beatmapCharacteristicName" to characteristic,
                    "_difficultyBeatmaps" to ordered.map { d ->
                        jsonObj(
                            "_difficulty" to d.key,
                            "_difficultyRank" to d.rank,
                            "_beatmapFilename" to
                                if (characteristic == "OneSaber") d.oneSaberFileName else d.fileName,
                            "_noteJumpMovementSpeed" to d.njs,
                            "_noteJumpStartBeatOffset" to 0,
                            // Con letra flotante el juego avisa si faltan
                            // Chroma o Noodle Extensions, en vez de fallar
                            // en silencio sin mostrar el texto.
                            "_customData" to if (lyrics.active) jsonObj(
                                "_requirements" to listOf("Chroma", "Noodle Extensions"),
                            ) else jsonObj(),
                        )
                    },
                )
            },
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
        oneSaber: Boolean = false,
        lyrics: LyricsOptions = LyricsOptions(),
        lyricsTimeShiftSec: Double = 0.0,
        rhythmSource: RhythmSource = RhythmSource.HITS,
        precomputedLyricsGeometry: LyricsLogic.LyricsGeometry? = null,
    ): Pair<String, DifficultyStats> {
        // Puerta de voz: frases cantadas según la letra aplicada, ya en
        // segundos del audio alineado. Sin letra, la voz va sin puerta.
        val lyricPhrases = if (rhythmSource == RhythmSource.VOICE && lyrics.active) {
            val sorted = lyrics.lines.sortedBy { it.timeSec }
            sorted.mapIndexed { i, line ->
                val start = line.timeSec + lyrics.offsetSec + lyricsTimeShiftSec
                val next = sorted.getOrNull(i + 1)?.timeSec
                    ?.plus(lyrics.offsetSec + lyricsTimeShiftSec)
                start to minOf(next ?: (start + 4.0), start + 6.0)
            }
        } else emptyList()
        val notes = NoteGenerator(
            seed, danceStyle, extras.dotNotes, oneSaber, rhythmSource, lyricPhrases,
        ).generate(features, bpm, d)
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
        if (lyrics.active) {
            (precomputedLyricsGeometry
                ?: LyricsLogic.geometry(lyrics, bpm, features.durationSec, lyricsTimeShiftSec))
                ?.let { diff.addLyricsGeometry(it) }
        }
        val show = LightShowGenerator(lightOptions)
            .generate(notes.map { NoteRef(it.beat, it.color) }, bpm, features, features.durationSec)
        diff.replaceLights(show)
        val stats = DifficultyStats(
            d,
            characteristic = if (oneSaber) "OneSaber" else "Standard",
            notes = notes.size, nps = NoteGenerator.nps(notes, bpm),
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
