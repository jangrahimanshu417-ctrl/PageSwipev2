package com.pageswipe.app

import android.content.Context
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import kotlin.math.roundToInt

/** One "instant story": two to three minutes of plain, warm reading with a line to keep and a tiny thing to try. */
internal class PharmacyStory(
    val id: String,
    val title: String,
    val source: String,
    val paragraphs: List<String>,
    val takeaway: String,
    val tryThis: String,
) {
    val words: Int = paragraphs.sumOf { morningWordCount(it) } + morningWordCount(takeaway) + morningWordCount(tryThis)
}

internal class PharmacyBook(val title: String, val author: String, val why: String)

internal class PharmacyFeeling(
    val key: String,
    val label: String,
    val stories: List<PharmacyStory>,
    val later: List<PharmacyBook>,
)

/**
 * Book Pharmacy (v2.8.1): short stories for how you feel right now (assets/pharmacy/pharmacy.json).
 * Each feeling cycles through all of its stories before any repeats, and never shows the same one twice in a row.
 * History lives in the Morning prefs, so the profile backup (MorningContent.exportJson) carries it.
 */
internal object PharmacyLibrary {
    private val ORDER = listOf(
        "woke",
        "anxious", "overwhelmed", "sleepless", "lonely", "heartbroken",
        "grieving", "angry", "unmotivated", "stuck", "restless",
        "uncertain", "doubting", "burnout", "bigday", "homesick",
    )
    private const val ASSET = "pharmacy/pharmacy.json"
    private const val KEY_RECENT = "pharm_recent"
    private const val RECENT_LIMIT = 16

    @Volatile
    private var cached: List<PharmacyFeeling>? = null

    /** Reads the bundled JSON; call off the main thread. */
    fun load(context: Context): List<PharmacyFeeling> {
        cached?.let { return it }
        val raw = morningReadAsset(context, ASSET) ?: return emptyList()
        val result = ArrayList<PharmacyFeeling>()
        try {
            val root = JSONObject(raw)
            val keys = ArrayList<String>()
            for (k in ORDER) if (root.has(k)) keys.add(k)
            val iter = root.keys()
            while (iter.hasNext()) {
                val k = iter.next()
                if (k !in keys) keys.add(k)
            }
            for (k in keys) {
                val o = root.optJSONObject(k) ?: continue
                val stories = ArrayList<PharmacyStory>()
                val sArr = o.optJSONArray("stories")
                if (sArr != null) {
                    for (i in 0 until sArr.length()) {
                        val s = sArr.optJSONObject(i) ?: continue
                        val pArr = s.optJSONArray("paragraphs") ?: continue
                        val paragraphs = ArrayList<String>()
                        for (j in 0 until pArr.length()) {
                            val p = pArr.optString(j).trim()
                            if (p.isNotEmpty()) paragraphs.add(p)
                        }
                        if (paragraphs.isEmpty()) continue
                        val id = s.optString("id").ifBlank { k + "-" + i }
                        stories.add(
                            PharmacyStory(
                                id = id,
                                title = s.optString("title"),
                                source = s.optString("source"),
                                paragraphs = paragraphs,
                                takeaway = s.optString("take"),
                                tryThis = s.optString("try"),
                            )
                        )
                    }
                }
                val later = ArrayList<PharmacyBook>()
                val lArr = o.optJSONArray("later")
                if (lArr != null) {
                    for (i in 0 until lArr.length()) {
                        val b = lArr.optJSONObject(i) ?: continue
                        later.add(PharmacyBook(b.optString("title"), b.optString("author"), b.optString("why")))
                    }
                }
                if (stories.isNotEmpty()) {
                    result.add(PharmacyFeeling(k, o.optString("label", k), stories, later))
                }
            }
        } catch (_: Exception) {
            return emptyList()
        }
        cached = result
        return result
    }

    private fun seenKey(feeling: PharmacyFeeling) = "pharm_story_seen_" + feeling.key
    private fun lastKey(feeling: PharmacyFeeling) = "pharm_story_last_" + feeling.key
    private fun laterKey(feeling: PharmacyFeeling) = "pharm_later_" + feeling.key

