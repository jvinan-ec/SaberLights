package dev.saberlights.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.saberlights.android.DeviceMusic
import dev.saberlights.android.MusicFolder
import dev.saberlights.android.MusicScanProgress
import dev.saberlights.android.MusicTrackDetails
import dev.saberlights.core.MusicCounts
import dev.saberlights.core.MusicTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

data class MusicState(
    /** Carpetas elegidas en Ajustes → Biblioteca. */
    val folders: List<MusicFolder> = emptyList(),
    /** Canciones escaneadas, en orden alfabético. */
    val tracks: List<MusicTrack> = emptyList(),
    /** True mientras se lee la lista guardada al abrir la app. */
    val loading: Boolean = true,
    val scanning: Boolean = false,
    val scanProgress: MusicScanProgress? = null,
    /** Las carpetas han cambiado desde el último escaneo. */
    val scanPending: Boolean = false,
    /** Subcarpetas recorridas en el último escaneo. */
    val foldersScanned: Int = 0,
    /** Cuándo fue el último escaneo (ms), 0 si nunca. */
    val lastScanAt: Long = 0L,
    val notice: String? = null,
    val error: String? = null,
    /** Metadatos leídos bajo demanda, por URI de canción. */
    val details: Map<String, MusicTrackDetails> = emptyMap(),
) {
    val counts: MusicCounts get() = MusicCounts(folders.size, tracks.size)
}

/**
 * Biblioteca de música del dispositivo: carpetas elegidas, escaneo en
 * segundo plano con progreso y cancelación, lista guardada entre sesiones
 * y metadatos/carátulas bajo demanda para las filas visibles.
 */
class MusicViewModel(app: Application) : AndroidViewModel(app) {

    private val _state = MutableStateFlow(MusicState())
    val state: StateFlow<MusicState> = _state

    private var scanJob: Job? = null

    /** Pocas lecturas de metadatos a la vez, para no saturar el móvil. */
    private val detailsSemaphore = Semaphore(4)
    private val detailsLoading = HashSet<String>()

    init {
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                val context = getApplication<Application>()
                MusicState(
                    folders = DeviceMusic.folders(context),
                    tracks = DeviceMusic.loadTracks(context),
                    loading = false,
                    scanPending = DeviceMusic.scanPending(context),
                    foldersScanned = DeviceMusic.foldersScanned(context),
                    lastScanAt = DeviceMusic.lastScanAt(context),
                )
            }
            _state.update { current ->
                // Si el usuario ya ha tocado algo mientras cargaba, no pisarlo.
                if (current.folders.isEmpty() && current.tracks.isEmpty() && !current.scanning) {
                    loaded.copy(details = current.details)
                } else {
                    current.copy(loading = false)
                }
            }
        }
    }

    fun addFolder(uri: Uri) {
        viewModelScope.launch {
            val folders = withContext(Dispatchers.IO) {
                DeviceMusic.addFolder(getApplication(), uri)
            }
            _state.update {
                it.copy(folders = folders, scanPending = true, notice = null, error = null)
            }
        }
    }

    fun removeFolder(folder: MusicFolder) {
        viewModelScope.launch {
            val folders = withContext(Dispatchers.IO) {
                DeviceMusic.removeFolder(getApplication(), folder.uri)
            }
            _state.update {
                it.copy(folders = folders, scanPending = true, notice = null, error = null)
            }
        }
    }

    /** «Guardar y escanear» / «Volver a escanear»: recorre las carpetas. */
    fun scan() {
        if (scanJob?.isActive == true) return
        val folders = _state.value.folders
        if (folders.isEmpty()) {
            _state.update {
                it.copy(error = "Elige primero una carpeta de música en Ajustes → Biblioteca.")
            }
            return
        }
        scanJob = viewModelScope.launch {
            _state.update {
                it.copy(scanning = true, scanProgress = null, notice = null, error = null)
            }
            var lastProgressAt = 0L
            try {
                val result = withContext(Dispatchers.IO) {
                    DeviceMusic.scan(
                        context = getApplication(),
                        folders = folders,
                        isCancelled = { !isActive },
                        onProgress = { progress ->
                            // Como mucho unas pocas actualizaciones por segundo.
                            val now = System.currentTimeMillis()
                            if (now - lastProgressAt >= 200) {
                                lastProgressAt = now
                                _state.update { it.copy(scanProgress = progress) }
                            }
                        },
                    )
                }
                withContext(Dispatchers.IO) {
                    DeviceMusic.saveScan(getApplication(), folders, result)
                }
                _state.update {
                    it.copy(
                        scanning = false,
                        scanProgress = null,
                        tracks = result.tracks,
                        scanPending = false,
                        foldersScanned = result.foldersScanned,
                        lastScanAt = System.currentTimeMillis(),
                        notice = buildString {
                            append("${result.tracks.size} canciones en ${result.foldersScanned} carpetas.")
                            if (result.unreadableFolders.isNotEmpty()) {
                                append(
                                    " No se pudo leer: " +
                                        result.unreadableFolders.joinToString(", ") +
                                        ". Vuelve a elegirla en Ajustes → Biblioteca."
                                )
                            }
                        },
                    )
                }
            } catch (e: CancellationException) {
                // Cancelado por el usuario: se conserva la lista anterior.
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        scanning = false,
                        scanProgress = null,
                        error = "No se pudo escanear: ${e.message ?: "error desconocido"}",
                    )
                }
            }
        }
    }

    fun cancelScan() {
        scanJob?.cancel()
        scanJob = null
        _state.update {
            it.copy(
                scanning = false,
                scanProgress = null,
                notice = "Escaneo cancelado. Se conserva la lista anterior.",
            )
        }
    }

    fun dismissMessage() = _state.update { it.copy(notice = null, error = null) }

    /**
     * Pide los metadatos y la carátula de una fila visible. Si ya están en
     * caché o leyéndose, no hace nada.
     */
    fun loadDetails(track: MusicTrack) {
        val key = track.uri
        if (key in _state.value.details) return
        synchronized(detailsLoading) {
            if (!detailsLoading.add(key)) return
        }
        viewModelScope.launch {
            try {
                val details = detailsSemaphore.withPermit {
                    withContext(Dispatchers.IO) {
                        DeviceMusic.loadDetails(getApplication(), Uri.parse(key))
                    }
                }
                _state.update { it.copy(details = it.details + (key to details)) }
            } finally {
                synchronized(detailsLoading) { detailsLoading.remove(key) }
            }
        }
    }

    /** Carátula ya decodificada de una canción, si se leyó con sus metadatos. */
    fun coverFor(track: MusicTrack): Bitmap? = DeviceMusic.cachedCover(track.uri)
}
