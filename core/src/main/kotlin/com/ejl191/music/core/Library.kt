package com.ejl191.music.core

import kotlinx.serialization.Serializable
import java.text.Collator
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToLong

enum class Shelf(val label: String) { SONGS("Songs"), ARTISTS("Artists"), ALBUMS("Albums"), GENRES("Genres") }

/** How a list can be ordered. [down] is the direction that makes sense first. */
enum class Sort(val label: String, val down: Boolean, val up: String, val falling: String) {
    PLAYS("Plays", true, "Fewest first", "Most first"),
    DATE("Date played", true, "Oldest first", "Newest first"),
    /** For one play: how often its song was played, over all time. */
    TOTAL("Total plays", true, "Fewest first", "Most first"),
    NAME("Name", false, "A to Z", "Z to A"),
    TITLE("Song", false, "A to Z", "Z to A"),
    ARTIST("Artist", false, "A to Z", "Z to A"),
    ALBUM("Album", false, "A to Z", "Z to A"),
    GENRE("Genre", false, "A to Z", "Z to A"),
    LAST("Last played", true, "Longest ago first", "Latest first"),
    FIRST("First played", false, "Earliest first", "Latest first"),
    LISTENED("Listening time", true, "Least first", "Most first"),
    LENGTH("Song length", true, "Shortest first", "Longest first"),
    SONGS("Number of songs", true, "Fewest first", "Most first");

    companion object {
        val forPlays = listOf(DATE, TOTAL, TITLE, ARTIST, ALBUM, GENRE, LENGTH)
        fun forShelf(shelf: Shelf) = when (shelf) {
            Shelf.SONGS -> listOf(PLAYS, NAME, ARTIST, ALBUM, GENRE, LAST, FIRST, LISTENED, LENGTH)
            Shelf.ARTISTS -> listOf(PLAYS, NAME, GENRE, LAST, FIRST, LISTENED, SONGS)
            Shelf.ALBUMS -> listOf(PLAYS, NAME, ARTIST, GENRE, LAST, FIRST, LISTENED, SONGS)
            Shelf.GENRES -> listOf(PLAYS, NAME, LAST, FIRST, LISTENED, SONGS)
        }
    }
}

/** One field to sort by. */
@Serializable
data class By(val sort: Sort, val down: Boolean = sort.down)

/** How a list is sorted: by the first field, then, where that ties, by the next. */
@Serializable
data class Order(val by: List<By>) {
    constructor(sort: Sort, down: Boolean = sort.down) : this(listOf(By(sort, down)))
    init { require(by.isNotEmpty()) }
    val first get() = by[0]
}

/** What to show: words to search for, a stretch of time and a genre. */
data class Filter(val text: String = "", val period: Period = Period.All, val genre: String? = null)

/** A song, artist, album or genre with its versions counted together. [key] stays the same when the library is loaded again. */
class Entry(
    val shelf: Shelf, val index: Int, val key: String, val name: String, val artist: String? = null, /** Index of the artist's own entry. */ val artistIndex: Int = -1,
    val genres: List<String> = emptyList(), val lengthMs: Int = 0, /** For a song, the album it was played from most. */ val album: String? = null,
)

/** An [entry] with its numbers for the time looked at. */
class Row(val entry: Entry, val plays: Int, val first: Long, val last: Long, val listenedMs: Long, /** Plays whose length nobody knows. */ val unknown: Int, val songs: Int)

class Bucket(val from: LocalDate, /** Last day, included. */ val to: LocalDate, val plays: Int)
enum class Step { DAY, WEEK, MONTH, YEAR }

class Summary(
    val plays: Int, val songs: Int, val artists: Int, val albums: Int, val listenedMs: Long, val unknown: Int, /** Artists never played before this time. */ val newArtists: Int,
    /** From the first day looked at, or the first play if later, to the last. */ val days: Int, val step: Step, val buckets: List<Bucket>, val hours: IntArray, /** Monday first. */ val weekdays: IntArray,
)

