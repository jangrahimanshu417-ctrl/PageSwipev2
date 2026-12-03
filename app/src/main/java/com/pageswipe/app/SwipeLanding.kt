package com.pageswipe.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sin

// ---------------------------------------------------------------------------
// "Swipes that land somewhere": a right swipe sends a small copy of the cover along
// an arc into the Bookshelf tab (which bounces and shows a gold slot filling); a left
// swipe lets the cover drift away like a falling leaf. Calm motion: a simple fade.
// All positions are in root coordinates; the overlay converts to its own.
// ---------------------------------------------------------------------------

/** Provided once at the app root (PageSwipeV14App); null means "no landing effects". */
val LocalSwipeLanding = staticCompositionLocalOf<SwipeLandingState?> { null }

private const val MAX_LANDINGS_IN_FLIGHT = 3
private val KraftTone = Color(0xFFB48A5A)
private val KraftShade = Color(0xFF8E6A43)

class SwipeLandingFlight internal constructor(
    val id: Long,
    val book: BookVolume,
    val wrapped: Boolean,
    val start: Offset,
    val end: Offset,
    val hasEnd: Boolean,
    val toShelf: Boolean,
    val calm: Boolean,
    val width: Dp,
    val height: Dp,
    val sway: Float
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
     * Starts a landing from [startInRoot] (the cover centre, root coordinates).
     * [toShelf] = right swipe (want to read); otherwise a pass (falling leaf).
     */
    fun startLanding(
        book: BookVolume,
        wrapped: Boolean,
        startInRoot: Offset,
        toShelf: Boolean,
        calm: Boolean,
        coverWidth: Dp,
        coverHeight: Dp
    ) {
        while (flights.size >= MAX_LANDINGS_IN_FLIGHT) flights.removeAt(0)
        val shelfKnown = !shelfX.isNaN() && !shelfY.isNaN()
        nextId += 1L
        flights.add(
            SwipeLandingFlight(
                id = nextId,
                book = book,
                wrapped = wrapped,
                start = startInRoot,
                end = if (shelfKnown) Offset(shelfX, shelfY) else Offset.Zero,
                hasEnd = toShelf && shelfKnown,
                toShelf = toShelf,
                calm = calm,
                width = if (toShelf) 48.dp else coverWidth,
                height = if (toShelf) 72.dp else coverHeight,
                sway = if (nextId % 2L == 0L) 1f else -1f
            )
        )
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
    val fly = flight.toShelf && flight.hasEnd && !flight.calm
    val leaf = !flight.toShelf && !flight.calm
    LaunchedEffect(flight.id) {
        val millis = when {
            fly -> 660
            leaf -> 820
            else -> 380
        }
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = millis, easing = if (leaf) LinearEasing else FastOutSlowInEasing)
        )
        state.finish(flight)
    }
    val cardShape = RoundedCornerShape(if (flight.toShelf) 6.dp else 8.dp)
    val ribbon = palette.accentGold
    Box(
        modifier = Modifier
            .size(flight.width, flight.height)
            .graphicsLayer {
                val t = progress.value
                val wPx = flight.width.toPx()
                val hPx = flight.height.toPx()
                var cx = flight.start.x
                var cy = flight.start.y
                var s = 1f
                var rot = 0f
                var a: Float
                if (fly) {
                    // Quadratic arc: up a little first, then down into the Bookshelf tab.
                    val ex = flight.end.x
                    val ey = flight.end.y
                    val ctrlX = (flight.start.x + ex) * 0.5f
                    val ctrlY = minOf(flight.start.y, ey) - 110.dp.toPx()
                    val u = 1f - t
                    cx = u * u * flight.start.x + 2f * u * t * ctrlX + t * t * ex
                    cy = u * u * flight.start.y + 2f * u * t * ctrlY + t * t * ey
                    s = 1f - 0.58f * t
                    rot = -9f * sin(PI.toFloat() * t)
                    a = (t / 0.08f).coerceIn(0f, 1f) * (if (t < 0.82f) 1f else ((1f - t) / 0.18f).coerceIn(0f, 1f))
                } else if (leaf) {
                    // Falling leaf: sinusoidal sway, slow turn, falling and fading.
                    val wave = sin(t * 2.6f * PI.toFloat())
                    cx += flight.sway * (34.dp.toPx() * wave * (1f - 0.35f * t) + 26.dp.toPx() * t)
                    cy += 240.dp.toPx() * t.toDouble().pow(1.3).toFloat()
                    rot = flight.sway * (12f * sin(t * 2.6f * PI.toFloat() + 0.7f) + 22f * t)
                    s = 1f - 0.18f * t
                    a = (t / 0.06f).coerceIn(0f, 1f) * (1f - t.toDouble().pow(1.5).toFloat()).coerceIn(0f, 1f)
                } else {
                    // Calm motion (or no shelf on screen): a simple fade where the cover was.
                    s = 1f - 0.04f * t
                    a = (1f - t).coerceIn(0f, 1f)
                }
                translationX = cx - origin[0] - wPx / 2f
                translationY = cy - origin[1] - hPx / 2f
                scaleX = s
                scaleY = s
                rotationZ = rot
                alpha = a
                shadowElevation = (if (flight.toShelf) 10.dp else 14.dp).toPx() * a
                shape = cardShape
                clip = true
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
            CoverFace(book = flight.book, modifier = Modifier.fillMaxSize())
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
