package com.pageswipe.app

import android.os.Build
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

// ---------------------------------------------------------------------------
// v2.8.2 reading glass and room depth for the painted rooms.
//  - RoomViewState: ONE live value each for "glass" (0 = see the room, ~0.55 = frosted, 1 = solid
//    paper) and "depth" (tilt and scroll parallax, 0 = Off, 0.35 = Subtle, 1 = Strong). Both are
//    Float states read only inside draw / graphicsLayer lambdas, so dragging a control redraws but
//    never recomposes the screen. MainActivity saves them to ReaderExtras a moment after they settle.
//  - Glass mapping: cards 80% → 92% → 98% opaque; the backdrop painting is blurred (Android 12+,
//    on the backdrop layer only) or, before Android 12, covered by a stronger tinted veil; at the top
//    end the backdrop is also dimmed. Text and cards are never blurred.
//  - Controls: the brass desk lamp in the top bar (GlassLampButton → a dial popover), "Room depth"
//    and "Glass" sliders in the menu, and a Glass slider with a live miniature on each Corridor door.
// ---------------------------------------------------------------------------

@Stable
class RoomViewState(glass: Float, depth: Float) {
    private val glassState = mutableFloatStateOf(glass.coerceIn(0f, 1f))
    private val depthState = mutableFloatStateOf(depth.coerceIn(0f, 1f))

    var glass: Float
        get() = glassState.floatValue
        set(v) {
            glassState.floatValue = v.coerceIn(0f, 1f)
        }

    var depth: Float
        get() = depthState.floatValue
        set(v) {
            depthState.floatValue = v.coerceIn(0f, 1f)
        }

    /** The values last written to (or restored from) the saved settings. */
    var savedGlass: Float = glass.coerceIn(0f, 1f)
    var savedDepth: Float = depth.coerceIn(0f, 1f)
}

val LocalRoomView = staticCompositionLocalOf { RoomViewState(RoomGlass.DEFAULT_GLASS, RoomGlass.DEFAULT_DEPTH) }

object RoomGlass {
    const val DEFAULT_GLASS = 0.55f
    const val DEFAULT_DEPTH = 0.35f

    /** Real backdrop blur needs RenderEffect (Android 12, API 31). */
    val blurSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    /** Piecewise-linear through (0, [a]), (DEFAULT_GLASS, [mid]), (1, [b]). */
    private fun seg(g: Float, a: Float, mid: Float, b: Float): Float {
        val x = g.coerceIn(0f, 1f)
        return if (x <= DEFAULT_GLASS) {
            a + (mid - a) * (x / DEFAULT_GLASS)
        } else {
            mid + (b - mid) * ((x - DEFAULT_GLASS) / (1f - DEFAULT_GLASS))
        }
    }

    /** Opacity of cards and outline buttons in the rooms. */
    fun cardAlpha(g: Float): Float = seg(g, 0.80f, if (blurSupported) 0.92f else 0.94f, 0.98f)

    /** Opacity of the small unselected pills in the rooms. */
    fun chipAlpha(g: Float): Float = seg(g, 0.50f, 0.74f, 0.92f)

    /** An even paper veil over the whole reading page (the top and bottom bars get more on top). */
    fun veilAlpha(g: Float, dark: Boolean): Float = if (blurSupported) {
        seg(g, if (dark) 0.16f else 0.20f, if (dark) 0.28f else 0.34f, if (dark) 0.60f else 0.66f)
    } else {
        seg(g, if (dark) 0.16f else 0.20f, if (dark) 0.46f else 0.52f, if (dark) 0.68f else 0.74f)
    }

    /** Backdrop blur radius in dp (0 below Android 12). */
    fun blurDp(g: Float): Float {
        if (!blurSupported) return 0f
        val x = g.coerceIn(0f, 1f)
        if (x <= 0.12f) return 0f
        return if (x <= DEFAULT_GLASS) {
            16f * ((x - 0.12f) / (DEFAULT_GLASS - 0.12f))
        } else {
            16f + 6f * ((x - DEFAULT_GLASS) / (1f - DEFAULT_GLASS))
        }
    }

