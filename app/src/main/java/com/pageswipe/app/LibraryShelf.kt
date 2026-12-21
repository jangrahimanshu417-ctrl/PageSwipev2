package com.pageswipe.app

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.LocalLibrary
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sin

// ---------------------------------------------------------------------------
// Curate options (UI-only state; nothing here is persisted)
// ---------------------------------------------------------------------------

enum class LibraryArrangement(val label: String) {
    GENRE("Genre"),
    PACE("Pace"),
    MOOD("Mood"),
    LENGTH("Length")
}

enum class LibraryLength(val label: String, val detail: String, val emoji: String) {
    SHORT("Short", "under 300 pages", "☕"),
    MEDIUM("Medium", "300–449 pages", "📖"),
    LONG("Long", "450+ pages", "🏔️");

    companion object {
        fun of(pages: Int): LibraryLength = when {
            pages < 300 -> SHORT
            pages < 450 -> MEDIUM
            else -> LONG
        }
    }
}

enum class LibrarySort(val label: String) {
    PINNED_FIRST("Pinned first"),
    RECENT("Recently saved"),
    SHORTEST("Shortest first"),
    LONGEST("Longest first"),
    TITLE("Title A–Z"),
    DNA_MATCH("Best Reading-DNA match")
}

private val LIBRARY_PACES = listOf(PacingFilter.SLOW_BURN, PacingFilter.FAST, PacingFilter.BREAKNECK)
private val LIBRARY_MOODS = MoodContextFilter.entries.filter { it != MoodContextFilter.ALL }

private fun paceEmoji(p: PacingFilter): String = when (p) {
    PacingFilter.SLOW_BURN -> "🌙"
    PacingFilter.FAST -> "⚡"
    PacingFilter.BREAKNECK -> "🔥"
    PacingFilter.ALL -> "📚"
}

private fun moodEmoji(m: MoodContextFilter): String = m.badge.substringBefore(' ').ifBlank { "✨" }

/** Library curate state. Hoisted in the app so filters survive tab switches. */
@Stable
class LibraryCurateState {
    var genres by mutableStateOf<Set<BookThemeStyle>>(emptySet())
    var paces by mutableStateOf<Set<PacingFilter>>(emptySet())
    var moods by mutableStateOf<Set<MoodContextFilter>>(emptySet())
    var lengths by mutableStateOf<Set<LibraryLength>>(emptySet())
    var sort by mutableStateOf(LibrarySort.PINNED_FIRST)
    var arrangement by mutableStateOf(LibraryArrangement.GENRE)
    var showList by mutableStateOf(false)
    var focusedShelfKey by mutableStateOf<String?>(null)

    val activeFilterCount: Int
        get() = genres.size + paces.size + moods.size + lengths.size

    fun clearFilters() {
        genres = emptySet()
        paces = emptySet()
        moods = emptySet()
        lengths = emptySet()
    }
}

private fun <T> Set<T>.toggled(item: T): Set<T> = if (item in this) this - item else this + item

private fun libraryMatches(
    b: BookVolume,
    genres: Set<BookThemeStyle>,
    paces: Set<PacingFilter>,
    moods: Set<MoodContextFilter>,
    lengths: Set<LibraryLength>
): Boolean =
    (genres.isEmpty() || b.style in genres) &&
        (paces.isEmpty() || b.pacingCategory() in paces) &&
        (moods.isEmpty() || moods.any { b.matchesMood(it) }) &&
        (lengths.isEmpty() || LibraryLength.of(b.pages) in lengths)

/** Heuristic 0–100 closeness between a book's five traits and the reader's live Reading DNA. */
fun libraryDnaFit(book: BookVolume, dna: ReadingDnaSnapshot): Int {
    val diff = abs(dna.openness - book.opennessTrait) +
        abs(dna.needForCognition - book.cognitionTrait) +
        abs(dna.narrativeTransportation - book.transportationTrait) +
        abs(dna.socialCognition - book.socialEmpathyTrait) +
        abs(dna.pacingMomentum - book.momentumTrait)
    return (100 - diff / 5).coerceIn(0, 100)
}

private fun titleSortKey(title: String): String {
    val t = title.trim().lowercase()
    return when {
        t.startsWith("the ") -> t.removePrefix("the ")
        t.startsWith("an ") -> t.removePrefix("an ")
        t.startsWith("a ") -> t.removePrefix("a ")
        else -> t
    }
}

private fun sortLibraryBooks(books: List<BookVolume>, sort: LibrarySort, dna: ReadingDnaSnapshot): List<BookVolume> {
    // Newest saves first; older backups have no timestamp, so their shelf order is kept.
    val recent = books.withIndex()
        .sortedWith(compareByDescending<IndexedValue<BookVolume>> { it.value.savedAt }.thenBy { it.index })
        .map { it.value }
    return when (sort) {
        LibrarySort.PINNED_FIRST -> recent.sortedByDescending { it.isPinnedPriority }
        LibrarySort.RECENT -> recent
        LibrarySort.SHORTEST -> recent.sortedBy { it.pages }
        LibrarySort.LONGEST -> recent.sortedByDescending { it.pages }
        LibrarySort.TITLE -> recent.sortedBy { titleSortKey(it.title) }
        LibrarySort.DNA_MATCH -> recent.sortedByDescending { libraryDnaFit(it, dna) }
    }
}

data class LibraryShelfGroup(
    val key: String,
    val title: String,
    val emoji: String,
    val books: List<BookVolume>
)

private fun groupLibraryShelves(books: List<BookVolume>, arrangement: LibraryArrangement): List<LibraryShelfGroup> =
    when (arrangement) {
        LibraryArrangement.GENRE -> BookThemeStyle.entries.mapNotNull { st ->
            val g = books.filter { it.style == st }
            if (g.isEmpty()) null else LibraryShelfGroup("genre_${st.name}", st.label, st.emoji, g)
        }
        LibraryArrangement.PACE -> LIBRARY_PACES.mapNotNull { p ->
            val g = books.filter { it.pacingCategory() == p }
            if (g.isEmpty()) null else LibraryShelfGroup("pace_${p.name}", p.label, paceEmoji(p), g)
        }
        LibraryArrangement.MOOD -> {
            val groups = LIBRARY_MOODS.mapNotNull { m ->
                val g = books.filter { it.matchesMood(m) }
                if (g.isEmpty()) null else LibraryShelfGroup("mood_${m.name}", m.label, moodEmoji(m), g)
            }
            val rest = books.filter { b -> LIBRARY_MOODS.none { b.matchesMood(it) } }
            if (rest.isEmpty()) groups else groups + LibraryShelfGroup("mood_OPEN", "Any mood", "🎲", rest)
        }
        LibraryArrangement.LENGTH -> LibraryLength.entries.mapNotNull { len ->
            val g = books.filter { LibraryLength.of(it.pages) == len }
            if (g.isEmpty()) null else LibraryShelfGroup("length_${len.name}", "${len.label} · ${len.detail}", len.emoji, g)
        }
    }

// ---------------------------------------------------------------------------
// Materials: one carpentry per theme
// ---------------------------------------------------------------------------

private data class ShelfMaterials(
    val backTop: Color,
    val backBottom: Color,
    val boardTopLight: Color,
    val boardTopDark: Color,
    val boardFrontTop: Color,
    val boardFrontBottom: Color,
    val edgeHighlight: Color,
    val grain: Color,
    val grainAlpha: Float,
    val gloss: Float,
    val plaqueLight: Color,
    val plaqueMid: Color,
    val plaqueDark: Color,
    val plaqueText: Color,
    val plaqueEngrave: Color,
    val lampGlow: Color,
    val edgeGlow: Color,
    val vine: Color,
    val bookendLight: Color,
    val bookendDark: Color,
    val ribbon: Color,
    val shadowStrength: Float
)

