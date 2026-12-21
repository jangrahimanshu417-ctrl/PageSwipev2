package com.pageswipe.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.sin
import kotlin.math.PI
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.height
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

// ---------------------------------------------------------------------------
// Blind Date with a Book: cards wrapped in kraft paper that tear open.
// ---------------------------------------------------------------------------

object BlindDate {
    /** About 1 in 6 books (per session seed) are candidates for an automatic wrap. */
    fun hashHit(bookId: String, sessionSeed: Int): Boolean {
        var h = bookId.hashCode() * 31 + sessionSeed
        h = h xor (h ushr 16)
        h *= 0x45d9f3b
        h = h xor (h ushr 16)
        return (h and 0x7fffffff) % 6 == 0
    }

    /** Spoiler-free opening of the premise for the tag (title and author are never shown). */
    fun premiseOpening(book: BookVolume, maxChars: Int = 120): String {
        var premise = storySections(book.synopsis).premise.trim()
        // Keep the secret: blank out the title or author if the premise happens to name them.
        val title = book.title.substringBefore(" (").substringBefore(":").trim()
        if (title.length >= 4) premise = premise.replace(title, "this book", ignoreCase = true)
        val author = book.author.trim()
        if (author.length >= 4) premise = premise.replace(author, "the author", ignoreCase = true)
        if (premise.length <= maxChars) return premise
        val cut = SynopsisText.safeTake(premise, maxChars)
        val lastSpace = cut.lastIndexOf(' ')
        return (if (lastSpace > maxChars / 2) cut.take(lastSpace) else cut).trimEnd(',', ';', ':', '.', ' ') + "…"
    }

    fun tagMoods(book: BookVolume): List<String> {
        val out = mutableListOf<String>()
        MoodContextFilter.entries.forEach { m ->
            if (m != MoodContextFilter.ALL && book.matchesMood(m)) out.add(m.label)
        }
        if (book.transportationTrait >= 85) out.add("Immersive")
        if (book.socialEmpathyTrait >= 85) out.add("Character-rich")
        if (book.cognitionTrait >= 85) out.add("Big ideas")
        return out.distinct().take(3)
    }

    fun wrappedReason(matchLabel: String): String =
        "Wrapped for a blind date — $matchLabel with your taste. Judge it by its tag, not its cover."
}

/** Session memory of automatic wraps: deterministic per book and never two wrapped cards in a row. */
class BlindDateDeck(private val sessionSeed: Int) {
    private val decisions = HashMap<String, Boolean>()
    private var lastId: String? = null

    fun autoWrapped(bookId: String): Boolean {
        decisions[bookId]?.let { return it }
        val previousWrapped = lastId?.let { decisions[it] } == true
        val result = BlindDate.hashHit(bookId, sessionSeed) && !previousWrapped
        decisions[bookId] = result
        lastId = bookId
        return result
    }

    fun wouldAutoWrapNext(bookId: String, currentWrapped: Boolean): Boolean =
        decisions[bookId] ?: (!currentWrapped && BlindDate.hashHit(bookId, sessionSeed))
}

/** One wrapped card: [tear] 0 = sealed, 1 = paper gone. [wrapped] flips to false mid-tear (the reveal). */
@Stable
class BlindDateCardState(initiallyWrapped: Boolean) {
    val tear = Animatable(if (initiallyWrapped) 0f else 1f)
    var wrapped by mutableStateOf(initiallyWrapped)
    var busy by mutableStateOf(false)

    val paperVisible: Boolean get() = tear.value < 0.999f

    suspend fun unwrap(onTearStart: () -> Unit) {
        if (!wrapped && tear.value >= 1f) return
        onTearStart()
        tear.animateTo(1f, tween(durationMillis = 720, easing = FastOutSlowInEasing)) {
            if (value >= 0.35f && wrapped) wrapped = false
        }
        wrapped = false
    }
}

// ---------------------------------------------------------------------------
// Kraft paper drawing
// ---------------------------------------------------------------------------

private val KraftLight = Color(0xFFC9A273)
private val KraftMid = Color(0xFFB48A5A)
private val KraftDark = Color(0xFF8E6A43)
private val TwineLight = Color(0xFFEDE3CB)
private val TwineDark = Color(0xFFB9A57E)

