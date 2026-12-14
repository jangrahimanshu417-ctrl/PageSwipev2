package com.pageswipe.app

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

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

    /** Room for two panes / an open-book spread. */
    val isWide: Boolean get() = widthDp >= 840f || (widthDp >= 700f && widthDp > heightDp * 1.15f)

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
