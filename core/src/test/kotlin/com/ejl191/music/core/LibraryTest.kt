package com.ejl191.music.core

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.random.Random

class LibraryTest {
    private val zone = ZoneId.of("America/New_York")
    private val today = LocalDate.of(2026, 12, 27)
    private fun at(text: String) = LocalDateTime.parse(text).atZone(zone).toEpochSecond()

    private val artists = listOf(Artist(1, "David Bowie", listOf("art rock", "glam rock")), Artist(2, "The Cure", listOf("post-punk")), Artist(3, "Émilie Simon"), Artist(4, "david bowie"), Artist(5, "Never Played"))
    private val songs = listOf(
        Song(1, 1, "\"Heroes\"", 370_000), Song(2, 1, "\"Heroes\" - 2017 Remaster", 371_000), Song(3, 1, "\"Heroes\" - Live", 0), Song(4, 2, "Lovesong", 210_000),
        Song(5, 3, "Fleur de saison", 0), Song(6, 4, "Ashes to Ashes", 260_000), Song(7, 5, "Unheard", 1),
    )
    private val albums = listOf(Album(1, 1, "\"Heroes\""), Album(2, 1, "\"Heroes\" (2017 Remaster)"), Album(3, 2, "Disintegration"))
    private val listed: List<List<Number>> = listOf( // time, song, album, listened
        listOf(at("2019-03-01T08:00:00"), 1, 1, -1), listOf(at("2020-06-05T23:30:00"), 4, 3, -1), listOf(at("2026-12-01T09:00:00"), 2, 2, -1), listOf(at("2026-12-20T09:10:00"), 2, 2, 300_000),
        listOf(at("2026-12-25T21:00:00"), 3, -1, -1), listOf(at("2026-12-26T23:59:00"), 5, -1, 90_000), listOf(at("2026-12-27T00:01:00"), 6, -1, -1),
    )
    private fun library(merge: Boolean = true) = Library(artists, songs, albums, Plays(LongArray(7) { it.toLong() }, LongArray(7) { listed[it][0].toLong() }, IntArray(7) { listed[it][1].toInt() }, IntArray(7) { listed[it][2].toInt() }, IntArray(7) { listed[it][3].toInt() }), merge, zone)
    private val lib = library()

    private fun plays(text: String = "", period: Period = Period.All, genre: String? = null, sort: Sort = Sort.DATE, down: Boolean = true) =
        lib.plays(Filter(text, period, genre), Order(sort, down), today).map { lib.song(it).name }
    private fun rows(shelf: Shelf, text: String = "", period: Period = Period.All, genre: String? = null, sort: Sort = Sort.PLAYS, down: Boolean = sort.down, l: Library = lib) =
        l.rows(shelf, Filter(text, period, genre), Order(sort, down), today).map { "${it.entry.name} ${it.plays}" }

    @Test fun `remasters count together and live versions do not`() {
        assertEquals(listOf("\"Heroes\" 3", "Ashes to Ashes 1", "Fleur de saison 1", "\"Heroes\" - Live 1", "Lovesong 1"), rows(Shelf.SONGS))
        assertEquals(listOf("\"Heroes\" - 2017 Remaster" to 2, "\"Heroes\"" to 1), lib.versions(lib.songs.first { it.name == "\"Heroes\"" }))
        assertEquals(listOf("\"Heroes\" 3", "Disintegration 1"), rows(Shelf.ALBUMS))
        assertEquals(6, rows(Shelf.SONGS, l = library(merge = false)).size)
        assertEquals("Capitals do not split an artist", listOf("David Bowie 5", "The Cure 1", "Émilie Simon 1"), rows(Shelf.ARTISTS))
    }