private fun shelfMaterialsFor(theme: AppVisualTheme): ShelfMaterials = when (theme) {
    AppVisualTheme.VINTAGE_STUDY -> ShelfMaterials(
        backTop = Color(0xFF261A11), backBottom = Color(0xFF1A110B),
        boardTopLight = Color(0xFF9C6C45), boardTopDark = Color(0xFF7A5030),
        boardFrontTop = Color(0xFF6E4428), boardFrontBottom = Color(0xFF442915),
        edgeHighlight = Color(0x66F0C890), grain = Color(0xFF241307), grainAlpha = 0.30f, gloss = 0.04f,
        plaqueLight = Color(0xFFF3DEA6), plaqueMid = Color(0xFFC9A35E), plaqueDark = Color(0xFF8E6A32),
        plaqueText = Color(0xFF2B1D0C), plaqueEngrave = Color(0x99FFF3D6),
        lampGlow = Color(0x2EE4C98F), edgeGlow = Color.Transparent, vine = Color.Transparent,
        bookendLight = Color(0xFFE9CF8E), bookendDark = Color(0xFF8E6A32),
        ribbon = Color(0xFFB02A37), shadowStrength = 0.55f
    )
    AppVisualTheme.CLEAN_MODERN -> ShelfMaterials(
        backTop = Color(0xFFF8F6F1), backBottom = Color(0xFFEDE9E1),
        boardTopLight = Color(0xFFF0E1C4), boardTopDark = Color(0xFFDCC69F),
        boardFrontTop = Color(0xFFDDC59C), boardFrontBottom = Color(0xFFC2A678),
        edgeHighlight = Color(0xB3FFFFFF), grain = Color(0xFF8E6E40), grainAlpha = 0.20f, gloss = 0.10f,
        plaqueLight = Color(0xFFF6E8C4), plaqueMid = Color(0xFFD9BD85), plaqueDark = Color(0xFFA5824A),
        plaqueText = Color(0xFF2E2414), plaqueEngrave = Color(0xB3FFFFFF),
        lampGlow = Color.Transparent, edgeGlow = Color.Transparent, vine = Color.Transparent,
        bookendLight = Color(0xFFFFFFFF), bookendDark = Color(0xFFC9C5BD),
        ribbon = Color(0xFFB02A37), shadowStrength = 0.20f
    )
    AppVisualTheme.BOTANICAL -> ShelfMaterials(
        backTop = Color(0xFFE8EFDF), backBottom = Color(0xFFD6E3CA),
        boardTopLight = Color(0xFFBDD0AA), boardTopDark = Color(0xFFA4BB8F),
        boardFrontTop = Color(0xFF91AC7C), boardFrontBottom = Color(0xFF6E8B5D),
        edgeHighlight = Color(0x80FFFFFF), grain = Color(0xFF3E5A30), grainAlpha = 0.10f, gloss = 0.06f,
        plaqueLight = Color(0xFFF8F0D4), plaqueMid = Color(0xFFDDCB96), plaqueDark = Color(0xFFAD965A),
        plaqueText = Color(0xFF26361C), plaqueEngrave = Color(0xB3FFFFFF),
        lampGlow = Color(0x1FFFF6D8), edgeGlow = Color.Transparent, vine = Color(0xFF3F6B33),
        bookendLight = Color(0xFFD38D67), bookendDark = Color(0xFF94553A),
        ribbon = Color(0xFFA8323C), shadowStrength = 0.22f
    )
    AppVisualTheme.MIDNIGHT -> ShelfMaterials(
        backTop = Color(0xFF0B1424), backBottom = Color(0xFF0E1A30),
        boardTopLight = Color(0xFF34507F), boardTopDark = Color(0xFF243B62),
        boardFrontTop = Color(0xFF1D3255), boardFrontBottom = Color(0xFF0F1D36),
        edgeHighlight = Color(0xB3E2B869), grain = Color.Black, grainAlpha = 0f, gloss = 0.12f,
        plaqueLight = Color(0xFFF7DE9E), plaqueMid = Color(0xFFD4A955), plaqueDark = Color(0xFF94702E),
        plaqueText = Color(0xFF1A1206), plaqueEngrave = Color(0x99FFF1CC),
        lampGlow = Color(0x40F4D58A), edgeGlow = Color.Transparent, vine = Color.Transparent,
        bookendLight = Color(0xFFF4D58A), bookendDark = Color(0xFF94702E),
        ribbon = Color(0xFFC23A45), shadowStrength = 0.6f
    )
    AppVisualTheme.AMOLED_STARS -> ShelfMaterials(
        backTop = Color(0x99000000), backBottom = Color(0xCC000000),
        boardTopLight = Color(0xFF1E232C), boardTopDark = Color(0xFF0E1117),
        boardFrontTop = Color(0xFF0B0D12), boardFrontBottom = Color(0xFF030405),
        edgeHighlight = Color(0xFFD6E4FF), grain = Color.Black, grainAlpha = 0f, gloss = 0.07f,
        plaqueLight = Color(0xFFF4F7FF), plaqueMid = Color(0xFFC5D2E8), plaqueDark = Color(0xFF8091AE),
        plaqueText = Color(0xFF0A0F1C), plaqueEngrave = Color(0xB3FFFFFF),
        lampGlow = Color.Transparent, edgeGlow = Color(0xFFAFCBFF), vine = Color.Transparent,
        bookendLight = Color(0xFFDDE6F5), bookendDark = Color(0xFF5D6B85),
        ribbon = Color(0xFF9DB8F2), shadowStrength = 0.7f
    )
    AppVisualTheme.GRAND_LIBRARY -> ShelfMaterials(
        backTop = Color(0xFF2A140C), backBottom = Color(0xFF1B0C07),
        boardTopLight = Color(0xFF8A4A2C), boardTopDark = Color(0xFF6A3520),
        boardFrontTop = Color(0xFF5E2D1A), boardFrontBottom = Color(0xFF38190D),
        edgeHighlight = Color(0x80E7C27A), grain = Color(0xFF1E0B05), grainAlpha = 0.34f, gloss = 0.07f,
        plaqueLight = Color(0xFFF5DFA2), plaqueMid = Color(0xFFCFA752), plaqueDark = Color(0xFF8C6628),
        plaqueText = Color(0xFF2A1A08), plaqueEngrave = Color(0x99FFF3D6),
        lampGlow = Color(0x3388D49A), edgeGlow = Color.Transparent, vine = Color.Transparent,
        bookendLight = Color(0xFFE7C27A), bookendDark = Color(0xFF8C6628),
        ribbon = Color(0xFF1F6B44), shadowStrength = 0.6f
    )
    AppVisualTheme.ENCHANTED_ARCHIVE -> ShelfMaterials(
        backTop = Color(0xFF181233), backBottom = Color(0xFF0E0A22),
        boardTopLight = Color(0xFF5A3F2E), boardTopDark = Color(0xFF43301F),
        boardFrontTop = Color(0xFF3A2A1E), boardFrontBottom = Color(0xFF221810),
        edgeHighlight = Color(0x99F6DC97), grain = Color(0xFF120A06), grainAlpha = 0.26f, gloss = 0.10f,
        plaqueLight = Color(0xFFFBE7B0), plaqueMid = Color(0xFFDDB662), plaqueDark = Color(0xFF9A7430),
        plaqueText = Color(0xFF1E1408), plaqueEngrave = Color(0x99FFF4D8),
        lampGlow = Color(0x40F6DC97), edgeGlow = Color(0x33B9A6FF), vine = Color.Transparent,
        bookendLight = Color(0xFFF6DC97), bookendDark = Color(0xFF9A7430),
        ribbon = Color(0xFF7A3E9D), shadowStrength = 0.65f
    )
    AppVisualTheme.MONSOON_HAVELI -> ShelfMaterials(
        backTop = Color(0xFFF1DFC8), backBottom = Color(0xFFE3C9A8),
        boardTopLight = Color(0xFFC98A5A), boardTopDark = Color(0xFFAE6F42),
        boardFrontTop = Color(0xFFA4643A), boardFrontBottom = Color(0xFF7A4524),
        edgeHighlight = Color(0x99FFE6C0), grain = Color(0xFF5A2E14), grainAlpha = 0.22f, gloss = 0.06f,
        plaqueLight = Color(0xFFF7E2AE), plaqueMid = Color(0xFFD9A85C), plaqueDark = Color(0xFF9A6A2A),
        plaqueText = Color(0xFF231C3A), plaqueEngrave = Color(0xB3FFF6E2),
        lampGlow = Color(0x2EF5C77E), edgeGlow = Color.Transparent, vine = Color.Transparent,
        bookendLight = Color(0xFFE0A458), bookendDark = Color(0xFF2E3A6B),
        ribbon = Color(0xFF2E3A6B), shadowStrength = 0.30f
    )
    AppVisualTheme.PARIS_BOOKSHOP -> ShelfMaterials(
        backTop = Color(0xFFF3EEDF), backBottom = Color(0xFFE6DDC8),
        boardTopLight = Color(0xFF2F6E52), boardTopDark = Color(0xFF235A42),
        boardFrontTop = Color(0xFF1F5C43), boardFrontBottom = Color(0xFF123A2A),
        edgeHighlight = Color(0xB3E6CB7E), grain = Color(0xFF0B2419), grainAlpha = 0.12f, gloss = 0.10f,
        plaqueLight = Color(0xFFF6E3A8), plaqueMid = Color(0xFFD9B866), plaqueDark = Color(0xFF9C7C30),
        plaqueText = Color(0xFF15201A), plaqueEngrave = Color(0xB3FFF8E4),
        lampGlow = Color(0x1FFFE8B0), edgeGlow = Color.Transparent, vine = Color.Transparent,
        bookendLight = Color(0xFFE6CB7E), bookendDark = Color(0xFF1F5C43),
        ribbon = Color(0xFFB02A37), shadowStrength = 0.25f
    )
    AppVisualTheme.SCRIPTORIUM -> ShelfMaterials(
        backTop = Color(0xFFF0E3C6), backBottom = Color(0xFFE0CDA6),
        boardTopLight = Color(0xFFA98457), boardTopDark = Color(0xFF8C6A42),
        boardFrontTop = Color(0xFF7E5C36), boardFrontBottom = Color(0xFF553C20),
        edgeHighlight = Color(0x99FFF0CC), grain = Color(0xFF3A2610), grainAlpha = 0.26f, gloss = 0.04f,
        plaqueLight = Color(0xFFF4DFA6), plaqueMid = Color(0xFFD2A954), plaqueDark = Color(0xFF8E6A28),
        plaqueText = Color(0xFF5E150E), plaqueEngrave = Color(0xB3FFF4DA),
        lampGlow = Color(0x2EFFC36E), edgeGlow = Color.Transparent, vine = Color.Transparent,
        bookendLight = Color(0xFFE8C377), bookendDark = Color(0xFF7E5C36),
        ribbon = Color(0xFF9E2B1F), shadowStrength = 0.35f
    )
    AppVisualTheme.ART_DECO_SALON -> ShelfMaterials(
        backTop = Color(0xFF151413), backBottom = Color(0xFF0A0A09),
        boardTopLight = Color(0xFF2A2824), boardTopDark = Color(0xFF1C1B18),
        boardFrontTop = Color(0xFF161512), boardFrontBottom = Color(0xFF050505),
        edgeHighlight = Color(0xFFD8B25A), grain = Color.Black, grainAlpha = 0f, gloss = 0.14f,
        plaqueLight = Color(0xFFF8E3A4), plaqueMid = Color(0xFFD8B25A), plaqueDark = Color(0xFF8E6E26),
        plaqueText = Color(0xFF0D0D0D), plaqueEngrave = Color(0x99FFF4D6),
        lampGlow = Color(0x33F0D58C), edgeGlow = Color(0x33D8B25A), vine = Color.Transparent,
        bookendLight = Color(0xFFF0D58C), bookendDark = Color(0xFF8E6E26),
        ribbon = Color(0xFFB8232F), shadowStrength = 0.7f
    )
    AppVisualTheme.CASTLE_LIBRARY -> ShelfMaterials(
        backTop = Color(0xFF221A1C), backBottom = Color(0xFF140E10),
        boardTopLight = Color(0xFF7A5236), boardTopDark = Color(0xFF5A3A24),
        boardFrontTop = Color(0xFF4E3220), boardFrontBottom = Color(0xFF2C1A10),
        edgeHighlight = Color(0x80EBC77E), grain = Color(0xFF1A0E08), grainAlpha = 0.34f, gloss = 0.05f,
        plaqueLight = Color(0xFFB9B4AE), plaqueMid = Color(0xFF7E7872), plaqueDark = Color(0xFF45403C),
        plaqueText = Color(0xFF1A1414), plaqueEngrave = Color(0x80F2E6CF),
        lampGlow = Color(0x38FFC46B), edgeGlow = Color(0x1FFFC46B), vine = Color.Transparent,
        bookendLight = Color(0xFF8E8780), bookendDark = Color(0xFF3A3532),
        ribbon = Color(0xFF7A1F2B), shadowStrength = 0.62f
    )
    AppVisualTheme.MOUNTAIN_CABIN -> ShelfMaterials(
        backTop = Color(0xFFF1E4D2), backBottom = Color(0xFFE2CDB0),
        boardTopLight = Color(0xFFC69466), boardTopDark = Color(0xFFA87648),
        boardFrontTop = Color(0xFF9A6A40), boardFrontBottom = Color(0xFF6E4626),
        edgeHighlight = Color(0x99FFE8C8), grain = Color(0xFF4A2A14), grainAlpha = 0.30f, gloss = 0.04f,
        plaqueLight = Color(0xFFF6DDB0), plaqueMid = Color(0xFFD9985A), plaqueDark = Color(0xFF9A5A2A),
        plaqueText = Color(0xFF2A1C12), plaqueEngrave = Color(0xB3FFF4E2),
        lampGlow = Color(0x33FFB36A), edgeGlow = Color.Transparent, vine = Color.Transparent,
        bookendLight = Color(0xFFE59A52), bookendDark = Color(0xFF6E4626),
        ribbon = Color(0xFFA83A2A), shadowStrength = 0.32f
    )
    AppVisualTheme.SEASIDE_PORCH -> ShelfMaterials(
        backTop = Color(0xFFF7F6F1), backBottom = Color(0xFFE9ECEA),
        boardTopLight = Color(0xFFF4F1EA), boardTopDark = Color(0xFFDCD8CE),
        boardFrontTop = Color(0xFFE6E2D8), boardFrontBottom = Color(0xFFC8C2B4),
        edgeHighlight = Color(0xCCFFFFFF), grain = Color(0xFF8A8478), grainAlpha = 0.10f, gloss = 0.10f,
        plaqueLight = Color(0xFFF6E8C4), plaqueMid = Color(0xFFE2C48A), plaqueDark = Color(0xFFA88A4E),
        plaqueText = Color(0xFF13283D), plaqueEngrave = Color(0xB3FFFFFF),
        lampGlow = Color(0x1FFFF6DC), edgeGlow = Color.Transparent, vine = Color.Transparent,
        bookendLight = Color(0xFF5E93BE), bookendDark = Color(0xFF1F4E73),
        ribbon = Color(0xFF1F5F8B), shadowStrength = 0.20f
    )
    AppVisualTheme.KYOTO_TEA_ROOM -> ShelfMaterials(
        backTop = Color(0xFFF4EEDC), backBottom = Color(0xFFE6DBBE),
        boardTopLight = Color(0xFF8A6E48), boardTopDark = Color(0xFF6E5434),
        boardFrontTop = Color(0xFF5E4628), boardFrontBottom = Color(0xFF3A2A18),
        edgeHighlight = Color(0x80FFF4DA), grain = Color(0xFF2A1E10), grainAlpha = 0.18f, gloss = 0.03f,
        plaqueLight = Color(0xFFF2E8CE), plaqueMid = Color(0xFFD6C49A), plaqueDark = Color(0xFF9E8A5E),
        plaqueText = Color(0xFF1E1C18), plaqueEngrave = Color(0xB3FFFDF4),
        lampGlow = Color(0x1FFFF0C8), edgeGlow = Color.Transparent, vine = Color.Transparent,
        bookendLight = Color(0xFF8AA06E), bookendDark = Color(0xFF3E5230),
        ribbon = Color(0xFF9A2E2A), shadowStrength = 0.26f
    )
    AppVisualTheme.NIGHT_TRAIN -> ShelfMaterials(
        backTop = Color(0xFF3A2214), backBottom = Color(0xFF26160C),
        boardTopLight = Color(0xFF7A4A2A), boardTopDark = Color(0xFF5E3820),
        boardFrontTop = Color(0xFF52301A), boardFrontBottom = Color(0xFF2E1A0E),
        edgeHighlight = Color(0xB3E6C477), grain = Color(0xFF1A0E06), grainAlpha = 0.32f, gloss = 0.10f,
        plaqueLight = Color(0xFFF6E0A2), plaqueMid = Color(0xFFD9B466), plaqueDark = Color(0xFF8E6A28),
        plaqueText = Color(0xFF1E140A), plaqueEngrave = Color(0x99FFF3D6),
        lampGlow = Color(0x38FFD58A), edgeGlow = Color.Transparent, vine = Color.Transparent,
        bookendLight = Color(0xFFE6C477), bookendDark = Color(0xFF8E6A28),
        ribbon = Color(0xFF1E2E5A), shadowStrength = 0.58f
    )
    AppVisualTheme.ANSH_STUDY -> ShelfMaterials(
        backTop = Color(0xFF1E2440), backBottom = Color(0xFF131830),
        boardTopLight = Color(0xFF7A4E30), boardTopDark = Color(0xFF5E3A22),
        boardFrontTop = Color(0xFF54321C), boardFrontBottom = Color(0xFF301C0E),
        edgeHighlight = Color(0x99EBC170), grain = Color(0xFF1A0E06), grainAlpha = 0.30f, gloss = 0.07f,
        plaqueLight = Color(0xFFF7DE9E), plaqueMid = Color(0xFFDDB05A), plaqueDark = Color(0xFF946A28),
        plaqueText = Color(0xFF1A1206), plaqueEngrave = Color(0x99FFF1CC),
        lampGlow = Color(0x40F7D894), edgeGlow = Color.Transparent, vine = Color.Transparent,
        bookendLight = Color(0xFFEBC170), bookendDark = Color(0xFF8A4A28),
        ribbon = Color(0xFF24346B), shadowStrength = 0.6f
    )
}

