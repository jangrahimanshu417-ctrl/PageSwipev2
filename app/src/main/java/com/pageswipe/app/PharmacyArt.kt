package com.pageswipe.app

import android.content.Context
import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

/*
 * The Book Pharmacy's painted art (v3.0.0), and the small HD pieces built on it:
 *  - pharmacyArtFor(key): the one mapping from a feeling key to its painting (res/drawable-nodpi/pharm_<key>.webp).
 *  - PharmacyArtHeader: the painting as a living header (imperceptible Ken Burns drift, vignette, parchment fade, motes).
 *  - PharmacyArtThumb: a crisp static thumbnail for group / feeling cards.
 *  - StoryOpening: a ~1.5 s "the page unfolds" opening over a story (tap skips).
 *  - TakeawayReveal: the takeaway slides out of an envelope as a prescription slip, a wax seal stamps it, then the
 *    "Try this now" tag swings in.
 * Images go through the app's Coil loader (decoded off the main thread, downsampled to the view's size, memory
 * cached, always ARGB_8888 so painted skies never band). Every piece honours calmMotion. No text shadows anywhere.
 */

private const val PHARM_ART_TAU = 6.2831855f

/** Warm parchment the header fades into by default (matches the reader's paper). */
val PharmacyParchment = Color(0xFFF4EBDA)

private val PHARM_ART_UNDERPAINT = Color(0xFF4A3524)
private val PHARM_ART_INK = Color(0xFF2E2418)
private val PHARM_ART_GOLD = Color(0xFFC9A253)

/** Crop focus: slightly above centre, where the paintings keep their subject. */
private val PHARM_ART_FOCUS = BiasAlignment(0f, -0.2f)

/** The painted art for a feeling key (the 24 feelings, or "hero"). Unknown keys get the hero painting. */
fun pharmacyArtFor(key: String): Int = when (key) {
    "anxious" -> R.drawable.pharm_anxious
    "overwhelmed" -> R.drawable.pharm_overwhelmed
    "restless" -> R.drawable.pharm_restless
    "sleepless" -> R.drawable.pharm_sleepless
    "uncertain" -> R.drawable.pharm_uncertain
    "heartbroken" -> R.drawable.pharm_heartbroken
    "grieving" -> R.drawable.pharm_grieving
    "lonely" -> R.drawable.pharm_lonely
    "homesick" -> R.drawable.pharm_homesick
    "rejected" -> R.drawable.pharm_rejected
    "burnout" -> R.drawable.pharm_burnout
    "unmotivated" -> R.drawable.pharm_unmotivated
    "stuck" -> R.drawable.pharm_stuck
    "lost" -> R.drawable.pharm_lost
    "doubting" -> R.drawable.pharm_doubting
    "comparing" -> R.drawable.pharm_comparing
    "guilty" -> R.drawable.pharm_guilty
    "angry" -> R.drawable.pharm_angry
    "family" -> R.drawable.pharm_family
    "bigday" -> R.drawable.pharm_bigday
    "woke" -> R.drawable.pharm_woke
    "grateful" -> R.drawable.pharm_grateful
    "proud" -> R.drawable.pharm_proud
    "hopeful" -> R.drawable.pharm_hopeful
    "hero" -> R.drawable.pharm_hero
    else -> R.drawable.pharm_hero
}

/** A Coil request for a painting: full colour depth (no RGB_565 banding), a short cross-fade. */
internal fun pharmacyArtRequest(context: Context, res: Int): ImageRequest =
    ImageRequest.Builder(context)
        .data(res)
        .allowRgb565(false)
        .crossfade(220)
        .build()

/**
 * Warms Coil's memory cache with a feeling's painting at full size, so a following [StoryOpening] or
 * [PharmacyArtHeader] shows it on its first frame. Fire-and-forget; safe to call often (Coil de-duplicates).
 */
