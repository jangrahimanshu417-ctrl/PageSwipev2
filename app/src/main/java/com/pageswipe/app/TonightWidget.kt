package com.pageswipe.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews

// ---------------------------------------------------------------------------
// Home-screen widget "Tonight's pick": a classic AppWidgetProvider with RemoteViews.
// The app writes its current top recommendation (title, author, the honest "why"
// line it already shows) to SharedPreferences; the widget only displays it.
// ---------------------------------------------------------------------------

class TonightPickWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val views = TonightWidget.buildViews(context)
        appWidgetIds.forEach { id -> appWidgetManager.updateAppWidget(id, views) }
    }
}

object TonightWidget {
    private const val PREFS = "pageswipe_tonight_widget"
    private const val KEY_ID = "book_id"
    private const val KEY_TITLE = "title"
    private const val KEY_AUTHOR = "author"
    private const val KEY_WHY = "why"
    private const val REQUEST_OPEN = 4201

    /** Short "why" line from the recommendation's own reason text (first sentence, trimmed). */
    fun shortWhy(reason: String): String {
        val clean = stripMatchPrefix(reason).replace(Regex("\\s+"), " ").trim()
        if (clean.isEmpty()) return ""
        val first = clean.split(Regex("(?<=[.!?])\\s+")).firstOrNull().orEmpty().trim()
        val pick = if (first.length >= 24) first else clean
        return if (pick.length <= 140) pick else pick.take(137).trimEnd(' ', ',', ';', ':') + "…"
    }

    /** Saves the pick and refreshes any widgets on the home screen. Cheap no-op when nothing changed. */
    fun publish(context: Context, id: String, title: String, author: String, reason: String) {
        runCatching {
            val why = shortWhy(reason)
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            if (prefs.getString(KEY_ID, null) == id && prefs.getString(KEY_WHY, null) == why &&
                prefs.getString(KEY_TITLE, null) == title
            ) return
            prefs.edit()
                .putString(KEY_ID, id)
                .putString(KEY_TITLE, title)
                .putString(KEY_AUTHOR, author)
                .putString(KEY_WHY, why)
                .apply()
            refresh(context)
        }
    }

    fun refresh(context: Context) {
        runCatching {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, TonightPickWidget::class.java))
            if (ids != null && ids.isNotEmpty()) manager.updateAppWidget(ids, buildViews(context))
        }
    }

    fun buildViews(context: Context): RemoteViews {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val title = prefs.getString(KEY_TITLE, null)
        val author = prefs.getString(KEY_AUTHOR, null).orEmpty()
        val why = prefs.getString(KEY_WHY, null).orEmpty()
        val views = RemoteViews(context.packageName, R.layout.widget_tonight)
        if (title.isNullOrBlank()) {
            views.setTextViewText(R.id.widget_title, "Your next book is waiting")
            views.setTextViewText(R.id.widget_author, "")
            views.setViewVisibility(R.id.widget_author, View.GONE)
            views.setTextViewText(R.id.widget_why, "Open PageSwipe and tonight's pick will appear here.")
            views.setViewVisibility(R.id.widget_why, View.VISIBLE)
        } else {
            views.setTextViewText(R.id.widget_title, title)
            views.setTextViewText(R.id.widget_author, if (author.isBlank()) "" else "by $author")
            views.setViewVisibility(R.id.widget_author, if (author.isBlank()) View.GONE else View.VISIBLE)
            views.setTextViewText(R.id.widget_why, why)
            views.setViewVisibility(R.id.widget_why, if (why.isBlank()) View.GONE else View.VISIBLE)
        }
        val open = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            REQUEST_OPEN,
            open,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        views.setOnClickPendingIntent(R.id.widget_root, pi)
        views.setOnClickPendingIntent(R.id.widget_open, pi)
        return views
    }
}
