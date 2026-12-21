package com.pageswipe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

/** v3.6.4 Pip's monthly letter: the writer (no zero stats, signature, kind words) and the month rules. Pure logic. */
class PipLetterTest {

    private val dec2026 = PipLetterCalendar.index(2026, 12)
    private val jan2027 = PipLetterCalendar.index(2027, 1)
    private val judging = listOf("usual", "again", "always", "streak", "score", "only", "should", "missed", "never", "best")

    private fun allStats(): List<PipLetterStats> {
        val out = ArrayList<PipLetterStats>()
        val counts = listOf(0, 1, 2, 7, 13)
        for (f in counts) for (s in counts) for (k in listOf(0, 1, 3)) for (d in listOf(0, 1, 2)) {
            out.add(PipLetterStats(flowers = f, stories = s, booksKept = k, booksFinished = d))
            out.add(PipLetterStats(f, s, k, d, "Small steps still count as steps.", null, false))
            out.add(PipLetterStats(f, s, k, d, "It was the best of times", "A Tale of Two Cities", true))
        }
        return out
    }

    @Test
    fun everyLetterHasThreeToSixLinesAndIsSignedByPip() {
        for (month in dec2026 - 12..jan2027 + 12) {
            for (stats in allStats()) {
                val lines = PipLetterWriter.write(month, stats)
                assertTrue("${lines.size} lines: $lines", lines.size in 3..6)
                assertEquals(PipLetterWriter.SIGNATURE, lines.last())
                assertEquals("— Pip", lines.last())
                for (line in lines) assertTrue(line.isNotBlank())
            }
        }
    }

    @Test
    fun zeroStatsAreNeverMentioned() {
        for (month in dec2026 - 12..jan2027 + 12) {
            for (stats in allStats()) {
                val text = PipLetterWriter.write(month, stats).joinToString("\n")
                assertFalse(text, Regex("\\b0\\b").containsMatchIn(text))
                assertFalse(text, text.contains("zero", ignoreCase = true))
                if (stats.flowers == 0) assertFalse(text, text.contains("flower", ignoreCase = true))
                if (stats.stories == 0) assertFalse(text, text.contains("Book Pharmacy"))
                if (stats.booksKept == 0) assertFalse(text, text.contains("kept", ignoreCase = true) && text.contains("for later"))
                if (stats.booksFinished == 0) assertFalse(text, text.contains("last page") || text.contains("You finished"))
                if (stats.flowers > 0) assertTrue(text, text.contains("flower"))
                if (stats.stories > 0) assertTrue(text, text.contains("Book Pharmacy"))
            }
        }
    }

    @Test
    fun anEmptyMonthGetsAShortKindLetterWithNoNumbers() {
        for (month in dec2026 - 24..dec2026) {
            val lines = PipLetterWriter.write(month, PipLetterStats())
            assertTrue(lines.size in 3..4)
            val text = lines.joinToString("\n")
            assertFalse(text, Regex("\\d").containsMatchIn(text.replace(PipLetterCalendar.monthName(month), "")))
            for (w in listOf("two", "three", "flower", "flowers", "stories", "book", "books")) {
                assertFalse(text, Regex("\\b$w\\b", RegexOption.IGNORE_CASE).containsMatchIn(text))
            }
            assertEquals("— Pip", lines.last())
        }
    }

    @Test
    fun theWritersOwnWordsNeverJudge() {
        for (month in dec2026 - 12..jan2027 + 12) {
            for (stats in allStats()) {
                // The reader's quoted line is theirs; only Pip's own words are checked.
                val own = PipLetterWriter.write(month, stats).joinToString(" ").substringBefore("“").lowercase()
                for (w in judging) assertFalse("'$w' in: $own", Regex("\\b$w\\b").containsMatchIn(own))
            }
            val quiet = PipLetterWriter.write(month, PipLetterStats()).joinToString(" ").lowercase()
            for (w in judging) assertFalse("'$w' in: $quiet", Regex("\\b$w\\b").containsMatchIn(quiet))
        }
    }

