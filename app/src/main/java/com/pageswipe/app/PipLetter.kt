package com.pageswipe.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MailOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

// ---------------------------------------------------------------------------------------------------------------
// v3.6.4 "Pip's monthly letter". On the 1st of each month Pip leaves a small letter about the month before: flowers
// grown in the Meadow, Book Pharmacy stories read, books kept and finished, and one line worth keeping (a line the
// reader saved, else a story's takeaway). A stat that is zero is left out; a month with nothing in it gets a short
// kind letter with no numbers. No scores, no streaks, no comparisons, nothing about feelings.
// Delivery: (1) a quiet notification on the 1st around 9:00 (WorkManager, only when notifications are allowed and
// "Pip's monthly letter" is on in Settings › Daily notifications); (2) in the app, on the next open on/after the 1st,
// once the opening, Pip's question / tour, the first-run offers, the mood check-in and the Morning Edition are out
// of the way, Pip flies in with a sealed letter. The last 12 letters are kept (Settings › Pip's letters), each month
// shows once, and a phone gets no letter for a month before it first opened the app. The same host brings back the
// notes from FutureNotes.kt. PipLetterCalendar and PipLetterWriter are pure Kotlin (unit-tested on the JVM).
// ---------------------------------------------------------------------------------------------------------------

/** One kept letter. [month]: a [PipLetterCalendar] month index. */
internal class PipLetter(val month: Int, val title: String, val lines: List<String>, val writtenAt: Long)

/** One month, as Pip's letter tells it. A zero is never mentioned. */
internal class PipLetterStats(
    val flowers: Int = 0,
    val stories: Int = 0,
    val booksKept: Int = 0,
    val booksFinished: Int = 0,
    /** A line the reader saved ([favouriteIsOwn]) or a story's takeaway; null = none. */
    val favouriteLine: String? = null,
    /** The book a saved line came from (title), if known. */
    val favouriteFrom: String? = null,
    val favouriteIsOwn: Boolean = false,
) {
    val isEmpty: Boolean
        get() = flowers <= 0 && stories <= 0 && booksKept <= 0 && booksFinished <= 0 && favouriteLine.isNullOrBlank()
}

/** Month arithmetic and the delivery rules (no Android types). A month index is year * 12 + (month - 1). */
internal object PipLetterCalendar {
    const val NONE = -1
    const val NOTIFY_HOUR = 9
    const val NOTIFY_FROM_HOUR = 8
    const val NOTIFY_UNTIL_HOUR = 21

    val MONTHS = listOf(
        "January", "February", "March", "April", "May", "June",
        "July", "August", "September", "October", "November", "December"
    )

    fun index(year: Int, month: Int): Int = year * 12 + (month - 1)

    fun index(date: LocalDate): Int = index(date.year, date.monthValue)

    fun yearOf(index: Int): Int = Math.floorDiv(index, 12)

    fun monthOf(index: Int): Int = Math.floorMod(index, 12) + 1

    fun monthName(index: Int): String = MONTHS[monthOf(index) - 1]

    fun title(index: Int): String = "${monthName(index)} ${yearOf(index)}"

    fun firstDay(index: Int): LocalDate = LocalDate.of(yearOf(index), monthOf(index), 1)

    /**
     * The month a letter opened [today] tells about: the month before, if this phone already used the app then
     * ([firstSeen]) and its letter has not been shown ([lastShown]); else null. Months skipped while away never get
     * a letter later, and no month is shown twice.
     */
    fun monthToSummarise(today: LocalDate, firstSeen: Int, lastShown: Int): Int? {
        if (firstSeen == NONE) return null
        val prev = index(today) - 1
        if (prev < firstSeen || prev <= lastShown) return null
        return prev
    }

    /** The notification: on the 1st between 8:00 and 21:00, once per letter, only while the letter is unseen. */
    fun shouldNotify(now: LocalDateTime, firstSeen: Int, lastShown: Int, lastNotified: Int): Boolean {
        if (now.dayOfMonth != 1 || now.hour < NOTIFY_FROM_HOUR || now.hour >= NOTIFY_UNTIL_HOUR) return false
        val target = monthToSummarise(now.toLocalDate(), firstSeen, lastShown) ?: return false
        return target > lastNotified
    }

    /**
     * When to check next: 9:00 on the coming 1st (today's, if it is the 1st before 9:00). [catchUp] (after a reboot
     * or a clock change): on the 1st during the day, in a couple of minutes.
     */
    fun nextCheck(now: LocalDateTime, catchUp: Boolean): LocalDateTime {
        val today = now.toLocalDate()
        if (today.dayOfMonth == 1) {
            val nine = today.atTime(NOTIFY_HOUR, 0)
            if (now.isBefore(nine)) return nine
            if (catchUp && now.hour < NOTIFY_UNTIL_HOUR - 1) return now.plusMinutes(2)
        }
        return today.withDayOfMonth(1).plusMonths(1).atTime(NOTIFY_HOUR, 0)
    }
}

/**
 * Pip's letter from a template bank: 3 to 6 short lines in the second person, signed "— Pip". Zero stats are left
 * out; a month with nothing in it gets a short letter with no numbers. The same month and stats always give the same
 * letter (the choice of lines follows [seed], the month by default).
 */
internal object PipLetterWriter {
    const val SIGNATURE = "— Pip"
    private const val MAX_QUOTE = 150

