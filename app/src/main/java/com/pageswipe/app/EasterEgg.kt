package com.pageswipe.app

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

// ---------------------------------------------------------------------------
// v3.0 Easter egg: "Designed by Himanshu (Ansh)".
//  - the PageSwipe wordmark in the top bar: tap it 5 times (or long-press it) for the ex-libris moment;
//  - a permanent foil-stamped signature (with the app version) at the bottom of the menu;
//  - the moment: a gold-foil ex-libris plate that unfolds, light sweeping across it, gentle gold dust,
//    a soft chime (silent and vibrate stay silent). Calm motion: shown at rest, no sweep or drift.
// No text shadows anywhere; the foil is a gradient clipped to the glyphs, so the text stays crisp.
// ---------------------------------------------------------------------------

const val DESIGNER_SIGNATURE = "Designed by Himanshu (Ansh)"

private val FoilGold = Color(0xFFD9B35F)
private val FoilCream = Color(0xFFF1E6CC)

/** Paints the content (text, lines) with a gold-foil gradient, keeping its exact shape. */
internal fun Modifier.goldFoil(base: Color): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        drawRect(
            brush = foilBrush(base, Offset.Zero, Offset(size.width, size.height)),
            blendMode = BlendMode.SrcIn
        )
    }

/** The installed version name ("3.0.0"), or "" if the system won't say. */
internal fun appVersionName(context: Context): String = runCatching {
    val pm = context.packageManager
    val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0L))
    } else {
        @Suppress("DEPRECATION")
        pm.getPackageInfo(context.packageName, 0)
    }
    info.versionName ?: ""
}.getOrDefault("")

// ---------------------------------------------------------------------------
// The wordmark (the secret door)
// ---------------------------------------------------------------------------

/** "Leafwhirl" in the top bar. Five quick taps, or a long press, call [onSecret]. */
@Composable
fun PageSwipeWordmark(
    palette: ThemePalette,
    fontSize: TextUnit,
    onSecret: () -> Unit,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    val latestSecret = rememberUpdatedState(onSecret)
    val taps = remember { mutableIntStateOf(0) }
    val lastTap = remember { mutableLongStateOf(0L) }
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(color = palette.primaryText)) { append("Leaf") }
            withStyle(SpanStyle(color = palette.accentGold)) { append("whirl") }
        },
        fontFamily = FontFamily.Serif,
        fontSize = fontSize,
        maxLines = 1,
        modifier = modifier.pointerInput(Unit) {
            detectTapGestures(
                onTap = {
                    val now = SystemClock.uptimeMillis()
                    taps.intValue = if (now - lastTap.longValue < 1600L) taps.intValue + 1 else 1
                    lastTap.longValue = now
                    if (taps.intValue >= 5) {
                        taps.intValue = 0
                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        latestSecret.value()
                    } else if (taps.intValue >= 3) {
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    }
                },
                onLongPress = {
                    taps.intValue = 0
                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    latestSecret.value()
                }
            )
        }
    )
}

// ---------------------------------------------------------------------------
// The signature at the bottom of the menu
// ---------------------------------------------------------------------------

/** A permanent, foil-stamped signature line with the app version. Tap it for the ex-libris moment. */
@Composable
fun DesignerSignatureMenuLine(palette: ThemePalette, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val version = remember(context) { appVersionName(context) }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClickLabel = "About Leafwhirl", onClick = onOpen)
            .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        FoilFleuron(color = palette.accentGold, width = 120.dp)
        Spacer(Modifier.height(6.dp))
        Text(
            if (version.isNotBlank()) "LEAFWHIRL · VERSION $version" else "LEAFWHIRL",
            fontSize = 9.sp,
            letterSpacing = 2.sp,
            color = palette.secondaryText,
            maxLines = 1,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(3.dp))
        Text(
            DESIGNER_SIGNATURE,
            fontFamily = FontFamily.Serif,
            fontStyle = FontStyle.Italic,
            fontSize = 15.sp,
            lineHeight = 19.sp,
            color = palette.accentGold,
            textAlign = TextAlign.Center,
            maxLines = 2,
            modifier = Modifier.goldFoil(palette.accentGold)
        )
    }
}