    /** Extra shade over the backdrop towards "solid paper". */
    fun backdropDim(g: Float): Float = ((g - 0.7f) / 0.3f).coerceIn(0f, 1f) * 0.30f

    /** The room's moving life and near layer quieten as the glass frosts over. */
    fun lifeAlpha(g: Float): Float = 1f - 0.4f * ((g - 0.15f) / 0.6f).coerceIn(0f, 1f)

    fun glassName(g: Float): String = when {
        g < 0.18f -> "Room"
        g < 0.42f -> "Light frost"
        g < 0.70f -> "Frosted"
        g < 0.88f -> "Paper"
        else -> "Solid paper"
    }

    fun depthName(d: Float): String = when {
        d < 0.02f -> "Off"
        d < 0.55f -> "Subtle"
        d < 0.85f -> "Deep"
        else -> "Strong"
    }

    /** The bottom of the depth slider snaps to a true Off (the motion sensor is then switched off). */
    fun snapDepth(d: Float): Float = if (d < 0.05f) 0f else d.coerceIn(0f, 1f)

    /** A soft detent at the frosted default. */
    fun snapGlass(g: Float): Float = if (abs(g - DEFAULT_GLASS) < 0.02f) DEFAULT_GLASS else g.coerceIn(0f, 1f)
}

/** Card / button fill whose opacity follows the reading glass (read while drawing only). */
fun Modifier.roomGlassFill(color: Color, view: RoomViewState): Modifier = this.drawBehind {
    drawRect(color.copy(alpha = color.alpha * RoomGlass.cardAlpha(view.glass)))
}

/** Pill fill whose opacity follows the reading glass. */
fun Modifier.roomGlassChipFill(color: Color, view: RoomViewState): Modifier = this.drawBehind {
    drawRect(color.copy(alpha = color.alpha * RoomGlass.chipAlpha(view.glass)))
}

// ---------------------------------------------------------------------------
// The brass desk lamp (top bar) and its popover
// ---------------------------------------------------------------------------

/**
 * A small brass desk-lamp button. Tap it for the reading-glass dial ("Room" → "Frosted" → "Solid
 * paper") and the room-depth slider; the room behind changes live while dragging.
 */
@Composable
fun GlassLampButton(palette: ThemePalette, calmMotion: Boolean, modifier: Modifier = Modifier) {
    val view = LocalRoomView.current
    var open by remember { mutableStateOf(false) }
    var closedAt by remember { mutableLongStateOf(0L) }
    val name = RoomGlass.glassName(view.glass)
    val density = LocalDensity.current
    val position = remember(density) {
        with(density) { LampPopoverPosition(gapPx = 8.dp.roundToPx(), marginPx = 10.dp.roundToPx()) }
    }
    Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .size(36.dp)
                .clip(CircleShape)
                .background(palette.cardSurface)
                .border(1.dp, palette.accentGold.copy(alpha = 0.75f), CircleShape)
                .semantics { contentDescription = "Reading lamp: glass $name" }
                .clickable(role = Role.Button, onClickLabel = "Adjust the reading glass and room depth") {
                    // A tap outside closes the popover; don't let that same tap reopen it.
                    if (SystemClock.uptimeMillis() - closedAt > 300L) open = true
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(26.dp)) { drawDeskLamp(palette, view.glass, open) }
        }
        if (open) {
            Popup(
                popupPositionProvider = position,
                onDismissRequest = {
                    open = false
                    closedAt = SystemClock.uptimeMillis()
                },
                properties = PopupProperties(focusable = true)
            ) {
                LampPopover(palette = palette, calmMotion = calmMotion)
            }
        }
    }
}

