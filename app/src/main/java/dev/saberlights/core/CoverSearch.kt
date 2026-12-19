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
    /** Duración de la pista en el catálogo, si la fuente la da. */
    val durationSec: Double? = null,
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
                durationSec = track.int("duration")?.takeIf { it > 0 }?.toDouble(),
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
                durationSec = track.int("trackTimeMillis")?.takeIf { it > 0 }?.div(1000.0),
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

/** Datos con los que se busca sola la canción elegida en Crear. */
data class AutoCoverQuery(
    val title: String,
    val artist: String,
    val durationSec: Double = 0.0,
)

/**
 * Decisión pura de la carátula automática: solo se aplica sola si la
 * coincidencia es clara y segura. Título y artista deben encajar muy
 * bien (sin acentos ni «feat.»), la duración debe acompañar si el
 * catálogo la da, una versión distinta (remix, directo, karaoke…) no
 * vale para la original, y no puede haber otra canción distinta casi
 * igual de probable. Ante la duda devuelve null y no se toca nada:
 * Jonathan elige a mano en la ventana de carátula.
 */
object AutoCoverLogic {

    /**
     * Consulta desde lo que se sabe al elegir la canción: título/artista
     * leídos o de la sección Música y, si falta alguno, el nombre del
     * archivo («Artista - Título.mp3», con número de pista o coletillas
     * tipo «(official video)» fuera).
     */
    fun query(title: String, artist: String, fileName: String?, durationSec: Double): AutoCoverQuery {
        var t = cleanForSearch(title)
        var a = cleanForSearch(artist)
        if (t.isBlank() || a.isBlank()) {
            val stem = cleanForSearch(
                fileName.orEmpty().substringBeforeLast('.').replace('_', ' ')
            )
            val parts = stem.split(Regex("\\s+-\\s+"), limit = 2)
            if (parts.size == 2) {
                if (a.isBlank()) a = parts[0].trim()
                if (t.isBlank()) t = parts[1].trim()
            } else if (t.isBlank()) {
                t = stem
            }
        }
        return AutoCoverQuery(t, a, durationSec)
    }

    /**
     * La única coincidencia segura, o null. Con [manualEdited] (Jonathan
     * ya editó título/artista o eligió carátula a mano en esta canción)
     * nunca se aplica nada automático.
     */
    fun confidentMatch(
        query: AutoCoverQuery,
        candidates: List<CoverCandidate>,
        manualEdited: Boolean = false,
    ): CoverCandidate? {
        if (manualEdited) return null
        if (query.title.isBlank() || candidates.isEmpty()) return null
        val scored = candidates
            .mapNotNull { c -> score(query, c)?.let { c to it } }
            .sortedByDescending { it.second }
        val best = scored.firstOrNull() ?: return null
        if (best.second < 0.88) return null
        // Otra canción distinta casi igual de probable = duda, no se toca.
        // La misma canción en otro álbum/fuente no es duda.
        val rival = scored.drop(1).firstOrNull { (c, _) ->
            songKey(c.title, c.artist) != songKey(best.first.title, best.first.artist)
        }
        if (rival != null && best.second - rival.second < 0.07) return null
        return best.first
    }

    /** Puntuación 0..1 de un candidato, o null si queda descartado. */
    internal fun score(query: AutoCoverQuery, c: CoverCandidate): Double? {
        if (c.title.isBlank() || c.artist.isBlank()) return null
        if (versionMarkers(query.title) != versionMarkers(c.title)) return null
        val titleSim = similarity(baseTitle(query.title), baseTitle(c.title))
        if (titleSim < 0.86) return null
        var total = titleSim * 0.55
        var weight = 0.55
        if (query.artist.isNotBlank()) {
            val artistSim = similarity(primaryArtist(query.artist), primaryArtist(c.artist))
            if (artistSim < 0.75) return null
            total += artistSim * 0.35
            weight += 0.35
        } else if (titleSim < 0.98) {
            // Sin artista conocido solo vale el título exacto.
            return null
        }
        val dur = c.durationSec
        if (query.durationSec > 0 && dur != null && dur > 0) {
            val diff = kotlin.math.abs(query.durationSec - dur)
            if (diff > 20.0 && diff > query.durationSec * 0.15) return null
            val durSim = when {
                diff <= 3.0 -> 1.0
                diff <= 8.0 -> 0.9
                diff <= 15.0 -> 0.7
                else -> 0.45
            }
            total += durSim * 0.10
            weight += 0.10
        }
        return total / weight
    }

    private fun songKey(title: String, artist: String): String =
        normalize(baseTitle(title)) + "|" + normalize(primaryArtist(artist))

    /** Título sin «(feat. …)», «[remix]» ni coletillas de vídeo oficial. */
    internal fun baseTitle(s: String): String {
        var t = s.replace(Regex("\\([^)]*\\)|\\[[^]]*]"), " ")
        t = t.replace(Regex("(?i)\\b(feat|ft|featuring|con)\\b.*$"), " ")
        t = t.replace(
            Regex("(?i)\\b(official|oficial|video|audio|lyrics?|letra|hd|4k|remaster(ed)?|\\d{4})\\b"),
            " ",
        )
        return t.replace(Regex("\\s+"), " ").trim()
    }

    /** Artista principal, sin invitados ni segundos nombres. */
    internal fun primaryArtist(s: String): String {
        var a = s.replace(Regex("\\([^)]*\\)|\\[[^]]*]"), " ")
        a = a.split(Regex("(?i)\\b(feat|ft|featuring)\\b|&|,|\\bx\\b|\\by\\b"))[0]
        return a.replace(Regex("\\s+"), " ").trim()
    }

    /** Versiones que no son la canción original tal cual. */
    private fun versionMarkers(title: String): Set<String> {
        val n = " " + normalize(title) + " "
        val markers = listOf(
            "remix", "live", "directo", "acoustic", "acustico", "instrumental",
            "karaoke", "cover", "sped up", "slowed", "nightcore", "demo",
            "radio edit", "extended", "club mix", "unplugged",
        )
        return markers.filter { " $it " in n }.toSet()
    }

    /** Parecido 0..1: exacto, contención, palabras comunes y letras. */
    internal fun similarity(aRaw: String, bRaw: String): Double {
        val a = normalize(aRaw)
        val b = normalize(bRaw)
        if (a.isBlank() || b.isBlank()) return 0.0
        if (a == b) return 1.0
        val aWords = a.split(' ').toSet()
        val bWords = b.split(' ').toSet()
        val dice = 2.0 * aWords.intersect(bWords).size / (aWords.size + bWords.size)
        val lev = 1.0 - levenshtein(a, b).toDouble() / maxOf(a.length, b.length)
        val containment = if (a in b || b in a) {
            minOf(a.length, b.length).toDouble() / maxOf(a.length, b.length)
        } else 0.0
        return maxOf(dice, lev, containment * 0.95)
    }

    private fun levenshtein(a: String, b: String): Int {
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1)
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(cur[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
            }
            prev = cur
        }
        return prev[b.length]
    }

    /** Limpieza para buscar: sin número de pista ni coletillas de vídeo. */
    private fun cleanForSearch(s: String): String {
        var t = s.trim().replace('_', ' ')
        t = t.replace(Regex("^\\d{1,3}[\\s.\\-_]+"), "")
        t = t.replace(
            Regex("(?i)[\\(\\[][^)\\]]*\\b(official|oficial|video|audio|lyrics?|letra|hd|4k)\\b[^)\\]]*[\\)\\]]"),
            " ",
        )
        return t.replace(Regex("\\s+"), " ").trim()
    }

    private fun normalize(s: String): String =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()
}
