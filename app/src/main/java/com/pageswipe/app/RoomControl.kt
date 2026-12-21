package com.pageswipe.app

import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.launch

// ---------------------------------------------------------------------------
// v3.0 "Room" control: ONE brass candle sconce in the top bar (replaces the pull-chain lamp + the
// desk lamp that sat side by side). It opens ONE panel with three labelled sections:
//   Light      — Day / Night / Follow time (and the little pull-chain lamp, still pullable)
//   Glass      — the brass dial, Room → Frosted → Solid paper
//   Room depth — the parallax slider
// The values are the same RoomViewState and RoomLighting as before, so the menu and Corridor stay in sync.
// ---------------------------------------------------------------------------

/** Size shared by every round top-bar button (the Room sconce and the settings button). */
val TopBarButtonSize = 42.dp

/** v3.6.4: the top bar's height and each top-bar button's touch target (the drawn circle stays [TopBarButtonSize]). */
val TopBarTouchSize = 48.dp

@Composable
fun RoomControlButton(
    palette: ThemePalette,
    calmMotion: Boolean,
    night: Boolean,
    lighting: RoomLighting,
    onSetLighting: (RoomLighting) -> Unit,
    onPullChain: () -> Unit,
    onPositioned: (Offset) -> Unit,
    modifier: Modifier = Modifier
) {
    val view = LocalRoomView.current
    var open by remember { mutableStateOf(false) }
    var closedAt by remember { mutableLongStateOf(0L) }
    // v3.1 lamp-chain trick: seven quick pulls spell ANSH in stars (RoomEggs.kt).
    var constellation by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val position = remember(density) {
        with(density) { LampPopoverPosition(gapPx = 8.dp.roundToPx(), marginPx = 10.dp.roundToPx()) }
    }
    var glow by remember { mutableFloatStateOf(if (night) 1f else 0f) }
    LaunchedEffect(night, calmMotion) {
        val target = if (night) 1f else 0f
        if (calmMotion) {
            glow = target
        } else {
            val a = Animatable(glow)
            a.animateTo(target, tween(500)) { glow = value }
        }
    }
    val lightName = if (night) "night" else "day"
    Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .size(TopBarButtonSize)
                .onGloballyPositioned { coords -> onPositioned(coords.boundsInRoot().center) }
                .clip(CircleShape)
                .background(palette.cardSurface)
                .border(1.dp, palette.accentGold.copy(alpha = 0.75f), CircleShape)
                .semantics {
                    contentDescription = "Room: light, glass and depth"
                    stateDescription = "$lightName, glass ${RoomGlass.glassName(view.glass)}"
                }
                .clickable(role = Role.Button, onClickLabel = "Open the room controls") {
                    // A tap outside closes the panel; don't let that same tap reopen it.
                    if (SystemClock.uptimeMillis() - closedAt > 300L) open = true
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(28.dp)) { drawBrassSconce(palette, glow, view.glass) }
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
                RoomPanel(
                    palette = palette,
                    calmMotion = calmMotion,
                    night = night,
                    lighting = lighting,
                    onSetLighting = onSetLighting,
                    onPullChain = onPullChain,
                    onSecretPulls = {
                        open = false
                        closedAt = SystemClock.uptimeMillis()
                        constellation = true
                    }
                )
            }
        }
        if (constellation) {
            AnshConstellationMoment(calmMotion = calmMotion, onDone = { constellation = false })
        }
    }
}

/** Pulls of the lamp chain count as "quick" when each comes within this long of the last. */
private const val QUICK_PULL_MS = 600L
private const val SECRET_PULLS = 7