/** Everything played, ready to search, sort and count. Never changes: a new one is made when plays are added. Building takes a moment, so do it in the background. */
class Library(artists: List<Artist>, songs: List<Song>, albums: List<Album>, val plays: Plays, val merge: Boolean, private val zone: ZoneId = ZoneId.systemDefault()) {
    val artists: List<Entry>
    val songs: List<Entry>
    val albums: List<Entry>
    val genres: List<Entry>

    // For each play, which entries it belongs to.
    private val songOf: IntArray
    private val albumOf: IntArray
    private val artistOfSong: IntArray
    private val genresOfArtist: Array<IntArray>
    private val length: IntArray
    /** The titles that were counted together, by song. */
    private val versions: Array<MutableList<Pair<String, Int>>>

    init {
        val order = plays.size
        val songSlot = Slots(songs.maxOfOrNull { it.id } ?: 0)
        val albumSlot = Slots(albums.maxOfOrNull { it.id } ?: 0)
        val artistSlot = Slots(artists.maxOfOrNull { it.id } ?: 0)
        val perSong = IntArray(songSlot.of.size)
        val perAlbum = IntArray(albumSlot.of.size)
        for (i in 0 until order) { perSong[plays.song[i]]++; plays.album[i].let { if (it >= 0) perAlbum[it]++ } }

        val artistKeys = arrayOfNulls<String>(artistSlot.of.size)
        val perArtist = IntArray(artistSlot.of.size)
        songs.forEach { perArtist[it.artist] += perSong[it.id] }
        for (a in albums) if (perAlbum[a.id] > 0 && perArtist[a.artist] == 0) perArtist[a.artist] = 1 // Credited with an album but no songs.
        for (a in artists) if (perArtist[a.id] > 0) { artistKeys[a.id] = Titles.key(a.name, false); artistSlot.put(a.id, artistKeys[a.id]!!) }
        // Among spellings that differ only in capitals, the most played one is shown.
        val artistBest = artistSlot.best(artists.map { it.id }, perArtist)
        val artistById = artists.associateBy { it.id }
        val genreNames = LinkedHashMap<String, Int>()
        val artistGenres = Array(artistSlot.count) { emptyList<String>() }
        for (a in artists) artistSlot.of[a.id].let { if (it >= 0 && a.genres.isNotEmpty()) artistGenres[it] = a.genres }
        genresOfArtist = Array(artistSlot.count) { slot -> artistGenres[slot].map { g -> genreNames.getOrPut(g) { genreNames.size } }.toIntArray() }
        this.artists = List(artistSlot.count) { Entry(Shelf.ARTISTS, it, artistSlot.keys[it], artistById.getValue(artistBest[it]).name, genres = artistGenres[it]) }
        genres = genreNames.entries.map { (name, at) -> Entry(Shelf.GENRES, at, name, name) }

        for (a in albums) if (perAlbum[a.id] > 0) albumSlot.put(a.id, "${artistKeys[a.artist]}\n${Titles.key(a.title, merge)}")
        val albumBest = albumSlot.best(albums.map { it.id }, perAlbum)
        val albumById = albums.associateBy { it.id }
        this.albums = List(albumSlot.count) { slot ->
            val a = albumById.getValue(albumBest[slot])
            val artist = this.artists[artistSlot.of[a.artist]]
            Entry(Shelf.ALBUMS, slot, albumSlot.keys[slot], if (merge) Titles.clean(a.title) else a.title, artist.name, artist.index, artist.genres)
        }

        for (s in songs) if (perSong[s.id] > 0) songSlot.put(s.id, "${artistKeys[s.artist]}\n${Titles.key(s.title, merge)}")
        songOf = IntArray(order) { songSlot.of[plays.song[it]] }
        albumOf = IntArray(order) { plays.album[it].let { a -> if (a < 0) -1 else albumSlot.of[a] } }
        val songBest = songSlot.best(songs.map { it.id }, perSong)
        val songById = songs.associateBy { it.id }
        length = IntArray(songSlot.count)
        versions = Array(songSlot.count) { ArrayList(1) }
        for (s in songs) if (perSong[s.id] > 0) {
            val slot = songSlot.of[s.id]
            versions[slot].add(s.title to perSong[s.id])
            if (length[slot] == 0 || s.id == songBest[slot] && s.lengthMs > 0) length[slot] = s.lengthMs
        }
        artistOfSong = IntArray(songSlot.count) { artistSlot.of[songById.getValue(songBest[it]).artist] }
        val mainAlbum = mainAlbums(songSlot.count)
        this.songs = List(songSlot.count) { slot ->
            val s = songById.getValue(songBest[slot])
            val artist = this.artists[artistOfSong[slot]]
            Entry(Shelf.SONGS, slot, songSlot.keys[slot], if (merge) Titles.clean(s.title) else s.title, artist.name, artist.index, artist.genres, length[slot], mainAlbum[slot].takeIf { it >= 0 }?.let { this.albums[it].name })
        }
    }

