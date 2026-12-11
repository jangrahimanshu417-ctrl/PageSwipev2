package com.pageswipe.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.ceil
import kotlin.math.min

// ---------------------------------------------------------------------------------------------------------------
// v3.1.0 "Apothecary shelf": the Pharmacy home's feelings as small painted glass bottles on wooden shelves, one
// shelf per feeling group. A tap gives a tiny cork-pop (the bottle lifts on a soft spring, the cork eases up),
// then the feeling opens exactly as before. Everything is drawn once (drawWithCache); the pop is read in
// graphicsLayer only, so nothing recomposes per frame. calmMotion: no pop, it just opens.
// ---------------------------------------------------------------------------------------------------------------

private val ShelfWoodTop = Color(0xFF3B2617)
private val ShelfWoodBottom = Color(0xFF22150B)
private val ShelfGrain = Color(0xFF4E3421)
private val ShelfPlankLight = Color(0xFF9A6B42)
private val ShelfPlankFront = Color(0xFF6E4728)
private val ShelfPlankDeep = Color(0xFF4A2E18)
private val ShelfBrass = Color(0xFFC9A253)
private val ShelfBrassLight = Color(0xFFE8CB86)
private val ShelfCream = Color(0xFFFFF4DE)
private val ShelfLabelPaper = Color(0xFFF3E6C8)
private val ShelfLabelEdge = Color(0xFFB8913E)
private val ShelfLabelInk = Color(0xFF2E2418)
private val ShelfCorkLight = Color(0xFFC79A66)
private val ShelfCorkDark = Color(0xFF8E6338)

/** Soft glass tints per feeling group (three shades each, chosen by the bottle's place on the shelf). */
private fun shelfTintFor(groupId: String, index: Int): Color {
    val shades: Array<Color> = when (groupId) {
        "mind" -> arrayOf(Color(0xFF7FA9CF), Color(0xFF8DB9C4), Color(0xFF9A9FDA))
        "heart" -> arrayOf(Color(0xFFD98E93), Color(0xFFE0A39A), Color(0xFFC98FB4))
        "empty" -> arrayOf(Color(0xFFDDA24F), Color(0xFFE3B567), Color(0xFFCF8E52))
        "small" -> arrayOf(Color(0xFFAA92D6), Color(0xFFB9A0CF), Color(0xFF9C8FCB))
        "people" -> arrayOf(Color(0xFF86B98F), Color(0xFF9CC2A0), Color(0xFF79AE9F))
        "good" -> arrayOf(Color(0xFFE7C35A), Color(0xFFEFCF7A), Color(0xFFE2AE58))
        else -> arrayOf(Color(0xFFC2AE8E), Color(0xFFB9A890), Color(0xFFCDB894))
    }
    return shades[((index % shades.size) + shades.size) % shades.size]
}

