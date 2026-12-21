package com.pageswipe.app

import android.content.Context
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.TextStyle
import kotlinx.coroutines.flow.first
import kotlin.math.min
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    /** v3.0.0: a "pocket dose" (asset "kind":"dose"), 70–160 words. */
    val isDose: Boolean = false,
    /** v3.0.0: written on the phone by FreshStories (id "fresh-<feeling>-<timestamp>"). */
    val isFresh: Boolean = false,
    /** v3.2.1: arrived in a downloaded story pack (StoryPacks); unread arrivals are handed over first. */
    val isArrival: Boolean = false,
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
 * Book Pharmacy: short stories for how you feel right now (assets/pharmacy/pharmacy.json), feelings in file order.
 * v3.0.0: the rotation (never a repeat until every item of a feeling was read, stories / pocket doses / fresh
 * stories, the Read list) lives in PharmacyEngine; history stays in the Morning prefs, so the profile backup
 * (MorningContent.exportJson) carries it.
 */
internal object PharmacyLibrary {
    private const val ASSET = "pharmacy/pharmacy.json"
    private const val KEY_RECENT = "pharm_recent"
    private const val RECENT_LIMIT = 16

    @Volatile
    private var cached: List<PharmacyFeeling>? = null

    private val loadLock = Any()

    /** Reads the bundled JSON once per process (callers racing on first use wait for the one parse); call off the main thread. */
    fun load(context: Context): List<PharmacyFeeling> {
        cached?.let { return it }
        return synchronized(loadLock) { cached ?: loadUncached(context) }
    }

