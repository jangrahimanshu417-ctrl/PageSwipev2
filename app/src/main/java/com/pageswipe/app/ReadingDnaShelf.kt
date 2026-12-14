package com.pageswipe.app

import android.graphics.Bitmap
import android.view.View
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

// ---------------------------------------------------------------------------
// Reading DNA "Your clothbound shelf": the reader's favourites as real cloth-bound
// spines on a walnut shelf. Widths follow page counts, the TITLE runs up the spine
// in foil (as large as fits, stepped down for long titles, two lines on wide
// spines, ellipsis only when truly needed) and the author's surname sits small on
// a label band at the foot. The odd book leans; a brass bookend closes each row.
//
// v2.8.2 performance rebuild (it used to stutter): each shelf row is ONE cached
// drawing instead of 24+ composables with per-spine shadows, clips, clicks and
// position callbacks. All layout, text measuring (TextLayoutResults), brushes and
// paths are computed once; the row is recorded into its own graphics layer, so
// scrolling only moves a finished picture. Nothing animates. One tap handler
// hit-tests the spines.
//
// v3.1: no cap on favourites. Each shelf row is a LazyRow of short cached segments (10 spines), so a
// shelf of hundreds of books only draws what is on screen. Hold a spine to pin it as an all-time
// favourite (an oxblood ribbon peeks out of its head); pinned books lead the shelf and never fade
// in the Reading DNA. The DNA accuracy card lives here too.
// ---------------------------------------------------------------------------

private val WoodTop = Color(0xFF8A5A34)
private val WoodFront = Color(0xFF5E3A21)
private val WoodDark = Color(0xFF3A2414)
private val AlcoveTop = Color(0xFF2B1B10)
private val AlcoveBottom = Color(0xFF3E2817)
private val BrassLight = Color(0xFFE8C77C)
private val BrassMid = Color(0xFFB98D3F)
private val BrassDark = Color(0xFF7A5822)

/** Spines per cached segment of a shelf row (each segment is one recorded drawing). */
private const val SEGMENT_SIZE = 10
private val RibbonRed = Color(0xFF7A1F1C)

private fun contrast(a: Color, b: Color): Float {
    val la = a.luminance()
    val lb = b.luminance()
    return (maxOf(la, lb) + 0.05f) / (minOf(la, lb) + 0.05f)
}

/** Foil that stays legible on the binding: the book's own foil if it reads well, else gold or blind-stamped dark ink. */
private fun legibleFoil(binding: Color, foil: Color): Color {
    if (contrast(binding, foil) >= 3.2f) return foil
    val gold = Color(0xFFF0D48E)
    if (contrast(binding, gold) >= 3.2f) return gold
    val ivory = Color(0xFFFFF6E0)
    if (contrast(binding, ivory) >= 3.2f) return ivory
    return Color(0xFF22170E)
}

private fun spineHash(id: String, salt: Int): Float {
    var h = id.hashCode() xor (salt * 0x5bd1e995)
    h = h xor (h ushr 15)
    h *= 0x2c1b3c6d
    h = h xor (h ushr 12)
    return (h and 0xFFFF) / 65535f
}

/** Spine width in dp, from the page count. */
private fun spineWidthDp(b: BookVolume): Float =
    if (b.pages > 0) (22f + b.pages / 28f).coerceIn(22f, 40f) else 25f + spineHash(b.id, 1) * 9f

/** Spine height in dp. */
private fun spineHeightDp(b: BookVolume): Float =
    (114f + spineHash(b.id, 2) * 28f + (if (b.pages > 600) 6f else 0f)).coerceAtMost(150f)

private fun surname(author: String): String {
    val clean = author.split(",", "&", " and ").firstOrNull()?.trim().orEmpty()
    return clean.split(" ").lastOrNull { it.isNotBlank() }?.trim(' ', '.')?.uppercase().orEmpty()
}

private const val ROW_H_DP = 186f
private const val PLANK_DP = 15f
private const val START_PAD_DP = 14f
private const val END_PAD_DP = 10f
private const val GAP_DP = 1.5f
private const val LEAN_GAP_DP = 3f
private const val BOOKEND_GAP_DP = 4f
private const val BOOKEND_W_DP = 30f
private const val BOOKEND_H_DP = 104f

