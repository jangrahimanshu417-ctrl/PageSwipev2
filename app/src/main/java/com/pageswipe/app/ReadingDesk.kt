package com.pageswipe.app

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import java.util.UUID
import kotlin.math.ceil

// ---------------------------------------------------------------------------
// Reading Desk: progress, pace, streak and the reader's own highlights.
// ---------------------------------------------------------------------------

/** Pages per hour; [learned] = from the reader's own timed sittings, else the 40 p/h default. */
data class ReadingPace(val pagesPerHour: Double, val learned: Boolean)

object ReadingDeskLogic {
    const val DEFAULT_PAGES_PER_HOUR: Double = 40.0
    private const val MIN_TIMED_PAGES = 30
    private const val MIN_TIMED_MINUTES = 30
    private const val MAX_LOG_ENTRIES = 400

    fun maxPage(book: BookVolume): Int = if (book.pages > 0) book.pages else 9999

    fun today(): Long = LocalDate.now().toEpochDay()

    fun startReading(book: BookVolume, now: Long): BookVolume = book.copy(
        readingStartedAt = now,
        lastReadAt = now,
        currentPage = book.currentPage.coerceIn(0, maxPage(book))
    )

    fun stopReading(book: BookVolume): BookVolume = book.copy(readingStartedAt = 0L)

    /**
     * Moves the bookmark. Forward moves are logged for today; if the previous update was 3–240 minutes
     * ago at a believable speed, the sitting is timed and feeds the pace estimate.
     */
    fun applyPage(book: BookVolume, requested: Int, now: Long): BookVolume {
        val newPage = requested.coerceIn(0, maxPage(book))
        val delta = newPage - book.currentPage
        if (delta == 0) return book
        if (delta < 0) return book.copy(currentPage = newPage, lastReadAt = now)
        val gapMinutes = if (book.lastReadAt > 0L && now > book.lastReadAt) (now - book.lastReadAt) / 60000L else -1L
        val timed = gapMinutes in 3L..240L && delta.toDouble() / gapMinutes.toDouble() <= 4.0
        val timedPages = if (timed) delta else 0
        val minutes = if (timed) gapMinutes.toInt() else 0
        val day = today()
        val log = book.readingLog.toMutableList()
        val last = log.lastOrNull()
        if (last != null && last.day == day) {
            log[log.lastIndex] = last.copy(
                pages = last.pages + delta,
                timedPages = last.timedPages + timedPages,
                minutes = last.minutes + minutes
            )
        } else {
            log.add(ReadingLogEntry(day = day, pages = delta, timedPages = timedPages, minutes = minutes))
        }
        val trimmed = if (log.size > MAX_LOG_ENTRIES) log.takeLast(MAX_LOG_ENTRIES) else log.toList()
        return book.copy(currentPage = newPage, lastReadAt = now, readingLog = trimmed)
    }

    /**
     * v2.7 Focus Session: [minutes] of reading with this book, plus the [pagesRead] the reader noted (0 = not
     * noted). Minutes always count for the day; noted pages move the bookmark and, at a believable speed,
     * feed the pace as a timed sitting.
     */
    fun logFocusSession(book: BookVolume, minutes: Int, pagesRead: Int, now: Long): BookVolume {
        if (minutes <= 0 && pagesRead <= 0) return book
        val newPage = (book.currentPage + pagesRead.coerceAtLeast(0)).coerceIn(0, maxPage(book))
        val delta = (newPage - book.currentPage).coerceAtLeast(0)
        val timed = delta > 0 && minutes >= 3 && delta.toDouble() / minutes.toDouble() <= 4.0
        val day = today()
        val log = book.readingLog.toMutableList()
        val last = log.lastOrNull()
        if (last != null && last.day == day) {
            log[log.lastIndex] = last.copy(
                pages = last.pages + delta,
                timedPages = last.timedPages + (if (timed) delta else 0),
                minutes = last.minutes + (if (timed) minutes else 0),
                focusMinutes = last.focusMinutes + minutes.coerceAtLeast(0)
            )
        } else {
            log.add(
                ReadingLogEntry(
                    day = day,
                    pages = delta,
                    timedPages = if (timed) delta else 0,
                    minutes = if (timed) minutes else 0,
                    focusMinutes = minutes.coerceAtLeast(0)
                )
            )
        }
        val trimmed = if (log.size > MAX_LOG_ENTRIES) log.takeLast(MAX_LOG_ENTRIES) else log.toList()
        return if (delta > 0) {
            book.copy(currentPage = newPage, lastReadAt = now, readingLog = trimmed)
        } else {
            book.copy(readingLog = trimmed)
        }
    }

    fun pace(allBooks: List<BookVolume>): ReadingPace {
        var pages = 0L
        var minutes = 0L
        allBooks.forEach { b ->
            b.readingLog.forEach { e ->
                pages += e.timedPages.toLong()
                minutes += e.minutes.toLong()
            }
        }
        if (pages < MIN_TIMED_PAGES || minutes < MIN_TIMED_MINUTES) return ReadingPace(DEFAULT_PAGES_PER_HOUR, false)
        val pph = (pages.toDouble() * 60.0 / minutes.toDouble()).coerceIn(5.0, 200.0)
        return ReadingPace(pph, true)
    }

    fun readDays(allBooks: List<BookVolume>): Set<Long> {
        val out = HashSet<Long>()
        allBooks.forEach { b -> b.readingLog.forEach { if (it.pages > 0 || it.focusMinutes > 0) out.add(it.day) } }
        return out
    }

    /** Consecutive reading days ending today (or yesterday, so an unread morning doesn't break it). */
    fun currentStreak(days: Set<Long>, today: Long = today()): Int {
        var d = if (today in days) today else today - 1L
        var n = 0
        while (d in days && n < 3650) {
            n++
            d--
        }
        return n
    }

