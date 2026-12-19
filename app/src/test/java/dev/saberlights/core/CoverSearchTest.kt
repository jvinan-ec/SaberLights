package dev.saberlights.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverSearchTest {

    @Test
    fun buildsDeezerAndItunesQueries() {
        val deezer = CoverSearchLogic.deezerUrl("One More Time", "Daft Punk")
        assertTrue(deezer.startsWith("https://api.deezer.com/search?limit=24&q="))
        assertTrue(deezer.contains("track%3A%22One%20More%20Time%22"))
        assertTrue(deezer.contains("artist%3A%22Daft%20Punk%22"))

        val itunes = CoverSearchLogic.itunesUrl("One More Time", "Daft Punk")
        assertTrue(itunes.startsWith("https://itunes.apple.com/search?term=Daft%20Punk%20One%20More%20Time"))
        assertTrue(itunes.contains("media=music"))
        assertTrue(itunes.contains("entity=song"))
    }

    @Test
    fun parsesDeezerResults() {
        val json = """
            {"data":[
              {"id":123,"title":"One More Time",
               "artist":{"name":"Daft Punk"},
               "album":{"title":"Discovery",
                        "cover_medium":"https://cdn.example/250x250.jpg",
                        "cover_xl":"https://cdn.example/1000x1000.jpg"}},
              {"id":124,"title":"Sin portada","artist":{"name":"X"},"album":{"title":"Y"}}
            ]}
        """.trimIndent()
        val results = CoverSearchLogic.parseDeezer(json)
        assertEquals(1, results.size)
        assertEquals("Discovery", results[0].album)
        assertEquals("Daft Punk", results[0].artist)
        assertEquals("Deezer", results[0].source)
        assertEquals("https://cdn.example/1000x1000.jpg", results[0].imageUrl)
        assertEquals("https://cdn.example/250x250.jpg", results[0].thumbnailUrl)
    }

    @Test
    fun parsesItunesAndUpsizesArtwork() {
        val json = """
            {"resultCount":1,"results":[
              {"trackId":456,"trackName":"One More Time","artistName":"Daft Punk",
               "collectionName":"Discovery",
               "artworkUrl100":"http://is1-ssl.mzstatic.com/image/thumb/abc/100x100bb.jpg"}
            ]}
        """.trimIndent()
        val results = CoverSearchLogic.parseItunes(json)
        assertEquals(1, results.size)
        assertEquals("iTunes", results[0].source)
        assertEquals(
            "https://is1-ssl.mzstatic.com/image/thumb/abc/600x600bb.jpg",
            results[0].imageUrl,
        )
        assertEquals(
            "https://x.example/600x600.jpg",
            CoverSearchLogic.itunesArtworkAtSize("https://x.example/100x100.jpg", 600),
        )
        assertEquals(
            "https://x.example/portada.jpg",
            CoverSearchLogic.itunesArtworkAtSize("https://x.example/portada.jpg", 600),
        )
    }

    @Test
    fun mergeInterleavesAndDeduplicates() {
        fun c(id: String, album: String, source: String) = CoverCandidate(
            id, "Tema", "Artista", album, source,
            "https://cdn.example/$id-thumb.jpg", "https://cdn.example/$id.jpg",
        )
        val merged = CoverSearchLogic.merge(
            listOf(c("a", "Discovery", "Deezer"), c("b", "Homework", "Deezer")),
            listOf(c("c", "discovery", "iTunes"), c("d", "Alive 2007", "iTunes")),
        )
        assertEquals(listOf("a", "b", "d"), merged.map { it.id })
    }

    @Test
    fun coverFileNameIsSafeJpeg() {
        assertEquals("cover.jpg", CoverSearchLogic.coverFileName(""))
        assertEquals("cover.jpg", CoverSearchLogic.coverFileName(null))
        assertEquals("cover.jpg", CoverSearchLogic.coverFileName("cover.jpg"))
        assertEquals("cover.jpg", CoverSearchLogic.coverFileName("cover.png"))
        assertEquals("folder.jpg", CoverSearchLogic.coverFileName("folder.jpeg"))
        assertEquals("mi portada.jpg", CoverSearchLogic.coverFileName("mi portada.png"))
        assertEquals("cover.jpg", CoverSearchLogic.coverFileName("../cover.png"))
        assertEquals("cover.jpg", CoverSearchLogic.coverFileName("img/cover.png"))
        assertEquals("cover.jpg", CoverSearchLogic.coverFileName("..."))
    }

    private fun cand(id: String, title: String, artist: String, album: String = "Álbum", dur: Double? = null) =
        CoverCandidate(id, title, artist, album, "Deezer",
            "https://cdn.example/$id-thumb.jpg", "https://cdn.example/$id.jpg", dur)

    @Test
    fun autoCoverAppliesOnlyClearMatch() {
        val q = AutoCoverLogic.query("One More Time", "Daft Punk", "01 - daft.mp3", 320.0)
        val match = AutoCoverLogic.confidentMatch(q, listOf(
            cand("a", "One More Time", "Daft Punk", "Discovery", 320.0),
            cand("b", "One More Time (Radio Edit)", "Daft Punk", "Single", 235.0),
            cand("c", "Harder, Better, Faster, Stronger", "Daft Punk", "Discovery", 224.0),
        ))
        assertEquals("a", match?.id)
    }

    @Test
    fun autoCoverSameSongOtherAlbumIsNotDoubt() {
        val q = AutoCoverQuery("Águila Negra", "Ángel Guaraca", 180.0)
        val match = AutoCoverLogic.confidentMatch(q, listOf(
            cand("a", "Aguila Negra", "Angel Guaraca", "Éxitos", 181.0),
            cand("b", "Águila Negra", "Ángel Guaraca", "Grandes éxitos", 179.0),
        ))
        assertEquals("a", match?.id)
    }

    @Test
    fun autoCoverDoubtfulOrDifferentDoesNotTouch() {
        val q = AutoCoverQuery("Amor", "María José", 200.0)
        // Dos canciones distintas casi igual de probables: no se toca nada.
        assertNull(AutoCoverLogic.confidentMatch(q, listOf(
            cand("a", "Amor", "María José", dur = 200.0),
            cand("b", "Amor", "María Josefa", dur = 200.0),
        )))
        // Un remix no vale para la original.
        assertNull(AutoCoverLogic.confidentMatch(
            AutoCoverQuery("Tema", "Artista", 200.0),
            listOf(cand("r", "Tema (Remix)", "Artista", dur = 200.0)),
        ))
        // Duración muy distinta: otra grabación.
        assertNull(AutoCoverLogic.confidentMatch(
            AutoCoverQuery("Tema", "Artista", 200.0),
            listOf(cand("d", "Tema", "Artista", dur = 420.0)),
        ))
        // Sin artista conocido y título no exacto: no se toca.
        assertNull(AutoCoverLogic.confidentMatch(
            AutoCoverQuery("Tema bonito", "", 200.0),
            listOf(cand("e", "Tema bonito de amor", "Artista", dur = 200.0)),
        ))
    }

    @Test
    fun autoCoverNeverOverwritesManualEditAndEmptyIsSafe() {
        val q = AutoCoverQuery("One More Time", "Daft Punk", 320.0)
        val clear = listOf(cand("a", "One More Time", "Daft Punk", "Discovery", 320.0))
        assertNull(AutoCoverLogic.confidentMatch(q, clear, manualEdited = true))
        assertNull(AutoCoverLogic.confidentMatch(q, emptyList()))
        assertNull(AutoCoverLogic.confidentMatch(AutoCoverQuery("", "", 0.0), clear))
    }

    @Test
    fun autoCoverQueryFallsBackToFileName() {
        val q = AutoCoverLogic.query("", "", "03_Ángel Guaraca - Águila Negra (official video).mp3", 180.0)
        assertEquals("Ángel Guaraca", q.artist)
        assertEquals("Águila Negra", q.title)
        val known = AutoCoverLogic.query("Título", "Artista", "otro - nombre.mp3", 10.0)
        assertEquals("Título", known.title)
        assertEquals("Artista", known.artist)
    }
}
