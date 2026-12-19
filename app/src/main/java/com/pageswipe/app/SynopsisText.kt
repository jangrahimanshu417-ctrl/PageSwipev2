package com.pageswipe.app

/**
 * v2.9.1 synopsis enrichment: pure text rules (no Android, no org.json) so they can be unit-tested.
 *
 * - [isGeneric] decides whether a book's current "story" is a real blurb or a placeholder
 *   (an Open Library first sentence, the app's own templates, a subject list, catalogue junk…).
 * - [cleanHtml] / [cleanOpenLibrary] turn online descriptions into plain prose.
 * - [composeSynopsis] rebuilds the Premise / Pacing & Vibe / Best Fit text from a real blurb using only
 *   words found in that blurb (and the book's own subjects), never invented facts.
 */
object SynopsisText {
    const val PREMISE_MARKER = "Premise (Spoiler-Free):"
    private const val PACING_MARKER = "Pacing & Vibe:"
    private const val FIT_MARKER = "Best Fit:"

    /** Below this a story is treated as a placeholder. */
    const val MIN_REAL_CHARS = 140

    /** A fetched description must be at least this long to replace anything. */
    const val MIN_FETCHED_CHARS = MIN_REAL_CHARS

    const val MAX_CHARS = 900

    private val WS = Regex("""\s+""")
    private val NON_ALNUM = Regex("""[^\p{L}\p{N}]+""")
    private val TAG = Regex("""<[^>]*>""")
    private val HTML_TAG_TEST = Regex("""<\s*/?\s*[a-zA-Z][a-zA-Z0-9]*(\s[^>]*)?/?>""")
    private val NUMERIC_ENTITY = Regex("""&#(\d{1,7});""")
    private val HEX_ENTITY = Regex("""&#[xX]([0-9a-fA-F]{1,6});""")
    private val MD_LINK = Regex("""\[([^\]]*)\]\(([^)]*)\)""")
    private val MD_REF_LINK = Regex("""\[([^\]]*)\]\[[^\]]*\]""")
    private val MD_REF_DEF = Regex("""(?m)^\s*\[[^\]]+\]:\s*\S+.*$""")
    private val SOURCE_NOTE = Regex("""\(\s*\[?\s*source\s*\]?[^)]*\)""", RegexOption.IGNORE_CASE)
    private val URL = Regex("""https?://\S+""")
    private val SENTENCE_SPLIT = Regex("""(?<=[.!?])\s+""")
    private val TEMPLATE_PAGE_LINE = Regex("""^.{1,200}\sby\s.{1,120}\sis an?\s\d+-page\s.+\.$""")

    // "&amp;" is decoded last so an escaped entity ("&amp;lt;") stays literal text instead of being decoded twice.
    private val SYMBOL_ENTITIES = listOf(
        "&nbsp;" to " ", "&quot;" to "\"", "&apos;" to "'",
        "&lt;" to "<", "&gt;" to ">", "&mdash;" to "—", "&ndash;" to "–", "&hellip;" to "…",
        "&rsquo;" to "’", "&lsquo;" to "‘", "&rdquo;" to "”", "&ldquo;" to "“",
        "&copy;" to "©", "&reg;" to "®", "&trade;" to "™", "&bull;" to "•", "&middot;" to "·",
        "&laquo;" to "«", "&raquo;" to "»", "&ensp;" to " ", "&emsp;" to " ", "&thinsp;" to " ", "&shy;" to ""
    )

    /** Letter entities are case-sensitive ("&Eacute;" is É, "&eacute;" is é). */
    private val LETTER_ENTITIES = listOf(
        "&eacute;" to "é", "&Eacute;" to "É", "&egrave;" to "è", "&Egrave;" to "È", "&aacute;" to "á",
        "&Aacute;" to "Á", "&agrave;" to "à", "&iacute;" to "í", "&oacute;" to "ó", "&uacute;" to "ú",
        "&ouml;" to "ö", "&Ouml;" to "Ö", "&uuml;" to "ü", "&Uuml;" to "Ü", "&auml;" to "ä", "&Auml;" to "Ä",
        "&ntilde;" to "ñ", "&ccedil;" to "ç", "&szlig;" to "ß", "&ecirc;" to "ê", "&ocirc;" to "ô"
    )

