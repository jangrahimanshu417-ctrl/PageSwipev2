package com.pageswipe.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

// ---------------------------------------------------------------------------
// Opening the book: the hardback cover swings open around its spine and the
// cream first page shows the spoiler-free premise. Tap again or Back to close.
// v2.8.1: given the tapped cover's on-screen bounds ([origin]), the closed book
// first lifts out of that exact spot, opens, and flies back there on close.
// ---------------------------------------------------------------------------

/** Returns a function that turns a cover's layout coordinates into its on-screen bounds (for [BookOpeningDialog]). */
@Composable
fun rememberScreenRectOf(): (LayoutCoordinates?) -> Rect? {
    val view = LocalView.current
    return remember(view) {
        val toScreen: (LayoutCoordinates?) -> Rect? = { coords ->
            if (coords == null || !coords.isAttached) {
                null
            } else {
                val loc = IntArray(2)
                view.getLocationOnScreen(loc)
                val b = coords.boundsInWindow()
                if (b.width <= 1f || b.height <= 1f) null else b.translate(Offset(loc[0].toFloat(), loc[1].toFloat()))
            }
        }
        toScreen
    }
}

private val OpeningPaper = Color(0xFFF6EEDB)
private val OpeningPaperShade = Color(0xFFE7DABD)
private val OpeningInk = Color(0xFF2B2118)
private val OpeningInkSoft = Color(0xFF6B5843)

