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

/**
 * Respaldo al modificar en el sitio la carpeta de una canción instalada.
 * Los originales de los archivos que se van a tocar se copian a
 * `SaberLights-backup/<marca-de-tiempo>/` dentro de la carpeta de la
 * canción. SongCore solo lee Info.dat y los archivos que este declara en la
 * raíz, así que una subcarpeta de respaldo no se interpreta como mapa ni
 * interfiere con la canción.
 */
object SongFolderBackup {

    const val DIR_NAME = "SaberLights-backup"

    /** Nombre de la subcarpeta de un respaldo a partir de una marca de tiempo. */
    fun folderName(timestamp: String): String {
        val cleaned = timestamp
            .replace(Regex("[^A-Za-z0-9._-]"), "-")
            .trim('-', '.', ' ')
        return cleaned.ifEmpty { "respaldo" }
    }

    /** True si [name] es la carpeta de respaldo (no es un archivo del mapa). */
    fun isBackupDir(name: String): Boolean = name.equals(DIR_NAME, ignoreCase = true)
}

/**
 * DocumentIds de SAF para la carpeta de una canción dentro del árbol
 * autorizado (CustomLevels o la carpeta elegida suelta).
 *
 * El permiso persistente es para el árbol padre: la canción se referencia
 * con su documentId dentro de ese árbol, nunca como un árbol nuevo con raíz
 * en la subcarpeta, porque ese árbol nuevo no tiene permiso y Android /
 * Horizon OS deniegan abrirlo aunque listar desde el padre sí funcione.
 */
object SongDocumentIds {

    /**
     * True si [documentId] es el propio árbol [treeDocumentId] o un
     * descendiente suyo. Solo se puede comprobar con documentIds de tipo
     * ruta (p. ej. `primary:ModData/.../CustomLevels/Canción` del
     * almacenamiento externo); con ids opacos de otros proveedores se
     * devuelve true y decide el propio proveedor al consultar.
     */
    fun isSameOrDescendant(treeDocumentId: String, documentId: String): Boolean {
        if (documentId == treeDocumentId) return true
        val treeVolume = treeDocumentId.substringBefore(':', "")
        val docVolume = documentId.substringBefore(':', "")
        if (treeVolume.isEmpty() || treeVolume != docVolume) return true
        val treePath = treeDocumentId.substringAfter(':', "").trim('/')
        val docPath = documentId.substringAfter(':', "").trim('/')
        if (treePath.isEmpty() || '/' !in treePath) return true
        return docPath.startsWith("$treePath/")
    }
}