fun preloadPharmacyArt(context: Context, key: String) {
    runCatching {
        val request = ImageRequest.Builder(context)
            .data(pharmacyArtFor(key))
            .allowRgb565(false)
            .size(coil.size.Size.ORIGINAL)
            .build()
        context.imageLoader.enqueue(request)
    }
}

/** Seeded positions for the header's few light motes (made once per key). */
private class PharmacyArtMotes(seed: Int) {
    val n = 18
    val x = FloatArray(n)
    val y = FloatArray(n)
    val r = FloatArray(n)
    val ph = FloatArray(n)
    val rise = FloatArray(n)

    init {
        val rnd = Random(seed)
        for (i in 0 until n) {
            x[i] = rnd.nextFloat()
            y[i] = rnd.nextFloat()
            r[i] = rnd.nextFloat()
            ph[i] = rnd.nextFloat() * PHARM_ART_TAU
            // Whole cycles per loop, so the 26 s loop is seamless.
            rise[i] = if (rnd.nextFloat() < 0.5f) 1f else 2f
        }
    }
}

/**
 * The feeling's painting as a header: cropped to fill (focus slightly above centre), drifting and breathing so
 * slowly it is felt rather than seen (a seamless 26 s loop), with a soft vignette, a few warm light motes, and a
 * fade into [fadeTo] at the bottom edge so text below reads cleanly. Static (no drift, no motes) with [calmMotion].
 */
@Composable
fun PharmacyArtHeader(
    key: String,
    modifier: Modifier = Modifier,
    height: Dp = 260.dp,
    calmMotion: Boolean = LocalRoomEffects.current.calmMotion,
    fadeTo: Color = PharmacyParchment,
) {
    val context = LocalContext.current
    val res = remember(key) { pharmacyArtFor(key) }
    val request = remember(res) { pharmacyArtRequest(context, res) }
    val motes = remember(key) { PharmacyArtMotes(7919 + key.hashCode()) }
    val localDensity = LocalDensity.current
    val driftX = with(localDensity) { 7.dp.toPx() }
    val driftY = with(localDensity) { 4.dp.toPx() }
    val time: State<Float> = if (calmMotion) {
        remember { mutableFloatStateOf(0f) }
    } else {
        rememberInfiniteTransition(label = "pharmArtHeader").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(durationMillis = 26_000, easing = LinearEasing), RepeatMode.Restart),
            label = "pharmArtKenBurns"
        )
    }
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .clipToBounds()
            .background(PHARM_ART_UNDERPAINT)
    ) {
        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = PHARM_ART_FOCUS,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    if (calmMotion) {
                        scaleX = 1.03f
                        scaleY = 1.03f
                    } else {
                        val a = time.value * PHARM_ART_TAU
                        val s = 1.075f + 0.035f * (0.5f - 0.5f * cos(a))
                        scaleX = s
                        scaleY = s
                        translationX = sin(a) * driftX
                        translationY = sin(a * 2f + 0.6f) * driftY
                    }
                }
        )
        Spacer(
            Modifier
                .fillMaxSize()
                .drawWithCache {
                    val w = size.width
                    val h = size.height
                    val vignette = Brush.radialGradient(
                        0f to Color(0x00000000),
                        0.6f to Color(0x00000000),
                        1f to Color(0x66120C08),
                        center = Offset(w * 0.5f, h * 0.42f),
                        radius = max(w, h) * 0.82f
                    )
                    val topShade = Brush.verticalGradient(listOf(Color(0x33140E08), Color(0x00140E08)), startY = 0f, endY = h * 0.3f)
                    val bottomFade = Brush.verticalGradient(
                        0f to fadeTo.copy(alpha = 0f),
                        0.55f to fadeTo.copy(alpha = 0.55f),
                        1f to fadeTo,
                        startY = h * 0.6f,
                        endY = h
                    )
                    onDrawBehind { // kt_check:ignore (CacheDrawScope member)
                        drawRect(brush = vignette)
                        drawRect(brush = topShade)
                        if (!calmMotion) {
                            val t = time.value
                            for (i in 0 until motes.n) {
                                val yN = (motes.y[i] - t * motes.rise[i]).let { it - kotlin.math.floor(it) }
                                val mx = w * motes.x[i] + sin(t * PHARM_ART_TAU * 2f + motes.ph[i]) * w * 0.015f
                                val my = h * (0.08f + 0.62f * yN)
                                val rr = (1.2f + 2.4f * motes.r[i] * motes.r[i]) * density
                                val fade = sin(yN * 3.1415927f)
                                val tw = 0.6f + 0.4f * sin(t * PHARM_ART_TAU * 3f + motes.ph[i])
                                val a = (0.16f + 0.3f * motes.r[i]) * fade * tw
                                drawCircle(Color(0xFFFFEBC2), radius = rr * 3.2f, center = Offset(mx, my), alpha = a * 0.22f)
                                drawCircle(Color(0xFFFFF6E0), radius = rr, center = Offset(mx, my), alpha = a)
                            }
                        }
                        drawRect(
                            brush = bottomFade,
                            topLeft = Offset(0f, h * 0.6f),
                            size = Size(w, h * 0.4f + 1f)
                        )
                    }
                }
        )
    }
}

