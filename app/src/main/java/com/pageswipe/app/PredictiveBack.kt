package com.pageswipe.app

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

// ---------------------------------------------------------------------------
// v3.1 predictive back (android:enableOnBackInvokedCallback="true"): while the
// reader drags the system back gesture, the screen being closed follows the
// finger (scales toward 0.92, rounds its corners, leans to the swipe side). On
// release it closes the usual way from where it is; on cancel it springs back.
// Older Android versions (no gesture progress) simply close, like BackHandler.
// Calm motion: a simple fade instead of the scale.
// The gesture progress is read only inside graphicsLayer (draw phase).
// ---------------------------------------------------------------------------

/** Corner shapes for the preview, built once (0..24 dp in 3 dp steps): no allocation per frame. */
private val PreviewCorners: Array<RoundedCornerShape> = Array(9) { i -> RoundedCornerShape((i * 3).dp) }

@Stable
class PredictiveBackPreviewState internal constructor(private val scope: CoroutineScope) {
    /** 0 = at rest, 1 = fully dragged. */
    internal val progress = Animatable(0f)
    internal var edge by mutableIntStateOf(BackEventCompat.EDGE_LEFT)
    internal var calmMotion: Boolean = false

    internal fun restore() {
        scope.launch {
            progress.animateTo(0f, spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow))
        }
    }
}

@Composable
fun rememberPredictiveBackPreviewState(calmMotion: Boolean = LocalRoomEffects.current.calmMotion): PredictiveBackPreviewState {
    val scope = rememberCoroutineScope()
    val state = remember(scope) { PredictiveBackPreviewState(scope) }
    state.calmMotion = calmMotion
    return state
}

/**
 * A drop-in for `BackHandler(enabled) { onBack() }` that also drives [state] from the predictive back
 * gesture. Keep it in the same place as the BackHandler it replaces, so the handler order is unchanged.
 */
@Composable
fun PredictiveBackPreviewHandler(state: PredictiveBackPreviewState, enabled: Boolean, onBack: () -> Unit) {
    val latestOnBack = rememberUpdatedState(onBack)
    // Each fresh opening starts at rest (after a committed back the closing animation keeps the dragged look,
    // then the state quietly returns to rest once that animation is over, so a reopening never shows it).
    LaunchedEffect(enabled) {
        if (!enabled) delay(450L)
        state.progress.snapTo(0f)
    }
    PredictiveBackHandler(enabled = enabled) { events ->
        try {
            events.collect { event ->
                state.edge = event.swipeEdge
                state.progress.snapTo(event.progress)
            }
            latestOnBack.value()
        } catch (e: CancellationException) {
            state.restore()
            throw e
        }
    }
}

/**
 * The visual side of [PredictiveBackPreviewHandler]: put it on the screen or sheet that Back closes.
 * [origin] is the point it shrinks toward (bottom centre suits a bottom sheet).
 */
fun Modifier.predictiveBackPreview(
    state: PredictiveBackPreviewState,
    origin: TransformOrigin = TransformOrigin.Center
): Modifier = this.graphicsLayer {
    val p = state.progress.value.coerceIn(0f, 1f)
    if (state.calmMotion) {
        alpha = 1f - 0.4f * p
    } else if (p > 0f) {
        val s = 1f - 0.08f * p
        scaleX = s
        scaleY = s
        transformOrigin = origin
        val lean = if (state.edge == BackEventCompat.EDGE_RIGHT) -1f else 1f
        translationX = lean * 10.dp.toPx() * p
        shape = PreviewCorners[(p * (PreviewCorners.size - 1)).toInt().coerceIn(0, PreviewCorners.size - 1)]
        clip = true
    }
}
