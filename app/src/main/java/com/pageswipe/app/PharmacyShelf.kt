package com.pageswipe.app

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------------------------------------------
// v3.2.0 "Apothecary shelf", repainted: every feeling group is one bay of a painted shelf (a sunlit cottage window
// by day, a walnut apothecary cabinet by night, following the room's lighting with a soft cross-fade). The group's
// title sits on a pinned parchment card (day) or a brass plaque (night), its plain description below on a soft
// scrim. Hand-painted glass bottles stand on the plank, three to a row on phones, each with a soft contact shadow
// and a faint glow of its colour on the wood, and a parchment luggage tag hanging from its neck with the feeling's
// name in real, readable type. A tap lifts the bottle on a soft spring, a small star twinkles at its neck and a
// tinted glow blooms, then the feeling opens exactly as before. Static art is drawn from cached rects; every
// movement is read in the draw phase (graphicsLayer / draw lambdas). calmMotion: it opens straight away.
// ---------------------------------------------------------------------------------------------------------------

// The painted backdrops are 1200 x 800; bottles stand on the plank at y = 668.
private const val SHELF_SRC_W = 1200f
private const val SHELF_SRC_H = 800f
private const val SHELF_STAND = 668f

// Bottle sprites are 380 px tall; the glass base is ~1.3 % above the image's bottom edge.
private const val BOTTLE_BASE_GAP = 0.013f

// The luggage tag (143 x 300): twine loop above y 76, shoulders + eyelet to y 118, plain paper to y 286.
private const val TAG_SRC_W = 143
private const val TAG_LOOP_END = 76
private const val TAG_SHOULDER_END = 118
private const val TAG_BODY_END = 286
private const val TAG_SRC_H = 300
private const val TAG_LOOP_SCALE = 0.72f

private val ShelfInk = Color(0xFF2E2318)
private val ShelfEngraved = Color(0xFF2A1A0B)
private val ShelfDayBase = Color(0xFFB99A6C)
private val ShelfNightBase = Color(0xFF2A170B)
private val ShelfDayScrim = Color(0xE6F7EEDC)
private val ShelfNightScrim = Color(0xB3160E07)
private val ShelfDayNote = Color(0xFF3A2C1C)
private val ShelfNightNote = Color(0xFFF3E6CC)
private val ShelfBrass = Color(0xFFC9A253)

/** Glass colour of each group's bottles, for the glow on the wood and the tap bloom. */
private fun shelfGlowFor(groupId: String): Color = when (groupId) {
    "mind" -> Color(0xFF5B8FE0)
    "heart" -> Color(0xFFE58A9A)
    "empty" -> Color(0xFFE8A84A)
    "small" -> Color(0xFFB39BE8)
    "people" -> Color(0xFF5CC4A6)
    "good" -> Color(0xFFF5CF55)
    else -> Color(0xFFE8A84A)
}

/** Painted bottle for a group and shape (1 tall slender, 2 round flask, 3 squat jar, 4 teardrop, 5 square). */
private fun shelfBottleRes(groupId: String, shape: Int): Int = when (groupId) {
    "mind" -> when (shape) {
        1 -> R.drawable.lw_bottle_mind_1
        2 -> R.drawable.lw_bottle_mind_2
        3 -> R.drawable.lw_bottle_mind_3
        4 -> R.drawable.lw_bottle_mind_4
        else -> R.drawable.lw_bottle_mind_5
    }
    "heart" -> when (shape) {
        1 -> R.drawable.lw_bottle_heart_1
        2 -> R.drawable.lw_bottle_heart_2
        3 -> R.drawable.lw_bottle_heart_3
        4 -> R.drawable.lw_bottle_heart_4
        else -> R.drawable.lw_bottle_heart_5
    }
    "small" -> when (shape) {
        1 -> R.drawable.lw_bottle_small_1
        2 -> R.drawable.lw_bottle_small_2
        3 -> R.drawable.lw_bottle_small_3
        4 -> R.drawable.lw_bottle_small_4
        else -> R.drawable.lw_bottle_small_5
    }
    "people" -> when (shape) {
        1 -> R.drawable.lw_bottle_people_1
        2 -> R.drawable.lw_bottle_people_2
        3 -> R.drawable.lw_bottle_people_3
        4 -> R.drawable.lw_bottle_people_4
        else -> R.drawable.lw_bottle_people_5
    }
    "good" -> when (shape) {
        1 -> R.drawable.lw_bottle_good_1
        2 -> R.drawable.lw_bottle_good_2
        3 -> R.drawable.lw_bottle_good_3
        4 -> R.drawable.lw_bottle_good_4
        else -> R.drawable.lw_bottle_good_5
    }
    else -> when (shape) {
        1 -> R.drawable.lw_bottle_empty_1
        2 -> R.drawable.lw_bottle_empty_2
        3 -> R.drawable.lw_bottle_empty_3
        4 -> R.drawable.lw_bottle_empty_4
        else -> R.drawable.lw_bottle_empty_5
    }
}

