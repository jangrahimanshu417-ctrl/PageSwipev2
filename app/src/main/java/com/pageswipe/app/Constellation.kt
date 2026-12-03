package com.pageswipe.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

// ---------------------------------------------------------------------------
// Reading DNA constellation: the reader's genres, authors, themes and pace as a
// night sky. Star size = learned affinity (TasteEngine). Tap a star for its label.
// ---------------------------------------------------------------------------

enum class StarKind(val label: String) { GENRE("Genre"), AUTHOR("Author"), THEME("Theme"), PACE("Pace") }

data class ReadingStar(
    val label: String,
    val kind: StarKind,
    /** 0..1, drives the star's size. */
    val weight: Float,
    /** Normalised position in the sky (0..1). */
    val x: Float,
    val y: Float,
    val detail: String
)

data class ReadingConstellation(
    val stars: List<ReadingStar>,
    val links: List<Pair<Int, Int>>,
    val traits: List<String>
) {
    val isEmpty: Boolean get() = stars.isEmpty()
}

object ConstellationEngine {
    private val EMPTY = ReadingConstellation(emptyList(), emptyList(), emptyList())

    private class Node(
        val label: String,
        val kind: StarKind,
        val weight: Float,
        val detail: String,
        val parent: Int,
        var x: Float = 0.5f,
        var y: Float = 0.5f,
        var angle: Float = 0f
    )

    private fun pacePhrase(p: PacingFilter): String = when (p) {
        PacingFilter.SLOW_BURN -> "Slow burns"
        PacingFilter.FAST -> "Fast reads"
        PacingFilter.BREAKNECK -> "Breakneck pace"
        PacingFilter.ALL -> "Any pace"
    }

    fun build(books: List<BookVolume>, profile: TasteProfile): ReadingConstellation {
        if (!profile.hasSignals) return EMPTY
        val genres = profile.genreAffinity.entries
            .filter { it.value > 0.05 }
            .sortedByDescending { it.value }
            .take(6)
        if (genres.isEmpty()) return EMPTY

        val positive = books.filter {
            it.vibe == ShelfVibe.LOVED || it.vibe == ShelfVibe.GOOD || it.vibe == ShelfVibe.WANT_TO_READ
        }
        val maxGenre = genres.first().value.coerceAtLeast(0.05)
        val nodes = ArrayList<Node>()
        val genreIndex = HashMap<BookThemeStyle, Int>()
        genres.forEach { (style, aff) ->
            val likes = profile.genreLikes[style] ?: 0
            genreIndex[style] = nodes.size
            nodes.add(
                Node(
                    label = style.label,
                    kind = StarKind.GENRE,
                    weight = (0.38 + 0.62 * (aff / maxGenre)).toFloat().coerceIn(0.3f, 1f),
                    detail = if (likes > 0) {
                        "Genre · $likes liked or saved ${if (likes == 1) "book" else "books"}"
                    } else {
                        "Genre · a pull learned from your ratings"
                    },
                    parent = -1
                )
            )
        }

        fun parentFor(candidates: List<BookVolume>): Int {
            val style = candidates.groupingBy { it.style }.eachCount()
                .entries.filter { it.key in genreIndex }
                .maxByOrNull { it.value }?.key
            return style?.let { genreIndex[it] } ?: 0
        }

        // Authors the reader keeps coming back to.
        val authorNames = HashMap<String, String>()
        positive.forEach { b ->
            val k = TasteEngine.authorKey(b.author)
            if (k.isNotEmpty() && !authorNames.containsKey(k)) authorNames[k] = b.author.trim()
        }
        profile.authorAffinity.entries
            .filter { it.value >= 0.15 && authorNames.containsKey(it.key) }
            .sortedByDescending { it.value }
            .take(4)
            .forEach { (key, aff) ->
                val theirs = positive.filter { TasteEngine.authorKey(it.author) == key }
                nodes.add(
                    Node(
                        label = authorNames[key] ?: key,
                        kind = StarKind.AUTHOR,
                        weight = (0.25 + 0.45 * aff).toFloat().coerceIn(0.22f, 0.7f),
                        detail = "Author · ${theirs.size} of their books liked or saved",
                        parent = parentFor(theirs)
                    )
                )
            }

        // Recurring themes (keywords from the spoiler-free premises of books the reader liked).
        profile.tokenWeights.entries
            .filter { it.value >= 0.2 }
            .sortedByDescending { it.value }
            .take(5)
            .forEach { (token, w) ->
                val withToken = positive.filter { token in TasteEngine.tokensFor(it) }
                if (withToken.isEmpty()) return@forEach
                nodes.add(
                    Node(
                        label = token.replaceFirstChar { it.uppercase() },
                        kind = StarKind.THEME,
                        weight = (0.2 + 0.4 * w).toFloat().coerceIn(0.18f, 0.6f),
                        detail = "Theme · appears in ${withToken.size} ${if (withToken.size == 1) "book" else "books"} you liked or saved",
                        parent = parentFor(withToken)
                    )
                )
            }

        // The pace the reader leans into.
        listOf(PacingFilter.SLOW_BURN, PacingFilter.FAST, PacingFilter.BREAKNECK)
            .map { it to (profile.paceAffinity[it] ?: 0.0) }
            .filter { it.second >= 0.15 }
            .maxByOrNull { it.second }
            ?.let { (pace, aff) ->
                nodes.add(
                    Node(
                        label = pacePhrase(pace),
                        kind = StarKind.PACE,
                        weight = (0.3 + 0.4 * aff).toFloat().coerceIn(0.3f, 0.7f),
                        detail = "Pace · the tempo you rate highest",
                        parent = 0
                    )
                )
            }

        layout(nodes, genres.size)

        val links = ArrayList<Pair<Int, Int>>()
        // Genres are joined in order around the sky, like the figure of a constellation.
        val ring = (0 until genres.size).sortedBy { nodes[it].angle }
        for (i in 0 until ring.size - 1) links.add(ring[i] to ring[i + 1])
        nodes.forEachIndexed { i, n -> if (n.parent >= 0 && n.kind != StarKind.GENRE) links.add(i to n.parent) }

        val stars = nodes.map { ReadingStar(it.label, it.kind, it.weight, it.x, it.y, it.detail) }
        return ReadingConstellation(stars, links, profile.leanings.take(4))
    }