    /**
     * The next story for a feeling: one not shown in the current cycle, never the last one shown and never [avoidId]
     * (the story on screen). Records it as shown.
     */
    fun nextStory(context: Context, feeling: PharmacyFeeling, avoidId: String? = null): PharmacyStory {
        val stories = feeling.stories
        val prefs = morningPrefs(context)
        val last = prefs.getString(lastKey(feeling), null)
        val seen = HashSet<String>(prefs.getStringSet(seenKey(feeling), null) ?: emptySet())
        var pool = stories.filter { it.id !in seen && it.id != last && it.id != avoidId }
        if (pool.isEmpty()) {
            seen.clear()
            pool = stories.filter { it.id != last && it.id != avoidId }
        }
        if (pool.isEmpty()) pool = stories
        val choice = pool[kotlin.random.Random.nextInt(pool.size)]
        markShown(context, feeling, choice, seen)
        return choice
    }

    private fun markShown(context: Context, feeling: PharmacyFeeling, story: PharmacyStory, seenSoFar: HashSet<String>?) {
        val prefs = morningPrefs(context)
        val seen = seenSoFar ?: HashSet<String>(prefs.getStringSet(seenKey(feeling), null) ?: emptySet())
        val valid = HashSet<String>()
        for (s in feeling.stories) valid.add(s.id)
        seen.retainAll(valid)
        seen.add(story.id)
        if (seen.size >= feeling.stories.size) {
            seen.clear()
            seen.add(story.id)
        }
        prefs.edit()
            .putStringSet(seenKey(feeling), seen)
            .putString(lastKey(feeling), story.id)
            // Pre-2.8.1 passage history (indices into the old passages); no longer meaningful.
            .remove("pharm_seen_" + feeling.key)
            .remove("pharm_last_" + feeling.key)
            .apply()
        noteRecent(context, story.id)
    }

    /** The book-for-later suggestion alternates each time the feeling is opened. */
    fun nextLater(context: Context, feeling: PharmacyFeeling): PharmacyBook? {
        if (feeling.later.isEmpty()) return null
        val prefs = morningPrefs(context)
        val count = prefs.getInt(laterKey(feeling), 0)
        prefs.edit().putInt(laterKey(feeling), count + 1).apply()
        return feeling.later[count.mod(feeling.later.size)]
    }

    private fun recentIds(context: Context): Set<String> =
        (morningPrefs(context).getString(KEY_RECENT, "") ?: "").split(",").filter { it.isNotBlank() }.toSet()

    private fun noteRecent(context: Context, id: String) {
        val prefs = morningPrefs(context)
        val recent = (prefs.getString(KEY_RECENT, "") ?: "").split(",").filter { it.isNotBlank() && it != id }
        val updated = (recent + id).takeLast(RECENT_LIMIT)
        prefs.edit().putString(KEY_RECENT, updated.joinToString(",")).apply()
    }

    /** A story from any feeling not shown recently, for Scroll Swap; null when nothing is available. Off the main thread. */
    fun quickStory(context: Context, avoidId: String? = null): Pair<PharmacyFeeling, PharmacyStory>? {
        val feelings = load(context)
        if (feelings.isEmpty()) return null
        val recent = recentIds(context)
        val pool = ArrayList<Pair<PharmacyFeeling, PharmacyStory>>()
        for (f in feelings) for (s in f.stories) if (s.id !in recent && s.id != avoidId) pool.add(Pair(f, s))
        if (pool.isEmpty()) {
            for (f in feelings) for (s in f.stories) if (s.id != avoidId) pool.add(Pair(f, s))
        }
        if (pool.isEmpty()) return null
        val pick = pool[kotlin.random.Random.nextInt(pool.size)]
        markShown(context, pick.first, pick.second, null)
        return pick
    }
}

