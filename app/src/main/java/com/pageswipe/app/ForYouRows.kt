package com.pageswipe.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

// ---------------------------------------------------------------------------
// Netflix-style rows under the deck: honest, taste-driven shelves.
// ---------------------------------------------------------------------------

data class ForYouRowItem(val book: BookVolume, val matchPercent: Int, val reason: String)

data class ForYouRow(val key: String, val title: String, val subtitle: String, val items: List<ForYouRowItem>)

object ForYouRowsEngine {
    private const val MIN_ITEMS = 3
    private const val MAX_ITEMS = 12

    fun build(
        books: List<BookVolume>,
        profile: TasteProfile,
        baselineDna: ReadingDnaSnapshot,
        fresh: List<FreshCard> = emptyList()
    ): List<ForYouRow> {
        // Every genre, every pace, every mood. v2.8.1: "show less often" sources arrive only as standouts or
        // loved look-alikes; each row then carries at most one capped soft-muted pick.
        val ranked = ReadingDnaEngine.rankRecommendations(
            allBooks = books,
            preferredStyles = BookThemeStyle.entries.toSet(),
            pacingFilter = PacingFilter.ALL,
            moodFilter = MoodContextFilter.ALL,
            baselineDna = baselineDna,
            discoverySeed = 0,
            tasteProfile = profile
        )
        if (ranked.isEmpty() && fresh.isEmpty()) return emptyList()
        // v2.8.2: every refresh deals new books into these rows too: a "fresh" row first, and fresh books lead the others.
        val freshIds: Set<String> = fresh.map { it.id }.toHashSet()
        val rows = mutableListOf<ForYouRow>()
        freshFromTheStacks(books, ranked, fresh)?.let { rows.add(it) }
        becauseYouLoved(books, ranked, profile, freshIds)?.let { rows.add(it) }
        shortReads(ranked, freshIds)?.let { rows.add(it) }
        finishTheSeries(books, ranked)?.let { rows.add(it) }
        wildcards(ranked, profile, fresh.filter { it.wildcard }.map { it.id })?.let { rows.add(it) }
        val quietIds: Set<String> = (ranked.filter { it.isSoftMuted }.map { it.book.id } + fresh.filter { it.softMuted }.map { it.id }).toHashSet()
        if (quietIds.isEmpty()) return rows
        return rows.map { row -> row.copy(items = atMostOneQuiet(row.items, quietIds)) }.filter { it.items.size >= MIN_ITEMS }
    }

    /** v2.8.1: keeps the first soft-muted standout in a row and drops any further ones. */
    private fun atMostOneQuiet(items: List<ForYouRowItem>, quietIds: Set<String>): List<ForYouRowItem> {
        var seen = false
        return items.filter { item ->
            if (item.book.id !in quietIds) {
                true
            } else if (!seen) {
                seen = true
                true
            } else {
                false
            }
        }
    }

    /** v2.8.2: the books dealt to the rows by the latest refresh (still unrated and not skipped). */
    private fun freshFromTheStacks(
        books: List<BookVolume>,
        ranked: List<ReadingDnaEngine.RankedBook>,
        fresh: List<FreshCard>
    ): ForYouRow? {
        if (fresh.isEmpty()) return null
        val byId = HashMap<String, BookVolume>(books.size * 2)
        for (b in books) byId[b.id] = b
        val percentById = HashMap<String, Int>(ranked.size * 2)
        for (r in ranked) percentById[r.book.id] = r.matchPercent
        val items = fresh.mapNotNull { f ->
            val b = byId[f.id] ?: return@mapNotNull null
            if (b.vibe != ShelfVibe.UNRATED || b.isDismissed) return@mapNotNull null
            ForYouRowItem(b, percentById[f.id] ?: f.percent, f.body)
        }.take(MAX_ITEMS)
        if (items.size < MIN_ITEMS) return null
        val adventures = fresh.count { it.wildcard }
        return ForYouRow(
            key = "fresh",
            title = "Fresh from the stacks",
            subtitle = if (adventures > 0) "New this refresh · your Reading DNA plus $adventures wildcard${if (adventures == 1) "" else "s"}" else "New this refresh · matched to your Reading DNA",
            items = items
        )
    }