/** Width / height of each bottle shape (used until its sprite is decoded). */
private fun shelfShapeAspect(shape: Int): Float = when (shape) {
    1 -> 0.26f
    2 -> 0.64f
    3 -> 0.48f
    4 -> 0.47f
    else -> 0.44f
}

/** Where the twine sits on each shape's neck (fraction of the bottle's height): the tag hangs from here. */
private fun shelfNeckFor(shape: Int): Float = when (shape) {
    1 -> 0.19f
    2 -> 0.24f
    3 -> 0.36f
    4 -> 0.21f
    else -> 0.235f
}

/** The tag's handwriting-like label type (real text, never below 14 sp). */
private fun shelfTagStyle(fontSp: Float): TextStyle = TextStyle(
    color = ShelfInk,
    fontFamily = FontFamily.Serif,
    fontStyle = FontStyle.Italic,
    fontWeight = FontWeight.Medium,
    fontSize = fontSp.sp,
    lineHeight = (fontSp * 1.22f).sp,
    textAlign = TextAlign.Center
)

private val ShelfTitleStyle = TextStyle(
    fontFamily = FontFamily.Serif,
    fontWeight = FontWeight.SemiBold,
    fontSize = 20.sp,
    lineHeight = 25.sp,
    textAlign = TextAlign.Center
)

private val ShelfNoteStyle = TextStyle(
    fontFamily = FontFamily.Serif,
    fontStyle = FontStyle.Italic,
    fontSize = 14.sp,
    lineHeight = 19.sp,
    textAlign = TextAlign.Center
)

/** Every size in one bay, in pixels (made once per width, font scale and group). */
private class ShelfGeom(
    val width: Float,
    val rows: List<List<PharmacyFeeling>>,
    val slot: Float,
    val hb: Float,
    val head: Float,
    /** Pixels per backdrop pixel, and the backdrop pixels cropped from each side. */
    val s: Float,
    val cropX: Float,
    val firstH: Float,
    val otherH: Float,
    val otherTop: Float,
    val tagU: Float,
    val tagInsetX: Float,
    val tagFontSp: Float,
    val tagTextW: Map<String, Float>,
    val titlePad: Float,
    val titleMaxW: Float,
    val noteMaxW: Float,
)

// Tag label widths (one line, longest word) by label, size and density: measured once per process, so bays that
// come back into composition don't measure every word again. Composition runs on the main thread only.
private val shelfTagMeasureMemo = HashMap<String, FloatArray>()

/** [label]'s width on one line and its longest word's width, in pixels, at [fontSp] (memoized). */
private fun shelfTagMeasure(measurer: TextMeasurer, d: Density, label: String, fontSp: Float): FloatArray {
    val memoKey = label + "|" + fontSp + "|" + d.density + "|" + d.fontScale
    return shelfTagMeasureMemo.getOrPut(memoKey) {
        val style = shelfTagStyle(fontSp)
        val fullW = measurer.measure(text = label, style = style, maxLines = 1, softWrap = false).size.width.toFloat()
        var longestW = 0f
        for (word in label.split(' ')) {
            if (word.isBlank()) continue
            val ww = measurer.measure(text = word, style = style, maxLines = 1, softWrap = false).size.width.toFloat()
            if (ww > longestW) longestW = ww
        }
        floatArrayOf(fullW, longestW)
    }
}

/** Recent bay layouts (see [ApothecaryShelf]); main-thread only. */
private object ShelfGeomCache {
    private val map = LinkedHashMap<String, ShelfGeom>(16, 0.75f, true)

    fun get(key: String): ShelfGeom? = map[key]

    fun put(key: String, geom: ShelfGeom) {
        map[key] = geom
        while (map.size > 16) {
            val eldest = map.keys.iterator().next()
            map.remove(eldest)
        }
    }
}