/** Wraps chips onto as many lines as they need. */
@Composable
private fun PharmacyChipFlow(spacing: Dp, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val gap = spacing.roundToPx()
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val placeables = measurables.map { it.measure(loose) }
        val maxW = if (constraints.hasBoundedWidth) constraints.maxWidth else Int.MAX_VALUE
        val xs = IntArray(placeables.size)
        val ys = IntArray(placeables.size)
        var x = 0
        var y = 0
        var rowH = 0
        var widest = 0
        for (i in placeables.indices) {
            val p = placeables[i]
            if (x > 0 && x + p.width > maxW) {
                x = 0
                y += rowH + gap
                rowH = 0
            }
            xs[i] = x
            ys[i] = y
            x += p.width + gap
            if (p.height > rowH) rowH = p.height
            if (x - gap > widest) widest = x - gap
        }
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else widest
        val height = if (placeables.isEmpty()) 0 else y + rowH
        layout(width, height.coerceIn(constraints.minHeight, constraints.maxHeight)) {
            for (i in placeables.indices) placeables[i].placeRelative(xs[i], ys[i])
        }
    }
}

@Composable
private fun PharmacyChip(palette: ThemePalette, label: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(
        Modifier
            .clip(shape)
            .background(palette.accentGold.copy(alpha = 0.08f))
            .border(1.dp, palette.accentGold.copy(alpha = 0.5f), shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = palette.primaryText, fontFamily = FontFamily.Serif, fontSize = 14.sp)
    }
}

/** Book Pharmacy card: "How are you feeling?" chips; each opens a two-to-three-minute story and a book for later. */
@Composable
fun BookPharmacyCard(
    palette: ThemePalette,
    onReadingLogged: (Int, Long) -> Unit,
    onSaveForLater: (String, String) -> Unit,
    modifier: Modifier = Modifier,
    calmMotion: Boolean = LocalRoomEffects.current.calmMotion,
) {
    val context = LocalContext.current
    val view = LocalView.current
    var feelings by remember { mutableStateOf<List<PharmacyFeeling>>(emptyList()) }
    var loadFailed by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf<PharmacyFeeling?>(null) }
    var story by remember { mutableStateOf<PharmacyStory?>(null) }
    var laterBook by remember { mutableStateOf<PharmacyBook?>(null) }
    var savedTitles by remember { mutableStateOf<Set<String>>(emptySet()) }

    LaunchedEffect(Unit) {
        val loaded = withContext(Dispatchers.IO) {
            try {
                PharmacyLibrary.load(context)
            } catch (_: Exception) {
                emptyList()
            }
        }
        if (loaded.isEmpty()) {
            loadFailed = true
        } else {
            feelings = loaded
        }
    }

    fun openFeeling(feeling: PharmacyFeeling) {
        story = PharmacyLibrary.nextStory(context, feeling)
        laterBook = PharmacyLibrary.nextLater(context, feeling)
        open = feeling
    }

    MorningCardShell(palette, "Book Pharmacy", modifier) {
        Text(
            text = "How are you feeling?",
            color = palette.primaryText,
            fontFamily = FontFamily.Serif,
            fontWeight = FontWeight.SemiBold,
            fontSize = 22.sp
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Short stories for how you feel right now. Two or three minutes, and a little lighter after.",
            color = palette.secondaryText,
            fontFamily = FontFamily.Serif,
            fontStyle = FontStyle.Italic,
            fontSize = 14.sp,
            lineHeight = 20.sp
        )
        Spacer(Modifier.height(14.dp))
        if (feelings.isEmpty()) {
            Text(
                text = if (loadFailed) "The pharmacy is closed just now." else "Opening the cabinet…",
                color = palette.secondaryText,
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                fontSize = 14.sp
            )
        } else {
            PharmacyChipFlow(spacing = 8.dp, modifier = Modifier.fillMaxWidth()) {
                for (f in feelings) {
                    PharmacyChip(palette, f.label) {
                        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        openFeeling(f)
                    }
                }
            }
        }
    }

    val feeling = open
    val current = story
    if (feeling != null && current != null) {
        val book = laterBook
        PharmacyStoryReader(
            palette = palette,
            calmMotion = calmMotion,
            kicker = "Book Pharmacy · " + feeling.label,
            moodKey = feeling.key,
            story = current,
            canAnother = feeling.stories.size > 1,
            onAnother = { story = PharmacyLibrary.nextStory(context, feeling, current.id) },
            onClose = {
                open = null
                story = null
            },
            onReadingLogged = onReadingLogged,
            book = book,
            bookSaved = book != null && book.title in savedTitles,
            onSaveBook = {
                if (book != null && book.title !in savedTitles) {
                    onSaveForLater(book.title, book.author)
                    savedTitles = savedTitles + book.title
                }
            }
        )
    }
}

