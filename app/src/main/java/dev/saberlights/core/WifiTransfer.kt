package dev.saberlights.core

import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Protocolo de envío de mapas por WiFi entre dos SaberLights en la misma
 * red local (móvil → Quest). Lógica pura, sin Android, para poder probarla.
 *
 * Modelo de seguridad:
 * - El receptor solo escucha mientras su pantalla «Recibir mapas» está
 *   abierta, y cada vez genera un código de emparejamiento de 6 dígitos
 *   que caduca al cerrar el modo.
 * - La primera vez, el emisor teclea ese código; el receptor responde con
 *   un token aleatorio largo. El receptor guarda solo el hash SHA-256 del
 *   token; el emisor guarda el token en las preferencias privadas de la
 *   app, asociado al dispositivo. En envíos siguientes ya no hace falta
 *   el código.
 * - Sin código válido ni token emparejado no se acepta ningún mapa. El
 *   .zip recibido pasa por la misma validación de instalación de siempre
 *   (Info.dat en raíz, anti-zip-slip, límites, carpeta única) y nunca se
 *   ejecuta contenido recibido.
 * - Todo va en claro dentro de la WiFi de casa (sin cuentas ni nube): el
 *   código/token evita que otro dispositivo de la red instale mapas sin
 *   permiso, pero no cifra el tráfico.
 */
object WifiProtocol {
    /** Tipo de servicio mDNS/NSD con el que el receptor se anuncia. */
    const val SERVICE_TYPE = "_saberlights._tcp"

    /** Puerto fijo del receptor: la dirección guardada sigue valiendo entre sesiones. */
    const val RECEIVER_PORT = 47821

    const val PATH_INFO = "/info"
    const val PATH_PAIR = "/pair"
    const val PATH_UPLOAD = "/upload"

    const val HEADER_TOKEN = "x-saber-token"
    const val HEADER_FILE_NAME = "x-saber-file-name"
    const val HEADER_DEVICE = "x-saber-device"

    /** Tamaño máximo de un .zip de mapa aceptado por WiFi (100 MB). */
    const val MAX_ZIP_BYTES = 100L * 1024 * 1024

    /** Intentos de código permitidos por sesión de recepción. */
    const val MAX_PAIR_ATTEMPTS = 5

    private val random = SecureRandom()

    /** Código de emparejamiento de 6 dígitos, con ceros a la izquierda. */
    fun newPairingCode(): String = "%06d".format(random.nextInt(1_000_000))

    fun isValidPairingCode(code: String): Boolean =
        code.length == 6 && code.all { it.isDigit() }

    /** Comparación en tiempo constante para no filtrar el código por tiempos. */
    fun codesMatch(expected: String, given: String?): Boolean {
        if (given == null || !isValidPairingCode(given)) return false
        return MessageDigest.isEqual(
            expected.toByteArray(Charsets.UTF_8),
            given.toByteArray(Charsets.UTF_8),
        )
    }

