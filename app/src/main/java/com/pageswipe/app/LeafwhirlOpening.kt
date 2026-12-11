package com.pageswipe.app

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

// ---------------------------------------------------------------------------
// v3.1 Leafwhirl opening: on a cold start only, a parchment page where a ring of
// small gold and green leaves swirls in and settles around the "Leafwhirl"
// wordmark, "BOOKS THAT KNOW YOU" beneath, then a soft cross-fade into the app.
// It is an overlay: the app composes and loads underneath at the same time.
// About 1.4 s; a tap (or Back) skips it. Calm motion: wordmark + tagline fade, 700 ms.
// All motion is read in the draw phase from two Animatables; the leaves, paths and
// brushes are built once.
// ---------------------------------------------------------------------------

/** Process-wide opening state: the opening plays once per process (a real cold start). */
object LeafwhirlOpening {
    /** The same colour as the window background and the API 31+ splash background (res/values/leafwhirl_colors.xml). */
    val Parchment = Color(0xFFEFE3C8)

    private var coldStartClaimed = false

    /** True while the opening covers the app; other moments (dialogs, little surprises) can wait for it. */
    var isPlaying by mutableStateOf(false)
        private set

    /** Returns true exactly once per process, for the first fresh activity start. */
    fun claimColdStart(): Boolean {
        if (coldStartClaimed) return false
        coldStartClaimed = true
        isPlaying = true
        return true
    }

    internal fun markFinished() {
        isPlaying = false
    }
}

private val LeafwhirlInk = Color(0xFF2E2318)
private val OpeningGold = Color(0xFFA8823A)
private val OpeningGoldDeep = Color(0xFF8A6A2C)
private val OpeningLeafGold = Color(0xFFC9A35A)
private val OpeningLeafAmber = Color(0xFFB9853A)
private val OpeningLeafGreen = Color(0xFF6F7F45)
private val OpeningLeafSage = Color(0xFF8E9A5E)
private val OpeningVein = Color(0x66FFF6E0)

private const val LEAF_COUNT = 24

/** Timeline (ms) of the full opening. */
private const val SWIRL_END = 950f
private const val WORD_IN_START = 330f
private const val WORD_IN_END = 800f
private const val TAG_IN_START = 560f
private const val TAG_IN_END = 960f
private const val HOLD_END = 1050f
private const val FADE_OUT_MS = 400

/** Calm motion timeline (ms): fade in, hold, fade out = 700 ms. */
private const val CALM_IN_END = 240f
private const val CALM_HOLD_END = 440f
private const val CALM_FADE_OUT_MS = 260

private const val SKIP_FADE_MS = 240

/**
 * The cold-start opening overlay. Draw it above the app's content; it calls [onFinished] once,
 * after its own fade-out (or a skip).
 */
