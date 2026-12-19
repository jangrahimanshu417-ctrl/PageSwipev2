package com.pageswipe.app

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import android.view.Window
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

// ---------------------------------------------------------------------------
// v3.2 Leafwhirl opening, "Lamp-lit aisle": on a cold start only, a quiet library aisle at dusk fades up
// from the window's dusk colour, the brass lamp at the far end warms, the view drifts slowly down the
// aisle through warm dust motes, then dissolves into one glowing green book slid out toward you, with
// "Leafwhirl" and "BOOKS THAT KNOW YOU" above it. About 3.8 s, then a soft fade into the app, which has
// composed and loaded underneath. A tap (or Back) skips it with a quick fade. Calm motion: plain
// cross-fades, no camera, no motes, about 1.8 s.
//
// Smoothness: the three paintings are decoded off the main thread at screen size and sent to the GPU
// before the clock starts; the clock starts only after the app's first frames underneath have landed.
// One Animatable clock drives everything, read only in the draw phase (drawWithCache / graphicsLayer);
// brushes and rectangles are built once per size, the motes are precomputed arrays.
// ---------------------------------------------------------------------------

/** Process-wide opening state: the opening plays once per process (a real cold start). */
object LeafwhirlOpening {
    /**
     * v3.2: the deep dusk of the aisle painting's upper wall. The same colour as the window background and
     * the API 31+ splash background (res/values/leafwhirl_colors.xml, leafwhirl_dusk), so a cold start never flashes.
     */
    val Dusk = Color(0xFF161A27)

    /** The v3.1 parchment ground (kept for compatibility; the opening no longer uses it). */
    val Parchment = Color(0xFFEFE3C8)

    private var coldStartClaimed = false
    private var claimedAtMs = 0L

    /** Start-up work never waits longer than this after the cold start was claimed, however often it restarts. */
    private const val MAX_TOTAL_WAIT_MS = 9_000L

    /**
     * v3.4: the window's resting bar-icon appearance (set by MainActivity before the first frame, while it already
     * shows light icons over the opening), restored when the opening leaves. Null: use what was there.
     */
    var restingLightStatusBars: Boolean? = null
    var restingLightNavigationBars: Boolean? = null

    /** True while the opening covers the app; other moments (dialogs, little surprises, start-up work) can wait for it. */
    var isPlaying by mutableStateOf(false)
        private set

    /** Returns true exactly once per process, for the first fresh activity start. */
    fun claimColdStart(): Boolean {
        if (coldStartClaimed) return false
        coldStartClaimed = true
        claimedAtMs = SystemClock.uptimeMillis()
        isPlaying = true
        return true
    }

    internal fun markFinished() {
        isPlaying = false
    }

    /**
     * Suspends until the opening has finished (returns at once when none is playing), so start-up work on
     * the main thread never competes with it. Gives up after [maxWaitMs] in any case, and never waits past
     * [MAX_TOTAL_WAIT_MS] after the cold start (an effect that keeps restarting can't be postponed forever).
     */
    suspend fun awaitFinished(maxWaitMs: Long = 8_000L) {
        if (!isPlaying) return
        val left = minOf(maxWaitMs, claimedAtMs + MAX_TOTAL_WAIT_MS - SystemClock.uptimeMillis())
        if (left <= 0L) return
        withTimeoutOrNull(left) {
            snapshotFlow { isPlaying }.first { playing -> !playing }
        }
    }
}

private const val OPENING_DESCRIPTION = "Leafwhirl. Books that know you."

private val WordmarkPale = Color(0xFFEFDDB0)
private val WordmarkGold = Color(0xFFD3A95C)
private val TaglineGold = Color(0xE6DABF89)
private val RuleGold = Color(0xFFC9A35A)

private const val PI_F = 3.1415927f
private const val TWO_PI_F = 6.2831855f

