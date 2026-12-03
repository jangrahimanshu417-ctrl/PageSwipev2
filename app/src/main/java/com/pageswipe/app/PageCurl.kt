package com.pageswipe.app

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sin
import kotlin.math.sqrt

// ---------------------------------------------------------------------------
// Real paper page curl (room themes). No bitmaps, no shaders: the card is drawn
// twice with clipPath — once flat for the part of the sheet still lying down,
// once reflected across the fold line for the lifted flap (the back of the paper,
// with the print faintly bleeding through, mirrored).
//
// Geometry: a corner (or edge point) C of the sheet is carried by the drag to T.
// The fold is the perpendicular bisector of C–T. Every point of the sheet on C's
// side of the fold is "turned" and appears reflected across the fold.
// ---------------------------------------------------------------------------

/** Horizontal drag (px) past which a released page completes its turn. */
internal const val PAGE_CURL_COMMIT_PX = 145f

/** How strongly a grab near the top or bottom tilts the fold into a diagonal corner curl. */
private const val CURL_CORNER_LIFT = 0.34f

/** Indices into the FloatArray the swipe card keeps for the curl (no recomposition while dragging). */
internal const val CURL_W = 0
internal const val CURL_H = 1
internal const val CURL_GRAB_Y = 2
internal const val CURL_START_Y = 3
internal const val CURL_DRAG_Y = 4
internal const val CURL_END = 5
internal const val CURL_SLOTS = 6

private val FLAP_SHADOW_WIDTHS_DP = floatArrayOf(26f, 16f, 9f, 4f)
private val FLAP_SHADOW_ALPHAS = floatArrayOf(0.030f, 0.045f, 0.060f, 0.070f)

/**
 * Vector from the grabbed corner C to where it is carried (T), written into [out] as
 * [cx, cy, vx, vy]. A drag to the right lifts the sheet from its left edge, a drag to the
 * left from its right edge (like turning a book's page). Grabbing near the bottom or top
 * lifts that corner, which tilts the fold; grabbing near the middle gives an upright fold.
 */
private fun curlCornerVector(
    width: Float,
    height: Float,
    drag: Float,
    grabY: Float,
    dragY: Float,
    out: FloatArray
): Boolean {
    val d = abs(drag)
    if (d < 0.5f || width <= 1f || height <= 1f) return false
    val movingRight = drag > 0f
    val tilt = (((grabY / height) - 0.5f) * 2f).coerceIn(-1f, 1f)
    val fromBottom = tilt >= 0f
    val lift = d * CURL_CORNER_LIFT * abs(tilt)
    val raw = (if (fromBottom) -lift else lift) + dragY * 0.5f
    val vy = if (fromBottom) raw.coerceIn(-0.9f * d, 0.08f * d) else raw.coerceIn(-0.08f * d, 0.9f * d)
    out[0] = if (movingRight) 0f else width
    out[1] = if (fromBottom) height else 0f
    out[2] = if (movingRight) d else -d
    out[3] = vy
    return true
}

/** True when every corner of the sheet lies on the turned side of the fold. */
private fun allCornersTurned(width: Float, height: Float, v: FloatArray): Boolean {
    val cx = v[0]
    val cy = v[1]
    val vx = v[2]
    val vy = v[3]
    val half = (vx * vx + vy * vy) * 0.5f
    val xs = floatArrayOf(0f, width, width, 0f)
    val ys = floatArrayOf(0f, 0f, height, height)
    for (i in 0 until 4) {
        if ((xs[i] - cx) * vx + (ys[i] - cy) * vy >= half) return false
    }
    return true
}

/**
 * Drag distance at which the whole sheet has turned over (plus a small margin so the
 * shadows are gone too). Used as the target of the completion animation. 0 when unknown.
 */
internal fun pageCurlCompletionDistance(
    width: Float,
    height: Float,
    movingRight: Boolean,
    grabY: Float,
    dragY: Float
): Float {
    if (width <= 1f || height <= 1f) return 0f
    val v = FloatArray(4)
    val step = width * 0.05f
    var d = width * 0.5f
    for (i in 0 until 160) {
        if (curlCornerVector(width, height, if (movingRight) d else -d, grabY, dragY, v) &&
            allCornersTurned(width, height, v)
        ) {
            return d + width * 0.06f
        }
        d += step
    }
    return d
}