/**
 * A crisp, static thumbnail of a feeling's painting for group and feeling cards: cropped to fill, rounded
 * [corner]s, a hairline warm edge. [bottomShade] (0..1) darkens the lower half for a label drawn on top.
 */
@Composable
fun PharmacyArtThumb(
    key: String,
    modifier: Modifier = Modifier,
    corner: Dp = 18.dp,
    bottomShade: Float = 0f,
) {
    val context = LocalContext.current
    val res = remember(key) { pharmacyArtFor(key) }
    val request = remember(res) { pharmacyArtRequest(context, res) }
    val shape = RoundedCornerShape(corner)
    Box(
        modifier
            .clip(shape)
            .background(PHARM_ART_UNDERPAINT)
    ) {
        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = PHARM_ART_FOCUS,
            modifier = Modifier.fillMaxSize()
        )
        if (bottomShade > 0f) {
            val a = bottomShade.coerceIn(0f, 1f)
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color(0x00140E08),
                            0.5f to Color(0x00140E08),
                            1f to Color(0xCC140E08).copy(alpha = 0.8f * a)
                        )
                    )
            )
        }
        Box(
            Modifier
                .fillMaxSize()
                .border(0.75.dp, Color(0x40FFF1D2), shape)
        )
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Story opening
// ---------------------------------------------------------------------------------------------------------------

private const val OPEN_TOTAL = 1.55f
private const val OPEN_OUT = 0.3f
private const val OPEN_CALM_TOTAL = 0.7f
private const val OPEN_SKIP_OUT = 0.22f

private fun openClamp(x: Float): Float = if (x < 0f) 0f else if (x > 1f) 1f else x

private fun openSeg(t: Float, a: Float, b: Float): Float = openClamp((t - a) / (b - a))

private fun openSmooth(x: Float): Float {
    val c = openClamp(x)
    return c * c * (3f - 2f * c)
}

private fun openEaseOut(x: Float): Float {
    val c = 1f - openClamp(x)
    return 1f - c * c * c
}

/**
 * A ~1.5 s opening over a story, "the page unfolds": warm light fills the screen, the feeling's painting
 * fades in out of it with a gentle settling zoom, the [title] settles from soft to sharp (a real blur on
 * Android 12+, a converging echo before), a gold rule draws across, then the whole overlay lifts away and
 * [onFinished] fires (once). A tap skips. With [calmMotion]: painting and title shown still, then a 300 ms fade.
 * Place it last in a full-size Box above the story. [subtitle] (e.g. the source) is optional.
 */
