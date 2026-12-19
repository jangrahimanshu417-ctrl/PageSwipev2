package com.pageswipe.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews

// ---------------------------------------------------------------------------
// Home-screen widget "Tonight's pick": a classic AppWidgetProvider with RemoteViews.
// The app writes its current top recommendation (title, author, the honest "why"
// line it already shows) to SharedPreferences; the widget only displays it.
// ---------------------------------------------------------------------------

class TonightPickWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { id -> runCatching { appWidgetManager.updateAppWidget(id, TonightWidget.viewsFor(context, appWidgetManager, id)) } }
    }

    override fun onAppWidgetOptionsChanged(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        runCatching { appWidgetManager.updateAppWidget(appWidgetId, TonightWidget.viewsFor(context, appWidgetManager, appWidgetId)) }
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
            ids?.forEach { id -> runCatching { manager.updateAppWidget(id, viewsFor(context, manager, id)) } }
        }
    }

    /** v3.4 size-aware views (see WidgetSizing): responsive on Android 12+, chosen from the widget's options before. */
    fun viewsFor(context: Context, manager: AppWidgetManager, appWidgetId: Int): RemoteViews {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val map = LinkedHashMap<SizeF, RemoteViews>()
            for (size in WidgetSizing.TONIGHT_BUCKETS) {
                map[SizeF(size[0], size[1])] = buildViews(context, size[0], size[1])
            }
            return RemoteViews(map)
        }
        val wh = TodaysDose.optionSize(manager, appWidgetId)
        return buildViews(context, wh[0], wh[1])
    }

    fun buildViews(context: Context): RemoteViews = buildViews(context, WidgetSizing.FALLBACK_W, WidgetSizing.FALLBACK_H)

    fun buildViews(context: Context, widthDp: Float, heightDp: Float): RemoteViews {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val title = prefs.getString(KEY_TITLE, null)
        val author = prefs.getString(KEY_AUTHOR, null).orEmpty()
        val why = prefs.getString(KEY_WHY, null).orEmpty()
        val plan = WidgetSizing.tonightPlan(widthDp, heightDp)
        val layout = when (plan.form) {
            WidgetForm.SHORT -> R.layout.widget_tonight_short
            WidgetForm.WIDE -> R.layout.widget_tonight_wide
            WidgetForm.STANDARD -> R.layout.widget_tonight
        }
        val views = RemoteViews(context.packageName, layout)
        views.setInt(R.id.widget_title, "setMaxLines", plan.titleLines)
        if (plan.bodyLines > 0) views.setInt(R.id.widget_why, "setMaxLines", plan.bodyLines)
        if (plan.form != WidgetForm.SHORT) {
            views.setViewVisibility(R.id.widget_label, if (plan.showLabel) View.VISIBLE else View.GONE)
        }
        val whyRoom = plan.bodyLines > 0
        if (title.isNullOrBlank()) {
            views.setTextViewText(R.id.widget_title, context.getString(R.string.widget_tonight_placeholder_title))
            views.setTextViewText(R.id.widget_author, "")
            views.setViewVisibility(R.id.widget_author, View.GONE)
            views.setTextViewText(R.id.widget_why, context.getString(R.string.widget_tonight_placeholder_why))
            views.setViewVisibility(R.id.widget_why, if (whyRoom) View.VISIBLE else View.GONE)
        } else {
            views.setTextViewText(R.id.widget_title, title)
            views.setTextViewText(R.id.widget_author, if (author.isBlank()) "" else "by $author")
            views.setViewVisibility(R.id.widget_author, if (author.isBlank() || !plan.showSubtitle) View.GONE else View.VISIBLE)
            views.setTextViewText(R.id.widget_why, why)
            views.setViewVisibility(R.id.widget_why, if (why.isBlank() || !whyRoom) View.GONE else View.VISIBLE)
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
