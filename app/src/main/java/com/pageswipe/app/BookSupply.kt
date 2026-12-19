package com.pageswipe.app

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.exp
import kotlin.random.Random

// ---------------------------------------------------------------------------
// v2.8.2 Book Supply: a background pool of 60+ unseen, DNA-ranked books from Open Library and
// Google Books. Many queries are generated from the Reading DNA (loved authors, genres, themes,
// neighbouring subjects, well-known prize lists) and each query walks deeper with a saved cursor,
// so a refresh reveals the next batch at once instead of re-reading page one of the same search.
// "Seen" books (rated, skipped, already dealt into the deck) are remembered so they never return.
// ---------------------------------------------------------------------------

/** Pure helpers (no Android): normalising, junk filters, cursors and the comfort / adventure mix. */
object SupplyLogic {
    const val SEEN_CAP = 5000
    const val POOL_CAP = 150
    const val POOL_TARGET = 60
    const val MIN_NEW = 10
    const val MAX_PAGES_PER_QUERY = 40
    const val EXHAUSTED = -1
    const val DEFAULT_ADVENTURE = 0.3f

    /** "The Martian: A Novel (Movie Tie-In)" → "the martian". Falls back to the full title if the subtitle rule empties it. */
    fun normalizeTitle(title: String): String {
        val lower = title.lowercase()
        val main = clean(lower.substringBefore(":").substringBefore(" - "))
        return if (main.isNotEmpty()) main else clean(lower)
    }

    private fun clean(text: String): String {
        val sb = StringBuilder()
        var depth = 0
        for (ch in text) {
            if (ch == '(' || ch == '[') {
                depth += 1
            } else if (ch == ')' || ch == ']') {
                if (depth > 0) depth -= 1
            } else if (depth == 0) {
                if (ch.isLetterOrDigit()) sb.append(ch) else sb.append(' ')
            }
        }
        return sb.toString().split(' ').filter { it.isNotEmpty() }.joinToString(" ")
    }

    fun normalizeAuthor(author: String): String = author.lowercase().filter { it.isLetter() }

    fun titleKey(title: String, author: String): String = "t:" + normalizeTitle(title) + "|" + normalizeAuthor(author)

    /** Every key a book is known by: normalised title|author, plus ISBN and source work id when present. */
    fun keysFor(title: String, author: String, isbn: String, sourceId: String): List<String> {
        val out = ArrayList<String>(3)
        val nt = normalizeTitle(title)
        if (nt.isNotEmpty()) out.add("t:$nt|${normalizeAuthor(author)}")
        val digits = isbn.uppercase().filter { it.isDigit() || it == 'X' }
        if (digits.length == 10 || digits.length == 13) out.add("i:$digits")
        val sid = sourceId.trim().lowercase()
        if (sid.isNotEmpty()) out.add("w:$sid")
        return out
    }

    private val JUNK_PHRASES: List<String> = listOf(
        "study guide", "summary of", "summary and analysis", "summary & analysis", "a summary", "book summary",
        "sparknotes", "cliffsnotes", "cliff notes", "workbook", "box set", "boxed set", "boxset", "book set",
        "collection set", "books 1-", "books 1 -", "books 1 to", "teacher's guide", "teachers guide", "lesson plan",
        "reader's guide", "readers guide", "discussion guide", "conversation starters", "quiz book", "trivia",
        "coloring book", "colouring book", "analysis of", "unofficial guide", "companion guide", "journal for",
        "large print", "audio cd", "omnibus", "complete series", "3-book", "4-book", "5-book", "3 book set",
        "novel units", "literature guide", "critical essays", "test prep", "study notes", "cliffs notes"
    )

    private val JUNK_AUTHORS: Set<String> = setOf(
        "", "variousauthors", "various", "unknown", "unknownauthor", "anonymous", "sparknotes", "cliffsnotes",
        "instaread", "quickread", "summarystation", "bookhabits", "readtrepreneurpublishing"
    )

    fun isJunkTitle(title: String): Boolean {
        val t = title.lowercase().trim()
        if (t.length < 2) return true
        return JUNK_PHRASES.any { t.contains(it) }
    }

    fun isJunkAuthor(author: String): Boolean = normalizeAuthor(author) in JUNK_AUTHORS

    /** True when at least 80% of the letters are Latin script (a cheap language guard for titles). */
    fun mostlyLatin(text: String): Boolean {
        var letters = 0
        var latin = 0
        for (ch in text) {
            if (ch.isLetter()) {
                letters += 1
                if (ch.code < 0x250) latin += 1
            }
        }
        return letters == 0 || latin * 10 >= letters * 8
    }

    /** Wildcards must be well rated: a good average from a few readers, or (unrated) a book with many editions. */
    fun wildQualityOk(rating: Double, ratingCount: Int, editions: Int): Boolean = when {
        rating > 0.0 -> rating >= 3.8 && ratingCount >= 3
        else -> editions >= 8
    }

    /** Next page for a query: deeper after a page with results, finished after an empty page or the page limit. */
    fun advanceCursor(page: Int, returned: Int): Int = when {
        page < 0 -> EXHAUSTED
        returned <= 0 -> EXHAUSTED
        page + 1 >= MAX_PAGES_PER_QUERY -> EXHAUSTED
        else -> page + 1
    }

    fun openLibraryPage(cursor: Int): Int = cursor.coerceAtLeast(0) + 1

    fun googleStartIndex(cursor: Int, pageSize: Int): Int = cursor.coerceAtLeast(0) * pageSize

    /** How many of [size] picks are wildcards for an adventure share (0 = all comfort, 1 = all adventure). */
    fun wildcardCount(size: Int, adventure: Float): Int {
        if (size <= 0) return 0
        val a = if (adventure.isNaN()) DEFAULT_ADVENTURE else adventure.coerceIn(0f, 1f)
        return (size * a + 0.5f).toInt().coerceIn(0, size)
    }

    /** Wildcard positions in a batch of [size] holding [wild] of them, spread evenly (centre of equal segments). */
    fun wildcardSlots(size: Int, wild: Int): Set<Int> {
        if (size <= 0 || wild <= 0) return emptySet()
        val w = wild.coerceAtMost(size)
        val out = LinkedHashSet<Int>()
        for (k in 0 until w) {
            out.add((((2 * k + 1) * size) / (2 * w)).coerceIn(0, size - 1))
        }
        return out
    }

    /**
     * A batch of up to [size]: the adventure share comes from [wild], the rest from [comfort] (each already best first),
     * interleaved evenly. A short side is filled from the other one. The lists must not share items.
     */
    fun <T> mixBatch(comfort: List<T>, wild: List<T>, size: Int, adventure: Float): List<T> {
        if (size <= 0) return emptyList()
        var wantWild = wildcardCount(size, adventure)
        var wantComfort = size - wantWild
        if (wild.size < wantWild) {
            wantComfort += wantWild - wild.size
            wantWild = wild.size
        }
        if (comfort.size < wantComfort) {
            val spare = wantComfort - comfort.size
            wantComfort = comfort.size
            wantWild = minOf(wild.size, wantWild + spare)
        }
        val total = wantComfort + wantWild
        val slots = wildcardSlots(total, wantWild)
        val out = ArrayList<T>(total)
        var ci = 0
        var wi = 0
        for (i in 0 until total) {
            if (i in slots && wi < wantWild) {
                out.add(wild[wi])
                wi += 1
            } else if (ci < wantComfort) {
                out.add(comfort[ci])
                ci += 1
            } else if (wi < wantWild) {
                out.add(wild[wi])
                wi += 1
            }
        }
        return out
    }

    /** Keeps at most [maxCapped] items for which [isCapped] is true (the first ones); order is kept. */
    fun <T> limitCapped(items: List<T>, maxCapped: Int, isCapped: (T) -> Boolean): List<T> {
        var used = 0
        val out = ArrayList<T>(items.size)
        for (x in items) {
            if (isCapped(x)) {
                if (used >= maxCapped) continue
                used += 1
            }
            out.add(x)
        }
        return out
    }

    /** Up to [n] distinct indices drawn by weight (zero or negative weights are never drawn). */
    fun weightedPick(weights: List<Double>, n: Int, seed: Long): List<Int> {
        val rnd = Random(seed)
        val left = weights.indices.filter { weights[it] > 0.0 }.toMutableList()
        val out = ArrayList<Int>()
        while (out.size < n && left.isNotEmpty()) {
            val total = left.sumOf { weights[it] }
            var roll = rnd.nextDouble() * total
            var chosen = left.last()
            for (i in left) {
                roll -= weights[i]
                if (roll <= 0.0) {
                    chosen = i
                    break
                }
            }
            out.add(chosen)
            left.remove(chosen)
        }
        return out
    }

