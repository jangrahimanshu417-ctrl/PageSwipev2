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
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.draw.drawBehind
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
        val cut = premise.take(maxChars)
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

private fun DrawScope.drawKraftSheet(seed: Int) {
    val w = size.width
    val h = size.height
    drawRect(Brush.linearGradient(listOf(KraftLight, KraftMid, KraftDark), start = Offset(0f, 0f), end = Offset(w, h)))
    val rng = java.util.Random(seed.toLong())
    // Fibres: short, slightly angled strokes in light and dark tones.
    val fibres = ((w * h) / 900f).toInt().coerceIn(60, 260)
    for (i in 0 until fibres) {
        val x = rng.nextFloat() * w
        val y = rng.nextFloat() * h
        val len = 4f + rng.nextFloat() * 14f
        val ang = (rng.nextFloat() - 0.5f) * 1.2f
        val light = rng.nextBoolean()
        drawLine(
            color = if (light) Color(0xFFE3C79E).copy(alpha = 0.35f) else Color(0xFF6E4E2E).copy(alpha = 0.22f),
            start = Offset(x, y),
            end = Offset(x + len * kotlin.math.cos(ang), y + len * kotlin.math.sin(ang)),
            strokeWidth = 0.6f + rng.nextFloat() * 0.8f
        )
    }
    // Speckles.
    for (i in 0 until fibres / 2) {
        drawCircle(
            color = Color(0xFF5A3E22).copy(alpha = 0.12f + rng.nextFloat() * 0.12f),
            radius = 0.5f + rng.nextFloat() * 1.1f,
            center = Offset(rng.nextFloat() * w, rng.nextFloat() * h)
        )
    }
    // Soft folds / creases.
    drawLine(Color.White.copy(alpha = 0.10f), Offset(0f, h * 0.18f), Offset(w, h * 0.30f), strokeWidth = 2f)
    drawLine(Color.Black.copy(alpha = 0.08f), Offset(0f, h * 0.19f), Offset(w, h * 0.31f), strokeWidth = 1f)
    drawLine(Color.White.copy(alpha = 0.08f), Offset(w * 0.12f, h), Offset(w * 0.88f, h * 0.62f), strokeWidth = 2f)
    // Edge shading so it reads as a wrapped parcel.
    drawRect(
        Brush.horizontalGradient(
            0f to Color.Black.copy(alpha = 0.22f),
            0.08f to Color.Transparent,
            0.92f to Color.Transparent,
            1f to Color.Black.copy(alpha = 0.18f)
        )
    )
}

private fun DrawScope.drawTwine(knot: Offset) {
    val w = size.width
    val h = size.height
    val dash = PathEffect.dashPathEffect(floatArrayOf(5f, 3f), 0f)
    // Vertical and horizontal runs (two strands each).
    for (d in listOf(-1.8f, 1.8f)) {
        drawLine(TwineDark, Offset(knot.x + d, 0f), Offset(knot.x + d, h), strokeWidth = 2.4f)
        drawLine(TwineLight, Offset(knot.x + d, 0f), Offset(knot.x + d, h), strokeWidth = 1.4f, pathEffect = dash)
        drawLine(TwineDark, Offset(0f, knot.y + d), Offset(w, knot.y + d), strokeWidth = 2.4f)
        drawLine(TwineLight, Offset(0f, knot.y + d), Offset(w, knot.y + d), strokeWidth = 1.4f, pathEffect = dash)
    }
}