    /** Gives every distinct key a number, counting from 0. */
    private class Slots(most: Int) {
        val of = IntArray(most + 1) { -1 }
        val keys = ArrayList<String>()
        private val known = HashMap<String, Int>()
        val count get() = keys.size
        fun put(id: Int, key: String) { of[id] = known.getOrPut(key) { keys += key; keys.size - 1 } }
        /** The most played ID in each slot. */
        fun best(ids: List<Int>, plays: IntArray): IntArray {
            val best = IntArray(count) { -1 }
            for (id in ids) of[id].let { s -> if (s >= 0 && (best[s] < 0 || plays[id] > plays[best[s]])) best[s] = id }
            return best
        }
    }

    private fun mainAlbums(songs: Int): IntArray {
        val pairs = LongArray(plays.size) { songOf[it].toLong() shl 32 or (albumOf[it].toLong() and 0xFFFFFFFF) }.apply { sort() }
        val best = IntArray(songs) { -1 }
        val most = IntArray(songs)
        var i = 0
        while (i < pairs.size) {
            var end = i
            while (end < pairs.size && pairs[end] == pairs[i]) end++
            val song = (pairs[i] ushr 32).toInt()
            val album = pairs[i].toInt()
            if (album >= 0 && end - i > most[song]) { best[song] = album; most[song] = end - i }
            i = end
        }
        return best
    }

    // One play

    fun song(play: Int): Entry = songs[songOf[play]]
    fun album(play: Int): Entry? = albumOf[play].let { if (it < 0) null else albums[it] }
    fun time(play: Int): Long = plays.time[play]
    /** How often the song of a play was played, over all time. */
    fun total(play: Int): Int = totals[songOf[play]]
    private val totals by lazy { IntArray(this.songs.size).also { for (s in songOf) it[s]++ } }
    /** The local day of each play, counted from the first one's. */
    private val days by lazy {
        val clock = LocalClock(zone)
        fun day(p: Int) = Math.floorDiv(clock.local(plays.time[p]), 86_400L)
        val first = if (plays.size == 0) 0 else day(0)
        IntArray(plays.size) { (day(it) - first).toInt().coerceAtLeast(0) }
    }
    /** The first and last year with a play. */
    val years: IntRange? by lazy { if (plays.size == 0) null else day(plays.time[0]).year..day(plays.time[plays.size - 1]).year }
    private fun day(time: Long) = java.time.Instant.ofEpochSecond(time).atZone(zone).toLocalDate()

    fun entries(shelf: Shelf) = when (shelf) { Shelf.SONGS -> songs; Shelf.ARTISTS -> artists; Shelf.ALBUMS -> albums; Shelf.GENRES -> genres }
    private val byKey = Shelf.entries.associateWith { shelf -> lazy { entries(shelf).associateBy { it.key } } }
    fun find(shelf: Shelf, key: String): Entry? = byKey.getValue(shelf).value[key]
    /** Titles counted as this song with their plays, most played first. */
    fun versions(song: Entry): List<Pair<String, Int>> = versions[song.index].groupBy({ it.first }, { it.second }).map { it.key to it.value.sum() }.sortedByDescending { it.second }

