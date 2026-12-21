package com.pageswipe.app

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerLayoutType
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

// ---------------------------------------------------------------------------
// v2.8.1 daily notifications: PageSwipe's only two routine notifications.
//  • Morning Edition (default 8:00 AM): today's serial part, today's short story, the
//    quote of the day and the book on the desk. Tap opens the Morning Edition.
//  • Evening reading nudge (default 9:00 PM): a different line each evening about the
//    book being read (title + page), or the serial / story when nothing is on the desk;
//    a small celebration instead when the reader already read today.
// Each is a one-shot windowed alarm (no exact-alarm permission) that re-arms itself for
// the next day, is restored after a reboot / app update, and posts at most once a day.
// Settings live in ReaderExtras (vault + backup); a small SharedPreferences mirror lets the
// receiver work without loading the whole library. The evening nudge keeps the v2.5
// reminder's preference keys, so existing reminder settings carry over.
// ---------------------------------------------------------------------------

/** v2.8.1: both daily notifications. The evening nudge is stored in the v2.5 reminder fields. */
data class DailyNotifySettings(
    val morningOn: Boolean = false,
    val morningHour: Int = 8,
    val morningMinute: Int = 0,
    val eveningOn: Boolean = false,
    val eveningHour: Int = 21,
    val eveningMinute: Int = 0
) {
    fun anyOn(): Boolean = morningOn || eveningOn

    fun applyTo(e: ReaderExtras): ReaderExtras = e.copy(
        morningNotify = morningOn,
        morningNotifyHour = morningHour.coerceIn(0, 23),
        morningNotifyMinute = morningMinute.coerceIn(0, 59),
        reminderEnabled = eveningOn,
        reminderHour = eveningHour.coerceIn(0, 23),
        reminderMinute = eveningMinute.coerceIn(0, 59)
    )

    companion object {
        fun of(e: ReaderExtras): DailyNotifySettings = DailyNotifySettings(
            morningOn = e.morningNotify,
            morningHour = e.morningNotifyHour,
            morningMinute = e.morningNotifyMinute,
            eveningOn = e.reminderEnabled,
            eveningHour = e.reminderHour,
            eveningMinute = e.reminderMinute
        )
    }
}

/** What one notification says. [opensMorning]: a tap opens the Morning Edition. */
class DailyNote(
    val title: String,
    val text: String,
    val lines: List<String>,
    val opensMorning: Boolean
)

object ReadingReminder {
    const val CHANNEL_ID = "reading_reminders"
    const val MORNING_CHANNEL_ID = "morning_edition"
    const val ACTION_REMIND = "com.pageswipe.app.action.READING_REMINDER"
    const val ACTION_MORNING = "com.pageswipe.app.action.MORNING_EDITION"
    private const val PREFS = "pageswipe_reading_reminder"
    private const val KEY_TITLE = "book_title"
    private const val KEY_AUTHOR = "book_author"
    private const val KEY_PAGE = "book_page"
    private const val KEY_PAGES = "book_pages"
    private const val KEY_READ_DAY = "last_read_day"
    private const val WINDOW_MS = 15L * 60L * 1000L
    private const val MAX_LATE_MINUTES = 180L

