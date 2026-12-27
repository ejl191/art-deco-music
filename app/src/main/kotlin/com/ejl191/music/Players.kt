package com.ejl191.music

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import com.ejl191.music.core.Ear

/** The other apps on this phone that play music. */
object Players {
    /** Installed players, best known first, then anything else that has been [heard]. */
    fun find(context: Context, heard: Set<String>): List<PlayerApp> {
        val packages = context.packageManager
        fun label(id: String) = runCatching { packages.getApplicationLabel(packages.getApplicationInfo(id, 0)).toString() }.getOrNull()
        val installed = packages.queryIntentServices(Intent("android.media.browse.MediaBrowserService"), 0).map { it.serviceInfo.packageName }.toSet() + listOf("com.spotify.music", "com.google.android.apps.youtube.music").filter { label(it) != null }
        val known = Ear.PLAYERS.keys.filter { it in installed || it in heard }
        return known.map { PlayerApp(it, label(it) ?: Ear.PLAYERS.getValue(it), true) } + (heard - known.toSet()).map { PlayerApp(it, label(it) ?: it, false) }.sortedBy { it.name.lowercase() }
    }

    /** Ways to play a song in the chosen app, or an artist when [title] is empty, best first. */
    fun listen(where: ListenIn, title: String, artist: String): List<Intent> {
        val words = "$title $artist".trim()
        val address = Uri.encode(words)
        fun view(link: String) = Intent(Intent.ACTION_VIEW, Uri.parse(link))
        return when (where) {
            ListenIn.SPOTIFY -> listOf(view("spotify:search:$address").setPackage("com.spotify.music"), view("https://open.spotify.com/search/$address"))
            ListenIn.YOUTUBE_MUSIC -> listOf(view("https://music.youtube.com/search?q=$address").setPackage("com.google.android.apps.youtube.music"), view("https://music.youtube.com/search?q=$address"))
            ListenIn.PHONE -> listOf(
                Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).putExtra(MediaStore.EXTRA_MEDIA_FOCUS, if (title.isEmpty()) MediaStore.Audio.Artists.ENTRY_CONTENT_TYPE else "vnd.android.cursor.item/audio")
                    .apply { if (title.isNotEmpty()) putExtra(MediaStore.EXTRA_MEDIA_TITLE, title) }.putExtra(MediaStore.EXTRA_MEDIA_ARTIST, artist).putExtra(SearchManager.QUERY, words),
            )
        }
    }
}