    // Searching and sorting

    private val songText by lazy { this.songs.map { Titles.searchable(it.name, it.artist) } }
    private val albumText by lazy { this.albums.map { Titles.searchable(it.name) } }

    /** What a search of each list looks through: whatever a line shows. */
    private val lineText = Shelf.entries.associateWith { shelf ->
        lazy { entries(shelf).map { Titles.searchable(it.name, it.artist, it.album, *(if (shelf == Shelf.ARTISTS) it.genres.toTypedArray() else emptyArray())) } }
    }

    private class Ranks(val of: IntArray)
    /** Places names in the order a person would expect, accents and all. */
    private fun rank(entries: List<Entry>, name: (Entry) -> String?): Ranks {
        val collator = Collator.getInstance(Locale.getDefault()).apply { strength = Collator.SECONDARY }
        val names = entries.map(name)
        val distinct = names.filterNotNull().distinct().map { it to collator.getCollationKey(Titles.sortable(it)) }.sortedWith(compareBy { it.second })
        val at = HashMap<String, Int>(distinct.size * 2)
        distinct.forEachIndexed { i, (n, k) -> at[n] = if (i > 0 && k.compareTo(distinct[i - 1].second) == 0) at.getValue(distinct[i - 1].first) else i }
        return Ranks(IntArray(names.size) { names[it]?.let(at::getValue) ?: MISSING })
    }
    private val byTitle by lazy { rank(this.songs) { it.name } }
    private val byArtist by lazy { rank(this.artists) { it.name } }
    private val byAlbum by lazy { rank(this.albums) { it.name } }
    private val byGenre by lazy { rank(this.artists) { it.genres.firstOrNull() } }

    /** Which plays fall in a period: the first, and the one after the last. */
    private fun span(period: Period, today: LocalDate): IntRange {
        val (from, to) = period.seconds(today, zone)
        return at(from) until at(to)
    }
    /** The first play at or after [time]. */
    private fun at(time: Long): Int { var low = 0; var high = plays.size; while (low < high) { val mid = (low + high) ushr 1; if (plays.time[mid] < time) low = mid + 1 else high = mid }; return low }

    private fun inGenre(genre: String?): BooleanArray? {
        val wanted = genres.firstOrNull { it.name == genre }?.index ?: return if (genre == null) null else BooleanArray(artists.size)
        return BooleanArray(artists.size) { wanted in genresOfArtist[it] }
    }

    /**
     * Positions of the plays that match, in order. Every word must be in the song, artist or album. Plays without a value to sort
     * by come last, and where every field ties the newest comes first. After total plays, songs played equally often are kept apart.
     */
    fun plays(filter: Filter, order: Order, today: LocalDate): IntArray {
        val span = span(filter.period, today)
        val genre = inGenre(filter.genre)
        val words = Titles.words(filter.text)
        val inSong = words.map { w -> BooleanArray(songs.size) { w in songText[it] } }
        val inAlbum = words.map { w -> BooleanArray(albums.size) { w in albumText[it] } }
        var found = IntArray(span.count())
        var n = 0
        for (p in span.reversed()) {
            val s = songOf[p]
            if (genre != null && !genre[artistOfSong[s]]) continue
            if (words.indices.any { !inSong[it][s] && !(albumOf[p] >= 0 && inAlbum[it][albumOf[p]]) }) continue
            found[n++] = p
        }
        val ranks = order.by.mapIndexed { i, by -> rank(by.sort, more = i < order.by.lastIndex) to by.down }.toMutableList()
        if (order.by.last().sort == Sort.TOTAL) { ranks += rank(Sort.TITLE, true) to false; ranks += { p: Int -> songOf[p] } to false }
        // Sorts by the last field first. Each sort keeps the order it finds where its own field ties.
        val keys = LongArray(n)
        for ((rank, down) in ranks.reversed()) {
            for (at in 0 until n) {
                val r = rank(found[at])
                keys[at] = (if (r == MISSING) MISSING else if (down) MISSING - 1 - r else r).toLong() shl 32 or at.toLong()
            }
            java.util.Arrays.sort(keys)
            val before = found
            found = IntArray(n) { before[keys[it].toInt()] }
        }
        return found.copyOf(n)
    }

