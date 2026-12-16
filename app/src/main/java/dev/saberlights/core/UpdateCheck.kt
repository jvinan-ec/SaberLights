package dev.saberlights.core

/**
 * Lógica pura de actualización desde GitHub Releases (con tests).
 *
 * La parte de red y de Android vive en `android/AppUpdater.kt`; aquí solo se
 * decide si una versión es más nueva y qué asset .apk de la release vale.
 */

/** Un asset de una release de GitHub, tal como lo devuelve la API. */
data class ReleaseAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long = 0,
    /** Digest opcional de la API, p. ej. "sha256:abc…". */
    val digest: String? = null,
)

/** La última release publicada, ya validada para actualizar. */
data class ReleaseInfo(
    val tag: String,
    /** Versión sin la «v» inicial, p. ej. "0.6.0". */
    val version: String,
    val notes: String,
    val apk: ReleaseAsset,
)

object UpdateCheck {

    /**
     * Hosts desde los que se acepta descargar el APK: la URL inicial de la
     * release (github.com) y los hosts a los que GitHub redirige la descarga
     * de assets. Nada más, aunque la API devolviera otra cosa.
     */
    private val ALLOWED_HOSTS = setOf(
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
    )

    /**
     * Parsea "v0.6.0", "0.6.0" o "0.6" a lista de números. Devuelve null si
     * no es una versión numérica simple (se ignora un sufijo tipo "-beta").
     */
    fun parseVersion(raw: String?): List<Int>? {
        val clean = raw?.trim()?.removePrefix("v")?.removePrefix("V") ?: return null
        val core = clean.substringBefore('-').substringBefore('+')
        if (core.isEmpty()) return null
        val parts = core.split('.')
        if (parts.size > 4) return null
        val numbers = parts.map { it.toIntOrNull() ?: return null }
        if (numbers.any { it < 0 }) return null
        return numbers
    }

    /** Compara dos versiones; null si alguna no se puede parsear. */
    fun compareVersions(a: String?, b: String?): Int? {
        val va = parseVersion(a) ?: return null
        val vb = parseVersion(b) ?: return null
        val len = maxOf(va.size, vb.size)
        for (i in 0 until len) {
            val x = va.getOrElse(i) { 0 }
            val y = vb.getOrElse(i) { 0 }
            if (x != y) return x.compareTo(y)
        }
        return 0
    }

    /** True solo si [latest] es estrictamente más nueva que [installed]. */
    fun isNewer(latest: String?, installed: String?): Boolean =
        (compareVersions(latest, installed) ?: 0) > 0

    /** True si la URL es https y de un host de descargas de GitHub. */
    fun isAllowedDownloadUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val rest = url.removePrefix("https://")
        if (rest == url) return false // no era https
        val host = rest.substringBefore('/').substringBefore('?')
            .substringAfter('@').substringBefore(':').lowercase()
        return host in ALLOWED_HOSTS
    }

    /**
     * Elige el asset .apk de la release: debe terminar en .apk y su URL debe
     * ser de GitHub. Si hay varios, prefiere el que empieza por SaberLights.
     */
    fun selectApkAsset(assets: List<ReleaseAsset>): ReleaseAsset? {
        val apks = assets.filter {
            it.name.endsWith(".apk", ignoreCase = true) && isAllowedDownloadUrl(it.downloadUrl)
        }
        return apks.firstOrNull { it.name.startsWith("SaberLights", ignoreCase = true) }
            ?: apks.firstOrNull()
    }

    /**
     * Construye la ReleaseInfo desde los datos crudos de la API, o null si la
     * etiqueta no es una versión válida o no hay un .apk descargable.
     */
    fun releaseInfo(tag: String?, notes: String?, assets: List<ReleaseAsset>): ReleaseInfo? {
        val cleanTag = tag?.trim().orEmpty()
        if (parseVersion(cleanTag) == null) return null
        val apk = selectApkAsset(assets) ?: return null
        return ReleaseInfo(
            tag = cleanTag,
            version = cleanTag.removePrefix("v").removePrefix("V"),
            notes = notes?.trim().orEmpty(),
            apk = apk,
        )
    }
}
