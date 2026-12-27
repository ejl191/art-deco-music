package com.ejl191.music

import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.SystemClock
import com.ejl191.music.core.Track
import kotlinx.coroutines.launch
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowMediaController
import java.time.Duration

/** Drives the real listener with a pretend player. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ListenerTest {
    private val app get() = RuntimeEnvironment.getApplication() as MusicApp
    private val manager by lazy { shadowOf(app.getSystemService(MediaSessionManager::class.java)) }
    private val listener by lazy { Robolectric.buildService(Listener::class.java).create().get() }

    private inner class Pretend(id: String) {
        val controller: MediaController = MediaSession(app, id).controller
        private val shadow: ShadowMediaController = Shadow.extract(controller)
        init { shadow.setPackageName(id) }
        fun song(title: String, artist: String, seconds: Long, album: String? = null, id: String? = null) {
            val m = MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, title).putString(MediaMetadata.METADATA_KEY_ARTIST, artist).putString(MediaMetadata.METADATA_KEY_ALBUM, album).putLong(MediaMetadata.METADATA_KEY_DURATION, seconds * 1000)
            if (id != null) m.putString(MediaMetadata.METADATA_KEY_MEDIA_ID, id)
            shadow.setMetadata(m.build())
            shadow.executeOnMetadataChanged(m.build())
        }
        fun state(playing: Boolean, position: Long) {
            val s = PlaybackState.Builder().setState(if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED, position * 1000, 1f, SystemClock.elapsedRealtime()).build()
            shadow.setPlaybackState(s)
            shadow.executeOnPlaybackStateChanged(s)
        }
    }

    private fun pass(seconds: Long) { shadowOf(app.mainLooper).idleFor(Duration.ofSeconds(seconds)); settle() }
    /** Saving happens on another thread, one thing at a time, so a last errand finds everything before it done. */
    private fun settle() { val done = java.util.concurrent.CountDownLatch(1); app.scope.launch { done.countDown() }; assertTrue(done.await(20, java.util.concurrent.TimeUnit.SECONDS)) }
    private fun saved() = app.history.recent(20).map { it.title }.reversed()

    @Before fun start() { app.history.update { it.copy(lookUp = false) }; Listener.clock = { 1_700_000_000 + SystemClock.elapsedRealtime() / 1000 } }

    @Test fun `songs are saved once they count, with what was really heard`() {
        val spotify = Pretend("com.spotify.music")
        manager.addController(spotify.controller)
        listener.onListenerConnected()
        assertTrue(Listener.connected.value)
        spotify.song("La femme d'argent", "Air", 430, "Moon Safari", "spotify:track:1")
        spotify.state(true, 0)
        pass(100)
        assertEquals("Too soon", emptyList<String>(), saved())
        assertEquals("La femme d'argent", app.playing.value?.sound?.track?.title)
        assertFalse(app.playing.value!!.counted)
        assertEquals("Half of the song, less what was heard", 115_000.0, (app.playing.value!!.countsAt!! - SystemClock.elapsedRealtime()).toDouble(), 1_000.0)
        pass(116)
        assertEquals(listOf("La femme d'argent"), saved())
        assertTrue(app.playing.value!!.counted)
        assertNull(app.playing.value!!.countsAt)
        pass(100)
        // The next song arrives while the old position still shows, as players do.
        spotify.song("Sexy Boy", "Air", 298)
        spotify.state(true, 0)
        pass(20)
        spotify.state(false, 20)
        pass(0)
        assertNull("Nothing plays while paused", app.playing.value)
        pass(4_000)
        spotify.state(true, 20)
        pass(140)
        assertEquals(listOf("La femme d'argent", "Sexy Boy"), saved())
        listener.onListenerDisconnected()
        settle()
        assertFalse(Listener.connected.value)
        val plays = app.history.load().plays
        assertEquals(316.0, plays.listened[0] / 1000.0, 1.0)
        assertEquals(160.0, plays.listened[1] / 1000.0, 1.0)
        assertEquals(setOf("com.spotify.music"), app.history.heardApps())
    }

    @Test fun `podcasts, advertisements and other apps do not count until they are allowed`() {
        val spotify = Pretend("com.spotify.music")
        val browser = Pretend("com.android.chrome")
        manager.addController(spotify.controller)
        manager.addController(browser.controller)
        listener.onListenerConnected()
        spotify.song("Episode 12", "A Show", 3_000, id = "spotify:episode:9")
        spotify.state(true, 0)
        browser.song("Some video", "Someone", 300)
        browser.state(true, 0)
        pass(1_000)
        assertEquals(emptyList<String>(), saved())
        assertEquals(setOf("com.android.chrome"), app.history.heardApps())
        app.history.update { it.copy(apps = mapOf("com.android.chrome" to true)) }
        browser.song("Another video", "Someone", 300)
        browser.state(true, 0)
        pass(200)
        assertEquals(listOf("Another video"), saved())
    }

    @Test fun `a song on repeat counts every time`() {
        val player = Pretend("com.maxmpz.audioplayer")
        manager.addController(player.controller)
        listener.onListenerConnected()
        player.song("So What", "Miles Davis", 562)
        repeat(3) { player.state(true, 0); pass(562) }
        assertEquals(3, saved().size)
    }

    @Test fun `reads what players show`() {
        fun data(vararg v: Pair<String, String>) = MediaMetadata.Builder().apply { v.forEach { (k, s) -> putString(k, s) } }.build()
        assertEquals(Track("Jóga", "Björk", "Homogenic"), Listener.sound("p", data(MediaMetadata.METADATA_KEY_TITLE to "Jóga", MediaMetadata.METADATA_KEY_ARTIST to "Björk - Topic", MediaMetadata.METADATA_KEY_ALBUM to " Homogenic "))!!.track)
        assertNull(Listener.sound("p", data(MediaMetadata.METADATA_KEY_TITLE to "Untitled")))
        assertNull(Listener.sound("p", null))
        assertEquals(-1L, Listener.position(null, 5))
    }
}
