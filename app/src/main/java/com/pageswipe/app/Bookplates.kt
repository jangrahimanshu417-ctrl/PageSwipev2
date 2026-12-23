package com.pageswipe.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.LocalLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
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
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.Month
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

// ---------------------------------------------------------------------------
// PageSwipe bookplates: engraved paper plates with a wax seal, earned for reading
// milestones, streaks, discoveries, rooms and every week with reading. Computed
// from the reader's own data (see BookplateLedger.kt); the earned date is stored once.
// ---------------------------------------------------------------------------

enum class PlateGroup(val label: String) {
    WEEKLY("Weekly plates"),
    MILESTONES("Milestones"),
    STREAKS("Streaks"),
    DISCOVERY("Discoveries"),
    ROOMS("Rooms")
}

data class BookplateDef(
    /** Persisted id: never rename. */
    val id: String,
    val title: String,
    val line: String,
    val hint: String,
    val icon: ImageVector,
    val wax: Color,
    val kind: PlateKind = PlateKind.CLASSIC,
    /** Week season, room theme or genre name for drawn motifs. */
    val motif: String = "",
    val group: PlateGroup = PlateGroup.MILESTONES,
    /** Streak length shown under the lamp; 0 = none. */
    val number: Int = 0
)

object Bookplates {
    private val WINE = Color(0xFFA3242B)
    private val UMBER = Color(0xFF8E5B26)
    private val TEAL = Color(0xFF3C6472)
    private val PLUM = Color(0xFF5A3368)
    private val FOREST = Color(0xFF3E6B3A)

    private const val WEEK = "week_"
    private const val GENRE = "genre_"
    private const val ROOM = "room_"

