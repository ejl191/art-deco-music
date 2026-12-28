package com.ejl191.music

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.ejl191.music.core.*
import com.ejl191.music.ui.Look
import com.ejl191.music.widget.WidgetConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.InputStream
import java.io.OutputStream

/** Where the Listen button opens a song. */
@Serializable
enum class ListenIn(val label: String) { SPOTIFY("Spotify"), YOUTUBE_MUSIC("YouTube Music"), PHONE("This phone's music app") }

@Serializable
data class Settings(
    val look: Look = Look.CLOCK,
    /** Count remasters, mono and stereo versions and deluxe editions as one. */
    val merge: Boolean = true,
    val listenIn: ListenIn = ListenIn.SPOTIFY,
    /** Look up genres and lengths online. */
    val lookUp: Boolean = true,
    /** Look up what a song's page shows when it is opened. */
    val covers: Boolean = true,
    val lyrics: Boolean = true,
    /** Fetch the lyrics of every song in the background, so that they can be searched. */
    val gatherAll: Boolean = true,
    /** Which apps count, where the person has chosen. Other apps count if they are known music players. */
    val apps: Map<String, Boolean> = emptyMap(),
) {
    val gather get() = lyrics && gatherAll
    fun counts(app: String) = apps[app] ?: (app in Ear.PLAYERS)
}

/** How the person last sorted each list. */
@Serializable
data class Orders(val plays: Order = Order(Sort.DATE), val shelves: Map<Shelf, Order> = emptyMap())

/** A file that was read in. [plays] is how many it added. */
data class Upload(val id: Int, val name: String, val time: Long, val plays: Int)
/** What reading a file came to. [known] plays were already in the library. */
data class Added(val added: Int, val known: Int, val result: PlaysFile.Result)

class Loaded(val artists: List<Artist>, val songs: List<Song>, val albums: List<Album>, val plays: Plays)
/** How much is left to look up. */
data class ToLookUp(val artists: Int, val allArtists: Int, val songs: Int, val allSongs: Int)
/** A time when Android had the app frozen while it should have been listening, in seconds since 1970. */
@Serializable
data class Pause(val from: Long, val to: Long)
/** One play as a widget shows it. */
data class Recent(val title: String, val artist: String, val time: Long)