/** Where the brass lamp and the book sit, as fractions of the 2:3 paintings. */
private const val LAMP_X = 0.489f
private const val LAMP_Y = 0.476f
private const val BOOK_X = 0.495f
private const val BOOK_Y = 0.62f

/**
 * Vertical anchor of the cover-crop (0 = top, 1 = bottom). Anchored on the lamp / the book, so on a wide
 * screen (unfolded, landscape) each stays at the same relative height as in the painting.
 */
private const val AISLE_FOCUS_Y = LAMP_Y
private const val BOOK_FOCUS_Y = BOOK_Y

/** Camera: the push down the aisle and the book shot's gentle settle. */
private const val AISLE_PUSH = 0.10f
private const val AISLE_CAMERA_END = 2300f
private const val BOOK_SETTLE = 0.08f

/**
 * v3.4 landscape / wide windows: the 2:3 paintings are not cover-cropped to a thin slice. The painting stands in
 * the centre at full height (only [FRAMED_VISIBLE_H] of it shown, so it still fills top to bottom), its left and
 * right edges feathered into a soft, darkened, enlarged copy of itself that fills the rest of the screen.
 */
private const val FRAMED_MIN_ASPECT = 1.0f
private const val FRAMED_VISIBLE_H = 0.86f
private const val FRAMED_FEATHER = 0.16f
private const val FRAMED_BACKDROP_ALPHA = 0.36f

/** The title sits in the calm upper part of the book shot. */
private const val TITLE_BAND = 0.36f
private const val TITLE_BAND_SHORT = 0.44f
private const val WORD_RISE_DP = 8f

/** A tap / Back: quick fade. A missing painting (never expected): the same quick fade. */
private const val SKIP_FADE_MS = 300
private const val ART_WAIT_MS = 2_500L

/** All times in ms of one opening; the clock runs linearly, every element eases on its own. */
private class OpeningTimeline(
    val dimInEnd: Float,
    val litStart: Float,
    val litEnd: Float,
    val bookStart: Float,
    val bookEnd: Float,
    val wordStart: Float,
    val wordEnd: Float,
    val tagStart: Float,
    val tagEnd: Float,
    val holdEnd: Float,
    val end: Float,
    val moving: Boolean
)

private val FullTimeline = OpeningTimeline(
    dimInEnd = 700f,
    litStart = 500f,
    litEnd = 1500f,
    bookStart = 1500f,
    bookEnd = 2300f,
    wordStart = 2100f,
    wordEnd = 2800f,
    tagStart = 2400f,
    tagEnd = 3000f,
    holdEnd = 3300f,
    end = 3800f,
    moving = true
)

private val CalmTimeline = OpeningTimeline(
    dimInEnd = 400f,
    litStart = 300f,
    litEnd = 750f,
    bookStart = 750f,
    bookEnd = 1150f,
    wordStart = 900f,
    wordEnd = 1300f,
    tagStart = 1000f,
    tagEnd = 1400f,
    holdEnd = 1500f,
    end = 1800f,
    moving = false
)

private fun span(t: Float, start: Float, end: Float): Float = ((t - start) / (end - start)).coerceIn(0f, 1f)

/** Gentle ease-in-out (sine): no hard starts or stops. */
private fun easeSine(x: Float): Float = 0.5f - 0.5f * cos(PI_F * x.coerceIn(0f, 1f))

/**
 * The cold-start opening overlay. Draw it above the app's content; it calls [onFinished] once,
 * after its own fade-out (or a skip).
 */