    fun fraction(page: Int, book: BookVolume): Float =
        if (book.pages <= 0) 0f else (page.toFloat() / book.pages.toFloat()).coerceIn(0f, 1f)

    fun percent(page: Int, book: BookVolume): Int = (fraction(page, book) * 100f + 0.5f).toInt().coerceIn(0, 100)

    fun timeLeftLabel(page: Int, book: BookVolume, pace: ReadingPace): String {
        if (book.pages <= 0) return "Page count unknown for this edition"
        val remaining = (book.pages - page).coerceAtLeast(0)
        if (remaining == 0) return "You're on the last page"
        val pph = if (pace.pagesPerHour > 0.0) pace.pagesPerHour else DEFAULT_PAGES_PER_HOUR
        val rawMinutes = ceil(remaining.toDouble() / pph * 60.0).toInt().coerceAtLeast(1)
        val minutes = if (rawMinutes > 15) ((rawMinutes + 4) / 5) * 5 else rawMinutes
        val h = minutes / 60
        val m = minutes % 60
        val time = when {
            h == 0 -> "$m min"
            m == 0 -> "$h h"
            else -> "$h h $m min"
        }
        return if (pace.learned) "≈ $time left at your pace" else "≈ $time left (estimated)"
    }

    fun paceLabel(pace: ReadingPace): String =
        if (pace.learned) {
            "Your pace: about ${pace.pagesPerHour.toInt()} pages an hour, learned from your timed sittings."
        } else {
            "Estimated at 40 pages an hour until Leafwhirl learns your pace (update your page at the start and end of a sitting)."
        }
}

// ---------------------------------------------------------------------------
// Desk surface (per theme)
// ---------------------------------------------------------------------------

private class DeskLook(
    val top: Color,
    val bottom: Color,
    val grain: Color,
    val glow: Color,
    val lamp: Boolean,
    val leafShadow: Boolean,
    val stars: Boolean
)

private fun deskLookFor(theme: AppVisualTheme): DeskLook = when (theme) {
    AppVisualTheme.VINTAGE_STUDY -> DeskLook(
        top = Color(0xFF45301F), bottom = Color(0xFF26190F), grain = Color(0xFF1A110A),
        glow = Color(0xFFE4C98F), lamp = true, leafShadow = false, stars = false
    )
    AppVisualTheme.MIDNIGHT -> DeskLook(
        top = Color(0xFF223050), bottom = Color(0xFF111A2E), grain = Color(0xFF0A1020),
        glow = Color(0xFFF4D58A), lamp = true, leafShadow = false, stars = false
    )
    AppVisualTheme.AMOLED_STARS -> DeskLook(
        top = Color(0xFF14161C), bottom = Color(0xFF020203), grain = Color(0xFF000000),
        glow = Color(0xFFAFCBFF), lamp = true, leafShadow = false, stars = true
    )
    AppVisualTheme.CLEAN_MODERN -> DeskLook(
        top = Color(0xFFEFE4D0), bottom = Color(0xFFDCCBAD), grain = Color(0xFFB89C72),
        glow = Color(0xFFFFFFFF), lamp = false, leafShadow = false, stars = false
    )
    AppVisualTheme.BOTANICAL -> DeskLook(
        top = Color(0xFFEDEBD6), bottom = Color(0xFFD6D2B2), grain = Color(0xFFA9A27A),
        glow = Color(0xFFFFFDF0), lamp = false, leafShadow = true, stars = false
    )
    AppVisualTheme.GRAND_LIBRARY -> DeskLook(
        top = Color(0xFF4A2416), bottom = Color(0xFF2A130A), grain = Color(0xFF1A0905),
        glow = Color(0xFF9FE0B0), lamp = true, leafShadow = false, stars = false
    )
    AppVisualTheme.ENCHANTED_ARCHIVE -> DeskLook(
        top = Color(0xFF2E2347), bottom = Color(0xFF140F26), grain = Color(0xFF0B0818),
        glow = Color(0xFFF6DC97), lamp = true, leafShadow = false, stars = true
    )
    AppVisualTheme.MONSOON_HAVELI -> DeskLook(
        top = Color(0xFFD9A273), bottom = Color(0xFFB87A4B), grain = Color(0xFF7A4524),
        glow = Color(0xFFFFE2B0), lamp = true, leafShadow = false, stars = false
    )
    AppVisualTheme.PARIS_BOOKSHOP -> DeskLook(
        top = Color(0xFFE9DFC8), bottom = Color(0xFFD3C4A2), grain = Color(0xFFA48D62),
        glow = Color(0xFFFFF4D6), lamp = false, leafShadow = false, stars = false
    )
    AppVisualTheme.SCRIPTORIUM -> DeskLook(
        top = Color(0xFF8C6A42), bottom = Color(0xFF5E4426), grain = Color(0xFF3A2610),
        glow = Color(0xFFFFC36E), lamp = true, leafShadow = false, stars = false
    )
    AppVisualTheme.ART_DECO_SALON -> DeskLook(
        top = Color(0xFF22201C), bottom = Color(0xFF0A0A09), grain = Color(0xFF000000),
        glow = Color(0xFFF0D58C), lamp = true, leafShadow = false, stars = false
    )
    AppVisualTheme.CASTLE_LIBRARY -> DeskLook(
        top = Color(0xFF4A3024), bottom = Color(0xFF241610), grain = Color(0xFF140A06),
        glow = Color(0xFFFFCF7A), lamp = true, leafShadow = false, stars = false
    )
    AppVisualTheme.MOUNTAIN_CABIN -> DeskLook(
        top = Color(0xFF9A6A40), bottom = Color(0xFF6E4626), grain = Color(0xFF4A2A14),
        glow = Color(0xFFFFB36A), lamp = true, leafShadow = false, stars = false
    )
    AppVisualTheme.SEASIDE_PORCH -> DeskLook(
        top = Color(0xFFF0ECE2), bottom = Color(0xFFD9D3C4), grain = Color(0xFFA8A090),
        glow = Color(0xFFFFFDF2), lamp = false, leafShadow = false, stars = false
    )
    AppVisualTheme.KYOTO_TEA_ROOM -> DeskLook(
        top = Color(0xFFD9C89A), bottom = Color(0xFFBFAA78), grain = Color(0xFF8A7448),
        glow = Color(0xFFFFF4D6), lamp = false, leafShadow = true, stars = false
    )
    AppVisualTheme.NIGHT_TRAIN -> DeskLook(
        top = Color(0xFF5A3420), bottom = Color(0xFF2E1A0E), grain = Color(0xFF1A0E06),
        glow = Color(0xFFFFD58A), lamp = true, leafShadow = false, stars = false
    )
    AppVisualTheme.ANSH_STUDY -> DeskLook(
        top = Color(0xFF4E3220), bottom = Color(0xFF26160C), grain = Color(0xFF140A04),
        glow = Color(0xFFF7D894), lamp = true, leafShadow = false, stars = false
    )
}

