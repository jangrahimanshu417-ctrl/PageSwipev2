package com.pageswipe.app

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.LinearEasing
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
import androidx.compose.runtime.rememberUpdatedState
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
    tour: RoomTourState? = null,
    frame: RoomFrame = RoomFrame.Portrait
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
            val tourX = RoomTourCamera.panX(tt, ts, w, h, calm, frame)
            val tourY = RoomTourCamera.panY(tt, ts, w, h, calm, frame)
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
 * v3.4: a window wider than it is tall shows the room's wide (3:2) painting; on rotation the new painting
 * is decoded off the main thread while the old one stays, then they cross-fade and every anchored effect
 * moves to the new painting's anchors.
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
    if (roomBackdropRes(theme, false) == null) return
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
    // v3.4: which painting shows. [shownWide] follows the window only once the new painting has loaded.
    val wantWide = LocalScreenShape.current.isLandscape
    val shownWideState = remember { mutableStateOf(wantWide) }
    var shownWide by shownWideState
    var readyWide by remember { mutableStateOf<Boolean?>(null) }
    val incoming = remember { Animatable(0f) }
    // v3.5: the room's life and magic fade out with the outgoing painting and back in over the new one,
    // so nothing snaps to the new painting's anchors after the cross-fade.
    val settle = remember { Animatable(1f) }
    LaunchedEffect(wantWide, readyWide) {
        if (wantWide == shownWide || readyWide != wantWide) {
            // Nothing to show yet: the incoming painting waits, invisible, until it has decoded.
            incoming.snapTo(0f)
            return@LaunchedEffect
        }
        incoming.snapTo(0f)
        incoming.animateTo(1f, tween(if (calmMotion) 120 else 320, easing = LinearEasing))
        // The incoming painting becomes the shown one (same keyed composition, so nothing reloads).
        settle.snapTo(0f)
        shownWide = wantWide
        incoming.snapTo(0f)
    }
    LaunchedEffect(shownWide) {
        if (settle.value < 1f) settle.animateTo(1f, tween(if (calmMotion) 150 else 450, easing = LinearEasing))
    }
    val wantWideNow = rememberUpdatedState(wantWide)
    val effectsFade: State<Float> = remember {
        derivedStateOf { if (wantWideNow.value != shownWideState.value) 1f - incoming.value else settle.value }
    }
    val frame = remember(theme, shownWide) { RoomFrame.of(theme, shownWide) }
    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val k = view.depth
                    applyRoomCamera(clock.seconds, tilt, calmMotion, parallaxPx, driftPx, scroll?.shift(scrollMaxPx * k) ?: 0f, k, scrollMaxPx, tour, frame)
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
            // The shown painting first, the incoming one (still transparent until it has decoded) over it.
            // Keyed by orientation so the incoming painting keeps its loaded image when it becomes the shown one.
            val layers = if (wantWide != shownWide) 2 else 1
            for (i in 0 until layers) {
                val w = if (i == 0) shownWide else wantWide
                key(w) {
                    RoomPaintings(
                        theme = theme,
                        wide = w,
                        mix = mix,
                        fade = if (i == 0) null else incoming,
                        onReady = if (i == 0) null else ({ readyWide = w })
                    )
                }
            }
        }
        RoomDepthGrade(palette = palette, modifier = Modifier.fillMaxSize())
        key(theme, calmMotion, frame) {
            RoomLifeLayer(
                theme = theme,
                frame = frame,
                nightMix = mix,
                calm = calmMotion,
                clock = clock,
                tilt = tilt,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val k = view.depth
                        applyRoomCamera(clock.seconds, tilt, calmMotion, parallaxPx, driftPx, scroll?.shift(scrollMaxPx * k) ?: 0f, k, scrollMaxPx, tour, frame)
                        val life = RoomGlass.lifeAlpha(view.glass)
                        // v3.2: in the room view the life shows at full strength.
                        alpha = (life + (1f - life) * (tour?.reveal ?: 0f)) * effectsFade.value
                    }
            )
        }
        // v3.2 Room View: storybook magic in the same camera, composed only while the room view shows.
        // v3.4: never with calm motion (the room view then shows only the room's light).
        if (tour != null && tour.showing && !calmMotion) {
            // Keyed on the room only: a rotation keeps the decoded art and the moment that is playing.
            key(theme) {
                RoomMagicLayer(
                    theme = theme,
                    frame = frame,
                    tour = tour,
                    nightMix = mix,
                    fade = effectsFade,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val k = view.depth
                            applyRoomCamera(clock.seconds, tilt, calmMotion, parallaxPx, driftPx, scroll?.shift(scrollMaxPx * k) ?: 0f, k, scrollMaxPx, tour, frame)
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

/**
 * The day and night paintings of one orientation, cross-faded by [mix] and laid out at their full cover size
 * (Coil decodes them off the main thread). [fade] fades the whole pair in (null = fully shown); [onReady] is
 * called once every painting the current light needs has decoded.
 */
@Composable
private fun RoomPaintings(
    theme: AppVisualTheme,
    wide: Boolean,
    mix: State<Float>,
    fade: Animatable<Float, AnimationVector1D>?,
    onReady: (() -> Unit)?
) {
    val context = LocalContext.current
    val dayRes = roomBackdropFor(theme, false, wide) ?: return
    val nightRes = roomBackdropFor(theme, true, wide) ?: dayRes
    val frame = remember(theme, wide) { RoomFrame.of(theme, wide) }
    val showDay by remember(mix) { derivedStateOf { mix.value < 0.999f } }
    val showNight by remember(mix) { derivedStateOf { mix.value > 0.001f } }
    val dayRequest = remember(dayRes) { ImageRequest.Builder(context).data(dayRes).crossfade(onReady == null).build() }
    val nightRequest = remember(nightRes) { ImageRequest.Builder(context).data(nightRes).crossfade(onReady == null).build() }
    var dayLoaded by remember(dayRes) { mutableStateOf(false) }
    var nightLoaded by remember(nightRes) { mutableStateOf(false) }
    val ready = (!showDay || dayLoaded) && (!showNight || nightLoaded)
    val readyNow by rememberUpdatedState(onReady)
    LaunchedEffect(ready) {
        if (ready) readyNow?.invoke()
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(if (fade != null) Modifier.graphicsLayer { alpha = fade.value } else Modifier)
    ) {
        if (showDay) {
            AsyncImage(
                model = dayRequest,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.roomPaintingBounds(frame),
                onSuccess = { dayLoaded = true }
            )
        }
        if (showNight) {
            AsyncImage(
                model = nightRequest,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .roomPaintingBounds(frame)
                    .graphicsLayer { this.alpha = mix.value.coerceIn(0f, 1f) },
                onSuccess = { nightLoaded = true }
            )
        }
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

/**
 * Cover-fit mapping of the room's painting (2:3 portrait or 3:2 wide, see [RoomFrame]) onto the layer.
 * [x] / [y] map painting fractions to px; [dw] is the size unit (the width a 2:3 crop of the painting would
 * have, i.e. 2/3 of its height), so sizes written for the portrait paintings look the same in the wide ones.
 */
private class Fit(w: Float, h: Float, frame: RoomFrame) {
    val pw = frame.paintW(w, h)
    val ph = frame.paintH(w, h)
    val dw = ph * 2f / 3f
    val dh = ph
    val offX = frame.offX(w, h)
    val offY = frame.offY(w, h)
    fun x(fx: Float): Float = offX + fx * pw
    fun y(fy: Float): Float = offY + fy * ph
}

/** A light shaft from a window edge A→B, cast at [angle] degrees (screen: 0 = right, 90 = down). */
private class ShaftSpec(
    val ax: Float, val ay: Float, val bx: Float, val by: Float,
    val angle: Float, val len: Float, val spread: Float, val panes: Int,
    val dayAlpha: Float, val nightAlpha: Float
) {
    companion object {
        fun of(a: FloatArray): ShaftSpec =
            ShaftSpec(a[0], a[1], a[2], a[3], a[4], a[5], a[6], a[7].toInt(), a[8], a[9])
    }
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

private class LifeCache(val w: Float, val h: Float, val dp: Float, theme: AppVisualTheme, frame: RoomFrame) {
    val fit = Fit(w, h, frame)
    /** The room's anchors for this painting (see lifeAnchorsFor at the end of this file). */
    val a: Array<FloatArray> = lifeAnchorsFor(theme, frame.wide)
    val shaft = ShaftSpec.of(a[0])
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
    frame: RoomFrame,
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
            val c = LifeCache(size.width, size.height, 1.dp.toPx(), theme, frame)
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
                    // v3.4: the retired libraries open the Enchanted Archive's painting, so they get its life.
                    AppVisualTheme.GRAND_LIBRARY,
                    AppVisualTheme.CASTLE_LIBRARY,
                    AppVisualTheme.ENCHANTED_ARCHIVE -> lifeEnchantedArchive(c, particles, t, n, calm, px, py)
                    AppVisualTheme.MONSOON_HAVELI -> lifeMonsoonHaveli(c, particles, t, n, calm)
                    AppVisualTheme.PARIS_BOOKSHOP -> lifeParisBookshop(c, particles, t, n, calm)
                    AppVisualTheme.SCRIPTORIUM -> lifeScriptorium(c, particles, t, n, calm)
                    AppVisualTheme.ART_DECO_SALON -> lifeArtDecoSalon(c, particles, t, n, calm, px, py)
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
    val moon = c.a[VS_MOON]
    val lamp = c.a[VS_LAMP]
    val rec = c.a[VS_RECORD]
    val ivy1 = c.a[VS_IVY1]
    val ivy2 = c.a[VS_IVY2]
    val fireY = c.a[VS_FIREY][0]
    val pend = c.a[VS_PENDULUM]
    val spark = c.a[VS_SPARK]
    // Moon in the window at night.
    glow(c.cool, f.x(moon[0]), f.y(moon[1]), 0.10f * f.dw, 0.45f * n)
    // Desk lamp bulb: a steady electric glow with a faint hum.
    val hum = if (calm) 1f else 0.95f + 0.05f * sin(t * 2.1f)
    glow(c.amber, f.x(lamp[0]), f.y(lamp[1]), 0.16f * f.dw, (0.22f + 0.5f * n) * hum)
    // Turntable: a highlight glint turning on the record at 33⅓ rpm.
    val cx = f.x(rec[0])
    val cy = f.y(rec[1])
    val r = rec[2] * f.dw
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
        leafAt(c, f.x(ivy1[0]) + (i - 2.5f) * 7f * c.dp, f.y(ivy1[1]) + (i % 3) * 8f * c.dp, 7f * c.dp, 160f + i * 14f + sway, ivy)
        leafAt(c, f.x(ivy2[0]) + (i - 2.5f) * 6f * c.dp, f.y(ivy2[1]) + (i % 2) * 9f * c.dp, 7f * c.dp, 190f - i * 12f - sway, ivy)
    }
    // Firelight from the hearth just out of frame (bottom right): a warm, breathing flicker on floor and wall.
    val fire = if (calm) 0.85f else flick(t * 0.6f, 5.3f)
    glow(c.amber, c.w * 1.02f, f.y(fireY), 0.42f * f.dw, (0.10f + 0.22f * n) * fire)
    glow(c.amber, c.w * 0.98f, f.y(fireY - 0.16f), 0.20f * f.dw, (0.05f + 0.10f * n) * fire)
    // The long-case clock's brass pendulum (out of frame) throws a slow swinging glint on the wallpaper.
    val swing = if (calm) 0f else sin(t * PI.toFloat() / 2f)
    val gx = f.x(pend[0]) + swing * 0.05f * f.dw
    val gy = f.y(pend[1]) - swing * swing * 5f * c.dp
    glow(c.amber, gx, gy, 0.05f * f.dw, 0.07f + 0.10f * n)
    if (!calm) {
        // A slow ember of warmth near the lamp.
        val k = abs(sin(t * 0.4f))
        drawSparkle(f.x(spark[0]), f.y(spark[1]), 3f * c.dp * k, Color(0xFFFFE6A0).copy(alpha = 0.5f * k * n))
    }
}

// ---------------------------------------------------------------------------
// Botanical: roof rays, moon, swinging ferns, swaying fronds, pollen & fireflies, dappled floor
// v3.4: the code-drawn butterflies are gone (the owner's rule: no drawn illustration); a painted moth
// visits in the room view instead.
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
    val moon = c.a[BO_MOON]
    val fern1 = c.a[BO_FERN1]
    val fern2 = c.a[BO_FERN2]
    val frond = c.a[BO_FROND]
    val floorA = c.a[BO_FLOOR]
    glow(c.cool, f.x(moon[0]), f.y(moon[1]), 0.12f * f.dw, 0.6f * n)
    val green = Color(0xFF3F6B33).copy(alpha = 0.75f - 0.25f * n)
    val s1 = if (calm) 0f else sin(t * 0.55f) * 2.6f
    val s2 = if (calm) 0f else sin(t * 0.48f + 1.3f) * 2.4f
    fern(c, f.x(fern1[0]), f.y(fern1[1]), 0.07f * f.dh, s1, green)
    fern(c, f.x(fern2[0]), f.y(fern2[1]), 0.07f * f.dh, s2, green)
    // Side fronds.
    for (i in 0 until 4) {
        val sway = if (calm) 0f else sin(t * 0.7f + i * 0.9f) * 7f
        leafAt(c, f.x(frond[0]), f.y(frond[1] + i * 0.05f), 0.05f * f.dh, 60f + i * 10f + sway, green)
        leafAt(c, f.x(frond[2]), f.y(frond[3] + i * 0.05f), 0.05f * f.dh, -60f - i * 10f - sway, green)
    }
    // Dappled light shifting on the floor.
    for (i in 0 until 7) {
        val j = P_ROOM + 40 + i
        val x = f.x(floorA[0] + floorA[1] * p.a[j]) + if (calm) 0f else sin(t * 0.15f + p.ph[j]) * 10f * c.dp
        val y = f.y(floorA[2] + floorA[3] * p.b[j])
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
    }
}

// ---------------------------------------------------------------------------
// Enchanted Archive (the showpiece): the painted candles' halos flicker, the starry dome twinkles with a
// rare shooting star, gold motes rise, the floor shimmers. v3.4: no more code-drawn candles or flying books
// (the painting has its own; painted books fly in the room view).
// ---------------------------------------------------------------------------

private fun DrawScope.lifeEnchantedArchive(c: LifeCache, p: LifeParticles, t: Float, n: Float, calm: Boolean, px: Float, py: Float) {
    val f = c.fit
    val stars = c.a[EA_STARS]
    val shoot = c.a[EA_SHOOT]
    val floorA = c.a[EA_FLOOR]
    val candles = c.a[EA_CANDLES]
    // Starry dome: twinkling stars.
    for (i in 0 until 30) {
        val j = P_ROOM + i
        val x = f.x(stars[0] + stars[1] * p.a[j])
        val y = f.y(stars[2] + stars[3] * p.b[j])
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
            val sx = f.x(shoot[0] + shoot[1] * hash1(cycle + 3f))
            val sy = f.y(shoot[2] + shoot[3] * hash1(cycle + 11f))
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
    // The painted floating candles: a warm halo each, flickering at its own pace.
    val count = candles.size / 2
    for (i in 0 until count) {
        val j = P_ROOM + 30 + i
        val x = f.x(candles[i * 2])
        val y = f.y(candles[i * 2 + 1])
        val fl = if (calm) 0.88f else flick(t, p.ph[j] * 3f)
        glow(c.amber, x, y, 0.045f * f.dw * (0.9f + 0.1f * fl), (0.22f + 0.16f * n) * fl)
        glow(c.gold, x, y, 0.012f * f.dw, 0.45f * fl)
    }
    // Shimmering reflections on the floor.
    for (i in 0 until 8) {
        val j = P_ROOM + 50 + i
        val x = f.x(floorA[0] + floorA[1] * p.a[j]) + if (calm) 0f else sin(t * 0.6f + p.ph[j]) * 6f * c.dp
        val y = f.y(floorA[2] + floorA[3] * p.b[j])
        val a = if (calm) 0.12f else 0.06f + 0.16f * abs(sin(t * 0.9f * p.s[j] + p.ph[j]))
        val len = (16f + 20f * p.s[j]) * c.dp
        drawLine(Color(0xFFFFE6A8).copy(alpha = a), Offset(x - len / 2f, y), Offset(x + len / 2f, y), strokeWidth = 1.4f * c.dp, cap = StrokeCap.Round)
    }
    if (calm) return
    // Gold motes rising slowly, and a few soft glowing ones wandering through the air.
    translate(left = px, top = py) {
        for (i in 0 until 8) {
            val j = (i * 9 + 3) % P_COUNT
            val sp = p.s[j]
            val x = c.w * (0.15f + 0.7f * p.a[j]) + sin(t * 0.13f * sp + p.ph[j]) * 0.06f * c.w
            val y = c.h * (0.20f + 0.5f * p.b[j]) + cos(t * 0.11f * sp + p.ph[j]) * 0.04f * c.h
            val pulse = 0.5f + 0.5f * sin(t * 0.7f * sp + p.ph[j])
            glow(c.gold, x, y, 7f * c.dp, 0.22f * pulse)
            drawCircle(Color(0xFFFFF0C8).copy(alpha = (0.5f * pulse).coerceIn(0f, 1f)), radius = 1.1f * c.dp, center = Offset(x, y))
        }
        for (i in 0 until 12) {
            val j = P_ROOM + 58 + (i % 14)
            val sp = p.s[(i * 5) % P_ROOM]
            val rise = (p.b[(i * 3) % P_ROOM] + t * 0.014f * sp) % 1f
            val y = c.h * (1.02f - rise * 0.95f)
            val x = c.w * p.a[(i * 7) % P_ROOM] + sin(t * 0.5f * sp + p.ph[j] + i) * 10f * c.dp
            val life = sin(rise * PI.toFloat())
            val tw = 0.5f + 0.5f * abs(sin(t * 1.4f * sp + i))
            drawSparkle(x, y, 2.4f * c.dp * tw, Color(0xFFFFD98A).copy(alpha = (0.6f * life * tw).coerceIn(0f, 1f)))
        }
    }
}

// ---------------------------------------------------------------------------
// Monsoon Haveli: rain in two depths inside the arches, ripples, drips, diya flames, swaying plants,
// soft distant lightning at night
// ---------------------------------------------------------------------------

private fun DrawScope.haveliRain(c: LifeCache, p: LifeParticles, t: Float, n: Float, left: Float, top: Float, right: Float, bottom: Float, seed: Int, share: Float) {
    val aw = right - left
    val ah = bottom - top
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
            val u = wrap01(t * 0.045f + k * 0.37f + seed * 0.21f)
            val sx = left - 0.3f * aw + u * 1.6f * aw
            val gust = 0.5f + 0.5f * sin(t * 0.35f + k * 2.1f)
            drawLine(
                rain.copy(alpha = ((0.035f + 0.03f * n) * gust).coerceIn(0f, 1f)),
                Offset(sx, top),
                Offset(sx - 0.18f * aw, bottom),
                strokeWidth = 0.16f * aw
            )
        }
        val far = ((if (n > 0.5f) 40 else 30) * share).toInt()
        for (i in 0 until far) {
            val j = P_ROOM + (i + seed * 17) % 60
            val fall = (p.b[j] + t * 0.9f * p.s[j]) % 1f
            val x = left + p.a[j] * aw * 1.1f - fall * 0.06f * aw
            val y = top + fall * ah
            drawLine(rain.copy(alpha = 0.16f + 0.08f * n), Offset(x, y), Offset(x - 2.5f * c.dp, y + 9f * c.dp), strokeWidth = 0.8f * c.dp)
        }
        val near = ((if (n > 0.5f) 26 else 18) * share).toInt()
        for (i in 0 until near) {
            val j = (i * 3 + 1 + seed * 5) % P_ROOM
            val fall = (p.a[j] + t * 1.6f * p.s[j]) % 1f
            val x = left + p.b[j] * aw * 1.12f - fall * 0.1f * aw
            val y = top + fall * ah
            drawLine(rain.copy(alpha = 0.26f + 0.10f * n), Offset(x, y), Offset(x - 5f * c.dp, y + 19f * c.dp), strokeWidth = 1.2f * c.dp)
        }
    }
}

private fun DrawScope.lifeMonsoonHaveli(c: LifeCache, p: LifeParticles, t: Float, n: Float, calm: Boolean) {
    val f = c.fit
    val r1 = c.a[MH_RAIN1]
    val r2 = c.a[MH_RAIN2]
    val ripple = c.a[MH_RIPPLE]
    val drips = c.a[MH_DRIPS]
    val lan = c.a[MH_LANTERN]
    val wall = c.a[MH_WALLLAMP]
    val flames = c.a[MH_FLAMES]
    val plants = c.a[MH_PLANTS]
    if (!calm) {
        val twoArches = r2[2] > r2[0]
        haveliRain(c, p, t, n, f.x(r1[0]), f.y(r1[1]), f.x(r1[2]), f.y(r1[3]), 0, if (twoArches) 0.7f else 1f)
        if (twoArches) haveliRain(c, p, t, n, f.x(r2[0]), f.y(r2[1]), f.x(r2[2]), f.y(r2[3]), 1, 0.45f)
        // Ripples on the courtyard water.
        for (i in 0 until 8) {
            val period = 1.6f + 0.5f * (i % 3)
            val tt = t + i * 0.37f
            val cycle = floor(tt / period)
            val u = (tt - cycle * period) / period
            val x = f.x(ripple[0] + ripple[1] * hash1(cycle * 3f + i))
            val y = f.y(ripple[2] + ripple[3] * hash1(cycle * 5f + i + 2f))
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
                val x = f.x(drips[0] + drips[2] * i + 0.02f * hash1(i.toFloat()))
                val y = f.y(drips[1]) + u * u * 0.12f * f.dh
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
    val lanternLen = lan[2] * f.dh
    val lx = f.x(lan[0]) + sin(lanternAngle) * lanternLen
    val ly = f.y(lan[1]) + cos(lanternAngle) * lanternLen
    val lf = if (calm) 0.88f else flick(t, 9.1f)
    glow(c.amber, lx, ly, 0.09f * f.dw, (0.22f + 0.45f * n) * lf)
    glow(c.amber, lx, ly, 0.025f * f.dw, (0.35f + 0.4f * n) * lf)
    if (wall[0] >= 0f) {
        val wf = if (calm) 0.88f else flick(t, 4.4f)
        glow(c.amber, f.x(wall[0]), f.y(wall[1]), 0.08f * f.dw, (0.18f + 0.40f * n) * wf)
    }
    // Diya and lamp flames.
    for (i in 0 until 3) {
        val fl = if (calm) 0.88f else flick(t, i * 4.1f)
        val sway = if (calm) 0f else sin(t * 1.9f + i) * 5f
        flame(c, f.x(flames[i * 2]), f.y(flames[i * 2 + 1]), 0.012f * f.dh, fl, sway, 0.8f + 0.2f * n)
    }
    // Plants at the sides bending in the wind.
    val leafC = Color(0xFF2F5A2A).copy(alpha = 0.7f - 0.2f * n)
    for (i in 0 until 5) {
        val gust = if (calm) 0f else sin(t * 0.9f + i * 0.7f) * 10f + sin(t * 2.3f + i) * 3f
        leafAt(c, f.x(plants[0]), f.y(plants[1] + i * 0.03f), 0.045f * f.dh, 55f + i * 12f + gust, leafC)
        leafAt(c, f.x(plants[2]), f.y(plants[3] + i * 0.03f), 0.045f * f.dh, -55f - i * 12f + gust, leafC)
    }
}

// ---------------------------------------------------------------------------
// Paris Bookshop: string lights, river shimmer, city lights, a passing bird, coffee steam, lamp
// ---------------------------------------------------------------------------

private fun DrawScope.lifeParisBookshop(c: LifeCache, p: LifeParticles, t: Float, n: Float, calm: Boolean) {
    val f = c.fit
    val str = c.a[PB_STRING]
    val lamp = c.a[PB_LAMP]
    val sun = c.a[PB_SUN]
    val river = c.a[PB_RIVER]
    val city = c.a[PB_CITY]
    val bl = c.a[PB_BLAMPS]
    val quay = c.a[PB_QUAY]
    val birdY = c.a[PB_BIRDY][0]
    val cup = c.a[PB_CUP]
    // String lights along the top of the window.
    for (i in 0 until 10) {
        val u = i / 9f
        val x = f.x(str[0] + str[1] * u)
        val y = f.y(str[2]) + 4f * u * (1f - u) * 0.02f * f.dh
        val tw = if (calm) 0.9f else 0.6f + 0.4f * abs(sin(t * 1.1f + i * 1.7f))
        glow(c.amber, x, y, 14f * c.dp, (0.35f + 0.4f * n) * tw)
        drawCircle(Color(0xFFFFF1CF).copy(alpha = (0.75f + 0.25f * n) * tw), radius = 2f * c.dp, center = Offset(x, y))
    }
    // Table lamp.
    glow(c.amber, f.x(lamp[0]), f.y(lamp[1]), 0.13f * f.dw, 0.25f + 0.45f * n)
    // Sunlight patches on the floor by day.
    for (i in 0 until 3) {
        glow(c.white, f.x(sun[0] + sun[1] * i), f.y(sun[2] + 0.03f * (i % 2)), 0.08f * f.dw, 0.14f * (1f - n))
    }
    // River shimmer in the window.
    for (i in 0 until 14) {
        val j = P_ROOM + i
        val x = f.x(river[0] + river[1] * p.a[j])
        val y = f.y(river[2] + river[3] * p.b[j])
        val k = if (calm) 0.3f else abs(sin(t * 1.7f * p.s[j] + p.ph[j]))
        val a = k * k * k * (0.55f - 0.2f * n)
        val len = (6f + 6f * p.s[j]) * c.dp
        drawLine(Color.White.copy(alpha = a.coerceIn(0f, 1f)), Offset(x - len / 2f, y), Offset(x + len / 2f, y), strokeWidth = 1.2f * c.dp, cap = StrokeCap.Round)
    }
    // City lights at night.
    if (n > 0.02f) {
        for (i in 0 until 18) {
            val j = P_ROOM + 20 + i
            val x = f.x(city[0] + city[1] * p.a[j])
            val y = f.y(city[2] + city[3] * p.b[j])
            val tw = if (calm) 0.8f else 0.5f + 0.5f * abs(sin(t * 0.7f * p.s[j] + p.ph[j]))
            drawCircle(Color(0xFFFFE2A0).copy(alpha = (0.8f * tw * n).coerceIn(0f, 1f)), radius = 1.2f * c.dp, center = Offset(x, y))
        }
    }
    // Street lamps along the bridge, flickering gently (lit at night, faint by day).
    for (i in 0 until 3) {
        val x = f.x(bl[i * 2])
        val y = f.y(bl[i * 2 + 1])
        val fl = if (calm) 0.9f else 0.86f + 0.1f * sin(t * 3.1f + i * 2.3f) + 0.06f * (vnoise(t * 2.2f + i * 5f) - 0.5f)
        glow(c.amber, x, y, 10f * c.dp, (0.06f + 0.55f * n) * fl)
        drawCircle(Color(0xFFFFF0C8).copy(alpha = ((0.15f + 0.75f * n) * fl).coerceIn(0f, 1f)), radius = 1.3f * c.dp, center = Offset(x, y))
    }
    if (calm) return
    val x0 = f.x(quay[0])
    val x1 = f.x(quay[1])
    val clipTop = f.y(quay[3])
    val clipBottom = f.y(quay[4])
    // Passers-by strolling along the quay outside the window.
    val walkPeriod = 26f
    val walkCycle = floor(t / walkPeriod)
    val walkLocal = t - walkCycle * walkPeriod
    if (walkLocal < 14f) {
        val u = walkLocal / 14f
        val leftward = hash1(walkCycle + 2f) > 0.5f
        val x = if (leftward) x1 - u * (x1 - x0) else x0 + u * (x1 - x0)
        val y = f.y(quay[2]) - abs(sin(t * 6f)) * 0.6f * c.dp
        val figure = Color(0xFF1E1A18).copy(alpha = 0.42f)
        clipRect(left = x0, top = clipTop, right = x1, bottom = clipBottom) {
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
        val x = x0 + u * (x1 - x0)
        val y = f.y(birdY) + sin(local * 1.3f) * 8f * c.dp
        val wing = sin(t * 11f) * 4f * c.dp
        clipRect(left = x0, top = clipTop, right = x1, bottom = clipBottom) {
            c.work.reset()
            c.work.moveTo(x - 6f * c.dp, y - wing)
            c.work.lifeQuad(x - 6f * c.dp, y - wing, x - 3f * c.dp, y - 2f * c.dp, x, y)
            c.work.lifeQuad(x, y, x + 3f * c.dp, y - 2f * c.dp, x + 6f * c.dp, y - wing)
            drawPath(c.work, Color(0xFF2A2A2A).copy(alpha = 0.6f * (1f - n)), style = c.stroke15)
        }
    }
    // Steam curling up from the coffee cup.
    val cx = f.x(cup[0])
    val cy = f.y(cup[1])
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
    val candles = c.a[SC_CANDLES]
    val quill = c.a[SC_QUILL]
    val page = c.a[SC_PAGE]
    val ink = c.a[SC_INK]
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
    val qx = f.x(quill[0])
    val qy = f.y(quill[1])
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
            val sx = f.x(page[0])
            val sy = f.y(page[1])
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
    val inkK = if (calm) 0.4f else abs(sin(t * 0.8f)).let { it * it * it * it }
    glow(c.white, f.x(ink[0]), f.y(ink[1]), 7f * c.dp, 0.12f + 0.3f * inkK)
    drawSparkle(f.x(ink[0]), f.y(ink[1]), 3.5f * c.dp * inkK, Color.White.copy(alpha = 0.55f * inkK))
}

// ---------------------------------------------------------------------------
// Art Deco Salon: sweeping gleam on the sunburst, fan lamp, travelling glints on gold lines,
// skyline lights, floor reflections, drifting gold dust
// ---------------------------------------------------------------------------

private fun DrawScope.lifeArtDecoSalon(c: LifeCache, p: LifeParticles, t: Float, n: Float, calm: Boolean, px: Float, py: Float) {
    val f = c.fit
    val sun = c.a[AD_SUN]
    val lamp = c.a[AD_LAMP]
    val fan = c.a[AD_FAN]
    val ft = c.a[AD_FOUNTAIN]
    val lines = c.a[AD_LINES]
    val sky = c.a[AD_SKY]
    val floorA = c.a[AD_FLOOR]
    // A gleam sweeps across the sunburst rays every ~8 s.
    val sx = f.x(sun[0])
    val sy = f.y(sun[1])
    val sweep = if (calm) -1000f else ((t % 8f) / 8f) * 420f - 30f
    for (i in 0 until 24) {
        val ang = i * 15f
        var d = abs(ang - sweep)
        if (d > 180f) d = 360f - d
        val a = 0.6f * exp(-(d / 14f) * (d / 14f))
        if (a > 0.02f) {
            val rad = ang * PI.toFloat() / 180f
            val r0 = sun[2] * f.dw
            val r1 = sun[3] * f.dw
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
    glow(c.amber, f.x(lamp[0]), f.y(lamp[1]), 0.13f * f.dw, 0.25f + 0.45f * n)
    // The slow shadow of a ceiling fan turning across the upper wall.
    val fanX = f.x(fan[0])
    val fanY = f.y(fan[1])
    val fanAngle = if (calm) 20f else (t * 360f / 14f) % 360f
    val bladeLen = fan[2] * f.dw
    val bladeW = 0.035f * f.dw
    for (k in 0 until 3) {
        rotate(degrees = fanAngle + k * 120f, pivot = Offset(fanX, fanY)) {
            drawOval(Color.Black.copy(alpha = 0.035f + 0.02f * n), topLeft = Offset(fanX, fanY - bladeW * 0.9f), size = Size(bladeLen * 1.08f, bladeW * 1.8f))
            drawOval(Color.Black.copy(alpha = 0.05f + 0.03f * n), topLeft = Offset(fanX, fanY - bladeW / 2f), size = Size(bladeLen, bladeW))
        }
    }
    // The fountain: droplets arcing from the spout, rings glinting in the basin.
    val fx0 = f.x(ft[0])
    val fy0 = f.y(ft[1])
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
                topLeft = Offset(fx0 - r, f.y(ft[2]) - r * 0.25f),
                size = Size(2f * r, 0.5f * r),
                style = c.stroke1
            )
        }
    }
    glow(c.white, fx0, f.y(ft[3]), 0.06f * f.dw, 0.10f + 0.06f * n)
    // Glints travelling down the vertical gold lines.
    if (!calm) {
        for (i in 0 until 4) {
            val u = (t * 0.15f + i * 0.25f) % 1f
            val x = f.x(lines[i])
            val y = f.y(lines[4] + lines[5] * u)
            val e = sin(u * PI.toFloat())
            drawLine(Color(0xFFFFEDB8).copy(alpha = 0.55f * e), Offset(x, y - 14f * c.dp), Offset(x, y + 14f * c.dp), strokeWidth = 1.6f * c.dp, cap = StrokeCap.Round)
            glow(c.gold, x, y, 9f * c.dp, 0.4f * e)
        }
    }
    // Skyline lights at night.
    if (n > 0.02f) {
        for (i in 0 until 16) {
            val j = P_ROOM + i
            val x = f.x(sky[0] + sky[1] * p.a[j])
            val y = f.y(sky[2] + sky[3] * p.b[j])
            val tw = if (calm) 0.8f else 0.4f + 0.6f * abs(sin(t * 0.6f * p.s[j] + p.ph[j]))
            drawCircle(Color(0xFFFFE2A0).copy(alpha = (0.85f * tw * n).coerceIn(0f, 1f)), radius = 1.1f * c.dp, center = Offset(x, y))
        }
    }
    // Marble floor reflections.
    for (i in 0 until 8) {
        val j = P_ROOM + 20 + i
        val x = f.x(floorA[0] + floorA[1] * p.a[j]) + if (calm) 0f else sin(t * 0.5f + p.ph[j]) * 8f * c.dp
        val y = f.y(floorA[2] + floorA[3] * p.b[j])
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
// v3.1 rooms. Anchors come from lifeAnchorsFor (portrait and wide paintings). Everything uses the preset
// particles from P_ROOM on.
// ---------------------------------------------------------------------------

/**
 * Mountain Cabin: snow drifting past the window, the hearth's glow breathing, a few embers rising.
 * v3.4: the snow falls only on the glass: the window is two rects (the panes above the vase of flowers, and
 * the strip of glass beside it), so no flake ever crosses the flowers.
 */
private fun DrawScope.lifeMountainCabin(c: LifeCache, p: LifeParticles, t: Float, n: Float, calm: Boolean) {
    val f = c.fit
    val s1 = c.a[MC_SNOW1]
    val s2 = c.a[MC_SNOW2]
    val hearth = c.a[MC_HEARTH]
    val left = f.x(s1[0])
    val top = f.y(s1[1])
    val right = f.x(s1[2])
    val bottom = f.y(s2[3])
    val aw = right - left
    val ah = bottom - top
    // Snow light at the window: pale by day, moon-blue at night.
    glow(c.cool, (left + right) / 2f, top + ah * 0.45f, 0.15f * f.dw, 0.08f + 0.12f * n)
    if (!calm) {
        val flake = androidx.compose.ui.graphics.lerp(Color.White, Color(0xFFDCE6FF), n)
        clipRect(left = left, top = top, right = right, bottom = f.y(s1[3])) {
            snowFlakes(c, p, t, flake, left, top, aw, ah)
        }
        clipRect(left = f.x(s2[0]), top = f.y(s2[1]), right = f.x(s2[2]), bottom = bottom) {
            snowFlakes(c, p, t, flake, left, top, aw, ah)
        }
    }
    // The hearth.
    val hx = f.x(hearth[0])
    val hy = f.y(hearth[1])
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

/** The cabin's flakes over the whole window box; the caller clips them to one pane of glass. */
private fun DrawScope.snowFlakes(c: LifeCache, p: LifeParticles, t: Float, flake: Color, left: Float, top: Float, aw: Float, ah: Float) {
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

/** Seaside Porch: slow swells and glints on the sea, and now and then a breeze of light across the porch. */
private fun DrawScope.lifeSeasidePorch(c: LifeCache, p: LifeParticles, t: Float, n: Float, calm: Boolean) {
    val f = c.fit
    val sea = c.a[SP_SEA]
    val moon = c.a[SP_MOON]
    val lan = c.a[SP_LANTERN]
    // Open water beside the bougainvillea.
    val seaTop = f.y(sea[1])
    val sh = f.y(sea[3]) - seaTop
    val left = f.x(sea[0])
    val aw = f.x(sea[2]) - left
    // The moon's path on the water at night.
    glow(c.cool, f.x(moon[0]), f.y(moon[1]), 0.08f * f.dw, 0.32f * n)
    // The lantern on the railing.
    glow(c.amber, f.x(lan[0]), f.y(lan[1]), 0.06f * f.dw, 0.38f * n * (if (calm) 0.9f else flick(t, 2.1f)))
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
    val andon = c.a[KT_ANDON]
    val stone = c.a[KT_STONE]
    val rainA = c.a[KT_RAIN]
    val rip = c.a[KT_RIPPLE]
    val lf = if (calm) 0.9f else flick(t, 5.7f)
    glow(c.amber, f.x(andon[0]), f.y(andon[1]), 0.07f * f.dw, 0.42f * n * lf)
    // The stone lantern in the garden.
    glow(c.amber, f.x(stone[0]), f.y(stone[1]), 0.05f * f.dw, 0.36f * n * lf)
    if (calm) return
    val left = f.x(rainA[0])
    val top = f.y(rainA[1])
    val right = f.x(rainA[2])
    val bottom = f.y(rainA[3])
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
        val x = f.x(rip[0] + rip[1] * hash1(cycle * 3.1f))
        val y = f.y(rip[2] + rip[3] * hash1(cycle * 5.3f + 1f))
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
    val lamp = c.a[NT_LAMP]
    val lamp2 = c.a[NT_LAMP2]
    val win = c.a[NT_WIN]
    val sway = if (calm) 0f else (sin(t * 1.3f) * 0.006f + sin(t * 3.1f) * 0.002f) * f.dw
    val lx = f.x(lamp[0]) + sway
    val ly = f.y(lamp[1])
    val hum = if (calm) 1f else 0.94f + 0.06f * sin(t * 2.3f)
    glow(c.amber, lx, ly, 0.20f * f.dw, (0.16f + 0.38f * n) * hum)
    glow(c.amber, lx, ly, 0.04f * f.dw, (0.28f + 0.40f * n) * hum)
    glow(c.amber, f.x(lamp2[0]), f.y(lamp2[1]), 0.09f * f.dw, (0.10f + 0.30f * n) * hum)
    if (calm) return
    val left = f.x(win[0])
    val top = f.y(win[1])
    val right = f.x(win[2])
    val bottom = f.y(win[3])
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
    val lamp = c.a[AS_LAMP]
    // The lit underside of the brass desk lamp's shade.
    val lx = f.x(lamp[0])
    val ly = f.y(lamp[1])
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

// ---------------------------------------------------------------------------
// v3.4 room-life anchors, portrait (2:3) and wide (3:2) paintings. GENERATED from
// working/v34/rooms_work/anchors.py (gen_kotlin.py): edit the anchors there and regenerate.
// Index 0 of every room is its window shaft: ax, ay, bx, by, angle°, length (of painting height),
// spread, panes, day alpha, night alpha.
// ---------------------------------------------------------------------------

private const val VS_MOON = 1
private const val VS_LAMP = 2
private const val VS_RECORD = 3
private const val VS_IVY1 = 4
private const val VS_IVY2 = 5
private const val VS_FIREY = 6
private const val VS_PENDULUM = 7
private const val VS_SPARK = 8
private const val BO_MOON = 1
private const val BO_FERN1 = 2
private const val BO_FERN2 = 3
private const val BO_FROND = 4
private const val BO_FLOOR = 5
private const val EA_STARS = 1
private const val EA_SHOOT = 2
private const val EA_FLOOR = 3
private const val EA_CANDLES = 4
private const val MH_RAIN1 = 1
private const val MH_RAIN2 = 2
private const val MH_RIPPLE = 3
private const val MH_DRIPS = 4
private const val MH_LANTERN = 5
private const val MH_WALLLAMP = 6
private const val MH_FLAMES = 7
private const val MH_PLANTS = 8
private const val PB_STRING = 1
private const val PB_LAMP = 2
private const val PB_SUN = 3
private const val PB_RIVER = 4
private const val PB_CITY = 5
private const val PB_BLAMPS = 6
private const val PB_QUAY = 7
private const val PB_BIRDY = 8
private const val PB_CUP = 9
private const val SC_CANDLES = 1
private const val SC_QUILL = 2
private const val SC_PAGE = 3
private const val SC_INK = 4
private const val AD_SUN = 1
private const val AD_LAMP = 2
private const val AD_FAN = 3
private const val AD_FOUNTAIN = 4
private const val AD_LINES = 5
private const val AD_SKY = 6
private const val AD_FLOOR = 7
private const val MC_SNOW1 = 1
private const val MC_SNOW2 = 2
private const val MC_HEARTH = 3
private const val SP_SEA = 1
private const val SP_MOON = 2
private const val SP_LANTERN = 3
private const val KT_ANDON = 1
private const val KT_STONE = 2
private const val KT_RAIN = 3
private const val KT_RIPPLE = 4
private const val NT_LAMP = 1
private const val NT_LAMP2 = 2
private const val NT_WIN = 3
private const val AS_LAMP = 1

private fun lifeAnchorsFor(theme: AppVisualTheme, wide: Boolean): Array<FloatArray> = when (theme) {
    AppVisualTheme.VINTAGE_STUDY -> if (wide) {
        arrayOf(
            floatArrayOf(0.262f, 0.07f, 0.262f, 0.58f, 38.0f, 0.72f, 1.4f, 2.0f, 0.2f, 0.11f),
            floatArrayOf(0.237f, 0.115f),
            floatArrayOf(0.323f, 0.57f),
            floatArrayOf(0.8f, 0.605f, 0.022f),
            floatArrayOf(0.305f, 0.04f),
            floatArrayOf(0.745f, 0.17f),
            floatArrayOf(0.86f),
            floatArrayOf(0.58f, 0.36f),
            floatArrayOf(0.33f, 0.55f)
        )
    } else {
        arrayOf(
            floatArrayOf(0.2f, 0.04f, 0.2f, 0.43f, 22.0f, 0.85f, 1.5f, 2.0f, 0.22f, 0.11f),
            floatArrayOf(0.12f, 0.14f),
            floatArrayOf(0.06f, 0.58f),
            floatArrayOf(0.9f, 0.66f, 0.045f),
            floatArrayOf(0.25f, 0.05f),
            floatArrayOf(0.88f, 0.15f),
            floatArrayOf(0.86f),
            floatArrayOf(0.52f, 0.42f),
            floatArrayOf(0.08f, 0.55f)
        )
    }
    AppVisualTheme.BOTANICAL -> if (wide) {
        arrayOf(
            floatArrayOf(0.3f, 0.08f, 0.8f, 0.08f, 98.0f, 0.8f, 1.3f, 4.0f, 0.17f, 0.12f),
            floatArrayOf(0.555f, 0.215f),
            floatArrayOf(0.339f, 0.16f),
            floatArrayOf(0.644f, 0.19f),
            floatArrayOf(0.02f, 0.62f, 0.98f, 0.64f),
            floatArrayOf(0.22f, 0.56f, 0.86f, 0.11f)
        )
    } else {
        arrayOf(
            floatArrayOf(0.38f, 0.1f, 0.78f, 0.1f, 98.0f, 0.8f, 1.3f, 4.0f, 0.17f, 0.12f),
            floatArrayOf(0.57f, 0.05f),
            floatArrayOf(0.22f, 0.15f),
            floatArrayOf(0.8f, 0.19f),
            floatArrayOf(0.03f, 0.55f, 0.97f, 0.58f),
            floatArrayOf(0.3f, 0.55f, 0.86f, 0.12f)
        )
    }
    AppVisualTheme.GRAND_LIBRARY,
    AppVisualTheme.CASTLE_LIBRARY,
    AppVisualTheme.ENCHANTED_ARCHIVE -> if (wide) {
        arrayOf(
            floatArrayOf(0.38f, 0.27f, 0.7f, 0.27f, 96.0f, 0.55f, 1.4f, 2.0f, 0.11f, 0.13f),
            floatArrayOf(0.34f, 0.3f, 0.01f, 0.17f),
            floatArrayOf(0.42f, 0.22f, 0.02f, 0.08f),
            floatArrayOf(0.12f, 0.76f, 0.88f, 0.1f),
            floatArrayOf(0.196f, 0.04f, 0.803f, 0.042f, 0.267f, 0.165f, 0.728f, 0.163f, 0.667f, 0.199f, 0.336f, 0.111f, 0.692f, 0.303f, 0.384f, 0.207f, 0.299f, 0.287f, 0.633f, 0.109f, 0.402f, 0.169f)
        )
    } else {
        arrayOf(
            floatArrayOf(0.42f, 0.3f, 0.72f, 0.3f, 96.0f, 0.55f, 1.4f, 2.0f, 0.11f, 0.13f),
            floatArrayOf(0.3f, 0.55f, 0.01f, 0.33f),
            floatArrayOf(0.4f, 0.4f, 0.02f, 0.1f),
            floatArrayOf(0.15f, 0.7f, 0.89f, 0.1f),
            floatArrayOf(0.12f, 0.06f, 0.24f, 0.1f, 0.15f, 0.17f, 0.3f, 0.2f, 0.82f, 0.07f, 0.72f, 0.11f, 0.78f, 0.2f, 0.8f, 0.3f, 0.7f, 0.27f, 0.55f, 0.15f, 0.45f, 0.08f, 0.62f, 0.22f, 0.4f, 0.17f, 0.35f, 0.28f, 0.58f, 0.32f)
        )
    }
    AppVisualTheme.MONSOON_HAVELI -> if (wide) {
        arrayOf(
            floatArrayOf(0.36f, 0.42f, 0.86f, 0.42f, 92.0f, 0.4f, 1.2f, 3.0f, 0.11f, 0.06f),
            floatArrayOf(0.37f, 0.06f, 0.625f, 0.6f),
            floatArrayOf(0.69f, 0.06f, 0.85f, 0.6f),
            floatArrayOf(0.4f, 0.22f, 0.55f, 0.05f),
            floatArrayOf(0.39f, 0.07f, 0.045f),
            floatArrayOf(0.865f, 0.06f, 0.15f),
            floatArrayOf(0.112f, 0.232f),
            floatArrayOf(0.24f, 0.582f, 0.699f, 0.556f, 0.662f, 0.658f),
            floatArrayOf(0.47f, 0.5f, 0.88f, 0.52f)
        )
    } else {
        arrayOf(
            floatArrayOf(0.28f, 0.4f, 0.82f, 0.4f, 92.0f, 0.45f, 1.2f, 3.0f, 0.11f, 0.06f),
            floatArrayOf(0.2f, 0.05f, 0.88f, 0.65f),
            floatArrayOf(0.0f, 0.0f, 0.0f, 0.0f),
            floatArrayOf(0.25f, 0.58f, 0.56f, 0.11f),
            floatArrayOf(0.26f, 0.07f, 0.11f),
            floatArrayOf(0.6f, 0.02f, 0.13f),
            floatArrayOf(-1.0f, -1.0f),
            floatArrayOf(0.1f, 0.62f, 0.82f, 0.57f, 0.72f, 0.68f),
            floatArrayOf(0.05f, 0.72f, 0.95f, 0.74f)
        )
    }
    AppVisualTheme.PARIS_BOOKSHOP -> if (wide) {
        arrayOf(
            floatArrayOf(0.33f, 0.44f, 0.66f, 0.44f, 118.0f, 0.45f, 1.5f, 3.0f, 0.19f, 0.07f),
            floatArrayOf(0.31f, 0.37f, 0.07f),
            floatArrayOf(0.8f, 0.53f),
            floatArrayOf(0.36f, 0.1f, 0.72f),
            floatArrayOf(0.31f, 0.37f, 0.33f, 0.05f),
            floatArrayOf(0.31f, 0.37f, 0.17f, 0.11f),
            floatArrayOf(0.43f, 0.299f, 0.553f, 0.301f, 0.633f, 0.297f),
            floatArrayOf(0.31f, 0.68f, 0.405f, 0.07f, 0.41f),
            floatArrayOf(0.14f),
            floatArrayOf(0.786f, 0.575f)
        )
    } else {
        arrayOf(
            floatArrayOf(0.32f, 0.36f, 0.82f, 0.36f, 118.0f, 0.6f, 1.5f, 3.0f, 0.19f, 0.07f),
            floatArrayOf(0.3f, 0.6f, 0.06f),
            floatArrayOf(0.88f, 0.55f),
            floatArrayOf(0.42f, 0.14f, 0.88f),
            floatArrayOf(0.32f, 0.49f, 0.32f, 0.06f),
            floatArrayOf(0.33f, 0.47f, 0.18f, 0.13f),
            floatArrayOf(0.42f, 0.275f, 0.58f, 0.27f, 0.74f, 0.275f),
            floatArrayOf(0.3f, 0.83f, 0.392f, 0.06f, 0.4f),
            floatArrayOf(0.13f),
            floatArrayOf(0.86f, 0.6f)
        )
    }
    AppVisualTheme.SCRIPTORIUM -> if (wide) {
        arrayOf(
            floatArrayOf(0.4f, 0.22f, 0.56f, 0.22f, 62.0f, 0.75f, 1.5f, 2.0f, 0.24f, 0.13f),
            floatArrayOf(0.242f, 0.372f, 0.282f, 0.522f, 0.7f, 0.507f),
            floatArrayOf(0.71f, 0.6f),
            floatArrayOf(0.7f, 0.66f),
            floatArrayOf(0.735f, 0.63f)
        )
    } else {
        arrayOf(
            floatArrayOf(0.42f, 0.12f, 0.6f, 0.12f, 58.0f, 0.95f, 1.6f, 1.0f, 0.26f, 0.14f),
            floatArrayOf(0.1f, 0.4f, 0.18f, 0.57f, 0.95f, 0.52f),
            floatArrayOf(0.9f, 0.6f),
            floatArrayOf(0.48f, 0.78f),
            floatArrayOf(0.6f, 0.8f)
        )
    }
    AppVisualTheme.ART_DECO_SALON -> if (wide) {
        arrayOf(
            floatArrayOf(0.86f, 0.12f, 0.86f, 0.76f, 172.0f, 0.5f, 1.3f, 4.0f, 0.15f, 0.03f),
            floatArrayOf(0.5f, 0.06f, 0.02f, 0.17f),
            floatArrayOf(0.825f, 0.515f),
            floatArrayOf(0.36f, 0.2f, 0.12f),
            floatArrayOf(0.5f, 0.5f, 0.6f, 0.56f),
            floatArrayOf(0.15f, 0.29f, 0.72f, 0.95f, 0.15f, 0.6f),
            floatArrayOf(0.86f, 0.06f, 0.25f, 0.3f),
            floatArrayOf(0.12f, 0.76f, 0.8f, 0.18f)
        )
    } else {
        arrayOf(
            floatArrayOf(0.76f, 0.14f, 0.76f, 0.82f, 172.0f, 0.55f, 1.3f, 4.0f, 0.15f, 0.03f),
            floatArrayOf(0.5f, 0.08f, 0.02f, 0.17f),
            floatArrayOf(0.88f, 0.53f),
            floatArrayOf(0.5f, 0.2f, 0.16f),
            floatArrayOf(0.47f, 0.535f, 0.645f, 0.6f),
            floatArrayOf(0.22f, 0.36f, 0.64f, 0.78f, 0.15f, 0.6f),
            floatArrayOf(0.752f, 0.066f, 0.2f, 0.6f),
            floatArrayOf(0.15f, 0.7f, 0.81f, 0.18f)
        )
    }
    AppVisualTheme.MOUNTAIN_CABIN -> if (wide) {
        arrayOf(
            floatArrayOf(0.385f, 0.08f, 0.385f, 0.53f, 25.0f, 0.6f, 1.4f, 3.0f, 0.14f, 0.09f),
            floatArrayOf(0.262f, 0.075f, 0.382f, 0.385f),
            floatArrayOf(0.345f, 0.385f, 0.382f, 0.53f),
            floatArrayOf(0.752f, 0.7f)
        )
    } else {
        arrayOf(
            floatArrayOf(0.33f, 0.1f, 0.33f, 0.54f, 25.0f, 0.62f, 1.4f, 3.0f, 0.14f, 0.09f),
            floatArrayOf(0.095f, 0.065f, 0.325f, 0.405f),
            floatArrayOf(0.255f, 0.405f, 0.325f, 0.555f),
            floatArrayOf(0.93f, 0.73f)
        )
    }
    AppVisualTheme.SEASIDE_PORCH -> if (wide) {
        arrayOf(
            floatArrayOf(0.5f, 0.06f, 0.5f, 0.5f, 22.0f, 0.55f, 1.4f, 2.0f, 0.16f, 0.07f),
            floatArrayOf(0.2f, 0.33f, 0.48f, 0.5f),
            floatArrayOf(0.252f, 0.235f),
            floatArrayOf(0.445f, 0.533f)
        )
    } else {
        arrayOf(
            floatArrayOf(0.34f, 0.06f, 0.34f, 0.5f, 22.0f, 0.65f, 1.4f, 2.0f, 0.16f, 0.07f),
            floatArrayOf(0.16f, 0.35f, 0.32f, 0.5f),
            floatArrayOf(0.165f, 0.245f),
            floatArrayOf(0.163f, 0.535f)
        )
    }
    AppVisualTheme.KYOTO_TEA_ROOM -> if (wide) {
        arrayOf(
            floatArrayOf(0.37f, 0.1f, 0.37f, 0.62f, 22.0f, 0.45f, 1.3f, 3.0f, 0.1f, 0.05f),
            floatArrayOf(0.43f, 0.52f),
            floatArrayOf(0.255f, 0.36f),
            floatArrayOf(0.115f, 0.03f, 0.355f, 0.66f),
            floatArrayOf(0.24f, 0.08f, 0.585f, 0.03f)
        )
    } else {
        arrayOf(
            floatArrayOf(0.29f, 0.08f, 0.29f, 0.68f, 20.0f, 0.55f, 1.3f, 3.0f, 0.1f, 0.05f),
            floatArrayOf(0.335f, 0.64f),
            floatArrayOf(0.14f, 0.39f),
            floatArrayOf(0.0f, 0.04f, 0.27f, 0.74f),
            floatArrayOf(0.04f, 0.16f, 0.63f, 0.04f)
        )
    }
    AppVisualTheme.NIGHT_TRAIN -> if (wide) {
        arrayOf(
            floatArrayOf(0.33f, 0.1f, 0.33f, 0.62f, 14.0f, 0.45f, 1.2f, 3.0f, 0.12f, 0.04f),
            floatArrayOf(0.378f, 0.575f),
            floatArrayOf(0.905f, 0.21f),
            floatArrayOf(0.065f, 0.14f, 0.315f, 0.64f)
        )
    } else {
        arrayOf(
            floatArrayOf(0.19f, 0.16f, 0.19f, 0.66f, 14.0f, 0.45f, 1.2f, 3.0f, 0.12f, 0.04f),
            floatArrayOf(0.24f, 0.6f),
            floatArrayOf(0.81f, 0.25f),
            floatArrayOf(0.0f, 0.14f, 0.185f, 0.68f)
        )
    }
    AppVisualTheme.ANSH_STUDY -> if (wide) {
        arrayOf(
            floatArrayOf(0.57f, 0.06f, 0.57f, 0.44f, 160.0f, 0.5f, 1.4f, 2.0f, 0.16f, 0.06f),
            floatArrayOf(0.433f, 0.558f)
        )
    } else {
        arrayOf(
            floatArrayOf(0.72f, 0.04f, 0.72f, 0.52f, 158.0f, 0.65f, 1.4f, 2.0f, 0.16f, 0.06f),
            floatArrayOf(0.34f, 0.585f)
        )
    }
    AppVisualTheme.CLEAN_MODERN,
    AppVisualTheme.MIDNIGHT,
    AppVisualTheme.AMOLED_STARS -> arrayOf(floatArrayOf(0.5f, 0f, 0.5f, 0f, 90f, 0f, 1f, 1f, 0f, 0f))
}
