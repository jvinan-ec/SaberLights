package dev.saberlights.android

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import dev.saberlights.core.QuestDetection
import dev.saberlights.core.WifiHttp
import dev.saberlights.core.WifiProtocol
import dev.saberlights.core.WifiSavedDevice
import dev.saberlights.core.WifiSavedDevices
import dev.saberlights.core.map.MapPackage
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger

/** Un dispositivo SaberLights encontrado en la red local. */
data class WifiPeer(
    val name: String,
    val host: String,
    val port: Int,
    /** Identificador estable del receptor (vacío si es una versión antigua). */
    val id: String = "",
) {
    val key: String get() = if (id.isNotBlank()) "id:$id" else "$host:$port"

    /** ¿Es el mismo dispositivo que otro visto antes, aunque cambie puerto/nombre? */
    fun isSameDevice(other: WifiPeer): Boolean =
        WifiSavedDevices.sameDevice(
            WifiSavedDevice(id = id, name = name, host = host, port = port),
            WifiSavedDevice(id = other.id, name = other.name, host = other.host, port = other.port),
        )
}

/** Resultado de una instalación recibida por WiFi. */
data class WifiReceivedMap(
    val folderName: String,
    val title: String,
    val artist: String,
    val fromDevice: String,
)

/**
 * Emparejamientos guardados.
 *
 * En el receptor se guardan solo hashes SHA-256 de los tokens; en el
 * emisor, el token de cada dispositivo emparejado (preferencias privadas
 * de la app). El código de 6 dígitos nunca se guarda: vive solo mientras
 * la pantalla «Recibir mapas» está abierta.
 */
object WifiPairingStore {
    private const val PREFS = "saberlights"
    private const val KEY_RECEIVER_HASHES = "wifiReceiverTokenHashes"
    private const val KEY_SENDER_TOKENS = "wifiSenderTokens"
    private const val KEY_SAVED_DEVICES = "wifiSavedDevices"
    private const val KEY_DEVICE_ID = "wifiDeviceId"

    fun receiverHashes(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_RECEIVER_HASHES, emptySet())?.toSet() ?: emptySet()

    fun addReceiverHash(context: Context, hash: String) {
        val updated = receiverHashes(context) + hash
        prefs(context).edit().putStringSet(KEY_RECEIVER_HASHES, updated).apply()
    }

    /** Identificador estable de este dispositivo como receptor. */
    fun deviceId(context: Context): String {
        val existing = prefs(context).getString(KEY_DEVICE_ID, null)
        if (!existing.isNullOrBlank()) return existing
        val created = UUID.randomUUID().toString()
        prefs(context).edit().putString(KEY_DEVICE_ID, created).apply()
        return created
    }

    /**
     * Dispositivos emparejados guardados, ya sin duplicados. Migra el
     * formato antiguo (token por nombre, donde «Quest 3 (2)» creaba una
     * entrada nueva en cada emparejamiento) fusionando por nombre.
     */
    fun savedDevices(context: Context): List<WifiSavedDevice> {
        val stored = WifiSavedDevices.decode(prefs(context).getString(KEY_SAVED_DEVICES, null))
        val legacy = legacySenderTokens(context).map { (name, token) ->
            WifiSavedDevice(name = name, token = token)
        }
        val merged = WifiSavedDevices.dedupe(stored + legacy)
        if (merged != stored || legacy.isNotEmpty()) {
            persistDevices(context, merged)
            if (legacy.isNotEmpty()) {
                prefs(context).edit().remove(KEY_SENDER_TOKENS).apply()
            }
        }
        return merged
    }

    /** Guarda/actualiza un dispositivo sin duplicarlo; devuelve la lista nueva. */
    fun upsertDevice(context: Context, device: WifiSavedDevice): List<WifiSavedDevice> {
        val updated = WifiSavedDevices.upsert(savedDevices(context), device)
        persistDevices(context, updated)
        return updated
    }

    /** Elimina un dispositivo guardado (y su token); devuelve la lista nueva. */
    fun deleteDevice(context: Context, key: String): List<WifiSavedDevice> {
        val updated = WifiSavedDevices.remove(savedDevices(context), key)
        persistDevices(context, updated)
        return updated
    }

    /** Token guardado para un dispositivo visto en la red, si lo hay. */
    fun tokenFor(context: Context, peer: WifiPeer): String? =
        WifiSavedDevices.find(savedDevices(context), peer.id, peer.name, peer.host)
            ?.token?.takeIf { it.isNotBlank() }

