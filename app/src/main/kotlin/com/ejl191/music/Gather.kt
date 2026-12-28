package com.ejl191.music

import android.content.Context
import androidx.work.*
import kotlinx.coroutines.delay

/**
 * Fetches the lyrics of every song from LRCLIB, most played first, so that they can be searched. LRCLIB cannot search the words
 * itself. Sends the names of artists and songs, and nothing about the person or when they listened.
 */
class Gather(context: Context, params: WorkerParameters) : Rounds(context, params) {
    override val wanted get() = app.history.settings.value.gather
    private var left: Iterator<Work>? = null

    override suspend fun step(): Boolean {
        val songs = left ?: missing(app, System.currentTimeMillis()).iterator().also { left = it }
        if (!songs.hasNext()) return false
        app.liner.lyrics(songs.next())
        delay(pause)
        return true
    }
    override fun again() = enqueue<Gather>(app, NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, delaySeconds = 30)

    companion object {
        /** Keeps well under the 90 questions a minute that LRCLIB allows, with room for songs that need two. */
        internal var pause = 700L
        private const val NAME = "gather lyrics"

        /** Songs that have not been asked about, most played first. */
        internal fun missing(app: MusicApp, now: Long): List<Work> {
            val known = app.words.known(now)
            return app.history.songsByPlays().distinctBy { Words.key(it.artist, it.song!!) }.filter { Words.key(it.artist, it.song!!) !in known }
        }

        /** Starts fetching whatever is missing, unless that is already under way. */
        fun start(context: Context) { if ((context.applicationContext as MusicApp).history.settings.value.gather) enqueue<Gather>(context, NAME, ExistingWorkPolicy.KEEP) }
        fun stop(context: Context) { WorkManager.getInstance(context).cancelUniqueWork(NAME) }
    }
}