/** Below the lamp, centred on it and kept inside the window (above it if there is no room below). */
internal class LampPopoverPosition(private val gapPx: Int, private val marginPx: Int) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize
    ): IntOffset {
        val centre = anchorBounds.left + anchorBounds.width / 2
        val maxX = (windowSize.width - popupContentSize.width - marginPx).coerceAtLeast(marginPx)
        val x = (centre - popupContentSize.width / 2).coerceIn(marginPx, maxX)
        val below = anchorBounds.bottom + gapPx
        val y = if (below + popupContentSize.height > windowSize.height - marginPx) {
            (anchorBounds.top - gapPx - popupContentSize.height).coerceAtLeast(marginPx)
        } else {
            below
        }
        return IntOffset(x, y)
    }
}

@Composable
private fun LampPopover(palette: ThemePalette, calmMotion: Boolean) {
    val view = LocalRoomView.current
    val androidView = LocalView.current
    val scope = rememberCoroutineScope()
    val appear = remember { Animatable(if (calmMotion) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!calmMotion) appear.animateTo(1f, tween(200))
    }
    val shape = RoundedCornerShape(18.dp)
    val name by remember(view) { derivedStateOf { RoomGlass.glassName(view.glass) } }

    fun glideTo(target: Float) {
        androidView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        if (calmMotion) {
            view.glass = target
        } else {
            scope.launch {
                animate(initialValue = view.glass, targetValue = target, animationSpec = tween(380)) { v, _ -> view.glass = v }
            }
        }
    }

    Column(
        modifier = Modifier
            .graphicsLayer {
                val a = appear.value
                alpha = a
                scaleX = 0.94f + 0.06f * a
                scaleY = 0.94f + 0.06f * a
                transformOrigin = TransformOrigin(0.5f, 0f)
            }
            .width(268.dp)
            .shadow(14.dp, shape, clip = false)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(palette.elevatedSurface, palette.cardSurface)))
            .border(1.dp, palette.hairline(0.55f), shape)
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "READING GLASS",
                fontSize = 10.sp,
                letterSpacing = 2.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.accentGold,
                modifier = Modifier.weight(1f),
                maxLines = 1
            )
            Text(
                name,
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                fontSize = 15.sp,
                color = palette.primaryText,
                maxLines = 1
            )
        }
        Spacer(Modifier.height(4.dp))
        GlassDial(
            palette = palette,
            modifier = Modifier
                .fillMaxWidth()
                .height(104.dp)
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlassStop("Room", name == "Room", palette) { glideTo(0f) }
            GlassStop("Frosted", name == "Frosted", palette) { glideTo(RoomGlass.DEFAULT_GLASS) }
            GlassStop("Solid paper", name == "Solid paper", palette) { glideTo(1f) }
        }
        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(palette.hairline(0.25f))
        )
        Spacer(Modifier.height(8.dp))
        RoomFeelSlider(
            label = "Room depth",
            valueName = RoomGlass.depthName(view.depth),
            value = view.depth,
            onChange = { view.depth = RoomGlass.snapDepth(it) },
            palette = palette
        )
        Text(
            "How far the painting moves as you tilt and scroll. Off keeps it still.",
            fontSize = 10.sp,
            lineHeight = 13.sp,
            color = palette.secondaryText
        )
    }
}

@Composable
internal fun GlassStop(label: String, selected: Boolean, palette: ThemePalette, onPick: () -> Unit) {
    Text(
        label,
        fontSize = 11.sp,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        color = if (selected) palette.accentGold else palette.secondaryText,
        maxLines = 1,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(50))
            .clickable(role = Role.Button, onClickLabel = "Set the reading glass to $label", onClick = onPick)
            .padding(horizontal = 8.dp, vertical = 8.dp)
    )
}

/** Shared dial geometry for drawing and touch: a half-circle over a hub near the bottom. */
private class DialGeo(w: Float, h: Float, dp: Float) {
    val cx = w / 2f
    val cy = h - 12f * dp
    val r = min(w * 0.40f, h - 24f * dp).coerceAtLeast(10f * dp)
}

