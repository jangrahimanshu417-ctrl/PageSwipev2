package com.pageswipe.app

import android.content.Context
import androidx.compose.ui.graphics.Color
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

// ---------------------------------------------------------------------------
// v2.8.1 Reading Sky model: every book the reader has read is a star. Books
// gather into poetically named constellations by genre, joined in the order
// they were read. Positions are deterministic (seeded by book and cluster ids)
// so the sky never shuffles; a new book simply appears as a new star.
// ---------------------------------------------------------------------------

/**
 * One genre family in the sky: its persistent key, its poetic name, its star colour and (v2.8.2)
 * its plain genre name ("Thrillers"), which is what the reader sees first.
 */
data class SkyFamily(val key: String, val name: String, val color: Color, val plain: String = "Other reads")

class SkyStar(
    val book: BookVolume,
    val cluster: Int,
    /** World position, 0..1 on both axes. */
    val x: Float,
    val y: Float,
    /** 0.35..1.1: star size, from the reader's verdict. */
    val size: Float,
    val color: Color,
    /** Twinkle phase (radians) and whole cycles per sky loop (keeps the loop seamless). */
    val phase: Float,
    val cycles: Int,
    val readAt: Long,
    val loved: Boolean
)

class SkyCluster(
    val family: SkyFamily,
    val stars: List<Int>,
    /** Pairs of star indices joined by a constellation line (a, b, a, b, ...). */
    val links: IntArray,
    val labelX: Float,
    val labelY: Float,
    /** Upper-case poetic name (engraved small caps). */
    val engraved: String,
    /** v2.8.2: the plain, dumb-proof name first: "Thrillers · 7 books". */
    val plainLabel: String = family.plain,
    /** True when the label sits above the cluster (else below it). */
    val labelAbove: Boolean = true
)

class ReadingSky(val stars: List<SkyStar>, val clusters: List<SkyCluster>) {
    val isEmpty: Boolean get() = stars.isEmpty()
    val headline: String
        get() {
            val s = stars.size
            val c = clusters.size
            return "$s ${if (s == 1) "star" else "stars"} • $c ${if (c == 1) "constellation" else "constellations"}"
        }
}

object ReadingSkyEngine {
    private val EMBER = Color(0xFFFFB877)
    private val CANDLE = Color(0xFFFFE6BE)
    private val ROSE = Color(0xFFFFC7B2)
    private val WHEAT = Color(0xFFF4D9A0)
    private val PALE_GOLD = Color(0xFFF6E3A8)
    private val ICE = Color(0xFFD2E2FF)
    private val SAGE = Color(0xFFE4EEC8)
    private val LAVENDER = Color(0xFFE6D8FF)
    private val PEARL = Color(0xFFF3E9E2)
    private val COPPER = Color(0xFFF7C6A0)
    private val SILVER_ROSE = Color(0xFFF0D2CB)

    private fun has(text: String, words: List<String>): Boolean = words.any { text.contains(it) }

    private val POETRY = listOf("poem", "poetry", "verse", "sonnet", "haiku", "ghazal")
    private val MYSTERY = listOf("detective", "murder", "mystery", "whodunit", "sleuth", "locked room", "inspector", "investigat")
    private val ROMANCE = listOf("romance", "love", "lovers", "marriage", "courtship", "heart")
    private val CLASSIC = listOf("classic", "victorian", "nineteenth", "19th century")

    /** The constellation a book belongs to. Keys are stable; names are what the reader sees. */
    fun familyFor(book: BookVolume): SkyFamily {
        val text = (book.title + " " + book.synopsis + " " + book.pacing).lowercase()
        if (has(text, POETRY)) return SkyFamily("poetry", "The Ink Swan", PEARL, "Poetry")
        return when (book.style) {
            BookThemeStyle.FICTION_MAGIC -> SkyFamily("fantasy", "The Dragon's Ember", EMBER, "Fantasy")
            BookThemeStyle.THRILLERS_TWISTS ->
                if (has(text, MYSTERY)) SkyFamily("mystery", "The Locked Room", SILVER_ROSE, "Mysteries")
                else SkyFamily("thriller", "The Twisted Thread", COPPER, "Thrillers")
            BookThemeStyle.EMOTIONAL_HISTORICAL ->
                if (has(text, ROMANCE)) SkyFamily("romance", "The Lovers' Lantern", ROSE, "Romance")
                else SkyFamily("history", "The Long Road", WHEAT, "History")
            BookThemeStyle.LEADERSHIP_MIND -> SkyFamily("leadership", "The Steady Helm", PALE_GOLD, "Leadership")
            BookThemeStyle.SCIFI_BIG_IDEAS -> SkyFamily("scifi", "The Far Signal", ICE, "Science fiction")
            BookThemeStyle.FICTION ->
                if (has(text, CLASSIC) || SerialShelf.books.any { it.title.equals(book.title.trim(), ignoreCase = true) }) {
                    SkyFamily("classics", "The Old Lamp", CANDLE, "Classics")
                } else {
                    SkyFamily("fiction", "The Wanderer", CANDLE, "Fiction")
                }
            BookThemeStyle.SELF_HELP -> SkyFamily("selfhelp", "The Quiet Compass", SAGE, "Self-help")
            BookThemeStyle.PSYCHOLOGY -> SkyFamily("psychology", "The Mirror Pool", LAVENDER, "Psychology")
            BookThemeStyle.MENTALISM -> SkyFamily("mentalism", "The Conjurer's Hand", COPPER, "Mentalism")
            else -> SkyFamily("wanderer", "The Wanderer", CANDLE, "Other reads")
        }
    }

