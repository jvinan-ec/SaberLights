package dev.saberlights.ui

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.saberlights.android.AudioDecoder
import dev.saberlights.android.CustomLevelsInstaller
import dev.saberlights.android.CustomLevelsStatus
import dev.saberlights.android.DownloadsSaver
import dev.saberlights.android.InstalledSong
import dev.saberlights.android.SongFolderAccess
import dev.saberlights.android.ScenarioStore
import dev.saberlights.android.SongFolderRef
import dev.saberlights.core.CoverCandidate
import dev.saberlights.core.CoverSearchLogic
import dev.saberlights.android.LyricsClient
import dev.saberlights.core.DifficultyManager
import dev.saberlights.core.LightPipeline
import dev.saberlights.core.LyricLine
import dev.saberlights.core.LyricsLogic
import dev.saberlights.core.LyricsManager
import dev.saberlights.core.LyricsOptions
import dev.saberlights.core.LyricsPosition
import dev.saberlights.core.LyricsEffect
import dev.saberlights.core.LyricsStyle
import dev.saberlights.core.LightResult
import dev.saberlights.core.MapSummary
import dev.saberlights.core.SavedScenario
import dev.saberlights.core.ScenarioManager
import dev.saberlights.core.withoutScenario
import dev.saberlights.core.audio.AudioAnalyzer
import dev.saberlights.core.audio.AudioFeatures
import dev.saberlights.core.audio.TempoTracker
import dev.saberlights.core.lights.Intensity
import dev.saberlights.core.lights.LightOptions
import dev.saberlights.core.map.ColorSlot
import dev.saberlights.core.map.MapColors
import dev.saberlights.core.map.MapPackage
import dev.saberlights.core.preview.MapPreview
import dev.saberlights.core.preview.MapPreviewReader
import dev.saberlights.core.map.Rgb
import dev.saberlights.core.mapping.MapDifficulty
import dev.saberlights.core.mapping.MapExtras
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class UiState(
    val summary: MapSummary? = null,
    val sourceName: String? = null,
    val selected: Set<String> = emptySet(),
    val intensity: Intensity = Intensity.NORMAL,
    /** null = mantener el entorno del mapa */
    val environment: String? = null,
    val busy: String? = null,
    val progress: Float? = null,
    val error: String? = null,
    val notice: String? = null,
    val results: List<LightResult>? = null,
    /** Vista previa del mapa abierto (o del último generado), y los colores con que se dibuja. */
    val previews: List<MapPreview>? = null,
    val previewGenerated: Boolean = false,
    val previewColors: MapColors = MapColors.DEFAULT,
    val outputName: String? = null,
    val savedTo: String? = null,
    /** Carpeta CustomLevels recordada (compartida por las dos pestañas). */
    val customLevels: CustomLevelsStatus = CustomLevelsStatus.NotChosen,
    /** Instalar el mapa en CustomLevels automáticamente al crearlo. */
    val autoInstallCustomLevels: Boolean = true,
    /** Carpeta instalada dentro de CustomLevels, si la instalación automática fue bien. */
    val installedTo: String? = null,
    /** Fallo de la instalación automática (el .zip sigue disponible a mano). */
    val installError: String? = null,
    /** false = dejar los colores que traiga el mapa */
    val useCustomColors: Boolean = false,
    val colors: MapColors = MapColors.DEFAULT,
    /** true si el mapa viene de la carpeta de una canción instalada (sin .zip). */
    val sourceIsFolder: Boolean = false,
    /** Nombre de la carpeta de la canción cuando el origen es una carpeta. */
    val songFolderName: String? = null,
    /** Canciones instaladas en CustomLevels («Mis músicas»), ya cargadas. */
    val library: List<InstalledSong>? = null,
    /** Cargando el mosaico de «Mis músicas». */
    val libraryLoading: Boolean = false,
    /** Fallo al leer CustomLevels para «Mis músicas». */
    val libraryError: String? = null,
    /** Canción de «Mis músicas» abierta en Modificar (su ficha), si la hay. */
    val ficha: InstalledSong? = null,
    /** Audio del mapa abierto desde carpeta, para escucharlo en la ficha. */
    val audioUri: Uri? = null,
    /** Respaldo creado al guardar en la carpeta, para poder restaurar. */
    val backupPath: String? = null,
    /** Mensaje de guardado en la carpeta de la canción. */
    val folderSavedTo: String? = null,
    /** Escenarios guardados por el usuario (lista propia persistida). */
    val scenarios: List<SavedScenario> = emptyList(),
    /** Borrador de escenario copiado de la canción abierta, pendiente de guardar. */
    val scenarioDraft: SavedScenario? = null,
    /** Portada actual de la canción instalada abierta, para comparar al buscar. */
    val currentCover: ByteArray? = null,
    /** La canción instalada abierta ya lleva letra flotante de SaberLights. */
    val songHasLyrics: Boolean = false,
    /** Letra flotante en Modificar: posición/estilo/colores recordados. */
    val lyricsPosition: LyricsPosition = LyricsPosition.TOP_BACKGROUND,
    val lyricsStyle: LyricsStyle = LyricsStyle.LEGIBLE,
    val lyricsEffect: LyricsEffect = LyricsEffect.NONE,
    val lyricsCurrentColor: Rgb = Rgb(1.0f, 0.857f, 0.043f),
    val lyricsNextColor: Rgb = Rgb(0.45f, 0.45f, 0.5f),
    val lyricsOffsetSec: Double = 0.0,
    /** Letra lista para aplicar a la canción instalada. */
    val lyricLines: List<LyricLine> = emptyList(),
    val lyricsSource: String? = null,
    val lyricsNotice: String? = null,
    val lyricsSearching: Boolean = false,
) {
    val canGenerate get() = summary != null && busy == null && selected.isNotEmpty()
}

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val prefs = app.getSharedPreferences("saberlights", android.content.Context.MODE_PRIVATE)

    /** Último estado conocido de CustomLevels, para no perderlo al reiniciar la pestaña. */
    private var customLevelsState: CustomLevelsStatus = CustomLevelsStatus.NotChosen

    /** Colección de escenarios guardados: sobrevive a abrir otro mapa. */
    private var scenariosState: List<SavedScenario> = ScenarioStore.load(app)

    /** Biblioteca ya cargada y ficha abierta: sobreviven a abrir otro mapa. */
    private var libraryState: List<InstalledSong>? = null
    private var fichaState: InstalledSong? = null

    /** Preferencias que se conservan entre mapas y entre sesiones. */
    private fun remembered(): UiState = UiState(
        intensity = prefs.getString("intensity", null)
            ?.let { n -> Intensity.entries.firstOrNull { it.name == n } } ?: Intensity.NORMAL,
        useCustomColors = prefs.getBoolean("useCustomColors", false),
        colors = MapColors.deserialize(prefs.getString("colors", null)) ?: MapColors.DEFAULT,
        customLevels = customLevelsState,
        autoInstallCustomLevels = CustomLevelsInstaller.autoInstallEnabled(getApplication()),
        library = libraryState,
        ficha = fichaState,
        scenarios = scenariosState,
        lyricsPosition = LyricsPosition.fromName(prefs.getString("lyricsPosition", null)),
        lyricsStyle = LyricsStyle.fromName(prefs.getString("lyricsStyle", null)),
        lyricsEffect = LyricsEffect.fromName(prefs.getString("lyricsEffect", null)),
        lyricsCurrentColor = Rgb.fromHex(prefs.getString("lyricsCurrentColor", null) ?: "")
            ?: Rgb(1.0f, 0.857f, 0.043f),
        lyricsNextColor = Rgb.fromHex(prefs.getString("lyricsNextColor", null) ?: "")
            ?: Rgb(0.45f, 0.45f, 0.5f),
    )

    private fun persist(st: UiState) {
        prefs.edit()
            .putString("intensity", st.intensity.name)
            .putBoolean("useCustomColors", st.useCustomColors)
            .putString("colors", st.colors.serialize())
            .apply()
    }

    private val _state = MutableStateFlow(remembered())
    val state: StateFlow<UiState> = _state

    init {
        // Al abrir, detectar si la carpeta CustomLevels recordada sigue accesible.
        refreshCustomLevels()
    }

    private var originalZip: ByteArray? = null
    private var features: AudioFeatures? = null
    private var output: ByteArray? = null

    /** Origen carpeta: archivos originales y referencia a la canción instalada. */
    private var originalFiles: Map<String, ByteArray>? = null
    private var songFolderRef: SongFolderRef? = null
    /** Archivos modificados pendientes de guardar en la carpeta. */
    private var pendingModified: Map<String, ByteArray>? = null

    fun openZip(uri: Uri) {
        viewModelScope.launch {
            _state.value = remembered().copy(busy = "Leyendo el mapa…")
            try {
                val (bytes, name) = withContext(Dispatchers.IO) { readUri(uri) }
                val (summary, previews) = withContext(Dispatchers.Default) {
                    val pkg = MapPackage.fromZip(bytes)
                    LightPipeline.inspect(pkg) to MapPreviewReader.read(pkg)
                }
                originalZip = bytes
                songDurationSec = null
                originalFiles = null
                songFolderRef = null
                pendingModified = null
                features = null
                output = null
                fichaState = null
                _state.value = remembered().copy(
                    summary = summary,
                    previews = previews,
                    sourceName = name,
                    selected = summary.difficulties.map { it.ref.fileName }.toSet(),
                    // En entornos modernos las luces clásicas pueden no verse: proponemos uno clásico
                    environment = if (summary.classicEnvironment) null else "BigMirrorEnvironment",
                )
            } catch (e: Exception) {
                _state.value = remembered().copy(error = e.message ?: "No se pudo abrir el archivo.")
            }
        }
    }

    /**
     * Carga «Mis músicas» (Info.dat + carátula de cada carpeta instalada).
     * Con la biblioteca ya cargada no se relee salvo que se pida actualizar.
     */
    fun loadLibrary(force: Boolean = false) {
        if (_state.value.libraryLoading) return
        if (!force && libraryState != null) return
        viewModelScope.launch {
            _state.update { it.copy(libraryLoading = true, libraryError = null) }
            try {
                val songs = withContext(Dispatchers.IO) {
                    SongFolderAccess.listInstalledSongs(getApplication())
                }
                libraryState = songs
                _state.update { it.copy(libraryLoading = false, library = songs) }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        libraryLoading = false,
                        libraryError = e.message ?: "No se pudo leer CustomLevels.",
                    )
                }
            }
        }
    }

    /** Abre una carpeta de canción elegida suelta con el selector SAF. */
    fun openPickedSongFolder(treeUri: Uri) =
        openSongFolder(SongFolderAccess.refForPickedTree(treeUri), takePermission = true)

    /** Abre la carpeta de una canción instalada (de «Mis músicas» o elegida suelta). */
    fun openSongFolder(
        ref: SongFolderRef,
        takePermission: Boolean = false,
        ficha: InstalledSong? = null,
    ) {
        viewModelScope.launch {
            _state.update { it.copy(busy = "Leyendo la carpeta de la canción…", error = null) }
            try {
                val loaded = withContext(Dispatchers.IO) {
                    SongFolderAccess.readSongFolder(getApplication(), ref, takePermission)
                }
                val (summary, previews) = withContext(Dispatchers.Default) {
                    val pkg = MapPackage.fromFiles(loaded.files)
                    LightPipeline.inspect(pkg) to MapPreviewReader.read(pkg)
                }
                val backup = withContext(Dispatchers.IO) {
                    SongFolderAccess.latestBackup(getApplication(), ref)
                }
                val audioUri = withContext(Dispatchers.IO) {
                    SongFolderAccess.songAudioUri(getApplication(), ref)
                }
                originalZip = null
                songDurationSec = null
                originalFiles = loaded.files
                songFolderRef = ref
                pendingModified = null
                features = null
                output = null
                fichaState = ficha ?: libraryState?.firstOrNull { it.ref == ref }
                _state.value = remembered().copy(
                    summary = summary,
                    previews = previews,
                    currentCover = coverBytesFrom(loaded.files),
                    songHasLyrics = LyricsManager.hasLyrics(MapPackage.fromFiles(loaded.files)),
                    audioUri = audioUri,
                    sourceName = loaded.folderName,
                    sourceIsFolder = true,
                    songFolderName = loaded.folderName,
                    backupPath = backup,
                    selected = summary.difficulties.map { it.ref.fileName }.toSet(),
                    environment = if (summary.classicEnvironment) null else "BigMirrorEnvironment",
                )
            } catch (e: Exception) {
                _state.update { it.copy(busy = null, error = e.message ?: "No se pudo abrir la carpeta.") }
            }
        }
    }

    /** Guarda las luces generadas en la misma carpeta, con respaldo previo. */
    fun saveToSongFolder() {
        val modified = pendingModified ?: return
        val ref = songFolderRef ?: return
        val originals = originalFiles ?: return
        viewModelScope.launch {
            _state.update { it.copy(busy = "Guardando en la carpeta…", error = null, folderSavedTo = null) }
            try {
                val result = withContext(Dispatchers.IO) {
                    SongFolderAccess.saveModified(getApplication(), ref, originals, modified)
                }
                // Lo guardado pasa a ser el nuevo original para la próxima vez.
                originalFiles = originals + modified
                pendingModified = null
                _state.update {
                    it.copy(
                        busy = null,
                        backupPath = result.backupPath,
                        folderSavedTo = "Luces guardadas en CustomLevels/${result.folderName} " +
                            "(${result.writtenFiles.joinToString(", ")}). " +
                            "Respaldo de los originales en ${result.backupPath}.",
                    )
                }
            } catch (e: Exception) {
                _state.update { it.copy(busy = null, error = e.message ?: "No se pudo guardar en la carpeta.") }
            }
        }
    }

    /** Restaura los archivos originales desde el respaldo más reciente. */
    fun restoreSongFolderBackup() {
        val ref = songFolderRef ?: return
        viewModelScope.launch {
            _state.update { it.copy(busy = "Restaurando el respaldo…", error = null) }
            try {
                val restoredFrom = withContext(Dispatchers.IO) {
                    SongFolderAccess.restoreLatestBackup(getApplication(), ref)
                }
                // Recargar la carpeta restaurada como nuevo punto de partida.
                val loaded = withContext(Dispatchers.IO) {
                    SongFolderAccess.readSongFolder(getApplication(), ref)
                }
                val (summary, previews) = withContext(Dispatchers.Default) {
                    val pkg = MapPackage.fromFiles(loaded.files)
                    LightPipeline.inspect(pkg) to MapPreviewReader.read(pkg)
                }
                originalFiles = loaded.files
                pendingModified = null
                output = null
                features = null
                val restoredCover = coverBytesFrom(loaded.files)
                fichaState = fichaState?.copy(cover = restoredCover)
                libraryState = null
                _state.update {
                    it.copy(
                        busy = null,
                        summary = summary,
                        previews = previews,
                        currentCover = restoredCover,
                        songHasLyrics = LyricsManager.hasLyrics(MapPackage.fromFiles(loaded.files)),
                        ficha = fichaState,
                        library = null,
                        previewGenerated = false,
                        results = null,
                        folderSavedTo = null,
                        // El escenario restaurado manda: que la próxima
                        // generación de luces no lo revierta.
                        environment = null,
                        notice = "Original restaurado desde $restoredFrom en la carpeta ${loaded.folderName}.",
                    )
                }
                loadLibrary(force = true)
            } catch (e: Exception) {
                _state.update { it.copy(busy = null, error = e.message ?: "No se pudo restaurar el respaldo.") }
            }
        }
    }

    /**
     * Añade dificultades estándar que falten a la canción instalada abierta,
     * generadas con el audio y el BPM del mapa. Solo carpeta instalada:
     * desde .zip no se ofrece, porque el destino sería otro archivo.
     */
    fun addDifficulties(toAdd: Set<MapDifficulty>, oneSaber: Boolean = false) {
        val ref = songFolderRef ?: return
        val files = originalFiles ?: return
        val summary = _state.value.summary ?: return
        if (toAdd.isEmpty()) return
        viewModelScope.launch {
            _state.update { it.copy(busy = "Analizando la música…", progress = 0f, error = null, notice = null, folderSavedTo = null) }
            try {
                val feats = features ?: withContext(Dispatchers.Default) {
                    analyzeAudio(MapPackage.fromFiles(files), summary)
                }
                features = feats
                    ?: throw IllegalStateException("No pude leer el audio del mapa para generar las dificultades.")
                _state.update { it.copy(busy = "Generando dificultades…", progress = null) }
                val st = _state.value
                fun amount(key: String, legacyKey: String) =
                    dev.saberlights.core.mapping.ExtraAmount.fromName(
                        prefs.getString(key, null), prefs.getBoolean(legacyKey, true),
                    )
                val extras = MapExtras(
                    dotNotes = amount("extrasDotNotes", "extrasDotNotes"),
                    walls = amount("extrasWallsAmount", "extrasWalls"),
                    bombs = amount("extrasBombsAmount", "extrasBombs"),
                    arcMode = dev.saberlights.core.mapping.ArcMode.fromName(
                        prefs.getString("extrasArcMode", null),
                        prefs.getBoolean("extrasArcsChains", true),
                    ),
                    arcs = amount("extrasArcsAmount", "extrasArcsChains"),
                    chains = amount("extrasChainsAmount", "extrasArcsChains"),
                )
                val (modified, infoName, statsAndWarning) = withContext(Dispatchers.Default) {
                    val pkg = MapPackage.fromFiles(files)
                    val info = pkg.readInfo()
                    val grid = TempoTracker.track(feats, info.bpm, exact = true)
                    val shift = DifficultyManager.phaseShiftSec(
                        grid.offsetSec, info.songTimeOffset, info.bpm,
                    )
                    val shifted = DifficultyManager.shiftedFeatures(feats, shift)
                    val stats = DifficultyManager.addDifficulties(
                        pkg, toAdd, shifted, extras, LightOptions(st.intensity),
                        oneSaber = oneSaber,
                    )
                    val detected = AudioAnalyzer.estimateBpm(feats)
                    val warning = if (DifficultyManager.bpmLooksReliable(info.bpm, detected)) null
                    else "Ojo: el BPM del mapa (${fmtBpm(info.bpm)}) no encaja con el detectado " +
                        "en el audio (${fmtBpm(detected)}); las dificultades nuevas podrían ir " +
                        "desincronizadas. Puedes restaurar el respaldo si no te convence."
                    Triple(pkg.modifiedFiles(files), pkg.infoFileName, stats to warning)
                }
                val result = withContext(Dispatchers.IO) {
                    SongFolderAccess.applyDifficultyChanges(
                        getApplication(), ref, files, modified, emptyList(), infoName,
                    )
                }
                reloadAfterDifficultyChange(
                    ref,
                    notice = "Dificultades añadidas en CustomLevels/${result.folderName}: " +
                        statsAndWarning.first.joinToString(", ") {
                            "${it.difficulty.label}" +
                                (if (it.characteristic == "OneSaber") " · un sable" else "") +
                                " (${it.notes} notas)"
                        } +
                        ". Respaldo en ${result.backupPath}." +
                        (statsAndWarning.second?.let { "\n$it" } ?: ""),
                    backupPath = result.backupPath,
                )
            } catch (e: Exception) {
                _state.update {
                    it.copy(busy = null, progress = null, error = e.message ?: "No se pudieron añadir las dificultades.")
                }
            }
        }
    }

    /** Quita dificultades estándar de la canción instalada, con respaldo. */
    fun removeDifficulties(toRemove: Set<MapDifficulty>, oneSaber: Boolean = false) {
        val ref = songFolderRef ?: return
        val files = originalFiles ?: return
        if (toRemove.isEmpty()) return
        viewModelScope.launch {
            _state.update { it.copy(busy = "Quitando dificultades…", error = null, notice = null, folderSavedTo = null) }
            try {
                val (modified, deleted, infoName) = withContext(Dispatchers.Default) {
                    val pkg = MapPackage.fromFiles(files)
                    val deleted = DifficultyManager.removeDifficulties(pkg, toRemove, oneSaber = oneSaber)
                    Triple(pkg.modifiedFiles(files), deleted, pkg.infoFileName)
                }
                val result = withContext(Dispatchers.IO) {
                    SongFolderAccess.applyDifficultyChanges(
                        getApplication(), ref, files, modified, deleted, infoName,
                    )
                }
                reloadAfterDifficultyChange(
                    ref,
                    notice = "Dificultades quitadas en CustomLevels/${result.folderName}: " +
                        toRemove.sortedBy { it.rank }.joinToString(", ") {
                            it.label + if (oneSaber) " · un sable" else ""
                        } +
                        ". Respaldo en ${result.backupPath}.",
                    backupPath = result.backupPath,
                )
            } catch (e: Exception) {
                _state.update {
                    it.copy(busy = null, error = e.message ?: "No se pudieron quitar las dificultades.")
                }
            }
        }
    }

    /** Recarga la carpeta tras añadir/quitar dificultades y refresca la biblioteca. */
    private suspend fun reloadAfterDifficultyChange(
        ref: SongFolderRef,
        notice: String,
        backupPath: String,
    ) {
        val loaded = withContext(Dispatchers.IO) {
            SongFolderAccess.readSongFolder(getApplication(), ref)
        }
        val (summary, previews) = withContext(Dispatchers.Default) {
            val pkg = MapPackage.fromFiles(loaded.files)
            LightPipeline.inspect(pkg) to MapPreviewReader.read(pkg)
        }
        originalFiles = loaded.files
        pendingModified = null
        output = null
        libraryState = null
        _state.update {
            it.copy(
                busy = null, progress = null,
                summary = summary, previews = previews, previewGenerated = false,
                songHasLyrics = LyricsManager.hasLyrics(MapPackage.fromFiles(loaded.files)),
                results = null, folderSavedTo = null,
                selected = summary.difficulties.map { d -> d.ref.fileName }.toSet(),
                environment = null,
                backupPath = backupPath,
                notice = notice,
                library = null,
            )
        }
        loadLibrary(force = true)
    }

    // ---------------------------------------------------------------
    // Escenarios: copiar de la canción instalada, guardar en la lista
    // propia, aplicar a la carpeta y borrar de la lista.

    /** Extrae el escenario de la canción instalada abierta como borrador editable. */
    fun prepareCopyScenario() {
        val files = originalFiles ?: return
        viewModelScope.launch {
            _state.update { it.copy(busy = "Leyendo el escenario…", error = null, notice = null) }
            try {
                val draft = withContext(Dispatchers.Default) {
                    ScenarioManager.extract(
                        MapPackage.fromFiles(files),
                        id = java.util.UUID.randomUUID().toString(),
                    )
                }
                _state.update { it.copy(busy = null, scenarioDraft = draft) }
            } catch (e: Exception) {
                _state.update {
                    it.copy(busy = null, error = e.message ?: "No se pudo copiar el escenario.")
                }
            }
        }
    }

    fun dismissScenarioDraft() = _state.update { it.copy(scenarioDraft = null) }

    /** Guarda el borrador copiado en la lista propia, con el nombre elegido. */
    fun saveScenarioDraft(name: String) {
        val draft = _state.value.scenarioDraft ?: return
        val scenario = draft.copy(name = name.trim().ifBlank { draft.name })
        persistScenarios(scenariosState + scenario)
        _state.update {
            it.copy(
                scenarioDraft = null,
                scenarios = scenariosState,
                notice = "Escenario «${scenario.name}» guardado en tu lista " +
                    "(${scenario.requirementLabel.lowercase()}).",
            )
        }
    }

    /** Guarda un entorno oficial como favorito en la lista propia. */
    fun saveOfficialFavorite(environment: String, label: String) {
        if (scenariosState.any {
                it.kind == dev.saberlights.core.ScenarioKind.OFFICIAL &&
                    it.baseEnvironment == environment && it.customEnvironment == null
            }
        ) {
            _state.update { it.copy(notice = "«$label» ya está en tu lista de escenarios.") }
            return
        }
        val scenario = SavedScenario.official(
            environment, label,
            id = java.util.UUID.randomUUID().toString(),
        )
        persistScenarios(scenariosState + scenario)
        _state.update {
            it.copy(scenarios = scenariosState, notice = "Escenario «$label» guardado en tu lista.")
        }
    }

    fun deleteScenario(id: String) {
        val scenario = scenariosState.firstOrNull { it.id == id } ?: return
        persistScenarios(scenariosState.withoutScenario(id))
        _state.update {
            it.copy(
                scenarios = scenariosState,
                notice = "Escenario «${scenario.name}» borrado de tu lista.",
            )
        }
    }

    private fun persistScenarios(list: List<SavedScenario>) {
        scenariosState = list
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { ScenarioStore.save(getApplication(), list) }
        }
    }

    /**
     * Aplica un escenario (oficial o guardado) a la canción instalada
     * abierta: respaldo previo de todo lo tocado, escritura ordenada
     * (dificultades y por último Info.dat) y ficha recargada.
     */
    fun applyScenario(scenario: SavedScenario) {
        val ref = songFolderRef ?: return
        val files = originalFiles ?: return
        viewModelScope.launch {
            _state.update {
                it.copy(busy = "Aplicando el escenario…", error = null, notice = null, folderSavedTo = null)
            }
            try {
                val (modified, infoName, result) = withContext(Dispatchers.Default) {
                    val pkg = MapPackage.fromFiles(files)
                    val result = ScenarioManager.apply(pkg, scenario)
                    Triple(pkg.modifiedFiles(files), pkg.infoFileName, result)
                }
                if (modified.isEmpty()) {
                    _state.update {
                        it.copy(
                            busy = null,
                            notice = "La canción ya tiene el escenario «${scenario.name}»: no se ha tocado nada.",
                        )
                    }
                    return@launch
                }
                val saved = withContext(Dispatchers.IO) {
                    SongFolderAccess.applyDifficultyChanges(
                        getApplication(), ref, files, modified, emptyList(), infoName,
                    )
                }
                val warningsText = result.warnings
                    .joinToString("") { "\n⚠ $it" }
                reloadAfterDifficultyChange(
                    ref,
                    notice = "Escenario «${scenario.name}» aplicado en " +
                        "CustomLevels/${saved.folderName}. Respaldo en ${saved.backupPath}." +
                        warningsText,
                    backupPath = saved.backupPath,
                )
            } catch (e: Exception) {
                _state.update {
                    it.copy(busy = null, error = e.message ?: "No se pudo aplicar el escenario.")
                }
            }
        }
    }

    /**
     * Sustituye la portada de la canción instalada por la carátula elegida
     * (JPEG 512×512 ya descargado y validado). Respaldo previo de la
     * portada anterior e Info.dat; si Info.dat no declaraba portada, se
     * crea cover.jpg y se actualiza Info.dat. Escritura ordenada:
     * primero la imagen, después Info.dat y por último se borra la
     * portada antigua si tenía otro nombre/extensión.
     */
    fun applyCover(jpeg: ByteArray, candidate: CoverCandidate) {
        val ref = songFolderRef ?: return
        val files = originalFiles ?: return
        viewModelScope.launch {
            _state.update {
                it.copy(busy = "Guardando la carátula…", error = null, notice = null, folderSavedTo = null)
            }
            try {
                val plan = withContext(Dispatchers.Default) {
                    val pkg = MapPackage.fromFiles(files)
                    val info = pkg.readInfo()
                    val declared = info.coverImageFileName
                    val target = CoverSearchLogic.coverFileName(declared)
                    pkg.put(target, jpeg)
                    if (!declared.equals(target, ignoreCase = true)) {
                        info.coverImageFileName = target
                        pkg.putText(pkg.infoFileName, info.toJsonString())
                    }
                    val deleted = if (declared.isNotBlank() &&
                        !declared.equals(target, ignoreCase = true) && pkg.has(declared)
                    ) listOf(declared) else emptyList()
                    CoverPlan(pkg.modifiedFiles(files), deleted, pkg.infoFileName, target)
                }
                val saved = withContext(Dispatchers.IO) {
                    SongFolderAccess.applyDifficultyChanges(
                        getApplication(), ref, files, plan.modified, plan.deleted, plan.infoName,
                    )
                }
                fichaState = fichaState?.copy(cover = jpeg)
                reloadAfterDifficultyChange(
                    ref,
                    notice = "Carátula actualizada en CustomLevels/${saved.folderName} " +
                        "(${plan.target}, de ${candidate.source}" +
                        (candidate.album.takeIf { it.isNotBlank() }?.let { ": $it" } ?: "") +
                        "). Respaldo de la anterior en ${saved.backupPath}.",
                    backupPath = saved.backupPath,
                )
                _state.update { it.copy(currentCover = jpeg, ficha = fichaState) }
            } catch (e: Exception) {
                _state.update {
                    it.copy(busy = null, error = e.message ?: "No se pudo guardar la carátula.")
                }
            }
        }
    }

    private data class CoverPlan(
        val modified: Map<String, ByteArray>,
        val deleted: List<String>,
        val infoName: String,
        val target: String,
    )

    /** Bytes de la portada declarada en Info.dat, o de un cover.* típico. */
    private fun coverBytesFrom(files: Map<String, ByteArray>): ByteArray? {
        val declared = try {
            MapPackage.fromFiles(files).readInfo().coverImageFileName
        } catch (e: Exception) {
            ""
        }
        val entry = files.entries.firstOrNull {
            declared.isNotBlank() && it.key.equals(declared, ignoreCase = true)
        } ?: files.entries.firstOrNull {
            val n = it.key.lowercase()
            (n.startsWith("cover") || n.startsWith("folder")) &&
                (n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png"))
        }
        return entry?.value?.takeIf { it.size <= 3 * 1024 * 1024 }
    }

    // ---------------------------------------------------------------
    // Letra flotante en la canción instalada: buscar en LRCLIB por
    // título/artista con ajuste de duración, importar .lrc o pegar,
    // colores actual/siguiente y aplicar a las dificultades existentes
    // con respaldo (sin tocar notas ni luces).

    /** Duración del audio instalado, calculada una vez por canción. */
    private var songDurationSec: Double? = null

    private suspend fun installedDurationSec(): Double {
        songDurationSec?.let { return it }
        val files = originalFiles ?: throw IllegalStateException("Abre primero una canción instalada.")
        val summary = _state.value.summary
            ?: throw IllegalStateException("Abre primero una canción instalada.")
        val bytes = files.entries.firstOrNull {
            it.key.equals(summary.songFileName, ignoreCase = true)
        }?.value ?: throw IllegalStateException("La canción no trae su audio (${summary.songFileName}).")
        val duration = withContext(Dispatchers.IO) {
            val tmp = File(getApplication<Application>().cacheDir, "song_duration.ogg")
            try {
                tmp.writeBytes(bytes)
                AudioDecoder.durationSec(tmp)
            } finally {
                tmp.delete()
            }
        }
        songDurationSec = duration
        return duration
    }

    fun setModifyLyricsPosition(position: LyricsPosition) {
        prefs.edit().putString("lyricsPosition", position.name).apply()
        _state.update { it.copy(lyricsPosition = position) }
    }

    fun setModifyLyricsStyle(style: LyricsStyle) {
        prefs.edit().putString("lyricsStyle", style.name).apply()
        _state.update { it.copy(lyricsStyle = style) }
    }

    fun setModifyLyricsEffect(effect: LyricsEffect) {
        prefs.edit().putString("lyricsEffect", effect.name).apply()
        _state.update { it.copy(lyricsEffect = effect) }
    }

    fun setModifyLyricsCurrentColor(color: Rgb) {
        prefs.edit().putString("lyricsCurrentColor", color.hex).apply()
        _state.update { it.copy(lyricsCurrentColor = color) }
    }

    fun setModifyLyricsNextColor(color: Rgb) {
        prefs.edit().putString("lyricsNextColor", color.hex).apply()
        _state.update { it.copy(lyricsNextColor = color) }
    }

    fun shiftModifyLyricsOffset(deltaSec: Double) = _state.update {
        it.copy(lyricsOffsetSec = (it.lyricsOffsetSec + deltaSec).coerceIn(-10.0, 10.0))
    }

    /** Busca la letra sincronizada en LRCLIB; solo aplica si la duración encaja. */
    fun searchModifyLyrics() {
        val summary = _state.value.summary ?: return
        if (_state.value.lyricsSearching) return
        viewModelScope.launch {
            _state.update {
                it.copy(lyricsSearching = true, lyricsNotice = "Buscando la letra sincronizada en LRCLIB…", error = null)
            }
            try {
                val duration = installedDurationSec()
                val result = withContext(Dispatchers.IO) {
                    LyricsClient.search(summary.songName.trim(), summary.songAuthor.trim(), duration)
                }
                _state.update {
                    it.copy(
                        lyricsSearching = false,
                        lyricLines = result.lines ?: it.lyricLines,
                        lyricsSource = if (result.lines != null) "LRCLIB" else it.lyricsSource,
                        lyricsNotice = result.notice,
                    )
                }
            } catch (e: Exception) {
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

    fun applyPastedModifyLyrics(text: String) {
        viewModelScope.launch {
            try {
                val lines = LyricsLogic.parseLyrics(text, installedDurationSec())
                if (lines.isEmpty()) {
                    _state.update {
                        it.copy(lyricsNotice = "No se reconoció ninguna línea de letra en el texto pegado.")
                    }
                    return@launch
                }
                _state.update {
                    it.copy(
                        lyricLines = lines, lyricsSource = "Pegada a mano",
                        lyricsNotice = "Letra pegada a mano lista (${lines.size} líneas). " +
                            "Pulsa «Aplicar letra a la canción».",
                    )
                }
            } catch (e: Exception) {
                _state.update { it.copy(lyricsNotice = e.message ?: "No se pudo leer la letra pegada.") }
            }
        }
    }

    fun importModifyLyrics(uri: Uri) {
        viewModelScope.launch {
            try {
                val text = withContext(Dispatchers.IO) {
                    getApplication<Application>().contentResolver.openInputStream(uri)
                        ?.use { it.readBytes().toString(Charsets.UTF_8) }
                        ?: throw IllegalStateException("No se pudo leer el archivo de letra.")
                }
                val lines = LyricsLogic.parseLyrics(text, installedDurationSec())
                if (lines.isEmpty()) {
                    _state.update {
                        it.copy(lyricsNotice = "Ese archivo no trae líneas de letra reconocibles (.lrc con tiempos).")
                    }
                    return@launch
                }
                _state.update {
                    it.copy(
                        lyricLines = lines, lyricsSource = "Archivo .lrc",
                        lyricsNotice = "Letra importada del archivo (${lines.size} líneas). " +
                            "Pulsa «Aplicar letra a la canción».",
                    )
                }
            } catch (e: Exception) {
                _state.update { it.copy(lyricsNotice = e.message ?: "No se pudo importar la letra.") }
            }
        }
    }

    fun clearModifyLyrics() = _state.update {
        it.copy(lyricLines = emptyList(), lyricsSource = null, lyricsNotice = null, lyricsOffsetSec = 0.0)
    }

    /**
     * Aplica la letra lista a las dificultades existentes de la carpeta,
     * con respaldo previo y escritura ordenada (Info.dat al final).
     */
    fun applyLyricsToSong() {
        val ref = songFolderRef ?: return
        val files = originalFiles ?: return
        val st = _state.value
        if (st.lyricLines.isEmpty()) {
            _state.update { it.copy(lyricsNotice = "Primero busca, importa o pega la letra.") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(busy = "Aplicando la letra…", error = null, notice = null, folderSavedTo = null) }
            try {
                val duration = installedDurationSec()
                val options = LyricsOptions(
                    enabled = true,
                    position = st.lyricsPosition,
                    style = st.lyricsStyle,
                    effect = st.lyricsEffect,
                    currentColor = st.lyricsCurrentColor,
                    nextColor = st.lyricsNextColor,
                    offsetSec = st.lyricsOffsetSec,
                    lines = st.lyricLines,
                    sourceLabel = st.lyricsSource,
                )
                val (modified, infoName, result) = withContext(Dispatchers.Default) {
                    val pkg = MapPackage.fromFiles(files)
                    val result = LyricsManager.apply(pkg, options, duration)
                    Triple(pkg.modifiedFiles(files), pkg.infoFileName, result)
                }
                val saved = withContext(Dispatchers.IO) {
                    SongFolderAccess.applyDifficultyChanges(
                        getApplication(), ref, files, modified, emptyList(), infoName,
                    )
                }
                val skippedText = if (result.skippedV2.isEmpty()) "" else
                    "\n⚠ Sin letra en ${result.skippedV2.joinToString(", ")}: formato v2 no compatible."
                reloadAfterDifficultyChange(
                    ref,
                    notice = (if (result.hadPrevious) "Letra actualizada" else "Letra aplicada") +
                        " en CustomLevels/${saved.folderName} " +
                        "(${result.applied.joinToString(", ")}). " +
                        "Necesita Chroma y Noodle Extensions. Respaldo en ${saved.backupPath}." +
                        skippedText,
                    backupPath = saved.backupPath,
                )
                _state.update {
                    it.copy(
                        songHasLyrics = true,
                        lyricLines = st.lyricLines, lyricsSource = st.lyricsSource,
                        lyricsOffsetSec = st.lyricsOffsetSec,
                    )
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(busy = null, error = e.message ?: "No se pudo aplicar la letra a la canción.")
                }
            }
        }
    }

    /** Quita la letra flotante de la canción instalada, con respaldo. */
    fun removeLyricsFromSong() {
        val ref = songFolderRef ?: return
        val files = originalFiles ?: return
        viewModelScope.launch {
            _state.update { it.copy(busy = "Quitando la letra…", error = null, notice = null, folderSavedTo = null) }
            try {
                val (modified, infoName, result) = withContext(Dispatchers.Default) {
                    val pkg = MapPackage.fromFiles(files)
                    val result = LyricsManager.remove(pkg)
                    Triple(pkg.modifiedFiles(files), pkg.infoFileName, result)
                }
                if (modified.isEmpty()) {
                    _state.update {
                        it.copy(busy = null, songHasLyrics = false, notice = "Esta canción no tenía letra flotante.")
                    }
                    return@launch
                }
                val saved = withContext(Dispatchers.IO) {
                    SongFolderAccess.applyDifficultyChanges(
                        getApplication(), ref, files, modified, emptyList(), infoName,
                    )
                }
                reloadAfterDifficultyChange(
                    ref,
                    notice = "Letra quitada en CustomLevels/${saved.folderName}. " +
                        "Respaldo en ${saved.backupPath}.",
                    backupPath = saved.backupPath,
                )
                _state.update { it.copy(songHasLyrics = false) }
            } catch (e: Exception) {
                _state.update {
                    it.copy(busy = null, error = e.message ?: "No se pudo quitar la letra.")
                }
            }
        }
    }

    fun toggleDifficulty(fileName: String) = _state.update {
        val s = if (fileName in it.selected) it.selected - fileName else it.selected + fileName
        it.copy(selected = s, results = null, savedTo = null, installedTo = null, installError = null, folderSavedTo = null)
    }

    fun setIntensity(i: Intensity) = changeSettings { it.copy(intensity = i) }

    fun setUseCustomColors(on: Boolean) = changeSettings { it.copy(useCustomColors = on) }

    fun applyPreset(colors: MapColors) = changeSettings { it.copy(colors = colors, useCustomColors = true) }

    fun setColor(slot: ColorSlot, c: Rgb) = changeSettings { it.copy(colors = it.colors.with(slot, c), useCustomColors = true) }

    private fun changeSettings(block: (UiState) -> UiState) {
        _state.update { block(it).copy(results = null, savedTo = null, installedTo = null, installError = null, folderSavedTo = null) }
        persist(_state.value)
    }

    fun setEnvironment(env: String?) = _state.update { it.copy(environment = env, results = null, savedTo = null, installedTo = null, installError = null, folderSavedTo = null) }

    fun generate() {
        val st = _state.value
        val summary = st.summary ?: return
        val zip = originalZip
        val files = originalFiles
        if (zip == null && files == null) return
        // Siempre desde el original, venga de un .zip o de la carpeta.
        fun freshPackage(): MapPackage =
            if (files != null) MapPackage.fromFiles(files) else MapPackage.fromZip(zip!!)
        viewModelScope.launch {
            _state.update { it.copy(busy = "Analizando la música…", progress = 0f, error = null, notice = null, results = null, savedTo = null, installedTo = null, installError = null, folderSavedTo = null) }
            try {
                val feats = features ?: withContext(Dispatchers.Default) { analyzeAudio(freshPackage(), summary) }
                features = feats
                if (feats == null) {
                    _state.update { it.copy(notice = "No pude leer el audio: las luces se basan solo en las notas.") }
                }
                _state.update { it.copy(busy = "Generando luces…", progress = null) }
                var previews: List<MapPreview> = emptyList()
                val (bytes, results, modified) = withContext(Dispatchers.Default) {
                    val pkg = freshPackage()
                    val r = LightPipeline.applyLights(
                        pkg, feats, LightOptions(st.intensity), st.selected, st.environment,
                        colors = if (st.useCustomColors) st.colors else null,
                    )
                    previews = MapPreviewReader.read(pkg)
                    Triple(pkg.toZip(), r, if (files != null) pkg.modifiedFiles(files) else null)
                }
                output = bytes
                pendingModified = modified
                _state.update {
                    it.copy(
                        busy = null, results = results, outputName = "${safeName(summary.songName)} (luces).zip",
                        previews = previews, previewGenerated = true,
                        previewColors = if (st.useCustomColors) st.colors else MapColors.DEFAULT,
                    )
                }
                // Origen .zip: con CustomLevels accesible, el mapa se instala
                // solo y el .zip temporal se borra; si falla, queda guardar a
                // mano. Origen carpeta: no se crea ni se instala ningún .zip;
                // se guarda en la misma carpeta con su botón.
                if (files == null && st.autoInstallCustomLevels && st.customLevels is CustomLevelsStatus.Accessible) {
                    try {
                        val msg = installToCustomLevels(bytes, "${summary.songName} (luces)")
                        _state.update { it.copy(installedTo = msg) }
                    } catch (e: Exception) {
                        _state.update {
                            it.copy(installError = "No se pudo instalar en CustomLevels: ${e.message ?: "error desconocido"}. El mapa no se ha perdido: guarda el .zip manualmente.")
                        }
                    }
                }
            } catch (e: Exception) {
                _state.update { it.copy(busy = null, progress = null, error = e.message ?: "Algo falló al generar.") }
            }
        }
    }

    /**
     * Mapa abierto listo para enviar por WiFi: el generado con luces si ya
     * se generó; si no, la canción instalada tal cual (sin su respaldo).
     */
    fun currentMapZip(): Pair<String, ByteArray>? {
        val summary = _state.value.summary ?: return null
        output?.let { return (_state.value.outputName ?: "${safeName(summary.songName)}.zip") to it }
        val files = originalFiles
        if (files != null) {
            val clean = files.filterKeys { !it.startsWith("SaberLights-backup/") }
            return "${safeName(summary.songName)}.zip" to MapPackage.fromFiles(clean).toZip()
        }
        return originalZip?.let { "${safeName(summary.songName)}.zip" to it }
    }

    /** Instala el mapa ya generado en CustomLevels (reintento o carpeta elegida después). */
    fun installNow() {
        val bytes = output ?: return
        val summary = _state.value.summary ?: return
        viewModelScope.launch {
            _state.update { it.copy(busy = "Instalando en CustomLevels…", installError = null) }
            try {
                val msg = installToCustomLevels(bytes, "${summary.songName} (luces)")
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

    /** El usuario eligió la carpeta CustomLevels con el selector del sistema. */
    fun onCustomLevelsPicked(uri: Uri) {
        viewModelScope.launch {
            val status = withContext(Dispatchers.IO) {
                CustomLevelsInstaller.rememberFolder(getApplication(), uri)
            }
            customLevelsState = status
            // Otra carpeta: la biblioteca anterior ya no vale.
            libraryState = null
            fichaState = null
            _state.update {
                it.copy(customLevels = status, installError = null, library = null, ficha = null)
            }
        }
    }

    /** Vuelve a comprobar si la carpeta recordada sigue accesible. */
    fun refreshCustomLevels() {
        viewModelScope.launch {
            val status = withContext(Dispatchers.IO) {
                CustomLevelsInstaller.status(getApplication())
            }
            customLevelsState = status
            _state.update { it.copy(customLevels = status) }
        }
    }

    fun setAutoInstallCustomLevels(enabled: Boolean) {
        CustomLevelsInstaller.setAutoInstallEnabled(getApplication(), enabled)
        _state.update { it.copy(autoInstallCustomLevels = enabled) }
    }

    /**
     * Instala un .zip ya creado en CustomLevels y devuelve el mensaje de
     * éxito. Lo usan la pestaña Luces y, a través de la pantalla, Crear mapa.
     */
    suspend fun installToCustomLevels(zipBytes: ByteArray, folderName: String): String {
        val result = withContext(Dispatchers.IO) {
            CustomLevelsInstaller.install(getApplication(), zipBytes, folderName)
        }
        return if (result.tempZipDeleted) {
            "Mapa instalado en CustomLevels/${result.folderName} (zip temporal borrado)"
        } else {
            "Mapa instalado en CustomLevels/${result.folderName}"
        }
    }

    fun dismissError() = _state.update { it.copy(error = null) }

    // ---------------------------------------------------------------

    private fun analyzeAudio(pkg: MapPackage, summary: MapSummary): AudioFeatures? {
        if (!pkg.has(summary.songFileName)) return null
        val tmp = File(getApplication<Application>().cacheDir, "song_analysis.ogg")
        return try {
            tmp.writeBytes(pkg.bytes(summary.songFileName))
            val audio = AudioDecoder.decodePcm(tmp) { p -> _state.update { it.copy(progress = p * 0.6f) } }
            AudioAnalyzer.analyzePcm(audio.samples, audio.channels, audio.sampleRate, stereo = false) { p ->
                _state.update { it.copy(progress = 0.6f + p * 0.4f) }
            }
        } catch (e: Exception) {
            null
        } finally {
            tmp.delete()
        }
    }

    private fun readUri(uri: Uri): Pair<ByteArray, String?> {
        val resolver = getApplication<Application>().contentResolver
        val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("No se pudo leer el archivo.")
        return bytes to displayName(uri)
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
