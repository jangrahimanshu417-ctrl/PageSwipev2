package com.pageswipe.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindowProvider
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.atan2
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
 *
 * v3.0.0: eight more scenes (rejected, lost, comparing, guilty, family, grateful, proud, hopeful) in the same style;
 * the 16 earlier scenes are unchanged. The words are crisp serif with no text shadow (the soft veil behind them keeps
 * them legible), and Back ends the scene at once.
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
    WINDSWEPT_SHORE(false, Color(0xFF22303A), Color(0xFF9EC0DA), Color(0xFFF4E2C2), Color(0xFFF7F4EE), Color(0xFFE3B341)),
    WINDOW_MORNING(false, Color(0xFF2E2418), Color(0xFFA9C8E2), Color(0xFFF6DDB4), Color(0xFFF4C98A), Color(0xFFB9783A)),
    MISTY_VALLEY(false, Color(0xFF22303A), Color(0xFFB9C9D6), Color(0xFFF1E6D2), Color(0xFFF2D49A), Color(0xFFE0A45A)),
    SEEDLING_STAR(true, Color(0xFFF7EBD2), Color(0xFF0E1530), Color(0xFF2E3A62), Color(0xFFF6E3EA), Color(0xFFE9C46A)),
    HAMMOCK_SHADE(false, Color(0xFF26301F), Color(0xFFC9DCC0), Color(0xFFF2E8CF), Color(0xFFF3D3DA), Color(0xFFD9A441)),
    HAWK_RIDGE(false, Color(0xFF2A2433), Color(0xFF7E9CC8), Color(0xFFF6D2A6), Color(0xFFF2C46E), Color(0xFFB8742E)),
    HOME_DUSK(true, Color(0xFFF7EBD2), Color(0xFF1A2348), Color(0xFFD99A78), Color(0xFFF6D28A), Color(0xFFE07B39)),
    RAIN_CLEARS(false, Color(0xFF22303A), Color(0xFF9CC7DF), Color(0xFFF1E6D6), Color(0xFFA9C8E8), Color(0xFFF2D57A)),
    STAR_COMPASS(true, Color(0xFFF7EBD2), Color(0xFF0F1631), Color(0xFF3A4672), Color(0xFFF4E9C8), Color(0xFFE9C46A)),
    TWIN_BLOOMS(false, Color(0xFF2E2418), Color(0xFFB9D3E6), Color(0xFFF6E3CF), Color(0xFFF6CC4A), Color(0xFF7A4E26)),
    PAPER_BOAT(false, Color(0xFF22303A), Color(0xFFA9C6DA), Color(0xFFF3E4CC), Color(0xFFF7F2E8), Color(0xFFE3B341)),
    HOME_WINDOWS(true, Color(0xFFF7EBD2), Color(0xFF1D2652), Color(0xFFD89C7C), Color(0xFFF6D28A), Color(0xFFE07B39)),
    RISING_LANTERNS(true, Color(0xFFF7EBD2), Color(0xFF2E335E), Color(0xFFF2C9A4), Color(0xFFF6DDE3), Color(0xFFE9B46A)),
    GOLD_LEAVES(false, Color(0xFF2E2418), Color(0xFF8DB8E0), Color(0xFFFBE6BC), Color(0xFFF2C14E), Color(0xFFB8742E)),
    DAWN_SEED(false, Color(0xFF2A2433), Color(0xFF86AEDA), Color(0xFFFCE6BF), Color(0xFFF8E7A0), Color(0xFFE5A23A));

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
            "woke" -> WINDOW_MORNING
            "uncertain" -> MISTY_VALLEY
            "doubting" -> SEEDLING_STAR
            "burnout" -> HAMMOCK_SHADE
            "bigday" -> HAWK_RIDGE
            "homesick" -> HOME_DUSK
            "rejected" -> RAIN_CLEARS
            "lost" -> STAR_COMPASS
            "comparing" -> TWIN_BLOOMS
            "guilty" -> PAPER_BOAT
            "family" -> HOME_WINDOWS
            "grateful" -> RISING_LANTERNS
            "proud" -> GOLD_LEAVES
            "hopeful" -> DAWN_SEED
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
    val grads = CelGradients()

    /** Scratch coordinates for scenes that need positions twice in a frame (compass rose, stem tips). */
    val pt = FloatArray(64)
    val warmGlow: Brush = celUnitRadial(Color(0xFFFFE3AE), 0.9f)
    val coolGlow: Brush = celUnitRadial(Color(0xFFE6ECFF), 0.55f)
    val roseGlow: Brush = celUnitRadial(Color(0xFFF9CFD6), 0.8f)
    val lightVeil: Brush = celUnitRadial(Color(0xFFFBF4E6), 0.78f)
    val darkVeil: Brush = celUnitRadial(Color(0xFF0C1226), 0.5f)
    val mistGlow: Brush = celUnitRadial(Color(0xFFF3F1EA), 0.85f)
    val fireGlow: Brush = celUnitRadial(Color(0xFFFFC36E), 0.95f)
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

private const val CEL_GRAD_SLOTS = 12
private const val CEL_GRAD_TWO = -1f
private const val CEL_GRAD_RADIAL = -2f

/**
 * v3.5.2: the skies, bands and sunbeam fans reuse their gradient brush (and so its shader) from frame to frame while
 * colours and span are unchanged; most scenes settle after their first seconds, and the constant ones never change.
 * A small round-robin cache: a miss costs what every frame used to cost, a hit allocates nothing.
 */
private class CelGradients {
    private val c0 = LongArray(CEL_GRAD_SLOTS)
    private val c1 = LongArray(CEL_GRAD_SLOTS)
    private val c2 = LongArray(CEL_GRAD_SLOTS)
    private val f0 = FloatArray(CEL_GRAD_SLOTS)
    private val f1 = FloatArray(CEL_GRAD_SLOTS)
    private val f2 = FloatArray(CEL_GRAD_SLOTS)
    private val f3 = FloatArray(CEL_GRAD_SLOTS)
    private val brushes = arrayOfNulls<Brush>(CEL_GRAD_SLOTS)
    private var next = 0

    private fun find(a: Long, b: Long, c: Long, p: Float, q: Float, r: Float, s: Float): Brush? {
        for (i in 0 until CEL_GRAD_SLOTS) {
            val brush = brushes[i] ?: continue
            if (c0[i] == a && c1[i] == b && c2[i] == c && f0[i] == p && f1[i] == q && f2[i] == r && f3[i] == s) return brush
        }
        return null
    }

    private fun keep(brush: Brush, a: Long, b: Long, c: Long, p: Float, q: Float, r: Float, s: Float): Brush {
        val i = next
        next = (next + 1) % CEL_GRAD_SLOTS
        brushes[i] = brush
        c0[i] = a
        c1[i] = b
        c2[i] = c
        f0[i] = p
        f1[i] = q
        f2[i] = r
        f3[i] = s
        return brush
    }

    /** Three-stop vertical gradient (top, [mid] at [midStop], bottom) from [y0] to [y1]. */
    fun vertical3(top: Color, mid: Color, bottom: Color, midStop: Float, y0: Float, y1: Float): Brush {
        val a = top.value.toLong()
        val b = mid.value.toLong()
        val c = bottom.value.toLong()
        return find(a, b, c, midStop, y0, y1, 0f)
            ?: keep(Brush.verticalGradient(0f to top, midStop to mid, 1f to bottom, startY = y0, endY = y1), a, b, c, midStop, y0, y1, 0f)
    }

    /** Two-colour vertical gradient from [y0] to [y1]. */
    fun vertical2(top: Color, bottom: Color, y0: Float, y1: Float): Brush {
        val a = top.value.toLong()
        val b = bottom.value.toLong()
        return find(a, b, 0L, CEL_GRAD_TWO, y0, y1, 0f)
            ?: keep(Brush.verticalGradient(listOf(top, bottom), startY = y0, endY = y1), a, b, 0L, CEL_GRAD_TWO, y0, y1, 0f)
    }

