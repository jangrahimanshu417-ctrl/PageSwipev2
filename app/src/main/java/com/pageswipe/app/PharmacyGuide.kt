package com.pageswipe.app

// ---------------------------------------------------------------------------
// v3.0.0 Book Pharmacy "directions": the six drawers of feelings, a plain hint per
// feeling, the "Right now" picks for the hour and the offline "Type how you feel"
// matcher. Pure Kotlin (no Android imports) so it is unit-testable on the JVM.
// ---------------------------------------------------------------------------

/** One drawer of the Book Pharmacy: a plain-word title, a one-line description and the feelings inside it. */
internal class PharmacyGroup(val id: String, val title: String, val description: String, val keys: List<String>)

internal object PharmacyGuide {
    const val MORE_GROUP_ID = "more"

    val GROUPS: List<PharmacyGroup> = listOf(
        PharmacyGroup(
            "mind", "My mind won't settle", "Worry, overthinking, can't switch off",
            listOf("anxious", "overwhelmed", "restless", "sleepless", "uncertain")
        ),
        PharmacyGroup(
            "heart", "My heart feels heavy", "Hurt, loss, missing someone, feeling alone",
            listOf("heartbroken", "grieving", "lonely", "homesick", "rejected")
        ),
        PharmacyGroup(
            "empty", "I'm running on empty", "Tired, flat, stuck at work, no spark left",
            listOf("burnout", "unmotivated", "stuck", "lost")
        ),
        PharmacyGroup(
            "small", "I feel small", "Self-doubt, comparing, regret",
            listOf("doubting", "comparing", "guilty")
        ),
        PharmacyGroup(
            "people", "People and pressure", "Anger, family tension, a big day ahead",
            listOf("angry", "family", "bigday")
        ),
        PharmacyGroup(
            "good", "I'm having a good day", "Fresh mornings, thanks, pride and hope",
            listOf("woke", "grateful", "proud", "hopeful")
        ),
    )

    /** Fallback labels (the asset's own "label" wins when present). */
    val LABELS: Map<String, String> = mapOf(
        "anxious" to "Anxious",
        "overwhelmed" to "Overwhelmed",
        "restless" to "Restless",
        "sleepless" to "Can't sleep",
        "uncertain" to "Uncertain",
        "heartbroken" to "Heartbroken",
        "grieving" to "Grieving",
        "lonely" to "Lonely",
        "homesick" to "Missing home",
        "rejected" to "Rejected or let down",
        "burnout" to "Burnt out",
        "unmotivated" to "Unmotivated",
        "stuck" to "Stuck at work",
        "lost" to "Lost",
        "doubting" to "Doubting myself",
        "comparing" to "Comparing myself",
        "guilty" to "Guilty or regretful",
        "angry" to "Angry",
        "family" to "Family stress",
        "bigday" to "Before a big day",
        "woke" to "Just woke up",
        "grateful" to "Grateful",
        "proud" to "Proud",
        "hopeful" to "Hopeful",
    )

    /**
     * When a feeling's shelf may help, shown under a "Sounds like" match. v3.5.2: written about the moment, never
     * about the reader ("For when…"), so nothing presumes how someone feels or why.
     */
    val HINTS: Map<String, String> = mapOf(
        "anxious" to "For when thoughts keep running ahead to everything that could go wrong.",
        "overwhelmed" to "For when there's too much on the plate and no clear place to start.",
        "restless" to "For when nothing settles and nothing holds the attention for long.",
        "sleepless" to "For late nights when the body is tired but the mind won't switch off.",
        "uncertain" to "For when a choice or a wait hangs in the air and nothing feels clear.",
        "heartbroken" to "For when love ended, or didn't turn out the way it was hoped.",
        "grieving" to "For missing someone who isn't here any more.",
        "lonely" to "For quiet days with no one close by to share them.",
        "homesick" to "For being far from home and missing its people, food and noise.",
        "rejected" to "For after a no, or when someone counted on didn't come through.",
        "burnout" to "For when so much has been given for so long that little is left.",
        "unmotivated" to "For when the next step is clear but starting feels hard.",
        "stuck" to "For when work feels like the same wall every day: the boss, the desk, the drag.",
        "lost" to "For when the direction of things feels unclear.",
        "doubting" to "For when a small inner voice says \"not good enough\".",
        "comparing" to "For when everyone else seems to be ahead, and it stings.",
        "guilty" to "For wishing something said or done could be taken back.",
        "angry" to "For when something feels unfair and the heat won't settle.",
        "family" to "For when home feels tense: expectations, arguments, too many opinions.",
        "bigday" to "For before something that matters: an exam, an interview, a first day, a stage.",
        "woke" to "For the start of a day, to begin it gently.",
        "grateful" to "For when something good happened and it's worth holding on to.",
        "proud" to "For after doing something hard, to savour it.",
        "hopeful" to "For when something is turning and it feels worth believing in.",
    )