@Composable
fun LeafwhirlOpeningOverlay(calmMotion: Boolean, onFinished: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val calm = remember { calmMotion }
    val timeline = if (calm) CalmTimeline else FullTimeline
    val clock = remember { Animatable(0f) }
    val exit = remember { Animatable(0f) }
    var art by remember { mutableStateOf<OpeningArt?>(null) }
    var artFailed by remember { mutableStateOf(false) }
    var skip by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    val latestFinished = rememberUpdatedState(onFinished)

    // Decode the paintings off the main thread; until they are ready only the dusk colour shows (the same
    // colour as the window background, so nothing seems to happen).
    LaunchedEffect(Unit) {
        val res = context.resources
        val loading = async(Dispatchers.IO) { loadOpeningArt(res) }
        val loaded = withTimeoutOrNull(ART_WAIT_MS) { loading.await() }
        if (loaded != null) {
            art = loaded
        } else {
            // Too slow (or a painting is missing): don't keep decoding paintings nobody will see.
            loading.cancel()
            artFailed = true
        }
    }

    val ready = art != null
    LaunchedEffect(ready, artFailed, skip) {
        if (skip || artFailed) {
            exit.animateTo(1f, tween(durationMillis = SKIP_FADE_MS, easing = FastOutSlowInEasing))
        } else if (!ready) {
            return@LaunchedEffect
        } else {
            // Let the app's first frames underneath land before the clock starts.
            withFrameNanos { }
            withFrameNanos { }
            clock.animateTo(timeline.end, tween(durationMillis = timeline.end.toInt(), easing = LinearEasing))
        }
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

    // Light system-bar icons over the dark aisle; the app's own choice comes back afterwards.
    val view = LocalView.current
    DisposableEffect(view) {
        val window = view.context.findOpeningWindow()
        val controller = if (window != null) WindowCompat.getInsetsController(window, view) else null
        val lightStatus = controller?.isAppearanceLightStatusBars ?: false
        val lightNav = controller?.isAppearanceLightNavigationBars ?: false
        controller?.isAppearanceLightStatusBars = false
        controller?.isAppearanceLightNavigationBars = false
        onDispose {
            controller?.isAppearanceLightStatusBars = LeafwhirlOpening.restingLightStatusBars ?: lightStatus
            controller?.isAppearanceLightNavigationBars = LeafwhirlOpening.restingLightNavigationBars ?: lightNav
        }
    }

    BackHandler(enabled = !skip && !done) { skip = true }

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                val out = 1f - easeSine(span(clock.value, timeline.holdEnd, timeline.end))
                alpha = (out * (1f - exit.value)).coerceIn(0f, 1f)
                // One layer for the whole opening: the final fade needs no new buffer mid-animation.
                compositingStrategy = CompositingStrategy.Offscreen
            }
            .pointerInput(Unit) {
                detectTapGestures(onPress = { skip = true })
            }
            .clearAndSetSemantics { contentDescription = OPENING_DESCRIPTION }
            .background(LeafwhirlOpening.Dusk)
    ) {
        val loaded = art
        if (loaded != null) {
            OpeningScene(art = loaded, clock = clock, timeline = timeline)
            OpeningTitle(
                clock = clock,
                timeline = timeline,
                band = if (LocalScreenShape.current.height == HeightClass.COMPACT) TITLE_BAND_SHORT else TITLE_BAND,
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }
    }
}

private fun Context.findOpeningWindow(): Window? {
    var c: Context? = this
    while (c != null) {
        if (c is Activity) return c.window
        c = (c as? ContextWrapper)?.baseContext
    }
    return null
}

// ---------------------------------------------------------------------------
// The scene: aisle (dim → lit) with the lamp's bloom and dust motes, then the book shot with its glow.
// ---------------------------------------------------------------------------

private class OpeningArt(
    val dim: ImageBitmap,
    val lit: ImageBitmap,
    val book: ImageBitmap,
    val mote: ImageBitmap
)

/**
 * A painting cover-cropped to the screen (fixed for one size); maps painting fractions to screen pixels.
 * [framed]: fitted to the height instead (see FRAMED_*), centred, when that is narrower than the screen.
 */
private class CoverRect(imageW: Int, imageH: Int, w: Float, h: Float, focusY: Float, framed: Boolean = false) {
    val drawnW: Float
    val drawnH: Float
    val left: Float
    val top: Float
    val dstOffset: IntOffset
    val dstSize: IntSize

