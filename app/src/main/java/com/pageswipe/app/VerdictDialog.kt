package com.pageswipe.app

import android.os.Build
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.HourglassBottom
import androidx.compose.material.icons.rounded.LocalCafe
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

// ---------------------------------------------------------------------------
// Verdict data: four wax seals, one per outcome
// ---------------------------------------------------------------------------

private data class VerdictSeal(
    val vibe: ShelfVibe,
    val title: String,
    val line: String,
    val icon: ImageVector,
    val baseWax: Color,
    val seed: Float
)

private val VERDICT_SEALS = listOf(
    VerdictSeal(ShelfVibe.LOVED, "Hooked!", "Couldn't put it down.", Icons.Rounded.LocalFireDepartment, Color(0xFFA3242B), 0.7f),
    VerdictSeal(ShelfVibe.GOOD, "Worth It!", "Time well spent.", Icons.Rounded.LocalCafe, Color(0xFF8E5B26), 2.1f),
    VerdictSeal(ShelfVibe.TOO_SLOW, "Too Slow for Me!", "The pace lost me.", Icons.Rounded.HourglassBottom, Color(0xFF3C6472), 3.6f),
    VerdictSeal(ShelfVibe.DNF, "Didn't Finish", "Set aside, bookmark in place.", Icons.Rounded.Bookmark, Color(0xFF5A3368), 5.2f)
)

/** Wax tone for a verdict, harmonised with the current theme (a touch of the accent, brighter on dark themes). */
fun verdictWaxColor(vibe: ShelfVibe, palette: ThemePalette): Color {
    val base = VERDICT_SEALS.firstOrNull { it.vibe == vibe }?.baseWax ?: palette.accentGold
    val tinted = lerp(base, palette.accentGold, 0.10f)
    return if (palette.isDarkTheme) lerp(tinted, Color.White, 0.06f) else tinted
}

/** Readable text tone for a verdict label on the current theme. */
fun verdictInkColor(vibe: ShelfVibe, palette: ThemePalette): Color {
    val wax = verdictWaxColor(vibe, palette)
    return if (palette.isDarkTheme) lerp(wax, Color.White, 0.5f) else lerp(wax, Color.Black, 0.12f)
}

private fun lighten(c: Color, f: Float) = lerp(c, Color.White, f)
private fun darken(c: Color, f: Float) = lerp(c, Color.Black, f)

/** Draws an organic, scalloped wax seal with an embossed inner ring, centred in the draw area. */
internal fun DrawScope.drawWaxSealBody(wax: Color, seed: Float, rim: Color?, detailed: Boolean = true) {
    val c = center
    val r = size.minDimension / 2f * 0.9f
    val path = Path()
    val steps = if (detailed) 84 else 40
    for (i in 0..steps) {
        val t = (i.toFloat() / steps) * 2f * PI.toFloat()
        val wobble = 1f +
            0.040f * sin(t * 11f + seed) +
            0.022f * sin(t * 5f + seed * 1.7f) +
            0.014f * cos(t * 17f + seed * 0.6f)
        val rr = r * wobble * 0.95f
        val x = c.x + rr * cos(t)
        val y = c.y + rr * sin(t)
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()

    translate(left = r * 0.02f, top = r * 0.07f) {
        drawPath(path, color = Color.Black.copy(alpha = 0.32f))
    }
    drawPath(
        path,
        brush = Brush.radialGradient(
            colors = listOf(lighten(wax, 0.30f), wax, darken(wax, 0.38f)),
            center = Offset(c.x - r * 0.32f, c.y - r * 0.36f),
            radius = r * 1.55f
        )
    )
    drawPath(path, color = lighten(wax, 0.22f).copy(alpha = 0.45f), style = Stroke(width = r * 0.045f))

    val inner = r * 0.64f
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(darken(wax, 0.06f), darken(wax, 0.24f)),
            center = Offset(c.x + r * 0.12f, c.y + r * 0.16f),
            radius = inner * 1.2f
        ),
        radius = inner,
        center = c
    )
    // Embossed ring: dark lower-right edge, light upper-left edge.
    drawCircle(
        color = Color.Black.copy(alpha = 0.34f),
        radius = inner,
        center = Offset(c.x + r * 0.018f, c.y + r * 0.026f),
        style = Stroke(width = r * 0.05f)
    )
    drawCircle(
        color = lighten(wax, 0.48f).copy(alpha = 0.7f),
        radius = inner,
        center = Offset(c.x - r * 0.014f, c.y - r * 0.02f),
        style = Stroke(width = r * 0.028f)
    )
    if (detailed) {
        val beads = 22
        for (k in 0 until beads) {
            val a = (k.toFloat() / beads) * 2f * PI.toFloat() + seed
            drawCircle(
                color = lighten(wax, 0.34f).copy(alpha = 0.5f),
                radius = r * 0.022f,
                center = Offset(c.x + r * 0.79f * cos(a), c.y + r * 0.79f * sin(a))
            )
        }
    }
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color.White.copy(alpha = 0.34f), Color.Transparent),
            center = Offset(c.x - r * 0.4f, c.y - r * 0.44f),
            radius = r * 0.42f
        ),
        radius = r * 0.42f,
        center = Offset(c.x - r * 0.4f, c.y - r * 0.44f)
    )
    if (rim != null) {
        drawPath(path, color = rim.copy(alpha = 0.55f), style = Stroke(width = r * 0.02f))
    }
}

