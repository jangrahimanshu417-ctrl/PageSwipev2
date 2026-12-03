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
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

// ---------------------------------------------------------------------------
// Gentle daily reading reminder: one notification a day at the reader's chosen time.
// v2.7: it is still PageSwipe's only notification; it now carries today's Morning
// Edition headline when there is one, and tapping it opens the Morning Edition.
// Inexact repeating alarm (no exact-alarm permission), a channel created at app start,
// rescheduled after reboot. Settings live in the vault/backup; a small mirror in
// SharedPreferences lets the receivers work without loading the whole library.
// ---------------------------------------------------------------------------

object ReadingReminder {
    const val CHANNEL_ID = "reading_reminders"
    private const val PREFS = "pageswipe_reading_reminder"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_HOUR = "hour"
    private const val KEY_MINUTE = "minute"
    private const val KEY_TITLE = "book_title"
    private const val KEY_PAGE = "book_page"
    private const val KEY_PAGES = "book_pages"
    private const val KEY_LAST_DAY = "last_posted_day"
    private const val REQUEST_ALARM = 4107
    private const val REQUEST_OPEN = 4108
    private const val NOTIFICATION_ID = 4109
    const val ACTION_REMIND = "com.pageswipe.app.action.READING_REMINDER"

    fun ensureChannel(context: Context) {
        runCatching {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            if (manager.getNotificationChannel(CHANNEL_ID) != null) return
            val channel = NotificationChannel(CHANNEL_ID, "Reading reminders", NotificationManager.IMPORTANCE_DEFAULT)
            channel.description = "One gentle reminder a day, at the time you choose."
            channel.setShowBadge(false)
            manager.createNotificationChannel(channel)
        }
    }

    fun hasPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** Stores the settings for the receivers and (re)schedules or cancels the alarm. */
    fun configure(context: Context, enabled: Boolean, hour: Int, minute: Int) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val changed = prefs.getBoolean(KEY_ENABLED, false) != enabled ||
            prefs.getInt(KEY_HOUR, 21) != hour || prefs.getInt(KEY_MINUTE, 0) != minute
        prefs.edit()
            .putBoolean(KEY_ENABLED, enabled)
            .putInt(KEY_HOUR, hour.coerceIn(0, 23))
            .putInt(KEY_MINUTE, minute.coerceIn(0, 59))
            .apply()
        if (enabled) {
            if (changed) schedule(context, hour, minute) else ensureScheduled(context, hour, minute)
        } else {
            cancel(context)
        }
    }

    fun rescheduleFromPrefs(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_ENABLED, false)) {
            schedule(context, prefs.getInt(KEY_HOUR, 21), prefs.getInt(KEY_MINUTE, 0))
        }
    }

    /** What the reader is reading right now, so the notification can mention it. */
    fun updateSnapshot(context: Context, title: String?, page: Int, pages: Int) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val oldTitle = prefs.getString(KEY_TITLE, null)
        if (oldTitle == title && prefs.getInt(KEY_PAGE, 0) == page && prefs.getInt(KEY_PAGES, 0) == pages) return
        val editor = prefs.edit()
        if (title.isNullOrBlank()) editor.remove(KEY_TITLE) else editor.putString(KEY_TITLE, title)
        editor.putInt(KEY_PAGE, page.coerceAtLeast(0))
        editor.putInt(KEY_PAGES, pages.coerceAtLeast(0))
        editor.apply()
    }

    private fun alarmIntent(context: Context, create: Boolean): PendingIntent? {
        val intent = Intent(context, ReadingReminderReceiver::class.java).setAction(ACTION_REMIND)
        val flags = PendingIntent.FLAG_IMMUTABLE or (if (create) PendingIntent.FLAG_UPDATE_CURRENT else PendingIntent.FLAG_NO_CREATE)
        return PendingIntent.getBroadcast(context, REQUEST_ALARM, intent, flags)
    }

    fun nextTrigger(hour: Int, minute: Int, now: LocalDateTime = LocalDateTime.now()): Long {
        var at = now.withHour(hour.coerceIn(0, 23)).withMinute(minute.coerceIn(0, 59)).withSecond(0).withNano(0)
        if (!at.isAfter(now.plusMinutes(1))) at = at.plusDays(1)
        return at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }

    private fun schedule(context: Context, hour: Int, minute: Int) {
        runCatching {
            val am = context.getSystemService(AlarmManager::class.java) ?: return
            val pi = alarmIntent(context, create = true) ?: return
            am.cancel(pi)
            am.setInexactRepeating(AlarmManager.RTC_WAKEUP, nextTrigger(hour, minute), AlarmManager.INTERVAL_DAY, pi)
        }
    }

    private fun ensureScheduled(context: Context, hour: Int, minute: Int) {
        if (alarmIntent(context, create = false) == null) schedule(context, hour, minute)
    }

    private fun cancel(context: Context) {
        runCatching {
            val am = context.getSystemService(AlarmManager::class.java) ?: return
            val pi = alarmIntent(context, create = false) ?: return
            am.cancel(pi)
            pi.cancel()
        }
    }

    /** Gentle, varied copy. Only mentions a book the reader actually has open on the Reading Desk. */
    fun message(title: String?, page: Int, pages: Int, variant: Int): String {
        val v = (variant % 3 + 3) % 3
        if (!title.isNullOrBlank()) {
            val left = if (pages > 0) (pages - page).coerceAtLeast(0) else -1
            return when {
                v == 0 && page > 0 -> "Page $page of $title is waiting where you left it."
                v == 1 && left > 0 -> "$title is still open on your desk, $left pages to go. A chapter tonight?"
                else -> "A quiet chapter of $title before the day ends?"
            }
        }
        return when (v) {
            0 -> "A few minutes with a book tonight? Swipe through a few picks and find your next one."
            1 -> "Your reading room is lit. Tonight could be page one of something good."
            else -> "No book on your desk yet. A handful of picks are waiting on For You."
        }
    }

    fun previewFor(book: BookVolume?, variant: Int = LocalDate.now().dayOfYear): String =
        message(book?.title, book?.currentPage ?: 0, book?.pages ?: 0, variant)

    /** v2.7: "Today's edition: …" from the Morning Edition, or null when it has nothing for today. */
    fun morningLine(context: Context): String? =
        runCatching { MorningContent.todayHeadline(context) }.getOrNull()
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { "Today's edition: $it" }

    fun post(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_ENABLED, false)) return
        val today = LocalDate.now().toEpochDay()
        if (prefs.getLong(KEY_LAST_DAY, -1L) == today) return
        if (!hasPermission(context)) return
        ensureChannel(context)
        val text = morningLine(context) ?: message(
            prefs.getString(KEY_TITLE, null),
            prefs.getInt(KEY_PAGE, 0),
            prefs.getInt(KEY_PAGES, 0),
            LocalDate.now().dayOfYear
        )
        val open = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_OPEN_MORNING, true)
        }
        val contentIntent = PendingIntent.getActivity(
            context,
            REQUEST_OPEN,
            open,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_book)
            .setContentTitle("Your reading room")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setColor(0xFFC9A86A.toInt())
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
            prefs.edit().putLong(KEY_LAST_DAY, today).apply()
        } catch (e: SecurityException) {
            // Notifications were turned off between the check and the post.
        }
    }

    fun timeLabel(hour: Int, minute: Int): String {
        val h12 = if (hour % 12 == 0) 12 else hour % 12
        val ampm = if (hour < 12) "AM" else "PM"
        return String.format(Locale.US, "%d:%02d %s", h12, minute, ampm)
    }
}