/** One laid-out spine. Positions in px within its row strip; text measured once. */
private class ShelfSpine(
    val book: BookVolume,
    val x: Float,
    val w: Float,
    val h: Float,
    val lean: Boolean,
    val foil: Color,
    val shade: Color,
    val label: Color,
    val title: TextLayoutResult,
    /** Centre of the title along the spine (local y from the spine's top). */
    val titleMid: Float,
    val author: TextLayoutResult?,
    val bandTop: Float,
    val bandBottom: Float
)

private class ShelfStrip(
    val spines: List<ShelfSpine>,
    val width: Float,
    /** The y where the books stand (top of the plank). */
    val base: Float,
    val bookendX: Float,
    val bookendW: Float,
    val bookendH: Float,
    val description: String,
    val hasBookend: Boolean = true
)

private fun spOf(dpValue: Float, fontScale: Float): TextUnit = (dpValue / fontScale).sp

private fun halfDown(v: Float): Float = floor(v * 2f) / 2f

private fun spineTitleStyle(sizeDp: Float, fontScale: Float, caps: Boolean, lineDp: Float = 0f): TextStyle =
    TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Bold,
        fontSize = spOf(sizeDp, fontScale),
        letterSpacing = spOf(if (caps) 0.7f else 0.2f, fontScale),
        textAlign = TextAlign.Center,
        lineHeight = if (lineDp > 0f) spOf(lineDp, fontScale) else TextUnit.Unspecified
    )

/**
 * The title as large as it fits along [avail] px (and across [across] px): foil capitals first,
 * then the narrower mixed case stepped down to 8dp, then two lines on wide spines, and only then
 * a single line with an ellipsis.
 */
private fun fitSpineTitle(raw: String, avail: Float, across: Float, d: Float, fs: Float, m: TextMeasurer): TextLayoutResult {
    val text = raw.ifEmpty { "Untitled" }
    val cap = minOf(11f, across / (1.3f * d)).coerceAtLeast(6f)
    val caps = text.uppercase()
    val probe = m.measure(caps, style = spineTitleStyle(cap, fs, true), softWrap = false, maxLines = 1)
    if (probe.size.width <= avail) return probe
    val capsFit = cap * avail / probe.size.width.coerceAtLeast(1)
    if (capsFit >= 9f) {
        val r = m.measure(caps, style = spineTitleStyle(halfDown(capsFit), fs, true), softWrap = false, maxLines = 1)
        if (r.size.width <= avail) return r
    }
    val mixCap = minOf(10.5f, cap)
    val probe2 = m.measure(text, style = spineTitleStyle(mixCap, fs, false), softWrap = false, maxLines = 1)
    if (probe2.size.width <= avail) return probe2
    val mixFit = mixCap * avail / probe2.size.width.coerceAtLeast(1)
    if (mixFit >= 8f) {
        val r = m.measure(text, style = spineTitleStyle(halfDown(mixFit), fs, false), softWrap = false, maxLines = 1)
        if (r.size.width <= avail) return r
    }
    val maxW = avail.toInt().coerceAtLeast(1)
    val two = minOf(9f, across / (2.4f * d))
    if (two >= 7.5f) {
        return m.measure(
            text,
            style = spineTitleStyle(two, fs, false, two * 1.12f),
            overflow = TextOverflow.Ellipsis,
            softWrap = true,
            maxLines = 2,
            constraints = Constraints(maxWidth = maxW)
        )
    }
    return m.measure(
        text,
        style = spineTitleStyle(minOf(8f, cap), fs, false),
        overflow = TextOverflow.Ellipsis,
        softWrap = true,
        maxLines = 1,
        constraints = Constraints(maxWidth = maxW)
    )
}

