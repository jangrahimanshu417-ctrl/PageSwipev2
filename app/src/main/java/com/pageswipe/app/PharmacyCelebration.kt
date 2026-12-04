package com.pageswipe.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindowProvider
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/*
 * Book Pharmacy "Yes, thanks" celebration (v2.8.2).
 *
 * A full-screen, hand-painted nature scene matched to the feeling the reader came in with. It builds in (~1 s),
 * lives for a few seconds, shows "You can come here anytime you want." and fades away (~1.2 s), ~6 s in all.
 * A tap anywhere skips to the fade. Everything is drawn on one Canvas from one frame clock; particle data is
 * precomputed from a seeded Random, so a frame allocates almost nothing. Paths are always built in pixel
 * coordinates (never drawn under a scale transform) so they stay crisp on every renderer.
 * With calmMotion the scene is a still, softly opening bloom with the same words and fade.
 */

private const val CEL_IN = 0.55f
private const val CEL_FADE_AT = 4.8f
private const val CEL_FADE = 1.2f
private const val CEL_TEXT_Y = 0.31f
private const val CEL_N = 150
private const val CEL_TAU = 6.2831855f
private const val CEL_PI = 3.1415927f
private const val CEL_DEG = 0.017453292f

private const val CEL_ROUND = 0
private const val CEL_POINTED = 1
private const val CEL_NOTCHED = 2
private const val CEL_PLUME = 3

/** Peacock train rows, outermost first: feather count, length (body units), spread factor, eye radius. */
private val CEL_ROW_COUNT = intArrayOf(23, 17, 13)
private val CEL_ROW_LEN = floatArrayOf(0.62f, 0.47f, 0.33f)
private val CEL_ROW_SPREAD = floatArrayOf(1f, 0.93f, 0.84f)
private val CEL_ROW_EYE = floatArrayOf(0.052f, 0.046f, 0.04f)

/** Lotus pond, back to front: x, depth in the pond (0..1), size, bloom delay (-1 = lily pad only). */
private val CEL_POND = floatArrayOf(
    0.40f, 0.10f, 0.60f, -1f,
    0.73f, 0.18f, 0.75f, 0.9f,
    0.22f, 0.30f, 0.90f, 0.5f,
    0.92f, 0.34f, 0.80f, -1f,
    0.55f, 0.50f, 1.15f, 1.2f,
    0.36f, 0.68f, 1.10f, -1f,
    0.86f, 0.72f, 1.30f, 1.6f,
    0.16f, 0.84f, 1.45f, 2.0f,
    0.64f, 0.93f, 1.40f, -1f,
)

/** Order in which the songbirds land on the branch (middle first, then outwards). */
private val CEL_ARRIVAL = intArrayOf(7, 5, 1, 3, 0, 2, 4, 6, 8)

private enum class CelebrationScene(
    val night: Boolean,
    val ink: Color,
    val top: Color,
    val bottom: Color,
    val bloom: Color,
    val heart: Color,
) {
    LOTUS_POND(false, Color(0xFF2E2418), Color(0xFF9DB7C9), Color(0xFFF1DCD2), Color(0xFFF0A9BC), Color(0xFFE9C46A)),
    CLOUDS_PART(false, Color(0xFF2E2418), Color(0xFF8DB7DD), Color(0xFFF6E7C0), Color(0xFFF2C14E), Color(0xFF9A6A2A)),
    MOONLIT(true, Color(0xFFF7EBD2), Color(0xFF0F1631), Color(0xFF34406A), Color(0xFFF4E9C8), Color(0xFFE7D58F)),
    BIRDS_HOME(false, Color(0xFF2E2418), Color(0xFFA8C6E0), Color(0xFFF6D9B0), Color(0xFFF5F0E6), Color(0xFFE3B341)),
    PETAL_SHOWER(false, Color(0xFF3A2228), Color(0xFFC9A9C6), Color(0xFFF7E1D3), Color(0xFFE8A0A8), Color(0xFFB44C5E)),
    LANTERN_SUNRISE(true, Color(0xFFF7EBD2), Color(0xFF3A4170), Color(0xFFF2C9A4), Color(0xFFF6DDE3), Color(0xFFE9B46A)),
    RAINBOW(false, Color(0xFF22303A), Color(0xFF9CC7DF), Color(0xFFEAF4E8), Color(0xFF8FB5D9), Color(0xFFF2D57A)),
    PEACOCK(false, Color(0xFF2E2418), Color(0xFF8FB3D6), Color(0xFFFBE8C2), Color(0xFF3E79B8), Color(0xFFD9B44A)),
    GARDEN_DOOR(false, Color(0xFF2E2418), Color(0xFFBFD4E4), Color(0xFFF3E6CC), Color(0xFFF2B5A0), Color(0xFFE9C46A)),
    WINDSWEPT_SHORE(false, Color(0xFF22303A), Color(0xFF9EC0DA), Color(0xFFF4E2C2), Color(0xFFF7F4EE), Color(0xFFE3B341));

    companion object {
        fun forKey(key: String): CelebrationScene = when (key) {
            "anxious" -> LOTUS_POND
            "overwhelmed" -> CLOUDS_PART
            "sleepless" -> MOONLIT
            "lonely" -> BIRDS_HOME
            "heartbroken" -> PETAL_SHOWER
            "grieving" -> LANTERN_SUNRISE
            "angry" -> RAINBOW
            "unmotivated" -> PEACOCK
            "stuck" -> GARDEN_DOOR
            "restless" -> WINDSWEPT_SHORE
            else -> CLOUDS_PART
        }
    }
}

/** A tiny moving frame: origin + direction (0° = up, clockwise), used to build rotated shapes in pixels. */
private class CelFrame {
    var ox = 0f
    var oy = 0f
    var ux = 0f
    var uy = -1f
    var vx = 1f
    var vy = 0f

    fun set(x: Float, y: Float, deg: Float) {
        val a = deg * CEL_DEG
        val s = sin(a)
        val c = cos(a)
        ox = x
        oy = y
        ux = s
        uy = -c
        vx = c
        vy = s
    }

    /** Pixel x of the point [l] along the direction and [c] to its right. */
    fun x(l: Float, c: Float): Float = ox + ux * l + vx * c

    fun y(l: Float, c: Float): Float = oy + uy * l + vy * c
}

/** Seeded particle data, scratch paths and unit-space gradient brushes, made once per celebration. */
private class CelebrationKit(seed: Int) {
    val rx = FloatArray(CEL_N)
    val ry = FloatArray(CEL_N)
    val rs = FloatArray(CEL_N)
    val rp = FloatArray(CEL_N)
    val rv = FloatArray(CEL_N)
    val rc = FloatArray(CEL_N)
    val byDepth: IntArray
    val path = Path()
    val path2 = Path()
    val path3 = Path()
    val frame = CelFrame()
    val warmGlow: Brush = celUnitRadial(Color(0xFFFFE3AE), 0.9f)
    val coolGlow: Brush = celUnitRadial(Color(0xFFE6ECFF), 0.55f)
    val roseGlow: Brush = celUnitRadial(Color(0xFFF9CFD6), 0.8f)
    val lightVeil: Brush = celUnitRadial(Color(0xFFFBF4E6), 0.78f)
    val darkVeil: Brush = celUnitRadial(Color(0xFF0C1226), 0.5f)
    val eyeBrush: Brush = Brush.radialGradient(
        0.00f to Color(0xFF14235C),
        0.30f to Color(0xFF1D4FA3),
        0.44f to Color(0xFF1C7E8E),
        0.58f to Color(0xFF3C9A6B),
        0.70f to Color(0xFFD2AE55),
        0.84f to Color(0xFF8C6B32),
        0.93f to Color(0xFF4F7C3F),
        1.00f to Color(0x004F7C3F),
        center = Offset.Zero,
        radius = 1f
    )
    val bodyBrush: Brush = Brush.radialGradient(
        0f to Color(0xFF3E86D6),
        0.55f to Color(0xFF1F55A8),
        1f to Color(0xFF15336E),
        center = Offset(-0.03f, -0.04f),
        radius = 0.15f
    )

    init {
        val r = Random(seed)
        for (i in 0 until CEL_N) {
            rx[i] = r.nextFloat()
            ry[i] = r.nextFloat()
            rs[i] = r.nextFloat()
            rp[i] = r.nextFloat()
            rv[i] = r.nextFloat()
            rc[i] = r.nextFloat()
        }
        byDepth = (0 until CEL_N).sortedBy { ry[it] }.toIntArray()
    }
}

private fun celUnitRadial(color: Color, core: Float): Brush = Brush.radialGradient(
    0f to color.copy(alpha = core),
    0.4f to color.copy(alpha = core * 0.42f),
    1f to color.copy(alpha = 0f),
    center = Offset.Zero,
    radius = 1f
)

// ---------------------------------------------------------------------------------------------------------------
// The composable
// ---------------------------------------------------------------------------------------------------------------

/**
 * Full-screen celebration for the feeling [moodKey]. [onCovered] fires once the scene fully covers what was under
 * it; [onFinished] fires after the fade-out. Put it last inside a full-size Box so it draws above everything.
 */