    /** The two daily slots. EVENING keeps the v2.5 reminder's keys and request codes. */
    private enum class Slot(
        val action: String,
        val requestAlarm: Int,
        val requestOpen: Int,
        val notificationId: Int,
        val keyEnabled: String,
        val keyHour: String,
        val keyMinute: String,
        val defaultHour: Int,
        val keyLastDay: String,
        val keyNextAt: String
    ) {
        MORNING(ReadingReminder.ACTION_MORNING, 4111, 4112, 4113, "morning_enabled", "morning_hour", "morning_minute", 8, "morning_last_day", "morning_next_at"),
        EVENING(ReadingReminder.ACTION_REMIND, 4107, 4108, 4109, "enabled", "hour", "minute", 21, "last_posted_day", "evening_next_at")
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Creates (or renames) both channels; safe to call on every start. */
    fun ensureChannel(context: Context) {
        runCatching {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            val morning = NotificationChannel(MORNING_CHANNEL_ID, "Morning Edition", NotificationManager.IMPORTANCE_DEFAULT)
            morning.description = "Your Morning Edition once a day, at the time you choose."
            morning.setShowBadge(false)
            val evening = NotificationChannel(CHANNEL_ID, "Evening reading nudge", NotificationManager.IMPORTANCE_DEFAULT)
            evening.description = "One gentle evening note about the book you're reading, at the time you choose."
            evening.setShowBadge(false)
            manager.createNotificationChannel(morning)
            manager.createNotificationChannel(evening)
        }
    }

    fun hasPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** Permission granted and notifications not switched off for PageSwipe in Android settings. */
    fun notificationsAllowed(context: Context): Boolean =
        hasPermission(context) && runCatching { NotificationManagerCompat.from(context).areNotificationsEnabled() }.getOrDefault(false)

    /** v3.6.4: either daily notification is switched on (Pip's monthly letter follows this until it is set). */
    fun anyDailyOn(context: Context): Boolean = runCatching {
        val p = prefs(context)
        p.getBoolean(Slot.MORNING.keyEnabled, false) || p.getBoolean(Slot.EVENING.keyEnabled, false)
    }.getOrDefault(false)

    /** One-time v2.8.1 default: both notifications on (8:00 AM / 9:00 PM) for readers who already allow notifications. */
    fun withFirstRunDefaults(context: Context, e: ReaderExtras): ReaderExtras {
        if (e.notifyDefaultsApplied) return e
        return if (notificationsAllowed(context)) {
            e.copy(notifyDefaultsApplied = true, morningNotify = true, reminderEnabled = true)
        } else {
            e.copy(notifyDefaultsApplied = true)
        }
    }

    /** Stores the settings for the receiver and (re)schedules or cancels both alarms. */
    fun configure(context: Context, s: DailyNotifySettings) {
        configureSlot(context, Slot.MORNING, s.morningOn, s.morningHour, s.morningMinute)
        configureSlot(context, Slot.EVENING, s.eveningOn, s.eveningHour, s.eveningMinute)
    }

    private fun configureSlot(context: Context, slot: Slot, enabled: Boolean, hour: Int, minute: Int) {
        runCatching {
            val p = prefs(context)
            val h = hour.coerceIn(0, 23)
            val m = minute.coerceIn(0, 59)
            val changed = p.getBoolean(slot.keyEnabled, false) != enabled ||
                p.getInt(slot.keyHour, slot.defaultHour) != h || p.getInt(slot.keyMinute, 0) != m
            p.edit()
                .putBoolean(slot.keyEnabled, enabled)
                .putInt(slot.keyHour, h)
                .putInt(slot.keyMinute, m)
                .apply()
            if (enabled) {
                if (changed) schedule(context, slot, h, m) else ensureScheduled(context, slot, h, m)
            } else {
                cancel(context, slot)
            }
        }
    }

    /** After a reboot or an app update: put back every alarm that is switched on. */
    fun rescheduleFromPrefs(context: Context) {
        for (slot in Slot.entries) {
            runCatching {
                val p = prefs(context)
                if (p.getBoolean(slot.keyEnabled, false)) {
                    schedule(context, slot, p.getInt(slot.keyHour, slot.defaultHour), p.getInt(slot.keyMinute, 0))
                }
            }
        }
    }

    /** The book on the desk and the last day any reading was logged, for the receiver. */
    fun updateSnapshot(context: Context, book: BookVolume?, lastReadDay: Long) {
        runCatching {
            val p = prefs(context)
            val title = book?.title?.trim().orEmpty()
            val author = book?.author?.trim().orEmpty()
            val page = (book?.currentPage ?: 0).coerceAtLeast(0)
            val pages = (book?.pages ?: 0).coerceAtLeast(0)
            val same = p.getString(KEY_TITLE, "") == title && p.getString(KEY_AUTHOR, "") == author &&
                p.getInt(KEY_PAGE, 0) == page && p.getInt(KEY_PAGES, 0) == pages &&
                p.getLong(KEY_READ_DAY, -1L) == lastReadDay
            if (same) return@runCatching
            val editor = p.edit()
            if (title.isEmpty()) editor.remove(KEY_TITLE) else editor.putString(KEY_TITLE, title)
            if (author.isEmpty()) editor.remove(KEY_AUTHOR) else editor.putString(KEY_AUTHOR, author)
            editor.putInt(KEY_PAGE, page)
            editor.putInt(KEY_PAGES, pages)
            editor.putLong(KEY_READ_DAY, lastReadDay)
            editor.apply()
        }
    }

    private fun alarmIntent(context: Context, slot: Slot, create: Boolean): PendingIntent? {
        val intent = Intent(context, ReadingReminderReceiver::class.java).setAction(slot.action)
        val flags = PendingIntent.FLAG_IMMUTABLE or (if (create) PendingIntent.FLAG_UPDATE_CURRENT else PendingIntent.FLAG_NO_CREATE)
        return PendingIntent.getBroadcast(context, slot.requestAlarm, intent, flags)
    }

    fun nextTrigger(hour: Int, minute: Int, now: LocalDateTime = LocalDateTime.now()): Long {
        var at = now.withHour(hour.coerceIn(0, 23)).withMinute(minute.coerceIn(0, 59)).withSecond(0).withNano(0)
        if (!at.isAfter(now.plusMinutes(1))) at = at.plusDays(1)
        return at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }

    /** A 15-minute delivery window from the chosen time: no exact-alarm permission needed. */
    private fun schedule(context: Context, slot: Slot, hour: Int, minute: Int) {
        runCatching {
            val am = context.getSystemService(AlarmManager::class.java) ?: return
            val pi = alarmIntent(context, slot, create = true) ?: return
            // Also clears the v2.5 daily repeating alarm (same request code and action).
            am.cancel(pi)
            val at = nextTrigger(hour, minute)
            am.setWindow(AlarmManager.RTC_WAKEUP, at, WINDOW_MS, pi)
            prefs(context).edit().putLong(slot.keyNextAt, at).apply()
        }
    }

    private fun ensureScheduled(context: Context, slot: Slot, hour: Int, minute: Int) {
        val next = prefs(context).getLong(slot.keyNextAt, 0L)
        val stale = next <= 0L || next < System.currentTimeMillis() - MAX_LATE_MINUTES * 60_000L
        if (stale || alarmIntent(context, slot, create = false) == null) schedule(context, slot, hour, minute)
    }

    private fun cancel(context: Context, slot: Slot) {
        runCatching {
            prefs(context).edit().remove(slot.keyNextAt).apply()
            val am = context.getSystemService(AlarmManager::class.java) ?: return
            val pi = alarmIntent(context, slot, create = false) ?: return
            am.cancel(pi)
            pi.cancel()
        }
    }

    /** Called by the receiver (background thread): post once if on time, then arm tomorrow's alarm. */
    fun onAlarm(context: Context, action: String) {
        val slot = Slot.entries.firstOrNull { it.action == action } ?: return
        val p = prefs(context)
        if (!p.getBoolean(slot.keyEnabled, false)) return
        val hour = p.getInt(slot.keyHour, slot.defaultHour)
        val minute = p.getInt(slot.keyMinute, 0)
        runCatching { if (onTime(hour, minute)) post(context, slot) }
        schedule(context, slot, hour, minute)
    }

    /** A phone asleep for hours skips that day rather than nudging at 3 am. */
    private fun onTime(hour: Int, minute: Int, now: LocalDateTime = LocalDateTime.now()): Boolean {
        var slotAt = now.withHour(hour.coerceIn(0, 23)).withMinute(minute.coerceIn(0, 59)).withSecond(0).withNano(0)
        if (slotAt.isAfter(now.plusMinutes(5))) slotAt = slotAt.minusDays(1)
        val late = Duration.between(slotAt, now).toMinutes()
        return late in -5L..MAX_LATE_MINUTES
    }

    private fun post(context: Context, slot: Slot) {
        val p = prefs(context)
        val today = LocalDate.now().toEpochDay()
        if (p.getLong(slot.keyLastDay, -1L) == today) return
        if (!hasPermission(context)) return
        ensureChannel(context)
        val note = when (slot) {
            Slot.MORNING -> morningNote(context, preview = false)
            Slot.EVENING -> eveningNote(context)
        }
        val open = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            if (note.opensMorning) putExtra(MainActivity.EXTRA_OPEN_MORNING, true)
        }
        val contentIntent = PendingIntent.getActivity(
            context,
            slot.requestOpen,
            open,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val channel = if (slot == Slot.MORNING) MORNING_CHANNEL_ID else CHANNEL_ID
        val builder = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_book)
            .setContentTitle(note.title)
            .setContentText(note.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(note.lines.joinToString("\n")))
            .setColor(0xFFC9A86A.toInt())
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
        if (slot == Slot.MORNING) {
            builder.setSubText(MorningEditionDay.dateLabel())
        } else {
            builder.setCategory(NotificationCompat.CATEGORY_REMINDER)
        }
        try {
            NotificationManagerCompat.from(context).notify(slot.notificationId, builder.build())
            p.edit().putLong(slot.keyLastDay, today).apply()
        } catch (e: SecurityException) {
            // Notifications were turned off between the check and the post.
        }
    }

