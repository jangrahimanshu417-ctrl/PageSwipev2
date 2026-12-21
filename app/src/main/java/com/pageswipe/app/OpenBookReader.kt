package com.pageswipe.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------------------------------------------
// v3.4.0 "Open book": on wide screens (tablets, the foldable's inner screen, any landscape window at least 700 dp
// wide) the Book Pharmacy story reader and the Morning readers set the text as two facing pages with a soft gutter.
// Pagination measures every paragraph once with a private TextMeasurer off the main thread (greedy "simple" line
// breaking, so a paragraph cut at a line end renders with exactly the same lines on both pages), keeps the result
// per (text, page size, text size), and splits only at line ends, never leaving a single line alone.
// Spreads turn with a swipe or a tap on the outer page edges: the paper stays still while the text glides a little
// and cross-fades (read in graphicsLayer, nothing recomposes per frame); calmMotion turns with a short fade.
// ---------------------------------------------------------------------------------------------------------------

internal const val BOOK_PAGE_TEXT = 0
internal const val BOOK_PAGE_ART = 1
internal const val BOOK_PAGE_TAKE = 2
internal const val BOOK_PAGE_CHECK_IN = 3
internal const val BOOK_PAGE_TAKE_AND_CHECK_IN = 4
internal const val BOOK_PAGE_END = 5

internal const val BOOK_CLOSE_PHARMACY = 0
internal const val BOOK_CLOSE_MORNING = 1

/**
 * Wide enough for two facing pages: the foldable's inner screen, tablets in both orientations (v3.5: a tablet held
 * upright, about 800 dp wide, reads as a book too: a spread needs about 700 dp) and landscape windows >= 700 dp wide.
 */
internal fun readerWantsBook(widthDp: Float, heightDp: Float): Boolean =
    widthDp >= 840f || (widthDp >= 700f && (widthDp > heightDp || min(widthDp, heightDp) >= 600f))

/**
 * v3.5: the character offset at the top of a scrolling column, from the placed coordinates of its [paragraphs]
 * ([coords], one per paragraph; [viewportTop] is the column's top in root coordinates). Paragraphs are counted as
 * the open book counts them (each followed by one separator). Null when nothing is laid out.
 */
internal fun columnCharAtTop(paragraphs: List<String>, coords: Array<LayoutCoordinates?>, viewportTop: Float): Int? {
    var start = 0
    for (i in paragraphs.indices) {
        val len = paragraphs[i].length
        val c = coords.getOrNull(i)
        if (c != null && c.isAttached && len > 0) {
            val top = c.positionInRoot().y - viewportTop
            val h = c.size.height.toFloat()
            if (top + h > 1f) {
                val f = if (top >= 0f || h <= 0f) 0f else (-top / h).coerceIn(0f, 1f)
                return start + (f * len).toInt()
            }
        }
        start += len + 1
    }
    return null
}

/**
 * v3.5: the scroll position (pixels) that brings character [char] to the top of a scrolling column, from the placed
 * coordinates of its [paragraphs] (see [columnCharAtTop]); [scrollValue] is the column's current scroll. Null when
 * the paragraph holding it is not laid out.
 */
internal fun columnScrollForChar(
    paragraphs: List<String>,
    coords: Array<LayoutCoordinates?>,
    viewportTop: Float,
    scrollValue: Int,
    char: Int,
): Int? {
    var start = 0
    for (i in paragraphs.indices) {
        val len = paragraphs[i].length
        val end = start + len + 1
        if (char < end || i == paragraphs.size - 1) {
            val c = coords.getOrNull(i) ?: return null
            if (!c.isAttached) return null
            val top = c.positionInRoot().y - viewportTop + scrollValue
            val f = if (len <= 0) 0f else ((char - start).toFloat() / len.toFloat()).coerceIn(0f, 1f)
            return (top + f * c.size.height).roundToInt().coerceAtLeast(0)
        }
        start = end
    }
    return null
}

/**
 * v3.5: true only inside the open book's settled (visible) spread. The neighbour spreads the pager keeps composed
 * build their text and edge zones without any pointer input, so they can never take a long-press or a tap.
 */