/**
 * One feeling group as a wooden shelf: the group's title and plain description on a dark wood back, then rows of
 * bottles, each row standing on a plank with small brass brackets. [highlighted] gives the shelf a brass edge
 * (used when the reader picks this group from "Which shelf feels closest?").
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
) {
    val shape = RoundedCornerShape(20.dp)
    val feelingsHere: List<PharmacyFeeling> = remember(group, byKey) { group.keys.mapNotNull { byKey[it] } }
    Column(
        modifier
            .clip(shape)
            .drawWithCache {
                val w = size.width
                val h = size.height
                val back = Brush.verticalGradient(listOf(ShelfWoodTop, ShelfWoodBottom))
                val lamp = Brush.radialGradient(
                    0f to Color(0x33FFD99A),
                    1f to Color(0x00FFD99A),
                    center = Offset(w * 0.5f, 0f),
                    radius = w * 0.75f
                )
                val grainX = FloatArray(9)
                val grainA = FloatArray(9)
                val rnd = java.util.Random(group.id.hashCode().toLong() * 31L + 7L)
                for (i in grainX.indices) {
                    grainX[i] = rnd.nextFloat()
                    grainA[i] = 0.18f + 0.22f * rnd.nextFloat()
                }
                onDrawBehind { // kt_check:ignore (CacheDrawScope member)
                    drawRect(brush = back)
                    for (i in grainX.indices) {
                        val x = w * grainX[i]
                        drawLine(ShelfGrain, Offset(x, 0f), Offset(x + w * 0.01f, h), strokeWidth = 1.2f, alpha = grainA[i])
                    }
                    drawRect(brush = lamp)
                }
            }
            .border(1.dp, ShelfBrass.copy(alpha = if (highlighted) 0.9f else 0.32f), shape)
            .padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 8.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .width(3.dp)
                    .height(34.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Brush.verticalGradient(listOf(ShelfBrassLight, ShelfBrass)))
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = group.title,
                    color = ShelfCream,
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 18.sp,
                    lineHeight = 22.sp
                )
                Text(
                    text = group.description,
                    color = ShelfCream.copy(alpha = 0.72f),
                    fontFamily = FontFamily.Serif,
                    fontStyle = FontStyle.Italic,
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val gap = 8.dp
            val n = feelingsHere.size.coerceAtLeast(1)
            val fit = ((maxWidth + gap) / (92.dp + gap)).toInt().coerceIn(2, 6)
            val rowCount = ceil(n / fit.toFloat()).toInt().coerceAtLeast(1)
            val perRow = ceil(n / rowCount.toFloat()).toInt().coerceAtLeast(1)
            val raw = (maxWidth - gap * (perRow - 1)) / perRow
            val bottleW: Dp = if (raw > 116.dp) 116.dp else raw
            Column(Modifier.fillMaxWidth()) {
                for ((r, row) in feelingsHere.chunked(perRow).withIndex()) {
                    key(group.id + ":" + r) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(gap, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.Bottom
                        ) {
                            for (f in row) {
                                key(f.key) {
                                    val index = group.keys.indexOf(f.key).coerceAtLeast(0)
                                    ApothecaryBottle(
                                        feeling = f,
                                        tint = shelfTintFor(group.id, index),
                                        style = (index + group.id.length) % 3,
                                        readCount = counts[f.key] ?: 0,
                                        calmMotion = calmMotion,
                                        width = bottleW,
                                        onOpen = { rect -> onFeeling(f, rect) }
                                    )
                                }
                            }
                        }
                        ShelfPlank(Modifier.fillMaxWidth().height(15.dp))
                        Spacer(Modifier.height(10.dp))
                    }
                }
            }
        }
    }
}

/** A plank: a lighter top face, a darker front, a soft shadow below and two small brass brackets. */
@Composable
private fun ShelfPlank(modifier: Modifier) {
    Spacer(
        modifier.drawWithCache {
            val w = size.width
            val h = size.height
            val top = h * 0.34f
            val front = Brush.verticalGradient(listOf(ShelfPlankFront, ShelfPlankDeep), startY = top, endY = h * 0.82f)
            val bracket = Path()
            val bw = 9.dp.toPx()
            for (side in 0..1) {
                val x0 = if (side == 0) 6.dp.toPx() else w - 6.dp.toPx()
                val dir = if (side == 0) 1f else -1f
                bracket.moveTo(x0, h * 0.82f)
                bracket.lineTo(x0 + dir * bw, h * 0.82f)
                bracket.lineTo(x0, h * 0.82f + bw * 0.9f)
                bracket.close()
            }
            onDrawBehind { // kt_check:ignore (CacheDrawScope member)
                drawRect(ShelfPlankLight, topLeft = Offset(0f, 0f), size = Size(w, top))
                drawLine(Color(0xFFC59466), Offset(0f, 0.6f), Offset(w, 0.6f), strokeWidth = 1f, alpha = 0.7f)
                drawRect(brush = front, topLeft = Offset(0f, top), size = Size(w, h * 0.82f - top))
                drawRect(Color(0xFF000000), topLeft = Offset(0f, h * 0.82f), size = Size(w, h * 0.18f), alpha = 0.28f)
                drawPath(bracket, ShelfBrass, alpha = 0.85f)
            }
        }
    )
}

/**
 * A small painted-look glass bottle for one feeling: three shapes (round flask, tall jar, squat jar), a cork
 * (or a glass stopper), a tinted liquid, glass highlights and a paper label with the feeling's name.
 * The tap pops the cork (spring lift + scale, cork eases up and tips) and then calls [onOpen] with the bottle's
 * on-screen bounds (so the painting can grow out of it). With [calmMotion] it opens straight away.
 */
