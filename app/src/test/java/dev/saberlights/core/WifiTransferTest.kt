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

    @Test
    fun `dispositivos guardados sin duplicados al reemparejar`() {
        var list = emptyList<WifiSavedDevice>()
        list = WifiSavedDevices.upsert(
            list,
            WifiSavedDevice(id = "quest-1", name = "Quest 3", host = "192.168.1.50", port = 47821, token = "a".repeat(64)),
        )
        // Android renombra el servicio mDNS y cambia el puerto: mismo Quest.
        list = WifiSavedDevices.upsert(
            list,
            WifiSavedDevice(id = "quest-1", name = "Quest 3 (2)", host = "192.168.1.50", port = 51000, token = "b".repeat(64)),
        )
        assertEquals(1, list.size)
        assertEquals("Quest 3", list[0].name)
        assertEquals(51000, list[0].port)
        assertEquals("b".repeat(64), list[0].token)
    }

    @Test
    fun `limpieza de duplicados antiguos por nombre`() {
        val legacy = listOf(
            WifiSavedDevice(name = "Quest 3", token = "a".repeat(64), lastSeenEpochMs = 1),
            WifiSavedDevice(name = "Quest 3 (2)", token = "b".repeat(64), lastSeenEpochMs = 2),
            WifiSavedDevice(name = "Quest 3 (3)", host = "192.168.1.50", port = 47821, token = "c".repeat(64), lastSeenEpochMs = 3),
            WifiSavedDevice(name = "Pixel 8", token = "d".repeat(64), lastSeenEpochMs = 1),
        )
        val cleaned = WifiSavedDevices.dedupe(legacy)
        assertEquals(2, cleaned.size)
        val quest = cleaned.first { it.name == "Quest 3" }
        assertEquals("c".repeat(64), quest.token)
        assertEquals("192.168.1.50", quest.host)
    }

    @Test
    fun `dos quest distintas con el mismo nombre no se fusionan`() {
        var list = emptyList<WifiSavedDevice>()
        list = WifiSavedDevices.upsert(list, WifiSavedDevice(id = "q1", name = "Quest 3", host = "192.168.1.50", token = "a".repeat(64)))
        list = WifiSavedDevices.upsert(list, WifiSavedDevice(id = "q2", name = "Quest 3", host = "192.168.1.51", token = "b".repeat(64)))
        assertEquals(2, list.size)
    }

    @Test
    fun `eliminar dispositivo guardado`() {
        val quest = WifiSavedDevice(id = "q1", name = "Quest 3", token = "a".repeat(64))
        val pixel = WifiSavedDevice(id = "p1", name = "Pixel 8", token = "b".repeat(64))
        val list = WifiSavedDevices.remove(listOf(quest, pixel), quest.key)
        assertEquals(listOf(pixel), list)
    }

    @Test
    fun `guardados codificacion de ida y vuelta`() {
        val devices = listOf(
            WifiSavedDevice(id = "q1", name = "Quest 3\tde Jonathan", host = "192.168.1.50", port = 47821, token = "a".repeat(64), lastSeenEpochMs = 123L),
        )
        assertEquals(devices, WifiSavedDevices.decode(WifiSavedDevices.encode(devices)))
        assertTrue(WifiSavedDevices.decode(null).isEmpty())
        assertTrue(WifiSavedDevices.decode("basura").isEmpty())
    }

    @Test
    fun `buscar guardado por id nombre renombrado o ip`() {
        val saved = listOf(
            WifiSavedDevice(id = "q1", name = "Quest 3", host = "192.168.1.50", token = "a".repeat(64)),
        )
        assertNotNull(WifiSavedDevices.find(saved, id = "q1"))
        assertNotNull(WifiSavedDevices.find(saved, name = "Quest 3 (4)"))
        assertNotNull(WifiSavedDevices.find(saved, name = "Otro", host = "192.168.1.50"))
        assertNull(WifiSavedDevices.find(saved, id = "otra", name = "Quest 3"))
    }
}