    /** Olvida el token de un dispositivo que ya no lo acepta (reemparejar). */
    fun clearToken(context: Context, peer: WifiPeer): List<WifiSavedDevice> {
        val found = WifiSavedDevices.find(savedDevices(context), peer.id, peer.name, peer.host)
            ?: return savedDevices(context)
        return upsertDevice(context, found.copy(token = ""))
            .let { devices ->
                // upsert conserva el token si el nuevo viene vacío; aquí sí
                // hay que borrarlo, así que se persiste la lista a mano.
                val cleared = devices.map {
                    if (it.key == found.key) it.copy(token = "") else it
                }
                persistDevices(context, cleared)
                cleared
            }
    }

    private fun persistDevices(context: Context, devices: List<WifiSavedDevice>) {
        prefs(context).edit()
            .putString(KEY_SAVED_DEVICES, WifiSavedDevices.encode(devices))
            .apply()
    }

    private fun legacySenderTokens(context: Context): Map<String, String> {
        val raw = prefs(context).getString(KEY_SENDER_TOKENS, null) ?: return emptyMap()
        return raw.lineSequence().mapNotNull { line ->
            val idx = line.indexOf('=')
            if (idx <= 0) null
            else URLDecoder.decode(line.substring(0, idx), "UTF-8") to line.substring(idx + 1)
        }.toMap()
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

/** Nombre e IP local de este dispositivo para mostrarlos en pantalla. */
object WifiDeviceInfo {
    fun isQuest(): Boolean = QuestDetection.isQuest(
        Build.MANUFACTURER, Build.BRAND, Build.MODEL, Build.DEVICE, Build.PRODUCT,
    )

    fun displayName(): String =
        WifiProtocol.deviceDisplayName(Build.MODEL, isQuest())

    /** IPv4 de la WiFi (interfaz wlan primero; VPN/datos después). */
    fun localIpv4(): String? = try {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .sortedByDescending { it.name.startsWith("wlan") }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .firstOrNull { !it.isLoopbackAddress && !it.isLinkLocalAddress }
            ?.hostAddress
    } catch (e: Exception) {
        null
    }
}

/**
 * Servidor receptor temporal: escucha solo mientras la pantalla
 * «Recibir mapas» está abierta. Se anuncia por mDNS/NSD y también se
 * puede llegar por IP manual. Cada mapa aceptado se instala con
 * [CustomLevelsInstaller] (misma validación que la instalación automática).
 */
class WifiReceiverServer(
    private val context: Context,
    private val onReceived: (WifiReceivedMap) -> Unit,
    private val onError: (String) -> Unit,
) {
    val pairingCode: String = WifiProtocol.newPairingCode()
    val deviceName: String = WifiDeviceInfo.displayName()
    val deviceId: String = WifiPairingStore.deviceId(context)

    @Volatile
    var port: Int = 0
        private set

    private val running = AtomicBoolean(false)
    private val pairAttempts = AtomicInteger(0)
    private var serverSocket: ServerSocket? = null
    private var nsdManager: NsdManager? = null
    private var registrationListener: NsdManager.RegistrationListener? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private val executor = Executors.newCachedThreadPool { r ->
        Thread(r, "saberlights-wifi").apply { isDaemon = true }
    }

    /** Arranca el servidor; devuelve el puerto o lanza con mensaje claro. */
    fun start(): Int {
        check(running.compareAndSet(false, true)) { "El receptor ya está encendido." }
        // Puerto fijo para que la dirección guardada siga valiendo en la
        // siguiente sesión; si está ocupado, uno libre cualquiera.
        val socket = try {
            ServerSocket(WifiProtocol.RECEIVER_PORT)
        } catch (e: Exception) {
            ServerSocket(0)
        }
        serverSocket = socket
        port = socket.localPort
        registerNsd()
        executor.execute {
            while (running.get()) {
                val client = try {
                    socket.accept()
                } catch (e: Exception) {
                    break
                }
                executor.execute { handle(client) }
            }
        }
        return port
    }

    fun stop() {
        if (!running.compareAndSet(true, false)) return
        runCatching { serverSocket?.close() }
        serverSocket = null
        registrationListener?.let { listener ->
            runCatching { nsdManager?.unregisterService(listener) }
        }
        registrationListener = null
        runCatching { multicastLock?.release() }
        multicastLock = null
        executor.shutdownNow()
    }

    private fun registerNsd() {
        try {
            // En algunos Android el mDNS necesita el bloqueo multicast de la
            // WiFi para recibir respuestas; sin él queda la IP manual.
            val wifi = context.applicationContext
                .getSystemService(Context.WIFI_SERVICE) as? WifiManager
            multicastLock = wifi?.createMulticastLock("saberlights-wifi")?.apply {
                setReferenceCounted(false)
                acquire()
            }
            val nsd = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
            nsdManager = nsd
            val info = NsdServiceInfo().apply {
                serviceName = deviceName
                serviceType = WifiProtocol.SERVICE_TYPE
                port = this@WifiReceiverServer.port
                // Id estable: aunque Android renombre el servicio a
                // «Nombre (2)», el móvil reconoce que son las mismas Quest.
                setAttribute("id", deviceId)
                setAttribute("name", deviceName)
            }
            val listener = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {}
                override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
                override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {}
                override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
            }
            registrationListener = listener
            nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (e: Exception) {
            // Sin anuncio mDNS sigue funcionando la IP manual.
        }
    }

    private fun handle(client: Socket) {
        try {
            client.soTimeout = 120_000
            val input = BufferedInputStream(client.getInputStream())
            val head = readHead(input) ?: return
            val request = WifiHttp.parseRequestHead(head)
            val out = client.getOutputStream()
            if (request == null) {
                out.write(errorJson(400, "Bad Request", "Petición no válida."))
                return
            }
            when {
                request.method == "GET" && request.path == WifiProtocol.PATH_INFO -> {
                    out.write(
                        WifiHttp.response(
                            200, "OK",
                            "{\"app\":\"SaberLights\",\"name\":${WifiHttp.jsonString(deviceName)}," +
                                "\"id\":${WifiHttp.jsonString(deviceId)}," +
                                "\"quest\":${WifiDeviceInfo.isQuest()}}",
                        )
                    )
                }
                request.method == "POST" && request.path == WifiProtocol.PATH_PAIR ->
                    handlePair(request, input, out)
                request.method == "POST" && request.path == WifiProtocol.PATH_UPLOAD ->
                    handleUpload(request, input, out)
                else -> out.write(errorJson(404, "Not Found", "Ruta no válida."))
            }
            out.flush()
        } catch (e: Exception) {
            // Un cliente que se va a mitad no debe tumbar el receptor.
        } finally {
            runCatching { client.close() }
        }
    }

    private fun handlePair(
        request: dev.saberlights.core.WifiHttpRequest,
        input: BufferedInputStream,
        out: java.io.OutputStream,
    ) {
        val length = request.contentLength ?: 0L
        if (length <= 0 || length > 4096) {
            out.write(errorJson(400, "Bad Request", "Petición de emparejamiento no válida."))
            return
        }
        val body = readExactly(input, length.toInt()).toString(Charsets.UTF_8)
        val code = WifiHttp.jsonField(body, "code")
        if (pairAttempts.get() >= WifiProtocol.MAX_PAIR_ATTEMPTS) {
            out.write(
                errorJson(
                    429, "Too Many Requests",
                    "Demasiados intentos. Cierra y vuelve a abrir «Recibir mapas» para un código nuevo.",
                )
            )
            return
        }
        if (!WifiProtocol.codesMatch(pairingCode, code)) {
            pairAttempts.incrementAndGet()
            out.write(errorJson(403, "Forbidden", "Código incorrecto. Mira el código en las Quest."))
            return
        }
        val token = WifiProtocol.newPairingToken()
        WifiPairingStore.addReceiverHash(context, WifiProtocol.tokenHash(token))
        out.write(
            WifiHttp.response(
                200, "OK",
                "{\"token\":${WifiHttp.jsonString(token)}," +
                    "\"name\":${WifiHttp.jsonString(deviceName)}," +
                    "\"id\":${WifiHttp.jsonString(deviceId)}}",
            )
        )
    }

    private fun handleUpload(
        request: dev.saberlights.core.WifiHttpRequest,
        input: BufferedInputStream,
        out: java.io.OutputStream,
    ) {
        val token = request.header(WifiProtocol.HEADER_TOKEN)
        if (!WifiProtocol.tokenMatches(token, WifiPairingStore.receiverHashes(context))) {
            out.write(
                errorJson(
                    403, "Forbidden",
                    "Dispositivo no emparejado. Empareja primero con el código de las Quest.",
                )
            )
            return
        }
        WifiProtocol.uploadSizeError(request.contentLength)?.let { problem ->
            out.write(errorJson(413, "Payload Too Large", problem))
            return
        }
        val bytes = readExactly(input, request.contentLength!!.toInt())
        if (bytes.size.toLong() != request.contentLength) {
            out.write(errorJson(400, "Bad Request", "El envío llegó incompleto. Inténtalo otra vez."))
            return
        }
        try {
            // Título/artista para la confirmación; fromZip también valida
            // que hay Info.dat y pone límites antes de tocar CustomLevels.
            val info = MapPackage.fromZip(bytes).readInfo()
            val folder = WifiProtocol.folderNameFromFile(
                request.header(WifiProtocol.HEADER_FILE_NAME)
                    ?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrNull() }
            )
            val result = CustomLevelsInstaller.install(context, bytes, folder)
            val received = WifiReceivedMap(
                folderName = result.folderName,
                title = info.songName,
                artist = info.songAuthor,
                fromDevice = request.header(WifiProtocol.HEADER_DEVICE)
                    ?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrNull() }
                    .orEmpty(),
            )
            onReceived(received)
            out.write(
                WifiHttp.response(
                    200, "OK",
                    "{\"folder\":${WifiHttp.jsonString(result.folderName)}," +
                        "\"title\":${WifiHttp.jsonString(info.songName)}," +
                        "\"artist\":${WifiHttp.jsonString(info.songAuthor)}}",
                )
            )
        } catch (e: Exception) {
            val message = e.message ?: "No se pudo instalar el mapa recibido."
            onError(message)
            out.write(errorJson(422, "Unprocessable Entity", message))
        }
    }

