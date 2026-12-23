package com.pageswipe.app

import android.content.Context
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.sign

enum class BookThemeStyle(val label: String, val subtitle: String, val emoji: String) {
    FICTION_MAGIC("Fantasy & Magic", "Wizarding worlds, fantasy quests & wonder", "✨"),
    THRILLERS_TWISTS("Thrillers & Mystery", "Psychological suspense, locked rooms & fast hooks", "🔍"),
    EMOTIONAL_HISTORICAL("Historical & Romance", "Deep human bonds, sweeping eras & heart", "🕯️"),
    LEADERSHIP_MIND("Leadership & Business", "Strategy, habits, money & sharp ideas", "🧭"),
    SCIFI_BIG_IDEAS("Sci-Fi", "Parallel realities, space survival & mind-benders", "🚀"),
    FICTION("Fiction", "Literary and contemporary stories with strong characters", "📖"),
    SELF_HELP("Self-Help", "Practical habits, growth and everyday change", "🌱"),
    PSYCHOLOGY("Psychology", "How minds work, decisions and human behaviour", "🧠"),
    MENTALISM("Performance Mentalism", "Mind reading, magic and the art of influence", "🎩")
}

enum class PacingFilter(val label: String, val shortTag: String) {
    ALL("All Pacing", "All"),
    SLOW_BURN("Slow Burn", "Slow Burn"),
    FAST("Fast", "Fast"),
    BREAKNECK("Breakneck Speed", "Breakneck")
}

enum class MoodContextFilter(val label: String, val badge: String) {
    ALL("Any Mood", "Any"),
    WEEKEND_BINGE("Weekend Binge", "⚡ <340p Fast"),
    MIND_BENDER("Late-Night Mind-Bender", "🧠 High-Cognition"),
    PALETTE_CLEANSER("Palette Cleanser", "🌿 Warm & Crisp"),
    DEEP_NONFICTION("Deep Focus Ideas", "🧭 Strategy & Mind")
}

enum class AppVisualTheme(val label: String, val description: String) {
    VINTAGE_STUDY("Vintage Study", "Aged gray vellum, brass lamp & vinyl record vibes"),
    CLEAN_MODERN("Clean & Modern", "Minimalist crisp book paper & calm contrast"),
    BOTANICAL("Botanical Conservatory", "Soft greens, paper textures and garden calm"),
    MIDNIGHT("Midnight Lounge", "Deep navy reading room with warm lamp light"),
    AMOLED_STARS("AMOLED Night Sky", "Pure black page with a field of stars"),
    GRAND_LIBRARY("The Grand Library", "Mahogany stacks, green banker's lamps and a brass rolling ladder"),
    ENCHANTED_ARCHIVE("The Enchanted Archive", "Floating candles, gliding books and a slowly turning starry ceiling"),
    MONSOON_HAVELI("Monsoon Haveli", "Carved jharokha arches, brass diyas and rain on terracotta"),
    PARIS_BOOKSHOP("Paris Bookshop", "Stacked books, chalkboards and a green-and-gold shopfront at dusk"),
    SCRIPTORIUM("Scriptorium", "Parchment, red-ink rubrics and quiet candlelight"),
    ART_DECO_SALON("Art Deco Salon", "Black lacquer, gold sunbursts and geometric frames"),
    CASTLE_LIBRARY("Castle Library", "Floating candles, owls and moving staircases in an old castle school"),
    MOUNTAIN_CABIN("Mountain Cabin", "A hill-station cabin: snow at the window, a crackling fire and wool blankets"),
    SEASIDE_PORCH("Seaside Reading Porch", "A breezy blue-and-white veranda above a calm sea"),
    KYOTO_TEA_ROOM("Kyoto Tea Room", "Paper screens, tatami and a quiet rain garden"),
    NIGHT_TRAIN("Night Train Cabin", "A wood-panelled sleeper compartment, a reading lamp and passing lights"),
    ANSH_STUDY("Ansh's Study", "The designer's writing desk by lamplight")
}

/**
 * v3.1: themes kept only so saved data still parses (AMOLED_STARS since v2.8.1; Castle and Grand Library since v3.1;
 * the plain Clean & Modern and Midnight Lounge since v3.6.6, see RoomChoice.kt).
 */
val AppVisualTheme.isRetired: Boolean
    get() = this == AppVisualTheme.AMOLED_STARS ||
        this == AppVisualTheme.CASTLE_LIBRARY ||
        this == AppVisualTheme.GRAND_LIBRARY ||
        this == AppVisualTheme.CLEAN_MODERN ||
        this == AppVisualTheme.MIDNIGHT

/** v3.1: the secret room, listed only once it has been found at the end of the Corridor. */
val AppVisualTheme.isSecretRoom: Boolean
    get() = this == AppVisualTheme.ANSH_STUDY

/** Themes offered in pickers: never the retired ones; the secret room only once [unlocked]. */
fun selectableVisualThemesFor(unlocked: Boolean): List<AppVisualTheme> =
    AppVisualTheme.entries.filter { !it.isRetired && (unlocked || !it.isSecretRoom) }

/** Themes offered in pickers before the secret room is found (kept for older callers). */
val selectableVisualThemes: List<AppVisualTheme> = selectableVisualThemesFor(false)

/**
 * Maps retired themes onto their replacement; use wherever a saved theme is read for rendering. v3.6.6: nothing maps
 * onto a plain theme any more (Midnight / AMOLED -> Night Train, Clean & Modern -> Seaside Porch). Whether a reader
 * must pick a new room is decided on the raw saved value (RoomChoice.kt), never on this.
 */
fun AppVisualTheme.retiredMapped(): AppVisualTheme = when (this) {
    AppVisualTheme.AMOLED_STARS, AppVisualTheme.MIDNIGHT -> AppVisualTheme.NIGHT_TRAIN
    AppVisualTheme.CLEAN_MODERN -> AppVisualTheme.SEASIDE_PORCH
    AppVisualTheme.CASTLE_LIBRARY, AppVisualTheme.GRAND_LIBRARY -> AppVisualTheme.ENCHANTED_ARCHIVE
    else -> this
}

/** Painted reading rooms: a backdrop, ambience, the pull-chain lamp and day / night palettes. */
val AppVisualTheme.isRoomTheme: Boolean
    get() = when (this) {
        AppVisualTheme.VINTAGE_STUDY,
        AppVisualTheme.BOTANICAL,
        AppVisualTheme.GRAND_LIBRARY,
        AppVisualTheme.ENCHANTED_ARCHIVE,
        AppVisualTheme.MONSOON_HAVELI,
        AppVisualTheme.PARIS_BOOKSHOP,
        AppVisualTheme.SCRIPTORIUM,
        AppVisualTheme.ART_DECO_SALON,
        AppVisualTheme.CASTLE_LIBRARY,
        AppVisualTheme.MOUNTAIN_CABIN,
        AppVisualTheme.SEASIDE_PORCH,
        AppVisualTheme.KYOTO_TEA_ROOM,
        AppVisualTheme.NIGHT_TRAIN,
        AppVisualTheme.ANSH_STUDY -> true
        AppVisualTheme.CLEAN_MODERN,
        AppVisualTheme.MIDNIGHT,
        AppVisualTheme.AMOLED_STARS -> false
    }

enum class ShelfVibe(val label: String, val shortBadge: String, val weight: Int) {
    UNRATED("Not rated yet", "Unrated", 0),
    LOVED("Hooked!", "Hooked!", 5),
    GOOD("Worth It!", "Worth It!", 2),
    TOO_SLOW("Too Slow for Me!", "Too Slow for Me!", -4),
    DNF("Didn't Finish", "Didn't Finish", -5),
    WANT_TO_READ("Want to read", "Want to Read", 2)
}

enum class AppPhase {
    MAIN_STUDIO
}

data class BookVolume(
    val id: String,
    val title: String,
    val author: String,
    val style: BookThemeStyle,
    val pacing: String,
    val pages: Int,
    val isbn: String = "",
    val customCoverUrl: String? = null,
    val bindingColor: Color = Color(0xFF17253B),
    val foilColor: Color = Color(0xFFE0B85A),
    val synopsis: String,
    val openingHook: String = "",
    val whyMatch: String = "",
    val reviewHighlights: List<String> = emptyList(),
    val ratingSummary: String = "",
    val opennessTrait: Int = 70,
    val cognitionTrait: Int = 70,
    val transportationTrait: Int = 75,
    val socialEmpathyTrait: Int = 70,
    val momentumTrait: Int = 80,
    val vibe: ShelfVibe = ShelfVibe.UNRATED,
    val dnfPercent: Int? = null,
    val isPinnedPriority: Boolean = false,
    val isDismissed: Boolean = false,
    val completed: Boolean = false,
    val isUserAdded: Boolean = false,
    /** When the book was saved to Want to Read (epoch millis); 0 = unknown (older backups). */
    val savedAt: Long = 0L,
    /** How many times the reader swiped this book away. Kept when skipped books are brought back. */
    val skipCount: Int = 0,
    /** When the book was last swiped away (epoch millis); 0 = never / unknown. */
    val dismissedAt: Long = 0L,
    /** When the reader put this book on the Reading Desk (epoch millis); 0 = not being read. */
    val readingStartedAt: Long = 0L,
    /** Page the reader is on (0..pages). */
    val currentPage: Int = 0,
    /** Last time the page number was updated (epoch millis); 0 = never. */
    val lastReadAt: Long = 0L,
    /** Compact per-day reading log (one entry per day the page moved forward), newest last. */
    val readingLog: List<ReadingLogEntry> = emptyList(),
    /** The reader's own saved lines from this book (never generated). */
    val highlights: List<BookHighlight> = emptyList(),
    /** When the reader marked this book as read in PageSwipe (epoch millis); 0 = unknown / older data. */
    val finishedAt: Long = 0L,
    /** v2.7 "Read page one": Google Books preview page when Google reports a viewable preview; "" = none known. */
    val googlePreviewUrl: String = "",
    /** v2.9.1: where the real blurb came from ("Google Books", "Open Library", "Wikipedia (CC BY-SA)"); "" = original text. */
    val synopsisSource: String = "",
    /** v3.1 Reading DNA: every subject tag the catalogue gave this book (lowercase, raw); empty = none known. */
    val subjects: List<String> = emptyList(),
    /** v3.1: when the reader last rated / saved this book (epoch millis); 0 = unknown (counts as "now"). */
    val ratedAt: Long = 0L,
    /** v3.1: pinned by the reader as an all-time favourite (no limit; never fades in the Reading DNA). */
    val isAllTimeFavourite: Boolean = false,
    /** v3.1: how closely the reader looked before swiping it away (TasteEngine.SKIP_*); 0 = unknown / older data. */
    val skipDepth: Int = 0,
    /** v3.1: the match % shown when the reader swiped it (for the DNA accuracy card); -1 = unknown. */
    val shownMatch: Int = -1
) {
    /** On the Reading Desk: started, still on the Want-to-Read shelf and not finished. */
    fun isCurrentlyReading(): Boolean =
        readingStartedAt > 0L && !completed && vibe == ShelfVibe.WANT_TO_READ

    fun resolvedCoverUrl(): String? {
        if (!customCoverUrl.isNullOrBlank()) return customCoverUrl.replace("http://", "https://")
        if (isbn.isNotBlank()) return "https://covers.openlibrary.org/b/isbn/${isbn}-L.jpg?default=false"
        return null
    }

    fun pacingCategory(): PacingFilter {
        val p = pacing.lowercase()
        val m = momentumTrait
        return when {
            p.contains("slow") || m < 65 -> PacingFilter.SLOW_BURN
            p.contains("breakneck") || p.contains("binge") || p.contains("relentless") || m >= 88 -> PacingFilter.BREAKNECK
            else -> PacingFilter.FAST
        }
    }

    fun matchesMood(mood: MoodContextFilter): Boolean = when (mood) {
        MoodContextFilter.ALL -> true
        MoodContextFilter.WEEKEND_BINGE -> pages <= 360 && pacingCategory() != PacingFilter.SLOW_BURN
        MoodContextFilter.MIND_BENDER -> cognitionTrait >= 78 && (style == BookThemeStyle.THRILLERS_TWISTS || style == BookThemeStyle.SCIFI_BIG_IDEAS)
        MoodContextFilter.PALETTE_CLEANSER -> pages <= 350 && socialEmpathyTrait >= 75 && style != BookThemeStyle.THRILLERS_TWISTS
        MoodContextFilter.DEEP_NONFICTION -> style == BookThemeStyle.LEADERSHIP_MIND
    }

    fun seriesRootKey(): String {
        val clean = title.trim()
        val lower = clean.lowercase()
        return when {
            lower.startsWith("harry potter") -> "harry potter"
            lower.contains("wayward pines") || lower.startsWith("pines (") -> "wayward pines"
            lower.contains("murderbot") || lower.startsWith("all systems red") -> "murderbot"
            lower.contains("#") -> lower.substringBefore("(").substringBefore("#").trim()
            lower.contains(":") -> lower.substringBefore(":").trim()
            else -> lower
        }
    }

    fun isPartOfNamedSeries(): Boolean {
        val lower = title.lowercase()
        return lower.startsWith("harry potter") ||
            lower.contains("#") ||
            lower.contains("wayward pines") ||
            lower.contains("murderbot") ||
            lower.contains(":")
    }

    fun greenAndRedFlags(): Pair<String, String> {
        val highlights = effectiveReviewHighlights()
        val green = when {
            pacingCategory() == PacingFilter.BREAKNECK ->
                "High-velocity chapters & rapid turning points ($pages pages)"
            cognitionTrait >= 82 ->
                "Sharp twists & high-concept hooks that reward active thinking"
            socialEmpathyTrait >= 82 ->
                "Rich emotional depth & memorable character relationships"
            else -> highlights.firstOrNull() ?: "Engaging premise in ${style.label}"
        }
        val red = when {
            pacingCategory() == PacingFilter.SLOW_BURN ->
                "Deliberate early setup—takes patience before major turns hit"
            pages >= 520 ->
                "Longer commitment at $pages pages (~${(pages / 45).coerceAtLeast(1)} hrs reading)"
            style == BookThemeStyle.LEADERSHIP_MIND ->
                "Framework-driven non-fiction rather than narrative storytelling"
            highlights.size > 1 -> highlights[1]
            else -> "Best suited when you're in a ${style.label.lowercase()} mood"
        }
        return green to red
    }

    fun effectiveOpeningHook(): String {
        if (openingHook.isNotBlank()) return openingHook
        val cleanPremise = synopsis
            .substringAfter("Premise (Spoiler-Free):", synopsis)
            .substringBefore("Pacing & Vibe:")
            .trim()
        return "\"${cleanPremise.take(230).trimEnd('.')}.\" — Opening atmosphere & premise preview"
    }

    fun effectiveReviewHighlights(): List<String> {
        if (reviewHighlights.isNotEmpty()) return reviewHighlights
        return when (pacingCategory()) {
            PacingFilter.BREAKNECK -> listOf(
                "Readers highlight tight chapter hooks and rapid plot escalation.",
                "Best picked up when you want momentum without long setup detours."
            )
            PacingFilter.SLOW_BURN -> listOf(
                "Readers praise atmospheric world-building and layered character depth.",
                "Takes time to build—best when you're in the mood for a gradual unspool rather than instant speed."
            )
            else -> listOf(
                "Steady progression balancing plot movement with character or idea payoff.",
                "Accessible length and pacing suited to evening reading sessions."
            )
        }
    }
}

/**
 * One calendar day of reading for one book. [day] is LocalDate.toEpochDay(). [timedPages]/[minutes] only
 * count page updates whose reading time could be measured (two updates in the same sitting), for pace.
 */
data class ReadingLogEntry(
    val day: Long,
    val pages: Int,
    val timedPages: Int = 0,
    val minutes: Int = 0,
    /** v2.7: minutes from Focus Sessions with this book (counted for the streak even when no page was noted). */
    val focusMinutes: Int = 0
)

/** A line the reader saved themselves. [page] 0 = no page given. */
data class BookHighlight(
    val id: String,
    val text: String,
    val page: Int = 0,
    val createdAt: Long = 0L
)

data class ReadingDnaSnapshot(
    val openness: Int,
    val needForCognition: Int,
    val narrativeTransportation: Int,
    val socialCognition: Int,
    val pacingMomentum: Int,
    val sampleSize: Int,
    val likedSignals: Int = 0,
    val skippedSignals: Int = 0,
    val dnfSignals: Int = 0,
    val tooSlowSignals: Int = 0
) {
    companion object {
        val neutralBaseline = ReadingDnaSnapshot(
            openness = 50,
            needForCognition = 50,
            narrativeTransportation = 50,
            socialCognition = 50,
            pacingMomentum = 50,
            sampleSize = 0
        )
    }
}

data class ReadingPersonalityProfile(
    val archetypeTitle: String,
    val secondaryBlend: String,
    val scientificSummary: String,
    val readerInsight: String
)

private val SPOILER_SENTENCE_PATTERNS = listOf(
    "in the end",
    "at the end of the novel",
    "at the end of the book",
    "by the end of the story",
    "the ending reveals",
    "the twist reveals",
    "plot twist:",
    "spoiler",
    "turns out to be the killer",
    "is revealed to be the murderer",
    "dies in the final"
)

internal fun sanitizeSpoilerFreeSynopsis(raw: String, maxChars: Int = 920): String {
    if (raw.isBlank()) return ""
    // v3.5.2: tags first, then one shared entity decoder (numeric entities too; "&amp;" last, so "&amp;quot;"
    // stays the literal text "&quot;" instead of being decoded twice).
    var text = SynopsisText.decodeEntities(raw.replace(Regex("<[^>]*>"), " "))
        .replace(Regex("""[\s\u00A0]+"""), " ")
        .trim()

    text = text.replace(
        Regex(
            "^(NEW YORK TIMES BESTSELLER|NATIONAL BESTSELLER|#1 NEW YORK TIMES BESTSELLER|NOW A MAJOR MOTION PICTURE|BOOKER PRIZE WINNER|INTERNATIONAL BESTSELLER)[!•:\\-\\s]*",
            RegexOption.IGNORE_CASE
        ),
        ""
    ).trim()

    val rawSentences = text.split(Regex("(?<=[.!?])\\s+"))
    val safeSentences = mutableListOf<String>()
    var currentLen = 0
    for (s in rawSentences) {
        val cleanS = s.trim()
        if (cleanS.length < 12) continue
        val lower = cleanS.lowercase()
        if (SPOILER_SENTENCE_PATTERNS.any { lower.contains(it) }) continue
        if (currentLen + cleanS.length > maxChars && safeSentences.isNotEmpty()) break
        safeSentences.add(cleanS)
        currentLen += cleanS.length + 1
    }

    val joined = if (safeSentences.isNotEmpty()) safeSentences.joinToString(" ") else SynopsisText.safeTake(text, maxChars)
    return joined.trim().let { if (it.endsWith(".") || it.endsWith("!") || it.endsWith("?")) it else "$it." }
}

internal fun enrichSynopsis(base: String, pacing: String, style: BookThemeStyle, pages: Int): String {
    if (base.contains("Premise (Spoiler-Free):")) return base
    val cleanPremise = sanitizeSpoilerFreeSynopsis(base, maxChars = 920)
    val paceSummary = when {
        pacing.lowercase().contains("slow") ->
            "Deliberate, atmospheric slow-burn pacing ($pages pages) that prioritizes mood, interiority, and gradual tension over quick plot jumps."
        pacing.lowercase().contains("breakneck") || pacing.lowercase().contains("binge") ->
            "Fast, hook-driven momentum ($pages pages) with tight chapter turns and escalating stakes from early on."
        else ->
            "Balanced, steady pacing ($pages pages) pairing clear forward momentum with ${style.label.lowercase()} depth."
    }
    val readerFit = when (style) {
        BookThemeStyle.THRILLERS_TWISTS ->
            "Pick it up for shifting perspectives, psychological suspense, and sharp reveals; skip if you want calm, low-stakes realism."
        BookThemeStyle.LEADERSHIP_MIND ->
            "Pick it up for actionable mental models, behavioral insights, and real-world frameworks; skip if you want pure fiction escape."
        BookThemeStyle.SCIFI_BIG_IDEAS ->
            "Pick it up for high-concept what-if mechanics and speculative stakes; skip if dense conceptual rules feel distracting."
        BookThemeStyle.FICTION_MAGIC ->
            "Pick it up for imaginative world rules and immersive wonder; skip if grounded contemporary realism is your mood."
        BookThemeStyle.EMOTIONAL_HISTORICAL ->
            "Pick it up for deeply drawn relationships, moral tension, and evocative setting; skip if you want nonstop action."
        BookThemeStyle.FICTION ->
            "Pick it up for strong characters and a story that lingers; skip if you want pure plot-driven excitement."
        BookThemeStyle.SELF_HELP ->
            "Pick it up for practical steps you can try this week; skip if you want a story to escape into."
        BookThemeStyle.PSYCHOLOGY ->
            "Pick it up for research-backed insight into how people think and decide; skip if you want fiction."
        BookThemeStyle.MENTALISM ->
            "Pick it up for the craft of influence, misdirection and showmanship; skip if stage tricks bore you."
    }
    return "Premise (Spoiler-Free): $cleanPremise\n\nPacing & Vibe: $paceSummary\n\nBest Fit: $readerFit"
}