private fun shelfGeom(
    width: Float,
    d: Density,
    measurer: TextMeasurer,
    group: PharmacyGroup,
    feelings: List<PharmacyFeeling>,
    compact: Boolean = false,
): ShelfGeom {
    val dpx = d.density
    // v3.4.0: a phone held sideways has little height: smaller bottles keep a whole bay on screen.
    val maxBottle = if (compact) 118f else 180f
    val n = feelings.size.coerceAtLeast(1)
    val pad = max(12f * dpx, width * 0.06f)
    // Three to five bottles a row; fewer (down to two) when a large system font would make a tag's longest word
    // wider than its slot (neighbouring tags would overlap and hide each other's names).
    var fit = ((width / dpx - 24f) / 104f).toInt().coerceIn(3, 5)
    var slot = 0f
    var hb = 0f
    var u = 0f
    var insetX = 0f
    var fontSp = 14f
    while (true) {
        slot = (width - 2f * pad) / fit
        // Bottle height: the slender shapes fill it, wide ones (the round flask) are scaled down to fit the slot.
        hb = min((slot - 6f * dpx) / 0.5f, maxBottle * dpx).coerceAtLeast(60f * dpx)
        u = min(hb, 150f * dpx) * 0.003f
        insetX = 10f * u + 4f * dpx
        fontSp = if (slot >= 120f * dpx) 15f else 14f
        if (fit <= 2) break
        var longestWord = 0f
        for (f in feelings) longestWord = max(longestWord, shelfTagMeasure(measurer, d, f.label, fontSp)[1])
        if (longestWord + 2f * dpx + 2f * insetX <= slot + 4f * dpx) break
        fit -= 1
    }
    val rowCount = ceil(n / fit.toFloat()).toInt().coerceAtLeast(1)
    val perRow = ceil(n / rowCount.toFloat()).toInt().coerceAtLeast(1)
    val head = 34f * dpx

    // The header (title card + description) is measured with the same styles the Text uses.
    // The plaque's ends (screws, cut corners) scale with its height: with a large font and a title on several lines
    // the side padding grows with them, so the words never run over the screws.
    var titlePad = 38f * dpx
    var titleMaxW = (width - 2f * pad - 2f * titlePad).coerceAtLeast(80f * dpx)
    var titleH = measurer.measure(
        text = group.title,
        style = ShelfTitleStyle,
        constraints = Constraints(maxWidth = titleMaxW.toInt())
    ).size.height.toFloat()
    for (pass in 0 until 2) {
        val needPad = (titleH + 26f * dpx) * (72f / 186f)
        if (needPad <= titlePad + 0.5f) break
        titlePad = needPad
        titleMaxW = (width - 2f * pad - 2f * titlePad).coerceAtLeast(80f * dpx)
        titleH = measurer.measure(
            text = group.title,
            style = ShelfTitleStyle,
            constraints = Constraints(maxWidth = titleMaxW.toInt())
        ).size.height.toFloat()
    }
    val noteMaxW = (width - 2f * pad - 2f * 14f * dpx).coerceAtLeast(80f * dpx)
    val noteH = if (group.description.isBlank()) {
        0f
    } else {
        measurer.measure(
            text = group.description,
            style = ShelfNoteStyle,
            constraints = Constraints(maxWidth = noteMaxW.toInt())
        ).size.height.toFloat() + 10f * dpx + 8f * dpx
    }
    val headerH = 14f * dpx + titleH + 26f * dpx + noteH + 6f * dpx

    val s = max(width / SHELF_SRC_W, (headerH + hb + head) / SHELF_STAND)
    val cropX = ((SHELF_SRC_W - width / s) / 2f).coerceAtLeast(0f)
    val otherTop = (SHELF_STAND - (hb + head) / s).coerceAtLeast(0f)

    // Tags: sized so the name fits at 14 sp+ in up to three balanced lines, never breaking inside a word.
    val maxText = slot + 4f * dpx - 2f * insetX
    val minText = (TAG_SRC_W * u - 2f * insetX).coerceAtLeast(30f * dpx)
    val widths = HashMap<String, Float>()
    for (f in feelings) {
        val memo = shelfTagMeasure(measurer, d, f.label, fontSp)
        val full = memo[0]
        val longest = memo[1]
        val limit = max(maxText, longest)
        val w = if (full <= limit) {
            full
        } else {
            val lines = ceil(full / limit)
            max(longest, min(limit, full / lines * 1.12f))
        }
        widths[f.key] = max(ceil(w) + 2f * dpx, minText)
    }
    return ShelfGeom(
        width = width,
        rows = feelings.chunked(perRow),
        slot = slot,
        hb = hb,
        head = head,
        s = s,
        cropX = cropX,
        firstH = SHELF_SRC_H * s,
        otherH = (SHELF_SRC_H - otherTop) * s,
        otherTop = otherTop,
        tagU = u,
        tagInsetX = insetX,
        tagFontSp = fontSp,
        tagTextW = widths,
        titlePad = titlePad,
        titleMaxW = titleMaxW,
        noteMaxW = noteMaxW
    )
}

