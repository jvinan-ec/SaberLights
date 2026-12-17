package dev.saberlights.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TransferAlertsTest {

    private val on = TransferAlerts.Settings(notificationsEnabled = true, soundEnabled = true)

    @Test
    fun `exito al enviar notifica con sonido de exito`() {
        val alert = TransferAlerts.decide(
            TransferAlerts.Side.SENT, TransferAlerts.Outcome.SUCCESS, on,
            songTitle = "Euforia Mix", artist = "Desconocido",
        )
        assertEquals("Mapa instalado en tus Quest", alert.title)
        assertTrue(alert.body.contains("Euforia Mix"))
        assertTrue(alert.body.contains("Desconocido"))
        assertTrue(alert.showNotification)
        assertEquals(TransferAlerts.Tone.SUCCESS, alert.tone)
    }

    @Test
    fun `exito al recibir notifica con sonido de exito`() {
        val alert = TransferAlerts.decide(
            TransferAlerts.Side.RECEIVED, TransferAlerts.Outcome.SUCCESS, on,
            songTitle = "Euforia Mix",
        )
        assertEquals("Mapa recibido e instalado", alert.title)
        assertTrue(alert.body.contains("Euforia Mix"))
        assertEquals(TransferAlerts.Tone.SUCCESS, alert.tone)
    }

    @Test
    fun `fallos notifican con sonido de error y el motivo`() {
        val sent = TransferAlerts.decide(
            TransferAlerts.Side.SENT, TransferAlerts.Outcome.FAILURE, on,
            errorMessage = "No se pudo conectar con las Quest.",
        )
        assertEquals("No se pudo enviar el mapa", sent.title)
        assertEquals("No se pudo conectar con las Quest.", sent.body)
        assertEquals(TransferAlerts.Tone.ERROR, sent.tone)

        val received = TransferAlerts.decide(
            TransferAlerts.Side.RECEIVED, TransferAlerts.Outcome.FAILURE, on,
        )
        assertEquals("No se pudo instalar el mapa recibido", received.title)
        assertTrue(received.body.contains("CustomLevels"))
        assertEquals(TransferAlerts.Tone.ERROR, received.tone)
    }

    @Test
    fun `ajustes apagan notificacion y sonido por separado`() {
        val noNotifications = TransferAlerts.decide(
            TransferAlerts.Side.SENT, TransferAlerts.Outcome.SUCCESS,
            TransferAlerts.Settings(notificationsEnabled = false, soundEnabled = true),
        )
        assertFalse(noNotifications.showNotification)
        assertEquals(TransferAlerts.Tone.SUCCESS, noNotifications.tone)

        val noSound = TransferAlerts.decide(
            TransferAlerts.Side.RECEIVED, TransferAlerts.Outcome.SUCCESS,
            TransferAlerts.Settings(notificationsEnabled = true, soundEnabled = false),
        )
        assertTrue(noSound.showNotification)
        assertEquals(TransferAlerts.Tone.NONE, noSound.tone)
    }

    @Test
    fun `ids distintos por lado y resultado`() {
        val ids = TransferAlerts.Side.entries.flatMap { side ->
            TransferAlerts.Outcome.entries.map { outcome ->
                TransferAlerts.decide(side, outcome, on).notificationId
            }
        }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun `permiso solo en android 13 o mas y una vez por sesion`() {
        assertTrue(TransferAlerts.shouldRequestPermission(33, on, alreadyGranted = false, alreadyAskedThisSession = false))
        assertFalse(TransferAlerts.shouldRequestPermission(32, on, alreadyGranted = false, alreadyAskedThisSession = false))
        assertFalse(TransferAlerts.shouldRequestPermission(35, on, alreadyGranted = true, alreadyAskedThisSession = false))
        assertFalse(TransferAlerts.shouldRequestPermission(35, on, alreadyGranted = false, alreadyAskedThisSession = true))
        assertFalse(
            TransferAlerts.shouldRequestPermission(
                35,
                TransferAlerts.Settings(notificationsEnabled = false, soundEnabled = true),
                alreadyGranted = false,
                alreadyAskedThisSession = false,
            )
        )
    }
}
