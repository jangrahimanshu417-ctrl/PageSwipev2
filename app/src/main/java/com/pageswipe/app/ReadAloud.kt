package com.pageswipe.app

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.media.AudioAttributes
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.view.HapticFeedbackConstants
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.math.sin

// ---------------------------------------------------------------------------
// v3.1.0 "Read it to me": the phone's own text-to-speech reads the story aloud, sentence by sentence,
// with pause / resume, 0.8× · 1× · 1.2× and a gentle sleep timer.
// v3.2.0: the most natural English voice is chosen (quality first, then the phone's own accent; Google's
// online voices when the phone is online, falling back to the best voice on the phone if they fail),
// a voice picker with previews, and gentle pauses between sentences and paragraphs.
// The engine is only created on the first tap, so readers open instantly.
// ---------------------------------------------------------------------------

internal enum class ReadAloudStatus { IDLE, PREPARING, PLAYING, PAUSED, UNAVAILABLE }

/**
 * What the reader is saying right now. [currentSentence] indexes [splitIntoSentences] of the text given to
 * [ReadAloudControl], or is -1 when nothing is being read.
 */
@Stable
class ReadAloudState {
    var currentSentence: Int by mutableIntStateOf(-1)
        internal set

    internal var status: ReadAloudStatus by mutableStateOf(ReadAloudStatus.IDLE)

    /** The voices offered in the picker (filled once the engine is ready). */
    internal var voices: List<ReadAloudVoice> by mutableStateOf(emptyList())

    /** The reader's own voice choice, or null for "Automatic". */
    internal var chosenVoice: String? by mutableStateOf(null)

    /** The best voice available is below Voice.QUALITY_HIGH: suggest adding a better one. */
    internal var suggestBetterVoice: Boolean by mutableStateOf(false)

    /** True while the voice is speaking (not paused). */
    val isReading: Boolean get() = status == ReadAloudStatus.PLAYING

    /** True while reading or paused mid-text. */
    val isActive: Boolean get() = status == ReadAloudStatus.PLAYING || status == ReadAloudStatus.PAUSED
}

@Composable
fun rememberReadAloudState(): ReadAloudState = remember { ReadAloudState() }

// ---------------------------------------------------------------------------
// Sentences
// ---------------------------------------------------------------------------

private const val MAX_SENTENCE_CHARS = 420
private const val SENTENCE_CLOSERS = "\"'\u201D\u2019)]\u00BB"
private val SENTENCE_ABBREVIATIONS = setOf(
    "mr", "mrs", "ms", "dr", "st", "mt", "jr", "sr", "prof", "rev", "capt", "col", "gen", "lt", "sgt",
    "messrs", "mme", "mlle", "vs", "e.g", "i.e", "cf", "viz"
)

/**
 * Splits [text] into the sentences read aloud. Line breaks always end a sentence, so splitting paragraphs
 * one by one gives the same list as splitting them joined with blank lines. Pieces with no letters or digits
 * ("* * *") are dropped; very long sentences are cut at a comma or a space.
 */
fun splitIntoSentences(text: String): List<String> =
    sentenceSpans(text).map { text.substring(it.first, it.last + 1) }

/** Where each sentence of [splitIntoSentences] sits in [text] (inclusive ranges, trimmed). */
internal fun sentenceSpans(text: String): List<IntRange> {
    val out = ArrayList<IntRange>()
    val n = text.length
    var start = 0
    var i = 0
    while (i < n) {
        val c = text[i]
        if (c == '\n' || c == '\r') {
            addSentenceSpan(text, start, i, out)
            start = i + 1
            i++
            continue
        }
        if (c == '.' || c == '!' || c == '?' || c == '\u2026') {
            var end = i + 1
            while (end < n && (text[end] == '.' || text[end] == '!' || text[end] == '?' || text[end] == '\u2026')) end++
            while (end < n && SENTENCE_CLOSERS.indexOf(text[end]) >= 0) end++
            val atBoundary = (end >= n || text[end].isWhitespace()) && !nextWordIsLowercase(text, end)
            val abbreviation = c == '.' && end == i + 1 && isAbbreviationBefore(text, i)
            if (atBoundary && !abbreviation) {
                addSentenceSpan(text, start, end, out)
                start = end
            }
            i = end
            continue
        }
        i++
    }
    addSentenceSpan(text, start, n, out)
    return out
}

/** "Hello!" he said · "p.m. on Sunday" · "went... away": a lowercase word right after is not a new sentence. */
private fun nextWordIsLowercase(text: String, from: Int): Boolean {
    var k = from
    while (k < text.length && (text[k] == ' ' || text[k] == '\t')) k++
    return k < text.length && text[k].isLowerCase()
}

private fun isAbbreviationBefore(text: String, dot: Int): Boolean {
    var s = dot
    while (s > 0 && (text[s - 1].isLetter() || text[s - 1] == '.')) s--
    if (s >= dot) return false
    val word = text.substring(s, dot)
    if (word.length == 1) return word[0].isUpperCase()
    return word.lowercase(Locale.ROOT) in SENTENCE_ABBREVIATIONS
}

