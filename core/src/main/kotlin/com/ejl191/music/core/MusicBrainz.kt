package com.ejl191.music.core

import kotlinx.serialization.json.JsonElement
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import kotlin.math.abs

/** Genres and song lengths from MusicBrainz, a free music database. It allows one request a second, so many are asked for at once. */
class MusicBrainz(private val http: Http, private val base: HttpUrl = "https://musicbrainz.org/ws/2/".toHttpUrl(), pause: Long = 1_100) {
    /** Something to look up. [id] is the app's own number for it, and [mbid] MusicBrainz's. */
    data class Wanted(val id: Int, val artist: String, val title: String = "", val mbid: String? = null)
    /** What MusicBrainz has on an artist. [mbid] is null when it has nothing. */
    data class Found(val genres: List<String>, val mbid: String?)

    private val pace = Pace(pause)
    private suspend fun search(what: String, query: String): JsonElement {
        pace.turn()
        return http.json(base.newBuilder().addPathSegment(what).addQueryParameter("query", query).addQueryParameter("limit", "100").addQueryParameter("fmt", "json").build())
    }

    /**
     * Genres and IDs for up to [ARTISTS] artists with an MBID, or [NAMES] without. An empty list means MusicBrainz has none.
     * An artist missing from the answer should be asked for again, by name or alone.
     */
    suspend fun artists(artists: List<Wanted>): Map<Int, Found> {
        if (artists.isEmpty()) return emptyMap()
        if (artists.all { it.mbid != null }) {
            val found = search("artist", "arid:(${artists.joinToString(" OR ") { it.mbid!! }})")["artists"].list().associateBy { it["id"].text() }
            return artists.mapNotNull { a -> found[a.mbid]?.let { a.id to Found(genresOf(it), a.mbid) } }.toMap()
        }
        val answer = search("artist", artists.joinToString(" OR ") { "artist:${quote(it.artist)}" })
        val found = answer["artists"].list()
        return artists.mapNotNull { a ->
            val name = Titles.fold(a.artist)
            // Several artists can share a name. The one people have described most is the likeliest.
            val best = found.filter { f -> Titles.fold(f["name"].text().orEmpty()) == name || f["aliases"].list().any { Titles.fold(it["name"].text().orEmpty()) == name } }
                .maxByOrNull { f -> f["tags"].list().sumOf { it["count"].int() ?: 0 } }
            when {
                best != null -> a.id to Found(genresOf(best), best["id"].text())
                artists.size == 1 || (answer["count"].int() ?: 0) <= found.size -> a.id to Found(emptyList(), null)
                else -> null // More matched than were sent, so this one may have been left out.
            }
        }.toMap()
    }

    /** Lengths in milliseconds for up to [RECORDINGS] songs with an MBID, or [TITLES] without. 0 means nobody knows. Missing ones as for [artists]. */
    suspend fun lengths(songs: List<Wanted>): Map<Int, Int> {
        if (songs.isEmpty()) return emptyMap()
        if (songs.all { it.mbid != null }) {
            val found = search("recording", "rid:(${songs.joinToString(" OR ") { it.mbid!! }})")["recordings"].list().associateBy { it["id"].text() }
            return songs.mapNotNull { s -> found[s.mbid]["length"].int()?.let { s.id to it } }.toMap()
        }
        val answer = search("recording", "(" + songs.joinToString(" OR ") { "(recording:${quote(Titles.clean(it.title))} AND artist:${quote(it.artist)})" } + ") AND status:official AND NOT secondarytype:live AND NOT comment:live")
        val found = answer["recordings"].list()
        return songs.mapNotNull { s ->
            val title = Titles.fold(Titles.clean(s.title))
            val matches = found.filter { r -> Titles.fold(Titles.clean(r["title"].text().orEmpty())) == title && r["artist-credit"].list().any { Titles.sameArtist(it["name"].text().orEmpty(), s.artist) } }
                .mapNotNull { r -> r["length"].int()?.takeIf { it > 0 }?.let { it to r["releases"].list().size.coerceAtLeast(1) } }
            when {
                matches.isNotEmpty() -> s.id to usual(matches)
                songs.size == 1 || (answer["count"].int() ?: 0) <= found.size -> s.id to 0
                else -> null
            }
        }.toMap()
    }

    companion object {
        const val ARTISTS = 80
        const val NAMES = 8
        const val RECORDINGS = 80
        const val TITLES = 5

        /** The length that the most releases agree on, give or take three seconds. Pairs are length and number of releases. */
        internal fun usual(lengths: List<Pair<Int, Int>>): Int {
            fun agreement(ms: Int) = lengths.filter { abs(it.first - ms) <= 3_000 }.sumOf { it.second }
            return lengths.maxWith(compareBy({ agreement(it.first) }, { it.second })).first
        }

        /** Every genre MusicBrainz recognizes. Its tags also hold countries, moods and private notes, which are not wanted here. */
        private val known: Set<String> by lazy { MusicBrainz::class.java.getResourceAsStream("/genres.txt")!!.bufferedReader().readLines().toSet() }

        /** Up to three genres, best supported first. Those with far fewer votes than the first are left out. */
        internal fun genresOf(artist: JsonElement?): List<String> {
            val votes = artist["tags"].list().mapNotNull { t -> t["name"].text()?.lowercase()?.takeIf { it in known }?.let { it to (t["count"].int() ?: 0) } }.filter { it.second > 0 }.sortedByDescending { it.second }
            return votes.filter { it.second * 4 >= votes[0].second }.take(3).map { it.first }
        }

        private fun quote(s: String) = "\"${s.replace("\\", "\\\\").replace("\"", "\\\"")}\""
    }
}
