package com.ejl191.music

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.ejl191.music.core.Lyrics
import com.ejl191.music.core.Phrase
import com.ejl191.music.core.Titles
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.util.concurrent.TimeUnit

/** How many songs there are, for how many of them lyrics have been asked for, and how many have some. */
data class Covered(val all: Int, val asked: Int, val words: Int)

/**
 * The lyrics of the songs in the library, kept on the phone so that they can be searched. In a file of its own, which Android
 * leaves out of backups: it can grow large, and can be fetched again. Call from a background thread.
 */
class Words(context: Context) {
    /** An answer from LRCLIB. Null [lyrics] mean that nobody had written them down at [time]. */
    class Kept(val lyrics: Lyrics?, val time: Long)
    /** Lyrics as [Phrase] looks through them. */
    class Text(val key: String, val prepared: String)

    private val db: SQLiteDatabase by lazy { Table(context.applicationContext).writableDatabase }
    private val revision = MutableStateFlow(0L)
    /** Changes whenever lyrics are added or removed. */
    val changes: StateFlow<Long> = revision

    operator fun get(key: String): Kept? = db.rawQuery("SELECT words, time FROM lyrics WHERE song = ?", arrayOf(key)).use { c -> if (c.moveToNext()) Kept(c.getString(0)?.let(::Lyrics), c.getLong(1)) else null }

    fun put(key: String, lyrics: Lyrics?, now: Long) {
        db.execSQL("INSERT OR REPLACE INTO lyrics (song, words, prepared, time) VALUES (?, ?, ?, ?)", arrayOf<Any?>(key, lyrics?.text, lyrics?.text?.ifEmpty { null }?.let(Phrase::prepare), now))
        revision.value++
    }

    /** Everything that can be searched. */
    fun texts(): List<Text> = db.rawQuery("SELECT song, prepared FROM lyrics WHERE prepared IS NOT NULL", null).use { c -> buildList { while (c.moveToNext()) add(Text(c.getString(0), c.getString(1))) } }

    /** Songs with an answer, and whether they have words. An answer that there are none is forgotten after a season, as people keep adding more. */
    fun known(now: Long): Map<String, Boolean> = db.rawQuery("SELECT song, prepared IS NOT NULL FROM lyrics WHERE words IS NOT NULL OR time > ${now - SEASON}", null).use { c -> buildMap { while (c.moveToNext()) put(c.getString(0), c.getInt(1) == 1) } }

    fun clear() { db.delete("lyrics", null, null); revision.value++ }

    private class Table(context: Context) : SQLiteOpenHelper(context, File(context.noBackupFilesDir, "lyrics.db").path, null, 1) {
        override fun onCreate(db: SQLiteDatabase) = db.execSQL("CREATE TABLE lyrics (song TEXT PRIMARY KEY, words TEXT, prepared TEXT, time INTEGER NOT NULL)")
        override fun onUpgrade(db: SQLiteDatabase, from: Int, to: Int) = Unit
    }

    companion object {
        private val SEASON = TimeUnit.DAYS.toMillis(90)
        /** Every version of a song has the same words, so all of them share one key. */
        fun key(artist: String, title: String) = Titles.key(artist, false) + "\n" + Titles.key(Titles.bare(title), false)
    }
}
