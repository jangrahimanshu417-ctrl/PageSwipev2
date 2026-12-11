package com.pageswipe.app

import android.content.Context
import android.content.res.Resources
import android.graphics.BitmapFactory
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sin

// ---------------------------------------------------------------------------
// v3.2 Room View: "let people see the entire room".
//  - Enter: three taps (gaps ≤ 450 ms) on any part of the screen that no child consumed (a root
//    observer on PointerEventPass.Final; buttons, cards, lists, swipes and scrolls never count, nor
//    anything while a dialog, sheet or panel with its own Back is open).
//  - The app's whole UI fades out (graphicsLayer alpha on its root, never recomposed per frame) and
//    stops taking touches; it stays composed, so the same screen and scroll come back on exit.
//  - The painting's camera (RoomLife.applyRoomCamera) blends into a slow ~30 s film drift over the
//    whole 2:3 painting, so the room-life effects stay glued to the paint.
//  - From ~1.5 s, storybook magic blooms: painted sprites (lw_magic_*, lw_star_*, lw_leaf_*,
//    lw_flower_*) on precomputed parametric paths, plus soft code-drawn glow motes, all in ONE Canvas
//    inside the same camera. Sprites are decoded off the main thread; nothing is allocated per frame.
//  - Exit: double-tap (or Back): the magic fades, the camera eases home, the UI fades back in.
//  - Calm motion: no drift; the magic is placed still and only its glow breathes slowly.
// ---------------------------------------------------------------------------

private const val TOUR_OFF = 0
private const val TOUR_IN = 1
private const val TOUR_LEAVING = 2
private const val TOUR_TAP_GAP_MS = 450L
private const val TOUR_PREFS = "leafwhirl_room_view"
private const val TOUR_KEY_HINTS = "return_hint_shown"
private const val TOUR_HINT_TIMES = 3

/** Seconds into the room view at which the storybook magic starts to bloom. */
private const val MAGIC_START = 1.5f
private const val MAGIC_TWO_PI = 6.2831855f

/**
 * Live state of the room view. Everything the drawing needs is read from Float states inside draw /
 * graphicsLayer lambdas; only [showing] is read in composition (it changes twice per visit).
 */
@Stable
class RoomTourState internal constructor(
    private val scope: CoroutineScope,
    private val appContext: Context
) {
    private val stage = mutableIntStateOf(TOUR_OFF)
    internal val timeState = mutableFloatStateOf(0f)
    internal val ui = Animatable(1f)
    internal val camera = Animatable(0f)
    internal val glassK = Animatable(1f)
    internal val magicK = Animatable(1f)
    internal val hint = Animatable(0f)

    /** Set from composition (SideEffect): a painted room on the main screen with nothing over it. */
    internal var available: Boolean = false
    internal var calm: Boolean = false

    /**
     * The window's Back dispatcher: an enabled callback means an in-window sheet, panel or overlay is open
     * (book sheet, reading desk, curate panel, painting viewer…), so taps on it never count.
     */
    internal var backDispatcher: OnBackPressedDispatcher? = null

    private var job: Job? = null
    private var taps = 0
    private var lastTapUp = 0L

    /** True from the third tap until the UI is fully back. */
    val showing: Boolean get() = stage.intValue != TOUR_OFF

    /** Seconds since the room view opened (advances only while it shows and the app is resumed). */
    val seconds: Float get() = timeState.floatValue

    /** Alpha of the app's UI (1 = normal). */
    val uiAlpha: Float get() = ui.value

    /** 0 = normal app, 1 = the UI is gone and the whole room shows. */
    val reveal: Float get() = (1f - ui.value).coerceIn(0f, 1f)

    /** Blend of the painting's camera from its normal framing (0) to the room-view drift (1). */
    val cameraBlend: Float get() = camera.value

    /** Multiplier for the frosted-glass blur of the painting (0 while the room view shows). */
    val glass: Float get() = glassK.value

    /** Multiplier for the magic (fades to 0 on exit). */
    val magic: Float get() = magicK.value

    fun enter() {
        if (stage.intValue != TOUR_OFF || !available) return
        stage.intValue = TOUR_IN
        timeState.floatValue = 0f
        taps = 0
        job?.cancel()
        val calmNow = calm
        job = scope.launch {
            magicK.snapTo(1f)
            hint.snapTo(0f)
            launch { glassK.animateTo(0f, tween(560, easing = LinearEasing)) }
            launch { ui.animateTo(0f, tween(600, easing = FastOutSlowInEasing)) }
            launch {
                delay(600L)
                camera.animateTo(1f, tween(if (calmNow) 400 else 2600, easing = FastOutSlowInEasing))
            }
            launch { showReturnHintIfNew() }
        }
    }

    fun exit() {
        if (stage.intValue != TOUR_IN) return
        stage.intValue = TOUR_LEAVING
        job?.cancel()
        val calmNow = calm
        job = scope.launch {
            val a = launch { hint.animateTo(0f, tween(200)) }
            val b = launch { magicK.animateTo(0f, tween(400, easing = LinearEasing)) }
            val c = launch { camera.animateTo(0f, tween(if (calmNow) 300 else 900, easing = FastOutSlowInEasing)) }
            val d = launch {
                delay(250L)
                ui.animateTo(1f, tween(600, easing = FastOutSlowInEasing))
            }
            a.join()
            b.join()
            c.join()
            d.join()
            stage.intValue = TOUR_OFF
            // The camera is home: the frosted glass can settle back over the painting.
            glassK.animateTo(1f, tween(450, easing = LinearEasing))
        }
    }

    internal fun onRoomTap(downTime: Long, upTime: Long) {
        if (!available || stage.intValue != TOUR_OFF || backDispatcher?.hasEnabledCallbacks() == true) {
            taps = 0
            return
        }
        taps = if (taps > 0 && downTime - lastTapUp <= TOUR_TAP_GAP_MS) taps + 1 else 1
        lastTapUp = upTime
        if (taps >= 3) {
            taps = 0
            enter()
        }
    }

    internal fun breakTaps() {
        taps = 0
    }

    private suspend fun showReturnHintIfNew() {
        val shown = withContext(Dispatchers.IO) {
            try {
                val prefs = appContext.getSharedPreferences(TOUR_PREFS, Context.MODE_PRIVATE)
                val n = prefs.getInt(TOUR_KEY_HINTS, 0)
                if (n < TOUR_HINT_TIMES) prefs.edit().putInt(TOUR_KEY_HINTS, n + 1).apply()
                n
            } catch (e: Exception) {
                TOUR_HINT_TIMES
            }
        }
        if (shown >= TOUR_HINT_TIMES) return
        delay(650L)
        hint.animateTo(1f, tween(450, easing = FastOutSlowInEasing))
        delay(2500L)
        hint.animateTo(0f, tween(600, easing = FastOutSlowInEasing))
    }
}

/**
 * The room view for the main screen. [available]: a painted room is showing on the main screen and nothing
 * covers it (it closes itself when that stops being true).
 */
@Composable
fun rememberRoomTour(available: Boolean, calmMotion: Boolean): RoomTourState {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val backOwner = LocalOnBackPressedDispatcherOwner.current
    val tour = remember(scope) { RoomTourState(scope, context.applicationContext) }
    SideEffect {
        tour.backDispatcher = backOwner?.onBackPressedDispatcher
        tour.available = available
        tour.calm = calmMotion
        if (!available) tour.exit()
    }
    return tour
}

/**
 * Watches for "room taps" on the root of the screen without taking anything from its children: a tap
 * counts only when no child consumed its down or up, it moved less than the touch slop and it was shorter
 * than a long press. Three in a row open the room view.
 */