private fun layoutSpine(b: BookVolume, x: Float, w: Float, h: Float, lean: Boolean, d: Float, fs: Float, m: TextMeasurer): ShelfSpine {
    val foil = legibleFoil(b.bindingColor, b.foilColor)
    val lightFoil = foil.luminance() > 0.4f
    val headEnd = 14f * d
    val tailStart = h - 14f * d
    val across = w - 6f * d
    val bandBottom = tailStart + 1f * d
    var bandTop = bandBottom
    var author: TextLayoutResult? = null
    val name = surname(b.author)
    if (name.isNotEmpty()) {
        val style = TextStyle(
            fontFamily = FontFamily.Serif,
            fontWeight = FontWeight.Medium,
            fontSize = spOf(if (w < 26f * d) 6.4f else 7f, fs),
            letterSpacing = spOf(0.5f, fs),
            textAlign = TextAlign.Center
        )
        val maxLen = minOf(42f * d, (tailStart - headEnd) * 0.3f)
        var a = m.measure(name, style = style, softWrap = false, maxLines = 1)
        if (a.size.width > maxLen) {
            a = m.measure(
                name,
                style = style,
                overflow = TextOverflow.Ellipsis,
                softWrap = true,
                maxLines = 1,
                constraints = Constraints(maxWidth = maxLen.toInt().coerceAtLeast(1))
            )
        }
        author = a
        bandTop = bandBottom - a.size.width - 10f * d
    }
    val titleStart = headEnd + 1f * d
    val titleEnd = bandTop - 5f * d
    val avail = (titleEnd - titleStart).coerceAtLeast(12f * d)
    val title = fitSpineTitle(b.title.trim(), avail, across, d, fs, m)
    return ShelfSpine(
        book = b,
        x = x,
        w = w,
        h = h,
        lean = lean,
        foil = foil,
        shade = if (lightFoil) Color.Black.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.25f),
        label = if (lightFoil) lerp(b.bindingColor, Color.Black, 0.32f) else lerp(b.bindingColor, Color.White, 0.3f),
        title = title,
        titleMid = titleStart + (titleEnd - titleStart) / 2f,
        author = author,
        bandTop = bandTop,
        bandBottom = bandBottom
    )
}

private fun buildShelfStrip(
    books: List<BookVolume>,
    density: Density,
    m: TextMeasurer,
    first: Boolean = true,
    last: Boolean = true,
    leanBase: Int = 0
): ShelfStrip {
    val d = density.density
    val fs = density.fontScale.coerceAtLeast(0.5f)
    val base = (ROW_H_DP - PLANK_DP - 8f) * d
    var x = (if (first) START_PAD_DP else GAP_DP) * d
    val list = ArrayList<ShelfSpine>(books.size)
    books.forEachIndexed { i, b ->
        val k = leanBase + i
        val lean = k > 0 && k % 7 == 4 && !(last && i == books.lastIndex)
        val h = spineHeightDp(b) * d
        if (lean) x += h * 0.12f
        val w = spineWidthDp(b) * d
        list.add(layoutSpine(b, x, w, h, lean, d, fs, m))
        x += w + (if (lean) LEAN_GAP_DP else GAP_DP) * d
    }
    val bookendX: Float
    if (last) {
        x += BOOKEND_GAP_DP * d
        bookendX = x
        x += (BOOKEND_W_DP + END_PAD_DP) * d
    } else {
        bookendX = -1f
    }
    return ShelfStrip(
        spines = list,
        width = x,
        base = base,
        bookendX = bookendX,
        bookendW = BOOKEND_W_DP * d,
        bookendH = BOOKEND_H_DP * d,
        description = "Clothbound shelf: " + books.joinToString(", ") { if (it.isAllTimeFavourite) it.title + " (all-time favourite)" else it.title },
        hasBookend = last
    )
}

/** A tiny tiled cloth weave (one bitmap shader for every spine instead of ~85 lines each). */
private fun weaveBrush(density: Float): Brush {
    val step = (2f * density).roundToInt().coerceAtLeast(2)
    val dark = Color.Black.copy(alpha = 0.075f).toArgb()
    val light = Color.White.copy(alpha = 0.04f).toArgb()
    val pixels = IntArray(step * step) { i ->
        val yy = i / step
        val xx = i % step
        if (yy == 0) dark else if (xx == step / 2) light else 0
    }
    val bmp = Bitmap.createBitmap(pixels, step, step, Bitmap.Config.ARGB_8888)
    return ShaderBrush(ImageShader(bmp.asImageBitmap(), TileMode.Repeated, TileMode.Repeated))
}