private fun bVol(
    id: String,
    title: String,
    author: String,
    style: BookThemeStyle,
    pacing: String,
    pages: Int,
    isbn: String,
    bindingColor: Color,
    foilColor: Color,
    synopsis: String,
    whyMatch: String,
    opennessTrait: Int,
    cognitionTrait: Int,
    transportationTrait: Int,
    socialEmpathyTrait: Int,
    momentumTrait: Int,
    reviews: List<String> = emptyList(),
    ratingSummary: String = ""
): BookVolume = BookVolume(
    id = id,
    title = title,
    author = author,
    style = style,
    pacing = pacing,
    pages = pages,
    isbn = isbn,
    bindingColor = bindingColor,
    foilColor = foilColor,
    synopsis = enrichSynopsis(synopsis, pacing, style, pages),
    whyMatch = whyMatch,
    reviewHighlights = reviews,
    ratingSummary = ratingSummary.ifBlank { "Reader consensus: strong engagement in ${style.label} ($pacing)." },
    opennessTrait = opennessTrait,
    cognitionTrait = cognitionTrait,
    transportationTrait = transportationTrait,
    socialEmpathyTrait = socialEmpathyTrait,
    momentumTrait = momentumTrait
)

object Top100Catalog {
    val allTop100Books: List<BookVolume> = listOf(
        bVol("fm_1", "Harry Potter and the Sorcerer's Stone", "J.K. Rowling", BookThemeStyle.FICTION_MAGIC, "Fast & Enchanting", 309, "9780590353427",
            Color(0xFF4A151B), Color(0xFFFCD34D),
            "An orphaned boy discovers on his eleventh birthday that he is a wizard and enters Hogwarts School of Witchcraft and Wizardry.",
            "Rich magical world-building with immediate warmth and adventure.",
            85, 65, 95, 82, 86,
            listOf("Readers love the cozy discovery of magic and instant charm.", "A lighter, wonder-driven entry point rather than a dark epic."),
            "4.5 ★ • Warm, classic wizarding adventure"),
        bVol("fm_2", "Harry Potter and the Prisoner of Azkaban", "J.K. Rowling", BookThemeStyle.FICTION_MAGIC, "Twisty & Magical", 435, "9780439136365",
            Color(0xFF1E293B), Color(0xFF93C5FD),
            "As an escaped prisoner hunts Harry, secrets about his parents' past and time-bending magic unravel at Hogwarts.",
            "Tight mystery plot woven inside a beloved magical universe.",
            86, 76, 96, 85, 88,
            listOf("Frequently cited as a series highlight for its mystery and tighter stakes.", "Balances school life with genuine suspense."),
            "4.6 ★ • Mystery-driven magical turning point"),
        bVol("fm_3", "Harry Potter and the Goblet of Fire", "J.K. Rowling", BookThemeStyle.FICTION_MAGIC, "High-Stakes Magic", 734, "9780439139601",
            Color(0xFF14332A), Color(0xFF6EE7B7),
            "Harry is mysteriously entered into the perilous Triwizard Tournament as dark forces gather strength.",
            "High-stakes magical trials and escalating suspense.",
            87, 74, 96, 84, 85,
            listOf("Exciting tournament tasks and a major tonal shift toward darker stakes.", "Longer runtime than earlier entries, with plenty of subplot threads."),
            "4.5 ★ • High-stakes trials & darker turn"),
        bVol("fm_4", "The Name of the Wind", "Patrick Rothfuss", BookThemeStyle.FICTION_MAGIC, "Lush & Lyrical", 662, "9780756404741",
            Color(0xFF3B1918), Color(0xFFFDA4AF),
            "A legendary wizard living incognito recounts his youth studying at the University and mastering the naming of things.",
            "Deeply immersive magic system and vivid storytelling.",
            92, 80, 94, 76, 70,
            listOf("Praised for prose style, music/magic lore, and clever University scenes.", "Some readers note slower stretches during academy days."),
            "4.5 ★ • Lyrical prose & clever magic mechanics"),
        bVol("fm_5", "Mistborn: The Final Empire", "Brandon Sanderson", BookThemeStyle.FICTION_MAGIC, "Fast & Clever", 541, "9780765350381",
            Color(0xFF27272A), Color(0xFFE4E4E7),
            "In a world of ash and mist, a street thief discovers Allomancy—the magic of burning metals—and joins a heist to topple an immortal ruler.",
            "Rule-driven magic system paired with a fast heist plot.",
            88, 86, 92, 74, 86,
            listOf("Readers love the clear metal-magic rules and heist payoffs.", "Plot- and system-focused rather than poetic or slow-paced."),
            "4.5 ★ • Crisp magic rules & heist momentum"),
        bVol("fm_6", "The House in the Cerulean Sea", "TJ Klune", BookThemeStyle.FICTION_MAGIC, "Warm & Heartfelt", 398, "9781250217288",
            Color(0xFF133844), Color(0xFF67E8F9),
            "A by-the-book caseworker inspects a classified island orphanage of magical youths and finds an unexpected home.",
            "Uplifting magical realism filled with warmth and found family.",
            84, 62, 90, 94, 78,
            listOf("Widely praised as comfort reading with humor and found-family heart.", "Gentle tone—less suited if you want gritty conflict or rapid twists."),
            "4.4 ★ • Heartwarming found family & gentle humor"),
        bVol("fm_7", "The Invisible Life of Addie LaRue", "V.E. Schwab", BookThemeStyle.FICTION_MAGIC, "Lush & Gripping", 448, "9780765387561",
            Color(0xFF28213A), Color(0xFFD8B4FE),
            "A young woman makes a Faustian bargain to live forever—cursed to be forgotten by everyone she meets until one man remembers.",
            "Romantic, high-concept magic across centuries.",
            90, 72, 92, 88, 76,
            listOf("Captivating central premise about memory and artistic survival.", "Reflective and lyrical—some readers find the middle section unhurried."),
            "4.2 ★ • High-concept curse & atmospheric romance"),
        bVol("fm_8", "The Hobbit", "J.R.R. Tolkien", BookThemeStyle.FICTION_MAGIC, "Classic Quest", 310, "9780547928227",
            Color(0xFF163A24), Color(0xFFFDE68A),
            "Bilbo Baggins is swept from his cozy hobbit-hole into a quest with thirteen dwarves to reclaim a dragon-guarded mountain.",
            "Timeless adventure filled with riddles, rings, and wonder.",
            88, 68, 94, 78, 80,
            listOf("Classic adventure energy with memorable riddles and brisk chapters.", "Plays out like an older fairy-tale journey rather than modern grimdark."),
            "4.3 ★ • Classic adventure & riddlecraft"),
        bVol("fm_9", "Piranesi", "Susanna Clarke", BookThemeStyle.FICTION_MAGIC, "Mysterious & Crisp", 272, "9781635575637",
            Color(0xFF1B3A4B), Color(0xFFBAE6FD),
            "Piranesi inhabits an infinite labyrinth of marble halls and trapped oceans, slowly uncovering who he truly is.",
            "Short, atmospheric mystery-box fantasy.",
            95, 84, 91, 70, 76,
            listOf("Short, distinctive puzzle-mystery that rewards piecing clues together.", "Quiet and contemplative rather than action-heavy."),
            "4.3 ★ • Surreal labyrinth mystery in ~270 pages"),
        bVol("fm_10", "The Night Circus", "Erin Morgenstern", BookThemeStyle.FICTION_MAGIC, "Slow-Burn", 512, "9780307744432",
            Color(0xFF18181B), Color(0xFFD4D4D8),
            "A black-and-white magical circus opens only at night, staging a slow-unfolding duel between two young illusionists.",
            "Dreamy, slow-burn sensory fantasy.",
            91, 64, 88, 72, 42,
            listOf("Readers rave about the aesthetic and sensory imagery of the circus.", "Commonly noted as slow-burn and plot-light—tough if you want fast action."),
            "4.0 ★ • Lush aesthetics, deliberately slow-burn"),
        bVol("fm_11", "Circe", "Madeline Miller", BookThemeStyle.FICTION_MAGIC, "Mythic & Rich", 393, "9780316556347",
            Color(0xFF422006), Color(0xFFFCD34D),
            "Banished to a remote island, the witch Circe hones her craft of herbs and transformation while crossing paths with mortals and gods.",
            "Powerful mythological magic and personal resilience.",
            89, 74, 92, 86, 75,
            listOf("Strong character arc and crisp mythological vignettes.", "Steady, character-driven pacing rather than nonstop plot twists."),
            "4.4 ★ • Mythic character study & quiet strength"),
        bVol("fm_12", "The Magicians", "Lev Grossman", BookThemeStyle.FICTION_MAGIC, "Dark & Clever", 402, "9780452296299",
            Color(0xFF1E293B), Color(0xFF7DD3FC),
            "Quentin Coldwater is admitted to a secret upstate New York college of magic, discovering that fantasy worlds carry real danger.",
            "Modern, sharper take on wizarding schools.",
            88, 82, 86, 74, 78,
            listOf("Subverts idealized fantasy tropes with sharper, more flawed characters.", "Protagonist's angst isn't for everyone, though the magic twists hook many."),
            "3.8 ★ • Edgy, anti-nostalgic magic school"),
        bVol("fm_13", "A Darker Shade of Magic", "V.E. Schwab", BookThemeStyle.FICTION_MAGIC, "Fast & Swashbuckling", 400, "9780765376459",
            Color(0xFF4C0519), Color(0xFFFDA4AF),
            "Kell is one of the last travelers able to step between parallel Londons—until a forbidden black stone pulls him into peril.",
            "Parallel magical worlds with brisk pacing.",
            89, 75, 92, 76, 86,
            listOf("Fun multiverse concept and brisk adventure momentum.", "Action-forward and accessible without heavy lore homework."),
            "4.2 ★ • Parallel Londons & brisk adventure"),
        bVol("fm_14", "The Ocean at the End of the Lane", "Neil Gaiman", BookThemeStyle.FICTION_MAGIC, "Short & Haunting", 181, "9780062255655",
            Color(0xFF172554), Color(0xFF93C5FD),
            "A man returns to his childhood home and remembers the ancient magic and strange neighbors who protected him at age seven.",
            "Compact, haunting fairytale you can finish in a weekend.",
            92, 74, 93, 84, 82,
            listOf("Compact, eerie, and emotionally resonant in a single sitting.", "Lean length means every scene moves quickly."),
            "4.2 ★ • Short, eerie fairytale with strong punch"),
        bVol("fm_15", "Stardust", "Neil Gaiman", BookThemeStyle.FICTION_MAGIC, "Charming & Swift", 248, "9780061689246",
            Color(0xFF2E1065), Color(0xFFE9D5FF),
            "To win his true love's hand, young Tristran crosses a stone wall into Faerie to retrieve a fallen star.",
            "Witty, fast-moving romantic fairytale.",
            88, 66, 91, 80, 84,
            listOf("Playful, quick fairytale adventure with lively side characters.", "Lighthearted fable tone rather than complex political fantasy."),
            "4.1 ★ • Quick, charming fairytale quest"),
        bVol("fm_16", "The Priory of the Orange Tree", "Samantha Shannon", BookThemeStyle.FICTION_MAGIC, "Epic & Sweeping", 848, "9781635570298",
            Color(0xFF7C2D12), Color(0xFFFED7AA),
            "A divided world of dragon-riders and mages must unite before an ancient fire-breathing threat awakens.",
            "Grand-scale high fantasy with dragons and court intrigue.",
            90, 78, 92, 82, 68,
            listOf("Standalone epic with dragons, courts, and multiple viewpoints.", "Substantial length—best if you enjoy long-horizon world-building."),
            "4.2 ★ • Standalone dragon epic with broad scope"),
        bVol("fm_17", "Six of Crows", "Leigh Bardugo", BookThemeStyle.FICTION_MAGIC, "Breakneck Heist", 465, "9781627792127",
            Color(0xFF111827), Color(0xFFFBBF24),
            "Six outcasts with magical and street skills attempt an impossible break-in at the world's most secure fortress.",
            "Fast, clever heist energy with sharp banter.",
            86, 82, 93, 86, 92,
            listOf("High-energy heist planning, sharp dialogue, and crew chemistry.", "Fast-moving and punchy once the crew is assembled."),
            "4.6 ★ • Clever crew heist & sharp momentum"),
        bVol("fm_18", "The Bear and the Nightingale", "Katherine Arden", BookThemeStyle.FICTION_MAGIC, "Folklore & Winter", 323, "9781101885932",
            Color(0xFF0F172A), Color(0xFFBAE6FD),
            "In medieval Russia, a fearless girl who sees household spirits must defend her village from dark frost magic.",
            "Atmospheric Slavic folklore and brave heroine.",
            90, 72, 91, 82, 74,
            listOf("Distinctive winter folklore mood and a spirited lead character.", "More atmospheric and folkloric than fast-paced action."),
            "4.2 ★ • Winter folklore & spirited heroine"),
        bVol("fm_19", "Good Omens", "Terry Pratchett & Neil Gaiman", BookThemeStyle.FICTION_MAGIC, "Witty & Brisk", 432, "9780060853983",
            Color(0xFF3F3F46), Color(0xFFFDE047),
            "An angel and a demon who have grown fond of Earth team up to misplace the Antichrist and stop Armageddon.",
            "Sharp British humor blended with supernatural chaos.",
            91, 80, 88, 78, 84,
            listOf("Witty banter, comedic timing, and inventive apocalyptic satire.", "Humor-driven—great when you want clever laughs with fantasy elements."),
            "4.3 ★ • Witty buddy comedy & apocalypse satire"),
        bVol("fm_20", "The Midnight Library", "Matt Haig", BookThemeStyle.FICTION_MAGIC, "Reflective & Fast", 304, "9780525559474",
            Color(0xFF162436), Color(0xFF93C5FD),
            "Between life and death, Nora enters a magical library where every book lets her experience another life she could have lived.",
            "Accessible speculative premise with fast chapters.",
            84, 70, 87, 88, 84,
            listOf("Short chapters and an easy-to-follow premise about regret and choices.", "Direct and reflective rather than intricate fantasy."),
            "4.0 ★ • Short chapters & life-path premise"),

        bVol("tt_1", "The Silent Patient", "Alex Michaelides", BookThemeStyle.THRILLERS_TWISTS, "Sharp & Twisty", 336, "9781250301697",
            Color(0xFF4C1420), Color(0xFFFDA4AF),
            "A famous painter shoots her husband five times and never speaks again—until a forensic therapist becomes obsessed with her motive.",
            "Razor-sharp psychological mystery with a standout twist.",
            76, 86, 92, 88, 92,
            listOf("Fast read with a major twist that makes readers rethink earlier scenes.", "Polarizing ending for some, though widely praised for page-turning speed."),
            "4.1 ★ • Psychological mystery with big twist"),
        bVol("tt_2", "The Housemaid", "Freida McFadden", BookThemeStyle.THRILLERS_TWISTS, "Bingeable", 338, "9781538742570",
            Color(0xFF3E101D), Color(0xFFFBCFE8),
            "Millie accepts a live-in housemaid job for a wealthy family, only to realize the locked attic door hides sinister secrets.",
            "Ultra-fast chapters and addictive domestic suspense.",
            72, 78, 91, 84, 96,
            listOf("Short chapters and twisty escalation designed for quick reading sessions.", "Straightforward domestic thriller—best for pure speed and suspense."),
            "4.3 ★ • Fast domestic suspense & quick twists"),
        bVol("tt_3", "Verity", "Colleen Hoover", BookThemeStyle.THRILLERS_TWISTS, "Bingeable", 336, "9781538724736",
            Color(0xFF3B1224), Color(0xFFFDA4AF),
            "Hired to complete an injured author's bestselling series, Lowen discovers a chilling unfinished autobiography in the study.",
            "Relentless page-turner with dark psychological hooks.",
            74, 78, 93, 85, 95,
            listOf("High tension and dark manuscript reveals keep momentum high.", "Provocative and intense—not subtle literary fiction."),
            "4.4 ★ • Dark suspense & addictive pacing"),
        bVol("tt_4", "Gone Girl", "Gillian Flynn", BookThemeStyle.THRILLERS_TWISTS, "Sharp & Twisty", 432, "9780307588371",
            Color(0xFF3B1518), Color(0xFFFCA5A5),
            "When Amy Dunne vanishes on her fifth wedding anniversary, every clue points toward her husband—until the narrative flips.",
            "Masterclass in unreliable narrators and mid-book reversals.",
            80, 88, 92, 90, 90,
            listOf("Sharp psychological bite and a midpoint pivot that reframes the story.", "Cynical and dark—great if you like sharp, unsettling twists."),
            "4.1 ★ • Unreliable narrators & sharp pivot"),
        bVol("tt_5", "The Family Upstairs", "Lisa Jewell", BookThemeStyle.THRILLERS_TWISTS, "Bingeable", 352, "9781501190100",
            Color(0xFF2D1B36), Color(0xFFE9D5FF),
            "Inheriting a Chelsea mansion on her 25th birthday unlocks the dark cult history of the babies found inside years earlier.",
            "Layered domestic mystery with gripping dual timelines.",
            78, 82, 90, 86, 89,
            listOf("Creepy family secrets revealed across shifting perspectives.", "Moves quickly once the past-and-present threads lock together."),
            "4.1 ★ • Dark family secrets & shifting POVs"),
        bVol("tt_6", "Behind Closed Doors", "B.A. Paris", BookThemeStyle.THRILLERS_TWISTS, "Breakneck", 304, "9781250132369",
            Color(0xFF3F1D18), Color(0xFFFED7AA),
            "Jack and Grace appear to be the perfect couple—until you notice Grace never answers a phone and the bedroom windows have bars.",
            "High-tension psychological suspense you can finish in two sittings.",
            72, 76, 92, 84, 96,
            listOf("Immediate threat setup and tense cat-and-mouse momentum.", "High-stress suspense—best when you want an intense, fast thriller."),
            "4.0 ★ • Tense domestic trap & fast read"),
        bVol("tt_7", "The Girl on the Train", "Paula Hawkins", BookThemeStyle.THRILLERS_TWISTS, "Sharp & Twisty", 336, "9781594634024",
            Color(0xFF1F2937), Color(0xFFE5E7EB),
            "Watching a seemingly golden couple from her commuter train each morning pulls Rachel into a missing-person investigation.",
            "Fractured memory and unreliable viewpoints that keep you guessing.",
            75, 82, 89, 86, 88,
            listOf("Moody suburban mystery driven by memory gaps and misdirection.", "Some readers find the narrator frustrating, though the mystery hooks many."),
            "3.9 ★ • Memory-gap mystery & unreliable POV"),
        bVol("tt_8", "Sometimes I Lie", "Alice Feeney", BookThemeStyle.THRILLERS_TWISTS, "Sharp & Twisty", 387, "9781250144843",
            Color(0xFF3A1829), Color(0xFFF9A8D4),
            "Amber is in a coma: she can't move or speak, she hears everything around her, and she suspects her husband is hiding the truth.",
            "Claustrophobic twist thriller with clever misdirection.",
            78, 85, 90, 84, 90,
            listOf("Clever setup with diary entries and twists stacked toward the end.", "Works best if you enjoy twisty thrillers over realistic procedural detail."),
            "4.0 ★ • Coma premise & layered twists"),
        bVol("tt_9", "The Maidens", "Alex Michaelides", BookThemeStyle.THRILLERS_TWISTS, "Sharp & Twisty", 352, "9781250304452",
            Color(0xFF2A193D), Color(0xFFC4B5FD),
            "At Cambridge University, a group therapist investigates a secret society of students linked to ritualistic murders.",
            "Academic mystery with short chapters and a twist finale.",
            78, 84, 88, 86, 88,
            listOf("Quick, dark-academia mystery with short chapters.", "More atmospheric and twist-focused than a gritty detective investigation."),
            "3.7 ★ • Dark-academia mystery & quick pace"),
        bVol("tt_10", "The Guest List", "Lucy Foley", BookThemeStyle.THRILLERS_TWISTS, "Bingeable", 320, "9780062868930",
            Color(0xFF1C2D3A), Color(0xFFBAE6FD),
            "A storm cuts off a remote Irish island during a celebrity wedding—and one guest turns up dead.",
            "Classic locked-island whodunit with fast alternating chapters.",
            74, 80, 90, 84, 92,
            listOf("Classic isolated whodunit setup with alternating character chapters.", "Easy to fly through; character cast is large so you track several threads."),
            "4.0 ★ • Isolated island whodunit"),
        bVol("tt_11", "Sharp Objects", "Gillian Flynn", BookThemeStyle.THRILLERS_TWISTS, "Dark & Intense", 254, "9780307341556",
            Color(0xFF421824), Color(0xFFFBCFE8),
            "A reporter returns to her Missouri hometown to cover two murders and confronts her own family's psychological ghosts.",
            "Compact, razor-edged psychological noir.",
            80, 85, 90, 88, 88,
            listOf("Short, unsettling psychological thriller with a memorable final punch.", "Bleak and intense—best when you want sharp noir without bloat."),
            "4.0 ★ • Short, dark psychological noir"),
        bVol("tt_12", "The Couple Next Door", "Shari Lapena", BookThemeStyle.THRILLERS_TWISTS, "Breakneck", 320, "9780735221086",
            Color(0xFF3B1A26), Color(0xFFFDA4AF),
            "When a baby vanishes during a dinner party next door, every neighbor's alibi begins to crack.",
            "Rapid-fire domestic twists on nearly every page.",
            70, 78, 89, 82, 95,
            listOf("Fast, plot-first thriller with frequent suspicion shifts.", "Prioritizes speed and twists over deep literary reflection."),
            "3.9 ★ • Rapid-fire domestic suspicion"),
        bVol("tt_13", "The Woman in the Window", "A.J. Finn", BookThemeStyle.THRILLERS_TWISTS, "Hitchcockian", 429, "9780062678416",
            Color(0xFF1E293B), Color(0xFF93C5FD),
            "An agoraphobic child psychologist spies on her new neighbors across the street and witnesses something she wasn't meant to see.",
            "Classic Rear-Window suspense with unreliable perception.",
            76, 82, 90, 84, 86,
            listOf("Classic paranoia and observation thriller that builds tension steadily.", "Some readers spot twists early, while others enjoy the ride."),
            "3.9 ★ • Paranoia & classic thriller tension"),
        bVol("tt_14", "And Then There Were None", "Agatha Christie", BookThemeStyle.THRILLERS_TWISTS, "Masterpiece Mystery", 272, "9780062073488",
            Color(0xFF18181B), Color(0xFFFDE047),
            "Ten strangers lured to an isolated island mansion are accused of past crimes—and eliminated one by one.",
            "The blueprint for every locked-room thriller ever written.",
            80, 90, 92, 80, 92,
            listOf("Tightly plotted island mystery with relentless suspense and classic craft.", "Lean, propulsive, and widely considered peak mystery storytelling."),
            "4.3 ★ • Tight island mystery & classic craft"),
        bVol("tt_15", "The Murder of Roger Ackroyd", "Agatha Christie", BookThemeStyle.THRILLERS_TWISTS, "Genius Twist", 288, "9780062073563",
            Color(0xFF292524), Color(0xFFFCD34D),
            "Hercule Poirot comes out of retirement in an English village to solve a blackmail-driven murder with one of mystery fiction's boldest twists.",
            "Unmatched puzzle-box detective craft.",
            80, 92, 89, 82, 86,
            listOf("Famous for fair-play clueing and an audacious mystery twist.", "Best for readers who love clever deduction and puzzle structure."),
            "4.2 ★ • Fair-play clues & bold twist"),
        bVol("tt_16", "Rock Paper Scissors", "Alice Feeney", BookThemeStyle.THRILLERS_TWISTS, "Twisty Weekend", 304, "9781250266101",
            Color(0xFF1E1B4B), Color(0xFFC4B5FD),
            "A workaholic screenwriter and his wife win a weekend getaway to a remote Scottish chapel—where neither is who they claim.",
            "Snowbound isolation and clever anniversary secrets.",
            76, 84, 90, 84, 90,
            listOf("Snowy isolation mood with escalating marriage secrets.", "Brisk and twisty with a punchy ending."),
            "4.0 ★ • Snowbound secrets & brisk twists"),
        bVol("tt_17", "The Push", "Ashley Audrain", BookThemeStyle.THRILLERS_TWISTS, "Gripping Drama", 307, "9781984881663",
            Color(0xFF450A0A), Color(0xFFFCA5A5),
            "A tense psychological portrait of motherhood as Blythe begins to suspect something is deeply wrong with her young daughter.",
            "Visceral, fast-moving emotional thriller.",
            78, 80, 91, 92, 90,
            listOf("Emotionally gripping and tense from early chapters.", "Heavy psychological themes around family and guilt."),
            "4.1 ★ • Visceral psychological tension"),
        bVol("tt_18", "The Thursday Murder Club", "Richard Osman", BookThemeStyle.THRILLERS_TWISTS, "Clever & Warm", 382, "9781984880987",
            Color(0xFF14532D), Color(0xFFBBF7D0),
            "Four spirited retirees in a peaceful English village meet weekly to investigate unsolved murders—until a real one lands on their doorstep.",
            "Witty, warm mystery with sharp deduction.",
            78, 82, 88, 90, 84,
            listOf("Charming cast, dry wit, and cozy-meets-clever mystery solving.", "Warm and character-rich rather than dark or gritty."),
            "4.1 ★ • Witty cast & clever cozy mystery"),
        bVol("tt_19", "Da Vinci Code", "Dan Brown", BookThemeStyle.THRILLERS_TWISTS, "Breakneck", 489, "9780307474278",
            Color(0xFF422006), Color(0xFFFDE68A),
            "A midnight murder inside the Louvre launches symbologist Robert Langdon on a code-breaking race across Paris and London.",
            "Short cliffhanger chapters and non-stop puzzle momentum.",
            82, 84, 91, 70, 96,
            listOf("Engineered for speed with short chapters and constant clue chases.", "Pure thriller momentum—best when you want fast-paced escapism."),
            "3.9 ★ • Non-stop clue chase & short chapters"),
        bVol("tt_20", "How to Kill Men and Get Away With It", "Katy Brent", BookThemeStyle.THRILLERS_TWISTS, "Darkly Funny", 352, "9780008548360",
            Color(0xFF4C0519), Color(0xFFFBCFE8),
            "A darkly comedic thriller following an influencer who accidentally becomes a vigilante serial killer and has to cover her tracks.",
            "Sharp, irreverent dark humor with brisk pacing.",
            82, 76, 89, 80, 92,
            listOf("Snappy, darkly comedic tone that moves at a fast clip.", "Satirical and irreverent—not a serious crime procedural."),
            "4.0 ★ • Darkly funny & fast-moving"),

        bVol("eh_1", "The Stationery Shop of Tehran", "Marjan Kamali", BookThemeStyle.EMOTIONAL_HISTORICAL, "Rich & Heartfelt", 320, "9781489293572",
            Color(0xFF4A2B12), Color(0xFFFCD34D),
            "Separated on the eve of their marriage during the 1953 coup in Tehran, Roya and Bahman reunite sixty years later.",
            "Tender, unforgettable story of lost love and resilience.",
            82, 68, 92, 96, 80,
            listOf("Deeply moving emotional arc grounded in historical upheaval.", "Bittersweet and romantic—ideal for heartfelt historical fiction."),
            "4.3 ★ • Heartfelt historical romance & reunion"),
        bVol("eh_2", "As Long as the Lemon Trees Grow", "Zoulfa Katouh", BookThemeStyle.EMOTIONAL_HISTORICAL, "Sweeping & Moving", 432, "9780316351393",
            Color(0xFF3D2912), Color(0xFFFDE68A),
            "In war-torn Homs, a young pharmacy student torn between duty and survival meets a boy fighting to keep hope alive.",
            "Deeply moving emotional stakes with vivid humanity.",
            84, 70, 94, 96, 84,
            listOf("Urgent emotional stakes and memorable human warmth under pressure.", "Emotionally heavy at times, balanced by hope and connection."),
            "4.5 ★ • High emotional stakes & hope"),
        bVol("eh_3", "A Thousand Splendid Suns", "Khaled Hosseini", BookThemeStyle.EMOTIONAL_HISTORICAL, "Sweeping & Moving", 384, "9781594483851",
            Color(0xFF4A2518), Color(0xFFFDE68A),
            "Two generations of Afghan women form an unbreakable bond across three decades of upheaval, sacrifice, and courage.",
            "Profound emotional power and unforgettable characters.",
            82, 72, 95, 98, 84,
            listOf("Powerful bond between characters that stays with readers long after.", "Deeply moving and intense—requires emotional bandwidth."),
            "4.4 ★ • Unforgettable bond & sweeping heart"),
        bVol("eh_4", "The Kite Runner", "Khaled Hosseini", BookThemeStyle.EMOTIONAL_HISTORICAL, "Sweeping & Moving", 371, "9781594631931",
            Color(0xFF1E3A5F), Color(0xFF93C5FD),
            "A haunting story of childhood friendship, betrayal, and a decades-long journey toward redemption across Kabul and California.",
            "Gripping emotional momentum that stays with you for years.",
            82, 74, 94, 96, 86,
            listOf("Strong narrative pull around loyalty, guilt, and redemption.", "Emotionally gripping from the opening chapters."),
            "4.3 ★ • Friendship, regret & redemption arc"),
        bVol("eh_5", "The Shadow of the Wind", "Carlos Ruiz Zafón", BookThemeStyle.EMOTIONAL_HISTORICAL, "Lush & Gripping", 487, "9780143034902",
            Color(0xFF382414), Color(0xFFFCD34D),
            "In 1945 Barcelona, young Daniel selects a mysterious novel in the Cemetery of Forgotten Books and uncovers a labyrinth of love and tragedy.",
            "Blends gothic mystery with rich post-war emotional drama.",
            88, 80, 94, 90, 82,
            listOf("Rich gothic atmosphere mixed with a gripping book-within-a-book mystery.", "Lush and dramatic—great if you love moody historical storytelling."),
            "4.5 ★ • Gothic Barcelona & book mystery"),
        bVol("eh_6", "The Nightingale", "Kristin Hannah", BookThemeStyle.EMOTIONAL_HISTORICAL, "Lush & Gripping", 440, "9780312577223",
            Color(0xFF2B2338), Color(0xFFE9D5FF),
            "Two estranged sisters in Nazi-occupied France take vastly different paths of courage and resistance to survive.",
            "High-stakes wartime drama with powerful sisterhood arcs.",
            80, 72, 94, 95, 86,
            listOf("Compelling sister dynamic and rising resistance tension.", "Emotional and dramatic—a classic historical page-turner."),
            "4.6 ★ • Wartime resistance & sisterhood drama"),
        bVol("eh_7", "All the Light We Cannot See", "Anthony Doerr", BookThemeStyle.EMOTIONAL_HISTORICAL, "Poetic & Sweeping", 531, "9781501173219",
            Color(0xFF1E293B), Color(0xFFBAE6FD),
            "The paths of a blind French girl and a gifted German orphan boy collide in occupied Saint-Malo during World War II.",
            "Short, luminous chapters weaving fate and empathy.",
            86, 76, 93, 94, 78,
            listOf("Short chapters and vivid sensory detail make a long book feel approachable.", "Poetic and poignant rather than plot-twist driven."),
            "4.3 ★ • Short chapters & vivid WWII tapestry"),
        bVol("eh_8", "The Book Thief", "Markus Zusak", BookThemeStyle.EMOTIONAL_HISTORICAL, "Heartbreaking & Vivid", 552, "9780375842207",
            Color(0xFF27272A), Color(0xFFFCA5A5),
            "Narrated by Death, young Liesel steals books in 1939 Germany and shares their words with neighbors and a hidden Jewish boxer.",
            "Unforgettable voice celebrating the saving power of stories.",
            88, 76, 94, 96, 78,
            listOf("Distinctive narrator voice and fierce love for words and community.", "Poignant and memorable; takes a bit of room to build its world."),
            "4.4 ★ • Distinct voice & love of words"),
        bVol("eh_9", "The Palace of Illusions", "Chitra Banerjee Divakaruni", BookThemeStyle.EMOTIONAL_HISTORICAL, "Mythic & Intimate", 360, "9780307455925",
            Color(0xFF4C1D95), Color(0xFFFDE68A),
            "The Mahabharata retold through the eyes of Panchaali—her fiery birth, complex marriages, friendships, and role in a world-altering war.",
            "Intimate psychological reimagining of an epic classic.",
            88, 78, 92, 94, 82,
            listOf("Fresh, candid perspective on familiar epic figures and loyalties.", "Engaging blend of personal emotion and grand mythological stakes."),
            "4.2 ★ • Intimate epic retelling with strong voice"),
        bVol("eh_10", "The Forest of Enchantments", "Chitra Banerjee Divakaruni", BookThemeStyle.EMOTIONAL_HISTORICAL, "Poignant & Strong", 368, "9789353025984",
            Color(0xFF14532D), Color(0xFFBBF7D0),
            "Sita writes her own story of the Ramayana, illuminating duty, love, exile, and quiet strength.",
            "Deeply empathetic voice bringing fresh perspective to timeless myth.",
            86, 76, 91, 95, 80,
            listOf("Thoughtful focus on inner strength, exile, and relationship dynamics.", "Steady, reflective storytelling rooted in classic myth."),
            "4.1 ★ • Reflective mythic perspective"),
        bVol("eh_11", "The Seven Husbands of Evelyn Hugo", "Taylor Jenkins Reid", BookThemeStyle.EMOTIONAL_HISTORICAL, "Glamorous & Gripping", 389, "9781501161933",
            Color(0xFF064E3B), Color(0xFF6EE7B7),
            "Reclusive Old Hollywood icon Evelyn Hugo finally tells her life story to an unknown magazine reporter—revealing a shocking tie.",
            "Addictive storytelling with sharp emotional turns.",
            80, 72, 93, 92, 90,
            listOf("Glamorous Hollywood backdrop and addictive chapter-to-chapter pull.", "High emotional drama and secrets revealed decade by decade."),
            "4.4 ★ • Addictive life story & big reveal"),
        bVol("eh_21", "The Vegetarian", "Han Kang", BookThemeStyle.EMOTIONAL_HISTORICAL, "Haunting & Taut", 208, "9781101906118",
            Color(0xFF1F362B), Color(0xFFA7F3D0),
            "In modern-day Seoul, Yeong-hye—an ordinary, dutiful wife—has a series of disturbing, blood-soaked dreams and abruptly decides to stop eating meat altogether. Told across three linked perspectives by her husband, her brother-in-law, and her sister, her quiet act of bodily refusal unravels family bonds and exposes the suffocating pressures of conformity and desire.",
            "International Booker Prize-winning psychological and literary novella with unforgettable imagery.",
            91, 84, 85, 86, 74,
            listOf("International Booker Prize winner praised for spare, hypnotic prose and psychological tension.", "Short and intense at ~208 pages, told from three distinct family viewpoints."),
            "4.1 ★ • International Booker Prize Winner"),
        bVol("eh_12", "Pachinko", "Min Jin Lee", BookThemeStyle.EMOTIONAL_HISTORICAL, "Multi-Generational", 490, "9781455563920",
            Color(0xFF1E3A8A), Color(0xFF93C5FD),
            "Across four generations in 20th-century Korea and Japan, one family endures exile, sacrifice, and quiet triumph.",
            "Sweeping human saga rooted in dignity and perseverance.",
            84, 76, 91, 95, 76,
            listOf("Sweeping family saga that reads smoothly across decades.", "Best if you enjoy multi-generational life arcs over single-plot thrillers."),
            "4.4 ★ • Multi-generational family saga"),
        bVol("eh_13", "A Man Called Ove", "Fredrik Backman", BookThemeStyle.EMOTIONAL_HISTORICAL, "Warm & Witty", 337, "9781476738024",
            Color(0xFF472118), Color(0xFFFCA5A5),
            "A grumpy widower's rigid daily inspection routine is dismantled when a boisterous young family moves in next door.",
            "Laugh-out-loud warmth paired with genuine heartbreak.",
            78, 66, 90, 96, 84,
            listOf("Funny curmudgeon humor that gradually opens into real heart.", "Warm and accessible; great tone shift from gruff to tender."),
            "4.4 ★ • Gruff humor & genuine heart"),
        bVol("eh_14", "The Song of Achilles", "Madeline Miller", BookThemeStyle.EMOTIONAL_HISTORICAL, "Lyrical & Moving", 378, "9780062060624",
            Color(0xFF365314), Color(0xFFFEF08A),
            "Told by Patroclus, the devotion between an exiled prince and the golden warrior Achilles unfolds toward the Trojan War.",
            "Passionate, devastating retelling of Greek legend.",
            86, 72, 94, 95, 80,
            listOf("Tender, tragic devotion set against growing war pressures.", "Emotionally immersive and easy to get swept up in."),
            "4.4 ★ • Tender, tragic mythic romance"),
        bVol("eh_15", "Before We Were Strangers", "Renée Carlino", BookThemeStyle.EMOTIONAL_HISTORICAL, "Heartfelt & Brisk", 336, "9781501105777",
            Color(0xFF3F2329), Color(0xFFFDA4AF),
            "Fifteen years after losing touch in New York, two former lovers reconnect through a missed-connection ad.",
            "Bittersweet second-chance story with brisk chapters.",
            76, 62, 88, 92, 86,
            listOf("Quick, emotional read centered on second chances and past choices.", "Light on complex plotting—focused on feelings and reconnection."),
            "4.1 ★ • Quick, emotional second-chance story"),
        bVol("eh_16", "Never Let Me Go", "Kazuo Ishiguro", BookThemeStyle.EMOTIONAL_HISTORICAL, "Haunting & Subtle", 288, "9781400078776",
            Color(0xFF2C2638), Color(0xFFD8B4FE),
            "Former students of an idyllic English boarding school piece together the quiet, unsettling truth of their purpose.",
            "Quietly devastating exploration of memory and humanity.",
            88, 82, 90, 94, 72,
            listOf("Subtle, haunting reveal that lingers well after finishing.", "Restrained and melancholic—not fast-action thriller pacing."),
            "3.8 ★ • Quiet, haunting & melancholic"),
        bVol("eh_17", "The Alchemist", "Paulo Coelho", BookThemeStyle.EMOTIONAL_HISTORICAL, "Fable & Soul", 208, "9780062315007",
            Color(0xFF4A3114), Color(0xFFFDE68A),
            "An Andalusian shepherd journeys to the Egyptian pyramids in search of treasure and discovers his Personal Legend.",
            "Short, timeless parable about purpose and listening to your heart.",
            84, 68, 86, 84, 86,
            listOf("Very short parable read that reads like a philosophical fable.", "Works best as a quick, reflective parable rather than realistic drama."),
            "3.9 ★ • Short parable on purpose"),
        bVol("eh_18", "Where the Crawdads Sing", "Delia Owens", BookThemeStyle.EMOTIONAL_HISTORICAL, "Atmospheric Mystery", 384, "9780735219090",
            Color(0xFF14532D), Color(0xFFBAE6FD),
            "Raised alone in the North Carolina marshes, Kya becomes a suspect when a local town golden boy is found dead.",
            "Combines coming-of-age solitude with a courtroom mystery.",
            82, 74, 91, 88, 80,
            listOf("Strong marsh setting paired with a mystery thread.", "Blends nature writing, coming-of-age, and suspense."),
            "4.4 ★ • Marsh atmosphere & mystery thread"),
        bVol("eh_19", "Eleanor Oliphant Is Completely Fine", "Gail Honeyman", BookThemeStyle.EMOTIONAL_HISTORICAL, "Quirky & Touching", 336, "9780735220690",
            Color(0xFF1E3A8A), Color(0xFFFDE047),
            "Socially awkward Eleanor lives by a strict schedule until a small act of kindness cracks open her lonely world.",
            "Compassionate, humorous portrait of healing and connection.",
            80, 72, 89, 95, 82,
            listOf("Dry humor paired with a surprisingly moving back-story reveal.", "Engaging character voice that grows warmer as the book progresses."),
            "4.3 ★ • Dry wit & emotional growth"),
        bVol("eh_20", "The Guernsey Literary and Potato Peel Pie Society", "Mary Ann Shaffer", BookThemeStyle.EMOTIONAL_HISTORICAL, "Charming & Warm", 274, "9780385341004",
            Color(0xFF3F2E1D), Color(0xFFFED7AA),
            "In 1946 London, a writer exchanges letters with an eccentric island book club formed during the German occupation.",
            "Witty epistolary charm celebrating books and resilience.",
            82, 70, 88, 92, 84,
            listOf("Upbeat letter format with endearing eccentric characters.", "Gentle, cozy historical read rather than high-adrenaline drama."),
            "4.2 ★ • Cozy letter format & bookish charm"),

        bVol("lm_1", "Extreme Ownership", "Jocko Willink & Leif Babin", BookThemeStyle.LEADERSHIP_MIND, "Crisp & Practical", 320, "9781250067050",
            Color(0xFF133A2E), Color(0xFF6EE7B7),
            "Navy SEAL combat leaders translate high-stakes battlefield lessons into clear accountability and decentralized command for teams.",
            "Zero-fluff leadership principles backed by vivid real stories.",
            74, 86, 82, 80, 92,
            listOf("Direct, no-nonsense accountability rules anchored by concrete stories.", "Repetitive if read straight through in one sitting—best applied in chunks."),
            "4.3 ★ • Direct accountability & field stories"),
        bVol("lm_2", "The Dichotomy of Leadership", "Jocko Willink & Leif Babin", BookThemeStyle.LEADERSHIP_MIND, "Crisp & Practical", 320, "9781250195777",
            Color(0xFF1E293B), Color(0xFF93C5FD),
            "How great leaders balance opposing forces—caring deeply while enforcing standards, leading while stepping back.",
            "Nuanced follow-up on practical leadership balance.",
            76, 88, 80, 84, 90,
            listOf("Adds nuance and trade-off awareness missing from binary leadership advice.", "Helpful for managers navigating tension between control and autonomy."),
            "4.4 ★ • Nuanced trade-offs for team leads"),
        bVol("lm_3", "The Courage to Be Disliked", "Ichiro Kishimi", BookThemeStyle.LEADERSHIP_MIND, "Punchy Dialogue", 288, "9781501197277",
            Color(0xFF243447), Color(0xFF93C5FD),
            "A dialogue between a philosopher and a young man exploring Adlerian psychology, personal agency, and letting go of external approval.",
            "Fast, conversational format that reframes interpersonal stress.",
            86, 90, 82, 88, 90,
            listOf("Conversational Q&A structure makes heavy psychology read quickly.", "Some ideas feel provocative or blunt—great for sparking reflection."),
            "4.1 ★ • Conversational psychology & agency"),
        bVol("lm_4", "The Difficulty of Being Good", "Gurcharan Das", BookThemeStyle.LEADERSHIP_MIND, "Ethical Depth", 434, "9780198063810",
            Color(0xFF422006), Color(0xFFFCD34D),
            "Examines real-world dharma, moral dilemmas, and leadership ethics through the flawed characters of the Mahabharata.",
            "Connects ancient Indian epic dilemmas to modern work and ethics.",
            88, 92, 84, 90, 78,
            listOf("Thoughtful bridge between epic moral dilemmas and modern judgment.", "Deeper and more reflective than quick productivity checklists."),
            "4.2 ★ • Ethics, dharma & real-world judgment"),
        bVol("lm_5", "The 5 Dysfunctions of a Team", "Patrick Lencioni", BookThemeStyle.LEADERSHIP_MIND, "Crisp Fable", 229, "9780787960759",
            Color(0xFF17362C), Color(0xFF6EE7B7),
            "A sharp leadership fable dissecting trust, healthy conflict, commitment, and accountability inside executive teams.",
            "Reads like a story while giving an immediately usable team model.",
            76, 84, 84, 88, 94,
            listOf("Short fable format makes the team pyramid easy to remember and use.", "Fictionalized workplace setting is brief and practical rather than deep drama."),
            "4.1 ★ • Short team fable & clear model"),
        bVol("lm_6", "The Advantage", "Patrick Lencioni", BookThemeStyle.LEADERSHIP_MIND, "Crisp & Practical", 240, "9780470941522",
            Color(0xFF1B3644), Color(0xFF7DD3FC),
            "Why organizational health and team clarity beat every other competitive advantage—with a clear playbook to align leaders.",
            "Direct, actionable blueprint for cohesive teams.",
            75, 86, 78, 84, 92,
            listOf("Focused on alignment, clarity, and team health over flashy strategy.", "Crisp and tactical for leaders managing alignment."),
            "4.1 ★ • Organizational clarity & alignment"),
        bVol("lm_7", "Radical Candor", "Kim Scott", BookThemeStyle.LEADERSHIP_MIND, "Crisp & Practical", 272, "9781250103505",
            Color(0xFF3B2814), Color(0xFFFCD34D),
            "How managers can care personally while challenging directly so direct reports grow without micromanagement.",
            "Practical coaching scripts and feedback frameworks for managers.",
            78, 84, 80, 92, 90,
            listOf("Clear framework for feedback and coaching without harshness or ruinous empathy.", "Practical manager examples; some readers find early anecdotes wordy."),
            "4.0 ★ • Feedback & coaching framework"),
        bVol("lm_8", "Atomic Habits", "James Clear", BookThemeStyle.LEADERSHIP_MIND, "Ultra-Actionable", 320, "9780735211292",
            Color(0xFF1E293B), Color(0xFFFCD34D),
            "How tiny 1% system adjustments and identity shifts compound into remarkable personal and professional habits.",
            "Crisp chapters packed with immediate behavioral takeaways.",
            76, 84, 80, 76, 94,
            listOf("Structured, scannable chapters with clear habit-loop mechanics.", "Familiar concepts if you already read habit books, though cleanly organized."),
            "4.4 ★ • Structured habit systems & takeaways"),
        bVol("lm_9", "Thinking, Fast and Slow", "Daniel Kahneman", BookThemeStyle.LEADERSHIP_MIND, "Deep Psychology", 499, "9780374533557",
            Color(0xFF33291E), Color(0xFFE5D5B7),
            "Nobel laureate Daniel Kahneman unpacks System 1 intuition and System 2 deliberate reasoning—and the biases that trip us up.",
            "Foundational cognitive science on human judgment and bias.",
            86, 96, 78, 82, 74,
            listOf("Comprehensive look at cognitive biases and decision traps.", "Dense and thorough—best taken gradually rather than rushed."),
            "4.2 ★ • Deep cognitive bias & decision science"),
        bVol("lm_10", "The Psychology of Money", "Morgan Housel", BookThemeStyle.LEADERSHIP_MIND, "Short & Insightful", 256, "9780857197689",
            Color(0xFF14532D), Color(0xFF86EFAC),
            "Nineteen short stories exploring how ego, pride, patience, and human behavior shape financial decisions far more than spreadsheets.",
            "Bite-sized chapters blending storytelling with behavioral insight.",
            80, 86, 84, 82, 94,
            listOf("Short, punchy essays that read quickly and stick in memory.", "Big-picture mindset shifts rather than technical financial formulas."),
            "4.3 ★ • Short essays on behavior & money"),
        bVol("lm_11", "Start with Why", "Simon Sinek", BookThemeStyle.LEADERSHIP_MIND, "Inspiring & Clear", 256, "9781591846444",
            Color(0xFF1E3A8A), Color(0xFF93C5FD),
            "Why inspiring leaders and organizations communicate from purpose outward rather than starting with features.",
            "Clear Golden Circle framework for motivating teams.",
            78, 80, 80, 84, 88,
            listOf("Memorable framing around purpose and why people rally behind ideas.", "Repeats its core thesis across several case examples."),
            "4.1 ★ • Purpose framing & team motivation"),
        bVol("lm_12", "Dare to Lead", "Brené Brown", BookThemeStyle.LEADERSHIP_MIND, "Empathetic & Bold", 320, "9780399592522",
            Color(0xFF4C1D95), Color(0xFFE9D5FF),
            "Research-backed guide to brave leadership, psychological safety, tough conversations, and building trust.",
            "Grounds emotional intelligence in concrete leadership habits.",
            80, 82, 82, 94, 86,
            listOf("Actionable language for hard conversations, trust, and accountability.", "Values- and culture-centered leadership guide."),
            "4.2 ★ • Trust, candor & brave leadership habits"),
        bVol("lm_13", "Multipliers", "Liz Wiseman", BookThemeStyle.LEADERSHIP_MIND, "Sharp & Practical", 336, "9780061964398",
            Color(0xFF0F766E), Color(0xFF99F6E4),
            "Contrasts leaders who drain intelligence from rooms with Multipliers who amplify the capability of everyone around them.",
            "Essential shift from individual contributor to talent amplifier.",
            78, 86, 80, 88, 88,
            listOf("Sharp contrast between accidental diminisher habits and talent-multiplying ones.", "Very relevant when growing teams and coaching others."),
            "4.2 ★ • Amplifying team capability"),
        bVol("lm_14", "The Making of a Manager", "Julie Zhuo", BookThemeStyle.LEADERSHIP_MIND, "Relatable & Crisp", 288, "9780735219564",
            Color(0xFF312E81), Color(0xFFC7D2FE),
            "A candid field guide to transitioning from individual contributor to leading people, running 1:1s, and hiring well.",
            "Tactical, modern advice for new and growing team managers.",
            78, 82, 82, 90, 92,
            listOf("Honest, practical notes on 1:1s, feedback, and first-time management bumps.", "Clear and approachable without corporate jargon."),
            "4.3 ★ • Practical guide for leading people"),
        bVol("lm_15", "Never Split the Difference", "Chris Voss", BookThemeStyle.LEADERSHIP_MIND, "Gripping & Tactical", 288, "9780062407801",
            Color(0xFF18181B), Color(0xFFFCA5A5),
            "A former FBI hostage negotiator shares tactical empathy, mirroring, and calibrated questions for high-stakes conversations.",
            "Reads like a thriller while teaching real negotiation psychology.",
            80, 88, 88, 92, 94,
            listOf("High-tension negotiation stories paired with concrete phrasing techniques.", "Fast and engaging—easy to test techniques in everyday talks."),
            "4.4 ★ • Tactical empathy & negotiation stories"),
        bVol("lm_16", "Influence", "Robert Cialdini", BookThemeStyle.LEADERSHIP_MIND, "Classic Psychology", 336, "9780061241895",
            Color(0xFF3F2E1D), Color(0xFFFCD34D),
            "The seven universal principles of persuasion—reciprocity, commitment, social proof, authority, liking, scarcity, and unity.",
            "Landmark behavioral psychology study on why people say yes.",
            82, 92, 80, 88, 84,
            listOf("Classic research examples showing how everyday persuasion triggers work.", "Informative and eye-opening for spotting influence tactics."),
            "4.4 ★ • Classic persuasion & social psychology"),
        bVol("lm_17", "Man's Search for Meaning", "Viktor E. Frankl", BookThemeStyle.LEADERSHIP_MIND, "Profound & Short", 184, "9780807014271",
            Color(0xFF27272A), Color(0xFFE4E4E7),
            "Psychiatrist Viktor Frankl's memoir of surviving Nazi concentration camps and his logotherapy insight on finding purpose in suffering.",
            "Short, life-anchoring classic on resilience and inner freedom.",
            86, 88, 90, 94, 86,
            listOf("Brief, profound, and deeply moving in both its memoir and psychology halves.", "Heavy subject matter, yet remarkably clear and enduring."),
            "4.4 ★ • Short, profound resilience classic"),
        bVol("lm_18", "Deep Work", "Cal Newport", BookThemeStyle.LEADERSHIP_MIND, "Focused & Sharp", 304, "9781455586691",
            Color(0xFF1E293B), Color(0xFF7DD3FC),
            "Rules for focused cognitive success in a distracted world—protecting blocks of deep concentration for high-value output.",
            "Practical playbook for protecting focus and deep thinking.",
            78, 90, 78, 70, 88,
            listOf("Clear argument for uninterrupted focus blocks in noisy work environments.", "Actionable routines for cutting shallow busywork."),
            "4.2 ★ • Protecting deep focus & output"),
        bVol("lm_19", "Turn the Ship Around!", "L. David Marquet", BookThemeStyle.LEADERSHIP_MIND, "Empowering Story", 272, "9781591846406",
            Color(0xFF0C4A6E), Color(0xFFBAE6FD),
            "How a nuclear submarine captain replaced top-down orders with leader-leader intent to turn the worst-performing ship into the best.",
            "Concrete real-world story on empowering teams to own decisions.",
            80, 86, 86, 86, 90,
            listOf("Specific 'I intend to...' language shifts that build team ownership.", "Engaging real-world case study of shifting from command to intent."),
            "4.4 ★ • Leader-leader intent & ownership"),
        bVol("lm_20", "Grit", "Angela Duckworth", BookThemeStyle.LEADERSHIP_MIND, "Research-Driven", 352, "9781501111112",
            Color(0xFF451A03), Color(0xFFFDE68A),
            "Psychologist Angela Duckworth reveals why passion and long-term perseverance beat raw talent alone.",
            "Engaging behavioral research on deliberate practice and stamina.",
            78, 86, 82, 82, 86,
            listOf("Readable interviews and studies on long-term commitment.", "Straightforward takeaway on sustained effort over quick brilliance."),
            "4.1 ★ • Long-term perseverance & stamina"),

        bVol("sf_1", "Dark Matter", "Blake Crouch", BookThemeStyle.SCIFI_BIG_IDEAS, "Breakneck", 342, "9781101904220",
            Color(0xFF17253B), Color(0xFFE0B85A),
            "Jason Dessen is abducted into an alternate version of his life and must navigate quantum superposition to return to his family.",
            "Relentless quantum-multiverse thriller with emotional core.",
            94, 90, 96, 82, 98,
            listOf("Propulsive thriller pacing with a high-stakes multiverse premise.", "Action- and plot-driven—great when you want fast sci-fi suspense."),
            "4.1 ★ • Fast multiverse thriller"),
        bVol("sf_2", "Recursion", "Blake Crouch", BookThemeStyle.SCIFI_BIG_IDEAS, "Breakneck", 336, "9781524759780",
            Color(0xFF113537), Color(0xFF5EEAD4),
            "A neuroscientist's memory-reactivation chair accidentally allows people to rewrite the past—shattering collective reality.",
            "Mind-bending time-and-memory thriller with breakneck velocity.",
            94, 92, 96, 84, 98,
            listOf("Twist-heavy memory and timeline thriller that escalates rapidly.", "Mind-bending final act; best if you enjoy high-speed speculative twists."),
            "4.2 ★ • Memory-timeline thriller & fast twists"),
        bVol("sf_3", "Project Hail Mary", "Andy Weir", BookThemeStyle.SCIFI_BIG_IDEAS, "Fast & Clever", 496, "9780593135204",
            Color(0xFF1E224A), Color(0xFFC4B5FD),
            "Ryland Grace wakes up alone aboard a deep-space ship with amnesia and must solve an extinction-level solar mystery.",
            "Inventive science problem-solving and unforgettable friendship.",
            92, 94, 95, 84, 92,
            listOf("Upbeat problem-solving, clever science puzzles, and a memorable partnership.", "Moves briskly for a nearly 500-page space adventure."),
            "4.5 ★ • Clever space puzzles & upbeat heart"),
        bVol("sf_4", "Upgrade", "Blake Crouch", BookThemeStyle.SCIFI_BIG_IDEAS, "Breakneck", 352, "9780593157534",
            Color(0xFF1A2B3C), Color(0xFF93C5FD),
            "After a gene-editing attack rewires his brain, Logan Ramsay becomes exponentially smarter—and hunted by the architect behind it.",
            "High-speed bio-thriller exploring human cognitive evolution.",
            92, 90, 93, 76, 96,
            listOf("Fast chase thriller with big questions about cognitive enhancement.", "Punchy and action-oriented from early chapters."),
            "3.9 ★ • Fast bio-thriller & mind evolution"),
        bVol("sf_5", "The Martian", "Andy Weir", BookThemeStyle.SCIFI_BIG_IDEAS, "Fast & Clever", 387, "9780553418026",
            Color(0xFF4A2511), Color(0xFFFDBA74),
            "Left behind on Mars after a dust storm, botanist-engineer Mark Watney uses chemistry, grit, and dry humor to survive.",
            "Witty, high-stakes engineering survival that never drags.",
            88, 92, 94, 78, 92,
            listOf("Sarcastic logbook voice paired with clever survival problem-solving.", "Very entertaining if you like resourceful engineering under pressure."),
            "4.4 ★ • Witty survival & clever engineering"),
        bVol("sf_6", "Pines (Wayward Pines #1)", "Blake Crouch", BookThemeStyle.SCIFI_BIG_IDEAS, "Breakneck", 320, "9781612183954",
            Color(0xFF14332A), Color(0xFF6EE7B7),
            "Secret Service agent Ethan Burke wakes up in an idyllic Idaho town surrounded by an electrified fence where nobody can leave.",
            "Pure mystery-box adrenaline with a huge sci-fi reveal.",
            90, 86, 94, 74, 96,
            listOf("Fast mystery-box hook that races toward a big sci-fi explanation.", "Short and punchy—ideal for quick binge reading."),
            "4.0 ★ • Mystery-box town & fast reveal"),
        bVol("sf_7", "The Three-Body Problem", "Cixin Liu", BookThemeStyle.SCIFI_BIG_IDEAS, "Cosmic & Deep", 400, "9780765382030",
            Color(0xFF1E293B), Color(0xFF7DD3FC),
            "A secret Cold War astrophysics project makes first contact with an alien civilization facing chaotic three-sun extinction.",
            "Mind-expanding physics concepts on an epic cosmic scale.",
            96, 96, 88, 72, 82,
            listOf("Grand physics ideas and a chilling cosmic scale.", "More idea- and concept-driven than character-intimacy driven."),
            "4.4 ★ • Cosmic scale & big physics ideas"),
        bVol("sf_8", "Ready Player One", "Ernest Cline", BookThemeStyle.SCIFI_BIG_IDEAS, "Breakneck", 384, "9780307887443",
            Color(0xFF2E1A47), Color(0xFFD8B4FE),
            "In 2045, humanity escapes into the OASIS virtual universe, where a hidden Easter egg hunt decides the fate of the grid.",
            "Fast-paced VR treasure hunt packed with puzzles and momentum.",
            90, 84, 94, 74, 94,
            listOf("Fast quest structure full of challenges and retro references.", "Light, fast-moving adventure best if retro pop culture appeals to you."),
            "4.2 ★ • Fast virtual hunt & puzzle momentum"),
        bVol("sf_9", "All Systems Red (Murderbot #1)", "Martha Wells", BookThemeStyle.SCIFI_BIG_IDEAS, "Short & Witty", 144, "9781250186928",
            Color(0xFF2A1F3D), Color(0xFFC4B5FD),
            "A self-aware security android hacks its own governor module—and mostly just wants to binge-watch serials while protecting its crew.",
            "Crisp, hilarious 144-page sci-fi novella you can finish tonight.",
            88, 84, 90, 84, 94,
            listOf("Dry, deadpan narrator and brisk novella pacing with zero filler.", "Great quick read between longer books."),
            "4.2 ★ • Dry wit & crisp novella speed"),
        bVol("sf_10", "Exhalation", "Ted Chiang", BookThemeStyle.SCIFI_BIG_IDEAS, "Brilliant Stories", 352, "9781101947883",
            Color(0xFF1E293B), Color(0xFFFDE68A),
            "Nine dazzling speculative stories exploring free will, digital pets, memory perfection, and parallel-world communication.",
            "Every story delivers a sharp philosophical and scientific spark.",
            96, 96, 88, 82, 86,
            listOf("Each story tackles a distinct philosophical/scientific angle cleanly.", "Short-story format makes it easy to read one piece at a time."),
            "4.5 ★ • Sharp idea stories & philosophical bite"),
        bVol("sf_11", "Stories of Your Life and Others", "Ted Chiang", BookThemeStyle.SCIFI_BIG_IDEAS, "Mind-Expanding", 281, "9781101972120",
            Color(0xFF172554), Color(0xFF93C5FD),
            "Includes the inspiration for Arrival—linguistics, alien perception of time, and deeply human choices.",
            "Emotionally resonant hard-idea sci-fi.",
            95, 95, 90, 86, 84,
            listOf("Combines rigorous speculative concepts with genuine emotional weight.", "Thought-provoking stories that reward sitting with the ending."),
            "4.4 ★ • Big ideas paired with human heart"),
        bVol("sf_12", "Dune", "Frank Herbert", BookThemeStyle.SCIFI_BIG_IDEAS, "Epic World", 688, "9780441172719",
            Color(0xFF78350F), Color(0xFFFDE68A),
            "On the desert planet Arrakis, young Paul Atreides navigates imperial betrayal, ecology, and prophetic destiny.",
            "Monumental sci-fi politics, strategy, and world-building.",
            94, 90, 92, 76, 74,
            listOf("Deep ecology, politics, and desert world-building on a grand scale.", "Dense and deliberate—best when you want deep world immersion."),
            "4.3 ★ • Monumental world-building & politics"),
        bVol("sf_13", "Ender's Game", "Orson Scott Card", BookThemeStyle.SCIFI_BIG_IDEAS, "Tactical & Fast", 324, "9780812550702",
            Color(0xFF0F172A), Color(0xFF38BDF8),
            "A gifted boy is recruited to an orbital Battle School to train through zero-gravity war games for humanity's survival.",
            "Sharp tactical games and psychological depth.",
            88, 90, 93, 84, 92,
            listOf("Engaging battle-room strategy and brisk, competitive momentum.", "Focused on tactics, pressure, and psychological strain."),
            "4.3 ★ • Tactical games & fast momentum"),
        bVol("sf_14", "Children of Time", "Adrian Tchaikovsky", BookThemeStyle.SCIFI_BIG_IDEAS, "Evolutionary Epic", 600, "9780316452502",
            Color(0xFF14532D), Color(0xFF86EFAC),
            "The last remnants of humanity encounter a terraformed world where an accelerated evolutionary experiment took an unexpected turn.",
            "Bold, inventive evolutionary science fiction.",
            96, 94, 90, 76, 80,
            listOf("Inventive alien/evolutionary perspective across long time spans.", "Big sci-fi concepts; pacing alternates between human ship and world arc."),
            "4.3 ★ • Inventive evolutionary sci-fi"),
        bVol("sf_15", "The Hitchhiker's Guide to the Galaxy", "Douglas Adams", BookThemeStyle.SCIFI_BIG_IDEAS, "Absurd & Quick", 224, "9780345391803",
            Color(0xFF1E3A8A), Color(0xFFFDE047),
            "Seconds before Earth is demolished for a hyperspace bypass, Arthur Dent is rescued by an alien researcher with a towel.",
            "Fast, iconic comic sci-fi.",
            94, 82, 88, 72, 90,
            listOf("Absurdist jokes, quick gags, and breezy space-faring chaos.", "Purely comedic sci-fi—skip if you want serious tension."),
            "4.2 ★ • Absurdist comedy & quick read"),
        bVol("sf_16", "Flowers for Algernon", "Daniel Keyes", BookThemeStyle.SCIFI_BIG_IDEAS, "Heartbreaking Genius", 311, "9780156030304",
            Color(0xFF27272A), Color(0xFFE5E7EB),
            "An experimental surgery triples Charlie Gordon's IQ, chronicled through his own progress reports as his mind expands.",
            "Unforgettable blend of cognitive science and deep empathy.",
            90, 90, 94, 96, 84,
            listOf("Progress-report format makes Charlie's shift visceral and moving.", "Emotionally poignant—combines intellect with deep empathy."),
            "4.4 ★ • Moving intelligence & empathy arc"),
        bVol("sf_17", "1984", "George Orwell", BookThemeStyle.SCIFI_BIG_IDEAS, "Chilling Classic", 328, "9780451524935",
            Color(0xFF3F3F46), Color(0xFFFCA5A5),
            "Under the total surveillance of Big Brother, Winston Smith risks everything for forbidden thought and truth.",
            "Timeless dystopian warning on language, truth, and power.",
            88, 92, 90, 84, 84,
            listOf("Sharp ideas about surveillance, language control, and power.", "Bleak and claustrophobic—a classic cautionary read."),
            "4.2 ★ • Sharp surveillance & power classic"),
        bVol("sf_18", "Brave New World", "Aldous Huxley", BookThemeStyle.SCIFI_BIG_IDEAS, "Visionary", 288, "9780060850524",
            Color(0xFF1E293B), Color(0xFF93C5FD),
            "A futuristic society engineered for effortless pleasure and conditioning confronts a visitor who values real feeling.",
            "Piercing critique of comfort, conditioning, and freedom.",
            90, 92, 86, 80, 82,
            listOf("Thought-provoking look at manufactured comfort and conformity.", "Idea-rich satire rather than action-driven plot."),
            "4.0 ★ • Visionary conditioning & freedom critique"),
        bVol("sf_19", "The Giver", "Lois Lowry", BookThemeStyle.SCIFI_BIG_IDEAS, "Crisp & Moving", 240, "9780544336261",
            Color(0xFF18181B), Color(0xFFBAE6FD),
            "In a colorless community without pain or choice, twelve-year-old Jonas is chosen to receive the memories of humanity's past.",
            "Short, gripping classic about memory and emotion.",
            86, 82, 92, 90, 90,
            listOf("Short, crisp read where the mystery of erased memory builds fast.", "Accessible and emotionally resonant."),
            "4.1 ★ • Short, gripping memory dystopia"),
        bVol("sf_20", "Red Rising", "Pierce Brown", BookThemeStyle.SCIFI_BIG_IDEAS, "Relentless", 382, "9780345539809",
            Color(0xFF7F1D1D), Color(0xFFFCA5A5),
            "A low-caste Mars miner infiltrates the ruling elite's brutal war academy to spark a revolution from within.",
            "High-adrenaline sci-fi rebellion with non-stop momentum.",
            88, 82, 94, 80, 96,
            listOf("High-intensity academy rivalry and relentless forward drive.", "Fast, aggressive pacing—ideal when you want high-adrenaline momentum."),
            "4.3 ★ • Relentless pace & high-stakes rivalry"),

        bVol("fi_5", "Normal People", "Sally Rooney", BookThemeStyle.FICTION, "Quiet & Intimate", 273, "9781984822178",
            Color(0xFF334155), Color(0xFFCBD5E1),
            "Two Irish teenagers from different social worlds move in and out of each other's lives through college.",
            "Sharp dialogue and honest portraits of young relationships.",
            80, 76, 78, 90, 62),
        bVol("fi_6", "Lessons in Chemistry", "Bonnie Garmus", BookThemeStyle.FICTION, "Witty & Warm", 390, "",
            Color(0xFF713F12), Color(0xFFFDE68A),
            "A 1950s chemist is pushed into hosting a TV cooking show and turns it into a platform for science and change.",
            "Sharp, funny and quietly radical.",
            78, 70, 82, 88, 72),
        bVol("fi_7", "Tomorrow, and Tomorrow, and Tomorrow", "Gabrielle Zevin", BookThemeStyle.FICTION, "Heartfelt & Layered", 416, "",
            Color(0xFF1E3A5F), Color(0xFFBFDBFE),
            "Two friends design video games together over decades, through friendship, loss and ambition.",
            "A big-hearted novel about creativity and friendship.",
            82, 72, 80, 92, 68),
        bVol("fi_8", "Remarkably Bright Creatures", "Shelby Van Pelt", BookThemeStyle.FICTION, "Gentle & Curious", 384, "",
            Color(0xFF365314), Color(0xFFD9F99D),
            "A widow and an octopus at an aquarium connect over a mystery that reaches into both their pasts.",
            "A warm, quirky story with a touch of mystery.",
            76, 66, 84, 90, 64),
        bVol("fi_9", "Klara and the Sun", "Kazuo Ishiguro", BookThemeStyle.FICTION, "Quiet & Reflective", 303, "",
            Color(0xFF581C87), Color(0xFFE9D5FF),
            "An artificial friend observes the human family she serves and questions what it means to love.",
            "A calm, thoughtful novel about love and what it means to be human.",
            84, 80, 74, 86, 62),
        bVol("fi_10", "The Testaments", "Margaret Atwood", BookThemeStyle.FICTION, "Sharp & Sweeping", 432, "",
            Color(0xFF7C2D12), Color(0xFFFED7AA),
            "Years after the events of The Handmaid's Tale, new voices reveal the cracks in Gilead.",
            "A sharp, sweeping sequel with plenty of intrigue.",
            84, 78, 80, 72, 82),

        bVol("sh_1", "The 7 Habits of Highly Effective People", "Stephen R. Covey", BookThemeStyle.SELF_HELP, "Structured & Practical", 372, "9781982137274",
            Color(0xFF14532D), Color(0xFFBBF7D0),
            "A classic framework of seven principles for building character, priorities and lasting effectiveness.",
            "A clear playbook for personal habits and priorities.",
            72, 78, 70, 70, 80),
        bVol("sh_2", "The Power of Habit", "Charles Duhigg", BookThemeStyle.SELF_HELP, "Crisp & Practical", 375, "9781400069286",
            Color(0xFF0F766E), Color(0xFF99F6E4),
            "Explores how habits form, how they can be changed, and why small routines drive big results.",
            "Real examples that make habit change feel doable.",
            74, 80, 72, 68, 84),
        bVol("sh_3", "Essentialism", "Greg McKeown", BookThemeStyle.SELF_HELP, "Punchy & Focused", 272, "9780804137386",
            Color(0xFF1F2937), Color(0xFFE5E7EB),
            "A disciplined approach to doing less, but better, by choosing what truly matters.",
            "Helps you cut the noise and protect your time.",
            70, 76, 66, 66, 86),
        bVol("sh_4", "Mindset", "Carol S. Dweck", BookThemeStyle.SELF_HELP, "Research-Driven", 320, "9780345472328",
            Color(0xFF4C1D95), Color(0xFFDDD6FE),
            "Introduces the growth mindset and how beliefs about ability shape learning and resilience.",
            "Simple research that changes how you approach challenges.",
            76, 82, 68, 72, 70),
        bVol("sh_5", "Make Time", "Jake Knapp & John Zeratsky", BookThemeStyle.SELF_HELP, "Quick & Actionable", 256, "9780525572428",
            Color(0xFF9A3412), Color(0xFFFED7AA),
            "A practical method for choosing one daily focus and protecting it from distraction.",
            "Short, hands-on experiments you can try today.",
            70, 72, 66, 64, 90),
        bVol("sh_6", "Think Like a Monk", "Jay Shetty", BookThemeStyle.SELF_HELP, "Warm & Reflective", 288, "9781982118418",
            Color(0xFF854D0E), Color(0xFFFEF08A),
            "Lessons from monastic life on purpose, calm and service, applied to everyday routines.",
            "Gentle, reflective guidance for a calmer routine.",
            80, 70, 72, 84, 60),

        bVol("ps_1", "Predictably Irrational", "Dan Ariely", BookThemeStyle.PSYCHOLOGY, "Witty & Curious", 384, "9780061353246",
            Color(0xFF1E40AF), Color(0xFFBFDBFE),
            "Experiments reveal the surprising, predictable ways people make irrational decisions.",
            "Fun experiments that explain everyday choices.",
            82, 86, 74, 76, 78),
        bVol("ps_2", "Quiet", "Susan Cain", BookThemeStyle.PSYCHOLOGY, "Reflective & Deep", 333, "9780307352156",
            Color(0xFF3F3F46), Color(0xFFD4D4D8),
            "A look at the power of introverts in a world that prizes being outgoing.",
            "Thoughtful research on temperament and how we work.",
            78, 84, 72, 86, 58),
        bVol("ps_3", "Blink", "Malcolm Gladwell", BookThemeStyle.PSYCHOLOGY, "Snappy & Punchy", 296, "9780316010665",
            Color(0xFF075985), Color(0xFFBAE6FD),
            "Explores how split-second judgments can be as accurate as careful deliberation.",
            "Short, vivid stories about intuition.",
            76, 84, 80, 70, 90),
        bVol("ps_4", "Emotional Intelligence", "Daniel Goleman", BookThemeStyle.PSYCHOLOGY, "Clear & Practical", 384, "9780553383713",
            Color(0xFF9D174D), Color(0xFFFBCFE8),
            "Why emotional awareness and empathy can matter more than raw IQ in work and life.",
            "A readable case for emotional skills.",
            74, 80, 70, 88, 68),
        bVol("ps_5", "The Body Keeps the Score", "Bessel van der Kolk", BookThemeStyle.PSYCHOLOGY, "Dense & Careful", 464, "9780143127741",
            Color(0xFF065F46), Color(0xFFA7F3D0),
            "How trauma reshapes the body and brain, and the approaches that help people heal.",
            "Deep, careful science for readers ready for a heavy topic.",
            70, 88, 68, 84, 60),
        bVol("ps_6", "Stumbling on Happiness", "Daniel Gilbert", BookThemeStyle.PSYCHOLOGY, "Witty & Clear", 320, "",
            Color(0xFF78350F), Color(0xFFFDE68A),
            "Why the mind is poor at predicting what will make us happy, and what that means for our choices.",
            "Accessible psychology on the gap between expectation and reality.",
            72, 82, 76, 84, 66),

        bVol("pm_1", "Tricks of the Mind", "Derren Brown", BookThemeStyle.MENTALISM, "Sharp & Playful", 320, "",
            Color(0xFF312E81), Color(0xFFC7D2FE),
            "The illusionist explains the psychology behind his tricks and how attention can be guided.",
            "Behind-the-curtain look at how mentalists think.",
            84, 86, 80, 70, 84),
        bVol("pm_3", "Pre-Suasion", "Robert Cialdini", BookThemeStyle.MENTALISM, "Classic & Clear", 400, "",
            Color(0xFF7F1D1D), Color(0xFFFECACA),
            "How the moments before a decision shape what people choose, and how to shape those moments.",
            "Practical influence tactics with a showman's clarity.",
            76, 84, 70, 82, 80),
        bVol("pm_4", "Impro", "Keith Johnstone", BookThemeStyle.MENTALISM, "Playful & Bold", 208, "",
            Color(0xFF4338CA), Color(0xFFA5B4FC),
            "A classic on improvisation, status and spontaneity, full of ideas for performers.",
            "Playful insight into status, trust and performance.",
            86, 74, 84, 80, 78)
    )
}

