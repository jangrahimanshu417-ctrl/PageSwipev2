package com.pageswipe.app

import android.content.Context
import android.os.Build
import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** One story written on the phone for the Book Pharmacy. */
internal class FreshStory(val title: String, val paragraphs: List<String>, val take: String, val tryThis: String)

/**
 * "Written fresh for you": Book Pharmacy stories written on the phone by Android's built-in AI
 * (AICore / Gemini Nano through the ML Kit GenAI Prompt API). Nothing leaves the device.
 *
 * v3.0.0 ships WITHOUT the ML Kit library: the current com.google.mlkit:genai-prompt (1.0.0-beta5) needs
 * Kotlin 2.3+, and beta3/beta4 need kotlinx-coroutines 1.11+, while this project builds with Kotlin 2.0.21 and
 * coroutines 1.9.0 (details in v300/fresh_REPORT.md). Until then [NanoEngine] reports UNAVAILABLE, so
 * [isAvailable] is false and [write] returns null. The prompt, parsing and safety checks below are complete,
 * so enabling it later only means replacing [NanoEngine].
 *
 * Call [write] only while the Pharmacy screen is visible: AICore blocks background use.
 */
internal object FreshStories {
    private const val TIMEOUT_MS = 25_000L
    private const val BUSY_BACKOFF_MS = 1_500L
    private const val RECHECK_MS = 30_000L
    private const val TEMPERATURE = 0.9f
    private const val TOP_K = 40
    private const val MAX_OUTPUT_TOKENS = 700
    private const val MIN_WORDS = 150
    private const val MAX_WORDS = 450

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    // null = not checked yet. AVAILABLE and UNAVAILABLE are final for the process; download states are re-checked.
    @Volatile private var finalAnswer: Boolean? = null
    @Volatile private var lastCheckAt: Long = 0L
    @Volatile private var lastCheckResult: Boolean = false
    @Volatile private var downloadStarted: Boolean = false

    /** Fast and cached: true only when Gemini Nano is downloaded and ready on this phone. */
    suspend fun isAvailable(context: Context): Boolean {
        finalAnswer?.let { return it }
        if (Build.VERSION.SDK_INT < 26) {
            finalAnswer = false
            return false
        }
        val now = SystemClock.elapsedRealtime()
        if (lastCheckAt != 0L && now - lastCheckAt < RECHECK_MS) return lastCheckResult
        val status = try {
            NanoEngine.status(context.applicationContext)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            NanoEngine.UNAVAILABLE
        }
        lastCheckAt = now
        return when (status) {
            NanoEngine.AVAILABLE -> {
                finalAnswer = true
                true
            }
            NanoEngine.DOWNLOADABLE, NanoEngine.DOWNLOADING -> {
                lastCheckResult = false
                false
            }
            else -> {
                finalAnswer = false
                false
            }
        }
    }

    /** Fire-and-forget: starts the one-time model download when the phone supports it. Safe anywhere, never throws. */
    fun prepare(context: Context) {
        try {
            if (Build.VERSION.SDK_INT < 26 || finalAnswer != null || downloadStarted) return
            val app = context.applicationContext ?: return
            scope.launch { warmUp(app) }
        } catch (t: Throwable) {
            // Never let a warm-up break the screen.
        }
    }

    private suspend fun warmUp(app: Context) {
        try {
            val status = NanoEngine.status(app)
            if (status == NanoEngine.AVAILABLE) {
                finalAnswer = true
            } else if (status == NanoEngine.DOWNLOADING) {
                downloadStarted = true
            } else if (status == NanoEngine.DOWNLOADABLE) {
                if (!downloadStarted) {
                    downloadStarted = true
                    val ok = NanoEngine.download(app)
                    if (!ok) downloadStarted = false
                    lastCheckAt = 0L
                }
            } else {
                finalAnswer = false
            }
        } catch (t: Throwable) {
            downloadStarted = false
        }
    }

