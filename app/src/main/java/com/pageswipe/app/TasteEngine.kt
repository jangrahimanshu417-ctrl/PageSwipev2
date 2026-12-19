package com.pageswipe.app

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.random.Random

// ---------------------------------------------------------------------------
// Taste Engine v2: learns from every swipe (right AND left), every rating,
// every DNF, and turns strong negative evidence into transparent, undoable
// "turn-offs" (genres / authors / series / themes).
// v2.8.1 smart soft mute: a muted ("show less often") genre, author or series is never
// hard-blocked. Its books are ranked far lower, only its standout books qualify, at most
// about one card in twelve comes from it, and books that resemble something the reader
// loved break through almost unpenalised.
//
// v3.1 "airtight" Reading DNA:
//  * every subject tag of a book is learned from (normalised phrases + their words), the genre is only coarse;
//  * keywords include adjacent-word phrases (bigrams) with stop-words and document-frequency limits;
//  * the five traits only count when a book has real (non-placeholder) values;
//  * ratings fade with a ~9-month half-life; all-time favourites never fade (normalised per genre);
//  * a left swipe is weighed by how closely the reader looked and never touches pace;
//  * popularity is a bounded tie-breaker; the match % is honest (logistic of the learned score, 1..99).
// The scoring core is pure Kotlin (no Context) and covered by the simulated-reader tests.
// ---------------------------------------------------------------------------

enum class TasteMuteKind { GENRE, AUTHOR, SERIES, THEME }

/** A muted (or user-unmuted) item, shown on the Reading DNA tab. */
data class TasteMute(
    val kind: TasteMuteKind,
    val key: String,
    val label: String,
    val evidence: Int,
    val why: String
)

/**
 * Explicit unmutes made by the reader. The value is the amount of negative evidence that existed
 * when they unmuted; an auto-mute only comes back once clearly stronger new evidence piles up.
 */
data class TasteOverrides(
    val unmutedGenres: Map<String, Int> = emptyMap(),
    val unmutedAuthors: Map<String, Int> = emptyMap(),
    val unmutedSeries: Map<String, Int> = emptyMap(),
    val unmutedThemes: Map<String, Int> = emptyMap()
) {
    fun mapFor(kind: TasteMuteKind): Map<String, Int> = when (kind) {
        TasteMuteKind.GENRE -> unmutedGenres
        TasteMuteKind.AUTHOR -> unmutedAuthors
        TasteMuteKind.SERIES -> unmutedSeries
        TasteMuteKind.THEME -> unmutedThemes
    }

    fun withUnmute(kind: TasteMuteKind, key: String, evidence: Int): TasteOverrides {
        val entry: Pair<String, Int> = key to evidence.coerceAtLeast(0)
        return when (kind) {
            TasteMuteKind.GENRE -> copy(unmutedGenres = unmutedGenres + entry)
            TasteMuteKind.AUTHOR -> copy(unmutedAuthors = unmutedAuthors + entry)
            TasteMuteKind.SERIES -> copy(unmutedSeries = unmutedSeries + entry)
            TasteMuteKind.THEME -> copy(unmutedThemes = unmutedThemes + entry)
        }
    }

    fun withoutUnmute(kind: TasteMuteKind, key: String): TasteOverrides = when (kind) {
        TasteMuteKind.GENRE -> copy(unmutedGenres = unmutedGenres - key)
        TasteMuteKind.AUTHOR -> copy(unmutedAuthors = unmutedAuthors - key)
        TasteMuteKind.SERIES -> copy(unmutedSeries = unmutedSeries - key)
        TasteMuteKind.THEME -> copy(unmutedThemes = unmutedThemes - key)
    }

    fun isEmpty(): Boolean =
        unmutedGenres.isEmpty() && unmutedAuthors.isEmpty() && unmutedSeries.isEmpty() && unmutedThemes.isEmpty()
}

/** v3.1: how sure the Reading DNA is, from the number of explicit ratings (likes, saves, DNFs, too slow). */
enum class DnaConfidence { LEARNING, STEADY, CONFIDENT }

/** The learned, multi-feature taste profile. Built once per change of the book list / overrides (off the main thread). */
class TasteProfile(
    val hasSignals: Boolean,
    val likedCount: Int,
    val savedCount: Int,
    val skippedCount: Int,
    val dnfCount: Int,
    val tooSlowCount: Int,
    val totalEvents: Int,
    val genreAffinity: Map<BookThemeStyle, Double>,
    val genreEvidence: Map<BookThemeStyle, Int>,
    val genreLikes: Map<BookThemeStyle, Int>,
    val paceAffinity: Map<PacingFilter, Double>,
    val lengthAffinity: Map<LibraryLength, Double>,
    val moodAffinity: Map<MoodContextFilter, Double>,
    val authorAffinity: Map<String, Double>,
    val seriesAffinity: Map<String, Double>,
    val tokenWeights: Map<String, Double>,
    val likedCentroid: DoubleArray?,
    val likedConfidence: Double,
    val dislikedCentroid: DoubleArray?,
    val dislikedConfidence: Double,
    val dislikeAxisWeights: DoubleArray,
    val mutedGenres: Set<BookThemeStyle>,
    val mutedAuthors: Set<String>,
    val mutedSeries: Set<String>,
    val mutes: List<TasteMute>,
    val unmutedByUser: List<TasteMute>,
    val turnOffThemes: List<TasteMute>,
    val leanings: List<String>,
    val avoidances: List<String>,
    val hatedBooks: List<BookVolume>,
    val slowCeiling: Int,
    val slowRejectVerb: String,
    val dislikedGenreVerb: Map<BookThemeStyle, String>,
    val recentHistory: List<BookVolume>,
    val likedRefs: List<BookVolume>,
    val lovedSeriesRoots: Set<String>,
    val dislikedSeriesRoots: Set<String>,
    /** v2.8.1: all-time favourites first, then books rated Loved, then Worth it (used for the soft-mute break-through). */
    val lovedBooks: List<BookVolume> = emptyList(),
    /** v3.1: learned affinity per normalised subject phrase (e.g. "epic fantasy", "time travel"). */
    val subjectAffinity: Map<String, Double> = emptyMap(),
    /** v3.1: explicit ratings behind the profile (likes, saves, DNFs, too slow; skips are not ratings). */
    val ratingCount: Int = 0,
    /** v3.1: books pinned as all-time favourites. */
    val favouriteCount: Int = 0,
    /**
     * v3.1: average pace / length / mood affinity. Scores use the difference from it, so a reader who likes
     * everything they rate doesn't lift every book alike (these features rank by contrast).
     */
    val paceBaseline: Double = 0.0,
    val lengthBaseline: Double = 0.0,
    val moodBaseline: Double = 0.0
) {
    /** e.g. "12 likes, 3 saves, 9 skips and 2 DNFs" (empty when there are no signals). */
    fun signalPhrase(): String = TasteEngine.countPhrase(likedCount, savedCount, skippedCount, dnfCount, tooSlowCount)

    val confidence: DnaConfidence get() = TasteEngine.confidenceOf(ratingCount)
}

object TasteEngine {

    // ---- signal model -------------------------------------------------------------------------

    private enum class SigKind { LOVE, GOOD, SAVE, SKIP, TOO_SLOW, DNF }

    /**
     * [content] = signed weight for genre/author/keywords/subjects/traits; [pace] = signed weight for pace;
     * [fade] = recency multiplier (1.0 for all-time favourites).
     */
    private class Sig(val kind: SigKind, val content: Double, val pace: Double, val fade: Double, val favourite: Boolean)

    private class Acc {
        var pos: Double = 0.0
        var neg: Double = 0.0
        var loves: Int = 0
        var saves: Int = 0
        var skips: Int = 0
        var tooSlow: Int = 0
        var dnf: Int = 0

        val hated: Int get() = tooSlow + dnf
        val dislikes: Int get() = skips + tooSlow + dnf
        val likes: Int get() = loves + saves

        fun affinity(prior: Double): Double {
            val total = pos + neg
            return if (total <= 0.0) 0.0 else (pos - neg) / (total + prior)
        }

        fun feed(kind: SigKind, weight: Double) {
            if (weight >= 0.0) pos += weight else neg += -weight
            when (kind) {
                SigKind.LOVE, SigKind.GOOD -> loves += 1
                SigKind.SAVE -> saves += 1
                SigKind.SKIP -> skips += 1
                SigKind.TOO_SLOW -> tooSlow += 1
                SigKind.DNF -> dnf += 1
            }
        }

        fun dislikeVerb(): String = when {
            tooSlow > 0 && tooSlow >= dnf && tooSlow * 2 >= skips -> "called too slow"
            dnf > 0 && dnf * 2 >= skips -> "didn't finish"
            else -> "skipped"
        }
    }