    private fun loadUncached(context: Context): List<PharmacyFeeling> {
        val raw = morningReadAsset(context, ASSET) ?: return emptyList()
        val result = ArrayList<PharmacyFeeling>()
        try {
            val root = JSONObject(raw)
            val keys = ArrayList<String>()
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
                        val story = parseStory(s, k, i) ?: continue
                        stories.add(story)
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

    /** One story object {id,title,source,paragraphs[],take,try, optional kind}; null without any paragraph. */
    fun parseStory(s: JSONObject, feelingKey: String, index: Int): PharmacyStory? {
        val pArr = s.optJSONArray("paragraphs") ?: return null
        val paragraphs = ArrayList<String>()
        for (j in 0 until pArr.length()) {
            val p = pArr.optString(j).trim()
            if (p.isNotEmpty()) paragraphs.add(p)
        }
        if (paragraphs.isEmpty()) return null
        val id = s.optString("id").ifBlank { feelingKey + "-" + index }
        return PharmacyStory(
            id = id,
            title = s.optString("title"),
            source = s.optString("source"),
            paragraphs = paragraphs,
            takeaway = s.optString("take"),
            tryThis = s.optString("try"),
            isDose = s.optString("kind") == "dose",
        )
    }

    private fun laterKey(feeling: PharmacyFeeling) = "pharm_later_" + feeling.key

    /**
     * The next library story for a feeling (Morning Edition card): unread first, never [avoidId] (the story on
     * screen), then the least recently read. Records it in the Read list. Null for a feeling without stories.
     * Off the main thread (it reads and writes the reading history).
     */
    fun nextStory(context: Context, feeling: PharmacyFeeling, avoidId: String? = null): PharmacyStory? {
        if (feeling.stories.isEmpty()) return null
        val plan = PharmacyEngine.plan(context, feeling, freshAvailable = false, doseOnly = false, avoidId = avoidId)
        val choice = plan.story ?: feeling.stories[kotlin.random.Random.nextInt(feeling.stories.size)]
        PharmacyEngine.record(context, feeling.key, choice, countTap = true)
        return choice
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

    fun noteRecent(context: Context, id: String) {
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
        PharmacyEngine.record(context, pick.first.key, pick.second, countTap = false)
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
            .minimumInteractiveComponentSize()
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
    val scope = rememberCoroutineScope()
    val busy = remember { booleanArrayOf(false) }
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

    // The pick reads and writes the reading history, so it runs off the main thread (no stutter on the tap).
    fun openFeeling(feeling: PharmacyFeeling) {
        if (busy[0]) return
        busy[0] = true
        scope.launch {
            try {
                val picked: Pair<PharmacyStory, PharmacyBook?>? = withContext(Dispatchers.IO) {
                    try {
                        val s = PharmacyLibrary.nextStory(context, feeling)
                        if (s == null) null else Pair(s, PharmacyLibrary.nextLater(context, feeling))
                    } catch (_: Exception) {
                        null
                    }
                }
                if (picked != null) {
                    story = picked.first
                    laterBook = picked.second
                    open = feeling
                }
            } finally {
                busy[0] = false
            }
        }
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
            onAnother = {
                val avoid = current.id
                scope.launch {
                    val next: PharmacyStory? = withContext(Dispatchers.IO) {
                        try {
                            PharmacyLibrary.nextStory(context, feeling, avoid)
                        } catch (_: Exception) {
                            null
                        }
                    }
                    if (next != null && open === feeling) story = next
                }
            },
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
    val scope = rememberCoroutineScope()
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
                val avoid = current.second.id
                scope.launch {
                    val next: Pair<PharmacyFeeling, PharmacyStory>? = withContext(Dispatchers.IO) {
                        try {
                            PharmacyLibrary.quickStory(context, avoid)
                        } catch (_: Exception) {
                            null
                        }
                    }
                    if (next != null) pick = next
                }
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
 * v3.0.0 (Pharmacy tab): optional painted header ([artKey]), heart ([onToggleFavourite]), "Just a pocket dose"
 * ([onDose]) and "Share as prescription" ([shareFeelingLabel]).
 */
@Composable
internal fun PharmacyStoryReader(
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
    artKey: String? = null,
    anotherLabel: String = "Another story",
    onDose: (() -> Unit)? = null,
    isFavourite: Boolean = false,
    onToggleFavourite: (() -> Unit)? = null,
    shareFeelingLabel: String? = null,
    originRect: Rect? = null,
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
    // v3.5.2: the "min left" line follows the scroll through a derived state, so the reader recomposes only when the
    // words change, not on every scrolled frame (the progress hairline reads [fraction] in its draw phase).
    val endNote by remember(story.id) {
        derivedStateOf {
            val f = fraction
            val minutesLeft = ((story.words * (1f - f)) / MORNING_WPM.toFloat()).roundToInt()
            if (f >= 0.985f) "The end" else if (minutesLeft <= 0) "Less than a minute left" else "About $minutesLeft min left"
        }
    }
    val maxFraction = remember { floatArrayOf(0f) }
    val activeMs = remember { longArrayOf(0L) }
    val timedWords = remember { intArrayOf(story.words) }
    val closed = remember { booleanArrayOf(false) }
    val switching = remember { booleanArrayOf(false) }
    var celebrating by remember { mutableStateOf(false) }
    // v3.3.0: after the celebration the reader hands over to the garden, where the new flower is planted.
    var planting by remember { mutableStateOf(false) }
    var gardenShown by remember { mutableStateOf(false) }
    var readerHidden by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }
    // v3.2.0: a story with a painting (the Pharmacy tab) opens with the whole painting (PharmacyGrow.kt): it grows
    // out of the tapped bottle (first story only; otherwise it fades in), holds full screen, then settles into the
    // header while the text rises in. Tapping the header later shows the whole painting (PaintingViewer).
    val firstStoryId = remember { story.id }
    var revealedId by remember { mutableStateOf<String?>(null) }
    val revealing = artKey != null && revealedId != story.id
    val headerAlpha = remember { Animatable(if (artKey != null) 0f else 1f) }
    val backdropAlpha = remember { Animatable(if (artKey != null) 0f else 1f) }
    val headerBounds = remember { mutableStateOf<Rect?>(null) }
    var viewerOpen by remember { mutableStateOf(false) }
    val contentAlpha = remember { Animatable(if (calmMotion && artKey == null) 1f else 0f) }
    val revealingNow by rememberUpdatedState(revealing)
    val rise = with(LocalDensity.current) { 12.dp.toPx() }
    val latestLogged by rememberUpdatedState(onReadingLogged)
    // v3.4.0: the reading place (a character offset into the story) shared by the scrolling column and the open book.
    val anchor = remember { intArrayOf(0) }
    val anchorFromBook = remember { booleanArrayOf(false) }
    val anchorStory = remember { arrayOf(story.id) }
    val storyChars = remember(story.id) { story.paragraphs.sumOf { it.length + 1 }.coerceAtLeast(1) }
    val latestChars by rememberUpdatedState(storyChars)
    // v3.5: where each paragraph of the scrolling column sits (and the column's top), so the place converts exactly
    // between the column and the open book when the screen folds, unfolds or turns; [refinedAt] is the scroll value
    // the exact place was read at.
    val paraCoords = remember(story.id) { arrayOfNulls<LayoutCoordinates>(story.paragraphs.size) }
    val columnTop = remember { floatArrayOf(0f) }
    val refinedAt = remember { intArrayOf(-1) }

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
            // v3.3.0: time spent in the celebration / the garden afterwards is not reading time.
            if (resumed && !celebrating && !planting) activeMs[0] += (now - last).coerceIn(0L, 2_000L)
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
            if (!anchorFromBook[0] && value != refinedAt[0]) anchor[0] = (f * latestChars).roundToInt()
        }
    }
    LaunchedEffect(Unit) {
        SoftChime.prepare()
    }
    LaunchedEffect(story.id) {
        if (anchorStory[0] != story.id) {
            anchorStory[0] = story.id
            anchor[0] = 0
            anchorFromBook[0] = false
            refinedAt[0] = -1
        }
        scroll.scrollTo(0)
        fraction = 0f
        maxFraction[0] = 0f
        timedWords[0] = story.words
        if (artKey != null && revealedId != story.id) {
            // The painting reveal brings the text in when it settles into the header.
            contentAlpha.snapTo(0f)
        } else if (calmMotion) {
            contentAlpha.snapTo(1f)
        } else {
            contentAlpha.animateTo(1f, tween(durationMillis = 520))
        }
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
        // v3.1.0: one more flower in the "Lighter days" garden (PharmacyGarden.kt).
        LighterDays.record(context, moodKey, story.title)
        logTimed()
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        celebrating = true
    }

    fun another(action: () -> Unit = onAnother) {
        if (switching[0] || closed[0] || celebrating) return
        switching[0] = true
        scope.launch {
            if (!calmMotion) contentAlpha.animateTo(0f, tween(durationMillis = 220))
            logTimed()
            action()
            switching[0] = false
            // Safety net: if no new story arrived, bring the text back.
            delay(900L)
            if (!revealingNow && !contentAlpha.isRunning && contentAlpha.value < 1f) contentAlpha.animateTo(1f, tween(durationMillis = 300))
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

    val readAloudText: String = remember(story.id) { pharmacyReadAloudText(story) }

    // v3.4.0: wide screens read the story as an open book (OpenBookReader.kt); portrait and narrow screens keep the
    // scrolling column. One read-aloud state serves both (the book turns with the voice) and the pill is movable
    // content, so turning the phone mid-story keeps it reading. [anchor] keeps the reading place across layouts.
    val readState = rememberReadAloudState()
    val readAloud = remember(readState) {
        movableContentOf { args: PharmacyReadArgs ->
            ReadAloudControl(
                text = args.text,
                palette = args.palette,
                calmMotion = args.calmMotion,
                state = readState,
                showVoiceHint = args.hint
            )
        }
    }
    val configuration = LocalConfiguration.current
    val bookMode = readerWantsBook(configuration.screenWidthDp.toFloat(), configuration.screenHeightDp.toFloat())
    val shortScreen = configuration.screenHeightDp < 480
    // v3.5.1: the open meaning card (its word) lives here, above the column / open-book switch, and is saved: a fold
    // or unfold swaps the layout under it but the card stays open, refits and keeps its meaning. A new story starts
    // with no card.
    val lookup = rememberWordLookupState(story.id)
    // v3.6.4: "Write a note to future you?" (FutureNotes.kt), held here too so a fold keeps a half-written note.
    val noteOffer = rememberFutureNoteOfferState(story.id)

    fun setSize(newSize: Float) {
        val s = newSize.coerceIn(PHARMACY_TEXT_MIN, PHARMACY_TEXT_MAX)
        if (s == textSize) return
        textSize = s
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        if (s == PHARMACY_TEXT_DEFAULT) prefs.edit().remove(PHARMACY_TEXT_KEY).apply() else prefs.edit().putFloat(PHARMACY_TEXT_KEY, s).apply()
    }

    FoldSafeDialog(onDismissRequest = { close() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize()) {
            if (!readerHidden) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = backdropAlpha.value }
                        .background(Brush.verticalGradient(listOf(palette.pageSurface, palette.pageSecondary)))
                ) {
                    val checkIn: @Composable () -> Unit = {
                        PharmacyCheckIn(
                            palette = palette,
                            question = PharmacyGuide.checkInQuestion(moodKey),
                            canAnother = canAnother,
                            anotherLabel = anotherLabel,
                            onYes = { celebrate() },
                            onAnother = { another() },
                            onDose = if (onDose != null) ({ another(onDose) }) else null,
                            book = book,
                            bookSaved = bookSaved,
                            onSaveBook = onSaveBook
                        )
                        // v3.6.4: once the end is reached, an optional line for future you (offered once per story).
                        FutureNoteOffer(
                            palette = palette,
                            state = noteOffer,
                            feelingKey = moodKey,
                            storyTitle = story.title,
                            reached = { fraction >= 0.9f }
                        )
                    }
                    if (bookMode) {
                        key(story.id) {
                            PharmacyBookView(
                                palette = palette,
                                calmMotion = calmMotion,
                                kicker = kicker,
                                story = story,
                                textSize = textSize,
                                short = shortScreen,
                                artKey = artKey,
                                revealing = revealing,
                                headerAlpha = { headerAlpha.value },
                                contentAlpha = { contentAlpha.value },
                                // The plate must sit still for the painting to settle onto it: the text only fades.
                                contentShift = { 0f },
                                fraction = fraction,
                                anchor = anchor,
                                anchorFromBook = anchorFromBook,
                                anchorStory = anchorStory,
                                readState = readState,
                                lookup = lookup,
                                readAloud = { readAloud(PharmacyReadArgs(readAloudText, palette, calmMotion, false)) },
                                isFavourite = isFavourite,
                                onToggleFavourite = onToggleFavourite,
                                onClose = { close() },
                                onSmaller = { setSize(textSize - 1.5f) },
                                onLarger = { setSize(textSize + 1.5f) },
                                onHeaderBounds = { b -> if (b != headerBounds.value) headerBounds.value = b },
                                onViewPainting = { viewerOpen = true },
                                onShare = if (shareFeelingLabel != null) ({ sharing = true }) else null,
                                onProgress = { f ->
                                    fraction = f
                                    if (f > maxFraction[0]) maxFraction[0] = f
                                },
                                checkIn = checkIn
                            )
                        }
                    } else {
                        // Portrait and narrow screens: the scrolling column, as before. Coming back from the open book
                        // (a rotation), it scrolls to about the same place.
                        // v3.5: coming from the book, the column stays clear until it stands at the book's place (no jump).
                        val columnAlpha = remember { Animatable(if (anchorFromBook[0] && anchor[0] > 0) 0f else 1f) }
                        LaunchedEffect(Unit) {
                            if (anchorFromBook[0] && anchor[0] > 0) {
                                snapshotFlow { scroll.maxValue }.first { it != Int.MAX_VALUE }
                                withFrameNanos { }
                                // v3.5: to the paragraph that holds the book's place (the proportional guess as a fallback).
                                val exact = columnScrollForChar(story.paragraphs, paraCoords, columnTop[0], scroll.value, anchor[0])
                                val target = exact ?: (anchor[0].toFloat() / storyChars.toFloat() * scroll.maxValue.toFloat()).roundToInt()
                                if (scroll.maxValue in 1 until Int.MAX_VALUE) scroll.scrollTo(target.coerceIn(0, scroll.maxValue))
                                refinedAt[0] = scroll.value
                            }
                            anchorFromBook[0] = false
                            if (columnAlpha.value < 1f) columnAlpha.animateTo(1f, tween(durationMillis = if (calmMotion) 120 else 220))
                        }
                        // v3.5: whenever the column comes to rest, the place is read exactly from the paragraph at its top.
                        LaunchedEffect(story.id) {
                            val paragraphs = story.paragraphs
                            val coords = paraCoords
                            snapshotFlow { scroll.isScrollInProgress }.collect { moving ->
                                if (!moving && !anchorFromBook[0]) {
                                    val c = columnCharAtTop(paragraphs, coords, columnTop[0])
                                    if (c != null) {
                                        anchor[0] = c
                                        refinedAt[0] = scroll.value
                                    }
                                }
                            }
                        }
                        Column(Modifier.fillMaxSize()) {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    Modifier
                                        .size(48.dp)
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
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (onToggleFavourite != null) {
                                    Box(
                                        Modifier
                                            .size(48.dp)
                                            .clip(CircleShape)
                                            .clickable(role = Role.Button) {
                                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                                onToggleFavourite()
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Rounded.Favorite,
                                            contentDescription = if (isFavourite) "Remove from favourites" else "Add to favourites",
                                            tint = if (isFavourite) palette.accentGold else palette.secondaryText.copy(alpha = 0.38f)
                                        )
                                    }
                                    Spacer(Modifier.width(6.dp))
                                }
                                PharmacySizeButton(palette, "A−", 13) { setSize(textSize - 1.5f) }
                                PharmacySizeButton(palette, "A+", 17) { setSize(textSize + 1.5f) }
                            }
                            // v3.1.0: "Read it to me" (ReadAloud.kt).
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(start = 16.dp, end = 12.dp, bottom = 6.dp),
                                contentAlignment = Alignment.CenterEnd
                            ) {
                                Row(
                                    Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    key(story.id) {
                                        readAloud(PharmacyReadArgs(readAloudText, palette, calmMotion, true))
                                    }
                                }
                            }
                            val progressGold = palette.accentGold
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(2.dp)
                                    .background(palette.accentGold.copy(alpha = 0.14f))
                                    .drawBehind {
                                        val w = size.width * fraction.coerceIn(0f, 1f)
                                        val x = if (layoutDirection == LayoutDirection.Rtl) size.width - w else 0f
                                        drawRect(progressGold, topLeft = Offset(x, 0f), size = Size(w, size.height))
                                    }
                            )
                            Box(
                                Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .onGloballyPositioned { c -> columnTop[0] = c.positionInRoot().y }
                                    .graphicsLayer { alpha = columnAlpha.value }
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
                                            .padding(horizontal = 26.dp, vertical = 28.dp)
                                    ) {
                                        if (artKey != null) {
                                            // v3.0.0: pharmart's painted header (PharmacyArt.kt), fading into the page.
                                            // v3.2.0: the reveal settles into it; a tap shows the whole painting.
                                            PharmacyArtHeader(
                                                key = artKey,
                                                modifier = Modifier
                                                    .onGloballyPositioned { coords ->
                                                        val b = coords.boundsInWindow()
                                                        if (b != headerBounds.value) headerBounds.value = b
                                                    }
                                                    .graphicsLayer { alpha = headerAlpha.value }
                                                    .clip(RoundedCornerShape(22.dp))
                                                    .clickable(
                                                        enabled = !revealing,
                                                        role = Role.Button,
                                                        onClickLabel = "View the whole painting"
                                                    ) {
                                                        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                                        viewerOpen = true
                                                    },
                                                height = 230.dp,
                                                calmMotion = calmMotion,
                                                fadeTo = palette.pageSurface
                                            )
                                            Spacer(Modifier.height(18.dp))
                                        }
                                        Column(
                                            Modifier
                                                .fillMaxWidth()
                                                .graphicsLayer {
                                                    alpha = contentAlpha.value
                                                    translationY = (1f - contentAlpha.value) * rise
                                                }
                                        ) {
                                            PharmacyStoryBody(
                                                palette,
                                                story,
                                                textSize,
                                                calmMotion = calmMotion,
                                                onShare = if (shareFeelingLabel != null) ({ sharing = true }) else null,
                                                paraCoords = paraCoords,
                                                lookup = lookup
                                            )
                                            Spacer(Modifier.height(30.dp))
                                            checkIn()
                                            Spacer(Modifier.height(36.dp))
                                        }
                                    }
                                }
                            }
                            Text(
                                text = endNote,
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
                    // v3.5.1: composed above the switch, so folding / unfolding never closes an open meaning card.
                    WordLookupCard(palette, lookup)
                }
            }
            val revealKey = artKey
            if (revealKey != null && revealing && !readerHidden && !celebrating) {
                val revealFor = story.id
                key(revealFor) {
                    PaintingReveal(
                        artKey = revealKey,
                        origin = if (revealFor == firstStoryId) originRect else null,
                        header = { headerBounds.value },
                        calmMotion = calmMotion,
                        fadeTo = if (bookMode) bookPaper(palette) else palette.pageSurface,
                        headerCorner = if (bookMode) PHARMACY_PLATE_CORNER else 22.dp,
                        onCovered = {
                            scope.launch {
                                backdropAlpha.snapTo(1f)
                                headerAlpha.snapTo(0f)
                            }
                        },
                        onSettling = {
                            scope.launch {
                                contentAlpha.animateTo(
                                    1f,
                                    tween(durationMillis = if (calmMotion) 320 else 580, easing = FastOutSlowInEasing)
                                )
                            }
                        },
                        onSettled = { scope.launch { headerAlpha.snapTo(1f) } },
                        onFinished = { revealedId = revealFor }
                    )
                }
            }
            // v3.6: Pip's one-time hint about the word card, once the painting has settled (PipTour.kt).
            PipHintLayer(
                id = PipHints.READER,
                ready = !revealing && !readerHidden && !celebrating && !viewerOpen && !sharing
            )
            val viewerKey = artKey
            if (viewerOpen && viewerKey != null && !revealing && !readerHidden) {
                PaintingViewer(artKey = viewerKey, calmMotion = calmMotion, onClose = { viewerOpen = false })
            }
            if (sharing && shareFeelingLabel != null) {
                PrescriptionShareDialog(
                    palette = palette,
                    feelingKey = moodKey,
                    feelingLabel = shareFeelingLabel,
                    story = story,
                    onDismiss = { sharing = false }
                )
            }
            // v3.3.0: the garden is composed under the celebration once it covers the reader (held still while the
            // celebration plays), so the celebration's fade-out reveals the hillside and the new flower grows there.
            // Closing the garden closes the reader.
            if (readerHidden && (celebrating || planting)) {
                GardenScene(
                    calmMotion = calmMotion,
                    plant = true,
                    hold = !planting,
                    hidden = !(gardenShown || planting),
                    onClose = { close() }
                )
            }
            if (celebrating) {
                PharmacyCelebration(
                    moodKey = moodKey,
                    calmMotion = calmMotion,
                    onCovered = { readerHidden = true },
                    onFading = { gardenShown = true },
                    onFinished = {
                        if (readerHidden && !closed[0]) {
                            planting = true
                            celebrating = false
                        } else {
                            close()
                        }
                    }
                )
            }
        }
    }
}

