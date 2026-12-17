package dev.saberlights.android

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.util.LruCache
import dev.saberlights.core.MusicLibraryLogic
import dev.saberlights.core.MusicTrack
import java.io.File

/** Carpeta de música elegida en Ajustes → Biblioteca. */
data class MusicFolder(val uri: Uri, val name: String)

/** Progreso del escaneo, para enseñarlo sin congelar la pantalla. */
data class MusicScanProgress(
    val foldersScanned: Int,
    val tracksFound: Int,
    val currentFolder: String,
)

/** Resultado de un escaneo completo de las carpetas elegidas. */
data class MusicScanResult(
    val tracks: List<MusicTrack>,
    /** Carpetas recorridas, contando subcarpetas. */
    val foldersScanned: Int,
    /** Carpetas elegidas que ya no se pudieron leer. */
    val unreadableFolders: List<String>,
)

/** Metadatos leídos bajo demanda al mostrar o reproducir una canción. */
data class MusicTrackDetails(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val durationMs: Long? = null,
)

/**
 * Biblioteca de música del dispositivo (sección «Música»).
 *
 * Las carpetas se eligen una vez con el selector del sistema (SAF) en
 * Ajustes → Biblioteca y el permiso de lectura se hace persistente, igual
 * que CustomLevels. El escaneo recorre las subcarpetas con una sola consulta
 * por carpeta (DocumentsContract) y solo lee nombre, formato y carpeta:
 * nunca abre los audios, así que miles de canciones se escanean en segundos
 * sin congelar la interfaz. Duración, artista/álbum reales y carátula se
 * leen bajo demanda al mostrar cada fila, con caché en memoria.
 *
 * La lista escaneada se guarda en un archivo propio de la app para no
 * reescanear en cada apertura; «Volver a escanear» la actualiza.
 */
object DeviceMusic {

    private const val PREFS = "saberlights"
    private const val KEY_FOLDERS = "musicFolders"
    private const val KEY_SCANNED_FOLDERS = "musicScannedFolders"
    private const val KEY_LAST_SCAN = "musicLastScanAt"
    private const val KEY_FOLDERS_SCANNED = "musicFoldersScanned"
    private const val TRACKS_FILE = "biblioteca-musica.txt"
    private const val MAX_DEPTH = 24

    // ---------------------------------------------------------------
    // Carpetas elegidas
    // ---------------------------------------------------------------

    fun folders(context: Context): List<MusicFolder> =
        readUriList(context, KEY_FOLDERS).map { MusicFolder(it, folderName(context, it)) }