    private fun layout(nodes: List<Node>, genreCount: Int) {
        val rng = Random(nodes.joinToString("|") { it.label }.hashCode())
        for (i in 0 until genreCount) {
            val n = nodes[i]
            if (genreCount == 1) {
                n.x = 0.5f
                n.y = 0.5f
                n.angle = 0f
                continue
            }
            val a = (-PI / 2.0 + i * 2.0 * PI / genreCount + (rng.nextFloat() - 0.5f) * 0.5f).toFloat()
            val r = 0.20f + 0.12f * (1f - n.weight) + rng.nextFloat() * 0.05f
            n.angle = a
            n.x = 0.5f + r * cos(a)
            n.y = 0.5f + r * sin(a)
        }
        val childCounts = HashMap<Int, Int>()
        val childSeen = HashMap<Int, Int>()
        for (i in genreCount until nodes.size) childCounts[nodes[i].parent] = (childCounts[nodes[i].parent] ?: 0) + 1
        for (i in genreCount until nodes.size) {
            val n = nodes[i]
            val p = nodes[n.parent.coerceIn(0, genreCount - 1)]
            val m = childCounts[n.parent] ?: 1
            val j = childSeen[n.parent] ?: 0
            childSeen[n.parent] = j + 1
            val a = if (genreCount == 1) {
                (j * 2.0 * PI / m + rng.nextFloat() * 0.4f).toFloat()
            } else {
                p.angle + (j - (m - 1) / 2f) * 0.8f + (rng.nextFloat() - 0.5f) * 0.25f
            }
            val d = 0.16f + rng.nextFloat() * 0.06f
            n.angle = a
            n.x = p.x + d * cos(a)
            n.y = p.y + d * sin(a)
        }
        // Gentle relaxation so no two stars sit on top of each other.
        repeat(40) {
            for (i in nodes.indices) {
                for (k in i + 1 until nodes.size) {
                    val a = nodes[i]
                    val b = nodes[k]
                    val dx = b.x - a.x
                    val dy = b.y - a.y
                    val dist = sqrt(dx * dx + dy * dy)
                    val min = 0.11f
                    if (dist < min) {
                        val push = (min - dist) / 2f
                        val ux = if (dist > 0.0001f) dx / dist else 0.7f
                        val uy = if (dist > 0.0001f) dy / dist else 0.7f
                        a.x -= ux * push
                        a.y -= uy * push
                        b.x += ux * push
                        b.y += uy * push
                    }
                }
            }
            nodes.forEach {
                it.x = it.x.coerceIn(0.08f, 0.92f)
                it.y = it.y.coerceIn(0.10f, 0.90f)
            }
        }
    }
}

