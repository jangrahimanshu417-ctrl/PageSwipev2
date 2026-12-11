package com.pageswipe.app

import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// ---------------------------------------------------------------------------
// v2.6 living rooms (ANIMATION_SPEC.md): every painted room breathes.
//  - LifeClock: ONE frame clock for the room and the festival layers; it stops when the app is not
//    resumed, when a full-screen dialog covers the room, or with calm motion.
//  - LivingRoom: backdrop (Ken-Burns + tilt parallax, 900 ms day/night crossfade) → scrim → room life.
//  - Room life: one Canvas; anchors are fractions of the 2:3 painting mapped with the same centre-crop
//    transform as the image and the same camera layer, so flames stay on the painted flames.
//    Free particles (dust, fireflies, embers) get 1.5× the parallax for depth.
//  - Nothing is allocated per frame: brushes, paths and strokes are built in drawWithCache; particles
//    are preset float arrays; glows are unit radial brushes drawn under translate + scale.
// ---------------------------------------------------------------------------

/** Seconds since the room came alive (wraps every hour), advancing only while running. */
@Stable
class LifeClock {
    internal val state = mutableFloatStateOf(0f)
    val seconds: Float get() = state.floatValue
}

@Composable
fun rememberLifeClock(running: Boolean): LifeClock {
    val clock = remember { LifeClock() }
    val lifecycleOwner = LocalLifecycleOwner.current
    var resumed by remember { mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> resumed = true
                Lifecycle.Event.ON_PAUSE -> resumed = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val active = running && resumed
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        val base = clock.state.floatValue
        var start = -1L
        while (true) {
            withFrameNanos { now ->
                if (start < 0L) start = now
                clock.state.floatValue = (base + (now - start) / 1_000_000_000f) % 3600f
            }
        }
    }
    return clock
}

/** The translucent reading-room page over a living backdrop: text-safe, but the room shows through. */
fun livingContainerBrush(palette: ThemePalette): Brush = Brush.verticalGradient(
    0f to palette.pageSurface.copy(alpha = 0.50f),
    0.16f to palette.pageSurface.copy(alpha = 0.64f),
    0.6f to androidx.compose.ui.graphics.lerp(palette.pageSurface, palette.pageSecondary, 0.3f).copy(alpha = 0.76f),
    1f to androidx.compose.ui.graphics.lerp(palette.pageSurface, palette.pageSecondary, 0.45f).copy(alpha = 0.86f)
)

/** Tilt parallax of the painting at full "Strong" room depth (the near layer moves twice as far). */
val ROOM_TILT_PARALLAX = 12.dp

/** Furthest the painting drifts with the page scroll at full room depth (the near layer moves twice as far). */
val ROOM_SCROLL_PARALLAX = 18.dp

/**
 * v2.8.2: everything scales with the reader's room [depth] (0 = Off: the painting holds still,
 * 0.35 = Subtle, the default, about 4 dp of tilt; 1 = Strong, the v2.8.1 amount). The painting is
 * oversized only as much as the current drift, tilt and scroll need.
 */
private fun GraphicsLayerScope.applyRoomCamera(
    t: Float,
    tilt: TiltState?,
    calm: Boolean,
    parallaxPx: Float,
    driftPx: Float,
    scrollShift: Float,
    depth: Float,
    scrollMaxPx: Float,
    tour: RoomTourState? = null
) {
    val k = if (calm) 0f else depth.coerceIn(0f, 1f)
    val motion = (k / RoomGlass.DEFAULT_DEPTH).coerceIn(0f, 1f)
    val tiltPx = parallaxPx * k
    val drift = driftPx * motion
    val w = size.width
    val h = size.height
    val okSize = !w.isNaN() && !h.isNaN() && w > 1f && h > 1f
    val needX = drift + tiltPx
    val needY = drift * 0.7f + tiltPx + scrollMaxPx * k
    val base = if (okSize) max(1f + 2f * needX / w, 1f + 2f * needY / h) else 1f + 0.08f * motion
    val breath = (1f - cos(2f * PI.toFloat() * t / 45f)) / 2f * motion
    var s = base + 0.012f + 0.012f * breath
    var tx = 0f
    var ty = 0f
    if (k > 0f) {
        val roll = tilt?.roll ?: 0f
        val pitch = tilt?.pitch ?: 0f
        tx = sin(2f * PI.toFloat() * t / 90f) * drift - roll * tiltPx
        ty = cos(2f * PI.toFloat() * t / 120f) * drift * 0.7f - pitch * tiltPx + scrollShift
    }
    // v3.2 Room View (RoomView.kt): blend into the slow film drift over the whole painting.
    if (tour != null && okSize) {
        val b = tour.cameraBlend
        if (b > 0f) {
            val tt = tour.seconds
            val ts = RoomTourCamera.scale(tt, calm)
            val tourX = RoomTourCamera.panX(tt, ts, w, h, calm)
            val tourY = RoomTourCamera.panY(tt, ts, w, h, calm)
            s += (ts - s) * b
            tx += (tourX - tx) * b
            ty += (tourY - ty) * b
        }
    }
    scaleX = s
    scaleY = s
    translationX = tx
    translationY = ty
}

/**
 * The full living room behind the app (v2.8.1): both paintings cross-faded by the night blend, a breathing
 * camera with tilt and scroll parallax, a light depth grade (vignette, no grey veil), the room's moving
 * life, then a near layer of soft out-of-focus foreground that moves twice as far for depth.
 * Draws nothing for themes without a painting.
 */
@Composable
fun LivingRoom(
    theme: AppVisualTheme,
    night: Boolean,
    palette: ThemePalette,
    calmMotion: Boolean,
    clock: LifeClock,
    modifier: Modifier = Modifier,
    nightMix: State<Float>? = null,
    scroll: RoomScrollState? = null,
    tour: RoomTourState? = null
) {
    val dayRes = roomBackdropRes(theme, false) ?: return
    val nightRes = roomBackdropRes(theme, true) ?: dayRes
    val context = LocalContext.current
    val tilt = LocalTilt.current
    val view = LocalRoomView.current
    val density = LocalDensity.current
    val parallaxPx = with(density) { ROOM_TILT_PARALLAX.toPx() }
    val driftPx = with(density) { 3.dp.toPx() }
    val scrollMaxPx = with(density) { ROOM_SCROLL_PARALLAX.toPx() }
    val fallbackMix = animateFloatAsState(
        if (night) 1f else 0f,
        tween(if (calmMotion) 300 else 1200),
        label = "roomNightMix"
    )
    val mix: State<Float> = nightMix ?: fallbackMix
    val showDay by remember(mix) { derivedStateOf { mix.value < 0.999f } }
    val showNight by remember(mix) { derivedStateOf { mix.value > 0.001f } }
    val dayRequest = remember(dayRes) { ImageRequest.Builder(context).data(dayRes).crossfade(true).build() }
    val nightRequest = remember(nightRes) { ImageRequest.Builder(context).data(nightRes).crossfade(true).build() }
    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val k = view.depth
                    applyRoomCamera(clock.seconds, tilt, calmMotion, parallaxPx, driftPx, scroll?.shift(scrollMaxPx * k) ?: 0f, k, scrollMaxPx, tour)
                }
                .graphicsLayer {
                    // v2.8.2 frosted glass: only this backdrop layer is blurred (Android 12+); the camera moves
                    // the cached blurred layer, so tilting and the clock never re-blur it.
                    // v3.2: the glass clears while the room view shows (a blurred layer is clipped to its bounds).
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        val r = RoomGlass.blurDp(view.glass) * this.density * (tour?.glass ?: 1f)
                        renderEffect = if (r >= 0.5f) BlurEffect(r, r, TileMode.Clamp) else null
                    }
                }
        ) {
            // v3.2: laid out at the painting's full centre-crop size so the room view can pan into its edges.
            if (showDay) {
                AsyncImage(
                    model = dayRequest,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.roomPaintingBounds()
                )
            }
            if (showNight) {
                AsyncImage(
                    model = nightRequest,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .roomPaintingBounds()
                        .graphicsLayer { alpha = mix.value.coerceIn(0f, 1f) }
                )
            }
        }
        RoomDepthGrade(palette = palette, modifier = Modifier.fillMaxSize())
        key(theme, calmMotion) {
            RoomLifeLayer(
                theme = theme,
                nightMix = mix,
                calm = calmMotion,
                clock = clock,
                tilt = tilt,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val k = view.depth
                        applyRoomCamera(clock.seconds, tilt, calmMotion, parallaxPx, driftPx, scroll?.shift(scrollMaxPx * k) ?: 0f, k, scrollMaxPx, tour)
                        val life = RoomGlass.lifeAlpha(view.glass)
                        // v3.2: in the room view the life shows at full strength.
                        alpha = life + (1f - life) * (tour?.reveal ?: 0f)
                    }
            )
        }
        // v3.2 Room View: storybook magic in the same camera, composed only while the room view shows.
        if (tour != null && tour.showing) {
            key(theme, calmMotion) {
                RoomMagicLayer(
                    theme = theme,
                    tour = tour,
                    nightMix = mix,
                    calm = calmMotion,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val k = view.depth
                            applyRoomCamera(clock.seconds, tilt, calmMotion, parallaxPx, driftPx, scroll?.shift(scrollMaxPx * k) ?: 0f, k, scrollMaxPx, tour)
                        }
                )
            }
        }
        key(theme, calmMotion) {
            RoomNearLayer(
                theme = theme,
                nightMix = mix,
                calm = calmMotion,
                clock = clock,
                tilt = tilt,
                scroll = scroll,
                // v3.2: the soft foreground clears away with the UI in the room view.
                modifier = if (tour != null) {
                    Modifier.fillMaxSize().graphicsLayer { alpha = 1f - tour.reveal }
                } else {
                    Modifier.fillMaxSize()
                }
            )
        }
        // v2.8.2: towards "solid paper" the room also dims behind the page.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val dim = RoomGlass.backdropDim(view.glass) * (1f - (tour?.reveal ?: 0f))
                    if (dim > 0.003f) drawRect(Color.Black.copy(alpha = dim))
                }
        )
    }
}

/** Depth without a veil: a soft vignette at the edges and a hint of shade at the very top and bottom. */
@Composable
private fun RoomDepthGrade(palette: ThemePalette, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.drawWithCache {
            val shade = androidx.compose.ui.graphics.lerp(palette.outerBackdrop, Color.Black, 0.6f)
            val vignette = Brush.radialGradient(
                0f to Color.Transparent,
                0.58f to Color.Transparent,
                1f to shade.copy(alpha = 0.34f),
                center = Offset(size.width / 2f, size.height * 0.46f),
                radius = max(size.width, size.height) * 0.78f
            )
            val ends = Brush.verticalGradient(
                0f to shade.copy(alpha = 0.24f),
                0.07f to Color.Transparent,
                0.90f to Color.Transparent,
                1f to shade.copy(alpha = 0.20f)
            )
            onDrawBehind { // kt_check:ignore (CacheDrawScope member)
                drawRect(vignette)
                drawRect(ends)
            }
        }
    )
}

// ---------------------------------------------------------------------------
// Geometry & cached drawing tools
// ---------------------------------------------------------------------------

/** Centre-crop mapping of the 2:3 painting onto the layer. */
private class Fit(w: Float, h: Float) {
    private val s = max(w / 2f, h / 3f)
    val dw = 2f * s
    val dh = 3f * s
    val offX = (w - dw) / 2f
    val offY = (h - dh) / 2f
    fun x(fx: Float): Float = offX + fx * dw
    fun y(fy: Float): Float = offY + fy * dh
}

/** A light shaft from a window edge A→B, cast at [angle] degrees (screen: 0 = right, 90 = down). */
private class ShaftSpec(
    val ax: Float, val ay: Float, val bx: Float, val by: Float,
    val angle: Float, val len: Float, val spread: Float, val panes: Int,
    val dayAlpha: Float, val nightAlpha: Float
)