/** A few finished rows, keyed by their books and the screen density (main thread only). */
private object ShelfStripCache {
    private val entries = LinkedHashMap<String, ShelfStrip>()

    fun get(books: List<BookVolume>, density: Density, first: Boolean, last: Boolean, leanBase: Int, build: () -> ShelfStrip): ShelfStrip {
        val key = buildString {
            append(density.density)
            append('/')
            append(density.fontScale)
            append(if (first) "/F" else "/-")
            append(if (last) "L" else "-")
            append(leanBase % 7)
            books.forEach { b ->
                append('|')
                append(b.id)
                append('~')
                append(b.title)
                append('~')
                append(b.author)
                append('~')
                append(b.pages)
                append('~')
                append(b.bindingColor.toArgb())
                append('~')
                append(b.foilColor.toArgb())
                append(if (b.isAllTimeFavourite) "~*" else "~")
            }
        }
        val have = entries[key]
        if (have != null) return have
        val made = build()
        if (entries.size >= 32) {
            val oldest = entries.keys.firstOrNull()
            if (oldest != null) entries.remove(oldest)
        }
        entries[key] = made
        return made
    }
}

private fun hitSpine(strip: ShelfStrip, pos: Offset): ShelfSpine? {
    var hit: ShelfSpine? = null
    for (s in strip.spines) {
        val left = if (s.lean) s.x - s.h * 0.12f else s.x
        if (pos.x >= left - 1f && pos.x <= s.x + s.w + 1f && pos.y >= strip.base - s.h - 8f && pos.y <= strip.base + 6f) {
            hit = s
        }
    }
    return hit
}

/** The spine's on-screen bounds (same convention as rememberScreenRectOf) so the book flies out of it. */
private fun spineScreenRect(view: View, coords: LayoutCoordinates?, s: ShelfSpine, base: Float): Rect? {
    if (coords == null || !coords.isAttached) return null
    val loc = IntArray(2)
    view.getLocationOnScreen(loc)
    val tl = coords.localToWindow(Offset(s.x, base - s.h))
    return Rect(Offset(tl.x + loc[0].toFloat(), tl.y + loc[1].toFloat()), Size(s.w, s.h))
}

/**
 * The reader's favourites (Hooked!, Worth it and pinned all-time favourites) on walnut shelves. No cap: rows scroll
 * sideways lazily, segment by segment. [onToggleFavourite] (hold a spine) pins / unpins an all-time favourite.
 */
@Composable
fun ClothboundShelf(
    palette: ThemePalette,
    books: List<BookVolume>,
    modifier: Modifier = Modifier,
    onToggleFavourite: ((BookVolume) -> Unit)? = null
) {
    var opening by remember { mutableStateOf<BookVolume?>(null) }
    var origin by remember { mutableStateOf<Rect?>(null) }
    // v3.4: a wider window fits more spines per walnut row before the shelf splits into two rows
    // (~34 dp per spine; the card itself never grows past ~900 dp in any layout).
    val screenWidth = LocalScreenShape.current.widthDp
    val perRow = remember(screenWidth) { maxOf(12, ((minOf(screenWidth, 900f) - 80f) / 34f).toInt()) }
    val rows: List<List<List<BookVolume>>> = remember(books, perRow) {
        val rowBooks = if (books.size > perRow) {
            val half = (books.size + 1) / 2
            listOf(books.take(half), books.drop(half))
        } else {
            listOf(books)
        }
        rowBooks.map { it.chunked(SEGMENT_SIZE) }
    }
    val pinned = remember(books) { books.count { it.isAllTimeFavourite } }
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val weave = remember(density) { weaveBrush(density.density) }
    val onOpen = remember {
        val f: (BookVolume, Rect?) -> Unit = { b, r ->
            origin = r
            opening = b
        }
        f
    }
    DossierCard(palette = palette, modifier = modifier.fillMaxWidth()) {
        SectionLabel(
            "03 / Your clothbound shelf • ${books.size} ${if (books.size == 1) "favourite" else "favourites"}",
            palette
        )
        rows.forEach { segments ->
            ShelfRow(segments = segments, measurer = measurer, weave = weave, onOpen = onOpen, onToggleFavourite = onToggleFavourite)
        }
        Text(
            when {
                onToggleFavourite == null -> "Hooked! and Worth it books · tap a spine to open it"
                pinned > 0 -> "Tap a spine to open it · hold to pin or unpin · $pinned all-time " +
                    (if (pinned == 1) "favourite leads" else "favourites lead") + " the shelf and never fade"
                else -> "Hooked! and Worth it books · tap a spine to open it · hold one to pin an all-time favourite"
            },
            fontFamily = FontFamily.Serif,
            fontStyle = FontStyle.Italic,
            fontSize = 11.sp,
            color = palette.secondaryText
        )
    }
    opening?.let { b ->
        BookOpeningDialog(book = b, palette = palette, onDismiss = { opening = null }, origin = origin)
    }
}