    init {
        val iw = imageW.coerceAtLeast(1).toFloat()
        val ih = imageH.coerceAtLeast(1).toFloat()
        val cover = maxOf(w / iw, h / ih)
        val fit = h / (ih * FRAMED_VISIBLE_H)
        val k = if (framed && iw * fit < w) fit else cover
        drawnW = iw * k
        drawnH = ih * k
        left = (w - drawnW) * 0.5f
        top = (h - drawnH) * focusY
        dstOffset = IntOffset(left.roundToInt(), top.roundToInt())
        dstSize = IntSize(ceil(drawnW).toInt() + 1, ceil(drawnH).toInt() + 1)
    }

    fun x(fx: Float): Float = left + fx * drawnW
    fun y(fy: Float): Float = top + fy * drawnH
}

@Composable
private fun OpeningScene(art: OpeningArt, clock: Animatable<Float, AnimationVector1D>, timeline: OpeningTimeline) {
    val aisleMotes = remember {
        OpeningMotes.create(
            count = 12, seed = 1729,
            xMin = 0.36f, xMax = 0.64f, yMin = 0.34f, yMax = 0.80f,
            riseMin = 0.04f, riseMax = 0.10f, periodMin = 5f, periodMax = 9f,
            sizeMin = 5f, sizeMax = 11f
        )
    }
    val bookMotes = remember {
        OpeningMotes.create(
            count = 10, seed = 2718,
            xMin = 0.30f, xMax = 0.74f, yMin = 0.48f, yMax = 0.80f,
            riseMin = 0.10f, riseMax = 0.22f, periodMin = 3.2f, periodMax = 5.5f,
            sizeMin = 4f, sizeMax = 9f
        )
    }
    Spacer(
        modifier = Modifier
            .fillMaxSize()
            .drawWithCache {
                val w = size.width
                val h = size.height
                // A collapsed window: only the dusk ground (gradients need a real radius).
                if (w < 2f || h < 2f) return@drawWithCache this.onDrawBehind { drawRect(LeafwhirlOpening.Dusk) }
                val framed = w > h * FRAMED_MIN_ASPECT
                val aisle = CoverRect(art.dim.width, art.dim.height, w, h, AISLE_FOCUS_Y, framed)
                val shot = CoverRect(art.book.width, art.book.height, w, h, BOOK_FOCUS_Y, framed)
                // Framed only when the fitted painting really is narrower than the window.
                val inFrame = framed && aisle.drawnW < w - 1f
                val aisleBack = if (inFrame) CoverRect(art.dim.width, art.dim.height, w, h, AISLE_FOCUS_Y) else null
                val shotBack = if (inFrame) CoverRect(art.book.width, art.book.height, w, h, BOOK_FOCUS_Y) else null
                val frameMask = if (inFrame) {
                    Brush.horizontalGradient(
                        0f to Color.Transparent,
                        FRAMED_FEATHER to Color.Black,
                        1f - FRAMED_FEATHER to Color.Black,
                        1f to Color.Transparent,
                        startX = aisle.left,
                        endX = aisle.left + aisle.drawnW
                    )
                } else {
                    null
                }
                val frameBounds = Rect(0f, 0f, w, h)
                val layerPaint = Paint()
                val lampCenter = Offset(aisle.x(LAMP_X), aisle.y(LAMP_Y))
                val bookCenter = Offset(shot.x(BOOK_X), shot.y(BOOK_Y))
                val pxPerDp = 1.dp.toPx()

                // The aisle drifts a little toward the lamp, never far enough to uncover an edge.
                val lampY = lampCenter.y.coerceIn(0f, h)
                val driftRoom = 0.3f * AISLE_PUSH * min(lampY, h - lampY)
                val aisleDrift = ((h * 0.46f - lampY) * 0.25f).coerceIn(-driftRoom, driftRoom)
                // The book shot rises a touch as it settles (within the margin its extra scale gives).
                val bookDrift = min(14.dp.toPx(), 0.3f * BOOK_SETTLE * min(bookCenter.y, h - bookCenter.y).coerceAtLeast(0f))

                val bloomRadius = if (inFrame) aisle.drawnW * 0.56f else w * 0.48f
                val bloom = Brush.radialGradient(
                    colors = listOf(Color(0x60FFDCA4), Color(0x2AF2B865), Color(0x00F2B865)),
                    center = lampCenter,
                    radius = bloomRadius
                )
                val glowRadius = shot.drawnW * 0.42f
                val bookGlow = Brush.radialGradient(
                    colors = listOf(Color(0x48FFD58C), Color(0x1EE9A94E), Color(0x00E9A94E)),
                    center = bookCenter,
                    radius = glowRadius
                )
                val titleScrim = Brush.verticalGradient(
                    0f to Color(0x9E121522),
                    0.26f to Color(0x5C121522),
                    0.5f to Color(0x00121522),
                    startY = 0f,
                    endY = h
                )
                val vignette = Brush.radialGradient(
                    0f to Color(0x000B0D16),
                    0.62f to Color(0x000B0D16),
                    1f to Color(0x8C0B0D16),
                    center = Offset(w * 0.5f, h * 0.48f),
                    radius = sqrt(w * w + h * h) * 0.6f
                )
                val prime = IntSize(1, 1)

                this.onDrawBehind {
                    val t = clock.value
                    val sec = t / 1000f
                    val moving = timeline.moving
                    val fadeIn = easeSine(span(t, 0f, timeline.dimInEnd))
                    val lit = easeSine(span(t, timeline.litStart, timeline.litEnd))
                    val bookA = easeSine(span(t, timeline.bookStart, timeline.bookEnd))

                    // Keep the three paintings' textures on the GPU, hidden under the dusk ground, so the
                    // first frame of each cross-fade never waits for an upload.
                    drawImage(art.dim, dstOffset = IntOffset.Zero, dstSize = prime)
                    drawImage(art.lit, dstOffset = IntOffset.Zero, dstSize = prime)
                    drawImage(art.book, dstOffset = IntOffset.Zero, dstSize = prime)
                    drawImage(art.mote, dstOffset = IntOffset.Zero, dstSize = prime)
                    drawRect(LeafwhirlOpening.Dusk)

                    // Wide window: the soft, dim, enlarged copy behind the framed painting, following its cross-fades.
                    if (aisleBack != null && shotBack != null && frameMask != null) {
                        if (bookA < 1f && fadeIn > 0f) {
                            if (lit < 1f) {
                                drawImage(art.dim, dstOffset = aisleBack.dstOffset, dstSize = aisleBack.dstSize, alpha = fadeIn * FRAMED_BACKDROP_ALPHA)
                            }
                            if (lit > 0f) {
                                drawImage(art.lit, dstOffset = aisleBack.dstOffset, dstSize = aisleBack.dstSize, alpha = fadeIn * lit * FRAMED_BACKDROP_ALPHA)
                            }
                        }
                        if (bookA > 0f) {
                            drawImage(art.book, dstOffset = shotBack.dstOffset, dstSize = shotBack.dstSize, alpha = bookA * FRAMED_BACKDROP_ALPHA)
                        }
                        drawIntoCanvas { c -> c.saveLayer(frameBounds, layerPaint) }
                    }

                    if (bookA < 1f && fadeIn > 0f) {
                        val camE = if (moving) easeSine(span(t, 0f, AISLE_CAMERA_END)) else 0f
                        val s = 1f + AISLE_PUSH * camE
                        withTransform({
                            translate(left = 0f, top = aisleDrift * camE)
                            scale(scaleX = s, scaleY = s, pivot = lampCenter)
                        }) {
                            if (lit < 1f) {
                                drawImage(art.dim, dstOffset = aisle.dstOffset, dstSize = aisle.dstSize, alpha = fadeIn)
                            }
                            if (lit > 0f) {
                                drawImage(art.lit, dstOffset = aisle.dstOffset, dstSize = aisle.dstSize, alpha = fadeIn * lit)
                                val breathe = if (moving) 0.9f + 0.1f * sin(sec * 2.2f - 1.2f) else 1f
                                val grow = 0.72f + 0.28f * lit
                                withTransform({ scale(scaleX = grow, scaleY = grow, pivot = lampCenter) }) {
                                    drawCircle(
                                        brush = bloom,
                                        radius = bloomRadius,
                                        center = lampCenter,
                                        alpha = (fadeIn * lit * breathe).coerceIn(0f, 1f),
                                        blendMode = BlendMode.Screen
                                    )
                                }
                                if (moving) {
                                    drawOpeningMotes(aisleMotes, art.mote, sec, aisle, pxPerDp, fadeIn * lit)
                                }
                            }
                        }
                    }

                    if (bookA > 0f) {
                        val settle = if (moving) 1f - FastOutSlowInEasing.transform(span(t, timeline.bookStart, timeline.holdEnd)) else 0f
                        val bs = 1f + BOOK_SETTLE * settle
                        withTransform({
                            translate(left = 0f, top = bookDrift * settle)
                            scale(scaleX = bs, scaleY = bs, pivot = bookCenter)
                        }) {
                            drawImage(art.book, dstOffset = shot.dstOffset, dstSize = shot.dstSize, alpha = bookA)
                            // A warm pulse around the book as it arrives, then a slow breath.
                            val bump = if (moving) sin(PI_F * span(t, timeline.bookStart + 150f, timeline.bookStart + 1650f)) else 0f
                            val breath = if (moving) 0.06f * sin(sec * 1.9f) else 0f
                            val glowA = (0.58f + 0.42f * bump + breath) * bookA
                            val glowScale = 0.9f + 0.12f * bump
                            withTransform({ scale(scaleX = glowScale, scaleY = glowScale, pivot = bookCenter) }) {
                                drawCircle(
                                    brush = bookGlow,
                                    radius = glowRadius,
                                    center = bookCenter,
                                    alpha = glowA.coerceIn(0f, 1f),
                                    blendMode = BlendMode.Screen
                                )
                            }
                            if (moving) {
                                drawOpeningMotes(bookMotes, art.mote, sec, shot, pxPerDp, bookA)
                            }
                        }
                    }

                    // Wide window: feather the framed painting's left and right edges into the backdrop.
                    if (aisleBack != null && shotBack != null && frameMask != null) {
                        drawRect(frameMask, blendMode = BlendMode.DstIn)
                        drawIntoCanvas { c -> c.restore() }
                    }

                    if (bookA > 0f) {
                        // Calm, dark sky above the book for the title.
                        drawRect(titleScrim, alpha = bookA)
                    }

                    if (fadeIn > 0f) drawRect(vignette, alpha = fadeIn)
                }
            }
    )
}