@Composable
fun LeafwhirlOpeningOverlay(calmMotion: Boolean, onFinished: () -> Unit, modifier: Modifier = Modifier) {
    val clock = remember { Animatable(0f) }
    val exit = remember { Animatable(0f) }
    var skip by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    val latestFinished = rememberUpdatedState(onFinished)
    val calm = remember { calmMotion }

    LaunchedEffect(skip) {
        if (!skip) {
            val end = if (calm) CALM_HOLD_END else HOLD_END
            clock.animateTo(end, tween(durationMillis = end.toInt(), easing = LinearEasing))
        }
        val fade = when {
            skip -> SKIP_FADE_MS
            calm -> CALM_FADE_OUT_MS
            else -> FADE_OUT_MS
        }
        exit.animateTo(1f, tween(durationMillis = fade, easing = FastOutSlowInEasing))
        if (!done) {
            done = true
            LeafwhirlOpening.markFinished()
            latestFinished.value()
        }
    }

    // Rotation or a fold mid-opening drops the overlay: never leave the "playing" flag on.
    DisposableEffect(Unit) {
        onDispose { LeafwhirlOpening.markFinished() }
    }

    BackHandler(enabled = !skip && !done) { skip = true }

    val leaves = remember { OpeningLeaves.create(LEAF_COUNT, seed = 1729) }
    val leafPath = remember { openingLeafPath() }
    val veinPath = remember { openingVeinPath() }
    val veinStroke = remember { Stroke(width = 0.045f) }
    val trailStroke = remember { Stroke(width = 2.2f) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer { alpha = 1f - exit.value }
            .pointerInput(Unit) {
                detectTapGestures(onPress = { skip = true })
            }
            .semantics { contentDescription = "Leafwhirl. Books that know you." }
            .drawWithCache {
                val w = size.width
                val h = size.height
                val glow = Brush.radialGradient(
                    colors = listOf(Color(0xFFFAF2DE), Color(0xFFF3E8CF), LeafwhirlOpening.Parchment),
                    center = Offset(w * 0.5f, h * 0.47f),
                    radius = maxOf(w, h) * 0.62f
                )
                val wash1 = Brush.radialGradient(
                    colors = listOf(Color(0x1FB08A4A), Color(0x00B08A4A)),
                    center = Offset(w * 0.18f, h * 0.16f),
                    radius = w * 0.55f
                )
                val wash2 = Brush.radialGradient(
                    colors = listOf(Color(0x1A8E9A5E), Color(0x008E9A5E)),
                    center = Offset(w * 0.86f, h * 0.78f),
                    radius = w * 0.6f
                )
                val wash3 = Brush.radialGradient(
                    colors = listOf(Color(0x14A0703A), Color(0x00A0703A)),
                    center = Offset(w * 0.78f, h * 0.12f),
                    radius = w * 0.38f
                )
                val vignette = Brush.radialGradient(
                    colors = listOf(Color(0x00000000), Color(0x00000000), Color(0x2E5A3E1E)),
                    center = Offset(w * 0.5f, h * 0.46f),
                    radius = maxOf(w, h) * 0.78f
                )
                this.onDrawBehind {
                    drawRect(LeafwhirlOpening.Parchment)
                    drawRect(glow)
                    drawRect(wash1)
                    drawRect(wash2)
                    drawRect(wash3)
                    drawRect(vignette)
                }
            }
    ) {
        if (!calm) {
            // The swirl: only this layer redraws each frame.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        val t = (clock.value / SWIRL_END).coerceIn(0f, 1f)
                        val cx = size.width * 0.5f
                        // The centre of the wordmark + tagline block (the Column below sits 14 dp above centre).
                        val cy = size.height * 0.5f - 14.dp.toPx()
                        val rx = min(size.width * 0.40f, 210.dp.toPx())
                        val ry = rx * 0.64f
                        val leafSize = (rx * 0.13f).coerceIn(12.dp.toPx(), 22.dp.toPx())
                        drawOpeningTrails(t, cx, cy, rx, ry, trailStroke)
                        drawLeafRing(leaves, t, cx, cy, rx, ry, leafSize, leafPath, veinPath, veinStroke)
                    }
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .offset(y = (-14).dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(color = LeafwhirlInk)) { append("Leaf") }
                    withStyle(SpanStyle(color = OpeningGold)) { append("whirl") }
                },
                fontFamily = FontFamily.Serif,
                fontSize = 44.sp,
                maxLines = 1,
                modifier = Modifier.graphicsLayer {
                    val a = if (calm) {
                        (clock.value / CALM_IN_END).coerceIn(0f, 1f)
                    } else {
                        FastOutSlowInEasing.transform(((clock.value - WORD_IN_START) / (WORD_IN_END - WORD_IN_START)).coerceIn(0f, 1f))
                    }
                    alpha = a
                    if (!calm) {
                        val s = 0.965f + 0.035f * a
                        scaleX = s
                        scaleY = s
                    }
                }
            )
            Spacer(modifier = Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .width(54.dp)
                    .height(1.dp)
                    .graphicsLayer {
                        val a = if (calm) {
                            (clock.value / CALM_IN_END).coerceIn(0f, 1f)
                        } else {
                            ((clock.value - TAG_IN_START) / (TAG_IN_END - TAG_IN_START)).coerceIn(0f, 1f)
                        }
                        alpha = a * 0.7f
                        scaleX = if (calm) 1f else 0.4f + 0.6f * FastOutSlowInEasing.transform(a)
                    }
                    .drawBehind { drawRect(OpeningGold) }
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                "BOOKS THAT KNOW YOU",
                color = OpeningGoldDeep,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 3.4.sp,
                maxLines = 1,
                modifier = Modifier.graphicsLayer {
                    alpha = if (calm) {
                        (clock.value / CALM_IN_END).coerceIn(0f, 1f)
                    } else {
                        FastOutSlowInEasing.transform(((clock.value - TAG_IN_START) / (TAG_IN_END - TAG_IN_START)).coerceIn(0f, 1f))
                    }
                }
            )
        }
    }
}