    /** The drawer of good-day feelings: their stories are not about feeling better, so nothing asks "lighter?". */
    private const val GOOD_GROUP_ID = "good"

    /** The gentle question under a story: it never presumes a heavy heart on a good-day feeling. */
    fun checkInQuestion(feelingKey: String): String =
        if (isGoodDay(feelingKey)) "Did that add a little light?" else "Feeling a little lighter?"

    /** True for a feeling in the good-day drawer (its check-in and celebration never say "lighter"). */
    fun isGoodDay(feelingKey: String): Boolean =
        GROUPS.firstOrNull { it.id == GOOD_GROUP_ID }?.keys?.contains(feelingKey) == true

    /** Phrases a reader might type, per feeling (English, Indian English and a little Hinglish). */
    private val PHRASES: Map<String, List<String>> = mapOf(
        "anxious" to listOf(
            "anxious", "anxiety", "worried", "worry", "nervous", "panic", "panic attack", "scared", "afraid", "fear",
            "tension", "tensed", "overthinking", "overthink", "what if", "heart racing", "chest tight", "uneasy",
            "on edge", "butterflies in stomach", "dread", "something bad will happen", "waiting for results",
            "ghabrahat", "darr", "stressed out", "jittery", "shaky", "health scare"
        ),
        "overwhelmed" to listOf(
            "overwhelmed", "too much", "too much work", "so much to do", "too many things", "drowning", "cant cope",
            "cant handle", "pressure", "workload", "deadline", "deadlines", "burdened", "everything at once", "juggling",
            "no time", "piled up", "to do list", "exam", "exams", "exam pressure", "assignments", "swamped", "overloaded",
            "stress", "stressed", "chaos", "bahut kaam", "sab kuch ek saath", "emails piling"
        ),
        "restless" to listOf(
            "restless", "fidgety", "cant sit still", "bored", "boredom", "unsettled", "agitated", "impatient",
            "need a change", "want change", "same routine", "monotony", "monotonous", "nothing to do", "antsy",
            "cant focus", "distracted", "scrolling", "doomscrolling", "phone addiction", "killing time", "time pass",
            "bechain", "want to escape", "itch to travel", "cant settle"
        ),
        "sleepless" to listOf(
            "cant sleep", "insomnia", "sleepless", "awake at night", "up all night", "3 am", "2 am", "late night",
            "no sleep", "sleep", "not sleeping", "tossing and turning", "night thoughts", "overthinking at night",
            "wide awake", "nightmare", "bad dream", "woke up at night", "neend nahi", "neend", "tired but awake",
            "restless night", "cant fall asleep", "staring at the ceiling", "midnight", "4 am"
        ),
        "uncertain" to listOf(
            "uncertain", "confused", "dont know what to do", "unsure", "which way", "decision", "cant decide",
            "crossroads", "future", "unknown", "what next", "career confusion", "which job", "choice", "choose",
            "dilemma", "limbo", "waiting to hear", "result pending", "no clarity", "unclear", "should i",
            "shift city", "relocate", "change job", "kya karu", "samajh nahi", "risk"
        ),
        "heartbroken" to listOf(
            "heartbroken", "heartbreak", "breakup", "broke up", "break up", "dumped", "my ex", "cheated", "cheating",
            "divorce", "separated", "she left", "he left", "love failure", "one sided love", "unrequited", "crush",
            "broken heart", "miss him", "miss her", "relationship ended", "ghosted", "blocked me",
            "toxic relationship", "heavy heart", "dil toota", "betrayed", "girlfriend", "boyfriend"
        ),
        "grieving" to listOf(
            "grief", "grieving", "lost someone", "death", "died", "passed away", "funeral", "loss", "mourning",
            "miss my father", "miss my dad", "lost my dad", "lost my mom", "lost my mother", "lost my father",
            "grandma died", "grandfather passed", "pet died", "dog died", "cat died", "bereavement", "gone forever",
            "cremation", "shraddh", "last rites", "someone i loved", "death anniversary"
        ),
        "lonely" to listOf(
            "lonely", "loneliness", "alone", "all alone", "no friends", "nobody cares", "no one to talk",
            "isolated", "left out", "ignored", "invisible", "by myself", "new city", "no one calls", "friends busy",
            "single", "empty house", "weekend alone", "nobody texts", "eating alone", "akela", "akelapan",
            "no one understands", "disconnected", "not invited", "outsider"
        ),
        "homesick" to listOf(
            "homesick", "missing home", "miss home", "miss mom", "miss mummy", "miss maa", "miss my parents",
            "miss family", "miss my family", "away from home", "hostel", "pg", "abroad", "new country",
            "far from family", "moms food", "ghar ki yaad", "hometown", "native place", "village", "moved city",
            "festival away from home", "diwali alone", "visa", "mumma", "miss my mother"
        ),
        "rejected" to listOf(
            "rejected", "rejection", "let down", "not selected", "didnt get the job", "interview rejected", "fired from job",
            "failed interview", "ignored my message", "left on read", "turned down", "refused", "not good enough for",
            "backstabbed", "abandoned", "passed over", "promotion denied", "no reply", "unanswered", "said no",
            "dropped from the team", "disappointed", "didnt make it", "ditched", "stood up", "not chosen", "application rejected",
            "friend betrayed"
        ),
        "burnout" to listOf(
            "burnt out", "burned out", "burnout", "exhausted", "drained", "tired", "so tired", "fatigue",
            "no energy", "running on empty", "worn out", "overworked", "working late", "long hours", "weekend work",
            "no break", "need a break", "need leave", "sick of work", "cant anymore", "numb", "thak gaya",
            "thaka hua", "thak gayi", "12 hours", "zero energy", "work work work"
        ),
        "unmotivated" to listOf(
            "unmotivated", "no motivation", "lazy", "procrastinating", "procrastination", "cant start",
            "mood off", "nothing excites", "pointless", "meh", "bored of everything", "no drive", "lethargic",
            "demotivated", "dull", "low", "giving up", "gave up", "cant study", "skip gym", "kal karunga", "aalas",
            "no interest", "lost interest", "why bother", "stuck in bed", "cant get up"
        ),
        "stuck" to listOf(
            "stuck at work", "stuck", "boss", "boss scolded", "toxic boss", "manager", "office politics", "colleague",
            "coworker", "appraisal", "no promotion", "no hike", "salary", "low salary", "same job", "dead end job",
            "office", "monday", "hate my job", "work stress", "career stuck", "no growth", "corporate",
            "notice period", "resign", "quit job", "team lead", "micromanage"
        ),
        "lost" to listOf(
            "lost", "no purpose", "purpose", "meaning", "what am i doing", "who am i", "directionless", "aimless",
            "no direction", "wasted life", "quarter life crisis", "midlife crisis", "no job", "jobless",
            "unemployed", "gap year", "dropout", "life going nowhere", "dont know myself", "empty inside",
            "no goal", "no passion", "lost my job", "fired", "laid off", "layoff", "career change", "drifting", "wrong path", "what is the point", "hopeless"
        ),
        "doubting" to listOf(
            "doubting myself", "self doubt", "doubt", "not good enough", "useless", "imposter", "imposter syndrome",
            "cant do it", "will fail", "scared of failing", "incompetent", "stupid", "dumb", "no confidence",
            "low confidence", "insecure", "insecurity", "weak", "ugly", "nobody likes me", "failure", "not smart",
            "second guessing", "underconfident", "nervous to speak", "hesitant", "worthless"
        ),
        "comparing" to listOf(
            "comparing", "comparison", "compare", "jealous", "jealousy", "envy", "envious", "everyone else",
            "others are ahead", "friends are married", "friend got promoted", "instagram", "linkedin",
            "social media", "their life is perfect", "behind in life", "left behind", "sharmaji ka beta", "cousin",
            "peers", "classmates", "batchmates", "others earn more", "wedding photos", "fomo", "why not me"
        ),
        "guilty" to listOf(
            "guilty", "guilt", "regret", "regretful", "sorry", "apologise", "apologize", "my fault", "mistake",
            "messed up", "hurt someone", "shouted at", "yelled at", "said something mean", "ashamed", "shame",
            "embarrassed", "should have", "shouldnt have", "wish i had", "cant forgive myself", "lied",
            "let them down", "broke a promise", "forgot birthday", "sharmindagi"
        ),
        "angry" to listOf(
            "angry", "anger", "mad", "furious", "rage", "irritated", "irritation", "annoyed", "frustrated",
            "frustration", "pissed", "fuming", "boiling", "shouting", "argument", "fight", "fought", "unfair",
            "injustice", "traffic", "road rage", "gussa", "cant stand", "hate", "disrespected", "insulted"
        ),
        "family" to listOf(
            "family", "family stress", "parents", "mom and dad", "fight with wife", "fight with husband", "wife",
            "husband", "in laws", "mother in law", "saas", "marriage pressure", "shaadi", "arranged marriage",
            "siblings", "brother", "sister", "kids", "children", "toddler", "teenager", "joint family", "relatives",
            "family group", "parents fighting", "ghar mein jhagda", "strict father", "expectations"
        ),
        "bigday" to listOf(
            "before a big day", "big day", "tomorrow", "interview", "exam", "results", "exam tomorrow", "presentation", "viva",
            "board exam", "results tomorrow", "first day", "new job", "wedding", "audition", "match",
            "competition", "pitch", "speech", "stage fear", "performance", "test", "flight tomorrow",
            "nervous about tomorrow", "big moment", "important day", "launch", "kal exam"
        ),
        "woke" to listOf(
            "just woke up", "woke up", "morning", "good morning", "start the day", "new day", "sunrise", "coffee",
            "chai", "early", "alarm", "groggy", "slow morning", "breakfast", "wake up", "morning walk",
            "subah", "before work", "getting ready", "rise and shine", "yawn", "first thing"
        ),
        "grateful" to listOf(
            "grateful", "gratitude", "thankful", "thank you", "thanks", "blessed", "lucky", "appreciate",
            "appreciation", "content", "happy", "glad", "kindness", "someone helped me", "good people",
            "counting blessings", "shukriya", "dhanyavaad", "cozy", "peaceful", "at peace", "small joys",
            "feel loved", "loved", "good day", "family dinner"
        ),
        "proud" to listOf(
            "proud", "proud of", "achievement", "achieved", "accomplished", "did it", "nailed it", "won",
            "winning", "promotion", "got promoted", "got the job", "got selected", "selected", "passed",
            "cleared exam", "topped", "first rank", "finished", "completed", "milestone", "success", "award",
            "celebrate", "hard work paid off", "cracked"
        ),
        "hopeful" to listOf(
            "hopeful", "hope", "optimistic", "looking forward", "excited", "excitement", "new beginning",
            "fresh start", "better days", "things will get better", "getting better", "recovering", "healing",
            "moving on", "second chance", "dream", "dreams", "plans", "bright future", "positive", "motivated",
            "inspired", "good news", "umeed", "new chapter", "something good"
        ),
    )

