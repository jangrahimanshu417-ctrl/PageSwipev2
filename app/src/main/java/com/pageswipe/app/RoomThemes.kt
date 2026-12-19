package com.pageswipe.app

import android.content.Context
import android.provider.Settings
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.time.LocalTime
import kotlin.math.max

// ---------------------------------------------------------------------------
// v2.6 painted rooms: day / night lighting state, backdrop resources, calm motion,
// the pull-chain brass lamp and the light wash that carries the room from day to night.
// ---------------------------------------------------------------------------

/** How a painted room is lit. Persisted by name in [ReaderExtras.roomLighting]. */
enum class RoomLighting(val label: String) {
    AUTO("Follow time of day"),
    DAY("Day"),
    NIGHT("Night");

    fun isNight(clockNight: Boolean): Boolean = when (this) {
        AUTO -> clockNight
        DAY -> false
        NIGHT -> true
    }

    companion object {
        fun fromName(name: String?): RoomLighting = entries.firstOrNull { it.name == name } ?: AUTO
    }
}

object RoomClock {
    /** Night between 19:00 and 06:00 local time. */
    fun isNightAt(time: LocalTime): Boolean = time.hour >= 19 || time.hour < 6

    fun isNightNow(): Boolean = isNightAt(LocalTime.now())

    /** Length of the dusk / dawn crossfade, centred on 19:00 and 06:00. */
    const val TWILIGHT_MINUTES = 45f

    /**
     * How far into the night the room is at [time], 0 (day) .. 1 (night): a smooth 45-minute dusk around
     * 19:00 and the same dawn around 06:00, so AUTO lighting fades instead of switching at the stroke of the hour.
     */
    fun nightAmountAt(time: LocalTime): Float {
        val m = time.hour * 60f + time.minute + time.second / 60f
        val half = TWILIGHT_MINUTES / 2f
        val duskStart = 19f * 60f - half
        val dawnStart = 6f * 60f - half
        return when {
            m >= duskStart && m <= duskStart + TWILIGHT_MINUTES -> smooth01((m - duskStart) / TWILIGHT_MINUTES)
            m >= dawnStart && m <= dawnStart + TWILIGHT_MINUTES -> 1f - smooth01((m - dawnStart) / TWILIGHT_MINUTES)
            m > duskStart + TWILIGHT_MINUTES || m < dawnStart -> 1f
            else -> 0f
        }
    }

    fun nightAmountNow(): Float = nightAmountAt(LocalTime.now())

    private fun smooth01(x: Float): Float {
        val c = x.coerceIn(0f, 1f)
        return c * c * (3f - 2f * c)
    }
}

/**
 * v2.8.1 day / night blend of a painted room.
 *  - [backdrop]: 0 = day painting, 1 = night painting; drawn as a crossfade of both paintings.
 *  - [palette]: the palette blend. Rooms whose day and night palettes are both dark follow the backdrop;
 *    rooms that go from a light day page to a dark night page cross over in one short fade, so text never
 *    sits for minutes at half contrast.
 * Manual switches fade over 1.2 s (300 ms with calm motion); AUTO follows the 45-minute dusk and dawn.
 */
@Stable
class RoomLightMix(val backdrop: State<Float>, val palette: State<Float>)

