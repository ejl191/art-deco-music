package com.ejl191.music

import android.content.Intent
import android.net.Uri
import android.provider.Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import com.ejl191.music.core.*
import okhttp3.mockwebserver.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

/** Runs the real application class, activity, view model and storage. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h914dp-xhdpi")
class LaunchTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app get() = RuntimeEnvironment.getApplication() as MusicApp
    private val server = MockWebServer()
    @Before fun start() {
        val http = Http(retryDelays = emptyList())
        app.brainz = MusicBrainz(http, server.url("/"), pause = 0)
        app.covers = Covers(http, server.url("/covers/"))
        app.lrcLib = LrcLib(http, server.url("/lyrics/"), pause = 0)
    }
    @After fun stop() = server.shutdown()

    private fun await(text: String) = rule.waitUntilAtLeastOneExists(hasText(text, substring = true), 15_000)
    /** Waits for something that need not be on the screen. */
    private fun settle(done: () -> Boolean) = rule.waitUntil(15_000) { rule.waitForIdle(); done() }
    private fun tab(tab: Tab) = rule.onNode(hasText(tab.label) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()
    private fun file(name: String, text: String) = Uri.fromFile(File(app.cacheDir, name).apply { writeText(text) })
    private val now = System.currentTimeMillis() / 1000

    @Test fun `from the first run to a song and back`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var model: MusicViewModel
            scenario.onActivity { model = ViewModelProvider(it)[MusicViewModel::class.java] }
            await("Bring In Your Plays")
            model.read(file("wrong.csv", "name,price\r\nTea,3\r\n"))
            await("does not look like a list of plays")
            model.read(file("plays.csv", Fixtures.HEAD + (1..40).joinToString("") { Fixtures.line(now - it * 3_600, if (it % 2 == 0) "Air" else "The Cure", "Song $it", "Album ${it % 3}") }))
            await("Search songs, artists, albums") // The welcome page says "Added 40 plays" a moment before the list is there.
            await("40 plays")
            rule.onNodeWithText("Search songs, artists, albums").performTextInput("cure \"song 7\"")
            await("1 of 40 plays")
            rule.onNodeWithText("Song 7").performClick()
            await("At a Glance")
            rule.onNodeWithText("Listen on Spotify").performClick()
            assertEquals("spotify:search:Song%207%20The%20Cure", shadowOf(app).nextStartedActivity.dataString)

            rule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Remove"))
            rule.onNodeWithText("Remove").performClick()
            await("Not Here")
            await("Removed one play of Song 7")
            rule.onNodeWithText("Undo").performClick()
            await("At a Glance")

            scenario.recreate()
            await("At a Glance")
            rule.onNodeWithText("Back").performClick()
            await("1 of 40 plays")
            tab(Tab.LIBRARY)
            await("40 songs")
            tab(Tab.ARTISTS)
            await("2 artists")
            await("20 plays")
            tab(Tab.TRENDS)
            await("Plays Over Time")
            tab(Tab.SETTINGS)
            await("40 plays, kept on this phone")
            rule.onNodeWithText("This phone").performClick()
            await("Allow access")
            rule.onNodeWithText("Allow access").performClick()
            assertEquals(ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS, shadowOf(app).nextStartedActivity.action)
        }
    }

    @Test fun `a copy can be saved and read back`() {
        app.history.read((Fixtures.HEAD + Fixtures.line(now, "Air", "Sexy Boy")).byteInputStream(), "a.csv", 1)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var model: MusicViewModel
            scenario.onActivity { model = ViewModelProvider(it)[MusicViewModel::class.java] }
            await("Sexy Boy")
            val copy = File(app.cacheDir, "copy.csv")
            shadowOf(app.contentResolver).registerOutputStream(Uri.fromFile(copy), copy.outputStream())
            model.writeCopy(Uri.fromFile(copy))
            await("Saved 1 play")
            model.removeEverything()
            await("Bring In Your Plays")
            model.read(Uri.fromFile(copy))
            await("Sexy Boy")
        }
    }

    @Test fun `the way a list is sorted outlasts the app`() {
        app.history.read((Fixtures.HEAD + Fixtures.line(now, "Air", "Sexy Boy") + Fixtures.line(now - 900, "The Cure", "Lovesong") + Fixtures.line(now - 1_800, "The Cure", "Lovesong")).byteInputStream(), "a.csv", 1)
        val order = Order(listOf(By(Sort.TOTAL), By(Sort.ARTIST, true)))
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            await("Date played, newest first")
            lateinit var model: MusicViewModel
            scenario.onActivity { model = ViewModelProvider(it)[MusicViewModel::class.java] }
            model.order(order)
            model.orderShelf(Shelf.ARTISTS, Order(Sort.NAME, true))
            await("Total plays, then artist")
            rule.waitUntil(15_000) { app.history.orders() == Orders(order, mapOf(Shelf.ARTISTS to Order(Sort.NAME, true))) }
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            await("Total plays, then artist")
            tab(Tab.LIBRARY)
            await("Plays, most first")
            tab(Tab.ARTISTS)
            await("Name, Z to A")
        }
    }

    @Test fun `similar artists are asked for once, and lead to new ones`() {
        val asked = CopyOnWriteArrayList<String>()
        var offline = true
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val url = request.requestUrl!!
                val id = url.queryParameter("artist_mbids")
                asked += id ?: url.queryParameter("query") ?: "popularity"
                fun some(vararg names: String) = MockResponse().setBody(names.joinToString(prefix = "[", postfix = "]") { """{"artist_mbid":"${it.lowercase()}","name":"$it","comment":"","score":${900 - it.length}}""" })
                return when {
                    offline -> MockResponse().setResponseCode(503)
                    url.encodedPath.endsWith("popularity/artist") -> MockResponse().setBody("[]")
                    id == "wrong" -> MockResponse().setResponseCode(400)
                    id == "air" -> some("Zero 7", "The Cure", "Morcheeba")
                    id != null -> some("Air", "Massive Attack")
                    else -> MockResponse().setBody("""{"count":1,"artists":[{"id":"air","name":"Air"}]}""")
                }
            }
        }
        app.listens = ListenBrainz(Http(retryDelays = emptyList()), server.url("/"), server.url("/1/"), pause = 0)
        app.history.read((Fixtures.HEAD + Fixtures.line(now, "Air", "Sexy Boy", artistId = "wrong") + Fixtures.line(now - 900, "The Cure", "Lovesong")).byteInputStream(), "a.csv", 1)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            await("Sexy Boy")
            tab(Tab.ARTISTS)
            await("2 artists")
            rule.onNodeWithText("Air").performClick()
            await("Explore similar artists")
            rule.onNodeWithText("Explore similar artists").performClick()
            await("The service is busy")
            offline = false
            asked.clear()
            rule.onNodeWithText("Try again").performClick()
            await("3 artists, most similar first. 2 new to you.")
            assertEquals("A wrong ID from a file is put right by name", listOf("wrong", "artist:\"Air\"", "air", "popularity"), asked)
            rule.onNodeWithText("Morcheeba").performClick()
            await("Massive Attack")
            rule.onNodeWithText("Listen on Spotify").performClick()
            assertEquals("spotify:search:Morcheeba", shadowOf(app).nextStartedActivity.dataString)
            asked.clear()
            offline = true
            rule.onNodeWithText("Back").performClick()
            await("3 artists")
            scenario.recreate()
            await("3 artists")
            assertTrue("An answer is remembered", asked.isEmpty())
            app.history.removeEverything()
            assertNull("Removing everything takes the answers along", app.history.similar("air"))
        }
    }

    @Test fun `a song's cover and lyrics are asked for once, and only when it is opened`() {
        val asked = CopyOnWriteArrayList<String>()
        var online = false
        val picture = java.io.ByteArrayOutputStream().also { Fixtures.picture.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
        fun group(id: String) = """{"id":"$id","title":"Moon Safari","primary-type":"Album","artist-credit":[{"name":"Air","artist":{"id":"a","name":"Air"}}]}"""
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (!online) return MockResponse().setResponseCode(503)
                val url = request.requestUrl!!
                asked += url.encodedPath
                return when (url.encodedPath) {
                    "/release-group" -> MockResponse().setBody("""{"release-groups":[${group("bare")},${group("full")}]}""")
                    "/recording" -> MockResponse().setBody("""{"recordings":[]}""")
                    "/covers/release-group/full/front-500" -> MockResponse().setBody(okio.Buffer().write(picture))
                    "/lyrics/search" -> MockResponse().setBody(if (url.queryParameter("track_name") == "Sexy Boy") """[{"trackName":"Sexy Boy","artistName":"Air","duration":298.0,"plainLyrics":"made-up words"}]""" else "[]")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        val first = listOf("/release-group", "/covers/release-group/bare/front-500", "/covers/release-group/full/front-500", "/lyrics/get", "/lyrics/search")
        app.history.read((Fixtures.HEAD + Fixtures.line(now - 60, "Air", "Sexy Boy", "Moon Safari") + Fixtures.line(now - 900, "Air", "Remember", "Moon Safari")).byteInputStream(), "a.csv", 1)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var model: MusicViewModel
            scenario.onActivity { model = ViewModelProvider(it)[MusicViewModel::class.java] }
            await("2 plays")
            assertEquals(emptyList<String>(), asked)
            rule.onNodeWithText("Sexy Boy").performClick()
            await("The service is busy")
            online = true
            rule.onAllNodesWithText("Try again").onFirst().performClick()
            rule.waitUntilAtLeastOneExists(hasContentDescription("Cover of Moon Safari"), 15_000)
            settle { (model.sleeve.value?.lyrics as? Sought.Found)?.it == Lyrics("made-up words") }
            assertEquals(first.sorted(), asked.sorted())
            asked.clear()
            // Another song from the album has the same cover.
            rule.onNodeWithText("Back").performClick()
            rule.onNodeWithText("Remember").performClick()
            settle { model.sleeve.value?.lyrics == Sought.None }
            rule.waitUntilAtLeastOneExists(hasContentDescription("Cover of Moon Safari"), 15_000)
            assertEquals(listOf("/lyrics/get", "/lyrics/search"), asked)
            asked.clear()
            // Everything is remembered, also that there is nothing.
            for (title in listOf("Sexy Boy", "Remember")) {
                rule.onNodeWithText("Back").performClick()
                rule.onNodeWithText(title).performClick()
                settle { model.sleeve.value.let { s -> s?.cover is Sought.Found && s.lyrics == if (title == "Remember") Sought.None else Sought.Found(Lyrics("made-up words")) } }
            }
            assertEquals(emptyList<String>(), asked)
            model.removeEverything()
            settle { !File(app.cacheDir, "liner").exists() }
        }
    }

    @Test fun `a phrase leads to the song it is from`() {
        app.history.read((Fixtures.HEAD + Fixtures.line(now - 60, "Air", "Sexy Boy") + Fixtures.line(now - 900, "The Cure", "Lovesong - 2010 Remaster") + Fixtures.line(now - 990, "The Cure", "Lovesong")).byteInputStream(), "a.csv", 1)
        app.words.put(Words.key("The Cure", "Lovesong"), Lyrics("A lamp on the stair\n\nDon't you wait by the harbor"), 1)
        app.words.put(Words.key("Somebody", "Not in the library"), Lyrics("wait by the harbor"), 1)
        ActivityScenario.launch(MainActivity::class.java).use {
            await("3 plays")
            rule.onNodeWithText("Search songs, artists, albums").performTextInput("wait by the harbor")
            await("Nothing matches")
            rule.onNodeWithText("Look for this in lyrics").performClick()
            await("Don't you wait by the harbor")
            rule.onNodeWithText("1 song").assertExists()
            await("1 of 2 songs checked so far")
            rule.onNodeWithText("Lovesong", substring = true).assertExists()
            // Lyrics that arrive while the page is open are found too.
            app.words.put(Words.key("Air", "Sexy Boy"), Lyrics("I will wait at the harbor"), System.currentTimeMillis())
            await("I will wait at the harbor")
            rule.onNodeWithText("Also close").assertExists()
            await("2 of your 2 songs have lyrics")
            rule.onNodeWithText("Don't you wait by the harbor").performClick()
            await("At a Glance")
            rule.onNodeWithText("Back").performClick()
            await("I will wait at the harbor")
            rule.onNodeWithContentDescription("Clear the search").performClick()
            await("Small mistakes do not matter")
            rule.onNodeWithText("Back").performClick()
            await("Nothing matches")
        }
    }

    @Test fun `plays exported from last fm fill the gaps`() {
        val asked = CopyOnWriteArrayList<String>()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val url = request.requestUrl!!
                if (url.queryParameter("user") != "someone") return MockResponse().setResponseCode(404).setBody("""{"message":"User not found","error":6}""")
                asked += url.queryParameter("from").orEmpty()
                fun play(time: Long, title: String) = """{"artist":{"mbid":"","#text":"Air"},"mbid":"","album":{"mbid":"","#text":"Moon Safari"},"name":"$title","date":{"uts":"$time","#text":"x"}}"""
                return MockResponse().setBody("""{"recenttracks":{"track":[${play(now - 60, "Talisman")},${play(now - 900, "Sexy Boy")}],"@attr":{"totalPages":"1"}}}""")
            }
        }
        app.lastFm = LastFm(Http(retryDelays = emptyList()), server.url("/2.0/"), pause = 0)
        app.history.read((Fixtures.HEAD + Fixtures.line(now - 900, "Air", "Sexy Boy")).byteInputStream(), "recenttracks-nobody-1.csv", 1)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var model: MusicViewModel
            scenario.onActivity { model = ViewModelProvider(it)[MusicViewModel::class.java] }
            await("1 play")
            tab(Tab.SETTINGS)
            rule.onNodeWithText("Export from last.fm").performClick()
            await("nobody")
            rule.onNodeWithText("API key").performScrollTo().performTextInput("k")
            rule.onNodeWithText("Export").performScrollTo().performClick()
            await("last.fm does not know this name")
            rule.onNodeWithText("nobody").performScrollTo().performTextReplacement("someone")
            rule.onNode(hasSetTextAction() and hasText("Days back")).performScrollTo().performTextReplacement("3")
            rule.onNodeWithText("Export").performScrollTo().performClick()
            await("Found 2 plays since")
            assertEquals(listOf("${java.time.LocalDate.now().minusDays(3).atStartOfDay(java.time.ZoneId.systemDefault()).toEpochSecond()}"), asked)
            rule.onNodeWithText("Add to my plays").performScrollTo().performClick()
            await("Added 1 play. 1 play was already here.")
            assertEquals(listOf("Talisman", "Sexy Boy"), app.history.recent(9).map { it.title })
            assertEquals("last.fm export, 3 days back", app.history.uploads().first().name)
            val saved = File(app.cacheDir, "saved.csv")
            assertEquals("recenttracks-someone-${now - 60}.csv", model.export.value.ready!!.name)
            shadowOf(app.contentResolver).registerOutputStream(Uri.fromFile(saved), saved.outputStream())
            model.writeExport(Uri.fromFile(saved))
            await("Saved 2 plays")
            assertEquals(3, saved.readLines().size)
            assertEquals(ExportForm("someone", "k", 3), app.history.exportForm())
            repeat(5) { model.stopExport(); model.export(ExportForm("someone", "k", it)) } // Each has to wait for the one before to let go of the file.
            rule.waitUntil(15_000) { model.export.value.ready != null }
            assertEquals(4, model.export.value.ready!!.form.days)
            assertEquals(3, model.export.value.ready!!.file.readLines().size)
        }
    }

    @Test fun `the listen button follows the choice in settings`() {
        fun first(where: ListenIn): Intent = Players.listen(where, "Jóga", "Björk").first()
        assertEquals("com.spotify.music", first(ListenIn.SPOTIFY).`package`)
        assertEquals("https://music.youtube.com/search?q=J%C3%B3ga%20Bj%C3%B6rk", first(ListenIn.YOUTUBE_MUSIC).dataString)
        assertEquals("android.media.action.MEDIA_PLAY_FROM_SEARCH", first(ListenIn.PHONE).action)
    }
}
