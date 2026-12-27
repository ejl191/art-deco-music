package com.ejl191.music.core

/** A song as a file or a player names it. The IDs are MusicBrainz's, where the source gives them. */
data class Track(val title: String, val artist: String, val album: String? = null, val titleId: String? = null, val artistId: String? = null)

/** One play. [time] is in seconds since 1970. Only plays noted by the phone know how long someone listened, and in which [app]. */
data class Play(val time: Long, val track: Track, val listenedMs: Int? = null, val lengthMs: Int? = null, val app: String? = null)

// What is stored, before songs are counted together. IDs are the database's.
class Artist(val id: Int, val name: String, val genres: List<String> = emptyList())
class Song(val id: Int, val artist: Int, val title: String, /** 0 when unknown. */ val lengthMs: Int = 0)
class Album(val id: Int, val artist: Int, val title: String)

/** Every play, oldest first, in plain arrays so that hundreds of thousands stay quick to sort. */
class Plays(
    val id: LongArray, val time: LongArray, /** Song IDs. */ val song: IntArray, /** Album IDs, or -1. */ val album: IntArray,
    /** Milliseconds, or -1 when not known. */ val listened: IntArray,
) {
    val size get() = time.size

    companion object {
        val NONE = Plays(LongArray(0), LongArray(0), IntArray(0), IntArray(0), IntArray(0))
    }
}