    private val STOPWORDS: Set<String> = setOf(
        "a", "an", "the", "i", "im", "ive", "me", "my", "mine", "myself", "is", "are", "was", "were", "be",
        "been", "so", "very", "really", "just", "too", "it", "its", "at", "in", "on", "of", "to", "for", "and",
        "with", "about", "feel", "feeling", "felt", "kind", "bit", "little", "quite", "right",
        "now", "that", "this", "like", "bahut", "hai", "hoon", "hu", "main", "mera", "meri", "ho", "raha", "rahi",
        "gaya", "gayi"
    )

    private val NEGATIONS: Set<String> = setOf("not", "no", "dont", "didnt", "never", "cant", "wasnt", "isnt", "nahi", "havent")

    /** Small words that may sit between a negation and its word: "didn't get selected". */
    private val NEGATION_BRIDGES: Set<String> = setOf("get", "got", "feel", "being", "be")

    fun labelFor(key: String): String = LABELS[key] ?: key.replaceFirstChar { it.uppercaseChar() }

    fun hintFor(key: String): String = HINTS[key] ?: "When you want a story for exactly this."

    /** The drawers in display order with only the keys present in [keysInDataOrder]; unknown keys go into "More". */
    fun arrange(keysInDataOrder: List<String>): List<PharmacyGroup> {
        val present = keysInDataOrder.toSet()
        val known = HashSet<String>()
        val out = ArrayList<PharmacyGroup>()
        for (g in GROUPS) {
            known.addAll(g.keys)
            val keys = g.keys.filter { it in present }
            if (keys.isNotEmpty()) out.add(PharmacyGroup(g.id, g.title, g.description, keys))
        }
        val extra = keysInDataOrder.filter { it !in known }.distinct()
        if (extra.isNotEmpty()) {
            out.add(PharmacyGroup(MORE_GROUP_ID, "More", "Other feelings in the cabinet", extra))
        }
        return out
    }

