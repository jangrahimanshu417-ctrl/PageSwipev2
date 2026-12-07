package com.pageswipe.app

import android.content.Context
import android.graphics.Bitmap
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sign

// ---------------------------------------------------------------------------
// v2.6 effects: one shared tilt sensor for the app, the gold-foil sheen on covers,
// the silk ribbon bookmark, paper grain, deckled edges and ink bleed.
// ---------------------------------------------------------------------------

/**
 * Phone tilt relative to how it is usually held, each in -1..1. Read only while drawing (inside
 * graphicsLayer / draw lambdas) so tilting never recomposes. v2.8.2: the sensor only sets a target;
 * a frame-synced, critically damped follower moves [roll] and [pitch], so motion is smooth at any
 * display refresh rate and settles without overshoot.
 */
@Stable
class TiltState {
    var roll by mutableFloatStateOf(0f)
    var pitch by mutableFloatStateOf(0f)
    internal var targetRoll = 0f
    internal var targetPitch = 0f
    internal val wake = Channel<Unit>(Channel.CONFLATED)
}

/** The one app-wide tilt source; null when tilt effects are off (calm motion, room depth Off) or not provided. */
val LocalTilt = staticCompositionLocalOf<TiltState?> { null }

private class TiltListener(private val state: TiltState, private val rotationVector: Boolean) : SensorEventListener {
    private val matrix = FloatArray(9)
    private var lastNanos = 0L
    private var filtRoll = 0f
    private var filtPitch = 0f
    private var baseRoll = Float.NaN
    private var basePitch = Float.NaN

    override fun onSensorChanged(event: SensorEvent) {
        // "Up" in the phone's own axes: smooth at every angle (no gimbal jumps when the phone is upright).
        val upX: Float
        val upY: Float
        if (rotationVector) {
            SensorManager.getRotationMatrixFromVector(matrix, event.values)
            upX = matrix[6]
            upY = matrix[7]
        } else {
            upX = (event.values[0] / SensorManager.GRAVITY_EARTH).coerceIn(-1f, 1f)
            upY = (event.values[1] / SensorManager.GRAVITY_EARTH).coerceIn(-1f, 1f)
        }
        val rawRoll = -upX
        val rawPitch = upY
        val now = event.timestamp
        val dt = if (lastNanos == 0L) 0f else ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.1f)
        lastNanos = now
        if (baseRoll.isNaN()) {
            baseRoll = rawRoll
            basePitch = rawPitch
            filtRoll = rawRoll
            filtPitch = rawPitch
        }
        // Low-pass (heavier for the noisier accelerometer), then a slow drift of the rest position home.
        val lpTau = if (rotationVector) 0.04f else 0.12f
        val lp = 1f - exp(-dt / lpTau)
        filtRoll += (rawRoll - filtRoll) * lp
        filtPitch += (rawPitch - filtPitch) * lp
        val home = 1f - exp(-dt / 5f)
        baseRoll += (filtRoll - baseRoll) * home
        basePitch += (filtPitch - basePitch) * home
        state.targetRoll = deadZone((filtRoll - baseRoll) / 0.35f)
        state.targetPitch = deadZone((filtPitch - basePitch) / 0.35f)
        state.wake.trySend(Unit)
    }

    /** Hand tremor stays still: a small soft dead-zone, then the usual range. */
    private fun deadZone(v: Float): Float {
        val a = abs(v)
        if (a <= TILT_DEAD_ZONE) return 0f
        return (sign(v) * (a - TILT_DEAD_ZONE) / (1f - TILT_DEAD_ZONE)).coerceIn(-1f, 1f)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}

private const val TILT_DEAD_ZONE = 0.035f

/** Follower stiffness (rad/s): about 0.45 s to settle, no overshoot. */
private const val TILT_OMEGA = 9f

/**
 * Registers ONE tilt listener (game rotation vector, else accelerometer, at the game rate) while the
 * screen is resumed and [enabled]; unregisters on pause, when disabled and when it leaves the
 * composition. A frame loop eases the drawn values towards the sensor and sleeps once they settle.
 */
