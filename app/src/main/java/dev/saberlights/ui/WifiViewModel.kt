package dev.saberlights.ui

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.saberlights.android.CustomLevelsInstaller
import dev.saberlights.android.CustomLevelsStatus
import dev.saberlights.android.WifiDeviceInfo
import dev.saberlights.android.WifiDiscovery
import dev.saberlights.android.WifiPairingStore
import dev.saberlights.android.WifiPeer
import dev.saberlights.android.WifiReceiverServer
import dev.saberlights.android.TransferNotifier
import dev.saberlights.android.WifiSender
import dev.saberlights.core.TransferAlerts
import dev.saberlights.core.WifiProtocol
import dev.saberlights.core.WifiSavedDevice
import dev.saberlights.core.WifiSavedDevices
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Mapa listo para enviar (creado, de la ficha o elegido como .zip). */
data class WifiPendingMap(val fileName: String, val zipBytes: ByteArray) {
    override fun equals(other: Any?): Boolean =
        other is WifiPendingMap && fileName == other.fileName && zipBytes.contentEquals(other.zipBytes)

    override fun hashCode(): Int = 31 * fileName.hashCode() + zipBytes.contentHashCode()
}

data class WifiState(
    // Recibir
    val receiving: Boolean = false,
    val receiveCode: String? = null,
    val receiveAddress: String? = null,
    val deviceName: String = WifiDeviceInfo.displayName(),
    val lastReceived: String? = null,
    // Enviar
    val pendingMap: WifiPendingMap? = null,
    val searching: Boolean = false,
    val peers: List<WifiPeer> = emptyList(),
    val savedDevices: List<WifiSavedDevice> = emptyList(),
    val searchMessage: String? = null,
    val selectedPeer: WifiPeer? = null,
    val needsCodeFor: WifiPeer? = null,
    val busy: String? = null,
    val progress: Float? = null,
    val error: String? = null,
    val notice: String? = null,
    // Avisos (notificación + sonido) al enviar/recibir
    val alertSettings: TransferAlerts.Settings = TransferAlerts.Settings(),
)

/**
 * Envío de mapas por WiFi: receptor temporal en las Quest y emisor en el
 * móvil. El servidor solo vive mientras la sección WiFi está abierta con
 * «Recibir mapas» activado; al salir de la sección se apaga y el código
 * caduca.
 */
class WifiViewModel(app: Application) : AndroidViewModel(app) {

    private val _state = MutableStateFlow(
        WifiState(
            savedDevices = WifiPairingStore.savedDevices(app),
            alertSettings = TransferNotifier.settings(app),
        )
    )
    val state: StateFlow<WifiState> = _state

    private var server: WifiReceiverServer? = null
    private var discovery: WifiDiscovery? = null
    private var searchTimeout: Job? = null

    // ---------------------------------------------------------- Recibir

    fun startReceiving() {
        val app = getApplication<Application>()
        if (CustomLevelsInstaller.status(app) !is CustomLevelsStatus.Accessible) {
            _state.update {
                it.copy(
                    error = "Primero elige la carpeta CustomLevels en Ajustes: " +
                        "ahí se instalarán los mapas que recibas."
                )
            }
            return
        }
        stopReceiving()
        val receiver = WifiReceiverServer(
            context = app,
            onReceived = { received ->
                TransferNotifier.alert(
                    app,
                    TransferAlerts.decide(
                        TransferAlerts.Side.RECEIVED, TransferAlerts.Outcome.SUCCESS,
                        TransferNotifier.settings(app),
                        songTitle = received.title, artist = received.artist,
                    ),
                )
                _state.update {
                    it.copy(
                        lastReceived = "Recibido e instalado: «${received.title}»" +
                            (if (received.artist.isNotBlank()) " de ${received.artist}" else "") +
                            " en la carpeta ${received.folderName}.",
                        error = null,
                    )
                }
            },
            onError = { message ->
                TransferNotifier.alert(
                    app,
                    TransferAlerts.decide(
                        TransferAlerts.Side.RECEIVED, TransferAlerts.Outcome.FAILURE,
                        TransferNotifier.settings(app), errorMessage = message,
                    ),
                )
                _state.update { it.copy(error = message) }
            },
        )
        try {
            val port = receiver.start()
            server = receiver
            val ip = WifiDeviceInfo.localIpv4()
            _state.update {
                it.copy(
                    receiving = true,
                    receiveCode = receiver.pairingCode,
                    receiveAddress = if (ip != null) "$ip:$port" else "puerto $port",
                    error = null,
                    notice = null,
                )
            }
        } catch (e: Exception) {
            _state.update {
                it.copy(error = "No se pudo encender el receptor: ${e.message ?: "error desconocido"}")
            }
        }
    }