/**
 * A one-shot gold-leaf swirl over transparent ground (no parchment, no wordmark), for little moments
 * elsewhere in the app (for example a secret prescription). Leaves swirl in to a ring around the centre,
 * then drift outward and fade. Calls [onFinished] once. Calm motion: nothing is drawn; it finishes at once.
 */
@Composable
fun LeafWhirlBurst(calmMotion: Boolean, onFinished: () -> Unit, modifier: Modifier = Modifier) {
    val clock = remember { Animatable(0f) }
    val latestFinished = rememberUpdatedState(onFinished)
    val calm = remember { calmMotion }
    LaunchedEffect(Unit) {
        if (!calm) {
            clock.animateTo(1600f, tween(durationMillis = 1600, easing = LinearEasing))
        }
        latestFinished.value()
    }
    if (calm) return
    val leaves = remember { OpeningLeaves.create(LEAF_COUNT, seed = 4242) }
    val leafPath = remember { openingLeafPath() }
    val veinPath = remember { openingVeinPath() }
    val veinStroke = remember { Stroke(width = 0.045f) }
    val trailStroke = remember { Stroke(width = 2.2f) }
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                val ms = clock.value
                val t = (ms / SWIRL_END).coerceIn(0f, 1f)
                val out = ((ms - 1050f) / 550f).coerceIn(0f, 1f)
                val cx = size.width * 0.5f
                val cy = size.height * 0.46f
                val grow = 1f + 0.9f * FastOutSlowInEasing.transform(out)
                val rx = min(size.width * 0.40f, 210.dp.toPx()) * grow
                val ry = rx * 0.64f
                val leafSize = (min(size.width * 0.40f, 210.dp.toPx()) * 0.13f).coerceIn(12.dp.toPx(), 22.dp.toPx())
                val fade = 1f - out
                if (fade > 0f) {
                    drawOpeningTrails(t, cx, cy, rx, ry, trailStroke, fade)
                    drawLeafRing(leaves, t, cx, cy, rx, ry, leafSize, leafPath, veinPath, veinStroke, fade)
                }
            }
    )
}

// ---------------------------------------------------------------------------
// Drawing
// ---------------------------------------------------------------------------

/** Precomputed per-leaf numbers (parallel arrays: no per-frame allocation). */
private class OpeningLeaves(
    val count: Int,
    val angle: FloatArray,
    val radius: FloatArray,
    val spin: FloatArray,
    val delay: FloatArray,
    val size: FloatArray,
    val tilt: FloatArray,
    val aspect: FloatArray,
    val color: Array<Color>
) {
    companion object {
        fun create(count: Int, seed: Int): OpeningLeaves {
            val rnd = Random(seed)
            val angle = FloatArray(count)
            val radius = FloatArray(count)
            val spin = FloatArray(count)
            val delay = FloatArray(count)
            val size = FloatArray(count)
            val tilt = FloatArray(count)
            val aspect = FloatArray(count)
            val palette = arrayOf(OpeningLeafGold, OpeningLeafGreen, OpeningLeafAmber, OpeningLeafSage)
            val colors = Array(count) { OpeningLeafGold }
            for (i in 0 until count) {
                angle[i] = (2.0 * PI * i / count).toFloat() + (rnd.nextFloat() - 0.5f) * 0.16f
                radius[i] = 0.92f + rnd.nextFloat() * 0.16f
                spin[i] = (1.2 * PI).toFloat() + rnd.nextFloat() * PI.toFloat() * 0.8f
                delay[i] = rnd.nextFloat() * 0.22f
                size[i] = 0.72f + rnd.nextFloat() * 0.46f
                tilt[i] = (rnd.nextFloat() - 0.5f) * 50f
                aspect[i] = 0.85f + rnd.nextFloat() * 0.3f
                colors[i] = palette[i % palette.size]
            }
            return OpeningLeaves(count, angle, radius, spin, delay, size, tilt, aspect, colors)
        }
    }
}