    /** Keeps the newest [cap] keys (insertion order = age). */
    fun capSeen(keys: List<String>, cap: Int = SEEN_CAP): List<String> =
        if (keys.size <= cap) keys else keys.subList(keys.size - cap, keys.size).toList()

    /** Friendly line after a refresh; never shows query text. */
    fun statusLine(newCount: Int, wildCount: Int, offline: Boolean): String = when {
        newCount <= 0 && offline -> "You're offline. New books will arrive as soon as you're back online."
        newCount <= 0 -> "No new books came back just now. Try again in a moment."
        offline -> "You're offline, so here ${if (newCount == 1) "is 1 book" else "are $newCount books"} saved for you earlier."
        wildCount > 0 -> "$newCount new books picked for you, $wildCount of them adventures."
        newCount == 1 -> "1 new book picked for you."
        else -> "$newCount new books picked for you."
    }
}

/** A freshly dealt book: shown first in the deck (or in the For You "fresh" row) until it is swiped or rated. */
data class FreshCard(
    val id: String,
    val percent: Int,
    /** The reason without the "NN% Match — " prefix. */
    val body: String,
    val wildcard: Boolean = false,
    val softMuted: Boolean = false
)

/** One query the planner can run, with its own saved page cursor per source. */
class SupplyQuery(
    val id: String,
    val ol: String,
    val gb: String,
    val style: BookThemeStyle,
    val wildcard: Boolean,
    val weight: Double,
    /** "a" author, "s" subject, "k" theme word, "w" prize list. */
    val kind: String,
    val label: String,
    /** Subject / author queries reliably set the genre; theme and prize searches infer it. */
    val trustStyle: Boolean
)

/** A pool entry. */
data class SupplyItem(
    val book: BookVolume,
    val subjects: List<String>,
    val rating: Double,
    val ratingCount: Int,
    val editions: Int,
    val wildcard: Boolean,
    /** kind|label of the query that found it, for an honest reason. */
    val origin: String,
    val sourceKey: String,
    val needsSynopsis: Boolean,
    val addedAt: Long
)

/** Generates queries from the Reading DNA. */
object SupplyPlanner {

    private val CORE: Map<BookThemeStyle, List<String>> = mapOf(
        BookThemeStyle.FICTION_MAGIC to listOf(
            "fantasy fiction", "epic fantasy", "magic", "dragons", "wizards", "urban fantasy", "fairy tales",
            "mythology", "witches", "quests (expeditions)", "high fantasy", "magical realism"
        ),
        BookThemeStyle.THRILLERS_TWISTS to listOf(
            "thrillers", "suspense", "psychological thriller", "mystery", "detective and mystery stories",
            "crime fiction", "murder", "police procedural", "spy stories", "legal stories", "missing persons", "serial murderers"
        ),
        BookThemeStyle.EMOTIONAL_HISTORICAL to listOf(
            "historical fiction", "love stories", "romance", "family saga", "world war, 1939-1945", "historical romance",
            "women", "war stories", "regency", "biographical fiction", "domestic fiction", "nineteenth century"
        ),
        BookThemeStyle.LEADERSHIP_MIND to listOf(
            "leadership", "management", "business", "entrepreneurship", "decision making", "strategic planning",
            "success in business", "negotiation", "economics", "organizational behavior", "innovation", "investments"
        ),
        BookThemeStyle.SCIFI_BIG_IDEAS to listOf(
            "science fiction", "space opera", "dystopias", "time travel", "artificial intelligence", "cyberpunk",
            "extraterrestrial beings", "alternative histories", "post-apocalyptic", "space colonies", "robots", "life on other planets"
        ),
        BookThemeStyle.FICTION to listOf(
            "literary fiction", "contemporary fiction", "domestic fiction", "coming of age", "family life", "friendship",
            "psychological fiction", "humorous fiction", "short stories", "city and town life", "brothers and sisters", "small town"
        ),
        BookThemeStyle.SELF_HELP to listOf(
            "self-help", "self-actualization (psychology)", "habits", "happiness", "mindfulness", "motivation (psychology)",
            "conduct of life", "success", "time management", "self-esteem", "stress management", "personal growth"
        ),
        BookThemeStyle.PSYCHOLOGY to listOf(
            "psychology", "social psychology", "cognitive psychology", "behavioral economics", "neurosciences", "emotions",
            "human behavior", "cognition", "decision making", "memory", "persuasion (psychology)", "intuition"
        ),
        BookThemeStyle.MENTALISM to listOf(
            "magic tricks", "conjuring", "mentalism", "mind reading", "body language", "persuasion (psychology)",
            "influence (psychology)", "magicians", "hypnotism", "deception", "nonverbal communication", "memory training"
        )
    )

    /** Neighbouring subjects: the "similar-subject expansion" around each genre. */
    private val NEIGHBOURS: Map<BookThemeStyle, List<String>> = mapOf(
        BookThemeStyle.FICTION_MAGIC to listOf("sword and sorcery", "fantasy adventure", "gods", "elves", "vampires", "dark fantasy"),
        BookThemeStyle.THRILLERS_TWISTS to listOf("noir fiction", "private investigators", "cold cases (criminal investigation)", "kidnapping", "secrets", "revenge"),
        BookThemeStyle.EMOTIONAL_HISTORICAL to listOf("historical mystery", "tudors", "victorian", "immigrants", "sisters", "mothers and daughters"),
        BookThemeStyle.LEADERSHIP_MIND to listOf("teams in the workplace", "productivity", "personal finance", "marketing", "startups", "corporate culture"),
        BookThemeStyle.SCIFI_BIG_IDEAS to listOf("military science fiction", "virtual reality", "genetic engineering", "parallel universes", "first contact", "climate fiction"),
        BookThemeStyle.FICTION to listOf("book clubs", "grief", "marriage", "identity", "multigenerational", "satire"),
        BookThemeStyle.SELF_HELP to listOf("resilience", "minimalism", "goal setting", "positive psychology", "relationships", "meditation"),
        BookThemeStyle.PSYCHOLOGY to listOf("evolutionary psychology", "personality", "habits", "judgment", "creativity", "brain"),
        BookThemeStyle.MENTALISM to listOf("illusionists", "con artists", "psychic ability", "manipulation", "showmanship", "lie detection")
    )

    /** Well-known prize and evergreen lists, searched as text and ranked by the Reading DNA like any other result. */
    private val PRIZES: Map<BookThemeStyle, List<String>> = mapOf(
        BookThemeStyle.FICTION_MAGIC to listOf("world fantasy award", "hugo award", "locus award", "mythopoeic award"),
        BookThemeStyle.THRILLERS_TWISTS to listOf("edgar award", "gold dagger", "anthony award", "agatha award"),
        BookThemeStyle.EMOTIONAL_HISTORICAL to listOf("walter scott prize", "historical novel society", "rita award", "pulitzer prize fiction"),
        BookThemeStyle.LEADERSHIP_MIND to listOf("business book of the year", "financial times business book", "management classic"),
        BookThemeStyle.SCIFI_BIG_IDEAS to listOf("hugo award", "nebula award", "arthur c. clarke award", "philip k. dick award"),
        BookThemeStyle.FICTION to listOf("booker prize", "pulitzer prize", "national book award", "women's prize for fiction", "costa book award"),
        BookThemeStyle.SELF_HELP to listOf("self-help classic", "personal development classic"),
        BookThemeStyle.PSYCHOLOGY to listOf("royal society science book prize", "popular psychology classic"),
        BookThemeStyle.MENTALISM to listOf("classic magic book", "mentalism classic")
    )

    /** Learned genre weights: loved genres high, "show less often" genres rare (×0.12), never zero. */
    fun genreWeights(profile: TasteProfile, selected: Set<BookThemeStyle>): Map<BookThemeStyle, Double> {
        val explicit = TasteEngine.explicitGenres(selected)
        val out = LinkedHashMap<BookThemeStyle, Double>()
        for (style in BookThemeStyle.entries) {
            var w = if (profile.hasSignals) {
                val aff = profile.genreAffinity[style] ?: 0.0
                val likes = (profile.genreLikes[style] ?: 0).coerceAtMost(10)
                exp(1.6 * aff) * (1.0 + 0.15 * likes)
            } else {
                if (selected.isEmpty() || style in selected) 1.0 else 0.3
            }
            if (style in profile.mutedGenres && style !in explicit) w *= 0.12
            if (explicit.isNotEmpty() && style !in explicit) w *= 0.25
            out[style] = w
        }
        return out
    }

