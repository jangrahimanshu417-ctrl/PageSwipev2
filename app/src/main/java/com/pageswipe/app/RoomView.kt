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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.runtime.derivedStateOf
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
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------
// v3.2 Room View: "let people see the entire room".
//  - Enter: three taps (gaps ≤ 450 ms) on any part of the screen that no child consumed (a root
//    observer on PointerEventPass.Final; buttons, cards, lists, swipes and scrolls never count, nor
//    anything while a dialog, sheet or panel with its own Back is open).
//  - The app's whole UI fades out (graphicsLayer alpha on its root, never recomposed per frame) and
//    stops taking touches; it stays composed, so the same screen and scroll come back on exit.
//  - The painting's camera (RoomLife.applyRoomCamera) blends into a slow ~56 s film drift over the
//    whole painting (portrait or wide), so the room-life effects stay glued to the paint.
//  - v3.4: the magic is restrained and believable: one moment at a time with long calm gaps (see
//    "Room-view magic" below), painted sprites only, lit by the room. Sprites are decoded off the main
//    thread; nothing is allocated per frame.
//  - Exit: double-tap (or Back): the magic fades, the camera eases home, the UI fades back in.
//  - Calm motion: no drift and no magic at all; the room shows its light.
// ---------------------------------------------------------------------------

private const val TOUR_OFF = 0
private const val TOUR_IN = 1
private const val TOUR_LEAVING = 2
private const val TOUR_TAP_GAP_MS = 450L
private const val TOUR_PREFS = "leafwhirl_room_view"
private const val TOUR_KEY_HINTS = "return_hint_shown"
private const val TOUR_HINT_TIMES = 3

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

    /** v3.4: which room-view moment plays (survives a rotation); reset on every visit. */
    internal val director = MagicDirector()
    private var visits = 0

    /**
     * v3.4: true from the third tap until the UI is fully back, as a State for the host (MainActivity hides
     * the faded UI from TalkBack while it is true; see [roomTourHiddenFromAccessibility]).
     */
    val roomTourActive: State<Boolean> = derivedStateOf { stage.intValue != TOUR_OFF }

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
        director.reset(visits)
        visits += 1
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
 * v3.4: while the room view shows, the faded UI underneath leaves the accessibility tree entirely, so
 * TalkBack finds only the room view's own "Double-tap to return" node. Reads [RoomTourState.showing] in
 * composition (it changes twice per visit).
 */
fun Modifier.roomTourHiddenFromAccessibility(tour: RoomTourState): Modifier =
    if (tour.showing) this.clearAndSetSemantics { } else this

/**
 * Lays the painting out at its full cover size ([frame]: 2:3 portrait or 3:2 wide) instead of clipping it to
 * the screen, so the room view's camera can pan into the parts that are normally cropped away. A wide
 * painting on a screen wider than 3:2 sits at its room's vertical focus ([RoomFrame.focusY]).
 */