object ReadingDnaEngine {
    // Computes DNA across ALL rated books (including DNF % drop-offs) and pushes it away from what the reader rejects.
    fun computeDna(
        books: List<BookVolume>,
        baselineDna: ReadingDnaSnapshot = ReadingDnaSnapshot.neutralBaseline
    ): ReadingDnaSnapshot {
        val rated = books.filter {
            it.vibe == ShelfVibe.LOVED ||
                it.vibe == ShelfVibe.GOOD ||
                it.vibe == ShelfVibe.WANT_TO_READ ||
                it.vibe == ShelfVibe.TOO_SLOW ||
                it.vibe == ShelfVibe.DNF
        }
        val skipped = books.filter { it.vibe == ShelfVibe.UNRATED && TasteEngine.effectiveSkips(it) > 0 }
        if (rated.isEmpty() && skipped.isEmpty()) {
            return baselineDna.copy(
                sampleSize = 0,
                likedSignals = 0,
                skippedSignals = 0,
                dnfSignals = 0,
                tooSlowSignals = 0
            )
        }

        // Per-trait weighted means seeded with the baseline (weight 2). Likes pull every trait toward the book;
        // Too Slow / DNF are direct pace verdicts (momentum only) — their other traits enter via the dislike push.
        val sums = doubleArrayOf(
            baselineDna.openness * 2.0,
            baselineDna.needForCognition * 2.0,
            baselineDna.narrativeTransportation * 2.0,
            baselineDna.socialCognition * 2.0,
            baselineDna.pacingMomentum * 2.0
        )
        val weights = doubleArrayOf(2.0, 2.0, 2.0, 2.0, 2.0)

        for (b in rated) {
            when (b.vibe) {
                ShelfVibe.LOVED, ShelfVibe.GOOD, ShelfVibe.WANT_TO_READ -> {
                    // v3.1: placeholder (default) traits are not real data, so they carry no weight.
                    val w = if (TasteEngine.hasDefaultTraits(b)) 0.0 else if (b.vibe == ShelfVibe.LOVED) 1.35 else 0.75
                    sums[0] += b.opennessTrait * w
                    sums[1] += b.cognitionTrait * w
                    sums[2] += b.transportationTrait * w
                    sums[3] += b.socialEmpathyTrait * w
                    sums[4] += b.momentumTrait * w
                    for (d in 0 until 5) weights[d] += w
                }
                ShelfVibe.TOO_SLOW -> {
                    val w = 0.95
                    sums[4] += (100 - b.momentumTrait + 45).coerceIn(65, 98) * w
                    weights[4] += w
                }
                ShelfVibe.DNF -> {
                    // Early DNF (<35%) signals strong dislike of slow hooks; late DNF (40-60%) signals mid-book pacing drag
                    val pct = (b.dnfPercent ?: 35).coerceIn(5, 95)
                    val w = if (pct <= 35) 1.25 else 0.95
                    val targetMomentum = if (pct <= 35) 92.0 else 85.0
                    sums[4] += targetMomentum * w
                    weights[4] += w
                }
                else -> {}
            }
        }

        val push = dislikePush(books, rated, skipped)

        return ReadingDnaSnapshot(
            openness = (sums[0] / weights[0] + push[0]).toInt().coerceIn(25, 98),
            needForCognition = (sums[1] / weights[1] + push[1]).toInt().coerceIn(25, 98),
            narrativeTransportation = (sums[2] / weights[2] + push[2]).toInt().coerceIn(25, 98),
            socialCognition = (sums[3] / weights[3] + push[3]).toInt().coerceIn(25, 98),
            pacingMomentum = (sums[4] / weights[4] + push[4]).toInt().coerceIn(25, 98),
            sampleSize = rated.size + skipped.size,
            likedSignals = rated.count {
                it.vibe == ShelfVibe.LOVED || it.vibe == ShelfVibe.GOOD || it.vibe == ShelfVibe.WANT_TO_READ
            },
            skippedSignals = skipped.size,
            dnfSignals = rated.count { it.vibe == ShelfVibe.DNF },
            tooSlowSignals = rated.count { it.vibe == ShelfVibe.TOO_SLOW }
        )
    }