    /** Token de emparejamiento: 32 bytes aleatorios en hexadecimal. */
    fun newPairingToken(): String {
        val bytes = ByteArray(32)
        random.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun isValidToken(token: String?): Boolean =
        token != null && token.length == 64 && token.all { it in '0'..'9' || it in 'a'..'f' }

    /** Hash que guarda el receptor; nunca guarda el token en claro. */
    fun tokenHash(token: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(token.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    fun tokenMatches(token: String?, storedHashes: Collection<String>): Boolean {
        if (!isValidToken(token)) return false
        val hash = tokenHash(token!!)
        return storedHashes.any {
            MessageDigest.isEqual(it.toByteArray(Charsets.UTF_8), hash.toByteArray(Charsets.UTF_8))
        }
    }

    /** Nombre de dispositivo presentable y seguro para anunciar/mostrar. */
    fun deviceDisplayName(raw: String?, isQuest: Boolean): String {
        val clean = raw.orEmpty()
            .replace(Regex("[\\p{Cntrl}]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(40)
        return when {
            clean.isNotEmpty() && isQuest && !clean.contains("Quest", ignoreCase = true) ->
                "$clean (Quest)"
            clean.isNotEmpty() -> clean
            isQuest -> "Mis Quest"
            else -> "Mi móvil"
        }
    }

    /** Valida el Content-Length de una subida antes de leer el cuerpo. */
    fun uploadSizeError(contentLength: Long?): String? = when {
        contentLength == null -> "Falta el tamaño del archivo."
        contentLength <= 0L -> "El archivo está vacío."
        contentLength > MAX_ZIP_BYTES ->
            "El mapa supera el máximo de ${MAX_ZIP_BYTES / (1024 * 1024)} MB para enviar por WiFi."
        else -> null
    }

    /** Nombre de carpeta sugerido a partir del nombre del .zip recibido. */
    fun folderNameFromFile(fileName: String?): String {
        val base = fileName.orEmpty()
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .removeSuffix(".zip")
            .removeSuffix(".ZIP")
            .trim()
        return base.ifEmpty { "Mapa recibido por WiFi" }.take(80)
    }
}

/** Petición HTTP mínima ya parseada (solo lo que usa el protocolo). */
data class WifiHttpRequest(
    val method: String,
    val path: String,
    val headers: Map<String, String>,
) {
    fun header(name: String): String? = headers[name.lowercase()]
    val contentLength: Long? get() = header("content-length")?.toLongOrNull()
}

/** Parseo de la cabecera HTTP/1.1 que manda el cliente de SaberLights. */
object WifiHttp {
    const val MAX_HEADER_BYTES = 16 * 1024

    fun parseRequestHead(head: String): WifiHttpRequest? {
        val lines = head.split("\r\n", "\n").filter { it.isNotEmpty() }
        if (lines.isEmpty()) return null
        val parts = lines.first().split(" ")
        if (parts.size < 2) return null
        val method = parts[0].uppercase()
        if (method != "GET" && method != "POST") return null
        val path = parts[1].substringBefore('?')
        if (!path.startsWith("/")) return null
        val headers = mutableMapOf<String, String>()
        for (line in lines.drop(1)) {
            val idx = line.indexOf(':')
            if (idx <= 0) continue
            headers[line.substring(0, idx).trim().lowercase()] =
                line.substring(idx + 1).trim()
        }
        return WifiHttpRequest(method, path, headers)
    }

    fun response(status: Int, reason: String, jsonBody: String): ByteArray {
        val body = jsonBody.toByteArray(Charsets.UTF_8)
        val head = "HTTP/1.1 $status $reason\r\n" +
            "Content-Type: application/json; charset=utf-8\r\n" +
            "Content-Length: ${body.size}\r\n" +
            "Connection: close\r\n\r\n"
        return head.toByteArray(Charsets.UTF_8) + body
    }

    /** Escapa una cadena para meterla en un JSON construido a mano. */
    fun jsonString(value: String): String = buildString {
        append('"')
        for (c in value) {
            when (c) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (c.code < 0x20) append("\\u%04x".format(c.code)) else append(c)
            }
        }
        append('"')
    }

    /** Lee un campo de texto simple de un JSON plano ({"code":"123456"}). */
    fun jsonField(json: String, field: String): String? {
        val regex = Regex("\"" + Regex.escape(field) + "\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"")
        val raw = regex.find(json)?.groupValues?.get(1) ?: return null
        return raw
            .replace("\\\"", "\"")
            .replace("\\\\", "\\")
            .replace("\\/", "/")
            .replace("\\n", "\n")
            .replace("\\r", "\r")
            .replace("\\t", "\t")
    }
}

/**
 * Dispositivo emparejado guardado en el emisor. [id] es un identificador
 * estable que el receptor genera una vez y anuncia por mDNS y en /info;
 * así el mismo Quest no se duplica aunque Android renombre el servicio
 * mDNS («Quest 3 (2)») o cambie su IP/puerto. En dispositivos guardados
 * por versiones antiguas [id] puede venir vacío y se identifica por
 * nombre normalizado o por IP.
 */
data class WifiSavedDevice(
    val id: String = "",
    val name: String,
    val host: String = "",
    val port: Int = 0,
    val token: String = "",
    val lastSeenEpochMs: Long = 0L,
) {
    /** Clave estable para listas y borrado. */
    val key: String get() = WifiSavedDevices.identityKey(this)
}

/** Lógica pura de la lista de dispositivos guardados: sin duplicados. */
object WifiSavedDevices {

    /** Quita el sufijo « (2)» que Android añade al renombrar un servicio mDNS. */
    fun normalizeName(name: String): String =
        name.trim().replace(Regex("""\s*\(\d+\)\s*\z"""), "").trim()

    fun identityKey(device: WifiSavedDevice): String = when {
        device.id.isNotBlank() -> "id:" + device.id
        normalizeName(device.name).isNotBlank() ->
            "name:" + normalizeName(device.name).lowercase()
        device.host.isNotBlank() -> "host:" + device.host
        else -> "name:"
    }

    /** ¿Son el mismo dispositivo físico? Por id, nombre normalizado o IP. */
    fun sameDevice(a: WifiSavedDevice, b: WifiSavedDevice): Boolean {
        if (a.id.isNotBlank() && b.id.isNotBlank()) return a.id == b.id
        val nameA = normalizeName(a.name).lowercase()
        val nameB = normalizeName(b.name).lowercase()
        if (nameA.isNotBlank() && nameA == nameB) return true
        return a.host.isNotBlank() && a.host == b.host
    }

    /**
     * Añade o actualiza un dispositivo sin duplicarlo: si ya existe el
     * mismo (id, nombre o IP), se fusiona quedándose con los datos más
     * recientes y sin perder id ni token si el nuevo dato viene vacío.
     */
    fun upsert(list: List<WifiSavedDevice>, device: WifiSavedDevice): List<WifiSavedDevice> {
        val clean = device.copy(name = normalizeName(device.name).ifBlank { device.name.trim() })
        val index = list.indexOfFirst { sameDevice(it, clean) }
        if (index < 0) return (list + clean).sortedBy { it.name.lowercase() }
        val old = list[index]
        val merged = WifiSavedDevice(
            id = clean.id.ifBlank { old.id },
            name = clean.name.ifBlank { old.name },
            host = clean.host.ifBlank { old.host },
            port = if (clean.port > 0) clean.port else old.port,
            token = clean.token.ifBlank { old.token },
            lastSeenEpochMs = maxOf(clean.lastSeenEpochMs, old.lastSeenEpochMs),
        )
        return list.toMutableList().apply { this[index] = merged }
            .sortedBy { it.name.lowercase() }
    }

    /**
     * Limpia duplicados ya guardados (p. ej. «Quest 3», «Quest 3 (2)» y
     * «Quest 3 (3)» de emparejamientos anteriores), conservando el token
     * y la dirección más recientes de cada dispositivo.
     */
    fun dedupe(list: List<WifiSavedDevice>): List<WifiSavedDevice> =
        list.sortedBy { it.lastSeenEpochMs }
            .fold(emptyList()) { acc, device -> upsert(acc, device) }

    fun remove(list: List<WifiSavedDevice>, key: String): List<WifiSavedDevice> =
        list.filterNot { it.key == key }

    /** Busca el guardado que corresponde a un dispositivo visto en la red. */
    fun find(
        list: List<WifiSavedDevice>,
        id: String = "",
        name: String = "",
        host: String = "",
    ): WifiSavedDevice? {
        val probe = WifiSavedDevice(id = id, name = name, host = host)
        return list.firstOrNull { sameDevice(it, probe) }
    }

    // Codificación sencilla para preferencias: campos separados por
    // tabulador con escape de % y saltos de línea, un dispositivo por línea.
    fun encode(list: List<WifiSavedDevice>): String = list.joinToString("\n") { d ->
        listOf(
            d.id, d.name, d.host, d.port.toString(), d.token,
            d.lastSeenEpochMs.toString(),
        ).joinToString("\t") { escape(it) }
    }

    fun decode(raw: String?): List<WifiSavedDevice> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.lineSequence().mapNotNull { line ->
            val fields = line.split("\t").map { unescape(it) }
            if (fields.size < 6 || fields[1].isBlank()) null
            else WifiSavedDevice(
                id = fields[0],
                name = fields[1],
                host = fields[2],
                port = fields[3].toIntOrNull() ?: 0,
                token = fields[4],
                lastSeenEpochMs = fields[5].toLongOrNull() ?: 0L,
            )
        }.toList()
    }

    private fun escape(value: String): String = value
        .replace("%", "%25").replace("\t", "%09")
        .replace("\n", "%0A").replace("\r", "%0D")

    private fun unescape(value: String): String = value
        .replace("%09", "\t").replace("%0A", "\n")
        .replace("%0D", "\r").replace("%25", "%")
}
