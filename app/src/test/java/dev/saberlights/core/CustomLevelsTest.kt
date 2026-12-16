package dev.saberlights.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CustomLevelsTest {

    @Test
    fun candidatePathsPreferSongCoreOverSongLoader() {
        assertEquals(
            listOf(
                "/sdcard/ModData/com.beatgames.beatsaber/Mods/SongCore/CustomLevels",
                "/sdcard/ModData/com.beatgames.beatsaber/Mods/SongLoader/CustomLevels",
            ),
            CustomLevelsPaths.CANDIDATES,
        )
        assertEquals(
            "ModData/com.beatgames.beatsaber/Mods/SongCore/CustomLevels",
            CustomLevelsPaths.relativeToPrimaryStorage(CustomLevelsPaths.SONGCORE),
        )
    }

    @Test
    fun folderNameSanitizesTitle() {
        assertEquals("Euforia Mix", CustomLevelsNaming.folderName("  Euforia Mix  "))
        // Los separadores y caracteres no válidos se sustituyen por espacios.
        assertEquals("AC DC Live", CustomLevelsNaming.folderName("AC/DC: Live?"))
        assertEquals("Canción", CustomLevelsNaming.folderName("..Canción.."))
        assertEquals("Mapa SaberLights", CustomLevelsNaming.folderName("  ///  "))
        assertEquals("Mapa SaberLights", CustomLevelsNaming.folderName(""))
    }

    @Test
    fun uniqueFolderNameAvoidsExistingFolders() {
        assertEquals("Canción", CustomLevelsNaming.uniqueFolderName("Canción", emptyList()))
        assertEquals(
            "Canción (2)",
            CustomLevelsNaming.uniqueFolderName("Canción", listOf("canción", "Otra")),
        )
        assertEquals(
            "Canción (3)",
            CustomLevelsNaming.uniqueFolderName("Canción", listOf("Canción", "Canción (2)")),
        )
    }

    @Test
    fun safeEntryPathAcceptsMapFiles() {
        assertEquals("Info.dat", CustomLevelsNaming.safeEntryPath("Info.dat"))
        assertEquals("song.ogg", CustomLevelsNaming.safeEntryPath("song.ogg"))
        assertEquals("sub/cover.png", CustomLevelsNaming.safeEntryPath("sub/cover.png"))
        assertEquals("sub", CustomLevelsNaming.safeEntryPath("sub/"))
        assertEquals("sub/cover.png", CustomLevelsNaming.safeEntryPath("sub\\cover.png"))
    }

    @Test
    fun safeEntryPathRejectsZipSlip() {
        assertNull(CustomLevelsNaming.safeEntryPath("../evil.dat"))
        assertNull(CustomLevelsNaming.safeEntryPath("sub/../../evil.dat"))
        assertNull(CustomLevelsNaming.safeEntryPath("/etc/passwd"))
        assertNull(CustomLevelsNaming.safeEntryPath("C:\\evil.dat"))
        assertNull(CustomLevelsNaming.safeEntryPath("..\\evil.dat"))
        assertNull(CustomLevelsNaming.safeEntryPath(""))
        assertNull(CustomLevelsNaming.safeEntryPath("./Info.dat"))
    }
}