    @Test
    fun theLetterIsAboutTheRightMonthAndVaries() {
        val stats = PipLetterStats(flowers = 3, stories = 2)
        val dec = PipLetterWriter.write(dec2026, stats).joinToString(" ")
        assertTrue(dec, dec.contains("December") || dec.contains("January"))
        val openers = HashSet<String>()
        for (m in dec2026 - 24..dec2026) openers.add(PipLetterWriter.write(m, stats).first().replace(PipLetterCalendar.monthName(m), "{m}"))
        assertTrue("openers: $openers", openers.size >= 3)
        // The same month and stats always give the same letter.
        assertEquals(PipLetterWriter.write(dec2026, stats), PipLetterWriter.write(dec2026, stats))
    }

    @Test
    fun countsReadAsWordsAndSingularsAreKind() {
        val one = PipLetterWriter.write(dec2026, PipLetterStats(flowers = 1, stories = 1, booksKept = 1)).joinToString(" ")
        assertFalse(one, one.contains("1 "))
        assertFalse(one, one.contains("flowers"))
        assertFalse(one, one.contains("stories"))
        val three = PipLetterWriter.write(dec2026, PipLetterStats(flowers = 3)).joinToString(" ")
        assertTrue(three, three.contains("three new flowers") || three.contains("Three new flowers"))
        val many = PipLetterWriter.write(dec2026, PipLetterStats(stories = 21)).joinToString(" ")
        assertTrue(many, many.contains("21 stories"))
    }

    @Test
    fun aLongFavouriteLineIsClippedAtAWord() {
        val long = "word ".repeat(80) + "end"
        val clipped = PipLetterWriter.clip(long)!!
        assertTrue(clipped.length <= 151)
        assertTrue(clipped.endsWith("…"))
        assertFalse(clipped.contains("  "))
        assertEquals("Hello there", PipLetterWriter.clip("  “Hello   there”  "))
        assertNull(PipLetterWriter.clip("  \"  \" "))
        val letter = PipLetterWriter.write(dec2026, PipLetterStats(favouriteLine = long, favouriteIsOwn = true)).joinToString("\n")
        assertTrue(letter, letter.contains("A line you saved: “"))
    }

    // ---- Month boundaries ----------------------------------------------------------------------------------------

    @Test
    fun monthIndexRoundTripsAcrossYears() {
        assertEquals(2026, PipLetterCalendar.yearOf(dec2026))
        assertEquals(12, PipLetterCalendar.monthOf(dec2026))
        assertEquals(2027, PipLetterCalendar.yearOf(jan2027))
        assertEquals(1, PipLetterCalendar.monthOf(jan2027))
        assertEquals(dec2026 + 1, jan2027)
        assertEquals("December 2026", PipLetterCalendar.title(dec2026))
        assertEquals(LocalDate.of(2026, 12, 1), PipLetterCalendar.firstDay(dec2026))
        assertEquals("January", PipLetterCalendar.monthName(dec2026 + 1))
    }

    @Test
    fun theLetterOnTheFirstIsAboutThePreviousMonth() {
        val first = dec2026 - 3
        assertEquals(dec2026, PipLetterCalendar.monthToSummarise(LocalDate.of(2027, 1, 1), first, PipLetterCalendar.NONE))
        // Any later open in January still brings December's letter until it has been shown.
        assertEquals(dec2026, PipLetterCalendar.monthToSummarise(LocalDate.of(2027, 1, 31), first, PipLetterCalendar.NONE))
        // The last day of a month: that month's letter is not ready yet; the one before is.
        assertEquals(dec2026 - 1, PipLetterCalendar.monthToSummarise(LocalDate.of(2026, 12, 31), first, PipLetterCalendar.NONE))
        // March after a leap February.
        assertEquals(PipLetterCalendar.index(2028, 2), PipLetterCalendar.monthToSummarise(LocalDate.of(2028, 3, 1), first, dec2026))
    }