/** Wood-grain strokes of one desk surface, built once per size (not on every redraw). */
private class DeskGrain(val paths: List<Path>, val colors: List<Color>, val strokes: List<Stroke>)

private fun buildDeskGrain(look: DeskLook, seed: Int, w: Float, h: Float): DeskGrain {
    val rng = java.util.Random(seed.toLong())
    val lines = (h / 7f).toInt().coerceIn(6, 60)
    val paths = ArrayList<Path>(lines)
    val colors = ArrayList<Color>(lines)
    val strokes = ArrayList<Stroke>(lines)
    val step = w / 20f
    for (i in 0 until lines) {
        val y0 = h * (i + rng.nextFloat()) / lines
        val amp = 2f + rng.nextFloat() * 5f
        val phase = rng.nextFloat() * 6.28f
        val path = Path()
        path.moveTo(0f, y0)
        var x = 0f
        while (x <= w) {
            path.lineTo(x, y0 + kotlin.math.sin(x / w * 5f + phase) * amp)
            x += step
        }
        paths.add(path)
        colors.add(look.grain.copy(alpha = 0.10f + rng.nextFloat() * 0.10f))
        strokes.add(Stroke(width = 1f + rng.nextFloat()))
    }
    return DeskGrain(paths, colors, strokes)
}

/** The desk surface behind a block; the grain is cached per size and nothing is drawn at a zero size. */
private fun Modifier.deskSurface(look: DeskLook, seed: Int): Modifier = drawWithCache {
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) {
        onDrawBehind { } // kt_check:ignore (CacheDrawScope member)
    } else {
        val grain = buildDeskGrain(look, seed, w, h)
        onDrawBehind { drawDeskSurface(look, seed, grain) } // kt_check:ignore (CacheDrawScope member)
    }
}

private fun DrawScope.drawDeskSurface(look: DeskLook, seed: Int, grain: DeskGrain) {
    val w = size.width
    val h = size.height
    drawRect(Brush.verticalGradient(listOf(look.top, look.bottom)))
    // Wood grain: long, slightly wavy strokes.
    for (i in grain.paths.indices) {
        drawPath(grain.paths[i], color = grain.colors[i], style = grain.strokes[i])
    }
    if (look.lamp) {
        val c = Offset(w * 0.16f, -h * 0.05f)
        val r = maxOf(w, h) * 0.85f
        drawCircle(
            brush = Brush.radialGradient(
                listOf(look.glow.copy(alpha = 0.30f), look.glow.copy(alpha = 0.10f), Color.Transparent),
                center = c,
                radius = r
            ),
            radius = r,
            center = c
        )
    } else {
        // Daylight from a window at the top right, with soft mullion shadows.
        drawRect(
            Brush.linearGradient(
                listOf(look.glow.copy(alpha = 0.55f), look.glow.copy(alpha = 0.0f)),
                start = Offset(w, 0f),
                end = Offset(w * 0.35f, h)
            )
        )
        val barW = w * 0.035f
        for (k in 0 until 2) {
            val x = w * (0.62f + k * 0.18f)
            rotate(degrees = 24f, pivot = Offset(x, h * 0.5f)) {
                drawRect(
                    color = Color.Black.copy(alpha = 0.035f),
                    topLeft = Offset(x, -h),
                    size = Size(barW, h * 3f)
                )
            }
        }
    }
    if (look.leafShadow) {
        val leaf = Color(0xFF2F4A34).copy(alpha = 0.07f)
        for (k in 0 until 6) {
            val cx = w * (0.70f + 0.05f * k)
            val cy = h * (0.10f + 0.12f * k)
            rotate(degrees = -30f + k * 17f, pivot = Offset(cx, cy)) {
                drawOval(leaf, topLeft = Offset(cx - w * 0.06f, cy - h * 0.035f), size = Size(w * 0.12f, h * 0.07f))
            }
        }
    }
    if (look.stars) {
        val starRng = java.util.Random(seed.toLong() * 7L + 3L)
        for (k in 0 until 26) {
            drawCircle(
                Color.White.copy(alpha = 0.10f + starRng.nextFloat() * 0.25f),
                radius = 0.6f + starRng.nextFloat() * 1.2f,
                center = Offset(starRng.nextFloat() * w, starRng.nextFloat() * h)
            )
        }
        // Glass reflection.
        drawRect(
            Brush.linearGradient(
                listOf(Color.Transparent, Color.White.copy(alpha = 0.05f), Color.Transparent),
                start = Offset(0f, h),
                end = Offset(w, 0f)
            )
        )
    }
    // Front edge of the desk.
    drawRect(
        Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.18f)), startY = h * 0.82f, endY = h),
        topLeft = Offset(0f, h * 0.82f),
        size = Size(w, h * 0.18f)
    )
}

