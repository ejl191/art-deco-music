package com.ejl191.music.core

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl

/** Album covers from the Cover Art Archive, which the Internet Archive and MusicBrainz run together. It needs no key. */
class Covers(private val http: Http, private val base: HttpUrl = "https://coverartarchive.org/".toHttpUrl()) {
    /** The front of an album as a picture 500 pixels wide, or null when there is none. [group] is MusicBrainz's ID for all editions of the album together. */
    suspend fun front(group: String): ByteArray? = try {
        http.bytes(base.newBuilder().addPathSegment("release-group").addPathSegment(group).addPathSegment("front-500").build())
    } catch (e: HttpException) {
        if (e.code == 404 || e.code == 400) null else throw e
    }
}