    /**
     * The morning digest. Background thread (reads small assets). [preview]: for the settings dialog, uses the
     * quote already on screen instead of choosing the day's quote.
     */
    fun morningNote(context: Context, preview: Boolean): DailyNote {
        val p = prefs(context)
        val lines = ArrayList<String>()
        MorningContent.serialToday(context)?.let { (title, part) -> lines.add("Daily Serial · Part $part of $title") }
        MorningContent.storyToday(context)?.let { (title, author) -> lines.add("Today's story · $title by $author") }
        val quote = if (preview) QuoteOfTheOpen.current(context) else LockScreenLine.quoteForDigest(context)
        if (quote != null) lines.add("“${clip(quote.text.trim(), 150)}” — ${quote.author}")
        val desk = p.getString(KEY_TITLE, null)?.trim().orEmpty()
        if (desk.isNotEmpty()) {
            val page = p.getInt(KEY_PAGE, 0)
            lines.add(if (page > 0) "On your desk · $desk, page $page" else "On your desk · $desk")
        }
        if (lines.isEmpty()) lines.add("Today's serial, a short story and the Book Pharmacy are waiting.")
        return DailyNote("Your Morning Edition", lines.first(), lines, opensMorning = true)
    }

    /** The evening nudge for [day]. Background thread (reads small assets). */
    fun eveningNote(context: Context, day: Long = LocalDate.now().toEpochDay()): DailyNote {
        val p = prefs(context)
        val title = p.getString(KEY_TITLE, null)?.trim().orEmpty()
        val page = p.getInt(KEY_PAGE, 0)
        val readToday = p.getLong(KEY_READ_DAY, -1L) == day || MorningContent.storyReadToday(context)
        val serial = if (title.isEmpty()) MorningContent.serialToday(context) else null
        val story = if (title.isEmpty() && serial == null) MorningContent.storyToday(context) else null
        return EveningLines.note(day, title, page, readToday, serial, story)
    }