    private fun becauseYouLoved(
        books: List<BookVolume>,
        ranked: List<ReadingDnaEngine.RankedBook>,
        profile: TasteProfile,
        freshIds: Set<String> = emptySet()
    ): ForYouRow? {
        val seed = profile.likedRefs.firstOrNull { it.vibe == ShelfVibe.LOVED }
            ?: books.firstOrNull { it.vibe == ShelfVibe.LOVED }
            ?: return null
        val seedAuthor = TasteEngine.authorKey(seed.author)
        val seedSeries = TasteEngine.seriesKey(seed)
        val seedTokens = TasteEngine.tokensFor(seed)
        val scored = ranked.mapNotNull { r ->
            val b = r.book
            if (b.id == seed.id) return@mapNotNull null
            val sameAuthor = seedAuthor.isNotEmpty() && TasteEngine.authorKey(b.author) == seedAuthor
            val sameSeries = seedSeries.isNotEmpty() && TasteEngine.seriesKey(b) == seedSeries
            val shared = TasteEngine.tokensFor(b).filter { it in seedTokens }
            val sameStyle = b.style == seed.style
            val samePace = b.pacingCategory() == seed.pacingCategory()
            val traitGap = abs(b.opennessTrait - seed.opennessTrait) + abs(b.cognitionTrait - seed.cognitionTrait) +
                abs(b.transportationTrait - seed.transportationTrait) + abs(b.socialEmpathyTrait - seed.socialEmpathyTrait) +
                abs(b.momentumTrait - seed.momentumTrait)
            var sim = 0.0
            if (sameAuthor) sim += 3.0
            if (sameSeries) sim += 3.0
            if (sameStyle) sim += 1.4
            if (samePace) sim += 0.5
            sim += shared.size.coerceAtMost(4) * 0.6
            if (sameStyle && traitGap <= 40) sim += 0.8
            if (sim < 1.9) return@mapNotNull null
            if (b.id in freshIds) sim += 0.6
            val reason = when {
                sameSeries -> "Same series as ${seed.title}"
                sameAuthor -> "Also by ${b.author}"
                shared.size >= 2 -> "Shares “${shared[0]}” & “${shared[1]}” with it"
                shared.size == 1 && sameStyle -> "${b.style.label}, with “${shared[0]}” too"
                sameStyle && samePace -> "${b.style.label} · ${b.pacingCategory().label}, like it"
                else -> "Also ${b.style.label}"
            }
            Triple(r, sim, reason)
        }.sortedByDescending { it.second * 10.0 + it.first.matchPercent * 0.1 }
        val items = scored.take(MAX_ITEMS).map { (r, _, reason) -> ForYouRowItem(r.book, r.matchPercent, reason) }
        if (items.size < MIN_ITEMS) return null
        return ForYouRow(
            key = "loved_${seed.id}",
            title = "Because you loved ${seed.title}",
            subtitle = "Matched on author, series, themes and feel",
            items = items
        )
    }

    private fun shortReads(ranked: List<ReadingDnaEngine.RankedBook>, freshIds: Set<String> = emptySet()): ForYouRow? {
        val pool = ranked.filter { it.book.pages in 1..299 }
        if (pool.size < MIN_ITEMS) return null
        val bar = pool.map { it.matchPercent }.sorted().let { sorted -> sorted[(sorted.size * 0.4).toInt().coerceIn(0, sorted.lastIndex)] }
        val strong = pool.filter { it.matchPercent >= maxOf(bar, 60) }
            .sortedByDescending { it.matchPercent + (if (it.book.id in freshIds) 6 else 0) }
        val chosen = (if (strong.size >= MIN_ITEMS) strong else pool.sortedByDescending { it.matchPercent }).take(MAX_ITEMS)
        if (chosen.size < MIN_ITEMS) return null
        return ForYouRow(
            key = "short",
            title = "Short reads for a busy week",
            subtitle = "Under 300 pages, high match",
            items = chosen.map { r ->
                val hours = r.book.pages / ReadingDeskLogic.DEFAULT_PAGES_PER_HOUR
                val time = if (hours < 1.0) "under an hour" else String.format(java.util.Locale.US, "≈ %.0f h", hours)
                ForYouRowItem(r.book, r.matchPercent, "${r.book.pages} pages · $time")
            }
        )
    }

