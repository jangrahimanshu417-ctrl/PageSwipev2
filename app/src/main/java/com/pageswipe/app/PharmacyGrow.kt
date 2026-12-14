package com.pageswipe.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Precision
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------------------------------------------
// v3.2.0 "The whole painting first": the Pharmacy's paintings are 2:3 and the story header crops them, so a story
// with a painting now opens with the painting whole. It grows out of the tapped bottle (or fades in) to a full-
// screen, uncropped view over a dark, softly blurred copy of itself, holds for a breath ("Tap to begin" appears),
// then settles into the story's header (cover crop) while the text rises in. Tapping the header later shows the
// whole painting again (PaintingViewer). One drawing layer: the painting's window and crop are computed in the
// draw phase from a few Animatables, with a reused Path for the rounded clip, so nothing recomposes per frame and
// nothing is allocated per frame. The painting comes through Coil (shared with preloadPharmacyArt), decoded no
// larger than the screen; the blurred backdrop is a 1/16 decode blurred once off the main thread.
// calmMotion: fades only (no growing, no moving).
// ---------------------------------------------------------------------------------------------------------------

private const val REVEAL_HOLD_MS = 1800L
private const val REVEAL_HINT_AT_MS = 800L
private val RevealScrim = Color(0xFF0D0906)
private val RevealHint = Color(0xFFF3E6CC)

/** A painting decoded for full-screen viewing and a tiny, softly blurred copy for the backdrop. */
@Stable
internal class PharmPainting {
    var art by mutableStateOf<ImageBitmap?>(null)
    var blurred by mutableStateOf<ImageBitmap?>(null)
    var failed by mutableStateOf(false)
}

