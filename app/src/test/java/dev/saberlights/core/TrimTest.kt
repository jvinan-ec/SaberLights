package dev.saberlights.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrimTest {

    @Test
    fun `validacion acepta un recorte normal`() {
        assertNull(Trim.validate(TrimSpec(30.0, 90.0, 1.0), 180.0))
        assertNull(Trim.validate(TrimSpec(0.0, 180.0), 180.0))
    }

    @Test
    fun `validacion rechaza fin antes que inicio y fuera de la cancion`() {
        assertNotNull(Trim.validate(TrimSpec(90.0, 30.0), 180.0))
        assertNotNull(Trim.validate(TrimSpec(60.0, 60.0), 180.0))
        assertNotNull(Trim.validate(TrimSpec(-1.0, 60.0), 180.0))
        assertNotNull(Trim.validate(TrimSpec(0.0, 200.0), 180.0))
    }

    @Test
    fun `validacion exige duracion minima`() {
        assertNotNull(Trim.validate(TrimSpec(30.0, 35.0), 180.0))
        assertNull(Trim.validate(TrimSpec(30.0, 40.0), 180.0))
    }

    @Test
    fun `validacion rechaza fundido mas largo que el trozo`() {
        assertNotNull(Trim.validate(TrimSpec(0.0, 12.0, 7.0), 180.0))
        assertNull(Trim.validate(TrimSpec(0.0, 12.0, 2.0), 180.0))
    }

    @Test
    fun `frames de inicio y fin segun la frecuencia`() {
        val spec = TrimSpec(1.5, 3.0)
        assertEquals(1500, Trim.startFrame(spec, 1000, 10_000))
        assertEquals(3000, Trim.endFrame(spec, 1000, 10_000))
        // Nunca se sale del audio real aunque el fin pida de más.
        assertEquals(10_000, Trim.endFrame(TrimSpec(0.0, 99.0), 1000, 10_000))
    }

    @Test
    fun `apply extrae el trozo estereo sin tocar el original`() {
        // 10 frames estéreo: L = frame*100, R = -frame*100.
        val samples = ShortArray(20) { i ->
            val frame = i / 2
            if (i % 2 == 0) (frame * 100).toShort() else (-frame * 100).toShort()
        }
        val original = samples.copyOf()
        val out = Trim.apply(samples, channels = 2, sampleRate = 10, TrimSpec(0.2, 0.5))
        assertEquals(6, out.size) // frames 2, 3 y 4
        assertEquals(200, out[0].toInt())
        assertEquals(-200, out[1].toInt())
        assertEquals(400, out[4].toInt())
        assertTrue(original.contentEquals(samples))
    }

    @Test
    fun `fundidos bajan el volumen al entrar y al salir`() {
        val samples = ShortArray(100) { 10_000 }
        val out = Trim.apply(samples, channels = 1, sampleRate = 100, TrimSpec(0.0, 1.0, fadeSec = 0.1))
        assertEquals(0, out.first().toInt())
        assertEquals(0, out.last().toInt())
        assertEquals(10_000, out[50].toInt()) // en el centro, volumen entero
        assertTrue(out[5] in 4_000..6_000) // a mitad del fundido de entrada
        assertTrue(out[94] in 4_000..6_000) // a mitad del de salida
    }

    @Test
    fun `sin fundido las muestras quedan iguales`() {
        val samples = ShortArray(50) { (it * 37).toShort() }
        val out = Trim.apply(samples, channels = 1, sampleRate = 10, TrimSpec(1.0, 3.0))
        assertTrue(out.contentEquals(samples.copyOfRange(10, 30)))
    }

    @Test
    fun `parse y formato de tiempos`() {
        assertEquals(83.0, Trim.parseTime("1:23")!!, 0.001)
        assertEquals(83.5, Trim.parseTime("1:23.5")!!, 0.001)
        assertEquals(83.0, Trim.parseTime("83")!!, 0.001)
        assertNull(Trim.parseTime("1:75"))
        assertNull(Trim.parseTime("abc"))
        assertNull(Trim.parseTime(""))
        assertEquals("1:23", Trim.formatTime(83.0))
        assertEquals("0:05", Trim.formatTime(5.0))
        assertEquals("1:23.5", Trim.formatTime(83.5))
    }

    @Test
    fun `isActive distingue cancion entera de recorte`() {
        assertTrue(!TrimSpec(0.0, 180.0).isActive(180.0))
        assertTrue(TrimSpec(10.0, 180.0).isActive(180.0))
        assertTrue(TrimSpec(0.0, 180.0, fadeSec = 1.0).isActive(180.0))
    }
}
