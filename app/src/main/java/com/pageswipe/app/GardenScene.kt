package com.pageswipe.app

import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ---------------------------------------------------------------------------------------------------------------
// v3.3.0 "Lighter days" becomes a living hillside garden. One hand-painted flower per lighter moment, standing in
// a fixed place forever on a meadow that follows the real time of day. He can wander (drag / slow drift), brush
// the flowers, tap one to see its pressed keepsake (date + story title), water the garden, and meet visitors.
// After "Yes, thanks" (PLANT mode) the new flower grows in front of him.
//
// Smoothness: one withFrameNanos loop steps a plain simulation object (GardenSim: pre-allocated arrays, no Compose
// state inside) and bumps ONE Long state that only the draw lambda reads. Nothing recomposes per frame; nothing
// allocates per frame. The loop stops when the screen is not resumed, and under calmMotion whenever nothing moves.
// ---------------------------------------------------------------------------------------------------------------

private const val G_TAU = 6.2831855f
private const val G_RAD = 0.017453292f
private const val G_CROSSFADE = 2.5f
private const val G_DRIFT_IDLE = 6f
private const val G_BUTTERFLIES = 4
private const val G_FIREFLIES = GardenMath.MAX_FIREFLIES
private const val G_SEASON = 7
private const val G_PETALS = 10
private const val G_POUR = 36
private const val G_POUR_LIFE = 0.7f
private const val G_GLINT_GROUPS = 12
private const val G_GLINT_PER = 3
private const val G_SPARKLES = 6

// The watering can sprite (lw_g_can, 314 x 245, spout left): where its base stands, the handle it tips about, the
// rose the water leaves from (fractions of the sprite).
private const val CAN_ASPECT = 314f / 245f
private const val CAN_AX = 0.62f
private const val CAN_AY = 0.965f
private const val CAN_PIVOT_X = 0.86f
private const val CAN_PIVOT_Y = 0.22f
private const val CAN_TIP_X = 0.05f
private const val CAN_TIP_Y = 0.30f
/** How high the carried can floats above its shadow on the meadow (fraction of its height, at full lift). */
private const val CAN_HOVER = 0.85f
/** The lift of a tap pour in place (a little off the ground, tipped). */
private const val CAN_TAP_LIFT = 0.3f
private const val CAN_POUR_TILT = -35f

// The bunny's mid-leap sprite (lw_g_bunny_hop, 384 x 250, faces left): the point that follows the hop's arc, under
// its body's centre at the line of its hind feet (so it leaves and meets the ground where the sitting bunny sits).
// Its drawn size is GardenMath.BUNNY_HOP_PER_SIT (matched on the painted body, not the canvas).
private const val BUNNY_HOP_AX = 0.47f
private const val BUNNY_HOP_AY = 1.0f

private val GardenCream = Color(0xFFFFF4DE)
private val GardenInk = Color(0xFF2A1C10)
private val GardenSepia = Color(0xFF6B4A2E)

private fun gClamp(v: Float): Float = if (v < 0f) 0f else if (v > 1f) 1f else v

private fun gSmooth(v: Float): Float {
    val c = gClamp(v)
    return c * c * (3f - 2f * c)
}

private fun gEaseOut(v: Float): Float {
    val c = 1f - gClamp(v)
    return 1f - c * c * c
}

/** Ease-out with a soft overshoot (~8 %) that settles at 1. */
private fun gBack(v: Float): Float {
    val c = gClamp(v) - 1f
    val k = 1.9f
    return 1f + c * c * ((k + 1f) * c + k)
}

/** 0 → 1 → 0 over [0, 1]. */
private fun gBell(v: Float): Float = if (v <= 0f || v >= 1f) 0f else sin(v * 3.1415927f)

private fun gLerp(a: Float, b: Float, f: Float): Float = a + (b - a) * f

// ---------------------------------------------------------------------------------------------------------------
// The simulation (main thread only; plain fields, stepped from the frame loop and the gesture callbacks)
// ---------------------------------------------------------------------------------------------------------------

private class GardenSim(val calm: Boolean, var dpx: Float, val plantMode: Boolean) {
    val rnd = java.util.Random(31337L)
    var t = 0f
    var lastNanos = -1L

    // Viewport: the plate is drawn [ph] tall and [pw] = 1.5 × [ph] wide, [top] (<= 0) from the top, panned by [pan].
    // v3.4: in a window wider than the plate (phone landscape) the plate covers the width and is taller than the
    // screen: [top] then moves between [topMin] (window on the plate's bottom edge) and [topMax] (sky cropped first).
    var sized = false
    var w = 0f
    var h = 0f
    var pw = 0f
    var ph = 0f
    var top = 0f
    var topMin = 0f
    var topMax = 0f
    var pan = 0f
    var panMin = 0f
    var panMax = 0f
    var placed = false

    // The garden.
    var loaded = false
    var count = 0
    var layout: GardenLayout? = null
    var shown = 0
    var level = 0
    var seen = 0
    var seenToWrite = 0
    var month = 1

    // Art and plates.
    var sArt: GardenStaticArt? = null
    var lArt: GardenLifeArt? = null
    var artAt = -1f
    var plateA: ImageBitmap? = null
    var plateB: ImageBitmap? = null
    var bandA = GardenMath.BAND_MIDDAY
    var bandB = -1
    var plateAt = -1f
    var crossAt = -1f
    /** v3.5.2: a new time of day that arrived while the bunny was hopping; it cross-fades in once it has settled. */
    var plateNext: ImageBitmap? = null
    var bandNext = -1

    // Wandering.
    var dragging = false
    var vel = 0f
    var velY = 0f
    var lastTouch = 0f
    var driftVel = 0f
    var driftDir = 1f
    var animating = false
    var animFrom = 0f
    var animTo = 0f
    var animTopFrom = 0f
    var animTopTo = 0f
    var animAt = 0f
    var animDur = 1f
    var cardOpen = false

    // Flowers: sway angle (degrees) and velocity, perk start after watering, glint marker.
    var ang = FloatArray(0)
    var angV = FloatArray(0)
    var perkAt = FloatArray(0)
    var glintOf = IntArray(0)

    // Plant mode, milestone reveal, caption.
    var plantPending = plantMode
    var plantIndex = -1
    var growAt = -1f
    var revealPending = false
    var revealAt = 0f
    var revealLevel = 0
    var revealStart = -1f
    var captionText = ""
    var captionAt = -1f
    var captionDur = 3.5f

    // Watering (v3.4): the can stands where he left it (plate coords, [canX], [canY]); picked up it follows the finger
    // (scene px, [canSx], [canSy]), tips when its spout is over flowers and pours.
    // v3.5: it sits exactly under the finger from the first touch (no slop, no easing; [placeCarried] solves its base
    // so the grabbed point [grabU], [grabV] of the drawn can stays on the finger), drawn [canScale] x its 3.4 size.
    var waterAt = -100f
    var perked = true
    var canX = GardenMath.CAN_X
    var canY = GardenMath.CAN_Y
    /** Carried (finger down on it). */
    var canHeld = false
    /** Carried or still settling after being let go: drawn above the meadow at ([canSx], [canSy]). */
    var canFree = false
    var canSx = 0f
    var canSy = 0f
    var canVx = 0f
    var canTx = 0f
    var canTy = 0f
    /** Where the finger holds the drawn can (fractions of its unrotated sprite; may be just outside 0..1). */
    var grabU = 0.5f
    var grabV = 0.5f
    /** Moved past the touch slop or held still: lifted off the grass (until then it only slides under the finger). */
    var canLifted = false
    /** The point the can tips about (fractions of the sprite): the grab point while carried, else the handle. */
    var pivU = CAN_PIVOT_X
    var pivV = CAN_PIVOT_Y
    var prevSx = 0f
    /** The drawn can's size relative to the 3.4 can (GardenMath.canScale, set on every resize). */
    var canScale = GardenMath.CAN_SCALE_PHONE
    var fingerX = 0f
    var fingerY = 0f
    var canLift = 0f
    var tilt = 0f
    var swing = 0f
    var pourUntil = -100f
    var canToWrite = false
    var canAway = false
    var canAwayLeft = false
    var nextWetAt = 0f
    var lastWetAt = -100f
    var wetAt = FloatArray(0)
    val tip = FloatArray(4)
    // The stream: pooled drops (scene px), born at the rose, flying on a short arc.
    val pdAt = FloatArray(G_POUR) { -100f }
    val pdX = FloatArray(G_POUR)
    val pdY = FloatArray(G_POUR)
    val pdVx = FloatArray(G_POUR)
    val pdVy = FloatArray(G_POUR)
    val pdG = FloatArray(G_POUR)
    val pdS = FloatArray(G_POUR)
    /** The drop already landed on the bunny (counted once). */
    val pdHit = BooleanArray(G_POUR)
    var pdNext = 0
    var emitAcc = 0f
    // Glistening: a ring of small groups of drops, each on one flower ([glintOf] points a flower at its group).
    val ggFlower = IntArray(G_GLINT_GROUPS) { -1 }
    val ggAt = FloatArray(G_GLINT_GROUPS) { -100f }
    val ggN = IntArray(G_GLINT_GROUPS)
    val ggDx = FloatArray(G_GLINT_GROUPS * G_GLINT_PER)
    val ggDy = FloatArray(G_GLINT_GROUPS * G_GLINT_PER)
    val ggS = FloatArray(G_GLINT_GROUPS * G_GLINT_PER)
    var ggNext = 0

    // Butterflies: 0 wander, 1 approach, 2 settled, 3 leave.
    var butterflies = 0
    var bReady = false
    var anchorX = 0f
    val bMode = IntArray(G_BUTTERFLIES)
    val bAt = FloatArray(G_BUTTERFLIES)
    val bNext = FloatArray(G_BUTTERFLIES)
    val bUntil = FloatArray(G_BUTTERFLIES)
    val bFlower = IntArray(G_BUTTERFLIES)
    val bFromX = FloatArray(G_BUTTERFLIES)
    val bFromY = FloatArray(G_BUTTERFLIES)
    val bX = FloatArray(G_BUTTERFLIES)
    val bY = FloatArray(G_BUTTERFLIES)
    val bHead = FloatArray(G_BUTTERFLIES)
    val bWing = FloatArray(G_BUTTERFLIES)

    // Sparrow without a birdbath: 0 away, 1 flying in, 2 on the ground, 3 flying off.
    var sMode = 0
    var sAt = 0f
    var sNext = 14f
    var sDir = 1f
    var sFromX = 0f
    var sFromY = 0f
    var sToX = 0f
    var sToY = 0f
    var sH = 0f
    var sPeckAt = -10f
    var bathPeckAt = -10f
    var bunnyTwitchAt = -10f

    // The bunny (v3.5.1): drops landing on it wake it (night) or startle it (day); it hops to a dry spot nearby and
    // stays there for the rest of the visit (both poses), then may be watered again once it has settled.
    /** lw_g_bunny_hop (mid-leap, faces left), decoded with the life art. */
    var bunnyHop: ImageBitmap? = null
    var bunMoved = false
    var bunX = GardenMath.BUNNY_X
    var bunY = GardenMath.BUNNY_Y
    /** Which way it faces: 1 left (as painted), -1 right (mirrored). */
    var bunFace = 1f
    var bunAct = false
    var bunAt = -100f
    var bunLen = 0f
    var bunNightAct = false
    var bunHops = 2
    var bunFromX = 0f
    var bunFromY = 0f
    var bunToX = 0f
    var bunToY = 0f
    var bunFaceFrom = 1f
    var bunFaceTo = 1f
    var bunWet = 0f
    var bunCool = 0f
    var bunBreathAt = -100f
    var bunSeed = 0
    var bunHitX = 0f
    var bunHitY = 0f
    val bunSpot = FloatArray(2)
    /** The painted body (scene px: left, top, right, bottom) of the pose being watered. */
    val bunRect = FloatArray(4)
    /** This frame's pose (GardenMath.bunnyPose) and where it stands, for the draw (set in prepare()). */
    val bunPose = FloatArray(GardenMath.POSE_SIZE)
    var bnOn = false
    var bnX = 0f
    var bnY = 0f
    /** Not moved yet: the night pose sleeps at its own spot ([bnNX], [bnNY]), apart from the day pose. */
    var bnSplit = false
    var bnNightOk = false
    var bnNX = 0f
    var bnNY = 0f
    var bnFaceA = 1f
    var bnFaceB = 1f
    /** Which way the night pose at ([bnNX], [bnNY]) faces (split poses only). */
    var bnFaceN = 1f
    var bnTurn = 0f
    var bnBreath = 1f

    // Fireflies (screen space, wrapping with the pan), season particles, brushed-off petals.
    var fireflies = 0
    val fU = FloatArray(G_FIREFLIES)
    val fV = FloatArray(G_FIREFLIES)
    val fP = FloatArray(G_FIREFLIES)
    val fS = FloatArray(G_FIREFLIES)
    var season = 0
    val qX = FloatArray(G_SEASON)
    val qY = FloatArray(G_SEASON)
    val qR = FloatArray(G_SEASON)
    val qVr = FloatArray(G_SEASON)
    val qP = FloatArray(G_SEASON)
    val qS = FloatArray(G_SEASON)
    val pAt = FloatArray(G_PETALS) { -100f }
    val pX = FloatArray(G_PETALS)
    val pY = FloatArray(G_PETALS)
    val pVx = FloatArray(G_PETALS)
    val pVy = FloatArray(G_PETALS)
    val pR = FloatArray(G_PETALS)
    var petalCool = 0f
    val spA = FloatArray(G_SPARKLES)
    val spR = FloatArray(G_SPARKLES)

    // Per-frame values for the draw (set in prepare()).
    var night = 0f
    var morning = 0f
    var lightX = 0f
    var lightY = 0f
    var lightR = 0f
    var lightOn = 0f
    var poolX = 0f
    var poolY = 0f
    var poolRx = 0f
    var poolRy = 0f

    /** Day tint for the grass tufts (they are painted golden; morning and midday grass is greener). */
    var tuftDay: ColorFilter? = null

    /** Lantern-lit night filters: full moonlight (0) to warm lantern gold (7) (concept 2). */
    val warm: Array<ColorFilter> = Array(8) { k -> gardenNightFilter(1f, k / 7f) }

    /** Day tints for the stepping stones, one per band (index = GardenMath.BAND_*). */
    val stoneTints: Array<ColorFilter> = Array(4) { b -> gardenStoneDayFilter(b) }
    var stoneDay: ColorFilter? = null
    val tuftMorning: ColorFilter = ColorFilter.lighting(Color(0.88f, 1f, 0.86f), Color.Black)
    val tuftMidday: ColorFilter = ColorFilter.lighting(Color(0.80f, 1f, 0.70f), Color.Black)

    /** Moonlight filters from none (0) to full (7): darker, a little desaturated, blue. */
    val moon: Array<ColorFilter?> = Array(8) { k -> if (k == 0) null else gardenNightFilter(k / 7f, 0f) }

    init {
        for (i in 0 until G_FIREFLIES) {
            fU[i] = rnd.nextFloat()
            fV[i] = rnd.nextFloat()
            fP[i] = rnd.nextFloat() * G_TAU
            fS[i] = 0.7f + 0.6f * rnd.nextFloat()
        }
        for (i in 0 until G_SEASON) {
            qX[i] = rnd.nextFloat()
            qY[i] = rnd.nextFloat()
            qR[i] = rnd.nextFloat() * 360f
            qVr[i] = (rnd.nextFloat() - 0.5f) * 90f
            qP[i] = rnd.nextFloat() * G_TAU
            qS[i] = 0.75f + 0.5f * rnd.nextFloat()
        }
        for (i in 0 until G_BUTTERFLIES) {
            bNext[i] = 5f + 6f * i + 4f * rnd.nextFloat()
            bFlower[i] = -1
        }
        for (i in 0 until G_SPARKLES) {
            spA[i] = i * (G_TAU / G_SPARKLES) + rnd.nextFloat() * 0.6f
            spR[i] = 0.45f + 0.35f * rnd.nextFloat()
        }
    }

    // ---- setup --------------------------------------------------------------------------------------------

