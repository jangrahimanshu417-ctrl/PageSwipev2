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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clipToBounds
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
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

/**
 * The palette of a theme. Painted rooms ([isRoomTheme]) also have a [night] look: the same room under
 * lamplight (deeper surfaces, warmer accents). Other themes ignore [night].
 */
fun paletteForTheme(theme: AppVisualTheme, night: Boolean = false): ThemePalette =
    if (night && theme.isRoomTheme) nightPaletteFor(theme) else dayPaletteFor(theme)

private fun dayPaletteFor(theme: AppVisualTheme): ThemePalette = when (theme) {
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
    AppVisualTheme.GRAND_LIBRARY -> ThemePalette(
        outerBackdrop = Color(0xFF1A0F0A),
        bookCoverFrame = Color(0xFF3A1F14),
        pageSurface = Color(0xFF24150E),
        pageSecondary = Color(0xFF331D13),
        pageEdgeStack = Color(0xFF3D2418),
        primaryText = Color(0xFFF1E4CF),
        secondaryText = Color(0xFFC4AC8C),
        accentGold = Color(0xFFD4AF62),
        accentHighlight = Color(0xFFEBCF8A),
        positiveGreen = Color(0xFF8FCB9B),
        negativeCrimson = Color(0xFFE89A8A),
        cardSurface = Color(0xFF2C1A11),
        elevatedSurface = Color(0xFF3A2317),
        storyCardTop = Color(0xFFEFE2C6),
        storyCardBottom = Color(0xFFDCC59A),
        storyText = Color(0xFF2A1A10),
        storyAccent = Color(0xFF1F5B3A),
        goldButtonStart = Color(0xFFEBCF8A),
        goldButtonEnd = Color(0xFFB98E45),
        onAccent = Color(0xFF1A0F0A),
        isDarkTheme = true
    )
    AppVisualTheme.ENCHANTED_ARCHIVE -> ThemePalette(
        outerBackdrop = Color(0xFF140F24),
        bookCoverFrame = Color(0xFF231A3D),
        pageSurface = Color(0xFF1B1530),
        pageSecondary = Color(0xFF261E42),
        pageEdgeStack = Color(0xFF2E2550),
        primaryText = Color(0xFFEEE8FA),
        secondaryText = Color(0xFFB9AFD6),
        accentGold = Color(0xFFE6C36F),
        accentHighlight = Color(0xFFF6DC97),
        positiveGreen = Color(0xFF86E0B0),
        negativeCrimson = Color(0xFFF29AA6),
        cardSurface = Color(0xFF211A3A),
        elevatedSurface = Color(0xFF2B2249),
        storyCardTop = Color(0xFFF3EAD3),
        storyCardBottom = Color(0xFFE1D0A8),
        storyText = Color(0xFF1E1734),
        storyAccent = Color(0xFF6B4B9A),
        goldButtonStart = Color(0xFFF6DC97),
        goldButtonEnd = Color(0xFFC99B48),
        onAccent = Color(0xFF140F24),
        isDarkTheme = true
    )
    AppVisualTheme.MONSOON_HAVELI -> ThemePalette(
        outerBackdrop = Color(0xFFE8D3BC),
        bookCoverFrame = Color(0xFF2E3A6B),
        pageSurface = Color(0xFFF7EBDD),
        pageSecondary = Color(0xFFEFDCC6),
        pageEdgeStack = Color(0xFFDCC2A2),
        primaryText = Color(0xFF231C3A),
        secondaryText = Color(0xFF5B4A5E),
        accentGold = Color(0xFFA4501F),
        accentHighlight = Color(0xFFE0A458),
        positiveGreen = Color(0xFF2F6B3A),
        negativeCrimson = Color(0xFF9E2A2A),
        cardSurface = Color(0xFFFFF7EC),
        elevatedSurface = Color(0xFFFFFAF2),
        storyCardTop = Color(0xFFF6E7D2),
        storyCardBottom = Color(0xFFE9D0AE),
        storyText = Color(0xFF2A1E2E),
        storyAccent = Color(0xFF2E3A6B),
        goldButtonStart = Color(0xFFEDB972),
        goldButtonEnd = Color(0xFFC8813E),
        onAccent = Color(0xFF22150C),
        isDarkTheme = false
    )
    AppVisualTheme.PARIS_BOOKSHOP -> ThemePalette(
        outerBackdrop = Color(0xFFDCD6C4),
        bookCoverFrame = Color(0xFF1E4D3A),
        pageSurface = Color(0xFFF8F3E6),
        pageSecondary = Color(0xFFEDE5D2),
        pageEdgeStack = Color(0xFFD8CCB0),
        primaryText = Color(0xFF1C2620),
        secondaryText = Color(0xFF4E5A52),
        accentGold = Color(0xFF1F5C43),
        accentHighlight = Color(0xFFD9B866),
        positiveGreen = Color(0xFF166534),
        negativeCrimson = Color(0xFF9B2226),
        cardSurface = Color(0xFFFFFCF4),
        elevatedSurface = Color(0xFFFFFFFF),
        storyCardTop = Color(0xFFF6EEDA),
        storyCardBottom = Color(0xFFE6D8B6),
        storyText = Color(0xFF1F2A24),
        storyAccent = Color(0xFF1F5C43),
        goldButtonStart = Color(0xFFE6CB7E),
        goldButtonEnd = Color(0xFFBE9A4C),
        onAccent = Color(0xFF15201A),
        isDarkTheme = false
    )
    AppVisualTheme.SCRIPTORIUM -> ThemePalette(
        outerBackdrop = Color(0xFFE3D5B5),
        bookCoverFrame = Color(0xFF5A2E1A),
        pageSurface = Color(0xFFF6ECD6),
        pageSecondary = Color(0xFFEDDDBC),
        pageEdgeStack = Color(0xFFD9C49A),
        primaryText = Color(0xFF2B1E12),
        secondaryText = Color(0xFF5E4B36),
        accentGold = Color(0xFF9E2B1F),
        accentHighlight = Color(0xFFD9A84E),
        positiveGreen = Color(0xFF3F6B2A),
        negativeCrimson = Color(0xFF8E1F1F),
        cardSurface = Color(0xFFFBF3E0),
        elevatedSurface = Color(0xFFFFF8E8),
        storyCardTop = Color(0xFFF3E6C8),
        storyCardBottom = Color(0xFFE4CFA0),
        storyText = Color(0xFF2B1E12),
        storyAccent = Color(0xFF9E2B1F),
        goldButtonStart = Color(0xFFE8C377),
        goldButtonEnd = Color(0xFFBF9140),
        onAccent = Color(0xFF22160B),
        isDarkTheme = false
    )
    AppVisualTheme.ART_DECO_SALON -> ThemePalette(
        outerBackdrop = Color(0xFF0D0D0D),
        bookCoverFrame = Color(0xFF1A1A1A),
        pageSurface = Color(0xFF141414),
        pageSecondary = Color(0xFF1E1E1E),
        pageEdgeStack = Color(0xFF262420),
        primaryText = Color(0xFFF4EEE2),
        secondaryText = Color(0xFFBDB4A2),
        accentGold = Color(0xFFD8B25A),
        accentHighlight = Color(0xFFF0D58C),
        positiveGreen = Color(0xFF7FD1A8),
        negativeCrimson = Color(0xFFF08A8A),
        cardSurface = Color(0xFF1A1918),
        elevatedSurface = Color(0xFF24221F),
        storyCardTop = Color(0xFFF3EBD8),
        storyCardBottom = Color(0xFFE2D2AC),
        storyText = Color(0xFF151412),
        storyAccent = Color(0xFF7A5A1A),
        goldButtonStart = Color(0xFFF0D58C),
        goldButtonEnd = Color(0xFFBF9443),
        onAccent = Color(0xFF0D0D0D),
        isDarkTheme = true
    )
    AppVisualTheme.CASTLE_LIBRARY -> ThemePalette(
        outerBackdrop = Color(0xFF16100F),
        bookCoverFrame = Color(0xFF3A1A20),
        pageSurface = Color(0xFF1E1517),
        pageSecondary = Color(0xFF2A1D1F),
        pageEdgeStack = Color(0xFF33252A),
        primaryText = Color(0xFFF3E7D3),
        secondaryText = Color(0xFFC9B39A),
        accentGold = Color(0xFFE9BE6A),
        accentHighlight = Color(0xFFF6D68E),
        positiveGreen = Color(0xFF9AD3A4),
        negativeCrimson = Color(0xFFF0A08E),
        cardSurface = Color(0xFF261B1D),
        elevatedSurface = Color(0xFF33242A),
        storyCardTop = Color(0xFFEFE2C8),
        storyCardBottom = Color(0xFFDCC69C),
        storyText = Color(0xFF2A1A16),
        storyAccent = Color(0xFF7A1F2B),
        goldButtonStart = Color(0xFFF6D68E),
        goldButtonEnd = Color(0xFFC48F44),
        onAccent = Color(0xFF1A0F0C),
        isDarkTheme = true
    )
    AppVisualTheme.MOUNTAIN_CABIN -> ThemePalette(
        outerBackdrop = Color(0xFFE9DCCB),
        bookCoverFrame = Color(0xFF5A3220),
        pageSurface = Color(0xFFF8F0E4),
        pageSecondary = Color(0xFFEFE2CF),
        pageEdgeStack = Color(0xFFDDC6A6),
        primaryText = Color(0xFF2A1C12),
        secondaryText = Color(0xFF5E4A3A),
        accentGold = Color(0xFFB5541E),
        accentHighlight = Color(0xFFE59A52),
        positiveGreen = Color(0xFF2F6B3A),
        negativeCrimson = Color(0xFF9E2A2A),
        cardSurface = Color(0xFFFFF8EE),
        elevatedSurface = Color(0xFFFFFBF4),
        storyCardTop = Color(0xFFF6E8D2),
        storyCardBottom = Color(0xFFE7CFAA),
        storyText = Color(0xFF2A1C12),
        storyAccent = Color(0xFF6B3A1E),
        goldButtonStart = Color(0xFFF0B46E),
        goldButtonEnd = Color(0xFFC8742E),
        onAccent = Color(0xFF22150C),
        isDarkTheme = false
    )
    AppVisualTheme.SEASIDE_PORCH -> ThemePalette(
        outerBackdrop = Color(0xFFDCE6EC),
        bookCoverFrame = Color(0xFF1F4E73),
        pageSurface = Color(0xFFFAF8F2),
        pageSecondary = Color(0xFFEEF2F2),
        pageEdgeStack = Color(0xFFD6DEDF),
        primaryText = Color(0xFF13283D),
        secondaryText = Color(0xFF4A5D6E),
        accentGold = Color(0xFF1F5F8B),
        accentHighlight = Color(0xFFE2C48A),
        positiveGreen = Color(0xFF2F6B4A),
        negativeCrimson = Color(0xFFA83232),
        cardSurface = Color(0xFFFFFFFF),
        elevatedSurface = Color(0xFFFFFFFF),
        storyCardTop = Color(0xFFF7EEDC),
        storyCardBottom = Color(0xFFE6D4AE),
        storyText = Color(0xFF13283D),
        storyAccent = Color(0xFF1F5F8B),
        goldButtonStart = Color(0xFFF3DDA4),
        goldButtonEnd = Color(0xFFC9A35C),
        onAccent = Color(0xFF0E1A26),
        isDarkTheme = false
    )
    AppVisualTheme.KYOTO_TEA_ROOM -> ThemePalette(
        outerBackdrop = Color(0xFFE4DCC8),
        bookCoverFrame = Color(0xFF2E3A24),
        pageSurface = Color(0xFFF7F2E5),
        pageSecondary = Color(0xFFEDE4CE),
        pageEdgeStack = Color(0xFFDCCFAE),
        primaryText = Color(0xFF1E1C18),
        secondaryText = Color(0xFF55524A),
        accentGold = Color(0xFF4F6B3A),
        accentHighlight = Color(0xFFC9B27A),
        positiveGreen = Color(0xFF3E6B34),
        negativeCrimson = Color(0xFF9A2E2A),
        cardSurface = Color(0xFFFFFBF0),
        elevatedSurface = Color(0xFFFFFDF6),
        storyCardTop = Color(0xFFF4ECD8),
        storyCardBottom = Color(0xFFE3D3AE),
        storyText = Color(0xFF1E1C18),
        storyAccent = Color(0xFF4F6B3A),
        goldButtonStart = Color(0xFFE8D49A),
        goldButtonEnd = Color(0xFFBC9E58),
        onAccent = Color(0xFF1A1810),
        isDarkTheme = false
    )
    AppVisualTheme.NIGHT_TRAIN -> ThemePalette(
        outerBackdrop = Color(0xFFE2D6C4),
        bookCoverFrame = Color(0xFF4A2A16),
        pageSurface = Color(0xFFF7EFE2),
        pageSecondary = Color(0xFFEEE2CE),
        pageEdgeStack = Color(0xFFD9C4A2),
        primaryText = Color(0xFF241810),
        secondaryText = Color(0xFF5C4A3A),
        accentGold = Color(0xFF8A6420),
        accentHighlight = Color(0xFFD9B466),
        positiveGreen = Color(0xFF2F6B3A),
        negativeCrimson = Color(0xFF9E2A2A),
        cardSurface = Color(0xFFFFF9EF),
        elevatedSurface = Color(0xFFFFFBF5),
        storyCardTop = Color(0xFFF3E6CE),
        storyCardBottom = Color(0xFFE2CDA4),
        storyText = Color(0xFF241810),
        storyAccent = Color(0xFF1E2E5A),
        goldButtonStart = Color(0xFFF0D28A),
        goldButtonEnd = Color(0xFFC49A48),
        onAccent = Color(0xFF1A120A),
        isDarkTheme = false
    )
    AppVisualTheme.ANSH_STUDY -> ThemePalette(
        outerBackdrop = Color(0xFFE6DCCB),
        bookCoverFrame = Color(0xFF1A2448),
        pageSurface = Color(0xFFF6EFE3),
        pageSecondary = Color(0xFFECE2D0),
        pageEdgeStack = Color(0xFFD8C6A6),
        primaryText = Color(0xFF1A2140),
        secondaryText = Color(0xFF52506A),
        accentGold = Color(0xFF9A6A24),
        accentHighlight = Color(0xFFE0B35A),
        positiveGreen = Color(0xFF2F6B3A),
        negativeCrimson = Color(0xFF9E2A2A),
        cardSurface = Color(0xFFFFF9F0),
        elevatedSurface = Color(0xFFFFFCF6),
        storyCardTop = Color(0xFFF4E7CF),
        storyCardBottom = Color(0xFFE4CFA6),
        storyText = Color(0xFF1A2140),
        storyAccent = Color(0xFF24346B),
        goldButtonStart = Color(0xFFF2D08A),
        goldButtonEnd = Color(0xFFC8963E),
        onAccent = Color(0xFF18120A),
        isDarkTheme = false
    )
}

