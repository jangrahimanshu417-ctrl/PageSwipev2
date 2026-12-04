package com.pageswipe.app

import android.graphics.Paint
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.sin

// ---------------------------------------------------------------------------
// v2.8.1 Reading DNA "Your clothbound shelf": the reader's favourites as real
// cloth-bound spines on a walnut shelf. Widths follow page counts, titles are
// set vertically in foil small caps with the author's surname at the foot, the
// odd book leans, and a brass bookend closes each shelf. Tap a spine to open it.
// ---------------------------------------------------------------------------

private val WoodTop = Color(0xFF8A5A34)
private val WoodFront = Color(0xFF5E3A21)
private val WoodDark = Color(0xFF3A2414)
private val AlcoveTop = Color(0xFF2B1B10)
private val AlcoveBottom = Color(0xFF3E2817)
private val BrassLight = Color(0xFFE8C77C)
private val BrassMid = Color(0xFFB98D3F)
private val BrassDark = Color(0xFF7A5822)

private const val MAX_SHOWN = 48

private fun contrast(a: Color, b: Color): Float {
    val la = a.luminance()
    val lb = b.luminance()
    return (maxOf(la, lb) + 0.05f) / (minOf(la, lb) + 0.05f)
}

/** Foil that stays legible on the binding: the book's own foil if it reads well, else gold or blind-stamped dark ink. */
private fun legibleFoil(binding: Color, foil: Color): Color {
    if (contrast(binding, foil) >= 3.2f) return foil
    val gold = Color(0xFFF0D48E)
    if (contrast(binding, gold) >= 3.2f) return gold
    val ivory = Color(0xFFFFF6E0)
    if (contrast(binding, ivory) >= 3.2f) return ivory
    return Color(0xFF22170E)
}

private fun spineHash(id: String, salt: Int): Float {
    var h = id.hashCode() xor (salt * 0x5bd1e995)
    h = h xor (h ushr 15)
    h *= 0x2c1b3c6d
    h = h xor (h ushr 12)
    return (h and 0xFFFF) / 65535f
}

private fun spineWidth(b: BookVolume): Dp =
    if (b.pages > 0) (22f + b.pages / 28f).coerceIn(22f, 40f).dp else (25f + spineHash(b.id, 1) * 9f).dp

private fun spineHeight(b: BookVolume): Dp =
    (114f + spineHash(b.id, 2) * 28f + (if (b.pages > 600) 6f else 0f)).coerceAtMost(150f).dp

private fun surname(author: String): String {
    val clean = author.split(",", "&", " and ").firstOrNull()?.trim().orEmpty()
    return clean.split(" ").lastOrNull { it.isNotBlank() }?.trim(' ', '.')?.uppercase().orEmpty()
}

private class SpinePaints(density: Float) {
    val title = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        letterSpacing = 0.08f
        textAlign = Paint.Align.CENTER
    }
    val author = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.SERIF, Typeface.NORMAL)
        letterSpacing = 0.1f
        textAlign = Paint.Align.CENTER
    }
    val shadow = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        letterSpacing = 0.08f
        textAlign = Paint.Align.CENTER
    }
    val d: Float = density
}