private fun ribbonColorFor(palette: ThemePalette): Color =
    lerp(Color(0xFF9E2A2B), palette.accentGold, 0.15f).let { if (palette.isDarkTheme) lerp(it, Color.White, 0.12f) else it }

// ---------------------------------------------------------------------------
// Compact strip at the top of the Bookshelf tab
// ---------------------------------------------------------------------------

@Composable
fun ReadingDeskStrip(
    palette: ThemePalette,
    visualTheme: AppVisualTheme,
    books: List<BookVolume>,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier
) {
    val first = books.firstOrNull() ?: return
    val look = remember(visualTheme) { deskLookFor(visualTheme) }
    // Remembered so recompositions keep the same draw cache (a fresh modifier would rebuild the grain).
    val surface = remember(look) { Modifier.deskSurface(look, 11) }
    val shape = RoundedCornerShape(18.dp)
    val pct = ReadingDeskLogic.percent(first.currentPage, first)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(74.dp)
            .shadow(6.dp, shape)
            .clip(shape)
            .then(surface)
            .border(1.dp, palette.hairline(0.45f), shape)
            .clickable(role = Role.Button, onClickLabel = "Open your reading desk", onClick = onOpen)
            .padding(start = 12.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val shown = books.take(3)
        Box(modifier = Modifier.width((36 + (shown.size - 1) * 14).dp).height(54.dp)) {
            shown.forEachIndexed { i, b ->
                Book3DCover(
                    b,
                    Modifier
                        .offset(x = (i * 14).dp)
                        .graphicsLayer { rotationZ = (i - 1) * 3f }
                        .width(36.dp)
                        .height(54.dp)
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            SectionLabel(if (books.size == 1) "On your desk" else "On your desk · ${books.size} books", palette)
            Text(
                first.title,
                fontFamily = FontFamily.Serif,
                fontSize = 15.sp,
                lineHeight = 18.sp,
                color = palette.primaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                GoldBar(fraction = pct / 100f, palette = palette, modifier = Modifier.weight(1f), thickness = 4.dp)
                Spacer(Modifier.width(8.dp))
                Text(
                    if (first.pages > 0) "p. ${first.currentPage}/${first.pages} · $pct%" else "p. ${first.currentPage}",
                    fontSize = 10.sp,
                    color = palette.secondaryText,
                    maxLines = 1
                )
            }
        }
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = palette.accentGold, modifier = Modifier.size(22.dp))
    }
}

// ---------------------------------------------------------------------------
// "Continue reading" card at the top of For You
// ---------------------------------------------------------------------------

@Composable
fun ContinueReadingCard(
    book: BookVolume,
    palette: ThemePalette,
    pace: ReadingPace,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(16.dp)
    val pct = ReadingDeskLogic.percent(book.currentPage, book)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(lerp(palette.cardSurface, palette.accentGold, if (palette.isDarkTheme) 0.06f else 0.04f))
            .border(1.dp, palette.hairline(0.42f), shape)
            .clickable(role = Role.Button, onClickLabel = "Continue reading ${book.title}", onClick = onOpen)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Book3DCover(book, Modifier.width(32.dp).height(48.dp))
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionLabel("Continue reading", palette, modifier = Modifier.weight(1f, fill = false))
                if (book.pages > 0) {
                    Text("  $pct%", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = palette.accentGold, maxLines = 1)
                }
            }
            Text(
                book.title,
                fontFamily = FontFamily.Serif,
                fontSize = 14.sp,
                lineHeight = 17.sp,
                color = palette.primaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            GoldBar(fraction = pct / 100f, palette = palette, modifier = Modifier.fillMaxWidth(), thickness = 3.dp)
            Text(
                ReadingDeskLogic.timeLeftLabel(book.currentPage, book, pace),
                fontSize = 10.sp,
                color = palette.secondaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(6.dp))
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = palette.accentGold, modifier = Modifier.size(20.dp))
    }
}

// ---------------------------------------------------------------------------
// The full desk
// ---------------------------------------------------------------------------

@Composable
fun ReadingDeskPanel(
    palette: ThemePalette,
    visualTheme: AppVisualTheme,
    books: List<BookVolume>,
    pace: ReadingPace,
    readDays: Set<Long>,
    onClose: () -> Unit,
    onUpdatePage: (String, Int) -> Unit,
    onFinished: (BookVolume) -> Unit,
    onStopReading: (String) -> Unit,
    onSaveHighlight: (String, BookHighlight) -> Unit,
    onDeleteHighlight: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = books.firstOrNull { it.id == selectedId } ?: books.firstOrNull()
    val look = remember(visualTheme) { deskLookFor(visualTheme) }
    val screen = LocalScreenShape.current
    val shortLand = screen.isShortLandscape

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(palette.pageSurface, lerp(palette.pageSurface, palette.pageSecondary, 0.5f))))
            // Taps on empty desk space must not fall through to the bookcase below.
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 8.dp, top = if (shortLand) 4.dp else 12.dp, bottom = if (shortLand) 2.dp else 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (!shortLand) SectionLabel("The reading desk", palette)
                SerifHeading(
                    if (books.size > 1) "What you're reading" else "Your current read",
                    palette,
                    fontSize = if (shortLand) 18 else 22,
                    maxLines = 1
                )
            }
            IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.Close, contentDescription = "Close the desk", tint = palette.secondaryText)
            }
        }

        if (selected == null) {
            Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                IllustratedEmptyState(
                    palette = palette,
                    title = "Your desk is clear",
                    body = "Open a book on your shelf and tap Start reading. Your chair is kept warm until then."
                )
            }
        } else {
            if (books.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = if (shortLand) 2.dp else 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    books.forEach { b ->
                        val isSel = b.id == selected.id
                        val chipShape = RoundedCornerShape(12.dp)
                        Row(
                            modifier = Modifier
                                .clip(chipShape)
                                .background(if (isSel) palette.accentGold.copy(alpha = if (palette.isDarkTheme) 0.18f else 0.12f) else palette.cardSurface)
                                .border(1.dp, if (isSel) palette.accentGold else palette.hairline(0.35f), chipShape)
                                .clickable(role = Role.Tab, onClickLabel = b.title) { selectedId = b.id }
                                .padding(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Book3DCover(b, Modifier.width(24.dp).height(36.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                b.title,
                                fontSize = 11.sp,
                                color = if (isSel) palette.accentGold else palette.primaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 120.dp)
                            )
                        }
                    }
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                key(selected.id) {
                    DeskBookPage(
                        book = selected,
                        palette = palette,
                        look = look,
                        pace = pace,
                        readDays = readDays,
                        onUpdatePage = onUpdatePage,
                        onFinished = onFinished,
                        onStopReading = onStopReading,
                        onSaveHighlight = onSaveHighlight,
                        onDeleteHighlight = onDeleteHighlight
                    )
                }
            }
        }
    }
}

