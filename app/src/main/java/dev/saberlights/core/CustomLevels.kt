package dev.saberlights.core

/**
 * Lógica pura para instalar un mapa en la carpeta CustomLevels de Beat Saber:
 * nombre seguro de la subcarpeta de la canción, elección de un nombre que no
 * pise una carpeta existente y validación de las rutas del .zip antes de
 * descomprimirlo (protección contra zip-slip).
 *
 * Sin dependencias de Android: se prueba en el PC como el resto del núcleo.
 */
/**
 * Rutas conocidas de canciones custom de Beat Saber en Quest. La correcta
 * depende del mod instalado: SongCore (ModsBeforeFriday) es la actual y
 * SongLoader (BMBF) la heredada. Se prueban/muestran en este orden.
 */
object CustomLevelsPaths {
    const val SONGCORE = "/sdcard/ModData/com.beatgames.beatsaber/Mods/SongCore/CustomLevels"
    const val SONGLOADER = "/sdcard/ModData/com.beatgames.beatsaber/Mods/SongLoader/CustomLevels"

    /** Candidatas en orden de preferencia: primero SongCore, luego SongLoader. */
    val CANDIDATES: List<String> = listOf(SONGCORE, SONGLOADER)

    /** Ruta relativa al almacenamiento principal, para construir la URI SAF inicial. */
    fun relativeToPrimaryStorage(path: String): String = path.removePrefix("/sdcard/")
}

object CustomLevelsNaming {

    private const val MAX_FOLDER_NAME = 80

    /**
     * Nombre de carpeta seguro a partir del título de la canción: fuera
     * separadores de ruta y caracteres de control, sin puntos ni espacios al
     * principio o al final, y con una longitud razonable.
     */
    fun folderName(rawTitle: String): String {
        val cleaned = rawTitle
            .replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001F\\u007F]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trim('.', ' ')
        val limited = cleaned.take(MAX_FOLDER_NAME).trim().trim('.', ' ')
        return limited.ifEmpty { "Mapa SaberLights" }
    }

    /**
     * Nombre que no colisiona con ninguna carpeta ya presente en CustomLevels
     * (sin distinguir mayúsculas): «Canción», «Canción (2)», «Canción (3)»…
     * Así nunca se sobrescribe ni se borra un mapa que ya estuviera instalado.
     */
    fun uniqueFolderName(base: String, existingNames: Collection<String>): String {
        val taken = existingNames.map { it.lowercase() }.toSet()
        if (base.lowercase() !in taken) return base
        var n = 2
        while (true) {
            val candidate = "$base ($n)"
            if (candidate.lowercase() !in taken) return candidate
            n++
        }
    }

    /**
     * Normaliza la ruta de una entrada del .zip y devuelve la ruta relativa
     * segura dentro de la carpeta destino, o null si la entrada intenta salir
     * de ella (ruta absoluta, «..», unidad de Windows…) o no es válida.
     * Las entradas de directorio devuelven su ruta sin la barra final.
     */
    fun safeEntryPath(entryName: String): String? {
        if (entryName.isBlank()) return null
        if (entryName.any { it.code < 0x20 || it.code == 0x7F }) return null
        val normalized = entryName.replace('\\', '/')
        if (normalized.startsWith("/")) return null
        if (Regex("^[A-Za-z]:").containsMatchIn(normalized)) return null
        val segments = normalized.split('/').filter { it.isNotEmpty() }
        if (segments.isEmpty()) return null
        if (segments.any { it == "." || it == ".." }) return null
        return segments.joinToString("/")
    }
}