    fun resize(width: Float, height: Float) {
        if (width <= 0f || height <= 0f) return
        val oldPw = pw
        val oldPh = ph
        val oldY0 = if (oldPh > 0f) -top / oldPh else 0f
        val oldCenter = if (oldPw > 0f) (pan + w / 2f) / oldPw else GardenMath.HEART_X
        w = width
        h = height
        ph = GardenMath.plateH(width, height)
        pw = ph * GardenMath.PLATE_ASPECT
        canScale = GardenMath.canScale(width, height, ph)
        // Short, wide windows: the plate covers the width; the sky is cropped first and a little vertical pan
        // reaches the rest. Otherwise the plate fills the height exactly (topMin == topMax).
        topMin = -GardenMath.windowTopMax(height, ph) * ph
        topMax = -GardenMath.windowTopMin(height, ph) * ph
        // A modest wander: only the part of the hillside around the heart (GardenMath.VIEW_LO … VIEW_HI).
        panMin = GardenMath.VIEW_LO * pw
        panMax = GardenMath.VIEW_HI * pw - width
        if (panMax < panMin && GardenMath.plateZoom(width, height) > 1.001f) {
            // Phone landscape (zoomed): a gentle wander, from the heart at the plate's right edge (the stream) up to
            // a quarter screen to the left.
            panMax = min(pw - width, max(GardenMath.VIEW_HI * pw - width, GardenMath.HEART_X * pw - width / 2f)).coerceAtLeast(0f)
            panMin = max(0f, min(GardenMath.VIEW_LO * pw, panMax - 0.25f * width))
        } else if (panMax < panMin) {
            val c = (GardenMath.HEART_X * pw - width / 2f).coerceIn(0f, max(0f, pw - width))
            panMin = c
            panMax = c
        }
        if (sized && oldPw > 0f) {
            // Rotation / fold: keep the same part of the hillside in the middle of the screen.
            pan = (oldCenter * pw - width / 2f).coerceIn(panMin, panMax)
            top = (-oldY0 * ph).coerceIn(topMin, topMax)
            if (canFree) {
                canSx = canSx / oldPw * pw
                canSy = canSy / oldPh * ph
                canTx = canTx / oldPw * pw
                canTy = canTy / oldPh * ph
            }
        } else {
            top = topMin
        }
        sized = true
        ensurePlaced()
    }

    /** Puts the can where he left it last time (plate coords, already on the meadow). */
    fun setCan(x: Float, y: Float) {
        canX = GardenMath.canClampX(x, y)
        canY = GardenMath.canClampY(canX, y)
    }

    fun setGarden(garden: LighterGarden, lay: GardenLayout, milestoneSeen: Int, monthOfYear: Int) {
        count = garden.count
        layout = lay
        shown = lay.n
        ang = FloatArray(lay.n)
        angV = FloatArray(lay.n)
        perkAt = FloatArray(lay.n) { -100f }
        wetAt = FloatArray(lay.n) { -100f }
        glintOf = IntArray(lay.n) { -1 }
        level = GardenMath.level(count)
        seen = milestoneSeen
        month = monthOfYear
        butterflies = GardenMath.butterflies(count)
        fireflies = min(GardenMath.fireflies(count), G_FIREFLIES)
        season = GardenMath.season(month)
        if (level > seen) {
            revealPending = true
            revealAt = if (plantMode) Float.MAX_VALUE else t + 0.9f
        } else if (seen > level) {
            // A restore with fewer flowers: let the milestones be revealed again when they return.
            seenToWrite = -1
        }
        if (calm) {
            // Still visitors: butterflies already resting on flowers.
            for (b in 0 until G_BUTTERFLIES) {
                val f = shown - 1 - b * 5
                bFlower[b] = if (f >= 0 && f < shown) f else -1
                bMode[b] = 2
            }
        }
        loaded = true
        ensurePlaced()
    }

    /**
     * Always opens on the heart of the garden (the path, bench, lantern and the first flowers; concept 1), nudged
     * (by at most a quarter screen) so the watering can is in view when it stands near; otherwise the can chip
     * shows the way. A short landscape window opens with the horizon near the top.
     */
    fun ensurePlaced() {
        if (placed || !sized || !loaded) return
        if (layout == null) return
        pan = (GardenMath.HEART_X * pw - w / 2f).coerceIn(panMin, panMax)
        val ch = canRestH()
        val cw = ch * CAN_ASPECT
        val m = 12f * dpx
        val lo = canX * pw + (1f - CAN_AX) * cw + m - w
        val hi = canX * pw - CAN_AX * cw - m
        var canInView = true
        if (lo <= hi) {
            val want = pan.coerceIn(lo, hi)
            val moved = (want - pan).coerceIn(-0.25f * w, 0.25f * w)
            pan = (pan + moved).coerceIn(panMin, panMax)
            if (pan < lo - 1f || pan > hi + 1f) canInView = false
        }
        // Zoomed phone landscape keeps its framing (horizon sliver, flowers mid-low) when the can stands below it;
        // the can chip shows the way.
        if (canInView && GardenMath.isZoomed(h, ph) && canY > GardenMath.openTop(h, ph, -1f) + h / ph - 0.012f) canInView = false
        top = -GardenMath.openTop(h, ph, if (canInView) canY else -1f) * ph
        top = top.coerceIn(topMin, topMax)
        anchorX = pan + w / 2f
        driftDir = -1f
        placed = true
    }

    /** A new time of day: cross-fades in now, or (the bunny mid-reaction) as soon as it has settled. */
    fun beginCross(img: ImageBitmap, band: Int) {
        if (bunAct || plateB != null) {
            plateNext = img
            bandNext = band
            return
        }
        plateNext = null
        bandNext = -1
        plateB = img
        bandB = band
        crossAt = t
    }

    /** The cross-fade between [bandA] and [bandB] turns day into night or night into day. */
    fun crossSwapsNight(): Boolean =
        plateB != null && (bandA == GardenMath.BAND_NIGHT) != (bandB == GardenMath.BAND_NIGHT)

    // ---- queries ------------------------------------------------------------------------------------------

    fun wantsFrames(): Boolean {
        if (!calm) return true
        if (dragging || abs(vel) > 0f || abs(velY) > 0f || animating || plantPending || revealPending) return true
        if (pan < panMin || pan > panMax || top < topMin || top > topMax) return true
        if (canHeld || canFree || canLift > 0.001f || abs(tilt) > 0.01f || canToWrite) return true
        if (bunAct) return true
        if (t - lastWetAt < 3.2f) return true
        if (plateB != null || plateNext != null || (plateAt >= 0f && t - plateAt < 0.6f) || (artAt >= 0f && t - artAt < 0.6f)) return true
        if (growAt >= 0f && t < growAt + 1.6f) return true
        if (revealStart >= 0f && t < revealStart + 3.4f) return true
        if (captionAt >= 0f && t < captionAt + captionDur + 0.2f) return true
        if (t - waterAt < 3.6f) return true
        return false
    }

    /** Water is running: the can is tipped far enough (calmMotion: it does not tip; the spout is simply over flowers). */
    fun pouring(): Boolean = if (calm) t < pourUntil else tilt < CAN_POUR_TILT * 0.72f

    fun captionAlpha(): Float {
        if (captionAt < 0f) return 0f
        val p = t - captionAt
        if (p < 0f || p > captionDur) return 0f
        return gSmooth(p / 0.6f) * gSmooth((captionDur - p) / 0.8f)
    }

    fun plateAlpha(): Float = if (plantMode || calm) 1f else if (plateAt < 0f) 0f else gSmooth((t - plateAt) / 0.5f)

    fun artAlpha(): Float = if (artAt < 0f) 0f else if (plantMode) 1f else gSmooth((t - artAt) / 0.6f)

    fun crossP(): Float = if (plateB == null) 0f else gSmooth((t - crossAt) / G_CROSSFADE)

    fun milestoneAlpha(l: Int): Float {
        if (level < l) return 0f
        if (l != revealLevel) return if (revealPending && l == level) 0f else 1f
        if (revealStart < 0f) return 0f
        return gSmooth((t - revealStart - 1.1f) / 1.6f)
    }

    // ---- the watering can (scene px = plate px; screen = scene - pan, + top) -------------------------------

    /** The can's base point now (scene px): where he left it, or where it is being carried / settling. */
    fun canBaseX(): Float = if (canFree) canSx else canX * pw

    fun canBaseY(): Float = if (canFree) canSy else canY * ph

    /** Its height (px) before the lift's 1.08: perspective from the meadow point under it. */
    fun canGroundH(): Float = GardenMath.canSizePx(canBaseY(), canScale, ph)

    /** Its height (px) standing at its resting spot. */
    fun canRestH(): Float = GardenMath.canSizePx(canY * ph, canScale, ph)

    /**
     * The rose (spout tip) in scene px for tilt [deg], written to [tip] 0, 1; the pour direction (unit) to 2, 3.
     * Mirrors [drawGardenCan]'s transform.
     */
    fun canTip(deg: Float) {
        val ch0 = canGroundH()
        val ch = ch0 * (1f + 0.08f * canLift)
        val cw = ch * CAN_ASPECT
        val dx = canBaseX()
        val dy = canBaseY() - canLift * CAN_HOVER * ch0
        val px = dx + (pivU - CAN_AX) * cw
        val py = dy + (pivV - CAN_AY) * ch
        val vx = (CAN_TIP_X - pivU) * cw
        val vy = (CAN_TIP_Y - pivV) * ch
        val a = deg * G_RAD
        val c = cos(a)
        val s = sin(a)
        val rx = vx * c - vy * s
        val ry = vx * s + vy * c
        tip[0] = px + rx
        tip[1] = py + ry
        val len = sqrt(rx * rx + ry * ry)
        tip[2] = if (len > 0f) rx / len else -1f
        tip[3] = if (len > 0f) ry / len else 0f
    }

    fun headX(lay: GardenLayout, i: Int, fh: Float, a: Float): Float {
        val k = lay.kind[i]
        val img = sArt?.flowers?.get(k)
        val fw = if (img != null) fh * img.width / img.height else fh * 0.4f
        val hx = (0.5f - FLOWER_BASE_X[k]) * fw * (if (lay.flip[i]) -1f else 1f)
        val hy = fh * (FLOWER_BASE_Y - FLOWER_HEAD_Y[k])
        val r = a * G_RAD
        return lay.x[i] * pw + hx * cos(r) + hy * sin(r)
    }

    fun headY(lay: GardenLayout, i: Int, fh: Float, a: Float): Float {
        val k = lay.kind[i]
        val img = sArt?.flowers?.get(k)
        val fw = if (img != null) fh * img.width / img.height else fh * 0.4f
        val hx = (0.5f - FLOWER_BASE_X[k]) * fw * (if (lay.flip[i]) -1f else 1f)
        val hy = fh * (FLOWER_BASE_Y - FLOWER_HEAD_Y[k])
        val r = a * G_RAD
        return lay.y[i] * ph + hx * sin(r) - hy * cos(r)
    }

    fun flowerAngle(lay: GardenLayout, i: Int): Float = lay.lean[i] + (if (i < ang.size) ang[i] else 0f)

    fun perk(i: Int): Float {
        if (i >= perkAt.size) return 1f
        val p = (t - perkAt[i]) / 0.8f
        return if (p <= 0f || p >= 1f) 1f else 1f + 0.06f * sin(p * 3.1415927f)
    }

    fun flowerVisible(lay: GardenLayout, i: Int): Boolean {
        if (plantPending && i == count - 1) return false
        if (plantIndex == i && (growAt < 0f || t < growAt)) return false
        return true
    }

    // ---- interaction ---------------------------------------------------------------------------------------

    fun dragStart() {
        dragging = true
        vel = 0f
        velY = 0f
        animating = false
        driftVel = 0f
        lastTouch = t
    }

    fun dragBy(dx: Float, dy: Float, fx: Float, fy: Float) {
        val out = (pan <= panMin && dx > 0f) || (pan >= panMax && dx < 0f)
        pan = (pan - if (out) dx * 0.35f else dx).coerceIn(panMin - 0.22f * w, panMax + 0.22f * w)
        if (topMax > topMin) {
            // A little vertical pan when the plate is taller than the window (phone landscape).
            val outY = (top >= topMax && dy > 0f) || (top <= topMin && dy < 0f)
            top = (top + if (outY) dy * 0.35f else dy).coerceIn(topMin - 0.12f * h, topMax + 0.12f * h)
        }
        lastTouch = t
        if (!calm) brush(fx, fy, dx)
    }

    fun dragEnd(vx: Float, vy: Float) {
        dragging = false
        val cap = 5200f * dpx / 2.625f
        vel = (-vx).coerceIn(-cap, cap)
        if (abs(vel) < 30f) vel = 0f
        velY = if (topMax > topMin) vy.coerceIn(-cap, cap) else 0f
        if (abs(velY) < 30f) velY = 0f
        lastTouch = t
        driftDir = if (pan < (panMin + panMax) / 2f) 1f else -1f
    }

    private fun brush(fx: Float, fy: Float, dx: Float) {
        val lay = layout ?: return
        val r = 48f * dpx
        val dxDp = dx / dpx
        for (i in 0 until shown) {
            val bx = lay.x[i] * pw - pan
            if (bx < fx - r - 40f * dpx || bx > fx + r + 40f * dpx) continue
            val by = lay.y[i] * ph + top
            val fh = lay.h[i] * ph
            val ddx = fx - bx
            val ddy = if (fy > by) fy - by else if (fy < by - fh) by - fh - fy else 0f
            val d = sqrt(ddx * ddx + ddy * ddy)
            if (d >= r) continue
            val s = 1f - d / r
            val push = dxDp * 9f * s
            angV[i] += push
            if (abs(push) > 70f && s > 0.45f && t > petalCool && rnd.nextFloat() < 0.22f) {
                val a = flowerAngle(lay, i)
                releasePetal(headX(lay, i, fh, a) - pan, headY(lay, i, fh, a) + top, if (dx > 0f) 1f else -1f)
            }
        }
        for (b in 0 until butterflies) {
            if (bMode[b] != 2 && bMode[b] != 1) continue
            val ex = bX[b] - pan - fx
            val ey = bY[b] + top - fy
            if (ex * ex + ey * ey < (80f * dpx) * (80f * dpx)) liftOff(b)
        }
    }

    private fun releasePetal(x: Float, y: Float, dir: Float) {
        for (k in 0 until G_PETALS) {
            if (t - pAt[k] < 3f) continue
            pAt[k] = t
            pX[k] = x
            pY[k] = y
            pVx[k] = dir * (70f + 50f * rnd.nextFloat()) * dpx
            pVy[k] = -(20f + 30f * rnd.nextFloat()) * dpx
            pR[k] = rnd.nextFloat() * 360f
            petalCool = t + 0.25f
            return
        }
    }

    private fun liftOff(b: Int) {
        bFromX[b] = bX[b]
        bFromY[b] = bY[b]
        bMode[b] = 3
        bAt[b] = t
    }

    /** A short pour from where the can stands (a tap on it, or TalkBack's "Water the garden"). */
    fun water(): Boolean {
        if (t - waterAt < 3.2f || canHeld) return false
        waterAt = t
        perked = false
        lastTouch = t
        return true
    }

    /**
     * Is screen point ([x], [y]) on the can? 2: on the drawn can; 1: in the invisible grab margin around it (at
     * least 72 dp across, 14 dp beyond the can); 0: no.
     */
    fun canHit(x: Float, y: Float): Int {
        if (!placed || lArt == null) return 0
        val ch0 = canGroundH()
        val ch = ch0 * (1f + 0.08f * canLift)
        val cw = ch * CAN_ASPECT
        val left = canBaseX() - pan - CAN_AX * cw
        val topY = canBaseY() + top - canLift * CAN_HOVER * ch0 - CAN_AY * ch
        val cx = left + 0.5f * cw
        val cy = topY + 0.5f * ch
        val ex = abs(x - cx)
        val ey = abs(y - cy)
        if (ex < 0.5f * cw && ey < 0.42f * ch) return 2
        val hw = max(0.5f * cw + 14f * dpx, 36f * dpx)
        val hh = max(0.5f * ch + 14f * dpx, 36f * dpx)
        return if (ex < hw && ey < hh) 1 else 0
    }

    /** The finger came down on the can: from now on it sits under the finger, held at that very point. */
    fun pickUp(fx: Float, fy: Float) {
        if (!canFree) {
            canSx = canX * pw
            canSy = canY * ph
        }
        val ch0 = canGroundH()
        val ch = ch0 * (1f + 0.08f * canLift)
        val cw = ch * CAN_ASPECT
        val left = canSx - pan - CAN_AX * cw
        val topY = canSy + top - canLift * CAN_HOVER * ch0 - CAN_AY * ch
        grabU = if (cw > 0f) (fx - left) / cw else 0.5f
        grabV = if (ch > 0f) (fy - topY) / ch else 0.5f
        canFree = true
        canHeld = true
        canLifted = false
        canVx = 0f
        fingerX = fx
        fingerY = fy
        placeCarried()
        prevSx = canSx - pan
        waterAt = -100f
        perked = true
        animating = false
        vel = 0f
        velY = 0f
        driftVel = 0f
        lastTouch = t
    }

    /** It moved past the touch slop, or he held still on it: it lifts into his hand (and may pour). */
    fun liftCan() {
        if (canHeld) canLifted = true
    }