/** A hairline – diamond – hairline ornament in foil. */
@Composable
private fun FoilFleuron(color: Color, width: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(width = width, height = 8.dp)) {
        val cy = size.height / 2f
        val cx = size.width / 2f
        val d = 3.2f * density
        val line = foilBrush(color, Offset.Zero, Offset(size.width, 0f))
        drawLine(line, Offset(0f, cy), Offset(cx - d * 2.2f, cy), strokeWidth = 0.9f * density, cap = StrokeCap.Round)
        drawLine(line, Offset(cx + d * 2.2f, cy), Offset(size.width, cy), strokeWidth = 0.9f * density, cap = StrokeCap.Round)
        val diamond = androidx.compose.ui.graphics.Path().apply {
            moveTo(cx, cy - d)
            lineTo(cx + d, cy)
            lineTo(cx, cy + d)
            lineTo(cx - d, cy)
            close()
        }
        drawPath(diamond, line)
    }
}

// ---------------------------------------------------------------------------
// The full-screen moment
// ---------------------------------------------------------------------------

private class DustMote(val x: Float, val y: Float, val speed: Float, val radiusDp: Float, val alpha: Float, val phase: Float)

private fun stage(p: Float, from: Float, to: Float): Float = ((p - from) / (to - from)).coerceIn(0f, 1f)

private fun easeOut(x: Float): Float = 1f - (1f - x) * (1f - x) * (1f - x)