    private fun finishTheSeries(books: List<BookVolume>, ranked: List<ReadingDnaEngine.RankedBook>): ForYouRow? {
        // Series the reader has started: rated it well, or saved it.
        val started = HashMap<String, BookVolume>()
        books.forEach { b ->
            if (b.vibe == ShelfVibe.LOVED || b.vibe == ShelfVibe.GOOD || b.vibe == ShelfVibe.WANT_TO_READ) {
                val key = TasteEngine.seriesKey(b)
                if (key.isNotEmpty() && !started.containsKey(key)) started[key] = b
            }
        }
        val items = ranked.mapNotNull { r ->
            val key = TasteEngine.seriesKey(r.book)
            val ref = if (key.isNotEmpty()) started[key] else null
            when {
                ref != null && ref.id != r.book.id -> {
                    val verb = when (ref.vibe) {
                        ShelfVibe.LOVED -> "loved"
                        ShelfVibe.GOOD -> "rated worth it"
                        else -> "saved"
                    }
                    ForYouRowItem(r.book, r.matchPercent, "Continues ${ref.title}, which you $verb")
                }
                r.isNextInSeries -> ForYouRowItem(r.book, r.matchPercent, "Next in a series you loved")
                else -> null
            }
        }.take(MAX_ITEMS)
        if (items.size < MIN_ITEMS) return null
        return ForYouRow(
            key = "series",
            title = "Finish the series",
            subtitle = "From series you've already started",
            items = items
        )
    }

    private fun wildcards(
        ranked: List<ReadingDnaEngine.RankedBook>,
        profile: TasteProfile,
        freshWildIds: List<String> = emptyList()
    ): ForYouRow? {
        val picks = mutableListOf<ForYouRowItem>()
        val usedStyles = HashSet<BookThemeStyle>()
        val candidates = ranked.filter { r ->
            val style = r.book.style
            !r.isSoftMuted &&
                (profile.genreAffinity[style] ?: 0.0) > -0.2 &&
                (profile.genreEvidence[style] ?: 0) <= 2
        }
        // First the engine's own wildcard picks, then one per under-explored genre, then the rest.
        val freshWild = freshWildIds.toHashSet()
        val ordered = candidates.filter { it.book.id in freshWild } +
            candidates.filter { it.isWildcard && it.book.id !in freshWild } +
            candidates.filter { !it.isWildcard && it.book.id !in freshWild }
        for (r in ordered) {
            if (picks.size >= MAX_ITEMS) break
            if (r.book.style in usedStyles && picks.size < 5) continue
            usedStyles.add(r.book.style)
            val reason = stripMatchPrefix(TasteEngine.wildcardReason(r.book, profile, r.matchPercent))
            picks.add(ForYouRowItem(r.book, r.matchPercent, reason))
        }
        if (picks.size < MIN_ITEMS) return null
        return ForYouRow(
            key = "wild",
            title = "Wildcards",
            subtitle = "Genres you haven't explored much yet",
            items = picks
        )
    }
}

/** Rows computed off the main thread; recomputed when the shelf, taste or DNA baseline changes. */
@Composable
fun rememberForYouRows(
    books: List<BookVolume>,
    profile: TasteProfile,
    baselineDna: ReadingDnaSnapshot,
    fresh: List<FreshCard> = emptyList()
): List<ForYouRow> {
    val rows by produceState(initialValue = emptyList<ForYouRow>(), books, profile, baselineDna, fresh) {
        value = withContext(Dispatchers.Default) {
            runCatching { ForYouRowsEngine.build(books, profile, baselineDna, fresh) }.getOrDefault(emptyList())
        }
    }
    return rows
}