/** Title, source, the story itself and the "Take this with you / Try this now" card. */
@Composable
private fun PharmacyStoryBody(
    palette: ThemePalette,
    story: PharmacyStory,
    textSize: Float,
    calmMotion: Boolean = LocalRoomEffects.current.calmMotion,
    onShare: (() -> Unit)? = null,
    paraCoords: Array<LayoutCoordinates?>? = null,
    lookup: WordLookupState? = null,
) {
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
    val newArrival = PharmacyEngine.isNewArrival(story.id)
    val sourceLine = (if (newArrival) "New arrival  ·  " else "") +
        (if (story.isDose) "Pocket dose  ·  " else "") +
        (if (story.source.isNotBlank()) story.source + "  ·  " + minutes + " min" else "$minutes min")
    Text(
        text = sourceLine,
        color = if (story.isFresh || newArrival) palette.accentGold else palette.secondaryText,
        fontFamily = FontFamily.Serif,
        fontStyle = FontStyle.Italic,
        fontSize = (textSize - 3f).coerceAtLeast(13f).sp
    )
    MorningOrnament(palette, Modifier.padding(vertical = 22.dp))
    // v2.9.0: long-press a word for its meaning (DictionaryCard.kt).
    WordLookupHost(palette, lookup) {
        for ((index, paragraph) in story.paragraphs.withIndex()) {
            LookupText(
                text = paragraph,
                color = palette.primaryText,
                fontFamily = FontFamily.Serif,
                fontSize = textSize.sp,
                lineHeight = (textSize * 1.6f).sp,
                modifier = (if (paraCoords != null) Modifier.onPlaced { c -> if (index < paraCoords.size) paraCoords[index] = c } else Modifier)
                    .padding(bottom = (textSize * 0.8f).dp),
                paragraph = index
            )
        }
    }
    if (story.takeaway.isNotBlank()) {
        // v3.0.0: pharmart's prescription slip (PharmacyArt.kt); it starts once it scrolls into view.
        var revealPlay by remember(story.id) { mutableStateOf(false) }
        Spacer(Modifier.height(10.dp))
        TakeawayReveal(
            take = story.takeaway,
            tryThis = story.tryThis,
            modifier = Modifier.onGloballyPositioned { coords ->
                if (!revealPlay) {
                    val rootHeight = coords.findRootCoordinates().size.height
                    if (rootHeight > 0 && coords.positionInRoot().y < rootHeight * 0.86f) revealPlay = true
                }
            },
            play = revealPlay,
            calmMotion = calmMotion,
            textSize = textSize.sp
        )
        if (onShare != null) {
            Spacer(Modifier.height(16.dp))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                PharmacyRxButton(palette, onShare)
            }
        }
    } else if (story.tryThis.isNotBlank()) {
        Spacer(Modifier.height(10.dp))
        PharmacyKeepCard(palette, story, textSize)
    }
}