/** The same room under lamplight. Non-room themes have no night look. */
private fun nightPaletteFor(theme: AppVisualTheme): ThemePalette = when (theme) {
    AppVisualTheme.VINTAGE_STUDY -> ThemePalette(
        outerBackdrop = Color(0xFF0A0705),
        bookCoverFrame = Color(0xFF231A12),
        pageSurface = Color(0xFF140F0A),
        pageSecondary = Color(0xFF211910),
        pageEdgeStack = Color(0xFF2A2017),
        primaryText = Color(0xFFF0E5CF),
        secondaryText = Color(0xFFBBA98A),
        accentGold = Color(0xFFD9AF62),
        accentHighlight = Color(0xFFEDCF8E),
        positiveGreen = Color(0xFF9CCB8A),
        negativeCrimson = Color(0xFFE59A88),
        cardSurface = Color(0xFF1C150F),
        elevatedSurface = Color(0xFF281F16),
        storyCardTop = Color(0xFFE6D6B6),
        storyCardBottom = Color(0xFFD4BE92),
        storyText = Color(0xFF2A2119),
        storyAccent = Color(0xFF7D5E2A),
        goldButtonStart = Color(0xFFEDCF8E),
        goldButtonEnd = Color(0xFFBD9250),
        onAccent = Color(0xFF140F0A),
        isDarkTheme = true
    )
    AppVisualTheme.BOTANICAL -> ThemePalette(
        outerBackdrop = Color(0xFF0D1810),
        bookCoverFrame = Color(0xFF1F3524),
        pageSurface = Color(0xFF122016),
        pageSecondary = Color(0xFF1A2C1F),
        pageEdgeStack = Color(0xFF223626),
        primaryText = Color(0xFFE9F0E0),
        secondaryText = Color(0xFFB3C2AA),
        accentGold = Color(0xFFD6C678),
        accentHighlight = Color(0xFFE8DA96),
        positiveGreen = Color(0xFF8FD6A0),
        negativeCrimson = Color(0xFFF19A8A),
        cardSurface = Color(0xFF17271B),
        elevatedSurface = Color(0xFF1F3224),
        storyCardTop = Color(0xFFEEF0DC),
        storyCardBottom = Color(0xFFD9DFB8),
        storyText = Color(0xFF1D2B1F),
        storyAccent = Color(0xFF46631F),
        goldButtonStart = Color(0xFFE8DA96),
        goldButtonEnd = Color(0xFFB9A456),
        onAccent = Color(0xFF0D1810),
        isDarkTheme = true
    )
    AppVisualTheme.GRAND_LIBRARY -> ThemePalette(
        outerBackdrop = Color(0xFF0F0805),
        bookCoverFrame = Color(0xFF2A160D),
        pageSurface = Color(0xFF180D08),
        pageSecondary = Color(0xFF24130B),
        pageEdgeStack = Color(0xFF2E1A10),
        primaryText = Color(0xFFF4E6CC),
        secondaryText = Color(0xFFC9AD86),
        accentGold = Color(0xFFE2B866),
        accentHighlight = Color(0xFFF2D38C),
        positiveGreen = Color(0xFF9AD3A4),
        negativeCrimson = Color(0xFFEFA08C),
        cardSurface = Color(0xFF20120B),
        elevatedSurface = Color(0xFF2C1810),
        storyCardTop = Color(0xFFEADAB8),
        storyCardBottom = Color(0xFFD6BC8A),
        storyText = Color(0xFF26170C),
        storyAccent = Color(0xFF1D5636),
        goldButtonStart = Color(0xFFF2D38C),
        goldButtonEnd = Color(0xFFC6974A),
        onAccent = Color(0xFF140A05),
        isDarkTheme = true
    )
    AppVisualTheme.ENCHANTED_ARCHIVE -> ThemePalette(
        outerBackdrop = Color(0xFF07061A),
        bookCoverFrame = Color(0xFF15112E),
        pageSurface = Color(0xFF0E0B22),
        pageSecondary = Color(0xFF18132F),
        pageEdgeStack = Color(0xFF201A3D),
        primaryText = Color(0xFFF0EBFB),
        secondaryText = Color(0xFFB3A9D3),
        accentGold = Color(0xFFF0C56A),
        accentHighlight = Color(0xFFFFE09A),
        positiveGreen = Color(0xFF86E0B0),
        negativeCrimson = Color(0xFFF29AA6),
        cardSurface = Color(0xFF141030),
        elevatedSurface = Color(0xFF1D1840),
        storyCardTop = Color(0xFFF0E5CA),
        storyCardBottom = Color(0xFFDCC89C),
        storyText = Color(0xFF1A1430),
        storyAccent = Color(0xFF5E418C),
        goldButtonStart = Color(0xFFFFE09A),
        goldButtonEnd = Color(0xFFD1A04A),
        onAccent = Color(0xFF0B0820),
        isDarkTheme = true
    )
    AppVisualTheme.MONSOON_HAVELI -> ThemePalette(
        outerBackdrop = Color(0xFF0E1026),
        bookCoverFrame = Color(0xFF1C2350),
        pageSurface = Color(0xFF141836),
        pageSecondary = Color(0xFF1E2448),
        pageEdgeStack = Color(0xFF262D57),
        primaryText = Color(0xFFF3E8DA),
        secondaryText = Color(0xFFC2B5B0),
        accentGold = Color(0xFFE8A85A),
        accentHighlight = Color(0xFFF5C77E),
        positiveGreen = Color(0xFF8FD6A0),
        negativeCrimson = Color(0xFFF19A8A),
        cardSurface = Color(0xFF1A1F42),
        elevatedSurface = Color(0xFF232A52),
        storyCardTop = Color(0xFFF3E3CB),
        storyCardBottom = Color(0xFFE2C79E),
        storyText = Color(0xFF231C3A),
        storyAccent = Color(0xFF9A4A1E),
        goldButtonStart = Color(0xFFF5C77E),
        goldButtonEnd = Color(0xFFCB8A3E),
        onAccent = Color(0xFF140F1E),
        isDarkTheme = true
    )
    AppVisualTheme.PARIS_BOOKSHOP -> ThemePalette(
        outerBackdrop = Color(0xFF0C1712),
        bookCoverFrame = Color(0xFF173A2B),
        pageSurface = Color(0xFF10201A),
        pageSecondary = Color(0xFF183026),
        pageEdgeStack = Color(0xFF1F3A2E),
        primaryText = Color(0xFFF2EBDA),
        secondaryText = Color(0xFFBCC2B0),
        accentGold = Color(0xFFE2BE6A),
        accentHighlight = Color(0xFFF2D58E),
        positiveGreen = Color(0xFF8FD6A0),
        negativeCrimson = Color(0xFFF19A8A),
        cardSurface = Color(0xFF15281F),
        elevatedSurface = Color(0xFF1D3529),
        storyCardTop = Color(0xFFF2E8CF),
        storyCardBottom = Color(0xFFDFCDA2),
        storyText = Color(0xFF18261F),
        storyAccent = Color(0xFF1F5C43),
        goldButtonStart = Color(0xFFF2D58E),
        goldButtonEnd = Color(0xFFC89F4C),
        onAccent = Color(0xFF0C1712),
        isDarkTheme = true
    )
    AppVisualTheme.SCRIPTORIUM -> ThemePalette(
        outerBackdrop = Color(0xFF140C06),
        bookCoverFrame = Color(0xFF3A1E10),
        pageSurface = Color(0xFF1E140B),
        pageSecondary = Color(0xFF2A1C10),
        pageEdgeStack = Color(0xFF332414),
        primaryText = Color(0xFFF3E4C6),
        secondaryText = Color(0xFFC8B18C),
        accentGold = Color(0xFFE07A5F),
        accentHighlight = Color(0xFFEBC678),
        positiveGreen = Color(0xFF9CCB8A),
        negativeCrimson = Color(0xFFEF9A88),
        cardSurface = Color(0xFF251A0F),
        elevatedSurface = Color(0xFF312314),
        storyCardTop = Color(0xFFEEDDB8),
        storyCardBottom = Color(0xFFDAC08C),
        storyText = Color(0xFF2B1E12),
        storyAccent = Color(0xFF9E2B1F),
        goldButtonStart = Color(0xFFEBC678),
        goldButtonEnd = Color(0xFFC0913E),
        onAccent = Color(0xFF1A1008),
        isDarkTheme = true
    )
    AppVisualTheme.ART_DECO_SALON -> ThemePalette(
        outerBackdrop = Color(0xFF050505),
        bookCoverFrame = Color(0xFF121110),
        pageSurface = Color(0xFF0B0B0A),
        pageSecondary = Color(0xFF151412),
        pageEdgeStack = Color(0xFF1D1B17),
        primaryText = Color(0xFFF6EFDF),
        secondaryText = Color(0xFFC2B79F),
        accentGold = Color(0xFFE6BC5C),
        accentHighlight = Color(0xFFF8DE92),
        positiveGreen = Color(0xFF7FD1A8),
        negativeCrimson = Color(0xFFF08A8A),
        cardSurface = Color(0xFF121110),
        elevatedSurface = Color(0xFF1C1A16),
        storyCardTop = Color(0xFFF0E6CE),
        storyCardBottom = Color(0xFFDDCA9C),
        storyText = Color(0xFF141210),
        storyAccent = Color(0xFF7A5A1A),
        goldButtonStart = Color(0xFFF8DE92),
        goldButtonEnd = Color(0xFFC99A44),
        onAccent = Color(0xFF050505),
        isDarkTheme = true
    )
    AppVisualTheme.CASTLE_LIBRARY -> ThemePalette(
        outerBackdrop = Color(0xFF070A18),
        bookCoverFrame = Color(0xFF141B38),
        pageSurface = Color(0xFF0C1124),
        pageSecondary = Color(0xFF141A33),
        pageEdgeStack = Color(0xFF1C2342),
        primaryText = Color(0xFFF1EADB),
        secondaryText = Color(0xFFB8B4C8),
        accentGold = Color(0xFFF0C46A),
        accentHighlight = Color(0xFFFFDE94),
        positiveGreen = Color(0xFF8FD8AE),
        negativeCrimson = Color(0xFFF29C9C),
        cardSurface = Color(0xFF121830),
        elevatedSurface = Color(0xFF1A2240),
        storyCardTop = Color(0xFFEFE4CC),
        storyCardBottom = Color(0xFFDBC79E),
        storyText = Color(0xFF1A1830),
        storyAccent = Color(0xFF7A1F2B),
        goldButtonStart = Color(0xFFFFDE94),
        goldButtonEnd = Color(0xFFCF9A48),
        onAccent = Color(0xFF0A0C18),
        isDarkTheme = true
    )
    AppVisualTheme.MOUNTAIN_CABIN -> ThemePalette(
        outerBackdrop = Color(0xFF100C0A),
        bookCoverFrame = Color(0xFF3A2216),
        pageSurface = Color(0xFF1A1410),
        pageSecondary = Color(0xFF241B15),
        pageEdgeStack = Color(0xFF2E231B),
        primaryText = Color(0xFFF3E6D4),
        secondaryText = Color(0xFFC8CDD4),
        accentGold = Color(0xFFE8964A),
        accentHighlight = Color(0xFFF5C07A),
        positiveGreen = Color(0xFF9AD3A4),
        negativeCrimson = Color(0xFFF0A08E),
        cardSurface = Color(0xFF211912),
        elevatedSurface = Color(0xFF2C2119),
        storyCardTop = Color(0xFFF2E3C8),
        storyCardBottom = Color(0xFFE0C79C),
        storyText = Color(0xFF2A1C12),
        storyAccent = Color(0xFF9A4A1E),
        goldButtonStart = Color(0xFFF5C07A),
        goldButtonEnd = Color(0xFFCC7A36),
        onAccent = Color(0xFF1A0F08),
        isDarkTheme = true
    )
    AppVisualTheme.SEASIDE_PORCH -> ThemePalette(
        outerBackdrop = Color(0xFF08131F),
        bookCoverFrame = Color(0xFF12304A),
        pageSurface = Color(0xFF0E1C2B),
        pageSecondary = Color(0xFF15273A),
        pageEdgeStack = Color(0xFF1C3247),
        primaryText = Color(0xFFEEF3F6),
        secondaryText = Color(0xFFB4C2CE),
        accentGold = Color(0xFFE6C887),
        accentHighlight = Color(0xFFF2DDA4),
        positiveGreen = Color(0xFF8FD6B0),
        negativeCrimson = Color(0xFFF19A8A),
        cardSurface = Color(0xFF13233A),
        elevatedSurface = Color(0xFF1A2D45),
        storyCardTop = Color(0xFFF2E8D2),
        storyCardBottom = Color(0xFFDFCCA4),
        storyText = Color(0xFF13283D),
        storyAccent = Color(0xFF1F5F8B),
        goldButtonStart = Color(0xFFF2DDA4),
        goldButtonEnd = Color(0xFFC9A35C),
        onAccent = Color(0xFF0A121C),
        isDarkTheme = true
    )
    AppVisualTheme.KYOTO_TEA_ROOM -> ThemePalette(
        outerBackdrop = Color(0xFF0E100D),
        bookCoverFrame = Color(0xFF26301E),
        pageSurface = Color(0xFF161813),
        pageSecondary = Color(0xFF1E211A),
        pageEdgeStack = Color(0xFF282C22),
        primaryText = Color(0xFFEFE8D8),
        secondaryText = Color(0xFFBFB8A6),
        accentGold = Color(0xFFC9B27A),
        accentHighlight = Color(0xFFE8D49A),
        positiveGreen = Color(0xFF9CCB8E),
        negativeCrimson = Color(0xFFF0A08E),
        cardSurface = Color(0xFF1B1E17),
        elevatedSurface = Color(0xFF24281F),
        storyCardTop = Color(0xFFF1E8D2),
        storyCardBottom = Color(0xFFDECEA6),
        storyText = Color(0xFF1E1C18),
        storyAccent = Color(0xFF4F6B3A),
        goldButtonStart = Color(0xFFE8D49A),
        goldButtonEnd = Color(0xFFBC9E58),
        onAccent = Color(0xFF12110C),
        isDarkTheme = true
    )
    AppVisualTheme.NIGHT_TRAIN -> ThemePalette(
        outerBackdrop = Color(0xFF070B18),
        bookCoverFrame = Color(0xFF2A1A10),
        pageSurface = Color(0xFF0D1426),
        pageSecondary = Color(0xFF141C32),
        pageEdgeStack = Color(0xFF1C2540),
        primaryText = Color(0xFFF1E8D6),
        secondaryText = Color(0xFFBDB6A8),
        accentGold = Color(0xFFE2BC6A),
        accentHighlight = Color(0xFFF3D58E),
        positiveGreen = Color(0xFF8FD6A0),
        negativeCrimson = Color(0xFFF19A8A),
        cardSurface = Color(0xFF121A30),
        elevatedSurface = Color(0xFF1A2440),
        storyCardTop = Color(0xFFF2E6CC),
        storyCardBottom = Color(0xFFDFCBA0),
        storyText = Color(0xFF241810),
        storyAccent = Color(0xFF6B3A1E),
        goldButtonStart = Color(0xFFF3D58E),
        goldButtonEnd = Color(0xFFCB9A48),
        onAccent = Color(0xFF0A0C16),
        isDarkTheme = true
    )
    AppVisualTheme.ANSH_STUDY -> ThemePalette(
        outerBackdrop = Color(0xFF0A0E1C),
        bookCoverFrame = Color(0xFF2A1A12),
        pageSurface = Color(0xFF111830),
        pageSecondary = Color(0xFF18203A),
        pageEdgeStack = Color(0xFF202A48),
        primaryText = Color(0xFFF2E9D6),
        secondaryText = Color(0xFFBEB8C8),
        accentGold = Color(0xFFEBC170),
        accentHighlight = Color(0xFFF7D894),
        positiveGreen = Color(0xFF8FD6A0),
        negativeCrimson = Color(0xFFF19A8A),
        cardSurface = Color(0xFF151D36),
        elevatedSurface = Color(0xFF1D2644),
        storyCardTop = Color(0xFFF3E6CC),
        storyCardBottom = Color(0xFFE0CB9E),
        storyText = Color(0xFF1A2140),
        storyAccent = Color(0xFF8A4A28),
        goldButtonStart = Color(0xFFF7D894),
        goldButtonEnd = Color(0xFFCF9C48),
        onAccent = Color(0xFF0C0E18),
        isDarkTheme = true
    )
    AppVisualTheme.CLEAN_MODERN,
    AppVisualTheme.MIDNIGHT,
    AppVisualTheme.AMOLED_STARS -> dayPaletteFor(theme)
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
    // v2.8.1: a brass plaque (Grand Library) or a fine rule after the label (Art Deco, Castle).
    val fx = LocalRoomEffects.current
    val decor = roomLabelDecorFor(fx.theme, fx.isRoom).let {
        if (it == RoomLabelDecor.PLAQUE && color != palette.accentGold) RoomLabelDecor.NONE else it
    }
    if (decor == RoomLabelDecor.NONE) {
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
        return
    }
    val textLeft = remember { mutableFloatStateOf(0f) }
    val textRight = remember { mutableFloatStateOf(0f) }
    Text(
        text.uppercase(),
        modifier = modifier.drawBehind { drawRoomLabelDecor(decor, palette, textLeft.floatValue, textRight.floatValue) },
        fontSize = 10.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 2.sp,
        color = if (decor == RoomLabelDecor.PLAQUE) palette.onAccent else color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { result ->
            if (result.lineCount > 0) {
                textLeft.floatValue = result.getLineLeft(0)
                textRight.floatValue = result.getLineRight(0)
            }
        },
        style = LocalTextStyle.current.copy(shadow = null)
    )
}