    /** The reader's home genres: liked genres first, then the selected ones; at least two. */
    fun topGenres(profile: TasteProfile, selected: Set<BookThemeStyle>): List<BookThemeStyle> {
        val explicit = TasteEngine.explicitGenres(selected)
        if (explicit.isNotEmpty()) return explicit.toList()
        if (!profile.hasSignals) {
            return if (selected.isEmpty()) BookThemeStyle.entries.toList() else selected.toList()
        }
        val weights = genreWeights(profile, selected)
        val liked = BookThemeStyle.entries
            .filter { (profile.genreLikes[it] ?: 0) > 0 || (profile.genreAffinity[it] ?: 0.0) > 0.1 }
            .filter { it !in profile.mutedGenres }
            .sortedByDescending { weights[it] ?: 0.0 }
            .take(3)
        if (liked.size >= 2) return liked
        val fill = BookThemeStyle.entries
            .filter { it !in liked && it !in profile.mutedGenres && (selected.isEmpty() || it in selected) }
            .sortedByDescending { weights[it] ?: 0.0 }
        return (liked + fill).take(3)
    }

    private fun hardDisliked(style: BookThemeStyle, profile: TasteProfile): Boolean =
        (profile.genreAffinity[style] ?: 0.0) <= -0.45 && (profile.genreEvidence[style] ?: 0) >= 3

    private fun quoted(s: String): String = "\"" + s.replace("\"", "") + "\""

    private fun subjectQuery(style: BookThemeStyle, subject: String, wild: Boolean, weight: Double, english: Boolean, kind: String = "s"): SupplyQuery {
        val lang = if (english) " language:eng" else ""
        return SupplyQuery(
            id = "$kind:${style.name}:$subject",
            ol = "subject:${quoted(subject)}$lang",
            gb = "subject:${quoted(subject)}",
            style = style,
            wildcard = wild,
            weight = weight,
            kind = "s",
            label = subject,
            trustStyle = true
        )
    }

    private fun prizeQuery(style: BookThemeStyle, prize: String, wild: Boolean, weight: Double, english: Boolean): SupplyQuery {
        val lang = if (english) " language:eng" else ""
        return SupplyQuery(
            id = "w:${style.name}:$prize",
            ol = "${quoted(prize)}$lang",
            gb = quoted(prize),
            style = style,
            wildcard = wild,
            weight = weight,
            kind = "w",
            label = prize,
            trustStyle = false
        )
    }

    /** Every query the Reading DNA suggests right now (comfort and wildcard), weighted. */
    fun plan(profile: TasteProfile, selected: Set<BookThemeStyle>, english: Boolean): List<SupplyQuery> {
        val out = ArrayList<SupplyQuery>()
        val weights = genreWeights(profile, selected)
        val top = topGenres(profile, selected)
        val lang = if (english) " language:eng" else ""

        // Loved / liked authors (a "show less often" author never reaches likedRefs: it needs two dislikes and no like).
        val seenAuthors = HashSet<String>()
        for (ref in profile.likedRefs) {
            val key = TasteEngine.authorKey(ref.author)
            if (key.isEmpty() || !seenAuthors.add(key)) continue
            if (seenAuthors.size > 12) break
            val name = ref.author.trim()
            val w = when (ref.vibe) {
                ShelfVibe.LOVED -> 2.6
                ShelfVibe.GOOD -> 1.7
                else -> 1.1
            }
            out.add(
                SupplyQuery(
                    id = "a:$key",
                    ol = "author:${quoted(name)}$lang",
                    gb = "inauthor:${quoted(name)}",
                    style = ref.style,
                    wildcard = false,
                    weight = w,
                    kind = "a",
                    label = name,
                    trustStyle = false
                )
            )
        }

        // Theme words the reader keeps liking.
        profile.tokenWeights.entries
            .filter { it.value >= 0.25 && it.key.all { ch -> ch.isLetter() } }
            .sortedByDescending { it.value }
            .take(6)
            .forEach { (token, tw) ->
                val style = top.firstOrNull() ?: BookThemeStyle.FICTION
                out.add(
                    SupplyQuery(
                        id = "k:$token",
                        ol = "subject:${quoted(token)}$lang",
                        gb = "subject:$token",
                        style = style,
                        wildcard = false,
                        weight = 0.8 + tw,
                        kind = "k",
                        label = token,
                        trustStyle = false
                    )
                )
            }

        // v3.1: subject phrases the reader keeps liking ("epic fantasy", "time travel") become their own searches.
        profile.subjectAffinity.entries
            .filter { it.value >= 0.3 && it.key.length in 4..40 }
            .sortedByDescending { it.value }
            .take(5)
            .forEach { (phrase, sw) ->
                val style = inferStyle(phrase, top.firstOrNull() ?: BookThemeStyle.FICTION)
                out.add(
                    SupplyQuery(
                        id = "k:$phrase",
                        ol = "subject:${quoted(phrase)}$lang",
                        gb = "subject:${quoted(phrase)}",
                        style = style,
                        wildcard = false,
                        weight = 1.0 + sw,
                        kind = "k",
                        label = phrase,
                        trustStyle = false
                    )
                )
            }

        // Home genres: core subjects, neighbouring subjects and prize lists.
        for (style in top) {
            val gw = (weights[style] ?: 1.0).coerceIn(0.2, 6.0)
            CORE[style].orEmpty().forEach { out.add(subjectQuery(style, it, false, gw, english)) }
            NEIGHBOURS[style].orEmpty().forEach { out.add(subjectQuery(style, it, false, gw * 0.6, english, kind = "n")) }
            PRIZES[style].orEmpty().forEach { out.add(prizeQuery(style, it, false, gw * 0.7, english)) }
        }

        // Wildcards: well-rated books from the other genres (hard dislikes excluded, "show less often" rare).
        for (style in BookThemeStyle.entries) {
            if (style in top || hardDisliked(style, profile)) continue
            val ww = if (style in profile.mutedGenres) 0.12 else 1.0
            CORE[style].orEmpty().take(8).forEach { out.add(subjectQuery(style, it, true, ww, english, kind = "x")) }
            PRIZES[style].orEmpty().forEach { out.add(prizeQuery(style, it, true, ww * 1.2, english)) }
        }
        return out.distinctBy { it.id + "|" + it.wildcard }
    }

    /** Genre for a found book: the subject query's genre, else inferred from its subjects and title. */
    fun inferStyle(text: String, fallback: BookThemeStyle): BookThemeStyle {
        val t = text.lowercase()
        fun has(vararg words: String): Boolean = words.any { t.contains(it) }
        return when {
            has("mentalism", "mind reading", "conjuring", "magic tricks", "magicians", "hypnot") -> BookThemeStyle.MENTALISM
            has("science fiction", "sci-fi", "space opera", "dystopia", "cyberpunk", "time travel", "extraterrestrial", "robots") -> BookThemeStyle.SCIFI_BIG_IDEAS
            has("fantasy", "wizard", "dragons", "witches", "fairy tale", "sorcery", "magic") -> BookThemeStyle.FICTION_MAGIC
            has("thriller", "suspense", "mystery", "detective", "crime", "murder", "spy stories") -> BookThemeStyle.THRILLERS_TWISTS
            has("leadership", "management", "business", "entrepreneur", "economics", "negotiation", "investment") -> BookThemeStyle.LEADERSHIP_MIND
            has("self-help", "self help", "self-actualization", "habits", "happiness", "conduct of life", "mindfulness") -> BookThemeStyle.SELF_HELP
            has("psychology", "neuroscience", "cognitive", "emotions", "human behavior") -> BookThemeStyle.PSYCHOLOGY
            has("historical fiction", "romance", "love stories", "regency", "world war", "family saga") -> BookThemeStyle.EMOTIONAL_HISTORICAL
            has("fiction", "novel") -> BookThemeStyle.FICTION
            else -> fallback
        }
    }