    private fun clip(text: String, max: Int): String =
        if (text.length <= max) text else text.take(max - 1).trimEnd() + "…"

    /** Top-menu label, e.g. "8:00 AM & 9:00 PM". */
    fun menuLabel(e: ReaderExtras): String {
        val morning = timeLabel(e.morningNotifyHour, e.morningNotifyMinute)
        val evening = timeLabel(e.reminderHour, e.reminderMinute)
        return when {
            e.morningNotify && e.reminderEnabled -> "$morning & $evening"
            e.morningNotify -> "Morning $morning"
            e.reminderEnabled -> "Evening $evening"
            else -> "Off"
        }
    }

    fun timeLabel(hour: Int, minute: Int): String {
        val h12 = if (hour % 12 == 0) 12 else hour % 12
        val ampm = if (hour < 12) "AM" else "PM"
        return String.format(Locale.US, "%d:%02d %s", h12, minute, ampm)
    }
}

/**
 * The evening lines: PageSwipe originals (no quotations), a warm / playful / calm mix. One line a day, picked by
 * date with a step coprime to the list size, so a list of N lines never repeats within N days.
 */
object EveningLines {
    /** v3.5.2: an invitation, never a check-up ("Did you read today?" read as a quiz about missed days). */
    private const val EVENING_TITLE = "A quiet page or two tonight"