/** "Scroll Swap": a two-to-three-minute Book Pharmacy story not shown recently, else the opening of today's story. */
@Composable
fun QuickReadDialog(palette: ThemePalette, onReadingLogged: (Int, Long) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val calmMotion = LocalRoomEffects.current.calmMotion
    var pick by remember { mutableStateOf<Pair<PharmacyFeeling, PharmacyStory>?>(null) }
    var opening by remember { mutableStateOf<MorningText?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val story = withContext(Dispatchers.IO) {
            try {
                PharmacyLibrary.quickStory(context, null)
            } catch (_: Exception) {
                null
            }
        }
        if (story != null) {
            pick = story
        } else {
            val text = withContext(Dispatchers.IO) {
                try {
                    StoryLibrary.quickOpening(context, 750)
                } catch (_: Exception) {
                    null
                }
            }
            if (text != null) {
                opening = text
            } else {
                failed = true
            }
        }
    }
    LaunchedEffect(failed) {
        if (failed) onDismiss()
    }
    val current = pick
    val text = opening
    if (current != null) {
        PharmacyStoryReader(
            palette = palette,
            calmMotion = calmMotion,
            kicker = "Three minutes of reading",
            moodKey = current.first.key,
            story = current.second,
            canAnother = true,
            onAnother = {
                val next = PharmacyLibrary.quickStory(context, current.second.id)
                if (next != null) pick = next
            },
            onClose = onDismiss,
            onReadingLogged = onReadingLogged
        )
    } else if (text != null) {
        MorningReader(
            palette = palette,
            text = text,
            onClose = onDismiss,
            onReadingLogged = onReadingLogged,
            footer = { finish ->
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    MorningButton(palette, "Back to your day", filled = true) { finish() }
                }
            }
        )
    }
}

// Same key and range as MorningReader, so A−/A+ is one setting for every Morning text.
private const val PHARMACY_TEXT_KEY = "reader_text_sp"
private const val PHARMACY_TEXT_DEFAULT = 19f
private const val PHARMACY_TEXT_MIN = 15f
private const val PHARMACY_TEXT_MAX = 28f
private const val PHARMACY_MIN_LOGGED_MS = 20_000L

/**
 * Full-screen story reader: serif body at 1.6 line height in a 640dp column, A−/A+, a progress hairline,
 * a "Take this with you / Try this now" card and the closing check-in. "Another story" swaps the text in place
 * (soft fade unless [calmMotion]). Active reading time is logged per story once it reaches 20 seconds.
 */
