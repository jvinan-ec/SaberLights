package dev.saberlights.core

/**
 * Una canción de la biblioteca del dispositivo (sección «Música»).
 *
 * Solo guarda lo que se lee barato al escanear las carpetas elegidas en
 * Ajustes → Biblioteca: nombre de archivo, formato y carpeta. El título y el
 * artista salen del nombre («Artista - Título.mp3»); duración, álbum y
 * carátula se leen bajo demanda al mostrar la fila, porque abrir los
 * metadatos de miles de archivos en el escaneo sería lentísimo.
 */
data class MusicTrack(
    /** URI del documento (SAF) en texto, para poder guardarla en disco. */
    val uri: String,
    val fileName: String,
    val title: String,
    val artist: String? = null,
    /** Formato en mayúsculas: MP3, OGG, M4A, WAV, FLAC… */
    val format: String,
    /** Carpeta que contiene el archivo, relativa a la carpeta elegida. */
    val folder: String = "",
) {
    /** Clave de ordenación alfabética, calculada una sola vez. */
    val sortKey: String by lazy { LibraryLogic.normalize(title) }

    /** Texto donde busca el buscador, calculado una sola vez. */
    val searchText: String by lazy {
        LibraryLogic.normalize(listOf(title, artist ?: "", fileName, folder).joinToString(" "))
    }
}

/** Conteos de la biblioteca para Ajustes → Biblioteca y la sección «Música». */
data class MusicCounts(val folders: Int, val tracks: Int)

/**
 * Lógica pura de la biblioteca de música del dispositivo: formatos
 * admitidos, título/artista desde el nombre, ordenación, buscador, índice
 * alfabético y guardado/carga de la lista escaneada. Sin Android, para
 * poder probarla en el PC.
 */
object MusicLibraryLogic {

    /**
     * Extensiones que la app sabe decodificar con los decodificadores de
     * Android (MediaExtractor/MediaCodec): mp3, ogg/egg/opus, m4a/aac, wav
     * y flac. Es la misma lista que acepta «Crear mapas».
     */
    val SUPPORTED_EXTENSIONS: Set<String> =
        setOf("mp3", "ogg", "egg", "opus", "m4a", "aac", "wav", "flac")

    /** Tipos MIME de audio admitidos, por si el archivo no lleva extensión. */
    private val MIME_FORMATS: Map<String, String> = mapOf(
        "audio/mpeg" to "MP3",
        "audio/mp3" to "MP3",
        "audio/ogg" to "OGG",
        "application/ogg" to "OGG",
        "audio/opus" to "OPUS",
        "audio/mp4" to "M4A",
        "audio/x-m4a" to "M4A",
        "audio/aac" to "AAC",
        "audio/wav" to "WAV",
        "audio/x-wav" to "WAV",
        "audio/flac" to "FLAC",
        "audio/x-flac" to "FLAC",
    )

    /**
     * Formato de un archivo por su nombre (y su MIME si el nombre no aclara),
     * en mayúsculas, o null si no es audio que la app sepa decodificar.
     */
    fun formatOf(fileName: String, mimeType: String? = null): String? {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        if (ext in SUPPORTED_EXTENSIONS) return ext.uppercase()
        // Con extensión conocida pero no admitida (p. ej. .wma) no se cuela
        // por el MIME; solo se mira el MIME si el nombre no trae extensión.
        if (ext.isNotEmpty() && ext.length <= 5 && '.' in fileName) return null
        return mimeType?.lowercase()?.let { MIME_FORMATS[it] }
    }

    fun isSupportedAudio(fileName: String, mimeType: String? = null): Boolean =
        formatOf(fileName, mimeType) != null

    /**
     * Título y artista desde el nombre de archivo: «Artista - Título.mp3»
     * se parte por el primer « - »; sin guion, todo es título. Los guiones
     * bajos se vuelven espacios, como en «Crear mapas».
     */
    fun titleArtistFromFileName(fileName: String): Pair<String, String?> {
        val base = fileName.substringBeforeLast('.').replace('_', ' ').trim()
            .ifEmpty { fileName.trim() }
        val sep = base.indexOf(" - ")
        return if (sep > 0) {
            val artist = base.substring(0, sep).trim()
            val title = base.substring(sep + 3).trim()
            if (title.isNotEmpty() && artist.isNotEmpty()) title to artist
            else base to null
        } else {
            base to null
        }
    }

    /** Crea la canción del escaneo a partir de lo leído de la carpeta. */
    fun trackOf(uri: String, fileName: String, format: String, folder: String): MusicTrack {
        val (title, artist) = titleArtistFromFileName(fileName)
        return MusicTrack(uri, fileName, title, artist, format, folder)
    }