@Composable
private fun ApothecaryBottle(
    feeling: PharmacyFeeling,
    tint: Color,
    style: Int,
    readCount: Int,
    calmMotion: Boolean,
    width: Dp,
    onOpen: (Rect?) -> Unit,
) {
    val height = width * 1.34f
    val scope = rememberCoroutineScope()
    val pop = remember { Animatable(0f) }
    val busy = remember { booleanArrayOf(false) }
    val coords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val toScreen = rememberScreenRectOf()
    val density = LocalDensity.current
    val lift = with(density) { 6.dp.toPx() }
    val corkRise = with(density) { 11.dp.toPx() }
    // Where the body sits (fractions of the bottle's height): label centre and the cork's box.
    val labelBias = when (style) {
        0 -> 0.34f
        1 -> 0.30f
        else -> 0.42f
    }
    val corkW = width * (if (style == 2) 0.30f else 0.24f)
    val corkH = height * 0.13f
    val stateText = if (readCount <= 0) "New" else "$readCount read"

    fun popAndOpen() {
        if (busy[0]) return
        val rect = toScreen(coords[0])
        if (calmMotion) {
            onOpen(rect)
            return
        }
        busy[0] = true
        scope.launch {
            launch { pop.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium)) }
            delay(150L)
            onOpen(rect)
            delay(520L)
            pop.animateTo(0f, tween(durationMillis = 320, easing = FastOutSlowInEasing))
            busy[0] = false
        }
    }

    Box(
        Modifier
            .size(width = width, height = height)
            .onGloballyPositioned { coords[0] = it }
            .graphicsLayer {
                val p = pop.value
                val s = 1f + 0.06f * p
                scaleX = s
                scaleY = s
                translationY = -lift * p
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClickLabel = "Open " + feeling.label + " (" + stateText + ")"
            ) { popAndOpen() }
    ) {
        // The glass, its liquid and highlights (drawn once per size).
        Spacer(
            Modifier
                .fillMaxSize()
                .drawWithCache {
                    val w = size.width
                    val h = size.height
                    val body = Path()
                    val neck = Path()
                    val bodyTop: Float
                    val bodyBottom = h * 0.975f
                    when (style) {
                        0 -> {
                            val r = min(w * 0.45f, h * 0.33f)
                            val cy = bodyBottom - r
                            body.addOval(Rect(Offset(w * 0.5f, cy), r))
                            bodyTop = cy - r
                            val nw = w * 0.22f
                            neck.addRoundRect(
                                RoundRect(
                                    left = w * 0.5f - nw / 2f, top = h * 0.11f, right = w * 0.5f + nw / 2f, bottom = bodyTop + r * 0.3f,
                                    cornerRadius = CornerRadius(nw * 0.2f, nw * 0.2f)
                                )
                            )
                        }
                        1 -> {
                            val left = w * 0.17f
                            val right = w * 0.83f
                            bodyTop = h * 0.36f
                            val shoulder = h * 0.25f
                            val nw = w * 0.26f
                            body.moveTo(left, bodyTop)
                            body.quadraticBezierTo(left, shoulder, w * 0.5f - nw / 2f, shoulder - h * 0.01f)
                            body.lineTo(w * 0.5f + nw / 2f, shoulder - h * 0.01f)
                            body.quadraticBezierTo(right, shoulder, right, bodyTop)
                            body.lineTo(right, bodyBottom - w * 0.1f)
                            body.quadraticBezierTo(right, bodyBottom, right - w * 0.1f, bodyBottom)
                            body.lineTo(left + w * 0.1f, bodyBottom)
                            body.quadraticBezierTo(left, bodyBottom, left, bodyBottom - w * 0.1f)
                            body.close()
                            neck.addRoundRect(
                                RoundRect(
                                    left = w * 0.5f - nw / 2f, top = h * 0.11f, right = w * 0.5f + nw / 2f, bottom = shoulder + h * 0.02f,
                                    cornerRadius = CornerRadius(nw * 0.18f, nw * 0.18f)
                                )
                            )
                        }
                        else -> {
                            val left = w * 0.08f
                            val right = w * 0.92f
                            bodyTop = h * 0.40f
                            val nw = w * 0.36f
                            body.moveTo(left, bodyTop + h * 0.08f)
                            body.cubicTo(left, bodyTop - h * 0.02f, w * 0.3f, bodyTop - h * 0.05f, w * 0.5f, bodyTop - h * 0.05f)
                            body.cubicTo(w * 0.7f, bodyTop - h * 0.05f, right, bodyTop - h * 0.02f, right, bodyTop + h * 0.08f)
                            body.lineTo(right, bodyBottom - w * 0.14f)
                            body.quadraticBezierTo(right, bodyBottom, right - w * 0.14f, bodyBottom)
                            body.lineTo(left + w * 0.14f, bodyBottom)
                            body.quadraticBezierTo(left, bodyBottom, left, bodyBottom - w * 0.14f)
                            body.close()
                            neck.addRoundRect(
                                RoundRect(
                                    left = w * 0.5f - nw / 2f, top = h * 0.2f, right = w * 0.5f + nw / 2f, bottom = bodyTop,
                                    cornerRadius = CornerRadius(nw * 0.16f, nw * 0.16f)
                                )
                            )
                        }
                    }
                    val glassDeep = lerp(ShelfWoodBottom, tint, 0.38f)
                    val glassLit = lerp(ShelfWoodBottom, tint, 0.78f)
                    val glass = Brush.radialGradient(
                        0f to glassLit,
                        1f to glassDeep,
                        center = Offset(w * 0.38f, bodyTop + (bodyBottom - bodyTop) * 0.35f),
                        radius = w * 0.75f
                    )
                    val neckBrush = Brush.horizontalGradient(listOf(glassDeep, glassLit, glassDeep))
                    val liquidTop = bodyTop + (bodyBottom - bodyTop) * 0.42f
                    val liquid = Brush.verticalGradient(
                        listOf(lerp(tint, Color.White, 0.15f), lerp(tint, ShelfWoodBottom, 0.35f)),
                        startY = liquidTop,
                        endY = bodyBottom
                    )
                    val rim = Stroke(width = 1.dp.toPx())
                    onDrawBehind { // kt_check:ignore (CacheDrawScope member)
                        // Soft shadow on the plank.
                        drawOval(
                            Color(0xFF000000),
                            topLeft = Offset(w * 0.12f, h * 0.955f),
                            size = Size(w * 0.76f, h * 0.05f),
                            alpha = 0.38f
                        )
                        drawPath(neck, brush = neckBrush)
                        drawPath(body, brush = glass)
                        clipPath(body) {
                            drawRect(brush = liquid, topLeft = Offset(0f, liquidTop), size = Size(w, bodyBottom - liquidTop), alpha = 0.78f)
                            drawLine(lerp(tint, Color.White, 0.55f), Offset(0f, liquidTop), Offset(w, liquidTop), strokeWidth = 1.4f, alpha = 0.7f)
                            // Glass highlights: a long streak on the left, a small one on the right.
                            drawRoundRect(
                                Color(0xFFFFFFFF),
                                topLeft = Offset(w * 0.2f, bodyTop + (bodyBottom - bodyTop) * 0.12f),
                                size = Size(w * 0.055f, (bodyBottom - bodyTop) * 0.62f),
                                cornerRadius = CornerRadius(w * 0.03f, w * 0.03f),
                                alpha = 0.28f
                            )
                            drawRoundRect(
                                Color(0xFFFFFFFF),
                                topLeft = Offset(w * 0.74f, bodyTop + (bodyBottom - bodyTop) * 0.18f),
                                size = Size(w * 0.03f, (bodyBottom - bodyTop) * 0.22f),
                                cornerRadius = CornerRadius(w * 0.015f, w * 0.015f),
                                alpha = 0.18f
                            )
                        }
                        drawPath(body, Color(0xFFFFF1D2), alpha = 0.28f, style = rim)
                        drawPath(neck, Color(0xFFFFF1D2), alpha = 0.22f, style = rim)
                    }
                }
        )
        // The cork (or glass stopper): its own layer so it can pop up and tip.
        Spacer(
            Modifier
                .align(BiasAlignment(0f, -1f))
                .padding(top = height * (if (style == 2) 0.1f else 0.02f))
                .size(width = corkW, height = corkH)
                .graphicsLayer {
                    val p = pop.value
                    translationY = -corkRise * p
                    rotationZ = 14f * p
                }
                .drawWithCache {
                    val w = size.width
                    val h = size.height
                    val corkBrush = Brush.horizontalGradient(listOf(ShelfCorkDark, ShelfCorkLight, ShelfCorkDark))
                    val stopper = Brush.radialGradient(
                        0f to lerp(tint, Color.White, 0.45f),
                        1f to lerp(ShelfWoodBottom, tint, 0.6f),
                        center = Offset(w * 0.4f, h * 0.35f),
                        radius = w * 0.6f
                    )
                    onDrawBehind { // kt_check:ignore (CacheDrawScope member)
                        if (style == 2) {
                            drawCircle(brush = stopper, radius = min(w, h) * 0.5f, center = Offset(w * 0.5f, h * 0.48f))
                            drawCircle(Color(0xFFFFFFFF), radius = min(w, h) * 0.12f, center = Offset(w * 0.38f, h * 0.34f), alpha = 0.45f)
                        } else {
                            drawRoundRect(
                                brush = corkBrush,
                                topLeft = Offset(w * 0.06f, 0f),
                                size = Size(w * 0.88f, h),
                                cornerRadius = CornerRadius(w * 0.18f, w * 0.18f)
                            )
                            drawLine(ShelfCorkDark, Offset(w * 0.2f, h * 0.35f), Offset(w * 0.8f, h * 0.35f), strokeWidth = 1f, alpha = 0.5f)
                            drawLine(ShelfCorkDark, Offset(w * 0.2f, h * 0.68f), Offset(w * 0.8f, h * 0.68f), strokeWidth = 1f, alpha = 0.4f)
                        }
                    }
                }
        )
        // The paper label.
        val labelShape = RoundedCornerShape(3.dp)
        Box(
            Modifier
                .align(BiasAlignment(0f, labelBias))
                .width(width * 0.74f)
                .clip(labelShape)
                .background(ShelfLabelPaper)
                .border(0.8.dp, ShelfLabelEdge.copy(alpha = 0.75f), labelShape)
                .padding(horizontal = 4.dp, vertical = 5.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = feeling.label,
                color = ShelfLabelInk,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Medium,
                fontSize = if (width < 92.dp) 10.sp else 11.sp,
                lineHeight = if (width < 92.dp) 12.sp else 13.sp,
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
