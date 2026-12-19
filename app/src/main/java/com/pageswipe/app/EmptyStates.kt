package com.pageswipe.app

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ---------------------------------------------------------------------------
// v2.6 illustrated empty screens: a cat asleep on an empty shelf (an owl asleep in
// the Enchanted Archive), drawn on a Canvas, breathing slowly unless motion is calm.
// ---------------------------------------------------------------------------

/** The sleeping cat (or owl in the Enchanted Archive) on an empty shelf. */
@Composable
fun EmptyShelfIllustration(palette: ThemePalette, modifier: Modifier = Modifier, height: Dp = 112.dp, drawShelf: Boolean = true) {
    val fx = LocalRoomEffects.current
    val owl = fx.theme == AppVisualTheme.ENCHANTED_ARCHIVE || fx.theme == AppVisualTheme.CASTLE_LIBRARY
    // v3.5.2: the breathing is read only while drawing (it used to recompose this every frame), and under calm
    // motion no frame clock runs at all.
    val breathState: State<Float>?
    val zState: State<Float>?
    if (!fx.calmMotion) {
        val transition = rememberInfiniteTransition(label = "sleeper")
        breathState = transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(2600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "sleeperBreath"
        )
        zState = transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(3600), RepeatMode.Restart),
            label = "sleeperZ"
        )
    } else {
        breathState = null
        zState = null
    }
    val wood = lerp(palette.accentGold, Color(0xFF5A3A1E), 0.45f)
    val fur = lerp(palette.primaryText, palette.cardSurface, if (palette.isDarkTheme) 0.38f else 0.30f)
    val ink = palette.accentGold
    Spacer(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .drawWithCache {
                val w = size.width
                val h = size.height
                val shelfY = if (drawShelf) h * 0.80f else h
                val unit = h / 100f
                // Everything but the breath and the Z's is built once per size.
                val shelfBrush = Brush.verticalGradient(
                    listOf(lerp(wood, Color.White, 0.18f), wood, lerp(wood, Color.Black, 0.35f)),
                    startY = shelfY,
                    endY = h
                )
                val book = leaningBookPath(w * 0.78f, shelfY, h * 0.5f)
                val catShapes = if (owl) null else sleepingCatShapes(w * 0.40f, shelfY, unit)
                val owlShapes = if (owl) sleepingOwlShapes(w * 0.42f, shelfY, unit) else null
                val zPath = Path()
                onDrawBehind { // kt_check:ignore (CacheDrawScope member)
                    val breath = breathState?.value ?: 0.5f
                    val z = zState?.value ?: 0.45f
                    // The shelf board.
                    if (drawShelf) {
                        drawRoundRect(
                            brush = shelfBrush,
                            topLeft = Offset(w * 0.08f, shelfY),
                            size = Size(w * 0.84f, h - shelfY - 2f),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(3f, 3f)
                        )
                        drawLine(Color.Black.copy(alpha = 0.18f), Offset(w * 0.1f, h - 1f), Offset(w * 0.9f, h - 1f), strokeWidth = 2f)
                        // A lone leaning book, for company.
                        drawLeaningBook(book, ink)
                    }
                    if (owlShapes != null) {
                        drawSleepingOwl(w * 0.42f, shelfY, unit, fur, ink, breath, owlShapes)
                    } else if (catShapes != null) {
                        drawSleepingCat(w * 0.40f, shelfY, unit, fur, ink, breath, catShapes)
                    }
                    drawZzz(w * 0.56f, h * 0.30f, unit, ink, z, zPath)
                }
            }
    )
}

private fun leaningBookPath(x: Float, baseY: Float, height: Float): Path {
    val bw = height * 0.22f
    return Path().apply {
        moveTo(x, baseY)
        lineTo(x + bw, baseY)
        lineTo(x + bw + height * 0.28f, baseY - height * 0.95f)
        lineTo(x + height * 0.28f, baseY - height)
        close()
    }
}

private fun DrawScope.drawLeaningBook(book: Path, foil: Color) {
    drawPath(book, color = lerp(foil, Color(0xFF5E1F32), 0.6f))
    drawPath(book, color = foil.copy(alpha = 0.7f), style = Stroke(width = 1.2f))
}

/** The cat's shapes that don't breathe (tail and ears), for one size. */
private class CatShapes(val tail: Path, val ears: Path)