    // Bayesian smoothing priors (pseudo-evidence pulling every affinity toward neutral 0).
    private const val PRIOR_GENRE = 3.0
    private const val PRIOR_PACE = 3.0
    private const val PRIOR_LENGTH = 4.0
    private const val PRIOR_MOOD = 4.0
    private const val PRIOR_AUTHOR = 2.0
    private const val PRIOR_SERIES = 2.0
    private const val PRIOR_TOKEN = 2.5
    private const val PRIOR_SUBJECT = 2.0
    private const val MAX_VOCAB = 600
    private const val MAX_SUBJECT_VOCAB = 300

    // ---- v3.1 recency, favourites, skips, confidence ------------------------------------------

    /** Ratings lose half their weight in about nine months. */
    const val HALF_LIFE_DAYS = 270.0
    /** Very old ratings keep a whisper of weight so a returning reader isn't a stranger. */
    const val FADE_FLOOR = 0.1
    private const val DAY_MS = 86_400_000.0

    /** Extra weight of an all-time favourite on top of a Loved rating (divided by √(favourites in its genre)). */
    const val FAVOURITE_BONUS = 2.0

    /** Skip depth: unknown (older data), a quick swipe on the cover, a normal look, a considered pass. */
    const val SKIP_UNKNOWN = 0
    const val SKIP_GLANCE = 1
    const val SKIP_LOOKED = 2
    const val SKIP_CONSIDERED = 3

    /** Fewer explicit ratings than this: the match % is shown with "Still learning · N ratings". */
    const val LEARNING_RATINGS = 15
    const val CONFIDENT_RATINGS = 40

    /** Popularity / reader rating may move a ranking score by at most this much (taste moves it by 20 per unit). */
    const val POPULARITY_CAP = 3.0

    /** Exponential recency fade for an event at [stamp] (0 / unknown / future = now). */
    fun fadeOf(stamp: Long, now: Long): Double {
        if (stamp <= 0L || stamp >= now) return 1.0
        val days = (now - stamp).toDouble() / DAY_MS
        return maxOf(FADE_FLOOR, 0.5.pow(days / HALF_LIFE_DAYS))
    }

    /** When the reader rated / saved [b]: the stored time, else the best older date; 0 = unknown (treated as now). */
    fun ratingStampOf(b: BookVolume): Long = when {
        b.ratedAt > 0L -> b.ratedAt
        b.vibe == ShelfVibe.WANT_TO_READ -> b.savedAt
        b.vibe == ShelfVibe.LOVED || b.vibe == ShelfVibe.GOOD || b.vibe == ShelfVibe.TOO_SLOW -> b.finishedAt
        else -> 0L
    }

    /** Pinned all-time favourites count as loved (a later DNF / too-slow verdict wins over an old pin). */
    fun isFavourite(b: BookVolume): Boolean =
        b.isAllTimeFavourite && b.vibe != ShelfVibe.TOO_SLOW && b.vibe != ShelfVibe.DNF

    fun confidenceOf(ratings: Int): DnaConfidence = when {
        ratings < LEARNING_RATINGS -> DnaConfidence.LEARNING
        ratings < CONFIDENT_RATINGS -> DnaConfidence.STEADY
        else -> DnaConfidence.CONFIDENT
    }

    /** "Still learning · 4 ratings" while the DNA has few ratings, else null. */
    fun confidenceNote(profile: TasteProfile?): String? {
        val n = profile?.ratingCount ?: 0
        if (n >= LEARNING_RATINGS) return null
        return when (n) {
            0 -> "Still learning · no ratings yet"
            1 -> "Still learning · 1 rating"
            else -> "Still learning · $n ratings"
        }
    }

    /** The label beside a match %: "82% match", or "62% · Still learning · 4 ratings". */
    fun matchLabel(percent: Int, profile: TasteProfile?): String {
        val note = confidenceNote(profile)
        return if (note == null) "$percent% match" else "$percent% · $note"
    }

    /**
     * Honest match % from the learned taste score: a logistic curve (0 → 50%, +1 → 78%, +2 → 92%, −1 → 22%),
     * clamped only to 1..99 for display.
     */
    fun matchPercent(learned: Double): Int {
        val p = 100.0 / (1.0 + exp(-1.25 * learned))
        return (p + 0.5).toInt().coerceIn(1, 99)
    }

    /** Before any rating only the baseline sliders speak, so the % stays near an even 50 (35..65). */
    fun coldStartPercent(alignmentDelta: Int): Int = (50.0 + 1.5 * alignmentDelta + 0.5).toInt().coerceIn(35, 65)

    /** Reader rating and rating count (or edition count) as a small, bounded tie-breaker (±[POPULARITY_CAP]). */
    fun popularityNudge(rating: Double, ratingCount: Int, editions: Int): Double {
        val raw = if (rating > 0.0) {
            (rating - 3.8) * 2.0 + ln(1.0 + ratingCount.coerceAtLeast(0).toDouble()) * 0.25 - 1.0
        } else {
            ln(1.0 + editions.coerceAtLeast(0).toDouble()) * 0.3 - 0.6
        }
        return raw.coerceIn(-POPULARITY_CAP, POPULARITY_CAP)
    }

    /** Ranking score for a discovery book: taste dominates (20 per learned unit), popularity only breaks ties. */
    fun supplyRankScore(learned: Double, inTopGenre: Boolean, popularity: Double): Double =
        60.0 + 20.0 * learned + (if (inTopGenre) 2.0 else 0.0) + popularity.coerceIn(-POPULARITY_CAP, POPULARITY_CAP)

    /** Number of left swipes on a book (legacy dismissed books without a counter count as one). */
    fun effectiveSkips(b: BookVolume): Int = when {
        b.skipCount > 0 -> b.skipCount
        b.isDismissed -> 1
        else -> 0
    }

    /**
     * Negative content weight of [n] left swipes at [depth]: a quick swipe on the cover barely counts, a swipe
     * after reading the details counts most; repeats grow slowly and stay below a hated read.
     */
    fun skipWeightFor(n: Int, depth: Int): Double {
        val base = when (depth) {
            SKIP_GLANCE -> 0.15
            SKIP_LOOKED -> 0.45
            SKIP_CONSIDERED -> 0.9
            else -> 0.5
        }
        return min(1.3, base * (1.0 + 0.6 * ln(n.coerceAtLeast(1).toDouble())))
    }

    private fun signalOf(b: BookVolume, favouritesInGenre: Int, now: Long): Sig? {
        if (isFavourite(b)) {
            val bonus = FAVOURITE_BONUS / sqrt(favouritesInGenre.coerceAtLeast(1).toDouble())
            return Sig(SigKind.LOVE, 3.0 + bonus, 3.0, 1.0, true)
        }
        val fade = fadeOf(ratingStampOf(b), now)
        return when (b.vibe) {
            ShelfVibe.LOVED -> Sig(SigKind.LOVE, 3.0, 3.0, fade, false)
            ShelfVibe.GOOD -> Sig(SigKind.GOOD, 1.6, 1.6, fade, false)
            ShelfVibe.WANT_TO_READ -> Sig(SigKind.SAVE, 1.0, 0.6, fade, false)
            // Too Slow is mainly a pace verdict: soft on content, hard on pace.
            ShelfVibe.TOO_SLOW -> Sig(SigKind.TOO_SLOW, -1.0, -3.5, fade, false)
            ShelfVibe.DNF -> {
                val pct = b.dnfPercent ?: 35
                val early = pct <= 35
                val content = if (early) -3.0 else -2.2
                val pace = if (b.pacingCategory() == PacingFilter.SLOW_BURN) -2.0 else -0.8
                Sig(SigKind.DNF, content, pace, fade, false)
            }
            ShelfVibe.UNRATED -> {
                val n = effectiveSkips(b)
                // A skip says "not this book", never "not this pace".
                if (n > 0) Sig(SigKind.SKIP, -skipWeightFor(n, b.skipDepth), 0.0, fadeOf(b.dismissedAt, now), false) else null
            }
        }
    }

    private fun paceRank(p: PacingFilter): Int = when (p) {
        PacingFilter.SLOW_BURN -> 0
        PacingFilter.FAST -> 1
        PacingFilter.BREAKNECK -> 2
        PacingFilter.ALL -> 1
    }

    // ---- keys ---------------------------------------------------------------------------------

    private val ignoredAuthorKeys = setOf("", "variousauthors", "unknownauthor", "unknown", "anonymous", "various")

    fun authorKey(author: String): String {
        val key = author.lowercase().filter { it.isLetter() }
        return if (key in ignoredAuthorKeys) "" else key
    }

    fun seriesKey(b: BookVolume): String {
        if (!b.isPartOfNamedSeries()) return ""
        val key = b.seriesRootKey().trim()
        return if (key.length < 3) "" else key
    }

    fun lengthOf(b: BookVolume): LibraryLength = LibraryLength.of(b.pages)

    /** True when the five traits are the placeholder values every web book starts with (not real data). */
    fun hasDefaultTraits(b: BookVolume): Boolean {
        val o = b.opennessTrait
        val c = b.cognitionTrait
        val t = b.transportationTrait
        val s = b.socialEmpathyTrait
        val m = b.momentumTrait
        return (o == 70 && c == 70 && t == 75 && s == 70 && m == 80) ||
            (o == 75 && c == 75 && t == 75 && s == 75 && m == 80)
    }

