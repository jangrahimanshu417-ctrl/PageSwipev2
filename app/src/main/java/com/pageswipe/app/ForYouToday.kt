package com.pageswipe.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.LocalCafe
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.min

// ---------------------------------------------------------------------------
// v3.0 layout: tab ids, the Pharmacy tab icon, the calm "Today" strip at the top of For You,
// the tidy discovery-controls row and the Add Books entry points.
// ---------------------------------------------------------------------------

/**
 * Bottom-bar tab ids. They are ids, not positions (the bar shows For You · Pharmacy · Matchmaker ·
 * Reading DNA · Bookshelf). Add Books left the bar in v3.0 but keeps id 3; it opens from the "+" on the
 * Bookshelf and from the menu. The active tab is session state only (never persisted).
 */
object AppTabs {
    const val FOR_YOU = 0
    const val READING_DNA = 1
    const val MATCHMAKER = 2
    const val ADD_BOOKS = 3
    const val BOOKSHELF = 4
    const val PHARMACY = 5
}

private fun todaySelectedColor(palette: ThemePalette): Color =
    if (palette.isDarkTheme) palette.accentHighlight else palette.accentGold

// ---------------------------------------------------------------------------
// The apothecary bottle (tab icon and Today card art)
// ---------------------------------------------------------------------------

/**
 * A small apothecary bottle with a heart on its label, drawn on a 24-unit grid so it sits at the same
 * size and stroke weight as the outlined tab icons. [filled] tints the glass (selected tab).
 */
