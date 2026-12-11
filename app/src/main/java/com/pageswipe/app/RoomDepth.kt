package com.pageswipe.app

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.tanh

// ---------------------------------------------------------------------------
// v2.8.1 depth for the painted rooms:
//  - RoomScrollState: the page scroll, gathered once through nested scroll, drives a slow parallax of
//    the painting (about 0.15× the scroll, easing out at ±18 dp) and twice that for the near layer.
//  - RoomNearLayer: soft, out-of-focus foreground at the frame edges (leaves, rain on glass, a stone
//    arch, candle bokeh…) moving faster than the painting, so the room reads in layers.
//  - roomPageScrim: the reading page over the room. Only the top bar and bottom bar get a real wash;
//    the middle stays light so the painting shows, and each room gets a small header ornament.
//  - roomTypographyFor: a soft halo behind default body text so it stays crisp over the painting.
// ---------------------------------------------------------------------------

@Stable
class RoomScrollState {
    private val raw = mutableFloatStateOf(0f)

    /** Accumulated vertical scroll in px (≤ 0 once the page has moved down). */
    val value: Float get() = raw.floatValue

    /** Upper bound of the accumulated scroll that still changes the parallax (px). */
    var limitPx: Float = 4000f

    val connection: NestedScrollConnection = object : NestedScrollConnection {
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (consumed.y != 0f) {
                raw.floatValue = (raw.floatValue + consumed.y).coerceIn(-limitPx, 0f)
            }
            return Offset.Zero
        }
    }

    /** Painting offset for this scroll: 0.15× the scroll, easing out towards ±[maxPx]. */
    fun shift(maxPx: Float): Float {
        if (maxPx <= 0f) return 0f
        return maxPx * tanh(raw.floatValue * 0.15f / maxPx)
    }

    /** Glides back to rest (e.g. when another tab opens at its top). */
    suspend fun settleHome() {
        val from = raw.floatValue
        if (from == 0f) return
        animate(initialValue = from, targetValue = 0f, animationSpec = tween(700)) { v, _ -> raw.floatValue = v }
    }
}

// ---------------------------------------------------------------------------
// Reading page over the room
// ---------------------------------------------------------------------------

/**
 * The reading page over a painted room: a real wash only behind the top bar and the bottom bar, a light
 * one in the middle so the painting shows between the cards, and the room's header ornament.
 */
fun Modifier.roomPageScrim(palette: ThemePalette, theme: AppVisualTheme, glass: RoomViewState? = null): Modifier = this.drawWithCache {
    val d = density
    val h = size.height.coerceAtLeast(1f)
    val light = !palette.isDarkTheme
    val topA = if (light) 0.80f else 0.70f
    val midA = if (light) 0.36f else 0.28f
    val botA = if (light) 0.62f else 0.54f
    val topBand = (118f * d / h).coerceIn(0.05f, 0.4f)
    val botBand = (104f * d / h).coerceIn(0.05f, 0.4f)
    val surface = palette.pageSurface
    val brush = if (glass == null) {
        Brush.verticalGradient(
            0f to surface.copy(alpha = topA),
            topBand * 0.55f to surface.copy(alpha = topA * 0.9f),
            topBand to surface.copy(alpha = midA),
            1f - botBand to surface.copy(alpha = midA),
            1f to surface.copy(alpha = botA)
        )
    } else {
        // v2.8.2: the bars keep their wash on top of an even veil whose strength follows the reading glass.
        Brush.verticalGradient(
            0f to surface.copy(alpha = topA),
            topBand * 0.55f to surface.copy(alpha = topA * 0.9f),
            topBand to surface.copy(alpha = 0f),
            1f - botBand to surface.copy(alpha = 0f),
            1f to surface.copy(alpha = botA)
        )
    }
    val header = RoomHeader(theme, palette, d, size.width)
    onDrawBehind { // kt_check:ignore (CacheDrawScope member)
        if (glass != null) drawRect(surface.copy(alpha = RoomGlass.veilAlpha(glass.glass, !light)))
        drawRect(brush)
        drawRoomHeader(header)
    }
}

/** Pre-built geometry of a room's header ornament. */
private class RoomHeader(val theme: AppVisualTheme, val palette: ThemePalette, val d: Float, val w: Float) {
    val path = Path()
    val path2 = Path()
    val hair = Stroke(width = 0.9f * d)
    val dash: PathEffect = PathEffect.dashPathEffect(floatArrayOf(4.5f * d, 3.5f * d), 0f)