@Composable
private fun DeskBookPage(
    book: BookVolume,
    palette: ThemePalette,
    look: DeskLook,
    pace: ReadingPace,
    readDays: Set<Long>,
    onUpdatePage: (String, Int) -> Unit,
    onFinished: (BookVolume) -> Unit,
    onStopReading: (String) -> Unit,
    onSaveHighlight: (String, BookHighlight) -> Unit,
    onDeleteHighlight: (String, String) -> Unit
) {
    val maxPage = ReadingDeskLogic.maxPage(book)
    var draft by remember(book.id) { mutableIntStateOf(book.currentPage.coerceIn(0, maxPage)) }
    var fieldText by remember(book.id) { mutableStateOf(book.currentPage.coerceIn(0, maxPage).toString()) }
    val latestCommit by rememberUpdatedState(onUpdatePage)
    val latestDraft by rememberUpdatedState(draft)
    val latestCommitted by rememberUpdatedState(book.currentPage)
    val focusManager = LocalFocusManager.current

    fun setDraft(value: Int) {
        val v = value.coerceIn(0, maxPage)
        draft = v
        fieldText = v.toString()
    }

    // An outside change (restore, another screen) moves the bookmark here too.
    LaunchedEffect(book.id, book.currentPage) {
        if (book.currentPage != draft) {
            draft = book.currentPage.coerceIn(0, maxPage)
            fieldText = draft.toString()
        }
    }
    // Commit after a short pause so a run of + taps counts as one update (keeps the pace honest).
    LaunchedEffect(book.id, draft) {
        if (draft != latestCommitted) {
            delay(900L)
            latestCommit(book.id, draft)
        }
    }
    DisposableEffect(book.id) {
        onDispose {
            if (latestDraft != latestCommitted) latestCommit(book.id, latestDraft)
        }
    }

    val fraction = ReadingDeskLogic.fraction(draft, book)
    val animatedFraction by animateFloatAsState(fraction, tween(450), label = "deskProgress")
    val pct = ReadingDeskLogic.percent(draft, book)
    val ribbon = ribbonColorFor(palette)
    val deskScroll = rememberScrollState()
    val deskScrollSignal: () -> Int = remember(deskScroll) { { deskScroll.value } }

    // v3.4: on wide screens and on a phone held sideways the desk becomes a two-column spread: the book under the
    // lamp with Finished / Put back on the left (reachable without scrolling), bookmark, week and highlights on the right.
    val screen = LocalScreenShape.current
    val spread = screen.isWide || screen.isShortLandscape
    val sceneHeight = if (screen.isShortLandscape) 164.dp else 196.dp
    val coverWidth = if (screen.isShortLandscape) 84.dp else 104.dp
    val sceneBlock: @Composable () -> Unit = {
        // The desk scene: the book resting under lamp light or daylight.
        val sceneShape = RoundedCornerShape(22.dp)
        val surface = remember(look, book.id) { Modifier.deskSurface(look, book.id.hashCode()) }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(sceneHeight)
                .shadow(10.dp, sceneShape)
                .clip(sceneShape)
                .then(surface)
                .border(1.dp, palette.hairline(0.4f), sceneShape)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 22.dp, end = 16.dp, top = 16.dp, bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.width(coverWidth).height(coverWidth * 1.5f)) {
                    Book3DCover(
                        book,
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer { rotationZ = -4f }
                    )
                    // Silk ribbon bookmark slipping out of the pages; sways with scrolling and tilt (v2.6).
                    SilkRibbon(
                        color = ribbon,
                        scrollValue = deskScrollSignal,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .offset(x = (-18).dp, y = 10.dp)
                            .width(9.dp)
                            .height(34.dp)
                    )
                }
                Spacer(Modifier.width(18.dp))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val onDesk = if (palette.isDarkTheme) palette.primaryText else Color(0xFF221A12)
                    val onDeskSoft = if (palette.isDarkTheme) palette.secondaryText else Color(0xFF4A3F33)
                    Text(
                        if (book.pages > 0) "$pct%" else "p. $draft",
                        fontFamily = FontFamily.Serif,
                        fontSize = 40.sp,
                        lineHeight = 44.sp,
                        color = onDesk
                    )
                    Text(
                        book.title,
                        fontFamily = FontFamily.Serif,
                        fontSize = 16.sp,
                        lineHeight = 20.sp,
                        color = onDesk,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(book.author, fontSize = 11.sp, color = onDeskSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
    val bookmarkBlock: @Composable () -> Unit = {
        DossierCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
            SectionLabel("Your bookmark", palette)
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Measured last (weight, no fill) so the steppers and field keep their size on a 360 dp phone;
                // the words wrap onto two lines instead of pushing "of N" off the card.
                Text(
                    "I'm on page",
                    fontFamily = FontFamily.Serif,
                    fontSize = 16.sp,
                    lineHeight = 19.sp,
                    color = palette.primaryText,
                    maxLines = 2,
                    modifier = Modifier.weight(1f, fill = false)
                )
                // v3.6.4: the step buttons' 48dp touch targets add 5dp around each 38dp circle, so these spacers
                // are 5dp smaller: the same drawn gaps and the same row width on a 360 dp phone.
                Spacer(Modifier.width(5.dp))
                DeskStepButton(palette = palette, add = false, onClick = { setDraft(draft - 1) })
                Spacer(Modifier.width(1.dp))
                OutlinedTextField(
                    value = fieldText,
                    onValueChange = { raw ->
                        val digits = raw.filter { it.isDigit() }.take(5)
                        if (digits.isEmpty()) {
                            fieldText = ""
                        } else {
                            val n = digits.toIntOrNull() ?: 0
                            if (n > maxPage) {
                                setDraft(maxPage)
                            } else {
                                fieldText = digits
                                draft = n
                            }
                        }
                    },
                    singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(
                        fontFamily = FontFamily.Serif,
                        fontSize = 16.sp,
                        textAlign = TextAlign.Center,
                        color = palette.primaryText
                    ),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        if (fieldText.isEmpty()) fieldText = draft.toString()
                        focusManager.clearFocus()
                    }),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = palette.primaryText,
                        unfocusedTextColor = palette.primaryText,
                        focusedContainerColor = palette.cardSurface,
                        unfocusedContainerColor = palette.cardSurface,
                        cursorColor = palette.accentGold,
                        focusedBorderColor = palette.accentGold,
                        unfocusedBorderColor = palette.hairline(0.45f)
                    ),
                    modifier = Modifier.width(84.dp)
                )
                Spacer(Modifier.width(1.dp))
                DeskStepButton(palette = palette, add = true, onClick = { setDraft(draft + 1) })
                if (book.pages > 0) {
                    Spacer(Modifier.width(3.dp))
                    Text("of ${book.pages}", fontSize = 12.sp, color = palette.secondaryText, maxLines = 1)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PillChip(label = "+5", palette = palette, onClick = { setDraft(draft + 5) })
                PillChip(label = "+10", palette = palette, onClick = { setDraft(draft + 10) })
                PillChip(label = "+25", palette = palette, onClick = { setDraft(draft + 25) })
                if (book.pages > 0) {
                    PillChip(label = "Last page", palette = palette, onClick = { setDraft(book.pages) })
                }
            }
            RibbonProgressBar(fraction = { animatedFraction }, palette = palette, ribbon = ribbon)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (book.pages > 0) "$pct% done" else "Page $draft",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.accentGold,
                    maxLines = 1
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    ReadingDeskLogic.timeLeftLabel(draft, book, pace),
                    fontSize = 12.sp,
                    color = palette.primaryText.copy(alpha = 0.9f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            Text(ReadingDeskLogic.paceLabel(pace), fontSize = 10.sp, lineHeight = 14.sp, color = palette.secondaryText)
        }
    }
    val streakBlock: @Composable () -> Unit = {
        DossierCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
            StreakSeals(palette = palette, readDays = readDays)
        }
    }
    val highlightsBlock: @Composable () -> Unit = {
        DossierCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
            HighlightsJournal(
                book = book,
                palette = palette,
                onSave = { h -> onSaveHighlight(book.id, h) },
                onDelete = { id -> onDeleteHighlight(book.id, id) }
            )
        }
    }
    val actionsBlock: @Composable () -> Unit = {
        GoldButton(
            text = "Finished!",
            onClick = {
                if (draft != book.currentPage) onUpdatePage(book.id, draft)
                onFinished(book)
            },
            palette = palette,
            icon = Icons.Rounded.Check,
            modifier = Modifier.fillMaxWidth(),
            height = 52.dp,
            fontSize = 15
        )
        OutlineButton(
            text = "Put it back on the shelf",
            onClick = {
                if (draft != book.currentPage) onUpdatePage(book.id, draft)
                onStopReading(book.id)
            },
            palette = palette,
            icon = Icons.Outlined.AutoStories,
            modifier = Modifier.fillMaxWidth(),
            fontSize = 12
        )
        Text(
            "Your page, pace, streak and highlights are saved on this device and in your backups.",
            fontSize = 10.sp,
            color = palette.secondaryText.copy(alpha = 0.85f),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }

    if (spread) {
        Row(
            modifier = Modifier
                .widthIn(max = 1120.dp)
                .fillMaxWidth()
                .fillMaxHeight()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .weight(0.44f)
                    .fillMaxHeight()
                    .verticalScroll(deskScroll)
                    .padding(top = 6.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                sceneBlock()
                actionsBlock()
            }
            Column(
                modifier = Modifier
                    .weight(0.56f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState())
                    .padding(top = 6.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                bookmarkBlock()
                streakBlock()
                highlightsBlock()
            }
        }
        return
    }

    Column(
        modifier = Modifier
            .widthIn(max = 760.dp)
            .fillMaxWidth()
            .fillMaxHeight()
            .verticalScroll(deskScroll)
            .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        sceneBlock()
        bookmarkBlock()
        streakBlock()
        highlightsBlock()
        actionsBlock()
    }
}

@Composable
private fun DeskStepButton(palette: ThemePalette, add: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(38.dp)
            .clip(CircleShape)
            .background(palette.cardSurface)
            .border(1.dp, palette.hairline(0.5f), CircleShape)
            .clickable(role = Role.Button, onClickLabel = if (add) "Next page" else "Previous page", onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            if (add) Icons.Rounded.Add else Icons.Rounded.Remove,
            contentDescription = if (add) "One page forward" else "One page back",
            tint = palette.accentGold,
            modifier = Modifier.size(18.dp)
        )
    }
}

