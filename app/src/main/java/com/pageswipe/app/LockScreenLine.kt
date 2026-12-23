package com.pageswipe.app

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.WallpaperManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

// ---------------------------------------------------------------------------
// v2.7 Lock Screen Line (optional, off by default): the day's quote drawn as a
// portrait card in the current room's palette and set as the lock-screen wallpaper.
// Updated when the app opens on a new day and by a quiet daily alarm (no
// notification). Uses the same never-repeating quote order as Quote of the Open.
// Some phones don't allow apps to change the lock screen; every failure is caught.
// ---------------------------------------------------------------------------

object LockScreenLine {
    private const val PREFS = "pageswipe_lock_line"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_THEME = "theme"
    private const val KEY_NIGHT = "night"
    private const val KEY_DAY = "set_day"
    private const val KEY_HASH = "set_quote_hash"
    private const val KEY_SET_THEME = "set_theme"
    private const val KEY_SET_NIGHT = "set_night"
    private const val KEY_ALARM_QUOTE_PENDING = "alarm_quote_pending"
    // v2.8.1: the morning notification chose today's quote before the first open.
    private const val KEY_DIGEST_DAY = "digest_quote_day"
    private const val KEY_DIGEST_PENDING = "digest_quote_pending"
    private const val REQUEST_ALARM = 4121
    const val ACTION_REFRESH = "com.pageswipe.app.action.LOCK_SCREEN_LINE"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun today(): Long = LocalDate.now().toEpochDay()

    /** Mirrors the setting and room for the alarm receiver, and keeps the daily alarm in step. Cheap. */
    fun configure(context: Context, enabled: Boolean, theme: AppVisualTheme, night: Boolean) {
        runCatching {
            prefs(context).edit()
                .putBoolean(KEY_ENABLED, enabled)
                .putString(KEY_THEME, theme.name)
                .putBoolean(KEY_NIGHT, night)
                .apply()
            if (enabled) ensureScheduled(context) else cancel(context)
        }
    }

    fun rescheduleFromPrefs(context: Context) {
        runCatching {
            if (prefs(context).getBoolean(KEY_ENABLED, false)) schedule(context)
        }
    }

    /**
     * True once when the daily alarm already chose today's quote before the first app open, so that open
     * shows the same quote (QuoteOfTheOpen.current) instead of advancing to a new one.
     */
    fun takeAlarmQuoteForOpen(context: Context): Boolean = runCatching {
        val p = prefs(context)
        if (p.getBoolean(KEY_DIGEST_PENDING, false)) {
            p.edit().putBoolean(KEY_DIGEST_PENDING, false).apply()
            if (p.getLong(KEY_DIGEST_DAY, -1L) == today()) {
                if (p.getBoolean(KEY_ALARM_QUOTE_PENDING, false)) p.edit().putBoolean(KEY_ALARM_QUOTE_PENDING, false).apply()
                return@runCatching true
            }
        }
        if (!p.getBoolean(KEY_ALARM_QUOTE_PENDING, false)) return@runCatching false
        p.edit().putBoolean(KEY_ALARM_QUOTE_PENDING, false).apply()
        p.getBoolean(KEY_ENABLED, false) && p.getLong(KEY_DAY, -1L) == today()
    }.getOrDefault(false)

    /**
     * From the app: sets today's line if it isn't set yet (with [preferred], the masthead quote of this
     * open), or redraws today's quote when the room or its lighting changed. null = nothing to do,
     * true = set, false = this phone refused.
     */
    suspend fun refresh(context: Context, preferred: BookQuote?, theme: AppVisualTheme, night: Boolean): Boolean? =
        withContext(Dispatchers.IO) {
            runCatching {
                val p = prefs(context)
                val day = today()
                val quote: BookQuote? = if (p.getLong(KEY_DAY, -1L) == day && p.contains(KEY_HASH)) {
                    val sameLook = p.getString(KEY_SET_THEME, null) == theme.name && p.getBoolean(KEY_SET_NIGHT, false) == night
                    if (sameLook) return@runCatching null
                    val wanted = p.getInt(KEY_HASH, 0)
                    BookQuoteLibrary.all.firstOrNull { QuoteOfTheOpen.quoteHash(it) == wanted } ?: preferred
                } else {
                    preferred ?: QuoteOfTheOpen.current(context)
                }
                if (quote == null) return@runCatching null
                val ok = setQuote(context, quote, theme, night)
                if (ok) record(context, quote, theme, night, fromAlarm = false)
                ok
            }.getOrDefault(false)
        }

