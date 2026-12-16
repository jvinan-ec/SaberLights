package dev.saberlights.android

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import dev.saberlights.core.CustomLevelsNaming
import dev.saberlights.core.CustomLevelsPaths
import java.io.File
import java.util.zip.ZipInputStream

/** Estado de la carpeta CustomLevels recordada por la app. */
sealed interface CustomLevelsStatus {
    /** Todavía no se ha elegido carpeta: el flujo es guardar el .zip a mano. */
    data object NotChosen : CustomLevelsStatus

    /** Carpeta elegida y accesible con permiso de escritura. */
    data class Accessible(val folderName: String) : CustomLevelsStatus

    /** Había una carpeta recordada, pero ya no se puede acceder a ella. */
    data class Inaccessible(val folderName: String?) : CustomLevelsStatus
}

data class CustomLevelsInstallResult(
    /** Nombre real de la subcarpeta creada dentro de CustomLevels. */
    val folderName: String,
    /** True si el .zip temporal creado por la app se borró tras instalar. */
    val tempZipDeleted: Boolean,
)

/**
 * Instalación automática de mapas en la carpeta CustomLevels de Beat Saber.
 *
 * Android y Horizon OS no dejan escribir libremente en las carpetas de otra
 * app, así que se usa SAF: el usuario elige la carpeta una vez con
 * OpenDocumentTree, el permiso URI se hace persistente y queda guardado en
 * preferencias. A partir de ahí la app «detecta» la carpeta recordada en cada
 * apertura y, al crear un mapa, descomprime el .zip dentro de ella.
 *
 * Seguridad: las rutas del .zip se validan contra zip-slip antes de crear
 * nada, nunca se sobrescribe una carpeta existente (se usa un sufijo
 * «(2)», «(3)»…), si algo falla se deshace solo lo creado en esta operación
 * y el .zip temporal NO se borra, para que el mapa no se pierda y se pueda
 * guardar a mano con el flujo de siempre. El .zip temporal es un archivo
 * propio de la caché de la app; es el único archivo que se borra, y solo
 * tras verificar que el mapa quedó instalado.
 */
object CustomLevelsInstaller {

    private const val PREFS = "saberlights"
    private const val KEY_URI = "customLevelsUri"
    private const val KEY_AUTO_INSTALL = "customLevelsAutoInstall"
    private const val TEMP_ZIP_NAME = "saberlights-customlevels-temp.zip"
    private const val MAX_ENTRIES = 200
    private const val MAX_TOTAL_BYTES = 300L * 1024 * 1024

    /**
     * URI inicial para abrir el selector de carpetas (SAF) directamente en una
     * ruta candidata de CustomLevels del almacenamiento principal. Si la
     * carpeta no existe en ese dispositivo, el selector del sistema debería
     * caer a una ubicación navegable; el usuario siempre puede navegar a mano
     * usando la ruta exacta que muestra la interfaz.
     */
    fun initialPickerUri(candidatePath: String = CustomLevelsPaths.SONGCORE): Uri =
        DocumentsContract.buildTreeDocumentUri(
            "com.android.externalstorage.documents",
            "primary:" + CustomLevelsPaths.relativeToPrimaryStorage(candidatePath),
        )