/** "Leafwhirl", a thin gold rule and "BOOKS THAT KNOW YOU", centred in the calm upper part of the screen. */
@Composable
private fun OpeningTitle(
    clock: Animatable<Float, AnimationVector1D>,
    timeline: OpeningTimeline,
    band: Float = TITLE_BAND,
    modifier: Modifier = Modifier
) {
    val wordmark = remember {
        buildAnnotatedString {
            withStyle(SpanStyle(color = WordmarkPale)) { append("Leaf") }
            withStyle(SpanStyle(color = WordmarkGold)) { append("whirl") }
        }
    }
    val rise = timeline.moving
    // The wordmark is a logo: sized in dp, so a large system font size can't push it past a narrow screen's edges
    // (the whole opening is one accessibility node with its own description).
    val screenDensity = LocalDensity.current
    val wordSize = with(screenDensity) { 46.dp.toSp() }
    val tagSize = with(screenDensity) { 13.dp.toSp() }
    val tagSpacing = with(screenDensity) { 4.dp.toSp() }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .fillMaxHeight(band),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            wordmark,
            fontFamily = FontFamily.Serif,
            fontSize = wordSize,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.graphicsLayer {
                val a = FastOutSlowInEasing.transform(span(clock.value, timeline.wordStart, timeline.wordEnd))
                alpha = a
                if (rise) translationY = (1f - a) * WORD_RISE_DP.dp.toPx()
            }
        )
        Spacer(modifier = Modifier.height(12.dp))
        Box(
            modifier = Modifier
                .width(56.dp)
                .height(1.dp)
                .graphicsLayer {
                    val a = FastOutSlowInEasing.transform(span(clock.value, timeline.tagStart, timeline.tagEnd))
                    alpha = a * 0.75f
                    scaleX = if (rise) 0.4f + 0.6f * a else 1f
                }
                .drawBehind { drawRect(RuleGold) }
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            "BOOKS THAT KNOW YOU",
            color = TaglineGold,
            fontSize = tagSize,
            fontWeight = FontWeight.Medium,
            letterSpacing = tagSpacing,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.graphicsLayer {
                val a = FastOutSlowInEasing.transform(span(clock.value, timeline.tagStart, timeline.tagEnd))
                alpha = a
                if (rise) translationY = (1f - a) * (WORD_RISE_DP * 0.5f).dp.toPx()
            }
        )
    }
}