    /** Two or three feelings that suit the hour (0–23). */
    fun suggestionsForHour(hour: Int): List<String> = when (hour) {
        in 5..11 -> listOf("woke", "hopeful", "bigday")
        in 12..16 -> listOf("overwhelmed", "stuck", "burnout")
        in 17..21 -> listOf("lonely", "grateful", "angry")
        else -> listOf("sleepless", "anxious", "homesick")
    }

    /** A short name for the hour, used above the "Right now" row. */
    fun partOfDay(hour: Int): String = when (hour) {
        in 5..11 -> "This morning"
        in 12..16 -> "This afternoon"
        in 17..21 -> "This evening"
        else -> "Late tonight"
    }

    /** Light stemming so "worried", "worries" and "worrying" all meet "worry". */
    fun stem(word: String): String {
        var w = word
        if (w.length > 6 && w.endsWith("iness")) {
            w = w.dropLast(5) + "y"
        } else if (w.length > 6 && w.endsWith("ness")) {
            w = w.dropLast(4)
        }
        if (w.length > 5 && w.endsWith("ing")) {
            w = undouble(w.dropLast(3))
        } else if (w.length > 4 && (w.endsWith("ied") || w.endsWith("ies"))) {
            w = w.dropLast(3) + "y"
        } else if (w.length > 4 && w.endsWith("ed")) {
            w = undouble(w.dropLast(2))
        } else if (w.length > 4 && (w.endsWith("sses") || w.endsWith("shes") || w.endsWith("ches") || w.endsWith("xes"))) {
            w = w.dropLast(2)
        } else if (w.length > 3 && w.endsWith("s") && !w.endsWith("ss") && !w.endsWith("us") && !w.endsWith("is")) {
            w = w.dropLast(1)
        }
        if (w.length > 5 && w.endsWith("ly")) w = w.dropLast(2)
        return w
    }