    /** The fixed plates (weekly, genre and room plates are made on demand by [byId]). */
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
        BookplateDef("streak_3", "Three Evenings", "Three days of reading in a row.", "Read 3 days in a row", Icons.Rounded.LocalFireDepartment, UMBER, PlateKind.STREAK, group = PlateGroup.STREAKS, number = 3),
        BookplateDef("streak_7", "A Week of Pages", "Seven days of reading in a row.", "Read 7 days in a row", Icons.Rounded.LocalFireDepartment, WINE, PlateKind.STREAK, group = PlateGroup.STREAKS, number = 7),
        BookplateDef("streak_30", "The Lamp Stays Lit", "Thirty days of reading in a row.", "Read 30 days in a row", Icons.Rounded.LocalFireDepartment, PLUM, PlateKind.STREAK, group = PlateGroup.STREAKS, number = 30),
        BookplateDef("streak_100", "A Hundred Lamps", "One hundred days of reading in a row.", "Read 100 days in a row", Icons.Rounded.LocalFireDepartment, TEAL, PlateKind.STREAK, group = PlateGroup.STREAKS, number = 100),
        BookplateDef("highlight_first", "First Ink", "The first line you kept.", "Save a highlight from a book you're reading", Icons.Rounded.Create, TEAL),
        BookplateDef("highlights_10", "Commonplace Book", "Ten lines kept in your own hand.", "Save 10 highlights", Icons.Rounded.Edit, FOREST),
        BookplateDef("blind_date_first", "Blind Date", "You judged a book by its tag.", "Unwrap a Blind Date book on For You", Icons.Rounded.CardGiftcard, WINE, group = PlateGroup.DISCOVERY),
        BookplateDef("serial_first", "The Last Instalment", "A Daily Serial, read to its final part.", "Finish a Daily Serial in the Morning Edition", Icons.Rounded.LocalLibrary, TEAL, group = PlateGroup.DISCOVERY),
        BookplateDef("dnf_first", "Life's Too Short", "You set a book down gracefully. Not every story is yours.", "Mark a book as Didn't Finish", Icons.Rounded.Bookmark, PLUM),
        BookplateDef("genres_5", "Cartographer", "Five genres explored.", "Read or try books in 5 different genres", Icons.Rounded.Explore, FOREST, group = PlateGroup.DISCOVERY),
        BookplateDef("loved_first", "Hooked", "Your first Hooked! verdict.", "Give a book the Hooked! seal", Icons.Rounded.Favorite, WINE)
    )

    fun weekId(monday: Long): String = "$WEEK$monday"
    fun genreId(style: BookThemeStyle): String = "$GENRE${style.name}"
    fun roomId(theme: AppVisualTheme): String = "$ROOM${theme.name}"

    fun weekOf(id: String): Long? = if (id.startsWith(WEEK)) id.removePrefix(WEEK).toLongOrNull() else null

    private val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault())

    fun weekLabel(monday: Long): String = runCatching { "Week of " + LocalDate.ofEpochDay(monday).format(DATE) }.getOrDefault("A reading week")

    /** Festival first (any day of the week), else the season of the week's Thursday. */
    fun weekSeason(monday: Long): WeekSeason {
        val decor = runCatching {
            (0L..6L).mapNotNull { FestivalCalendar.decorFor(LocalDate.ofEpochDay(monday + it)) }.toSet()
        }.getOrDefault(emptySet())
        return when {
            SeasonDecor.DIWALI in decor -> WeekSeason.DIWALI
            SeasonDecor.HOLI in decor -> WeekSeason.HOLI
            SeasonDecor.EID_AL_FITR in decor -> WeekSeason.EID
            SeasonDecor.CHRISTMAS in decor -> WeekSeason.CHRISTMAS
            SeasonDecor.NEW_YEAR in decor -> WeekSeason.NEW_YEAR
            else -> {
                val m = runCatching { LocalDate.ofEpochDay(monday + 3L).month }.getOrDefault(Month.JANUARY)
                when (m) {
                    Month.JUNE, Month.JULY, Month.AUGUST, Month.SEPTEMBER -> WeekSeason.MONSOON
                    Month.DECEMBER, Month.JANUARY, Month.FEBRUARY -> WeekSeason.WINTER
                    Month.OCTOBER, Month.NOVEMBER -> WeekSeason.AUTUMN
                    Month.MARCH, Month.APRIL -> WeekSeason.SPRING
                    else -> WeekSeason.SUMMER
                }
            }
        }
    }

    fun weekDef(monday: Long): BookplateDef {
        val season = weekSeason(monday)
        return BookplateDef(
            id = weekId(monday),
            title = season.title,
            line = weekLabel(monday),
            hint = "Read at least one page this week",
            icon = Icons.Rounded.AutoStories,
            wax = season.wax,
            kind = PlateKind.WEEK,
            motif = season.name,
            group = PlateGroup.WEEKLY
        )
    }

    fun genreDef(style: BookThemeStyle): BookplateDef = BookplateDef(
        id = genreId(style),
        title = style.label,
        line = "New territory: your first ${style.label} book, read.",
        hint = "Read a ${style.label} book",
        icon = Icons.Rounded.Explore,
        wax = FOREST,
        kind = PlateKind.GENRE,
        motif = style.name,
        group = PlateGroup.DISCOVERY
    )

    fun roomDef(theme: AppVisualTheme): BookplateDef = BookplateDef(
        id = roomId(theme),
        title = theme.label,
        line = "A keepsake from ${theme.label}.",
        hint = "Spend some reading time in ${theme.label}",
        icon = Icons.Rounded.AccountBalance,
        wax = UMBER,
        kind = PlateKind.ROOM,
        motif = theme.name,
        group = PlateGroup.ROOMS
    )

    fun byId(id: String): BookplateDef? {
        all.firstOrNull { it.id == id }?.let { return it }
        weekOf(id)?.let { return weekDef(it) }
        if (id.startsWith(GENRE)) {
            val name = id.removePrefix(GENRE)
            return BookThemeStyle.entries.firstOrNull { it.name == name }?.let { genreDef(it) }
        }
        if (id.startsWith(ROOM)) {
            val name = id.removePrefix(ROOM)
            return AppVisualTheme.entries.firstOrNull { it.name == name }?.let { roomDef(it) }
        }
        return null
    }

    /** Every plate that can be earned once (weekly plates excluded). */
    fun catalogue(): List<BookplateDef> =
        all + BookThemeStyle.entries.map { genreDef(it) } + selectableVisualThemes.map { roomDef(it) }

    /** Order inside a combined reveal: milestones, then discoveries and rooms, then the newest weeks. */
    fun revealRank(id: String): Int {
        val i = all.indexOfFirst { it.id == id }
        if (i >= 0) return i
        weekOf(id)?.let { return 1_000_000 - it.toInt().coerceIn(0, 900_000) }
        if (id.startsWith(GENRE)) return 100
        if (id.startsWith(ROOM)) return 200
        return 500
    }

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

    /** Plates the reader qualifies for but has not been awarded yet. */
    fun newlyQualified(books: List<BookVolume>, extras: ReaderExtras): List<String> {
        val q = BookplateAwards.qualified(books, extras)
        return q.filter { it !in extras.bookplates }.sortedBy { revealRank(it) }
    }

    fun dateLabel(epochMillis: Long): String =
        if (epochMillis <= 0L) "" else runCatching {
            Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).toLocalDate().format(DATE)
        }.getOrDefault("")

    fun earnedCount(earned: Map<String, Long>): Int = earned.keys.count { byId(it) != null }
}

