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