internal val LocalBookSpreadActive = compositionLocalOf { true }

/** A run of one paragraph [start, end) placed on a page. */
internal class BookPiece(val paragraph: Int, val start: Int, val end: Int, val heading: Boolean)

/**
 * One page. [firstChar] is the global character offset of its first text; [firstSentence] is the read-aloud index of
 * the first sentence that starts on it (Int.MAX_VALUE for pages the voice never reaches).
 */
internal class BookPage(
    val kind: Int,
    val pieces: List<BookPiece>,
    val withHeader: Boolean,
    val firstChar: Int,
    val firstSentence: Int,
)

/** A header line (title, source, ornament) measured as it will be drawn. */
internal class BookHeaderLine(val text: String, val style: TextStyle, val gapBeforePx: Int)

/** What a page holds and how its text is set. */
internal class BookTypeset(
    val widthPx: Int,
    val heightPx: Int,
    val body: TextStyle,
    val heading: TextStyle,
    val paragraphGapPx: Int,
    val headingTopPx: Int,
    val headingBottomPx: Int,
    val header: List<BookHeaderLine>,
    val headerAfterPx: Int,
    val signature: String,
)

internal class BookPages(
    val key: String,
    val pages: List<BookPage>,
    val totalChars: Int,
    val sentenceFirst: IntArray,
    val sentenceSpans: List<List<IntRange>>,
    val closingSentence: Int,
) {
    val spreadCount: Int get() = (pages.size + 1) / 2
    private val textPages: Int = pages.count { it.kind == BOOK_PAGE_TEXT }

    /** The spread holding character [c] of the text (0 = the start). */
    fun spreadOfChar(c: Int): Int {
        var best = 0
        for ((i, p) in pages.withIndex()) {
            if (p.kind == BOOK_PAGE_TEXT && p.firstChar <= c) best = i
        }
        return (best / 2).coerceIn(0, (spreadCount - 1).coerceAtLeast(0))
    }

    /** The first character shown on [spread] (the end of the text for the closing spread). */
    fun charAtSpread(spread: Int): Int {
        val a = spread * 2
        for (i in a..min(a + 1, pages.size - 1)) {
            if (i >= 0 && pages[i].kind == BOOK_PAGE_TEXT) return pages[i].firstChar
        }
        return if (spread <= 0) 0 else totalChars
    }

    /** The spread where read-aloud sentence [s] begins. */
    fun spreadOfSentence(s: Int): Int {
        var best = 0
        for ((i, p) in pages.withIndex()) {
            if (p.firstSentence != Int.MAX_VALUE && p.firstSentence <= s) best = i
        }
        return (best / 2).coerceIn(0, (spreadCount - 1).coerceAtLeast(0))
    }

    /** How much of the text has been shown once [spread] is open (0..1). */
    fun progressAt(spread: Int): Float {
        if (textPages <= 0) return 1f
        val last = spread * 2 + 1
        var seen = 0
        for (i in 0..min(last, pages.size - 1)) {
            if (pages[i].kind == BOOK_PAGE_TEXT) seen++
        }
        if (last >= pages.size - 1) return 1f
        return (seen.toFloat() / textPages.toFloat()).coerceIn(0f, 1f)
    }
}

private fun bookMeasure(measurer: TextMeasurer, text: String, style: TextStyle, width: Int): TextLayoutResult =
    measurer.measure(
        text = AnnotatedString(text),
        style = style,
        constraints = Constraints(maxWidth = width.coerceAtLeast(1)),
        skipCache = true
    )

/** Index of the first sentence that starts at or after [from] in [spans] (spans.size when none). */
private fun firstSentenceFrom(spans: List<IntRange>, from: Int): Int {
    for ((i, s) in spans.withIndex()) {
        if (s.first >= from) return i
    }
    return spans.size
}

/**
 * Lays [paragraphs] out on pages of [t]. [headings] marks centred heading paragraphs (Morning texts); [readTitle] is
 * the title as read aloud (its sentences come before the paragraphs'). [leadingArt]: page 1 is a frontispiece.
 */