    init {
        if (theme == AppVisualTheme.CASTLE_LIBRARY) {
            run {
                // Stone spandrels above a shallow pointed arch.
                val drop = 30f * d
                path.moveTo(0f, 0f)
                path.lineTo(0f, drop)
                path.cubicTo(0f, drop * 0.45f, w * 0.30f, drop * 0.12f, w / 2f, 0f)
                path.close()
                path.moveTo(w, 0f)
                path.lineTo(w, drop)
                path.cubicTo(w, drop * 0.45f, w * 0.70f, drop * 0.12f, w / 2f, 0f)
                path.close()
                path2.moveTo(0f, drop)
                path2.cubicTo(0f, drop * 0.45f, w * 0.30f, drop * 0.12f, w / 2f, 0f)
                path2.cubicTo(w * 0.70f, drop * 0.12f, w, drop * 0.45f, w, drop)
            }
        }
    }
}

private fun DrawScope.drawRoomHeader(hd: RoomHeader) {
    val d = hd.d
    val w = size.width
    val p = hd.palette
    val gold = p.accentGold
    when (hd.theme) {
        AppVisualTheme.PARIS_BOOKSHOP -> {
            // A thin black-and-cream striped awning across the top, with a scalloped edge.
            val stripe = 9f * d
            val band = 6f * d
            val dark = Color(0xFF1C1C1A).copy(alpha = 0.82f)
            val cream = Color(0xFFF2EBDA).copy(alpha = 0.82f)
            var x = 0f
            var k = 0
            while (x < w) {
                val c = if (k % 2 == 0) dark else cream
                drawRect(c, topLeft = Offset(x, 0f), size = Size(stripe, band))
                drawArc(c, startAngle = 0f, sweepAngle = 180f, useCenter = true, topLeft = Offset(x, band - stripe / 2f), size = Size(stripe, stripe))
                x += stripe
                k++
            }
            drawLine(gold.copy(alpha = 0.45f), Offset(0f, band + stripe / 2f + 1.5f * d), Offset(w, band + stripe / 2f + 1.5f * d), strokeWidth = 0.6f * d)
        }
        AppVisualTheme.CASTLE_LIBRARY -> {
            drawPath(hd.path, Color(0xFF2A2426).copy(alpha = 0.55f))
            drawPath(hd.path2, gold.copy(alpha = 0.55f), style = hd.hair)
            // Candle-gold keystone.
            drawCircle(gold.copy(alpha = 0.7f), radius = 1.8f * d, center = Offset(w / 2f, 3f * d))
            drawLine(gold.copy(alpha = 0.35f), Offset(w * 0.40f, 6.5f * d), Offset(w * 0.60f, 6.5f * d), strokeWidth = 0.6f * d)
        }
        AppVisualTheme.MONSOON_HAVELI -> {
            drawJaliFan(5f * d, 5f * d, 1f, 1f, gold.copy(alpha = 0.40f), d, hd.hair)
            drawJaliFan(w - 5f * d, 5f * d, -1f, 1f, gold.copy(alpha = 0.40f), d, hd.hair)
        }
        AppVisualTheme.ART_DECO_SALON -> {
            val inset = 16f * d
            drawLine(gold.copy(alpha = 0.55f), Offset(inset, 5f * d), Offset(w - inset, 5f * d), strokeWidth = 0.8f * d)
            drawLine(gold.copy(alpha = 0.35f), Offset(inset, 8f * d), Offset(w - inset, 8f * d), strokeWidth = 0.6f * d)
            // Stepped ziggurat at the centre.
            val cx = w / 2f
            for (step in 0 until 3) {
                val half = (18f - step * 6f) * d
                val y = 5f * d - step * 1.6f * d
                drawLine(gold.copy(alpha = 0.6f), Offset(cx - half, y), Offset(cx + half, y), strokeWidth = 0.9f * d)
            }
        }
        AppVisualTheme.GRAND_LIBRARY,
        AppVisualTheme.NIGHT_TRAIN -> {
            // A brass rail with rivets.
            drawRect(
                Brush.verticalGradient(listOf(p.goldButtonStart.copy(alpha = 0.55f), p.goldButtonEnd.copy(alpha = 0.40f)), startY = 2f * d, endY = 5f * d),
                topLeft = Offset(14f * d, 2f * d),
                size = Size((w - 28f * d).coerceAtLeast(0f), 3f * d)
            )
            var x = 22f * d
            while (x < w - 20f * d) {
                drawCircle(p.goldButtonEnd.copy(alpha = 0.6f), radius = 1.2f * d, center = Offset(x, 3.5f * d))
                x += 44f * d
            }
        }
        AppVisualTheme.SCRIPTORIUM -> {
            drawLine(p.storyAccent.copy(alpha = 0.55f), Offset(16f * d, 4f * d), Offset(w - 16f * d, 4f * d), strokeWidth = 1.2f * d)
            drawLine(gold.copy(alpha = 0.40f), Offset(16f * d, 7f * d), Offset(w - 16f * d, 7f * d), strokeWidth = 0.6f * d)
            drawCircle(p.storyAccent.copy(alpha = 0.7f), radius = 2f * d, center = Offset(w / 2f, 5.5f * d))
        }
        AppVisualTheme.VINTAGE_STUDY -> {
            drawLine(gold.copy(alpha = 0.40f), Offset(16f * d, 5f * d), Offset(w - 16f * d, 5f * d), strokeWidth = 1f * d, cap = StrokeCap.Round, pathEffect = hd.dash)
        }
        AppVisualTheme.BOTANICAL -> {
            drawSprig(8f * d, 6f * d, 1f, p, d)
            drawSprig(w - 8f * d, 6f * d, -1f, p, d)
        }
        AppVisualTheme.ENCHANTED_ARCHIVE -> {
            // A faint arc of star-dust along the top.
            for (i in 0 until 15) {
                val u = i / 14f
                val x = w * (0.12f + 0.76f * u)
                val y = (3f + 6f * 4f * u * (1f - u)) * d
                val a = 0.18f + 0.22f * ((i * 7) % 5) / 4f
                drawCircle(p.accentHighlight.copy(alpha = a), radius = (0.6f + 0.15f * (i % 3)) * d, center = Offset(x, y))
            }
        }
        AppVisualTheme.MOUNTAIN_CABIN -> {
            // A soft line of snow along the eaves, with an ember-coloured stitch beneath.
            val snow = Color.White.copy(alpha = if (p.isDarkTheme) 0.20f else 0.55f)
            var x = 10f * d
            var k = 0
            while (x < w - 10f * d) {
                val r = (3.2f + (k % 3) * 0.9f) * d
                drawCircle(snow, radius = r, center = Offset(x, 1.5f * d))
                x += 7f * d
                k++
            }
            drawLine(gold.copy(alpha = 0.40f), Offset(16f * d, 7.5f * d), Offset(w - 16f * d, 7.5f * d), strokeWidth = 0.9f * d, cap = StrokeCap.Round, pathEffect = hd.dash)
        }
        AppVisualTheme.SEASIDE_PORCH -> {
            // A scalloped white valance edged in sea blue.
            val scallop = 12f * d
            val white = Color.White.copy(alpha = if (p.isDarkTheme) 0.16f else 0.70f)
            drawRect(white, topLeft = Offset(0f, 0f), size = Size(w, 3f * d))
            var x = 0f
            while (x < w) {
                drawArc(white, startAngle = 0f, sweepAngle = 180f, useCenter = true, topLeft = Offset(x, 3f * d - scallop / 2f), size = Size(scallop, scallop))
                drawArc(gold.copy(alpha = 0.40f), startAngle = 0f, sweepAngle = 180f, useCenter = false, topLeft = Offset(x, 3f * d - scallop / 2f), size = Size(scallop, scallop), style = hd.hair)
                x += scallop
            }
        }
        AppVisualTheme.KYOTO_TEA_ROOM -> {
            // Two fine sumi lines and a small moss-green seal at the centre.
            val inkLine = p.primaryText.copy(alpha = 0.30f)
            drawLine(inkLine, Offset(20f * d, 4f * d), Offset(w - 20f * d, 4f * d), strokeWidth = 0.7f * d)
            drawLine(inkLine, Offset(20f * d, 6.5f * d), Offset(w - 20f * d, 6.5f * d), strokeWidth = 0.5f * d)
            drawRect(gold.copy(alpha = 0.55f), topLeft = Offset(w / 2f - 3f * d, 2.2f * d), size = Size(6f * d, 6f * d))
        }
        AppVisualTheme.ANSH_STUDY -> {
            // A gold ink rule with a pen-nib diamond at its centre.
            drawLine(gold.copy(alpha = 0.50f), Offset(18f * d, 5f * d), Offset(w / 2f - 8f * d, 5f * d), strokeWidth = 0.8f * d)
            drawLine(gold.copy(alpha = 0.50f), Offset(w / 2f + 8f * d, 5f * d), Offset(w - 18f * d, 5f * d), strokeWidth = 0.8f * d)
            val cx = w / 2f
            val r = 3.4f * d
            drawLine(gold.copy(alpha = 0.7f), Offset(cx - r, 5f * d), Offset(cx, 5f * d - r), strokeWidth = 0.9f * d)
            drawLine(gold.copy(alpha = 0.7f), Offset(cx, 5f * d - r), Offset(cx + r, 5f * d), strokeWidth = 0.9f * d)
            drawLine(gold.copy(alpha = 0.7f), Offset(cx + r, 5f * d), Offset(cx, 5f * d + r), strokeWidth = 0.9f * d)
            drawLine(gold.copy(alpha = 0.7f), Offset(cx, 5f * d + r), Offset(cx - r, 5f * d), strokeWidth = 0.9f * d)
        }
        AppVisualTheme.CLEAN_MODERN,
        AppVisualTheme.MIDNIGHT,
        AppVisualTheme.AMOLED_STARS -> Unit
    }
}

