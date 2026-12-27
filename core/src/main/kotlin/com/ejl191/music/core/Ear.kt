package com.ejl191.music.core

/** What a player on the phone says it is playing. */
data class Sound(val track: Track, /** 0 when the player does not say. */ val lengthMs: Long, val app: String, val albumArtist: String? = null)

/**
 * Turns what one player reports into plays. A play counts by last.fm's rule, so counts continue as they were: the song is longer
 * than 30 seconds, and was heard for half its length or for four minutes, whichever comes first.
 *
 * Times passed as `at` are milliseconds on a clock that never jumps. [save] gets a play as soon as it counts, and again with the
 * same start time when more of it has been heard.
 */
class Ear(private val save: (Sound, startedAt: Long, listenedMs: Long) -> Unit) {
    var sound: Sound? = null
        private set
    private var started = 0L
    private var heard = 0L
    private var runningSince: Long? = null
    private var position = 0L
    private var positionAt = 0L
    private var saved = 0L

    val playing get() = runningSince != null
    /** Whether the current song has been saved as a play. */
    val counted get() = saved > 0

    /** [next] is null when the player clears its display, which many do for a moment between songs. [now] is seconds since 1970. */
    fun hear(next: Sound?, isPlaying: Boolean, positionMs: Long, at: Long, now: Long) {
        val was = sound
        val expected = position + if (playing) at - positionAt else 0
        settle(at)
        if (next != null) {
            val again = was != null && same(was, next) && positionMs in 0 until 5_000 && expected > positionMs + 10_000 && counts()
            if (was == null || !same(was, next) || again) {
                finish()
                sound = next
                heard = 0
                saved = 0
                started = now
            } else {
                // Players often fill in the album or the length a moment after the title.
                sound = next.copy(lengthMs = if (next.lengthMs > 0) next.lengthMs else was.lengthMs, track = next.track.copy(album = next.track.album ?: was.track.album), albumArtist = next.albumArtist ?: was.albumArtist)
            }
        }
        val go = isPlaying && next != null
        if (go && heard == 0L) started = now
        if (positionMs >= 0) { position = positionMs; positionAt = at }
        runningSince = if (go) at else null
        if (counts() && saved == 0L) keep()
    }

    /** Milliseconds of listening until the current song counts, or null when there is nothing to wait for. */
    val due: Long? get() = if (sound == null || !playing || saved > 0) null else needed()?.let { (it - heard).coerceAtLeast(0) }

    /** When the current song will count if it plays on, on the clock that `at` is read from, or null as for [due]. */
    val dueAt: Long? get() = due?.let { runningSince!! + it }

    /** Call when [due] has passed. */
    fun check(at: Long) { settle(at); if (playing) runningSince = at; if (counts() && saved == 0L) keep() }

    /** The player has gone. */
    fun stop(at: Long) { settle(at); runningSince = null; finish(); sound = null }

    private fun settle(at: Long) {
        val since = runningSince ?: return
        // A player that vanishes without a word would otherwise seem to play all night.
        val most = sound?.lengthMs?.takeIf { it > 0 } ?: UNKNOWN_MOST
        heard = (heard + (at - since).coerceAtLeast(0)).coerceAtMost(most)
    }

    private fun finish() { if (counts() && heard != saved) keep() }
    private fun keep() { saved = heard; save(sound!!, started, heard) }
    private fun counts() = needed()?.let { heard >= it } == true
    private fun needed(): Long? = sound?.lengthMs?.let { if (it <= 0) UNKNOWN_LEAST else if (it <= 30_000) null else minOf(it / 2, 240_000) }
    private fun same(a: Sound, b: Sound) = a.app == b.app && a.track.title.equals(b.track.title, true) && a.track.artist.equals(b.track.artist, true)

    companion object {
        private const val UNKNOWN_LEAST = 90_000L
        private const val UNKNOWN_MOST = 600_000L

        /** Whether this is a song at all, as opposed to an advertisement or a podcast. */
        fun isMusic(title: String?, artist: String?, mediaId: String?): Boolean = when {
            title.isNullOrBlank() || artist.isNullOrBlank() -> false
            mediaId != null && listOf(":episode:", ":ad:", ":show:").any { it in mediaId } -> false
            title.trim().equals("Advertisement", true) || title.trim().equals("Spotify", true) -> false
            else -> true
        }

        /** Players whose songs count from the start. The person can turn any other app on. */
        val PLAYERS = mapOf(
            "com.spotify.music" to "Spotify", "com.google.android.apps.youtube.music" to "YouTube Music", "com.apple.android.music" to "Apple Music",
            "com.amazon.mp3" to "Amazon Music", "com.aspiro.tidal" to "Tidal", "deezer.android.app" to "Deezer", "com.qobuz.music" to "Qobuz",
            "com.pandora.android" to "Pandora", "com.soundcloud.android" to "SoundCloud", "com.bandcamp.android" to "Bandcamp", "com.rhapsody" to "Napster",
            "com.clearchannel.iheartradio.controller" to "iHeart", "com.sec.android.app.music" to "Samsung Music", "com.maxmpz.audioplayer" to "Poweramp",
            "tv.plex.labs.plexamp" to "Plexamp", "com.foobar2000.foobar2000" to "foobar2000", "com.neutroncode.mp" to "Neutron",
            "org.oxycblt.auxio" to "Auxio", "code.name.monkey.retromusic" to "Retro Music", "org.fossify.musicplayer" to "Fossify Music Player",
        )
    }
}
