package dev.saberlights.core

import java.text.Normalizer

/**
 * Datos de una canción instalada para «Mis músicas»: solo lo que sale del
 * Info.dat y de la carpeta, sin leer audios ni mapas completos.
 */
data class LibrarySong(
    val folderName: String,
    /** Título y artista del Info.dat, si se pudieron leer. */
    val title: String?,
    val author: String?,
    /** Claves de dificultad presentes (Easy, Normal, Hard, Expert, ExpertPlus). */
    val difficulties: List<String> = emptyList(),
    val bpm: Double? = null,
    /** Última modificación de la carpeta (ms), si el proveedor la da. */
    val lastModified: Long? = null,
) {
    val displayTitle: String get() = title?.takeIf { it.isNotBlank() } ?: folderName
}

/** Orden del mosaico de «Mis músicas». */
enum class LibrarySort(val label: String) {
    TITLE("Título"),
    AUTHOR("Artista"),
    RECENT("Recientes"),
}

/**
 * Búsqueda, filtros, duplicadas y ordenación de «Mis músicas». Lógica pura,
 * sin Android, para poder probarla en el PC.
 */
object LibraryLogic {

    /** Minúsculas, sin acentos y con los espacios colapsados, para comparar. */
    fun normalize(text: String): String {
        val decomposed = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
        return decomposed
            .replace(Regex("\\p{Mn}+"), "")
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .trim()
    }

    /** Todas las palabras de la búsqueda aparecen en título, artista o carpeta. */
    fun matches(song: LibrarySong, query: String): Boolean {
        val words = normalize(query).split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return true
        val haystack = normalize(
            listOfNotNull(song.title, song.author, song.folderName).joinToString(" ")
        )
        return words.all { it in haystack }
    }

    /**
     * Clave para detectar duplicadas: mismo título y artista normalizados.
     * Sin título en el Info.dat se usa el nombre de carpeta normalizado,
     * quitando el prefijo típico de BeatSaver (hash o id numérico inicial).
     */
    fun duplicateKey(song: LibrarySong): String {
        val title = song.title?.takeIf { it.isNotBlank() }
        if (title != null) {
            return "t:" + normalize(title) + "|" + normalize(song.author ?: "")
        }
        val folder = normalize(song.folderName)
            .replace(Regex("^[0-9a-f]{16,} "), "")
            .replace(Regex("^[0-9]+ "), "")
        return "f:$folder"
    }

    /** Nombres de carpeta que forman parte de un grupo duplicado (2 o más). */
    fun duplicateFolders(songs: List<LibrarySong>): Set<String> =
        songs.groupBy { duplicateKey(it) }
            .values
            .filter { it.size > 1 }
            .flatMap { group -> group.map { it.folderName } }
            .toSet()

    /**
     * Aplica buscador, filtro de dificultad y «solo duplicadas», y ordena.
     * [difficultyKey] es la clave del juego (Easy, ExpertPlus…); null = todas.
     */
    fun filter(
        songs: List<LibrarySong>,
        query: String = "",
        difficultyKey: String? = null,
        onlyDuplicates: Boolean = false,
        sort: LibrarySort = LibrarySort.TITLE,
    ): List<LibrarySong> {
        val duplicates = if (onlyDuplicates) duplicateFolders(songs) else emptySet()
        val filtered = songs.filter { song ->
            matches(song, query) &&
                (difficultyKey == null || song.difficulties.any { it.equals(difficultyKey, ignoreCase = true) }) &&
                (!onlyDuplicates || song.folderName in duplicates)
        }
        return when (sort) {
            LibrarySort.TITLE -> filtered.sortedWith(
                compareBy({ normalize(it.displayTitle) }, { normalize(it.folderName) })
            )
            LibrarySort.AUTHOR -> filtered.sortedWith(
                compareBy(
                    { normalize(it.author ?: "") },
                    { normalize(it.displayTitle) },
                    { normalize(it.folderName) },
                )
            )
            // Recientes primero; sin fecha, al final en orden alfabético.
            LibrarySort.RECENT -> filtered.sortedWith(
                compareByDescending<LibrarySong> { it.lastModified ?: Long.MIN_VALUE }
                    .thenBy { normalize(it.displayTitle) }
            )
        }
    }

    /** Dificultades presentes en la biblioteca, en orden de juego. */
    fun presentDifficulties(songs: List<LibrarySong>): List<String> {
        val present = songs.flatMap { it.difficulties }.map { it.lowercase() }.toSet()
        return DIFFICULTY_KEYS.filter { it.lowercase() in present }
    }

    val DIFFICULTY_KEYS = listOf("Easy", "Normal", "Hard", "Expert", "ExpertPlus")

    /** Nombre en español de una clave de dificultad. */
    fun difficultyLabel(key: String): String = when (key.lowercase()) {
        "easy" -> "Fácil"
        "normal" -> "Normal"
        "hard" -> "Difícil"
        "expert" -> "Experto"
        "expertplus" -> "Experto+"
        else -> key
    }
}