private fun skyTop(palette: ThemePalette): Color = lerp(palette.bookCoverFrame, Color.Black, 0.62f)
private fun skyBottom(palette: ThemePalette): Color = lerp(palette.bookCoverFrame, Color.Black, 0.30f)

private fun starTint(kind: StarKind, palette: ThemePalette): Color = when (kind) {
    StarKind.GENRE -> lerp(palette.accentHighlight, Color.White, 0.55f)
    StarKind.AUTHOR -> lerp(palette.accentHighlight, Color(0xFFFFD79A), 0.5f)
    StarKind.THEME -> lerp(Color(0xFFB9D2FF), palette.accentHighlight, 0.25f)
    StarKind.PACE -> lerp(Color(0xFFF4B9A6), palette.accentHighlight, 0.25f)
}

/** The twinkling sky card on the Reading DNA tab. */
@Composable
fun ReadingConstellationCard(
    palette: ThemePalette,
    constellation: ReadingConstellation,
    onShare: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selected by remember(constellation) { mutableIntStateOf(-1) }
    val transition = rememberInfiniteTransition(label = "constellation")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(durationMillis = 7000, easing = LinearEasing)),
        label = "twinkle"
    )
    val dust = remember {
        val rng = Random(7)
        List(70) { floatArrayOf(rng.nextFloat(), rng.nextFloat(), 0.4f + rng.nextFloat() * 0.9f, rng.nextFloat() * 6.28f) }
    }
    val labelPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create(Typeface.SERIF, Typeface.NORMAL) } }
    val top = skyTop(palette)
    val bottom = skyBottom(palette)
    val lineColor = lerp(palette.accentHighlight, Color.White, 0.4f)
    val skyShape = RoundedCornerShape(14.dp)

    DossierCard(palette = palette, modifier = modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SectionLabel("✦ Your reading constellation", palette, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            if (!constellation.isEmpty) {
                OutlineButton(
                    text = "Share",
                    onClick = onShare,
                    palette = palette,
                    icon = Icons.Rounded.Share,
                    height = 34.dp,
                    fontSize = 11,
                    contentColor = palette.accentGold
                )
            }
        }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(260.dp)
                .clip(skyShape)
                .border(1.dp, palette.hairline(0.35f), skyShape)
                .pointerInput(constellation) {
                    detectTapGestures { pos ->
                        val w = size.width.toFloat()
                        val h = size.height.toFloat()
                        var best = -1
                        var bestD = Float.MAX_VALUE
                        constellation.stars.forEachIndexed { i, s ->
                            val dx = s.x * w - pos.x
                            val dy = s.y * h - pos.y
                            val d = dx * dx + dy * dy
                            if (d < bestD) {
                                bestD = d
                                best = i
                            }
                        }
                        val limit = 40.dp.toPx()
                        selected = if (best >= 0 && bestD <= limit * limit && selected != best) best else -1
                    }
                }
        ) {
            val w = size.width
            val h = size.height
            drawRect(Brush.verticalGradient(listOf(top, bottom)))
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(palette.accentHighlight.copy(alpha = 0.10f), Color.Transparent),
                    center = Offset(w * 0.5f, h * 0.5f),
                    radius = w * 0.6f
                ),
                radius = w * 0.6f,
                center = Offset(w * 0.5f, h * 0.5f)
            )
            dust.forEach { d ->
                val tw = 0.5f + 0.5f * sin(phase * 2f + d[3])
                drawCircle(
                    color = Color.White.copy(alpha = 0.10f + 0.25f * tw),
                    radius = d[2].dp.toPx() * 0.6f,
                    center = Offset(d[0] * w, d[1] * h)
                )
            }
            val stars = constellation.stars
            constellation.links.forEach { (a, b) ->
                val sa = stars.getOrNull(a)
                val sb = stars.getOrNull(b)
                if (sa != null && sb != null) {
                    val lit = selected == a || selected == b
                    drawLine(
                        color = lineColor.copy(alpha = if (lit) 0.55f else 0.22f),
                        start = Offset(sa.x * w, sa.y * h),
                        end = Offset(sb.x * w, sb.y * h),
                        strokeWidth = (if (lit) 1.4f else 1f) * 1.dp.toPx()
                    )
                }
            }
            stars.forEachIndexed { i, s ->
                val c = Offset(s.x * w, s.y * h)
                val tint = starTint(s.kind, palette)
                val tw = 0.5f + 0.5f * sin(phase * (1 + i % 3) + i * 1.7f)
                val r = 2.5.dp.toPx() + s.weight * 5.5.dp.toPx()
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(tint.copy(alpha = 0.30f + 0.25f * tw), Color.Transparent),
                        center = c,
                        radius = r * 3.4f
                    ),
                    radius = r * 3.4f,
                    center = c
                )
                drawCircle(color = tint.copy(alpha = 0.85f + 0.15f * tw), radius = r * 0.55f, center = c)
                if (s.weight >= 0.55f) {
                    val arm = r * (1.6f + 0.6f * tw)
                    val sparkle = tint.copy(alpha = 0.35f + 0.3f * tw)
                    drawLine(sparkle, Offset(c.x - arm, c.y), Offset(c.x + arm, c.y), strokeWidth = 1.dp.toPx())
                    drawLine(sparkle, Offset(c.x, c.y - arm), Offset(c.x, c.y + arm), strokeWidth = 1.dp.toPx())
                }
                if (i == selected) {
                    drawCircle(
                        color = palette.accentHighlight.copy(alpha = 0.85f),
                        radius = r * 1.9f,
                        center = c,
                        style = Stroke(width = 1.2f * 1.dp.toPx())
                    )
                }
                if (s.kind == StarKind.GENRE || i == selected) {
                    labelPaint.textSize = (if (i == selected) 12f else 10.5f) * 1.sp.toPx()
                    labelPaint.color = Color.White.copy(alpha = if (i == selected) 0.95f else 0.72f).toArgb()
                    val tw2 = labelPaint.measureText(s.label)
                    val edge = 4.dp.toPx()
                    val lx = (c.x - tw2 / 2f).coerceIn(edge, maxOf(edge, w - tw2 - edge))
                    val below = c.y + r * 2.2f + labelPaint.textSize
                    val ly = if (below > h - 6.dp.toPx()) c.y - r * 2.2f else below
                    drawContext.canvas.nativeCanvas.drawText(s.label, lx, ly, labelPaint)
                }
            }
        }
        val sel = constellation.stars.getOrNull(selected)
        when {
            constellation.isEmpty -> Column {
                EmptyShelfIllustration(palette = palette, height = 72.dp)
                Text(
                    "Your sky is still dark. Rate, save or skip a few books and your genres, authors and themes will appear here as stars.",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = palette.secondaryText
                )
            }
            sel != null -> Text(
                "✦ ${sel.label} — ${sel.detail}",
                fontSize = 12.sp,
                lineHeight = 17.sp,
                fontFamily = FontFamily.Serif,
                color = palette.primaryText
            )
            else -> Text(
                "Bright stars are your strongest pulls. Tap any star to read it.",
                fontSize = 11.sp,
                fontStyle = FontStyle.Italic,
                color = palette.secondaryText
            )
        }
    }
}

