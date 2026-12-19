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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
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
//  - v3.5: four refined moments with real motion, one at a time with 5–12 s calm gaps (a self-opening
//    book, a quill writing in the air, light and dust, floating letters; see RoomMagic35.kt). Art is
//    decoded off the main thread; nothing is allocated per frame.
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
} catch (e: Throwable) {
    // Out of memory or a missing resource: the caller draws its plain fallback instead of crashing.
    null
}

// ---------------------------------------------------------------------------
// v3.5 Room-view magic: RoomMagic35.kt (director, art, layer), RoomMagicBook.kt (the self-opening book
// and the floating letters), RoomMagicAir.kt (the writing quill, light and dust), RoomMagicAnchors.kt.
// ---------------------------------------------------------------------------

private const val MAGIC_TWO_PI = 6.2831855f
