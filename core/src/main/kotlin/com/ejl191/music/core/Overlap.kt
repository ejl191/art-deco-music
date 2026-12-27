package com.ejl191.music.core

import kotlin.math.abs

/**
 * Finds plays in a file that are already in the library. A file repeats its own plays to the second. The phone and last.fm
 * can disagree by minutes about when the same play began, so those match when the song is the same and the times are close.
 *
 * Give [isNew] every play in the file, then ask [settle] for the ones it could not decide on the way.
 */
class Overlap(known: Sequence<Known>) {
    class Known(val time: Long, val title: String, val artist: String, /** Noted by this phone, not read from a file. */ val phone: Boolean)
    private class Slot(val time: Long, val artist: String, val phone: Boolean)

    private val slots = HashMap<String, MutableList<Slot>>()
    /** The same few thousand titles come up again and again. */
    private val keys = HashMap<String, MutableList<Slot>>()
    private fun slots(title: String) = keys.getOrPut(title) { slots.getOrPut(Titles.key(title, true)) { ArrayList(2) } }
    init { known.forEach { slots(it.title) += Slot(it.time, it.artist, it.phone) } }

    private class Pair(val play: Play, val slot: Slot) { val gap = abs(slot.time - play.time) }
    private val undecided = ArrayList<Play>()
    private val pairs = ArrayList<Pair>()

    /** Whether [p] is new, or null if the phone noted the same song at about that time. */
    fun isNew(p: Play): Boolean? {
        val list = slots(p.track.title)
        var near = false
        for (s in list) {
            if (abs(s.time - p.time) > (if (s.phone) NEAR else 0) || !Titles.sameArtist(s.artist, p.track.artist)) continue
            if (!s.phone) return false
            near = true
        }
        if (near) {
            list.forEach { s -> if (s.phone && abs(s.time - p.time) <= NEAR && Titles.sameArtist(s.artist, p.track.artist)) pairs += Pair(p, s) }
            undecided += p
        }
        list += Slot(p.time, p.track.artist, false) // The same second twice in one file is the same play twice.
        return if (near) null else true
    }

    /** The undecided plays that are new after all. The closest pairs are matched first, and each play the phone noted accounts for one in the file, so a song on repeat keeps every play. */
    fun settle(): List<Play> {
        val matched = HashSet<Slot>()
        val old = java.util.IdentityHashMap<Play, Boolean>()
        for (pair in pairs.sortedBy { it.gap }) if (pair.play !in old && matched.add(pair.slot)) old[pair.play] = true
        return undecided.filter { it !in old }
    }

    private companion object { const val NEAR = 10 * 60L }
}