    /**
     * v2.8.1: the quote for the morning notification. Today's lock-screen quote when it is set; otherwise the
     * quote of the day's first open (chosen now, before that open, so the Morning Edition shows the same one).
     * Background thread; never throws.
     */
    fun quoteForDigest(context: Context): BookQuote? = runCatching {
        val p = prefs(context)
        val day = today()
        var locked: BookQuote? = null
        if (p.getBoolean(KEY_ENABLED, false) && p.getLong(KEY_DAY, -1L) == day && p.contains(KEY_HASH)) {
            val wanted = p.getInt(KEY_HASH, 0)
            locked = BookQuoteLibrary.all.firstOrNull { QuoteOfTheOpen.quoteHash(it) == wanted }
        }
        if (locked != null) {
            locked
        } else if (MorningEditionDay.openedToday(context) || p.getLong(KEY_DIGEST_DAY, -1L) == day) {
            QuoteOfTheOpen.current(context)
        } else {
            val q = QuoteOfTheOpen.advance(context)
            if (q != null) p.edit().putLong(KEY_DIGEST_DAY, day).putBoolean(KEY_DIGEST_PENDING, true).apply()
            q
        }
    }.getOrNull()

    /** The reader turned it off: the lock screen goes back to matching the home-screen wallpaper. */
    suspend fun turnOff(context: Context) {
        withContext(Dispatchers.IO) {
            runCatching {
                val p = prefs(context)
                val hadOne = p.contains(KEY_DAY)
                p.edit()
                    .putBoolean(KEY_ENABLED, false)
                    .remove(KEY_DAY)
                    .remove(KEY_HASH)
                    .remove(KEY_SET_THEME)
                    .remove(KEY_SET_NIGHT)
                    .remove(KEY_ALARM_QUOTE_PENDING)
                    .apply()
                cancel(context)
                if (hadOne) WallpaperManager.getInstance(context).clear(WallpaperManager.FLAG_LOCK)
            }
        }
    }

    /** Daily alarm, on a background thread: a new day gets the next never-repeating quote. */
    fun refreshFromAlarm(context: Context) {
        runCatching {
            val p = prefs(context)
            if (!p.getBoolean(KEY_ENABLED, false)) return@runCatching
            if (p.getLong(KEY_DAY, -1L) == today()) return@runCatching
            val theme = runCatching { AppVisualTheme.valueOf(p.getString(KEY_THEME, null) ?: "") }
                .getOrDefault(AppVisualTheme.VINTAGE_STUDY).retiredMapped()
            val night = p.getBoolean(KEY_NIGHT, false)
            val quote = QuoteOfTheOpen.advance(context) ?: return@runCatching
            if (setQuote(context, quote, theme, night)) record(context, quote, theme, night, fromAlarm = true)
        }
    }

    private fun record(context: Context, quote: BookQuote, theme: AppVisualTheme, night: Boolean, fromAlarm: Boolean) {
        val editor = prefs(context).edit()
            .putLong(KEY_DAY, today())
            .putInt(KEY_HASH, QuoteOfTheOpen.quoteHash(quote))
            .putString(KEY_SET_THEME, theme.name)
            .putBoolean(KEY_SET_NIGHT, night)
        if (fromAlarm) editor.putBoolean(KEY_ALARM_QUOTE_PENDING, true)
        editor.apply()
    }

    /** Draws and sets the lock-screen wallpaper. Must not run on the main thread. */
    private fun setQuote(context: Context, quote: BookQuote, theme: AppVisualTheme, night: Boolean): Boolean {
        return try {
            val wm = WallpaperManager.getInstance(context) ?: return false
            if (!wm.isWallpaperSupported || !wm.isSetWallpaperAllowed) return false
            val dm = context.resources.displayMetrics
            var w = minOf(dm.widthPixels, dm.heightPixels)
            var h = maxOf(dm.widthPixels, dm.heightPixels)
            if (w <= 0 || h <= 0) {
                w = 1080
                h = 2340
            }
            if (w > 1440) {
                h = (h * 1440f / w).toInt()
                w = 1440
            }
            // v3.4: tablets and unfolded foldables show the lock screen in both orientations, and Android centre-crops
            // one wallpaper for each. A square wallpaper whose card sits in the centre square both crops share keeps
            // the quote, frame and footer whole either way.
            val large = context.resources.configuration.smallestScreenWidthDp >= 600
            val bmp = if (large) {
                val side = h.coerceAtMost(1920)
                val safe = (side * (w.toFloat() / h.toFloat())).toInt().coerceIn(minOf(720, side), side)
                renderSquare(quote, paletteForTheme(theme, night), side, safe)
            } else {
                render(quote, paletteForTheme(theme, night), w, h)
            }
            // The full-screen bitmap is freed even when the phone refuses it (setBitmap throws).
            val id = try {
                wm.setBitmap(bmp, null, true, WallpaperManager.FLAG_LOCK)
            } finally {
                bmp.recycle()
            }
            id != 0
        } catch (e: Throwable) {
            false
        }
    }