/**
 * The brass dial: a half-circle gauge with a needle; inside it a tiny bookcase behind glass that
 * frosts over exactly as the room does. Drag or tap anywhere on it; TalkBack can set it directly.
 */
@Composable
internal fun GlassDial(palette: ThemePalette, modifier: Modifier = Modifier) {
    val view = LocalRoomView.current
    val androidView = LocalView.current
    val g = view.glass
    val name = RoomGlass.glassName(g)
    val dpPx = LocalDensity.current.density

    fun setFrom(pos: Offset, w: Float, h: Float) {
        val geo = DialGeo(w, h, dpPx)
        val dx = pos.x - geo.cx
        val dy = pos.y - geo.cy
        val next = if (dy >= 0f) {
            if (dx < 0f) 0f else 1f
        } else {
            ((atan2(dy, dx) + PI.toFloat()) / PI.toFloat()).coerceIn(0f, 1f)
        }
        val snapped = RoomGlass.snapGlass(next)
        if (RoomGlass.glassName(snapped) != RoomGlass.glassName(view.glass)) {
            androidView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
        view.glass = snapped
    }

    Box(
        modifier = modifier
            .semantics {
                contentDescription = "Reading glass dial, from Room to Solid paper"
                stateDescription = name
                progressBarRangeInfo = ProgressBarRangeInfo(g, 0f..1f, steps = 0)
                setProgress { target ->
                    view.glass = target.coerceIn(0f, 1f)
                    true
                }
            }
            .pointerInput(Unit) {
                detectTapGestures { offset -> setFrom(offset, size.width.toFloat(), size.height.toFloat()) }
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { offset -> setFrom(offset, size.width.toFloat(), size.height.toFloat()) }
                ) { change, _ ->
                    change.consume()
                    setFrom(change.position, size.width.toFloat(), size.height.toFloat())
                }
            }
    ) {
        // The little bookcase, blurred like the backdrop (Android 12+).
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        val r = RoomGlass.blurDp(view.glass) * 0.22f * density
                        renderEffect = if (r >= 0.5f) BlurEffect(r, r, TileMode.Decal) else null
                    }
                }
        ) { drawDialBookcase(palette) }
        Canvas(modifier = Modifier.fillMaxSize()) { drawDialFace(palette, view.glass) }
    }
}

private fun DrawScope.dialWindow(geo: DialGeo): Path = Path().apply {
    val inner = geo.r - 11f * density
    moveTo(geo.cx - inner, geo.cy)
    arcTo(
        rect = Rect(geo.cx - inner, geo.cy - inner, geo.cx + inner, geo.cy + inner),
        startAngleDegrees = 180f,
        sweepAngleDegrees = 180f,
        forceMoveTo = false
    )
    close()
}

private fun DrawScope.drawDialBookcase(p: ThemePalette) {
    val geo = DialGeo(size.width, size.height, density)
    val window = dialWindow(geo)
    val inner = geo.r - 11f * density
    val spines = listOf(p.accentGold, p.negativeCrimson, p.positiveGreen, p.storyAccent, p.accentHighlight, p.bookCoverFrame)
    clipPath(window) {
        drawRect(lerp(p.outerBackdrop, Color.Black, 0.25f), topLeft = Offset(geo.cx - inner, geo.cy - inner), size = Size(inner * 2f, inner))
        // Two shelves of spines and a warm window of light.
        drawCircle(Color(0xFFFFD58A).copy(alpha = 0.55f), radius = inner * 0.22f, center = Offset(geo.cx + inner * 0.38f, geo.cy - inner * 0.66f))
        val spineW = inner * 0.12f
        for (row in 0 until 2) {
            val base = geo.cy - row * inner * 0.42f
            var x = geo.cx - inner
            var k = row * 2
            while (x < geo.cx + inner) {
                val hgt = inner * (0.30f + 0.08f * ((k * 7) % 3))
                drawRect(spines[k % spines.size].copy(alpha = 0.95f), topLeft = Offset(x, base - hgt), size = Size(spineW * 0.86f, hgt))
                x += spineW
                k++
            }
            drawRect(lerp(p.accentGold, Color.Black, 0.45f), topLeft = Offset(geo.cx - inner, base - 1.2f * density), size = Size(inner * 2f, 1.6f * density))
        }
    }
}

