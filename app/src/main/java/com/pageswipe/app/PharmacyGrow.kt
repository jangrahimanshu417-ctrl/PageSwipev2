package com.pageswipe.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------------------------------------------
// v3.1.0 "Painting grows into the story header": when a feeling is opened from a tile on the Pharmacy home, its
// painting rises out of that tile and grows into the story's painted header, then cross-fades into the real one.
// No shared-element APIs: one header-sized layer whose window (outer graphicsLayer, rounded clip) scales from the
// tile's bounds to the header's, while an inner layer counter-scales so the painting itself only ever scales
// evenly (a "cover" crop, never stretched). All motion is read in graphicsLayer (draw phase), nothing recomposes.
// ---------------------------------------------------------------------------------------------------------------

/**
 * Place last in the reader's full-size root Box (inside its Dialog). [origin] is the tapped tile in screen pixels
 * (rememberScreenRectOf); [header] the painted header's bounds in this window (boundsInWindow). [progress] runs
 * 0 (at the tile) → 1 (at the header); [opacity] fades the overlay out once the real header shows underneath.
 */
@Composable
internal fun PaintingGrowOverlay(
    artKey: String,
    origin: Rect,
    header: Rect,
    progress: () -> Float,
    opacity: () -> Float,
    fadeTo: Color,
) {
    val view = LocalView.current
    val density = LocalDensity.current
    val widthDp = with(density) { header.width.toDp() }
    val heightDp = with(density) { header.height.toDp() }
    val clipShape = remember { RoundedCornerShape(22.dp) }
    // The window's top-left on screen (to turn the tile's screen bounds into window bounds) and this Box's place
    // in the window (to place the header-sized layer).
    val windowOnScreen = remember {
        val onScreen = IntArray(2)
        val inWindow = IntArray(2)
        runCatching {
            view.getLocationOnScreen(onScreen)
            view.getLocationInWindow(inWindow)
        }
        floatArrayOf((onScreen[0] - inWindow[0]).toFloat(), (onScreen[1] - inWindow[1]).toFloat())
    }
    val rootInWindow = remember { floatArrayOf(0f, 0f) }
    val hw = header.width
    val hh = header.height
    val startX = if (hw > 0f) origin.width / hw else 1f
    val startY = if (hh > 0f) origin.height / hh else 1f
    val dx = origin.center.x - windowOnScreen[0] - header.center.x
    val dy = origin.center.y - windowOnScreen[1] - header.center.y

    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { c ->
                val p = c.positionInWindow()
                rootInWindow[0] = p.x
                rootInWindow[1] = p.y
            }
    ) {
        Box(
            Modifier
                .offset { IntOffset((header.left - rootInWindow[0]).roundToInt(), (header.top - rootInWindow[1]).roundToInt()) }
                .size(width = widthDp, height = heightDp)
                .graphicsLayer {
                    val t = progress().coerceIn(0f, 1f)
                    val f = 1f - t
                    scaleX = startX + (1f - startX) * t
                    scaleY = startY + (1f - startY) * t
                    translationX = dx * f
                    translationY = dy * f
                    alpha = opacity().coerceIn(0f, 1f)
                    shape = clipShape
                    clip = true
                }
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val t = progress().coerceIn(0f, 1f)
                        val sx = startX + (1f - startX) * t
                        val sy = startY + (1f - startY) * t
                        val s = max(sx, sy)
                        scaleX = if (sx > 0.0001f) s / sx else 1f
                        scaleY = if (sy > 0.0001f) s / sy else 1f
                    }
            ) {
                PharmacyArtHeader(key = artKey, height = heightDp, calmMotion = true, fadeTo = fadeTo)
            }
        }
    }
}