@Composable
fun StoryOpening(
    key: String,
    title: String,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
    calmMotion: Boolean = LocalRoomEffects.current.calmMotion,
    subtitle: String? = null,
) {
    val context = LocalContext.current
    val res = remember(key) { pharmacyArtFor(key) }
    val request = remember(res) { pharmacyArtRequest(context, res) }
    val clock = remember { mutableFloatStateOf(0f) }
    val skipAt = remember { floatArrayOf(-1f) }
    val latestFinished by rememberUpdatedState(onFinished)
    val rise = with(LocalDensity.current) { 12.dp.toPx() }
    val blurOk = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    LaunchedEffect(Unit) {
        var start = -1L
        while (true) {
            val now = withFrameNanos { it }
            if (start < 0L) start = now
            val sec = (now - start) / 1_000_000_000f
            clock.floatValue = sec
            val end = if (skipAt[0] >= 0f) skipAt[0] + OPEN_SKIP_OUT else if (calmMotion) OPEN_CALM_TOTAL else OPEN_TOTAL
            if (sec >= end) break
        }
        latestFinished()
    }

    // Overall alpha: quick in, lift away at the end (or right after a tap).
    fun overlayAlpha(t: Float): Float {
        val inA = if (calmMotion) 1f else openSmooth(t / 0.12f)
        val out = if (skipAt[0] >= 0f) {
            openSmooth((t - skipAt[0]) / OPEN_SKIP_OUT)
        } else if (calmMotion) {
            openSmooth((t - (OPEN_CALM_TOTAL - 0.3f)) / 0.3f)
        } else {
            openSmooth((t - (OPEN_TOTAL - OPEN_OUT)) / OPEN_OUT)
        }
        return inA * (1f - out)
    }

    Box(
        modifier
            .fillMaxSize()
            .graphicsLayer { alpha = overlayAlpha(clock.floatValue) }
            .background(PHARM_ART_UNDERPAINT)
            .pointerInput(Unit) {
                detectTapGestures(onTap = {
                    if (skipAt[0] < 0f) skipAt[0] = clock.floatValue
                })
            }
    ) {
        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = PHARM_ART_FOCUS,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    if (calmMotion) {
                        scaleX = 1.04f
                        scaleY = 1.04f
                    } else {
                        val t = clock.floatValue
                        val z = openEaseOut(t / OPEN_TOTAL)
                        val s = 1.14f - 0.09f * z
                        scaleX = s
                        scaleY = s
                        alpha = openSmooth(openSeg(t, 0.08f, 0.8f))
                    }
                }
        )
        // Warm light the painting emerges from, then a low scrim so the title reads.
        Canvas(Modifier.fillMaxSize()) {
            val t = clock.floatValue
            val w = size.width
            val h = size.height
            val light = if (calmMotion) 0f else 1f - openSmooth(openSeg(t, 0.15f, 0.95f))
            if (light > 0.004f) {
                drawRect(
                    brush = Brush.radialGradient(
                        0f to Color(0xFFFFF4DC),
                        0.55f to Color(0xFFF6DDAE),
                        1f to Color(0xFFD9AE72),
                        center = Offset(w * 0.5f, h * 0.45f),
                        radius = max(w, h) * 0.75f
                    ),
                    alpha = light
                )
            }
            drawRect(
                brush = Brush.verticalGradient(
                    0f to Color(0x00140E08),
                    0.45f to Color(0x00140E08),
                    0.8f to Color(0x99140E08),
                    1f to Color(0xCC140E08)
                ),
                alpha = if (calmMotion) 1f else openSmooth(openSeg(t, 0.3f, 0.9f))
            )
        }
        Column(
            Modifier
                .align(BiasAlignment(0f, 0.62f))
                .fillMaxWidth()
                .padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (!blurOk && !calmMotion) {
                    // Before Android 12: a soft, larger echo of the title converges into it (no blur on text).
                    Text(
                        text = title,
                        color = Color(0xFFFFF4DE),
                        fontFamily = FontFamily.Serif,
                        fontWeight = FontWeight.Medium,
                        fontSize = 30.sp,
                        lineHeight = 37.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .widthIn(max = 560.dp)
                            .graphicsLayer {
                                val p = openEaseOut(openSeg(clock.floatValue, 0.4f, 1.05f))
                                val s = 1.1f - 0.1f * p
                                scaleX = s
                                scaleY = s
                                alpha = 0.32f * openSmooth(openSeg(clock.floatValue, 0.3f, 0.5f)) * (1f - p)
                            }
                    )
                }
                Text(
                    text = title,
                    color = Color(0xFFFFF4DE),
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Medium,
                    fontSize = 30.sp,
                    lineHeight = 37.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .widthIn(max = 560.dp)
                        .graphicsLayer {
                            if (!calmMotion) {
                                val t = clock.floatValue
                                val p = openEaseOut(openSeg(t, 0.4f, 1.05f))
                                alpha = openSmooth(openSeg(t, 0.4f, 0.85f))
                                val s = 1.06f - 0.06f * p
                                scaleX = s
                                scaleY = s
                                translationY = (1f - p) * rise
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                    val r = (1f - p) * 10f * density
                                    renderEffect = if (r >= 0.5f) BlurEffect(r, r, TileMode.Clamp) else null
                                }
                            }
                        }
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                )
            }
            Spacer(Modifier.height(10.dp))
            Box(
                Modifier
                    .width(86.dp)
                    .height(1.dp)
                    .graphicsLayer {
                        if (!calmMotion) {
                            val p = openEaseOut(openSeg(clock.floatValue, 0.72f, 1.2f))
                            scaleX = p
                            alpha = openClamp(p * 3f)
                        }
                    }
                    .background(PHARM_ART_GOLD)
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = subtitle,
                    color = Color(0xFFEBDDBF),
                    fontFamily = FontFamily.Serif,
                    fontStyle = FontStyle.Italic,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.graphicsLayer {
                        if (!calmMotion) alpha = openSmooth(openSeg(clock.floatValue, 0.85f, 1.2f))
                    }
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Takeaway reveal
// ---------------------------------------------------------------------------------------------------------------

private val SLIP_PAPER = Color(0xFFFBF6EA)
private val SLIP_RULE = Color(0xFFB9C7D6)
private val SLIP_MARGIN = Color(0xFFD9A7A0)
private val ENV_KRAFT = Color(0xFFD6BE98)
private val ENV_KRAFT_DARK = Color(0xFFC4A77C)
private val ENV_KRAFT_LIGHT = Color(0xFFE2CDAA)
private val ENV_LINING = Color(0xFFEFE3CA)
private val TAG_PAPER = Color(0xFFF3E7C8)
private val TAG_EDGE = Color(0xFFB8913E)

/**
 * The story's takeaway, delivered like a prescription: a handwritten slip slides up out of a kraft envelope
 * (soft, low-bounce spring), a red wax seal stamps its corner (with a gentle tick), then a small
 * "Try this now" tag swings in with [tryThis]. Crisp serif type, no text shadows.
 *
 * The layout never changes size while it animates. Nothing moves until [play] is true (pass true once the
 * section is on screen); it plays once per [take]. [onRevealed] fires when the tag has landed.
 * With [calmMotion] everything appears in place with a 300 ms fade. [tryThis] may be blank (no tag).
 */
@Composable
fun TakeawayReveal(
    take: String,
    tryThis: String,
    modifier: Modifier = Modifier,
    play: Boolean = true,
    calmMotion: Boolean = LocalRoomEffects.current.calmMotion,
    takeLabel: String = "Take this with you",
    tryLabel: String = "Try this now",
    textSize: TextUnit = 17.sp,
    onRevealed: () -> Unit = {},
) {
    val view = LocalView.current
    val density = LocalDensity.current
    val slide = remember(take) { Animatable(0f) }
    val seal = remember(take) { Animatable(0f) }
    val tag = remember(take) { Animatable(0f) }
    val fade = remember(take) { Animatable(if (calmMotion) 0f else 1f) }
    val slipH = remember(take) { mutableIntStateOf(0) }
    val latestRevealed by rememberUpdatedState(onRevealed)
    val tuck = with(density) { 26.dp.toPx() }
    val tagShift = with(density) { 56.dp.toPx() }
    val envH = 64.dp
    // v3.1.0: the slip's paper keeps an empty "tuck" foot inside the pocket; every line of text stays at least
    // 8dp above the pocket's mouth at any text size or line count (the slip simply grows taller).
    val slipOuterBottom = 30.dp
    val slipFoot = envH - slipOuterBottom + 12.dp

    LaunchedEffect(play, take, calmMotion) {
        if (!play) return@LaunchedEffect
        if (slide.value >= 1f && tag.value >= 1f) return@LaunchedEffect
        if (calmMotion) {
            slide.snapTo(1f)
            seal.snapTo(1f)
            tag.snapTo(1f)
            fade.snapTo(0f)
            fade.animateTo(1f, tween(durationMillis = 300))
            latestRevealed()
            return@LaunchedEffect
        }
        fade.snapTo(1f)
        delay(140)
        launch { slide.animateTo(1f, spring(dampingRatio = 0.82f, stiffness = 95f)) }
        delay(720)
        launch { seal.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 420f)) }
        delay(150)
        runCatching { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
        delay(260)
        if (tryThis.isNotBlank()) tag.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 170f))
        latestRevealed()
    }

    Column(
        modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = fade.value }
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .clipToBounds()
        ) {
            // The envelope's back and its open flap, behind the slip.
            Canvas(Modifier.matchParentSize()) {
                val w = size.width
                val h = size.height
                val eh = envH.toPx()
                val inset = 4.dp.toPx()
                val top = h - eh
                val flap = Path()
                flap.moveTo(inset, top + 1f)
                flap.lineTo(w * 0.5f, top - eh * 0.62f)
                flap.lineTo(w - inset, top + 1f)
                flap.close()
                drawPath(flap, ENV_KRAFT_DARK)
                drawPath(flap, ENV_LINING, alpha = 0.55f)
                drawRoundRect(
                    ENV_KRAFT_DARK, topLeft = Offset(inset, top), size = Size(w - inset * 2f, eh),
                    cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                )
            }
            // The slip, with the wax seal on its corner.
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = slipOuterBottom)
                    .onSizeChanged { slipH.intValue = it.height }
                    .graphicsLayer {
                        val v = slide.value
                        translationY = (1f - v) * (slipH.intValue - tuck).coerceAtLeast(0f)
                        rotationZ = (1f - v) * -1.2f
                    }
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(4.dp))
                        .background(SLIP_PAPER)
                        .drawBehind {
                            val step = (textSize.value * 1.5f).dp.toPx()
                            var y = 46.dp.toPx() + step
                            val ruleEnd = size.height - slipFoot.toPx() + 4.dp.toPx()
                            while (y < ruleEnd) {
                                drawLine(SLIP_RULE, Offset(14.dp.toPx(), y), Offset(size.width - 14.dp.toPx(), y), strokeWidth = 0.7f, alpha = 0.45f)
                                y += step
                            }
                            val mx = 30.dp.toPx()
                            drawLine(SLIP_MARGIN, Offset(mx, 0f), Offset(mx, size.height), strokeWidth = 0.8f, alpha = 0.55f)
                            drawRect(Color(0xFFE6D8BC), style = Stroke(width = 1f), alpha = 0.9f)
                        }
                        .padding(start = 40.dp, end = 22.dp, top = 18.dp, bottom = slipFoot)
                ) {
                    Text(
                        text = takeLabel.uppercase(),
                        color = Color(0xFF9A7432),
                        fontFamily = FontFamily.Serif,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        letterSpacing = 2.sp,
                        modifier = Modifier.padding(end = 34.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = take,
                        color = PHARM_ART_INK,
                        fontFamily = FontFamily.Serif,
                        fontStyle = FontStyle.Italic,
                        fontSize = textSize,
                        lineHeight = (textSize.value * 1.5f).sp
                    )
                }
                PharmacyWaxSeal(
                    Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 10.dp, y = (-8).dp)
                        .size(50.dp)
                        .graphicsLayer {
                            val v = seal.value
                            val s = 1.9f - 0.9f * v
                            scaleX = s
                            scaleY = s
                            alpha = openClamp(v * 3f)
                            rotationZ = -18f + 10f * v
                        }
                )
            }
            // The envelope's front pocket, over the slip's foot.
            Canvas(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(envH)
            ) {
                val w = size.width
                val h = size.height
                val inset = 4.dp.toPx()
                val pocket = Path()
                pocket.moveTo(inset, 0f)
                pocket.lineTo(w - inset, 0f)
                pocket.lineTo(w - inset, h)
                pocket.lineTo(inset, h)
                pocket.close()
                drawPath(pocket, ENV_KRAFT)
                val side = Path()
                side.moveTo(inset, 0f)
                side.lineTo(w * 0.5f, h * 0.62f)
                side.lineTo(inset, h)
                side.close()
                drawPath(side, ENV_KRAFT_DARK, alpha = 0.55f)
                side.reset()
                side.moveTo(w - inset, 0f)
                side.lineTo(w * 0.5f, h * 0.62f)
                side.lineTo(w - inset, h)
                side.close()
                drawPath(side, ENV_KRAFT_DARK, alpha = 0.55f)
                side.reset()
                side.moveTo(inset, h)
                side.lineTo(w * 0.5f, h * 0.5f)
                side.lineTo(w - inset, h)
                side.close()
                drawPath(side, ENV_KRAFT_LIGHT)
                drawLine(Color(0xFF8E7350), Offset(inset, 0.5f), Offset(w - inset, 0.5f), strokeWidth = 1f, alpha = 0.6f)
                drawLine(Color(0xFFF3E6CC), Offset(inset, 2f), Offset(w - inset, 2f), strokeWidth = 1f, alpha = 0.5f)
            }
        }
        if (tryThis.isNotBlank()) {
            Spacer(Modifier.height(14.dp))
            Column(
                Modifier
                    .padding(start = 18.dp, end = 10.dp)
                    .graphicsLayer {
                        val v = tag.value
                        transformOrigin = TransformOrigin(0f, 0.5f)
                        translationX = (1f - v) * tagShift
                        rotationZ = (1f - v) * -5f
                        alpha = openClamp(v * 2f)
                    }
                    .drawBehind {
                        val w = size.width
                        val h = size.height
                        val notch = 18.dp.toPx()
                        val r = 8.dp.toPx()
                        val p = Path()
                        p.moveTo(notch, 0f)
                        p.lineTo(w - r, 0f)
                        p.cubicTo(w - r * 0.45f, 0f, w, r * 0.45f, w, r)
                        p.lineTo(w, h - r)
                        p.cubicTo(w, h - r * 0.45f, w - r * 0.45f, h, w - r, h)
                        p.lineTo(notch, h)
                        p.lineTo(0f, h * 0.5f)
                        p.close()
                        drawPath(p, TAG_PAPER)
                        drawPath(p, TAG_EDGE, alpha = 0.7f, style = Stroke(width = 1.dp.toPx()))
                        val hx = notch * 0.72f
                        val hy = h * 0.5f
                        drawCircle(Color(0xFFFFFFFF), radius = 3.6.dp.toPx(), center = Offset(hx, hy), alpha = 0.9f)
                        drawCircle(TAG_EDGE, radius = 3.6.dp.toPx(), center = Offset(hx, hy), style = Stroke(width = 1.dp.toPx()), alpha = 0.8f)
                        val s = Path()
                        s.moveTo(hx, hy)
                        s.cubicTo(hx - 10.dp.toPx(), hy - 4.dp.toPx(), hx - 12.dp.toPx(), hy - 18.dp.toPx(), hx - 20.dp.toPx(), hy - 24.dp.toPx())
                        drawPath(s, Color(0xFF9A7432), alpha = 0.7f, style = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round))
                    }
                    .padding(start = 30.dp, end = 18.dp, top = 12.dp, bottom = 14.dp)
            ) {
                Text(
                    text = tryLabel.uppercase(),
                    color = Color(0xFF8A6A2C),
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    letterSpacing = 1.8.sp
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = tryThis,
                    color = PHARM_ART_INK,
                    fontFamily = FontFamily.Serif,
                    fontSize = (textSize.value - 1f).sp,
                    lineHeight = ((textSize.value - 1f) * 1.45f).sp
                )
            }
        }
    }
}