private val PlatePaper = Color(0xFFF4EAD3)
private val PlatePaperShade = Color(0xFFE4D3AE)
private val PlateInk = Color(0xFF3A2A1B)

private fun DrawScope.drawLeaf(center: Offset, angleDeg: Float, len: Float, color: Color) {
    rotate(degrees = angleDeg, pivot = center) {
        drawOval(color = color, topLeft = Offset(center.x - len / 2f, center.y - len * 0.2f), size = Size(len, len * 0.4f))
    }
}

/** The engraved paper: double rule border with corner rosettes. */
private fun DrawScope.drawPlatePaper(ink: Color) {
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
}

/** The crest in its own square: engraved hatching, a laurel (or an oval cartouche) and the motif. */
private fun DrawScope.drawPlateCrest(def: BookplateDef, ink: Color): Boolean {
    val c = center
    val radius = size.minDimension / 2f
    val hatchR = radius * 0.78f
    val step = 2.4.dp.toPx()
    var y = c.y - hatchR
    while (y <= c.y + hatchR) {
        val dy = y - c.y
        val half = kotlin.math.sqrt((hatchR * hatchR - dy * dy).coerceAtLeast(0f)) * 0.86f
        drawLine(ink.copy(alpha = ink.alpha * 0.12f), Offset(c.x - half, y), Offset(c.x + half, y), strokeWidth = 0.6.dp.toPx())
        y += step
    }
    val laurel = def.kind == PlateKind.CLASSIC || def.kind == PlateKind.STREAK || def.kind == PlateKind.GENRE
    if (laurel) {
        val lr = radius * 0.86f
        val leaf = lr * 0.32f
        for (k in 0 until 7) {
            val t = 200f + k * 22f
            val rad = Math.toRadians(t.toDouble())
            val lx = c.x + (lr * kotlin.math.cos(rad)).toFloat()
            val ly = c.y - (lr * kotlin.math.sin(rad)).toFloat()
            drawLeaf(Offset(lx, ly), -t + 90f + 35f, leaf, ink.copy(alpha = ink.alpha * 0.55f))
            val rx = c.x - (lr * kotlin.math.cos(rad)).toFloat()
            drawLeaf(Offset(rx, ly), t - 90f - 35f, leaf, ink.copy(alpha = ink.alpha * 0.55f))
        }
    } else {
        val ow = radius * 1.84f
        val oh = radius * 1.84f
        drawOval(ink, topLeft = Offset(c.x - ow / 2f, c.y - oh / 2f), size = Size(ow, oh), style = Stroke(width = 1.1.dp.toPx()))
        val iw = ow - 5.dp.toPx()
        drawOval(ink.copy(alpha = ink.alpha * 0.6f), topLeft = Offset(c.x - iw / 2f, c.y - iw / 2f), size = Size(iw, iw), style = Stroke(width = 0.6.dp.toPx()))
        for (k in 0 until 4) {
            val a = (k * kotlin.math.PI / 2.0).toFloat()
            drawCircle(ink, radius = 1.6.dp.toPx(), center = Offset(c.x + kotlin.math.cos(a) * ow / 2f, c.y + kotlin.math.sin(a) * oh / 2f))
        }
    }
    return drawPlateMotif(def, ink, c, radius * 0.6f)
}

/** The "LEAFWHIRL" ribbon banner across the top of a plate. */
private fun DrawScope.drawBanner(ink: Color, fill: Color) {
    val w = size.width
    val h = size.height
    val tail = h * 0.55f
    val band = Path()
    band.moveTo(tail, 0f)
    band.lineTo(w - tail, 0f)
    band.lineTo(w - tail, h)
    band.lineTo(tail, h)
    band.close()
    val left = Path()
    left.moveTo(tail, h * 0.18f)
    left.lineTo(0f, h * 0.18f)
    left.lineTo(tail * 0.55f, h * 0.6f)
    left.lineTo(0f, h * 1.02f)
    left.lineTo(tail, h * 1.02f)
    left.close()
    val right = Path()
    right.moveTo(w - tail, h * 0.18f)
    right.lineTo(w, h * 0.18f)
    right.lineTo(w - tail * 0.55f, h * 0.6f)
    right.lineTo(w, h * 1.02f)
    right.lineTo(w - tail, h * 1.02f)
    right.close()
    drawPath(left, fill.copy(alpha = fill.alpha * 0.8f))
    drawPath(right, fill.copy(alpha = fill.alpha * 0.8f))
    drawPath(band, fill)
    val sw = 0.7.dp.toPx()
    drawPath(left, ink, style = Stroke(width = sw))
    drawPath(right, ink, style = Stroke(width = sw))
    drawPath(band, ink, style = Stroke(width = sw))
}