/** Loads [artKey]'s painting (no larger than the screen) and its blurred backdrop, off the main thread. */
@Composable
internal fun rememberPharmPainting(artKey: String): PharmPainting {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val scale = LocalDensity.current.density
    // v3.4.0: bounded by the screen's longer side both ways, so the same decode stays sharp after a rotation
    // (fit by height in landscape, by width in portrait) and is never redone for a new size.
    val maxDim = (max(configuration.screenWidthDp, configuration.screenHeightDp) * scale).roundToInt().coerceAtLeast(480)
    val maxW = maxDim
    val maxH = maxDim
    val state = remember(artKey) { PharmPainting() }
    LaunchedEffect(artKey) {
        val res = pharmacyArtFor(artKey)
        launch {
            val soft: ImageBitmap? = withContext(Dispatchers.IO) { pharmBlurredArt(context, res) }
            if (soft != null) state.blurred = soft
        }
        val art: ImageBitmap? = try {
            val builder = ImageRequest.Builder(context)
                .data(res)
                .allowRgb565(false)
                .precision(Precision.INEXACT)
            builder.size(maxW, maxH) // kt_check:ignore (ImageRequest.Builder.size, a member)
            val result = context.imageLoader.execute(builder.build())
            val drawable = (result as? SuccessResult)?.drawable
            (drawable as? BitmapDrawable)?.bitmap?.asImageBitmap()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        if (art != null) state.art = art else state.failed = true
    }
    return state
}

/** A 1/16 decode of the painting, box-blurred twice: drawn stretched to the screen it reads as a soft blur. */
private fun pharmBlurredArt(context: Context, res: Int): ImageBitmap? = try {
    val opts = BitmapFactory.Options()
    opts.inSampleSize = 16
    opts.inPreferredConfig = Bitmap.Config.ARGB_8888
    val small: Bitmap? = BitmapFactory.decodeResource(context.resources, res, opts)
    if (small == null || small.width < 2 || small.height < 2) {
        null
    } else {
        val w = small.width
        val h = small.height
        val px = IntArray(w * h)
        small.getPixels(px, 0, w, 0, 0, w, h)
        pharmBoxBlur(px, w, h, 3)
        pharmBoxBlur(px, w, h, 3)
        val out = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
        out.prepareToDraw()
        out.asImageBitmap()
    }
} catch (_: Throwable) {
    null
}

/** In-place separable box blur of ARGB pixels (edges clamped). */
private fun pharmBoxBlur(px: IntArray, w: Int, h: Int, r: Int) {
    val tmp = IntArray(px.size)
    val n = 2 * r + 1
    for (y in 0 until h) {
        val row = y * w
        for (x in 0 until w) {
            var a = 0
            var cr = 0
            var cg = 0
            var cb = 0
            for (k in -r..r) {
                val c = px[row + (x + k).coerceIn(0, w - 1)]
                a += (c ushr 24) and 0xFF
                cr += (c shr 16) and 0xFF
                cg += (c shr 8) and 0xFF
                cb += c and 0xFF
            }
            tmp[row + x] = ((a / n) shl 24) or ((cr / n) shl 16) or ((cg / n) shl 8) or (cb / n)
        }
    }
    for (x in 0 until w) {
        for (y in 0 until h) {
            var a = 0
            var cr = 0
            var cg = 0
            var cb = 0
            for (k in -r..r) {
                val c = tmp[(y + k).coerceIn(0, h - 1) * w + x]
                a += (c ushr 24) and 0xFF
                cr += (c shr 16) and 0xFF
                cg += (c shr 8) and 0xFF
                cb += c and 0xFF
            }
            px[y * w + x] = ((a / n) shl 24) or ((cr / n) shl 16) or ((cg / n) shl 8) or (cb / n)
        }
    }
}

private fun revealLerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

/**
 * Draws [image] cover-cropped into the window (l, t, r, b) with vertical focus [biasY] (-1 top .. 1 bottom) and an
 * extra [zoom] about the window's centre. At the painting's own aspect this is the whole, uncropped painting.
 */
private fun DrawScope.drawPaintingCover(image: ImageBitmap, l: Float, t: Float, r: Float, b: Float, biasY: Float, zoom: Float, alpha: Float) {
    val rw = r - l
    val rh = b - t
    if (rw < 1f || rh < 1f) return
    val iw = image.width.toFloat()
    val ih = image.height.toFloat()
    val ar = rw / rh
    var sw: Float
    var sh: Float
    if (ar > iw / ih) {
        sw = iw
        sh = iw / ar
    } else {
        sh = ih
        sw = ih * ar
    }
    val z = if (zoom < 1f) 1f else zoom
    sw /= z
    sh /= z
    val sx = (iw - sw) / 2f
    val sy = (ih - sh) * (biasY + 1f) / 2f
    val srcX = sx.roundToInt().coerceIn(0, image.width - 1)
    val srcY = sy.roundToInt().coerceIn(0, image.height - 1)
    val srcW = sw.roundToInt().coerceIn(1, image.width - srcX)
    val srcH = sh.roundToInt().coerceIn(1, image.height - srcY)
    drawImage(
        image = image,
        srcOffset = IntOffset(srcX, srcY),
        srcSize = IntSize(srcW, srcH),
        dstOffset = IntOffset(l.roundToInt(), t.roundToInt()),
        dstSize = IntSize(rw.roundToInt().coerceAtLeast(1), rh.roundToInt().coerceAtLeast(1)),
        alpha = alpha,
        filterQuality = FilterQuality.Medium
    )
}

/** A rounded rectangle traced into a reused [path] (cubic corners): no allocation per frame. */
private fun revealRoundRect(path: Path, l: Float, t: Float, r: Float, b: Float, radius: Float) {
    val rad = min(radius, min((r - l) / 2f, (b - t) / 2f)).coerceAtLeast(0f)
    val k = rad * 0.4477f
    path.reset()
    path.moveTo(l + rad, t)
    path.lineTo(r - rad, t)
    path.cubicTo(r - k, t, r, t + k, r, t + rad)
    path.lineTo(r, b - rad)
    path.cubicTo(r, b - k, r - k, b, r - rad, b)
    path.lineTo(l + rad, b)
    path.cubicTo(l + k, b, l, b - k, l, b - rad)
    path.lineTo(l, t + rad)
    path.cubicTo(l, t + k, l + k, t, l + rad, t)
    path.close()
}

/** Positions the reveal needs, kept outside the snapshot system (read in the draw phase only). */
private class RevealGeo {
    var windowX = 0f
    var windowY = 0f
    var rootX = 0f
    var rootY = 0f
    var hasHeader = false
    var hl = 0f
    var ht = 0f
    var hr = 0f
    var hb = 0f
    var headerFade: Brush? = null
}

/**
 * Place last in the reader's full-size root Box (inside its Dialog). [origin] is the tapped bottle / tile in screen
 * pixels (rememberScreenRectOf) or null to fade in; [header] returns the painted header's bounds in the window
 * (boundsInWindow), read only when the painting settles. The reader hooks:
 *  - [onCovered]: the full-screen backdrop is opaque (show the page underneath, keep its header hidden);
 *  - [onSettling]: the painting starts settling (let the story text rise in);
 *  - [onSettled]: the painting sits exactly over the header (show the real header);
 *  - [onFinished]: the overlay has faded away (remove it).
 */
@Composable
internal fun PaintingReveal(
    artKey: String,
    origin: Rect?,
    header: () -> Rect?,
    calmMotion: Boolean,
    fadeTo: Color,
    // v3.4.0: the open book's painted plate has a smaller corner than the scrolling reader's header.
    headerCorner: Dp = 22.dp,
    onCovered: () -> Unit,
    onSettling: () -> Unit,
    onSettled: () -> Unit,
    onFinished: () -> Unit,
) {
    val view = LocalView.current
    val painting = rememberPharmPainting(artKey)
    val grows = origin != null && !calmMotion
    val bg = remember { Animatable(0f) }
    val grow = remember { Animatable(if (grows) 0f else 1f) }
    val shown = remember { Animatable(if (grows) 1f else 0f) }
    val settle = remember { Animatable(0f) }
    val hint = remember { Animatable(0f) }
    val tapped = remember { mutableStateOf(false) }
    val geo = remember { RevealGeo() }
    val onScreen = remember { IntArray(2) }
    val inWindow = remember { IntArray(2) }
    val latestCovered by rememberUpdatedState(onCovered)
    val latestSettling by rememberUpdatedState(onSettling)
    val latestSettled by rememberUpdatedState(onSettled)
    val latestFinished by rememberUpdatedState(onFinished)
    val latestHeader by rememberUpdatedState(header)

    LaunchedEffect(Unit) {
        withTimeoutOrNull(1500L) { snapshotFlow { painting.art != null || painting.failed }.first { it } }
        if (painting.art != null && painting.blurred == null) {
            withTimeoutOrNull(250L) { snapshotFlow { painting.blurred != null }.first { it } }
        }
        if (painting.art == null) {
            latestCovered()
            latestSettling()
            latestSettled()
            latestFinished()
            return@LaunchedEffect
        }
        // 1. In: grow out of the bottle (or fade in), the dark blurred backdrop rising behind.
        val bgJob = launch {
            bg.animateTo(1f, tween(durationMillis = if (calmMotion) 300 else 380, easing = FastOutSlowInEasing))
        }
        if (grows) {
            grow.animateTo(1f, tween(durationMillis = 560, easing = FastOutSlowInEasing))
        } else {
            shown.animateTo(1f, tween(durationMillis = if (calmMotion) 300 else 440, easing = if (calmMotion) LinearEasing else FastOutSlowInEasing))
        }
        bgJob.join()
        latestCovered()
        // 2. Hold the whole painting for a breath; "Tap to begin" appears; a tap continues at once.
        val hintJob = launch {
            delay(REVEAL_HINT_AT_MS)
            hint.animateTo(1f, tween(durationMillis = 420))
        }
        if (!tapped.value) {
            withTimeoutOrNull(REVEAL_HOLD_MS) { snapshotFlow { tapped.value }.first { it } }
        }
        hintJob.cancel()
        launch { hint.animateTo(0f, tween(durationMillis = 180)) }
        // 3. Settle into the header while the text rises in (calm motion: cross-fade in place).
        val target: Rect? = if (calmMotion) {
            null
        } else {
            withTimeoutOrNull(700L) { snapshotFlow { latestHeader() }.first { it != null } }
        }
        if (target == null || target.width < 2f || target.height < 2f) {
            latestSettling()
            latestSettled()
            launch { bg.animateTo(0f, tween(durationMillis = 420)) }
            shown.animateTo(0f, tween(durationMillis = 420))
            latestFinished()
            return@LaunchedEffect
        }
        geo.hl = target.left - geo.rootX
        geo.ht = target.top - geo.rootY
        geo.hr = target.right - geo.rootX
        geo.hb = target.bottom - geo.rootY
        geo.headerFade = Brush.verticalGradient(
            0f to fadeTo.copy(alpha = 0f),
            0.55f to fadeTo.copy(alpha = 0.55f),
            1f to fadeTo,
            startY = geo.ht + (geo.hb - geo.ht) * 0.6f,
            endY = geo.hb
        )
        geo.hasHeader = true
        latestSettling()
        launch { bg.animateTo(0f, tween(durationMillis = 520, easing = FastOutSlowInEasing)) }
        settle.animateTo(1f, tween(durationMillis = 640, easing = FastOutSlowInEasing))
        latestSettled()
        shown.animateTo(0f, tween(durationMillis = 240))
        latestFinished()
    }

    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { c ->
                val p = c.positionInWindow()
                geo.rootX = p.x
                geo.rootY = p.y
                // The (dialog) window's offset on screen, read once the view is attached and laid out.
                runCatching {
                    view.getLocationOnScreen(onScreen)
                    view.getLocationInWindow(inWindow)
                    geo.windowX = (onScreen[0] - inWindow[0]).toFloat()
                    geo.windowY = (onScreen[1] - inWindow[1]).toFloat()
                }
            }
            .semantics { contentDescription = "The story's painting" }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClickLabel = "Begin the story"
            ) { tapped.value = true }
    ) {
        Spacer(
            Modifier
                .fillMaxSize()
                .drawWithCache {
                    val w = size.width
                    val h = size.height
                    val art = painting.art
                    val soft = painting.blurred
                    val aspect = if (art != null && art.height > 0) art.width.toFloat() / art.height.toFloat() else 2f / 3f
                    // v3.4.0: landscape and tablets fit the whole painting by height with a little air above and
                    // below; the blurred copy of the painting fills the sides. Never cropped.
                    val airY = if (w > h * 0.8f) min(18.dp.toPx(), h * 0.04f) else 0f
                    val fitW = min(w, (h - airY * 2f) * aspect)
                    val fitH = fitW / aspect
                    val fitL = (w - fitW) / 2f
                    val fitT = (h - fitH) / 2f
                    // The blurred copy, cover-cropped to the screen.
                    var softOff = IntOffset.Zero
                    var softSize = IntSize(1, 1)
                    if (soft != null) {
                        val sw = soft.width.toFloat()
                        val sh = soft.height.toFloat()
                        val k = max(w / sw, h / sh)
                        val cw = (w / k).coerceAtMost(sw)
                        val ch = (h / k).coerceAtMost(sh)
                        softOff = IntOffset(((sw - cw) / 2f).roundToInt(), ((sh - ch) / 2f).roundToInt())
                        softSize = IntSize(cw.roundToInt().coerceAtLeast(1), ch.roundToInt().coerceAtLeast(1))
                    }
                    val fullSize = IntSize(w.roundToInt(), h.roundToInt())
                    val vignette = Brush.radialGradient(
                        0f to Color(0x00000000),
                        0.6f to Color(0x33000000),
                        1f to Color(0xA6000000),
                        center = Offset(w / 2f, h / 2f),
                        radius = max(w, h) * 0.72f
                    )
                    val clip = Path()
                    val startRadius = 12.dp.toPx()
                    val headerRadius = headerCorner.toPx()
                    onDrawBehind { // kt_check:ignore (CacheDrawScope member)
                        val b = bg.value
                        if (b > 0.003f) {
                            if (soft != null) {
                                drawImage(
                                    image = soft,
                                    srcOffset = softOff,
                                    srcSize = softSize,
                                    dstOffset = IntOffset.Zero,
                                    dstSize = fullSize,
                                    alpha = b,
                                    filterQuality = FilterQuality.Low
                                )
                                drawRect(RevealScrim, alpha = b * 0.55f)
                            } else {
                                drawRect(RevealScrim, alpha = b * 0.94f)
                            }
                            drawRect(brush = vignette, alpha = b)
                        }
                        if (art == null) return@onDrawBehind
                        val a = shown.value
                        if (a <= 0.003f) return@onDrawBehind
                        val c = settle.value
                        val g = grow.value
                        var l = fitL
                        var t = fitT
                        var r = fitL + fitW
                        var bt = fitT + fitH
                        var radius = 0f
                        var bias = 0f
                        var zoom = 1f
                        if (geo.hasHeader && c > 0f) {
                            l = revealLerp(fitL, geo.hl, c)
                            t = revealLerp(fitT, geo.ht, c)
                            r = revealLerp(fitL + fitW, geo.hr, c)
                            bt = revealLerp(fitT + fitH, geo.hb, c)
                            radius = headerRadius * c
                            bias = -0.2f * c
                            zoom = 1f + 0.075f * c
                        } else if (origin != null && g < 1f) {
                            val ox = geo.windowX + geo.rootX
                            val oy = geo.windowY + geo.rootY
                            l = revealLerp(origin.left - ox, fitL, g)
                            t = revealLerp(origin.top - oy, fitT, g)
                            r = revealLerp(origin.right - ox, fitL + fitW, g)
                            bt = revealLerp(origin.bottom - oy, fitT + fitH, g)
                            radius = startRadius * (1f - g)
                        } else if (!grows && !calmMotion && a < 1f) {
                            // Fading in without an origin: a gentle settling zoom.
                            val s = 1f + 0.04f * (1f - a)
                            val cx = fitL + fitW / 2f
                            val cy = fitT + fitH / 2f
                            l = cx - fitW * s / 2f
                            r = cx + fitW * s / 2f
                            t = cy - fitH * s / 2f
                            bt = cy + fitH * s / 2f
                        }
                        if (radius > 0.5f) {
                            revealRoundRect(clip, l, t, r, bt, radius)
                            clipPath(clip) {
                                drawPaintingCover(art, l, t, r, bt, bias, zoom, a)
                                val fade = geo.headerFade
                                if (fade != null && c > 0f) {
                                    drawRect(
                                        brush = fade,
                                        topLeft = Offset(l, t + (bt - t) * 0.6f),
                                        size = Size(r - l, (bt - t) * 0.4f + 1f),
                                        alpha = a * c * c
                                    )
                                }
                            }
                        } else {
                            drawPaintingCover(art, l, t, r, bt, bias, zoom, a)
                        }
                    }
                }
        )
        Text(
            text = "Tap to begin",
            color = RevealHint,
            fontFamily = FontFamily.Serif,
            fontStyle = FontStyle.Italic,
            fontSize = 14.sp,
            letterSpacing = 0.6.sp,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 34.dp)
                .graphicsLayer { alpha = hint.value }
                .background(Color(0x66000000), RoundedCornerShape(14.dp))
                .padding(horizontal = 14.dp, vertical = 6.dp)
        )
    }
}