    private fun undouble(w: String): String {
        if (w.length < 3) return w
        val a = w[w.length - 1]
        val b = w[w.length - 2]
        return if (a == b && a !in "lsz" && a.isLetter()) w.dropLast(1) else w
    }

    /** Lower-cased, apostrophes dropped ("can't" → "cant"), split on anything else, stemmed, stopwords removed. */
    fun tokens(text: String): List<String> {
        val out = ArrayList<String>()
        val sb = StringBuilder()
        for (ch in text.lowercase()) {
            if (ch.isLetterOrDigit()) {
                sb.append(ch)
            } else if (ch == '\'' || ch == '\u2019') {
                continue
            } else if (sb.isNotEmpty()) {
                out.add(sb.toString())
                sb.clear()
            }
        }
        if (sb.isNotEmpty()) out.add(sb.toString())
        val result = ArrayList<String>()
        for (t in out) {
            if (t in STOPWORDS) continue
            result.add(stem(t))
        }
        return result
    }

    private val phraseTokens: Map<String, List<List<String>>> by lazy {
        val m = LinkedHashMap<String, List<List<String>>>()
        for ((key, phrases) in PHRASES) {
            val list = ArrayList<List<String>>()
            for (p in phrases) {
                val t = tokens(p)
                if (t.isNotEmpty() && !t.all { it in NEGATIONS }) list.add(t)
            }
            val label = LABELS[key]
            if (label != null) {
                val t = tokens(label)
                if (t.isNotEmpty()) list.add(t)
            }
            m[key] = list
        }
        m
    }

    private val vocabulary: Set<String> by lazy {
        val v = HashSet<String>()
        for (list in phraseTokens.values) for (p in list) v.addAll(p)
        v
    }