private fun DrawScope.drawDialFace(p: ThemePalette, g: Float) {
    val d = density
    val geo = DialGeo(size.width, size.height, d)
    val window = dialWindow(geo)
    val inner = geo.r - 11f * d
    // The glass itself: veil and dim follow the same mapping as the room, plus two lines of "text".
    clipPath(window) {
        drawRect(p.pageSurface.copy(alpha = RoomGlass.veilAlpha(g, p.isDarkTheme) * 0.9f + 0.05f))
        val cardTop = geo.cy - inner * 0.62f
        drawRoundRect(
            p.cardSurface.copy(alpha = RoomGlass.cardAlpha(g)),
            topLeft = Offset(geo.cx - inner * 0.52f, cardTop),
            size = Size(inner * 1.04f, inner * 0.50f),
            cornerRadius = CornerRadius(4f * d, 4f * d)
        )
        for (i in 0 until 3) {
            val y = cardTop + inner * (0.13f + 0.13f * i)
            val len = inner * (if (i == 2) 0.55f else 0.82f)
            drawLine(p.primaryText.copy(alpha = 0.78f), Offset(geo.cx - inner * 0.42f, y), Offset(geo.cx - inner * 0.42f + len, y), strokeWidth = 1.6f * d, cap = StrokeCap.Round)
        }
    }
    // Brass bezel, engraved ticks and the gold sweep up to the needle.
    val ring = geo.r - 5.5f * d
    val arcTopLeft = Offset(geo.cx - ring, geo.cy - ring)
    val arcSize = Size(ring * 2f, ring * 2f)
    drawArc(p.hairline(0.30f), startAngle = 180f, sweepAngle = 180f, useCenter = false, topLeft = arcTopLeft, size = arcSize, style = Stroke(width = 7f * d, cap = StrokeCap.Round))
    drawArc(
        Brush.linearGradient(listOf(p.goldButtonStart, p.goldButtonEnd), start = Offset(geo.cx - ring, geo.cy), end = Offset(geo.cx + ring, geo.cy)),
        startAngle = 180f,
        sweepAngle = 180f * g.coerceIn(0f, 1f),
        useCenter = false,
        topLeft = arcTopLeft,
        size = arcSize,
        style = Stroke(width = 7f * d, cap = StrokeCap.Round)
    )
    for (i in 0..12) {
        val u = i / 12f
        val major = i == 0 || i == 12 || abs(u - RoomGlass.DEFAULT_GLASS) < 0.045f
        val a = PI.toFloat() * (1f + u)
        val r1 = geo.r + 1.5f * d
        val r2 = geo.r + (if (major) 6f else 3.5f) * d
        drawLine(
            p.accentGold.copy(alpha = if (major) 0.85f else 0.45f),
            Offset(geo.cx + cos(a) * r1, geo.cy + sin(a) * r1),
            Offset(geo.cx + cos(a) * r2, geo.cy + sin(a) * r2),
            strokeWidth = (if (major) 1.4f else 0.9f) * d
        )
    }
    // Needle, knob and hub.
    val ang = PI.toFloat() * (1f + g.coerceIn(0f, 1f))
    val tip = Offset(geo.cx + cos(ang) * ring, geo.cy + sin(ang) * ring)
    val darkBrass = lerp(p.accentGold, Color.Black, 0.45f)
    drawLine(darkBrass, Offset(geo.cx, geo.cy), tip, strokeWidth = 2.2f * d, cap = StrokeCap.Round)
    drawLine(p.goldButtonStart, Offset(geo.cx, geo.cy), tip, strokeWidth = 1.1f * d, cap = StrokeCap.Round)
    drawCircle(darkBrass, radius = 8.5f * d, center = tip)
    drawCircle(
        Brush.radialGradient(listOf(p.goldButtonStart, p.goldButtonEnd), center = tip - Offset(2f * d, 2f * d), radius = 9f * d),
        radius = 7.5f * d,
        center = tip
    )
    drawCircle(darkBrass, radius = 6f * d, center = Offset(geo.cx, geo.cy))
    drawCircle(p.goldButtonStart, radius = 4.2f * d, center = Offset(geo.cx, geo.cy))
}