@Composable
private fun PharmacyStoryReader(
    palette: ThemePalette,
    calmMotion: Boolean,
    kicker: String,
    moodKey: String,
    story: PharmacyStory,
    canAnother: Boolean,
    onAnother: () -> Unit,
    onClose: () -> Unit,
    onReadingLogged: (Int, Long) -> Unit,
    book: PharmacyBook? = null,
    bookSaved: Boolean = false,
    onSaveBook: () -> Unit = {},
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val prefs = remember { morningPrefs(context) }
    var textSize by remember {
        mutableFloatStateOf(
            prefs.getFloat(PHARMACY_TEXT_KEY, PHARMACY_TEXT_DEFAULT).coerceIn(PHARMACY_TEXT_MIN, PHARMACY_TEXT_MAX)
        )
    }
    val scroll = rememberScrollState()
    var fraction by remember { mutableFloatStateOf(0f) }
    val maxFraction = remember { floatArrayOf(0f) }
    val activeMs = remember { longArrayOf(0L) }
    val timedWords = remember { intArrayOf(story.words) }
    val closed = remember { booleanArrayOf(false) }
    val switching = remember { booleanArrayOf(false) }
    var celebrating by remember { mutableStateOf(false) }
    var readerHidden by remember { mutableStateOf(false) }
    val contentAlpha = remember { Animatable(if (calmMotion) 1f else 0f) }
    val rise = with(LocalDensity.current) { 12.dp.toPx() }
    val latestLogged by rememberUpdatedState(onReadingLogged)

    val lifecycleOwner = LocalLifecycleOwner.current
    var resumed by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    resumed = true
                }
                Lifecycle.Event.ON_PAUSE -> {
                    resumed = false
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(Unit) {
        var last = SystemClock.elapsedRealtime()
        while (true) {
            delay(1000L)
            val now = SystemClock.elapsedRealtime()
            if (resumed) activeMs[0] += (now - last).coerceIn(0L, 2_000L)
            last = now
        }
    }
    LaunchedEffect(scroll) {
        snapshotFlow { Pair(scroll.value, scroll.maxValue) }.collect { pair ->
            val value = pair.first
            val max = pair.second
            if (max == Int.MAX_VALUE) return@collect
            val f = if (max <= 0) 1f else (value.toFloat() / max.toFloat()).coerceIn(0f, 1f)
            fraction = f
            if (f > maxFraction[0]) maxFraction[0] = f
        }
    }
    LaunchedEffect(Unit) {
        SoftChime.prepare()
    }
    LaunchedEffect(story.id) {
        scroll.scrollTo(0)
        fraction = 0f
        maxFraction[0] = 0f
        timedWords[0] = story.words
        if (calmMotion) contentAlpha.snapTo(1f) else contentAlpha.animateTo(1f, tween(durationMillis = 520))
    }

    fun logTimed() {
        val ms = activeMs[0]
        if (ms >= PHARMACY_MIN_LOGGED_MS) {
            val words = (timedWords[0] * maxFraction[0].coerceIn(0f, 1f)).roundToInt().coerceAtLeast(1)
            latestLogged(words, ms)
        }
        activeMs[0] = 0L
        maxFraction[0] = 0f
    }

    fun close() {
        if (closed[0]) return
        closed[0] = true
        logTimed()
        onClose()
    }

    // "Yes, thanks": log the reading now, then play the full-screen celebration; it closes the reader when done.
    fun celebrate() {
        if (closed[0] || celebrating) return
        logTimed()
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        celebrating = true
    }

    fun another() {
        if (switching[0] || closed[0] || celebrating) return
        switching[0] = true
        scope.launch {
            if (!calmMotion) contentAlpha.animateTo(0f, tween(durationMillis = 220))
            logTimed()
            onAnother()
            switching[0] = false
            // Safety net: if no new story arrived, bring the text back.
            delay(900L)
            if (!contentAlpha.isRunning && contentAlpha.value < 1f) contentAlpha.animateTo(1f, tween(durationMillis = 300))
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            if (!closed[0]) {
                closed[0] = true
                logTimed()
            }
        }
    }

    fun setSize(newSize: Float) {
        val s = newSize.coerceIn(PHARMACY_TEXT_MIN, PHARMACY_TEXT_MAX)
        if (s == textSize) return
        textSize = s
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        if (s == PHARMACY_TEXT_DEFAULT) prefs.edit().remove(PHARMACY_TEXT_KEY).apply() else prefs.edit().putFloat(PHARMACY_TEXT_KEY, s).apply()
    }

    Dialog(onDismissRequest = { close() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize()) {
            if (!readerHidden) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Brush.verticalGradient(listOf(palette.pageSurface, palette.pageSecondary)))
                ) {
                    Column(Modifier.fillMaxSize()) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .clickable(role = Role.Button) { close() },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = "Close", tint = palette.secondaryText)
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = kicker.uppercase(),
                                color = palette.accentGold,
                                fontFamily = FontFamily.Serif,
                                fontSize = 11.sp,
                                letterSpacing = 1.6.sp,
                                maxLines = 1,
                                modifier = Modifier.weight(1f)
                            )
                            PharmacySizeButton(palette, "A−", 13) { setSize(textSize - 1.5f) }
                            Spacer(Modifier.width(6.dp))
                            PharmacySizeButton(palette, "A+", 17) { setSize(textSize + 1.5f) }
                        }
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(2.dp)
                                .background(palette.accentGold.copy(alpha = 0.14f))
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth(fraction.coerceIn(0f, 1f))
                                    .fillMaxHeight()
                                    .background(palette.accentGold)
                            )
                        }
                        Box(
                            Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        ) {
                            Column(
                                Modifier
                                    .fillMaxSize()
                                    .verticalScroll(scroll),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Column(
                                    Modifier
                                        .widthIn(max = 640.dp)
                                        .fillMaxWidth()
                                        .graphicsLayer {
                                            alpha = contentAlpha.value
                                            translationY = (1f - contentAlpha.value) * rise
                                        }
                                        .padding(horizontal = 26.dp, vertical = 28.dp)
                                ) {
                                    PharmacyStoryBody(palette, story, textSize)
                                    Spacer(Modifier.height(30.dp))
                                    Text(
                                        text = "Feeling a little lighter?",
                                        color = palette.primaryText,
                                        fontFamily = FontFamily.Serif,
                                        fontStyle = FontStyle.Italic,
                                        fontSize = 21.sp,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Spacer(Modifier.height(14.dp))
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        MorningButton(palette, "Yes, thanks", filled = true) { celebrate() }
                                        if (canAnother) {
                                            MorningButton(palette, "Another story", filled = false) { another() }
                                        }
                                    }
                                    if (book != null) {
                                        Spacer(Modifier.height(34.dp))
                                        PharmacyLaterBook(palette, book, bookSaved, onSaveBook)
                                    }
                                    Spacer(Modifier.height(36.dp))
                                }
                            }
                        }
                        val minutesLeft = ((story.words * (1f - fraction)) / MORNING_WPM.toFloat()).roundToInt()
                        Text(
                            text = if (fraction >= 0.985f) "The end" else if (minutesLeft <= 0) "Less than a minute left" else "About $minutesLeft min left",
                            color = palette.secondaryText,
                            fontFamily = FontFamily.Serif,
                            fontStyle = FontStyle.Italic,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp)
                        )
                    }
                }
            }
            if (celebrating) {
                PharmacyCelebration(
                    moodKey = moodKey,
                    calmMotion = calmMotion,
                    onCovered = { readerHidden = true },
                    onFinished = { close() }
                )
            }
        }
    }
}

