package com.pageswipe.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin

// ---------------------------------------------------------------------------------------------------------------
// v3.1.0 Easter egg "Secret prescription": typing "leafwhirl" in the Pharmacy's "Type how you feel" box unrolls a
// parchment slip, "Rx: one leaf swirl, taken whenever needed", then a short gold-leaf storm (32 leaves, precomputed,
// one Canvas, ~2.2 s) swirls out of it and fades. Tap anywhere to close. calmMotion: the slip fades in, no storm.
// ---------------------------------------------------------------------------------------------------------------

internal const val SECRET_PRESCRIPTION_TEXT = "Rx: one leaf swirl, taken whenever needed"

/** True when the typed feeling is the secret word (case-insensitive, trimmed). */
internal fun isSecretPrescription(text: String): Boolean = text.trim().equals("leafwhirl", ignoreCase = true)

private val SecretParchment = Color(0xFFF4E6C4)
private val SecretParchmentDeep = Color(0xFFE3CB98)
private val SecretInk = Color(0xFF3A2A18)
private val SecretRod = Color(0xFF6B4528)
private val SecretRodLight = Color(0xFF9A6B42)
private val SecretGold = Color(0xFFC9A253)

private const val STORM_LEAVES = 32
private const val STORM_MS = 2200

private val StormColors: Array<Color> = arrayOf(
    Color(0xFFE2C27A), Color(0xFFC9A253), Color(0xFFF3D98B), Color(0xFFB8862F), Color(0xFFEBC66B)
)

/** The storm's leaves, made once: direction, reach, swirl, spin, size, colour and a small start delay. */
private class LeafStorm {
    val angle = FloatArray(STORM_LEAVES)
    val reach = FloatArray(STORM_LEAVES)
    val swirl = FloatArray(STORM_LEAVES)
    val swirlPhase = FloatArray(STORM_LEAVES)
    val spin = FloatArray(STORM_LEAVES)
    val start = FloatArray(STORM_LEAVES)
    val size = FloatArray(STORM_LEAVES)
    val color = IntArray(STORM_LEAVES)
    val delayAt = FloatArray(STORM_LEAVES)

    init {
        val rnd = java.util.Random(20261211L)
        for (i in 0 until STORM_LEAVES) {
            angle[i] = (i / STORM_LEAVES.toFloat()) * 6.2831855f + (rnd.nextFloat() - 0.5f) * 0.5f
            reach[i] = 0.35f + 0.5f * rnd.nextFloat()
            swirl[i] = 0.03f + 0.06f * rnd.nextFloat()
            swirlPhase[i] = rnd.nextFloat() * 6.2831855f
            spin[i] = (if (rnd.nextBoolean()) 1f else -1f) * (220f + 360f * rnd.nextFloat())
            start[i] = rnd.nextFloat() * 360f
            size[i] = 0.7f + 0.6f * rnd.nextFloat()
            color[i] = rnd.nextInt(StormColors.size)
            delayAt[i] = rnd.nextFloat() * 0.22f
        }
    }
}

private fun secretClamp(x: Float): Float = if (x < 0f) 0f else if (x > 1f) 1f else x

private fun secretEaseOut(x: Float): Float {
    val c = 1f - secretClamp(x)
    return 1f - c * c * c
}

