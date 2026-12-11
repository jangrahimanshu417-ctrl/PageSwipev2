package com.pageswipe.app

import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// ---------------------------------------------------------------------------
// v2.8.1 room identity beyond the painting, applied through the shared DesignSystem pieces:
//  - the day / night palette blend (dusk, dawn and the 1.2 s manual crossfade)
//  - card frames (leather stitching, pressed leaf, brass corners, star-dust, jali, pinstripe, vellum,
//    deco double rules, castle arch), a soft backdrop-tinted halo under translucent cards
//  - button shapes and inner trims, section-label plaques and rules.
// Everything is restrained and drawn in the card's padding, never over the text.
// ---------------------------------------------------------------------------

/** v2.8.1 card fill opacity in painted rooms. v2.8.2: cards follow the reader's glass instead ([RoomGlass.cardAlpha]). */
const val ROOM_CARD_ALPHA = 0.86f

/** The palette of [theme] at night blend [mix] (0 = day, 1 = night). Non-room themes ignore [mix]. */
fun roomPaletteFor(theme: AppVisualTheme, mix: Float): ThemePalette {
    if (!theme.isRoomTheme || mix <= 0.001f) return paletteForTheme(theme, false)
    if (mix >= 0.999f) return paletteForTheme(theme, true)
    return lerpPalette(paletteForTheme(theme, false), paletteForTheme(theme, true), mix)
}

fun lerpPalette(a: ThemePalette, b: ThemePalette, t: Float): ThemePalette {
    val k = t.coerceIn(0f, 1f)
    return ThemePalette(
        outerBackdrop = lerp(a.outerBackdrop, b.outerBackdrop, k),
        bookCoverFrame = lerp(a.bookCoverFrame, b.bookCoverFrame, k),
        pageSurface = lerp(a.pageSurface, b.pageSurface, k),
        pageSecondary = lerp(a.pageSecondary, b.pageSecondary, k),
        pageEdgeStack = lerp(a.pageEdgeStack, b.pageEdgeStack, k),
        primaryText = lerp(a.primaryText, b.primaryText, k),
        secondaryText = lerp(a.secondaryText, b.secondaryText, k),
        accentGold = lerp(a.accentGold, b.accentGold, k),
        accentHighlight = lerp(a.accentHighlight, b.accentHighlight, k),
        positiveGreen = lerp(a.positiveGreen, b.positiveGreen, k),
        negativeCrimson = lerp(a.negativeCrimson, b.negativeCrimson, k),
        cardSurface = lerp(a.cardSurface, b.cardSurface, k),
        elevatedSurface = lerp(a.elevatedSurface, b.elevatedSurface, k),
        storyCardTop = lerp(a.storyCardTop, b.storyCardTop, k),
        storyCardBottom = lerp(a.storyCardBottom, b.storyCardBottom, k),
        storyText = lerp(a.storyText, b.storyText, k),
        storyAccent = lerp(a.storyAccent, b.storyAccent, k),
        goldButtonStart = lerp(a.goldButtonStart, b.goldButtonStart, k),
        goldButtonEnd = lerp(a.goldButtonEnd, b.goldButtonEnd, k),
        onAccent = lerp(a.onAccent, b.onAccent, k),
        isDarkTheme = if (k < 0.5f) a.isDarkTheme else b.isDarkTheme
    )
}

// ---------------------------------------------------------------------------
// Card frames
// ---------------------------------------------------------------------------

enum class RoomOrnament { NONE, STITCHED, PRESSED_LEAF, BRASS_CORNERS, STAR_DUST, JALI, PINSTRIPE, VELLUM, DECO_CORNERS, CASTLE_ARCH }