/**
 * The whole painting over a dark, softly blurred copy of itself: fades and scales in, a tap or Back closes it
 * (calmMotion: fades only). Place last in a full-size Box (the reader's root).
 */
@Composable
internal fun PaintingViewer(artKey: String, calmMotion: Boolean, onClose: () -> Unit) {
    val painting = rememberPharmPainting(artKey)
    val appear = remember { Animatable(0f) }
    val closing = remember { booleanArrayOf(false) }
    val scope = rememberCoroutineScope()
    val latestClose by rememberUpdatedState(onClose)
    LaunchedEffect(Unit) {
        appear.animateTo(1f, tween(durationMillis = if (calmMotion) 260 else 340, easing = FastOutSlowInEasing))
    }

    fun close() {
        if (closing[0]) return
        closing[0] = true
        scope.launch {
            appear.animateTo(0f, tween(durationMillis = 220, easing = FastOutSlowInEasing))
            latestClose()
        }
    }

    BackHandler { close() }
    Box(
        Modifier
            .fillMaxSize()
            .semantics { contentDescription = "The whole painting" }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClickLabel = "Close the painting"
            ) { close() }
    ) {
        Spacer(
            Modifier
                .fillMaxSize()
                .drawWithCache {
                    val w = size.width
                    val h = size.height
                    val art = painting.art
                    val soft = painting.blurred
                    val aspect = if (art != null && art.height > 0) art.width.toFloat() / art.height.toFloat() else 2f / 3f
                    // v3.4.0: landscape and tablets fit the whole painting by height with a little air above and
                    // below; the blurred copy of the painting fills the sides. Never cropped.
                    val airY = if (w > h * 0.8f) min(18.dp.toPx(), h * 0.04f) else 0f
                    val fitW = min(w, (h - airY * 2f) * aspect)
                    val fitH = fitW / aspect
                    val fitL = (w - fitW) / 2f
                    val fitT = (h - fitH) / 2f
                    var softOff = IntOffset.Zero
                    var softSize = IntSize(1, 1)
                    if (soft != null) {
                        val sw = soft.width.toFloat()
                        val sh = soft.height.toFloat()
                        val k = max(w / sw, h / sh)
                        val cw = (w / k).coerceAtMost(sw)
                        val ch = (h / k).coerceAtMost(sh)
                        softOff = IntOffset(((sw - cw) / 2f).roundToInt(), ((sh - ch) / 2f).roundToInt())
                        softSize = IntSize(cw.roundToInt().coerceAtLeast(1), ch.roundToInt().coerceAtLeast(1))
                    }
                    val fullSize = IntSize(w.roundToInt(), h.roundToInt())
                    val artSize = IntSize((art?.width ?: 1), (art?.height ?: 1))
                    val fitOff = IntOffset(fitL.roundToInt(), fitT.roundToInt())
                    val fitSize = IntSize(fitW.roundToInt().coerceAtLeast(1), fitH.roundToInt().coerceAtLeast(1))
                    val centre = Offset(w / 2f, h / 2f)
                    val vignette = Brush.radialGradient(
                        0f to Color(0x00000000),
                        0.6f to Color(0x33000000),
                        1f to Color(0xA6000000),
                        center = centre,
                        radius = max(w, h) * 0.72f
                    )
                    onDrawBehind { // kt_check:ignore (CacheDrawScope member)
                        val a = appear.value
                        if (a <= 0.003f) return@onDrawBehind
                        if (soft != null) {
                            drawImage(
                                image = soft,
                                srcOffset = softOff,
                                srcSize = softSize,
                                dstOffset = IntOffset.Zero,
                                dstSize = fullSize,
                                alpha = a,
                                filterQuality = FilterQuality.Low
                            )
                            drawRect(RevealScrim, alpha = a * 0.55f)
                        } else {
                            drawRect(RevealScrim, alpha = a * 0.94f)
                        }
                        drawRect(brush = vignette, alpha = a)
                        if (art != null) {
                            val s = if (calmMotion) 1f else 0.94f + 0.06f * a
                            withTransform({ scale(s, s, centre) }) {
                                drawImage(
                                    image = art,
                                    srcOffset = IntOffset.Zero,
                                    srcSize = artSize,
                                    dstOffset = fitOff,
                                    dstSize = fitSize,
                                    alpha = a,
                                    filterQuality = FilterQuality.Medium
                                )
                            }
                        }
                    }
                }
        )
    }
}