    private fun traitsOf(b: BookVolume): DoubleArray = doubleArrayOf(
        b.opennessTrait.toDouble(),
        b.cognitionTrait.toDouble(),
        b.transportationTrait.toDouble(),
        b.socialEmpathyTrait.toDouble(),
        b.momentumTrait.toDouble()
    )

    // ---- keyword tokenizer --------------------------------------------------------------------

    private val STOP_WORDS: Set<String> = hashSetOf(
        "about", "above", "after", "again", "against", "along", "also", "among", "another", "anything", "around",
        "away", "back", "because", "become", "becomes", "been", "before", "being", "below", "between", "both",
        "came", "come", "comes", "could", "does", "doing", "done", "down", "during", "each", "even", "ever", "every",
        "everyone", "everything", "find", "finds", "first", "from", "further", "gets", "getting", "give", "gives",
        "goes", "going", "have", "having", "here", "hers", "herself", "himself", "into", "itself", "just", "know",
        "known", "last", "later", "less", "like", "made", "make", "makes", "many", "more", "most", "much", "must",
        "myself", "never", "next", "nothing", "once", "only", "other", "others", "ours", "ourselves", "over", "same",
        "should", "some", "someone", "something", "soon", "still", "such", "take", "takes", "tell", "tells", "than",
        "that", "their", "theirs", "them", "themselves", "then", "there", "these", "they", "thing", "things", "this",
        "those", "though", "through", "told", "under", "until", "upon", "very", "want", "well", "were", "what",
        "when", "where", "which", "while", "whom", "whose", "will", "with", "within", "without", "would", "year",
        "years", "your", "yours", "yourself", "yourselves", "time", "times", "life", "world", "people", "make",
        // book / catalogue boilerplate
        "book", "books", "novel", "novels", "story", "stories", "author", "authors", "bestseller", "bestselling",
        "bestsellers", "york", "edition", "read", "reader", "readers", "reading", "written", "writer", "writing",
        "page", "pages", "chapter", "chapters", "series", "volume", "work", "works", "title", "titles", "award",
        "awards", "winning", "winner", "prize", "acclaimed", "million", "copies", "national", "international",
        "published", "publication", "indexed", "open", "library", "premise", "spoiler", "free", "pick", "skip",
        "brilliant", "extraordinary", "remarkable", "powerful", "stunning", "gripping", "masterpiece", "classic",
        "nbsp", "quot", "including", "include", "includes", "different", "great", "best", "author's",
        // v3.1: catalogue words that also show up inside subject tags
        "fiction", "general", "literature", "juvenile", "english", "american", "british", "nonfiction", "subject",
        "subjects", "file", "filed", "catalogue", "google", "fact", "facts"
    )

    /** Subject tags that say nothing about taste (catalogue housekeeping). */
    private val GENERIC_SUBJECTS: Set<String> = hashSetOf(
        "fiction", "general", "fiction general", "general fiction", "literature", "novels", "novel", "english",
        "american", "british", "english fiction", "american fiction", "fiction in english", "english literature",
        "american literature", "large type books", "large print books", "large type", "protected daisy", "in library",
        "lending library", "internet archive wishlist", "open library staff picks", "accessible book", "books",
        "reading", "readers", "juvenile fiction", "juvenile literature", "literary", "nonfiction", "non fiction",
        "popular works", "textbooks", "history and criticism", "criticism and interpretation", "audiobooks",
        "ebooks", "bestsellers", "new york times bestseller", "new york times reviewed", "long now manual for civilization",
        "fiction fiction", "adult", "adults", "young adult", "language arts", "study guides"
    )

    private const val MAX_TOKENS_PER_BOOK = 120
    private const val MAX_SUBJECTS_PER_BOOK = 16
    private val tokenCache = HashMap<String, Set<String>>()
    private val subjectCache = HashMap<String, Set<String>>()

    private fun premiseOf(synopsis: String): String =
        synopsis.substringAfter("Premise (Spoiler-Free):", synopsis).substringBefore("Pacing & Vibe:")

    private fun normalizeToken(raw: String): String? {
        if (raw.length < 4) return null
        if (raw in STOP_WORDS) return null
        val stem = when {
            raw.length > 5 && raw.endsWith("ies") -> raw.dropLast(3) + "y"
            raw.length > 4 && raw.endsWith("s") && !raw.endsWith("ss") && !raw.endsWith("us") && !raw.endsWith("is") -> raw.dropLast(1)
            else -> raw
        }
        if (stem.length < 4 || stem in STOP_WORDS) return null
        return stem
    }

    /**
     * Adds the content words of [text] to [out] and, when [bigrams] is set, each pair of neighbouring content words
     * ("small town", "serial killer"). A stop-word, digit or punctuation mark between two words breaks the pair.
     */
    private fun addTextTokens(text: String, out: MutableSet<String>, bigrams: Boolean) {
        var prev: String? = null
        val sb = StringBuilder()
        val n = text.length
        var i = 0
        while (i <= n) {
            val ch = if (i < n) text[i] else ' '
            if (ch.isLetter()) {
                sb.append(ch.lowercaseChar())
            } else {
                if (sb.isNotEmpty()) {
                    val tok = normalizeToken(sb.toString())
                    if (tok != null) {
                        if (out.size < MAX_TOKENS_PER_BOOK) out.add(tok)
                        val p = prev
                        if (bigrams && p != null && out.size < MAX_TOKENS_PER_BOOK) out.add("$p $tok")
                    }
                    prev = tok
                    sb.setLength(0)
                }
                if (ch != ' ' && ch != '-') prev = null
            }
            i += 1
        }
    }

    /** Unique content keywords and phrases from title, spoiler-free premise and subject words (cached per book text). */
    fun tokensFor(b: BookVolume): Set<String> {
        val cacheKey = b.id + "#" + b.title.length + "#" + b.synopsis.length + "#" + b.subjects.size
        synchronized(tokenCache) {
            val hit = tokenCache[cacheKey]
            if (hit != null) return hit
        }
        val out = LinkedHashSet<String>()
        addTextTokens(b.title, out, bigrams = true)
        addTextTokens(premiseOf(b.synopsis), out, bigrams = true)
        for (s in subjectsFor(b)) addTextTokens(s, out, bigrams = false)
        val result: Set<String> = out
        synchronized(tokenCache) {
            if (tokenCache.size > 4000) tokenCache.clear()
            tokenCache[cacheKey] = result
        }
        return result
    }

    /** One subject part ("Quests (Expeditions)" → "quests"); null for housekeeping tags. */
    private fun cleanSubject(part: String): String? {
        val sb = StringBuilder()
        var depth = 0
        for (ch in part.lowercase()) {
            when {
                ch == '(' || ch == '[' -> {
                    depth += 1
                }
                ch == ')' || ch == ']' -> {
                    if (depth > 0) depth -= 1
                }
                depth > 0 -> {}
                ch.isLetter() -> {
                    sb.append(ch)
                }
                else -> {
                    sb.append(' ')
                }
            }
        }
        val s = sb.toString().split(' ').filter { it.isNotEmpty() }.joinToString(" ")
        if (s.length < 3 || s.length > 40) return null
        if (s in GENERIC_SUBJECTS) return null
        if (s.startsWith("translations") || s.startsWith("reading level") || s.startsWith("accessible")) return null
        return s
    }

    /**
     * Normalised subject phrases from raw catalogue tags: "Fiction, fantasy, epic" → "fantasy", "epic";
     * "Magic -- Fiction" → "magic"; machine tags ("nyt:…=…") and housekeeping tags are dropped.
     */
    fun normalizeSubjects(raw: List<String>): List<String> {
        val out = LinkedHashSet<String>()
        for (entry in raw) {
            if (entry.contains(':') || entry.contains('=')) continue
            for (part in entry.replace("--", "/").split(',', '/', ';')) {
                val p = cleanSubject(part) ?: continue
                if (out.size < MAX_SUBJECTS_PER_BOOK) out.add(p)
            }
        }
        return out.toList()
    }

    /** The book's normalised subject phrases (cached). */
    fun subjectsFor(b: BookVolume): Set<String> {
        if (b.subjects.isEmpty()) return emptySet()
        val cacheKey = b.id + "#" + b.subjects.size + "#" + b.subjects.hashCode()
        synchronized(subjectCache) {
            val hit = subjectCache[cacheKey]
            if (hit != null) return hit
        }
        val result: Set<String> = LinkedHashSet(normalizeSubjects(b.subjects))
        synchronized(subjectCache) {
            if (subjectCache.size > 4000) subjectCache.clear()
            subjectCache[cacheKey] = result
        }
        return result
    }

    private fun jaccard(a: Set<String>, b: Set<String>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val small = if (a.size <= b.size) a else b
        val large = if (a.size <= b.size) b else a
        var inter = 0
        for (t in small) if (t in large) inter += 1
        val union = a.size + b.size - inter
        return if (union <= 0) 0.0 else inter.toDouble() / union.toDouble()
    }