    /**
     * Contrastive push (bounded ±12 per trait): away from the centroid of skipped / hated books on the traits
     * where it clearly differs from what the reader likes (or, with no likes yet, from the catalogue average).
     */
    private fun dislikePush(
        books: List<BookVolume>,
        rated: List<BookVolume>,
        skipped: List<BookVolume>
    ): DoubleArray {
        val push = DoubleArray(5)
        val likedSum = DoubleArray(5)
        var likedW = 0.0
        val dislikedSum = DoubleArray(5)
        var dislikedW = 0.0

        fun add(b: BookVolume, weight: Double) {
            val factor = if (TasteEngine.hasDefaultTraits(b)) 0.0 else 1.0
            val w = abs(weight) * factor
            if (w <= 0.0) return
            val t = doubleArrayOf(
                b.opennessTrait.toDouble(),
                b.cognitionTrait.toDouble(),
                b.transportationTrait.toDouble(),
                b.socialEmpathyTrait.toDouble(),
                b.momentumTrait.toDouble()
            )
            if (weight > 0.0) {
                for (d in 0 until 5) likedSum[d] += t[d] * w
                likedW += w
            } else {
                for (d in 0 until 5) dislikedSum[d] += t[d] * w
                dislikedW += w
            }
        }

        for (b in rated) {
            val w = when (b.vibe) {
                ShelfVibe.LOVED -> 1.35
                ShelfVibe.GOOD, ShelfVibe.WANT_TO_READ -> 0.75
                ShelfVibe.TOO_SLOW -> -0.95
                ShelfVibe.DNF -> if ((b.dnfPercent ?: 35) <= 35) -1.25 else -0.95
                else -> 0.0
            }
            add(b, w)
        }
        for (b in skipped) {
            val n = TasteEngine.effectiveSkips(b).coerceAtLeast(1)
            add(b, -0.35 * minOf(2.0, 1.0 + ln(n.toDouble())))
        }
        if (dislikedW <= 0.0) return push

        val confidence = dislikedW / (dislikedW + 2.5)
        val population = DoubleArray(5)
        if (books.isNotEmpty()) {
            for (b in books) {
                population[0] += b.opennessTrait.toDouble()
                population[1] += b.cognitionTrait.toDouble()
                population[2] += b.transportationTrait.toDouble()
                population[3] += b.socialEmpathyTrait.toDouble()
                population[4] += b.momentumTrait.toDouble()
            }
            for (d in 0 until 5) population[d] = population[d] / books.size.toDouble()
        }
        for (d in 0 until 5) {
            val disliked = dislikedSum[d] / dislikedW
            var p = 0.0
            if (likedW > 0.0) {
                val sep = likedSum[d] / likedW - disliked
                if (abs(sep) >= 6.0) p = sign(sep) * minOf(abs(sep) - 4.0, 26.0) * 0.45 * confidence
            } else {
                val dev = population[d] - disliked
                if (abs(dev) >= 4.0) p = sign(dev) * minOf(abs(dev), 26.0) * 0.5 * confidence
            }
            push[d] = p.coerceIn(-12.0, 12.0)
        }
        return push
    }

