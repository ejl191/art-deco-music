package com.ejl191.music.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

/** Art deco line art on a plain Canvas, so the app and the widget draw exactly the same shapes. */
object Glyphs {
    fun stroke(color: Int, width: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        style = Paint.Style.STROKE
        strokeWidth = width
    }

    fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }

    fun diamond(c: Canvas, cx: Float, cy: Float, r: Float, p: Paint) = c.drawPath(Path().apply {
        moveTo(cx, cy - r); lineTo(cx + r, cy); lineTo(cx, cy + r); lineTo(cx - r, cy); close()
    }, p)

    /** Rectangle with ziggurat-stepped corners. */
    fun steppedFrame(b: RectF, step: Float): Path = Path().apply {
        moveTo(b.left + 2 * step, b.top)
        lineTo(b.right - 2 * step, b.top); lineTo(b.right - 2 * step, b.top + step)
        lineTo(b.right - step, b.top + step); lineTo(b.right - step, b.top + 2 * step); lineTo(b.right, b.top + 2 * step)
        lineTo(b.right, b.bottom - 2 * step); lineTo(b.right - step, b.bottom - 2 * step)
        lineTo(b.right - step, b.bottom - step); lineTo(b.right - 2 * step, b.bottom - step); lineTo(b.right - 2 * step, b.bottom)
        lineTo(b.left + 2 * step, b.bottom); lineTo(b.left + 2 * step, b.bottom - step)
        lineTo(b.left + step, b.bottom - step); lineTo(b.left + step, b.bottom - 2 * step); lineTo(b.left, b.bottom - 2 * step)
        lineTo(b.left, b.top + 2 * step); lineTo(b.left + step, b.top + 2 * step)
        lineTo(b.left + step, b.top + step); lineTo(b.left + 2 * step, b.top + step)
        close()
    }
}
