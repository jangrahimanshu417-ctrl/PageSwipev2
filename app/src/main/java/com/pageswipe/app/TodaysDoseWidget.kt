package com.pageswipe.app

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import java.time.LocalDate
import java.time.ZoneId

// ---------------------------------------------------------------------------
// v3.1 home-screen widget "Today's dose": a parchment slip with a wax seal that
// shows one Book Pharmacy pocket dose a day (feeling, title and its one-line
// takeaway). The pick is deterministic for the local date, so every widget and
// every refresh on the same day shows the same dose. The pharmacy JSON is only
// parsed on a background thread (goAsync) and the day's pick is cached in a
// small pref, so updates on the same day never parse anything.
// Tap: opens Leafwhirl on the Pharmacy tab.
// ---------------------------------------------------------------------------

class TodaysDoseWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val app = context.applicationContext
        TodaysDose.scheduleNextDay(app)
        if (TodaysDose.isFresh(app)) {
            val views = TodaysDose.buildViews(app)
            appWidgetIds.forEach { id -> runCatching { appWidgetManager.updateAppWidget(id, views) } }
            return
        }
        refreshInBackground(app)
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == TodaysDose.ACTION_NEW_DAY) {
            val app = context.applicationContext
            TodaysDose.scheduleNextDay(app)
            refreshInBackground(app)
            return
        }
        super.onReceive(context, intent)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        TodaysDose.cancelNextDay(context.applicationContext)
    }

    private fun refreshInBackground(app: Context) {
        val pending = this.goAsync()
        Thread {
            try {
                TodaysDose.computeIfStale(app)
                TodaysDose.pushToAll(app)
            } catch (_: Throwable) {
                // A widget must never crash the app process.
            } finally {
                runCatching { pending.finish() }
            }
        }.start()
    }

    companion object {
        /** Called on app start: if widgets exist and the cached dose is from another day, renews it off the main thread. */
        fun refreshIfStale(context: Context) {
            runCatching {
                val app = context.applicationContext
                Thread {
                    runCatching {
                        if (TodaysDose.hasWidgets(app)) {
                            if (!TodaysDose.isFresh(app)) {
                                TodaysDose.computeIfStale(app)
                                TodaysDose.pushToAll(app)
                            }
                            TodaysDose.scheduleNextDay(app)
                        }
                    }
                }.start()
            }
        }
    }
}

internal object TodaysDose {
    const val ACTION_NEW_DAY = "com.pageswipe.app.TODAYS_DOSE_NEW_DAY"

    private const val PREFS = "leafwhirl_todays_dose"
    private const val KEY_DAY = "day"
    private const val KEY_FEELING = "feeling"
    private const val KEY_LABEL = "label"
    private const val KEY_TITLE = "title"
    private const val KEY_LINE = "line"
    private const val KEY_MINUTES = "minutes"
    private const val REQUEST_OPEN = 4311
    private const val REQUEST_NEW_DAY = 4312

    /** Everyday feelings the widget rotates through, one per day (heavier ones stay a choice inside the app). */
    private val ROTATION = listOf(
        "woke", "grateful", "overwhelmed", "hopeful", "anxious", "unmotivated", "stuck",
        "proud", "doubting", "restless", "comparing", "uncertain", "lonely", "burnout"
    )

    private val lock = Any()

    private fun today(): Long = LocalDate.now().toEpochDay()

    fun hasWidgets(context: Context): Boolean {
        return try {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager?.getAppWidgetIds(ComponentName(context, TodaysDoseWidget::class.java))
            ids != null && ids.isNotEmpty()
        } catch (_: Exception) {
            false
        }
    }

    fun isFresh(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return prefs.getLong(KEY_DAY, Long.MIN_VALUE) == today() && !prefs.getString(KEY_TITLE, null).isNullOrBlank()
    }

