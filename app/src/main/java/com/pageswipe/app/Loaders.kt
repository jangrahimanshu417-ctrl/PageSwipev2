package com.pageswipe.app

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs

// ---------------------------------------------------------------------------
// v2.6 classy loading: a flipbook (pages flicking over) for short waits and an
// hourglass for long ones. Both go still (with a soft glow) under calm motion.
// ---------------------------------------------------------------------------

/** An open book whose pages flick from right to left. */
@Composable
fun FlipbookLoader(
    palette: ThemePalette,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    label: String? = null
) {
    val calm = LocalRoomEffects.current.calmMotion
    // v3.5.2: no frame clock at all under calm motion (the book rests open); the clock is read only while drawing.
    val pages: State<Float>? = if (!calm) {
        rememberInfiniteTransition(label = "flipbook").animateFloat(
            initialValue = 0f,
            targetValue = 4f,
            animationSpec = infiniteRepeatable(tween(2000, easing = LinearEasing), RepeatMode.Restart),
            label = "flipbookPages"
        )
    } else {
        null
    }
    val paper = lerp(palette.storyCardTop, Color.White, 0.15f)
    val paperShade = palette.storyCardBottom
    val cover = palette.accentGold
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Spacer(
            modifier = Modifier
                .size(size * 1.4f, size)
                .drawWithCache {
                    val w = this.size.width
                    val h = this.size.height
                    val cx = w / 2f
                    val top = h * 0.16f
                    val bottom = h * 0.90f
                    val half = w * 0.44f
                    // Built once per size; only the turning page is re-shaped (into one reused path) each frame.
                    val leftBlock = pageBlockPath(cx, top, bottom, -half)
                    val rightBlock = pageBlockPath(cx, top, bottom, half)
                    val turnShadow = Brush.horizontalGradient(
                        listOf(Color.Black.copy(alpha = 0.12f), Color.Transparent),
                        startX = cx,
                        endX = cx + half
                    )
                    val hairline = Stroke(width = 1f)
                    val page = Path()
                    onDrawBehind { // kt_check:ignore (CacheDrawScope member)
                        // Cover boards.
                        drawRoundRect(
                            color = cover.copy(alpha = 0.9f),
                            topLeft = Offset(cx - half - 3f, top + 3f),
                            size = Size(half * 2f + 6f, bottom - top + 2f),
                            cornerRadius = CornerRadius(3f, 3f)
                        )
                        // Resting page blocks.
                        drawPageBlock(leftBlock, cx, top, bottom, -half, paper, paperShade, hairline)
                        drawPageBlock(rightBlock, cx, top, bottom, half, paper, paperShade, hairline)
                        if (pages != null) {
                            val t = pages.value
                            val turning = t.toInt().coerceIn(0, 3)
                            val f = FastOutSlowInEasing.transform((t - turning).coerceIn(0f, 1f))
                            // Page edge x goes from +half to -half; its width follows a cosine for depth.
                            val edge = half * (1f - 2f * f)
                            val arc = 1f - abs(1f - 2f * f)
                            val lift = h * 0.06f * arc
                            page.reset()
                            page.moveTo(cx, top)
                            page.quadFrom(cx, top, cx + edge * 0.5f, top - lift, cx + edge, top - lift * 0.4f)
                            page.lineTo(cx + edge, bottom - lift * 0.4f)
                            page.quadFrom(cx + edge, bottom - lift * 0.4f, cx + edge * 0.5f, bottom - lift, cx, bottom)
                            page.close()
                            val shade = if (f < 0.5f) paper else lerp(paper, paperShade, 0.6f)
                            drawPath(page, color = shade)
                            drawPath(page, color = paperShade.copy(alpha = 0.7f), style = hairline)
                            // Soft shadow of the turning page on the page below.
                            if (arc > 0f) {
                                drawRect(
                                    brush = turnShadow,
                                    topLeft = Offset(cx, top),
                                    size = Size(half, bottom - top),
                                    alpha = arc.coerceIn(0f, 1f)
                                )
                            }
                        }
                        // Spine.
                        drawLine(paperShade, Offset(cx, top), Offset(cx, bottom), strokeWidth = 1.5f)
                    }
                }
        )
        if (label != null) {
            Text(
                label,
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                fontSize = 13.sp,
                color = palette.secondaryText
            )
        }
    }
}

private fun pageBlockPath(cx: Float, top: Float, bottom: Float, half: Float): Path {
    val outer = cx + half
    return Path().apply {
        moveTo(cx, top)
        quadFrom(cx, top, cx + half * 0.5f, top - 3f, outer, top + 1f)
        lineTo(outer, bottom + 1f)
        quadFrom(outer, bottom + 1f, cx + half * 0.5f, bottom - 3f, cx, bottom)
        close()
    }
}

private fun DrawScope.drawPageBlock(
    block: Path,
    cx: Float,
    top: Float,
    bottom: Float,
    half: Float,
    paper: Color,
    shade: Color,
    hairline: Stroke
) {
    drawPath(block, color = paper)
    // A few fine text lines.
    val lines = 5
    for (i in 1..lines) {
        val y = top + (bottom - top) * i / (lines + 1)
        drawLine(
            shade.copy(alpha = 0.55f),
            Offset(cx + half * 0.18f, y),
            Offset(cx + half * 0.82f, y),
            strokeWidth = 1f
        )
    }
    drawPath(block, color = shade.copy(alpha = 0.6f), style = hairline)
}