@Composable
fun ForYouRowsSection(
    rows: List<ForYouRow>,
    hiddenIds: Set<String>,
    palette: ThemePalette,
    onOpen: (ForYouRowItem) -> Unit,
    modifier: Modifier = Modifier,
    // v3.1: "Still learning · N ratings" beside the match % while the Reading DNA has few ratings.
    learningNote: String? = null
) {
    val visible = rows.map { row -> row.copy(items = row.items.filter { it.book.id !in hiddenIds }) }
        .filter { it.items.size >= 3 }
    if (visible.isEmpty()) return
    // v2.9.1: warm the first tiles of every row (tile size, same URL and cache keys as RowBookTile).
    CoverPrefetchEffect(visible.flatMap { row -> row.items.take(8).map { it.book } }, large = false)
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "More shelves for you",
                fontFamily = FontFamily.Serif,
                fontSize = 24.sp,
                color = palette.primaryText,
                maxLines = 1,
                modifier = Modifier.weight(1f)
            )
            SectionLabel("Tap a cover", palette, color = palette.secondaryText)
        }
        if (learningNote != null) {
            Text(
                "Match % · $learningNote",
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                fontSize = 11.sp,
                color = palette.secondaryText
            )
        }
        visible.forEach { row ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        row.title,
                        fontFamily = FontFamily.Serif,
                        fontSize = 17.sp,
                        lineHeight = 21.sp,
                        color = palette.primaryText,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(row.subtitle, fontSize = 11.sp, color = palette.secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    row.items.forEach { item ->
                        RowBookTile(item = item, palette = palette, onClick = { onOpen(item) })
                    }
                }
            }
        }
        Text(
            "Rows use your Reading DNA and taste signals. Genres, authors and series you see less often only appear with their standout books.",
            fontSize = 10.sp,
            lineHeight = 14.sp,
            color = palette.secondaryText.copy(alpha = 0.85f)
        )
    }
}

