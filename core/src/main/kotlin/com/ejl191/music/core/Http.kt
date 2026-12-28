package com.ejl191.music.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.*
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** [body] is the start of what came with it, which some services use to explain. */
class HttpException(val code: Int, host: String, val body: String = "") : IOException("$host returned HTTP $code")

class Http(
    private val client: OkHttpClient = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).callTimeout(25, TimeUnit.SECONDS).build(),
    /** Waits before each retry, in milliseconds. MusicBrainz is often busy for a few seconds. */
    private val retryDelays: List<Long> = listOf(2_000, 4_000, 8_000, 15_000),
) {
    /** Gets [url], or sends it [post] if there is one. With [once], a failure is not tried again. [page] is the app's own address, for services that insist on one. */
    suspend fun json(url: HttpUrl, post: String? = null, once: Boolean = false, page: String? = null): JsonElement {
        val body = if (once) fetch(url, post, page = page) else retrying(url) { fetch(url, post, page = page) }
        return try {
            Json.parseToJsonElement(body.decodeToString())
        } catch (e: IllegalArgumentException) {
            throw IOException("${url.host} returned unreadable data", e)
        }
    }

    /** Gets a file, such as a picture. */
    suspend fun bytes(url: HttpUrl): ByteArray = retrying(url) { fetch(url, null, "image/*") }

    /** When each host that asked for quiet may be asked again, on the clock of [now]. */
    private val quiet = ConcurrentHashMap<String, Long>()
    private fun now() = System.nanoTime() / 1_000_000
    private fun quietFor(url: HttpUrl) = quiet[url.host]?.let { it - now() } ?: 0

    private suspend fun retrying(url: HttpUrl, work: suspend () -> ByteArray): ByteArray {
        for (wait in retryDelays) {
            try {
                return work()
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                if (e is HttpException && e.code !in BUSY || e is UnknownHostException || quietFor(url) > PATIENCE) throw e // Without a connection, waiting a few seconds rarely helps.
            }
            delay(wait)
        }
        return work()
    }

    private suspend fun fetch(url: HttpUrl, post: String?, accept: String = "application/json", page: String? = null): ByteArray {
        val wait = quietFor(url)
        if (wait > PATIENCE) throw HttpException(429, url.host)
        delay(wait)
        // These services ask apps to name themselves. This names the app, never the person.
        val request = Request.Builder().url(url).header("User-Agent", "DecoMusic/1.0 (${listOfNotNull("Android; personal listening history", page).joinToString("; ")})").header("Accept", accept)
            .apply { if (post != null) post(post.toRequestBody("application/json".toMediaType())) }.build()
        return suspendCancellableCoroutine { cont ->
            val call = client.newCall(request)
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) = cont.resumeWithException(e)
                override fun onResponse(call: Call, response: Response) {
                    runCatching { response.use { if (it.isSuccessful) it.body!!.bytes() else throw refused(it, url) } }.fold(cont::resume, cont::resumeWithException)
                }
            })
        }
    }

    private fun refused(answer: Response, url: HttpUrl): HttpException {
        // A little more than asked for, so that phones told to wait together do not come back together.
        answer.header("Retry-After")?.toLongOrNull()?.let { quiet[url.host] = now() + (it * 1_000 * (1 + Math.random() * 0.3)).toLong() }
        return HttpException(answer.code, url.host, answer.peekBody(4_096).string())
    }

    private companion object {
        val BUSY = setOf(429, 500, 502, 503, 504)
        /** Longest wait that a person is kept for, in milliseconds. Anything longer is a problem to tell them about. */
        const val PATIENCE = 15_000L
    }
}

/** Keeps questions to a service at least [pause] milliseconds apart, whoever asks them. */
internal class Pace(private val pause: Long) {
    private var next = Long.MIN_VALUE
    suspend fun turn() = delay(synchronized(this) {
        val now = System.nanoTime() / 1_000_000
        val at = maxOf(now, next)
        next = at + pause
        at - now
    })
}

// Lenient accessors: fields are often missing or null.
internal operator fun JsonElement?.get(key: String): JsonElement? = (this as? JsonObject)?.get(key)
internal fun JsonElement?.list(): List<JsonElement> = (this as? JsonArray) ?: emptyList()
internal fun JsonElement?.int(): Int? = (this as? JsonPrimitive)?.let { it.intOrNull ?: it.contentOrNull?.toIntOrNull() }
internal fun JsonElement?.text(): String? = (this as? JsonPrimitive)?.contentOrNull