    /** "12 likes, 9 skips and 2 DNFs" — the honest list of signals behind a DNA snapshot. */
    fun signalSummary(dna: ReadingDnaSnapshot): String {
        val phrase = TasteEngine.countPhrase(dna.likedSignals, 0, dna.skippedSignals, dna.dnfSignals, dna.tooSlowSignals)
        return when {
            phrase.isNotEmpty() -> phrase
            dna.sampleSize > 0 -> "${dna.sampleSize} reading signals"
            else -> "no reading signals yet"
        }
    }

    fun derivePersonality(dna: ReadingDnaSnapshot): ReadingPersonalityProfile {
        val axes = listOf(
            "Cognitive Puzzle & Idea Seeker" to dna.needForCognition,
            "Immersive Story Explorer" to dna.narrativeTransportation,
            "Human Motive & Empathy Reader" to dna.socialCognition,
            "High-Velocity Momentum Reader" to dna.pacingMomentum,
            "Novelty & World Architect" to dna.openness
        ).sortedByDescending { it.second }

        val top = axes[0].first
        val second = axes[1].first

        val summary = when (top) {
            "Cognitive Puzzle & Idea Seeker" ->
                "High Need for Cognition (${dna.needForCognition}%): You gravitate toward clever twists, mental puzzles, and high-signal ideas that reward active thinking."
            "Immersive Story Explorer" ->
                "High Narrative Transportation (${dna.narrativeTransportation}%): You read to be pulled completely inside a vivid story world, where immersion matters most."
            "Human Motive & Empathy Reader" ->
                "High Social Cognition (${dna.socialCognition}%): Your choices highlight Theory-of-Mind engagement—tracking character motives, emotional stakes, and human relationships."
            "High-Velocity Momentum Reader" ->
                "High Pacing Momentum (${dna.pacingMomentum}%): You value tight hooks and chapter-by-chapter forward drive."
            else ->
                "High Openness to Experience (${dna.openness}%): You enjoy imaginative worlds, bold premises, and fresh perspectives across genres."
        }

        val source = if (dna.sampleSize > 0) {
            "computed from ${signalSummary(dna)} (what you skip and abandon counts too)."
        } else {
            "no reading signals yet, so this mirrors your baseline."
        }
        val insight = "Blend: $top × $second. Grounded in Big Five Openness, Need for Cognition, Narrative Transportation, and Social Cognition research—$source"

        return ReadingPersonalityProfile(
            archetypeTitle = top,
            secondaryBlend = second,
            scientificSummary = summary,
            readerInsight = insight
        )
    }

