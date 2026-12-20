package dev.saberlights.android

import dev.saberlights.core.LrclibResult
import dev.saberlights.core.LyricsLogic
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.UnknownHostException

/**
 * Busca la letra sincronizada en LRCLIB (gratuito, sin clave ni cuenta).
 * Solo se consulta cuando Jonathan activa la letra flotante o pulsa
 * «Buscar letra». La elección segura (duración que encaja con el MP3)
 * la hace [LyricsLogic.parseLrclib]. Llamar desde un hilo de IO.
 */
object LyricsClient {

    private const val MAX_JSON_BYTES = 2 * 1024 * 1024
    private const val USER_AGENT = "SaberLights/1.1 (Android; letra flotante)"

    fun search(title: String, artist: String, durationSec: Double): LrclibResult {
        require(title.isNotBlank()) { "Escribe el título para buscar la letra." }
        val json = try {
            getText(LyricsLogic.lrclibSearchUrl(title, artist))
        } catch (e: UnknownHostException) {
            throw IOException(
                "Sin conexión: no se pudo buscar la letra en LRCLIB. Revisa el WiFi " +
                    "o importa un .lrc / pega la letra a mano."
            )
        } catch (e: IOException) {
            throw IOException(
                "No se pudo buscar la letra en LRCLIB (${e.message ?: "error"}). " +
                    "Importa un .lrc o pega la letra a mano."
            )
        }
        return LyricsLogic.parseLrclib(json, title, artist, durationSec)
    }

    private fun getText(url: String): String {
        if (!url.startsWith("https://", ignoreCase = true)) {
            throw IOException("URL no segura")
        }
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 20_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "application/json")
        }
        try {
            if (conn.responseCode !in 200..299) {
                throw IOException("LRCLIB respondió ${conn.responseCode}")
            }
            val declared = conn.contentLengthLong
            if (declared > MAX_JSON_BYTES) throw IOException("la respuesta es demasiado grande")
            conn.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(32 * 1024)
                var total = 0
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > MAX_JSON_BYTES) {
                        throw IOException("la respuesta es demasiado grande")
                    }
                    out.write(buffer, 0, read)
                }
                if (total == 0) throw IOException("la respuesta llegó vacía")
                return out.toString(Charsets.UTF_8.name())
            }
        } finally {
            conn.disconnect()
        }
    }
}
