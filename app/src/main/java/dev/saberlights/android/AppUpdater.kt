package dev.saberlights.android

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import dev.saberlights.core.ReleaseAsset
import dev.saberlights.core.ReleaseInfo
import dev.saberlights.core.UpdateCheck
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Todavía no hay ninguna release publicada en GitHub. */
class NoReleasesException : Exception("Todavía no hay ninguna versión publicada en GitHub Releases.")

/**
 * Actualización desde GitHub Releases del repo público, sin tokens.
 *
 * Flujo: consultar la última release, descargar su .apk a la caché de la app
 * y abrir el instalador del sistema. Nunca se instala en silencio: Android
 * (y Horizon OS) siempre piden confirmación al usuario, y antes hay que
 * conceder a SaberLights el permiso de instalar apps desconocidas.
 */
object AppUpdater {

    private const val LATEST_RELEASE_URL =
        "https://api.github.com/repos/jvinan-ec/SaberLights/releases/latest"

    /** Versión instalada (versionName), p. ej. "0.6.0". */
    fun installedVersion(context: Context): String =
        try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "?"
        } catch (e: Exception) {
            "?"
        }

    /** True si el usuario ya permitió a SaberLights instalar apps desconocidas. */
    fun canInstall(context: Context): Boolean =
        context.packageManager.canRequestPackageInstalls()

    /** Ajustes del sistema para conceder el permiso de instalar apps desconocidas. */
    fun unknownSourcesIntent(context: Context): Intent =
        Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /**
     * Consulta la última release. Llamar desde un hilo de IO.
     * Lanza [NoReleasesException] si aún no hay releases (404).
     */
    fun fetchLatestRelease(): ReleaseInfo {
        val conn = (URL(LATEST_RELEASE_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 15_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "SaberLights-Android")
        }
        try {
            when (conn.responseCode) {
                HttpURLConnection.HTTP_NOT_FOUND -> throw NoReleasesException()
                HttpURLConnection.HTTP_OK -> Unit
                else -> throw IOException("GitHub respondió ${conn.responseCode} al buscar actualizaciones.")
            }
            val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val assetsJson = json.optJSONArray("assets")
            val assets = buildList {
                if (assetsJson != null) {
                    for (i in 0 until assetsJson.length()) {
                        val a = assetsJson.optJSONObject(i) ?: continue
                        add(
                            ReleaseAsset(
                                name = a.optString("name"),
                                downloadUrl = a.optString("browser_download_url"),
                                sizeBytes = a.optLong("size", 0),
                                digest = a.optString("digest").ifBlank { null },
                            )
                        )
                    }
                }
            }
            return UpdateCheck.releaseInfo(
                tag = json.optString("tag_name"),
                notes = json.optString("body"),
                assets = assets,
            ) ?: throw IOException("La última release no trae un .apk válido de SaberLights.")
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Descarga el .apk de la release a la caché de la app y lo verifica
     * (tamaño y sha256 si la API lo publica). Llamar desde un hilo de IO.
     * [onProgress] recibe 0f..1f, o -1f si no se conoce el tamaño total.
     */
    fun downloadApk(
        context: Context,
        release: ReleaseInfo,
        onProgress: (Float) -> Unit,
    ): File {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val target = File(dir, "SaberLights-${release.tag}.apk")
        val tmp = File(dir, target.name + ".part")
        tmp.delete()

        var url = release.apk.downloadUrl
        var redirects = 0
        while (true) {
            // Solo se sigue a hosts de descarga de GitHub, también en redirecciones.
            if (!UpdateCheck.isAllowedDownloadUrl(url)) {
                throw IOException("URL de descarga no permitida: $url")
            }
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 30_000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", "SaberLights-Android")
            }
            try {
                when (conn.responseCode) {
                    HttpURLConnection.HTTP_OK -> {
                        val total = conn.contentLengthLong
                        conn.inputStream.use { input ->
                            tmp.outputStream().use { output ->
                                val buffer = ByteArray(64 * 1024)
                                var done = 0L
                                while (true) {
                                    val read = input.read(buffer)
                                    if (read < 0) break
                                    output.write(buffer, 0, read)
                                    done += read
                                    onProgress(if (total > 0) done.toFloat() / total else -1f)
                                }
                            }
                        }
                        verifyDownload(tmp, release.apk)
                        if (target.exists()) target.delete()
                        if (!tmp.renameTo(target)) {
                            tmp.copyTo(target, overwrite = true)
                            tmp.delete()
                        }
                        return target
                    }
                    HttpURLConnection.HTTP_MOVED_PERM,
                    HttpURLConnection.HTTP_MOVED_TEMP,
                    HttpURLConnection.HTTP_SEE_OTHER,
                    307, 308 -> {
                        val location = conn.getHeaderField("Location")
                            ?: throw IOException("GitHub redirigió la descarga sin destino.")
                        if (++redirects > 5) throw IOException("Demasiadas redirecciones al descargar.")
                        url = URL(URL(url), location).toString()
                    }
                    else -> throw IOException("GitHub respondió ${conn.responseCode} al descargar el .apk.")
                }
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun verifyDownload(file: File, asset: ReleaseAsset) {
        if (file.length() <= 0) throw IOException("La descarga quedó vacía.")
        if (asset.sizeBytes > 0 && file.length() != asset.sizeBytes) {
            throw IOException("La descarga está incompleta (${file.length()} de ${asset.sizeBytes} bytes).")
        }
        val expectedSha = asset.digest
            ?.takeIf { it.startsWith("sha256:", ignoreCase = true) }
            ?.substringAfter(':')?.trim()?.lowercase()
        if (!expectedSha.isNullOrBlank()) {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                }
            }
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            if (actual != expectedSha) {
                throw IOException("El .apk descargado no coincide con el publicado (sha256 distinto).")
            }
        }
    }

    /** Intent para abrir el instalador del sistema con el .apk descargado. */
    fun installIntent(context: Context, apk: File): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
