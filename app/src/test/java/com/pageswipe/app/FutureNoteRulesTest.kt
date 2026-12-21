package com.pageswipe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import kotlin.random.Random

/** v3.6.4 "A note to future you": the random return day, the offer pacing and the wording. Pure logic. */
class FutureNoteRulesTest {

    private val day = LocalDate.of(2026, 12, 21).toEpochDay()

    private fun note(id: String, due: Long, returned: Long = -1L, feeling: String = "grateful") =
        FutureNote(id, feeling, "A story", 0L, day, due, "Remember the lake.", returned)

    @Test
    fun theReturnDayIsRandomBetween21And60DaysLater() {
        val seen = HashSet<Long>()
        for (seed in 0 until 4000) {
            val due = FutureNoteRules.dueDay(day, Random(seed))
            val gap = due - day
            assertTrue("gap $gap", gap in 21L..60L)
            seen.add(gap)
        }
        // Every day of the window is reachable, both ends included.
        assertEquals(40, seen.size)
        assertTrue(21L in seen && 60L in seen)
    }

    @Test
    fun theReturnDayFollowsTheInjectedRandom() {
        assertEquals(FutureNoteRules.dueDay(day, Random(7)), FutureNoteRules.dueDay(day, Random(7)))
        val spread = (0 until 50).map { FutureNoteRules.dueDay(day, Random(it)) }.toSet()
        assertTrue(spread.size > 10)
    }

    @Test
    fun aStoryIsOfferedOnlyOnce() {
        assertTrue(FutureNoteRules.shouldOffer("anxious-03", emptyList(), 0, -1L, day))
        assertFalse(FutureNoteRules.shouldOffer("anxious-03", listOf("anxious-03"), 0, -1L, day))
        assertFalse(FutureNoteRules.shouldOffer("", emptyList(), 0, -1L, day))
    }

    @Test
    fun afterThreeNotNowsOnlyEveryFewDays() {
        assertTrue(FutureNoteRules.shouldOffer("s", emptyList(), 2, day, day))
        assertFalse(FutureNoteRules.shouldOffer("s", emptyList(), 3, day, day))
        assertFalse(FutureNoteRules.shouldOffer("s", emptyList(), 3, day - 3, day))
        assertTrue(FutureNoteRules.shouldOffer("s", emptyList(), 3, day - FutureNoteRules.QUIET_DAYS, day))
        assertTrue(FutureNoteRules.shouldOffer("s", emptyList(), 9, -1L, day))
    }

    @Test
    fun aNoteComesBackOnlyInTheEveningAndOnceADay() {
        assertFalse(FutureNoteRules.canReturn(16, day, -1L))
        assertTrue(FutureNoteRules.canReturn(17, day, -1L))
        assertTrue(FutureNoteRules.canReturn(23, day, day - 1))
        assertFalse(FutureNoteRules.canReturn(20, day, day))
    }

    @Test
    fun theLongestDueNoteComesBackFirstAndNeverTwice() {
        val notes = listOf(note("a", day + 2), note("b", day - 5), note("c", day - 1), note("d", day - 9, returned = day - 2))
        assertEquals("b", FutureNoteRules.pickDue(notes, day)?.id)
        assertNull(FutureNoteRules.pickDue(listOf(note("a", day + 1)), day))
        assertNull(FutureNoteRules.pickDue(listOf(note("d", day - 9, returned = day - 2)), day))
        assertEquals("a", FutureNoteRules.pickDue(listOf(note("a", day)), day)?.id)
    }

    @Test
    fun aHeavyFeelingGetsANeutralLine() {
        for (heavy in listOf("grieving", "lonely", "angry", "anxious", "heartbroken", "burnout", "unknown-key", "")) {
            val line = FutureNoteRules.introLine(heavy, day - 30, day)
            assertEquals("A note you left for yourself:", line)
        }
        val good = FutureNoteRules.introLine("grateful", LocalDate.of(2026, 11, 3).toEpochDay(), day)
        assertEquals("You wrote this on Tuesday, 3 November:", good)
        for (w in listOf("heavy", "hard", "sad", "day you", "feeling")) {
            assertFalse(FutureNoteRules.introLine("grieving", day - 30, day).lowercase().contains(w))
        }
    }

    @Test
    fun dateInWordsAddsTheYearOnlyAcrossYears() {
        val today = LocalDate.of(2027, 1, 20).toEpochDay()
        assertEquals("Monday, 21 December 2026", FutureNoteRules.dateInWords(day, today))
        assertEquals("Friday, 1 January", FutureNoteRules.dateInWords(LocalDate.of(2027, 1, 1).toEpochDay(), today))
    }

    @Test
    fun aNoteIsOneTidyLineOfAtMost140Characters() {
        assertEquals("Be kind to you.", FutureNoteRules.clean("  Be kind\n to   you. "))
        assertEquals(140, FutureNoteRules.clean("x".repeat(400)).length)
        assertEquals("", FutureNoteRules.clean(" \n\t "))
    }
}