@Composable
fun rememberTiltState(enabled: Boolean): TiltState {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val state = remember { TiltState() }
    DisposableEffect(enabled, lifecycleOwner) {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val rotation = sm?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
        val sensor = rotation ?: sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val listener = TiltListener(state, rotation != null)
        var registered = false
        fun register() {
            if (!registered && enabled && sm != null && sensor != null) {
                registered = sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
            }
        }
        fun unregister() {
            if (registered) {
                sm?.unregisterListener(listener)
                registered = false
            }
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> register()
                Lifecycle.Event.ON_PAUSE -> unregister()
                else -> Unit
            }
        }
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) register()
        lifecycleOwner.lifecycle.addObserver(observer)
        if (!enabled) {
            state.targetRoll = 0f
            state.targetPitch = 0f
            state.wake.trySend(Unit)
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            unregister()
        }
    }
    LaunchedEffect(state) {
        var vRoll = 0f
        var vPitch = 0f
        var last = 0L
        while (true) {
            val settled = abs(state.targetRoll - state.roll) < 0.0005f && abs(state.targetPitch - state.pitch) < 0.0005f &&
                abs(vRoll) < 0.004f && abs(vPitch) < 0.004f
            if (settled) {
                if (state.roll != state.targetRoll) state.roll = state.targetRoll
                if (state.pitch != state.targetPitch) state.pitch = state.targetPitch
                vRoll = 0f
                vPitch = 0f
                last = 0L
                state.wake.receive()
                continue
            }
            val now = withFrameNanos { it }
            val dt = if (last == 0L) 1f / 60f else ((now - last) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
            last = now
            // Exact critically damped step towards the target (frame-rate independent).
            val e = exp(-TILT_OMEGA * dt)
            val dr = state.roll - state.targetRoll
            val kr = (vRoll + TILT_OMEGA * dr) * dt
            state.roll = state.targetRoll + (dr + kr) * e
            vRoll = (vRoll - TILT_OMEGA * kr) * e
            val dp = state.pitch - state.targetPitch
            val kp = (vPitch + TILT_OMEGA * dp) * dt
            state.pitch = state.targetPitch + (dp + kp) * e
            vPitch = (vPitch - TILT_OMEGA * kp) * e
        }
    }
    return state
}

// ---------------------------------------------------------------------------
// Gold foil
// ---------------------------------------------------------------------------

/**
 * A narrow diagonal band of gold-leaf light that slides across a cover as the phone tilts.
 * Nothing is drawn with calm motion or without a tilt source.
 */
@Composable
fun GoldFoilSheen(modifier: Modifier = Modifier, tint: Color = Color(0xFFFFE2A0)) {
    val tilt = LocalTilt.current ?: return
    if (LocalRoomEffects.current.calmMotion) return
    Canvas(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val w = size.width
                val h = size.height
                val brush = Brush.linearGradient(
                    0f to Color.Transparent,
                    0.44f to Color.Transparent,
                    0.475f to tint.copy(alpha = 0.10f),
                    0.5f to Color(0xFFFFF6D8).copy(alpha = 0.26f),
                    0.525f to tint.copy(alpha = 0.10f),
                    0.56f to Color.Transparent,
                    1f to Color.Transparent,
                    start = Offset(-w, -h),
                    end = Offset(2f * w, 2f * h)
                )
                onDrawBehind { // kt_check:ignore (CacheDrawScope member)
                    val dx = (tilt.roll * 0.9f + tilt.pitch * 0.35f) * w
                    val dy = (tilt.roll * 0.35f + tilt.pitch * 0.9f) * h
                    clipRect {
                        translate(left = dx, top = dy) {
                            drawRect(brush, topLeft = Offset(-w, -h), size = Size(3f * w, 3f * h))
                        }
                    }
                }
            }
    ) { }
}

/** 2–4 dp parallax for the cover image itself (scaled up slightly so no edge shows). */
fun Modifier.coverParallax(tilt: TiltState?, calmMotion: Boolean): Modifier {
    if (tilt == null || calmMotion) return this
    return this.graphicsLayer {
        val shift = 3.dp.toPx()
        scaleX = 1.05f
        scaleY = 1.05f
        translationX = tilt.roll * shift
        translationY = tilt.pitch * shift
    }
}

// ---------------------------------------------------------------------------
// Silk ribbon bookmark
// ---------------------------------------------------------------------------

/**
 * A silk ribbon hanging from its top edge. It sways (one spring on one angle) with the scroll speed
 * of [scrollValue] and with phone tilt; still with calm motion. V-cut tail and a soft sheen.
 */