/** Everything the app knows. Stays on the phone. Call from a background thread. */
class History(context: Context) {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; encodeDefaults = true }
    private val db: SQLiteDatabase by lazy { Tables(context.applicationContext).writableDatabase }
    private val state by lazy { MutableStateFlow(setting<Settings>("settings") ?: Settings()) }
    private val revision = MutableStateFlow(0L)

    /** Changes whenever plays, genres or lengths do. */
    val changes: StateFlow<Long> = revision
    val settings: StateFlow<Settings> get() = state
    fun changed() { revision.value++ }

    fun update(change: (Settings) -> Settings) = saving { change(state.value).let { keep("settings", it); state.value = it } }

    fun orders(): Orders = setting<Orders>("orders") ?: Orders()
    fun keepOrders(change: (Orders) -> Orders) = saving { keep("orders", change(orders())) }

    fun exportForm(): ExportForm = setting<ExportForm>("export") ?: ExportForm(name = Exporter.nameFrom(uploads()).orEmpty())
    fun keepExportForm(form: ExportForm) = saving { keep("export", form) }

    // Everything at once

    fun load(): Loaded = synchronized(this) {
        val count = number("SELECT COUNT(*) FROM play WHERE gone = 0")
        val plays = Plays(LongArray(count), LongArray(count), IntArray(count), IntArray(count), IntArray(count))
        db.rawQuery("SELECT id, time, song, album, listened FROM play WHERE gone = 0 ORDER BY time, id", null).use { c ->
            var i = 0
            while (i < count && c.moveToNext()) {
                plays.id[i] = c.getLong(0); plays.time[i] = c.getLong(1); plays.song[i] = c.getInt(2)
                plays.album[i] = if (c.isNull(3)) -1 else c.getInt(3)
                plays.listened[i] = if (c.isNull(4)) -1 else c.getInt(4)
                i++
            }
        }
        Loaded(
            all("SELECT id, name, genres FROM artist") { Artist(it.getInt(0), it.getString(1), it.getString(2)?.split('\n')?.filter(String::isNotEmpty).orEmpty()) },
            all("SELECT id, artist, title, length FROM song") { Song(it.getInt(0), it.getInt(1), it.getString(2), it.getInt(3)) },
            all("SELECT id, artist, title FROM album") { Album(it.getInt(0), it.getInt(1), it.getString(2)) }, plays,
        )
    }

    fun count(): Int = number("SELECT COUNT(*) FROM play WHERE gone = 0")

    // Names

    /** Finds or adds artists, songs and albums. Remembers them, so that a long file does not ask about the same ones twice. */
    private inner class Names {
        private val artists = HashMap<String, Int>()
        private val songs = HashMap<Pair<Int, String>, Int>()
        private val albums = HashMap<Pair<Int, String>, Int>()

        fun artist(name: String, mbid: String?): Int = artists.getOrPut(name) {
            first("SELECT id FROM artist WHERE name = ?", name) { it.getInt(0) } ?: put("artist", "name" to name, "mbid" to mbid).toInt()
        }
        fun song(artist: Int, title: String, mbid: String?): Int = songs.getOrPut(artist to title) {
            first("SELECT id FROM song WHERE artist = $artist AND title = ?", title) { it.getInt(0) } ?: put("song", "artist" to artist, "title" to title, "mbid" to mbid).toInt()
        }
        fun album(artist: Int, title: String): Int = albums.getOrPut(artist to title) {
            first("SELECT id FROM album WHERE artist = $artist AND title = ?", title) { it.getInt(0) } ?: put("album", "artist" to artist, "title" to title).toInt()
        }
    }

    // Files

    /** Adds the plays in a file that are not here yet. Either all of them are saved or none. [progress] gets the number of rows read so far. */
    fun read(input: InputStream, name: String?, now: Long, progress: (Int) -> Unit = {}): Added {
        val added = saving {
            val known = Overlap(sequence { // A play the person removed still counts as known, so it does not come back.
                db.rawQuery("SELECT p.time, s.title, a.name, p.app FROM play p JOIN song s ON s.id = p.song JOIN artist a ON a.id = s.artist", null).use { c ->
                    while (c.moveToNext()) yield(Overlap.Known(c.getLong(0), c.getString(1), c.getString(2), !c.isNull(3)))
                }
            })
            val upload = put("upload", "name" to (name ?: "Plays"), "time" to now, "plays" to 0)
            val names = Names()
            var new = 0
            var rows = 0
            val insert = db.compileStatement("INSERT INTO play (time, song, album, listened, app, upload) VALUES (?, ?, ?, ?, ?, ?)")
            val length = db.compileStatement("UPDATE song SET length = ? WHERE id = ? AND length = 0")
            fun add(p: Play) {
                new++
                val artist = names.artist(p.track.artist, p.track.artistId)
                val song = names.song(artist, p.track.title, p.track.titleId)
                insert.clearBindings()
                insert.bindLong(1, p.time)
                insert.bindLong(2, song.toLong())
                p.track.album?.let { insert.bindLong(3, names.album(artist, it).toLong()) }
                p.listenedMs?.let { insert.bindLong(4, it.toLong()) }
                p.app?.let { insert.bindString(5, it) }
                insert.bindLong(6, upload)
                insert.executeInsert()
                p.lengthMs?.let { length.bindLong(1, it.toLong()); length.bindLong(2, song.toLong()); length.executeUpdateDelete() }
            }
            val result = PlaysFile.read(input, name) { p ->
                if (++rows % 1000 == 0) progress(rows)
                if (known.isNew(p) == true) add(p)
            }
            known.settle().forEach(::add)
            if (new == 0) db.delete("upload", "id = $upload", null) else db.execSQL("UPDATE upload SET plays = $new WHERE id = $upload")
            Added(new, result.plays - new, result)
        }
        if (added.added > 0) changed()
        return added
    }

    fun uploads(): List<Upload> = all("SELECT u.id, u.name, u.time, (SELECT COUNT(*) FROM play p WHERE p.upload = u.id AND p.gone = 0) FROM upload u ORDER BY u.time DESC, u.id DESC") { Upload(it.getInt(0), it.getString(1), it.getLong(2), it.getInt(3)) }

    fun removeUpload(id: Int) { saving { db.delete("play", "upload = $id", null); db.delete("upload", "id = $id", null) }; changed() }

    /** Writes every play as a file that [read] understands. */
    fun write(output: OutputStream): Int = output.bufferedWriter().use { out ->
        out.write(PlaysFile.HEADER)
        var count = 0
        db.rawQuery(
            "SELECT p.time, s.title, a.name, l.title, s.mbid, a.mbid, p.listened, s.length, p.app FROM play p JOIN song s ON s.id = p.song JOIN artist a ON a.id = s.artist LEFT JOIN album l ON l.id = p.album WHERE p.gone = 0 ORDER BY p.time DESC", null,
        ).use { c ->
            while (c.moveToNext()) {
                out.write(PlaysFile.row(Play(c.getLong(0), Track(c.getString(1), c.getString(2), c.getString(3), c.getString(4), c.getString(5)), if (c.isNull(6)) null else c.getInt(6), c.getInt(7).takeIf { it > 0 }, c.getString(8))))
                count++
            }
        }
        count
    }

    // Plays

    /** Saves what the phone heard. Called again with the same start when more of the song has been heard. */
    fun heard(sound: Sound, startedAt: Long, listenedMs: Long) {
        saving {
            val names = Names()
            fun known(name: String) = first("SELECT id FROM artist WHERE name = ? COLLATE NOCASE", name) { it.getInt(0) } != null
            val artist = names.artist(Titles.mainArtist(sound.track.artist, sound.albumArtist, ::known), null)
            val song = names.song(artist, sound.track.title.trim(), null)
            val album = sound.track.album?.trim()?.ifEmpty { null }?.let { names.album(artist, it) }
            val row = ContentValues().apply { put("listened", listenedMs); if (album != null) put("album", album) }
            if (db.update("play", row, "time = $startedAt AND song = $song AND app = ?", arrayOf(sound.app)) == 0) put("play", "time" to startedAt, "song" to song, "album" to album, "listened" to listenedMs, "app" to sound.app)
            // The player knows how long its own recording is.
            if (sound.lengthMs > 0) db.execSQL("UPDATE song SET length = ${sound.lengthMs} WHERE id = $song")
        }
        changed()
    }

    /** Takes one play out. It stays in the table, marked, so that uploading a newer file does not bring it back. */
    fun setGone(play: Long, gone: Boolean) { saving { db.execSQL("UPDATE play SET gone = ${if (gone) 1 else 0} WHERE id = $play") }; changed() }

    fun removeEverything() { saving { listOf("play", "upload", "song", "album", "artist").forEach { db.delete(it, null, null) }; db.delete("setting", "name LIKE 'similar %'", null) }; changed() }

    /** Apps heard playing something, whether or not they count. */
    fun heardApps(): Set<String> = setting<Set<String>>("heard").orEmpty()
    fun addHeardApp(app: String) { if (app !in heardApps()) { saving { keep("heard", heardApps() + app) }; changed() } }

    /** The last time that Android froze the app. */
    fun pause(): Pause? = setting<Pause>("pause")
    fun keepPause(pause: Pause) { saving { keep("pause", pause) }; changed() }

    // Looking up genres and lengths. `looked` is 0 at first, 1 when a song or artist should be asked about on its own, and 2 when done.

    fun artistsToLookUp(limit: Int): List<Pair<MusicBrainz.Wanted, Boolean>> = all(
        "SELECT a.id, a.name, a.mbid, a.looked FROM artist a JOIN song s ON s.artist = a.id JOIN play p ON p.song = s.id WHERE a.looked < 2 AND p.gone = 0 GROUP BY a.id ORDER BY COUNT(*) DESC LIMIT $limit",
    ) { MusicBrainz.Wanted(it.getInt(0), it.getString(1), mbid = it.getString(2)) to (it.getInt(3) == 1) }

    fun songsToLookUp(limit: Int): List<Pair<MusicBrainz.Wanted, Boolean>> = all(
        "SELECT s.id, a.name, s.title, s.mbid, s.looked FROM song s JOIN artist a ON a.id = s.artist JOIN play p ON p.song = s.id WHERE s.length = 0 AND s.looked < 2 AND p.gone = 0 GROUP BY s.id ORDER BY COUNT(*) DESC LIMIT $limit",
    ) { MusicBrainz.Wanted(it.getInt(0), it.getString(1), it.getString(2), it.getString(3)) to (it.getInt(4) == 1) }

    /** Every song, most played first. */
    fun songsByPlays(): List<Work> = all(
        "SELECT a.name, s.title, s.length FROM song s JOIN artist a ON a.id = s.artist JOIN play p ON p.song = s.id WHERE p.gone = 0 GROUP BY s.id ORDER BY COUNT(*) DESC",
    ) { Work(it.getString(0), null, it.getString(1), it.getInt(2)) }

    fun learnedArtists(asked: List<MusicBrainz.Wanted>, found: Map<Int, MusicBrainz.Found>) = saving {
        for (a in asked) found[a.id]?.let { db.execSQL("UPDATE artist SET genres = ?, mbid = ?, looked = 2 WHERE id = ${a.id}", arrayOf<Any?>(it.genres.joinToString("\n"), it.mbid)) } ?: missed("artist", a)
    }

    fun learnedLengths(asked: List<MusicBrainz.Wanted>, found: Map<Int, Int>) = saving {
        for (s in asked) {
            val ms = found[s.id]
            if (ms == null) { missed("song", s); continue }
            db.execSQL("UPDATE song SET length = $ms, looked = 2 WHERE id = ${s.id} AND length = 0")
            // The remaster of a song is as long as the song, near enough, so one question answers for both.
            val key = Titles.key(s.title, true)
            all("SELECT id, title FROM song WHERE artist = (SELECT artist FROM song WHERE id = ${s.id}) AND length = 0 AND looked < 2") { it.getInt(0) to it.getString(1) }
                .filter { Titles.key(it.second, true) == key }.forEach { db.execSQL("UPDATE song SET length = $ms, looked = 2 WHERE id = ${it.first}") }
        }
    }

    /** An ID that MusicBrainz no longer knows is dropped, so the name is tried next. A name lost in the crowd is asked about alone. */
    private fun missed(table: String, w: MusicBrainz.Wanted) = db.execSQL(if (w.mbid != null) "UPDATE $table SET mbid = NULL WHERE id = ${w.id}" else "UPDATE $table SET looked = 1 WHERE id = ${w.id}")

    fun toLookUp(): ToLookUp {
        fun n(sql: String) = number("SELECT COUNT(*) FROM $sql")
        return ToLookUp(n("artist WHERE looked < 2"), n("artist"), n("song WHERE length = 0 AND looked < 2"), n("song"))
    }

    // Similar artists

    /** MusicBrainz's ID for an artist, if it is known. */
    fun artistId(name: String): String? = first("SELECT mbid FROM artist WHERE name = ? COLLATE NOCASE AND mbid IS NOT NULL", name) { it.getString(0) }
    fun learnedId(name: String, mbid: String) = saving { db.execSQL("UPDATE artist SET mbid = ? WHERE name = ? COLLATE NOCASE", arrayOf<Any>(mbid, name)) }
    /** Names in the library by MusicBrainz's ID, which finds artists that go by another name here. */
    fun artistNames(): Map<String, String> = all("SELECT mbid, name FROM artist WHERE mbid IS NOT NULL") { it.getString(0) to it.getString(1) }.toMap()

    fun similar(mbid: String): KeptSimilar? = setting("similar $mbid")
    fun keepSimilar(mbid: String, found: KeptSimilar) = saving {
        keep("similar $mbid", found)
        // The answer names artists' IDs too, which saves asking for those later.
        found.artists.forEach { db.execSQL("UPDATE artist SET mbid = ? WHERE name = ? COLLATE NOCASE AND mbid IS NULL", arrayOf<Any>(it.mbid, it.name)) }
        db.execSQL("DELETE FROM setting WHERE name LIKE 'similar %' AND rowid NOT IN (SELECT rowid FROM setting WHERE name LIKE 'similar %' ORDER BY rowid DESC LIMIT 200)")
    }

    // Widgets

    fun widget(id: Int): WidgetConfig = setting("widget $id") ?: WidgetConfig()
    fun putWidget(id: Int, config: WidgetConfig) = saving { keep("widget $id", config) }
    fun removeWidget(id: Int) = saving { db.delete("setting", "name = 'widget $id'", null) }

    fun recent(limit: Int): List<Recent> = all(
        "SELECT s.title, a.name, p.time FROM play p JOIN song s ON s.id = p.song JOIN artist a ON a.id = s.artist WHERE p.gone = 0 ORDER BY p.time DESC, p.id DESC LIMIT $limit",
    ) { Recent(it.getString(0), it.getString(1), it.getLong(2)) }

    /** The artists played most since [from], with their plays. */
    fun top(from: Long, limit: Int): List<Pair<String, Int>> = all(
        "SELECT a.name, COUNT(*) FROM play p JOIN song s ON s.id = p.song JOIN artist a ON a.id = s.artist WHERE p.gone = 0 AND p.time >= $from GROUP BY LOWER(a.name) ORDER BY COUNT(*) DESC, MAX(p.time) DESC LIMIT $limit",
    ) { it.getString(0) to it.getInt(1) }

    fun countSince(from: Long): Int = number("SELECT COUNT(*) FROM play WHERE gone = 0 AND time >= $from")

    // Plumbing

    @Synchronized
    private fun <T> saving(work: () -> T): T {
        db.beginTransaction()
        try {
            return work().also { db.setTransactionSuccessful() }
        } finally {
            db.endTransaction()
        }
    }

    private inline fun <reified T> setting(name: String): T? = first("SELECT json FROM setting WHERE name = ?", name) { runCatching { json.decodeFromString<T>(it.getString(0)) }.getOrNull() }
    private inline fun <reified T> keep(name: String, value: T) { put("setting", "name" to name, "json" to json.encodeToString(value)) }

    private fun put(table: String, vararg values: Pair<String, Any?>): Long {
        val row = ContentValues().apply {
            for ((k, v) in values) when (v) {
                null -> putNull(k); is String -> put(k, v); is Int -> put(k, v); is Long -> put(k, v)
                else -> error("Unsupported value for $k")
            }
        }
        return db.insertWithOnConflict(table, null, row, SQLiteDatabase.CONFLICT_REPLACE).also { check(it != -1L) { "Could not save to $table" } }
    }

    private fun number(sql: String): Int = first(sql) { it.getInt(0) } ?: 0
    private fun <T> all(sql: String, vararg args: String, read: (Cursor) -> T): List<T> = db.rawQuery(sql, args).use { c -> buildList { while (c.moveToNext()) add(read(c)) } }
    private fun <T> first(sql: String, vararg args: String, read: (Cursor) -> T): T? = db.rawQuery(sql, args).use { c -> if (c.moveToNext()) read(c) else null }

    private class Tables(context: Context) : SQLiteOpenHelper(context, "history.db", null, 1) {
        override fun onCreate(db: SQLiteDatabase) = listOf(
            "CREATE TABLE setting (name TEXT PRIMARY KEY, json TEXT NOT NULL)",
            "CREATE TABLE artist (id INTEGER PRIMARY KEY, name TEXT NOT NULL UNIQUE, mbid TEXT, genres TEXT, looked INTEGER NOT NULL DEFAULT 0)",
            "CREATE TABLE song (id INTEGER PRIMARY KEY, artist INTEGER NOT NULL, title TEXT NOT NULL, mbid TEXT, length INTEGER NOT NULL DEFAULT 0, looked INTEGER NOT NULL DEFAULT 0, UNIQUE (artist, title))",
            "CREATE TABLE album (id INTEGER PRIMARY KEY, artist INTEGER NOT NULL, title TEXT NOT NULL, UNIQUE (artist, title))",
            "CREATE TABLE play (id INTEGER PRIMARY KEY, time INTEGER NOT NULL, song INTEGER NOT NULL, album INTEGER, listened INTEGER, app TEXT, upload INTEGER, gone INTEGER NOT NULL DEFAULT 0)",
            "CREATE INDEX play_time ON play (time)",
            "CREATE INDEX play_song ON play (song)",
            "CREATE TABLE upload (id INTEGER PRIMARY KEY, name TEXT NOT NULL, time INTEGER NOT NULL, plays INTEGER NOT NULL)",
        ).forEach(db::execSQL)

        override fun onUpgrade(db: SQLiteDatabase, from: Int, to: Int) = Unit
    }
}
