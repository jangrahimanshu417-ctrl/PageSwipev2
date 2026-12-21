package com.pageswipe.app

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

// ---------------------------------------------------------------------------
// v2.8.1 Reading Sky: a celestial atlas of everything the reader has read.
// Night / dark rooms: a living deep-indigo sky with drifting nebula wisps,
// parallax star dust, softly twinkling book-stars and antique-gold figure lines.
// Day / light rooms: the same sky as an antique printed star chart on parchment.
// Pinch to zoom, drag to explore, double-tap to reset, tap a star for its book.
// One infinite transition drives everything; calm motion keeps it still.
// v2.8.2: zoom in and every star shows its book title (measured once, cached);
// constellations carry plain names ("Thrillers · 7 books") with the poetic name
// small beneath; a one-time "How to read your sky" guide (reopen with "?").
// ---------------------------------------------------------------------------

/** The two looks of the sky. Shared by the card and the share image. */
class SkyLook(night: Boolean) {
    val night: Boolean = night
    val top: Color = if (night) Color(0xFF070A1E) else Color(0xFFF3E7CB)
    val mid: Color = if (night) Color(0xFF111538) else Color(0xFFEBDDBB)
    val bottom: Color = if (night) Color(0xFF221A3D) else Color(0xFFDCC79B)
    val brass: Color = if (night) Color(0xFFC9A45C) else Color(0xFF8B6A33)
    val line: Color = if (night) Color(0xFFD9B871) else Color(0xFFB08D57)
    val label: Color = if (night) Color(0xFFE6CD92) else Color(0xFF5B4126)
    val labelShadow: Color = if (night) Color(0xFF000000) else Color(0xFFFFF6E2)
    val ink: Color = Color(0xFF4A3220)
    val dust: Color = if (night) Color(0xFFFFFFFF) else Color(0xFF5B4126)
    val grid: Color = if (night) Color(0xFFFFFFFF) else Color(0xFF6B4E2E)
    /** v2.8.2: star titles and their soft legibility halo. */
    val titleInk: Color = if (night) Color(0xFFF2E6C8) else Color(0xFF3A2A1B)
    val halo: Color = if (night) Color(0xFF080A20).copy(alpha = 0.82f) else Color(0xFFF8EFD9).copy(alpha = 0.9f)

    fun starColor(c: Color): Color = if (night) c else lerp(ink, c, 0.18f)

    companion object {
        /** Soft nebula wisps: world centre x, y, radius (fraction of width), stretch, angle, ARGB. */
        val WISPS: Array<FloatArray> = arrayOf(
            floatArrayOf(0.22f, 0.24f, 0.55f, 1.7f, -18f),
            floatArrayOf(0.78f, 0.36f, 0.48f, 1.5f, 24f),
            floatArrayOf(0.42f, 0.70f, 0.62f, 1.9f, -8f),
            floatArrayOf(0.88f, 0.82f, 0.40f, 1.4f, 35f),
            floatArrayOf(0.10f, 0.86f, 0.38f, 1.6f, 12f)
        )
        val WISP_COLORS: Array<Color> = arrayOf(
            Color(0xFF4B2E83).copy(alpha = 0.26f),
            Color(0xFF1F5C6B).copy(alpha = 0.22f),
            Color(0xFF7A3B5C).copy(alpha = 0.16f),
            Color(0xFF2B3F8F).copy(alpha = 0.24f),
            Color(0xFF8A5A2B).copy(alpha = 0.10f)
        )
    }
}

/** Three depth layers of tiny background stars: x, y, radius (dp), phase. */
private class SkyDust(seed: Int, count: Int, minR: Float, maxR: Float) {
    val x = FloatArray(count)
    val y = FloatArray(count)
    val r = FloatArray(count)
    val p = FloatArray(count)

    init {
        val rng = Random(seed)
        for (i in 0 until count) {
            x[i] = rng.nextFloat()
            y[i] = rng.nextFloat()
            r[i] = minR + rng.nextFloat() * (maxR - minR)
            p[i] = rng.nextFloat() * 6.2831855f
        }
    }
}

/** Brushes and paths built once per size (drawWithCache) so frames allocate nothing. */
private class SkyCache(scope: CacheDrawScope, look: SkyLook, sky: ReadingSky) {
    val w: Float = scope.size.width
    val h: Float = scope.size.height
    val background: Brush = Brush.verticalGradient(listOf(look.top, look.mid, look.bottom))
    val vignette: Brush = Brush.radialGradient(
        listOf(Color.Transparent, Color.Black.copy(alpha = if (look.night) 0.35f else 0.16f)),
        center = Offset(w / 2f, h / 2f),
        radius = maxOf(w, h) * 0.75f
    )
    val wispRadius: Float = 100f
    val wisps: List<Brush> = SkyLook.WISP_COLORS.map { c ->
        Brush.radialGradient(listOf(c, c.copy(alpha = c.alpha * 0.4f), Color.Transparent), center = Offset.Zero, radius = wispRadius)
    }
    val foxing: Brush = Brush.radialGradient(
        listOf(Color(0xFF8A6A3A).copy(alpha = 0.16f), Color.Transparent),
        center = Offset.Zero,
        radius = wispRadius
    )
    /** One halo brush per cluster colour, radius [wispRadius], scaled per star. */
    val halos: List<Brush> = sky.clusters.map { cl ->
        val c = look.starColor(cl.family.color)
        if (look.night) {
            Brush.radialGradient(listOf(c.copy(alpha = 0.55f), c.copy(alpha = 0.14f), Color.Transparent), center = Offset.Zero, radius = wispRadius)
        } else {
            Brush.radialGradient(listOf(Color(0xFFC9A45C).copy(alpha = 0.22f), Color.Transparent), center = Offset.Zero, radius = wispRadius)
        }
    }
    /** Soft halo behind label text (night ink / parchment), built once. */
    val haloStroke: Stroke = Stroke(width = 2.8f * scope.density, join = StrokeJoin.Round)
    /** Hairline strokes the scene draws every frame (so frames allocate no Stroke objects). */
    val hair06: Stroke = Stroke(width = 0.6f * scope.density)
    val hair07: Stroke = Stroke(width = 0.7f * scope.density)
    val hair08: Stroke = Stroke(width = 0.8f * scope.density)
    val hair11: Stroke = Stroke(width = 1.1f * scope.density)
    val frame: Path = Path()
    val ring: Path = Path()
    val roseFill: Path = Path()
    val roseLine: Path = Path()
    val roseCenter: Offset
    val roseR: Float

