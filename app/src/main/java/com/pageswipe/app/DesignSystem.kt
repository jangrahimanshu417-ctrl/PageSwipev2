package com.pageswipe.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

// ---------------------------------------------------------------------------
// Theme palette
// ---------------------------------------------------------------------------

data class ThemePalette(
    val outerBackdrop: Color,
    val bookCoverFrame: Color,
    val pageSurface: Color,
    val pageSecondary: Color,
    val pageEdgeStack: Color,
    val primaryText: Color,
    val secondaryText: Color,
    val accentGold: Color,
    val accentHighlight: Color,
    val positiveGreen: Color,
    val negativeCrimson: Color,
    val cardSurface: Color,
    val elevatedSurface: Color,
    val storyCardTop: Color,
    val storyCardBottom: Color,
    val storyText: Color,
    val storyAccent: Color,
    val goldButtonStart: Color,
    val goldButtonEnd: Color,
    val onAccent: Color,
    val isDarkTheme: Boolean
)

fun paletteForTheme(theme: AppVisualTheme): ThemePalette = when (theme) {
    AppVisualTheme.CLEAN_MODERN -> ThemePalette(
        outerBackdrop = Color(0xFFE2DFD8),
        bookCoverFrame = Color(0xFF17253B),
        pageSurface = Color(0xFFFAF8F3),
        pageSecondary = Color(0xFFF1EDE4),
        pageEdgeStack = Color(0xFFD8D0BE),
        primaryText = Color(0xFF18181B),
        secondaryText = Color(0xFF52525B),
        accentGold = Color(0xFF8A6116),
        accentHighlight = Color(0xFFE8C468),
        positiveGreen = Color(0xFF166534),
        negativeCrimson = Color(0xFF991B1B),
        cardSurface = Color(0xFFFFFFFF),
        elevatedSurface = Color(0xFFFFFFFF),
        storyCardTop = Color(0xFFF5EDDC),
        storyCardBottom = Color(0xFFE8D9B9),
        storyText = Color(0xFF2A2119),
        storyAccent = Color(0xFF7A5512),
        goldButtonStart = Color(0xFFEBCB82),
        goldButtonEnd = Color(0xFFC9A257),
        onAccent = Color(0xFF1B1510),
        isDarkTheme = false
    )
    AppVisualTheme.VINTAGE_STUDY -> ThemePalette(
        outerBackdrop = Color(0xFF110D09),
        bookCoverFrame = Color(0xFF2A2119),
        pageSurface = Color(0xFF1B1510),
        pageSecondary = Color(0xFF2A2119),
        pageEdgeStack = Color(0xFF30261C),
        primaryText = Color(0xFFEDE3D1),
        secondaryText = Color(0xFFB5A68C),
        accentGold = Color(0xFFC9A86A),
        accentHighlight = Color(0xFFE4C98F),
        positiveGreen = Color(0xFF9CCB8A),
        negativeCrimson = Color(0xFFE59A88),
        cardSurface = Color(0xFF241C15),
        elevatedSurface = Color(0xFF30261C),
        storyCardTop = Color(0xFFE9DCC2),
        storyCardBottom = Color(0xFFD9C7A3),
        storyText = Color(0xFF2A2119),
        storyAccent = Color(0xFF7D5E2A),
        goldButtonStart = Color(0xFFE4C98F),
        goldButtonEnd = Color(0xFFB8935A),
        onAccent = Color(0xFF1B1510),
        isDarkTheme = true
    )
    AppVisualTheme.BOTANICAL -> ThemePalette(
        outerBackdrop = Color(0xFFD5E0CC),
        bookCoverFrame = Color(0xFF2F4A34),
        pageSurface = Color(0xFFF4F7EF),
        pageSecondary = Color(0xFFE4ECDA),
        pageEdgeStack = Color(0xFFC6D4BA),
        primaryText = Color(0xFF1D2B1F),
        secondaryText = Color(0xFF4A5C4E),
        accentGold = Color(0xFF4C6B26),
        accentHighlight = Color(0xFFA8C77A),
        positiveGreen = Color(0xFF166534),
        negativeCrimson = Color(0xFF991B1B),
        cardSurface = Color(0xFFFBFCF8),
        elevatedSurface = Color(0xFFFFFFFF),
        storyCardTop = Color(0xFFEFF3E3),
        storyCardBottom = Color(0xFFDCE6C8),
        storyText = Color(0xFF1D2B1F),
        storyAccent = Color(0xFF46631F),
        goldButtonStart = Color(0xFFC3DB98),
        goldButtonEnd = Color(0xFF93B562),
        onAccent = Color(0xFF14210F),
        isDarkTheme = false
    )
    AppVisualTheme.MIDNIGHT -> ThemePalette(
        outerBackdrop = Color(0xFF060A13),
        bookCoverFrame = Color(0xFF16233B),
        pageSurface = Color(0xFF0E1829),
        pageSecondary = Color(0xFF16233B),
        pageEdgeStack = Color(0xFF1B2A44),
        primaryText = Color(0xFFE6ECF7),
        secondaryText = Color(0xFFA9B8D3),
        accentGold = Color(0xFFE2B869),
        accentHighlight = Color(0xFFF4D58A),
        positiveGreen = Color(0xFF4ADE80),
        negativeCrimson = Color(0xFFF87171),
        cardSurface = Color(0xFF14213A),
        elevatedSurface = Color(0xFF1B2A44),
        storyCardTop = Color(0xFFF1E6CC),
        storyCardBottom = Color(0xFFE0CDA2),
        storyText = Color(0xFF16233B),
        storyAccent = Color(0xFF7E5A1C),
        goldButtonStart = Color(0xFFF4D58A),
        goldButtonEnd = Color(0xFFC99A45),
        onAccent = Color(0xFF0E1829),
        isDarkTheme = true
    )
    AppVisualTheme.AMOLED_STARS -> ThemePalette(
        outerBackdrop = Color.Black,
        bookCoverFrame = Color(0xFF0A0A0A),
        pageSurface = Color(0xD9050608),
        pageSecondary = Color(0xFF121418),
        pageEdgeStack = Color(0xFF1A1A1A),
        primaryText = Color(0xFFF5F5F5),
        secondaryText = Color(0xFFB4B8C0),
        accentGold = Color(0xFFAFCBFF),
        accentHighlight = Color(0xFFD6E4FF),
        positiveGreen = Color(0xFF4ADE80),
        negativeCrimson = Color(0xFFF87171),
        cardSurface = Color(0xE60C0E13),
        elevatedSurface = Color(0xFF14171D),
        storyCardTop = Color(0xFFE6EEFF),
        storyCardBottom = Color(0xFFC8D7F2),
        storyText = Color(0xFF0A0F1C),
        storyAccent = Color(0xFF2D4C86),
        goldButtonStart = Color(0xFFD6E4FF),
        goldButtonEnd = Color(0xFF9DBBF2),
        onAccent = Color(0xFF05070C),
        isDarkTheme = true
    )
}