/** Title, source, the story itself and the "Take this with you / Try this now" card. */
@Composable
private fun PharmacyStoryBody(palette: ThemePalette, story: PharmacyStory, textSize: Float) {
    Text(
        text = story.title,
        color = palette.primaryText,
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = (textSize + 9f).sp,
        lineHeight = ((textSize + 9f) * 1.22f).sp
    )
    Spacer(Modifier.height(8.dp))
    val minutes = morningMinutes(story.words)
    Text(
        text = if (story.source.isNotBlank()) story.source + "  ·  " + minutes + " min" else "$minutes min",
        color = palette.secondaryText,
        fontFamily = FontFamily.Serif,
        fontStyle = FontStyle.Italic,
        fontSize = (textSize - 3f).coerceAtLeast(13f).sp
    )
    MorningOrnament(palette, Modifier.padding(vertical = 22.dp))
    // v2.9.0: long-press a word for its meaning (DictionaryCard.kt).
    WordLookupHost(palette) {
        for (paragraph in story.paragraphs) {
            LookupText(
                text = paragraph,
                color = palette.primaryText,
                fontFamily = FontFamily.Serif,
                fontSize = textSize.sp,
                lineHeight = (textSize * 1.6f).sp,
                modifier = Modifier.padding(bottom = (textSize * 0.8f).dp)
            )
        }
    }
    if (story.takeaway.isNotBlank() || story.tryThis.isNotBlank()) {
        Spacer(Modifier.height(10.dp))
        PharmacyKeepCard(palette, story, textSize)
    }
}

