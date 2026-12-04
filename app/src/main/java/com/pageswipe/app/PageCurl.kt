package com.pageswipe.app

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

// ---------------------------------------------------------------------------
// Book-style page turn (room themes), after Google Play Books: a stiff page that
// rolls over a cylinder at the fold rather than a floppy sheet. No bitmaps, no
// shaders: the card is drawn twice with clipPath — once flat for the part of the
// page still lying down, once reflected across the fold AND compressed along the
// fold normal (CURL_ROLL) for the lifted part, so the back of the page reads as
// paper rolled over itself, not a flat mirror.
//
// Geometry: the fold is a nearly vertical line (tilt at most ±12°) whose depth
// grows with the drag. The page's free edge — fold + rolled flap — follows the
// finger with slight resistance (CURL_FOLLOW). Every point of the page on the
// lifted side of the fold is turned.
// ---------------------------------------------------------------------------

/** Horizontal drag (px) past which a released page completes its turn. */
internal const val PAGE_CURL_COMMIT_PX = 145f

/** Spring stiffness for laying an uncommitted page back down (critically damped: firm, no wobble). */
internal const val PAGE_CURL_SETTLE_STIFFNESS = 520f

/** Duration of the completed turn after a committed release (FastOutSlowIn). */
internal const val PAGE_CURL_TURN_MILLIS = 390

/** Largest lean of the fold away from vertical: 12 degrees, in radians. */
private const val CURL_MAX_TILT_RADIANS = 0.20944f

/** The turned flap is drawn this much shorter along the fold normal: paper rolled over a cylinder. */
private const val CURL_ROLL = 0.58f

/** Page-edge travel per px of finger travel: a little resistance, like a real page with some stiffness. */
private const val CURL_FOLLOW = 0.9f

/** How much grabbing near the top or bottom leans the fold toward that corner. */
private const val CURL_GRAB_LEAN = 0.55f

/** How much vertical finger travel leans the fold (squared response: small wobbles barely count). */
private const val CURL_LIFT_LEAN = 1.6f

/** Fraction of the page width over which the lean eases in at the start of a turn. */
private const val CURL_TILT_ONSET = 0.3f

/** Length (px) of the cached gradients; each draw scales them to the length it needs. */
private const val GRADIENT_SPAN = 100f

/** Indices into the FloatArray the swipe card keeps for the curl (no recomposition while dragging). */
internal const val CURL_W = 0
internal const val CURL_H = 1
internal const val CURL_GRAB_Y = 2
internal const val CURL_START_Y = 3
internal const val CURL_DRAG_Y = 4
internal const val CURL_END = 5
internal const val CURL_SLOTS = 6

private val FLAP_SHADOW_WIDTHS_DP = floatArrayOf(22f, 13f, 7f, 3f)
private val FLAP_SHADOW_ALPHAS = floatArrayOf(0.030f, 0.045f, 0.060f, 0.075f)

// Cached shading (built once): all of them run from x = 0 to GRADIENT_SPAN and are positioned by a transform.

/** Cylinder band on the back of the page at the fold: dark crease, bright highlight, soft falloff. */
private val CreaseBrush: Brush = Brush.horizontalGradient(
    0f to Color.Black.copy(alpha = 0.26f),
    0.08f to Color.Black.copy(alpha = 0.12f),
    0.30f to Color.White.copy(alpha = 0.30f),
    0.60f to Color.White.copy(alpha = 0.10f),
    1f to Color.White.copy(alpha = 0f),
    startX = 0f,
    endX = GRADIENT_SPAN
)

/** Across the whole flap: flat paper, a touch darker toward the free edge as it lifts from the light. */
private val FlapFalloffBrush: Brush = Brush.horizontalGradient(
    0f to Color.Black.copy(alpha = 0f),
    0.5f to Color.Black.copy(alpha = 0f),
    0.88f to Color.Black.copy(alpha = 0.05f),
    1f to Color.Black.copy(alpha = 0.10f),
    startX = 0f,
    endX = GRADIENT_SPAN
)