    @Test
    fun aMonthIsNeverShownTwice() {
        val first = dec2026 - 3
        assertNull(PipLetterCalendar.monthToSummarise(LocalDate.of(2027, 1, 1), first, dec2026))
        assertNull(PipLetterCalendar.monthToSummarise(LocalDate.of(2027, 1, 20), first, dec2026))
        assertEquals(jan2027, PipLetterCalendar.monthToSummarise(LocalDate.of(2027, 2, 1), first, dec2026))
        // A clock set back never brings an older month back.
        assertNull(PipLetterCalendar.monthToSummarise(LocalDate.of(2026, 12, 5), first, dec2026))
    }

    @Test
    fun noLetterForAMonthBeforeThePhoneFirstUsedTheApp() {
        // First opened on 1 January 2027: no December letter.
        assertNull(PipLetterCalendar.monthToSummarise(LocalDate.of(2027, 1, 1), jan2027, PipLetterCalendar.NONE))
        assertNull(PipLetterCalendar.monthToSummarise(LocalDate.of(2027, 1, 28), jan2027, PipLetterCalendar.NONE))
        // ...and January's arrives in February.
        assertEquals(jan2027, PipLetterCalendar.monthToSummarise(LocalDate.of(2027, 2, 1), jan2027, PipLetterCalendar.NONE))
        // Never seen at all: nothing.
        assertNull(PipLetterCalendar.monthToSummarise(LocalDate.of(2027, 2, 1), PipLetterCalendar.NONE, PipLetterCalendar.NONE))
    }

    @Test
    fun theNotificationIsOnTheFirstMorningOncePerLetter() {
        val first = dec2026 - 3
        val none = PipLetterCalendar.NONE
        assertTrue(PipLetterCalendar.shouldNotify(LocalDateTime.of(2027, 1, 1, 9, 0), first, none, none))
        assertTrue(PipLetterCalendar.shouldNotify(LocalDateTime.of(2027, 1, 1, 20, 59), first, none, none))
        assertFalse(PipLetterCalendar.shouldNotify(LocalDateTime.of(2027, 1, 1, 7, 59), first, none, none))
        assertFalse(PipLetterCalendar.shouldNotify(LocalDateTime.of(2027, 1, 1, 21, 0), first, none, none))
        assertFalse(PipLetterCalendar.shouldNotify(LocalDateTime.of(2027, 1, 2, 9, 0), first, none, none))
        // Already notified, or the letter was already read in the app.
        assertFalse(PipLetterCalendar.shouldNotify(LocalDateTime.of(2027, 1, 1, 9, 0), first, none, dec2026))
        assertFalse(PipLetterCalendar.shouldNotify(LocalDateTime.of(2027, 1, 1, 9, 0), first, dec2026, none))
        // A brand-new install on the 1st: nothing.
        assertFalse(PipLetterCalendar.shouldNotify(LocalDateTime.of(2027, 1, 1, 9, 0), jan2027, none, none))
    }

    @Test
    fun theNextCheckIsNineOnTheComingFirst() {
        assertEquals(LocalDateTime.of(2027, 1, 1, 9, 0), PipLetterCalendar.nextCheck(LocalDateTime.of(2026, 12, 21, 11, 35), false))
        assertEquals(LocalDateTime.of(2027, 1, 1, 9, 0), PipLetterCalendar.nextCheck(LocalDateTime.of(2027, 1, 1, 6, 0), false))
        assertEquals(LocalDateTime.of(2027, 2, 1, 9, 0), PipLetterCalendar.nextCheck(LocalDateTime.of(2027, 1, 1, 9, 3), false))
        assertEquals(LocalDateTime.of(2027, 3, 1, 9, 0), PipLetterCalendar.nextCheck(LocalDateTime.of(2027, 2, 28, 23, 59), false))
        // After a reboot on the 1st during the day: soon.
        val soon = PipLetterCalendar.nextCheck(LocalDateTime.of(2027, 1, 1, 12, 0), true)
        assertNotNull(soon)
        assertEquals(LocalDateTime.of(2027, 1, 1, 12, 2), soon)
        assertEquals(LocalDateTime.of(2027, 2, 1, 9, 0), PipLetterCalendar.nextCheck(LocalDateTime.of(2027, 1, 1, 20, 30), true))
    }
}