    init {
        val d = scope.density
        // Degree ticks along the inner edge of the frame, like the limb of an astrolabe.
        val inset = 11f * d
        val step = 9f * d
        var x = inset + step
        var k = 0
        while (x < w - inset) {
            val len = (if (k % 5 == 0) 6f else 3f) * d
            frame.moveTo(x, inset)
            frame.lineTo(x, inset + len)
            frame.moveTo(x, h - inset)
            frame.lineTo(x, h - inset - len)
            x += step
            k++
        }
        var y = inset + step
        k = 0
        while (y < h - inset) {
            val len = (if (k % 5 == 0) 6f else 3f) * d
            frame.moveTo(inset, y)
            frame.lineTo(inset + len, y)
            frame.moveTo(w - inset, y)
            frame.lineTo(w - inset - len, y)
            y += step
            k++
        }
        // The rete ring: a large circle with fine ticks.
        val rr = min(w, h) * 0.47f
        val c = Offset(w / 2f, h / 2f)
        for (i in 0 until 120) {
            val a = (i * 2.0 * PI / 120.0).toFloat()
            val l = (if (i % 10 == 0) 7f else if (i % 5 == 0) 4.5f else 2.5f) * d
            ring.moveTo(c.x + cos(a) * rr, c.y + sin(a) * rr)
            ring.lineTo(c.x + cos(a) * (rr - l), c.y + sin(a) * (rr - l))
        }
        // Compass rose in the upper-right corner.
        roseR = 17f * d
        roseCenter = Offset(w - 34f * d, 36f * d)
        for (i in 0 until 8) {
            val a = (i * PI / 4.0 - PI / 2.0).toFloat()
            val len = if (i % 2 == 0) roseR else roseR * 0.55f
            val side = roseR * 0.16f
            val tip = Offset(roseCenter.x + cos(a) * len, roseCenter.y + sin(a) * len)
            val la = a - (PI / 2.0).toFloat()
            val ra = a + (PI / 2.0).toFloat()
            roseFill.moveTo(roseCenter.x, roseCenter.y)
            roseFill.lineTo(roseCenter.x + cos(la) * side, roseCenter.y + sin(la) * side)
            roseFill.lineTo(tip.x, tip.y)
            roseFill.close()
            roseLine.moveTo(roseCenter.x, roseCenter.y)
            roseLine.lineTo(roseCenter.x + cos(ra) * side, roseCenter.y + sin(ra) * side)
            roseLine.lineTo(tip.x, tip.y)
            roseLine.close()
        }
    }
}

private class SkyView {
    var zoom = 1f
    var panX = 0f
    var panY = 0f
}

/**
 * v2.8.2: every text layout the sky draws, measured ONCE (never per frame). Constellation names are
 * measured up front; star titles lazily on first need (and pre-warmed a few per frame after opening).
 * Also holds the scratch arrays of the screen-space label collision pass, so frames allocate nothing.
 */
private class SkyLabels(sky: ReadingSky, private val measurer: TextMeasurer) {
    private val plainStyle = TextStyle(fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, letterSpacing = 0.2.sp)
    private val poeticStyle = TextStyle(fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic, fontSize = 9.5.sp, letterSpacing = 0.3.sp)
    private val titleStyle = TextStyle(fontFamily = FontFamily.Serif, fontSize = 10.5.sp, letterSpacing = 0.15.sp)
    val plain: Array<TextLayoutResult> = Array(sky.clusters.size) { i ->
        measurer.measure(sky.clusters[i].plainLabel, style = plainStyle, softWrap = false, maxLines = 1)
    }
    val poetic: Array<TextLayoutResult> = Array(sky.clusters.size) { i ->
        measurer.measure(sky.clusters[i].family.name, style = poeticStyle, softWrap = false, maxLines = 1)
    }
    private val titleTexts: Array<String> = Array(sky.stars.size) { i -> shortSkyTitle(sky.stars[i].book.title) }
    private val titles: Array<TextLayoutResult?> = arrayOfNulls(sky.stars.size)
    val starCount: Int = sky.stars.size

    fun title(i: Int): TextLayoutResult {
        val have = titles[i]
        if (have != null) return have
        val made = measurer.measure(titleTexts[i], style = titleStyle, softWrap = false, maxLines = 1)
        titles[i] = made
        return made
    }

    fun isMeasured(i: Int): Boolean = titles[i] != null

    /** Stars in label priority: loved first, then brighter (bigger) stars. */
    val order: IntArray = sky.stars.indices
        .sortedWith(compareByDescending<Int> { if (sky.stars[it].loved) 1 else 0 }.thenByDescending { sky.stars[it].size })
        .toIntArray()

    /** Accepted label rectangles (l, t, r, b) for the collision pass. */
    val rects: FloatArray = FloatArray((sky.stars.size + sky.clusters.size + 1) * 4)
}

/** Short star title: the main title (no subtitle), at most ~22 characters with an ellipsis. */
private fun shortSkyTitle(raw: String): String {
    val t = raw.trim()
    val main = t.substringBefore(':').trim().let { if (it.length >= 2) it else t }
    return if (main.length <= 22) main else main.take(21).trimEnd() + "…"
}