@Composable
fun SilkRibbon(color: Color, modifier: Modifier = Modifier, scrollValue: (() -> Int)? = null) {
    val calm = LocalRoomEffects.current.calmMotion
    val tilt = LocalTilt.current
    val angle = remember { Animatable(0f) }
    LaunchedEffect(calm, tilt, scrollValue) {
        if (calm) {
            angle.snapTo(0f)
            return@LaunchedEffect
        }
        var last = scrollValue?.invoke() ?: 0
        snapshotFlow { Pair(scrollValue?.invoke() ?: 0, tilt?.roll ?: 0f) }.collectLatest { pair ->
            val delta = (pair.first - last).toFloat()
            last = pair.first
            val rest = (pair.second * 14f).coerceIn(-14f, 14f)
            if (delta != 0f) {
                val kick = (rest - delta * 0.25f).coerceIn(-22f, 22f)
                angle.animateTo(kick, spring(dampingRatio = 0.5f, stiffness = 120f))
            }
            angle.animateTo(rest, spring(dampingRatio = 0.22f, stiffness = 40f))
        }
    }
    val dark = remember(color) { androidx.compose.ui.graphics.lerp(color, Color.Black, 0.35f) }
    val light = remember(color) { androidx.compose.ui.graphics.lerp(color, Color.White, 0.35f) }
    Canvas(
        modifier = modifier.graphicsLayer {
            rotationZ = angle.value
            transformOrigin = TransformOrigin(0.5f, 0f)
        }
    ) {
        val w = size.width
        val h = size.height
        val notch = w * 0.7f
        val ribbon = Path().apply {
            moveTo(0f, 0f)
            lineTo(w, 0f)
            lineTo(w, h)
            lineTo(w / 2f, h - notch)
            lineTo(0f, h)
            close()
        }
        translate(left = w * 0.12f, top = w * 0.12f) {
            drawPath(ribbon, Color.Black.copy(alpha = 0.18f))
        }
        drawPath(
            ribbon,
            brush = Brush.horizontalGradient(
                0f to dark,
                0.3f to color,
                0.55f to light,
                0.75f to color,
                1f to dark
            )
        )
        // Fine woven sheen lines.
        val step = max(2f, h / 18f)
        var y = step
        while (y < h - notch) {
            drawLine(Color.White.copy(alpha = 0.06f), Offset(0f, y), Offset(w, y + step * 0.4f), strokeWidth = 0.6f)
            y += step
        }
    }
}

// ---------------------------------------------------------------------------
// Paper you can feel
// ---------------------------------------------------------------------------

object PaperGrain {
    private const val SIZE = 128
    private var cached: ImageBitmap? = null

    /** A small tile of fine neutral grain, generated once. */
    fun bitmap(): ImageBitmap {
        cached?.let { return it }
        val bmp = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(SIZE * SIZE)
        val rng = java.util.Random(1847L)
        for (i in pixels.indices) {
            val light = rng.nextBoolean()
            val v = if (light) 230 + rng.nextInt(25) else rng.nextInt(40)
            val a = rng.nextInt(70)
            pixels[i] = (a shl 24) or (v shl 16) or (v shl 8) or v
        }
        bmp.setPixels(pixels, 0, SIZE, 0, 0, SIZE, SIZE)
        val image = bmp.asImageBitmap()
        cached = image
        return image
    }
}

/** Tiled paper grain drawn just above the background (under the content). */
fun Modifier.paperGrain(enabled: Boolean, alpha: Float = 0.35f): Modifier =
    if (!enabled) {
        this
    } else {
        this.drawWithCache {
            val brush = ShaderBrush(ImageShader(PaperGrain.bitmap(), TileMode.Repeated, TileMode.Repeated))
            onDrawBehind { // kt_check:ignore (CacheDrawScope member)
                drawRect(brush, alpha = alpha)
            }
        }
    }

/** Rough, hand-torn paper edges (deterministic, so they don't change between frames). */
class DeckledEdgeShape(private val seed: Int = 11, private val depth: Dp = 2.dp, private val step: Dp = 5.dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val d = with(density) { depth.toPx() }
        val s = with(density) { step.toPx() }.coerceAtLeast(2f)
        val rng = java.util.Random(seed.toLong())
        val w = size.width
        val h = size.height
        val path = Path()
        path.moveTo(d * rng.nextFloat(), d * rng.nextFloat())
        var x = s
        while (x < w) {
            path.lineTo(x, d * rng.nextFloat())
            x += s * (0.6f + rng.nextFloat() * 0.8f)
        }
        var y = s
        while (y < h) {
            path.lineTo(w - d * rng.nextFloat(), y)
            y += s * (0.6f + rng.nextFloat() * 0.8f)
        }
        x = w - s
        while (x > 0f) {
            path.lineTo(x, h - d * rng.nextFloat())
            x -= s * (0.6f + rng.nextFloat() * 0.8f)
        }
        y = h - s
        while (y > 0f) {
            path.lineTo(d * rng.nextFloat(), y)
            y -= s * (0.6f + rng.nextFloat() * 0.8f)
        }
        path.close()
        return Outline.Generic(path)
    }
}

/**
 * v2.9.0: no more blurred "ink bleed" behind headings. It read as a grey shadow behind text on the
 * parchment pages and cards. Kept as a function (callers unchanged) but it now draws nothing.
 */
@Suppress("UNUSED_PARAMETER")
fun inkBleedShadow(textColor: Color): Shadow = Shadow.None
