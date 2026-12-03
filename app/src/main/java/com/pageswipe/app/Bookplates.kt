package com.pageswipe.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.Create
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

// ---------------------------------------------------------------------------
// Ex Libris bookplates: engraved paper plates with a wax seal, earned for reading
// milestones. Computed from the reader's own data; the earned date is stored once.
// ---------------------------------------------------------------------------

data class BookplateDef(
    /** Persisted id: never rename. */
    val id: String,
    val title: String,
    val line: String,
    val hint: String,
    val icon: ImageVector,
    val wax: Color
)

object Bookplates {
    private val WINE = Color(0xFFA3242B)
    private val UMBER = Color(0xFF8E5B26)
    private val TEAL = Color(0xFF3C6472)
    private val PLUM = Color(0xFF5A3368)
    private val FOREST = Color(0xFF3E6B3A)

    val all: List<BookplateDef> = listOf(
        BookplateDef("first_book", "First Finish", "Your first book, read to the last page.", "Finish or mark your first book as read", Icons.Rounded.AutoStories, WINE),
        BookplateDef("books_5", "Five Spines", "Five books read. A shelf is forming.", "Read 5 books", Icons.Rounded.AutoStories, UMBER),
        BookplateDef("books_10", "A Shelf of Ten", "Ten books read.", "Read 10 books", Icons.Rounded.AccountBalance, UMBER),
        BookplateDef("books_25", "Quarter Century", "Twenty-five books read.", "Read 25 books", Icons.Rounded.AccountBalance, TEAL),
        BookplateDef("books_50", "Half a Hundred", "Fifty books read.", "Read 50 books", Icons.Rounded.AccountBalance, PLUM),
        BookplateDef("books_100", "The Century Club", "One hundred books read.", "Read 100 books", Icons.Rounded.EmojiEvents, WINE),
        BookplateDef("pages_1000", "A Thousand Pages", "1,000 pages behind you.", "Read 1,000 pages", Icons.Rounded.Description, UMBER),
        BookplateDef("pages_5000", "Five Thousand Pages", "5,000 pages behind you.", "Read 5,000 pages", Icons.Rounded.Description, TEAL),
        BookplateDef("pages_10000", "Ten Thousand Pages", "10,000 pages. A small library, read.", "Read 10,000 pages", Icons.Rounded.Description, PLUM),
        BookplateDef("streak_3", "Three Evenings", "Three days of reading in a row.", "Log reading 3 days in a row at the Reading Desk", Icons.Rounded.LocalFireDepartment, UMBER),
        BookplateDef("streak_7", "A Week of Pages", "Seven days of reading in a row.", "Log reading 7 days in a row", Icons.Rounded.LocalFireDepartment, WINE),
        BookplateDef("streak_30", "The Lamp Stays Lit", "Thirty days of reading in a row.", "Log reading 30 days in a row", Icons.Rounded.LocalFireDepartment, PLUM),
        BookplateDef("highlight_first", "First Ink", "The first line you kept.", "Save a highlight from a book you're reading", Icons.Rounded.Create, TEAL),
        BookplateDef("highlights_10", "Commonplace Book", "Ten lines kept in your own hand.", "Save 10 highlights", Icons.Rounded.Edit, FOREST),
        BookplateDef("blind_date_first", "Blind Date", "You judged a book by its tag.", "Unwrap a Blind Date book on For You", Icons.Rounded.CardGiftcard, WINE),
        BookplateDef("dnf_first", "Life's Too Short", "You set a book down gracefully. Not every story is yours.", "Mark a book as Didn't Finish", Icons.Rounded.Bookmark, PLUM),
        BookplateDef("genres_5", "Cartographer", "Five genres explored.", "Read or try books in 5 different genres", Icons.Rounded.Explore, FOREST),
        BookplateDef("loved_first", "Hooked", "Your first Hooked! verdict.", "Give a book the Hooked! seal", Icons.Rounded.Favorite, WINE)
    )

    fun byId(id: String): BookplateDef? = all.firstOrNull { it.id == id }

    data class PlateStats(
        val read: Int,
        val pages: Int,
        val longestStreak: Int,
        val highlights: Int,
        val dnf: Int,
        val genres: Int,
        val loved: Int
    )