@Composable
fun BookOpeningDialog(book: BookVolume, palette: ThemePalette, onDismiss: () -> Unit, origin: Rect? = null) {
    val scope = rememberCoroutineScope()
    // v3.5.2: calm motion: no flight and no swinging cover; the open book simply fades in and out.
    val calm = LocalRoomEffects.current.calmMotion
    val progress = remember(book.id) { Animatable(if (calm) 1f else 0f) }
    // 0 = the closed book sits exactly over the tapped cover ([origin]); 1 = centred, ready to open.
    val fly = remember(book.id) { Animatable(if (origin != null && !calm) 0f else 1f) }
    val calmFade = remember(book.id) { Animatable(if (calm) 0f else 1f) }
    var closing by remember(book.id) { mutableStateOf(false) }
    // v2.9.1: a generic synopsis is looked up online and replaced as soon as a real blurb is found.
    val enrichedBook = rememberEnrichedBook(book)
    val premise = remember(enrichedBook.id, enrichedBook.synopsis) { storySections(enrichedBook.synopsis).premise }
    val dialogView = LocalView.current
    var spreadBounds by remember(book.id) { mutableStateOf<Rect?>(null) }
    val dialogLoc = remember(book.id) { IntArray(2) }

    LaunchedEffect(book.id) {
        if (calm) {
            calmFade.animateTo(1f, tween(durationMillis = 240))
            return@LaunchedEffect
        }
        if (origin != null) {
            delay(30L)
            fly.animateTo(1f, tween(durationMillis = 520, easing = FastOutSlowInEasing))
            delay(60L)
        } else {
            delay(140L)
        }
        // A tap during the flight already started the close: don't open the cover under it.
        if (!closing) progress.animateTo(1f, tween(durationMillis = 1150, easing = FastOutSlowInEasing))
    }

    fun close() {
        if (closing) return
        closing = true
        scope.launch {
            if (calm) {
                calmFade.animateTo(0f, tween(durationMillis = 200))
            } else {
                progress.animateTo(0f, tween(durationMillis = 720, easing = FastOutSlowInEasing))
                if (origin != null) fly.animateTo(0f, tween(durationMillis = 420, easing = FastOutSlowInEasing))
            }
            onDismiss()
        }
    }

    FoldSafeDialog(
        onDismissRequest = { close() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClickLabel = "Close the book"
                ) { close() },
            contentAlignment = Alignment.Center
        ) {
            // v3.4: the spread keeps its 2:3 pages at any size: larger on tablets, fitted to the height on a
            // phone held sideways (the hint below takes less room there).
            val shortWindow = maxHeight < 480.dp
            val widestPage = if (maxWidth >= 700.dp && maxHeight >= 560.dp) 260.dp else 200.dp
            val fitW = min((maxWidth - 32.dp) / 2, widestPage)
            val roomH = (maxHeight - (if (shortWindow) 56.dp else 120.dp)).coerceAtLeast(160.dp)
            val pageH = min(fitW * 1.5f, roomH)
            val pageW = min(fitW, pageH / 1.5f)
            val showCoverFace by remember { derivedStateOf { progress.value < 0.5f } }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .width(pageW * 2)
                        .height(pageH)
                        .onGloballyPositioned { coords ->
                            dialogView.getLocationOnScreen(dialogLoc)
                            spreadBounds = coords.boundsInWindow()
                        }
                        .graphicsLayer {
                            // The flight from the tapped cover: pivot on the closed cover's centre (48% across).
                            transformOrigin = TransformOrigin(0.48f, 0.5f)
                            val o = origin
                            val sp = spreadBounds
                            val f = 1f - fly.value
                            if (o != null && sp != null && f > 0f) {
                                val pw = sp.width / 2f
                                val ph = sp.height
                                val coverW = pw * 0.92f
                                val coverH = ph * 0.92f
                                val cx = dialogLoc[0] + sp.left + pw * 0.96f
                                val cy = dialogLoc[1] + sp.top + ph / 2f
                                val sx = if (coverW > 0f) o.width / coverW else 1f
                                val sy = if (coverH > 0f) o.height / coverH else 1f
                                scaleX = 1f + (sx - 1f) * f
                                scaleY = 1f + (sy - 1f) * f
                                translationX = (o.center.x - cx) * f
                                translationY = (o.center.y - cy) * f
                            } else if (o != null && sp == null) {
                                alpha = 0f
                            }
                        }
                        .graphicsLayer {
                            // Closed: the book sits centred. Open: the spread is centred on the spine.
                            translationX = -(pageW.toPx() / 2f) * (1f - progress.value)
                            val s = 0.92f + 0.08f * progress.value
                            scaleX = s
                            scaleY = s
                            alpha = calmFade.value
                        }
                ) {
                    // Right-hand page: the first page, waiting under the cover.
                    OpeningFirstPage(
                        book = book,
                        premise = premise,
                        progress = { progress.value },
                        modifier = Modifier
                            .offset(x = pageW)
                            .width(pageW)
                            .height(pageH)
                    )
                    // The front cover, hinged on the spine (its left edge).
                    Box(
                        modifier = Modifier
                            .offset(x = pageW)
                            .width(pageW)
                            .height(pageH)
                            .graphicsLayer {
                                transformOrigin = TransformOrigin(0f, 0.5f)
                                rotationY = -180f * progress.value
                                cameraDistance = 18f * density
                            }
                    ) {
                        if (showCoverFace) {
                            CoverFace(
                                book = book,
                                large = true,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(topEnd = 6.dp, bottomEnd = 6.dp, topStart = 2.dp, bottomStart = 2.dp))
                                    .border(1.dp, book.foilColor.copy(alpha = 0.35f), RoundedCornerShape(topEnd = 6.dp, bottomEnd = 6.dp))
                            )
                        } else {
                            OpeningEndpaper(
                                book = book,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer { rotationY = 180f }
                            )
                        }
                    }
                }
                Spacer(Modifier.height(if (shortWindow) 10.dp else 18.dp))
                Text(
                    "Tap anywhere to close the book",
                    fontSize = 11.sp,
                    letterSpacing = 0.6.sp,
                    color = Color.White.copy(alpha = 0.78f),
                    modifier = Modifier.graphicsLayer { alpha = fly.value * calmFade.value }
                )
            }
        }
    }
}