/**
 * One feeling group as a painted shelf bay: the title card / plaque and description, then rows of bottles standing
 * on the plank. [highlighted] gives the bay a brass edge (used when the reader picks this group from "Which shelf
 * feels closest?"). [night] follows the room's lighting (cross-fades when it changes).
 */
@Composable
internal fun ApothecaryShelf(
    group: PharmacyGroup,
    byKey: Map<String, PharmacyFeeling>,
    counts: Map<String, Int>,
    highlighted: Boolean,
    calmMotion: Boolean,
    onFeeling: (PharmacyFeeling, Rect?) -> Unit,
    modifier: Modifier = Modifier,
    night: Boolean = LocalRoomEffects.current.night,
    compact: Boolean = false,
) {
    val feelingsHere: List<PharmacyFeeling> = remember(group, byKey) { group.keys.mapNotNull { byKey[it] } }
    if (feelingsHere.isEmpty()) return
    val shape = RoundedCornerShape(20.dp)
    val dayArt = rememberPharmSprite(R.drawable.lw_shelf_day, enabled = !night)
    val nightArt = rememberPharmSprite(R.drawable.lw_shelf_night, enabled = night)
    val cardArt = rememberPharmSprite(R.drawable.lw_card, enabled = !night)
    val plaqueArt = rememberPharmSprite(R.drawable.lw_plaque, enabled = night)
    val tagArt = rememberPharmSprite(R.drawable.lw_tag)
    val starArt = rememberPharmSprite(R.drawable.lw_star_3, enabled = !calmMotion)

    // 0 = day (sunlit window), 1 = night (walnut cabinet); fades once the new backdrop is decoded.
    val target = if (night) 1f else 0f
    val mix = remember { Animatable(target) }
    val ready = if (night) nightArt != null else dayArt != null
    LaunchedEffect(target, ready) {
        if (!ready) return@LaunchedEffect
        if (calmMotion) mix.snapTo(target) else mix.animateTo(target, tween(durationMillis = 900, easing = FastOutSlowInEasing))
    }
    val mixValue: () -> Float = remember(mix) { { mix.value } }

    BoxWithConstraints(modifier) {
        val localDensity = LocalDensity.current
        val measurer = rememberTextMeasurer()
        val widthPx = if (constraints.hasBoundedWidth) constraints.maxWidth.toFloat() else with(localDensity) { 360.dp.toPx() }
        // v3.4.0: the home is a lazy list, so a bay is composed again whenever it scrolls back into view: its layout
        // (many text measurements) is kept in a small cache instead of being measured again mid-fling.
        val geom = remember(widthPx, localDensity, feelingsHere, group.title, group.description, compact) {
            val cacheKey = group.id + "|" + widthPx + "|" + localDensity.density + "|" + localDensity.fontScale + "|" +
                compact + "|" + System.identityHashCode(feelingsHere) + "|" + group.title + "|" + group.description
            ShelfGeomCache.get(cacheKey) ?: shelfGeom(widthPx, localDensity, measurer, group, feelingsHere, compact).also {
                ShelfGeomCache.put(cacheKey, it)
            }
        }
        Column(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .border(1.dp, ShelfBrass.copy(alpha = if (highlighted) 0.9f else 0.3f), shape)
        ) {
            for ((r, row) in geom.rows.withIndex()) {
                key(group.id + ":" + r) {
                    ShelfRowCell(
                        geom = geom,
                        first = r == 0,
                        group = group,
                        row = row,
                        counts = counts,
                        night = night,
                        calmMotion = calmMotion,
                        mix = mixValue,
                        dayArt = dayArt,
                        nightArt = nightArt,
                        cardArt = cardArt,
                        plaqueArt = plaqueArt,
                        tagArt = tagArt,
                        starArt = starArt,
                        onFeeling = onFeeling
                    )
                }
            }
        }
    }
}

