package com.ejl191.music.core

/** Something the person remembers from a song, perhaps not quite right, and where it is in the lyrics. */
class Phrase(text: String) {
    private val phrase = Titles.fold(text).trim()
    private val words = phrase.split(' ').filter(String::isNotEmpty).take(MOST)
    val isEmpty = phrase.none(Char::isLetterOrDigit)

    /** [from] and [to] count the lines that are not blank. [exact] when the words are there as given. A higher [score] is a better match. */
    data class Match(val from: Int, val to: Int, val exact: Boolean, val score: Int)

    /** How many of the words have to be there, close together. One in four may be wrong. */
    private val needed = words.size - words.size / 4
    /** The start of each word, which is there however the word ends. */
    private val starts = words.map { if (it.length > 4) it.take(maxOf(4, it.length - 2)) else it }

    /** Looks in lyrics prepared by [prepare]. The last word may still be half typed. */
    fun find(lyrics: String): Match? {
        if (isEmpty) return null
        val flat = lyrics.replace('\n', ' ')
        fun match(from: Int, to: Int, exact: Boolean, score: Int): Match { val first = lyrics.lines(0, from); return Match(first, first + lyrics.lines(from, to), exact, score) }
        var at = flat.indexOf(phrase)
        var half = -1
        while (at >= 0) {
            val end = at + phrase.length
            // Chinese and Japanese put no spaces between words.
            if (at == 0 || !flat[at - 1].isLetterOrDigit() || phrase[0] >= '\u2E80') if (end == flat.length || !flat[end].isLetterOrDigit()) return match(at, end, true, 1_000) else if (half < 0) half = at
            at = flat.indexOf(phrase, at + 1)
        }
        if (half >= 0) return match(half, half + phrase.length, true, 900)
        if (words.size < 2 || starts.count { it in flat } < needed) return null

        // Every place where one of the words is sung: which word in the song it is, where it is, and which typed words it can be.
        val most = flat.length / 2 + 1
        val number = IntArray(most); val begins = IntArray(most); val ends = IntArray(most); val can = IntArray(most)
        var hits = 0
        var n = 0
        var i = 0
        while (i < flat.length) {
            while (i < flat.length && flat[i] == ' ') i++
            if (i == flat.length) break
            val begin = i
            while (i < flat.length && flat[i] != ' ') i++
            val which = alike(flat, begin, i)
            if (which != 0) { number[hits] = n; begins[hits] = begin; ends[hits] = i; can[hits] = which; hits++ }
            n++
        }
        // The best stretch of about as many words as were typed.
        val room = words.size + 2 + words.size / 3
        var top = Int.MIN_VALUE
        var topFrom = 0
        var topTo = 0
        for (from in 0..hits - needed) if (number[from + needed - 1] - number[from] < room) {
            var used = 0
            var count = 0
            var inOrder = 0
            var last = -1
            var to = from
            var h = from
            while (h < hits && number[h] - number[from] < room) {
                val free = can[h] and used.inv()
                if (free != 0) {
                    val later = free and (-1 shl last + 1)
                    val w = Integer.numberOfTrailingZeros(if (later != 0) later else free)
                    used = used or (1 shl w)
                    count++
                    if (w > last) inOrder++
                    last = w
                    to = h
                }
                h++
            }
            val score = count * 20 + inOrder * 5 - (number[to] - number[from] + 1 - count) - (words.size - count) * 20
            if (count >= needed && score > top) { top = score; topFrom = begins[from]; topTo = ends[to] }
        }
        return if (top == Int.MIN_VALUE) null else match(topFrom, topTo, false, top)
    }

    /**
     * The typed words that the one at [begin] can be, as bits. "Goin" is as good as "going", and "love" as "loved". The last typed
     * word may only have begun.
     */
    private fun alike(sung: String, begin: Int, end: Int): Int {
        var bits = 0
        val length = end - begin
        for (w in words.indices) {
            val typed = words[w]
            if (typed[0] != sung[begin]) continue
            val gap = length - typed.length
            val same = when {
                gap == 0 || w == words.lastIndex && gap > 0 && typed.length >= 2 -> typed.length
                gap in 1..2 && typed.length >= 4 -> typed.length
                gap in -2..-1 && length >= 4 -> length
                else -> continue
            }
            if (sung.regionMatches(begin, typed, 0, same)) bits = bits or (1 shl w)
        }
        return bits
    }

    companion object {
        private const val MOST = 16
        private fun String.lines(from: Int, to: Int): Int { var n = 0; for (i in from until to) if (this[i] == '\n') n++; return n }

        /** The lines of [lyrics] that a [Match] counts. */
        fun lines(lyrics: String): List<String> = lyrics.lines().filter(String::isNotBlank)
        /** Lyrics in the form that [find] looks through: letters and digits only, one line for each of [lines]. */
        fun prepare(lyrics: String): String = lines(lyrics).joinToString("\n") { Titles.fold(it).trim() }
    }
}