private fun addSentenceSpan(text: String, from: Int, to: Int, out: MutableList<IntRange>) {
    var a = from
    var b = to
    while (a < b && text[a].isWhitespace()) a++
    while (b > a && text[b - 1].isWhitespace()) b--
    if (a >= b) return
    var s = a
    while (b - s > MAX_SENTENCE_CHARS) {
        val limit = s + MAX_SENTENCE_CHARS
        var cut = -1
        var k = limit
        while (k > s + MAX_SENTENCE_CHARS / 3) {
            val ch = text[k - 1]
            if (ch == ';' || ch == ':' || ch == ',' || ch == '\u2014') {
                cut = k
                break
            }
            k--
        }
        if (cut < 0) {
            k = limit
            while (k > s + 1) {
                if (text[k - 1].isWhitespace()) {
                    cut = k
                    break
                }
                k--
            }
        }
        if (cut < 0) cut = limit
        emitTrimmedSpan(text, s, cut, out)
        s = cut
    }
    emitTrimmedSpan(text, s, b, out)
}

private fun emitTrimmedSpan(text: String, from: Int, to: Int, out: MutableList<IntRange>) {
    var a = from
    var b = to
    while (a < b && text[a].isWhitespace()) a++
    while (b > a && text[b - 1].isWhitespace()) b--
    if (a >= b) return
    var speakable = false
    for (k in a until b) {
        if (text[k].isLetterOrDigit()) {
            speakable = true
            break
        }
    }
    if (speakable) out.add(a until b)
}


private const val SENTENCE_PAUSE_MS = 250
private const val LINE_PAUSE_MS = 400
private const val PARAGRAPH_PAUSE_MS = 600
private const val SPLIT_PAUSE_MS = 120

/**
 * The silence (ms) after each sentence of [spans] (from [sentenceSpans] of [text]): about 250 ms between
 * sentences, 600 ms between paragraphs, a breath where a very long sentence was cut.
 */
internal fun sentencePauses(text: String, spans: List<IntRange>): IntArray {
    val out = IntArray(spans.size) { SENTENCE_PAUSE_MS }
    for (k in 0 until spans.size - 1) {
        val endChar = text[spans[k].last]
        var newlines = 0
        for (p in spans[k].last + 1 until spans[k + 1].first) {
            if (text[p] == '\n') newlines++
        }
        val sentenceEnd = endChar == '.' || endChar == '!' || endChar == '?' || endChar == '\u2026' ||
            SENTENCE_CLOSERS.indexOf(endChar) >= 0
        out[k] = when {
            newlines >= 2 -> PARAGRAPH_PAUSE_MS
            newlines == 1 -> LINE_PAUSE_MS
            sentenceEnd -> SENTENCE_PAUSE_MS
            else -> SPLIT_PAUSE_MS
        }
    }
    return out
}

// ---------------------------------------------------------------------------
// Voices
// ---------------------------------------------------------------------------

private const val MAX_VOICE_CHOICES = 8
private const val READ_ALOUD_PREFS = "leafwhirl_read_aloud"
private const val KEY_READ_ALOUD_VOICE = "read_aloud_voice"
private const val PREVIEW_LINE = "This is how I'll read your story."
private const val TTS_SETTINGS_ACTION = "com.android.settings.TTS_SETTINGS"

/** One English voice offered in the picker; [label] is friendly, e.g. "British English · Voice 2 · Natural (online)". */
internal class ReadAloudVoice(val name: String, val label: String, val quality: Int, val network: Boolean)

private class VoicePlan(
    val byName: Map<String, Voice>,
    val options: List<ReadAloudVoice>,
    val auto: Voice?,
    val bestLocal: Voice?,
    val active: Voice?,
    val chosen: String?,
    val suggestBetter: Boolean
)

private fun readAloudPrefs(context: Context): SharedPreferences =
    context.applicationContext.getSharedPreferences(READ_ALOUD_PREFS, Context.MODE_PRIVATE)

/** True when the phone has a working internet connection (online voices need one). Never throws. */
private fun readAloudOnline(context: Context): Boolean = runCatching {
    val cm: ConnectivityManager? = context.getSystemService(ConnectivityManager::class.java)
    val network = cm?.activeNetwork
    val caps = if (cm != null && network != null) cm.getNetworkCapabilities(network) else null
    caps != null &&
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}.getOrDefault(false)

