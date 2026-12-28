package com.ejl191.music

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.*
import java.util.concurrent.TimeUnit

/** Looks in now and then on whether Android still lets the app listen, and asks it to start again if not. */
class Watch(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (Listener.allowed(applicationContext)) Listener.revive(applicationContext) else WorkManager.getInstance(applicationContext).cancelUniqueWork(NAME)
        return Result.success()
    }

    companion object {
        private const val NAME = "watch"
        fun start(context: Context) { WorkManager.getInstance(context).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<Watch>(30, TimeUnit.MINUTES).build()) }
        fun once(context: Context) { WorkManager.getInstance(context).enqueueUniqueWork("$NAME once", ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<Watch>().build()) }
    }
}

/** Runs after the app is updated. Android stops the listener for that and does not always start it again. */
class Updated : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED && Listener.allowed(context)) Watch.once(context)
    }
}