    fun stopReceiving() {
        server?.stop()
        server = null
        _state.update { it.copy(receiving = false, receiveCode = null, receiveAddress = null) }
    }

    // ----------------------------------------------------------- Enviar

    /** Deja un mapa listo para enviar (desde Crear o desde la ficha). */
    fun setPendingMap(fileName: String, zipBytes: ByteArray) {
        _state.update {
            it.copy(
                pendingMap = WifiPendingMap(fileName, zipBytes),
                error = null,
                notice = "Mapa listo para enviar: $fileName",
            )
        }
    }

    fun pickZip(uri: Uri) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            _state.update { it.copy(busy = "Leyendo el .zip…", error = null) }
            try {
                val (name, bytes) = withContext(Dispatchers.IO) {
                    val display = displayName(uri) ?: "mapa.zip"
                    val data = app.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw IllegalStateException("No se pudo leer el archivo elegido.")
                    display to data
                }
                WifiProtocol.uploadSizeError(bytes.size.toLong())?.let {
                    throw IllegalStateException(it)
                }
                setPendingMap(name, bytes)
                _state.update { it.copy(busy = null) }
            } catch (e: Exception) {
                _state.update {
                    it.copy(busy = null, error = e.message ?: "No se pudo leer el .zip.")
                }
            }
        }
    }

    fun startSearch() {
        stopSearch()
        _state.update {
            it.copy(
                searching = true, peers = emptyList(), error = null,
                searchMessage = null,
                savedDevices = WifiPairingStore.savedDevices(getApplication()),
            )
        }
        val search = WifiDiscovery(getApplication())
        discovery = search
        search.start(
            onPeer = { peer ->
                _state.update { st ->
                    // Mismo dispositivo visto otra vez (otro puerto o nombre
                    // renombrado): se actualiza la entrada, no se duplica.
                    val existing = st.peers.indexOfFirst { it.isSameDevice(peer) }
                    val peers = if (existing >= 0) {
                        st.peers.toMutableList().apply { this[existing] = peer }
                    } else {
                        (st.peers + peer).sortedBy { it.name }
                    }
                    st.copy(peers = peers, searchMessage = null)
                }
                rememberSeenPeer(peer)
            },
            onPeerLost = { /* ver nota en WifiDiscovery: no se quita de la lista */ },
            onError = { message ->
                TransferNotifier.alert(
                    app,
                    TransferAlerts.decide(
                        TransferAlerts.Side.RECEIVED, TransferAlerts.Outcome.FAILURE,
                        TransferNotifier.settings(app), errorMessage = message,
                    ),
                )
                _state.update { it.copy(error = message) }
            },
        )
        try {
            val port = receiver.start()
            server = receiver
            val ip = WifiDeviceInfo.localIpv4()
            _state.update {
                it.copy(
                    receiving = true,
                    receiveCode = receiver.pairingCode,
                    receiveAddress = if (ip != null) "$ip:$port" else "puerto $port",
                    error = null,
                    notice = null,
                )
            }
        } catch (e: Exception) {
            _state.update {
                it.copy(error = "No se pudo encender el receptor: ${e.message ?: "error desconocido"}")
            }
        }
    }

    fun stopReceiving() {
        server?.stop()
        server = null
        _state.update { it.copy(receiving = false, receiveCode = null, receiveAddress = null) }
    }

    // ----------------------------------------------------------- Enviar

    /** Deja un mapa listo para enviar (desde Crear o desde la ficha). */
    fun setPendingMap(fileName: String, zipBytes: ByteArray) {
        _state.update {
            it.copy(
                pendingMap = WifiPendingMap(fileName, zipBytes),
                error = null,
                notice = "Mapa listo para enviar: $fileName",
            )
        }
    }

    fun pickZip(uri: Uri) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            _state.update { it.copy(busy = "Leyendo el .zip…", error = null) }
            try {
                val (name, bytes) = withContext(Dispatchers.IO) {
                    val display = displayName(uri) ?: "mapa.zip"
                    val data = app.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw IllegalStateException("No se pudo leer el archivo elegido.")
                    display to data
                }
                WifiProtocol.uploadSizeError(bytes.size.toLong())?.let {
                    throw IllegalStateException(it)
                }
                setPendingMap(name, bytes)
                _state.update { it.copy(busy = null) }
            } catch (e: Exception) {
                _state.update {
                    it.copy(busy = null, error = e.message ?: "No se pudo leer el .zip.")
                }
            }
        }
    }

    fun startSearch() {
        stopSearch()
        _state.update {
            it.copy(
                searching = true, peers = emptyList(), error = null,
                searchMessage = null,
                savedDevices = WifiPairingStore.savedDevices(getApplication()),
            )
        }
        val search = WifiDiscovery(getApplication())
        discovery = search
        search.start(
            onPeer = { peer ->
                _state.update { st ->
                    // Mismo dispositivo visto otra vez (otro puerto o nombre
                    // renombrado): se actualiza la entrada, no se duplica.
                    val existing = st.peers.indexOfFirst { it.isSameDevice(peer) }
                    val peers = if (existing >= 0) {
                        st.peers.toMutableList().apply { this[existing] = peer }
                    } else {
                        (st.peers + peer).sortedBy { it.name }
                    }
                    st.copy(peers = peers, searchMessage = null)
                }
                rememberSeenPeer(peer)
            },
            onPeerLost = { serviceName ->
                _state.update { st ->
                    st.copy(
                        peers = st.peers.filterNot {
                            WifiSavedDevices.normalizeName(it.name)
                                .equals(
                                    WifiSavedDevices.normalizeName(serviceName),
                                    ignoreCase = true,
                                )
                        }
                    )
                }
            },
            onError = { message ->
                _state.update { it.copy(searching = false, error = message) }
            },
        )
        // Si en unos segundos no aparece nada, se para y se dice claro,
        // en vez de buscar eternamente sin encontrar.
        searchTimeout = viewModelScope.launch {
            delay(SEARCH_TIMEOUT_MS)
            if (_state.value.searching) {
                val found = _state.value.peers.isNotEmpty()
                stopSearch()
                if (!found) {
                    _state.update {
                        it.copy(
                            searchMessage = "No se han encontrado tus Quest. Comprueba que " +
                                "en las Quest está abierto «Recibir mapas», que ambos " +
                                "están en la misma WiFi, o escribe abajo la dirección " +
                                "que se ve en las Quest.",
                        )
                    }
                }
            }
        }
    }

    fun stopSearch() {
        searchTimeout?.cancel()
        searchTimeout = null
        discovery?.stop()
        discovery = null
        _state.update { it.copy(searching = false) }
    }

    /** Si el dispositivo visto ya estaba emparejado, actualiza su dirección guardada. */
    private fun rememberSeenPeer(peer: WifiPeer) {
        val app = getApplication<Application>()
        val saved = WifiSavedDevices.find(
            WifiPairingStore.savedDevices(app), peer.id, peer.name, peer.host,
        ) ?: return
        val updated = WifiPairingStore.upsertDevice(
            app,
            saved.copy(
                id = peer.id.ifBlank { saved.id },
                name = peer.name,
                host = peer.host,
                port = peer.port,
                lastSeenEpochMs = System.currentTimeMillis(),
            ),
        )
        _state.update { it.copy(savedDevices = updated) }
    }

    /** Elimina un dispositivo guardado de la lista (con su emparejamiento). */
    fun deleteSavedDevice(device: WifiSavedDevice) {
        val app = getApplication<Application>()
        val updated = WifiPairingStore.deleteDevice(app, device.key)
        _state.update { st ->
            st.copy(
                savedDevices = updated,
                peers = st.peers.filterNot { peer ->
                    WifiSavedDevices.sameDevice(
                        device,
                        WifiSavedDevice(peer.id, peer.name, peer.host, peer.port),
                    )
                },
                selectedPeer = st.selectedPeer?.takeUnless { peer ->
                    WifiSavedDevices.sameDevice(
                        device,
                        WifiSavedDevice(peer.id, peer.name, peer.host, peer.port),
                    )
                },
                notice = "Dispositivo eliminado: ${device.name}.",
                error = null,
            )
        }
    }

    /** Envía a un dispositivo guardado usando su última dirección conocida. */
    fun selectSavedDevice(device: WifiSavedDevice) {
        if (device.host.isBlank() || device.port <= 0) {
            _state.update {
                it.copy(
                    error = "De «${device.name}» no hay dirección guardada todavía: " +
                        "pulsa «Buscar mis Quest» con «Recibir mapas» abierto en las Quest.",
                )
            }
            return
        }
        selectPeer(WifiPeer(device.name, device.host, device.port, device.id))
    }

    /** Al salir de la sección WiFi: servidor y búsqueda se apagan. */
    fun onLeaveSection() {
        stopReceiving()
        stopSearch()
    }

    fun selectPeer(peer: WifiPeer) {
        _state.update { it.copy(selectedPeer = peer, error = null, notice = null) }
        if (_state.value.pendingMap != null) sendTo(peer, code = null)
    }

    fun useManualAddress(address: String) {
        val parts = address.trim().split(":")
        val host = parts.getOrNull(0)?.trim().orEmpty()
        val port = parts.getOrNull(1)?.trim()?.toIntOrNull()
        if (host.isEmpty() || port == null || port !in 1..65535) {
            _state.update {
                it.copy(error = "Escribe la dirección como se ve en las Quest, por ejemplo 192.168.1.50:47821.")
            }
            return
        }
        val peer = WifiPeer("Quest ($host)", host, port)
        _state.update { it.copy(selectedPeer = peer, error = null) }
        viewModelScope.launch {
            _state.update { it.copy(busy = "Conectando con las Quest…") }
            try {
                val named = withContext(Dispatchers.IO) { WifiSender.probe(peer) }
                _state.update { it.copy(busy = null, selectedPeer = named) }
                rememberSeenPeer(named)
                if (_state.value.pendingMap != null) sendTo(named, code = null)
            } catch (e: Exception) {
                _state.update { it.copy(busy = null, error = e.message) }
            }
        }
    }

    /** Envía el mapa pendiente; si falta emparejar, pide el código. */
    fun sendTo(peer: WifiPeer, code: String?) {
        val pending = _state.value.pendingMap
        if (pending == null) {
            _state.update {
                it.copy(error = "Primero elige el mapa a enviar: créalo, ábrelo en Modificar o elige un .zip.")
            }
            return
        }
        val app = getApplication<Application>()
        viewModelScope.launch {
            try {
                var target = peer
                // Si el usuario teclea un código, se empareja de nuevo
                // siempre (antes, con un token guardado caducado, el código
                // se ignoraba y pedía el código en bucle sin conectar).
                var token: String? = if (code.isNullOrBlank()) {
                    WifiPairingStore.tokenFor(app, peer)
                } else {
                    null
                }
                if (token == null) {
                    if (code.isNullOrBlank()) {
                        _state.update { it.copy(needsCodeFor = peer, busy = null) }
                        return@launch
                    }
                    if (!WifiProtocol.isValidPairingCode(code.trim())) {
                        _state.update { it.copy(error = "El código son los 6 dígitos que se ven en las Quest.") }
                        return@launch
                    }
                    _state.update { it.copy(busy = "Emparejando con «${peer.name}»…", error = null) }
                    val paired = withContext(Dispatchers.IO) {
                        WifiSender.pair(peer, code.trim())
                    }
                    token = paired.token
                    target = paired.peer
                    val updated = WifiPairingStore.upsertDevice(
                        app,
                        WifiSavedDevice(
                            id = target.id,
                            name = target.name,
                            host = target.host,
                            port = target.port,
                            token = paired.token,
                            lastSeenEpochMs = System.currentTimeMillis(),
                        ),
                    )
                    _state.update {
                        it.copy(
                            needsCodeFor = null,
                            selectedPeer = target,
                            savedDevices = updated,
                        )
                    }
                }
                _state.update {
                    it.copy(busy = "Enviando «${pending.fileName}» a «${target.name}»…", progress = 0f, error = null)
                }
                val pairedToken = token ?: return@launch
                val result = withContext(Dispatchers.IO) {
                    WifiSender.upload(target, pairedToken, pending.fileName, pending.zipBytes) { p ->
                        _state.update { st -> st.copy(progress = p) }
                    }
                }
                TransferNotifier.alert(
                    app,
                    TransferAlerts.decide(
                        TransferAlerts.Side.SENT, TransferAlerts.Outcome.SUCCESS,
                        TransferNotifier.settings(app),
                        songTitle = result.title, artist = result.artist,
                    ),
                )
                _state.update {
                    it.copy(
                        busy = null,
                        progress = null,
                        notice = "Instalado en «${target.name}»: «${result.title}»" +
                            (if (result.artist.isNotBlank()) " de ${result.artist}" else "") +
                            ". Ya puedes jugarlo en Beat Saber.",
                    )
                }
            } catch (e: WifiSender.WifiNotPairedException) {
                // El token guardado ya no vale (p. ej. reinstaló la app):
                // se olvida y se pide el código otra vez; al teclearlo se
                // empareja de nuevo y se guarda el token nuevo.
                val updated = WifiPairingStore.clearToken(app, peer)
                _state.update {
                    it.copy(
                        busy = null, progress = null, needsCodeFor = peer,
                        savedDevices = updated,
                        error = "El emparejamiento guardado ya no vale. " +
                            "Escribe el código que se ve ahora en las Quest.",
                    )
                }
            } catch (e: Exception) {
                val message = e.message ?: "No se pudo enviar el mapa."
                TransferNotifier.alert(
                    app,
                    TransferAlerts.decide(
                        TransferAlerts.Side.SENT, TransferAlerts.Outcome.FAILURE,
                        TransferNotifier.settings(app), errorMessage = message,
                    ),
                )
                _state.update {
                    it.copy(busy = null, progress = null, error = message)
                }
            }
        }
    }

    fun submitCode(code: String) {
        val peer = _state.value.needsCodeFor ?: _state.value.selectedPeer ?: return
        sendTo(peer, code)
    }

    fun cancelCode() = _state.update { it.copy(needsCodeFor = null) }

    fun setNotificationsEnabled(enabled: Boolean) {
        val app = getApplication<Application>()
        TransferNotifier.setNotificationsEnabled(app, enabled)
        _state.update { it.copy(alertSettings = TransferNotifier.settings(app)) }
    }

    fun setNotificationSoundEnabled(enabled: Boolean) {
        val app = getApplication<Application>()
        TransferNotifier.setSoundEnabled(app, enabled)
        _state.update { it.copy(alertSettings = TransferNotifier.settings(app)) }
    }

    fun dismissError() = _state.update { it.copy(error = null) }
    fun dismissNotice() = _state.update { it.copy(notice = null) }

    override fun onCleared() {
        onLeaveSection()
        super.onCleared()
    }

    companion object {
        private const val SEARCH_TIMEOUT_MS = 12_000L
    }

    private fun displayName(uri: Uri): String? = try {
        getApplication<Application>().contentResolver.query(uri, null, null, null, null)?.use { c ->
            val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (i >= 0 && c.moveToFirst()) c.getString(i) else null
        }
    } catch (e: Exception) {
        null
    }
}