/** "Share as prescription" (PrescriptionCard.kt). */
@Composable
private fun PharmacyRxButton(palette: ThemePalette, onShare: () -> Unit) {
    Row(
        Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(20.dp))
            .border(1.dp, palette.accentGold.copy(alpha = 0.55f), RoundedCornerShape(20.dp))
            .clickable(role = Role.Button, onClick = onShare)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.Share, contentDescription = null, tint = palette.accentGold, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            text = "Share as prescription",
            color = palette.accentGold,
            fontFamily = FontFamily.Serif,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp
        )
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
    // v3.6.4: the same 40dp ring inside a 48dp touch target.
    Box(
        Modifier
            .minimumInteractiveComponentSize()
            .size(40.dp)
            .clip(CircleShape)
            .border(1.dp, palette.accentGold.copy(alpha = 0.45f), CircleShape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = palette.primaryText, fontFamily = FontFamily.Serif, fontSize = size.sp)
    }
}

/** v3.1.0: the story as one plain text for "Read it to me": title, paragraphs, then the takeaway and the small thing to try. */
private fun pharmacyReadAloudText(story: PharmacyStory): String {
    val sb = StringBuilder()
    val title = story.title.trim()
    if (title.isNotEmpty()) {
        sb.append(title)
        if (title.last() !in ".!?…") sb.append('.')
        sb.append("\n\n")
    }
    for (p in story.paragraphs) {
        if (p.isNotBlank()) sb.append(p.trim()).append("\n\n")
    }
    if (story.takeaway.isNotBlank()) sb.append("Take this with you. ").append(story.takeaway.trim()).append("\n\n")
    if (story.tryThis.isNotBlank()) sb.append("Try this now. ").append(story.tryThis.trim())
    return sb.toString().trim()
}