fun Modifier.roomTapToEnter(tour: RoomTourState): Modifier = this.pointerInput(tour) {
    val slop = viewConfiguration.touchSlop
    val maxPress = viewConfiguration.longPressTimeoutMillis
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
        var valid = !down.isConsumed
        var upTime = -1L
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Final) // kt_check:ignore (AwaitPointerEventScope member)
            if (event.changes.size > 1) valid = false
            val change = event.changes.firstOrNull { it.id == down.id }
            if (change == null) {
                valid = false
                break
            }
            if (change.isConsumed) valid = false
            if ((change.position - down.position).getDistance() > slop) valid = false
            if (!change.pressed) {
                upTime = change.uptimeMillis
                break
            }
        }
        if (valid && upTime >= 0L && upTime - down.uptimeMillis <= maxPress) {
            tour.onRoomTap(down.uptimeMillis, upTime)
        } else {
            tour.breakTaps()
        }
    }
}

/** Fades the app's UI root out while the room view shows (draw phase only). */
fun Modifier.roomTourFade(tour: RoomTourState): Modifier = this.graphicsLayer { alpha = tour.uiAlpha }

/**
 * Lays the painting out at its full centre-crop size (2:3, covering the screen) instead of clipping it to the
 * screen, so the room view's camera can pan into the parts that are normally cropped away. What shows on
 * screen in the normal framing is unchanged.
 */
fun Modifier.roomPaintingBounds(): Modifier = this.layout { measurable, constraints ->
    if (!constraints.hasBoundedWidth || !constraints.hasBoundedHeight) {
        val p = measurable.measure(constraints)
        layout(p.width, p.height) { p.place(0, 0) }
    } else {
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        val s = max(w / 2f, h / 3f)
        val pw = max(w, ceil(2f * s).toInt())
        val ph = max(h, ceil(3f * s).toInt())
        val p = measurable.measure(Constraints.fixed(pw, ph))
        layout(w, h) { p.place((w - pw) / 2, (h - ph) / 2) }
    }
}

/**
 * Input shield, Back and double-tap to return, the "Double-tap to return" hint, and the room view's clock.
 * Place it last in the screen's root Box so it sits over the (faded) UI.
 */
@Composable
fun RoomTourOverlay(tour: RoomTourState, modifier: Modifier = Modifier) {
    val showing = tour.showing
    RoomTourClock(tour, showing)
    if (!showing) return
    BackHandler { tour.exit() }
    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(tour) { detectTapGestures(onDoubleTap = { tour.exit() }) }
            .semantics {
                contentDescription = "Room view. Double-tap to return to your books."
                onClick(label = "Return to your books", action = {
                    tour.exit()
                    true
                })
            }
    ) {
        val pill = RoundedCornerShape(50)
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 34.dp)
                .graphicsLayer { alpha = tour.hint.value }
                .background(Color(0xD9201610), pill)
                .border(1.dp, Color(0xFFD9B871).copy(alpha = 0.55f), pill)
                .padding(horizontal = 18.dp, vertical = 9.dp)
        ) {
            Text(
                "Double-tap to return",
                color = Color(0xFFF7EBCF),
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                fontSize = 15.sp
            )
        }
    }
}

/** The room view's own frame clock: runs only while it shows and the app is resumed. */
@Composable
private fun RoomTourClock(tour: RoomTourState, showing: Boolean) {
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
    val active = showing && resumed
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        val base = tour.timeState.floatValue
        var start = -1L
        while (true) {
            withFrameNanos { now ->
                if (start < 0L) start = now
                tour.timeState.floatValue = base + (now - start) / 1_000_000_000f
            }
        }
    }
}

// ---------------------------------------------------------------------------
// The film drift over the whole painting (also used by RoomLife's camera)
// ---------------------------------------------------------------------------

internal object RoomTourCamera {
    private const val LOOP = 30f

    /** Starts the loop where the pan is centred, so the drift leaves the normal framing gently. */
    private const val START = 27.135f

    private fun phase(seconds: Float): Float {
        val v = (seconds + START) / LOOP
        return v - floor(v)
    }

    /** Zoom over the cover fit: 1.0 … 1.12, twice per loop. */
    fun scale(seconds: Float, calm: Boolean): Float {
        if (calm) return 1f
        val u = phase(seconds)
        return 1f + 0.12f * (0.5f - 0.5f * cos(MAGIC_TWO_PI * 2f * u))
    }

    /** Horizontal pan (px) for a layer of [w] × [h] showing the 2:3 painting at cover fit × [s]. */
    fun panX(seconds: Float, s: Float, w: Float, h: Float, calm: Boolean): Float {
        if (calm) return 0f
        val dw = 2f * max(w / 2f, h / 3f)
        val room = max(0f, (dw * s - w) / 2f) * 0.97f
        return room * sin(MAGIC_TWO_PI * phase(seconds) + 0.6f)
    }

    /** Vertical pan (px), three sweeps per loop, so the zoomed passes look high and low. */
    fun panY(seconds: Float, s: Float, w: Float, h: Float, calm: Boolean): Float {
        if (calm) return 0f
        val dh = 3f * max(w / 2f, h / 3f)
        val room = max(0f, (dh * s - h) / 2f) * 0.97f
        return room * sin(MAGIC_TWO_PI * 3f * phase(seconds))
    }
}

// ---------------------------------------------------------------------------
// Sprites
// ---------------------------------------------------------------------------

/** Decodes painted sprites (drawable-nodpi, so no density scaling). Call off the main thread. */
internal fun decodeRoomSprites(res: Resources, ids: IntArray): Array<ImageBitmap>? = try {
    Array(ids.size) { i ->
        val bmp = BitmapFactory.decodeResource(res, ids[i]) ?: throw IllegalStateException("sprite")
        bmp.prepareToDraw()
        bmp.asImageBitmap()
    }
} catch (e: Exception) {
    null
}

private const val K_ORBIT = 0
private const val K_DRIFT = 1
private const val K_SWIM = 2
private const val K_HOVER = 3

private const val W_NONE = 0
private const val W_BEAT_Y = 1 // wings up and down (page birds, cranes)
private const val W_BEAT_X = 2 // wings open and close (moths)
private const val W_PAGES = 3 // an open book's pages lifting

private const val G_NONE = -1
private const val G_GOLD = 0
private const val G_WARM = 1
private const val G_COOL = 2
private const val G_JADE = 3

/** One piece of magic on its own parametric path; positions are fractions of the 2:3 painting. */
private class MagicItem(
    val kind: Int,
    val img: Int,
    val ax: Float,
    val ay: Float,
    val bx: Float,
    val by: Float,
    val period: Float,
    val phase: Float,
    /** Drawn height as a fraction of the painting's width. */
    val size: Float,
    /** Depth: 0.6 far … 1.3 near (scale, alpha and parallax). */
    val z: Float,
    val sway: Float,
    val spin: Float,
    val wing: Int,
    val flap: Float,
    val tumble: Boolean,
    /** 1 = the sprite faces right, -1 = left, 0 = never mirrored. */
    val facing: Int,
    val maxTilt: Float,
    val glow: Int,
    val trail: Boolean,
    /** Sprite this one turns into along its path (maple → crane), or -1. */
    val morph: Int,
    val morphFacing: Int,
    val morphSize: Float,
    /** Starts as a code-drawn ember and becomes the sprite (a firefly). */
    val ember: Boolean
)

private fun orbit(
    img: Int, cx: Float, cy: Float, rx: Float, ry: Float, period: Float, phase: Float, size: Float, z: Float,
    spin: Float = 7f, wing: Int = W_NONE, flap: Float = 0f, glow: Int = G_NONE, trail: Boolean = false, bob: Float = 0.012f
): MagicItem = MagicItem(
    K_ORBIT, img, cx, cy, rx, ry, period, phase, size, z, bob, spin, wing, flap, false, 0, 0f, glow, trail, -1, 0, 1f, false
)