private fun openTtsSettings(context: Context) {
    runCatching {
        context.startActivity(Intent(TTS_SETTINGS_ACTION).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** Upper-case ISO-3 country ("GBR"), or the plain country code when there is none. */
private fun countryKey(locale: Locale): String {
    val iso3 = runCatching { locale.isO3Country }.getOrNull()
    val key = if (iso3.isNullOrEmpty()) locale.country else iso3
    return key.uppercase(Locale.ROOT)
}

private fun isEnglishVoice(v: Voice): Boolean {
    val language = runCatching { v.locale?.language }.getOrNull() ?: return false
    return language == "en" || language == "eng"
}

private fun isVoiceInstalled(v: Voice): Boolean {
    val features: Set<String>? = runCatching { v.features }.getOrNull()
    return features == null || !features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)
}

/** Quality first (a better tier always wins), then the phone's own country, then an online voice. */
private fun voiceScore(v: Voice, country: String): Int {
    var score = v.quality.coerceIn(0, 1_000) * 10
    val vl: Locale? = v.locale
    if (vl != null && country.isNotEmpty() && countryKey(vl) == country) score += 600
    if (v.isNetworkConnectionRequired) score += 200
    return score
}

private fun englishVariantName(locale: Locale?): String {
    if (locale == null) return "English"
    return when (countryKey(locale)) {
        "USA" -> "American English"
        "GBR" -> "British English"
        "IND" -> "Indian English"
        "AUS" -> "Australian English"
        "CAN" -> "Canadian English"
        "IRL" -> "Irish English"
        "NZL" -> "New Zealand English"
        "ZAF" -> "South African English"
        "NGA" -> "Nigerian English"
        "SGP" -> "Singapore English"
        else -> {
            val country = runCatching { locale.getDisplayCountry(Locale.ENGLISH) }.getOrNull()
            if (country.isNullOrBlank()) "English" else "English ($country)"
        }
    }
}

private fun qualityWord(quality: Int): String = when {
    quality >= Voice.QUALITY_VERY_HIGH -> "Natural"
    quality >= Voice.QUALITY_HIGH -> "Clear"
    quality >= Voice.QUALITY_NORMAL -> "Standard"
    else -> "Basic"
}

/** The same speaker is often offered twice ("…-local" and "…-network"); both get the same number. */
private fun speakerKey(name: String): String = name.removeSuffix("-local").removeSuffix("-network")

/**
 * Lists the installed English voices, ranks them and sets the one to use ([saved] when it is still there,
 * else the best). Slow (binder calls): run on Dispatchers.Default.
 */
private fun planVoices(engine: TextToSpeech, allowNetwork: Boolean, saved: String?): VoicePlan {
    val all: Set<Voice?> = runCatching { engine.voices }.getOrNull() ?: emptySet()
    val usable = ArrayList<Voice>()
    for (item in all) {
        val v = item ?: continue
        val name: String? = v.name
        if (name.isNullOrEmpty()) continue
        if (!isEnglishVoice(v) || !isVoiceInstalled(v)) continue
        usable.add(v)
    }
    val country = countryKey(Locale.getDefault())
    val ranked = usable.sortedWith(compareByDescending<Voice> { voiceScore(it, country) }.thenBy { it.name })
    val allowed = if (allowNetwork) ranked else ranked.filter { !it.isNetworkConnectionRequired }
    val bestLocal = ranked.firstOrNull { !it.isNetworkConnectionRequired }
    val auto = allowed.firstOrNull()
    val savedVoice = if (saved == null) null else allowed.firstOrNull { it.name == saved }
    val wanted = savedVoice ?: auto

    val shown = ArrayList<Voice>(allowed.take(MAX_VOICE_CHOICES))
    if (savedVoice != null && !shown.contains(savedVoice)) {
        if (shown.size >= MAX_VOICE_CHOICES) shown.removeAt(shown.size - 1)
        shown.add(savedVoice)
    }
    // Stable numbering: the speakers of one accent are numbered by their engine name, so "Voice 2" stays "Voice 2".
    val numbers = HashMap<String, Int>()
    val byAccent = usable.groupBy { englishVariantName(it.locale) }
    for ((accent, group) in byAccent) {
        val speakers = group.map { speakerKey(it.name) }.distinct().sorted()
        for ((i, speaker) in speakers.withIndex()) numbers["$accent|$speaker"] = i + 1
    }
    val options = shown.map { v ->
        val accent = englishVariantName(v.locale)
        val number = numbers["$accent|${speakerKey(v.name)}"] ?: 1
        val online = if (v.isNetworkConnectionRequired) " (online)" else ""
        ReadAloudVoice(
            name = v.name,
            label = "$accent \u00B7 Voice $number \u00B7 ${qualityWord(v.quality)}$online",
            quality = v.quality,
            network = v.isNetworkConnectionRequired
        )
    }

    var active: Voice? = null
    if (wanted != null && runCatching { engine.setVoice(wanted) }.getOrDefault(TextToSpeech.ERROR) == TextToSpeech.SUCCESS) {
        active = wanted
    }
    if (active == null && bestLocal != null && bestLocal !== wanted &&
        runCatching { engine.setVoice(bestLocal) }.getOrDefault(TextToSpeech.ERROR) == TextToSpeech.SUCCESS
    ) {
        active = bestLocal
    }
    if (active == null) active = runCatching { engine.voice }.getOrNull()

    return VoicePlan(
        byName = allowed.associateBy { it.name },
        options = options,
        auto = auto,
        bestLocal = bestLocal,
        active = active,
        chosen = savedVoice?.name,
        suggestBetter = auto != null && auto.quality < Voice.QUALITY_HIGH
    )
}

// ---------------------------------------------------------------------------
// The engine (main thread; engine setup and the voice list run on Dispatchers.Default)
// ---------------------------------------------------------------------------

private const val READ_AHEAD = 2
private const val GENTLE_STOP_FALLBACK_MS = 30_000L
private const val BASE_SPEECH_RATE = 0.92f
private const val BASE_PITCH = 0.97f

private const val UTTERANCE_STARTED = 0
private const val UTTERANCE_DONE = 1
private const val UTTERANCE_FAILED = 2

private class ReadAloudEngine(context: Context, private val state: ReadAloudState) {
    private val appContext: Context = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var ready = false
    var released = false
        private set
    private var generation = 0
    private var sentences: List<String> = emptyList()
    private var pauses: IntArray = IntArray(0)
    private var nextToQueue = 0
    private var resumeIndex = 0
    private var rate = BASE_SPEECH_RATE
    private var stopAfterCurrent = false

    private var voiceByName: Map<String, Voice> = emptyMap()
    private var autoVoice: Voice? = null
    private var bestLocal: Voice? = null
    private var activeVoice: Voice? = null
    private var networkFailed = false
    private var previewing = false
    private var previewDirty = false

    private val gentleStopFallback = Runnable {
        if (stopAfterCurrent) {
            stopAfterCurrent = false
            pause()
        }
    }

    private val progress = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) {
            post(utteranceId, UTTERANCE_STARTED, 0)
        }

        override fun onDone(utteranceId: String?) {
            post(utteranceId, UTTERANCE_DONE, 0)
        }

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) {
            post(utteranceId, UTTERANCE_FAILED, TextToSpeech.ERROR)
        }

        override fun onError(utteranceId: String?, errorCode: Int) {
            post(utteranceId, UTTERANCE_FAILED, errorCode)
        }
    }

    /** Called on a TTS binder thread; everything else happens on the main thread. */
    private fun post(utteranceId: String?, kind: Int, errorCode: Int) {
        val parts = utteranceId?.split(':') ?: return
        if (parts.size != 3 || parts[0] != "ra") return
        val gen = parts[1].toIntOrNull() ?: return
        val idx = parts[2].toIntOrNull() ?: return
        main.post {
            when (kind) {
                UTTERANCE_STARTED -> onUtteranceStart(gen, idx)
                UTTERANCE_DONE -> onUtteranceDone(gen, idx)
                else -> onUtteranceError(gen, idx, errorCode)
            }
        }
    }

    /** Creates and sets up the engine once. False when there is no engine or no English voice. */
    suspend fun prepare(): Boolean {
        if (released) return false
        if (ready) return true
        if (tts != null) return false
        val init = CompletableDeferred<Int>()
        val created = runCatching {
            TextToSpeech(appContext, TextToSpeech.OnInitListener { status -> init.complete(status) })
        }.getOrNull() ?: return false
        tts = created
        val status = withTimeoutOrNull(10_000L) { init.await() }
        if (released) return false
        if (status != TextToSpeech.SUCCESS) {
            shutdownEngine()
            return false
        }
        val configured = withContext(Dispatchers.Default) { configure(created) }
        if (released) return false
        if (!configured) {
            shutdownEngine()
            return false
        }
        runCatching { created.setOnUtteranceProgressListener(progress) }
        ready = true
        return true
    }

    private fun configure(engine: TextToSpeech): Boolean = runCatching {
        engine.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        )
        val locale = pickLocale(engine)
        if (locale == null) {
            false
        } else {
            runCatching { engine.setSpeechRate(rate) }
            runCatching { engine.setPitch(BASE_PITCH) }
            true
        }
    }.getOrDefault(false)

    private fun pickLocale(engine: TextToSpeech): Locale? {
        val candidates = ArrayList<Locale>()
        val def = Locale.getDefault()
        if (def.language == "en") candidates.add(def)
        candidates.add(Locale.US)
        candidates.add(Locale.UK)
        for (loc in candidates) {
            val available = runCatching { engine.isLanguageAvailable(loc) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
            if (available >= TextToSpeech.LANG_AVAILABLE) {
                val set = runCatching { engine.setLanguage(loc) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
                if (set >= TextToSpeech.LANG_AVAILABLE) return loc
            }
        }
        return null
    }

    /** Re-reads the voice list and picks the voice (the saved choice, else the best); slow parts off the main thread. */
    suspend fun refreshVoices() {
        val engine = tts ?: return
        if (!ready || released) return
        val networkAllowed = !networkFailed
        val plan = withContext(Dispatchers.Default) {
            val saved = runCatching { readAloudPrefs(appContext).getString(KEY_READ_ALOUD_VOICE, null) }.getOrNull()
            val online = networkAllowed && readAloudOnline(appContext)
            planVoices(engine, online, saved)
        }
        if (released || tts !== engine) return
        voiceByName = plan.byName
        autoVoice = plan.auto
        bestLocal = plan.bestLocal
        activeVoice = plan.active
        previewDirty = false
        state.voices = plan.options
        state.chosenVoice = plan.chosen
        state.suggestBetterVoice = plan.suggestBetter
    }

    fun start(list: List<String>, pauseList: IntArray, from: Int) {
        val engine = tts ?: return
        if (!ready || released || list.isEmpty()) return
        sentences = list
        pauses = pauseList
        generation++
        stopAfterCurrent = false
        previewing = false
        main.removeCallbacks(gentleStopFallback)
        if (previewDirty) {
            previewDirty = false
            val v = activeVoice
            if (v != null) runCatching { engine.setVoice(v) }
        }
        val first = from.coerceIn(0, list.size - 1)
        nextToQueue = first
        resumeIndex = first
        runCatching { engine.setSpeechRate(rate) }
        runCatching { engine.setPitch(BASE_PITCH) }
        enqueue(engine, true)
        while (nextToQueue < sentences.size && nextToQueue <= first + READ_AHEAD) enqueue(engine, false)
        state.currentSentence = first
        state.status = ReadAloudStatus.PLAYING
    }

    /** Queues one sentence and the short silence after it (none after the last one). */
    private fun enqueue(engine: TextToSpeech, flush: Boolean) {
        val i = nextToQueue
        if (i >= sentences.size) return
        nextToQueue = i + 1
        val spoken = sentences[i].replace('_', ' ').replace('*', ' ')
        runCatching {
            engine.speak(spoken, if (flush) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, "ra:$generation:$i")
        }
        if (i < sentences.size - 1) {
            val pause = if (i < pauses.size) pauses[i] else SENTENCE_PAUSE_MS
            runCatching { engine.playSilentUtterance(pause.toLong(), TextToSpeech.QUEUE_ADD, "rs:$generation:$i") }
        }
    }

    private fun onUtteranceStart(gen: Int, idx: Int) {
        if (gen != generation || state.status != ReadAloudStatus.PLAYING) return
        resumeIndex = idx
        state.currentSentence = idx
        val engine = tts ?: return
        while (nextToQueue < sentences.size && nextToQueue <= idx + READ_AHEAD) enqueue(engine, false)
    }

    private fun onUtteranceDone(gen: Int, idx: Int) {
        if (gen != generation || state.status != ReadAloudStatus.PLAYING) return
        if (idx >= sentences.size - 1) {
            finish()
            return
        }
        resumeIndex = idx + 1
        if (stopAfterCurrent) {
            stopAfterCurrent = false
            main.removeCallbacks(gentleStopFallback)
            generation++
            runCatching { tts?.stop() }
            state.currentSentence = resumeIndex
            state.status = ReadAloudStatus.PAUSED
            return
        }
        val engine = tts ?: return
        while (nextToQueue < sentences.size && nextToQueue <= idx + 1 + READ_AHEAD) enqueue(engine, false)
    }

    /** An online voice failed (no signal, timeout): carry on from the same sentence with the best voice on the phone. */
    private fun onUtteranceError(gen: Int, idx: Int, errorCode: Int) {
        if (gen != generation || state.status != ReadAloudStatus.PLAYING) return
        val engine = tts ?: return
        val current = activeVoice
        val local = bestLocal
        val networkError = errorCode == TextToSpeech.ERROR_NETWORK || errorCode == TextToSpeech.ERROR_NETWORK_TIMEOUT
        val onNetworkVoice = current != null && current.isNetworkConnectionRequired
        if ((networkError || onNetworkVoice) && local != null && current?.name != local.name) {
            networkFailed = true
            val auto = autoVoice
            if (auto == null || auto.isNetworkConnectionRequired) autoVoice = local
            activeVoice = local
            previewDirty = false
            state.suggestBetterVoice = local.quality < Voice.QUALITY_HIGH
            runCatching { engine.setVoice(local) }
            start(sentences, pauses, idx)
            return
        }
        onUtteranceDone(gen, idx)
    }

    private fun finish() {
        generation++
        stopAfterCurrent = false
        main.removeCallbacks(gentleStopFallback)
        resumeIndex = 0
        state.currentSentence = -1
        state.status = ReadAloudStatus.IDLE
    }

    fun pause() {
        if (state.status != ReadAloudStatus.PLAYING) {
            stopPreview()
            return
        }
        generation++
        stopAfterCurrent = false
        main.removeCallbacks(gentleStopFallback)
        runCatching { tts?.stop() }
        state.currentSentence = resumeIndex
        state.status = ReadAloudStatus.PAUSED
    }

    fun resume() {
        if (state.status != ReadAloudStatus.PAUSED) return
        start(sentences, pauses, resumeIndex)
    }

    fun stop() {
        if (state.status != ReadAloudStatus.PLAYING && state.status != ReadAloudStatus.PAUSED) {
            stopPreview()
            return
        }
        generation++
        runCatching { tts?.stop() }
        finish()
    }

    /** [multiplier] is the reader's speed choice; it multiplies the calm base rate. */
    fun setRate(multiplier: Float) {
        rate = BASE_SPEECH_RATE * multiplier
        if (state.status == ReadAloudStatus.PLAYING) {
            runCatching { tts?.stop() }
            start(sentences, pauses, resumeIndex)
        }
    }

    /** Speaks the preview line with voice [name] (pausing the story first). */
    fun preview(name: String) {
        val engine = tts ?: return
        if (!ready || released) return
        val v = voiceByName[name] ?: return
        if (state.status == ReadAloudStatus.PLAYING) pause()
        runCatching { engine.stop() }
        runCatching { engine.setVoice(v) }
        runCatching { engine.setSpeechRate(rate) }
        runCatching { engine.setPitch(BASE_PITCH) }
        previewDirty = true
        previewing = true
        runCatching { engine.speak(PREVIEW_LINE, TextToSpeech.QUEUE_FLUSH, null, "pv:$generation") }
    }

    private fun stopPreview() {
        if (!previewing) return
        previewing = false
        runCatching { tts?.stop() }
    }

    /** Keeps voice [name] (null = Automatic) in the control's prefs and reads on with it. */
    fun chooseVoice(name: String?) {
        val engine = tts ?: return
        if (!ready || released) return
        val target: Voice? = if (name == null) autoVoice else voiceByName[name]
        if (name != null && target == null) return
        runCatching {
            val editor = readAloudPrefs(appContext).edit()
            if (name == null) editor.remove(KEY_READ_ALOUD_VOICE) else editor.putString(KEY_READ_ALOUD_VOICE, name)
            editor.apply()
        }
        state.chosenVoice = name
        if (target != null) {
            if (target.isNetworkConnectionRequired) networkFailed = false
            activeVoice = target
            runCatching { engine.setVoice(target) }
        }
        previewDirty = false
        if (state.status == ReadAloudStatus.PLAYING) {
            runCatching { engine.stop() }
            start(sentences, pauses, resumeIndex)
        } else {
            stopPreview()
        }
    }

    /** Sleep timer: lets the current sentence finish, then pauses. */
    fun gentleStop() {
        if (state.status != ReadAloudStatus.PLAYING) return
        stopAfterCurrent = true
        main.removeCallbacks(gentleStopFallback)
        main.postDelayed(gentleStopFallback, GENTLE_STOP_FALLBACK_MS)
    }

    private fun shutdownEngine() {
        val engine = tts
        tts = null
        ready = false
        if (engine != null) {
            runCatching { engine.stop() }
            runCatching { engine.shutdown() }
        }
    }

    fun release() {
        released = true
        generation++
        stopAfterCurrent = false
        previewing = false
        main.removeCallbacksAndMessages(null)
        shutdownEngine()
    }
}

private class SentenceCache {
    var text: String? = null
    var sentences: List<String> = emptyList()
    var pauses: IntArray = IntArray(0)
}

private val READ_SPEEDS = floatArrayOf(0.8f, 1f, 1.2f)
private val READ_SPEED_LABELS = arrayOf("0.8\u00D7", "1\u00D7", "1.2\u00D7")
private val SLEEP_MINUTES = intArrayOf(0, 5, 10, 15)

// ---------------------------------------------------------------------------
// The pill
// ---------------------------------------------------------------------------

/** "Read it to me" for [text]; works on its own (it keeps its own [ReadAloudState]). */
@Composable
fun ReadAloudControl(text: String, palette: ThemePalette, calmMotion: Boolean, modifier: Modifier = Modifier) {
    val state = rememberReadAloudState()
    ReadAloudControl(text = text, palette = palette, calmMotion = calmMotion, state = state, modifier = modifier)
}

/** As above, sharing [state] so the reader can highlight [ReadAloudState.currentSentence]. */
@Composable
fun ReadAloudControl(
    text: String,
    palette: ThemePalette,
    calmMotion: Boolean,
    state: ReadAloudState,
    modifier: Modifier = Modifier,
    // v3.4.0: the open-book reader keeps its chrome one line tall; the hint still shows in the voice picker.
    showVoiceHint: Boolean = true
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val engine = remember(state) { ReadAloudEngine(context, state) }
    val cache = remember { SentenceCache() }
    val latestText by rememberUpdatedState(text)
    var speedIndex by remember { mutableIntStateOf(1) }
    var sleepIndex by remember { mutableIntStateOf(0) }
    var showVoices by remember { mutableStateOf(false) }

    DisposableEffect(engine) {
        onDispose {
            engine.release()
            state.currentSentence = -1
            state.status = ReadAloudStatus.IDLE
        }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, engine) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) engine.pause()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(text) {
        engine.stop()
    }
    LaunchedEffect(sleepIndex) {
        val minutes = SLEEP_MINUTES[sleepIndex]
        if (minutes > 0) {
            delay(minutes * 60_000L)
            engine.gentleStop()
            sleepIndex = 0
        }
    }

    fun startReading() {
        if (state.status != ReadAloudStatus.IDLE) return
        state.status = ReadAloudStatus.PREPARING
        val wanted = text
        scope.launch {
            if (cache.text != wanted) {
                val split = withContext(Dispatchers.Default) {
                    val spans = sentenceSpans(wanted)
                    Pair(spans.map { wanted.substring(it.first, it.last + 1) }, sentencePauses(wanted, spans))
                }
                cache.text = wanted
                cache.sentences = split.first
                cache.pauses = split.second
            }
            val list = cache.sentences
            val pauses = cache.pauses
            if (list.isEmpty()) {
                state.status = ReadAloudStatus.IDLE
                return@launch
            }
            val ok = engine.prepare()
            if (engine.released) return@launch
            if (!ok) {
                state.status = ReadAloudStatus.UNAVAILABLE
                return@launch
            }
            engine.refreshVoices()
            if (engine.released) return@launch
            // The app went to the background (or the text changed) while the voice was being set up: don't start.
            if (latestText != wanted || !lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                state.status = ReadAloudStatus.IDLE
                return@launch
            }
            engine.setRate(READ_SPEEDS[speedIndex])
            engine.start(list, pauses, 0)
        }
    }

    val status = state.status
    if (status == ReadAloudStatus.UNAVAILABLE) {
        // v3.5.2: no engine or no English voice yet. A tap opens the phone's text-to-speech settings (where a voice can
        // be added) and lets "Read it to me" try again afterwards, instead of a dead end for the rest of the story.
        Text(
            text = "Read aloud isn't available on this phone",
            color = palette.secondaryText.copy(alpha = 0.85f),
            fontFamily = FontFamily.Serif,
            fontStyle = FontStyle.Italic,
            fontSize = 12.sp,
            maxLines = 1,
            modifier = modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(50))
                .clickable(role = Role.Button, onClickLabel = "Open text-to-speech settings") {
                    state.status = ReadAloudStatus.IDLE
                    openTtsSettings(context)
                }
                .padding(horizontal = 4.dp, vertical = 8.dp)
        )
    } else {
        val shape = RoundedCornerShape(50)
        val active = status == ReadAloudStatus.PLAYING || status == ReadAloudStatus.PAUSED
        val sizing = if (calmMotion) {
            Modifier
        } else {
            Modifier.animateContentSize(spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow))
        }
        Column(modifier.then(sizing), horizontalAlignment = Alignment.CenterHorizontally) {
            if (!active) {
                val preparing = status == ReadAloudStatus.PREPARING
                Row(
                    Modifier
                        .minimumInteractiveComponentSize()
                        .clip(shape)
                        .border(1.dp, palette.accentGold.copy(alpha = 0.5f), shape)
                        .clickable(enabled = !preparing, role = Role.Button) {
                            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                            startReading()
                        }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.RecordVoiceOver,
                        contentDescription = null,
                        tint = palette.accentGold,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = if (preparing) "Finding a voice\u2026" else "Read it to me",
                        color = if (preparing) palette.secondaryText.copy(alpha = 0.7f) else palette.secondaryText,
                        fontFamily = FontFamily.Serif,
                        fontSize = 13.sp,
                        maxLines = 1
                    )
                }
            } else {
                val playing = status == ReadAloudStatus.PLAYING
                // v3.6.4: a 48dp pill (was 38) so every control in it has a 48dp touch target: 40dp play/pause and
                // stop, chips at least 48 x 40 (the pill's 4dp edge completes their height).
                Row(
                    Modifier
                        .clip(shape)
                        .background(palette.accentGold.copy(alpha = 0.08f))
                        .border(1.dp, palette.accentGold.copy(alpha = 0.5f), shape)
                        .padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(listOf(palette.goldButtonStart, palette.goldButtonEnd)))
                            .clickable(role = Role.Button) {
                                view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                if (playing) engine.pause() else engine.resume()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (playing) "Pause reading" else "Resume reading",
                            tint = palette.onAccent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(Modifier.width(9.dp))
                    ListeningBars(
                        animate = playing && !calmMotion,
                        color = palette.accentGold,
                        modifier = Modifier
                            .width(15.dp)
                            .height(14.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    ReadAloudChip(onClick = {
                        val next = (speedIndex + 1) % READ_SPEEDS.size
                        speedIndex = next
                        engine.setRate(READ_SPEEDS[next])
                    }) {
                        Text(
                            text = READ_SPEED_LABELS[speedIndex],
                            color = palette.secondaryText,
                            fontFamily = FontFamily.Serif,
                            fontSize = 14.sp,
                            maxLines = 1
                        )
                    }
                    if (state.voices.isNotEmpty()) {
                        ReadAloudChip(onClick = { showVoices = true }) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Rounded.RecordVoiceOver,
                                    contentDescription = null,
                                    tint = palette.secondaryText.copy(alpha = 0.75f),
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = "Voice",
                                    color = palette.secondaryText,
                                    fontFamily = FontFamily.Serif,
                                    fontSize = 14.sp,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                    ReadAloudChip(onClick = {
                        sleepIndex = (sleepIndex + 1) % SLEEP_MINUTES.size
                    }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.NightsStay,
                                contentDescription = "Sleep timer",
                                tint = if (sleepIndex == 0) palette.secondaryText.copy(alpha = 0.75f) else palette.accentGold,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (sleepIndex == 0) "Off" else "${SLEEP_MINUTES[sleepIndex]}m",
                                color = palette.secondaryText,
                                fontFamily = FontFamily.Serif,
                                fontSize = 14.sp,
                                maxLines = 1
                            )
                        }
                    }
                    Spacer(Modifier.width(4.dp))
                    Box(
                        Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button) {
                                view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                sleepIndex = 0
                                engine.stop()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Stop reading",
                            tint = palette.secondaryText,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                if (showVoiceHint && state.suggestBetterVoice) {
                    BetterVoiceHint(palette = palette, onOpenSettings = { openTtsSettings(context) })
                }
            }
        }
    }

    if (showVoices && state.voices.isNotEmpty()) {
        VoicePickerDialog(
            voices = state.voices,
            chosen = state.chosenVoice,
            suggestBetter = state.suggestBetterVoice,
            palette = palette,
            onPreview = { name -> engine.preview(name) },
            onChoose = { name ->
                view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                engine.chooseVoice(name)
                showVoices = false
            },
            onOpenSettings = { openTtsSettings(context) },
            onDismiss = { showVoices = false }
        )
    }
}