    /** The finger moved: the can is placed under it at once (drawn in this frame, no easing). */
    fun carryTo(fx: Float, fy: Float) {
        fingerX = fx
        fingerY = fy
        lastTouch = t
        if (canHeld) placeCarried()
    }

    /**
     * Puts the carried can's base where the grabbed point of the drawn can (lifted, perspective-sized) lands
     * exactly on the finger. Mirrors [drawGardenCan]: left = base - AX * cw, top = base - lift * hover * ground - AY * ch.
     */
    fun placeCarried() {
        if (ph <= 0f) return
        val by = GardenMath.canCarryBaseY(fingerY - top, grabV, canLift, CAN_AY, CAN_HOVER, canScale, ph)
        val cw = GardenMath.canSizePx(by, canScale, ph) * (1f + 0.08f * canLift) * CAN_ASPECT
        val bx = fingerX + pan - (grabU - CAN_AX) * cw
        canSx = bx
        canSy = by
        canTx = bx
        canTy = by
    }

    /** A tap on the can (no drag): it goes back exactly where it stood (it never left the finger's few pixels). */
    fun putBack() {
        if (!canHeld) return
        canHeld = false
        canLifted = false
        canTx = canX * pw
        canTy = canY * ph
        lastTouch = t
    }

    /** Let go: the can settles on the nearest meadow spot under it, and stays there (persisted by the screen). */
    fun letGo() {
        if (!canHeld) return
        canHeld = false
        canLifted = false
        val x = if (pw > 0f) canTx / pw else canX
        val y = if (ph > 0f) canTy / ph else canY
        canX = GardenMath.canClampX(x, y)
        canY = GardenMath.canClampY(canX, y)
        canTx = canX * pw
        canTy = canY * ph
        if (calm) {
            canFree = false
            canLift = 0f
        }
        canToWrite = true
        lastTouch = t
    }

    /** The can chip: glide the meadow to where the can stands. */
    fun bringCan() {
        val ch = canRestH()
        val tx = canX * pw + (0.5f - CAN_AX) * ch * CAN_ASPECT - w / 2f
        val ty = -GardenMath.openTop(h, ph, canY) * ph
        animatePan(tx, ty, 1.1f)
        lastTouch = t
    }

    /** The flower whose head is nearest a tap (front flowers preferred), or -1. */
    fun flowerAt(x: Float, y: Float): Int {
        val lay = layout ?: return -1
        var best = -1
        var bestScore = Float.MAX_VALUE
        for (i in 0 until shown) {
            if (!flowerVisible(lay, i)) continue
            val fh = lay.h[i] * ph
            val a = flowerAngle(lay, i)
            val hx = headX(lay, i, fh, a) - pan
            if (abs(hx - x) > 80f * dpx + fh * 0.3f) continue
            val hy = headY(lay, i, fh, a) + top
            val ex = hx - x
            val ey = hy - y
            val d = sqrt(ex * ex + ey * ey)
            val r = 32f * dpx + 0.12f * fh
            if (d > r) continue
            val score = d / r - 0.35f * GardenMath.depth(lay.x[i], lay.y[i])
            if (score < bestScore) {
                bestScore = score
                best = i
            }
        }
        return best
    }

    // ---- the step --------------------------------------------------------------------------------------------

    fun frame(now: Long) {
        val dt = if (lastNanos < 0L) 1f / 60f else ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
        lastNanos = now
        t += dt
        if (!sized) return
        ensurePlaced()
        sequences()
        stepPan(dt)
        stepFlowers(dt)
        stepCan(dt)
        stepBunny(dt)
        stepWater()
        if (!calm) {
            stepButterflies(dt)
            stepSparrow()
            stepParticles(dt)
        }
        if (plateB != null && t - crossAt >= G_CROSSFADE) {
            // Day <-> night: a bunny that hopped away this visit has gone home (it faded out where it was and in at
            // its spot for the new hour; see bunnyFrame), so it never cross-fades into a second bunny of itself.
            if (crossSwapsNight() && !bunAct) {
                bunMoved = false
                bunFace = 1f
            }
            plateA = plateB
            bandA = bandB
            plateB = null
            bandB = -1
        }
        val next = plateNext
        if (next != null && plateB == null && !bunAct) {
            if (bandNext != bandA) {
                beginCross(next, bandNext)
            } else {
                plateNext = null
                bandNext = -1
            }
        }
    }

    /** Glides to pan [target] and, in a short landscape window, window top [targetTop] (px, <= 0). */
    private fun animatePan(target: Float, targetTop: Float, seconds: Float) {
        val to = target.coerceIn(panMin, panMax)
        val toTop = targetTop.coerceIn(topMin, topMax)
        if (calm || seconds <= 0f) {
            pan = to
            top = toTop
            animating = false
            return
        }
        animFrom = pan
        animTo = to
        animTopFrom = top
        animTopTo = toTop
        animAt = t
        animDur = seconds
        animating = true
        vel = 0f
        velY = 0f
    }

    /** The window top (px) that shows plate y [y] (a base point, with the flower or piece above it) comfortably. */
    private fun topToShow(y: Float, above: Float): Float {
        if (topMax <= topMin) return top
        val by = y * ph + top
        val hy = (y - above) * ph + top
        var to = top
        if (by > h - 0.06f * h) to = top - (by - 0.94f * h)
        if (hy < 0.22f * h) to = top + (0.22f * h - hy)
        return to.coerceIn(topMin, topMax)
    }

    private fun caption(text: String, at: Float, seconds: Float) {
        captionText = text
        captionAt = at
        captionDur = seconds
    }

    private fun sequences() {
        val lay = layout
        if (plantPending && lay != null && loaded && placed) {
            plantPending = false
            val i = count - 1
            if (i in 0 until lay.n) {
                plantIndex = i
                val fx = lay.x[i] * pw
                val wantTop = topToShow(lay.y[i], lay.h[i])
                val inView = fx > pan + 0.14f * w && fx < pan + 0.86f * w && abs(wantTop - top) < 1f
                if (!inView) animatePan(fx - w / 2f, wantTop, 1.4f)
                growAt = t + if (calm) 0.3f else if (inView) 0.6f else 1.25f
            } else {
                growAt = t
            }
            caption("A new flower for today.", growAt + 0.9f, 3.4f)
            if (revealPending) revealAt = growAt + 4.8f
        }
        if (revealPending && !plantPending && t >= revealAt && lay != null) {
            revealPending = false
            revealLevel = level
            revealStart = t
            val fx = when (level) {
                GardenMath.LEVEL_PATH -> GardenMath.STONE_X[5]
                GardenMath.LEVEL_LANTERN -> GardenMath.LANTERN_X
                GardenMath.LEVEL_TREE -> GardenMath.BENCH_X
                else -> GardenMath.BIRDBATH_X
            }
            val fy = when (level) {
                GardenMath.LEVEL_PATH -> GardenMath.STONE_Y[5]
                GardenMath.LEVEL_LANTERN -> GardenMath.LANTERN_Y
                GardenMath.LEVEL_TREE -> GardenMath.BENCH_Y
                else -> GardenMath.BIRDBATH_Y
            }
            val above = when (level) {
                GardenMath.LEVEL_LANTERN -> GardenMath.lanternH()
                GardenMath.LEVEL_TREE -> 0.3f
                GardenMath.LEVEL_BIRDBATH -> GardenMath.birdbathH()
                else -> 0.05f
            }
            animatePan(fx * pw - w / 2f, topToShow(fy, above), 1.3f)
            caption(GardenMath.milestoneCaption(level), t + 1.3f, 3.5f)
            seenToWrite = level
        }
    }

    private fun stepPan(dt: Float) {
        if (animating) {
            val p = (t - animAt) / animDur
            if (p >= 1f) {
                pan = animTo
                top = animTopTo
                animating = false
            } else {
                pan = gLerp(animFrom, animTo, gSmooth(p))
                top = gLerp(animTopFrom, animTopTo, gSmooth(p))
            }
            lastTouch = t
            return
        }
        if (canHeld) {
            // Carrying the can to the screen's edge walks the meadow along with it.
            if (!canLifted) return
            val edge = 44f * dpx
            var dir = 0f
            if (fingerX < edge) dir = -(1f - fingerX / edge) else if (fingerX > w - edge) dir = (fingerX - (w - edge)) / edge
            if (dir != 0f) pan = (pan + dir * 0.4f * w * dt).coerceIn(panMin, panMax)
            if (topMax > topMin) {
                // A plate taller than the window: the top / bottom edge walks it up and down too.
                var dirY = 0f
                if (fingerY < 1.6f * edge) dirY = 1f - fingerY / (1.6f * edge) else if (fingerY > h - edge) dirY = -(fingerY - (h - edge)) / edge
                if (dirY != 0f) top = (top + dirY * 0.4f * h * dt).coerceIn(topMin, topMax)
            }
            return
        }
        if (dragging) return
        stepPanY(dt)
        if (pan < panMin || pan > panMax) {
            val bound = pan.coerceIn(panMin, panMax)
            vel *= exp(-dt * 18f)
            pan += vel * dt
            pan += (bound - pan) * (1f - exp(-dt * 11f))
            if (abs(bound - pan) < 0.5f && abs(vel) < 20f) {
                pan = bound
                vel = 0f
            }
            return
        }
        if (vel != 0f) {
            pan += vel * dt
            vel *= exp(-dt * 3.4f)
            if (abs(vel) < 6f) vel = 0f
            return
        }
        if (!calm && !cardOpen && panMax - panMin > 1f && t - lastTouch > G_DRIFT_IDLE) {
            val edge = min(pan - panMin, panMax - pan)
            val f = (edge / (0.35f * w)).coerceIn(0.06f, 1f)
            val target = driftDir * (w / 25f) * f
            driftVel += (target - driftVel) * min(1f, dt * 0.8f)
            pan = (pan + driftVel * dt).coerceIn(panMin, panMax)
            if (driftDir > 0f && pan >= panMax - 0.5f) driftDir = -1f
            if (driftDir < 0f && pan <= panMin + 0.5f) driftDir = 1f
        } else {
            driftVel = 0f
        }
    }

    /** The vertical part of a fling / edge spring (only when the plate is taller than the window). */
    private fun stepPanY(dt: Float) {
        if (topMax <= topMin) {
            top = topMin
            velY = 0f
            return
        }
        if (top < topMin || top > topMax) {
            val bound = top.coerceIn(topMin, topMax)
            velY *= exp(-dt * 18f)
            top += velY * dt
            top += (bound - top) * (1f - exp(-dt * 11f))
            if (abs(bound - top) < 0.5f && abs(velY) < 20f) {
                top = bound
                velY = 0f
            }
            return
        }
        if (velY != 0f) {
            top += velY * dt
            velY *= exp(-dt * 3.4f)
            if (abs(velY) < 6f) velY = 0f
        }
    }

    // ---- the can: carried exactly under the finger, tipped over flowers, settling where it is left -----------

    private fun stepCan(dt: Float) {
        val lay = layout
        val tapP = t - waterAt
        val tapPour = tapP >= 0f && tapP < 2.6f
        val liftTarget = if (canHeld && canLifted) 1f else if (tapPour && !calm) CAN_TAP_LIFT else 0f
        canLift = if (calm) liftTarget else canLift + (liftTarget - canLift) * (1f - exp(-dt * 12f))
        if (abs(canLift - liftTarget) < 0.002f) canLift = liftTarget
        if (canHeld) {
            // Under the finger, this frame (the lift and the edge walk change where its base must be).
            placeCarried()
            // Its speed across the screen (not the meadow: an edge walk under a still finger does not swing it).
            val v = if (dt > 0f) (canSx - pan - prevSx) / dt else 0f
            canVx = if (calm) 0f else canVx + (v - canVx) * (1f - exp(-dt * 10f))
        } else if (canFree) {
            // Let go: it settles softly onto the grass (no jump: it starts from where it was drawn).
            if (calm) {
                canVx = 0f
                canSx = canTx
                canSy = canTy
            } else {
                val f = 1f - exp(-dt * 13f)
                canSx += (canTx - canSx) * f
                canSy += (canTy - canSy) * f
                canVx = 0f
            }
        }
        prevSx = canSx - pan
        // It tips about the hand while carried, about its handle otherwise (switched only while it hangs straight).
        val wantU = if (canHeld && canLifted) grabU else CAN_PIVOT_X
        val wantV = if (canHeld && canLifted) grabV else CAN_PIVOT_Y
        if (abs(tilt + swing) < 0.05f) {
            pivU = wantU
            pivV = wantV
        }
        if (canFree && !canHeld && canLift <= 0.002f &&
            abs(canSx - canTx) < 0.6f && abs(canSy - canTy) < 0.6f
        ) {
            canFree = false
            canVx = 0f
        }
        // Over flowers? (the untipped spout, so tipping never flickers it on and off)
        if (canHeld && canLifted && lay != null && (streamScan(lay, false) || bunnyUnderSpout())) pourUntil = t + 0.25f
        val wantPour = if (canHeld) t < pourUntil else tapP >= 0.2f && tapP < 2.1f
        if (calm && !canHeld && tapPour) pourUntil = t + 0.1f
        // Tip (and the gentle swing of a can carried by its handle).
        val target = if (wantPour) CAN_POUR_TILT + 1.5f * sin(t * 7f) else 0f
        if (calm) {
            tilt = 0f
            swing = 0f
        } else {
            tilt += (target - tilt) * (1f - exp(-dt * 7f))
            if (abs(tilt) < 0.01f && target == 0f) tilt = 0f
            val sw = if (canHeld && canLifted) (canVx / (dpx * 60f)).coerceIn(-9f, 9f) else 0f
            swing += (sw - swing) * (1f - exp(-dt * 6f))
            if (abs(swing) < 0.01f && sw == 0f) swing = 0f
        }
        // Water: the stream's drops, and the flowers under it perk up and glisten, a few at a time.
        if (lay != null && pouring()) streamScan(lay, true)
        if (!calm && tilt < CAN_POUR_TILT * 0.72f) {
            emitAcc += dt * 40f
            while (emitAcc >= 1f) {
                emitAcc -= 1f
                emitDrop()
            }
        } else {
            emitAcc = 0f
        }
        // The chip shows when the can is off screen.
        val ch = canGroundH()
        val cw = ch * CAN_ASPECT
        val sx = canBaseX() - pan
        val sy = canBaseY() + top
        canAway = !canFree && (sx + (1f - CAN_AX) * cw < 0f || sx - CAN_AX * cw > w || sy < 0.12f * h || sy - ch > h)
        canAwayLeft = sx < w / 2f
    }

    /**
     * Flowers under the stream. With [wet] false: is any flower head near the spout? With [wet] true: they perk
     * up and glisten (each at most every 1.6 s, one every 0.12 s, so a few at a time).
     */
    private fun streamScan(lay: GardenLayout, wet: Boolean): Boolean {
        canTip(if (wet) tilt + swing else 0f)
        val ch = canGroundH()
        val cw = ch * CAN_ASPECT
        val zx = tip[0] - (if (wet) 0.12f else 0.3f) * cw
        val zr = (if (wet) 0.42f else 0.6f) * cw
        val y0 = tip[1] - 0.25f * ch
        val y1 = tip[1] + 3.2f * ch
        var found = false
        for (i in 0 until shown) {
            val fhApprox = lay.h[i] * ph
            // A quick test on the stem's base: the head can lean ~0.5 of the flower's height off it (lean + sway).
            if (abs(lay.x[i] * pw - zx) > zr + 0.6f * fhApprox) continue
            if (!flowerVisible(lay, i)) continue
            val a = flowerAngle(lay, i)
            val hx = headX(lay, i, fhApprox, a)
            if (abs(hx - zx) > zr + 0.12f * fhApprox) continue
            val hy = headY(lay, i, fhApprox, a)
            if (hy < y0 || hy > y1) continue
            found = true
            if (!wet) return true
            if (t < nextWetAt) return true
            if (i < wetAt.size && t - wetAt[i] > 1.6f) {
                wetAt[i] = t
                if (!calm && i < perkAt.size) perkAt[i] = t
                glisten(i)
                nextWetAt = t + 0.12f
                // A butterfly resting there lifts off from the shower.
                if (!calm) for (b in 0 until butterflies) if (bFlower[b] == i && (bMode[b] == 1 || bMode[b] == 2)) liftOff(b)
            }
        }
        return found
    }

    private fun glisten(i: Int) {
        if (i < 0 || i >= glintOf.size) return
        val g = ggNext
        ggNext = (ggNext + 1) % G_GLINT_GROUPS
        val old = ggFlower[g]
        if (old >= 0 && old < glintOf.size && glintOf[old] == g) glintOf[old] = -1
        ggFlower[g] = i
        ggAt[g] = t
        ggN[g] = if (rnd.nextFloat() < 0.4f) 3 else 2
        for (d in 0 until G_GLINT_PER) {
            val k = g * G_GLINT_PER + d
            ggDx[k] = (rnd.nextFloat() - 0.5f) * 0.5f
            ggDy[k] = (rnd.nextFloat() - 0.5f) * 0.35f
            ggS[k] = 0.7f + 0.6f * rnd.nextFloat()
        }
        glintOf[i] = g
        lastWetAt = t
    }