/** A fan of small lattice diamonds in a corner (sx/sy = ±1 for the direction). */
internal fun DrawScope.drawJaliFan(x0: Float, y0: Float, sx: Float, sy: Float, color: Color, d: Float, stroke: Stroke) {
    val cell = 4.2f * d
    for (i in 0 until 4) {
        for (j in 0 until 4 - i) {
            val cx = x0 + sx * (i + 0.5f) * cell
            val cy = y0 + sy * (j + 0.5f) * cell
            val r = cell * 0.48f
            drawLine(color, Offset(cx - r, cy), Offset(cx, cy - r), strokeWidth = stroke.width)
            drawLine(color, Offset(cx, cy - r), Offset(cx + r, cy), strokeWidth = stroke.width)
            drawLine(color, Offset(cx + r, cy), Offset(cx, cy + r), strokeWidth = stroke.width)
            drawLine(color, Offset(cx, cy + r), Offset(cx - r, cy), strokeWidth = stroke.width)
        }
    }
}

/** A small pressed sprig of three leaves (dir = ±1). */
internal fun DrawScope.drawSprig(x: Float, y: Float, dir: Float, p: ThemePalette, d: Float) {
    val leaf = lerp(p.positiveGreen, p.accentGold, 0.3f).copy(alpha = 0.34f)
    drawLine(leaf, Offset(x, y), Offset(x + dir * 16f * d, y + 10f * d), strokeWidth = 0.8f * d, cap = StrokeCap.Round)
    for (k in 0 until 3) {
        val lx = x + dir * (4f + 5f * k) * d
        val ly = y + (2.5f + 3.1f * k) * d
        rotate(degrees = dir * (40f - k * 12f), pivot = Offset(lx, ly)) {
            drawOval(leaf, topLeft = Offset(lx - 1.6f * d, ly - 4f * d), size = Size(3.2f * d, 6f * d))
        }
    }
}