    /** A classy portrait card: room colours, a fine gold frame, the quote set low enough to clear the clock. */
    fun render(quote: BookQuote, palette: ThemePalette, w: Int, h: Int): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawBackdrop(canvas, palette, w.toFloat(), h.toFloat())
        drawCard(canvas, quote, palette, w.toFloat(), h.toFloat())
        return bmp
    }

    /** v3.4: a [side] x [side] wallpaper with the card drawn into its centred [safe] x [safe] square. */
    fun renderSquare(quote: BookQuote, palette: ThemePalette, side: Int, safe: Int): Bitmap {
        val bmp = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawBackdrop(canvas, palette, side.toFloat(), side.toFloat())
        val offset = (side - safe) / 2f
        canvas.save()
        canvas.translate(offset, offset)
        drawCard(canvas, quote, palette, safe.toFloat(), safe.toFloat())
        canvas.restore()
        return bmp
    }

    private fun drawBackdrop(canvas: Canvas, palette: ThemePalette, wf: Float, hf: Float) {
        val top = lerp(palette.pageSurface, palette.accentGold, if (palette.isDarkTheme) 0.05f else 0.03f).toArgb()
        val mid = palette.pageSurface.toArgb()
        val bottom = lerp(palette.pageSurface, palette.outerBackdrop, 0.65f).toArgb()
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, 0f, hf, intArrayOf(top, mid, bottom), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, wf, hf, bg)
        val vignette = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                wf / 2f,
                hf * 0.55f,
                maxOf(wf, hf) * 0.75f,
                intArrayOf(0x00000000, if (palette.isDarkTheme) 0x66000000 else 0x22000000),
                floatArrayOf(0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, wf, hf, vignette)
    }

    /** The frame, quote and footer for a [wf] x [hf] card (portrait, or square on large screens). */
    private fun drawCard(canvas: Canvas, quote: BookQuote, palette: ThemePalette, wf: Float, hf: Float) {
        val s = wf / 1080f
        // A square card has no tall lock-screen clock area to clear: the quote is centred and kept shorter.
        val square = hf < wf * 1.3f

        // Fine double gold frame with small diamonds at the corners.
        val gold = palette.accentGold.toArgb()
        val frame = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.accentGold.copy(alpha = 0.7f).toArgb()
            style = Paint.Style.STROKE
            strokeWidth = 2.5f * s
        }
        val frameThin = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.accentGold.copy(alpha = 0.4f).toArgb()
            style = Paint.Style.STROKE
            strokeWidth = 1.2f * s
        }
        val o = 46f * s
        val i2 = 60f * s
        canvas.drawRect(o, o, wf - o, hf - o, frame)
        canvas.drawRect(i2, i2, wf - i2, hf - i2, frameThin)
        val diamond = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = gold }
        listOf(o to o, wf - o to o, o to hf - o, wf - o to hf - o).forEach { (cx, cy) ->
            val d = 9f * s
            val path = Path().apply {
                moveTo(cx, cy - d)
                lineTo(cx + d, cy)
                lineTo(cx, cy + d)
                lineTo(cx - d, cy)
                close()
            }
            canvas.drawPath(path, diamond)
        }

        // The quote: as large as fits in at most eight lines.
        val margin = 150f * s
        val maxWidth = wf - margin * 2f
        val text = quote.text.trim()
        var size = 64f * s
        var quotePaint = ShareImage.paint(palette.primaryText.toArgb(), size, serif = true, italic = true)
        var lines = ShareImage.wrap(text, quotePaint, maxWidth, 8)
        val maxLines = if (square) 5 else 6
        while (size > 36f * s && (lines.size > maxLines || lines.lastOrNull()?.endsWith("…") == true ||
                (square && 250f * s + lines.size * size * 1.45f > hf * 0.56f))
        ) {
            size -= 3f * s
            quotePaint = ShareImage.paint(palette.primaryText.toArgb(), size, serif = true, italic = true)
            lines = ShareImage.wrap(text, quotePaint, maxWidth, 8)
        }
        val lineHeight = size * 1.45f
        val markPaint = ShareImage.paint(palette.accentGold.copy(alpha = 0.85f).toArgb(), 120f * s, serif = true)
        val authorPaint = ShareImage.paint(palette.primaryText.copy(alpha = 0.9f).toArgb(), 32f * s, serif = true, bold = true)
        val bookPaint = ShareImage.paint(palette.secondaryText.toArgb(), 30f * s, serif = true, italic = true)

        val blockHeight = 110f * s + lines.size * lineHeight + 40f * s + 100f * s
        val blockTop = if (square) {
            maxOf(hf * 0.30f, hf * 0.56f - blockHeight / 2f)
        } else {
            maxOf(hf * 0.40f, hf * 0.58f - blockHeight / 2f)
        }
        ShareImage.drawCentered(canvas, "“", wf / 2f, blockTop + 90f * s, markPaint)
        var y = ShareImage.drawLines(canvas, lines, margin, blockTop + 110f * s + size, lineHeight, quotePaint, centerX = wf / 2f)
        y += 10f * s
        val rule = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.accentGold.copy(alpha = 0.75f).toArgb()
            strokeWidth = 2f * s
        }
        canvas.drawLine(wf / 2f - 60f * s, y, wf / 2f + 60f * s, y, rule)
        y += 56f * s
        val author = ShareImage.wrap(quote.author, authorPaint, maxWidth, 1).firstOrNull().orEmpty()
        ShareImage.drawCentered(canvas, author, wf / 2f, y, authorPaint)
        y += 44f * s
        val year = formatQuoteYear(quote.year)
        val bookLine = if (year.isNotEmpty()) "${quote.book} · $year" else quote.book
        val book = ShareImage.wrap(bookLine, bookPaint, maxWidth, 1).firstOrNull().orEmpty()
        ShareImage.drawCentered(canvas, book, wf / 2f, y, bookPaint)

        // Footer: the edition and the day, kept above the lock screen's shortcuts.
        val footer = ShareImage.paint(palette.accentGold.toArgb(), 22f * s, bold = true).apply { letterSpacing = 0.3f }
        val datePaint = ShareImage.paint(palette.secondaryText.toArgb(), 26f * s, serif = true, italic = true)
        val footerY = if (square) hf * 0.93f else hf * 0.86f
        ShareImage.drawCentered(canvas, MorningEditionDay.dateLabel(), wf / 2f, footerY - 46f * s, datePaint)
        ShareImage.drawCentered(canvas, "THE MORNING EDITION · LEAFWHIRL", wf / 2f, footerY, footer)
    }

    private fun alarmIntent(context: Context, create: Boolean): PendingIntent? {
        val intent = Intent(context, LockScreenLineReceiver::class.java).setAction(ACTION_REFRESH)
        val flags = PendingIntent.FLAG_IMMUTABLE or (if (create) PendingIntent.FLAG_UPDATE_CURRENT else PendingIntent.FLAG_NO_CREATE)
        return PendingIntent.getBroadcast(context, REQUEST_ALARM, intent, flags)
    }

    /** Ten past midnight tomorrow (inexact; the phone may deliver it later, when it next wakes). */
    private fun nextTrigger(now: LocalDateTime = LocalDateTime.now()): Long =
        now.toLocalDate().plusDays(1).atTime(0, 10).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun schedule(context: Context) {
        runCatching {
            val am = context.getSystemService(AlarmManager::class.java) ?: return
            val pi = alarmIntent(context, create = true) ?: return
            am.cancel(pi)
            am.setInexactRepeating(AlarmManager.RTC, nextTrigger(), AlarmManager.INTERVAL_DAY, pi)
        }
    }

    private fun ensureScheduled(context: Context) {
        if (alarmIntent(context, create = false) == null) schedule(context)
    }

    private fun cancel(context: Context) {
        runCatching {
            val am = context.getSystemService(AlarmManager::class.java) ?: return
            val pi = alarmIntent(context, create = false) ?: return
            am.cancel(pi)
            pi.cancel()
        }
    }
}

/** Fired by Lock Screen Line's own daily alarm. Not exported. Posts no notification. */
class LockScreenLineReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != LockScreenLine.ACTION_REFRESH) return
        val pending = this.goAsync()
        val app = context.applicationContext
        Thread {
            try {
                LockScreenLine.refreshFromAlarm(app)
            } finally {
                pending.finish()
            }
        }.start()
    }
}