// ---------------------------------------------------------------------------
// Dust motes: precomputed parallel arrays; each mote loops on its own cycle and fades in and out with
// it (sin of the cycle), so a loop never pops. Positions are painting fractions.
// ---------------------------------------------------------------------------

private class OpeningMotes(
    val count: Int,
    val x: FloatArray,
    val y: FloatArray,
    val rise: FloatArray,
    val period: FloatArray,
    val phase: FloatArray,
    val sway: FloatArray,
    val swayHz: FloatArray,
    val sizeDp: FloatArray,
    val glow: FloatArray
) {
    companion object {
        fun create(
            count: Int,
            seed: Int,
            xMin: Float,
            xMax: Float,
            yMin: Float,
            yMax: Float,
            riseMin: Float,
            riseMax: Float,
            periodMin: Float,
            periodMax: Float,
            sizeMin: Float,
            sizeMax: Float
        ): OpeningMotes {
            val rnd = Random(seed)
            val x = FloatArray(count)
            val y = FloatArray(count)
            val rise = FloatArray(count)
            val period = FloatArray(count)
            val phase = FloatArray(count)
            val sway = FloatArray(count)
            val swayHz = FloatArray(count)
            val sizeDp = FloatArray(count)
            val glow = FloatArray(count)
            for (i in 0 until count) {
                x[i] = xMin + rnd.nextFloat() * (xMax - xMin)
                y[i] = yMin + rnd.nextFloat() * (yMax - yMin)
                rise[i] = riseMin + rnd.nextFloat() * (riseMax - riseMin)
                period[i] = periodMin + rnd.nextFloat() * (periodMax - periodMin)
                phase[i] = rnd.nextFloat()
                sway[i] = 0.004f + rnd.nextFloat() * 0.009f
                swayHz[i] = 0.12f + rnd.nextFloat() * 0.18f
                sizeDp[i] = sizeMin + rnd.nextFloat() * (sizeMax - sizeMin)
                glow[i] = 0.5f + rnd.nextFloat() * 0.5f
            }
            return OpeningMotes(count, x, y, rise, period, phase, sway, swayHz, sizeDp, glow)
        }
    }
}