    data class RankedBook(
        val book: BookVolume,
        val matchPercent: Int,
        val reason: String,
        val isNextInSeries: Boolean = false,
        val isWildcard: Boolean = false,
        /** v2.8.1: a standout from a "show less often" genre / author / series (counts toward the 1-in-12 cap). */
        val isSoftMuted: Boolean = false
    )

    private class ScoredCandidate(
        val book: BookVolume,
        val raw: Double,
        val sortKey: Double,
        val taste: TasteEngine.TasteScore,
        val isNextInSeries: Boolean,
        val genreExplicit: Boolean,
        val mute: TasteEngine.SoftMute
    )

    private const val DIVERSE_SLOTS = 24
    private const val DIVERSE_WINDOW = 48

    fun rankRecommendations(
        allBooks: List<BookVolume>,
        preferredStyles: Set<BookThemeStyle>,
        pacingFilter: PacingFilter = PacingFilter.ALL,
        moodFilter: MoodContextFilter = MoodContextFilter.ALL,
        baselineDna: ReadingDnaSnapshot = ReadingDnaSnapshot.neutralBaseline,
        discoverySeed: Int = 0,
        tasteProfile: TasteProfile? = null
    ): List<RankedBook> {
        val profile = tasteProfile ?: TasteEngine.buildProfile(allBooks)
        val dna = computeDna(allBooks, baselineDna)
        val explicitGenres = TasteEngine.explicitGenres(preferredStyles)
        val paceExplicit = pacingFilter != PacingFilter.ALL

        val filtered = allBooks.filter { book ->
            val unratedActive = book.vibe == ShelfVibe.UNRATED && !book.isDismissed
            val styleOk = preferredStyles.isEmpty() || book.style in preferredStyles
            val pacingOk = when (pacingFilter) {
                PacingFilter.ALL -> true
                PacingFilter.SLOW_BURN -> book.pacingCategory() == PacingFilter.SLOW_BURN
                PacingFilter.FAST -> book.pacingCategory() == PacingFilter.FAST
                PacingFilter.BREAKNECK -> book.pacingCategory() == PacingFilter.BREAKNECK
            }
            val moodOk = book.matchesMood(moodFilter)
            // v2.8.1: "show less often" sources are never dropped outright; only their standouts and
            // look-alikes of loved books qualify (see TasteEngine.softMute).
            unratedActive && styleOk && pacingOk && moodOk &&
                !TasteEngine.isHardAvoided(book, profile, book.style in explicitGenres) &&
                TasteEngine.softMute(book, profile, book.style in explicitGenres).allowed
        }

        // v3.1: placeholder (default) traits are not data, so those books get the average alignment (neither lift nor drag).
        fun alignmentOf(b: BookVolume): Int = 100 - (
            abs(dna.openness - b.opennessTrait) +
                abs(dna.needForCognition - b.cognitionTrait) +
                abs(dna.narrativeTransportation - b.transportationTrait) +
                abs(dna.socialCognition - b.socialEmpathyTrait) +
                abs(dna.pacingMomentum - b.momentumTrait)
            ) / 5
        val knownAlignments = filtered.filter { !TasteEngine.hasDefaultTraits(it) }.map { alignmentOf(it) }
        val neutralAlignment = if (knownAlignments.isEmpty()) 80 else knownAlignments.sum() / knownAlignments.size

        val baselineDeltaPull = (
            (baselineDna.openness - 50) * 0.08 +
                (baselineDna.needForCognition - 50) * 0.08 +
                (baselineDna.narrativeTransportation - 50) * 0.08 +
                (baselineDna.socialCognition - 50) * 0.08 +
                (baselineDna.pacingMomentum - 50) * 0.10
            )
        val seriesCounts = mutableMapOf<String, Int>()

        val scored = filtered.map { book ->
            val seriesKey = book.seriesRootKey()
            val seenSeries = seriesCounts[seriesKey] ?: 0
            seriesCounts[seriesKey] = seenSeries + 1

            val learnedSeries = TasteEngine.seriesKey(book)
            val isNextInSeries = learnedSeries.isNotEmpty() && learnedSeries in profile.lovedSeriesRoots
            val isSuppressedSeries = learnedSeries.isNotEmpty() && learnedSeries in profile.dislikedSeriesRoots

            val styleBoost = if (preferredStyles.isEmpty() || book.style in preferredStyles) 5 else 0
            val seriesContinuityAdjustment = when {
                isSuppressedSeries -> -22
                isNextInSeries && seenSeries == 0 -> 11
                seenSeries > 0 -> -7 * seenSeries
                else -> 0
            }
            val freshDiscoveryBoost = if (discoverySeed > 0 && book.isUserAdded) 6 else 0

            val dnaAlignment = if (TasteEngine.hasDefaultTraits(book)) neutralAlignment else alignmentOf(book)

            val jitter = if (discoverySeed != 0) ((book.id.hashCode() + discoverySeed * 31) % 7) - 3 else 0

            val genreExplicit = book.style in explicitGenres
            val taste = TasteEngine.score(book, profile, genreExplicit, paceExplicit)

            val raw = (dnaAlignment * 0.60) + 26 + styleBoost + seriesContinuityAdjustment +
                freshDiscoveryBoost + baselineDeltaPull * 0.25 + jitter + 16.0 * taste.learned
            val mute = TasteEngine.softMute(book, profile, genreExplicit)
            // With no signals yet, keep the original ordering (by the displayed, clamped percent).
            val sortKey = if (profile.hasSignals) TasteEngine.softMuteScore(raw, mute) else raw.toInt().coerceIn(58, 99).toDouble()
            ScoredCandidate(book, raw, sortKey, taste, isNextInSeries, genreExplicit, mute)
        }.sortedByDescending { it.sortKey }

        // Diversity re-rank of the top slots (aware of the last few swipes) plus a ~1-in-8 wildcard slot.
        val remaining = scored.toMutableList()
        val ordered = ArrayList<ScoredCandidate>()
        val wildcardIds = HashSet<String>()
        if (profile.hasSignals) {
            val historyStyles = profile.recentHistory.map { it.style }
            val historyAuthors = profile.recentHistory.map { TasteEngine.authorKey(it.author) }
            val wildcardOn = profile.totalEvents >= 3
            var slot = 0
            while (remaining.isNotEmpty() && slot < DIVERSE_SLOTS) {
                val seqStyles = historyStyles + ordered.map { it.book.style }
                val seqAuthors = historyAuthors + ordered.map { TasteEngine.authorKey(it.book.author) }
                val lastStyles = seqStyles.takeLast(3)
                val lastAuthors = seqAuthors.takeLast(6)
                var pickIdx = -1
                if (wildcardOn && (profile.totalEvents + slot) % 8 == 7) {
                    pickIdx = wildcardIndex(remaining, profile, lastStyles.lastOrNull())
                    if (pickIdx >= 0) wildcardIds.add(remaining[pickIdx].book.id)
                }
                if (pickIdx < 0) {
                    var best = Double.NEGATIVE_INFINITY
                    val window = minOf(remaining.size, DIVERSE_WINDOW)
                    for (i in 0 until window) {
                        val c = remaining[i]
                        // Capped soft-muted standouts are placed by spreadCapped below, never here.
                        if (c.mute.capped) continue
                        val sameGenre = lastStyles.count { it == c.book.style }
                        val aKey = TasteEngine.authorKey(c.book.author)
                        val sameAuthor = if (aKey.isEmpty()) 0 else lastAuthors.count { it == aKey }
                        val adjusted = TasteEngine.softMuteScore(c.raw, c.mute) - 2.0 * sameGenre * sameGenre - 6.0 * sameAuthor
                        if (adjusted > best) {
                            best = adjusted
                            pickIdx = i
                        }
                    }
                }
                if (pickIdx < 0) break
                ordered.add(remaining.removeAt(pickIdx))
                slot += 1
            }
        }
        ordered.addAll(remaining)
        // v2.8.1: at most about one card in twelve comes from a "show less often" source.
        val deck: List<ScoredCandidate> = if (profile.hasSignals) {
            TasteEngine.spreadCapped(ordered, TasteEngine.SOFT_MUTE_EVERY) { it.mute.capped }
        } else {
            ordered
        }

        return deck.mapIndexed { idx, c ->
            // v3.1: an honest match % from the learned taste alone (no 55–98 band); with no signals yet only the
            // baseline sliders speak, so the cold-start % stays close to an even 50.
            val percent = if (profile.hasSignals) {
                TasteEngine.matchPercent(c.taste.learned)
            } else {
                TasteEngine.coldStartPercent(if (TasteEngine.hasDefaultTraits(c.book)) 0 else alignmentOf(c.book) - neutralAlignment)
            }
            val isWildcard = c.book.id in wildcardIds
            val softReason = if (c.mute.muted && !c.isNextInSeries) TasteEngine.softMuteReason(c.book, c.mute, percent) else null
            val reason = when {
                c.isNextInSeries ->
                    "$percent% Match — Next in Series! Continues a universe you already loved."
                softReason != null -> softReason
                isWildcard -> TasteEngine.wildcardReason(c.book, profile, percent)
                !profile.hasSignals -> "$percent% Match — ${c.book.whyMatch}"
                idx < 30 -> TasteEngine.reasonFor(c.book, c.taste, profile, dna, percent, c.genreExplicit)
                else -> "$percent% Match — Tuned to your Reading DNA (momentum ${dna.pacingMomentum}%)."
            }
            RankedBook(
                book = c.book,
                matchPercent = percent,
                reason = reason,
                isNextInSeries = c.isNextInSeries,
                isWildcard = isWildcard,
                isSoftMuted = c.mute.capped
            )
        }
    }

    /** Best candidate (not from a "show less often" source) from the least-explored genre that differs from the previous card. */
    private fun wildcardIndex(
        remaining: List<ScoredCandidate>,
        profile: TasteProfile,
        previousStyle: BookThemeStyle?
    ): Int {
        var bestIdx = -1
        var bestEvidence = Int.MAX_VALUE
        var bestRaw = Double.NEGATIVE_INFINITY
        for (i in remaining.indices) {
            val c = remaining[i]
            val style = c.book.style
            if (style == previousStyle || c.mute.muted) continue
            if ((profile.genreAffinity[style] ?: 0.0) <= -0.2) continue
            if (c.taste.nearDuplicate != null || c.taste.learned < -0.5) continue
            if (TasteEngine.effectiveSkips(c.book) > 0 || c.isNextInSeries) continue
            val ev = profile.genreEvidence[style] ?: 0
            if (ev < bestEvidence || (ev == bestEvidence && c.raw > bestRaw)) {
                bestIdx = i
                bestEvidence = ev
                bestRaw = c.raw
            }
        }
        return bestIdx
    }
}

object PublicBookSearchService {

    private val DISCOVERY_QUERIES_BY_STYLE: Map<BookThemeStyle, List<String>> = mapOf(
        BookThemeStyle.FICTION_MAGIC to listOf(
            "award winning fantasy novel",
            "magical realism bestseller",
            "modern portal fantasy magic",
            "epic heist fantasy series"
        ),
        BookThemeStyle.THRILLERS_TWISTS to listOf(
            "psychological thriller twist bestseller",
            "locked room mystery suspense",
            "domestic noir thriller fast paced",
            "unreliable narrator thriller"
        ),
        BookThemeStyle.EMOTIONAL_HISTORICAL to listOf(
            "booker prize translated literary fiction",
            "historical fiction sweeping family saga",
            "korean japanese translated fiction bestseller",
            "heartfelt character drama novel"
        ),
        BookThemeStyle.LEADERSHIP_MIND to listOf(
            "leadership strategy psychology bestseller",
            "behavioral economics decision making",
            "management habits cognitive science",
            "executive leadership mental models"
        ),
        BookThemeStyle.SCIFI_BIG_IDEAS to listOf(
            "high concept science fiction thriller",
            "parallel universe time loop sci fi",
            "hugo award science fiction bestseller",
            "space survival hard sci fi"
        ),
        BookThemeStyle.FICTION to listOf(
            "contemporary literary fiction bestseller",
            "character driven novel book club",
            "modern fiction family novel",
            "debut novel literary prize"
        ),
        BookThemeStyle.SELF_HELP to listOf(
            "self help habits bestseller",
            "personal growth productivity book",
            "mindfulness everyday change",
            "motivation self improvement guide"
        ),
        BookThemeStyle.PSYCHOLOGY to listOf(
            "popular psychology human behavior",
            "cognitive bias decision psychology",
            "social psychology bestseller",
            "neuroscience of the mind popular science"
        ),
        BookThemeStyle.MENTALISM to listOf(
            "mentalism mind reading magic",
            "art of persuasion influence psychology",
            "magicians misdirection memoir",
            "body language reading people"
        )
    )

    fun nextDiscoveryQuery(
        style: BookThemeStyle,
        pacing: PacingFilter,
        cycle: Int
    ): Pair<String, Int> {
        val pool = DISCOVERY_QUERIES_BY_STYLE[style] ?: listOf("bestselling fiction")
        val baseQuery = pool[cycle % pool.size]
        val suffix = when (pacing) {
            PacingFilter.BREAKNECK -> " fast paced"
            PacingFilter.SLOW_BURN -> " atmospheric literary"
            PacingFilter.FAST -> " gripping"
            PacingFilter.ALL -> ""
        }
        val startOffset = ((cycle / pool.size) * 12) % 60
        return ("$baseQuery$suffix".trim()) to startOffset
    }