/** One plank row of a bay: the backdrop (whole for the first row, its lower part for the next), bottles on top. */
@Composable
private fun ShelfRowCell(
    geom: ShelfGeom,
    first: Boolean,
    group: PharmacyGroup,
    row: List<PharmacyFeeling>,
    counts: Map<String, Int>,
    night: Boolean,
    calmMotion: Boolean,
    mix: () -> Float,
    dayArt: ImageBitmap?,
    nightArt: ImageBitmap?,
    cardArt: ImageBitmap?,
    plaqueArt: ImageBitmap?,
    tagArt: ImageBitmap?,
    starArt: ImageBitmap?,
    onFeeling: (PharmacyFeeling, Rect?) -> Unit,
) {
    val localDensity = LocalDensity.current
    val cellH = if (first) geom.firstH else geom.otherH
    val srcTop = if (first) 0f else geom.otherTop
    val standY = (SHELF_STAND - srcTop) * geom.s
    val cellHDp = with(localDensity) { cellH.toDp() }
    val slotDp = with(localDensity) { geom.slot.toDp() }
    Box(
        Modifier
            .fillMaxWidth()
            .height(cellHDp)
            .drawWithCache {
                val w = size.width
                val h = size.height
                val srcX = geom.cropX.roundToInt()
                val srcY = srcTop.roundToInt()
                val srcW = (SHELF_SRC_W - 2f * geom.cropX).roundToInt().coerceIn(1, SHELF_SRC_W.toInt() - srcX)
                val srcH = (h / geom.s).roundToInt().coerceIn(1, SHELF_SRC_H.toInt() - srcY)
                val srcOffset = IntOffset(srcX, srcY)
                val srcSize = IntSize(srcW, srcH)
                val dstSize = IntSize(w.roundToInt(), h.roundToInt())
                // A soft fall-off at the cell's top for the rows below the first (where the previous plank ends).
                val topShade = Brush.verticalGradient(
                    listOf(Color(0x40000000), Color(0x00000000)),
                    startY = 0f,
                    endY = 18.dp.toPx()
                )
                onDrawBehind { // kt_check:ignore (CacheDrawScope member)
                    val m = mix()
                    drawRect(lerp(ShelfDayBase, ShelfNightBase, m))
                    if (dayArt != null && m < 0.999f) {
                        drawImage(
                            image = dayArt,
                            srcOffset = srcOffset,
                            srcSize = srcSize,
                            dstOffset = IntOffset.Zero,
                            dstSize = dstSize,
                            filterQuality = FilterQuality.Medium
                        )
                    }
                    if (nightArt != null && m > 0.001f) {
                        drawImage(
                            image = nightArt,
                            srcOffset = srcOffset,
                            srcSize = srcSize,
                            dstOffset = IntOffset.Zero,
                            dstSize = dstSize,
                            alpha = if (dayArt == null) 1f else m.coerceIn(0f, 1f),
                            filterQuality = FilterQuality.Medium
                        )
                    }
                    if (!first) drawRect(brush = topShade)
                }
            }
    ) {
        val startX = (geom.width - geom.slot * row.size) / 2f
        for ((i, f) in row.withIndex()) {
            key(f.key) {
                val index = group.keys.indexOf(f.key).coerceAtLeast(0)
                ShelfBottle(
                    feeling = f,
                    groupId = group.id,
                    shapeNo = (index % 5) + 1,
                    index = index,
                    readCount = counts[f.key] ?: 0,
                    calmMotion = calmMotion,
                    geom = geom,
                    standY = standY,
                    cellH = cellH,
                    mix = mix,
                    tagArt = tagArt,
                    starArt = starArt,
                    onOpen = { rect -> onFeeling(f, rect) },
                    modifier = Modifier
                        .offset { IntOffset((startX + i * geom.slot).roundToInt(), 0) }
                        .width(slotDp)
                        .height(cellHDp)
                )
            }
        }
        if (first) {
            ShelfHeader(
                group = group,
                geom = geom,
                night = night,
                mix = mix,
                cardArt = cardArt,
                plaqueArt = plaqueArt,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 14.dp)
            )
        }
    }
}

