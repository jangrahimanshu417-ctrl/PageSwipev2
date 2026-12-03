package com.pageswipe.app

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.HourglassBottom
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.ceil
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------
// v2.7 "Your Time on Cards": the reader's own reading speed, learned gently from
// Morning Edition reading and Focus Sessions, turned into a time estimate on every
// book that knows its page count. Always labelled as an estimate.
// ---------------------------------------------------------------------------

object ReadingSpeed {
    const val DEFAULT_WPM = 238
    const val MIN_WPM = 120
    const val MAX_WPM = 600
    const val WORDS_PER_PAGE = 275

    /** Words a minute used for estimates: the learned speed, else the average adult silent-reading speed. */
    fun wpm(extras: ReaderExtras): Int =
        if (extras.readingSpeedSamples > 0 && extras.readingWpm in MIN_WPM..MAX_WPM) extras.readingWpm else DEFAULT_WPM

    fun isLearned(extras: ReaderExtras): Boolean = extras.readingSpeedSamples > 0 && extras.readingWpm in MIN_WPM..MAX_WPM

    /**
     * One reading session ([words] read in [activeMillis]) nudges the speed with an exponential moving
     * average. Sessions too short to say anything, or at an unbelievable pace (skimming, or the phone left
     * open), are ignored.
     */
    fun learn(extras: ReaderExtras, words: Int, activeMillis: Long): ReaderExtras {
        if (words < 120 || activeMillis < 20_000L) return extras
        val raw = words.toDouble() * 60_000.0 / activeMillis.toDouble()
        if (raw < 60.0 || raw > 1500.0) return extras
        val sample = raw.coerceIn(MIN_WPM.toDouble(), MAX_WPM.toDouble())
        val old = wpm(extras).toDouble()
        val n = extras.readingSpeedSamples
        val alpha = maxOf(0.2, 1.0 / (n + 2).toDouble())
        val next = (old + alpha * (sample - old)).roundToInt().coerceIn(MIN_WPM, MAX_WPM)
        return extras.copy(readingWpm = next, readingSpeedSamples = (n + 1).coerceAtMost(100000))
    }

    /** A Focus Session where the reader noted the pages they read. */
    fun learnFromPages(extras: ReaderExtras, pages: Int, minutes: Int): ReaderExtras {
        if (pages <= 0 || minutes < 5) return extras
        return learn(extras, pages * WORDS_PER_PAGE, minutes.toLong() * 60_000L)
    }

    /** "≈ 7 h 40 m for you · 16 evenings of 30 min", or null when the page count is unknown. */
    fun timeForYouLabel(pages: Int, wpm: Int): String? {
        if (pages <= 0) return null
        val speed = wpm.coerceIn(MIN_WPM, MAX_WPM)
        val minutes = ceil(pages.toDouble() * WORDS_PER_PAGE / speed.toDouble()).toInt().coerceAtLeast(1)
        val shown = when {
            minutes >= 120 -> ((minutes + 5) / 10) * 10
            minutes > 15 -> ((minutes + 2) / 5) * 5
            else -> minutes
        }
        val h = shown / 60
        val m = shown % 60
        val time = when {
            h == 0 -> "$m min"
            m == 0 -> "$h h"
            else -> "$h h $m m"
        }
        val evenings = ceil(minutes / 30.0).toInt().coerceAtLeast(1)
        val sittings = if (evenings == 1) "one evening of 30 min" else "$evenings evenings of 30 min"
        return "≈ $time for you · $sittings"
    }

    /** The small line on the Morning Edition. */
    fun speedLine(extras: ReaderExtras): String =
        if (isLearned(extras)) {
            val n = extras.readingSpeedSamples
            "Your reading speed: about ${wpm(extras)} words a minute, learned from $n reading session${if (n == 1) "" else "s"}."
        } else {
            "Your reading speed: about $DEFAULT_WPM words a minute for now, an average reader's pace. It learns as you read here."
        }
}

/** The reader's words-a-minute, provided once at the root so every card can show its estimate. */
val LocalReadingWpm = staticCompositionLocalOf { ReadingSpeed.DEFAULT_WPM }

/** "≈ 7 h 40 m for you · 16 evenings of 30 min · estimate". Hidden when the page count is unknown. */
@Composable
fun TimeForYouLine(book: BookVolume, palette: ThemePalette, modifier: Modifier = Modifier) {
    val wpm = LocalReadingWpm.current
    val label = remember(book.pages, wpm) { ReadingSpeed.timeForYouLabel(book.pages, wpm) } ?: return
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(
            Icons.Rounded.HourglassBottom,
            contentDescription = null,
            tint = palette.accentGold.copy(alpha = 0.85f),
            modifier = Modifier.size(13.dp)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            label,
            fontFamily = FontFamily.Serif,
            fontStyle = FontStyle.Italic,
            fontSize = 12.sp,
            color = palette.secondaryText,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            "ESTIMATE",
            fontSize = 8.sp,
            letterSpacing = 1.2.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.accentGold.copy(alpha = 0.8f),
            maxLines = 1
        )
    }
}