@Composable
fun rememberRoomLightMix(theme: AppVisualTheme, lighting: RoomLighting, calmMotion: Boolean): RoomLightMix {
    val isRoom = theme.isRoomTheme
    // 3.5.2: the dusk / dawn clock ticks every 20 s. It is read only inside the effects below (and through a
    // derived day/night side that flips twice a day), never in composition, so a tick no longer recomposes the
    // caller (the whole app); only the animated State objects change, and their readers redraw.
    val clockAmount = remember { mutableFloatStateOf(RoomClock.nightAmountNow()) }
    LaunchedEffect(lighting) {
        if (lighting != RoomLighting.AUTO) return@LaunchedEffect
        while (true) {
            clockAmount.floatValue = RoomClock.nightAmountNow()
            delay(20_000L)
        }
    }
    val lightingNow = rememberUpdatedState(lighting)
    val isRoomNow = rememberUpdatedState(isRoom)
    val calmNow = rememberUpdatedState(calmMotion)
    val targetState = remember {
        derivedStateOf {
            if (!isRoomNow.value) {
                0f
            } else {
                when (lightingNow.value) {
                    RoomLighting.AUTO -> clockAmount.floatValue
                    RoomLighting.DAY -> 0f
                    RoomLighting.NIGHT -> 1f
                }
            }
        }
    }
    // The first value comes from plain inputs, so composition never subscribes to the clock.
    val mix = remember {
        Animatable(
            if (!isRoom) 0f else when (lighting) {
                RoomLighting.AUTO -> RoomClock.nightAmountNow()
                RoomLighting.DAY -> 0f
                RoomLighting.NIGHT -> 1f
            }
        )
    }
    val lastLighting = remember { mutableStateOf(lighting) }
    val lastRoom = remember { mutableStateOf(isRoom) }
    LaunchedEffect(Unit) {
        // Same rules as before, keyed on (target, room): a new value cancels the running fade and starts the next.
        snapshotFlow { Pair(targetState.value, isRoomNow.value) }.collectLatest { (target, room) ->
            val lightingValue = lightingNow.value
            val manual = lightingValue != lastLighting.value
            val roomChanged = room != lastRoom.value
            lastLighting.value = lightingValue
            lastRoom.value = room
            val calm = calmNow.value
            if (roomChanged || !room) {
                mix.snapTo(target)
            } else if (manual) {
                mix.animateTo(target, tween(if (calm) 300 else 1200, easing = FastOutSlowInEasing))
            } else {
                mix.animateTo(target, tween(if (calm) 300 else 4000, easing = LinearEasing))
            }
        }
    }
    val split = remember(theme) { paletteForTheme(theme, false).isDarkTheme != paletteForTheme(theme, true).isDarkTheme }
    val targetSide by remember { derivedStateOf { if (targetState.value >= 0.5f) 1f else 0f } }
    val side = remember { Animatable(targetSide) }
    val lastTheme = remember { mutableStateOf(theme) }
    LaunchedEffect(targetSide, theme) {
        if (theme != lastTheme.value) {
            // A new room opens already in the right light.
            lastTheme.value = theme
            side.snapTo(targetSide)
            return@LaunchedEffect
        }
        if (side.value == targetSide) return@LaunchedEffect
        side.animateTo(targetSide, tween(if (calmMotion) 300 else 1200, easing = FastOutSlowInEasing))
    }
    val mixState = mix.asState()
    val sideState = side.asState()
    return remember(split, mixState, sideState) { RoomLightMix(mixState, if (split) sideState else mixState) }
}

/** The painted backdrop of a room, or null for themes without one. */
fun roomBackdropRes(theme: AppVisualTheme, night: Boolean): Int? = when (theme) {
    AppVisualTheme.VINTAGE_STUDY -> if (night) R.drawable.room_vintage_study_night else R.drawable.room_vintage_study_day
    AppVisualTheme.BOTANICAL -> if (night) R.drawable.room_botanical_night else R.drawable.room_botanical_day
    // v3.1: Grand Library and Castle Library are retired (saved values open the Enchanted Archive; their art is gone).
    AppVisualTheme.GRAND_LIBRARY,
    AppVisualTheme.CASTLE_LIBRARY,
    AppVisualTheme.ENCHANTED_ARCHIVE -> if (night) R.drawable.room_enchanted_archive_night else R.drawable.room_enchanted_archive_day
    AppVisualTheme.MONSOON_HAVELI -> if (night) R.drawable.room_monsoon_haveli_night else R.drawable.room_monsoon_haveli_day
    AppVisualTheme.PARIS_BOOKSHOP -> if (night) R.drawable.room_paris_bookshop_night else R.drawable.room_paris_bookshop_day
    AppVisualTheme.SCRIPTORIUM -> if (night) R.drawable.room_scriptorium_night else R.drawable.room_scriptorium_day
    AppVisualTheme.ART_DECO_SALON -> if (night) R.drawable.room_art_deco_salon_night else R.drawable.room_art_deco_salon_day
    AppVisualTheme.MOUNTAIN_CABIN -> if (night) R.drawable.room_mountain_cabin_night else R.drawable.room_mountain_cabin_day
    AppVisualTheme.SEASIDE_PORCH -> if (night) R.drawable.room_seaside_porch_night else R.drawable.room_seaside_porch_day
    AppVisualTheme.KYOTO_TEA_ROOM -> if (night) R.drawable.room_kyoto_tea_room_night else R.drawable.room_kyoto_tea_room_day
    AppVisualTheme.NIGHT_TRAIN -> if (night) R.drawable.room_night_train_night else R.drawable.room_night_train_day
    AppVisualTheme.ANSH_STUDY -> if (night) R.drawable.room_ansh_study_night else R.drawable.room_ansh_study_day
    AppVisualTheme.CLEAN_MODERN,
    AppVisualTheme.MIDNIGHT,
    AppVisualTheme.AMOLED_STARS -> null
}