private fun shaftFor(theme: AppVisualTheme): ShaftSpec = when (theme) {
    AppVisualTheme.VINTAGE_STUDY -> ShaftSpec(0.20f, 0.04f, 0.20f, 0.43f, 22f, 0.85f, 1.5f, 2, 0.22f, 0.11f)
    AppVisualTheme.BOTANICAL -> ShaftSpec(0.38f, 0.10f, 0.78f, 0.10f, 98f, 0.80f, 1.3f, 4, 0.17f, 0.12f)
    AppVisualTheme.GRAND_LIBRARY -> ShaftSpec(0.73f, 0.07f, 0.73f, 0.53f, 152f, 0.95f, 1.4f, 3, 0.22f, 0.12f)
    AppVisualTheme.ENCHANTED_ARCHIVE -> ShaftSpec(0.42f, 0.30f, 0.72f, 0.30f, 96f, 0.55f, 1.4f, 2, 0.11f, 0.13f)
    AppVisualTheme.MONSOON_HAVELI -> ShaftSpec(0.28f, 0.40f, 0.82f, 0.40f, 92f, 0.45f, 1.2f, 3, 0.11f, 0.06f)
    AppVisualTheme.PARIS_BOOKSHOP -> ShaftSpec(0.32f, 0.36f, 0.82f, 0.36f, 118f, 0.60f, 1.5f, 3, 0.19f, 0.07f)
    AppVisualTheme.SCRIPTORIUM -> ShaftSpec(0.42f, 0.12f, 0.60f, 0.12f, 58f, 0.95f, 1.6f, 1, 0.26f, 0.14f)
    AppVisualTheme.ART_DECO_SALON -> ShaftSpec(0.76f, 0.14f, 0.76f, 0.82f, 172f, 0.55f, 1.3f, 4, 0.15f, 0.03f)
    AppVisualTheme.CASTLE_LIBRARY -> ShaftSpec(0.24f, 0.06f, 0.32f, 0.30f, 52f, 0.62f, 1.5f, 2, 0.22f, 0.13f)
    AppVisualTheme.MOUNTAIN_CABIN -> ShaftSpec(0.33f, 0.10f, 0.33f, 0.54f, 25f, 0.62f, 1.4f, 3, 0.14f, 0.09f)
    AppVisualTheme.SEASIDE_PORCH -> ShaftSpec(0.34f, 0.06f, 0.34f, 0.50f, 22f, 0.65f, 1.4f, 2, 0.16f, 0.07f)
    AppVisualTheme.KYOTO_TEA_ROOM -> ShaftSpec(0.29f, 0.08f, 0.29f, 0.68f, 20f, 0.55f, 1.3f, 3, 0.10f, 0.05f)
    AppVisualTheme.NIGHT_TRAIN -> ShaftSpec(0.19f, 0.16f, 0.19f, 0.66f, 14f, 0.45f, 1.2f, 3, 0.12f, 0.04f)
    AppVisualTheme.ANSH_STUDY -> ShaftSpec(0.72f, 0.04f, 0.72f, 0.52f, 158f, 0.65f, 1.4f, 2, 0.16f, 0.06f)
    AppVisualTheme.CLEAN_MODERN,
    AppVisualTheme.MIDNIGHT,
    AppVisualTheme.AMOLED_STARS -> ShaftSpec(0.5f, 0f, 0.5f, 0f, 90f, 0f, 1f, 1, 0f, 0f)
}

private fun dustCountFor(theme: AppVisualTheme): Int = when (theme) {
    AppVisualTheme.GRAND_LIBRARY, AppVisualTheme.SCRIPTORIUM -> 50
    AppVisualTheme.CASTLE_LIBRARY -> 40
    AppVisualTheme.ENCHANTED_ARCHIVE -> 20
    AppVisualTheme.MONSOON_HAVELI -> 16
    AppVisualTheme.BOTANICAL -> 36
    AppVisualTheme.MOUNTAIN_CABIN -> 20
    AppVisualTheme.SEASIDE_PORCH -> 24
    AppVisualTheme.KYOTO_TEA_ROOM -> 14
    AppVisualTheme.NIGHT_TRAIN -> 12
    AppVisualTheme.ANSH_STUDY -> 30
    else -> 36
}

/** Preset random streams for particles; nothing is created while drawing. */
private class LifeParticles(n: Int, seed: Long) {
    val a = FloatArray(n)
    val b = FloatArray(n)
    val s = FloatArray(n)
    val ph = FloatArray(n)

    init {
        val rng = java.util.Random(seed)
        for (i in 0 until n) {
            a[i] = rng.nextFloat()
            b[i] = rng.nextFloat()
            s[i] = 0.5f + rng.nextFloat()
            ph[i] = rng.nextFloat() * 6.2832f
        }
    }
}

private const val P_COUNT = 128
private const val P_ROOM = 56 // room-specific particles start here; shaft dust uses 0 until 56

private class LifeCache(val w: Float, val h: Float, val dp: Float, theme: AppVisualTheme) {
    val fit = Fit(w, h)
    val shaft = shaftFor(theme)
    val ax = fit.x(shaft.ax)
    val ay = fit.y(shaft.ay)
    val bx = fit.x(shaft.bx)
    val by = fit.y(shaft.by)
    val mx = (ax + bx) / 2f
    val my = (ay + by) / 2f
    val dirX = cos(shaft.angle * PI.toFloat() / 180f)
    val dirY = sin(shaft.angle * PI.toFloat() / 180f)
    val shaftLen = shaft.len * fit.dh
    val shaftPath = Path()
    val shaftDay: Brush
    val shaftNight: Brush

    // Unit radial glows (radius 1) drawn under translate + scale.
    val amber = unitGlow(Color(0xFFFFC56E))
    val warmGreen = Brush.radialGradient(
        0f to Color(0xFFFFE6A0).copy(alpha = 0.85f),
        0.4f to Color(0xFF9FE0A8).copy(alpha = 0.32f),
        1f to Color.Transparent,
        center = Offset.Zero,
        radius = 1f
    )
    val cool = unitGlow(Color(0xFFDCE8FF))
    val firefly = unitGlow(Color(0xFFE4FF8A))
    val white = unitGlow(Color.White)
    val gold = unitGlow(Color(0xFFFFE08A))
    /** v3.1: a soft vertical band of light (unit width, drawn under translate + scale) for the seaside breeze. */
    val band = Brush.horizontalGradient(
        0f to Color.Transparent,
        0.5f to Color(0xFFFFF8E6),
        1f to Color.Transparent,
        startX = 0f,
        endX = 1f
    )

    val flameOuter = Path().apply {
        moveTo(0f, -1f)
        cubicTo(0.45f, -0.55f, 0.38f, 0f, 0f, 0f)
        cubicTo(-0.38f, 0f, -0.45f, -0.55f, 0f, -1f)
        close()
    }
    val flameInner = Path().apply {
        moveTo(0f, -0.55f)
        cubicTo(0.22f, -0.3f, 0.18f, 0f, 0f, 0f)
        cubicTo(-0.18f, 0f, -0.22f, -0.3f, 0f, -0.55f)
        close()
    }
    val leaf = Path().apply {
        moveTo(0f, 0f)
        cubicTo(0.5f, -0.3f, 0.6f, -0.8f, 0f, -1f)
        cubicTo(-0.6f, -0.8f, -0.5f, -0.3f, 0f, 0f)
        close()
    }
    /** Reused for shapes that change every frame (books, steam, smoke, birds). */
    val work = Path()
    val stroke1 = Stroke(width = 1f * dp, cap = StrokeCap.Round)
    val stroke15 = Stroke(width = 1.5f * dp, cap = StrokeCap.Round)
    val stroke2 = Stroke(width = 2f * dp, cap = StrokeCap.Round)

    init {
        val panes = shaft.panes.coerceAtLeast(1)
        val gap = if (panes > 1) 0.06f else 0f
        for (k in 0 until panes) {
            val v0 = k.toFloat() / panes + gap / 2f
            val v1 = (k + 1).toFloat() / panes - gap / 2f
            val p0x = ax + (bx - ax) * v0
            val p0y = ay + (by - ay) * v0
            val p1x = ax + (bx - ax) * v1
            val p1y = ay + (by - ay) * v1
            val e0x = mx + (p0x - mx) * shaft.spread + dirX * shaftLen
            val e0y = my + (p0y - my) * shaft.spread + dirY * shaftLen
            val e1x = mx + (p1x - mx) * shaft.spread + dirX * shaftLen
            val e1y = my + (p1y - my) * shaft.spread + dirY * shaftLen
            shaftPath.moveTo(p0x, p0y)
            shaftPath.lineTo(p1x, p1y)
            shaftPath.lineTo(e1x, e1y)
            shaftPath.lineTo(e0x, e0y)
            shaftPath.close()
        }
        val end = Offset(mx + dirX * shaftLen.coerceAtLeast(1f), my + dirY * shaftLen.coerceAtLeast(1f))
        shaftDay = Brush.linearGradient(
            0f to Color(0xFFFFD58A),
            0.55f to Color(0xFFFFD58A).copy(alpha = 0.45f),
            1f to Color.Transparent,
            start = Offset(mx, my),
            end = end
        )
        shaftNight = Brush.linearGradient(
            0f to Color(0xFFB4CBFF),
            0.55f to Color(0xFFB4CBFF).copy(alpha = 0.45f),
            1f to Color.Transparent,
            start = Offset(mx, my),
            end = end
        )
    }
}

private fun unitGlow(c: Color): Brush = Brush.radialGradient(
    0f to c.copy(alpha = 0.9f),
    0.35f to c.copy(alpha = 0.35f),
    1f to Color.Transparent,
    center = Offset.Zero,
    radius = 1f
)

// ---------------------------------------------------------------------------
// Small animation helpers (pure math, no allocation)
// ---------------------------------------------------------------------------

private fun wrap01(x: Float): Float = x - floor(x)

private fun hash1(n: Float): Float {
    val v = sin(n * 127.1f) * 43758.547f
    return v - floor(v)
}

/** Smooth value noise in 0..1. */
private fun vnoise(x: Float): Float {
    val i = floor(x)
    val f = x - i
    val u = f * f * (3f - 2f * f)
    val a = hash1(i)
    val b = hash1(i + 1f)
    return a + (b - a) * u
}

/** Organic flame flicker around ~0.85. */
private fun flick(t: Float, seed: Float): Float =
    0.80f + 0.09f * sin(t * 9.3f + seed) + 0.06f * sin(t * 15.1f + seed * 2.1f) + 0.12f * (vnoise(t * 5f + seed * 7f) - 0.5f)

private fun DrawScope.glow(brush: Brush, x: Float, y: Float, r: Float, alpha: Float) {
    if (alpha <= 0.004f || r <= 0.5f) return
    translate(left = x, top = y) {
        scale(scaleX = r, scaleY = r, pivot = Offset.Zero) {
            drawCircle(brush, radius = 1f, center = Offset.Zero, alpha = alpha.coerceIn(0f, 1f))
        }
    }
}

private fun DrawScope.flame(c: LifeCache, x: Float, y: Float, height: Float, f: Float, swayDeg: Float, alpha: Float) {
    glow(c.amber, x, y - height * 0.4f, height * 3.4f * f, 0.55f * alpha)
    translate(left = x, top = y) {
        rotate(degrees = swayDeg, pivot = Offset.Zero) {
            scale(scaleX = height * 0.9f, scaleY = height * f, pivot = Offset.Zero) {
                drawPath(c.flameOuter, Color(0xFFFFB347), alpha = (0.9f * alpha).coerceIn(0f, 1f))
                drawPath(c.flameInner, Color(0xFFFFF4D0), alpha = alpha.coerceIn(0f, 1f))
            }
        }
    }
}

private fun DrawScope.leafAt(c: LifeCache, x: Float, y: Float, size: Float, angle: Float, color: Color) {
    translate(left = x, top = y) {
        rotate(degrees = angle, pivot = Offset.Zero) {
            scale(scaleX = size, scaleY = size, pivot = Offset.Zero) {
                drawPath(c.leaf, color)
            }
        }
    }
}

// ---------------------------------------------------------------------------
// The layer
// ---------------------------------------------------------------------------