/** One walnut shelf: the bay is drawn once behind a LazyRow of cached spine segments. */
@Composable
private fun ShelfRow(
    segments: List<List<BookVolume>>,
    measurer: TextMeasurer,
    weave: Brush,
    onOpen: (BookVolume, Rect?) -> Unit,
    onToggleFavourite: ((BookVolume) -> Unit)?
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(ROW_H_DP.dp)
            .clip(RoundedCornerShape(10.dp))
            .drawWithCache {
                val bay = ShelfBay(this)
                onDrawBehind { drawShelfBay(bay) } // kt_check:ignore (CacheDrawScope member)
            }
    ) {
        LazyRow(modifier = Modifier.fillMaxSize()) {
            itemsIndexed(
                segments,
                key = { i, seg -> "seg" + i + ":" + (seg.firstOrNull()?.id ?: "") }
            ) { i, seg ->
                ShelfSegment(
                    books = seg,
                    first = i == 0,
                    last = i == segments.lastIndex,
                    leanBase = i * SEGMENT_SIZE,
                    measurer = measurer,
                    weave = weave,
                    onOpen = onOpen,
                    onToggleFavourite = onToggleFavourite
                )
            }
        }
    }
}

@Composable
private fun ShelfSegment(
    books: List<BookVolume>,
    first: Boolean,
    last: Boolean,
    leanBase: Int,
    measurer: TextMeasurer,
    weave: Brush,
    onOpen: (BookVolume, Rect?) -> Unit,
    onToggleFavourite: ((BookVolume) -> Unit)?
) {
    val density = LocalDensity.current
    val view = LocalView.current
    val haptics = LocalHapticFeedback.current
    val currentOnOpen by rememberUpdatedState(onOpen)
    val currentOnToggle by rememberUpdatedState(onToggleFavourite)
    // Layout and every text measurement happen once per segment (not per frame, not per scroll), and are
    // kept for the session so a segment doesn't re-measure each time the row scrolls it back into view.
    val strip = remember(books, first, last, leanBase, density, measurer) {
        ShelfStripCache.get(books, density, first, last, leanBase) { buildShelfStrip(books, density, measurer, first, last, leanBase) }
    }
    val coords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val canPin = onToggleFavourite != null
    val actions = remember(strip, canPin) {
        val list = ArrayList<CustomAccessibilityAction>()
        strip.spines.forEach { s ->
            list.add(
                CustomAccessibilityAction(label = "Open ${s.book.title} by ${s.book.author}", action = {
                    currentOnOpen(s.book, null)
                    true
                })
            )
            if (canPin) {
                val label = if (s.book.isAllTimeFavourite) "Unpin ${s.book.title} as an all-time favourite" else "Pin ${s.book.title} as an all-time favourite"
                list.add(
                    CustomAccessibilityAction(label = label, action = {
                        val t = currentOnToggle
                        if (t != null) t(s.book)
                        t != null
                    })
                )
            }
        }
        list
    }
    val stripWidth = with(density) { strip.width.toDp() }
    Spacer(
        modifier = Modifier
            .width(stripWidth)
            .fillMaxHeight()
            .onPlaced { coords[0] = it }
            .pointerInput(strip) {
                detectTapGestures(
                    onTap = { pos ->
                        val s = hitSpine(strip, pos)
                        if (s != null) currentOnOpen(s.book, spineScreenRect(view, coords[0], s, strip.base))
                    },
                    onLongPress = { pos ->
                        val s = hitSpine(strip, pos)
                        val t = currentOnToggle
                        if (s != null && t != null) {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            t(s.book)
                        }
                    }
                )
            }
            .semantics {
                contentDescription = strip.description
                customActions = actions
            }
            // Own layer: the finished segment picture is recorded once and simply moved while scrolling.
            .graphicsLayer { }
            .drawWithCache {
                val art = StripArt(this, strip)
                onDrawBehind { drawShelfStrip(strip, art, weave) } // kt_check:ignore (CacheDrawScope member)
            }
    )
}