/**
 * v3.4: the landscape (3:2, 1536 × 1024) painting of a room, used whenever the window is wider than it is
 * tall. Day and night share one composition, so one set of wide anchors covers both.
 */
fun roomBackdropWideRes(theme: AppVisualTheme, night: Boolean): Int? = when (theme) {
    AppVisualTheme.VINTAGE_STUDY -> if (night) R.drawable.room_vintage_study_night_wide else R.drawable.room_vintage_study_day_wide
    AppVisualTheme.BOTANICAL -> if (night) R.drawable.room_botanical_night_wide else R.drawable.room_botanical_day_wide
    AppVisualTheme.GRAND_LIBRARY,
    AppVisualTheme.CASTLE_LIBRARY,
    AppVisualTheme.ENCHANTED_ARCHIVE -> if (night) R.drawable.room_enchanted_archive_night_wide else R.drawable.room_enchanted_archive_day_wide
    AppVisualTheme.MONSOON_HAVELI -> if (night) R.drawable.room_monsoon_haveli_night_wide else R.drawable.room_monsoon_haveli_day_wide
    AppVisualTheme.PARIS_BOOKSHOP -> if (night) R.drawable.room_paris_bookshop_night_wide else R.drawable.room_paris_bookshop_day_wide
    AppVisualTheme.SCRIPTORIUM -> if (night) R.drawable.room_scriptorium_night_wide else R.drawable.room_scriptorium_day_wide
    AppVisualTheme.ART_DECO_SALON -> if (night) R.drawable.room_art_deco_salon_night_wide else R.drawable.room_art_deco_salon_day_wide
    AppVisualTheme.MOUNTAIN_CABIN -> if (night) R.drawable.room_mountain_cabin_night_wide else R.drawable.room_mountain_cabin_day_wide
    AppVisualTheme.SEASIDE_PORCH -> if (night) R.drawable.room_seaside_porch_night_wide else R.drawable.room_seaside_porch_day_wide
    AppVisualTheme.KYOTO_TEA_ROOM -> if (night) R.drawable.room_kyoto_tea_room_night_wide else R.drawable.room_kyoto_tea_room_day_wide
    AppVisualTheme.NIGHT_TRAIN -> if (night) R.drawable.room_night_train_night_wide else R.drawable.room_night_train_day_wide
    AppVisualTheme.ANSH_STUDY -> if (night) R.drawable.room_ansh_study_night_wide else R.drawable.room_ansh_study_day_wide
    AppVisualTheme.CLEAN_MODERN,
    AppVisualTheme.MIDNIGHT,
    AppVisualTheme.AMOLED_STARS -> null
}

/** The painting for the current window shape: the wide one in landscape, the portrait one otherwise. */
fun roomBackdropFor(theme: AppVisualTheme, night: Boolean, wide: Boolean): Int? =
    if (wide) roomBackdropWideRes(theme, night) else roomBackdropRes(theme, night)

/**
 * v3.4: which part of a wide painting stays in view when the screen is even wider than 3:2 (a phone held
 * sideways is about 2.2:1, so only ~68% of the painting's height fits): 0 keeps the top, 1 the bottom.
 */