    private val BLOCK_TAG = Regex("""(?i)<\s*/?\s*(p|div|li|ul|ol|h[1-6]|blockquote|tr|td)(\s[^>]*)?/?>""")

    /** Phrases the app itself writes into placeholder stories (enrichSynopsis inputs and import paths). */
    private val TEMPLATE_PHRASES = listOf(
        "imported from your personal reading library",
        "added via bulk library import",
        "indexed on open library",
        "found for your reading dna",
        "open library files this book under",
        "saved from the book pharmacy",
        "balanced, steady pacing",
        "fast, hook-driven momentum",
        "deliberate, atmospheric slow-burn pacing",
        "pick it up for",
        "sourced from live multi-catalog search"
    )

    /** Catalogue junk that never belongs in a reader-facing blurb. */
    private val JUNK_MARKERS = listOf(
        "----", "contained in:", "see also", "([source]", "[source]", "back cover", "table of contents",
        "includes bibliographical references", "includes index", "provided by publisher", "{{", "}}"
    )

    // ------------------------------------------------------------------ keys

    fun normalise(raw: String): String =
        raw.lowercase().replace(NON_ALNUM, " ").replace(WS, " ").trim()

    /** Title without a subtitle or series bracket: "Dune (Dune #1): Deluxe" → "dune". */
    fun coreTitle(title: String): String =
        normalise(title.substringBefore(" (").substringBefore(":").substringBefore(" - ").ifBlank { title })

    fun surname(author: String): String {
        val parts = normalise(author).split(' ').filter { it.isNotEmpty() }
        return parts.lastOrNull().orEmpty()
    }

    fun bookKey(title: String, author: String): String = coreTitle(title) + "|" + surname(author)

    /** Authors the app fills in when the real one is unknown. */
    fun isPlaceholderAuthor(author: String): Boolean {
        val a = normalise(author)
        return a.isEmpty() || a == "various authors" || a == "imported author" || a == "personal library" ||
            a == "unknown author" || a == "unknown"
    }

    fun cleanIsbn(raw: String): String = raw.filter { it.isDigit() || it == 'X' || it == 'x' }.uppercase()
        .takeIf { it.length == 10 || it.length == 13 }.orEmpty()

    // ------------------------------------------------------------------ reading the stored synopsis

    fun premiseOf(synopsis: String): String {
        if (!synopsis.contains(PREMISE_MARKER)) return synopsis.trim()
        val p = synopsis.substringAfter(PREMISE_MARKER).substringBefore(PACING_MARKER).substringBefore(FIT_MARKER).trim()
        return p.ifBlank { synopsis.trim() }
    }

    /** The quoted line of an `"…" — Opening line` hook; "" for other hooks. */
    fun openingLineOf(openingHook: String): String {
        val h = openingHook.trim()
        if (!h.endsWith("Opening line")) return ""
        return h.substringBeforeLast("—").trim().trim('"', '“', '”', ' ').trim()
    }

    /** Subjects the app wrote into a placeholder ("Open Library files this book under a, b, c."). */
    fun subjectsFromPlaceholder(synopsis: String): List<String> {
        val p = premiseOf(synopsis)
        val marker = "files this book under "
        val idx = p.indexOf(marker, ignoreCase = true)
        if (idx < 0) return emptyList()
        return p.substring(idx + marker.length).trimEnd('.', ' ')
            .split(',')
            .map { it.trim() }
            .filter { it.length in 3..40 }
            .take(6)
    }

    // ------------------------------------------------------------------ the detector

    fun hasJunk(text: String): Boolean {
        val lower = text.lowercase()
        if (JUNK_MARKERS.any { lower.contains(it) }) return true
        if (HTML_TAG_TEST.containsMatchIn(text)) return true
        if (URL.containsMatchIn(text)) return true
        return false
    }

    fun isTemplate(text: String): Boolean {
        val lower = text.lowercase().trim()
        if (TEMPLATE_PHRASES.any { lower.contains(it) }) return true
        if (TEMPLATE_PAGE_LINE.matches(lower)) return true
        return false
    }