/** Shadow the roll casts on what it uncovers (the next card), just beyond the fold. */
private val RollShadowBrush: Brush = Brush.horizontalGradient(
    0f to Color.Black.copy(alpha = 0.34f),
    0.25f to Color.Black.copy(alpha = 0.17f),
    0.6f to Color.Black.copy(alpha = 0.05f),
    1f to Color.Black.copy(alpha = 0f),
    startX = 0f,
    endX = GRADIENT_SPAN
)

/**
 * Lean of the fold in radians (positive: the bottom corner leads). Grabbing near the bottom or
 * top leans it toward that corner; lifting the finger up or down adds a little more, with a
 * squared response so small vertical movement barely tilts it. Eased, never beyond ±12°, and
 * faded in over the first part of the turn so the fold starts upright.
 */
private fun curlTilt(width: Float, height: Float, travel: Float, grabY: Float, dragY: Float): Float {
    val grab = (((grabY / height) - 0.5f) * 2f).coerceIn(-1f, 1f)
    val lift = (dragY / height).coerceIn(-1f, 1f)
    val lean = (grab * CURL_GRAB_LEAN - lift * abs(lift) * CURL_LIFT_LEAN).coerceIn(-1f, 1f)
    val eased = lean * (1.5f - 0.5f * lean * lean)
    val onset = (travel / (width * CURL_TILT_ONSET)).coerceIn(0f, 1f)
    val onsetEased = onset * onset * (3f - 2f * onset)
    return eased * onsetEased * CURL_MAX_TILT_RADIANS
}

/**
 * Drag distance at which the whole page has turned over (plus a small margin so the shadows are
 * gone too). Used as the target of the completion animation. 0 when the size is unknown.
 */
internal fun pageCurlCompletionDistance(
    width: Float,
    height: Float,
    movingRight: Boolean,
    grabY: Float,
    dragY: Float
): Float {
    if (width <= 1f || height <= 1f) return 0f
    val dir = if (movingRight) 1f else -1f
    // A full turn is far past the lean's onset, so the lean is at its released value.
    val tilt = curlTilt(width, height, width * 4f, grabY, dragY)
    val nx = dir * cos(tilt)
    val ny = -sin(tilt)
    val edgeX = if (movingRight) 0f else width
    val edgeY = height * 0.5f
    val full = maxOf(
        maxOf((0f - edgeX) * nx + (0f - edgeY) * ny, (width - edgeX) * nx + (0f - edgeY) * ny),
        maxOf((width - edgeX) * nx + (height - edgeY) * ny, (0f - edgeX) * nx + (height - edgeY) * ny)
    )
    val depth = full + width * 0.03f
    return depth * (1f + CURL_ROLL) / CURL_FOLLOW
}

/**
 * Initial velocity (px/s) for the settle-back spring: carries the finger's speed, but never so
 * much toward rest that the critically damped page would overshoot and curl the other way.
 */
internal fun pageCurlSettleVelocity(offset: Float, velocity: Float): Float {
    if (offset == 0f) return 0f
    val towardRest = (velocity > 0f) != (offset > 0f)
    val limit = if (towardRest) sqrt(PAGE_CURL_SETTLE_STIFFNESS) * abs(offset) * 0.9f else 1600f
    return velocity.coerceIn(-limit, limit)
}

/** Reusable fold geometry: the two clip polygons and the fold line. Paths are reused every frame. */
internal class PageCurlGeometry {
    val frontPath = Path()
    val turnedPath = Path()
    var active = false
        private set
    var frontEmpty = false
        private set
    var foldX = 0f
        private set
    var foldY = 0f
        private set
    /** Unit normal of the fold, pointing from the lifted side into the side still lying flat. */
    var normalX = 1f
        private set
    var normalY = 0f
        private set
    var normalDegrees = 0f
        private set
    /** Distance from the fold to the furthest turned point of the page (flat page px, before rolling). */
    var reach = 1f
        private set
    /** 0..1 strength of the shadows: grows as the page lifts, gone once it has turned over. */
    var shadowEnvelope = 0f
        private set