/** v3.1 "Of N books rated 85%+, you saved or loved M": how well the Reading DNA's high matches land. */
@Composable
fun DnaAccuracyCard(palette: ThemePalette, accuracy: DnaAccuracy, modifier: Modifier = Modifier) {
    DossierCard(palette = palette, modifier = modifier.fillMaxWidth()) {
        SectionLabel("DNA accuracy", palette)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                "Of ${accuracy.highMatchCount} books rated ${accuracy.threshold}%+, you saved or loved ${accuracy.keptCount}.",
                fontFamily = FontFamily.Serif,
                fontSize = 18.sp,
                lineHeight = 24.sp,
                color = palette.primaryText
            )
            Text(
                "${accuracy.keptPercent}% of your strongest matches were keepers · counted from your own swipes and ratings",
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                color = palette.secondaryText
            )
        }
    }
}

/** The alcove and walnut plank: brushes and the grain path built once per size. */
private class ShelfBay(scope: CacheDrawScope) {
    val w: Float = scope.size.width
    val h: Float = scope.size.height
    val dp1: Float = scope.density
    val plank: Float = PLANK_DP * dp1
    val shelfTop: Float = h - plank - 8f * dp1
    val topFace: Float = 5f * dp1
    val alcove: Brush = Brush.verticalGradient(listOf(AlcoveTop, AlcoveBottom), endY = shelfTop)
    val lamp: Brush = Brush.radialGradient(
        listOf(Color(0xFFFFD9A0).copy(alpha = 0.12f), Color.Transparent),
        center = Offset(w * 0.4f, 0f),
        radius = (w * 0.7f).coerceAtLeast(1f)
    )
    val plankTop: Brush = Brush.verticalGradient(listOf(WoodTop, lerp(WoodTop, WoodFront, 0.5f)), startY = shelfTop, endY = shelfTop + topFace)
    val plankFront: Brush = Brush.verticalGradient(listOf(WoodFront, WoodDark), startY = shelfTop + topFace, endY = shelfTop + plank)
    val contact: Brush = Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.35f), Color.Transparent), startY = shelfTop, endY = shelfTop + topFace)
    val depth: Brush = Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.45f), Color.Transparent), startY = shelfTop + plank, endY = h)
    val grain: Path = Path()

    init {
        for (k in 0 until 4) {
            val gy = shelfTop + topFace + (k + 1) * (plank - topFace) / 5f
            grain.moveTo(0f, gy)
            var gx = 0f
            while (gx <= w) {
                grain.lineTo(gx, gy + sin(gx / (38f + k * 9f) + k) * 1.2f)
                gx += 12f
            }
        }
    }
}

private fun DrawScope.drawShelfBay(bay: ShelfBay) {
    val w = bay.w
    val shelfTop = bay.shelfTop
    drawRect(bay.alcove)
    // Faint back-panel boards.
    var x = 0f
    val board = 64f * bay.dp1
    while (x < w) {
        drawLine(Color.Black.copy(alpha = 0.22f), Offset(x, 0f), Offset(x, shelfTop), strokeWidth = bay.dp1)
        x += board
    }
    // Lamp-light pooling from above.
    drawRect(bay.lamp, size = Size(w, shelfTop))
    // Plank: top face, front edge, grain and the shadows.
    drawRect(bay.plankTop, topLeft = Offset(0f, shelfTop), size = Size(w, bay.topFace))
    drawRect(bay.plankFront, topLeft = Offset(0f, shelfTop + bay.topFace), size = Size(w, bay.plank - bay.topFace))
    drawLine(Color(0xFFC08B5A).copy(alpha = 0.55f), Offset(0f, shelfTop + bay.topFace), Offset(w, shelfTop + bay.topFace), strokeWidth = bay.dp1)
    drawPath(bay.grain, Color.Black.copy(alpha = 0.14f), style = Stroke(width = 0.8f))
    drawRect(bay.contact, topLeft = Offset(0f, shelfTop), size = Size(w, bay.topFace))
    drawRect(bay.depth, topLeft = Offset(0f, shelfTop + bay.plank), size = Size(w, bay.h - shelfTop - bay.plank))
}