fun roomOrnamentFor(theme: AppVisualTheme): RoomOrnament = when (theme) {
    AppVisualTheme.VINTAGE_STUDY -> RoomOrnament.STITCHED
    AppVisualTheme.BOTANICAL -> RoomOrnament.PRESSED_LEAF
    AppVisualTheme.GRAND_LIBRARY -> RoomOrnament.BRASS_CORNERS
    AppVisualTheme.ENCHANTED_ARCHIVE -> RoomOrnament.STAR_DUST
    AppVisualTheme.MONSOON_HAVELI -> RoomOrnament.JALI
    AppVisualTheme.PARIS_BOOKSHOP -> RoomOrnament.PINSTRIPE
    AppVisualTheme.SCRIPTORIUM -> RoomOrnament.VELLUM
    AppVisualTheme.ART_DECO_SALON -> RoomOrnament.DECO_CORNERS
    AppVisualTheme.CASTLE_LIBRARY -> RoomOrnament.CASTLE_ARCH
    AppVisualTheme.MOUNTAIN_CABIN -> RoomOrnament.STITCHED
    AppVisualTheme.SEASIDE_PORCH -> RoomOrnament.PINSTRIPE
    AppVisualTheme.KYOTO_TEA_ROOM -> RoomOrnament.VELLUM
    AppVisualTheme.NIGHT_TRAIN -> RoomOrnament.BRASS_CORNERS
    AppVisualTheme.ANSH_STUDY -> RoomOrnament.BRASS_CORNERS
    AppVisualTheme.CLEAN_MODERN,
    AppVisualTheme.MIDNIGHT,
    AppVisualTheme.AMOLED_STARS -> RoomOrnament.NONE
}

/** A soft, backdrop-tinted shadow just outside a translucent card (never visible through it). */
fun Modifier.roomCardHalo(palette: ThemePalette, corner: Dp = 18.dp): Modifier = this.drawWithCache {
    val d = density
    val r = corner.toPx()
    val tint = lerp(palette.outerBackdrop, Color.Black, 0.55f)
    val stroke = Stroke(width = 2.4f * d)
    onDrawBehind { // kt_check:ignore (CacheDrawScope member)
        for (k in 1..4) {
            val grow = (k * 2.2f + 1.2f) * d
            drawRoundRect(
                color = tint.copy(alpha = 0.085f / k),
                topLeft = Offset(-grow, -grow + 1.2f * d),
                size = Size(size.width + 2f * grow, size.height + 2f * grow),
                cornerRadius = CornerRadius(r + grow, r + grow),
                style = stroke
            )
        }
    }
}

/** The room's card frame, drawn inside the card's padding, behind its content. */
fun Modifier.roomCardFrame(theme: AppVisualTheme, palette: ThemePalette, highlighted: Boolean): Modifier {
    val kind = roomOrnamentFor(theme)
    if (kind == RoomOrnament.NONE) return this
    return this.drawWithCache {
        val d = density
        val a = if (highlighted) 1.3f else 1f
        val frame = CardFrame(kind, size.width, size.height, d)
        onDrawBehind { // kt_check:ignore (CacheDrawScope member)
            drawCardFrame(frame, palette, a)
        }
    }
}