/** Tiny wax-seal chip for a rated book ("Hooked!", "Worth It!" …). */
@Composable
fun VerdictSealChip(vibe: ShelfVibe, palette: ThemePalette, modifier: Modifier = Modifier) {
    val seal = VERDICT_SEALS.firstOrNull { it.vibe == vibe }
    if (seal == null) {
        PillChip(label = vibe.shortBadge, palette = palette, modifier = modifier, fontSize = 10)
        return
    }
    val wax = verdictWaxColor(vibe, palette)
    val ink = verdictInkColor(vibe, palette)
    val shape = RoundedCornerShape(50)
    Row(
        modifier = modifier
            .clip(shape)
            .background(wax.copy(alpha = if (palette.isDarkTheme) 0.20f else 0.10f))
            .border(1.dp, wax.copy(alpha = 0.55f), shape)
            .padding(start = 3.dp, end = 10.dp, top = 3.dp, bottom = 3.dp)
            .semantics(mergeDescendants = true) { contentDescription = "Your verdict: ${vibe.label}" },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.size(18.dp), contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.fillMaxSize()) { drawWaxSealBody(wax, seal.seed, null, detailed = false) }
            Icon(seal.icon, contentDescription = null, tint = lighten(wax, 0.6f), modifier = Modifier.size(9.dp))
        }
        Spacer(Modifier.width(6.dp))
        Text(seal.title, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = ink, maxLines = 1)
    }
}

// ---------------------------------------------------------------------------
// The Verdict dialog
// ---------------------------------------------------------------------------

/**
 * "Rate this read" as a wax-seal verdict. Contract unchanged: [onSelectVibe] receives LOVED, GOOD,
 * TOO_SLOW (with null) or DNF with a stopped-at percentage clamped to 5–85.
 */