@Composable
fun SerifHeading(
    text: String,
    palette: ThemePalette,
    modifier: Modifier = Modifier,
    fontSize: Int = 24,
    color: Color = palette.primaryText,
    maxLines: Int = 3,
    textAlign: TextAlign? = null
) {
    // v2.6: a gentle ink bleed on display headings in the painted rooms.
    val fx = LocalRoomEffects.current
    val bleed = fx.isRoom
    val headingStyle = if (bleed) LocalTextStyle.current.copy(shadow = inkBleedShadow(color)) else LocalTextStyle.current
    // v2.8.1: an illuminated capital in the Scriptorium, an italic shop-sign hand in the Paris Bookshop.
    val dropCap = bleed && fx.theme == AppVisualTheme.SCRIPTORIUM && text.isNotEmpty() && text[0].isLetter()
    val italic = bleed && fx.theme == AppVisualTheme.PARIS_BOOKSHOP
    if (dropCap) {
        val capColor = if (color == palette.primaryText) palette.accentGold else color
        val annotated = remember(text, capColor, fontSize) {
            buildAnnotatedString {
                withStyle(SpanStyle(color = capColor, fontSize = (fontSize * 1.22f).sp, fontWeight = FontWeight.SemiBold)) {
                    append(text.substring(0, 1))
                }
                append(text.substring(1))
            }
        }
        Text(
            annotated,
            modifier = modifier,
            fontFamily = FontFamily.Serif,
            fontSize = fontSize.sp,
            lineHeight = (fontSize * 1.2f).sp,
            color = color,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            textAlign = textAlign,
            style = headingStyle
        )
        return
    }
    Text(
        text,
        modifier = modifier,
        fontFamily = FontFamily.Serif,
        fontStyle = if (italic) FontStyle.Italic else null,
        fontSize = fontSize.sp,
        lineHeight = (fontSize * 1.2f).sp,
        color = color,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        textAlign = textAlign,
        style = headingStyle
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
    val fx = LocalRoomEffects.current
    val paper = fx.isRoom
    val glassView = LocalRoomView.current
    // v2.8.1: in painted rooms the card is slightly translucent with a soft room-tinted halo around it,
    // and carries the room's frame (stitching, brass corners, jali, deco rules…).
    Column(
        modifier = modifier
            .then(if (paper) Modifier.roomCardHalo(palette) else Modifier)
            .clip(shape)
            .then(if (paper) Modifier.roomGlassFill(palette.cardSurface, glassView) else Modifier.background(palette.cardSurface))
            .paperGrain(paper, alpha = if (palette.isDarkTheme) 0.22f else 0.30f)
            .border(
                if (highlighted) 1.5.dp else 1.dp,
                palette.hairline(if (highlighted) 0.75f else 0.32f),
                shape
            )
            .then(if (paper) Modifier.roomCardFrame(fx.theme, palette, highlighted) else Modifier)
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
    val fx = LocalRoomEffects.current
    val shape = roomButtonShape(fx.theme, fx.isRoom)
    val brush = remember(palette) {
        Brush.linearGradient(listOf(palette.goldButtonStart, palette.goldButtonEnd))
    }
    Box(
        // v3.6.4: a smaller drawn [height] still gets a 48dp touch target.
        modifier = modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = height)
            .clip(shape)
            .background(brush)
            .roomButtonTrim(fx.theme, fx.isRoom, palette.onAccent.copy(alpha = 0.28f))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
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
                textAlign = TextAlign.Center,
                style = LocalTextStyle.current.copy(shadow = null)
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
    val fx = LocalRoomEffects.current
    val shape = roomButtonShape(fx.theme, fx.isRoom)
    val glassView = LocalRoomView.current
    Box(
        // v3.6.4: a smaller drawn [height] still gets a 48dp touch target.
        modifier = modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = height)
            .clip(shape)
            .then(if (fx.isRoom) Modifier.roomGlassFill(palette.cardSurface, glassView) else Modifier.background(palette.cardSurface))
            .border(1.dp, borderColor, shape)
            .roomButtonTrim(fx.theme, fx.isRoom, borderColor.copy(alpha = borderColor.alpha * 0.6f))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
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
            .minimumInteractiveComponentSize()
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
    val roomChip = LocalRoomEffects.current.isRoom
    val glassView = LocalRoomView.current
    val bg = when {
        selected -> palette.accentGold.copy(alpha = if (palette.isDarkTheme) 0.20f else 0.14f)
        else -> Color.Transparent
    }
    val outline = if (selected) palette.accentGold else palette.hairline(0.38f)
    val textColor = if (selected) palette.accentGold else palette.primaryText.copy(alpha = 0.88f)
    // v2.8.2: in the rooms an unselected pill's paper follows the reading glass.
    // v3.6.4: a tappable pill is a little roomier (about 34dp) inside a 48dp touch target; a label pill is unchanged.
    // A short tappable pill ("+5") is drawn at least 48dp wide too, so a row of them keeps even gaps.
    val base = modifier
        .then(if (onClick != null) Modifier.minimumInteractiveComponentSize().widthIn(min = 48.dp) else Modifier)
        .clip(shape)
        .then(if (roomChip && !selected) Modifier.roomGlassChipFill(palette.cardSurface, glassView) else Modifier.background(bg))
        .border(1.dp, outline, shape)
    val clickableMod = if (onClick != null) base.clickable(role = Role.Button, onClick = onClick) else base
    Box(
        modifier = clickableMod.padding(horizontal = if (onClick != null) 12.dp else 11.dp, vertical = if (onClick != null) 9.dp else 6.dp),
        contentAlignment = if (onClick != null) Alignment.Center else Alignment.TopStart
    ) {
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
        // v3.5.2: an unbounded width (no fixed cover size around it) would turn into infinite padding.
        val w = maxWidth.value.let { if (it.isFinite()) it else 120f }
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

/**
 * Cover face: real cover photo via coil, designed clothbound cover underneath until it lands (or as fallback).
 * v2.9.1: disk-cached and prefetched (CoverCache.kt); [large] picks the hero size, tiles use the medium image.
 */
@Composable
fun CoverFace(book: BookVolume, modifier: Modifier = Modifier, goldFoil: Boolean = true, large: Boolean = false) {
    val tilt = LocalTilt.current
    val calm = LocalRoomEffects.current.calmMotion
    Box(modifier = modifier.background(book.bindingColor).clipToBounds()) {
        // v2.6: the cover shifts 2–4 dp with tilt (parallax), under a moving gold-leaf sheen.
        Box(modifier = Modifier.fillMaxSize().coverParallax(tilt, calm)) {
            CachedCoverImage(book = book, large = large, modifier = Modifier.fillMaxSize()) {
                DesignedClothCover(book, Modifier.fillMaxSize())
            }
        }
        // Spine crease and soft sheen
        Box(
            modifier = Modifier.fillMaxSize().background(SpineSheenBrush)
        )
        if (goldFoil) {
            GoldFoilSheen(tint = foilSheenTint(book.foilColor))
        }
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
                large = true,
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