    /** Picks and caches today's dose. Parses the pharmacy library: call off the main thread. */
    fun computeIfStale(context: Context) {
        synchronized(lock) {
            if (isFresh(context)) return
            val day = today()
            val feelings = PharmacyLibrary.load(context)
            if (feelings.isEmpty()) return
            val pool = ROTATION.mapNotNull { key -> feelings.firstOrNull { it.key == key } }.ifEmpty { feelings }
            val feeling = pool[Math.floorMod(day, pool.size.toLong()).toInt()]
            val doses = feeling.stories.filter { it.isDose }.ifEmpty { feeling.stories }
            if (doses.isEmpty()) return
            val cycle = Math.floorDiv(day, pool.size.toLong())
            val story = doses[Math.floorMod(cycle * 37L + 11L, doses.size.toLong()).toInt()]
            val minutes = ((story.words + 199) / 200).coerceIn(1, 9)
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putLong(KEY_DAY, day)
                .putString(KEY_FEELING, feeling.key)
                .putString(KEY_LABEL, feeling.label)
                .putString(KEY_TITLE, story.title.ifBlank { feeling.label })
                .putString(KEY_LINE, doseLine(story))
                .putInt(KEY_MINUTES, minutes)
                .apply()
        }
    }

    /** The dose's one-line takeaway; else the opening sentence. */
    private fun doseLine(story: PharmacyStory): String {
        val take = story.takeaway.replace(Regex("\\s+"), " ").trim()
        val raw = if (take.isNotEmpty()) {
            take
        } else {
            val first = story.paragraphs.firstOrNull().orEmpty().replace(Regex("\\s+"), " ").trim()
            first.split(Regex("(?<=[.!?])\\s+")).firstOrNull().orEmpty().trim()
        }
        return if (raw.length <= 170) raw else raw.take(167).trimEnd(' ', ',', ';', ':') + "…"
    }

    fun pushToAll(context: Context) {
        runCatching {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, TodaysDoseWidget::class.java))
            if (ids != null && ids.isNotEmpty()) manager.updateAppWidget(ids, buildViews(context))
        }
    }

    fun buildViews(context: Context): RemoteViews {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val title = prefs.getString(KEY_TITLE, null)
        val line = prefs.getString(KEY_LINE, null).orEmpty()
        val label = prefs.getString(KEY_LABEL, null).orEmpty()
        val minutes = prefs.getInt(KEY_MINUTES, 1)
        val views = RemoteViews(context.packageName, R.layout.widget_todays_dose)
        if (title.isNullOrBlank()) {
            views.setTextViewText(R.id.widget_dose_title, context.getString(R.string.widget_dose_placeholder_title))
            views.setTextViewText(R.id.widget_dose_line, context.getString(R.string.widget_dose_placeholder_line))
            views.setTextViewText(R.id.widget_dose_footer, context.getString(R.string.widget_dose_placeholder_footer))
        } else {
            views.setTextViewText(R.id.widget_dose_title, title)
            views.setTextViewText(R.id.widget_dose_line, line)
            views.setViewVisibility(R.id.widget_dose_line, if (line.isBlank()) View.GONE else View.VISIBLE)
            val footer = buildString {
                append("Leafwhirl")
                if (label.isNotBlank()) append("  ·  ").append(label)
                append("  ·  ").append(minutes).append(" min")
            }
            views.setTextViewText(R.id.widget_dose_footer, footer)
        }
        val open = Intent(context, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_OPEN_PHARMACY, true)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            REQUEST_OPEN,
            open,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        views.setOnClickPendingIntent(R.id.widget_dose_root, pi)
        return views
    }

    private fun newDayIntent(context: Context): PendingIntent {
        val intent = Intent(context, TodaysDoseWidget::class.java).setAction(ACTION_NEW_DAY)
        return PendingIntent.getBroadcast(
            context,
            REQUEST_NEW_DAY,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    /** A quiet, inexact alarm a few minutes after local midnight (no exact-alarm permission needed). */
    fun scheduleNextDay(context: Context) {
        runCatching {
            if (!hasWidgets(context)) return
            val alarms = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val zone = ZoneId.systemDefault()
            val next = LocalDate.now(zone).plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() + 5L * 60_000L
            alarms.set(AlarmManager.RTC, next, newDayIntent(context))
        }
    }

    fun cancelNextDay(context: Context) {
        runCatching {
            val alarms = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            alarms.cancel(newDayIntent(context))
        }
    }
}
