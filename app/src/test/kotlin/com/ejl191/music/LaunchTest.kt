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
import okhttp3.mockwebserver.MockWebServer
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/** Runs the real application class, activity, view model and storage. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h914dp-xhdpi")
class LaunchTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app get() = RuntimeEnvironment.getApplication() as MusicApp
    private val server = MockWebServer()
    @Before fun start() { app.brainz = MusicBrainz(Http(retryDelays = emptyList()), server.url("/"), pause = 0) }
    @After fun stop() = server.shutdown()

    private fun await(text: String) = rule.waitUntilAtLeastOneExists(hasText(text, substring = true), 15_000)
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
            rule.onNodeWithText("Artists").performClick()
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
            rule.onNodeWithText("Artists").performClick()
            await("Name, Z to A")
        }
    }

    @Test fun `the listen button follows the choice in settings`() {
        fun first(where: ListenIn): Intent = Players.listen(where, "Jóga", "Björk").first()
        assertEquals("com.spotify.music", first(ListenIn.SPOTIFY).`package`)
        assertEquals("https://music.youtube.com/search?q=J%C3%B3ga%20Bj%C3%B6rk", first(ListenIn.YOUTUBE_MUSIC).dataString)
        assertEquals("android.media.action.MEDIA_PLAY_FROM_SEARCH", first(ListenIn.PHONE).action)
    }
}
