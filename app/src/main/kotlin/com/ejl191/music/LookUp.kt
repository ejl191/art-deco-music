package com.ejl191.music

import android.content.Context
import androidx.work.*
import com.ejl191.music.core.HttpException
import com.ejl191.music.core.MusicBrainz

/**
 * Fills in genres and song lengths from MusicBrainz, most played first, a few minutes at a time. Sends the names of artists and
 * songs that are still missing, and nothing about the person or when they listened.
 */
class LookUp(context: Context, params: WorkerParameters) : Rounds(context, params) {
    override val wanted get() = app.history.settings.value.lookUp
    override suspend fun step() = step(app.history, app.brainz)
    override fun show() = app.history.changed()
    override fun again() = enqueue<LookUp>(app, NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, delaySeconds = 30)

    companion object {
        /** Asks one question and saves the answer. False when nothing is left to ask. */
        internal suspend fun step(history: History, brainz: MusicBrainz): Boolean {
            next(history.artistsToLookUp(400), MusicBrainz.ARTISTS, MusicBrainz.NAMES)?.let { history.learnedArtists(it, orNothing(it, MusicBrainz.Found(emptyList(), null)) { brainz.artists(it) }); return true }
            next(history.songsToLookUp(400), MusicBrainz.RECORDINGS, MusicBrainz.TITLES)?.let { history.learnedLengths(it, orNothing(it, 0) { brainz.lengths(it) }); return true }
            return false
        }

        /** A name the service cannot read, such as one made only of signs, must not hold up the rest. */
        private suspend fun <T> orNothing(asked: List<MusicBrainz.Wanted>, nothing: T, ask: suspend () -> Map<Int, T>): Map<Int, T> = try {
            ask()
        } catch (e: HttpException) {
            if (e.code != 400 && e.code != 414) throw e
            if (asked.size == 1 && asked[0].mbid == null) mapOf(asked[0].id to nothing) else emptyMap()
        }

        /** The next ones that can go in one question: all with IDs, or all with names, or a single hard case. */
        private fun next(all: List<Pair<MusicBrainz.Wanted, Boolean>>, ids: Int, names: Int): List<MusicBrainz.Wanted>? {
            val together = all.filter { !it.second }.map { it.first }
            return together.filter { it.mbid != null }.take(ids).ifEmpty { together.take(names) }.ifEmpty { all.take(1).map { it.first } }.ifEmpty { null }
        }

        /** Starts looking up whatever is missing, unless that is already under way. */
        fun start(context: Context) {
            if ((context.applicationContext as MusicApp).history.settings.value.lookUp) enqueue<LookUp>(context, NAME, ExistingWorkPolicy.KEEP)
        }
        fun stop(context: Context) { WorkManager.getInstance(context).cancelUniqueWork(NAME) }

        private const val NAME = "look up"
    }
}
