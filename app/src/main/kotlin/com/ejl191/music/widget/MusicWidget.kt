package com.ejl191.music.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.RemoteViews
import com.ejl191.music.MainActivity
import com.ejl191.music.MusicApp
import com.ejl191.music.R
import kotlinx.coroutines.launch

/** Redrawn after every new play, and every half hour so that times and the week stay right. */
class MusicWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = later(context) { ids.forEach { redraw(context, manager, it) } }
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = later(context) { redraw(context, manager, id) }
    override fun onDeleted(context: Context, ids: IntArray) = later(context) { ids.forEach((context.applicationContext as MusicApp).history::removeWidget) }

    /** Android allows a broadcast ten seconds, but none of the screen's own time. */
    private fun later(context: Context, work: () -> Unit) {
        val pending: PendingResult? = goAsync()
        (context.applicationContext as MusicApp).scope.launch { try { work() } finally { pending?.finish() } }
    }

    companion object {
        /** Call from a background thread. */
        fun redrawAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            manager.getAppWidgetIds(ComponentName(context, MusicWidget::class.java)).forEach { redraw(context, manager, it) }
        }

        /** One at a time: of two at once, the one that read the history first could finish last and put old plays back. */
        @Synchronized
        fun redraw(context: Context, manager: AppWidgetManager, id: Int) {
            val history = (context.applicationContext as MusicApp).history
            val config = history.widget(id)
            val facts = WidgetFacts.of(history, context)
            val renderer = WidgetRenderer(context)
            val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val o = manager.getAppWidgetOptions(id)
            // Two bitmaps travel in one update, so cap the density to stay inside the system's limit.
            val scale = context.resources.displayMetrics.density.coerceAtMost(3f)
            fun views(widthKey: String, heightKey: String): RemoteViews {
                val w = o.getInt(widthKey).takeIf { it > 0 } ?: 320
                val h = o.getInt(heightKey).takeIf { it > 0 } ?: 160
                return RemoteViews(context.packageName, R.layout.widget).apply {
                    setImageViewBitmap(R.id.art, renderer.render(facts, config, w.toFloat(), h.toFloat(), scale))
                    setContentDescription(R.id.art, WidgetRenderer.describe(facts, config))
                    setOnClickPendingIntent(R.id.art, open)
                }
            }
            val portrait = views(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
            val landscape = views(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
            manager.updateAppWidget(id, RemoteViews(landscape, portrait))
        }
    }
}