@Composable
fun ClothboundShelf(palette: ThemePalette, books: List<BookVolume>, modifier: Modifier = Modifier) {
    var opening by remember { mutableStateOf<BookVolume?>(null) }
    var origin by remember { mutableStateOf<Rect?>(null) }
    val toScreen = rememberScreenRectOf()
    val shown = remember(books) { books.take(MAX_SHOWN) }
    val rows = remember(shown) {
        if (shown.size > 12) {
            val half = (shown.size + 1) / 2
            listOf(shown.take(half), shown.drop(half))
        } else {
            listOf(shown)
        }
    }
    DossierCard(palette = palette, modifier = modifier.fillMaxWidth()) {
        SectionLabel(
            "03 / Your clothbound shelf • ${books.size} ${if (books.size == 1) "favourite" else "favourites"}",
            palette
        )
        rows.forEach { row ->
            ShelfRow(
                books = row,
                onOpen = { b, coords ->
                    origin = toScreen(coords)
                    opening = b
                }
            )
        }
        Text(
            if (books.size > MAX_SHOWN) {
                "Showing ${MAX_SHOWN} of your favourites · tap a spine to open it"
            } else {
                "Hooked! and Worth it books · tap a spine to open it"
            },
            fontFamily = FontFamily.Serif,
            fontStyle = FontStyle.Italic,
            fontSize = 11.sp,
            color = palette.secondaryText
        )
    }
    opening?.let { b ->
        BookOpeningDialog(book = b, palette = palette, onDismiss = { opening = null }, origin = origin)
    }
}

@Composable
private fun ShelfRow(books: List<BookVolume>, onOpen: (BookVolume, LayoutCoordinates?) -> Unit) {
    val plank = 15.dp
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(186.dp)
            .clip(RoundedCornerShape(10.dp))
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) { drawShelfBay(plank.toPx()) }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(start = 14.dp, end = 10.dp, bottom = plank + 8.dp, top = 12.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            books.forEachIndexed { i, b ->
                val lean = i > 0 && i % 7 == 4 && i != books.lastIndex
                val h = spineHeight(b)
                if (lean) Spacer(Modifier.width(h * 0.12f))
                Spine(book = b, height = h, lean = lean, onOpen = onOpen)
                Spacer(Modifier.width(if (lean) 3.dp else 1.5.dp))
            }
            Spacer(Modifier.width(4.dp))
            Canvas(modifier = Modifier.width(30.dp).height(104.dp)) { drawBookend() }
        }
    }
}

@Composable
private fun Spine(book: BookVolume, height: Dp, lean: Boolean, onOpen: (BookVolume, LayoutCoordinates?) -> Unit) {
    val coords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val width = spineWidth(book)
    val foil = remember(book.bindingColor, book.foilColor) { legibleFoil(book.bindingColor, book.foilColor) }
    val title = remember(book.title) { book.title.trim().uppercase() }
    val author = remember(book.author) { surname(book.author) }
    val paints = remember { arrayOfNulls<SpinePaints>(1) }
    Box(
        modifier = Modifier
            .width(width)
            .height(height)
            .onGloballyPositioned { coords[0] = it }
            .graphicsLayer {
                if (lean) {
                    transformOrigin = TransformOrigin(0f, 1f)
                    rotationZ = -7f
                }
                shadowElevation = 3f
            }
            .clip(RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp, bottomStart = 1.dp, bottomEnd = 1.dp))
            .clickable(role = Role.Button, onClickLabel = "Open ${book.title} by ${book.author}") { onOpen(book, coords[0]) }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val p = paints[0] ?: SpinePaints(density).also { paints[0] = it }
            drawSpine(book, foil, title, author, p)
        }
    }
}