    // ---- profile ------------------------------------------------------------------------------

    fun buildProfile(
        books: List<BookVolume>,
        overrides: TasteOverrides = TasteOverrides(),
        now: Long = System.currentTimeMillis()
    ): TasteProfile {
        val genreAcc = HashMap<BookThemeStyle, Acc>()
        val paceAcc = HashMap<PacingFilter, Acc>()
        val lengthAcc = HashMap<LibraryLength, Acc>()
        val moodAcc = HashMap<MoodContextFilter, Acc>()
        val authorAcc = HashMap<String, Acc>()
        val seriesAcc = HashMap<String, Acc>()
        val tokenAcc = HashMap<String, Acc>()
        val subjectAcc = HashMap<String, Acc>()
        val authorDisplay = HashMap<String, String>()
        val seriesDisplay = HashMap<String, String>()

        // Document frequency so very common / one-off words never drive the profile.
        val df = HashMap<String, Int>()
        val sdf = HashMap<String, Int>()
        val popSum = DoubleArray(5)
        var popN = 0
        val favouritesByGenre = HashMap<BookThemeStyle, Int>()
        for (b in books) {
            for (t in tokensFor(b)) df[t] = (df[t] ?: 0) + 1
            for (s in subjectsFor(b)) sdf[s] = (sdf[s] ?: 0) + 1
            if (!hasDefaultTraits(b)) {
                val tr = traitsOf(b)
                for (d in 0 until 5) popSum[d] += tr[d]
                popN += 1
            }
            if (isFavourite(b)) favouritesByGenre[b.style] = (favouritesByGenre[b.style] ?: 0) + 1
        }
        val n = books.size
        val maxDf = maxOf(6, (n * 0.2).toInt())
        val population = DoubleArray(5) { d -> if (popN > 0) popSum[d] / popN.toDouble() else 70.0 }

        var liked = 0
        var saved = 0
        var skipped = 0
        var dnfs = 0
        var tooSlows = 0
        var favourites = 0
        var totalEvents = 0
        val likedSum = DoubleArray(5)
        var likedW = 0.0
        val dislikedSum = DoubleArray(5)
        var dislikedW = 0.0
        val hated = ArrayList<BookVolume>()
        var slowCeiling = -1
        val likedRefsW = ArrayList<Pair<BookVolume, Double>>()
        val recent = ArrayList<Pair<BookVolume, Long>>()
        val lovedSeriesRoots = HashSet<String>()
        val dislikedSeriesRoots = HashSet<String>()

        for (b in books) {
            totalEvents += (if (b.vibe != ShelfVibe.UNRATED) 1 else 0) + b.skipCount.coerceAtLeast(0) +
                (if (b.skipCount <= 0 && b.isDismissed && b.vibe == ShelfVibe.UNRATED) 1 else 0)
            val s = signalOf(b, favouritesByGenre[b.style] ?: 1, now) ?: continue
            when (s.kind) {
                SigKind.LOVE, SigKind.GOOD -> liked += 1
                SigKind.SAVE -> saved += 1
                SigKind.SKIP -> skipped += 1
                SigKind.DNF -> dnfs += 1
                SigKind.TOO_SLOW -> tooSlows += 1
            }
            if (s.favourite) favourites += 1
            val c = s.content * s.fade
            val p = s.pace * s.fade

            genreAcc.getOrPut(b.style) { Acc() }.feed(s.kind, c)

            val cat = b.pacingCategory()
            if (s.kind != SigKind.SKIP) {
                paceAcc.getOrPut(cat) { Acc() }.feed(s.kind, p)
                if (s.kind == SigKind.TOO_SLOW) {
                    // "Too slow" also rules out everything slower than this book.
                    for (q in listOf(PacingFilter.SLOW_BURN, PacingFilter.FAST)) {
                        if (paceRank(q) < paceRank(cat)) paceAcc.getOrPut(q) { Acc() }.feed(s.kind, p)
                    }
                }
            }
            val side = if (s.kind == SigKind.SKIP) 0.3 else 0.6
            lengthAcc.getOrPut(lengthOf(b)) { Acc() }.feed(s.kind, c * side)
            for (m in MoodContextFilter.entries) {
                if (m != MoodContextFilter.ALL && b.matchesMood(m)) moodAcc.getOrPut(m) { Acc() }.feed(s.kind, c * side)
            }
            val aKey = authorKey(b.author)
            if (aKey.isNotEmpty()) {
                authorAcc.getOrPut(aKey) { Acc() }.feed(s.kind, c)
                if (!authorDisplay.containsKey(aKey)) authorDisplay[aKey] = b.author.trim()
            }
            val sKey = seriesKey(b)
            if (sKey.isNotEmpty()) {
                seriesAcc.getOrPut(sKey) { Acc() }.feed(s.kind, c)
                if (!seriesDisplay.containsKey(sKey)) seriesDisplay[sKey] = displaySeries(sKey)
                if (s.kind == SigKind.LOVE || s.kind == SigKind.GOOD) lovedSeriesRoots.add(sKey)
                if (s.kind == SigKind.TOO_SLOW || s.kind == SigKind.DNF) dislikedSeriesRoots.add(sKey)
            }
            for (t in tokensFor(b)) {
                val f = df[t] ?: 0
                if (f in 2..maxDf) tokenAcc.getOrPut(t) { Acc() }.feed(s.kind, c)
            }
            for (sub in subjectsFor(b)) {
                if ((sdf[sub] ?: 0) >= 2) subjectAcc.getOrPut(sub) { Acc() }.feed(s.kind, c)
            }

            // Trait centroids: only real (non-placeholder) traits are data.
            if (!hasDefaultTraits(b)) {
                val tr = traitsOf(b)
                if (c > 0.0) {
                    for (d in 0 until 5) likedSum[d] += tr[d] * c
                    likedW += c
                } else if (c < 0.0) {
                    for (d in 0 until 5) dislikedSum[d] += tr[d] * -c
                    dislikedW += -c
                }
            }
            if (c > 0.0) likedRefsW.add(b to c)

            if (s.kind == SigKind.TOO_SLOW || s.kind == SigKind.DNF) {
                hated.add(b)
                val earlySlowDnf = s.kind == SigKind.DNF && (b.dnfPercent ?: 35) <= 35 && cat == PacingFilter.SLOW_BURN
                if ((s.kind == SigKind.TOO_SLOW || earlySlowDnf) && !hasDefaultTraits(b)) {
                    slowCeiling = maxOf(slowCeiling, b.momentumTrait)
                }
            }
            val stamp = maxOf(b.dismissedAt, if (b.vibe == ShelfVibe.WANT_TO_READ) b.savedAt else 0L)
            if (stamp > 0L) recent.add(b to stamp)
        }

        val hasSignals = liked + saved + skipped + dnfs + tooSlows > 0

        val genreAffinity = HashMap<BookThemeStyle, Double>()
        val genreEvidence = HashMap<BookThemeStyle, Int>()
        val genreLikes = HashMap<BookThemeStyle, Int>()
        for ((g, a) in genreAcc) {
            genreAffinity[g] = a.affinity(PRIOR_GENRE)
            genreEvidence[g] = a.likes + a.dislikes
            genreLikes[g] = a.likes
        }
        val paceAffinity = HashMap<PacingFilter, Double>()
        for ((pf, a) in paceAcc) paceAffinity[pf] = a.affinity(PRIOR_PACE)
        val lengthAffinity = HashMap<LibraryLength, Double>()
        for ((l, a) in lengthAcc) lengthAffinity[l] = a.affinity(PRIOR_LENGTH)
        val moodAffinity = HashMap<MoodContextFilter, Double>()
        for ((m, a) in moodAcc) moodAffinity[m] = a.affinity(PRIOR_MOOD)
        val authorAffinity = HashMap<String, Double>()
        for ((k, a) in authorAcc) authorAffinity[k] = a.affinity(PRIOR_AUTHOR)
        val seriesAffinity = HashMap<String, Double>()
        for ((k, a) in seriesAcc) seriesAffinity[k] = a.affinity(PRIOR_SERIES)

        var paceSum = 0.0
        for (pf in listOf(PacingFilter.SLOW_BURN, PacingFilter.FAST, PacingFilter.BREAKNECK)) paceSum += paceAffinity[pf] ?: 0.0
        val paceBaseline = paceSum / 3.0
        var lengthSum = 0.0
        for (l in LibraryLength.entries) lengthSum += lengthAffinity[l] ?: 0.0
        val lengthBaseline = lengthSum / LibraryLength.entries.size.toDouble()
        var moodSumAll = 0.0
        var moodCount = 0
        for (m in MoodContextFilter.entries) {
            if (m == MoodContextFilter.ALL) continue
            moodSumAll += moodAffinity[m] ?: 0.0
            moodCount += 1
        }
        val moodBaseline = if (moodCount > 0) moodSumAll / moodCount.toDouble() else 0.0

        // ---- subject weights (capped vocabulary) ----
        val subjectCandidates = ArrayList<Pair<String, Double>>()
        for ((sub, a) in subjectAcc) {
            val w = a.affinity(PRIOR_SUBJECT)
            if (abs(w) >= 0.05) subjectCandidates.add(sub to w)
        }
        val subjectAffinity = HashMap<String, Double>()
        subjectCandidates.sortedByDescending { abs(it.second) }.take(MAX_SUBJECT_VOCAB).forEach { subjectAffinity[it.first] = it.second }

        // ---- keyword weights (capped vocabulary, explicit theme unmutes respected) ----
        val unmutedThemes = overrides.unmutedThemes
        val tokenCandidates = ArrayList<Pair<String, Double>>()
        val turnOffThemes = ArrayList<TasteMute>()
        val unmutedByUser = ArrayList<TasteMute>()
        for ((t, a) in tokenAcc) {
            var w = a.affinity(PRIOR_TOKEN)
            val override = unmutedThemes[t]
            val themeEvidence = a.dislikes
            if (w < 0.0 && override != null && themeEvidence < override + 3) w = 0.0
            if (abs(w) >= 0.05) tokenCandidates.add(t to w)
            if (w <= -0.3 && a.dislikes >= 3 && a.likes == 0) {
                turnOffThemes.add(
                    TasteMute(TasteMuteKind.THEME, t, "“$t”", themeEvidence, "${a.dislikes} passes")
                )
            }
        }
        val tokenWeights = HashMap<String, Double>()
        tokenCandidates.sortedByDescending { abs(it.second) }.take(MAX_VOCAB).forEach { tokenWeights[it.first] = it.second }
        val topTurnOffThemes = turnOffThemes.sortedBy { tokenWeights[it.key] ?: 0.0 }.take(6)
        for ((t, ev) in unmutedThemes) {
            unmutedByUser.add(TasteMute(TasteMuteKind.THEME, t, "“$t”", ev, "Theme you set back to normal"))
        }

        // ---- contrastive trait centroids (real traits only) ----
        val likedCentroid: DoubleArray? = if (likedW > 0.0) DoubleArray(5) { likedSum[it] / likedW } else null
        val dislikedCentroid: DoubleArray? = if (dislikedW > 0.0) DoubleArray(5) { dislikedSum[it] / dislikedW } else null
        val likedConfidence = likedW / (likedW + 2.0)
        val dislikedConfidence = dislikedW / (dislikedW + 2.0)
        val axis = DoubleArray(5)
        if (dislikedCentroid != null) {
            for (d in 0 until 5) {
                axis[d] = if (likedCentroid != null) {
                    ((abs(likedCentroid[d] - dislikedCentroid[d]) - 4.0) / 12.0).coerceIn(0.0, 1.0)
                } else {
                    ((abs(dislikedCentroid[d] - population[d]) - 3.0) / 10.0).coerceIn(0.0, 1.0)
                }
            }
        }

        // ---- hard-avoid rules ----
        val mutes = ArrayList<TasteMute>()
        val mutedGenres = HashSet<BookThemeStyle>()
        for ((g, a) in genreAcc) {
            val aff = a.affinity(PRIOR_GENRE)
            val auto = (a.dislikes >= 3 && aff <= -0.2 && a.loves == 0) ||
                (a.hated >= 2 && (a.loves == 0 || a.hated >= 2 * a.loves))
            val evidence = a.skips + 2 * a.hated
            val override = overrides.unmutedGenres[g.name]
            val label = "${g.emoji} ${g.label}"
            if (override != null) unmutedByUser.add(TasteMute(TasteMuteKind.GENRE, g.name, label, override, "Genre you set back to normal"))
            if (auto && (override == null || evidence >= override + 3)) {
                mutedGenres.add(g)
                mutes.add(TasteMute(TasteMuteKind.GENRE, g.name, label, evidence, evidenceWhy(a)))
            }
        }
        val mutedAuthors = HashSet<String>()
        for ((k, a) in authorAcc) {
            // v2.8.1: one "not this" on a single book never quiets a whole author; it takes two different books.
            // v3.1: and quick swipes on covers alone are too weak to do it.
            val auto = a.dislikes >= 2 && a.likes == 0 && a.neg >= 0.8
            val evidence = a.skips + 2 * a.hated
            val override = overrides.unmutedAuthors[k]
            val label = authorDisplay[k] ?: k
            if (override != null) unmutedByUser.add(TasteMute(TasteMuteKind.AUTHOR, k, label, override, "Author you set back to normal"))
            if (auto && (override == null || evidence >= override + 2)) {
                mutedAuthors.add(k)
                mutes.add(TasteMute(TasteMuteKind.AUTHOR, k, label, evidence, evidenceWhy(a)))
            }
        }
        val mutedSeries = HashSet<String>()
        for ((k, a) in seriesAcc) {
            val auto = a.hated >= 1 && a.loves == 0
            val evidence = a.skips + 2 * a.hated
            val override = overrides.unmutedSeries[k]
            val label = seriesDisplay[k] ?: displaySeries(k)
            if (override != null) unmutedByUser.add(TasteMute(TasteMuteKind.SERIES, k, label, override, "Series you set back to normal"))
            if (auto && (override == null || evidence >= override + 2)) {
                mutedSeries.add(k)
                mutes.add(TasteMute(TasteMuteKind.SERIES, k, label, evidence, evidenceWhy(a)))
            }
        }
        // Overrides for items with no evidence left in the list (e.g. after a restore) still get a readable label.
        for ((k, ev) in overrides.unmutedAuthors) {
            if (!authorAcc.containsKey(k)) unmutedByUser.add(TasteMute(TasteMuteKind.AUTHOR, k, k, ev, "Author you set back to normal"))
        }
        for ((k, ev) in overrides.unmutedSeries) {
            if (!seriesAcc.containsKey(k)) unmutedByUser.add(TasteMute(TasteMuteKind.SERIES, k, displaySeries(k), ev, "Series you set back to normal"))
        }
        for ((k, ev) in overrides.unmutedGenres) {
            val g = BookThemeStyle.entries.firstOrNull { it.name == k } ?: continue
            if (!genreAcc.containsKey(g)) unmutedByUser.add(TasteMute(TasteMuteKind.GENRE, k, "${g.emoji} ${g.label}", ev, "Genre you set back to normal"))
        }

        // ---- human-readable leanings ----
        val leanings = ArrayList<String>()
        val avoidances = ArrayList<String>()
        genreAffinity.entries.filter { it.value >= 0.2 }.sortedByDescending { it.value }.take(2)
            .forEach { leanings.add("${it.key.emoji} ${it.key.label}") }
        paceAffinity.entries.filter { it.value >= 0.2 && it.key != PacingFilter.ALL }.sortedByDescending { it.value }.take(1)
            .forEach { leanings.add("${pacePhrase(it.key)} pacing") }
        lengthAffinity.entries.filter { it.value >= 0.2 }.sortedByDescending { it.value }.take(1)
            .forEach { leanings.add("${it.key.label} reads") }
        paceAffinity.entries.filter { it.value <= -0.2 && it.key != PacingFilter.ALL }.sortedBy { it.value }.take(1)
            .forEach { avoidances.add("${pacePhrase(it.key).lowercase()} pacing (ranked lower)") }
        lengthAffinity.entries.filter { it.value <= -0.25 }.sortedBy { it.value }.take(1)
            .forEach { avoidances.add("${it.key.label.lowercase()} reads (${it.key.detail}, ranked lower)") }

        val dislikedGenreVerb = HashMap<BookThemeStyle, String>()
        for ((g, a) in genreAcc) if (a.dislikes > 0) dislikedGenreVerb[g] = a.dislikeVerb()

        val slowVerb = paceAcc[PacingFilter.SLOW_BURN]?.dislikeVerb() ?: "skipped"

        val likedRefs = likedRefsW.sortedByDescending { it.second }.map { it.first }
        val lovedBooks = books.filter { isFavourite(it) } +
            books.filter { it.vibe == ShelfVibe.LOVED && !isFavourite(it) } +
            books.filter { it.vibe == ShelfVibe.GOOD && !isFavourite(it) }
        val recentHistory = recent.sortedBy { it.second }.takeLast(6).map { it.first }

        return TasteProfile(
            hasSignals = hasSignals,
            likedCount = liked,
            savedCount = saved,
            skippedCount = skipped,
            dnfCount = dnfs,
            tooSlowCount = tooSlows,
            totalEvents = totalEvents,
            genreAffinity = genreAffinity,
            genreEvidence = genreEvidence,
            genreLikes = genreLikes,
            paceAffinity = paceAffinity,
            lengthAffinity = lengthAffinity,
            moodAffinity = moodAffinity,
            authorAffinity = authorAffinity,
            seriesAffinity = seriesAffinity,
            tokenWeights = tokenWeights,
            likedCentroid = likedCentroid,
            likedConfidence = likedConfidence,
            dislikedCentroid = dislikedCentroid,
            dislikedConfidence = dislikedConfidence,
            dislikeAxisWeights = axis,
            mutedGenres = mutedGenres,
            mutedAuthors = mutedAuthors,
            mutedSeries = mutedSeries,
            mutes = mutes.sortedWith(compareBy<TasteMute> { it.kind.ordinal }.thenByDescending { it.evidence }),
            unmutedByUser = unmutedByUser
                .distinctBy { it.kind.name + "|" + it.key }
                .filter { u -> mutes.none { it.kind == u.kind && it.key == u.key } },
            turnOffThemes = topTurnOffThemes,
            leanings = leanings,
            avoidances = avoidances,
            hatedBooks = hated,
            slowCeiling = slowCeiling,
            slowRejectVerb = slowVerb,
            dislikedGenreVerb = dislikedGenreVerb,
            recentHistory = recentHistory,
            likedRefs = likedRefs,
            lovedSeriesRoots = lovedSeriesRoots,
            dislikedSeriesRoots = dislikedSeriesRoots,
            lovedBooks = lovedBooks,
            subjectAffinity = subjectAffinity,
            ratingCount = liked + saved + dnfs + tooSlows,
            favouriteCount = favourites,
            paceBaseline = paceBaseline,
            lengthBaseline = lengthBaseline,
            moodBaseline = moodBaseline
        )
    }

