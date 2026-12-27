package com.ejl191.music

import com.ejl191.music.core.*
import kotlinx.serialization.Serializable
import java.io.IOException
import java.net.UnknownHostException
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/** An answer about similar artists, and when it came. */
@Serializable
data class KeptSimilar(val time: Long, val artists: List<Similar>)

/** A similar artist. [row] is what the person has played of them, or null when they are new. */
class Near(val artist: Similar, val row: Row?)

/** The page of artists similar to one. With neither [artists] nor a [problem], they are still being looked up. */
class Alike(val page: Page.Similar, val artists: List<Near>? = null, val problem: String? = null)

/** Finds artists similar to another, only when asked to, and remembers the answer for a month. Call from a background thread. */
class Explorer(private val app: MusicApp) {
    private val history get() = app.history

    /** The remembered answer, if there is one. */
    fun known(page: Page.Similar, now: Long): List<Similar>? = id(page)?.let(history::similar)?.takeIf { now - it.time < MONTH }?.artists

    /** Asks ListenBrainz, and first MusicBrainz where the artist's ID is not known yet. */
    suspend fun find(page: Page.Similar, now: Long): List<Similar> {
        val id = id(page)
        if (id != null) try {
            ask(id, now).let { if (it.isNotEmpty() || page.mbid != null) return it }
        } catch (e: HttpException) {
            if (e.code != 400 || page.mbid != null) throw e // An ID that came with a file can be wrong. The name may do better.
        }
        val better = try {
            app.brainz.artists(listOf(MusicBrainz.Wanted(0, page.name)))[0]?.mbid
        } catch (e: HttpException) {
            if (e.code == 400) null else throw e // A name made only of signs cannot be searched for.
        }
        if (better == null || better == id) return emptyList()
        history.learnedId(page.name, better)
        return ask(better, now)
    }

    private fun id(page: Page.Similar) = page.mbid ?: history.artistId(page.name)

    private suspend fun ask(id: String, now: Long): List<Similar> = try {
        app.listens.similar(id).also { if (it.isNotEmpty()) history.keepSimilar(id, KeptSimilar(now, it)) }
    } catch (e: IOException) {
        history.similar(id)?.artists ?: throw e // An old answer is better than none.
    }

    companion object {
        private val MONTH = TimeUnit.DAYS.toMillis(30)

        /** Finds [similar] artists in the library. [names] are the library's artists by ID, for those who go by another name there. */
        fun match(similar: List<Similar>, library: Library, names: Map<String, String>, today: LocalDate): List<Near> {
            val rows = library.rows(Shelf.ARTISTS, Filter(), Order(Sort.PLAYS), today)
            val byKey = rows.associateBy { it.entry.key }
            // Hyphens and accents are often written differently. Of two that look alike, the most played one wins.
            val byLook = rows.asReversed().associateBy { Titles.fold(it.entry.name) } - ""
            return similar.map { a -> Near(a, names[a.mbid]?.let { byKey[Titles.key(it, false)] } ?: byKey[Titles.key(a.name, false)] ?: byLook[Titles.fold(a.name)]) }
        }

        fun explain(e: IOException) = when {
            e is UnknownHostException -> "There is no connection. Check it and try again."
            e is HttpException && (e.code == 429 || e.code >= 500) -> "The service is busy. Try again in a minute."
            else -> "The service could not be reached. Try again later."
        }
    }
}
