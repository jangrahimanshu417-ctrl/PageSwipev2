package com.pageswipe.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

// ---------------------------------------------------------------------------
// v2.8.1 bookplate ledger: the small amount of reading history bookplates need
// that the shelf itself doesn't keep — days with any reading (Morning Edition,
// serials, stories, page moves), a pages-read counter, rooms the reader has
// sat in, and the queue of plates still waiting for their reveal. Stored in
// ReaderExtras (so it rides along in the profile vault and backups).
// ---------------------------------------------------------------------------

data class PlateLedger(
    /** Local epoch days with any logged reading. Newest [MAX_DAYS] kept. */
    val activityDays: Set<Long> = emptySet(),
    /** Pages read, counted when a bookmark moves forward. */
    val pagesRead: Int = 0,
    /** [AppVisualTheme] names of rooms the reader has used. */
    val roomsUsed: Set<String> = emptySet(),
    /** Plates earned but not revealed yet; each inner list is one reveal (several = one combined reveal). */
    val revealQueue: List<List<String>> = emptyList(),
    /** The first 2.8.1 evaluation (which may backfill many plates at once) has run. */
    val backfilled: Boolean = false,
    /** A Daily Serial book has been read to its last part. */
    val serialFinished: Boolean = false
) {
    fun withActivity(day: Long): PlateLedger {
        if (day in activityDays) return this
        val next = activityDays + day
        val trimmed = if (next.size > MAX_DAYS) next.sortedDescending().take(MAX_DAYS).toSet() else next
        return copy(activityDays = trimmed)
    }

    fun withPages(day: Long, pages: Int): PlateLedger {
        if (pages <= 0) return this
        return withActivity(day).copy(pagesRead = (pagesRead.toLong() + pages).coerceAtMost(10_000_000L).toInt())
    }

    fun withRoom(themeName: String): PlateLedger =
        if (themeName.isBlank() || themeName in roomsUsed) this else copy(roomsUsed = roomsUsed + themeName)

    fun withReveal(ids: List<String>): PlateLedger =
        if (ids.isEmpty()) this else copy(revealQueue = (revealQueue + listOf(ids)).takeLast(MAX_QUEUE))

    fun poppedReveal(): PlateLedger = if (revealQueue.isEmpty()) this else copy(revealQueue = revealQueue.drop(1))

    /** Restoring a backup: history from both sides is kept; this device's pending reveals stay. */
    fun mergedWith(current: PlateLedger): PlateLedger {
        val days = activityDays + current.activityDays
        return PlateLedger(
            activityDays = if (days.size > MAX_DAYS) days.sortedDescending().take(MAX_DAYS).toSet() else days,
            pagesRead = maxOf(pagesRead, current.pagesRead),
            roomsUsed = roomsUsed + current.roomsUsed,
            revealQueue = current.revealQueue,
            backfilled = backfilled || current.backfilled,
            serialFinished = serialFinished || current.serialFinished
        )
    }

    companion object {
        const val MAX_DAYS = 1200
        const val MAX_QUEUE = 12
    }
}

object PlateLedgerJson {
    /** Null when the ledger is at its defaults (nothing is written). */
    fun toJson(l: PlateLedger): JSONObject? {
        if (l == PlateLedger()) return null
        val o = JSONObject()
        if (l.activityDays.isNotEmpty()) {
            val arr = JSONArray()
            l.activityDays.sorted().forEach { arr.put(it) }
            o.put("days", arr)
        }
        if (l.pagesRead > 0) o.put("pages", l.pagesRead)
        if (l.roomsUsed.isNotEmpty()) {
            val arr = JSONArray()
            l.roomsUsed.sorted().forEach { arr.put(it) }
            o.put("rooms", arr)
        }
        if (l.revealQueue.isNotEmpty()) {
            val q = JSONArray()
            l.revealQueue.forEach { batch ->
                val b = JSONArray()
                batch.forEach { b.put(it) }
                q.put(b)
            }
            o.put("reveal", q)
        }
        if (l.backfilled) o.put("backfilled", true)
        if (l.serialFinished) o.put("serialFinished", true)
        return o
    }