private class CardFrame(val kind: RoomOrnament, val w: Float, val h: Float, val d: Float) {
    val path = Path()
    val hair = Stroke(width = 0.9f * d)
    val thin = Stroke(width = 0.6f * d)
    val stitch = Stroke(width = 1f * d, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.5f * d, 3.5f * d), 0f))
    val dots = FloatArray(66)

    init {
        when (kind) {
            RoomOrnament.CASTLE_ARCH -> {
                path.moveTo(9f * d, 14f * d)
                path.cubicTo(9f * d, 9f * d, w * 0.30f, 5.5f * d, w / 2f, 4.5f * d)
                path.cubicTo(w * 0.70f, 5.5f * d, w - 9f * d, 9f * d, w - 9f * d, 14f * d)
            }
            RoomOrnament.DECO_CORNERS -> {
                val o = 4.5f * d
                val i = 7.5f * d
                val arm = 15f * d
                val arm2 = 9f * d
                // Outer and inner L at every corner.
                cornerL(path, o, o, arm, 1f, 1f)
                cornerL(path, w - o, o, arm, -1f, 1f)
                cornerL(path, o, h - o, arm, 1f, -1f)
                cornerL(path, w - o, h - o, arm, -1f, -1f)
                cornerL(path, i, i, arm2, 1f, 1f)
                cornerL(path, w - i, i, arm2, -1f, 1f)
                cornerL(path, i, h - i, arm2, 1f, -1f)
                cornerL(path, w - i, h - i, arm2, -1f, -1f)
            }
            RoomOrnament.BRASS_CORNERS -> {
                val o = 5f * d
                val arm = 11f * d
                cornerL(path, o, o, arm, 1f, 1f)
                cornerL(path, w - o, o, arm, -1f, 1f)
                cornerL(path, o, h - o, arm, 1f, -1f)
                cornerL(path, w - o, h - o, arm, -1f, -1f)
            }
            RoomOrnament.STAR_DUST -> {
                // 22 faint dots scattered along the inset edge, the same for a card of this size.
                val inset = 5f * d
                val pw = (w - 2f * inset).coerceAtLeast(1f)
                val ph = (h - 2f * inset).coerceAtLeast(1f)
                val perimeter = 2f * (pw + ph)
                for (k in 0 until 22) {
                    val u = ((k + 0.5f) / 22f + 0.013f * (k % 3)) * perimeter
                    var x: Float
                    var y: Float
                    if (u < pw) {
                        x = inset + u; y = inset
                    } else if (u < pw + ph) {
                        x = inset + pw; y = inset + (u - pw)
                    } else if (u < 2f * pw + ph) {
                        x = inset + pw - (u - pw - ph); y = inset + ph
                    } else {
                        x = inset; y = inset + ph - (u - 2f * pw - ph)
                    }
                    val j = ((k * 37) % 11) / 10f - 0.5f
                    x += j * 2.4f * d
                    y -= j * 2.4f * d
                    dots[k * 3] = x
                    dots[k * 3 + 1] = y
                    dots[k * 3 + 2] = 0.2f + 0.25f * (((k * 53) % 7) / 6f)
                }
            }
            else -> Unit
        }
    }
}

private fun cornerL(p: Path, x: Float, y: Float, arm: Float, sx: Float, sy: Float) {
    p.moveTo(x + sx * arm, y)
    p.lineTo(x, y)
    p.lineTo(x, y + sy * arm)
}