    /** Añade una carpeta elegida con SAF, con permiso persistente de lectura. */
    fun addFolder(context: Context, treeUri: Uri): List<MusicFolder> {
        try {
            context.contentResolver.takePersistableUriPermission(
                treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        } catch (e: SecurityException) {
            // Algunos selectores no ofrecen permiso persistente: se guarda la
            // URI igualmente y el escaneo dirá si sigue accesible.
        }
        val current = readUriList(context, KEY_FOLDERS)
        if (treeUri !in current) {
            writeUriList(context, KEY_FOLDERS, current + treeUri)
        }
        return folders(context)
    }

    /** Quita una carpeta de la biblioteca y suelta su permiso persistente. */
    fun removeFolder(context: Context, treeUri: Uri): List<MusicFolder> {
        writeUriList(context, KEY_FOLDERS, readUriList(context, KEY_FOLDERS) - treeUri)
        try {
            context.contentResolver.releasePersistableUriPermission(
                treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        } catch (e: SecurityException) {
            // Sin permiso persistente que soltar: no pasa nada.
        }
        return folders(context)
    }

    /**
     * True si las carpetas elegidas han cambiado desde el último escaneo
     * (o nunca se ha escaneado): toca «Guardar y escanear».
     */
    fun scanPending(context: Context): Boolean =
        readUriList(context, KEY_FOLDERS) != readUriList(context, KEY_SCANNED_FOLDERS)

    fun lastScanAt(context: Context): Long =
        prefs(context).getLong(KEY_LAST_SCAN, 0L)

    fun foldersScanned(context: Context): Int =
        prefs(context).getInt(KEY_FOLDERS_SCANNED, 0)

    private fun folderName(context: Context, treeUri: Uri): String {
        // Nombre legible desde el id del documento raíz («primary:Musica»).
        val docId = try {
            DocumentsContract.getTreeDocumentId(treeUri)
        } catch (e: Exception) {
            null
        }
        val fromId = docId?.substringAfter(':', "")?.substringAfterLast('/')?.trim()
        if (!fromId.isNullOrEmpty()) return fromId
        return try {
            context.contentResolver.query(
                DocumentsContract.buildDocumentUriUsingTree(treeUri, docId ?: ""),
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null, null, null,
            )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        } catch (e: Exception) {
            null
        } ?: "Carpeta de música"
    }

    // ---------------------------------------------------------------
    // Escaneo
    // ---------------------------------------------------------------

    /**
     * Recorre las carpetas elegidas y sus subcarpetas buscando audio
     * admitido. Una consulta por carpeta y sin abrir ningún audio: solo
     * nombre, MIME y ruta. [isCancelled] se comprueba entre carpetas.
     */
    fun scan(
        context: Context,
        folders: List<MusicFolder>,
        isCancelled: () -> Boolean = { false },
        onProgress: (MusicScanProgress) -> Unit = {},
    ): MusicScanResult {
        val tracks = ArrayList<MusicTrack>()
        val seenUris = HashSet<String>()
        val unreadable = ArrayList<String>()
        var foldersScanned = 0

        for (folder in folders) {
            if (isCancelled()) break
            val rootId = try {
                DocumentsContract.getTreeDocumentId(folder.uri)
            } catch (e: Exception) {
                null
            }
            if (rootId == null) {
                unreadable.add(folder.name)
                continue
            }
            // Pila de (id de carpeta, ruta legible) para recorrer en anchura
            // sin recursión profunda.
            val pending = ArrayDeque<Pair<String, String>>()
            pending.addLast(rootId to folder.name)
            var rootRead = false
            while (pending.isNotEmpty()) {
                if (isCancelled()) break
                val (dirId, dirPath) = pending.removeFirst()
                val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(folder.uri, dirId)
                val read = try {
                    context.contentResolver.query(
                        childrenUri,
                        arrayOf(
                            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                            DocumentsContract.Document.COLUMN_MIME_TYPE,
                        ),
                        null, null, null,
                    )?.use { cursor ->
                        while (cursor.moveToNext()) {
                            val docId = cursor.getString(0) ?: continue
                            val name = cursor.getString(1) ?: continue
                            val mime = cursor.getString(2)
                            if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                                if (dirPath.count { it == '/' } < MAX_DEPTH) {
                                    pending.addLast(docId to "$dirPath/$name")
                                }
                            } else {
                                val format = MusicLibraryLogic.formatOf(name, mime) ?: continue
                                val uri = DocumentsContract
                                    .buildDocumentUriUsingTree(folder.uri, docId)
                                    .toString()
                                if (seenUris.add(uri)) {
                                    tracks.add(MusicLibraryLogic.trackOf(uri, name, format, dirPath))
                                }
                            }
                        }
                        true
                    } ?: false
                } catch (e: Exception) {
                    false
                }
                if (read) {
                    rootRead = true
                    foldersScanned++
                    onProgress(MusicScanProgress(foldersScanned, tracks.size, dirPath))
                }
            }
            if (!rootRead) unreadable.add(folder.name)
        }

        return MusicScanResult(
            tracks = MusicLibraryLogic.sorted(tracks),
            foldersScanned = foldersScanned,
            unreadableFolders = unreadable,
        )
    }

    // ---------------------------------------------------------------
    // Lista escaneada guardada
    // ---------------------------------------------------------------

    fun loadTracks(context: Context): List<MusicTrack> = try {
        val file = File(context.filesDir, TRACKS_FILE)
        if (file.isFile) MusicLibraryLogic.decode(file.readText()) else emptyList()
    } catch (e: Exception) {
        emptyList()
    }

    /** Guarda la lista escaneada y marca las carpetas como escaneadas. */
    fun saveScan(context: Context, folders: List<MusicFolder>, result: MusicScanResult) {
        val file = File(context.filesDir, TRACKS_FILE)
        val tmp = File(context.filesDir, "$TRACKS_FILE.tmp")
        tmp.writeText(MusicLibraryLogic.encode(result.tracks))
        if (!tmp.renameTo(file)) {
            file.writeText(MusicLibraryLogic.encode(result.tracks))
            tmp.delete()
        }
        writeUriList(context, KEY_SCANNED_FOLDERS, folders.map { it.uri })
        prefs(context).edit()
            .putLong(KEY_LAST_SCAN, System.currentTimeMillis())
            .putInt(KEY_FOLDERS_SCANNED, result.foldersScanned)
            .apply()
    }

    // ---------------------------------------------------------------
    // Metadatos y carátula bajo demanda, con caché
    // ---------------------------------------------------------------

    private val detailsCache = LruCache<String, MusicTrackDetails>(512)

    /** Carátulas ya decodificadas a tamaño de fila, con límite de memoria. */
    private val coverCache = object : LruCache<String, Bitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun cachedDetails(uri: String): MusicTrackDetails? = detailsCache.get(uri)

    fun cachedCover(uri: String): Bitmap? = coverCache.get(uri)

    /**
     * Lee duración, título/artista/álbum y carátula de una canción. Solo se
     * llama para las filas visibles o la seleccionada, nunca en el escaneo.
     * Devuelve los detalles (también si fallan, para no reintentar en bucle)
     * y deja la carátula en caché si la hay.
     */
    fun loadDetails(context: Context, uri: Uri): MusicTrackDetails {
        val key = uri.toString()
        detailsCache.get(key)?.let { return it }
        val retriever = MediaMetadataRetriever()
        val details = try {
            retriever.setDataSource(context, uri)
            val duration = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
            val loaded = MusicTrackDetails(
                title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                    ?.trim()?.ifEmpty { null },
                artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                    ?.trim()?.ifEmpty { null },
                album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                    ?.trim()?.ifEmpty { null },
                durationMs = duration,
            )
            retriever.embeddedPicture?.let { bytes ->
                decodeCover(bytes, 192)?.let { coverCache.put(key, it) }
            }
            loaded
        } catch (e: Exception) {
            MusicTrackDetails()
        } finally {
            try { retriever.release() } catch (_: Exception) {}
        }
        detailsCache.put(key, details)
        return details
    }

    private fun decodeCover(bytes: ByteArray, maxSize: Int): Bitmap? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            null
        } else {
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= maxSize &&
                bounds.outHeight / (sample * 2) >= maxSize
            ) {
                sample *= 2
            }
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        }
    } catch (e: Exception) {
        null
    }

    // ---------------------------------------------------------------

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun readUriList(context: Context, key: String): List<Uri> =
        prefs(context).getString(key, null)
            ?.split('\n')
            ?.filter { it.isNotBlank() }
            ?.map { Uri.parse(it) }
            ?: emptyList()

    private fun writeUriList(context: Context, key: String, uris: List<Uri>) {
        prefs(context).edit()
            .putString(key, uris.joinToString("\n") { it.toString() })
            .apply()
    }
}