    private val OPENERS = listOf(
        "Here's a little look back at {m}.",
        "I flew back through {m} with my lantern. Here's what I found.",
        "{m} has folded itself away. Here's what it held.",
        "A few small things from {m}, kept safe for you.",
    )
    private val QUIET_OPENERS = listOf(
        "The fireflies kept your lantern lit through {m}.",
        "I kept a lantern glowing for you all through {m}.",
        "{m} drifted by softly here in Leafwhirl.",
    )
    private val QUIET_MIDDLES = listOf(
        "Whenever you'd like a story, there's one here for you.",
        "The shelves and the Meadow are here whenever you are.",
        "There's a cosy corner here, whenever you want it.",
    )
    private val QUIET_CLOSINGS = listOf(
        "Wishing you a gentle {n}.",
        "Take good care of yourself.",
        "",
    )
    private val CLOSINGS = listOf(
        "Thank you for letting me light the way.",
        "I'm glad you were here.",
        "Here's to the pages ahead.",
        "Wishing you a gentle {n}.",
    )
    private val WORDS = listOf(
        "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve"
    )

    fun write(month: Int, stats: PipLetterStats, seed: Int = month): List<String> {
        val m = PipLetterCalendar.monthName(month)
        val n = PipLetterCalendar.monthName(month + 1)
        val out = ArrayList<String>()
        if (stats.isEmpty) {
            out.add(fill(pick(QUIET_OPENERS, seed, 1), m, n))
            out.add(pick(QUIET_MIDDLES, seed, 2))
            val close = pick(QUIET_CLOSINGS, seed, 3)
            if (close.isNotEmpty()) out.add(fill(close, m, n))
            out.add(SIGNATURE)
            return out
        }
        out.add(fill(pick(OPENERS, seed, 4), m, n))
        if (stats.flowers > 0) out.add(flowerLine(stats.flowers, seed))
        if (stats.stories > 0) out.add(storyLine(stats.stories, seed))
        if (stats.booksKept > 0 || stats.booksFinished > 0) out.add(bookLine(stats.booksKept, stats.booksFinished, seed))
        val quote = quoteLine(stats)
        if (quote != null) out.add(quote)
        // Five lines at most before the signature.
        if (out.size <= 4) out.add(fill(pick(CLOSINGS, seed, 5), m, n))
        out.add(SIGNATURE)
        return out
    }

    private fun flowerLine(count: Int, seed: Int): String =
        if (count == 1) {
            pick(listOf("A new flower opened in your Meadow.", "Your Meadow grew one new flower."), seed, 6)
        } else {
            pick(listOf("${cap(words(count))} new flowers opened in your Meadow.", "Your Meadow grew ${words(count)} new flowers."), seed, 6)
        }

    private fun storyLine(count: Int, seed: Int): String =
        if (count == 1) {
            pick(listOf("You read a story in the Book Pharmacy.", "A story from the Book Pharmacy kept you company."), seed, 7)
        } else {
            pick(
                listOf("You read ${words(count)} stories in the Book Pharmacy.", "${cap(words(count))} stories from the Book Pharmacy kept you company."),
                seed,
                7
            )
        }

    private fun bookLine(kept: Int, finished: Int, seed: Int): String = when {
        kept > 0 && finished > 0 -> "You kept ${books(kept)} for later and turned the last page of ${books(finished)}."
        kept > 0 -> pick(listOf("You kept ${books(kept)} for later.", "${cap(books(kept))} found a place on your shelf."), seed, 8)
        else -> pick(listOf("You turned the last page of ${books(finished)}.", "You finished ${books(finished)}."), seed, 8)
    }

    private fun quoteLine(stats: PipLetterStats): String? {
        val q = clip(stats.favouriteLine ?: return null) ?: return null
        val from = stats.favouriteFrom?.trim().orEmpty()
        return when {
            stats.favouriteIsOwn && from.isNotEmpty() -> "A line you saved from $from: “$q”"
            stats.favouriteIsOwn -> "A line you saved: “$q”"
            else -> "A line from a story you read: “$q”"
        }
    }

    /** One tidy line: no surrounding quote marks, single spaces, at most [MAX_QUOTE] characters (cut at a word). */
    fun clip(raw: String): String? {
        var t = raw.replace(Regex("\\s+"), " ").trim()
        t = t.trim('"', '“', '”', '\'', '‘', '’').trim()
        if (t.isEmpty()) return null
        if (t.length <= MAX_QUOTE) return t
        val cut = t.lastIndexOf(' ', MAX_QUOTE - 1)
        val head = if (cut >= MAX_QUOTE / 2) t.substring(0, cut) else t.substring(0, MAX_QUOTE - 1)
        return head.trimEnd(',', ';', ':', '.', ' ', '—', '-') + "…"
    }

    private fun books(count: Int): String = if (count == 1) "a book" else "${words(count)} books"

    private fun words(count: Int): String = if (count in 0 until WORDS.size) WORDS[count] else count.toString()

    private fun cap(s: String): String = s.replaceFirstChar { it.uppercaseChar() }

    private fun fill(template: String, month: String, next: String): String =
        template.replace("{m}", month).replace("{n}", next)

    private fun <T> pick(list: List<T>, seed: Int, salt: Int): T =
        list[Math.floorMod(seed * 31 + salt * 17 + (seed ushr 3), list.size)]
}

/**
 * The letters file (filesDir/pip_letters.json, the last 12), the per-phone delivery state (SharedPreferences
 * "leafwhirl_pip_letter": first month seen, last month shown / notified, the notification switch) and the monthly
 * WorkManager check. Call off the main thread unless noted.
 */
