package com.ejl191.music.core

import com.ejl191.music.core.LastFm.Kind
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class LastFmTest {
    private val server = MockWebServer()
    private val fm by lazy { LastFm(Http(retryDelays = listOf(1)), server.url("/2.0/"), pause = 0) }
    private fun answer(body: String, code: Int = 200) = server.enqueue(MockResponse().setResponseCode(code).setBody(body))
    @After fun stop() = server.shutdown()

    private fun play(time: Long, title: String) = """{"artist":{"mbid":"air","#text":"Air"},"streamable":"0","mbid":"","album":{"mbid":"","#text":"Moon \"Safari\", Deluxe"},"name":"$title","url":"u","date":{"uts":"$time","#text":"14 Nov 2023, 22:13"}}"""
    private val now = """{"artist":{"mbid":"","#text":"Air"},"name":"Playing","album":{"mbid":"","#text":""},"mbid":"","@attr":{"nowplaying":"true"}}"""
    private fun page(tracks: String, page: Int, pages: Int) = """{"recenttracks":{"track":$tracks,"@attr":{"user":"someone","totalPages":"$pages","page":"$page","perPage":"200","total":"3"}}}"""
    private fun export(kind: Kind = Kind.PLAYS, from: Long? = null, pages: MutableList<Pair<Int, Int>> = mutableListOf()) = runBlocking { StringBuilder().let { out -> fm.export(kind, "someone", "k", from, 1_700_000_500, out) { a, b -> pages += a to b } to out.toString() } }

    @Test fun `plays come page by page, in the export site's own layout`() {
        answer("busy", 500)
        answer(page("[$now,${play(1_700_000_400, "Sexy Boy")},${play(1_700_000_100, "Talisman")}]", 1, 2))
        answer(page(play(1_700_000_000, "Remember"), 2, 2)) // One alone is not in a list.
        val pages = mutableListOf<Pair<Int, Int>>()
        val (count, file) = export(from = 1_699_999_000, pages = pages)
        assertEquals(3, count)
        assertEquals(listOf(1 to 2, 2 to 2), pages)
        assertEquals(
            "uts,utc_time,artist,artist_mbid,album,album_mbid,track,track_mbid\r\n" +
                "\"1700000400\",\"14 Nov 2023, 22:13\",\"Air\",\"air\",\"Moon \"\"Safari\"\", Deluxe\",\"\",\"Sexy Boy\",\"\"\r\n",
            file.lines().take(2).joinToString("\r\n", postfix = "\r\n") { it.trimEnd('\r') },
        )
        val read = mutableListOf<Play>()
        PlaysFile.read(file.byteInputStream(), "recenttracks-someone-1700000400.csv") { read += it }
        assertEquals(listOf("Sexy Boy", "Talisman", "Remember"), read.map { it.track.title })
        server.takeRequest()
        val asked = server.takeRequest().requestUrl!!
        assertEquals(listOf("user.getRecentTracks", "someone", "k", "200", "1", "1699999000", "1700000501"), listOf("method", "user", "api_key", "limit", "page", "from", "to").map(asked::queryParameter))
        answer(page("[]", 1, 0))
        assertEquals(0, export().first)
        server.takeRequest()
        assertNull("Everything has no beginning", server.takeRequest().requestUrl!!.queryParameter("from"))
    }

    @Test fun `loved songs stop at the date asked for`() {
        fun loved(time: Long, title: String) = """{"artist":{"mbid":"","name":"Air","url":"u"},"date":{"uts":"$time","#text":"14 Nov 2023, 22:13"},"mbid":"","name":"$title"}"""
        answer("""{"lovedtracks":{"track":[${loved(1_700_000_400, "Sexy Boy")},${loved(1_600_000_000, "Old")}],"@attr":{"totalPages":"9","page":"1"}}}""")
        val (count, file) = export(Kind.LOVED, from = 1_700_000_000)
        assertEquals(1, count)
        assertTrue(file.contains("\"Air\",\"\",\"\",\"\",\"Sexy Boy\",\"\""))
        assertEquals("The other eight pages are older still", 1, server.requestCount)
    }

    @Test fun `problems are explained`() {
        fun problem(code: Int, body: String): String { answer(body, code); return assertThrows(LastFmProblem::class.java) { export() }.message!! }
        assertTrue("key" in problem(403, """{"message":"Invalid API key - You must be granted a valid key by last.fm","error":10}"""))
        assertTrue("does not know this name" in problem(404, """{"message":"User not found","error":6}"""))
        assertTrue("private" in problem(403, """{"message":"Login: User required to be logged in","error":17}"""))
        assertTrue("fewer questions" in problem(200, """{"error":29,"message":"Rate Limit Exceeded"}"""))
        answer("oops", 503)
        assertTrue("trouble" in problem(503, "oops"))
        assertTrue("understand" in problem(200, "{}"))
    }

    /** Calls the real service with a key that cannot be right. Runs only with LIVE=1. */
    @Test fun live() {
        assumeTrue(System.getenv("LIVE") == "1")
        val problem = assertThrows(LastFmProblem::class.java) { runBlocking { LastFm(Http()).export(Kind.PLAYS, "rj", "0".repeat(32), null, System.currentTimeMillis() / 1000, StringBuilder()) } }
        println("last.fm says: ${problem.message}")
        assertTrue("key" in problem.message!!)
    }
}