private fun DrawScope.drawCardFrame(f: CardFrame, p: ThemePalette, a: Float) {
    val d = f.d
    val w = size.width
    val h = size.height
    val gold = p.accentGold
    when (f.kind) {
        RoomOrnament.STITCHED -> {
            drawRoundRect(
                gold.copy(alpha = (0.34f * a).coerceIn(0f, 1f)),
                topLeft = Offset(5f * d, 5f * d),
                size = Size((w - 10f * d).coerceAtLeast(0f), (h - 10f * d).coerceAtLeast(0f)),
                cornerRadius = CornerRadius(13f * d, 13f * d),
                style = f.stitch
            )
        }
        RoomOrnament.PRESSED_LEAF -> drawSprig(w - 8f * d, 7f * d, -1f, p, d)
        RoomOrnament.BRASS_CORNERS -> {
            drawPath(f.path, gold.copy(alpha = (0.55f * a).coerceIn(0f, 1f)), style = Stroke(width = 1.6f * d))
            val o = 5f * d
            drawCircle(p.accentHighlight.copy(alpha = 0.6f), radius = 1.2f * d, center = Offset(o, o))
            drawCircle(p.accentHighlight.copy(alpha = 0.6f), radius = 1.2f * d, center = Offset(w - o, o))
            drawCircle(p.accentHighlight.copy(alpha = 0.6f), radius = 1.2f * d, center = Offset(o, h - o))
            drawCircle(p.accentHighlight.copy(alpha = 0.6f), radius = 1.2f * d, center = Offset(w - o, h - o))
        }
        RoomOrnament.STAR_DUST -> {
            for (k in 0 until 22) {
                drawCircle(
                    p.accentHighlight.copy(alpha = (f.dots[k * 3 + 2] * a).coerceIn(0f, 1f)),
                    radius = (0.55f + 0.25f * (k % 3)) * d,
                    center = Offset(f.dots[k * 3], f.dots[k * 3 + 1])
                )
            }
            drawSparkle(9f * d, 9f * d, 3f * d, p.accentHighlight.copy(alpha = 0.38f * a))
            drawSparkle(w - 9f * d, h - 9f * d, 2.6f * d, p.accentHighlight.copy(alpha = 0.30f * a))
        }
        RoomOrnament.JALI -> {
            drawJaliFan(5f * d, 5f * d, 1f, 1f, gold.copy(alpha = (0.40f * a).coerceIn(0f, 1f)), d, f.thin)
            drawJaliFan(w - 5f * d, h - 5f * d, -1f, -1f, gold.copy(alpha = (0.40f * a).coerceIn(0f, 1f)), d, f.thin)
        }
        RoomOrnament.PINSTRIPE -> {
            drawRoundRect(
                gold.copy(alpha = (0.40f * a).coerceIn(0f, 1f)),
                topLeft = Offset(4f * d, 4f * d),
                size = Size((w - 8f * d).coerceAtLeast(0f), (h - 8f * d).coerceAtLeast(0f)),
                cornerRadius = CornerRadius(14f * d, 14f * d),
                style = f.hair
            )
            drawRoundRect(
                gold.copy(alpha = (0.20f * a).coerceIn(0f, 1f)),
                topLeft = Offset(6.5f * d, 6.5f * d),
                size = Size((w - 13f * d).coerceAtLeast(0f), (h - 13f * d).coerceAtLeast(0f)),
                cornerRadius = CornerRadius(11.5f * d, 11.5f * d),
                style = f.thin
            )
        }
        RoomOrnament.VELLUM -> {
            drawRect(Brush.verticalGradient(listOf(p.storyCardTop.copy(alpha = 0.07f), Color.Transparent), startY = 0f, endY = h))
            val x = 8f * d
            drawLine(p.storyAccent.copy(alpha = (0.42f * a).coerceIn(0f, 1f)), Offset(x, 14f * d), Offset(x, (h - 14f * d).coerceAtLeast(14f * d)), strokeWidth = 1f * d)
            drawRect(p.storyAccent.copy(alpha = (0.6f * a).coerceIn(0f, 1f)), topLeft = Offset(x - 1.6f * d, 10f * d), size = Size(3.2f * d, 3.2f * d))
        }
        RoomOrnament.DECO_CORNERS -> {
            drawPath(f.path, gold.copy(alpha = (0.6f * a).coerceIn(0f, 1f)), style = f.hair)
        }
        RoomOrnament.CASTLE_ARCH -> {
            drawPath(f.path, gold.copy(alpha = (0.42f * a).coerceIn(0f, 1f)), style = f.hair)
            // Keystone diamond and a short candle-gold rule at the foot.
            val cx = w / 2f
            rotate(degrees = 45f, pivot = Offset(cx, 4.5f * d)) {
                drawRect(gold.copy(alpha = (0.65f * a).coerceIn(0f, 1f)), topLeft = Offset(cx - 1.6f * d, 2.9f * d), size = Size(3.2f * d, 3.2f * d))
            }
            val y = h - 6f * d
            drawLine(gold.copy(alpha = (0.42f * a).coerceIn(0f, 1f)), Offset(w * 0.40f, y), Offset(w * 0.60f, y), strokeWidth = 0.8f * d)
            drawCircle(gold.copy(alpha = 0.55f * a.coerceAtMost(1f)), radius = 1.1f * d, center = Offset(w * 0.40f, y))
            drawCircle(gold.copy(alpha = 0.55f * a.coerceAtMost(1f)), radius = 1.1f * d, center = Offset(w * 0.60f, y))
        }
        RoomOrnament.NONE -> Unit
    }
}

// ---------------------------------------------------------------------------
// Buttons
// ---------------------------------------------------------------------------