    /**
     * What each play is sorted by. With [more] fields to follow, values that look the same in the list tie, such as two times on
     * one day. Otherwise no two plays would ever tie, and the next field would do nothing.
     */
    private fun rank(sort: Sort, more: Boolean): (Int) -> Int = when (sort) {
        Sort.TITLE, Sort.NAME -> { p -> byTitle.of[songOf[p]] }
        Sort.ARTIST -> { p -> byArtist.of[artistOfSong[songOf[p]]] }
        Sort.ALBUM -> { p -> albumOf[p].let { if (it < 0) MISSING else byAlbum.of[it] } }
        Sort.GENRE -> { p -> byGenre.of[artistOfSong[songOf[p]]] }
        Sort.LENGTH -> { p -> length[songOf[p]].let { if (it == 0) MISSING else if (more) seconds(it).toInt() else it } }
        Sort.TOTAL, Sort.PLAYS -> { p -> totals[songOf[p]] }
        else -> if (more) { p -> days[p] } else { p -> p }
    }
    private fun seconds(ms: Int) = (ms / 1000.0).roundToLong()

    /** One line per song, artist, album or genre. Numbers cover the filter's time and genre. The words only choose which lines to show. */
    fun rows(shelf: Shelf, filter: Filter, order: Order, today: LocalDate): List<Row> {
        val words = Titles.words(filter.text)
        val all = tally(shelf, span(filter.period, today), inGenre(filter.genre)).filter { r ->
            // Within one genre, the list of genres still shows only that one.
            if (shelf == Shelf.GENRES && filter.genre != null && r.entry.name != filter.genre) return@filter false
            words.isEmpty() || lineText.getValue(shelf).value[r.entry.index].let { text -> words.all { it in text } }
        }
        val names = when (shelf) { Shelf.SONGS -> byTitle; Shelf.ARTISTS -> byArtist; Shelf.ALBUMS -> byAlbum; Shelf.GENRES -> rank(genres) { it.name } }
        val albumNames = if (order.by.any { it.sort == Sort.ALBUM }) rank(songs) { it.album } else null
        val missing = MISSING.toLong()
        /** As for plays, values that look the same tie when there are [more] fields to follow. */
        fun value(r: Row, sort: Sort, more: Boolean): Long = when (sort) {
            Sort.PLAYS, Sort.TOTAL -> r.plays.toLong()
            Sort.LAST, Sort.DATE -> if (more) day(r.last).toEpochDay() else r.last
            Sort.FIRST -> if (more) day(r.first).toEpochDay() else r.first
            // The list shows minutes, and from ten hours on only hours.
            Sort.LISTENED -> if (r.listenedMs == 0L) missing else if (!more) r.listenedMs else (r.listenedMs / 60_000.0).roundToLong().let { if (it < 600) it else (it / 60.0).roundToLong() * 60 }
            Sort.LENGTH -> if (r.entry.lengthMs == 0) missing else if (more) seconds(r.entry.lengthMs) else r.entry.lengthMs.toLong()
            Sort.SONGS -> r.songs.toLong()
            Sort.NAME, Sort.TITLE -> names.of[r.entry.index].toLong()
            Sort.ARTIST -> byArtist.of[r.entry.artistIndex.takeIf { it >= 0 } ?: r.entry.index].toLong()
            Sort.ALBUM -> albumNames?.of?.get(r.entry.index)?.toLong() ?: 0
            Sort.GENRE -> byGenre.of[r.entry.artistIndex.takeIf { it >= 0 } ?: r.entry.index].toLong()
        }
        class Keyed(val row: Row, val values: LongArray)
        val byFields = Comparator<Keyed> { a, b ->
            for ((i, by) in order.by.withIndex()) {
                val x = a.values[i]
                val y = b.values[i]
                if (x != y) return@Comparator if (x == missing) 1 else if (y == missing) -1 else if (by.down) y.compareTo(x) else x.compareTo(y)
            }
            0
        }
        return all.map { r -> Keyed(r, LongArray(order.by.size) { value(r, order.by[it].sort, it < order.by.lastIndex) }) }
            .sortedWith(byFields.thenByDescending { it.row.plays }.thenBy { names.of[it.row.entry.index] })
            .map { it.row }
    }