/** Label visibility from zoom: hidden at fit-to-screen, fading in between 1.4× and 2.2×. */
private fun skyLabelFade(z: Float): Float {
    val t = ((z - 1.4f) / 0.8f).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

private fun rectsOverlap(rects: FloatArray, count: Int, l: Float, t: Float, r: Float, b: Float): Boolean {
    var k = 0
    while (k < count) {
        val o = k * 4
        if (l < rects[o + 2] && r > rects[o] && t < rects[o + 3] && b > rects[o + 1]) return true
        k++
    }
    return false
}

private fun putRect(rects: FloatArray, index: Int, l: Float, t: Float, r: Float, b: Float) {
    val o = index * 4
    if (o + 3 >= rects.size) return
    rects[o] = l
    rects[o + 1] = t
    rects[o + 2] = r
    rects[o + 3] = b
}

/** Crisp text with a soft halo (dark ink at night, parchment by day) behind it. */
private fun DrawScope.drawHaloText(
    layout: TextLayoutResult,
    x: Float,
    y: Float,
    color: Color,
    look: SkyLook,
    halo: Stroke,
    alpha: Float
) {
    val o = Offset(x, y)
    drawText(layout, color = look.halo.copy(alpha = look.halo.alpha * alpha), topLeft = o, drawStyle = halo)
    drawText(layout, color = color.copy(alpha = color.alpha * alpha), topLeft = o, drawStyle = Fill)
}

/** The Reading Sky card on the Reading DNA tab. */
@Composable
fun ReadingSkyCard(
    palette: ThemePalette,
    books: List<BookVolume>,
    calmMotion: Boolean,
    onShareFailed: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sky = remember(books) { ReadingSkyEngine.build(books) }
    val look = remember(palette.isDarkTheme) { SkyLook(palette.isDarkTheme) }
    val newIds = remember(sky) { SkySeen.consumeNew(context, sky.stars.map { it.book.id }) }
    val newFlags = remember(sky, newIds) { BooleanArray(sky.stars.size) { sky.stars[it].book.id in newIds } }
    val ignite = remember(sky) { Animatable(if (newIds.isEmpty()) 1f else 0f) }
    LaunchedEffect(sky) {
        if (newIds.isNotEmpty()) {
            delay(450L)
            ignite.animateTo(1f, tween(durationMillis = if (calmMotion) 700 else 2200, easing = LinearEasing))
        }
    }
    var selected by remember(sky) { mutableIntStateOf(-1) }
    var openBook by remember { mutableStateOf<BookVolume?>(null) }
    var sharing by remember { mutableStateOf(false) }
    val zoom = remember { mutableFloatStateOf(1f) }
    val panX = remember { mutableFloatStateOf(0f) }
    val panY = remember { mutableFloatStateOf(0f) }

    // The clock only moves the night sky (twinkle, drifting wisps); the day chart ignores it, so it doesn't
    // tick there and the parchment isn't redrawn every frame for nothing.
    val time: State<Float> = if (calmMotion || !look.night) {
        remember { mutableFloatStateOf(0f) }
    } else {
        rememberInfiniteTransition(label = "readingSky").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(durationMillis = 90_000, easing = LinearEasing)),
            label = "skyTime"
        )
    }
    // A rare, slow shooting star (night sky only, never in calm motion).
    val meteor = remember { Animatable(0f) }
    val meteorPath = remember { FloatArray(4) }
    LaunchedEffect(calmMotion, look.night) {
        if (calmMotion || !look.night) return@LaunchedEffect
        val rng = Random(System.nanoTime())
        while (true) {
            delay(14_000L + rng.nextLong(0L, 26_000L))
            meteorPath[0] = 0.15f + rng.nextFloat() * 0.6f
            meteorPath[1] = 0.05f + rng.nextFloat() * 0.25f
            meteorPath[2] = (0.35f + rng.nextFloat() * 0.4f) * (if (rng.nextBoolean()) 1f else -1f)
            meteorPath[3] = 0.22f + rng.nextFloat() * 0.18f
            meteor.snapTo(0f)
            meteor.animateTo(1f, tween(durationMillis = 2600, easing = LinearEasing))
            meteor.snapTo(0f)
        }
    }

    // v2.8.2: text layouts measured once; star titles pre-warmed a few per frame so the first zoom is smooth.
    val textMeasurer = rememberTextMeasurer()
    val labels = remember(sky, textMeasurer) { SkyLabels(sky, textMeasurer) }
    LaunchedEffect(labels) {
        delay(900L)
        var done = 0
        for (i in 0 until labels.starCount) {
            if (!labels.isMeasured(i)) {
                labels.title(i)
                done++
                if (done % 6 == 0) delay(16L)
            }
        }
    }
    var showGuide by remember { mutableStateOf(false) }
    LaunchedEffect(sky.isEmpty) {
        if (!sky.isEmpty && !SkySeen.guideSeen(context)) {
            delay(500L)
            showGuide = true
        }
    }

    val labelPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.SERIF, Typeface.NORMAL)
            letterSpacing = 0.16f
            textAlign = Paint.Align.CENTER
        }
    }
    val skyShape = RoundedCornerShape(16.dp)

    // v3.4: the sky is drawn in a 0..1 world with a round horizon (min(w, h)), so it stays close to square instead
    // of stretching across a wide card: phone portrait keeps the full-width sky; a phone held sideways or a wide
    // screen sets the sky beside the heading, share and hint.
    val screen = LocalScreenShape.current
    val besideLayout = screen.isShortLandscape || screen.isWide
    val skyHeight = when {
        sky.isEmpty -> 220.dp
        screen.isShortLandscape -> (screen.heightDp - 110f).coerceIn(220f, 300f).dp
        screen.width != WidthClass.COMPACT && screen.height != HeightClass.COMPACT -> 460.dp
        else -> 380.dp
    }
    val headerRow: @Composable () -> Unit = {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                SectionLabel("✦ Your reading sky", palette)
                if (!sky.isEmpty) {
                    Text(
                        sky.headline,
                        fontFamily = FontFamily.Serif,
                        fontStyle = FontStyle.Italic,
                        fontSize = 13.sp,
                        color = palette.primaryText.copy(alpha = 0.85f)
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            if (!sky.isEmpty) {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(34.dp)
                        .clip(RoundedCornerShape(50))
                        .border(1.dp, palette.accentGold.copy(alpha = 0.55f), RoundedCornerShape(50))
                        .clickable(onClickLabel = "How to read your sky") { showGuide = true }
                        .semantics { contentDescription = "How to read your sky" },
                    contentAlignment = Alignment.Center
                ) {
                    Text("?", fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = palette.accentGold)
                }
                Spacer(Modifier.width(8.dp))
                OutlineButton(
                    text = "Share",
                    onClick = {
                        // The 1080×1680 picture is painted off the main thread so the tap never stutters.
                        if (!sharing) {
                            sharing = true
                            val night = look.night
                            scope.launch {
                                val bmp = withContext(Dispatchers.Default) {
                                    runCatching { ReadingSkyShare.render(sky, night) }.getOrNull()
                                }
                                sharing = false
                                if (bmp == null || !ReadingSkyShare.shareRendered(context, bmp)) onShareFailed()
                            }
                        }
                    },
                    palette = palette,
                    icon = Icons.Rounded.Share,
                    height = 34.dp,
                    fontSize = 11,
                    contentColor = palette.accentGold
                )
            }
        }
    }
    val skyBox: @Composable (Modifier) -> Unit = { boxModifier ->
        Box(
            modifier = boxModifier
                .clip(skyShape)
                .border(1.dp, look.brass.copy(alpha = 0.55f), skyShape)
        ) {
            Spacer(
                modifier = Modifier
                    .fillMaxSize()
                    .semantics { contentDescription = "Your reading sky: ${sky.headline}" }
                    .pointerInput(sky) {
                        detectTapGestures(
                            onDoubleTap = {
                                val z0 = zoom.floatValue
                                val x0 = panX.floatValue
                                val y0 = panY.floatValue
                                scope.launch {
                                    animate(0f, 1f, animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing)) { v, _ ->
                                        zoom.floatValue = z0 + (1f - z0) * v
                                        panX.floatValue = x0 * (1f - v)
                                        panY.floatValue = y0 * (1f - v)
                                    }
                                }
                            },
                            onTap = { pos ->
                                val w = size.width.toFloat()
                                val h = size.height.toFloat()
                                val z = zoom.floatValue
                                var best = -1
                                var bestD = Float.MAX_VALUE
                                sky.stars.forEachIndexed { i, s ->
                                    val sx = (s.x * w - w / 2f) * z + w / 2f + panX.floatValue
                                    val sy = (s.y * h - h / 2f) * z + h / 2f + panY.floatValue
                                    val dx = sx - pos.x
                                    val dy = sy - pos.y
                                    val d = dx * dx + dy * dy
                                    if (d < bestD) {
                                        bestD = d
                                        best = i
                                    }
                                }
                                val limit = 26.dp.toPx()
                                selected = if (best >= 0 && bestD <= limit * limit) best else -1
                            }
                        )
                    }
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            do {
                                val event = awaitPointerEvent() // kt_check:ignore (AwaitPointerEventScope member)
                                val fingers = event.changes.count { it.pressed }
                                if (fingers >= 2 || zoom.floatValue > 1.01f) {
                                    val zc = event.calculateZoom()
                                    val pc = event.calculatePan()
                                    val centroid = event.calculateCentroid(useCurrent = true)
                                    if (centroid.isSpecified) {
                                        val w = size.width.toFloat()
                                        val h = size.height.toFloat()
                                        val old = zoom.floatValue
                                        val nz = (old * zc).coerceIn(1f, 4f)
                                        val f = nz / old
                                        val cx = w / 2f
                                        val cy = h / 2f
                                        val nx = centroid.x - cx - (centroid.x - cx - panX.floatValue) * f + pc.x
                                        val ny = centroid.y - cy - (centroid.y - cy - panY.floatValue) * f + pc.y
                                        val maxX = (nz - 1f) * w / 2f
                                        val maxY = (nz - 1f) * h / 2f
                                        zoom.floatValue = nz
                                        panX.floatValue = nx.coerceIn(-maxX, maxX)
                                        panY.floatValue = ny.coerceIn(-maxY, maxY)
                                    }
                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                }
                            } while (event.changes.any { it.pressed })
                        }
                    }
                    .drawWithCache {
                        val cache = SkyCache(this, look, sky)
                        val view = SkyView()
                        onDrawBehind { // kt_check:ignore (CacheDrawScope member)
                            view.zoom = zoom.floatValue
                            view.panX = panX.floatValue
                            view.panY = panY.floatValue
                            drawSkyScene(
                                cache = cache,
                                look = look,
                                sky = sky,
                                t = time.value,
                                view = view,
                                selected = selected,
                                newFlags = newFlags,
                                ignite = ignite.value,
                                calm = calmMotion,
                                meteor = meteor.value,
                                meteorPath = meteorPath,
                                labelPaint = labelPaint,
                                labels = labels
                            )
                        }
                    }
            )
            if (sky.isEmpty) {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        "YOUR SKY IS STILL DARK",
                        fontFamily = FontFamily.Serif,
                        fontSize = 12.sp,
                        letterSpacing = 2.5.sp,
                        color = look.label
                    )
                    Text(
                        "Every book you finish becomes a star here, gathered into constellations by genre and joined in the order you read them.",
                        fontFamily = FontFamily.Serif,
                        fontStyle = FontStyle.Italic,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = look.label.copy(alpha = 0.85f)
                    )
                }
            }
            val star = sky.stars.getOrNull(selected)
            androidx.compose.animation.AnimatedVisibility(
                visible = star != null,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(10.dp),
                enter = if (calmMotion) fadeIn(tween(200)) else fadeIn(tween(260)) + slideInVertically(tween(320)) { it / 3 },
                exit = if (calmMotion) fadeOut(tween(150)) else fadeOut(tween(200)) + slideOutVertically(tween(240)) { it / 3 }
            ) {
                val shown = remember { arrayOfNulls<SkyStar>(1) }
                if (star != null) shown[0] = star
                val s = shown[0]
                if (s != null) {
                    val cl = sky.clusters.getOrNull(s.cluster)
                    SkyStarCard(
                        star = s,
                        clusterPlain = cl?.plainLabel ?: "",
                        clusterPoetic = cl?.family?.name ?: "",
                        look = look,
                        palette = palette,
                        onOpen = { openBook = s.book },
                        onClose = { selected = -1 }
                    )
                }
            }
            // v2.8.2: the one-time "How to read your sky" guide (reopen with the "?" button).
            androidx.compose.animation.AnimatedVisibility(
                visible = showGuide,
                modifier = Modifier.fillMaxSize(),
                enter = fadeIn(tween(if (calmMotion) 200 else 360)),
                exit = fadeOut(tween(220))
            ) {
                val dismiss: () -> Unit = {
                    showGuide = false
                    SkySeen.markGuideSeen(context)
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(if (look.night) Color(0xFF04051A).copy(alpha = 0.55f) else Color(0xFF3A2A1B).copy(alpha = 0.22f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        )
                        .padding(12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    SkyGuideCard(look = look, onDismiss = dismiss)
                }
            }
        }
    }
    val hintText: @Composable () -> Unit = {
        Text(
            if (sky.isEmpty) {
                "Finish or rate a book as read to light your first star."
            } else {
                "Pinch to zoom in and see titles · drag to explore · double-tap to reset · tap a star to see its book"
            },
            fontSize = 11.sp,
            fontStyle = FontStyle.Italic,
            color = palette.secondaryText
        )
    }

    DossierCard(palette = palette, modifier = modifier.fillMaxWidth()) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val beside = besideLayout && maxWidth >= skyHeight * 1.3f + 260.dp
            if (beside) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        headerRow()
                        hintText()
                    }
                    skyBox(
                        Modifier
                            .width(skyHeight * 1.3f)
                            .height(skyHeight)
                    )
                }
            } else {
                Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    headerRow()
                    skyBox(
                        Modifier
                            .align(Alignment.CenterHorizontally)
                            .widthIn(max = skyHeight * 1.4f)
                            .fillMaxWidth()
                            .height(skyHeight)
                    )
                    hintText()
                }
            }
        }
    }

    openBook?.let { b ->
        BookOpeningDialog(book = b, palette = palette, onDismiss = { openBook = null })
    }
}