internal fun paginateBook(
    measurer: TextMeasurer,
    key: String,
    paragraphs: List<String>,
    headings: BooleanArray?,
    readTitle: String,
    leadingArt: Boolean,
    closing: Int,
    hasTake: Boolean,
    t: BookTypeset,
): BookPages {
    val w = t.widthPx.coerceAtLeast(1)
    val h = t.heightPx.coerceAtLeast(1)
    // Sentences, as ReadAloudControl splits the read text (line breaks always end a sentence).
    var nextSentence = sentenceSpans(readTitle).size
    val sentenceFirst = IntArray(paragraphs.size)
    val allSpans = ArrayList<List<IntRange>>(paragraphs.size)
    val paraStart = IntArray(paragraphs.size)
    var chars = 0
    for ((i, p) in paragraphs.withIndex()) {
        val spans = sentenceSpans(p)
        sentenceFirst[i] = nextSentence
        allSpans.add(spans)
        nextSentence += spans.size
        paraStart[i] = chars
        chars += p.length + 1
    }
    val closingSentence = nextSentence

    val pages = ArrayList<BookPage>()
    if (leadingArt) pages.add(BookPage(BOOK_PAGE_ART, emptyList(), false, 0, 0))

    var headerH = 0
    for (line in t.header) {
        headerH += line.gapBeforePx + ceil(bookMeasure(measurer, line.text, line.style, w).size.height.toDouble()).toInt()
    }
    headerH += t.headerAfterPx

    var cur = ArrayList<BookPiece>()
    var withHeader = true
    var y = headerH
    var prevBody = false
    val bodyLine = ceil(bookMeasure(measurer, "Mg", t.body, w).size.height.toDouble()).toInt()

    fun flush() {
        if (cur.isEmpty() && !withHeader) return
        val first = cur.firstOrNull()
        val firstChar = if (first == null) 0 else paraStart[first.paragraph] + first.start
        val firstSentence = if (first == null) {
            0
        } else {
            sentenceFirst[first.paragraph] + firstSentenceFrom(allSpans[first.paragraph], first.start)
        }
        pages.add(BookPage(BOOK_PAGE_TEXT, cur, withHeader, firstChar, if (withHeader) 0 else firstSentence))
        cur = ArrayList()
        withHeader = false
        y = 0
        prevBody = false
    }

    fun pageHasContent(): Boolean = cur.isNotEmpty() || withHeader

    for ((i, text) in paragraphs.withIndex()) {
        if (text.isBlank()) continue
        val heading = headings != null && i < headings.size && headings[i]
        if (heading) {
            val gap = if (prevBody) t.paragraphGapPx else 0
            val hh = t.headingTopPx + ceil(bookMeasure(measurer, text.trim(), t.heading, w).size.height.toDouble()).toInt() + t.headingBottomPx
            // Keep a heading with at least two lines of what follows.
            val flushed = pageHasContent() && y + gap + hh + bodyLine * 2 > h
            if (flushed) flush()
            cur.add(BookPiece(i, 0, text.length, true))
            y += (if (flushed) 0 else gap) + hh
            prevBody = false
            continue
        }
        val layout = bookMeasure(measurer, text, t.body, w)
        val lines = layout.lineCount
        var line = 0
        while (line < lines) {
            val gap = if (prevBody) t.paragraphGapPx else 0
            val top = layout.getLineTop(line)
            val avail = (h - y - gap).toFloat()
            var k = 0
            while (line + k < lines && layout.getLineBottom(line + k) - top <= avail) k++
            val remaining = lines - line
            if (k in 1 until remaining) {
                // No widow: never carry a single last line over; no orphan: never strand a single first line.
                if (k == remaining - 1 && k >= 3) k -= 1
                if (k == 1 && remaining > 1 && pageHasContent()) k = 0
            }
            if (k == 0) {
                if (pageHasContent()) {
                    flush()
                    continue
                }
                k = 1
            }
            val start = layout.getLineStart(line)
            val end = if (line + k >= lines) text.length else layout.getLineStart(line + k)
            cur.add(BookPiece(i, start.coerceIn(0, text.length), end.coerceIn(start, text.length), false))
            y += gap + ceil((layout.getLineBottom(line + k - 1) - top).toDouble()).toInt()
            prevBody = true
            line += k
            if (line < lines) flush()
        }
    }
    flush()

    if (closing == BOOK_CLOSE_PHARMACY) {
        val lastText = pages.size - 1
        if (hasTake) {
            if (lastText % 2 == 0) {
                pages.add(BookPage(BOOK_PAGE_TAKE_AND_CHECK_IN, emptyList(), false, chars, closingSentence))
            } else {
                pages.add(BookPage(BOOK_PAGE_TAKE, emptyList(), false, chars, closingSentence))
                pages.add(BookPage(BOOK_PAGE_CHECK_IN, emptyList(), false, chars, closingSentence))
            }
        } else {
            pages.add(BookPage(BOOK_PAGE_CHECK_IN, emptyList(), false, chars, closingSentence))
        }
    } else {
        pages.add(BookPage(BOOK_PAGE_END, emptyList(), false, chars, Int.MAX_VALUE))
    }
    return BookPages(key, pages, chars, sentenceFirst, allSpans, closingSentence)
}