private val FibreLight = Color(0xFFE3C79E).copy(alpha = 0.35f)
private val FibreDark = Color(0xFF6E4E2E).copy(alpha = 0.22f)
private val Speckle = Color(0xFF5A3E22)
private val TornCore = Color(0xFFEBD9B8).copy(alpha = 0.9f)
private val TornFibre = Color(0xFF7A5734).copy(alpha = 0.35f)
private val TwineDarkStroke = Stroke(width = 4f, cap = StrokeCap.Round)
private val TwineLightStroke = Stroke(width = 2f, cap = StrokeCap.Round)
private val TailDarkStroke = Stroke(width = 3.6f, cap = StrokeCap.Round)
private val TailLightStroke = Stroke(width = 1.8f, cap = StrokeCap.Round)
private val TornCoreStroke = Stroke(width = 3f)
private val TornFibreStroke = Stroke(width = 1f)

/**
 * Everything about one parcel that depends only on its size and seed (fibres, speckles, bow, tear line),
 * built once per size so the 720 ms tear draws without allocating or re-rolling random numbers each frame.
 * The random sequence is the same as before, so the paper looks exactly as it did.
 */
private class KraftArt(val w: Float, val h: Float, seed: Int) {
    val sheet: Brush = Brush.linearGradient(listOf(KraftLight, KraftMid, KraftDark), start = Offset(0f, 0f), end = Offset(w, h))
    val edgeShade: Brush = Brush.horizontalGradient(
        0f to Color.Black.copy(alpha = 0.22f),
        0.08f to Color.Transparent,
        0.92f to Color.Transparent,
        1f to Color.Black.copy(alpha = 0.18f)
    )
    val fibreCount: Int = ((w * h) / 900f).toInt().coerceIn(60, 260)
    /** Per fibre: x0, y0, x1, y1, stroke width, 1 = light / 0 = dark. */
    val fibres = FloatArray(fibreCount * 6)
    /** Per speckle: alpha, radius, x, y. */
    val speckles = FloatArray((fibreCount / 2) * 4)
    val knot = Offset(w * 0.5f, h * 0.36f)
    val dash: PathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 3f), 0f)
    private val bowSize = minOf(w, h) * 0.16f
    val knotOuter = bowSize * 0.22f
    val knotInner = bowSize * 0.15f
    val leftLoop: Path = bowLoop(-1f)
    val rightLoop: Path = bowLoop(1f)
    val leftTail: Path = bowTail(-1f)
    val rightTail: Path = bowTail(1f)
    val leftHalf: Path
    val rightHalf: Path
    val tearEdge: Path

    init {
        val rng = java.util.Random(seed.toLong())
        for (i in 0 until fibreCount) {
            val x = rng.nextFloat() * w
            val y = rng.nextFloat() * h
            val len = 4f + rng.nextFloat() * 14f
            val ang = (rng.nextFloat() - 0.5f) * 1.2f
            val light = rng.nextBoolean()
            val o = i * 6
            fibres[o] = x
            fibres[o + 1] = y
            fibres[o + 2] = x + len * kotlin.math.cos(ang)
            fibres[o + 3] = y + len * kotlin.math.sin(ang)
            fibres[o + 4] = 0.6f + rng.nextFloat() * 0.8f
            fibres[o + 5] = if (light) 1f else 0f
        }
        for (i in 0 until fibreCount / 2) {
            val o = i * 4
            speckles[o] = 0.12f + rng.nextFloat() * 0.12f
            speckles[o + 1] = 0.5f + rng.nextFloat() * 1.1f
            speckles[o + 2] = rng.nextFloat() * w
            speckles[o + 3] = rng.nextFloat() * h
        }
        val pts = tearPoints(w, h, seed)
        leftHalf = halfPath(pts, w, h, left = true)
        rightHalf = halfPath(pts, w, h, left = false)
        tearEdge = Path().apply {
            pts.forEachIndexed { i, o -> if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) }
        }
    }

    private fun bowLoop(dir: Float): Path {
        val s = bowSize
        return Path().apply {
            moveTo(knot.x, knot.y)
            cubicTo(knot.x + dir * s * 0.6f, knot.y - s * 0.9f, knot.x + dir * s * 1.5f, knot.y - s * 0.5f, knot.x + dir * s * 1.25f, knot.y)
            cubicTo(knot.x + dir * s * 1.5f, knot.y + s * 0.5f, knot.x + dir * s * 0.6f, knot.y + s * 0.6f, knot.x, knot.y)
        }
    }

    private fun bowTail(dir: Float): Path {
        val s = bowSize
        return Path().apply {
            moveTo(knot.x, knot.y)
            cubicTo(
                knot.x + dir * s * 0.2f, knot.y + s * 0.5f,
                knot.x + dir * s * 0.6f, knot.y + s * 1.0f,
                knot.x + dir * s * 0.9f, knot.y + s * 1.5f
            )
        }
    }
}