    /** The numbers for one entry over all time. */
    fun row(entry: Entry): Row? = tally(entry.shelf, 0 until plays.size, null).firstOrNull { it.entry.index == entry.index }

    private fun tally(shelf: Shelf, span: IntRange, genre: BooleanArray?): List<Row> {
        val entries = entries(shelf)
        val count = IntArray(entries.size)
        val first = LongArray(entries.size)
        val last = LongArray(entries.size)
        val listened = LongArray(entries.size)
        val unknown = IntArray(entries.size)
        val seen = BooleanArray(songs.size)
        val distinct = HashSet<Long>()
        val distinctSongs = IntArray(entries.size)
        fun add(e: Int, p: Int, newSong: Boolean) {
            if (count[e]++ == 0) first[e] = plays.time[p]
            last[e] = plays.time[p]
            val ms = heard(p)
            if (ms < 0) unknown[e]++ else listened[e] += ms.toLong()
            if (newSong) distinctSongs[e]++
        }
        for (p in span) {
            val s = songOf[p]
            val a = artistOfSong[s]
            if (genre != null && !genre[a]) continue
            val fresh = !seen[s].also { seen[s] = true }
            when (shelf) {
                Shelf.SONGS -> add(s, p, fresh)
                Shelf.ARTISTS -> add(a, p, fresh)
                Shelf.GENRES -> for (g in genresOfArtist[a]) add(g, p, fresh)
                Shelf.ALBUMS -> albumOf[p].let { if (it >= 0) add(it, p, distinct.add(it.toLong() shl 32 or s.toLong())) }
            }
        }
        return entries.filter { count[it.index] > 0 }.map { e -> e.index.let { Row(e, count[it], first[it], last[it], listened[it], unknown[it], distinctSongs[it]) } }
    }

    /** Milliseconds listened: as noted by the phone, else the whole song, else -1. */
    fun heard(play: Int): Int = plays.listened[play].let { if (it >= 0) it else length[songOf[play]].let { l -> if (l > 0) l else -1 } }

    // One entry

    private fun belongs(entry: Entry, p: Int) = when (entry.shelf) {
        Shelf.SONGS -> songOf[p] == entry.index
        Shelf.ARTISTS -> artistOfSong[songOf[p]] == entry.index
        Shelf.ALBUMS -> albumOf[p] == entry.index
        Shelf.GENRES -> entry.index in genresOfArtist[artistOfSong[songOf[p]]]
    }
    /** Every play of an entry, newest first. */
    fun playsOf(entry: Entry): IntArray { val out = IntArray(plays.size); var n = 0; for (p in plays.size - 1 downTo 0) if (belongs(entry, p)) out[n++] = p; return out.copyOf(n) }