private fun drift(
    img: Int, ax: Float, ay: Float, bx: Float, by: Float, period: Float, phase: Float, size: Float, z: Float,
    sway: Float = 0.03f, spin: Float = 6f, wing: Int = W_NONE, flap: Float = 0f, tumble: Boolean = false,
    facing: Int = 0, glow: Int = G_NONE, morph: Int = -1, morphFacing: Int = 0, morphSize: Float = 1f, ember: Boolean = false
): MagicItem = MagicItem(
    K_DRIFT, img, ax, ay, bx, by, period, phase, size, z, sway, spin, wing, flap, tumble, facing, 0f, glow, false,
    morph, morphFacing, morphSize, ember
)

private fun swim(
    img: Int, ax: Float, ay: Float, bx: Float, by: Float, period: Float, phase: Float, size: Float, z: Float,
    wave: Float = 0.05f, maxTilt: Float = 32f, facing: Int = 1, glow: Int = G_WARM
): MagicItem = MagicItem(
    K_SWIM, img, ax, ay, bx, by, period, phase, size, z, wave, 0f, W_NONE, 0f, false, facing, maxTilt, glow, false, -1, 0, 1f, false
)

private fun hover(img: Int, x: Float, y: Float, size: Float, z: Float, bob: Float = 0.010f, spin: Float = 3f, glow: Int = G_WARM): MagicItem =
    MagicItem(K_HOVER, img, x, y, x, y, 1f, 0.3f, size, z, bob, spin, W_NONE, 0f, false, 0, 0f, glow, false, -1, 0, 1f, false)

private const val MAGIC_MOTES = 18

private class MagicSet(val res: IntArray, val items: Array<MagicItem>, seed: Long) {
    /** Items drawn far to near. */
    val order: IntArray = items.indices.sortedBy { items[it].z }.toIntArray()
    /** Bloom stagger per item (seconds after the magic starts). */
    val delays = FloatArray(items.size) { i -> (i * 0.41f) % 2.4f }
    val mx = FloatArray(MAGIC_MOTES)
    val my = FloatArray(MAGIC_MOTES)
    val msp = FloatArray(MAGIC_MOTES)
    val mph = FloatArray(MAGIC_MOTES)
    val msz = FloatArray(MAGIC_MOTES)

    init {
        val rng = java.util.Random(seed)
        for (i in 0 until MAGIC_MOTES) {
            mx[i] = 0.06f + 0.88f * rng.nextFloat()
            my[i] = rng.nextFloat()
            msp[i] = 0.6f + 0.8f * rng.nextFloat()
            mph[i] = rng.nextFloat() * MAGIC_TWO_PI
            msz[i] = rng.nextFloat()
        }
    }
}

/** Page birds, a slow orbit of books, gold leaves and star orbs: the reading rooms' shared set. */
private fun studySet(
    cx: Float, cy: Float, rx: Float, birdsFrom: Float, birdsTo: Float, glowingBook: Boolean, seed: Long,
    bookX: Float = 0.40f, bookY: Float = 0.72f
): MagicSet {
    val ids = intArrayOf(
        R.drawable.lw_magic_page_1, R.drawable.lw_magic_page_2, R.drawable.lw_magic_page_3,
        R.drawable.lw_magic_book_1, R.drawable.lw_magic_book_3, R.drawable.lw_magic_book_4,
        R.drawable.lw_leaf_1, R.drawable.lw_leaf_5, R.drawable.lw_star_4, R.drawable.lw_magic_book_5
    )
    val list = arrayListOf(
        drift(0, 0.08f, birdsFrom, 0.95f, birdsTo, 19f, 0.05f, 0.055f, 0.95f, sway = 0.04f, spin = 8f, wing = W_BEAT_Y, flap = 1.4f),
        drift(1, 0.92f, birdsFrom + 0.08f, 0.06f, birdsTo + 0.04f, 23f, 0.42f, 0.060f, 1.12f, sway = 0.05f, spin = 7f, wing = W_BEAT_Y, flap = 1.2f),
        drift(2, 0.18f, birdsFrom + 0.16f, 0.86f, birdsTo - 0.06f, 21f, 0.72f, 0.045f, 0.80f, sway = 0.04f, spin = 9f, wing = W_BEAT_Y, flap = 1.6f),
        drift(0, 0.96f, birdsTo + 0.10f, 0.12f, birdsTo - 0.02f, 26f, 0.22f, 0.042f, 0.68f, sway = 0.03f, spin = 6f, wing = W_BEAT_Y, flap = 1.5f),
        drift(1, 0.30f, birdsTo + 0.02f, 0.75f, birdsFrom + 0.12f, 28f, 0.86f, 0.050f, 0.88f, sway = 0.05f, spin = 7f, wing = W_BEAT_Y, flap = 1.3f),
        orbit(3, cx, cy, rx, 0.055f, 24f, 0.00f, 0.110f, 1.05f, wing = W_PAGES, flap = 0.35f, trail = true),
        orbit(4, cx, cy, rx, 0.055f, 24f, 0.34f, 0.105f, 1.00f, wing = W_PAGES, flap = 0.42f, trail = true),
        orbit(5, cx, cy, rx, 0.055f, 24f, 0.67f, 0.095f, 0.95f, spin = 9f),
        drift(6, 0.22f, -0.03f, 0.34f, 0.90f, 17f, 0.10f, 0.042f, 1.0f, sway = 0.06f, spin = 30f, tumble = true),
        drift(7, 0.62f, -0.03f, 0.52f, 0.88f, 20f, 0.55f, 0.040f, 0.85f, sway = 0.07f, spin = 34f, tumble = true),
        drift(6, 0.84f, -0.03f, 0.76f, 0.92f, 23f, 0.80f, 0.036f, 0.72f, sway = 0.05f, spin = 28f, tumble = true),
        drift(8, 0.24f, 0.70f, 0.38f, 0.24f, 22f, 0.15f, 0.032f, 0.9f, sway = 0.05f, spin = 0f, glow = G_GOLD),
        drift(8, 0.70f, 0.76f, 0.60f, 0.18f, 25f, 0.60f, 0.028f, 0.75f, sway = 0.05f, spin = 0f, glow = G_GOLD),
        drift(8, 0.50f, 0.85f, 0.82f, 0.36f, 27f, 0.35f, 0.036f, 1.1f, sway = 0.04f, spin = 0f, glow = G_GOLD)
    )
    if (glowingBook) list.add(hover(9, bookX, bookY, 0.115f, 1.12f))
    return MagicSet(ids, list.toTypedArray(), seed)
}