@Composable
private fun RoomLifeLayer(
    theme: AppVisualTheme,
    nightMix: State<Float>,
    calm: Boolean,
    clock: LifeClock,
    tilt: TiltState?,
    modifier: Modifier = Modifier
) {
    val particles = remember(theme) { LifeParticles(P_COUNT, 7919L + theme.ordinal * 31L) }
    val view = LocalRoomView.current
    Box(
        modifier = modifier.drawWithCache {
            val c = LifeCache(size.width, size.height, 1.dp.toPx(), theme)
            onDrawBehind { // kt_check:ignore (CacheDrawScope member)
                val t = clock.seconds
                val n = nightMix.value
                // Free particles drift 1.5× the backdrop parallax (an extra half here) for depth.
                val depth = view.depth
                val px = if (calm) 0f else -(tilt?.roll ?: 0f) * 5f * c.dp * depth
                val py = if (calm) 0f else -(tilt?.pitch ?: 0f) * 5f * c.dp * depth
                drawShafts(c, t, n, calm)
                when (theme) {
                    AppVisualTheme.VINTAGE_STUDY -> lifeVintageStudy(c, particles, t, n, calm)
                    AppVisualTheme.BOTANICAL -> lifeBotanical(c, particles, t, n, calm, px, py)
                    AppVisualTheme.GRAND_LIBRARY -> lifeGrandLibrary(c, particles, t, n, calm)
                    AppVisualTheme.ENCHANTED_ARCHIVE -> lifeEnchantedArchive(c, particles, t, n, calm, px, py)
                    AppVisualTheme.MONSOON_HAVELI -> lifeMonsoonHaveli(c, particles, t, n, calm)
                    AppVisualTheme.PARIS_BOOKSHOP -> lifeParisBookshop(c, particles, t, n, calm)
                    AppVisualTheme.SCRIPTORIUM -> lifeScriptorium(c, particles, t, n, calm)
                    AppVisualTheme.ART_DECO_SALON -> lifeArtDecoSalon(c, particles, t, n, calm, px, py)
                    AppVisualTheme.CASTLE_LIBRARY -> lifeCastleLibrary(c, particles, t, n, calm, px, py)
                    AppVisualTheme.MOUNTAIN_CABIN -> lifeMountainCabin(c, particles, t, n, calm)
                    AppVisualTheme.SEASIDE_PORCH -> lifeSeasidePorch(c, particles, t, n, calm)
                    AppVisualTheme.KYOTO_TEA_ROOM -> lifeKyotoTeaRoom(c, particles, t, n, calm)
                    AppVisualTheme.NIGHT_TRAIN -> lifeNightTrain(c, particles, t, n, calm)
                    AppVisualTheme.ANSH_STUDY -> lifeAnshStudy(c, particles, t, n, calm)
                    AppVisualTheme.CLEAN_MODERN,
                    AppVisualTheme.MIDNIGHT,
                    AppVisualTheme.AMOLED_STARS -> Unit
                }
                if (!calm) {
                    translate(left = px, top = py) {
                        drawShaftDust(c, particles, dustCountFor(theme).coerceAtMost(P_ROOM), t, n)
                    }
                }
            }
        }
    )
}

/** Window light: day gold and night blue cross-fade with [n]; sways and breathes slowly. */
private fun DrawScope.drawShafts(c: LifeCache, t: Float, n: Float, calm: Boolean) {
    if (c.shaftLen <= 0f) return
    val breathe = if (calm) 1f else 0.78f + 0.22f * sin(t * 0.13f) + 0.06f * sin(t * 0.41f)
    val sway = if (calm) 0f else sin(t * 0.07f) * 1.6f
    rotate(degrees = sway, pivot = Offset(c.mx, c.my)) {
        val day = c.shaft.dayAlpha * (1f - n) * breathe
        val night = c.shaft.nightAlpha * n * breathe
        if (day > 0.003f) drawPath(c.shaftPath, c.shaftDay, alpha = day.coerceIn(0f, 1f))
        if (night > 0.003f) drawPath(c.shaftPath, c.shaftNight, alpha = night.coerceIn(0f, 1f))
    }
}

/** Dust motes floating along the shafts (bright inside the light), plus a few dim strays. */
private fun DrawScope.drawShaftDust(c: LifeCache, p: LifeParticles, count: Int, t: Float, n: Float) {
    if (c.shaftLen <= 0f) return
    val mote = androidx.compose.ui.graphics.lerp(Color(0xFFFFEBC2), Color(0xFFDCE6FF), n)
    val inShaft = (count * 0.75f).toInt()
    for (i in 0 until count) {
        val sp = p.s[i]
        if (i < inShaft) {
            val u = (p.a[i] + t * 0.006f * sp) % 1f
            val v = p.b[i] + sin(t * 0.3f * sp + p.ph[i]) * 0.04f
            val ex = c.ax + (c.bx - c.ax) * v
            val ey = c.ay + (c.by - c.ay) * v
            val spreadK = 1f + (c.shaft.spread - 1f) * u
            val x = c.mx + (ex - c.mx) * spreadK + c.dirX * c.shaftLen * u + sin(t * 0.5f * sp + p.ph[i]) * 4f * c.dp
            val y = c.my + (ey - c.my) * spreadK + c.dirY * c.shaftLen * u + cos(t * 0.37f * sp + p.ph[i]) * 4f * c.dp
            val tw = 0.45f + 0.55f * abs(sin(t * 0.9f * sp + p.ph[i]))
            val a = 0.62f * sin(u * PI.toFloat()) * tw
            drawCircle(mote.copy(alpha = a.coerceIn(0f, 1f)), radius = (0.8f + 0.9f * p.b[i]) * c.dp, center = Offset(x, y))
        } else {
            val x = ((p.a[i] + t * 0.004f * sp) % 1f) * c.w
            val y = wrap01(p.b[i] - t * 0.003f * sp) * c.h
            drawCircle(mote.copy(alpha = 0.14f), radius = 0.9f * c.dp, center = Offset(x, y))
        }
    }
}

// ---------------------------------------------------------------------------
// Vintage Study: window shafts, desk lamp, turning record glint, swaying ivy, moon at night
// ---------------------------------------------------------------------------

private fun DrawScope.lifeVintageStudy(c: LifeCache, p: LifeParticles, t: Float, n: Float, calm: Boolean) {
    val f = c.fit
    // Moon in the window at night.
    glow(c.cool, f.x(0.12f), f.y(0.14f), 0.10f * f.dw, 0.45f * n)
    // Desk lamp bulb: a steady electric glow with a faint hum.
    val hum = if (calm) 1f else 0.95f + 0.05f * sin(t * 2.1f)
    glow(c.amber, f.x(0.06f), f.y(0.58f), 0.16f * f.dw, (0.22f + 0.5f * n) * hum)
    // Turntable: a highlight glint turning on the record at 33⅓ rpm.
    val cx = f.x(0.90f)
    val cy = f.y(0.66f)
    val r = 0.045f * f.dw
    val angle = if (calm) 30f else (t * 200f) % 360f
    drawArc(
        Color.White.copy(alpha = 0.30f),
        startAngle = angle,
        sweepAngle = 26f,
        useCenter = false,
        topLeft = Offset(cx - r, cy - r * 0.45f),
        size = Size(2f * r, 0.9f * r),
        style = c.stroke15
    )
    drawArc(
        Color.White.copy(alpha = 0.18f),
        startAngle = angle + 180f,
        sweepAngle = 20f,
        useCenter = false,
        topLeft = Offset(cx - r * 0.7f, cy - r * 0.32f),
        size = Size(1.4f * r, 0.63f * r),
        style = c.stroke1
    )
    // Ivy leaves stirring in the draught.
    val ivy = Color(0xFF3F5E2C).copy(alpha = 0.55f - 0.15f * n)
    for (i in 0 until 6) {
        val sway = if (calm) 0f else sin(t * 0.6f + i * 1.1f) * 9f + sin(t * 1.3f + i) * 3f
        leafAt(c, f.x(0.25f) + (i - 2.5f) * 7f * c.dp, f.y(0.05f) + (i % 3) * 8f * c.dp, 7f * c.dp, 160f + i * 14f + sway, ivy)
        leafAt(c, f.x(0.88f) + (i - 2.5f) * 6f * c.dp, f.y(0.15f) + (i % 2) * 9f * c.dp, 7f * c.dp, 190f - i * 12f - sway, ivy)
    }
    // Firelight from the hearth just out of frame (bottom right): a warm, breathing flicker on floor and wall.
    val fire = if (calm) 0.85f else flick(t * 0.6f, 5.3f)
    glow(c.amber, c.w * 1.02f, f.y(0.86f), 0.42f * f.dw, (0.10f + 0.22f * n) * fire)
    glow(c.amber, c.w * 0.98f, f.y(0.70f), 0.20f * f.dw, (0.05f + 0.10f * n) * fire)
    // The long-case clock's brass pendulum (out of frame) throws a slow swinging glint on the wallpaper.
    val swing = if (calm) 0f else sin(t * PI.toFloat() / 2f)
    val gx = f.x(0.52f) + swing * 0.05f * f.dw
    val gy = f.y(0.42f) - swing * swing * 5f * c.dp
    glow(c.amber, gx, gy, 0.05f * f.dw, 0.07f + 0.10f * n)
    if (!calm) {
        // A slow ember of warmth near the lamp.
        val k = abs(sin(t * 0.4f))
        drawSparkle(f.x(0.08f), f.y(0.55f), 3f * c.dp * k, Color(0xFFFFE6A0).copy(alpha = 0.5f * k * n))
    }
}

// ---------------------------------------------------------------------------
// Botanical: roof rays, moon, swinging ferns, swaying fronds, pollen & butterflies / fireflies, dappled floor
// ---------------------------------------------------------------------------

private fun DrawScope.fern(c: LifeCache, x: Float, y: Float, len: Float, swing: Float, color: Color) {
    // Pivot at the hook above the basket; fronds droop below it.
    rotate(degrees = swing, pivot = Offset(x, y - len * 0.9f)) {
        for (k in 0 until 7) {
            val spreadAng = -70f + k * 23f
            leafAt(c, x + (k - 3) * len * 0.06f, y, len * (0.45f + 0.08f * (k % 3)), 180f + spreadAng * 0.8f, color)
        }
    }
}