    /** One drop from the rose, along the spout with a little spread, on a short arc (pooled, nothing allocated). */
    private fun emitDrop() {
        canTip(tilt + swing)
        val k = pdNext
        pdNext = (pdNext + 1) % G_POUR
        val ch = canGroundH()
        val s = (ch / (80f * dpx)).coerceIn(0.45f, 1.6f)
        val spread = (rnd.nextFloat() - 0.5f) * 0.45f
        val c = cos(spread)
        val sn = sin(spread)
        val dx = tip[2] * c - tip[3] * sn
        val dy = tip[2] * sn + tip[3] * c
        val speed = (70f + 60f * rnd.nextFloat()) * dpx * s
        val across = (rnd.nextFloat() - 0.5f) * 0.07f * ch
        pdAt[k] = t
        pdHit[k] = false
        pdX[k] = tip[0] - tip[3] * across
        pdY[k] = tip[1] + tip[2] * across
        pdVx[k] = dx * speed
        pdVy[k] = dy * speed
        pdG[k] = 620f * dpx * s
        pdS[k] = (0.75f + 0.5f * rnd.nextFloat()) * s
    }

    private fun stepFlowers(dt: Float) {
        if (calm) return
        val lay = layout ?: return
        val k = 55f
        val c = 3.6f
        for (i in 0 until shown) {
            val ph1 = lay.phase[i]
            val breeze = 2f * sin(t * 0.9f + ph1) * (0.65f + 0.35f * sin(t * 0.23f + ph1 * 1.7f)) +
                0.7f * sin(t * 0.47f - lay.x[i] * 9f)
            var a = ang[i]
            var v = angV[i]
            v += (-k * (a - breeze) - c * v) * dt
            a += v * dt
            if (a > 18f) {
                a = 18f
                if (v > 0f) v = 0f
            } else if (a < -18f) {
                a = -18f
                if (v < 0f) v = 0f
            }
            ang[i] = a
            angV[i] = v
        }
    }

    /** After a tap pour: the visible flowers perk up in a wave from the can; the ~10 nearest it glisten. */
    private fun stepWater() {
        if (perked) return
        val p = t - waterAt
        if (p < (if (calm) 0.15f else 1.6f)) return
        perked = true
        val lay = layout ?: return
        val cx = canX * pw
        val cy = canY * ph
        var visible = 0
        for (i in 0 until shown) {
            val sx = lay.x[i] * pw - pan
            val sy = lay.y[i] * ph + top
            if (sx < -20f * dpx || sx > w + 20f * dpx || sy < 0f || sy - lay.h[i] * ph > h || !flowerVisible(lay, i)) continue
            visible++
            if (!calm) {
                val ex = lay.x[i] * pw - cx
                val ey = lay.y[i] * ph - cy
                perkAt[i] = t + 0.6f * gClamp(sqrt(ex * ex + ey * ey) / w)
            }
        }
        val n = min(visible, 10)
        for (k in 0 until n) {
            var best = -1
            var bestD = Float.MAX_VALUE
            for (i in 0 until shown) {
                val sx = lay.x[i] * pw - pan
                val sy = lay.y[i] * ph + top
                if (sx < 0f || sx > w || sy < 0f || sy - lay.h[i] * ph > h || !flowerVisible(lay, i)) continue
                val g = glintOf[i]
                if (g >= 0 && ggFlower[g] == i && ggAt[g] >= t) continue
                val ex = lay.x[i] * pw - cx
                val ey = lay.y[i] * ph - cy
                val d = ex * ex + ey * ey
                if (d < bestD) {
                    bestD = d
                    best = i
                }
            }
            if (best < 0) break
            if (best < wetAt.size) wetAt[best] = t
            glisten(best)
        }
    }

    // ---- the bunny: watered, it hops to a dry spot nearby (v3.5.1) -------------------------------------------

    /** Its night spot while it has not moved (by the bench, by the lantern, else beside the first flower) into [bnNX], [bnNY]. */
    private fun sleepHome(): Boolean {
        val lay = layout
        if (level >= GardenMath.LEVEL_LANTERN) {
            bnNX = GardenMath.sleepX(level)
            bnNY = GardenMath.sleepY(level)
        } else if (lay != null && lay.n > 0) {
            bnNX = lay.x[0] + 0.035f
            bnNY = lay.y[0] + 0.004f
        } else {
            return false
        }
        return true
    }

    /** The painted body of the resting pose ([nightPose]: asleep) into [bunRect] (scene px); its spot into [bunHitX], [bunHitY]. */
    private fun bunnyBounds(nightPose: Boolean): Boolean {
        val art = lArt ?: return false
        var x = bunX
        var y = bunY
        if (!bunMoved) {
            if (nightPose) {
                if (!sleepHome()) return false
                x = bnNX
                y = bnNY
            } else {
                x = GardenMath.BUNNY_X
                y = GardenMath.BUNNY_Y
            }
        }
        val img = if (nightPose) art.bunnySleep else art.bunnySit
        val bh = (if (nightPose) GardenMath.sleepH(y) else GardenMath.bunnyH(y)) * ph
        val bw = bh * img.width / img.height
        val ax = if (nightPose) 0.55f else 0.5f
        val ay = if (nightPose) 0.95f else 0.97f
        val cx = x * pw + (0.5f - ax) * bw * bunFace
        val bottom = y * ph + (1f - ay) * bh
        bunRect[0] = cx - 0.42f * bw
        bunRect[1] = bottom - 0.9f * bh
        bunRect[2] = cx + 0.42f * bw
        bunRect[3] = bottom
        bunHitX = x
        bunHitY = y
        return true
    }

    /** Does the spout's stream zone (the untipped one of [streamScan]) reach [bunRect]? */
    private fun spoutOverBunny(): Boolean {
        canTip(0f)
        val ch = canGroundH()
        val cw = ch * CAN_ASPECT
        val zx = tip[0] - 0.3f * cw
        val zr = 0.6f * cw
        val y0 = tip[1] - 0.25f * ch
        val y1 = tip[1] + 3.2f * ch
        return zx + zr > bunRect[0] && zx - zr < bunRect[2] && y1 > bunRect[1] && y0 < bunRect[3]
    }

    /** The carried can is over the resting bunny (so it pours there even with no flower under it). */
    private fun bunnyUnderSpout(): Boolean {
        if (bunAct || count < 14 || lArt == null || !placed) return false
        if (!bunnyBounds(night > 0.5f)) return false
        return spoutOverBunny()
    }

    /** A few drops landing on its painted body (calmMotion: the pour over it a moment) wake it; a short cooldown after. */
    private fun stepBunny(dt: Float) {
        if (bunAct) {
            if (t - bunAt >= bunLen) {
                bunAct = false
                bunMoved = true
                bunX = bunToX
                bunY = bunToY
                bunFace = bunFaceTo
                bunCool = t + 0.8f
                bunWet = 0f
            }
            return
        }
        if (bunWet > 0f) bunWet = max(0f, bunWet - dt * 2.5f)
        if (count < 14 || lArt == null || !placed || t < bunCool || plateB != null || plateNext != null) return
        val nightPose = night > 0.5f
        if (calm) {
            if (!pouring() || !bunnyBounds(nightPose)) return
            if (spoutOverBunny()) bunWet += dt * 12f
        } else {
            var any = false
            for (k in 0 until G_POUR) {
                if (!pdHit[k] && t - pdAt[k] <= G_POUR_LIFE) {
                    any = true
                    break
                }
            }
            if (!any || !bunnyBounds(nightPose)) return
            for (k in 0 until G_POUR) {
                if (pdHit[k]) continue
                val age = t - pdAt[k]
                if (age < 0.05f || age > G_POUR_LIFE) continue
                if (pdVy[k] + pdG[k] * age <= 0f) continue
                val x = pdX[k] + pdVx[k] * age
                val y = pdY[k] + pdVy[k] * age + 0.5f * pdG[k] * age * age
                if (x > bunRect[0] && x < bunRect[2] && y > bunRect[1] && y < bunRect[3]) {
                    pdHit[k] = true
                    bunWet += 1f
                }
            }
        }
        if (bunWet >= 3f) wakeBunny(nightPose)
    }

    /** Off to a dry spot away from the can (none: it stays, and may be watered again in a little while). */
    private fun wakeBunny(nightPose: Boolean) {
        bunWet = 0f
        val fx = bunHitX
        val fy = bunHitY
        canTip(0f)
        val wx = if (pw > 0f) tip[0] / pw else fx
        val wy = if (ph > 0f) canBaseY() / ph else fy
        val ax = if (pw > 0f) canBaseX() / pw else -1f
        val ay = if (ph > 0f) canBaseY() / ph else -1f
        val found = GardenMath.bunnyDrySpot(fx, fy, wx, wy, layout, shown, ax, ay, bunSeed, bunSpot)
        bunSeed++
        if (!found) {
            bunCool = t + 2f
            return
        }
        bunFromX = fx
        bunFromY = fy
        bunToX = bunSpot[0]
        bunToY = bunSpot[1]
        val dx = bunToX - fx
        val dy = bunToY - fy
        bunHops = GardenMath.bunnyHops(sqrt(dx * dx + dy * dy))
        bunFaceFrom = bunFace
        bunFaceTo = if (dx < 0f) 1f else -1f
        bunNightAct = nightPose
        bunLen = GardenMath.bunnyReactionLength(nightPose, bunHops, calm)
        bunAt = t
        bunAct = true
        // Breathing fades as it wakes and comes back as it lies down again.
        bunBreathAt = t + bunLen - (if (nightPose && !calm) GardenMath.BUNNY_LIE_AT else 0f)
    }

    /** This frame's pose and spot for the draw. */
    private fun bunnyFrame() {
        bnOn = count >= 14 && lArt != null && layout != null
        if (!bnOn) return
        bnNightOk = sleepHome()
        if (bunAct) {
            GardenMath.bunnyPose(t - bunAt, bunNightAct, bunHops, calm, bunPose)
            val f = bunPose[GardenMath.POSE_PATH]
            bnX = gLerp(bunFromX, bunToX, f)
            bnY = gLerp(bunFromY, bunToY, f)
            bnSplit = false
            bnFaceA = bunFaceFrom
            bnFaceB = bunFaceTo
            bnTurn = if (bunFaceFrom == bunFaceTo) 0f else bunPose[GardenMath.POSE_TURN]
        } else {
            GardenMath.bunnyRestPose(bunPose)
            bnFaceA = bunFace
            bnFaceB = bunFace
            bnFaceN = bunFace
            bnTurn = 0f
            if (bunMoved && crossSwapsNight()) {
                // Day <-> night after it hopped away: the old pose fades out where it is, the new one in at its own
                // spot (one after the other, like the bunny that has not moved), then it is home (see frame()).
                bnSplit = true
                if (bandA == GardenMath.BAND_NIGHT) {
                    bnNX = bunX
                    bnNY = bunY
                    bnNightOk = true
                    bnX = GardenMath.BUNNY_X
                    bnY = GardenMath.BUNNY_Y
                    bnFaceA = 1f
                    bnFaceB = 1f
                } else {
                    bnX = bunX
                    bnY = bunY
                    bnFaceN = 1f
                }
            } else if (bunMoved) {
                bnX = bunX
                bnY = bunY
                bnSplit = false
            } else {
                bnX = GardenMath.BUNNY_X
                bnY = GardenMath.BUNNY_Y
                bnSplit = true
            }
        }
        bnBreath = if (t < bunBreathAt) 1f - gSmooth((t - bunAt) / 0.35f) else gSmooth((t - bunBreathAt) / 1.2f)
    }

    private fun wanderX(b: Int): Float =
        anchorX + w * (0.34f * sin(t * 0.13f * (1f + 0.17f * b) + b * 1.9f) + 0.1f * sin(t * 0.41f + b * 0.7f) +
            0.012f * sin(t * 2.3f + b))

    private fun wanderY(b: Int): Float =
        ph * (0.62f + 0.13f * sin(t * 0.17f * (1f + 0.11f * b) + b * 2.3f) + 0.04f * sin(t * 0.53f + b) +
            0.008f * sin(t * 3.1f + b * 1.3f))

    private fun stepButterflies(dt: Float) {
        anchorX += (pan + w / 2f - anchorX) * (1f - exp(-dt / 3f))
        val lay = layout ?: return
        bReady = true
        for (b in 0 until butterflies) {
            val oldX = bX[b]
            val oldY = bY[b]
            when (bMode[b]) {
                0 -> {
                    bX[b] = wanderX(b)
                    bY[b] = wanderY(b)
                    if (t > bNext[b] && night < 0.5f) {
                        val f = pickFlower(lay, bX[b], bY[b], b)
                        if (f >= 0) {
                            bFlower[b] = f
                            bFromX[b] = bX[b]
                            bFromY[b] = bY[b]
                            bMode[b] = 1
                            bAt[b] = t
                        } else {
                            bNext[b] = t + 4f
                        }
                    }
                }
                1 -> {
                    val f = bFlower[b]
                    val fh = lay.h[f] * ph * perk(f)
                    val a = flowerAngle(lay, f)
                    val p = (t - bAt[b]) / 1.8f
                    val e = gSmooth(p)
                    bX[b] = gLerp(bFromX[b], headX(lay, f, fh, a), e)
                    bY[b] = gLerp(bFromY[b], headY(lay, f, fh, a), e) - gBell(p) * 0.04f * ph
                    if (p >= 1f) {
                        bMode[b] = 2
                        bAt[b] = t
                        bUntil[b] = t + 2f + 2f * rnd.nextFloat()
                    }
                }
                2 -> {
                    val f = bFlower[b]
                    val fh = lay.h[f] * ph * perk(f)
                    val a = flowerAngle(lay, f)
                    bX[b] = headX(lay, f, fh, a)
                    bY[b] = headY(lay, f, fh, a)
                    if (t > bUntil[b] || night > 0.5f) liftOff(b)
                }
                else -> {
                    val p = (t - bAt[b]) / 1.8f
                    val e = gSmooth(p)
                    bX[b] = gLerp(bFromX[b], wanderX(b), e)
                    bY[b] = gLerp(bFromY[b], wanderY(b), e) - gBell(p) * 0.05f * ph
                    if (p >= 1f) {
                        bMode[b] = 0
                        bFlower[b] = -1
                        bNext[b] = t + 7f + 8f * rnd.nextFloat()
                    }
                }
            }
            // Face the way it flies (top view: the head points "up" in the sprite); flap unless resting.
            val mx = bX[b] - oldX
            val my = bY[b] - oldY
            if (bMode[b] != 2 && mx * mx + my * my > 0.04f) {
                val target = (kotlin.math.atan2(mx, -my) / G_RAD)
                var d = target - bHead[b]
                while (d > 180f) d -= 360f
                while (d < -180f) d += 360f
                bHead[b] += d * min(1f, dt * 5f)
            }
            bWing[b] = if (bMode[b] == 2) {
                0.62f + 0.38f * (0.5f + 0.5f * cos(t * 2.1f + b * 1.7f))
            } else {
                0.3f + 0.7f * abs(cos(t * 10.5f + b * 2.1f))
            }
        }
    }

    private fun pickFlower(lay: GardenLayout, x: Float, y: Float, self: Int): Int {
        var best = -1
        var bestD = Float.MAX_VALUE
        for (i in 0 until shown) {
            val sx = lay.x[i] * pw - pan
            if (sx < 0.12f * w || sx > 0.88f * w || !flowerVisible(lay, i)) continue
            var taken = false
            for (o in 0 until butterflies) if (o != self && bFlower[o] == i) taken = true
            if (taken) continue
            val ex = lay.x[i] * pw - x
            val ey = lay.y[i] * ph - y
            val d = ex * ex + ey * ey + rnd.nextFloat() * 0.02f * w * w
            if (d < bestD) {
                bestD = d
                best = i
            }
        }
        return best
    }

