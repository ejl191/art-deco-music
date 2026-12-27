package com.ejl191.music

import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import com.ejl191.music.core.Http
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

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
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

    @Test fun `without a connection it waits, and when turned off it asks nothing`() {
        busy = true
        assertEquals(ListenableWorker.Result.retry(), run())
        app.history.update { it.copy(lookUp = false) }
        asked.clear()
        assertEquals(ListenableWorker.Result.success(), run())
        assertTrue(asked.isEmpty())
    }
}