/** One bookplate. Locked plates are faint debossed outlines with their hint. */
@Composable
fun BookplateArt(
    def: BookplateDef,
    earned: Boolean,
    earnedAt: Long,
    palette: ThemePalette,
    modifier: Modifier = Modifier,
    large: Boolean = false,
    sealScale: Float = 1f,
    sealAlpha: Float = 1f,
    textScale: Float = if (large) 1.45f else 1f
) {
    val ink = lerp(PlateInk, palette.accentGold, 0.12f)
    val k = textScale
    val lockedInk = if (palette.isDarkTheme) Color.Black.copy(alpha = 0.45f) else Color.Black.copy(alpha = 0.16f)
    val lockedLight = if (palette.isDarkTheme) Color.White.copy(alpha = 0.07f) else Color.White.copy(alpha = 0.7f)
    Box(modifier = modifier.aspectRatio(0.74f)) {
        if (earned) {
            Canvas(modifier = Modifier.fillMaxSize()) { drawPlatePaper(ink) }
        } else {
            val outline = palette.hairline(0.4f)
            Canvas(modifier = Modifier.fillMaxSize()) {
                val o = 5.dp.toPx()
                val dash = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))
                drawRect(palette.cardSurface)
                // Debossed: a light edge below-right and a dark edge above-left of the same pressed outline.
                drawRect(
                    lockedLight,
                    topLeft = Offset(o + 1f, o + 1f),
                    size = Size(size.width - 2 * o, size.height - 2 * o),
                    style = Stroke(width = 1.dp.toPx())
                )
                drawRect(
                    outline,
                    topLeft = Offset(o, o),
                    size = Size(size.width - 2 * o, size.height - 2 * o),
                    style = Stroke(width = 1.dp.toPx(), pathEffect = dash)
                )
            }
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = (13 * k).dp, vertical = (13 * k).dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val bannerFill = if (earned) lerp(PlatePaper, palette.accentGold, 0.18f) else Color.Transparent
            val bannerInk = if (earned) ink.copy(alpha = 0.8f) else palette.secondaryText.copy(alpha = 0.3f)
            Box(
                modifier = Modifier
                    .drawBehind { drawBanner(bannerInk, bannerFill) }
                    .padding(horizontal = (14 * k).dp, vertical = (1.5f * k).dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "LEAFWHIRL",
                    fontFamily = FontFamily.Serif,
                    fontSize = (8.5f * k).sp,
                    letterSpacing = (2.2f * k).sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (earned) ink else palette.secondaryText.copy(alpha = 0.55f),
                    maxLines = 1
                )
            }
            Spacer(Modifier.weight(0.5f))
            Box(modifier = Modifier.size((46 * k).dp), contentAlignment = Alignment.Center) {
                val drawn = def.kind != PlateKind.CLASSIC
                Canvas(modifier = Modifier.fillMaxSize()) {
                    if (earned) {
                        drawPlateCrest(def, ink)
                    } else {
                        translate(left = 1f, top = 1f) { drawPlateCrest(def, lockedLight) }
                        drawPlateCrest(def, lockedInk)
                    }
                }
                if (!drawn) {
                    Icon(
                        def.icon,
                        contentDescription = null,
                        tint = if (earned) ink.copy(alpha = 0.88f) else palette.secondaryText.copy(alpha = 0.35f),
                        modifier = Modifier.size((20 * k).dp)
                    )
                }
                if (def.number > 0) {
                    Text(
                        def.number.toString(),
                        fontFamily = FontFamily.Serif,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = (8 * k).sp,
                        color = if (earned) ink else palette.secondaryText.copy(alpha = 0.6f),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .offset(y = (2 * k).dp)
                    )
                }
            }
            Spacer(Modifier.weight(0.5f))
            Text(
                def.title,
                fontFamily = FontFamily.Serif,
                fontSize = (13.5f * k).sp,
                lineHeight = (16.5f * k).sp,
                fontWeight = FontWeight.SemiBold,
                color = if (earned) ink else palette.secondaryText.copy(alpha = 0.72f),
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height((3 * k).dp))
            Text(
                if (earned) def.line else def.hint,
                fontFamily = FontFamily.Serif,
                fontSize = (9.5f * k).sp,
                lineHeight = (12.5f * k).sp,
                fontStyle = FontStyle.Italic,
                color = if (earned) ink.copy(alpha = 0.82f) else palette.secondaryText.copy(alpha = 0.8f),
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.weight(0.35f))
            if (earned) {
                Box(
                    modifier = Modifier
                        .size((26 * k).dp)
                        .graphicsLayer {
                            scaleX = sealScale
                            scaleY = sealScale
                            alpha = sealAlpha
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawWaxSealBody(def.wax, def.id.length * 0.9f, null, detailed = k > 1.2f)
                    }
                    Text("PS", fontFamily = FontFamily.Serif, fontSize = (7.5f * k).sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.72f))
                }
                val date = if (def.kind == PlateKind.WEEK) "" else Bookplates.dateLabel(earnedAt)
                if (date.isNotEmpty()) {
                    Text(date, fontSize = (8 * k).sp, color = ink.copy(alpha = 0.65f), maxLines = 1)
                }
            } else {
                Spacer(Modifier.height((26 * k).dp))
            }
        }
    }
}

