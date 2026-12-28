package com.ejl191.music.core

import kotlinx.serialization.json.*
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.io.IOException

/** Something last.fm said that the person can act on. Shown as it is. */
class LastFmProblem(message: String) : IOException(message)

/** Exports someone's plays from last.fm as the CSV file that lastfm.ghan.nl/export makes, column for column. Needs a key from last.fm. */
class LastFm(private val http: Http, private val base: HttpUrl = "https://ws.audioscrobbler.com/2.0/".toHttpUrl(), pause: Long = 600) {
    enum class Kind(val label: String, internal val method: String, /** Name of the list in the answer, and the start of the file's name. */ val list: String) {
        PLAYS("Plays", "user.getRecentTracks", "recenttracks"), LOVED("Loved songs", "user.getLovedTracks", "lovedtracks")
    }

    /** last.fm allows two questions a second at most. */
    private val pace = Pace(pause)

    /** Writes what [user] played or loved since [from], or ever, up to [until], newest first. Times are seconds since 1970. Gives the number of songs written. */
    suspend fun export(kind: Kind, user: String, key: String, from: Long?, until: Long, out: Appendable, progress: (page: Int, pages: Int) -> Unit = { _, _ -> }): Int {
        out.append(HEADER)
        var count = 0
        var page = 1
        while (true) {
            val answer = ask(kind, user, key, from, until, page)[kind.list] ?: throw LastFmProblem(BROKEN)
            var older = false
            // A list of one comes as the one alone.
            for (t in answer["track"].let { if (it is JsonObject) listOf(it) else it.list() }) {
                val time = t["date"]["uts"].text()?.toLongOrNull() ?: continue // Playing right now, so not a play yet.
                if (time > until) continue
                if (from != null && time < from) { older = true; continue }
                val artist = t["artist"].let { it["#text"].text() ?: it["name"].text() }
                out.append(listOf("$time", t["date"]["#text"].text(), artist, t["artist"]["mbid"].text(), t["album"]["#text"].text(), t["album"]["mbid"].text(), t["name"].text(), t["mbid"].text()).joinToString(",", postfix = "\r\n") { "\"${it.orEmpty().replace("\"", "\"\"")}\"" })
                count++
            }
            val pages = answer["@attr"]["totalPages"].int() ?: 1
            progress(page, pages.coerceAtLeast(1))
            // Loved songs cannot be asked for by date, but the newest come first.
            if (page++ >= pages || older) return count
        }
    }

    private suspend fun ask(kind: Kind, user: String, key: String, from: Long?, until: Long, page: Int): JsonElement {
        pace.turn()
        val url = base.newBuilder().addQueryParameter("method", kind.method).addQueryParameter("user", user).addQueryParameter("api_key", key).addQueryParameter("format", "json").addQueryParameter("limit", "200").addQueryParameter("page", "$page")
        if (kind == Kind.PLAYS) { // A fixed end keeps the pages from shifting while new songs are played.
            if (from != null) url.addQueryParameter("from", "$from")
            url.addQueryParameter("to", "${until + 1}")
        }
        val answer = try {
            http.json(url.build())
        } catch (e: HttpException) {
            throw LastFmProblem(explain(runCatching { Json.parseToJsonElement(e.body) }.getOrNull(), e.code))
        }
        if (answer["error"].int() != null) throw LastFmProblem(explain(answer, 200))
        return answer
    }

    companion object {
        const val HEADER = "uts,utc_time,artist,artist_mbid,album,album_mbid,track,track_mbid\r\n"
        private const val BROKEN = "last.fm sent something this app does not understand. Try again later."

        private fun explain(answer: JsonElement?, status: Int): String = when (answer["error"].int()) {
            4, 10 -> "last.fm does not accept this key. Check that all of it was copied."
            26 -> "last.fm has suspended this key."
            6, 7 -> if (status == 404 || "user" in answer["message"].text().orEmpty().lowercase()) "last.fm does not know this name. Check how it is spelled." else BROKEN
            17 -> "This history is private. On last.fm, open Settings, then Privacy, and allow others to see your recent listening."
            29 -> "last.fm wants fewer questions for now. Try again in a few minutes."
            else -> if (status == 404) "last.fm does not know this name. Check how it is spelled." else "last.fm is having trouble. Try again in a few minutes."
        }
    }
}