    fun stats(books: List<BookVolume>): PlateStats {
        val read = books.filter { YearInBooksEngine.isRead(it) }
        val readIds = read.map { it.id }.toSet()
        var pages = 0
        read.forEach { b -> pages += if (b.pages > 0) b.pages else b.readingLog.sumOf { it.pages } }
        books.forEach { b -> if (b.id !in readIds) pages += b.readingLog.sumOf { it.pages } }
        val dnfBooks = books.filter { it.vibe == ShelfVibe.DNF }
        return PlateStats(
            read = read.size,
            pages = pages,
            longestStreak = YearInBooksEngine.longestRun(ReadingDeskLogic.readDays(books)),
            highlights = books.sumOf { it.highlights.size },
            dnf = dnfBooks.size,
            genres = (read + dnfBooks).map { it.style }.distinct().size,
            loved = books.count { it.vibe == ShelfVibe.LOVED }
        )
    }

    fun qualified(s: PlateStats, extras: ReaderExtras): Set<String> {
        val out = LinkedHashSet<String>()
        if (s.read >= 1) out.add("first_book")
        if (s.read >= 5) out.add("books_5")
        if (s.read >= 10) out.add("books_10")
        if (s.read >= 25) out.add("books_25")
        if (s.read >= 50) out.add("books_50")
        if (s.read >= 100) out.add("books_100")
        if (s.pages >= 1000) out.add("pages_1000")
        if (s.pages >= 5000) out.add("pages_5000")
        if (s.pages >= 10000) out.add("pages_10000")
        if (s.longestStreak >= 3) out.add("streak_3")
        if (s.longestStreak >= 7) out.add("streak_7")
        if (s.longestStreak >= 30) out.add("streak_30")
        if (s.highlights >= 1) out.add("highlight_first")
        if (s.highlights >= 10) out.add("highlights_10")
        if (extras.blindDatesUnwrapped >= 1) out.add("blind_date_first")
        if (s.dnf >= 1) out.add("dnf_first")
        if (s.genres >= 5) out.add("genres_5")
        if (s.loved >= 1) out.add("loved_first")
        return out
    }

    /** Plates the reader qualifies for but has not been awarded yet, in collection order. */
    fun newlyQualified(books: List<BookVolume>, extras: ReaderExtras): List<String> {
        val q = qualified(stats(books), extras)
        return all.map { it.id }.filter { it in q && it !in extras.bookplates }
    }

    private val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault())

    fun dateLabel(epochMillis: Long): String =
        if (epochMillis <= 0L) "" else runCatching {
            Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).toLocalDate().format(DATE)
        }.getOrDefault("")
}

private val PlatePaper = Color(0xFFF4EAD3)
private val PlatePaperShade = Color(0xFFE4D3AE)
private val PlateInk = Color(0xFF3A2A1B)

private fun DrawScope.drawLeaf(center: Offset, angleDeg: Float, len: Float, color: Color) {
    rotate(degrees = angleDeg, pivot = center) {
        drawOval(color = color, topLeft = Offset(center.x - len / 2f, center.y - len * 0.2f), size = Size(len, len * 0.4f))
    }
}

/** Draws the engraved paper plate: borders, corner ornaments, hatched arch and a laurel around [laurelCenter]. */
private fun DrawScope.drawPlatePaper(ink: Color, laurelCenter: Offset, laurelRadius: Float) {
    val w = size.width
    val h = size.height
    drawRect(Brush.verticalGradient(listOf(PlatePaper, PlatePaperShade)))
    drawRect(
        brush = Brush.radialGradient(
            listOf(Color.Transparent, PlateInk.copy(alpha = 0.10f)),
            center = Offset(w / 2f, h / 2f),
            radius = maxOf(w, h) * 0.75f
        )
    )
    val o = 5.dp.toPx()
    val i = 9.dp.toPx()
    drawRect(ink, topLeft = Offset(o, o), size = Size(w - 2 * o, h - 2 * o), style = Stroke(width = 1.6.dp.toPx()))
    drawRect(ink.copy(alpha = 0.7f), topLeft = Offset(i, i), size = Size(w - 2 * i, h - 2 * i), style = Stroke(width = 0.7.dp.toPx()))
    val r = 6.dp.toPx()
    listOf(Offset(i, i), Offset(w - i, i), Offset(i, h - i), Offset(w - i, h - i)).forEach { c ->
        drawCircle(ink.copy(alpha = 0.75f), radius = r, center = c, style = Stroke(width = 0.8.dp.toPx()))
        drawCircle(ink, radius = 1.6.dp.toPx(), center = c)
    }
    // Engraved hatching behind the motif.
    val step = 2.6.dp.toPx()
    var y = laurelCenter.y - laurelRadius
    while (y <= laurelCenter.y + laurelRadius) {
        val dy = y - laurelCenter.y
        val half = kotlin.math.sqrt((laurelRadius * laurelRadius - dy * dy).coerceAtLeast(0f)) * 0.82f
        drawLine(ink.copy(alpha = 0.13f), Offset(laurelCenter.x - half, y), Offset(laurelCenter.x + half, y), strokeWidth = 0.6.dp.toPx())
        y += step
    }
    // Laurel: two arcs of leaves.
    val leaf = laurelRadius * 0.34f
    for (k in 0 until 7) {
        val t = 200f + k * 22f
        val rad = Math.toRadians(t.toDouble())
        val lx = laurelCenter.x + (laurelRadius * kotlin.math.cos(rad)).toFloat()
        val ly = laurelCenter.y - (laurelRadius * kotlin.math.sin(rad)).toFloat()
        drawLeaf(Offset(lx, ly), -t + 90f + 35f, leaf, ink.copy(alpha = 0.55f))
        val rx = laurelCenter.x - (laurelRadius * kotlin.math.cos(rad)).toFloat()
        drawLeaf(Offset(rx, ly), t - 90f - 35f, leaf, ink.copy(alpha = 0.55f))
    }
}