    private val PAGE_LINES: List<String> = listOf(
        "{title} left a candle on for you. Page {page} is waiting.",
        "Ten quiet minutes with {title} tonight? You're on page {page}.",
        "Page {page} of {title} has kept your place all day.",
        "Your bookmark in {title} is keeping page {page} warm, whenever you're ready.",
        "One more chapter of {title}? Page {page} is right where you left it.",
        "The kettle's on, the lamp is low, and {title} is open at page {page}.",
        "{title} is open at page {page}, if tonight feels like a reading night.",
        "Plot twist: page {page} of {title} turns much faster with you there.",
        "{title} is in no hurry. Page {page}, a few minutes, no pressure.",
        "A gentle evening for page {page} of {title}?",
        "Your reading chair called. It says {title}, page {page}.",
        "Before the screen goes dark: {title}, page {page}, five minutes?",
        "The characters in {title} are frozen mid-sentence on page {page}. Rescue them?",
        "Slow down with {title} tonight. Page {page} is a soft place to land.",
        "Page {page} of {title} still has your name on it.",
        "Tea, a blanket, and page {page} of {title}. That's the whole plan.",
        "{title} saved you a seat at page {page}.",
        "A page or two of {title} counts. You're on {page}.",
        "Your story is paused at page {page} of {title}. Press play?",
        "The best part of today might be on page {page} of {title}.",
        "Quiet house, warm light, {title} at page {page}. Shall we?",
        "Somebody folded the corner of page {page} in {title}. (It was you.)",
        "Five quiet minutes with {title} could be a lovely way to end the day. Page {page} awaits.",
        "Let the day end gently: {title}, from page {page}.",
        "{title} would like a word. Several, actually, starting on page {page}.",
        "No rush, no goals. Just {title} and page {page}, if you feel like it.",
        "A chapter of {title} before sleep? You left off at page {page}.",
        "Your place in {title} is safe at page {page}. Visit it for a while?",
        "The lamp is lit in your reading room. {title}, page {page}.",
        "Tonight's forecast: a calm spell with {title}, beginning at page {page}.",
        "Page {page} of {title} has been rehearsing all day. It's ready for you.",
        "Breathe out. Open {title}. Page {page}. That's all tonight asks."
    )

    private val TITLE_LINES: List<String> = listOf(
        "Ten quiet minutes with {title} tonight?",
        "{title} is on your desk. Open it for a page or two?",
        "{title} left a candle on for you.",
        "{title} is right where you left it, whenever you'd like it.",
        "Tea, a blanket, and {title}. That's the whole plan.",
        "{title} saved you a seat.",
        "A gentle evening for a few pages of {title}?",
        "Your reading chair called. It says {title}.",
        "No rush, no goals. Just {title}, if you feel like it.",
        "Let the day end gently, with {title}.",
        "{title} would like a word. Several, actually.",
        "The lamp is lit in your reading room, and {title} is right there."
    )

    private val CELEBRATE_BOOK_LINES: List<String> = listOf(
        "You read today. {title} is proud of you.",
        "Pages turned today: yes. {title} approves.",
        "You and {title} had a good day. Sleep well.",
        "Another reading day in the books, quite literally. {title} says thank you.",
        "You showed up for {title} today. That's the whole secret.",
        "A reading day, quietly kept. Goodnight from {title}.",
        "{title} moved forward today because of you. Lovely work.",
        "Today counted. {title} will be right here tomorrow."
    )

    private val CELEBRATE_LINES: List<String> = listOf(
        "You read today. Your reading room is proud of you.",
        "Pages turned today: yes. Rest easy.",
        "Another reading day kept. Goodnight, reader.",
        "You made time for a story today. That's a lovely thing."
    )

    private val SERIAL_LINES: List<String> = listOf(
        "Part {part} of {serial} is waiting, about five minutes long. Tonight?",
        "Your Daily Serial is ready: {serial}, part {part}. A small, perfect dose.",
        "{serial} continues tonight with part {part}. Curl up?",
        "Five minutes, one instalment: part {part} of {serial}.",
        "Part {part} of {serial} takes about five minutes, if you fancy it.",
        "The next part of {serial} is warm and waiting. Part {part}, whenever you're ready."
    )

    private val STORY_LINES: List<String> = listOf(
        "Today's short story, {story}, is waiting. One sitting, one cup of tea.",
        "{story} is short enough for tonight, if you'd like it.",
        "A whole story before bed: {story}.",
        "Tonight's tiny escape: {story}, today's short story."
    )

    private val GENERIC_LINES: List<String> = listOf(
        "A few minutes with a book tonight? Your reading room is lit.",
        "A handful of picks are waiting on For You, whenever you'd like a look.",
        "Tonight could be page one of something good.",
        "Your reading room is quiet and the lamp is on. A few pages?"
    )

    /** Total original lines (for the report / tests). */
    fun count(): Int = PAGE_LINES.size + TITLE_LINES.size + CELEBRATE_BOOK_LINES.size + CELEBRATE_LINES.size +
        SERIAL_LINES.size + STORY_LINES.size + GENERIC_LINES.size