/** What the movable "Read it to me" pill needs (BookPharmacy's portrait column and open book share one pill). */
private class PharmacyReadArgs(val text: String, val palette: ThemePalette, val calmMotion: Boolean, val hint: Boolean)

/** The open book's painted plate keeps a small, print-like corner; the painting reveal settles onto it. */
internal val PHARMACY_PLATE_CORNER: Dp = 10.dp

/** "Feeling a little lighter?" ([PharmacyGuide.checkInQuestion]), Yes, thanks / Another story, the pocket dose and the book for later. */
@Composable
private fun PharmacyCheckIn(
    palette: ThemePalette,
    question: String,
    canAnother: Boolean,
    anotherLabel: String,
    onYes: () -> Unit,
    onAnother: () -> Unit,
    onDose: (() -> Unit)?,
    book: PharmacyBook?,
    bookSaved: Boolean,
    onSaveBook: () -> Unit,
) {
    val view = LocalView.current
    Column(Modifier.fillMaxWidth()) {
        Text(
            text = question,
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
            MorningButton(palette, "Yes, thanks", filled = true) { onYes() }
            if (canAnother) {
                MorningButton(palette, anotherLabel, filled = false) { onAnother() }
            }
        }
        if (onDose != null) {
            Spacer(Modifier.height(12.dp))
            Text(
                text = "Just a pocket dose  ·  1 min",
                color = palette.accentGold,
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(role = Role.Button) {
                        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        onDose()
                    }
                    .padding(vertical = 14.dp)
            )
        }
        if (book != null) {
            Spacer(Modifier.height(34.dp))
            PharmacyLaterBook(palette, book, bookSaved, onSaveBook)
        }
    }
}