// ---------------------------------------------------------------------------
// Text halo
// ---------------------------------------------------------------------------

/** Material typography for the painted rooms (plain since v2.8.2: no text halo). */
fun roomTypographyFor(palette: ThemePalette, isRoom: Boolean): Typography {
    val base = Typography()
    // v2.8.2: the v2.8.1 halo is gone. It showed as a grey shadow behind text inside book pages and cards;
    // the frosted Glass layer now keeps text readable over the painting instead.
    if (!isRoom) return base
    return base
}

// ---------------------------------------------------------------------------
// Near layer: out-of-focus foreground at the frame edges
// ---------------------------------------------------------------------------

private class NearCache(val w: Float, val h: Float, val dp: Float) {
    val leaf = Path().apply {
        moveTo(0f, 0f)
        cubicTo(0.5f, -0.3f, 0.6f, -0.8f, 0f, -1f)
        cubicTo(-0.6f, -0.8f, -0.5f, -0.3f, 0f, 0f)
        close()
    }
    val arch = Path()
    val work = Path()
    val soft = Brush.radialGradient(
        0f to Color.White.copy(alpha = 0.9f),
        0.45f to Color.White.copy(alpha = 0.45f),
        1f to Color.Transparent,
        center = Offset.Zero,
        radius = 1f
    )
    val warm = Brush.radialGradient(
        0f to Color(0xFFFFD58A).copy(alpha = 0.85f),
        0.5f to Color(0xFFFFB45A).copy(alpha = 0.30f),
        1f to Color.Transparent,
        center = Offset.Zero,
        radius = 1f
    )
    val leftEdge: Brush
    val rightEdge: Brush

