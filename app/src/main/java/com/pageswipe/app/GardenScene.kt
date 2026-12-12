package com.pageswipe.app

import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
private const val G_DROPS = 16
private const val G_GLINTS = 24
private const val G_SPARKLES = 6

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

private class GardenSim(val calm: Boolean, val dpx: Float, val plantMode: Boolean) {
    val rnd = java.util.Random(31337L)
    var t = 0f
    var lastNanos = -1L

    // Viewport: the plate is drawn [ph] tall and [pw] = 1.5 × [ph] wide, [top] (<= 0) from the top, panned by [pan].
    var sized = false
    var w = 0f
    var h = 0f
    var pw = 0f
    var ph = 0f
    var top = 0f
    var pan = 0f
    var panMin = 0f
    var panMax = 0f
    var insetBottom = 0f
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

    // Wandering.
    var dragging = false
    var vel = 0f
    var lastTouch = 0f
    var driftVel = 0f
    var driftDir = 1f
    var animating = false
    var animFrom = 0f
    var animTo = 0f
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

    // Watering.
    var waterAt = -100f
    var perked = true
    val dropVx = FloatArray(G_DROPS)
    val dropVy = FloatArray(G_DROPS)
    val dropS = FloatArray(G_DROPS)
    var glintAt = -100f
    var glints = 0
    val glintFlower = IntArray(G_GLINTS)
    val glintDx = FloatArray(G_GLINTS)
    val glintDy = FloatArray(G_GLINTS)
    val glintS = FloatArray(G_GLINTS)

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
        for (i in 0 until G_DROPS) {
            dropVx[i] = -(110f + 90f * rnd.nextFloat())
            dropVy[i] = -(60f + 70f * rnd.nextFloat())
            dropS[i] = 0.8f + 0.5f * rnd.nextFloat()
        }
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
        w = width
        h = height
        ph = max(height, width / 1.5f)
        pw = ph * 1.5f
        top = height - ph
        // A modest wander: only the part of the hillside around the heart (GardenMath.VIEW_LO … VIEW_HI).
        panMin = GardenMath.VIEW_LO * pw
        panMax = GardenMath.VIEW_HI * pw - width
        if (panMax < panMin) {
            val c = (GardenMath.HEART_X * pw - width / 2f).coerceIn(0f, max(0f, pw - width))
            panMin = c
            panMax = c
        }
        if (sized && oldPw > 0f) pan = (pan / oldPw * pw).coerceIn(panMin, panMax)
        sized = true
        ensurePlaced()
    }

    fun setGarden(garden: LighterGarden, lay: GardenLayout, milestoneSeen: Int, monthOfYear: Int) {
        count = garden.count
        layout = lay
        shown = lay.n
        ang = FloatArray(lay.n)
        angV = FloatArray(lay.n)
        perkAt = FloatArray(lay.n) { -100f }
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
                val f = count - 1 - b * 5
                bFlower[b] = if (f >= 0 && f < shown) f else -1
                bMode[b] = 2
            }
        }
        loaded = true
        ensurePlaced()
    }

    /** Always opens on the heart of the garden (the path, bench, lantern and the first flowers; concept 1). */
    fun ensurePlaced() {
        if (placed || !sized || !loaded) return
        if (layout == null) return
        pan = (GardenMath.HEART_X * pw - w / 2f).coerceIn(panMin, panMax)
        anchorX = pan + w / 2f
        driftDir = -1f
        placed = true
    }

    fun beginCross(img: ImageBitmap, band: Int) {
        plateB = img
        bandB = band
        crossAt = t
    }

    // ---- queries ------------------------------------------------------------------------------------------

    fun wantsFrames(): Boolean {
        if (!calm) return true
        if (dragging || abs(vel) > 0f || animating || plantPending || revealPending) return true
        if (pan < panMin || pan > panMax) return true
        if (plateB != null || (plateAt >= 0f && t - plateAt < 0.6f) || (artAt >= 0f && t - artAt < 0.6f)) return true
        if (growAt >= 0f && t < growAt + 1.6f) return true
        if (revealStart >= 0f && t < revealStart + 3.4f) return true
        if (captionAt >= 0f && t < captionAt + captionDur + 0.2f) return true
        if (t - waterAt < 3.6f) return true
        return false
    }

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

    /** Screen-space rectangle of the watering can (left, top, width, height). */
    fun canW(): Float = min(96f * dpx, w * 0.24f)
    fun canH(): Float = canW() * 245f / 314f
    fun canLeft(): Float = w - 14f * dpx - canW()
    fun canTop(): Float = h - insetBottom - 18f * dpx - canH()

    fun canTilt(p: Float): Float {
        if (calm || p < 0f) return 0f
        return when {
            p < 0.45f -> -35f * gSmooth(p / 0.45f)
            p < 2.1f -> -35f + 1.5f * sin((p - 0.45f) * 7f)
            p < 2.7f -> -35f * (1f - gSmooth((p - 2.1f) / 0.6f))
            else -> 0f
        }
    }

    /** Where the spout's tip is on screen at can time [p] (written into [out] as x, y). */
    fun spout(p: Float, out: FloatArray) {
        val cw = canW()
        val chh = canH()
        val px = canLeft() + 0.86f * cw
        val py = canTop() + 0.22f * chh
        val vx = -0.83f * cw
        val vy = 0.08f * chh
        val a = canTilt(p) * G_RAD
        val c = cos(a)
        val s = sin(a)
        out[0] = px + vx * c - vy * s
        out[1] = py + vx * s + vy * c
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
        animating = false
        driftVel = 0f
        lastTouch = t
    }

    fun dragBy(dx: Float, fx: Float, fy: Float) {
        val out = (pan <= panMin && dx > 0f) || (pan >= panMax && dx < 0f)
        pan = (pan - if (out) dx * 0.35f else dx).coerceIn(panMin - 0.22f * w, panMax + 0.22f * w)
        lastTouch = t
        if (!calm) brush(fx, fy, dx)
    }

    fun dragEnd(vx: Float) {
        dragging = false
        val cap = 5200f * dpx / 2.625f
        vel = (-vx).coerceIn(-cap, cap)
        if (abs(vel) < 30f) vel = 0f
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

    fun water(): Boolean {
        if (t - waterAt < 4.8f) return false
        waterAt = t
        perked = false
        return true
    }

    fun canHit(x: Float, y: Float): Boolean {
        val m = 10f * dpx
        return x > canLeft() - m && x < canLeft() + canW() + m && y > canTop() - m && y < canTop() + canH() + m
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
        stepWater()
        if (!calm) {
            stepButterflies(dt)
            stepSparrow()
            stepParticles(dt)
        }
        if (plateB != null && t - crossAt >= G_CROSSFADE) {
            plateA = plateB
            bandA = bandB
            plateB = null
            bandB = -1
        }
    }

    private fun animatePan(target: Float, seconds: Float) {
        val to = target.coerceIn(panMin, panMax)
        if (calm || seconds <= 0f) {
            pan = to
            animating = false
            return
        }
        animFrom = pan
        animTo = to
        animAt = t
        animDur = seconds
        animating = true
        vel = 0f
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
                val inView = fx > pan + 0.14f * w && fx < pan + 0.86f * w
                if (!inView) animatePan(fx - w / 2f, 1.4f)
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
            animatePan(fx * pw - w / 2f, 1.3f)
            caption(GardenMath.milestoneCaption(level), t + 1.3f, 3.5f)
            seenToWrite = level
        }
    }

    private fun stepPan(dt: Float) {
        if (animating) {
            val p = (t - animAt) / animDur
            if (p >= 1f) {
                pan = animTo
                animating = false
            } else {
                pan = gLerp(animFrom, animTo, gSmooth(p))
            }
            lastTouch = t
            return
        }
        if (dragging) return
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

    private fun stepWater() {
        if (perked) return
        val p = t - waterAt
        if (p < (if (calm) 0.15f else 1.6f)) return
        perked = true
        val lay = layout ?: return
        for (i in 0 until glintOf.size) glintOf[i] = -1
        glints = 0
        glintAt = t
        // The visible flowers perk up left to right; about ten of them glisten.
        var visible = 0
        for (i in 0 until shown) {
            val sx = lay.x[i] * pw - pan
            if (sx < -20f * dpx || sx > w + 20f * dpx || !flowerVisible(lay, i)) continue
            visible++
            if (!calm) perkAt[i] = t + 0.5f * gClamp(sx / w)
        }
        if (visible == 0) return
        var picked = 0
        var guard = 0
        while (picked < 10 && guard < 400 && glints + 2 <= G_GLINTS) {
            guard++
            val i = rnd.nextInt(shown)
            val sx = lay.x[i] * pw - pan
            if (sx < 0f || sx > w || glintOf[i] >= 0 || !flowerVisible(lay, i)) continue
            glintOf[i] = glints
            val drops = if (rnd.nextFloat() < 0.4f) 3 else 2
            for (d in 0 until drops) {
                if (glints >= G_GLINTS) break
                glintFlower[glints] = i
                glintDx[glints] = (rnd.nextFloat() - 0.5f) * 0.5f
                glintDy[glints] = (rnd.nextFloat() - 0.5f) * 0.35f
                glintS[glints] = 0.7f + 0.6f * rnd.nextFloat()
                glints++
            }
            picked++
            if (picked >= visible) break
        }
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
        if (count >= 14 && t > bunnyTwitchAt + 3f && rnd.nextFloat() < 0.01f) bunnyTwitchAt = t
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

private fun DrawScope.drawGardenFrame(s: GardenSim, scrim: Brush, scratch: FloatArray) {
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
    if (life != null && s.placed) drawGardenScreenLife(s, life, scratch)
    drawRect(brush = scrim, size = Size(size.width, size.height * 0.3f))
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

    // Where the sleeping bunny goes tonight: by the bench, else by the lantern, else beside the first flower.
    val bunnyNight = life != null && s.count >= 14 && s.night > 0.01f
    val sleepAfter = when {
        s.level >= GardenMath.LEVEL_TREE -> -1 - GardenLayout.EXTRA_BENCH
        s.level >= GardenMath.LEVEL_LANTERN -> -1 - GardenLayout.EXTRA_LANTERN
        else -> 0
    }

    val order = lay.order
    for (k in order.indices) {
        val id = order[k]
        if (id >= 0) {
            if (id >= s.shown) continue
            val bx = lay.x[id] * pw
            if (bx < left || bx > right) continue
            drawGardenFlower(s, art, life, lay, id, aa)
        } else {
            drawGardenExtra(s, art, life, -1 - id, aa, day)
        }
        if (bunnyNight && id == sleepAfter && life != null) drawSleepingBunny(s, life, lay, aa)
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
    if (g >= 0) {
        val age = s.t - s.glintAt
        val ga = gSmooth(age / 0.25f) * gSmooth((3f - age) / 1.2f)
        if (ga > 0.004f) {
            var k = g
            while (k < s.glints && s.glintFlower[k] == i) {
                val d = max(3f * s.dpx, 0.05f * fh * s.glintS[k])
                drawGardenSprite(life.drop, hx + s.glintDx[k] * fh * 0.45f, hy + s.glintDy[k] * fh * 0.45f, d, 0.5f, 0.5f, 0f, false, 1f, 1.1f, ga * aa, s.filterAt(hx, hy))
                k++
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
            // The bunny sits in the meadow by day with a tiny twitch (night: asleep, see drawSleepingBunny).
            if (life == null || s.count < 14 || day <= 0.01f) return
            val bh = GardenMath.bunnyH() * s.ph
            val p = (s.t - s.bunnyTwitchAt) / 0.35f
            val tw = if (s.calm || p <= 0f || p >= 1f) 0f else sin(p * G_TAU)
            drawGardenSprite(life.bunnySit, GardenMath.BUNNY_X * pw, GardenMath.BUNNY_Y * ph, bh, 0.5f, 0.97f, 3f * tw, false, 1f, 1f + 0.02f * abs(tw), day * aa, s.filterAt(GardenMath.BUNNY_X * pw, GardenMath.BUNNY_Y * ph))
        }
    }
}

private fun DrawScope.drawSleepingBunny(s: GardenSim, life: GardenLifeArt, lay: GardenLayout, aa: Float) {
    var x: Float
    var y: Float
    // Curled up by the bench (or by the lantern before the bench grows), in the lantern's warm light (concept 2).
    when {
        s.level >= GardenMath.LEVEL_LANTERN -> {
            x = GardenMath.sleepX(s.level)
            y = GardenMath.sleepY(s.level)
        }
        lay.n > 0 -> {
            x = lay.x[0] + 0.035f
            y = lay.y[0] + 0.004f
        }
        else -> return
    }
    val bh = GardenMath.sleepH(y) * s.ph
    x *= s.pw
    y *= s.ph
    val breathe = if (s.calm) 1f else 1f + 0.018f * sin(s.t * 1.5f)
    drawGardenSprite(life.bunnySleep, x, y, bh, 0.55f, 0.95f, 0f, false, 1f, breathe, s.night * aa, s.filterAt(x, y))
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
private fun DrawScope.drawGardenScreenLife(s: GardenSim, life: GardenLifeArt, scratch: FloatArray) {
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
    // The watering can, resting in the corner; tapped, it tips and pours.
    val cw = s.canW()
    val chh = s.canH()
    val cl = s.canLeft()
    val ct = s.canTop()
    val p = s.t - s.waterAt
    val tilt = s.canTilt(p)
    val px = cl + 0.86f * cw
    val py = ct + 0.22f * chh
    withTransform({ rotate(tilt, Offset(px, py)) }) {
        drawImage(
            image = life.can,
            srcOffset = IntOffset.Zero,
            srcSize = IntSize(life.can.width, life.can.height),
            dstOffset = IntOffset(cl.roundToInt(), ct.roundToInt()),
            dstSize = IntSize(cw.roundToInt().coerceAtLeast(1), chh.roundToInt().coerceAtLeast(1)),
            alpha = aa,
            colorFilter = s.moon[(s.night * 7f).roundToInt().coerceIn(0, 7)],
            filterQuality = FilterQuality.Medium
        )
    }
    if (!s.calm && p > 0.35f && p < 3f) {
        for (k in 0 until G_DROPS) {
            val e = 0.42f + k * 0.075f
            val tau = p - e
            if (tau < 0f || tau > 1f) continue
            s.spout(e, scratch)
            val x = scratch[0] + s.dropVx[k] * s.dpx * tau
            val y = scratch[1] + s.dropVy[k] * s.dpx * tau + 0.5f * 520f * s.dpx * tau * tau
            if (y > h) continue
            val d = 5f * s.dpx * s.dropS[k]
            drawGardenSprite(life.drop, x, y, d, 0.5f, 0.5f, 0f, false, 0.8f, 1.25f, gSmooth((1f - tau) / 0.25f) * aa, s.moon[(s.night * 7f).roundToInt().coerceIn(0, 7)])
        }
    }
}

// ---------------------------------------------------------------------------------------------------------------
// The composables
// ---------------------------------------------------------------------------------------------------------------

/** The garden full screen above the app (from the Pharmacy home's "Lighter days" card). */
@Composable
internal fun LighterGardenDialog(calmMotion: Boolean, onClose: () -> Unit) {
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { runCatching { dialogWindow?.setDimAmount(0f) } }
        GardenScene(calmMotion = calmMotion, plant = false, hold = false, onClose = onClose)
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
    val navBottom = WindowInsets.navigationBars.getBottom(LocalDensity.current).toFloat()
    val sim = remember { GardenSim(calmMotion, densityValue, plant) }
    sim.insetBottom = navBottom
    val tick = remember { mutableLongStateOf(0L) }
    val wake = remember { Channel<Unit>(Channel.CONFLATED) }
    val scratch = remember { FloatArray(2) }
    val latestClose by rememberUpdatedState(onClose)

    var garden by remember { mutableStateOf<LighterGarden?>(null) }
    var caption by remember { mutableStateOf("") }
    var cardIndex by remember { mutableIntStateOf(-1) }
    var closing by remember { mutableStateOf(false) }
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
            if (now != current && sim.plateB == null) {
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
            val write = sim.seenToWrite
            if (write != 0) {
                sim.seenToWrite = 0
                LighterDays.setMilestoneSeen(context, if (write < 0) sim.level else write)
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
                    val tracker = VelocityTracker()
                    detectDragGestures(
                        onDragStart = {
                            tracker.resetTracking()
                            sim.dragStart()
                            wake.trySend(Unit)
                        },
                        onDragEnd = {
                            val v = tracker.calculateVelocity()
                            sim.dragEnd(v.x)
                            wake.trySend(Unit)
                        },
                        onDragCancel = {
                            sim.dragEnd(0f)
                            wake.trySend(Unit)
                        },
                        onDrag = { change, amount ->
                            tracker.addPosition(change.uptimeMillis, change.position)
                            change.consume()
                            sim.dragBy(amount.x, change.position.x, change.position.y)
                            wake.trySend(Unit)
                        }
                    )
                }
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { pos ->
                        if (sim.canHit(pos.x, pos.y)) {
                            water()
                        } else {
                            val i = sim.flowerAt(pos.x, pos.y)
                            if (i >= 0) openCard(i)
                        }
                    })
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
                        drawGardenFrame(sim, scrim, scratch)
                    }
                }
        )

        // Header: crisp serif, no shadow (the scrim above keeps it readable).
        Column(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(top = 30.dp, start = 56.dp, end = 56.dp),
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

        // Back arrow, top-left: a plain cream arrow (no disc) with a generous touch target.
        Box(
            Modifier
                .statusBarsPadding()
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
            val date = LocalDate.ofEpochDay(day)
            val pattern = if (date.year == LocalDate.now().year) "d MMMM" else "d MMMM yyyy"
            date.format(DateTimeFormatter.ofPattern(pattern, Locale.ENGLISH))
        }
    }
    val line1 = if (day < 0L) "One of your lighter days" else "Bloomed on $formatted"
    val line2: String? = when {
        day < 0L -> null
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
        val cardWidth = minOf(maxWidth * 0.8f, 340.dp, maxHeight * 0.8f * (662f / 872f))
        val dropPx = with(LocalDensity.current) { maxHeight.toPx() } * 0.7f
        Box(
            Modifier
                .align(Alignment.Center)
                .width(cardWidth)
                .aspectRatio(662f / 872f)
                .graphicsLayer {
                    val a = appear.value
                    if (calmMotion) {
                        alpha = gClamp(a)
                        rotationZ = -3f
                    } else {
                        alpha = gClamp(a * 2.5f)
                        translationY = -(1f - a) * dropPx
                        rotationZ = -3f - (1f - a) * 7f
                    }
                }
                .semantics(mergeDescendants = true) {}
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val cw = size.width
                val chh = size.height
                val c = card
                if (c != null) {
                    drawImage(
                        image = c,
                        srcOffset = IntOffset.Zero,
                        srcSize = IntSize(c.width, c.height),
                        dstOffset = IntOffset.Zero,
                        dstSize = IntSize(cw.roundToInt(), chh.roundToInt()),
                        filterQuality = FilterQuality.Medium
                    )
                }
                val pr = pressed
                if (pr != null) {
                    // The pressed flower fills the upper part of the card (round flowers ~70 % of its width).
                    val areaTop = chh * 0.07f
                    val areaH = chh * 0.585f
                    var ph2 = areaH
                    var pw2 = ph2 * pr.width / pr.height
                    if (pw2 > cw * 0.72f) {
                        pw2 = cw * 0.72f
                        ph2 = pw2 * pr.height / pr.width
                    }
                    drawImage(
                        image = pr,
                        srcOffset = IntOffset.Zero,
                        srcSize = IntSize(pr.width, pr.height),
                        dstOffset = IntOffset(((cw - pw2) / 2f).roundToInt(), (areaTop + (areaH - ph2) / 2f).roundToInt()),
                        dstSize = IntSize(pw2.roundToInt().coerceAtLeast(1), ph2.roundToInt().coerceAtLeast(1)),
                        alpha = pressedIn.value,
                        filterQuality = FilterQuality.Medium
                    )
                }
                val tp = tape
                if (tp != null) {
                    val tw = cw * 0.5f
                    val th = tw * tp.height / tp.width
                    val tx = (cw - tw) / 2f
                    val ty = -th * 0.42f
                    withTransform({ rotate(-2.5f, Offset(cw / 2f, ty + th / 2f)) }) {
                        drawImage(
                            image = tp,
                            srcOffset = IntOffset.Zero,
                            srcSize = IntSize(tp.width, tp.height),
                            dstOffset = IntOffset(tx.roundToInt(), ty.roundToInt()),
                            dstSize = IntSize(tw.roundToInt().coerceAtLeast(1), th.roundToInt().coerceAtLeast(1)),
                            alpha = 0.92f,
                            filterQuality = FilterQuality.Medium
                        )
                    }
                }
            }
            // The words, balanced in the card's lower third (concept 3).
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .heightIn(min = cardWidth * (872f / 662f) * 0.33f)
                    .padding(start = 22.dp, end = 22.dp, bottom = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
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
                if (title != null && day >= 0L) {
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
        }
    }
}
