package com.ejl191.music

import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import com.ejl191.music.core.Http
import com.ejl191.music.core.LrcLib
import com.ejl191.music.core.Lyrics
import com.ejl191.music.core.MusicBrainz
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList

/** Runs the real background work against a local server. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LookUpTest {
    private val app get() = RuntimeEnvironment.getApplication() as MusicApp
    private val server = MockWebServer()
    private val asked = CopyOnWriteArrayList<String>()
    @Volatile private var busy = false

    private val lyrics = CopyOnWriteArrayList<String>()

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                request.requestUrl!!.queryParameter("track_name")?.let { title ->
                    lyrics += "${request.requestUrl!!.pathSegments.last()} $title"
                    return if (busy) MockResponse().setResponseCode(503) else if (title == "Lovesong") MockResponse().setBody("""{"trackName":"Lovesong","artistName":"The Cure","plainLyrics":"made-up words"}""") else if (request.path!!.contains("/get")) MockResponse().setResponseCode(404) else MockResponse().setBody("[]")
                }
                val query = request.requestUrl!!.queryParameter("query")!!
                asked += query
                return when {
                    busy -> MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START)
                    query == "artist:\"!!!\"" || query.contains("\"!!!\" OR") || query.contains("OR artist:\"!!!\"") -> MockResponse().setResponseCode(400)
                    query.startsWith("arid:") -> MockResponse().setBody("""{"count":1,"artists":[{"id":"air","name":"Air","tags":[{"count":9,"name":"electronic"}]}]}""")
                    query.startsWith("artist:") -> MockResponse().setBody("""{"count":1,"artists":[{"id":"x","name":"The Cure","tags":[{"count":9,"name":"post-punk"}]}]}""")
                    else -> MockResponse().setBody("""{"count":1,"recordings":[{"id":"r","title":"Lovesong","length":208000,"artist-credit":[{"name":"The Cure"}],"releases":[{}]}]}""")
                }
            }
        }
        server.start()
        app.brainz = MusicBrainz(Http(retryDelays = emptyList()), server.url("/"), pause = 0)
        app.lrcLib = LrcLib(Http(retryDelays = emptyList()), server.url("/"), pause = 0)
        Gather.pause = 0
        val t = 1_700_000_000L
        app.history.read((Fixtures.HEAD + Fixtures.line(t, "Air", "Sexy Boy", artistId = "air") + Fixtures.line(t + 9, "The Cure", "Lovesong") + Fixtures.line(t + 99, "!!!", "Heart of Hearts")).byteInputStream(), "a.csv", 1)
    }
    @After fun stop() = server.shutdown()

    private fun run() = runBlocking { TestListenableWorkerBuilder<LookUp>(app).build().doWork() }

    @Test fun `everything missing is asked for, and one bad name does not hold up the rest`() {
        assertEquals(ListenableWorker.Result.success(), run())
        val all = app.history.load()
        assertEquals(mapOf("Air" to listOf("electronic"), "The Cure" to listOf("post-punk"), "!!!" to emptyList()), all.artists.associate { it.name to it.genres })
        assertEquals(mapOf("Lovesong" to 208_000, "Sexy Boy" to 0, "Heart of Hearts" to 0), all.songs.associate { it.title to it.lengthMs })
        assertTrue("Asked ${asked.size} questions", asked.size < 10)
        assertEquals("IDs are kept for later", mapOf("air" to "Air", "x" to "The Cure"), app.history.artistNames())
        asked.clear()
        assertEquals(ListenableWorker.Result.success(), run())
        assertTrue("Nothing is asked twice", asked.isEmpty())
    }

    private fun gather() = runBlocking { TestListenableWorkerBuilder<Gather>(app).build().doWork() }

    @Test fun `lyrics of every song are fetched once, most played first`() {
        app.history.read((Fixtures.HEAD + (1..3).joinToString("") { Fixtures.line(1_700_009_000L + it * 900, "The Cure", if (it == 1) "Lovesong - 2010 Remaster" else "Lovesong") }).byteInputStream(), "b.csv", 1)
        assertEquals(ListenableWorker.Result.success(), gather())
        assertEquals("The remaster has the same words", 1, lyrics.count { "Lovesong" in it })
        assertEquals("get Lovesong", lyrics.first())
        assertEquals(Lyrics("made-up words"), app.words[Words.key("The Cure", "Lovesong - 2010 Remaster")]!!.lyrics)
        assertEquals(listOf("made up words"), app.words.texts().map { it.prepared })
        val now = System.currentTimeMillis()
        assertEquals(mapOf(true to 1, false to 2), app.words.known(now).values.groupingBy { it }.eachCount())
        lyrics.clear()
        assertEquals(ListenableWorker.Result.success(), gather())
        assertEquals(emptyList<String>(), lyrics)
        assertEquals("After some months, missing ones are asked for again", 2, Gather.missing(app, now + 100L * 86_400_000).size)
        app.history.update { it.copy(lyrics = false) }
        app.words.clear()
        assertEquals(ListenableWorker.Result.success(), gather())
        assertEquals(emptyList<String>(), lyrics)
    }

    @Test fun `without a connection it waits, and when turned off it asks nothing`() {
        busy = true
        assertEquals(ListenableWorker.Result.retry(), run())
        app.history.update { it.copy(lookUp = false) }
        asked.clear()
        assertEquals(ListenableWorker.Result.success(), run())
        assertTrue(asked.isEmpty())
    }
}