    private fun stepSparrow() {
        if (level >= GardenMath.LEVEL_BIRDBATH) {
            if (t > bathPeckAt + 2.4f && rnd.nextFloat() < 0.012f) bathPeckAt = t
            return
        }
        if (count < 10) return
        val lay = layout ?: return
        when (sMode) {
            0 -> if (t > sNext && night < 0.5f) {
                var pick = -1
                for (tries in 0 until 30) {
                    val i = rnd.nextInt(shown)
                    val sx = lay.x[i] * pw - pan
                    if (sx < 0.2f * w || sx > 0.8f * w) continue
                    if (GardenMath.depth(lay.x[i], lay.y[i]) < 0.3f) continue
                    pick = i
                    break
                }
                if (pick < 0) {
                    sNext = t + 6f
                } else {
                    val fh = lay.h[pick] * ph
                    sDir = if (rnd.nextBoolean()) 1f else -1f
                    sToX = lay.x[pick] * pw + sDir * 0.22f * fh
                    sToY = lay.y[pick] * ph + 0.01f * fh
                    sH = 0.3f * fh
                    sFromX = sToX + sDir * 0.9f * w
                    sFromY = sToY - 0.45f * h
                    sMode = 1
                    sAt = t
                }
            }
            1 -> if (t - sAt > 2.2f) {
                sMode = 2
                sAt = t
            }
            2 -> {
                if (t > sPeckAt + 1.4f && rnd.nextFloat() < 0.02f) sPeckAt = t
                if (t - sAt > 6f || night > 0.5f) {
                    sMode = 3
                    sAt = t
                    sFromX = sToX
                    sFromY = sToY
                }
            }
            else -> if (t - sAt > 2f) {
                sMode = 0
                sNext = t + 20f + 20f * rnd.nextFloat()
            }
        }
    }

    private fun stepParticles(dt: Float) {
        if (count >= 14 && !bunAct && t > bunnyTwitchAt + 3f && rnd.nextFloat() < 0.01f) bunnyTwitchAt = t
        for (k in 0 until G_PETALS) {
            val age = t - pAt[k]
            if (age > 3f) continue
            pVy[k] += 26f * dpx * dt
            pVx[k] *= exp(-dt * 0.6f)
            pX[k] += pVx[k] * dt + sin(t * 2.2f + k) * 14f * dpx * dt
            pY[k] += pVy[k] * dt
            pR[k] += 120f * dt * (if (pVx[k] > 0f) 1f else -1f)
        }
        if (season != 0) {
            for (k in 0 until G_SEASON) {
                qX[k] += (0.018f + 0.01f * sin(t * 0.4f + qP[k])) * dt * qS[k]
                qY[k] += 0.03f * dt * qS[k]
                qR[k] += qVr[k] * dt
                if (qY[k] > 1.06f) {
                    qY[k] = -0.06f
                    qX[k] = rnd.nextFloat()
                }
                if (qX[k] > 1.08f) qX[k] -= 1.16f
            }
        }
    }

    /** Light, time-of-day and lantern values for this frame. */
    fun prepare() {
        val cp = crossP()
        val nA = if (bandA == GardenMath.BAND_NIGHT) 1f else 0f
        val mA = if (bandA == GardenMath.BAND_MORNING) 1f else 0f
        if (plateB != null) {
            night = gLerp(nA, if (bandB == GardenMath.BAND_NIGHT) 1f else 0f, cp)
            morning = gLerp(mA, if (bandB == GardenMath.BAND_MORNING) 1f else 0f, cp)
        } else {
            night = nA
            morning = mA
        }
        val art = sArt
        lightOn = if (art != null && level >= GardenMath.LEVEL_LANTERN) night * milestoneAlpha(GardenMath.LEVEL_LANTERN) else 0f
        if (art != null) {
            val lh = GardenMath.lanternH() * ph
            val lw = lh * art.lantern.width / art.lantern.height
            lightX = GardenMath.LANTERN_X * pw + (0.74f - 0.14f) * lw
            lightY = GardenMath.LANTERN_Y * ph - (0.99f - 0.36f) * lh
            lightR = 0.21f * ph
            // The warm pool the lantern lays on the grass and flowers around its foot (an ellipse: the ground).
            poolX = GardenMath.LANTERN_X * pw + 0.2f * lw
            poolY = GardenMath.LANTERN_Y * ph + 0.004f * ph
            poolRx = 0.20f * ph
            poolRy = 0.085f * ph
        }
        val dayBand = if (plateB != null && cp > 0.5f) bandB else bandA
        tuftDay = when (dayBand) {
            GardenMath.BAND_MORNING -> tuftMorning
            GardenMath.BAND_MIDDAY -> tuftMidday
            else -> null
        }
        stoneDay = stoneTints[dayBand.coerceIn(0, 3)]
        bunnyFrame()
    }

    /** The stepping stones' filter at ([x], [y]): the day tint, or the night / lantern tint. */
    fun stoneFilterAt(x: Float, y: Float): ColorFilter? = if (night > 0.01f) filterAt(x, y) else stoneDay

    /** How much lantern light falls on scene point ([x], [y]) (0 … 1). */
    fun litAt(x: Float, y: Float): Float {
        if (lightOn <= 0.01f) return 0f
        val ex = (x - poolX) / poolRx
        val ey = (y - poolY) / (poolRy * 1.6f)
        return gClamp(1f - sqrt(ex * ex + ey * ey)) * lightOn
    }

    /** The grass tuft filter at ([x], [y]): the day tint, or the night / lantern tint. */
    fun tuftFilterAt(x: Float, y: Float): ColorFilter? = if (night > 0.01f) filterAt(x, y) else tuftDay

