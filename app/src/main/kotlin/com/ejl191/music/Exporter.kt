package com.ejl191.music

import android.net.Uri
import com.ejl191.music.core.LastFm
import com.ejl191.music.core.LastFmProblem
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.Serializable
import java.io.File
import java.io.IOException
import java.net.UnknownHostException
import java.time.LocalDate
import java.time.ZoneId

/** What the person last entered on the export page. [days] back, or null for everything. */
@Serializable
data class ExportForm(val name: String = "", val key: String = "", val days: Int? = 7, val kind: LastFm.Kind = LastFm.Kind.PLAYS) {
    /** The first day that is included. Yesterday is one day back. */
    fun since(today: LocalDate): LocalDate? = days?.let { today.minusDays(it.toLong()) }
}

/** An export that is ready. [name] is what the export site would call the file. */
class Exported(val form: ExportForm, val since: LocalDate?, val count: Int, val name: String, val file: File)

/** How an export is going. */
data class ExportState(val busy: Boolean = false, val page: Int = 0, val pages: Int = 0, val ready: Exported? = null, val problem: String? = null)

/** Exports from last.fm to a file, which can then be added to the library or saved. Goes on when the screen closes. */
class Exporter(private val app: MusicApp) {
    val state = MutableStateFlow(ExportState())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    fun start(form: ExportForm, today: LocalDate, now: Long) {
        val before = job
        state.value = ExportState(busy = true)
        job = scope.launch {
            before?.cancelAndJoin() // It may still be closing the file.
            val since = form.since(today)
            val file = File(app.cacheDir, "export.csv")
            val done = try {
                val part = File(app.cacheDir, "export.part") // A finished export may still be on its way into the library.
                val count = part.bufferedWriter().use { out ->
                    app.lastFm.export(form.kind, form.name, form.key, since?.atStartOfDay(ZoneId.systemDefault())?.toEpochSecond(), now, out) { page, pages -> if (isActive) state.value = ExportState(true, page, pages) }
                }
                if (!part.renameTo(file)) throw IOException("Could not keep the export")
                ExportState(ready = Exported(form, since, count, "${form.kind.list}-${form.name}-${newest(file) ?: now}.csv", file))
            } catch (e: CancellationException) {
                throw e
            } catch (e: LastFmProblem) {
                ExportState(problem = e.message)
            } catch (_: UnknownHostException) {
                ExportState(problem = "There is no connection. Check it and try again.")
            } catch (_: IOException) {
                ExportState(problem = "The export did not finish. Check the connection and that the phone has free space, then try again.")
            }
            ensureActive() // Stopped at the last moment.
            state.value = done
        }
    }

    fun stop() { job?.cancel(); state.value = ExportState() }

    /** Adds what was exported to the library. The outcome is in [MusicApp.reading]. */
    fun add() {
        val ready = state.value.ready ?: return
        app.read({ if (ready.form.days == null) "last.fm export, everything" else "last.fm export, ${if (ready.form.days == 1) "1 day" else "${ready.form.days} days"} back" }, "Nothing new. Every play was already here.") { ready.file.inputStream() }
    }

    /** Copies what was exported to [to]. */
    fun write(to: Uri): Int {
        val ready = state.value.ready ?: throw IOException("Nothing to save")
        (app.contentResolver.openOutputStream(to, "wt") ?: throw IOException("No file")).use { out -> ready.file.inputStream().use { it.copyTo(out) } }
        return ready.count
    }

    private fun newest(file: File): Long? = file.bufferedReader().use { it.readLine(); it.readLine() }?.removePrefix("\"")?.substringBefore('"')?.toLongOrNull()

    companion object {
        /** The last.fm name in a file that the export site made, to save typing it. */
        fun nameFrom(uploads: List<Upload>): String? = uploads.firstNotNullOfOrNull { Regex("""recenttracks-(.+)-\d+(?: ?\(\d+\))?\.csv""", RegexOption.IGNORE_CASE).matchEntire(it.name)?.groupValues?.get(1) }
    }
}
