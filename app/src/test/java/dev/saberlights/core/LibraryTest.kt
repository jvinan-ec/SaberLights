package dev.saberlights.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Buscador, filtros, duplicadas y ordenación de «Mis músicas». */
class LibraryTest {

    private fun song(
        folder: String,
        title: String? = null,
        author: String? = null,
        difficulties: List<String> = emptyList(),
        lastModified: Long? = null,
    ) = LibrarySong(folder, title, author, difficulties, bpm = null, lastModified = lastModified)

    private val library = listOf(
        song("Euforia Mix", "Euforia Mix", "DJ Ñandú", listOf("Easy", "ExpertPlus"), lastModified = 300),
        song("abc123 (Otra Cancion - Artista)", "Otra Canción", "Artista", listOf("Hard"), lastModified = 100),
        song("Sin info", difficulties = listOf("Normal")),
        song("Euforia Mix (2)", "euforia mix", "dj nandu", listOf("Expert"), lastModified = 200),
    )

    @Test
    fun searchIgnoresAccentsCaseAndWordOrder() {
        assertTrue(LibraryLogic.matches(library[0], "euforia nandu"))
        assertTrue(LibraryLogic.matches(library[0], "ÑANDÚ euforia"))
        assertTrue(LibraryLogic.matches(library[1], "cancion artista"))
        assertTrue(LibraryLogic.matches(library[2], "sin"))
        assertFalse(LibraryLogic.matches(library[0], "euforia artista"))
        assertTrue(LibraryLogic.matches(library[0], "  "))
    }

    @Test
    fun duplicatesByTitleAndAuthorNormalized() {
        val duplicates = LibraryLogic.duplicateFolders(library)
        assertEquals(setOf("Euforia Mix", "Euforia Mix (2)"), duplicates)
    }

    @Test
    fun duplicatesByFolderWithoutInfo() {
        val songs = listOf(
            song("0123456789abcdef0123456789abcdef Mi Mapa"),
            song("Mi Mapa"),
            song("Otro Mapa"),
        )
        assertEquals(
            setOf("0123456789abcdef0123456789abcdef Mi Mapa", "Mi Mapa"),
            LibraryLogic.duplicateFolders(songs),
        )
    }

    @Test
    fun filterByDifficultyAndOnlyDuplicates() {
        val expertPlus = LibraryLogic.filter(library, difficultyKey = "ExpertPlus")
        assertEquals(listOf("Euforia Mix"), expertPlus.map { it.folderName })

        val duplicates = LibraryLogic.filter(library, onlyDuplicates = true)
        assertEquals(2, duplicates.size)

        val searched = LibraryLogic.filter(library, query = "euforia", difficultyKey = "Expert")
        assertEquals(listOf("Euforia Mix (2)"), searched.map { it.folderName })
    }

    @Test
    fun sortingByTitleAuthorAndRecent() {
        val byTitle = LibraryLogic.filter(library, sort = LibrarySort.TITLE)
        assertEquals(
            listOf("Euforia Mix", "Euforia Mix (2)", "abc123 (Otra Cancion - Artista)", "Sin info"),
            byTitle.map { it.folderName },
        )

        val byAuthor = LibraryLogic.filter(library, sort = LibrarySort.AUTHOR)
        assertEquals("Sin info", byAuthor.first().folderName) // sin artista, primero

        val byRecent = LibraryLogic.filter(library, sort = LibrarySort.RECENT)
        assertEquals(
            listOf("Euforia Mix", "Euforia Mix (2)", "abc123 (Otra Cancion - Artista)", "Sin info"),
            byRecent.map { it.folderName },
        )
    }

    @Test
    fun presentDifficultiesInGameOrder() {
        assertEquals(
            listOf("Easy", "Normal", "Hard", "Expert", "ExpertPlus"),
            LibraryLogic.presentDifficulties(library),
        )
        assertEquals("Experto+", LibraryLogic.difficultyLabel("ExpertPlus"))
        assertEquals("Fácil", LibraryLogic.difficultyLabel("easy"))
    }
}