/** The alcove behind the books and the walnut plank they stand on. */
private fun DrawScope.drawShelfBay(plank: Float) {
    val w = size.width
    val h = size.height
    val shelfTop = h - plank - 8.dp.toPx()
    drawRect(Brush.verticalGradient(listOf(AlcoveTop, AlcoveBottom), endY = shelfTop))
    // Faint back-panel boards.
    var x = 0f
    val board = 64.dp.toPx()
    while (x < w) {
        drawLine(Color.Black.copy(alpha = 0.22f), Offset(x, 0f), Offset(x, shelfTop), strokeWidth = 1.dp.toPx())
        x += board
    }
    // Lamp-light pooling from above.
    drawRect(
        Brush.radialGradient(
            listOf(Color(0xFFFFD9A0).copy(alpha = 0.12f), Color.Transparent),
            center = Offset(w * 0.4f, 0f),
            radius = w * 0.7f
        ),
        size = Size(w, shelfTop)
    )
    // Plank: top face, front edge, grain and the shadow it casts.
    val topFace = 5.dp.toPx()
    drawRect(Brush.verticalGradient(listOf(WoodTop, lerp(WoodTop, WoodFront, 0.5f)), startY = shelfTop, endY = shelfTop + topFace), topLeft = Offset(0f, shelfTop), size = Size(w, topFace))
    drawRect(Brush.verticalGradient(listOf(WoodFront, WoodDark), startY = shelfTop + topFace, endY = shelfTop + plank), topLeft = Offset(0f, shelfTop + topFace), size = Size(w, plank - topFace))
    drawLine(Color(0xFFC08B5A).copy(alpha = 0.55f), Offset(0f, shelfTop + topFace), Offset(w, shelfTop + topFace), strokeWidth = 1.dp.toPx())
    for (k in 0 until 4) {
        val gy = shelfTop + topFace + (k + 1) * (plank - topFace) / 5f
        val path = Path()
        path.moveTo(0f, gy)
        var gx = 0f
        while (gx <= w) {
            path.lineTo(gx, gy + sin(gx / (38f + k * 9f) + k) * 1.2f)
            gx += 12f
        }
        drawPath(path, Color.Black.copy(alpha = 0.14f), style = Stroke(width = 0.8f))
    }
    // Contact shadow on the plank under the books.
    drawRect(
        Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.35f), Color.Transparent), startY = shelfTop, endY = shelfTop + topFace),
        topLeft = Offset(0f, shelfTop),
        size = Size(w, topFace)
    )
    // Depth shadow beneath the plank.
    drawRect(
        Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.45f), Color.Transparent), startY = shelfTop + plank, endY = h),
        topLeft = Offset(0f, shelfTop + plank),
        size = Size(w, h - shelfTop - plank)
    )
}