    private fun evidenceWhy(a: Acc): String {
        val parts = ArrayList<String>()
        if (a.dnf > 0) parts.add(if (a.dnf == 1) "1 DNF" else "${a.dnf} DNFs")
        if (a.tooSlow > 0) parts.add("${a.tooSlow} too slow")
        if (a.skips > 0) parts.add(if (a.skips == 1) "1 skip" else "${a.skips} skips")
        return parts.joinToString(", ")
    }

    private fun displaySeries(key: String): String =
        key.split(' ').filter { it.isNotBlank() }.joinToString(" ") { w -> w.replaceFirstChar { it.uppercaseChar() } }

    fun pacePhrase(p: PacingFilter): String = when (p) {
        PacingFilter.SLOW_BURN -> "Slow-burn"
        PacingFilter.FAST -> "Fast-paced"
        PacingFilter.BREAKNECK -> "Breakneck"
        PacingFilter.ALL -> "Any"
    }

    fun countPhrase(likes: Int, saves: Int, skips: Int, dnfs: Int, tooSlow: Int): String {
        val parts = ArrayList<String>()
        if (likes > 0) parts.add(if (likes == 1) "1 like" else "$likes likes")
        if (saves > 0) parts.add(if (saves == 1) "1 save" else "$saves saves")
        if (skips > 0) parts.add(if (skips == 1) "1 skip" else "$skips skips")
        if (dnfs > 0) parts.add(if (dnfs == 1) "1 DNF" else "$dnfs DNFs")
        if (tooSlow > 0) parts.add("$tooSlow too-slow")
        return when (parts.size) {
            0 -> ""
            1 -> parts[0]
            else -> parts.dropLast(1).joinToString(", ") + " and " + parts.last()
        }
    }