    private val cornerX = FloatArray(4)
    private val cornerY = FloatArray(4)
    private val side = FloatArray(4)
    private val strokes = arrayOfNulls<Stroke>(FLAP_SHADOW_WIDTHS_DP.size)
    private var strokeDensity = 0f

    fun flapStroke(index: Int, density: Float): Stroke {
        if (density != strokeDensity) {
            for (i in strokes.indices) strokes[i] = null
            strokeDensity = density
        }
        val cached = strokes[index]
        if (cached != null) return cached
        val made = Stroke(width = FLAP_SHADOW_WIDTHS_DP[index] * density)
        strokes[index] = made
        return made
    }

    fun update(width: Float, height: Float, drag: Float, grabY: Float, dragY: Float) {
        active = false
        if (abs(drag) < 0.5f || width <= 1f || height <= 1f) return
        // A drag to the right lifts the page from its left edge, a drag to the left from its right edge.
        val dir = if (drag > 0f) 1f else -1f
        val travel = abs(drag) * CURL_FOLLOW
        val tilt = curlTilt(width, height, travel, grabY, dragY)
        val nx = dir * cos(tilt)
        val ny = -sin(tilt)
        val edgeX = if (dir > 0f) 0f else width
        val edgeY = height * 0.5f
        // The free edge sits at fold + rolled flap = depth * (1 + CURL_ROLL) from where it started.
        val depth = travel / (1f + CURL_ROLL)
        normalX = nx
        normalY = ny
        foldX = edgeX + nx * depth
        foldY = edgeY + ny * depth
        normalDegrees = Math.toDegrees(atan2(ny.toDouble(), nx.toDouble())).toFloat()

        cornerX[0] = 0f; cornerY[0] = 0f
        cornerX[1] = width; cornerY[1] = 0f
        cornerX[2] = width; cornerY[2] = height
        cornerX[3] = 0f; cornerY[3] = height

        var maxTurned = 0f
        var fullDepth = 0f
        var anyFront = false
        for (i in 0 until 4) {
            val rel = (cornerX[i] - edgeX) * nx + (cornerY[i] - edgeY) * ny
            if (rel > fullDepth) fullDepth = rel
            val s = rel - depth
            side[i] = s
            if (s > 0f) anyFront = true
            if (-s > maxTurned) maxTurned = -s
        }

        // Split the page rectangle along the fold (Sutherland–Hodgman against one half-plane).
        frontPath.reset()
        turnedPath.reset()
        var frontStarted = false
        var turnedStarted = false
        for (i in 0 until 4) {
            val j = (i + 1) % 4
            val sp = side[i]
            val sq = side[j]
            val px = cornerX[i]
            val py = cornerY[i]
            if (sp >= 0f) frontStarted = addCurlPoint(frontPath, frontStarted, px, py)
            if (sp <= 0f) turnedStarted = addCurlPoint(turnedPath, turnedStarted, px, py)
            if ((sp > 0f && sq < 0f) || (sp < 0f && sq > 0f)) {
                val t = sp / (sp - sq)
                val ix = px + (cornerX[j] - px) * t
                val iy = py + (cornerY[j] - py) * t
                frontStarted = addCurlPoint(frontPath, frontStarted, ix, iy)
                turnedStarted = addCurlPoint(turnedPath, turnedStarted, ix, iy)
            }
        }
        if (frontStarted) frontPath.close()
        if (turnedStarted) turnedPath.close()
        frontEmpty = !anyFront
        reach = maxTurned.coerceAtLeast(1f)
        val progress = if (fullDepth > 1f) (depth / fullDepth).coerceIn(0f, 1f) else 1f
        shadowEnvelope = sqrt(sin(PI.toFloat() * progress).coerceAtLeast(0f))
        active = turnedStarted
    }
}

private fun addCurlPoint(path: Path, started: Boolean, x: Float, y: Float): Boolean {
    if (started) path.lineTo(x, y) else path.moveTo(x, y)
    return true
}

/**
 * Draws one of the cached GRADIENT_SPAN gradients as a band starting at [origin], running
 * [length] px in the direction [degrees] and wide enough to cover the page along the fold.
 */