    /** The night filter for something at scene point ([x], [y]): moonlight, or warm gold inside the lantern's pool. */
    fun filterAt(x: Float, y: Float): ColorFilter? {
        if (night <= 0.01f) return null
        val lit = litAt(x, y)
        if (lit > 0.07f) return warm[(lit * 7f).roundToInt().coerceIn(0, 7)]
        return moon[(night * 7f).roundToInt().coerceIn(0, 7)]
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Drawing (draw phase only; every value comes from the sim, nothing is allocated)
// ---------------------------------------------------------------------------------------------------------------

private fun DrawScope.drawGardenFrame(s: GardenSim, scrim: Brush) {
    if (!s.sized) return
    s.prepare()
    val pwI = s.pw.roundToInt()
    val phI = s.ph.roundToInt()
    translate(-s.pan, s.top) {
        val pa = s.plateA
        if (pa != null) {
            drawImage(
                image = pa,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(pa.width, pa.height),
                dstOffset = IntOffset.Zero,
                dstSize = IntSize(pwI, phI),
                alpha = s.plateAlpha(),
                filterQuality = FilterQuality.High
            )
        }
        val pb = s.plateB
        if (pb != null) {
            drawImage(
                image = pb,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(pb.width, pb.height),
                dstOffset = IntOffset.Zero,
                dstSize = IntSize(pwI, phI),
                alpha = s.crossP(),
                filterQuality = FilterQuality.High
            )
        }
        val art = s.sArt
        val lay = s.layout
        if (art != null && lay != null && s.placed) drawGardenItems(s, art, s.lArt, lay)
    }
    val life = s.lArt
    if (life != null && s.placed) drawGardenScreenLife(s, life)
    drawRect(brush = scrim, size = Size(size.width, size.height * 0.3f))
    // v3.5.2: the can in his hand (or settling, or pouring after a tap) is above everything: flowers, the bunny,
    // visitors, fireflies and the header's scrim; its stream with it. Its shadow was laid on the meadow.
    val art = s.sArt
    if (life != null && art != null && s.layout != null && s.placed && s.canFree) {
        translate(-s.pan, s.top) {
            drawGardenCan(s, art, life, s.artAlpha(), G_CAN_BODY)
            drawGardenStream(s, life, s.artAlpha())
        }
    }
}

private fun DrawScope.drawGardenItems(s: GardenSim, art: GardenStaticArt, life: GardenLifeArt?, lay: GardenLayout) {
    val pw = s.pw
    val ph = s.ph
    val aa = s.artAlpha()
    val left = s.pan - 0.1f * s.w
    val right = s.pan + 1.1f * s.w
    val glow = life?.glow
    val day = 1f - s.night

    // The lantern's warm pool on the grass (amber laid over the moonlit grass, then golden light added; concept 2),
    // and the glow of a milestone being revealed.
    if (life != null && s.lightOn > 0.01f) {
        drawGardenEllipse(life.amber, s.poolX, s.poolY, s.poolRx, s.poolRy, 0.62f * s.lightOn * aa, false)
        drawGardenEllipse(life.glow, s.poolX, s.poolY, s.poolRx * 0.9f, s.poolRy * 0.9f, 0.55f * s.lightOn * aa, true)
    }
    if (glow != null && s.revealStart >= 0f) {
        val p = (s.t - s.revealStart - 0.9f) / 3.2f
        if (p > 0f && p < 1f) {
            val gx = when (s.revealLevel) {
                GardenMath.LEVEL_PATH -> GardenMath.STONE_X[5]
                GardenMath.LEVEL_LANTERN -> GardenMath.LANTERN_X
                GardenMath.LEVEL_TREE -> GardenMath.BENCH_X
                else -> GardenMath.BIRDBATH_X
            }
            val gy = when (s.revealLevel) {
                GardenMath.LEVEL_PATH -> GardenMath.STONE_Y[5]
                GardenMath.LEVEL_LANTERN -> GardenMath.LANTERN_Y - 0.08f
                GardenMath.LEVEL_TREE -> GardenMath.BENCH_Y - 0.06f
                else -> GardenMath.BIRDBATH_Y - 0.05f
            }
            drawGardenGlow(glow, gx * pw, gy * ph, 0.17f * ph, 0.55f * gBell(p))
        }
    }

    // The bunny stands in depth order at its CURRENT ground y (it may hop in front of or behind flowers). Until it
    // has moved, its day pose (sitting at GardenMath.BUNNY_*) and night pose (asleep by the bench, else by the
    // lantern, else beside the first flower) stand apart, each at its own depth.
    // The resting watering can stands in the meadow in depth order too (flowers in front of it overlap it).
    // Carried or settling (canFree) it is NOT placed in depth order: only its shadow is laid on the meadow here; the
    // can itself (and its stream) is drawn by drawGardenFrame above everything, so nothing ever covers the held can.
    var done = 0
    if (life == null || s.canFree) done = done or G_PIECE_CAN
    if (life == null || !s.bnOn) done = done or G_PIECE_BUNNY
    if ((done and G_PIECE_BUNNY) != 0 || !s.bnSplit || !s.bnNightOk) done = done or G_PIECE_BUNNY_NIGHT
    // Phone landscape (a plate taller than the window): flowers wholly above or below the window are skipped.
    val topEdge = -s.top - 0.03f * ph
    val bottomEdge = -s.top + s.h + 0.25f * ph
    val order = lay.order
    for (k in order.indices) {
        val id = order[k]
        if (life != null && done != G_PIECE_ALL) {
            val ky = if (id >= 0) lay.y[id] else GardenLayout.extraY(-1 - id)
            done = drawGardenPiecesBehind(s, art, life, aa, ky, done)
        }
        if (id >= 0) {
            if (id >= s.shown) continue
            val bx = lay.x[id] * pw
            if (bx < left || bx > right) continue
            val by = lay.y[id] * ph
            if (by < topEdge || by > bottomEdge) continue
            drawGardenFlower(s, art, life, lay, id, aa)
        } else {
            drawGardenExtra(s, art, life, -1 - id, aa, day)
        }
    }
    // In front of everything else on the meadow (back to front); a carried (or settling) can's shadow; a resting
    // can's stream (TalkBack's "Water the garden").
    if (life != null) {
        drawGardenPiecesBehind(s, art, life, aa, Float.MAX_VALUE, done)
        if (s.canFree) {
            drawGardenCan(s, art, life, aa, G_CAN_SHADOW)
        } else {
            drawGardenStream(s, life, aa)
        }
    }

    // Visitors that fly over everything.
    if (life != null) {
        if (day > 0.01f && s.butterflies > 0 && (s.calm || s.bReady)) {
            for (b in 0 until s.butterflies) {
                if (s.calm && (s.bFlower[b] < 0 || !s.flowerVisible(lay, s.bFlower[b]))) continue
                var x = s.bX[b]
                var y = s.bY[b]
                var wing = s.bWing[b]
                var head = s.bHead[b]
                if (s.calm) {
                    val f = s.bFlower[b]
                    val fh = lay.h[f] * ph
                    x = s.headX(lay, f, fh, lay.lean[f])
                    y = s.headY(lay, f, fh, lay.lean[f])
                    wing = 1f
                    head = -12f + 24f * (b % 2)
                }
                if (x < left || x > right) continue
                val img = life.butterflies[b % 2]
                val bw = 0.034f * ph
                drawGardenSprite(img, x, y, bw * img.height / img.width, 0.5f, 0.5f, head, false, wing, 1f, day * aa, s.filterAt(x, y))
            }
        }
        if (day > 0.01f && s.level < GardenMath.LEVEL_BIRDBATH && s.count >= 10 && s.sMode != 0) {
            drawWanderingSparrow(s, life, day * aa)
        }
        // A new flower's sparkles.
        if (s.plantIndex >= 0 && s.growAt >= 0f && !s.calm) {
            val p = (s.t - s.growAt - 0.55f) / 1.3f
            if (p > 0f && p < 1f) {
                val i = s.plantIndex
                val fh = lay.h[i] * ph
                val a = s.flowerAngle(lay, i)
                val hx = s.headX(lay, i, fh, a)
                val hy = s.headY(lay, i, fh, a)
                for (k in 0 until G_SPARKLES) {
                    val pk = gClamp((p - k * 0.06f) / 0.7f)
                    val r = fh * s.spR[k] * (0.4f + 0.6f * gEaseOut(pk))
                    val sz = fh * 0.12f * gBell(pk)
                    drawGardenSprite(life.sparkle, hx + cos(s.spA[k]) * r, hy + sin(s.spA[k]) * r * 0.8f, sz, 0.5f, 0.5f, s.t * 40f, false, 1f, 1f, gBell(pk), null)
                }
            }
        }
    }
}

// The pieces that stand in depth order among the flowers (bits of drawGardenItems' `done`), and the parts of the can.
private const val G_PIECE_CAN = 1
private const val G_PIECE_BUNNY = 2
private const val G_PIECE_BUNNY_NIGHT = 4
private const val G_PIECE_ALL = 7
private const val G_CAN_ALL = 0
private const val G_CAN_SHADOW = 1
private const val G_CAN_BODY = 2

/**
 * Draws, back to front, every piece not yet [done] (the resting can, the bunny, its separate night pose) that stands
 * behind ground line [ky] (plate y); returns the new [done] bits. Back to front even when several fall between the
 * same two flowers, so a bunny just behind the can never covers it.
 */
private fun DrawScope.drawGardenPiecesBehind(s: GardenSim, art: GardenStaticArt, life: GardenLifeArt, aa: Float, ky: Float, done: Int): Int {
    var d = done
    while (d != G_PIECE_ALL) {
        var pick = 0
        var py = ky
        if ((d and G_PIECE_CAN) == 0 && s.canY < py) {
            pick = G_PIECE_CAN
            py = s.canY
        }
        if ((d and G_PIECE_BUNNY) == 0 && s.bnY < py) {
            pick = G_PIECE_BUNNY
            py = s.bnY
        }
        if ((d and G_PIECE_BUNNY_NIGHT) == 0 && s.bnNY < py) {
            pick = G_PIECE_BUNNY_NIGHT
            py = s.bnNY
        }
        when (pick) {
            0 -> return d
            G_PIECE_CAN -> drawGardenCan(s, art, life, aa, G_CAN_ALL)
            G_PIECE_BUNNY -> drawGardenBunny(s, art, life, aa, if (s.bnSplit) 1 else 0)
            else -> drawGardenBunny(s, art, life, aa, 2)
        }
        d = d or pick
    }
    return d
}

private fun DrawScope.drawGardenFlower(s: GardenSim, art: GardenStaticArt, life: GardenLifeArt?, lay: GardenLayout, i: Int, aa: Float) {
    if (!s.flowerVisible(lay, i)) return
    val kind = lay.kind[i]
    val img = art.flowers[kind]
    val bx = lay.x[i] * s.pw
    val by = lay.y[i] * s.ph
    val perk = s.perk(i)
    val fh = lay.h[i] * s.ph * perk
    val a = s.flowerAngle(lay, i)
    val hx = s.headX(lay, i, fh, a)
    val hy = s.headY(lay, i, fh, a)
    val filter = s.filterAt(hx, hy)
    val ax = FLOWER_BASE_X[kind]
    val growing = i == s.plantIndex && s.growAt >= 0f && s.t < s.growAt + 1.4f
    val rooted = if (growing) gSmooth((s.t - s.growAt) / 0.4f) else 1f
    // A soft contact shade under the stem, so the flower stands in the grass rather than on the painting.
    drawGardenEllipse(art.shade, bx, by, 0.17f * fh, 0.045f * fh, (if (s.night > 0.5f) 0.2f else 0.3f) * aa * rooted, false)
    if (growing) {
        val p = s.t - s.growAt
        if (s.calm) {
            drawGardenSprite(img, bx, by, fh, ax, FLOWER_BASE_Y, a, lay.flip[i], 1f, 1f, aa * gSmooth(p / 1.2f), filter)
        } else {
            drawGrowingFlower(img, bx, by, fh, ax, a, lay.flip[i], gEaseOut(p / 0.9f), gBack((p - 0.42f) / 0.75f), FLOWER_HEAD_CUT[kind], aa, filter)
        }
    } else {
        drawGardenSprite(img, bx, by, fh, ax, FLOWER_BASE_Y, a, lay.flip[i], 1f, 1f, aa, filter)
    }
    // A painted grass tuft in front of the stem's base (seeded per flower, scaled with it).
    val tuft = art.tufts[lay.tuft[i]]
    val tw = lay.tuftW[i] * fh
    drawGardenSprite(tuft, bx, by + 0.02f * fh, tw * tuft.height / tuft.width, 0.5f, 0.88f, 0f, lay.tuftFlip[i], 1f, 1f, aa * rooted, s.tuftFilterAt(bx, by))
    if (life == null) return
    // Morning dew on some heads; after watering, a few glistening drops.
    if (s.morning > 0.01f && i % 3 == 0 && i < 150) {
        val tw = if (s.calm) 0.8f else 0.55f + 0.45f * sin(s.t * 1.7f + lay.phase[i] * 3f)
        val d = max(3f * s.dpx, 0.045f * fh)
        drawGardenSprite(life.drop, hx + 0.12f * fh * (if (lay.flip[i]) -1f else 1f), hy + 0.03f * fh, d, 0.5f, 0.5f, 0f, false, 1f, 1f, s.morning * tw * aa, null)
    }
    val g = if (i < s.glintOf.size) s.glintOf[i] else -1
    if (g >= 0 && s.ggFlower[g] == i) {
        val age = s.t - s.ggAt[g]
        val ga = gSmooth(age / 0.25f) * gSmooth((3f - age) / 1.2f)
        if (ga > 0.004f) {
            for (d in 0 until s.ggN[g]) {
                val k = g * G_GLINT_PER + d
                val ds = max(3f * s.dpx, 0.05f * fh * s.ggS[k])
                drawGardenSprite(life.drop, hx + s.ggDx[k] * fh * 0.45f, hy + s.ggDy[k] * fh * 0.45f, ds, 0.5f, 0.5f, 0f, false, 1f, 1.1f, ga * aa, s.filterAt(hx, hy))
            }
        }
    }
}

/** Planting: the stem grows up from its base ([g] 0..1) and the head blooms on top with a soft overshoot ([b]). */
private fun DrawScope.drawGrowingFlower(
    img: ImageBitmap,
    bx: Float,
    by: Float,
    fh: Float,
    ax: Float,
    rot: Float,
    flip: Boolean,
    g: Float,
    b: Float,
    cut: Float,
    alpha: Float,
    filter: ColorFilter?,
) {
    if (g <= 0.001f) return
    val fw = fh * img.width / img.height
    val left = (bx - fw * ax).roundToInt()
    val spriteTop = by - FLOWER_BASE_Y * fh
    val cutPx = (cut * img.height).roundToInt().coerceIn(1, img.height - 1)
    val stemTop = spriteTop + cut * fh
    val stemH = (1f - cut) * fh
    val jy = by - (by - stemTop) * g
    val headH = cut * fh
    withTransform({
        rotate(rot, Offset(bx, by))
        if (flip) scale(-1f, 1f, Offset(bx, by))
    }) {
        withTransform({ scale(1f, g, Offset(bx, by)) }) {
            drawImage(
                image = img,
                srcOffset = IntOffset(0, cutPx),
                srcSize = IntSize(img.width, img.height - cutPx),
                dstOffset = IntOffset(left, stemTop.roundToInt()),
                dstSize = IntSize(fw.roundToInt().coerceAtLeast(1), stemH.roundToInt().coerceAtLeast(1)),
                alpha = alpha,
                colorFilter = filter,
                filterQuality = FilterQuality.Medium
            )
        }
        if (b > 0.001f) {
            withTransform({ scale(b, b, Offset(left + fw * 0.5f, jy)) }) {
                drawImage(
                    image = img,
                    srcOffset = IntOffset.Zero,
                    srcSize = IntSize(img.width, cutPx),
                    dstOffset = IntOffset(left, (jy - headH).roundToInt()),
                    dstSize = IntSize(fw.roundToInt().coerceAtLeast(1), (headH + 1f).roundToInt().coerceAtLeast(1)),
                    alpha = alpha,
                    colorFilter = filter,
                    filterQuality = FilterQuality.Medium
                )
            }
        }
    }
}

private fun DrawScope.drawGardenExtra(s: GardenSim, art: GardenStaticArt, life: GardenLifeArt?, e: Int, aa: Float, day: Float) {
    val pw = s.pw
    val ph = s.ph
    if (e < GardenLayout.EXTRA_LANTERN) {
        val ma = s.milestoneAlpha(GardenMath.LEVEL_PATH)
        if (ma <= 0f) return
        val x = GardenMath.STONE_X[e]
        val y = GardenMath.STONE_Y[e]
        val img = art.stones[e % art.stones.size]
        val sw = GardenMath.stoneW(y) * ph
        val sh = sw * img.height / img.width
        // A soft contact shade, then the stone in the light of the hour.
        drawGardenEllipse(art.shade, x * pw, y * ph + 0.26f * sh, 0.56f * sw, 0.32f * sh, (if (s.night > 0.5f) 0.25f else 0.38f) * ma * aa, false)
        drawGardenSprite(img, x * pw, y * ph, sh, 0.5f, 0.62f, GardenMath.STONE_ROT[e], e % 2 == 1, 1f, 1f, ma * aa, s.stoneFilterAt(x * pw, y * ph))
        return
    }
    when (e) {
        GardenLayout.EXTRA_LANTERN -> {
            val ma = s.milestoneAlpha(GardenMath.LEVEL_LANTERN)
            if (ma <= 0f) return
            val lh = GardenMath.lanternH() * ph
            drawGardenSprite(art.lantern, GardenMath.LANTERN_X * pw, GardenMath.LANTERN_Y * ph, lh, 0.14f, 0.99f, 0f, false, 1f, 1f, ma * aa, s.filterAt(s.lightX, GardenMath.LANTERN_Y * ph))
            val glow = life?.glow
            if (glow != null && s.lightOn > 0.01f) {
                drawGardenGlow(glow, s.lightX, s.lightY, 0.085f * ph, 0.65f * s.lightOn * aa)
                drawGardenGlow(glow, s.lightX, s.lightY, 0.028f * ph, 1f * s.lightOn * aa)
            }
        }
        GardenLayout.EXTRA_TREE -> {
            val ma = s.milestoneAlpha(GardenMath.LEVEL_TREE)
            if (ma <= 0f) return
            val th = GardenMath.treeH() * ph
            val sway = if (s.calm) 0f else 0.6f * sin(s.t * 0.35f)
            drawGardenSprite(art.tree, GardenMath.TREE_X * pw, GardenMath.TREE_Y * ph, th, 0.49f, 0.99f, sway, false, 1f, 1f, ma * aa, s.filterAt(GardenMath.TREE_X * pw, GardenMath.TREE_Y * ph - th * 0.6f))
        }
        GardenLayout.EXTRA_BENCH -> {
            val ma = s.milestoneAlpha(GardenMath.LEVEL_TREE)
            if (ma <= 0f) return
            val bh = GardenMath.benchH() * ph
            drawGardenSprite(art.bench, GardenMath.BENCH_X * pw, GardenMath.BENCH_Y * ph, bh, 0.5f, 0.97f, 0f, false, 1f, 1f, ma * aa, s.filterAt(GardenMath.BENCH_X * pw + 0.3f * bh, GardenMath.BENCH_Y * ph))
        }
        GardenLayout.EXTRA_BIRDBATH -> {
            val ma = s.milestoneAlpha(GardenMath.LEVEL_BIRDBATH)
            if (ma <= 0f) return
            val bh = GardenMath.birdbathH() * ph
            val bx = GardenMath.BIRDBATH_X * pw
            val by = GardenMath.BIRDBATH_Y * ph
            drawGardenSprite(art.birdbath, bx, by, bh, 0.53f, 0.99f, 0f, false, 1f, 1f, ma * aa, s.filterAt(bx, by))
            // The sparrows found it: one perches on the rim by day and now and then dips to drink.
            if (life != null && day > 0.01f) {
                val bw = bh * art.birdbath.width / art.birdbath.height
                val rx = bx + (0.24f - 0.53f) * bw
                val ry = by - (0.99f - 0.11f) * bh
                val sh = 0.26f * bh
                val pk = (s.t - s.bathPeckAt) / 0.7f
                val dip = if (s.calm) 0f else 14f * gBell(pk)
                drawGardenSprite(life.sparrow, rx, ry, sh, 0.45f, 0.96f, dip, true, 1f, 1f, ma * aa * day, s.filterAt(rx, ry))
            }
        }
        else -> {
            // EXTRA_BUNNY only keeps the flowers off its spot: the bunny is drawn by drawGardenBunny at its current depth.
        }
    }
}

/**
 * The brass watering can on the meadow (scene px): perspective-sized at the point under it, tinted like the flowers
 * at night, a soft shade beneath; lifted (1.08, floating over a softer, wider shadow) while carried, tipped about
 * its handle to pour. Mirrors [GardenSim.canTip]. [part]: G_CAN_ALL, or only its shadow on the meadow
 * (G_CAN_SHADOW) or only the can (G_CAN_BODY), so a carried can's shadow stays on the ground under the visitors.
 */
private fun DrawScope.drawGardenCan(s: GardenSim, art: GardenStaticArt, life: GardenLifeArt, aa: Float, part: Int) {
    val img = life.can
    val bx = s.canBaseX()
    val by = s.canBaseY()
    val lift = s.canLift
    val ch0 = s.canGroundH()
    val cw0 = ch0 * CAN_ASPECT
    val ch = ch0 * (1f + 0.08f * lift)
    val cw = ch * CAN_ASPECT
    val night = s.night > 0.5f
    if (part != G_CAN_BODY) {
        drawGardenEllipse(
            art.shade,
            bx + (0.5f - CAN_AX) * 0.55f * cw0,
            by - 0.01f * ch0,
            0.42f * cw0 * (1f + 0.3f * lift),
            0.075f * cw0 * (1f + 0.4f * lift),
            (if (night) 0.24f else 0.34f) * (1f - 0.45f * lift) * aa,
            false
        )
    }
    if (part == G_CAN_SHADOW) return
    val dy = by - lift * CAN_HOVER * ch0
    val left = bx - CAN_AX * cw
    val topY = dy - CAN_AY * ch
    val px = left + s.pivU * cw
    val py = topY + s.pivV * ch
    val rot = s.tilt + s.swing
    val filter = s.filterAt(bx, by - 0.5f * ch0)
    drawGardenCanImage(img, left, topY, cw, ch, px, py, rot, filter, aa)
    // Resting, it stands IN the grass: a painted tuft in front of its foot (fades as it is lifted).
    val ta = (1f - lift * 2.5f) * aa
    if (ta > 0.004f && !s.canFree) {
        val tuft = art.tufts[0]
        val tw = 0.78f * cw0
        drawGardenSprite(tuft, bx + (0.5f - CAN_AX) * 0.4f * cw0, by + 0.03f * ch0, tw * tuft.height / tuft.width, 0.5f, 0.88f, 0f, false, 1f, 1f, ta, s.tuftFilterAt(bx, by))
    }
}

private fun DrawScope.drawGardenCanImage(
    img: ImageBitmap,
    left: Float,
    topY: Float,
    cw: Float,
    ch: Float,
    px: Float,
    py: Float,
    rot: Float,
    filter: ColorFilter?,
    aa: Float,
) {
    if (rot == 0f) {
        drawImage(
            image = img,
            srcOffset = IntOffset.Zero,
            srcSize = IntSize(img.width, img.height),
            dstOffset = IntOffset(left.roundToInt(), topY.roundToInt()),
            dstSize = IntSize(cw.roundToInt().coerceAtLeast(1), ch.roundToInt().coerceAtLeast(1)),
            alpha = aa,
            colorFilter = filter,
            filterQuality = FilterQuality.Medium
        )
    } else {
        withTransform({ rotate(rot, Offset(px, py)) }) {
            drawImage(
                image = img,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(img.width, img.height),
                dstOffset = IntOffset(left.roundToInt(), topY.roundToInt()),
                dstSize = IntSize(cw.roundToInt().coerceAtLeast(1), ch.roundToInt().coerceAtLeast(1)),
                alpha = aa,
                colorFilter = filter,
                filterQuality = FilterQuality.Medium
            )
        }
    }
}

/** The pour: pooled drops arcing from the rose (scene px), stretched a little along their fall. */
private fun DrawScope.drawGardenStream(s: GardenSim, life: GardenLifeArt, aa: Float) {
    if (s.calm) return
    for (k in 0 until G_POUR) {
        val age = s.t - s.pdAt[k]
        if (age < 0f || age > G_POUR_LIFE) continue
        val x = s.pdX[k] + s.pdVx[k] * age
        val y = s.pdY[k] + s.pdVy[k] * age + 0.5f * s.pdG[k] * age * age
        val d = 6.5f * s.dpx * s.pdS[k]
        val a = gSmooth(age / 0.06f) * gSmooth((G_POUR_LIFE - age) / 0.22f) * 0.92f * aa
        drawGardenSprite(life.drop, x, y, d, 0.5f, 0.5f, 0f, false, 0.8f, 1.3f, a, s.filterAt(x, y))
    }
}

/**
 * The bunny (v3.5.1), at its ground point in depth order. [part] 0: the whole bunny (moved, or hopping); 1: only its
 * day pose at its own spot; 2: only its night pose at its night spot (1 and 2 while it has not moved). Asleep by night
 * (curled up by the bench or the lantern, in the lantern's warm light; concept 2), sitting by day with a tiny twitch;
 * watered, it wakes, hops and settles (GardenMath.bunnyPose). v3.6.4: asleep <-> sitting <-> leaping are clean swaps
 * (one sprite at a time, never a cross-fade) at a squash on the ground; only a day <-> night plate cross-fade fades the
 * resting pose out and then the other in. All three are the same size bunny (matched on the painted body), the same
 * by day and by night on the same spot.
 */
private fun DrawScope.drawGardenBunny(s: GardenSim, art: GardenStaticArt, life: GardenLifeArt, aa: Float, part: Int) {
    val pose = s.bunPose
    val vis = pose[GardenMath.POSE_ALPHA] * aa
    if (vis <= 0.004f) return
    val gx = if (part == 2) s.bnNX else s.bnX
    val gy = if (part == 2) s.bnNY else s.bnY
    val ph = s.ph
    val nt = s.night
    val awake = pose[GardenMath.POSE_AWAKE]
    val hopW = pose[GardenMath.POSE_HOP]
    // v3.5.2: through a day <-> night cross-fade the resting pose fades out, then the other one in (never both).
    val wSleep = if (part == 1) 0f else (1f - awake) * GardenMath.bunnyNightWeight(nt)
    val wSit = if (part == 2) 0f else (1f - awake) * GardenMath.bunnyDayWeight(nt) + awake * (1f - hopW)
    val wHop = awake * hopW
    val aSleep = min(1f, wSleep + min(wSleep, wSit + wHop)) * vis
    val aSit = min(1f, wSit + min(wSit, wHop)) * vis
    val aHop = wHop * vis
    // One bunny, day and night: sitting, leaping and asleep are size-matched (GardenMath.bunnyH and the *_PER_SIT).
    val awakeH = GardenMath.bunnyH(gy) * ph
    val sitH = awakeH
    val lift = pose[GardenMath.POSE_LIFT] * awakeH
    val x = gx * s.pw
    val y = gy * ph
    val filter = s.filterAt(x, y)
    val turn = s.bnTurn
    val face = if (part == 2) s.bnFaceN else if (turn >= 0.5f) s.bnFaceB else s.bnFaceA
    val sx = pose[GardenMath.POSE_SX]
    val sy = pose[GardenMath.POSE_SY]
    val noseUp = pose[GardenMath.POSE_ROT]
    // A soft shade on the grass while it is up and about (smaller and lighter under a leap; eased in and out).
    val shade = pose[GardenMath.POSE_SHADE]
    if (shade > 0.01f) {
        val lf = gClamp(pose[GardenMath.POSE_LIFT] / GardenMath.BUNNY_HOP_LIFT)
        val shrink = 1f - 0.25f * lf
        drawGardenEllipse(art.shade, x, y - 0.01f * awakeH, 0.3f * awakeH * shrink, 0.06f * awakeH * shrink, (if (nt > 0.5f) 0.16f else 0.24f) * shade * (1f - 0.4f * lf) * vis, false)
    }
    if (aSleep > 0.004f) {
        // Asleep it breathes; waking it curls a little tighter, lying down it settles out of the crouch (sx / sy).
        val breathe = if (s.calm) 1f else 1f + 0.018f * sin(s.t * 1.5f) * s.bnBreath
        drawBunnySprite(life.bunnySleep, x, y, GardenMath.sleepH(gy) * ph, 0.55f, 0.95f, 0f, face < 0f, sx, breathe * sy, aSleep, filter)
    }
    if (aSit > 0.004f) {
        var twRot = 0f
        var twSy = 1f
        if (!s.calm) {
            // The sitting bunny's tiny twitch (none start while it hops; one under way just finishes).
            val p = (s.t - s.bunnyTwitchAt) / 0.35f
            val tw = if (p <= 0f || p >= 1f) 0f else sin(p * G_TAU)
            twRot = 3f * tw
            twSy = 1f + 0.02f * abs(tw)
        }
        // Turning to face its way (bnTurn 0..1): a squash flip about its feet, mirrored at the thinnest moment (one
        // sprite, never a cross-fade). 1 at rest, so nothing changes when it is not turning.
        val tsx = GardenMath.bunnyTurnScaleX(turn)
        val tsy = GardenMath.bunnyTurnScaleY(turn)
        drawBunnySprite(life.bunnySit, x, y - lift, sitH, 0.5f, 0.97f, -noseUp * face + twRot, face < 0f, sx * tsx, sy * twSy * tsy, aSit, filter)
    }
    if (aHop > 0.004f) {
        val hop = s.bunnyHop
        if (hop != null) {
            drawBunnySprite(hop, x, y - lift, awakeH * GardenMath.BUNNY_HOP_PER_SIT, BUNNY_HOP_AX, BUNNY_HOP_AY, -noseUp * face, face < 0f, sx, sy, aHop, filter)
        } else {
            drawBunnySprite(life.bunnySit, x, y - lift, awakeH, 0.5f, 0.97f, -noseUp * face, face < 0f, sx, sy, aHop, filter)
        }
    }
}

/**
 * [drawGardenSprite] placed to the sub-pixel: that rounds its rectangle to whole pixels, which a slowly moving bunny
 * would show as a shimmer. The fraction is moved into a translation (inline: nothing allocated).
 */
private fun DrawScope.drawBunnySprite(
    img: ImageBitmap,
    x: Float,
    y: Float,
    h: Float,
    ax: Float,
    ay: Float,
    rot: Float,
    flip: Boolean,
    sx: Float,
    sy: Float,
    alpha: Float,
    filter: ColorFilter?,
) {
    if (alpha <= 0.004f || h < 0.5f) return
    val w = h * img.width.toFloat() / img.height.toFloat()
    val left = x - w * ax
    val topY = y - h * ay
    val fx = left - left.roundToInt()
    val fy = topY - topY.roundToInt()
    translate(fx, fy) {
        drawGardenSprite(img, x - fx, y - fy, h, ax, ay, rot, flip, sx, sy, alpha, filter)
    }
}

private fun DrawScope.drawWanderingSparrow(s: GardenSim, life: GardenLifeArt, alpha: Float) {
    when (s.sMode) {
        1 -> {
            val p = gClamp((s.t - s.sAt) / 2.2f)
            if (p > 0.9f) {
                drawGardenSprite(life.sparrow, s.sToX, s.sToY, s.sH, 0.45f, 0.96f, 0f, s.sDir < 0f, 1f, 1f, alpha, s.filterAt(s.sToX, s.sToY))
                return
            }
            val e = gSmooth(p)
            val x = gLerp(s.sFromX, s.sToX, e)
            val y = gLerp(s.sFromY, s.sToY, 1f - (1f - e) * (1f - e)) - gBell(e) * 0.04f * s.h
            val flap = 0.72f + 0.28f * abs(sin(s.t * 15f))
            drawGardenSprite(life.sparrowFly, x, y, s.sH * 1.25f, 0.5f, 0.6f, 0f, s.sDir < 0f, 1f, flap, alpha, s.filterAt(x, y))
        }
        2 -> {
            val pk = (s.t - s.sPeckAt) / 0.4f
            drawGardenSprite(life.sparrow, s.sToX, s.sToY, s.sH, 0.45f, 0.96f, -12f * gBell(pk) * (if (s.sDir < 0f) -1f else 1f), s.sDir < 0f, 1f, 1f, alpha, s.filterAt(s.sToX, s.sToY))
        }
        else -> {
            val p = gClamp((s.t - s.sAt) / 2f)
            val e = p * p
            val x = gLerp(s.sFromX, s.sFromX - s.sDir * 0.9f * s.w, e)
            val y = gLerp(s.sFromY, s.sFromY - 0.5f * s.h, e)
            val flap = 0.72f + 0.28f * abs(sin(s.t * 15f))
            drawGardenSprite(life.sparrowFly, x, y, s.sH * 1.25f, 0.5f, 0.6f, 0f, s.sDir < 0f, 1f, flap, alpha * (1f - gSmooth((p - 0.8f) / 0.2f)), s.filterAt(x, y))
        }
    }
}

/** Fireflies, drifting petals / leaves, brushed-off petals, the watering can and its drops (screen space). */
private fun DrawScope.drawGardenScreenLife(s: GardenSim, life: GardenLifeArt) {
    val w = s.w
    val h = s.h
    val aa = s.artAlpha()
    if (s.night > 0.01f && s.fireflies > 0) {
        val span = 1.6f * w
        for (k in 0 until s.fireflies) {
            var x = (s.fU[k] * span - s.pan * 0.9f) % span
            if (x < 0f) x += span
            x -= 0.3f * w
            var y = s.top + s.ph * (0.33f + 0.62f * s.fV[k])
            var blink = 0.85f
            if (!s.calm) {
                x += 0.025f * w * sin(s.t * 0.3f * s.fS[k] + s.fP[k])
                y += 0.018f * s.ph * sin(s.t * 0.37f * s.fS[k] + s.fP[k] * 1.3f)
                val c = sin(s.t * 0.9f * s.fS[k] + s.fP[k])
                blink = 0.35f + 0.65f * c * c
            }
            if (x < -20f || x > w + 20f) continue
            val r = (4.2f + 3f * s.fV[k]) * s.dpx
            drawGardenGlow(life.glow, x, y, r * 4.5f, 0.6f * blink * s.night * aa)
            drawGardenGlow(life.glow, x, y, r, blink * s.night * aa)
        }
    }
    if (!s.calm && s.season != 0) {
        val img = if (s.season == 1) life.petal else life.leaf
        for (k in 0 until G_SEASON) {
            val x = s.qX[k] * w
            val y = s.qY[k] * h
            val flip = cos(s.t * 1.2f * s.qS[k] + s.qP[k])
            val sz = (if (s.season == 1) 13f else 17f) * s.dpx * s.qS[k]
            drawGardenSprite(img, x, y, sz, 0.5f, 0.5f, s.qR[k], false, max(0.2f, abs(flip)), 1f, 0.9f * aa, s.filterAt(x + s.pan, y - s.top))
        }
    }
    for (k in 0 until G_PETALS) {
        val age = s.t - s.pAt[k]
        if (age < 0f || age > 3f) continue
        val flip = cos(age * 5f + k)
        drawGardenSprite(life.petal, s.pX[k], s.pY[k], 12f * s.dpx, 0.5f, 0.5f, s.pR[k], false, max(0.25f, abs(flip)), 1f, gSmooth((3f - age) / 1f) * aa, s.filterAt(s.pX[k] + s.pan, s.pY[k] - s.top))
    }
}

// ---------------------------------------------------------------------------------------------------------------
// The composables
// ---------------------------------------------------------------------------------------------------------------

/** The garden full screen above the app (from the Pharmacy home's "Lighter days" card). */
@Composable
internal fun LighterGardenDialog(calmMotion: Boolean, onClose: () -> Unit) {
    FoldSafeDialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { runCatching { dialogWindow?.setDimAmount(0f) } }
        Box(Modifier.fillMaxSize()) {
            GardenScene(calmMotion = calmMotion, plant = false, hold = false, onClose = onClose)
            // v3.6: Pip's one-time hint about the meadow (PipTour.kt).
            PipHintLayer(id = PipHints.MEADOW)
        }
    }
}

/**
 * The living hillside. [plant]: opened after "Yes, thanks" — it opens on the heart of the garden (panning to the
 * new flower only if it is out of view) and grows it. While [hold] is true (the celebration still plays on top) it draws one still frame and waits; while [hidden] it is
 * not drawn at all (the opaque celebration covers it). [onClose] runs after a short fade (Back, the back arrow,
 * or predictive back).
 */
@Composable
internal fun GardenScene(calmMotion: Boolean, plant: Boolean, hold: Boolean, onClose: () -> Unit, hidden: Boolean = false) {
    val context = LocalContext.current.applicationContext
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val densityValue = LocalDensity.current.density
    val sim = remember { GardenSim(calmMotion, densityValue, plant) }
    // Fold / unfold can change the density without recreating the screen: keep the sim's dp size in step.
    SideEffect {
        if (sim.dpx != densityValue) {
            sim.dpx = densityValue
            if (sim.sized) sim.resize(sim.w, sim.h)
        }
    }
    val screen = rememberScreenShape()
    val short = screen.isShortLandscape
    val tick = remember { mutableLongStateOf(0L) }
    val wake = remember { Channel<Unit>(Channel.CONFLATED) }
    val latestClose by rememberUpdatedState(onClose)

    var garden by remember { mutableStateOf<LighterGarden?>(null) }
    var caption by remember { mutableStateOf("") }
    var cardIndex by remember { mutableIntStateOf(-1) }
    var closing by remember { mutableStateOf(false) }
    var canAway by remember { mutableStateOf(false) }
    var canAwayLeft by remember { mutableStateOf(false) }
    val rootAlpha = remember { Animatable(if (plant) 1f else 0f) }

    fun redraw() {
        tick.longValue = tick.longValue + 1L
        wake.trySend(Unit)
    }

    fun close() {
        if (closing) return
        closing = true
        scope.launch {
            rootAlpha.animateTo(0f, tween(durationMillis = if (calmMotion) 200 else 320, easing = FastOutSlowInEasing))
            latestClose()
        }
    }

    fun openCard(i: Int) {
        if (i < 0 || closing) return
        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        sim.cardOpen = true
        cardIndex = i
    }

    fun water() {
        if (sim.water()) {
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            redraw()
        }
    }

    // Data, layout, art and the plate, all off the main thread.
    LaunchedEffect(Unit) {
        val g: LighterGarden = withContext(Dispatchers.IO) { LighterDays.read(context) }
        val seen: Int = withContext(Dispatchers.IO) { LighterDays.milestoneSeen(context) }
        val canPos: FloatArray? = withContext(Dispatchers.IO) { LighterDays.canSpot(context) }
        if (canPos != null) sim.setCan(canPos[0], canPos[1])
        val lay: GardenLayout = GardenLayouts.peek(g.count) ?: withContext(Dispatchers.Default) { GardenLayouts.get(g.count) }
        sim.setGarden(g, lay, seen, LocalDate.now().monthValue)
        garden = g
        redraw()
    }
    LaunchedEffect(Unit) {
        val band = GardenMath.band(LocalTime.now().hour)
        sim.bandA = band
        val plate: ImageBitmap? = withContext(Dispatchers.IO) { GardenArt.decodePlate(context, band, 1) }
        if (plate != null) {
            sim.plateA = plate
            sim.plateAt = sim.t
            redraw()
        }
        if (!plant) rootAlpha.animateTo(1f, tween(durationMillis = 380, easing = FastOutSlowInEasing))
        // Follow the real clock: a new time of day cross-fades in over ~2.5 s.
        while (true) {
            delay(30_000L)
            val now = GardenMath.band(LocalTime.now().hour)
            val current = if (sim.bandB >= 0) sim.bandB else sim.bandA
            val waiting = if (sim.bandNext >= 0) sim.bandNext else current
            if (now != current && now != waiting && sim.plateB == null) {
                val next: ImageBitmap? = withContext(Dispatchers.IO) { GardenArt.decodePlate(context, now, 1) }
                if (next != null) {
                    sim.beginCross(next, now)
                    redraw()
                }
            }
        }
    }
    LaunchedEffect(Unit) {
        val st: GardenStaticArt? = withContext(Dispatchers.IO) { GardenArt.loadStatic(context) }
        if (st != null) {
            sim.sArt = st
            sim.artAt = sim.t
            redraw()
        }
        val lf: GardenLifeArt? = withContext(Dispatchers.IO) { GardenArt.loadLife(context) }
        if (lf != null) {
            // The bunny's mid-leap pose, decoded with the rest of the life art (missing: it leaps in its sitting pose).
            sim.bunnyHop = withContext(Dispatchers.IO) { PharmSprites.load(context, R.drawable.lw_g_bunny_hop) }
            sim.lArt = lf
            redraw()
        }
        // Warm the keepsake card's paper and tape so a tap shows it at once.
        withContext(Dispatchers.IO) {
            PharmSprites.load(context, R.drawable.lw_g_card)
            PharmSprites.load(context, R.drawable.lw_g_tape)
        }
    }

    // The one frame clock: runs while resumed (and not held), and under calmMotion only while something moves.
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
    val running = resumed && !hold
    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        sim.lastNanos = -1L
        // One frame callback for the whole loop (no lambda allocated per frame).
        val onFrame: (Long) -> Unit = { now ->
            sim.frame(now)
            tick.longValue = tick.longValue + 1L
        }
        while (true) {
            if (!sim.wantsFrames()) {
                wake.receive()
                sim.lastNanos = -1L
                continue
            }
            withFrameNanos(onFrame)
            if (sim.captionText != caption) caption = sim.captionText
            val away = sim.canAway && sim.lArt != null && sim.placed
            if (away != canAway) canAway = away
            if (sim.canAwayLeft != canAwayLeft) canAwayLeft = sim.canAwayLeft
            val write = sim.seenToWrite
            if (write != 0) {
                sim.seenToWrite = 0
                LighterDays.setMilestoneSeen(context, if (write < 0) sim.level else write)
            }
            if (sim.canToWrite) {
                sim.canToWrite = false
                LighterDays.setCanSpot(context, sim.canX, sim.canY)
            }
        }
    }

