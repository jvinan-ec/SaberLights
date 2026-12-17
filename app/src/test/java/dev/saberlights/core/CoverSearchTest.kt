package dev.saberlights.core

import org.junit.Assert.assertEquals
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
}