/** A few recent paginations, so reopening a story or rotating back is instant. */
internal object BookPageCache {
    private val map = LinkedHashMap<String, BookPages>(16, 0.75f, true)

    fun get(key: String): BookPages? = synchronized(map) { map[key] }

    fun put(key: String, pages: BookPages) {
        synchronized(map) {
            map[key] = pages
            while (map.size > 12) {
                val eldest = map.keys.iterator().next()
                map.remove(eldest)
            }
        }
    }
}

/** The surrounding text style with simple (greedy) line breaks: what the pages are measured and drawn with. */
@OptIn(ExperimentalTextApi::class)
@Composable
internal fun rememberBookBaseStyle(): TextStyle {
    val base = LocalTextStyle.current
    return remember(base) { base.merge(TextStyle(lineBreak = LineBreak.Simple, hyphens = Hyphens.None)) }
}

/**
 * The pages for [key] at [typeset], paginated off the main thread (cached); null until ready or when [typeset] is null.
 */
@Composable
internal fun rememberBookPages(
    key: String,
    paragraphs: List<String>,
    headings: BooleanArray?,
    readTitle: String,
    leadingArt: Boolean,
    closing: Int,
    hasTake: Boolean,
    typeset: BookTypeset?,
): BookPages? {
    val resolver = LocalFontFamilyResolver.current
    val localDensity = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val cacheKey = if (typeset == null) null else key + "|" + (if (leadingArt) "a" else "-") + "|" + typeset.signature
    val result = remember { mutableStateOf<Pair<String, BookPages>?>(null) }
    LaunchedEffect(cacheKey) {
        if (cacheKey == null || typeset == null) return@LaunchedEffect
        val hit = BookPageCache.get(cacheKey)
        if (hit != null) {
            result.value = Pair(cacheKey, hit)
            return@LaunchedEffect
        }
        val pages: BookPages = try {
            withContext(Dispatchers.Default) {
                paginateBook(
                    TextMeasurer(resolver, localDensity, direction),
                    key, paragraphs, headings, readTitle, leadingArt, closing, hasTake, typeset
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            // One retry on the main thread; v3.5.2: a second failure leaves the pages blank instead of crashing the app.
            runCatching {
                paginateBook(
                    TextMeasurer(resolver, localDensity, direction),
                    key, paragraphs, headings, readTitle, leadingArt, closing, hasTake, typeset
                )
            }.getOrNull() ?: return@LaunchedEffect
        }
        BookPageCache.put(cacheKey, pages)
        result.value = Pair(cacheKey, pages)
    }
    if (cacheKey == null) return null
    val r = result.value
    if (r != null && r.first == cacheKey) return r.second
    return BookPageCache.get(cacheKey)
}

/** The book's size and margins in pixels, so text is measured and drawn at exactly the same width. */
internal class BookGeometry(
    val bookW: Int,
    val bookH: Int,
    val outer: Int,
    val gutter: Int,
    val top: Int,
    val bottom: Int,
    val short: Boolean,
) {
    val half: Int get() = bookW / 2
    val textW: Int get() = (half - outer - gutter).coerceAtLeast(1)
    val textH: Int get() = (bookH - top - bottom).coerceAtLeast(1)
}

/**
 * Fits an open book into an area of [areaW] x [areaH] px. [short]: a phone held sideways (little height): tighter
 * margins. Pages never get wider than a comfortable ~70-character line at [textSizeSp], nor much taller than 1.6x wide.
 */
internal fun bookGeometryFor(areaW: Int, areaH: Int, short: Boolean, textSizeSp: Float, dpPx: Float, fontScale: Float): BookGeometry {
    val deskX = ((if (short) 12f else 28f) * dpPx).roundToInt()
    val deskTop = ((if (short) 2f else 10f) * dpPx).roundToInt()
    val deskBottom = ((if (short) 8f else 22f) * dpPx).roundToInt()
    val outer = ((if (short) 32f else 46f) * dpPx).roundToInt()
    val gutter = ((if (short) 22f else 30f) * dpPx).roundToInt()
    val top = ((if (short) 14f else 30f) * dpPx).roundToInt()
    val bottom = ((if (short) 30f else 46f) * dpPx).roundToInt()
    val maxText = (textSizeSp * fontScale * 34f * dpPx).roundToInt()
    val maxPage = maxText + outer + gutter
    val bookW = min(areaW - deskX * 2, maxPage * 2).coerceAtLeast(1)
    val pageW = bookW / 2
    val maxH = (pageW * 1.6f).roundToInt()
    val bookH = min(areaH - deskTop - deskBottom, maxH).coerceAtLeast(1)
    return BookGeometry(bookW, bookH, outer, gutter, top, bottom, short)
}

/** Fixes a node to exactly [w] x [h] pixels. */
internal fun Modifier.bookExact(w: Int, h: Int): Modifier = this.layout { measurable, _ ->
    val p = measurable.measure(Constraints.fixed(w.coerceAtLeast(0), h.coerceAtLeast(0)))
    layout(w.coerceAtLeast(0), h.coerceAtLeast(0)) { p.place(0, 0) }
}

/** The paper tone for the current theme: the page surface, a touch warmer (and lighter on light themes). */
internal fun bookPaper(palette: ThemePalette): Color =
    if (palette.isDarkTheme) {
        lerp(lerp(palette.pageSurface, Color.White, 0.045f), palette.accentGold, 0.035f)
    } else {
        lerp(lerp(palette.pageSurface, Color.White, 0.3f), palette.accentGold, 0.04f)
    }

/** The desk around the book: a little deeper than the page so the book sits on it. */
internal fun bookDesk(palette: ThemePalette): Brush {
    val base = palette.pageSecondary
    return if (palette.isDarkTheme) {
        Brush.verticalGradient(listOf(lerp(base, Color.Black, 0.18f), lerp(base, Color.Black, 0.32f)))
    } else {
        Brush.verticalGradient(listOf(lerp(base, palette.accentGold, 0.06f), lerp(base, Color.Black, 0.08f)))
    }
}

/** Turns to [target]: a calm glide, or (calmMotion) a short fade. */
@OptIn(ExperimentalFoundationApi::class)
internal suspend fun bookTurnTo(pager: PagerState, target: Int, calmMotion: Boolean, fade: Animatable<Float, AnimationVector1D>) {
    if (target < 0 || target >= pager.pageCount || target == pager.currentPage) return
    if (calmMotion) {
        fade.animateTo(0f, tween(durationMillis = 140))
        pager.scrollToPage(target)
        fade.animateTo(1f, tween(durationMillis = 240))
    } else {
        pager.animateScrollToPage(target, animationSpec = tween(durationMillis = 620, easing = FastOutSlowInEasing))
    }
}

/**
 * The open book: paper with a soft centre gutter, folios, and the spreads in a pager. [pageContent] draws one page
 * (its text area is exactly [BookGeometry.textW] x [BookGeometry.textH]); [pages] null shows blank paper.
 * [readState] (optional) turns the spread when the voice reaches the next page.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun OpenBook(
    palette: ThemePalette,
    geometry: BookGeometry,
    pages: BookPages?,
    pagerState: PagerState,
    calmMotion: Boolean,
    contentAlpha: () -> Float,
    contentShift: () -> Float,
    note: String,
    readState: ReadAloudState?,
    modifier: Modifier = Modifier,
    pageContent: @Composable (page: BookPage, index: Int, spread: Int) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val fade = remember { Animatable(1f) }
    val paper = bookPaper(palette)
    val edge = palette.pageEdgeStack
    val dark = palette.isDarkTheme
    val folioColor = palette.secondaryText.copy(alpha = 0.72f)
    val latestPages by rememberUpdatedState(pages)
    val latestCalm by rememberUpdatedState(calmMotion)

    // Follow the voice: turn when it starts a sentence on a later (or earlier) spread.
    if (readState != null) {
        LaunchedEffect(readState, pagerState) {
            snapshotFlow { readState.currentSentence }.collect { s ->
                val p = latestPages
                if (s >= 0 && p != null && !pagerState.isScrollInProgress) {
                    val target = p.spreadOfSentence(s)
                    if (target != pagerState.currentPage) bookTurnTo(pagerState, target, latestCalm, fade)
                }
            }
        }
    }

    val shape = RoundedCornerShape(if (geometry.short) 4.dp else 6.dp)
    Box(
        modifier
            .bookExact(geometry.bookW, geometry.bookH)
            .shadow(if (geometry.short) 6.dp else 12.dp, shape, clip = false)
    ) {
        // Paper, gutter shadow and page-block edges: drawn once per size, never per frame.
        Spacer(
            Modifier
                .fillMaxSize()
                .clip(shape)
                .drawWithCache {
                    val w = size.width
                    val h = size.height
                    val mid = w / 2f
                    val gw = min(w * 0.07f, 44.dp.toPx())
                    val shade = Color.Black.copy(alpha = if (dark) 0.34f else 0.13f)
                    val paperBrush = Brush.verticalGradient(
                        listOf(lerp(paper, Color.White, if (dark) 0.015f else 0.12f), paper, lerp(paper, Color.Black, if (dark) 0.06f else 0.025f))
                    )
                    val gutterLeft = Brush.horizontalGradient(
                        0f to Color.Transparent,
                        0.65f to shade.copy(alpha = shade.alpha * 0.35f),
                        1f to shade,
                        startX = mid - gw,
                        endX = mid
                    )
                    val gutterRight = Brush.horizontalGradient(
                        0f to shade,
                        0.35f to shade.copy(alpha = shade.alpha * 0.35f),
                        1f to Color.Transparent,
                        startX = mid,
                        endX = mid + gw
                    )
                    val ew = 10.dp.toPx()
                    val edgeShade = Color.Black.copy(alpha = if (dark) 0.16f else 0.05f)
                    val outerLeft = Brush.horizontalGradient(listOf(edgeShade, Color.Transparent), startX = 0f, endX = ew)
                    val outerRight = Brush.horizontalGradient(listOf(Color.Transparent, edgeShade), startX = w - ew, endX = w)
                    val corner = (if (geometry.short) 4.dp else 6.dp).toPx()
                    val stroke = 1.dp.toPx()
                    onDrawBehind { // kt_check:ignore (CacheDrawScope member)
                        drawRoundRect(
                            brush = paperBrush,
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(corner, corner)
                        )
                        // The page block's edges at both outer sides.
                        drawLine(edge, Offset(stroke * 1.5f, corner), Offset(stroke * 1.5f, h - corner), strokeWidth = stroke, alpha = 0.55f)
                        drawLine(edge, Offset(stroke * 3.5f, corner), Offset(stroke * 3.5f, h - corner), strokeWidth = stroke, alpha = 0.35f)
                        drawLine(edge, Offset(w - stroke * 1.5f, corner), Offset(w - stroke * 1.5f, h - corner), strokeWidth = stroke, alpha = 0.55f)
                        drawLine(edge, Offset(w - stroke * 3.5f, corner), Offset(w - stroke * 3.5f, h - corner), strokeWidth = stroke, alpha = 0.35f)
                        drawRect(brush = outerLeft, topLeft = Offset(0f, 0f), size = Size(ew, h))
                        drawRect(brush = outerRight, topLeft = Offset(w - ew, 0f), size = Size(ew, h))
                        drawRect(brush = gutterLeft, topLeft = Offset(mid - gw, 0f), size = Size(gw, h))
                        drawRect(brush = gutterRight, topLeft = Offset(mid, 0f), size = Size(gw, h))
                        drawLine(shade, Offset(mid, 0f), Offset(mid, h), strokeWidth = stroke, alpha = 0.6f)
                    }
                }
                .paperGrain(true, alpha = if (dark) 0.12f else 0.22f)
        )
        if (pages != null) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = contentAlpha() * fade.value
                        translationY = contentShift()
                    },
                beyondViewportPageCount = 1,
                key = { it }
            ) { spread ->
                // v3.5: only the settled spread takes long-presses and edge taps (recomposes once per turn).
                val active by remember(spread, pagerState) { derivedStateOf { pagerState.settledPage == spread } }
                CompositionLocalProvider(LocalBookSpreadActive provides active) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            // The paper stays still: the text glides only a fifth of the way and cross-fades.
                            val off = (pagerState.currentPage - spread) + pagerState.currentPageOffsetFraction
                            val a = (1f - abs(off) * 1.25f).coerceIn(0f, 1f)
                            alpha = a
                            // v3.5: a neighbour that has faded out goes back to its own place beside the visible
                            // spread (off screen), instead of lying invisibly over it where it took the touches.
                            translationX = if (a <= 0f) 0f else off * size.width * 0.8f
                        }
                        .then(if (active) Modifier else Modifier.clearAndSetSemantics { })
                ) {
                    val left = spread * 2
                    val right = left + 1
                    for (index in left..right) {
                        if (index < pages.pages.size) {
                            val isLeft = index == left
                            val x = if (isLeft) geometry.outer else geometry.half + geometry.gutter
                            Box(
                                Modifier
                                    .offset { IntOffset(x, geometry.top) }
                                    .bookExact(geometry.textW, geometry.textH)
                            ) {
                                pageContent(pages.pages[index], index, spread)
                            }
                            val page = pages.pages[index]
                            val folio = if (page.kind == BOOK_PAGE_TEXT) (index + 1).toString() else ""
                            val folioText = if (!isLeft && note.isNotEmpty()) {
                                if (folio.isEmpty()) note else "$note   \u00B7   $folio"
                            } else {
                                folio
                            }
                            if (folioText.isNotEmpty()) {
                                val folioX = if (isLeft) geometry.outer else geometry.half + geometry.gutter
                                Box(
                                    Modifier
                                        .offset { IntOffset(folioX, geometry.bookH - geometry.bottom) }
                                        .bookExact(geometry.textW, geometry.bottom),
                                    contentAlignment = if (isLeft) Alignment.CenterStart else Alignment.CenterEnd
                                ) {
                                    Text(
                                        text = folioText,
                                        color = folioColor,
                                        fontFamily = FontFamily.Serif,
                                        fontStyle = FontStyle.Italic,
                                        fontSize = 13.sp,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                    // Tap the outer page edges to turn (the settled spread only). v3.6.4: each zone is at least 48dp wide.
                    val zoneDensity = LocalDensity.current.density
                    val zoneW = maxOf(geometry.outer + (8f * zoneDensity).roundToInt(), (48f * zoneDensity).roundToInt())
                    if (spread > 0) {
                        Box(
                            Modifier
                                .bookExact(zoneW, geometry.bookH)
                                .then(
                                    if (active) {
                                        Modifier.clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            role = Role.Button,
                                            onClickLabel = "Previous pages"
                                        ) {
                                            scope.launch { bookTurnTo(pagerState, spread - 1, latestCalm, fade) }
                                        }
                                    } else {
                                        Modifier
                                    }
                                )
                        )
                    }
                    if (spread < pages.spreadCount - 1) {
                        Box(
                            Modifier
                                .offset { IntOffset(geometry.bookW - zoneW, 0) }
                                .bookExact(zoneW, geometry.bookH)
                                .then(
                                    if (active) {
                                        Modifier.clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            role = Role.Button,
                                            onClickLabel = "Next pages"
                                        ) {
                                            scope.launch { bookTurnTo(pagerState, spread + 1, latestCalm, fade) }
                                        }
                                    } else {
                                        Modifier
                                    }
                                )
                        )
                    }
                }
                }
            }
        }
    }
}

/**
 * Lays out a page's text pieces under an optional [header], with the same gaps the paginator counted. Every page can
 * scroll as a safety net (large font scales); normally its text fits exactly and nothing moves.
 */
@Composable
internal fun BookTextPage(
    page: BookPage,
    pages: BookPages,
    paragraphs: List<String>,
    palette: ThemePalette,
    textSize: Float,
    paragraphGapPx: Int,
    readState: ReadAloudState?,
    header: @Composable () -> Unit,
) {
    val gapDp = with(LocalDensity.current) { paragraphGapPx.toDp() }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
    ) {
        if (page.withHeader) header()
        var prevBody = false
        for (piece in page.pieces) {
            val text = paragraphs.getOrNull(piece.paragraph) ?: ""
            if (prevBody) Spacer(Modifier.height(gapDp))
            if (piece.heading) {
                Text(
                    text = text.trim(),
                    color = palette.accentGold,
                    fontFamily = FontFamily.Serif,
                    fontSize = (textSize - 3f).coerceAtLeast(12f).sp,
                    letterSpacing = 1.4.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 18.dp, bottom = 14.dp)
                )
                prevBody = false
            } else {
                BookTextPiece(text, piece, pages, readState, palette, textSize)
                prevBody = true
            }
        }
    }
}