/** The magic for a painted room, or null for themes without a painting. */
private fun magicSetFor(theme: AppVisualTheme): MagicSet? = when (theme) {
    AppVisualTheme.MOUNTAIN_CABIN -> MagicSet(
        intArrayOf(
            R.drawable.lw_magic_book_1, R.drawable.lw_magic_book_2, R.drawable.lw_magic_book_3,
            R.drawable.lw_magic_book_4, R.drawable.lw_magic_book_5, R.drawable.lw_magic_page_1,
            R.drawable.lw_magic_page_2, R.drawable.lw_magic_page_3, R.drawable.lw_star_4
        ),
        arrayOf(
            // Books in a slow loose orbit over the open wall, with a gentle bob.
            orbit(0, 0.58f, 0.34f, 0.17f, 0.07f, 26f, 0.00f, 0.120f, 1.06f, wing = W_PAGES, flap = 0.35f, trail = true),
            orbit(1, 0.58f, 0.34f, 0.17f, 0.07f, 26f, 0.25f, 0.100f, 0.96f, spin = 9f),
            orbit(2, 0.58f, 0.34f, 0.17f, 0.07f, 26f, 0.50f, 0.115f, 1.04f, wing = W_PAGES, flap = 0.42f, trail = true),
            orbit(3, 0.58f, 0.34f, 0.17f, 0.07f, 26f, 0.75f, 0.100f, 0.94f, spin = 8f),
            // One glowing open book over the table by the lamp.
            hover(4, 0.30f, 0.62f, 0.115f, 1.12f),
            // Page birds.
            drift(5, 0.12f, 0.40f, 0.95f, 0.16f, 19f, 0.05f, 0.055f, 0.92f, sway = 0.04f, spin = 8f, wing = W_BEAT_Y, flap = 1.4f),
            drift(6, 0.88f, 0.48f, 0.05f, 0.22f, 23f, 0.40f, 0.060f, 1.12f, sway = 0.05f, spin = 7f, wing = W_BEAT_Y, flap = 1.2f),
            drift(7, 0.20f, 0.55f, 0.85f, 0.08f, 21f, 0.70f, 0.048f, 0.80f, sway = 0.04f, spin = 9f, wing = W_BEAT_Y, flap = 1.6f),
            drift(5, 0.95f, 0.30f, 0.15f, 0.10f, 25f, 0.20f, 0.044f, 0.70f, sway = 0.03f, spin = 6f, wing = W_BEAT_Y, flap = 1.5f),
            drift(6, 0.35f, 0.20f, 0.72f, 0.55f, 27f, 0.85f, 0.050f, 0.86f, sway = 0.05f, spin = 7f, wing = W_BEAT_Y, flap = 1.3f),
            drift(7, 0.05f, 0.14f, 0.75f, 0.30f, 29f, 0.55f, 0.040f, 0.64f, sway = 0.03f, spin = 8f, wing = W_BEAT_Y, flap = 1.7f),
            // Embers rising from the hearth that turn into fireflies.
            drift(8, 0.93f, 0.71f, 0.74f, 0.16f, 11f, 0.00f, 0.032f, 1.00f, sway = 0.05f, spin = 0f, glow = G_GOLD, ember = true),
            drift(8, 0.92f, 0.72f, 0.86f, 0.22f, 13f, 0.27f, 0.028f, 0.90f, sway = 0.06f, spin = 0f, glow = G_GOLD, ember = true),
            drift(8, 0.94f, 0.70f, 0.62f, 0.26f, 12f, 0.52f, 0.034f, 1.10f, sway = 0.05f, spin = 0f, glow = G_GOLD, ember = true),
            drift(8, 0.93f, 0.71f, 0.80f, 0.06f, 14f, 0.78f, 0.026f, 0.80f, sway = 0.07f, spin = 0f, glow = G_GOLD, ember = true)
        ),
        3301L
    )
    AppVisualTheme.KYOTO_TEA_ROOM -> MagicSet(
        intArrayOf(
            R.drawable.lw_magic_maple, R.drawable.lw_magic_crane_1, R.drawable.lw_magic_crane_2,
            R.drawable.lw_magic_koi_1, R.drawable.lw_magic_koi_2, R.drawable.lw_magic_book_1,
            R.drawable.lw_magic_book_3, R.drawable.lw_magic_book_4
        ),
        arrayOf(
            // Maple leaves drifting in from the rain garden, folding into glowing cranes.
            drift(0, 0.10f, 0.20f, 0.86f, 0.08f, 16f, 0.00f, 0.045f, 1.00f, sway = 0.04f, spin = 40f, tumble = true, wing = W_BEAT_Y, flap = 1.0f, glow = G_GOLD, morph = 1, morphFacing = -1, morphSize = 1.9f),
            drift(0, 0.16f, 0.34f, 0.92f, 0.22f, 18f, 0.15f, 0.040f, 0.85f, sway = 0.05f, spin = 36f, tumble = true, wing = W_BEAT_Y, flap = 1.1f, glow = G_GOLD, morph = 2, morphFacing = -1, morphSize = 2.0f),
            drift(0, 0.08f, 0.46f, 0.78f, 0.30f, 20f, 0.30f, 0.048f, 1.12f, sway = 0.04f, spin = 42f, tumble = true, wing = W_BEAT_Y, flap = 0.9f, glow = G_GOLD, morph = 1, morphFacing = -1, morphSize = 1.9f),
            drift(0, 0.20f, 0.12f, 0.70f, 0.04f, 17f, 0.45f, 0.036f, 0.70f, sway = 0.03f, spin = 38f, tumble = true, wing = W_BEAT_Y, flap = 1.2f, glow = G_GOLD, morph = 2, morphFacing = -1, morphSize = 2.0f),
            drift(0, 0.12f, 0.56f, 0.94f, 0.40f, 19f, 0.60f, 0.044f, 0.95f, sway = 0.05f, spin = 40f, tumble = true, wing = W_BEAT_Y, flap = 1.0f, glow = G_GOLD, morph = 1, morphFacing = -1, morphSize = 1.9f),
            drift(0, 0.22f, 0.28f, 0.82f, 0.50f, 21f, 0.75f, 0.038f, 0.78f, sway = 0.04f, spin = 35f, tumble = true, wing = W_BEAT_Y, flap = 1.1f, glow = G_GOLD, morph = 2, morphFacing = -1, morphSize = 2.0f),
            drift(0, 0.06f, 0.30f, 0.66f, 0.16f, 22f, 0.90f, 0.042f, 0.90f, sway = 0.05f, spin = 44f, tumble = true, wing = W_BEAT_Y, flap = 1.0f, glow = G_GOLD, morph = 1, morphFacing = -1, morphSize = 1.9f),
            // Koi of light swimming slow S-curves through the air.
            swim(3, 0.30f, 0.56f, 0.88f, 0.40f, 22f, 0.10f, 0.100f, 1.00f, wave = 0.06f),
            swim(4, 0.92f, 0.24f, 0.32f, 0.34f, 26f, 0.55f, 0.090f, 0.86f, wave = 0.05f),
            swim(3, 0.28f, 0.18f, 0.80f, 0.62f, 29f, 0.80f, 0.110f, 1.15f, wave = 0.07f),
            // A few books slipping out of the shelf.
            drift(5, 0.96f, 0.30f, 0.60f, 0.12f, 20f, 0.15f, 0.085f, 0.96f, sway = 0.02f, spin = 7f, wing = W_PAGES, flap = 0.4f),
            drift(6, 0.97f, 0.48f, 0.58f, 0.30f, 24f, 0.50f, 0.090f, 1.06f, sway = 0.02f, spin = 6f, wing = W_PAGES, flap = 0.35f),
            drift(7, 0.95f, 0.64f, 0.66f, 0.44f, 22f, 0.85f, 0.080f, 0.90f, sway = 0.02f, spin = 8f)
        ),
        3307L
    )
    AppVisualTheme.SEASIDE_PORCH -> MagicSet(
        intArrayOf(
            R.drawable.lw_magic_lantern, R.drawable.lw_magic_jelly, R.drawable.lw_magic_koi_1,
            R.drawable.lw_magic_koi_2, R.drawable.lw_magic_moth
        ),
        arrayOf(
            // Sky lanterns rising slowly, the far ones over the sea.
            drift(0, 0.08f, 0.62f, 0.14f, 0.02f, 30f, 0.00f, 0.050f, 0.62f, sway = 0.02f, spin = 3f, glow = G_WARM),
            drift(0, 0.22f, 0.70f, 0.30f, 0.00f, 34f, 0.45f, 0.045f, 0.60f, sway = 0.02f, spin = 3f, glow = G_WARM),
            drift(0, 0.45f, 0.92f, 0.52f, 0.05f, 28f, 0.25f, 0.080f, 1.00f, sway = 0.03f, spin = 4f, glow = G_WARM),
            drift(0, 0.68f, 0.95f, 0.62f, 0.02f, 32f, 0.70f, 0.085f, 1.10f, sway = 0.03f, spin = 4f, glow = G_WARM),
            drift(0, 0.85f, 0.85f, 0.90f, 0.10f, 36f, 0.90f, 0.070f, 0.90f, sway = 0.02f, spin = 3f, glow = G_WARM),
            // Light-jellyfish drifting up as if in sea air.
            drift(1, 0.40f, 0.80f, 0.48f, 0.10f, 30f, 0.15f, 0.100f, 0.95f, sway = 0.03f, spin = 4f, glow = G_COOL),
            drift(1, 0.75f, 0.70f, 0.70f, 0.05f, 34f, 0.60f, 0.080f, 0.80f, sway = 0.03f, spin = 4f, glow = G_COOL),
            drift(1, 0.58f, 0.95f, 0.64f, 0.25f, 27f, 0.85f, 0.120f, 1.15f, sway = 0.03f, spin = 5f, glow = G_COOL),
            // Koi of light.
            swim(2, 0.10f, 0.40f, 0.85f, 0.28f, 24f, 0.20f, 0.100f, 0.95f, wave = 0.05f),
            swim(3, 0.90f, 0.55f, 0.30f, 0.45f, 27f, 0.65f, 0.090f, 0.85f, wave = 0.06f),
            // Moths circling the lantern on the railing.
            orbit(4, 0.165f, 0.51f, 0.07f, 0.035f, 7f, 0.00f, 0.040f, 1.00f, spin = 14f, wing = W_BEAT_X, flap = 2.2f, glow = G_GOLD, bob = 0.008f),
            orbit(4, 0.165f, 0.51f, 0.06f, 0.030f, 8.5f, 0.40f, 0.034f, 0.90f, spin = 12f, wing = W_BEAT_X, flap = 2.5f, glow = G_GOLD, bob = 0.008f),
            orbit(4, 0.165f, 0.52f, 0.08f, 0.040f, -9f, 0.70f, 0.036f, 0.95f, spin = 16f, wing = W_BEAT_X, flap = 2.0f, glow = G_GOLD, bob = 0.010f)
        ),
        3313L
    )
    AppVisualTheme.NIGHT_TRAIN -> MagicSet(
        intArrayOf(
            R.drawable.lw_star_2, R.drawable.lw_star_3, R.drawable.lw_magic_page_1, R.drawable.lw_magic_page_2,
            R.drawable.lw_magic_page_3, R.drawable.lw_magic_moth, R.drawable.lw_magic_book_5
        ),
        arrayOf(
            // Starlight streaming past, the way the night outside the window runs.
            drift(0, 1.02f, 0.14f, -0.02f, 0.18f, 8f, 0.00f, 0.040f, 1.05f, sway = 0.01f, spin = 25f, glow = G_GOLD),
            drift(1, 1.02f, 0.24f, -0.02f, 0.26f, 10f, 0.35f, 0.030f, 0.75f, sway = 0.01f, spin = 30f, glow = G_GOLD),
            drift(0, 1.02f, 0.33f, -0.02f, 0.30f, 9f, 0.62f, 0.045f, 1.15f, sway = 0.01f, spin = 22f, glow = G_GOLD),
            drift(1, 1.02f, 0.40f, -0.02f, 0.44f, 11f, 0.15f, 0.028f, 0.65f, sway = 0.01f, spin = 28f, glow = G_GOLD),
            drift(0, 1.02f, 0.48f, -0.02f, 0.46f, 7.5f, 0.80f, 0.036f, 0.90f, sway = 0.01f, spin = 26f, glow = G_GOLD),
            drift(1, 1.02f, 0.20f, -0.02f, 0.12f, 12f, 0.50f, 0.026f, 0.62f, sway = 0.01f, spin = 30f, glow = G_GOLD),
            drift(1, 1.02f, 0.56f, -0.02f, 0.52f, 9.5f, 0.92f, 0.032f, 0.85f, sway = 0.01f, spin = 24f, glow = G_GOLD),
            // Page birds.
            drift(2, 0.85f, 0.55f, 0.30f, 0.20f, 21f, 0.10f, 0.052f, 1.00f, sway = 0.04f, spin = 8f, wing = W_BEAT_Y, flap = 1.4f),
            drift(3, 0.40f, 0.30f, 0.90f, 0.15f, 24f, 0.50f, 0.048f, 0.85f, sway = 0.04f, spin = 7f, wing = W_BEAT_Y, flap = 1.3f),
            drift(4, 0.70f, 0.40f, 0.20f, 0.50f, 26f, 0.80f, 0.040f, 0.72f, sway = 0.03f, spin = 9f, wing = W_BEAT_Y, flap = 1.6f),
            // Moths at the green reading lamp.
            orbit(5, 0.24f, 0.56f, 0.05f, 0.030f, 7.5f, 0.00f, 0.036f, 1.00f, spin = 14f, wing = W_BEAT_X, flap = 2.3f, glow = G_GOLD, bob = 0.008f),
            orbit(5, 0.24f, 0.57f, 0.06f, 0.034f, -8.5f, 0.50f, 0.032f, 0.92f, spin = 12f, wing = W_BEAT_X, flap = 2.0f, glow = G_GOLD, bob = 0.008f),
            // A glowing book over the table.
            hover(6, 0.42f, 0.72f, 0.110f, 1.12f)
        ),
        3319L
    )
    AppVisualTheme.GRAND_LIBRARY,
    AppVisualTheme.CASTLE_LIBRARY,
    AppVisualTheme.ENCHANTED_ARCHIVE -> MagicSet(
        intArrayOf(
            R.drawable.lw_magic_book_1, R.drawable.lw_magic_book_2, R.drawable.lw_magic_book_3,
            R.drawable.lw_magic_book_4, R.drawable.lw_star_2, R.drawable.lw_star_3, R.drawable.lw_magic_lantern
        ),
        arrayOf(
            orbit(0, 0.50f, 0.42f, 0.24f, 0.07f, 32f, 0.00f, 0.110f, 1.06f, wing = W_PAGES, flap = 0.35f, trail = true),
            orbit(1, 0.50f, 0.42f, 0.24f, 0.07f, 32f, 0.20f, 0.090f, 0.96f, spin = 9f),
            orbit(2, 0.50f, 0.42f, 0.24f, 0.07f, 32f, 0.40f, 0.105f, 1.02f, wing = W_PAGES, flap = 0.40f, trail = true),
            orbit(3, 0.50f, 0.42f, 0.24f, 0.07f, 32f, 0.60f, 0.090f, 0.94f, spin = 8f),
            orbit(1, 0.50f, 0.42f, 0.24f, 0.07f, 32f, 0.80f, 0.085f, 0.92f, spin = 10f),
            drift(4, 0.32f, 0.04f, 0.40f, 0.62f, 16f, 0.00f, 0.040f, 1.00f, sway = 0.04f, spin = 30f, glow = G_GOLD),
            drift(5, 0.55f, 0.02f, 0.48f, 0.58f, 19f, 0.30f, 0.030f, 0.80f, sway = 0.05f, spin = 35f, glow = G_GOLD),
            drift(4, 0.70f, 0.05f, 0.62f, 0.66f, 17f, 0.60f, 0.036f, 0.90f, sway = 0.04f, spin = 28f, glow = G_GOLD),
            drift(5, 0.42f, 0.03f, 0.30f, 0.55f, 21f, 0.80f, 0.026f, 0.70f, sway = 0.05f, spin = 32f, glow = G_GOLD),
            drift(5, 0.62f, 0.04f, 0.70f, 0.50f, 18f, 0.15f, 0.028f, 0.75f, sway = 0.04f, spin = 30f, glow = G_GOLD),
            drift(6, 0.30f, 0.90f, 0.36f, 0.06f, 30f, 0.10f, 0.050f, 0.65f, sway = 0.02f, spin = 3f, glow = G_WARM),
            drift(6, 0.50f, 0.95f, 0.46f, 0.04f, 34f, 0.45f, 0.065f, 0.85f, sway = 0.02f, spin = 3f, glow = G_WARM),
            drift(6, 0.70f, 0.92f, 0.64f, 0.08f, 28f, 0.70f, 0.055f, 0.72f, sway = 0.02f, spin = 3f, glow = G_WARM),
            drift(6, 0.58f, 0.98f, 0.60f, 0.12f, 32f, 0.92f, 0.075f, 1.05f, sway = 0.03f, spin = 4f, glow = G_WARM)
        ),
        3323L
    )
    AppVisualTheme.MONSOON_HAVELI -> MagicSet(
        intArrayOf(
            R.drawable.lw_magic_lantern, R.drawable.lw_magic_moth, R.drawable.lw_magic_koi_1,
            R.drawable.lw_magic_koi_2, R.drawable.lw_star_4
        ),
        arrayOf(
            drift(0, 0.34f, 0.78f, 0.40f, 0.02f, 30f, 0.00f, 0.050f, 0.65f, sway = 0.02f, spin = 3f, glow = G_WARM),
            drift(0, 0.52f, 0.85f, 0.48f, 0.00f, 34f, 0.40f, 0.070f, 0.90f, sway = 0.02f, spin = 3f, glow = G_WARM),
            drift(0, 0.70f, 0.80f, 0.74f, 0.04f, 28f, 0.70f, 0.055f, 0.72f, sway = 0.02f, spin = 3f, glow = G_WARM),
            drift(0, 0.44f, 0.95f, 0.60f, 0.08f, 32f, 0.20f, 0.080f, 1.05f, sway = 0.03f, spin = 4f, glow = G_WARM),
            drift(0, 0.80f, 0.90f, 0.66f, 0.10f, 36f, 0.88f, 0.045f, 0.62f, sway = 0.02f, spin = 3f, glow = G_WARM),
            orbit(1, 0.82f, 0.52f, 0.05f, 0.035f, 7f, 0.00f, 0.036f, 1.00f, spin = 14f, wing = W_BEAT_X, flap = 2.3f, glow = G_GOLD, bob = 0.008f),
            orbit(1, 0.82f, 0.53f, 0.06f, 0.030f, -8f, 0.35f, 0.032f, 0.92f, spin = 12f, wing = W_BEAT_X, flap = 2.0f, glow = G_GOLD, bob = 0.008f),
            orbit(1, 0.82f, 0.51f, 0.07f, 0.040f, 9.5f, 0.70f, 0.034f, 0.96f, spin = 16f, wing = W_BEAT_X, flap = 2.6f, glow = G_GOLD, bob = 0.010f),
            swim(2, 0.28f, 0.64f, 0.86f, 0.60f, 24f, 0.10f, 0.095f, 1.05f, wave = 0.04f),
            swim(3, 0.85f, 0.50f, 0.35f, 0.42f, 27f, 0.50f, 0.085f, 0.90f, wave = 0.05f),
            swim(2, 0.30f, 0.36f, 0.80f, 0.28f, 30f, 0.85f, 0.080f, 0.80f, wave = 0.05f),
            drift(4, 0.25f, 0.50f, 0.70f, 0.30f, 18f, 0.20f, 0.026f, 0.90f, sway = 0.06f, spin = 0f, glow = G_JADE),
            drift(4, 0.75f, 0.45f, 0.40f, 0.20f, 21f, 0.65f, 0.022f, 0.75f, sway = 0.06f, spin = 0f, glow = G_JADE)
        ),
        3329L
    )
    AppVisualTheme.BOTANICAL -> MagicSet(
        intArrayOf(
            R.drawable.lw_magic_moth, R.drawable.lw_magic_koi_1, R.drawable.lw_magic_koi_2,
            R.drawable.lw_leaf_2, R.drawable.lw_leaf_3, R.drawable.lw_leaf_4,
            R.drawable.lw_flower_1, R.drawable.lw_flower_3, R.drawable.lw_flower_4, R.drawable.lw_flower_5, R.drawable.lw_flower_6
        ),
        arrayOf(
            drift(0, 0.30f, 0.72f, 0.66f, 0.20f, 20f, 0.00f, 0.040f, 1.00f, sway = 0.07f, spin = 14f, wing = W_BEAT_X, flap = 2.2f, glow = G_GOLD),
            drift(0, 0.75f, 0.65f, 0.40f, 0.15f, 23f, 0.40f, 0.034f, 0.85f, sway = 0.08f, spin = 16f, wing = W_BEAT_X, flap = 2.5f, glow = G_GOLD),
            drift(0, 0.50f, 0.80f, 0.85f, 0.35f, 26f, 0.75f, 0.038f, 0.92f, sway = 0.07f, spin = 12f, wing = W_BEAT_X, flap = 2.0f, glow = G_GOLD),
            swim(1, 0.20f, 0.48f, 0.82f, 0.32f, 25f, 0.15f, 0.095f, 1.00f, wave = 0.06f),
            swim(2, 0.86f, 0.24f, 0.26f, 0.40f, 28f, 0.60f, 0.085f, 0.86f, wave = 0.05f),
            drift(3, 0.30f, -0.03f, 0.40f, 0.90f, 17f, 0.10f, 0.044f, 1.00f, sway = 0.06f, spin = 32f, tumble = true),
            drift(4, 0.62f, -0.03f, 0.55f, 0.88f, 20f, 0.50f, 0.040f, 0.85f, sway = 0.07f, spin = 30f, tumble = true),
            drift(5, 0.80f, -0.03f, 0.72f, 0.92f, 22f, 0.80f, 0.036f, 0.72f, sway = 0.05f, spin = 34f, tumble = true),
            drift(3, 0.45f, -0.03f, 0.30f, 0.86f, 24f, 0.30f, 0.034f, 0.66f, sway = 0.06f, spin = 30f, tumble = true),
            drift(6, 1.02f, 0.30f, 0.10f, 0.62f, 21f, 0.05f, 0.040f, 1.05f, sway = 0.05f, spin = 40f, tumble = true),
            drift(7, 1.02f, 0.18f, 0.06f, 0.48f, 24f, 0.35f, 0.036f, 0.90f, sway = 0.05f, spin = 36f, tumble = true),
            drift(8, 1.02f, 0.42f, 0.14f, 0.78f, 22f, 0.55f, 0.038f, 0.95f, sway = 0.06f, spin = 42f, tumble = true),
            drift(9, 1.02f, 0.10f, 0.20f, 0.40f, 26f, 0.75f, 0.034f, 0.78f, sway = 0.05f, spin = 38f, tumble = true),
            drift(10, 1.02f, 0.52f, 0.04f, 0.70f, 25f, 0.92f, 0.032f, 0.70f, sway = 0.05f, spin = 40f, tumble = true)
        ),
        3331L
    )
    AppVisualTheme.ART_DECO_SALON -> MagicSet(
        intArrayOf(
            R.drawable.lw_star_2, R.drawable.lw_star_3, R.drawable.lw_magic_book_1,
            R.drawable.lw_magic_book_2, R.drawable.lw_magic_book_4, R.drawable.lw_magic_moth
        ),
        arrayOf(
            // Gold sparkles rising from the fountain like spray.
            drift(0, 0.45f, 0.60f, 0.32f, 0.18f, 9f, 0.00f, 0.036f, 1.00f, sway = 0.03f, spin = 40f, glow = G_GOLD),
            drift(1, 0.45f, 0.60f, 0.58f, 0.15f, 10f, 0.12f, 0.028f, 0.80f, sway = 0.03f, spin = 45f, glow = G_GOLD),
            drift(0, 0.45f, 0.60f, 0.40f, 0.10f, 11f, 0.25f, 0.032f, 0.90f, sway = 0.04f, spin = 38f, glow = G_GOLD),
            drift(1, 0.45f, 0.60f, 0.62f, 0.26f, 8.5f, 0.38f, 0.026f, 0.72f, sway = 0.03f, spin = 42f, glow = G_GOLD),
            drift(0, 0.45f, 0.60f, 0.26f, 0.28f, 12f, 0.50f, 0.040f, 1.12f, sway = 0.04f, spin = 36f, glow = G_GOLD),
            drift(1, 0.45f, 0.60f, 0.52f, 0.05f, 10.5f, 0.63f, 0.024f, 0.66f, sway = 0.03f, spin = 44f, glow = G_GOLD),
            drift(0, 0.45f, 0.60f, 0.70f, 0.20f, 9.5f, 0.76f, 0.034f, 0.95f, sway = 0.04f, spin = 40f, glow = G_GOLD),
            drift(1, 0.45f, 0.60f, 0.36f, 0.02f, 11.5f, 0.88f, 0.026f, 0.75f, sway = 0.03f, spin = 46f, glow = G_GOLD),
            orbit(2, 0.45f, 0.32f, 0.14f, 0.045f, 22f, 0.00f, 0.100f, 1.04f, wing = W_PAGES, flap = 0.38f, trail = true),
            orbit(3, 0.45f, 0.32f, 0.14f, 0.045f, 22f, 0.33f, 0.090f, 0.96f, spin = 9f, trail = true),
            orbit(4, 0.45f, 0.32f, 0.14f, 0.045f, 22f, 0.66f, 0.090f, 0.94f, spin = 8f),
            orbit(5, 0.88f, 0.46f, 0.05f, 0.030f, 7f, 0.00f, 0.034f, 1.00f, spin = 14f, wing = W_BEAT_X, flap = 2.3f, glow = G_GOLD, bob = 0.008f),
            orbit(5, 0.88f, 0.47f, 0.06f, 0.034f, -8f, 0.45f, 0.030f, 0.92f, spin = 12f, wing = W_BEAT_X, flap = 2.0f, glow = G_GOLD, bob = 0.008f),
            orbit(5, 0.88f, 0.45f, 0.07f, 0.040f, 9f, 0.75f, 0.032f, 0.96f, spin = 16f, wing = W_BEAT_X, flap = 2.6f, glow = G_GOLD, bob = 0.010f)
        ),
        3337L
    )
    AppVisualTheme.PARIS_BOOKSHOP -> studySet(0.52f, 0.50f, 0.16f, 0.30f, 0.10f, glowingBook = false, seed = 3341L)
    AppVisualTheme.SCRIPTORIUM -> studySet(0.45f, 0.40f, 0.16f, 0.62f, 0.14f, glowingBook = false, seed = 3343L)
    AppVisualTheme.VINTAGE_STUDY -> studySet(0.52f, 0.38f, 0.18f, 0.44f, 0.12f, glowingBook = true, seed = 3347L, bookX = 0.24f, bookY = 0.72f)
    AppVisualTheme.ANSH_STUDY -> studySet(0.48f, 0.30f, 0.16f, 0.40f, 0.10f, glowingBook = true, seed = 3359L, bookX = 0.40f, bookY = 0.72f)
    AppVisualTheme.CLEAN_MODERN,
    AppVisualTheme.MIDNIGHT,
    AppVisualTheme.AMOLED_STARS -> null
}