private fun DrawScope.drawKraftSheet(art: KraftArt) {
    val w = art.w
    val h = art.h
    drawRect(art.sheet)
    // Fibres: short, slightly angled strokes in light and dark tones.
    val f = art.fibres
    for (i in 0 until art.fibreCount) {
        val o = i * 6
        drawLine(
            color = if (f[o + 5] > 0.5f) FibreLight else FibreDark,
            start = Offset(f[o], f[o + 1]),
            end = Offset(f[o + 2], f[o + 3]),
            strokeWidth = f[o + 4]
        )
    }
    // Speckles.
    val sp = art.speckles
    for (i in 0 until art.fibreCount / 2) {
        val o = i * 4
        drawCircle(color = Speckle.copy(alpha = sp[o]), radius = sp[o + 1], center = Offset(sp[o + 2], sp[o + 3]))
    }
    // Soft folds / creases.
    drawLine(Color.White.copy(alpha = 0.10f), Offset(0f, h * 0.18f), Offset(w, h * 0.30f), strokeWidth = 2f)
    drawLine(Color.Black.copy(alpha = 0.08f), Offset(0f, h * 0.19f), Offset(w, h * 0.31f), strokeWidth = 1f)
    drawLine(Color.White.copy(alpha = 0.08f), Offset(w * 0.12f, h), Offset(w * 0.88f, h * 0.62f), strokeWidth = 2f)
    // Edge shading so it reads as a wrapped parcel.
    drawRect(art.edgeShade)
}

private fun DrawScope.drawTwine(art: KraftArt) {
    val w = art.w
    val h = art.h
    val knot = art.knot
    // Vertical and horizontal runs (two strands each).
    var k = 0
    while (k < 2) {
        val d = if (k == 0) -1.8f else 1.8f
        drawLine(TwineDark, Offset(knot.x + d, 0f), Offset(knot.x + d, h), strokeWidth = 2.4f)
        drawLine(TwineLight, Offset(knot.x + d, 0f), Offset(knot.x + d, h), strokeWidth = 1.4f, pathEffect = art.dash)
        drawLine(TwineDark, Offset(0f, knot.y + d), Offset(w, knot.y + d), strokeWidth = 2.4f)
        drawLine(TwineLight, Offset(0f, knot.y + d), Offset(w, knot.y + d), strokeWidth = 1.4f, pathEffect = art.dash)
        k += 1
    }
}

private fun DrawScope.drawBow(art: KraftArt) {
    val knot = art.knot
    // Loops.
    rotate(degrees = 18f, pivot = knot) {
        drawPath(art.leftLoop, color = TwineDark, style = TwineDarkStroke)
        drawPath(art.leftLoop, color = TwineLight, style = TwineLightStroke)
    }
    rotate(degrees = -18f, pivot = knot) {
        drawPath(art.rightLoop, color = TwineDark, style = TwineDarkStroke)
        drawPath(art.rightLoop, color = TwineLight, style = TwineLightStroke)
    }
    // Tails.
    drawPath(art.leftTail, color = TwineDark, style = TailDarkStroke)
    drawPath(art.leftTail, color = TwineLight, style = TailLightStroke)
    drawPath(art.rightTail, color = TwineDark, style = TailDarkStroke)
    drawPath(art.rightTail, color = TwineLight, style = TailLightStroke)
    drawCircle(TwineDark, radius = art.knotOuter, center = knot)
    drawCircle(TwineLight, radius = art.knotInner, center = knot)
}