/** Everything the strip draws that can be prepared: cloth brushes per spine, the cast shadow, the bookend. */
private class StripArt(scope: CacheDrawScope, strip: ShelfStrip) {
    val dp1: Float = scope.density
    val cloth: Array<Brush> = Array(strip.spines.size) { i ->
        val s = strip.spines[i]
        val base = s.book.bindingColor
        Brush.horizontalGradient(
            listOf(
                lerp(base, Color.Black, 0.35f),
                lerp(base, Color.White, 0.12f),
                base,
                lerp(base, Color.Black, 0.22f),
                lerp(base, Color.Black, 0.45f)
            ),
            startX = 0f,
            endX = s.w
        )
    }
    /** A cheap gradient instead of a real shadow per spine. */
    val cast: Brush = Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.34f), Color.Transparent), startX = 0f, endX = 4f * dp1)
    val bookendW: Float = strip.bookendW
    val bookendH: Float = strip.bookendH
    val upright: Float = bookendW * 0.38f
    val foot: Float = 5f * dp1
    val bookendLeft: Float = bookendW * 0.18f
    val arch: Path = Path().apply {
        moveTo(bookendLeft, bookendH - foot)
        lineTo(bookendLeft, upright * 0.9f)
        cubicTo(bookendLeft, upright * 0.2f, bookendLeft + upright, upright * 0.2f, bookendLeft + upright, upright * 0.9f)
        lineTo(bookendLeft + upright, bookendH - foot)
        close()
    }
    val archBrush: Brush = Brush.horizontalGradient(listOf(BrassDark, BrassLight, BrassMid, BrassDark), startX = bookendLeft, endX = bookendLeft + upright)
    val footBrush: Brush = Brush.verticalGradient(listOf(BrassLight, BrassDark), startY = bookendH - foot, endY = bookendH)
    val hairline: Stroke = Stroke(width = 0.8f * dp1)
    /** All-time favourite: a ribbon marker peeking out of the head of the spine (local x 0..ribbonW). */
    val ribbonW: Float = 4.5f * dp1
    val ribbon: Path = Path().apply {
        val top = -9f * dp1
        moveTo(0f, 3f * dp1)
        lineTo(0f, top)
        lineTo(ribbonW / 2f, top + ribbonW * 0.7f)
        lineTo(ribbonW, top)
        lineTo(ribbonW, 3f * dp1)
        close()
    }
    val ribbonEdge: Stroke = Stroke(width = 0.6f * dp1)
}

private fun DrawScope.drawShelfStrip(strip: ShelfStrip, art: StripArt, weave: Brush) {
    val d = art.dp1
    val base = strip.base
    strip.spines.forEachIndexed { i, s ->
        withTransform({
            if (s.lean) rotate(-7f, pivot = Offset(s.x, base))
            translate(s.x, base - s.h)
        }) {
            drawSpineBody(s, art.cloth[i], weave, d)
            if (s.book.isAllTimeFavourite) {
                translate(left = s.w * 0.68f - art.ribbonW / 2f, top = 0f) {
                    drawPath(art.ribbon, RibbonRed)
                    drawPath(art.ribbon, BrassMid.copy(alpha = 0.8f), style = art.ribbonEdge)
                }
            }
        }
    }
    // Soft cast shadows to the right of each upright book (drawn after, so they fall on the neighbour).
    strip.spines.forEach { s ->
        if (!s.lean) {
            translate(left = s.x + s.w, top = base - s.h * 0.94f) {
                drawRect(art.cast, size = Size(4f * d, s.h * 0.94f))
            }
        }
    }
    if (strip.hasBookend) {
        translate(left = strip.bookendX, top = base - art.bookendH) {
            drawBookend(art)
        }
    }
}