@Composable
private fun RowBookTile(item: ForYouRowItem, palette: ThemePalette, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(98.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClickLabel = "Open ${item.book.title}", onClick = onClick)
            .padding(bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box {
            Book3DCover(item.book, Modifier.width(94.dp).height(138.dp))
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 5.dp, bottom = 5.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.62f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    "${item.matchPercent}%",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1
                )
            }
        }
        Text(
            item.book.title,
            fontFamily = FontFamily.Serif,
            fontSize = 12.sp,
            lineHeight = 15.sp,
            color = palette.primaryText,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            item.reason,
            fontSize = 9.sp,
            lineHeight = 12.sp,
            color = palette.secondaryText,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Detail for a book tapped in a row: cover-tinted halo, the cover opens like a hardback,
 * the spoiler-free story, ratings and the usual three choices.
 */
@Composable
fun RowBookDetailDialog(
    item: ForYouRowItem,
    palette: ThemePalette,
    onDismiss: () -> Unit,
    onWantToRead: (BookVolume) -> Unit,
    onNotInterested: (BookVolume) -> Unit,
    onAlreadyRead: (BookVolume) -> Unit,
    learningNote: String? = null
) {
    val book = item.book
    var opening by remember(book.id) { mutableStateOf(false) }
    // v3.1: opening a book's details makes a later "Not interested" a considered pass (not a glance).
    LaunchedEffect(book.id) { SwipeDwell.detailsOpened(book.id) }
    val accent = rememberAnimatedCoverAccent(book, palette)
    // v3.4: a phone held sideways or a wide screen opens the book as a spread: the cover on the left,
    // the details scrolling on the right, so the title is visible without scrolling past a 250 dp cover.
    val screen = LocalScreenShape.current
    val spread = screen.isShortLandscape || screen.isWide
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClickLabel = "Close",
                    onClick = onDismiss
                ),
            contentAlignment = Alignment.Center
        ) {
            val shape = RoundedCornerShape(26.dp)
            Column(
                modifier = Modifier
                    .padding(horizontal = 14.dp, vertical = if (screen.isShortLandscape) 10.dp else 28.dp)
                    .widthIn(max = if (spread) 900.dp else 600.dp)
                    .fillMaxWidth()
                    .shadow(24.dp, shape)
                    .clip(shape)
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                lerp(palette.elevatedSurface, accent, if (palette.isDarkTheme) 0.16f else 0.10f),
                                palette.elevatedSurface
                            )
                        )
                    )
                    .border(1.dp, accent.copy(alpha = 0.45f), shape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 6.dp, top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SectionLabel(
                        if (learningNote == null) "${item.matchPercent}% match" else "${item.matchPercent}% · $learningNote",
                        palette,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.size(42.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = palette.secondaryText)
                    }
                }
                val coverStage = if (screen.isShortLandscape) 200.dp else 250.dp
                val coverBlock: @Composable () -> Unit = {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(coverStage),
                        contentAlignment = Alignment.Center
                    ) {
                        CoverTintHalo(accent = accent, modifier = Modifier.size(coverStage))
                        Box(
                            modifier = Modifier
                                .width(coverStage * 0.56f)
                                .height(coverStage * 0.832f)
                                .clickable(role = Role.Button, onClickLabel = "Open the book") { opening = true }
                        ) {
                            HeroBook3D(book = book, modifier = Modifier.fillMaxSize())
                        }
                    }
                    OpenableCoverHint(palette = palette, modifier = Modifier.fillMaxWidth())
                }
                val detailsBlock: @Composable () -> Unit = {
                    Text(
                        book.title,
                        fontFamily = FontFamily.Serif,
                        fontSize = 26.sp,
                        lineHeight = 31.sp,
                        color = palette.primaryText,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(book.author, fontSize = 13.sp, color = palette.secondaryText, maxLines = 2)
                    WrapRow {
                        PillChip(label = "${book.style.emoji} ${book.style.label}", palette = palette)
                        if (book.pages > 0) PillChip(label = "${book.pages} pages", palette = palette)
                        PillChip(label = book.pacingCategory().label, palette = palette)
                    }
                    // v2.7 Your Time on Cards.
                    TimeForYouLine(book = book, palette = palette)
                    Text(
                        item.reason,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = palette.primaryText.copy(alpha = 0.9f)
                    )
                    StoryCard(palette = palette, book = book, modifier = Modifier.fillMaxWidth())
                    RatingsDeskCard(palette = palette, book = book, stacked = true, modifier = Modifier.fillMaxWidth())
                    FindOnPlayBooksButton(book = book, palette = palette, modifier = Modifier.fillMaxWidth())
                    ThreeOptionActionButtons(
                        palette = palette,
                        onNotInterested = {
                            onNotInterested(book)
                            onDismiss()
                        },
                        onAlreadyRead = {
                            onDismiss()
                            onAlreadyRead(book)
                        },
                        onWantToRead = {
                            onWantToRead(book)
                            onDismiss()
                        }
                    )
                }
                if (spread) {
                    Row(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .padding(start = 16.dp, end = 20.dp, bottom = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(0.36f)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            coverBlock()
                        }
                        Column(
                            modifier = Modifier
                                .weight(0.64f)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            detailsBlock()
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState())
                            .padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        coverBlock()
                        detailsBlock()
                    }
                }
            }
        }
    }
    if (opening) {
        BookOpeningDialog(book = book, palette = palette, onDismiss = { opening = false })
    }
}

/** Soft radial glow in the cover's colour behind a detail cover. */
@Composable
fun CoverTintHalo(accent: Color, modifier: Modifier = Modifier) {
    androidx.compose.foundation.Canvas(modifier = modifier) {
        val r = size.minDimension / 2f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(accent.copy(alpha = 0.34f), accent.copy(alpha = 0.10f), Color.Transparent),
                center = center,
                radius = r
            ),
            radius = r,
            center = center
        )
        drawCircle(
            color = accent.copy(alpha = 0.28f),
            radius = r * 0.92f,
            center = center,
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx())
        )
    }
}