/** Material colour scheme derived from the palette so dialogs, menus, sliders, switches and text fields match. */
fun colorSchemeFor(p: ThemePalette): ColorScheme {
    val base = if (p.isDarkTheme) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = p.accentGold,
        onPrimary = p.onAccent,
        primaryContainer = p.elevatedSurface,
        onPrimaryContainer = p.primaryText,
        secondary = p.accentHighlight,
        onSecondary = p.onAccent,
        secondaryContainer = p.elevatedSurface,
        onSecondaryContainer = p.primaryText,
        background = p.elevatedSurface,
        onBackground = p.primaryText,
        surface = p.elevatedSurface,
        onSurface = p.primaryText,
        surfaceVariant = p.elevatedSurface,
        onSurfaceVariant = p.secondaryText,
        surfaceContainerLowest = p.elevatedSurface,
        surfaceContainerLow = p.elevatedSurface,
        surfaceContainer = p.elevatedSurface,
        surfaceContainerHigh = p.elevatedSurface,
        surfaceContainerHighest = p.elevatedSurface,
        outline = p.accentGold.copy(alpha = 0.55f),
        outlineVariant = p.accentGold.copy(alpha = 0.25f),
        error = p.negativeCrimson
    )
}

fun ThemePalette.hairline(alpha: Float = 0.3f): Color = accentGold.copy(alpha = alpha)

// ---------------------------------------------------------------------------
// Typography helpers & basic building blocks
// ---------------------------------------------------------------------------