internal object PipLetters {
    const val CHANNEL_ID = "pip_letters"
    private const val PREFS = "leafwhirl_pip_letter"
    private const val KEY_FIRST_SEEN = "first_seen_month"
    private const val KEY_LAST_SHOWN = "last_shown_month"
    private const val KEY_LAST_NOTIFIED = "last_notified_month"
    private const val KEY_NOTIFY = "notify_on"
    private const val FILE = "pip_letters.json"
    private const val KEEP = 12
    private const val WORK_NAME = "pip_monthly_letter"
    private const val REQUEST_OPEN = 4161
    private const val NOTIFICATION_ID = 4162

    private val lock = Any()

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun file(context: Context) = File(context.applicationContext.filesDir, FILE)

    /** Every open: remembers the first month this phone used the app, and keeps the monthly check scheduled. */
    fun onAppOpen(context: Context) {
        runCatching { synchronized(lock) { ensureFirstSeen(context) } }
        schedule(context, replace = false, catchUp = false)
    }

    /** After a reboot, an app update, or a clock / time-zone change: re-aim the check at 9:00 local time. */
    fun onClockChanged(context: Context) {
        schedule(context, replace = true, catchUp = true)
    }

    private fun ensureFirstSeen(context: Context): Int {
        val p = prefs(context)
        val have = p.getInt(KEY_FIRST_SEEN, PipLetterCalendar.NONE)
        if (have != PipLetterCalendar.NONE) return have
        val now = PipLetterCalendar.index(LocalDate.now())
        p.edit().putInt(KEY_FIRST_SEEN, now).apply()
        return now
    }

    /**
     * "Pip's monthly letter" notification switch (Settings › Daily notifications). Until the reader sets it, it
     * follows the daily notifications: on when either of them is on. Cheap (SharedPreferences).
     */
    fun notifyOn(context: Context): Boolean = runCatching {
        val p = prefs(context)
        if (p.contains(KEY_NOTIFY)) p.getBoolean(KEY_NOTIFY, true) else ReadingReminder.anyDailyOn(context)
    }.getOrDefault(false)

    fun setNotifyOn(context: Context, on: Boolean) {
        runCatching { prefs(context).edit().putBoolean(KEY_NOTIFY, on).apply() }
    }