/** Page-edge track with a gold fill and a silk ribbon bookmark hanging at the reader's page. */
@Composable
private fun RibbonProgressBar(fraction: () -> Float, palette: ThemePalette, ribbon: Color) {
    val track = if (palette.isDarkTheme) Color(0xFFE9DCC2).copy(alpha = 0.22f) else Color(0xFFD8CBAE)
    val gold = palette.accentGold
    val gold2 = palette.accentHighlight
    val p = remember { Path() }
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(30.dp)
    ) {
        val w = size.width
        val trackTop = size.height * 0.22f
        val trackH = size.height * 0.34f
        val ribbonW = 9.dp.toPx()
        val usable = (w - ribbonW).coerceAtLeast(1f)
        val f = fraction().coerceIn(0f, 1f)
        drawRoundRect(track, topLeft = Offset(0f, trackTop), size = Size(w, trackH), cornerRadius = CornerRadius(trackH / 2f, trackH / 2f))
        // Fine page lines along the track.
        val step = 3.dp.toPx()
        var x = step
        while (x < w) {
            drawLine(Color.Black.copy(alpha = 0.06f), Offset(x, trackTop + 1f), Offset(x, trackTop + trackH - 1f), strokeWidth = 1f)
            x += step
        }
        val fillW = ribbonW / 2f + usable * f
        if (f > 0f) {
            drawRoundRect(
                Brush.horizontalGradient(listOf(gold, gold2), startX = 0f, endX = fillW.coerceAtLeast(1f)),
                topLeft = Offset(0f, trackTop),
                size = Size(fillW, trackH),
                cornerRadius = CornerRadius(trackH / 2f, trackH / 2f)
            )
        }
        val rx = usable * f
        val rh = size.height
        // One reused path: this redraws every frame while the progress animates.
        p.reset()
        p.moveTo(rx, 0f)
        p.lineTo(rx + ribbonW, 0f)
        p.lineTo(rx + ribbonW, rh)
        p.lineTo(rx + ribbonW / 2f, rh - ribbonW * 0.7f)
        p.lineTo(rx, rh)
        p.close()
        drawPath(p, color = Color.Black.copy(alpha = 0.18f), style = Stroke(width = 2f))
        drawPath(p, color = ribbon)
        drawLine(Color.White.copy(alpha = 0.28f), Offset(rx + ribbonW * 0.32f, 1f), Offset(rx + ribbonW * 0.32f, rh - ribbonW), strokeWidth = 1f)
    }
}

