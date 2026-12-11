package com.pageswipe.app

import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlin.math.abs

// ---------------------------------------------------------------------------
// v3.1 Reading DNA signals that need no extra taps:
//  * SwipeDwell: how long the top card was on screen and whether the reader opened / scrolled into its
//    details, so a left swipe can be weighed (quick swipe on the cover = very weak "no").
//  * DnaAccuracy: "Of N books rated 85%+, you saved or loved M", from the match % stored at each swipe.
// The classification is pure (no Android) and unit-tested.
// ---------------------------------------------------------------------------

object SwipeDwell {
    /** A swipe within this long of the card appearing (details unopened) is a glance at the cover. */
    const val GLANCE_MS = 2_500L
    /** Lingering at least this long before passing counts as a considered "no"... */
    const val CONSIDER_MS = 7_000L
    /** ...unless the card sat there so long the reader was probably away (then it counts as a normal look). */
    const val STALE_MS = 120_000L
    /** Scrolling this far while a card is on top means the details were read. */
    const val DETAILS_SCROLL_PX = 600

    private val lock = Any()
    private var shownId: String = ""
    private var shownAt: Long = 0L
    private val detailIds = LinkedHashSet<String>()

    /** The card [id] is now the one on top (repeat calls for the same card keep the first time). */
    fun shown(id: String, now: Long = System.currentTimeMillis()) {
        synchronized(lock) {
            if (id != shownId) {
                shownId = id
                shownAt = now
            }
        }
    }

    /** The reader opened or scrolled into the details of [id]. */
    fun detailsOpened(id: String) {
        if (id.isEmpty()) return
        synchronized(lock) {
            detailIds.add(id)
            while (detailIds.size > 64) {
                val oldest = detailIds.firstOrNull() ?: break
                detailIds.remove(oldest)
            }
        }
    }

    /** How closely the reader looked at [id] before swiping it away (TasteEngine.SKIP_*). */
    fun depthFor(id: String, now: Long = System.currentTimeMillis()): Int {
        synchronized(lock) {
            val details = id in detailIds
            val dwell = if (id == shownId && shownAt > 0L) now - shownAt else -1L
            return classify(dwell, details)
        }
    }

    /** Pure rule: details read → considered; unknown dwell → a normal look; short → glance; long → considered. */
    fun classify(dwellMs: Long, openedDetails: Boolean): Int = when {
        openedDetails -> TasteEngine.SKIP_CONSIDERED
        dwellMs < 0L -> TasteEngine.SKIP_LOOKED
        dwellMs <= GLANCE_MS -> TasteEngine.SKIP_GLANCE
        dwellMs in CONSIDER_MS..STALE_MS -> TasteEngine.SKIP_CONSIDERED
        else -> TasteEngine.SKIP_LOOKED
    }

    /** Suspends until the reader scrolls [DETAILS_SCROLL_PX] away from where they were, then notes the details read. */
    suspend fun watchDetails(id: String, position: () -> Int) {
        // Let the new card settle first (a shorter card can clamp the old scroll position).
        delay(500L)
        val start = position()
        snapshotFlow { abs(position() - start) >= DETAILS_SCROLL_PX }.first { it }
        detailsOpened(id)
    }
}

/** How often books shown at a high match % were kept (saved, rated Hooked / Worth it, or pinned). */
data class DnaAccuracy(val highMatchCount: Int, val keptCount: Int, val threshold: Int = 85) {
    /** Shown on the Reading DNA screen only once there is a little evidence. */
    val ready: Boolean get() = highMatchCount >= MIN_BOOKS

    val keptPercent: Int get() = if (highMatchCount <= 0) 0 else (100.0 * keptCount / highMatchCount + 0.5).toInt()

    companion object {
        const val HIGH_MATCH = 85
        const val MIN_BOOKS = 3

        fun of(books: List<BookVolume>, threshold: Int = HIGH_MATCH): DnaAccuracy {
            var n = 0
            var kept = 0
            for (b in books) {
                if (b.shownMatch < threshold) continue
                val acted = b.vibe != ShelfVibe.UNRATED || TasteEngine.effectiveSkips(b) > 0
                if (!acted) continue
                n += 1
                val keep = b.vibe == ShelfVibe.WANT_TO_READ || b.vibe == ShelfVibe.LOVED ||
                    b.vibe == ShelfVibe.GOOD || TasteEngine.isFavourite(b)
                if (keep) kept += 1
            }
            return DnaAccuracy(n, kept, threshold)
        }
    }
}

/** v3.1 swipe bookkeeping (pure): a left swipe remembers how closely it was looked at and the % shown. */
object DnaEvents {
    fun skipped(b: BookVolume, now: Long, depth: Int, shownMatch: Int): BookVolume =
        b.copy(
            isDismissed = true,
            skipCount = b.skipCount + 1,
            dismissedAt = now,
            skipDepth = maxOf(b.skipDepth, depth.coerceIn(0, 3)),
            shownMatch = if (shownMatch >= 0) shownMatch.coerceAtMost(100) else b.shownMatch
        )

    fun saved(b: BookVolume, now: Long, shownMatch: Int): BookVolume =
        b.copy(
            vibe = ShelfVibe.WANT_TO_READ,
            savedAt = now,
            ratedAt = now,
            shownMatch = if (shownMatch >= 0) shownMatch.coerceAtMost(100) else b.shownMatch
        )
}