/** A jagged vertical tear line through the middle of the parcel. */
private fun tearPoints(w: Float, h: Float, seed: Int): List<Offset> {
    val rng = java.util.Random(seed.toLong() * 13L + 5L)
    val pts = ArrayList<Offset>()
    var y = 0f
    val step = (h / 22f).coerceAtLeast(6f)
    while (y < h) {
        pts.add(Offset(w / 2f + (rng.nextFloat() - 0.5f) * w * 0.10f, y))
        y += step * (0.6f + rng.nextFloat() * 0.8f)
    }
    pts.add(Offset(w / 2f, h))
    return pts
}

private fun halfPath(points: List<Offset>, w: Float, h: Float, left: Boolean): Path = Path().apply {
    if (left) {
        moveTo(0f, 0f)
        points.forEach { lineTo(it.x, it.y) }
        lineTo(0f, h)
    } else {
        moveTo(w, 0f)
        points.forEach { lineTo(it.x, it.y) }
        lineTo(w, h)
    }
    close()
}

/**
 * The wrapping itself. [progress] 0 = sealed parcel, 1 = both torn halves pulled away.
 * Reads [progress] only while drawing, so tearing does not recompose the card; the paper, bow and tear line are
 * built once per size ([KraftArt]), so a frame of the tear only replays draw calls.
 */
@Composable
fun KraftWrapping(progress: () -> Float, seed: Int, modifier: Modifier = Modifier) {
    Spacer(
        modifier = modifier
            .graphicsLayer {
                val t = progress().coerceIn(0f, 1f)
                alpha = (1f - t * t).coerceIn(0f, 1f)
            }
            .drawWithCache {
                val w = size.width
                val h = size.height
                val art: KraftArt? = if (w >= 1f && h >= 1f) KraftArt(w, h, seed) else null
                onDrawBehind { // kt_check:ignore (CacheDrawScope member)
                    val p = progress().coerceIn(0f, 1f)
                    if (art == null || p >= 0.999f) return@onDrawBehind
                    if (p <= 0.001f) {
                        drawKraftSheet(art)
                        drawTwine(art)
                        drawBow(art)
                        return@onDrawBehind
                    }
                    // Left half, then right half (the bow rides on the right one).
                    var k = 0
                    while (k < 2) {
                        val left = k == 0
                        val dir = if (left) -1f else 1f
                        withTransform({
                            translate(left = dir * w * 0.75f * p, top = h * 0.05f * p)
                            rotate(degrees = dir * 16f * p, pivot = Offset(if (left) 0f else w, h))
                        }) {
                            clipPath(if (left) art.leftHalf else art.rightHalf) {
                                drawKraftSheet(art)
                                drawTwine(art)
                                if (!left) drawBow(art)
                            }
                            // Torn edge: pale, fibrous paper core.
                            drawPath(art.tearEdge, color = TornCore, style = TornCoreStroke)
                            drawPath(art.tearEdge, color = TornFibre, style = TornFibreStroke)
                        }
                        k += 1
                    }
                }
            }
    )
}

