package com.pageswipe.app

import android.app.AlarmManager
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
            appWidgetIds.forEach { id ->
                runCatching { appWidgetManager.updateAppWidget(id, TodaysDose.viewsFor(app, appWidgetManager, id)) }
            }
            return
        }
        refreshInBackground(app)
    }

    override fun onAppWidgetOptionsChanged(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        // Resized (or launcher rotated): re-lay the slip for its new size. Reads only the cached pref.
        val app = context.applicationContext
        runCatching { appWidgetManager.updateAppWidget(appWidgetId, TodaysDose.viewsFor(app, appWidgetManager, appWidgetId)) }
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
            ids?.forEach { id -> runCatching { manager.updateAppWidget(id, viewsFor(context, manager, id)) } }
        }
    }

    /**
     * Pre-Android-12 launchers report a portrait (minWidth x maxHeight) and a landscape (maxWidth x minHeight) size.
     * Uses the smaller of each so the chosen layout fits in both orientations.
     */
    fun optionSize(manager: AppWidgetManager, appWidgetId: Int): FloatArray {
        return try {
            val options: Bundle? = manager.getAppWidgetOptions(appWidgetId)
            val w = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0) ?: 0
            val h = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0) ?: 0
            floatArrayOf(if (w > 0) w.toFloat() else WidgetSizing.FALLBACK_W, if (h > 0) h.toFloat() else WidgetSizing.FALLBACK_H)
        } catch (_: Exception) {
            floatArrayOf(WidgetSizing.FALLBACK_W, WidgetSizing.FALLBACK_H)
        }
    }

    /** Size-aware views: on Android 12+ one responsive set the launcher re-picks on resize; older: chosen from the widget's options. */
    fun viewsFor(context: Context, manager: AppWidgetManager, appWidgetId: Int): RemoteViews {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val map = LinkedHashMap<SizeF, RemoteViews>()
            for (size in WidgetSizing.DOSE_BUCKETS) {
                map[SizeF(size[0], size[1])] = buildViews(context, size[0], size[1])
            }
            return RemoteViews(map)
        }
        val wh = optionSize(manager, appWidgetId)
        return buildViews(context, wh[0], wh[1])
    }

    fun buildViews(context: Context): RemoteViews = buildViews(context, WidgetSizing.FALLBACK_W, WidgetSizing.FALLBACK_H)

    fun buildViews(context: Context, widthDp: Float, heightDp: Float): RemoteViews {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val title = prefs.getString(KEY_TITLE, null)
        val line = prefs.getString(KEY_LINE, null).orEmpty()
        val label = prefs.getString(KEY_LABEL, null).orEmpty()
        val minutes = prefs.getInt(KEY_MINUTES, 1)
        val plan = WidgetSizing.dosePlan(widthDp, heightDp)
        val layout = when (plan.form) {
            WidgetForm.SHORT -> R.layout.widget_todays_dose_short
            WidgetForm.WIDE -> R.layout.widget_todays_dose_wide
            WidgetForm.STANDARD -> R.layout.widget_todays_dose
        }
        val views = RemoteViews(context.packageName, layout)
        views.setInt(R.id.widget_dose_title, "setMaxLines", plan.titleLines)
        if (plan.bodyLines > 0) views.setInt(R.id.widget_dose_line, "setMaxLines", plan.bodyLines)
        views.setViewVisibility(R.id.widget_dose_footer, if (plan.showFooter) View.VISIBLE else View.GONE)
        if (plan.form != WidgetForm.SHORT) {
            views.setViewVisibility(R.id.widget_dose_label, if (plan.showLabel) View.VISIBLE else View.GONE)
        }
        if (title.isNullOrBlank()) {
            views.setTextViewText(R.id.widget_dose_title, context.getString(R.string.widget_dose_placeholder_title))
            views.setTextViewText(R.id.widget_dose_line, context.getString(R.string.widget_dose_placeholder_line))
            views.setTextViewText(R.id.widget_dose_footer, context.getString(R.string.widget_dose_placeholder_footer))
            views.setViewVisibility(R.id.widget_dose_line, if (plan.bodyLines > 0) View.VISIBLE else View.GONE)
        } else {
            views.setTextViewText(R.id.widget_dose_title, title)
            views.setTextViewText(R.id.widget_dose_line, line)
            views.setViewVisibility(R.id.widget_dose_line, if (line.isBlank() || plan.bodyLines == 0) View.GONE else View.VISIBLE)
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

/** v3.4: which of the three widget layouts a given widget size gets. */
internal enum class WidgetForm { STANDARD, SHORT, WIDE }

/** v3.4: per-size line budgets, so text ellipsizes cleanly instead of being clipped mid-line. */
internal class WidgetPlan(
    val form: WidgetForm,
    val titleLines: Int,
    val bodyLines: Int,
    val showLabel: Boolean,
    val showFooter: Boolean,
    /** Tonight's pick: the author line (dropped only when the short form is a single row tall). */
    val showSubtitle: Boolean = true
)

/**
 * v3.4 home-screen widget sizing, shared by "Today's dose" and "Tonight's pick". Pure layout arithmetic
 * (no android types in the plans) so it can be unit tested. Heights are the dp the launcher gives the widget;
 * line heights are the approximate heights of the layouts' text styles at font scale 1.0.
 */
internal object WidgetSizing {
    const val FALLBACK_W = 250f
    const val FALLBACK_H = 140f
    private const val WIDE_MIN_W = 400f
    private const val WIDE_MAX_H = 200f

    /**
     * Android 12+ responsive buckets (w, h in dp); the launcher shows the largest one that fits (at most 16, a
     * RemoteViews limit). v3.5.2: a 400 x 200 bucket, so a wide AND tall widget (unfolded inner screen, tablets)
     * gets the full slip instead of the short ledger line floating in a tall frame.
     */
    val DOSE_BUCKETS: List<FloatArray> = listOf(
        floatArrayOf(150f, 40f), floatArrayOf(150f, 70f), floatArrayOf(150f, 92f),
        floatArrayOf(150f, 130f), floatArrayOf(150f, 170f), floatArrayOf(150f, 220f),
        floatArrayOf(400f, 40f), floatArrayOf(400f, 72f), floatArrayOf(400f, 96f), floatArrayOf(400f, 140f),
        floatArrayOf(400f, 200f)
    )
    val TONIGHT_BUCKETS: List<FloatArray> = listOf(
        floatArrayOf(150f, 40f), floatArrayOf(150f, 76f), floatArrayOf(150f, 140f),
        floatArrayOf(150f, 170f), floatArrayOf(150f, 220f),
        floatArrayOf(400f, 40f), floatArrayOf(400f, 80f), floatArrayOf(400f, 100f), floatArrayOf(400f, 140f),
        floatArrayOf(400f, 200f)
    )

    fun dosePlan(widthDp: Float, heightDp: Float): WidgetPlan {
        val w = if (widthDp > 0f) widthDp else FALLBACK_W
        val h = if (heightDp > 0f) heightDp else FALLBACK_H
        if (w >= WIDE_MIN_W && h < WIDE_MAX_H) {
            val body = ((h - 16f) / 21f).toInt().coerceIn(1, 5)
            return WidgetPlan(WidgetForm.WIDE, if (h >= 96f) 2 else 1, body, h >= 72f, h >= 56f)
        }
        if (h < 130f) {
            val body = when {
                h >= 70f -> 2
                h >= 50f -> 1
                else -> 0
            }
            return WidgetPlan(WidgetForm.SHORT, 1, body, false, h >= 92f)
        }
        // Standard slip: padding, label, title, rule and footer take ~82 dp; the italic line gets the rest.
        val body = ((h - 82f) / 21f).toInt().coerceIn(2, 6)
        return WidgetPlan(WidgetForm.STANDARD, 1, body, true, true)
    }

    fun tonightPlan(widthDp: Float, heightDp: Float): WidgetPlan {
        val w = if (widthDp > 0f) widthDp else FALLBACK_W
        val h = if (heightDp > 0f) heightDp else FALLBACK_H
        if (w >= WIDE_MIN_W && h < WIDE_MAX_H) {
            val why = ((h - 16f - 29f) / 18f).toInt().coerceIn(1, 5)
            return WidgetPlan(WidgetForm.WIDE, if (h >= 100f) 2 else 1, why, h >= 80f, true)
        }
        if (h < 140f) {
            return WidgetPlan(WidgetForm.SHORT, 1, if (h >= 76f) 1 else 0, false, true, showSubtitle = h >= 52f)
        }
        // Standard card: padding, label, author and the open button take ~87 dp, each title line ~23 dp.
        val titleLines = if (h >= 170f) 2 else 1
        val why = ((h - 87f - 23f * titleLines) / 17f).toInt().coerceIn(0, 6)
        return WidgetPlan(WidgetForm.STANDARD, titleLines, why, true, true)
    }
}