// ---------------------------------------------------------------------------
// The magic layer (one Canvas inside the painting's camera)
// ---------------------------------------------------------------------------

private fun magicSmooth(x: Float): Float {
    val c = x.coerceIn(0f, 1f)
    return c * c * (3f - 2f * c)
}

private fun magicWrap(x: Float): Float = x - floor(x)

private fun magicGlow(c: Color): Brush = Brush.radialGradient(
    0f to c.copy(alpha = 0.85f),
    0.3f to c.copy(alpha = 0.38f),
    1f to Color.Transparent,
    center = Offset.Zero,
    radius = 1f
)

/** Sizes and brushes for one layer size; scratch arrays so a frame allocates nothing. */
private class MagicCache(val w: Float, val h: Float, val dp: Float) {
    private val s = max(w / 2f, h / 3f)
    val dw = 2f * s
    val dh = 3f * s
    val offX = (w - dw) / 2f
    val offY = (h - dh) / 2f
    fun x(fx: Float): Float = offX + fx * dw
    fun y(fy: Float): Float = offY + fy * dh

    val gold = magicGlow(Color(0xFFFFD98A))
    val warm = magicGlow(Color(0xFFFFB861))
    val cool = magicGlow(Color(0xFFBFE6FF))
    val jade = magicGlow(Color(0xFFE6FF9A))
    val ember = magicGlow(Color(0xFFFF9A3C))
    val mote = magicGlow(Color(0xFFFFE2A6))
    val moteCore = Color(0xFFFFF3D6)