    val backState = rememberPredictiveBackPreviewState(calmMotion)
    // Not while held: the celebration playing on top keeps its own Back (skip to the end, then the garden).
    PredictiveBackPreviewHandler(backState, enabled = !closing && cardIndex < 0 && !hold) { close() }

    val g = garden
    val count = g?.count ?: 0
    val countLine = when {
        g == null -> " "
        count == 0 -> "Your first flower is waiting"
        count == 1 -> "1 flower"
        else -> "$count flowers"
    }

    Box(
        Modifier
            .fillMaxSize()
            .predictiveBackPreview(backState)
            .graphicsLayer { alpha = if (hidden) 0f else rootAlpha.value }
            .background(Color(0xFF1F2A1C))
    ) {
        Spacer(
            Modifier
                .fillMaxSize()
                .onSizeChanged { sz ->
                    sim.resize(sz.width.toFloat(), sz.height.toFloat())
                    redraw()
                }
                .pointerInput(Unit) {
                    // One gesture loop. A finger that comes down on the watering can (or its invisible margin) holds
                    // it at once: from that first touch it sits exactly under the finger (no slop, no easing); moving
                    // past the slop or holding still lifts it, a quick tap pours in place. A drag anywhere else
                    // wanders the meadow (after the usual slop); a tap there opens a flower.
                    val tracker = VelocityTracker()
                    val slop = viewConfiguration.touchSlop
                    val holdMs = viewConfiguration.longPressTimeoutMillis
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val hit = sim.canHit(down.position.x, down.position.y)
                        val onCan = hit == 2 || (hit == 1 && sim.flowerAt(down.position.x, down.position.y) < 0)
                        tracker.resetTracking()
                        tracker.addPosition(down.uptimeMillis, down.position)
                        // 0: still a tap, 1: wandering the meadow, 2: holding the can.
                        var mode = 0
                        var lifted = false
                        var lastX = down.position.x
                        var lastY = down.position.y
                        var finished = false
                        if (onCan) {
                            mode = 2
                            down.consume()
                            sim.pickUp(lastX, lastY)
                            redraw()
                        }
                        try {
                            while (true) {
                                val remain = holdMs - (SystemClock.uptimeMillis() - down.uptimeMillis)
                                val event = if (mode == 2 && !lifted) {
                                    if (remain <= 0L) null else withTimeoutOrNull(remain) { awaitPointerEvent() } // kt_check:ignore (AwaitPointerEventScope member)
                                } else {
                                    awaitPointerEvent() // kt_check:ignore (AwaitPointerEventScope member)
                                }
                                if (event == null) {
                                    // Held still on the can: it lifts into his hand.
                                    lifted = true
                                    sim.liftCan()
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    wake.trySend(Unit)
                                    continue
                                }
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    when (mode) {
                                        0 -> {
                                            val i = sim.flowerAt(change.position.x, change.position.y)
                                            if (i >= 0) openCard(i)
                                        }
                                        1 -> {
                                            val v = tracker.calculateVelocity()
                                            sim.dragEnd(v.x, v.y)
                                        }
                                        else -> {
                                            change.consume()
                                            if (lifted) {
                                                sim.letGo()
                                            } else {
                                                // A tap on the can: back on its spot, and a short pour there.
                                                sim.putBack()
                                                water()
                                            }
                                        }
                                    }
                                    finished = true
                                    redraw()
                                    break
                                }
                                val px = change.position.x
                                val py = change.position.y
                                tracker.addPosition(change.uptimeMillis, change.position)
                                val ex = px - down.position.x
                                val ey = py - down.position.y
                                val pastSlop = ex * ex + ey * ey > slop * slop
                                if (mode == 0 && pastSlop) {
                                    mode = 1
                                    sim.dragStart()
                                }
                                if (mode == 1) {
                                    change.consume()
                                    sim.dragBy(px - lastX, py - lastY, px, py)
                                    wake.trySend(Unit)
                                } else if (mode == 2) {
                                    change.consume()
                                    if (!lifted && pastSlop) {
                                        lifted = true
                                        sim.liftCan()
                                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    }
                                    // Placed now and drawn in this very frame (a draw-only invalidation).
                                    sim.carryTo(px, py)
                                    redraw()
                                }
                                lastX = px
                                lastY = py
                            }
                        } finally {
                            if (!finished) {
                                if (mode == 1) sim.dragEnd(0f, 0f) else if (mode == 2) {
                                    if (lifted) sim.letGo() else sim.putBack()
                                }
                                wake.trySend(Unit)
                            }
                        }
                    }
                }
                .semantics {
                    contentDescription = if (count == 1) "Your garden, 1 flower" else "Your garden, $count flowers"
                    customActions = listOf(
                        CustomAccessibilityAction("Water the garden") {
                            water()
                            true
                        },
                        CustomAccessibilityAction("Remember the newest flower") {
                            if (count > 0) openCard(min(count, GardenMath.MAX_PLACED) - 1)
                            count > 0
                        }
                    )
                }
                .drawWithCache {
                    val scrim = Brush.verticalGradient(
                        0f to Color(0x6B0E0A06),
                        0.55f to Color(0x290E0A06),
                        1f to Color(0x000E0A06),
                        startY = 0f,
                        endY = size.height * 0.3f
                    )
                    onDrawBehind { // kt_check:ignore (CacheDrawScope member)
                        tick.longValue
                        drawGardenFrame(sim, scrim)
                    }
                }
        )

        // Header: crisp serif, no shadow (the scrim above keeps it readable). Short landscape: one compact line beside
        // the back arrow, so the middle of the view (the lantern, the path's top) stays clear.
        if (short) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .displayCutoutPadding()
                    .padding(top = 12.dp, start = 66.dp, end = 64.dp),
                horizontalArrangement = Arrangement.Start
            ) {
                Text(
                    text = "Lighter days",
                    color = GardenCream,
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Light,
                    fontSize = 26.sp,
                    maxLines = 1,
                    modifier = Modifier.alignByBaseline()
                )
                Spacer(Modifier.width(14.dp))
                Text(
                    text = countLine,
                    color = GardenCream.copy(alpha = 0.92f),
                    fontFamily = FontFamily.Serif,
                    fontStyle = FontStyle.Italic,
                    fontSize = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.alignByBaseline()
                )
            }
        } else {
            Column(
                Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(top = if (screen.height == HeightClass.EXPANDED) 40.dp else 30.dp, start = 56.dp, end = 56.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Lighter days",
                    color = GardenCream,
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Light,
                    fontSize = 34.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = countLine,
                    color = GardenCream.copy(alpha = 0.92f),
                    fontFamily = FontFamily.Serif,
                    fontStyle = FontStyle.Italic,
                    fontSize = 17.sp,
                    textAlign = TextAlign.Center
                )
            }
        }
        if (g != null && count == 0) {
            Box(
                Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 36.dp)
                    .widthIn(max = 420.dp)
                    .background(
                        Brush.radialGradient(listOf(Color(0x660E0A06), Color(0x000E0A06))),
                        shape = RoundedCornerShape(40.dp)
                    )
                    .padding(horizontal = 22.dp, vertical = 18.dp)
            ) {
                Text(
                    text = "Each time a story leaves you a little lighter, a flower grows here.",
                    color = GardenCream,
                    fontFamily = FontFamily.Serif,
                    fontStyle = FontStyle.Italic,
                    fontSize = 17.sp,
                    lineHeight = 24.sp,
                    textAlign = TextAlign.Center
                )
            }
        }

        // One italic caption at a time (planting, milestones).
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .fillMaxHeight(0.36f),
            contentAlignment = Alignment.BottomCenter
        ) {
            Text(
                text = caption,
                color = GardenCream,
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                fontSize = 18.sp,
                lineHeight = 25.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .padding(horizontal = 40.dp)
                    .graphicsLayer {
                        tick.longValue
                        alpha = sim.captionAlpha()
                    }
                    .background(
                        Brush.radialGradient(listOf(Color(0x590E0A06), Color(0x000E0A06))),
                        shape = RoundedCornerShape(30.dp)
                    )
                    .padding(horizontal = 18.dp, vertical = 10.dp)
            )
        }

        // The can chip: when the watering can stands out of view, a small cream chip in the bottom corner on the
        // can's side glides the meadow back to it.
        AnimatedVisibility(
            visible = canAway && cardIndex < 0,
            enter = fadeIn(tween(durationMillis = 280)),
            exit = fadeOut(tween(durationMillis = 200)),
            modifier = Modifier
                .align(if (canAwayLeft) Alignment.BottomStart else Alignment.BottomEnd)
                .navigationBarsPadding()
                .displayCutoutPadding()
                .padding(horizontal = 14.dp, vertical = if (short) 10.dp else 18.dp)
        ) {
            GardenCanChip(onClick = {
                view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                sim.bringCan()
                redraw()
            })
        }

        // Back arrow, top-left: a plain cream arrow (no disc) with a generous touch target.
        Box(
            Modifier
                .statusBarsPadding()
                .displayCutoutPadding()
                .padding(start = 6.dp, top = 6.dp)
                .size(56.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClickLabel = "Close the garden") { close() },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Back",
                tint = GardenCream,
                modifier = Modifier.size(26.dp)
            )
        }

        val ci = cardIndex
        if (ci >= 0) {
            val lay = sim.layout
            val kind = if (lay != null && ci < lay.n) lay.kind[ci] else 0
            val gd = garden
            val total = max(gd?.count ?: 0, gd?.days?.size ?: 0)
            val day = if (gd != null) GardenMath.dayOf(ci, total, gd.days) else -1L
            val title = if (gd != null) GardenMath.titleOf(ci, total, gd.titles) else null
            key(ci) {
                GardenKeepsake(
                    kind = kind,
                    day = day,
                    title = title,
                    calmMotion = calmMotion,
                    onDismiss = {
                        cardIndex = -1
                        sim.cardOpen = false
                        sim.lastTouch = sim.t
                    }
                )
            }
        }
    }
}