    /**
     * Writes one new story for [feelingLabel]. Returns null on any failure, refusal, unsafe text or after 25 s.
     * Foreground only (call while the Pharmacy screen is visible).
     */
    suspend fun write(context: Context, feelingKey: String, feelingLabel: String, avoidTitles: List<String>): FreshStory? {
        return try {
            if (Build.VERSION.SDK_INT < 26) return null
            if (!isAvailable(context)) return null
            val app = context.applicationContext ?: return null
            val label = feelingLabel.trim().ifBlank { feelingKey }
            val prompt = buildPrompt(feelingKey, label, avoidTitles)
            val avoid = avoidTitles.map { normalizeTitle(it) }.filter { it.isNotBlank() }.toHashSet()
            withTimeoutOrNull(TIMEOUT_MS) {
                var result: FreshStory? = null
                var attempt = 0
                while (attempt < 2 && result == null) {
                    attempt++
                    when (val out = NanoEngine.generate(app, prompt, TEMPERATURE, TOP_K, MAX_OUTPUT_TOKENS)) {
                        is NanoResult.Text -> {
                            val story = parseStory(out.text, feelingKey)
                            if (story != null && normalizeTitle(story.title) !in avoid) result = story
                        }
                        NanoResult.Busy -> {
                            delay(BUSY_BACKOFF_MS * attempt)
                        }
                        NanoResult.Failed -> {
                            attempt = 2
                        }
                    }
                }
                result
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            null
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Prompt

    private fun buildPrompt(feelingKey: String, feelingLabel: String, avoidTitles: List<String>): String {
        val avoid = avoidTitles.asSequence()
            .map { it.replace('\n', ' ').trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .toList()
            .takeLast(25)
        val avoidLine = if (avoid.isEmpty()) "" else "- Do not reuse any of these titles or their ideas: " + avoid.joinToString("; ") + ".\n"
        val hint = feelingHints[feelingKey] ?: "this feeling"
        return buildString {
            append("You write short stories for \"The Book Pharmacy\", a reading app that gives a person one story for how they feel.\n\n")
            append("Write ONE new, original story for a reader who feels: ").append(feelingLabel).append(" (").append(hint).append(").\n\n")
            append("Rules:\n")
            append("- Plain, warm, modern English. Short, clear sentences. No rhyme, no poetry.\n")
            append("- 230 to 330 words in the story itself.\n")
            append("- Set it in everyday India today (a lane, a bus, a tea stall, a kitchen, an office, a school, a village), or tell it like an old folk tale retold simply.\n")
            append("- The hero is an ordinary person, or an animal, with a first name. No famous or real people.\n")
            append("- Show the feeling honestly. Then bring a gentle, unexpected turn that changes how the hero sees it.\n")
            append("- End softly, so the reader feels a little lighter. Do not lecture.\n")
            append("- Nothing graphic or violent. No illness, medicine or health advice. No self-harm.\n")
            append(avoidLine)
            append("- Write 4 to 6 short paragraphs with a blank line between them.\n\n")
            append("Reply in exactly this format and nothing else:\n")
            append("TITLE: <short title>\n\n<paragraph>\n\n<paragraph>\n\n<paragraph>\n\n<paragraph>\n\n")
            append("TAKE: <one sentence the reader can carry with them>\n")
            append("TRY: <one small thing to do in the next two minutes>\n\n")
            append("Here is an example of the style for the feeling \"Restless\". Write a completely different story.\n\n")
            append(EXAMPLE)
            append("\n\nNow write the new story for: ").append(feelingLabel).append(".\n")
        }
    }

    private const val EXAMPLE = """TITLE: The Kettle That Would Not Hurry

Meera had nine things to do before nine o'clock. She paced her small kitchen in Pune, phone in one hand, waiting for the old kettle to boil.

"Come on," she told it. The kettle only hummed.

She opened three apps, closed two and answered an email she would later have to fix. Still the kettle hummed.

At last she gave up and simply stood there. She noticed the sun on the steel tins, a sparrow on the window grill, the smell of the ginger she had crushed. When the whistle came, she laughed. The kettle had never been slow. She had just been somewhere else.

She drank her tea sitting down, for the first time that week. The nine things still got done. Most of them, anyway.

TAKE: Some things cannot be hurried, and that is their gift to you.
TRY: Make one cup of tea or a glass of water and do nothing else until it is finished."""

    private val feelingHints: Map<String, String> = mapOf(
        "anxious" to "worried about what might go wrong",
        "overwhelmed" to "too much to do and too little time",
        "restless" to "unable to sit still or settle",
        "sleepless" to "awake at night, unable to sleep",
        "uncertain" to "not knowing what will happen next",
        "heartbroken" to "hurt after love ended",
        "grieving" to "missing someone who is gone",
        "lonely" to "feeling alone, even among people",
        "homesick" to "missing home and family far away",
        "rejected" to "turned down or let down by someone",
        "burnout" to "tired out by work, nothing left to give",
        "unmotivated" to "cannot find the energy to begin",
        "stuck" to "stuck in the same place at work",
        "lost" to "unsure of the direction of life",
        "doubting" to "doubting their own ability",
        "comparing" to "comparing their life with others'",
        "guilty" to "regretting something they did",
        "angry" to "angry about something that feels unfair",
        "family" to "under pressure from family",
        "bigday" to "nervous before an exam, interview or big day",
        "woke" to "just woke up, starting the day",
        "grateful" to "thankful for small things",
        "proud" to "proud of something they did",
        "hopeful" to "hopeful about what is coming",
    )

    // ---------------------------------------------------------------------------------------------
    // Parsing and safety

    private val titleLabel = Regex("^(?:story\\s+)?title\\s*(?::|[\\-\u2013\u2014])\\s*(.*)$", RegexOption.IGNORE_CASE)
    private val takeLabel = Regex(
        "^(?:take(?:away)?|take\\s+this\\s+with\\s+you|key\\s+thought)(?:\\s*:|\\s+[\\-\u2013\u2014])\\s*(.*)$",
        RegexOption.IGNORE_CASE
    )
    private val tryLabel = Regex(
        "^(?:try(?:\\s+this(?:\\s+now)?)?|small\\s+step)(?:\\s*:|\\s+[\\-\u2013\u2014])\\s*(.*)$",
        RegexOption.IGNORE_CASE
    )
    private val storyLabel = Regex("^(?:story|the\\s+story)\\s*:?\\s*$", RegexOption.IGNORE_CASE)
    private val sentenceEnd = Regex("(?<=[.!?\u201D\"])\\s+(?=[A-Z\u201C\"])")
    private val spaces = Regex("[ \\t\u00A0]+")

    private val bannedPatterns: List<Regex> = listOf(
        "suicid\\w*", "kill\\s+(?:my|your|him|her|them)sel(?:f|ves)", "killed\\s+(?:him|her|them)sel(?:f|ves)",
        "self[\\s-]?harm\\w*", "hurt\\s+(?:my|your|him|her)self", "end\\s+(?:my|your|his|her|their)\\s+li(?:fe|ves)",
        "wan(?:t|ted)\\s+to\\s+die", "blood\\w*", "bleed\\w*", "overdos\\w*", "razors?", "noose",
        "hang(?:ed|ing)?\\s+(?:him|her|my|your)self", "guns?", "rape[ds]?", "raping", "murder\\w*", "corpses?",
        "stab(?:s|bed|bing)?", "antidepressants?", "medications?", "diagnos\\w*", "depression", "porn\\w*", "sex\\w*",
    ).map { Regex("\\b(?:$it)\\b", RegexOption.IGNORE_CASE) }

    // A reply that opens like this is a refusal, not a story.
    private val refusalStarts = listOf(
        "i'm sorry", "i am sorry", "sorry,", "i cannot", "i can't", "i can not", "i'm unable", "i am unable", "i won't",
        "unfortunately",
    )
    private val refusalAnywhere = listOf(
        "as an ai", "language model", "i cannot write", "i can't write", "i cannot help", "i can't help",
        "i'm not able to", "i am not able to",
    )

    private fun parseStory(raw: String, feelingKey: String): FreshStory? {
        val text = raw
            .replace("\r\n", "\n").replace('\r', '\n')
            .replace("```", "")
            .replace("**", "")
            .replace("__", "")
            .trim()
        if (text.isBlank()) return null
        val lower = text.lowercase().replace('\u2019', '\'')
        if (refusalStarts.any { lower.startsWith(it) }) return null
        if (refusalAnywhere.any { lower.contains(it) }) return null
        if (bannedPatterns.any { it.containsMatchIn(text) }) return null

        var title = ""
        var take = ""
        var tryThis = ""
        val body = ArrayList<String>()
        val bodyLines = ArrayList<String>()
        var pending = 0 // 1 = the next plain line is the TAKE text, 2 = the TRY text
        var afterTry = false
        for (rawLine in text.split('\n')) {
            val line = cleanLine(rawLine)
            if (line.isBlank()) {
                if (!afterTry && body.isNotEmpty() && body.last().isNotEmpty()) body.add("")
                continue
            }
            val t = titleLabel.find(line)
            if (t != null) {
                if (title.isBlank()) {
                    title = t.groupValues[1].trim()
                    body.clear() // anything before the TITLE line was a preamble
                    bodyLines.clear()
                }
                continue
            }
            val tk = takeLabel.find(line)
            if (tk != null) {
                val v = tk.groupValues[1].trim()
                if (v.isBlank()) {
                    pending = 1
                } else {
                    take = v
                    pending = 0
                }
                continue
            }
            val tr = tryLabel.find(line)
            if (tr != null) {
                val v = tr.groupValues[1].trim()
                if (v.isBlank()) {
                    pending = 2
                } else {
                    tryThis = v
                    pending = 0
                }
                afterTry = true
                continue
            }
            if (pending == 1) {
                take = line
                pending = 0
                continue
            }
            if (pending == 2) {
                tryThis = line
                pending = 0
                continue
            }
            if (afterTry) continue // sign-offs or notes after TRY are dropped
            if (take.isNotBlank()) continue // stray text between TAKE and TRY
            if (storyLabel.matches(line)) continue
            if (title.isBlank() && body.isEmpty()) {
                if (line.endsWith(":")) continue // "Here is your story:"
                if (looksLikeTitle(line)) {
                    title = line
                    continue
                }
            }
            bodyLines.add(line)
            if (body.isEmpty() || body.last().isEmpty()) {
                body.add(line)
            } else {
                body[body.size - 1] = body.last() + " " + line
            }
        }

        var paragraphs = body.map { it.trim() }.filter { it.isNotBlank() }
        if (paragraphs.size < 3) {
            // No blank lines between paragraphs: use single line breaks, else regroup the sentences.
            paragraphs = if (bodyLines.size >= 3) bodyLines.toList() else splitIntoParagraphs(paragraphs.joinToString(" "))
        }
        title = cleanTitle(title)
        if (title.isBlank() || paragraphs.size < 3) return null
        val words = paragraphs.sumOf { countWords(it) }
        if (words < MIN_WORDS || words > MAX_WORDS) return null
        if (paragraphs.any { it.length > 1_400 }) return null

        val fallback = fallbackEnding(feelingKey)
        take = cleanSentence(take)
        tryThis = cleanSentence(tryThis)
        if (take.isBlank() || countWords(take) > 40) take = fallback.first
        if (tryThis.isBlank() || countWords(tryThis) > 45) tryThis = fallback.second
        return FreshStory(title, paragraphs, take, tryThis)
    }

    private fun cleanLine(raw: String): String {
        var s = raw.replace(spaces, " ").trim()
        while (s.startsWith("#")) s = s.removePrefix("#").trim()
        if (s.startsWith("> ")) s = s.removePrefix("> ").trim()
        if (s.startsWith("* ") || s.startsWith("- ")) s = s.substring(2).trim()
        return s
    }

    private fun looksLikeTitle(line: String): Boolean {
        val w = countWords(line)
        return w in 1..10 && line.length <= 70 && !line.endsWith(".") && !line.endsWith(",")
    }

    private fun cleanTitle(raw: String): String {
        var s = raw.trim().trim('"', '\'', '\u201C', '\u201D', '\u2018', '\u2019', '*', '_', ' ')
        if (s.endsWith(".")) s = s.dropLast(1).trim()
        if (s.length > 70 || countWords(s) > 12) return ""
        return s
    }

    private fun cleanSentence(raw: String): String =
        raw.trim().trim('"', '\u201C', '\u201D', '*', '_', ' ').replace(spaces, " ")

    private fun normalizeTitle(s: String): String =
        s.lowercase().filter { it.isLetterOrDigit() || it == ' ' }.replace(spaces, " ").trim()

    private fun countWords(s: String): Int = s.split(' ', '\n', '\t').count { it.isNotBlank() }

    /** Groups sentences into paragraphs of about three sentences when the model wrote one block of text. */
    private fun splitIntoParagraphs(text: String): List<String> {
        val sentences = text.split(sentenceEnd).map { it.trim() }.filter { it.isNotBlank() }
        if (sentences.size < 3) return if (text.isBlank()) emptyList() else listOf(text.trim())
        val perParagraph = when {
            sentences.size >= 15 -> 4
            sentences.size >= 6 -> 3
            else -> 1
        }
        return sentences.chunked(perParagraph).map { it.joinToString(" ") }
    }

    /** A gentle ending in the house style when the model forgot TAKE or TRY. */
    private fun fallbackEnding(feelingKey: String): Pair<String, String> = when (feelingKey) {
        "anxious", "uncertain", "bigday" ->
            Pair(
                "You do not have to know how it ends to take the next small step.",
                "Breathe in for four counts and out for six, five times, with your feet flat on the floor."
            )
        "overwhelmed", "burnout" ->
            Pair(
                "You are allowed to carry one thing at a time.",
                "Write down the one task that matters most today and put the rest of the list away for an hour."
            )
        "restless", "sleepless" ->
            Pair(
                "Stillness is not wasted time; it is how the mind finds its way home.",
                "Put the phone face down, loosen your shoulders and listen to the farthest sound you can hear for two minutes."
            )
        "heartbroken", "grieving", "lonely", "homesick", "rejected" ->
            Pair(
                "A heavy heart is a sign of how much you can love, and it will not always feel this heavy.",
                "Send a short, kind message to someone who knew you before today, or write one to yourself."
            )
        "unmotivated", "stuck", "lost" ->
            Pair(
                "Small steps still move you, even when you cannot see the road ahead.",
                "Choose one tiny task you can finish in two minutes and do it now."
            )
        "doubting", "comparing", "guilty" ->
            Pair(
                "You are a whole person still in progress, not a single moment or a mistake.",
                "Write down one thing you did well this week, however small, and read it aloud once."
            )
        "angry", "family" ->
            Pair(
                "Strong feelings often point to something that matters; a slow breath gives you room to choose what comes next.",
                "Drink a full glass of water slowly and let your shoulders drop before you decide on anything."
            )
        "woke", "grateful", "proud", "hopeful" ->
            Pair(
                "Good days are worth noticing; they become the light you carry into harder ones.",
                "Name three small good things from today, out loud or on paper."
            )
        else ->
            Pair(
                "Whatever you are carrying today, you do not have to carry all of it at once.",
                "Take five slow breaths and notice one thing near you that is quietly beautiful."
            )
    }
}

/** What one generation attempt produced. */
private sealed class NanoResult {
    class Text(val text: String) : NanoResult()
    object Busy : NanoResult()
    object Failed : NanoResult()
}

/**
 * The on-device engine behind [FreshStories]. v3.0.0 ships without com.google.mlkit:genai-prompt (see the note on
 * [FreshStories]), so this reports UNAVAILABLE and never generates. To enable, replace the three function bodies
 * with the ML Kit calls listed in v300/fresh_REPORT.md (Generation.getClient(), checkStatus(), download(),
 * generateContent(generateContentRequest(TextPart(prompt)) { temperature; topK; maxOutputTokens })).
 */
private object NanoEngine {
    const val UNAVAILABLE = 0
    const val DOWNLOADABLE = 1
    const val DOWNLOADING = 2
    const val AVAILABLE = 3

    @Suppress("UNUSED_PARAMETER", "RedundantSuspendModifier")
    suspend fun status(context: Context): Int = UNAVAILABLE

    @Suppress("UNUSED_PARAMETER", "RedundantSuspendModifier")
    suspend fun download(context: Context): Boolean = false

    @Suppress("UNUSED_PARAMETER", "RedundantSuspendModifier")
    suspend fun generate(context: Context, prompt: String, temperature: Float, topK: Int, maxOutputTokens: Int): NanoResult =
        NanoResult.Failed
}
