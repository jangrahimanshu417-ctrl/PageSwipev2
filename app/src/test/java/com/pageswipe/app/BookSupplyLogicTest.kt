package com.pageswipe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** v2.8.2 discovery: normalising, junk filters, cursors and the comfort / adventure mix. Pure logic only. */
class BookSupplyLogicTest {

    @Test
    fun editionsOfOneBookShareOneKey() {
        assertEquals("the martian", SupplyLogic.normalizeTitle("The Martian: A Novel (Movie Tie-In)"))
        assertEquals("dune", SupplyLogic.normalizeTitle("Dune (Dune Chronicles, Book 1)"))
        assertEquals("harry potter and the sorcerer s stone", SupplyLogic.normalizeTitle("Harry Potter and the Sorcerer's Stone"))
        assertEquals("weird", SupplyLogic.normalizeTitle(": Weird"))
        assertEquals(
            SupplyLogic.titleKey("The Martian: A Novel", "Andy Weir"),
            SupplyLogic.titleKey("The Martian", "ANDY WEIR")
        )
        assertEquals("t:the martian|andyweir", SupplyLogic.titleKey("The Martian", "Andy Weir"))
        assertEquals(
            listOf("t:dune|frankherbert", "i:9780441172719", "w:ol893415w"),
            SupplyLogic.keysFor("Dune", "Frank Herbert", "978-0-441-17271-9", "OL893415W")
        )
    }

    @Test
    fun studyGuidesSummariesAndBoxSetsAreJunk() {
        assertTrue(SupplyLogic.isJunkTitle("SparkNotes: 1984"))
        assertTrue(SupplyLogic.isJunkTitle("Summary of Atomic Habits"))
        assertTrue(SupplyLogic.isJunkTitle("Harry Potter Box Set"))
        assertTrue(SupplyLogic.isJunkTitle("The Hunger Games Workbook"))
        assertFalse(SupplyLogic.isJunkTitle("The Notebook"))
        assertFalse(SupplyLogic.isJunkTitle("Atomic Habits"))
        assertTrue(SupplyLogic.isJunkAuthor("Various Authors"))
        assertFalse(SupplyLogic.isJunkAuthor("Andy Weir"))
    }

    @Test
    fun cursorsWalkDeeperAndStopWhenEmpty() {
        assertEquals(1, SupplyLogic.advanceCursor(0, 30))
        assertEquals(SupplyLogic.EXHAUSTED, SupplyLogic.advanceCursor(3, 0))
        assertEquals(SupplyLogic.EXHAUSTED, SupplyLogic.advanceCursor(SupplyLogic.MAX_PAGES_PER_QUERY - 1, 30))
        assertEquals(SupplyLogic.EXHAUSTED, SupplyLogic.advanceCursor(SupplyLogic.EXHAUSTED, 30))
        assertEquals(1, SupplyLogic.openLibraryPage(0))
        assertEquals(60, SupplyLogic.googleStartIndex(2, 30))
    }

    @Test
    fun defaultMixIsSeventyThirtyAndWildcardsAreSpreadOut() {
        assertEquals(4, SupplyLogic.wildcardCount(12, 0.3f))
        assertEquals(7, SupplyLogic.wildcardCount(22, 0.3f))
        assertEquals(0, SupplyLogic.wildcardCount(10, 0f))
        assertEquals(10, SupplyLogic.wildcardCount(10, 1f))
        assertEquals(setOf(1, 4, 7, 10), SupplyLogic.wildcardSlots(12, 4))

        val comfort: List<Int> = (0 until 20).toList()
        val wild: List<Int> = (100 until 120).toList()
        assertEquals(
            listOf(0, 100, 1, 2, 101, 3, 4, 102, 5, 6, 103, 7),
            SupplyLogic.mixBatch(comfort, wild, 12, 0.3f)
        )
    }

    @Test
    fun aShortSideIsFilledFromTheOther() {
        val comfort: List<Int> = (0 until 20).toList()
        assertEquals(
            listOf(0, 1, 2, 3, 4, 5, 100, 6, 7, 8, 9, 10),
            SupplyLogic.mixBatch(comfort, listOf(100), 12, 0.3f)
        )
        val wild: List<Int> = (100 until 120).toList()
        val mostlyWild = SupplyLogic.mixBatch(listOf(0, 1), wild, 12, 0.3f)
        assertEquals(12, mostlyWild.size)
        assertEquals(12, mostlyWild.toSet().size)
        assertEquals(2, mostlyWild.count { it < 100 })
        assertTrue(SupplyLogic.mixBatch(emptyList<Int>(), emptyList<Int>(), 12, 0.3f).isEmpty())
    }

    @Test
    fun softMutedPicksAreCappedAndWeightedPicksAreDistinct() {
        assertEquals(listOf(1, 2, 3, 5), SupplyLogic.limitCapped(listOf(1, 2, 3, 4, 5, 6), 1) { it % 2 == 0 })
        val picks = SupplyLogic.weightedPick(listOf(1.0, 0.0, 2.0, 3.0), 10, 42L)
        assertEquals(3, picks.size)
        assertEquals(3, picks.toSet().size)
        assertFalse(picks.contains(1))
    }

    @Test
    fun aBrokenSavedMixFallsBackToTheDefault() {
        assertEquals(SupplyLogic.DEFAULT_ADVENTURE, DiscoveryMixText.safeAdventure(Float.NaN))
        assertEquals(SupplyLogic.DEFAULT_ADVENTURE, DiscoveryMixText.safeAdventure(Float.POSITIVE_INFINITY))
        assertEquals(1f, DiscoveryMixText.safeAdventure(3f))
        assertEquals(30, DiscoveryMixText.adventurePercent(Float.NaN))
        assertEquals(70, DiscoveryMixText.comfortPercent(Float.NaN))
    }

    @Test
    fun seenLedgerKeepsTheNewestAndMessagesStayFriendly() {
        val keys: List<String> = (1..10).map { "k$it" }
        assertEquals(listOf("k7", "k8", "k9", "k10"), SupplyLogic.capSeen(keys, 4))
        assertEquals("12 new books picked for you, 4 of them adventures.", SupplyLogic.statusLine(12, 4, false))
        assertTrue(SupplyLogic.statusLine(0, 0, true).contains("offline"))
        assertTrue(SupplyLogic.wildQualityOk(4.1, 10, 0))
        assertFalse(SupplyLogic.wildQualityOk(3.5, 100, 0))
        assertTrue(SupplyLogic.wildQualityOk(0.0, 0, 12))
        assertFalse(SupplyLogic.wildQualityOk(0.0, 0, 2))
    }
}
