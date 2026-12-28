package com.ejl191.music

import com.ejl191.music.core.*
import com.ejl191.music.core.Period
import kotlinx.serialization.Serializable
import java.time.LocalDate

enum class Tab(val label: String) { PLAYS("Plays"), ARTISTS("Artists"), LIBRARY("Library"), TRENDS("Trends"), SETTINGS("Settings") }

/** Screens that open over the tabs. */
@Serializable
sealed interface Page {
    /** A song, artist, album or genre. */
    @Serializable data class Detail(val shelf: Shelf, val key: String) : Page
    /** Artists similar to one. [mbid] is MusicBrainz's ID, given only when the artist is not in the library, and [about] a few words on them. */
    @Serializable data class Similar(val name: String, val mbid: String? = null, val about: String = "") : Page
    /** Songs that have a phrase in their lyrics. */
    @Serializable data object Lyrics : Page
    /** Dates and genre for the list on [tab]. */
    @Serializable data class Filters(val tab: Tab) : Page
    /** Fields to sort the list on [tab] by. */
    @Serializable data class Sorting(val tab: Tab) : Page
    /** Bring plays in from a file, and save them to one. */
    @Serializable data object Files : Page
    /** Bring plays in from last.fm itself. */
    @Serializable data object Export : Page
    /** Note what this phone plays. */
    @Serializable data object Phone : Page
    @Serializable data object Sources : Page
}

/** What a list shows and how. */
@Serializable
data class View(
    val text: String = "", val period: Period = Period.All, val genre: String? = null,
    /** Goes up when the text is cleared by a button, so that the search box starts over. */
    val cleared: Int = 0,
) {
    val filter get() = Filter(text, period, genre)
    /** Dates or a genre are set. */
    val narrowed get() = period != Period.All || genre != null
}

/** The Plays tab. [order] holds positions in [library]. */
class PlaysList(val library: Library, val view: View, val order: Order, val plays: IntArray)
/** The Artists tab, or what the Library tab shows. */
class ShelfList(val library: Library, val shelf: Shelf, val view: View, val order: Order, val rows: List<Row>)
/** The Trends tab. */
class Trends(val library: Library, val period: Period, val summary: Summary, val tops: Map<Shelf, List<Row>>)
/** One song, artist, album or genre. */
class About(val library: Library, val row: Row, val summary: Summary, val versions: List<Pair<String, Int>>, val songs: List<Row>, val albums: List<Row>, val artists: List<Row>, val plays: IntArray)

/** A song with [line], which the person may have been looking for. */
class Hit(val row: Row, val line: String)
/** Songs with [phrase] in their lyrics. [exact] ones have it word for word, [near] ones almost. [count] is how many have it word for word, which can be more than are listed. */
class Hits(val phrase: String, val count: Int, val exact: List<Hit>, val near: List<Hit>)

/** What the settings pages say about the phone. */
data class PhoneState(val allowed: Boolean = false, val connected: Boolean = false, /** Android does not listen, even when asked to. */ val stopped: Boolean = false, val apps: List<PlayerApp> = emptyList(), val pause: Pause? = null)
/** An app that plays things. [known] when it is a music player this app recognizes. */
data class PlayerApp(val id: String, val name: String, val known: Boolean)

data class DataState(val plays: Int = 0, val uploads: List<Upload> = emptyList(), val toLookUp: ToLookUp = ToLookUp(0, 0, 0, 0))

/** A short note at the bottom of the screen. */
data class Notice(val text: String, val undo: (() -> Unit)? = null)

/** What screens can ask for. Tests replace the parts they check. */
interface Actions {
    fun show(tab: Tab) {}
    fun open(page: Page) {}
    fun back() {}
    fun change(tab: Tab, change: (View) -> View) {}
    fun order(order: Order) {}
    fun shelf(shelf: Shelf) {}
    fun orderShelf(shelf: Shelf, order: Order) {}
    /** Opens the list of [shelf] for a stretch of time. */
    fun browse(shelf: Shelf, period: Period) {}
    fun trends(period: Period) {}
    /** Leaves artists the person has already played out of similar ones. */
    fun newOnly(on: Boolean) {}
    /** Asks again for what a page looks up, after a problem. */
    fun lookAgain() {}
    /** Opens the search for lyrics, with [phrase] if it is not blank. */
    fun searchLyrics(phrase: String) {}
    fun phrase(change: (View) -> View) {}
    fun remove(play: Long, title: String) {}
    /** Plays a song, or whatever the player suggests by [artist] when [title] is empty. */
    fun listen(title: String, artist: String) {}
    fun chooseFile() {}
    fun saveCopy() {}
    fun clearReading() {}
    /** Starts an export from last.fm. */
    fun export(form: ExportForm) {}
    fun stopExport() {}
    /** Adds what was exported to the library. */
    fun addExport() {}
    /** Asks where to save what was exported. */
    fun saveExport() {}
    fun removeUpload(upload: Upload) {}
    fun removeEverything() {}
    fun allowListening() {}
    fun openAppInfo() {}
    fun wakeListener() {}
    fun web(address: String) {}
    fun update(change: (Settings) -> Settings) {}
}

const val EXPORT_SITE = "https://lastfm.ghan.nl/export/"

