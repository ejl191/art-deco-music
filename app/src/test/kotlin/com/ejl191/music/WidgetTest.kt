package com.ejl191.music

import android.appwidget.AppWidgetManager
import android.graphics.Bitmap
import android.widget.ImageView
import com.ejl191.music.core.Sound
import com.ejl191.music.core.Track
import com.ejl191.music.ui.Clock
import com.ejl191.music.widget.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WidgetTest {
    private val app get() = RuntimeEnvironment.getApplication() as MusicApp
    private val renderer by lazy { WidgetRenderer(app) }
    private val facts by lazy {
        val l = Fixtures.library
        val recent = (l.plays.size - 1 downTo l.plays.size - 12).map { p -> Recent(l.song(p).name, l.song(p).artist!!, l.time(p)) }
        WidgetFacts(recent, listOf("Khruangbin" to 14, "Tyler, The Creator" to 9, "Local Band From Down the Street" to 7, "Björk" to 3, "Nina Simone" to 2, "The Cure" to 1), 36, Clock(Fixtures.today, false), Fixtures.today)
    }
    private val nothing by lazy { WidgetFacts(emptyList(), emptyList(), 0, Clock(Fixtures.today, false), Fixtures.today) }

    private fun draw(name: String, config: WidgetConfig, w: Float, h: Float, f: WidgetFacts = facts): Bitmap = renderer.render(f, config, w, h, 2f).also { b ->
        File("build/shots").mkdirs()
        File("build/shots/widget-$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun `renders at every size`() {
        val top = Contents.TOP
        assertEquals(640, draw("4x2", WidgetConfig(), 320f, 170f).width)
        draw("4x2-top", WidgetConfig(top), 320f, 170f)
        draw("4x1", WidgetConfig(), 320f, 70f)
        draw("4x1-top", WidgetConfig(top, Metal.SILVER), 320f, 70f)
        draw("2x2", WidgetConfig(metal = Metal.COPPER), 155f, 170f)
        draw("2x3-top", WidgetConfig(top, Metal.JADE), 155f, 260f)
        draw("4x4", WidgetConfig(metal = Metal.SILVER), 340f, 360f)
        draw("2x1", WidgetConfig(), 110f, 50f)
        draw("empty", WidgetConfig(), 320f, 170f, nothing)
    }

    @Test fun `opacity reaches the background`() {
        fun alpha(o: Float) = draw("opacity", WidgetConfig(opacity = o, frame = false), 320f, 170f).getPixel(636, 24) ushr 24
        assertEquals(255, alpha(1f))
        assertEquals(0, alpha(0f))
    }

    @Test fun `description says what is shown`() {
        assertEquals("Last played: Maria También by Khruangbin; \"Heroes\" by David Bowie; EARFQUAKE by Tyler, The Creator", WidgetRenderer.describe(facts, WidgetConfig()))
        assertTrue(WidgetRenderer.describe(facts, WidgetConfig(Contents.TOP)).startsWith("Top artists this week: Khruangbin, 14 plays"))
        assertEquals("No plays yet", WidgetRenderer.describe(nothing, WidgetConfig()))
    }

    @Test fun `a slow redraw never brings back an older play`() {
        val manager = AppWidgetManager.getInstance(app)
        val shadow = shadowOf(manager)
        val id = shadow.createWidget(MusicWidget::class.java, R.layout.widget)
        val now = System.currentTimeMillis() / 1000
        repeat(25) { i ->
            val others = List(3) { kotlin.concurrent.thread { MusicWidget.redraw(app, manager, id) } }
            app.history.heard(Sound(Track("Song $i", "Air", null), 200_000, "com.spotify.music"), now + i, 100_000)
            MusicWidget.redraw(app, manager, id)
            others.forEach { it.join() }
            val shown = shadow.getViewFor(id).findViewById<ImageView>(R.id.art).contentDescription
            assertTrue("Song $i is the latest, but the widget says $shown", shown.startsWith("Last played: Song $i by Air"))
        }
    }

    @Test fun `a widget on the home screen follows the history`() {
        val manager = AppWidgetManager.getInstance(app)
        val shadow = shadowOf(manager)
        val id = shadow.createWidget(MusicWidget::class.java, R.layout.widget)
        app.history.read((Fixtures.HEAD + Fixtures.line(System.currentTimeMillis() / 1000 - 60, "Air", "Sexy Boy")).byteInputStream(), "a.csv", 1)
        MusicWidget.redraw(app, manager, id)
        assertEquals("Last played: Sexy Boy by Air", shadow.getViewFor(id).findViewById<ImageView>(R.id.art).contentDescription)
        app.history.putWidget(id, WidgetConfig(Contents.TOP))
        MusicWidget.redraw(app, manager, id)
        assertEquals("Top artists this week: Air, 1 play", shadow.getViewFor(id).findViewById<ImageView>(R.id.art).contentDescription)
    }
}
