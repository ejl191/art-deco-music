package com.ejl191.music

import com.ejl191.music.core.*
import com.ejl191.music.core.Period
import com.ejl191.music.ui.Screen
import java.time.LocalDate
import java.time.ZoneId
import kotlin.random.Random

/** A made-up listener's six years, the same on every run. */
object Fixtures {
    val today: LocalDate = LocalDate.of(2026, 12, 26)
    private val zone: ZoneId = ZoneId.systemDefault()

    private class Sample(val artist: String, val genres: List<String>, val weight: Int, val album: String, vararg val songs: Pair<String, Int>)
    private val samples = listOf(
        Sample("Khruangbin", listOf("psychedelic rock", "funk", "dub"), 14, "Con Todo El Mundo", "Maria También" to 190, "August 10" to 252, "Evan Finds the Third Room" to 230, "Friday Morning" to 408),
        Sample("Nina Simone", listOf("jazz", "soul", "blues"), 9, "I Put a Spell on You", "Feeling Good" to 174, "I Put a Spell on You" to 156, "Ne me quitte pas" to 215),
        Sample("David Bowie", listOf("art rock", "glam rock"), 12, "\"Heroes\" (2017 Remaster)", "\"Heroes\" - 2017 Remaster" to 371, "\"Heroes\"" to 370, "Sons of the Silent Age - 2017 Remaster" to 196, "\"Heroes\" - Live" to 0),
        Sample("Radiohead", listOf("alternative rock", "art rock"), 11, "In Rainbows", "Weird Fishes/Arpeggi" to 318, "Reckoner" to 290, "Nude" to 255, "15 Step" to 237),
        Sample("Björk", listOf("electronic", "art pop"), 6, "Homogenic", "Jóga" to 305, "Hunter" to 255, "Bachelorette" to 312),
        Sample("The Cure", listOf("post-punk", "new wave"), 7, "Disintegration", "Lovesong" to 209, "Pictures of You" to 448, "Plainsong" to 316),
        Sample("Tyler, The Creator", listOf("hip hop", "neo soul"), 8, "IGOR", "EARFQUAKE" to 190, "NEW MAGIC WAND" to 195, "ARE WE STILL FRIENDS?" to 265),
        Sample("Miles Davis", listOf("jazz", "modal jazz"), 5, "Kind of Blue", "So What" to 562, "Blue in Green" to 337, "All Blues" to 693),
        Sample("Sigur Rós", listOf("post-rock", "ambient"), 3, "Ágætis byrjun", "Svefn-g-englar" to 604, "Starálfur" to 406),
        Sample("Phoebe Bridgers", listOf("indie rock", "indie folk"), 5, "Punisher", "Kyoto" to 184, "Garden Song" to 219, "I Know the End" to 344),
        Sample("Local Band From Down the Street", emptyList(), 1, "Demo Tape", "A Song With a Remarkably Long Title That Will Not Fit on One Line" to 0),
    )

    val loaded: Loaded by lazy {
        val random = Random(4)
        val artists = samples.mapIndexed { i, s -> Artist(i + 1, s.artist, s.genres) }
        val albums = samples.mapIndexed { i, s -> Album(i + 1, i + 1, s.album) }
        val songs = samples.flatMapIndexed { i, s -> s.songs.map { Triple(i + 1, it.first, it.second * 1000) } }.mapIndexed { i, (a, t, ms) -> Song(i + 1, a, t, ms) }
        val byArtist = songs.groupBy { it.artist }
        val draw = samples.flatMapIndexed { i, s -> List(s.weight) { i + 1 } }
        val times = ArrayList<Long>()
        val from = today.minusYears(6).plusDays(40)
        for (day in 0..java.time.temporal.ChronoUnit.DAYS.between(from, today)) {
            val date = from.plusDays(day)
            val sessions = if (date.dayOfWeek.value >= 5) 7 else 4
            repeat(random.nextInt(sessions + 1)) {
                val hour = listOf(7, 8, 8, 9, 12, 17, 18, 18, 20, 21, 21, 22).random(random)
                times += date.atTime(hour, random.nextInt(60)).atZone(zone).toEpochSecond()
            }
        }
        // The last evening is fixed, so that pictures of the newest plays do not depend on chance.
        val last = listOf("Maria También", "\"Heroes\" - 2017 Remaster", "EARFQUAKE", "Jóga", "Feeling Good", "So What").mapIndexed { i, t -> today.minusDays(i / 4L).atTime(21, 40 - i * 5).atZone(zone).toEpochSecond() to songs.first { it.title == t } }
        val all = (times.filter { it < last.last().first - 40_000 }.map { it to byArtist.getValue(draw.random(random)).random(random) } + last).sortedBy { it.first }
        Loaded(artists, songs, albums, Plays(LongArray(all.size) { it + 1L }, LongArray(all.size) { all[it].first }, IntArray(all.size) { all[it].second.id }, IntArray(all.size) { all[it].second.run { if (lengthMs == 0) -1 else artist } }, IntArray(all.size) { if (it >= all.size - 4) 185_000 else -1 }))
    }
    val library: Library by lazy { loaded.run { Library(artists, songs, albums, plays, true) } }