/** A drawn red wax seal: an uneven rim, a pressed ring, a small rosette and a soft gloss. */
@Composable
internal fun PharmacyWaxSeal(modifier: Modifier) {
    Spacer(
        modifier.drawWithCache {
            val w = size.width
            val h = size.height
            val cx = w * 0.5f
            val cy = h * 0.5f
            val r = minOf(w, h) * 0.46f
            val blob = Path()
            for (q in 0..48) {
                val a = q / 48f * PHARM_ART_TAU
                val rr = r * (1f + 0.045f * sin(a * 5f + 0.7f) + 0.03f * sin(a * 9f + 2.1f))
                val x = cx + cos(a) * rr
                val y = cy + sin(a) * rr
                if (q == 0) blob.moveTo(x, y) else blob.lineTo(x, y)
            }
            blob.close()
            val wax = Brush.radialGradient(
                0f to Color(0xFFC4473F),
                0.65f to Color(0xFF9E2B2B),
                1f to Color(0xFF6E1A1C),
                center = Offset(cx - r * 0.25f, cy - r * 0.3f),
                radius = r * 1.5f
            )
            onDrawBehind { // kt_check:ignore (CacheDrawScope member)
                drawCircle(Color(0xFF3A0E0E), radius = r * 1.02f, center = Offset(cx + r * 0.04f, cy + r * 0.07f), alpha = 0.18f)
                drawPath(blob, brush = wax)
                drawCircle(Color(0xFF6A1717), radius = r * 0.7f, center = Offset(cx, cy), style = Stroke(width = r * 0.07f), alpha = 0.7f)
                drawCircle(Color(0xFFE88A7E), radius = r * 0.7f, center = Offset(cx - r * 0.02f, cy - r * 0.03f), style = Stroke(width = r * 0.025f), alpha = 0.45f)
                for (q in 0 until 6) {
                    val a = q / 6f * PHARM_ART_TAU - 1.5707964f
                    drawCircle(Color(0xFF7A1D1D), radius = r * 0.13f, center = Offset(cx + cos(a) * r * 0.26f, cy + sin(a) * r * 0.26f), alpha = 0.85f)
                }
                drawCircle(Color(0xFF7A1D1D), radius = r * 0.12f, center = Offset(cx, cy))
                drawCircle(Color(0xFFE88A7E), radius = r * 0.05f, center = Offset(cx - r * 0.03f, cy - r * 0.04f), alpha = 0.6f)
                drawOval(
                    Color(0xFFFFFFFF), topLeft = Offset(cx - r * 0.62f, cy - r * 0.72f), size = Size(r * 0.5f, r * 0.24f),
                    alpha = 0.22f
                )
            }
        }
    )
}