@Composable
fun SectionLabel(
    text: String,
    palette: ThemePalette,
    modifier: Modifier = Modifier,
    color: Color = palette.accentGold
) {
    Text(
        text.uppercase(),
        modifier = modifier,
        fontSize = 10.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 2.sp,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
fun SerifHeading(
    text: String,
    palette: ThemePalette,
    modifier: Modifier = Modifier,
    fontSize: Int = 24,
    color: Color = palette.primaryText,
    maxLines: Int = 3
) {
    Text(
        text,
        modifier = modifier,
        fontFamily = FontFamily.Serif,
        fontSize = fontSize.sp,
        lineHeight = (fontSize * 1.2f).sp,
        color = color,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
fun DossierCard(
    palette: ThemePalette,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    contentPadding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(palette.cardSurface)
            .border(
                if (highlighted) 1.5.dp else 1.dp,
                palette.hairline(if (highlighted) 0.75f else 0.32f),
                shape
            )
            .padding(contentPadding),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content
    )
}

@Composable
fun GoldButton(
    text: String,
    onClick: () -> Unit,
    palette: ThemePalette,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    height: Dp = 48.dp,
    fontSize: Int = 13,
    maxLines: Int = 1
) {
    val shape = RoundedCornerShape(14.dp)
    val brush = remember(palette) {
        Brush.linearGradient(listOf(palette.goldButtonStart, palette.goldButtonEnd))
    }
    Box(
        modifier = modifier
            .height(height)
            .clip(shape)
            .background(brush)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = palette.onAccent, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text,
                color = palette.onAccent,
                fontWeight = FontWeight.SemiBold,
                fontSize = fontSize.sp,
                lineHeight = (fontSize + 3).sp,
                maxLines = maxLines,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
fun OutlineButton(
    text: String,
    onClick: () -> Unit,
    palette: ThemePalette,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    height: Dp = 48.dp,
    fontSize: Int = 13,
    contentColor: Color = palette.primaryText,
    borderColor: Color = palette.hairline(0.45f),
    maxLines: Int = 1
) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .height(height)
            .clip(shape)
            .background(palette.cardSurface)
            .border(1.dp, borderColor, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text,
                color = contentColor,
                fontWeight = FontWeight.Medium,
                fontSize = fontSize.sp,
                lineHeight = (fontSize + 3).sp,
                maxLines = maxLines,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

/** Square gold icon button (e.g. search). */
@Composable
fun GoldIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    palette: ThemePalette,
    modifier: Modifier = Modifier,
    size: Dp = 54.dp
) {
    val shape = RoundedCornerShape(14.dp)
    val brush = remember(palette) {
        Brush.linearGradient(listOf(palette.goldButtonStart, palette.goldButtonEnd))
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(brush)
            .clickable(role = Role.Button, onClickLabel = contentDescription, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = contentDescription, tint = palette.onAccent, modifier = Modifier.size(22.dp))
    }
}

/** Thin-bordered pill. Pass [onClick] to make it a selectable filter chip. */
@Composable
fun PillChip(
    label: String,
    palette: ThemePalette,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    fontSize: Int = 11
) {
    val shape = RoundedCornerShape(50)
    val bg = if (selected) palette.accentGold.copy(alpha = if (palette.isDarkTheme) 0.20f else 0.14f) else Color.Transparent
    val outline = if (selected) palette.accentGold else palette.hairline(0.38f)
    val textColor = if (selected) palette.accentGold else palette.primaryText.copy(alpha = 0.88f)
    val base = modifier
        .clip(shape)
        .background(bg)
        .border(1.dp, outline, shape)
    val clickableMod = if (onClick != null) base.clickable(role = Role.Button, onClick = onClick) else base
    Box(modifier = clickableMod.padding(horizontal = 11.dp, vertical = 6.dp)) {
        Text(
            label,
            fontSize = fontSize.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Small pill used on the cream story card. */
@Composable
fun StoryTag(text: String, palette: ThemePalette) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier = Modifier
            .clip(shape)
            .border(1.dp, palette.storyAccent.copy(alpha = 0.45f), shape)
            .padding(horizontal = 9.dp, vertical = 4.dp)
    ) {
        Text(text, fontSize = 10.sp, color = palette.storyText.copy(alpha = 0.85f), maxLines = 1)
    }
}

/** Simple wrapping row (flow layout) built on the stable Layout API. */
@Composable
fun WrapRow(
    modifier: Modifier = Modifier,
    horizontalSpacing: Dp = 6.dp,
    verticalSpacing: Dp = 6.dp,
    content: @Composable () -> Unit
) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val hGap = horizontalSpacing.roundToPx()
        val vGap = verticalSpacing.roundToPx()
        val childConstraints = constraints.copy(minWidth = 0, minHeight = 0)
        val placeables = measurables.map { it.measure(childConstraints) }
        val maxW = constraints.maxWidth
        val xs = IntArray(placeables.size)
        val ys = IntArray(placeables.size)
        var x = 0
        var y = 0
        var rowH = 0
        var widest = 0
        placeables.forEachIndexed { i, p ->
            if (x > 0 && x + p.width > maxW) {
                x = 0
                y += rowH + vGap
                rowH = 0
            }
            xs[i] = x
            ys[i] = y
            x += p.width + hGap
            if (p.height > rowH) rowH = p.height
            val right = x - hGap
            if (right > widest) widest = right
        }
        val totalH = if (placeables.isEmpty()) 0 else y + rowH
        val w = widest.coerceIn(constraints.minWidth, constraints.maxWidth)
        val h = totalH.coerceIn(constraints.minHeight, constraints.maxHeight)
        layout(w, h) {
            placeables.forEachIndexed { i, p -> p.placeRelative(xs[i], ys[i]) }
        }
    }
}

/** Thin labelled trait bar (e.g. Pacing / Immersion). */
@Composable
fun TraitBar(
    label: String,
    value: Int,
    descriptor: String,
    palette: ThemePalette,
    modifier: Modifier = Modifier
) {
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 11.sp, color = palette.primaryText, modifier = Modifier.width(72.dp), maxLines = 1)
        GoldBar(fraction = value / 100f, palette = palette, modifier = Modifier.weight(1f))
        Text(
            descriptor,
            fontSize = 11.sp,
            color = palette.accentGold,
            modifier = Modifier.width(70.dp),
            textAlign = TextAlign.End,
            maxLines = 1
        )
    }
}

@Composable
fun GoldBar(fraction: Float, palette: ThemePalette, modifier: Modifier = Modifier, thickness: Dp = 5.dp) {
    val f = fraction.coerceIn(0f, 1f)
    Box(
        modifier = modifier
            .height(thickness)
            .clip(CircleShape)
            .background(palette.hairline(0.16f))
    ) {
        if (f > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(f)
                    .clip(CircleShape)
                    .background(palette.accentGold)
            )
        }
    }
}

/** Thin gold scroll indicator. Reads scroll state only during draw, so scrolling does not recompose. */
@Composable
fun ScrollRail(state: ScrollState, palette: ThemePalette, modifier: Modifier = Modifier) {
    val track = palette.hairline(0.10f)
    val thumb = palette.accentGold.copy(alpha = 0.65f)
    Canvas(modifier = modifier.width(3.dp).fillMaxHeight()) {
        val max = state.maxValue
        if (max <= 0 || max == Int.MAX_VALUE) return@Canvas
        val h = size.height
        val radius = CornerRadius(size.width / 2f, size.width / 2f)
        drawRoundRect(color = track, cornerRadius = radius)
        val visible = (h / (h + max.toFloat())).coerceIn(0.08f, 1f)
        val thumbH = h * visible
        val top = (h - thumbH) * (state.value.toFloat() / max.toFloat())
        drawRoundRect(
            color = thumb,
            topLeft = Offset(0f, top),
            size = Size(size.width, thumbH),
            cornerRadius = radius
        )
    }
}

@Composable
fun ThemeDot(theme: AppVisualTheme, modifier: Modifier = Modifier) {
    val p = remember(theme) { paletteForTheme(theme) }
    Box(
        modifier = modifier
            .size(18.dp)
            .clip(CircleShape)
            .background(p.outerBackdrop)
            .border(1.dp, p.accentGold, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(p.accentGold)
        )
    }
}

/** Concentric ring mark used in the footer ("The quiet reading room"). */
@Composable
fun RingMark(palette: ThemePalette, active: Boolean, modifier: Modifier = Modifier) {
    val c = palette.accentGold
    Canvas(modifier = modifier.size(30.dp)) {
        val r = size.minDimension / 2f
        drawCircle(color = c.copy(alpha = if (active) 0.9f else 0.5f), radius = r * 0.95f, style = Stroke(width = 1.dp.toPx()))
        drawCircle(color = c.copy(alpha = if (active) 0.6f else 0.3f), radius = r * 0.70f, style = Stroke(width = 1.dp.toPx()))
        drawCircle(color = c.copy(alpha = if (active) 0.95f else 0.55f), radius = r * 0.42f, style = Stroke(width = 2.dp.toPx()))
        drawCircle(color = c.copy(alpha = if (active) 0.9f else 0.4f), radius = r * 0.12f)
    }
}

// ---------------------------------------------------------------------------
// Covers
// ---------------------------------------------------------------------------

/** Glowing concentric halo that the hero book sits on. */
@Composable
fun HaloRings(palette: ThemePalette, modifier: Modifier = Modifier) {
    val glow = palette.accentGold
    Canvas(modifier = modifier) {
        val r = size.minDimension / 2f
        val c = center
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(glow.copy(alpha = 0.20f), glow.copy(alpha = 0.07f), Color.Transparent),
                center = c,
                radius = r
            ),
            radius = r,
            center = c
        )
        drawCircle(color = glow.copy(alpha = 0.07f), radius = r * 0.80f, center = c, style = Stroke(width = r * 0.17f))
        drawCircle(color = glow.copy(alpha = 0.30f), radius = r * 0.93f, center = c, style = Stroke(width = 1.dp.toPx()))
        drawCircle(color = glow.copy(alpha = 0.20f), radius = r * 0.67f, center = c, style = Stroke(width = 1.dp.toPx()))
        drawCircle(color = glow.copy(alpha = 0.10f), radius = r * 0.50f, center = c, style = Stroke(width = 1.dp.toPx()))
    }
}

