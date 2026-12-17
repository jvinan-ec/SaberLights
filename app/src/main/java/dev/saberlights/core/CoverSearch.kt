package dev.saberlights.core

import dev.saberlights.core.json.Json
import dev.saberlights.core.json.JsonObject
import java.net.URLEncoder
import java.text.Normalizer

/** Una carátula encontrada en un catálogo musical público. */
data class CoverCandidate(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val source: String,
    val thumbnailUrl: String,
    val imageUrl: String,
)

/**
 * Lógica pura del buscador de carátulas: consultas y parseo de las APIs
 * públicas de Deezer e iTunes, sin clave ni cuenta. La red vive en
 * android/CoverSearchClient.
 */
object CoverSearchLogic {

    const val SOURCE_DEEZER = "Deezer"
    const val SOURCE_ITUNES = "iTunes"
    const val MAX_RESULTS = 24

    /** Consulta Deezer con campos track/artist cuando ambos se conocen. */
    fun deezerUrl(title: String, artist: String, limit: Int = MAX_RESULTS): String {
        val t = clean(title)
        val a = clean(artist)
        val q = when {
            t.isNotEmpty() && a.isNotEmpty() -> "track:\"$t\" artist:\"$a\""
            t.isNotEmpty() -> t
            else -> a
        }
        return "https://api.deezer.com/search?limit=${limit.coerceIn(1, 100)}&q=${encode(q)}"
    }

    /** Consulta iTunes Search (media=music, entity=song). */
    fun itunesUrl(title: String, artist: String, limit: Int = MAX_RESULTS): String {
        val term = listOf(clean(artist), clean(title)).filter { it.isNotEmpty() }.joinToString(" ")
        return "https://itunes.apple.com/search?term=${encode(term)}" +
            "&media=music&entity=song&limit=${limit.coerceIn(1, 200)}"
    }

    fun parseDeezer(text: String): List<CoverCandidate> {
        val root = Json.parseObject(text)
        if (root.obj("error") != null) return emptyList()
        val data = root.array("data") ?: return emptyList()
        return data.mapNotNull { item ->
            val track = item as? JsonObject ?: return@mapNotNull null
            val album = track.obj("album") ?: return@mapNotNull null
            val image = album.string("cover_xl")?.takeIf { it.isNotBlank() }
                ?: album.string("cover_big")?.takeIf { it.isNotBlank() }
                ?: album.string("cover_medium")?.takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            val thumb = album.string("cover_medium")?.takeIf { it.isNotBlank() }
                ?: album.string("cover")?.takeIf { it.isNotBlank() }
                ?: image
            CoverCandidate(
                id = "deezer-${track.int("id") ?: image.hashCode()}",
                title = track.string("title").orEmpty(),
                artist = track.obj("artist")?.string("name").orEmpty(),
                album = album.string("title").orEmpty(),
                source = SOURCE_DEEZER,
                thumbnailUrl = https(thumb),
                imageUrl = https(image),
            )
        }
    }

    fun parseItunes(text: String): List<CoverCandidate> {
        val root = Json.parseObject(text)
        val results = root.array("results") ?: return emptyList()
        return results.mapNotNull { item ->
            val track = item as? JsonObject ?: return@mapNotNull null
            val artwork = track.string("artworkUrl100")?.takeIf { it.isNotBlank() }
                ?: track.string("artworkUrl60")?.takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            CoverCandidate(
                id = "itunes-${track.int("trackId") ?: artwork.hashCode()}",
                title = track.string("trackName").orEmpty(),
                artist = track.string("artistName").orEmpty(),
                album = track.string("collectionName").orEmpty(),
                source = SOURCE_ITUNES,
                thumbnailUrl = https(artwork),
                imageUrl = https(itunesArtworkAtSize(artwork, 600)),
            )
        }
    }

    /**
     * La API de iTunes devuelve artworkUrl100; el CDN sirve el mismo arte a
     * mayor tamaño cambiando el segmento 100x100 de la URL. Si el formato
     * no encaja, se devuelve la URL original.
     */
    fun itunesArtworkAtSize(url: String, size: Int): String {
        val s = size.coerceIn(30, 3000)
        return url.replace(Regex("""/\d+x\d+(bb)?(?=\.(jpg|png))"""), "/${s}x${s}$1")
    }

    /** Une fuentes, quita duplicados por imagen/álbum+artista y limita. */
    fun merge(vararg lists: List<CoverCandidate>, limit: Int = MAX_RESULTS): List<CoverCandidate> {
        val seenImages = HashSet<String>()
        val seenAlbums = HashSet<String>()
        val out = ArrayList<CoverCandidate>()
        // Intercalar fuentes para que el respaldo también se vea si la
        // principal devuelve muchos resultados parecidos.
        val max = lists.maxOfOrNull { it.size } ?: 0
        for (i in 0 until max) {
            for (list in lists) {
                val c = list.getOrNull(i) ?: continue
                val imageKey = c.imageUrl.lowercase()
                val albumKey = normalize("${c.artist}|${c.album}")
                if (imageKey in seenImages) continue
                if (c.album.isNotBlank() && albumKey in seenAlbums) continue
                seenImages += imageKey
                if (c.album.isNotBlank()) seenAlbums += albumKey
                out += c
                if (out.size >= limit) return out
            }
        }
        return out
    }

    /**
     * Nombre seguro del archivo de portada a escribir (siempre .jpg, porque
     * la imagen elegida se guarda como JPEG 512×512). Conserva la base del
     * nombre declarado en Info.dat si es un nombre simple; si no declara
     * portada o el nombre es raro, usa cover.jpg.
     */
    fun coverFileName(declared: String?): String {
        val raw = declared?.trim().orEmpty().replace('\\', '/')
        val base = raw.substringAfterLast('/')
        if (base.isBlank() || base == "." || base == "..") return "cover.jpg"
        val stem = base.substringBeforeLast('.', base)
            .replace(Regex("[^\\p{L}\\p{N} ._-]"), "")
            .trim()
            .trim('.')
        if (stem.isBlank()) return "cover.jpg"
        return "${stem.take(60)}.jpg"
    }

    private fun clean(s: String): String = s.trim().replace(Regex("\\s+"), " ")

    private fun encode(s: String): String =
        URLEncoder.encode(s, Charsets.UTF_8.name()).replace("+", "%20")

    private fun https(url: String): String =
        if (url.startsWith("http://", ignoreCase = true)) "https://" + url.substring(7) else url

    private fun normalize(s: String): String =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()
}
