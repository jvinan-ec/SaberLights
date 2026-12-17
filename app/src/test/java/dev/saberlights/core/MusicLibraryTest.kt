package dev.saberlights.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Biblioteca de música del dispositivo: formatos, orden, buscador e índice. */
class MusicLibraryTest {

    private fun track(fileName: String, folder: String = "Musica") =
        MusicLibraryLogic.trackOf(
            uri = "content://tree/$folder/$fileName",
            fileName = fileName,
            format = MusicLibraryLogic.formatOf(fileName) ?: "MP3",
            folder = folder,
        )

    @Test
    fun supportedFormatsByExtension() {
        assertEquals("MP3", MusicLibraryLogic.formatOf("cancion.mp3"))
        assertEquals("MP3", MusicLibraryLogic.formatOf("CANCION.MP3"))
        assertEquals("OGG", MusicLibraryLogic.formatOf("cancion.ogg"))
        assertEquals("EGG", MusicLibraryLogic.formatOf("cancion.egg"))
        assertEquals("OPUS", MusicLibraryLogic.formatOf("cancion.opus"))
        assertEquals("M4A", MusicLibraryLogic.formatOf("cancion.m4a"))
        assertEquals("AAC", MusicLibraryLogic.formatOf("cancion.aac"))
        assertEquals("WAV", MusicLibraryLogic.formatOf("cancion.wav"))
        assertEquals("FLAC", MusicLibraryLogic.formatOf("cancion.flac"))
    }

    @Test
    fun unsupportedFilesAreRejected() {
        assertNull(MusicLibraryLogic.formatOf("portada.jpg"))
        assertNull(MusicLibraryLogic.formatOf("cancion.wma"))
        assertNull(MusicLibraryLogic.formatOf("notas.txt"))
        assertNull(MusicLibraryLogic.formatOf("sin-extension"))
        assertFalse(MusicLibraryLogic.isSupportedAudio("video.mp4", "video/mp4"))
        // La extensión manda: un .wma no se cuela aunque el MIME diga audio.
        assertNull(MusicLibraryLogic.formatOf("cancion.wma", "audio/mpeg"))
    }

    @Test
    fun formatFromMimeWhenNoExtension() {
        assertEquals("MP3", MusicLibraryLogic.formatOf("cancion", "audio/mpeg"))
        assertEquals("FLAC", MusicLibraryLogic.formatOf("cancion", "audio/flac"))
        assertNull(MusicLibraryLogic.formatOf("cancion", "image/png"))
        assertNull(MusicLibraryLogic.formatOf("cancion", null))
    }

    @Test
    fun titleAndArtistFromFileName() {
        assertEquals(
            "Euforia Mix" to "DJ Ñandú",
            MusicLibraryLogic.titleArtistFromFileName("DJ Ñandú - Euforia Mix.mp3"),
        )
        assertEquals(
            "Solo título" to null,
            MusicLibraryLogic.titleArtistFromFileName("Solo título.flac"),
        )
        assertEquals(
            "Con guiones bajos" to null,
            MusicLibraryLogic.titleArtistFromFileName("Con_guiones_bajos.ogg"),
        )
        // Solo se parte por el primer « - ».
        assertEquals(
            "Tema - Remix" to "Artista",
            MusicLibraryLogic.titleArtistFromFileName("Artista - Tema - Remix.m4a"),
        )
    }

    @Test
    fun alphabeticalOrderIgnoresAccentsAndCase() {
        val sorted = MusicLibraryLogic.sorted(
            listOf(
                track("Zapato.mp3"),
                track("árbol.mp3"),
                track("Banana.mp3"),
                track("Ábaco.mp3"),
            )
        )
        assertEquals(listOf("Ábaco", "árbol", "Banana", "Zapato"), sorted.map { it.title })
    }

    @Test
    fun searchMatchesTitleArtistAndFolderWithoutAccents() {
        val tracks = MusicLibraryLogic.sorted(
            listOf(
                track("DJ Ñandú - Euforia Mix.mp3", folder = "Musica/Electrónica"),
                track("Otra canción.mp3", folder = "Musica/Rock"),
            )
        )
        assertEquals(1, MusicLibraryLogic.filter(tracks, "euforia nandu").size)
        assertEquals(1, MusicLibraryLogic.filter(tracks, "ELECTRONICA").size)
        assertEquals(1, MusicLibraryLogic.filter(tracks, "rock otra").size)
        assertEquals(0, MusicLibraryLogic.filter(tracks, "euforia rock").size)
        assertEquals(2, MusicLibraryLogic.filter(tracks, "  ").size)
    }

    @Test
    fun alphabetIndexPointsAtFirstSongOfEachLetter() {
        val tracks = MusicLibraryLogic.sorted(
            listOf(
                track("Zapato.mp3"),
                track("123 Numeros.mp3"),
                track("Ábaco.mp3"),
                track("Banana.mp3"),
                track("Árbol.mp3"),
            )
        )
        // Orden: «123 Numeros» (#), Ábaco, Árbol, Banana, Zapato.
        assertEquals(mapOf('#' to 0, 'A' to 1, 'B' to 3, 'Z' to 4), MusicLibraryLogic.alphabetIndex(tracks))
        assertEquals(listOf('#', 'A', 'B', 'Z'), MusicLibraryLogic.indexLetters(tracks))
        assertEquals('#', MusicLibraryLogic.indexLetter("¡123!"))
        assertEquals('H', MusicLibraryLogic.indexLetter("¡Hola!"))
        assertEquals('N', MusicLibraryLogic.indexLetter("Ñandú"))
    }

    @Test
    fun durationFormatting() {
        assertEquals("--:--", MusicLibraryLogic.formatDuration(null))
        assertEquals("0:00", MusicLibraryLogic.formatDuration(0))
        assertEquals("3:45", MusicLibraryLogic.formatDuration(225_000))
        assertEquals("1:02:03", MusicLibraryLogic.formatDuration(3_723_000))
    }

    @Test
    fun encodeDecodeRoundTripWithThousandsOfTracks() {
        val tracks = (1..4009).map { i ->
            track("Artista $i - Canción\tcon\\raros $i.mp3", folder = "Musica/Carpeta $i")
        }
        val decoded = MusicLibraryLogic.decode(MusicLibraryLogic.encode(tracks))
        assertEquals(tracks.size, decoded.size)
        assertEquals(tracks.first(), decoded.first())
        assertEquals(tracks.last(), decoded.last())
    }

    @Test
    fun decodeRejectsUnknownContent() {
        assertTrue(MusicLibraryLogic.decode("").isEmpty())
        assertTrue(MusicLibraryLogic.decode("otra cosa\ncon lineas").isEmpty())
        assertTrue(MusicLibraryLogic.decode("SABERLIGHTS-MUSICA-1").isEmpty())
    }
}