fun roomWideFocusY(theme: AppVisualTheme): Float = when (theme) {
    AppVisualTheme.VINTAGE_STUDY -> 0.50f
    AppVisualTheme.BOTANICAL -> 0.42f
    AppVisualTheme.GRAND_LIBRARY,
    AppVisualTheme.CASTLE_LIBRARY,
    AppVisualTheme.ENCHANTED_ARCHIVE -> 0.36f
    AppVisualTheme.MONSOON_HAVELI -> 0.45f
    AppVisualTheme.PARIS_BOOKSHOP -> 0.40f
    AppVisualTheme.SCRIPTORIUM -> 0.45f
    AppVisualTheme.ART_DECO_SALON -> 0.42f
    AppVisualTheme.MOUNTAIN_CABIN -> 0.46f
    AppVisualTheme.SEASIDE_PORCH -> 0.48f
    AppVisualTheme.KYOTO_TEA_ROOM -> 0.55f
    AppVisualTheme.NIGHT_TRAIN -> 0.52f
    AppVisualTheme.ANSH_STUDY -> 0.55f
    AppVisualTheme.CLEAN_MODERN,
    AppVisualTheme.MIDNIGHT,
    AppVisualTheme.AMOLED_STARS -> 0.5f
}

/**
 * v3.4: how a painting sits on a layer of w × h px: a 2:3 portrait painting or a 3:2 wide one, scaled to
 * cover the layer, centred horizontally and placed vertically by [focusY] (0.5 = centred, as before).
 * The backdrop, the room life and the room view's magic all map their anchors through this, so they stay
 * glued to the paint in either orientation.
 */
@Stable
class RoomFrame(val wide: Boolean, val focusY: Float) {
    /** Painting aspect in units (2 × 3 portrait, 3 × 2 wide). */
    val unitsW: Float = if (wide) 3f else 2f
    val unitsH: Float = if (wide) 2f else 3f

    /** Px per aspect unit at cover fit. */
    fun unit(w: Float, h: Float): Float = max(w / unitsW, h / unitsH)
    fun paintW(w: Float, h: Float): Float = unitsW * unit(w, h)
    fun paintH(w: Float, h: Float): Float = unitsH * unit(w, h)
    fun offX(w: Float, h: Float): Float = (w - paintW(w, h)) / 2f
    fun offY(w: Float, h: Float): Float = (h - paintH(w, h)) * focusY

    override fun equals(other: Any?): Boolean = other is RoomFrame && other.wide == wide && other.focusY == focusY
    override fun hashCode(): Int = (if (wide) 31 else 0) + focusY.hashCode()

    companion object {
        val Portrait: RoomFrame = RoomFrame(false, 0.5f)
        fun of(theme: AppVisualTheme, wide: Boolean): RoomFrame = if (wide) RoomFrame(true, roomWideFocusY(theme)) else Portrait
    }
}

/** What every decorative layer needs to know about the current room. */
@Stable
data class RoomEffects(
    val theme: AppVisualTheme = AppVisualTheme.MIDNIGHT,
    val night: Boolean = false,
    val calmMotion: Boolean = false
) {
    val isRoom: Boolean get() = theme.isRoomTheme
}

val LocalRoomEffects = compositionLocalOf { RoomEffects() }

/** True when the system animator duration scale is 0 (Remove animations / battery saver). */
fun systemAnimationsOff(context: Context): Boolean = runCatching {
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
}.getOrDefault(false)

@Composable
fun rememberSystemAnimationsOff(): Boolean {
    val context = LocalContext.current
    return remember(context) { systemAnimationsOff(context) }
}

// ---------------------------------------------------------------------------
// The backdrop, camera and room life live in RoomLife.kt.
// ---------------------------------------------------------------------------

/** Four-point star glint. */
fun DrawScope.drawSparkle(x: Float, y: Float, r: Float, color: Color) {
    if (r <= 0.1f) return
    drawLine(color, Offset(x - r, y), Offset(x + r, y), strokeWidth = r * 0.22f)
    drawLine(color, Offset(x, y - r), Offset(x, y + r), strokeWidth = r * 0.22f)
    drawCircle(color, radius = r * 0.22f, center = Offset(x, y))
}

// ---------------------------------------------------------------------------
// Light wash: a radial wash spreading from the lamp while the palette swaps under it.
// ---------------------------------------------------------------------------

@Stable
class LightWashState {
    val progress = Animatable(0f)
    var origin by mutableStateOf(Offset.Zero)
    var warm by mutableStateOf(true)
    var calm by mutableStateOf(false)
    var active by mutableStateOf(false)

    /** Where the lamp hangs (root coordinates), for washes not started by a pull. */
    var lampOrigin: Offset = Offset.Zero