fun Modifier.roomPaintingBounds(frame: RoomFrame = RoomFrame.Portrait): Modifier = this.layout { measurable, constraints ->
    if (!constraints.hasBoundedWidth || !constraints.hasBoundedHeight) {
        val p = measurable.measure(constraints)
        layout(p.width, p.height) { p.place(0, 0) }
    } else {
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        val pw = max(w, ceil(frame.paintW(w.toFloat(), h.toFloat())).toInt())
        val ph = max(h, ceil(frame.paintH(w.toFloat(), h.toFloat())).toInt())
        val p = measurable.measure(Constraints.fixed(pw, ph))
        layout(w, h) { p.place((w - pw) / 2, ((h - ph) * frame.focusY).roundToInt()) }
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
    /** v3.4: one slow loop takes almost a minute (it was 30 s): calmer, like a held breath. */
    private const val LOOP = 56f

    /** Starts the loop where the pan is centred, so the drift leaves the normal framing gently. */
    private const val START = 50.65f

    private fun phase(seconds: Float): Float {
        val v = (seconds + START) / LOOP
        return v - floor(v)
    }

    /** Zoom over the cover fit: 1.0 … 1.08, once per loop. */
    fun scale(seconds: Float, calm: Boolean): Float {
        if (calm) return 1f
        val u = phase(seconds)
        return 1f + 0.08f * (0.5f - 0.5f * cos(MAGIC_TWO_PI * u))
    }

    /** Horizontal pan (px) for a layer of [w] × [h] showing [frame]'s painting at cover fit × [s]. */
    fun panX(seconds: Float, s: Float, w: Float, h: Float, calm: Boolean, frame: RoomFrame = RoomFrame.Portrait): Float {
        if (calm) return 0f
        val room = max(0f, (frame.paintW(w, h) * s - w) / 2f) * 0.9f
        return room * sin(MAGIC_TWO_PI * phase(seconds) + 0.6f)
    }

    /**
     * Vertical pan (px), two sweeps per loop. The painting may sit off-centre (a wide painting on a phone held
     * sideways keeps its [RoomFrame.focusY]), so the pan swings between its own top and bottom edges.
     */
    fun panY(seconds: Float, s: Float, w: Float, h: Float, calm: Boolean, frame: RoomFrame = RoomFrame.Portrait): Float {
        if (calm) return 0f
        val ph = frame.paintH(w, h)
        val top = frame.offY(w, h)
        val cy = h / 2f
        val hi = -cy - (top - cy) * s
        val lo = h - cy - (top + ph - cy) * s
        val mid = (hi + lo) / 2f
        val amp = max(0f, (hi - lo) / 2f) * 0.9f
        return mid + amp * sin(MAGIC_TWO_PI * 2f * phase(seconds) + 1.2f)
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

// ---------------------------------------------------------------------------
// v3.4 Room-view magic: "magical, but believable".
//  - One moment at a time (a book, a page, a crane, a moth, a koi of light…), then 8–20 s where the room
//    simply lives (its light, dust in the sunbeams, fire, rain on the glass: RoomLife.kt).
//  - Every moment has a source and weight: a book eases out of its shelf (small and dim at first), drifts
//    slowly with a wobble and gentle banking and goes back; a page lifts from a desk, flutters and glides
//    down to lie on the floor; a crane takes off from a shelf edge with a few slow wingbeats.
//  - Sprites are lit by the room (day / night tint, warmer near lamps and fire), smaller, slower and hazier
//    further away, and cast a faint soft shadow on the surface below them. Lamps they pass brighten a little.
//  - Code only places, moves, turns, scales, fades and tints the painted lw_* sprites, plus soft light.
// ---------------------------------------------------------------------------

private const val MS_BOOK = 0 // closed book: banks and wobbles
private const val MS_OPEN_BOOK = 1 // open book: pages ripple in the draught
private const val MS_TABLE_BOOK = 2 // a closed book on a table opens (alt sprite), its pages turn, it closes
private const val MS_PAGE = 3 // a loose page: flutters, then glides down
private const val MS_CRANE = 4 // a paper crane: a few slow wingbeats (alt = wings-up frame), then a glide
private const val MS_MOTH = 5 // a moth of light circling a lamp
private const val MS_KOI = 6 // a koi of light swimming past in the garden
private const val MS_LANTERN = 7 // a sky lantern rising
private const val MS_LEAF = 8 // a leaf tumbling down
private const val MS_GLINT = 9 // a single glint of light (a snowflake catching the moon)

private const val ME_FADE = 0 // appears in place, fading in as it moves
private const val ME_SHELF = 1 // slides out of a shelf: small and dim at first
private const val ME_SURFACE = 2 // rests on a surface while it fades in, then lifts

private const val MX_FADE = 0
private const val MX_SHELF = 1 // slides back into the shelf
private const val MX_SETTLE = 2 // lies down on the surface below, rests, then fades

private const val SURFACE_IN = 2.2f
private const val SETTLE_OUT = 2.4f

/** Seconds into the room view before the first moment (the UI has gone and the camera has settled). */
private const val MAGIC_FIRST = 5.5f
private const val MAGIC_TWO_PI = 6.2831855f

/** One painted sprite's part in a moment; paths are x, y, depth triples in painting fractions. */
private class MagicActor(
    val style: Int,
    val sprite: Int,
    val alt: Int,
    val start: Float,
    val dur: Float,
    val hold: Float,
    /** Drawn height in units of 2/3 of the painting's height (the portrait painting's width). */
    val size: Float,
    val pathP: FloatArray,
    val pathW: FloatArray,
    val surfP: Float,
    val surfW: Float,
    val clipP: FloatArray?,
    val clipW: FloatArray?,
    val enter: Int,
    val exit: Int
) {
    val inT: Float = if (enter == ME_SURFACE) SURFACE_IN else 0f
    val outT: Float = if (exit == MX_SETTLE) SETTLE_OUT else 0f
    val end: Float = start + inT + dur + hold + outT
    val luminous: Boolean = style == MS_MOTH || style == MS_LANTERN || style == MS_GLINT || style == MS_CRANE || style == MS_KOI
}

/** [lit]: 0 any time, 1 by day only, 2 by night only. */
private class MagicMoment(val lit: Int, val actors: Array<MagicActor>) {
    val length: Float = actors.maxOf { it.end }
}

private class MagicRoom(
    val sprites: IntArray,
    val dayTint: Color,
    val nightTint: Color,
    /** The whole scene sways sideways by this much (units) with the train. */
    val sway: Float,
    val lightsP: FloatArray,
    val lightsW: FloatArray,
    val moments: Array<MagicMoment>
)

/** Which moment plays: lives in [RoomTourState] so a rotation does not restart it. Mutated in draw only. */
internal class MagicDirector {
    var moment = -1
    var startAt = 0f
    var nextAt = MAGIC_FIRST
    var cursor = 0
    var seq = 0

    fun reset(visit: Int) {
        moment = -1
        startAt = 0f
        nextAt = MAGIC_FIRST
        cursor = visit
        seq = 0
    }
}

private fun magicHash(n: Float): Float {
    val v = sin(n * 78.233f) * 43758.547f
    return v - floor(v)
}

/** Advances the scene: ends the current moment, waits a calm 8–20 s, picks the next one for the light. */
private fun MagicDirector.update(room: MagicRoom, t: Float, night: Boolean) {
    val moments = room.moments
    if (moment >= moments.size) moment = -1
    if (moment >= 0 && t >= startAt + moments[moment].length) {
        moment = -1
        nextAt = t + 8f + 12f * magicHash(seq + 0.37f)
        seq += 1
    }
    if (moment < 0 && t >= nextAt) {
        for (k in moments.indices) {
            val idx = (cursor + k) % moments.size
            val lit = moments[idx].lit
            if (lit == 0 || (lit == 1 && !night) || (lit == 2 && night)) {
                moment = idx
                cursor = idx + 1
                startAt = t
                break
            }
        }
        if (moment < 0) nextAt = t + 5f
    }
}

private fun magicSmooth(x: Float): Float {
    val c = x.coerceIn(0f, 1f)
    return c * c * (3f - 2f * c)
}

private fun magicEase(x: Float): Float = 0.5f - 0.5f * cos(PI.toFloat() * x.coerceIn(0f, 1f))

/** Catmull-Rom through a path of x, y, z triples at [e] in 0..1; writes x, y, z into [o] at [at]. */
private fun magicPathAt(p: FloatArray, e: Float, o: FloatArray, at: Int) {
    val n = p.size / 3
    if (n <= 1) {
        o[at] = p[0]
        o[at + 1] = p[1]
        o[at + 2] = p[2]
        return
    }
    val s = e.coerceIn(0f, 1f) * (n - 1)
    var i = floor(s).toInt()
    if (i > n - 2) i = n - 2
    val f = s - i
    val i0 = if (i > 0) i - 1 else 0
    val i2 = i + 1
    val i3 = if (i + 2 < n) i + 2 else n - 1
    val f2 = f * f
    val f3 = f2 * f
    for (k in 0..2) {
        val p0 = p[i0 * 3 + k]
        val p1 = p[i * 3 + k]
        val p2 = p[i2 * 3 + k]
        val p3 = p[i3 * 3 + k]
        o[at + k] = 0.5f * (2f * p1 + (p2 - p0) * f + (2f * p0 - 5f * p1 + 4f * p2 - p3) * f2 + (3f * p1 - p0 - 3f * p2 + p3) * f3)
    }
}

private const val TINT_N = 5
private const val TINT_W = 4
private const val TINT_B = 8

/** Px mapping for one layer size and painting, unit brushes and the tint filters; nothing per frame. */
private class MagicCache(val w: Float, val h: Float, val dp: Float, val frame: RoomFrame, room: MagicRoom) {
    val pw = frame.paintW(w, h)
    val ph = frame.paintH(w, h)
    val unit = ph * 2f / 3f
    val offX = frame.offX(w, h)
    val offY = frame.offY(w, h)
    fun x(fx: Float): Float = offX + fx * pw
    fun y(fy: Float): Float = offY + fy * ph

    val lights: FloatArray = if (frame.wide) room.lightsW else room.lightsP

    val gold = magicGlow(Color(0xFFFFD98A))
    val warm = magicGlow(Color(0xFFFFB861))
    val cool = magicGlow(Color(0xFFDCEBFF))
    val shadow = Brush.radialGradient(
        0f to Color.Black.copy(alpha = 0.55f),
        0.5f to Color.Black.copy(alpha = 0.22f),
        1f to Color.Transparent,
        center = Offset.Zero,
        radius = 1f
    )

    /** Scratch: path point (x, y, z) and a point a little further on. */
    val o = FloatArray(6)

    private val dayTint = room.dayTint
    private val nightTint = room.nightTint
    private val filters = arrayOfNulls<ColorFilter>(2 * TINT_N * TINT_W * TINT_B)

    /**
     * The room's light on a sprite, quantised so each filter is built once: [n] night blend, [warmth] near a
     * lamp or the fire, [bright] depth haze and shelf shade; luminous sprites take only a little of the tint.
     */
    fun filter(n: Float, warmth: Float, bright: Float, luminous: Boolean): ColorFilter {
        val ni = (n.coerceIn(0f, 1f) * (TINT_N - 1) + 0.5f).toInt()
        val wi = (warmth.coerceIn(0f, 1f) * (TINT_W - 1) + 0.5f).toInt()
        val bi = (((bright.coerceIn(0.4f, 1f) - 0.4f) / 0.6f) * (TINT_B - 1) + 0.5f).toInt()
        val li = if (luminous) 1 else 0
        val idx = ((li * TINT_N + ni) * TINT_W + wi) * TINT_B + bi
        val cached = filters[idx]
        if (cached != null) return cached
        val nq = ni / (TINT_N - 1f)
        val wq = wi / (TINT_W - 1f)
        val bq = 0.4f + 0.6f * bi / (TINT_B - 1f)
        val room = lerp(dayTint, nightTint, nq)
        val lit = if (luminous) lerp(Color.White, room, 0.25f) else room
        val warmed = lerp(lit, Color(0xFFFFC98C), 0.40f * wq)
        val c = Color(
            (warmed.red * bq).coerceIn(0f, 1f),
            (warmed.green * bq).coerceIn(0f, 1f),
            (warmed.blue * bq).coerceIn(0f, 1f)
        )
        val made = ColorFilter.tint(c, BlendMode.Modulate)
        filters[idx] = made
        return made
    }
}

private fun magicGlow(c: Color): Brush = Brush.radialGradient(
    0f to c.copy(alpha = 0.85f),
    0.3f to c.copy(alpha = 0.38f),
    1f to Color.Transparent,
    center = Offset.Zero,
    radius = 1f
)

@Composable
internal fun RoomMagicLayer(
    theme: AppVisualTheme,
    frame: RoomFrame,
    tour: RoomTourState,
    nightMix: State<Float>,
    modifier: Modifier = Modifier
) {
    val room = remember(theme) { magicRoomFor(theme) } ?: return
    val context = LocalContext.current
    val sprites = remember(theme) { mutableStateOf<Array<ImageBitmap>?>(null) }
    LaunchedEffect(room) {
        val res = context.resources
        val decoded = withContext(Dispatchers.Default) { decodeRoomSprites(res, room.sprites) }
        sprites.value = decoded
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val cache = MagicCache(size.width, size.height, 1.dp.toPx(), frame, room)
                onDrawBehind { // kt_check:ignore (CacheDrawScope member)
                    drawRoomMagic(room, cache, sprites.value, tour, nightMix.value)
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

private fun DrawScope.magicSprite(
    img: ImageBitmap,
    x: Float,
    y: Float,
    heightPx: Float,
    rot: Float,
    sx: Float,
    sy: Float,
    alpha: Float,
    filter: ColorFilter
) {
    if (alpha <= 0.004f || heightPx < 1f || img.height <= 0) return
    val k = heightPx / img.height
    withTransform({
        translate(left = x, top = y)
        rotate(degrees = rot, pivot = Offset.Zero)
        scale(scaleX = k * sx, scaleY = k * sy, pivot = Offset.Zero)
    }) {
        drawImage(img, topLeft = Offset(-img.width / 2f, -img.height / 2f), alpha = alpha.coerceIn(0f, 1f), colorFilter = filter)
    }
}

private fun DrawScope.drawRoomMagic(room: MagicRoom, c: MagicCache, imgs: Array<ImageBitmap>?, tour: RoomTourState, n: Float) {
    val out = tour.magic
    if (out <= 0.003f || imgs == null) return
    val t = tour.seconds
    val director = tour.director
    director.update(room, t, n >= 0.5f)
    val mi = director.moment
    if (mi < 0) return
    val moment = room.moments[mi]
    val local = t - director.startAt
    // Depth parallax: near magic moves a little further than the painting as the camera drifts.
    var parX = 0f
    var parY = 0f
    val blend = tour.cameraBlend
    if (blend > 0f) {
        val s = RoomTourCamera.scale(t, false)
        parX = RoomTourCamera.panX(t, s, c.w, c.h, false, c.frame) * blend * 0.35f
        parY = RoomTourCamera.panY(t, s, c.w, c.h, false, c.frame) * blend * 0.35f
    }
    val swayX = room.sway * c.unit * (sin(t * 1.3f) + 0.33f * sin(t * 3.1f))
    for (a in moment.actors) {
        val tl = local - a.start
        if (tl < 0f || tl > a.end - a.start) continue
        drawMagicActor(a, c, imgs, tl, t, n, out, parX, parY, swayX)
    }
}

private fun DrawScope.drawMagicActor(
    a: MagicActor,
    c: MagicCache,
    imgs: Array<ImageBitmap>,
    tl: Float,
    t: Float,
    n: Float,
    out: Float,
    parX: Float,
    parY: Float,
    swayX: Float
) {
    if (a.sprite >= imgs.size) return
    val wide = c.frame.wide
    val path = if (wide) a.pathW else a.pathP
    val surf = if (wide) a.surfW else a.surfP
    val clip = if (wide) a.clipW else a.clipP
    val ph = a.start * 1.7f + a.sprite * 0.9f
    // Timeline: rest (surface) → travel → hold → settle-out.
    val tau = (tl - a.inT).coerceIn(0f, a.dur)
    val u = if (a.dur > 0f) tau / a.dur else 1f
    val resting = tl < a.inT
    val afterTravel = tl > a.inT + a.dur
    val outLocal = tl - (a.inT + a.dur + a.hold)
    val e = when (a.style) {
        MS_LANTERN, MS_GLINT, MS_KOI -> u
        else -> magicEase(u)
    }
    val o = c.o
    magicPathAt(path, e, o, 0)
    val ahead = if (e < 0.985f) e + 0.012f else e
    val behind = if (e < 0.985f) e else e - 0.012f
    magicPathAt(path, ahead, o, 3)
    var vx = (o[3] - o[0]) * c.pw
    var vy = (o[4] - o[1]) * c.ph
    if (ahead == e) {
        magicPathAt(path, behind, o, 3)
        vx = (o[0] - o[3]) * c.pw
        vy = (o[1] - o[4]) * c.ph
        magicPathAt(path, e, o, 0)
    }
    val fz = o[2]
    var x = c.x(o[0])
    var y = c.y(o[1])
    val movingRight = vx >= 0f
    val pitch = if (abs(vx) + abs(vy) < 0.001f) 0f else {
        val hd = if (movingRight) atan2(vy, vx) else atan2(-vy, -vx)
        hd * 180f / PI.toFloat()
    }
    // Light: fade in and out the way the moment's source asks.
    var alpha = 1f
    var bright = 1f
    var scaleK = 1f
    when (a.enter) {
        ME_SURFACE -> alpha *= magicSmooth(tl / a.inT)
        ME_SHELF -> {
            val k = magicSmooth(u / 0.16f)
            alpha *= magicSmooth(tau / 1.4f)
            scaleK *= 0.6f + 0.4f * k
            bright *= 0.45f + 0.55f * k
        }
        else -> alpha *= magicSmooth(tau / 1.6f)
    }
    when (a.exit) {
        MX_SETTLE -> if (outLocal > 0f) alpha *= 1f - magicSmooth(outLocal / a.outT)
        MX_SHELF -> {
            val k = magicSmooth((1f - u) / 0.16f)
            alpha *= magicSmooth((a.dur - tau) / 1.4f)
            scaleK *= 0.6f + 0.4f * k
            bright *= 0.45f + 0.55f * k
        }
        else -> alpha *= magicSmooth((a.dur - tau) / 1.6f)
    }
    if (a.style == MS_GLINT) alpha = sin(PI.toFloat() * u).coerceAtLeast(0f)
    // Depth: further is smaller, dimmer and a little hazier.
    val depthK = ((fz - 0.55f) / 0.5f).coerceIn(0f, 1f)
    bright *= 0.78f + 0.22f * depthK
    alpha *= (0.72f + 0.28f * depthK) * out
    if (alpha <= 0.004f) return
    // Resting on / lifting from a surface, and lying back down on one.
    var sy = 1f
    var sx = 1f
    var flat = 0f
    if (a.enter == ME_SURFACE) flat = if (resting) 1f else 1f - magicSmooth(u / 0.12f)
    if (a.exit == MX_SETTLE) flat = max(flat, if (afterTravel) 1f else magicSmooth((u - 0.88f) / 0.12f))
    sy *= 1f - 0.45f * flat
    val air = 1f - flat
    var rot = 0f
    val img = a.sprite
    var altW = 0f
    val heightPx = a.size * c.unit * fz * scaleK
    when (a.style) {
        MS_BOOK, MS_OPEN_BOOK -> {
            rot = (pitch * 0.3f).coerceIn(-12f, 12f) + 3f * sin(t * 0.9f + ph)
            y += 0.004f * c.unit * sin(t * 0.8f + ph)
            if (a.style == MS_OPEN_BOOK) {
                sy *= 1f - 0.05f * (0.5f + 0.5f * sin(t * 2.4f + ph))
                sx *= 1f + 0.02f * sin(t * 2.4f + ph + 1f)
            }
            rot *= air
        }
        MS_TABLE_BOOK -> {
            rot = 2f * sin(t * 0.6f + ph) * air
            val open = magicSmooth((u - 0.18f) / 0.12f) * (1f - magicSmooth((u - 0.80f) / 0.10f))
            altW = if (a.alt >= 0) open else 0f
            // Three pages turn by themselves while it lies open.
            for (k in 0 until 3) {
                val v = (u - (0.36f + 0.14f * k)) / 0.08f
                if (v > 0f && v < 1f) {
                    val turn = sin(PI.toFloat() * v)
                    sx *= 1f - 0.14f * turn
                    magicDisc(c.gold, x + (v - 0.5f) * heightPx * 0.8f, y - heightPx * 0.1f, heightPx * 0.5f, 0.28f * turn * alpha)
                }
            }
        }
        MS_PAGE -> {
            val flutter = 1f - magicSmooth((u - 0.15f) / 0.5f)
            rot = (pitch * 0.25f).coerceIn(-10f, 10f) + 12f * flutter * sin(t * 3.6f + ph) + 5f * sin(t * 1.1f + ph)
            sy *= 1f - 0.22f * flutter * (0.5f + 0.5f * sin(t * 7.5f + ph)) * air
            rot *= air
        }
        MS_CRANE -> {
            val beats = 1f - magicSmooth((u - 0.32f) / 0.2f)
            val wingUp = 0.5f + 0.5f * sin(MAGIC_TWO_PI * 0.55f * tau + ph)
            altW = if (a.alt >= 0 && !resting) beats * wingUp * air else 0f
            y -= beats * wingUp * 0.006f * c.unit
            rot = (pitch * 0.3f).coerceIn(-10f, 10f) * air
            if (movingRight) sx = -sx
        }
        MS_MOTH -> {
            sx *= 0.65f + 0.35f * abs(sin(t * 9f + ph))
            rot = 12f * sin(t * 1.7f + ph)
        }
        MS_KOI -> {
            rot = pitch.coerceIn(-28f, 28f) + 5f * sin(t * 2.4f + ph)
            sy *= 1f + 0.05f * sin(t * 2.4f + ph + 1.2f)
            if (!movingRight) sx = -sx
            alpha *= 0.85f
        }
        MS_LANTERN -> rot = 2.5f * sin(t * 0.7f + ph)
        MS_LEAF -> {
            rot = (40f * sin(t * 0.9f + ph) + 18f * sin(t * 0.37f + ph * 2f)) * air
            sx *= 0.35f + 0.65f * abs(cos(t * 1.2f + ph)) * air + 0.65f * (1f - air)
        }
        MS_GLINT -> {
            val br = 0.85f + 0.15f * sin(t * 2f + ph)
            sx *= br
            sy *= br
            rot = 20f * u
        }
        else -> Unit
    }
    x += (fz - 1f) * parX + swayX
    y += (fz - 1f) * parY
    // Warmth from the lamps and fire it passes, and the lamps' answering brightening.
    var warmth = 0f
    val lights = c.lights
    val reach = 0.16f * c.unit
    var li = 0
    while (li + 1 < lights.size) {
        val lx = c.x(lights[li])
        val ly = c.y(lights[li + 1])
        val dx = x - lx
        val dy = y - ly
        val d = kotlin.math.sqrt(dx * dx + dy * dy)
        if (d < reach) {
            val near = 1f - d / reach
            if (near > warmth) warmth = near
            val fl = 0.85f + 0.15f * sin(t * 9.1f + li) * sin(t * 5.3f + li * 2f)
            magicDisc(c.warm, lx, ly, 0.10f * c.unit, 0.16f * near * alpha * fl)
        }
        li += 2
    }
    // A faint soft shadow on the surface below.
    if (surf >= 0f && a.style != MS_GLINT && !a.luminous) {
        val sYpx = c.y(surf)
        val above = (sYpx - y) / c.unit
        if (above > -0.02f && above < 0.25f) {
            val k = 1f - (above.coerceAtLeast(0f) / 0.25f)
            val sw = heightPx * 0.9f * (1f + above * 2f)
            translate(left = x, top = sYpx) {
                scale(scaleX = sw, scaleY = sw * 0.16f, pivot = Offset.Zero) {
                    drawCircle(c.shadow, radius = 1f, center = Offset.Zero, alpha = (0.30f * k * alpha * (1f - 0.4f * n)).coerceIn(0f, 1f))
                }
            }
        }
    }
    // Self-lit magic carries a soft halo.
    if (a.luminous) {
        val halo = when (a.style) {
            MS_LANTERN -> c.warm
            MS_GLINT, MS_KOI -> c.cool
            else -> c.gold
        }
        val hk = if (a.style == MS_LANTERN) 1.4f else 0.9f
        val fl = if (a.style == MS_LANTERN) 0.85f + 0.15f * sin(t * 7.3f + ph) else 1f
        magicDisc(halo, x, y, heightPx * hk, (0.30f + 0.15f * n) * alpha * fl)
    }
    val filter = c.filter(n, warmth, bright, a.luminous)
    val base = imgs[img]
    if (clip != null) {
        clipRect(left = c.x(clip[0]), top = c.y(clip[1]), right = c.x(clip[2]), bottom = c.y(clip[3])) {
            magicSprite(base, x, y, heightPx, rot, sx, sy, alpha * (1f - altW), filter)
            if (altW > 0.001f && a.alt in imgs.indices) magicSprite(imgs[a.alt], x, y, heightPx, rot, sx, sy, alpha * altW, filter)
        }
    } else {
        magicSprite(base, x, y, heightPx, rot, sx, sy, alpha * (1f - altW), filter)
        if (altW > 0.001f && a.alt in imgs.indices) magicSprite(imgs[a.alt], x, y, heightPx, rot, sx, sy, alpha * altW, filter)
    }
}

// ---------------------------------------------------------------------------
// v3.4 room-view moments, GENERATED from working/v34/rooms_work/anchors.py (gen_kotlin.py).
// Paths are x, y, depth triples in fractions of the portrait (P) and wide (W) paintings.
// ---------------------------------------------------------------------------

private fun magicRoomFor(theme: AppVisualTheme): MagicRoom? = when (theme) {
    AppVisualTheme.VINTAGE_STUDY -> MagicRoom(
        sprites = intArrayOf(R.drawable.lw_magic_book_1, R.drawable.lw_magic_page_2, R.drawable.lw_magic_moth),
        dayTint = Color(1.0f, 0.93f, 0.84f),
        nightTint = Color(0.8f, 0.7f, 0.62f),
        sway = 0.0f,
        lightsP = floatArrayOf(0.06f, 0.58f),
        lightsW = floatArrayOf(0.323f, 0.57f),
        moments = arrayOf(
            MagicMoment(
                lit = 0,
                actors = arrayOf(
                    MagicActor(
                        style = MS_OPEN_BOOK, sprite = 0, alt = -1, start = 0.0f, dur = 16.0f, hold = 0.0f, size = 0.131f,
                        pathP = floatArrayOf(0.95f, 0.4f, 0.8f, 0.9f, 0.4f, 0.84f, 0.84f, 0.36f, 0.9f, 0.62f, 0.32f, 1.0f, 0.4f, 0.38f, 1.04f, 0.3f, 0.5f, 1.05f, 0.5f, 0.58f, 1.0f, 0.75f, 0.5f, 0.92f, 0.88f, 0.44f, 0.84f, 0.95f, 0.44f, 0.8f),
                        pathW = floatArrayOf(0.88f, 0.38f, 0.8f, 0.84f, 0.38f, 0.84f, 0.78f, 0.33f, 0.9f, 0.62f, 0.28f, 1.0f, 0.46f, 0.34f, 1.04f, 0.4f, 0.46f, 1.05f, 0.55f, 0.52f, 1.0f, 0.7f, 0.44f, 0.92f, 0.8f, 0.4f, 0.84f, 0.86f, 0.4f, 0.8f),
                        surfP = -1.0f, surfW = -1.0f,
                        clipP = null, clipW = null,
                        enter = ME_SHELF, exit = MX_SHELF
                    )
                )
            ),
            MagicMoment(
                lit = 0,
                actors = arrayOf(
                    MagicActor(
                        style = MS_PAGE, sprite = 1, alt = -1, start = 0.0f, dur = 13.0f, hold = 2.0f, size = 0.065f,
                        pathP = floatArrayOf(0.25f, 0.76f, 1.0f, 0.27f, 0.7f, 1.0f, 0.35f, 0.66f, 1.0f, 0.42f, 0.72f, 1.0f, 0.48f, 0.84f, 1.0f, 0.52f, 0.93f, 1.0f),
                        pathW = floatArrayOf(0.42f, 0.63f, 1.0f, 0.44f, 0.57f, 1.0f, 0.5f, 0.54f, 1.0f, 0.56f, 0.62f, 1.0f, 0.6f, 0.74f, 1.0f, 0.62f, 0.84f, 1.0f),
                        surfP = 0.95f, surfW = 0.86f,
                        clipP = null, clipW = null,
                        enter = ME_SURFACE, exit = MX_SETTLE
                    )
                )
            ),
            MagicMoment(
                lit = 2,
                actors = arrayOf(
                    MagicActor(
                        style = MS_MOTH, sprite = 2, alt = -1, start = 0.0f, dur = 14.0f, hold = 0.0f, size = 0.043f,
                        pathP = floatArrayOf(0.3f, 0.4f, 1.0f, 0.137f, 0.55f, 1.0f, 0.149f, 0.588f, 1.0f, 0.119f, 0.604f, 1.0f, 0.097f, 0.592f, 1.0f, 0.073f, 0.572f, 1.0f, 0.084f, 0.534f, 1.0f, 0.115f, 0.541f, 1.0f, 0.133f, 0.556f, 1.0f, 0.147f, 0.591f, 1.0f, 0.118f, 0.612f, 1.0f, 0.4f, 0.3f, 0.9f),
                        pathW = floatArrayOf(0.45f, 0.35f, 1.0f, 0.341f, 0.527f, 1.0f, 0.358f, 0.554f, 1.0f, 0.336f, 0.575f, 1.0f, 0.317f, 0.571f, 1.0f, 0.294f, 0.562f, 1.0f, 0.295f, 0.528f, 1.0f, 0.321f, 0.525f, 1.0f, 0.339f, 0.533f, 1.0f, 0.356f, 0.557f, 1.0f, 0.337f, 0.582f, 1.0f, 0.55f, 0.28f, 0.9f),
                        surfP = -1.0f, surfW = -1.0f,
                        clipP = null, clipW = null,
                        enter = ME_FADE, exit = MX_FADE
                    )
                )
            )
        )
    )
    AppVisualTheme.BOTANICAL -> MagicRoom(
        sprites = intArrayOf(R.drawable.lw_leaf_4, R.drawable.lw_magic_moth, R.drawable.lw_magic_koi_2),
        dayTint = Color(1.0f, 0.97f, 0.9f),
        nightTint = Color(0.76f, 0.82f, 0.8f),
        sway = 0.0f,
        lightsP = floatArrayOf(0.22f, 0.12f, 0.82f, 0.13f),
        lightsW = floatArrayOf(0.339f, 0.126f, 0.644f, 0.155f),
        moments = arrayOf(
            MagicMoment(
                lit = 0,
                actors = arrayOf(
                    MagicActor(
                        style = MS_LEAF, sprite = 0, alt = -1, start = 0.0f, dur = 14.0f, hold = 2.0f, size = 0.051f,
                        pathP = floatArrayOf(0.8f, 0.18f, 1.0f, 0.74f, 0.3f, 1.0f, 0.82f, 0.42f, 1.0f, 0.7f, 0.55f, 1.0f, 0.76f, 0.68f, 1.0f, 0.66f, 0.8f, 1.0f, 0.62f, 0.86f, 1.0f),
                        pathW = floatArrayOf(0.644f, 0.2f, 1.0f, 0.6f, 0.32f, 1.0f, 0.67f, 0.44f, 1.0f, 0.58f, 0.56f, 1.0f, 0.63f, 0.68f, 1.0f, 0.55f, 0.8f, 1.0f, 0.52f, 0.85f, 1.0f),
                        surfP = 0.87f, surfW = 0.86f,
                        clipP = null, clipW = null,
                        enter = ME_FADE, exit = MX_SETTLE
                    )
                )
            ),
            MagicMoment(
                lit = 0,
                actors = arrayOf(
                    MagicActor(
                        style = MS_MOTH, sprite = 1, alt = -1, start = 0.0f, dur = 15.0f, hold = 0.0f, size = 0.046f,
                        pathP = floatArrayOf(0.1f, 0.64f, 1.0f, 0.18f, 0.5f, 1.0f, 0.14f, 0.36f, 1.0f, 0.24f, 0.24f, 1.0f, 0.28f, 0.16f, 1.0f, 0.2f, 0.12f, 1.0f, 0.17f, 0.18f, 1.0f, 0.26f, 0.2f, 1.0f, 0.4f, 0.12f, 1.0f, 0.55f, 0.05f, 1.0f),
                        pathW = floatArrayOf(0.2f, 0.62f, 1.0f, 0.24f, 0.48f, 1.0f, 0.22f, 0.36f, 1.0f, 0.3f, 0.24f, 1.0f, 0.34f, 0.17f, 1.0f, 0.3f, 0.12f, 1.0f, 0.36f, 0.16f, 1.0f, 0.45f, 0.12f, 1.0f, 0.55f, 0.06f, 1.0f),
                        surfP = -1.0f, surfW = -1.0f,
                        clipP = null, clipW = null,
                        enter = ME_SURFACE, exit = MX_FADE
                    )
                )
            ),
            MagicMoment(
                lit = 2,
                actors = arrayOf(
                    MagicActor(
                        style = MS_KOI, sprite = 2, alt = -1, start = 0.0f, dur = 16.0f, hold = 0.0f, size = 0.087f,
                        pathP = floatArrayOf(0.3f, 0.55f, 0.6f, 0.45f, 0.5f, 0.6f, 0.6f, 0.53f, 0.6f, 0.74f, 0.48f, 0.6f),
                        pathW = floatArrayOf(0.38f, 0.55f, 0.6f, 0.5f, 0.5f, 0.6f, 0.62f, 0.53f, 0.6f, 0.74f, 0.48f, 0.6f),
                        surfP = -1.0f, surfW = -1.0f,
                        clipP = floatArrayOf(0.32f, 0.1f, 0.72f, 0.8f), clipW = floatArrayOf(0.4f, 0.12f, 0.72f, 0.8f),
                        enter = ME_FADE, exit = MX_FADE
                    )
                )
            )
        )
    )
    AppVisualTheme.GRAND_LIBRARY,
    AppVisualTheme.CASTLE_LIBRARY,
    AppVisualTheme.ENCHANTED_ARCHIVE -> MagicRoom(
        sprites = intArrayOf(R.drawable.lw_magic_book_1, R.drawable.lw_magic_page_2, R.drawable.lw_magic_lantern),
        dayTint = Color(1.0f, 0.95f, 0.88f),
        nightTint = Color(0.9f, 0.8f, 0.7f),
        sway = 0.0f,
        lightsP = floatArrayOf(0.12f, 0.06f, 0.24f, 0.1f, 0.82f, 0.07f, 0.72f, 0.11f, 0.45f, 0.08f, 0.62f, 0.22f),
        lightsW = floatArrayOf(0.196f, 0.04f, 0.803f, 0.042f, 0.267f, 0.165f, 0.728f, 0.163f, 0.667f, 0.199f, 0.384f, 0.207f),
        moments = arrayOf(
            MagicMoment(
                lit = 0,
                actors = arrayOf(
                    MagicActor(
                        style = MS_OPEN_BOOK, sprite = 0, alt = -1, start = 0.0f, dur = 16.0f, hold = 0.0f, size = 0.123f,
                        pathP = floatArrayOf(0.08f, 0.45f, 0.8f, 0.13f, 0.45f, 0.84f, 0.22f, 0.4f, 0.9f, 0.4f, 0.3f, 1.0f, 0.6f, 0.28f, 1.0f, 0.78f, 0.36f, 0.9f, 0.87f, 0.44f, 0.84f, 0.92f, 0.46f, 0.8f),
                        pathW = floatArrayOf(0.1f, 0.42f, 0.8f, 0.15f, 0.42f, 0.84f, 0.22f, 0.38f, 0.9f, 0.35f, 0.3f, 1.0f, 0.48f, 0.26f, 1.0f, 0.6f, 0.34f, 0.9f, 0.66f, 0.44f, 0.84f, 0.7f, 0.47f, 0.8f),
                        surfP = -1.0f, surfW = -1.0f,
                        clipP = null, clipW = null,
                        enter = ME_SHELF, exit = MX_SHELF
                    )
                )
            ),
            MagicMoment(
                lit = 0,
                actors = arrayOf(
                    MagicActor(
                        style = MS_PAGE, sprite = 1, alt = -1, start = 0.0f, dur = 15.0f, hold = 0.0f, size = 0.065f,
                        pathP = floatArrayOf(0.3f, 0.24f, 0.85f, 0.45f, 0.14f, 0.8f, 0.62f, 0.12f, 0.75f, 0.72f, 0.2f, 0.8f, 0.6f, 0.28f, 0.9f, 0.42f, 0.3f, 0.95f, 0.3f, 0.36f, 1.0f, 0.22f, 0.44f, 1.0f),
                        pathW = floatArrayOf(0.3f, 0.2f, 0.85f, 0.4f, 0.1f, 0.8f, 0.52f, 0.08f, 0.75f, 0.6f, 0.14f, 0.8f, 0.52f, 0.22f, 0.9f, 0.4f, 0.24f, 0.95f, 0.32f, 0.3f, 1.0f, 0.26f, 0.38f, 1.0f),
                        surfP = -1.0f, surfW = -1.0f,
                        clipP = null, clipW = null,
                        enter = ME_FADE, exit = MX_FADE
                    )
                )
            ),
            MagicMoment(
                lit = 0,
                actors = arrayOf(
                    MagicActor(
                        style = MS_LANTERN, sprite = 2, alt = -1, start = 0.0f, dur = 22.0f, hold = 0.0f, size = 0.095f,
                        pathP = floatArrayOf(0.55f, 0.8f, 0.6f, 0.52f, 0.3f, 0.55f, 0.5f, 0.1f, 0.5f),
                        pathW = floatArrayOf(0.5f, 0.8f, 0.6f, 0.48f, 0.35f, 0.55f, 0.47f, 0.12f, 0.5f),
                        surfP = -1.0f, surfW = -1.0f,
                        clipP = null, clipW = null,
                        enter = ME_FADE, exit = MX_FADE
                    )
                )
            )
        )
    )
    AppVisualTheme.MONSOON_HAVELI -> MagicRoom(
        sprites = intArrayOf(R.drawable.lw_magic_moth, R.drawable.lw_magic_koi_1, R.drawable.lw_magic_book_4),
        dayTint = Color(1.0f, 0.94f, 0.84f),
        nightTint = Color(0.9f, 0.72f, 0.52f),
        sway = 0.0f,
        lightsP = floatArrayOf(0.6f, 0.15f, 0.1f, 0.62f, 0.82f, 0.57f, 0.72f, 0.68f),
        lightsW = floatArrayOf(0.865f, 0.207f, 0.112f, 0.232f, 0.24f, 0.582f, 0.699f, 0.556f),
        moments = arrayOf(
            MagicMoment(
                lit = 2,
                actors = arrayOf(
                    MagicActor(
                        style = MS_MOTH, sprite = 0, alt = -1, start = 0.0f, dur = 14.0f, hold = 0.0f, size = 0.043f,
                        pathP = floatArrayOf(0.7f, 0.32f, 1.0f, 0.622f, 0.188f, 1.0f, 0.594f, 0.21f, 1.0f, 0.574f, 0.177f, 1.0f, 0.579f, 0.149f, 1.0f, 0.59f, 0.117f, 1.0f, 0.624f, 0.122f, 1.0f, 0.625f, 0.159f, 1.0f, 0.616f, 0.184f, 1.0f, 0.591f, 0.207f, 1.0f, 0.567f, 0.178f, 1.0f, 0.4f, 0.12f, 0.9f),
                        pathW = floatArrayOf(0.78f, 0.34f, 1.0f, 0.847f, 0.224f, 1.0f, 0.83f, 0.197f, 1.0f, 0.851f, 0.175f, 1.0f, 0.871f, 0.178f, 1.0f, 0.894f, 0.188f, 1.0f, 0.893f, 0.221f, 1.0f, 0.867f, 0.225f, 1.0f, 0.849f, 0.218f, 1.0f, 0.832f, 0.194f, 1.0f, 0.85f, 0.169f, 1.0f, 0.72f, 0.1f, 0.9f),
                        surfP = -1.0f, surfW = -1.0f,
                        clipP = null, clipW = null,
                        enter = ME_FADE, exit = MX_FADE
                    )
                )
            ),
            MagicMoment(
                lit = 0,
                actors = arrayOf(
                    MagicActor(
                        style = MS_KOI, sprite = 1, alt = -1, start = 0.0f, dur = 15.0f, hold = 0.0f, size = 0.087f,
                        pathP = floatArrayOf(0.18f, 0.61f, 0.7f, 0.4f, 0.59f, 0.7f, 0.58f, 0.61f, 0.7f, 0.78f, 0.59f, 0.7f, 0.92f, 0.61f, 0.7f),
                        pathW = floatArrayOf(0.35f, 0.56f, 0.7f, 0.45f, 0.54f, 0.7f, 0.54f, 0.56f, 0.7f, 0.64f, 0.54f, 0.7f),
                        surfP = -1.0f, surfW = -1.0f,
                        clipP = floatArrayOf(0.2f, 0.05f, 0.88f, 0.65f), clipW = floatArrayOf(0.37f, 0.06f, 0.625f, 0.6f),
                        enter = ME_FADE, exit = MX_FADE
                    )
                )
            ),
            MagicMoment(
                lit = 0,
                actors = arrayOf(
                    MagicActor(
                        style = MS_BOOK, sprite = 2, alt = -1, start = 0.0f, dur = 14.0f, hold = 0.0f, size = 0.102f,
                        pathP = floatArrayOf(0.25f, 0.8f, 1.0f, 0.26f, 0.76f, 1.0f, 0.3f, 0.66f, 1.0f, 0.4f, 0.6f, 1.0f, 0.36f, 0.54f, 1.0f, 0.28f, 0.6f, 1.0f, 0.26f, 0.72f, 1.0f, 0.25f, 0.8f, 1.0f),
                        pathW = floatArrayOf(0.17f, 0.6f, 1.0f, 0.18f, 0.56f, 1.0f, 0.22f, 0.46f, 1.0f, 0.3f, 0.4f, 1.0f, 0.27f, 0.34f, 1.0f, 0.2f, 0.4f, 1.0f, 0.18f, 0.52f, 1.0f, 0.17f, 0.6f, 1.0f),
                        surfP = 0.82f, surfW = 0.615f,
                        clipP = null, clipW = null,
                        enter = ME_SURFACE, exit = MX_SETTLE
                    )
                )
            )
        )
    )
    AppVisualTheme.PARIS_BOOKSHOP -> MagicRoom(
        sprites = intArrayOf(R.drawable.lw_magic_book_2, R.drawable.lw_magic_page_1, R.drawable.lw_leaf_4),
        dayTint = Color(1.0f, 0.94f, 0.84f),
        nightTint = Color(0.9f, 0.72f, 0.52f),
        sway = 0.0f,
        lightsP = floatArrayOf(0.88f, 0.55f, 0.42f, 0.275f, 0.58f, 0.27f),
        lightsW = floatArrayOf(0.8f, 0.53f, 0.43f, 0.299f, 0.553f, 0.301f),
        moments = arrayOf(
            MagicMoment(
                lit = 0,
                actors = arrayOf(
                    MagicActor(
                        style = MS_BOOK, sprite = 0, alt = -1, start = 0.0f, dur = 15.0f, hold = 0.0f, size = 0.102f,
                        pathP = floatArrayOf(0.18f, 0.43f, 1.0f, 0.2f, 0.38f, 1.0f, 0.3f, 0.31f, 1.0f, 0.5f, 0.3f, 1.0f, 0.72f, 0.35f, 1.0f, 0.88f, 0.41f, 1.0f, 0.95f, 0.42f, 1.0f),
                        pathW = floatArrayOf(0.28f, 0.44f, 1.0f, 0.3f, 0.38f, 1.0f, 0.42f, 0.29f, 1.0f, 0.56f, 0.27f, 1.0f, 0.7f, 0.29f, 1.0f, 0.82f, 0.3f, 1.0f, 0.87f, 0.3f, 1.0f),
                        surfP = 0.45f, surfW = 0.455f,
                        clipP = null, clipW = null,
                        enter = ME_SURFACE, exit = MX_SHELF
                    )
                )
            ),
            MagicMoment(
                lit = 0,
                actors = arrayOf(
                    MagicActor(
                        style = MS_PAGE, sprite = 1, alt = -1, start = 0.0f, dur = 13.0f, hold = 2.0f, size = 0.065f,
                        pathP = floatArrayOf(0.84f, 0.595f, 1.0f, 0.8f, 0.54f, 1.0f, 0.72f, 0.56f, 1.0f, 0.66f, 0.66f, 1.0f, 0.6f, 0.74f, 1.0f, 0.56f, 0.82f, 1.0f),
                        pathW = floatArrayOf(0.8f, 0.585f, 1.0f, 0.77f, 0.53f, 1.0f, 0.7f, 0.55f, 1.0f, 0.65f, 0.64f, 1.0f, 0.6f, 0.72f, 1.0f, 0.56f, 0.79f, 1.0f),
                        surfP = 0.84f, surfW = 0.82f,
                        clipP = null, clipW = null,
                        enter = ME_SURFACE, exit = MX_SETTLE
                    )
                )
            ),
            MagicMoment(
                lit = 0,
                actors = arrayOf(
                    MagicActor(
                        style = MS_LEAF, sprite = 2, alt = -1, start = 0.0f, dur = 14.0f, hold = 2.0f, size = 0.046f,
                        pathP = floatArrayOf(0.25f, 0.2f, 1.0f, 0.3f, 0.32f, 1.0f, 0.26f, 0.44f, 1.0f, 0.34f, 0.56f, 1.0f, 0.32f, 0.68f, 1.0f, 0.38f, 0.8f, 1.0f),
                        pathW = floatArrayOf(0.29f, 0.14f, 1.0f, 0.33f, 0.26f, 1.0f, 0.3f, 0.4f, 1.0f, 0.36f, 0.52f, 1.0f, 0.35f, 0.66f, 1.0f, 0.4f, 0.78f, 1.0f),
                        surfP = 0.82f, surfW = 0.8f,
                        clipP = null, clipW = null,
                        enter = ME_FADE, exit = MX_SETTLE
                    )
                )
            )
        )
    )
    AppVisualTheme.SCRIPTORIUM -> MagicRoom(
        sprites = intArrayOf(R.drawable.lw_magic_page_1, R.drawable.lw_magic_book_4, R.drawable.lw_star_3),
        dayTint = Color(1.0f, 0.94f, 0.86f),
        nightTint = Color(0.84f, 0.72f, 0.62f),
        sway = 0.0f,
        lightsP = floatArrayOf(0.1f, 0.4f, 0.18f, 0.57f, 0.95f, 0.52f),
        lightsW = floatArrayOf(0.242f, 0.372f, 0.282f, 0.522f, 0.7f, 0.507f),
        moments = arrayOf(
            MagicMoment(
                lit = 0,
                actors = arrayOf(
                    MagicActor(
                        style = MS_PAGE, sprite = 0, alt = -1, start = 0.0f, dur = 14.0f, hold = 2.0f, size = 0.072f,
                        pathP = floatArrayOf(0.55f, 0.78f, 1.0f, 0.55f, 0.72f, 1.0f, 0.5f, 0.62f, 1.0f, 0.42f, 0.55f, 1.0f, 0.38f, 0.66f, 1.0f, 0.32f, 0.8f, 1.0f, 0.3f, 0.9f, 1.0f),
                        pathW = floatArrayOf(0.68f, 0.66f, 1.0f, 0.67f, 0.6f, 1.0f, 0.6f, 0.52f, 1.0f, 0.52f, 0.48f, 1.0f, 0.46f, 0.58f, 1.0f, 0.42f, 0.72f, 1.0f, 0.4f, 0.86f, 1.0f),
                        surfP = 0.92f, surfW = 0.88f,
                        clipP = null, clipW = null,
                        enter = ME_SURFACE, exit = MX_SETTLE
                    )
                )
            ),
            MagicMoment(
                lit = 0,
                actors = arrayOf(
                    MagicActor(
                        style = MS_BOOK, sprite = 1, alt = -1, start = 0.0f, dur = 15.0f, hold = 0.0f, size = 0.109f,
                        pathP = floatArrayOf(0.08f, 0.3f, 1.0f, 0.13f, 0.3f, 1.0f, 0.2f, 0.26f, 1.0f, 0.36f, 0.3f, 1.0f, 0.48f, 0.42f, 1.0f, 0.34f, 0.48f, 1.0f, 0.2f, 0.4f, 1.0f, 0.13f, 0.36f, 1.0f, 0.08f, 0.36f, 1.0f),
                        pathW = floatArrayOf(0.1f, 0.22f, 1.0f, 0.15f, 0.22f, 1.0f, 0.22f, 0.2f, 1.0f, 0.34f, 0.26f, 1.0f, 0.42f, 0.38f, 1.0f, 0.32f, 0.44f, 1.0f, 0.22f, 0.36f, 1.0f, 0.15f, 0.32f, 1.0f, 0.1f, 0.32f, 1.0f),
                        surfP = -1.0f, surfW = -1.0f,
                        clipP = null, clipW = null,
                        enter = ME_SHELF, exit = MX_SHELF
                    )
                )
            ),
            MagicMoment(
                lit = 1,
                actors = arrayOf(
                    MagicActor(
                        style = MS_GLINT, sprite = 2, alt = -1, start = 0.0f, dur = 4.0f, hold = 0.0f, size = 0.035f,
                        pathP = floatArrayOf(0.5f, 0.3f, 1.0f, 0.52f, 0.33f, 1.0f),
                        pathW = floatArrayOf(0.44f, 0.35f, 1.0f, 0.42f, 0.38f, 1.0f),
                        surfP = -1.0f, surfW = -1.0f,
                        clipP = null, clipW = null,
                        enter = ME_FADE, exit = MX_FADE
                    ),
                    MagicActor(
                        style = MS_GLINT, sprite = 2, alt = -1, start = 3.0f, dur = 4.0f, hold = 0.0f, size = 0.035f,
                        pathP = floatArrayOf(0.58f, 0.4f, 1.0f, 0.6f, 0.43f, 1.0f),
                        pathW = floatArrayOf(0.38f, 0.46f, 1.0f, 0.36f, 0.49f, 1.0f),
                        surfP = -1.0f, surfW = -1.0f,
                        clipP = null, clipW = null,
                        enter = ME_FADE, exit = MX_FADE
                    ),
                    MagicActor(
                        style = MS_GLINT, sprite = 2, alt = -1, start = 6.0f, dur = 4.0f, hold = 0.0f, size = 0.035f,
                        pathP = floatArrayOf(0.52f, 0.48f, 1.0f, 0.54f, 0.51f, 1.0f),
                        pathW = floatArrayOf(0.46f, 0.42f, 1.0f, 0.44f, 0.45f, 1.0f),
                        surfP = -1.0f, surfW = -1.0f,
                        clipP = null, clipW = null,
                        enter = ME_FADE, exit = MX_FADE
                    )
                )
            )
        )
    )
    AppVisualTheme.ART_DECO_SALON -> MagicRoom(
        sprites = intArrayOf(R.drawable.lw_magic_book_2, R.drawable.lw_star_3, R.drawable.lw_magic_moth),
        dayTint = Color(1.0f, 0.95f, 0.86f),
        nightTint = Color(0.9f, 0.8f, 0.62f),
        sway = 0.0f,
        lightsP = floatArrayOf(0.88f, 0.53f, 0.47f, 0.535f),
        lightsW = floatArrayOf(0.825f, 0.515f, 0.5f, 0.535f),
        moments = arrayOf(
            MagicMoment(
                lit = 0,
                actors = arrayOf(
                    MagicActor(
                        style = MS_BOOK, sprite = 0, alt = -1, start = 0.0f, dur = 15.0f, hold = 0.0f, size = 0.102f,
                        pathP = floatArrayOf(0.08f, 0.38f, 1.0f, 0.13f, 0.38f, 1.0f, 0.2f, 0.33f, 1.0f, 0.36f, 0.28f, 1.0f, 0.52f, 0.32f, 1.0f, 0.4f, 0.42f, 1.0f, 0.24f, 0.42f, 1.0f, 0.14f, 0.42f, 1.0f, 0.08f, 0.42f, 1.0f),
                        pathW = floatArrayOf(0.07f, 0.38f, 1.0f, 0.11f, 0.38f, 1.0f, 0.17f, 0.33f, 1.0f, 0.3f, 0.28f, 1.0f, 0.42f, 0.32f, 1.0f, 0.32f, 0.42f, 1.0f, 0.2f, 0.42f, 1.0f, 0.12f, 0.42f, 1.0f, 0.07f, 0.42f, 1.0f),
                        surfP = -1.0f, surfW = -1.0f,
                        clipP = null, clipW = null,
                        enter = ME_SHELF, exit = MX_SHELF
                    )
                )
            ),
            MagicMoment(
                lit = 0,
                actors = arrayOf(
                    MagicActor(
                        style = MS_GLINT, sprite = 1, alt = -1, start = 0.0f, dur = 4.2f, hold = 0.0f, size = 0.032f,
                        pathP = floatArrayOf(0.46f, 0.53f, 1.0f, 0.45f, 0.42f, 1.0f),
                        pathW = floatArrayOf(0.49f, 0.53f, 1.0f, 0.48f, 0.42f, 1.0f),
                        surfP = -1.0f, surfW = -1.0f,
                        clipP = null, clipW = null,
                        enter = ME_FADE, exit = MX_FADE
                    ),
                    MagicActor(
                        style = MS_GLINT, sprite = 1, alt = -1, start = 2.8f, dur = 4.2f, hold = 0.0f, size = 0.032f,
                        pathP = floatArrayOf(0.482f, 0.53f, 1.0f, 0.494f, 0.42f, 1.0f),
                        pathW = floatArrayOf(0.512f, 0.53f, 1.0f, 0.524f, 0.42f, 1.0f),
                        surfP = -1.0f, surfW = -1.0f,
                        clipP = null, clipW = null,
                        enter = ME_FADE, exit = MX_FADE
                    ),
                    MagicActor(
                        style = MS_GLINT, sprite = 1, alt = -1, start = 5.6f, dur = 4.2f, hold = 0.0f, size = 0.032f,
                        pathP = floatArrayOf(0.47f, 0.53f, 1.0f, 0.47f, 0.42f, 1.0f),
                        pathW = floatArrayOf(0.5f, 0.53f, 1.0f, 0.5f, 0.42f, 1.0f),
                        surfP = -1.0f, surfW = -1.0f,
                        clipP = null, clipW = null,
                        enter = ME_FADE, exit = MX_FADE
                    )
                )
            ),
            MagicMoment(
                lit = 2,
                actors = arrayOf(
                    MagicActor(
                        style = MS_MOTH, sprite = 2, alt = -1, start = 0.0f, dur = 14.0f, hold = 0.0f, size = 0.043f,
                        pathP = floatArrayOf(0.7f, 0.36f, 1.0f, 0.852f, 0.482f, 1.0f, 0.872f, 0.451f, 1.0f, 0.899f, 0.473f, 1.0f, 0.903f, 0.502f, 1.0f, 0.901f, 0.536f, 1.0f, 0.868f, 0.546f, 1.0f, 0.857f, 0.511f, 1.0f, 0.858f, 0.484f, 1.0f, 0.875f, 0.452f, 1.0f, 0.906f, 0.47f, 1.0f, 0.66f, 0.25f, 0.9f),
                        pathW = floatArrayOf(0.7f, 0.36f, 1.0f, 0.803f, 0.472f, 1.0f, 0.823f, 0.448f, 1.0f, 0.843f, 0.471f, 1.0f, 0.844f, 0.494f, 1.0f, 0.839f, 0.523f, 1.0f, 0.811f, 0.526f, 1.0f, 0.805f, 0.496f, 1.0f, 0.808f, 0.474f, 1.0f, 0.825f, 0.449f, 1.0f, 0.849f, 0.468f, 1.0f, 0.66f, 0.25f, 0.9f),
                        surfP = -1.0f, surfW = -1.0f,
                        clipP = null, clipW = null,
                        enter = ME_FADE, exit = MX_FADE
                    )
                )
            )
        )
    )
    AppVisualTheme.MOUNTAIN_CABIN -> MagicRoom(
        sprites = intArrayOf(R.drawable.lw_magic_book_2, R.drawable.lw_magic_book_3, R.drawable.lw_magic_book_1, R.drawable.lw_star_3),
        dayTint = Color(1.0f, 0.92f, 0.82f),
        nightTint = Color(0.86f, 0.66f, 0.5f),
        sway = 0.0f,
        lightsP = floatArrayOf(0.95f, 0.7f, 0.11f, 0.58f),
        lightsW = floatArrayOf(0.752f, 0.665f, 0.28f, 0.547f, 0.196f, 0.532f),
        moments = arrayOf(
            MagicMoment(
                lit = 0,
                actors = arrayOf(
                    MagicActor(
                        style = MS_TABLE_BOOK, sprite = 0, alt = 1, start = 0.0f, dur = 15.0f, hold = 0.0f, size = 0.08f,
                        pathP = floatArrayOf(0.09f, 0.715f, 1.0f, 0.093f, 0.69f, 1.0f, 0.1f, 0.668f, 1.0f, 0.108f, 0.662f, 1.0f, 0.1f, 0.672f, 1.0f, 0.09f, 0.715f, 1.0f),
                        pathW = floatArrayOf(0.3f, 0.648f, 1.0f, 0.302f, 0.628f, 1.0f, 0.306f, 0.606f, 1.0f, 0.312f, 0.6f, 1.0f, 0.306f, 0.61f, 1.0f, 0.3f, 0.648f, 1.0f),
                        surfP = 0.73f, surfW = 0.662f,
                        clipP = null, clipW = null,
                        enter = ME_SURFACE, exit = MX_SETTLE
                    )
                )
            ),
            MagicMoment(
                lit = 0,
                actors = arrayOf(
                    MagicActor(
                        style = MS_OPEN_BOOK, sprite = 2, alt = -1, start = 0.0f, dur = 16.0f, hold = 0.0f, size = 0.138f,
                        pathP = floatArrayOf(0.955f, 0.25f, 0.8f, 0.915f, 0.25f, 0.84f, 0.86f, 0.215f, 0.92f, 0.66f, 0.25f, 1.0f, 0.52f, 0.34f, 1.05f, 0.68f, 0.42f, 1.0f, 0.85f, 0.37f, 0.9f, 0.915f, 0.335f, 0.84f, 0.955f, 0.335f, 0.8f),
                        pathW = floatArrayOf(0.86f, 0.2f, 0.8f, 0.825f, 0.2f, 0.84f, 0.78f, 0.165f, 0.92f, 0.64f, 0.2f, 1.0f, 0.52f, 0.3f, 1.05f, 0.6f, 0.4f, 1.0f, 0.72f, 0.34f, 0.9f, 0.775f, 0.285f, 0.84f, 0.81f, 0.285f, 0.8f),
                        surfP = -1.0f, surfW = -1.0f,
                        clipP = null, clipW = null,
                        enter = ME_SHELF, exit = MX_SHELF
                    )
                )
            ),
            MagicMoment(
                lit = 0,
                actors = arrayOf(
                    MagicActor(
                        style = MS_GLINT, sprite = 3, alt = -1, start = 0.0f, dur = 3.4f, hold = 0.0f, size = 0.041f,
                        pathP = floatArrayOf(0.16f, 0.16f, 1.0f),
                        pathW = floatArrayOf(0.285f, 0.18f, 1.0f),
                        surfP = -1.0f, surfW = -1.0f,
                        clipP = floatArrayOf(0.095f, 0.065f, 0.325f, 0.405f), clipW = floatArrayOf(0.262f, 0.075f, 0.382f, 0.385f),
                        enter = ME_FADE, exit = MX_FADE
                    ),
                    MagicActor(
                        style = MS_GLINT, sprite = 3, alt = -1, start = 2.6f, dur = 3.4f, hold = 0.0f, size = 0.041f,
                        pathP = floatArrayOf(0.27f, 0.27f, 1.0f),
                        pathW = floatArrayOf(0.355f, 0.27f, 1.0f),
                        surfP = -1.0f, surfW = -1.0f,
                        clipP = floatArrayOf(0.095f, 0.065f, 0.325f, 0.405f), clipW = floatArrayOf(0.262f, 0.075f, 0.382f, 0.385f),
                        enter = ME_FADE, exit = MX_FADE
                    ),
                    MagicActor(
                        style = MS_GLINT, sprite = 3, alt = -1, start = 5.2f, dur = 3.4f, hold = 0.0f, size = 0.041f,
                        pathP = floatArrayOf(0.19f, 0.33f, 1.0f),
                        pathW = floatArrayOf(0.3f, 0.33f, 1.0f),
                        surfP = -1.0f, surfW = -1.0f,
                        clipP = floatArrayOf(0.095f, 0.065f, 0.325f, 0.405f), clipW = floatArrayOf(0.262f, 0.075f, 0.382f, 0.385f),
                        enter = ME_FADE, exit = MX_FADE
                    ),
                    MagicActor(
                        style = MS_GLINT, sprite = 3, alt = -1, start = 7.8f, dur = 3.4f, hold = 0.0f, size = 0.041f,
                        pathP = floatArrayOf(0.29f, 0.12f, 1.0f),
                        pathW = floatArrayOf(0.365f, 0.11f, 1.0f),
                        surfP = -1.0f, surfW = -1.0f,
                        clipP = floatArrayOf(0.095f, 0.065f, 0.325f, 0.405f), clipW = floatArrayOf(0.262f, 0.075f, 0.382f, 0.385f),
                        enter = ME_FADE, exit = MX_FADE
                    )
                )
            )
        )
    )
    AppVisualTheme.SEASIDE_PORCH -> MagicRoom(
        sprites = intArrayOf(R.drawable.lw_magic_lantern, R.drawable.lw_magic_book_3, R.drawable.lw_magic_page_3),
        dayTint = Color(1.0f, 0.97f, 0.92f),
        nightTint = Color(0.78f, 0.8f, 0.92f),
        sway = 0.0f,
        lightsP = floatArrayOf(0.163f, 0.535f, 0.75f, 0.8f),
        lightsW = floatArrayOf(0.445f, 0.533f, 0.62f, 0.73f),
        moments = arrayOf(
            MagicMoment(
                lit = 2,
                actors = arrayOf(
                    MagicActor(
                        style = MS_LANTERN, sprite = 0, alt = -1, start = 0.0f, dur = 22.0f, hold = 0.0f, size = 0.095f,
                        pathP = floatArrayOf(0.27f, 0.48f, 0.8f, 0.25f, 0.3f, 0.68f, 0.22f, 0.1f, 0.58f),
                        pathW = floatArrayOf(0.35f, 0.55f, 0.8f, 0.33f, 0.35f, 0.68f, 0.3f, 0.12f, 0.58f),
                        surfP = -1.0f, surfW = -1.0f,
                        clipP = null, clipW = null,
                        enter = ME_FADE, exit = MX_FADE
                    )
                )
            ),
            MagicMoment(
                lit = 0,
                actors = arrayOf(
                    MagicActor(
                        style = MS_OPEN_BOOK, sprite = 1, alt = -1, start = 0.0f, dur = 16.0f, hold = 0.0f, size = 0.123f,
                        pathP = floatArrayOf(0.93f, 0.33f, 0.8f, 0.89f, 0.33f, 0.84f, 0.84f, 0.29f, 0.9f, 0.66f, 0.3f, 1.0f, 0.52f, 0.38f, 1.03f, 0.66f, 0.44f, 1.0f, 0.82f, 0.4f, 0.9f, 0.89f, 0.37f, 0.84f, 0.93f, 0.37f, 0.8f),
                        pathW = floatArrayOf(0.9f, 0.3f, 0.8f, 0.86f, 0.3f, 0.84f, 0.82f, 0.26f, 0.9f, 0.7f, 0.24f, 1.0f, 0.58f, 0.3f, 1.03f, 0.66f, 0.38f, 1.0f, 0.78f, 0.36f, 0.9f, 0.85f, 0.34f, 0.84f, 0.9f, 0.34f, 0.8f),
                        surfP = -1.0f, surfW = -1.0f,
                        clipP = null, clipW = null,
                        enter = ME_SHELF, exit = MX_SHELF
                    )
                )
            ),
            MagicMoment(
                lit = 1,
                actors = arrayOf(
                    MagicActor(
                        style = MS_PAGE, sprite = 2, alt = -1, start = 0.0f, dur = 14.0f, hold = 2.0f, size = 0.065f,
                        pathP = floatArrayOf(0.78f, 0.8f, 1.0f, 0.7f, 0.7f, 1.0f, 0.55f, 0.62f, 1.0f, 0.4f, 0.58f, 1.0f, 0.3f, 0.6f, 1.0f, 0.24f, 0.615f, 1.0f),
                        pathW = floatArrayOf(0.66f, 0.725f, 1.0f, 0.6f, 0.64f, 1.0f, 0.52f, 0.58f, 1.0f, 0.44f, 0.56f, 1.0f, 0.36f, 0.58f, 1.0f, 0.3f, 0.595f, 1.0f),
                        surfP = 0.62f, surfW = 0.6f,
                        clipP = null, clipW = null,
                        enter = ME_SURFACE, exit = MX_SETTLE
                    )
                )
            )
        )
    )
    AppVisualTheme.KYOTO_TEA_ROOM -> MagicRoom(
        sprites = intArrayOf(R.drawable.lw_magic_crane_2, R.drawable.lw_magic_crane_1, R.drawable.lw_magic_koi_2, R.drawable.lw_magic_maple),
        dayTint = Color(1.0f, 0.95f, 0.86f),
        nightTint = Color(0.9f, 0.74f, 0.56f),
        sway = 0.0f,
        lightsP = floatArrayOf(0.335f, 0.64f, 0.14f, 0.39f),
        lightsW = floatArrayOf(0.43f, 0.52f, 0.255f, 0.36f),
        moments = arrayOf(
            MagicMoment(
                lit = 0,
                actors = arrayOf(
                    MagicActor(
                        style = MS_CRANE, sprite = 0, alt = 1, start = 0.0f, dur = 15.0f, hold = 0.0f, size = 0.072f,
                        pathP = floatArrayOf(0.36f, 0.84f, 1.0f, 0.37f, 0.76f, 1.0f, 0.4f, 0.66f, 0.95f, 0.47f, 0.54f, 0.88f, 0.42f, 0.4f, 0.8f, 0.3f, 0.28f, 0.7f, 0.18f, 0.2f, 0.58f),
                        pathW = floatArrayOf(0.36f, 0.775f, 1.0f, 0.355f, 0.69f, 1.0f, 0.345f, 0.58f, 0.95f, 0.32f, 0.46f, 0.88f, 0.28f, 0.35f, 0.8f, 0.23f, 0.26f, 0.7f, 0.17f, 0.19f, 0.58f),
                        surfP = 0.855f, surfW = 0.79f,
                        clipP = null, clipW = null,
                        enter = ME_SURFACE, exit = MX_FADE
                    )
                )
            ),
            MagicMoment(
                lit = 0,
                actors = arrayOf(
                    MagicActor(
                        style = MS_KOI, sprite = 2, alt = -1, start = 0.0f, dur = 14.0f, hold = 0.0f, size = 0.087f,
                        pathP = floatArrayOf(-0.02f, 0.64f, 0.62f, 0.08f, 0.62f, 0.62f, 0.16f, 0.64f, 0.62f, 0.28f, 0.62f, 0.62f),
                        pathW = floatArrayOf(0.1f, 0.62f, 0.62f, 0.19f, 0.6f, 0.62f, 0.27f, 0.62f, 0.62f, 0.37f, 0.59f, 0.62f),
                        surfP = -1.0f, surfW = -1.0f,
                        clipP = floatArrayOf(0.0f, 0.04f, 0.27f, 0.74f), clipW = floatArrayOf(0.115f, 0.03f, 0.355f, 0.66f),
                        enter = ME_FADE, exit = MX_FADE
                    )
                )
            ),
            MagicMoment(
                lit = 0,
                actors = arrayOf(
                    MagicActor(
                        style = MS_LEAF, sprite = 3, alt = -1, start = 0.0f, dur = 14.0f, hold = 3.0f, size = 0.051f,
                        pathP = floatArrayOf(0.6f, 0.46f, 1.0f, 0.56f, 0.55f, 1.0f, 0.62f, 0.62f, 1.0f, 0.57f, 0.7f, 1.0f, 0.61f, 0.76f, 1.0f),
                        pathW = floatArrayOf(0.62f, 0.4f, 1.0f, 0.58f, 0.48f, 1.0f, 0.64f, 0.56f, 1.0f, 0.6f, 0.64f, 1.0f, 0.63f, 0.7f, 1.0f),
                        surfP = 0.775f, surfW = 0.715f,
                        clipP = null, clipW = null,
                        enter = ME_FADE, exit = MX_SETTLE
                    )
                )
            )
        )
    )
    AppVisualTheme.NIGHT_TRAIN -> MagicRoom(
        sprites = intArrayOf(R.drawable.lw_magic_page_3, R.drawable.lw_magic_moth, R.drawable.lw_star_3),
        dayTint = Color(1.0f, 0.94f, 0.84f),
        nightTint = Color(0.92f, 0.82f, 0.58f),
        sway = 0.006f,
        lightsP = floatArrayOf(0.24f, 0.6f, 0.81f, 0.25f),
        lightsW = floatArrayOf(0.378f, 0.575f, 0.905f, 0.21f),
        moments = arrayOf(
            MagicMoment(
                lit = 0,
                actors = arrayOf(
                    MagicActor(
                        style = MS_PAGE, sprite = 0, alt = -1, start = 0.0f, dur = 15.0f, hold = 2.0f, size = 0.065f,
                        pathP = floatArrayOf(0.36f, 0.85f, 1.0f, 0.35f, 0.79f, 1.0f, 0.3f, 0.71f, 1.0f, 0.36f, 0.64f, 1.0f, 0.46f, 0.66f, 1.0f, 0.5f, 0.76f, 1.0f, 0.46f, 0.855f, 1.0f),
                        pathW = floatArrayOf(0.45f, 0.765f, 1.0f, 0.44f, 0.7f, 1.0f, 0.4f, 0.63f, 1.0f, 0.45f, 0.57f, 1.0f, 0.52f, 0.6f, 1.0f, 0.54f, 0.7f, 1.0f, 0.5f, 0.785f, 1.0f),
                        surfP = 0.87f, surfW = 0.8f,
                        clipP = null, clipW = null,
                        enter = ME_SURFACE, exit = MX_SETTLE
                    )
                )
            ),
            MagicMoment(
                lit = 2,
                actors = arrayOf(
                    MagicActor(
                        style = MS_MOTH, sprite = 1, alt = -1, start = 0.0f, dur = 14.0f, hold = 0.0f, size = 0.043f,
                        pathP = floatArrayOf(0.1f, 0.4f, 1.0f, 0.216f, 0.56f, 1.0f, 0.242f, 0.535f, 1.0f, 0.264f, 0.565f, 1.0f, 0.262f, 0.593f, 1.0f, 0.253f, 0.626f, 1.0f, 0.219f, 0.626f, 1.0f, 0.215f, 0.588f, 1.0f, 0.222f, 0.563f, 1.0f, 0.245f, 0.537f, 1.0f, 0.271f, 0.563f, 1.0f, 0.5f, 0.4f, 0.9f),
                        pathW = floatArrayOf(0.25f, 0.4f, 1.0f, 0.358f, 0.54f, 1.0f, 0.379f, 0.518f, 1.0f, 0.398f, 0.543f, 1.0f, 0.396f, 0.566f, 1.0f, 0.39f, 0.594f, 1.0f, 0.361f, 0.595f, 1.0f, 0.357f, 0.564f, 1.0f, 0.362f, 0.542f, 1.0f, 0.381f, 0.52f, 1.0f, 0.403f, 0.541f, 1.0f, 0.6f, 0.42f, 0.9f),
                        surfP = -1.0f, surfW = -1.0f,
                        clipP = null, clipW = null,
                        enter = ME_FADE, exit = MX_FADE
                    )
                )
            ),
            MagicMoment(
                lit = 0,
                actors = arrayOf(
                    MagicActor(
                        style = MS_GLINT, sprite = 2, alt = -1, start = 0.0f, dur = 5.0f, hold = 0.0f, size = 0.032f,
                        pathP = floatArrayOf(0.18f, 0.3f, 0.7f, 0.01f, 0.31f, 0.7f),
                        pathW = floatArrayOf(0.31f, 0.3f, 0.7f, 0.07f, 0.31f, 0.7f),
                        surfP = -1.0f, surfW = -1.0f,
                        clipP = floatArrayOf(0.0f, 0.14f, 0.185f, 0.68f), clipW = floatArrayOf(0.065f, 0.14f, 0.315f, 0.64f),
                        enter = ME_FADE, exit = MX_FADE
                    ),
                    MagicActor(
                        style = MS_GLINT, sprite = 2, alt = -1, start = 3.2f, dur = 5.0f, hold = 0.0f, size = 0.032f,
                        pathP = floatArrayOf(0.18f, 0.42f, 0.7f, 0.01f, 0.43f, 0.7f),
                        pathW = floatArrayOf(0.31f, 0.4f, 0.7f, 0.07f, 0.41f, 0.7f),
                        surfP = -1.0f, surfW = -1.0f,
                        clipP = floatArrayOf(0.0f, 0.14f, 0.185f, 0.68f), clipW = floatArrayOf(0.065f, 0.14f, 0.315f, 0.64f),
                        enter = ME_FADE, exit = MX_FADE
                    )
                )
            )
        )
    )
    AppVisualTheme.ANSH_STUDY -> MagicRoom(
        sprites = intArrayOf(R.drawable.lw_magic_crane_2, R.drawable.lw_magic_crane_1, R.drawable.lw_magic_page_2, R.drawable.lw_magic_moth),
        dayTint = Color(1.0f, 0.94f, 0.86f),
        nightTint = Color(0.86f, 0.74f, 0.6f),
        sway = 0.0f,
        lightsP = floatArrayOf(0.34f, 0.585f),
        lightsW = floatArrayOf(0.433f, 0.558f),
        moments = arrayOf(
            MagicMoment(
                lit = 0,
                actors = arrayOf(
                    MagicActor(
                        style = MS_CRANE, sprite = 0, alt = 1, start = 0.0f, dur = 14.0f, hold = 0.0f, size = 0.065f,
                        pathP = floatArrayOf(0.16f, 0.265f, 0.9f, 0.2f, 0.24f, 0.9f, 0.35f, 0.2f, 0.85f, 0.55f, 0.22f, 0.78f, 0.7f, 0.18f, 0.7f, 0.8f, 0.15f, 0.58f),
                        pathW = floatArrayOf(0.21f, 0.225f, 0.9f, 0.24f, 0.2f, 0.9f, 0.33f, 0.17f, 0.85f, 0.45f, 0.15f, 0.78f, 0.56f, 0.14f, 0.7f, 0.64f, 0.12f, 0.58f),
                        surfP = 0.275f, surfW = 0.235f,
                        clipP = null, clipW = null,
                        enter = ME_SURFACE, exit = MX_FADE
                    )
                )
            ),
            MagicMoment(
                lit = 0,
                actors = arrayOf(
                    MagicActor(
                        style = MS_PAGE, sprite = 2, alt = -1, start = 0.0f, dur = 13.0f, hold = 2.0f, size = 0.065f,
                        pathP = floatArrayOf(0.3f, 0.84f, 1.0f, 0.32f, 0.78f, 1.0f, 0.4f, 0.7f, 1.0f, 0.5f, 0.66f, 1.0f, 0.58f, 0.72f, 1.0f, 0.55f, 0.82f, 1.0f),
                        pathW = floatArrayOf(0.55f, 0.8f, 1.0f, 0.53f, 0.74f, 1.0f, 0.48f, 0.66f, 1.0f, 0.52f, 0.6f, 1.0f, 0.6f, 0.66f, 1.0f, 0.64f, 0.77f, 1.0f),
                        surfP = 0.85f, surfW = 0.8f,
                        clipP = null, clipW = null,
                        enter = ME_SURFACE, exit = MX_SETTLE
                    )
                )
            ),
            MagicMoment(
                lit = 2,
                actors = arrayOf(
                    MagicActor(
                        style = MS_MOTH, sprite = 3, alt = -1, start = 0.0f, dur = 14.0f, hold = 0.0f, size = 0.043f,
                        pathP = floatArrayOf(0.55f, 0.4f, 1.0f, 0.369f, 0.543f, 1.0f, 0.378f, 0.581f, 1.0f, 0.347f, 0.594f, 1.0f, 0.326f, 0.581f, 1.0f, 0.303f, 0.559f, 1.0f, 0.316f, 0.522f, 1.0f, 0.347f, 0.531f, 1.0f, 0.364f, 0.548f, 1.0f, 0.375f, 0.584f, 1.0f, 0.346f, 0.603f, 1.0f, 0.62f, 0.3f, 0.9f),
                        pathW = floatArrayOf(0.55f, 0.35f, 1.0f, 0.451f, 0.516f, 1.0f, 0.468f, 0.543f, 1.0f, 0.446f, 0.565f, 1.0f, 0.427f, 0.562f, 1.0f, 0.404f, 0.552f, 1.0f, 0.405f, 0.518f, 1.0f, 0.431f, 0.515f, 1.0f, 0.449f, 0.522f, 1.0f, 0.466f, 0.546f, 1.0f, 0.448f, 0.571f, 1.0f, 0.62f, 0.25f, 0.9f),
                        surfP = -1.0f, surfW = -1.0f,
                        clipP = null, clipW = null,
                        enter = ME_FADE, exit = MX_FADE
                    )
                )
            )
        )
    )
    AppVisualTheme.CLEAN_MODERN,
    AppVisualTheme.MIDNIGHT,
    AppVisualTheme.AMOLED_STARS -> null
}
