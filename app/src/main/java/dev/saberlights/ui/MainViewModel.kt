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
import dev.saberlights.core.LightPipeline
import dev.saberlights.core.LightResult
import dev.saberlights.core.MapSummary
import dev.saberlights.core.audio.AudioAnalyzer
import dev.saberlights.core.audio.AudioFeatures
import dev.saberlights.core.lights.Intensity
import dev.saberlights.core.lights.LightOptions
import dev.saberlights.core.map.ColorSlot
import dev.saberlights.core.map.MapColors
import dev.saberlights.core.map.MapPackage
import dev.saberlights.core.preview.MapPreview
import dev.saberlights.core.preview.MapPreviewReader
import dev.saberlights.core.map.Rgb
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
) {
    val canGenerate get() = summary != null && busy == null && selected.isNotEmpty()
}

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val prefs = app.getSharedPreferences("saberlights", android.content.Context.MODE_PRIVATE)

    /** Último estado conocido de CustomLevels, para no perderlo al reiniciar la pestaña. */
    private var customLevelsState: CustomLevelsStatus = CustomLevelsStatus.NotChosen

    /** Preferencias que se conservan entre mapas y entre sesiones. */
    private fun remembered(): UiState = UiState(
        intensity = prefs.getString("intensity", null)
            ?.let { n -> Intensity.entries.firstOrNull { it.name == n } } ?: Intensity.NORMAL,
        useCustomColors = prefs.getBoolean("useCustomColors", false),
        colors = MapColors.deserialize(prefs.getString("colors", null)) ?: MapColors.DEFAULT,
        customLevels = customLevelsState,
        autoInstallCustomLevels = CustomLevelsInstaller.autoInstallEnabled(getApplication()),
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
                features = null
                output = null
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

    fun toggleDifficulty(fileName: String) = _state.update {
        val s = if (fileName in it.selected) it.selected - fileName else it.selected + fileName
        it.copy(selected = s, results = null, savedTo = null, installedTo = null, installError = null)
    }

    fun setIntensity(i: Intensity) = changeSettings { it.copy(intensity = i) }

    fun setUseCustomColors(on: Boolean) = changeSettings { it.copy(useCustomColors = on) }

    fun applyPreset(colors: MapColors) = changeSettings { it.copy(colors = colors, useCustomColors = true) }

    fun setColor(slot: ColorSlot, c: Rgb) = changeSettings { it.copy(colors = it.colors.with(slot, c), useCustomColors = true) }

    private fun changeSettings(block: (UiState) -> UiState) {
        _state.update { block(it).copy(results = null, savedTo = null, installedTo = null, installError = null) }
        persist(_state.value)
    }

    fun setEnvironment(env: String?) = _state.update { it.copy(environment = env, results = null, savedTo = null, installedTo = null, installError = null) }

    fun generate() {
        val zip = originalZip ?: return
        val st = _state.value
        val summary = st.summary ?: return
        viewModelScope.launch {
            _state.update { it.copy(busy = "Analizando la música…", progress = 0f, error = null, notice = null, results = null, savedTo = null, installedTo = null, installError = null) }
            try {
                val feats = features ?: withContext(Dispatchers.Default) { analyzeAudio(zip, summary) }
                features = feats
                if (feats == null) {
                    _state.update { it.copy(notice = "No pude leer el audio: las luces se basan solo en las notas.") }
                }
                _state.update { it.copy(busy = "Generando luces…", progress = null) }
                var previews: List<MapPreview> = emptyList()
                val (bytes, results) = withContext(Dispatchers.Default) {
                    val pkg = MapPackage.fromZip(zip) // siempre desde el original
                    val r = LightPipeline.applyLights(
                        pkg, feats, LightOptions(st.intensity), st.selected, st.environment,
                        colors = if (st.useCustomColors) st.colors else null,
                    )
                    previews = MapPreviewReader.read(pkg)
                    pkg.toZip() to r
                }
                output = bytes
                _state.update {
                    it.copy(
                        busy = null, results = results, outputName = "${safeName(summary.songName)} (luces).zip",
                        previews = previews, previewGenerated = true,
                        previewColors = if (st.useCustomColors) st.colors else MapColors.DEFAULT,
                    )
                }
                // Con CustomLevels accesible, el mapa se instala solo y el
                // .zip temporal se borra; si falla, queda guardar a mano.
                if (st.autoInstallCustomLevels && st.customLevels is CustomLevelsStatus.Accessible) {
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
            _state.update { it.copy(customLevels = status, installError = null) }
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

    private fun analyzeAudio(zip: ByteArray, summary: MapSummary): AudioFeatures? {
        val pkg = MapPackage.fromZip(zip)
        if (!pkg.has(summary.songFileName)) return null
        val tmp = File(getApplication<Application>().cacheDir, "song_analysis.ogg")
        return try {
            tmp.writeBytes(pkg.bytes(summary.songFileName))
            val audio = AudioDecoder.decode(tmp) { p -> _state.update { it.copy(progress = p * 0.6f) } }
            AudioAnalyzer.analyze(audio.samples, audio.sampleRate) { p ->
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
