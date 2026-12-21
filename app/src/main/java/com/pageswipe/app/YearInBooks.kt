package com.pageswipe.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

// ---------------------------------------------------------------------------
// Year in Books: a swipeable story of the reader's current year, built only from
// what they recorded in PageSwipe (finish dates, the desk's reading log, their own
// highlights). Nothing is estimated or invented; books without a date are named as such.
// ---------------------------------------------------------------------------

data class YearInBooksStats(
    val year: Int,
    val finished: List<BookVolume>,
    val undatedReads: Int,
    val pagesFromFinished: Int,
    val pagesLogged: Int,
    val minutesTimed: Int,
    val readingDays: Int,
    val longestStreak: Int,
    val topGenre: BookThemeStyle?,
    val topGenreCount: Int,
    val longestBook: BookVolume?,
    val fastestBook: BookVolume?,
    val fastestDays: Int,
    val loved: List<BookVolume>,
    val mostHighlighted: BookVolume?,
    val mostHighlightedCount: Int,
    val highlightsThisYear: Int,
    val quote: BookHighlight?,
    val quoteBook: BookVolume?
) {
    val pagesTotal: Int get() = pagesFromFinished + pagesLogged
    val hasAnyData: Boolean get() = finished.isNotEmpty() || pagesLogged > 0 || highlightsThisYear > 0 || readingDays > 0
}

object YearInBooksEngine {
    /** A book the reader has read (rated as read, or finished from the shelf). DNFs are not counted. */
    fun isRead(b: BookVolume): Boolean =
        b.vibe == ShelfVibe.LOVED || b.vibe == ShelfVibe.GOOD || b.vibe == ShelfVibe.TOO_SLOW ||
            (b.completed && b.vibe != ShelfVibe.DNF)

    fun yearOf(epochMillis: Long): Int = Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).year

    fun dayOf(epochMillis: Long): Long = Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()

    /**
     * The year the story tells. All of January, while nothing has been finished in the new year yet, last year's
     * story stays the one on the shelf (on 1 January the reader wants the year that just ended, not a blank page).
     */
    fun storyYear(books: List<BookVolume>, today: LocalDate = LocalDate.now()): Int {
        val year = today.year
        if (today.monthValue != 1) return year
        if (compute(books, year).finished.isNotEmpty()) return year
        return if (compute(books, year - 1).hasAnyData) year - 1 else year
    }

    fun longestRun(days: Collection<Long>): Int {
        if (days.isEmpty()) return 0
        val sorted = days.toSortedSet().toList()
        var best = 1
        var run = 1
        for (i in 1 until sorted.size) {
            run = if (sorted[i] == sorted[i - 1] + 1L) run + 1 else 1
            if (run > best) best = run
        }
        return best
    }

    fun compute(books: List<BookVolume>, year: Int = storyYear(books)): YearInBooksStats {
        val read = books.filter { isRead(it) }
        val finished = read.filter { it.finishedAt > 0L && yearOf(it.finishedAt) == year }.sortedBy { it.finishedAt }
        val finishedIds = finished.map { it.id }.toSet()
        val undated = read.count { it.finishedAt <= 0L }

        // LocalDate.ofEpochDay throws outside ±365 billion days: a corrupt log day from an old backup must not crash.
        fun inYear(day: Long): Boolean = runCatching { LocalDate.ofEpochDay(day).year == year }.getOrDefault(false)

        var pagesFromFinished = 0
        finished.forEach { b ->
            pagesFromFinished += if (b.pages > 0) b.pages else b.readingLog.filter { inYear(it.day) }.sumOf { it.pages }
        }
        var pagesLogged = 0
        var minutes = 0
        val days = HashSet<Long>()
        books.forEach { b ->
            b.readingLog.forEach { e ->
                if (inYear(e.day)) {
                    if (b.id !in finishedIds) pagesLogged += e.pages
                    minutes += e.minutes
                    // Same rule as the desk streak and bookplates: a Focus Session with no page noted still counts.
                    if (e.pages > 0 || e.focusMinutes > 0) days.add(e.day)
                }
            }
        }

        val genrePool = finished.ifEmpty { books.filter { b -> b.readingLog.any { inYear(it.day) } } }
        val genreCounts = genrePool.groupingBy { it.style }.eachCount()
        val topGenre = genreCounts.maxByOrNull { it.value }

        val longest = finished.filter { it.pages > 0 }.maxByOrNull { it.pages }
        var fastest: BookVolume? = null
        var fastestDays = 0
        if (finished.size >= 2) {
            finished.forEach { b ->
                val first = b.readingLog.minOfOrNull { it.day } ?: return@forEach
                val span = dayOf(b.finishedAt) - first + 1L
                if (span in 1L..3650L && (fastest == null || span < fastestDays)) {
                    fastest = b
                    fastestDays = span.toInt()
                }
            }
        }

        val loved = finished.filter { it.vibe == ShelfVibe.LOVED }

        var mostHighlighted: BookVolume? = null
        var mostCount = 0
        var highlightTotal = 0
        val yearHighlights = ArrayList<Pair<BookHighlight, BookVolume>>()
        books.forEach { b ->
            val mine = b.highlights.filter { it.createdAt > 0L && yearOf(it.createdAt) == year }
            highlightTotal += mine.size
            mine.forEach { yearHighlights.add(it to b) }
            if (mine.size > mostCount) {
                mostCount = mine.size
                mostHighlighted = b
            }
        }
        val quotable = yearHighlights.filter { it.first.text.trim().length in 20..240 }.ifEmpty { yearHighlights }
        val quote = quotable.maxByOrNull { it.first.createdAt }

        return YearInBooksStats(
            year = year,
            finished = finished,
            undatedReads = undated,
            pagesFromFinished = pagesFromFinished,
            pagesLogged = pagesLogged,
            minutesTimed = minutes,
            readingDays = days.size,
            longestStreak = longestRun(days),
            topGenre = topGenre?.key,
            topGenreCount = topGenre?.value ?: 0,
            longestBook = longest,
            fastestBook = fastest,
            fastestDays = fastestDays,
            loved = loved,
            mostHighlighted = mostHighlighted,
            mostHighlightedCount = mostCount,
            highlightsThisYear = highlightTotal,
            quote = quote?.first,
            quoteBook = quote?.second
        )
    }

    fun fmt(n: Int): String = NumberFormat.getIntegerInstance().format(n.toLong())
}

