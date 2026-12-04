package com.pageswipe.app

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.delay
import java.time.LocalTime

// ---------------------------------------------------------------------------
// Lighting by time of day: a very light wash over the reading room that follows the
// local clock. Drawn on a plain Canvas (no pointer input), so it never takes a touch,
// and kept to a few percent so text contrast is unaffected.
// ---------------------------------------------------------------------------

enum class DayLight(val label: String) {
    DAWN("Dawn"),
    DAY("Daylight"),
    GOLDEN_HOUR("Golden hour"),
    NIGHT("Night")
}

object AmbientLight {
    fun phaseAt(time: LocalTime = LocalTime.now()): DayLight {
        val m = time.hour * 60 + time.minute
        return when {
            m in (5 * 60)..(7 * 60 + 59) -> DayLight.DAWN
            m in (8 * 60)..(16 * 60 + 59) -> DayLight.DAY
            m in (17 * 60)..(19 * 60 + 59) -> DayLight.GOLDEN_HOUR
            else -> DayLight.NIGHT
        }
    }

    fun description(phase: DayLight): String = when (phase) {
        DayLight.DAWN -> "a soft rose-gold morning light"
        DayLight.DAY -> "clear daylight"
        DayLight.GOLDEN_HOUR -> "warm golden-hour amber"
        DayLight.NIGHT -> "a deeper, warmer lamp-lit night"
    }
}

/**
 * [roomLit]: a painted room already shows its own day / night lighting (v2.6), so the flat tint and the
 * vignette are skipped there and the room is never washed or darkened twice; only the soft corner glow of
 * dawn and golden hour remains (v2.8.1).
 */
@Composable
fun AmbientLightingOverlay(enabled: Boolean, palette: ThemePalette, modifier: Modifier = Modifier, roomLit: Boolean = false) {
    var clockPhase by remember { mutableStateOf(AmbientLight.phaseAt()) }
    LaunchedEffect(enabled) {
        while (enabled) {
            clockPhase = AmbientLight.phaseAt()
            delay(10L * 60L * 1000L)
        }
    }
    val phase = if (roomLit && clockPhase == DayLight.NIGHT) DayLight.DAY else clockPhase
    val dark = palette.isDarkTheme
    // v2.8.1: no flat tint over a painted room (it read as a veil); the room's own light does that job.
    val targetTint = when {
        !enabled || roomLit -> Color.Transparent
        phase == DayLight.DAWN -> Color(0xFFF2B8A8).copy(alpha = if (dark) 0.035f else 0.045f)
        phase == DayLight.GOLDEN_HOUR -> Color(0xFFFFB55E).copy(alpha = if (dark) 0.04f else 0.05f)
        phase == DayLight.NIGHT -> Color(0xFFFF9F43).copy(alpha = if (dark) 0.025f else 0.035f)
        else -> Color.Transparent
    }
    val targetGlow = when {
        !enabled -> Color.Transparent
        phase == DayLight.DAWN -> Color(0xFFF7C6B6).copy(alpha = 0.10f)
        phase == DayLight.GOLDEN_HOUR -> Color(0xFFFFC36E).copy(alpha = 0.12f)
        phase == DayLight.NIGHT -> Color(0xFFFFB066).copy(alpha = 0.06f)
        else -> Color.Transparent
    }
    val targetVignette = when {
        !enabled || roomLit -> 0f
        phase == DayLight.NIGHT -> if (dark) 0.22f else 0.12f
        phase == DayLight.GOLDEN_HOUR -> if (dark) 0.08f else 0.05f
        else -> 0f
    }
    val tint by animateColorAsState(targetTint, tween(2500), label = "ambientTint")
    val glow by animateColorAsState(targetGlow, tween(2500), label = "ambientGlow")
    val vignette by animateFloatAsState(targetVignette, tween(2500), label = "ambientVignette")

    if (!enabled && tint.alpha <= 0.001f && glow.alpha <= 0.001f && vignette <= 0.001f) return

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (tint.alpha > 0.001f) drawRect(tint)
        if (glow.alpha > 0.001f) {
            val c = Offset(w * 0.1f, 0f)
            val r = maxOf(w, h) * 0.9f
            drawCircle(
                brush = Brush.radialGradient(listOf(glow, Color.Transparent), center = c, radius = r),
                radius = r,
                center = c
            )
        }
        if (vignette > 0.001f) {
            val c = Offset(w / 2f, h / 2f)
            val r = maxOf(w, h) * 0.75f
            drawRect(
                brush = Brush.radialGradient(
                    0.0f to Color.Transparent,
                    0.62f to Color.Transparent,
                    1.0f to Color(0xFF1A0E05).copy(alpha = vignette),
                    center = c,
                    radius = r
                )
            )
        }
    }
}
