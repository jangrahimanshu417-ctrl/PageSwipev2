package com.pageswipe.app

import java.text.Normalizer
import java.util.Locale

/**
 * v2.9.0 dictionary: pure word logic (no Android types, unit-tested on the JVM).
 * Finds the word under a press, normalises it and lists the simple base forms to look up.
 */
internal object DictionaryWords {

    private fun isConnector(c: Char): Boolean =
        c == '\'' || c == '’' || c == 'ʼ' || c == '-' || c == '‐' || c == '‑'

    private fun isHyphen(c: Char): Boolean = c == '-' || c == '‐' || c == '‑'

    /** v3.5.2: a soft hyphen (U+00AD) is an invisible break point inside a word, never a real hyphen. */
    private const val SOFT_HYPHEN = '\u00AD'

    private fun isMark(c: Char): Boolean {
        val t = Character.getType(c)
        return t == Character.NON_SPACING_MARK.toInt() || t == Character.COMBINING_SPACING_MARK.toInt() ||
            t == Character.ENCLOSING_MARK.toInt()
    }

    /** v3.5.2: letters and the combining accents that belong to them ("cafe" + U+0301 is one word). */
    private fun isWordChar(c: Char): Boolean = c.isLetter() || isMark(c)

    /**
     * The word around [offset] in [text] as start (inclusive) until end (exclusive), or null when the offset
     * is not on a word. Letters make a word; an apostrophe or hyphen only joins letters on both sides
     * ("don't", "well-known"), so quotes and dashes around a word are left out.
     */
    fun wordRangeAt(text: String, offset: Int, joinHyphens: Boolean = true): IntRange? {
        if (text.isEmpty()) return null
        var i = offset.coerceIn(0, text.length)
        if (i == text.length || !isWordChar(text[i])) {
            if (i > 0 && isWordChar(text[i - 1])) i -= 1 else return null
        }
        fun joins(c: Char): Boolean = c == SOFT_HYPHEN || (isConnector(c) && (joinHyphens || !isHyphen(c)))
        var start = i
        while (start > 0) {
            val prev = text[start - 1]
            if (isWordChar(prev)) {
                start -= 1
            } else if (joins(prev) && start - 2 >= 0 && isWordChar(text[start - 2])) {
                start -= 2
            } else {
                break
            }
        }
        var end = i + 1
        while (end < text.length) {
            val next = text[end]
            if (isWordChar(next)) {
                end += 1
            } else if (joins(next) && end + 1 < text.length && isWordChar(text[end + 1])) {
                end += 2
            } else {
                break
            }
        }
        // A lone accent with no letter is not a word.
        for (k in start until end) {
            if (text[k].isLetter()) return start until end
        }
        return null
    }

    /**
     * Lower case, straight apostrophes and plain hyphens; quotes and dashes at the ends are dropped.
     * v3.5.2: accents are composed (NFC, as the dictionary stores them) and soft hyphens are dropped.
     */
    fun normalize(word: String): String {
        val composed = Normalizer.normalize(word.trim(), Normalizer.Form.NFC)
        val sb = StringBuilder(composed.length)
        for (c in composed) {
            when (c) {
                '’', 'ʼ', '‘' -> sb.append('\'')
                '‐', '‑' -> sb.append('-')
                SOFT_HYPHEN -> Unit
                else -> sb.append(c)
            }
        }
        return sb.toString().lowercase(Locale.ROOT).trim('\'', '-', ' ')
    }

    private fun isVowel(c: Char): Boolean = c == 'a' || c == 'e' || c == 'i' || c == 'o' || c == 'u'

    private fun endsDoubled(stem: String): Boolean =
        stem.length >= 3 && stem[stem.length - 1] == stem[stem.length - 2] && !isVowel(stem[stem.length - 1]) &&
            stem[stem.length - 1] != 's'

    /** Consonant-vowel-consonant ending ("hop", "nic"): the silent-e form ("hope", "nice") is the likelier base. */
    private fun prefersSilentE(stem: String): Boolean {
        if (stem.length <= 2) return true
        val c1 = stem[stem.length - 1]
        val c2 = stem[stem.length - 2]
        val c3 = stem[stem.length - 3]
        return !isVowel(c1) && c1 != 'w' && c1 != 'x' && c1 != 'y' && isVowel(c2) && !isVowel(c3)
    }

