package dev.saberlights.ui

import android.app.Application
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.saberlights.android.AudioDecoder
import dev.saberlights.android.CoverArt
import dev.saberlights.android.CoverColorsExtractor
import dev.saberlights.android.DownloadsSaver
import dev.saberlights.android.PcmAudio
import dev.saberlights.android.VorbisEncoder
import dev.saberlights.android.CoverSearchClient
import dev.saberlights.android.LyricsClient
import dev.saberlights.core.AutoCoverLogic
import dev.saberlights.core.CoverCandidate
import dev.saberlights.core.LyricLine
import dev.saberlights.core.LyricsLogic
import dev.saberlights.core.LyricsOptions
import dev.saberlights.core.LyricsPosition
import dev.saberlights.core.LyricsEffect
import dev.saberlights.core.LyricsStyle
import dev.saberlights.core.Trim
import dev.saberlights.core.TrimSpec
import dev.saberlights.core.SavedScenario
import dev.saberlights.core.audio.AudioAnalyzer
import dev.saberlights.core.audio.AudioFeatures
import dev.saberlights.core.audio.BeatGrid
import dev.saberlights.core.audio.TempoTracker
import dev.saberlights.core.lights.Intensity
import dev.saberlights.core.lights.LightOptions
import dev.saberlights.core.map.MapColors
import dev.saberlights.core.mapping.ArcMode
import dev.saberlights.core.mapping.DanceStyle
import dev.saberlights.core.mapping.ExtraAmount
import dev.saberlights.core.mapping.DifficultyStats
import dev.saberlights.core.mapping.MapBuilder
import dev.saberlights.core.mapping.MapDifficulty
import dev.saberlights.core.mapping.MapExtras
import dev.saberlights.core.mapping.RhythmSource
import dev.saberlights.core.mapping.SaberMode
import dev.saberlights.core.mapping.SongMeta
import dev.saberlights.core.preview.MapPreview
import dev.saberlights.core.preview.MapPreviewReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

data class CreateState(
    val sourceName: String? = null,
    /** URI de la canción elegida, para escucharla antes de crear el mapa. */
    val sourceUri: Uri? = null,
    val title: String = "",
    val artist: String = "",
    val durationSec: Double = 0.0,
    val detectedBpm: Double? = null,
    val bpmText: String = "",
    val difficulties: Set<MapDifficulty> = MapDifficulty.entries.toSet(),
    /** Dos sables, un solo sable o ambos modos en la misma canción. */
    val saberMode: SaberMode = SaberMode.TWO,
    /** A qué ritmo salen los cubitos: golpes fuertes, voz o batería. */
    val rhythmSource: RhythmSource = RhythmSource.HITS,
    /** Estilo de baile elegido a mano; Sin estilo = el mapa de siempre. */
    val danceStyle: DanceStyle = DanceStyle.NONE,
    /** Cuánto de cada extra, por separado. Pocas = suave para ritmos tranquilos. */
    val dotNotes: ExtraAmount = ExtraAmount.NORMAL,
    val walls: ExtraAmount = ExtraAmount.NORMAL,
    val bombs: ExtraAmount = ExtraAmount.NORMAL,
    val arcMode: ArcMode = ArcMode.CURVED,
    val arcs: ExtraAmount = ExtraAmount.NORMAL,
    val chains: ExtraAmount = ExtraAmount.NORMAL,
    /** Extras avanzados desplegados; apagado = todo en normal y sin estilo. */
    val advancedExtras: Boolean = false,
    val environment: String = "BigMirrorEnvironment",
    /** Escenario guardado elegido (manda sobre [environment], que guarda su base). */
    val scenarioId: String? = null,
    /** Avisos del escenario aplicado al crear (Chroma, .plat, formato…). */
    val notice: String? = null,
    /** Carátula elegida con el buscador (JPEG 512×512); null = portada generada. */
    val coverJpeg: ByteArray? = null,
    /** Qué carátula se eligió (álbum · fuente), para mostrarlo en Crear. */
    val coverLabel: String? = null,
    /** Buscar sola carátula, título y artista al elegir la música. */
    val autoCoverEnabled: Boolean = true,
    /** Aviso discreto de la búsqueda automática (una línea bajo la tarjeta). */
    val autoCoverNotice: String? = null,
    /** Colores propuestos a juego con la carátula (elegida o la de la canción). */
    val coverColors: MapColors? = null,
    /** Recorte de la música para el mapa: solo entra el trozo elegido. */
    val trimEnabled: Boolean = false,
    val trimStartSec: Double = 0.0,
    val trimEndSec: Double = 0.0,
    /** Fundido de entrada y salida del trozo, en segundos (0, 1 o 2). */
    val trimFadeSec: Double = 0.0,
    /** Letra flotante en el mapa (necesita Chroma y Noodle Extensions). */
    val lyricsEnabled: Boolean = false,
    val lyricsPosition: LyricsPosition = LyricsPosition.TOP_BACKGROUND,
    val lyricsStyle: LyricsStyle = LyricsStyle.LEGIBLE,
    /** Efecto de entrada de la letra; sin efecto = diseño validado. */
    val lyricsEffect: LyricsEffect = LyricsEffect.NONE,
    /** Colores del karaoke: frase que se canta y frase siguiente. */
    val lyricsCurrentColor: dev.saberlights.core.map.Rgb =
        dev.saberlights.core.map.Rgb(1.0f, 0.857f, 0.043f),
    val lyricsNextColor: dev.saberlights.core.map.Rgb =
        dev.saberlights.core.map.Rgb(0.45f, 0.45f, 0.5f),
    /** Ajuste fino de la letra en segundos (+ retrasa, − adelanta). */
    val lyricsOffsetSec: Double = 0.0,
    val lyricLines: List<LyricLine> = emptyList(),
    /** De dónde salió la letra aplicada, para mostrarlo en Crear. */
    val lyricsSource: String? = null,
    /** Aviso claro de la búsqueda/aplicación de la letra. */
    val lyricsNotice: String? = null,
    val lyricsSearching: Boolean = false,
    val busy: String? = null,
    val progress: Float? = null,
    val error: String? = null,
    val stats: List<DifficultyStats>? = null,
    /** Vista previa de cada dificultad del último mapa creado, y los colores con que se dibuja. */
    val previews: List<MapPreview>? = null,
    val previewColors: MapColors = MapColors.DEFAULT,
    val finalBpm: Double? = null,
    val outputName: String? = null,
    val savedTo: String? = null,
    /** Mensaje de instalación automática en CustomLevels, si fue bien. */
    val installedTo: String? = null,
    /** Fallo de la instalación automática (el .zip sigue disponible a mano). */
    val installError: String? = null,
) {
    val loaded get() = detectedBpm != null
    val parsedBpm: Double? get() = bpmText.replace(',', '.').trim().toDoubleOrNull()?.takeIf { it in 40.0..400.0 }
    val trimSpec get() = TrimSpec(trimStartSec, trimEndSec, trimFadeSec)
    /** Estilo concreto con el que se creará el mapa: el elegido a mano. */
    val effectiveDanceStyle get() = if (advancedExtras) danceStyle else DanceStyle.NONE
    /** Error del recorte si está activado y no vale; null si vale o está apagado. */
    val trimError: String? get() = if (trimEnabled) Trim.validate(trimSpec, durationSec) else null
    val canCreate get() = loaded && busy == null && difficulties.isNotEmpty() && parsedBpm != null && trimError == null && (!lyricsEnabled || lyricLines.isNotEmpty())
}