/** Compact entry used on Reading DNA. */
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
            Text("PS", fontFamily = FontFamily.Serif, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = palette.onAccent)
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            SectionLabel("Leafwhirl bookplates", palette)
            Text(
                "$earned earned · milestones, streaks, rooms and every week you read",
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
    val sections = remember(earned) {
        val thisMonday = BookplateAwards.weekStart(ReadingDeskLogic.today())
        val weeks = earned.keys.mapNotNull { Bookplates.weekOf(it) }.sortedDescending().take(104).map { Bookplates.weekDef(it) }
        val weekly = if (Bookplates.weekId(thisMonday) in earned) weeks else listOf(Bookplates.weekDef(thisMonday)) + weeks
        val catalogue = Bookplates.catalogue()
        listOf(
            PlateGroup.WEEKLY to weekly,
            PlateGroup.MILESTONES to catalogue.filter { it.group == PlateGroup.MILESTONES },
            PlateGroup.STREAKS to catalogue.filter { it.group == PlateGroup.STREAKS },
            PlateGroup.DISCOVERY to catalogue.filter { it.group == PlateGroup.DISCOVERY },
            // v3.6.6: a plate already earned in a room that has since closed (Midnight Lounge, Clean & Modern) stays.
            PlateGroup.ROOMS to catalogue.filter { it.group == PlateGroup.ROOMS } +
                listOf(AppVisualTheme.MIDNIGHT, AppVisualTheme.CLEAN_MODERN)
                    .filter { Bookplates.roomId(it) in earned }
                    .map { Bookplates.roomDef(it) }
        )
    }
    val total = remember(earned) { Bookplates.earnedCount(earned) }
    // v3.4: sideways phones get a one-line header and smaller plates (more per row) so a whole row fits the height.
    val shortLand = LocalScreenShape.current.isShortLandscape
    FoldSafeDialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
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
                    .padding(if (shortLand) 8.dp else 14.dp)
                    .widthIn(max = if (shortLand) 940.dp else 720.dp)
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
                    .padding(if (shortLand) 14.dp else 18.dp),
                verticalArrangement = Arrangement.spacedBy(if (shortLand) 8.dp else 12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (shortLand) {
                        Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                            SerifHeading("Your bookplates", palette, fontSize = 20, maxLines = 1)
                            Spacer(Modifier.width(12.dp))
                            Text("$total earned", fontSize = 12.sp, color = palette.secondaryText, maxLines = 1)
                        }
                    } else {
                        Column(modifier = Modifier.weight(1f)) {
                            SectionLabel("Leafwhirl", palette)
                            SerifHeading("Your bookplates", palette, fontSize = 24)
                            Text(
                                "$total earned",
                                fontSize = 12.sp,
                                color = palette.secondaryText
                            )
                        }
                    }
                    OutlineButton(text = "Close", onClick = onDismiss, palette = palette, height = 38.dp, fontSize = 12)
                }
                BoxWithConstraints(modifier = Modifier.weight(1f, fill = false)) {
                    val columns = when {
                        shortLand && maxWidth >= 760.dp -> 6
                        shortLand && maxWidth >= 560.dp -> 5
                        shortLand -> 4
                        maxWidth >= 640.dp -> 4
                        maxWidth >= 460.dp -> 3
                        else -> 2
                    }
                    // v3.5.2: lazy rows. Two years of weekly plates plus the catalogue is ~150 plates of canvases;
                    // composing them all at once made the dialog stutter as it opened.
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        sections.forEach { (group, defs) ->
                            if (defs.isNotEmpty()) {
                                item(key = "head_" + group.name) {
                                    val got = defs.count { it.id in earned }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        SectionLabel(group.label, palette, modifier = Modifier.weight(1f))
                                        Text(
                                            if (group == PlateGroup.WEEKLY) "$got kept" else "$got of ${defs.size}",
                                            fontSize = 11.sp,
                                            fontFamily = FontFamily.Serif,
                                            fontStyle = FontStyle.Italic,
                                            color = palette.secondaryText
                                        )
                                    }
                                }
                                val plateRows = defs.chunked(columns)
                                items(plateRows.size, key = { "row_" + group.name + "_" + it }) { ri ->
                                    val row = plateRows[ri]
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
                            }
                        }
                        item(key = "footnote") {
                            Text(
                                "Bookplates are worked out from your own shelf, Reading Desk, Morning Edition reading and rooms. A week counts from Monday to Sunday once you read at least a page. Each plate is dated the day Leafwhirl first saw it.",
                                fontSize = 10.sp,
                                lineHeight = 14.sp,
                                color = palette.secondaryText
                            )
                        }
                    }
                }
            }
        }
    }
    focus?.let { def ->
        BookplateCloseUpDialog(
            palette = palette,
            def = def,
            earnedAt = earned[def.id] ?: 0L,
            onDismiss = { focus = null }
        )
    }
}

