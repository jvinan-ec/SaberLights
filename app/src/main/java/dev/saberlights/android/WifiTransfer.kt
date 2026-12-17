package dev.saberlights.android

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import dev.saberlights.core.QuestDetection
import dev.saberlights.core.WifiHttp
import dev.saberlights.core.WifiProtocol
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
import java.util.concurrent.atomic.AtomicInteger

/** Un dispositivo SaberLights encontrado en la red local. */
data class WifiPeer(
    val name: String,
    val host: String,
    val port: Int,
) {
    val key: String get() = "$host:$port"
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

    fun receiverHashes(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_RECEIVER_HASHES, emptySet())?.toSet() ?: emptySet()

    fun addReceiverHash(context: Context, hash: String) {
        val updated = receiverHashes(context) + hash
        prefs(context).edit().putStringSet(KEY_RECEIVER_HASHES, updated).apply()
    }

    /** Token guardado para un receptor, buscado por nombre de dispositivo. */
    fun senderToken(context: Context, peerName: String): String? =
        senderTokens(context)[peerName]

    fun saveSenderToken(context: Context, peerName: String, token: String) {
        val updated = senderTokens(context) + (peerName to token)
        val encoded = updated.entries.joinToString("\n") {
            URLEncoder.encode(it.key, "UTF-8") + "=" + it.value
        }
        prefs(context).edit().putString(KEY_SENDER_TOKENS, encoded).apply()
    }

    fun pairedPeerNames(context: Context): Set<String> = senderTokens(context).keys

    private fun senderTokens(context: Context): Map<String, String> {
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

    /** Primera IPv4 de una interfaz activa no loopback (la de la WiFi). */
    fun localIpv4(): String? = try {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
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
        val socket = ServerSocket(0)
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
                    "\"name\":${WifiHttp.jsonString(deviceName)}}",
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

    /** Comprueba que en host:port hay un SaberLights recibiendo. */
    fun probe(peer: WifiPeer): String {
        val (status, body) = request(peer, "GET", WifiProtocol.PATH_INFO, null, emptyMap(), null)
        if (status != 200) throw IllegalStateException(errorFrom(body, status))
        return WifiHttp.jsonField(body, "name") ?: peer.name
    }

    /** Empareja con el código de 6 dígitos y devuelve el token a guardar. */
    fun pair(peer: WifiPeer, code: String): String {
        val payload = ("{\"code\":${WifiHttp.jsonString(code)}," +
            "\"device\":${WifiHttp.jsonString(WifiDeviceInfo.displayName())}}")
            .toByteArray(Charsets.UTF_8)
        val (status, body) = request(
            peer, "POST", WifiProtocol.PATH_PAIR, payload,
            mapOf("Content-Type" to "application/json"), null,
        )
        if (status != 200) throw IllegalStateException(errorFrom(body, status))
        return WifiHttp.jsonField(body, "token")
            ?.takeIf { WifiProtocol.isValidToken(it) }
            ?: throw IllegalStateException("Las Quest no devolvieron un emparejamiento válido.")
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
                socket.connect(InetSocketAddress(peer.host, peer.port), 8_000)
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
 */
class WifiDiscovery(private val context: Context) {
    private var listener: NsdManager.DiscoveryListener? = null
    private var multicastLock: WifiManager.MulticastLock? = null

    fun start(onPeer: (WifiPeer) -> Unit, onError: (String) -> Unit) {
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
        val discovery = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                onError("No se pudo buscar en la red; usa la IP manual de las Quest.")
            }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onServiceLost(serviceInfo: NsdServiceInfo) {}
            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                if (serviceInfo.serviceType?.contains("saberlights") != true) return
                nsd.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {}
                    override fun onServiceResolved(info: NsdServiceInfo) {
                        val host = info.host?.hostAddress ?: return
                        // No nos listamos a nosotros mismos.
                        if (host == WifiDeviceInfo.localIpv4()) return
                        onPeer(WifiPeer(info.serviceName ?: "SaberLights", host, info.port))
                    }
                })
            }
        }
        listener = discovery
        try {
            nsd.discoverServices(WifiProtocol.SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, discovery)
        } catch (e: Exception) {
            onError("No se pudo buscar en la red; usa la IP manual de las Quest.")
        }
    }

    fun stop() {
        listener?.let { l ->
            val nsd = context.getSystemService(Context.NSD_SERVICE) as? NsdManager
            runCatching { nsd?.stopServiceDiscovery(l) }
        }
        listener = null
        runCatching { multicastLock?.release() }
        multicastLock = null
    }
}
