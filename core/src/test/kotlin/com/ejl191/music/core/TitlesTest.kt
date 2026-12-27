package com.ejl191.music.core

import org.junit.Assert.*
import org.junit.Test

class TitlesTest {
    @Test fun `packaging labels are dropped and performances are kept`() {
        val same = mapOf(
            "Heroes - 2017 Remaster" to "Heroes", "Heroes (2017 Remaster)" to "Heroes", "Here Comes the Sun - Remastered 2009" to "Here Comes the Sun",
            "Something [Remastered]" to "Something", "Taxman - 2022 Mono" to "Taxman", "Help! - Stereo Mix" to "Help!", "Song - 2011 - Remaster" to "Song",
            "Rumours (Super Deluxe)" to "Rumours", "OK Computer (Collector's Edition)" to "OK Computer", "The Wall (2011 Remastered Version)" to "The Wall",
            "Abbey Road (50th Anniversary Edition)" to "Abbey Road", "Creep (Album Version)" to "Creep", "Judy - Blue Eyes - 2005 Remaster" to "Judy - Blue Eyes",
            "Money (Remastered 2011) [Deluxe Edition]" to "Money", "Hurt - Live / 2009 Remaster" to "Hurt - Live", "Hurt (Live / Remastered)" to "Hurt (Live)",
        )
        for ((from, to) in same) assertEquals(to, Titles.clean(from))
        val kept = listOf(
            "Heroes - Live", "Heroes (Live at Earls Court)", "Blue Monday - 12\" Version", "Strobe (Radio Edit)", "Layla (Acoustic)", "Style (Taylor's Version)", "1999", "Song - 2011",
            "Titanium (feat. Sia)", "Glue (Original Mix)", "(I Can't Get No) Satisfaction", "Remaster", "Stereo", "Mono", "Love Song - Demo", "Hyperballad (Brodsky Quartet Version)", "Bonus",
        )
        for (t in kept) assertEquals(t, Titles.clean(t))
    }

    @Test fun `keys ignore capitals and quote styles, and merging can be turned off`() {
        assertEquals(Titles.key("Don’t Stop", true), Titles.key("don't stop", true))
        assertEquals(Titles.key("Heroes", true), Titles.key("Heroes - 2017 Remaster", true))
        assertNotEquals(Titles.key("Heroes", false), Titles.key("Heroes - 2017 Remaster", false))
    }

    @Test fun `guests do not make a different artist`() {
        assertTrue(Titles.sameArtist("Daft Punk", "Daft Punk, Pharrell Williams, Nile Rodgers"))
        assertTrue(Titles.sameArtist("Calvin Harris feat. Rihanna", "Calvin Harris"))
        assertFalse(Titles.sameArtist("Air", "Air Supply"))
        val known = setOf("Tyler, The Creator", "Daft Punk", "Earth, Wind & Fire")
        assertEquals("Tyler, The Creator", Titles.mainArtist("Tyler, The Creator, Kali Uchis", null, known::contains))
        assertEquals("Earth, Wind & Fire", Titles.mainArtist("Earth, Wind & Fire", null, known::contains))
        assertEquals("Daft Punk", Titles.mainArtist("Daft Punk, Pharrell Williams", null, known::contains))
        assertEquals("Rosalía", Titles.mainArtist("Rosalía, Bad Bunny", "Rosalía", known::contains))
        assertEquals("Crosby, Stills & Nash", Titles.mainArtist("Crosby, Stills & Nash", "Crosby, Stills & Nash", known::contains))
        assertEquals("Unknown, Person", Titles.mainArtist("Unknown, Person", "Various Artists", known::contains))
    }

    @Test fun `search text forgives accents, punctuation and spacing`() {
        fun finds(query: String, text: String) = Titles.searchable(text).let { t -> Titles.words(query).all { it in t } }
        assertTrue(finds("beyonce", "Beyoncé"))
        assertTrue(finds("sigur ros", "Sigur Rós"))
        assertTrue(finds("acdc", "AC/DC"))
        assertTrue(finds("ac/dc", "AC/DC"))
        assertTrue(finds("dont", "Don't Stop"))
        assertTrue(finds("don’t", "Don't Stop"))
        assertTrue(finds("rem", "R.E.M."))
        assertTrue(finds("bjork", "Björk"))
        assertTrue(finds("mo", "MØ"))
        assertTrue(finds("!!!", "!!!"))
        assertTrue(finds("宇多田", "宇多田ヒカル"))
        assertTrue(finds("\"dark side\"", "The Dark Side of the Moon"))
        assertFalse(finds("\"side dark\"", "The Dark Side of the Moon"))
        assertEquals(emptyList<String>(), Titles.words("  \" "))
    }
}