// ---------------------------------------------------------------------------
// Spines: deterministic cloth, size from page count
// ---------------------------------------------------------------------------

private data class SpineLook(
    val cloth: Color,
    val foil: Color,
    val width: Dp,
    val height: Dp,
    val emblem: Int,
    val labelPanel: Boolean
)

private val GENRE_CLOTHS: Map<BookThemeStyle, List<Long>> = mapOf(
    BookThemeStyle.FICTION_MAGIC to listOf(0xFF4B2C6B, 0xFF1F2F5C, 0xFF1E5A48),
    BookThemeStyle.THRILLERS_TWISTS to listOf(0xFF5A1A1E, 0xFF2B2E36, 0xFF7A1F2B),
    BookThemeStyle.EMOTIONAL_HISTORICAL to listOf(0xFF7D3A4A, 0xFF5E1F32, 0xFF2F5D5E),
    BookThemeStyle.LEADERSHIP_MIND to listOf(0xFF1B2B4A, 0xFF24452F, 0xFF8A6420),
    BookThemeStyle.SCIFI_BIG_IDEAS to listOf(0xFF1E3A6E, 0xFF16545C, 0xFF2C2F5A),
    BookThemeStyle.FICTION to listOf(0xFF8A3B1E, 0xFF4F5A2A, 0xFFE3D5B8),
    BookThemeStyle.SELF_HELP to listOf(0xFF4E6B4A, 0xFFA77A22, 0xFF35607A),
    BookThemeStyle.PSYCHOLOGY to listOf(0xFF5A2747, 0xFF3A4652, 0xFF3F2240),
    BookThemeStyle.MENTALISM to listOf(0xFF1C1A1F, 0xFF6E1420, 0xFF3B1F5E)
)

private const val SPINE_MAX_HEIGHT_DP = 164f
private val SHELF_HEADROOM = 40.dp
private val SHELF_BAY_HEIGHT = (SPINE_MAX_HEIGHT_DP).dp + SHELF_HEADROOM
private val SHELF_UPRIGHT = 10.dp
private val SHELF_BOARD_HEIGHT = 32.dp

private fun spineLookFor(book: BookVolume, theme: AppVisualTheme): SpineLook {
    val h = "${book.title.trim().lowercase()}|${book.author.trim().lowercase()}".hashCode() and 0x7FFFFFFF
    val options = GENRE_CLOTHS[book.style] ?: listOf(0xFF1F2F5C)
    var cloth = Color(options[h % options.size])
    val shade = ((h / 7) % 7 - 3) * 0.03f
    cloth = if (shade >= 0f) lerp(cloth, Color.White, shade) else lerp(cloth, Color.Black, -shade)
    cloth = when (theme) {
        AppVisualTheme.VINTAGE_STUDY -> lerp(cloth, Color(0xFF5A3A1E), 0.14f)
        AppVisualTheme.CLEAN_MODERN -> lerp(cloth, Color.White, 0.05f)
        AppVisualTheme.BOTANICAL -> lerp(cloth, Color(0xFF5C7A4A), 0.12f)
        AppVisualTheme.MIDNIGHT -> lerp(cloth, Color(0xFF1B2A44), 0.12f)
        AppVisualTheme.AMOLED_STARS -> lerp(cloth, Color(0xFF0A0D14), 0.16f)
        AppVisualTheme.GRAND_LIBRARY -> lerp(cloth, Color(0xFF4A1E10), 0.14f)
        AppVisualTheme.ENCHANTED_ARCHIVE -> lerp(cloth, Color(0xFF2A1E4A), 0.14f)
        AppVisualTheme.MONSOON_HAVELI -> lerp(cloth, Color(0xFF9A4A1E), 0.10f)
        AppVisualTheme.PARIS_BOOKSHOP -> lerp(cloth, Color(0xFF1F5C43), 0.08f)
        AppVisualTheme.SCRIPTORIUM -> lerp(cloth, Color(0xFF6E4A22), 0.16f)
        AppVisualTheme.ART_DECO_SALON -> lerp(cloth, Color(0xFF0D0D0D), 0.18f)
        AppVisualTheme.CASTLE_LIBRARY -> lerp(cloth, Color(0xFF5A1A24), 0.14f)
        AppVisualTheme.MOUNTAIN_CABIN -> lerp(cloth, Color(0xFF7A3A1A), 0.12f)
        AppVisualTheme.SEASIDE_PORCH -> lerp(cloth, Color(0xFF1F5F8B), 0.10f)
        AppVisualTheme.KYOTO_TEA_ROOM -> lerp(cloth, Color(0xFF4F6B3A), 0.10f)
        AppVisualTheme.NIGHT_TRAIN -> lerp(cloth, Color(0xFF3A2214), 0.14f)
        AppVisualTheme.ANSH_STUDY -> lerp(cloth, Color(0xFF1A2448), 0.14f)
    }
    val lightCloth = cloth.luminance() > 0.42f
    val foil = when {
        lightCloth -> Color(0xFF6E4E16)
        theme == AppVisualTheme.AMOLED_STARS -> Color(0xFFDCE6F5)
        theme == AppVisualTheme.MIDNIGHT -> Color(0xFFF0CF85)
        else -> Color(0xFFE6C985)
    }
    val pages = book.pages.coerceIn(120, 900)
    val width = 24f + (pages - 120) / 780f * 22f
    val height = (SPINE_MAX_HEIGHT_DP - 24f) + ((h / 31) % 25)
    return SpineLook(
        cloth = cloth,
        foil = foil,
        width = width.dp,
        height = height.dp,
        emblem = (h / 13) % 4,
        labelPanel = (h / 17) % 3 == 0
    )
}

private fun authorSurname(author: String): String {
    val first = author.split(",", "&", " and ", ";").firstOrNull()?.trim().orEmpty()
    val surname = first.substringAfterLast(' ').trim()
    return surname.ifBlank { first }.uppercase()
}

private fun lightenC(c: Color, f: Float) = lerp(c, Color.White, f)
private fun darkenC(c: Color, f: Float) = lerp(c, Color.Black, f)

private fun DrawScope.drawSpineCloth(look: SpineLook, pinned: Boolean, ribbon: Color) {
    val w = size.width
    val h = size.height
    val cloth = look.cloth
    val foil = look.foil
    val cr = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx())

    drawRoundRect(
        brush = Brush.horizontalGradient(
            0f to darkenC(cloth, 0.42f),
            0.16f to lightenC(cloth, 0.14f),
            0.42f to cloth,
            0.80f to darkenC(cloth, 0.18f),
            1f to darkenC(cloth, 0.5f)
        ),
        cornerRadius = cr
    )
    // Fine cloth weave
    val weave = Color.Black.copy(alpha = 0.05f)
    var y = 3.dp.toPx()
    while (y < h) {
        drawLine(weave, Offset(0f, y), Offset(w, y), strokeWidth = 0.6f)
        y += 3.dp.toPx()
    }
    drawRect(Color.Black.copy(alpha = 0.22f), size = Size(w, 2.dp.toPx()))
    drawRect(Color.Black.copy(alpha = 0.30f), topLeft = Offset(0f, h - 2.dp.toPx()), size = Size(w, 2.dp.toPx()))

    if (look.labelPanel) {
        val tl = Offset(w * 0.12f, h * 0.115f)
        val sz = Size(w * 0.76f, h * 0.55f)
        drawRect(darkenC(cloth, 0.38f).copy(alpha = 0.9f), topLeft = tl, size = sz)
        drawRect(foil.copy(alpha = 0.7f), topLeft = tl, size = sz, style = Stroke(width = 0.7.dp.toPx()))
    }

    val bandH = 1.2.dp.toPx()
    fun band(yy: Float) {
        drawRect(foil.copy(alpha = 0.9f), topLeft = Offset(w * 0.06f, yy), size = Size(w * 0.88f, bandH))
    }
    band(h * 0.050f)
    band(h * 0.072f)
    band(h * 0.910f)
    band(h * 0.932f)

    val ec = Offset(w / 2f, h * 0.745f)
    val er = min(w * 0.2f, 4.5.dp.toPx())
    when (look.emblem) {
        0 -> {
            val p = Path().apply {
                moveTo(ec.x, ec.y - er)
                lineTo(ec.x + er * 0.7f, ec.y)
                lineTo(ec.x, ec.y + er)
                lineTo(ec.x - er * 0.7f, ec.y)
                close()
            }
            drawPath(p, color = foil)
        }
        1 -> {
            val p = Path().apply {
                moveTo(ec.x, ec.y - er)
                lineTo(ec.x + er * 0.25f, ec.y - er * 0.25f)
                lineTo(ec.x + er, ec.y)
                lineTo(ec.x + er * 0.25f, ec.y + er * 0.25f)
                lineTo(ec.x, ec.y + er)
                lineTo(ec.x - er * 0.25f, ec.y + er * 0.25f)
                lineTo(ec.x - er, ec.y)
                lineTo(ec.x - er * 0.25f, ec.y - er * 0.25f)
                close()
            }
            drawPath(p, color = foil)
        }
        2 -> {
            drawCircle(foil, radius = er * 0.9f, center = ec, style = Stroke(width = 1.dp.toPx()))
            drawCircle(foil, radius = er * 0.3f, center = ec)
        }
        else -> {
            drawCircle(foil, radius = er * 0.32f, center = Offset(ec.x, ec.y - er * 0.7f))
            drawCircle(foil, radius = er * 0.32f, center = Offset(ec.x - er * 0.6f, ec.y + er * 0.35f))
            drawCircle(foil, radius = er * 0.32f, center = Offset(ec.x + er * 0.6f, ec.y + er * 0.35f))
        }
    }

    if (pinned) {
        // Silk ribbon marker peeking out of the head and draping down the spine.
        val rw = min(5.5.dp.toPx(), w * 0.24f)
        val x0 = w * 0.64f - rw / 2f
        val top = -10.dp.toPx()
        val bottom = h * 0.30f
        val notch = rw * 0.7f
        val ribbonPath = Path().apply {
            moveTo(x0, top)
            lineTo(x0 + rw, top)
            lineTo(x0 + rw, bottom)
            lineTo(x0 + rw / 2f, bottom - notch)
            lineTo(x0, bottom)
            close()
        }
        drawPath(ribbonPath, color = Color.Black.copy(alpha = 0.35f))
        drawPath(
            ribbonPath,
            brush = Brush.horizontalGradient(
                listOf(darkenC(ribbon, 0.2f), lightenC(ribbon, 0.3f), ribbon, darkenC(ribbon, 0.3f)),
                startX = x0,
                endX = x0 + rw
            )
        )
        drawRect(Color.Black.copy(alpha = 0.25f), topLeft = Offset(x0, top), size = Size(rw, -top * 0.45f))
    }
}

/** Title or surname set vertically on a spine (reads top to bottom, like an English spine). */
@Composable
private fun SpineVerticalText(
    text: String,
    zoneWidth: Dp,
    zoneHeight: Dp,
    color: Color,
    fontSizeSp: Float,
    maxLines: Int,
    serif: Boolean,
    letterSpacingSp: Float = 0f,
    weight: FontWeight = FontWeight.Normal
) {
    val scale = LocalDensity.current.fontScale.coerceAtLeast(0.5f)
    Box(modifier = Modifier.width(zoneWidth).height(zoneHeight), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .requiredSize(width = zoneHeight, height = zoneWidth)
                .graphicsLayer { rotationZ = 90f },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text,
                color = color,
                fontSize = (fontSizeSp / scale).sp,
                lineHeight = (fontSizeSp * 1.1f / scale).sp,
                fontFamily = if (serif) FontFamily.Serif else FontFamily.Default,
                fontWeight = weight,
                letterSpacing = (letterSpacingSp / scale).sp,
                maxLines = maxLines,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 3.dp)
            )
        }
    }
}