/** The group's title on a pinned parchment card (day) or a brass plaque (night), and its description on a scrim. */
@Composable
private fun ShelfHeader(
    group: PharmacyGroup,
    geom: ShelfGeom,
    night: Boolean,
    mix: () -> Float,
    cardArt: ImageBitmap?,
    plaqueArt: ImageBitmap?,
    modifier: Modifier = Modifier,
) {
    val localDensity = LocalDensity.current
    val titleMaxDp = with(localDensity) { geom.titleMaxW.toDp() }
    val titlePadDp = with(localDensity) { geom.titlePad.toDp() }
    val noteMaxDp = with(localDensity) { geom.noteMaxW.toDp() } + 24.dp
    val noteBg by animateColorAsState(
        targetValue = if (night) ShelfNightScrim else ShelfDayScrim,
        animationSpec = tween(durationMillis = 900),
        label = "shelfNoteScrim"
    )
    val noteInk by animateColorAsState(
        targetValue = if (night) ShelfNightNote else ShelfDayNote,
        animationSpec = tween(durationMillis = 900),
        label = "shelfNoteInk"
    )
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .drawWithCache {
                    val w = size.width
                    val h = size.height
                    val c = 18.dp.toPx()
                    val card = pharmSlices(
                        intArrayOf(0, 62, 320, 382),
                        intArrayOf(0, 62, 238, 300),
                        pharmEdges(c, (w - 2f * c).coerceAtLeast(1f), c),
                        pharmEdges(c, (h - 2f * c).coerceAtLeast(1f), c)
                    )
                    val up = h / 186f
                    val plaque = pharmSlices(
                        intArrayOf(0, 112, 487, 599),
                        intArrayOf(0, 186),
                        pharmEdges(112f * up, (w - 224f * up).coerceAtLeast(1f), 112f * up),
                        floatArrayOf(0f, h)
                    )
                    onDrawBehind { // kt_check:ignore (CacheDrawScope member)
                        val m = mix().coerceIn(0f, 1f)
                        if (cardArt != null) drawPharmSlices(cardArt, card, 1f - m)
                        if (plaqueArt != null) drawPharmSlices(plaqueArt, plaque, m)
                    }
                }
                .padding(horizontal = titlePadDp, vertical = 13.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = group.title,
                style = ShelfTitleStyle,
                color = if (night) ShelfEngraved else ShelfInk,
                modifier = Modifier.widthIn(max = titleMaxDp)
            )
        }
        if (group.description.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = group.description,
                style = ShelfNoteStyle,
                color = noteInk,
                modifier = Modifier
                    .widthIn(max = noteMaxDp)
                    .drawBehind {
                        drawRoundRect(noteBg, cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx()))
                    }
                    .padding(horizontal = 12.dp, vertical = 5.dp)
            )
        }
    }
}

/**
 * One painted bottle in its slot (the slot is [ShelfGeom.slot] wide and the row cell tall): a contact shadow and a
 * faint glow of its colour on the wood, the bottle standing at [standY], and its tag. The tap lifts it, twinkles
 * a star at the neck and blooms a tinted glow, then calls [onOpen] with the bottle's on-screen bounds.
 */
