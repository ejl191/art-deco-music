package com.ejl191.music

import android.content.Context
import androidx.work.*
import com.ejl191.music.core.HttpException
import com.ejl191.music.core.MusicBrainz
import kotlinx.coroutines.delay
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Fills in genres and song lengths from MusicBrainz, most played first, a few minutes at a time. Sends the names of artists and
 * songs that are still missing, and nothing about the person or when they listened.
 */
class LookUp(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private val app get() = applicationContext as MusicApp

    override suspend fun doWork(): Result {
        val until = System.nanoTime() + TimeUnit.MINUTES.toNanos(MINUTES)
        var shown = System.nanoTime()
        var failures = 0
        while (app.history.settings.value.lookUp) {
            try {
                if (!step(app.history, app.brainz)) { app.history.changed(); return Result.success() }
                failures = 0
            } catch (e: IOException) {
                // The service is shared by the world and often busy, so be patient and polite.
                if (e is HttpException && ++failures < 4) { delay(20_000L * failures); continue }
                app.history.changed()
                return Result.retry()
            }
            if (System.nanoTime() - shown > TimeUnit.SECONDS.toNanos(20)) { app.history.changed(); shown = System.nanoTime() }
            if (System.nanoTime() > until) { // Android stops work after ten minutes, so the rest goes into a new round.
                app.history.changed()
                enqueue(app, ExistingWorkPolicy.APPEND_OR_REPLACE, delaySeconds = 30)
                return Result.success()
            }
        }
        return Result.success()
    }

    companion object {
        private const val MINUTES = 8L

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
            if ((context.applicationContext as MusicApp).history.settings.value.lookUp) enqueue(context, ExistingWorkPolicy.KEEP)
        }
        fun stop(context: Context) { WorkManager.getInstance(context).cancelUniqueWork(NAME) }

        private fun enqueue(context: Context, policy: ExistingWorkPolicy, delaySeconds: Long = 0) {
            val request = OneTimeWorkRequestBuilder<LookUp>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).setRequiresBatteryNotLow(true).build())
                .setBackoffCriteria(BackoffPolicy.LINEAR, 2, TimeUnit.MINUTES).setInitialDelay(delaySeconds, TimeUnit.SECONDS).build()
            WorkManager.getInstance(context).enqueueUniqueWork(NAME, policy, request)
        }
        private const val NAME = "look up"
    }
}