/** One bookplate. Locked plates are faint embossed outlines with a hint. */
@Composable
fun BookplateArt(
    def: BookplateDef,
    earned: Boolean,
    earnedAt: Long,
    palette: ThemePalette,
    modifier: Modifier = Modifier,
    large: Boolean = false,
    sealScale: Float = 1f,
    sealAlpha: Float = 1f
) {
    val ink = lerp(PlateInk, palette.accentGold, 0.12f)
    val k = if (large) 1.45f else 1f
    Box(modifier = modifier.aspectRatio(0.74f)) {
        if (earned) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawPlatePaper(ink, Offset(size.width / 2f, size.height * 0.36f), size.width * 0.23f)
            }
        } else {
            val outline = palette.hairline(0.45f)
            Canvas(modifier = Modifier.fillMaxSize()) {
                val o = 5.dp.toPx()
                val dash = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))
                drawRect(palette.cardSurface)
                // Embossed: a light edge above-left and a dark edge below-right of the same outline.
                drawRect(
                    Color.White.copy(alpha = if (palette.isDarkTheme) 0.05f else 0.5f),
                    topLeft = Offset(o - 1f, o - 1f),
                    size = Size(size.width - 2 * o, size.height - 2 * o),
                    style = Stroke(width = 1.dp.toPx())
                )
                drawRect(
                    outline,
                    topLeft = Offset(o, o),
                    size = Size(size.width - 2 * o, size.height - 2 * o),
                    style = Stroke(width = 1.dp.toPx(), pathEffect = dash)
                )
                drawCircle(outline.copy(alpha = 0.3f), radius = size.width * 0.19f, center = Offset(size.width / 2f, size.height * 0.36f), style = Stroke(width = 1.dp.toPx()))
            }
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = (14 * k).dp, vertical = (14 * k).dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                "EX LIBRIS",
                fontFamily = FontFamily.Serif,
                fontSize = (9 * k).sp,
                letterSpacing = (2.5 * k).sp,
                fontWeight = FontWeight.SemiBold,
                color = if (earned) ink else palette.secondaryText.copy(alpha = 0.55f),
                maxLines = 1
            )
            Spacer(Modifier.weight(0.55f))
            Icon(
                def.icon,
                contentDescription = null,
                tint = if (earned) ink.copy(alpha = 0.88f) else palette.secondaryText.copy(alpha = 0.35f),
                modifier = Modifier.size((26 * k).dp)
            )
            Spacer(Modifier.weight(0.6f))
            Text(
                def.title,
                fontFamily = FontFamily.Serif,
                fontSize = (14 * k).sp,
                lineHeight = (17 * k).sp,
                fontWeight = FontWeight.SemiBold,
                color = if (earned) ink else palette.secondaryText.copy(alpha = 0.7f),
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height((3 * k).dp))
            Text(
                if (earned) def.line else "🔒 ${def.hint}",
                fontSize = (9.5f * k).sp,
                lineHeight = (12.5f * k).sp,
                fontStyle = if (earned) FontStyle.Italic else FontStyle.Normal,
                color = if (earned) ink.copy(alpha = 0.8f) else palette.secondaryText.copy(alpha = 0.75f),
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.weight(0.4f))
            if (earned) {
                Box(
                    modifier = Modifier
                        .size((30 * k).dp)
                        .graphicsLayer {
                            scaleX = sealScale
                            scaleY = sealScale
                            alpha = sealAlpha
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawWaxSealBody(def.wax, def.id.length * 0.9f, null, detailed = large)
                    }
                    Text("PS", fontFamily = FontFamily.Serif, fontSize = (8 * k).sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.7f))
                }
                val date = Bookplates.dateLabel(earnedAt)
                if (date.isNotEmpty()) {
                    Text(date, fontSize = (8 * k).sp, color = ink.copy(alpha = 0.65f), maxLines = 1)
                }
            } else {
                Spacer(Modifier.height((30 * k).dp))
            }
        }
    }
}

