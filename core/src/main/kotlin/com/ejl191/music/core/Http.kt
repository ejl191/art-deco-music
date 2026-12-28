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
    /** Gets [url], or sends it [post] if there is one. With [once], a failure is not tried again. */
    suspend fun json(url: HttpUrl, post: String? = null, once: Boolean = false): JsonElement {
        val body = if (once) fetch(url, post) else retrying { fetch(url, post) }
        return try {
            Json.parseToJsonElement(body.decodeToString())
        } catch (e: IllegalArgumentException) {
            throw IOException("${url.host} returned unreadable data", e)
        }
    }

    private suspend fun retrying(work: suspend () -> ByteArray): ByteArray {
        for (wait in retryDelays) {
            try {
                return work()
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                if (e is HttpException && e.code !in BUSY || e is UnknownHostException) throw e // Without a connection, waiting a few seconds rarely helps.
            }
            delay(wait)
        }
        return work()
    }

    private suspend fun fetch(url: HttpUrl, post: String?): ByteArray {
        // These services ask apps to name themselves. This names the app, never the person.
        val request = Request.Builder().url(url).header("User-Agent", "DecoMusic/1.0 (Android; personal listening history)").header("Accept", "application/json")
            .apply { if (post != null) post(post.toRequestBody("application/json".toMediaType())) }.build()
        return suspendCancellableCoroutine { cont ->
            val call = client.newCall(request)
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) = cont.resumeWithException(e)
                override fun onResponse(call: Call, response: Response) {
                    runCatching { response.use { if (!it.isSuccessful) throw HttpException(it.code, url.host, it.peekBody(4_096).string()); it.body!!.bytes() } }.fold(cont::resume, cont::resumeWithException)
                }
            })
        }
    }

    private companion object { val BUSY = setOf(429, 500, 502, 503, 504) }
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