    private fun httpGetJson(urlStr: String, timeoutMs: Int = 8500): String? {
        return try {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("User-Agent", "LeafwhirlAndroid/1.4 (BookDiscovery)")
                setRequestProperty("Accept", "application/json")
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
            }
            val code = conn.responseCode
            val body = if (code == 200) conn.inputStream.bufferedReader().readText() else null
            conn.disconnect()
            body
        } catch (_: Exception) {
            null
        }
    }

    private fun extractOpenLibraryDescription(obj: JSONObject): String {
        val descField = obj.opt("description") ?: return ""
        return when (descField) {
            is String -> descField
            is JSONObject -> descField.optString("value", "")
            else -> ""
        }
    }

    private fun fetchOpenLibraryWorkSynopsis(workKey: String, firstSentence: String): String {
        val normalizedKey = if (workKey.startsWith("/works/")) workKey else "/works/$workKey"
        val body = httpGetJson("https://openlibrary.org${normalizedKey}.json", timeoutMs = 6500)
        if (!body.isNullOrBlank()) {
            try {
                val json = JSONObject(body)
                val desc = SynopsisText.cleanOpenLibrary(extractOpenLibraryDescription(json))
                if (desc.length >= 60) {
                    return desc
                }
            } catch (_: Exception) {
            }
        }
        // v2.9.1: the first sentence stays the opening hook; it is never used as the story itself.
        return ""
    }

    /**
     * v3.1: one shared genre guess (the same rules as the discovery supply). The genre is only a coarse feature now:
     * every subject tag is kept on the book ([BookVolume.subjects]) and learned from by the Taste Engine.
     */
    private fun inferStyleFromSubjects(subjectsText: String, defaultStyle: BookThemeStyle): BookThemeStyle =
        SupplyPlanner.inferStyle(subjectsText, defaultStyle)

    private fun searchGoogleBooks(
        query: String,
        defaultStyle: BookThemeStyle,
        startIndex: Int,
        maxResults: Int
    ): List<BookVolume> {
        val results = mutableListOf<BookVolume>()
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val safeStart = startIndex.coerceAtLeast(0)
        val body = httpGetJson("https://www.googleapis.com/books/v1/volumes?q=$encoded&startIndex=$safeStart&maxResults=$maxResults&printType=books")
            ?: return emptyList()

        try {
            val items = JSONObject(body).optJSONArray("items") ?: return emptyList()
            for (i in 0 until items.length()) {
                val vol = items.getJSONObject(i)
                val volId = vol.optString("id", "idx_$i")
                val id = "gb_${volId}_$safeStart"
                val info = vol.optJSONObject("volumeInfo") ?: continue
                val title = info.optString("title", "").trim()
                if (title.isBlank()) continue

                val authorsArr = info.optJSONArray("authors")
                val author = if (authorsArr != null && authorsArr.length() > 0) {
                    authorsArr.getString(0)
                } else {
                    "Various Authors"
                }
                val pages = info.optInt("pageCount", 310).let { if (it <= 0) 310 else it }
                val rawDesc = info.optString("description", "").trim()
                val textSnippet = vol.optJSONObject("searchInfo")?.optString("textSnippet", "")?.trim() ?: ""
                val bestOnlineText = if (rawDesc.length >= 60) rawDesc else if (textSnippet.length > rawDesc.length) textSnippet else rawDesc

                val avgRating = info.optDouble("averageRating", 0.0)
                val ratingsCount = info.optInt("ratingsCount", 0)

                val imageLinks = info.optJSONObject("imageLinks")
                val thumb = imageLinks?.optString("thumbnail")
                    ?.ifBlank { imageLinks.optString("smallThumbnail") }
                    ?.replace("http://", "https://")
                    ?.replace("&edge=curl", "")

                var isbn13 = ""
                val ids = info.optJSONArray("industryIdentifiers")
                if (ids != null) {
                    for (j in 0 until ids.length()) {
                        val ident = ids.getJSONObject(j)
                        val t = ident.optString("type")
                        if (t == "ISBN_13" || t == "ISBN_10") {
                            isbn13 = ident.optString("identifier")
                            if (t == "ISBN_13") break
                        }
                    }
                }

                // v2.7 Try Before You Swipe: keep a preview link only when Google says pages are viewable.
                val viewability = vol.optJSONObject("accessInfo")?.optString("viewability", "")?.trim().orEmpty()
                val previewUrl = if (
                    (viewability == "PARTIAL" || viewability == "ALL_PAGES") &&
                    volId.isNotBlank() && volId.all { it.isLetterOrDigit() || it == '_' || it == '-' }
                ) {
                    "https://books.google.com/books?id=$volId&printsec=frontcover"
                } else {
                    ""
                }

                val catList = mutableListOf<String>()
                info.optJSONArray("categories")?.let { cArr ->
                    for (c in 0 until minOf(cArr.length(), 8)) {
                        val tag = cArr.optString(c, "").trim().lowercase()
                        if (tag.isNotBlank() && tag.length <= 80) catList.add(tag)
                    }
                }
                val cats = catList.joinToString(" ")
                val inferredStyle = inferStyleFromSubjects("$cats $title", defaultStyle)
                val pacingLabel = when {
                    inferredStyle == BookThemeStyle.THRILLERS_TWISTS -> "Fast & Twisty"
                    pages > 500 -> "Sweeping"
                    pages < 240 -> "Concise & Sharp"
                    else -> "Engaging"
                }

                val baseSynopsis = if (bestOnlineText.isNotBlank()) {
                    bestOnlineText
                } else {
                    "$title by $author is a $pages-page ${inferredStyle.label.lowercase()} title."
                }
                val fullSynopsis = enrichSynopsis(baseSynopsis, pacingLabel, inferredStyle, pages)
                val hookText = if (textSnippet.isNotBlank()) {
                    "\"${sanitizeSpoilerFreeSynopsis(textSnippet, 220)}\""
                } else {
                    ""
                }

                val ratingNote = if (avgRating > 0.0) {
                    val countStr = if (ratingsCount > 0) " ($ratingsCount ratings)" else ""
                    "Google Books: ${"%.1f".format(avgRating)} ★$countStr • ${inferredStyle.label}"
                } else {
                    "Google Books • ${inferredStyle.label}"
                }

                val reviews = listOf(
                    if (avgRating > 0.0) "Rated ${"%.1f".format(avgRating)}/5 across Google Books readers."
                    else "Sourced from live multi-catalog search.",
                    "Tagged under ${inferredStyle.label} with $pacingLabel pacing ($pages pages)."
                )

                results.add(
                    BookVolume(
                        id = id,
                        title = title,
                        author = author,
                        style = inferredStyle,
                        pacing = pacingLabel,
                        pages = pages,
                        isbn = isbn13,
                        customCoverUrl = thumb,
                        synopsis = fullSynopsis,
                        openingHook = hookText,
                        whyMatch = "Discovered via live online book search.",
                        reviewHighlights = reviews,
                        ratingSummary = ratingNote,
                        isUserAdded = true,
                        googlePreviewUrl = previewUrl,
                        subjects = catList
                    )
                )
            }
        } catch (_: Exception) {
        }
        return results
    }

    private fun searchOpenLibrary(
        query: String,
        defaultStyle: BookThemeStyle,
        page: Int,
        limit: Int
    ): List<BookVolume> {
        val results = mutableListOf<BookVolume>()
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val safePage = page.coerceAtLeast(1)
        val fields = "key,title,author_name,first_publish_year,number_of_pages_median,cover_i,isbn,subject,first_sentence,ratings_average,ratings_count"
        val body = httpGetJson("https://openlibrary.org/search.json?q=$encoded&page=$safePage&limit=$limit&fields=$fields")
            ?: return emptyList()

        try {
            val docs = JSONObject(body).optJSONArray("docs") ?: return emptyList()
            for (i in 0 until docs.length()) {
                val doc = docs.getJSONObject(i)
                val workKey = doc.optString("key", "").trim()
                val title = doc.optString("title", "").trim()
                if (title.isBlank()) continue

                val authorArr = doc.optJSONArray("author_name")
                val author = if (authorArr != null && authorArr.length() > 0) {
                    authorArr.getString(0)
                } else {
                    "Various Authors"
                }

                val pages = doc.optInt("number_of_pages_median", 290).let { if (it <= 0) 290 else it }
                val coverId = doc.optInt("cover_i", 0)
                val coverUrl = if (coverId > 0) "https://covers.openlibrary.org/b/id/${coverId}-L.jpg" else null

                var isbn = ""
                val isbnArr = doc.optJSONArray("isbn")
                if (isbnArr != null && isbnArr.length() > 0) {
                    for (j in 0 until minOf(isbnArr.length(), 6)) {
                        val cand = isbnArr.optString(j, "")
                        if (cand.length == 13) {
                            isbn = cand
                            break
                        } else if (isbn.isBlank() && cand.length == 10) {
                            isbn = cand
                        }
                    }
                }

                val subjList = mutableListOf<String>()
                val subjArr = doc.optJSONArray("subject")
                if (subjArr != null) {
                    for (j in 0 until minOf(subjArr.length(), 8)) {
                        subjList.add(subjArr.optString(j, ""))
                    }
                }
                val inferredStyle = inferStyleFromSubjects("${subjList.joinToString(" ")} $title", defaultStyle)
                val pacingLabel = when {
                    inferredStyle == BookThemeStyle.THRILLERS_TWISTS -> "Fast & Twisty"
                    pages > 500 -> "Sweeping"
                    pages < 240 -> "Concise & Sharp"
                    else -> "Engaging"
                }

                val firstSentenceArr = doc.optJSONArray("first_sentence")
                val firstSentence = if (firstSentenceArr != null && firstSentenceArr.length() > 0) {
                    firstSentenceArr.optString(0, "")
                } else {
                    doc.optString("first_sentence", "")
                }

                val onlineSynopsisRaw = if (workKey.isNotBlank() && i < 6) {
                    fetchOpenLibraryWorkSynopsis(workKey, firstSentence)
                } else {
                    ""
                }

                val baseSynopsis = if (onlineSynopsisRaw.isNotBlank()) {
                    onlineSynopsisRaw
                } else {
                    "$title by $author is a $pages-page ${inferredStyle.label.lowercase()} book indexed on Open Library."
                }
                val fullSynopsis = enrichSynopsis(baseSynopsis, pacingLabel, inferredStyle, pages)
                val hookText = if (firstSentence.isNotBlank()) {
                    "\"${sanitizeSpoilerFreeSynopsis(firstSentence, 220)}\" — Opening line"
                } else {
                    ""
                }

                val avgRating = doc.optDouble("ratings_average", 0.0)
                val ratingsCount = doc.optInt("ratings_count", 0)
                val ratingNote = if (avgRating > 0.0) {
                    val countStr = if (ratingsCount > 0) " ($ratingsCount ratings)" else ""
                    "Open Library: ${"%.1f".format(avgRating)} ★$countStr • ${inferredStyle.label}"
                } else {
                    "Open Library • ${inferredStyle.label}"
                }

                val idSuffix = workKey.replace("/works/", "").ifBlank { "doc_$i" }
                results.add(
                    BookVolume(
                        id = "ol_${idSuffix}_$safePage",
                        title = title,
                        author = author,
                        style = inferredStyle,
                        pacing = pacingLabel,
                        pages = pages,
                        isbn = isbn,
                        customCoverUrl = coverUrl,
                        synopsis = fullSynopsis,
                        openingHook = hookText,
                        whyMatch = "Discovered via Open Library & Google Books multi-source search.",
                        reviewHighlights = listOf(
                            if (avgRating > 0.0) "Rated ${"%.1f".format(avgRating)}/5 on Open Library."
                            else "Sourced from Open Library global catalog.",
                            "Categorized under ${inferredStyle.label} ($pages pages)."
                        ),
                        ratingSummary = ratingNote,
                        isUserAdded = true,
                        subjects = subjList.map { it.trim().lowercase() }.filter { it.isNotBlank() && it.length <= 80 }
                    )
                )
            }
        } catch (_: Exception) {
        }
        return results
    }

    suspend fun searchBooks(
        query: String,
        defaultStyle: BookThemeStyle,
        startIndex: Int = 0,
        maxResults: Int = 15
    ): List<BookVolume> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) return@withContext emptyList()
        val olPage = (startIndex / maxResults.coerceAtLeast(1)) + 1

        coroutineScope {
            val gbPrimaryDeferred = async { searchGoogleBooks(cleanQuery, defaultStyle, startIndex, maxResults) }
            val olPrimaryDeferred = async { searchOpenLibrary(cleanQuery, defaultStyle, olPage, maxResults) }
            val gbTitleDeferred = async {
                if (cleanQuery.startsWith("intitle:") || cleanQuery.startsWith("inauthor:")) {
                    emptyList()
                } else {
                    searchGoogleBooks("intitle:\"$cleanQuery\"", defaultStyle, 0, 8)
                }
            }

            val combined = gbTitleDeferred.await() + gbPrimaryDeferred.await() + olPrimaryDeferred.await()
            val deduped = mutableMapOf<String, BookVolume>()
            for (item in combined) {
                val key = "${item.title.lowercase().trim()}|${item.author.lowercase().trim()}"
                val existing = deduped[key]
                if (existing == null) {
                    deduped[key] = item
                } else {
                    val betterSynopsis = if (item.synopsis.length > existing.synopsis.length) item.synopsis else existing.synopsis
                    val betterCover = existing.customCoverUrl?.takeIf { it.isNotBlank() } ?: item.customCoverUrl
                    val betterIsbn = existing.isbn.ifBlank { item.isbn }
                    val betterHook = existing.openingHook.ifBlank { item.openingHook }
                    deduped[key] = existing.copy(
                        synopsis = betterSynopsis,
                        openingHook = betterHook,
                        customCoverUrl = betterCover,
                        isbn = betterIsbn
                    )
                }
            }
            deduped.values.toList()
        }
    }
}

object ExternalLibraryImporter {
    // Supports Goodreads CSV export, Google Play Books CSV/HTML Takeout, or line-separated "Title - Author" lists
    fun parseImportedBooks(rawText: String, defaultStyle: BookThemeStyle = BookThemeStyle.EMOTIONAL_HISTORICAL): List<BookVolume> {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) return emptyList()

        val lines = trimmed.lines().filter { it.isNotBlank() }
        if (lines.isEmpty()) return emptyList()

        val firstLineLower = lines.first().lowercase()
        val imported = mutableListOf<BookVolume>()

        if (firstLineLower.contains("title") && firstLineLower.contains(",")) {
            val headers = parseCsvLine(lines.first()).map { it.lowercase().trim() }
            val titleIdx = headers.indexOfFirst { it == "title" || it.contains("book title") }.coerceAtLeast(0)
            val authorIdx = headers.indexOfFirst { it == "author" || it.contains("author") }
            val isbnIdx = headers.indexOfFirst { it.contains("isbn13") || it == "isbn" }
            val pagesIdx = headers.indexOfFirst { it.contains("page") }
            val ratingIdx = headers.indexOfFirst { it.contains("my rating") || it == "rating" }
            val shelfIdx = headers.indexOfFirst { it.contains("exclusive shelf") || it.contains("bookshelves") || it.contains("shelf") }

            for (r in 1 until lines.size) {
                val cols = parseCsvLine(lines[r])
                val title = cols.getOrNull(titleIdx)?.trim()?.removeSurrounding("\"") ?: continue
                if (title.isBlank()) continue
                val author = if (authorIdx >= 0) cols.getOrNull(authorIdx)?.trim()?.removeSurrounding("\"").orEmpty().ifBlank { "Imported Author" } else "Imported Author"
                val rawIsbn = if (isbnIdx >= 0) cols.getOrNull(isbnIdx)?.replace(Regex("[^0-9Xx]"), "").orEmpty() else ""
                val pages = if (pagesIdx >= 0) cols.getOrNull(pagesIdx)?.toIntOrNull()?.takeIf { it > 0 } ?: 310 else 310
                val ratingNum = if (ratingIdx >= 0) cols.getOrNull(ratingIdx)?.toIntOrNull() ?: 0 else 0
                val shelfStr = if (shelfIdx >= 0) cols.getOrNull(shelfIdx)?.lowercase().orEmpty() else ""

                val vibe = when {
                    shelfStr.contains("to-read") || shelfStr.contains("want") -> ShelfVibe.WANT_TO_READ
                    shelfStr.contains("dnf") || shelfStr.contains("abandoned") -> ShelfVibe.DNF
                    ratingNum >= 4 -> ShelfVibe.LOVED
                    ratingNum == 3 -> ShelfVibe.GOOD
                    ratingNum in 1..2 -> ShelfVibe.TOO_SLOW
                    shelfStr.contains("read") -> ShelfVibe.GOOD
                    else -> ShelfVibe.WANT_TO_READ
                }

                imported.add(
                    BookVolume(
                        id = "imp_${r}_${title.hashCode()}",
                        title = title,
                        author = author,
                        style = defaultStyle,
                        pacing = "Engaging",
                        pages = pages,
                        isbn = rawIsbn,
                        synopsis = enrichSynopsis("$title by $author, imported from your personal reading library.", "Engaging", defaultStyle, pages),
                        whyMatch = "Imported from your external reading shelf.",
                        ratingSummary = "Imported Library • ${vibe.shortBadge}",
                        vibe = vibe,
                        isUserAdded = true
                    )
                )
            }
        } else {
            // Plain text or Google Play Books HTML/text list: "Title - Author" or "Title by Author"
            val cleanedLines = trimmed
                .replace(Regex("<[^>]*>"), "\n")
                .lines()
                .map { it.trim() }
                .filter { it.length in 3..140 }

            cleanedLines.forEachIndexed { idx, entry ->
                val parts = when {
                    entry.contains(" by ", ignoreCase = true) -> entry.split(Regex("(?i)\\s+by\\s+"), limit = 2)
                    entry.contains(" - ") -> entry.split(" - ", limit = 2)
                    entry.contains(" — ") -> entry.split(" — ", limit = 2)
                    else -> listOf(entry, "Personal Library")
                }
                val title = parts[0].trim()
                val author = parts.getOrNull(1)?.trim().orEmpty().ifBlank { "Personal Library" }
                if (title.isNotBlank()) {
                    imported.add(
                        BookVolume(
                            id = "imp_txt_${idx}_${title.hashCode()}",
                            title = title,
                            author = author,
                            style = defaultStyle,
                            pacing = "Engaging",
                            pages = 310,
                            synopsis = enrichSynopsis("$title by $author, added via bulk library import.", "Engaging", defaultStyle, 310),
                            whyMatch = "Imported from your personal book list.",
                            ratingSummary = "Bulk Imported • Want to Read",
                            vibe = ShelfVibe.WANT_TO_READ,
                            isUserAdded = true
                        )
                    )
                }
            }
        }
        return imported
    }

    private fun parseCsvLine(line: String): List<String> {
        val result = mutableListOf<String>()
        val sb = StringBuilder()
        var inQuotes = false
        for (ch in line) {
            when {
                ch == '"' -> inQuotes = !inQuotes
                ch == ',' && !inQuotes -> {
                    result.add(sb.toString())
                    sb.clear()
                }
                else -> sb.append(ch)
            }
        }
        result.add(sb.toString())
        return result
    }
}

object OnePickMatchmaker {
    // Fallback labels produced from page count alone; they are not real pacing data.
    private val inferredPacingLabels = setOf("", "Engaging", "Sweeping", "Concise & Sharp", "Fast & Twisty")

    fun hasKnownPacing(book: BookVolume): Boolean = book.pacing !in inferredPacingLabels

    /**
     * Unrated, non-skipped books of this pace (and genre). With a taste profile, near-copies of hated reads are
     * left out and the pool is ordered best-fit first. v2.8.1: "show less often" genres (unless this genre was
     * picked explicitly), authors and series keep only their standouts / loved look-alikes, ranked far lower.
     */
    fun eligible(
        books: List<BookVolume>,
        pace: PacingFilter,
        genre: BookThemeStyle?,
        profile: TasteProfile? = null
    ): List<BookVolume> {
        val base = books.filter {
            it.vibe == ShelfVibe.UNRATED && !it.isDismissed && hasKnownPacing(it) &&
                it.pacingCategory() == pace && (genre == null || it.style == genre)
        }
        if (profile == null || !profile.hasSignals) return base
        return base
            .filter { !TasteEngine.isHardAvoided(it, profile, genreExplicit = genre != null && it.style == genre) }
            .mapNotNull { b ->
                val mute = TasteEngine.softMute(b, profile, genreExplicit = genre != null && b.style == genre)
                if (!mute.allowed) return@mapNotNull null
                val learned = TasteEngine.score(b, profile, genreExplicit = genre != null, paceExplicit = true).learned
                b to (if (mute.capped) learned - 1.5 else if (mute.muted) learned - 0.2 else learned)
            }
            .sortedByDescending { it.second }
            .map { it.first }
    }

    /** A random pick from the best-fitting third of the pool (the whole pool when there are no signals). */
    fun choose(pool: List<BookVolume>, profile: TasteProfile? = null): BookVolume? {
        if (pool.isEmpty()) return null
        if (profile == null || !profile.hasSignals) return pool.randomOrNull()
        val shortlist = pool.take(maxOf(3, pool.size / 3))
        return shortlist.randomOrNull()
    }

    fun reason(book: BookVolume, pace: PacingFilter, profile: TasteProfile? = null): String {
        val base = "An unrated ${book.style.label.lowercase()} pick with ${pace.label.lowercase()} pacing."
        if (profile == null || !profile.hasSignals) return base
        val extras = ArrayList<String>()
        val liked = profile.genreLikes[book.style] ?: 0
        if (liked > 0) extras.add("You've liked or saved $liked ${book.style.label} book${if (liked == 1) "" else "s"}.")
        val slowAff = profile.paceAffinity[PacingFilter.SLOW_BURN] ?: 0.0
        if (slowAff <= -0.15 && pace != PacingFilter.SLOW_BURN) {
            extras.add("Unlike the slow burns you ${profile.slowRejectVerb}.")
        }
        return if (extras.isEmpty()) base else base + " " + extras.joinToString(" ")
    }
}

object CompleteProfileVault {
    private const val PREFS = "pageswipe_v14_complete_vault"
    private const val LEGACY_PREFS = "pageswipe_v12_complete_vault"
    private const val KEY_FULL_JSON = "complete_state_json"

    data class AppStateBundle(
        val phase: AppPhase = AppPhase.MAIN_STUDIO,
        val visualTheme: AppVisualTheme = AppVisualTheme.VINTAGE_STUDY,
        val selectedStyles: Set<BookThemeStyle> = BookThemeStyle.entries.toSet(),
        val books: List<BookVolume> = Top100Catalog.allTop100Books,
        val baselineDna: ReadingDnaSnapshot? = null,
        val tasteOverrides: TasteOverrides = TasteOverrides(),
        /** v2.5 reader extras (bookplates, friends, reminder, lighting); null = not present in this backup. */
        val extras: ReaderExtras? = null,
        /**
         * v3.6.6: the theme exactly as it was saved (before [retiredMapped]), for Pip's room step (RoomChoice.kt);
         * null when this bundle was not read from saved JSON (nothing saved yet, or built from the live state).
         * Never written: [visualTheme] is what is saved.
         */
        val savedVisualTheme: AppVisualTheme? = null
    )

    private fun mapToJson(map: Map<String, Int>): JSONObject {
        val o = JSONObject()
        map.forEach { (k, v) -> o.put(k, v) }
        return o
    }