/** A small cream chip with the painted can: tapped, the meadow glides to where the can stands. */
@Composable
private fun GardenCanChip(onClick: () -> Unit) {
    val can = rememberPharmSprite(R.drawable.lw_g_can)
    Row(
        Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(GardenCream.copy(alpha = 0.94f))
            .clickable(role = Role.Button, onClickLabel = "Bring the watering can into view") { onClick() }
            .padding(start = 12.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Canvas(Modifier.size(width = 34.dp, height = 27.dp)) {
            val c = can
            if (c != null) {
                drawImage(
                    image = c,
                    srcOffset = IntOffset.Zero,
                    srcSize = IntSize(c.width, c.height),
                    dstOffset = IntOffset.Zero,
                    dstSize = IntSize(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1)),
                    filterQuality = FilterQuality.Medium
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = "Watering can",
            color = GardenSepia,
            fontFamily = FontFamily.Serif,
            fontStyle = FontStyle.Italic,
            fontSize = 14.sp,
            maxLines = 1
        )
    }
}

/** The pressed-flower keepsake: a deckle-edged card with washi tape, the pressed flower, its date and story. */
@Composable
private fun GardenKeepsake(kind: Int, day: Long, title: String?, calmMotion: Boolean, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val appear = remember { Animatable(0f) }
    var leaving by remember { mutableStateOf(false) }
    val latestDismiss by rememberUpdatedState(onDismiss)
    val card = rememberPharmSprite(R.drawable.lw_g_card)
    val tape = rememberPharmSprite(R.drawable.lw_g_tape)
    val pressed = rememberPharmSprite(gardenPressedRes(kind))
    val pressedIn = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        if (calmMotion) {
            appear.animateTo(1f, tween(durationMillis = 320))
        } else {
            appear.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessLow))
        }
    }
    LaunchedEffect(pressed) {
        if (pressed != null) pressedIn.animateTo(1f, tween(durationMillis = 260))
    }

    fun dismiss() {
        if (leaving) return
        leaving = true
        scope.launch {
            appear.animateTo(0f, tween(durationMillis = if (calmMotion) 200 else 260, easing = FastOutSlowInEasing))
            latestDismiss()
        }
    }

    BackHandler { dismiss() }

    val formatted = remember(day) {
        if (day < 0L) {
            ""
        } else {
            // A day restored from an old or damaged backup must never crash the garden.
            runCatching {
                val date = LocalDate.ofEpochDay(day)
                val pattern = if (date.year == LocalDate.now().year) "d MMMM" else "d MMMM yyyy"
                date.format(DateTimeFormatter.ofPattern(pattern, Locale.ENGLISH))
            }.getOrDefault("")
        }
    }
    val dated = formatted.isNotEmpty()
    val line1 = if (!dated) "One of your lighter days" else "Bloomed on $formatted"
    val line2: String? = when {
        !dated -> null
        title == null -> "on one of your lighter days"
        else -> "after reading"
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClickLabel = "Close the keepsake"
            ) { dismiss() }
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = gClamp(appear.value) }
                .background(Color(0x4D0B0804))
        )
        // Short landscape (a phone held sideways): the card lies on its side, the pressed flower on the left and the
        // words beside it, so nothing has to shrink below a comfortable reading size.
        val sideways = maxWidth > maxHeight && maxHeight < 520.dp
        val dropPx = with(LocalDensity.current) { maxHeight.toPx() } * 0.7f
        val cardWidth = if (sideways) {
            minOf(maxWidth * 0.86f, (maxHeight - 40.dp) * (872f / 662f), 560.dp)
        } else {
            minOf(maxWidth * 0.8f, if (maxHeight > 760.dp) 400.dp else 340.dp, maxHeight * 0.8f * (662f / 872f))
        }
        val cardHeight = if (sideways) cardWidth * (662f / 872f) else cardWidth * (872f / 662f)
        Box(
            Modifier
                .align(Alignment.Center)
                .width(cardWidth)
                .height(cardHeight)
                .graphicsLayer {
                    val a = appear.value
                    val rest = if (sideways) -2f else -3f
                    if (calmMotion) {
                        alpha = gClamp(a)
                        rotationZ = rest
                    } else {
                        alpha = gClamp(a * 2.5f)
                        translationY = -(1f - a) * dropPx
                        rotationZ = rest - (1f - a) * 7f
                    }
                }
                .semantics(mergeDescendants = true) {}
        ) {
            Canvas(Modifier.fillMaxSize()) {
                drawKeepsakePaper(card, pressed, tape, pressedIn.value, sideways)
            }
            if (sideways) {
                // The words on the right, beside the flower, centred (scrolls rather than clips at large font sizes).
                Box(
                    Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight()
                        .fillMaxWidth(0.53f)
                        .padding(start = 4.dp, end = 24.dp, top = 20.dp, bottom = 20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        Modifier.verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        KeepsakeWords(line1, line2, if (dated) title else null)
                    }
                }
            } else {
                // The words, balanced in the card's lower third (concept 3).
                Column(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .heightIn(min = cardHeight * 0.33f)
                        .padding(start = 22.dp, end = 22.dp, bottom = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    KeepsakeWords(line1, line2, if (dated) title else null)
                }
            }
        }
    }
}

/** The keepsake's lines: the date (sepia italic), "after reading", and the story's title larger in deep ink. */
@Composable
private fun KeepsakeWords(line1: String, line2: String?, title: String?) {
    Text(
        text = line1,
        color = GardenSepia,
        fontFamily = FontFamily.Serif,
        fontStyle = FontStyle.Italic,
        fontSize = 17.sp,
        lineHeight = 22.sp,
        textAlign = TextAlign.Center
    )
    if (line2 != null) {
        Text(
            text = line2,
            color = GardenSepia,
            fontFamily = FontFamily.Serif,
            fontStyle = FontStyle.Italic,
            fontSize = 16.sp,
            lineHeight = 21.sp,
            textAlign = TextAlign.Center
        )
    }
    if (title != null) {
        Spacer(Modifier.height(6.dp))
        Text(
            text = title,
            color = GardenInk,
            fontFamily = FontFamily.Serif,
            fontWeight = FontWeight.Medium,
            fontSize = 22.sp,
            lineHeight = 27.sp,
            textAlign = TextAlign.Center,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * The keepsake's paper, pressed flower and washi tape. Upright: the flower fills the upper part (concept 3).
 * [sideways]: the same paper turned a quarter round, the flower on the left ~45 %, the tape across its top.
 */
private fun DrawScope.drawKeepsakePaper(card: ImageBitmap?, pressed: ImageBitmap?, tape: ImageBitmap?, pressedAlpha: Float, sideways: Boolean) {
    val cw = size.width
    val chh = size.height
    if (card != null) {
        if (sideways) {
            // The portrait paper drawn chh x cw, turned 90 degrees about the centre to fill cw x chh.
            val cx = cw / 2f
            val cy = chh / 2f
            withTransform({ rotate(90f, Offset(cx, cy)) }) {
                drawImage(
                    image = card,
                    srcOffset = IntOffset.Zero,
                    srcSize = IntSize(card.width, card.height),
                    dstOffset = IntOffset((cx - chh / 2f).roundToInt(), (cy - cw / 2f).roundToInt()),
                    dstSize = IntSize(chh.roundToInt().coerceAtLeast(1), cw.roundToInt().coerceAtLeast(1)),
                    filterQuality = FilterQuality.Medium
                )
            }
        } else {
            drawImage(
                image = card,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(card.width, card.height),
                dstOffset = IntOffset.Zero,
                dstSize = IntSize(cw.roundToInt().coerceAtLeast(1), chh.roundToInt().coerceAtLeast(1)),
                filterQuality = FilterQuality.Medium
            )
        }
    }
    // The pressed flower (round flowers ~70 % of the area's width).
    val areaLeft = if (sideways) cw * 0.05f else 0f
    val areaW = if (sideways) cw * 0.42f else cw
    val areaTop = if (sideways) chh * 0.1f else chh * 0.07f
    val areaH = if (sideways) chh * 0.8f else chh * 0.585f
    if (pressed != null) {
        var ph2 = areaH
        var pw2 = ph2 * pressed.width / pressed.height
        val maxW = areaW * (if (sideways) 0.86f else 0.72f)
        if (pw2 > maxW) {
            pw2 = maxW
            ph2 = pw2 * pressed.height / pressed.width
        }
        drawImage(
            image = pressed,
            srcOffset = IntOffset.Zero,
            srcSize = IntSize(pressed.width, pressed.height),
            dstOffset = IntOffset((areaLeft + (areaW - pw2) / 2f).roundToInt(), (areaTop + (areaH - ph2) / 2f).roundToInt()),
            dstSize = IntSize(pw2.roundToInt().coerceAtLeast(1), ph2.roundToInt().coerceAtLeast(1)),
            alpha = pressedAlpha,
            filterQuality = FilterQuality.Medium
        )
    }
    if (tape != null) {
        val tw = if (sideways) cw * 0.3f else cw * 0.5f
        val th = tw * tape.height / tape.width
        val tcx = if (sideways) areaLeft + areaW * 0.5f else cw / 2f
        val tx = tcx - tw / 2f
        val ty = -th * 0.42f
        withTransform({ rotate(-2.5f, Offset(tcx, ty + th / 2f)) }) {
            drawImage(
                image = tape,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(tape.width, tape.height),
                dstOffset = IntOffset(tx.roundToInt(), ty.roundToInt()),
                dstSize = IntSize(tw.roundToInt().coerceAtLeast(1), th.roundToInt().coerceAtLeast(1)),
                alpha = 0.92f,
                filterQuality = FilterQuality.Medium
            )
        }
    }
}