    /** Plays the wash and calls [onSwap] at its brightest moment. */
    suspend fun play(from: Offset, toNight: Boolean, calmMotion: Boolean, onSwap: () -> Unit) {
        origin = from
        warm = toNight
        calm = calmMotion
        active = true
        progress.snapTo(0f)
        if (calmMotion) {
            progress.animateTo(0.45f, tween(160))
            onSwap()
            progress.animateTo(1f, tween(220))
        } else {
            progress.animateTo(0.45f, tween(320, easing = LinearOutSlowInEasing))
            onSwap()
            progress.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
        }
        active = false
    }
}

@Composable
fun rememberLightWashState(): LightWashState = remember { LightWashState() }

@Composable
fun LightWashOverlay(state: LightWashState, modifier: Modifier = Modifier) {
    if (!state.active) return
    Canvas(modifier = modifier.fillMaxSize()) {
        val p = state.progress.value
        val peak = if (p < 0.45f) p / 0.45f else (1f - p) / 0.55f
        val color = if (state.warm) Color(0xFFFFC46B) else Color(0xFFEAF3FF)
        if (state.calm) {
            drawRect(color.copy(alpha = 0.28f * peak))
            return@Canvas
        }
        val maxR = max(size.width, size.height) * 1.35f
        val eased = 1f - (1f - p) * (1f - p)
        val r = (maxR * eased).coerceAtLeast(1f)
        drawCircle(
            brush = Brush.radialGradient(
                0f to color.copy(alpha = 0.62f * peak),
                0.55f to color.copy(alpha = 0.40f * peak),
                1f to Color.Transparent,
                center = state.origin,
                radius = r
            ),
            radius = r,
            center = state.origin
        )
    }
}

// ---------------------------------------------------------------------------
// Pull-chain brass lamp
// ---------------------------------------------------------------------------

/**
 * A small brass hanging lamp with a beaded chain. Drag the chain down (or tap) to switch the room
 * between day and night; [onPull] gets the lamp's centre in root coordinates for the light wash.
 */
