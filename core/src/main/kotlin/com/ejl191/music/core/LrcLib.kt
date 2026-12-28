package com.ejl191.music.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import kotlin.math.abs

/** The words of a song. Empty for an instrumental. */
@Serializable
data class Lyrics(val text: String)

/** Lyrics from LRCLIB, a free service whose users write them down. It needs no key. */
class LrcLib(private val http: Http, private val base: HttpUrl = "https://lrclib.net/api/".toHttpUrl(), pause: Long = 500) {
    private val pace = Pace(pause)

    /** The lyrics of [title] by [artist], or null when nobody has added them. [lengthMs], or 0, helps to choose between recordings. */
    suspend fun lyrics(artist: String, title: String, lengthMs: Int): Lyrics? {
        // Asking for one song is far lighter than searching, and answers most of the time.
        val first = try { choose(listOf(ask("get", artist, title)), artist, title, 0) } catch (e: HttpException) { if (e.code == 404 || e.code == 400) null else throw e }
        if (first != null && first.text.isNotEmpty()) return first
        // The search wants every word it is given, so guests are left out of the title, and out of the artist if that finds nothing.
        for (who in listOf(artist, Titles.lead(artist)).distinct()) choose(ask("search", who, title).list(), who, title, lengthMs)?.let { return it }
        return first
    }

    private suspend fun ask(how: String, artist: String, title: String): JsonElement {
        pace.turn()
        return http.json(base.newBuilder().addPathSegment(how).addQueryParameter("track_name", Titles.bare(title)).addQueryParameter("artist_name", artist).build(), page = PAGE)
    }

    companion object {
        /** LRCLIB requires apps to say where they can be found. The address holds its owner's GitHub name, so no other service gets it. */
        private const val PAGE = "https://github.com/ejl191/art-deco-music"

        internal fun choose(found: List<JsonElement>, artist: String, title: String, lengthMs: Int): Lyrics? {
            val name = Titles.fold(Titles.clean(title))
            val bare = Titles.fold(Titles.bare(title))
            fun name(f: JsonElement) = f["trackName"].text().orEmpty()
            val same = found.filter { f -> Titles.fold(Titles.bare(name(f))) == bare && f["artistName"].text().orEmpty().let { Titles.sameArtist(it, artist) || Titles.fold(it) == Titles.fold(artist) } }
            fun gap(f: JsonElement): Int { val s = (f["duration"] as? JsonPrimitive)?.doubleOrNull; return if (s == null || lengthMs == 0) 0 else (abs(s - lengthMs / 1000.0) / 3).toInt() }
            val best = same.map { it to words(it) }.filter { it.second.isNotEmpty() }.minWithOrNull(compareBy({ Titles.fold(Titles.clean(name(it.first))) != name }, { gap(it.first) }))
            return when {
                best != null -> Lyrics(best.second)
                same.any { (it["instrumental"] as? JsonPrimitive)?.booleanOrNull == true } -> Lyrics("")
                else -> null
            }
        }

        private val TIMES = Regex("""\[\d+:\d+(?:[.:]\d+)?]\s?|<\d+:\d+(?:[.:]\d+)?>\s?""")
        private val ABOUT = Regex("""\[[a-z#]+:.*]""", RegexOption.IGNORE_CASE)

        /** Some songs only come with the time each line is sung, which is left out here. */
        private fun words(f: JsonElement): String {
            val text = f["plainLyrics"].text()?.takeIf(String::isNotBlank) ?: f["syncedLyrics"].text().orEmpty().lineSequence().filterNot { ABOUT.matches(it.trim()) }.joinToString("\n") { it.replace(TIMES, "") }
            return text.lines().joinToString("\n") { it.trim() }.replace(Regex("\n{3,}"), "\n\n").trim()
        }
    }
}
