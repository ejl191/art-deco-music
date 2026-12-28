package com.ejl191.music.core

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Finding the lyrics of a song and the cover of its album. The words here are made up. */
class SleeveTest {
    private val server = MockWebServer()
    private val http = Http(retryDelays = listOf(1))
    private val lrc by lazy { LrcLib(http, server.url("/api/"), pause = 0) }
    private val brainz by lazy { MusicBrainz(http, server.url("/ws/2/"), pause = 0) }
    private val covers by lazy { Covers(http, server.url("/")) }
    private fun answer(body: String, code: Int = 200) = server.enqueue(MockResponse().setResponseCode(code).setBody(body))
    @After fun stop() = server.shutdown()

    private fun entry(title: String, artist: String, seconds: Int?, plain: String? = null, synced: String? = null, instrumental: Boolean = false) =
        """{"id":1,"name":"$title","trackName":"$title","artistName":"$artist","albumName":"x","duration":${seconds?.let { "$it.0" }},"instrumental":$instrumental,"plainLyrics":${plain?.let { "\"$it\"" }},"syncedLyrics":${synced?.let { "\"$it\"" }}}"""

    private val unknown = """{"message":"Failed to find specified track","name":"TrackNotFound","statusCode":404}"""

    @Test fun `one question is enough when the service knows the song by that name`() = runBlocking {
        answer(entry("Paper Lantern", "The Example", 200, "a lamp on the stair"))
        assertEquals(Lyrics("a lamp on the stair"), lrc.lyrics("The Example", "Paper Lantern - 2011 Remaster", 0))
        assertEquals("/api/get", server.takeRequest().requestUrl!!.encodedPath)
        // Something else by that name is not believed.
        answer(entry("Paper Lantern", "Somebody Else", 200, "wrong singer"))
        answer("[]")
        assertNull(lrc.lyrics("The Example", "Paper Lantern", 0))
        // One recording may be marked as an instrumental while another has words.
        answer(entry("Paper Lantern", "The Example", 200, instrumental = true))
        answer("[${entry("Paper Lantern", "The Example", 200, "a lamp on the stair")}]")
        assertEquals("a lamp on the stair", lrc.lyrics("The Example", "Paper Lantern", 0)!!.text)
    }

    @Test fun `the recording closest to the one played gives the words`() = runBlocking {
        answer(unknown, 404)
        answer("[" + listOf(
            entry("Paper Lantern", "Somebody Else", 200, "wrong singer"),
            entry("Paper Lantern (Live)", "The Example", 200, "wrong performance"),
            entry("Paper Lantern", "The Example", 300, "long cut"),
            entry("Paper Lantern - 2011 Remaster", "The Example", 201, "a lamp on the stair \\r\\n\\n\\n\\nand a moth in the air\\n"),
            entry("Paper Lantern", "The Example", 200, instrumental = true),
        ).joinToString() + "]")
        assertEquals(Lyrics("a lamp on the stair\n\nand a moth in the air"), lrc.lyrics("The Example", "Paper Lantern (feat. A Guest) - Mono", 200_000))
        server.takeRequest()
        val request = server.takeRequest()
        assertEquals("DecoMusic/1.0 (Android; personal listening history; https://github.com/ejl191/art-deco-music)", request.getHeader("User-Agent"))
        val asked = request.requestUrl!!
        assertEquals(listOf("/api/search", "Paper Lantern", "The Example"), listOf(asked.encodedPath, asked.queryParameter("track_name"), asked.queryParameter("artist_name")))
    }

    @Test fun `times are left out, and instrumentals and missing songs are told apart`() = runBlocking {
        answer(unknown, 404)
        answer("[${entry("Tin Boat", "Björk", null, synced = "[ar:Bjork]\\n[00:12.30] a <00:12.90> tin boat\\n[00:15.00]\\n[00:18.12][01:18.12] goes round")}]")
        assertEquals("a tin boat\n\ngoes round", lrc.lyrics("Bjork", "Tin Boat", 0)!!.text)
        answer(entry("Tin Boat", "Björk", 90, instrumental = true))
        answer("[${entry("Tin Boat", "Björk", 90, instrumental = true)}]")
        assertEquals(Lyrics(""), lrc.lyrics("Björk", "Tin Boat", 0))
        answer(unknown, 404)
        answer("[]")
        assertNull(lrc.lyrics("Björk", "Tin Boat", 0))
        assertEquals(6, server.requestCount)
        // With guests in the artist, the first artist alone is tried too.
        answer(unknown, 404)
        answer("[]")
        answer("[${entry("Tin Boat", "The Example feat. A Guest", 90, "round")}]")
        assertEquals("round", lrc.lyrics("The Example, A Guest", "Tin Boat", 0)!!.text)
        repeat(8) { server.takeRequest() }
        assertEquals("The Example", server.takeRequest().requestUrl!!.queryParameter("artist_name"))
    }

    private fun group(id: String, title: String, type: String, artist: String = "Air", vararg other: String) =
        """{"id":"$id","title":"$title","primary-type":"$type","secondary-types":[${other.joinToString { "\"$it\"" }}],"artist-credit":[{"name":"$artist","artist":{"id":"$artist-id","name":"$artist"}}]}"""

