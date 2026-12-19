package com.pageswipe.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

// ---------------------------------------------------------------------------
// "Swipes that land somewhere": on a right swipe the cover lifts out of the card —
// from exactly where it is on screen, at full size, carrying the release velocity —
// and arcs into the Bookshelf tab (which bounces and shows a gold slot filling).
// A left swipe needs no overlay: the card itself drifts away (see SwipeableBookHero).
// Calm motion: no flight; the card fades in place and the tab glows.
// All positions are in root coordinates; the overlay converts to its own.
// ---------------------------------------------------------------------------

/** Provided once at the app root (PageSwipeV14App); null means "no landing effects". */
val LocalSwipeLanding = staticCompositionLocalOf<SwipeLandingState?> { null }

private const val MAX_LANDINGS_IN_FLIGHT = 3
private val KraftTone = Color(0xFFB48A5A)
private val KraftShade = Color(0xFF8E6A43)

/** Flight to the shelf; progress runs linearly and the path is eased with [FlyEasing]. */
private const val FLY_MILLIS = 660
private const val FLY_FALLBACK_MILLIS = 380

/** Starts briskly (the cover is already moving with the card), lands softly. */
private val FlyEasing = CubicBezierEasing(0.25f, 0.6f, 0.3f, 1f)

/** Initial slope of [FlyEasing] (0.6 / 0.25): used to match the cover's start speed to the release velocity. */
private const val FLY_EASE_SLOPE = 2.4f

/**
 * Share of the flight over which it fades in on top of the card's own cover (about 50 ms):
 * the card hides its cover once the flight is opaque, so there is no gap and no visible swap.
 */
private const val FLY_HANDOFF_FRACTION = 0.075f

class SwipeLandingFlight internal constructor(
    val id: Long,
    val book: BookVolume,
    val wrapped: Boolean,
    val start: Offset,
    val end: Offset,
    val hasEnd: Boolean,
    val calm: Boolean,
    val width: Dp,
    val height: Dp,
    val startRotation: Float,
    val startScaleX: Float,
    val startScaleY: Float,
    val velocity: Offset
)

class SwipeLandingState {
    val flights = mutableStateListOf<SwipeLandingFlight>()

    /** Incremented each time a book lands on the shelf; the Bookshelf tab reacts to it. */
    var shelfArrivals by mutableIntStateOf(0)
        private set
    var lastArrivalCalm = false
        private set

    private var shelfX = Float.NaN
    private var shelfY = Float.NaN
    private var nextId = 0L

    fun reportShelfCentre(centreInRoot: Offset) {
        shelfX = centreInRoot.x
        shelfY = centreInRoot.y
    }

    /**
     * Starts a cover flight to the Bookshelf tab from the cover's current on-screen placement:
     * [startInRoot] is its centre (root coordinates), [startRotation] / [startScaleX] /
     * [startScaleY] its current on-screen rotation and scale, [velocityInRoot] the swipe's release
     * velocity in px/s. [coverWidth] x [coverHeight] is the cover's layout size.
     */
    fun startLanding(
        book: BookVolume,
        wrapped: Boolean,
        startInRoot: Offset,
        calm: Boolean,
        coverWidth: Dp,
        coverHeight: Dp,
        startRotation: Float,
        startScaleX: Float,
        startScaleY: Float,
        velocityInRoot: Offset
    ) {
        // A NaN velocity, rotation or scale (a degenerate layout or velocity sample) would poison every
        // graphicsLayer value of the flight.
        while (flights.size >= MAX_LANDINGS_IN_FLIGHT) flights.removeAt(0)
        val shelfKnown = !shelfX.isNaN() && !shelfY.isNaN()
        val safeVelocity = Offset(
            if (velocityInRoot.x.isFinite()) velocityInRoot.x else 0f,
            if (velocityInRoot.y.isFinite()) velocityInRoot.y else 0f
        )
        nextId += 1L
        flights.add(
            SwipeLandingFlight(
                id = nextId,
                book = book,
                wrapped = wrapped,
                start = startInRoot,
                end = if (shelfKnown) Offset(shelfX, shelfY) else Offset.Zero,
                hasEnd = shelfKnown,
                calm = calm,
                width = coverWidth,
                height = coverHeight,
                startRotation = if (startRotation.isFinite()) startRotation else 0f,
                startScaleX = if (startScaleX.isFinite()) startScaleX.coerceIn(0.2f, 2f) else 1f,
                startScaleY = if (startScaleY.isFinite()) startScaleY.coerceIn(0.2f, 2f) else 1f,
                velocity = safeVelocity
            )
        )
    }