private fun sleepingCatShapes(cx: Float, baseY: Float, u: Float): CatShapes {
    val bodyW = 44f * u
    val tail = Path().apply {
        moveTo(cx + bodyW * 0.45f, baseY - 4f * u)
        cubicTo(cx + bodyW * 0.7f, baseY + 2f * u, cx - bodyW * 0.1f, baseY + 3f * u, cx - bodyW * 0.42f, baseY - 3f * u)
    }
    val hx = cx - bodyW * 0.42f
    val hy = baseY - 11f * u
    val hr = 11f * u
    val ears = Path().apply {
        moveTo(hx - hr * 0.85f, hy - hr * 0.35f)
        lineTo(hx - hr * 0.75f, hy - hr * 1.35f)
        lineTo(hx - hr * 0.15f, hy - hr * 0.8f)
        close()
        moveTo(hx + hr * 0.2f, hy - hr * 0.85f)
        lineTo(hx + hr * 0.75f, hy - hr * 1.3f)
        lineTo(hx + hr * 0.85f, hy - hr * 0.35f)
        close()
    }
    return CatShapes(tail, ears)
}

private fun DrawScope.drawSleepingCat(cx: Float, baseY: Float, u: Float, fur: Color, ink: Color, breath: Float, shapes: CatShapes) {
    val bodyW = 44f * u
    val bodyH = 26f * u + breath * 1.6f * u
    val stripe = lerp(fur, Color.Black, 0.22f)
    // Body (a soft loaf).
    drawOval(fur, topLeft = Offset(cx - bodyW / 2f, baseY - bodyH), size = Size(bodyW, bodyH))
    // Stripes.
    for (i in 0 until 3) {
        val sx = cx - bodyW * 0.05f + i * 7f * u
        drawLine(stripe.copy(alpha = 0.55f), Offset(sx, baseY - bodyH * 0.96f), Offset(sx - 3f * u, baseY - bodyH * 0.6f), strokeWidth = 2.2f * u, cap = StrokeCap.Round)
    }
    // Tail curled around the front.
    drawPath(shapes.tail, color = fur, style = Stroke(width = 6.5f * u, cap = StrokeCap.Round))
    // Head resting on the paws at the left.
    val hx = cx - bodyW * 0.42f
    val hy = baseY - 11f * u
    val hr = 11f * u
    drawPath(shapes.ears, color = fur)
    drawCircle(fur, radius = hr, center = Offset(hx, hy))
    // Paws.
    drawOval(lerp(fur, Color.White, 0.12f), topLeft = Offset(hx - hr * 0.6f, baseY - 5f * u), size = Size(hr * 1.6f, 5f * u))
    // Closed eyes: two little smiles.
    val lid = lerp(fur, Color.Black, 0.55f)
    drawArc(lid, startAngle = 20f, sweepAngle = 140f, useCenter = false, topLeft = Offset(hx - hr * 0.62f, hy - hr * 0.2f), size = Size(hr * 0.45f, hr * 0.3f), style = Stroke(width = 1.4f * u, cap = StrokeCap.Round))
    drawArc(lid, startAngle = 20f, sweepAngle = 140f, useCenter = false, topLeft = Offset(hx + hr * 0.12f, hy - hr * 0.2f), size = Size(hr * 0.45f, hr * 0.3f), style = Stroke(width = 1.4f * u, cap = StrokeCap.Round))
    // Nose.
    drawCircle(ink.copy(alpha = 0.8f), radius = 1.2f * u, center = Offset(hx - hr * 0.08f, hy + hr * 0.25f))
}

/** The owl's fixed shapes (ear tufts and beak), for one size. */
internal class OwlShapes(val tufts: Path, val beak: Path)

internal fun sleepingOwlShapes(cx: Float, baseY: Float, u: Float): OwlShapes {
    val bodyW = 30f * u
    val bodyH = 40f * u
    val hy = baseY - bodyH * 0.86f
    val hr = bodyW * 0.48f
    val tufts = Path().apply {
        moveTo(cx - hr * 0.9f, hy - hr * 0.2f)
        lineTo(cx - hr * 0.8f, hy - hr * 1.2f)
        lineTo(cx - hr * 0.3f, hy - hr * 0.7f)
        close()
        moveTo(cx + hr * 0.3f, hy - hr * 0.7f)
        lineTo(cx + hr * 0.8f, hy - hr * 1.2f)
        lineTo(cx + hr * 0.9f, hy - hr * 0.2f)
        close()
    }
    val beak = Path().apply {
        moveTo(cx - 2.2f * u, hy + hr * 0.12f)
        lineTo(cx + 2.2f * u, hy + hr * 0.12f)
        lineTo(cx, hy + hr * 0.45f)
        close()
    }
    return OwlShapes(tufts, beak)
}