private val DEFAULT_BUTTON_SHAPE = RoundedCornerShape(14.dp)
private val DECO_BUTTON_SHAPE = CutCornerShape(7.dp)
private val SCRIPTORIUM_BUTTON_SHAPE = RoundedCornerShape(4.dp)
private val PARIS_BUTTON_SHAPE = RoundedCornerShape(6.dp)
private val CASTLE_BUTTON_SHAPE = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomEnd = 6.dp, bottomStart = 6.dp)
private val HAVELI_BUTTON_SHAPE = RoundedCornerShape(18.dp)
private val VINTAGE_BUTTON_SHAPE = RoundedCornerShape(10.dp)
private val LIBRARY_BUTTON_SHAPE = RoundedCornerShape(8.dp)
private val BOTANICAL_BUTTON_SHAPE = RoundedCornerShape(topStart = 18.dp, topEnd = 6.dp, bottomEnd = 18.dp, bottomStart = 6.dp)

/** Button outline per room (non-room themes keep the 14 dp rounded rectangle). */
fun roomButtonShape(theme: AppVisualTheme, isRoom: Boolean): Shape {
    if (!isRoom) return DEFAULT_BUTTON_SHAPE
    return when (theme) {
        AppVisualTheme.ART_DECO_SALON -> DECO_BUTTON_SHAPE
        AppVisualTheme.SCRIPTORIUM -> SCRIPTORIUM_BUTTON_SHAPE
        AppVisualTheme.PARIS_BOOKSHOP -> PARIS_BUTTON_SHAPE
        AppVisualTheme.CASTLE_LIBRARY -> CASTLE_BUTTON_SHAPE
        AppVisualTheme.MONSOON_HAVELI -> HAVELI_BUTTON_SHAPE
        AppVisualTheme.VINTAGE_STUDY -> VINTAGE_BUTTON_SHAPE
        AppVisualTheme.GRAND_LIBRARY -> LIBRARY_BUTTON_SHAPE
        AppVisualTheme.BOTANICAL -> BOTANICAL_BUTTON_SHAPE
        AppVisualTheme.MOUNTAIN_CABIN -> VINTAGE_BUTTON_SHAPE
        AppVisualTheme.SEASIDE_PORCH -> HAVELI_BUTTON_SHAPE
        AppVisualTheme.KYOTO_TEA_ROOM -> SCRIPTORIUM_BUTTON_SHAPE
        AppVisualTheme.NIGHT_TRAIN -> LIBRARY_BUTTON_SHAPE
        AppVisualTheme.ANSH_STUDY -> VINTAGE_BUTTON_SHAPE
        AppVisualTheme.ENCHANTED_ARCHIVE,
        AppVisualTheme.CLEAN_MODERN,
        AppVisualTheme.MIDNIGHT,
        AppVisualTheme.AMOLED_STARS -> DEFAULT_BUTTON_SHAPE
    }
}