    /** "Thrillers · 7 books" / "Poetry · 1 book". */
    fun plainLabelFor(family: SkyFamily, count: Int): String =
        "${family.plain} · $count ${if (count == 1) "book" else "books"}"

    private fun hash01(s: String, salt: Int): Float {
        var h = s.hashCode() * 31 + salt * 0x9E3779B1.toInt()
        h = h xor (h ushr 16)
        h *= 0x45d9f3b
        h = h xor (h ushr 16)
        return (h and 0xFFFFFF) / 16777215f
    }

    private fun readMoment(b: BookVolume): Long = when {
        b.finishedAt > 0L -> b.finishedAt
        b.lastReadAt > 0L -> b.lastReadAt
        b.savedAt > 0L -> b.savedAt
        else -> 0L
    }

    private fun sizeFor(b: BookVolume): Float {
        val base = when (b.vibe) {
            ShelfVibe.LOVED -> 1f
            ShelfVibe.GOOD -> 0.74f
            ShelfVibe.TOO_SLOW -> 0.42f
            else -> 0.56f
        }
        return (base + (hash01(b.id, 3) - 0.5f) * 0.12f).coerceIn(0.35f, 1.1f)
    }

    fun build(books: List<BookVolume>): ReadingSky {
        val read = books.filter { YearInBooksEngine.isRead(it) }
        if (read.isEmpty()) return ReadingSky(emptyList(), emptyList())
        // Read order: when it was finished, else when it was last touched; the shelf order breaks ties.
        val order: List<BookVolume> = read.withIndex()
            .sortedWith(
                compareBy<IndexedValue<BookVolume>>(
                    { iv -> readMoment(iv.value).let { m -> if (m <= 0L) Long.MAX_VALUE else m } },
                    { iv -> -iv.index }
                )
            )
            .map { it.value }
        val groups = LinkedHashMap<String, MutableList<BookVolume>>()
        val families = HashMap<String, SkyFamily>()
        order.forEach { b ->
            val f = familyFor(b)
            families[f.key] = f
            groups.getOrPut(f.key) { ArrayList() }.add(b)
        }
        val keys = groups.keys.sortedByDescending { groups[it]?.size ?: 0 }
        val n = keys.size
        val cx = FloatArray(n)
        val cy = FloatArray(n)
        val rad = FloatArray(n)
        keys.forEachIndexed { i, k ->
            val count = groups[k]?.size ?: 1
            rad[i] = (0.075f + 0.03f * sqrt(count.toFloat())).coerceAtMost(if (n <= 2) 0.3f else 0.2f)
            if (n == 1) {
                cx[i] = 0.5f
                cy[i] = 0.52f
            } else {
                val r = 0.34f * sqrt((i + 0.5f) / n)
                val a = i * 2.3999632f + hash01(k, 1) * 0.6f
                cx[i] = 0.5f + r * cos(a)
                cy[i] = 0.53f + r * sin(a)
            }
        }
        // Keep clusters apart and inside the sky.
        repeat(60) {
            for (i in 0 until n) {
                for (j in i + 1 until n) {
                    val dx = cx[j] - cx[i]
                    val dy = cy[j] - cy[i]
                    val d = sqrt(dx * dx + dy * dy)
                    val min = rad[i] + rad[j] + 0.05f
                    if (d < min) {
                        val push = (min - d) / 2f
                        val ux = if (d > 0.0001f) dx / d else 0.7f
                        val uy = if (d > 0.0001f) dy / d else 0.7f
                        cx[i] -= ux * push
                        cy[i] -= uy * push
                        cx[j] += ux * push
                        cy[j] += uy * push
                    }
                }
            }
            for (i in 0 until n) {
                cx[i] = cx[i].coerceIn(rad[i] + 0.06f, 1f - rad[i] - 0.06f)
                cy[i] = cy[i].coerceIn(rad[i] + 0.1f, 1f - rad[i] - 0.07f)
            }
        }

        val stars = ArrayList<SkyStar>()
        val clusters = ArrayList<SkyCluster>()
        keys.forEachIndexed { ci, key ->
            val fam = families[key] ?: return@forEachIndexed
            val list = groups[key] ?: return@forEachIndexed
            val rng = Random(key.hashCode())
            var heading = rng.nextFloat() * 6.2831855f
            val r = rad[ci]
            var px = cx[ci] + (hash01(key, 5) - 0.5f) * r * 0.5f
            var py = cy[ci] + (hash01(key, 6) - 0.5f) * r * 0.5f
            val first = stars.size
            list.forEachIndexed { j, b ->
                if (j > 0) {
                    heading += (hash01(b.id, 7) - 0.5f) * 2.2f
                    val step = r * (0.34f + 0.3f * hash01(b.id, 8)) / (1f + list.size / 40f)
                    var nx = px + cos(heading) * step
                    var ny = py + sin(heading) * step
                    val ddx = nx - cx[ci]
                    val ddy = ny - cy[ci]
                    if (sqrt(ddx * ddx + ddy * ddy) > r) {
                        heading = atan2(cy[ci] - py, cx[ci] - px) + (hash01(b.id, 9) - 0.5f) * 1.2f
                        nx = px + cos(heading) * step
                        ny = py + sin(heading) * step
                    }
                    px = nx
                    py = ny
                }
                stars.add(
                    SkyStar(
                        book = b,
                        cluster = ci,
                        x = px,
                        y = py,
                        size = sizeFor(b),
                        color = fam.color,
                        phase = hash01(b.id, 11) * 6.2831855f,
                        cycles = 9 + (hash01(b.id, 12) * 9f).toInt(),
                        readAt = readMoment(b),
                        loved = b.vibe == ShelfVibe.LOVED
                    )
                )
            }
            val idx = (first until stars.size).toList()
            // Gentle spacing so no two stars of a cluster sit on top of each other.
            if (idx.size in 2..400) {
                val xs = FloatArray(idx.size) { stars[idx[it]].x }
                val ys = FloatArray(idx.size) { stars[idx[it]].y }
                repeat(14) {
                    for (a in xs.indices) {
                        for (bb in a + 1 until xs.size) {
                            val dx = xs[bb] - xs[a]
                            val dy = ys[bb] - ys[a]
                            val d = sqrt(dx * dx + dy * dy)
                            val min = 0.022f
                            if (d < min) {
                                val push = (min - d) / 2f
                                val ux = if (d > 0.0001f) dx / d else 0.6f
                                val uy = if (d > 0.0001f) dy / d else 0.8f
                                xs[a] -= ux * push
                                ys[a] -= uy * push
                                xs[bb] += ux * push
                                ys[bb] += uy * push
                            }
                        }
                    }
                }
                idx.forEachIndexed { k, si ->
                    val s = stars[si]
                    stars[si] = SkyStar(s.book, s.cluster, xs[k].coerceIn(0.03f, 0.97f), ys[k].coerceIn(0.05f, 0.97f), s.size, s.color, s.phase, s.cycles, s.readAt, s.loved)
                }
            }
            // The figure: every star in reading order, or (in big clusters) the loved ones.
            val figure: List<Int> = if (idx.size <= 18) {
                idx
            } else {
                val loved = idx.filter { stars[it].loved }
                (if (loved.size >= 3) loved else idx).take(18)
            }
            val links = IntArray(((figure.size - 1).coerceAtLeast(0)) * 2)
            for (k in 0 until figure.size - 1) {
                links[k * 2] = figure[k]
                links[k * 2 + 1] = figure[k + 1]
            }
            var minY = 2f
            var maxY = -1f
            var sumX = 0f
            idx.forEach { si ->
                val s = stars[si]
                if (s.y < minY) minY = s.y
                if (s.y > maxY) maxY = s.y
                sumX += s.x
            }
            val lx = (sumX / idx.size.coerceAtLeast(1)).coerceIn(0.16f, 0.84f)
            val above = minY - 0.05f > 0.07f
            val ly = if (above) minY - 0.05f else maxY + 0.07f
            clusters.add(
                SkyCluster(
                    family = fam,
                    stars = idx,
                    links = links,
                    labelX = lx,
                    labelY = ly.coerceIn(0.06f, 0.97f),
                    engraved = fam.name.uppercase(),
                    plainLabel = plainLabelFor(fam, idx.size),
                    labelAbove = above
                )
            )
        }
        return ReadingSky(stars, clusters)
    }
}

/** Remembers which books already shine in the sky so only new ones ignite (once). */
object SkySeen {
    private const val PREFS = "pageswipe_sky"
    private const val KEY = "seen_ids"
    private const val GUIDE_KEY = "guide_seen"

    /** v2.8.2: has the reader dismissed the one-time "How to read your sky" card? (UI hint, not backed up.) */
    fun guideSeen(context: Context): Boolean = runCatching {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(GUIDE_KEY, false)
    }.getOrDefault(false)

    fun markGuideSeen(context: Context) {
        runCatching {
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(GUIDE_KEY, true).apply()
        }
    }

    /** Returns the ids not seen before and marks every id as seen. The very first open ignites nothing. */
    fun consumeNew(context: Context, ids: List<String>): Set<String> = runCatching {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val had = prefs.contains(KEY)
        val seen: Set<String> = HashSet(prefs.getStringSet(KEY, emptySet()) ?: emptySet())
        val fresh = ids.filter { it !in seen }.toSet()
        if (!had || fresh.isNotEmpty()) {
            prefs.edit().putStringSet(KEY, HashSet(seen + ids)).apply()
        }
        if (had) fresh else emptySet()
    }.getOrDefault(emptySet())
}
