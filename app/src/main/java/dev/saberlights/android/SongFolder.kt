package dev.saberlights.android

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import dev.saberlights.core.SongFolderBackup
import dev.saberlights.core.map.InfoDat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Una canción instalada en CustomLevels, para elegirla en la pestaña Luces. */
data class InstalledSong(
    val folderName: String,
    val uri: Uri,
    /** Título y artista del Info.dat, si se pudieron leer. */
    val title: String?,
    val author: String?,
)

/** Carpeta de canción leída en memoria, lista para MapPackage.fromFiles. */
data class LoadedSongFolder(
    val folderName: String,
    val uri: Uri,
    val files: Map<String, ByteArray>,
)

data class SongFolderSaveResult(
    val folderName: String,
    val writtenFiles: List<String>,
    /** Subcarpeta de respaldo creada, p. ej. «SaberLights-backup/20261216-233000». */
    val backupPath: String,
)

/**
 * Cargar y modificar en el sitio la carpeta de una canción ya instalada,
 * sin pasar por un .zip.
 *
 * Se usa el permiso SAF ya concedido para CustomLevels (o el de la carpeta
 * elegida suelta). Al guardar se reescriben solo los archivos modificados
 * por el pipeline de luces; antes se copian sus originales a
 * `SaberLights-backup/<marca-de-tiempo>/` dentro de la carpeta de la
 * canción, y si el respaldo falla no se escribe nada. Cada archivo se
 * escribe primero a un temporal en la misma carpeta y luego sustituye al
 * original, verificando tamaños; si algo falla a mitad, el error dice qué
 * se tocó y dónde está el respaldo para restaurar.
 */
object SongFolderAccess {

    private const val MAX_TOTAL_BYTES = 300L * 1024 * 1024
    private const val TEMP_PREFIX = ".saberlights-tmp-"

    /** Canciones instaladas en la CustomLevels recordada, en orden alfabético. */
    fun listInstalledSongs(context: Context): List<InstalledSong> {
        val tree = CustomLevelsInstaller.rememberedTreeFolder(context)
            ?: throw IllegalStateException("No hay carpeta CustomLevels accesible. Elígela primero.")
        val songs = mutableListOf<InstalledSong>()
        for (child in tree.listFiles()) {
            if (!child.isDirectory) continue
            val name = child.name ?: continue
            val infoFile = child.listFiles().firstOrNull {
                it.isFile && it.name?.equals("info.dat", ignoreCase = true) == true
            } ?: continue
            var title: String? = null
            var author: String? = null
            try {
                val text = readBytes(context, infoFile).toString(Charsets.UTF_8)
                val info = InfoDat.parse(text)
                title = info.songName.takeIf { it.isNotBlank() }
                author = info.songAuthor.takeIf { it.isNotBlank() }
            } catch (e: Exception) {
                // Info.dat ilegible: se lista igual por nombre de carpeta.
            }
            // URI de árbol de la subcarpeta: el permiso persistente de
            // CustomLevels cubre también a sus descendientes.
            val childTreeUri = try {
                android.provider.DocumentsContract.buildTreeDocumentUri(
                    child.uri.authority,
                    android.provider.DocumentsContract.getDocumentId(child.uri),
                )
            } catch (e: Exception) {
                child.uri
            }
            songs += InstalledSong(name, childTreeUri, title, author)
        }
        return songs.sortedBy { (it.title ?: it.folderName).lowercase() }
    }

