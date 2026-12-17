package dev.saberlights.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WifiTransferTest {

    @Test
    fun `codigo de emparejamiento de 6 digitos`() {
        repeat(50) {
            val code = WifiProtocol.newPairingCode()
            assertTrue(code, WifiProtocol.isValidPairingCode(code))
        }
        assertFalse(WifiProtocol.isValidPairingCode("12345"))
        assertFalse(WifiProtocol.isValidPairingCode("1234567"))
        assertFalse(WifiProtocol.isValidPairingCode("12a456"))
        assertTrue(WifiProtocol.codesMatch("012345", "012345"))
        assertFalse(WifiProtocol.codesMatch("012345", "12345"))
        assertFalse(WifiProtocol.codesMatch("012345", null))
    }

    @Test
    fun `token valido y hash sin guardar el token`() {
        val token = WifiProtocol.newPairingToken()
        assertTrue(WifiProtocol.isValidToken(token))
        assertFalse(WifiProtocol.isValidToken("abc"))
        assertFalse(WifiProtocol.isValidToken(null))
        val hash = WifiProtocol.tokenHash(token)
        assertEquals(64, hash.length)
        assertTrue(hash != token)
        assertTrue(WifiProtocol.tokenMatches(token, listOf(hash)))
        assertFalse(WifiProtocol.tokenMatches(WifiProtocol.newPairingToken(), listOf(hash)))
        assertFalse(WifiProtocol.tokenMatches(null, listOf(hash)))
    }

    @Test
    fun `nombre de dispositivo presentable`() {
        assertEquals("SM-S928B (Quest)", WifiProtocol.deviceDisplayName("SM-S928B", isQuest = true))
        assertEquals("Meta Quest 3", WifiProtocol.deviceDisplayName("Meta Quest 3", isQuest = true))
        assertEquals("Mis Quest", WifiProtocol.deviceDisplayName(null, isQuest = true))
        assertEquals("Mi móvil", WifiProtocol.deviceDisplayName("  ", isQuest = false))
        assertEquals("Pixel 8", WifiProtocol.deviceDisplayName("Pixel  8", isQuest = false))
    }

    @Test
    fun `limites de tamano de subida`() {
        assertNotNull(WifiProtocol.uploadSizeError(null))
        assertNotNull(WifiProtocol.uploadSizeError(0))
        assertNotNull(WifiProtocol.uploadSizeError(WifiProtocol.MAX_ZIP_BYTES + 1))
        assertNull(WifiProtocol.uploadSizeError(1024))
        assertNull(WifiProtocol.uploadSizeError(WifiProtocol.MAX_ZIP_BYTES))
    }

    @Test
    fun `nombre de carpeta desde el zip`() {
        assertEquals("Euforia Mix", WifiProtocol.folderNameFromFile("Euforia Mix.zip"))
        assertEquals("mapa", WifiProtocol.folderNameFromFile("C:\\descargas\\mapa.ZIP"))
        assertEquals("Mapa recibido por WiFi", WifiProtocol.folderNameFromFile(null))
        assertEquals("Mapa recibido por WiFi", WifiProtocol.folderNameFromFile(".zip"))
    }

    @Test
    fun `parseo de cabecera http`() {
        val request = WifiHttp.parseRequestHead(
            "POST /upload HTTP/1.1\r\nHost: 192.168.1.50:54321\r\n" +
                "Content-Length: 12345\r\nX-Saber-Token: abc\r\n\r\n"
        )
        assertNotNull(request)
        assertEquals("POST", request!!.method)
        assertEquals("/upload", request.path)
        assertEquals(12345L, request.contentLength)
        assertEquals("abc", request.header(WifiProtocol.HEADER_TOKEN))
        assertNull(WifiHttp.parseRequestHead("BORRAR /upload HTTP/1.1\r\n\r\n"))
        assertNull(WifiHttp.parseRequestHead(""))
    }

    @Test
    fun `json minimo de ida y vuelta`() {
        val body = "{\"code\":\"012345\",\"name\":${WifiHttp.jsonString("Quest \"de Jonathan\"")}}"
        assertEquals("012345", WifiHttp.jsonField(body, "code"))
        assertEquals("Quest \"de Jonathan\"", WifiHttp.jsonField(body, "name"))
        assertNull(WifiHttp.jsonField(body, "token"))
        val response = WifiHttp.response(200, "OK", "{\"ok\":true}").toString(Charsets.UTF_8)
        assertTrue(response.startsWith("HTTP/1.1 200 OK"))
        assertTrue(response.contains("Content-Length: 11"))
    }
}