@Composable
private fun RoomPanel(
    palette: ThemePalette,
    calmMotion: Boolean,
    night: Boolean,
    lighting: RoomLighting,
    onSetLighting: (RoomLighting) -> Unit,
    onPullChain: () -> Unit,
    onSecretPulls: () -> Unit
) {
    val view = LocalRoomView.current
    val androidView = LocalView.current
    val pulls = remember { longArrayOf(0L, 0L) } // [count, time of the last pull]
    val scope = rememberCoroutineScope()
    val appear = remember { Animatable(if (calmMotion) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!calmMotion) appear.animateTo(1f, tween(220))
    }
    val shape = RoundedCornerShape(20.dp)
    // Read through a derived name: dragging the dial redraws, and the panel recomposes only when the name changes.
    val glassName by remember(view) { derivedStateOf { RoomGlass.glassName(view.glass) } }
    val maxH = (LocalConfiguration.current.screenHeightDp - 96).coerceAtLeast(260).dp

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
            .width(292.dp)
            .heightIn(max = maxH)
            .shadow(14.dp, shape, clip = false)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(palette.elevatedSurface, palette.cardSurface)))
            .border(1.dp, palette.hairline(0.55f), shape)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "THE ROOM",
                fontSize = 10.sp,
                letterSpacing = 2.4.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.accentGold,
                modifier = Modifier.weight(1f),
                maxLines = 1
            )
            Text(
                "${if (night) "Night" else "Day"} · $glassName",
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                fontSize = 14.sp,
                color = palette.primaryText,
                maxLines = 1
            )
        }
        Spacer(Modifier.height(6.dp))
        BrassRule(palette)

        // --- Light ---------------------------------------------------------------------------
        PanelSectionTitle("Light", palette)
        Row(verticalAlignment = Alignment.CenterVertically) {
            // The pull-chain lamp hangs from a little brass rail; pull it (or tap) to switch day / night.
            Box(
                // v3.6.4: 48dp wide (was 40) so the 30dp lamp has a full 48dp touch target inside the clip.
                modifier = Modifier
                    .size(width = 48.dp, height = 62.dp)
                    .clipToBounds(),
                contentAlignment = Alignment.BottomCenter
            ) {
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .width(26.dp)
                        .height(2.dp)
                        .clip(CircleShape)
                        .background(palette.accentGold.copy(alpha = 0.7f))
                )
                PullChainLamp(
                    night = night,
                    calmMotion = calmMotion,
                    onPull = { _ ->
                        val now = SystemClock.uptimeMillis()
                        pulls[0] = if (now - pulls[1] <= QUICK_PULL_MS) pulls[0] + 1L else 1L
                        pulls[1] = now
                        if (pulls[0] >= SECRET_PULLS) {
                            // The seventh pull leaves the light as it was and darkens the room for the stars.
                            pulls[0] = 0L
                            onSecretPulls()
                        } else {
                            onPullChain()
                        }
                    },
                    modifier = Modifier.padding(bottom = 2.dp)
                )
            }
            Spacer(Modifier.width(2.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    LightChoice("Day", lighting == RoomLighting.DAY, palette, Modifier.weight(1f)) {
                        androidView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        onSetLighting(RoomLighting.DAY)
                    }
                    LightChoice("Night", lighting == RoomLighting.NIGHT, palette, Modifier.weight(1f)) {
                        androidView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        onSetLighting(RoomLighting.NIGHT)
                    }
                }
                LightChoice("Follow time of day", lighting == RoomLighting.AUTO, palette, Modifier.fillMaxWidth()) {
                    androidView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    onSetLighting(RoomLighting.AUTO)
                }
            }
        }
        Text(
            if (lighting == RoomLighting.AUTO) "Lamps come on at 7 pm and go out at 6 am." else "Pull the chain to switch by hand.",
            fontSize = 10.sp,
            lineHeight = 13.sp,
            color = palette.secondaryText,
            modifier = Modifier.padding(top = 6.dp)
        )

        Spacer(Modifier.height(10.dp))
        BrassRule(palette)

        // --- Glass ---------------------------------------------------------------------------
        Row(verticalAlignment = Alignment.CenterVertically) {
            PanelSectionTitle("Glass", palette, modifier = Modifier.weight(1f))
            Text(
                glassName,
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                fontSize = 13.sp,
                color = palette.primaryText,
                maxLines = 1,
                modifier = Modifier.padding(top = 10.dp)
            )
        }
        GlassDial(
            palette = palette,
            modifier = Modifier
                .fillMaxWidth()
                .height(100.dp)
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlassStop("Room", glassName == "Room", palette) { glideTo(0f) }
            GlassStop("Frosted", glassName == "Frosted", palette) { glideTo(RoomGlass.DEFAULT_GLASS) }
            GlassStop("Solid paper", glassName == "Solid paper", palette) { glideTo(1f) }
        }
        Text(
            "How much the painting shows through behind the pages.",
            fontSize = 10.sp,
            lineHeight = 13.sp,
            color = palette.secondaryText
        )

        Spacer(Modifier.height(10.dp))
        BrassRule(palette)

        // --- Room depth ----------------------------------------------------------------------
        PanelSectionTitle("Room depth", palette)
        RoomFeelSlider(
            label = "Tilt and scroll",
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
private fun PanelSectionTitle(text: String, palette: ThemePalette, modifier: Modifier = Modifier) {
    Text(
        text,
        fontFamily = FontFamily.Serif,
        fontSize = 15.sp,
        fontWeight = FontWeight.Medium,
        color = palette.primaryText,
        maxLines = 1,
        modifier = modifier.padding(top = 10.dp, bottom = 6.dp)
    )
}

@Composable
private fun BrassRule(palette: ThemePalette) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .weight(1f)
                .height(1.dp)
                .background(palette.hairline(0.3f))
        )
        Box(
            Modifier
                .padding(horizontal = 6.dp)
                .size(4.dp)
                .graphicsLayer { rotationZ = 45f }
                .background(palette.accentGold.copy(alpha = 0.7f))
        )
        Box(
            Modifier
                .weight(1f)
                .height(1.dp)
                .background(palette.hairline(0.3f))
        )
    }
}