/** One spine in local coordinates (0..w, 0..h). Only cached objects are used. */
private fun DrawScope.drawSpineBody(s: ShelfSpine, cloth: Brush, weave: Brush, d: Float) {
    val w = s.w
    val h = s.h
    val full = Size(w, h)
    drawRect(cloth, size = full)
    drawRect(weave, size = full)
    // Foil bands at head and tail.
    val bandInset = 7f * d
    drawRect(s.foil.copy(alpha = 0.9f), topLeft = Offset(2f * d, bandInset - 1.2f * d), size = Size(w - 4f * d, 2.4f * d))
    drawLine(s.foil.copy(alpha = 0.7f), Offset(2f * d, bandInset + 3.4f * d), Offset(w - 2f * d, bandInset + 3.4f * d), strokeWidth = 0.7f * d)
    drawRect(s.foil.copy(alpha = 0.9f), topLeft = Offset(2f * d, h - bandInset - 1.2f * d), size = Size(w - 4f * d, 2.4f * d))
    drawLine(s.foil.copy(alpha = 0.7f), Offset(2f * d, h - bandInset - 3.4f * d), Offset(w - 2f * d, h - bandInset - 3.4f * d), strokeWidth = 0.7f * d)
    // Head and tail caps, a touch darker.
    drawRect(Color.Black.copy(alpha = 0.18f), size = Size(w, 2.5f * d))
    drawRect(Color.Black.copy(alpha = 0.22f), topLeft = Offset(0f, h - 2.5f * d), size = Size(w, 2.5f * d))
    // The author's surname, small, on a little leather label at the foot.
    val a = s.author
    if (a != null) {
        drawRect(s.label.copy(alpha = 0.92f), topLeft = Offset(2.5f * d, s.bandTop), size = Size(w - 5f * d, s.bandBottom - s.bandTop))
        drawLine(s.foil.copy(alpha = 0.65f), Offset(2.5f * d, s.bandTop), Offset(w - 2.5f * d, s.bandTop), strokeWidth = 0.6f * d)
        drawLine(s.foil.copy(alpha = 0.65f), Offset(2.5f * d, s.bandBottom), Offset(w - 2.5f * d, s.bandBottom), strokeWidth = 0.6f * d)
        val mid = (s.bandTop + s.bandBottom) / 2f
        val pivot = Offset(w / 2f, mid)
        rotate(-90f, pivot = pivot) {
            drawText(
                a,
                color = s.foil.copy(alpha = 0.92f),
                topLeft = Offset(pivot.x - a.size.width / 2f, pivot.y - a.size.height / 2f),
                drawStyle = Fill
            )
        }
    }
    // The title, foil-stamped, reading bottom to top.
    val t = s.title
    val pivot = Offset(w / 2f, s.titleMid)
    val tl = Offset(pivot.x - t.size.width / 2f, pivot.y - t.size.height / 2f)
    rotate(-90f, pivot = pivot) {
        drawText(t, color = s.shade, topLeft = Offset(tl.x, tl.y + 0.8f * d), drawStyle = Fill)
        drawText(t, color = s.foil, topLeft = tl, drawStyle = Fill)
    }
}

/** A brass bookend: an arched upright on a foot plate (local 0..bookendW, 0..bookendH). */
private fun DrawScope.drawBookend(art: StripArt) {
    val w = art.bookendW
    val h = art.bookendH
    val d = art.dp1
    val left = art.bookendLeft
    val upright = art.upright
    drawPath(art.arch, art.archBrush)
    drawPath(art.arch, BrassDark.copy(alpha = 0.8f), style = art.hairline)
    drawCircle(BrassDark.copy(alpha = 0.7f), radius = upright * 0.18f, center = Offset(left + upright / 2f, upright * 0.95f), style = art.hairline)
    drawRoundRect(
        art.footBrush,
        topLeft = Offset(0f, h - art.foot),
        size = Size(w, art.foot),
        cornerRadius = CornerRadius(1.5f * d)
    )
    drawRect(Color.Black.copy(alpha = 0.3f), topLeft = Offset(left + upright, h - art.foot - 2f * d), size = Size(d, art.foot))
}
