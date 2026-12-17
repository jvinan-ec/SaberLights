package dev.saberlights.android

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import dev.saberlights.core.CoverCandidate
import dev.saberlights.core.CoverSearchLogic
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.UnknownHostException

/**
 * Buscador de carátulas en catálogos públicos, sin clave ni cuenta:
 * Deezer como fuente principal (cover_xl de 1000×1000) e iTunes Search
 * como respaldo. Solo se consulta al pulsar «Buscar carátula»; las
 * miniaturas se descargan al mostrarse y se guardan en una caché pequeña.
 * Llamar siempre desde un hilo de IO.
 */
object CoverSearchClient {

    private const val MAX_JSON_BYTES = 2 * 1024 * 1024
    private const val MAX_IMAGE_BYTES = 12 * 1024 * 1024
    private const val USER_AGENT = "SaberLights/0.12 (Android; buscador de caratulas)"

    /** Miniaturas ya descargadas (bytes), para no repetir peticiones. */
    private val thumbnailCache = object : LruCache<String, ByteArray>(6 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ByteArray): Int = value.size
    }

    /** JPEG 512×512 ya preparado, para no descargar dos veces al aplicar. */
    private val coverCache = object : LruCache<String, ByteArray>(4 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ByteArray): Int = value.size
    }

    /**
     * Busca en Deezer e iTunes y une los resultados. Si una fuente falla,
     * se usan los de la otra; solo se lanza error si fallan las dos.
     */
    fun search(title: String, artist: String): List<CoverCandidate> {
        require(title.isNotBlank() || artist.isNotBlank()) {
            "Escribe el título o el artista para buscar la carátula."
        }
        var deezer: List<CoverCandidate> = emptyList()
        var itunes: List<CoverCandidate> = emptyList()
        var deezerError: Exception? = null
        var itunesError: Exception? = null
        try {
            deezer = CoverSearchLogic.parseDeezer(getText(CoverSearchLogic.deezerUrl(title, artist)))
        } catch (e: Exception) {
            deezerError = e
        }
        try {
            itunes = CoverSearchLogic.parseItunes(getText(CoverSearchLogic.itunesUrl(title, artist)))
        } catch (e: Exception) {
            itunesError = e
        }
        val merged = CoverSearchLogic.merge(deezer, itunes)
        if (merged.isEmpty() && deezerError != null && itunesError != null) {
            throw IOException(friendly(deezerError, itunesError))
        }
        return merged
    }

    /** Miniatura de un resultado, con caché. Null si no se pudo descargar. */
    fun thumbnail(candidate: CoverCandidate): ByteArray? {
        thumbnailCache.get(candidate.thumbnailUrl)?.let { return it }
        val bytes = try {
            getBytes(candidate.thumbnailUrl, MAX_IMAGE_BYTES)
        } catch (e: Exception) {
            null
        } ?: return null
        if (decodeBounds(bytes) == null) return null
        thumbnailCache.put(candidate.thumbnailUrl, bytes)
        return bytes
    }

    /**
     * Descarga la imagen grande elegida y la deja como JPEG cuadrado de
     * 512×512 con recorte centrado (sin deformar). Si la URL grande falla,
     * se intenta la miniatura. Nada se escribe en el mapa hasta que esto
     * devuelve bytes válidos.
     */
    fun downloadAsCoverJpeg(candidate: CoverCandidate): ByteArray {
        coverCache.get(candidate.imageUrl)?.let { return it }
        val urls = listOf(candidate.imageUrl, candidate.thumbnailUrl).distinct()
        var lastError: Exception? = null
        for (url in urls) {
            try {
                val bytes = getBytes(url, MAX_IMAGE_BYTES)
                val jpeg = toSquareJpeg(bytes, 512)
                coverCache.put(candidate.imageUrl, jpeg)
                return jpeg
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw IOException(
            "No se pudo descargar la carátula elegida" +
                (lastError?.message?.let { ": $it" } ?: ".") +
                " La portada actual no se ha tocado."
        )
    }

    /** Recorte centrado a cuadrado y reescalado, guardado como JPEG. */
    internal fun toSquareJpeg(bytes: ByteArray, size: Int): ByteArray {
        val bounds = decodeBounds(bytes)
            ?: throw IOException("la imagen descargada no es válida")
        val sample = sampleSize(bounds.first, bounds.second, size * 2)
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            ?: throw IOException("la imagen descargada no es válida")
        try {
            val side = minOf(decoded.width, decoded.height)
            val x = (decoded.width - side) / 2
            val y = (decoded.height - side) / 2
            val square = Bitmap.createBitmap(decoded, x, y, side, side)
            val scaled = if (side == size) square
            else Bitmap.createScaledBitmap(square, size, size, true)
            val out = ByteArrayOutputStream()
            if (!scaled.compress(Bitmap.CompressFormat.JPEG, 90, out)) {
                throw IOException("no se pudo convertir la carátula a JPEG")
            }
            if (scaled !== square) scaled.recycle()
            if (square !== decoded) square.recycle()
            return out.toByteArray()
        } finally {
            decoded.recycle()
        }
    }

    private fun decodeBounds(bytes: ByteArray): Pair<Int, Int>? {
        if (bytes.isEmpty()) return null
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        return if (options.outWidth > 0 && options.outHeight > 0) {
            options.outWidth to options.outHeight
        } else null
    }

    private fun sampleSize(width: Int, height: Int, target: Int): Int {
        var sample = 1
        while (width / (sample * 2) >= target && height / (sample * 2) >= target) sample *= 2
        return sample
    }

    private fun friendly(a: Exception, b: Exception): String {
        val offline = listOf(a, b).any { it is UnknownHostException }
        return if (offline) {
            "Sin conexión: no se pudo buscar la carátula. Revisa el WiFi y reinténtalo."
        } else {
            "No se pudo buscar la carátula (Deezer: ${a.message ?: "error"}; " +
                "iTunes: ${b.message ?: "error"})."
        }
    }

    private fun getText(url: String): String =
        getBytes(url, MAX_JSON_BYTES).toString(Charsets.UTF_8)

    private fun getBytes(url: String, maxBytes: Int): ByteArray {
        if (!url.startsWith("https://", ignoreCase = true)) {
            throw IOException("URL no segura")
        }
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 20_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "application/json, image/*")
        }
        try {
            if (conn.responseCode !in 200..299) {
                throw IOException("el catálogo respondió ${conn.responseCode}")
            }
            val declared = conn.contentLengthLong
            if (declared > maxBytes) throw IOException("la respuesta es demasiado grande")
            conn.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(32 * 1024)
                var total = 0
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > maxBytes) throw IOException("la respuesta es demasiado grande")
                    out.write(buffer, 0, read)
                }
                if (total == 0) throw IOException("la respuesta llegó vacía")
                return out.toByteArray()
            }
        } finally {
            conn.disconnect()
        }
    }
}