private fun DrawScope.drawOpeningMotes(
    motes: OpeningMotes,
    sprite: ImageBitmap,
    sec: Float,
    rect: CoverRect,
    pxPerDp: Float,
    fade: Float
) {
    if (fade <= 0f) return
    val spriteW = sprite.width.coerceAtLeast(1).toFloat()
    for (i in 0 until motes.count) {
        val cycle = sec / motes.period[i] + motes.phase[i]
        val f = cycle - floor(cycle)
        val twinkle = 0.8f + 0.2f * sin(sec * 2.3f + motes.phase[i] * TWO_PI_F)
        val a = sin(PI_F * f) * motes.glow[i] * twinkle * fade
        if (a <= 0.01f) continue
        val swayX = motes.sway[i] * sin(sec * motes.swayHz[i] * TWO_PI_F + motes.phase[i] * 9f)
        val px = rect.x(motes.x[i] + swayX)
        val py = rect.y(motes.y[i] - motes.rise[i] * f)
        val d = motes.sizeDp[i] * pxPerDp
        val k = d / spriteW
        withTransform({
            translate(left = px - d * 0.5f, top = py - d * 0.5f)
            scale(scaleX = k, scaleY = k, pivot = Offset.Zero)
        }) {
            drawImage(sprite, topLeft = Offset.Zero, alpha = a.coerceIn(0f, 1f))
        }
    }
}