    @Test fun `every play can be sorted both ways`() {
        assertEquals("Ashes to Ashes", plays().first())
        assertEquals("\"Heroes\"", plays(down = false).first())
        assertEquals(listOf("Ashes to Ashes", "Fleur de saison", "\"Heroes\"", "\"Heroes\"", "\"Heroes\"", "\"Heroes\" - Live", "Lovesong"), plays(sort = Sort.TITLE, down = false))
        assertEquals("Lovesong", plays(sort = Sort.TITLE).first())
        assertEquals("The is skipped", listOf("Lovesong", "Fleur de saison"), plays(sort = Sort.ARTIST, down = false).filter { it.startsWith("Love") || it.startsWith("Fleur") })
        // Unknown values stay at the end in both directions.
        assertEquals(setOf("Fleur de saison", "\"Heroes\" - Live"), plays(sort = Sort.LENGTH).takeLast(2).toSet())
        assertEquals(setOf("Fleur de saison", "\"Heroes\" - Live"), plays(sort = Sort.LENGTH, down = false).takeLast(2).toSet())
        assertEquals("\"Heroes\"", plays(sort = Sort.LENGTH).first())
        assertEquals("Lovesong", plays(sort = Sort.LENGTH, down = false).first())
        for (sort in Sort.forPlays) for (down in listOf(true, false)) assertEquals(7, plays(sort = sort, down = down).size)
    }

    @Test fun `plays sort by several fields, each deciding where the ones before it tie`() {
        fun sorted(vararg by: By, filter: Filter = Filter()) = lib.plays(filter, Order(by.toList()), today).map { "${lib.song(it).name} ${lib.total(it)}" }
        val heroes = "\"Heroes\" 3"
        assertEquals("The most played song first, then the rest by name", listOf(heroes, heroes, heroes, "Ashes to Ashes 1", "Fleur de saison 1", "\"Heroes\" - Live 1", "Lovesong 1"), sorted(By(Sort.TOTAL), By(Sort.TITLE)))
        assertEquals(listOf("Lovesong 1", "\"Heroes\" - Live 1", "Fleur de saison 1", "Ashes to Ashes 1", heroes, heroes, heroes), sorted(By(Sort.TOTAL, false), By(Sort.TITLE, true)))
        assertEquals("The Cure goes under C", listOf("Lovesong 1", heroes, heroes, heroes, "\"Heroes\" - Live 1", "Ashes to Ashes 1", "Fleur de saison 1"), sorted(By(Sort.ARTIST), By(Sort.TOTAL), By(Sort.TITLE, true)))
        assertEquals("Totals cover all time, whatever the filter", listOf(heroes, heroes, "Fleur de saison 1"), sorted(By(Sort.TOTAL), By(Sort.TITLE), filter = Filter(period = Period.Past(60))).let { it.take(2) + it[3] })
        // An unknown length comes last both ways, and the next field still sorts those.
        assertEquals(listOf("Fleur de saison 1", "\"Heroes\" - Live 1"), sorted(By(Sort.LENGTH), By(Sort.TITLE)).takeLast(2))
        assertEquals(listOf("\"Heroes\" - Live 1", "Fleur de saison 1"), sorted(By(Sort.LENGTH, false), By(Sort.TITLE, true)).takeLast(2))
    }

    @Test fun `plays on one day tie when another field follows the date`() {
        val times = listOf("2026-12-26T08:00:00", "2026-12-26T12:00:00", "2026-12-26T23:50:00", "2026-12-27T00:10:00", "2026-12-27T09:00:00")
        val order = listOf(4, 6, 1, 4, 6) // Lovesong, Ashes to Ashes, "Heroes"
        val l = Library(artists, songs, albums, Plays(LongArray(5) { it.toLong() }, LongArray(5) { at(times[it]) }, IntArray(5) { order[it] }, IntArray(5) { -1 }, IntArray(5) { -1 }), true, zone)
        assertEquals(listOf("Ashes to Ashes", "Lovesong", "Ashes to Ashes", "\"Heroes\"", "Lovesong"), l.plays(Filter(), Order(listOf(By(Sort.DATE), By(Sort.TITLE))), today).map { l.song(it).name })
        assertEquals("Alone, the date still goes by the second", listOf(4, 3, 2, 1, 0), l.plays(Filter(), Order(Sort.DATE), today).toList())
        assertEquals(listOf(0, 1, 2, 3, 4), l.plays(Filter(), Order(Sort.DATE, false), today).toList())
        assertEquals("Songs played equally often are not mixed", listOf(4, 1, 3, 0, 2), l.plays(Filter(), Order(Sort.TOTAL), today).toList())
        assertEquals("Unless the date is asked for", listOf(4, 3, 1, 0, 2), l.plays(Filter(), Order(listOf(By(Sort.TOTAL), By(Sort.DATE))), today).toList())
        val rows = l.rows(Shelf.SONGS, Filter(), Order(listOf(By(Sort.LAST), By(Sort.NAME, true))), today).map { it.entry.name }
        assertEquals("Two songs were last played today", listOf("Lovesong", "Ashes to Ashes", "\"Heroes\""), rows)
    }