/** A banker's desk lamp in brass; the pool of light under it is as frosted as the reading glass. */
private fun DrawScope.drawDeskLamp(p: ThemePalette, g: Float, lit: Boolean) {
    val d = size.width / 26f
    val cx = size.width / 2f
    val brassDark = lerp(p.accentGold, Color.Black, 0.40f)
    val brass = Brush.verticalGradient(listOf(p.goldButtonStart, p.goldButtonEnd))
    // Light falling on the desk; it turns from clear to paper as the glass frosts.
    val pool = Path().apply {
        moveTo(cx - 8.5f * d, 11f * d)
        lineTo(cx + 8.5f * d, 11f * d)
        lineTo(cx + 11.5f * d, 21.5f * d)
        lineTo(cx - 11.5f * d, 21.5f * d)
        close()
    }
    drawPath(
        pool,
        Brush.verticalGradient(
            listOf(Color(0xFFFFE0A0).copy(alpha = if (lit) 0.55f else 0.38f), Color(0xFFFFE0A0).copy(alpha = 0.04f)),
            startY = 11f * d,
            endY = 21.5f * d
        )
    )
    drawRoundRect(
        p.pageSurface.copy(alpha = 0.25f + 0.70f * g.coerceIn(0f, 1f)),
        topLeft = Offset(cx - 6.5f * d, 16f * d),
        size = Size(13f * d, 4.2f * d),
        cornerRadius = CornerRadius(0.8f * d, 0.8f * d)
    )
    // Stem and base.
    drawLine(brassDark, Offset(cx, 10.5f * d), Offset(cx, 21.5f * d), strokeWidth = 1.7f * d)
    drawOval(brass, topLeft = Offset(cx - 6.5f * d, 20.5f * d), size = Size(13f * d, 3.6f * d))
    drawOval(brassDark, topLeft = Offset(cx - 6.5f * d, 20.5f * d), size = Size(13f * d, 3.6f * d), style = Stroke(width = 0.7f * d))
    // The long, half-round shade.
    val shade = Path().apply {
        moveTo(cx - 10.5f * d, 11f * d)
        cubicTo(cx - 10f * d, 4.2f * d, cx + 10f * d, 4.2f * d, cx + 10.5f * d, 11f * d)
        close()
    }
    drawPath(shade, brass)
    drawPath(shade, brassDark, style = Stroke(width = 0.8f * d))
    drawLine(p.goldButtonStart.copy(alpha = 0.9f), Offset(cx - 6f * d, 6.8f * d), Offset(cx + 2f * d, 6.1f * d), strokeWidth = 0.7f * d, cap = StrokeCap.Round)
    // Pull-switch bead.
    drawLine(brassDark, Offset(cx + 6f * d, 11f * d), Offset(cx + 6f * d, 14f * d), strokeWidth = 0.6f * d)
    drawCircle(p.goldButtonEnd, radius = 0.9f * d, center = Offset(cx + 6f * d, 14.4f * d))
}

// ---------------------------------------------------------------------------
// Menu sliders and the Corridor control
// ---------------------------------------------------------------------------

@Composable
internal fun RoomFeelSlider(
    label: String,
    valueName: String,
    value: Float,
    onChange: (Float) -> Unit,
    palette: ThemePalette,
    textColor: Color = palette.primaryText,
    accent: Color = palette.accentGold,
    track: Color = palette.accentGold.copy(alpha = 0.22f)
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, fontSize = 13.sp, color = textColor, modifier = Modifier.weight(1f), maxLines = 1)
            Text(valueName, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = accent, maxLines = 1)
        }
        Slider(
            value = value,
            onValueChange = onChange,
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = label },
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = track
            )
        )
    }
}

