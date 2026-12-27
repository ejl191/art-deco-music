package com.ejl191.music.core

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class ListenBrainzTest {
    private val server = MockWebServer()
    private val listens by lazy { ListenBrainz(Http(retryDelays = listOf(1)), server.url("/labs/"), server.url("/1/"), pause = 0) }
    private fun answer(body: String, code: Int = 200) = server.enqueue(MockResponse().setResponseCode(code).setBody(body))
    private fun artist(id: String, name: String, score: Int, about: String = "") = """{"artist_mbid":"$id","name":"$name","comment":"$about","type":"Group","gender":null,"score":$score,"reference_mbid":"me"}"""
    private val found = "[${listOf(artist("star", "Superstar", 1765), artist("near", "Neighbor", 1360, "US band"), artist("me", "Myself", 900), artist("u", "[unknown]", 800), artist("near", "Neighbor", 700), artist("far", "Stranger", 90)).joinToString()}]"
    @After fun stop() = server.shutdown()

    @Test fun `close artists come before those everyone plays`() = runBlocking {
        answer(found)
        answer("""[{"artist_mbid":"star","total_listen_count":9000000,"total_user_count":30000},{"artist_mbid":"near","total_listen_count":90000,"total_user_count":4000},{"artist_mbid":"far","total_listen_count":null,"total_user_count":null}]""")
        assertEquals(listOf(Similar("near", "Neighbor", "US band"), Similar("star", "Superstar"), Similar("far", "Stranger")), listens.similar("me"))
        val asked = server.takeRequest()
        assertEquals("/labs/similar-artists/json", asked.requestUrl!!.encodedPath)
        assertEquals("me", asked.requestUrl!!.queryParameter("artist_mbids"))
        assertEquals("""{"artist_mbids":["star","near","far"]}""", server.takeRequest().body.readUtf8())
    }

    @Test fun `without popularity the service's own order stands, and unknown artists have none`() = runBlocking {
        answer(found)
        answer("busy", 503)
        assertEquals(listOf("Superstar", "Neighbor", "Stranger"), listens.similar("me").map { it.name })
        assertEquals("One try is enough for a detail", 2, server.requestCount)
        answer("[]")
        assertEquals(emptyList<Similar>(), listens.similar("nobody"))
        assertEquals(3, server.requestCount)
    }

    /** Calls the real service. Runs only with LIVE=1. */
    @Test fun live() = runBlocking {
        assumeTrue(System.getenv("LIVE") == "1")
        val real = ListenBrainz(Http())
        for ((name, id) in listOf("Phoebe Bridgers" to "96855c21-b832-4366-ba12-0d2330c36a86", "Pink Floyd" to "83d91898-7763-47d7-b03b-b92132375c47", "The Beatles" to "b10bbbfc-cf9e-42e0-be17-e2c3e1d2600d", "Nirvana" to "5b11f4ce-a62d-471e-81fc-a69a8278c7da")) {
            val similar = real.similar(id)
            println("$name, ${similar.size}: ${similar.take(12).joinToString { it.name }}")
            assertTrue(similar.size > 20)
        }
    }
}