    /**
     * Lee los archivos de la raíz de la carpeta de la canción. Las
     * subcarpetas (incluido el respaldo) se ignoran. Si [takePermission] es
     * true se intenta hacer persistente el permiso, para carpetas elegidas
     * sueltas con el selector.
     */
    fun readSongFolder(context: Context, treeUri: Uri, takePermission: Boolean = false): LoadedSongFolder {
        if (takePermission) {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            try {
                context.contentResolver.takePersistableUriPermission(treeUri, flags)
            } catch (e: SecurityException) {
                // Sin permiso persistente: vale para esta sesión si el
                // selector concedió acceso de escritura.
            }
        }
        val folder = folderOf(context, treeUri)
        val files = LinkedHashMap<String, ByteArray>()
        var total = 0L
        for (child in folder.listFiles()) {
            if (!child.isFile) continue
            val name = child.name ?: continue
            if (name.startsWith(TEMP_PREFIX)) continue
            val length = child.length()
            if (length > MAX_TOTAL_BYTES) {
                throw IllegalStateException("«$name» es demasiado grande para ser un archivo del mapa.")
            }
            val data = readBytes(context, child)
            total += data.size
            if (total > MAX_TOTAL_BYTES) {
                throw IllegalStateException("La carpeta del mapa es demasiado grande.")
            }
            files[name] = data
        }
        if (files.keys.none { it.equals("info.dat", ignoreCase = true) }) {
            throw IllegalStateException(
                "La carpeta «${folder.name ?: "?"}» no contiene Info.dat. " +
                    "Elige la carpeta de una canción instalada, no CustomLevels entera."
            )
        }
        return LoadedSongFolder(folder.name ?: "canción", treeUri, files)
    }

    /**
     * Escribe [modified] en la carpeta, con respaldo previo de los
     * originales tomados de [originalFiles]. Si el respaldo falla, no se
     * toca ningún archivo del mapa.
     */
    fun saveModified(
        context: Context,
        treeUri: Uri,
        originalFiles: Map<String, ByteArray>,
        modified: Map<String, ByteArray>,
    ): SongFolderSaveResult {
        val folder = folderOf(context, treeUri)
        if (modified.isEmpty()) {
            throw IllegalStateException("No hay cambios que guardar en la carpeta.")
        }
        val backupPath = createBackup(context, folder, originalFiles, modified.keys)
        val written = mutableListOf<String>()
        try {
            for ((name, data) in modified) {
                writeReplacing(context, folder, name, data)
                written += name
            }
        } catch (t: Throwable) {
            throw IllegalStateException(
                "Fallo al guardar en la carpeta tras escribir " +
                    (if (written.isEmpty()) "ningún archivo" else written.joinToString(", ")) +
                    ". Los originales están en $backupPath para restaurar. (${t.message ?: "error desconocido"})"
            )
        }
        return SongFolderSaveResult(folder.name ?: "canción", written, backupPath)
    }

    /** Nombre del respaldo más reciente de la carpeta, o null si no hay. */
    fun latestBackup(context: Context, treeUri: Uri): String? {
        val folder = try { folderOf(context, treeUri) } catch (e: Exception) { return null }
        val backupDir = folder.listFiles().firstOrNull {
            it.isDirectory && it.name?.let { n -> SongFolderBackup.isBackupDir(n) } == true
        } ?: return null
        val latest = backupDir.listFiles()
            .filter { it.isDirectory }
            .mapNotNull { it.name }
            .maxOrNull() ?: return null
        return "${SongFolderBackup.DIR_NAME}/$latest"
    }

    /** Restaura los archivos del respaldo más reciente sobre la carpeta. */
    fun restoreLatestBackup(context: Context, treeUri: Uri): String {
        val folder = folderOf(context, treeUri)
        val backupDir = folder.listFiles().firstOrNull {
            it.isDirectory && it.name?.let { n -> SongFolderBackup.isBackupDir(n) } == true
        } ?: throw IllegalStateException("Esta carpeta no tiene respaldo de SaberLights.")
        val latest = backupDir.listFiles()
            .filter { it.isDirectory }
            .maxByOrNull { it.name ?: "" }
            ?: throw IllegalStateException("Esta carpeta no tiene respaldo de SaberLights.")
        val files = latest.listFiles().filter { it.isFile }
        if (files.isEmpty()) throw IllegalStateException("El respaldo está vacío.")
        for (file in files) {
            val name = file.name ?: continue
            writeReplacing(context, folder, name, readBytes(context, file))
        }
        return "${SongFolderBackup.DIR_NAME}/${latest.name}"
    }

    // ---------------------------------------------------------------

    private fun folderOf(context: Context, treeUri: Uri): DocumentFile =
        DocumentFile.fromTreeUri(context, treeUri)
            ?.takeIf { it.exists() && it.isDirectory }
            ?: throw IllegalStateException("La carpeta de la canción ya no está accesible. Elígela de nuevo.")

