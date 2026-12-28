package com.ejl191.music

import android.app.Application
import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import androidx.work.Configuration
import com.ejl191.music.core.Covers
import com.ejl191.music.core.Http
import com.ejl191.music.core.LastFm
import com.ejl191.music.core.ListenBrainz
import com.ejl191.music.core.LrcLib
import com.ejl191.music.core.MusicBrainz
import com.ejl191.music.core.Sound
import com.ejl191.music.core.UnreadableFile
import com.ejl191.music.widget.MusicWidget
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.IOException
import java.io.InputStream

/** A file on its way in, or what came of it. */
data class Reading(val busy: Boolean = false, val rows: Int = 0, val message: String? = null, val failed: Boolean = false)

/**
 * What the phone is playing now. [counted] once it has been saved. Until then [countsAt] is when that will happen if the song
 * plays on, in milliseconds since the phone started, or null for a song too short to count.
 */
data class Playing(val sound: Sound, val counted: Boolean, val countsAt: Long? = null)

class MusicApp : Application(), Configuration.Provider {
    override val workManagerConfiguration = Configuration.Builder().build()
    val history by lazy { History(this) }
    internal var brainz = MusicBrainz(Http()) // Tests point these at a local server.
    internal var listens = ListenBrainz(Http(retryDelays = listOf(2_000, 4_000)))

    /** Work that should finish even if the screen that asked for it closes. One thing at a time, in order. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    val reading = MutableStateFlow(Reading())
    val playing = MutableStateFlow<Playing?>(null)

    override fun onCreate() {
        super.onCreate()
        Listener.wake(this)
    }

    internal var lastFm = LastFm(Http())
    internal var lrcLib = LrcLib(Http(retryDelays = listOf(2_000, 4_000)))
    internal var covers = Covers(Http(retryDelays = listOf(2_000, 4_000)))
    val liner by lazy { Liner(this) }
    val words by lazy { Words(this) }
    val exporter by lazy { Exporter(this) }

    /** Reads a file of plays. The outcome is in [reading]. */
    fun read(file: Uri) = read({ runCatching { contentResolver.nameOf(file) }.getOrNull() }) { contentResolver.openInputStream(file) ?: throw IOException("No file") }

    fun read(named: () -> String?, nothing: String = "Nothing new in this file.", open: () -> InputStream) {
        if (reading.value.busy) return
        reading.value = Reading(busy = true)
        scope.launch {
            reading.value = try {
                val name = named()
                val added = open().use { history.read(it, name, System.currentTimeMillis()) { rows -> reading.value = Reading(true, rows) } }
                Reading(message = describe(added, nothing))
            } catch (e: UnreadableFile) {
                Reading(message = e.message, failed = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: OutOfMemoryError) {
                Reading(message = "This file is too large for this phone's memory. Nothing was added.", failed = true)
            } catch (e: Exception) {
                Reading(message = "The file could not be read. Nothing was added. Check that the phone has free space, then choose it again.", failed = true)
            }
            if (!reading.value.failed) { LookUp.start(this@MusicApp); Gather.start(this@MusicApp); MusicWidget.redrawAll(this@MusicApp) }
        }
    }

    private fun describe(a: Added, nothing: String): String = buildList {
        add(if (a.added == 0) nothing else "Added ${plays(a.added)}.")
        if (a.known > 0) add(if (a.known == 1) "1 play was already here." else "%,d plays were already here.".format(a.known))
        val left = a.result.undated + a.result.broken
        if (left > 0) add("Left out ${if (left == 1) "1 row" else "%,d rows".format(left)} with no date, song or artist.")
    }.joinToString(" ")

    private fun ContentResolver.nameOf(file: Uri): String? = query(file, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
}

fun plays(n: Int) = if (n == 1) "1 play" else "%,d plays".format(n)