/** A quiet close-up of one plate from the collection. */
@Composable
fun BookplateCloseUpDialog(palette: ThemePalette, def: BookplateDef, earnedAt: Long, onDismiss: () -> Unit) {
    val paper = remember(def.id) { Animatable(0f) }
    LaunchedEffect(def.id) { paper.animateTo(1f, tween(durationMillis = 280, easing = FastOutSlowInEasing)) }
    // v3.4: the plate (aspect 0.74) is sized to the height that is really there, Close beside it when sideways.
    val screen = LocalScreenShape.current
    val sideways = screen.isShortLandscape
    val plateWidth = if (sideways) ((screen.heightDp - 56f) * 0.74f).coerceIn(150f, 250f).dp else 250.dp
    FoldSafeDialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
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
            val plate: @Composable () -> Unit = {
                BookplateArt(
                    def = def,
                    earned = true,
                    earnedAt = earnedAt,
                    palette = palette,
                    large = true,
                    modifier = Modifier
                        .width(plateWidth)
                        .graphicsLayer {
                            alpha = paper.value
                            val s = 0.96f + 0.04f * paper.value
                            scaleX = s
                            scaleY = s
                            shadowElevation = 16f * paper.value
                        }
                )
            }
            if (sideways) {
                Row(
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    plate()
                    GoldButton(text = "Close", onClick = onDismiss, palette = palette, height = 48.dp, fontSize = 12)
                }
            } else {
                Column(
                    modifier = Modifier
                        .padding(24.dp)
                        .widthIn(max = 420.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    plate()
                    GoldButton(text = "Close", onClick = onDismiss, palette = palette, height = 44.dp, fontSize = 12)
                }
            }
        }
    }
}

private val EnvelopeBack = Color(0xFFCDB993)
private val EnvelopeFront = Color(0xFFEDE1C6)
private val EnvelopeFlap = Color(0xFFE3D4B2)
private val EnvelopeLine = Color(0xFF8C7454)

/**
 * The award moment: the plate slides out of a paper envelope and settles on the page (calm motion: a fade).
 * [ids] is one queued reveal; several plates become one combined reveal.
 */