    init {
        // Pointed stone arch framing the top of the view (used by Scriptorium and the castle).
        val drop = h * 0.16f
        arch.moveTo(-40f * dp, -40f * dp)
        arch.lineTo(w + 40f * dp, -40f * dp)
        arch.lineTo(w + 40f * dp, drop)
        arch.cubicTo(w, drop * 0.55f, w * 0.72f, drop * 0.10f, w / 2f, 0f)
        arch.cubicTo(w * 0.28f, drop * 0.10f, 0f, drop * 0.55f, -40f * dp, drop)
        arch.close()
        leftEdge = Brush.horizontalGradient(
            0f to Color.Black.copy(alpha = 0.55f),
            1f to Color.Transparent,
            startX = -30f * dp,
            endX = 34f * dp
        )
        rightEdge = Brush.horizontalGradient(
            0f to Color.Transparent,
            1f to Color.Black.copy(alpha = 0.55f),
            startX = w - 34f * dp,
            endX = w + 30f * dp
        )
    }
}

/**
 * Soft foreground at the frame edges, drawn over the painting and under the page. It moves twice as far
 * as the painting with tilt and scroll; nothing moves with calm motion.
 */
@Composable
fun RoomNearLayer(
    theme: AppVisualTheme,
    nightMix: State<Float>,
    calm: Boolean,
    clock: LifeClock,
    tilt: TiltState?,
    scroll: RoomScrollState?,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val tiltPx = with(density) { ROOM_TILT_PARALLAX.toPx() } * 2f
    val scrollMaxPx = with(density) { ROOM_SCROLL_PARALLAX.toPx() } * 2f
    val seed = remember(theme) { theme.ordinal * 13.7f }
    val view = LocalRoomView.current
    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                // v2.8.2: scaled by the reader's room depth (Off = still); quieter behind frosted glass.
                val k = view.depth
                if (!calm && k > 0f) {
                    translationX = -(tilt?.roll ?: 0f) * tiltPx * k
                    translationY = -(tilt?.pitch ?: 0f) * tiltPx * k + (scroll?.shift(scrollMaxPx * k) ?: 0f)
                }
                alpha = RoomGlass.lifeAlpha(view.glass)
            }
            .drawWithCache {
                val c = NearCache(size.width, size.height, this.density)
                onDrawBehind { // kt_check:ignore (CacheDrawScope member)
                    val t = if (calm) 0f else clock.seconds
                    drawNearLayer(theme, c, t, nightMix.value, calm, seed)
                }
            }
    )
}

private fun DrawScope.softDisc(brush: Brush, x: Float, y: Float, r: Float, alpha: Float) {
    if (alpha <= 0.004f || r <= 0.5f) return
    translate(left = x, top = y) {
        scale(scaleX = r, scaleY = r, pivot = Offset.Zero) {
            drawCircle(brush, radius = 1f, center = Offset.Zero, alpha = alpha.coerceIn(0f, 1f))
        }
    }
}

/** An out-of-focus leaf: a wide faint copy under a sharper, smaller one. */
private fun DrawScope.blurLeaf(c: NearCache, x: Float, y: Float, size: Float, angle: Float, color: Color) {
    translate(left = x, top = y) {
        rotate(degrees = angle, pivot = Offset.Zero) {
            scale(scaleX = size * 1.18f, scaleY = size * 1.12f, pivot = Offset.Zero) {
                drawPath(c.leaf, color.copy(alpha = color.alpha * 0.45f))
            }
            scale(scaleX = size, scaleY = size, pivot = Offset.Zero) {
                drawPath(c.leaf, color)
            }
        }
    }
}

private fun nearHash(n: Float): Float {
    val v = sin(n * 91.7f) * 43758.547f
    return v - floor(v)
}

