package com.ejl191.music

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.ejl191.music.ui.Look
import com.ejl191.music.ui.Palette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime

class PaletteTest {
    private fun contrast(a: Color, b: Color): Float {
        val (dark, light) = listOf(a.luminance(), b.luminance()).sorted()
        return (light + 0.05f) / (dark + 0.05f)
    }

    @Test fun `text is readable in every palette`() {
        for (p in Palette.entries) {
            for (under in listOf(p.ground, p.panel)) for ((name, text) in listOf("accent" to p.accent, "ink" to p.ink, "muted" to p.muted, "warning" to p.warning)) {
                val c = contrast(text, under)
                assertTrue("${p.name} $name is only $c", c >= 4.5f)
            }
            assertTrue("${p.name} chosen chip", contrast(p.ink, p.line) >= 4.5f)
            assertTrue("${p.name} button", contrast(p.ground, p.accent) >= 4.5f)
        }
        // The undo button on the notice bar, which reverses the palette.
        for (p in Palette.entries) assertTrue(contrast(if (p.light) Palette.MIDNIGHT.accent else Palette.IVORY.accent, p.ink) >= 4.5f)
    }

    @Test fun `colors follow the clock unless one is chosen`() {
        fun at(hour: Int, look: Look = Look.CLOCK) = look.palette(LocalTime.of(hour, 0))
        assertEquals(listOf(Palette.MIDNIGHT, Palette.COPPER, Palette.IVORY, Palette.COPPER, Palette.MIDNIGHT), listOf(3, 7, 12, 18, 22).map(::at))
        assertEquals(Palette.COPPER, at(12, Look.COPPER))
    }
}