@Composable
private fun SkyStarCard(
    star: SkyStar,
    clusterPlain: String,
    clusterPoetic: String,
    look: SkyLook,
    palette: ThemePalette,
    onOpen: () -> Unit,
    onClose: () -> Unit
) {
    val book = star.book
    val shape = RoundedCornerShape(14.dp)
    val bg = if (look.night) Color(0xFF15132B).copy(alpha = 0.94f) else Color(0xFFF8EFDA).copy(alpha = 0.97f)
    val ink = if (look.night) Color(0xFFF3EAD7) else Color(0xFF3A2A1B)
    val soft = if (look.night) Color(0xFFCDBE9E) else Color(0xFF6B5843)
    val verdict = when (book.vibe) {
        ShelfVibe.LOVED -> "Hooked!"
        ShelfVibe.GOOD -> "Worth it"
        ShelfVibe.TOO_SLOW -> "Too slow for me"
        else -> "Read"
    }
    val stamp = when {
        book.finishedAt > 0L -> "read ${Bookplates.dateLabel(book.finishedAt)}"
        book.savedAt > 0L -> "added ${Bookplates.dateLabel(book.savedAt)}"
        else -> ""
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(bg)
            .border(1.dp, look.brass.copy(alpha = 0.6f), shape)
            .clickable(onClickLabel = "Open ${book.title}") { onOpen() }
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CoverFace(
            book = book,
            modifier = Modifier
                .width(46.dp)
                .height(68.dp)
                .clip(RoundedCornerShape(topStart = 2.dp, bottomStart = 2.dp, topEnd = 4.dp, bottomEnd = 4.dp))
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (clusterPlain.isNotEmpty()) {
                Text(
                    clusterPlain,
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    lineHeight = 13.sp,
                    color = look.brass,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (clusterPoetic.isNotEmpty()) {
                Text(
                    clusterPoetic,
                    fontFamily = FontFamily.Serif,
                    fontStyle = FontStyle.Italic,
                    fontSize = 9.sp,
                    lineHeight = 11.sp,
                    color = soft.copy(alpha = 0.75f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                book.title,
                fontFamily = FontFamily.Serif,
                fontSize = 15.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(book.author, fontSize = 12.sp, color = soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (stamp.isEmpty()) verdict else "$verdict · $stamp",
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                fontSize = 11.sp,
                color = soft,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        // v3.6.4: both keep their look inside 48dp touch targets (the targets' margins now make the gap).
        Column(horizontalAlignment = Alignment.End) {
            Text(
                "✕",
                fontSize = 14.sp,
                color = soft,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(50))
                    .clickable(onClickLabel = "Close") { onClose() }
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            )
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(10.dp))
                    .border(1.dp, look.brass.copy(alpha = 0.8f), RoundedCornerShape(10.dp))
                    .clickable(onClickLabel = "Open the book") { onOpen() }
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text("Open", fontFamily = FontFamily.Serif, fontSize = 12.sp, color = if (look.night) look.label else palette.accentGold)
            }
        }
    }
}

private val SKY_GUIDE_LINES: List<String> = listOf(
    "Each star is a book you've read and rated.",
    "Brighter, bigger stars are books you loved more.",
    "Lines join books of the same genre into a constellation.",
    "Pinch to zoom in and see the book titles.",
    "Tap a star to see its book.",
    "New stars glow in as you rate more books."
)

/** v2.8.2: the short, plain "How to read your sky" card (night indigo / day parchment, gold accents). */
@Composable
private fun SkyGuideCard(look: SkyLook, onDismiss: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    val bg = if (look.night) Color(0xFF14143A).copy(alpha = 0.97f) else Color(0xFFF8EFDA).copy(alpha = 0.98f)
    val ink = if (look.night) Color(0xFFF3EAD7) else Color(0xFF3A2A1B)
    val gold = if (look.night) Color(0xFFE6CD92) else Color(0xFF8B6A33)
    val starTint = if (look.night) Color(0xFFFFE6BE) else Color(0xFF4A3220)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(bg)
            .border(1.dp, gold.copy(alpha = 0.7f), shape)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Text(
            "A QUICK GUIDE",
            fontFamily = FontFamily.Serif,
            fontSize = 9.sp,
            letterSpacing = 2.sp,
            color = gold
        )
        Text(
            "How to read your sky",
            fontFamily = FontFamily.Serif,
            fontWeight = FontWeight.SemiBold,
            fontSize = 18.sp,
            lineHeight = 22.sp,
            color = ink
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(Brush.horizontalGradient(listOf(gold.copy(alpha = 0.7f), gold.copy(alpha = 0.25f), Color.Transparent)))
        )
        SKY_GUIDE_LINES.forEachIndexed { i, line ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Canvas(modifier = Modifier.size(22.dp)) { drawGuideIcon(i, gold, starTint, look.night) }
                Spacer(Modifier.width(10.dp))
                Text(
                    line,
                    fontFamily = FontFamily.Serif,
                    fontSize = 12.5.sp,
                    lineHeight = 16.sp,
                    color = ink.copy(alpha = 0.92f)
                )
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(10.dp))
                    .border(1.dp, gold.copy(alpha = 0.85f), RoundedCornerShape(10.dp))
                    .clickable(onClickLabel = "Close the guide") { onDismiss() }
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Text("Got it", fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = gold)
            }
        }
    }
}

/** Tiny engraved icons for the guide rows. */
private fun DrawScope.drawGuideIcon(kind: Int, gold: Color, star: Color, night: Boolean) {
    val w = size.width
    val h = size.height
    val dp1 = 1.dp.toPx()
    val glow = if (night) 0.22f else 0.14f
    when (kind) {
        0 -> {
            drawCircle(star.copy(alpha = glow), radius = w * 0.32f, center = Offset(w / 2f, h / 2f))
            drawCircle(star, radius = w * 0.11f, center = Offset(w / 2f, h / 2f))
        }
        1 -> {
            drawCircle(star.copy(alpha = 0.7f), radius = w * 0.07f, center = Offset(w * 0.22f, h * 0.68f))
            drawCircle(star.copy(alpha = glow * 1.3f), radius = w * 0.34f, center = Offset(w * 0.64f, h * 0.4f))
            drawCircle(star, radius = w * 0.16f, center = Offset(w * 0.64f, h * 0.4f))
        }
        2 -> {
            val a = Offset(w * 0.12f, h * 0.7f)
            val b = Offset(w * 0.48f, h * 0.28f)
            val c = Offset(w * 0.88f, h * 0.6f)
            drawLine(gold.copy(alpha = 0.8f), a, b, strokeWidth = dp1, cap = StrokeCap.Round)
            drawLine(gold.copy(alpha = 0.8f), b, c, strokeWidth = dp1, cap = StrokeCap.Round)
            drawCircle(star, radius = w * 0.08f, center = a)
            drawCircle(star, radius = w * 0.1f, center = b)
            drawCircle(star, radius = w * 0.08f, center = c)
        }
        3 -> {
            val c = Offset(w / 2f, h / 2f)
            drawLine(gold, Offset(w * 0.4f, h * 0.6f), Offset(w * 0.12f, h * 0.88f), strokeWidth = dp1 * 1.1f, cap = StrokeCap.Round)
            drawLine(gold, Offset(w * 0.6f, h * 0.4f), Offset(w * 0.88f, h * 0.12f), strokeWidth = dp1 * 1.1f, cap = StrokeCap.Round)
            drawLine(gold, Offset(w * 0.12f, h * 0.88f), Offset(w * 0.12f, h * 0.66f), strokeWidth = dp1 * 1.1f, cap = StrokeCap.Round)
            drawLine(gold, Offset(w * 0.12f, h * 0.88f), Offset(w * 0.34f, h * 0.88f), strokeWidth = dp1 * 1.1f, cap = StrokeCap.Round)
            drawLine(gold, Offset(w * 0.88f, h * 0.12f), Offset(w * 0.66f, h * 0.12f), strokeWidth = dp1 * 1.1f, cap = StrokeCap.Round)
            drawLine(gold, Offset(w * 0.88f, h * 0.12f), Offset(w * 0.88f, h * 0.34f), strokeWidth = dp1 * 1.1f, cap = StrokeCap.Round)
            drawCircle(star, radius = w * 0.07f, center = c)
        }
        4 -> {
            drawCircle(star, radius = w * 0.1f, center = Offset(w / 2f, h / 2f))
            drawCircle(gold, radius = w * 0.3f, center = Offset(w / 2f, h / 2f), style = Stroke(width = dp1))
        }
        else -> {
            drawCircle(gold.copy(alpha = 0.35f), radius = w * 0.44f, center = Offset(w / 2f, h / 2f), style = Stroke(width = dp1 * 0.7f))
            drawCircle(gold.copy(alpha = 0.7f), radius = w * 0.3f, center = Offset(w / 2f, h / 2f), style = Stroke(width = dp1 * 0.9f))
            drawCircle(star, radius = w * 0.11f, center = Offset(w / 2f, h / 2f))
        }
    }
}

private fun ease(x: Float): Float {
    val t = x.coerceIn(0f, 1f)
    return 1f - (1f - t) * (1f - t) * (1f - t)
}

private fun wrap(v: Float, m: Float): Float {
    if (m <= 0f) return v
    val r = v % m
    return if (r < 0f) r + m else r
}

/** Draws the whole sky. Called every frame; it allocates no objects. */
private fun DrawScope.drawSkyScene(
    cache: SkyCache,
    look: SkyLook,
    sky: ReadingSky,
    t: Float,
    view: SkyView,
    selected: Int,
    newFlags: BooleanArray,
    ignite: Float,
    calm: Boolean,
    meteor: Float,
    meteorPath: FloatArray,
    labelPaint: Paint,
    labels: SkyLabels
) {
    val w = size.width
    val h = size.height
    val z = view.zoom
    val px = view.panX
    val py = view.panY
    val tau = 6.2831855f
    val dp1 = 1.dp.toPx()

    drawRect(cache.background)

    if (look.night) {
        // Nebula wisps drift very slowly and sit far away (little parallax).
        SkyLook.WISPS.forEachIndexed { i, wsp ->
            val drift = if (calm) 0f else sin(t * tau + i * 1.3f) * 0.025f
            val cx = wrap(wsp[0] * w + drift * w + px * 0.12f, w * 1.2f) - w * 0.1f
            val cy = wsp[1] * h + cos(t * tau + i) * 0.015f * h * (if (calm) 0f else 1f) + py * 0.12f
            val sc = wsp[2] * w / cache.wispRadius
            withTransform({
                translate(cx, cy)
                rotate(wsp[4], pivot = Offset.Zero)
                scale(sc * wsp[3], sc, pivot = Offset.Zero)
            }) {
                drawCircle(cache.wisps[i], radius = cache.wispRadius, center = Offset.Zero)
            }
        }
    } else {
        // Foxing on old paper.
        for (i in 0 until 6) {
            val fx = ((i * 0.37f + 0.11f) % 1f) * w
            val fy = ((i * 0.53f + 0.27f) % 1f) * h
            val sc = (0.12f + (i % 3) * 0.05f) * w / cache.wispRadius
            withTransform({
                translate(fx, fy)
                scale(sc, sc, pivot = Offset.Zero)
            }) {
                drawCircle(cache.foxing, radius = cache.wispRadius, center = Offset.Zero)
            }
        }
    }

    // Celestial grid: meridians and parallels around a pole above the chart (moves with the sky).
    val poleX = (0.5f * w - w / 2f) * z + w / 2f + px
    val poleY = (-0.55f * h - h / 2f) * z + h / 2f + py
    val gridAlpha = if (look.night) 0.05f else 0.13f
    for (k in 1..6) {
        val rr = (0.62f + k * 0.17f) * h * z
        drawCircle(look.grid.copy(alpha = gridAlpha), radius = rr, center = Offset(poleX, poleY), style = cache.hair07)
    }
    for (k in -5..5) {
        val a = (PI / 2.0).toFloat() + k * 0.12f
        val far = 3f * h * z
        drawLine(
            look.grid.copy(alpha = gridAlpha),
            Offset(poleX + cos(a) * 0.6f * h * z, poleY + sin(a) * 0.6f * h * z),
            Offset(poleX + cos(a) * far, poleY + sin(a) * far),
            strokeWidth = dp1 * 0.7f
        )
    }

    // Background dust in three depth layers (gentle parallax when panning / zooming).
    drawDustLayer(SKY_DUST_FAR, 0.2f, w, h, z, px, py, t, calm, look, 0.35f, dp1)
    drawDustLayer(SKY_DUST_MID, 0.45f, w, h, z, px, py, t, calm, look, 0.5f, dp1)
    drawDustLayer(SKY_DUST_NEAR, 0.75f, w, h, z, px, py, t, calm, look, 0.65f, dp1)

    // Astrolabe ring (fixed to the frame).
    drawCircle(look.brass.copy(alpha = if (look.night) 0.22f else 0.3f), radius = min(w, h) * 0.47f, center = Offset(w / 2f, h / 2f), style = cache.hair08)
    drawPath(cache.ring, look.brass.copy(alpha = if (look.night) 0.3f else 0.4f), style = cache.hair07)

    val stars = sky.stars
    val selCluster = stars.getOrNull(selected)?.cluster ?: -1

    // Constellation figures: fine antique-gold lines in reading order.
    sky.clusters.forEachIndexed { ci, cl ->
        val lit = ci == selCluster
        val links = cl.links
        var k = 0
        while (k + 1 < links.size) {
            val a = stars[links[k]]
            val b = stars[links[k + 1]]
            val fadeIn = if (newFlags[links[k]] || newFlags[links[k + 1]]) ignite else 1f
            val ax = (a.x * w - w / 2f) * z + w / 2f + px
            val ay = (a.y * h - h / 2f) * z + h / 2f + py
            val bx = (b.x * w - w / 2f) * z + w / 2f + px
            val by = (b.y * h - h / 2f) * z + h / 2f + py
            drawLine(
                look.line.copy(alpha = (if (lit) 0.75f else if (look.night) 0.34f else 0.55f) * fadeIn),
                Offset(ax, ay),
                Offset(bx, by),
                strokeWidth = dp1 * (if (lit) 1.3f else 0.9f),
                cap = StrokeCap.Round
            )
            k += 2
        }
    }

    // The stars themselves.
    val zs = kotlin.math.sqrt(z)
    stars.forEachIndexed { i, s ->
        val sx = (s.x * w - w / 2f) * z + w / 2f + px
        val sy = (s.y * h - h / 2f) * z + h / 2f + py
        if (sx < -30f * dp1 || sx > w + 30f * dp1 || sy < -30f * dp1 || sy > h + 30f * dp1) return@forEachIndexed
        val tw = if (calm || !look.night) 1f else 0.84f + 0.16f * sin(t * tau * s.cycles + s.phase)
        var grow = 1f
        var alpha = 1f
        if (newFlags[i] && ignite < 1f) {
            if (calm) {
                alpha = ignite
            } else {
                grow = if (ignite < 0.35f) ease(ignite / 0.35f) * 1.6f else 1.6f - 0.6f * ease((ignite - 0.35f) / 0.65f)
                alpha = (ignite * 3f).coerceAtMost(1f)
                // Bloom ring.
                val ring = (2.5f + 12f * ease(ignite)) * dp1 * 2f
                drawCircle(
                    look.line.copy(alpha = (1f - ignite) * 0.55f),
                    radius = ring,
                    center = Offset(sx, sy),
                    style = Stroke(width = dp1 * (1.4f - ignite))
                )
            }
        }
        val core = (1.3f + 2.4f * s.size) * dp1 * zs * grow
        val color = look.starColor(s.color)
        if (look.night) {
            val halo = core * (4.2f + 1.2f * tw)
            val sc = halo / cache.wispRadius
            withTransform({
                translate(sx, sy)
                scale(sc, sc, pivot = Offset.Zero)
            }) {
                drawCircle(cache.halos[s.cluster], radius = cache.wispRadius, center = Offset.Zero, alpha = alpha * tw)
            }
            drawCircle(lerp(color, Color.White, 0.55f).copy(alpha = alpha * (0.85f + 0.15f * tw)), radius = core * 0.62f, center = Offset(sx, sy))
            if (s.loved) {
                val arm = core * (2.4f + 0.5f * tw)
                val c2 = color.copy(alpha = alpha * 0.32f * tw)
                drawLine(c2, Offset(sx - arm, sy), Offset(sx + arm, sy), strokeWidth = dp1 * 0.7f)
                drawLine(c2, Offset(sx, sy - arm), Offset(sx, sy + arm), strokeWidth = dp1 * 0.7f)
            }
        } else {
            // Printed chart: an ink dot, ringed for the brighter stars, with engraved rays for loved books.
            val sc = core * 3.2f / cache.wispRadius
            withTransform({
                translate(sx, sy)
                scale(sc, sc, pivot = Offset.Zero)
            }) {
                drawCircle(cache.halos[s.cluster], radius = cache.wispRadius, center = Offset.Zero, alpha = alpha)
            }
            drawCircle(color.copy(alpha = alpha), radius = core * 0.62f, center = Offset(sx, sy))
            if (s.size >= 0.7f) {
                drawCircle(color.copy(alpha = alpha * 0.8f), radius = core * 1.15f, center = Offset(sx, sy), style = cache.hair06)
            }
            if (s.loved) {
                for (r in 0 until 8) {
                    val a = r * 0.7853982f
                    val l1 = core * 1.4f
                    val l2 = core * (if (r % 2 == 0) 2.6f else 1.9f)
                    drawLine(
                        color.copy(alpha = alpha * 0.7f),
                        Offset(sx + cos(a) * l1, sy + sin(a) * l1),
                        Offset(sx + cos(a) * l2, sy + sin(a) * l2),
                        strokeWidth = dp1 * 0.6f
                    )
                }
            }
        }
        if (i == selected) {
            drawCircle(look.line.copy(alpha = 0.9f), radius = core * 3.1f, center = Offset(sx, sy), style = cache.hair11)
            drawCircle(look.line.copy(alpha = 0.35f), radius = core * 4.2f, center = Offset(sx, sy), style = cache.hair06)
        }
    }

    // v2.8.2 constellation names, dumb-proof: "Thrillers · 7 books" with the poetic name small beneath.
    // Fixed size (crisp at any zoom), kept inside the frame and nudged apart if two would collide.
    val canvas = drawContext.canvas.nativeCanvas
    val rects = labels.rects
    var used = 0
    val margin = 12f * dp1
    sky.clusters.forEachIndexed { ci, cl ->
        val pl = labels.plain[ci]
        val po = labels.poetic[ci]
        val plW = pl.size.width.toFloat()
        val poW = po.size.width.toFloat()
        val bw = maxOf(plW, poW)
        val plH = pl.size.height.toFloat()
        val bh = plH + po.size.height.toFloat() - dp1
        val ax = (cl.labelX * w - w / 2f) * z + w / 2f + px
        val ay = (cl.labelY * h - h / 2f) * z + h / 2f + py
        if (ax < -bw || ax > w + bw || ay < -bh * 2f || ay > h + bh * 2f) return@forEachIndexed
        val maxLeft = (w - margin - bw).coerceAtLeast(margin)
        val maxTop = (h - margin - bh).coerceAtLeast(margin)
        val left = (ax - bw / 2f).coerceIn(margin, maxLeft)
        var top = (if (cl.labelAbove) ay + 4f * dp1 - bh else ay - 14f * dp1).coerceIn(margin, maxTop)
        if (rectsOverlap(rects, used, left, top, left + bw, top + bh)) {
            val down = (top + bh + 2f * dp1).coerceAtMost(maxTop)
            val up = (top - bh - 2f * dp1).coerceAtLeast(margin)
            top = if (!rectsOverlap(rects, used, left, down, left + bw, down + bh)) {
                down
            } else if (!rectsOverlap(rects, used, left, up, left + bw, up + bh)) {
                up
            } else {
                top
            }
        }
        putRect(rects, used, left - 2f * dp1, top - dp1, left + bw + 2f * dp1, top + bh + dp1)
        used++
        val a = if (selCluster == -1 || selCluster == ci) 1f else 0.55f
        drawHaloText(pl, left + (bw - plW) / 2f, top, look.label, look, cache.haloStroke, 0.96f * a)
        drawHaloText(po, left + (bw - poW) / 2f, top + plH - dp1, look.label.copy(alpha = 0.62f), look, cache.haloStroke, a)
    }

    // v2.8.2 star titles: shown when zoomed in, fading out towards fit-to-screen. A simple screen-space
    // collision pass lets the selected, loved and brighter stars win; titles never overlap names or each other.
    val titleAlpha = skyLabelFade(z)
    if (titleAlpha > 0.01f) {
        val gap = 5f * dp1
        val edge = 10f * dp1
        val order = labels.order
        for (k in -1 until order.size) {
            val i = if (k < 0) selected else order[k]
            if (i < 0 || i >= stars.size || (k >= 0 && i == selected)) continue
            val s = stars[i]
            val sx = (s.x * w - w / 2f) * z + w / 2f + px
            val sy = (s.y * h - h / 2f) * z + h / 2f + py
            if (sx < -edge || sx > w + edge || sy < edge || sy > h - edge) continue
            val reveal = if (newFlags[i] && ignite < 1f) ((ignite - 0.5f) * 2f).coerceIn(0f, 1f) else 1f
            if (reveal <= 0f) continue
            val lay = labels.title(i)
            val lw = lay.size.width.toFloat()
            val lh = lay.size.height.toFloat()
            val reach = (1.3f + 2.4f * s.size) * dp1 * zs * 1.4f + gap
            val ty = sy - lh / 2f
            var tx = sx + reach
            var ok = tx + lw <= w - edge && !rectsOverlap(rects, used, tx, ty, tx + lw, ty + lh)
            if (!ok) {
                tx = sx - reach - lw
                ok = tx >= edge && !rectsOverlap(rects, used, tx, ty, tx + lw, ty + lh)
            }
            if (!ok) continue
            putRect(rects, used, tx - 2f * dp1, ty, tx + lw + 2f * dp1, ty + lh)
            used++
            val a = titleAlpha * reveal * (if (selCluster == -1 || selCluster == s.cluster) 1f else 0.6f)
            drawHaloText(lay, tx, ty, look.titleInk, look, cache.haloStroke, a)
        }
    }

    // A slow shooting star now and then.
    if (look.night && !calm && meteor > 0f && meteor < 1f) {
        val sxm = meteorPath[0] * w
        val sym = meteorPath[1] * h
        val dx = meteorPath[2] * w
        val dy = meteorPath[3] * h
        val m = ease(meteor)
        val fade = sin(meteor * PI.toFloat())
        val hx = sxm + dx * m
        val hy = sym + dy * m
        for (seg in 0 until 8) {
            val f0 = seg / 8f
            val f1 = (seg + 1) / 8f
            val tail = 0.22f
            drawLine(
                Color.White.copy(alpha = fade * 0.55f * (1f - f0)),
                Offset(hx - dx * tail * f0, hy - dy * tail * f0),
                Offset(hx - dx * tail * f1, hy - dy * tail * f1),
                strokeWidth = dp1 * (1.4f - f0),
                cap = StrokeCap.Round
            )
        }
        drawCircle(Color.White.copy(alpha = fade * 0.8f), radius = dp1 * 1.3f, center = Offset(hx, hy))
    }

    // Frame: brass rule, astrolabe ticks and the compass rose.
    drawRect(cache.vignette)
    val inset = 6f * dp1
    drawRoundRect(
        look.brass.copy(alpha = 0.75f),
        topLeft = Offset(inset, inset),
        size = Size(w - inset * 2f, h - inset * 2f),
        cornerRadius = CornerRadius(10f * dp1),
        style = cache.hair11
    )
    drawRoundRect(
        look.brass.copy(alpha = 0.35f),
        topLeft = Offset(inset + 4f * dp1, inset + 4f * dp1),
        size = Size(w - inset * 2f - 8f * dp1, h - inset * 2f - 8f * dp1),
        cornerRadius = CornerRadius(7f * dp1),
        style = cache.hair06
    )
    drawPath(cache.frame, look.brass.copy(alpha = 0.5f), style = cache.hair07)
    drawCircle(look.brass.copy(alpha = 0.55f), radius = cache.roseR * 1.08f, center = cache.roseCenter, style = cache.hair07)
    drawPath(cache.roseFill, look.brass.copy(alpha = 0.8f))
    drawPath(cache.roseLine, look.brass.copy(alpha = 0.8f), style = cache.hair06)
    labelPaint.textSize = 8f * 1.sp.toPx()
    labelPaint.color = look.brass.toArgb()
    canvas.drawText("N", cache.roseCenter.x, cache.roseCenter.y - cache.roseR * 1.25f, labelPaint)
}

private val SKY_DUST_FAR = SkyDust(seed = 7, count = 150, minR = 0.35f, maxR = 0.7f)
private val SKY_DUST_MID = SkyDust(seed = 8, count = 80, minR = 0.6f, maxR = 1.0f)
private val SKY_DUST_NEAR = SkyDust(seed = 9, count = 30, minR = 0.9f, maxR = 1.5f)

private fun DrawScope.drawDustLayer(
    d: SkyDust,
    depth: Float,
    w: Float,
    h: Float,
    z: Float,
    px: Float,
    py: Float,
    t: Float,
    calm: Boolean,
    look: SkyLook,
    baseAlpha: Float,
    dp1: Float
) {
    val lz = 1f + (z - 1f) * depth
    val ox = px * depth
    val oy = py * depth
    val tau = 6.2831855f
    val dayScale = if (look.night) 1f else 0.55f
    for (i in d.x.indices) {
        val x = wrap((d.x[i] * w - w / 2f) * lz + w / 2f + ox, w)
        val y = wrap((d.y[i] * h - h / 2f) * lz + h / 2f + oy, h)
        val tw = if (calm || !look.night) 0.75f else 0.55f + 0.45f * sin(t * tau * (6 + i % 7) + d.p[i])
        drawCircle(
            look.dust.copy(alpha = baseAlpha * tw * dayScale),
            radius = d.r[i] * dp1,
            center = Offset(x, y)
        )
    }
}
