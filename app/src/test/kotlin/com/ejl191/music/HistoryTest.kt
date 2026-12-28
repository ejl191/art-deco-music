package com.ejl191.music

import com.ejl191.music.core.*
import com.ejl191.music.core.MusicBrainz.Wanted
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.InputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class HistoryTest {
    private val history by lazy { History(RuntimeEnvironment.getApplication()) }
    private val t = 1_700_000_000L
    private fun read(vararg lines: String, name: String = "recenttracks-someone-1.csv") = history.read((Fixtures.HEAD + lines.joinToString("")).byteInputStream(), name, 5)
    private fun titles() = history.recent(100).map { it.title }
    private val file = arrayOf(Fixtures.line(t + 600, "Air", "Sexy Boy", "Moon Safari"), Fixtures.line(t + 300, "Air", "Sexy Boy", "Moon Safari"), Fixtures.line(t, "The Cure", "Lovesong - 2010 Remaster", artistId = "cure", titleId = "love"))

    @Test fun `a file is added once, and a newer one adds only what is new`() {
        assertEquals(Added(3, 0, PlaysFile.Result(3, 0, 0)), read(*file))
        assertEquals(0, read(*file).added)
        assertEquals("A file that adds nothing is not listed", 1, history.uploads().size)
        val newer = read(Fixtures.line(t + 900, "Air", "Remember"), *file, name = "newer.csv")
        assertEquals(1, newer.added)
        assertEquals(3, newer.known)
        assertEquals(listOf("newer.csv" to 1, "recenttracks-someone-1.csv" to 3), history.uploads().map { it.name to it.plays })
        val all = history.load()
        assertEquals(4, all.plays.size)
        assertEquals(listOf("Air", "The Cure"), all.artists.map { it.name }.sorted())
        history.removeUpload(history.uploads().first { it.plays == 3 }.id)
        assertEquals(listOf("Remember"), titles())
    }

    @Test fun `a file that breaks halfway leaves nothing behind`() {
        val broken = object : InputStream() {
            private val good = (Fixtures.HEAD + file.joinToString("").repeat(400)).byteInputStream()
            override fun read(): Int = good.read().also { if (it < 0) throw java.io.IOException("Lost the connection") }
        }
        assertThrows(java.io.IOException::class.java) { history.read(broken, "a.csv", 5) }
        assertEquals(0, history.count())
        assertTrue(history.uploads().isEmpty())
        assertThrows(UnreadableFile::class.java) { read(name = "lovedtracks-someone-1.csv") }
        assertEquals(3, read(*file).added)
    }

    @Test fun `what the phone heard is updated in place and matched with a later file`() {
        val sound = Sound(Track("Sexy Boy", "Air", null), 298_000, "com.spotify.music")
        history.heard(sound, t + 310, 149_000)
        history.heard(sound.copy(track = sound.track.copy(album = "Moon Safari")), t + 310, 290_000)
        assertEquals(1, history.count())
        assertEquals("One of the two plays was heard by the phone", 2, read(*file).added)
        val all = history.load()
        assertEquals(listOf(-1, 290_000, -1), all.plays.listened.toList())
        assertEquals(298_000, all.songs.first { it.title == "Sexy Boy" }.lengthMs)
        // Guests are dropped when the main artist is already known.
        history.heard(Sound(Track("Remember", "Air, Beth Hirsch"), 0, "com.spotify.music"), t + 5_000, 100_000)
        assertEquals("Air", history.recent(1).single().artist)
    }

    @Test fun `a removed play stays removed when the file is read again`() {
        read(*file)
        val play = history.load().plays.id.last()
        history.setGone(play, true)
        assertEquals(2, history.count())
        assertEquals(0, read(*file).added)
        assertEquals(2, history.count())
        history.setGone(play, false)
        assertEquals(3, history.count())
    }

    @Test fun `a saved copy brings everything to a new phone`() {
        read(*file)
        history.heard(Sound(Track("Say \"Hi\", ok", "Earth, Wind & Fire"), 240_000, "com.spotify.music"), t + 9_000, 200_000)
        val copy = ByteArrayOutputStream()
        assertEquals(4, history.write(copy))
        val before = history.load().plays.run { time.toList() to listened.toList() }
        assertEquals("The same phone already has them all", 0, history.read(copy.toByteArray().inputStream(), "copy.csv", 6).added)
        history.removeEverything()
        assertEquals(0, history.count())
        assertEquals(4, history.read(copy.toByteArray().inputStream(), "copy.csv", 6).added)
        assertEquals(before, history.load().plays.run { time.toList() to listened.toList() })
        assertEquals(240_000, history.load().songs.first { it.title.startsWith("Say") }.lengthMs)
    }

    @Test fun `the export page starts with the name in an uploaded file, then with what was entered last`() {
        assertEquals(ExportForm(), history.exportForm())
        history.read((Fixtures.HEAD + Fixtures.line(t, "Air", "Sexy Boy")).byteInputStream(), "recenttracks-some-one_9-1798329600 (1).csv", 1)
        assertEquals("some-one_9", history.exportForm().name)
        val form = ExportForm("other", "abc", null, LastFm.Kind.LOVED)
        history.keepExportForm(form)
        assertEquals(form, history.exportForm())
    }

    @Test fun `lookups go from IDs to names to one at a time, and never ask twice`() {
        read(*file, Fixtures.line(t + 50, "The Cure", "Lovesong"))
        val (cure) = history.artistsToLookUp(10).map { it.first }.filter { it.mbid != null }
        assertEquals("cure", cure.mbid)
        history.learnedArtists(listOf(cure), emptyMap())
        val again = history.artistsToLookUp(10).first { it.first.id == cure.id }
        assertNull(again.first.mbid)
        assertFalse(again.second)
        history.learnedArtists(listOf(again.first), emptyMap())
        assertTrue("Now it is asked about alone", history.artistsToLookUp(10).first { it.first.id == cure.id }.second)
        history.learnedArtists(listOf(again.first), mapOf(cure.id to MusicBrainz.Found(listOf("post-punk", "new wave"), "new")))
        assertEquals(listOf("Air"), history.artistsToLookUp(10).map { it.first.artist })
        assertEquals(listOf("post-punk", "new wave"), history.load().artists.first { it.name == "The Cure" }.genres)
        assertEquals("new", history.artistId("the cure"))

        assertNull(history.similar("new"))
        val found = KeptSimilar(7, listOf(Similar("x", "Somebody"), Similar("other", "THE CURE")))
        repeat(203) { history.keepSimilar("artist $it", found) }
        assertNull("Only the newest answers are kept", history.similar("artist 2"))
        assertEquals(found, history.similar("artist 3"))
        assertEquals("A known ID stays", "new", history.artistId("The Cure"))

        val love = history.songsToLookUp(10).map { it.first }.first { it.mbid == "love" }
        history.learnedLengths(listOf(love), mapOf(love.id to 208_000))
        assertEquals("The original and the remaster share the answer", listOf(208_000, 208_000), history.load().songs.filter { it.title.startsWith("Lovesong") }.map { it.lengthMs })
        assertEquals(ToLookUp(1, 2, 1, 3), history.toLookUp())
    }

    @Test fun `the week's top artists and the settings are kept`() {
        read(*file)
        assertEquals(listOf("Air" to 2, "The Cure" to 1), history.top(t, 5))
        assertEquals(listOf("Air" to 1), history.top(t + 400, 5))
        history.update { it.copy(merge = false, apps = mapOf("com.spotify.music" to false)) }
        val fresh = History(RuntimeEnvironment.getApplication()).settings.value
        assertFalse(fresh.merge)
        assertFalse(fresh.counts("com.spotify.music"))
        assertTrue(fresh.counts("com.apple.android.music"))
        assertFalse(fresh.counts("com.android.chrome"))
    }

    /** Many years of plays. The limits only catch work that grows out of hand. */
    @Test fun `a long history is read in reasonable time`() {
        val n = 150_000
        val text = buildString { append(Fixtures.HEAD); for (i in 0 until n) append(Fixtures.line(1_200_000_000L + (n - i) * 1_500L, "Artist ${i * 31 % 4000}", "Song ${i * 17 % 25_000}", "Album ${i * 31 % 9000}")) }
        fun <T> timed(what: String, limit: Long, work: () -> T): T { val from = System.nanoTime(); return work().also { val ms = (System.nanoTime() - from) / 1_000_000; println("$what: $ms ms"); assertTrue("$what took $ms ms", ms < limit) } }
        assertEquals(n, timed("First upload", 40_000) { history.read(text.byteInputStream(), "a.csv", 1) }.added)
        assertEquals(0, timed("Second upload", 40_000) { history.read(text.byteInputStream(), "b.csv", 2) }.added)
        timed("Load", 20_000) { history.load().run { Library(artists, songs, albums, plays, true) } }
        timed("Songs to look up", 10_000) { assertEquals(400, history.songsToLookUp(400).size) }
        timed("Widget", 5_000) { history.recent(12); history.top(1_400_000_000, 12) }
    }
}