    // ---- avoid rules ----------------------------------------------------------------------------

    /** Genres count as an explicit choice only when the reader narrowed the filter to a few (≤ 3). */
    fun explicitGenres(selected: Set<BookThemeStyle>): Set<BookThemeStyle> =
        if (selected.isNotEmpty() && selected.size <= 3) selected else emptySet()

    /** Returns the hated (DNF / Too Slow) book this one is a near-duplicate of, if any. */
    fun nearDuplicateOf(book: BookVolume, profile: TasteProfile): BookVolume? {
        if (profile.hatedBooks.isEmpty()) return null
        var tokens: Set<String>? = null
        for (h in profile.hatedBooks) {
            if (h.id == book.id || h.style != book.style) continue
            val bothKnownTraits = !hasDefaultTraits(book) && !hasDefaultTraits(h)
            if (bothKnownTraits && book.pacingCategory() == h.pacingCategory()) {
                val dist = abs(book.opennessTrait - h.opennessTrait) + abs(book.cognitionTrait - h.cognitionTrait) +
                    abs(book.transportationTrait - h.transportationTrait) + abs(book.socialEmpathyTrait - h.socialEmpathyTrait) +
                    abs(book.momentumTrait - h.momentumTrait)
                if (dist <= 10) return h
            }
            val bt = tokens ?: tokensFor(book).also { tokens = it }
            if (jaccard(bt, tokensFor(h)) >= 0.25) return h
        }
        return null
    }

    /**
     * Hard avoid: only a near-copy of a hated read (unless the genre was chosen explicitly).
     * v2.8.1: a book is never dropped just for its genre, author or series; see [softMute].
     */
    fun isHardAvoided(book: BookVolume, profile: TasteProfile, genreExplicit: Boolean): Boolean {
        if (!profile.hasSignals) return false
        if (!genreExplicit && nearDuplicateOf(book, profile) != null) return true
        return false
    }

    // ---- v2.8.1 smart soft mute -----------------------------------------------------------------

    /** Ranking multiplier for a "show less often" source. */
    const val SOFT_MUTE_FACTOR = 0.25
    /** Multiplier when the book resembles something the reader loved: most of the penalty is lifted. */
    const val BREAK_THROUGH_FACTOR = 0.9
    /** At most one card in this many comes from a "show less often" source. */
    const val SOFT_MUTE_EVERY = 12

    /** How a "show less often" genre / author / series applies to one book. */
    class SoftMute(
        /** The book comes from at least one "show less often" genre, author or series. */
        val muted: Boolean,
        /** It resembles a book the reader loved ([lovedRef]). */
        val breakThrough: Boolean,
        /** It is one of the source's strongest books (well rated by many readers). */
        val standout: Boolean,
        /** Readable source, e.g. the author's name or the genre label. */
        val source: String,
        val lovedRef: BookVolume?,
        val rating: Double?
    ) {
        /** Muted books only qualify as standouts or break-throughs. */
        val allowed: Boolean get() = !muted || breakThrough || standout
        /** Counted against the one-in-[TasteEngine.SOFT_MUTE_EVERY] cap (break-throughs are not). */
        val capped: Boolean get() = muted && !breakThrough
        val factor: Double get() = when {
            !muted -> 1.0
            breakThrough -> TasteEngine.BREAK_THROUGH_FACTOR
            else -> TasteEngine.SOFT_MUTE_FACTOR
        }
    }

    private val NOT_MUTED = SoftMute(false, false, false, "", null, null)

    fun softMute(book: BookVolume, profile: TasteProfile, genreExplicit: Boolean = false): SoftMute {
        if (!profile.hasSignals) return NOT_MUTED
        val genreMuted = !genreExplicit && book.style in profile.mutedGenres
        val aKey = authorKey(book.author)
        val authorMuted = aKey.isNotEmpty() && aKey in profile.mutedAuthors
        val sKey = seriesKey(book)
        val seriesMuted = sKey.isNotEmpty() && sKey in profile.mutedSeries
        if (!genreMuted && !authorMuted && !seriesMuted) return NOT_MUTED
        val source = when {
            authorMuted -> book.author.trim()
            seriesMuted -> displaySeries(sKey)
            else -> book.style.label
        }
        val loved = lovedLookalike(book, profile)
        val rating = ratingOf(book)
        return SoftMute(
            muted = true,
            breakThrough = loved != null,
            standout = isStandout(rating, ratingCountOf(book)),
            source = source,
            lovedRef = loved,
            rating = rating
        )
    }

    /** Applies [SoftMute.factor] to a ranking score (negative scores are pushed further down, never up). */
    fun softMuteScore(raw: Double, m: SoftMute): Double {
        val f = m.factor
        if (f >= 1.0) return raw
        return if (raw > 0.0) raw * f else raw - 50.0 * (1.0 - f)
    }

    /** The loved (or "worth it") book this one closely resembles, if any. */
    fun lovedLookalike(book: BookVolume, profile: TasteProfile): BookVolume? {
        if (profile.lovedBooks.isEmpty()) return null
        val aKey = authorKey(book.author)
        val sKey = seriesKey(book)
        val bookTokens = tokensFor(book)
        val bookKnownTraits = !hasDefaultTraits(book)
        for (ref in profile.lovedBooks) {
            if (ref.id == book.id) continue
            if (aKey.isNotEmpty() && authorKey(ref.author) == aKey) return ref
            if (sKey.isNotEmpty() && seriesKey(ref) == sKey) return ref
            val refTokens = tokensFor(ref)
            if (bookTokens.isNotEmpty() && refTokens.isNotEmpty()) {
                var shared = 0
                var sharedLiked = 0
                for (t in bookTokens) {
                    if (t in refTokens) {
                        shared += 1
                        if ((profile.tokenWeights[t] ?: 0.0) > 0.0) sharedLiked += 1
                    }
                }
                if (jaccard(bookTokens, refTokens) >= 0.1 || (shared >= 3 && sharedLiked >= 2)) return ref
            }
            if (bookKnownTraits && !hasDefaultTraits(ref) && ref.style == book.style &&
                ref.pacingCategory() == book.pacingCategory()
            ) {
                val dist = abs(book.opennessTrait - ref.opennessTrait) + abs(book.cognitionTrait - ref.cognitionTrait) +
                    abs(book.transportationTrait - ref.transportationTrait) + abs(book.socialEmpathyTrait - ref.socialEmpathyTrait) +
                    abs(book.momentumTrait - ref.momentumTrait)
                if (dist <= 12) return ref
            }
        }
        return null
    }