    /** "Fiction, Murder, Kansas -- Holcomb, True crime" reads like a subject list, not a blurb. */
    fun isSubjectList(text: String): Boolean {
        val t = text.trim().trimEnd('.')
        if (t.isEmpty()) return false
        val parts = t.split(',', ';', '•').map { it.trim() }.filter { it.isNotEmpty() }
        val dashes = Regex("""\s--\s""").findAll(t).count()
        if (dashes >= 2) return true
        if (parts.size < 4) return false
        val avg = parts.sumOf { it.length }.toDouble() / parts.size
        val sentenceEnds = t.count { it == '.' || it == '!' || it == '?' }
        return avg < 22.0 && sentenceEnds <= 1
    }

    /**
     * True when [synopsis] should be replaced by a real blurb: blank, short, the book's first sentence,
     * one of the app's own templates, a subject list, or catalogue junk.
     */
    fun isGeneric(synopsis: String, openingHook: String = ""): Boolean {
        val premise = premiseOf(synopsis).trim().trim('"', '“', '”').trim()
        if (premise.isBlank()) return true
        if (premise.length < MIN_REAL_CHARS) return true
        if (isTemplate(premise)) return true
        if (hasJunk(premise)) return true
        if (isSubjectList(premise)) return true
        val opening = normalise(openingLineOf(openingHook))
        if (opening.length >= 20) {
            val p = normalise(premise)
            val probe = opening.take(60)
            if (p == opening || p.startsWith(probe)) return true
        }
        return false
    }

    // ------------------------------------------------------------------ cleaning online text

    fun decodeEntities(raw: String): String {
        if (raw.indexOf('&') < 0) return raw
        var t = raw
        for ((k, v) in SYMBOL_ENTITIES) t = t.replace(k, v, ignoreCase = true)
        for ((k, v) in LETTER_ENTITIES) t = t.replace(k, v)
        t = NUMERIC_ENTITY.replace(t) { m -> codePointText(m.groupValues[1].toIntOrNull()) }
        t = HEX_ENTITY.replace(t) { m -> codePointText(m.groupValues[1].toIntOrNull(16)) }
        return t.replace("&amp;", "&", ignoreCase = true)
    }

    private fun codePointText(code: Int?): String {
        if (code == null || code < 32 || !Character.isValidCodePoint(code)) return " "
        // A lone surrogate is not a character and would render as a broken glyph.
        if (code in 0xD800..0xDFFF) return " "
        return StringBuilder().appendCodePoint(code).toString()
    }

    /**
     * At most [maxChars] chars of [text] without splitting a surrogate pair (an emoji or a rare letter)
     * or leaving a dangling zero-width joiner from an emoji sequence.
     */
    fun safeTake(text: String, maxChars: Int): String {
        if (maxChars <= 0) return ""
        if (text.length <= maxChars) return text
        var end = maxChars
        if (Character.isHighSurrogate(text[end - 1]) && Character.isLowSurrogate(text[end])) end -= 1
        while (end > 0 && text[end - 1] == '\u200D') end -= 1
        return text.substring(0, end)
    }

    /** Google Books descriptions are simple HTML (p, br, b, i) with entities. */
    fun cleanHtml(raw: String): String {
        if (raw.isBlank()) return ""
        val noTags = raw
            .replace(Regex("""(?i)<\s*br\s*/?>"""), " ")
            .replace(BLOCK_TAG, " ")
            .replace(TAG, "")
        return decodeEntities(noTags).replace(WS, " ").trim()
    }

    /** Open Library descriptions are Markdown-ish and may carry "----" appendices, links and source notes. */
    fun cleanOpenLibrary(raw: String): String {
        if (raw.isBlank()) return ""
        var t = raw.replace("\r\n", "\n")
        t = t.split(Regex("""\n\s*-{3,}""")).first()
        t = t.substringBefore("----")
        for (cut in listOf("also contained in:", "contained in:", "see also:")) {
            val i = t.indexOf(cut, ignoreCase = true)
            if (i >= 0) {
                t = t.substring(0, i)
                break
            }
        }
        t = MD_REF_DEF.replace(t, "")
        t = SOURCE_NOTE.replace(t, "")
        t = MD_LINK.replace(t) { m -> m.groupValues[1] }
        t = MD_REF_LINK.replace(t) { m -> m.groupValues[1] }
        t = URL.replace(t, "")
        t = t.replace("**", "").replace("__", "")
        return cleanHtml(t)
    }