    fun fromJson(o: JSONObject?): PlateLedger {
        if (o == null) return PlateLedger()
        return runCatching {
            val days = HashSet<Long>()
            o.optJSONArray("days")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val d = arr.optLong(i, -1L)
                    if (d > 0L) days.add(d)
                }
            }
            val rooms = LinkedHashSet<String>()
            o.optJSONArray("rooms")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val r = arr.optString(i, "").trim()
                    if (r.isNotEmpty()) rooms.add(r)
                }
            }
            val queue = ArrayList<List<String>>()
            o.optJSONArray("reveal")?.let { q ->
                for (i in 0 until q.length()) {
                    val b = q.optJSONArray(i) ?: continue
                    val batch = ArrayList<String>()
                    for (k in 0 until b.length()) {
                        val id = b.optString(k, "").trim()
                        if (id.isNotEmpty()) batch.add(id)
                    }
                    if (batch.isNotEmpty()) queue.add(batch)
                }
            }
            PlateLedger(
                activityDays = if (days.size > PlateLedger.MAX_DAYS) days.sortedDescending().take(PlateLedger.MAX_DAYS).toSet() else days,
                pagesRead = o.optInt("pages", 0).coerceIn(0, 10_000_000),
                roomsUsed = rooms,
                revealQueue = queue.takeLast(PlateLedger.MAX_QUEUE),
                backfilled = o.optBoolean("backfilled", false),
                serialFinished = o.optBoolean("serialFinished", false)
            )
        }.getOrDefault(PlateLedger())
    }
}

/** Works out which bookplates the reader has earned and queues the reveal. */
object BookplateAwards {
    /** Monday (local) of the week holding [day]. */
    fun weekStart(day: Long): Long {
        val dow = runCatching { LocalDate.ofEpochDay(day).dayOfWeek.value }.getOrDefault(1)
        return day - (dow - 1).toLong()
    }

    /** Every day with reading: page moves and Focus Sessions on the shelf, plus logged Morning reading. */
    fun readingDays(books: List<BookVolume>, extras: ReaderExtras): Set<Long> =
        ReadingDeskLogic.readDays(books) + extras.focusLog.filterValues { it > 0 }.keys + extras.plateLedger.activityDays

    fun qualified(books: List<BookVolume>, extras: ReaderExtras): Set<String> {
        val ledger = extras.plateLedger
        val base = Bookplates.stats(books)
        val days = readingDays(books, extras)
        val longest = maxOf(base.longestStreak, YearInBooksEngine.longestRun(days))
        val stats = base.copy(pages = maxOf(base.pages, ledger.pagesRead), longestStreak = longest)
        val out = LinkedHashSet<String>(Bookplates.qualified(stats, extras))
        if (longest >= 100) out.add("streak_100")
        if (ledger.serialFinished) out.add("serial_first")
        // A plate for every week with reading.
        days.map { weekStart(it) }.toSortedSet().forEach { out.add(Bookplates.weekId(it)) }
        // Discovery: the first book read in each genre.
        books.filter { YearInBooksEngine.isRead(it) }.map { it.style }.distinct().forEach { out.add(Bookplates.genreId(it)) }
        // Rooms the reader has used.
        ledger.roomsUsed.forEach { name ->
            val theme = AppVisualTheme.entries.firstOrNull { it.name == name }
            if (theme != null && theme in selectableVisualThemes) out.add(Bookplates.roomId(theme))
        }
        return out
    }

    /**
     * Awards newly qualified plates (dated [now]) and queues one reveal for them. The first run on 2.8.1 backfills
     * from existing data into a single combined reveal. Returns [extras] unchanged when nothing is new.
     */
    fun evaluate(books: List<BookVolume>, extras: ReaderExtras, serialFinished: Boolean, now: Long): ReaderExtras {
        var ledger = extras.plateLedger
        if (serialFinished && !ledger.serialFinished) ledger = ledger.copy(serialFinished = true)
        val working = if (ledger === extras.plateLedger) extras else extras.copy(plateLedger = ledger)
        val q = qualified(books, working)
        val fresh = q.filter { it !in working.bookplates }
        if (fresh.isEmpty() && ledger.backfilled) return working
        var next = working.withPlates(fresh, now)
        val ordered = fresh.sortedBy { Bookplates.revealRank(it) }
        next = next.copy(plateLedger = next.plateLedger.withReveal(ordered).copy(backfilled = true))
        return next
    }

    /** True when any Daily Serial book has been read to its last part (reads the serial's saved progress). */
    fun serialFinished(context: Context): Boolean = runCatching {
        val prefs = morningPrefs(context)
        SerialShelf.books.any { b ->
            val parts = SerialStore.cachedPartCount(context, b.id)
            if (parts <= 0) {
                false
            } else {
                val p = SerialProgress.load(prefs, b.id)
                p.part >= parts || (p.part == parts - 1 && p.done)
            }
        }
    }.getOrDefault(false)
}