    /** Orden alfabético por título (sin acentos), luego artista y archivo. */
    fun sorted(tracks: List<MusicTrack>): List<MusicTrack> =
        tracks.sortedWith(
            compareBy(
                { it.sortKey },
                { LibraryLogic.normalize(it.artist ?: "") },
                { LibraryLogic.normalize(it.fileName) },
                { it.uri },
            )
        )

    /** Todas las palabras de la búsqueda aparecen en título/artista/archivo/carpeta. */
    fun matches(track: MusicTrack, query: String): Boolean {
        val words = LibraryLogic.normalize(query).split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return true
        return words.all { it in track.searchText }
    }

    /** Buscador sobre la lista ya ordenada; conserva el orden alfabético. */
    fun filter(tracks: List<MusicTrack>, query: String): List<MusicTrack> =
        if (query.isBlank()) tracks else tracks.filter { matches(it, query) }

    /**
     * Letra del índice lateral para un título: la primera letra sin acentos
     * en mayúscula, o «#» si empieza por número o símbolo (o está vacío).
     */
    fun indexLetter(title: String): Char {
        val first = LibraryLogic.normalize(title).firstOrNull() ?: return '#'
        return if (first in 'a'..'z') first.uppercaseChar() else '#'
    }

    /**
     * Índice alfabético de una lista ordenada: letra → posición de la
     * primera canción con esa letra, para saltar con el índice lateral.
     */
    fun alphabetIndex(tracks: List<MusicTrack>): Map<Char, Int> {
        val index = LinkedHashMap<Char, Int>()
        tracks.forEachIndexed { i, track ->
            val letter = indexLetter(track.title)
            if (letter !in index) index[letter] = i
        }
        return index
    }

    /** Letras del índice en orden de presentación: «#» primero, luego A-Z. */
    fun indexLetters(tracks: List<MusicTrack>): List<Char> {
        val present = alphabetIndex(tracks).keys
        val letters = ('A'..'Z').filter { it in present }
        return if ('#' in present) listOf('#') + letters else letters
    }

    /** Duración para la fila: «3:45», «1:02:03»; sin dato, «--:--». */
    fun formatDuration(durationMs: Long?): String {
        if (durationMs == null || durationMs < 0) return "--:--"
        val totalSec = durationMs / 1000
        val sec = totalSec % 60
        val min = (totalSec / 60) % 60
        val hours = totalSec / 3600
        return if (hours > 0) "%d:%02d:%02d".format(hours, min, sec)
        else "%d:%02d".format(totalSec / 60, sec)
    }

    // ---------------------------------------------------------------
    // Guardado de la lista escaneada: una línea por canción, campos
    // separados por tabulador y escapados. Sencillo y rápido de leer
    // aunque haya miles de canciones.
    // ---------------------------------------------------------------

    private const val HEADER = "SABERLIGHTS-MUSICA-1"

    fun encode(tracks: List<MusicTrack>): String = buildString {
        append(HEADER)
        for (t in tracks) {
            append('\n')
            append(escape(t.uri)).append('\t')
            append(escape(t.fileName)).append('\t')
            append(escape(t.title)).append('\t')
            append(escape(t.artist ?: "")).append('\t')
            append(escape(t.format)).append('\t')
            append(escape(t.folder))
        }
    }

    /** Lee lo guardado con [encode]; si no se reconoce, lista vacía. */
    fun decode(text: String): List<MusicTrack> {
        val lines = text.split('\n')
        if (lines.isEmpty() || lines[0].trim() != HEADER) return emptyList()
        val tracks = ArrayList<MusicTrack>(lines.size - 1)
        for (i in 1 until lines.size) {
            val line = lines[i]
            if (line.isEmpty()) continue
            val f = line.split('\t')
            if (f.size < 6) continue
            val uri = unescape(f[0])
            val fileName = unescape(f[1])
            if (uri.isEmpty() || fileName.isEmpty()) continue
            tracks.add(
                MusicTrack(
                    uri = uri,
                    fileName = fileName,
                    title = unescape(f[2]).ifEmpty { fileName },
                    artist = unescape(f[3]).ifEmpty { null },
                    format = unescape(f[4]).ifEmpty { "MP3" },
                    folder = unescape(f[5]),
                )
            )
        }
        return tracks
    }

    private fun escape(s: String): String =
        s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n").replace("\r", "\\r")

    private fun unescape(s: String): String {
        if ('\\' !in s) return s
        val out = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                when (s[i + 1]) {
                    't' -> out.append('\t')
                    'n' -> out.append('\n')
                    'r' -> out.append('\r')
                    '\\' -> out.append('\\')
                    else -> out.append(s[i + 1])
                }
                i += 2
            } else {
                out.append(c)
                i++
            }
        }
        return out.toString()
    }
}