    /** Cuts at the last full sentence within [maxChars]; a single over-long sentence is cut at a word. */
    fun trimToSentence(text: String, maxChars: Int = MAX_CHARS): String {
        val t = text.replace(WS, " ").trim()
        if (t.length <= maxChars) return t
        val sentences = t.split(SENTENCE_SPLIT)
        val sb = StringBuilder()
        for (s in sentences) {
            val next = if (sb.isEmpty()) s else " $s"
            if (sb.length + next.length > maxChars) break
            sb.append(next)
        }
        if (sb.length >= maxChars / 3) return sb.toString().trim()
        val cut = safeTake(t, maxChars)
        val space = cut.lastIndexOf(' ')
        return (if (space > maxChars / 2) cut.take(space) else cut).trimEnd(',', ';', ':', ' ') + "…"
    }

    /** A cleaned online description good enough to replace a placeholder. */
    fun isSensible(text: String, openingHook: String = ""): Boolean {
        val t = text.trim()
        if (t.length < MIN_FETCHED_CHARS) return false
        if (hasJunk(t) || isTemplate(t) || isSubjectList(t)) return false
        val words = t.split(' ').count { it.isNotBlank() }
        if (words < 18) return false
        val opening = normalise(openingLineOf(openingHook))
        if (opening.length >= 20 && normalise(t).startsWith(opening.take(60))) return false
        return true
    }

    // ------------------------------------------------------------------ matching online results

    fun titlesMatch(wanted: String, found: String): Boolean {
        val a = coreTitle(wanted)
        val b = coreTitle(found)
        if (a.isEmpty() || b.isEmpty()) return false
        if (a == b) return true
        val fullB = normalise(found)
        if (a.length >= 6 && (fullB.startsWith("$a ") || fullB == a)) return true
        val fullA = normalise(wanted)
        return b.length >= 6 && fullA.startsWith("$b ")
    }

    fun authorsMatch(wanted: String, found: List<String>): Boolean {
        if (isPlaceholderAuthor(wanted)) return true
        val s = surname(wanted)
        if (s.isEmpty()) return true
        return found.any { f -> normalise(f).split(' ').contains(s) }
    }

    /** Wikipedia: never a disambiguation page, and it must be about this book. */
    fun wikipediaAcceptable(type: String, extract: String, author: String): Boolean {
        if (type.equals("disambiguation", ignoreCase = true)) return false
        val lower = extract.lowercase()
        if (lower.contains("may refer to")) return false
        val s = surname(author)
        val mentionsAuthor = s.length >= 3 && !isPlaceholderAuthor(author) && normalise(extract).split(' ').contains(s)
        val mentionsBook = listOf("novel", "book", "memoir", "non-fiction", "nonfiction", "novella", "short story collection")
            .any { lower.contains(it) }
        return mentionsAuthor || (mentionsBook && isPlaceholderAuthor(author))
    }

    // ------------------------------------------------------------------ honest "Pacing & vibe" / "Best fit"