    /** How well one typed token meets one phrase token: 1 exact, less for a typo or a word still being typed. */
    private fun tokenScore(typed: String, phrase: String, isLastTyped: Boolean): Float {
        if (typed == phrase) return 1f
        if (typed in NEGATIONS && phrase in NEGATIONS) return 1f
        if (typed + "e" == phrase || phrase + "e" == typed) return 0.95f
        // Typo and half-typed matching only for words the table does not know ("anxous", "overwh").
        if (typed in vocabulary) return 0f
        // "hopeless" is not "hope", "restless" is not "rest".
        if (typed.endsWith("less") && !phrase.endsWith("less") && typed.startsWith(phrase)) return 0f
        if (typed.length >= 4 && phrase.length > typed.length && phrase.startsWith(typed)) {
            return if (isLastTyped) 0.75f else 0.55f
        }
        if (phrase.length >= 4 && typed.length > phrase.length && typed.startsWith(phrase)) return 0.85f
        if (typed.length >= 5 && phrase.length >= 5 && kotlin.math.abs(typed.length - phrase.length) <= 1 && within1(typed, phrase)) {
            return 0.8f
        }
        return 0f
    }

    /** True when [a] and [b] are at most one insert, delete or substitution apart. */
    private fun within1(a: String, b: String): Boolean {
        if (a == b) return true
        val la = a.length
        val lb = b.length
        if (kotlin.math.abs(la - lb) > 1) return false
        var i = 0
        var j = 0
        var edits = 0
        while (i < la && j < lb) {
            if (a[i] == b[j]) {
                i++
                j++
            } else {
                edits++
                if (edits > 1) return false
                if (la > lb) {
                    i++
                } else if (lb > la) {
                    j++
                } else {
                    i++
                    j++
                }
            }
        }
        if (i < la || j < lb) edits++
        return edits <= 1
    }

    private fun negatedAt(typed: List<String>, index: Int): Boolean {
        if (index >= 1 && typed[index - 1] in NEGATIONS) return true
        if (index >= 2 && typed[index - 2] in NEGATIONS && typed[index - 1] in NEGATION_BRIDGES) return true
        return false
    }

    /** Score of one phrase against the typed tokens; 0 when any of its words is missing. */
    private fun phraseScore(typed: List<String>, phrase: List<String>): Float {
        var total = 0f
        var prevIndex = -2
        var contiguous = true
        for ((n, p) in phrase.withIndex()) {
            var best = 0f
            var bestIndex = -1
            for (i in typed.indices) {
                val s = tokenScore(typed[i], p, i == typed.lastIndex)
                if (s > best) {
                    best = s
                    bestIndex = i
                }
            }
            if (best <= 0f) return 0f
            if (n > 0 && bestIndex != prevIndex + 1) contiguous = false
            if (phrase.size == 1 && phrase[0] !in NEGATIONS && negatedAt(typed, bestIndex)) return 0f
            prevIndex = bestIndex
            total += best
        }
        return if (phrase.size > 1) total * 1.5f + (if (contiguous) 1f else 0f) else total
    }

    /** Scores for every feeling the typed [text] sounds like (higher = closer); empty when nothing matches. */
    fun scores(text: String): Map<String, Float> {
        val typed = tokens(text)
        if (typed.isEmpty()) return emptyMap()
        val out = LinkedHashMap<String, Float>()
        for ((key, phrases) in phraseTokens) {
            var first = 0f
            var second = 0f
            for (p in phrases) {
                val s = phraseScore(typed, p)
                if (s > first) {
                    second = first
                    first = s
                } else if (s > second) {
                    second = s
                }
            }
            val score = first + second * 0.35f
            if (score > 0f) out[key] = score
        }
        return out
    }

    /**
     * Up to [limit] feeling keys the typed [text] sounds like, best first; only keys in [available] when it is
     * non-null. Feelings far behind the best match are dropped.
     */
    fun match(text: String, available: Set<String>? = null, limit: Int = 3): List<String> {
        val all = scores(text).filter { available == null || it.key in available }
        if (all.isEmpty()) return emptyList()
        val best = all.values.maxOrNull() ?: return emptyList()
        return all.entries
            .filter { it.value >= best * 0.5f }
            .sortedByDescending { it.value }
            .take(limit)
            .map { it.key }
    }
}