/** Cream page block with fine stripes, drawn on the open side of a book. */
@Composable
fun PageEdgeStrip(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        drawRoundRect(
            brush = Brush.horizontalGradient(listOf(Color(0xFFCDBE9E), Color(0xFFF4ECDC), Color(0xFFD9CBAE))),
            cornerRadius = CornerRadius(w * 0.35f, w * 0.35f)
        )
        val step = 1.6.dp.toPx()
        val line = Color(0x40806A45)
        var x = step
        while (x < w - 0.5f) {
            drawLine(color = line, start = Offset(x, 1f), end = Offset(x, h - 1f), strokeWidth = 0.5.dp.toPx())
            x += step
        }
    }
}

fun coverLabelFor(style: BookThemeStyle): String = when (style) {
    BookThemeStyle.LEADERSHIP_MIND,
    BookThemeStyle.SELF_HELP,
    BookThemeStyle.PSYCHOLOGY,
    BookThemeStyle.MENTALISM -> style.label.uppercase()
    else -> "A NOVEL"
}

/** Designed clothbound cover used when no cover photo is available or it fails to load. */
@Composable
fun DesignedClothCover(book: BookVolume, modifier: Modifier = Modifier) {
    val foil = book.foilColor
    val bg = remember(book.bindingColor) {
        Brush.verticalGradient(
            listOf(
                lerp(book.bindingColor, Color.White, 0.07f),
                book.bindingColor,
                lerp(book.bindingColor, Color.Black, 0.28f)
            )
        )
    }
    val label = remember(book.style) { coverLabelFor(book.style) }
    BoxWithConstraints(modifier = modifier.background(bg)) {
        val w = maxWidth.value
        val roomy = w >= 80f
        Canvas(modifier = Modifier.fillMaxSize()) {
            val i1 = size.width * 0.06f
            val i2 = size.width * 0.095f
            drawRect(
                color = foil.copy(alpha = 0.85f),
                topLeft = Offset(i1, i1),
                size = Size(size.width - 2 * i1, size.height - 2 * i1),
                style = Stroke(width = 1.dp.toPx())
            )
            drawRect(
                color = foil.copy(alpha = 0.55f),
                topLeft = Offset(i2, i2),
                size = Size(size.width - 2 * i2, size.height - 2 * i2),
                style = Stroke(width = 0.6.dp.toPx())
            )
        }
        val innerPad = (w * 0.14f).dp
        val titleSize = (w * 0.115f).coerceIn(6f, 30f)
        val smallSize = (w * 0.048f).coerceIn(5f, 11f)
        Column(
            modifier = Modifier.fillMaxSize().padding(innerPad),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = if (roomy) Arrangement.SpaceBetween else Arrangement.Center
        ) {
            if (roomy) {
                Text(
                    label,
                    fontSize = smallSize.sp,
                    letterSpacing = (smallSize * 0.3f).sp,
                    color = foil.copy(alpha = 0.9f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    book.title,
                    fontFamily = FontFamily.Serif,
                    fontSize = titleSize.sp,
                    lineHeight = (titleSize * 1.18f).sp,
                    color = foil,
                    textAlign = TextAlign.Center,
                    maxLines = if (roomy) 4 else 3,
                    overflow = TextOverflow.Ellipsis
                )
                if (roomy) {
                    Spacer(Modifier.height((w * 0.05f).dp))
                    CoverOrnament(foil = foil, modifier = Modifier.width((w * 0.5f).dp).height((w * 0.06f).coerceAtLeast(6f).dp))
                }
            }
            if (roomy) {
                Text(
                    book.author.uppercase(),
                    fontSize = smallSize.sp,
                    letterSpacing = (smallSize * 0.2f).sp,
                    color = foil.copy(alpha = 0.9f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun CoverOrnament(foil: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val cy = size.height / 2f
        val cx = size.width / 2f
        val d = size.height * 0.45f
        val stroke = 0.8.dp.toPx()
        drawLine(foil.copy(alpha = 0.8f), Offset(0f, cy), Offset(cx - d * 1.8f, cy), strokeWidth = stroke)
        drawLine(foil.copy(alpha = 0.8f), Offset(cx + d * 1.8f, cy), Offset(size.width, cy), strokeWidth = stroke)
        val diamond = Path().apply {
            moveTo(cx, cy - d)
            lineTo(cx + d, cy)
            lineTo(cx, cy + d)
            lineTo(cx - d, cy)
            close()
        }
        drawPath(diamond, color = foil.copy(alpha = 0.9f))
    }
}

/** Cover face: real cover photo via coil, designed clothbound cover as placeholder / fallback. */
@Composable
fun CoverFace(book: BookVolume, modifier: Modifier = Modifier) {
    val coverUrl = remember(book.id, book.customCoverUrl, book.isbn) { book.resolvedCoverUrl() }
    Box(modifier = modifier.background(book.bindingColor)) {
        if (coverUrl != null) {
            SubcomposeAsyncImage(
                model = coverUrl,
                contentDescription = book.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                loading = { DesignedClothCover(book, Modifier.fillMaxSize()) },
                error = { DesignedClothCover(book, Modifier.fillMaxSize()) }
            )
        } else {
            DesignedClothCover(book, Modifier.fillMaxSize())
        }
        // Spine crease and soft sheen
        Box(
            modifier = Modifier.fillMaxSize().background(SpineSheenBrush)
        )
    }
}

private val SpineSheenBrush = Brush.horizontalGradient(
    0.0f to Color.Black.copy(alpha = 0.40f),
    0.05f to Color.White.copy(alpha = 0.16f),
    0.10f to Color.Black.copy(alpha = 0.18f),
    0.45f to Color.White.copy(alpha = 0.06f),
    1.0f to Color.Black.copy(alpha = 0.18f)
)

/** Large hero book: slight perspective tilt, page-edge strip on the right and a soft shadow. */
@Composable
fun HeroBook3D(book: BookVolume, modifier: Modifier = Modifier) {
    val faceShape = RoundedCornerShape(topStart = 3.dp, bottomStart = 3.dp, topEnd = 5.dp, bottomEnd = 5.dp)
    Box(
        modifier = modifier.graphicsLayer {
            rotationY = -13f
            rotationZ = 2.5f
            cameraDistance = 14f * density
        }
    ) {
        Row(modifier = Modifier.fillMaxSize()) {
            CoverFace(
                book = book,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .shadow(18.dp, faceShape)
                    .clip(faceShape)
                    .border(1.dp, book.foilColor.copy(alpha = 0.35f), faceShape)
            )
            PageEdgeStrip(
                modifier = Modifier
                    .width(9.dp)
                    .fillMaxHeight()
                    .padding(vertical = 5.dp)
            )
        }
    }
}

/** Small list thumbnail of a book (used in shelves and search results). */
@Composable
fun Book3DCover(
    book: BookVolume,
    modifier: Modifier = Modifier,
    @Suppress("UNUSED_PARAMETER") sheenProgress: Float = 0.25f
) {
    val faceShape = RoundedCornerShape(topStart = 2.dp, bottomStart = 2.dp, topEnd = 4.dp, bottomEnd = 4.dp)
    Row(modifier = modifier) {
        CoverFace(
            book = book,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .shadow(6.dp, faceShape)
                .clip(faceShape)
        )
        PageEdgeStrip(
            modifier = Modifier
                .width(4.dp)
                .fillMaxHeight()
                .padding(vertical = 3.dp)
        )
    }
}

/** Five-trait pentagon for a single book (openness, cognition, immersion, empathy, momentum). */
@Composable
fun TraitPentagon(values: List<Int>, palette: ThemePalette, modifier: Modifier = Modifier) {
    val gold = palette.accentGold
    Canvas(modifier = modifier) {
        val c = center
        val r = size.minDimension * 0.46f
        fun pt(i: Int, f: Float): Offset {
            val a = Math.toRadians(i * 72.0 - 90.0)
            return Offset(c.x + (r * f * cos(a)).toFloat(), c.y + (r * f * sin(a)).toFloat())
        }
        val gridStroke = Stroke(width = 1.dp.toPx())
        for (level in listOf(0.5f, 1f)) {
            val grid = Path()
            for (i in 0 until 5) {
                val o = pt(i, level)
                if (i == 0) grid.moveTo(o.x, o.y) else grid.lineTo(o.x, o.y)
            }
            grid.close()
            drawPath(grid, color = gold.copy(alpha = 0.35f), style = gridStroke)
        }
        for (i in 0 until 5) {
            drawLine(color = gold.copy(alpha = 0.18f), start = c, end = pt(i, 1f), strokeWidth = 1.dp.toPx())
        }
        val shape = Path()
        for (i in 0 until 5) {
            val v = (values.getOrNull(i) ?: 50).coerceIn(0, 100) / 100f
            val o = pt(i, v)
            if (i == 0) shape.moveTo(o.x, o.y) else shape.lineTo(o.x, o.y)
        }
        shape.close()
        drawPath(shape, color = gold.copy(alpha = 0.30f))
        drawPath(shape, color = gold, style = Stroke(width = 1.5.dp.toPx()))
    }
}

// ---------------------------------------------------------------------------
// Read-only presentation helpers (no data/ranking changes)
// ---------------------------------------------------------------------------

data class StorySections(val premise: String, val pacing: String, val bestFit: String)

fun storySections(synopsis: String): StorySections {
    val marker = "Premise (Spoiler-Free):"
    if (!synopsis.contains(marker)) return StorySections(synopsis.trim(), "", "")
    val premise = synopsis.substringAfter(marker).substringBefore("Pacing & Vibe:").trim()
    val pacing = if (synopsis.contains("Pacing & Vibe:")) {
        synopsis.substringAfter("Pacing & Vibe:").substringBefore("Best Fit:").trim()
    } else {
        ""
    }
    val fit = if (synopsis.contains("Best Fit:")) synopsis.substringAfter("Best Fit:").trim() else ""
    return StorySections(premise.ifBlank { synopsis.trim() }, pacing, fit)
}

fun moodTagsFor(book: BookVolume): List<String> {
    val tags = mutableListOf<String>()
    tags.add(book.style.label)
    tags.add(book.pacingCategory().label)
    MoodContextFilter.entries.forEach { m ->
        if (m != MoodContextFilter.ALL && book.matchesMood(m)) tags.add(m.label)
    }
    if (book.transportationTrait >= 85) tags.add("Immersive")
    if (book.socialEmpathyTrait >= 85) tags.add("Character-rich")
    if (book.cognitionTrait >= 85) tags.add("Big ideas")
    return tags.distinct()
}

fun fitHeadlineFor(book: BookVolume): String = when (book.pacingCategory()) {
    PacingFilter.SLOW_BURN -> if (book.transportationTrait >= 80) "Wonder, not a race." else "A slow, steady unfolding."
    PacingFilter.BREAKNECK -> "Built for one more chapter."
    else -> if (book.cognitionTrait >= 80) "Momentum with ideas." else "A steady, easy pull."
}

fun stripMatchPrefix(reason: String?): String =
    (reason ?: "").replace(Regex("""^\s*\d+%\s*Match\s*[—\-:]\s*"""), "").trim()

fun pitchLineFor(book: BookVolume): String {
    if (book.whyMatch.isNotBlank()) return book.whyMatch.trim()
    val premise = storySections(book.synopsis).premise
    val firstSentence = premise.split(Regex("(?<=[.!?])\\s+")).firstOrNull().orEmpty().trim()
    return firstSentence.ifBlank { premise.take(140) }
}

data class ReaderRatingInfo(
    val score: Double?,
    val sourceLabel: String,
    val descriptor: String,
    val secondaryLine: String?,
    val highlights: List<String>
)

private val STAR_SCORE_REGEX = Regex("""(\d(?:[.,]\d+)?)\s*★""")
private val LIVE_SCORE_REGEX = Regex("""Rated (\d(?:[.,]\d+)?)/5 (across Google Books readers|on Open Library)""")
private val RATING_COUNT_REGEX = Regex("""\((\d+) ratings\)""")

private fun parseScore(raw: String): Double? = raw.replace(',', '.').toDoubleOrNull()

fun formatScore(score: Double): String = String.format(Locale.US, "%.1f", score)

fun starString(score: Double): String {
    val full = score.roundToInt().coerceIn(0, 5)
    return "★".repeat(full) + "☆".repeat(5 - full)
}

/**
 * Reads the rating the app already holds: the book's ratingSummary (catalogue / Google Books /
 * Open Library) and the live "Rated x/5 …" note added by PublicBookSearchService.
 */
fun readerRatingInfo(book: BookVolume): ReaderRatingInfo {
    val summary = book.ratingSummary.trim()
    val summaryScore = STAR_SCORE_REGEX.find(summary)?.groupValues?.getOrNull(1)?.let { parseScore(it) }
    val notes = book.effectiveReviewHighlights()

    var liveScore: Double? = null
    var liveSource = ""
    for (note in notes) {
        val m = LIVE_SCORE_REGEX.find(note)
        if (m != null) {
            liveScore = parseScore(m.groupValues[1])
            liveSource = if (m.groupValues[2].contains("Google")) "Google Books readers" else "Open Library readers"
            break
        }
    }

    val summarySource = when {
        summary.startsWith("Google Books", ignoreCase = true) -> "Google Books readers"
        summary.startsWith("Open Library", ignoreCase = true) -> "Open Library readers"
        else -> ""
    }
    val count = RATING_COUNT_REGEX.find(summary)?.groupValues?.getOrNull(1)
    val countSuffix = if (count != null) " • $count ratings" else ""

    val score = summaryScore ?: liveScore
    val source = when {
        summaryScore != null && summarySource.isNotEmpty() -> summarySource + countSuffix
        summaryScore != null -> "Average reader rating"
        liveScore != null -> liveSource
        else -> "No numeric rating yet"
    }
    val descriptor = if (summaryScore != null) {
        val after = summary.substringAfter("•", "").trim()
        after
    } else {
        summary
    }
    val secondary = if (summaryScore != null && liveScore != null && abs(summaryScore - liveScore) >= 0.05) {
        "Also rated ${formatScore(liveScore)}/5 by $liveSource"
    } else {
        null
    }
    val filtered = notes.filter { LIVE_SCORE_REGEX.find(it) == null }
    return ReaderRatingInfo(
        score = score,
        sourceLabel = source,
        descriptor = descriptor,
        secondaryLine = secondary,
        highlights = filtered.ifEmpty { notes }
    )
}

/** Small static surface for the floating status banner. */
@Composable
fun BannerSurface(palette: ThemePalette, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(
        color = palette.elevatedSurface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, palette.hairline(0.5f)),
        modifier = modifier,
        content = content
    )
}