    /** Lee la cabecera HTTP hasta la línea en blanco, con límite de tamaño. */
    private fun readHead(input: BufferedInputStream): String? {
        val buffer = ByteArrayOutputStream()
        var matched = 0
        while (buffer.size() < WifiHttp.MAX_HEADER_BYTES) {
            val b = input.read()
            if (b < 0) break
            buffer.write(b)
            matched = when {
                b == '\r'.code && (matched == 0 || matched == 2) -> matched + 1
                b == '\n'.code && (matched == 1 || matched == 3) -> matched + 1
                b == '\n'.code && matched == 0 -> 4 // cabecera con \n\n
                else -> 0
            }
            if (matched >= 4) break
        }
        if (buffer.size() == 0) return null
        return buffer.toString(Charsets.UTF_8.name())
    }

    private fun readExactly(input: BufferedInputStream, length: Int): ByteArray {
        val bytes = ByteArray(length)
        var read = 0
        while (read < length) {
            val n = input.read(bytes, read, length - read)
            if (n < 0) break
            read += n
        }
        return if (read == length) bytes else bytes.copyOf(read)
    }

    private fun errorJson(status: Int, reason: String, message: String): ByteArray =
        WifiHttp.response(status, reason, "{\"error\":${WifiHttp.jsonString(message)}}")
}

