package com.pageswipe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v2.9.0 dictionary: word under a press and base-form candidates. Pure logic only. */
class DictionaryWordsTest {

    private val line = "He said, “don’t go—the well-known road.”"

    private fun wordAt(offset: Int, joinHyphens: Boolean = true): String? {
        val r = DictionaryWords.wordRangeAt(line, offset, joinHyphens) ?: return null
        return line.substring(r.first, r.last + 1)
    }

    @Test
    fun pressPicksTheWholeWord() {
        assertEquals("He", wordAt(0))
        assertEquals("said", wordAt(3))
        assertEquals("don’t", wordAt(11))
        assertEquals("don’t", wordAt(13))
        assertEquals("go", wordAt(16))
        assertEquals("go", wordAt(18))
        assertEquals("the", wordAt(19))
        assertEquals("the", wordAt(20))
        assertEquals("road", wordAt(36))
    }

    @Test
    fun caretJustAfterAWordStillPicksIt() {
        // Offset 15 is the space after "don’t" (getOffsetForPosition on the right half of the "t").
        assertEquals("don’t", wordAt(15))
    }

    @Test
    fun quotesSpacesAndEndsAreNotWords() {
        assertNull(wordAt(9))
        assertNull(DictionaryWords.wordRangeAt("", 0))
        assertNull(DictionaryWords.wordRangeAt("  — 42 ", 3))
        assertEquals("road", wordAt(line.length - 2))
    }

    @Test
    fun hyphenatedWordsAndTheirParts() {
        assertEquals("well-known", wordAt(25))
        assertEquals("well-known", wordAt(31))
        assertEquals("well", wordAt(25, joinHyphens = false))
        assertEquals("known", wordAt(31, joinHyphens = false))
        assertEquals(listOf("well-known", "well known", "known"), DictionaryWords.lookupCandidates("well-known", "known"))
    }

    @Test
    fun combiningAccentsAndSoftHyphensStayInsideTheWord() {
        val decomposed = "a cafe\u0301 here"
        val r = DictionaryWords.wordRangeAt(decomposed, 6)
        assertEquals("cafe\u0301", r?.let { decomposed.substring(it.first, it.last + 1) })
        assertEquals("café", DictionaryWords.normalize("Cafe\u0301"))
        val soft = "a beau\u00ADtiful day"
        val s = DictionaryWords.wordRangeAt(soft, 8, joinHyphens = false)
        assertEquals("beau\u00ADtiful", s?.let { soft.substring(it.first, it.last + 1) })
        assertEquals("beautiful", DictionaryWords.normalize("beau\u00ADtiful"))
        assertNull(DictionaryWords.wordRangeAt(" \u0301 ", 1))
    }

    @Test
    fun normalizeLowersAndStraightensApostrophes() {
        assertEquals("don't", DictionaryWords.normalize("Don’t"))
        assertEquals("ephemeral", DictionaryWords.normalize("  Ephemeral "))
        assertEquals("well-known", DictionaryWords.normalize("well‐known"))
        assertEquals("tis", DictionaryWords.normalize("’Tis"))
    }

    private fun assertBefore(word: String, expected: String, wrong: String? = null) {
        val c = DictionaryWords.lemmaCandidates(word)
        assertEquals(word.lowercase(), c.first())
        assertTrue("$expected in $c", c.contains(expected))
        if (wrong != null && c.contains(wrong)) {
            assertTrue("$expected before $wrong in $c", c.indexOf(expected) < c.indexOf(wrong))
        }
    }

    @Test
    fun pluralsAndPossessives() {
        assertBefore("Cities", "city")
        assertBefore("wolves", "wolf")
        assertBefore("knives", "knife")
        assertBefore("boxes", "box")
        assertBefore("watches", "watch")
        assertBefore("cats", "cat")
        assertEquals(listOf("glass"), DictionaryWords.lemmaCandidates("glass"))
        assertEquals(listOf("basis"), DictionaryWords.lemmaCandidates("basis"))
        assertEquals(listOf("john's", "john"), DictionaryWords.lemmaCandidates("John’s"))
        assertEquals(listOf("dogs", "dog"), DictionaryWords.lemmaCandidates("dogs'"))
    }

    @Test
    fun pastTenseAndIng() {
        assertBefore("carried", "carry")
        assertBefore("hoped", "hope", wrong = "hop")
        assertBefore("stopped", "stop", wrong = "stoppe")
        assertBefore("walked", "walk", wrong = "walke")
        assertBefore("running", "run", wrong = "runne")
        assertBefore("making", "make", wrong = "mak")
        assertBefore("dying", "die", wrong = "dye")
        assertBefore("travelled", "travel")
    }

    @Test
    fun comparativesAdverbsAndNess() {
        assertBefore("happiest", "happy")
        assertBefore("happier", "happy")
        assertBefore("bigger", "big")
        assertBefore("nicer", "nice", wrong = "nic")
        assertBefore("faster", "fast")
        assertBefore("happily", "happy")
        assertBefore("basically", "basic")
        assertBefore("comfortably", "comfortable")
        assertBefore("quickly", "quick")
        assertBefore("kindness", "kind")
        assertBefore("happiness", "happy")
    }

    @Test
    fun candidatesAreDistinctAndNeverTooShort() {
        for (w in listOf("a", "I", "is", "us", "being", "used", "ladies", "agreed", "seeing")) {
            val c = DictionaryWords.lemmaCandidates(w)
            assertEquals(c.size, c.toSet().size)
            assertTrue(c.drop(1).all { it.length >= 2 })
        }
        assertEquals(listOf("a"), DictionaryWords.lemmaCandidates("A"))
        assertTrue(DictionaryWords.lemmaCandidates("").isEmpty())
    }
}