@Composable
private fun LibrarySpine(
    book: BookVolume,
    look: SpineLook,
    ribbon: Color,
    pulled: Boolean,
    lean: Boolean,
    indexInRow: Int,
    appear: () -> Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pull by animateFloatAsState(
        targetValue = if (pulled) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.58f, stiffness = Spring.StiffnessMediumLow),
        label = "spinePull"
    )
    val spineShape = RoundedCornerShape(3.dp)
    val wide = look.width >= 36.dp
    val surname = remember(book.author) { authorSurname(book.author) }
    Box(
        modifier = modifier
            .width(look.width)
            .height(look.height)
            .graphicsLayer {
                val a = appear().coerceIn(0f, 1f)
                val p = pull
                transformOrigin = if (lean) TransformOrigin(0f, 1f) else TransformOrigin(0.5f, 1f)
                rotationZ = if (lean) -5.5f * (1f - p) else 0f
                translationY = -p * 18.dp.toPx()
                translationX = (1f - a) * (36.dp.toPx() + indexInRow.coerceAtMost(8) * 10.dp.toPx())
                alpha = a
                scaleX = 1f + 0.08f * p
                scaleY = 1f + 0.08f * p
                rotationY = -14f * p
                cameraDistance = 14f * density
                shadowElevation = (1.5f + 16f * p).dp.toPx()
                shape = spineShape
                clip = false
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClickLabel = "Pull out ${book.title}",
                onClick = onClick
            )
            .semantics {
                contentDescription = "${book.title} by ${book.author}" +
                    if (book.isPinnedPriority) ", pinned up next" else ""
            }
    ) {
        // v2.6: the current or pinned book carries a silk ribbon that sways with tilt.
        val silk = book.isPinnedPriority || book.isCurrentlyReading()
        Canvas(modifier = Modifier.fillMaxSize()) { drawSpineCloth(look, book.isPinnedPriority && !silk, ribbon) }
        Column(modifier = Modifier.fillMaxSize()) {
            Spacer(Modifier.height(look.height * 0.13f))
            SpineVerticalText(
                text = book.title,
                zoneWidth = look.width,
                zoneHeight = look.height * 0.52f,
                color = look.foil,
                fontSizeSp = if (wide) 10.5f else 10f,
                maxLines = if (wide) 2 else 1,
                serif = true,
                weight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(look.height * 0.17f))
            SpineVerticalText(
                text = surname,
                zoneWidth = look.width,
                zoneHeight = look.height * 0.13f,
                color = look.foil.copy(alpha = 0.85f),
                fontSizeSp = 6.5f,
                maxLines = 1,
                serif = false,
                letterSpacingSp = 0.6f
            )
        }
        if (silk) {
            val rw = (look.width * 0.24f).coerceAtMost(5.5.dp)
            SilkRibbon(
                color = ribbon,
                modifier = Modifier
                    .offset(x = look.width * 0.64f - rw / 2, y = (-10).dp)
                    .width(rw)
                    .height(look.height * 0.30f + 10.dp)
            )
        }
    }
}

@Composable
private fun LibraryBookend(m: ShelfMaterials) {
    Canvas(modifier = Modifier.width(26.dp).height(98.dp)) {
        val w = size.width
        val h = size.height
        val plateW = 7.dp.toPx()
        val px = 5.dp.toPx()
        val brush = Brush.horizontalGradient(listOf(m.bookendLight, m.bookendDark), startX = px, endX = px + plateW)
        drawRoundRect(
            color = Color.Black.copy(alpha = 0.25f),
            topLeft = Offset(px + 2f, 3f),
            size = Size(plateW, h - 3f),
            cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
        )
        drawRoundRect(
            brush = brush,
            topLeft = Offset(px, 0f),
            size = Size(plateW, h),
            cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
        )
        drawRoundRect(
            brush = Brush.verticalGradient(listOf(m.bookendLight, m.bookendDark), startY = h - 6.dp.toPx(), endY = h),
            topLeft = Offset(0f, h - 6.dp.toPx()),
            size = Size(w, 6.dp.toPx()),
            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
        )
        drawCircle(m.bookendDark, radius = 2.2.dp.toPx(), center = Offset(px + plateW / 2f, h * 0.22f))
        drawLine(
            Color.White.copy(alpha = 0.35f),
            Offset(px + 1.5f, 4.dp.toPx()),
            Offset(px + 1.5f, h - 8.dp.toPx()),
            strokeWidth = 1.dp.toPx()
        )
    }
}

// ---------------------------------------------------------------------------
// Shelf carpentry
// ---------------------------------------------------------------------------

private fun DrawScope.drawShelfBack(m: ShelfMaterials) {
    val w = size.width
    val h = size.height
    drawRect(brush = Brush.verticalGradient(listOf(m.backTop, m.backBottom)))
    if (m.lampGlow.alpha > 0f) {
        val c = Offset(w * 0.5f, h * 0.05f)
        drawCircle(
            brush = Brush.radialGradient(listOf(m.lampGlow, Color.Transparent), center = c, radius = w * 0.6f),
            radius = w * 0.6f,
            center = c
        )
    }
    val shadowH = 22.dp.toPx()
    drawRect(
        brush = Brush.verticalGradient(
            listOf(Color.Black.copy(alpha = m.shadowStrength), Color.Transparent),
            startY = 0f,
            endY = shadowH
        ),
        size = Size(w, shadowH)
    )
    val sideW = 34.dp.toPx()
    drawRect(
        brush = Brush.horizontalGradient(listOf(Color.Black.copy(alpha = m.shadowStrength * 0.4f), Color.Transparent), startX = 0f, endX = sideW),
        size = Size(sideW, h)
    )
    drawRect(
        brush = Brush.horizontalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = m.shadowStrength * 0.4f)), startX = w - sideW, endX = w),
        topLeft = Offset(w - sideW, 0f),
        size = Size(sideW, h)
    )
}

private fun DrawScope.drawShelfUprights(m: ShelfMaterials) {
    val w = size.width
    val h = size.height
    val uw = SHELF_UPRIGHT.toPx()
    drawRect(
        brush = Brush.horizontalGradient(listOf(m.boardFrontBottom, m.boardFrontTop, darkenC(m.boardFrontTop, 0.2f)), startX = 0f, endX = uw),
        size = Size(uw, h)
    )
    drawRect(
        brush = Brush.horizontalGradient(listOf(darkenC(m.boardFrontTop, 0.2f), m.boardFrontTop, m.boardFrontBottom), startX = w - uw, endX = w),
        topLeft = Offset(w - uw, 0f),
        size = Size(uw, h)
    )
    drawLine(m.edgeHighlight.copy(alpha = m.edgeHighlight.alpha * 0.6f), Offset(uw - 1f, 0f), Offset(uw - 1f, h), strokeWidth = 1f)
    drawLine(m.edgeHighlight.copy(alpha = m.edgeHighlight.alpha * 0.6f), Offset(w - uw + 1f, 0f), Offset(w - uw + 1f, h), strokeWidth = 1f)
    if (m.edgeGlow.alpha > 0f) {
        drawLine(m.edgeGlow.copy(alpha = 0.35f), Offset(uw, 0f), Offset(uw, h), strokeWidth = 2.dp.toPx())
        drawLine(m.edgeGlow.copy(alpha = 0.35f), Offset(w - uw, 0f), Offset(w - uw, h), strokeWidth = 2.dp.toPx())
    }
}

private fun DrawScope.drawShelfBoard(m: ShelfMaterials, withVine: Boolean) {
    val w = size.width
    val h = size.height
    val topH = 6.dp.toPx()
    val frontBottom = 25.dp.toPx()
    drawRect(brush = Brush.verticalGradient(listOf(m.boardTopDark, m.boardTopLight), startY = 0f, endY = topH), size = Size(w, topH))
    drawRect(
        brush = Brush.verticalGradient(listOf(m.boardFrontTop, m.boardFrontBottom), startY = topH, endY = frontBottom),
        topLeft = Offset(0f, topH),
        size = Size(w, frontBottom - topH)
    )
    if (m.grainAlpha > 0f) {
        val step = 5.dp.toPx()
        for (k in 0 until 4) {
            val y0 = topH + (frontBottom - topH) * (0.18f + 0.2f * k)
            val path = Path()
            var x = 0f
            path.moveTo(0f, y0)
            while (x <= w) {
                x += step
                val yy = y0 + sin(x / w * (5f + k * 2f) + k * 1.3f) * 1.2.dp.toPx()
                path.lineTo(x, yy)
            }
            drawPath(path, color = m.grain.copy(alpha = m.grainAlpha * (if (k % 2 == 0) 1f else 0.6f)), style = Stroke(width = 0.8.dp.toPx()))
        }
    }
    if (m.gloss > 0f) {
        drawRect(
            brush = Brush.verticalGradient(
                listOf(Color.White.copy(alpha = m.gloss), Color.Transparent),
                startY = topH,
                endY = topH + (frontBottom - topH) * 0.55f
            ),
            topLeft = Offset(0f, topH),
            size = Size(w, (frontBottom - topH) * 0.55f)
        )
    }
    if (m.edgeGlow.alpha > 0f) {
        drawLine(m.edgeGlow.copy(alpha = 0.10f), Offset(0f, topH), Offset(w, topH), strokeWidth = 7.dp.toPx())
        drawLine(m.edgeGlow.copy(alpha = 0.22f), Offset(0f, topH), Offset(w, topH), strokeWidth = 3.dp.toPx())
    }
    drawLine(m.edgeHighlight, Offset(0f, topH), Offset(w, topH), strokeWidth = 1.dp.toPx())
    drawLine(Color.Black.copy(alpha = 0.3f), Offset(0f, frontBottom), Offset(w, frontBottom), strokeWidth = 1f)
    drawRect(
        brush = Brush.verticalGradient(
            listOf(Color.Black.copy(alpha = m.shadowStrength * 0.7f), Color.Transparent),
            startY = frontBottom,
            endY = h
        ),
        topLeft = Offset(0f, frontBottom),
        size = Size(w, h - frontBottom)
    )
    if (withVine && m.vine.alpha > 0f) {
        drawVine(m.vine, startX = 6.dp.toPx(), y = topH + 3.dp.toPx(), length = w * 0.22f)
        drawVine(m.vine, startX = w - w * 0.16f, y = topH + 4.dp.toPx(), length = w * 0.14f)
    }
}

private fun DrawScope.drawVine(color: Color, startX: Float, y: Float, length: Float) {
    if (length <= 0f) return
    val stem = Path()
    stem.moveTo(startX, y)
    val segments = 12
    for (i in 1..segments) {
        val x = startX + length * i / segments
        stem.lineTo(x, y + sin(i * 0.9f) * 3.dp.toPx() + i * 0.35f)
    }
    drawPath(stem, color = color.copy(alpha = 0.75f), style = Stroke(width = 1.2.dp.toPx()))
    val leafW = 7.dp.toPx()
    val leafH = 3.5.dp.toPx()
    for (i in 1..segments step 2) {
        val x = startX + length * i / segments
        val yy = y + sin(i * 0.9f) * 3.dp.toPx() + i * 0.35f
        val angle = if (i % 4 == 1) 35f else -35f
        rotate(degrees = angle, pivot = Offset(x, yy)) {
            drawOval(
                color = lerp(color, Color.White, if (i % 4 == 1) 0.15f else 0f).copy(alpha = 0.85f),
                topLeft = Offset(x, yy - leafH / 2f),
                size = Size(leafW, leafH)
            )
        }
    }
    // A trailing tendril hanging over the board edge
    val tx = startX + length * 0.55f
    val tendril = Path()
    tendril.moveTo(tx, y)
    tendril.cubicTo(tx + 4.dp.toPx(), y + 8.dp.toPx(), tx - 3.dp.toPx(), y + 14.dp.toPx(), tx + 2.dp.toPx(), y + 22.dp.toPx())
    drawPath(tendril, color = color.copy(alpha = 0.6f), style = Stroke(width = 1.dp.toPx()))
    drawOval(color.copy(alpha = 0.8f), topLeft = Offset(tx - 1.dp.toPx(), y + 20.dp.toPx()), size = Size(leafW * 0.8f, leafH))
}

@Composable
private fun ShelfBay(
    m: ShelfMaterials,
    modifier: Modifier = Modifier,
    height: Dp = SHELF_BAY_HEIGHT,
    content: @Composable BoxScope.() -> Unit
) {
    Box(modifier = modifier.fillMaxWidth().height(height)) {
        Canvas(modifier = Modifier.matchParentSize()) { drawShelfBack(m) }
        Box(modifier = Modifier.fillMaxSize().padding(horizontal = SHELF_UPRIGHT), content = content)
        Canvas(modifier = Modifier.matchParentSize()) { drawShelfUprights(m) }
    }
}

@Composable
private fun ShelfBoard(
    m: ShelfMaterials,
    modifier: Modifier = Modifier,
    withVine: Boolean = true,
    plaque: (@Composable () -> Unit)? = null
) {
    Box(modifier = modifier.fillMaxWidth().height(SHELF_BOARD_HEIGHT)) {
        Canvas(modifier = Modifier.matchParentSize()) { drawShelfBoard(m, withVine) }
        if (plaque != null) {
            Box(modifier = Modifier.align(Alignment.TopCenter)) { plaque() }
        }
    }
}