/** The secret slip over a soft scrim; tap anywhere (or Back) calls [onDismiss]. */
@Composable
internal fun SecretPrescriptionOverlay(calmMotion: Boolean, onDismiss: () -> Unit) {
    val appear = remember { Animatable(0f) }
    val unroll = remember { Animatable(if (calmMotion) 1f else 0f) }
    val storm = remember { Animatable(0f) }
    val paperH = remember { mutableIntStateOf(0) }
    val leaves = remember { LeafStorm() }
    val leaf = remember {
        // A unit leaf pointing up (length 2, width ~0.9), drawn scaled.
        val p = Path()
        p.moveTo(0f, -1f)
        p.cubicTo(0.55f, -0.55f, 0.5f, 0.45f, 0f, 1f)
        p.cubicTo(-0.5f, 0.45f, -0.55f, -0.55f, 0f, -1f)
        p.close()
        p
    }

    LaunchedEffect(Unit) {
        if (calmMotion) {
            appear.animateTo(1f, tween(durationMillis = 300))
            return@LaunchedEffect
        }
        launch { appear.animateTo(1f, tween(durationMillis = 280, easing = FastOutSlowInEasing)) }
        delay(160L)
        launch { unroll.animateTo(1f, tween(durationMillis = 720, easing = FastOutSlowInEasing)) }
        delay(520L)
        storm.animateTo(1f, tween(durationMillis = STORM_MS, easing = LinearEasing))
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) { detectTapGestures(onTap = { onDismiss() }) }
                .drawBehind { drawRect(Color(0xFF140C06), alpha = 0.62f * appear.value) },
            contentAlignment = Alignment.Center
        ) {
            Column(
                Modifier
                    .widthIn(max = 340.dp)
                    .fillMaxWidth(0.84f)
                    .graphicsLayer { alpha = appear.value },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                SecretRodBar()
                Box(
                    Modifier
                        .fillMaxWidth(0.94f)
                        .onSizeChanged { paperH.intValue = it.height }
                        .drawWithContent {
                            clipRect(bottom = size.height * unroll.value) {
                                this@drawWithContent.drawContent()
                            }
                        }
                        .drawWithCache {
                            val w = size.width
                            val h = size.height
                            val paper = Brush.verticalGradient(listOf(SecretParchment, SecretParchmentDeep, SecretParchment))
                            val edge = Brush.horizontalGradient(
                                0f to Color(0x33704A20),
                                0.08f to Color(0x00704A20),
                                0.92f to Color(0x00704A20),
                                1f to Color(0x33704A20)
                            )
                            val frame = Stroke(width = 1f)
                            onDrawBehind { // kt_check:ignore (CacheDrawScope member)
                                drawRect(brush = paper)
                                drawRect(brush = edge)
                                drawRect(SecretGold, topLeft = Offset(w * 0.06f, h * 0.1f), size = Size(w * 0.88f, h * 0.8f), style = frame, alpha = 0.45f)
                            }
                        }
                        .padding(horizontal = 26.dp, vertical = 30.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = SECRET_PRESCRIPTION_TEXT,
                            color = SecretInk,
                            fontFamily = FontFamily.Serif,
                            fontStyle = FontStyle.Italic,
                            fontSize = 22.sp,
                            lineHeight = 30.sp,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(16.dp))
                        PharmacyWaxSeal(Modifier.size(44.dp))
                    }
                }
                SecretRodBar(
                    Modifier.graphicsLayer {
                        translationY = -(1f - unroll.value) * paperH.intValue
                    }
                )
            }
            if (!calmMotion) {
                Canvas(Modifier.fillMaxSize()) {
                    val t = storm.value
                    if (t <= 0f || t >= 1f) return@Canvas
                    val w = size.width
                    val h = size.height
                    val cx = w * 0.5f
                    val cy = h * 0.5f
                    val span = if (w < h) w else h
                    val leafPx = 7.dp.toPx()
                    val fadeAll = 1f - secretClamp((t - 0.72f) / 0.28f)
                    for (i in 0 until STORM_LEAVES) {
                        val u = secretClamp((t - leaves.delayAt[i]) / (1f - leaves.delayAt[i]))
                        if (u <= 0f) continue
                        val e = secretEaseOut(u)
                        val a = leaves.angle[i] + u * 1.6f
                        val r = span * leaves.reach[i] * e
                        val sway = sin(u * 9f + leaves.swirlPhase[i]) * span * leaves.swirl[i]
                        val x = cx + cos(a) * r + sway
                        val y = cy + sin(a) * r * 0.8f + u * u * h * 0.22f
                        val alpha = secretClamp(u / 0.08f) * fadeAll
                        if (alpha <= 0.01f) continue
                        val s = leafPx * leaves.size[i]
                        val tone = StormColors[leaves.color[i]]
                        withTransform({
                            translate(x, y)
                            rotate(leaves.start[i] + leaves.spin[i] * u, Offset.Zero)
                            scale(s * 0.62f, s, Offset.Zero)
                        }) {
                            drawPath(leaf, tone, alpha = alpha)
                            drawLine(SecretRod, Offset(0f, -0.8f), Offset(0f, 0.9f), strokeWidth = 0.08f, alpha = alpha * 0.55f)
                        }
                    }
                }
            }
        }
    }
}

/** A wooden roller with brass ends, top and bottom of the slip. */
@Composable
private fun SecretRodBar(modifier: Modifier = Modifier) {
    Spacer(
        modifier
            .fillMaxWidth()
            .height(14.dp)
            .drawWithCache {
                val w = size.width
                val h = size.height
                val rod = Brush.verticalGradient(listOf(SecretRodLight, SecretRod, Color(0xFF3E2716)))
                val cap = h * 0.5f
                onDrawBehind { // kt_check:ignore (CacheDrawScope member)
                    drawRoundRect(
                        brush = rod,
                        topLeft = Offset(cap * 0.6f, h * 0.15f),
                        size = Size(w - cap * 1.2f, h * 0.7f),
                        cornerRadius = CornerRadius(h * 0.35f, h * 0.35f)
                    )
                    drawCircle(SecretGold, radius = cap, center = Offset(cap, h * 0.5f))
                    drawCircle(SecretGold, radius = cap, center = Offset(w - cap, h * 0.5f))
                    drawCircle(Color(0xFFF3D98B), radius = cap * 0.4f, center = Offset(cap * 0.8f, h * 0.38f), alpha = 0.7f)
                    drawCircle(Color(0xFFF3D98B), radius = cap * 0.4f, center = Offset(w - cap * 1.2f, h * 0.38f), alpha = 0.7f)
                }
            }
    )
}