    private fun createBackup(
        context: Context,
        folder: DocumentFile,
        originalFiles: Map<String, ByteArray>,
        namesToTouch: Set<String>,
    ): String {
        val backupRoot = folder.listFiles().firstOrNull {
            it.isDirectory && it.name?.let { n -> SongFolderBackup.isBackupDir(n) } == true
        } ?: folder.createDirectory(SongFolderBackup.DIR_NAME)
            ?: throw IllegalStateException("No se pudo crear la carpeta de respaldo. No se ha tocado nada.")
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(Date())
        var backupName = SongFolderBackup.folderName(stamp)
        var n = 2
        val existing = backupRoot.listFiles().mapNotNull { it.name?.lowercase() }.toSet()
        while (backupName.lowercase() in existing) {
            backupName = SongFolderBackup.folderName("$stamp-$n")
            n++
        }
        val backupDir = backupRoot.createDirectory(backupName)
            ?: throw IllegalStateException("No se pudo crear el respaldo. No se ha tocado nada.")
        try {
            for (name in namesToTouch) {
                val original = originalFiles.entries
                    .firstOrNull { it.key.equals(name, ignoreCase = true) }?.value
                    ?: continue // archivo nuevo: no hay original que respaldar
                writeNewFile(context, backupDir, name, original)
            }
        } catch (t: Throwable) {
            runCatching { backupDir.delete() }
            throw IllegalStateException(
                "No se pudo crear el respaldo (${t.message ?: "error desconocido"}). No se ha tocado nada."
            )
        }
        return "${SongFolderBackup.DIR_NAME}/$backupName"
    }

    /**
     * Escribe [data] como [name] en [folder] sustituyendo el archivo si ya
     * existe: primero a un temporal en la misma carpeta, se verifica el
     * tamaño y luego el temporal pasa a ser el archivo definitivo. SAF no
     * garantiza renombrado atómico en todos los proveedores; si el
     * renombrado falla se recrea el archivo y se copia el contenido.
     */
    private fun writeReplacing(context: Context, folder: DocumentFile, name: String, data: ByteArray) {
        val tempName = TEMP_PREFIX + name
        folder.listFiles().firstOrNull { it.name == tempName }?.let { runCatching { it.delete() } }
        val temp = writeNewFile(context, folder, tempName, data)
        val existing = folder.listFiles().firstOrNull {
            it.isFile && it.name?.equals(name, ignoreCase = true) == true
        }
        if (existing != null && !existing.delete()) {
            runCatching { temp.delete() }
            throw IllegalStateException("No se pudo sustituir «$name» en la carpeta.")
        }
        if (!temp.renameTo(name)) {
            // El proveedor no renombra: recrear el definitivo desde el temporal.
            try {
                writeNewFile(context, folder, name, data)
            } finally {
                runCatching { temp.delete() }
            }
        }
        val written = folder.listFiles().firstOrNull {
            it.isFile && it.name?.equals(name, ignoreCase = true) == true
        } ?: throw IllegalStateException("«$name» no quedó en la carpeta tras guardar.")
        if (written.length() != data.size.toLong()) {
            throw IllegalStateException("«$name» no se escribió completo en la carpeta.")
        }
    }

    private fun writeNewFile(
        context: Context,
        folder: DocumentFile,
        name: String,
        data: ByteArray,
    ): DocumentFile {
        // "*/*" para que el proveedor conserve el nombre exacto sin extensión extra.
        val file = folder.createFile("*/*", name)
            ?: throw IllegalStateException("No se pudo crear «$name».")
        context.contentResolver.openOutputStream(file.uri, "wt")?.use { it.write(data) }
            ?: throw IllegalStateException("No se pudo escribir «$name».")
        if (file.length() != data.size.toLong()) {
            throw IllegalStateException("«$name» no se escribió completo.")
        }
        return file
    }

    private fun readBytes(context: Context, file: DocumentFile): ByteArray =
        context.contentResolver.openInputStream(file.uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("No se pudo leer «${file.name ?: "un archivo"}».")
}
