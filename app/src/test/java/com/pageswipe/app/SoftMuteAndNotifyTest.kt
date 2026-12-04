package com.pageswipe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** v2.8.1: smart soft mute (never a hard block) and the rotating evening lines. Pure logic only. */
class SoftMuteAndNotifyTest {

    @Test
    fun softMutedItemsAreSpreadAtMostOneInTwelveAndNeverDropped() {
        val items: List<Int> = (0 until 40).toList()
        val quiet: Set<Int> = setOf(1, 2, 3, 4, 5)
        val out = TasteEngine.spreadCapped(items, 12) { it in quiet }
        assertEquals(items.size, out.size)
        assertEquals(items.toSet(), out.toSet())
        val positions = out.withIndex().filter { it.value in quiet }.map { it.index }
        assertEquals(listOf(11, 23, 35, 38, 39), positions)
        assertEquals(listOf(1, 2, 3, 4, 5), out.filter { it in quiet })
    }

    @Test
    fun nothingMovesWhenNothingIsMuted() {
        val items: List<Int> = (0 until 20).toList()
        assertEquals(items, TasteEngine.spreadCapped(items, 12) { false })
    }

    @Test
    fun onlyStandoutsQualify() {
        assertTrue(TasteEngine.isStandout(4.6, 0))
        assertFalse(TasteEngine.isStandout(4.4, 0))
        assertTrue(TasteEngine.isStandout(4.1, 5000))
        assertFalse(TasteEngine.isStandout(3.9, 5000))
        assertFalse(TasteEngine.isStandout(null, 100))
    }

    @Test
    fun eveningLinesRotateDailyWithoutRepeatingForAMonth() {
        assertTrue(EveningLines.count() >= 30)
        val texts = HashSet<String>()
        for (day in 20000L until 20032L) {
            val note = EveningLines.note(day, "Jane Eyre", 112, readToday = false, serial = null, story = null)
            assertTrue(note.text.contains("Jane Eyre"))
            assertTrue(note.text.contains("112"))
            assertFalse(note.text.contains("{"))
            texts.add(note.text)
        }
        assertEquals(32, texts.size)
    }

    @Test
    fun readingTodayGetsACelebrationInstead() {
        val note = EveningLines.note(20001L, "Jane Eyre", 112, readToday = true, serial = null, story = null)
        assertEquals("You read today", note.title)
        assertTrue(note.text.contains("Jane Eyre"))
    }

    @Test
    fun noBookFallsBackToTheSerial() {
        val note = EveningLines.note(20001L, "", 0, readToday = false, serial = Pair("Emma", 4), story = null)
        assertTrue(note.text.contains("Emma"))
        assertTrue(note.opensMorning)
        assertFalse(note.text.contains("{"))
    }
}