    /** A book reached the shelf without a flight (calm motion): the tab still glows. */
    fun noteShelfArrival(calm: Boolean) {
        if (shelfX.isNaN() || shelfY.isNaN()) return
        lastArrivalCalm = calm
        shelfArrivals += 1
    }

    internal fun finish(flight: SwipeLandingFlight) {
        flights.remove(flight)
        if (flight.hasEnd) {
            lastArrivalCalm = flight.calm
            shelfArrivals += 1
        }
    }
}

/** Draws the flights. Place once near the app root, above content; it never takes a touch. */
@Composable
fun SwipeLandingOverlay(state: SwipeLandingState, palette: ThemePalette, modifier: Modifier = Modifier) {
    val origin = remember { FloatArray(2) }
    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                val p = coords.positionInRoot()
                origin[0] = p.x
                origin[1] = p.y
            }
    ) {
        state.flights.forEach { flight ->
            key(flight.id) {
                LandingFlightItem(state = state, flight = flight, origin = origin, palette = palette)
            }
        }
    }
}

@Composable
private fun LandingFlightItem(
    state: SwipeLandingState,
    flight: SwipeLandingFlight,
    origin: FloatArray,
    palette: ThemePalette
) {
    val progress = remember { Animatable(0f) }
    val fly = flight.hasEnd && !flight.calm
    LaunchedEffect(flight.id) {
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = if (fly) FLY_MILLIS else FLY_FALLBACK_MILLIS, easing = LinearEasing)
        )
        state.finish(flight)
    }
    val parcelShape = RoundedCornerShape(6.dp)
    val ribbon = palette.accentGold
    Box(
        modifier = Modifier
            .size(flight.width, flight.height)
            .graphicsLayer {
                val t = progress.value
                val wPx = flight.width.toPx()
                val hPx = flight.height.toPx()
                val appear = (t / FLY_HANDOFF_FRACTION).coerceIn(0f, 1f)
                var cx = flight.start.x
                var cy = flight.start.y
                var sx = flight.startScaleX
                var sy = flight.startScaleY
                var rot = flight.startRotation
                val a: Float
                if (fly) {
                    // Quadratic arc whose first leg continues the swipe (its start tangent matches the
                    // release velocity), rising a little, then down into the Bookshelf tab.
                    val e = FlyEasing.transform(t)
                    val u = 1f - e
                    val seconds = FLY_MILLIS / 1000f
                    val lead = (flight.velocity.x * seconds / (2f * FLY_EASE_SLOPE))
                        .coerceIn(30.dp.toPx(), 190.dp.toPx())
                    val ctrlX = flight.start.x + lead
                    val ctrlY = minOf(flight.start.y, flight.end.y) - 70.dp.toPx()
                    cx = u * u * flight.start.x + 2f * u * e * ctrlX + e * e * flight.end.x
                    cy = u * u * flight.start.y + 2f * u * e * ctrlY + e * e * flight.end.y
                    val endScale = 20.dp.toPx() / wPx.coerceAtLeast(1f)
                    sx = flight.startScaleX + (endScale - flight.startScaleX) * e
                    sy = flight.startScaleY + (endScale - flight.startScaleY) * e
                    rot = flight.startRotation * u - 9f * sin(PI.toFloat() * e)
                    a = appear * (if (e < 0.82f) 1f else ((1f - e) / 0.18f).coerceIn(0f, 1f))
                } else {
                    // No Bookshelf tab on screen: the lifted cover simply fades where it is.
                    sx *= 1f - 0.04f * t
                    sy *= 1f - 0.04f * t
                    a = appear * (1f - t).coerceIn(0f, 1f)
                }
                translationX = cx - origin[0] - wPx / 2f
                translationY = cy - origin[1] - hPx / 2f
                scaleX = sx
                scaleY = sy
                rotationZ = rot
                alpha = a
                if (flight.wrapped) {
                    shadowElevation = 10.dp.toPx() * a
                    shape = parcelShape
                    clip = true
                }
            }
    ) {
        if (flight.wrapped) {
            // A wrapped blind date stays a secret: kraft paper and a gold ribbon only.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        drawRect(KraftTone)
                        drawRect(
                            color = KraftShade.copy(alpha = 0.35f),
                            topLeft = Offset(0f, size.height * 0.62f),
                            size = Size(size.width, size.height * 0.38f)
                        )
                        val band = size.width * 0.1f
                        drawRect(
                            color = ribbon,
                            topLeft = Offset((size.width - band) / 2f, 0f),
                            size = Size(band, size.height)
                        )
                        drawRect(
                            color = ribbon,
                            topLeft = Offset(0f, (size.height - band) / 2f),
                            size = Size(size.width, band)
                        )
                    }
            )
        } else {
            // The same 3D hero book the card shows, so the hand-off is invisible; it brings its own shadow.
            HeroBook3D(book = flight.book, modifier = Modifier.fillMaxSize())
        }
    }
}