/** This week as seven small wax seals: pressed on days you read, a faint ring on days you didn't. */
@Composable
fun StreakSeals(palette: ThemePalette, readDays: Set<Long>, modifier: Modifier = Modifier) {
    // Not remembered: a desk left open past midnight must move its week on to the new day.
    val today = LocalDate.now()
    val todayDay = today.toEpochDay()
    val streak = ReadingDeskLogic.currentStreak(readDays, todayDay)
    val wax = verdictWaxColor(ShelfVibe.LOVED, palette)
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionLabel("This week", palette, modifier = Modifier.weight(1f))
            Text(
                when {
                    streak >= 2 -> "$streak-day streak"
                    streak == 1 -> "1 day · a lovely start"
                    else -> "Read a page to start a streak"
                },
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.accentGold,
                maxLines = 1
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            for (back in 6 downTo 0) {
                val date = today.minusDays(back.toLong())
                val read = date.toEpochDay() in readDays
                val isToday = back == 0
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Canvas(modifier = Modifier.size(30.dp)) {
                        if (read) {
                            drawWaxSealBody(wax, seed = 0.8f + back * 0.9f, rim = null, detailed = false)
                        } else {
                            drawCircle(
                                color = palette.accentGold.copy(alpha = if (isToday) 0.7f else 0.35f),
                                radius = size.minDimension * 0.38f,
                                style = Stroke(
                                    width = 1.2.dp.toPx(),
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f), 0f)
                                )
                            )
                        }
                    }
                    Text(
                        date.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                        fontSize = 10.sp,
                        fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                        color = if (isToday) palette.accentGold else palette.secondaryText,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Highlights journal: the reader's own saved lines (never generated)
// ---------------------------------------------------------------------------

private val HighlightDateFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault())

private fun highlightMeta(h: BookHighlight): String {
    val parts = mutableListOf<String>()
    if (h.page > 0) parts.add("p. ${h.page}")
    if (h.createdAt > 0L) {
        val date = runCatching {
            Instant.ofEpochMilli(h.createdAt).atZone(ZoneId.systemDefault()).toLocalDate().format(HighlightDateFormat)
        }.getOrNull()
        if (date != null) parts.add(date)
    }
    return parts.joinToString(" · ")
}

@Composable
fun HighlightsJournal(
    book: BookVolume,
    palette: ThemePalette,
    onSave: (BookHighlight) -> Unit,
    onDelete: (String) -> Unit,
    modifier: Modifier = Modifier,
    collapsedCount: Int = 3
) {
    var editorOpen by remember(book.id) { mutableStateOf(false) }
    var editing by remember(book.id) { mutableStateOf<BookHighlight?>(null) }
    var showAll by remember(book.id) { mutableStateOf(false) }
    val ordered = remember(book.highlights) { book.highlights.sortedByDescending { it.createdAt } }
    val visible = if (showAll) ordered else ordered.take(collapsedCount)

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                SectionLabel("Highlights journal", palette)
                Text(
                    if (ordered.isEmpty()) "Lines you want to keep from this book." else "${ordered.size} saved line${if (ordered.size == 1) "" else "s"}",
                    fontSize = 11.sp,
                    color = palette.secondaryText,
                    maxLines = 1
                )
            }
            TextButton(onClick = {
                editing = null
                editorOpen = true
            }) {
                Icon(Icons.Rounded.Add, contentDescription = null, tint = palette.accentGold, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Add a line", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.accentGold)
            }
        }
        if (ordered.isEmpty()) {
            IllustratedEmptyState(
                palette = palette,
                title = "No lines kept yet",
                body = "When a sentence stops you mid-page, tap Add a line and it will wait here for you.",
                modifier = Modifier.fillMaxWidth(),
                illustrationHeight = 84.dp
            )
        }
        visible.forEach { h ->
            HighlightCard(
                highlight = h,
                palette = palette,
                onClick = {
                    editing = h
                    editorOpen = true
                }
            )
        }
        if (ordered.size > collapsedCount) {
            Text(
                if (showAll) "Show fewer" else "Show all ${ordered.size} lines",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.accentGold,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { showAll = !showAll }
                    .padding(vertical = 4.dp, horizontal = 2.dp)
            )
        }
    }

    if (editorOpen) {
        HighlightEditorDialog(
            palette = palette,
            bookTitle = book.title,
            initial = editing,
            maxPage = ReadingDeskLogic.maxPage(book),
            onDismiss = { editorOpen = false },
            onSave = { text, page ->
                val base = editing
                val saved = if (base != null) {
                    base.copy(text = text, page = page)
                } else {
                    BookHighlight(
                        id = "hl_" + UUID.randomUUID().toString(),
                        text = text,
                        page = page,
                        createdAt = System.currentTimeMillis()
                    )
                }
                onSave(saved)
                editorOpen = false
            },
            onDelete = editing?.let { target ->
                {
                    onDelete(target.id)
                    editorOpen = false
                }
            }
        )
    }
}