    /** [color] fading out radially from (cx, cy) over [radius]. */
    fun radialFade(color: Color, cx: Float, cy: Float, radius: Float): Brush {
        val a = color.value.toLong()
        return find(a, 0L, 0L, CEL_GRAD_RADIAL, cx, cy, radius)
            ?: keep(
                Brush.radialGradient(0f to color, 1f to color.copy(alpha = 0f), center = Offset(cx, cy), radius = radius),
                a, 0L, 0L, CEL_GRAD_RADIAL, cx, cy, radius
            )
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
    onFading: () -> Unit = {},
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scene = remember(moodKey) { CelebrationScene.forKey(moodKey) }
    val kit = remember(moodKey) { CelebrationKit(4049 + moodKey.hashCode()) }
    val clock = remember { mutableFloatStateOf(0f) }
    val fadeAt = remember { floatArrayOf(CEL_FADE_AT) }
    val finished = remember { booleanArrayOf(false) }
    val latestCovered by rememberUpdatedState(onCovered)
    val latestFinished by rememberUpdatedState(onFinished)
    val latestFading by rememberUpdatedState(onFading)
    // v3.5.2: with calmMotion the words only fade in (no slide, no drawn-out rule).
    val rise = if (calmMotion) 0f else with(LocalDensity.current) { 16.dp.toPx() }
    // v3.4.0: the scenes are drawn in min(width, height) units across the whole window, so they fill landscape and
    // tablet screens; the words keep their place in the scene's soft veil: a little higher and smaller on a phone
    // held sideways (with a large font they scroll rather than fall off), a little larger on tablets.
    val configuration = LocalConfiguration.current
    val shortScreen = configuration.screenHeightDp < 480
    val bigScreen = min(configuration.screenWidthDp, configuration.screenHeightDp) >= 600
    val headlineSp = if (shortScreen) 26f else if (bigScreen) 34f else 30f

    LaunchedEffect(Unit) {
        launch { SoftChime.play(context) }
        var start = -1L
        var covered = false
        var fading = false
        while (true) {
            val now = withFrameNanos { it }
            // v3.5.2: Back may have ended the scene between frames; fire nothing after onFinished.
            if (finished[0]) break
            if (start < 0L) start = now
            val sec = (now - start) / 1_000_000_000f
            clock.floatValue = sec
            if (!covered && sec >= CEL_IN && sec < fadeAt[0]) {
                covered = true
                // The scene is opaque now: drop the dialog's dim so the fade-out reveals the app as it is.
                runCatching { (view.parent as? DialogWindowProvider)?.window?.setDimAmount(0f) }
                latestCovered()
            }
            // v3.3.0: the fade-out is starting (the Pharmacy reader shows the garden underneath from here).
            if (!fading && sec >= fadeAt[0]) {
                fading = true
                latestFading()
            }
            if (sec >= fadeAt[0] + CEL_FADE) break
        }
        if (!finished[0]) {
            finished[0] = true
            latestFinished()
        }
    }

    // Back skips straight to the end (callers inside a Dialog close on onFinished, as before).
    BackHandler {
        if (!finished[0]) {
            finished[0] = true
            latestFinished()
        }
    }

    val ink = scene.ink
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = celMaster(clock.floatValue, fadeAt[0]) }
            .pointerInput(Unit) {
                detectTapGestures(onTap = {
                    // v3.5.2: taps count once the scene covers the reader, so the second half of a double tap on
                    // "Yes, thanks" can't skip the celebration and the garden behind it (Back still ends it any time).
                    val now = clock.floatValue
                    if (now >= CEL_IN && now < fadeAt[0]) fadeAt[0] = now
                })
            }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            // A window too small to paint in (scene maths would divide by zero, and gradients need a radius > 0).
            if (size.width < 1f || size.height < 1f) return@Canvas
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
                .verticalScroll(rememberScrollState(), enabled = shortScreen)
                .padding(horizontal = 30.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height((configuration.screenHeightDp * (if (shortScreen) 0.17f else 0.235f)).dp))
            Text(
                // Echoes the check-in question (PharmacyGuide.checkInQuestion): good-day feelings were never asked "lighter?".
                text = if (PharmacyGuide.isGoodDay(moodKey)) "Glad it added a little light." else "Glad you feel a little lighter.",
                color = ink.copy(alpha = 0.88f),
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                fontSize = 17.sp,
                textAlign = TextAlign.Center,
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
                        if (!calmMotion) scaleX = 0.2f + 0.8f * r
                    }
                    .background(ink.copy(alpha = 0.5f))
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = "You can come here anytime you want.",
                color = ink,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Medium,
                fontSize = headlineSp.sp,
                lineHeight = (headlineSp * 1.27f).sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .widthIn(max = if (bigScreen) 620.dp else 520.dp)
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

private fun DrawScope.celSky(k: CelebrationKit, top: Color, mid: Color, bottom: Color, midStop: Float) {
    drawRect(brush = k.grads.vertical3(top, mid, bottom, midStop, 0f, Float.POSITIVE_INFINITY))
}

private fun DrawScope.celBand(k: CelebrationKit, y0: Float, y1: Float, top: Color, bottom: Color) {
    if (y1 <= y0) return
    drawRect(
        brush = k.grads.vertical2(top, bottom, y0, y1),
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
private fun DrawScope.celRays(k: CelebrationKit, p: Path, cx: Float, cy: Float, len: Float, fromDeg: Float, toDeg: Float, count: Int, halfWidthDeg: Float, color: Color, alpha: Float) {
    if (alpha <= 0.005f || len < 1f) return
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
        brush = k.grads.radialFade(color, cx, cy, len),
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
        CelebrationScene.WINDOW_MORNING -> celWindowMorning(t, k)
        CelebrationScene.MISTY_VALLEY -> celMistyValley(t, k)
        CelebrationScene.SEEDLING_STAR -> celSeedlingStar(t, k)
        CelebrationScene.HAMMOCK_SHADE -> celHammock(t, k)
        CelebrationScene.HAWK_RIDGE -> celHawkRidge(t, k)
        CelebrationScene.HOME_DUSK -> celHomeDusk(t, k)
        CelebrationScene.RAIN_CLEARS -> celRainClears(t, k)
        CelebrationScene.STAR_COMPASS -> celStarCompass(t, k)
        CelebrationScene.TWIN_BLOOMS -> celTwinBlooms(t, k)
        CelebrationScene.PAPER_BOAT -> celPaperBoat(t, k)
        CelebrationScene.HOME_WINDOWS -> celHomeWindows(t, k)
        CelebrationScene.RISING_LANTERNS -> celRisingLanterns(t, k)
        CelebrationScene.GOLD_LEAVES -> celGoldLeaves(t, k)
        CelebrationScene.DAWN_SEED -> celDawnSeed(t, k)
    }
}

/** calmMotion: the mood's sky, a soft glow and one bloom opening slowly. No particles. */
private fun DrawScope.celCalmScene(scene: CelebrationScene, t: Float, k: CelebrationKit) {
    val w = size.width
    val h = size.height
    val u = min(w, h)
    drawRect(brush = k.grads.vertical2(scene.top, scene.bottom, 0f, Float.POSITIVE_INFINITY))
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
    celSky(k, Color(0xFF9DB7C9), Color(0xFFE8D4CF), Color(0xFFF3E1D4), 0.45f)
    celGlow(k.warmGlow, w * 0.62f, horizon - h * 0.02f, w * 0.55f, h * 0.15f, 0.55f)
    celHill(k.path, horizon - h * 0.012f, h * 0.01f, 0.4f, Color(0xFFA2B5A7))
    celHill(k.path, horizon + h * 0.004f, h * 0.007f, 2.3f, Color(0xFF819D8F))
    celBand(k, horizon + h * 0.008f, h, Color(0xFFBCD2CD), Color(0xFF4F7F86))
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
    celSky(k, 
        lerp(Color(0xFF8C95A2), Color(0xFF86B4DD), part),
        lerp(Color(0xFFB4BAC0), Color(0xFFDCE9EE), part),
        lerp(Color(0xFFC3C6C2), Color(0xFFF6E6BE), part),
        0.5f
    )
    val sunX = w * 0.5f
    val sunY = h * 0.05f
    celGlow(k.warmGlow, sunX, sunY, w * 0.8f, w * 0.8f, 0.9f * part)
    val drift = sin(t * 0.3f) * 3f
    celRays(k, k.path, sunX, sunY, h * 0.95f, 28f + drift, 152f + drift, 9, 3.2f + 0.4f * sin(t * 0.5f), Color(0xFFFFF1C9), 0.32f * part)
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
    celSky(k, Color(0xFF0D1430), Color(0xFF1F2B52), Color(0xFF3A4672), 0.55f)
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
    celBand(k, h * 0.71f, h * 0.83f, Color(0xFF27345B), Color(0xFF1A2442))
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
    celSky(k, Color(0xFFA6C4DF), lerp(Color(0xFFEADFD0), Color(0xFFF3E3C6), warm), Color(0xFFF6D7AE), 0.55f)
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
    celSky(k, Color(0xFFC6A8C8), Color(0xFFF0CAC6), Color(0xFFF7E2D4), 0.5f)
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
    celSky(k, 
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
    celBand(k, h * 0.75f, h, lerp(Color(0xFF4F557C), Color(0xFFC9B3B8), d), lerp(Color(0xFF2E3456), Color(0xFF8E8FAE), d))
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
    celSky(k, 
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
    celBand(k, wy, h, lerp(Color(0xFF6D8592), Color(0xFF9FD0D8), clear), lerp(Color(0xFF4F6573), Color(0xFF5E9DB1), clear))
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
    celSky(k, 
        lerp(Color(0xFF7484AE), Color(0xFF8DB4D8), dawn),
        lerp(Color(0xFFE4A68C), Color(0xFFF4D9AA), dawn),
        lerp(Color(0xFFF0BE8C), Color(0xFFFBE7C0), dawn),
        0.6f
    )
    val sunX = w * 0.5f
    val sunY = h * celMix(0.72f, 0.58f, celEaseOut(t / 3.4f))
    val drift = sin(t * 0.3f) * 2f
    celRays(k, k.path, sunX, sunY, h * 0.75f, 188f + drift, 352f + drift, 11, 2.6f, Color(0xFFFFF0C8), 0.28f * dawn)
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
    celSky(k, Color(0xFFBBD2E4), Color(0xFFEDE6D2), Color(0xFFF3E5C8), 0.5f)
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
    celBand(k, y1, h, Color(0xFF9DBA7B), Color(0xFF6C8F51))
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
        celBand(k, y1 - dh, y1, Color(0xFFFFF2D0), Color(0xFFDCEBC0))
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
            brush = k.grads.vertical2(Color(0xFFFFF0C8), Color(0x00FFF0C8), y1, h),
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
    celSky(k, Color(0xFF9CBFDA), Color(0xFFE6E3D6), Color(0xFFF3DFC0), 0.52f)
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
    celBand(k, hz, h * 0.82f, Color(0xFF7FA6BC), Color(0xFF9CC0C0))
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

// ---------------------------------------------------------------------------------------------------------------
// v2.9.0 scenes: just woke up, uncertain, doubting myself, burnt out, before a big day, missing home
// ---------------------------------------------------------------------------------------------------------------

/** A winding trail through the valley, as cubic Bézier points (x, y pairs, fractions of width / height), near to far. */
private val CEL_TRAIL = floatArrayOf(0.46f, 1.03f, 0.98f, 0.84f, 0.06f, 0.68f, 0.63f, 0.566f)

/** The road home, near to far. */
private val CEL_ROAD = floatArrayOf(0.24f, 1.03f, 0.98f, 0.9f, 0.1f, 0.75f, 0.6f, 0.682f)

/** Mountain silhouettes for the dawn ridge (x, y pairs, fractions of width / height), left to right. */
private val CEL_RANGE_FAR = floatArrayOf(
    -0.02f, 0.56f, 0.08f, 0.52f, 0.16f, 0.545f, 0.27f, 0.492f, 0.36f, 0.53f, 0.44f, 0.515f,
    0.52f, 0.55f, 0.63f, 0.53f, 0.74f, 0.5f, 0.84f, 0.535f, 0.93f, 0.505f, 1.02f, 0.54f,
)
private val CEL_RANGE_MAIN = floatArrayOf(
    -0.02f, 0.64f, 0.1f, 0.6f, 0.22f, 0.625f, 0.34f, 0.578f, 0.44f, 0.6f, 0.53f, 0.548f,
    0.575f, 0.5f, 0.615f, 0.462f, 0.66f, 0.5f, 0.72f, 0.53f, 0.8f, 0.565f, 0.9f, 0.585f, 1.02f, 0.6f,
)
private val CEL_RANGE_SNOW = floatArrayOf(
    0.585f, 0.49f, 0.615f, 0.462f, 0.648f, 0.488f, 0.634f, 0.494f, 0.622f, 0.486f, 0.606f, 0.497f,
)
private val CEL_RANGE_MID = floatArrayOf(
    -0.02f, 0.71f, 0.15f, 0.68f, 0.3f, 0.715f, 0.5f, 0.695f, 0.7f, 0.735f, 0.85f, 0.7f, 1.02f, 0.725f,
)
private val CEL_RANGE_NEAR = floatArrayOf(
    -0.02f, 0.84f, 0.12f, 0.8f, 0.26f, 0.825f, 0.4f, 0.86f, 0.58f, 0.875f, 0.76f, 0.85f, 0.9f, 0.868f, 1.02f, 0.86f,
)

/** The misty valley's rolling slopes (x, y pairs, fractions of width / height), left to right. */
private val CEL_VALLEY_FAR = floatArrayOf(
    -0.04f, 0.5f, 0.1f, 0.468f, 0.24f, 0.49f, 0.38f, 0.528f, 0.52f, 0.548f, 0.66f, 0.54f, 0.8f, 0.5f, 0.92f, 0.474f, 1.04f, 0.49f,
)
private val CEL_VALLEY_LEFT = floatArrayOf(
    -0.04f, 0.53f, 0.12f, 0.535f, 0.28f, 0.565f, 0.44f, 0.605f, 0.58f, 0.66f, 0.62f, 0.7f,
)
private val CEL_VALLEY_RIGHT = floatArrayOf(
    0.44f, 0.66f, 0.56f, 0.61f, 0.7f, 0.578f, 0.84f, 0.553f, 0.95f, 0.537f, 1.04f, 0.535f,
)

/** The rise the little home stands on (x, y pairs, fractions of width / height), left to right. */
private val CEL_HOME_HILL = floatArrayOf(-0.04f, 0.735f, 0.2f, 0.7f, 0.45f, 0.668f, 0.7f, 0.66f, 0.9f, 0.688f, 1.04f, 0.71f)

private fun celRibX(b: FloatArray, w: Float, s: Float): Float = w * celBez(b[0], b[2], b[4], b[6], s)

private fun celRibY(b: FloatArray, h: Float, s: Float): Float = h * celBez(b[1], b[3], b[5], b[7], s)

/** Width of a trail at [s] (0 = near, 1 = far): it narrows quickly with distance. */
private fun celRibW(near: Float, far: Float, s: Float): Float = celMix(near, far, 1f - (1f - s) * (1f - s))

/** Fills [p] with a trail of the Bézier [b], [near] wide at the bottom and [far] wide at the far end, in pixels. */
private fun DrawScope.celRibbon(p: Path, b: FloatArray, near: Float, far: Float) {
    val w = size.width
    val h = size.height
    p.reset()
    for (q in 0..28) {
        val s = q / 28f
        val x = celRibX(b, w, s) - celRibW(near, far, s) * 0.5f
        if (q == 0) p.moveTo(x, celRibY(b, h, s)) else p.lineTo(x, celRibY(b, h, s))
    }
    for (q in 28 downTo 0) {
        val s = q / 28f
        p.lineTo(celRibX(b, w, s) + celRibW(near, far, s) * 0.5f, celRibY(b, h, s))
    }
    p.close()
}

/** A mountain range from (x, y) fraction pairs, filled down to the bottom of the screen. */
private fun DrawScope.celRange(p: Path, pts: FloatArray, color: Color) {
    val w = size.width
    val h = size.height
    p.reset()
    p.moveTo(pts[0] * w, h)
    for (q in 0 until pts.size / 2) {
        p.lineTo(pts[q * 2] * w, pts[q * 2 + 1] * h)
    }
    p.lineTo(pts[pts.size - 2] * w, h)
    p.close()
    drawPath(p, color)
}

/** Rolling land through the midpoints of (x, y) fraction pairs (the pairs act as control points), filled to the bottom. */
private fun DrawScope.celRolling(p: Path, pts: FloatArray, color: Color) {
    val w = size.width
    val h = size.height
    val n = pts.size / 2
    p.reset()
    p.moveTo(pts[0] * w, h)
    p.lineTo(pts[0] * w, pts[1] * h)
    var mx = pts[0] * w
    var my = pts[1] * h
    for (q in 1 until n - 1) {
        val cx = pts[q * 2] * w
        val cy = pts[q * 2 + 1] * h
        val nx = (cx + pts[q * 2 + 2] * w) * 0.5f
        val ny = (cy + pts[q * 2 + 3] * h) * 0.5f
        p.cubicTo(mx + (cx - mx) * 0.667f, my + (cy - my) * 0.667f, nx + (cx - nx) * 0.667f, ny + (cy - ny) * 0.667f, nx, ny)
        mx = nx
        my = ny
    }
    p.lineTo(pts[n * 2 - 2] * w, pts[n * 2 - 1] * h)
    p.lineTo(pts[n * 2 - 2] * w, h)
    p.close()
    drawPath(p, color)
}

/** A conifer: three stacked tiers on a short trunk, standing on (x, y). */
private fun DrawScope.celPine(p: Path, x: Float, y: Float, tall: Float, color: Color, alpha: Float) {
    if (alpha <= 0.01f || tall < 1f) return
    drawLine(color, Offset(x, y), Offset(x, y - tall * 0.2f), strokeWidth = tall * 0.06f, alpha = alpha)
    for (q in 0 until 3) {
        val base = y - tall * (0.12f + q * 0.24f)
        val top = base - tall * (0.5f - q * 0.06f)
        val half = tall * (0.27f - q * 0.06f)
        p.reset()
        p.moveTo(x - half, base)
        val rise = base - top
        p.cubicTo(x - half * 0.6f, base - rise * 0.3f, x - half * 0.2f, base - rise * 0.62f, x, top)
        p.cubicTo(x + half * 0.2f, base - rise * 0.62f, x + half * 0.6f, base - rise * 0.3f, x + half, base)
        p.close()
        drawPath(p, color, alpha = alpha)
    }
}

/** A porcelain teacup on its saucer, standing on (x, y), [s] pixels tall-ish, with [steam] (0..1) rising from it. */
private fun DrawScope.celTeacup(cup: Path, x: Float, y: Float, s: Float, t: Float, steam: Float) {
    drawOval(Color(0xFF4A3828), topLeft = Offset(x - s * 1.0f, y - s * 0.08f), size = Size(s * 2.0f, s * 0.22f), alpha = 0.2f)
    drawOval(Color(0xFFE6DCCB), topLeft = Offset(x - s * 0.88f, y - s * 0.19f), size = Size(s * 1.76f, s * 0.3f))
    drawOval(Color(0xFFF8F3EA), topLeft = Offset(x - s * 0.84f, y - s * 0.22f), size = Size(s * 1.68f, s * 0.26f))
    drawOval(Color(0xFFDCD1BE), topLeft = Offset(x - s * 0.42f, y - s * 0.18f), size = Size(s * 0.84f, s * 0.14f))
    drawOval(
        Color(0xFFF1E9DB), topLeft = Offset(x + s * 0.36f, y - s * 0.78f), size = Size(s * 0.42f, s * 0.4f),
        style = Stroke(width = s * 0.09f)
    )
    cup.reset()
    cup.moveTo(x - s * 0.56f, y - s * 0.9f)
    cup.cubicTo(x - s * 0.56f, y - s * 0.46f, x - s * 0.38f, y - s * 0.2f, x - s * 0.22f, y - s * 0.17f)
    cup.lineTo(x + s * 0.22f, y - s * 0.17f)
    cup.cubicTo(x + s * 0.38f, y - s * 0.2f, x + s * 0.56f, y - s * 0.46f, x + s * 0.56f, y - s * 0.9f)
    cup.close()
    drawPath(
        cup,
        brush = Brush.horizontalGradient(
            listOf(Color(0xFFD9CDB8), Color(0xFFFBF7EF), Color(0xFFF3ECDF), Color(0xFFDCD0BC)),
            startX = x - s * 0.56f,
            endX = x + s * 0.56f
        )
    )
    drawArc(
        Color(0xFF6F8FB8), startAngle = 18f, sweepAngle = 144f, useCenter = false,
        topLeft = Offset(x - s * 0.53f, y - s * 1.0f), size = Size(s * 1.06f, s * 0.34f),
        alpha = 0.85f, style = Stroke(width = s * 0.05f)
    )
    drawOval(Color(0xFFFBF7EF), topLeft = Offset(x - s * 0.56f, y - s * 0.98f), size = Size(s * 1.12f, s * 0.17f))
    drawOval(Color(0xFFA4683A), topLeft = Offset(x - s * 0.48f, y - s * 0.962f), size = Size(s * 0.96f, s * 0.125f))
    drawOval(Color(0xFFC98E55), topLeft = Offset(x - s * 0.3f, y - s * 0.955f), size = Size(s * 0.5f, s * 0.06f), alpha = 0.5f)
    if (steam <= 0.01f) return
    for (j in 0 until 3) {
        val bx = x + (j - 1) * s * 0.2f
        val by = y - s * 0.98f
        for (q in 0 until 10) {
            val a0 = q / 10f
            val a1 = (q + 1) / 10f
            val x0 = bx + sin(a0 * 4.2f - t * 1.7f + j * 2.1f) * s * 0.2f * a0 + a0 * s * 0.12f * (j - 1)
            val x1 = bx + sin(a1 * 4.2f - t * 1.7f + j * 2.1f) * s * 0.2f * a1 + a1 * s * 0.12f * (j - 1)
            drawLine(
                Color(0xFFFFFFFF), Offset(x0, by - a0 * s * 2.3f), Offset(x1, by - a1 * s * 2.3f),
                strokeWidth = s * 0.09f * (1f - 0.45f * a0), cap = StrokeCap.Round,
                alpha = steam * 0.3f * sin(a0 * CEL_PI + 0.15f) * (0.75f + 0.25f * sin(t * 1.3f + j * 2f))
            )
        }
    }
}

// --- just woke up: the curtains drift open on a sunrise, tea steams, birds hop on the sill and fly off -----------

private fun DrawScope.celWindowMorning(t: Float, k: CelebrationKit) {
    val w = size.width
    val h = size.height
    val u = min(w, h)
    val open = celEaseOut(celSeg(t, 0.25f, 2.4f))
    val morn = celSmooth(t / 3.6f)
    val light = open * (0.45f + 0.55f * morn)
    val wl = w * 0.13f
    val wr = w * 0.87f
    val cx = w * 0.5f
    val yT = h * 0.2f
    val archH = h * 0.1f
    val yS = h * 0.63f
    val ledge = yS - u * 0.012f
    // The room, warming as the light comes in.
    celSky(k, 
        lerp(Color(0xFFC2AC8C), Color(0xFFF1E1C4), light),
        lerp(Color(0xFFB59D7C), Color(0xFFEAD5B2), light),
        lerp(Color(0xFF9C8466), Color(0xFFD9BE96), light),
        0.6f
    )
    celGlow(k.warmGlow, cx, h * 0.42f, w * 0.95f, h * 0.42f, 0.15f + 0.45f * light)
    // The view through the window: dawn warming into a bright morning.
    val win = k.path2
    win.reset()
    win.moveTo(wl, yS)
    win.lineTo(wl, yT)
    win.arcTo(Rect(wl, yT - archH, wr, yT + archH), 180f, 180f, false)
    win.lineTo(wr, yS)
    win.close()
    val sunX = w * 0.64f
    val sunY = h * celMix(0.6f, 0.455f, celEaseOut(t / 4.2f))
    clipPath(win) {
        celBand(k, yT - archH, yS, lerp(Color(0xFFAEB9D3), Color(0xFF98C3E6), morn), lerp(Color(0xFFF3C29A), Color(0xFFFBE6C0), morn))
        celGlow(k.warmGlow, sunX, sunY, w * 0.75f, w * 0.6f, 0.55f + 0.35f * morn)
        celRays(k, k.path, sunX, sunY, h * 0.42f, 192f, 348f, 9, 2.8f, Color(0xFFFFF2CF), 0.2f * morn)
        drawCircle(Color(0xFFFFF3D2), radius = u * 0.055f, center = Offset(sunX, sunY), alpha = 0.96f)
        celCloud(w * 0.3f + t * u * 0.01f, h * 0.15f, u * 0.08f, lerp(Color(0xFFF1D3CB), Color(0xFFFFF8EE), morn), lerp(Color(0xFFDDB9B2), Color(0xFFEFE4D8), morn))
        celCloud(w * 0.24f + t * u * 0.006f, h * 0.5f, u * 0.06f, lerp(Color(0xFFEFCFC4), Color(0xFFFFF6EA), morn), lerp(Color(0xFFDDB9B2), Color(0xFFEFE4D8), morn))
        celFarBirds(k, 30, 4, t, 0.43f, 0.06f, Color(0xFF7A6A62), 0.45f * morn, 0.03f, 0.7f)
        celHill(k.path, h * 0.552f, h * 0.012f, 0.8f, lerp(Color(0xFFA9A6C0), Color(0xFFB2C6CB), morn))
        celHill(k.path, h * 0.583f, h * 0.01f, 2.7f, lerp(Color(0xFF8E9A8C), Color(0xFF97B48B), morn))
        for (j in 0 until 7) {
            val i = 140 + j
            val tx = w * (0.16f + 0.7f * k.rx[i])
            val tr = u * (0.012f + 0.012f * k.rs[i])
            val ty = h * 0.592f + tr * 0.2f
            drawCircle(lerp(Color(0xFF75866F), Color(0xFF7D9C6B), morn), radius = tr, center = Offset(tx, ty - tr))
            drawCircle(lerp(Color(0xFF6A7A63), Color(0xFF6F8F5E), morn), radius = tr * 0.7f, center = Offset(tx + tr * 0.6f, ty - tr * 0.6f))
        }
        celBand(k, h * 0.6f, yS, lerp(Color(0xFF8DA383), Color(0xFFA6C487), morn), lerp(Color(0xFF7C9373), Color(0xFF8DB06E), morn))
        // The birds take off one by one and fly out into the morning, getting smaller.
        for (j in 0 until 3) {
            val tk = 3.0f + j * 0.5f
            val e = celSeg(t, tk, tk + 2.3f)
            if (e <= 0f || e >= 1f) continue
            val facing = if (j == 1) -1f else 1f
            val x0 = w * (0.38f + 0.11f * j) - facing * u * 0.06f * 0.3f * 3f
            val y0 = ledge - u * 0.04f
            val tx = sunX + (j - 1) * w * 0.14f
            val ty = h * (0.47f - 0.012f * j)
            val ee = celSmooth(e)
            val x = celBez(x0, x0 - facing * w * 0.05f, tx - (j - 1) * w * 0.05f, tx, ee)
            val y = celBez(y0, y0 - h * 0.1f, ty + h * 0.05f, ty, ee)
            val glide = celSmooth((e - 0.55f) / 0.35f)
            val flap = celMix(sin(t * 17f + j * 2f), 0.22f + 0.08f * sin(t * 2f + j), glide)
            celBird(k.path, x, y, u * 0.06f * celMix(0.85f, 0.25f, ee), flap, Color(0xFF6E5A4C), 1f - celSmooth((e - 0.8f) / 0.2f))
        }
    }
    // Window frame, transom and fanlight.
    val frame = lerp(Color(0xFFD9CCB5), Color(0xFFF6EFE2), light)
    val frameShade = lerp(Color(0xFF9E8D74), Color(0xFFCBBBA0), light)
    drawPath(win, frameShade, style = Stroke(width = u * 0.044f))
    drawPath(win, frame, style = Stroke(width = u * 0.03f))
    drawLine(frame, Offset(wl, yT), Offset(wr, yT), strokeWidth = u * 0.016f)
    for (q in 1..4) {
        val a = (180f + q * 36f) * CEL_DEG
        drawLine(frame, Offset(cx, yT), Offset(cx + cos(a) * (wr - wl) * 0.5f, yT + sin(a) * archH), strokeWidth = u * 0.008f)
    }
    drawArc(
        frame, startAngle = 180f, sweepAngle = 180f, useCenter = true,
        topLeft = Offset(cx - u * 0.05f, yT - u * 0.05f), size = Size(u * 0.1f, u * 0.1f)
    )
    // Sill, and the panelled wall below it.
    drawRect(Color(0xFF6B5540), topLeft = Offset(wl - u * 0.05f, yS + u * 0.02f), size = Size(wr - wl + u * 0.1f, u * 0.016f), alpha = 0.28f)
    drawRoundRect(
        lerp(Color(0xFFD8C9B0), Color(0xFFF3E8D6), light),
        topLeft = Offset(wl - u * 0.06f, ledge),
        size = Size(wr - wl + u * 0.12f, u * 0.034f),
        cornerRadius = CornerRadius(u * 0.008f, u * 0.008f)
    )
    drawLine(Color(0xFFFFFBF2), Offset(wl - u * 0.05f, ledge + u * 0.004f), Offset(wr + u * 0.05f, ledge + u * 0.004f), strokeWidth = u * 0.004f, alpha = 0.5f * light)
    val wain = h * 0.8f
    celBand(k, wain, h, lerp(Color(0xFF8A6C50), Color(0xFFB48E68), light), lerp(Color(0xFF725740), Color(0xFF977352), light))
    drawRect(lerp(Color(0xFFA4835F), Color(0xFFCFAE84), light), topLeft = Offset(0f, wain - u * 0.012f), size = Size(w, u * 0.024f))
    for (q in 0 until 3) {
        drawRoundRect(
            Color(0xFF5A4030), topLeft = Offset(w * (0.06f + q * 0.31f), wain + u * 0.05f), size = Size(w * 0.26f, h * 0.2f - u * 0.1f),
            cornerRadius = CornerRadius(u * 0.01f, u * 0.01f), alpha = 0.32f, style = Stroke(width = u * 0.006f)
        )
    }
    // Light pours in, onto the sill and down the wall.
    if (light > 0.01f) {
        val lp = k.path
        lp.reset()
        lp.moveTo(wl + w * 0.04f, yS + u * 0.02f)
        lp.lineTo(wr - w * 0.02f, yS + u * 0.02f)
        lp.lineTo(wr - w * 0.3f, h)
        lp.lineTo(wl - w * 0.16f, h)
        lp.close()
        drawPath(
            lp,
            brush = k.grads.vertical2(Color(0xFFFFEBC0), Color(0x00FFEBC0), yS, h),
            alpha = 0.5f * light
        )
        celRays(k, k.path, sunX, sunY, h * 0.6f, 70f, 120f, 4, 3.2f, Color(0xFFFFEDC4), 0.12f * light)
    }
    // A little pot of herbs on the left, the cup of tea on the right.
    val px = w * 0.24f
    val ps = u * 0.05f
    for (j in 0 until 7) {
        val deg = -66f + j * 22f + sin(t * 1.3f + j) * 3f
        celLeaf(k, px, ledge - ps * 0.95f, deg, ps * (0.95f + 0.25f * (3 - abs(j - 3)) / 3f), ps * 0.42f, if (j % 2 == 0) Color(0xFF6E8F4E) else Color(0xFF85A65E), 1f)
    }
    val pot = k.path
    pot.reset()
    pot.moveTo(px - ps * 0.62f, ledge - ps * 1.0f)
    pot.lineTo(px + ps * 0.62f, ledge - ps * 1.0f)
    pot.lineTo(px + ps * 0.46f, ledge)
    pot.lineTo(px - ps * 0.46f, ledge)
    pot.close()
    drawPath(pot, Color(0xFFB56E48))
    drawRect(Color(0xFFA05E3C), topLeft = Offset(px - ps * 0.68f, ledge - ps * 1.06f), size = Size(ps * 1.36f, ps * 0.24f))
    drawRect(Color(0xFFFFE2B8), topLeft = Offset(px + ps * 0.2f, ledge - ps * 0.8f), size = Size(ps * 0.2f, ps * 0.76f), alpha = 0.25f * light)
    celTeacup(k.path3, w * 0.75f, ledge, u * 0.06f, t, 0.5f + 0.5f * light)
    // Three small birds hop along the sill until it is time to go.
    val bs = u * 0.06f
    for (j in 0 until 3) {
        val tk = 3.0f + j * 0.5f
        if (t >= tk) continue
        val facing = if (j == 1) -1f else 1f
        val hp = (t - 0.9f - j * 0.35f) / 0.85f
        var hop = 0f
        var lift = 0f
        if (hp >= 3f) {
            hop = 3f
        } else if (hp > 0f) {
            val n = floor(hp)
            val ph = celClamp((hp - n) / 0.32f)
            hop = n + celSmooth(ph)
            lift = sin(ph * CEL_PI) * bs * 0.24f
        }
        val crouch = celSmooth((t - (tk - 0.25f)) / 0.25f) * bs * 0.05f
        val bx = w * (0.38f + 0.11f * j) - facing * bs * 0.3f * hop
        val body = if (j == 0) Color(0xFF8A6E55) else if (j == 1) Color(0xFF6D86A8) else Color(0xFF8E7659)
        val breast = if (j == 0) Color(0xFFD98A55) else if (j == 1) Color(0xFFE6C77E) else Color(0xFFEBDCC3)
        val wing = if (j == 0) Color(0xFF6E5442) else if (j == 1) Color(0xFF4E6A8E) else Color(0xFF6F5A43)
        celPerched(k.path, bx, ledge - lift + crouch, bs, facing, body, breast, wing, sin(t * 2.6f + j * 1.9f))
    }
    // The curtains, drifting open.
    celCurtain(k, -1f, t, open, light, wl)
    celCurtain(k, 1f, t, open, light, wr)
    drawLine(Color(0xFF9C7A46), Offset(0f, h * 0.075f), Offset(w, h * 0.075f), strokeWidth = u * 0.014f, cap = StrokeCap.Round)
    drawCircle(Color(0xFFB8955A), radius = u * 0.016f, center = Offset(u * 0.03f, h * 0.075f))
    drawCircle(Color(0xFFB8955A), radius = u * 0.016f, center = Offset(w - u * 0.03f, h * 0.075f))
    celMotes(k, 60, 26, t, Color(0xFFFFF0CC), 0.75f * light, 0.012f, 0.34f, 0.98f)
}

/** One linen curtain ([side] -1 = left, 1 = right), gathered towards [edgeX] as [open] goes from 0 to 1. */
private fun DrawScope.celCurtain(k: CelebrationKit, side: Float, t: Float, open: Float, light: Float, edgeX: Float) {
    val w = size.width
    val h = size.height
    val u = min(w, h)
    val top = h * 0.08f
    val bottom = h * 0.75f
    val outer = -w * 0.04f
    val edge = if (side < 0f) edgeX else w - edgeX
    val p = k.path
    p.reset()
    p.moveTo(celSide(side, w, outer), top)
    for (q in 0..20) {
        val yn = q / 20f
        p.lineTo(celSide(side, w, celCurtainEdge(w, u, edge, yn, t, open, side)), top + (bottom - top) * yn)
    }
    p.lineTo(celSide(side, w, outer), bottom)
    p.close()
    drawPath(p, lerp(Color(0xFFE3D1B6), Color(0xFFF8EEDC), light), alpha = 0.96f)
    // Soft folds: shadow lines with a highlight beside each.
    for (f in 1..4) {
        val fr = f / 5f
        for (layer in 0 until 2) {
            val shift = if (layer == 0) 0f else 0.07f
            p.reset()
            for (q in 0..16) {
                val yn = q / 16f
                val inner = celCurtainEdge(w, u, edge, yn, t, open, side)
                val x = celSide(side, w, celMix(outer, inner, fr + shift))
                if (q == 0) p.moveTo(x, top + (bottom - top) * yn) else p.lineTo(x, top + (bottom - top) * yn)
            }
            if (layer == 0) {
                drawPath(p, Color(0xFFB59B78), alpha = 0.16f, style = Stroke(width = u * 0.03f, cap = StrokeCap.Round))
                drawPath(p, Color(0xFFA88D6A), alpha = 0.16f, style = Stroke(width = u * 0.012f, cap = StrokeCap.Round))
            } else {
                drawPath(p, Color(0xFFFFFBF3), alpha = 0.3f, style = Stroke(width = u * 0.014f, cap = StrokeCap.Round))
            }
        }
    }
    drawLine(
        Color(0xFFCDB797), Offset(celSide(side, w, outer), bottom), Offset(celSide(side, w, celCurtainEdge(w, u, edge, 1f, t, open, side)), bottom),
        strokeWidth = u * 0.01f
    )
    for (r in 0 until 6) {
        val rx = celSide(side, w, celMix(outer + w * 0.05f, celCurtainEdge(w, u, edge, 0f, t, open, side), r / 5f))
        drawCircle(Color(0xFF9C7A46), radius = u * 0.011f, center = Offset(rx, h * 0.075f), style = Stroke(width = u * 0.004f))
    }
    // The brass tie-back cord, once gathered.
    val tie = celSmooth((open - 0.55f) / 0.35f)
    if (tie > 0.01f) {
        val ty = top + (bottom - top) * 0.55f
        val ix = celSide(side, w, celCurtainEdge(w, u, edge, 0.55f, t, open, side))
        drawLine(Color(0xFFB8913F), Offset(celSide(side, w, outer), ty - u * 0.012f), Offset(ix, ty + u * 0.006f), strokeWidth = u * 0.012f, cap = StrokeCap.Round, alpha = tie)
        drawOval(Color(0xFFC9A355), topLeft = Offset(ix - u * 0.012f, ty), size = Size(u * 0.024f, u * 0.05f), alpha = tie)
    }
}

/** Mirrors an x measured for the left curtain onto [side]. */
private fun celSide(side: Float, w: Float, x: Float): Float = if (side < 0f) x else w - x

/** Inner edge of the (left) curtain at height fraction [yn]: straight down the middle when closed, an hourglass gather when open. */
private fun celCurtainEdge(w: Float, u: Float, edge: Float, yn: Float, t: Float, open: Float, side: Float): Float {
    val q = (yn - 0.55f) / 0.55f
    val gathered = edge - w * 0.02f + w * 0.12f * (0.3f + 0.7f * q * q)
    val sway = sin(t * 0.8f + yn * 2.2f + side) * u * 0.008f * yn * (0.4f + 0.6f * open)
    return celMix(w * 0.505f, gathered, open) + sway
}

// --- uncertain: morning mist lifts off a valley; stepping-stones light up, one by one, towards a lighthouse ----------

private fun DrawScope.celMistyValley(t: Float, k: CelebrationKit) {
    val w = size.width
    val h = size.height
    val u = min(w, h)
    val lift = celSmooth(celSeg(t, 0.2f, 3.6f))
    celSky(k, Color(0xFFADC0D2), lerp(Color(0xFFE1E2DF), Color(0xFFF1E3CC), lift), Color(0xFFF4E2C4), 0.5f)
    val sunX = w * 0.26f
    val sunY = h * celMix(0.505f, 0.465f, lift)
    celGlow(k.warmGlow, sunX, sunY, w * 0.75f, h * 0.2f, 0.35f + 0.45f * lift)
    drawCircle(Color(0xFFFFF2D8), radius = u * 0.048f, center = Offset(sunX, sunY), alpha = 0.3f + 0.6f * lift)
    // Far hills and the still lake at the head of the valley.
    celRolling(k.path, CEL_VALLEY_FAR, lerp(Color(0xFFC6CCD4), Color(0xFFA9B6C4), lift))
    celBand(k, h * 0.532f, h * 0.62f, lerp(Color(0xFFDDE1E2), Color(0xFFEDE6D6), lift), lerp(Color(0xFFC3CCD1), Color(0xFFC6D2D2), lift))
    for (j in 0 until 4) {
        val y = h * (0.54f + j * 0.008f)
        val half = u * (0.05f + j * 0.025f)
        drawLine(Color(0xFFFFF2D6), Offset(sunX - half, y), Offset(sunX + half, y), strokeWidth = u * 0.003f, cap = StrokeCap.Round, alpha = (0.5f - j * 0.1f) * lift)
    }
    celRolling(k.path, CEL_VALLEY_RIGHT, lerp(Color(0xFFA9B5AC), Color(0xFF8FA68E), lift))
    celRolling(k.path, CEL_VALLEY_LEFT, lerp(Color(0xFFB0BBB2), Color(0xFF98AE90), lift))
    for (j in 0 until 8) {
        val i = 120 + j
        val left = j < 5
        val fx = if (left) 0.03f + j * 0.075f + k.rx[i] * 0.03f else 0.76f + (j - 5) * 0.08f + k.rx[i] * 0.03f
        val fy = if (left) 0.535f + fx * fx * 0.25f else 0.598f - (fx - 0.7f) * 0.2f
        celPine(k.path, w * fx, h * fy, u * (0.06f + 0.04f * k.rs[i]), lerp(Color(0xFF8C9B92), Color(0xFF5F7A62), lift), 1f)
    }
    // The meadow, and the trail winding up to the shore.
    celHill(k.path, h * 0.655f, h * 0.012f, 1.3f, lerp(Color(0xFFADBDA2), Color(0xFFA2BF84), lift))
    for (j in 0 until 2) {
        val tx = if (j == 0) w * 0.1f else w * 0.9f
        val ty = h * (0.69f + 0.015f * j)
        val tr = u * (0.075f + 0.02f * j)
        drawLine(Color(0xFF6A5A48), Offset(tx, ty), Offset(tx, ty - tr * 1.1f), strokeWidth = tr * 0.16f)
        drawCircle(lerp(Color(0xFF9DAD98), Color(0xFF6F8D5C), lift), radius = tr, center = Offset(tx, ty - tr * 1.5f))
        drawCircle(lerp(Color(0xFFA5B49F), Color(0xFF7C9A66), lift), radius = tr * 0.72f, center = Offset(tx - tr * 0.55f, ty - tr * 1.15f))
        drawCircle(lerp(Color(0xFFADBBA6), Color(0xFF8AA872), lift), radius = tr * 0.62f, center = Offset(tx + tr * 0.5f, ty - tr * 1.9f))
    }
    celHill(k.path, h * 0.76f, h * 0.014f, 3.9f, lerp(Color(0xFF9EB092), Color(0xFF8DB06E), lift))
    celHill(k.path, h * 0.87f, h * 0.012f, 5.2f, lerp(Color(0xFF93A687), Color(0xFF7A9E5C), lift))
    celGrass(k, 40, 36, t, 0.88f, 1.02f, 0.07f, 0.12f, Color(0xFF6F8C50), Color(0xFF5E7A45))
    celRibbon(k.path, CEL_TRAIL, w * 0.3f, u * 0.018f)
    drawPath(k.path, lerp(Color(0xFFD6CDB8), Color(0xFFE7D7B4), lift))
    // The lighthouse on its knoll by the water.
    val lx = w * 0.655f
    val ly = h * 0.572f
    val lh = h * 0.07f
    val bw = u * 0.05f
    drawOval(lerp(Color(0xFF8F9C90), Color(0xFF7D9373), lift), topLeft = Offset(lx - u * 0.09f, ly - u * 0.014f), size = Size(u * 0.18f, u * 0.05f))
    val tw = k.path
    tw.reset()
    tw.moveTo(lx - bw * 0.5f, ly)
    tw.lineTo(lx - bw * 0.33f, ly - lh)
    tw.lineTo(lx + bw * 0.33f, ly - lh)
    tw.lineTo(lx + bw * 0.5f, ly)
    tw.close()
    drawPath(tw, Color(0xFFF2EDE3))
    for (q in 0 until 2) {
        val f0 = 0.2f + q * 0.38f
        val f1 = f0 + 0.16f
        tw.reset()
        tw.moveTo(lx - celMix(bw * 0.5f, bw * 0.33f, f0), ly - lh * f0)
        tw.lineTo(lx - celMix(bw * 0.5f, bw * 0.33f, f1), ly - lh * f1)
        tw.lineTo(lx + celMix(bw * 0.5f, bw * 0.33f, f1), ly - lh * f1)
        tw.lineTo(lx + celMix(bw * 0.5f, bw * 0.33f, f0), ly - lh * f0)
        tw.close()
        drawPath(tw, Color(0xFFB8604E), alpha = 0.9f)
    }
    tw.reset()
    tw.moveTo(lx + bw * 0.12f, ly)
    tw.lineTo(lx + bw * 0.1f, ly - lh)
    tw.lineTo(lx + bw * 0.33f, ly - lh)
    tw.lineTo(lx + bw * 0.5f, ly)
    tw.close()
    drawPath(tw, Color(0xFF5E6470), alpha = 0.16f)
    val lampY = ly - lh - u * 0.016f
    drawRect(Color(0xFF3E3D44), topLeft = Offset(lx - bw * 0.44f, ly - lh - u * 0.005f), size = Size(bw * 0.88f, u * 0.007f))
    drawRect(Color(0xFFFFE9B0), topLeft = Offset(lx - bw * 0.24f, lampY - u * 0.011f), size = Size(bw * 0.48f, u * 0.022f))
    tw.reset()
    tw.moveTo(lx - bw * 0.34f, lampY - u * 0.011f)
    tw.lineTo(lx, lampY - u * 0.032f)
    tw.lineTo(lx + bw * 0.34f, lampY - u * 0.011f)
    tw.close()
    drawPath(tw, Color(0xFF3E3D44))
    // Stepping-stones along the trail (they light up later, above the mist).
    for (j in 0 until 11) {
        val sp = 0.05f + 0.86f * j / 10f
        val wid = celRibW(w * 0.3f, u * 0.018f, sp)
        val sx = celRibX(CEL_TRAIL, w, sp) + (if (j % 2 == 0) -1f else 1f) * wid * 0.1f
        val sy = celRibY(CEL_TRAIL, h, sp)
        celStone(sx, sy, wid * 0.62f, 0f, 1f)
    }
    // The mist: a haze over everything, and soft banks lying in the valley, lifting and thinning.
    drawRect(Color(0xFFEDEBE5), alpha = 0.82f * (1f - lift))
    for (j in 0 until 10) {
        val i = 20 + j
        val bx = w * (-0.1f + 1.2f * k.rx[i]) + t * u * 0.04f * (k.rv[i] - 0.5f)
        val by = h * (0.5f + 0.4f * k.ry[i]) - lift * h * (0.05f + 0.08f * k.rv[i])
        celGlow(k.mistGlow, bx, by, w * (0.45f + 0.35f * k.rs[i]), h * (0.03f + 0.025f * k.rv[i]), (0.95f - 0.65f * lift) * (0.6f + 0.4f * k.rs[i]))
    }
    // The lighthouse lamp and its slow beam, glowing through the mist.
    val beat = 0.9f + 0.1f * sin(t * 2f)
    celGlow(k.warmGlow, lx, lampY, u * 0.17f, u * 0.17f, (0.55f + 0.35f * lift) * beat)
    val turn = cos(t * 1.2f)
    celRays(k, k.path, lx, lampY, w * 0.55f, if (turn > 0f) 181f else -1f, if (turn > 0f) 181f else -1f, 1, 5f, Color(0xFFFFF0C8), 0.45f * turn * turn * (0.4f + 0.6f * lift))
    drawCircle(Color(0xFFFFF7DE), radius = u * 0.007f, center = Offset(lx, lampY))
    for (j in 0 until 11) {
        val sp = 0.05f + 0.86f * j / 10f
        val lit = celSmooth(celSeg(t, 0.9f + j * 0.27f, 1.35f + j * 0.27f))
        if (lit <= 0f) continue
        val wid = celRibW(w * 0.3f, u * 0.018f, sp)
        val sx = celRibX(CEL_TRAIL, w, sp) + (if (j % 2 == 0) -1f else 1f) * wid * 0.1f
        val sy = celRibY(CEL_TRAIL, h, sp)
        val flick = 0.9f + 0.1f * sin(t * 2.4f + j * 1.3f)
        celGlow(k.warmGlow, sx, sy - wid * 0.05f, wid * 0.75f, wid * 0.3f, lit * flick)
        celStone(sx, sy, wid * 0.62f, lit, lit)
    }
    // Wildflowers open beside the trail as the light passes; birds and motes once the air is clear.
    for (j in 0 until 16) {
        val i = 80 + j
        val sp = 0.04f + 0.6f * k.ry[i]
        val side = if (j % 2 == 0) -1f else 1f
        val wid = celRibW(w * 0.3f, u * 0.018f, sp)
        val fx = celRibX(CEL_TRAIL, w, sp) + side * (wid * 0.5f + u * 0.025f * (0.4f + k.rs[i]))
        val fy = celRibY(CEL_TRAIL, h, sp)
        val near = 1f - sp
        val bloom = celEaseOut(celSeg(t, 1.1f + sp * 4f, 1.9f + sp * 4f))
        if (bloom <= 0f) continue
        val stem = u * (0.012f + 0.03f * near) * bloom
        drawLine(Color(0xFF5E7F43), Offset(fx, fy), Offset(fx, fy - stem), strokeWidth = u * 0.003f)
        celWildflower(fx, fy - stem, u * (0.008f + 0.016f * near) * bloom, k.rc[i], k.rp[i] * 6f)
    }
    celFarBirds(k, 130, 3, t, 0.45f, 0.04f, Color(0xFF6F6A68), 0.5f * lift, 0.03f, 0.8f)
    celMotes(k, 100, 20, t, Color(0xFFFFF4DA), 0.6f * lift, 0.02f, 0.3f, 0.95f)
}

/** A flat stepping-stone seen from above at (x, y), [sw] wide; [lit] warms it to a soft gold. */
private fun DrawScope.celStone(x: Float, y: Float, sw: Float, lit: Float, alpha: Float) {
    if (alpha <= 0.01f) return
    val sh = sw * 0.34f
    drawOval(Color(0xFF5E5D55), topLeft = Offset(x - sw * 0.52f, y - sh * 0.36f), size = Size(sw * 1.04f, sh), alpha = 0.35f * alpha)
    drawOval(lerp(Color(0xFF8E8C82), Color(0xFFE9C987), lit), topLeft = Offset(x - sw * 0.5f, y - sh * 0.62f), size = Size(sw, sh), alpha = alpha)
    drawOval(lerp(Color(0xFFB3B0A4), Color(0xFFFFEFC6), lit), topLeft = Offset(x - sw * 0.4f, y - sh * 0.6f), size = Size(sw * 0.74f, sh * 0.68f), alpha = 0.85f * alpha)
    drawOval(lerp(Color(0xFFCAC7BB), Color(0xFFFFF8E4), lit), topLeft = Offset(x - sw * 0.26f, y - sh * 0.56f), size = Size(sw * 0.4f, sh * 0.32f), alpha = 0.6f * alpha)
}

// --- doubting myself: a seedling in the dark grows into a sturdy tree in flower; one star shines, then others join ---

private fun DrawScope.celSeedlingStar(t: Float, k: CelebrationKit) {
    val w = size.width
    val h = size.height
    val u = min(w, h)
    val dawn = celSmooth(celSeg(t, 1.5f, 4.5f))
    val flower = celSmooth(celSeg(t, 2.9f, 4.2f))
    celSky(k, Color(0xFF0B1230), lerp(Color(0xFF1B2550), Color(0xFF242F5C), dawn), lerp(Color(0xFF2C3662), Color(0xFF484877), dawn), 0.55f)
    celGlow(k.roseGlow, w * 0.5f, h * 0.86f, w * 0.9f, h * 0.16f, 0.1f + 0.18f * dawn)
    // One star brightens; the others come out around it, outwards from it.
    val starX = w * 0.5f
    val starY = h * 0.115f
    val bright = celSmooth(celSeg(t, 0.25f, 1.9f))
    for (i in 0 until 64) {
        val x = w * k.rx[i]
        val y = h * 0.72f * k.ry[i]
        val dx = (x - starX) / w
        val dy = (y - starY) / h
        val appear = celSmooth(celSeg(t, 1.3f + sqrt(dx * dx + dy * dy) * 2.6f, 1.9f + sqrt(dx * dx + dy * dy) * 2.6f))
        if (appear <= 0f) continue
        val twinkle = 0.72f + 0.28f * sin(t * (0.6f + 0.7f * k.rv[i]) + k.rp[i] * CEL_TAU)
        val r = u * (0.0012f + 0.0026f * k.rs[i] * k.rs[i])
        val a = appear * twinkle * (0.45f + 0.5f * k.rs[i])
        if (k.rs[i] > 0.88f) drawCircle(Color(0xFFE9EEFF), radius = r * 4f, center = Offset(x, y), alpha = a * 0.12f)
        drawCircle(Color(0xFFF4F1E4), radius = r, center = Offset(x, y), alpha = a)
    }
    celGlow(k.coolGlow, starX, starY, u * 0.17f, u * 0.17f, 0.15f + 0.6f * bright)
    celGlow(k.warmGlow, starX, starY, u * 0.05f, u * 0.05f, 0.25f + 0.6f * bright)
    val flare = u * (0.014f + 0.02f * bright)
    drawLine(Color(0xFFFFF6E0), Offset(starX - flare, starY), Offset(starX + flare, starY), strokeWidth = u * 0.002f, cap = StrokeCap.Round, alpha = 0.2f * bright)
    drawLine(Color(0xFFFFF6E0), Offset(starX, starY - flare), Offset(starX, starY + flare), strokeWidth = u * 0.002f, cap = StrokeCap.Round, alpha = 0.2f * bright)
    drawCircle(Color(0xFFFFF8E8), radius = u * (0.005f + 0.004f * bright), center = Offset(starX, starY), alpha = 0.5f + 0.5f * bright)
    // Hills, and the little rise the tree grows on.
    celHill(k.path, h * 0.77f, h * 0.018f, 0.6f, lerp(Color(0xFF19213F), Color(0xFF222A4A), dawn))
    val bx = w * 0.5f
    val by = h * 0.842f
    drawOval(Color(0xFF151C36), topLeft = Offset(bx - w * 0.42f, by - h * 0.018f), size = Size(w * 0.84f, h * 0.08f))
    celHill(k.path, h * 0.862f, h * 0.01f, 2.4f, Color(0xFF121932))
    // The tree: wood first, then the crown, then leaves and blossom, so nothing pokes through.
    celGlow(k.warmGlow, bx, h * 0.62f, u * 0.6f, h * 0.2f, 0.06f + 0.2f * flower)
    // The seedling: a little stem and two first leaves, lifted on the young trunk until the branches take over.
    val sprout = 1f - celSmooth(celSeg(t, 0.9f, 1.6f))
    val stemTop = by - maxOf(u * 0.04f, h * 0.118f * celEaseOut(celSeg(t, 0.35f, 1.45f)))
    if (sprout > 0.01f) {
        celGlow(k.warmGlow, bx, stemTop, u * 0.13f, u * 0.11f, 0.45f * sprout)
        drawLine(Color(0xFF7FA35E), Offset(bx, by), Offset(bx, stemTop), strokeWidth = u * 0.007f, cap = StrokeCap.Round, alpha = sprout)
    }
    val root = celSmooth(celSeg(t, 0.35f, 1.4f))
    drawOval(Color(0xFF0A0F22), topLeft = Offset(bx - u * 0.16f * root, by - u * 0.012f), size = Size(u * 0.32f * root, u * 0.03f), alpha = 0.6f)
    for (layer in 0 until 3) {
        celLimb(k, bx, by, 0f, h * 0.118f, u * 0.068f, 0, 0, t, layer)
    }
    if (sprout > 0.01f) {
        celLeaf(k, bx, stemTop, -58f + sin(t * 1.5f) * 4f, u * 0.04f, u * 0.024f, Color(0xFF8DB86A), sprout)
        celLeaf(k, bx, stemTop, 58f + sin(t * 1.4f + 1f) * 4f, u * 0.037f, u * 0.023f, Color(0xFF7FAA5E), sprout)
    }
    // Blossom that has already fallen, gathering on the ground.
    for (j in 0 until 10) {
        val i = 94 + j
        val a = celSmooth(celSeg(t, 3.4f + k.rv[i] * 1.2f, 3.8f + k.rv[i] * 1.2f))
        if (a <= 0f) continue
        val px = bx + (k.rx[i] - 0.5f) * w * 0.5f
        val py = by + (k.ry[i] - 0.3f) * h * 0.03f
        drawOval(Color(0xFFF2D3DB), topLeft = Offset(px - u * 0.007f, py - u * 0.003f), size = Size(u * 0.014f, u * 0.006f), alpha = 0.75f * a)
    }
    // Petals let go; a few warm motes drift up.
    for (j in 0 until 14) {
        val i = 80 + j
        val cyc = celFrac(t * (0.15f + 0.08f * k.rv[i]) + k.rp[i])
        val x = w * (0.5f + (k.rx[i] - 0.5f) * 0.55f) + cyc * w * 0.18f + sin(t * 1.2f + i) * u * 0.02f
        val y = h * (0.53f + (k.ry[i] - 0.5f) * 0.12f) + cyc * h * 0.3f
        val len = u * 0.016f
        k.frame.set(x, y, t * 60f + k.rp[i] * 360f)
        celPetal(k.path, k.frame, len, len * 0.7f, CEL_NOTCHED)
        drawPath(k.path, Color(0xFFF7DDE4), alpha = sin(cyc * CEL_PI) * flower * 0.85f)
    }
    celMotes(k, 100, 16, t, Color(0xFFFFE9B0), 0.45f * flower, 0.02f, 0.45f, 0.85f)
    celGrass(k, 120, 28, t, 0.87f, 1.02f, 0.06f, 0.1f, Color(0xFF0E152A), Color(0xFF151E36))
}

/**
 * One limb of the growing tree and, recursively, everything above it. [layer] 0 draws the wood, 1 the soft crown,
 * 2 the leaves and blossom. [id] picks this limb's seeded quirks.
 */
private fun DrawScope.celLimb(k: CelebrationKit, x: Float, y: Float, deg: Float, len: Float, thick: Float, depth: Int, id: Int, t: Float, layer: Int) {
    val start = 0.35f + depth * 0.42f
    val g = celEaseOut(celSeg(t, start, start + 1.1f))
    if (g <= 0f) return
    val u = min(size.width, size.height)
    val r = id % CEL_N
    val l = len * g
    val bow = (k.rv[r] - 0.5f) * len * 0.12f
    val hw0 = thick * 0.5f * celMix(0.3f, 1f, g)
    val hw1 = hw0 * (if (depth == 4) 0.4f else 0.64f)
    val f = k.frame
    f.set(x, y, deg)
    val ex = f.x(l, 0f)
    val ey = f.y(l, 0f)
    if (layer == 0) {
        val p = k.path
        p.reset()
        p.moveTo(f.x(0f, -hw0), f.y(0f, -hw0))
        p.cubicTo(f.x(l * 0.33f, bow - hw0 * 0.9f), f.y(l * 0.33f, bow - hw0 * 0.9f), f.x(l * 0.66f, bow - hw1 * 1.1f), f.y(l * 0.66f, bow - hw1 * 1.1f), f.x(l, -hw1), f.y(l, -hw1))
        p.lineTo(f.x(l, hw1), f.y(l, hw1))
        p.cubicTo(f.x(l * 0.66f, bow + hw1 * 1.1f), f.y(l * 0.66f, bow + hw1 * 1.1f), f.x(l * 0.33f, bow + hw0 * 0.9f), f.y(l * 0.33f, bow + hw0 * 0.9f), f.x(0f, hw0), f.y(0f, hw0))
        p.close()
        drawPath(p, Color(0xFF4A3B34))
        drawLine(
            Color(0xFF9A8270), Offset(f.x(l * 0.05f, bow * 0.5f - hw0 * 0.55f), f.y(l * 0.05f, bow * 0.5f - hw0 * 0.55f)),
            Offset(f.x(l * 0.95f, bow * 0.5f - hw1 * 0.55f), f.y(l * 0.95f, bow * 0.5f - hw1 * 0.55f)),
            strokeWidth = hw1 * 0.45f, cap = StrokeCap.Round, alpha = 0.3f
        )
    }
    if (layer == 1 && depth >= 2) {
        val crown = celEaseOut(celSeg(t, 1.9f + depth * 0.15f + k.rv[r] * 0.5f, 2.8f + depth * 0.15f + k.rv[r] * 0.5f))
        if (crown > 0f) {
            val cr = u * (0.15f - depth * 0.025f) * crown
            drawCircle(Color(0xFF2C4639), radius = cr, center = Offset(ex, ey - cr * 0.2f), alpha = 0.95f)
            drawCircle(Color(0xFF3B5D46), radius = cr * 0.7f, center = Offset(ex - cr * 0.25f, ey - cr * 0.45f), alpha = 0.9f)
            drawCircle(Color(0xFF4A7052), radius = cr * 0.36f, center = Offset(ex - cr * 0.38f, ey - cr * 0.62f), alpha = 0.55f)
        }
    }
    if (layer == 2 && depth == 3) {
        val bloom = celEaseOut(celSeg(t, 2.8f + k.rc[r] * 0.8f, 3.6f + k.rc[r] * 0.8f))
        celBlossom(ex + u * 0.03f, ey - u * 0.02f, u * 0.015f * bloom, k.rp[r] * 6f, Color(0xFFF6CCD6), Color(0xFFE9C46A), 1f)
        celBlossom(ex - u * 0.035f, ey - u * 0.045f, u * 0.013f * bloom, k.rc[r] * 6f, Color(0xFFFCEFE8), Color(0xFFE2B240), 1f)
    }
    if (depth < 4) {
        val sway = sin(t * 0.9f + depth * 0.7f + k.rp[r] * 3f) * depth * 0.8f
        val n = if (depth == 0) 3 else 2
        for (c in 0 until n) {
            val off = if (n == 3) (c - 1) * 30f else (if (c == 0) -1f else 1f) * (17f + depth * 3f)
            val child = deg + off - deg * 0.3f + (k.rs[(r * 3 + c + 1) % CEL_N] - 0.5f) * 12f + sway
            val shrink = if (n == 3 && c == 1) 0.8f else 0.72f
            celLimb(k, ex, ey, child, len * shrink, thick * 0.62f, depth + 1, id * 3 + c + 1, t, layer)
        }
    } else if (layer == 2) {
        val leaf = celEaseOut(celSeg(t, 2.3f + k.rv[r] * 0.5f, 3.1f + k.rv[r] * 0.5f))
        val bloom = celEaseOut(celSeg(t, 2.9f + k.rv[r] * 0.7f, 3.7f + k.rv[r] * 0.7f))
        for (q in 0 until 2) {
            val c = if (q == 1) Color(0xFF5E8A55) else Color(0xFF4E7A4A)
            celLeaf(k, ex, ey, deg + (q * 2 - 1) * 34f + sin(t * 1.3f + r) * 5f, u * 0.034f * leaf, u * 0.017f * leaf, c, 0.95f)
        }
        val pink = r % 2 == 0
        celBlossom(
            ex, ey - u * 0.006f, u * 0.015f * bloom, k.rp[r] * 6f,
            if (pink) Color(0xFFF6CCD6) else Color(0xFFFCEFE8), if (pink) Color(0xFFE9C46A) else Color(0xFFE2B240), 1f
        )
    }
}

/** A small five-petal blossom. */
private fun DrawScope.celBlossom(x: Float, y: Float, r: Float, phase: Float, petal: Color, heart: Color, alpha: Float) {
    if (r < 0.5f || alpha <= 0.01f) return
    for (q in 0 until 5) {
        val a = phase + q * (CEL_TAU / 5f)
        drawCircle(petal, radius = r * 0.52f, center = Offset(x + cos(a) * r * 0.55f, y + sin(a) * r * 0.55f), alpha = alpha)
    }
    drawCircle(heart, radius = r * 0.24f, center = Offset(x, y), alpha = alpha)
}

// --- burnt out: a hammock in green shade; soft rain on the leaves eases into dappled sun; tea, a book, petals -------

private fun DrawScope.celHammock(t: Float, k: CelebrationKit) {
    val w = size.width
    val h = size.height
    val u = min(w, h)
    val sun = celSmooth(celSeg(t, 1.1f, 3.4f))
    val rain = 1f - celSmooth(celSeg(t, 0.2f, 2.6f))
    celSky(k, 
        lerp(Color(0xFFA9B6A9), Color(0xFFD3E3C8), sun),
        lerp(Color(0xFFC3CABB), Color(0xFFF2EDD4), sun),
        lerp(Color(0xFFA4B096), Color(0xFFD8E0B2), sun),
        0.5f
    )
    celGlow(k.warmGlow, w * 0.62f, h * 0.44f, w * 0.8f, h * 0.3f, 0.12f + 0.5f * sun)
    // A far line of trees, the meadow, and sunbeams slanting through the leaves.
    for (j in 0 until 9) {
        val tr = u * (0.075f + 0.02f * sin(j * 2.3f))
        val tx = w * (j / 8f) + sin(j * 1.7f) * u * 0.03f
        drawCircle(lerp(Color(0xFF8E9C8A), Color(0xFF9DB487), sun), radius = tr, center = Offset(tx, h * 0.585f - tr * 0.4f))
    }
    celHill(k.path, h * 0.6f, h * 0.008f, 1.1f, lerp(Color(0xFFA2AF95), Color(0xFFB7CF8F), sun))
    celHill(k.path, h * 0.7f, h * 0.012f, 3.3f, lerp(Color(0xFF8C9D7E), Color(0xFF9DBD74), sun))
    celBand(k, h * 0.78f, h, lerp(Color(0xFF7E9171), Color(0xFF8BAE66), sun), lerp(Color(0xFF6C7F60), Color(0xFF6F9250), sun))
    celRays(k, k.path, w * 0.78f, -h * 0.06f, h * 1.05f, 100f, 128f, 5, 2.2f, Color(0xFFFFF6D8), 0.24f * sun)
    // Dappled sun on the grass, shifting as the leaves move.
    for (j in 0 until 12) {
        val i = 86 + j
        val dx = w * (0.04f + 0.92f * k.rx[i])
        val dy = h * (0.79f + 0.18f * k.ry[i])
        val dr = u * (0.035f + 0.05f * k.rs[i])
        val a = sun * 0.42f * (0.55f + 0.45f * sin(t * 1.1f + k.rp[i] * CEL_TAU))
        celGlow(k.warmGlow, dx, dy, dr, dr * 0.32f, a * 1.6f)
    }
    // Two trunks, and the canopy overhead.
    celTrunk(k.path, w * 0.075f, -1f, u)
    celTrunk(k.path, w * 0.925f, 1f, u)
    val leafDark = lerp(Color(0xFF3A5134), Color(0xFF465F3D), sun)
    celBand(k, 0f, h * 0.1f, leafDark, leafDark.copy(alpha = 0f))
    for (j in 0 until 30) {
        val i = 100 + j
        val x = w * (-0.06f + 1.12f * k.rx[i]) + sin(t * 0.8f + k.rp[i] * CEL_TAU) * u * 0.005f
        val edge = (abs(k.rx[i] - 0.5f) * 2f) * (abs(k.rx[i] - 0.5f) * 2f)
        val y = h * (0.0f + 0.13f * k.ry[i] + 0.15f * edge)
        val r = u * (0.07f + 0.06f * k.rs[i])
        val base = if (k.rc[i] < 0.35f) Color(0xFF48653F) else if (k.rc[i] < 0.7f) Color(0xFF5B7C4F) else Color(0xFF6F925B)
        drawCircle(lerp(base, Color(0xFF3C5235), 0.35f * (1f - sun)), radius = r, center = Offset(x, y))
        drawCircle(lerp(base, Color(0xFFB5CF86), 0.3f * sun), radius = r * 0.62f, center = Offset(x - r * 0.22f, y - r * 0.26f), alpha = 0.55f)
    }
    // Leaves hanging from the lower edge of the canopy, dripping while it rains.
    for (j in 0 until 18) {
        val e = j / 17f
        val edge = (abs(e - 0.5f) * 2f) * (abs(e - 0.5f) * 2f)
        val lx = w * (-0.02f + 1.04f * e)
        val ly = h * (0.12f + 0.17f * edge) + sin(j * 2.7f) * h * 0.012f
        val deg = 180f + sin(j * 1.3f) * 35f + sin(t * 1.4f + j) * 6f
        celLeaf(k, lx, ly, deg, u * (0.04f + 0.012f * sin(j * 3.1f)), u * 0.02f, if (j % 3 == 0) Color(0xFF7E9C58) else Color(0xFF5F7F45), 1f)
        val drip = celFrac(t * 0.9f + j * 0.37f)
        if (rain > 0.05f) {
            drawCircle(Color(0xFFEAF2F2), radius = u * 0.0035f, center = Offset(lx, ly + u * 0.045f + drip * h * 0.06f), alpha = rain * (1f - drip) * 0.7f)
        }
    }
    // The hammock, swaying a little.
    val swing = sin(t * 1.05f) * u * 0.01f
    val ax = w * 0.1f
    val ay = h * 0.56f
    val bx = w * 0.9f
    val l0 = w * 0.25f + swing
    val r0 = w * 0.75f + swing
    val top = h * 0.615f
    val belly = h * 0.66f
    val rope = Color(0xFFE6DCC6)
    for (q in 0 until 5) {
        val f = q / 4f
        drawLine(rope, Offset(ax, ay), Offset(l0 + f * w * 0.01f, celMix(top, belly, f)), strokeWidth = u * 0.0035f, alpha = 0.9f)
        drawLine(rope, Offset(bx, ay), Offset(r0 - f * w * 0.01f, celMix(top, belly, f)), strokeWidth = u * 0.0035f, alpha = 0.9f)
    }
    drawCircle(Color(0xFF8C7458), radius = u * 0.008f, center = Offset(ax, ay))
    drawCircle(Color(0xFF8C7458), radius = u * 0.008f, center = Offset(bx, ay))
    val fab = k.path2
    fab.reset()
    fab.moveTo(l0, top)
    fab.cubicTo(l0 + (r0 - l0) * 0.26f, top + h * 0.085f, l0 + (r0 - l0) * 0.74f, top + h * 0.085f, r0, top)
    fab.lineTo(r0 - w * 0.01f, belly)
    fab.cubicTo(l0 + (r0 - l0) * 0.74f, belly + h * 0.105f, l0 + (r0 - l0) * 0.26f, belly + h * 0.105f, l0 + w * 0.01f, belly)
    fab.close()
    drawPath(fab, lerp(Color(0xFFDCCFB2), Color(0xFFF2E7CD), sun))
    clipPath(fab) {
        for (q in 1..5) {
            val f = q / 6f
            val st = k.path
            st.reset()
            for (s in 0..16) {
                val e = s / 16f
                val ty = celBez(top, top + h * 0.085f, top + h * 0.085f, top, e)
                val by = celBez(belly, belly + h * 0.105f, belly + h * 0.105f, belly, e)
                val x = celMix(l0, r0, celBez(0f, 0.26f, 0.74f, 1f, e))
                if (s == 0) st.moveTo(x, celMix(ty, by, f)) else st.lineTo(x, celMix(ty, by, f))
            }
            val c = if (q % 2 == 0) Color(0xFF8FA77F) else Color(0xFFC98B6B)
            drawPath(st, c, alpha = 0.75f, style = Stroke(width = u * 0.009f))
        }
        drawRect(Color(0xFF5E4B38), topLeft = Offset(l0, top + h * 0.1f), size = Size(r0 - l0, h * 0.06f), alpha = 0.12f)
    }
    drawPath(fab, Color(0xFFFFF9EC), alpha = 0.5f, style = Stroke(width = u * 0.004f))
    for (q in 0 until 14) {
        val e = (q + 0.5f) / 14f
        val fx = celMix(l0, r0, celBez(0f, 0.26f, 0.74f, 1f, e))
        val fy = celBez(belly, belly + h * 0.105f, belly + h * 0.105f, belly, e)
        drawLine(Color(0xFFE3D5B8), Offset(fx, fy), Offset(fx + swing * 0.3f, fy + u * 0.022f), strokeWidth = u * 0.003f, cap = StrokeCap.Round)
    }
    // A cushion at one end, and a book left open, face down, at the other.
    val cy = celBez(top, top + h * 0.085f, top + h * 0.085f, top, 0.16f)
    drawRoundRect(
        Color(0xFFE3D6BE), topLeft = Offset(l0 + w * 0.025f, cy - h * 0.026f), size = Size(w * 0.13f, h * 0.04f),
        cornerRadius = CornerRadius(h * 0.018f, h * 0.018f)
    )
    drawRoundRect(
        Color(0xFFF7F0E3), topLeft = Offset(l0 + w * 0.03f, cy - h * 0.03f), size = Size(w * 0.12f, h * 0.034f),
        cornerRadius = CornerRadius(h * 0.016f, h * 0.016f)
    )
    val bkx = celMix(l0, r0, 0.64f)
    val bky = celBez(top, top + h * 0.085f, top + h * 0.085f, top, 0.64f) + h * 0.004f
    celOpenBook(k.path, bkx, bky, u * 0.07f, u * 0.045f, u * 0.05f)
    // A tree stump with a cup of tea, steaming more as the rain stops.
    val sx = w * 0.79f
    val sy = h * 0.875f
    val sr = u * 0.085f
    drawOval(Color(0xFF3E4A2E), topLeft = Offset(sx - sr * 1.2f, sy - sr * 0.12f), size = Size(sr * 2.4f, sr * 0.4f), alpha = 0.25f)
    drawRect(Color(0xFF6E5440), topLeft = Offset(sx - sr, sy - sr * 0.75f), size = Size(sr * 2f, sr * 0.8f))
    drawOval(Color(0xFF6E5440), topLeft = Offset(sx - sr, sy - sr * 0.15f), size = Size(sr * 2f, sr * 0.36f))
    for (q in 0 until 4) {
        drawLine(Color(0xFF594333), Offset(sx - sr * (0.75f - q * 0.45f), sy - sr * 0.6f), Offset(sx - sr * (0.78f - q * 0.45f), sy + sr * 0.1f), strokeWidth = u * 0.004f, alpha = 0.6f)
    }
    drawOval(Color(0xFFD8BE92), topLeft = Offset(sx - sr, sy - sr * 0.93f), size = Size(sr * 2f, sr * 0.36f))
    drawOval(Color(0xFFB9996C), topLeft = Offset(sx - sr * 0.6f, sy - sr * 0.86f), size = Size(sr * 1.2f, sr * 0.22f), alpha = 0.7f, style = Stroke(width = u * 0.003f))
    drawOval(Color(0xFFB9996C), topLeft = Offset(sx - sr * 0.3f, sy - sr * 0.8f), size = Size(sr * 0.6f, sr * 0.11f), alpha = 0.7f, style = Stroke(width = u * 0.003f))
    celTeacup(k.path3, sx + sr * 0.1f, sy - sr * 0.7f, u * 0.05f, t, 0.45f + 0.55f * sun)
    celGrass(k, 130, 20, t, 0.9f, 1.02f, 0.06f, 0.1f, Color(0xFF6E8F4E), Color(0xFF5E7F43))
    // Soft rain, thinning drop by drop, with small rings where it lands.
    if (rain > 0.01f) {
        for (i in 0 until 60) {
            val keep = celSmooth((rain - k.rc[i] * 0.8f) / 0.2f)
            if (keep <= 0f) continue
            val y = h * (celFrac(k.ry[i] + t * (0.75f + 0.35f * k.rv[i])) * 1.1f - 0.05f)
            val x = w * k.rx[i] + (y - h * 0.5f) * 0.06f
            val len = u * (0.025f + 0.025f * k.rs[i])
            drawLine(
                Color(0xFFE8EFF0), Offset(x, y), Offset(x - len * 0.06f, y - len),
                strokeWidth = u * 0.0016f, cap = StrokeCap.Round, alpha = keep * (0.25f + 0.3f * k.rs[i])
            )
        }
        for (j in 0 until 10) {
            val i = 60 + j
            val age = celFrac(t * 1.3f + k.rp[i])
            val rr = u * 0.016f * age
            drawOval(
                Color(0xFFEFF5F2), topLeft = Offset(w * k.rx[i] - rr, h * (0.8f + 0.18f * k.ry[i]) - rr * 0.3f), size = Size(rr * 2f, rr * 0.6f),
                alpha = (1f - age) * 0.5f * rain, style = Stroke(width = u * 0.002f)
            )
        }
    }
    celPetalShower(k, 70, 16, t, 1.6f, Color(0xFFF7DCE3), Color(0xFFFFF5EA), Color(0xFFF2D0D8), 0.05f, 0.85f, 0.012f)
}

/** A tall trunk rising from the grass at [x], leaning out a little towards [side] (-1 left, 1 right). */
private fun DrawScope.celTrunk(p: Path, x: Float, side: Float, u: Float) {
    val h = size.height
    val bw = u * 0.095f
    p.reset()
    p.moveTo(x - bw * 0.62f, h * 0.97f)
    p.cubicTo(x - bw * 0.45f, h * 0.7f, x - bw * 0.4f + side * u * 0.02f, h * 0.35f, x - bw * 0.32f + side * u * 0.03f, 0f)
    p.lineTo(x + bw * 0.32f + side * u * 0.03f, 0f)
    p.cubicTo(x + bw * 0.4f + side * u * 0.02f, h * 0.35f, x + bw * 0.45f, h * 0.7f, x + bw * 0.62f, h * 0.97f)
    p.close()
    drawPath(p, Color(0xFF5E4A3A))
    drawLine(Color(0xFF8C7560), Offset(x - side * bw * 0.22f, h * 0.95f), Offset(x - side * bw * 0.15f + side * u * 0.03f, 0f), strokeWidth = bw * 0.12f, alpha = 0.45f)
    for (q in 0 until 5) {
        val y = h * (0.2f + q * 0.16f)
        drawLine(Color(0xFF4A3A2D), Offset(x - bw * 0.2f, y), Offset(x + bw * 0.12f, y + u * 0.03f), strokeWidth = u * 0.004f, alpha = 0.5f)
    }
    drawLine(Color(0xFF5E4A3A), Offset(x, h * 0.3f), Offset(x - side * u * 0.16f, h * 0.17f), strokeWidth = bw * 0.28f, cap = StrokeCap.Round)
}

/** A book left open and face down, its spine up, seen three-quarter on; (x, y) is the middle of its front edge. */
private fun DrawScope.celOpenBook(p: Path, x: Float, y: Float, half: Float, tall: Float, depth: Float) {
    val dx = depth * 0.55f
    val dy = -depth * 0.35f
    drawOval(Color(0xFF4A3A2A), topLeft = Offset(x - half * 1.05f, y - tall * 0.12f), size = Size(half * 2.1f + dx, tall * 0.3f), alpha = 0.18f)
    for (side in 0 until 2) {
        val sgn = if (side == 0) -1f else 1f
        p.reset()
        p.moveTo(x, y - tall)
        p.lineTo(x + dx, y - tall + dy)
        p.lineTo(x + dx + sgn * half, y + dy)
        p.lineTo(x + sgn * half, y)
        p.close()
        drawPath(p, if (side == 0) Color(0xFF6E2C22) else Color(0xFF8E3D2F))
    }
    p.reset()
    p.moveTo(x - half * 0.9f, y + tall * 0.02f)
    p.lineTo(x, y - tall * 0.9f)
    p.lineTo(x + half * 0.9f, y + tall * 0.02f)
    p.close()
    drawPath(p, Color(0xFFF4EBD8))
    for (q in 1..3) {
        val f = q / 4f
        drawLine(Color(0xFFCDBFA4), Offset(x - half * 0.9f * f, y - tall * 0.9f * (1f - f)), Offset(x + half * 0.9f * f, y - tall * 0.9f * (1f - f)), strokeWidth = half * 0.015f, alpha = 0.6f)
    }
    drawLine(Color(0xFFD9B45A), Offset(x, y - tall), Offset(x + dx, y - tall + dy), strokeWidth = half * 0.06f, cap = StrokeCap.Round, alpha = 0.85f)
}

// --- before a big day: dawn on a mountain ridge; a hawk rises on a thermal and soars as the sun crests the peak ----

private fun DrawScope.celHawkRidge(t: Float, k: CelebrationKit) {
    val w = size.width
    val h = size.height
    val u = min(w, h)
    val dawn = celSmooth(t / 3.2f)
    celSky(k, 
        lerp(Color(0xFF34406E), Color(0xFF7097C6), dawn),
        lerp(Color(0xFFA287A8), Color(0xFFF2C9A6), dawn),
        lerp(Color(0xFFE6A27C), Color(0xFFFBE1B2), dawn),
        0.56f
    )
    for (i in 0 until 30) {
        val a = (1f - celSmooth(celSeg(t, 0.4f + k.rv[i] * 1.2f, 1.4f + k.rv[i] * 1.2f))) * (0.4f + 0.5f * k.rs[i])
        if (a <= 0.01f) continue
        drawCircle(Color(0xFFF4F1E4), radius = u * (0.0012f + 0.002f * k.rs[i]), center = Offset(w * k.rx[i], h * 0.4f * k.ry[i]), alpha = a)
    }
    // The sun climbs behind the peak and crests it.
    val peakX = w * 0.615f
    val peakY = h * 0.462f
    val sunR = u * 0.062f
    val sunY = h * celMix(0.59f, 0.425f, celEaseOut(celSeg(t, 0.3f, 4.6f)))
    val crest = celSmooth((peakY - sunY) / (sunR * 0.8f))
    celGlow(k.warmGlow, peakX, sunY, w * 0.9f, w * 0.7f, 0.35f + 0.5f * dawn)
    celRays(k, k.path, peakX, sunY, h * 0.4f, 198f, 342f, 9, 2.2f, Color(0xFFFFF0C8), 0.11f * crest)
    drawCircle(Color(0xFFFFEFC6), radius = sunR, center = Offset(peakX, sunY))
    // The ranges, far to near, with valley mist between them.
    celRange(k.path, CEL_RANGE_FAR, lerp(Color(0xFF7D7AA0), Color(0xFFB4AAC6), dawn))
    celGlow(k.lightVeil, w * 0.3f, h * 0.56f, w * 0.6f, h * 0.035f, 0.5f)
    celRange(k.path, CEL_RANGE_MAIN, lerp(Color(0xFF4A4868), Color(0xFF6F6789), dawn))
    celPoly(k.path, CEL_RANGE_SNOW, lerp(Color(0xFFA9A2BE), Color(0xFFF7E8E0), dawn))
    celRidgeLine(k.path, CEL_RANGE_MAIN, Color(0xFFFFD98E), u * 0.004f, 0.75f * crest)
    for (j in 0 until 5) {
        val i = 140 + j
        val mx = w * (k.rx[i] * 1.2f - 0.1f) + t * u * 0.01f * (k.rv[i] - 0.5f)
        celGlow(k.lightVeil, mx, h * (0.6f + 0.08f * k.ry[i]), w * (0.35f + 0.2f * k.rs[i]), h * 0.03f, 0.4f)
    }
    celRange(k.path, CEL_RANGE_MID, lerp(Color(0xFF3B3A57), Color(0xFF575170), dawn))
    celRidgeLine(k.path, CEL_RANGE_MID, Color(0xFFF6C98A), u * 0.003f, 0.4f * crest)
    // The hawk: circling up on the warm air, then gliding out across the sun.
    val g = celSmooth(celSeg(t, 2.9f, 4.0f))
    val gx0 = celHawkX(w, u, 2.9f)
    val gy0 = celHawkY(h, u, 2.9f)
    val gvx = (peakX - gx0) / 1.5f
    val gvy = (h * 0.425f - gy0) / 1.5f
    val hx = celMix(celHawkX(w, u, t), gx0 + (t - 2.9f) * gvx, g)
    val hy = celMix(celHawkY(h, u, t), gy0 + (t - 2.9f) * gvy, g)
    val nt = t + 0.03f
    val nx = celMix(celHawkX(w, u, nt), gx0 + (nt - 2.9f) * gvx, g)
    val ny = celMix(celHawkY(h, u, nt), gy0 + (nt - 2.9f) * gvy, g)
    val heading = atan2(nx - hx, hy - ny) / CEL_DEG
    val bank = sin(1.2f + t * 1.7f) * 0.5f * (1f - g)
    val flap = (1f - celSmooth(t / 1.3f)) * (0.5f + 0.5f * sin(t * 9f))
    celHawk(k, hx, hy, u * 0.09f, heading, bank, flap, crest)
    // The near ridge where we stand.
    celRange(k.path, CEL_RANGE_NEAR, lerp(Color(0xFF272535), Color(0xFF3C3645), dawn))
    celRidgeLine(k.path, CEL_RANGE_NEAR, Color(0xFFF6C98A), u * 0.003f, 0.35f * crest)
    celPine(k.path, w * 0.1f, h * 0.81f, u * 0.2f, lerp(Color(0xFF1D1C28), Color(0xFF2B2833), dawn), 1f)
    celPine(k.path, w * 0.19f, h * 0.815f, u * 0.13f, lerp(Color(0xFF1D1C28), Color(0xFF2B2833), dawn), 1f)
    for (j in 0 until 3) {
        val rx = w * (0.55f + j * 0.14f)
        val ry = h * (0.9f + 0.02f * j)
        val rr = u * (0.05f + 0.02f * j)
        drawOval(lerp(Color(0xFF2C2A38), Color(0xFF423C4A), dawn), topLeft = Offset(rx - rr, ry - rr * 0.8f), size = Size(rr * 2f, rr * 1.3f))
        drawOval(lerp(Color(0xFF3A3747), Color(0xFF5A5262), dawn), topLeft = Offset(rx - rr * 0.75f, ry - rr * 0.78f), size = Size(rr * 1.3f, rr * 0.7f), alpha = 0.8f)
        drawOval(Color(0xFFF6C98A), topLeft = Offset(rx - rr * 0.55f, ry - rr * 0.8f), size = Size(rr * 0.9f, rr * 0.22f), alpha = 0.3f * crest)
    }
    celGrass(k, 100, 30, t, 0.86f, 1.02f, 0.05f, 0.14f, Color(0xFF2E2C3A), Color(0xFF3A3543))
    celMotes(k, 40, 18, t, Color(0xFFFFE6A8), 0.6f * crest, 0.02f, 0.45f, 0.95f)
}

/** The hawk's thermal: a widening spiral whose centre climbs out of the valley. */
private fun celHawkX(w: Float, u: Float, t: Float): Float =
    w * 0.38f + cos(1.2f + t * 1.7f) * u * (0.11f + 0.06f * celSeg(t, 0f, 3.4f))

private fun celHawkY(h: Float, u: Float, t: Float): Float =
    h * celMix(0.8f, 0.55f, celSmooth(celSeg(t, 0f, 3.4f))) + sin(1.2f + t * 1.7f) * u * (0.11f + 0.06f * celSeg(t, 0f, 3.4f)) * 0.55f

/** A soaring hawk seen from below, wings spread, [s] pixels per half-span, heading [deg] (0 = up). */
private fun DrawScope.celHawk(k: CelebrationKit, x: Float, y: Float, s: Float, deg: Float, bank: Float, flap: Float, rim: Float) {
    val f = k.frame
    val p = k.path
    val body = Color(0xFF4F3D31)
    for (side in 0 until 2) {
        val sg = if (side == 0) -1f else 1f
        val span = s * (1f + sg * bank * 0.22f) * (1f - flap * 0.3f)
        f.set(x, y, deg)
        p.reset()
        p.moveTo(f.x(s * 0.16f, sg * s * 0.05f), f.y(s * 0.16f, sg * s * 0.05f))
        p.cubicTo(
            f.x(s * 0.27f, sg * span * 0.3f), f.y(s * 0.27f, sg * span * 0.3f),
            f.x(s * 0.2f, sg * span * 0.6f), f.y(s * 0.2f, sg * span * 0.6f),
            f.x(s * 0.08f, sg * span * 0.82f), f.y(s * 0.08f, sg * span * 0.82f)
        )
        p.lineTo(f.x(-s * 0.02f, sg * span * 0.9f), f.y(-s * 0.02f, sg * span * 0.9f))
        p.lineTo(f.x(-s * 0.2f, sg * span * 0.86f), f.y(-s * 0.2f, sg * span * 0.86f))
        p.cubicTo(
            f.x(-s * 0.36f, sg * span * 0.62f), f.y(-s * 0.36f, sg * span * 0.62f),
            f.x(-s * 0.36f, sg * span * 0.28f), f.y(-s * 0.36f, sg * span * 0.28f),
            f.x(-s * 0.2f, sg * s * 0.05f), f.y(-s * 0.2f, sg * s * 0.05f)
        )
        p.close()
        drawPath(p, body)
        if (rim > 0.01f) drawPath(p, Color(0xFFFFD98E), alpha = 0.4f * rim, style = Stroke(width = s * 0.025f))
        p.reset()
        p.moveTo(f.x(s * 0.1f, sg * s * 0.08f), f.y(s * 0.1f, sg * s * 0.08f))
        p.cubicTo(
            f.x(s * 0.14f, sg * span * 0.35f), f.y(s * 0.14f, sg * span * 0.35f),
            f.x(s * 0.08f, sg * span * 0.6f), f.y(s * 0.08f, sg * span * 0.6f),
            f.x(s * 0.02f, sg * span * 0.76f), f.y(s * 0.02f, sg * span * 0.76f)
        )
        p.cubicTo(
            f.x(-s * 0.06f, sg * span * 0.6f), f.y(-s * 0.06f, sg * span * 0.6f),
            f.x(-s * 0.08f, sg * span * 0.3f), f.y(-s * 0.08f, sg * span * 0.3f),
            f.x(-s * 0.06f, sg * s * 0.08f), f.y(-s * 0.06f, sg * s * 0.08f)
        )
        p.close()
        drawPath(p, Color(0xFF9C7E5E), alpha = 0.55f)
        // Five fingered primaries at the wingtip, swept a little back.
        for (q in 0 until 5) {
            f.set(x, y, deg)
            val fx = f.x(-s * (0.0f + q * 0.045f), sg * span * (0.88f - q * 0.008f))
            val fy = f.y(-s * (0.0f + q * 0.045f), sg * span * (0.88f - q * 0.008f))
            f.set(fx, fy, deg + sg * (86f + q * 8f))
            celPetal(p, f, s * 0.22f * (1f - abs(q - 1.5f) * 0.1f), s * 0.06f, CEL_POINTED)
            drawPath(p, Color(0xFF3A2D25))
        }
    }
    f.set(x, y, deg)
    // Fanned rufous tail, body and head.
    p.reset()
    p.moveTo(f.x(-s * 0.26f, -s * 0.06f), f.y(-s * 0.26f, -s * 0.06f))
    p.lineTo(f.x(-s * 0.58f, -s * 0.2f), f.y(-s * 0.58f, -s * 0.2f))
    p.cubicTo(f.x(-s * 0.68f, -s * 0.1f), f.y(-s * 0.68f, -s * 0.1f), f.x(-s * 0.68f, s * 0.1f), f.y(-s * 0.68f, s * 0.1f), f.x(-s * 0.58f, s * 0.2f), f.y(-s * 0.58f, s * 0.2f))
    p.lineTo(f.x(-s * 0.26f, s * 0.06f), f.y(-s * 0.26f, s * 0.06f))
    p.close()
    drawPath(p, Color(0xFFA0603E))
    p.reset()
    p.moveTo(f.x(-s * 0.3f, 0f), f.y(-s * 0.3f, 0f))
    p.cubicTo(f.x(-s * 0.26f, -s * 0.1f), f.y(-s * 0.26f, -s * 0.1f), f.x(s * 0.24f, -s * 0.1f), f.y(s * 0.24f, -s * 0.1f), f.x(s * 0.3f, 0f), f.y(s * 0.3f, 0f))
    p.cubicTo(f.x(s * 0.24f, s * 0.1f), f.y(s * 0.24f, s * 0.1f), f.x(-s * 0.26f, s * 0.1f), f.y(-s * 0.26f, s * 0.1f), f.x(-s * 0.3f, 0f), f.y(-s * 0.3f, 0f))
    p.close()
    drawPath(p, Color(0xFF6E5442))
    drawCircle(Color(0xFF4A392E), radius = s * 0.075f, center = Offset(f.x(s * 0.33f, 0f), f.y(s * 0.33f, 0f)))
    drawCircle(Color(0xFFD9B45A), radius = s * 0.022f, center = Offset(f.x(s * 0.42f, 0f), f.y(s * 0.42f, 0f)))
}

/** A closed polygon from (x, y) fraction pairs. */
private fun DrawScope.celPoly(p: Path, pts: FloatArray, color: Color) {
    val w = size.width
    val h = size.height
    p.reset()
    p.moveTo(pts[0] * w, pts[1] * h)
    for (q in 1 until pts.size / 2) {
        p.lineTo(pts[q * 2] * w, pts[q * 2 + 1] * h)
    }
    p.close()
    drawPath(p, color)
}

/** Light catching the top edge of a range. */
private fun DrawScope.celRidgeLine(p: Path, pts: FloatArray, color: Color, width: Float, alpha: Float) {
    if (alpha <= 0.01f) return
    val w = size.width
    val h = size.height
    p.reset()
    p.moveTo(pts[0] * w, pts[1] * h)
    for (q in 1 until pts.size / 2) {
        p.lineTo(pts[q * 2] * w, pts[q * 2 + 1] * h)
    }
    drawPath(p, color, alpha = alpha, style = Stroke(width = width, cap = StrokeCap.Round))
}

// --- missing home: dusk; a little home with a warm lit window, a diya on the step, fireflies, the road home -------

private fun DrawScope.celHomeDusk(t: Float, k: CelebrationKit) {
    val w = size.width
    val h = size.height
    val u = min(w, h)
    val dusk = celSmooth(t / 4f)
    celSky(k, 
        lerp(Color(0xFF28325F), Color(0xFF1A224B), dusk),
        lerp(Color(0xFF7C6C99), Color(0xFF5B5589), dusk),
        lerp(Color(0xFFF1B68A), Color(0xFFDB9B7B), dusk),
        0.5f
    )
    celGlow(k.warmGlow, w * 0.3f, h * 0.6f, w * 0.9f, h * 0.12f, 0.35f)
    // The evening star, then the first stars, one by one.
    for (i in 0 until 55) {
        val appear = if (i == 0) celSmooth(celSeg(t, 0.2f, 1.0f)) else celSmooth(celSeg(t, 0.7f + k.rv[i] * 3.2f, 1.3f + k.rv[i] * 3.2f))
        if (appear <= 0f) continue
        val x = if (i == 0) w * 0.2f else w * k.rx[i]
        val y = if (i == 0) h * 0.13f else h * 0.55f * k.ry[i] * (0.4f + 0.6f * k.ry[i])
        val twinkle = 0.75f + 0.25f * sin(t * (0.6f + 0.7f * k.rv[i]) + k.rp[i] * CEL_TAU)
        val r = if (i == 0) u * 0.0055f else u * (0.0012f + 0.0024f * k.rs[i] * k.rs[i])
        val a = appear * twinkle * (if (i == 0) 1f else 0.4f + 0.5f * k.rs[i])
        if (i == 0) celGlow(k.coolGlow, x, y, u * 0.06f, u * 0.06f, 0.7f * appear)
        drawCircle(Color(0xFFF6F1E2), radius = r, center = Offset(x, y), alpha = a)
    }
    // Far hills, with a few village lights coming on.
    celHill(k.path, h * 0.6f, h * 0.012f, 0.5f, lerp(Color(0xFF5E5C88), Color(0xFF494C7A), dusk))
    for (j in 0 until 6) {
        val i = 55 + j
        val on = celSmooth(celSeg(t, 1.0f + k.rv[i] * 2f, 1.5f + k.rv[i] * 2f))
        if (on <= 0f) continue
        val lx = w * (0.05f + 0.9f * k.rx[i])
        val ly = h * (0.612f + 0.02f * k.ry[i])
        celGlow(k.fireGlow, lx, ly, u * 0.02f, u * 0.02f, 0.5f * on)
        drawCircle(Color(0xFFFFD98E), radius = u * 0.0035f, center = Offset(lx, ly), alpha = on * (0.8f + 0.2f * sin(t * 2f + j)))
    }
    celHill(k.path, h * 0.645f, h * 0.01f, 2.2f, lerp(Color(0xFF424A74), Color(0xFF353C66), dusk))
    // The rise, a tree beside the house, the meadow.
    celRolling(k.path, CEL_HOME_HILL, lerp(Color(0xFF3B4860), Color(0xFF2F3B54), dusk))
    val hx = w * 0.62f
    val gy = h * 0.668f
    val tree = lerp(Color(0xFF2A3549), Color(0xFF222C40), dusk)
    drawLine(tree, Offset(w * 0.3f, gy + h * 0.008f), Offset(w * 0.3f, gy - h * 0.06f), strokeWidth = u * 0.02f)
    drawCircle(tree, radius = u * 0.09f, center = Offset(w * 0.3f, gy - h * 0.085f))
    drawCircle(tree, radius = u * 0.07f, center = Offset(w * 0.24f, gy - h * 0.06f))
    drawCircle(tree, radius = u * 0.065f, center = Offset(w * 0.355f, gy - h * 0.055f))
    drawCircle(tree, radius = u * 0.045f, center = Offset(w * 0.86f, gy - u * 0.015f))
    drawCircle(tree, radius = u * 0.034f, center = Offset(w * 0.91f, gy - u * 0.002f))
    celHill(k.path, h * 0.8f, h * 0.014f, 4.1f, lerp(Color(0xFF2A344B), Color(0xFF222B40), dusk))
    celGrass(k, 110, 30, t, 0.88f, 1.02f, 0.06f, 0.1f, Color(0xFF1A2236), Color(0xFF20293E))
    // The road home, winding up to the door.
    celRibbon(k.path, CEL_ROAD, w * 0.34f, u * 0.05f)
    drawPath(k.path, lerp(Color(0xFF807284), Color(0xFF655A6E), dusk))
    celGlow(k.fireGlow, celRibX(CEL_ROAD, w, 0.9f), celRibY(CEL_ROAD, h, 0.9f), u * 0.12f, u * 0.035f, 0.3f * celSmooth(celSeg(t, 1.5f, 2.1f)))
    // The house.
    val lit1 = celSmooth(celSeg(t, 0.8f, 1.5f))
    val lit2 = celSmooth(celSeg(t, 1.2f, 1.9f))
    val diya = celSmooth(celSeg(t, 1.5f, 2.1f))
    val hw = u * 0.36f
    val wallH = h * 0.072f
    val roofH = h * 0.05f
    val left = hx - hw * 0.5f
    val right = hx + hw * 0.5f
    val eave = gy - wallH
    celGlow(k.fireGlow, hx, gy + u * 0.03f, u * 0.32f, u * 0.08f, 0.35f * lit1)
    drawRect(lerp(Color(0xFF5E3C38), Color(0xFF4A3034), dusk), topLeft = Offset(hx + hw * 0.2f, eave - roofH * 0.95f), size = Size(u * 0.032f, roofH * 0.7f))
    drawRect(lerp(Color(0xFFB89E8E), Color(0xFF94797A), dusk), topLeft = Offset(left, eave), size = Size(hw, wallH))
    drawRect(Color(0xFF2E2A40), topLeft = Offset(right - hw * 0.14f, eave), size = Size(hw * 0.14f, wallH), alpha = 0.25f)
    val roof = k.path
    roof.reset()
    roof.moveTo(left - u * 0.03f, eave + u * 0.004f)
    roof.lineTo(hx, eave - roofH)
    roof.lineTo(right + u * 0.03f, eave + u * 0.004f)
    roof.close()
    drawPath(roof, lerp(Color(0xFF6E403A), Color(0xFF52323A), dusk))
    for (q in 1..3) {
        val f = q / 4f
        val half = (hw * 0.5f + u * 0.03f) * (1f - f)
        drawLine(Color(0xFF2E1E24), Offset(hx - half, eave - roofH * f), Offset(hx + half, eave - roofH * f), strokeWidth = u * 0.003f, alpha = 0.35f)
    }
    drawLine(Color(0xFF3E2A2E), Offset(left - u * 0.03f, eave + u * 0.004f), Offset(right + u * 0.03f, eave + u * 0.004f), strokeWidth = u * 0.006f)
    // Smoke curling up from the chimney.
    val cx = hx + hw * 0.2f + u * 0.016f
    val cy = eave - roofH * 0.95f
    for (j in 0 until 2) {
        for (q in 0 until 10) {
            val a0 = q / 10f
            val a1 = (q + 1) / 10f
            val x0 = cx + sin(a0 * 3.6f - t * 1.1f + j * 2.4f) * u * 0.02f * a0 + a0 * u * 0.06f
            val x1 = cx + sin(a1 * 3.6f - t * 1.1f + j * 2.4f) * u * 0.02f * a1 + a1 * u * 0.06f
            drawLine(
                Color(0xFFD9D2E0), Offset(x0, cy - a0 * h * 0.07f), Offset(x1, cy - a1 * h * 0.07f),
                strokeWidth = u * (0.012f + 0.012f * a0), cap = StrokeCap.Round, alpha = 0.18f * sin(a0 * CEL_PI + 0.2f)
            )
        }
    }
    // Two warm windows lighting up, and the door with light at its edge.
    for (j in 0 until 2) {
        val lit = if (j == 0) lit1 else lit2
        val wx = hx + (if (j == 0) -1f else 1f) * hw * 0.29f
        val wy = eave + wallH * 0.36f
        val ww = u * 0.066f
        val wh = wallH * 0.42f
        celGlow(k.fireGlow, wx, wy, u * 0.12f, u * 0.09f, 0.55f * lit)
        drawRect(lerp(Color(0xFF3A3550), Color(0xFFFFCB72), lit), topLeft = Offset(wx - ww * 0.5f, wy - wh * 0.5f), size = Size(ww, wh))
        drawRect(Color(0xFFFFE7B0), topLeft = Offset(wx - ww * 0.42f, wy - wh * 0.42f), size = Size(ww * 0.84f, wh * 0.4f), alpha = 0.45f * lit)
        val frame = Color(0xFF3A2A2A)
        drawLine(frame, Offset(wx, wy - wh * 0.5f), Offset(wx, wy + wh * 0.5f), strokeWidth = u * 0.004f)
        drawLine(frame, Offset(wx - ww * 0.5f, wy), Offset(wx + ww * 0.5f, wy), strokeWidth = u * 0.004f)
        drawRect(frame, topLeft = Offset(wx - ww * 0.5f, wy - wh * 0.5f), size = Size(ww, wh), style = Stroke(width = u * 0.005f))
        drawRect(Color(0xFFCDBFB0), topLeft = Offset(wx - ww * 0.6f, wy + wh * 0.5f), size = Size(ww * 1.2f, u * 0.006f), alpha = 0.8f)
    }
    val dw = u * 0.052f
    val dh = wallH * 0.64f
    drawRoundRect(
        lerp(Color(0xFF6A4630), Color(0xFF55382A), dusk), topLeft = Offset(hx - dw * 0.5f, gy - dh), size = Size(dw, dh),
        cornerRadius = CornerRadius(dw * 0.5f, dw * 0.5f)
    )
    drawRect(Color(0xFFFFCB72), topLeft = Offset(hx + dw * 0.38f, gy - dh * 0.8f), size = Size(dw * 0.1f, dh * 0.8f), alpha = 0.85f * lit1)
    drawCircle(Color(0xFFD9B45A), radius = u * 0.0035f, center = Offset(hx - dw * 0.25f, gy - dh * 0.45f))
    // The step, and the diya burning on it.
    drawRect(lerp(Color(0xFF9A8E96), Color(0xFF7C7080), dusk), topLeft = Offset(hx - u * 0.06f, gy - u * 0.004f), size = Size(u * 0.12f, u * 0.014f))
    drawRect(lerp(Color(0xFF8A7E88), Color(0xFF6C6272), dusk), topLeft = Offset(hx - u * 0.075f, gy + u * 0.01f), size = Size(u * 0.15f, u * 0.014f))
    celDiya(k, hx + u * 0.036f, gy - u * 0.004f, u * 0.036f, t, diya)
    // Fireflies over the meadow.
    for (j in 0 until 30) {
        val i = 70 + j
        val appear = celSmooth(celSeg(t, 0.8f + k.rv[i] * 2f, 1.6f + k.rv[i] * 2f))
        if (appear <= 0f) continue
        val x = w * k.rx[i] + sin(t * (0.5f + 0.4f * k.rv[i]) + k.rp[i] * CEL_TAU) * u * 0.05f
        val y = h * (0.68f + 0.28f * k.ry[i]) + cos(t * (0.4f + 0.3f * k.rs[i]) + k.rp[i] * 9f) * u * 0.025f - t * u * 0.006f
        val glow = appear * (0.5f + 0.5f * sin(t * (1.0f + 1.1f * k.rv[i]) + k.rp[i] * 13f))
        val r = u * (0.003f + 0.002f * k.rs[i])
        drawCircle(Color(0xFFF2E27A), radius = r * 5f, center = Offset(x, y), alpha = 0.08f * glow)
        drawCircle(Color(0xFFF2E27A), radius = r * 2.2f, center = Offset(x, y), alpha = 0.22f * glow)
        drawCircle(Color(0xFFFFF9DC), radius = r, center = Offset(x, y), alpha = 0.9f * glow)
    }
}

/** A clay diya standing on (x, y), [s] wide, its flame lit by [lit] and flickering softly. */
private fun DrawScope.celDiya(k: CelebrationKit, x: Float, y: Float, s: Float, t: Float, lit: Float) {
    val flame = s * (1.05f + 0.08f * sin(t * 13f) + 0.05f * sin(t * 21f + 1f)) * lit
    if (lit > 0.01f) {
        celGlow(k.fireGlow, x, y - s * 0.6f, s * 3.2f, s * 2.6f, 0.85f * lit)
    }
    drawArc(
        Color(0xFFA4552E), startAngle = 0f, sweepAngle = 180f, useCenter = true,
        topLeft = Offset(x - s * 0.5f, y - s * 0.42f), size = Size(s, s * 0.62f)
    )
    drawOval(Color(0xFF7E3E22), topLeft = Offset(x - s * 0.5f, y - s * 0.2f), size = Size(s, s * 0.14f))
    drawArc(
        Color(0xFFD08A4E), startAngle = 20f, sweepAngle = 140f, useCenter = false,
        topLeft = Offset(x - s * 0.42f, y - s * 0.36f), size = Size(s * 0.84f, s * 0.48f),
        alpha = 0.6f, style = Stroke(width = s * 0.05f)
    )
    if (flame < 0.5f) return
    val sway = sin(t * 3.1f) * 6f
    k.frame.set(x + s * 0.28f, y - s * 0.16f, sway)
    celPetal(k.path, k.frame, flame, flame * 0.42f, CEL_POINTED)
    drawPath(k.path, Color(0xFFF29A3A), alpha = lit)
    celPetal(k.path, k.frame, flame * 0.66f, flame * 0.26f, CEL_POINTED)
    drawPath(k.path, Color(0xFFFFE9A6), alpha = lit)
}

// ===============================================================================================================
// v3.0.0: eight new scenes for the new feelings (rejected, lost, comparing, guilty, family, grateful, proud,
// hopeful). Same engine and rules as above: one Canvas, one clock, the kit's seeded particles (at most 150 per
// scene, index ranges noted per scene), Paths built in pixels and reused from the kit.
// ===============================================================================================================

/** Places in a skein of geese (leader first): how many ranks back each bird flies. */
private val CEL_SKEIN_RANK = floatArrayOf(0f, 1f, 1f, 2f, 2f, 3f, 3f)

/** The family home's windows: x (fraction of the half-width), y below the wall top, width, height (× u), light-up time. */
private val CEL_FAMILY_WIN = floatArrayOf(
    -0.55f, 0.245f, 0.1f, 0.11f, 0.9f,
    0.55f, 0.085f, 0.085f, 0.1f, 1.5f,
    -0.55f, 0.085f, 0.085f, 0.1f, 2.1f,
    0.55f, 0.245f, 0.1f, 0.11f, 2.7f,
)

/** Compass rose vertices clockwise from north (tip, waist, tip, …): radius as a fraction of the rose. */
private fun celCompassR(v: Int): Float = if (v % 4 == 0) 1f else if (v % 2 == 0) 0.56f else 0.17f

private fun celBowColor(b: Int): Color {
    if (b == 0) return Color(0xFFE08A84)
    if (b == 1) return Color(0xFFEBB57A)
    if (b == 2) return Color(0xFFEDDC8C)
    if (b == 3) return Color(0xFFA9CF95)
    if (b == 4) return Color(0xFF8FB5D9)
    return Color(0xFFA796C8)
}

/** A rainbow bow of six bands around (cx, cy), swept in by [reveal]; [reversed] for the outer bow of a double. */
private fun DrawScope.celBow(cx: Float, cy: Float, rr: Float, bw: Float, reveal: Float, alpha: Float, reversed: Boolean) {
    if (reveal <= 0f) return
    for (b in 0 until 6) {
        val c = celBowColor(if (reversed) 5 - b else b)
        val r = rr - b * bw
        drawArc(
            c, startAngle = 180f, sweepAngle = 180f * reveal, useCenter = false,
            topLeft = Offset(cx - r, cy - r), size = Size(r * 2f, r * 2f),
            alpha = alpha, style = Stroke(width = bw * 1.08f)
        )
    }
}

// --- rejected or let down: rain over a park bench clears, a double rainbow, and a robin comes to sit beside you ---
// Particles: rain 0..79, grass 85..106, clouds 110..115, puddle rings 120..125, sparkles 130..149.

private fun DrawScope.celRainClears(t: Float, k: CelebrationKit) {
    val w = size.width
    val h = size.height
    val u = min(w, h)
    val clear = celSmooth(celSeg(t, 0.4f, 2.6f))
    val rain = 1f - celSmooth(celSeg(t, 0.1f, 2.4f))
    celSky(k, 
        lerp(Color(0xFF5A6370), Color(0xFF8BBDE0), clear),
        lerp(Color(0xFF7B838D), Color(0xFFD6EAF1), clear),
        lerp(Color(0xFF8F969C), Color(0xFFF5EEDB), clear),
        0.55f
    )
    val sunX = w * 0.16f
    val sunY = h * 0.08f
    val drift = sin(t * 0.3f) * 2f
    celGlow(k.warmGlow, sunX, sunY, w * 0.75f, w * 0.75f, 0.8f * clear)
    celRays(k, k.path, sunX, sunY, h * 0.85f, 22f + drift, 100f + drift, 8, 2.6f, Color(0xFFFFF1C9), 0.17f * clear)
    // Heavy clouds drift apart and lift away.
    for (j in 0 until 6) {
        val i = 110 + j
        val away = if (j < 3) -1f else 1f
        val x = w * (0.05f + 0.18f * j) + away * clear * w * (0.32f + 0.2f * k.rv[i]) + sin(t * 0.35f + k.rp[i] * CEL_TAU) * u * 0.01f
        val y = h * (0.05f + 0.16f * k.ry[i]) - clear * h * 0.08f
        celCloud(
            x, y, u * (0.2f + 0.08f * k.rs[i]),
            lerp(Color(0xFF6C7480), Color(0xFFFBFCFC), clear),
            lerp(Color(0xFF575E69), Color(0xFFDCE4EA), clear)
        )
    }
    // A double rainbow sweeps in (the outer bow faint, its colours reversed).
    val reveal = celEaseOut(celSeg(t, 1.5f, 3.5f))
    val cx = w * 0.56f
    val cy = h * 0.8f
    val rr = min(w * 0.62f, h * 0.42f)
    celBow(cx, cy, rr * 1.2f, u * 0.016f, reveal, 0.16f, true)
    celBow(cx, cy, rr, u * 0.022f, reveal, 0.46f, false)
    celHill(k.path, h * 0.72f, h * 0.016f, 1.1f, lerp(Color(0xFF6D786C), Color(0xFF9CC48A), clear))
    celHill(k.path, h * 0.78f, h * 0.014f, 3.3f, lerp(Color(0xFF5C6A5E), Color(0xFF7FB070), clear))
    celBand(k, h * 0.835f, h, lerp(Color(0xFF4E5C50), Color(0xFF79A866), clear), lerp(Color(0xFF3B463F), Color(0xFF5B8A50), clear))
    // A puddle: rings while it rains, then the rainbow lying in it.
    val px = w * 0.64f
    val py = h * 0.905f
    val pw = w * 0.38f
    val ph = h * 0.04f
    drawOval(lerp(Color(0xFF6E7A84), Color(0xFFB9DAEA), clear), topLeft = Offset(px - pw * 0.5f, py - ph * 0.5f), size = Size(pw, ph))
    drawOval(Color(0xFFFFFFFF), topLeft = Offset(px - pw * 0.4f, py - ph * 0.42f), size = Size(pw * 0.5f, ph * 0.3f), alpha = 0.18f + 0.2f * clear)
    for (b in 0 until 6) {
        val y = py - ph * 0.2f + b * ph * 0.07f
        val half = pw * (0.3f - b * 0.02f) * reveal
        if (half > 1f) {
            drawLine(celBowColor(b), Offset(px - half, y), Offset(px + half, y), strokeWidth = ph * 0.06f, cap = StrokeCap.Round, alpha = 0.3f * reveal)
        }
    }
    for (j in 0 until 6) {
        val i = 120 + j
        val age = celFrac(t * (0.9f + 0.5f * k.rv[i]) + k.rp[i])
        val r = pw * 0.18f * age
        val a = (1f - age) * 0.6f * rain
        if (a > 0.01f && r > 1f) {
            val rx0 = px + (k.rx[i] - 0.5f) * pw * 0.6f
            val ry0 = py + (k.ry[i] - 0.5f) * ph * 0.4f
            drawOval(
                Color(0xFFF4F7F8), topLeft = Offset(rx0 - r, ry0 - r * 0.22f), size = Size(r * 2f, r * 0.44f),
                alpha = a, style = Stroke(width = u * 0.002f)
            )
        }
    }
    // The lamppost, still lit from the grey hour, and the bench.
    val lx = w * 0.13f
    val iron = lerp(Color(0xFF2E3236), Color(0xFF3B3A38), clear)
    celGlow(k.fireGlow, lx, h * 0.68f, u * 0.14f, u * 0.14f, 0.75f * (1f - clear) + 0.08f)
    drawLine(iron, Offset(lx, h * 0.95f), Offset(lx, h * 0.672f), strokeWidth = u * 0.012f)
    drawRect(iron, topLeft = Offset(lx - u * 0.022f, h * 0.947f), size = Size(u * 0.044f, u * 0.02f))
    drawRect(lerp(Color(0xFFFFD48A), Color(0xFFF1E4C8), clear), topLeft = Offset(lx - u * 0.017f, h * 0.664f), size = Size(u * 0.034f, u * 0.034f))
    drawRoundRect(
        iron, topLeft = Offset(lx - u * 0.028f, h * 0.656f), size = Size(u * 0.056f, u * 0.014f),
        cornerRadius = CornerRadius(u * 0.006f, u * 0.006f)
    )
    drawLine(iron, Offset(lx, h * 0.664f), Offset(lx, h * 0.664f + u * 0.034f), strokeWidth = u * 0.004f)
    val bx = w * 0.34f
    val by = h * 0.885f
    val bh = u * 0.15f
    val wood = lerp(Color(0xFF4A3B30), Color(0xFF7A5238), clear)
    drawLine(iron, Offset(bx - bh * 0.85f, by), Offset(bx - bh * 0.85f, by + u * 0.06f), strokeWidth = u * 0.009f)
    drawLine(iron, Offset(bx + bh * 0.85f, by), Offset(bx + bh * 0.85f, by + u * 0.06f), strokeWidth = u * 0.009f)
    drawLine(iron, Offset(bx - bh * 0.9f, by), Offset(bx - bh * 0.9f, by - u * 0.115f), strokeWidth = u * 0.008f)
    drawLine(iron, Offset(bx + bh * 0.9f, by), Offset(bx + bh * 0.9f, by - u * 0.115f), strokeWidth = u * 0.008f)
    for (q in 0 until 2) {
        drawRoundRect(
            wood, topLeft = Offset(bx - bh, by - u * (0.065f + q * 0.04f)), size = Size(bh * 2f, u * 0.017f),
            cornerRadius = CornerRadius(u * 0.004f, u * 0.004f)
        )
    }
    drawRoundRect(
        wood, topLeft = Offset(bx - bh * 1.04f, by - u * 0.014f), size = Size(bh * 2.08f, u * 0.02f),
        cornerRadius = CornerRadius(u * 0.004f, u * 0.004f)
    )
    drawLine(Color(0xFFFFF6E4), Offset(bx - bh * 0.95f, by - u * 0.012f), Offset(bx + bh * 0.95f, by - u * 0.012f), strokeWidth = u * 0.002f, alpha = 0.35f)
    // A robin flies in and settles on the back of the bench.
    val land = celSeg(t, 2.7f, 3.7f)
    val tx = bx + bh * 0.35f
    val ty = by - u * 0.106f
    val bs = u * 0.05f
    if (land >= 1f) {
        val hop = celSmooth(celSeg(t, 4.2f, 4.4f)) * (1f - celSmooth(celSeg(t, 4.4f, 4.65f)))
        celPerched(k.path, tx, ty - hop * bs * 0.5f, bs, 1f, Color(0xFF6B5444), Color(0xFFE0814A), Color(0xFF5A4636), sin(t * 2.6f))
    } else if (land > 0f) {
        val e = celEaseOut(land)
        val x = celMix(w * 1.08f, tx, e)
        val y = celMix(h * 0.6f, ty - bs * 0.5f, e) - sin(e * CEL_PI) * h * 0.05f
        celBird(k.path, x, y, bs * 1.5f, sin(t * 16f) * (1f - e * 0.6f), Color(0xFF6B5444), 1f)
    }
    celGrass(k, 85, 22, t, 0.94f, 1.02f, 0.05f, 0.08f, lerp(Color(0xFF3E5038), Color(0xFF5E8C48), clear), lerp(Color(0xFF475A40), Color(0xFF6E9A52), clear))
    // The rain: near drops long and soft, far ones fine; it thins drop by drop and stops.
    if (rain > 0.01f) {
        for (i in 0 until 80) {
            val keep = celSmooth((rain - k.rc[i] * 0.85f) / 0.15f)
            if (keep <= 0f) continue
            val d = k.rs[i] * k.rs[i]
            val y = h * (celFrac(k.ry[i] + t * (1.1f + 0.9f * d + 0.3f * k.rv[i])) * 1.12f - 0.06f)
            val x = w * (k.rx[i] * 1.2f - 0.1f) + (y - h * 0.5f) * 0.12f
            val len = u * (0.025f + 0.07f * d)
            drawLine(
                Color(0xFFDCE4EC), Offset(x, y), Offset(x - len * 0.12f, y - len),
                strokeWidth = u * (0.0015f + 0.004f * d), cap = StrokeCap.Round, alpha = keep * (0.5f - 0.3f * d)
            )
        }
    }
    celMotes(k, 130, 20, t, Color(0xFFFFFFFF), 0.55f * clear, 0.02f, 0.45f, 0.95f)
}

// --- lost: stars drift together into a compass rose, north wakes; a traveller with a lantern stops to look up -------
// Particles: rose stars 0..16 (start positions), sky stars 40..109, grass 110..135, fireflies 136..149.

private fun DrawScope.celStarCompass(t: Float, k: CelebrationKit) {
    val w = size.width
    val h = size.height
    val u = min(w, h)
    celSky(k, Color(0xFF0B1230), Color(0xFF1B2750), Color(0xFF34406E), 0.62f)
    withTransform({
        rotate(-24f, Offset(w * 0.5f, h * 0.3f))
    }) {
        celGlow(k.coolGlow, w * 0.5f, h * 0.3f, w * 1.0f, h * 0.055f, 0.3f * celSmooth(t / 1.5f))
    }
    for (j in 0 until 70) {
        val i = 40 + j
        val appear = celSmooth(celSeg(t, 0.1f + k.rv[i] * 1.6f, 0.9f + k.rv[i] * 1.6f))
        if (appear <= 0f) continue
        val twinkle = 0.7f + 0.3f * sin(t * (0.6f + 0.8f * k.rv[i]) + k.rp[i] * CEL_TAU)
        drawCircle(
            Color(0xFFF2F0E6), radius = u * (0.001f + 0.0022f * k.rs[i] * k.rs[i]),
            center = Offset(w * k.rx[i], h * 0.78f * k.ry[i]), alpha = appear * twinkle * (0.35f + 0.5f * k.rs[i])
        )
    }
    // Seventeen stars gather into a compass rose, which turns and settles on north.
    val cx = w * 0.5f
    val cy = h * 0.615f
    val rad = u * 0.25f
    val rot = -38f * (1f - celSpring(celSeg(t, 1.3f, 3.8f)))
    val pt = k.pt
    for (v in 0 until 17) {
        val g = celEaseOut(celSeg(t, 0.35f + v * 0.07f, 1.75f + v * 0.07f))
        val rv = if (v == 16) 0f else celCompassR(v)
        val a = (v * 22.5f + rot) * CEL_DEG
        val tx = cx + sin(a) * rv * rad
        val ty = cy - cos(a) * rv * rad
        val sx = w * k.rx[v]
        val sy = if (v % 2 == 0) h * (0.04f + 0.17f * k.ry[v]) else h * (0.47f + 0.3f * k.ry[v])
        val bend = sin(g * CEL_PI) * u * 0.08f * (k.rv[v] - 0.5f)
        pt[v * 2] = celMix(sx, tx, g) + bend
        pt[v * 2 + 1] = celMix(sy, ty, g) - bend * 0.5f
    }
    val gold = Color(0xFFE9CF8E)
    val shade = celSmooth(celSeg(t, 2.9f, 4.0f))
    if (shade > 0f) {
        for (q in 0 until 8) {
            val v = q * 2
            val n = v + 1
            val p = k.path
            p.reset()
            p.moveTo(pt[32], pt[33])
            p.lineTo(pt[v * 2], pt[v * 2 + 1])
            p.lineTo(pt[n * 2], pt[n * 2 + 1])
            p.close()
            drawPath(p, gold, alpha = (if (v % 4 == 0) 0.2f else 0.13f) * shade)
        }
    }
    val drawn = celSeg(t, 1.9f, 3.3f) * 16f
    for (e in 0 until 16) {
        val f = celClamp(drawn - e)
        if (f <= 0f) continue
        val n = (e + 1) % 16
        val x0 = pt[e * 2]
        val y0 = pt[e * 2 + 1]
        drawLine(
            gold, Offset(x0, y0), Offset(celMix(x0, pt[n * 2], f), celMix(y0, pt[n * 2 + 1], f)),
            strokeWidth = u * 0.0026f, cap = StrokeCap.Round, alpha = 0.7f
        )
    }
    val ring = celEaseOut(celSeg(t, 2.4f, 3.8f))
    if (ring > 0f) {
        val rr = rad * 0.74f
        drawArc(
            gold, startAngle = -90f + rot, sweepAngle = 360f * ring, useCenter = false,
            topLeft = Offset(cx - rr, cy - rr), size = Size(rr * 2f, rr * 2f),
            alpha = 0.4f, style = Stroke(width = u * 0.0018f)
        )
    }
    for (v in 0 until 17) {
        val major = v % 4 == 0 || v == 16
        val r = u * (if (major) 0.0065f else if (v % 2 == 0) 0.0048f else 0.0034f)
        val tw = 0.85f + 0.15f * sin(t * 2.2f + v * 1.3f)
        celGlow(k.coolGlow, pt[v * 2], pt[v * 2 + 1], r * 7f, r * 7f, 0.6f * tw)
        drawCircle(Color(0xFFFFF8E6), radius = r, center = Offset(pt[v * 2], pt[v * 2 + 1]), alpha = tw)
    }
    // North wakes: a warm star with a fine glint.
    val north = celSmooth(celSeg(t, 3.4f, 4.3f))
    if (north > 0f) {
        val nx = pt[0]
        val ny = pt[1]
        val gl = u * 0.04f * north
        celGlow(k.warmGlow, nx, ny, u * 0.07f, u * 0.07f, 0.8f * north)
        drawLine(Color(0xFFFFF3D0), Offset(nx - gl, ny), Offset(nx + gl, ny), strokeWidth = u * 0.0016f, cap = StrokeCap.Round, alpha = 0.7f * north)
        drawLine(Color(0xFFFFF3D0), Offset(nx, ny - gl * 1.3f), Offset(nx, ny + gl * 1.3f), strokeWidth = u * 0.0016f, cap = StrokeCap.Round, alpha = 0.7f * north)
    }
    // One slow shooting star.
    val sp = celSeg(t, 3.9f, 4.8f)
    if (sp > 0f && sp < 1f) {
        val e = celEaseOut(sp)
        val dx = -w * 0.34f
        val dy = h * 0.1f
        val dl = sqrt(dx * dx + dy * dy)
        val sx = w * 0.88f + dx * e
        val sy = h * 0.05f + dy * e
        val tail = u * 0.14f
        val ex = sx - dx / dl * tail
        val ey = sy - dy / dl * tail
        drawLine(
            brush = Brush.linearGradient(listOf(Color(0xFFFFF8E8), Color(0x00FFF8E8)), start = Offset(sx, sy), end = Offset(ex, ey)),
            start = Offset(sx, sy), end = Offset(ex, ey),
            strokeWidth = u * 0.003f, cap = StrokeCap.Round, alpha = sin(sp * CEL_PI) * 0.8f
        )
    }
    // Hills, a still lake holding the rose's light, the near shore.
    celHill(k.path, h * 0.8f, h * 0.012f, 1.6f, Color(0xFF1A2342))
    celBand(k, h * 0.82f, h * 0.9f, Color(0xFF2A3660), Color(0xFF1B2444))
    for (j in 0 until 7) {
        val y = h * (0.832f + j * 0.01f)
        val half = u * (0.05f + j * 0.014f) * (0.8f + 0.2f * sin(t * 0.9f + j))
        drawLine(
            Color(0xFFF2E2B8), Offset(cx - half, y), Offset(cx + half, y),
            strokeWidth = u * 0.003f, cap = StrokeCap.Round, alpha = (0.26f - j * 0.03f) * celSmooth(celSeg(t, 1.5f, 3f))
        )
    }
    celHill(k.path, h * 0.9f, h * 0.004f, 3.4f, Color(0xFF111A2E))
    val walk = celEaseOut(celSeg(t, 0f, 3.2f))
    celTraveller(k, w * celMix(0.1f, 0.26f, walk), h * 0.905f, u * 0.12f, t, 1f - celSmooth(celSeg(t, 2.7f, 3.3f)))
    celGrass(k, 110, 26, t, 0.93f, 1.02f, 0.05f, 0.08f, Color(0xFF0D1526), Color(0xFF141E33))
    celMotes(k, 136, 14, t, Color(0xFFF2E27A), 0.6f * celSmooth(celSeg(t, 1f, 2.5f)), 0.015f, 0.78f, 0.97f)
}

/** A cloaked traveller standing on (x, y), [s] tall, facing right with a lantern held out; [walking] 1 → 0 to stop. */
private fun DrawScope.celTraveller(k: CelebrationKit, x: Float, y: Float, s: Float, t: Float, walking: Float) {
    val ink = Color(0xFF0E1424)
    val stride = sin(t * 6f) * walking
    drawLine(ink, Offset(x - s * 0.04f, y - s * 0.42f), Offset(x - s * 0.04f + stride * s * 0.12f, y), strokeWidth = s * 0.07f, cap = StrokeCap.Round)
    drawLine(ink, Offset(x + s * 0.04f, y - s * 0.42f), Offset(x + s * 0.04f - stride * s * 0.12f, y), strokeWidth = s * 0.07f, cap = StrokeCap.Round)
    val p = k.path
    p.reset()
    p.moveTo(x - s * 0.06f, y - s * 0.86f)
    p.cubicTo(x - s * 0.2f, y - s * 0.7f, x - s * 0.22f, y - s * 0.45f, x - s * 0.2f, y - s * 0.34f)
    p.lineTo(x + s * 0.18f, y - s * 0.34f)
    p.cubicTo(x + s * 0.18f, y - s * 0.5f, x + s * 0.14f, y - s * 0.74f, x + s * 0.06f, y - s * 0.86f)
    p.close()
    drawPath(p, ink)
    val look = 1f - walking
    drawCircle(ink, radius = s * 0.085f, center = Offset(x + s * 0.01f - look * s * 0.01f, y - s * 0.94f - look * s * 0.012f))
    val hx = x + s * 0.24f
    val hy = y - s * 0.5f + sin(t * 6f) * s * 0.015f * walking
    drawLine(ink, Offset(x + s * 0.1f, y - s * 0.7f), Offset(hx, hy - s * 0.07f), strokeWidth = s * 0.05f, cap = StrokeCap.Round)
    celGlow(k.fireGlow, hx, hy, s * 0.9f, s * 0.9f, 0.7f)
    drawRoundRect(
        Color(0xFFFFD48A), topLeft = Offset(hx - s * 0.035f, hy - s * 0.05f), size = Size(s * 0.07f, s * 0.1f),
        cornerRadius = CornerRadius(s * 0.02f, s * 0.02f)
    )
}

// --- comparing myself: two different flowers, a rose and a sunflower, grow and bloom side by side in their own time ---
// Particles: grass 0..29, meadow flowers 30..53, petals 60..79, pollen 100..123, far birds 140..142.

private fun DrawScope.celTwinBlooms(t: Float, k: CelebrationKit) {
    val w = size.width
    val h = size.height
    val u = min(w, h)
    val morning = celSmooth(t / 3f)
    celSky(k, 
        lerp(Color(0xFF9AB8D6), Color(0xFFA9CBE6), morning),
        lerp(Color(0xFFEFD6C2), Color(0xFFF6E7CF), morning),
        Color(0xFFF7E2C0),
        0.55f
    )
    celGlow(k.warmGlow, w * 0.5f, h * 0.6f, w * 0.95f, h * 0.22f, 0.45f + 0.25f * morning)
    celFarBirds(k, 140, 3, t, 0.5f, 0.06f, Color(0xFF7A6A60), 0.45f, 0.035f, 0.9f)
    celHill(k.path, h * 0.66f, h * 0.014f, 0.8f, Color(0xFFB8C6A4))
    celHill(k.path, h * 0.705f, h * 0.012f, 2.4f, Color(0xFF9DB487))
    // A low hedge and a white picket fence.
    for (j in 0 until 10) {
        val x = w * (j / 9f)
        val r = u * (0.07f + 0.018f * sin(j * 1.7f))
        drawCircle(Color(0xFF6C8C52), radius = r, center = Offset(x, h * 0.75f))
        drawCircle(Color(0xFF86A665), radius = r * 0.7f, center = Offset(x - r * 0.2f, h * 0.75f - r * 0.3f), alpha = 0.6f)
    }
    val fenceTop = h * 0.755f
    val fence = Color(0xFFF4EEE2)
    drawRect(fence, topLeft = Offset(0f, fenceTop + h * 0.012f), size = Size(w, u * 0.01f), alpha = 0.85f)
    drawRect(fence, topLeft = Offset(0f, fenceTop + h * 0.034f), size = Size(w, u * 0.01f), alpha = 0.85f)
    for (j in 0 until 15) {
        val x = w * (j + 0.5f) / 15f
        val p = k.path
        p.reset()
        p.moveTo(x - u * 0.011f, fenceTop + h * 0.052f)
        p.lineTo(x - u * 0.011f, fenceTop + u * 0.012f)
        p.lineTo(x, fenceTop)
        p.lineTo(x + u * 0.011f, fenceTop + u * 0.012f)
        p.lineTo(x + u * 0.011f, fenceTop + h * 0.052f)
        p.close()
        drawPath(p, fence, alpha = 0.92f)
    }
    celBand(k, h * 0.8f, h, Color(0xFF8AAE68), Color(0xFF5B8248))
    // The bed the two flowers share.
    drawOval(Color(0xFF5E4130), topLeft = Offset(w * 0.14f, h * 0.835f), size = Size(w * 0.72f, h * 0.06f))
    drawOval(Color(0xFF7A563C), topLeft = Offset(w * 0.17f, h * 0.838f), size = Size(w * 0.66f, h * 0.03f), alpha = 0.7f)
    for (j in 0 until 24) {
        val i = 30 + j
        val grow = celEaseOut(celSeg(t, 0.3f + k.rv[i] * 1.6f, 1.2f + k.rv[i] * 1.6f))
        celWildflower(w * k.rx[i], h * (0.905f + 0.085f * k.ry[i]), u * (0.008f + 0.012f * k.ry[i]) * grow, k.rc[i], k.rp[i] * 6f)
    }
    val baseY = h * 0.865f
    // Left: a rose.
    celStem(k, w * 0.34f, baseY, h * 0.615f, t, 0.2f, 1.5f, 1f)
    val rtx = k.pt[0]
    val rty = k.pt[1]
    val roseBud = celSmooth(celSeg(t, 0.9f, 1.5f))
    val roseOpen = celSpring(celSeg(t, 1.4f, 3.0f))
    if (roseBud > 0f) {
        celGlow(k.roseGlow, rtx, rty, u * 0.25f, u * 0.25f, 0.5f * roseOpen)
        celLeaf(k, rtx, rty + u * 0.01f, 150f, u * 0.045f * roseBud, u * 0.016f, Color(0xFF557A3E), 1f)
        celLeaf(k, rtx, rty + u * 0.01f, -150f, u * 0.045f * roseBud, u * 0.016f, Color(0xFF557A3E), 1f)
        celRose(k, rtx, rty, u * 0.105f * (0.35f + 0.65f * roseBud), celMix(0.08f, 1f, roseOpen))
    }
    // Right: a sunflower, taller, opening later.
    celStem(k, w * 0.67f, baseY, h * 0.55f, t, 0.5f, 1.9f, -1f)
    val stx = k.pt[0]
    val sty = k.pt[1]
    val sunBud = celSmooth(celSeg(t, 1.3f, 1.9f))
    val sunOpen = celSpring(celSeg(t, 1.9f, 3.5f))
    if (sunBud > 0f) {
        celGlow(k.warmGlow, stx, sty, u * 0.28f, u * 0.28f, 0.55f * sunOpen)
        celSunflower(k, stx, sty, u * 0.12f * (0.35f + 0.65f * sunBud), sunOpen, t)
    }
    // A butterfly visits one, then the other, then goes on its way.
    if (t > 1.9f) {
        val a1 = celSmooth(celSeg(t, 1.9f, 3.0f))
        val a2 = celSmooth(celSeg(t, 3.5f, 4.4f))
        val a3 = celSmooth(celSeg(t, 5.0f, 6.0f))
        val x1 = celMix(-w * 0.1f, rtx + u * 0.01f, a1)
        val y1 = celMix(h * 0.5f, rty - u * 0.12f, a1)
        val x2 = celMix(x1, stx, a2)
        val y2 = celMix(y1, sty - u * 0.15f, a2) - sin(a2 * CEL_PI) * u * 0.08f
        val x = celMix(x2, w * 1.1f, a3) + sin(t * 1.3f) * u * 0.012f
        val y = celMix(y2, h * 0.5f, a3) + sin(t * 2.1f) * u * 0.01f
        celButterfly(x, y, u * 0.034f, t * 13f, sin(t * 1.7f) * 12f, Color(0xFFEFA03A), Color(0xFFB8641E), 1f)
    }
    celPetalShower(k, 60, 20, t, 2.8f, Color(0xFFF7C9D0), Color(0xFFFCE9A8), Color(0xFFFFF6EA), 0.08f, 0.8f, 0.02f)
    celGrass(k, 0, 30, t, 0.95f, 1.02f, 0.05f, 0.08f, Color(0xFF5E8A45), Color(0xFF6F9A52))
    celMotes(k, 100, 24, t, Color(0xFFFFF1C2), 0.6f, 0.02f, 0.45f, 0.95f)
}

/** A stem growing from (x, baseY) up to [topY] between [a] and [b] seconds, with two leaves. Its tip is left in k.pt[0..1]. */
private fun DrawScope.celStem(k: CelebrationKit, x: Float, baseY: Float, topY: Float, t: Float, a: Float, b: Float, side: Float) {
    val u = min(size.width, size.height)
    val g = celEaseOut(celSeg(t, a, b))
    val tipY = celMix(baseY, topY, g)
    val tipX = x + (sin(t * 1.1f + side) * 0.006f + side * 0.012f) * u * g
    k.pt[0] = tipX
    k.pt[1] = tipY
    if (g <= 0f) return
    val p = k.path2
    p.reset()
    p.moveTo(x, baseY)
    p.cubicTo(x - side * u * 0.02f, celMix(baseY, tipY, 0.35f), tipX + side * u * 0.015f, celMix(baseY, tipY, 0.7f), tipX, tipY)
    drawPath(p, Color(0xFF557A3E), style = Stroke(width = u * 0.011f, cap = StrokeCap.Round))
    val lg = celEaseOut(celSeg(t, a + (b - a) * 0.5f, b + 0.4f))
    celLeaf(k, celMix(x, tipX, 0.3f), celMix(baseY, tipY, 0.3f), 58f + sin(t * 1.2f + side) * 4f, u * 0.1f * lg, u * 0.045f * lg, Color(0xFF6E8F4E), 1f)
    celLeaf(k, celMix(x, tipX, 0.52f), celMix(baseY, tipY, 0.52f), -60f + sin(t * 1.1f + side) * 4f, u * 0.09f * lg, u * 0.04f * lg, Color(0xFF7E9C58), 1f)
}

/** A sunflower facing us at (x, y), [rad] to the petal tips when fully [open] (spring values may overshoot 1). */
private fun DrawScope.celSunflower(k: CelebrationKit, x: Float, y: Float, rad: Float, open: Float, t: Float) {
    for (q in 0 until 14) {
        k.frame.set(x, y, q * (360f / 14f) + 13f + t * 1.5f)
        celPetal(k.path, k.frame, rad * celMix(0.35f, 1.0f, open), rad * celMix(0.14f, 0.26f, open), CEL_POINTED)
        drawPath(k.path, Color(0xFFE0A23A))
    }
    for (q in 0 until 14) {
        k.frame.set(x, y, q * (360f / 14f) + t * 1.5f)
        celPetal(k.path, k.frame, rad * celMix(0.3f, 0.9f, open), rad * celMix(0.12f, 0.24f, open), CEL_POINTED)
        drawPath(k.path, Color(0xFFF6CC4A))
        celPetal(k.path, k.frame, rad * celMix(0.25f, 0.7f, open), rad * 0.08f, CEL_POINTED)
        drawPath(k.path, Color(0xFFFCE38A), alpha = 0.6f)
    }
    val disc = rad * celMix(0.32f, 0.36f, open)
    drawCircle(Color(0xFF5A3A1E), radius = disc, center = Offset(x, y))
    drawCircle(Color(0xFF7A4E26), radius = disc * 0.78f, center = Offset(x, y))
    for (q in 0 until 34) {
        val rr = sqrt((q + 0.5f) / 34f) * disc * 0.86f
        val a = q * 2.3999631f
        drawCircle(Color(0xFFC08A3E), radius = disc * 0.055f, center = Offset(x + cos(a) * rr, y + sin(a) * rr), alpha = 0.8f)
    }
}

// --- guilty or regretful: a paper boat is let go and drifts out over calm water into the evening light ------------
// Particles: reeds 0..29, sparkles 60..77, fireflies 80..99, far birds 110..113, swells 130..141.

private fun DrawScope.celPaperBoat(t: Float, k: CelebrationKit) {
    val w = size.width
    val h = size.height
    val u = min(w, h)
    val glow = celSmooth(t / 3f)
    celSky(k, 
        lerp(Color(0xFF6E7EA6), Color(0xFF7F9CC6), glow),
        lerp(Color(0xFFE0A88E), Color(0xFFF2C9A0), glow),
        lerp(Color(0xFFF2C08C), Color(0xFFFCE1B2), glow),
        0.6f
    )
    val horizon = h * 0.6f
    val sunX = w * 0.62f
    val sunY = h * celMix(0.555f, 0.57f, celSmooth(t / 6f))
    celGlow(k.warmGlow, sunX, sunY, w * 0.9f, h * 0.2f, 0.6f + 0.25f * glow)
    drawCircle(Color(0xFFFFE9BE), radius = u * 0.06f, center = Offset(sunX, sunY))
    celFarBirds(k, 110, 4, t, 0.47f, 0.06f, Color(0xFF6A5A5A), 0.45f, 0.035f, 0.9f)
    celHill(k.path, horizon - h * 0.008f, h * 0.012f, 0.9f, Color(0xFFA08FA6))
    celHill(k.path, horizon + h * 0.002f, h * 0.006f, 2.6f, Color(0xFF857C98))
    celBand(k, horizon + h * 0.006f, h, Color(0xFFEAC9A8), Color(0xFF5F7096))
    // The sun's path on the water, and long soft swells.
    for (j in 0 until 14) {
        val y = horizon + h * (0.012f + j * 0.016f)
        val half = u * (0.03f + j * 0.008f) * (0.7f + 0.3f * sin(t * 1.3f + j * 1.7f))
        drawLine(Color(0xFFFFE6B5), Offset(sunX - half, y), Offset(sunX + half, y), strokeWidth = u * 0.004f, cap = StrokeCap.Round, alpha = 0.5f - j * 0.03f)
    }
    for (j in 0 until 12) {
        val i = 130 + j
        val y = horizon + (h - horizon) * (0.08f + 0.9f * k.ry[i])
        val x = w * k.rx[i] + sin(t * 0.5f + k.rp[i] * CEL_TAU) * u * 0.02f
        val half = u * (0.04f + 0.1f * k.rs[i]) * (0.5f + (y - horizon) / (h - horizon))
        drawLine(Color(0xFFF7EEDD), Offset(x - half, y), Offset(x + half, y), strokeWidth = u * 0.0025f, cap = StrokeCap.Round, alpha = 0.22f)
    }
    celMotes(k, 60, 18, t, Color(0xFFFFE8B8), 0.55f * glow, 0f, 0.62f, 0.98f)
    // Rings where it was let go.
    val relX = w * 0.36f
    val relY = h * 0.9f
    for (r in 0 until 3) {
        val age = celSeg(t, 0.4f + r * 0.45f, 2.6f + r * 0.45f)
        if (age <= 0f || age >= 1f) continue
        val rr = u * (0.06f + 0.3f * age)
        drawOval(
            Color(0xFFFFF4E2), topLeft = Offset(relX - rr, relY - rr * 0.22f), size = Size(rr * 2f, rr * 0.44f),
            alpha = (1f - age) * 0.5f, style = Stroke(width = u * 0.0026f)
        )
    }
    // The boat drifts out toward the light, smaller and smaller, with a soft V of wake.
    val go = celSmooth(celSeg(t, 0.5f, 6.0f))
    val endX = sunX - u * 0.02f
    val endY = h * 0.665f
    val bx = celMix(relX, endX, go)
    val by = celMix(relY, endY, go) + sin(t * 2.1f) * u * 0.004f
    val bs = u * celMix(0.12f, 0.04f, go)
    val roll = sin(t * 1.7f) * 4f
    if (go > 0.01f) {
        val dvx = relX - endX
        val dvy = relY - endY
        val dl = sqrt(dvx * dvx + dvy * dvy)
        val ux = dvx / dl
        val uy = dvy / dl
        val wl = bs * 2.2f
        val sx = bx
        val sy = by + bs * 0.02f
        drawLine(Color(0xFFFFF4E2), Offset(sx, sy), Offset(sx + (ux * 0.955f - uy * 0.296f) * wl, sy + (uy * 0.955f + ux * 0.296f) * wl), strokeWidth = u * 0.0024f, cap = StrokeCap.Round, alpha = 0.32f * celSmooth(go * 8f))
        drawLine(Color(0xFFFFF4E2), Offset(sx, sy), Offset(sx + (ux * 0.955f + uy * 0.296f) * wl, sy + (uy * 0.955f - ux * 0.296f) * wl), strokeWidth = u * 0.0024f, cap = StrokeCap.Round, alpha = 0.32f * celSmooth(go * 8f))
    }
    celGlow(k.warmGlow, bx, by + bs * 0.3f, bs * 1.8f, bs * 0.4f, 0.4f)
    withTransform({
        translate(bx, by)
        rotate(-roll, Offset.Zero)
    }) {
        celBoatShape(k.path, bs, -1f, 0.22f)
    }
    withTransform({
        translate(bx, by)
        rotate(roll, Offset.Zero)
    }) {
        celBoatShape(k.path, bs, 1f, 1f)
    }
    // Reeds at both edges of the near bank, cattails swaying.
    for (i in 0 until 30) {
        val left = i < 16
        val rx0 = if (left) w * 0.2f * k.rx[i] else w * (0.8f + 0.22f * k.rx[i])
        val ry0 = h * (0.96f + 0.06f * k.ry[i])
        val tall = u * (0.16f + 0.14f * k.rs[i])
        val lean = 0.1f * sin(t * 1.2f + k.rp[i] * CEL_TAU) + (if (left) 0.06f else -0.06f)
        val tx = rx0 + lean * tall
        val ty = ry0 - tall
        val reed = if (k.rc[i] < 0.5f) Color(0xFF4E5A3E) else Color(0xFF5E6A46)
        drawLine(reed, Offset(rx0, ry0), Offset(tx, ty), strokeWidth = u * (0.004f + 0.003f * k.rs[i]), cap = StrokeCap.Round)
        if (k.rc[i] < 0.35f) {
            drawLine(
                Color(0xFF5A3F2A), Offset(celMix(rx0, tx, 0.76f), celMix(ry0, ty, 0.76f)), Offset(celMix(rx0, tx, 0.92f), celMix(ry0, ty, 0.92f)),
                strokeWidth = u * 0.013f, cap = StrokeCap.Round
            )
        }
    }
    // Fireflies come out over the water as the evening deepens.
    for (j in 0 until 20) {
        val i = 80 + j
        val appear = celSmooth(celSeg(t, 1.5f + k.rv[i] * 2f, 2.3f + k.rv[i] * 2f))
        if (appear <= 0f) continue
        val x = w * k.rx[i] + sin(t * (0.5f + 0.4f * k.rv[i]) + k.rp[i] * CEL_TAU) * u * 0.05f
        val y = h * (0.66f + 0.3f * k.ry[i]) + cos(t * (0.4f + 0.3f * k.rs[i]) + k.rp[i] * 9f) * u * 0.025f
        val g = appear * (0.5f + 0.5f * sin(t * (1.0f + 1.1f * k.rv[i]) + k.rp[i] * 13f))
        val r = u * (0.003f + 0.002f * k.rs[i])
        drawCircle(Color(0xFFF2E27A), radius = r * 5f, center = Offset(x, y), alpha = 0.08f * g)
        drawCircle(Color(0xFFF2E27A), radius = r * 2.2f, center = Offset(x, y), alpha = 0.22f * g)
        drawCircle(Color(0xFFFFF9DC), radius = r, center = Offset(x, y), alpha = 0.9f * g)
    }
}

/** An origami paper boat around the origin (its waterline), [s] = half the hull length. [flip] = -1 draws the reflection. */
private fun DrawScope.celBoatShape(p: Path, s: Float, flip: Float, alpha: Float) {
    val f = s * flip
    val paper = Color(0xFFF8F1E2)
    val shade = Color(0xFFDCCCB0)
    p.reset()
    p.moveTo(-0.48f * s, -0.42f * f)
    p.lineTo(0f, -1.25f * f)
    p.lineTo(0f, -0.42f * f)
    p.close()
    drawPath(p, paper, alpha = alpha)
    p.reset()
    p.moveTo(0.48f * s, -0.42f * f)
    p.lineTo(0f, -1.25f * f)
    p.lineTo(0f, -0.42f * f)
    p.close()
    drawPath(p, shade, alpha = alpha)
    p.reset()
    p.moveTo(-1.0f * s, -0.42f * f)
    p.lineTo(1.0f * s, -0.42f * f)
    p.lineTo(0.62f * s, 0.04f * f)
    p.lineTo(-0.62f * s, 0.04f * f)
    p.close()
    drawPath(p, paper, alpha = alpha)
    p.reset()
    p.moveTo(-1.0f * s, -0.42f * f)
    p.lineTo(1.0f * s, -0.42f * f)
    p.lineTo(0.86f * s, -0.26f * f)
    p.lineTo(-0.86f * s, -0.26f * f)
    p.close()
    drawPath(p, shade, alpha = alpha * 0.8f)
    if (alpha > 0.5f) {
        val crease = Color(0xFFB9A88A)
        drawLine(crease, Offset(0f, -1.25f * f), Offset(0f, -0.42f * f), strokeWidth = s * 0.02f, alpha = 0.6f)
        drawLine(crease, Offset(-0.62f * s, 0.04f * f), Offset(0.62f * s, 0.04f * f), strokeWidth = s * 0.02f, alpha = 0.5f)
        drawLine(Color(0xFF5F7096), Offset(-0.7f * s, 0.06f * f), Offset(0.7f * s, 0.06f * f), strokeWidth = s * 0.05f, cap = StrokeCap.Round, alpha = 0.25f)
    }
}

// --- family stress: evening falls on a family home; its windows light up one by one, the moon rises -------------
// Particles: stars 0..49, fireflies 60..89, chimney smoke 100..105, grass 110..139.

private fun DrawScope.celHomeWindows(t: Float, k: CelebrationKit) {
    val w = size.width
    val h = size.height
    val u = min(w, h)
    val eve = celSmooth(t / 4f)
    celSky(k, 
        lerp(Color(0xFF3B4A7C), Color(0xFF1D2652), eve),
        lerp(Color(0xFF9A85A8), Color(0xFF5E5A8C), eve),
        lerp(Color(0xFFF1B88C), Color(0xFFD89C7C), eve),
        0.55f
    )
    for (i in 0 until 50) {
        val appear = celSmooth(celSeg(t, 0.6f + k.rv[i] * 3f, 1.2f + k.rv[i] * 3f))
        if (appear <= 0f) continue
        val twinkle = 0.75f + 0.25f * sin(t * (0.6f + 0.7f * k.rv[i]) + k.rp[i] * CEL_TAU)
        drawCircle(
            Color(0xFFF6F1E2), radius = u * (0.0012f + 0.0024f * k.rs[i] * k.rs[i]),
            center = Offset(w * k.rx[i], h * 0.56f * k.ry[i] * (0.4f + 0.6f * k.ry[i])), alpha = appear * twinkle * (0.4f + 0.5f * k.rs[i])
        )
    }
    val mx = w * 0.87f
    val my = h * celMix(0.6f, 0.5f, celEaseOut(t / 5f))
    celGlow(k.coolGlow, mx, my, u * 0.3f, u * 0.3f, 0.6f)
    drawCircle(Color(0xFFF6EED6), radius = u * 0.05f, center = Offset(mx, my))
    drawCircle(Color(0xFFE4DAC0), radius = u * 0.012f, center = Offset(mx - u * 0.015f, my - u * 0.01f), alpha = 0.6f)
    drawCircle(Color(0xFFE4DAC0), radius = u * 0.008f, center = Offset(mx + u * 0.018f, my + u * 0.012f), alpha = 0.5f)
    celHill(k.path, h * 0.7f, h * 0.012f, 0.6f, lerp(Color(0xFF5C5A86), Color(0xFF444A78), eve))
    celHill(k.path, h * 0.76f, h * 0.01f, 2.1f, lerp(Color(0xFF3F4A6A), Color(0xFF2D3756), eve))
    celBand(k, h * 0.79f, h, lerp(Color(0xFF4F6650), Color(0xFF2C3A3A), eve), lerp(Color(0xFF34443C), Color(0xFF1C2628), eve))
    val hx = w * 0.5f
    val gy = h * 0.8f
    val half = u * 0.27f
    val wallTop = gy - u * 0.34f
    val apex = wallTop - u * 0.17f
    val wall = lerp(Color(0xFFB79B86), Color(0xFF6B5E70), eve)
    val roof = lerp(Color(0xFF5A4652), Color(0xFF2E2A40), eve)
    val tree = lerp(Color(0xFF2F3A45), Color(0xFF1E2636), eve)
    // A tree beside the house.
    val tx = hx - half - u * 0.07f
    drawLine(tree, Offset(tx, gy + u * 0.01f), Offset(tx, gy - u * 0.2f), strokeWidth = u * 0.025f)
    drawCircle(tree, radius = u * 0.11f, center = Offset(tx, gy - u * 0.28f))
    drawCircle(tree, radius = u * 0.08f, center = Offset(tx - u * 0.07f, gy - u * 0.2f))
    drawCircle(tree, radius = u * 0.075f, center = Offset(tx + u * 0.06f, gy - u * 0.19f))
    // The chimney and a curl of smoke.
    val chx = hx + half * 0.5f
    for (j in 0 until 6) {
        val i = 100 + j
        val age = celFrac(t * 0.22f + j / 6f + k.rp[i] * 0.05f)
        val sx = chx + sin(age * 3f + t * 0.8f) * u * 0.02f + age * u * 0.07f
        val sy = apex + u * 0.03f - age * u * 0.24f
        drawCircle(Color(0xFFD9D2E0), radius = u * (0.014f + 0.03f * age), center = Offset(sx, sy), alpha = 0.2f * sin(age * CEL_PI))
    }
    drawRect(roof, topLeft = Offset(chx - u * 0.025f, apex + u * 0.03f), size = Size(u * 0.05f, u * 0.1f))
    drawRect(wall, topLeft = Offset(hx - half, wallTop), size = Size(half * 2f, gy - wallTop))
    drawLine(roof, Offset(hx - half, wallTop + u * 0.17f), Offset(hx + half, wallTop + u * 0.17f), strokeWidth = u * 0.007f, alpha = 0.45f)
    val p = k.path
    p.reset()
    p.moveTo(hx - half - u * 0.035f, wallTop + u * 0.012f)
    p.lineTo(hx, apex)
    p.lineTo(hx + half + u * 0.035f, wallTop + u * 0.012f)
    p.close()
    drawPath(p, roof)
    drawLine(Color(0xFFF3E6D0), Offset(hx - half - u * 0.035f, wallTop + u * 0.012f), Offset(hx, apex), strokeWidth = u * 0.004f, alpha = 0.25f)
    drawLine(Color(0xFFF3E6D0), Offset(hx, apex), Offset(hx + half + u * 0.035f, wallTop + u * 0.012f), strokeWidth = u * 0.004f, alpha = 0.25f)
    // The windows light up one by one; the family shows in two of them.
    for (q in 0 until 4) {
        val lit = celSmooth(celSeg(t, CEL_FAMILY_WIN[q * 5 + 4], CEL_FAMILY_WIN[q * 5 + 4] + 0.5f))
        val wx = hx + CEL_FAMILY_WIN[q * 5] * half
        val wy = wallTop + CEL_FAMILY_WIN[q * 5 + 1] * u
        val people = if (q == 0) 3 else if (q == 2) 1 else 0
        celLitWindow(k, wx, wy, CEL_FAMILY_WIN[q * 5 + 2] * u, CEL_FAMILY_WIN[q * 5 + 3] * u, lit, people, t)
        if (CEL_FAMILY_WIN[q * 5 + 1] > 0.2f) celGlow(k.fireGlow, wx, gy + u * 0.03f, u * 0.14f, u * 0.03f, 0.4f * lit)
    }
    val attic = celSmooth(celSeg(t, 3.2f, 3.7f))
    val ay = apex + u * 0.095f
    celGlow(k.fireGlow, hx, ay, u * 0.07f, u * 0.07f, 0.55f * attic)
    drawCircle(lerp(Color(0xFF2E2C44), Color(0xFFFFC870), attic), radius = u * 0.028f, center = Offset(hx, ay))
    drawCircle(Color(0xFF3A2A2A), radius = u * 0.028f, center = Offset(hx, ay), style = Stroke(width = u * 0.005f))
    drawLine(Color(0xFF3A2A2A), Offset(hx - u * 0.028f, ay), Offset(hx + u * 0.028f, ay), strokeWidth = u * 0.004f)
    drawLine(Color(0xFF3A2A2A), Offset(hx, ay - u * 0.028f), Offset(hx, ay + u * 0.028f), strokeWidth = u * 0.004f)
    // The door, the porch lamp, and the path lit by it.
    val porch = celSmooth(celSeg(t, 3.6f, 4.0f))
    val dw = u * 0.075f
    val dh = u * 0.15f
    p.reset()
    p.moveTo(hx - dw * 0.5f, gy + u * 0.002f)
    p.lineTo(hx + dw * 0.5f, gy + u * 0.002f)
    p.lineTo(hx + dw * 2.2f, h * 1.01f)
    p.lineTo(hx - dw * 2.2f, h * 1.01f)
    p.close()
    drawPath(p, lerp(Color(0xFF8E8478), Color(0xFF4A4650), eve))
    celGlow(k.fireGlow, hx, gy + u * 0.02f, u * 0.16f, u * 0.05f, 0.6f * porch)
    drawRoundRect(
        lerp(Color(0xFF6A4630), Color(0xFF55382A), eve), topLeft = Offset(hx - dw * 0.5f, gy - dh), size = Size(dw, dh),
        cornerRadius = CornerRadius(dw * 0.5f, dw * 0.5f)
    )
    drawRoundRect(
        Color(0xFFFFCB72), topLeft = Offset(hx - dw * 0.3f, gy - dh * 0.88f), size = Size(dw * 0.6f, dh * 0.22f),
        cornerRadius = CornerRadius(dw * 0.3f, dw * 0.3f), alpha = 0.85f * porch
    )
    drawCircle(Color(0xFFD9B45A), radius = u * 0.0045f, center = Offset(hx + dw * 0.28f, gy - dh * 0.45f))
    val lampX = hx + dw * 0.95f
    val lampY = gy - dh * 0.8f
    celGlow(k.fireGlow, lampX, lampY, u * 0.09f, u * 0.09f, 0.8f * porch)
    drawRoundRect(
        lerp(Color(0xFF3A3550), Color(0xFFFFE2A0), porch), topLeft = Offset(lampX - u * 0.011f, lampY - u * 0.016f),
        size = Size(u * 0.022f, u * 0.032f), cornerRadius = CornerRadius(u * 0.005f, u * 0.005f)
    )
    // Bushes along the front.
    val bush = lerp(Color(0xFF3E5A40), Color(0xFF223028), eve)
    for (q in 0 until 4) {
        val side = if (q < 2) -1f else 1f
        val bxq = hx + side * (half * (0.45f + 0.35f * (q % 2)))
        drawCircle(bush, radius = u * (0.045f + 0.01f * (q % 2)), center = Offset(bxq, gy + u * 0.005f))
    }
    for (j in 0 until 30) {
        val i = 60 + j
        val appear = celSmooth(celSeg(t, 1.8f + k.rv[i] * 2f, 2.6f + k.rv[i] * 2f))
        if (appear <= 0f) continue
        val x = w * k.rx[i] + sin(t * (0.5f + 0.4f * k.rv[i]) + k.rp[i] * CEL_TAU) * u * 0.05f
        val y = h * (0.78f + 0.2f * k.ry[i]) + cos(t * (0.4f + 0.3f * k.rs[i]) + k.rp[i] * 9f) * u * 0.025f - t * u * 0.006f
        val g = appear * (0.5f + 0.5f * sin(t * (1.0f + 1.1f * k.rv[i]) + k.rp[i] * 13f))
        val r = u * (0.003f + 0.002f * k.rs[i])
        drawCircle(Color(0xFFF2E27A), radius = r * 5f, center = Offset(x, y), alpha = 0.08f * g)
        drawCircle(Color(0xFFF2E27A), radius = r * 2.2f, center = Offset(x, y), alpha = 0.22f * g)
        drawCircle(Color(0xFFFFF9DC), radius = r, center = Offset(x, y), alpha = 0.9f * g)
    }
    celGrass(k, 110, 30, t, 0.92f, 1.02f, 0.05f, 0.06f, lerp(Color(0xFF2E4030), Color(0xFF16201E), eve), lerp(Color(0xFF384A38), Color(0xFF1C2824), eve))
}

/** A window centred on (x, y) that warms with [lit]; [people] small silhouettes appear in its light. */
private fun DrawScope.celLitWindow(k: CelebrationKit, x: Float, y: Float, ww: Float, wh: Float, lit: Float, people: Int, t: Float) {
    celGlow(k.fireGlow, x, y, ww * 1.6f, wh * 1.3f, 0.55f * lit)
    drawRect(lerp(Color(0xFF2E2C44), Color(0xFFFFC870), lit), topLeft = Offset(x - ww * 0.5f, y - wh * 0.5f), size = Size(ww, wh))
    drawRect(Color(0xFFFFEBB8), topLeft = Offset(x - ww * 0.4f, y - wh * 0.42f), size = Size(ww * 0.8f, wh * 0.45f), alpha = 0.5f * lit)
    if (people > 0 && lit > 0.3f) {
        val sa = 0.5f * celSmooth((lit - 0.3f) / 0.7f)
        val sil = Color(0xFF8A4E2A)
        val bottom = y + wh * 0.5f
        for (q in 0 until people) {
            val px = x + (q - (people - 1) * 0.5f) * ww * 0.3f + sin(t * 0.7f + q * 2f) * ww * 0.02f
            val hs = if (people > 1 && q == people - 1) 0.62f else 1f
            drawArc(
                sil, startAngle = 180f, sweepAngle = 180f, useCenter = true,
                topLeft = Offset(px - ww * 0.15f * hs, bottom - wh * 0.22f * hs), size = Size(ww * 0.3f * hs, wh * 0.44f * hs),
                alpha = sa
            )
            drawCircle(sil, radius = ww * 0.085f * hs, center = Offset(px, bottom - wh * 0.32f * hs), alpha = sa)
        }
    }
    val cloth = Color(0xFFF4E6CC)
    drawRect(cloth, topLeft = Offset(x - ww * 0.5f, y - wh * 0.5f), size = Size(ww * 0.13f, wh), alpha = 0.55f)
    drawRect(cloth, topLeft = Offset(x + ww * 0.37f, y - wh * 0.5f), size = Size(ww * 0.13f, wh), alpha = 0.55f)
    val frame = Color(0xFF3A2A2A)
    drawLine(frame, Offset(x, y - wh * 0.5f), Offset(x, y + wh * 0.5f), strokeWidth = ww * 0.045f)
    drawLine(frame, Offset(x - ww * 0.5f, y - wh * 0.05f), Offset(x + ww * 0.5f, y - wh * 0.05f), strokeWidth = ww * 0.045f)
    drawRect(frame, topLeft = Offset(x - ww * 0.5f, y - wh * 0.5f), size = Size(ww, wh), style = Stroke(width = ww * 0.06f))
    drawRect(Color(0xFFCDBFB0), topLeft = Offset(x - ww * 0.6f, y + wh * 0.5f), size = Size(ww * 1.2f, ww * 0.07f), alpha = 0.8f)
}

// --- grateful: at a riverside ghat at dusk, lanterns lift one after another; little diyas float on the water ------
// Particles: lanterns 0..25, river diyas 30..36, stars 40..69, swells 70..81, motes 130..149.

private fun DrawScope.celRisingLanterns(t: Float, k: CelebrationKit) {
    val w = size.width
    val h = size.height
    val u = min(w, h)
    val d = celSmooth(t / 3.5f)
    celSky(k, 
        lerp(Color(0xFF2E335E), Color(0xFF3A3F72), d),
        lerp(Color(0xFF8C6088), Color(0xFFB9789A), d),
        lerp(Color(0xFFEFA275), Color(0xFFF6C38C), d),
        0.58f
    )
    for (j in 0 until 30) {
        val i = 40 + j
        val appear = celSmooth(celSeg(t, 0.5f + k.rv[i] * 2.5f, 1.2f + k.rv[i] * 2.5f))
        if (appear <= 0f) continue
        drawCircle(Color(0xFFF6F1E2), radius = u * (0.001f + 0.002f * k.rs[i]), center = Offset(w * k.rx[i], h * 0.4f * k.ry[i]), alpha = appear * (0.3f + 0.4f * k.rs[i]))
    }
    val waterY = h * 0.66f
    celGlow(k.warmGlow, w * 0.5f, waterY, w * 0.9f, h * 0.1f, 0.5f)
    // The far bank: low hills, trees and a small domed shrine with its lamp lit.
    val bank = lerp(Color(0xFF574A70), Color(0xFF4A3F66), d)
    celHill(k.path, waterY - h * 0.016f, h * 0.008f, 1.3f, bank)
    for (q in 0 until 5) {
        drawCircle(bank, radius = u * (0.03f + 0.012f * (q % 3)), center = Offset(w * (0.08f + 0.13f * q), waterY - h * 0.02f))
    }
    val sx = w * 0.74f
    val sb = waterY - h * 0.012f
    val sc = u * 0.07f
    for (q in 0 until 2) {
        val x = sx + q * sc * 1.5f
        val s = if (q == 0) sc else sc * 0.6f
        drawRect(bank, topLeft = Offset(x - s * 0.6f, sb - s * 0.85f), size = Size(s * 1.2f, s * 0.85f))
        drawArc(bank, startAngle = 180f, sweepAngle = 180f, useCenter = true, topLeft = Offset(x - s * 0.5f, sb - s * 1.35f), size = Size(s, s))
        drawLine(bank, Offset(x, sb - s * 1.3f), Offset(x, sb - s * 1.75f), strokeWidth = s * 0.06f)
        drawRect(Color(0xFFFFC870), topLeft = Offset(x - s * 0.12f, sb - s * 0.5f), size = Size(s * 0.24f, s * 0.5f), alpha = 0.5f + 0.4f * d)
    }
    celGlow(k.fireGlow, sx, sb - sc * 0.25f, sc * 1.2f, sc * 0.8f, 0.4f + 0.3f * d)
    celBand(k, waterY, h, lerp(Color(0xFF6A5480), Color(0xFFB7898F), d), lerp(Color(0xFF2E2B4E), Color(0xFF4E4870), d))
    for (j in 0 until 12) {
        val i = 70 + j
        val y = waterY + (h - waterY) * (0.05f + 0.9f * k.ry[i])
        val x = w * k.rx[i] + sin(t * 0.5f + k.rp[i] * CEL_TAU) * u * 0.02f
        val half = u * (0.04f + 0.1f * k.rs[i]) * (0.5f + (y - waterY) / (h - waterY))
        drawLine(Color(0xFFFFE2C0), Offset(x - half, y), Offset(x + half, y), strokeWidth = u * 0.0025f, cap = StrokeCap.Round, alpha = 0.2f)
    }
    // Ghat steps going down into the river, bottom left.
    for (q in 0 until 6) {
        val y0 = h * (0.79f + q * 0.034f)
        val right = w * (0.22f + q * 0.07f)
        drawRect(lerp(Color(0xFF8C7A80), Color(0xFFB59A8E), d), topLeft = Offset(0f, y0), size = Size(right, h * 0.008f))
        drawRect(lerp(Color(0xFF574C62), Color(0xFF6E5C68), d), topLeft = Offset(0f, y0 + h * 0.008f), size = Size(right, h * 0.026f))
    }
    // Little diyas drift on the current.
    for (j in 0 until 7) {
        val i = 30 + j
        val x = w * (celFrac(k.rx[i] + t * 0.012f * (0.5f + k.rv[i])) * 1.1f - 0.05f)
        val y = h * (0.7f + 0.09f * k.ry[i])
        val s = u * (0.018f + 0.016f * k.ry[i])
        celGlow(k.fireGlow, x, y + s * 0.5f, s * 1.6f, s * 0.5f, 0.45f)
        celDiya(k, x, y, s, t + j * 0.7f, 1f)
    }
    // Lanterns, far to near: the near ones larger, softer and brighter-haloed; reflections on the water.
    for (jj in 0 until CEL_N) {
        val i = k.byDepth[jj]
        if (i >= 26) continue
        val life = t - (0.15f + 2.4f * k.rv[i])
        if (life <= 0f) continue
        val depth = k.ry[i]
        val y = celMix(h * 0.7f, h * 0.95f, depth) - life * h * (0.065f + 0.05f * depth) * (0.8f + 0.4f * k.rs[i])
        val x = w * (0.06f + 0.88f * k.rx[i]) + sin(t * 0.5f + k.rp[i] * CEL_TAU) * u * 0.025f + life * u * 0.008f
        val s = u * celMix(0.018f, 0.05f, depth) * (1f - 0.3f * celClamp(life / 6f))
        val alpha = celSmooth(life / 0.6f) * celSmooth((y / h - 0.04f) / 0.2f)
        val flicker = 0.88f + 0.12f * sin(t * 3f + k.rp[i] * 17f)
        val ry2 = 2f * waterY - y
        if (ry2 > waterY && ry2 < h) {
            celGlow(k.fireGlow, x, ry2, s * 1.4f, s * 2.6f, 0.22f * alpha * (1f - (ry2 - waterY) / (h - waterY)))
        }
        if (depth > 0.75f) celGlow(k.warmGlow, x, y, s * 4.5f, s * 4.5f, 0.25f * alpha)
        celLantern(k, x, y, s, flicker, alpha * (if (depth > 0.75f) 0.88f else 1f))
    }
    celMotes(k, 130, 20, t, Color(0xFFFFE2B0), 0.6f, 0.03f, 0.3f, 0.95f)
}

// --- proud: a sunburst rises behind a great golden tree on a hill, and its leaves lift and fall like confetti -----
// Particles: leaves 0..69, crown 70..109, far birds 110..113, grass 114..143, motes 144..149.

private fun DrawScope.celGoldLeaves(t: Float, k: CelebrationKit) {
    val w = size.width
    val h = size.height
    val u = min(w, h)
    val dawn = celSmooth(t / 2.6f)
    celSky(k, 
        lerp(Color(0xFF6F8CC0), Color(0xFF8DB8E0), dawn),
        lerp(Color(0xFFF0C99E), Color(0xFFF8E2B8), dawn),
        lerp(Color(0xFFF7D49A), Color(0xFFFFEFC8), dawn),
        0.6f
    )
    val sx = w * 0.44f
    val sy = h * celMix(0.74f, 0.6f, celEaseOut(celSeg(t, 0f, 3.2f)))
    val turn = t * 2.2f
    celRays(k, k.path, sx, sy, h * 0.75f, 180f + turn, 360f + turn, 16, 2.2f, Color(0xFFFFF0C4), 0.06f + 0.22f * dawn)
    celRays(k, k.path2, sx, sy, h * 0.5f, 191f - turn * 0.6f, 371f - turn * 0.6f, 16, 1.2f, Color(0xFFFFE7A8), 0.16f * dawn)
    celGlow(k.warmGlow, sx, sy, w * 0.85f, w * 0.85f, 0.55f + 0.3f * dawn)
    drawCircle(Color(0xFFFFF1CC), radius = u * 0.07f, center = Offset(sx, sy))
    celFarBirds(k, 110, 4, t, 0.1f, 0.08f, Color(0xFF6B5E58), 0.5f, 0.04f, 1f)
    celHill(k.path, h * 0.72f, h * 0.016f, 0.7f, lerp(Color(0xFFB59C7C), Color(0xFFC8B27E), dawn))
    val p = k.path
    p.reset()
    p.moveTo(0f, h)
    p.lineTo(0f, h * 0.86f)
    p.cubicTo(w * 0.2f, h * 0.79f, w * 0.35f, h * 0.765f, w * 0.5f, h * 0.765f)
    p.cubicTo(w * 0.65f, h * 0.765f, w * 0.8f, h * 0.8f, w, h * 0.84f)
    p.lineTo(w, h)
    p.close()
    drawPath(p, lerp(Color(0xFF8E8A4A), Color(0xFFA8A052), dawn))
    // The tree: trunk and boughs, then the golden crown filling in.
    val bark = lerp(Color(0xFF4A3628), Color(0xFF5E4430), dawn)
    val tx = w * 0.5f
    val ty = h * 0.77f
    p.reset()
    p.moveTo(tx - u * 0.035f, ty)
    p.cubicTo(tx - u * 0.015f, ty - h * 0.04f, tx - u * 0.02f, ty - h * 0.08f, tx - u * 0.012f, ty - h * 0.11f)
    p.lineTo(tx + u * 0.014f, ty - h * 0.11f)
    p.cubicTo(tx + u * 0.02f, ty - h * 0.08f, tx + u * 0.018f, ty - h * 0.04f, tx + u * 0.04f, ty)
    p.close()
    drawPath(p, bark)
    drawLine(bark, Offset(tx, ty - h * 0.1f), Offset(tx - w * 0.16f, ty - h * 0.17f), strokeWidth = u * 0.014f, cap = StrokeCap.Round)
    drawLine(bark, Offset(tx, ty - h * 0.1f), Offset(tx + w * 0.17f, ty - h * 0.16f), strokeWidth = u * 0.014f, cap = StrokeCap.Round)
    drawLine(bark, Offset(tx, ty - h * 0.105f), Offset(tx + w * 0.02f, ty - h * 0.19f), strokeWidth = u * 0.012f, cap = StrokeCap.Round)
    val ccx = tx
    val ccy = h * 0.6f
    val crx = w * 0.26f
    val cry = h * 0.065f
    for (j in 0 until 40) {
        val i = 70 + j
        val g = celEaseOut(celSeg(t, 0.2f + k.rv[i] * 1.4f, 0.9f + k.rv[i] * 1.4f))
        if (g <= 0f) continue
        val a = k.rp[i] * CEL_TAU
        val rr = sqrt(k.rs[i])
        val c = if (k.rc[i] < 0.35f) Color(0xFFE2B347) else if (k.rc[i] < 0.7f) Color(0xFFD4952E) else Color(0xFFF2D27A)
        drawCircle(
            c, radius = u * (0.03f + 0.025f * k.rv[i]) * g,
            center = Offset(ccx + cos(a) * rr * crx, ccy + sin(a) * rr * cry + sin(t * 0.8f + a) * u * 0.002f),
            alpha = 0.92f
        )
    }
    celGlow(k.warmGlow, ccx - crx * 0.3f, ccy - cry * 0.6f, crx * 0.8f, cry * 1.2f, 0.35f * dawn)
    // Leaves lift from the crown on a warm gust, then flutter down: near ones bigger and soft, far ones small and crisp.
    for (jj in 0 until CEL_N) {
        val i = k.byDepth[jj]
        if (i >= 70) continue
        val life = t - (1.0f + 1.8f * k.rv[i])
        if (life <= 0f) continue
        val dd = k.rs[i] * k.rs[i]
        val ph = k.rp[i] * CEL_TAU
        val dir = if (k.rx[i] < 0.5f) -1f else 1f
        val lift = celEaseOut(life / 1.3f)
        val x = ccx + (k.rx[i] - 0.5f) * crx * 1.6f + dir * u * (0.12f + 0.35f * k.rc[i]) * lift * (0.6f + 0.8f * dd) +
            sin(t * 1.6f + ph) * u * 0.04f + life * u * 0.015f
        val y = ccy + (k.ry[i] - 0.5f) * cry * 1.6f - u * (0.12f + 0.22f * k.rs[i]) * lift + life * h * 0.045f * (0.6f + 0.8f * dd)
        val len = u * (0.016f + 0.04f * dd)
        val flip = 0.3f + 0.7f * abs(sin(t * 2.3f + ph))
        val c = if (k.rc[i] < 0.3f) Color(0xFFE2B347) else if (k.rc[i] < 0.6f) Color(0xFFF2D27A) else if (k.rc[i] < 0.85f) Color(0xFFC98A2E) else Color(0xFFB5652A)
        val deg = t * (110f + 90f * k.rv[i]) + ph * 57f
        val appear = celSmooth(life / 0.4f)
        if (dd > 0.5f) celLeaf(k, x, y, deg, len * 1.25f, len * 0.6f * flip, c, appear * 0.2f)
        celLeaf(k, x, y, deg, len, len * 0.48f * flip, c, appear * (if (dd > 0.5f) 0.72f else 0.95f))
    }
    celGrass(k, 114, 30, t, 0.9f, 1.02f, 0.05f, 0.1f, Color(0xFF8C8A3E), Color(0xFFA59A48))
    celMotes(k, 144, 6, t, Color(0xFFFFE6A8), 0.7f, 0.03f, 0.3f, 0.95f)
}

// --- hopeful: dawn over the fields; a skein of birds flies toward the sun while a seed opens and a sprout rises ----
// Particles: high birds 0..7, grass 20..49, field flowers 60..79, fading stars 80..99, motes 100..129.

private fun DrawScope.celDawnSeed(t: Float, k: CelebrationKit) {
    val w = size.width
    val h = size.height
    val u = min(w, h)
    val dawn = celSmooth(t / 3.2f)
    celSky(k, 
        lerp(Color(0xFF4B5C8E), Color(0xFF86AEDA), dawn),
        lerp(Color(0xFFC99AA6), Color(0xFFF4D5B6), dawn),
        lerp(Color(0xFFF4B88A), Color(0xFFFCE6BF), dawn),
        0.62f
    )
    for (j in 0 until 20) {
        val i = 80 + j
        val a = (1f - celSmooth(celSeg(t, 0.3f + k.rv[i] * 1.4f, 1.2f + k.rv[i] * 1.4f))) * (0.4f + 0.5f * k.rs[i])
        if (a <= 0.01f) continue
        drawCircle(Color(0xFFF4F1E4), radius = u * (0.0012f + 0.002f * k.rs[i]), center = Offset(w * k.rx[i], h * 0.4f * k.ry[i]), alpha = a)
    }
    val sunX = w * 0.28f
    val sunY = h * celMix(0.72f, 0.6f, celEaseOut(celSeg(t, 0f, 4.2f)))
    celGlow(k.warmGlow, sunX, sunY, w * 0.9f, w * 0.7f, 0.4f + 0.45f * dawn)
    celRays(k, k.path, sunX, sunY, h * 0.55f, 200f, 340f, 9, 2.4f, Color(0xFFFFF0C8), 0.18f * dawn)
    drawCircle(Color(0xFFFFEFC6), radius = u * 0.065f, center = Offset(sunX, sunY))
    celFarBirds(k, 0, 8, t, 0.08f, 0.1f, Color(0xFF5E5450), 0.5f, 0.045f, 0.9f)
    // A skein of birds flies in toward the rising sun.
    val fly = celSeg(t, 0.6f, 5.8f)
    if (fly > 0f && fly < 1f) {
        val lx = celMix(w * 1.15f, -w * 0.3f, fly)
        val ly = h * 0.5f - fly * h * 0.04f
        for (q in 0 until 7) {
            val rank = CEL_SKEIN_RANK[q]
            val side = if (q % 2 == 0) 1f else -1f
            val x = lx + rank * u * 0.07f
            val y = ly + rank * u * 0.04f * side + sin(t * 1.3f + q) * u * 0.004f
            celBird(k.path, x, y, u * 0.03f, sin(t * 7f + q * 0.9f), Color(0xFF4E4446), 0.85f)
        }
    }
    celHill(k.path, h * 0.68f, h * 0.014f, 0.9f, lerp(Color(0xFF8C86A0), Color(0xFFA8B79A), dawn))
    celGlow(k.mistGlow, w * 0.5f, h * 0.7f, w * 0.8f, h * 0.03f, 0.5f * (1f - 0.5f * dawn))
    celHill(k.path, h * 0.73f, h * 0.014f, 2.7f, lerp(Color(0xFF6E7C70), Color(0xFF8DB06E), dawn))
    // Ploughed rows running away to the hills.
    celBand(k, h * 0.785f, h, lerp(Color(0xFF6E6A58), Color(0xFFA2A86A), dawn), lerp(Color(0xFF4E4A3C), Color(0xFF6E7A48), dawn))
    for (q in 0 until 9) {
        val off = (q - 4f)
        drawLine(
            Color(0xFF3E3A2C), Offset(w * 0.5f + off * w * 0.06f, h * 0.79f), Offset(w * 0.5f + off * w * 0.32f, h * 1.01f),
            strokeWidth = u * 0.006f, alpha = 0.22f
        )
    }
    for (j in 0 until 20) {
        val i = 60 + j
        val grow = celEaseOut(celSeg(t, 0.5f + k.rv[i] * 2f, 1.4f + k.rv[i] * 2f))
        celWildflower(w * k.rx[i], h * (0.8f + 0.19f * k.ry[i]), u * (0.006f + 0.012f * k.ry[i]) * grow, k.rc[i], k.rp[i] * 6f)
    }
    // The seed: it glows, splits, and a sprout rises, opens its seed leaves, then true leaves, then a first flower.
    val gx = w * 0.5f
    val gy = h * 0.875f
    drawOval(Color(0xFF5A3E2A), topLeft = Offset(gx - u * 0.16f, gy - u * 0.03f), size = Size(u * 0.32f, u * 0.07f))
    drawOval(Color(0xFF7A5638), topLeft = Offset(gx - u * 0.12f, gy - u * 0.026f), size = Size(u * 0.24f, u * 0.03f), alpha = 0.7f)
    val grow = celEaseOut(celSeg(t, 0.9f, 2.6f))
    val stemH = u * 0.3f * grow
    celGlow(k.warmGlow, gx, gy - u * 0.01f - stemH * 0.5f, u * 0.1f + stemH * 0.6f, u * 0.1f + stemH * 0.6f, 0.5f * celSmooth(t / 0.6f))
    val crack = celSmooth(celSeg(t, 0.6f, 1.1f))
    val seed = Color(0xFFB07A3E)
    withTransform({
        rotate(-crack * 35f, Offset(gx, gy - u * 0.004f))
    }) {
        drawArc(seed, startAngle = 90f, sweepAngle = 180f, useCenter = true, topLeft = Offset(gx - u * 0.02f, gy - u * 0.03f), size = Size(u * 0.04f, u * 0.028f))
    }
    withTransform({
        rotate(crack * 35f, Offset(gx, gy - u * 0.004f))
    }) {
        drawArc(seed, startAngle = -90f, sweepAngle = 180f, useCenter = true, topLeft = Offset(gx - u * 0.02f, gy - u * 0.03f), size = Size(u * 0.04f, u * 0.028f))
    }
    if (grow > 0f) {
        val tipX = gx + sin(t * 1.2f) * u * 0.008f * grow
        val tipY = gy - u * 0.015f - stemH
        val p = k.path2
        p.reset()
        p.moveTo(gx, gy - u * 0.01f)
        p.cubicTo(gx - u * 0.02f * grow, gy - stemH * 0.35f, tipX + u * 0.02f * grow, gy - stemH * 0.7f, tipX, tipY)
        drawPath(p, Color(0xFF6E9A4A), style = Stroke(width = u * 0.009f, cap = StrokeCap.Round))
        val tl = celEaseOut(celSeg(t, 2.2f, 3.4f))
        val mx = celMix(gx, tipX, 0.55f)
        val my = gy - u * 0.015f - stemH * 0.55f
        celLeaf(k, mx, my, 62f + sin(t * 1.3f) * 5f, u * 0.11f * tl, u * 0.05f * tl, Color(0xFF6F9A4E), 1f)
        celLeaf(k, mx, my, -64f + sin(t * 1.2f + 1f) * 5f, u * 0.1f * tl, u * 0.048f * tl, Color(0xFF7FA85A), 1f)
        val cot = celEaseOut(celSeg(t, 1.6f, 2.6f))
        celLeaf(k, tipX, tipY + u * 0.004f, celMix(12f, 72f, cot), u * 0.07f * grow, u * 0.036f * grow, Color(0xFF8DB860), 1f)
        celLeaf(k, tipX, tipY + u * 0.004f, -celMix(12f, 72f, cot), u * 0.07f * grow, u * 0.036f * grow, Color(0xFF8DB860), 1f)
        val fl = celSpring(celSeg(t, 3.0f, 4.3f))
        if (fl > 0f) {
            celGlow(k.warmGlow, tipX, tipY - u * 0.022f, u * 0.1f, u * 0.1f, 0.5f * fl)
            celBlossom(tipX, tipY - u * 0.022f, u * 0.05f * fl, t * 0.2f, Color(0xFFF8E7A0), Color(0xFFE5A23A), 1f)
        }
    }
    celGrass(k, 20, 30, t, 0.93f, 1.02f, 0.06f, 0.08f, Color(0xFF6E8A48), Color(0xFF7E9A52))
    celMotes(k, 100, 30, t, Color(0xFFFFF1C9), 0.65f * dawn, 0.03f, 0.35f, 0.95f)
}