private enum class YearPage { COVER, FINISHED, PAGES, GENRE, STREAK, BOOKENDS, LOVED, HIGHLIGHTS, EMPTY, CLOSING }

private fun pagesFor(s: YearInBooksStats): List<YearPage> {
    if (!s.hasAnyData) return listOf(YearPage.COVER, YearPage.EMPTY, YearPage.CLOSING)
    val out = arrayListOf(YearPage.COVER, YearPage.FINISHED)
    if (s.pagesTotal > 0 || s.minutesTimed > 0) out.add(YearPage.PAGES)
    if (s.topGenre != null) out.add(YearPage.GENRE)
    if (s.longestStreak > 0) out.add(YearPage.STREAK)
    if (s.longestBook != null) out.add(YearPage.BOOKENDS)
    if (s.loved.isNotEmpty()) out.add(YearPage.LOVED)
    if (s.highlightsThisYear > 0) out.add(YearPage.HIGHLIGHTS)
    out.add(YearPage.CLOSING)
    return out
}

/** Small card used on Reading DNA and the Bookshelf strip to open the story. */
@Composable
fun YearInBooksEntryCard(palette: ThemePalette, stats: YearInBooksStats, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(18.dp)
    val brush = Brush.linearGradient(
        listOf(
            lerp(palette.cardSurface, palette.accentGold, if (palette.isDarkTheme) 0.16f else 0.10f),
            palette.cardSurface
        )
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(brush)
            .border(1.dp, palette.hairline(0.6f), shape)
            .clickable(role = Role.Button, onClickLabel = "Open your Year in Books", onClick = onOpen)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(CircleShape)
                .background(palette.accentGold.copy(alpha = 0.16f))
                .border(1.dp, palette.accentGold.copy(alpha = 0.7f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text("${stats.year % 100}".padStart(2, '0').let { "’$it" }, fontFamily = FontFamily.Serif, fontSize = 16.sp, color = palette.accentGold)
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            SectionLabel("Your ${stats.year} in books", palette)
            Spacer(Modifier.height(3.dp))
            Text(
                when {
                    stats.finished.isNotEmpty() ->
                        "${stats.finished.size} ${if (stats.finished.size == 1) "book" else "books"} read in ${stats.year} · a story in a few swipes"
                    stats.hasAnyData -> if (stats.year == LocalDate.now().year) "Your year so far, told in a few swipes" else "Your ${stats.year}, told in a few swipes"
                    else -> "Finish a book or log a page to begin this year's story"
                },
                fontFamily = FontFamily.Serif,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                color = palette.primaryText,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text("›", fontSize = 26.sp, color = palette.accentGold)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun YearInBooksDialog(palette: ThemePalette, stats: YearInBooksStats, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val pages = remember(stats) { pagesFor(stats) }
    val pagerState = rememberPagerState(pageCount = { pages.size })
    val scope = rememberCoroutineScope()
    var sharing by remember { mutableStateOf(false) }
    val bgTop = lerp(palette.outerBackdrop, Color.Black, 0.25f)
    val bgBottom = lerp(palette.bookCoverFrame, Color.Black, 0.35f)
    val ink = Color(0xFFF4ECDD)
    val gold = lerp(palette.accentHighlight, palette.accentGold, 0.35f)

    FoldSafeDialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        // v2.7.3: some phones and tablets don't hand a dialog its system-bar sizes, so the buttons slid under the
        // gesture bar. Use the real insets when present, and never less than a comfortable minimum.
        val density = LocalDensity.current
        val layoutDirection = LocalLayoutDirection.current
        val insetTop = with(density) { WindowInsets.safeDrawing.getTop(this).toDp() }
        val insetBottom = with(density) { WindowInsets.safeDrawing.getBottom(this).toDp() }
        // v3.4: in landscape the camera cutout / 3-button bar sits on the left or right.
        val insetLeft = with(density) { WindowInsets.safeDrawing.getLeft(this, layoutDirection).toDp() }
        val insetRight = with(density) { WindowInsets.safeDrawing.getRight(this, layoutDirection).toDp() }
        // v3.4: a phone held sideways has ~400 dp of height: smaller safety margins, and the Back / Next buttons
        // move to a column on the right so the page itself keeps the height.
        val shortLand = LocalScreenShape.current.isShortLandscape
        val safeTop = if (shortLand) maxOf(insetTop, 10.dp) + 4.dp else maxOf(insetTop, 28.dp) + 8.dp
        val safeBottom = if (shortLand) maxOf(insetBottom, 10.dp) + 4.dp else maxOf(insetBottom, 34.dp) + 10.dp
        val safeStart = maxOf(if (layoutDirection == LayoutDirection.Ltr) insetLeft else insetRight, 16.dp)
        val safeEnd = maxOf(if (layoutDirection == LayoutDirection.Ltr) insetRight else insetLeft, 16.dp)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(bgTop, bgBottom)))
        ) {
            StarFieldOverlay()
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = safeStart, end = safeEnd, top = safeTop, bottom = safeBottom)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(modifier = Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        pages.indices.forEach { i ->
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(3.dp)
                                    .clip(CircleShape)
                                    .background(if (i <= pagerState.currentPage) gold else ink.copy(alpha = 0.22f))
                            )
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button, onClickLabel = "Close", onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = ink)
                    }
                }
                val last = pagerState.currentPage >= pages.size - 1
                val pagerBlock: @Composable (Modifier) -> Unit = { pagerModifier ->
                HorizontalPager(
                    state = pagerState,
                    modifier = pagerModifier
                ) { page ->
                    val visible = pagerState.currentPage == page
                    val appear by animateFloatAsState(if (visible) 1f else 0f, tween(650), label = "yearPageAppear")
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(pages.size) {
                                // v2.7.3: tap the right side for the next page, the left side to go back (like stories).
                                detectTapGestures { offset ->
                                    val w = size.width.toFloat()
                                    if (offset.x >= w * 0.45f) {
                                        if (pagerState.currentPage < pages.size - 1) {
                                            scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                                        }
                                    } else if (offset.x <= w * 0.30f) {
                                        if (pagerState.currentPage > 0) {
                                            scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
                                        }
                                    }
                                }
                            }
                            .graphicsLayer {
                                alpha = 0.25f + 0.75f * appear
                                translationY = (1f - appear) * 40f
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            modifier = Modifier
                                .widthIn(max = 520.dp)
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 12.dp, vertical = 18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            YearPageContent(pages[page], stats, palette, ink, gold, visible)
                        }
                    }
                }
                }
                val navButtons: @Composable (Modifier) -> Unit = { buttonModifier ->
                    if (last) {
                        OutlineButton(
                            text = "Close",
                            onClick = onDismiss,
                            palette = palette,
                            modifier = buttonModifier,
                            height = 46.dp,
                            maxLines = 2
                        )
                        GoldButton(
                            text = "Share my year",
                            onClick = {
                                // Painted off the main thread so the last page never stutters on tap.
                                if (!sharing) {
                                    sharing = true
                                    scope.launch {
                                        val bmp = withContext(Dispatchers.Default) {
                                            runCatching { YearInBooksShare.render(palette, stats) }.getOrNull()
                                        }
                                        sharing = false
                                        if (bmp != null) YearInBooksShare.shareRendered(context, bmp, stats.year)
                                    }
                                }
                            },
                            palette = palette,
                            icon = Icons.Rounded.Share,
                            modifier = buttonModifier,
                            height = 46.dp,
                            maxLines = 2
                        )
                    } else {
                        if (pagerState.currentPage > 0) {
                            OutlineButton(
                                text = "Back",
                                onClick = { scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) } },
                                palette = palette,
                                modifier = buttonModifier,
                                height = 46.dp,
                            maxLines = 2
                            )
                        }
                        GoldButton(
                            text = if (pagerState.currentPage == 0) "Begin" else "Next",
                            onClick = { scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) } },
                            palette = palette,
                            modifier = buttonModifier,
                            height = 46.dp,
                            maxLines = 2
                        )
                    }
                }
                if (shortLand) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        pagerBlock(
                            Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(
                            modifier = Modifier.width(184.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            navButtons(Modifier.fillMaxWidth())
                        }
                    }
                } else {
                    pagerBlock(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp, bottom = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        navButtons(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun BigNumber(value: Int, visible: Boolean, gold: Color) {
    val shown by animateIntAsState(if (visible) value else 0, tween(1100), label = "yearCount")
    Text(
        YearInBooksEngine.fmt(shown),
        fontFamily = FontFamily.Serif,
        fontSize = 76.sp,
        lineHeight = 80.sp,
        color = gold,
        textAlign = TextAlign.Center
    )
}

@Composable
private fun Kicker(text: String, gold: Color) {
    Text(
        text.uppercase(),
        fontSize = 11.sp,
        letterSpacing = 2.5.sp,
        fontWeight = FontWeight.SemiBold,
        color = gold,
        textAlign = TextAlign.Center
    )
}

@Composable
private fun Headline(text: String, ink: Color) {
    Text(
        text,
        fontFamily = FontFamily.Serif,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        color = ink,
        textAlign = TextAlign.Center
    )
}

@Composable
private fun Body(text: String, ink: Color) {
    Text(
        text,
        fontSize = 14.sp,
        lineHeight = 21.sp,
        color = ink.copy(alpha = 0.78f),
        textAlign = TextAlign.Center
    )
}

@Composable
private fun Flourish(gold: Color) {
    Text("❦", fontSize = 22.sp, color = gold.copy(alpha = 0.8f))
}

@Composable
private fun MiniSpines(books: List<BookVolume>) {
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        books.take(18).forEach { b ->
            val h = (70 + (b.pages / 25)).coerceIn(72, 110).dp
            Box(
                modifier = Modifier
                    .width(22.dp)
                    .height(h)
                    .clip(RoundedCornerShape(3.dp))
                    .background(b.bindingColor)
                    .border(1.dp, b.foilColor.copy(alpha = 0.8f), RoundedCornerShape(3.dp))
                    .padding(vertical = 5.dp, horizontal = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    b.title.take(12),
                    fontSize = 7.sp,
                    fontWeight = FontWeight.Bold,
                    color = b.foilColor,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ColumnScope.YearPageContent(
    page: YearPage,
    s: YearInBooksStats,
    palette: ThemePalette,
    ink: Color,
    gold: Color,
    visible: Boolean
) {
    when (page) {
        YearPage.COVER -> {
            Flourish(gold)
            Kicker("Leafwhirl presents", gold)
            Text(
                "Your ${s.year}\nin Books",
                fontFamily = FontFamily.Serif,
                fontSize = 46.sp,
                lineHeight = 52.sp,
                color = ink,
                textAlign = TextAlign.Center
            )
            Body("A short story told from your own shelf: what you finished, the pages you turned, the lines you kept.", ink)
            Flourish(gold)
            Text("Swipe or tap Begin", fontSize = 11.sp, fontStyle = FontStyle.Italic, color = ink.copy(alpha = 0.6f))
        }
        YearPage.FINISHED -> {
            Kicker("Books finished or marked read in ${s.year}", gold)
            BigNumber(s.finished.size, visible, gold)
            Headline(
                when (s.finished.size) {
                    0 -> if (s.year == LocalDate.now().year) "This year's chapter is still being written." else "The pages you turned still tell a story."
                    1 -> "One book, start to finish."
                    in 2..5 -> "A handful of stories, all the way to the last page."
                    in 6..15 -> "A shelf's worth of endings."
                    else -> "A whole library's worth of endings."
                },
                ink
            )
            if (s.finished.isNotEmpty()) MiniSpines(s.finished)
            if (s.undatedReads > 0) {
                Body(
                    "Plus ${s.undatedReads} earlier ${if (s.undatedReads == 1) "read" else "reads"} on your shelf without a finish date, so they're not counted here.",
                    ink
                )
            }
        }
        YearPage.PAGES -> {
            Kicker("Pages turned", gold)
            BigNumber(s.pagesTotal, visible, gold)
            if (s.pagesTotal > 0) Body(
                buildString {
                    if (s.pagesFromFinished > 0) append("${YearInBooksEngine.fmt(s.pagesFromFinished)} in the books you finished")
                    if (s.pagesLogged > 0) {
                        if (length > 0) append(", plus ")
                        append("${YearInBooksEngine.fmt(s.pagesLogged)} logged at your Reading Desk")
                    }
                    append(".")
                },
                ink
            )
            if (s.minutesTimed > 0) {
                Flourish(gold)
                Kicker("Minutes timed at the desk", gold)
                BigNumber(s.minutesTimed, visible, gold)
                Body("Counted only from sittings Leafwhirl could time (two page updates in one sitting).", ink)
            }
            if (s.readingDays > 0) {
                Body("You read on ${s.readingDays} ${if (s.readingDays == 1) "day" else "different days"} in ${s.year}.", ink)
            }
        }
        YearPage.GENRE -> {
            val g = s.topGenre
            Kicker("Your top genre", gold)
            Text(g?.emoji ?: "📚", fontSize = 64.sp)
            Headline(g?.label ?: "", ink)
            Body(
                if (s.finished.isNotEmpty()) {
                    "${s.topGenreCount} of the books you finished in ${s.year}."
                } else {
                    "Most of the pages you logged in ${s.year}."
                },
                ink
            )
        }
        YearPage.STREAK -> {
            Kicker("Longest reading streak", gold)
            BigNumber(s.longestStreak, visible, gold)
            Headline(if (s.longestStreak == 1) "day in a row" else "days in a row", ink)
            Body(
                when {
                    s.longestStreak >= 30 -> "A month of evenings with a book. That is a habit, not a streak."
                    s.longestStreak >= 7 -> "A full week of reading, day after day."
                    s.longestStreak >= 3 -> "A few days running. The beginning of a ritual."
                    else -> "Every streak starts with one day."
                },
                ink
            )
        }
        YearPage.BOOKENDS -> {
            val longest = s.longestBook
            Kicker("Bookends", gold)
            if (longest != null) {
                Headline("The longest", ink)
                Text(longest.title, fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic, fontSize = 22.sp, color = gold, textAlign = TextAlign.Center)
                Body("${longest.author} · ${YearInBooksEngine.fmt(longest.pages)} pages", ink)
            }
            val fastest = s.fastestBook
            if (fastest != null) {
                Flourish(gold)
                Headline("The quickest", ink)
                Text(fastest.title, fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic, fontSize = 22.sp, color = gold, textAlign = TextAlign.Center)
                Body(
                    "From your first logged page to the end in ${s.fastestDays} ${if (s.fastestDays == 1) "day" else "days"}.",
                    ink
                )
            }
        }
        YearPage.LOVED -> {
            Kicker("Hooked!", gold)
            Headline(if (s.loved.size == 1) "The one you loved" else "The ones you loved", ink)
            s.loved.take(6).forEach { b ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(b.title, fontFamily = FontFamily.Serif, fontSize = 19.sp, color = gold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(b.author, fontSize = 12.sp, color = ink.copy(alpha = 0.7f), textAlign = TextAlign.Center, maxLines = 1)
                }
            }
            if (s.loved.size > 6) Body("…and ${s.loved.size - 6} more.", ink)
        }
        YearPage.HIGHLIGHTS -> {
            Kicker("Lines you kept", gold)
            BigNumber(s.highlightsThisYear, visible, gold)
            val most = s.mostHighlighted
            if (most != null && s.mostHighlightedCount > 1) {
                Body("Most highlighted: ${most.title} (${s.mostHighlightedCount} lines).", ink)
            }
            val q = s.quote
            val qb = s.quoteBook
            if (q != null) {
                Flourish(gold)
                Text(
                    "“${q.text.trim()}”",
                    fontFamily = FontFamily.Serif,
                    fontStyle = FontStyle.Italic,
                    fontSize = 19.sp,
                    lineHeight = 27.sp,
                    color = ink,
                    textAlign = TextAlign.Center
                )
                if (qb != null) {
                    Text(
                        "— from ${qb.title}, ${qb.author}${if (q.page > 0) " · p. ${q.page}" else ""}",
                        fontSize = 12.sp,
                        color = gold,
                        textAlign = TextAlign.Center
                    )
                }
                Text("A line you saved yourself.", fontSize = 10.sp, color = ink.copy(alpha = 0.55f))
            }
        }
        YearPage.EMPTY -> {
            Kicker("A blank first page", gold)
            Headline("Your ${s.year} story hasn't started yet.", ink)
            Body(
                "Put a book on your Reading Desk and update your page as you go, or mark a book as finished from your Bookshelf. Every finish, page and highlight lands here.",
                ink
            )
        }
        YearPage.CLOSING -> {
            Flourish(gold)
            Kicker("The end of the chapter", gold)
            Headline(
                if (s.finished.isEmpty()) "The best part of a story is turning the page." else "Here's to the next chapter.",
                ink
            )
            val lines = buildList {
                add("${s.finished.size} ${if (s.finished.size == 1) "book" else "books"} read")
                if (s.pagesTotal > 0) add("${YearInBooksEngine.fmt(s.pagesTotal)} pages turned")
                if (s.longestStreak > 1) add("${s.longestStreak}-day streak")
                s.topGenre?.let { add("Top genre: ${it.label}") }
            }
            lines.forEach { Text(it, fontFamily = FontFamily.Serif, fontSize = 17.sp, color = ink, textAlign = TextAlign.Center) }
            Body("Share the card below, or keep it as your own bookmark.", ink)
        }
    }
}

object YearInBooksShare {
    suspend fun share(context: Context, palette: ThemePalette, stats: YearInBooksStats): Boolean {
        val bmp = withContext(Dispatchers.Default) { runCatching { render(palette, stats) }.getOrNull() } ?: return false
        return shareRendered(context, bmp, stats.year)
    }

    /**
     * Shares a card already painted by [render], then frees its bitmap.
     * v3.5.2: the PNG encode and file write run on Dispatchers.IO; only the share sheet opens on the caller's thread.
     */
    suspend fun shareRendered(context: Context, bmp: Bitmap, year: Int): Boolean {
        val uri = try {
            withContext(Dispatchers.IO) { ShareImage.writePng(context, bmp, "Leafwhirl-$year-in-Books.png") }
        } finally {
            bmp.recycle()
        }
        return uri != null && ShareImage.openShareSheet(context, uri, "Share my year in books")
    }

    fun render(palette: ThemePalette, s: YearInBooksStats): Bitmap {
        val width = 1080
        val height = 1350
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        val top = lerp(palette.outerBackdrop, Color.Black, 0.25f).toArgb()
        val bottom = lerp(palette.bookCoverFrame, Color.Black, 0.35f).toArgb()
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, 0f, height.toFloat(), top, bottom, Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bg)
        val gold = lerp(palette.accentHighlight, palette.accentGold, 0.35f).toArgb()
        val cream = Color(0xFFF4ECDD).toArgb()
        val frame = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = gold
            style = Paint.Style.STROKE
            strokeWidth = 4f
        }
        canvas.drawRoundRect(44f, 44f, width - 44f, height - 44f, 30f, 30f, frame)
        frame.strokeWidth = 1.5f
        canvas.drawRoundRect(60f, 60f, width - 60f, height - 60f, 22f, 22f, frame)

        val kicker = ShareImage.paint(gold, 28f, bold = true).apply { letterSpacing = 0.22f }
        ShareImage.drawCentered(canvas, "LEAFWHIRL · YEAR IN BOOKS", width / 2f, 150f, kicker)
        val title = ShareImage.paint(cream, 84f, serif = true)
        ShareImage.drawCentered(canvas, "My ${s.year} in Books", width / 2f, 255f, title)

        val big = ShareImage.paint(gold, 96f, serif = true)
        val label = ShareImage.paint(cream, 30f).apply { alpha = 210 }
        val cells = listOf(
            YearInBooksEngine.fmt(s.finished.size) to if (s.finished.size == 1) "book read" else "books read",
            YearInBooksEngine.fmt(s.pagesTotal) to "pages turned",
            (if (s.longestStreak > 0) "${s.longestStreak}" else "—") to "day best streak",
            YearInBooksEngine.fmt(s.highlightsThisYear) to if (s.highlightsThisYear == 1) "line kept" else "lines kept"
        )
        cells.forEachIndexed { i, (value, caption) ->
            val cx = if (i % 2 == 0) width * 0.30f else width * 0.70f
            val baseY = if (i < 2) 430f else 610f
            ShareImage.drawCentered(canvas, value, cx, baseY, big)
            ShareImage.drawCentered(canvas, caption, cx, baseY + 48f, label)
        }

        val body = ShareImage.paint(cream, 34f, serif = true)
        var y = 780f
        s.topGenre?.let {
            ShareImage.drawCentered(canvas, "Top genre: ${it.label}", width / 2f, y, body)
            y += 54f
        }
        s.loved.firstOrNull()?.let {
            val line = ShareImage.wrap("Hooked by: ${it.title}", body, width - 220f, 1).firstOrNull() ?: ""
            ShareImage.drawCentered(canvas, line, width / 2f, y, body)
            y += 54f
        }
        val q = s.quote
        val qb = s.quoteBook
        if (q != null) {
            y += 20f
            val quotePaint = ShareImage.paint(cream, 36f, serif = true, italic = true)
            val lines = ShareImage.wrap("“${q.text.trim()}”", quotePaint, width - 240f, 4)
            y = ShareImage.drawLines(canvas, lines, 0f, y + 10f, 50f, quotePaint, centerX = width / 2f)
            if (qb != null) {
                val attr = ShareImage.paint(gold, 26f)
                val a = ShareImage.wrap("— a line I kept from ${qb.title}", attr, width - 240f, 1).firstOrNull() ?: ""
                ShareImage.drawCentered(canvas, a, width / 2f, y + 6f, attr)
            }
        } else if (s.finished.isEmpty()) {
            val soft = ShareImage.paint(cream, 34f, serif = true, italic = true)
            ShareImage.drawCentered(
                canvas,
                if (s.year == LocalDate.now().year) "This year's story is still being written." else "Every page turned is part of the story.",
                width / 2f,
                y + 30f,
                soft
            )
        }

        val footer = ShareImage.paint(gold, 28f, serif = true, italic = true)
        ShareImage.drawCentered(canvas, "Leafwhirl — your personal reading room", width / 2f, height - 100f, footer)
        return bmp
    }
}