/** One quiet line under the pill when the phone only has a robotic-sounding voice. */
@Composable
private fun BetterVoiceHint(palette: ThemePalette, onOpenSettings: () -> Unit) {
    Column(
        Modifier
            .widthIn(max = 300.dp)
            .padding(start = 6.dp, end = 6.dp, top = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "For a more natural voice, add a high-quality English voice in your phone's text-to-speech settings",
            color = palette.secondaryText.copy(alpha = 0.8f),
            fontFamily = FontFamily.Serif,
            fontStyle = FontStyle.Italic,
            fontSize = 13.sp,
            lineHeight = 17.sp,
            textAlign = TextAlign.Center
        )
        Text(
            text = "Open settings",
            color = palette.accentGold,
            fontFamily = FontFamily.Serif,
            fontSize = 13.sp,
            maxLines = 1,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(50))
                .clickable(role = Role.Button, onClick = onOpenSettings)
                .padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun VoicePickerDialog(
    voices: List<ReadAloudVoice>,
    chosen: String?,
    suggestBetter: Boolean,
    palette: ThemePalette,
    onPreview: (String) -> Unit,
    onChoose: (String?) -> Unit,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        val shape = RoundedCornerShape(20.dp)
        Column(
            Modifier
                .widthIn(max = 380.dp)
                .fillMaxWidth()
                .clip(shape)
                .background(palette.cardSurface)
                .border(1.dp, palette.accentGold.copy(alpha = 0.45f), shape)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 18.dp)
        ) {
            Text(
                text = "Choose a voice",
                color = palette.primaryText,
                fontFamily = FontFamily.Serif,
                fontSize = 19.sp,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Tap \u25B6 to hear a voice, tap its name to keep it.",
                color = palette.secondaryText,
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            Spacer(Modifier.height(12.dp))
            VoiceRow(
                label = "Automatic \u00B7 the most natural voice available",
                selected = chosen == null,
                palette = palette,
                onChoose = { onChoose(null) },
                onPreview = null
            )
            for (v in voices) {
                key(v.name) {
                    VoiceRow(
                        label = v.label,
                        selected = chosen == v.name,
                        palette = palette,
                        onChoose = { onChoose(v.name) },
                        onPreview = { onPreview(v.name) }
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (suggestBetter) "Add a more natural voice" else "More voices",
                    color = palette.accentGold,
                    fontFamily = FontFamily.Serif,
                    fontSize = 13.sp,
                    maxLines = 1,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(50))
                        .clickable(role = Role.Button, onClick = onOpenSettings)
                        .padding(horizontal = 8.dp, vertical = 8.dp)
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = "Done",
                    color = palette.primaryText,
                    fontFamily = FontFamily.Serif,
                    fontSize = 14.sp,
                    maxLines = 1,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(50))
                        .clickable(role = Role.Button, onClick = onDismiss)
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun VoiceRow(
    label: String,
    selected: Boolean,
    palette: ThemePalette,
    onChoose: () -> Unit,
    onPreview: (() -> Unit)?
) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .clip(shape)
            .background(if (selected) palette.accentGold.copy(alpha = 0.12f) else Color.Transparent)
            .clickable(role = Role.RadioButton, onClick = onChoose)
            .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(18.dp), contentAlignment = Alignment.Center) {
            if (selected) {
                Icon(
                    Icons.Rounded.Check,
                    contentDescription = "Chosen",
                    tint = palette.accentGold,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            color = if (selected) palette.primaryText else palette.secondaryText,
            fontFamily = FontFamily.Serif,
            fontSize = 14.sp,
            lineHeight = 18.sp,
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 6.dp)
        )
        if (onPreview != null) {
            Box(
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onPreview),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.PlayArrow,
                    contentDescription = "Hear this voice",
                    tint = palette.accentGold,
                    modifier = Modifier.size(20.dp)
                )
            }
        } else {
            Spacer(Modifier.size(48.dp))
        }
    }
}

@Composable
private fun ReadAloudChip(onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier
            .sizeIn(minWidth = 48.dp, minHeight = 40.dp)
            .clip(RoundedCornerShape(50))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

/** Three soft bars; they only move while the voice is speaking (and never with calm motion). */
@Composable
private fun ListeningBars(animate: Boolean, color: Color, modifier: Modifier = Modifier) {
    if (animate) {
        val transition = rememberInfiniteTransition(label = "readAloudBars")
        val phase = transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(durationMillis = 1400, easing = LinearEasing), RepeatMode.Restart),
            label = "readAloudPhase"
        )
        Canvas(modifier) { drawListeningBars(phase.value, color) }
    } else {
        Canvas(modifier) { drawListeningBars(-1f, color) }
    }
}

private val BAR_REST = floatArrayOf(0.45f, 0.8f, 0.55f)
private val BAR_FREQ = floatArrayOf(1f, 2f, 1f)
private val BAR_OFFSET = floatArrayOf(0f, 0.3f, 0.55f)
private const val TWO_PI_F = 6.2831855f

private fun DrawScope.drawListeningBars(phase: Float, color: Color) {
    val barW = size.width / 5f
    val radius = CornerRadius(barW / 2f, barW / 2f)
    for (i in 0 until 3) {
        val f = if (phase < 0f) {
            BAR_REST[i]
        } else {
            0.3f + 0.7f * (0.5f + 0.5f * sin((phase * BAR_FREQ[i] + BAR_OFFSET[i]) * TWO_PI_F))
        }
        val h = (size.height * f).coerceAtLeast(barW)
        drawRoundRect(
            color = color.copy(alpha = if (phase < 0f) 0.6f else 0.9f),
            topLeft = Offset(i * 2f * barW, (size.height - h) / 2f),
            size = Size(barW, h),
            cornerRadius = radius
        )
    }
}