/** A small almond leaf along +x, unit length, stem at the origin. */
private fun openingLeafPath(): Path = Path().apply {
    moveTo(-0.14f, 0f)
    lineTo(0f, 0f)
    cubicTo(0.22f, -0.34f, 0.68f, -0.32f, 1f, 0f)
    cubicTo(0.68f, 0.30f, 0.22f, 0.32f, 0f, 0f)
    close()
}

private fun openingVeinPath(): Path = Path().apply {
    moveTo(0.02f, 0f)
    lineTo(0.84f, 0f)
    moveTo(0.34f, 0f)
    lineTo(0.5f, -0.12f)
    moveTo(0.52f, 0f)
    lineTo(0.68f, 0.1f)
}

private fun DrawScope.drawLeafRing(
    leaves: OpeningLeaves,
    t: Float,
    cx: Float,
    cy: Float,
    rx: Float,
    ry: Float,
    leafSize: Float,
    leafPath: Path,
    veinPath: Path,
    veinStroke: Stroke,
    fade: Float = 1f
) {
    for (i in 0 until leaves.count) {
        val d = leaves.delay[i]
        val p = ((t - d) / (1f - d)).coerceIn(0f, 1f)
        if (p <= 0f) continue
        val e = FastOutSlowInEasing.transform(p)
        val rest = 1f - e
        val a = leaves.angle[i] - leaves.spin[i] * rest
        val spread = 1f + 1.9f * rest * rest + 0.35f * rest
        val r = leaves.radius[i] * spread
        val x = cx + cos(a) * rx * r
        val y = cy + sin(a) * ry * r
        // Settled: lying along the ring like a wreath; in flight: tumbling.
        val tangent = a * (180f / PI.toFloat()) + 90f
        val rot = tangent + leaves.tilt[i] - rest * 420f
        val s = leafSize * leaves.size[i] * (0.7f + 0.3f * e)
        val alpha = (p * 5f).coerceAtMost(1f) * fade
        withTransform({
            translate(left = x, top = y)
            rotate(degrees = rot, pivot = Offset.Zero)
            scale(scaleX = s, scaleY = s * leaves.aspect[i], pivot = Offset.Zero)
        }) {
            drawPath(leafPath, color = leaves.color[i], alpha = alpha)
            drawPath(veinPath, color = OpeningVein, alpha = alpha, style = veinStroke)
        }
    }
}

/** Two faint gold wind trails that circle in and fade as the leaves settle. */
private fun DrawScope.drawOpeningTrails(
    t: Float,
    cx: Float,
    cy: Float,
    rx: Float,
    ry: Float,
    stroke: Stroke,
    fade: Float = 1f
) {
    val life = (if (t < 0.2f) t / 0.2f else (1f - t) / 0.8f).coerceIn(0f, 1f) * fade
    if (life <= 0f) return
    val rest = 1f - FastOutSlowInEasing.transform(t)
    for (k in 0 until 2) {
        val grow = 1.08f + 0.9f * rest + k * 0.18f
        val w = rx * 2f * grow
        val h = ry * 2f * grow
        val start = t * 300f + k * 170f
        drawArc(
            color = OpeningGold,
            startAngle = start,
            sweepAngle = 110f - k * 30f,
            useCenter = false,
            topLeft = Offset(cx - w / 2f, cy - h / 2f),
            size = Size(w, h),
            alpha = 0.32f * life,
            style = stroke
        )
    }
}
