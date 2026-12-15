package com.pageswipe.app

import android.view.ViewGroup
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import kotlin.math.max
import kotlin.math.min

/**
 * v3.4: one shared description of the window so every screen adapts the same way on bar phones
 * (portrait and short landscape), tablets and foldables. Derived from LocalConfiguration only
 * (no adaptive libraries).
 */
internal enum class WidthClass { COMPACT, MEDIUM, EXPANDED }     // <600dp, 600–839dp, >=840dp

internal enum class HeightClass { COMPACT, MEDIUM, EXPANDED }    // <480dp, 480–899dp, >=900dp

internal class ScreenShape(val widthDp: Float, val heightDp: Float, val width: WidthClass, val height: HeightClass) {
    val isLandscape: Boolean get() = widthDp > heightDp

    /** Phone held sideways: little height, wide. */
    val isShortLandscape: Boolean get() = height == HeightClass.COMPACT && widthDp > heightDp

    /**
     * Room for two panes / an open-book spread. v3.5: a tablet in portrait (about 800 x 1280 dp: at least 700 dp wide
     * and 600 dp on its short side) counts too, so tablets look the same in both orientations, like the foldable.
     */
    val isWide: Boolean
        get() = widthDp >= 840f || (widthDp >= 700f && (widthDp > heightDp * 1.15f || min(widthDp, heightDp) >= 600f))

    override fun equals(other: Any?): Boolean =
        other is ScreenShape && other.widthDp == widthDp && other.heightDp == heightDp

    override fun hashCode(): Int = widthDp.hashCode() * 31 + heightDp.hashCode()

    companion object {
        fun widthClassOf(widthDp: Float): WidthClass = when {
            widthDp < 600f -> WidthClass.COMPACT
            widthDp < 840f -> WidthClass.MEDIUM
            else -> WidthClass.EXPANDED
        }

        fun heightClassOf(heightDp: Float): HeightClass = when {
            heightDp < 480f -> HeightClass.COMPACT
            heightDp < 900f -> HeightClass.MEDIUM
            else -> HeightClass.EXPANDED
        }

        fun of(widthDp: Float, heightDp: Float): ScreenShape =
            ScreenShape(widthDp, heightDp, widthClassOf(widthDp), heightClassOf(heightDp))

        /** A bar phone in portrait: the safe default before anything is provided. */
        val Default: ScreenShape = of(411f, 891f)
    }
}

internal val LocalScreenShape: ProvidableCompositionLocal<ScreenShape> =
    compositionLocalOf { ScreenShape.Default }

/** The current window as a [ScreenShape], from LocalConfiguration (re-read on rotation / fold). */
@Composable
internal fun rememberScreenShape(): ScreenShape {
    val config = LocalConfiguration.current
    val w = config.screenWidthDp
    val h = config.screenHeightDp
    return remember(w, h) { ScreenShape.of(w.toFloat(), h.toFloat()) }
}

/** Comfortable reading column: max ~620 dp wide, centred. */
internal fun Modifier.readableWidth(max: Dp = 620.dp): Modifier =
    this.fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = max).fillMaxWidth()

/**
 * v3.5: two blocks side by side ([sideBySide], [gap] between them) or stacked ([stackGap] between them) without
 * changing the composition, so everything inside (an open story included) keeps its state through a fold, an unfold
 * or a rotation. [content] emits exactly two children.
 */
@Composable
internal fun AdaptiveColumns(
    sideBySide: Boolean,
    gap: Dp,
    stackGap: Dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val first = measurables.getOrNull(0)
        val second = measurables.getOrNull(1)
        val bounded = constraints.hasBoundedWidth
        if (sideBySide && bounded && first != null && second != null) {
            val gapPx = gap.roundToPx()
            val colW = ((constraints.maxWidth - gapPx) / 2).coerceAtLeast(0)
            val child = Constraints(minWidth = colW, maxWidth = colW, minHeight = 0, maxHeight = constraints.maxHeight)
            val a = first.measure(child)
            val b = second.measure(child)
            val h = max(a.height, b.height).coerceIn(constraints.minHeight, constraints.maxHeight)
            layout(constraints.maxWidth, h) {
                a.placeRelative(0, 0)
                b.placeRelative(colW + gapPx, 0)
            }
        } else {
            val stackPx = stackGap.roundToPx()
            val minW = if (bounded) constraints.maxWidth else constraints.minWidth
            val child = Constraints(minWidth = minW, maxWidth = constraints.maxWidth, minHeight = 0, maxHeight = constraints.maxHeight)
            val a = first?.measure(child)
            val aH = a?.height ?: 0
            val gapUsed = if (a != null && second != null) stackPx else 0
            val restH = if (constraints.hasBoundedHeight) (constraints.maxHeight - aH - gapUsed).coerceAtLeast(0) else Constraints.Infinity
            val b = second?.measure(Constraints(minWidth = minW, maxWidth = constraints.maxWidth, minHeight = 0, maxHeight = restH))
            val w = max(max(a?.width ?: 0, b?.width ?: 0), constraints.minWidth)
            val h = (aH + gapUsed + (b?.height ?: 0)).coerceIn(constraints.minHeight, constraints.maxHeight)
            layout(w, h) {
                a?.placeRelative(0, 0)
                b?.placeRelative(0, aH + gapUsed)
            }
        }
    }
}

/**
 * v3.5: a full-screen [Dialog] that survives folding, unfolding and rotation in place (the activity handles those
 * configuration changes itself, so nothing is recreated):
 * - Compose re-creates a dialog window, and drops everything composed inside it (an open story, its page), whenever
 *   LocalDensity changes, which a fold or unfold can do. The window is keyed on the density it opened with, while
 *   the content always gets the live density.
 * - A dialog window that does not use the platform width keeps the pixel size it was first laid out with. When the
 *   screen size changes the window is asked to fill the new screen again (once per change, never per frame).
 */
@Composable
internal fun FoldSafeDialog(
    onDismissRequest: () -> Unit,
    properties: DialogProperties,
    content: @Composable () -> Unit,
) {
    val liveDensity = LocalDensity.current
    val openedWith = remember { liveDensity }
    // The activity's own configuration (always current here), read once per change.
    val config = LocalConfiguration.current
    val widthDp = config.screenWidthDp
    val heightDp = config.screenHeightDp
    val dpi = config.densityDpi
    CompositionLocalProvider(LocalDensity provides openedWith) {
        Dialog(onDismissRequest = onDismissRequest, properties = properties) {
            CompositionLocalProvider(LocalDensity provides liveDensity) {
                DialogWindowRefit(fill = !properties.usePlatformDefaultWidth, widthDp = widthDp, heightDp = heightDp, dpi = dpi)
                content()
            }
        }
    }
}

/** Re-fits the surrounding dialog window to the screen after its size or density changed (see [FoldSafeDialog]). */
@Composable
private fun DialogWindowRefit(fill: Boolean, widthDp: Int, heightDp: Int, dpi: Int) {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window
    val last = remember { intArrayOf(widthDp, heightDp, dpi) }
    SideEffect {
        if (last[0] != widthDp || last[1] != heightDp || last[2] != dpi) {
            last[0] = widthDp
            last[1] = heightDp
            last[2] = dpi
            if (fill && window != null) {
                runCatching { window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT) }
            }
        }
    }
}