// ---------------------------------------------------------------------------
// Decoding (Dispatchers.IO only)
// ---------------------------------------------------------------------------

private suspend fun loadOpeningArt(res: Resources): OpeningArt? = coroutineScope {
    val metrics = res.displayMetrics
    val sw = metrics.widthPixels.coerceAtLeast(1).toFloat()
    val sh = metrics.heightPixels.coerceAtLeast(1).toFloat()
    // The paintings are 2:3; cover-cropped on this screen they are drawn this large.
    val k = maxOf(sw / 1024f, sh / 1536f)
    val needW = (1024f * k).toInt()
    val needH = (1536f * k).toInt()
    val dim = async(Dispatchers.IO) { decodeOpeningBitmap(res, R.drawable.lw_opening_aisle_dim, needW, needH) }
    val lit = async(Dispatchers.IO) { decodeOpeningBitmap(res, R.drawable.lw_opening_aisle_lit, needW, needH) }
    val book = async(Dispatchers.IO) { decodeOpeningBitmap(res, R.drawable.lw_opening_book, needW, needH) }
    val mote = async(Dispatchers.IO) { decodeOpeningBitmap(res, R.drawable.lw_star_4, 48, 48) }
    val d = dim.await()
    val l = lit.await()
    val b = book.await()
    val m = mote.await()
    if (d == null || l == null || b == null || m == null) return@coroutineScope null
    OpeningArt(d.asImageBitmap(), l.asImageBitmap(), b.asImageBitmap(), m.asImageBitmap())
}

/** Decodes a drawable at about [needW] x [needH] (power-of-two sampling, never smaller), ready for the GPU. */
private fun decodeOpeningBitmap(res: Resources, id: Int, needW: Int, needH: Int): Bitmap? = try {
    val bounds = BitmapFactory.Options()
    bounds.inJustDecodeBounds = true
    BitmapFactory.decodeResource(res, id, bounds)
    var sample = 1
    if (bounds.outWidth > 0 && bounds.outHeight > 0) {
        while (bounds.outWidth / (sample * 2) >= needW && bounds.outHeight / (sample * 2) >= needH) sample *= 2
    }
    val opts = BitmapFactory.Options()
    opts.inSampleSize = sample
    opts.inPreferredConfig = Bitmap.Config.ARGB_8888
    val bmp = BitmapFactory.decodeResource(res, id, opts)
    // Starts the texture upload on the render thread before the first frame that needs it.
    bmp?.prepareToDraw()
    bmp
} catch (_: Throwable) {
    null
}