    /**
     * The letter to hand over on this open, written now from [books] and the app's records, kept, and marked as
     * shown (so its month never shows twice); null when none is due.
     */
    fun takeDueLetter(context: Context, books: List<BookVolume>, today: LocalDate = LocalDate.now()): PipLetter? = runCatching {
        synchronized(lock) {
            val first = ensureFirstSeen(context)
            val p = prefs(context)
            val month = PipLetterCalendar.monthToSummarise(today, first, p.getInt(KEY_LAST_SHOWN, PipLetterCalendar.NONE))
                ?: return@synchronized null
            val stats = gatherStats(context, month, books)
            val letter = PipLetter(month, PipLetterCalendar.title(month), PipLetterWriter.write(month, stats), System.currentTimeMillis())
            val all = read(context)
            all.removeAll { it.month == month }
            all.add(letter)
            all.sortBy { it.month }
            while (all.size > KEEP) all.removeAt(0)
            write(context, all)
            p.edit().putInt(KEY_LAST_SHOWN, month).apply()
            runCatching { NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID) }
            letter
        }
    }.getOrNull()

    /** Every kept letter, newest first. */
    fun all(context: Context): List<PipLetter> = runCatching {
        synchronized(lock) { read(context).sortedByDescending { it.month } }
    }.getOrDefault(emptyList())

    private fun gatherStats(context: Context, month: Int, books: List<BookVolume>): PipLetterStats {
        val zone = ZoneId.systemDefault()
        val first = PipLetterCalendar.firstDay(month)
        val next = first.plusMonths(1)
        val startDay = first.toEpochDay()
        val endDay = next.toEpochDay()
        val startMs = first.atStartOfDay(zone).toInstant().toEpochMilli()
        val endMs = next.atStartOfDay(zone).toInstant().toEpochMilli()
        val flowers = runCatching { LighterDays.read(context).days.count { it in startDay until endDay } }.getOrDefault(0)
        val read = runCatching { PharmacyEngine.readList(context).filter { it.time in startMs until endMs } }.getOrDefault(emptyList())
        val kept = books.count { !it.isDismissed && it.savedAt in startMs until endMs }
        val finished = books.count { it.finishedAt in startMs until endMs }
        // One line worth keeping: a line the reader saved that month, else a takeaway from a story read (a hearted
        // one first, then a good-day one, then any).
        val saved = ArrayList<Pair<String, String>>()
        for (b in books) {
            for (h in b.highlights) {
                if (h.createdAt in startMs until endMs && h.text.isNotBlank()) saved.add(Pair(b.title, h.text))
            }
        }
        var line: String? = null
        var from: String? = null
        var own = false
        if (saved.isNotEmpty()) {
            val chosen = saved[Math.floorMod(month, saved.size)]
            from = chosen.first.trim().take(80)
            line = chosen.second
            own = true
        } else {
            val withTake = read.filter { it.story.takeaway.isNotBlank() }
            val pool = withTake.filter { it.favourite }
                .ifEmpty { withTake.filter { PharmacyGuide.isGoodDay(it.feelingKey) } }
                .ifEmpty { withTake }
            if (pool.isNotEmpty()) line = pool[Math.floorMod(month, pool.size)].story.takeaway
        }
        return PipLetterStats(
            flowers = flowers,
            stories = read.size,
            booksKept = kept,
            booksFinished = finished,
            favouriteLine = line,
            favouriteFrom = from,
            favouriteIsOwn = own
        )
    }

    // ---- The monthly check (WorkManager) ---------------------------------------------------------------------

    /** Schedules the next check (9:00 local on the coming 1st). [replace] false keeps a check already waiting. */
    fun schedule(context: Context, replace: Boolean, catchUp: Boolean) {
        runCatching {
            val now = ZonedDateTime.now()
            val at = PipLetterCalendar.nextCheck(now.toLocalDateTime(), catchUp).atZone(now.zone)
            val delayMs = Duration.between(now, at).toMillis().coerceAtLeast(60_000L)
            val request = OneTimeWorkRequestBuilder<PipLetterWorker>()
                .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                WORK_NAME,
                if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
                request
            )
        }
    }

    /** The worker's check: on the 1st, a quiet "Pip left you a letter" once, if allowed and the letter is unseen. */
    fun onCheck(context: Context) {
        val p = prefs(context)
        val now = LocalDateTime.now()
        val first = p.getInt(KEY_FIRST_SEEN, PipLetterCalendar.NONE)
        val shown = p.getInt(KEY_LAST_SHOWN, PipLetterCalendar.NONE)
        val notified = p.getInt(KEY_LAST_NOTIFIED, PipLetterCalendar.NONE)
        if (!PipLetterCalendar.shouldNotify(now, first, shown, notified)) return
        val target = PipLetterCalendar.monthToSummarise(now.toLocalDate(), first, shown) ?: return
        if (!notifyOn(context) || !ReadingReminder.notificationsAllowed(context)) return
        if (post(context, target)) p.edit().putInt(KEY_LAST_NOTIFIED, target).commit()
    }

    private fun ensureChannel(context: Context) {
        runCatching {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(CHANNEL_ID, "Pip's letters", NotificationManager.IMPORTANCE_LOW)
            channel.description = "A quiet note on the 1st of each month when Pip leaves you a letter."
            channel.setShowBadge(false)
            manager.createNotificationChannel(channel)
        }
    }

    private fun post(context: Context, month: Int): Boolean {
        ensureChannel(context)
        val open = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            context,
            REQUEST_OPEN,
            open,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_book)
            .setContentTitle("Pip left you a letter")
            .setContentText("A little look back at ${PipLetterCalendar.monthName(month)} is waiting in Leafwhirl.")
            .setColor(0xFFC9A86A.toInt())
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
        return try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, builder.build())
            true
        } catch (e: SecurityException) {
            // Notifications were turned off between the check and the post.
            false
        }
    }

    // ---- Backups (optional field for the coordinator / backup engineer) -----------------------------------------

    /** The kept letters as JSON (the file's own format), or null when there are none. */
    fun exportJson(context: Context): String? = runCatching {
        synchronized(lock) {
            val letters = read(context)
            if (letters.isEmpty()) null else toJson(letters).toString()
        }
    }.getOrNull()

    /**
     * Adds the letters in [raw] (from [exportJson]) for months this phone lacks, keeps the newest 12, and marks
     * those months as shown so none arrives a second time. The same month on both sides keeps this phone's letter,
     * or the backup's when [preferIncoming] (Replace everything). True when it parsed.
     */
    fun importJson(context: Context, raw: String?, preferIncoming: Boolean = false): Boolean {
        if (raw.isNullOrBlank()) return false
        return runCatching {
            synchronized(lock) {
                val incoming = parse(JSONObject(raw))
                val letters = read(context)
                if (preferIncoming) {
                    val theirs = HashSet<Int>()
                    for (l in incoming) theirs.add(l.month)
                    letters.removeAll { it.month in theirs }
                }
                val have = HashSet<Int>()
                for (l in letters) have.add(l.month)
                for (l in incoming) if (have.add(l.month)) letters.add(l)
                letters.sortBy { it.month }
                while (letters.size > KEEP) letters.removeAt(0)
                write(context, letters)
                val newest = incoming.maxOfOrNull { it.month }
                val p = prefs(context)
                if (newest != null && newest > p.getInt(KEY_LAST_SHOWN, PipLetterCalendar.NONE)) {
                    p.edit().putInt(KEY_LAST_SHOWN, newest).apply()
                }
                true
            }
        }.getOrDefault(false)
    }

    private fun read(context: Context): ArrayList<PipLetter> {
        val f = file(context)
        if (!f.isFile) return ArrayList()
        return try {
            parse(JSONObject(f.readText()))
        } catch (_: Exception) {
            ArrayList()
        }
    }

    private fun write(context: Context, letters: List<PipLetter>) {
        val f = file(context)
        val tmp = File(f.parentFile, "$FILE.part")
        tmp.writeText(toJson(letters).toString())
        if (!tmp.renameTo(f)) {
            f.writeText(tmp.readText())
            tmp.delete()
        }
    }

    private fun toJson(letters: List<PipLetter>): JSONObject {
        val arr = JSONArray()
        for (l in letters) {
            val o = JSONObject()
            o.put("month", l.month)
            o.put("title", l.title)
            val lines = JSONArray()
            for (line in l.lines) lines.put(line)
            o.put("lines", lines)
            o.put("at", l.writtenAt)
            arr.put(o)
        }
        val root = JSONObject()
        root.put("v", 1)
        root.put("letters", arr)
        return root
    }

    private fun parse(root: JSONObject): ArrayList<PipLetter> {
        val out = ArrayList<PipLetter>()
        val arr = root.optJSONArray("letters") ?: return out
        val seen = HashSet<Int>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val month = o.optInt("month", PipLetterCalendar.NONE)
            if (month <= 0 || !seen.add(month)) continue
            val linesArr = o.optJSONArray("lines") ?: continue
            val lines = ArrayList<String>()
            for (j in 0 until linesArr.length()) {
                val line = linesArr.optString(j).trim()
                if (line.isNotEmpty()) lines.add(line)
            }
            if (lines.isEmpty()) continue
            val title = o.optString("title").ifBlank { PipLetterCalendar.title(month) }
            out.add(PipLetter(month, title, lines, o.optLong("at", 0L)))
        }
        return out
    }
}

