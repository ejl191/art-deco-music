package com.ejl191.music.core

import org.junit.Assert.*
import org.junit.Test

class EarTest {
    private data class Saved(val title: String, val started: Long, val seconds: Long)
    private val log = ArrayList<Saved>()
    private val ear = Ear { s, started, ms -> log += Saved(s.track.title, started, ms / 1000) }
    private fun song(title: String, seconds: Long = 200, album: String? = null) = Sound(Track(title, "Air", album), seconds * 1000, "player")
    private fun hear(s: Sound?, playing: Boolean, position: Long, at: Long) = ear.hear(s, playing, position * 1000, at * 1000, 1_000_000 + at)
    /** The last word on each play. */
    private val plays get() = log.groupBy { it.title to it.started }.map { it.value.last() }

    @Test fun `a song counts at half its length and keeps its full time`() {
        hear(song("One"), true, 0, 0)
        assertEquals(100_000L, ear.due)
        ear.check(100_000)
        assertEquals(listOf(Saved("One", 1_000_000, 100)), log)
        assertNull(ear.due)
        hear(song("Two"), true, 0, 200)
        assertEquals(listOf(Saved("One", 1_000_000, 200)), plays)
    }

    @Test fun `skipped songs do not count, and long ones count after four minutes`() {
        hear(song("Skipped"), true, 0, 0)
        hear(song("Long", 1200), true, 0, 60)
        assertEquals(240_000L, ear.due)
        ear.check((60 + 240) * 1000)
        ear.stop((60 + 500) * 1000)
        assertEquals(listOf(Saved("Long", 1_000_060, 500)), plays)
    }

    @Test fun `pauses do not count as listening`() {
        hear(song("One"), true, 0, 0)
        hear(song("One"), false, 50, 50)
        assertNull(ear.due)
        assertNull(ear.dueAt)
        hear(song("One"), true, 50, 5000)
        assertEquals(50_000L, ear.due)
        assertEquals(5_050_000L, ear.dueAt)
        ear.stop(5150 * 1000)
        assertEquals(listOf(Saved("One", 1_000_000, 200)), plays)
    }

    @Test fun `repeating a song counts it again, and jumping around in it does not`() {
        hear(song("One"), true, 0, 0)
        hear(song("One"), true, 0, 200)
        hear(song("One"), true, 1, 400)
        hear(song("One"), true, 150, 420) // Jumps ahead.
        hear(song("One"), true, 30, 430) // And back.
        ear.stop(600 * 1000)
        assertEquals(listOf(1_000_000L, 1_000_200L, 1_000_400L), plays.map { it.started })
    }

    @Test fun `details that arrive late are kept, and blinks are ignored`() {
        hear(song("One", 0), true, 0, 0)
        hear(song("One", 200, "Moon Safari"), true, 1, 1)
        hear(null, false, 0, 60)
        hear(song("One", 200, "Moon Safari"), true, 60, 61)
        ear.stop(201 * 1000)
        assertEquals("Moon Safari", null, ear.sound)
        assertEquals(listOf(Saved("One", 1_000_000, 200)), plays)
    }

    @Test fun `a start in a paused state is timed from when the music starts`() {
        hear(song("One"), false, 0, 0)
        hear(song("One"), true, 0, 900)
        ear.stop(1100 * 1000)
        assertEquals(1_000_900L, plays.single().started)
    }

    @Test fun `a player that disappears cannot play all night, and jingles never count`() {
        hear(song("One"), true, 0, 0)
        ear.stop(30_000 * 1000)
        hear(song("Jingle", 25), true, 0, 40_000)
        assertNull(ear.due)
        assertNull(ear.dueAt)
        ear.stop(40_025 * 1000)
        assertEquals(listOf(Saved("One", 1_000_000, 200)), plays)
    }

    @Test fun `advertisements and podcasts are not songs`() {
        assertTrue(Ear.isMusic("La femme d'argent", "Air", "spotify:track:1"))
        assertFalse(Ear.isMusic("Episode 12", "Some Show", "spotify:episode:1"))
        assertFalse(Ear.isMusic("Advertisement", "Spotify", null))
        assertFalse(Ear.isMusic("Something", " ", null))
    }
}