/** A run of a paragraph: long-press a word for its meaning; the sentence being read aloud gets a soft gold wash. */
@Composable
private fun BookTextPiece(
    paragraph: String,
    piece: BookPiece,
    pages: BookPages,
    readState: ReadAloudState?,
    palette: ThemePalette,
    textSize: Float,
) {
    val s = piece.start.coerceIn(0, paragraph.length)
    val e = piece.end.coerceIn(s, paragraph.length)
    val fragment = remember(paragraph, s, e) { paragraph.substring(s, e) }
    val spans = pages.sentenceSpans.getOrNull(piece.paragraph)
    val first = pages.sentenceFirst.getOrNull(piece.paragraph) ?: -1
    val local by remember(readState, spans, first, s, e) {
        derivedStateOf {
            val c = readState?.currentSentence ?: -1
            if (spans == null || first < 0 || c < first || c >= first + spans.size) {
                -1
            } else {
                val span = spans[c - first]
                if (span.last < s || span.first >= e) -1 else c - first
            }
        }
    }
    // v3.5: the sentence being read aloud is a soft wash on the same long-pressable text (one call site, so the
    // voice moving on never rebuilds the text node, and a word can be looked up while it reads).
    var mark: IntRange? = null
    if (local >= 0 && spans != null) {
        val span = spans[local]
        val from = (span.first - s).coerceIn(0, fragment.length)
        val to = (span.last + 1 - s).coerceIn(from, fragment.length)
        if (to > from) mark = IntRange(from, to - 1)
    }
    LookupText(
        text = fragment,
        color = palette.primaryText,
        fontFamily = FontFamily.Serif,
        fontSize = textSize.sp,
        lineHeight = (textSize * 1.6f).sp,
        mark = mark,
        markColor = palette.accentGold.copy(alpha = if (palette.isDarkTheme) 0.22f else 0.18f),
        paragraph = piece.paragraph,
        paragraphStart = s
    )
}
