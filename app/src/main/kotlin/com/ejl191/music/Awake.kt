package com.ejl191.music

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat

/**
 * Does nothing but run, which keeps Android from freezing the app. Android 17 can freeze an app that listens whenever there is no
 * notification to hand it, and this one asks for none. A frozen app hears of no song until it is opened. Android spares apps with
 * a foreground service. Where notifications need permission the app does not ask for it, so Android only lists it as active.
 */
class Awake : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            ServiceCompat.startForeground(this, 1, notification(), if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
            isRunning = true
        } catch (_: RuntimeException) { // Android restarted this at a time when it does not allow it. Opening the app starts it again.
            stopSelf()
        }
        return START_STICKY
    }

    override fun onDestroy() { isRunning = false; super.onDestroy() }

    private fun notification(): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("listening", getString(R.string.awake_channel), NotificationManager.IMPORTANCE_MIN))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, "listening").setSmallIcon(R.drawable.ic_foreground).setContentTitle(getString(R.string.awake_title))
            .setContentIntent(open).setOngoing(true).setShowWhen(false).setPriority(NotificationCompat.PRIORITY_MIN).build()
    }

    companion object {
        @Volatile private var isRunning = false

        /** Android allows this while the app is on screen, and right after an update or a restart of the phone. Otherwise it may refuse. */
        fun start(context: Context) { if (!isRunning) runCatching { context.startForegroundService(Intent(context, Awake::class.java)) } }
        fun stop(context: Context) { if (isRunning) context.stopService(Intent(context, Awake::class.java)) }
    }
}