@Composable
private fun EngravedPlaque(
    title: String,
    emoji: String,
    count: Int?,
    m: ShelfMaterials,
    onClickLabel: String?,
    onClick: (() -> Unit)?
) {
    val shape = RoundedCornerShape(4.dp)
    val scale = LocalDensity.current.fontScale.coerceAtLeast(0.5f)
    val base = Modifier.widthIn(max = 300.dp)
    val tappable = if (onClick != null) {
        base
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClickLabel = onClickLabel, onClick = onClick)
    } else {
        base
    }
    Box(
        modifier = tappable
            .padding(horizontal = 10.dp)
            .padding(top = 4.dp, bottom = 6.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = "$title shelf" + (if (count != null) ", $count books" else "")
            }
    ) {
        Row(
            modifier = Modifier
                .shadow(3.dp, shape)
                .clip(shape)
                .background(Brush.verticalGradient(listOf(m.plaqueLight, m.plaqueMid, m.plaqueDark)))
                .border(0.8.dp, darkenC(m.plaqueDark, 0.15f), shape)
                .padding(horizontal = 7.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(3.dp).clip(CircleShape).background(darkenC(m.plaqueDark, 0.2f)))
            Spacer(Modifier.width(6.dp))
            Text(emoji, fontSize = (9f / scale).sp, lineHeight = (11f / scale).sp, maxLines = 1)
            Spacer(Modifier.width(4.dp))
            Text(
                title.uppercase(),
                fontSize = (8.5f / scale).sp,
                lineHeight = (11f / scale).sp,
                letterSpacing = (1.3f / scale).sp,
                fontWeight = FontWeight.Bold,
                color = m.plaqueText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (count != null) {
                Text(
                    "  ·  $count",
                    fontSize = (8.5f / scale).sp,
                    lineHeight = (11f / scale).sp,
                    fontWeight = FontWeight.Bold,
                    color = m.plaqueText.copy(alpha = 0.8f),
                    maxLines = 1
                )
            }
            Spacer(Modifier.width(6.dp))
            Box(Modifier.size(3.dp).clip(CircleShape).background(darkenC(m.plaqueDark, 0.2f)))
        }
    }
}

// ---------------------------------------------------------------------------
// The tab
// ---------------------------------------------------------------------------

private class LastValueHolder<T> {
    var value: T? = null
}

@Composable
private fun <T : Any> rememberLastNonNull(current: T?): T? {
    val holder = remember { LastValueHolder<T>() }
    if (current != null) holder.value = current
    return holder.value
}

/**
 * Bookshelf / Want-to-Read tab: a curated library. Default view is a theme-crafted bookcase whose
 * spines pull out into a detail sheet; a list view keeps the classic cards. Same filters and sort apply to both.
 */
@Composable
fun WantToReadShelfTab(
    palette: ThemePalette,
    visualTheme: AppVisualTheme,
    isUnfolded: Boolean,
    wantBooks: List<BookVolume>,
    liveDna: ReadingDnaSnapshot,
    curate: LibraryCurateState,
    onTogglePinPriority: (String) -> Unit,
    onMarkFinishedAndRate: (BookVolume) -> Unit,
    onRemoveFromWant: (String) -> Unit,
    onOpenInPlayBooks: (BookVolume) -> Unit,
    readingPace: ReadingPace = ReadingPace(ReadingDeskLogic.DEFAULT_PAGES_PER_HOUR, false),
    readDays: Set<Long> = emptySet(),
    deskOpen: Boolean = false,
    onSetDeskOpen: (Boolean) -> Unit = {},
    onStartReading: (String) -> Unit = {},
    onStopReading: (String) -> Unit = {},
    onUpdatePage: (String, Int) -> Unit = { _, _ -> },
    onSaveHighlight: (String, BookHighlight) -> Unit = { _, _ -> },
    onDeleteHighlight: (String, String) -> Unit = { _, _ -> }
) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val materials = remember(visualTheme) { shelfMaterialsFor(visualTheme) }
    // v3.4: a phone held sideways moves the header / desk / curate chrome into a left rail so the bookcase keeps
    // the full height, and the pulled book slides in from the right instead of taking a permanent third of the width.
    val screen = LocalScreenShape.current
    val railLayout = screen.isShortLandscape
    val twoPane = isUnfolded && !railLayout

    val genres = curate.genres
    val paces = curate.paces
    val moods = curate.moods
    val lengths = curate.lengths
    val sort = curate.sort
    val arrangement = curate.arrangement

    val curated = remember(wantBooks, genres, paces, moods, lengths, sort, liveDna) {
        // The bookcase and list key their items by book id: a duplicated id (e.g. a merge of two backups)
        // must never reach them, or the lazy lists crash on the repeated key.
        sortLibraryBooks(
            wantBooks.distinctBy { it.id }.filter { libraryMatches(it, genres, paces, moods, lengths) },
            sort,
            liveDna
        )
    }
    val shelves = remember(curated, arrangement) { groupLibraryShelves(curated, arrangement) }
    val focusedGroup = curate.focusedShelfKey?.let { k -> shelves.firstOrNull { it.key == k } }

    var panelOpen by remember { mutableStateOf(false) }
    var pulledId by remember { mutableStateOf<String?>(null) }
    var detailId by remember { mutableStateOf<String?>(null) }
    val detailBook = detailId?.let { id -> wantBooks.firstOrNull { it.id == id } }
    val revealedShelves = remember { HashSet<String>() }
    val readingBooks = remember(wantBooks) {
        wantBooks.filter { it.isCurrentlyReading() }.sortedByDescending { maxOf(it.lastReadAt, it.readingStartedAt) }
    }
    val caseListState = rememberLazyListState()
    val cardListState = rememberLazyListState()

    LaunchedEffect(detailId, detailBook) {
        if (detailId != null && detailBook == null) {
            detailId = null
            pulledId = null
        }
    }
    LaunchedEffect(curate.focusedShelfKey, focusedGroup) {
        if (curate.focusedShelfKey != null && focusedGroup == null) curate.focusedShelfKey = null
    }

    fun closeBook() {
        detailId = null
        scope.launch {
            delay(150L)
            if (detailId == null) pulledId = null
        }
    }

    fun openBook(book: BookVolume, fromSpine: Boolean) {
        if (detailId == book.id) {
            closeBook()
            return
        }
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        pulledId = book.id
        if (!fromSpine) {
            detailId = book.id
            return
        }
        scope.launch {
            delay(if (isUnfolded) 170L else 260L)
            if (pulledId == book.id) detailId = book.id
        }
    }

    BackHandler(enabled = curate.focusedShelfKey != null) { curate.focusedShelfKey = null }
    BackHandler(enabled = panelOpen) { panelOpen = false }
    // v3.1 predictive back (PredictiveBack.kt): the book sheet and the desk follow the back gesture.
    val detailBack = rememberPredictiveBackPreviewState()
    val deskBack = rememberPredictiveBackPreviewState()
    PredictiveBackPreviewHandler(state = detailBack, enabled = detailId != null) { closeBook() }
    PredictiveBackPreviewHandler(state = deskBack, enabled = deskOpen) { onSetDeskOpen(false) }

    if (wantBooks.isEmpty()) {
        LibraryEmptyState(
            palette = palette,
            m = materials,
            plaque = "Empty shelf",
            heading = "Your shelf is waiting.",
            body = "Swipe right (Want to Read) on any book in the deck, For You or Matchmaker to place it here.",
            actionLabel = null,
            onAction = null
        )
        return
    }

    val detailActions = LibraryDetailActions(
        onClose = { closeBook() },
        onTogglePin = { b ->
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            onTogglePinPriority(b.id)
        },
        onFinished = { b ->
            closeBook()
            onMarkFinishedAndRate(b)
        },
        onRemove = { b ->
            closeBook()
            onRemoveFromWant(b.id)
        },
        onPlayBooks = { b -> onOpenInPlayBooks(b) },
        onStartReading = { b ->
            closeBook()
            onStartReading(b.id)
            onSetDeskOpen(true)
        },
        onOpenDesk = {
            closeBook()
            onSetDeskOpen(true)
        },
        onSaveHighlight = { b, h -> onSaveHighlight(b.id, h) },
        onDeleteHighlight = { b, id -> onDeleteHighlight(b.id, id) }
    )

    val pinnedCount = wantBooks.count { it.isPinnedPriority }
    val deskStrip: @Composable (Modifier) -> Unit = { stripModifier ->
        if (readingBooks.isNotEmpty()) {
            ReadingDeskStrip(
                palette = palette,
                visualTheme = visualTheme,
                books = readingBooks,
                onOpen = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSetDeskOpen(true)
                },
                modifier = stripModifier
            )
        }
    }
    val curateBar: @Composable (Boolean) -> Unit = { stacked ->
        LibraryCurateBar(
            palette = palette,
            activeCount = curate.activeFilterCount,
            shownCount = curated.size,
            totalCount = wantBooks.size,
            panelOpen = panelOpen,
            onTogglePanel = { panelOpen = !panelOpen },
            showList = curate.showList,
            onSetShowList = { list ->
                curate.showList = list
                panelOpen = false
            },
            stacked = stacked
        )
    }
    val bookcaseRegion: @Composable (Modifier) -> Unit = { regionModifier ->
        BoxWithConstraints(modifier = regionModifier) {
            val panelMax = maxHeight * 0.94f
            val modeKey = when {
                curated.isEmpty() -> "empty"
                curate.showList -> "list"
                focusedGroup != null -> "focus:${focusedGroup.key}"
                else -> "case"
            }
            Crossfade(targetState = modeKey, animationSpec = tween(320), label = "libraryMode") { mode ->
                // Each slot renders only from its own mode, so a fading-out slot never becomes a second bookcase.
                val groupForMode = if (mode.startsWith("focus:")) {
                    rememberLastNonNull(shelves.firstOrNull { "focus:${it.key}" == mode })
                } else {
                    null
                }
                when {
                    mode == "empty" -> LibraryEmptyState(
                        palette = palette,
                        m = materials,
                        plaque = "No matches",
                        heading = "No books on this shelf yet",
                        body = "None of your saved books match these filters. Loosen the curate options to bring them back.",
                        actionLabel = "Clear filters",
                        onAction = { curate.clearFilters() }
                    )
                    mode == "list" -> LibraryListView(
                        palette = palette,
                        books = curated,
                        listState = cardListState,
                        onOpenDetail = { openBook(it, fromSpine = false) },
                        onTogglePinPriority = onTogglePinPriority,
                        onMarkFinishedAndRate = onMarkFinishedAndRate,
                        onRemoveFromWant = onRemoveFromWant,
                        onOpenInPlayBooks = onOpenInPlayBooks
                    )
                    groupForMode != null -> FocusedShelfView(
                        group = groupForMode,
                        palette = palette,
                        m = materials,
                        visualTheme = visualTheme,
                        pulledId = pulledId,
                        onSpineTap = { openBook(it, fromSpine = true) },
                        onBack = { curate.focusedShelfKey = null }
                    )
                    mode == "case" -> BookcaseView(
                        shelves = shelves,
                        palette = palette,
                        m = materials,
                        visualTheme = visualTheme,
                        arrangement = arrangement,
                        listState = caseListState,
                        revealed = revealedShelves,
                        pulledId = pulledId,
                        hasPinned = curated.any { it.isPinnedPriority },
                        onSpineTap = { openBook(it, fromSpine = true) },
                        onPlaqueTap = { group ->
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            curate.focusedShelfKey = group.key
                        }
                    )
                    else -> Box(modifier = Modifier.fillMaxSize())
                }
            }

            androidx.compose.animation.AnimatedVisibility(
                visible = panelOpen,
                enter = fadeIn(tween(200)),
                exit = fadeOut(tween(200))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = if (palette.isDarkTheme) 0.45f else 0.22f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClickLabel = "Close curate panel"
                        ) { panelOpen = false }
                )
            }
            androidx.compose.animation.AnimatedVisibility(
                visible = panelOpen,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(horizontal = 10.dp),
                enter = expandVertically(
                    expandFrom = Alignment.Top,
                    animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)
                ) + fadeIn(),
                exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut()
            ) {
                LibraryCuratePanel(
                    palette = palette,
                    curate = curate,
                    shownCount = curated.size,
                    totalCount = wantBooks.size,
                    onDone = { panelOpen = false },
                    modifier = Modifier
                        .widthIn(max = 720.dp)
                        .fillMaxWidth()
                        .heightIn(max = panelMax)
                )
            }
        }
    }
    val mainPane: @Composable (Modifier) -> Unit = { paneModifier ->
        if (railLayout) {
            Row(modifier = paneModifier) {
                Column(
                    modifier = Modifier
                        .width(228.dp)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = 12.dp)
                ) {
                    LibraryHeader(palette = palette, total = wantBooks.size, pinned = pinnedCount, compact = true)
                    deskStrip(Modifier.padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 2.dp))
                    curateBar(true)
                }
                bookcaseRegion(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
            }
        } else {
            Column(modifier = paneModifier) {
                LibraryHeader(palette = palette, total = wantBooks.size, pinned = pinnedCount)
                deskStrip(Modifier.padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 2.dp))
                curateBar(false)
                bookcaseRegion(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (twoPane) {
            Row(modifier = Modifier.fillMaxSize()) {
                mainPane(
                    Modifier
                        .weight(0.6f)
                        .fillMaxHeight()
                )
                Box(
                    modifier = Modifier
                        .weight(0.4f)
                        .fillMaxHeight()
                        .padding(start = 4.dp, end = 16.dp, top = 14.dp, bottom = 12.dp)
                ) {
                    Crossfade(targetState = detailBook?.id, animationSpec = tween(280), label = "libraryDetailPane") { id ->
                        val b = id?.let { i -> wantBooks.firstOrNull { it.id == i } }
                        if (b == null) {
                            LibraryReadingTablePlaceholder(
                                palette = palette,
                                books = wantBooks,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            LibraryBookDetail(
                                book = b,
                                palette = palette,
                                liveDna = liveDna,
                                asSheet = false,
                                actions = detailActions,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .predictiveBackPreview(detailBack)
                            )
                        }
                    }
                }
            }
        } else if (railLayout) {
            val sideWidth = (screen.widthDp * 0.48f).coerceIn(300f, 460f).dp
            Box(modifier = Modifier.fillMaxSize()) {
                mainPane(Modifier.fillMaxSize())
                androidx.compose.animation.AnimatedVisibility(
                    visible = detailBook != null,
                    enter = fadeIn(tween(220)),
                    exit = fadeOut(tween(220))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = if (palette.isDarkTheme) 0.5f else 0.3f))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClickLabel = "Put the book back"
                            ) { closeBook() }
                    )
                }
                androidx.compose.animation.AnimatedVisibility(
                    visible = detailBook != null,
                    modifier = Modifier.align(Alignment.CenterEnd),
                    enter = slideInHorizontally(
                        animationSpec = spring(dampingRatio = 0.88f, stiffness = Spring.StiffnessMediumLow),
                        initialOffsetX = { it }
                    ) + fadeIn(tween(160)),
                    exit = slideOutHorizontally(animationSpec = tween(240), targetOffsetX = { it }) + fadeOut(tween(240))
                ) {
                    val shown = rememberLastNonNull(detailBook)
                    if (shown != null) {
                        LibraryBookDetail(
                            book = shown,
                            palette = palette,
                            liveDna = liveDna,
                            asSheet = false,
                            actions = detailActions,
                            modifier = Modifier
                                .width(sideWidth)
                                .fillMaxHeight()
                                .padding(start = 4.dp, end = 10.dp, top = 8.dp, bottom = 8.dp)
                                .predictiveBackPreview(detailBack, androidx.compose.ui.graphics.TransformOrigin(1f, 0.5f))
                        )
                    }
                }
            }
        } else {
            Box(modifier = Modifier.fillMaxSize()) {
                mainPane(Modifier.fillMaxSize())
                androidx.compose.animation.AnimatedVisibility(
                    visible = detailBook != null,
                    enter = fadeIn(tween(220)),
                    exit = fadeOut(tween(220))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = if (palette.isDarkTheme) 0.55f else 0.35f))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClickLabel = "Put the book back"
                            ) { closeBook() }
                    )
                }
                androidx.compose.animation.AnimatedVisibility(
                    visible = detailBook != null,
                    modifier = Modifier.align(Alignment.BottomCenter),
                    enter = slideInVertically(
                        animationSpec = spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow),
                        initialOffsetY = { it }
                    ) + fadeIn(tween(160)),
                    exit = slideOutVertically(animationSpec = tween(240), targetOffsetY = { it }) + fadeOut(tween(240))
                ) {
                    val shown = rememberLastNonNull(detailBook)
                    if (shown != null) {
                        LibraryBookDetail(
                            book = shown,
                            palette = palette,
                            liveDna = liveDna,
                            asSheet = true,
                            actions = detailActions,
                            modifier = Modifier
                                .widthIn(max = 640.dp)
                                .fillMaxWidth()
                                .fillMaxHeight(0.88f)
                                .predictiveBackPreview(detailBack, androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f))
                        )
                    }
                }
            }
        }

        // The reading desk slides over the bookcase; Back or ✕ puts it away.
        androidx.compose.animation.AnimatedVisibility(
            visible = deskOpen && readingBooks.isNotEmpty(),
            enter = slideInVertically(
                animationSpec = spring(dampingRatio = 0.88f, stiffness = Spring.StiffnessMediumLow),
                initialOffsetY = { -it / 3 }
            ) + fadeIn(tween(220)),
            exit = slideOutVertically(animationSpec = tween(240), targetOffsetY = { -it / 3 }) + fadeOut(tween(200))
        ) {
            ReadingDeskPanel(
                palette = palette,
                visualTheme = visualTheme,
                books = readingBooks,
                pace = readingPace,
                readDays = readDays,
                onClose = { onSetDeskOpen(false) },
                onUpdatePage = onUpdatePage,
                onFinished = { b -> onMarkFinishedAndRate(b) },
                onStopReading = onStopReading,
                onSaveHighlight = onSaveHighlight,
                onDeleteHighlight = onDeleteHighlight,
                modifier = Modifier.predictiveBackPreview(deskBack, androidx.compose.ui.graphics.TransformOrigin(0.5f, 0f))
            )
        }
    }
}

