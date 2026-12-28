package com.ejl191.music

import android.content.Context
import androidx.work.*
import com.ejl191.music.core.HttpException
import kotlinx.coroutines.delay
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Long background work that asks a service one thing after another, a few minutes at a time. */
abstract class Rounds(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    protected val app get() = applicationContext as MusicApp
    /** Whether the person still wants this. */
    protected abstract val wanted: Boolean
    /** Asks one question and saves the answer. False when nothing is left to ask. */
    protected abstract suspend fun step(): Boolean
    /** Lets screens know, now and then, that there is something new. */
    protected open fun show() {}
    /** Puts the rest into a new round. */
    protected abstract fun again()

    override suspend fun doWork(): Result {
        val until = System.nanoTime() + TimeUnit.MINUTES.toNanos(MINUTES)
        var shown = System.nanoTime()
        var failures = 0
        while (wanted) {
            try {
                if (!step()) { show(); return Result.success() }
                failures = 0
            } catch (e: IOException) {
                // These services are shared by the world and often busy, so be patient and polite.
                if (e is HttpException && ++failures < 4) { delay(20_000L * failures); continue }
                show()
                return Result.retry()
            }
            if (System.nanoTime() - shown > TimeUnit.SECONDS.toNanos(20)) { show(); shown = System.nanoTime() }
            if (System.nanoTime() > until) { show(); again(); return Result.success() } // Android stops work after ten minutes.
        }
        return Result.success()
    }

    companion object {
        private const val MINUTES = 8L

        inline fun <reified W : Rounds> enqueue(context: Context, name: String, policy: ExistingWorkPolicy, delaySeconds: Long = 0) {
            val request = OneTimeWorkRequestBuilder<W>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).setRequiresBatteryNotLow(true).build())
                .setBackoffCriteria(BackoffPolicy.LINEAR, 2, TimeUnit.MINUTES).setInitialDelay(delaySeconds, TimeUnit.SECONDS).build()
            WorkManager.getInstance(context).enqueueUniqueWork(name, policy, request)
        }
    }
}