/** Shadow strength for a curl: grows as the page lifts, then fades as it lies over. */
internal fun pageCurlShadowEnvelope(distance: Float, width: Float): Float {
    if (width <= 1f) return 0f
    val t = (distance / (width * 1.7f)).coerceIn(0f, 1f)
    return sqrt(sin(PI.toFloat() * t).coerceAtLeast(0f))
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
    var normalX = 1f
        private set
    var normalY = 0f
        private set
    var normalDegrees = 0f
        private set
    /** Distance from the fold to the furthest turned point of the sheet. */
    var reach = 1f
        private set

    private val vec = FloatArray(4)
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
        if (!curlCornerVector(width, height, drag, grabY, dragY, vec)) return
        val cx = vec[0]
        val cy = vec[1]
        val vx = vec[2]
        val vy = vec[3]
        val len = sqrt(vx * vx + vy * vy)
        if (len < 0.5f) return
        normalX = vx / len
        normalY = vy / len
        foldX = cx + vx * 0.5f
        foldY = cy + vy * 0.5f
        normalDegrees = Math.toDegrees(atan2(normalY.toDouble(), normalX.toDouble())).toFloat()

        cornerX[0] = 0f; cornerY[0] = 0f
        cornerX[1] = width; cornerY[1] = 0f
        cornerX[2] = width; cornerY[2] = height
        cornerX[3] = 0f; cornerY[3] = height

        var maxTurned = 0f
        var anyFront = false
        for (i in 0 until 4) {
            val s = (cornerX[i] - foldX) * normalX + (cornerY[i] - foldY) * normalY
            side[i] = s
            if (s > 0f) anyFront = true
            if (-s > maxTurned) maxTurned = -s
        }

        // Split the sheet rectangle along the fold (Sutherland–Hodgman against one half-plane).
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
        active = turnedStarted
    }
}

private fun addCurlPoint(path: Path, started: Boolean, x: Float, y: Float): Boolean {
    if (started) path.lineTo(x, y) else path.moveTo(x, y)
    return true
}

/**
 * Draws the card as a curling sheet of paper. Call from drawWithContent after
 * [PageCurlGeometry.update] has returned an active geometry.
 *
 * @param paperAlpha opacity of the paper behind the print on the part still lying flat.
 * @param shadowStrength 0..1 envelope for the cast shadows (see [pageCurlShadowEnvelope]).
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

    // 1. The part of the sheet still lying flat: paper and print, clipped at the fold.
    if (!g.frontEmpty) {
        clipPath(g.frontPath) {
            if (paperAlpha > 0f) {
                drawRoundRect(color = paper.copy(alpha = paperAlpha.coerceIn(0f, 1f)), cornerRadius = corner)
            }
            this@drawPageCurl.drawContent()
        }
    }

    // 2. Cast shadow on what the lifted page uncovers (the next card), just beyond the fold.
    if (envelope > 0.01f) {
        val shadowLen = (18.dp.toPx() + 46.dp.toPx() * envelope).coerceAtMost(g.reach).coerceAtLeast(1f)
        clipPath(g.turnedPath) {
            drawRect(
                brush = Brush.linearGradient(
                    0f to Color.Black.copy(alpha = 0.34f * envelope),
                    0.3f to Color.Black.copy(alpha = 0.16f * envelope),
                    0.65f to Color.Black.copy(alpha = 0.05f * envelope),
                    1f to Color.Transparent,
                    start = pivot,
                    end = Offset(g.foldX - g.normalX * shadowLen, g.foldY - g.normalY * shadowLen)
                )
            )
        }
    }

    // 3 + 4. Everything below is drawn reflected across the fold line.
    withTransform({
        rotate(g.normalDegrees, pivot)
        scale(-1f, 1f, pivot)
        rotate(-g.normalDegrees, pivot)
    }) {
        // 3. Soft shadow of the flap on the page beneath it (stacked strokes, widest faintest).
        if (envelope > 0.01f) {
            for (i in FLAP_SHADOW_WIDTHS_DP.indices) {
                drawPath(
                    path = g.turnedPath,
                    color = Color.Black.copy(alpha = FLAP_SHADOW_ALPHAS[i] * envelope),
                    style = g.flapStroke(i, density)
                )
            }
        }
        // 4. The flap: back of the paper with the print bleeding through, mirrored.
        clipPath(g.turnedPath) {
            drawRoundRect(color = paperBack, cornerRadius = corner)
            this@drawPageCurl.drawContent()
            drawRoundRect(color = paperBack.copy(alpha = 0.88f), cornerRadius = corner)
            // Curvature: dark crease at the fold, a highlight where the paper bends, flat beyond.
            drawRect(
                brush = Brush.linearGradient(
                    0f to Color.Black.copy(alpha = 0.22f),
                    0.05f to Color.Black.copy(alpha = 0.10f),
                    0.16f to Color.White.copy(alpha = 0.24f),
                    0.34f to Color.White.copy(alpha = 0.06f),
                    0.7f to Color.Transparent,
                    1f to Color.Black.copy(alpha = 0.07f),
                    start = pivot,
                    end = Offset(g.foldX - g.normalX * g.reach, g.foldY - g.normalY * g.reach)
                )
            )
        }
    }
}
