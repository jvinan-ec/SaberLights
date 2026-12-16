package dev.saberlights.core

import dev.saberlights.core.map.MapPackage
import dev.saberlights.core.map.UnsupportedMapException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Carpeta de canción instalada: carga sin .zip y guardado en el sitio. */
class SongFolderTest {

    private fun songFiles() = linkedMapOf(
        "Info.dat" to "{}".toByteArray(),
        "ExpertPlus.dat" to "notas".toByteArray(),
        "song.ogg" to byteArrayOf(1, 2, 3),
        "cover.jpg" to byteArrayOf(4, 5),
    )

    @Test
    fun fromFilesLoadsSongFolder() {
        val pkg = MapPackage.fromFiles(songFiles())
        assertEquals(setOf("Info.dat", "ExpertPlus.dat", "song.ogg", "cover.jpg"), pkg.fileNames)
        assertEquals("Info.dat", pkg.infoFileName)
    }

    @Test
    fun fromFilesIgnoresSubfoldersLikeBackup() {
        val files = songFiles() + mapOf(
            "SaberLights-backup/20261216-233000/ExpertPlus.dat" to "viejo".toByteArray(),
        )
        val pkg = MapPackage.fromFiles(files)
        assertFalse(pkg.fileNames.any { it.contains('/') })
    }

    @Test
    fun fromFilesRequiresInfoDat() {
        try {
            MapPackage.fromFiles(mapOf("song.ogg" to byteArrayOf(1)))
            fail("Debería exigir Info.dat")
        } catch (e: UnsupportedMapException) {
            assertTrue(e.message!!.contains("Info.dat"))
        }
    }

    @Test
    fun fromFilesRejectsUnsafeNames() {
        for (bad in listOf("../Info.dat", "/Info.dat", "a//Info.dat")) {
            try {
                MapPackage.fromFiles(mapOf(bad to "{}".toByteArray(), "Info.dat" to "{}".toByteArray()))
                fail("Debería rechazar «$bad»")
            } catch (e: UnsupportedMapException) {
                // esperado
            }
        }
    }

    @Test
    fun modifiedFilesOnlyReportsChangedOnes() {
        val original = songFiles()
        val pkg = MapPackage.fromFiles(original)
        assertTrue(pkg.modifiedFiles(original).isEmpty())

        pkg.putText("ExpertPlus.dat", "notas con luces")
        val changed = pkg.modifiedFiles(original)
        assertEquals(setOf("ExpertPlus.dat"), changed.keys)
        assertEquals("notas con luces", changed["ExpertPlus.dat"]!!.toString(Charsets.UTF_8))
        // El audio y la carátula no se tocan al guardar en el sitio.
        assertFalse(changed.containsKey("song.ogg"))
        assertFalse(changed.containsKey("cover.jpg"))
    }

    @Test
    fun modifiedFilesIgnoresCaseInNames() {
        val original = songFiles()
        val pkg = MapPackage.fromFiles(original)
        pkg.putText("info.dat", "{\"colores\":true}")
        val changed = pkg.modifiedFiles(original)
        assertEquals(setOf("Info.dat"), changed.keys)
    }

    @Test
    fun songDocumentIdWithinAuthorizedTree() {
        val tree = "primary:ModData/com.beatgames.beatsaber/Mods/SongCore/CustomLevels"
        // La canción es descendiente del árbol CustomLevels autorizado.
        assertTrue(SongDocumentIds.isSameOrDescendant(tree, "$tree/Mi Canción"))
        assertTrue(SongDocumentIds.isSameOrDescendant(tree, "$tree/Mi Canción/SaberLights-backup"))
        // Carpeta elegida suelta: el documento es la raíz del propio árbol.
        assertTrue(SongDocumentIds.isSameOrDescendant(tree, tree))
        // Fuera del árbol autorizado: no vale.
        assertFalse(
            SongDocumentIds.isSameOrDescendant(
                tree,
                "primary:ModData/com.beatgames.beatsaber/Mods/SongLoader/CustomLevels/Otra",
            )
        )
        assertFalse(SongDocumentIds.isSameOrDescendant(tree, "primary:Download/Mi Canción"))
        // Ids opacos de otros proveedores: decide el proveedor al consultar.
        assertTrue(SongDocumentIds.isSameOrDescendant("msf:1234", "msf:5678"))
    }

    @Test
    fun backupNaming() {
        assertEquals("20261216-233000", SongFolderBackup.folderName("20261216-233000"))
        assertEquals("2026-12-16-23-30-00", SongFolderBackup.folderName("2026/12/16 23:30:00"))
        assertEquals("respaldo", SongFolderBackup.folderName("///"))
        assertTrue(SongFolderBackup.isBackupDir("SaberLights-backup"))
        assertTrue(SongFolderBackup.isBackupDir("saberlights-BACKUP"))
        assertFalse(SongFolderBackup.isBackupDir("CustomLevels"))
    }
}
