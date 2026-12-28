package com.ejl191.music.core

import org.junit.Assert.*
import org.junit.Test

/** The words here are made up. */
class PhraseTest {
    private val song = "A lamp on the stair,\nand a moth in the air\n\nDon't you wait by the harbor\nI'm goin' home to the café\n(Goin' home)\n\nThe moth and the lamp\nthey never could dance"
    private fun find(text: String, lyrics: String = song) = Phrase(text).find(Phrase.prepare(lyrics))
    private fun line(text: String) = find(text)?.let { m -> Phrase.lines(song).subList(m.from, m.to + 1).joinToString(" / ") }

    @Test fun `a phrase is found whatever its capitals, signs and accents`() {
        assertEquals("Don't you wait by the harbor", line("dont you wait"))
        assertEquals("I'm goin' home to the café", line("Home to the CAFE!"))
        assertTrue(find("lamp on the stair")!!.exact)
        assertEquals("It may run over a line", "A lamp on the stair, / and a moth in the air", line("stair and a moth"))
        assertEquals("and a moth in the air", line("moth in the a"))
        assertNull("Words start where they start", find("amp on"))
        assertNull(find("submarine"))
        assertNull(find("  ...  "))
    }

    @Test fun `small mistakes do not matter, but unrelated words do`() {
        assertEquals("I'm goin' home to the café", line("going home to a café"))
        assertFalse(find("going home to a café")!!.exact)
        assertEquals("A word too many", "Don't you wait by the harbor", line("don't you ever wait by the harbor"))
        assertEquals("One wrong word in four", "Don't you wait by the harbor", line("wait by the river"))
        assertNull("The words have to be close together", find("stair harbor dance"))
        assertNull(find("lamp cafe"))
        assertNull(find("wait for the river boat"))
    }

    @Test fun `the closest match has the best score`() {
        val whole = find("the harbor")!!.score
        val half = find("the harb")!!.score
        val near = find("wait at the harbor")!!.score
        assertTrue("$whole $half $near", whole > half && half > near)
        val straight = find("lamp and the old moth", "the lamp and the moth")!!.score
        val turned = find("lamp and the old moth", "the moth and the lamp")!!.score
        assertTrue("$straight $turned", straight > turned)
    }

    @Test fun `languages without spaces work too`() {
        assertEquals(Phrase.Match(1, 1, true, 900), find("ランプ", "夜の海\n青いランプの下"))
        assertNotNull(find("дом у моря", "Мой дом у моря"))
    }

    @Test fun `a large library is searched quickly`() {
        // Common words are far more common than others, as in real songs, so most songs have some of those typed.
        val common = "you i the to and me a my in it that on your we is be love dont no im all of for know so with just but like baby oh want got when up this what go can if now down do get never one there yeah out let".split(' ')
        val random = kotlin.random.Random(1)
        fun word() = if (random.nextInt(10) < 6) common[(common.size * random.nextDouble() * random.nextDouble()).toInt()] else "word${random.nextInt(20_000)}"
        val songs = List(5_000) { List(45) { List(7) { word() }.joinToString(" ") }.joinToString("\n") }
        for (typed in listOf("i want to be with you", "i just want to know what love is", "love")) {
            val p = Phrase(typed)
            repeat(2) { songs.forEach(p::find) }
            val began = System.nanoTime()
            val found = songs.count { p.find(it) != null }
            val ms = (System.nanoTime() - began) / 1_000_000
            println("5,000 songs searched for \"$typed\" in $ms ms, $found found")
            assertTrue("Took $ms ms", ms < 1_500)
        }
    }
}