/** WorkManager's monthly check: posts Pip's quiet notification when it is due, then schedules the next check. */
class PipLetterWorker(appContext: Context, params: WorkerParameters) : Worker(appContext, params) {
    override fun doWork(): Result {
        val app = applicationContext
        try {
            PipLetters.onCheck(app)
        } catch (e: Exception) {
            // Never crash from a background check.
        }
        // REPLACE stands in for this (finished) run; the next check is a month away.
        PipLetters.schedule(app, replace = true, catchUp = false)
        return Result.success()
    }
}

// ---- In the app -------------------------------------------------------------------------------------------------

/** Pip's letter and returning-note state, shared from the app root. */
@Stable
internal class PipLetterState {
    /** A letter waiting to be handed over (or on screen). */
    var letter by mutableStateOf<PipLetter?>(null)

    /** A note Pip is bringing back (or on screen). */
    var note by mutableStateOf<FutureNote?>(null)

    /** The letter or the note is on screen. */
    var onScreen by mutableStateOf(false)

    /** Settings › Pip's letters is open. */
    var lettersOpen by mutableStateOf(false)

    /** Something of Pip's letters covers the app: other popups wait. */
    val covering: Boolean get() = lettersOpen || onScreen
}

@Composable
internal fun rememberPipLetterState(): PipLetterState = remember { PipLetterState() }

// The parchment of Pip's letters and the notes he brings back (FutureNotes.kt): the same in every room.
internal val LetterPaper = Color(0xFFF4EBDA)
internal val LetterPaperDeep = Color(0xFFEADCC0)
internal val LetterInk = Color(0xFF2E2418)
internal val LetterInkSoft = Color(0xFF6B5A44)
internal val LetterGold = Color(0xFF8C6A2E)
internal val LetterEdge = Color(0xFFD2BE96)

private const val LETTER_POSE_FLY = 0
private const val LETTER_POSE_POINT = 1
private const val LETTER_POSE_SIT = 2

/**
 * Pip's letter / returning note over the whole window, once the app is quiet ([ready]: the opening, Pip's question
 * and tour, the first-run offers, the mood check-in, the Morning Edition and every other window have gone). Checked
 * once per open (each time the app comes to the foreground): a due letter first; otherwise, in the evening, a note
 * that is due. Also hosts Settings › Pip's letters.
 */
@Composable
internal fun PipLetterHost(
    state: PipLetterState,
    palette: ThemePalette,
    calmMotion: Boolean,
    books: List<BookVolume>,
    ready: Boolean,
) {
    val context = LocalContext.current
    val app = context.applicationContext
    val scope = rememberCoroutineScope()
    val latestBooks by rememberUpdatedState(books)
    var openTick by remember { mutableIntStateOf(0) }
    var checkedTick by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) openTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { PipLetters.onAppOpen(app) }
    }
    LaunchedEffect(openTick, ready) {
        if (!ready || openTick == 0 || openTick == checkedTick || busy || state.letter != null || state.note != null) return@LaunchedEffect
        // A breath after whatever was on screen has gone.
        delay(700L)
        checkedTick = openTick
        busy = true
        scope.launch {
            val shelf = latestBooks
            val found = withContext(Dispatchers.IO) {
                val letter = PipLetters.takeDueLetter(app, shelf)
                Pair(letter, if (letter == null) FutureNotes.takeDue(app) else null)
            }
            if (found.first != null) state.letter = found.first else if (found.second != null) state.note = found.second
            busy = false
        }
    }
    LaunchedEffect(ready, state.letter, state.note) {
        if (ready && !state.onScreen && (state.letter != null || state.note != null)) state.onScreen = true
    }

    fun close() {
        state.onScreen = false
        state.letter = null
        state.note = null
    }

    val art = rememberPipArt()
    val letter = state.letter
    val note = state.note
    if (state.onScreen && letter != null) {
        key(letter.month) {
            PipLetterArrival(art = art, letter = letter, palette = palette, calmMotion = calmMotion, onClose = { close() })
        }
    } else if (state.onScreen && note != null) {
        val today = remember(note.id) { LocalDate.now().toEpochDay() }
        key(note.id) {
            PipOverlayFrame(
                art = art,
                calmMotion = calmMotion,
                title = "A note from you",
                pose = { flying -> if (flying) LETTER_POSE_FLY else LETTER_POSE_SIT }
            ) {
                FutureNoteReturnCard(
                    note = note,
                    today = today,
                    onKeep = { close() },
                    onLetGo = {
                        val id = note.id
                        scope.launch { withContext(Dispatchers.IO) { FutureNotes.letGo(app, id) } }
                        close()
                    },
                    palette = palette
                )
            }
        }
    }
    if (state.lettersOpen) {
        PipLettersDialog(palette = palette, onDismiss = { state.lettersOpen = false })
    }
}

