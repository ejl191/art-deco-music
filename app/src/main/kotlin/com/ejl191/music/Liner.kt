package com.ejl191.music

import com.ejl191.music.core.HttpException
import com.ejl191.music.core.Lyrics
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** What to find a cover or lyrics for. For an album, [song] is one that is on it. */
data class Work(val artist: String, val album: String?, val song: String?, val lengthMs: Int = 0)

/** Something that is looked up while its page is already open. */
sealed interface Sought<out T> {
    data object Looking : Sought<Nothing>
    /** Nobody has it. */
    data object None : Sought<Nothing>
    data class Found<T>(val it: T) : Sought<T>
    data class Problem(val text: String) : Sought<Nothing>
}

/**
 * What a record sleeve holds: the cover and the lyrics. Covers are asked for only when a song or album is opened, then kept in
 * the app's cache so that it opens at once next time. Android leaves the cache out of backups and clears it when space runs low.
 * Lyrics are kept in [Words].
 * Call from a background thread.
 */
class Liner(private val app: MusicApp) {
    private val folder get() = File(app.cacheDir, "liner").apply { mkdirs() }

    suspend fun cover(w: Work): ByteArray? = kept("cover", w.artist, w.album ?: w.song.orEmpty()) {
        fun first(groups: List<String>) = groups.take(3) // The likeliest may have no picture.
        w.album?.let { a -> first(asking { app.brainz.albums(w.artist, a, app.history.artistId(w.artist)) }).firstNotNullOfOrNull { app.covers.front(it) } }
            // The album may go by another name there, or be a collection of several artists. The song leads to it too.
            ?: w.song?.let { s -> first(asking { app.brainz.albumsWith(w.artist, s, w.album) }).firstNotNullOfOrNull { app.covers.front(it) } }
    }

    suspend fun lyrics(w: Work): Lyrics? {
        val now = System.currentTimeMillis()
        val key = Words.key(w.artist, w.song!!)
        app.words[key]?.let { if (it.lyrics != null || now - it.time < TWO_WEEKS) return it.lyrics }
        return app.lrcLib.lyrics(w.artist, w.song, w.lengthMs).also { runCatching { app.words.put(key, it, now) } } // A phone without space still shows what it found.
    }

    fun clear() { folder.deleteRecursively(); app.words.clear() }

    /** A name made only of signs cannot be searched for. */
    private inline fun asking(ask: () -> List<String>) = try { ask() } catch (e: HttpException) { if (e.code == 400) emptyList() else throw e }

    /** The answer from last time, or a new one. That there is no answer is believed for two weeks. */
    private suspend fun kept(vararg name: String, ask: suspend () -> ByteArray?): ByteArray? {
        val id = MessageDigest.getInstance("SHA-256").digest(name.joinToString("\n").lowercase().encodeToByteArray()).take(16).joinToString("") { "%02x".format(it) }
        val file = File(folder, id)
        val none = File(folder, "$id.none")
        val now = System.currentTimeMillis()
        runCatching { file.readBytes() }.onSuccess { file.setLastModified(now); return it }
        if (now - none.lastModified() < TWO_WEEKS) return null
        val found = ask()
        runCatching { // A phone without space still shows what it found.
            if (found == null) { none.writeBytes(ByteArray(0)); none.setLastModified(now) } else {
                val part = File.createTempFile("part", null, folder)
                part.writeBytes(found)
                part.renameTo(file)
                none.delete()
            }
            folder.listFiles().orEmpty().sortedByDescending { it.lastModified() }.drop(MOST).forEach { it.delete() }
        }
        return found
    }

    private companion object {
        val TWO_WEEKS = TimeUnit.DAYS.toMillis(14)
        /** Covers take some 60 KB each. */
        const val MOST = 800
    }
}
