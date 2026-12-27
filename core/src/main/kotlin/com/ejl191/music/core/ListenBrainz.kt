package com.ejl191.music.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.io.IOException
import kotlin.math.sqrt

/** An artist that people play along with another. [about] is a few words from MusicBrainz that tell namesakes apart, often empty. */
@Serializable
data class Similar(val mbid: String, val name: String, val about: String = "")

/** Similar artists from ListenBrainz, where people share what they play. By the makers of MusicBrainz, and it knows artists by the same IDs. */
class ListenBrainz(
    private val http: Http, private val labs: HttpUrl = "https://labs.api.listenbrainz.org/".toHttpUrl(), private val api: HttpUrl = "https://api.listenbrainz.org/1/".toHttpUrl(), pause: Long = 1_100,
) {
    private val pace = Pace(pause)

    /** Up to a hundred artists that people play in the same sitting as the artist [mbid], closest first. Empty when too few people play them. */
    suspend fun similar(mbid: String): List<Similar> {
        pace.turn()
        val answer = http.json(labs.newBuilder().addPathSegments("similar-artists/json").addQueryParameter("artist_mbids", mbid).addQueryParameter("algorithm", ALGORITHM).build())
        val found = answer.list().mapNotNull { a ->
            val id = a["artist_mbid"].text() ?: return@mapNotNull null
            // Names in brackets stand for things such as "[unknown]".
            val name = a["name"].text()?.takeIf { it.isNotBlank() && !it.startsWith("[") } ?: return@mapNotNull null
            if (id == mbid || id == VARIOUS) null else Similar(id, name, a["comment"].text().orEmpty()) to (a["score"].int() ?: 0)
        }.distinctBy { it.first.mbid }
        if (found.isEmpty()) return emptyList()
        return closest(found, try { listeners(found.map { it.first.mbid }) } catch (_: IOException) { emptyMap() })
    }

    /** How many people play each artist. */
    private suspend fun listeners(mbids: List<String>): Map<String, Int> {
        pace.turn()
        val answer = http.json(api.newBuilder().addPathSegments("popularity/artist").build(), buildJsonObject { put("artist_mbids", JsonArray(mbids.map(::JsonPrimitive))) }.toString(), once = true)
        return answer.list().mapNotNull { a -> a["total_user_count"].int()?.takeIf { it > 0 }?.let { a["artist_mbid"].text().orEmpty() to it } }.toMap()
    }

    companion object {
        /** The one that ListenBrainz uses on its own artist pages. */
        private const val ALGORITHM = "session_based_days_7500_session_300_contribution_5_threshold_10_limit_100_filter_True_skip_30"
        private const val VARIOUS = "89ad4ac3-39f7-470e-963a-56509c546377"

        /**
         * The service counts how often two artists are played together, so whoever is played by everyone comes out similar to everyone.
         * Weighing that against the number of [listeners] brings the ones that truly belong together to the top.
         */
        internal fun closest(found: List<Pair<Similar, Int>>, listeners: Map<String, Int>): List<Similar> {
            val usual = listeners.values.sorted().let { if (it.isEmpty()) 1 else it[it.size / 2] }
            return found.sortedByDescending { (a, score) -> score / sqrt((listeners[a.mbid] ?: usual).coerceAtLeast(FEW).toDouble()) }.map { it.first }
        }
        /** Below this many listeners, chance plays too large a part. */
        private const val FEW = 50
    }
}