/** The handwritten tag that replaces title & author on a wrapped card. */
@Composable
fun BlindDateTag(book: BookVolume, palette: ThemePalette, modifier: Modifier = Modifier) {
    val opening = remember(book.id, book.synopsis) { BlindDate.premiseOpening(book) }
    val moods = remember(book.id) { BlindDate.tagMoods(book) }
    val paper = Color(0xFFF3E7CC)
    val ink = Color(0xFF3A2A1A)
    val inkSoft = Color(0xFF6A5440)
    val shape = RoundedCornerShape(topStart = 18.dp, bottomStart = 18.dp, topEnd = 6.dp, bottomEnd = 6.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .shadow(6.dp, shape)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(paper, Color(0xFFE9DAB8))))
            .border(1.dp, Color(0xFFB9A57E), shape)
            .padding(start = 12.dp, end = 14.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.Top
    ) {
        // Eyelet with a bit of twine.
        Box(modifier = Modifier.padding(top = 4.dp).size(14.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFCDB68A))
            )
            Box(
                Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(palette.pageSurface.copy(alpha = 1f))
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f)) {
            Text(
                "A blind date with a book",
                fontFamily = FontFamily.Cursive,
                fontSize = 20.sp,
                lineHeight = 24.sp,
                color = ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val facts = buildString {
                append(book.style.emoji)
                append("  ")
                append(book.pacingCategory().label)
                if (book.pages > 0) {
                    append(" · ")
                    append(book.pages)
                    append(" pages")
                }
            }
            Text(facts, fontFamily = FontFamily.Cursive, fontSize = 16.sp, lineHeight = 20.sp, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (moods.isNotEmpty()) {
                Text(
                    moods.joinToString(" · "),
                    fontFamily = FontFamily.Cursive,
                    fontSize = 15.sp,
                    lineHeight = 19.sp,
                    color = inkSoft,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (opening.isNotBlank()) {
                Text(
                    "“$opening”",
                    fontFamily = FontFamily.Cursive,
                    fontSize = 15.sp,
                    lineHeight = 19.sp,
                    color = ink,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                "Title & author hidden — unwrap or save it to see.",
                fontSize = 9.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.5.sp,
                color = inkSoft
            )
        }
    }
}

/** Little parcel badge used in the "Up next" peek when the next card is wrapped too. */
@Composable
fun BlindDateMiniParcel(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(width = 34.dp, height = 48.dp)) {
        drawRoundRect(
            Brush.linearGradient(listOf(KraftLight, KraftDark)),
            cornerRadius = CornerRadius(4f, 4f)
        )
        val knot = Offset(size.width / 2f, size.height * 0.38f)
        drawLine(TwineLight, Offset(knot.x, 0f), Offset(knot.x, size.height), strokeWidth = 2f)
        drawLine(TwineLight, Offset(0f, knot.y), Offset(size.width, knot.y), strokeWidth = 2f)
        drawCircle(TwineLight, radius = 3f, center = knot)
        drawRect(Color.Black.copy(alpha = 0.06f), topLeft = Offset(0f, size.height * 0.9f), size = Size(size.width, size.height * 0.1f))
    }
}

/**
 * v2.6.1: Blind Date as a compact masquerade-mask toggle that sits in the Filters row.
 * Off: the mask rests quietly. On: a thin gold ring, a small gold dot and a gentle tilt. No glow or shimmer.
 */
@Composable
fun BlindDateMaskButton(palette: ThemePalette, on: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(50)
    val wiggle = remember { Animatable(0f) }
    val calmMotion = LocalRoomEffects.current.calmMotion
    LaunchedEffect(on) {
        if (on && !calmMotion) {
            wiggle.snapTo(0f)
            wiggle.animateTo(1f, tween(durationMillis = 650, easing = FastOutSlowInEasing))
        }
    }
    val gold = palette.accentGold
    val fill = if (on) lerp(palette.cardSurface, gold, if (palette.isDarkTheme) 0.22f else 0.16f) else palette.elevatedSurface
    Box(
        // v3.6.4: a 48dp touch target around a slightly roomier 36dp mask pill.
        modifier = modifier
            .minimumInteractiveComponentSize()
            .height(36.dp)
            .width(56.dp)
            .clip(shape)
            .background(fill)
            .border(if (on) 1.5.dp else 1.dp, if (on) gold else palette.hairline(0.45f), shape)
            .clickable(
                role = Role.Switch,
                onClickLabel = if (on) "Turn Blind Date off" else "Turn Blind Date on",
                onClick = onToggle
            )
            .semantics { contentDescription = if (on) "Blind Date is on" else "Blind Date is off" },
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(id = R.drawable.blind_date_mask),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            alpha = if (on) 1f else 0.82f,
            modifier = Modifier
                .size(width = 44.dp, height = 28.dp)
                .graphicsLayer {
                    val t = wiggle.value
                    rotationZ = if (t in 0.001f..0.999f) sin(t * 3f * PI.toFloat()) * 6f * (1f - t) else 0f
                }
        )
        if (on) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 4.dp, end = 6.dp)
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(gold)
            )
        }
    }
}
