package dev.saberlights.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckTest {

    @Test
    fun parsesVersionsWithAndWithoutV() {
        assertEquals(listOf(0, 6, 0), UpdateCheck.parseVersion("v0.6.0"))
        assertEquals(listOf(0, 6, 0), UpdateCheck.parseVersion("0.6.0"))
        assertEquals(listOf(1, 2), UpdateCheck.parseVersion(" 1.2 "))
        assertNull(UpdateCheck.parseVersion("vX.Y.Z"))
        assertNull(UpdateCheck.parseVersion(""))
        assertNull(UpdateCheck.parseVersion(null))
    }

    @Test
    fun comparesVersionsNumerically() {
        assertTrue(UpdateCheck.isNewer("v0.6.0", "0.5.0"))
        assertTrue(UpdateCheck.isNewer("0.10.0", "0.9.9"))
        assertTrue(UpdateCheck.isNewer("1.0.0", "0.99.99"))
        assertFalse(UpdateCheck.isNewer("v0.6.0", "0.6.0"))
        assertFalse(UpdateCheck.isNewer("v0.5.0", "0.6.0"))
        // Una etiqueta rara nunca se ofrece como actualización.
        assertFalse(UpdateCheck.isNewer("release-final", "0.6.0"))
    }

    @Test
    fun onlyGitHubHttpsUrlsAreAllowed() {
        assertTrue(
            UpdateCheck.isAllowedDownloadUrl(
                "https://github.com/jvinan-ec/SaberLights/releases/download/v0.6.0/SaberLights-v0.6.0.apk"
            )
        )
        assertTrue(UpdateCheck.isAllowedDownloadUrl("https://objects.githubusercontent.com/abc?x=1"))
        assertTrue(UpdateCheck.isAllowedDownloadUrl("https://release-assets.githubusercontent.com/abc"))
        assertFalse(UpdateCheck.isAllowedDownloadUrl("http://github.com/x.apk"))
        assertFalse(UpdateCheck.isAllowedDownloadUrl("https://evil.example.com/SaberLights.apk"))
        assertFalse(UpdateCheck.isAllowedDownloadUrl("https://github.com.evil.example.com/x.apk"))
        assertFalse(UpdateCheck.isAllowedDownloadUrl(null))
    }

    @Test
    fun selectsTheSaberLightsApkAsset() {
        val assets = listOf(
            ReleaseAsset("notas.txt", "https://github.com/x/notas.txt"),
            ReleaseAsset("otro.apk", "https://github.com/x/otro.apk"),
            ReleaseAsset(
                "SaberLights-v0.6.0.apk",
                "https://github.com/jvinan-ec/SaberLights/releases/download/v0.6.0/SaberLights-v0.6.0.apk",
                sizeBytes = 1234,
            ),
            ReleaseAsset("SaberLights-malo.apk", "https://evil.example.com/SaberLights-malo.apk"),
        )
        val picked = UpdateCheck.selectApkAsset(assets)
        assertEquals("SaberLights-v0.6.0.apk", picked?.name)
        assertEquals(1234L, picked?.sizeBytes)
    }

    @Test
    fun releaseInfoNeedsValidTagAndApk() {
        val apk = ReleaseAsset("SaberLights-v0.6.0.apk", "https://github.com/x/SaberLights-v0.6.0.apk")
        val info = UpdateCheck.releaseInfo("v0.6.0", "  Novedades  ", listOf(apk))
        assertEquals("0.6.0", info?.version)
        assertEquals("Novedades", info?.notes)
        assertNull(UpdateCheck.releaseInfo("sin-version", "", listOf(apk)))
        assertNull(UpdateCheck.releaseInfo("v0.6.0", "", emptyList()))
    }
}
