package com.pageswipe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** v3.0.0 Book Pharmacy directions: the drawers and the offline "Type how you feel" matcher. Pure logic only. */
class PharmacyGuideTest {

    private fun first(text: String): String? = PharmacyGuide.match(text).firstOrNull()

    @Test
    fun everydayPhrasesFindTheirFeeling() {
        assertEquals("stuck", first("my boss scolded me"))
        assertEquals("homesick", first("I miss mom"))
        assertEquals("family", first("had a fight with my wife"))
        assertEquals("lost", first("no job since 6 months"))
        assertEquals("sleepless", first("can't sleep"))
        assertEquals("heartbroken", first("breakup"))
        assertEquals("comparing", first("jealous of my friend"))
        assertEquals("guilty", first("I feel sorry"))
        assertEquals("grateful", first("thankful"))
        assertEquals("proud", first("proud of my daughter"))
        assertEquals("restless", first("bored"))
        assertEquals("stuck", first("salary"))
    }

    @Test
    fun typosAndNegationsAreHandled() {
        assertEquals("anxious", first("anxous"))
        val rejected = PharmacyGuide.match("didn't get selected")
        assertEquals("rejected", rejected.firstOrNull())
        assertFalse(rejected.contains("proud"))
    }

    @Test
    fun nothingMatchesNonsenseOrBlank() {
        assertTrue(PharmacyGuide.match("").isEmpty())
        assertTrue(PharmacyGuide.match("xyzzy").isEmpty())
    }

    @Test
    fun matchesStayWithinAvailableKeysAndLimit() {
        val all = PharmacyGuide.match("exam tension")
        assertTrue(all.size in 1..3)
        assertEquals(listOf("anxious"), PharmacyGuide.match("exam tension", setOf("anxious", "woke")))
    }

    @Test
    fun stemmingMeetsCommonForms() {
        assertEquals("worry", PharmacyGuide.stem("worried"))
        assertEquals("worry", PharmacyGuide.stem("worrying"))
        assertEquals("worry", PharmacyGuide.stem("worries"))
    }

    @Test
    fun drawersKeepOrderAndCollectUnknownKeys() {
        val groups = PharmacyGuide.arrange(listOf("woke", "anxious", "mystery", "lonely"))
        assertEquals(listOf("mind", "heart", "good", PharmacyGuide.MORE_GROUP_ID), groups.map { it.id })
        assertEquals(listOf("mystery"), groups.last().keys)
        assertEquals("My mind won't settle", groups.first().title)
    }

    @Test
    fun everyFeelingHasLabelHintAndOneDrawer() {
        val keys = PharmacyGuide.GROUPS.flatMap { it.keys }
        assertEquals(24, keys.size)
        assertEquals(24, keys.toSet().size)
        for (k in keys) {
            assertTrue(k, PharmacyGuide.LABELS.containsKey(k))
            assertTrue(k, PharmacyGuide.HINTS.containsKey(k))
        }
        assertEquals(listOf("woke", "hopeful", "bigday"), PharmacyGuide.suggestionsForHour(7))
        assertEquals(listOf("sleepless", "anxious", "homesick"), PharmacyGuide.suggestionsForHour(2))
    }

    @Test
    fun copyNeverLabelsOrCountsTheReader() {
        val habit = Regex(
            "\\b(usual|again|always|often|you seem|most visited|streak|every time|your blood)\\b",
            RegexOption.IGNORE_CASE
        )
        val lines = PharmacyGuide.LABELS.values + PharmacyGuide.HINTS.values +
            PharmacyGuide.GROUPS.flatMap { listOf(it.title, it.description) } +
            (0..23).map { PharmacyGuide.partOfDay(it) } +
            PharmacyGuide.GROUPS.flatMap { g -> g.keys.map { PharmacyGuide.checkInQuestion(it) } } +
            PharmacyGuide.hintFor("mystery")
        for (line in lines) assertFalse(line, habit.containsMatchIn(line))
        for (hint in PharmacyGuide.HINTS.values) assertTrue(hint, hint.startsWith("For "))
    }

    @Test
    fun goodDayFeelingsAreNotAskedIfTheyFeelLighter() {
        assertEquals("Feeling a little lighter?", PharmacyGuide.checkInQuestion("angry"))
        assertEquals("Feeling a little lighter?", PharmacyGuide.checkInQuestion("mystery"))
        for (k in listOf("woke", "grateful", "proud", "hopeful")) {
            assertFalse(k, PharmacyGuide.checkInQuestion(k).contains("lighter"))
        }
    }
}