    private fun jsonToMap(o: JSONObject?): Map<String, Int> {
        if (o == null) return emptyMap()
        val out = LinkedHashMap<String, Int>()
        val keys = o.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            if (k.isNotBlank()) out[k] = o.optInt(k, 0).coerceAtLeast(0)
        }
        return out
    }

    /** [morningContent]: v2.7 MorningContent.exportJson, written only into backup files. */
    /** [discoverySupply]: v2.8.2 BookSupply.exportJson (seen books and query cursors), written only into backup files. */
    fun serializeToJson(
        state: AppStateBundle,
        morningContent: JSONObject? = null,
        discoverySupply: JSONObject? = null,
        // v3.5.2: the on-device copy is compact; backup files stay indented for people who open them.
        pretty: Boolean = true,
        // v3.6.4 backup files only: a small "backupHeader" near the top (book and rated counts, read without parsing
        // the whole file) and "deletedBooks" (ids removed on this phone, with when; Merge keeps them removed).
        // Both are new optional fields: older backups simply lack them, older versions ignore them.
        backupHeader: Boolean = false,
        deletedBooks: Map<String, Long>? = null,
        // v3.6.4 backup files only, also new optional fields: Pip's letters (PipLetters.exportJson) and the notes to
        // future you (FutureNotes.exportJson), each in its own file format.
        pipLetters: JSONObject? = null,
        futureNotes: JSONObject? = null
    ): String {
        val root = JSONObject()
        root.put("version", 14)
        if (backupHeader) {
            root.put("backupHeader", JSONObject().apply {
                put("app", "Leafwhirl")
                put("format", 1)
                put("books", state.books.size)
                put("rated", state.books.count { it.vibe != ShelfVibe.UNRATED })
                put("savedAt", System.currentTimeMillis())
            })
        }
        root.put("phase", state.phase.name)
        root.put("visualTheme", state.visualTheme.name)

        val stylesArr = JSONArray()
        state.selectedStyles.forEach { stylesArr.put(it.name) }
        root.put("selectedStyles", stylesArr)

        val base = state.baselineDna ?: ReadingDnaSnapshot.neutralBaseline
        root.put("baselineDna", JSONObject().apply {
            put("openness", base.openness)
            put("needForCognition", base.needForCognition)
            put("narrativeTransportation", base.narrativeTransportation)
            put("socialCognition", base.socialCognition)
            put("pacingMomentum", base.pacingMomentum)
            put("sampleSize", base.sampleSize)
        })

        val liveDna = ReadingDnaEngine.computeDna(state.books, base)
        val personality = ReadingDnaEngine.derivePersonality(liveDna)
        root.put("liveReadingDna", JSONObject().apply {
            put("archetype", personality.archetypeTitle)
            put("secondaryBlend", personality.secondaryBlend)
            put("openness", liveDna.openness)
            put("needForCognition", liveDna.needForCognition)
            put("narrativeTransportation", liveDna.narrativeTransportation)
            put("socialCognition", liveDna.socialCognition)
            put("pacingMomentum", liveDna.pacingMomentum)
            put("ratedBooksCount", liveDna.sampleSize)
            put("likedSignals", liveDna.likedSignals)
            put("skippedSignals", liveDna.skippedSignals)
            put("dnfSignals", liveDna.dnfSignals)
            put("tooSlowSignals", liveDna.tooSlowSignals)
        })

        val overrides = state.tasteOverrides
        if (!overrides.isEmpty()) {
            root.put("tasteOverrides", JSONObject().apply {
                put("unmutedGenres", mapToJson(overrides.unmutedGenres))
                put("unmutedAuthors", mapToJson(overrides.unmutedAuthors))
                put("unmutedSeries", mapToJson(overrides.unmutedSeries))
                put("unmutedThemes", mapToJson(overrides.unmutedThemes))
            })
        }

        state.extras?.let { ex -> ReaderExtrasJson.toJson(ex)?.let { root.put("readerExtras", it) } }
        if (morningContent != null && morningContent.length() > 0) root.put("morningContent", morningContent)
        if (discoverySupply != null && discoverySupply.length() > 0) root.put("discoverySupply", discoverySupply)
        if (!deletedBooks.isNullOrEmpty()) {
            root.put("deletedBooks", JSONObject().apply { deletedBooks.forEach { (id, at) -> put(id, at) } })
        }
        if (pipLetters != null && pipLetters.length() > 0) root.put("pipLetters", pipLetters)
        if (futureNotes != null && futureNotes.length() > 0) root.put("futureNotes", futureNotes)

        val booksArr = JSONArray()
        state.books.forEach { b ->
            booksArr.put(JSONObject().apply {
                put("id", b.id)
                put("title", b.title)
                put("author", b.author)
                put("style", b.style.name)
                put("pacing", b.pacing)
                put("pages", b.pages)
                put("isbn", b.isbn)
                put("customCoverUrl", b.customCoverUrl ?: "")
                put("synopsis", b.synopsis)
                put("openingHook", b.openingHook)
                put("whyMatch", b.whyMatch)
                put("ratingSummary", b.ratingSummary)
                put("reviewHighlights", JSONArray(b.reviewHighlights))
                put("opennessTrait", b.opennessTrait)
                put("cognitionTrait", b.cognitionTrait)
                put("transportationTrait", b.transportationTrait)
                put("socialEmpathyTrait", b.socialEmpathyTrait)
                put("momentumTrait", b.momentumTrait)
                put("vibe", b.vibe.name)
                if (b.dnfPercent != null) put("dnfPercent", b.dnfPercent)
                put("isPinnedPriority", b.isPinnedPriority)
                put("isDismissed", b.isDismissed)
                put("completed", b.completed)
                put("isUserAdded", b.isUserAdded)
                if (b.savedAt > 0L) put("savedAt", b.savedAt)
                if (b.synopsisSource.isNotBlank()) put("synopsisSource", b.synopsisSource)
                if (b.skipCount > 0) put("skipCount", b.skipCount)
                if (b.dismissedAt > 0L) put("dismissedAt", b.dismissedAt)
                if (b.readingStartedAt > 0L) put("readingStartedAt", b.readingStartedAt)
                if (b.currentPage > 0) put("currentPage", b.currentPage)
                if (b.lastReadAt > 0L) put("lastReadAt", b.lastReadAt)
                if (b.finishedAt > 0L) put("finishedAt", b.finishedAt)
                if (b.googlePreviewUrl.isNotBlank()) put("googlePreviewUrl", b.googlePreviewUrl)
                if (b.subjects.isNotEmpty()) put("subjects", JSONArray(b.subjects))
                if (b.ratedAt > 0L) put("ratedAt", b.ratedAt)
                if (b.isAllTimeFavourite) put("allTimeFavourite", true)
                if (b.skipDepth > 0) put("skipDepth", b.skipDepth)
                if (b.shownMatch >= 0) put("shownMatch", b.shownMatch)
                if (b.readingLog.isNotEmpty()) {
                    val logArr = JSONArray()
                    b.readingLog.forEach { e ->
                        logArr.put(JSONArray().apply {
                            put(e.day)
                            put(e.pages)
                            put(e.timedPages)
                            put(e.minutes)
                            if (e.focusMinutes > 0) put(e.focusMinutes)
                        })
                    }
                    put("readingLog", logArr)
                }
                if (b.highlights.isNotEmpty()) {
                    val hlArr = JSONArray()
                    b.highlights.forEach { h ->
                        hlArr.put(JSONObject().apply {
                            put("id", h.id)
                            put("text", h.text)
                            if (h.page > 0) put("page", h.page)
                            if (h.createdAt > 0L) put("at", h.createdAt)
                        })
                    }
                    put("highlights", hlArr)
                }
            })
        }
        root.put("books", booksArr)
        return if (pretty) root.toString(2) else root.toString()
    }

    fun deserializeFromJson(raw: String): AppStateBundle? {
        return runCatching {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null
            val root = JSONObject(trimmed)
            // v3.1: ratings saved before rating times were kept count as made now (they start fading from here).
            val migrationNow = System.currentTimeMillis()
            // Older backups may hold removed phases or themes; fall back to the current defaults.
            val phase = AppPhase.MAIN_STUDIO
            // v3.6.6: the raw value is kept too (savedVisualTheme): a plain theme sends the reader to Pip's room step.
            val savedVisualTheme = runCatching { AppVisualTheme.valueOf(root.optString("visualTheme", "VINTAGE_STUDY")) }
                .getOrDefault(AppVisualTheme.VINTAGE_STUDY)
            val visualTheme = savedVisualTheme.retiredMapped()

            val styles = mutableSetOf<BookThemeStyle>()
            root.optJSONArray("selectedStyles")?.let { arr ->
                for (i in 0 until arr.length()) {
                    runCatching { BookThemeStyle.valueOf(arr.getString(i)) }.getOrNull()?.let { styles.add(it) }
                }
            }
            if (styles.isEmpty()) styles.addAll(BookThemeStyle.entries)

            val baseline = root.optJSONObject("baselineDna")?.let { b ->
                ReadingDnaSnapshot(
                    openness = b.optInt("openness", 50).coerceIn(10, 99),
                    needForCognition = b.optInt("needForCognition", 50).coerceIn(10, 99),
                    narrativeTransportation = b.optInt("narrativeTransportation", 50).coerceIn(10, 99),
                    socialCognition = b.optInt("socialCognition", 50).coerceIn(10, 99),
                    pacingMomentum = b.optInt("pacingMomentum", 50).coerceIn(10, 99),
                    sampleSize = b.optInt("sampleSize", 0)
                )
            } ?: ReadingDnaSnapshot.neutralBaseline

            val parsedBooks = mutableListOf<BookVolume>()
            val existingMap = Top100Catalog.allTop100Books.associateBy { it.id }

            // v3.5.2: one entry per id (lists keyed by id would crash on a repeat); a blank id gets its own.
            val seenIds = HashSet<String>()
            root.optJSONArray("books")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id", "").trim().ifBlank { "restored_$i" }
                    val title = o.optString("title", "").trim()
                    if (title.isBlank()) continue
                    if (!seenIds.add(id)) continue
                    val template = existingMap[id]
                    val style = runCatching { BookThemeStyle.valueOf(o.optString("style")) }
                        .getOrDefault(template?.style ?: BookThemeStyle.FICTION_MAGIC)
                    val vibe = runCatching { ShelfVibe.valueOf(o.optString("vibe")) }.getOrDefault(ShelfVibe.UNRATED)

                    val revList = mutableListOf<String>()
                    o.optJSONArray("reviewHighlights")?.let { rArr ->
                        for (r in 0 until rArr.length()) {
                            val item = rArr.optString(r, "").trim()
                            if (item.isNotBlank()) revList.add(item)
                        }
                    }

                    val dnfVal = if (o.has("dnfPercent")) o.optInt("dnfPercent", -1).takeIf { it in 1..99 } else null

                    // v3.1 Reading DNA: subject tags and the rating time (older data: the best known date, else now).
                    val subjectList = mutableListOf<String>()
                    o.optJSONArray("subjects")?.let { sArr ->
                        for (s in 0 until minOf(sArr.length(), 16)) {
                            val tag = sArr.optString(s, "").trim().lowercase()
                            if (tag.isNotBlank() && tag.length <= 80) subjectList.add(tag)
                        }
                    }
                    val storedRatedAt = o.optLong("ratedAt", 0L).coerceAtLeast(0L)
                    val oldSavedAt = o.optLong("savedAt", 0L).coerceAtLeast(0L)
                    val oldFinishedAt = o.optLong("finishedAt", 0L).coerceAtLeast(0L)
                    val ratedAtVal = when {
                        storedRatedAt > 0L || vibe == ShelfVibe.UNRATED -> storedRatedAt
                        vibe == ShelfVibe.WANT_TO_READ && oldSavedAt > 0L -> oldSavedAt
                        vibe != ShelfVibe.WANT_TO_READ && oldFinishedAt > 0L -> oldFinishedAt
                        else -> migrationNow
                    }

                    val logList = mutableListOf<ReadingLogEntry>()
                    o.optJSONArray("readingLog")?.let { lArr ->
                        for (l in 0 until lArr.length()) {
                            val row = lArr.optJSONArray(l) ?: continue
                            val day = row.optLong(0, -1L)
                            if (day < 0L) continue
                            logList.add(
                                ReadingLogEntry(
                                    day = day,
                                    pages = row.optInt(1, 0).coerceIn(0, 100000),
                                    timedPages = row.optInt(2, 0).coerceIn(0, 100000),
                                    minutes = row.optInt(3, 0).coerceIn(0, 100000),
                                    focusMinutes = row.optInt(4, 0).coerceIn(0, 100000)
                                )
                            )
                        }
                    }
                    val highlightList = mutableListOf<BookHighlight>()
                    o.optJSONArray("highlights")?.let { hArr ->
                        for (h in 0 until hArr.length()) {
                            val ho = hArr.optJSONObject(h) ?: continue
                            val text = ho.optString("text", "").trim()
                            if (text.isBlank()) continue
                            highlightList.add(
                                BookHighlight(
                                    id = ho.optString("id", "").ifBlank { "hl_${id}_$h" },
                                    text = text,
                                    page = ho.optInt("page", 0).coerceAtLeast(0),
                                    createdAt = ho.optLong("at", 0L).coerceAtLeast(0L)
                                )
                            )
                        }
                    }

                    parsedBooks.add(
                        BookVolume(
                            id = id,
                            title = title,
                            author = o.optString("author", template?.author ?: "Unknown Author"),
                            style = style,
                            pacing = o.optString("pacing", template?.pacing ?: "Engaging"),
                            pages = o.optInt("pages", template?.pages ?: 320).coerceIn(0, 100000),
                            isbn = o.optString("isbn", template?.isbn ?: ""),
                            customCoverUrl = o.optString("customCoverUrl").takeIf { it.isNotBlank() && it != "null" }
                                ?: template?.customCoverUrl,
                            bindingColor = template?.bindingColor ?: Color(0xFF17253B),
                            foilColor = template?.foilColor ?: Color(0xFFE0B85A),
                            synopsis = o.optString("synopsis", template?.synopsis ?: ""),
                            openingHook = o.optString("openingHook", template?.openingHook ?: ""),
                            whyMatch = o.optString("whyMatch", template?.whyMatch ?: ""),
                            reviewHighlights = revList.ifEmpty { template?.reviewHighlights ?: emptyList() },
                            ratingSummary = o.optString("ratingSummary", template?.ratingSummary ?: ""),
                            opennessTrait = o.optInt("opennessTrait", template?.opennessTrait ?: 75),
                            cognitionTrait = o.optInt("cognitionTrait", template?.cognitionTrait ?: 75),
                            transportationTrait = o.optInt("transportationTrait", template?.transportationTrait ?: 75),
                            socialEmpathyTrait = o.optInt("socialEmpathyTrait", template?.socialEmpathyTrait ?: 75),
                            momentumTrait = o.optInt("momentumTrait", template?.momentumTrait ?: 80),
                            vibe = vibe,
                            dnfPercent = dnfVal,
                            isPinnedPriority = o.optBoolean("isPinnedPriority", false),
                            isDismissed = o.optBoolean("isDismissed", false),
                            completed = o.optBoolean("completed", false),
                            isUserAdded = o.optBoolean("isUserAdded", false),
                            savedAt = o.optLong("savedAt", 0L).coerceAtLeast(0L),
                            skipCount = o.optInt("skipCount", 0).coerceIn(0, 999),
                            dismissedAt = o.optLong("dismissedAt", 0L).coerceAtLeast(0L),
                            readingStartedAt = o.optLong("readingStartedAt", 0L).coerceAtLeast(0L),
                            currentPage = o.optInt("currentPage", 0).coerceAtLeast(0),
                            lastReadAt = o.optLong("lastReadAt", 0L).coerceAtLeast(0L),
                            readingLog = logList,
                            highlights = highlightList,
                            finishedAt = o.optLong("finishedAt", 0L).coerceAtLeast(0L),
                            googlePreviewUrl = o.optString("googlePreviewUrl", "").trim()
                                .takeIf { it.startsWith("https://books.google.") }
                                ?: "",
                            synopsisSource = o.optString("synopsisSource", "").trim().take(40),
                            subjects = subjectList,
                            ratedAt = ratedAtVal,
                            isAllTimeFavourite = o.optBoolean("allTimeFavourite", false),
                            skipDepth = o.optInt("skipDepth", 0).coerceIn(0, 3),
                            shownMatch = o.optInt("shownMatch", -1).coerceIn(-1, 100)
                        )
                    )
                }
            }

            val overridesJson = root.optJSONObject("tasteOverrides")
            val tasteOverrides = TasteOverrides(
                unmutedGenres = jsonToMap(overridesJson?.optJSONObject("unmutedGenres")),
                unmutedAuthors = jsonToMap(overridesJson?.optJSONObject("unmutedAuthors")),
                unmutedSeries = jsonToMap(overridesJson?.optJSONObject("unmutedSeries")),
                unmutedThemes = jsonToMap(overridesJson?.optJSONObject("unmutedThemes"))
            )

            val parsedIds = parsedBooks.map { it.id }.toSet()
            val mergedBooks = parsedBooks + Top100Catalog.allTop100Books.filter { it.id !in parsedIds }

            AppStateBundle(
                phase = phase,
                visualTheme = visualTheme,
                selectedStyles = styles,
                books = if (mergedBooks.isNotEmpty()) mergedBooks else Top100Catalog.allTop100Books,
                baselineDna = baseline,
                tasteOverrides = tasteOverrides,
                extras = root.optJSONObject("readerExtras")?.let { runCatching { ReaderExtrasJson.fromJson(it) }.getOrNull() },
                savedVisualTheme = savedVisualTheme
            )
        }.getOrNull()
    }

    /** v2.7: the Morning Edition's own saved state inside a backup file, or null (older backups). */
    /** v2.8.2: the discovery ledger (seen books, query cursors) inside a backup file, or null (older backups). */
    fun discoverySupplyOf(raw: String): JSONObject? =
        runCatching { JSONObject(raw.trim()).optJSONObject("discoverySupply") }.getOrNull()

    fun morningContentOf(raw: String): JSONObject? =
        runCatching { JSONObject(raw.trim()).optJSONObject("morningContent") }.getOrNull()

    /** v3.6.4: Pip's letters inside a backup file (PipLetters.importJson's format), or null (older backups). */
    fun pipLettersOf(raw: String): String? =
        runCatching { JSONObject(raw.trim()).optJSONObject("pipLetters")?.toString() }.getOrNull()

    /** v3.6.4: the notes to future you inside a backup file (FutureNotes.importJson's format), or null (older backups). */
    fun futureNotesOf(raw: String): String? =
        runCatching { JSONObject(raw.trim()).optJSONObject("futureNotes")?.toString() }.getOrNull()

    /** v3.6.4: the ids a backup's phone had removed, with when ("deletedBooks"); empty for older backups. */
    fun deletedBooksOf(raw: String): Map<String, Long> = runCatching {
        val o = JSONObject(raw.trim()).optJSONObject("deletedBooks") ?: return emptyMap()
        val out = LinkedHashMap<String, Long>()
        val keys = o.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val at = o.optLong(k, 0L)
            if (k.isNotBlank() && at > 0L) out[k] = at
        }
        out
    }.getOrDefault(emptyMap())

    /**
     * v3.6.4: rated books in a backup that carry no "ratedAt" (backups older than 3.1). [deserializeFromJson] dates
     * those ratings "now", which must not make them look newer than this phone's copy in a Merge.
     */
    fun undatedRatingIdsOf(raw: String): Set<String> = runCatching {
        val arr = JSONObject(raw.trim()).optJSONArray("books") ?: return emptySet()
        val out = HashSet<String>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (!o.has("ratedAt") && o.optString("vibe", "UNRATED") != ShelfVibe.UNRATED.name) {
                o.optString("id", "").trim().takeIf { it.isNotEmpty() }?.let { out.add(it) }
            }
        }
        out
    }.getOrDefault(emptySet())

    /**
     * v3.6.4 auto backups (BackupWorker, no UI): this phone's saved state, or null when nothing has been saved yet
     * (a backup of the starter shelf would only hide the reader's real backups behind a newer empty one).
     */
    fun loadSavedForBackup(context: Context): AppStateBundle? {
        awaitPendingSaves(4000L)
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_FULL_JSON, null)
            ?: context.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE).getString(KEY_FULL_JSON, null)
            ?: return null
        return deserializeFromJson(raw)
    }

    // v3.5.2: saves are serialized on one background thread, in order. A newer state makes any older queued
    // save skip itself, and the write itself happens under [writeLock], so an older state can never land last.
    private const val KEY_UNREADABLE_JSON = "complete_state_json_unreadable"
    private val writeLock = Any()
    private val saveSeq = AtomicLong(0L)
    private val saveExecutor: ExecutorService = Executors.newSingleThreadExecutor { r ->
        Thread(r, "leafwhirl-vault-save").apply { isDaemon = true }
    }

    /**
     * v3.5.2: the app's save (it replaces the main-thread saveToDevice). The JSON of the whole shelf is built off
     * the main thread; rapid changes (a slider drag, a run of swipes) collapse into one write of the newest state.
     */
    fun saveToDeviceAsync(context: Context, state: AppStateBundle) {
        val app = context.applicationContext
        val seq = saveSeq.incrementAndGet()
        saveExecutor.execute {
            if (seq != saveSeq.get()) return@execute
            val json = runCatching { serializeToJson(state, pretty = false) }.getOrNull() ?: return@execute
            synchronized(writeLock) {
                if (seq != saveSeq.get()) return@execute
                app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_FULL_JSON, json)
                    .apply()
            }
        }
    }

    /**
     * Waits (at most [timeoutMs]) until every queued save has been handed to SharedPreferences, whose own
     * apply() queue Android flushes when the activity stops. Called when the app leaves the screen.
     */
    fun awaitPendingSaves(timeoutMs: Long) {
        runCatching { saveExecutor.submit(Runnable { }).get(timeoutMs, TimeUnit.MILLISECONDS) }
    }

    fun loadFromDevice(context: Context): AppStateBundle {
        // A recreated activity (font size, locale) must read the newest state, not one a queued save is replacing.
        awaitPendingSaves(4000L)
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_FULL_JSON, null)
        if (raw != null) {
            deserializeFromJson(raw)?.let { return it }
            // v3.5.2: never lose an unreadable save silently: the next save would overwrite it with the defaults.
            if (raw.isNotBlank()) runCatching { prefs.edit().putString(KEY_UNREADABLE_JSON, raw).apply() }
        }
        val legacy = context.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE).getString(KEY_FULL_JSON, null)
        return legacy?.let { deserializeFromJson(it) } ?: AppStateBundle()
    }

    /** v3.5.2: a restore only accepts a Leafwhirl backup (a JSON object holding a "books" list), never any JSON. */
    fun looksLikeBackup(raw: String): Boolean =
        runCatching { JSONObject(raw.trim()).optJSONArray("books") != null }.getOrDefault(false)
}