    /** x, y, rotation, scaleX, scaleY, alpha, mix, depth, morph mirror, morph scaleY. */
    val o = FloatArray(10)
    val trail = FloatArray(10)

    fun brush(g: Int): Brush = when (g) {
        G_WARM -> warm
        G_COOL -> cool
        G_JADE -> jade
        else -> gold
    }
}

@Composable
internal fun RoomMagicLayer(
    theme: AppVisualTheme,
    tour: RoomTourState,
    nightMix: State<Float>,
    calm: Boolean,
    modifier: Modifier = Modifier
) {
    val set = remember(theme) { magicSetFor(theme) } ?: return
    val context = LocalContext.current
    val sprites = remember(theme) { mutableStateOf<Array<ImageBitmap>?>(null) }
    LaunchedEffect(set) {
        val res = context.resources
        val decoded = withContext(Dispatchers.Default) { decodeRoomSprites(res, set.res) }
        sprites.value = decoded
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val cache = MagicCache(size.width, size.height, 1.dp.toPx())
                onDrawBehind { // kt_check:ignore (CacheDrawScope member)
                    drawRoomMagic(set, cache, sprites.value, tour, calm, nightMix.value)
                }
            }
    )
}

private fun DrawScope.magicDisc(brush: Brush, x: Float, y: Float, r: Float, alpha: Float) {
    if (alpha <= 0.004f || r <= 0.5f) return
    translate(left = x, top = y) {
        scale(scaleX = r, scaleY = r, pivot = Offset.Zero) {
            drawCircle(brush, radius = 1f, center = Offset.Zero, alpha = alpha.coerceIn(0f, 1f))
        }
    }
}