    /** An honest pace estimate from subjects and length (the deck and Matchmaker filter on it). */
    fun pacingFor(style: BookThemeStyle, subjectsText: String, pages: Int): String {
        val t = subjectsText.lowercase()
        val fastSubject = t.contains("thriller") || t.contains("suspense") || t.contains("action") || t.contains("adventure")
        val slowSubject = t.contains("literary") || t.contains("historical") || t.contains("classic") ||
            t.contains("philosoph") || t.contains("saga")
        return when {
            fastSubject && pages in 1..420 -> "Breakneck page-turner"
            style == BookThemeStyle.THRILLERS_TWISTS -> "Page-turner"
            slowSubject || pages > 560 -> "Slow-burn, immersive"
            style == BookThemeStyle.SELF_HELP || style == BookThemeStyle.LEADERSHIP_MIND ||
                style == BookThemeStyle.PSYCHOLOGY || style == BookThemeStyle.MENTALISM -> "Steady, idea-led"
            else -> "Steady, engaging"
        }
    }
}

/** The background pool, the seen ledger and the query cursors. Thread-safe; network work runs on Dispatchers.IO. */
object BookSupply {
    private const val PREFS = "pageswipe_v282_book_supply"
    private const val KEY_POOL = "pool"
    private const val KEY_SEEN = "seen"
    private const val KEY_CURSORS = "cursors"
    private const val PAGE_SIZE = 30
    private const val FETCH_TIMEOUT_MS = 16_000L
    private const val TOP_UP_ROUNDS = 3
    private const val SYNOPSIS_FETCHES = 18
    private const val MAX_CURSORS = 800
    private const val BACKLOG_KEEP = 240
    private const val QUICK_TIMEOUT_MS = 30_000L

    private val lock = Any()
    private val topUpMutex = Mutex()
    private var loaded = false
    private val pool = ArrayList<SupplyItem>()
    private val seen = LinkedHashSet<String>()
    private val cursors = LinkedHashMap<String, Int>()

    @Volatile
    var lastOffline: Boolean = false
        private set

    @Volatile
    private var olFailStreak = 0
    @Volatile
    private var olBlockedUntil = 0L
    @Volatile
    private var gbFailStreak = 0
    @Volatile
    private var gbBlockedUntil = 0L

    // ---- persistence ----------------------------------------------------------------------------