/** Estilo que se comparte con la pestaña de luces. */
data class StyleSettings(val intensity: Intensity, val colors: MapColors?)

class CreateViewModel(app: Application) : AndroidViewModel(app) {

    private val prefs = app.getSharedPreferences("saberlights", android.content.Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(
        CreateState(
            environment = prefs.getString("createEnvironment", null) ?: "BigMirrorEnvironment",
            scenarioId = prefs.getString("createScenarioId", null),
            danceStyle = DanceStyle.fromName(prefs.getString("danceStyle", null)),
            saberMode = SaberMode.fromName(prefs.getString("saberMode", null)),
            rhythmSource = RhythmSource.fromName(prefs.getString("rhythmSource", null)),
            dotNotes = amount("extrasDotNotes", "extrasDotNotes"),
            walls = amount("extrasWallsAmount", "extrasWalls"),
            bombs = amount("extrasBombsAmount", "extrasBombs"),
            arcMode = ArcMode.fromName(
                prefs.getString("extrasArcMode", null), prefs.getBoolean("extrasArcsChains", true),
            ),
            arcs = amount("extrasArcsAmount", "extrasArcsChains"),
            chains = amount("extrasChainsAmount", "extrasArcsChains"),
            advancedExtras = prefs.getBoolean("advancedExtras", false),
            autoCoverEnabled = prefs.getBoolean("autoCoverEnabled", true),
            lyricsPosition = LyricsPosition.fromName(prefs.getString("lyricsPosition", null)),
            lyricsStyle = LyricsStyle.fromName(prefs.getString("lyricsStyle", null)),
            lyricsEffect = LyricsEffect.fromName(prefs.getString("lyricsEffect", null)),
            lyricsCurrentColor = dev.saberlights.core.map.Rgb.fromHex(
                prefs.getString("lyricsCurrentColor", null) ?: ""
            ) ?: dev.saberlights.core.map.Rgb(1.0f, 0.857f, 0.043f),
            lyricsNextColor = dev.saberlights.core.map.Rgb.fromHex(
                prefs.getString("lyricsNextColor", null) ?: ""
            ) ?: dev.saberlights.core.map.Rgb(0.45f, 0.45f, 0.5f),
        )
    )
    val state: StateFlow<CreateState> = _state

    /** Lee una cantidad guardada migrando el interruptor antiguo si hace falta. */
    private fun amount(key: String, legacyKey: String) =
        ExtraAmount.fromName(prefs.getString(key, null), prefs.getBoolean(legacyKey, true))

    private var pcm: PcmAudio? = null
    private var analysis: AudioFeatures? = null
    private var grid: BeatGrid? = null
    private var output: ByteArray? = null
    /** Canción actual: una búsqueda automática vieja nunca pisa la nueva. */
    private var songGeneration = 0
    private var autoCoverJob: Job? = null
    /** Jonathan ya tocó título/artista o carátula a mano en esta canción. */
    private var manualMetaEdited = false
    private var manualCoverEdited = false
    /** Letra puesta a mano en esta canción: la búsqueda nunca la pisa. */
    private var manualLyrics = false
    private var lyricsJob: Job? = null

    /**
     * Elige la canción para crear el mapa. Desde la sección «Música» ya se
     * conocen título y artista reales (metadatos leídos al mostrar la fila)
     * y se pasan como pista; si vienen, mandan sobre los leídos aquí.
     */
    fun pickAudio(uri: Uri, titleHint: String? = null, artistHint: String? = null) {
        val generation = ++songGeneration
        autoCoverJob?.cancel()
        lyricsJob?.cancel()
        manualMetaEdited = false
        manualCoverEdited = false
        manualLyrics = false
        viewModelScope.launch {
            val keep = _state.value
            _state.value = CreateState(
                busy = "Leyendo la canción…", progress = 0f,
                sourceUri = uri,
                danceStyle = keep.danceStyle, saberMode = keep.saberMode, rhythmSource = keep.rhythmSource, dotNotes = keep.dotNotes, walls = keep.walls, bombs = keep.bombs,
                arcMode = keep.arcMode, arcs = keep.arcs, chains = keep.chains, advancedExtras = keep.advancedExtras,
                environment = keep.environment, scenarioId = keep.scenarioId,
                autoCoverEnabled = keep.autoCoverEnabled,
                lyricsPosition = keep.lyricsPosition, lyricsStyle = keep.lyricsStyle, lyricsEffect = keep.lyricsEffect,
            )
            pcm = null; analysis = null; grid = null; output = null
            try {
                val name = displayName(uri)
                val (decoded, meta, embeddedCoverColors) = withContext(Dispatchers.IO) {
                    val ext = name?.substringAfterLast('.', "")?.lowercase()?.takeIf { it.length in 2..4 } ?: "audio"
                    val tmp = File(getApplication<Application>().cacheDir, "input.$ext")
                    getApplication<Application>().contentResolver.openInputStream(uri)?.use { input ->
                        tmp.outputStream().use { input.copyTo(it) }
                    } ?: throw IllegalStateException("No se pudo leer el archivo.")
                    try {
                        val (meta, embeddedCoverColors) = readMeta(tmp, name)
                        val audio = AudioDecoder.decodePcm(tmp) { p -> _state.update { it.copy(progress = p * 0.6f) } }
                        Triple(audio, meta, embeddedCoverColors)
                    } finally {
                        tmp.delete()
                    }
                }
                _state.update { it.copy(busy = "Buscando el ritmo…") }
                val (features, beatGrid) = withContext(Dispatchers.Default) {
                    val mono = decoded.toAnalysisMono()
                    val f = AudioAnalyzer.analyze(mono.samples, mono.sampleRate) { p ->
                        _state.update { it.copy(progress = 0.6f + p * 0.3f) }
                    }
                    f to TempoTracker.track(f, AudioAnalyzer.estimateBpm(f))
                }
                pcm = decoded
                analysis = features
                grid = beatGrid
                _state.value = CreateState(
                    danceStyle = keep.danceStyle, saberMode = keep.saberMode, rhythmSource = keep.rhythmSource,
                    dotNotes = keep.dotNotes, walls = keep.walls, bombs = keep.bombs,
                    arcMode = keep.arcMode, arcs = keep.arcs, chains = keep.chains, advancedExtras = keep.advancedExtras,
                    environment = keep.environment, scenarioId = keep.scenarioId,
                    autoCoverEnabled = keep.autoCoverEnabled,
                    lyricsPosition = keep.lyricsPosition, lyricsStyle = keep.lyricsStyle, lyricsEffect = keep.lyricsEffect,
                    sourceName = name,
                    sourceUri = uri,
                    title = titleHint?.takeIf { it.isNotBlank() } ?: meta.title,
                    artist = artistHint?.takeIf { it.isNotBlank() } ?: meta.artist,
                    durationSec = decoded.durationSec,
                    trimEndSec = decoded.durationSec,
                    detectedBpm = beatGrid.bpm,
                    bpmText = fmtBpm(beatGrid.bpm),
                    coverColors = embeddedCoverColors,
                )
                if (generation == songGeneration) searchCoverAutomatically(generation)
            } catch (t: Throwable) {
                _state.value = CreateState(
                    error = t.message ?: "No se pudo abrir la canción.",
                    danceStyle = keep.danceStyle, saberMode = keep.saberMode, rhythmSource = keep.rhythmSource, dotNotes = keep.dotNotes, walls = keep.walls, bombs = keep.bombs,
                arcMode = keep.arcMode, arcs = keep.arcs, chains = keep.chains, advancedExtras = keep.advancedExtras,
                    environment = keep.environment, scenarioId = keep.scenarioId,
                    autoCoverEnabled = keep.autoCoverEnabled,
                    lyricsPosition = keep.lyricsPosition, lyricsStyle = keep.lyricsStyle, lyricsEffect = keep.lyricsEffect,
                )
            }
        }
    }

    /** Guarda la carátula elegida a mano en el buscador para el mapa nuevo. */
    fun setCover(jpeg: ByteArray, candidate: CoverCandidate) {
        manualCoverEdited = true
        _state.update {
        it.copy(
            coverJpeg = jpeg,
            coverColors = CoverColorsExtractor.fromBytes(jpeg) ?: it.coverColors,
            coverLabel = listOf(candidate.album, candidate.artist, candidate.source)
                .filter { part -> part.isNotBlank() }.joinToString(" · "),
            autoCoverNotice = null,
            stats = null, savedTo = null, installedTo = null, installError = null,
        )
        }
    }

    /** Vuelve a la portada generada con los colores del mapa. */
    fun clearCover() {
        manualCoverEdited = true
        _state.update {
            it.copy(coverJpeg = null, coverColors = null, coverLabel = null, autoCoverNotice = null, stats = null, savedTo = null)
        }
    }

    /** Activa o apaga la búsqueda automática; se recuerda entre sesiones. */
    fun setAutoCoverEnabled(on: Boolean) {
        prefs.edit().putBoolean("autoCoverEnabled", on).apply()
        if (!on) autoCoverJob?.cancel()
        _state.update { it.copy(autoCoverEnabled = on, autoCoverNotice = if (on) it.autoCoverNotice else null) }
    }

    /**
     * Al elegir la música, busca sola en Deezer/iTunes. Solo si la
     * coincidencia es clara y segura aplica carátula, título y artista;
     * si hay duda, no hay resultados o no hay conexión, no toca nada.
     * Nunca pisa una edición manual hecha mientras buscaba.
     */
    private fun searchCoverAutomatically(generation: Int) {
        val st = _state.value
        if (!st.autoCoverEnabled || st.title.isBlank()) return
        val query = AutoCoverLogic.query(st.title, st.artist, st.sourceName, st.durationSec)
        if (query.title.isBlank()) return
        _state.update { it.copy(autoCoverNotice = "Buscando carátula automáticamente…") }
        autoCoverJob = viewModelScope.launch {
            try {
                val candidates = withContext(Dispatchers.IO) {
                    CoverSearchClient.search(query.title, query.artist)
                }
                val match = AutoCoverLogic.confidentMatch(
                    query, candidates,
                    manualEdited = manualMetaEdited || manualCoverEdited,
                )
                if (match == null) {
                    if (generation == songGeneration && !manualMetaEdited && !manualCoverEdited) {
                        _state.update {
                            it.copy(autoCoverNotice = if (candidates.isEmpty()) null else
                                "Sin coincidencia segura: elige la carátula con el botón ✎.")
                        }
                    }
                    return@launch
                }
                val jpeg = withContext(Dispatchers.IO) {
                    CoverSearchClient.downloadAsCoverJpeg(match)
                }
                if (generation != songGeneration || manualMetaEdited || manualCoverEdited ||
                    !_state.value.autoCoverEnabled
                ) return@launch
                _state.update {
                    it.copy(
                        title = match.title.ifBlank { it.title },
                        artist = match.artist.ifBlank { it.artist },
                        coverJpeg = jpeg,
                        coverColors = CoverColorsExtractor.fromBytes(jpeg) ?: it.coverColors,
                        coverLabel = listOf(match.album, match.artist, match.source)
                            .filter { part -> part.isNotBlank() }.joinToString(" · "),
                        autoCoverNotice = "Carátula, título y artista actualizados automáticamente · ${match.source}",
                        stats = null, savedTo = null, installedTo = null, installError = null,
                    )
                }
            } catch (e: Exception) {
                // Sin conexión o catálogo caído: datos y portada como estaban.
                if (generation == songGeneration) {
                    _state.update { it.copy(autoCoverNotice = null) }
                }
            }
        }
    }


    /** Activa la letra flotante; al activarla sin letra busca en LRCLIB. */
    fun setLyricsEnabled(on: Boolean) {
        _state.update {
            it.copy(
                lyricsEnabled = on,
                lyricsNotice = when {
                    !on -> null
                    it.lyricLines.isNotEmpty() -> it.lyricsNotice
                    else -> "Buscando la letra sincronizada en LRCLIB…"
                },
                stats = null, savedTo = null, installedTo = null, installError = null,
            )
        }
        if (on && _state.value.lyricLines.isEmpty() && !manualLyrics) searchLyrics()
    }

    fun setLyricsPosition(position: LyricsPosition) {
        prefs.edit().putString("lyricsPosition", position.name).apply()
        _state.update { it.copy(lyricsPosition = position, stats = null, savedTo = null) }
    }

    fun setLyricsStyle(style: LyricsStyle) {
        prefs.edit().putString("lyricsStyle", style.name).apply()
        _state.update { it.copy(lyricsStyle = style, stats = null, savedTo = null) }
    }

    fun setLyricsEffect(effect: LyricsEffect) {
        prefs.edit().putString("lyricsEffect", effect.name).apply()
        _state.update { it.copy(lyricsEffect = effect, stats = null, savedTo = null) }
    }

    /** Colores del karaoke a gusto del usuario; se recuerdan. */
    fun setLyricsCurrentColor(color: dev.saberlights.core.map.Rgb) {
        prefs.edit().putString("lyricsCurrentColor", color.hex).apply()
        _state.update { it.copy(lyricsCurrentColor = color, stats = null, savedTo = null) }
    }

    fun setLyricsNextColor(color: dev.saberlights.core.map.Rgb) {
        prefs.edit().putString("lyricsNextColor", color.hex).apply()
        _state.update { it.copy(lyricsNextColor = color, stats = null, savedTo = null) }
    }

    /** Ajuste fino en pasos de medio segundo, entre −5 y +5 s. */
    fun shiftLyricsOffset(deltaSec: Double) = _state.update {
        it.copy(
            lyricsOffsetSec = (it.lyricsOffsetSec + deltaSec).coerceIn(-5.0, 5.0),
            stats = null, savedTo = null, installedTo = null, installError = null,
        )
    }

    /**
     * Busca la letra sincronizada en LRCLIB por título y artista. Solo se
     * aplica si la duración encaja con la canción; si no, avisa claro y
     * no toca nada. Nunca pisa una letra puesta a mano.
     */
    fun searchLyrics() {
        val st = _state.value
        if (!st.loaded || st.title.isBlank()) {
            _state.update {
                it.copy(lyricsNotice = "Escribe el título de la canción para buscar su letra.")
            }
            return
        }
        val generation = songGeneration
        lyricsJob?.cancel()
        _state.update { it.copy(lyricsSearching = true, lyricsNotice = "Buscando la letra sincronizada en LRCLIB…") }
        lyricsJob = viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    LyricsClient.search(st.title.trim(), st.artist.trim(), st.durationSec)
                }
                if (generation != songGeneration || manualLyrics) return@launch
                _state.update {
                    if (result.lines != null) {
                        it.copy(
                            lyricLines = result.lines,
                            lyricsSource = "LRCLIB",
                            lyricsNotice = result.notice,
                            lyricsSearching = false,
                            stats = null, savedTo = null, installedTo = null, installError = null,
                        )
                    } else {
                        it.copy(lyricsNotice = result.notice, lyricsSearching = false)
                    }
                }
            } catch (e: Exception) {
                if (generation == songGeneration) {
                    _state.update {
                        it.copy(
                            lyricsSearching = false,
                            lyricsNotice = e.message
                                ?: "No se pudo buscar la letra. Importa un .lrc o pégala a mano.",
                        )
                    }
                }
            }
        }
    }

    /** Aplica letra pegada a mano (con tiempos LRC o texto plano). */
    fun applyPastedLyrics(text: String) {
        val st = _state.value
        val lines = LyricsLogic.parseLyrics(text, st.durationSec)
        if (lines.isEmpty()) {
            _state.update {
                it.copy(lyricsNotice = "No se reconoció ninguna línea de letra en el texto pegado.")
            }
            return
        }
        manualLyrics = true
        lyricsJob?.cancel()
        _state.update {
            it.copy(
                lyricsEnabled = true,
                lyricLines = lines,
                lyricsSource = "Pegada a mano",
                lyricsNotice = "Letra pegada a mano aplicada (${lines.size} líneas).",
                lyricsSearching = false,
                stats = null, savedTo = null, installedTo = null, installError = null,
            )
        }
    }

    /** Importa un archivo .lrc (o .txt con tiempos LRC) elegido por Jonathan. */
    fun importLyrics(uri: Uri) {
        val generation = songGeneration
        viewModelScope.launch {
            try {
                val text = withContext(Dispatchers.IO) {
                    getApplication<Application>().contentResolver.openInputStream(uri)
                        ?.use { it.readBytes().toString(Charsets.UTF_8) }
                        ?: throw IllegalStateException("No se pudo leer el archivo de letra.")
                }
                if (generation != songGeneration) return@launch
                val lines = LyricsLogic.parseLyrics(text, _state.value.durationSec)
                if (lines.isEmpty()) {
                    _state.update {
                        it.copy(lyricsNotice = "Ese archivo no trae líneas de letra reconocibles (.lrc con tiempos).")
                    }
                    return@launch
                }
                manualLyrics = true
                lyricsJob?.cancel()
                _state.update {
                    it.copy(
                        lyricsEnabled = true,
                        lyricLines = lines,
                        lyricsSource = "Archivo .lrc",
                        lyricsNotice = "Letra importada del archivo (${lines.size} líneas).",
                        lyricsSearching = false,
                        stats = null, savedTo = null, installedTo = null, installError = null,
                    )
                }
            } catch (e: Exception) {
                if (generation == songGeneration) {
                    _state.update {
                        it.copy(lyricsNotice = e.message ?: "No se pudo importar la letra.")
                    }
                }
            }
        }
    }

    /** Quita la letra aplicada para poder buscarla o ponerla de nuevo. */
    fun clearLyrics() {
        manualLyrics = false
        lyricsJob?.cancel()
        _state.update {
            it.copy(
                lyricLines = emptyList(), lyricsSource = null, lyricsNotice = null,
                lyricsSearching = false,
                stats = null, savedTo = null, installedTo = null, installError = null,
            )
        }
    }

    fun setTrimEnabled(on: Boolean) = _state.update {
        it.copy(trimEnabled = on, stats = null, savedTo = null, installedTo = null, installError = null)
    }

    fun setTrimRange(startSec: Double, endSec: Double) = _state.update { st ->
        st.copy(
            trimStartSec = startSec.coerceIn(0.0, st.durationSec),
            trimEndSec = endSec.coerceIn(0.0, st.durationSec),
            stats = null, savedTo = null, installedTo = null, installError = null,
        )
    }

    fun setTrimFade(sec: Double) = _state.update {
        it.copy(trimFadeSec = sec, stats = null, savedTo = null, installedTo = null, installError = null)
    }

    fun setTitle(v: String) {
        manualMetaEdited = true
        _state.update { it.copy(title = v, autoCoverNotice = null, stats = null, savedTo = null, installedTo = null, installError = null) }
    }
    fun setArtist(v: String) {
        manualMetaEdited = true
        _state.update { it.copy(artist = v, autoCoverNotice = null, stats = null, savedTo = null, installedTo = null, installError = null) }
    }
    fun setBpmText(v: String) = _state.update { it.copy(bpmText = v, stats = null, savedTo = null, installedTo = null, installError = null) }
    fun setEnvironment(v: String) {
        prefs.edit().putString("createEnvironment", v).remove("createScenarioId").apply()
        _state.update {
            it.copy(environment = v, scenarioId = null, notice = null, stats = null, savedTo = null, installedTo = null, installError = null)
        }
    }

    /** Elige un escenario guardado de la lista propia para el mapa nuevo. */
    fun setScenario(scenario: SavedScenario) {
        prefs.edit()
            .putString("createEnvironment", scenario.baseEnvironment)
            .putString("createScenarioId", scenario.id)
            .apply()
        _state.update {
            it.copy(
                environment = scenario.baseEnvironment, scenarioId = scenario.id,
                notice = null, stats = null, savedTo = null, installedTo = null, installError = null,
            )
        }
    }

    /** Duplica o divide el BPM: atajo para cuando el detector se equivoca de octava. */
    fun scaleBpm(factor: Double) = _state.update { st ->
        val b = st.parsedBpm ?: return@update st
        val newBpm = Math.round(b * factor * 100) / 100.0
        st.copy(
            bpmText = fmtBpm(newBpm),
            stats = null, savedTo = null, installedTo = null, installError = null,
        )
    }

    /** Elige dos sables, un solo sable o ambos; se recuerda entre sesiones. */
    fun setSaberMode(mode: SaberMode) {
        prefs.edit().putString("saberMode", mode.name).apply()
        _state.update {
            it.copy(saberMode = mode, stats = null, savedTo = null, installedTo = null, installError = null)
        }
    }

    /** Elige a qué ritmo salen los cubitos; se recuerda entre sesiones. */
    fun setRhythmSource(source: RhythmSource) {
        prefs.edit().putString("rhythmSource", source.name).apply()
        _state.update {
            it.copy(rhythmSource = source, stats = null, savedTo = null, installedTo = null, installError = null)
        }
    }

    fun toggleDifficulty(d: MapDifficulty) = _state.update {
        it.copy(difficulties = if (d in it.difficulties) it.difficulties - d else it.difficulties + d, stats = null, savedTo = null, installedTo = null, installError = null)
    }

    fun setDotNotes(amount: ExtraAmount) {
        prefs.edit().putString("extrasDotNotes", amount.name).apply()
        _state.update { it.copy(dotNotes = amount, stats = null, savedTo = null) }
    }

    fun setWalls(amount: ExtraAmount) {
        prefs.edit().putString("extrasWallsAmount", amount.name).apply()
        _state.update { it.copy(walls = amount, stats = null, savedTo = null) }
    }

    fun setBombs(amount: ExtraAmount) {
        prefs.edit().putString("extrasBombsAmount", amount.name).apply()
        _state.update { it.copy(bombs = amount, stats = null, savedTo = null) }
    }

    fun setArcMode(mode: ArcMode) {
        prefs.edit().putString("extrasArcMode", mode.name).apply()
        _state.update { it.copy(arcMode = mode, stats = null, savedTo = null) }
    }

    fun setArcs(amount: ExtraAmount) {
        prefs.edit().putString("extrasArcsAmount", amount.name).apply()
        _state.update { it.copy(arcs = amount, stats = null, savedTo = null) }
    }

    fun setChains(amount: ExtraAmount) {
        prefs.edit().putString("extrasChainsAmount", amount.name).apply()
        _state.update { it.copy(chains = amount, stats = null, savedTo = null) }
    }

    /** Despliega u oculta Extras avanzado; se recuerda entre sesiones. */
    fun setAdvancedExtras(on: Boolean) {
        prefs.edit().putBoolean("advancedExtras", on).apply()
        _state.update { it.copy(advancedExtras = on, stats = null, savedTo = null) }
    }

    /** Elige el estilo de baile; se recuerda entre sesiones. */
    fun setDanceStyle(style: DanceStyle) {
        prefs.edit().putString("danceStyle", style.name).apply()
        _state.update {
            it.copy(danceStyle = style, stats = null, savedTo = null, installedTo = null, installError = null)
        }
    }

    /**
     * Crea el mapa. Si [autoInstaller] no es null (carpeta CustomLevels
     * accesible e instalación automática activada), el .zip creado se
     * descomprime automáticamente en CustomLevels y el zip temporal se
     * borra; si la instalación falla, el mapa queda listo para guardar a mano.
     */
    fun create(
        style: StyleSettings,
        scenario: SavedScenario? = null,
        autoInstaller: (suspend (ByteArray) -> String)? = null,
    ) {
        val fullAudio = pcm ?: return
        val featuresFull = analysis ?: return
        val st = _state.value
        val bpm = st.parsedBpm ?: return
        viewModelScope.launch {
            _state.update { it.copy(busy = "Alineando el ritmo…", progress = null, error = null, stats = null, savedTo = null, installedTo = null, installError = null) }
            try {
                var previews: List<MapPreview> = emptyList()
                val result = withContext(Dispatchers.Default) {
                    // 0. Recorte: si está activado, el mapa se crea solo con el
                    // trozo elegido (con sus fundidos). El archivo original no
                    // se toca: se recorta el PCM ya decodificado en memoria.
                    val trimming = st.trimEnabled && st.trimSpec.isActive(fullAudio.durationSec)
                    val audio = if (trimming) {
                        _state.update { it.copy(busy = "Recortando la música…") }
                        PcmAudio(
                            Trim.apply(fullAudio.samples, fullAudio.channels, fullAudio.sampleRate, st.trimSpec),
                            fullAudio.channels, fullAudio.sampleRate,
                        )
                    } else fullAudio
                    val features0 = if (trimming) {
                        val mono0 = audio.toAnalysisMono()
                        AudioAnalyzer.analyze(mono0.samples, mono0.sampleRate)
                    } else featuresFull

                    // 1. Rejilla: la detectada, o la fase para el BPM que haya escrito el usuario.
                    // Con recorte la fase se busca sobre el trozo, para que las
                    // notas caigan sincronizadas desde su primer segundo.
                    val detected = grid
                    val bpmEdited = st.detectedBpm == null || abs(st.detectedBpm - bpm) >= 0.005
                    val g = when {
                        trimming && bpmEdited -> TempoTracker.track(features0, bpm, exact = true)
                        trimming -> TempoTracker.track(features0, bpm)
                        detected != null && abs(detected.bpm - bpm) < 0.005 -> detected
                        else -> TempoTracker.track(features0, bpm, exact = true)
                    }

                    // 2. Silencio inicial para que los beats caigan en beats enteros del mapa
                    val padFrames = (g.paddingSec * audio.sampleRate).roundToInt()
                    val mono = audio.toAnalysisMono()
                    val padMono = (g.paddingSec * mono.sampleRate).roundToInt()
                    val padded = FloatArray(padMono + mono.samples.size)
                    mono.samples.copyInto(padded, padMono)
                    _state.update { it.copy(busy = "Analizando la música…", progress = 0f) }
                    // Ritmo de voz/batería: análisis estéreo para la
                    // curva del instrumento. Con golpes fuertes, el
                    // análisis mono de siempre, sin coste extra.
                    val features = if (st.rhythmSource == RhythmSource.HITS) {
                        AudioAnalyzer.analyze(padded, mono.sampleRate) { p ->
                            _state.update { it.copy(progress = p * 0.2f) }
                        }
                    } else {
                        val stereo = audio.toAnalysisStereo()
                        val padLeft = FloatArray(padMono + stereo.left.size)
                        val padRight = FloatArray(padMono + stereo.right.size)
                        stereo.left.copyInto(padLeft, padMono)
                        stereo.right.copyInto(padRight, padMono)
                        AudioAnalyzer.analyze(padLeft, stereo.sampleRate, { p ->
                            _state.update { it.copy(progress = p * 0.2f) }
                        }, rightSamples = padRight)
                    }

                    // 3. Audio en OGG
                    _state.update { it.copy(busy = "Convirtiendo a OGG…") }
                    val ogg = ByteArrayOutputStream(maxOf(1 shl 20, (audio.durationSec * 24_000).toInt()))
                    VorbisEncoder.encode(audio, ogg, leadingSilenceFrames = padFrames) { p ->
                        _state.update { it.copy(progress = 0.2f + p * 0.7f) }
                    }

                    // 4. Notas, luces, colores y portada
                    _state.update { it.copy(busy = "Generando notas y luces…", progress = 0.95f) }
                    val palette = style.colors ?: MapColors.DEFAULT
                    val chosenCover = st.coverJpeg
                    val cover = chosenCover
                        ?: CoverArt.render(st.title, st.artist, palette.lightLeft, palette.lightRight)
                    val map = MapBuilder.build(
                        meta = SongMeta(st.title.trim(), st.artist.trim()),
                        bpm = g.bpm,
                        features = features,
                        oggBytes = ogg.toByteArray(),
                        coverPng = cover,
                        coverFileName = if (chosenCover != null) "cover.jpg" else "cover.png",
                        difficulties = st.difficulties,
                        lightOptions = LightOptions(style.intensity),
                        environment = st.environment,
                        colors = style.colors,
                        scenario = scenario,
                        extras = if (st.advancedExtras) MapExtras(st.dotNotes, st.walls, st.bombs, st.arcMode, st.arcs, st.chains) else MapExtras(ExtraAmount.NORMAL, ExtraAmount.NORMAL, ExtraAmount.NORMAL, ArcMode.CURVED, ExtraAmount.NORMAL, ExtraAmount.NORMAL),
                        danceStyle = st.effectiveDanceStyle,
                        saberMode = st.saberMode,
                        rhythmSource = st.rhythmSource,
                        lyrics = LyricsOptions(
                            enabled = st.lyricsEnabled,
                            position = st.lyricsPosition,
                            style = st.lyricsStyle,
                            effect = st.lyricsEffect,
                            currentColor = st.lyricsCurrentColor,
                            nextColor = st.lyricsNextColor,
                            offsetSec = st.lyricsOffsetSec,
                            lines = st.lyricLines,
                            sourceLabel = st.lyricsSource,
                        ),
                        // La letra va en segundos de la canción original:
                        // se desplaza por el silencio inicial y el recorte.
                        lyricsTimeShiftSec = g.paddingSec -
                            if (trimming) st.trimStartSec else 0.0,
                    )
                    previews = MapPreviewReader.read(map.pkg)
                    Triple(map.pkg.toZip(), map.stats, g.bpm to map.scenarioWarnings)
                }
                output = result.first
                _state.update {
                    it.copy(
                        busy = null, progress = null, stats = result.second, finalBpm = result.third.first,
                        notice = result.third.second.takeIf { it.isNotEmpty() }
                            ?.joinToString("\n") { "⚠ $it" },
                        previews = previews, previewColors = style.colors ?: MapColors.DEFAULT,
                        outputName = "${safeName(st.title)}.zip",
                    )
                }
                if (autoInstaller != null) {
                    _state.update { it.copy(busy = "Instalando en CustomLevels…") }
                    try {
                        val msg = autoInstaller(result.first)
                        _state.update { it.copy(busy = null, installedTo = msg) }
                    } catch (e: Exception) {
                        _state.update {
                            it.copy(
                                busy = null,
                                installError = "No se pudo instalar en CustomLevels: ${e.message ?: "error desconocido"}. El mapa no se ha perdido: guarda el .zip manualmente.",
                            )
                        }
                    }
                }
            } catch (t: Throwable) {
                _state.update { it.copy(busy = null, progress = null, error = "No se pudo crear el mapa: ${t.message ?: t.javaClass.simpleName}") }
            }
        }
    }

    /** Instala el mapa ya creado en CustomLevels (reintento o carpeta elegida después). */
    fun installNow(autoInstaller: suspend (ByteArray) -> String) {
        val bytes = output ?: return
        viewModelScope.launch {
            _state.update { it.copy(busy = "Instalando en CustomLevels…", installError = null) }
            try {
                val msg = autoInstaller(bytes)
                _state.update { it.copy(busy = null, installedTo = msg) }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        busy = null,
                        installError = "No se pudo instalar en CustomLevels: ${e.message ?: "error desconocido"}. El mapa no se ha perdido: guarda el .zip manualmente.",
                    )
                }
            }
        }
    }

    fun save(uri: Uri) {
        val bytes = output ?: return
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    getApplication<Application>().contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                        ?: throw IllegalStateException("No se pudo escribir el archivo.")
                }
                _state.update { it.copy(savedTo = displayName(uri) ?: "el archivo elegido") }
            } catch (e: Exception) {
                _state.update { it.copy(error = e.message ?: "No se pudo guardar.") }
            }
        }
    }

    /** Vía Quest: guarda el .zip en Descargas/SaberLights sin selector de documentos. */
    fun saveToDownloads() {
        val bytes = output ?: return
        val name = _state.value.outputName ?: "mapa.zip"
        viewModelScope.launch {
            try {
                val where = withContext(Dispatchers.IO) {
                    DownloadsSaver.saveZip(getApplication(), name, bytes)
                }
                _state.update { it.copy(savedTo = where) }
            } catch (e: Exception) {
                _state.update { it.copy(error = e.message ?: "No se pudo guardar en Descargas.") }
            }
        }
    }

    /** Mapa recién creado, listo para enviar por WiFi. */
    fun outputZip(): Pair<String, ByteArray>? =
        output?.let { (_state.value.outputName ?: "mapa.zip") to it }

    fun dismissError() = _state.update { it.copy(error = null) }

    // ---------------------------------------------------------------

    /** Título/artista y, si la canción trae portada incrustada, sus colores. */
    private fun readMeta(file: File, fileName: String?): Pair<SongMeta, MapColors?> {
        val fallback = fileName?.substringBeforeLast('.')?.replace('_', ' ')?.trim().orEmpty()
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(file.absolutePath)
            val title = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.trim().orEmpty()
            val artist = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.trim().orEmpty()
            val meta = if (title.isNotEmpty()) SongMeta(title, artist)
            else if (" - " in fallback) SongMeta(fallback.substringAfter(" - ").trim(), fallback.substringBefore(" - ").trim())
            else SongMeta(fallback, artist)
            meta to CoverColorsExtractor.fromBytes(r.embeddedPicture)
        } catch (e: Exception) {
            SongMeta(fallback, "") to null
        } finally {
            try { r.release() } catch (_: Exception) {}
        }
    }

    private fun displayName(uri: Uri): String? = try {
        getApplication<Application>().contentResolver.query(uri, null, null, null, null)?.use { c ->
            val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (i >= 0 && c.moveToFirst()) c.getString(i) else null
        }
    } catch (e: Exception) { null }

    private fun safeName(s: String) =
        s.replace(Regex("[^\\p{L}\\p{N} ._-]"), "").trim().ifEmpty { "mapa" }.take(60)
}