/** Cliente emisor: empareja (si hace falta) y sube el .zip con progreso. */
object WifiSender {

    /**
     * Comprueba que en host:port hay un SaberLights recibiendo y devuelve
     * el dispositivo con su nombre e id reales.
     */
    fun probe(peer: WifiPeer): WifiPeer {
        val (status, body) = request(peer, "GET", WifiProtocol.PATH_INFO, null, emptyMap(), null)
        if (status != 200) throw IllegalStateException(errorFrom(body, status))
        return peer.copy(
            name = WifiHttp.jsonField(body, "name") ?: peer.name,
            id = WifiHttp.jsonField(body, "id") ?: peer.id,
        )
    }

    /** Resultado de emparejar: token a guardar y dispositivo identificado. */
    data class PairResult(val token: String, val peer: WifiPeer)

    /** Empareja con el código de 6 dígitos y devuelve el token a guardar. */
    fun pair(peer: WifiPeer, code: String): PairResult {
        val payload = ("{\"code\":${WifiHttp.jsonString(code)}," +
            "\"device\":${WifiHttp.jsonString(WifiDeviceInfo.displayName())}}")
            .toByteArray(Charsets.UTF_8)
        val (status, body) = request(
            peer, "POST", WifiProtocol.PATH_PAIR, payload,
            mapOf("Content-Type" to "application/json"), null,
        )
        if (status != 200) throw IllegalStateException(errorFrom(body, status))
        val token = WifiHttp.jsonField(body, "token")
            ?.takeIf { WifiProtocol.isValidToken(it) }
            ?: throw IllegalStateException("Las Quest no devolvieron un emparejamiento válido.")
        return PairResult(
            token = token,
            peer = peer.copy(
                name = WifiHttp.jsonField(body, "name") ?: peer.name,
                id = WifiHttp.jsonField(body, "id") ?: peer.id,
            ),
        )
    }