    private val THEMES: List<Pair<Regex, String>> = listOf(
        Regex("""\btrue crime\b|\bnon-?fiction novel\b""") to "true crime",
        Regex("""\bmurder(s|ed|er|ers)?\b|\bkiller\b|\bhomicide\b""") to "murder",
        Regex("""\bdetective\b|\binvestigat\w*""") to "investigation",
        Regex("""\bthriller\b""") to "suspense",
        Regex("""\bmyster(y|ies)\b""") to "mystery",
        Regex("""\bmemoir\b|\bautobiograph\w*""") to "memoir",
        Regex("""\bbiography\b""") to "biography",
        Regex("""\bromance\b|\blove story\b|\bfalls? in love\b""") to "romance",
        Regex("""\bfantasy\b|\bmagic(al)?\b|\bwizard\w*|\bsorcer\w*|\bdragons?\b""") to "fantasy",
        Regex("""\bscience fiction\b|\bsci-fi\b|\bspaceship\b|\bstarship\b|\bgalax(y|ies)\b|\binterstellar\b|\baliens?\b""") to "science fiction",
        Regex("""\bdystopi\w*""") to "dystopia",
        Regex("""\bworld war\b|\bwartime\b|\bsoldiers?\b|\bthe war\b""") to "war",
        Regex("""\bhistorical\b|\b(18|19)th century\b|\bnineteenth century\b|\bvictorian\b|\bmedieval\b""") to "history",
        Regex("""\bfamil(y|ies)\b""") to "family",
        Regex("""\bfriendship\b""") to "friendship",
        Regex("""\bgrief\b|\bmourning\b""") to "grief",
        Regex("""\bcoming[- ]of[- ]age\b|\bgrowing up\b""") to "coming of age",
        Regex("""\bsmall[- ]town\b""") to "small-town life",
        Regex("""\bhorror\b|\bhaunted\b|\bghosts?\b""") to "horror",
        Regex("""\bpsycholog\w*""") to "psychology",
        Regex("""\bhabits?\b|\bproductivity\b|\bself-help\b""") to "self-improvement",
        Regex("""\bbusiness\b|\bleadership\b|\bentrepreneur\w*""") to "business & leadership",
        Regex("""\bhumou?r\b|\bfunny\b|\bhilarious\b""") to "humour",
        Regex("""\bphilosoph\w*""") to "philosophy",
        Regex("""\bsurviv(al|e|es|ing)\b""") to "survival",
        Regex("""\bheist\b""") to "a heist",
        Regex("""\bpolitic\w*""") to "politics",
        Regex("""\bjustice\b|\btrial\b|\bcourtroom\b|\blawyers?\b""") to "justice",
        Regex("""\bcapital punishment\b|\bdeath row\b|\bexecution\b""") to "capital punishment",
        Regex("""\bwilderness\b|\bnature\b""") to "nature",
        Regex("""\badventure\b|\bquest\b""") to "adventure",
        Regex("""\bsecrets?\b""") to "secrets"
    )

    /** Up to [limit] theme words that appear in [text], in the order they first appear. */
    fun themeWords(text: String, limit: Int = 3): List<String> {
        val lower = text.lowercase()
        val hits = ArrayList<Pair<Int, String>>()
        for ((re, label) in THEMES) {
            val m = re.find(lower) ?: continue
            if (hits.none { it.second == label }) hits.add(m.range.first to label)
        }
        return hits.sortedBy { it.first }.map { it.second }.distinct().take(limit)
    }

    private val VAGUE_PACING = setOf("", "engaging", "steady, engaging", "classic")

    private fun joinWords(words: List<String>): String = when (words.size) {
        0 -> ""
        1 -> words[0]
        2 -> words[0] + " and " + words[1]
        else -> words.dropLast(1).joinToString(", ") + " and " + words.last()
    }

    /**
     * Rebuilds the stored synopsis around a real blurb. "Pacing & Vibe" states the length (and the app's pace
     * label when it says something) plus the themes the blurb itself names; "Best Fit" appears only when the
     * blurb names a theme.
     */
    fun composeSynopsis(premise: String, pages: Int, pacingLabel: String, subjects: List<String> = emptyList()): String {
        val clean = premise.trim()
        val themes = themeWords(clean + " " + subjects.joinToString(" "))
        val parts = ArrayList<String>()
        val label = pacingLabel.trim()
        if (label.lowercase() !in VAGUE_PACING) parts.add(label)
        if (pages in 40..3000) {
            val hours = (pages / 45).coerceAtLeast(1)
            parts.add("about $pages pages (~$hours ${if (hours == 1) "hour" else "hours"} of reading)")
        }
        val lengthLine = parts.joinToString(" · ").replaceFirstChar { it.uppercase() }
        val themeLine = if (themes.isNotEmpty()) "The description centres on ${joinWords(themes)}." else ""
        val pace = listOf(if (lengthLine.isNotEmpty()) "$lengthLine." else "", themeLine)
            .filter { it.isNotEmpty() }
            .joinToString(" ")
        val fit = if (themes.isNotEmpty()) "Readers drawn to ${joinWords(themes.take(2))}." else ""
        val sb = StringBuilder()
        sb.append(PREMISE_MARKER).append(' ').append(clean)
        if (pace.isNotEmpty()) sb.append("\n\n").append(PACING_MARKER).append(' ').append(pace)
        if (fit.isNotEmpty()) sb.append("\n\n").append(FIT_MARKER).append(' ').append(fit)
        return sb.toString()
    }
}