@Composable
fun RateBookVibeDialog(
    palette: ThemePalette,
    headline: String,
    subtitle: String,
    onDismiss: () -> Unit,
    onSelectVibe: (ShelfVibe, Int?) -> Unit,
    book: BookVolume? = null
) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var selected by remember { mutableStateOf<ShelfVibe?>(null) }
    var dnfPercent by remember { mutableIntStateOf(30) }
    var sealing by remember { mutableStateOf(false) }
    val appear = remember { Animatable(0f) }
    val currentOnSelect by rememberUpdatedState(onSelectVibe)

    LaunchedEffect(Unit) {
        appear.animateTo(1f, spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessLow))
    }

    fun confirm() {
        val choice = selected ?: return
        if (sealing) return
        sealing = true
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        scope.launch {
            delay(260L)
            appear.animateTo(0f, tween(200, easing = FastOutSlowInEasing))
            currentOnSelect(choice, if (choice == ShelfVibe.DNF) dnfPercent.coerceIn(5, 85) else null)
        }
    }

    FoldSafeDialog(
        onDismissRequest = { if (!sealing) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        VerdictWindowBlur()
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = appear.value.coerceIn(0f, 1f) }
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = if (palette.isDarkTheme) 0.55f else 0.38f),
                            Color.Black.copy(alpha = if (palette.isDarkTheme) 0.82f else 0.62f)
                        )
                    )
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClickLabel = "Close without rating"
                ) { if (!sealing) onDismiss() },
            contentAlignment = Alignment.Center
        ) {
            VerdictBokeh(palette = palette, modifier = Modifier.fillMaxSize())

            val cardShape = RoundedCornerShape(28.dp)
            // v3.4: a phone held sideways lays the verdict out in two columns (book on the left, seals on the right).
            val twoColumns = LocalScreenShape.current.isShortLandscape
            Column(
                modifier = Modifier
                    .widthIn(max = if (twoColumns) 780.dp else 520.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = if (twoColumns) 8.dp else 18.dp)
                    .graphicsLayer {
                        val a = appear.value
                        translationY = (1f - a) * 46.dp.toPx()
                        scaleX = 0.94f + 0.06f * a
                        scaleY = 0.94f + 0.06f * a
                    }
                    .clip(cardShape)
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                lerp(palette.elevatedSurface, palette.accentGold, if (palette.isDarkTheme) 0.05f else 0.03f),
                                palette.elevatedSurface,
                                lerp(palette.elevatedSurface, palette.pageSecondary, 0.6f)
                            )
                        )
                    )
                    .border(1.dp, palette.hairline(0.5f), cardShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .verticalScroll(rememberScrollState())
                    .padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val header: @Composable () -> Unit = {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        SectionLabel("The verdict / Rate this read", palette, modifier = Modifier.weight(1f))
                        IconButton(onClick = { if (!sealing) onDismiss() }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close without rating", tint = palette.secondaryText)
                        }
                    }
                }
                val intro: @Composable ColumnScope.(Dp) -> Unit = { stageHeight ->
                    VerdictCoverStage(
                        palette = palette,
                        book = book,
                        selected = selected,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(if (book != null) stageHeight else 120.dp)
                    )

                    Spacer(Modifier.height(6.dp))
                    Text(
                        headline,
                        fontFamily = FontFamily.Serif,
                        fontSize = 22.sp,
                        lineHeight = 27.sp,
                        color = palette.primaryText,
                        textAlign = TextAlign.Center,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        subtitle,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = palette.secondaryText,
                        textAlign = TextAlign.Center
                    )
                }
                val verdict: @Composable ColumnScope.() -> Unit = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.Top
                    ) {
                        VERDICT_SEALS.forEachIndexed { index, seal ->
                            WaxSealButton(
                                seal = seal,
                                palette = palette,
                                index = index,
                                selected = selected == seal.vibe,
                                dimmed = selected != null && selected != seal.vibe,
                                onClick = {
                                    if (!sealing) {
                                        selected = if (selected == seal.vibe) null else seal.vibe
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    val chosen = VERDICT_SEALS.firstOrNull { it.vibe == selected }
                    Box(modifier = Modifier.fillMaxWidth().height(44.dp), contentAlignment = Alignment.Center) {
                        if (chosen == null) {
                            Text(
                                "Tap a seal to press your verdict.",
                                fontSize = 12.sp,
                                color = palette.secondaryText,
                                textAlign = TextAlign.Center
                            )
                        } else {
                            key(chosen.vibe) {
                                val reveal = remember { Animatable(0f) }
                                LaunchedEffect(Unit) {
                                    delay(160L)
                                    reveal.animateTo(1f, tween(420, easing = LinearOutSlowInEasing))
                                }
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.graphicsLayer {
                                        alpha = reveal.value
                                        translationY = (1f - reveal.value) * 10.dp.toPx()
                                    }
                                ) {
                                    Text(
                                        chosen.line,
                                        fontFamily = FontFamily.Serif,
                                        fontStyle = FontStyle.Italic,
                                        fontSize = 18.sp,
                                        color = verdictInkColor(chosen.vibe, palette),
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "Tap the seal again to undo, or choose another.",
                                        fontSize = 10.sp,
                                        color = palette.secondaryText,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = selected == ShelfVibe.DNF,
                        enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
                        exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut()
                    ) {
                        DnfRibbonSlider(
                            percent = dnfPercent,
                            onPercentChange = { dnfPercent = it.coerceIn(5, 85) },
                            pages = book?.pages,
                            palette = palette,
                            ribbonColor = verdictWaxColor(ShelfVibe.DNF, palette),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp)
                        )
                    }

                    Spacer(Modifier.height(16.dp))

                    val ready = selected != null
                    val buttonAlpha by animateFloatAsState(if (ready) 1f else 0.4f, tween(250), label = "sealButtonAlpha")
                    GoldButton(
                        text = when {
                            sealing -> "Sealed"
                            selected == ShelfVibe.DNF -> "Seal the verdict · stopped at $dnfPercent%"
                            else -> "Seal the verdict"
                        },
                        onClick = { confirm() },
                        palette = palette,
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer { alpha = buttonAlpha }
                            .semantics { stateDescription = if (ready) "Ready" else "Choose a seal first" },
                        height = 52.dp,
                        fontSize = 14
                    )
                    TextButton(onClick = { if (!sealing) onDismiss() }) {
                        Text("Not now", color = palette.secondaryText, fontSize = 13.sp)
                    }
                }

                header()
                if (twoColumns) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(0.42f), horizontalAlignment = Alignment.CenterHorizontally) {
                            intro(150.dp)
                        }
                        Column(modifier = Modifier.weight(0.58f), horizontalAlignment = Alignment.CenterHorizontally) {
                            verdict()
                        }
                    }
                } else {
                    intro(196.dp)
                    Spacer(Modifier.height(18.dp))
                    verdict()
                }
            }
        }
    }
}