private fun DrawScope.drawShadeBand(
    brush: Brush,
    origin: Offset,
    degrees: Float,
    length: Float,
    span: Float,
    alpha: Float
) {
    if (length <= 0.5f || alpha <= 0f) return
    withTransform({
        translate(origin.x, origin.y)
        rotate(degrees, Offset.Zero)
        scale(length / GRADIENT_SPAN, 1f, Offset.Zero)
    }) {
        drawRect(
            brush = brush,
            topLeft = Offset(0f, -span),
            size = Size(GRADIENT_SPAN, span * 2f),
            alpha = alpha.coerceIn(0f, 1f)
        )
    }
}

/**
 * Draws the card as a page being turned. Call from drawWithContent after
 * [PageCurlGeometry.update] has returned an active geometry.
 *
 * @param paperAlpha opacity of the paper behind the print on the part still lying flat.
 * @param shadowStrength 0..1 envelope for the shadows (see [PageCurlGeometry.shadowEnvelope]).
 */
internal fun ContentDrawScope.drawPageCurl(
    geometry: PageCurlGeometry,
    paper: Color,
    paperBack: Color,
    paperAlpha: Float,
    cornerRadiusPx: Float,
    shadowStrength: Float
) {
    val g = geometry
    val corner = CornerRadius(cornerRadiusPx, cornerRadiusPx)
    val pivot = Offset(g.foldX, g.foldY)
    val envelope = shadowStrength.coerceIn(0f, 1f)
    // Direction from the fold into the lifted side, and a band width that covers the page along the fold.
    val towardLifted = g.normalDegrees + 180f
    val span = size.width + size.height

    // 1. The part of the page still lying flat: paper and print, clipped at the fold.
    if (!g.frontEmpty) {
        clipPath(g.frontPath) {
            if (paperAlpha > 0f) {
                drawRoundRect(color = paper.copy(alpha = paperAlpha.coerceIn(0f, 1f)), cornerRadius = corner)
            }
            this@drawPageCurl.drawContent()
        }
    }

    if (envelope > 0.01f) {
        // 2. The roll's shadow on what the lifted page uncovers (the next card), just beyond the fold.
        val shadowLen = (14.dp.toPx() + 34.dp.toPx() * envelope).coerceAtMost(g.reach)
        clipPath(g.turnedPath) {
            drawShadeBand(RollShadowBrush, pivot, towardLifted, shadowLen, span, envelope)
        }
        // 3. Soft shadow of the rolled flap on the page beneath it (stacked strokes, widest faintest),
        //    kept within the card.
        clipRect(0f, 0f, size.width, size.height) {
            withTransform({
                rotate(g.normalDegrees, pivot)
                scale(-CURL_ROLL, 1f, pivot)
                rotate(-g.normalDegrees, pivot)
            }) {
                for (i in FLAP_SHADOW_WIDTHS_DP.indices) {
                    drawPath(
                        path = g.turnedPath,
                        color = Color.Black.copy(alpha = FLAP_SHADOW_ALPHAS[i] * envelope),
                        style = g.flapStroke(i, density)
                    )
                }
            }
        }
    }

    // 4. The flap: reflected across the fold and compressed along its normal (rolled paper).
    //    Back of the page: mostly opaque paper with only a faint mirrored bleed of the print.
    withTransform({
        rotate(g.normalDegrees, pivot)
        scale(-CURL_ROLL, 1f, pivot)
        rotate(-g.normalDegrees, pivot)
    }) {
        clipPath(g.turnedPath) {
            drawRoundRect(color = paperBack, cornerRadius = corner)
            this@drawPageCurl.drawContent()
            drawRoundRect(color = paperBack.copy(alpha = 0.9f), cornerRadius = corner)
            drawShadeBand(FlapFalloffBrush, pivot, towardLifted, g.reach, span, 1f)
            // The cylinder at the fold, about 30 dp wide on screen once the flap is rolled.
            val band = (30.dp.toPx() / CURL_ROLL).coerceAtMost(g.reach)
            drawShadeBand(CreaseBrush, pivot, towardLifted, band, span, 1f)
        }
    }
}