/** The source line under a story's title ("New arrival", "Pocket dose", source, minutes). */
private fun pharmacySourceLine(story: PharmacyStory, newArrival: Boolean): String {
    val minutes = morningMinutes(story.words)
    return (if (newArrival) "New arrival  ·  " else "") +
        (if (story.isDose) "Pocket dose  ·  " else "") +
        (if (story.source.isNotBlank()) story.source + "  ·  " + minutes + " min" else "$minutes min")
}

/** The title as "Read it to me" reads it (see [pharmacyReadAloudText]). */
private fun pharmacyReadTitle(story: PharmacyStory): String {
    val title = story.title.trim()
    if (title.isEmpty()) return ""
    return if (title.last() !in ".!?…") "$title." else title
}

/**
 * v3.4.0: the story as an open book (wide screens). One slim line of chrome (close, kicker, Read it to me, heart,
 * A−/A+), a gold progress hairline, then the book: with a painting, the first spread is the painting as a plate on
 * the left (the reveal settles onto it; tap it for the whole painting) facing the title and the story's first page.
 * The text flows page to page; the "Take this with you / Try this now" slip and the check-in share the final spread.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PharmacyBookView(
    palette: ThemePalette,
    calmMotion: Boolean,
    kicker: String,
    story: PharmacyStory,
    textSize: Float,
    short: Boolean,
    artKey: String?,
    revealing: Boolean,
    headerAlpha: () -> Float,
    contentAlpha: () -> Float,
    contentShift: () -> Float,
    fraction: Float,
    anchor: IntArray,
    anchorFromBook: BooleanArray,
    anchorStory: Array<String>,
    readState: ReadAloudState,
    lookup: WordLookupState,
    readAloud: @Composable () -> Unit,
    isFavourite: Boolean,
    onToggleFavourite: (() -> Unit)?,
    onClose: () -> Unit,
    onSmaller: () -> Unit,
    onLarger: () -> Unit,
    onHeaderBounds: (Rect) -> Unit,
    onViewPainting: () -> Unit,
    onShare: (() -> Unit)?,
    onProgress: (Float) -> Unit,
    checkIn: @Composable () -> Unit,
) {
    val view = LocalView.current
    val localDensity = LocalDensity.current
    val base = rememberBookBaseStyle()
    val spreadCount = remember { mutableIntStateOf(1) }
    val pagerState = rememberPagerState(pageCount = { spreadCount.intValue })
    val ready = remember { Animatable(0f) }
    val restoring = remember { booleanArrayOf(false) }
    val latestProgress by rememberUpdatedState(onProgress)
    val newArrival = PharmacyEngine.isNewArrival(story.id)
    val sourceLine = pharmacySourceLine(story, newArrival)
    val sourceGold = story.isFresh || newArrival
    val readTitle = remember(story.id) { pharmacyReadTitle(story) }
    val hasTake = story.takeaway.isNotBlank() || story.tryThis.isNotBlank()
    val paper = bookPaper(palette)
    val minutesLeft = ((story.words * (1f - fraction)) / MORNING_WPM.toFloat()).roundToInt()
    val note = if (fraction >= 0.985f) "The end" else if (minutesLeft <= 0) "Less than a minute left" else "About $minutesLeft min left"

    Column(
        Modifier
            .fillMaxSize()
            .background(bookDesk(palette))
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(if (short) 50.dp else 60.dp)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button) { onClose() },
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
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            readAloud()
            Spacer(Modifier.width(8.dp))
            if (onToggleFavourite != null) {
                Box(
                    Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button) {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            onToggleFavourite()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.Favorite,
                        contentDescription = if (isFavourite) "Remove from favourites" else "Add to favourites",
                        tint = if (isFavourite) palette.accentGold else palette.secondaryText.copy(alpha = 0.38f)
                    )
                }
                Spacer(Modifier.width(4.dp))
            }
            PharmacySizeButton(palette, "A−", 13) { onSmaller() }
            Spacer(Modifier.width(6.dp))
            PharmacySizeButton(palette, "A+", 17) { onLarger() }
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
        BoxWithConstraints(
            Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            val areaW = constraints.maxWidth
            val areaH = constraints.maxHeight
            val geometry = remember(areaW, areaH, short, textSize, localDensity) {
                bookGeometryFor(areaW, areaH, short, textSize, localDensity.density, localDensity.fontScale)
            }
            val gapPx = with(localDensity) { (textSize * 0.8f).dp.roundToPx() }
            val typeset = remember(geometry, textSize, base, sourceLine, localDensity) {
                with(localDensity) {
                    BookTypeset(
                        widthPx = geometry.textW,
                        heightPx = geometry.textH - 6.dp.roundToPx(),
                        body = base.merge(
                            TextStyle(fontFamily = FontFamily.Serif, fontSize = textSize.sp, lineHeight = (textSize * 1.6f).sp)
                        ),
                        heading = base,
                        paragraphGapPx = gapPx,
                        headingTopPx = 0,
                        headingBottomPx = 0,
                        header = listOf(
                            BookHeaderLine(
                                story.title,
                                base.merge(
                                    TextStyle(
                                        fontFamily = FontFamily.Serif,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = (textSize + 9f).sp,
                                        lineHeight = ((textSize + 9f) * 1.22f).sp
                                    )
                                ),
                                0
                            ),
                            BookHeaderLine(
                                sourceLine,
                                base.merge(
                                    TextStyle(
                                        fontFamily = FontFamily.Serif,
                                        fontStyle = FontStyle.Italic,
                                        fontSize = (textSize - 3f).coerceAtLeast(13f).sp
                                    )
                                ),
                                8.dp.roundToPx()
                            ),
                            BookHeaderLine("  ◆  ", base.merge(TextStyle(fontSize = 9.sp)), 22.dp.roundToPx())
                        ),
                        headerAfterPx = 22.dp.roundToPx(),
                        signature = geometry.textW.toString() + "x" + geometry.textH + "|" + textSize + "|" +
                            localDensity.density + "|" + localDensity.fontScale + "|" + sourceLine.hashCode() + "|" + base.hashCode()
                    )
                }
            }
            val pages = rememberBookPages(
                key = story.id,
                paragraphs = story.paragraphs,
                headings = null,
                readTitle = readTitle,
                leadingArt = artKey != null,
                closing = BOOK_CLOSE_PHARMACY,
                hasTake = hasTake,
                typeset = typeset
            )
            val latestPages by rememberUpdatedState(pages)
            // New pages (first open, rotation, A−/A+): open at the same place in the text, then fade the text in.
            LaunchedEffect(pages) {
                val p = pages ?: return@LaunchedEffect
                restoring[0] = true
                ready.snapTo(0f)
                spreadCount.intValue = p.spreadCount
                // A new story opens at its first spread; a rotation or A−/A+ keeps the place.
                if (anchorStory[0] != story.id) {
                    anchorStory[0] = story.id
                    anchor[0] = 0
                }
                val target = p.spreadOfChar(anchor[0])
                if (pagerState.currentPage != target) pagerState.scrollToPage(target)
                anchorFromBook[0] = true
                restoring[0] = false
                latestProgress(p.progressAt(target))
                ready.animateTo(1f, tween(durationMillis = if (calmMotion) 160 else 260))
            }
            LaunchedEffect(pagerState) {
                snapshotFlow { pagerState.settledPage }.collect { sp ->
                    val p = latestPages
                    if (p != null && !restoring[0]) {
                        anchor[0] = p.charAtSpread(sp)
                        anchorFromBook[0] = true
                        latestProgress(p.progressAt(sp))
                    }
                }
            }
            CompositionLocalProvider(LocalTextStyle provides base) {
                WordLookupHost(palette, lookup) {
                    OpenBook(
                        palette = palette,
                        geometry = geometry,
                        pages = pages,
                        pagerState = pagerState,
                        calmMotion = calmMotion,
                        contentAlpha = { contentAlpha() * ready.value },
                        contentShift = contentShift,
                        note = note,
                        readState = readState
                    ) { page, _, spread ->
                        val bp = pages
                        if (bp != null) {
                            when (page.kind) {
                                BOOK_PAGE_ART -> {
                                    if (artKey != null) {
                                        val plateW = min(geometry.textW.toFloat(), geometry.textH * 2f / 3f)
                                        val plateH = plateW * 1.5f
                                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                            PharmacyArtHeader(
                                                key = artKey,
                                                modifier = Modifier
                                                    .width(with(localDensity) { plateW.toDp() })
                                                    .onGloballyPositioned { coords -> onHeaderBounds(coords.boundsInWindow()) }
                                                    .graphicsLayer { alpha = headerAlpha() }
                                                    .clip(RoundedCornerShape(PHARMACY_PLATE_CORNER))
                                                    .clickable(
                                                        enabled = !revealing,
                                                        role = Role.Button,
                                                        onClickLabel = "View the whole painting"
                                                    ) {
                                                        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                                        onViewPainting()
                                                    },
                                                height = with(localDensity) { plateH.toDp() },
                                                calmMotion = calmMotion,
                                                fadeTo = paper
                                            )
                                        }
                                    }
                                }
                                BOOK_PAGE_TEXT -> {
                                    BookTextPage(page, bp, story.paragraphs, palette, textSize, gapPx, readState) {
                                        Text(
                                            text = story.title,
                                            color = palette.primaryText,
                                            fontFamily = FontFamily.Serif,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = (textSize + 9f).sp,
                                            lineHeight = ((textSize + 9f) * 1.22f).sp
                                        )
                                        Spacer(Modifier.height(8.dp))
                                        Text(
                                            text = sourceLine,
                                            color = if (sourceGold) palette.accentGold else palette.secondaryText,
                                            fontFamily = FontFamily.Serif,
                                            fontStyle = FontStyle.Italic,
                                            fontSize = (textSize - 3f).coerceAtLeast(13f).sp
                                        )
                                        MorningOrnament(palette, Modifier.padding(vertical = 22.dp))
                                    }
                                }
                                else -> {
                                    val showTake = page.kind == BOOK_PAGE_TAKE || page.kind == BOOK_PAGE_TAKE_AND_CHECK_IN
                                    val showCheckIn = page.kind == BOOK_PAGE_CHECK_IN || page.kind == BOOK_PAGE_TAKE_AND_CHECK_IN
                                    val visible by remember(spread) { derivedStateOf { pagerState.settledPage == spread } }
                                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        Column(
                                            Modifier
                                                .fillMaxWidth()
                                                .verticalScroll(rememberScrollState())
                                        ) {
                                            if (showTake) {
                                                if (story.takeaway.isNotBlank()) {
                                                    TakeawayReveal(
                                                        take = story.takeaway,
                                                        tryThis = story.tryThis,
                                                        play = visible,
                                                        calmMotion = calmMotion,
                                                        textSize = textSize.sp
                                                    )
                                                    if (onShare != null) {
                                                        Spacer(Modifier.height(14.dp))
                                                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                                            PharmacyRxButton(palette, onShare)
                                                        }
                                                    }
                                                } else if (story.tryThis.isNotBlank()) {
                                                    PharmacyKeepCard(palette, story, textSize)
                                                }
                                            }
                                            if (showTake && showCheckIn) Spacer(Modifier.height(28.dp))
                                            if (showCheckIn) checkIn()
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