private fun DrawScope.drawNearLayer(theme: AppVisualTheme, c: NearCache, t: Float, n: Float, calm: Boolean, seed: Float) {
    val d = c.dp
    val w = c.w
    val h = c.h
    when (theme) {
        AppVisualTheme.BOTANICAL -> {
            // Big soft leaves just in front of the lens, swaying slowly at the corners.
            val green = lerp(Color(0xFF2E4A26), Color(0xFF0E1A10), n).copy(alpha = 0.50f + 0.15f * n)
            val s1 = if (calm) 0f else sin(t * 0.35f) * 4f
            val s2 = if (calm) 0f else sin(t * 0.31f + 1.4f) * 4f
            blurLeaf(c, -14f * d, h * 0.16f, 74f * d, 128f + s1, green)
            blurLeaf(c, -8f * d, h * 0.24f, 52f * d, 100f + s1 * 1.3f, green)
            blurLeaf(c, w + 12f * d, h * 0.10f, 66f * d, -132f + s2, green)
            blurLeaf(c, -10f * d, h * 1.02f, 80f * d, 52f + s2, green)
            blurLeaf(c, w + 16f * d, h * 0.98f, 70f * d, -48f + s1, green)
        }
        AppVisualTheme.MONSOON_HAVELI -> {
            // Rain on the near glass: beads near the edges, now and then one runs down.
            val bead = Color(0xFFE8F1FF)
            for (i in 0 until 16) {
                val fi = i + seed
                val side = i % 4
                val bx = when (side) {
                    0 -> w * (0.02f + 0.13f * nearHash(fi))
                    1 -> w * (0.85f + 0.13f * nearHash(fi))
                    else -> w * (0.05f + 0.9f * nearHash(fi))
                }
                val baseY = when (side) {
                    2 -> h * (0.02f + 0.12f * nearHash(fi + 3f))
                    3 -> h * (0.86f + 0.12f * nearHash(fi + 3f))
                    else -> h * (0.05f + 0.9f * nearHash(fi + 3f))
                }
                val period = 9f + 7f * nearHash(fi + 7f)
                val local = if (calm) period else (t + nearHash(fi + 11f) * period) % period
                val run = if (local < 1.6f) local / 1.6f else 0f
                val y = baseY + run * run * 0.10f * h
                val r = (1.6f + 2.2f * nearHash(fi + 5f)) * d
                if (run > 0f) {
                    drawLine(bead.copy(alpha = 0.10f), Offset(bx, baseY), Offset(bx, y), strokeWidth = r * 0.6f, cap = StrokeCap.Round)
                }
                drawCircle(bead.copy(alpha = 0.16f + 0.06f * n), radius = r * 1.5f, center = Offset(bx, y))
                drawCircle(bead.copy(alpha = 0.30f), radius = r, center = Offset(bx, y))
                drawCircle(Color.White.copy(alpha = 0.55f), radius = r * 0.32f, center = Offset(bx - r * 0.35f, y - r * 0.35f))
            }
        }
        AppVisualTheme.SCRIPTORIUM -> {
            // A dark stone arch framing the view, with a candle out of focus at the lower right.
            drawPath(c.arch, lerp(Color(0xFF2A1E14), Color(0xFF0C0806), n).copy(alpha = 0.46f))
            val fl = if (calm) 0.9f else 0.86f + 0.08f * sin(t * 7.3f) + 0.05f * sin(t * 12.1f)
            softDisc(c.warm, w * 0.96f, h * 0.84f, 46f * d * fl, (0.16f + 0.18f * n) * fl)
        }
        AppVisualTheme.CASTLE_LIBRARY -> {
            // The stone arch of a reading alcove, and big out-of-focus floating candles close to the lens.
            drawPath(c.arch, lerp(Color(0xFF2A2224), Color(0xFF0A0C16), n).copy(alpha = 0.44f))
            val bob1 = if (calm) 0f else sin(t * 0.42f) * 6f * d
            val bob2 = if (calm) 0f else sin(t * 0.37f + 2f) * 5f * d
            val fl1 = if (calm) 0.9f else 0.86f + 0.08f * sin(t * 6.1f) + 0.05f * sin(t * 13.3f)
            val fl2 = if (calm) 0.9f else 0.86f + 0.08f * sin(t * 5.3f + 1f) + 0.05f * sin(t * 11.9f + 2f)
            nearCandle(c, w * 0.93f, h * 0.20f + bob1, 1.6f, fl1, n)
            nearCandle(c, w * 0.05f, h * 0.47f + bob2, 1.25f, fl2, n)
        }
        AppVisualTheme.ENCHANTED_ARCHIVE -> {
            // Candle bokeh drifting slowly near the lens at the top corners.
            for (i in 0 until 6) {
                val fi = i + seed
                val left = i % 2 == 0
                val bx = if (left) w * (0.02f + 0.14f * nearHash(fi)) else w * (0.84f + 0.14f * nearHash(fi))
                val by = h * (0.04f + 0.30f * nearHash(fi + 2f)) + if (calm) 0f else sin(t * 0.25f + fi) * 8f * d
                val r = (16f + 16f * nearHash(fi + 4f)) * d
                val pulse = if (calm) 0.8f else 0.7f + 0.3f * sin(t * 0.6f + fi * 1.3f)
                softDisc(c.warm, bx, by, r, (0.10f + 0.10f * n) * pulse)
            }
        }
        AppVisualTheme.GRAND_LIBRARY -> {
            // Dark mahogany column edges close by, and a few large slow motes in the light.
            drawRect(c.leftEdge, topLeft = Offset(-30f * d, -30f * d), size = Size(64f * d, h + 60f * d), alpha = 0.55f)
            drawRect(c.rightEdge, topLeft = Offset(w - 34f * d, -30f * d), size = Size(64f * d, h + 60f * d), alpha = 0.55f)
            for (i in 0 until 5) {
                val fi = i + seed
                val bx = w * wrap01f(nearHash(fi) + t * 0.004f * (0.6f + nearHash(fi + 1f)))
                val by = h * (0.15f + 0.6f * nearHash(fi + 2f)) + if (calm) 0f else sin(t * 0.2f + fi) * 12f * d
                softDisc(c.soft, bx, by, (6f + 6f * nearHash(fi + 3f)) * d, 0.07f * (1f - 0.5f * n))
            }
        }
        AppVisualTheme.PARIS_BOOKSHOP -> {
            // Street-lamp bokeh at the top corners and a stack of books, out of focus, at the lower left.
            val pulse = if (calm) 0.85f else 0.8f + 0.2f * sin(t * 0.5f)
            softDisc(c.warm, w * 0.06f, h * 0.06f, 40f * d, (0.10f + 0.22f * n) * pulse)
            softDisc(c.warm, w * 0.95f, h * 0.10f, 30f * d, (0.08f + 0.18f * n) * pulse)
            val spine = lerp(Color(0xFF3A2A1E), Color(0xFF120C08), n).copy(alpha = 0.42f)
            val bh = 13f * d
            for (k in 0 until 4) {
                val bw = (78f - k * 9f) * d
                val y = h - (k + 1) * bh + 6f * d
                drawRoundRect(spine.copy(alpha = spine.alpha * 0.5f), topLeft = Offset(-30f * d, y - 2f * d), size = Size(bw + 4f * d, bh + 4f * d), cornerRadius = CornerRadius(4f * d, 4f * d))
                drawRoundRect(spine, topLeft = Offset(-28f * d, y), size = Size(bw, bh - 1f * d), cornerRadius = CornerRadius(3f * d, 3f * d))
            }
        }
        AppVisualTheme.ART_DECO_SALON -> {
            // Black lacquer edges close by, with slow gold glints.
            drawRect(c.leftEdge, topLeft = Offset(-30f * d, -30f * d), size = Size(64f * d, h + 60f * d), alpha = 0.6f)
            drawRect(c.rightEdge, topLeft = Offset(w - 34f * d, -30f * d), size = Size(64f * d, h + 60f * d), alpha = 0.6f)
            for (i in 0 until 4) {
                val fi = i + seed
                val bx = if (i % 2 == 0) w * 0.03f else w * 0.97f
                val by = h * (0.18f + 0.55f * nearHash(fi))
                val pulse = if (calm) 0.6f else abs(sin(t * 0.3f + fi))
                softDisc(c.warm, bx, by, 18f * d, 0.12f * pulse)
            }
        }
        AppVisualTheme.VINTAGE_STUDY -> {
            // The wing of the reading chair, out of focus at the lower right, warm in the firelight.
            val fire = if (calm) 0.85f else 0.82f + 0.1f * sin(t * 2.3f) + 0.06f * sin(t * 5.1f)
            val chair = lerp(Color(0xFF3A2416), Color(0xFF140B06), n).copy(alpha = 0.50f)
            drawOval(chair.copy(alpha = 0.22f), topLeft = Offset(w - 70f * d, h - 96f * d), size = Size(130f * d, 150f * d))
            drawOval(chair, topLeft = Offset(w - 58f * d, h - 84f * d), size = Size(110f * d, 130f * d))
            softDisc(c.warm, w * 0.98f, h * 0.90f, 70f * d, (0.10f + 0.16f * n) * fire)
            drawRect(c.leftEdge, topLeft = Offset(-30f * d, -30f * d), size = Size(64f * d, h + 60f * d), alpha = 0.35f)
        }
        AppVisualTheme.MOUNTAIN_CABIN -> {
            // Firelight out of focus at the lower left, and the fold of a wool blanket at the lower right.
            val fire = if (calm) 0.85f else 0.80f + 0.10f * sin(t * 2.7f) + 0.07f * sin(t * 6.3f + 1f)
            softDisc(c.warm, w * 0.02f, h * 0.94f, 84f * d * fire, (0.14f + 0.20f * n) * fire)
            val wool = lerp(Color(0xFF8E3A26), Color(0xFF2E120A), n).copy(alpha = 0.42f)
            drawOval(wool.copy(alpha = 0.18f), topLeft = Offset(w - 84f * d, h - 58f * d), size = Size(150f * d, 96f * d))
            drawOval(wool, topLeft = Offset(w - 72f * d, h - 46f * d), size = Size(130f * d, 80f * d))
            drawLine(Color(0xFFF2E6D0).copy(alpha = 0.22f), Offset(w - 66f * d, h - 30f * d), Offset(w, h - 40f * d), strokeWidth = 3f * d)
        }
        AppVisualTheme.SEASIDE_PORCH -> {
            // Sun glints off the water, out of focus at the top corners, breathing with the breeze.
            val pulse = if (calm) 0.8f else 0.7f + 0.3f * sin(t * 0.45f)
            softDisc(c.soft, w * 0.05f, h * 0.06f, 46f * d, (0.12f - 0.08f * n) * pulse)
            softDisc(c.soft, w * 0.96f, h * 0.12f, 34f * d, (0.10f - 0.06f * n) * pulse)
            softDisc(c.warm, w * 0.94f, h * 0.10f, 26f * d, 0.10f * n * pulse)
        }
        AppVisualTheme.KYOTO_TEA_ROOM -> {
            // A maple sprig close to the lens at the top right, moving now and then in the garden air.
            val moss = lerp(Color(0xFF3E5A2A), Color(0xFF0E160C), n).copy(alpha = 0.46f + 0.12f * n)
            val s1 = if (calm) 0f else sin(t * 0.29f) * 3f
            blurLeaf(c, w + 10f * d, h * 0.05f, 58f * d, -140f + s1, moss)
            blurLeaf(c, w + 4f * d, h * 0.12f, 42f * d, -112f + s1 * 1.2f, moss)
            blurLeaf(c, -6f * d, h * 0.99f, 50f * d, 48f - s1, moss)
        }
        AppVisualTheme.NIGHT_TRAIN -> {
            // Walnut panel edges close by, and the reading lamp out of focus at the top right.
            drawRect(c.leftEdge, topLeft = Offset(-30f * d, -30f * d), size = Size(64f * d, h + 60f * d), alpha = 0.5f)
            drawRect(c.rightEdge, topLeft = Offset(w - 34f * d, -30f * d), size = Size(64f * d, h + 60f * d), alpha = 0.5f)
            val sway = if (calm) 0f else sin(t * 0.9f) * 3f * d
            softDisc(c.warm, w * 0.93f + sway, h * 0.08f, 40f * d, 0.10f + 0.20f * n)
        }
        AppVisualTheme.ANSH_STUDY -> {
            // The desk lamp out of focus at the top right, and a soft dark edge at the left.
            val hum = if (calm) 0.9f else 0.88f + 0.06f * sin(t * 0.7f)
            softDisc(c.warm, w * 0.95f, h * 0.07f, 52f * d * hum, (0.12f + 0.22f * n) * hum)
            drawRect(c.leftEdge, topLeft = Offset(-30f * d, -30f * d), size = Size(64f * d, h + 60f * d), alpha = 0.4f)
        }
        AppVisualTheme.CLEAN_MODERN,
        AppVisualTheme.MIDNIGHT,
        AppVisualTheme.AMOLED_STARS -> Unit
    }
}

private fun wrap01f(x: Float): Float = x - floor(x)

/** A big out-of-focus candle close to the lens. */
private fun DrawScope.nearCandle(c: NearCache, x: Float, y: Float, k: Float, fl: Float, n: Float) {
    val d = c.dp
    softDisc(c.warm, x, y - 8f * d * k, 34f * d * k * fl, (0.22f + 0.20f * n) * fl)
    val wax = Color(0xFFF1E4C6)
    drawRoundRect(wax.copy(alpha = 0.22f), topLeft = Offset(x - 6f * d * k, y - 2f * d * k), size = Size(12f * d * k, 34f * d * k), cornerRadius = CornerRadius(4f * d * k, 4f * d * k))
    drawRoundRect(wax.copy(alpha = 0.42f), topLeft = Offset(x - 4f * d * k, y), size = Size(8f * d * k, 30f * d * k), cornerRadius = CornerRadius(3f * d * k, 3f * d * k))
    softDisc(c.warm, x, y - 5f * d * k, 7f * d * k * fl, 0.75f * fl)
    softDisc(c.soft, x, y - 5f * d * k, 3f * d * k * fl, 0.6f * fl)
}