    private val STAR_RATING = Regex("""(\d(?:[.,]\d+)?)\s*★""")
    private val RATED_OUT_OF_FIVE = Regex("""Rated (\d(?:[.,]\d+)?)/5""")
    private val RATING_COUNT = Regex("""\((\d+) ratings\)""")

    /** Average reader rating out of 5 from the book's rating summary or review notes; null when unknown. */
    fun ratingOf(book: BookVolume): Double? {
        val fromSummary = STAR_RATING.find(book.ratingSummary)?.groupValues?.getOrNull(1)
        val raw = fromSummary ?: book.reviewHighlights.firstNotNullOfOrNull { RATED_OUT_OF_FIVE.find(it)?.groupValues?.getOrNull(1) }
        val v = raw?.replace(',', '.')?.toDoubleOrNull() ?: return null
        return if (v > 0.0 && v <= 5.0) v else null
    }

    /** Number of reader ratings behind [ratingOf]; 0 when unknown (e.g. the built-in catalogue). */
    fun ratingCountOf(book: BookVolume): Int =
        RATING_COUNT.find(book.ratingSummary)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0

    /** "Strongest, best-reviewed": a high average backed by enough readers (stricter when the count is unknown). */
    fun isStandout(rating: Double?, count: Int): Boolean {
        if (rating == null) return false
        return when {
            count >= 1000 -> rating >= 4.0
            count >= 100 -> rating >= 4.2
            count > 0 -> rating >= 4.4
            else -> rating >= 4.5
        }
    }

    /**
     * Keeps the order of [ordered] but moves [isCapped] items so that at most one in [every] positions holds one
     * (the 12th, 24th, ... card); any left over once the other items run out follow at the end.
     */
    fun <T> spreadCapped(ordered: List<T>, every: Int = SOFT_MUTE_EVERY, isCapped: (T) -> Boolean): List<T> {
        if (every <= 1) return ordered
        val normal = ArrayList<T>()
        val capped = ArrayList<T>()
        for (x in ordered) if (isCapped(x)) capped.add(x) else normal.add(x)
        if (capped.isEmpty()) return ordered
        val out = ArrayList<T>(ordered.size)
        var ci = 0
        var ni = 0
        while (ni < normal.size) {
            if (ci < capped.size && (out.size + 1) % every == 0) {
                out.add(capped[ci])
                ci += 1
            } else {
                out.add(normal[ni])
                ni += 1
            }
        }
        while (ci < capped.size) {
            out.add(capped[ci])
            ci += 1
        }
        return out
    }

    /** Card reason for a muted-source book, or null when it isn't one. */
    fun softMuteReason(book: BookVolume, m: SoftMute, percent: Int): String? {
        if (!m.muted) return null
        val ref = m.lovedRef
        if (ref != null) {
            // lovedBooks also holds "worth it" ratings: name the reader's own verdict, never a stronger one.
            val verb = if (isFavourite(ref) || ref.vibe == ShelfVibe.LOVED) "loved" else likeVerb(ref)
            return "$percent% Match — Close to ${ref.title}, which you $verb, so it breaks through " +
                "even though you see less of ${m.source}."
        }
        val r = m.rating
        val ratingText = if (r != null) " (rated ${String.format(java.util.Locale.US, "%.1f", r)}★ by readers)" else ""
        return "$percent% Match — A standout from ${m.source}$ratingText. You see ${m.source} less often, so only the strongest books get through."
    }

    // ---- scoring --------------------------------------------------------------------------------

    class TasteScore(
        val learned: Double,
        val genre: Double,
        val pace: Double,
        val author: Double,
        val keyword: Double,
        val trait: Double,
        val nearDuplicate: BookVolume?,
        val paceMismatch: Boolean,
        val positiveTokens: List<String>,
        /** v3.1: subject-tag affinity (−1..1) and the book's best-liked subject phrases. */
        val subject: Double = 0.0,
        val positiveSubjects: List<String> = emptyList()
    )

    private val NO_SCORE = TasteScore(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, null, false, emptyList())

    /** Closeness to the liked / away from the disliked trait centroids; 0 for books with placeholder traits. */
    fun traitScore(book: BookVolume, profile: TasteProfile): Double {
        if (hasDefaultTraits(book)) return 0.0
        val c = traitsOf(book)
        var s = 0.0
        val liked = profile.likedCentroid
        if (liked != null) {
            var diff = 0.0
            for (d in 0 until 5) diff += abs(c[d] - liked[d])
            val likeSim = (1.0 - (diff / 5.0) / 20.0).coerceIn(-1.0, 1.0)
            s += profile.likedConfidence * likeSim
        }
        val disliked = profile.dislikedCentroid
        if (disliked != null) {
            var wsum = 0.0
            var close = 0.0
            for (d in 0 until 5) {
                val w = profile.dislikeAxisWeights[d]
                if (w <= 0.0) continue
                wsum += w
                close += w * (1.0 - min(abs(c[d] - disliked[d]), 20.0) / 20.0)
            }
            if (wsum > 0.0) s -= profile.dislikedConfidence * (close / wsum)
        }
        return s
    }

    fun keywordScore(book: BookVolume, profile: TasteProfile): Double {
        if (profile.tokenWeights.isEmpty()) return 0.0
        var sum = 0.0
        var matched = 0
        for (t in tokensFor(book)) {
            val w = profile.tokenWeights[t] ?: continue
            sum += w
            matched += 1
        }
        if (matched == 0) return 0.0
        // The mean weight (with a little shrinkage): many weak matches never add up to a certain one.
        return (sum / (matched + 2.0)).coerceIn(-1.0, 1.0)
    }

    fun subjectScore(book: BookVolume, profile: TasteProfile): Double {
        if (profile.subjectAffinity.isEmpty()) return 0.0
        var sum = 0.0
        var matched = 0
        for (s in subjectsFor(book)) {
            val w = profile.subjectAffinity[s] ?: continue
            sum += w
            matched += 1
        }
        if (matched == 0) return 0.0
        return (sum / (matched + 1.0)).coerceIn(-1.0, 1.0)
    }

    /**
     * The learned taste score of one book (about −3..+3; 0 = no opinion). Pure: no Context, no clock.
     * Popularity is NOT part of it (see [supplyRankScore]); [matchPercent] turns it into the shown %.
     */
    fun score(
        book: BookVolume,
        profile: TasteProfile,
        genreExplicit: Boolean = false,
        paceExplicit: Boolean = false
    ): TasteScore {
        if (!profile.hasSignals) return NO_SCORE
        val genre = if (genreExplicit && book.style in profile.mutedGenres) 0.0 else (profile.genreAffinity[book.style] ?: 0.0)
        val cat = book.pacingCategory()
        val pace = if (paceExplicit) 0.0 else (profile.paceAffinity[cat] ?: 0.0) - profile.paceBaseline
        val length = (profile.lengthAffinity[lengthOf(book)] ?: 0.0) - profile.lengthBaseline
        var moodSum = 0.0
        var moodN = 0
        for (m in MoodContextFilter.entries) {
            if (m == MoodContextFilter.ALL || !book.matchesMood(m)) continue
            val a = profile.moodAffinity[m] ?: continue
            moodSum += a
            moodN += 1
        }
        val mood = if (moodN > 0) moodSum / moodN.toDouble() - profile.moodBaseline else 0.0
        val aKey = authorKey(book.author)
        val author = if (aKey.isNotEmpty()) (profile.authorAffinity[aKey] ?: 0.0) else 0.0
        val sKey = seriesKey(book)
        val series = if (sKey.isNotEmpty()) (profile.seriesAffinity[sKey] ?: 0.0) else 0.0
        val keyword = keywordScore(book, profile)
        val subject = subjectScore(book, profile)
        val trait = traitScore(book, profile)

        val ownSkips = effectiveSkips(book)
        val selfSkipPenalty = if (ownSkips > 0) min(0.6, 0.5 * skipWeightFor(ownSkips, book.skipDepth)) else 0.0
        val paceMismatch = !paceExplicit && !hasDefaultTraits(book) && profile.slowCeiling >= 0 &&
            book.momentumTrait <= profile.slowCeiling && cat != PacingFilter.BREAKNECK
        val nearDup = nearDuplicateOf(book, profile)

        val learned = 0.8 * genre + 0.6 * pace + 0.25 * length + 0.25 * mood + 0.8 * author + 0.5 * series +
            0.6 * keyword + 0.8 * subject + 0.7 * trait -
            selfSkipPenalty -
            (if (paceMismatch) 0.35 else 0.0) -
            (if (nearDup != null) 1.2 else 0.0)

        val positives = if (keyword > 0.0) {
            tokensFor(book).filter { (profile.tokenWeights[it] ?: 0.0) >= 0.2 }
                .sortedByDescending { profile.tokenWeights[it] ?: 0.0 }
                .take(3)
        } else {
            emptyList()
        }
        val positiveSubjects = if (subject > 0.0) {
            subjectsFor(book).filter { (profile.subjectAffinity[it] ?: 0.0) >= 0.2 }
                .sortedByDescending { profile.subjectAffinity[it] ?: 0.0 }
                .take(2)
        } else {
            emptyList()
        }
        return TasteScore(learned, genre, pace, author, keyword, trait, nearDup, paceMismatch, positives, subject, positiveSubjects)
    }