private fun DrawScope.drawBow(knot: Offset) {
    val s = size.minDimension * 0.16f
    // Loops.
    for (dir in listOf(-1f, 1f)) {
        rotate(degrees = dir * -18f, pivot = knot) {
            val loop = Path().apply {
                moveTo(knot.x, knot.y)
                cubicTo(knot.x + dir * s * 0.6f, knot.y - s * 0.9f, knot.x + dir * s * 1.5f, knot.y - s * 0.5f, knot.x + dir * s * 1.25f, knot.y)
                cubicTo(knot.x + dir * s * 1.5f, knot.y + s * 0.5f, knot.x + dir * s * 0.6f, knot.y + s * 0.6f, knot.x, knot.y)
            }
            drawPath(loop, color = TwineDark, style = Stroke(width = 4f, cap = StrokeCap.Round))
            drawPath(loop, color = TwineLight, style = Stroke(width = 2f, cap = StrokeCap.Round))
        }
    }
    // Tails.
    for (dir in listOf(-1f, 1f)) {
        val tail = Path().apply {
            moveTo(knot.x, knot.y)
            cubicTo(
                knot.x + dir * s * 0.2f, knot.y + s * 0.5f,
                knot.x + dir * s * 0.6f, knot.y + s * 1.0f,
                knot.x + dir * s * 0.9f, knot.y + s * 1.5f
            )
        }
        drawPath(tail, color = TwineDark, style = Stroke(width = 3.6f, cap = StrokeCap.Round))
        drawPath(tail, color = TwineLight, style = Stroke(width = 1.8f, cap = StrokeCap.Round))
    }
    drawCircle(TwineDark, radius = s * 0.22f, center = knot)
    drawCircle(TwineLight, radius = s * 0.15f, center = knot)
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
 * Reads [progress] only while drawing, so tearing does not recompose the card.
 */
@Composable
fun KraftWrapping(progress: () -> Float, seed: Int, modifier: Modifier = Modifier) {
    Canvas(
        modifier = modifier.graphicsLayer {
            val t = progress().coerceIn(0f, 1f)
            alpha = (1f - t * t).coerceIn(0f, 1f)
        }
    ) {
        val p = progress().coerceIn(0f, 1f)
        if (p >= 0.999f) return@Canvas
        val w = size.width
        val h = size.height
        val knot = Offset(w * 0.5f, h * 0.36f)
        if (p <= 0.001f) {
            drawKraftSheet(seed)
            drawTwine(knot)
            drawBow(knot)
            return@Canvas
        }
        val pts = tearPoints(w, h, seed)
        for (left in listOf(true, false)) {
            val dir = if (left) -1f else 1f
            val path = halfPath(pts, w, h, left)
            withTransform({
                translate(left = dir * w * 0.75f * p, top = h * 0.05f * p)
                rotate(degrees = dir * 16f * p, pivot = Offset(if (left) 0f else w, h))
            }) {
                clipPath(path) {
                    drawKraftSheet(seed)
                    drawTwine(knot)
                    if (!left) drawBow(knot)
                }
                // Torn edge: pale, fibrous paper core.
                val edge = Path().apply {
                    pts.forEachIndexed { i, o -> if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) }
                }
                drawPath(edge, color = Color(0xFFEBD9B8).copy(alpha = 0.9f), style = Stroke(width = 3f))
                drawPath(edge, color = Color(0xFF7A5734).copy(alpha = 0.35f), style = Stroke(width = 1f))
            }
        }
    }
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

private val RibbonWine = Color(0xFFA3242B)

/**
 * The obvious way into Blind Date: a gift-wrapped toggle card at the top of For You.
 * On = every card arrives wrapped; off = about one card in six still does.
 */
@Composable
fun BlindDateRibbonCard(palette: ThemePalette, on: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(16.dp)
    val wiggle = remember { Animatable(0f) }
    LaunchedEffect(on) {
        if (on) {
            wiggle.snapTo(0f)
            wiggle.animateTo(1f, tween(durationMillis = 650, easing = FastOutSlowInEasing))
        }
    }
    val paperTint = lerp(palette.cardSurface, KraftMid, if (palette.isDarkTheme) 0.16f else 0.22f)
    val ribbon = lerp(RibbonWine, palette.accentGold, 0.12f)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.horizontalGradient(listOf(paperTint, palette.cardSurface)))
            .border(1.dp, if (on) palette.accentGold else palette.hairline(0.45f), shape)
            .drawBehind {
                // A satin ribbon runs down the card; the on/off tag sits on it like a knot.
                val x = size.width - 38.dp.toPx()
                val band = 11.dp.toPx()
                drawRect(ribbon.copy(alpha = 0.85f), topLeft = Offset(x - band / 2f, 0f), size = Size(band, size.height))
                drawRect(Color.White.copy(alpha = 0.18f), topLeft = Offset(x - band / 2f + 2f, 0f), size = Size(2f, size.height))
            }
            .clickable(
                role = Role.Switch,
                onClickLabel = if (on) "Turn Blind Date off" else "Turn Blind Date on",
                onClick = onToggle
            )
            .padding(start = 12.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BlindDateMiniParcel(
            modifier = Modifier.graphicsLayer {
                val t = wiggle.value
                rotationZ = if (t in 0.001f..0.999f) sin(t * 3f * PI.toFloat()) * 9f * (1f - t) else 0f
            }
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                "🎁 Blind Date with a Book",
                fontFamily = FontFamily.Serif,
                fontSize = 15.sp,
                color = palette.primaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                "Judge it by its tag, not its cover.",
                fontSize = 11.sp,
                fontStyle = FontStyle.Italic,
                color = palette.secondaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                if (on) "On: every card arrives wrapped" else "Tap to wrap every card (1 in 6 still surprise you)",
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.accentGold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .width(56.dp)
                .clip(RoundedCornerShape(50))
                .background(if (on) palette.accentGold else palette.elevatedSurface)
                .border(1.dp, palette.accentGold.copy(alpha = 0.8f), RoundedCornerShape(50))
                .padding(vertical = 5.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                if (on) "ON" else "OFF",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                color = if (on) palette.onAccent else palette.primaryText
            )
        }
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
    LaunchedEffect(on) {
        if (on) {
            wiggle.snapTo(0f)
            wiggle.animateTo(1f, tween(durationMillis = 650, easing = FastOutSlowInEasing))
        }
    }
    val gold = palette.accentGold
    val fill = if (on) lerp(palette.cardSurface, gold, if (palette.isDarkTheme) 0.22f else 0.16f) else palette.elevatedSurface
    Box(
        modifier = modifier
            .height(32.dp)
            .width(54.dp)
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