/** "Room depth" and "Glass" for the settings menu, under the room settings. */
@Composable
fun RoomFeelMenuSliders(palette: ThemePalette) {
    val view = LocalRoomView.current
    Column(
        modifier = Modifier
            .width(236.dp)
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 4.dp)
    ) {
        RoomFeelSlider(
            label = "Room depth",
            valueName = RoomGlass.depthName(view.depth),
            value = view.depth,
            onChange = { view.depth = RoomGlass.snapDepth(it) },
            palette = palette
        )
        RoomFeelSlider(
            label = "Glass",
            valueName = RoomGlass.glassName(view.glass),
            value = view.glass,
            onChange = { view.glass = RoomGlass.snapGlass(it) },
            palette = palette
        )
    }
}

/**
 * The Glass slider on a Corridor door, with a live miniature of that room behind the glass.
 * One value for every room, so all the doors (and the lamp) stay in step.
 */
@Composable
fun CorridorGlassControl(
    theme: AppVisualTheme,
    night: Boolean,
    ink: Color,
    gold: Color,
    modifier: Modifier = Modifier
) {
    val res = roomBackdropRes(theme, night) ?: return
    val view = LocalRoomView.current
    val context = LocalContext.current
    val palette = remember(theme, night) { paletteForTheme(theme, night) }
    val request = remember(res) { ImageRequest.Builder(context).data(res).crossfade(true).build() }
    Row(
        modifier = modifier
            .widthIn(max = 300.dp)
            .fillMaxWidth()
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val miniShape = RoundedCornerShape(7.dp)
        Box(
            modifier = Modifier
                .size(width = 42.dp, height = 56.dp)
                .clip(miniShape)
                .border(1.dp, gold.copy(alpha = 0.7f), miniShape)
        ) {
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            val r = RoomGlass.blurDp(view.glass) * 0.25f * density
                            renderEffect = if (r >= 0.5f) BlurEffect(r, r, TileMode.Clamp) else null
                        }
                    }
            )
            Canvas(modifier = Modifier.fillMaxSize()) { drawMiniPage(palette, view.glass) }
        }
        Spacer(Modifier.width(10.dp))
        RoomFeelSlider(
            label = "Glass",
            valueName = RoomGlass.glassName(view.glass),
            value = view.glass,
            onChange = { view.glass = RoomGlass.snapGlass(it) },
            palette = palette,
            textColor = ink,
            accent = gold,
            track = ink.copy(alpha = 0.22f)
        )
    }
}

/** The reading page in miniature over the painting: veil, dim, one card with lines of text. */
private fun DrawScope.drawMiniPage(p: ThemePalette, g: Float) {
    val d = density
    val dim = RoomGlass.backdropDim(g)
    if (dim > 0.003f) drawRect(Color.Black.copy(alpha = dim))
    drawRect(p.pageSurface.copy(alpha = RoomGlass.veilAlpha(g, p.isDarkTheme)))
    val pad = 5f * d
    val top = size.height * 0.30f
    drawRoundRect(
        p.cardSurface.copy(alpha = RoomGlass.cardAlpha(g)),
        topLeft = Offset(pad, top),
        size = Size(size.width - 2f * pad, size.height * 0.42f),
        cornerRadius = CornerRadius(3f * d, 3f * d)
    )
    for (i in 0 until 4) {
        val y = top + (4.5f + 4.2f * i) * d
        val end = if (i == 3) size.width * 0.55f else size.width - 2f * pad - 2f * d
        drawLine(p.primaryText.copy(alpha = 0.8f), Offset(pad + 3f * d, y), Offset(end, y), strokeWidth = 1.2f * d, cap = StrokeCap.Round)
    }
}