private class LibraryDetailActions(
    val onClose: () -> Unit,
    val onTogglePin: (BookVolume) -> Unit,
    val onFinished: (BookVolume) -> Unit,
    val onRemove: (BookVolume) -> Unit,
    val onPlayBooks: (BookVolume) -> Unit,
    val onStartReading: (BookVolume) -> Unit,
    val onOpenDesk: () -> Unit,
    val onSaveHighlight: (BookVolume, BookHighlight) -> Unit,
    val onDeleteHighlight: (BookVolume, String) -> Unit
)

@Composable
private fun LibraryHeader(palette: ThemePalette, total: Int, pinned: Int, compact: Boolean = false) {
    if (compact) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            SerifHeading("Up next on your shelves", palette, fontSize = 18, maxLines = 2)
            Text(
                if (pinned > 0) "$total saved · $pinned pinned" else "$total saved",
                fontSize = 11.sp,
                color = palette.secondaryText,
                maxLines = 1
            )
        }
        return
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 2.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            SectionLabel("Your library / Want to read", palette)
            SerifHeading("Up next on your shelves", palette, fontSize = 22, maxLines = 1)
        }
        Text(
            if (pinned > 0) "$total saved · $pinned pinned" else "$total saved",
            fontSize = 11.sp,
            color = palette.secondaryText,
            maxLines = 1
        )
    }
}

@Composable
private fun LibraryCurateBar(
    palette: ThemePalette,
    activeCount: Int,
    shownCount: Int,
    totalCount: Int,
    panelOpen: Boolean,
    onTogglePanel: () -> Unit,
    showList: Boolean,
    onSetShowList: (Boolean) -> Unit,
    stacked: Boolean = false
) {
    val pill = RoundedCornerShape(50)
    val engaged = panelOpen || activeCount > 0
    val countLabel = if (shownCount == totalCount) "$totalCount books" else "$shownCount of $totalCount books"
    val curatePill: @Composable () -> Unit = {
        Row(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(pill)
                .background(if (engaged) palette.accentGold.copy(alpha = if (palette.isDarkTheme) 0.18f else 0.12f) else palette.cardSurface)
                .border(1.dp, if (engaged) palette.accentGold else palette.hairline(0.45f), pill)
                .clickable(
                    role = Role.Button,
                    onClickLabel = if (panelOpen) "Close curate panel" else "Open curate panel",
                    onClick = onTogglePanel
                )
                .padding(start = 12.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.Tune, contentDescription = null, tint = palette.accentGold, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Curate", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryText, maxLines = 1)
            if (activeCount > 0) {
                Spacer(Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(palette.goldButtonStart, palette.goldButtonEnd))),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        activeCount.coerceAtMost(99).toString(),
                        fontSize = 9.sp,
                        lineHeight = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.onAccent,
                        maxLines = 1
                    )
                }
            }
            Spacer(Modifier.width(4.dp))
            Icon(
                if (panelOpen) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = palette.secondaryText,
                modifier = Modifier.size(16.dp)
            )
        }
    }
    if (stacked) {
        // v3.4 short-landscape rail: pill, count and view toggle stacked in the left column.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            curatePill()
            Text(countLabel, fontSize = 11.sp, color = palette.secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
            LibraryViewToggle(palette = palette, showList = showList, onSetShowList = onSetShowList)
        }
        return
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        curatePill()
        Spacer(Modifier.width(10.dp))
        Text(
            countLabel,
            fontSize = 11.sp,
            color = palette.secondaryText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        LibraryViewToggle(palette = palette, showList = showList, onSetShowList = onSetShowList)
    }
}

@Composable
private fun LibraryViewToggle(palette: ThemePalette, showList: Boolean, onSetShowList: (Boolean) -> Unit) {
    val pill = RoundedCornerShape(50)
    Row(
        modifier = Modifier
            .clip(pill)
            .background(palette.cardSurface)
            .border(1.dp, palette.hairline(0.45f), pill)
            .padding(3.dp)
    ) {
        LibraryToggleSegment(palette, Icons.Rounded.LocalLibrary, "Bookcase view", selected = !showList) { onSetShowList(false) }
        LibraryToggleSegment(palette, Icons.Rounded.ViewAgenda, "List view", selected = showList) { onSetShowList(true) }
    }
}

@Composable
private fun LibraryToggleSegment(
    palette: ThemePalette,
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val bg by animateColorAsState(if (selected) palette.goldButtonEnd else Color.Transparent, tween(220), label = "segBg")
    val tint by animateColorAsState(if (selected) palette.onAccent else palette.secondaryText, tween(220), label = "segTint")
    Box(
        modifier = Modifier
            // v3.6.4: 48 x 42 inside the 3dp frame, so each half is a full 48dp touch target.
            .size(width = 48.dp, height = 42.dp)
            .clip(RoundedCornerShape(50))
            .background(bg)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun EngravedChip(
    label: String,
    selected: Boolean,
    palette: ThemePalette,
    singleChoice: Boolean,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(50)
    val goldBrush = remember(palette) { Brush.verticalGradient(listOf(palette.goldButtonStart, palette.goldButtonEnd)) }
    val base = Modifier
        .minimumInteractiveComponentSize()
        .clip(shape)
        .then(if (selected) Modifier.background(goldBrush) else Modifier.background(palette.cardSurface))
        .border(
            1.dp,
            if (selected) palette.accentHighlight.copy(alpha = 0.8f) else palette.hairline(0.4f),
            shape
        )
    val interactive = if (singleChoice) {
        base.selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
    } else {
        base.toggleable(value = selected, role = Role.Checkbox, onValueChange = { onClick() })
    }
    Row(
        modifier = interactive.padding(horizontal = 13.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (selected) {
            Icon(Icons.Rounded.Check, contentDescription = null, tint = palette.onAccent, modifier = Modifier.size(12.dp))
            Spacer(Modifier.width(4.dp))
        }
        Text(
            label,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) palette.onAccent else palette.primaryText.copy(alpha = 0.9f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun CurateSection(title: String, palette: ThemePalette, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        SectionLabel(title, palette)
        WrapRow(horizontalSpacing = 6.dp, verticalSpacing = 6.dp) { content() }
    }
}

@Composable
private fun LibraryCuratePanel(
    palette: ThemePalette,
    curate: LibraryCurateState,
    shownCount: Int,
    totalCount: Int,
    onDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp, topStart = 8.dp, topEnd = 8.dp)
    Column(
        modifier = modifier
            .shadow(18.dp, shape)
            .clip(shape)
            .background(palette.elevatedSurface)
            .border(1.dp, palette.hairline(0.5f), shape)
    ) {
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            CurateSection("Arrange shelves by", palette) {
                LibraryArrangement.entries.forEach { a ->
                    EngravedChip(a.label, curate.arrangement == a, palette, singleChoice = true) {
                        curate.arrangement = a
                        curate.focusedShelfKey = null
                    }
                }
            }
            CurateSection("Sort", palette) {
                LibrarySort.entries.forEach { s ->
                    EngravedChip(s.label, curate.sort == s, palette, singleChoice = true) { curate.sort = s }
                }
            }
            CurateSection("Genre", palette) {
                BookThemeStyle.entries.forEach { st ->
                    EngravedChip("${st.emoji} ${st.label}", st in curate.genres, palette, singleChoice = false) {
                        curate.genres = curate.genres.toggled(st)
                    }
                }
            }
            CurateSection("Pace", palette) {
                LIBRARY_PACES.forEach { p ->
                    EngravedChip("${paceEmoji(p)} ${p.label}", p in curate.paces, palette, singleChoice = false) {
                        curate.paces = curate.paces.toggled(p)
                    }
                }
            }
            CurateSection("Mood", palette) {
                LIBRARY_MOODS.forEach { m ->
                    EngravedChip("${moodEmoji(m)} ${m.label}", m in curate.moods, palette, singleChoice = false) {
                        curate.moods = curate.moods.toggled(m)
                    }
                }
            }
            CurateSection("Length", palette) {
                LibraryLength.entries.forEach { len ->
                    EngravedChip("${len.emoji} ${len.label} · ${len.detail}", len in curate.lengths, palette, singleChoice = false) {
                        curate.lengths = curate.lengths.toggled(len)
                    }
                }
            }
        }
        HorizontalDivider(color = palette.hairline(0.25f))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "$shownCount of $totalCount books",
                    fontFamily = FontFamily.Serif,
                    fontSize = 16.sp,
                    color = palette.primaryText,
                    maxLines = 1
                )
                Text(
                    when (curate.activeFilterCount) {
                        0 -> "Showing every saved book"
                        1 -> "1 filter active"
                        else -> "${curate.activeFilterCount} filters active"
                    },
                    fontSize = 10.sp,
                    color = palette.secondaryText,
                    maxLines = 1
                )
            }
            TextButton(onClick = { curate.clearFilters() }, enabled = curate.activeFilterCount > 0) {
                Text(
                    "Clear all",
                    fontSize = 12.sp,
                    color = if (curate.activeFilterCount > 0) palette.accentGold else palette.secondaryText.copy(alpha = 0.5f)
                )
            }
            GoldButton(text = "Done", onClick = onDone, palette = palette, height = 38.dp, fontSize = 12)
        }
    }
}

