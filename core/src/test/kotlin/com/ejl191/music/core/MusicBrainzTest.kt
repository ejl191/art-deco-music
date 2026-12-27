package com.ejl191.music.core

import com.ejl191.music.core.MusicBrainz.Found
import com.ejl191.music.core.MusicBrainz.Wanted
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class MusicBrainzTest {
    private val server = MockWebServer()
    private val brainz by lazy { MusicBrainz(Http(retryDelays = listOf(1, 1)), server.url("/"), pause = 0) }
    private fun answer(body: String, code: Int = 200) = server.enqueue(MockResponse().setResponseCode(code).setBody(body))
    @After fun stop() = server.shutdown()

    @Test fun `genres come from votes, without countries and private notes`() = runBlocking {
        answer("busy", 503)
        answer("""{"count":2,"artists":[{"id":"x","name":"Air","tags":[{"count":22,"name":"electronic"},{"count":14,"name":"downtempo"},{"count":8,"name":"french"},{"count":6,"name":"ambient pop"},{"count":3,"name":"trip hop"}]},{"id":"y","name":"Air Liquide","tags":[{"count":1,"name":"fixme"}]}]}""")
        assertEquals(mapOf(1 to Found(listOf("electronic", "downtempo", "ambient pop"), "x"), 2 to Found(emptyList(), "y")), brainz.artists(listOf(Wanted(1, "Air", mbid = "x"), Wanted(2, "Air Liquide", mbid = "y"), Wanted(3, "Gone", mbid = "z"))))
        server.takeRequest()
        val asked = server.takeRequest()
        assertEquals("arid:(x OR y OR z)", asked.requestUrl!!.queryParameter("query"))
        assertTrue(asked.getHeader("User-Agent")!!.startsWith("DecoMusic/"))
    }

    @Test fun `artists are matched by name, and doubtful ones are left for later`() = runBlocking {
        val body = """{"count":%d,"artists":[{"id":"a","name":"Air","tags":[{"count":1,"name":"jazz"}]},{"id":"b","name":"AIR","tags":[{"count":9,"name":"electronic"}]},{"id":"c","name":"Air Supply","tags":[{"count":50,"name":"soft rock"}]}]}"""
        answer(body.format(3))
        assertEquals(mapOf(1 to Found(listOf("electronic"), "b"), 2 to Found(emptyList(), null)), brainz.artists(listOf(Wanted(1, "Air"), Wanted(2, "My \"Band\""))))
        assertEquals("artist:\"Air\" OR artist:\"My \\\"Band\\\"\"", server.takeRequest().requestUrl!!.queryParameter("query"))
        answer(body.format(640))
        assertEquals(mapOf(1 to Found(listOf("electronic"), "b")), brainz.artists(listOf(Wanted(1, "Air"), Wanted(2, "My Band"))))
    }

    @Test fun `the length most releases share wins`() = runBlocking {
        assertEquals(369_000, MusicBrainz.usual(listOf(248_000 to 35, 369_000 to 33, 369_500 to 3, 237_000 to 1, 279_000 to 1)))
        answer("""{"count":3,"recordings":[{"id":"1","title":"Get Lucky","length":248000,"artist-credit":[{"name":"Daft Punk"},{"name":"Pharrell Williams"}],"releases":[{}]},{"id":"2","title":"Get Lucky","length":369000,"artist-credit":[{"name":"Daft Punk"}],"releases":[{},{}]},{"id":"3","title":"Get Lucky","length":1000,"artist-credit":[{"name":"Tribute Band"}],"releases":[{},{},{}]}]}""")
        assertEquals(mapOf(7 to 369_000, 8 to 0), brainz.lengths(listOf(Wanted(7, "Daft Punk", "Get Lucky - 2013 Remaster"), Wanted(8, "Nobody", "Nothing"))))
        assertTrue(server.takeRequest().requestUrl!!.queryParameter("query")!!.startsWith("((recording:\"Get Lucky\" AND artist:\"Daft Punk\") OR (recording:\"Nothing\""))
    }

    /** Calls the real service. Runs only with LIVE=1, because it is shared and often busy. */
    @Test fun live() = runBlocking {
        assumeTrue(System.getenv("LIVE") == "1")
        val real = MusicBrainz(Http())
        val names = listOf("Nina Simone", "Khruangbin", "Daft Punk", "The Cure", "Tyler, The Creator", "Björk").mapIndexed { i, n -> Wanted(i, n) }
        println(real.artists(names).map { (i, g) -> names[i].artist to g })
        println(real.artists(listOf(Wanted(1, "Radiohead", mbid = "a74b1b7f-71a5-4011-9441-d0b5e4122711"), Wanted(2, "Pink Floyd", mbid = "83d91898-7763-47d7-b03b-b92132375c47"))))
        val songs = listOf("David Bowie" to "Heroes", "Nina Simone" to "Feeling Good", "Daft Punk" to "Get Lucky", "The Cure" to "Lovesong", "Radiohead" to "Karma Police").mapIndexed { i, (a, t) -> Wanted(i, a, t) }
        val lengths = real.lengths(songs)
        println(lengths.map { (i, ms) -> songs[i].title to ms / 1000 })
        assertEquals(263, lengths.getValue(4) / 1000)
        assertEquals(369, lengths.getValue(2) / 1000)
    }
}