object ConstellationShare {
    /** Renders the share card (constellation, title, top traits, app name) and opens the share sheet. */
    fun share(context: Context, palette: ThemePalette, constellation: ReadingConstellation, archetype: String): Boolean {
        val bmp = runCatching { render(palette, constellation, archetype) }.getOrNull() ?: return false
        return ShareImage.sharePng(context, bmp, "PageSwipe-Reading-Constellation.png", "Share my reading constellation")
    }

    fun render(palette: ThemePalette, constellation: ReadingConstellation, archetype: String): Bitmap {
        val width = 1080
        val height = 1350
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, 0f, height.toFloat(),
                skyTop(palette).toArgb(), skyBottom(palette).toArgb(), Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bg)

        val gold = lerp(palette.accentHighlight, Color.White, 0.15f).toArgb()
        val cream = Color(0xFFF3EBDA).toArgb()
        val frame = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = gold
            style = Paint.Style.STROKE
            strokeWidth = 3f
            alpha = 170
        }
        canvas.drawRoundRect(40f, 40f, width - 40f, height - 40f, 36f, 36f, frame)
        frame.strokeWidth = 1.5f
        frame.alpha = 90
        canvas.drawRoundRect(56f, 56f, width - 56f, height - 56f, 28f, 28f, frame)

        val rng = Random(11)
        val dust = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE }
        repeat(170) {
            dust.alpha = 30 + rng.nextInt(110)
            canvas.drawCircle(80f + rng.nextFloat() * (width - 160f), 80f + rng.nextFloat() * (height - 160f), 0.8f + rng.nextFloat() * 2.2f, dust)
        }

        val kicker = ShareImage.paint(gold, 28f, bold = true).apply { letterSpacing = 0.22f }
        ShareImage.drawCentered(canvas, "PAGESWIPE · READING DNA", width / 2f, 140f, kicker)
        val title = ShareImage.paint(cream, 72f, serif = true)
        ShareImage.drawCentered(canvas, "My Reading Constellation", width / 2f, 232f, title)
        val sub = ShareImage.paint(gold, 36f, serif = true, italic = true)
        ShareImage.drawCentered(canvas, ShareImage.wrap(archetype, sub, width - 200f, 1).firstOrNull() ?: "", width / 2f, 292f, sub)

        // Sky panel.
        val left = 90f
        val topY = 340f
        val skyW = width - 180f
        val skyH = 640f
        val stars = constellation.stars
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = cream
            alpha = 80
            strokeWidth = 2.2f
        }
        constellation.links.forEach { (a, b) ->
            val sa = stars.getOrNull(a)
            val sb = stars.getOrNull(b)
            if (sa != null && sb != null) {
                canvas.drawLine(left + sa.x * skyW, topY + sa.y * skyH, left + sb.x * skyW, topY + sb.y * skyH, line)
            }
        }
        val glow = Paint(Paint.ANTI_ALIAS_FLAG)
        val core = Paint(Paint.ANTI_ALIAS_FLAG)
        val label = ShareImage.paint(cream, 27f, serif = true)
        val smallLabel = ShareImage.paint(cream, 22f).apply { alpha = 200 }
        stars.forEach { s ->
            val cx = left + s.x * skyW
            val cy = topY + s.y * skyH
            val tint = starTint(s.kind, palette)
            val r = 7f + s.weight * 15f
            glow.shader = RadialGradient(
                cx, cy, r * 3.6f,
                intArrayOf(tint.copy(alpha = 0.55f).toArgb(), tint.copy(alpha = 0f).toArgb()),
                null,
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, cy, r * 3.6f, glow)
            core.color = tint.toArgb()
            canvas.drawCircle(cx, cy, r * 0.6f, core)
            val p = if (s.kind == StarKind.GENRE) label else smallLabel
            val text = ShareImage.wrap(s.label, p, 300f, 1).firstOrNull() ?: s.label
            val tw = p.measureText(text)
            val lx = (cx - tw / 2f).coerceIn(70f, maxOf(70f, width - 70f - tw))
            canvas.drawText(text, lx, cy + r * 2.4f + p.textSize, p)
        }

        // Top traits.
        val traitsTitle = ShareImage.paint(gold, 26f, bold = true).apply { letterSpacing = 0.18f }
        ShareImage.drawCentered(canvas, "TOP TRAITS", width / 2f, 1060f, traitsTitle)
        val traitText = constellation.traits.ifEmpty { constellation.stars.filter { it.kind == StarKind.GENRE }.take(3).map { it.label } }
        val traitsPaint = ShareImage.paint(cream, 34f, serif = true)
        val lines = ShareImage.wrap(traitText.joinToString("  ·  "), traitsPaint, width - 220f, 2)
        ShareImage.drawLines(canvas, lines, 0f, 1112f, 46f, traitsPaint, centerX = width / 2f)

        val footer = ShareImage.paint(gold, 26f, serif = true, italic = true)
        ShareImage.drawCentered(canvas, "PageSwipe — your personal reading room", width / 2f, height - 92f, footer)
        return bmp
    }
}
