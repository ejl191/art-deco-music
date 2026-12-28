package com.ejl191.music

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS
import android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS
import android.provider.Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME
import android.service.notification.NotificationListenerService
import androidx.core.app.NotificationManagerCompat
import com.ejl191.music.core.Ear
import com.ejl191.music.core.Sound
import com.ejl191.music.core.Track
import com.ejl191.music.widget.MusicWidget
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex

/**
 * Notes the songs that other apps on this phone play. Android runs it while the person allows notification access, which is
 * also what lets an app see players. Notifications themselves are never read.
 */
class Listener : NotificationListenerService() {
    private val handler = Handler(Looper.getMainLooper())
    private val app get() = application as MusicApp
    private val manager by lazy { getSystemService(MediaSessionManager::class.java) }
    private val players = HashMap<MediaSession.Token, Player>()
    private val sessionsChanged = MediaSessionManager.OnActiveSessionsChangedListener { follow(it.orEmpty()) }

    override fun onListenerConnected() {
        val me = name(this)
        try {
            manager.addOnActiveSessionsChangedListener(sessionsChanged, me, handler)
            follow(manager.getActiveSessions(me))
            isConnected.value = true
            isStopped.value = false
            Awake.start(this)
            Watch.start(this)
            handler.removeCallbacks(look)
            lookedAt = 0
            look.run()
        } catch (_: SecurityException) { // Access was withdrawn at that very moment.
            isConnected.value = false
        }
    }

    override fun onListenerDisconnected() { end(); wake(this) }
    override fun onDestroy() { end(); super.onDestroy() }

    private fun end() {
        isConnected.value = false
        handler.removeCallbacks(look)
        manager.removeOnActiveSessionsChangedListener(sessionsChanged)
        players.values.toList().forEach { it.end() }
    }

    /**
     * Asks the players themselves every minute. Android tells an app what changes, but once it fails to deliver a single change,
     * it never sends that app another, and does not say so.
     */
    private val look = object : Runnable {
        override fun run() {
            if (!isConnected.value) return
            // This clock stands still while the phone sleeps, but not while the app is frozen.
            val now = SystemClock.uptimeMillis()
            val late = if (lookedAt == 0L) 0 else now - lookedAt - LOOK
            lookedAt = now
            if (late > FROZEN) clock().let { to -> app.scope.launch { app.history.keepPause(Pause(to - (late + LOOK) / 1000, to)) } }
            try { follow(manager.getActiveSessions(name(this@Listener))) } catch (_: SecurityException) { return }
            players.values.toList().forEach { it.look() }
            handler.postDelayed(this, LOOK)
        }
    }
    private var lookedAt = 0L

    private fun follow(controllers: List<MediaController>) {
        val tokens = controllers.map { it.sessionToken }.toSet()
        players.filterKeys { it !in tokens }.values.toList().forEach { it.end() }
        controllers.forEach { c -> if (c.sessionToken !in players) players[c.sessionToken] = Player(c).also(Player::begin) }
    }

    private inner class Player(private val controller: MediaController) : MediaController.Callback() {
        private val ear = Ear(::save)
        private val check = Runnable { ear.check(SystemClock.elapsedRealtime()); after() }

        fun begin() { controller.registerCallback(this, handler); hear() }
        fun end() {
            controller.unregisterCallback(this)
            handler.removeCallbacks(check)
            ear.stop(SystemClock.elapsedRealtime())
            players.remove(controller.sessionToken)
            show()
        }

        override fun onMetadataChanged(metadata: MediaMetadata?) = hear()
        override fun onPlaybackStateChanged(state: PlaybackState?) = hear()
        override fun onSessionDestroyed() = end()

        /** Catches up with the player. If it has moved on without a word, Android has stopped telling, so this signs up again. */
        fun look() {
            val playing = controller.playbackState?.state == PlaybackState.STATE_PLAYING
            val sound = sound(controller.packageName, controller.metadata)?.track
            if (playing != ear.playing || sound != null && (sound.title != ear.sound?.track?.title || sound.artist != ear.sound?.track?.artist)) {
                controller.unregisterCallback(this)
                controller.registerCallback(this, handler)
            }
            hear()
        }

        private fun hear() {
            val at = SystemClock.elapsedRealtime()
            val state = controller.playbackState
            val playing = state?.state == PlaybackState.STATE_PLAYING
            var sound = sound(controller.packageName, controller.metadata)
            if (sound != null && playing) app.scope.launch { app.history.addHeardApp(controller.packageName) }
            if (!app.history.settings.value.counts(controller.packageName)) sound = null
            ear.hear(sound, playing, position(state, at), at, clock())
            after()
        }

        private fun after() {
            handler.removeCallbacks(check)
            // A moment late rather than early, so that the song counts at the first check.
            ear.due?.let { handler.postDelayed(check, it + 50) }
            show()
        }

        fun now(): Playing? = ear.sound?.takeIf { ear.playing }?.let { Playing(it, ear.counted, ear.dueAt) }
    }