/** Fired by the daily alarm. Not exported: only the app's own PendingIntent reaches it. */
class ReadingReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ReadingReminder.ACTION_REMIND) ReadingReminder.post(context)
    }
}

/** Alarms are cleared by a reboot (and may be by an app update); put the daily one back. */
class ReadingReminderBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            ReadingReminder.rescheduleFromPrefs(context)
            // v2.7: Lock Screen Line's quiet daily alarm (only when the reader turned it on).
            LockScreenLine.rescheduleFromPrefs(context)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReadingReminderDialog(
    palette: ThemePalette,
    enabled: Boolean,
    hour: Int,
    minute: Int,
    readingBook: BookVolume?,
    onSave: (enabled: Boolean, hour: Int, minute: Int) -> Unit,
    onDismiss: () -> Unit
) {
    var on by remember { mutableStateOf(enabled) }
    val timeState = rememberTimePickerState(initialHour = hour, initialMinute = minute, is24Hour = false)
    val context = LocalContext.current
    var preview by remember(readingBook) { mutableStateOf(ReadingReminder.previewFor(readingBook)) }
    LaunchedEffect(readingBook) {
        withContext(Dispatchers.IO) { ReadingReminder.morningLine(context) }?.let { preview = it }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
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
            Column(
                modifier = Modifier
                    .padding(14.dp)
                    .widthIn(max = 460.dp)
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
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SectionLabel("Gentle reminder", palette)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        SerifHeading("A nudge to read, once a day", palette, fontSize = 21)
                        Text(
                            if (on) "On · every day at ${ReadingReminder.timeLabel(timeState.hour, timeState.minute)}" else "Off",
                            fontSize = 12.sp,
                            color = if (on) palette.accentGold else palette.secondaryText
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Switch(
                        checked = on,
                        onCheckedChange = { on = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = palette.onAccent,
                            checkedTrackColor = palette.accentGold,
                            uncheckedThumbColor = palette.secondaryText,
                            uncheckedTrackColor = palette.cardSurface,
                            uncheckedBorderColor = palette.hairline(0.5f)
                        )
                    )
                }
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    // Colours come from the theme's Material scheme (gold primary on the room's surfaces).
                    TimePicker(state = timeState)
                }
                // Soft preview of what will arrive.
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
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(palette.accentGold.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("📖", fontSize = 13.sp)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("Your reading room", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryText)
                        Text(preview, fontSize = 12.sp, lineHeight = 17.sp, fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic, color = palette.secondaryText)
                    }
                }
                Text(
                    "Android may deliver it a little before or after the exact minute to save battery. Never more than one a day.",
                    fontSize = 10.sp,
                    lineHeight = 14.sp,
                    color = palette.secondaryText
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlineButton(text = "Cancel", onClick = onDismiss, palette = palette, modifier = Modifier.weight(1f), height = 44.dp, fontSize = 12)
                    GoldButton(
                        text = "Save",
                        onClick = { onSave(on, timeState.hour, timeState.minute) },
                        palette = palette,
                        modifier = Modifier.weight(1f),
                        height = 44.dp,
                        fontSize = 12
                    )
                }
            }
        }
    }
}