    /**
     * Sube el .zip del mapa. [onProgress] recibe 0f..1f mientras se envía;
     * al terminar, las Quest confirman la instalación (o el error).
     */
    fun upload(
        peer: WifiPeer,
        token: String,
        fileName: String,
        zipBytes: ByteArray,
        onProgress: (Float) -> Unit,
    ): WifiReceivedMap {
        val headers = mapOf(
            WifiProtocol.HEADER_TOKEN to token,
            WifiProtocol.HEADER_FILE_NAME to URLEncoder.encode(fileName, "UTF-8"),
            WifiProtocol.HEADER_DEVICE to URLEncoder.encode(WifiDeviceInfo.displayName(), "UTF-8"),
            "Content-Type" to "application/zip",
        )
        val (status, body) = request(
            peer, "POST", WifiProtocol.PATH_UPLOAD, zipBytes, headers, onProgress,
        )
        if (status == 403) {
            throw WifiNotPairedException(errorFrom(body, status))
        }
        if (status != 200) throw IllegalStateException(errorFrom(body, status))
        return WifiReceivedMap(
            folderName = WifiHttp.jsonField(body, "folder") ?: "",
            title = WifiHttp.jsonField(body, "title") ?: fileName,
            artist = WifiHttp.jsonField(body, "artist") ?: "",
            fromDevice = peer.name,
        )
    }

    class WifiNotPairedException(message: String) : Exception(message)

    private fun request(
        peer: WifiPeer,
        method: String,
        path: String,
        body: ByteArray?,
        headers: Map<String, String>,
        onProgress: ((Float) -> Unit)?,
    ): Pair<Int, String> {
        Socket().use { socket ->
            try {
                socket.connect(InetSocketAddress(peer.host, peer.port), if (onProgress == null) 5_000 else 8_000)
            } catch (e: Exception) {
                throw IllegalStateException(
                    "No se pudo conectar con «${peer.name}». Comprueba que el móvil y las Quest " +
                        "están en la misma WiFi y que en las Quest está abierto «Recibir mapas»."
                )
            }
            socket.soTimeout = 120_000
            val out = socket.getOutputStream()
            val head = buildString {
                append("$method $path HTTP/1.1\r\n")
                append("Host: ${peer.host}:${peer.port}\r\n")
                append("Connection: close\r\n")
                if (body != null) append("Content-Length: ${body.size}\r\n")
                headers.forEach { (k, v) -> append("$k: $v\r\n") }
                append("\r\n")
            }
            out.write(head.toByteArray(Charsets.UTF_8))
            if (body != null) {
                var sent = 0
                while (sent < body.size) {
                    val chunk = minOf(64 * 1024, body.size - sent)
                    out.write(body, sent, chunk)
                    sent += chunk
                    onProgress?.invoke(sent.toFloat() / body.size)
                }
            }
            out.flush()
            val response = socket.getInputStream().readBytes().toString(Charsets.UTF_8)
            val status = response.lineSequence().firstOrNull()
                ?.split(" ")?.getOrNull(1)?.toIntOrNull()
                ?: throw IllegalStateException("Respuesta no válida de «${peer.name}».")
            val responseBody = response.substringAfter("\r\n\r\n", "")
            return status to responseBody
        }
    }

    private fun errorFrom(body: String, status: Int): String =
        WifiHttp.jsonField(body, "error") ?: "Las Quest respondieron con error $status."
}

/**
 * Descubrimiento de receptores por mDNS/NSD. Si la red no deja pasar
 * mDNS (algunos routers aíslan clientes), queda la IP manual.
 *
 * Android solo resuelve un servicio cada vez: si se lanzan varias
 * resoluciones a la vez, casi todas fallan con ALREADY_ACTIVE y el
 * dispositivo nunca aparece. Por eso las resoluciones van en cola, una
 * a una, con un reintento si fallan.
 */
