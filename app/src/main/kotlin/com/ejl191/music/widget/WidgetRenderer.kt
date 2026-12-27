package com.ejl191.music.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import android.text.format.DateFormat
import androidx.core.content.res.ResourcesCompat
import com.ejl191.music.History
import com.ejl191.music.R
import com.ejl191.music.Recent
import com.ejl191.music.plays
import com.ejl191.music.ui.Clock
import com.ejl191.music.ui.Glyphs
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

/** What a widget can show. The week is the last seven days, today included. */
class WidgetFacts(val recent: List<Recent>, val top: List<Pair<String, Int>>, val week: Int, val clock: Clock, val today: LocalDate) {
    /** When a play was, as short as it can be said: the time today, or else the day. */
    fun moment(p: Recent) = clock.day(p.time).let { if (it == "Today") clock.time(p.time) else it }

    companion object {
        fun of(history: History, context: Context, today: LocalDate = LocalDate.now()): WidgetFacts {
            val from = today.minusDays(6).atStartOfDay(ZoneId.systemDefault()).toEpochSecond()
            return WidgetFacts(history.recent(12), history.top(from, 12), history.countSince(from), Clock(today, DateFormat.is24HourFormat(context)), today)
        }
    }
}

/** Paints the widget. The home screen and the customizer preview both use this. */
class WidgetRenderer(context: Context) {
    private val marquee = font(context, R.font.limelight)
    private val body = font(context, R.font.josefin_sans_600)
    private fun font(c: Context, id: Int) = ResourcesCompat.getFont(c, id) ?: Typeface.DEFAULT

    /** Sizes are in dp; [scale] is pixels per dp. */
    fun render(facts: WidgetFacts, config: WidgetConfig, w: Float, h: Float, scale: Float): Bitmap {
        val bitmap = Bitmap.createBitmap((w * scale).roundToInt().coerceAtLeast(1), (h * scale).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val c = Canvas(bitmap)
        c.scale(scale, scale)
        val metal = config.metal.color
        val outline = Glyphs.steppedFrame(RectF(1f, 1f, w - 1f, h - 1f), 5f)
        c.drawPath(outline, Glyphs.fill(MIDNIGHT).apply { alpha = (config.opacity * 255).roundToInt() })
        if (config.frame) {
            c.drawPath(outline, Glyphs.stroke(metal, 1.2f))
            c.drawPath(Glyphs.steppedFrame(RectF(5f, 5f, w - 5f, h - 5f), 5f), Glyphs.stroke(metal, 0.6f).apply { alpha = 130 })
        }

        val pad = 16f
        val top = config.contents == Contents.TOP
        val empty = if (top) facts.top.isEmpty() else facts.recent.isEmpty()
        val title = if (top) "This Week" else "Recent Plays"
        // A low widget has no room for a title, only for its first line or two.
        val headed = h >= 96f
        var y = pad
        if (headed) {
            c.drawText(title, w / 2, pad + 13f, paint(marquee, 15f, metal, Paint.Align.CENTER))
            val line = pad + 22f
            c.drawLine(w / 2 - 50f, line, w / 2 - 9f, line, Glyphs.stroke(metal, 0.7f).apply { alpha = 150 })
            c.drawLine(w / 2 + 9f, line, w / 2 + 50f, line, Glyphs.stroke(metal, 0.7f).apply { alpha = 150 })
            Glyphs.diamond(c, w / 2, line, 3.5f, Glyphs.fill(metal))
            y = line + 8f
        }
        val room = h - y - pad + 4f
        if (empty) {
            c.drawText(if (top) "Nothing played yet" else "No plays yet", w / 2, y + room / 2 + 4f, paint(body, 13f, MUTED, Paint.Align.CENTER))
            return bitmap
        }
        val step = if (top) 25f else 34f
        val count = (room / step).toInt().coerceIn(1, if (top) facts.top.size else facts.recent.size)
        val each = (room / count).coerceAtMost(step * 1.25f)
        val from = y + (room - each * count) / 2
        val width = w - 2 * pad
        if (top) {
            val most = facts.top.first().second
            facts.top.take(count).forEachIndexed { i, (name, n) ->
                val base = from + i * each + each / 2 + 2f
                val figure = paint(body, 13f, IVORY, Paint.Align.RIGHT)
                c.drawText("%,d".format(n), w - pad, base, figure)
                c.drawText("${i + 1}", pad, base, paint(marquee, 13f, metal))
                text(c, name, pad + 20f, base, paint(body, 14f, IVORY), width - 28f - figure.measureText("%,d".format(n)))
                val bar = ((width - 20f) * n / most).coerceAtLeast(3f)
                c.drawRoundRect(RectF(pad + 20f, base + 5f, pad + 20f + bar, base + 7.5f), 1.25f, 1.25f, Glyphs.fill(metal))
            }
        } else facts.recent.take(count).forEachIndexed { i, p ->
            val base = from + i * each + each / 2 - 2f
            val figure = paint(body, 11f, MUTED, Paint.Align.RIGHT)
            val moment = facts.moment(p)
            c.drawText(moment, w - pad, base, figure)
            text(c, p.title, pad, base, paint(body, 14f, IVORY), width - figure.measureText(moment) - 10f)
            text(c, p.artist, pad, base + 13.5f, paint(body, 11f, MUTED), width)
            if (i > 0) c.drawLine(pad, base - 18f - (each - step) / 2, w - pad, base - 18f - (each - step) / 2, Glyphs.stroke(metal, 0.5f).apply { alpha = 90 })
        }
        return bitmap
    }

    private fun paint(face: Typeface, size: Float, ink: Int, alignment: Paint.Align = Paint.Align.LEFT) =
        TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { typeface = face; textSize = size; color = ink; textAlign = alignment }

    /** Long names end in an ellipsis. */
    private fun text(c: Canvas, s: String, x: Float, y: Float, p: TextPaint, max: Float) =
        c.drawText(TextUtils.ellipsize(s, p, max.coerceAtLeast(1f), TextUtils.TruncateAt.END).toString(), x, y, p)

    companion object {
        private const val MIDNIGHT = 0xFF0A0F1C.toInt()
        private const val IVORY = 0xFFF3EAD3.toInt()
        private const val MUTED = 0xFFB3AD9C.toInt()

        /** Spoken by screen readers in place of the picture. */
        fun describe(f: WidgetFacts, config: WidgetConfig): String = when {
            config.contents == Contents.TOP && f.top.isNotEmpty() -> "Top artists this week: " + f.top.take(3).joinToString { (name, n) -> "$name, ${plays(n)}" }
            config.contents == Contents.RECENT && f.recent.isNotEmpty() -> "Last played: " + f.recent.take(3).joinToString("; ") { "${it.title} by ${it.artist}" }
            else -> "No plays yet"
        }
    }
}