    private val similar = listOf(
        Similar("1", "Better Oblivion Community Center"), Similar("2", "Soccer Mommy"), Similar("3", "Lucy Dacus"), Similar("4", "Big Thief", "US indie rock band"), Similar("5", "Radiohead"), Similar("6", "Bjork"),
        Similar("7", "Japanese Breakfast", "US musician Michelle Zauner"), Similar("8", "Mitski"), Similar("9", "Angel Olsen"), Similar("10", "Sigur Rós"), Similar("11", "Alvvays"), Similar("12", "Weyes Blood"), Similar("13", "Snail Mail"), Similar("14", "Julien Baker"),
    )

    /** Made-up words, not from any song. */
    val words = Lyrics((1..5).joinToString("\n\n") { "Verse $it opens like a door\nOn a lamp and a polished floor\nThe band is tuning, the hour is late\nAnd every coat has a velvet weight" })
    /** A made-up cover. */
    val picture: android.graphics.Bitmap by lazy {
        android.graphics.Bitmap.createBitmap(500, 500, android.graphics.Bitmap.Config.ARGB_8888).apply {
            val c = android.graphics.Canvas(this)
            c.drawColor(0xFF2A6F6B.toInt())
            val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            for (i in 6 downTo 1) { p.color = if (i % 2 == 0) 0xFFE8B45A.toInt() else 0xFFC4502F.toInt(); c.drawCircle(250f, 330f, i * 34f, p) }
            p.color = 0xFF14302E.toInt(); c.drawRect(0f, 330f, 500f, 500f, p)
        }
    }

    /** Works out what each screen shows, as the view model does. */
    fun screen(place: Place, base: Screen = Screen(Settings(), place, today), l: Library = library): Screen {
        val detail = place.pages.lastOrNull { it is Page.Detail } as Page.Detail?
        val entry = detail?.let { l.find(it.shelf, it.key) }
        fun list(tab: Tab) = place.shelf(tab)!!.let { ShelfList(l, it, place.view(tab), place.order(it), l.rows(it, place.view(tab).filter, place.order(it), today)) }
        val near = place.pages.lastOrNull { it is Page.Similar } as Page.Similar?
        return base.copy(
            alike = near?.let { Alike(it, Explorer.match(similar.filter { a -> a.name != it.name }, l, emptyMap(), today)) },
            exportForm = base.exportForm ?: ExportForm(), place = place, today = today, library = l, plays = PlaysList(l, place.plays, place.order, l.plays(place.plays.filter, place.order, today)),
            artists = list(Tab.ARTISTS), shelf = list(Tab.LIBRARY),
            trends = Trends(l, place.trends, l.summary(place.trends, today), Shelf.entries.associateWith { l.rows(it, Filter(period = place.trends), Order(Sort.PLAYS), today).take(5) }),
            about = entry?.let {
                About(l, l.row(it)!!, l.summary(Period.All, today, it), if (it.shelf == Shelf.SONGS) l.versions(it) else emptyList(), if (it.shelf != Shelf.SONGS) l.within(it, Shelf.SONGS) else emptyList(), if (it.shelf == Shelf.ARTISTS || it.shelf == Shelf.SONGS) l.within(it, Shelf.ALBUMS) else emptyList(), if (it.shelf == Shelf.GENRES) l.within(it, Shelf.ARTISTS) else emptyList(), l.playsOf(it))
            },
        )
    }

    const val HEAD = "uts,utc_time,artist,artist_mbid,album,album_mbid,track,track_mbid\r\n"
    /** A line as the export site writes it. */
    fun line(time: Long, artist: String, title: String, album: String = "", artistId: String = "", titleId: String = "") =
        listOf("$time", "14 Nov 2023, 22:13", artist, artistId, album, "", title, titleId).joinToString(",", postfix = "\r\n") { "\"${it.replace("\"", "\"\"")}\"" }
}
