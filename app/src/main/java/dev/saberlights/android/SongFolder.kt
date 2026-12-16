package dev.saberlights.android

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import dev.saberlights.core.SongDocumentIds
import dev.saberlights.core.SongFolderBackup
import dev.saberlights.core.map.InfoDat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Referencia a la carpeta de una canción dentro de un árbol SAF autorizado.
 *
 * [treeUri] es el árbol para el que el usuario concedió permiso persistente
 * (CustomLevels, o la propia carpeta si se eligió suelta) y [documentId] es
 * el documento de la canción dentro de ese árbol. Es importante no abrir la
 * subcarpeta como un árbol nuevo (`buildTreeDocumentUri` + `fromTreeUri`):
 * el permiso concedido es para el árbol padre, no para un árbol cuya raíz
 * sea la canción, y Horizon OS/Android deniegan ese acceso aunque listar
 * desde el padre sí funcione. Todas las operaciones se hacen con URIs
 * «using tree» (`buildDocumentUriUsingTree` /
 * `buildChildDocumentsUriUsingTree`), cubiertas por el permiso del padre.
 */
data class SongFolderRef(
    val treeUri: Uri,
    val documentId: String,
)

/** Una canción instalada en CustomLevels, para elegirla en la pestaña Luces. */
data class InstalledSong(
    val folderName: String,
    val ref: SongFolderRef,
    /** Título y artista del Info.dat, si se pudieron leer. */
    val title: String?,
    val author: String?,
)