@Composable
private fun ShelfBottle(
    feeling: PharmacyFeeling,
    groupId: String,
    shapeNo: Int,
    index: Int,
    readCount: Int,
    calmMotion: Boolean,
    geom: ShelfGeom,
    standY: Float,
    cellH: Float,
    mix: () -> Float,
    tagArt: ImageBitmap?,
    starArt: ImageBitmap?,
    onOpen: (Rect?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val localDensity = LocalDensity.current
    val sprite = rememberPharmSprite(shelfBottleRes(groupId, shapeNo))
    val aspect = if (sprite != null && sprite.height > 0) sprite.width.toFloat() / sprite.height.toFloat() else shelfShapeAspect(shapeNo)
    val hb = min(geom.hb, (geom.slot - with(localDensity) { 4.dp.toPx() }) / aspect)
    val bw = hb * aspect
    val bottleTop = standY - hb * (1f - BOTTLE_BASE_GAP)
    val bottleLeft = (geom.slot - bw) / 2f
    val bwDp = with(localDensity) { bw.toDp() }
    val hbDp = with(localDensity) { hb.toDp() }
    val starPx = with(localDensity) { 24.dp.toPx() }
    val starDp = 24.dp
    val lift = with(localDensity) { 10.dp.toPx() }
    val pivotY = if (cellH > 0f) (standY / cellH).coerceIn(0f, 1f) else 1f
    val glow = remember(groupId) { shelfGlowFor(groupId) }
    val tiltDir = if (index % 2 == 0) -1f else 1f
    val tagTilt = remember(feeling.key) {
        val rnd = java.util.Random(feeling.key.hashCode().toLong() * 7919L + 13L)
        (2f + 2f * rnd.nextFloat()) * (if (index % 2 == 0) 1f else -1f)
    }
    val tagTop = bottleTop + hb * shelfNeckFor(shapeNo) - 4f * geom.tagU * TAG_LOOP_SCALE
    val tagTextW = geom.tagTextW[feeling.key] ?: (geom.slot - 2f * geom.tagInsetX)
    // v3.2.1: never announce how often a feeling was opened.
    val stateText = if (readCount <= 0) "New" else ""
    val hitTop = (bottleTop - lift - with(localDensity) { 6.dp.toPx() }).coerceIn(0f, (cellH - 1f).coerceAtLeast(0f))
    val hitHDp = with(localDensity) { (cellH - hitTop).coerceAtLeast(1f).toDp() }

    val scope = rememberCoroutineScope()
    val pop = remember { Animatable(0f) }
    val spark = remember { Animatable(0f) }
    val bloom = remember { Animatable(0f) }
    val shown = remember { Animatable(if (sprite != null || calmMotion) 1f else 0f) }
    LaunchedEffect(sprite != null) {
        if (sprite != null && shown.value < 1f) shown.animateTo(1f, tween(durationMillis = 360))
    }
    val busy = remember { booleanArrayOf(false) }
    val coords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val toScreen = rememberScreenRectOf()

    fun tap() {
        if (busy[0]) return
        val rect = toScreen(coords[0])
        if (calmMotion) {
            onOpen(rect)
            return
        }
        busy[0] = true
        scope.launch {
            launch { pop.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow)) }
            launch {
                spark.snapTo(0f)
                spark.animateTo(1f, tween(durationMillis = 620, easing = LinearOutSlowInEasing))
            }
            launch { bloom.animateTo(1f, tween(durationMillis = 260, easing = FastOutSlowInEasing)) }
            delay(240L)
            onOpen(rect)
            delay(620L)
            launch { bloom.animateTo(0f, tween(durationMillis = 520)) }
            pop.animateTo(0f, tween(durationMillis = 420, easing = FastOutSlowInEasing))
            spark.snapTo(0f)
            busy[0] = false
        }
    }

    Box(
        modifier
            .drawWithCache {
                val cx = size.width / 2f
                val foot = Offset(cx, standY)
                val glowR = geom.slot * 0.62f
                val shadowR = bw * 0.56f
                val glowBrush = Brush.radialGradient(
                    listOf(glow.copy(alpha = 0.55f), glow.copy(alpha = 0f)),
                    center = foot,
                    radius = glowR
                )
                val shadowBrush = Brush.radialGradient(
                    listOf(Color(0x99000000), Color(0x00000000)),
                    center = foot,
                    radius = shadowR
                )
                val bloomCenter = Offset(cx, bottleTop + hb * 0.58f)
                val bloomR = hb * 0.78f
                val bloomBrush = Brush.radialGradient(
                    listOf(glow.copy(alpha = 0.62f), glow.copy(alpha = 0f)),
                    center = bloomCenter,
                    radius = bloomR
                )
                onDrawBehind { // kt_check:ignore (CacheDrawScope member)
                    val m = mix().coerceIn(0f, 1f)
                    val p = pop.value
                    val a = shown.value
                    scale(scaleX = 1f, scaleY = 0.26f, pivot = foot) {
                        drawCircle(glowBrush, radius = glowR, center = foot, alpha = (0.3f + 0.3f * m) * a)
                    }
                    scale(scaleX = 1f, scaleY = 0.14f, pivot = foot) {
                        drawCircle(shadowBrush, radius = shadowR, center = foot, alpha = (1f - 0.55f * p) * a)
                    }
                    val b = bloom.value
                    if (b > 0.003f) drawCircle(bloomBrush, radius = bloomR, center = bloomCenter, alpha = b)
                }
            }
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val p = pop.value
                    val sc = 1f + 0.035f * p
                    translationY = -lift * p
                    rotationZ = tiltDir * 2.2f * p
                    scaleX = sc
                    scaleY = sc
                    transformOrigin = TransformOrigin(0.5f, pivotY)
                    alpha = shown.value
                }
        ) {
            Spacer(
                Modifier
                    .offset { IntOffset(bottleLeft.roundToInt(), bottleTop.roundToInt()) }
                    .size(width = bwDp, height = hbDp)
                    .onPlaced { coords[0] = it }
                    .drawBehind {
                        if (sprite != null) {
                            drawImage(
                                image = sprite,
                                srcOffset = IntOffset.Zero,
                                srcSize = IntSize(sprite.width, sprite.height),
                                dstOffset = IntOffset.Zero,
                                dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                                filterQuality = FilterQuality.Medium
                            )
                        }
                    }
            )
            if (tagArt != null) {
                ShelfTag(
                    label = feeling.label,
                    geom = geom,
                    textWidth = tagTextW,
                    tilt = tagTilt,
                    tagArt = tagArt,
                    modifier = Modifier.offset { IntOffset(0, tagTop.roundToInt()) }
                )
            }
            if (starArt != null && !calmMotion) {
                Spacer(
                    Modifier
                        .offset {
                            IntOffset(
                                (geom.slot / 2f - starPx / 2f).roundToInt(),
                                (bottleTop + hb * 0.03f - starPx / 2f).roundToInt()
                            )
                        }
                        .size(starDp)
                        .graphicsLayer {
                            val t = spark.value
                            val on = t > 0f && t < 1f
                            alpha = if (on) kotlin.math.sin(t * 3.1415927f) else 0f
                            val sc = 0.45f + 0.85f * t
                            scaleX = sc
                            scaleY = sc
                            rotationZ = 45f * t
                        }
                        .drawBehind {
                            drawImage(
                                image = starArt,
                                srcOffset = IntOffset.Zero,
                                srcSize = IntSize(starArt.width, starArt.height),
                                dstOffset = IntOffset.Zero,
                                dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                                filterQuality = FilterQuality.Medium
                            )
                        }
                )
            }
        }
        // The tap target: the bottle, its tag and the plank below it, never the title card above (first row).
        Spacer(
            Modifier
                .offset { IntOffset(0, hitTop.roundToInt()) }
                .fillMaxWidth()
                .height(hitHDp)
                .semantics {
                    contentDescription = feeling.label
                    if (stateText.isNotEmpty()) stateDescription = stateText
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClickLabel = "Open"
                ) { tap() }
        )
    }
}