/** A fine inner rule inside a button in some rooms (stitching, engraved line, deco rule, candle-gold rule). */
fun Modifier.roomButtonTrim(theme: AppVisualTheme, isRoom: Boolean, color: Color): Modifier {
    if (!isRoom) return this
    val kind = when (theme) {
        AppVisualTheme.VINTAGE_STUDY -> 1
        AppVisualTheme.GRAND_LIBRARY -> 2
        AppVisualTheme.ART_DECO_SALON -> 3
        AppVisualTheme.CASTLE_LIBRARY -> 4
        AppVisualTheme.MOUNTAIN_CABIN -> 1
        AppVisualTheme.NIGHT_TRAIN, AppVisualTheme.ANSH_STUDY -> 2
        else -> 0
    }
    if (kind == 0) return this
    return this.drawWithCache {
        val d = density
        val inset = 3f * d
        val stroke = if (kind == 1) {
            Stroke(width = 0.9f * d, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.5f * d, 3f * d), 0f))
        } else {
            Stroke(width = 0.7f * d)
        }
        val w = size.width
        val h = size.height
        val deco = Path()
        if (kind == 3) {
            val cut = 5.5f * d
            deco.moveTo(inset + cut, inset)
            deco.lineTo(w - inset - cut, inset)
            deco.lineTo(w - inset, inset + cut)
            deco.lineTo(w - inset, h - inset - cut)
            deco.lineTo(w - inset - cut, h - inset)
            deco.lineTo(inset + cut, h - inset)
            deco.lineTo(inset, h - inset - cut)
            deco.lineTo(inset, inset + cut)
            deco.close()
        }
        val radius = when (kind) {
            1 -> 7f * d
            2 -> 5f * d
            else -> 12f * d
        }
        onDrawBehind { // kt_check:ignore (CacheDrawScope member)
            if (kind == 3) {
                drawPath(deco, color, style = stroke)
            } else {
                drawRoundRect(
                    color,
                    topLeft = Offset(inset, inset),
                    size = Size((w - 2f * inset).coerceAtLeast(0f), (h - 2f * inset).coerceAtLeast(0f)),
                    cornerRadius = CornerRadius(radius, radius),
                    style = stroke
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Section labels
// ---------------------------------------------------------------------------

enum class RoomLabelDecor { NONE, PLAQUE, DOUBLE_RULE, CANDLE_RULE }

fun roomLabelDecorFor(theme: AppVisualTheme, isRoom: Boolean): RoomLabelDecor {
    if (!isRoom) return RoomLabelDecor.NONE
    return when (theme) {
        AppVisualTheme.GRAND_LIBRARY -> RoomLabelDecor.PLAQUE
        AppVisualTheme.ART_DECO_SALON -> RoomLabelDecor.DOUBLE_RULE
        AppVisualTheme.CASTLE_LIBRARY -> RoomLabelDecor.CANDLE_RULE
        AppVisualTheme.NIGHT_TRAIN, AppVisualTheme.ANSH_STUDY -> RoomLabelDecor.PLAQUE
        else -> RoomLabelDecor.NONE
    }
}

/**
 * Draws a label's room decoration around its text, which spans [textLeft]..[textRight] (px, from the text
 * layout). Plaques reach a few dp beyond the text; rules stay inside the label's own width.
 */
fun DrawScope.drawRoomLabelDecor(decor: RoomLabelDecor, palette: ThemePalette, textLeft: Float, textRight: Float) {
    if (textRight <= textLeft) return
    val d = density
    val h = size.height
    when (decor) {
        RoomLabelDecor.PLAQUE -> {
            val left = textLeft - 6f * d
            val width = textRight - textLeft + 12f * d
            drawRoundRect(
                Brush.verticalGradient(listOf(palette.goldButtonStart, palette.goldButtonEnd), startY = -2f * d, endY = h + 2f * d),
                topLeft = Offset(left, -2f * d),
                size = Size(width, h + 4f * d),
                cornerRadius = CornerRadius(3f * d, 3f * d)
            )
            drawRoundRect(
                palette.onAccent.copy(alpha = 0.25f),
                topLeft = Offset(left + 1.5f * d, -0.5f * d),
                size = Size(width - 3f * d, h + 1f * d),
                cornerRadius = CornerRadius(2f * d, 2f * d),
                style = Stroke(width = 0.6f * d)
            )
        }
        RoomLabelDecor.DOUBLE_RULE -> {
            val start = textRight + 8f * d
            val end = minOf(size.width, start + 44f * d)
            if (end - start > 8f * d) {
                drawLine(palette.accentGold.copy(alpha = 0.55f), Offset(start, h / 2f - 1.3f * d), Offset(end, h / 2f - 1.3f * d), strokeWidth = 0.7f * d)
                drawLine(palette.accentGold.copy(alpha = 0.35f), Offset(start, h / 2f + 1.3f * d), Offset(end, h / 2f + 1.3f * d), strokeWidth = 0.7f * d)
            }
        }
        RoomLabelDecor.CANDLE_RULE -> {
            val start = textRight + 8f * d
            val end = minOf(size.width, start + 36f * d)
            if (end - start > 8f * d) {
                val cy = h / 2f
                rotate(degrees = 45f, pivot = Offset(start + 2f * d, cy)) {
                    drawRect(palette.accentGold.copy(alpha = 0.7f), topLeft = Offset(start + 0.6f * d, cy - 1.4f * d), size = Size(2.8f * d, 2.8f * d))
                }
                drawLine(palette.accentGold.copy(alpha = 0.45f), Offset(start + 6f * d, cy), Offset(end, cy), strokeWidth = 0.7f * d)
            }
        }
        RoomLabelDecor.NONE -> Unit
    }
}