private fun DrawScope.lifeBotanical(c: LifeCache, p: LifeParticles, t: Float, n: Float, calm: Boolean, px: Float, py: Float) {
    val f = c.fit
    glow(c.cool, f.x(0.57f), f.y(0.05f), 0.12f * f.dw, 0.6f * n)
    val green = Color(0xFF3F6B33).copy(alpha = 0.75f - 0.25f * n)
    val s1 = if (calm) 0f else sin(t * 0.55f) * 2.6f
    val s2 = if (calm) 0f else sin(t * 0.48f + 1.3f) * 2.4f
    fern(c, f.x(0.22f), f.y(0.15f), 0.07f * f.dh, s1, green)
    fern(c, f.x(0.80f), f.y(0.19f), 0.07f * f.dh, s2, green)
    // Side fronds.
    for (i in 0 until 4) {
        val sway = if (calm) 0f else sin(t * 0.7f + i * 0.9f) * 7f
        leafAt(c, f.x(0.03f), f.y(0.55f + i * 0.05f), 0.05f * f.dh, 60f + i * 10f + sway, green)
        leafAt(c, f.x(0.97f), f.y(0.58f + i * 0.05f), 0.05f * f.dh, -60f - i * 10f - sway, green)
    }
    // Dappled light shifting on the floor.
    for (i in 0 until 7) {
        val j = P_ROOM + 40 + i
        val x = f.x(0.30f + 0.55f * p.a[j]) + if (calm) 0f else sin(t * 0.15f + p.ph[j]) * 10f * c.dp
        val y = f.y(0.86f + 0.12f * p.b[j])
        glow(c.white, x, y, 0.06f * f.dw, 0.16f * (1f - n) + 0.05f * n)
    }
    if (calm) return
    translate(left = px, top = py) {
        // Now and then a petal drifts down from the hanging baskets, turning as it falls.
        val petalPeriod = 14f
        val petalCycle = floor(t / petalPeriod)
        val petalLocal = t - petalCycle * petalPeriod
        if (petalLocal < 9f) {
            val u = petalLocal / 9f
            val x = c.w * (0.25f + 0.5f * hash1(petalCycle + 5f)) + sin(t * 1.3f) * 18f * c.dp
            val y = c.h * (0.12f + 0.75f * u)
            val a = 0.8f * sin(u * PI.toFloat()) * (1f - 0.5f * n)
            leafAt(c, x, y, 5f * c.dp, (t * 90f) % 360f, Color(0xFFF2D7E0).copy(alpha = a.coerceIn(0f, 1f)))
        }
        if (n > 0.02f) {
            // Fireflies: wandering, blinking softly.
            for (i in 0 until 30) {
                val j = P_ROOM + i
                val sp = p.s[j]
                val x = c.w * (0.1f + 0.8f * p.a[j]) + sin(t * 0.3f * sp + p.ph[j]) * 0.07f * c.w + sin(t * 0.71f * sp + 2f * p.ph[j]) * 0.03f * c.w
                val y = c.h * (0.15f + 0.75f * p.b[j]) + cos(t * 0.23f * sp + p.ph[j]) * 0.05f * c.h
                val bl = sin(t * 0.9f * sp + p.ph[j])
                val k = ((bl - 0.2f) / 0.8f).coerceIn(0f, 1f)
                val a = k * k * n
                glow(c.firefly, x, y, 10f * c.dp, 0.75f * a)
                drawCircle(Color(0xFFF4FFB0).copy(alpha = a.coerceIn(0f, 1f)), radius = 1.6f * c.dp, center = Offset(x, y))
            }
        }
        if (n < 0.98f) {
            val day = 1f - n
            // Butterflies wandering in the upper and middle room.
            for (i in 0 until 2) {
                val ph = i * 2.4f
                val x = c.w * (0.5f + 0.32f * sin(t * 0.07f + ph) + 0.08f * sin(t * 0.23f + ph))
                val y = c.h * (0.26f + 0.12f * sin(t * 0.11f + ph) + 0.04f * sin(t * 0.5f + ph))
                val flap = 0.25f + 0.75f * abs(sin(t * 7.5f + ph))
                val wing = if (i == 0) Color(0xFFE8913A) else Color(0xFF8EC5FF)
                translate(left = x, top = y) {
                    rotate(degrees = sin(t * 0.4f + ph) * 15f, pivot = Offset.Zero) {
                        scale(scaleX = flap, scaleY = 1f, pivot = Offset.Zero) {
                            drawOval(wing.copy(alpha = 0.85f * day), topLeft = Offset(-7f * c.dp, -6f * c.dp), size = Size(7f * c.dp, 6f * c.dp))
                            drawOval(wing.copy(alpha = 0.85f * day), topLeft = Offset(0f, -6f * c.dp), size = Size(7f * c.dp, 6f * c.dp))
                            drawOval(wing.copy(alpha = 0.7f * day), topLeft = Offset(-5f * c.dp, 0f), size = Size(5f * c.dp, 4.5f * c.dp))
                            drawOval(wing.copy(alpha = 0.7f * day), topLeft = Offset(0f, 0f), size = Size(5f * c.dp, 4.5f * c.dp))
                        }
                        drawLine(Color(0xFF3A2A1A).copy(alpha = 0.8f * day), Offset(0f, -4f * c.dp), Offset(0f, 4f * c.dp), strokeWidth = 1.2f * c.dp)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Grand Library: long shafts with dense dust, banker's lamps, moon, the ladder's passing glint
// ---------------------------------------------------------------------------

private fun DrawScope.lifeGrandLibrary(c: LifeCache, p: LifeParticles, t: Float, n: Float, calm: Boolean) {
    val f = c.fit
    glow(c.cool, f.x(0.88f), f.y(0.13f), 0.10f * f.dw, 0.5f * n)
    val lamps = LIBRARY_LAMPS
    for (i in 0 until 3) {
        val pulse = if (calm) 1f else 0.88f + 0.08f * sin(t * 0.8f + i * 2f) + 0.04f * (vnoise(t * 1.5f + i * 9f) - 0.5f)
        glow(c.warmGreen, f.x(lamps[i * 2]), f.y(lamps[i * 2 + 1]), 0.13f * f.dw, (0.28f + 0.45f * n) * pulse)
    }
    // Patches of window light creeping slowly across the reading tables by day.
    for (i in 0 until 3) {
        val x = f.x(0.30f + 0.18f * i) + if (calm) 0f else sin(t * 0.04f + i * 1.7f) * 14f * c.dp
        glow(c.white, x, f.y(0.88f + 0.02f * (i % 2)), 0.09f * f.dw, 0.12f * (1f - n))
    }
    if (calm) return
    // Every ~32 s a warm glint slides down the ladder rail, as if the ladder rolled a little.
    val period = 32f
    val local = t % period
    if (local < 3f) {
        val u = local / 3f
        val e = sin(u * PI.toFloat())
        val x = f.x(0.14f + 0.10f * u)
        val y = f.y(0.22f + 0.56f * u)
        glow(c.amber, x, y, 18f * c.dp, 0.5f * e)
        drawRoundRect(
            Color(0xFFFFE2A8).copy(alpha = 0.35f * e),
            topLeft = Offset(x - 2f * c.dp, y - 14f * c.dp),
            size = Size(4f * c.dp, 28f * c.dp),
            cornerRadius = CornerRadius(2f * c.dp, 2f * c.dp)
        )
    }
}

// ---------------------------------------------------------------------------
// Enchanted Archive (the showpiece): floating candles, gliding books, starry dome with shooting
// stars, rising gold embers, shimmering floor
// ---------------------------------------------------------------------------

private val LIBRARY_LAMPS = floatArrayOf(0.16f, 0.76f, 0.40f, 0.79f, 0.75f, 0.78f)
private val HAVELI_FLAMES = floatArrayOf(0.10f, 0.62f, 0.82f, 0.57f, 0.72f, 0.68f)
private val SCRIPTORIUM_CANDLES = floatArrayOf(0.10f, 0.40f, 0.18f, 0.57f, 0.95f, 0.52f)
private val DECO_LINES = floatArrayOf(0.22f, 0.36f, 0.64f, 0.78f)
private val BOOK_PERIODS = floatArrayOf(17f, 21f, 26f)
private val PARIS_LAMPS = floatArrayOf(0.42f, 0.275f, 0.58f, 0.27f, 0.74f, 0.275f)

/** Candles painted into the castle library: they get a halo and a flicker. */
private val CASTLE_PAINTED_CANDLES = floatArrayOf(
    0.235f, 0.20f, 0.345f, 0.205f, 0.25f, 0.275f, 0.235f, 0.395f, 0.29f, 0.47f, 0.325f, 0.57f,
    0.38f, 0.12f, 0.49f, 0.18f, 0.566f, 0.06f, 0.668f, 0.153f, 0.786f, 0.04f, 0.785f, 0.28f
)

/** Candles drawn floating in the open air of the castle library, bobbing slowly. */
private val CASTLE_FLOATERS = floatArrayOf(
    0.44f, 0.11f, 0.53f, 0.25f, 0.62f, 0.33f, 0.41f, 0.31f, 0.70f, 0.21f, 0.57f, 0.44f, 0.30f, 0.09f, 0.47f, 0.52f, 0.66f, 0.47f
)
private val CASTLE_LAMPS = floatArrayOf(0.15f, 0.70f, 0.39f, 0.745f, 0.565f, 0.775f)

private val ARCHIVE_CANDLES = floatArrayOf(
    0.12f, 0.06f, 0.24f, 0.10f, 0.15f, 0.17f, 0.30f, 0.20f, 0.82f, 0.07f, 0.72f, 0.11f,
    0.78f, 0.20f, 0.80f, 0.30f, 0.70f, 0.27f, 0.55f, 0.15f, 0.45f, 0.08f, 0.62f, 0.22f,
    0.40f, 0.17f, 0.35f, 0.28f, 0.58f, 0.32f
)

private fun DrawScope.lifeEnchantedArchive(c: LifeCache, p: LifeParticles, t: Float, n: Float, calm: Boolean, px: Float, py: Float) {
    val f = c.fit
    // Starry dome: twinkling stars.
    for (i in 0 until 30) {
        val j = P_ROOM + i
        val x = f.x(0.30f + 0.55f * p.a[j])
        val y = f.y(0.01f + 0.33f * p.b[j])
        val tw = if (calm) 0.6f else 0.3f + 0.7f * abs(sin(t * 0.8f * p.s[j] + p.ph[j]))
        val a = (0.45f + 0.35f * n) * tw
        if (p.s[j] > 1.3f) {
            drawSparkle(x, y, 3.2f * c.dp * tw, Color(0xFFFFF2C8).copy(alpha = a.coerceIn(0f, 1f)))
        } else {
            drawCircle(Color(0xFFFFF2C8).copy(alpha = a.coerceIn(0f, 1f)), radius = 1.1f * c.dp, center = Offset(x, y))
        }
    }
    // Shooting star every ~31 s, from a different spot each time.
    if (!calm) {
        val period = 31f
        val cycle = floor(t / period)
        val local = t - cycle * period
        if (local < 1.1f) {
            val sx = f.x(0.40f + 0.40f * hash1(cycle + 3f))
            val sy = f.y(0.02f + 0.10f * hash1(cycle + 11f))
            val speed = 260f * c.dp
            val hx = sx - local * speed * 0.85f
            val hy = sy + local * speed * 0.5f
            val fade = sin((local / 1.1f) * PI.toFloat())
            for (k in 0 until 8) {
                val k0 = k * 7f * c.dp
                val k1 = (k + 1) * 7f * c.dp
                drawLine(
                    Color(0xFFFFF6DC).copy(alpha = (0.85f * fade * (1f - k / 8f)).coerceIn(0f, 1f)),
                    Offset(hx + k0 * 0.85f, hy - k0 * 0.5f),
                    Offset(hx + k1 * 0.85f, hy - k1 * 0.5f),
                    strokeWidth = (1.8f - k * 0.18f) * c.dp,
                    cap = StrokeCap.Round
                )
            }
            glow(c.white, hx, hy, 6f * c.dp, 0.8f * fade)
        }
    }
    // Floating candles, bobbing at their own pace.
    val candles = ARCHIVE_CANDLES.size / 2
    for (i in 0 until candles) {
        val j = P_ROOM + 30 + i
        val x = f.x(ARCHIVE_CANDLES[i * 2])
        val bob = if (calm) 0f else sin(t * (0.5f + 0.3f * p.s[j]) + p.ph[j]) * (4f + 4f * p.a[j]) * c.dp
        val y = f.y(ARCHIVE_CANDLES[i * 2 + 1]) + bob
        val k = 0.8f + 0.4f * p.b[j]
        drawRoundRect(
            Color(0xFFF3E6CC).copy(alpha = 0.92f),
            topLeft = Offset(x - 2.6f * c.dp * k, y),
            size = Size(5.2f * c.dp * k, 15f * c.dp * k),
            cornerRadius = CornerRadius(1.5f * c.dp, 1.5f * c.dp)
        )
        drawRect(Color.Black.copy(alpha = 0.12f), topLeft = Offset(x + 0.8f * c.dp * k, y), size = Size(1.8f * c.dp * k, 15f * c.dp * k))
        val fl = if (calm) 0.88f else flick(t, p.ph[j] * 3f)
        val sway = if (calm) 0f else sin(t * 1.7f + p.ph[j]) * 6f
        flame(c, x, y - 0.5f * c.dp, 7f * c.dp * k, fl, sway, 1f)
    }
    // Gliding books with flapping pages.
    if (!calm) {
        val periods = BOOK_PERIODS
        for (i in 0 until 3) {
            val local = (t + i * 7.3f) % periods[i]
            if (local < 10f) {
                val u = local / 10f
                val dir = if (i % 2 == 0) 1f else -1f
                val x = if (dir > 0f) -0.12f * c.w + u * 1.24f * c.w else 1.12f * c.w - u * 1.24f * c.w
                val y = c.h * (0.12f + 0.11f * i) + sin(u * 2f * PI.toFloat()) * 22f * c.dp
                val flap = sin(t * 5.5f + i)
                translate(left = x, top = y) {
                    rotate(degrees = cos(u * 2f * PI.toFloat()) * 8f * dir, pivot = Offset.Zero) {
                        drawFlyingBook(c, flap, i)
                    }
                }
            }
        }
    }
    // Shimmering reflections on the floor.
    for (i in 0 until 8) {
        val j = P_ROOM + 50 + i
        val x = f.x(0.15f + 0.7f * p.a[j]) + if (calm) 0f else sin(t * 0.6f + p.ph[j]) * 6f * c.dp
        val y = f.y(0.89f + 0.10f * p.b[j])
        val a = if (calm) 0.12f else 0.06f + 0.16f * abs(sin(t * 0.9f * p.s[j] + p.ph[j]))
        val len = (16f + 20f * p.s[j]) * c.dp
        drawLine(Color(0xFFFFE6A8).copy(alpha = a), Offset(x - len / 2f, y), Offset(x + len / 2f, y), strokeWidth = 1.4f * c.dp, cap = StrokeCap.Round)
    }
    if (calm) return
    // Gold sparkles rising like embers, and soft glowing motes wandering through the air.
    translate(left = px, top = py) {
        for (i in 0 until 12) {
            val j = (i * 9 + 3) % P_COUNT
            val sp = p.s[j]
            val x = c.w * (0.15f + 0.7f * p.a[j]) + sin(t * 0.13f * sp + p.ph[j]) * 0.06f * c.w
            val y = c.h * (0.20f + 0.5f * p.b[j]) + cos(t * 0.11f * sp + p.ph[j]) * 0.04f * c.h
            val pulse = 0.5f + 0.5f * sin(t * 0.7f * sp + p.ph[j])
            glow(c.gold, x, y, 7f * c.dp, 0.22f * pulse)
            drawCircle(Color(0xFFFFF0C8).copy(alpha = (0.5f * pulse).coerceIn(0f, 1f)), radius = 1.1f * c.dp, center = Offset(x, y))
        }
        for (i in 0 until 22) {
            val j = P_ROOM + 58 + (i % 14)
            val sp = p.s[(i * 5) % P_ROOM]
            val rise = (p.b[(i * 3) % P_ROOM] + t * 0.022f * sp) % 1f
            val y = c.h * (1.02f - rise * 0.95f)
            val x = c.w * p.a[(i * 7) % P_ROOM] + sin(t * 0.8f * sp + p.ph[j] + i) * 10f * c.dp
            val life = sin(rise * PI.toFloat())
            val tw = 0.5f + 0.5f * abs(sin(t * 2.2f * sp + i))
            drawSparkle(x, y, 2.6f * c.dp * tw, Color(0xFFFFD98A).copy(alpha = (0.75f * life * tw).coerceIn(0f, 1f)))
        }
    }
}

private fun DrawScope.drawFlyingBook(c: LifeCache, flap: Float, i: Int) {
    val d = c.dp
    val wing = 15f * d
    val lift = 6f * d * flap
    val cover = if (i == 1) Color(0xFF4A2E6E) else Color(0xFF7A3E2E)
    glow(c.gold, 0f, 0f, 26f * d, 0.18f)
    // Left cover.
    c.work.reset()
    c.work.moveTo(0f, 0f)
    c.work.lineTo(-wing, -3f * d - lift)
    c.work.lineTo(-wing, 8f * d - lift)
    c.work.lineTo(0f, 10f * d)
    c.work.close()
    drawPath(c.work, cover.copy(alpha = 0.9f))
    // Right cover.
    c.work.reset()
    c.work.moveTo(0f, 0f)
    c.work.lineTo(wing, -3f * d - lift)
    c.work.lineTo(wing, 8f * d - lift)
    c.work.lineTo(0f, 10f * d)
    c.work.close()
    drawPath(c.work, androidx.compose.ui.graphics.lerp(cover, Color.Black, 0.2f).copy(alpha = 0.9f))
    // Fluttering pages.
    for (k in 1..4) {
        val pk = k / 5f
        val fl = sin(flap * 2f + k) * 3f * d
        drawLine(Color(0xFFF6EEDC).copy(alpha = 0.9f), Offset(0f, 1f * d), Offset(-wing * pk * 0.9f, -2f * d - lift * pk + fl), strokeWidth = 1f * d)
        drawLine(Color(0xFFF6EEDC).copy(alpha = 0.9f), Offset(0f, 1f * d), Offset(wing * pk * 0.9f, -2f * d - lift * pk - fl), strokeWidth = 1f * d)
    }
    drawLine(Color(0xFFE0BC6A), Offset(0f, 0f), Offset(0f, 10f * d), strokeWidth = 1.6f * d)
}

// ---------------------------------------------------------------------------
// Monsoon Haveli: rain in two depths inside the arch, ripples, drips, diya flames, swaying plants,
// soft distant lightning at night
// ---------------------------------------------------------------------------

private fun DrawScope.lifeMonsoonHaveli(c: LifeCache, p: LifeParticles, t: Float, n: Float, calm: Boolean) {
    val f = c.fit
    val left = f.x(0.20f)
    val top = f.y(0.05f)
    val right = f.x(0.88f)
    val bottom = f.y(0.65f)
    val aw = right - left
    val ah = bottom - top
    if (!calm) {
        clipRect(left = left, top = top, right = right, bottom = bottom) {
            // Distant lightning at night: a brief soft brightening, never a white flash.
            val period = 67f
            val local = t % period
            if (n > 0.05f && local < 0.8f) {
                val env = (1f - abs(local - 0.10f) / 0.10f).coerceAtLeast(0f) * 0.7f +
                    (1f - abs(local - 0.38f) / 0.16f).coerceAtLeast(0f)
                drawRect(Color(0xFFCFDCFF).copy(alpha = (0.13f * env * n).coerceIn(0f, 1f)), topLeft = Offset(left, top), size = Size(aw, ah))
            }
            val rain = androidx.compose.ui.graphics.lerp(Color(0xFFE6F0FF), Color(0xFFBFD0FF), n)
            // Sheets of heavier rain sweeping across the courtyard in slow gusts.
            for (k in 0 until 3) {
                val u = wrap01(t * 0.045f + k * 0.37f)
                val sx = left - 0.3f * aw + u * 1.6f * aw
                val gust = 0.5f + 0.5f * sin(t * 0.35f + k * 2.1f)
                drawLine(
                    rain.copy(alpha = ((0.035f + 0.03f * n) * gust).coerceIn(0f, 1f)),
                    Offset(sx, top),
                    Offset(sx - 0.18f * aw, bottom),
                    strokeWidth = 0.16f * aw
                )
            }
            val far = if (n > 0.5f) 40 else 30
            for (i in 0 until far) {
                val j = P_ROOM + i
                val fall = (p.b[j] + t * 0.9f * p.s[j]) % 1f
                val x = left + p.a[j] * aw * 1.1f - fall * 0.06f * aw
                val y = top + fall * ah
                drawLine(rain.copy(alpha = 0.16f + 0.08f * n), Offset(x, y), Offset(x - 2.5f * c.dp, y + 9f * c.dp), strokeWidth = 0.8f * c.dp)
            }
            val near = if (n > 0.5f) 26 else 18
            for (i in 0 until near) {
                val j = (i * 3 + 1) % P_ROOM
                val fall = (p.a[j] + t * 1.6f * p.s[j]) % 1f
                val x = left + p.b[j] * aw * 1.12f - fall * 0.1f * aw
                val y = top + fall * ah
                drawLine(rain.copy(alpha = 0.26f + 0.10f * n), Offset(x, y), Offset(x - 5f * c.dp, y + 19f * c.dp), strokeWidth = 1.2f * c.dp)
            }
        }
        // Ripples on the courtyard water.
        for (i in 0 until 8) {
            val period = 1.6f + 0.5f * (i % 3)
            val tt = t + i * 0.37f
            val cycle = floor(tt / period)
            val u = (tt - cycle * period) / period
            val x = f.x(0.25f + 0.58f * hash1(cycle * 3f + i))
            val y = f.y(0.56f + 0.11f * hash1(cycle * 5f + i + 2f))
            val r = (3f + 15f * u) * c.dp
            drawOval(
                Color.White.copy(alpha = (0.38f * (1f - u)).coerceIn(0f, 1f)),
                topLeft = Offset(x - r, y - r * 0.32f),
                size = Size(2f * r, 0.64f * r),
                style = c.stroke1
            )
        }
        // Drips from the arch edge.
        for (i in 0 until 6) {
            val local = (t * 0.7f + i * 0.37f) % 1.6f
            if (local < 0.8f) {
                val u = local / 0.8f
                val x = f.x(0.26f + 0.11f * i + 0.02f * hash1(i.toFloat()))
                val y = f.y(0.07f) + u * u * 0.12f * f.dh
                drawOval(
                    Color(0xFFDDEBFF).copy(alpha = 0.55f * (1f - u * 0.5f)),
                    topLeft = Offset(x - 1.2f * c.dp, y - 3f * c.dp),
                    size = Size(2.4f * c.dp, 4.5f * c.dp)
                )
            }
        }
    }
    // The brass lantern hanging in the arch sways a little in the wet wind.
    val lanternAngle = if (calm) 0f else (sin(t * 0.9f) * 4f + sin(t * 2.1f) * 1f) * PI.toFloat() / 180f
    val lanternLen = 0.13f * f.dh
    val lx = f.x(0.60f) + sin(lanternAngle) * lanternLen
    val ly = f.y(0.02f) + cos(lanternAngle) * lanternLen
    val lf = if (calm) 0.88f else flick(t, 9.1f)
    glow(c.amber, lx, ly, 0.09f * f.dw, (0.22f + 0.45f * n) * lf)
    glow(c.amber, lx, ly, 0.025f * f.dw, (0.35f + 0.4f * n) * lf)
    // Diya and lamp flames.
    val flames = HAVELI_FLAMES
    for (i in 0 until 3) {
        val fl = if (calm) 0.88f else flick(t, i * 4.1f)
        val sway = if (calm) 0f else sin(t * 1.9f + i) * 5f
        flame(c, f.x(flames[i * 2]), f.y(flames[i * 2 + 1]), 0.012f * f.dh, fl, sway, 0.8f + 0.2f * n)
    }
    // Plants at the sides bending in the wind.
    val leafC = Color(0xFF2F5A2A).copy(alpha = 0.7f - 0.2f * n)
    for (i in 0 until 5) {
        val gust = if (calm) 0f else sin(t * 0.9f + i * 0.7f) * 10f + sin(t * 2.3f + i) * 3f
        leafAt(c, f.x(0.05f), f.y(0.72f + i * 0.03f), 0.045f * f.dh, 55f + i * 12f + gust, leafC)
        leafAt(c, f.x(0.95f), f.y(0.74f + i * 0.03f), 0.045f * f.dh, -55f - i * 12f + gust, leafC)
    }
}

// ---------------------------------------------------------------------------
// Paris Bookshop: string lights, river shimmer, city lights, a passing bird, coffee steam, lamp
// ---------------------------------------------------------------------------

private fun DrawScope.lifeParisBookshop(c: LifeCache, p: LifeParticles, t: Float, n: Float, calm: Boolean) {
    val f = c.fit
    // String lights along the top of the window.
    for (i in 0 until 10) {
        val u = i / 9f
        val x = f.x(0.30f + 0.60f * u)
        val y = f.y(0.06f) + 4f * u * (1f - u) * 0.02f * f.dh
        val tw = if (calm) 0.9f else 0.6f + 0.4f * abs(sin(t * 1.1f + i * 1.7f))
        glow(c.amber, x, y, 14f * c.dp, (0.35f + 0.4f * n) * tw)
        drawCircle(Color(0xFFFFF1CF).copy(alpha = (0.75f + 0.25f * n) * tw), radius = 2f * c.dp, center = Offset(x, y))
    }
    // Table lamp.
    glow(c.amber, f.x(0.88f), f.y(0.55f), 0.13f * f.dw, 0.25f + 0.45f * n)
    // Sunlight patches on the floor by day.
    for (i in 0 until 3) {
        glow(c.white, f.x(0.42f + 0.14f * i), f.y(0.88f + 0.03f * (i % 2)), 0.08f * f.dw, 0.14f * (1f - n))
    }
    // River shimmer in the window.
    for (i in 0 until 14) {
        val j = P_ROOM + i
        val x = f.x(0.32f + 0.49f * p.a[j])
        val y = f.y(0.32f + 0.06f * p.b[j])
        val k = if (calm) 0.3f else abs(sin(t * 1.7f * p.s[j] + p.ph[j]))
        val a = k * k * k * (0.55f - 0.2f * n)
        val len = (6f + 6f * p.s[j]) * c.dp
        drawLine(Color.White.copy(alpha = a.coerceIn(0f, 1f)), Offset(x - len / 2f, y), Offset(x + len / 2f, y), strokeWidth = 1.2f * c.dp, cap = StrokeCap.Round)
    }
    // City lights at night.
    if (n > 0.02f) {
        for (i in 0 until 18) {
            val j = P_ROOM + 20 + i
            val x = f.x(0.33f + 0.47f * p.a[j])
            val y = f.y(0.18f + 0.13f * p.b[j])
            val tw = if (calm) 0.8f else 0.5f + 0.5f * abs(sin(t * 0.7f * p.s[j] + p.ph[j]))
            drawCircle(Color(0xFFFFE2A0).copy(alpha = (0.8f * tw * n).coerceIn(0f, 1f)), radius = 1.2f * c.dp, center = Offset(x, y))
        }
    }
    // Street lamps along the bridge, flickering gently (lit at night, faint by day).
    for (i in 0 until 3) {
        val x = f.x(PARIS_LAMPS[i * 2])
        val y = f.y(PARIS_LAMPS[i * 2 + 1])
        val fl = if (calm) 0.9f else 0.86f + 0.1f * sin(t * 3.1f + i * 2.3f) + 0.06f * (vnoise(t * 2.2f + i * 5f) - 0.5f)
        glow(c.amber, x, y, 10f * c.dp, (0.06f + 0.55f * n) * fl)
        drawCircle(Color(0xFFFFF0C8).copy(alpha = ((0.15f + 0.75f * n) * fl).coerceIn(0f, 1f)), radius = 1.3f * c.dp, center = Offset(x, y))
    }
    if (calm) return
    // Passers-by strolling along the quay outside the window.
    val walkPeriod = 26f
    val walkCycle = floor(t / walkPeriod)
    val walkLocal = t - walkCycle * walkPeriod
    if (walkLocal < 14f) {
        val u = walkLocal / 14f
        val leftward = hash1(walkCycle + 2f) > 0.5f
        val x0 = f.x(0.30f)
        val x1 = f.x(0.83f)
        val x = if (leftward) x1 - u * (x1 - x0) else x0 + u * (x1 - x0)
        val y = f.y(0.392f) - abs(sin(t * 6f)) * 0.6f * c.dp
        val figure = Color(0xFF1E1A18).copy(alpha = 0.42f)
        clipRect(left = x0, top = f.y(0.06f), right = x1, bottom = f.y(0.40f)) {
            drawRoundRect(figure, topLeft = Offset(x - 1.8f * c.dp, y - 9f * c.dp), size = Size(3.6f * c.dp, 9f * c.dp), cornerRadius = CornerRadius(1.2f * c.dp, 1.2f * c.dp))
            drawCircle(figure, radius = 1.7f * c.dp, center = Offset(x, y - 10.6f * c.dp))
            if (n > 0.5f) {
                // An umbrella against the evening drizzle.
                drawArc(figure, startAngle = 180f, sweepAngle = 180f, useCenter = true, topLeft = Offset(x - 5f * c.dp, y - 15f * c.dp), size = Size(10f * c.dp, 6f * c.dp))
            }
        }
    }
    // A small bird crossing the window by day.
    val period = 23f
    val local = t % period
    if (local < 6f && n < 0.95f) {
        val u = local / 6f
        val x = f.x(0.30f) + u * (f.x(0.83f) - f.x(0.30f))
        val y = f.y(0.13f) + sin(local * 1.3f) * 8f * c.dp
        val wing = sin(t * 11f) * 4f * c.dp
        clipRect(left = f.x(0.30f), top = f.y(0.06f), right = f.x(0.83f), bottom = f.y(0.40f)) {
            c.work.reset()
            c.work.moveTo(x - 6f * c.dp, y - wing)
            c.work.lifeQuad(x - 6f * c.dp, y - wing, x - 3f * c.dp, y - 2f * c.dp, x, y)
            c.work.lifeQuad(x, y, x + 3f * c.dp, y - 2f * c.dp, x + 6f * c.dp, y - wing)
            drawPath(c.work, Color(0xFF2A2A2A).copy(alpha = 0.6f * (1f - n)), style = c.stroke15)
        }
    }
    // Steam curling up from the coffee cup.
    val cx = f.x(0.86f)
    val cy = f.y(0.60f)
    for (i in 0 until 3) {
        val u = (t * 0.22f + i / 3f) % 1f
        val h = 0.06f * f.dh
        val base = cy - u * 0.025f * f.dh
        val s1 = sin(t * 1.1f + i * 2f) * 5f * c.dp
        c.work.reset()
        c.work.moveTo(cx + (i - 1) * 4f * c.dp, base)
        c.work.cubicTo(cx + s1, base - h * 0.33f, cx - s1, base - h * 0.66f, cx + s1 * 0.6f, base - h)
        drawPath(c.work, Color.White.copy(alpha = (0.32f * sin(u * PI.toFloat())).coerceIn(0f, 1f)), style = c.stroke2)
    }
}

/** Quadratic curve (x0, y0) → control (qx, qy) → (x1, y1), written as the equivalent cubic. */
private fun Path.lifeQuad(x0: Float, y0: Float, qx: Float, qy: Float, x1: Float, y1: Float) {
    cubicTo(
        x0 + 2f / 3f * (qx - x0), y0 + 2f / 3f * (qy - y0),
        x1 + 2f / 3f * (qx - x1), y1 + 2f / 3f * (qy - y1),
        x1, y1
    )
}

// ---------------------------------------------------------------------------
// Scriptorium: one strong shaft with dense dust, candles with smoke, the quill stirs, ink glints
// ---------------------------------------------------------------------------

private fun DrawScope.lifeScriptorium(c: LifeCache, p: LifeParticles, t: Float, n: Float, calm: Boolean) {
    val f = c.fit
    val candles = SCRIPTORIUM_CANDLES
    for (i in 0 until 3) {
        val x = f.x(candles[i * 2])
        val y = f.y(candles[i * 2 + 1])
        val fl = if (calm) 0.88f else flick(t, i * 2.7f + 1f)
        val sway = if (calm) 0f else sin(t * 1.6f + i * 1.3f) * 6f
        val fh = 0.013f * f.dh
        flame(c, x, y, fh, fl, sway, 0.85f + 0.15f * n)
        glow(c.amber, x, y, 0.12f * f.dw, (0.12f + 0.25f * n) * fl)
        if (!calm) {
            // A thin smoke wisp rising from the flame tip.
            val u = (t * 0.3f + i * 0.33f) % 1f
            val sh = 0.07f * f.dh
            val top = y - fh * 1.1f - u * 0.02f * f.dh
            val s1 = sin(t * 0.9f + i) * 6f * c.dp
            c.work.reset()
            c.work.moveTo(x, top)
            c.work.cubicTo(x + s1, top - sh * 0.35f, x - s1, top - sh * 0.7f, x + s1 * 0.5f, top - sh)
            drawPath(c.work, Color(0xFFD8D0C4).copy(alpha = (0.22f * sin(u * PI.toFloat())).coerceIn(0f, 1f)), style = c.stroke1)
        }
    }
    // The quill stirs in the draught.
    val qx = f.x(0.90f)
    val qy = f.y(0.60f)
    val stir = if (calm) 0f else sin(t * 0.7f) * 3f + sin(t * 1.9f) * 1f
    rotate(degrees = stir, pivot = Offset(qx, qy)) {
        drawLine(Color(0xFFFFF4D8).copy(alpha = 0.28f), Offset(qx, qy), Offset(qx + 0.02f * f.dw, qy - 0.08f * f.dh), strokeWidth = 1.5f * c.dp, cap = StrokeCap.Round)
    }
    if (!calm) {
        // Every so often a page of the open manuscript lifts and turns over.
        val turnPeriod = 22f
        val turnLocal = (t + 6f) % turnPeriod
        if (turnLocal < 2.4f) {
            val u = turnLocal / 2.4f
            val e = u * u * (3f - 2f * u)
            val sx = f.x(0.48f)
            val sy = f.y(0.78f)
            val pw = 0.09f * f.dw
            val ph = 0.06f * f.dh
            val edge = sx + pw * cos(e * PI.toFloat())
            val lift = sin(e * PI.toFloat()) * 0.025f * f.dh
            c.work.reset()
            c.work.moveTo(sx, sy - ph / 2f)
            c.work.lineTo(sx, sy + ph / 2f)
            c.work.lineTo(edge, sy + ph / 2f - lift)
            c.work.lineTo(edge, sy - ph / 2f - lift)
            c.work.close()
            val a = sin(e * PI.toFloat()).coerceAtLeast(0.15f)
            drawPath(c.work, Color(0xFFF3E6C8).copy(alpha = (0.75f * a).coerceIn(0f, 1f)))
            drawPath(c.work, Color(0xFF6E4A22).copy(alpha = (0.35f * a).coerceIn(0f, 1f)), style = c.stroke1)
        }
    }
    // A faint glint on the wet ink.
    val ink = if (calm) 0.4f else abs(sin(t * 0.8f)).let { it * it * it * it }
    glow(c.white, f.x(0.60f), f.y(0.80f), 7f * c.dp, 0.12f + 0.3f * ink)
    drawSparkle(f.x(0.60f), f.y(0.80f), 3.5f * c.dp * ink, Color.White.copy(alpha = 0.55f * ink))
}

// ---------------------------------------------------------------------------
// Art Deco Salon: sweeping gleam on the sunburst, fan lamp, travelling glints on gold lines,
// skyline lights, floor reflections, drifting gold dust
// ---------------------------------------------------------------------------

private fun DrawScope.lifeArtDecoSalon(c: LifeCache, p: LifeParticles, t: Float, n: Float, calm: Boolean, px: Float, py: Float) {
    val f = c.fit
    // A gleam sweeps across the sunburst rays every ~8 s.
    val sx = f.x(0.50f)
    val sy = f.y(0.08f)
    val sweep = if (calm) -1000f else ((t % 8f) / 8f) * 420f - 30f
    for (i in 0 until 24) {
        val ang = i * 15f
        var d = abs(ang - sweep)
        if (d > 180f) d = 360f - d
        val a = 0.6f * exp(-(d / 14f) * (d / 14f))
        if (a > 0.02f) {
            val rad = ang * PI.toFloat() / 180f
            val r0 = 0.02f * f.dw
            val r1 = 0.17f * f.dw
            drawLine(
                Color(0xFFFFE6A0).copy(alpha = a),
                Offset(sx + cos(rad) * r0, sy + sin(rad) * r0),
                Offset(sx + cos(rad) * r1, sy + sin(rad) * r1),
                strokeWidth = 1.6f * c.dp,
                cap = StrokeCap.Round
            )
        }
    }
    glow(c.gold, sx, sy, 0.08f * f.dw, 0.25f + 0.15f * n)
    // Fan lamp.
    glow(c.amber, f.x(0.88f), f.y(0.53f), 0.13f * f.dw, 0.25f + 0.45f * n)
    // The slow shadow of a ceiling fan turning across the upper wall.
    val fanX = f.x(0.50f)
    val fanY = f.y(0.20f)
    val fanAngle = if (calm) 20f else (t * 360f / 14f) % 360f
    val bladeLen = 0.16f * f.dw
    val bladeW = 0.035f * f.dw
    for (k in 0 until 3) {
        rotate(degrees = fanAngle + k * 120f, pivot = Offset(fanX, fanY)) {
            drawOval(Color.Black.copy(alpha = 0.035f + 0.02f * n), topLeft = Offset(fanX, fanY - bladeW * 0.9f), size = Size(bladeLen * 1.08f, bladeW * 1.8f))
            drawOval(Color.Black.copy(alpha = 0.05f + 0.03f * n), topLeft = Offset(fanX, fanY - bladeW / 2f), size = Size(bladeLen, bladeW))
        }
    }
    // The fountain: droplets arcing from the spout, rings glinting in the basin.
    val fx0 = f.x(0.47f)
    val fy0 = f.y(0.535f)
    if (!calm) {
        for (i in 0 until 10) {
            val u = (t * 0.55f + i * 0.1f) % 1f
            val dir = if (i % 2 == 0) 1f else -1f
            val spread = (0.4f + 0.6f * hash1(i * 3.1f)) * 0.05f * f.dw
            val x = fx0 + dir * spread * u
            val y = fy0 - 0.03f * f.dh * u + 0.14f * f.dh * u * u
            drawCircle(Color(0xFFF4F8FF).copy(alpha = (0.55f * (1f - u)).coerceIn(0f, 1f)), radius = 1.1f * c.dp, center = Offset(x, y))
        }
        for (i in 0 until 3) {
            val u = (t * 0.4f + i / 3f) % 1f
            val r = (4f + 18f * u) * c.dp
            drawOval(
                Color.White.copy(alpha = (0.30f * (1f - u)).coerceIn(0f, 1f)),
                topLeft = Offset(fx0 - r, f.y(0.645f) - r * 0.25f),
                size = Size(2f * r, 0.5f * r),
                style = c.stroke1
            )
        }
    }
    glow(c.white, fx0, f.y(0.60f), 0.06f * f.dw, 0.10f + 0.06f * n)
    // Glints travelling down the vertical gold lines.
    val lines = DECO_LINES
    if (!calm) {
        for (i in 0 until 4) {
            val u = (t * 0.15f + i * 0.25f) % 1f
            val x = f.x(lines[i])
            val y = f.y(0.15f + 0.60f * u)
            val e = sin(u * PI.toFloat())
            drawLine(Color(0xFFFFEDB8).copy(alpha = 0.55f * e), Offset(x, y - 14f * c.dp), Offset(x, y + 14f * c.dp), strokeWidth = 1.6f * c.dp, cap = StrokeCap.Round)
            glow(c.gold, x, y, 9f * c.dp, 0.4f * e)
        }
    }
    // Skyline lights at night.
    if (n > 0.02f) {
        for (i in 0 until 16) {
            val j = P_ROOM + i
            val x = f.x(0.752f + 0.066f * p.a[j])
            val y = f.y(0.20f + 0.60f * p.b[j])
            val tw = if (calm) 0.8f else 0.4f + 0.6f * abs(sin(t * 0.6f * p.s[j] + p.ph[j]))
            drawCircle(Color(0xFFFFE2A0).copy(alpha = (0.85f * tw * n).coerceIn(0f, 1f)), radius = 1.1f * c.dp, center = Offset(x, y))
        }
    }
    // Marble floor reflections.
    for (i in 0 until 8) {
        val j = P_ROOM + 20 + i
        val x = f.x(0.15f + 0.7f * p.a[j]) + if (calm) 0f else sin(t * 0.5f + p.ph[j]) * 8f * c.dp
        val y = f.y(0.81f + 0.18f * p.b[j])
        val a = if (calm) 0.10f else 0.05f + 0.15f * abs(sin(t * 0.7f * p.s[j] + p.ph[j]))
        val len = (18f + 24f * p.s[j]) * c.dp
        drawLine(Color(0xFFFFF0C8).copy(alpha = a), Offset(x - len / 2f, y), Offset(x + len / 2f, y), strokeWidth = 1.3f * c.dp, cap = StrokeCap.Round)
    }
    if (calm) return
    // Slow drifting gold dust.
    translate(left = px, top = py) {
        for (i in 0 until 25) {
            val j = P_ROOM + 30 + i
            val x = ((p.a[j] + t * 0.005f * p.s[j]) % 1f) * c.w + sin(t * 0.4f + p.ph[j]) * 8f * c.dp
            val y = ((p.b[j] + t * 0.004f * p.s[j]) % 1f) * c.h
            val tw = 0.4f + 0.6f * abs(sin(t * 1.3f * p.s[j] + p.ph[j]))
            drawCircle(Color(0xFFF8DE92).copy(alpha = 0.45f * tw), radius = 1.1f * c.dp, center = Offset(x, y))
        }
    }
}


// ---------------------------------------------------------------------------
// Castle Library (v2.8.1): floating candles bobbing with flickering flames, banker's lamps, an owl that
// glides past the high windows now and then, dust in the window light by day and candle-lit dust at
// night, and a book on a high shelf that very occasionally nudges itself.
// ---------------------------------------------------------------------------

private fun DrawScope.lifeCastleLibrary(c: LifeCache, p: LifeParticles, t: Float, n: Float, calm: Boolean, px: Float, py: Float) {
    val f = c.fit
    // Moonlight in the tall window at night.
    glow(c.cool, f.x(0.29f), f.y(0.12f), 0.10f * f.dw, 0.35f * n)
    // Halos on the candles in the painting.
    val painted = CASTLE_PAINTED_CANDLES.size / 2
    for (i in 0 until painted) {
        val fl = if (calm) 0.88f else flick(t, i * 1.7f + 0.5f)
        glow(c.amber, f.x(CASTLE_PAINTED_CANDLES[i * 2]), f.y(CASTLE_PAINTED_CANDLES[i * 2 + 1]), 14f * c.dp * fl, (0.16f + 0.18f * n) * fl)
    }
    // Banker's lamps on the reading tables.
    for (i in 0 until 3) {
        val pulse = if (calm) 1f else 0.9f + 0.07f * sin(t * 0.7f + i * 2f)
        glow(c.warmGreen, f.x(CASTLE_LAMPS[i * 2]), f.y(CASTLE_LAMPS[i * 2 + 1]), 0.12f * f.dw, (0.22f + 0.40f * n) * pulse)
    }
    // Floating candles, each bobbing at its own slow pace.
    val floaters = CASTLE_FLOATERS.size / 2
    for (i in 0 until floaters) {
        val j = P_ROOM + 30 + i
        val x = f.x(CASTLE_FLOATERS[i * 2])
        val bob = if (calm) 0f else sin(t * (0.35f + 0.2f * p.s[j]) + p.ph[j]) * (3f + 4f * p.a[j]) * c.dp
        val y = f.y(CASTLE_FLOATERS[i * 2 + 1]) + bob
        val k = 0.7f + 0.35f * p.b[j]
        drawRoundRect(
            Color(0xFFF1E4C6).copy(alpha = 0.92f),
            topLeft = Offset(x - 2.4f * c.dp * k, y),
            size = Size(4.8f * c.dp * k, 14f * c.dp * k),
            cornerRadius = CornerRadius(1.4f * c.dp, 1.4f * c.dp)
        )
        drawRect(Color.Black.copy(alpha = 0.14f), topLeft = Offset(x + 0.7f * c.dp * k, y), size = Size(1.7f * c.dp * k, 14f * c.dp * k))
        // A drip of wax down one side.
        drawRoundRect(
            Color(0xFFFFF6E0).copy(alpha = 0.8f),
            topLeft = Offset(x - 2.4f * c.dp * k, y + 1f * c.dp),
            size = Size(1.2f * c.dp * k, 4.5f * c.dp * k),
            cornerRadius = CornerRadius(0.6f * c.dp, 0.6f * c.dp)
        )
        val fl = if (calm) 0.88f else flick(t, p.ph[j] * 3f + 1f)
        val sway = if (calm) 0f else sin(t * 1.4f + p.ph[j]) * 5f
        flame(c, x, y - 0.5f * c.dp, 6.5f * c.dp * k, fl, sway, 1f)
    }
    if (calm) return
    // An owl glides past the high windows, flapping a few times, then gliding.
    val owlPeriod = 38f
    val owlLocal = (t + 12f) % owlPeriod
    if (owlLocal < 8f) {
        val u = owlLocal / 8f
        val fade = (min(u, 1f - u) / 0.08f).coerceIn(0f, 1f)
        val x = f.x(0.80f - 0.68f * u)
        val y = f.y(0.10f + 0.04f * sin(u * PI.toFloat())) + sin(u * 9f) * 2f * c.dp
        val flapping = u < 0.3f || (u > 0.58f && u < 0.7f)
        val lift = if (flapping) sin(t * 9f) * 4f * c.dp else 1.2f * c.dp
        drawOwlSilhouette(c, x, y, lift, Color(0xFF15110E).copy(alpha = (0.62f + 0.12f * n) * fade))
    }
    // A book on a high shelf nudges out a little and settles back, very occasionally.
    val nudgePeriod = 47f
    val nudgeLocal = (t + 20f) % nudgePeriod
    if (nudgeLocal < 2.6f) {
        val u = nudgeLocal / 2.6f
        val e = sin(u * PI.toFloat())
        val bx = f.x(0.455f)
        val by = f.y(0.245f)
        val bw = (0.011f * f.dw).coerceAtLeast(3f * c.dp)
        val bh = 0.028f * f.dh
        translate(left = 2.5f * c.dp * e, top = 0f) {
            rotate(degrees = -7f * e, pivot = Offset(bx, by)) {
                drawRect(Color(0xFF6E1E28), topLeft = Offset(bx, by - bh), size = Size(bw, bh))
                drawRect(Color(0xFFE2BE6A).copy(alpha = 0.8f), topLeft = Offset(bx, by - bh * 0.82f), size = Size(bw, 0.8f * c.dp))
                drawRect(Color(0xFFE2BE6A).copy(alpha = 0.8f), topLeft = Offset(bx, by - bh * 0.22f), size = Size(bw, 0.8f * c.dp))
                drawRect(Color.Black.copy(alpha = 0.25f), topLeft = Offset(bx + bw * 0.7f, by - bh), size = Size(bw * 0.3f, bh))
            }
        }
        if (u > 0.45f) {
            // A little dust shaken loose.
            val d = (u - 0.45f) / 0.55f
            for (k in 0 until 4) {
                val dx = bx + bw + (k - 1.5f) * 2.2f * c.dp
                val dy = by - bh * 0.5f + d * (10f + 4f * k) * c.dp
                drawCircle(Color(0xFFFFEBC2).copy(alpha = (0.45f * (1f - d)).coerceIn(0f, 1f)), radius = 0.8f * c.dp, center = Offset(dx, dy))
            }
        }
    }
    // Candle-lit dust drifting through the upper air (warmer and brighter at night).
    translate(left = px, top = py) {
        for (i in 0 until 18) {
            val j = P_ROOM + 50 + i
            val sp = p.s[j]
            val x = c.w * (0.2f + 0.6f * p.a[j]) + sin(t * 0.21f * sp + p.ph[j]) * 0.05f * c.w
            val y = c.h * wrap01(p.b[j] * 0.5f + 0.08f - t * 0.004f * sp)
            val tw = 0.5f + 0.5f * sin(t * 1.1f * sp + p.ph[j])
            drawCircle(Color(0xFFFFD99A).copy(alpha = ((0.10f + 0.28f * n) * tw).coerceIn(0f, 1f)), radius = 1f * c.dp, center = Offset(x, y))
        }
    }
}

private fun DrawScope.drawOwlSilhouette(c: LifeCache, x: Float, y: Float, lift: Float, color: Color) {
    val d = c.dp
    translate(left = x, top = y) {
        c.work.reset()
        // Left wing.
        c.work.moveTo(0f, 0f)
        c.work.cubicTo(-5f * d, -3f * d - lift, -10f * d, -2.5f * d - lift, -13f * d, 1f * d - lift * 0.5f)
        c.work.cubicTo(-9f * d, 0.5f * d, -5f * d, 2f * d, 0f, 2f * d)
        c.work.close()
        // Right wing.
        c.work.moveTo(0f, 0f)
        c.work.cubicTo(5f * d, -3f * d - lift, 10f * d, -2.5f * d - lift, 13f * d, 1f * d - lift * 0.5f)
        c.work.cubicTo(9f * d, 0.5f * d, 5f * d, 2f * d, 0f, 2f * d)
        c.work.close()
        drawPath(c.work, color)
        drawOval(color, topLeft = Offset(-2.6f * d, -2.5f * d), size = Size(5.2f * d, 7.5f * d))
        drawCircle(color, radius = 2.2f * d, center = Offset(0f, -3.2f * d))
    }
}

// ---------------------------------------------------------------------------
// v3.1 rooms. Anchors are fractions of the 2:3 painting (window, hearth, sea, garden, lamp); tune them here
// if a painting places its window or lamp elsewhere. Everything uses the preset particles from P_ROOM on.
// ---------------------------------------------------------------------------

/** Mountain Cabin: snow drifting past the window, the hearth's glow breathing, a few embers rising. */
private fun DrawScope.lifeMountainCabin(c: LifeCache, p: LifeParticles, t: Float, n: Float, calm: Boolean) {
    val f = c.fit
    val left = f.x(0.11f)
    val top = f.y(0.08f)
    val right = f.x(0.33f)
    val bottom = f.y(0.56f)
    val aw = right - left
    val ah = bottom - top
    // Snow light at the window: pale by day, moon-blue at night.
    glow(c.cool, (left + right) / 2f, top + ah * 0.45f, 0.15f * f.dw, 0.08f + 0.12f * n)
    if (!calm) {
        val flake = androidx.compose.ui.graphics.lerp(Color.White, Color(0xFFDCE6FF), n)
        clipRect(left = left, top = top, right = right, bottom = bottom) {
            for (i in 0 until 34) {
                val j = P_ROOM + i
                val sp = p.s[j]
                val fall = wrap01(p.b[j] + t * 0.035f * sp)
                val x = left + wrap01(p.a[j] + t * 0.004f + sin(t * 0.4f * sp + p.ph[j]) * 0.03f) * aw
                val y = top + fall * ah
                val r = (0.9f + 1.3f * p.a[(j + 7) % P_COUNT]) * c.dp
                drawCircle(flake.copy(alpha = (0.50f + 0.35f * p.b[j]).coerceIn(0f, 1f)), radius = r, center = Offset(x, y))
            }
        }
    }
    // The hearth at the lower right.
    val hx = f.x(0.93f)
    val hy = f.y(0.73f)
    val fl = if (calm) 0.88f else flick(t, 3.3f)
    glow(c.amber, hx, hy - 0.03f * f.dh, 0.24f * f.dw * (0.92f + 0.08f * fl), (0.18f + 0.30f * n) * fl)
    glow(c.amber, hx, hy, 0.07f * f.dw, (0.30f + 0.30f * n) * fl)
    if (!calm) {
        for (i in 0 until 7) {
            val j = P_ROOM + 40 + i
            val u = wrap01(p.a[j] + t * 0.16f * p.s[j])
            val x = hx + (p.b[j] - 0.5f) * 0.06f * f.dw + sin(t * 1.7f + p.ph[j]) * 4f * c.dp * u
            val y = hy - u * 0.12f * f.dh
            drawCircle(Color(0xFFFFB45A).copy(alpha = (0.75f * (1f - u)).coerceIn(0f, 1f)), radius = 1.1f * c.dp, center = Offset(x, y))
        }
    }
}

/** Seaside Porch: slow swells and glints on the sea, and now and then a breeze of light across the porch. */
private fun DrawScope.lifeSeasidePorch(c: LifeCache, p: LifeParticles, t: Float, n: Float, calm: Boolean) {
    val f = c.fit
    // Open water right of the bougainvillea pot (the flowers cover the sea's left half below y 0.39).
    val seaTop = f.y(0.35f)
    val sh = f.y(0.50f) - seaTop
    val left = f.x(0.16f)
    val aw = f.x(0.32f) - left
    // The moon's path on the water at night.
    glow(c.cool, f.x(0.165f), f.y(0.245f), 0.08f * f.dw, 0.32f * n)
    // The lantern on the railing.
    glow(c.amber, f.x(0.163f), f.y(0.535f), 0.06f * f.dw, 0.38f * n * (if (calm) 0.9f else flick(t, 2.1f)))
    if (calm) return
    val glint = androidx.compose.ui.graphics.lerp(Color(0xFFFFF6DC), Color(0xFFDCE6FF), n)
    for (k in 0 until 4) {
        val u = wrap01(t * 0.025f + k * 0.25f)
        val y = seaTop + u * sh
        val a = 0.10f * sin(u * PI.toFloat()) * (1f - 0.4f * n)
        drawLine(
            glint.copy(alpha = a.coerceIn(0f, 1f)),
            Offset(left, y),
            Offset(left + aw, y + sin(t * 0.3f + k) * 2f * c.dp),
            strokeWidth = (1f + 1.5f * u) * c.dp
        )
    }
    for (i in 0 until 30) {
        val j = P_ROOM + i
        val tw = sin(t * (1.1f + p.s[j]) + p.ph[j])
        if (tw > 0.35f) {
            val k = (tw - 0.35f) / 0.65f
            val x = left + wrap01(p.a[j] + t * 0.003f * p.s[j]) * aw
            val y = seaTop + p.b[j] * sh
            val half = (2f + 4f * p.b[j]) * c.dp
            drawLine(glint.copy(alpha = (0.55f * k).coerceIn(0f, 1f)), Offset(x - half, y), Offset(x + half, y), strokeWidth = 1f * c.dp)
        }
    }
    val local = t % 23f
    if (local < 5f) {
        val u = local / 5f
        val env = sin(u * PI.toFloat())
        val bandW = 0.5f * c.w
        val x = -bandW + u * (c.w + bandW)
        translate(left = x, top = 0f) {
            scale(scaleX = bandW, scaleY = 1f, pivot = Offset.Zero) {
                drawRect(c.band, topLeft = Offset.Zero, size = Size(1f, c.h), alpha = (0.07f * env * (1f - 0.6f * n)).coerceIn(0f, 1f))
            }
        }
    }
}

/** Kyoto Tea Room: fine rain over the garden beyond the screens, a rare ripple, the stone lantern at night. */
private fun DrawScope.lifeKyotoTeaRoom(c: LifeCache, p: LifeParticles, t: Float, n: Float, calm: Boolean) {
    val f = c.fit
    val lf = if (calm) 0.9f else flick(t, 5.7f)
    glow(c.amber, f.x(0.335f), f.y(0.64f), 0.07f * f.dw, 0.42f * n * lf)
    // The stone lantern in the garden.
    glow(c.amber, f.x(0.14f), f.y(0.39f), 0.05f * f.dw, 0.36f * n * lf)
    if (calm) return
    val left = f.x(0.0f)
    val top = f.y(0.04f)
    val right = f.x(0.27f)
    val bottom = f.y(0.74f)
    val aw = right - left
    val ah = bottom - top
    val rain = androidx.compose.ui.graphics.lerp(Color(0xFFEAF2FF), Color(0xFFBFD0FF), n)
    clipRect(left = left, top = top, right = right, bottom = bottom) {
        for (i in 0 until 32) {
            val j = P_ROOM + i
            val fall = wrap01(p.b[j] + t * 0.75f * p.s[j])
            val x = left + p.a[j] * aw
            val y = top + fall * ah
            drawLine(rain.copy(alpha = 0.14f + 0.08f * n), Offset(x, y), Offset(x - 0.6f * c.dp, y + 11f * c.dp), strokeWidth = 0.6f * c.dp)
        }
    }
    val period = 9f
    val cycle = floor(t / period)
    val u = (t - cycle * period) / 2.4f
    if (u < 1.25f) {
        val x = f.x(0.04f + 0.16f * hash1(cycle * 3.1f))
        val y = f.y(0.63f + 0.04f * hash1(cycle * 5.3f + 1f))
        for (ring in 0 until 2) {
            val uu = u - ring * 0.25f
            if (uu > 0f && uu < 1f) {
                val r = (2f + 18f * uu) * c.dp
                drawOval(
                    Color.White.copy(alpha = (0.32f * (1f - uu)).coerceIn(0f, 1f)),
                    topLeft = Offset(x - r, y - r * 0.3f),
                    size = Size(2f * r, 0.6f * r),
                    style = c.stroke1
                )
            }
        }
    }
}

/** Night Train: lights of the night sliding past the window, the reading lamp swaying with the rails. */
private fun DrawScope.lifeNightTrain(c: LifeCache, p: LifeParticles, t: Float, n: Float, calm: Boolean) {
    val f = c.fit
    val sway = if (calm) 0f else (sin(t * 1.3f) * 0.006f + sin(t * 3.1f) * 0.002f) * f.dw
    val lx = f.x(0.24f) + sway
    val ly = f.y(0.60f)
    val hum = if (calm) 1f else 0.94f + 0.06f * sin(t * 2.3f)
    glow(c.amber, lx, ly, 0.20f * f.dw, (0.16f + 0.38f * n) * hum)
    glow(c.amber, lx, ly, 0.04f * f.dw, (0.28f + 0.40f * n) * hum)
    glow(c.amber, f.x(0.81f), f.y(0.25f), 0.09f * f.dw, (0.10f + 0.30f * n) * hum)
    if (calm) return
    val left = f.x(0.0f)
    val top = f.y(0.14f)
    val right = f.x(0.185f)
    val bottom = f.y(0.68f)
    val aw = right - left
    val ah = bottom - top
    val warm = Color(0xFFFFD58A)
    val coolLight = Color(0xFFCFE0FF)
    clipRect(left = left, top = top, right = right, bottom = bottom) {
        for (i in 0 until 10) {
            val j = P_ROOM + i
            val u = wrap01(p.a[j] + t * (0.10f + 0.16f * p.s[j]))
            val len = (0.10f + 0.25f * p.b[j]) * aw
            val x = right + len - u * (aw + 2f * len)
            val y = top + (0.15f + 0.8f * p.b[(j + 11) % P_COUNT]) * ah
            val col = if (i % 3 == 0) coolLight else warm
            val a = (0.18f + 0.36f * n) * (0.6f + 0.4f * p.a[(j + 5) % P_COUNT])
            drawLine(col.copy(alpha = a.coerceIn(0f, 1f)), Offset(x, y), Offset(x + len, y), strokeWidth = (1.2f + 0.8f * p.s[j]) * c.dp, cap = StrokeCap.Round)
        }
        // Now and then a station's platform lights wash past.
        val local = t % 31f
        if (local < 1.6f) {
            val env = sin(local / 1.6f * PI.toFloat())
            drawRect(Color(0xFFFFE2A8).copy(alpha = ((0.05f + 0.06f * n) * env).coerceIn(0f, 1f)), topLeft = Offset(left, top), size = Size(aw, ah))
        }
    }
}

/** Ansh's Study: the desk lamp's glow, breathing very slightly, and a few dust motes turning in its light. */
private fun DrawScope.lifeAnshStudy(c: LifeCache, p: LifeParticles, t: Float, n: Float, calm: Boolean) {
    val f = c.fit
    // The lit underside of the brass desk lamp's shade (left of the desk, above the pencil pot).
    val lx = f.x(0.34f)
    val ly = f.y(0.585f)
    val hum = if (calm) 1f else 0.95f + 0.03f * sin(t * 0.9f) + 0.02f * sin(t * 2.7f)
    glow(c.amber, lx, ly + 0.06f * f.dh, 0.30f * f.dw, (0.12f + 0.30f * n) * hum)
    glow(c.gold, lx, ly, 0.05f * f.dw, (0.28f + 0.40f * n) * hum)
    if (calm) return
    for (i in 0 until 14) {
        val j = P_ROOM + i
        val sp = p.s[j]
        val ang = p.ph[j] + t * 0.05f * sp
        val rad = (0.04f + 0.14f * p.a[j]) * f.dw
        val x = lx + cos(ang) * rad + sin(t * 0.3f * sp + p.ph[j]) * 6f * c.dp
        val y = ly + 0.06f * f.dh + sin(ang * 0.8f) * rad * 0.8f + (wrap01(p.b[j] - t * 0.01f * sp) - 0.5f) * 0.10f * f.dh
        val tw = 0.5f + 0.5f * abs(sin(t * 0.7f * sp + p.ph[j]))
        drawCircle(Color(0xFFFFE8B8).copy(alpha = (0.5f * tw).coerceIn(0f, 1f)), radius = (0.8f + 0.8f * p.b[j]) * c.dp, center = Offset(x, y))
    }
}