/** The sealed letter (tap to open), then the letter itself; Pip points at it, then sits while it is read. */
@Composable
private fun PipLetterArrival(
    art: PipArt?,
    letter: PipLetter,
    palette: ThemePalette,
    calmMotion: Boolean,
    onClose: () -> Unit,
) {
    var opened by remember { mutableStateOf(false) }
    val paperAlpha = remember { Animatable(1f) }
    LaunchedEffect(opened) {
        if (opened && !calmMotion) {
            paperAlpha.snapTo(0f)
            paperAlpha.animateTo(1f, tween(durationMillis = 320, easing = FastOutSlowInEasing))
        }
    }
    BackHandler { onClose() }
    val plain = LocalTextStyle.current.copy(shadow = null)
    PipOverlayFrame(
        art = art,
        calmMotion = calmMotion,
        title = "Pip's letter",
        pose = { flying -> if (flying) LETTER_POSE_FLY else if (opened) LETTER_POSE_SIT else LETTER_POSE_POINT }
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!opened) {
                SealedLetter(monthName = PipLetterCalendar.monthName(letter.month), onOpen = { opened = true })
                OutlineButton(
                    text = "Keep it for later",
                    onClick = onClose,
                    palette = palette,
                    modifier = Modifier.fillMaxWidth(),
                    height = 46.dp,
                    fontSize = 13,
                    contentColor = Color.White,
                    borderColor = Color.White.copy(alpha = 0.55f)
                )
            } else {
                Column(
                    Modifier.graphicsLayer { alpha = paperAlpha.value },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    PipLetterPaper(letter = letter)
                    GoldButton(text = "Close", onClick = onClose, palette = palette, modifier = Modifier.fillMaxWidth(), height = 48.dp, fontSize = 14)
                    Text(
                        "Pip keeps your letters in Settings › Pip's letters.",
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 11.sp,
                        textAlign = TextAlign.Center,
                        style = plain
                    )
                }
            }
        }
    }
}

/**
 * The scrim, Pip (flying in from the upper right unless calm motion, then [pose] — a hard swap) and the card,
 * centred in the safe area; a phone held sideways puts Pip beside the card. Takes every touch.
 */
@Composable
private fun PipOverlayFrame(
    art: PipArt?,
    calmMotion: Boolean,
    title: String,
    pose: (flying: Boolean) -> Int,
    content: @Composable () -> Unit,
) {
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        appear.animateTo(1f, tween(durationMillis = if (calmMotion) 280 else 900, easing = FastOutSlowInEasing))
    }
    val screen = LocalScreenShape.current
    val sideways = screen.isShortLandscape
    val pipH = if (sideways || screen.isWide) 140.dp else 120.dp
    val density = LocalDensity.current
    val rise = with(density) { 18.dp.toPx() }
    val flyX = with(density) { 170.dp.toPx() }
    val flyY = with(density) { 240.dp.toPx() }
    val latestPose by rememberUpdatedState(pose)
    val poseNow: () -> Int = { latestPose(!calmMotion && appear.value < 0.999f) }
    val pipFlight = Modifier.graphicsLayer {
        val a = appear.value
        compositingStrategy = CompositingStrategy.ModulateAlpha
        if (calmMotion) {
            alpha = a
        } else {
            alpha = (a * 3f).coerceIn(0f, 1f)
            translationX = (1f - a) * flyX
            translationY = -(1f - a) * flyY
        }
    }
    val cardShown = Modifier.graphicsLayer {
        compositingStrategy = CompositingStrategy.ModulateAlpha
        alpha = appear.value
        translationY = if (calmMotion) 0f else (1f - appear.value) * rise
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .letterCatchTouches()
            .drawBehind { drawRect(Color.Black.copy(alpha = 0.55f * appear.value)) }
            .semantics { paneTitle = title }
    ) {
        // Under the card: every stray touch stops here, so nothing beneath is swiped or opened.
        Box(Modifier.fillMaxSize().letterSwallowTouches())
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            if (sideways) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (art != null) {
                        PipPerched(art = art, height = pipH, calmMotion = calmMotion, pose = poseNow, modifier = pipFlight)
                        Spacer(Modifier.width(10.dp))
                    }
                    Box(
                        Modifier
                            .widthIn(max = 420.dp)
                            .then(cardShown)
                            .verticalScroll(rememberScrollState())
                    ) {
                        content()
                    }
                }
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (art != null) {
                        // Pip perches on the card's top edge (drawn above it).
                        PipPerched(
                            art = art,
                            height = pipH,
                            calmMotion = calmMotion,
                            pose = poseNow,
                            modifier = Modifier
                                .zIndex(1f)
                                .offset(y = 14.dp)
                                .then(pipFlight)
                        )
                    }
                    Box(
                        Modifier
                            .widthIn(max = 400.dp)
                            .then(cardShown)
                            .verticalScroll(rememberScrollState())
                    ) {
                        content()
                    }
                }
            }
        }
    }
}

/** Takes every touch on this element (the app beneath gets none) without consuming it, so buttons inside still work. */
private fun Modifier.letterCatchTouches(): Modifier = this.pointerInput(Unit) {
    val lastPass = PointerEventPass.Final
    awaitPointerEventScope { // kt_check:ignore (PointerInputScope member)
        while (true) {
            awaitPointerEvent(lastPass) // kt_check:ignore (AwaitPointerEventScope member)
        }
    }
}