@Composable
internal fun PharmacyCelebration(
    moodKey: String,
    calmMotion: Boolean,
    onCovered: () -> Unit,
    onFinished: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scene = remember(moodKey) { CelebrationScene.forKey(moodKey) }
    val kit = remember(moodKey) { CelebrationKit(4049 + moodKey.hashCode()) }
    val clock = remember { mutableFloatStateOf(0f) }
    val fadeAt = remember { floatArrayOf(CEL_FADE_AT) }
    val latestCovered by rememberUpdatedState(onCovered)
    val latestFinished by rememberUpdatedState(onFinished)
    val rise = with(LocalDensity.current) { 16.dp.toPx() }

    LaunchedEffect(Unit) {
        launch { SoftChime.play(context) }
        var start = -1L
        var covered = false
        while (true) {
            val now = withFrameNanos { it }
            if (start < 0L) start = now
            val sec = (now - start) / 1_000_000_000f
            clock.floatValue = sec
            if (!covered && sec >= CEL_IN && sec < fadeAt[0]) {
                covered = true
                // The scene is opaque now: drop the dialog's dim so the fade-out reveals the app as it is.
                runCatching { (view.parent as? DialogWindowProvider)?.window?.setDimAmount(0f) }
                latestCovered()
            }
            if (sec >= fadeAt[0] + CEL_FADE) break
        }
        latestFinished()
    }

    val ink = scene.ink
    val glow = Shadow(
        color = if (scene.night) Color(0xAA000000) else Color(0xCCFFF8EA),
        offset = Offset(0f, 1f),
        blurRadius = 14f
    )
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = celMaster(clock.floatValue, fadeAt[0]) }
            .pointerInput(Unit) {
                detectTapGestures(onTap = {
                    val now = clock.floatValue
                    if (now < fadeAt[0]) fadeAt[0] = now
                })
            }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val t = clock.floatValue
            if (calmMotion) celCalmScene(scene, t, kit) else celScene(scene, t, kit)
            val veil = celSmooth((t - 0.7f) / 1.1f)
            celGlow(
                if (scene.night) kit.darkVeil else kit.lightVeil,
                size.width * 0.5f, size.height * CEL_TEXT_Y,
                size.width * 0.7f, size.height * 0.17f,
                veil
            )
        }
        Column(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 30.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.fillMaxHeight(0.235f))
            Text(
                text = "Glad you feel lighter.",
                color = ink.copy(alpha = 0.88f),
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                fontSize = 17.sp,
                textAlign = TextAlign.Center,
                style = TextStyle(shadow = glow),
                modifier = Modifier.graphicsLayer {
                    val r = celSmooth((clock.floatValue - 0.9f) / 0.8f)
                    alpha = r
                    translationY = (1f - r) * rise * 0.6f
                }
            )
            Spacer(Modifier.height(14.dp))
            Box(
                Modifier
                    .width(54.dp)
                    .height(1.dp)
                    .graphicsLayer {
                        val r = celSmooth((clock.floatValue - 1.2f) / 0.9f)
                        alpha = r
                        scaleX = 0.2f + 0.8f * r
                    }
                    .background(ink.copy(alpha = 0.5f))
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = "You can come here anytime you want.",
                color = ink,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Medium,
                fontSize = 30.sp,
                lineHeight = 38.sp,
                textAlign = TextAlign.Center,
                style = TextStyle(shadow = glow),
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .graphicsLayer {
                        val r = celSmooth((clock.floatValue - 1.35f) / 1.0f)
                        alpha = r
                        translationY = (1f - r) * rise
                    }
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Timing helpers
// ---------------------------------------------------------------------------------------------------------------

private fun celClamp(x: Float): Float = if (x < 0f) 0f else if (x > 1f) 1f else x

private fun celSeg(t: Float, a: Float, b: Float): Float = celClamp((t - a) / (b - a))

private fun celSmooth(x: Float): Float {
    val c = celClamp(x)
    return c * c * (3f - 2f * c)
}

private fun celEaseOut(x: Float): Float {
    val c = 1f - celClamp(x)
    return 1f - c * c * c
}

/** Ease-out with a gentle (~7 %) overshoot that settles: a soft spring. */
private fun celSpring(x: Float): Float {
    if (x <= 0f) return 0f
    if (x >= 1f) return 1f
    val m = x - 1f
    return 1f + 2.4f * m * m * m + 1.4f * m * m
}

private fun celMix(a: Float, b: Float, f: Float): Float = a + (b - a) * f

private fun celFrac(x: Float): Float = x - floor(x)

private fun celBez(a: Float, b: Float, c: Float, d: Float, s: Float): Float {
    val m = 1f - s
    return m * m * m * a + 3f * m * m * s * b + 3f * m * s * s * c + s * s * s * d
}

/** Distance travelled by something whose speed eases from 1 to [rest] between [a] and [b] seconds. */
private fun celTravel(t: Float, a: Float, b: Float, rest: Float): Float {
    val eased = when {
        t <= a -> t
        t >= b -> a + (b - a) * 0.5f
        else -> {
            val x = (t - a) / (b - a)
            a + (b - a) * (x - x * x * x + x * x * x * x * 0.5f)
        }
    }
    return rest * t + (1f - rest) * eased
}

private fun celMaster(t: Float, fadeAt: Float): Float =
    celSmooth(t / CEL_IN) * (1f - celSmooth((t - fadeAt) / CEL_FADE))

// ---------------------------------------------------------------------------------------------------------------
// Shared painting blocks
// ---------------------------------------------------------------------------------------------------------------

/** Builds a petal / leaf / plume outline from the frame origin along its direction, in pixels. */
private fun celPetal(p: Path, f: CelFrame, len: Float, wid: Float, shape: Int) {
    val hw = wid * 0.5f
    p.reset()
    p.moveTo(f.x(0f, 0f), f.y(0f, 0f))
    when (shape) {
        CEL_ROUND -> {
            p.cubicTo(f.x(len * 0.10f, -hw * 1.25f), f.y(len * 0.10f, -hw * 1.25f), f.x(len * 0.95f, -hw * 1.15f), f.y(len * 0.95f, -hw * 1.15f), f.x(len, 0f), f.y(len, 0f))
            p.cubicTo(f.x(len * 0.95f, hw * 1.15f), f.y(len * 0.95f, hw * 1.15f), f.x(len * 0.10f, hw * 1.25f), f.y(len * 0.10f, hw * 1.25f), f.x(0f, 0f), f.y(0f, 0f))
        }
        CEL_POINTED -> {
            p.cubicTo(f.x(len * 0.25f, -hw * 1.3f), f.y(len * 0.25f, -hw * 1.3f), f.x(len * 0.70f, -hw * 0.9f), f.y(len * 0.70f, -hw * 0.9f), f.x(len, 0f), f.y(len, 0f))
            p.cubicTo(f.x(len * 0.70f, hw * 0.9f), f.y(len * 0.70f, hw * 0.9f), f.x(len * 0.25f, hw * 1.3f), f.y(len * 0.25f, hw * 1.3f), f.x(0f, 0f), f.y(0f, 0f))
        }
        CEL_NOTCHED -> {
            p.cubicTo(f.x(len * 0.12f, -hw * 1.3f), f.y(len * 0.12f, -hw * 1.3f), f.x(len * 0.92f, -hw * 1.2f), f.y(len * 0.92f, -hw * 1.2f), f.x(len * 0.97f, -hw * 0.3f), f.y(len * 0.97f, -hw * 0.3f))
            p.lineTo(f.x(len * 0.86f, 0f), f.y(len * 0.86f, 0f))
            p.lineTo(f.x(len * 0.97f, hw * 0.3f), f.y(len * 0.97f, hw * 0.3f))
            p.cubicTo(f.x(len * 0.92f, hw * 1.2f), f.y(len * 0.92f, hw * 1.2f), f.x(len * 0.12f, hw * 1.3f), f.y(len * 0.12f, hw * 1.3f), f.x(0f, 0f), f.y(0f, 0f))
        }
        else -> {
            p.cubicTo(f.x(len * 0.45f, -hw * 0.3f), f.y(len * 0.45f, -hw * 0.3f), f.x(len * 0.72f, -hw * 1.35f), f.y(len * 0.72f, -hw * 1.35f), f.x(len * 0.93f, -hw * 0.8f), f.y(len * 0.93f, -hw * 0.8f))
            p.cubicTo(f.x(len * 1.02f, -hw * 0.45f), f.y(len * 1.02f, -hw * 0.45f), f.x(len * 1.02f, hw * 0.45f), f.y(len * 1.02f, hw * 0.45f), f.x(len * 0.93f, hw * 0.8f), f.y(len * 0.93f, hw * 0.8f))
            p.cubicTo(f.x(len * 0.72f, hw * 1.35f), f.y(len * 0.72f, hw * 1.35f), f.x(len * 0.45f, hw * 0.3f), f.y(len * 0.45f, hw * 0.3f), f.x(0f, 0f), f.y(0f, 0f))
        }
    }
    p.close()
}

private fun DrawScope.celSky(top: Color, mid: Color, bottom: Color, midStop: Float) {
    drawRect(brush = Brush.verticalGradient(0f to top, midStop to mid, 1f to bottom))
}

private fun DrawScope.celBand(y0: Float, y1: Float, top: Color, bottom: Color) {
    if (y1 <= y0) return
    drawRect(
        brush = Brush.verticalGradient(listOf(top, bottom), startY = y0, endY = y1),
        topLeft = Offset(0f, y0),
        size = Size(size.width, y1 - y0)
    )
}

/** A soft glow: a unit radial brush stretched to [rx] × [ry] around (x, y). */
private fun DrawScope.celGlow(brush: Brush, x: Float, y: Float, rx: Float, ry: Float, alpha: Float) {
    if (alpha <= 0.004f || rx < 1f || ry < 1f) return
    withTransform({
        translate(x, y)
        scale(rx, ry, Offset.Zero)
    }) {
        drawCircle(brush = brush, radius = 1f, center = Offset.Zero, alpha = celClamp(alpha))
    }
}

/** Rolling hills across the whole width, filled to the bottom. */
private fun DrawScope.celHill(p: Path, baseY: Float, amp: Float, phase: Float, color: Color) {
    val w = size.width
    val h = size.height
    p.reset()
    p.moveTo(0f, h)
    var px = 0f
    var py = baseY + amp * sin(phase)
    p.lineTo(px, py)
    for (i in 1..5) {
        val x = w * i / 5f
        val y = baseY + amp * sin(phase + i * 1.9f)
        val dx = (x - px) * 0.5f
        p.cubicTo(px + dx, py, x - dx, y, x, y)
        px = x
        py = y
    }
    p.lineTo(w, h)
    p.close()
    drawPath(p, color)
}

/** Soft sunbeams fanning from (cx, cy) between two angles (0° = right, 90° = down). */
private fun DrawScope.celRays(p: Path, cx: Float, cy: Float, len: Float, fromDeg: Float, toDeg: Float, count: Int, halfWidthDeg: Float, color: Color, alpha: Float) {
    if (alpha <= 0.005f) return
    p.reset()
    for (i in 0 until count) {
        val mid = fromDeg + (toDeg - fromDeg) * (i + 0.5f) / count
        val a0 = (mid - halfWidthDeg) * CEL_DEG
        val a1 = (mid + halfWidthDeg) * CEL_DEG
        p.moveTo(cx, cy)
        p.lineTo(cx + cos(a0) * len, cy + sin(a0) * len)
        p.lineTo(cx + cos(a1) * len, cy + sin(a1) * len)
        p.close()
    }
    drawPath(
        p,
        brush = Brush.radialGradient(0f to color, 1f to color.copy(alpha = 0f), center = Offset(cx, cy), radius = len),
        alpha = celClamp(alpha)
    )
}

/** A painterly cloud of overlapping puffs (opaque; fade it by colour, not alpha). */
private fun DrawScope.celCloud(x: Float, y: Float, s: Float, color: Color, shade: Color) {
    drawOval(shade, topLeft = Offset(x - 1.0f * s, y - 0.02f * s), size = Size(2.0f * s, 0.42f * s))
    drawCircle(color, radius = 0.42f * s, center = Offset(x - 0.55f * s, y + 0.0f * s))
    drawCircle(color, radius = 0.56f * s, center = Offset(x - 0.12f * s, y - 0.2f * s))
    drawCircle(color, radius = 0.48f * s, center = Offset(x + 0.38f * s, y - 0.1f * s))
    drawCircle(color, radius = 0.34f * s, center = Offset(x + 0.8f * s, y + 0.04f * s))
    drawOval(color, topLeft = Offset(x - 0.95f * s, y - 0.06f * s), size = Size(1.95f * s, 0.34f * s))
}

/** A small field flower seen from above: five round petals and a heart. [kind] picks the species. */
private fun DrawScope.celWildflower(x: Float, y: Float, r: Float, kind: Float, phase: Float) {
    if (r < 0.6f) return
    val petal: Color
    val heart: Color
    when {
        kind < 0.22f -> {
            petal = Color(0xFFD9684F)
            heart = Color(0xFF3B2A2A)
        }
        kind < 0.42f -> {
            petal = Color(0xFF7193CF)
            heart = Color(0xFFF0E2B0)
        }
        kind < 0.62f -> {
            petal = Color(0xFFEBC34F)
            heart = Color(0xFFB07A28)
        }
        kind < 0.84f -> {
            petal = Color(0xFFF7F2E8)
            heart = Color(0xFFE2B240)
        }
        else -> {
            petal = Color(0xFFAE90CF)
            heart = Color(0xFFF3E2A8)
        }
    }
    for (q in 0 until 5) {
        val a = phase + q * (CEL_TAU / 5f)
        drawCircle(petal, radius = r * 0.5f, center = Offset(x + cos(a) * r * 0.6f, y + sin(a) * r * 0.48f))
    }
    drawCircle(heart, radius = r * 0.3f, center = Offset(x, y))
}

/** A bird in flight. [flap] in -1..1 (wings up when positive). */
private fun DrawScope.celBird(p: Path, x: Float, y: Float, s: Float, flap: Float, color: Color, alpha: Float) {
    if (alpha <= 0.01f) return
    val lift = flap * 0.55f * s
    p.reset()
    p.moveTo(x, y + 0.06f * s)
    p.cubicTo(x - 0.3f * s, y - 0.12f * s - lift * 0.5f, x - 0.62f * s, y - 0.1f * s - lift, x - s, y + 0.06f * s - lift * 1.1f)
    p.cubicTo(x - 0.62f * s, y + 0.02f * s - lift * 0.55f, x - 0.3f * s, y + 0.04f * s, x, y + 0.16f * s)
    p.cubicTo(x + 0.3f * s, y + 0.04f * s, x + 0.62f * s, y + 0.02f * s - lift * 0.55f, x + s, y + 0.06f * s - lift * 1.1f)
    p.cubicTo(x + 0.62f * s, y - 0.1f * s - lift, x + 0.3f * s, y - 0.12f * s - lift * 0.5f, x, y + 0.06f * s)
    p.close()
    drawPath(p, color, alpha = alpha)
    drawOval(color, topLeft = Offset(x - 0.09f * s, y - 0.02f * s), size = Size(0.18f * s, 0.2f * s), alpha = alpha)
}

/** Distant birds drifting across a band of sky, mostly gliding with the occasional few wingbeats. */
private fun DrawScope.celFarBirds(k: CelebrationKit, from: Int, count: Int, t: Float, top: Float, band: Float, color: Color, alpha: Float, speed: Float, sizeMul: Float) {
    val w = size.width
    val h = size.height
    val u = min(w, h)
    for (j in 0 until count) {
        val i = from + j
        val x = w * (celFrac(k.rx[i] + t * speed * (0.6f + 0.6f * k.rv[i])) * 1.3f - 0.15f)
        val y = h * (top + band * k.ry[i]) + sin(t * 0.9f + k.rp[i] * CEL_TAU) * h * 0.008f
        val beat = celSmooth((sin(t * 0.7f + k.rp[i] * 11f) - 0.45f) / 0.25f)
        val flap = celMix(0.18f + 0.06f * sin(t * 2f + k.rp[i]), sin(t * 9f + k.rp[i] * 20f), beat)
        celBird(k.path, x, y, u * (0.016f + 0.012f * k.rs[i]) * sizeMul, flap, color, alpha)
    }
}

/** Slow warm motes of pollen / light. */
private fun DrawScope.celMotes(k: CelebrationKit, from: Int, count: Int, t: Float, color: Color, alpha: Float, rise: Float, top: Float, bottom: Float) {
    val w = size.width
    val h = size.height
    val u = min(w, h)
    for (j in 0 until count) {
        val i = from + j
        val yN = celFrac(k.ry[i] - t * rise * (0.4f + 0.6f * k.rv[i]))
        val y = h * (top + (bottom - top) * yN)
        val x = w * k.rx[i] + sin(t * (0.5f + k.rv[i]) + k.rp[i] * CEL_TAU) * u * 0.02f
        val r = u * (0.002f + 0.003f * k.rs[i])
        val a = alpha * (0.35f + 0.65f * k.rs[i]) * (0.75f + 0.25f * sin(t * 0.8f + k.rp[i] * 9f))
        drawCircle(color, radius = r * 2.6f, center = Offset(x, y), alpha = a * 0.18f)
        drawCircle(color, radius = r, center = Offset(x, y), alpha = a)
    }
}

/** Petals drifting down and tumbling, fading in after [start]. */
private fun DrawScope.celPetalShower(k: CelebrationKit, from: Int, count: Int, t: Float, start: Float, c1: Color, c2: Color, c3: Color, speed: Float, sizeMul: Float, wind: Float) {
    if (t < start) return
    val w = size.width
    val h = size.height
    val u = min(w, h)
    val since = t - start
    val appear = celSmooth(since / 0.9f)
    for (j in 0 until count) {
        val i = from + j
        val yN = celFrac(k.ry[i] + since * speed * (0.6f + 0.6f * k.rv[i]))
        val y = h * (yN * 1.16f - 0.08f)
        val xN = celFrac(k.rx[i] + since * wind * (0.5f + k.rv[i]))
        val x = w * (xN * 1.2f - 0.1f) + sin(t * (0.9f + k.rv[i]) + k.rp[i] * CEL_TAU) * u * 0.05f
        val turn = if (k.rs[i] > 0.5f) 1f else -1f
        val deg = k.rp[i] * 360f + t * (35f + 70f * k.rv[i]) * turn
        val tumble = 0.3f + 0.7f * abs(cos(t * (1.4f + 1.6f * k.rv[i]) + k.rp[i] * 5f))
        val len = u * (0.022f + 0.02f * k.rs[i]) * sizeMul
        val c = if (k.rc[i] < 0.4f) c1 else if (k.rc[i] < 0.75f) c2 else c3
        k.frame.set(x, y, deg)
        celPetal(k.path, k.frame, len, len * 0.74f * tumble, CEL_NOTCHED)
        drawPath(k.path, c, alpha = appear * (0.72f + 0.28f * k.rs[i]))
    }
}

/** A leaf with a soft midrib. */
private fun DrawScope.celLeaf(k: CelebrationKit, x: Float, y: Float, deg: Float, len: Float, wid: Float, color: Color, alpha: Float) {
    if (alpha <= 0.01f || len < 1f) return
    k.frame.set(x, y, deg)
    celPetal(k.path, k.frame, len, wid, CEL_POINTED)
    drawPath(k.path, color, alpha = alpha)
    drawLine(
        Color(0xFF3F5A2E),
        Offset(x, y),
        Offset(k.frame.x(len * 0.85f, 0f), k.frame.y(len * 0.85f, 0f)),
        strokeWidth = len * 0.04f,
        alpha = alpha * 0.45f
    )
}

/** Tall grass blades rooted between [yTop] and [yBottom] (fractions of height), leaning with [wind]. */
private fun DrawScope.celGrass(k: CelebrationKit, from: Int, count: Int, t: Float, yTop: Float, yBottom: Float, tall: Float, wind: Float, c1: Color, c2: Color) {
    val w = size.width
    val h = size.height
    val u = min(w, h)
    val p = k.path
    for (j in 0 until count) {
        val i = from + j
        val bx = w * (k.rx[i] * 1.06f - 0.03f)
        val by = h * (yTop + (yBottom - yTop) * k.ry[i])
        val len = u * tall * (0.55f + 0.45f * k.rs[i])
        val lean = wind * (0.35f + 0.25f * sin(t * 1.9f + bx / w * 4f)) +
            0.1f * sin(t * 1.1f + k.rp[i] * CEL_TAU) + (k.rv[i] - 0.5f) * 0.3f
        val tipX = bx + lean * len
        val tipY = by - len * (1f - 0.35f * lean * lean)
        val half = u * 0.0045f * (0.6f + 0.6f * k.rs[i])
        val bend = (tipX - bx) * 0.4f
        p.reset()
        p.moveTo(bx - half, by)
        p.cubicTo(bx - half, by - len * 0.5f, tipX - bend, tipY + len * 0.2f, tipX, tipY)
        p.cubicTo(tipX - bend + half * 0.6f, tipY + len * 0.22f, bx + half, by - len * 0.5f, bx + half, by)
        p.close()
        drawPath(p, if (k.rc[i] < 0.5f) c1 else c2)
    }
}

/** A butterfly; its wings fold with [flap] (radians of the beat). */
private fun DrawScope.celButterfly(x: Float, y: Float, s: Float, flap: Float, deg: Float, wingA: Color, wingB: Color, alpha: Float) {
    if (alpha <= 0.01f || s < 1f) return
    val open = 0.2f + 0.8f * abs(cos(flap))
    withTransform({
        translate(x, y)
        rotate(deg, Offset.Zero)
        scale(s * open, s, Offset.Zero)
    }) {
        drawOval(wingA, topLeft = Offset(-1.0f, -0.85f), size = Size(0.98f, 0.8f), alpha = alpha)
        drawOval(wingA, topLeft = Offset(0.02f, -0.85f), size = Size(0.98f, 0.8f), alpha = alpha)
        drawOval(wingB, topLeft = Offset(-0.72f, -0.08f), size = Size(0.68f, 0.62f), alpha = alpha)
        drawOval(wingB, topLeft = Offset(0.04f, -0.08f), size = Size(0.68f, 0.62f), alpha = alpha)
        drawCircle(Color(0xFFFFF8EC), radius = 0.12f, center = Offset(-0.55f, -0.5f), alpha = alpha * 0.7f)
        drawCircle(Color(0xFFFFF8EC), radius = 0.12f, center = Offset(0.55f, -0.5f), alpha = alpha * 0.7f)
    }
    withTransform({
        translate(x, y)
        rotate(deg, Offset.Zero)
    }) {
        val body = Color(0xFF3B2F28)
        drawOval(body, topLeft = Offset(-0.07f * s, -0.5f * s), size = Size(0.14f * s, 1.0f * s), alpha = alpha)
        drawLine(body, Offset(0f, -0.46f * s), Offset(-0.25f * s, -0.95f * s), strokeWidth = 0.03f * s, alpha = alpha)
        drawLine(body, Offset(0f, -0.46f * s), Offset(0.25f * s, -0.95f * s), strokeWidth = 0.03f * s, alpha = alpha)
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Scenes
// ---------------------------------------------------------------------------------------------------------------

private fun DrawScope.celScene(scene: CelebrationScene, t: Float, k: CelebrationKit) {
    when (scene) {
        CelebrationScene.LOTUS_POND -> celLotusPond(t, k)
        CelebrationScene.CLOUDS_PART -> celCloudsPart(t, k)
        CelebrationScene.MOONLIT -> celMoonlit(t, k)
        CelebrationScene.BIRDS_HOME -> celBirdsHome(t, k)
        CelebrationScene.PETAL_SHOWER -> celPetalScene(t, k)
        CelebrationScene.LANTERN_SUNRISE -> celLanterns(t, k)
        CelebrationScene.RAINBOW -> celRainbow(t, k)
        CelebrationScene.PEACOCK -> celPeacockScene(t, k)
        CelebrationScene.GARDEN_DOOR -> celGardenDoor(t, k)
        CelebrationScene.WINDSWEPT_SHORE -> celShore(t, k)
    }
}

/** calmMotion: the mood's sky, a soft glow and one bloom opening slowly. No particles. */
private fun DrawScope.celCalmScene(scene: CelebrationScene, t: Float, k: CelebrationKit) {
    val w = size.width
    val h = size.height
    val u = min(w, h)
    drawRect(brush = Brush.verticalGradient(listOf(scene.top, scene.bottom)))
    val cx = w * 0.5f
    val cy = h * 0.64f
    val open = celSmooth(celSeg(t, 0.2f, 2.4f))
    celGlow(if (scene.night) k.coolGlow else k.warmGlow, cx, cy, u * 0.6f, u * 0.6f, 0.3f + 0.4f * open)
    celLeaf(k, cx, cy + u * 0.02f, 228f, u * 0.17f, u * 0.07f, Color(0xFF6E8F4E), 0.95f)
    celLeaf(k, cx, cy + u * 0.02f, 132f, u * 0.15f, u * 0.065f, Color(0xFF7E9C58), 0.95f)
    for (j in 0 until 8) {
        k.frame.set(cx, cy, j * 45f + 10f)
        celPetal(k.path, k.frame, u * 0.12f * celMix(0.55f, 1f, open), u * 0.075f * celMix(0.6f, 1f, open), CEL_ROUND)
        drawPath(k.path, scene.bloom, alpha = 0.92f)
    }
    drawCircle(scene.heart, radius = u * 0.028f * celMix(0.7f, 1f, open), center = Offset(cx, cy))
}

// --- anxious: a still lotus pond -------------------------------------------------------------------------------

private fun DrawScope.celLotusPond(t: Float, k: CelebrationKit) {
    val w = size.width
    val h = size.height
    val u = min(w, h)
    val horizon = h * 0.47f
    val water = h - horizon
    val settle = celSmooth(t / 2.8f)
    celSky(Color(0xFF9DB7C9), Color(0xFFE8D4CF), Color(0xFFF3E1D4), 0.45f)
    celGlow(k.warmGlow, w * 0.62f, horizon - h * 0.02f, w * 0.55f, h * 0.15f, 0.55f)
    celHill(k.path, horizon - h * 0.012f, h * 0.01f, 0.4f, Color(0xFFA2B5A7))
    celHill(k.path, horizon + h * 0.004f, h * 0.007f, 2.3f, Color(0xFF819D8F))
    celBand(horizon + h * 0.008f, h, Color(0xFFBCD2CD), Color(0xFF4F7F86))
    celGlow(k.warmGlow, w * 0.62f, horizon + h * 0.05f, w * 0.26f, h * 0.05f, 0.45f)
    // Long soft reflections drifting on the water.
    for (j in 0 until 12) {
        val i = 130 + j
        val y = horizon + water * (0.05f + 0.9f * k.ry[i])
        val x = w * k.rx[i]
        val half = u * (0.04f + 0.1f * k.rs[i]) * (0.6f + 0.4f * (y - horizon) / water)
        val drift = sin(t * 0.6f + k.rp[i] * CEL_TAU) * u * 0.01f
        drawLine(
            Color(0xFFF4F1E6), Offset(x - half + drift, y), Offset(x + half + drift, y),
            strokeWidth = u * 0.0025f, cap = StrokeCap.Round, alpha = 0.22f
        )
    }
    // Ripples: busy at first, then settling into stillness.
    val agitation = 1f - 0.8f * settle
    for (j in 0 until 9) {
        val cx = w * (0.08f + 0.84f * k.rx[j])
        val cy = horizon + water * (0.12f + 0.82f * k.ry[j])
        val depth = (cy - horizon) / water
        val period = 1.8f + k.rv[j]
        for (ring in 0 until 2) {
            val age = celFrac((t + k.rp[j] * period) / period + ring * 0.5f)
            val r = u * (0.03f + 0.2f * age) * (0.5f + 0.7f * depth)
            val a = (1f - age) * 0.42f * agitation
            if (a > 0.01f) {
                drawOval(
                    Color(0xFFF5F7F2),
                    topLeft = Offset(cx - r, cy - r * 0.3f),
                    size = Size(r * 2f, r * 0.6f),
                    alpha = a,
                    style = Stroke(width = u * 0.0028f)
                )
            }
        }
    }
    // Lily pads and lotuses, back to front.
    for (e in 0 until CEL_POND.size / 4) {
        val cx = w * CEL_POND[e * 4]
        val cy = horizon + water * CEL_POND[e * 4 + 1] + sin(t * 1.1f + e * 1.7f) * u * 0.002f
        val s = u * 0.075f * CEL_POND[e * 4 + 2]
        val delay = CEL_POND[e * 4 + 3]
        celPad(cx, cy, s * 1.25f, 30f + e * 47f)
        if (delay >= 0f) {
            val open = celEaseOut(celSeg(t, delay * 0.8f, delay * 0.8f + 1.7f))
            celLotus(k, cx, cy - s * 0.05f, s, open)
        }
    }
    // Dragonflies hover in and drift.
    for (j in 0 until 3) {
        val i = 40 + j
        val enter = celEaseOut(celSeg(t, 0.5f + j * 0.45f, 2.0f + j * 0.45f))
        if (enter <= 0f) continue
        val f1 = 0.7f + 0.5f * k.rv[i]
        val f2 = 1.1f + 0.6f * k.rs[i]
        val ph = k.rp[i] * CEL_TAU
        val hx = w * (0.2f + 0.6f * k.rx[i])
        val hy = horizon + water * (0.1f + 0.35f * k.ry[i])
        val ax = w * 0.12f
        val ay = h * 0.035f
        val fromX = if (j % 2 == 0) -w * 0.15f else w * 1.15f
        val x = celMix(fromX, hx + ax * sin(t * f1 + ph), enter)
        val y = celMix(hy - h * 0.22f, hy + ay * sin(t * f2 + ph * 1.7f), enter)
        val vx = ax * f1 * cos(t * f1 + ph) * enter + (1f - enter) * (if (j % 2 == 0) 1f else -1f) * w
        val heading = 90f * (vx / (abs(vx) + ax * 0.3f))
        celDragonfly(x, y, u * 0.032f, heading)
    }
    celMotes(k, 100, 22, t, Color(0xFFFFF4D6), 0.7f, 0.025f, 0.05f, 0.95f)
}

private fun DrawScope.celPad(cx: Float, cy: Float, r: Float, notchDeg: Float) {
    val tl = Offset(cx - r, cy - r * 0.34f)
    val sz = Size(r * 2f, r * 0.68f)
    drawOval(Color(0xFF203A30), topLeft = Offset(tl.x, tl.y + r * 0.05f), size = sz, alpha = 0.2f)
    drawArc(Color(0xFF557F4C), startAngle = notchDeg + 14f, sweepAngle = 332f, useCenter = true, topLeft = tl, size = sz)
    drawArc(
        Color(0xFF79A465), startAngle = notchDeg + 20f, sweepAngle = 320f, useCenter = true,
        topLeft = Offset(cx - r * 0.82f, cy - r * 0.3f), size = Size(r * 1.64f, r * 0.54f), alpha = 0.55f
    )
}

private fun DrawScope.celLotus(k: CelebrationKit, x: Float, y: Float, s: Float, open: Float) {
    val o = celClamp(open)
    val deep = Color(0xFFDE7F9B)
    val mid = Color(0xFFEFA5BA)
    val pale = Color(0xFFFBE4EA)
    for (j in 0 until 5) {
        val f = j / 4f - 0.5f
        celLotusPetal(k, x, y, f * celMix(14f, 64f, o), s, s * celMix(0.32f, 0.42f, o), mid, pale)
    }
    if (o > 0.35f) {
        drawCircle(Color(0xFFE6C25E), radius = s * 0.13f * celSmooth((o - 0.35f) / 0.5f), center = Offset(x, y - s * 0.42f))
    }
    for (j in 0 until 4) {
        val side = if (j < 2) -1f else 1f
        val wide = if (j == 0 || j == 3) 1f else 0.55f
        celLotusPetal(k, x, y, side * wide * celMix(16f, 92f, o), s * 0.82f, s * 0.44f, deep, mid)
    }
    for (j in 0 until 3) {
        celLotusPetal(k, x, y + s * 0.02f, (j - 1) * celMix(6f, 30f, o), s * 0.64f, s * 0.46f, deep, pale)
    }
}

private fun DrawScope.celLotusPetal(k: CelebrationKit, x: Float, y: Float, deg: Float, len: Float, wid: Float, base: Color, tip: Color) {
    k.frame.set(x, y, deg)
    celPetal(k.path, k.frame, len, wid, CEL_POINTED)
    drawPath(k.path, base)
    k.frame.set(x + k.frame.ux * len * 0.18f, y + k.frame.uy * len * 0.18f, deg)
    celPetal(k.path, k.frame, len * 0.8f, wid * 0.55f, CEL_POINTED)
    drawPath(k.path, tip, alpha = 0.7f)
}

private fun DrawScope.celDragonfly(x: Float, y: Float, s: Float, deg: Float) {
    withTransform({
        translate(x, y)
        rotate(deg, Offset.Zero)
    }) {
        val wing = Color(0xFFEAF3F4)
        val body = Color(0xFF2F6F78)
        drawOval(wing, topLeft = Offset(-1.15f * s, -0.42f * s), size = Size(1.1f * s, 0.22f * s), alpha = 0.55f)
        drawOval(wing, topLeft = Offset(0.05f * s, -0.42f * s), size = Size(1.1f * s, 0.22f * s), alpha = 0.55f)
        drawOval(wing, topLeft = Offset(-1.0f * s, -0.16f * s), size = Size(0.95f * s, 0.2f * s), alpha = 0.45f)
        drawOval(wing, topLeft = Offset(0.05f * s, -0.16f * s), size = Size(0.95f * s, 0.2f * s), alpha = 0.45f)
        drawLine(body, Offset(0f, -0.45f * s), Offset(0f, 1.1f * s), strokeWidth = 0.1f * s, cap = StrokeCap.Round)
        drawCircle(body, radius = 0.12f * s, center = Offset(0f, -0.52f * s))
    }
}

// --- overwhelmed: the clouds part, sunbeams, a meadow blooms, petals shower --------------------------------------

private fun DrawScope.celCloudsPart(t: Float, k: CelebrationKit) {
    val w = size.width
    val h = size.height
    val u = min(w, h)
    val part = celSmooth(celSeg(t, 0.15f, 2.0f))
    celSky(
        lerp(Color(0xFF8C95A2), Color(0xFF86B4DD), part),
        lerp(Color(0xFFB4BAC0), Color(0xFFDCE9EE), part),
        lerp(Color(0xFFC3C6C2), Color(0xFFF6E6BE), part),
        0.5f
    )
    val sunX = w * 0.5f
    val sunY = h * 0.05f
    celGlow(k.warmGlow, sunX, sunY, w * 0.8f, w * 0.8f, 0.9f * part)
    val drift = sin(t * 0.3f) * 3f
    celRays(k.path, sunX, sunY, h * 0.95f, 28f + drift, 152f + drift, 9, 3.2f + 0.4f * sin(t * 0.5f), Color(0xFFFFF1C9), 0.32f * part)
    drawRect(Color(0xFF7D848E), alpha = 0.5f * (1f - part))
    for (j in 0 until 8) {
        val i = 120 + j
        val baseX = w * (0.08f + 0.84f * (j / 7f))
        val y = h * (0.06f + 0.38f * k.ry[i])
        val s = u * (0.16f + 0.12f * k.rs[i])
        val away = if (baseX < w * 0.5f) -1f else 1f
        val push = part * w * (0.55f + 0.25f * k.rv[i]) * away
        val sway = sin(t * 0.4f + k.rp[i] * CEL_TAU) * u * 0.01f
        celCloud(
            baseX + push + sway, y, s,
            lerp(Color(0xFF8E959E), Color(0xFFFFFCF5), part),
            lerp(Color(0xFF6E7580), Color(0xFFDCE1E6), part)
        )
    }
    celHill(k.path, h * 0.64f, h * 0.02f, 0.9f, lerp(Color(0xFF8E9A86), Color(0xFFAFC58E), part))
    celHill(k.path, h * 0.71f, h * 0.022f, 2.6f, lerp(Color(0xFF7A8A70), Color(0xFF8FB46A), part))
    celHill(k.path, h * 0.80f, h * 0.018f, 4.4f, lerp(Color(0xFF657A58), Color(0xFF6E9A50), part))
    // Wildflowers grow up out of the meadow (far ones first in draw order).
    for (jj in 0 until CEL_N) {
        val i = k.byDepth[jj]
        if (i < 20 || i >= 60) continue
        val d = k.ry[i]
        val baseY = h * (0.745f + 0.26f * d)
        val x = w * (0.02f + 0.96f * k.rx[i])
        val st = 0.8f + 1.0f * k.rv[i]
        val grow = celEaseOut(celSeg(t, st, st + 1.2f))
        if (grow <= 0f) continue
        val tall = u * (0.05f + 0.1f * d) * grow
        val tipX = x + sin(t * 1.3f + k.rp[i] * CEL_TAU) * u * 0.008f * (0.5f + d)
        val tipY = baseY - tall
        drawLine(
            Color(0xFF4F7536), Offset(x, baseY), Offset(tipX, tipY),
            strokeWidth = u * (0.002f + 0.003f * d), cap = StrokeCap.Round
        )
        val bloom = celEaseOut(celSeg(t, st + 0.7f, st + 1.6f))
        celWildflower(tipX, tipY, u * (0.01f + 0.017f * d) * bloom, k.rc[i], k.rp[i] * 6f + t * 0.2f)
    }
    celFarBirds(k, 110, 3, t, 0.47f, 0.08f, Color(0xFF5E5650), 0.55f, 0.04f, 1f)
    celPetalShower(k, 60, 48, t, 2.1f, Color(0xFFF7D9DF), Color(0xFFFFF6EA), Color(0xFFF3D98A), 0.16f, 0.9f, 0.02f)
    celMotes(k, 130, 15, t, Color(0xFFFFF1C9), 0.6f * part, 0.03f, 0.1f, 0.9f)
}

// --- can't sleep: a moonlit night, soft stars, fireflies rising ----------------------------------------------------

private fun DrawScope.celMoonlit(t: Float, k: CelebrationKit) {
    val w = size.width
    val h = size.height
    val u = min(w, h)
    celSky(Color(0xFF0D1430), Color(0xFF1F2B52), Color(0xFF3A4672), 0.55f)
    for (i in 0 until 70) {
        val appear = celSmooth(celSeg(t, 0.15f + k.rv[i] * 1.4f, 1.0f + k.rv[i] * 1.4f))
        if (appear <= 0f) continue
        val x = w * k.rx[i]
        val y = h * 0.66f * k.ry[i]
        val twinkle = 0.7f + 0.3f * sin(t * (0.5f + 0.7f * k.rv[i]) + k.rp[i] * CEL_TAU)
        val r = u * (0.0012f + 0.0026f * k.rs[i] * k.rs[i])
        val a = appear * twinkle * (0.45f + 0.5f * k.rs[i])
        if (k.rs[i] > 0.9f) drawCircle(Color(0xFFE9EEFF), radius = r * 4f, center = Offset(x, y), alpha = a * 0.12f)
        drawCircle(Color(0xFFF4F1E4), radius = r, center = Offset(x, y), alpha = a)
    }
    // Crescent moon with a soft halo.
    val mr = u * 0.07f
    val mx = w * 0.76f
    val my = h * celMix(0.17f, 0.13f, celEaseOut(t / 3f))
    celGlow(k.coolGlow, mx, my, mr * 6f, mr * 6f, 0.55f * celSmooth(t / 1.2f))
    drawCircle(Color(0xFFF4E9C8), radius = mr, center = Offset(mx, my), alpha = 0.08f)
    k.path2.reset()
    k.path2.addOval(Rect(center = Offset(mx, my), radius = mr))
    k.path3.reset()
    k.path3.addOval(Rect(center = Offset(mx + mr * 0.45f, my - mr * 0.22f), radius = mr * 0.9f))
    k.path.reset()
    if (k.path.op(k.path2, k.path3, PathOperation.Difference)) drawPath(k.path, Color(0xFFF6EBCB))
    // One slow shooting star.
    val sp = celSeg(t, 2.3f, 3.3f)
    if (sp > 0f && sp < 1f) {
        val e = celEaseOut(sp)
        val dx = w * 0.4f
        val dy = h * 0.14f
        val dl = sqrt(dx * dx + dy * dy)
        val sx = w * 0.15f + dx * e
        val sy = h * 0.06f + dy * e
        val tail = u * 0.16f
        val ex = sx - dx / dl * tail
        val ey = sy - dy / dl * tail
        drawLine(
            brush = Brush.linearGradient(listOf(Color(0xFFFFF8E8), Color(0x00FFF8E8)), start = Offset(sx, sy), end = Offset(ex, ey)),
            start = Offset(sx, sy), end = Offset(ex, ey),
            strokeWidth = u * 0.003f, cap = StrokeCap.Round, alpha = sin(sp * CEL_PI) * 0.8f
        )
    }
    // Hills, a still lake holding the moon, a dark meadow.
    celHill(k.path, h * 0.66f, h * 0.02f, 1.2f, Color(0xFF1B2643))
    for (j in 0 until 6) {
        val i = 140 + j
        val tx = w * (0.05f + 0.9f * k.rx[i])
        val ty = h * 0.69f
        val tr = u * (0.025f + 0.03f * k.rs[i])
        drawCircle(Color(0xFF162039), radius = tr, center = Offset(tx, ty - tr * 0.8f))
        drawCircle(Color(0xFF162039), radius = tr * 0.8f, center = Offset(tx + tr * 0.7f, ty - tr * 0.4f))
    }
    celBand(h * 0.71f, h * 0.83f, Color(0xFF27345B), Color(0xFF1A2442))
    for (j in 0 until 7) {
        val y = h * (0.722f + j * 0.014f)
        val half = u * (0.05f + j * 0.012f) * (0.8f + 0.2f * sin(t * 0.9f + j))
        drawLine(
            Color(0xFFF2E6C4), Offset(mx - half, y), Offset(mx + half, y),
            strokeWidth = u * 0.003f, cap = StrokeCap.Round, alpha = 0.22f - j * 0.02f
        )
    }
    celHill(k.path, h * 0.82f, h * 0.015f, 3.3f, Color(0xFF111A2E))
    celGrass(k, 120, 28, t, 0.86f, 1.02f, 0.07f, 0.1f, Color(0xFF0D1526), Color(0xFF141E33))
    // Fireflies drifting up out of the meadow, glowing slowly.
    for (j in 0 until 45) {
        val i = 75 + j
        val life = t - (0.3f + 1.6f * k.rv[i])
        if (life <= 0f) continue
        val appear = celSmooth(life / 0.8f)
        val y = h * (0.8f + 0.18f * k.ry[i]) - life * h * (0.025f + 0.05f * k.rs[i])
        val x = w * k.rx[i] + sin(t * (0.6f + 0.5f * k.rv[i]) + k.rp[i] * CEL_TAU) * u * 0.04f
        val glow = appear * (0.55f + 0.45f * sin(t * (1.0f + 1.2f * k.rv[i]) + k.rp[i] * 13f))
        val r = u * (0.0035f + 0.002f * k.rs[i])
        drawCircle(Color(0xFFF2E27A), radius = r * 5f, center = Offset(x, y), alpha = 0.08f * glow)
        drawCircle(Color(0xFFF2E27A), radius = r * 2.2f, center = Offset(x, y), alpha = 0.22f * glow)
        drawCircle(Color(0xFFFFF9DC), radius = r, center = Offset(x, y), alpha = 0.9f * glow)
    }
}

// --- lonely: songbirds fly in and settle together on one branch -----------------------------------------------------

private fun celBx(w: Float, s: Float): Float = w * celBez(-0.04f, 0.30f, 0.62f, 0.92f, s)

private fun celBy(h: Float, s: Float): Float = h * celBez(0.70f, 0.60f, 0.74f, 0.62f, s)

private fun celBranchThick(u: Float, s: Float): Float = u * (0.026f * (1f - s) + 0.005f)

private fun DrawScope.celBirdsHome(t: Float, k: CelebrationKit) {
    val w = size.width
    val h = size.height
    val u = min(w, h)
    val warm = celSmooth(t / 2.5f)
    celSky(Color(0xFFA6C4DF), lerp(Color(0xFFEADFD0), Color(0xFFF3E3C6), warm), Color(0xFFF6D7AE), 0.55f)
    celGlow(k.warmGlow, w * 0.18f, h * 0.66f, w * 0.7f, w * 0.6f, 0.5f + 0.3f * warm)
    celFarBirds(k, 0, 12, t, 0.42f, 0.09f, Color(0xFF6A5E55), 0.5f, 0.05f, 0.9f)
    celHill(k.path, h * 0.78f, h * 0.016f, 1.1f, Color(0xFFBCC6A6))
    celHill(k.path, h * 0.86f, h * 0.014f, 3.2f, Color(0xFF9DB38A))
    // The branch: a tapering bough reaching in from the left.
    val p = k.path
    p.reset()
    val steps = 20
    for (q in 0..steps) {
        val s = q / steps.toFloat()
        val y = celBy(h, s) - celBranchThick(u, s) * 0.5f
        if (q == 0) p.moveTo(celBx(w, s), y) else p.lineTo(celBx(w, s), y)
    }
    for (q in steps downTo 0) {
        val s = q / steps.toFloat()
        p.lineTo(celBx(w, s), celBy(h, s) + celBranchThick(u, s) * 0.5f)
    }
    p.close()
    drawPath(p, Color(0xFF5B4434))
    val hl = k.path2
    hl.reset()
    for (q in 0..steps) {
        val s = q / steps.toFloat()
        val y = celBy(h, s) - celBranchThick(u, s) * 0.22f
        if (q == 0) hl.moveTo(celBx(w, s), y) else hl.lineTo(celBx(w, s), y)
    }
    drawPath(hl, Color(0xFF8A705A), alpha = 0.55f, style = Stroke(width = u * 0.004f, cap = StrokeCap.Round))
    val bark = Color(0xFF5B4434)
    drawLine(bark, Offset(celBx(w, 0.24f), celBy(h, 0.24f)), Offset(celBx(w, 0.24f) + u * 0.05f, celBy(h, 0.24f) - u * 0.09f), strokeWidth = u * 0.008f, cap = StrokeCap.Round)
    drawLine(bark, Offset(celBx(w, 0.86f), celBy(h, 0.86f)), Offset(celBx(w, 0.86f) + u * 0.06f, celBy(h, 0.86f) - u * 0.07f), strokeWidth = u * 0.006f, cap = StrokeCap.Round)
    // Leaves and a few blossoms along the bough.
    for (j in 0 until 12) {
        val i = 20 + j
        val s = 0.08f + j * 0.078f
        val up = j % 2 == 0
        val base = if (up) -40f - 30f * k.rv[i] else 140f + 40f * k.rv[i]
        val deg = base + sin(t * 1.6f + k.rp[i] * CEL_TAU) * 6f
        val y = celBy(h, s) + (if (up) -0.3f else 0.3f) * celBranchThick(u, s)
        celLeaf(k, celBx(w, s), y, deg, u * (0.035f + 0.012f * k.rs[i]), u * 0.018f, if (j % 3 == 0) Color(0xFF6E8F4E) else Color(0xFF8AA862), 0.95f)
    }
    for (j in 0 until 4) {
        val s = 0.15f + j * 0.24f
        celWildflower(celBx(w, s), celBy(h, s) + celBranchThick(u, s) * 0.6f, u * 0.022f, 0.7f, j * 1.3f)
    }
    // Songbirds arrive one by one and settle side by side, facing each other.
    val bs = u * 0.052f
    for (q in 0 until 9) {
        val slot = 0.30f + q * 0.06f
        val lx = celBx(w, slot)
        val ly = celBy(h, slot) - celBranchThick(u, slot) * 0.5f
        val at = 0.4f + CEL_ARRIVAL[q] * 0.3f
        val e = celSeg(t, at, at + 1.4f)
        if (e <= 0f) continue
        val kind = q % 3
        val body = when (kind) {
            0 -> Color(0xFF8A6E55)
            1 -> Color(0xFF5D80B2)
            else -> Color(0xFF8E7659)
        }
        if (e < 1f) {
            val fromRight = q >= 4
            val sx = if (fromRight) w * 1.12f else -w * 0.12f
            val sy = h * (0.12f + 0.05f * kind)
            val ee = celSmooth(e)
            val x = celBez(sx, celMix(sx, lx, 0.45f), lx + (sx - lx) * 0.18f, lx, ee)
            val y = celBez(sy, sy - h * 0.04f, ly - h * 0.1f, ly - bs * 0.5f, ee)
            val brake = celSmooth((e - 0.75f) / 0.25f)
            val flap = celMix(sin(t * 15f + q * 1.9f), 0.75f + 0.25f * sin(t * 22f + q), brake)
            celBird(k.path, x, y, bs * 0.85f, flap, body, 1f)
        } else {
            val breast = when (kind) {
                0 -> Color(0xFFD98A55)
                1 -> Color(0xFFDDA77A)
                else -> Color(0xFFEBDCC3)
            }
            val wing = when (kind) {
                0 -> Color(0xFF6E5442)
                1 -> Color(0xFF46669A)
                else -> Color(0xFF6F5A43)
            }
            val since = t - (at + 1.4f)
            val hop = if (since < 0.32f) sin(since / 0.32f * CEL_PI) * bs * 0.16f else 0f
            val facing = if (q < 4) -1f else 1f
            celPerched(k.path, lx, ly - hop, bs, facing, body, breast, wing, sin(t * 2.3f + q * 1.7f))
        }
    }
    // A couple of leaves let go and drift.
    for (j in 0 until 6) {
        val i = 40 + j
        val cyc = celFrac(t * 0.16f + k.rp[i])
        val x = w * (0.2f + 0.6f * k.rx[i]) + cyc * w * 0.15f + sin(t * 1.4f + i) * u * 0.03f
        val y = h * 0.66f + cyc * h * 0.34f
        celLeaf(k, x, y, t * 70f + k.rp[i] * 360f, u * 0.03f, u * 0.016f, Color(0xFF9DAF62), sin(cyc * CEL_PI) * 0.9f)
    }
    celMotes(k, 50, 16, t, Color(0xFFFFF1D2), 0.6f, 0.025f, 0.08f, 0.95f)
}

/** A small songbird sitting on (x, y). facing = 1 looks left, -1 looks right. */
private fun DrawScope.celPerched(p: Path, x: Float, y: Float, s: Float, facing: Float, body: Color, breast: Color, wing: Color, bob: Float) {
    fun px(v: Float): Float = x - facing * v * s
    fun py(v: Float): Float = y - v * s
    val legs = Color(0xFF6B5544)
    drawLine(legs, Offset(px(0.06f), py(0.16f)), Offset(px(0.06f), py(0f)), strokeWidth = s * 0.045f)
    drawLine(legs, Offset(px(-0.1f), py(0.16f)), Offset(px(-0.1f), py(0f)), strokeWidth = s * 0.045f)
    p.reset()
    p.moveTo(px(-0.22f), py(0.46f))
    p.lineTo(px(-0.95f), py(0.2f))
    p.lineTo(px(-0.88f), py(0.08f))
    p.lineTo(px(-0.18f), py(0.3f))
    p.close()
    drawPath(p, wing)
    drawOval(body, topLeft = Offset(px(0f) - 0.45f * s, py(0.48f) - 0.36f * s), size = Size(0.9f * s, 0.72f * s))
    drawOval(wing, topLeft = Offset(px(-0.12f) - 0.32f * s, py(0.52f) - 0.2f * s), size = Size(0.64f * s, 0.4f * s), alpha = 0.95f)
    drawOval(breast, topLeft = Offset(px(0.2f) - 0.27f * s, py(0.42f) - 0.26f * s), size = Size(0.54f * s, 0.52f * s))
    val hx = 0.3f + 0.03f * bob
    val hy = 0.86f + 0.015f * bob
    drawCircle(body, radius = 0.25f * s, center = Offset(px(hx), py(hy)))
    drawCircle(Color(0xFF231B16), radius = 0.05f * s, center = Offset(px(hx + 0.09f), py(hy + 0.04f)))
    drawCircle(Color(0xFFFFFFFF), radius = 0.016f * s, center = Offset(px(hx + 0.1f), py(hy + 0.055f)), alpha = 0.8f)
    p.reset()
    p.moveTo(px(hx + 0.2f), py(hy + 0.04f))
    p.lineTo(px(hx + 0.38f), py(hy - 0.02f))
    p.lineTo(px(hx + 0.2f), py(hy - 0.07f))
    p.close()
    drawPath(p, Color(0xFFC79A5E))
}

// --- heartbroken: a bloom closes, then opens again, under a shower of petals -------------------------------------

private fun DrawScope.celPetalScene(t: Float, k: CelebrationKit) {
    val w = size.width
    val h = size.height
    val u = min(w, h)
    celSky(Color(0xFFC6A8C8), Color(0xFFF0CAC6), Color(0xFFF7E2D4), 0.5f)
    celGlow(k.roseGlow, w * 0.5f, h * 0.62f, w * 0.75f, w * 0.75f, 0.5f)
    celHill(k.path, h * 0.78f, h * 0.015f, 0.7f, Color(0xFFC9AAB0))
    celHill(k.path, h * 0.86f, h * 0.012f, 2.9f, Color(0xFFB3929C))
    val bx = w * 0.5f
    val by = h * 0.64f
    val rad = u * 0.16f
    val stem = k.path2
    stem.reset()
    stem.moveTo(bx, by + rad * 0.2f)
    stem.cubicTo(bx + u * 0.03f, by + rad * 1.2f, bx - u * 0.05f, h * 0.9f, bx - u * 0.02f, h * 1.02f)
    drawPath(stem, Color(0xFF5E7A4A), style = Stroke(width = u * 0.012f, cap = StrokeCap.Round))
    celLeaf(k, bx + u * 0.012f, by + rad * 1.25f, 62f + sin(t * 1.2f) * 4f, u * 0.11f, u * 0.05f, Color(0xFF6E8F4E), 1f)
    celLeaf(k, bx - u * 0.02f, by + rad * 1.75f, -66f + sin(t * 1.1f + 1f) * 4f, u * 0.1f, u * 0.045f, Color(0xFF7E9C58), 1f)
    val o = if (t < 1f) {
        celMix(0.5f, 0.14f, celSmooth(t))
    } else {
        celMix(0.14f, 1f, celSpring(celSeg(t, 1f, 2.8f)))
    }
    celGlow(k.roseGlow, bx, by, rad * 2.6f, rad * 2.6f, 0.25f + 0.45f * celSmooth(celSeg(t, 1.2f, 2.6f)))
    celRose(k, bx, by, rad, o)
    celPetalShower(k, 0, 90, t, 0.2f, Color(0xFFF4C7D0), Color(0xFFE79CAC), Color(0xFFFCEFF1), 0.14f, 1f, 0.015f)
    celMotes(k, 100, 20, t, Color(0xFFFFEFF2), 0.6f, 0.02f, 0.1f, 0.95f)
}

private fun DrawScope.celRose(k: CelebrationKit, x: Float, y: Float, rad: Float, open: Float) {
    val twist = (1f - celClamp(open)) * 50f
    for (j in 0 until 6) {
        celRosePetal(k, x, y, j * 60f + 15f + twist * 0.4f, rad * celMix(0.45f, 1f, open), rad * celMix(0.35f, 0.78f, open), Color(0xFFF6C9D0), Color(0xFFE59AA6))
    }
    for (j in 0 until 5) {
        celRosePetal(k, x, y, j * 72f + 40f - twist * 0.7f, rad * celMix(0.36f, 0.74f, open), rad * celMix(0.32f, 0.62f, open), Color(0xFFEFAFBC), Color(0xFFD97A8C))
    }
    for (j in 0 until 4) {
        celRosePetal(k, x, y, j * 90f + 5f + twist, rad * celMix(0.28f, 0.48f, open), rad * celMix(0.3f, 0.46f, open), Color(0xFFE08C9C), Color(0xFFC9606F))
    }
    drawCircle(Color(0xFFB4505F), radius = rad * celMix(0.2f, 0.17f, open), center = Offset(x, y))
    drawArc(
        Color(0xFF8E3A4A), startAngle = 200f, sweepAngle = 250f, useCenter = false,
        topLeft = Offset(x - rad * 0.09f, y - rad * 0.09f), size = Size(rad * 0.18f, rad * 0.18f),
        alpha = 0.6f, style = Stroke(width = rad * 0.025f)
    )
}

private fun DrawScope.celRosePetal(k: CelebrationKit, x: Float, y: Float, deg: Float, len: Float, wid: Float, edge: Color, heart: Color) {
    k.frame.set(x, y, deg)
    celPetal(k.path, k.frame, len, wid, CEL_ROUND)
    drawPath(k.path, edge)
    celPetal(k.path, k.frame, len * 0.58f, wid * 0.62f, CEL_ROUND)
    drawPath(k.path, heart, alpha = 0.55f)
}

// --- grieving: first light, a tree in blossom, lanterns rising ----------------------------------------------------

private fun DrawScope.celLanterns(t: Float, k: CelebrationKit) {
    val w = size.width
    val h = size.height
    val u = min(w, h)
    val d = celSmooth(t / 3.2f)
    celSky(
        lerp(Color(0xFF2B3360), Color(0xFF5E78AA), d),
        lerp(Color(0xFF7D6E9C), Color(0xFFD9A9A6), d),
        lerp(Color(0xFFD99579), Color(0xFFF5D2A8), d),
        0.6f
    )
    val sunX = w * 0.64f
    val sunY = h * celMix(0.79f, 0.71f, celEaseOut(t / 4.5f))
    celGlow(k.warmGlow, sunX, sunY, w * 0.9f, w * 0.6f, 0.35f + 0.45f * d)
    drawCircle(Color(0xFFFFE6B8), radius = u * 0.06f, center = Offset(sunX, sunY), alpha = 0.1f + 0.85f * d)
    celHill(k.path, h * 0.72f, h * 0.012f, 1.7f, lerp(Color(0xFF4A4A6E), Color(0xFF8A86A3), d))
    celBand(h * 0.75f, h, lerp(Color(0xFF4F557C), Color(0xFFC9B3B8), d), lerp(Color(0xFF2E3456), Color(0xFF8E8FAE), d))
    for (j in 0 until 6) {
        val y = h * (0.76f + j * 0.022f)
        val half = u * (0.04f + j * 0.02f) * (0.85f + 0.15f * sin(t * 0.8f + j))
        drawLine(
            Color(0xFFFFE2B4), Offset(sunX - half, y), Offset(sunX + half, y),
            strokeWidth = u * 0.003f, cap = StrokeCap.Round, alpha = (0.32f - j * 0.04f) * d
        )
    }
    // The bank and the blossom tree.
    val bank = k.path
    bank.reset()
    bank.moveTo(0f, h * 0.83f)
    bank.cubicTo(w * 0.2f, h * 0.8f, w * 0.38f, h * 0.86f, w * 0.55f, h)
    bank.lineTo(0f, h)
    bank.close()
    drawPath(bank, lerp(Color(0xFF2E3A3A), Color(0xFF6C7F62), d))
    val tx = w * 0.17f
    val ty = h * 0.835f
    val bark = lerp(Color(0xFF2E2626), Color(0xFF5A4636), d)
    val trunk = k.path
    trunk.reset()
    trunk.moveTo(tx - u * 0.03f, ty)
    trunk.cubicTo(tx - u * 0.012f, ty - h * 0.1f, tx - u * 0.02f, ty - h * 0.18f, tx + u * 0.01f, ty - h * 0.25f)
    trunk.lineTo(tx + u * 0.03f, ty - h * 0.25f)
    trunk.cubicTo(tx + u * 0.012f, ty - h * 0.17f, tx + u * 0.02f, ty - h * 0.09f, tx + u * 0.035f, ty)
    trunk.close()
    drawPath(trunk, bark)
    drawLine(bark, Offset(tx + u * 0.02f, ty - h * 0.24f), Offset(tx + w * 0.14f, ty - h * 0.33f), strokeWidth = u * 0.016f, cap = StrokeCap.Round)
    drawLine(bark, Offset(tx + u * 0.01f, ty - h * 0.23f), Offset(tx - w * 0.08f, ty - h * 0.32f), strokeWidth = u * 0.013f, cap = StrokeCap.Round)
    drawLine(bark, Offset(tx + u * 0.02f, ty - h * 0.25f), Offset(tx + w * 0.03f, ty - h * 0.36f), strokeWidth = u * 0.012f, cap = StrokeCap.Round)
    val ccx = w * 0.22f
    val ccy = h * 0.5f
    val crx = w * 0.24f
    val cry = h * 0.095f
    val bloom = celEaseOut(celSeg(t, 0.15f, 1.8f))
    for (j in 0 until 8) {
        val a = j * (CEL_TAU / 8f)
        drawCircle(
            lerp(Color(0xFF6E5A70), Color(0xFFE2B3C2), d),
            radius = u * 0.075f * bloom,
            center = Offset(ccx + cos(a) * crx * 0.5f, ccy + sin(a) * cry * 0.5f),
            alpha = 0.55f
        )
    }
    for (i in 0 until 70) {
        val g = celEaseOut(celSeg(t, 0.2f + k.rv[i] * 1.3f, 0.9f + k.rv[i] * 1.3f))
        if (g <= 0f) continue
        val a = k.rp[i] * CEL_TAU
        val rr = sqrt(k.rs[i])
        val c = if (k.rc[i] < 0.35f) Color(0xFFF7DDE4) else if (k.rc[i] < 0.7f) Color(0xFFEDBCCB) else Color(0xFFFFF3F1)
        drawCircle(
            lerp(Color(0xFF8A7088), c, 0.35f + 0.65f * d),
            radius = u * (0.014f + 0.016f * k.rv[i]) * g,
            center = Offset(ccx + cos(a) * rr * crx, ccy + sin(a) * rr * cry + sin(t * 0.8f + a) * u * 0.002f),
            alpha = 0.9f
        )
    }
    // Petals let go of the tree.
    for (j in 0 until 24) {
        val i = 100 + j
        val cyc = celFrac(t * (0.18f + 0.1f * k.rv[i]) + k.rp[i])
        val x = w * (0.22f + (k.rx[i] - 0.5f) * 0.45f) + cyc * w * 0.35f + sin(t * 1.2f + i) * u * 0.02f
        val y = h * (0.5f + (k.ry[i] - 0.5f) * 0.18f) + cyc * h * 0.25f
        val len = u * 0.016f
        k.frame.set(x, y, t * 60f + k.rp[i] * 360f)
        celPetal(k.path, k.frame, len, len * 0.7f, CEL_NOTCHED)
        drawPath(k.path, Color(0xFFF8E1E7), alpha = sin(cyc * CEL_PI) * bloom * 0.9f)
    }
    // Lanterns, launched one by one from the water, rising and drifting.
    for (j in 0 until 16) {
        val i = 80 + j
        val life = t - (0.3f + 2.4f * k.rv[i])
        if (life <= 0f) continue
        val depth = k.ry[i]
        val y = h * (0.8f + 0.15f * depth) - life * h * (0.06f + 0.04f * k.rs[i])
        val x = w * (0.3f + 0.68f * k.rx[i]) + sin(t * 0.5f + k.rp[i] * CEL_TAU) * u * 0.02f + life * u * 0.01f
        val s = u * 0.032f * (0.6f + 0.6f * depth) * (1f - 0.35f * celClamp(life / 5f))
        val alpha = celSmooth(life / 0.6f) * celSmooth((y / h - 0.06f) / 0.2f)
        val flicker = 0.9f + 0.1f * sin(t * 3f + k.rp[i] * 17f)
        celLantern(k, x, y, s, flicker, alpha)
    }
}

private fun DrawScope.celLantern(k: CelebrationKit, x: Float, y: Float, s: Float, glow: Float, alpha: Float) {
    if (alpha <= 0.01f) return
    celGlow(k.warmGlow, x, y, s * 3.2f, s * 3.2f, 0.45f * glow * alpha)
    drawRoundRect(
        Color(0xFFE48A4A), topLeft = Offset(x - 0.5f * s, y - 0.62f * s), size = Size(s, 1.2f * s),
        cornerRadius = CornerRadius(0.32f * s, 0.32f * s), alpha = alpha
    )
    drawRoundRect(
        Color(0xFFFFD79A), topLeft = Offset(x - 0.32f * s, y - 0.45f * s), size = Size(0.64f * s, 0.9f * s),
        cornerRadius = CornerRadius(0.25f * s, 0.25f * s), alpha = 0.75f * alpha * glow
    )
    drawRect(Color(0xFF7A4A2E), topLeft = Offset(x - 0.36f * s, y + 0.5f * s), size = Size(0.72f * s, 0.1f * s), alpha = alpha)
    drawCircle(Color(0xFFFFF3D6), radius = 0.12f * s, center = Offset(x, y + 0.42f * s), alpha = alpha * glow)
}

// --- angry: the rain clears, a rainbow, cool water, leaves dancing -----------------------------------------------

private fun DrawScope.celRainbow(t: Float, k: CelebrationKit) {
    val w = size.width
    val h = size.height
    val u = min(w, h)
    val clear = celSmooth(celSeg(t, 0.3f, 2.0f))
    celSky(
        lerp(Color(0xFF495361), Color(0xFF8FC0DE), clear),
        lerp(Color(0xFF68727F), Color(0xFFD5ECEF), clear),
        lerp(Color(0xFF7B858E), Color(0xFFEEF5E6), clear),
        0.55f
    )
    for (j in 0 until 6) {
        val i = 110 + j
        val x = w * (0.05f + 0.9f * (j / 5f)) + (k.rx[i] - 0.5f) * w * 0.1f
        val y = h * (0.04f + 0.22f * k.ry[i]) - clear * h * 0.34f
        celCloud(x, y, u * (0.2f + 0.08f * k.rs[i]), lerp(Color(0xFF5A626E), Color(0xFFF4F7F8), clear), lerp(Color(0xFF474E59), Color(0xFFD6E0E6), clear))
    }
    val reveal = celSmooth(celSeg(t, 1.2f, 3.0f))
    if (reveal > 0f) {
        val cx = w * 0.5f
        val cy = h * 0.84f
        val rr = min(w * 0.6f, h * 0.5f)
        val bw = u * 0.024f
        drawArc(
            Color(0xFFFFFFFF), startAngle = 180f, sweepAngle = 180f * reveal, useCenter = false,
            topLeft = Offset(cx - (rr - bw * 2.5f), cy - (rr - bw * 2.5f)), size = Size((rr - bw * 2.5f) * 2f, (rr - bw * 2.5f) * 2f),
            alpha = 0.14f, style = Stroke(width = bw * 9f)
        )
        for (b in 0 until 6) {
            val c = when (b) {
                0 -> Color(0xFFE08A84)
                1 -> Color(0xFFEBB57A)
                2 -> Color(0xFFEDDC8C)
                3 -> Color(0xFFA9CF95)
                4 -> Color(0xFF8FB5D9)
                else -> Color(0xFFA796C8)
            }
            val r = rr - b * bw
            drawArc(
                c, startAngle = 180f, sweepAngle = 180f * reveal, useCenter = false,
                topLeft = Offset(cx - r, cy - r), size = Size(r * 2f, r * 2f),
                alpha = 0.45f, style = Stroke(width = bw * 1.08f)
            )
        }
    }
    celHill(k.path, h * 0.7f, h * 0.018f, 1.4f, lerp(Color(0xFF6F7B70), Color(0xFF9CC28A), clear))
    celHill(k.path, h * 0.77f, h * 0.016f, 3.6f, lerp(Color(0xFF5E6B5F), Color(0xFF7FAF73), clear))
    // Cool water.
    val wy = h * 0.83f
    celBand(wy, h, lerp(Color(0xFF6D8592), Color(0xFF9FD0D8), clear), lerp(Color(0xFF4F6573), Color(0xFF5E9DB1), clear))
    for (j in 0 until 5) {
        val y = wy + (h - wy) * (0.12f + j * 0.18f)
        val p = k.path
        p.reset()
        for (q in 0..24) {
            val x = w * q / 24f
            val yy = y + sin(x / w * CEL_TAU * (1.5f + j * 0.4f) + t * (1.1f + j * 0.2f) + j) * u * 0.005f
            if (q == 0) p.moveTo(x, yy) else p.lineTo(x, yy)
        }
        drawPath(p, Color(0xFFF2FAFA), alpha = 0.22f + 0.05f * j, style = Stroke(width = u * 0.0025f, cap = StrokeCap.Round))
    }
    // The rain thins drop by drop and stops.
    val rain = 1f - clear
    if (rain > 0.01f) {
        for (i in 0 until 70) {
            val keep = celSmooth((rain - k.rc[i] * 0.8f) / 0.2f)
            if (keep <= 0f) continue
            val y = h * (celFrac(k.ry[i] + t * (1.3f + 0.6f * k.rv[i])) * 1.1f - 0.05f)
            val x = w * (k.rx[i] * 1.2f - 0.1f) + (y - h * 0.5f) * 0.18f
            val len = u * (0.03f + 0.03f * k.rs[i])
            drawLine(
                Color(0xFFD6DEE6), Offset(x, y), Offset(x - len * 0.18f, y - len),
                strokeWidth = u * 0.0018f, cap = StrokeCap.Round, alpha = keep * (0.25f + 0.3f * k.rs[i])
            )
        }
    }
    // Leaves dance on the breeze.
    for (j in 0 until 34) {
        val i = 70 + j
        val life = t - (1f + 1.2f * k.rv[i])
        if (life <= 0f) continue
        val appear = celSmooth(life / 0.7f)
        val ph = k.rp[i] * CEL_TAU
        val xN = celFrac(k.rx[i] + life * (0.06f + 0.06f * k.rs[i]))
        val x = w * (xN * 1.2f - 0.1f) + cos(t * 1.7f + ph) * u * 0.05f
        val y = h * (0.42f + 0.44f * k.ry[i]) + sin(t * 1.7f + ph) * u * 0.05f + sin(t * 0.6f + ph) * h * 0.02f
        val flip = 0.35f + 0.65f * abs(sin(t * 2.1f + ph))
        val len = u * (0.028f + 0.016f * k.rs[i])
        val c = if (k.rc[i] < 0.4f) Color(0xFF7FA65A) else if (k.rc[i] < 0.8f) Color(0xFF9DBB6A) else Color(0xFFD9B45A)
        celLeaf(k, x, y, t * (90f + 80f * k.rv[i]) + ph * 57f, len, len * 0.5f * flip, c, appear * 0.95f)
    }
    celMotes(k, 120, 20, t, Color(0xFFFFFFFF), 0.5f * clear, 0.02f, 0.4f, 0.95f)
}

// --- unmotivated: sunrise, and a peacock walks in and opens its train ----------------------------------------------

private fun DrawScope.celPeacockScene(t: Float, k: CelebrationKit) {
    val w = size.width
    val h = size.height
    val u = min(w, h)
    val dawn = celSmooth(t / 2.6f)
    celSky(
        lerp(Color(0xFF7484AE), Color(0xFF8DB4D8), dawn),
        lerp(Color(0xFFE4A68C), Color(0xFFF4D9AA), dawn),
        lerp(Color(0xFFF0BE8C), Color(0xFFFBE7C0), dawn),
        0.6f
    )
    val sunX = w * 0.5f
    val sunY = h * celMix(0.72f, 0.58f, celEaseOut(t / 3.4f))
    val drift = sin(t * 0.3f) * 2f
    celRays(k.path, sunX, sunY, h * 0.75f, 188f + drift, 352f + drift, 11, 2.6f, Color(0xFFFFF0C8), 0.28f * dawn)
    celGlow(k.warmGlow, sunX, sunY, w * 0.75f, w * 0.75f, 0.55f + 0.3f * dawn)
    drawCircle(Color(0xFFFFF0CC), radius = u * 0.07f, center = Offset(sunX, sunY), alpha = 0.9f)
    celFarBirds(k, 140, 4, t, 0.44f, 0.08f, Color(0xFF6B5E58), 0.5f, 0.04f, 1f)
    celHill(k.path, h * 0.68f, h * 0.016f, 0.5f, lerp(Color(0xFFB59C8C), Color(0xFFC3C49A), dawn))
    celHill(k.path, h * 0.74f, h * 0.02f, 2.2f, lerp(Color(0xFF8E8E70), Color(0xFF9DB07A), dawn))
    celHill(k.path, h * 0.82f, h * 0.012f, 4.1f, lerp(Color(0xFF6E7A52), Color(0xFF76955A), dawn))
    for (j in 0 until 18) {
        val i = 100 + j
        val grow = celEaseOut(celSeg(t, 0.3f + k.rv[i] * 1.2f, 1.3f + k.rv[i] * 1.2f))
        celWildflower(w * k.rx[i], h * (0.79f + 0.18f * k.ry[i]), u * (0.008f + 0.012f * k.ry[i]) * grow, k.rc[i], k.rp[i] * 6f)
    }
    val s = min(h * 0.41f, w * 0.78f)
    val walk = celEaseOut(celSeg(t, 0.1f, 2.1f))
    val px = celMix(w + s * 0.15f, w * 0.5f, walk)
    val walking = 1f - celSmooth(celSeg(t, 1.7f, 2.2f))
    val shiver = 1.1f * celSeg(t, 3.2f, 3.35f) * (1f - celSeg(t, 3.5f, 4.4f))
    celPeacock(k, px, h * 0.885f, s, t, walking, 2.0f, shiver)
    celGrass(k, 0, 28, t, 0.93f, 1.02f, 0.07f, 0.12f, Color(0xFF5E7F43), Color(0xFF6F9050))
    celMotes(k, 40, 34, t, Color(0xFFFFE6A8), 0.75f, 0.03f, 0.1f, 0.95f)
}

/**
 * The peacock, standing at (x, y) (its feet), [s] pixels per body unit, facing left. The train trails behind while
 * it walks, then unfolds into a fan (three rows, outer first) with a soft spring from [fanStart] seconds.
 */
private fun DrawScope.celPeacock(k: CelebrationKit, x: Float, y: Float, s: Float, t: Float, walking: Float, fanStart: Float, shiver: Float) {
    val step = t * 6.5f
    val bob = abs(sin(step)) * 0.008f * walking
    val pivX = x + 0.05f * s
    val pivY = y - (0.31f + bob) * s
    val fanOpen = celSpring(celSeg(t, fanStart, fanStart + 1.5f))
    celGlow(k.warmGlow, pivX, pivY, s * 0.78f, s * 0.72f, 0.4f * celClamp(fanOpen))
    val sway = sin(t * 1.2f) * 1.6f * celClamp(fanOpen)
    // Train / fan, outer row first so the inner eyes sit on top.
    for (row in 0 until 3) {
        val f = celSpring(celSeg(t, fanStart + row * 0.12f, fanStart + 1.5f + row * 0.12f))
        val n = CEL_ROW_COUNT[row]
        val base = celMix(104f, 0f, f) + sway
        val spread = celMix(9f, 166f * CEL_ROW_SPREAD[row], f)
        val len = s * CEL_ROW_LEN[row] * celMix(0.8f, 1f, celClamp(f))
        val er = s * CEL_ROW_EYE[row] * celMix(0.75f, 1f, celClamp(f))
        for (q in 0 until n) {
            val fr = q / (n - 1f) - 0.5f
            val deg = base + fr * spread + shiver * sin(t * 26f + q * 1.7f + row)
            k.frame.set(pivX, pivY, deg)
            celPetal(k.path, k.frame, len * 1.02f, len * 0.24f, CEL_PLUME)
            drawPath(k.path, Color(0xFF7A9147), alpha = 0.32f)
            celPetal(k.path, k.frame, len, len * 0.17f, CEL_PLUME)
            drawPath(k.path, if (q % 2 == 0) Color(0xFF2F5E3C) else Color(0xFF376B45))
            celPetal(k.path, k.frame, len * 0.8f, len * 0.07f, CEL_PLUME)
            drawPath(k.path, Color(0xFF8E8A3C), alpha = 0.35f)
            drawLine(
                Color(0xFFC7A75A), Offset(pivX, pivY), Offset(k.frame.x(len * 0.8f, 0f), k.frame.y(len * 0.8f, 0f)),
                strokeWidth = s * 0.0035f, alpha = 0.55f
            )
            val ex = k.frame.x(len * 0.86f, 0f)
            val ey = k.frame.y(len * 0.86f, 0f)
            withTransform({
                translate(ex, ey)
                rotate(deg, Offset.Zero)
                scale(er * 0.78f, er, Offset.Zero)
            }) {
                drawCircle(brush = k.eyeBrush, radius = 1f, center = Offset.Zero)
                drawCircle(Color(0xFF10194A), radius = 0.3f, center = Offset(0f, 0.1f))
            }
        }
    }
    // Shadow and legs (they step while walking).
    drawOval(Color(0xFF3A3020), topLeft = Offset(x - 0.13f * s, y - 0.012f * s), size = Size(0.28f * s, 0.03f * s), alpha = 0.18f)
    withTransform({
        translate(x, y)
        scale(s, s, Offset.Zero)
    }) {
        val swing = sin(step) * 0.045f * walking
        celPeacockLeg(-0.025f, -0.17f - bob, -0.03f - swing, -celClamp(cos(step)) * 0.02f * walking)
        celPeacockLeg(0.02f, -0.17f - bob, 0.015f + swing, -celClamp(-cos(step)) * 0.02f * walking)
    }
    // Body, wing, neck, head and crest (all circles, ovals and lines in body units).
    val headBob = sin(step * 2f) * 0.012f * walking
    withTransform({
        translate(x, y - bob * s)
        scale(s, s, Offset.Zero)
    }) {
        drawOval(Color(0xFF4A5E33), topLeft = Offset(-0.02f, -0.37f), size = Size(0.16f, 0.14f))
        withTransform({
            translate(0f, -0.25f)
            rotate(-14f, Offset.Zero)
        }) {
            drawOval(brush = k.bodyBrush, topLeft = Offset(-0.095f, -0.125f), size = Size(0.19f, 0.25f))
            drawOval(Color(0xFFAA8F62), topLeft = Offset(-0.005f, -0.075f), size = Size(0.115f, 0.16f))
            for (b in 0 until 4) {
                drawLine(
                    Color(0xFF5E4C2F), Offset(0.01f, -0.05f + b * 0.032f), Offset(0.095f, -0.04f + b * 0.032f),
                    strokeWidth = 0.004f, alpha = 0.5f
                )
            }
            drawOval(Color(0xFF9B5A30), topLeft = Offset(0.04f, 0.05f), size = Size(0.075f, 0.065f))
        }
        for (q in 0..12) {
            val f = q / 12f
            val nx = celBez(-0.03f, -0.02f, -0.1f, -0.065f + headBob, f)
            val ny = celBez(-0.34f, -0.43f, -0.47f, -0.565f, f)
            drawCircle(lerp(Color(0xFF1E57A8), Color(0xFF2B74C9), f), radius = celMix(0.042f, 0.022f, f), center = Offset(nx, ny))
        }
        val hx = -0.065f + headBob
        val hy = -0.585f
        drawOval(Color(0xFF2B74C9), topLeft = Offset(hx - 0.034f, hy - 0.026f), size = Size(0.068f, 0.05f))
        drawOval(Color(0xFFF4F1EA), topLeft = Offset(hx - 0.028f, hy - 0.012f), size = Size(0.03f, 0.009f), alpha = 0.95f)
        drawOval(Color(0xFFF4F1EA), topLeft = Offset(hx - 0.026f, hy + 0.006f), size = Size(0.026f, 0.007f), alpha = 0.85f)
        drawCircle(Color(0xFF1A1A22), radius = 0.0055f, center = Offset(hx - 0.014f, hy - 0.004f))
        withTransform({
            translate(hx - 0.04f, hy + 0.004f)
            rotate(8f, Offset.Zero)
        }) {
            drawOval(Color(0xFFBFAE93), topLeft = Offset(-0.018f, -0.0055f), size = Size(0.026f, 0.011f))
        }
        val cbx = hx + 0.002f
        val cby = hy - 0.022f
        for (c in 0 until 6) {
            val a = (-15f + c * 11f + sin(t * 2.4f + c) * 2f) * CEL_DEG
            val tipX = cbx + sin(a) * 0.065f
            val tipY = cby - cos(a) * 0.065f
            drawLine(Color(0xFF3A5E8C), Offset(cbx, cby), Offset(tipX, tipY), strokeWidth = 0.0028f)
            drawOval(Color(0xFF2E7DB5), topLeft = Offset(tipX - 0.008f, tipY - 0.006f), size = Size(0.016f, 0.012f))
            drawCircle(Color(0xFF1C4F8A), radius = 0.004f, center = Offset(tipX, tipY))
        }
    }
}

/** One leg in body units (called inside the peacock's scaled frame). */
private fun DrawScope.celPeacockLeg(hipX: Float, hipY: Float, footX: Float, footY: Float) {
    val kneeX = (hipX + footX) * 0.5f + 0.012f
    val kneeY = (hipY + footY) * 0.5f
    val c = Color(0xFF8C7B67)
    drawLine(c, Offset(hipX, hipY), Offset(kneeX, kneeY), strokeWidth = 0.011f, cap = StrokeCap.Round)
    drawLine(c, Offset(kneeX, kneeY), Offset(footX, footY), strokeWidth = 0.009f, cap = StrokeCap.Round)
    drawLine(c, Offset(footX, footY), Offset(footX - 0.035f, footY + 0.004f), strokeWidth = 0.006f, cap = StrokeCap.Round)
    drawLine(c, Offset(footX, footY), Offset(footX + 0.02f, footY + 0.003f), strokeWidth = 0.006f, cap = StrokeCap.Round)
}

// --- stuck at work: a garden door opens and butterflies lead the way ----------------------------------------------

private fun DrawScope.celGardenDoor(t: Float, k: CelebrationKit) {
    val w = size.width
    val h = size.height
    val u = min(w, h)
    val open = celEaseOut(celSeg(t, 0.35f, 1.9f))
    celSky(Color(0xFFBBD2E4), Color(0xFFEDE6D2), Color(0xFFF3E5C8), 0.5f)
    celGlow(k.warmGlow, w * 0.5f, h * 0.5f, w * 0.7f, h * 0.3f, 0.35f + 0.35f * open)
    val y0 = h * 0.47f
    val y1 = h * 0.8f
    for (j in 0 until 7) {
        val i = 120 + j
        val tx = w * (j / 6f) + (k.rx[i] - 0.5f) * w * 0.08f
        val tr = u * (0.08f + 0.05f * k.rs[i])
        drawCircle(Color(0xFF8DA678), radius = tr, center = Offset(tx, y0 - tr * 0.35f))
        drawCircle(Color(0xFF7D9A6A), radius = tr * 0.75f, center = Offset(tx + tr * 0.5f, y0 - tr * 0.1f))
    }
    // The garden wall.
    drawRect(Color(0xFFB7A994), topLeft = Offset(0f, y0), size = Size(w, y1 - y0))
    val rows = 6
    val rowH = (y1 - y0) / rows
    val stoneW = w / 6f
    for (r in 0 until rows) {
        val shift = if (r % 2 == 0) 0f else stoneW * 0.5f
        for (c in 0 until 8) {
            val tone = lerp(Color(0xFFA89A84), Color(0xFFC9BCA6), k.rc[(r * 8 + c) % CEL_N])
            drawRoundRect(
                tone,
                topLeft = Offset(c * stoneW - shift + u * 0.004f, y0 + r * rowH + u * 0.004f),
                size = Size(stoneW - u * 0.008f, rowH - u * 0.008f),
                cornerRadius = CornerRadius(u * 0.012f, u * 0.012f)
            )
        }
    }
    drawRect(Color(0xFF9A8C76), topLeft = Offset(0f, y0 - u * 0.014f), size = Size(w, u * 0.024f))
    celBand(y1, h, Color(0xFF9DBA7B), Color(0xFF6C8F51))
    // The arch, and the garden behind it.
    val cx = w * 0.5f
    val dw = min(w * 0.38f, h * 0.2f)
    val dh = (y1 - y0) * 0.86f
    val left = cx - dw * 0.5f
    val right = cx + dw * 0.5f
    val springY = y1 - dh + dw * 0.5f
    val arch = k.path2
    arch.reset()
    arch.moveTo(left, y1)
    arch.lineTo(left, springY)
    arch.arcTo(Rect(left, springY - dw * 0.5f, right, springY + dw * 0.5f), 180f, 180f, false)
    arch.lineTo(right, y1)
    arch.close()
    drawPath(arch, Color(0xFF8F8169), style = Stroke(width = u * 0.04f))
    clipPath(arch) {
        celBand(y1 - dh, y1, Color(0xFFFFF2D0), Color(0xFFDCEBC0))
        celGlow(k.warmGlow, cx, y1 - dh * 0.45f, dw * 0.9f, dh * 0.6f, 0.9f)
        drawOval(Color(0xFFA9C98A), topLeft = Offset(left - dw * 0.2f, y1 - dh * 0.3f), size = Size(dw * 0.8f, dh * 0.45f))
        drawOval(Color(0xFF98BE7C), topLeft = Offset(cx - dw * 0.1f, y1 - dh * 0.26f), size = Size(dw * 0.8f, dh * 0.45f))
        val gp = k.path
        gp.reset()
        gp.moveTo(cx - dw * 0.2f, y1)
        gp.lineTo(cx - dw * 0.03f, y1 - dh * 0.28f)
        gp.lineTo(cx + dw * 0.03f, y1 - dh * 0.28f)
        gp.lineTo(cx + dw * 0.2f, y1)
        gp.close()
        drawPath(gp, Color(0xFFEFE1C0))
        for (j in 0 until 10) {
            val i = 90 + j
            val fx = if (j < 5) 0.06f + j * 0.06f else 0.64f + (j - 5) * 0.06f
            celWildflower(left + dw * fx, y1 - dh * (0.04f + 0.16f * k.ry[i]), u * 0.014f, k.rc[i], k.rp[i] * 6f)
        }
        val leafW = dw * 0.5f * (1f - 0.9f * open)
        val wood = lerp(Color(0xFF7A5034), Color(0xFF5E3D27), open)
        val dark = Color(0xFF4A3020)
        drawRect(wood, topLeft = Offset(left, y1 - dh), size = Size(leafW, dh))
        drawRect(wood, topLeft = Offset(right - leafW, y1 - dh), size = Size(leafW, dh))
        for (q in 1..3) {
            val fx = q / 4f
            drawLine(dark, Offset(left + leafW * fx, y1 - dh), Offset(left + leafW * fx, y1), strokeWidth = u * 0.003f, alpha = 0.6f)
            drawLine(dark, Offset(right - leafW * fx, y1 - dh), Offset(right - leafW * fx, y1), strokeWidth = u * 0.003f, alpha = 0.6f)
        }
        for (q in 0 until 2) {
            val sy = y1 - dh * (0.22f + q * 0.5f)
            drawLine(dark, Offset(left, sy), Offset(left + leafW, sy), strokeWidth = u * 0.006f, alpha = 0.7f)
            drawLine(dark, Offset(right - leafW, sy), Offset(right, sy), strokeWidth = u * 0.006f, alpha = 0.7f)
        }
        if (leafW > u * 0.03f) {
            drawCircle(dark, radius = u * 0.012f, center = Offset(left + leafW - u * 0.025f, y1 - dh * 0.42f), style = Stroke(width = u * 0.004f))
            drawCircle(dark, radius = u * 0.012f, center = Offset(right - leafW + u * 0.025f, y1 - dh * 0.42f), style = Stroke(width = u * 0.004f))
        }
    }
    // Ivy along the top of the wall.
    for (j in 0 until 16) {
        val i = 100 + j
        val x = w * (j / 15f) + (k.rx[i] - 0.5f) * u * 0.03f
        val deg = 180f + (k.rv[i] - 0.5f) * 70f + sin(t * 1.5f + k.rp[i] * CEL_TAU) * 5f
        celLeaf(k, x, y0 - u * 0.004f, deg, u * (0.03f + 0.02f * k.rs[i]), u * 0.02f, if (j % 2 == 0) Color(0xFF5F7F45) else Color(0xFF7E9C58), 1f)
    }
    // The winding path, the light spilling out, and flowers opening from the door towards you.
    val wp = k.path
    wp.reset()
    wp.moveTo(cx - w * 0.26f, h)
    wp.cubicTo(cx - w * 0.02f, h * 0.94f, cx - w * 0.2f, h * 0.86f, cx - dw * 0.22f, y1)
    wp.lineTo(cx + dw * 0.22f, y1)
    wp.cubicTo(cx - w * 0.06f, h * 0.86f, cx + w * 0.16f, h * 0.94f, cx + w * 0.26f, h)
    wp.close()
    drawPath(wp, Color(0xFFE2CFA8))
    if (open > 0.01f) {
        val sp = k.path
        sp.reset()
        sp.moveTo(left + dw * 0.08f, y1)
        sp.lineTo(right - dw * 0.08f, y1)
        sp.lineTo(cx + w * 0.42f, h)
        sp.lineTo(cx - w * 0.42f, h)
        sp.close()
        drawPath(
            sp,
            brush = Brush.verticalGradient(listOf(Color(0xFFFFF0C8), Color(0x00FFF0C8)), startY = y1, endY = h),
            alpha = 0.55f * open
        )
    }
    for (j in 0 until 24) {
        val i = 40 + j
        val side = if (j % 2 == 0) -1f else 1f
        val q = celClamp(((j / 2) + 0.5f) / 12f + (k.rx[i] - 0.5f) * 0.04f)
        val ex = if (side < 0f) {
            celBez(cx - w * 0.26f, cx - w * 0.02f, cx - w * 0.2f, cx - dw * 0.22f, q)
        } else {
            celBez(cx + w * 0.26f, cx + w * 0.16f, cx - w * 0.06f, cx + dw * 0.22f, q)
        }
        val ey = celBez(h, h * 0.94f, h * 0.86f, y1, q)
        val near = 1f - q
        val fx = ex + side * u * (0.02f + 0.03f * near) * (0.6f + 0.8f * k.rs[i])
        val st = 0.9f + near * 1.5f
        val bloom = celEaseOut(celSeg(t, st, st + 0.8f))
        if (bloom <= 0f) continue
        drawLine(Color(0xFF5E7F43), Offset(fx, ey), Offset(fx, ey - u * (0.015f + 0.02f * near) * bloom), strokeWidth = u * 0.003f)
        celWildflower(fx, ey - u * (0.015f + 0.02f * near) * bloom, u * (0.01f + 0.016f * near) * bloom, k.rc[i], k.rp[i] * 6f)
    }
    // Butterflies lead the way in through the door; three more keep the garden company.
    for (j in 0 until 9) {
        val i = 70 + j
        val st = 0.7f + j * 0.24f
        val e = celSeg(t, st, st + 2.8f)
        if (e <= 0f || e >= 1f) continue
        val ee = celSmooth(e)
        val ph = k.rp[i] * CEL_TAU
        val sx = w * (0.15f + 0.7f * k.rx[i])
        val ex = cx + (k.rx[i] - 0.5f) * dw * 0.4f
        val ey = y1 - dh * 0.35f
        val x = celBez(sx, sx + (k.rv[i] - 0.5f) * w * 0.5f, ex + (k.rs[i] - 0.5f) * w * 0.4f, ex, ee) + sin(t * 3f + ph) * u * 0.015f
        val y = celBez(h * 1.05f, h * 0.85f, y1 + h * 0.02f, ey, ee) + cos(t * 2.3f + ph) * u * 0.012f
        val alpha = 1f - celSmooth((e - 0.85f) / 0.15f)
        celButterflyKind(x, y, u * 0.026f * celMix(1.1f, 0.4f, ee), t * (11f + 4f * k.rv[i]) + ph, sin(t * 2f + ph) * 15f, j, alpha)
    }
    for (j in 0 until 3) {
        val i = 80 + j
        val ph = k.rp[i] * CEL_TAU
        val appear = celSmooth(celSeg(t, 1.2f + j * 0.3f, 2f + j * 0.3f))
        val x = cx + sin(t * (0.7f + 0.2f * j) + ph) * dw * (0.9f + 0.3f * j)
        val y = y0 - h * 0.03f + cos(t * (1.1f + 0.15f * j) + ph) * h * 0.04f
        celButterflyKind(x, y, u * 0.022f, t * 12f + ph, sin(t * 1.5f + ph) * 20f, j + 4, appear)
    }
}

private fun DrawScope.celButterflyKind(x: Float, y: Float, s: Float, flap: Float, deg: Float, kind: Int, alpha: Float) {
    when (kind % 4) {
        0 -> celButterfly(x, y, s, flap, deg, Color(0xFFE7A24A), Color(0xFFF3C77A), alpha)
        1 -> celButterfly(x, y, s, flap, deg, Color(0xFF7FA7D8), Color(0xFFBFD7F0), alpha)
        2 -> celButterfly(x, y, s, flap, deg, Color(0xFFF4EEDC), Color(0xFFE3D6B5), alpha)
        else -> celButterfly(x, y, s, flap, deg, Color(0xFFC98BB9), Color(0xFFE7C1DC), alpha)
    }
}

// --- restless: wind through tall grass, gliding birds, the sea settling -------------------------------------------

private fun DrawScope.celShore(t: Float, k: CelebrationKit) {
    val w = size.width
    val h = size.height
    val u = min(w, h)
    val calm = celSmooth(celSeg(t, 0.2f, 3.4f))
    val wind = celMix(1f, 0.28f, calm)
    val travel = celTravel(t, 0.2f, 3.4f, 0.28f)
    celSky(Color(0xFF9CBFDA), Color(0xFFE6E3D6), Color(0xFFF3DFC0), 0.52f)
    val hz = h * 0.56f
    celGlow(k.warmGlow, w * 0.7f, hz - h * 0.01f, w * 0.6f, h * 0.12f, 0.6f)
    for (j in 0 until 4) {
        val i = 140 + j
        val cx = w * (celFrac(k.rx[i] + travel * 0.02f) * 1.4f - 0.2f)
        val cy = h * (0.08f + 0.3f * k.ry[i])
        drawOval(Color(0xFFF7F3EA), topLeft = Offset(cx - w * 0.22f, cy - h * 0.012f), size = Size(w * 0.44f, h * 0.024f), alpha = 0.55f)
        drawOval(Color(0xFFF7F3EA), topLeft = Offset(cx - w * 0.12f, cy - h * 0.022f), size = Size(w * 0.26f, h * 0.026f), alpha = 0.45f)
    }
    // The sea, its waves easing as the wind drops.
    celBand(hz, h * 0.82f, Color(0xFF7FA6BC), Color(0xFF9CC0C0))
    celGlow(k.warmGlow, w * 0.7f, hz + h * 0.03f, w * 0.2f, h * 0.03f, 0.5f)
    val p = k.path
    for (j in 0 until 7) {
        val fy = j / 6f
        val y = hz + (h * 0.8f - hz) * (0.08f + 0.88f * fy * fy)
        val amp = u * (0.003f + 0.012f * fy) * wind
        p.reset()
        for (q in 0..24) {
            val x = w * q / 24f
            val yy = y + amp * sin(x / w * CEL_TAU * (2f + j * 0.3f) + t * (1.2f + 0.3f * j) + j)
            if (q == 0) p.moveTo(x, yy) else p.lineTo(x, yy)
        }
        drawPath(p, Color(0xFFF4F6F2), alpha = 0.18f + 0.22f * fy, style = Stroke(width = u * (0.0015f + 0.003f * fy), cap = StrokeCap.Round))
    }
    // Sand, the foam line breathing in and out.
    celHill(k.path, h * 0.8f, h * 0.004f, 1f, Color(0xFFE7D6B3))
    val foamY = h * 0.805f + sin(t * 0.8f) * u * 0.012f * wind
    p.reset()
    for (q in 0..24) {
        val x = w * q / 24f
        val yy = foamY + sin(x / w * CEL_TAU * 1.5f + t * 0.6f) * u * 0.004f
        if (q == 0) p.moveTo(x, yy) else p.lineTo(x, yy)
    }
    drawPath(p, Color(0xFFFFFFFF), alpha = 0.6f, style = Stroke(width = u * 0.005f, cap = StrokeCap.Round))
    celHill(k.path, h * 0.87f, h * 0.02f, 3.6f, Color(0xFFD8C49A))
    celHill(k.path, h * 0.93f, h * 0.015f, 5.1f, Color(0xFFC8B383))
    celFarBirds(k, 50, 6, t, 0.4f, 0.12f, Color(0xFF5F5B58), 0.6f, 0.045f, 1.3f)
    // Seeds carried on the wind.
    for (j in 0 until 24) {
        val i = 60 + j
        val x = w * (celFrac(k.rx[i] + travel * (0.05f + 0.05f * k.rv[i])) * 1.2f - 0.1f)
        val y = h * (0.45f + 0.45f * k.ry[i]) + sin(t * 1.3f + k.rp[i] * CEL_TAU) * u * 0.03f
        val r = u * (0.004f + 0.004f * k.rs[i])
        drawCircle(Color(0xFFFFFFFF), radius = r * 2.4f, center = Offset(x, y), alpha = 0.12f)
        drawCircle(Color(0xFFFFFDF6), radius = r, center = Offset(x, y), alpha = 0.75f)
    }
    celGrass(k, 0, 46, t, 0.86f, 1.02f, 0.2f, wind, Color(0xFFA7A066), Color(0xFF8D9757))
}