@Composable
fun BookplateEnvelopeReveal(
    palette: ThemePalette,
    ids: List<String>,
    earned: Map<String, Long>,
    calmMotion: Boolean,
    onDismiss: () -> Unit,
    onViewCollection: () -> Unit
) {
    val defs = remember(ids) { ids.mapNotNull { Bookplates.byId(it) } }
    val key = remember(ids) { ids.joinToString(",") }
    if (defs.isEmpty()) {
        LaunchedEffect(key) { onDismiss() }
        return
    }
    val appear = remember(key) { Animatable(0f) }
    val flap = remember(key) { Animatable(0f) }
    val rise = remember(key) { Animatable(0f) }
    val settle = remember(key) { Animatable(0f) }
    LaunchedEffect(key, calmMotion) {
        if (calmMotion) {
            flap.snapTo(1f)
            rise.snapTo(1f)
            settle.snapTo(1f)
            appear.animateTo(1f, tween(durationMillis = 320))
        } else {
            appear.animateTo(1f, tween(durationMillis = 420, easing = FastOutSlowInEasing))
            delay(150L)
            flap.animateTo(1f, tween(durationMillis = 520, easing = FastOutSlowInEasing))
            rise.animateTo(1f, tween(durationMillis = 950, easing = FastOutSlowInEasing))
            delay(120L)
            settle.animateTo(1f, tween(durationMillis = 760, easing = FastOutSlowInEasing))
        }
    }
    val flapOpen by remember(key) { derivedStateOf { flap.value > 0.5f } }
    val settling by remember(key) { derivedStateOf { settle.value > 0.02f } }
    val shown = defs.take(3)
    val count = defs.size
    val wax = defs.first().wax
    // v3.4: sideways the envelope stage sits on the left (scaled to the height) with the words and buttons beside it.
    val screen = LocalScreenShape.current
    val sideways = screen.isShortLandscape
    val stageScale = if (sideways) ((screen.heightDp - 24f) / 380f).coerceIn(0.6f, 1f) else 1f

    FoldSafeDialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = appear.value }
                .background(Color.Black.copy(alpha = 0.45f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                ),
            contentAlignment = Alignment.Center
        ) {
            val titleBlock: @Composable () -> Unit = {
                Text(
                    if (count == 1) "A NEW BOOKPLATE" else "A PARCEL OF BOOKPLATES",
                    fontSize = 11.sp,
                    letterSpacing = 3.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.accentHighlight
                )
                Text(
                    if (count == 1) defs.first().title else "You've earned $count bookplates",
                    fontFamily = FontFamily.Serif,
                    fontSize = 24.sp,
                    lineHeight = 29.sp,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            val stageBlock: @Composable () -> Unit = {
                Box(modifier = Modifier.size(300.dp * stageScale, 380.dp * stageScale), contentAlignment = Alignment.Center) {
                    // The stage: envelope back, the open flap, the plates, the envelope pocket and the closed flap.
                    Box(modifier = Modifier.requiredSize(300.dp, 380.dp).graphicsLayer {
                        scaleX = stageScale
                        scaleY = stageScale
                    }) {
                        val envMod = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 16.dp)
                            .width(264.dp)
                            .height(168.dp)
                            .graphicsLayer {
                                val s = settle.value
                                translationY = (1f - appear.value) * 40.dp.toPx() + s * 240.dp.toPx()
                                alpha = (1f - s).coerceIn(0f, 1f)
                            }
                        Canvas(modifier = envMod.zIndex(0f)) {
                            drawRoundRect(EnvelopeBack, cornerRadius = CornerRadius(5.dp.toPx()))
                            drawRect(
                                Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.22f), Color.Transparent), endY = size.height * 0.5f)
                            )
                        }
                        // Flap: hinged on the envelope's top edge; behind the plates once open.
                        Canvas(
                            modifier = envMod
                                .zIndex(if (flapOpen) 0.5f else 3f)
                                .graphicsLayer {
                                    transformOrigin = TransformOrigin(0.5f, 0f)
                                    rotationX = 180f * flap.value
                                    cameraDistance = 14f * density
                                }
                        ) {
                            val w = size.width
                            val h = size.height
                            val p = Path()
                            p.moveTo(0f, 0f)
                            p.lineTo(w, 0f)
                            p.lineTo(w * 0.5f, h * 0.6f)
                            p.close()
                            drawPath(p, EnvelopeFlap)
                            drawPath(p, EnvelopeLine.copy(alpha = 0.55f), style = Stroke(width = 1.dp.toPx()))
                            if (!flapOpen) {
                                val sealR = 17.dp.toPx()
                                translate(left = w * 0.5f - sealR, top = h * 0.6f - sealR * 1.1f) {
                                    drawWaxSealBodyAt(wax, sealR * 2f)
                                }
                            }
                        }
                        // Plates (first one on top).
                        shown.indices.reversed().forEach { i ->
                            val def = shown[i]
                            val n = shown.size
                            val spread = i - (n - 1) / 2f
                            BookplateArt(
                                def = def,
                                earned = true,
                                earnedAt = earned[def.id] ?: System.currentTimeMillis(),
                                palette = palette,
                                textScale = 1.15f,
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .padding(top = 52.dp)
                                    .width(190.dp)
                                    .zIndex(if (settling) 4f + (n - i) else 1f + (n - i) * 0.1f)
                                    .graphicsLayer {
                                        val r = rise.value
                                        val s = settle.value
                                        val inside = 110.dp.toPx()
                                        val out = (-20).dp.toPx()
                                        translationY = (inside + (out - inside) * r) * (1f - s)
                                        translationX = spread * 34.dp.toPx() * s
                                        rotationZ = spread * 6f * s
                                        val sc = 0.58f + 0.42f * s
                                        scaleX = sc
                                        scaleY = sc
                                        alpha = (r * 5f).coerceIn(0f, 1f) * appear.value
                                        shadowElevation = 10f + 8f * s
                                    }
                            )
                        }
                        // Pocket: the front of the envelope, in front of the plates while they are inside.
                        Canvas(modifier = envMod.zIndex(2f)) {
                            val w = size.width
                            val h = size.height
                            val pocket = Path()
                            pocket.moveTo(0f, h * 0.3f)
                            pocket.lineTo(w * 0.5f, h * 0.62f)
                            pocket.lineTo(w, h * 0.3f)
                            pocket.lineTo(w, h)
                            pocket.lineTo(0f, h)
                            pocket.close()
                            drawPath(pocket, EnvelopeFront)
                            drawPath(pocket, EnvelopeLine.copy(alpha = 0.5f), style = Stroke(width = 1.dp.toPx()))
                            drawLine(EnvelopeLine.copy(alpha = 0.3f), Offset(0f, h), Offset(w * 0.5f, h * 0.62f), strokeWidth = 0.8.dp.toPx())
                            drawLine(EnvelopeLine.copy(alpha = 0.3f), Offset(w, h), Offset(w * 0.5f, h * 0.62f), strokeWidth = 0.8.dp.toPx())
                        }
                    }
                }
            }
            val detailBlock: @Composable () -> Unit = {
                val detail = if (count == 1) {
                    defs.first().line
                } else {
                    val names = defs.take(4).joinToString(" · ") { it.title }
                    if (count > 4) "$names and ${count - 4} more" else names
                }
                Text(
                    detail,
                    fontFamily = FontFamily.Serif,
                    fontStyle = FontStyle.Italic,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = Color.White.copy(alpha = 0.88f),
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
            val buttonsBlock: @Composable () -> Unit = {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlineButton(
                        text = "View collection",
                        onClick = onViewCollection,
                        palette = palette,
                        modifier = Modifier.weight(1f),
                        height = 44.dp,
                        fontSize = 12,
                        contentColor = Color.White,
                        borderColor = Color.White.copy(alpha = 0.5f)
                    )
                    GoldButton(
                        text = "Lovely",
                        onClick = onDismiss,
                        palette = palette,
                        modifier = Modifier.weight(1f),
                        height = 44.dp,
                        fontSize = 12
                    )
                }
            }
            if (sideways) {
                Row(
                    modifier = Modifier
                        .padding(horizontal = 20.dp, vertical = 8.dp)
                        .widthIn(max = 820.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    stageBlock()
                    Column(
                        modifier = Modifier
                            .widthIn(max = 380.dp)
                            .verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        titleBlock()
                        detailBlock()
                        buttonsBlock()
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .padding(horizontal = 20.dp, vertical = 16.dp)
                        .widthIn(max = 420.dp)
                        .verticalScroll(rememberScrollState())
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    titleBlock()
                    stageBlock()
                    detailBlock()
                    buttonsBlock()
                }
            }
        }
    }
}

/** A wax seal of diameter [d] drawn at the current origin. */
private fun DrawScope.drawWaxSealBodyAt(wax: Color, d: Float) {
    val r = d / 2f
    drawCircle(Color.Black.copy(alpha = 0.25f), radius = r * 0.92f, center = Offset(r + r * 0.05f, r + r * 0.1f))
    drawCircle(wax, radius = r * 0.9f, center = Offset(r, r))
    drawCircle(lerp(wax, Color.Black, 0.25f), radius = r * 0.62f, center = Offset(r, r), style = Stroke(width = r * 0.08f))
    drawCircle(lerp(wax, Color.White, 0.25f).copy(alpha = 0.5f), radius = r * 0.25f, center = Offset(r * 0.72f, r * 0.7f))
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
        KeepsakeChip(palette, "❦", "Bookplates · $platesEarned", onOpenPlates, Modifier.weight(1f))
    }
}

@Composable
private fun KeepsakeChip(palette: ThemePalette, glyph: String, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(12.dp)
    // v3.6.4: about 40dp tall (was 32) inside a 48dp touch target.
    Row(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(shape)
            .background(palette.cardSurface)
            .border(1.dp, palette.hairline(0.45f), shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 12.dp),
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