@Composable
fun DesignerSignatureMoment(palette: ThemePalette, calmMotion: Boolean, onDismiss: () -> Unit) {
    val context = LocalContext.current
    FoldSafeDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        val progress = remember { Animatable(if (calmMotion) 1f else 0f) }
        LaunchedEffect(Unit) {
            if (!calmMotion) progress.animateTo(1f, tween(durationMillis = 3200, easing = LinearEasing))
        }
        LaunchedEffect(Unit) {
            delay(if (calmMotion) 200L else 1100L)
            SoftChime.play(context)
        }
        val dust: State<Float>? = if (!calmMotion) {
            rememberInfiniteTransition(label = "signatureDust").animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(durationMillis = 18000, easing = LinearEasing)),
                label = "signatureDustT"
            )
        } else {
            null
        }
        val motes = remember {
            val rnd = Random(1729)
            List(34) {
                DustMote(
                    x = rnd.nextFloat(),
                    y = rnd.nextFloat(),
                    speed = 0.35f + rnd.nextFloat() * 0.65f,
                    radiusDp = 0.7f + rnd.nextFloat() * 1.5f,
                    alpha = 0.12f + rnd.nextFloat() * 0.30f,
                    phase = rnd.nextFloat()
                )
            }
        }
        val backTop = lerp(palette.outerBackdrop, Color.Black, 0.78f)
        val backBottom = lerp(palette.bookCoverFrame, Color.Black, 0.82f)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(backTop, Color(0xFF070605), backBottom)))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClickLabel = "Close",
                    onClick = onDismiss
                ),
            contentAlignment = Alignment.Center
        ) {
            // Warm glow behind the plate, then the drifting gold dust (soft round motes, no glints).
            Spacer(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithCache {
                        // Built once per size: the dust runs every frame, so nothing is allocated per frame.
                        val c = Offset(size.width / 2f, size.height / 2f)
                        val r = min(size.width, size.height) * 0.75f
                        val glow = if (r > 0f) {
                            Brush.radialGradient(listOf(FoilGold.copy(alpha = 0.16f), Color.Transparent), center = c, radius = r)
                        } else {
                            null
                        }
                        onDrawBehind { // kt_check:ignore (CacheDrawScope member)
                            drawSignatureDust(progress.value, dust?.value ?: 0f, motes, glow, c, r)
                        }
                    }
            )

            BoxWithConstraints(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                // v3.4: the plate keeps its proportions everywhere; a short window (phone held sideways) shows it
                // whole, scaled down to fit above the hint, instead of squashing its engraved layout.
                val plateW = min(maxWidth.value * 0.84f, 380f).dp
                val plateH = (plateW.value * 1.34f).dp
                val roomH = if (maxHeight < 560.dp) maxHeight.value - 72f else maxHeight.value * 0.86f
                val plateScale = (roomH / plateH.value).coerceIn(0.45f, 1f)
                Box(
                    modifier = Modifier
                        .requiredSize(width = plateW, height = plateH)
                        .graphicsLayer {
                            scaleX = plateScale
                            scaleY = plateScale
                            val u = easeOut(stage(progress.value, 0f, 0.34f))
                            rotationX = 78f * (1f - u)
                            alpha = (u * 2.5f).coerceAtMost(1f)
                            cameraDistance = 18f * density
                            compositingStrategy = CompositingStrategy.Offscreen
                        }
                        .drawWithCache {
                            // The light band is built once, centred on x = 0, and slid across with a translate.
                            val band = 0.28f * size.width
                            val sweep = Brush.linearGradient(
                                0f to Color.Transparent,
                                0.5f to Color(0xFFFFF4D6).copy(alpha = 0.30f),
                                1f to Color.Transparent,
                                start = Offset(-band, 0f),
                                end = Offset(band, size.height * 0.45f)
                            )
                            onDrawWithContent { // kt_check:ignore (CacheDrawScope member)
                                drawContent()
                                val s = stage(progress.value, 0.30f, 0.82f)
                                if (s > 0f && s < 1f) {
                                    val bandX = -0.6f * size.width + s * 2.2f * size.width
                                    translate(left = bandX) {
                                        drawRect(
                                            brush = sweep,
                                            topLeft = Offset(-bandX, 0f),
                                            size = size,
                                            blendMode = BlendMode.SrcAtop
                                        )
                                    }
                                }
                            }
                        }
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) { drawExLibrisPlate() }
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 26.dp, end = 26.dp, top = plateH * 0.25f, bottom = 26.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Top
                    ) {
                        Text(
                            "EX LIBRIS",
                            fontSize = 10.sp,
                            letterSpacing = 5.sp,
                            fontWeight = FontWeight.Medium,
                            color = FoilCream.copy(alpha = 0.78f),
                            maxLines = 1,
                            modifier = Modifier.graphicsLayer { alpha = stage(progress.value, 0.36f, 0.50f) }
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Leafwhirl",
                            fontFamily = FontFamily.Serif,
                            fontSize = 32.sp,
                            lineHeight = 38.sp,
                            color = FoilGold,
                            maxLines = 1,
                            modifier = Modifier
                                .graphicsLayer { alpha = stage(progress.value, 0.40f, 0.56f) }
                                .goldFoil(FoilGold)
                        )
                        Spacer(Modifier.height(10.dp))
                        FoilFleuron(
                            color = FoilGold,
                            width = 140.dp,
                            modifier = Modifier.graphicsLayer { alpha = stage(progress.value, 0.48f, 0.62f) }
                        )
                        Spacer(Modifier.height(12.dp))
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.graphicsLayer {
                                val a = stage(progress.value, 0.54f, 0.74f)
                                alpha = a
                                translationY = (1f - easeOut(a)) * 10f * density
                            }
                        ) {
                            Text(
                                "Designed by",
                                fontFamily = FontFamily.Serif,
                                fontStyle = FontStyle.Italic,
                                fontSize = 19.sp,
                                lineHeight = 24.sp,
                                color = FoilCream,
                                maxLines = 1
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                "Himanshu (Ansh)",
                                fontFamily = FontFamily.Serif,
                                fontSize = 30.sp,
                                lineHeight = 36.sp,
                                color = FoilGold,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                modifier = Modifier.goldFoil(FoilGold)
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        FoilFleuron(
                            color = FoilGold,
                            width = 90.dp,
                            modifier = Modifier.graphicsLayer { alpha = stage(progress.value, 0.66f, 0.80f) }
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "Made with love for readers",
                            fontFamily = FontFamily.Serif,
                            fontStyle = FontStyle.Italic,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            color = FoilCream.copy(alpha = 0.82f),
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            modifier = Modifier.graphicsLayer { alpha = stage(progress.value, 0.72f, 0.90f) }
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = if (LocalScreenShape.current.height == HeightClass.COMPACT) 14.dp else 56.dp)
                    .graphicsLayer { alpha = 0.7f * stage(progress.value, 0.88f, 1f) },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Tap anywhere to close",
                    fontSize = 11.sp,
                    letterSpacing = 1.sp,
                    color = FoilCream.copy(alpha = 0.8f),
                    maxLines = 1
                )
            }
        }
    }
}

/** The warm glow behind the plate and the drifting gold dust (soft round motes, no glints). */
private fun DrawScope.drawSignatureDust(p: Float, t: Float, motes: List<DustMote>, glow: Brush?, c: Offset, r: Float) {
    val glowIn = easeOut(stage(p, 0.05f, 0.5f))
    if (glow != null && glowIn > 0f) drawCircle(brush = glow, radius = r, center = c, alpha = glowIn)
    val dustIn = stage(p, 0.2f, 0.7f)
    if (dustIn <= 0f) return
    for (m in motes) {
        var y = (m.y - t * m.speed) % 1f
        if (y < 0f) y += 1f
        val x = m.x + 0.012f * sin(2f * PI.toFloat() * (t * 3f + m.phase))
        val edge = min(y, 1f - y).coerceIn(0f, 0.12f) / 0.12f
        drawCircle(
            FoilGold,
            radius = m.radiusDp * density,
            center = Offset(x * size.width, y * size.height),
            alpha = (m.alpha * dustIn * edge).coerceIn(0f, 1f)
        )
    }
}