    /** The songs or albums that belong to an artist or album, most played first. */
    fun within(entry: Entry, shelf: Shelf): List<Row> {
        val rows = IntArray(entries(shelf).size)
        val times = HashMap<Int, LongArray>()
        for (p in playsOf(entry)) {
            val e = when (shelf) { Shelf.SONGS -> songOf[p]; Shelf.ALBUMS -> albumOf[p]; else -> artistOfSong[songOf[p]] }
            if (e < 0) continue
            rows[e]++
            val t = times.getOrPut(e) { longArrayOf(plays.time[p], plays.time[p], 0, 0) }
            t[0] = plays.time[p]
            heard(p).let { if (it < 0) t[3]++ else t[2] += it.toLong() }
        }
        return times.map { (e, t) -> Row(entries(shelf)[e], rows[e], t[0], t[1], t[2], t[3].toInt(), 0) }.sortedWith(compareByDescending<Row> { it.plays }.thenByDescending { it.last })
    }

    // Trends

    fun summary(period: Period, today: LocalDate, only: Entry? = null): Summary {
        val span = span(period, today)
        val mine = if (only == null) null else BooleanArray(plays.size).also { for (p in span) it[p] = belongs(only, p) }
        val (askedFrom, askedTo) = period.days(today)
        val firstPlay = (if (mine == null) span.firstOrNull() else span.firstOrNull { mine[it] })?.let { day(plays.time[it]) }
        val from = listOfNotNull(askedFrom ?: firstPlay, if (askedFrom != null && period !is Period.Past && plays.size > 0) day(plays.time[0]) else null).maxOrNull() ?: today
        val to = maxOf(from, minOf(askedTo ?: today, today))
        val days = ChronoUnit.DAYS.between(from, to).toInt() + 1
        val step = when { days <= 45 -> Step.DAY; days <= 400 -> Step.WEEK; days <= 366 * 6 -> Step.MONTH; else -> Step.YEAR }
        val starts = ArrayList<LocalDate>()
        var at = when (step) { Step.DAY -> from; Step.WEEK -> from.with(DayOfWeek.MONDAY); Step.MONTH -> from.withDayOfMonth(1); Step.YEAR -> from.withDayOfYear(1) }
        while (at <= to) { starts += at; at = when (step) { Step.DAY -> at.plusDays(1); Step.WEEK -> at.plusWeeks(1); Step.MONTH -> at.plusMonths(1); Step.YEAR -> at.plusYears(1) } }

        val counts = IntArray(starts.size)
        val firstDays = LongArray(starts.size) { starts[it].toEpochDay() }
        val hours = IntArray(24)
        val weekdays = IntArray(7)
        val songSeen = BooleanArray(songs.size)
        val artistSeen = BooleanArray(artists.size)
        val albumSeen = BooleanArray(albums.size)
        var listened = 0L
        var unknown = 0
        var total = 0
        var bucket = 0
        val clock = LocalClock(zone)
        for (p in span) {
            if (mine != null && !mine[p]) continue
            total++
            val local = clock.local(plays.time[p])
            val day = Math.floorDiv(local, 86_400L)
            hours[(Math.floorMod(local, 86_400L) / 3600).toInt()]++
            weekdays[Math.floorMod(day + 3, 7L).toInt()]++
            while (bucket < counts.size - 1 && firstDays[bucket + 1] <= day) bucket++
            if (counts.isNotEmpty()) counts[bucket]++
            val s = songOf[p]
            songSeen[s] = true
            artistSeen[artistOfSong[s]] = true
            if (albumOf[p] >= 0) albumSeen[albumOf[p]] = true
            heard(p).let { if (it < 0) unknown++ else listened += it }
        }
        val before = BooleanArray(artists.size)
        for (p in 0 until (span.firstOrNull() ?: 0)) before[artistOfSong[songOf[p]]] = true
        val buckets = starts.mapIndexed { i, start -> Bucket(maxOf(start, from), minOf(starts.getOrNull(i + 1)?.minusDays(1) ?: to, to), counts[i]) }
        return Summary(total, songSeen.count { it }, artistSeen.count { it }, albumSeen.count { it }, listened, unknown, artistSeen.indices.count { artistSeen[it] && !before[it] }, days, step, buckets, hours, weekdays)
    }

    private companion object { const val MISSING = Int.MAX_VALUE }
}