    @Test fun `songs, artists and albums sort by several fields`() {
        fun names(shelf: Shelf, vararg by: By) = lib.rows(shelf, Filter(), Order(by.toList()), today).map { it.entry.name }
        assertEquals(listOf("Lovesong", "\"Heroes\"", "Ashes to Ashes", "\"Heroes\" - Live", "Fleur de saison"), names(Shelf.SONGS, By(Sort.ARTIST), By(Sort.PLAYS), By(Sort.NAME)))
        assertEquals(listOf("Fleur de saison", "\"Heroes\" - Live", "Ashes to Ashes", "\"Heroes\"", "Lovesong"), names(Shelf.SONGS, By(Sort.ARTIST, true), By(Sort.PLAYS, false), By(Sort.NAME, true)))
        assertEquals("The rest have no length", listOf("\"Heroes\" - Live", "Fleur de saison"), names(Shelf.SONGS, By(Sort.LENGTH), By(Sort.ARTIST)).takeLast(2))
        for (shelf in Shelf.entries) assertEquals(lib.rows(shelf, Filter(), Order(Sort.PLAYS), today).size, names(shelf, *Sort.forShelf(shelf).map { By(it) }.toTypedArray()).size)
    }

    @Test fun `search looks at songs, artists and albums`() {
        assertEquals(1, plays("emilie").size)
        assertEquals(1, plays("disint cure").size)
        assertEquals(4, plays("heroes bowie").size)
        assertEquals(0, plays("heroes cure").size)
        assertEquals(listOf("David Bowie 5"), rows(Shelf.ARTISTS, "glam"))
        assertEquals("Words choose lines without changing counts", listOf("\"Heroes\" 3", "\"Heroes\" - Live 1"), rows(Shelf.SONGS, "heroes"))
    }

    @Test fun `periods follow local days and genres follow artists`() {
        assertEquals(listOf("Ashes to Ashes"), plays(period = Period.Past(1)))
        assertEquals(3, plays(period = Period.Past(7)).size)
        assertEquals(listOf("Lovesong"), plays(period = Period.Year(2020)))
        assertEquals(1, plays(period = Period.Between("2026-12-26", "2026-12-26")).size)
        assertEquals(5, plays(genre = "art rock").size)
        assertEquals(0, plays(genre = "no such genre").size)
        assertEquals(listOf("art rock 5", "glam rock 5", "post-punk 1"), rows(Shelf.GENRES))
        assertEquals(listOf("glam rock 5"), rows(Shelf.GENRES, genre = "glam rock"))
        assertEquals(listOf("David Bowie 4", "Émilie Simon 1"), rows(Shelf.ARTISTS, period = Period.Past(60)))
    }

    @Test fun `listening time uses what was heard, then the song's length, then says it does not know`() {
        val bowie = lib.artists.first { it.name == "David Bowie" }
        val row = lib.row(bowie)!!
        assertEquals(371_000L * 2 + 300_000 + 260_000, row.listenedMs)
        assertEquals(1, row.unknown)
        assertEquals(3, row.songs)
        assertEquals(listOf("\"Heroes\"", "Ashes to Ashes", "\"Heroes\" - Live"), lib.within(bowie, Shelf.SONGS).map { it.entry.name })
        assertEquals(5, lib.playsOf(bowie).size)
    }

    @Test fun `every shelf sorts every way it offers`() {
        for (shelf in Shelf.entries) for (sort in Sort.forShelf(shelf)) for (down in listOf(true, false)) assertTrue("$shelf $sort", rows(shelf, sort = sort, down = down).isNotEmpty())
        assertEquals("Lovesong 1", rows(Shelf.SONGS, sort = Sort.LAST, down = false).first())
        assertEquals("\"Heroes\" 3", rows(Shelf.SONGS, sort = Sort.FIRST).first())
    }