// ---------------------------------------------------------------------------
// Bookcase views
// ---------------------------------------------------------------------------

@Composable
private fun BookcaseView(
    shelves: List<LibraryShelfGroup>,
    palette: ThemePalette,
    m: ShelfMaterials,
    visualTheme: AppVisualTheme,
    arrangement: LibraryArrangement,
    listState: androidx.compose.foundation.lazy.LazyListState,
    revealed: MutableSet<String>,
    pulledId: String?,
    hasPinned: Boolean,
    onSpineTap: (BookVolume) -> Unit,
    onPlaqueTap: (LibraryShelfGroup) -> Unit
) {
    val calmMotion = LocalRoomEffects.current.calmMotion
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 2.dp, bottom = 28.dp)
    ) {
        item(key = "caption") {
            val extra = buildString {
                if (hasPinned) append(" · ribbon = pinned up next")
                if (arrangement == LibraryArrangement.MOOD) append(" · a book can sit on more than one mood shelf")
            }
            Text(
                "Tap a spine to pull a book out · tap a plaque to open that shelf$extra",
                fontSize = 11.sp,
                lineHeight = 15.sp,
                fontStyle = FontStyle.Italic,
                color = palette.secondaryText,
                modifier = Modifier.padding(start = 6.dp, end = 6.dp, bottom = 8.dp)
            )
        }
        item(key = "cornice") {
            ShelfBoard(m = m, withVine = false, modifier = Modifier.clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp)))
        }
        itemsIndexed(shelves, key = { _, g -> "shelf_${g.key}" }) { index, group ->
            val firstTime = remember(group.key) { revealed.add(group.key) }
            val appear = remember(group.key) { Animatable(if (firstTime && !calmMotion) 0f else 1f) }
            LaunchedEffect(group.key) {
                if (appear.value < 1f) {
                    delay(index.coerceAtMost(6) * 80L)
                    appear.animateTo(1f, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessLow))
                }
            }
            Column(
                modifier = Modifier.graphicsLayer {
                    alpha = appear.value.coerceIn(0f, 1f)
                    translationY = (1f - appear.value) * 28.dp.toPx()
                }
            ) {
                ShelfBay(m = m) {
                    LazyRow(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 10.dp, end = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        itemsIndexed(group.books, key = { _, b -> b.id }) { i, book ->
                            val lean = i == group.books.lastIndex && group.books.size >= 3
                            val look = remember(book.id, book.title, book.pages, visualTheme) { spineLookFor(book, visualTheme) }
                            LibrarySpine(
                                book = book,
                                look = look,
                                ribbon = m.ribbon,
                                pulled = pulledId == book.id,
                                lean = lean,
                                indexInRow = i,
                                appear = { appear.value },
                                onClick = { onSpineTap(book) },
                                modifier = if (lean) Modifier.padding(start = 12.dp) else Modifier
                            )
                        }
                        item(key = "bookend") { LibraryBookend(m) }
                    }
                }
                ShelfBoard(m = m) {
                    EngravedPlaque(
                        title = group.title,
                        emoji = group.emoji,
                        count = group.books.size,
                        m = m,
                        onClickLabel = "Open the ${group.title} shelf",
                        onClick = { onPlaqueTap(group) }
                    )
                }
            }
        }
        item(key = "plinth") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape(bottomStart = 6.dp, bottomEnd = 6.dp))
                    .background(Brush.verticalGradient(listOf(m.boardFrontBottom, darkenC(m.boardFrontBottom, 0.3f))))
            )
        }
    }
}