private fun DrawScope.magicSprite(img: ImageBitmap, x: Float, y: Float, heightPx: Float, rot: Float, sx: Float, sy: Float, alpha: Float) {
    if (alpha <= 0.004f || heightPx < 1f || img.height <= 0) return
    val k = heightPx / img.height
    withTransform({
        translate(left = x, top = y)
        rotate(degrees = rot, pivot = Offset.Zero)
        scale(scaleX = k * sx, scaleY = k * sy, pivot = Offset.Zero)
    }) {
        drawImage(img, topLeft = Offset(-img.width / 2f, -img.height / 2f), alpha = alpha.coerceIn(0f, 1f))
    }
}

/** Where [it] is at path time [tp]; writes x, y (px), rotation, scales, alpha, mix and depth into [o]. */
private fun magicEval(m: MagicItem, tp: Float, calm: Boolean, c: MagicCache, o: FloatArray) {
    var fx: Float
    var fy: Float
    var rot = 0f
    var sx = 1f
    var sy = 1f
    var alpha = 1f
    var mix = 0f
    var z = m.z
    var mMirror = 1f
    var msy = 1f
    val beat = if (calm || m.flap <= 0f) 1f else cos(MAGIC_TWO_PI * m.flap * tp + m.phase * 5f)
    when (m.kind) {
        K_ORBIT -> {
            val th = MAGIC_TWO_PI * (tp / m.period + m.phase)
            val sn = sin(th)
            fx = m.ax + m.bx * cos(th)
            fy = m.ay + m.by * sn + m.sway * sin(tp * 1.3f + m.phase * 11f)
            z = m.z * (1f + 0.16f * sn)
            alpha = 0.72f + 0.28f * (0.5f + 0.5f * sn)
            rot = m.spin * sin(tp * 0.45f + m.phase * 6.3f)
        }
        K_HOVER -> {
            fx = m.ax
            fy = m.ay + m.sway * sin(tp * 0.9f + m.phase * 5f)
            rot = m.spin * sin(tp * 0.4f + m.phase)
            val breath = 1f + 0.025f * sin(tp * 1.1f)
            sx = breath
            sy = breath
        }
        else -> {
            val u = if (calm) 0.22f + 0.56f * m.phase else magicWrap(tp / m.period + m.phase)
            val dx = m.bx - m.ax
            val dy = m.by - m.ay
            val w1 = MAGIC_TWO_PI * 1.5f * u + m.phase * 9f
            fx = m.ax + dx * u
            fy = m.ay + dy * u
            alpha = magicSmooth(u / 0.14f) * magicSmooth((1f - u) / 0.16f)
            mix = magicSmooth((u - 0.30f) / 0.24f)
            val goingRight = dx >= 0f
            if (m.kind == K_SWIM) {
                fy += m.sway * sin(w1)
                // Head along the S-curve; a sprite facing the other way is mirrored first.
                val vx = dx * c.dw
                val vy = (dy + m.sway * MAGIC_TWO_PI * 1.5f * cos(w1)) * c.dh
                val heading = if (goingRight) atan2(vy, vx) else atan2(-vy, -vx)
                val deg = (heading * 180f / PI.toFloat()).coerceIn(-m.maxTilt, m.maxTilt)
                rot = deg + (if (calm) 0f else 5f * sin(tp * 2.4f + m.phase * 7f))
                if (!calm) sy = 1f + 0.05f * sin(tp * 2.4f + m.phase * 7f + 1.2f)
            } else {
                fx += m.sway * sin(w1)
                fy += m.sway * 0.5f * sin(MAGIC_TWO_PI * 1.1f * u + m.phase * 5f)
                if (!calm) {
                    rot = m.spin * sin(tp * 0.6f + m.phase * 6f)
                    if (m.tumble) {
                        rot += m.spin * 0.8f * sin(tp * 0.37f + m.phase * 3f)
                        sx = 0.35f + 0.65f * abs(cos(tp * 1.15f + m.phase * 9f))
                    }
                }
            }
            if (m.facing != 0 && goingRight != (m.facing > 0)) sx = -sx
            if (m.morphFacing != 0 && goingRight != (m.morphFacing > 0)) mMirror = -1f
            if (m.morph >= 0) msy = 0.80f + 0.20f * beat
        }
    }
    // Wings and pages (a sprite that turns into another one beats only once it has turned).
    if (m.morph < 0) {
        when (m.wing) {
            W_BEAT_Y -> sy *= 0.74f + 0.26f * beat
            W_BEAT_X -> sx *= 0.62f + 0.38f * abs(beat)
            W_PAGES -> sy *= 1f - 0.10f * (0.5f + 0.5f * beat)
            else -> Unit
        }
    }
    o[0] = c.x(fx)
    o[1] = c.y(fy)
    o[2] = rot
    o[3] = sx
    o[4] = sy
    o[5] = alpha
    o[6] = mix
    o[7] = z
    o[8] = mMirror
    o[9] = msy
}