    @Test fun `summaries add up`() {
        val all = lib.summary(Period.All, today)
        assertEquals(7, all.plays)
        assertEquals(7, all.buckets.sumOf { it.plays })
        assertEquals(Step.YEAR, all.step)
        assertEquals(listOf(1, 1, 0, 0, 0, 0, 0, 5), all.buckets.map { it.plays })
        assertEquals(LocalDate.of(2019, 3, 1), all.buckets.first().from)
        val week = lib.summary(Period.Past(7), today)
        assertEquals(listOf(0, 0, 0, 0, 1, 1, 1), week.buckets.map { it.plays })
        assertEquals(1, week.hours[0])
        assertEquals(1, week.hours[21])
        assertEquals("Friday, Saturday and Sunday", listOf(0, 0, 0, 0, 1, 1, 1), week.weekdays.toList())
        assertEquals("Only Émilie Simon is new", 1, week.newArtists)
        assertEquals(12, lib.summary(Period.Past(365), today).buckets.last().from.monthValue)
        assertEquals(0, lib.summary(Period.Year(2010), today).plays)
        assertEquals(3, lib.summary(Period.All, today, lib.songs.first { it.name == "\"Heroes\"" }).plays)
        val none = Library(emptyList(), emptyList(), emptyList(), Plays.NONE, true, zone)
        assertEquals(0, none.summary(Period.All, today).plays)
        assertTrue(none.rows(Shelf.SONGS, Filter("a"), Order(Sort.PLAYS, true), today).isEmpty())
        assertNull(none.years)
    }

    @Test fun `entries are found again after a reload`() {
        for (shelf in Shelf.entries) for (e in lib.entries(shelf)) assertEquals(e.name, library().find(shelf, e.key)!!.name)
    }

    /** A heavy listener's twenty years. The limits are loose: they catch work that grows out of hand, not a slow machine. */
    @Test fun `a very large history stays quick`() {
        val random = Random(7)
        val n = 400_000
        val manyArtists = List(8_000) { Artist(it + 1, "Artist ${random.nextInt(100_000)} $it", listOf("rock", "jazz", "pop", "ambient").shuffled(random).take(2)) }
        val manySongs = List(60_000) { Song(it + 1, 1 + random.nextInt(8_000), "Song ${random.nextInt(30_000)}${if (it % 9 == 0) " - 2011 Remaster" else ""}", 180_000 + random.nextInt(90_000)) }
        val manyAlbums = List(15_000) { Album(it + 1, 1 + random.nextInt(8_000), "Album ${random.nextInt(9_000)}") }
        val times = LongArray(n) { 1_150_000_000L + it * 1_600L }
        fun <T> timed(what: String, limit: Long, work: () -> T): T { val from = System.nanoTime(); return work().also { val ms = (System.nanoTime() - from) / 1_000_000; println("$what: $ms ms"); assertTrue("$what took $ms ms", ms < limit) } }
        val big = timed("Build", 8_000) { Library(manyArtists, manySongs, manyAlbums, Plays(LongArray(n) { it.toLong() }, times, IntArray(n) { 1 + random.nextInt(60_000) }, IntArray(n) { if (it % 5 == 0) -1 else 1 + random.nextInt(15_000) }, IntArray(n) { -1 }), true, zone) }
        timed("First search", 8_000) { big.plays(Filter("song 12"), Order(Sort.DATE, true), today) }
        timed("Next search", 2_000) { big.plays(Filter("song 123"), Order(Sort.DATE, true), today) }
        timed("First sort by artist", 5_000) { big.plays(Filter(), Order(Sort.ARTIST, false), today) }
        timed("Next sort by artist", 2_000) { assertEquals(n, big.plays(Filter(), Order(Sort.ARTIST, true), today).size) }
        timed("Sort by four fields", 5_000) { assertEquals(n, big.plays(Filter(), Order(listOf(By(Sort.ARTIST), By(Sort.TOTAL), By(Sort.TITLE), By(Sort.DATE))), today).size) }
        timed("Songs by three fields", 5_000) { big.rows(Shelf.SONGS, Filter(), Order(listOf(By(Sort.GENRE), By(Sort.PLAYS), By(Sort.NAME))), today) }
        timed("Songs", 5_000) { big.rows(Shelf.SONGS, Filter("9"), Order(Sort.PLAYS, true), today) }
        timed("Summary", 2_000) { assertEquals(n, big.summary(Period.All, today).plays) }
        timed("One artist", 1_000) { big.within(big.artists[0], Shelf.SONGS) }
    }
}
