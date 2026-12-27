package com.ejl191.music.core

import org.junit.Assert.*
import org.junit.Test

class PlaysFileTest {
    private val head = "uts,utc_time,artist,artist_mbid,album,album_mbid,track,track_mbid\r\n"
    private fun read(text: String, name: String? = "recenttracks-someone-1700000000.csv") = ArrayList<Play>().let { all -> PlaysFile.read(text.byteInputStream(), name) { all += it } to all }
    private fun refused(text: String, name: String? = null) = assertThrows(UnreadableFile::class.java) { read(text, name) }.message!!

    @Test fun `reads the export exactly as the site writes it`() {
        val (result, plays) = read(
            head + "\"1700000300\",\"14 Nov 2023, 22:18\",\"Tyler, The Creator\",\"f6beac20-5dfe-4d1f-ae02-0b0a740aafd6\",\"IGOR\",\"\",\"EARFQUAKE\",\"\"\r\n" +
                "\"1700000000\",\"14 Nov 2023, 22:13\",\"David Bowie\",\"\",\"\"\"Heroes\"\"\",\"\",\"\"\"Heroes\"\" - 2017 Remaster\",\"abc\"\r\n" +
                "\"1699999000\",\"14 Nov 2023, 21:56\",\"Sigur Rós\",\"\",\"\",\"\",\"Line\nbreak\",\"\"\r\n",
        )
        assertEquals(PlaysFile.Result(3, 0, 0), result)
        assertEquals(Play(1700000300, Track("EARFQUAKE", "Tyler, The Creator", "IGOR", null, "f6beac20-5dfe-4d1f-ae02-0b0a740aafd6")), plays[0])
        assertEquals(Track("\"Heroes\" - 2017 Remaster", "David Bowie", "\"Heroes\"", "abc"), plays[1].track)
        assertEquals("Line\nbreak", plays[2].track.title)
        assertNull(plays[2].track.album)
    }

    @Test fun `survives a trip through a spreadsheet`() {
        val (_, semicolons) = read("\uFEFFuts;utc_time;artist;album;track\n1,7E+09;14 Nov 2023, 22:13;Air;Moon Safari;La femme d'argent\n")
        assertEquals(1699999980L, semicolons.single().time)
        assertEquals("La femme d'argent", semicolons.single().track.title)
    }

    @Test fun `reads the other common layout, which has no header`() {
        val (_, plays) = read("Radiohead,OK Computer,Karma Police,03 Feb 2021 09:47\nRadiohead,,Creep,03 Feb 2021 09:40\n", "someone.csv")
        assertEquals(listOf(1612345620L, 1612345200L), plays.map { it.time })
        assertEquals(Track("Karma Police", "Radiohead", "OK Computer"), plays[0].track)
    }

    @Test fun `counts rows it had to leave out`() {
        val (result, plays) = read(head + "\"0\",\"01 Jan 1970, 00:00\",\"A\",\"\",\"\",\"\",\"B\",\"\"\r\n\"1700000000\",\"\",\"\",\"\",\"\",\"\",\"No artist\",\"\"\r\n\"1700000000\",\"\",\"A\",\"\",\"\",\"\",\"B\",\"\"\r\n\r\n")
        assertEquals(PlaysFile.Result(1, 1, 1), result)
        assertEquals(1, plays.size)
    }

    @Test fun `says what is wrong with other files`() {
        assertTrue(refused(head + "\"1700000000\",\"\",\"A\",\"\",\"\",\"\",\"B\",\"\"", "lovedtracks-someone-1700000000.csv").contains("songs you loved"))
        assertTrue(refused("[{\"track\":[]}]").contains("choose CSV"))
        assertTrue(refused("<!doctype html>").contains("not a CSV"))
        assertTrue(refused("PK\u0003\u0004").contains("zip"))
        assertTrue(refused("").contains("empty"))
        assertTrue(refused("name,price\nTea,3").contains("does not look like"))
        assertTrue(refused(head).contains("does not look like"))
    }

    @Test fun `a saved copy reads back the same`() {
        val all = listOf(
            Play(1700000000, Track("Say \"Hi\", ok", "Earth, Wind & Fire", null, "t", "a"), 123_456, 240_000, "com.spotify.music"),
            Play(1600000000, Track("Ænima", "Tool", "Ænima")),
        )
        assertEquals(all, read(PlaysFile.HEADER + all.joinToString("", transform = PlaysFile::row)).second)
    }

    @Test fun `the same file twice adds nothing, and phone plays are recognized`() {
        fun play(time: Long, title: String, artist: String = "Air") = Play(time, Track(title, artist))
        val file = listOf(play(1000, "Sexy Boy"), play(1300, "Sexy Boy"), play(1600, "Sexy Boy"), play(9000, "Remember - 2010 Remaster"))
        fun added(known: Overlap, plays: List<Play>) = (plays.filter { known.isNew(it) == true } + known.settle()).map { it.time }.sorted()
        assertEquals(listOf(1000L, 1300L, 1600L, 9000L), added(Overlap(emptySequence()), file + file[0]))
        assertEquals(emptyList<Long>(), added(Overlap(file.asSequence().map { Overlap.Known(it.time, it.track.title, it.track.artist, false) }), file))
        // The phone heard two of the three repeats, a little out of step, and lists a guest.
        val phone = Overlap(sequenceOf(Overlap.Known(1010, "Sexy Boy", "Air, Beth Hirsch", true), Overlap.Known(1330, "Sexy Boy", "Air", true), Overlap.Known(9200, "Remember", "Air", true)))
        assertEquals("The one the phone missed", listOf(1600L), added(phone, file.reversed()))
        val apart = Overlap(sequenceOf(Overlap.Known(1000, "Sexy Boy", "Air", true)))
        assertEquals(listOf(1000L, 4600L), added(apart, listOf(play(4600, "Sexy Boy"), play(1000, "Sexy Boy", "Air Supply"))))
    }
}