    /**
     * The word itself first, then simple base forms: possessives, plurals (-s, -es, -ies, -ves), past tense
     * (-ed, -ied, doubled consonant, silent e), -ing, comparatives (-er, -est, -ier, -iest), -ly and -ness.
     * Every candidate is distinct and at least two letters long.
     */
    fun lemmaCandidates(raw: String): List<String> {
        val w = normalize(raw)
        val out = LinkedHashSet<String>()
        if (w.isEmpty()) return emptyList()
        out.add(w)
        var base = w
        if (base.endsWith("'s") && base.length > 3) {
            base = base.dropLast(2)
            out.add(base)
        } else if (base.endsWith("s'") && base.length > 3) {
            base = base.dropLast(1)
            out.add(base)
        }
        val n = base.length
        fun add(s: String) {
            if (s.length >= 2) out.add(s)
        }
        fun addStem(stem: String) {
            if (endsDoubled(stem)) {
                add(stem)
                add(stem.dropLast(1))
                add(stem + "e")
            } else if (prefersSilentE(stem)) {
                add(stem + "e")
                add(stem)
            } else {
                add(stem)
                add(stem + "e")
            }
        }
        // Plurals and third person.
        if (n > 4 && base.endsWith("ies")) add(base.dropLast(3) + "y")
        if (n > 4 && base.endsWith("ves")) {
            add(base.dropLast(3) + "f")
            add(base.dropLast(3) + "fe")
        }
        if (n > 3 && base.endsWith("es")) {
            val stem = base.dropLast(2)
            if (stem.endsWith("s") || stem.endsWith("x") || stem.endsWith("z") || stem.endsWith("ch") || stem.endsWith("sh") || stem.endsWith("o")) {
                add(stem)
            }
        }
        if (n > 3 && base.endsWith("s") && !base.endsWith("ss") && !base.endsWith("us") && !base.endsWith("is")) {
            add(base.dropLast(1))
        }
        // Past tense.
        if (n > 4 && base.endsWith("ied")) add(base.dropLast(3) + "y")
        if (n > 3 && base.endsWith("ed")) addStem(base.dropLast(2))
        // -ing.
        if (n > 4 && base.endsWith("ying")) add(base.dropLast(4) + "ie")
        if (n > 4 && base.endsWith("ing")) addStem(base.dropLast(3))
        // Comparatives and superlatives.
        if (n > 4 && base.endsWith("iest")) add(base.dropLast(4) + "y")
        if (n > 3 && base.endsWith("ier")) add(base.dropLast(3) + "y")
        if (n > 4 && base.endsWith("est")) addStem(base.dropLast(3))
        if (n > 3 && base.endsWith("er")) addStem(base.dropLast(2))
        // Adverbs and -ness.
        if (n > 5 && base.endsWith("ically")) add(base.dropLast(4))
        if (n > 4 && base.endsWith("ily")) add(base.dropLast(3) + "y")
        if (n > 4 && base.endsWith("bly")) add(base.dropLast(1) + "e")
        if (n > 3 && base.endsWith("ly")) add(base.dropLast(2))
        if (n > 5 && base.endsWith("iness")) add(base.dropLast(5) + "y")
        if (n > 5 && base.endsWith("ness")) add(base.dropLast(4))
        return out.toList()
    }

    /**
     * Everything to try for a pressed word, best first: the whole word, a hyphenated word as two words,
     * then base forms of the whole word and of the hyphen-free [part] under the finger.
     */
    fun lookupCandidates(word: String, part: String = word): List<String> {
        val whole = normalize(word)
        val out = LinkedHashSet<String>()
        if (whole.isNotEmpty()) {
            out.add(whole)
            if (whole.contains('-')) out.add(whole.replace('-', ' '))
            out.addAll(lemmaCandidates(whole))
        }
        val p = normalize(part)
        if (p.isNotEmpty() && p != whole) out.addAll(lemmaCandidates(p))
        return out.toList()
    }
}