/** Real window blur behind the dialog on Android 12+ where the device supports it; harmless elsewhere. */
@Composable
private fun VerdictWindowBlur() {
    val view = LocalView.current
    DisposableEffect(view) {
        runCatching {
            val provider = (view as? DialogWindowProvider) ?: (view.parent as? DialogWindowProvider)
            val window = provider?.window
            if (window != null) {
                window.setDimAmount(0.35f)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                    val attrs = window.attributes
                    attrs.blurBehindRadius = 48
                    window.attributes = attrs
                }
            }
        }
        onDispose { }
    }
}

/** Slow drifting bokeh of lamp light behind the card. */
@Composable
private fun VerdictBokeh(palette: ThemePalette, modifier: Modifier = Modifier) {
    // Calm motion: the lamp light stays still (no infinite transition at all).
    val calm = LocalRoomEffects.current.calmMotion
    val drift: State<Float> = if (calm) {
        remember { mutableFloatStateOf(0f) }
    } else {
        rememberInfiniteTransition(label = "verdictBokeh").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Reverse),
            label = "bokehDrift"
        )
    }
    val glow = palette.accentGold
    val spots = remember {
        listOf(
            floatArrayOf(0.15f, 0.18f, 0.22f, 0.10f),
            floatArrayOf(0.85f, 0.12f, 0.16f, 0.08f),
            floatArrayOf(0.78f, 0.78f, 0.26f, 0.09f),
            floatArrayOf(0.22f, 0.86f, 0.18f, 0.07f),
            floatArrayOf(0.52f, 0.05f, 0.12f, 0.06f),
            floatArrayOf(0.05f, 0.55f, 0.14f, 0.06f)
        )
    }
    // Gradients are built once per size and slid by the drift, so frames create no shaders.
    Spacer(
        modifier = modifier.drawWithCache {
            val w = size.width
            val h = size.height
            val radii = FloatArray(spots.size) { (spots[it][2] * minOf(w, h) * 1.4f).coerceAtLeast(1f) }
            val brushes = spots.mapIndexed { i, s ->
                Brush.radialGradient(
                    colors = listOf(glow.copy(alpha = s[3] * 1.6f), Color.Transparent),
                    center = Offset(s[0] * w, s[1] * h),
                    radius = radii[i]
                )
            }
            onDrawBehind { // kt_check:ignore (CacheDrawScope member)
                val d = drift.value
                spots.forEachIndexed { i, s ->
                    val phase = d * 2f * PI.toFloat() + i
                    translate(left = 0.025f * sin(phase) * w, top = 0.02f * cos(phase * 0.8f) * h) {
                        drawCircle(brush = brushes[i], radius = radii[i], center = Offset(s[0] * w, s[1] * h))
                    }
                }
            }
        }
    )
}