    @Test fun `an album is found by its name, the studio album first`() = runBlocking {
        answer("""{"count":5,"release-groups":[${group("single", "Moon Safari", "Single")},${group("live", "Moon Safari", "Album", "Air", "Live")},${group("album", "Moon Safari", "Album")},${group("other", "Moon Safari Rarities", "Album")},${group("tribute", "Moon Safari", "Album", "A Tribute")}]}""")
        assertEquals(listOf("album", "single", "live"), brainz.albums("Air", "Moon Safari (Deluxe Edition)", "a1"))
        val asked = server.takeRequest().requestUrl!!
        assertEquals("/ws/2/release-group", asked.encodedPath)
        assertEquals("releasegroup:\"Moon Safari\" AND (arid:a1 OR artist:\"Air\")", asked.queryParameter("query"))
    }

    @Test fun `a song leads to the albums it is on`() = runBlocking {
        fun recording(title: String, artist: String, vararg groups: String) = """{"id":"r","title":"$title","artist-credit":[{"name":"$artist"}],"releases":[${groups.joinToString { """{"id":"x","release-group":$it}""" }}]}"""
        val hits = group("hits", "Hits of 1998", "Album", "Various Artists", "Compilation")
        val body = """{"count":3,"recordings":[${recording("Sexy Boy", "Air", hits, group("single", "Sexy Boy", "Single"), group("album", "Moon Safari", "Album"))},${recording("Sexy Boy", "Nobody", group("wrong", "Wrong", "Album"))},${recording("Sexy Boy", "Air", group("album", "Moon Safari", "Album"))}]}"""
        answer(body)
        assertEquals(listOf("album", "single", "hits"), brainz.albumsWith("Air", "Sexy Boy", null))
        answer(body)
        assertEquals("The album it was played from comes first", "hits", brainz.albumsWith("Air", "Sexy Boy", "Hits of 1998, Vol. 2").first())
    }

    @Test fun `a cover is followed to where it is kept`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(307).setHeader("Location", server.url("/elsewhere.jpg")))
        answer("picture")
        assertEquals("picture", covers.front("album")!!.decodeToString())
        val request = server.takeRequest()
        assertEquals("/release-group/album/front-500", request.path)
        assertEquals("Only LRCLIB gets the address", "DecoMusic/1.0 (Android; personal listening history)", request.getHeader("User-Agent"))
        answer("", 404)
        assertNull(covers.front("album"))
        repeat(2) { answer("", 503) }
        assertThrows(HttpException::class.java) { runBlocking { covers.front("album") } }
        Unit
    }

    @Test fun `a service that asks for quiet gets it`() = runBlocking {
        fun busy(seconds: Int) = server.enqueue(MockResponse().setResponseCode(429).setHeader("Retry-After", "$seconds").setBody("{}"))
        busy(1)
        answer(entry("Tin Boat", "The Example", 90, "round"))
        val began = System.nanoTime()
        assertNotNull(lrc.lyrics("The Example", "Tin Boat", 0))
        assertTrue("Waits as long as it was asked to", System.nanoTime() - began >= 1_000_000_000)
        busy(60)
        repeat(3) { assertEquals(429, assertThrows(HttpException::class.java) { runBlocking { lrc.lyrics("The Example", "Tin Boat", 0) } }.code) }
        assertEquals("No more questions within that minute", 3, server.requestCount)
    }

    /** Calls the real service. Runs only with LIVE=1. */
    @Test fun `live lyrics`() = runBlocking {
        assumeTrue(System.getenv("LIVE") == "1")
        for ((artist, title) in listOf("Air" to "Sexy Boy", "Miles Davis" to "So What")) println("lyrics of $title: ${LrcLib(Http()).lyrics(artist, title, 0)!!.text.length} letters")
    }

    /** Calls the real services. Runs only with LIVE=1. */
    @Test fun `live covers`() = runBlocking {
        assumeTrue(System.getenv("LIVE") == "1")
        val real = Http(retryDelays = listOf(3_000, 5_000, 8_000))
        for ((artist, title, album) in listOf(Triple("Air", "Sexy Boy", "Moon Safari"), Triple("David Bowie", "\"Heroes\" - 2017 Remaster", "\"Heroes\" (2017 Remaster)"), Triple("Björk", "Jóga", "Homogenic"), Triple("Tyler, The Creator", "EARFQUAKE", "IGOR"), Triple("Miles Davis", "So What", "Kind of Blue (Legacy Edition)"))) {
            val groups = MusicBrainz(real).let { m -> runCatching { m.albums(artist, album, null).ifEmpty { m.albumsWith(artist, title, album) } }.onFailure { println("album $album: $it") }.getOrDefault(emptyList()) }
            runCatching { groups.take(3).firstNotNullOfOrNull { Covers(real).front(it) } }.fold({ println("cover of $album: $groups ${it?.size} bytes") }) { println("cover of $album: $groups $it") }
        }
    }
}