/** An hourglass for longer waits: sand runs down, then the glass turns over. */
@Composable
fun HourglassLoader(
    palette: ThemePalette,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    label: String? = null
) {
    val calm = LocalRoomEffects.current.calmMotion
    // v3.5.2: no frame clock under calm motion (the glass rests half run); read only while drawing.
    val sandClock: State<Float>? = if (!calm) {
        rememberInfiniteTransition(label = "hourglass").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(3200, easing = LinearEasing), RepeatMode.Restart),
            label = "hourglassSand"
        )
    } else {
        null
    }
    val glass = palette.accentGold
    val sand = palette.accentHighlight
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Spacer(
            modifier = Modifier
                .size(size * 0.75f, size)
                .drawWithCache {
                    val w = this.size.width
                    val h = this.size.height
                    val cx = w / 2f
                    val cy = h / 2f
                    val capH = h * 0.06f
                    val bodyTop = capH
                    val bodyBottom = h - capH
                    val neck = w * 0.06f
                    val half = w * 0.38f
                    // The glass is built once per size; the two sand shapes reuse one path each.
                    val outline = Path().apply {
                        moveTo(cx - half, bodyTop)
                        lineTo(cx + half, bodyTop)
                        cubicTo(cx + half, cy - h * 0.12f, cx + neck, cy - h * 0.04f, cx + neck, cy)
                        cubicTo(cx + neck, cy + h * 0.04f, cx + half, cy + h * 0.12f, cx + half, bodyBottom)
                        lineTo(cx - half, bodyBottom)
                        cubicTo(cx - half, cy + h * 0.12f, cx - neck, cy + h * 0.04f, cx - neck, cy)
                        cubicTo(cx - neck, cy - h * 0.04f, cx - half, cy - h * 0.12f, cx - half, bodyTop)
                        close()
                    }
                    val glassStroke = Stroke(width = 1.4f)
                    val capSize = Size(half * 2f + 6f, capH)
                    val topSand = Path()
                    val heap = Path()
                    onDrawBehind { // kt_check:ignore (CacheDrawScope member)
                        val t = sandClock?.value ?: 0f
                        // 0..0.85 sand runs, 0.85..1 the glass turns over.
                        val run = if (sandClock == null) 0.5f else (t / 0.85f).coerceIn(0f, 1f)
                        val turn = if (sandClock == null) 0f else ((t - 0.85f) / 0.15f).coerceIn(0f, 1f)
                        rotate(degrees = 180f * FastOutSlowInEasing.transform(turn), pivot = Offset(cx, cy)) {
                            // Sand in the top bulb (shrinking toward the neck).
                            val topLevel = (1f - run)
                            if (topLevel > 0.01f) {
                                val surface = cy - (cy - bodyTop) * 0.8f * topLevel
                                val sw = half * (0.25f + 0.7f * topLevel)
                                topSand.reset()
                                topSand.moveTo(cx - sw, surface)
                                topSand.lineTo(cx + sw, surface)
                                topSand.lineTo(cx + neck * 0.6f, cy - 1f)
                                topSand.lineTo(cx - neck * 0.6f, cy - 1f)
                                topSand.close()
                                drawPath(topSand, color = sand)
                            }
                            // Sand heap in the bottom bulb (growing).
                            if (run > 0.01f) {
                                val heapH = (bodyBottom - cy) * 0.75f * run
                                val bw = half * 0.92f
                                heap.reset()
                                heap.moveTo(cx - bw, bodyBottom)
                                heap.quadFrom(cx - bw, bodyBottom, cx, bodyBottom - heapH * 2f, cx + bw, bodyBottom)
                                heap.close()
                                drawPath(heap, color = sand)
                            }
                            if (sandClock != null && run < 0.99f && turn <= 0f) {
                                drawLine(sand, Offset(cx, cy), Offset(cx, bodyBottom - (bodyBottom - cy) * 0.6f * run), strokeWidth = 1.2f)
                            }
                            drawPath(outline, color = glass.copy(alpha = 0.12f))
                            drawPath(outline, color = glass, style = glassStroke)
                            // Wooden caps.
                            drawRect(glass, topLeft = Offset(cx - half - 3f, 0f), size = capSize)
                            drawRect(glass, topLeft = Offset(cx - half - 3f, h - capH), size = capSize)
                        }
                    }
                }
        )
        if (label != null) {
            Text(
                label,
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                fontSize = 13.sp,
                color = palette.secondaryText
            )
        }
    }
}

/** Quadratic curve from (x0, y0) through control (qx, qy) to (x1, y1), written as the equivalent cubic. */
private fun Path.quadFrom(x0: Float, y0: Float, qx: Float, qy: Float, x1: Float, y1: Float) {
    cubicTo(
        x0 + 2f / 3f * (qx - x0), y0 + 2f / 3f * (qy - y0),
        x1 + 2f / 3f * (qx - x1), y1 + 2f / 3f * (qy - y1),
        x1, y1
    )
}