    private fun show() { app.playing.value = players.values.firstNotNullOfOrNull { it.now() } }

    private fun save(sound: Sound, started: Long, listened: Long) {
        app.scope.launch {
            app.history.heard(sound, started, listened)
            MusicWidget.redrawAll(app)
            LookUp.start(app)
            Gather.start(app)
        }
    }

    companion object {
        private const val LOOK = 60_000L
        /** How late a look is when the app must have been frozen. Being busy does not take this long. */
        private const val FROZEN = 120_000L
        private val isConnected = MutableStateFlow(false)
        internal var clock: () -> Long = { System.currentTimeMillis() / 1000 } // Tests supply a clock that keeps up with their own.
        /** Whether Android is running this now. */
        val connected: StateFlow<Boolean> = isConnected
        private val isStopped = MutableStateFlow(false)
        /** Access is allowed, but Android does not run this, not even when asked to. */
        val stopped: StateFlow<Boolean> = isStopped

        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        private val reviving = Mutex()
        /** How long Android gets to start this by itself. After an update it waits ten seconds before it tries. */
        internal var patience = 15_000L

        private fun name(context: Context) = ComponentName(context, Listener::class.java)
        fun allowed(context: Context) = context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)

        /** Makes sure that Android is listening, or starts again soon. */
        fun wake(context: Context) {
            if (!allowed(context)) { Awake.stop(context); return }
            Awake.start(context)
            if (!isConnected.value) scope.launch { revive(context.applicationContext) }
        }

        /** Waits for Android to start this, and has it start over if it does not. */
        suspend fun revive(context: Context) {
            if (!reviving.tryLock()) return // Already at it.
            try {
                if (starts() || !allowed(context)) return
                restart(context)
                isStopped.value = !starts() && allowed(context)
            } finally {
                reviving.unlock()
            }
        }
        private suspend fun starts() = withTimeoutOrNull(patience) { isConnected.first { it } } != null

        /**
         * Android ignores a request to start again unless the app had itself asked to be stopped, even if Android was the one that
         * stopped it. So this asks for both. Before Android 14 an app can only ask to be stopped while it is running, and there
         * the person has to turn access off and on.
         */
        fun restart(context: Context) {
            if (!allowed(context) || isConnected.value) return
            if (Build.VERSION.SDK_INT >= 34) runCatching { requestUnbind(name(context)) }
            runCatching { requestRebind(name(context)) }
        }

        /** Android's own screen for allowing or withdrawing access, most direct first. */
        fun screens(context: Context): List<Intent> = listOfNotNull(
            if (Build.VERSION.SDK_INT >= 30) Intent(ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, name(context).flattenToString()) else null,
            Intent(ACTION_NOTIFICATION_LISTENER_SETTINGS),
        )

        /** What a player shows as a song, or null if it is something else. */
        internal fun sound(player: String, m: MediaMetadata?): Sound? {
            if (m == null) return null
            fun text(vararg keys: String) = keys.firstNotNullOfOrNull { m.getString(it)?.trim()?.ifEmpty { null } }
            val title = text(MediaMetadata.METADATA_KEY_TITLE, MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            val artist = text(MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_ALBUM_ARTIST, MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
            if (!Ear.isMusic(title, artist, m.getString(MediaMetadata.METADATA_KEY_MEDIA_ID))) return null
            return Sound(Track(title!!, artist!!.removeSuffix(" - Topic"), text(MediaMetadata.METADATA_KEY_ALBUM)), m.getLong(MediaMetadata.METADATA_KEY_DURATION).coerceAtLeast(0), player, text(MediaMetadata.METADATA_KEY_ALBUM_ARTIST))
        }

        /** Where in the song the player is now, or -1 if it does not say. A player reports only now and then, so the time since is added. */
        internal fun position(s: PlaybackState?, at: Long): Long = when {
            s == null || s.position < 0 -> -1
            s.state == PlaybackState.STATE_PLAYING && s.lastPositionUpdateTime > 0 -> s.position + ((at - s.lastPositionUpdateTime).coerceAtLeast(0) * s.playbackSpeed).toLong()
            else -> s.position
        }
    }
}