internal fun DrawScope.drawApothecaryBottle(ink: Color, heart: Color, filled: Boolean) {
    val s = min(size.width, size.height) / 24f
    val cx = size.width / 2f
    val top = (size.height - 24f * s) / 2f
    val stroke = 1.7f * s
    // Cork stopper.
    drawRoundRect(
        ink,
        topLeft = Offset(cx - 3.1f * s, top + 1.2f * s),
        size = Size(6.2f * s, 3.4f * s),
        cornerRadius = CornerRadius(1.2f * s, 1.2f * s)
    )
    val body = Path().apply {
        moveTo(cx - 2.3f * s, top + 4.6f * s)
        lineTo(cx - 2.3f * s, top + 7.3f * s)
        cubicTo(cx - 2.3f * s, top + 8.9f * s, cx - 7.4f * s, top + 9.6f * s, cx - 7.4f * s, top + 12.8f * s)
        lineTo(cx - 7.4f * s, top + 20.2f * s)
        cubicTo(cx - 7.4f * s, top + 21.6f * s, cx - 6.4f * s, top + 22.6f * s, cx - 5.0f * s, top + 22.6f * s)
        lineTo(cx + 5.0f * s, top + 22.6f * s)
        cubicTo(cx + 6.4f * s, top + 22.6f * s, cx + 7.4f * s, top + 21.6f * s, cx + 7.4f * s, top + 20.2f * s)
        lineTo(cx + 7.4f * s, top + 12.8f * s)
        cubicTo(cx + 7.4f * s, top + 9.6f * s, cx + 2.3f * s, top + 8.9f * s, cx + 2.3f * s, top + 7.3f * s)
        lineTo(cx + 2.3f * s, top + 4.6f * s)
        close()
    }
    if (filled) drawPath(body, ink.copy(alpha = 0.16f))
    drawPath(body, ink, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
    // Neck ring.
    drawLine(ink, Offset(cx - 3.0f * s, top + 6.0f * s), Offset(cx + 3.0f * s, top + 6.0f * s), strokeWidth = 1.1f * s, cap = StrokeCap.Round)
    // The heart on the label.
    val hx = cx
    val hy = top + 16.6f * s
    val r = 3.1f * s
    val heartPath = Path().apply {
        moveTo(hx, hy + r * 0.95f)
        cubicTo(hx - r * 1.45f, hy - r * 0.05f, hx - r * 0.95f, hy - r * 1.15f, hx, hy - r * 0.38f)
        cubicTo(hx + r * 0.95f, hy - r * 1.15f, hx + r * 1.45f, hy - r * 0.05f, hx, hy + r * 0.95f)
        close()
    }
    drawPath(heartPath, heart)
}

/** The Pharmacy item of the bottom bar: same size, spacing and underline as the other tabs. */
@Composable
fun PharmacyNavItem(
    palette: ThemePalette,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val sel = todaySelectedColor(palette)
    val tint = if (selected) sel else palette.primaryText.copy(alpha = 0.8f)
    val heart = if (selected) sel else palette.accentGold.copy(alpha = 0.9f)
    Column(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.Tab, onClickLabel = "Book Pharmacy", onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Canvas(modifier = Modifier.size(21.dp)) { drawApothecaryBottle(tint, heart, selected) }
        Spacer(Modifier.height(4.dp))
        Text(
            "Pharmacy",
            fontSize = 10.sp,
            lineHeight = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(3.dp))
        Box(
            Modifier
                .width(14.dp)
                .height(2.dp)
                .clip(CircleShape)
                .background(if (selected) sel else Color.Transparent)
        )
    }
}

// ---------------------------------------------------------------------------
// The Today strip
// ---------------------------------------------------------------------------

private const val TODAY_CONTINUE = "continue"
private const val TODAY_MORNING = "morning"
private const val TODAY_PHARMACY = "pharmacy"
private val TODAY_CARD_HEIGHT = 60.dp

/**
 * ONE calm strip at the top of For You: Continue reading · Morning Edition · Book Pharmacy.
 * Narrow (phone, or the Fold's left column): a small pager with dots, the next card peeking in.
 * 600 dp and wider: the cards sit side by side. The day's quote rides on the Morning Edition card
 * (the quote mark opens the quote card).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TodayStrip(
    palette: ThemePalette,
    continueBook: BookVolume?,
    readingPace: ReadingPace,
    onContinueReading: () -> Unit,
    quote: BookQuote?,
    onOpenMorning: (() -> Unit)?,
    onOpenQuote: () -> Unit,
    onOpenPharmacy: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val keys: List<String> = buildList {
        if (continueBook != null) add(TODAY_CONTINUE)
        if (onOpenMorning != null) add(TODAY_MORNING)
        if (onOpenPharmacy != null) add(TODAY_PHARMACY)
    }
    if (keys.isEmpty()) return
    val card: @Composable (String, Modifier) -> Unit = { key, m ->
        if (key == TODAY_CONTINUE && continueBook != null) {
            TodayContinueCard(palette = palette, book = continueBook, pace = readingPace, onOpen = onContinueReading, modifier = m)
        } else if (key == TODAY_MORNING && onOpenMorning != null) {
            TodayMorningCard(palette = palette, quote = quote, onOpen = onOpenMorning, onOpenQuote = onOpenQuote, modifier = m)
        } else if (key == TODAY_PHARMACY && onOpenPharmacy != null) {
            TodayPharmacyCard(palette = palette, onOpen = onOpenPharmacy, modifier = m)
        }
    }
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        if (maxWidth >= 600.dp || keys.size == 1) {
            // v3.4: on a wide window one or two cards never stretch into long empty bands (~440 dp each at most).
            Row(
                modifier = Modifier
                    .widthIn(max = 440.dp * keys.size)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                keys.forEach { k -> card(k, Modifier.weight(1f)) }
            }
        } else {
            val pagerState = rememberPagerState(pageCount = { keys.size })
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(TODAY_CARD_HEIGHT),
                    contentPadding = PaddingValues(end = 34.dp),
                    pageSpacing = 8.dp
                ) { page ->
                    val k = keys.getOrNull(page)
                    if (k != null) card(k, Modifier.fillMaxWidth())
                }
                TodayDots(palette = palette, count = keys.size, current = pagerState.currentPage)
            }
        }
    }
}

@Composable
private fun TodayDots(palette: ThemePalette, count: Int, current: Int) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (i in 0 until count) {
            val on = i == current
            Box(
                modifier = Modifier
                    .padding(horizontal = 3.dp)
                    .width(if (on) 14.dp else 5.dp)
                    .height(5.dp)
                    .clip(CircleShape)
                    .background(if (on) palette.accentGold else palette.hairline(0.45f))
            )
        }
    }
}

@Composable
private fun TodayCardShell(
    palette: ThemePalette,
    onClickLabel: String,
    onClick: () -> Unit,
    modifier: Modifier,
    content: @Composable RowScope.() -> Unit
) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = modifier
            .height(TODAY_CARD_HEIGHT)
            .clip(shape)
            .background(lerp(palette.cardSurface, palette.accentGold, if (palette.isDarkTheme) 0.06f else 0.035f))
            .border(1.dp, palette.hairline(0.4f), shape)
            .clickable(role = Role.Button, onClickLabel = onClickLabel, onClick = onClick)
            .padding(start = 10.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        content()
    }
}

@Composable
private fun TodayKicker(text: String, palette: ThemePalette) {
    Text(
        text.uppercase(),
        fontSize = 9.sp,
        lineHeight = 11.sp,
        letterSpacing = 1.6.sp,
        fontWeight = FontWeight.SemiBold,
        color = palette.accentGold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun TodayContinueCard(
    palette: ThemePalette,
    book: BookVolume,
    pace: ReadingPace,
    onOpen: () -> Unit,
    modifier: Modifier
) {
    val pct = ReadingDeskLogic.percent(book.currentPage, book)
    TodayCardShell(palette, "Continue reading ${book.title}", onOpen, modifier) {
        Book3DCover(book, Modifier.width(28.dp).height(42.dp))
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            TodayKicker(if (book.pages > 0) "Continue reading · $pct%" else "Continue reading", palette)
            Text(
                book.title,
                fontFamily = FontFamily.Serif,
                fontSize = 14.sp,
                lineHeight = 17.sp,
                color = palette.primaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (book.pages > 0) {
                GoldBar(fraction = pct / 100f, palette = palette, modifier = Modifier.fillMaxWidth(), thickness = 2.dp)
            } else {
                Text(
                    ReadingDeskLogic.timeLeftLabel(book.currentPage, book, pace),
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                    color = palette.secondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = palette.accentGold, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun TodayMorningCard(
    palette: ThemePalette,
    quote: BookQuote?,
    onOpen: () -> Unit,
    onOpenQuote: () -> Unit,
    modifier: Modifier
) {
    val context = LocalContext.current
    var headline by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        headline = withContext(Dispatchers.IO) { runCatching { MorningContent.todayHeadline(context) }.getOrNull() }
    }
    TodayCardShell(palette, "Open the Morning Edition", onOpen, modifier) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(palette.accentGold.copy(alpha = if (palette.isDarkTheme) 0.2f else 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.LocalCafe, contentDescription = null, tint = palette.accentGold, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            TodayKicker("The Morning Edition", palette)
            if (quote != null) {
                Text(
                    "“${quote.text.trim()}”",
                    fontFamily = FontFamily.Serif,
                    fontStyle = FontStyle.Italic,
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    color = palette.primaryText.copy(alpha = 0.92f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            } else {
                Text(
                    headline ?: "Today's serial and a short story",
                    fontFamily = FontFamily.Serif,
                    fontSize = 14.sp,
                    lineHeight = 17.sp,
                    color = palette.primaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (quote != null) {
            // The quote card (share as an image, etc.) stays one tap away.
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(34.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClickLabel = "Open today's quote", onClick = onOpenQuote),
                contentAlignment = Alignment.Center
            ) {
                Text("“", fontFamily = FontFamily.Serif, fontSize = 24.sp, lineHeight = 24.sp, color = palette.accentGold)
            }
        } else {
            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = palette.accentGold, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun TodayPharmacyCard(palette: ThemePalette, onOpen: () -> Unit, modifier: Modifier) {
    val moment = remember { PharmacyMoments.now() }
    TodayCardShell(palette, "Open the Book Pharmacy", onOpen, modifier) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(palette.accentGold.copy(alpha = if (palette.isDarkTheme) 0.2f else 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(22.dp)) {
                drawApothecaryBottle(palette.accentGold, palette.negativeCrimson.copy(alpha = 0.85f), false)
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            TodayKicker("Book Pharmacy · ${moment.title}", palette)
            Text(
                "How are you feeling?",
                fontFamily = FontFamily.Serif,
                fontSize = 14.sp,
                lineHeight = 17.sp,
                color = palette.primaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = palette.accentGold, modifier = Modifier.size(18.dp))
    }
}

// ---------------------------------------------------------------------------
// The tidy discovery-controls row (Comfort ↔ Adventure, Filters, Blind Date, New picks)
// ---------------------------------------------------------------------------

/** A wrapping row whose items are centred vertically on each line (pills of slightly different heights line up). */
@Composable
fun TidyControlsRow(
    modifier: Modifier = Modifier,
    horizontalSpacing: Dp = 8.dp,
    verticalSpacing: Dp = 8.dp,
    content: @Composable () -> Unit
) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val hGap = horizontalSpacing.roundToPx()
        val vGap = verticalSpacing.roundToPx()
        val childConstraints = constraints.copy(minWidth = 0, minHeight = 0)
        val placeables = measurables.map { it.measure(childConstraints) }
        val maxW = constraints.maxWidth
        val lineOf = IntArray(placeables.size)
        val xs = IntArray(placeables.size)
        val lineHeights = ArrayList<Int>()
        var x = 0
        var line = 0
        var lineH = 0
        var widest = 0
        placeables.forEachIndexed { i, p ->
            if (x > 0 && x + p.width > maxW) {
                lineHeights.add(lineH)
                line++
                x = 0
                lineH = 0
            }
            lineOf[i] = line
            xs[i] = x
            x += p.width + hGap
            if (p.height > lineH) lineH = p.height
            val right = x - hGap
            if (right > widest) widest = right
        }
        if (placeables.isNotEmpty()) lineHeights.add(lineH)
        val lineTops = IntArray(lineHeights.size)
        var y = 0
        for (l in lineHeights.indices) {
            lineTops[l] = y
            y += lineHeights[l] + vGap
        }
        val totalH = if (lineHeights.isEmpty()) 0 else y - vGap
        val w = widest.coerceIn(constraints.minWidth, constraints.maxWidth)
        val h = totalH.coerceIn(constraints.minHeight, constraints.maxHeight)
        layout(w, h) {
            placeables.forEachIndexed { i, p ->
                val l = lineOf[i]
                val dy = (lineHeights[l] - p.height) / 2
                p.placeRelative(xs[i], lineTops[l] + dy)
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Add Books: the "+" on the Bookshelf and the slim bar on top of the Add Books screen
// ---------------------------------------------------------------------------

/** "+ Add books", sized and styled like the keepsake chips beside it on the Bookshelf. */
@Composable
fun AddBooksChip(palette: ThemePalette, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .background(lerp(palette.cardSurface, palette.accentGold, if (palette.isDarkTheme) 0.10f else 0.06f))
            .border(1.dp, palette.accentGold.copy(alpha = 0.6f), shape)
            .clickable(role = Role.Button, onClickLabel = "Add books", onClick = onClick)
            .padding(start = 8.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.Add, contentDescription = null, tint = palette.accentGold, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text(
            "Add books",
            fontFamily = FontFamily.Serif,
            fontSize = 12.sp,
            color = palette.primaryText,
            maxLines = 1
        )
    }
}

/** Add Books has no tab of its own any more: this bar names the screen and leads back to the Bookshelf. */
@Composable
fun AddBooksTopBar(palette: ThemePalette, onDone: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 18.dp, end = 12.dp, top = 8.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            SectionLabel("Add books", palette)
            Text(
                "Search, scan or import, then rate to teach your Reading DNA",
                fontSize = 11.sp,
                lineHeight = 14.sp,
                color = palette.secondaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        val shape = RoundedCornerShape(50)
        Row(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .height(36.dp)
                .clip(shape)
                .border(1.dp, palette.accentGold.copy(alpha = 0.7f), shape)
                .clickable(role = Role.Button, onClickLabel = "Back to the Bookshelf", onClick = onDone)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.Check, contentDescription = null, tint = palette.accentGold, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Bookshelf", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.accentGold, maxLines = 1)
        }
    }
}

/** A thin gold brush used by the signature foil and a few ornaments. */
internal fun foilBrush(base: Color, start: Offset, end: Offset): Brush = Brush.linearGradient(
    listOf(
        lerp(base, Color.Black, 0.18f),
        lerp(base, Color.White, 0.30f),
        base,
        lerp(base, Color.Black, 0.12f),
        lerp(base, Color.White, 0.22f)
    ),
    start = start,
    end = end
)