@Composable
private fun FocusedShelfView(
    group: LibraryShelfGroup,
    palette: ThemePalette,
    m: ShelfMaterials,
    visualTheme: AppVisualTheme,
    pulledId: String?,
    onSpineTap: (BookVolume) -> Unit,
    onBack: () -> Unit
) {
    val calmMotion = LocalRoomEffects.current.calmMotion
    val revealedRows = remember(group.key) { HashSet<Int>() }
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 16.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlineButton(
                text = "← All shelves",
                onClick = onBack,
                palette = palette,
                height = 36.dp,
                fontSize = 11
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "${group.emoji} ${group.title}",
                    fontFamily = FontFamily.Serif,
                    fontSize = 18.sp,
                    color = palette.primaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    if (group.books.size == 1) "1 book on this shelf" else "${group.books.size} books on this shelf",
                    fontSize = 10.sp,
                    color = palette.secondaryText,
                    maxLines = 1
                )
            }
        }
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
        ) {
            val usable = (maxWidth - SHELF_UPRIGHT * 2 - 20.dp - 30.dp).value.coerceAtLeast(40f)
            val rows = remember(group, usable, visualTheme) {
                val out = mutableListOf<List<BookVolume>>()
                var current = mutableListOf<BookVolume>()
                var used = 0f
                group.books.forEach { b ->
                    val w = spineLookFor(b, visualTheme).width.value + 2f
                    if (current.isNotEmpty() && used + w > usable) {
                        out.add(current)
                        current = mutableListOf()
                        used = 0f
                    }
                    current.add(b)
                    used += w
                }
                if (current.isNotEmpty()) out.add(current)
                out.toList()
            }
            LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 28.dp)) {
                item(key = "cornice") {
                    ShelfBoard(m = m, withVine = false, modifier = Modifier.clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp)))
                }
                itemsIndexed(rows, key = { i, _ -> "row_$i" }) { rowIndex, rowBooks ->
                    // Rows slide in once per shelf visit; scrolling a row back into view never replays it.
                    val firstTime = remember { revealedRows.add(rowIndex) }
                    val appear = remember { Animatable(if (firstTime && !calmMotion) 0f else 1f) }
                    LaunchedEffect(Unit) {
                        if (appear.value < 1f) {
                            delay(rowIndex.coerceAtMost(6) * 70L)
                            appear.animateTo(1f, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessLow))
                        }
                    }
                    Column {
                        ShelfBay(m = m) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                verticalAlignment = Alignment.Bottom
                            ) {
                                rowBooks.forEachIndexed { i, book ->
                                    val look = remember(book.id, book.title, book.pages, visualTheme) { spineLookFor(book, visualTheme) }
                                    LibrarySpine(
                                        book = book,
                                        look = look,
                                        ribbon = m.ribbon,
                                        pulled = pulledId == book.id,
                                        lean = false,
                                        indexInRow = i,
                                        appear = { appear.value },
                                        onClick = { onSpineTap(book) }
                                    )
                                }
                                if (rowIndex == rows.lastIndex) LibraryBookend(m)
                            }
                        }
                        ShelfBoard(m = m) {
                            if (rowIndex == 0) {
                                EngravedPlaque(
                                    title = group.title,
                                    emoji = group.emoji,
                                    count = group.books.size,
                                    m = m,
                                    onClickLabel = "Back to all shelves",
                                    onClick = onBack
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryEmptyState(
    palette: ThemePalette,
    m: ShelfMaterials,
    plaque: String,
    heading: String,
    body: String,
    actionLabel: String?,
    onAction: (() -> Unit)?
) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(modifier = Modifier.clip(RoundedCornerShape(8.dp))) {
                ShelfBoard(m = m, withVine = false)
                ShelfBay(m = m, height = 132.dp) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        LibraryBookend(m)
                        // v2.6: someone has curled up on the empty shelf.
                        EmptyShelfIllustration(
                            palette = palette,
                            modifier = Modifier.weight(1f),
                            height = 104.dp,
                            drawShelf = false
                        )
                        LibraryBookend(m)
                    }
                }
                ShelfBoard(m = m) {
                    EngravedPlaque(title = plaque, emoji = "📚", count = null, m = m, onClickLabel = null, onClick = null)
                }
            }
            DossierCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                SectionLabel("Your library", palette)
                SerifHeading(heading, palette, fontSize = 22)
                Text(body, color = palette.secondaryText, fontSize = 13.sp, lineHeight = 19.sp)
                if (actionLabel != null && onAction != null) {
                    GoldButton(text = actionLabel, onClick = onAction, palette = palette, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// List view (classic cards, now curated)
// ---------------------------------------------------------------------------

@Composable
private fun LibraryListView(
    palette: ThemePalette,
    books: List<BookVolume>,
    listState: androidx.compose.foundation.lazy.LazyListState,
    onOpenDetail: (BookVolume) -> Unit,
    onTogglePinPriority: (String) -> Unit,
    onMarkFinishedAndRate: (BookVolume) -> Unit,
    onRemoveFromWant: (String) -> Unit,
    onOpenInPlayBooks: (BookVolume) -> Unit
) {
    val listContext = androidx.compose.ui.platform.LocalContext.current
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxWidth()
                .fillMaxHeight(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(books, key = { it.id }) { b ->
                val estHours = String.format(java.util.Locale.US, "%.1f", (b.pages / 48.0).coerceAtLeast(1.0))
                DossierCard(
                    palette = palette,
                    modifier = Modifier.fillMaxWidth(),
                    highlighted = b.isPinnedPriority,
                    contentPadding = 14.dp
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .clickable(role = Role.Button, onClickLabel = "Open details for ${b.title}") { onOpenDetail(b) }
                        ) {
                            Book3DCover(b, Modifier.width(58.dp).height(86.dp))
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (b.isPinnedPriority) {
                                SectionLabel("Up next • pinned", palette)
                            }
                            Text(
                                b.title,
                                fontFamily = FontFamily.Serif,
                                fontSize = 17.sp,
                                lineHeight = 22.sp,
                                color = palette.primaryText,
                                textDecoration = if (b.completed) TextDecoration.LineThrough else null,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.clickable(role = Role.Button, onClickLabel = "Open details") { onOpenDetail(b) }
                            )
                            Text(
                                "${b.author} • ${b.pages}p (~${estHours}h) • ${b.pacingCategory().label}",
                                fontSize = 11.sp,
                                color = palette.secondaryText
                            )
                            Spacer(Modifier.height(2.dp))
                            WrapRow(horizontalSpacing = 8.dp) {
                                GoldButton(
                                    text = "Finished & Rate",
                                    onClick = { onMarkFinishedAndRate(b) },
                                    palette = palette,
                                    height = 34.dp,
                                    fontSize = 11
                                )
                                OutlineButton(
                                    text = "Play Books",
                                    onClick = { onOpenInPlayBooks(b) },
                                    palette = palette,
                                    height = 34.dp,
                                    fontSize = 11
                                )
                                OutlineButton(
                                    text = "Amazon",
                                    onClick = { openOnAmazon(listContext, b) },
                                    palette = palette,
                                    height = 34.dp,
                                    fontSize = 11
                                )
                            }
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            IconButton(onClick = { onTogglePinPriority(b.id) }, modifier = Modifier.size(48.dp)) {
                                Icon(
                                    Icons.Rounded.PushPin,
                                    contentDescription = if (b.isPinnedPriority) "Unpin from Up Next" else "Pin Up Next",
                                    tint = if (b.isPinnedPriority) palette.accentGold else palette.secondaryText,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                            IconButton(onClick = { onRemoveFromWant(b.id) }, modifier = Modifier.size(48.dp)) {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = "Remove from Want to Read",
                                    tint = palette.secondaryText,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Detail sheet / reading table
// ---------------------------------------------------------------------------

@Composable
private fun LibraryBookDetail(
    book: BookVolume,
    palette: ThemePalette,
    liveDna: ReadingDnaSnapshot,
    asSheet: Boolean,
    actions: LibraryDetailActions,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val drag = remember { Animatable(0f) }
    val shape = if (asSheet) RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp) else RoundedCornerShape(24.dp)
    val fit = remember(book.id, liveDna) { libraryDnaFit(book, liveDna) }
    val rating = remember(book.id, book.ratingSummary) { readerRatingInfo(book) }
    // v2.9.1: a generic synopsis is looked up online and replaced as soon as a real blurb is found.
    val enrichedBook = rememberEnrichedBook(book)
    val premise = remember(enrichedBook.id, enrichedBook.synopsis) { storySections(enrichedBook.synopsis).premise }
    val moods = remember(book.id) { moodTagsFor(book) }
    val dismissThreshold = with(LocalDensity.current) { 110.dp.toPx() }
    // Cover-tinted backdrop: the real cover's colour, softened, fading in once it is known.
    val coverAccent = rememberAnimatedCoverAccent(book, palette)
    var openingBook by remember(book.id) { mutableStateOf(false) }

    Column(
        modifier = modifier
            .graphicsLayer { translationY = drag.value }
            .shadow(24.dp, shape)
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        lerp(palette.elevatedSurface, coverAccent, if (palette.isDarkTheme) 0.14f else 0.09f),
                        palette.elevatedSurface
                    )
                )
            )
            .border(1.dp, lerp(palette.accentGold, coverAccent, 0.5f).copy(alpha = 0.5f), shape)
    ) {
        if (asSheet) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragEnd = {
                                if (drag.value > dismissThreshold) {
                                    actions.onClose()
                                } else {
                                    scope.launch { drag.animateTo(0f, spring(dampingRatio = 0.8f)) }
                                }
                            },
                            onDragCancel = { scope.launch { drag.animateTo(0f) } }
                        ) { change, dragAmount ->
                            change.consume()
                            scope.launch { drag.snapTo((drag.value + dragAmount).coerceAtLeast(0f)) }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    Modifier
                        .width(44.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(palette.hairline(0.6f))
                )
                IconButton(
                    onClick = actions.onClose,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 6.dp)
                        .size(40.dp)
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Put the book back", tint = palette.secondaryText)
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 8.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SectionLabel("Pulled from the shelf", palette, modifier = Modifier.weight(1f))
                IconButton(onClick = actions.onClose, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Put the book back", tint = palette.secondaryText)
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Box(contentAlignment = Alignment.Center) {
                    CoverTintHalo(
                        accent = coverAccent,
                        modifier = Modifier
                            .matchParentSize()
                            .graphicsLayer {
                                scaleX = 1.75f
                                scaleY = 1.2f
                            }
                    )
                    Box(
                        modifier = Modifier.clickable(role = Role.Button, onClickLabel = "Open the book") {
                            openingBook = true
                        }
                    ) {
                        FlipInCover(book = book)
                    }
                }
                Spacer(Modifier.width(18.dp))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionLabel("${book.style.emoji} ${book.style.label}", palette)
                    Text(
                        book.title,
                        fontFamily = FontFamily.Serif,
                        fontSize = 22.sp,
                        lineHeight = 27.sp,
                        color = palette.primaryText,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(book.author, fontSize = 13.sp, color = palette.secondaryText, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (book.isPinnedPriority) {
                        PillChip(label = "🎀 Up next · pinned", palette = palette, selected = true, fontSize = 10)
                    }
                    if (book.isCurrentlyReading()) {
                        PillChip(
                            label = if (book.pages > 0) "📖 Reading · p. ${book.currentPage} of ${book.pages}" else "📖 Reading · p. ${book.currentPage}",
                            palette = palette,
                            selected = true,
                            fontSize = 10
                        )
                    }
                    if (rating.score != null) {
                        Text(
                            "${starString(rating.score)}  ${formatScore(rating.score)}/5",
                            fontSize = 13.sp,
                            color = palette.accentGold,
                            maxLines = 1
                        )
                    }
                }
            }

            LibraryFactLedger(book = book, palette = palette)
            // v2.7 Your Time on Cards: this reader's own estimate (hidden when the page count is unknown).
            TimeForYouLine(book = book, palette = palette)

            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                SectionLabel("Mood & feel", palette)
                WrapRow(horizontalSpacing = 6.dp, verticalSpacing = 6.dp) {
                    moods.forEach { tag -> PillChip(label = tag, palette = palette, fontSize = 10) }
                }
            }

            DossierCard(palette = palette, modifier = Modifier.fillMaxWidth(), contentPadding = 14.dp) {
                SectionLabel("Reader ratings", palette)
                if (rating.score != null) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(formatScore(rating.score), fontFamily = FontFamily.Serif, fontSize = 30.sp, color = palette.primaryText)
                        Text(" / 5", fontSize = 13.sp, color = palette.secondaryText, modifier = Modifier.padding(bottom = 5.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(starString(rating.score), fontSize = 15.sp, color = palette.accentGold, modifier = Modifier.padding(bottom = 4.dp))
                    }
                    Text(rating.sourceLabel, fontSize = 11.sp, color = palette.secondaryText)
                } else {
                    Text(
                        book.ratingSummary.ifBlank { "No reader rating on file yet." },
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = palette.secondaryText
                    )
                }
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Reading-DNA fit", fontSize = 11.sp, color = palette.primaryText, modifier = Modifier.width(100.dp), maxLines = 1)
                    GoldBar(fraction = fit / 100f, palette = palette, modifier = Modifier.weight(1f))
                    Text("$fit%", fontSize = 11.sp, color = palette.accentGold, modifier = Modifier.padding(start = 8.dp))
                }
                Text(
                    "Estimated from the books you've rated — a heuristic, not a promise.",
                    fontSize = 10.sp,
                    color = palette.secondaryText
                )
            }

            if (premise.isNotBlank()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionLabel("The premise", palette)
                    Text(
                        premise,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = palette.primaryText.copy(alpha = 0.9f),
                        maxLines = 7,
                        overflow = TextOverflow.Ellipsis
                    )
                    OpenableCoverHint(palette = palette)
                }
            }

            DossierCard(palette = palette, modifier = Modifier.fillMaxWidth(), contentPadding = 14.dp) {
                HighlightsJournal(
                    book = book,
                    palette = palette,
                    onSave = { h -> actions.onSaveHighlight(book, h) },
                    onDelete = { id -> actions.onDeleteHighlight(book, id) },
                    collapsedCount = 2
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (book.isCurrentlyReading()) {
                    GoldButton(
                        text = "Open the reading desk",
                        onClick = { actions.onOpenDesk() },
                        palette = palette,
                        icon = Icons.Outlined.AutoStories,
                        modifier = Modifier.fillMaxWidth(),
                        height = 50.dp,
                        fontSize = 14
                    )
                } else {
                    GoldButton(
                        text = "Start reading",
                        onClick = { actions.onStartReading(book) },
                        palette = palette,
                        icon = Icons.Outlined.AutoStories,
                        modifier = Modifier.fillMaxWidth(),
                        height = 50.dp,
                        fontSize = 14
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlineButton(
                        text = "Finished & Rate",
                        onClick = { actions.onFinished(book) },
                        palette = palette,
                        icon = Icons.Rounded.Check,
                        modifier = Modifier.weight(1f),
                        fontSize = 12
                    )
                    OutlineButton(
                        text = if (book.isPinnedPriority) "Unpin" else "Pin as Up Next",
                        onClick = { actions.onTogglePin(book) },
                        palette = palette,
                        icon = Icons.Rounded.PushPin,
                        modifier = Modifier.weight(1f),
                        contentColor = if (book.isPinnedPriority) palette.accentGold else palette.primaryText,
                        fontSize = 12
                    )
                }
                FindOnPlayBooksButton(
                    book = book,
                    palette = palette,
                    accent = coverAccent,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlineButton(
                    text = "Remove from shelf",
                    onClick = { actions.onRemove(book) },
                    palette = palette,
                    icon = Icons.Rounded.DeleteOutline,
                    modifier = Modifier.fillMaxWidth(),
                    contentColor = palette.negativeCrimson,
                    borderColor = palette.negativeCrimson.copy(alpha = 0.5f),
                    fontSize = 12
                )
            }
        }
    }

    if (openingBook) {
        BookOpeningDialog(book = book, palette = palette, onDismiss = { openingBook = false })
    }
}

@Composable
private fun FlipInCover(book: BookVolume) {
    val calmMotion = LocalRoomEffects.current.calmMotion
    val flip = remember(book.id) { Animatable(if (calmMotion) 0f else 78f) }
    LaunchedEffect(book.id) {
        if (flip.value != 0f) flip.animateTo(0f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessLow))
    }
    Box(
        modifier = Modifier
            .width(112.dp)
            .height(166.dp)
            .graphicsLayer {
                rotationY = flip.value
                cameraDistance = 16f * density
            }
    ) {
        HeroBook3D(book = book, modifier = Modifier.fillMaxSize())
    }
}

@Composable
private fun LibraryFactLedger(book: BookVolume, palette: ThemePalette) {
    val hours = String.format(java.util.Locale.US, "%.1f", (book.pages / 48.0).coerceAtLeast(1.0))
    val len = LibraryLength.of(book.pages)
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.cardSurface)
            .border(1.dp, palette.hairline(0.3f), shape)
            .padding(vertical = 10.dp)
    ) {
        LedgerCell("Pace", book.pacingCategory().shortTag, palette, Modifier.weight(1f))
        LedgerDivider(palette)
        LedgerCell("Pages", "${book.pages}", palette, Modifier.weight(1f))
        LedgerDivider(palette)
        LedgerCell("Reading", "~${hours}h", palette, Modifier.weight(1f))
        LedgerDivider(palette)
        LedgerCell("Length", len.label, palette, Modifier.weight(1f))
    }
}

@Composable
private fun LedgerCell(label: String, value: String, palette: ThemePalette, modifier: Modifier = Modifier) {
    Column(modifier = modifier.padding(horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            label.uppercase(),
            fontSize = 8.sp,
            letterSpacing = 1.2.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.accentGold,
            maxLines = 1
        )
        Spacer(Modifier.height(3.dp))
        Text(
            value,
            fontFamily = FontFamily.Serif,
            fontSize = 14.sp,
            color = palette.primaryText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun LedgerDivider(palette: ThemePalette) {
    Box(
        Modifier
            .width(1.dp)
            .height(30.dp)
            .background(palette.hairline(0.25f))
    )
}

@Composable
private fun LibraryReadingTablePlaceholder(palette: ThemePalette, books: List<BookVolume>, modifier: Modifier = Modifier) {
    val totalPages = books.sumOf { it.pages.coerceAtLeast(0) }
    val hours = (totalPages / 48.0)
    val pinned = books.count { it.isPinnedPriority }
    val shortest = books.minByOrNull { it.pages }
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(palette.cardSurface)
            .border(1.dp, palette.hairline(0.35f), shape)
            .verticalScroll(rememberScrollState())
            .padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SectionLabel("The reading table", palette)
        SerifHeading("Pull a book from the shelf", palette, fontSize = 24)
        Text(
            "Tap any spine and it slides out to rest here, with everything you need to decide what to read next.",
            fontSize = 13.sp,
            lineHeight = 19.sp,
            color = palette.secondaryText
        )
        HaloRings(palette = palette, modifier = Modifier.size(150.dp).align(Alignment.CenterHorizontally))
        LibraryStatLine("Saved books", "${books.size}", palette)
        LibraryStatLine("Pinned up next", "$pinned", palette)
        LibraryStatLine("Pages waiting", "$totalPages", palette)
        LibraryStatLine("Reading time", String.format(java.util.Locale.US, "~%.0f hours", hours), palette)
        if (shortest != null) {
            LibraryStatLine("Quickest pick", shortest.title, palette)
        }
    }
}

@Composable
private fun LibraryStatLine(label: String, value: String, palette: ThemePalette) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 12.sp, color = palette.secondaryText, modifier = Modifier.weight(1f), maxLines = 1)
        Text(
            value,
            fontFamily = FontFamily.Serif,
            fontSize = 15.sp,
            color = palette.primaryText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End,
            modifier = Modifier.widthIn(max = 220.dp)
        )
    }
}