class WifiDiscovery(private val context: Context) {
    private var listener: NsdManager.DiscoveryListener? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private val resolveQueue = ConcurrentLinkedQueue<NsdServiceInfo>()
    private val resolving = AtomicBoolean(false)
    @Volatile private var active = false
    private var onPeerCallback: ((WifiPeer) -> Unit)? = null
    private var onPeerLostCallback: ((String) -> Unit)? = null

    fun start(
        onPeer: (WifiPeer) -> Unit,
        onPeerLost: (String) -> Unit = {},
        onError: (String) -> Unit,
    ) {
        stop()
        val nsd = context.getSystemService(Context.NSD_SERVICE) as? NsdManager
        if (nsd == null) {
            onError("Este dispositivo no permite buscar por la red; usa la IP manual.")
            return
        }
        try {
            val wifi = context.applicationContext
                .getSystemService(Context.WIFI_SERVICE) as? WifiManager
            multicastLock = wifi?.createMulticastLock("saberlights-wifi-search")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        } catch (e: Exception) {
            // Sin bloqueo multicast la búsqueda puede no ver respuestas.
        }
        active = true
        onPeerCallback = onPeer
        onPeerLostCallback = onPeerLost
        val discovery = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                onError("No se pudo buscar en la red; usa la IP manual de las Quest.")
            }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                // Quitar de la lista el anuncio que ya no existe (p. ej. el
                // puerto viejo de la sesión anterior).
                serviceInfo.serviceName?.let { name -> onPeerLostCallback?.invoke(name) }
            }
            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                if (serviceInfo.serviceType?.contains("saberlights") != true) return
                resolveQueue.add(serviceInfo)
                pumpResolveQueue(nsd)
            }
        }
        listener = discovery
        try {
            nsd.discoverServices(WifiProtocol.SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, discovery)
        } catch (e: Exception) {
            onError("No se pudo buscar en la red; usa la IP manual de las Quest.")
        }
    }

    private fun pumpResolveQueue(nsd: NsdManager) {
        if (!resolving.compareAndSet(false, true)) return
        val next = resolveQueue.poll()
        if (next == null) {
            resolving.set(false)
            return
        }
        resolveOne(nsd, next, attempt = 0)
    }

    private fun resolveOne(nsd: NsdManager, info: NsdServiceInfo, attempt: Int) {
        val listener = object : NsdManager.ResolveListener {
            override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                if (active && attempt < 2) {
                    // Reintento breve: ALREADY_ACTIVE y fallos pasajeros de
                    // mDNS son frecuentes justo al empezar a buscar.
                    Thread {
                        Thread.sleep(600)
                        if (active) resolveOne(nsd, serviceInfo, attempt + 1)
                        else finishResolve(nsd)
                    }.apply { isDaemon = true }.start()
                } else {
                    finishResolve(nsd)
                }
            }

            override fun onServiceResolved(resolved: NsdServiceInfo) {
                try {
                    val host = ipv4Of(resolved)
                    if (host != null && host != WifiDeviceInfo.localIpv4()) {
                        val attrs = resolved.attributes ?: emptyMap()
                        val id = attrs["id"]?.toString(Charsets.UTF_8).orEmpty()
                        val realName = attrs["name"]?.toString(Charsets.UTF_8)
                            ?: WifiSavedDevices.normalizeName(resolved.serviceName ?: "SaberLights")
                        onPeerCallback?.invoke(
                            WifiPeer(realName, host, resolved.port, id)
                        )
                    }
                } finally {
                    finishResolve(nsd)
                }
            }
        }
        try {
            @Suppress("DEPRECATION")
            nsd.resolveService(info, listener)
        } catch (e: Exception) {
            finishResolve(nsd)
        }
    }

    private fun finishResolve(nsd: NsdManager) {
        resolving.set(false)
        if (active) pumpResolveQueue(nsd)
    }

    private fun ipv4Of(info: NsdServiceInfo): String? {
        if (Build.VERSION.SDK_INT >= 34) {
            info.hostAddresses.firstOrNull { it is Inet4Address }?.hostAddress
                ?.let { return it }
        }
        @Suppress("DEPRECATION")
        return info.host?.hostAddress
    }

    fun stop() {
        active = false
        resolveQueue.clear()
        resolving.set(false)
        listener?.let { l ->
            val nsd = context.getSystemService(Context.NSD_SERVICE) as? NsdManager
            runCatching { nsd?.stopServiceDiscovery(l) }
        }
        listener = null
        onPeerCallback = null
        onPeerLostCallback = null
        runCatching { multicastLock?.release() }
        multicastLock = null
    }
}