private fun DrawScope.drawSpine(book: BookVolume, foil: Color, title: String, author: String, p: SpinePaints) {
    val w = size.width
    val h = size.height
    val base = book.bindingColor
    // Rounded cloth spine: light catches the left third.
    drawRect(
        Brush.horizontalGradient(
            listOf(
                lerp(base, Color.Black, 0.35f),
                lerp(base, Color.White, 0.12f),
                base,
                lerp(base, Color.Black, 0.22f),
                lerp(base, Color.Black, 0.45f)
            )
        )
    )
    // Cloth weave.
    val step = 2.dp.toPx()
    var y = 0f
    while (y < h) {
        drawLine(Color.Black.copy(alpha = 0.06f), Offset(0f, y), Offset(w, y), strokeWidth = 0.5f)
        y += step
    }
    var x = step / 2f
    while (x < w) {
        drawLine(Color.White.copy(alpha = 0.035f), Offset(x, 0f), Offset(x, h), strokeWidth = 0.5f)
        x += step
    }
    // Foil bands at head and tail.
    val d = p.d
    val bandInset = 7f * d
    listOf(bandInset, h - bandInset).forEachIndexed { i, by ->
        val dir = if (i == 0) 1f else -1f
        drawRect(foil.copy(alpha = 0.9f), topLeft = Offset(2f * d, by - 1.2f * d), size = Size(w - 4f * d, 2.4f * d))
        drawLine(foil.copy(alpha = 0.7f), Offset(2f * d, by + dir * 3.4f * d), Offset(w - 2f * d, by + dir * 3.4f * d), strokeWidth = 0.7f * d)
    }
    // Head and tail caps, a touch darker.
    drawRect(Color.Black.copy(alpha = 0.18f), size = Size(w, 2.5f * d))
    drawRect(Color.Black.copy(alpha = 0.22f), topLeft = Offset(0f, h - 2.5f * d), size = Size(w, 2.5f * d))

    val canvas = drawContext.canvas.nativeCanvas
    val cx = w / 2f
    val headEnd = bandInset + 7f * d
    val tailStart = h - bandInset - 7f * d
    // Author's surname at the foot.
    var authorLen = 0f
    if (author.isNotEmpty()) {
        p.author.textSize = (if (w < 26f * d) 7f else 7.8f) * d * 1.05f
        p.author.color = foil.copy(alpha = 0.88f).toArgb()
        val maxAuthor = minOf(44f * d, (tailStart - headEnd) * 0.34f)
        val a = TextUtils.ellipsize(author, p.author, maxAuthor, TextUtils.TruncateAt.END).toString()
        authorLen = p.author.measureText(a)
        val mid = tailStart - authorLen / 2f
        canvas.save()
        canvas.translate(cx, mid)
        canvas.rotate(-90f)
        canvas.drawText(a, 0f, p.author.textSize * 0.36f, p.author)
        canvas.restore()
        // A small foil diamond between title and author.
        val dy = tailStart - authorLen - 5f * d
        val dia = Path()
        dia.moveTo(cx, dy - 2f * d)
        dia.lineTo(cx + 2f * d, dy)
        dia.lineTo(cx, dy + 2f * d)
        dia.lineTo(cx - 2f * d, dy)
        dia.close()
        drawPath(dia, foil.copy(alpha = 0.8f))
    }
    // Title, set vertically (reading bottom to top), single line with an ellipsis.
    val titleEnd = if (authorLen > 0f) tailStart - authorLen - 10f * d else tailStart
    val avail = (titleEnd - headEnd).coerceAtLeast(10f * d)
    val fontPx = if (w < 26f * d) 9.6f else 10.6f
    p.title.textSize = fontPx * d * 1.05f
    p.shadow.textSize = p.title.textSize
    p.title.color = foil.toArgb()
    p.shadow.color = (if (foil.luminance() > 0.45f) Color.Black.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.25f)).toArgb()
    val t = TextUtils.ellipsize(title, p.title, avail, TextUtils.TruncateAt.END).toString()
    val mid = headEnd + avail / 2f
    canvas.save()
    canvas.translate(cx, mid)
    canvas.rotate(-90f)
    val baseline = p.title.textSize * 0.36f
    canvas.drawText(t, 0f, baseline + 0.8f * d, p.shadow)
    canvas.drawText(t, 0f, baseline, p.title)
    canvas.restore()
}

/** A brass bookend: an arched upright on a foot plate. */
private fun DrawScope.drawBookend() {
    val w = size.width
    val h = size.height
    val upright = w * 0.38f
    val foot = 5.dp.toPx()
    val left = w * 0.18f
    val arch = Path()
    arch.moveTo(left, h - foot)
    arch.lineTo(left, upright * 0.9f)
    arch.cubicTo(left, upright * 0.2f, left + upright, upright * 0.2f, left + upright, upright * 0.9f)
    arch.lineTo(left + upright, h - foot)
    arch.close()
    drawPath(arch, Brush.horizontalGradient(listOf(BrassDark, BrassLight, BrassMid, BrassDark), startX = left, endX = left + upright))
    drawPath(arch, BrassDark.copy(alpha = 0.8f), style = Stroke(width = 0.8.dp.toPx()))
    drawCircle(BrassDark.copy(alpha = 0.7f), radius = upright * 0.18f, center = Offset(left + upright / 2f, upright * 0.95f), style = Stroke(width = 0.8.dp.toPx()))
    drawRoundRect(
        Brush.verticalGradient(listOf(BrassLight, BrassDark)),
        topLeft = Offset(0f, h - foot),
        size = Size(w, foot),
        cornerRadius = CornerRadius(1.5.dp.toPx())
    )
    drawRect(Color.Black.copy(alpha = 0.3f), topLeft = Offset(left + upright, h - foot - 2.dp.toPx()), size = Size(1.dp.toPx(), foot))
}