    fun note(
        day: Long,
        title: String,
        page: Int,
        readToday: Boolean,
        serial: Pair<String, Int>?,
        story: Pair<String, String>?
    ): DailyNote {
        val hasBook = title.isNotBlank()
        if (readToday) {
            val text = if (hasBook) fill(pick(CELEBRATE_BOOK_LINES, day), title, page) else pick(CELEBRATE_LINES, day)
            return DailyNote("You read today", text, listOf(text), opensMorning = false)
        }
        if (hasBook) {
            val text = if (page > 0) fill(pick(PAGE_LINES, day), title, page) else fill(pick(TITLE_LINES, day), title, page)
            return DailyNote(EVENING_TITLE, text, listOf(text), opensMorning = false)
        }
        if (serial != null) {
            val text = pick(SERIAL_LINES, day).replace("{serial}", serial.first).replace("{part}", serial.second.toString())
            return DailyNote(EVENING_TITLE, text, listOf(text), opensMorning = true)
        }
        if (story != null) {
            val name = if (story.second.isNotBlank()) "${story.first} by ${story.second}" else story.first
            val text = pick(STORY_LINES, day).replace("{story}", name)
            return DailyNote(EVENING_TITLE, text, listOf(text), opensMorning = true)
        }
        val text = pick(GENERIC_LINES, day)
        return DailyNote(EVENING_TITLE, text, listOf(text), opensMorning = false)
    }

    private fun fill(line: String, title: String, page: Int): String =
        line.replace("{title}", title.trim()).replace("{page}", page.toString())

    /** Deterministic by date: consecutive days walk the list with a step coprime to its size. */
    fun pick(lines: List<String>, day: Long): String {
        val n = lines.size
        if (n == 0) return ""
        var step = 1
        for (c in intArrayOf(7, 11, 13, 17, 19, 23)) {
            if (gcd(c, n) == 1) {
                step = c
                break
            }
        }
        val idx = (day * step.toLong()).mod(n.toLong()).toInt()
        return lines[idx]
    }

    private fun gcd(a: Int, b: Int): Int {
        var x = a
        var y = b
        while (y != 0) {
            val t = x % y
            x = y
            y = t
        }
        return x
    }
}

/** Fired by the daily alarms. Not exported: only the app's own PendingIntents reach it. */
class ReadingReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != ReadingReminder.ACTION_REMIND && action != ReadingReminder.ACTION_MORNING) return
        val pending = this.goAsync()
        val app = context.applicationContext
        Thread {
            try {
                ReadingReminder.onAlarm(app, action)
            } catch (e: Exception) {
                // Never crash the app from a background alarm.
            } finally {
                pending.finish()
            }
        }.start()
    }
}

/**
 * Alarms are cleared by a reboot (and may be by an app update); put the daily ones back. The alarms are set for
 * an absolute instant, so a clock or time-zone change re-aims them at the reader's local time too.
 */
class ReadingReminderBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED ||
            action == Intent.ACTION_TIME_CHANGED || action == Intent.ACTION_TIMEZONE_CHANGED
        ) {
            val app = context.applicationContext
            ReadingReminder.rescheduleFromPrefs(app)
            // v2.7: Lock Screen Line's quiet daily alarm (only when the reader turned it on).
            LockScreenLine.rescheduleFromPrefs(app)
            // v3.5.2: Today's dose renews a few minutes after local midnight (only when the widget is placed).
            TodaysDoseWidget.refreshIfStale(app)
            // v3.6.4: Pip's monthly letter check, re-aimed at 9:00 local time on the 1st.
            PipLetters.onClockChanged(app)
        }
    }
}

// ---------------------------------------------------------------------------
// Settings: "Daily notifications" with two rows (switch + time each)
// ---------------------------------------------------------------------------