internal fun DrawScope.drawSleepingOwl(
    cx: Float,
    baseY: Float,
    u: Float,
    feathers: Color,
    ink: Color,
    breath: Float,
    shapes: OwlShapes = sleepingOwlShapes(cx, baseY, u)
) {
    val bodyW = 30f * u
    val bodyH = 40f * u
    val swell = 1f + breath * 0.035f
    scale(scaleX = swell, scaleY = swell, pivot = Offset(cx, baseY)) {
        val body = lerp(feathers, ink, 0.25f)
        drawOval(body, topLeft = Offset(cx - bodyW / 2f, baseY - bodyH), size = Size(bodyW, bodyH))
        // Breast feathers.
        val breast = lerp(body, Color.White, 0.3f)
        drawOval(breast, topLeft = Offset(cx - bodyW * 0.3f, baseY - bodyH * 0.62f), size = Size(bodyW * 0.6f, bodyH * 0.55f))
        for (row in 0 until 3) {
            for (col in 0 until 3) {
                val fx = cx - bodyW * 0.16f + col * bodyW * 0.16f
                val fy = baseY - bodyH * 0.5f + row * bodyH * 0.12f
                drawArc(lerp(breast, Color.Black, 0.2f), 20f, 140f, false, topLeft = Offset(fx - 2.5f * u, fy), size = Size(5f * u, 3f * u), style = Stroke(width = 0.9f * u))
            }
        }
        // Wings.
        drawOval(lerp(body, Color.Black, 0.18f), topLeft = Offset(cx - bodyW * 0.58f, baseY - bodyH * 0.72f), size = Size(bodyW * 0.3f, bodyH * 0.6f))
        drawOval(lerp(body, Color.Black, 0.18f), topLeft = Offset(cx + bodyW * 0.28f, baseY - bodyH * 0.72f), size = Size(bodyW * 0.3f, bodyH * 0.6f))
        // Head with ear tufts.
        val hy = baseY - bodyH * 0.86f
        val hr = bodyW * 0.48f
        drawPath(shapes.tufts, color = body)
        drawCircle(body, radius = hr, center = Offset(cx, hy))
        // Facial discs and closed eyes.
        val disc = lerp(body, Color.White, 0.45f)
        drawCircle(disc, radius = hr * 0.42f, center = Offset(cx - hr * 0.42f, hy))
        drawCircle(disc, radius = hr * 0.42f, center = Offset(cx + hr * 0.42f, hy))
        val lid = lerp(body, Color.Black, 0.6f)
        drawArc(lid, 20f, 140f, false, topLeft = Offset(cx - hr * 0.66f, hy - hr * 0.1f), size = Size(hr * 0.48f, hr * 0.26f), style = Stroke(width = 1.4f * u, cap = StrokeCap.Round))
        drawArc(lid, 20f, 140f, false, topLeft = Offset(cx + hr * 0.18f, hy - hr * 0.1f), size = Size(hr * 0.48f, hr * 0.26f), style = Stroke(width = 1.4f * u, cap = StrokeCap.Round))
        // Beak.
        drawPath(shapes.beak, color = ink)
        // Feet.
        drawLine(ink, Offset(cx - 5f * u, baseY - 1f * u), Offset(cx - 2f * u, baseY - 1f * u), strokeWidth = 2f * u, cap = StrokeCap.Round)
        drawLine(ink, Offset(cx + 2f * u, baseY - 1f * u), Offset(cx + 5f * u, baseY - 1f * u), strokeWidth = 2f * u, cap = StrokeCap.Round)
    }
}

/** Three little Z's drifting up and fading. */
private fun DrawScope.drawZzz(x: Float, y: Float, u: Float, color: Color, t: Float, path: Path) {
    for (i in 0 until 3) {
        val local = (t + i / 3f) % 1f
        val s = (4f + i * 1.5f) * u
        val zx = x + i * 7f * u + local * 4f * u
        val zy = y - local * 18f * u + (2 - i) * 6f * u
        val alpha = (1f - local) * 0.8f
        path.reset()
        path.moveTo(zx, zy)
        path.lineTo(zx + s, zy)
        path.lineTo(zx, zy + s)
        path.lineTo(zx + s, zy + s)
        drawPath(path, color = color.copy(alpha = alpha), style = Stroke(width = 1.4f * u, cap = StrokeCap.Round))
    }
}

/** An empty state with the sleeping illustration, a serif line and kind copy. */
@Composable
fun IllustratedEmptyState(
    palette: ThemePalette,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    illustrationHeight: Dp = 112.dp
) {
    Column(
        modifier = modifier.widthIn(max = 520.dp).padding(horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        EmptyShelfIllustration(palette = palette, height = illustrationHeight)
        SerifHeading(title, palette, fontSize = 20, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        Text(
            body,
            color = palette.secondaryText,
            fontSize = 13.sp,
            lineHeight = 19.sp,
            fontFamily = FontFamily.Serif,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