@Composable
fun PullChainLamp(
    night: Boolean,
    calmMotion: Boolean,
    onPull: (Offset) -> Unit,
    modifier: Modifier = Modifier,
    onPositioned: ((Offset) -> Unit)? = null,
    width: Dp = 30.dp,
    height: Dp = 50.dp
) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val pull = remember { Animatable(0f) }
    val sway = remember { Animatable(0f) }
    var center by remember { mutableStateOf(Offset.Zero) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val maxPullPx = with(density) { 22.dp.toPx() }
    val triggerPx = with(density) { 12.dp.toPx() }
    var glow by remember { mutableFloatStateOf(if (night) 1f else 0f) }
    LaunchedEffect(night) {
        val target = if (night) 1f else 0f
        if (calmMotion) {
            glow = target
        } else {
            val a = Animatable(glow)
            a.animateTo(target, tween(500)) { glow = value }
        }
    }

    fun trigger() {
        view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
        onPull(center)
        if (!calmMotion) {
            scope.launch {
                sway.snapTo(9f)
                sway.animateTo(0f, spring(dampingRatio = 0.18f, stiffness = 60f))
            }
        }
    }

    Box(
        modifier = modifier
            .size(width, height)
            .onGloballyPositioned { coords ->
                center = coords.boundsInRoot().center
                onPositioned?.invoke(center)
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClickLabel = if (night) "Pull the lamp chain: switch the room to day" else "Pull the lamp chain: switch the room to night",
                role = Role.Button
            ) {
                scope.launch {
                    if (!calmMotion) {
                        pull.animateTo(triggerPx * 1.2f, tween(90))
                    }
                    trigger()
                    pull.animateTo(0f, spring(dampingRatio = 0.32f, stiffness = Spring.StiffnessMediumLow))
                }
            }
            .pointerInput(calmMotion) {
                var fired = false
                detectVerticalDragGestures(
                    onDragStart = { fired = false },
                    onDragEnd = {
                        scope.launch {
                            if (!fired && pull.value >= triggerPx) {
                                fired = true
                                trigger()
                            }
                            pull.animateTo(0f, spring(dampingRatio = 0.3f, stiffness = Spring.StiffnessMediumLow))
                        }
                    },
                    onDragCancel = {
                        scope.launch { pull.animateTo(0f, spring(dampingRatio = 0.4f, stiffness = Spring.StiffnessMedium)) }
                    }
                ) { change, dragAmount ->
                    change.consume()
                    val next = (pull.value + dragAmount * 0.6f).coerceIn(0f, maxPullPx)
                    scope.launch { pull.snapTo(next) }
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawBrassLamp(pull.value, sway.value, glow)
        }
    }
}

private fun DrawScope.drawBrassLamp(pullPx: Float, swayDeg: Float, glow: Float) {
    val w = size.width
    val h = size.height
    val dp1 = density
    val cx = w / 2f
    val shadeTop = h * 0.10f
    val shadeBottom = h * 0.40f
    val brassLight = Color(0xFFF3D98E)
    val brassMid = Color(0xFFC9A04E)
    val brassDark = Color(0xFF7E5E22)
    rotate(degrees = swayDeg * 0.25f, pivot = Offset(cx, -h * 0.6f)) {
        // Cord from above the bar.
        drawLine(brassDark, Offset(cx, -h * 0.6f), Offset(cx, shadeTop), strokeWidth = 1.2f * dp1)
        // Warm light below the shade when the lamp is on.
        if (glow > 0.01f) {
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(Color(0xFFFFD27A).copy(alpha = 0.55f * glow), Color(0xFFFFB04A).copy(alpha = 0.18f * glow), Color.Transparent),
                    center = Offset(cx, shadeBottom),
                    radius = w * 0.9f
                ),
                radius = w * 0.9f,
                center = Offset(cx, shadeBottom)
            )
        }
        // Dome shade.
        val shade = Path().apply {
            moveTo(cx - w * 0.08f, shadeTop)
            cubicTo(cx - w * 0.30f, shadeTop + h * 0.04f, cx - w * 0.42f, shadeBottom - h * 0.06f, cx - w * 0.46f, shadeBottom)
            lineTo(cx + w * 0.46f, shadeBottom)
            cubicTo(cx + w * 0.42f, shadeBottom - h * 0.06f, cx + w * 0.30f, shadeTop + h * 0.04f, cx + w * 0.08f, shadeTop)
            close()
        }
        drawPath(
            shade,
            brush = Brush.horizontalGradient(
                listOf(brassDark, brassMid, brassLight, brassMid, brassDark),
                startX = cx - w * 0.46f,
                endX = cx + w * 0.46f
            )
        )
        drawPath(shade, color = brassDark.copy(alpha = 0.7f), style = Stroke(width = 0.8f * dp1))
        drawCircle(brassLight, radius = 1.8f * dp1, center = Offset(cx, shadeTop))
        // Bulb.
        val bulb = androidx.compose.ui.graphics.lerp(Color(0xFFE9E1CF), Color(0xFFFFF1B8), glow)
        drawOval(bulb, topLeft = Offset(cx - 3.2f * dp1, shadeBottom - 2.4f * dp1), size = Size(6.4f * dp1, 5f * dp1))
        // Beaded chain, off-centre, stretching with the pull.
        val chainX = cx + w * 0.26f
        val chainTop = shadeBottom - 1f * dp1
        val chainLen = h * 0.40f + pullPx
        val beads = 7
        for (i in 0..beads) {
            val y = chainTop + chainLen * i / beads
            drawCircle(brassMid, radius = 1.15f * dp1, center = Offset(chainX, y))
        }
        // Pull bead.
        val endY = chainTop + chainLen + 3.5f * dp1
        drawLine(brassDark, Offset(chainX, chainTop + chainLen), Offset(chainX, endY - 2.5f * dp1), strokeWidth = 0.8f * dp1)
        drawOval(
            brush = Brush.verticalGradient(listOf(brassLight, brassDark), startY = endY - 3f * dp1, endY = endY + 4f * dp1),
            topLeft = Offset(chainX - 2.6f * dp1, endY - 3f * dp1),
            size = Size(5.2f * dp1, 7f * dp1)
        )
    }
}

/** Polls the clock once a minute so AUTO lighting turns at 19:00 / 06:00 without a restart. */
@Composable
fun rememberClockNight(): Boolean {
    var clockNight by remember { mutableStateOf(RoomClock.isNightNow()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000L)
            clockNight = RoomClock.isNightNow()
        }
    }
    return clockNight
}