/** Consumes every touch that reaches it; used on a full-size layer BELOW the card's buttons. */
private fun Modifier.letterSwallowTouches(): Modifier = this.pointerInput(Unit) {
    awaitPointerEventScope { // kt_check:ignore (PointerInputScope member)
        while (true) {
            val event = awaitPointerEvent() // kt_check:ignore (AwaitPointerEventScope member)
            event.changes.forEach { change -> change.consume() }
        }
    }
}

/** Pip's parchment: a soft paper gradient, a fine edge, room for a letter or a note. */
@Composable
internal fun LetterPaperColumn(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(6.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .shadow(16.dp, shape)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(LetterPaper, LetterPaperDeep)))
            .border(1.dp, LetterEdge, shape)
            .padding(start = 22.dp, end = 22.dp, top = 30.dp, bottom = 20.dp),
        content = content
    )
}

/** The sealed letter: folded parchment with Pip's wax seal. A tap opens it. */
@Composable
private fun SealedLetter(monthName: String, onOpen: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    val plain = LocalTextStyle.current.copy(shadow = null)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1.55f)
            .shadow(16.dp, shape)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(LetterPaper, LetterPaperDeep)))
            .border(1.dp, LetterEdge, shape)
            .drawBehind {
                // The flap's two folds meet under the seal; two fainter folds from the lower corners.
                val w = size.width
                val h = size.height
                val fold = Path().apply {
                    moveTo(0f, 0f)
                    lineTo(w / 2f, h * 0.5f)
                    lineTo(w, 0f)
                }
                drawPath(fold, LetterEdge, style = Stroke(width = 1.5.dp.toPx()))
                drawLine(LetterEdge.copy(alpha = 0.55f), Offset(0f, h), Offset(w * 0.4f, h * 0.62f), strokeWidth = 1.dp.toPx())
                drawLine(LetterEdge.copy(alpha = 0.55f), Offset(w, h), Offset(w * 0.6f, h * 0.62f), strokeWidth = 1.dp.toPx())
            }
            .clickable(role = Role.Button, onClickLabel = "Open the letter", onClick = onOpen)
    ) {
        PharmacyWaxSeal(
            Modifier
                .align(Alignment.Center)
                .size(58.dp)
        )
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                "A letter from Pip · $monthName",
                color = LetterInk,
                fontFamily = FontFamily.Serif,
                fontSize = 15.sp,
                textAlign = TextAlign.Center,
                style = plain
            )
            Text(
                "Tap to open",
                color = LetterInkSoft,
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                style = plain
            )
        }
    }
}

/** An opened letter on parchment: the month, the lines, Pip's signature on the right. */
@Composable
internal fun PipLetterPaper(letter: PipLetter, modifier: Modifier = Modifier) {
    val plain = LocalTextStyle.current.copy(shadow = null)
    LetterPaperColumn(modifier = modifier) {
        Text(
            letter.title.uppercase(),
            color = LetterGold,
            fontFamily = FontFamily.Serif,
            fontSize = 11.sp,
            letterSpacing = 1.8.sp,
            style = plain,
            modifier = Modifier.semantics { heading() }
        )
        Spacer(Modifier.height(12.dp))
        letter.lines.forEachIndexed { i, line ->
            val signature = i == letter.lines.lastIndex && line == PipLetterWriter.SIGNATURE
            Text(
                line,
                color = LetterInk,
                fontFamily = FontFamily.Serif,
                fontStyle = if (signature) FontStyle.Italic else FontStyle.Normal,
                fontSize = 17.sp,
                lineHeight = 25.sp,
                textAlign = if (signature) TextAlign.End else TextAlign.Start,
                style = plain,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = if (i == 0) 0.dp else 8.dp)
            )
        }
    }
}