    private fun ensureLoaded(context: Context) {
        synchronized(lock) {
            if (loaded) return
            loaded = true
            runCatching {
                val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                prefs.getString(KEY_SEEN, null)?.let { raw ->
                    raw.split('\n').forEach { k -> if (k.isNotBlank()) seen.add(k) }
                }
                prefs.getString(KEY_CURSORS, null)?.let { raw ->
                    val o = JSONObject(raw)
                    val keys = o.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        cursors[k] = o.optInt(k, 0)
                    }
                }
                prefs.getString(KEY_POOL, null)?.let { raw ->
                    val arr = JSONArray(raw)
                    for (i in 0 until arr.length()) {
                        val item = itemFromJson(arr.optJSONObject(i)) ?: continue
                        pool.add(item)
                    }
                }
            }
        }
    }

    private fun save(context: Context) {
        val cursorJson = JSONObject()
        val poolJson = JSONArray()
        val seenText: String = synchronized(lock) {
            val capped = SupplyLogic.capSeen(seen.toList())
            if (capped.size < seen.size) {
                seen.clear()
                seen.addAll(capped)
            }
            cursors.forEach { (k, v) -> cursorJson.put(k, v) }
            pool.forEach { poolJson.put(itemToJson(it)) }
            capped.joinToString("\n")
        }
        runCatching {
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_SEEN, seenText)
                .putString(KEY_CURSORS, cursorJson.toString())
                .putString(KEY_POOL, poolJson.toString())
                .apply()
        }
    }

    private fun itemToJson(item: SupplyItem): JSONObject {
        val b = item.book
        return JSONObject().apply {
            put("i", b.id)
            put("t", b.title)
            put("a", b.author)
            put("s", b.style.name)
            put("p", b.pacing)
            put("n", b.pages)
            if (b.isbn.isNotBlank()) put("b", b.isbn)
            b.customCoverUrl?.let { c -> put("c", c) }
            put("y", b.synopsis)
            if (b.openingHook.isNotBlank()) put("h", b.openingHook)
            if (b.ratingSummary.isNotBlank()) put("r", b.ratingSummary)
            if (b.reviewHighlights.isNotEmpty()) put("v", JSONArray(b.reviewHighlights))
            if (b.googlePreviewUrl.isNotBlank()) put("g", b.googlePreviewUrl)
            if (item.subjects.isNotEmpty()) put("j", JSONArray(item.subjects))
            if (item.rating > 0.0) put("ra", item.rating)
            if (item.ratingCount > 0) put("rc", item.ratingCount)
            if (item.editions > 0) put("ed", item.editions)
            if (item.wildcard) put("w", 1)
            put("o", item.origin)
            put("k", item.sourceKey)
            if (item.needsSynopsis) put("ns", 1)
            put("at", item.addedAt)
        }
    }

    private fun itemFromJson(o: JSONObject?): SupplyItem? {
        if (o == null) return null
        return runCatching {
            val title = o.optString("t", "").trim()
            val author = o.optString("a", "").trim()
            val id = o.optString("i", "").trim()
            if (title.isEmpty() || author.isEmpty() || id.isEmpty()) return null
            val style = runCatching { BookThemeStyle.valueOf(o.optString("s")) }.getOrDefault(BookThemeStyle.FICTION)
            val reviews = ArrayList<String>()
            o.optJSONArray("v")?.let { arr -> for (i in 0 until arr.length()) arr.optString(i, "").takeIf { it.isNotBlank() }?.let { reviews.add(it) } }
            val subjects = ArrayList<String>()
            o.optJSONArray("j")?.let { arr -> for (i in 0 until arr.length()) arr.optString(i, "").takeIf { it.isNotBlank() }?.let { subjects.add(it) } }
            SupplyItem(
                book = BookVolume(
                    id = id,
                    title = title,
                    author = author,
                    style = style,
                    pacing = o.optString("p", "Steady, engaging"),
                    pages = o.optInt("n", 320).coerceIn(1, 5000),
                    isbn = o.optString("b", ""),
                    customCoverUrl = o.optString("c", "").takeIf { it.startsWith("https://") },
                    synopsis = o.optString("y", ""),
                    openingHook = o.optString("h", ""),
                    whyMatch = "Found for your Reading DNA in Open Library and Google Books.",
                    reviewHighlights = reviews,
                    ratingSummary = o.optString("r", ""),
                    isUserAdded = true,
                    googlePreviewUrl = o.optString("g", "").takeIf { it.startsWith("https://books.google.") } ?: "",
                    subjects = subjects
                ),
                subjects = subjects,
                rating = o.optDouble("ra", 0.0).let { if (it.isNaN()) 0.0 else it },
                ratingCount = o.optInt("rc", 0),
                editions = o.optInt("ed", 0),
                wildcard = o.optInt("w", 0) == 1,
                origin = o.optString("o", "s|"),
                sourceKey = o.optString("k", ""),
                needsSynopsis = o.optInt("ns", 0) == 1,
                addedAt = o.optLong("at", 0L)
            )
        }.getOrNull()
    }

    /** Seen keys and query cursors for the backup file (the pool itself is a cache and is not backed up). */
    fun exportJson(context: Context): JSONObject {
        ensureLoaded(context)
        val o = JSONObject()
        synchronized(lock) {
            o.put("seen", JSONArray(SupplyLogic.capSeen(seen.toList())))
            val c = JSONObject()
            cursors.forEach { (k, v) -> c.put(k, v) }
            o.put("cursors", c)
        }
        return o
    }

    fun importJson(context: Context, o: JSONObject) {
        ensureLoaded(context)
        runCatching {
            synchronized(lock) {
                o.optJSONArray("seen")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val k = arr.optString(i, "")
                        if (k.isNotBlank()) seen.add(k)
                    }
                }
                o.optJSONObject("cursors")?.let { c ->
                    val keys = c.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val v = c.optInt(k, 0)
                        val mine = cursors[k]
                        cursors[k] = when {
                            mine == null -> v
                            mine == SupplyLogic.EXHAUSTED || v == SupplyLogic.EXHAUSTED -> SupplyLogic.EXHAUSTED
                            else -> maxOf(mine, v)
                        }
                    }
                }
                val restoredSeen = seen
                pool.removeAll { item -> keysOf(item).any { it in restoredSeen } }
            }
        }
        save(context)
    }

    // ---- pool state -----------------------------------------------------------------------------

    fun poolSize(): Int = synchronized(lock) { pool.size }

    private fun keysOf(item: SupplyItem): List<String> =
        SupplyLogic.keysFor(item.book.title, item.book.author, item.book.isbn, item.sourceKey)

    private fun keysOfBooks(books: List<BookVolume>): HashSet<String> {
        val out = HashSet<String>(books.size * 2)
        for (b in books) out.addAll(SupplyLogic.keysFor(b.title, b.author, b.isbn, ""))
        return out
    }

    /** The shelf reads in Latin script (used to keep results English unless the reader reads otherwise). */
    fun englishShelf(books: List<BookVolume>): Boolean {
        val rated = books.filter { it.vibe != ShelfVibe.UNRATED }
        if (rated.isEmpty()) return true
        return rated.count { SupplyLogic.mostlyLatin(it.title) } * 10 >= rated.size * 7
    }

    /** Loads the saved pool (call off the main thread); true when at least [n] books are ready. */
    suspend fun warmUp(context: Context, n: Int = SupplyLogic.MIN_NEW): Boolean = withContext(Dispatchers.IO) {
        ensureLoaded(context)
        poolSize() >= n
    }

    // ---- batches --------------------------------------------------------------------------------

    class SupplyBatch(val deck: List<FreshCard>, val rows: List<FreshCard>, val books: List<BookVolume>) {
        val size: Int get() = deck.size + rows.size
        val wildCount: Int get() = deck.count { it.wildcard } + rows.count { it.wildcard }
    }

    private class Ranked(val item: SupplyItem, val score: Double, val capped: Boolean, val learned: Double)

    /**
     * Takes the next batch from the pool: the adventure share from wildcards, the rest from the best DNA matches,
     * interleaved. Taken books leave the pool and are remembered as seen. [styleHint] / [paceHint] put matching
     * books first (Matchmaker's genre and pace).
     */
    suspend fun takeBatch(
        context: Context,
        books: List<BookVolume>,
        profile: TasteProfile,
        selected: Set<BookThemeStyle>,
        adventure: Float,
        deckSize: Int,
        rowSize: Int,
        styleHint: BookThemeStyle? = null,
        paceHint: PacingFilter? = null
    ): SupplyBatch = withContext(Dispatchers.Default) {
        ensureLoaded(context)
        val deckWanted = deckSize.coerceAtLeast(0)
        val total = deckWanted + rowSize.coerceAtLeast(0)
        val excluded = keysOfBooks(books)
        val snapshot: List<SupplyItem> = synchronized(lock) {
            excluded.addAll(seen)
            pool.toList()
        }
        val top = SupplyPlanner.topGenres(profile, selected).toHashSet()
        val stale = ArrayList<SupplyItem>()
        val ranked = ArrayList<Ranked>()
        for (item in snapshot) {
            val keys = keysOf(item)
            if (keys.any { it in excluded }) {
                stale.add(item)
                continue
            }
            val b = item.book
            if (TasteEngine.isHardAvoided(b, profile, false)) continue
            val mute = TasteEngine.softMute(b, profile)
            if (!mute.allowed) continue
            val learned = TasteEngine.score(b, profile).learned
            ranked.add(Ranked(item, score(item, learned, top, mute), mute.capped, learned))
            excluded.addAll(keys)
        }
        fun hinted(r: Ranked): Boolean =
            (styleHint == null || r.item.book.style == styleHint) &&
                (paceHint == null || paceHint == PacingFilter.ALL || r.item.book.pacingCategory() == paceHint)
        val order = compareByDescending<Ranked> { if (styleHint != null || paceHint != null) (if (hinted(it)) 1 else 0) else 0 }
            .thenByDescending { it.score }
        val maxCapped = maxOf(1, total / TasteEngine.SOFT_MUTE_EVERY)
        val comfort = SupplyLogic.limitCapped(ranked.filter { !it.item.wildcard }.sortedWith(order), maxCapped) { it.capped }
        val wildRaw = ranked.filter { it.item.wildcard }.sortedWith(order)
        val wild = SupplyLogic.limitCapped(wildRaw, 0) { it.capped }
        val mixed = SupplyLogic.mixBatch(comfort, wild, total, adventure)
        val deckPart = mixed.take(deckWanted)
        val rowPart = mixed.drop(deckWanted)
        val takenIds = mixed.map { it.item.book.id }.toHashSet()
        synchronized(lock) {
            val staleIds = stale.map { s -> s.book.id }.toHashSet()
            pool.removeAll { it.book.id in takenIds || it.book.id in staleIds }
            mixed.forEach { r -> seen.addAll(keysOf(r.item)) }
        }
        if (mixed.isNotEmpty() || stale.isNotEmpty()) save(context)
        SupplyBatch(
            deck = deckPart.map { card(it, profile) },
            rows = rowPart.map { card(it, profile) },
            books = mixed.map { it.item.book }
        )
    }

    /**
     * v3.1: taste dominates (the learned score already holds genre, subjects, author, series, pace and themes);
     * reader rating / popularity is only a tie-breaker of at most ±[TasteEngine.POPULARITY_CAP] points.
     */
    private fun score(
        item: SupplyItem,
        learned: Double,
        top: Set<BookThemeStyle>,
        mute: TasteEngine.SoftMute
    ): Double {
        val pop = TasteEngine.popularityNudge(item.rating, item.ratingCount, item.editions)
        val s = TasteEngine.supplyRankScore(learned, item.book.style in top, pop)
        return TasteEngine.softMuteScore(s, mute)
    }

    private fun card(r: Ranked, profile: TasteProfile): FreshCard =
        FreshCard(
            id = r.item.book.id,
            // v3.1: the honest match % (taste only), the same scale as the rest of the deck.
            percent = if (profile.hasSignals) TasteEngine.matchPercent(r.learned) else 50,
            body = reasonBody(r.item, profile),
            wildcard = r.item.wildcard,
            softMuted = r.capped
        )

    private fun verbOf(b: BookVolume): String = when (b.vibe) {
        ShelfVibe.LOVED -> "loved"
        ShelfVibe.GOOD -> "rated worth it"
        else -> "saved"
    }

    /** An honest reason built from why the book was found and what the reader liked. */
    fun reasonBody(item: SupplyItem, profile: TasteProfile): String {
        val b = item.book
        val ratingText = if (item.rating > 0.0) " (${String.format(java.util.Locale.US, "%.1f", item.rating)}★ from readers)" else ""
        if (item.wildcard) {
            return "Adventure pick: a well-rated ${b.style.label} book$ratingText, a step beyond your Reading DNA."
        }
        val aKey = TasteEngine.authorKey(b.author)
        val byAuthor = if (aKey.isEmpty()) null else profile.likedRefs.firstOrNull { TasteEngine.authorKey(it.author) == aKey }
        if (byAuthor != null) return "By ${b.author}, whose ${byAuthor.title} you ${verbOf(byAuthor)}."
        val kind = item.origin.substringBefore('|')
        val label = item.origin.substringAfter('|', "").trim()
        val styleRef = profile.lovedBooks.firstOrNull { it.style == b.style } ?: profile.likedRefs.firstOrNull { it.style == b.style }
        val nice = label.replaceFirstChar { it.uppercaseChar() }
        return when {
            kind == "k" && label.isNotEmpty() -> "Built around “$label”, a theme from books you've liked."
            kind == "s" && label.isNotEmpty() && styleRef != null -> "$nice — ${b.style.label} like ${styleRef.title}, which you ${verbOf(styleRef)}."
            kind == "s" && label.isNotEmpty() -> "$nice, matched to your Reading DNA."
            styleRef != null -> "${b.style.label} like ${styleRef.title}$ratingText, matched to your Reading DNA."
            else -> "${b.style.label}$ratingText, matched to your Reading DNA."
        }
    }

    /**
     * Fresh cards first (in dealt order, while still unrated and not skipped), then the rest of the ranked deck.
     * A fresh book the ranking left out is shown only when [allowOutside] says the current filters allow it.
     */
    fun frontLoad(
        ranked: List<ReadingDnaEngine.RankedBook>,
        fresh: List<FreshCard>,
        books: List<BookVolume>,
        allowOutside: (BookVolume) -> Boolean
    ): List<ReadingDnaEngine.RankedBook> {
        if (fresh.isEmpty()) return ranked
        val byId = HashMap<String, ReadingDnaEngine.RankedBook>(ranked.size * 2)
        for (r in ranked) byId[r.book.id] = r
        val bookById = HashMap<String, BookVolume>(books.size * 2)
        for (b in books) bookById[b.id] = b
        val front = ArrayList<ReadingDnaEngine.RankedBook>()
        val frontIds = HashSet<String>()
        for (f in fresh) {
            val b = bookById[f.id] ?: continue
            if (b.vibe != ShelfVibe.UNRATED || b.isDismissed || !frontIds.add(b.id)) continue
            val r = byId[f.id]
            if (r != null) {
                val reason = if (r.isNextInSeries) r.reason else "${r.matchPercent}% Match — ${f.body}"
                front.add(r.copy(reason = reason, isWildcard = r.isWildcard || f.wildcard))
            } else if (allowOutside(b)) {
                front.add(
                    ReadingDnaEngine.RankedBook(
                        book = b,
                        matchPercent = f.percent,
                        reason = "${f.percent}% Match — ${f.body}",
                        isWildcard = f.wildcard,
                        isSoftMuted = f.softMuted
                    )
                )
            } else {
                frontIds.remove(b.id)
            }
        }
        if (front.isEmpty()) return ranked
        return front + ranked.filter { it.book.id !in frontIds }
    }

    /** How many dealt cards are still waiting in the deck. */
    fun remaining(fresh: List<FreshCard>, books: List<BookVolume>): Int {
        if (fresh.isEmpty()) return 0
        val ids = fresh.map { it.id }.toHashSet()
        return books.count { it.id in ids && it.vibe == ShelfVibe.UNRATED && !it.isDismissed }
    }

    /**
     * Drops the oldest dealt-but-never-touched supply books beyond [BACKLOG_KEEP] so the saved shelf stays small.
     * They are already in the seen ledger, so they never come back. Books the reader touched are always kept.
     */
    fun pruneBacklog(books: List<BookVolume>, keepIds: Set<String>): List<BookVolume> {
        var untouched = 0
        var dropped = false
        val out = ArrayList<BookVolume>(books.size)
        for (b in books) {
            val idle = b.id.startsWith("sp_") && b.vibe == ShelfVibe.UNRATED && !b.isDismissed && b.skipCount == 0 &&
                !b.isPinnedPriority && b.readingStartedAt == 0L && b.id !in keepIds
            if (idle) {
                untouched += 1
                if (untouched > BACKLOG_KEEP) {
                    dropped = true
                    continue
                }
            }
            out.add(b)
        }
        return if (dropped) out else books
    }

    // ---- top-up ---------------------------------------------------------------------------------

    /**
     * Fills the pool towards [SupplyLogic.POOL_TARGET] with parallel, time-limited batches of DNA queries.
     * A non-urgent call returns at once when another top-up is running; an urgent one waits for it.
     * Returns the number of books added.
     */
    suspend fun topUp(
        context: Context,
        books: List<BookVolume>,
        profile: TasteProfile,
        selected: Set<BookThemeStyle>,
        adventure: Float,
        urgent: Boolean = false
    ): Int {
        if (urgent) {
            return topUpMutex.withLock { runTopUp(context, books, profile, selected, adventure) }
        }
        if (!topUpMutex.tryLock()) return 0
        return try {
            runTopUp(context, books, profile, selected, adventure)
        } finally {
            topUpMutex.unlock()
        }
    }

    /** A refresh that found the pool short waits for one quick top-up, never longer than [QUICK_TIMEOUT_MS]. */
    suspend fun topUpQuick(
        context: Context,
        books: List<BookVolume>,
        profile: TasteProfile,
        selected: Set<BookThemeStyle>,
        adventure: Float
    ): Int = withTimeoutOrNull(QUICK_TIMEOUT_MS) {
        runCatching { topUp(context, books, profile, selected, adventure, urgent = true) }.getOrDefault(0)
    } ?: 0

    private class FetchResult(val ok: Boolean, val items: List<SupplyItem>)

    private suspend fun runTopUp(
        context: Context,
        books: List<BookVolume>,
        profile: TasteProfile,
        selected: Set<BookThemeStyle>,
        adventure: Float
    ): Int = withContext(Dispatchers.IO) {
        ensureLoaded(context)
        // v2.9.1: a pool saved by an older version gets its covers warmed once.
        if (CoverMemory.claimPoolWarm(context)) {
            CoverPrefetch.prefetchPool(context, synchronized(lock) { pool.map { it.book } })
        }
        if (poolSize() >= SupplyLogic.POOL_TARGET) return@withContext 0
        val english = englishShelf(books)
        val excluded = keysOfBooks(books)
        synchronized(lock) {
            excluded.addAll(seen)
            pool.forEach { excluded.addAll(keysOf(it)) }
        }
        val plan = SupplyPlanner.plan(profile, selected, english)
        val used = HashSet<String>()
        var added = 0
        var round = 0
        var anyRoundOk = false
        var fetched = false
        while (round < TOP_UP_ROUNDS && poolSize() < SupplyLogic.POOL_TARGET) {
            val queries = chooseQueries(plan, used, adventure)
            if (queries.isEmpty()) {
                resetExhausted(plan)
                break
            }
            queries.forEach { used.add(it.id) }
            fetched = true
            val results: List<FetchResult?> = coroutineScope {
                queries.map { q ->
                    async { withTimeoutOrNull(FETCH_TIMEOUT_MS) { runCatching { fetchQuery(q, english) }.getOrNull() } }
                }.awaitAll()
            }
            var roundOk = false
            val fresh = ArrayList<SupplyItem>()
            for (r in results) {
                if (r == null) continue
                if (r.ok) roundOk = true
                for (item in r.items) {
                    val keys = keysOf(item)
                    if (keys.any { it in excluded }) continue
                    if (TasteEngine.isHardAvoided(item.book, profile, false)) continue
                    if (!TasteEngine.softMute(item.book, profile).allowed) continue
                    if (item.wildcard && !SupplyLogic.wildQualityOk(item.rating, item.ratingCount, item.editions)) continue
                    excluded.addAll(keys)
                    fresh.add(item)
                }
            }
            if (roundOk) anyRoundOk = true
            if (fresh.isNotEmpty()) {
                synchronized(lock) {
                    pool.addAll(fresh)
                    if (pool.size > SupplyLogic.POOL_CAP) {
                        val keep = pool.sortedByDescending { it.addedAt }.take(SupplyLogic.POOL_CAP)
                        pool.clear()
                        pool.addAll(keep)
                    }
                }
                added += fresh.size
                // v2.9.1: warm the new books' covers on disk (both sizes, low priority, capped workers).
                CoverPrefetch.prefetchPool(context, fresh.map { it.book })
            }
            if (!roundOk) break
            round += 1
        }
        if (fetched) lastOffline = !anyRoundOk
        fillSynopses()
        save(context)
        added
    }

    private fun chooseQueries(plan: List<SupplyQuery>, used: Set<String>, adventure: Float): List<SupplyQuery> {
        val open = plan.filter { q ->
            q.id !in used && (cursorOf(q.id + "@ol") != SupplyLogic.EXHAUSTED || cursorOf(q.id + "@gb") != SupplyLogic.EXHAUSTED)
        }
        val comfort = open.filter { !it.wildcard }
        val wild = open.filter { it.wildcard }
        val a = if (adventure.isNaN()) SupplyLogic.DEFAULT_ADVENTURE else adventure.coerceIn(0f, 1f)
        val nWild = if (a < 0.05f) 0 else maxOf(1, (8 * a + 0.5f).toInt())
        val nComfort = maxOf(3, 8 - nWild)
        val seed = System.nanoTime()
        val pickedComfort = SupplyLogic.weightedPick(comfort.map { it.weight }, nComfort, seed).map { comfort[it] }
        val pickedWild = SupplyLogic.weightedPick(wild.map { it.weight }, nWild, seed + 1L).map { wild[it] }
        return pickedComfort + pickedWild
    }

    private fun resetExhausted(plan: List<SupplyQuery>) {
        synchronized(lock) {
            plan.forEach { q ->
                cursors.remove(q.id + "@ol")
                cursors.remove(q.id + "@gb")
            }
        }
    }

    private fun cursorOf(key: String): Int = synchronized(lock) { cursors[key] ?: 0 }

    private fun setCursor(key: String, value: Int) {
        synchronized(lock) {
            cursors[key] = value
            if (cursors.size > MAX_CURSORS) {
                val first = cursors.keys.firstOrNull()
                if (first != null) cursors.remove(first)
            }
        }
    }

    // ---- network --------------------------------------------------------------------------------

    private class Parsed(val rawCount: Int, val items: List<SupplyItem>)

    private fun olBlocked(): Boolean = System.currentTimeMillis() < olBlockedUntil
    private fun gbBlocked(): Boolean = System.currentTimeMillis() < gbBlockedUntil

    private fun backoffMs(streak: Int, rateLimited: Boolean): Long {
        val base = if (rateLimited) 60_000L else 15_000L
        return (base shl (streak - 1).coerceIn(0, 4)).coerceAtMost(10 * 60_000L)
    }

    private fun noteFailure(google: Boolean, rateLimited: Boolean) {
        val now = System.currentTimeMillis()
        if (google) {
            gbFailStreak += 1
            gbBlockedUntil = now + backoffMs(gbFailStreak, rateLimited)
        } else {
            olFailStreak += 1
            olBlockedUntil = now + backoffMs(olFailStreak, rateLimited)
        }
    }

    private fun noteSuccess(google: Boolean) {
        if (google) gbFailStreak = 0 else olFailStreak = 0
    }

    /** One page of one query: the source walked less far first; on an error the other source is tried. */
    private fun fetchQuery(q: SupplyQuery, english: Boolean): FetchResult {
        val olKey = q.id + "@ol"
        val gbKey = q.id + "@gb"
        val olCursor = cursorOf(olKey)
        val gbCursor = cursorOf(gbKey)
        val preferOl = when {
            olCursor == SupplyLogic.EXHAUSTED -> false
            gbCursor == SupplyLogic.EXHAUSTED -> true
            olBlocked() -> false
            gbBlocked() -> true
            // Wildcards need reader ratings or edition counts, which Open Library reports far more often.
            q.wildcard -> true
            else -> olCursor <= gbCursor
        }
        val order = if (preferOl) listOf(false, true) else listOf(true, false)
        var attempted = false
        for (google in order) {
            val key = if (google) gbKey else olKey
            val c = cursorOf(key)
            if (c == SupplyLogic.EXHAUSTED) continue
            if (if (google) gbBlocked() else olBlocked()) continue
            attempted = true
            val parsed = if (google) fetchGoogle(q, c, english) else fetchOpenLibrary(q, c, english)
            if (parsed == null) continue
            noteSuccess(google)
            setCursor(key, SupplyLogic.advanceCursor(c, parsed.rawCount))
            return FetchResult(true, parsed.items)
        }
        // Nothing left to walk counts as a healthy (empty) answer; errors on both sources do not.
        return FetchResult(!attempted, emptyList())
    }

    private class HttpReply(val code: Int, val body: String?)

    private fun httpGet(urlStr: String, timeoutMs: Int = 7000): HttpReply {
        var conn: HttpURLConnection? = null
        return try {
            val c = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("User-Agent", "LeafwhirlAndroid/2.8 (BookDiscovery)")
                setRequestProperty("Accept", "application/json")
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
            }
            conn = c
            val code = c.responseCode
            val body = if (code == 200) c.inputStream.bufferedReader().use { it.readText() } else null
            HttpReply(code, body)
        } catch (_: Exception) {
            HttpReply(-1, null)
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    private fun fetchOpenLibrary(q: SupplyQuery, cursor: Int, english: Boolean): Parsed? {
        val fields = "key,title,author_name,cover_i,isbn,subject,first_sentence,ratings_average,ratings_count,language,number_of_pages_median,edition_count"
        val url = "https://openlibrary.org/search.json?q=${enc(q.ol)}&page=${SupplyLogic.openLibraryPage(cursor)}" +
            "&limit=$PAGE_SIZE&fields=$fields"
        val reply = httpGet(url)
        val body = reply.body
        if (reply.code != 200 || body == null) {
            noteFailure(google = false, rateLimited = reply.code == 429 || reply.code == 503)
            return null
        }
        // A body that is not JSON (a captive portal, a proxy error page) is a failure, not an empty last page:
        // treating it as empty would mark the query exhausted.
        val root = runCatching { JSONObject(body) }.getOrNull()
        if (root == null) {
            noteFailure(google = false, rateLimited = false)
            return null
        }
        val docs = root.optJSONArray("docs") ?: return Parsed(0, emptyList())
        val items = ArrayList<SupplyItem>()
        val now = System.currentTimeMillis()
        for (i in 0 until docs.length()) {
            val doc = docs.optJSONObject(i) ?: continue
            runCatching { parseOpenLibraryDoc(doc, q, english, now) }.getOrNull()?.let { items.add(it) }
        }
        return Parsed(docs.length(), items)
    }

    private fun parseOpenLibraryDoc(doc: JSONObject, q: SupplyQuery, english: Boolean, now: Long): SupplyItem? {
        val title = doc.optString("title", "").trim()
        val authorArr = doc.optJSONArray("author_name")
        val author = if (authorArr != null && authorArr.length() > 0) authorArr.optString(0, "").trim() else ""
        if (title.isEmpty() || author.isEmpty()) return null
        if (SupplyLogic.isJunkTitle(title) || SupplyLogic.isJunkAuthor(author)) return null
        val coverId = doc.optInt("cover_i", 0)
        if (coverId <= 0) return null
        if (english) {
            val langs = doc.optJSONArray("language")
            if (langs != null && langs.length() > 0) {
                var hasEng = false
                for (j in 0 until langs.length()) if (langs.optString(j, "") == "eng") hasEng = true
                if (!hasEng) return null
            }
            if (!SupplyLogic.mostlyLatin(title)) return null
        }
        val workKey = doc.optString("key", "").replace("/works/", "").trim()
        if (workKey.isEmpty() || !workKey.all { it.isLetterOrDigit() }) return null
        var isbn = ""
        doc.optJSONArray("isbn")?.let { arr ->
            for (j in 0 until minOf(arr.length(), 8)) {
                val cand = arr.optString(j, "")
                if (cand.length == 13) {
                    isbn = cand
                    break
                } else if (isbn.isEmpty() && cand.length == 10) {
                    isbn = cand
                }
            }
        }
        val subjects = ArrayList<String>()
        doc.optJSONArray("subject")?.let { arr ->
            for (j in 0 until minOf(arr.length(), 12)) {
                val s = arr.optString(j, "").trim().lowercase()
                if (s.isNotEmpty() && s.length <= 60) subjects.add(s)
            }
        }
        val subjectText = subjects.joinToString(" ")
        val style = if (q.trustStyle) q.style else SupplyPlanner.inferStyle("$subjectText $title", q.style)
        val pages = doc.optInt("number_of_pages_median", 0).let { if (it in 40..2500) it else 320 }
        val pacing = SupplyPlanner.pacingFor(style, subjectText, pages)
        val firstArr = doc.optJSONArray("first_sentence")
        val first = (if (firstArr != null && firstArr.length() > 0) firstArr.optString(0, "") else "").trim()
        val rating = doc.optDouble("ratings_average", 0.0).let { if (it.isNaN() || it < 0.0 || it > 5.0) 0.0 else it }
        val ratingCount = doc.optInt("ratings_count", 0).coerceAtLeast(0)
        val editions = doc.optInt("edition_count", 0).coerceAtLeast(0)
        // v2.9.1: the first sentence is kept as the opening hook only; SynopsisEnricher fetches the real blurb.
        val base = when {
            subjects.isNotEmpty() -> "Open Library files this book under ${subjects.take(3).joinToString(", ")}."
            else -> "$title by $author, found for your Reading DNA on Open Library."
        }
        val ratingNote = if (rating > 0.0) {
            val countStr = if (ratingCount > 0) " ($ratingCount ratings)" else ""
            "Open Library: ${String.format(java.util.Locale.US, "%.1f", rating)} ★$countStr • ${style.label}"
        } else {
            "Open Library • ${style.label}"
        }
        val book = BookVolume(
            id = "sp_ol_$workKey",
            title = title,
            author = author,
            style = style,
            pacing = pacing,
            pages = pages,
            isbn = isbn,
            customCoverUrl = "https://covers.openlibrary.org/b/id/$coverId-L.jpg",
            synopsis = enrichSynopsis(base, pacing, style, pages),
            openingHook = if (first.length >= 20) "\"${sanitizeSpoilerFreeSynopsis(first, 220)}\" — Opening line" else "",
            whyMatch = "Found for your Reading DNA in Open Library and Google Books.",
            reviewHighlights = listOf(
                if (rating > 0.0) "Rated ${String.format(java.util.Locale.US, "%.1f", rating)}/5 on Open Library." else "From the Open Library catalogue ($editions editions).",
                "Filed under ${style.label} ($pages pages)."
            ),
            ratingSummary = ratingNote,
            isUserAdded = true,
            subjects = subjects
        )
        return SupplyItem(
            book = book,
            subjects = subjects,
            rating = rating,
            ratingCount = ratingCount,
            editions = editions,
            wildcard = q.wildcard,
            origin = q.kind + "|" + q.label,
            sourceKey = "ol:$workKey",
            needsSynopsis = true,
            addedAt = now
        )
    }

    private fun fetchGoogle(q: SupplyQuery, cursor: Int, english: Boolean): Parsed? {
        val lang = if (english) "&langRestrict=en" else ""
        val url = "https://www.googleapis.com/books/v1/volumes?q=${enc(q.gb)}" +
            "&startIndex=${SupplyLogic.googleStartIndex(cursor, PAGE_SIZE)}&maxResults=$PAGE_SIZE&printType=books&orderBy=relevance$lang"
        val reply = httpGet(url)
        val body = reply.body
        if (reply.code != 200 || body == null) {
            noteFailure(google = true, rateLimited = reply.code == 429 || reply.code == 403)
            return null
        }
        val root = runCatching { JSONObject(body) }.getOrNull()
        if (root == null) {
            noteFailure(google = true, rateLimited = false)
            return null
        }
        val items = root.optJSONArray("items") ?: return Parsed(0, emptyList())
        val out = ArrayList<SupplyItem>()
        val now = System.currentTimeMillis()
        for (i in 0 until items.length()) {
            val vol = items.optJSONObject(i) ?: continue
            runCatching { parseGoogleVolume(vol, q, english, now) }.getOrNull()?.let { out.add(it) }
        }
        return Parsed(items.length(), out)
    }

    private fun parseGoogleVolume(vol: JSONObject, q: SupplyQuery, english: Boolean, now: Long): SupplyItem? {
        val volId = vol.optString("id", "").trim()
        if (volId.isEmpty() || !volId.all { it.isLetterOrDigit() || it == '_' || it == '-' }) return null
        val info = vol.optJSONObject("volumeInfo") ?: return null
        val title = info.optString("title", "").trim()
        val authorsArr = info.optJSONArray("authors")
        val author = if (authorsArr != null && authorsArr.length() > 0) authorsArr.optString(0, "").trim() else ""
        if (title.isEmpty() || author.isEmpty()) return null
        if (SupplyLogic.isJunkTitle(title) || SupplyLogic.isJunkAuthor(author)) return null
        if (english && (info.optString("language", "en") != "en" || !SupplyLogic.mostlyLatin(title))) return null
        val imageLinks = info.optJSONObject("imageLinks") ?: return null
        val thumb = imageLinks.optString("thumbnail", "").ifBlank { imageLinks.optString("smallThumbnail", "") }
            .replace("http://", "https://")
            .replace("&edge=curl", "")
        if (!thumb.startsWith("https://")) return null
        var isbn = ""
        info.optJSONArray("industryIdentifiers")?.let { ids ->
            for (j in 0 until ids.length()) {
                val ident = ids.optJSONObject(j) ?: continue
                val t = ident.optString("type")
                if (t == "ISBN_13" || t == "ISBN_10") {
                    isbn = ident.optString("identifier")
                    if (t == "ISBN_13") break
                }
            }
        }
        val subjects = ArrayList<String>()
        info.optJSONArray("categories")?.let { arr ->
            for (j in 0 until minOf(arr.length(), 6)) {
                val s = arr.optString(j, "").trim().lowercase()
                if (s.isNotEmpty()) subjects.add(s)
            }
        }
        val subjectText = subjects.joinToString(" ")
        val style = if (q.trustStyle) q.style else SupplyPlanner.inferStyle("$subjectText $title", q.style)
        val pages = info.optInt("pageCount", 0).let { if (it in 40..2500) it else 320 }
        val pacing = SupplyPlanner.pacingFor(style, subjectText, pages)
        // Google descriptions and snippets are simple HTML with entities ("&#39;", "<b>"): plain prose only.
        val desc = SynopsisText.cleanHtml(info.optString("description", ""))
        val snippet = SynopsisText.cleanHtml(vol.optJSONObject("searchInfo")?.optString("textSnippet", "").orEmpty())
        val rating = info.optDouble("averageRating", 0.0).let { if (it.isNaN() || it < 0.0 || it > 5.0) 0.0 else it }
        val ratingCount = info.optInt("ratingsCount", 0).coerceAtLeast(0)
        val base = when {
            desc.length >= 60 -> desc
            snippet.length > desc.length -> snippet
            desc.isNotEmpty() -> desc
            else -> "$title by $author, found for your Reading DNA on Google Books."
        }
        val viewability = vol.optJSONObject("accessInfo")?.optString("viewability", "")?.trim().orEmpty()
        val previewUrl = if (viewability == "PARTIAL" || viewability == "ALL_PAGES") {
            "https://books.google.com/books?id=$volId&printsec=frontcover"
        } else {
            ""
        }
        val ratingNote = if (rating > 0.0) {
            val countStr = if (ratingCount > 0) " ($ratingCount ratings)" else ""
            "Google Books: ${String.format(java.util.Locale.US, "%.1f", rating)} ★$countStr • ${style.label}"
        } else {
            "Google Books • ${style.label}"
        }
        val book = BookVolume(
            id = "sp_gb_$volId",
            title = title,
            author = author,
            style = style,
            pacing = pacing,
            pages = pages,
            isbn = isbn,
            customCoverUrl = thumb,
            synopsis = enrichSynopsis(base, pacing, style, pages),
            openingHook = if (snippet.length >= 20) "\"${sanitizeSpoilerFreeSynopsis(snippet, 220)}\"" else "",
            whyMatch = "Found for your Reading DNA in Open Library and Google Books.",
            reviewHighlights = listOf(
                if (rating > 0.0) "Rated ${String.format(java.util.Locale.US, "%.1f", rating)}/5 across Google Books readers." else "From the Google Books catalogue.",
                "Filed under ${style.label} ($pages pages)."
            ),
            ratingSummary = ratingNote,
            isUserAdded = true,
            googlePreviewUrl = previewUrl,
            subjects = subjects
        )
        return SupplyItem(
            book = book,
            subjects = subjects,
            rating = rating,
            ratingCount = ratingCount,
            editions = 0,
            wildcard = q.wildcard,
            origin = q.kind + "|" + q.label,
            sourceKey = "gb:${volId.lowercase()}",
            needsSynopsis = false,
            addedAt = now
        )
    }

    /** Fetches Open Library descriptions for a few pooled books that only have a first line or subjects. */
    private suspend fun fillSynopses() {
        if (olBlocked() || lastOffline) return
        val targets: List<SupplyItem> = synchronized(lock) {
            pool.filter { it.needsSynopsis && it.sourceKey.startsWith("ol:") }.take(SYNOPSIS_FETCHES)
        }
        if (targets.isEmpty()) return
        val updates: List<Pair<String, String?>> = coroutineScope {
            targets.map { item ->
                async {
                    val desc = withTimeoutOrNull(8_000L) {
                        runCatching { workDescription(item.sourceKey.removePrefix("ol:"))?.let { SynopsisText.cleanOpenLibrary(it) } }.getOrNull()
                    }
                    item.book.id to desc
                }
            }.awaitAll()
        }
        synchronized(lock) {
            for ((id, desc) in updates) {
                val idx = pool.indexOfFirst { it.book.id == id }
                if (idx < 0) continue
                val item = pool[idx]
                // null = the lookup failed (offline, timeout): keep the flag so a later top-up tries again.
                if (desc == null) continue
                pool[idx] = if (desc.length >= 60) {
                    val b = item.book
                    item.copy(book = b.copy(synopsis = enrichSynopsis(desc, b.pacing, b.style, b.pages)), needsSynopsis = false)
                } else {
                    item.copy(needsSynopsis = false)
                }
            }
        }
    }

    /** The work's description; "" when Open Library has none (a real answer), null when the lookup failed. */
    private fun workDescription(workId: String): String? {
        if (workId.isEmpty() || !workId.all { it.isLetterOrDigit() }) return ""
        val reply = httpGet("https://openlibrary.org/works/$workId.json", timeoutMs = 6000)
        if (reply.code == 404) return ""
        val body = reply.body ?: return null
        val obj = JSONObject(body)
        val field = obj.opt("description") ?: return ""
        val text = when (field) {
            is String -> field
            is JSONObject -> field.optString("value", "")
            else -> ""
        }.trim()
        return text
    }
}