/**
 * The parchment luggage tag hanging from a bottle's neck (its twine loop at the top of this box), centred on the
 * slot and tilted a few degrees about the loop. Drawn sliced: loop, eyelet and edges keep their painted
 * proportions, the plain paper stretches to fit [label] at [textWidth] px. The name is real text in dark ink.
 */
@Composable
private fun ShelfTag(
    label: String,
    geom: ShelfGeom,
    textWidth: Float,
    tilt: Float,
    tagArt: ImageBitmap,
    modifier: Modifier = Modifier,
) {
    val localDensity = LocalDensity.current
    val u = geom.tagU
    val loopH = TAG_LOOP_END * u * TAG_LOOP_SCALE
    val shoulderH = (TAG_SHOULDER_END - TAG_LOOP_END) * u
    val bottomH = (TAG_SRC_H - TAG_BODY_END) * u
    val tagW = textWidth + 2f * geom.tagInsetX
    val tagWDp = with(localDensity) { tagW.toDp() }
    val padX = with(localDensity) { geom.tagInsetX.toDp() }
    val padTop = with(localDensity) { (loopH + shoulderH).toDp() } + 1.dp
    val padBottom = with(localDensity) { bottomH.toDp() } + 5.dp
    val style = remember(geom.tagFontSp) { shelfTagStyle(geom.tagFontSp) }
    Box(
        modifier
            .fillMaxWidth()
            .wrapContentWidth(align = Alignment.CenterHorizontally, unbounded = true)
            .width(tagWDp)
            .graphicsLayer {
                rotationZ = tilt
                transformOrigin = TransformOrigin(0.5f, 0f)
            }
            .drawWithCache {
                val w = size.width
                val h = size.height
                val fill = ((w - 55f * u) / 2f).coerceAtLeast(1f)
                val slices = pharmSlices(
                    intArrayOf(0, 10, 55, 90, 133, TAG_SRC_W),
                    intArrayOf(0, TAG_LOOP_END, TAG_SHOULDER_END, TAG_BODY_END, TAG_SRC_H),
                    pharmEdges(10f * u, fill, 35f * u, fill, 10f * u),
                    pharmEdges(loopH, shoulderH, (h - loopH - shoulderH - bottomH).coerceAtLeast(1f), bottomH)
                )
                onDrawBehind { // kt_check:ignore (CacheDrawScope member)
                    drawPharmSlices(tagArt, slices)
                }
            }
            .padding(start = padX, end = padX, top = padTop, bottom = padBottom)
            .clearAndSetSemantics { }
    ) {
        Text(text = label, style = style, modifier = Modifier.fillMaxWidth())
    }
}