/** Compact entry used on Reading DNA and the Bookshelf strip. */
@Composable
fun BookplatesEntryCard(palette: ThemePalette, earned: Int, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.cardSurface)
            .border(1.dp, palette.hairline(0.45f), shape)
            .clickable(role = Role.Button, onClickLabel = "Open your bookplates", onClick = onOpen)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.size(34.dp), contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.fillMaxSize()) { drawWaxSealBody(palette.accentGold, 1.3f, null, detailed = false) }
            Text("EL", fontFamily = FontFamily.Serif, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = palette.onAccent)
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            SectionLabel("Ex Libris bookplates", palette)
            Text(
                "$earned of ${Bookplates.all.size} earned · milestones in your reading life",
                fontFamily = FontFamily.Serif,
                fontSize = 14.sp,
                color = palette.primaryText,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text("›", fontSize = 26.sp, color = palette.accentGold)
    }
}

@Composable
fun BookplateCollectionDialog(palette: ThemePalette, earned: Map<String, Long>, onDismiss: () -> Unit) {
    var focus by remember { mutableStateOf<BookplateDef?>(null) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                ),
            contentAlignment = Alignment.Center
        ) {
            val shape = RoundedCornerShape(24.dp)
            Column(
                modifier = Modifier
                    .padding(14.dp)
                    .widthIn(max = 720.dp)
                    .fillMaxWidth()
                    .heightIn(max = 860.dp)
                    .shadow(24.dp, shape)
                    .clip(shape)
                    .background(palette.elevatedSurface)
                    .border(1.dp, palette.hairline(0.55f), shape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        SectionLabel("Ex Libris", palette)
                        SerifHeading("Your bookplates", palette, fontSize = 24)
                        Text(
                            "${earned.keys.count { id -> Bookplates.byId(id) != null }} of ${Bookplates.all.size} earned",
                            fontSize = 12.sp,
                            color = palette.secondaryText
                        )
                    }
                    OutlineButton(text = "Close", onClick = onDismiss, palette = palette, height = 38.dp, fontSize = 12)
                }
                BoxWithConstraints(modifier = Modifier.weight(1f, fill = false)) {
                    val columns = when {
                        maxWidth >= 640.dp -> 4
                        maxWidth >= 460.dp -> 3
                        else -> 2
                    }
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Bookplates.all.chunked(columns).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                row.forEach { def ->
                                    val at = earned[def.id]
                                    val tileShape = RoundedCornerShape(6.dp)
                                    BookplateArt(
                                        def = def,
                                        earned = at != null,
                                        earnedAt = at ?: 0L,
                                        palette = palette,
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(tileShape)
                                            .clickable(enabled = at != null, role = Role.Button, onClickLabel = "View ${def.title}") { focus = def }
                                    )
                                }
                                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                        Text(
                            "Bookplates are worked out from your own shelf, Reading Desk and highlights. Each one is dated the day PageSwipe first saw the milestone.",
                            fontSize = 10.sp,
                            lineHeight = 14.sp,
                            color = palette.secondaryText
                        )
                    }
                }
            }
        }
    }
    focus?.let { def ->
        BookplateRevealDialog(
            palette = palette,
            def = def,
            earnedAt = earned[def.id] ?: 0L,
            extraCount = 0,
            celebrate = false,
            onDismiss = { focus = null },
            onViewCollection = null
        )
    }
}