    // ---- reasons ------------------------------------------------------------------------------

    private fun likeVerb(b: BookVolume): String = when (b.vibe) {
        ShelfVibe.LOVED -> "loved"
        ShelfVibe.GOOD -> "rated worth it"
        else -> "saved"
    }

    fun reasonFor(
        book: BookVolume,
        s: TasteScore,
        profile: TasteProfile,
        dna: ReadingDnaSnapshot,
        percent: Int,
        genreExplicit: Boolean
    ): String {
        val prefix = "$percent% Match — "
        if (genreExplicit && book.style in profile.mutedGenres) {
            return prefix + "Shown because you picked ${book.style.label} yourself (it is set to show less often); ranked by the rest of your taste."
        }
        val dup = s.nearDuplicate
        if (dup != null) {
            return prefix + "Similar to ${dup.title}, which didn't work for you — shown only because you chose this filter."
        }
        val cat = book.pacingCategory()
        val aKey = authorKey(book.author)
        var lead: String? = null
        if (s.author * 0.8 >= 0.15 && aKey.isNotEmpty()) {
            val ref = profile.likedRefs.firstOrNull { authorKey(it.author) == aKey && it.id != book.id }
            if (ref != null) lead = "By ${book.author}, whose ${ref.title} you ${likeVerb(ref)}"
        }
        if (lead == null && s.pace * 0.7 >= 0.12 && cat != PacingFilter.ALL) {
            val ref = profile.likedRefs.firstOrNull { it.pacingCategory() == cat && it.id != book.id }
            if (ref != null) lead = "${pacePhrase(cat)} like ${ref.title}"
        }
        if (lead == null && s.subject * 0.8 >= 0.12 && s.positiveSubjects.isNotEmpty()) {
            val subs = s.positiveSubjects
            val ref = profile.likedRefs.firstOrNull { r -> r.id != book.id && subs.any { it in subjectsFor(r) } }
            val shared = if (ref != null) subs.filter { it in subjectsFor(ref) } else subs
            val quoted = shared.take(2).joinToString(" & ") { "“$it”" }
            lead = if (ref != null) "Filed under $quoted, like ${ref.title}" else "Filed under $quoted, subjects from books you've liked"
        }
        if (lead == null && s.keyword * 0.6 >= 0.08 && s.positiveTokens.isNotEmpty()) {
            val toks = s.positiveTokens
            val ref = profile.likedRefs.firstOrNull { r -> r.id != book.id && toks.any { it in tokensFor(r) } }
            val shared = if (ref != null) toks.filter { it in tokensFor(ref) } else toks
            val quoted = shared.take(2).joinToString(" & ") { "“$it”" }
            lead = if (ref != null) "Shares $quoted with ${ref.title}" else "Built around $quoted, themes from books you've liked"
        }
        if (lead == null && s.genre * 0.9 >= 0.12) {
            val n = profile.genreLikes[book.style] ?: 0
            if (n > 0) lead = "More ${book.style.label} — you've liked or saved $n so far"
        }
        if (lead == null && profile.likedCentroid != null && s.trait > 0.15) {
            lead = "Close to your Reading DNA (momentum ${dna.pacingMomentum}%)"
        }

        val contrast: String? = run {
            val slowAff = profile.paceAffinity[PacingFilter.SLOW_BURN] ?: 0.0
            if (slowAff <= -0.15 && cat != PacingFilter.SLOW_BURN) {
                return@run "unlike the slow burns you ${profile.slowRejectVerb}"
            }
            val worst = profile.genreAffinity.entries.filter { it.value <= -0.25 && it.key != book.style }.minByOrNull { it.value }
            if (worst != null) {
                val verb = profile.dislikedGenreVerb[worst.key] ?: "skipped"
                return@run "unlike the ${worst.key.label} picks you $verb"
            }
            null
        }

        val body = when {
            lead != null && contrast != null -> "$lead — and $contrast."
            lead != null -> "$lead."
            contrast != null -> "Tuned to your DNA (momentum ${dna.pacingMomentum}%) — $contrast."
            profile.likedRefs.isNotEmpty() ->
                "Tuned to your DNA (momentum ${dna.pacingMomentum}%) and picks like ${profile.likedRefs.take(2).joinToString(" & ") { it.title }}."
            book.whyMatch.isNotBlank() -> book.whyMatch
            else -> "A ${pacePhrase(cat).lowercase()} ${book.style.label} pick."
        }
        return prefix + body
    }

    fun wildcardReason(book: BookVolume, profile: TasteProfile, percent: Int): String {
        val evidence = profile.genreEvidence[book.style] ?: 0
        val pace = pacePhrase(book.pacingCategory()).lowercase()
        val len = lengthOf(book).label.lowercase()
        val body = if (evidence == 0) {
            "Wildcard: you haven't tried any ${book.style.label} here yet — a $pace, $len pick (${book.pages} pages) to test the waters."
        } else {
            "Wildcard: ${book.style.label} is still under-explored in your DNA ($evidence signal${if (evidence == 1) "" else "s"}) — a $pace, $len pick worth a look."
        }
        return "$percent% Match — $body"
    }

    // ---- web discovery ------------------------------------------------------------------------

    /**
     * Chooses the next discovery genre by learned affinity, keeping some exploration. v2.8.1: "show less often"
     * genres stay in the draw with a small weight (never in the exploration turn), so they are searched rarely.
     */
    fun pickDiscoveryStyle(profile: TasteProfile, selectedStyles: Set<BookThemeStyle>, cycle: Int): BookThemeStyle {
        val pool: List<BookThemeStyle> = selectedStyles.toList().ifEmpty { BookThemeStyle.entries.toList() }
        if (!profile.hasSignals) return pool[cycle.coerceAtLeast(0) % pool.size]
        val explicit = explicitGenres(selectedStyles)
        val allowed = pool
        if (allowed.size == 1) return allowed[0]
        if (cycle % 4 == 3) {
            val explore = allowed.filter { it !in profile.mutedGenres || it in explicit }.ifEmpty { allowed }
            val minEvidence = explore.minOf { profile.genreEvidence[it] ?: 0 }
            val least = explore.filter { (profile.genreEvidence[it] ?: 0) == minEvidence }
            return least[(cycle / 4).coerceAtLeast(0) % least.size]
        }
        val weights = allowed.map {
            val w = exp(1.6 * (profile.genreAffinity[it] ?: 0.0))
            if (it in profile.mutedGenres && it !in explicit) w * 0.12 else w
        }
        val total = weights.sum()
        var roll = Random(cycle * 7919 + 17).nextDouble() * total
        for (i in allowed.indices) {
            roll -= weights[i]
            if (roll <= 0.0) return allowed[i]
        }
        return allowed.last()
    }

    /** Applies a learned pace preference to discovery queries when the reader hasn't chosen a pace. */
    fun discoveryPacing(profile: TasteProfile, requested: PacingFilter): PacingFilter {
        if (requested != PacingFilter.ALL || !profile.hasSignals) return requested
        val slow = profile.paceAffinity[PacingFilter.SLOW_BURN] ?: 0.0
        val fast = maxOf(profile.paceAffinity[PacingFilter.FAST] ?: 0.0, profile.paceAffinity[PacingFilter.BREAKNECK] ?: 0.0)
        return when {
            slow <= -0.2 && fast >= slow -> PacingFilter.FAST
            slow >= 0.25 && fast <= -0.2 -> PacingFilter.SLOW_BURN
            else -> PacingFilter.ALL
        }
    }

    /**
     * Freshly fetched books from "show less often" authors or series are kept only when they are standouts or
     * resemble a loved book (v2.8.1: never dropped for the author or series alone).
     */
    fun dropAvoided(fetched: List<BookVolume>, profile: TasteProfile): List<BookVolume> {
        if (profile.mutedAuthors.isEmpty() && profile.mutedSeries.isEmpty()) return fetched
        return fetched.filter { b ->
            val aKey = authorKey(b.author)
            val sKey = seriesKey(b)
            val quiet = (aKey.isNotEmpty() && aKey in profile.mutedAuthors) || (sKey.isNotEmpty() && sKey in profile.mutedSeries)
            !quiet || softMute(b, profile, genreExplicit = true).allowed
        }
    }
}