/** Carpeta de canción leída en memoria, lista para MapPackage.fromFiles. */
data class LoadedSongFolder(
    val folderName: String,
    val ref: SongFolderRef,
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
 * elegida suelta), operando siempre dentro de ese árbol autorizado (ver
 * [SongFolderRef]). Al guardar se reescriben solo los archivos modificados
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

    private val PROJECTION = arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE,
        DocumentsContract.Document.COLUMN_SIZE,
    )

    /** Referencia para una carpeta elegida suelta con el selector SAF. */
    fun refForPickedTree(treeUri: Uri): SongFolderRef =
        SongFolderRef(treeUri, DocumentsContract.getTreeDocumentId(treeUri))

    /** Canciones instaladas en la CustomLevels recordada, en orden alfabético. */
    fun listInstalledSongs(context: Context): List<InstalledSong> {
        val treeUri = CustomLevelsInstaller.rememberedTreeUri(context)
            ?: throw IllegalStateException("No hay carpeta CustomLevels accesible. Elígela primero.")
        val rootRef = refForPickedTree(treeUri)
        // Comprueba que el árbol padre sigue accesible antes de listar.
        folderEntry(context, rootRef)
        val songs = mutableListOf<InstalledSong>()
        for (child in listChildren(context, rootRef, rootRef.documentId)) {
            if (!child.isDirectory) continue
            val name = child.name ?: continue
            val ref = SongFolderRef(treeUri, child.documentId)
            val infoFile = listChildren(context, ref, child.documentId).firstOrNull {
                !it.isDirectory && it.name?.equals("info.dat", ignoreCase = true) == true
            } ?: continue
            var title: String? = null
            var author: String? = null
            try {
                val text = readBytes(context, ref, infoFile).toString(Charsets.UTF_8)
                val info = InfoDat.parse(text)
                title = info.songName.takeIf { it.isNotBlank() }
                author = info.songAuthor.takeIf { it.isNotBlank() }
            } catch (e: Exception) {
                // Info.dat ilegible: se lista igual por nombre de carpeta.
            }
            // La referencia guarda el árbol padre autorizado + el documentId
            // de la canción: nunca un árbol nuevo con raíz en la subcarpeta.
            songs += InstalledSong(name, ref, title, author)
        }
        return songs.sortedBy { (it.title ?: it.folderName).lowercase() }
    }

    /**
     * Lee los archivos de la raíz de la carpeta de la canción. Las
     * subcarpetas (incluido el respaldo) se ignoran. Si [takePermission] es
     * true se intenta hacer persistente el permiso del árbol, para carpetas
     * elegidas sueltas con el selector.
     */
    fun readSongFolder(context: Context, ref: SongFolderRef, takePermission: Boolean = false): LoadedSongFolder {
        if (takePermission) {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            try {
                context.contentResolver.takePersistableUriPermission(ref.treeUri, flags)
            } catch (e: SecurityException) {
                // Sin permiso persistente: vale para esta sesión si el
                // selector concedió acceso de escritura.
            }
        }
        val folder = folderEntry(context, ref)
        val files = LinkedHashMap<String, ByteArray>()
        var total = 0L
        for (child in listChildren(context, ref, ref.documentId)) {
            if (child.isDirectory) continue
            val name = child.name ?: continue
            if (name.startsWith(TEMP_PREFIX)) continue
            if (child.size > MAX_TOTAL_BYTES) {
                throw IllegalStateException("«$name» es demasiado grande para ser un archivo del mapa.")
            }
            val data = readBytes(context, ref, child)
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
        return LoadedSongFolder(folder.name ?: "canción", ref, files)
    }

    /**
     * Escribe [modified] en la carpeta, con respaldo previo de los
     * originales tomados de [originalFiles]. Si el respaldo falla, no se
     * toca ningún archivo del mapa.
     */
    fun saveModified(
        context: Context,
        ref: SongFolderRef,
        originalFiles: Map<String, ByteArray>,
        modified: Map<String, ByteArray>,
    ): SongFolderSaveResult {
        val folder = folderEntry(context, ref)
        if (modified.isEmpty()) {
            throw IllegalStateException("No hay cambios que guardar en la carpeta.")
        }
        val backupPath = createBackup(context, ref, originalFiles, modified.keys)
        val written = mutableListOf<String>()
        try {
            for ((name, data) in modified) {
                writeReplacing(context, ref, ref.documentId, name, data)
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
    fun latestBackup(context: Context, ref: SongFolderRef): String? {
        val latest = try {
            latestBackupEntry(context, ref)
        } catch (e: Exception) {
            null
        } ?: return null
        return "${SongFolderBackup.DIR_NAME}/${latest.name}"
    }

    /** Restaura los archivos del respaldo más reciente sobre la carpeta. */
    fun restoreLatestBackup(context: Context, ref: SongFolderRef): String {
        folderEntry(context, ref)
        val latest = latestBackupEntry(context, ref)
            ?: throw IllegalStateException("Esta carpeta no tiene respaldo de SaberLights.")
        val files = listChildren(context, ref, latest.documentId).filter { !it.isDirectory }
        if (files.isEmpty()) throw IllegalStateException("El respaldo está vacío.")
        for (file in files) {
            val name = file.name ?: continue
            writeReplacing(context, ref, ref.documentId, name, readBytes(context, ref, file))
        }
        return "${SongFolderBackup.DIR_NAME}/${latest.name}"
    }

    // ---------------------------------------------------------------

    /** Un documento dentro del árbol autorizado. */
    private data class DocEntry(
        val documentId: String,
        val name: String?,
        val mimeType: String?,
        val size: Long,
    ) {
        val isDirectory: Boolean
            get() = mimeType == DocumentsContract.Document.MIME_TYPE_DIR
    }

    private fun documentUri(ref: SongFolderRef, documentId: String): Uri =
        DocumentsContract.buildDocumentUriUsingTree(ref.treeUri, documentId)

    /**
     * La carpeta de la canción dentro del árbol autorizado, o error claro si
     * ya no está accesible. La consulta va «using tree», así que la cubre el
     * permiso concedido para el árbol padre.
     */
    private fun folderEntry(context: Context, ref: SongFolderRef): DocEntry {
        val treeDocumentId = try {
            DocumentsContract.getTreeDocumentId(ref.treeUri)
        } catch (e: Exception) {
            null
        }
        if (treeDocumentId != null &&
            !SongDocumentIds.isSameOrDescendant(treeDocumentId, ref.documentId)
        ) {
            throw IllegalStateException("La carpeta de la canción ya no está accesible. Elígela de nuevo.")
        }
        val entry = queryDocument(context, ref, ref.documentId)
        if (entry == null || !entry.isDirectory) {
            throw IllegalStateException("La carpeta de la canción ya no está accesible. Elígela de nuevo.")
        }
        return entry
    }

    private fun queryDocument(context: Context, ref: SongFolderRef, documentId: String): DocEntry? =
        try {
            context.contentResolver.query(documentUri(ref, documentId), PROJECTION, null, null, null)
                ?.use { cursor ->
                    if (!cursor.moveToFirst()) null else entryFromCursor(cursor, documentId)
                }
        } catch (e: Exception) {
            null
        }

    private fun listChildren(context: Context, ref: SongFolderRef, parentDocumentId: String): List<DocEntry> {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(ref.treeUri, parentDocumentId)
        val children = mutableListOf<DocEntry>()
        try {
            context.contentResolver.query(uri, PROJECTION, null, null, null)?.use { cursor ->
                val idIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                while (cursor.moveToNext()) {
                    val id = if (idIndex >= 0) cursor.getString(idIndex) else null
                    if (id != null) children += entryFromCursor(cursor, id)
                }
            }
        } catch (e: SecurityException) {
            throw IllegalStateException("La carpeta de la canción ya no está accesible. Elígela de nuevo.")
        }
        return children
    }

    private fun entryFromCursor(cursor: android.database.Cursor, fallbackId: String): DocEntry {
        fun string(column: String): String? {
            val index = cursor.getColumnIndex(column)
            return if (index >= 0 && !cursor.isNull(index)) cursor.getString(index) else null
        }
        val sizeIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
        val size = if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) cursor.getLong(sizeIndex) else -1L
        return DocEntry(
            documentId = string(DocumentsContract.Document.COLUMN_DOCUMENT_ID) ?: fallbackId,
            name = string(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            mimeType = string(DocumentsContract.Document.COLUMN_MIME_TYPE),
            size = size,
        )
    }

    private fun latestBackupEntry(context: Context, ref: SongFolderRef): DocEntry? {
        val backupRoot = listChildren(context, ref, ref.documentId).firstOrNull {
            it.isDirectory && it.name?.let { n -> SongFolderBackup.isBackupDir(n) } == true
        } ?: return null
        return listChildren(context, ref, backupRoot.documentId)
            .filter { it.isDirectory }
            .maxByOrNull { it.name ?: "" }
    }

    private fun createBackup(
        context: Context,
        ref: SongFolderRef,
        originalFiles: Map<String, ByteArray>,
        namesToTouch: Set<String>,
    ): String {
        val backupRoot = listChildren(context, ref, ref.documentId).firstOrNull {
            it.isDirectory && it.name?.let { n -> SongFolderBackup.isBackupDir(n) } == true
        } ?: createDocument(
            context, ref, ref.documentId,
            DocumentsContract.Document.MIME_TYPE_DIR, SongFolderBackup.DIR_NAME,
        ) ?: throw IllegalStateException("No se pudo crear la carpeta de respaldo. No se ha tocado nada.")
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(Date())
        var backupName = SongFolderBackup.folderName(stamp)
        var n = 2
        val existing = listChildren(context, ref, backupRoot.documentId)
            .mapNotNull { it.name?.lowercase() }.toSet()
        while (backupName.lowercase() in existing) {
            backupName = SongFolderBackup.folderName("$stamp-$n")
            n++
        }
        val backupDir = createDocument(
            context, ref, backupRoot.documentId,
            DocumentsContract.Document.MIME_TYPE_DIR, backupName,
        ) ?: throw IllegalStateException("No se pudo crear el respaldo. No se ha tocado nada.")
        try {
            for (name in namesToTouch) {
                val original = originalFiles.entries
                    .firstOrNull { it.key.equals(name, ignoreCase = true) }?.value
                    ?: continue // archivo nuevo: no hay original que respaldar
                writeNewFile(context, ref, backupDir.documentId, name, original)
            }
        } catch (t: Throwable) {
            runCatching { deleteDocument(context, ref, backupDir.documentId) }
            throw IllegalStateException(
                "No se pudo crear el respaldo (${t.message ?: "error desconocido"}). No se ha tocado nada."
            )
        }
        return "${SongFolderBackup.DIR_NAME}/$backupName"
    }

    /**
     * Escribe [data] como [name] en la carpeta [parentDocumentId] del árbol
     * sustituyendo el archivo si ya existe: primero a un temporal en la
     * misma carpeta, se verifica el tamaño y luego el temporal pasa a ser el
     * archivo definitivo. SAF no garantiza renombrado atómico en todos los
     * proveedores; si el renombrado falla se recrea el archivo y se copia el
     * contenido.
     */
    private fun writeReplacing(
        context: Context,
        ref: SongFolderRef,
        parentDocumentId: String,
        name: String,
        data: ByteArray,
    ) {
        val tempName = TEMP_PREFIX + name
        listChildren(context, ref, parentDocumentId)
            .firstOrNull { it.name == tempName }
            ?.let { runCatching { deleteDocument(context, ref, it.documentId) } }
        val temp = writeNewFile(context, ref, parentDocumentId, tempName, data)
        val existing = listChildren(context, ref, parentDocumentId).firstOrNull {
            !it.isDirectory && it.name?.equals(name, ignoreCase = true) == true
        }
        if (existing != null && !deleteDocument(context, ref, existing.documentId)) {
            runCatching { deleteDocument(context, ref, temp.documentId) }
            throw IllegalStateException("No se pudo sustituir «$name» en la carpeta.")
        }
        if (!renameDocument(context, ref, temp.documentId, name)) {
            // El proveedor no renombra: recrear el definitivo desde el temporal.
            try {
                writeNewFile(context, ref, parentDocumentId, name, data)
            } finally {
                runCatching { deleteDocument(context, ref, temp.documentId) }
            }
        }
        val written = listChildren(context, ref, parentDocumentId).firstOrNull {
            !it.isDirectory && it.name?.equals(name, ignoreCase = true) == true
        } ?: throw IllegalStateException("«$name» no quedó en la carpeta tras guardar.")
        if (written.size != data.size.toLong()) {
            throw IllegalStateException("«$name» no se escribió completo en la carpeta.")
        }
    }

    private fun writeNewFile(
        context: Context,
        ref: SongFolderRef,
        parentDocumentId: String,
        name: String,
        data: ByteArray,
    ): DocEntry {
        // "*/*" para que el proveedor conserve el nombre exacto sin extensión extra.
        val file = createDocument(context, ref, parentDocumentId, "*/*", name)
            ?: throw IllegalStateException("No se pudo crear «$name».")
        context.contentResolver.openOutputStream(documentUri(ref, file.documentId), "wt")
            ?.use { it.write(data) }
            ?: throw IllegalStateException("No se pudo escribir «$name».")
        val written = queryDocument(context, ref, file.documentId)
        if (written == null || written.size != data.size.toLong()) {
            throw IllegalStateException("«$name» no se escribió completo.")
        }
        return written
    }

    private fun createDocument(
        context: Context,
        ref: SongFolderRef,
        parentDocumentId: String,
        mimeType: String,
        name: String,
    ): DocEntry? {
        val uri = try {
            DocumentsContract.createDocument(
                context.contentResolver,
                documentUri(ref, parentDocumentId),
                mimeType,
                name,
            )
        } catch (e: Exception) {
            null
        } ?: return null
        val documentId = try {
            DocumentsContract.getDocumentId(uri)
        } catch (e: Exception) {
            return null
        }
        return queryDocument(context, ref, documentId)
            ?: DocEntry(documentId, name, mimeType, -1L)
    }

    private fun deleteDocument(context: Context, ref: SongFolderRef, documentId: String): Boolean =
        try {
            DocumentsContract.deleteDocument(context.contentResolver, documentUri(ref, documentId))
        } catch (e: Exception) {
            false
        }

    private fun renameDocument(
        context: Context,
        ref: SongFolderRef,
        documentId: String,
        newName: String,
    ): Boolean = try {
        DocumentsContract.renameDocument(
            context.contentResolver,
            documentUri(ref, documentId),
            newName,
        ) != null
    } catch (e: Exception) {
        false
    }

    private fun readBytes(context: Context, ref: SongFolderRef, file: DocEntry): ByteArray =
        context.contentResolver.openInputStream(documentUri(ref, file.documentId))
            ?.use { it.readBytes() }
            ?: throw IllegalStateException("No se pudo leer «${file.name ?: "un archivo"}».")
}
