package com.ejl191.music.core

import java.text.Normalizer
import java.util.Locale

/** Decides which titles are the same song, and prepares text for searching and sorting. */
object Titles {
    private val YEAR = Regex("(19|20)\\d\\d")
    private val ORDINAL = Regex("\\d+(st|nd|rd|th)")
    /** Words that say how a recording was packaged, not which performance it is. */
    private val PACKAGING = setOf(
        "remaster", "remastered", "remasterd", "remastering", "digital", "digitally", "mono", "stereo", "deluxe", "super", "expanded", "anniversary",
        "special", "collector's", "collectors", "legacy", "edition", "version", "bonus", "track", "tracks", "album", "reissue", "original", "mix", "the", "in", "and", "&",
    )
    /** At least one of these must be there, so that "(Original Mix)" and "(Special Version)" are left alone. */
    private val TELLING = setOf("remaster", "remastered", "remasterd", "remastering", "mono", "stereo", "deluxe", "expanded", "anniversary", "reissue", "bonus", "collector's", "collectors", "legacy", "album")
    private val TAIL = Regex("""^(.+)(?:\s*[(\[]([^()\[\]]*)[)\]]|\s[-–—]\s+([^()\[\]]*?))\s*$""")
    private val PARTS = Regex("\\s*[/;,]\\s*")
    private val SPACES = Regex("\\s+")

    private fun plain(s: String) = s.replace('’', '\'').replace('‘', '\'').replace('“', '"').replace('”', '"').replace('‐', '-').replace(SPACES, " ").trim()

    private fun isPackaging(part: String): Boolean {
        val words = plain(part).lowercase(Locale.ROOT).split(' ').filter { it.isNotEmpty() && it != "-" }
        return words.any { it in TELLING } && words.all { it in PACKAGING || YEAR.matches(it) || ORDINAL.matches(it) }
    }

    /**
     * The title without remaster, mono, stereo and deluxe labels. Anything else in the label stays, so "Song - Live / 2009
     * Remaster" becomes "Song - Live", which is still a different performance from "Song".
     */
    fun clean(title: String): String {
        var s = title.trim()
        var stripped = false
        while (true) {
            val m = TAIL.find(s) ?: return s
            val inBrackets = m.groups[2] != null
            val label = (m.groups[2] ?: m.groups[3])!!.value
            val parts = label.split(PARTS)
            // "Song - 2011 - Remaster" leaves a year behind.
            val kept = parts.filterNot { isPackaging(it) || stripped && YEAR.matches(it.trim()) }
            if (kept.size == parts.size) return s
            if (kept.isNotEmpty()) return m.groupValues[1].trimEnd() + if (inBrackets) " (${kept.joinToString(", ")})" else " - ${kept.joinToString(", ")}"
            s = m.groupValues[1].trim()
            stripped = true
        }
    }

    /** Two titles with the same key are the same song. Capitals and curly quotes never matter, because last.fm ignores them too. */
    fun key(title: String, merge: Boolean): String = plain(if (merge) clean(title) else title).lowercase(Locale.ROOT)

    /** Whether two sources mean the same artist, when one may also list guests: "Daft Punk" and "Daft Punk, Pharrell Williams". */
    fun sameArtist(a: String, b: String): Boolean {
        if (a == b) return true
        val (short, long) = listOf(key(a, false), key(b, false)).sortedBy { it.length }
        return long == short || short.isNotEmpty() && long.startsWith(short) && GUESTS.any { long.startsWith(it, short.length) }
    }
    private val GUESTS = listOf(", ", " & ", " feat", " ft", " x ", ";", " with ", " and ")

    /** The main artist of a song on the phone, which may list guests as well. [known] says whether an artist is already in the library. */
    fun mainArtist(artist: String, albumArtist: String?, known: (String) -> Boolean): String {
        val full = artist.trim()
        if (known(full) || ", " !in full && ";" !in full) return full
        var end = full.length
        while (true) { // The longest known name wins, so "Tyler, The Creator, Kali Uchis" is not cut down to "Tyler".
            end = maxOf(full.lastIndexOf(", ", end - 1), full.lastIndexOf(';', end - 1))
            if (end <= 0) break
            full.substring(0, end).trim().takeIf(known)?.let { return it }
        }
        return albumArtist?.trim()?.takeIf { it.isNotEmpty() && sameArtist(it, full) } ?: full
    }

    private val GUEST_LABEL = Regex("""\s*[(\[](?:feat|ft|featuring|with)\b[^()\[\]]*[)\]]|\s+(?:feat|ft|featuring)\b\.?\s.*$""", RegexOption.IGNORE_CASE)
    /** The title without packaging labels and without guests, which sources write in different ways. */
    fun bare(title: String): String = clean(title).let { t -> t.replace(GUEST_LABEL, "").trim().ifEmpty { t } }

    /** The first artist where several are listed. This also cuts names such as "Tyler, The Creator", so compare what it finds with the full name. */
    fun lead(artist: String): String = GUESTS.mapNotNull { artist.indexOf(it, 1, ignoreCase = true).takeIf { i -> i > 0 } }.minOrNull()?.let { artist.take(it).trim() } ?: artist

    private val LETTERS = mapOf('ø' to "o", 'æ' to "ae", 'œ' to "oe", 'ł' to "l", 'đ' to "d", 'ð' to "d", 'þ' to "th", 'ß' to "ss", 'ı' to "i")

    /** Lowercase letters and digits only, without accents. "Beyoncé" and "beyonce" fold alike, and so do "Don't" and "dont". */
    fun fold(text: String): String {
        val out = StringBuilder(text.length)
        for (c in Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD)) when {
            LETTERS[c] != null -> out.append(LETTERS[c])
            c.isLetterOrDigit() -> out.append(c)
            Character.getType(c) == Character.NON_SPACING_MARK.toInt() || c in "'’‘.`´" -> Unit
            out.isNotEmpty() && out.last() != ' ' -> out.append(' ')
        }
        // Names such as "!!!" and "÷" have no letters at all, so they keep their signs.
        return out.trimEnd().toString().ifEmpty { text.trim().lowercase(Locale.ROOT) }
    }

    /** What a search looks through. The second copy, without spaces, lets "acdc" find "AC/DC". */
    fun searchable(vararg texts: String?): String = texts.filterNotNull().joinToString("\n") { t -> fold(t).let { f -> if (' ' in f) "$f\n${f.replace(" ", "")}" else f } }

    /** For sorting by name: skips a leading "The" and any opening punctuation. */
    fun sortable(name: String): String = fold(name).let { if (it.startsWith("the ")) it.drop(4) else it }

    /** Splits a search into words. Words in quotes stay together. */
    fun words(query: String): List<String> = Regex("\"([^\"]+)\"?|(\\S+)").findAll(query.replace('“', '"').replace('”', '"'))
        .map { m -> fold(m.groupValues[1].ifEmpty { m.groupValues[2] }) }.filter { it.isNotEmpty() && it != "\"" }.toList()
}