/** The plate: black lacquer, a double foil border, Art Deco corner fans and a sunburst over an open book. */
private fun DrawScope.drawExLibrisPlate() {
    val d = density
    val w = size.width
    val h = size.height
    val corner = 18f * d
    drawRoundRect(
        brush = Brush.verticalGradient(listOf(Color(0xFF1D1813), Color(0xFF120F0B), Color(0xFF0C0A08))),
        cornerRadius = CornerRadius(corner, corner)
    )
    val foil = foilBrush(FoilGold, Offset.Zero, Offset(w, h))
    // Double border.
    drawRoundRect(
        brush = foil,
        topLeft = Offset(1.4f * d, 1.4f * d),
        size = Size(w - 2.8f * d, h - 2.8f * d),
        cornerRadius = CornerRadius(corner, corner),
        style = Stroke(width = 2.2f * d)
    )
    val inset = 11f * d
    drawRoundRect(
        brush = foil,
        topLeft = Offset(inset, inset),
        size = Size(w - 2f * inset, h - 2f * inset),
        cornerRadius = CornerRadius(8f * d, 8f * d),
        style = Stroke(width = 0.9f * d)
    )
    // Corner fans: three quarter arcs in each inner corner.
    val fan = listOf(9f, 14f, 19f)
    val corners = listOf(
        Triple(Offset(inset, inset), 0f, 90f),
        Triple(Offset(w - inset, inset), 90f, 90f),
        Triple(Offset(w - inset, h - inset), 180f, 90f),
        Triple(Offset(inset, h - inset), 270f, 90f)
    )
    for ((c, start, sweep) in corners) {
        for (rd in fan) {
            val r = rd * d
            drawArc(
                brush = foil,
                startAngle = start,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = Offset(c.x - r, c.y - r),
                size = Size(2f * r, 2f * r),
                style = Stroke(width = 0.8f * d),
                alpha = 0.75f
            )
        }
    }
    // Sunburst rising behind an open book, in the top quarter.
    val bookY = h * 0.19f
    val cx = w / 2f
    val rays = 17
    for (i in 0 until rays) {
        val a = PI.toFloat() * (1.08f + 0.84f * i / (rays - 1))
        val r1 = 15f * d
        val r2 = (if (i % 2 == 0) 40f else 31f) * d
        drawLine(
            brush = foil,
            start = Offset(cx + cos(a) * r1, bookY + sin(a) * r1),
            end = Offset(cx + cos(a) * r2, bookY + sin(a) * r2),
            strokeWidth = (if (i % 2 == 0) 1.1f else 0.7f) * d,
            cap = StrokeCap.Round,
            alpha = 0.8f
        )
    }
    // The open book: two curved pages and a spine.
    val pageW = 17f * d
    val left = androidx.compose.ui.graphics.Path().apply {
        moveTo(cx, bookY + 7f * d)
        cubicTo(cx - pageW * 0.4f, bookY + 1f * d, cx - pageW * 0.8f, bookY + 1f * d, cx - pageW, bookY + 4f * d)
        lineTo(cx - pageW, bookY - 7f * d)
        cubicTo(cx - pageW * 0.8f, bookY - 10f * d, cx - pageW * 0.4f, bookY - 10f * d, cx, bookY - 4f * d)
        close()
    }
    val right = androidx.compose.ui.graphics.Path().apply {
        moveTo(cx, bookY + 7f * d)
        cubicTo(cx + pageW * 0.4f, bookY + 1f * d, cx + pageW * 0.8f, bookY + 1f * d, cx + pageW, bookY + 4f * d)
        lineTo(cx + pageW, bookY - 7f * d)
        cubicTo(cx + pageW * 0.8f, bookY - 10f * d, cx + pageW * 0.4f, bookY - 10f * d, cx, bookY - 4f * d)
        close()
    }
    drawPath(left, Color(0xFF120F0B))
    drawPath(right, Color(0xFF120F0B))
    drawPath(left, foil, style = Stroke(width = 1.2f * d))
    drawPath(right, foil, style = Stroke(width = 1.2f * d))
    drawLine(foil, Offset(cx, bookY - 4f * d), Offset(cx, bookY + 7f * d), strokeWidth = 1.2f * d)
    // A fine rule under the plate's text block.
    drawLine(
        foil,
        Offset(w * 0.30f, h - 30f * d),
        Offset(w * 0.70f, h - 30f * d),
        strokeWidth = 0.8f * d,
        alpha = 0.6f
    )
}