@Composable
fun ReadingReminderDialog(
    palette: ThemePalette,
    settings: DailyNotifySettings,
    onSave: (DailyNotifySettings) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var draft by remember { mutableStateOf(settings) }
    var picking by remember { mutableStateOf(0) } // 0 = none, 1 = morning, 2 = evening
    var denied by remember { mutableStateOf(false) }
    var morningPreview by remember { mutableStateOf<DailyNote?>(null) }
    var eveningPreview by remember { mutableStateOf<DailyNote?>(null) }
    // v3.6.4: Pip's monthly letter (PipLetter.kt); saved with the rest.
    var letterOn by remember { mutableStateOf(PipLetters.notifyOn(context)) }
    LaunchedEffect(Unit) {
        morningPreview = withContext(Dispatchers.IO) { runCatching { ReadingReminder.morningNote(context, preview = true) }.getOrNull() }
        eveningPreview = withContext(Dispatchers.IO) { runCatching { ReadingReminder.eveningNote(context) }.getOrNull() }
    }
    // Bumped by the permission answer and by coming back from Android's settings, so the "notifications are off"
    // note is re-checked then (a grant leaves [denied] false → false, which alone would not recompose).
    var permissionTick by remember { mutableIntStateOf(0) }
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        denied = !granted
        permissionTick++
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                if (ReadingReminder.notificationsAllowed(context)) denied = false
                permissionTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun askIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33 && !ReadingReminder.hasPermission(context)) {
            runCatching { permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }
    }

    val blocked = (draft.anyOn() || letterOn) && permissionTick >= 0 && (denied || !ReadingReminder.notificationsAllowed(context))

    FoldSafeDialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                ),
            contentAlignment = Alignment.Center
        ) {
            val shape = RoundedCornerShape(24.dp)
            // v3.4: a phone held sideways: slimmer margins and a wider card, so more of it shows (it scrolls).
            val short = LocalScreenShape.current.isShortLandscape
            Column(
                modifier = Modifier
                    .padding(horizontal = 14.dp, vertical = if (short) 6.dp else 14.dp)
                    .widthIn(max = if (short) 620.dp else 460.dp)
                    .fillMaxWidth()
                    .heightIn(max = 860.dp)
                    .shadow(24.dp, shape)
                    .clip(shape)
                    .background(palette.elevatedSurface)
                    .border(1.dp, palette.hairline(0.55f), shape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                SectionLabel("Daily notifications", palette)
                SerifHeading("Two gentle notes a day", palette, fontSize = 21)
                Text(
                    "A morning paper and an evening nudge, never more than one of each a day, and Pip's letter once a month.",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = palette.secondaryText
                )

                NotifySettingRow(
                    palette = palette,
                    title = "Morning Edition notification",
                    subtitle = "Today's serial, story, quote and the page you're on",
                    on = draft.morningOn,
                    hour = draft.morningHour,
                    minute = draft.morningMinute,
                    preview = morningPreview,
                    onToggle = { on ->
                        draft = draft.copy(morningOn = on)
                        if (on) askIfNeeded()
                    },
                    onPickTime = { picking = 1 }
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(palette.hairline(0.35f))
                )
                NotifySettingRow(
                    palette = palette,
                    title = "Evening reading nudge",
                    subtitle = "A different line each evening about the book you're reading",
                    on = draft.eveningOn,
                    hour = draft.eveningHour,
                    minute = draft.eveningMinute,
                    preview = eveningPreview,
                    onToggle = { on ->
                        draft = draft.copy(eveningOn = on)
                        if (on) askIfNeeded()
                    },
                    onPickTime = { picking = 2 }
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(palette.hairline(0.35f))
                )
                PipLetterNotifyRow(
                    palette = palette,
                    on = letterOn,
                    onToggle = { on ->
                        letterOn = on
                        if (on) askIfNeeded()
                    }
                )

                if (blocked) {
                    Text(
                        "Notifications are off for Leafwhirl, so these can't appear yet. You can allow them in Android Settings → Apps → Leafwhirl → Notifications.",
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        color = palette.accentGold
                    )
                }
                Text(
                    "Android may deliver them a few minutes after the time you pick, to save battery.",
                    fontSize = 10.sp,
                    lineHeight = 14.sp,
                    color = palette.secondaryText
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlineButton(text = "Cancel", onClick = onDismiss, palette = palette, modifier = Modifier.weight(1f), height = 48.dp, fontSize = 12)
                    GoldButton(
                        text = "Save",
                        onClick = {
                            PipLetters.setNotifyOn(context, letterOn)
                            onSave(draft)
                        },
                        palette = palette,
                        modifier = Modifier.weight(1f),
                        height = 48.dp,
                        fontSize = 12
                    )
                }
            }
        }
    }

    if (picking == 1) {
        NotifyTimeDialog(
            palette = palette,
            title = "Morning Edition time",
            hour = draft.morningHour,
            minute = draft.morningMinute,
            onSet = { h, m ->
                draft = draft.copy(morningHour = h, morningMinute = m)
                picking = 0
            },
            onDismiss = { picking = 0 }
        )
    } else if (picking == 2) {
        NotifyTimeDialog(
            palette = palette,
            title = "Evening nudge time",
            hour = draft.eveningHour,
            minute = draft.eveningMinute,
            onSet = { h, m ->
                draft = draft.copy(eveningHour = h, eveningMinute = m)
                picking = 0
            },
            onDismiss = { picking = 0 }
        )
    }
}