@Composable
fun HighlightCard(highlight: BookHighlight, palette: ThemePalette, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(14.dp)
    val meta = remember(highlight.page, highlight.createdAt) { highlightMeta(highlight) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clip(shape)
            .background(lerp(palette.cardSurface, palette.accentGold, if (palette.isDarkTheme) 0.05f else 0.03f))
            .border(1.dp, palette.hairline(0.25f), shape)
            .clickable(role = Role.Button, onClickLabel = "Edit this highlight", onClick = onClick)
            .padding(12.dp)
    ) {
        Box(
            modifier = Modifier
                .width(2.dp)
                .fillMaxHeight()
                .background(palette.accentGold.copy(alpha = 0.8f))
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                "“${highlight.text}”",
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                fontSize = 15.sp,
                lineHeight = 22.sp,
                color = palette.primaryText
            )
            if (meta.isNotEmpty()) {
                Text(meta, fontSize = 10.sp, letterSpacing = 0.5.sp, color = palette.secondaryText, maxLines = 1)
            }
        }
        Spacer(Modifier.width(6.dp))
        Icon(Icons.Rounded.Edit, contentDescription = null, tint = palette.secondaryText.copy(alpha = 0.6f), modifier = Modifier.size(14.dp))
    }
}

@Composable
private fun HighlightEditorDialog(
    palette: ThemePalette,
    bookTitle: String,
    initial: BookHighlight?,
    maxPage: Int,
    onDismiss: () -> Unit,
    onSave: (String, Int) -> Unit,
    onDelete: (() -> Unit)?
) {
    var text by remember(initial?.id) { mutableStateOf(initial?.text ?: "") }
    var pageText by remember(initial?.id) { mutableStateOf(initial?.page?.takeIf { it > 0 }?.toString() ?: "") }
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = palette.primaryText,
        unfocusedTextColor = palette.primaryText,
        focusedContainerColor = palette.cardSurface,
        unfocusedContainerColor = palette.cardSurface,
        cursorColor = palette.accentGold,
        focusedBorderColor = palette.accentGold,
        unfocusedBorderColor = palette.hairline(0.45f),
        focusedLabelColor = palette.accentGold,
        unfocusedLabelColor = palette.secondaryText,
        focusedPlaceholderColor = palette.secondaryText,
        unfocusedPlaceholderColor = palette.secondaryText
    )
    FoldSafeDialog(onDismissRequest = onDismiss, properties = DialogProperties()) {
        val shape = RoundedCornerShape(24.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 640.dp)
                .clip(shape)
                .background(palette.elevatedSurface)
                .border(1.dp, palette.hairline(0.5f), shape)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SectionLabel(if (initial == null) "Save a line" else "Edit your line", palette)
            Text(
                bookTitle,
                fontFamily = FontFamily.Serif,
                fontSize = 18.sp,
                color = palette.primaryText,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            OutlinedTextField(
                value = text,
                onValueChange = { if (it.length <= 1200) text = it },
                placeholder = { Text("Type the line exactly as it is in your copy…", fontSize = 13.sp) },
                textStyle = androidx.compose.ui.text.TextStyle(
                    fontFamily = FontFamily.Serif,
                    fontStyle = FontStyle.Italic,
                    fontSize = 15.sp,
                    color = palette.primaryText
                ),
                minLines = 3,
                maxLines = 8,
                shape = RoundedCornerShape(14.dp),
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = pageText,
                onValueChange = { raw -> pageText = raw.filter { it.isDigit() }.take(5) },
                label = { Text("Page (optional)", fontSize = 12.sp) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                shape = RoundedCornerShape(14.dp),
                colors = fieldColors,
                modifier = Modifier.width(160.dp)
            )
            Text(
                "Only you write these — Leafwhirl never fills in or invents lines.",
                fontSize = 10.sp,
                color = palette.secondaryText
            )
            HorizontalDivider(color = palette.hairline(0.2f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = palette.negativeCrimson, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Delete", fontSize = 12.sp, color = palette.negativeCrimson)
                    }
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) {
                    Text("Cancel", fontSize = 12.sp, color = palette.secondaryText)
                }
                Spacer(Modifier.width(6.dp))
                GoldButton(
                    text = "Save",
                    onClick = {
                        val clean = text.trim()
                        if (clean.isNotEmpty()) {
                            val page = (pageText.toIntOrNull() ?: 0).coerceIn(0, maxPage)
                            onSave(clean, page)
                        }
                    },
                    palette = palette,
                    height = 40.dp,
                    fontSize = 13
                )
            }
        }
    }
}