private fun DrawScope.drawRoomMagic(set: MagicSet, c: MagicCache, imgs: Array<ImageBitmap>?, tour: RoomTourState, calm: Boolean, n: Float) {
    val out = tour.magic
    if (out <= 0.003f) return
    val t = tour.seconds
    val since = t - MAGIC_START
    if (since <= 0f) return
    val tp = if (calm) 0f else t
    // Depth parallax: near magic moves a little further than the painting as the camera drifts.
    var parX = 0f
    var parY = 0f
    val blend = tour.cameraBlend
    if (!calm && blend > 0f) {
        val s = RoomTourCamera.scale(t, false)
        parX = RoomTourCamera.panX(t, s, c.w, c.h, false) * blend * 0.35f
        parY = RoomTourCamera.panY(t, s, c.w, c.h, false) * blend * 0.35f
    }

    // Warm motes everywhere (code-drawn light only).
    val moteLevel = magicSmooth((since + 0.4f) / 2.6f) * out * (1f - 0.25f * n)
    if (moteLevel > 0.004f) {
        for (i in 0 until MAGIC_MOTES) {
            val sp = set.msp[i]
            val fy = if (calm) set.my[i] else magicWrap(set.my[i] - t * 0.011f * sp)
            val fx = set.mx[i] + (if (calm) 0f else 0.025f * sin(t * 0.31f * sp + set.mph[i]))
            val edge = magicSmooth(fy / 0.12f) * magicSmooth((1f - fy) / 0.12f)
            val tw = if (calm) 0.6f + 0.3f * sin(t * 0.4f + set.mph[i]) else 0.35f + 0.65f * abs(sin(t * (0.7f + 0.5f * sp) + set.mph[i]))
            val a = moteLevel * edge * tw
            if (a <= 0.004f) continue
            val x = c.x(fx) + 0.4f * parX
            val y = c.y(0.04f + 0.9f * fy) + 0.4f * parY
            val r = (3f + 4f * set.msz[i]) * c.dp
            magicDisc(c.mote, x, y, r * 2.6f, 0.30f * a)
            drawCircle(c.moteCore, radius = 0.9f * c.dp, center = Offset(x, y), alpha = (0.75f * a).coerceIn(0f, 1f))
        }
    }

    val o = c.o
    for (k in set.order.indices) {
        val i = set.order[k]
        val m = set.items[i]
        val level = magicSmooth((since - set.delays[i]) / 1.6f) * out
        if (level <= 0.004f) continue
        // A short trail of light behind the orbiting books.
        if (m.trail && !calm) {
            val tr = c.trail
            for (j in 1..3) {
                magicEval(m, tp - 0.32f * j, false, c, tr)
                val tz = tr[7]
                val ta = level * (0.42f - 0.11f * j)
                magicDisc(c.gold, tr[0] + (tz - 1f) * parX, tr[1] + (tz - 1f) * parY, (5.5f - j) * c.dp, ta)
            }
        }
        magicEval(m, tp, calm, c, o)
        val z = o[7]
        val depthAlpha = 0.55f + 0.45f * ((z - 0.55f) / 0.75f).coerceIn(0f, 1f)
        val pulse = if (calm) 0.78f + 0.22f * sin(t * 0.5f + m.phase * 6f) else 1f
        val a = (level * o[5] * depthAlpha * pulse).coerceIn(0f, 1f)
        if (a <= 0.004f) continue
        val x = o[0] + (z - 1f) * parX
        val y = o[1] + (z - 1f) * parY
        val hPx = m.size * c.dw * z
        val mix = o[6]
        val glowPulse = 0.85f + 0.15f * sin(t * 1.7f + m.phase * 4f)
        if (m.ember) {
            // An ember from the hearth that becomes a firefly as it rises.
            magicDisc(c.ember, x, y, 7f * c.dp, 0.9f * a * (1f - mix))
            drawCircle(Color(0xFFFFC27A), radius = 1.2f * c.dp, center = Offset(x, y), alpha = (0.9f * a * (1f - mix)).coerceIn(0f, 1f))
            if (m.glow >= 0) magicDisc(c.brush(m.glow), x, y, hPx * 1.1f, 0.42f * a * mix * glowPulse)
            if (imgs != null && m.img < imgs.size) magicSprite(imgs[m.img], x, y, hPx, 0f, 1f, 1f, a * mix)
            continue
        }
        if (m.glow >= 0) {
            val ga = if (m.morph >= 0) mix else 1f
            magicDisc(c.brush(m.glow), x, y, hPx * 0.85f * (if (m.morph >= 0) m.morphSize else 1f), 0.26f * a * ga * glowPulse)
        }
        if (imgs == null) continue
        val baseFade = if (m.morph >= 0) 1f - mix else 1f
        if (baseFade > 0.001f && m.img < imgs.size) magicSprite(imgs[m.img], x, y, hPx, o[2], o[3], o[4], a * baseFade)
        if (m.morph >= 0 && m.morph < imgs.size && mix > 0.001f) {
            magicSprite(imgs[m.morph], x, y, hPx * m.morphSize, o[2] * 0.15f, o[8], o[9], a * mix)
        }
    }
}
