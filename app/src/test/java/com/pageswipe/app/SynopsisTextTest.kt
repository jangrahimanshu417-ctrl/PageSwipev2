package com.pageswipe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** v2.9.1 synopsis enrichment: the generic-synopsis detector and the text clean-up. Pure logic only. */
class SynopsisTextTest {

    private val firstSentence = "However, the last seven years have been years of droughtless beneficence."

    private val realBlurb = "On November 15, 1959, four members of the Clutter family were killed in their farmhouse in Holcomb, Kansas. " +
        "Truman Capote reconstructs the crime, the investigation that followed and the lives of the two young men who were caught, " +
        "drawing a portrait of a quiet farming community changed forever."

    @Test
    fun firstSentenceAndShortTextAreGeneric() {
        assertTrue(SynopsisText.isGeneric(firstSentence))
        assertTrue(SynopsisText.isGeneric(""))
        assertTrue(SynopsisText.isGeneric("Premise (Spoiler-Free): $firstSentence\n\nPacing & Vibe: x\n\nBest Fit: y"))
    }

    @Test
    fun realBlurbIsNotGeneric() {
        assertFalse(SynopsisText.isGeneric(realBlurb))
        assertFalse(SynopsisText.isGeneric("Premise (Spoiler-Free): $realBlurb\n\nPacing & Vibe: x\n\nBest Fit: y"))
        assertFalse(SynopsisText.isGeneric(realBlurb, "\"$firstSentence\" — Opening line"))
    }

    @Test
    fun storyThatRepeatsTheOpeningLineIsGeneric() {
        val hook = "\"On November 15, 1959, four members of the Clutter family were killed in their farmhouse in Holcomb, Kansas.\" — Opening line"
        assertTrue(SynopsisText.isGeneric(realBlurb, hook))
    }

    @Test
    fun appTemplatesSubjectListsAndJunkAreGeneric() {
        val imported = "Premise (Spoiler-Free): In Cold Blood by Truman Capote, imported from your personal reading library.\n\n" +
            "Pacing & Vibe: Balanced, steady pacing (310 pages) pairing clear forward momentum with fiction depth.\n\n" +
            "Best Fit: Pick it up for strong characters."
        assertTrue(SynopsisText.isGeneric(imported))
        val subjects = "Fiction, Crime, Murder, Kansas, Holcomb, True crime, Capital punishment, Criminals, Biography, " +
            "United States, History, Mass murder, Farm life, Rural families"
        assertTrue(SynopsisText.isSubjectList(subjects))
        assertTrue(SynopsisText.isGeneric(subjects))
        val junk = "$realBlurb\n\n----------\nContained in: [Novels](https://openlibrary.org/works/OL1W)"
        assertTrue(SynopsisText.isGeneric(junk))
    }

    @Test
    fun googleHtmlIsCleaned() {
        assertEquals(
            "Hello & welcome to the town’s fair.",
            SynopsisText.cleanHtml("<p>Hello &amp; welcome<br>to the <b>town</b>&#8217;s fair.</p>")
        )
    }

    @Test
    fun entitiesAreDecodedOnceAndCaseSensitively() {
        assertEquals("Use &lt;b&gt; for bold", SynopsisText.decodeEntities("Use &amp;lt;b&amp;gt; for bold"))
        assertEquals("Fish & chips", SynopsisText.decodeEntities("Fish &AMP; chips"))
        assertEquals("École and école", SynopsisText.decodeEntities("&Eacute;cole and &eacute;cole"))
        assertEquals("a b", SynopsisText.decodeEntities("a&#55357;b").replace("  ", " "))
    }

    @Test
    fun blockTagsKeepWordsApart() {
        assertEquals("One Two Three", SynopsisText.cleanHtml("<ul><li>One</li><li>Two</li></ul><div>Three</div>"))
    }

    @Test
    fun cutsNeverSplitAnEmoji() {
        val text = "ab" + "\uD83D\uDE00" + "cd"
        assertEquals("ab", SynopsisText.safeTake(text, 3))
        assertEquals("ab\uD83D\uDE00", SynopsisText.safeTake(text, 4))
        assertEquals("ab", SynopsisText.safeTake("ab\u200Dcd", 3))
        val long = "x".repeat(99) + "\uD83D\uDE00" + "y".repeat(20)
        val trimmed = SynopsisText.trimToSentence(long, 100)
        assertFalse(trimmed.any { Character.isSurrogate(it) })
        assertTrue(trimmed.endsWith("…"))
    }

    @Test
    fun openLibraryAppendicesAndLinksAreStripped() {
        assertEquals(
            "A story of a town.",
            SynopsisText.cleanOpenLibrary("A story of a town.\n\n----------\nAlso contained in:\n[Collected](https://openlibrary.org/works/OL1W)")
        )
        assertEquals(
            "Hello world",
            SynopsisText.cleanOpenLibrary("Hello [world](https://x.y) ([source][1])\n\n[1]: https://example.com")
        )
    }

    @Test
    fun trimStopsAtASentence() {
        val text = "Alpha beta gamma delta epsilon. Zeta eta theta iota kappa. Lambda mu nu xi omicron pi."
        assertEquals("Alpha beta gamma delta epsilon. Zeta eta theta iota kappa.", SynopsisText.trimToSentence(text, 60))
    }

    @Test
    fun composedTextUsesOnlyTheBlurbsOwnThemes() {
        assertEquals(
            listOf("small-town life", "family", "murder"),
            SynopsisText.themeWords("In the small town of Holcomb, Kansas, four members of the Clutter family were murdered.")
        )
        assertEquals("Premise (Spoiler-Free): Plain words only here.", SynopsisText.composeSynopsis("Plain words only here.", 0, "Engaging"))
        val composed = SynopsisText.composeSynopsis(realBlurb, 343, "Engaging")
        assertEquals(realBlurb, SynopsisText.premiseOf(composed))
        assertTrue(composed.contains("Pacing & Vibe: About 343 pages (~7 hours of reading)."))
        assertTrue(composed.contains("Best Fit: Readers drawn to family and investigation."))
        assertFalse(composed.contains("Balanced, steady pacing"))
        assertFalse(SynopsisText.isGeneric(composed))
    }

    @Test
    fun keysAndMatching() {
        assertEquals("in cold blood|capote", SynopsisText.bookKey("In Cold Blood: A True Account", "Truman Capote"))
        assertTrue(SynopsisText.titlesMatch("In Cold Blood", "In Cold Blood: A True Account of a Multiple Murder and Its Consequences"))
        assertTrue(SynopsisText.authorsMatch("Truman Capote", listOf("Truman Capote")))
        assertFalse(SynopsisText.authorsMatch("Truman Capote", listOf("Somebody Else")))
        assertFalse(SynopsisText.wikipediaAcceptable("disambiguation", "In Cold Blood may refer to a book by Truman Capote.", "Truman Capote"))
        assertTrue(
            SynopsisText.wikipediaAcceptable(
                "standard",
                "In Cold Blood is a non-fiction novel by American author Truman Capote, first published in 1966.",
                "Truman Capote"
            )
        )
    }
}