/** The book floats above a halo; the chosen seal is pressed onto its corner. */
@Composable
private fun VerdictCoverStage(
    palette: ThemePalette,
    book: BookVolume?,
    selected: ShelfVibe?,
    modifier: Modifier = Modifier
) {
    // Calm motion: the book rests instead of floating.
    val calm = LocalRoomEffects.current.calmMotion
    val bobState: State<Float> = if (calm) {
        remember { mutableFloatStateOf(0f) }
    } else {
        rememberInfiniteTransition(label = "coverFloat").animateFloat(
            initialValue = -1f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(2600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "coverBob"
        )
    }
    val bob by bobState
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        HaloRings(palette = palette, modifier = Modifier.size(if (book != null) 196.dp else 120.dp))
        Box(
            modifier = Modifier.graphicsLayer { translationY = bob * 4.dp.toPx() },
            contentAlignment = Alignment.Center
        ) {
            if (book != null) {
                HeroBook3D(book = book, modifier = Modifier.width(112.dp).height(166.dp))
            } else {
                Icon(
                    Icons.Outlined.AutoStories,
                    contentDescription = null,
                    tint = palette.accentGold,
                    modifier = Modifier.size(54.dp)
                )
            }
            val seal = VERDICT_SEALS.firstOrNull { it.vibe == selected }
            if (seal != null) {
                key(seal.vibe) {
                    val stamp = remember { Animatable(0f) }
                    LaunchedEffect(Unit) {
                        delay(120L)
                        stamp.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow))
                    }
                    val wax = verdictWaxColor(seal.vibe, palette)
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .offset(x = 22.dp, y = 10.dp)
                            .size(48.dp)
                            .graphicsLayer {
                                val p = stamp.value
                                alpha = p.coerceIn(0f, 1f)
                                scaleX = 1.9f - 0.9f * p
                                scaleY = 1.9f - 0.9f * p
                                rotationZ = -14f
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) { drawWaxSealBody(wax, seal.seed + 1f, null, detailed = false) }
                        Icon(seal.icon, contentDescription = null, tint = lighten(wax, 0.62f), modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun WaxSealButton(
    seal: VerdictSeal,
    palette: ThemePalette,
    index: Int,
    selected: Boolean,
    dimmed: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val wax = verdictWaxColor(seal.vibe, palette)
    val rim: Color? = if (palette.isDarkTheme) palette.accentHighlight else null
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()

    val entrance = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(140L + index * 80L)
        entrance.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow))
    }

    val stampX = remember { Animatable(1f) }
    val stampY = remember { Animatable(1f) }
    val shock = remember { Animatable(0f) }
    LaunchedEffect(selected) {
        if (selected) {
            launch {
                stampX.animateTo(1f, keyframes<Float> {
                    durationMillis = 560
                    1.22f at 110
                    1.18f at 190
                    0.96f at 300
                    1.02f at 420
                })
            }
            launch {
                stampY.animateTo(1f, keyframes<Float> {
                    durationMillis = 560
                    1.22f at 110
                    0.78f at 190
                    1.06f at 300
                    0.99f at 420
                })
            }
            delay(185L)
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            shock.snapTo(0f)
            shock.animateTo(1f, tween(700, easing = LinearOutSlowInEasing))
        }
    }

    val pressScale by animateFloatAsState(if (pressed) 0.9f else 1f, spring(stiffness = Spring.StiffnessMedium), label = "sealPress")
    val dimAlpha by animateFloatAsState(if (dimmed) 0.38f else 1f, tween(320), label = "sealDim")
    val dimScale by animateFloatAsState(if (dimmed) 0.88f else 1f, spring(dampingRatio = 0.7f), label = "sealDimScale")
    val glow by animateFloatAsState(if (selected) 1f else 0f, tween(400), label = "sealGlow")

    Column(
        modifier = modifier
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.RadioButton,
                onClickLabel = if (selected) "Undo this verdict" else "Choose ${seal.title}",
                onClick = onClick
            )
            .semantics(mergeDescendants = true) {
                contentDescription = "${seal.title} — ${seal.line}"
                stateDescription = if (selected) "Selected" else "Not selected"
            }
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(modifier = Modifier.size(76.dp), contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val r = size.minDimension / 2f
                if (glow > 0f) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(wax.copy(alpha = 0.55f * glow), Color.Transparent),
                            center = center,
                            radius = r * 1.5f
                        ),
                        radius = r * 1.5f,
                        center = center
                    )
                }
                val s = shock.value
                if (s > 0f && s < 1f) {
                    drawCircle(
                        color = lighten(wax, 0.35f).copy(alpha = (1f - s) * 0.85f),
                        radius = r * (0.9f + 1.1f * s),
                        center = center,
                        style = Stroke(width = (1f - s) * 5.dp.toPx() + 1f)
                    )
                    drawCircle(
                        color = palette.accentGold.copy(alpha = (1f - s) * 0.5f),
                        radius = r * (0.8f + 0.7f * s),
                        center = center,
                        style = Stroke(width = (1f - s) * 2.dp.toPx() + 0.5f)
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(66.dp)
                    .graphicsLayer {
                        val e = entrance.value
                        alpha = (dimAlpha * e).coerceIn(0f, 1f)
                        scaleX = stampX.value * pressScale * dimScale * (0.4f + 0.6f * e)
                        scaleY = stampY.value * pressScale * dimScale * (0.4f + 0.6f * e)
                        translationY = (1f - e) * 18.dp.toPx()
                    },
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) { drawWaxSealBody(wax, seal.seed, rim) }
                Icon(
                    seal.icon,
                    contentDescription = null,
                    tint = Color.Black.copy(alpha = 0.35f),
                    modifier = Modifier
                        .size(26.dp)
                        .offset(x = 0.8.dp, y = 1.2.dp)
                )
                Icon(
                    seal.icon,
                    contentDescription = null,
                    tint = lighten(wax, 0.62f),
                    modifier = Modifier.size(26.dp)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            seal.title,
            fontSize = 11.sp,
            lineHeight = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) verdictInkColor(seal.vibe, palette) else palette.primaryText.copy(alpha = if (dimmed) 0.55f else 0.9f),
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * DNF picker: the book's page edge seen from above with a silk ribbon bookmark you drag to where you
 * stopped. Clamped to 5–85%; −/+ buttons step by 5%.
 */
@Composable
private fun DnfRibbonSlider(
    percent: Int,
    onPercentChange: (Int) -> Unit,
    pages: Int?,
    palette: ThemePalette,
    ribbonColor: Color,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val latestPercent by rememberUpdatedState(percent)
    val latestOnChange by rememberUpdatedState(onPercentChange)
    fun setFromFraction(f: Float) {
        val next = (f * 100f).roundToInt().coerceIn(5, 85)
        if (next != latestPercent) {
            if (next / 5 != latestPercent / 5) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            latestOnChange(next)
        }
    }
    val animatedPct by animateFloatAsState(
        percent.toFloat(),
        spring(dampingRatio = 0.8f, stiffness = 1400f),
        label = "ribbonPosition"
    )
    val pageLine = if (pages != null && pages > 0) {
        " · around page ${((pages * percent) / 100f).roundToInt().coerceAtLeast(1)}"
    } else {
        ""
    }
    val shape = RoundedCornerShape(18.dp)
    val pageLight = if (palette.isDarkTheme) Color(0xFFEDE2C8) else Color(0xFFF6EEDC)
    val pageDark = if (palette.isDarkTheme) Color(0xFFBFAE88) else Color(0xFFD7C7A4)

    Column(
        modifier = modifier
            .clip(shape)
            .background(palette.cardSurface)
            .border(1.dp, ribbonColor.copy(alpha = 0.45f), shape)
            .padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        SectionLabel("Where did you stop?", palette, color = verdictInkColor(ShelfVibe.DNF, palette))
        Spacer(Modifier.height(4.dp))
        Text(
            "Stopped at $percent%$pageLine",
            fontFamily = FontFamily.Serif,
            fontSize = 17.sp,
            color = palette.primaryText,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            RibbonStepButton(Icons.Rounded.Remove, "Earlier by 5 percent", palette) {
                latestOnChange((percent - 5).coerceIn(5, 85))
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(76.dp)
                    // v3.6.4: 4dp (was 8): the step buttons' 48dp touch targets already add 4dp beside each circle.
                    .padding(horizontal = 4.dp)
                    .semantics {
                        contentDescription = "Stopped-at position, drag the ribbon"
                        stateDescription = "$percent percent"
                        progressBarRangeInfo = ProgressBarRangeInfo(percent.toFloat(), 5f..85f, steps = 0)
                        setProgress { target ->
                            latestOnChange(target.roundToInt().coerceIn(5, 85))
                            true
                        }
                    }
                    .pointerInput(Unit) {
                        detectTapGestures { offset ->
                            if (size.width > 0) setFromFraction(offset.x / size.width)
                        }
                    }
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures { change, _ ->
                            change.consume()
                            if (size.width > 0) setFromFraction(change.position.x / size.width)
                        }
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawPageEdgeWithRibbon(
                        fraction = animatedPct / 100f,
                        pageLight = pageLight,
                        pageDark = pageDark,
                        ribbon = ribbonColor,
                        accent = palette.accentGold
                    )
                }
            }
            RibbonStepButton(Icons.Rounded.Add, "Later by 5 percent", palette) {
                latestOnChange((percent + 5).coerceIn(5, 85))
            }
        }
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 52.dp)) {
            Text("First page", fontSize = 9.sp, color = palette.secondaryText, modifier = Modifier.weight(1f))
            Text("Last page", fontSize = 9.sp, color = palette.secondaryText, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun RibbonStepButton(icon: ImageVector, description: String, palette: ThemePalette, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(40.dp)
            .clip(CircleShape)
            .background(palette.elevatedSurface)
            .border(1.dp, palette.hairline(0.45f), CircleShape)
            .clickable(role = Role.Button, onClickLabel = description, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = description, tint = palette.accentGold, modifier = Modifier.size(18.dp))
    }
}

private fun DrawScope.drawPageEdgeWithRibbon(
    fraction: Float,
    pageLight: Color,
    pageDark: Color,
    ribbon: Color,
    accent: Color
) {
    val w = size.width
    val h = size.height
    val top = h * 0.24f
    val bottom = h * 0.70f
    val blockH = bottom - top
    val corner = CornerRadius(blockH * 0.18f, blockH * 0.18f)

    // Shadow under the page block
    drawRoundRect(
        color = Color.Black.copy(alpha = 0.22f),
        topLeft = Offset(0f, top + blockH * 0.12f),
        size = Size(w, blockH),
        cornerRadius = corner
    )
    drawRoundRect(
        brush = Brush.verticalGradient(listOf(pageLight, pageDark), startY = top, endY = bottom),
        topLeft = Offset(0f, top),
        size = Size(w, blockH),
        cornerRadius = corner
    )
    // Fine page lines
    val step = 2.2.dp.toPx()
    val lineColor = Color(0x33806A45)
    var x = step
    while (x < w - 1f) {
        drawLine(lineColor, Offset(x, top + 2f), Offset(x, bottom - 2f), strokeWidth = 0.6f)
        x += step
    }
    // Pages already read: warm wash
    val fx = (fraction.coerceIn(0f, 1f)) * w
    drawRoundRect(
        color = ribbon.copy(alpha = 0.16f),
        topLeft = Offset(0f, top),
        size = Size(fx, blockH),
        cornerRadius = corner
    )
    // Outside the 5–85% range: soft veil
    val lo = w * 0.05f
    val hi = w * 0.85f
    drawRect(Color.Black.copy(alpha = 0.10f), topLeft = Offset(0f, top), size = Size(lo, blockH))
    drawRect(Color.Black.copy(alpha = 0.10f), topLeft = Offset(hi, top), size = Size(w - hi, blockH))
    drawLine(accent.copy(alpha = 0.5f), Offset(lo, top - 3f), Offset(lo, bottom + 3f), strokeWidth = 1f)
    drawLine(accent.copy(alpha = 0.5f), Offset(hi, top - 3f), Offset(hi, bottom + 3f), strokeWidth = 1f)

    // Silk ribbon bookmark
    val rw = 11.dp.toPx()
    // coerceIn throws when max < min, so a strip narrower than the ribbon must not crash.
    val left = (fx - rw / 2f).coerceIn(0f, (w - rw).coerceAtLeast(0f))
    val ribbonTop = 0f
    val ribbonBottom = h
    val notch = rw * 0.6f
    val ribbonPath = Path().apply {
        moveTo(left, ribbonTop)
        lineTo(left + rw, ribbonTop)
        lineTo(left + rw, ribbonBottom)
        lineTo(left + rw / 2f, ribbonBottom - notch)
        lineTo(left, ribbonBottom)
        close()
    }
    translate(left = 1.5f, top = 2f) {
        drawPath(ribbonPath, color = Color.Black.copy(alpha = 0.3f))
    }
    drawPath(
        ribbonPath,
        brush = Brush.horizontalGradient(
            listOf(darken(ribbon, 0.25f), lighten(ribbon, 0.28f), ribbon, darken(ribbon, 0.3f)),
            startX = left,
            endX = left + rw
        )
    )
    // Where the ribbon tucks between the pages
    drawLine(
        Color.Black.copy(alpha = 0.25f),
        Offset(left - 1f, top + 1f),
        Offset(left + rw + 1f, top + 1f),
        strokeWidth = 2f
    )
    drawLine(lighten(ribbon, 0.5f).copy(alpha = 0.6f), Offset(left + rw * 0.3f, 2f), Offset(left + rw * 0.3f, ribbonBottom - notch), strokeWidth = 1f)
}