    fun autoInstallEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_AUTO_INSTALL, true)

    fun setAutoInstallEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTO_INSTALL, enabled).apply()
    }

    /**
     * Guarda la carpeta elegida con el selector del sistema, haciendo el
     * permiso persistente para no tener que elegirla en cada sesión.
     */
    fun rememberFolder(context: Context, treeUri: Uri): CustomLevelsStatus {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        try {
            context.contentResolver.takePersistableUriPermission(treeUri, flags)
        } catch (e: SecurityException) {
            // Algunos selectores no ofrecen permiso persistente: se guarda la
            // URI igualmente y el estado reflejará si sigue accesible.
        }
        prefs(context).edit().putString(KEY_URI, treeUri.toString()).apply()
        return status(context)
    }

    /** Comprueba si la carpeta recordada sigue accesible con escritura. */
    fun status(context: Context): CustomLevelsStatus {
        val uri = rememberedUri(context) ?: return CustomLevelsStatus.NotChosen
        val folder = try {
            DocumentFile.fromTreeUri(context, uri)
        } catch (e: Exception) {
            null
        }
        val name = folder?.name ?: fallbackName(uri)
        val persistedWrite = context.contentResolver.persistedUriPermissions
            .any { it.uri == uri && it.isWritePermission }
        val accessible = folder != null && folder.exists() && folder.isDirectory &&
            folder.canWrite() && persistedWrite
        return if (accessible) CustomLevelsStatus.Accessible(name ?: "CustomLevels")
        else CustomLevelsStatus.Inaccessible(name)
    }

    /**
     * Descomprime [zipBytes] en una subcarpeta nueva dentro de CustomLevels.
     * Lanza una excepción con mensaje claro si no se puede; en ese caso el
     * .zip temporal queda en la caché y el llamador conserva los bytes para
     * guardarlos a mano.
     */
    fun install(context: Context, zipBytes: ByteArray, rawFolderName: String): CustomLevelsInstallResult {
        val treeUri = rememberedUri(context)
            ?: throw IllegalStateException("No hay carpeta CustomLevels elegida.")
        // fromTreeUri puede devolver null: se trata igual que una carpeta no accesible
        val tree = DocumentFile.fromTreeUri(context, treeUri)
            ?.takeIf { it.exists() && it.isDirectory && it.canWrite() }
            ?: throw IllegalStateException("La carpeta CustomLevels ya no está accesible. Elígela de nuevo.")

        // El .zip que crea la app: archivo temporal propio en su caché.
        val tempZip = File(context.cacheDir, TEMP_ZIP_NAME)
        tempZip.writeBytes(zipBytes)

        // Validar todo el contenido antes de crear nada en CustomLevels.
        val entries = readEntries(tempZip)
        if (entries.none { it.path.equals("info.dat", ignoreCase = true) }) {
            throw IllegalStateException("El .zip no contiene Info.dat en la raíz. ¿Es un mapa de Beat Saber?")
        }

        val existingNames = tree.listFiles().mapNotNull { it.name }
        val folderName = CustomLevelsNaming.uniqueFolderName(
            CustomLevelsNaming.folderName(rawFolderName),
            existingNames,
        )
        val songFolder = tree.createDirectory(folderName)
            ?: throw IllegalStateException("No se pudo crear la carpeta «$folderName» en CustomLevels.")

        val createdFiles = mutableListOf<DocumentFile>()
        val createdDirs = mutableListOf<DocumentFile>()
        try {
            val dirsByPath = mutableMapOf("" to songFolder)
            // Primero las carpetas, luego los archivos, de menos a más profundo.
            val ordered = entries.sortedWith(compareBy({ !it.isDirectory }, { it.path.count { c -> c == '/' } }))
            for (entry in ordered) {
                if (entry.isDirectory) {
                    ensureDir(entry.path, dirsByPath, createdDirs)
                } else {
                    val parentPath = entry.path.substringBeforeLast('/', "")
                    val parent = ensureDir(parentPath, dirsByPath, createdDirs)
                    val fileName = entry.path.substringAfterLast('/')
                    // "*/*" para que el proveedor conserve el nombre exacto
                    // (Info.dat, song.ogg…) sin añadir otra extensión.
                    val file = parent.createFile("*/*", fileName)
                        ?: throw IllegalStateException("No se pudo crear «$fileName» en CustomLevels.")
                    createdFiles += file
                    context.contentResolver.openOutputStream(file.uri, "wt")?.use { it.write(entry.bytes) }
                        ?: throw IllegalStateException("No se pudo escribir «$fileName» en CustomLevels.")
                    if (file.length() != entry.bytes.size.toLong()) {
                        throw IllegalStateException("«$fileName» no se escribió completo en CustomLevels.")
                    }
                }
            }
            // Verificación final: Info.dat presente en la carpeta instalada.
            val installedNames = songFolder.listFiles().mapNotNull { it.name }
            if (installedNames.none { it.equals("info.dat", ignoreCase = true) }) {
                throw IllegalStateException("La instalación no se pudo verificar (falta Info.dat).")
            }
        } catch (t: Throwable) {
            // Deshacer solo lo creado en esta operación; el .zip temporal se
            // queda en la caché y el mapa se puede guardar a mano.
            createdFiles.asReversed().forEach { runCatching { it.delete() } }
            createdDirs.asReversed().forEach { runCatching { it.delete() } }
            runCatching { songFolder.delete() }
            throw t
        }

        // Instalación verificada: ahora sí, se borra el .zip que creó la app.
        val deleted = runCatching { tempZip.delete() }.getOrDefault(false)
        return CustomLevelsInstallResult(
            folderName = songFolder.name ?: folderName,
            tempZipDeleted = deleted,
        )
    }

    // ---------------------------------------------------------------

    private class ZipEntryData(val path: String, val bytes: ByteArray, val isDirectory: Boolean)

    private fun readEntries(tempZip: File): List<ZipEntryData> {
        val entries = mutableListOf<ZipEntryData>()
        val seen = mutableSetOf<String>()
        var total = 0L
        ZipInputStream(tempZip.inputStream()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entries.size >= MAX_ENTRIES) {
                    throw IllegalStateException("El .zip tiene demasiados archivos.")
                }
                val path = CustomLevelsNaming.safeEntryPath(entry.name)
                    ?: throw IllegalStateException("El .zip contiene una ruta no válida: «${entry.name}».")
                if (!seen.add(path.lowercase())) {
                    throw IllegalStateException("El .zip contiene un archivo repetido: «$path».")
                }
                if (entry.isDirectory) {
                    entries += ZipEntryData(path, ByteArray(0), isDirectory = true)
                } else {
                    val data = zip.readBytes()
                    total += data.size
                    if (total > MAX_TOTAL_BYTES) {
                        throw IllegalStateException("El .zip es demasiado grande para instalarlo.")
                    }
                    entries += ZipEntryData(path, data, isDirectory = false)
                }
            }
        }
        if (entries.none { !it.isDirectory }) {
            throw IllegalStateException("El .zip está vacío.")
        }
        return entries
    }

    private fun ensureDir(
        path: String,
        dirsByPath: MutableMap<String, DocumentFile>,
        createdDirs: MutableList<DocumentFile>,
    ): DocumentFile {
        dirsByPath[path]?.let { return it }
        val parentPath = path.substringBeforeLast('/', "")
        val parent = ensureDir(parentPath, dirsByPath, createdDirs)
        val name = path.substringAfterLast('/')
        val dir = parent.findFile(name)?.takeIf { it.isDirectory }
            ?: parent.createDirectory(name)?.also { createdDirs += it }
            ?: throw IllegalStateException("No se pudo crear la carpeta «$name» en CustomLevels.")
        dirsByPath[path] = dir
        return dir
    }

    /** Carpeta CustomLevels recordada y accesible, o null si no la hay. */
    fun rememberedTreeFolder(context: Context): DocumentFile? {
        val uri = rememberedUri(context) ?: return null
        return try {
            DocumentFile.fromTreeUri(context, uri)
                ?.takeIf { it.exists() && it.isDirectory && it.canWrite() }
        } catch (e: Exception) {
            null
        }
    }

    /**
     * URI del árbol CustomLevels autorizado, para operar dentro de él con
     * URIs «using tree» (p. ej. abrir una canción instalada por su
     * documentId sin pedir un permiso nuevo para la subcarpeta).
     */
    fun rememberedTreeUri(context: Context): Uri? = rememberedUri(context)

    private fun rememberedUri(context: Context): Uri? =
        prefs(context).getString(KEY_URI, null)?.let { runCatching { Uri.parse(it) }.getOrNull() }

    private fun fallbackName(uri: Uri): String? =
        uri.lastPathSegment?.substringAfterLast(':')?.substringAfterLast('/')?.takeIf { it.isNotBlank() }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
