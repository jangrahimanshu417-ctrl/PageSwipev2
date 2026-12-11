package com.pageswipe.app

import android.content.Context
import android.media.AudioAttributes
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
// with pause / resume, 0.8× · 1× · 1.2× and a gentle sleep timer. Nothing leaves the phone.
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

// ---------------------------------------------------------------------------
// The engine (main thread, except the one-time voice setup)
// ---------------------------------------------------------------------------

private const val READ_AHEAD = 2
private const val GENTLE_STOP_FALLBACK_MS = 30_000L

private class ReadAloudEngine(context: Context, private val state: ReadAloudState) {
    private val appContext: Context = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var ready = false
    var released = false
        private set
    private var generation = 0
    private var sentences: List<String> = emptyList()
    private var nextToQueue = 0
    private var resumeIndex = 0
    private var rate = 1f
    private var stopAfterCurrent = false

    private val gentleStopFallback = Runnable {
        if (stopAfterCurrent) {
            stopAfterCurrent = false
            pause()
        }
    }

    private val progress = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) {
            post(utteranceId, true)
        }

        override fun onDone(utteranceId: String?) {
            post(utteranceId, false)
        }

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) {
            post(utteranceId, false)
        }
    }

    /** Called on a TTS binder thread; everything else happens on the main thread. */
    private fun post(utteranceId: String?, started: Boolean) {
        val parts = utteranceId?.split(':') ?: return
        if (parts.size != 3 || parts[0] != "ra") return
        val gen = parts[1].toIntOrNull() ?: return
        val idx = parts[2].toIntOrNull() ?: return
        main.post {
            if (started) onUtteranceStart(gen, idx) else onUtteranceDone(gen, idx)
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
            val current: Voice? = runCatching { engine.voice }.getOrNull()
            if (current == null || current.isNetworkConnectionRequired) {
                val local = pickLocalVoice(engine, locale)
                if (local != null) runCatching { engine.setVoice(local) }
            }
            engine.setSpeechRate(rate)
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

    private fun pickLocalVoice(engine: TextToSpeech, locale: Locale): Voice? {
        val voices: Set<Voice> = runCatching { engine.voices }.getOrNull() ?: return null
        var best: Voice? = null
        var bestScore = Int.MIN_VALUE
        for (v in voices) {
            val vl: Locale = v.locale ?: continue
            if (vl.language != locale.language) continue
            if (v.isNetworkConnectionRequired) continue
            val features: Set<String>? = v.features
            if (features != null && features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)) continue
            val score = (if (vl.country == locale.country) 10_000 else 0) + v.quality
            if (score > bestScore) {
                bestScore = score
                best = v
            }
        }
        return best
    }

    fun start(list: List<String>, from: Int) {
        val engine = tts ?: return
        if (!ready || released || list.isEmpty()) return
        sentences = list
        generation++
        stopAfterCurrent = false
        main.removeCallbacks(gentleStopFallback)
        val first = from.coerceIn(0, list.size - 1)
        nextToQueue = first
        resumeIndex = first
        runCatching { engine.setSpeechRate(rate) }
        enqueue(engine, true)
        while (nextToQueue < sentences.size && nextToQueue <= first + READ_AHEAD) enqueue(engine, false)
        state.currentSentence = first
        state.status = ReadAloudStatus.PLAYING
    }

    private fun enqueue(engine: TextToSpeech, flush: Boolean) {
        val i = nextToQueue
        if (i >= sentences.size) return
        nextToQueue = i + 1
        val spoken = sentences[i].replace('_', ' ').replace('*', ' ')
        runCatching {
            engine.speak(spoken, if (flush) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, "ra:$generation:$i")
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

    private fun finish() {
        generation++
        stopAfterCurrent = false
        main.removeCallbacks(gentleStopFallback)
        resumeIndex = 0
        state.currentSentence = -1
        state.status = ReadAloudStatus.IDLE
    }

    fun pause() {
        if (state.status != ReadAloudStatus.PLAYING) return
        generation++
        stopAfterCurrent = false
        main.removeCallbacks(gentleStopFallback)
        runCatching { tts?.stop() }
        state.currentSentence = resumeIndex
        state.status = ReadAloudStatus.PAUSED
    }

    fun resume() {
        if (state.status != ReadAloudStatus.PAUSED) return
        start(sentences, resumeIndex)
    }

    fun stop() {
        if (state.status != ReadAloudStatus.PLAYING && state.status != ReadAloudStatus.PAUSED) return
        generation++
        runCatching { tts?.stop() }
        finish()
    }

    fun setRate(newRate: Float) {
        rate = newRate
        if (state.status == ReadAloudStatus.PLAYING) {
            runCatching { tts?.stop() }
            start(sentences, resumeIndex)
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
        main.removeCallbacksAndMessages(null)
        shutdownEngine()
    }
}

private class SentenceCache {
    var text: String? = null
    var sentences: List<String> = emptyList()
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
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val engine = remember(state) { ReadAloudEngine(context, state) }
    val cache = remember { SentenceCache() }
    val latestText by rememberUpdatedState(text)
    var speedIndex by remember { mutableIntStateOf(1) }
    var sleepIndex by remember { mutableIntStateOf(0) }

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
            val list = if (cache.text == wanted) {
                cache.sentences
            } else {
                withContext(Dispatchers.Default) { splitIntoSentences(wanted) }
            }
            cache.text = wanted
            cache.sentences = list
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
            // The app went to the background (or the text changed) while the voice was being set up: don't start.
            if (latestText != wanted || !lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                state.status = ReadAloudStatus.IDLE
                return@launch
            }
            engine.setRate(READ_SPEEDS[speedIndex])
            engine.start(list, 0)
        }
    }

    val status = state.status
    if (status == ReadAloudStatus.UNAVAILABLE) {
        Text(
            text = "Read aloud isn't available on this phone",
            color = palette.secondaryText.copy(alpha = 0.85f),
            fontFamily = FontFamily.Serif,
            fontStyle = FontStyle.Italic,
            fontSize = 12.sp,
            maxLines = 1,
            modifier = modifier.padding(horizontal = 4.dp, vertical = 8.dp)
        )
    } else {
        val shape = RoundedCornerShape(50)
        val active = status == ReadAloudStatus.PLAYING || status == ReadAloudStatus.PAUSED
        val sizing = if (calmMotion) {
            Modifier
        } else {
            Modifier.animateContentSize(spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow))
        }
        if (!active) {
            val preparing = status == ReadAloudStatus.PREPARING
            Row(
                modifier
                    .then(sizing)
                    .clip(shape)
                    .border(1.dp, palette.accentGold.copy(alpha = 0.5f), shape)
                    .clickable(enabled = !preparing, role = Role.Button) {
                        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        startReading()
                    }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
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
            Row(
                modifier
                    .then(sizing)
                    .clip(shape)
                    .background(palette.accentGold.copy(alpha = 0.08f))
                    .border(1.dp, palette.accentGold.copy(alpha = 0.5f), shape)
                    .padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier
                        .size(30.dp)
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
                        fontSize = 12.sp,
                        maxLines = 1
                    )
                }
                ReadAloudChip(onClick = {
                    sleepIndex = (sleepIndex + 1) % SLEEP_MINUTES.size
                }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.NightsStay,
                            contentDescription = "Sleep timer",
                            tint = if (sleepIndex == 0) palette.secondaryText.copy(alpha = 0.75f) else palette.accentGold,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (sleepIndex == 0) "Off" else "${SLEEP_MINUTES[sleepIndex]}m",
                            color = palette.secondaryText,
                            fontFamily = FontFamily.Serif,
                            fontSize = 12.sp,
                            maxLines = 1
                        )
                    }
                }
                Box(
                    Modifier
                        .size(28.dp)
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
        }
    }
}

@Composable
private fun ReadAloudChip(onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier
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