/** The celebratory reveal (once per newly earned plate) or a quiet close-up from the collection. */
@Composable
fun BookplateRevealDialog(
    palette: ThemePalette,
    def: BookplateDef,
    earnedAt: Long,
    extraCount: Int,
    celebrate: Boolean,
    onDismiss: () -> Unit,
    onViewCollection: (() -> Unit)?
) {
    val paper = remember(def.id) { Animatable(if (celebrate) 0f else 1f) }
    val seal = remember(def.id) { Animatable(if (celebrate) 0f else 1f) }
    val shine = remember(def.id) { Animatable(if (celebrate) 0f else 1f) }
    LaunchedEffect(def.id, celebrate) {
        if (celebrate) {
            paper.animateTo(1f, tween(durationMillis = 650, easing = FastOutSlowInEasing))
            seal.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow))
            shine.animateTo(1f, tween(durationMillis = 900, easing = LinearEasing))
        }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.35f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                ),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .padding(24.dp)
                    .widthIn(max = 420.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (celebrate) {
                    Text(
                        "A NEW BOOKPLATE",
                        fontSize = 11.sp,
                        letterSpacing = 3.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.accentHighlight,
                        modifier = Modifier.graphicsLayer { alpha = paper.value }
                    )
                }
                Box(contentAlignment = Alignment.Center) {
                    BookplateArt(
                        def = def,
                        earned = true,
                        earnedAt = earnedAt,
                        palette = palette,
                        large = true,
                        sealScale = 2.2f - 1.2f * seal.value,
                        sealAlpha = seal.value,
                        modifier = Modifier
                            .width(250.dp)
                            .graphicsLayer {
                                val p = paper.value
                                scaleX = 0.82f + 0.18f * p
                                scaleY = 0.55f + 0.45f * p
                                rotationZ = (1f - p) * -6f
                                alpha = p
                                shadowElevation = 18f * p
                            }
                    )
                    // A single gold glint sweeping across the plate once it is stamped.
                    Canvas(modifier = Modifier.width(250.dp).aspectRatio(0.74f)) {
                        val s = shine.value
                        if (celebrate && s > 0f && s < 1f) {
                            val x = -size.width * 0.4f + s * size.width * 1.8f
                            drawRect(
                                brush = Brush.linearGradient(
                                    listOf(Color.Transparent, Color.White.copy(alpha = 0.35f), Color.Transparent),
                                    start = Offset(x - size.width * 0.25f, 0f),
                                    end = Offset(x + size.width * 0.25f, size.height)
                                )
                            )
                        }
                    }
                }
                if (celebrate && extraCount > 0) {
                    Text(
                        "+ $extraCount more ${if (extraCount == 1) "bookplate" else "bookplates"} added to your collection",
                        fontSize = 12.sp,
                        color = Color.White.copy(alpha = 0.85f),
                        textAlign = TextAlign.Center
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (onViewCollection != null) {
                        OutlineButton(
                            text = "View collection",
                            onClick = onViewCollection,
                            palette = palette,
                            modifier = Modifier.weight(1f),
                            height = 44.dp,
                            fontSize = 12
                        )
                    }
                    GoldButton(
                        text = if (celebrate) "Lovely" else "Close",
                        onClick = onDismiss,
                        palette = palette,
                        modifier = Modifier.weight(1f),
                        height = 44.dp,
                        fontSize = 12
                    )
                }
            }
        }
    }
}

/** Slim strip above the Bookshelf: the year's story and the bookplate collection. */
@Composable
fun ShelfKeepsakesStrip(
    palette: ThemePalette,
    year: Int,
    platesEarned: Int,
    onOpenYear: () -> Unit,
    onOpenPlates: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 14.dp, end = 14.dp, top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        KeepsakeChip(palette, "📜", "Your $year in Books", onOpenYear, Modifier.weight(1f))
        KeepsakeChip(palette, "❦", "Ex Libris · $platesEarned/${Bookplates.all.size}", onOpenPlates, Modifier.weight(1f))
    }
}

@Composable
private fun KeepsakeChip(palette: ThemePalette, glyph: String, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .background(palette.cardSurface)
            .border(1.dp, palette.hairline(0.45f), shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(glyph, fontSize = 13.sp, color = palette.accentGold)
        Spacer(Modifier.width(6.dp))
        Text(
            label,
            fontFamily = FontFamily.Serif,
            fontSize = 12.sp,
            color = palette.primaryText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
