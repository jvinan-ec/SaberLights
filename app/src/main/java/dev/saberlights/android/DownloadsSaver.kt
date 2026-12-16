package dev.saberlights.android

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore

/**
 * Guarda un .zip en Descargas/SaberLights usando MediaStore.
 *
 * Desde Android 10 (minSdk de la app) una app puede insertar archivos propios
 * en Descargas sin pedir ningún permiso de almacenamiento. Es la vía de
 * guardado pensada para las Quest, donde el selector de documentos (SAF)
 * puede no estar disponible o ser incómodo con el láser; en el móvil se sigue
 * usando el selector de siempre.
 */
object DownloadsSaver {

    /** Devuelve la ruta visible («Descargas/SaberLights/nombre.zip»). */
    fun saveZip(context: Context, displayName: String, bytes: ByteArray): String {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, displayName)
            put(MediaStore.Downloads.MIME_TYPE, "application/zip")
            put(
                MediaStore.Downloads.RELATIVE_PATH,
                Environment.DIRECTORY_DOWNLOADS + "/SaberLights",
            )
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("No se pudo crear el archivo en Descargas.")
        try {
            resolver.openOutputStream(uri)?.use { it.write(bytes) }
                ?: throw IllegalStateException("No se pudo escribir el archivo en Descargas.")
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } catch (e: Exception) {
            try {
                resolver.delete(uri, null, null)
            } catch (_: Exception) {
            }
            throw e
        }
        return "Descargas/SaberLights/$displayName"
    }
}