@Composable
private fun NotifySettingRow(
    palette: ThemePalette,
    title: String,
    subtitle: String,
    on: Boolean,
    hour: Int,
    minute: Int,
    preview: DailyNote?,
    onToggle: (Boolean) -> Unit,
    onPickTime: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    title,
                    fontFamily = FontFamily.Serif,
                    fontSize = 16.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.primaryText
                )
                Text(subtitle, fontSize = 11.sp, lineHeight = 15.sp, color = palette.secondaryText)
            }
            Spacer(Modifier.width(10.dp))
            Switch(
                checked = on,
                onCheckedChange = onToggle,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = palette.onAccent,
                    checkedTrackColor = palette.accentGold,
                    uncheckedThumbColor = palette.secondaryText,
                    uncheckedTrackColor = palette.cardSurface,
                    uncheckedBorderColor = palette.hairline(0.5f)
                )
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (on) "Every day at" else "Off · would arrive at",
                fontSize = 11.sp,
                color = palette.secondaryText,
                modifier = Modifier.padding(end = 8.dp)
            )
            val chipShape = RoundedCornerShape(50)
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(chipShape)
                    .background(palette.accentGold.copy(alpha = if (on) 0.14f else 0.05f))
                    .border(1.dp, palette.accentGold.copy(alpha = if (on) 0.7f else 0.3f), chipShape)
                    .clickable(role = Role.Button, onClickLabel = "Change the time", onClick = onPickTime)
                    .padding(horizontal = 14.dp, vertical = 9.dp)
            ) {
                Text(
                    ReadingReminder.timeLabel(hour, minute),
                    fontFamily = FontFamily.Serif,
                    fontSize = 15.sp,
                    color = if (on) palette.accentGold else palette.secondaryText
                )
            }
        }
        if (preview != null) {
            val previewShape = RoundedCornerShape(16.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(previewShape)
                    .background(palette.cardSurface)
                    .border(1.dp, palette.hairline(0.3f), previewShape)
                    .padding(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(palette.accentGold.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text("📖", fontSize = 12.sp)
                }
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(preview.title, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryText)
                    Text(
                        preview.lines.take(4).joinToString("\n"),
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        fontFamily = FontFamily.Serif,
                        fontStyle = FontStyle.Italic,
                        color = palette.secondaryText
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NotifyTimeDialog(
    palette: ThemePalette,
    title: String,
    hour: Int,
    minute: Int,
    onSet: (Int, Int) -> Unit,
    onDismiss: () -> Unit
) {
    val state = rememberTimePickerState(initialHour = hour, initialMinute = minute, is24Hour = false)
    // v3.4: a short landscape window (phone held sideways) gets the side-by-side clock, in a wider card.
    val screen = LocalScreenShape.current
    val sideways = screen.isLandscape && screen.height != HeightClass.EXPANDED && screen.widthDp >= 600f
    FoldSafeDialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val shape = RoundedCornerShape(24.dp)
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                modifier = Modifier
                    .padding(horizontal = 14.dp, vertical = if (sideways) 6.dp else 14.dp)
                    .widthIn(max = if (sideways) 640.dp else 420.dp)
                    .fillMaxWidth()
                    .shadow(24.dp, shape)
                    .clip(shape)
                    .background(palette.elevatedSurface)
                    .border(1.dp, palette.hairline(0.55f), shape)
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SectionLabel(title, palette)
                // Colours come from the theme's Material scheme (gold primary on the room's surfaces).
                TimePicker(
                    state = state,
                    layoutType = if (sideways) TimePickerLayoutType.Horizontal else TimePickerLayoutType.Vertical
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlineButton(text = "Cancel", onClick = onDismiss, palette = palette, modifier = Modifier.weight(1f), height = 48.dp, fontSize = 12)
                    GoldButton(
                        text = "Set ${ReadingReminder.timeLabel(state.hour, state.minute)}",
                        onClick = { onSet(state.hour, state.minute) },
                        palette = palette,
                        modifier = Modifier.weight(1f),
                        height = 48.dp,
                        fontSize = 12
                    )
                }
            }
        }
    }
}