/**
 * Wraps the Bookshelf tab: reports where books should land and, on arrival, bounces the
 * tab and fills a thin gold slot (like a book sliding into a bookcase), then fades it.
 */
@Composable
fun ShelfLandingSlot(
    state: SwipeLandingState?,
    accent: Color,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val iconCentreFromTopPx = with(LocalDensity.current) { 22.dp.toPx() }
    val bounce = remember { Animatable(0f) }
    val glow = remember { Animatable(0f) }
    val arrivals = state?.shelfArrivals ?: 0
    val seen = remember { intArrayOf(arrivals) }
    LaunchedEffect(arrivals) {
        if (state == null || arrivals == seen[0]) return@LaunchedEffect
        seen[0] = arrivals
        val calm = state.lastArrivalCalm
        launch {
            glow.snapTo(0f)
            glow.animateTo(1f, tween(durationMillis = if (calm) 700 else 1000, easing = LinearEasing))
            glow.snapTo(0f)
        }
        if (!calm) {
            bounce.snapTo(0f)
            bounce.animateTo(1f, tween(durationMillis = 560, easing = LinearEasing))
            bounce.snapTo(0f)
        }
    }
    Box(
        modifier = modifier
            .onGloballyPositioned { coords ->
                val p = coords.positionInRoot()
                state?.reportShelfCentre(Offset(p.x + coords.size.width / 2f, p.y + iconCentreFromTopPx))
            }
            .drawWithContent {
                drawContent()
                val g = glow.value
                if (g <= 0f) return@drawWithContent
                val fill = (g / 0.4f).coerceIn(0f, 1f)
                val fade = 1f - ((g - 0.5f) / 0.5f).coerceIn(0f, 1f)
                val notchW = 26.dp.toPx()
                val notchH = 3.dp.toPx()
                val cx = size.width / 2f
                val y = size.height - 12.dp.toPx()
                drawRoundRect(
                    color = accent.copy(alpha = 0.10f * fade),
                    topLeft = Offset(cx - notchW * 0.95f, y - 5.dp.toPx()),
                    size = Size(notchW * 1.9f, notchH + 10.dp.toPx()),
                    cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                )
                drawRoundRect(
                    color = accent.copy(alpha = 0.18f * fade),
                    topLeft = Offset(cx - notchW * 0.7f, y - 2.dp.toPx()),
                    size = Size(notchW * 1.4f, notchH + 4.dp.toPx()),
                    cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                )
                drawRoundRect(
                    color = accent.copy(alpha = 0.30f * fade),
                    topLeft = Offset(cx - notchW / 2f, y),
                    size = Size(notchW, notchH),
                    cornerRadius = CornerRadius(notchH / 2f, notchH / 2f)
                )
                if (fill > 0f) {
                    drawRoundRect(
                        color = accent.copy(alpha = 0.95f * fade),
                        topLeft = Offset(cx - notchW / 2f, y),
                        size = Size(notchW * fill, notchH),
                        cornerRadius = CornerRadius(notchH / 2f, notchH / 2f)
                    )
                }
            }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val b = bounce.value
                    if (b > 0f) {
                        val hop = abs(sin(2f * PI.toFloat() * b)) * (1f - b) * (1f - b)
                        translationY = -6.dp.toPx() * hop
                        scaleX = 1f + 0.10f * hop
                        scaleY = 1f + 0.10f * hop
                    } else {
                        translationY = 0f
                        scaleX = 1f
                        scaleY = 1f
                    }
                }
        ) {
            content()
        }
    }
}

// ---------------------------------------------------------------------------
// The swipe card's motion (used by SwipeableBookHero in MainActivity.kt).
// ---------------------------------------------------------------------------

/**
 * The swipe card's horizontal offset in px. A drag writes it synchronously from the pointer callback
 * (same frame, no coroutine per event); settle and exit animations write it from one coroutine at a time.
 * Only graphicsLayer / draw lambdas read it, so moving the card re-runs its layers, never its composition.
 */
class HeroSwipeMotion {
    private val x = mutableFloatStateOf(0f)
    private var job: Job? = null

    /** Speed of the running animation (px/s), so a card caught mid-settle hands that speed on. */
    var animatedVelocity = 0f
        private set

    val offset: Float get() = x.floatValue