@Composable
private fun LightChoice(
    label: String,
    selected: Boolean,
    palette: ThemePalette,
    modifier: Modifier = Modifier,
    onPick: () -> Unit
) {
    val shape = RoundedCornerShape(50)
    Box(
        // v3.6.4: 40dp (was 32) inside a 48dp touch target.
        modifier = modifier
            .minimumInteractiveComponentSize()
            .height(40.dp)
            .clip(shape)
            .background(if (selected) palette.accentGold.copy(alpha = if (palette.isDarkTheme) 0.22f else 0.15f) else Color.Transparent)
            .border(1.dp, if (selected) palette.accentGold else palette.hairline(0.4f), shape)
            .clickable(role = Role.RadioButton, onClickLabel = "Light: $label", onClick = onPick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) palette.accentGold else palette.primaryText.copy(alpha = 0.88f),
            maxLines = 1,
            textAlign = TextAlign.Center
        )
    }
}

/**
 * A brass wall sconce with one candle, drawn on a 28-unit grid. The flame's warm halo grows with
 * [glow] (night); a slip of frosted glass behind the candle follows the reading glass [g].
 */
private fun DrawScope.drawBrassSconce(p: ThemePalette, glow: Float, g: Float) {
    val u = size.width / 28f
    val cx = size.width / 2f
    val brassLight = Color(0xFFF3D98E)
    val brassMid = Color(0xFFC9A04E)
    val brassDark = Color(0xFF7E5E22)
    val flameY = 7.4f * u
    // Warm halo at night.
    if (glow > 0.01f) {
        drawCircle(
            brush = Brush.radialGradient(
                listOf(Color(0xFFFFD27A).copy(alpha = 0.55f * glow), Color(0xFFFFB04A).copy(alpha = 0.16f * glow), Color.Transparent),
                center = Offset(cx, flameY),
                radius = 12f * u
            ),
            radius = 12f * u,
            center = Offset(cx, flameY)
        )
    }
    // Back plate: an arched brass escutcheon with a frosted-glass slip that follows the reading glass.
    val plate = Path().apply {
        moveTo(cx - 4.2f * u, 25.5f * u)
        lineTo(cx - 4.2f * u, 9.5f * u)
        cubicTo(cx - 4.2f * u, 5.2f * u, cx + 4.2f * u, 5.2f * u, cx + 4.2f * u, 9.5f * u)
        lineTo(cx + 4.2f * u, 25.5f * u)
        close()
    }
    drawPath(plate, brush = Brush.horizontalGradient(listOf(brassDark, brassMid, brassLight, brassMid, brassDark), startX = cx - 4.2f * u, endX = cx + 4.2f * u))
    drawPath(plate, brassDark.copy(alpha = 0.7f), style = Stroke(width = 0.6f * u))
    drawRoundRect(
        lerp(Color(0xFFFFF6E0), p.pageSurface, 0.4f).copy(alpha = 0.25f + 0.6f * g.coerceIn(0f, 1f)),
        topLeft = Offset(cx - 2.4f * u, 9.2f * u),
        size = Size(4.8f * u, 9.0f * u),
        cornerRadius = CornerRadius(2.4f * u, 2.4f * u)
    )
    // The arm and drip pan.
    drawLine(brassDark, Offset(cx, 24.2f * u), Offset(cx, 21.6f * u), strokeWidth = 1.4f * u, cap = StrokeCap.Round)
    drawOval(
        brush = Brush.verticalGradient(listOf(brassLight, brassDark), startY = 19.6f * u, endY = 23.0f * u),
        topLeft = Offset(cx - 7.6f * u, 19.6f * u),
        size = Size(15.2f * u, 3.4f * u)
    )
    drawOval(brassDark, topLeft = Offset(cx - 7.6f * u, 19.6f * u), size = Size(15.2f * u, 3.4f * u), style = Stroke(width = 0.6f * u))
    // Finger ring.
    drawCircle(brassMid, radius = 2.0f * u, center = Offset(cx + 9.4f * u, 21.4f * u), style = Stroke(width = 1.1f * u))
    // Candle.
    drawRoundRect(
        brush = Brush.horizontalGradient(listOf(Color(0xFFE9DFC8), Color(0xFFFFFAEE), Color(0xFFE2D6BA)), startX = cx - 2.6f * u, endX = cx + 2.6f * u),
        topLeft = Offset(cx - 2.6f * u, 11.2f * u),
        size = Size(5.2f * u, 9.4f * u),
        cornerRadius = CornerRadius(0.8f * u, 0.8f * u)
    )
    drawRoundRect(
        Color(0xFFFFFAEE),
        topLeft = Offset(cx + 0.6f * u, 11.0f * u),
        size = Size(1.3f * u, 3.4f * u),
        cornerRadius = CornerRadius(0.65f * u, 0.65f * u)
    )
    // Wick and flame (brighter at night).
    drawLine(Color(0xFF3B2A18), Offset(cx, 11.2f * u), Offset(cx, 9.6f * u), strokeWidth = 0.7f * u, cap = StrokeCap.Round)
    val flame = Path().apply {
        moveTo(cx, 3.0f * u)
        cubicTo(cx + 1.2f * u, 5.4f * u, cx + 2.4f * u, 7.0f * u, cx + 2.0f * u, 8.6f * u)
        cubicTo(cx + 1.6f * u, 10.2f * u, cx - 1.6f * u, 10.2f * u, cx - 2.0f * u, 8.6f * u)
        cubicTo(cx - 2.4f * u, 7.0f * u, cx - 1.2f * u, 5.4f * u, cx, 3.0f * u)
        close()
    }
    val flameAlpha = 0.72f + 0.28f * glow
    drawPath(flame, Color(0xFFFFB648).copy(alpha = flameAlpha))
    drawOval(
        Color(0xFFFFF3CC).copy(alpha = flameAlpha),
        topLeft = Offset(cx - 0.9f * u, 6.4f * u),
        size = Size(1.8f * u, 3.0f * u)
    )
}