@Composable
private fun OpeningFirstPage(
    book: BookVolume,
    premise: String,
    progress: () -> Float,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(topEnd = 6.dp, bottomEnd = 6.dp, topStart = 1.dp, bottomStart = 1.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(Brush.horizontalGradient(listOf(OpeningPaperShade, OpeningPaper, OpeningPaper)))
            .drawWithCache {
                // Built once per size; the turning shadow's strength is applied as alpha each frame.
                val sweep = Brush.horizontalGradient(listOf(Color.Black, Color.Black.copy(alpha = 0.25f), Color.Transparent))
                val crease = Brush.horizontalGradient(
                    colors = listOf(Color.Black.copy(alpha = 0.16f), Color.Transparent),
                    startX = 0f,
                    endX = size.width * 0.12f
                )
                val creaseSize = Size(size.width * 0.12f, size.height)
                onDrawWithContent { // kt_check:ignore (CacheDrawScope member)
                    drawContent()
                    // Shadow of the cover sweeping over the page while it turns.
                    val p = progress()
                    val shade = (sin(p * PI.toFloat()) * 0.32f).coerceIn(0f, 0.32f) + (1f - p) * 0.1f
                    if (shade > 0.001f) drawRect(brush = sweep, alpha = shade.coerceIn(0f, 1f))
                    // Gutter crease near the spine.
                    drawRect(brush = crease, size = creaseSize)
                }
            }
            .padding(start = 18.dp, end = 14.dp, top = 18.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            book.title.uppercase(),
            fontFamily = FontFamily.Serif,
            fontSize = 10.sp,
            letterSpacing = 1.6.sp,
            fontWeight = FontWeight.SemiBold,
            color = OpeningInk,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Canvas(modifier = Modifier.width(60.dp).height(8.dp)) {
            val cy = size.height / 2f
            drawLine(OpeningInkSoft.copy(alpha = 0.6f), Offset(0f, cy), Offset(size.width * 0.4f, cy), strokeWidth = 1f)
            drawLine(OpeningInkSoft.copy(alpha = 0.6f), Offset(size.width * 0.6f, cy), Offset(size.width, cy), strokeWidth = 1f)
            drawCircle(OpeningInkSoft.copy(alpha = 0.8f), radius = size.height * 0.22f, center = Offset(size.width / 2f, cy))
        }
        Text(
            premise.ifBlank { "No premise on file for this edition yet." },
            fontFamily = FontFamily.Serif,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            color = OpeningInk,
            textAlign = TextAlign.Start,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        )
        Text(
            "Spoiler-free premise · ${book.author}",
            fontFamily = FontFamily.Serif,
            fontStyle = FontStyle.Italic,
            fontSize = 9.sp,
            color = OpeningInkSoft,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Inside of the front cover: a marbled endpaper in the binding colour with a small bookplate. */
@Composable
private fun OpeningEndpaper(book: BookVolume, modifier: Modifier = Modifier) {
    val base = lerp(book.bindingColor, Color.Black, 0.15f)
    val vein = book.foilColor
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(topStart = 6.dp, bottomStart = 6.dp, topEnd = 1.dp, bottomEnd = 1.dp))
            .background(base),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val seed = (book.id.hashCode() and 0xFFFF) / 65535f
            for (i in 0 until 14) {
                val y0 = h * (i + 0.5f) / 14f
                val path = Path()
                path.moveTo(0f, y0)
                var x = 0f
                while (x <= w) {
                    val y = y0 + sin((x / w) * 6.2f + i * 0.9f + seed * 6f) * h * 0.025f
                    path.lineTo(x, y)
                    x += w / 24f
                }
                drawPath(path, color = vein.copy(alpha = if (i % 3 == 0) 0.22f else 0.10f), style = Stroke(width = 1.2f))
            }
            // Gutter shadow on the spine side (right side once the cover lies open on the left).
            drawRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.35f)),
                    startX = w * 0.82f,
                    endX = w
                ),
                topLeft = Offset(w * 0.82f, 0f),
                size = Size(w * 0.18f, h)
            )
        }
        Column(
            modifier = Modifier
                .padding(18.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(OpeningPaper)
                .border(1.dp, OpeningInkSoft.copy(alpha = 0.5f), RoundedCornerShape(4.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text("LEAFWHIRL", fontFamily = FontFamily.Serif, fontSize = 9.sp, letterSpacing = 2.sp, fontWeight = FontWeight.SemiBold, color = OpeningInkSoft)
            Text(
                "from the reading room",
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                fontSize = 11.sp,
                color = OpeningInk
            )
        }
    }
}

/** Helper: a cover that opens the book when tapped (used by detail screens). */
@Composable
fun OpenableCoverHint(palette: ThemePalette, modifier: Modifier = Modifier) {
    Text(
        "Tap the cover to open the book",
        fontSize = 10.sp,
        fontStyle = FontStyle.Italic,
        color = palette.secondaryText,
        modifier = modifier
    )
}