    /** Stops a running settle (a drag or an exit takes over from wherever the card is). */
    fun stop() {
        job?.cancel()
        job = null
        animatedVelocity = 0f
    }

    fun dragBy(delta: Float) {
        if (delta.isFinite()) x.floatValue += delta
    }

    fun snapTo(value: Float) {
        stop()
        x.floatValue = if (value.isFinite()) value else 0f
    }

    /** Settles toward [target] in [scope] (cancelling the previous settle), carrying [initialVelocity]. */
    fun launchTo(scope: CoroutineScope, target: Float, initialVelocity: Float, spec: AnimationSpec<Float>) {
        stop()
        // Undispatched: the settle starts from this very callback (no frame where the card hangs still).
        job = scope.launch(start = CoroutineStart.UNDISPATCHED) { animateTo(target, initialVelocity, spec) }
    }

    /** One animation from the current offset; the caller owns the coroutine (used by the exit). */
    suspend fun animateTo(target: Float, initialVelocity: Float, spec: AnimationSpec<Float>) {
        val to = if (target.isFinite()) target else 0f
        val v = if (initialVelocity.isFinite()) initialVelocity else 0f
        animate(initialValue = x.floatValue, targetValue = to, initialVelocity = v, animationSpec = spec) { value, velocity ->
            x.floatValue = value
            animatedVelocity = velocity
        }
        animatedVelocity = 0f
    }
}

/**
 * A cubic ease (Hermite) that starts with slope [startSlope] and ends with slope [endSlope], both in
 * "whole distance per whole duration", so a tween can begin at exactly the finger's release speed.
 * Both slopes are kept in 0..3, where the curve is monotonic (no overshoot, never backs up).
 */
internal class VelocityMatchedEasing(startSlope: Float, endSlope: Float) : Easing {
    private val s = if (startSlope.isFinite()) startSlope.coerceIn(0f, 3f) else 0f
    private val e = if (endSlope.isFinite()) endSlope.coerceIn(0f, 3f) else 0f

    override fun transform(fraction: Float): Float {
        val t = fraction.coerceIn(0f, 1f)
        val t2 = t * t
        val t3 = t2 * t
        return (t3 - 2f * t2 + t) * s + (3f * t2 - 2f * t3) + (t3 - t2) * e
    }
}

/**
 * Start slope for [VelocityMatchedEasing]: a release [velocity] (px/s) over [distance] px in [millis] ms.
 * Zero for a release away from the target or a degenerate distance.
 */
internal fun velocityMatchedSlope(velocity: Float, distance: Float, millis: Int): Float {
    if (!velocity.isFinite() || !distance.isFinite() || abs(distance) < 1f || millis <= 0) return 0f
    val slope = velocity * (millis / 1000f) / distance
    return if (slope.isFinite()) slope.coerceIn(0f, 3f) else 0f
}

/**
 * Lets the Want to Read / Not interested buttons run the same fly-away as a swipe on the card.
 * The card registers itself while it is on screen.
 */
class HeroSwipeController {
    internal var handler: ((Boolean) -> Unit)? = null
    internal var flying: (() -> Boolean)? = null

    /** Flies the card off ([right] = Want to Read); false when no card is listening (call the action directly). */
    fun swipe(right: Boolean): Boolean {
        val h = handler ?: return false
        h(right)
        return true
    }

    /** True while the card is flying off for a committed swipe: other actions on that card are ignored. */
    fun isFlying(): Boolean = flying?.invoke() == true
}

/** Records a node's measured width (px) into [into] without causing a recomposition. */
internal fun Modifier.recordWidthPx(into: FloatArray): Modifier = this.onSizeChanged { into[0] = it.width.toFloat() }

/**
 * The next card waiting underneath the swipe card: laid out at its own natural height from the top
 * (so it is already where it will sit once it is on top), clipped to the current card's box, and kept
 * out of the accessibility tree until it is on top.
 */
internal fun Modifier.swipeUnderCardLayout(): Modifier = this
    .clipToBounds()
    .wrapContentHeight(align = Alignment.Top, unbounded = true)
    .clearAndSetSemantics { }

/** A swipe hint that fades and grows in with [visibility] (0..1) in its own layer; hidden from TalkBack. */
internal fun Modifier.swipeHintFade(visibility: () -> Float): Modifier = this
    .clearAndSetSemantics { }
    .graphicsLayer {
        val v = visibility()
        val a = if (v.isFinite()) v.coerceIn(0f, 1f) else 0f
        alpha = a
        val s = 0.9f + 0.1f * a
        scaleX = s
        scaleY = s
    }