/** The classy closing card: "Take this with you" and "Try this now". */
@Composable
private fun PharmacyKeepCard(palette: ThemePalette, story: PharmacyStory, textSize: Float) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.verticalGradient(listOf(palette.cardSurface, palette.elevatedSurface)))
            .border(1.dp, palette.accentGold.copy(alpha = 0.42f), shape)
    ) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 18.dp)) {
            if (story.takeaway.isNotBlank()) {
                PharmacyCardLabel(palette, "TAKE THIS WITH YOU")
                Spacer(Modifier.height(8.dp))
                Text(
                    text = story.takeaway,
                    color = palette.primaryText,
                    fontFamily = FontFamily.Serif,
                    fontStyle = FontStyle.Italic,
                    fontSize = (textSize + 1f).sp,
                    lineHeight = ((textSize + 1f) * 1.5f).sp
                )
            }
            if (story.takeaway.isNotBlank() && story.tryThis.isNotBlank()) {
                Spacer(Modifier.height(16.dp))
                Box(
                    Modifier
                        .width(44.dp)
                        .height(1.dp)
                        .background(palette.accentGold.copy(alpha = 0.55f))
                )
                Spacer(Modifier.height(16.dp))
            }
            if (story.tryThis.isNotBlank()) {
                PharmacyCardLabel(palette, "TRY THIS NOW")
                Spacer(Modifier.height(8.dp))
                Text(
                    text = story.tryThis,
                    color = palette.primaryText.copy(alpha = 0.92f),
                    fontFamily = FontFamily.Serif,
                    fontSize = (textSize - 1f).sp,
                    lineHeight = ((textSize - 1f) * 1.5f).sp
                )
            }
        }
    }
}

@Composable
private fun PharmacyCardLabel(palette: ThemePalette, text: String) {
    Text(
        text = text,
        color = palette.accentGold,
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        letterSpacing = 1.8.sp
    )
}

/** The quiet "book for later" note under the check-in. */
@Composable
private fun PharmacyLaterBook(palette: ThemePalette, book: PharmacyBook, saved: Boolean, onSave: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        MorningOrnament(palette, Modifier.padding(bottom = 18.dp))
        Text(
            text = "A BOOK FOR LATER",
            color = palette.accentGold,
            fontFamily = FontFamily.Serif,
            fontSize = 11.sp,
            letterSpacing = 1.8.sp
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = book.title,
            color = palette.primaryText,
            fontFamily = FontFamily.Serif,
            fontWeight = FontWeight.SemiBold,
            fontSize = 18.sp
        )
        Text(
            text = "by " + book.author,
            color = palette.secondaryText,
            fontFamily = FontFamily.Serif,
            fontStyle = FontStyle.Italic,
            fontSize = 14.sp
        )
        if (book.why.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = book.why,
                color = palette.primaryText.copy(alpha = 0.85f),
                fontFamily = FontFamily.Serif,
                fontSize = 15.sp,
                lineHeight = 22.sp
            )
        }
        Spacer(Modifier.height(12.dp))
        MorningButton(palette, if (saved) "Saved ✓" else "Save for later", filled = !saved) {
            if (!saved) onSave()
        }
    }
}

@Composable
private fun PharmacySizeButton(palette: ThemePalette, label: String, size: Int, onClick: () -> Unit) {
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .border(1.dp, palette.accentGold.copy(alpha = 0.45f), CircleShape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = palette.primaryText, fontFamily = FontFamily.Serif, fontSize = size.sp)
    }
}