/** The menu line's icon for "Pip's letters". */
@Composable
internal fun PipLetterMenuIcon(tint: Color) {
    Icon(Icons.Rounded.MailOutline, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
}

// ---- Settings › Pip's letters ------------------------------------------------------------------------------------

/** The last 12 letters and the notes the reader kept ("Notes from you"). */
@Composable
internal fun PipLettersDialog(palette: ThemePalette, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext
    val scope = rememberCoroutineScope()
    var tab by remember { mutableIntStateOf(0) }
    var letters by remember { mutableStateOf<List<PipLetter>?>(null) }
    var notes by remember { mutableStateOf<List<FutureNote>?>(null) }
    var waiting by remember { mutableIntStateOf(0) }
    var openLetter by remember { mutableStateOf<PipLetter?>(null) }
    var confirmId by remember { mutableStateOf<String?>(null) }
    val today = remember { LocalDate.now().toEpochDay() }
    LaunchedEffect(Unit) {
        val loaded = withContext(Dispatchers.IO) {
            Triple(PipLetters.all(app), FutureNotes.kept(app), FutureNotes.waitingCount(app))
        }
        letters = loaded.first
        notes = loaded.second
        waiting = loaded.third
    }
    val plain = LocalTextStyle.current.copy(shadow = null)
    FoldSafeDialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        BackHandler(enabled = openLetter != null) { openLetter = null }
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
            val short = LocalScreenShape.current.isShortLandscape
            Column(
                modifier = Modifier
                    .padding(horizontal = 14.dp, vertical = if (short) 6.dp else 14.dp)
                    .widthIn(max = if (short) 620.dp else 480.dp)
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
                SectionLabel("Pip's letters", palette)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    LetterTab(palette, "Letters", selected = tab == 0, modifier = Modifier.weight(1f)) {
                        tab = 0
                        confirmId = null
                    }
                    LetterTab(palette, "Notes from you", selected = tab == 1, modifier = Modifier.weight(1f)) {
                        tab = 1
                        openLetter = null
                    }
                }
                if (tab == 0) {
                    val list = letters
                    val shown = openLetter
                    when {
                        list == null -> Spacer(Modifier.height(40.dp))
                        shown != null -> {
                            PipLetterPaper(letter = shown)
                            OutlineButton(
                                text = "All letters",
                                onClick = { openLetter = null },
                                palette = palette,
                                modifier = Modifier.fillMaxWidth(),
                                height = 44.dp,
                                fontSize = 13
                            )
                        }
                        list.isEmpty() -> PlainNote(
                            palette,
                            "Pip leaves a letter on the 1st of each month: a little look back at the month before. " +
                                "The first one is on its way."
                        )
                        else -> {
                            for (l in list) {
                                LetterRow(palette, l) { openLetter = l }
                            }
                        }
                    }
                } else {
                    val list = notes
                    when {
                        list == null -> Spacer(Modifier.height(40.dp))
                        list.isEmpty() -> PlainNote(
                            palette,
                            "After a Book Pharmacy story you can leave one line for future you. Pip brings it back one " +
                                "evening, a few weeks later, and the notes you keep live here."
                        )
                        else -> {
                            for (n in list) {
                                NoteRow(
                                    palette = palette,
                                    note = n,
                                    today = today,
                                    confirming = confirmId == n.id,
                                    onAsk = { confirmId = n.id },
                                    onKeep = { confirmId = null },
                                    onLetGo = {
                                        val id = n.id
                                        confirmId = null
                                        notes = notes?.filterNot { it.id == id }
                                        scope.launch { withContext(Dispatchers.IO) { FutureNotes.letGo(app, id) } }
                                    }
                                )
                            }
                        }
                    }
                    if (waiting > 0) {
                        Text(
                            if (waiting == 1) "One note is on its way back to you." else "$waiting notes are on their way back to you.",
                            color = palette.secondaryText,
                            fontFamily = FontFamily.Serif,
                            fontStyle = FontStyle.Italic,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center,
                            style = plain,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                GoldButton(text = "Close", onClick = onDismiss, palette = palette, modifier = Modifier.fillMaxWidth(), height = 48.dp, fontSize = 13)
            }
        }
    }
}

@Composable
private fun LetterTab(palette: ThemePalette, label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(shape)
            .background(if (selected) palette.accentGold.copy(alpha = 0.16f) else Color.Transparent)
            .border(1.dp, palette.accentGold.copy(alpha = if (selected) 0.8f else 0.3f), shape)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (selected) palette.accentGold else palette.secondaryText,
            fontFamily = FontFamily.Serif,
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun PlainNote(palette: ThemePalette, text: String) {
    Text(
        text,
        color = palette.secondaryText,
        fontSize = 13.sp,
        lineHeight = 19.sp,
        modifier = Modifier.padding(vertical = 6.dp)
    )
}

@Composable
private fun LetterRow(palette: ThemePalette, letter: PipLetter, onOpen: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.cardSurface)
            .border(1.dp, palette.hairline(0.3f), shape)
            .clickable(role = Role.Button, onClickLabel = "Read the letter", onClick = onOpen)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PharmacyWaxSeal(Modifier.size(30.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                letter.title,
                color = palette.primaryText,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Medium,
                fontSize = 16.sp
            )
            Text(
                letter.lines.firstOrNull().orEmpty(),
                color = palette.secondaryText,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun NoteRow(
    palette: ThemePalette,
    note: FutureNote,
    today: Long,
    confirming: Boolean,
    onAsk: () -> Unit,
    onKeep: () -> Unit,
    onLetGo: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.cardSurface)
            .border(1.dp, palette.hairline(0.3f), shape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            "“${note.text}”",
            color = palette.primaryText,
            fontFamily = FontFamily.Serif,
            fontStyle = FontStyle.Italic,
            fontSize = 16.sp,
            lineHeight = 22.sp
        )
        val written = "Written ${FutureNoteRules.dateInWords(note.writtenDay, today)}"
        Text(
            if (note.title.isNotBlank()) "$written · after “${note.title}”" else written,
            color = palette.secondaryText,
            fontSize = 11.sp,
            lineHeight = 15.sp
        )
        if (confirming) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Let this note go?", color = palette.primaryText, fontSize = 12.sp, modifier = Modifier.weight(1f))
                OutlineButton(text = "Keep", onClick = onKeep, palette = palette, height = 36.dp, fontSize = 12)
                GoldButton(text = "Let it go", onClick = onLetGo, palette = palette, height = 36.dp, fontSize = 12)
            }
        } else {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                Text(
                    "Let it go",
                    color = palette.secondaryText,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(role = Role.Button, onClick = onAsk)
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                )
            }
        }
    }
}

// ---- Settings › Daily notifications: the third row ---------------------------------------------------------------

/** "Pip's monthly letter" on / off, under the two daily notifications (ReadingReminderDialog). */
@Composable
internal fun PipLetterNotifyRow(palette: ThemePalette, on: Boolean, onToggle: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                "Pip's monthly letter",
                fontFamily = FontFamily.Serif,
                fontSize = 16.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Medium,
                color = palette.primaryText
            )
            Text(
                "A quiet note on the 1st of each month, around 9:00 AM, when Pip leaves you a letter",
                fontSize = 11.sp,
                lineHeight = 15.sp,
                color = palette.secondaryText
            )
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
}
