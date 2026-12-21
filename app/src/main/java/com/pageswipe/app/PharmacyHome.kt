package com.pageswipe.app

import android.content.Context
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

// ---------------------------------------------------------------------------
// v3.0.0 The Book Pharmacy tab (the app's hero feature): a painted hero, "Type how you
// feel", a "Close at hand" row for the hour, six apothecary drawers of feelings and the
// reader's Read list. Every tap on a feeling hands over something new (PharmacyEngine).
// ---------------------------------------------------------------------------

private val PharmCream = Color(0xFFFFF4DE)
private val PharmInk = Color(0xFF140C06)
private val PharmGoldLight = Color(0xFFE2C27A)

/** The story on screen, its feeling and (when opened from the home) a book for later. */
private class PharmOpen(val feeling: PharmacyFeeling, val story: PharmacyStory, val book: PharmacyBook?, val origin: Rect? = null)

/** A line of the Read list dialog: a date / section header or a reading. */
private class PharmListRow(val key: String, val header: String?, val item: PharmacyReadItem?)

private suspend fun pharmFreshReady(context: Context): Boolean = try {
    FreshStories.isAvailable(context)
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    false
}

/**
 * The Book Pharmacy tab. Feelings are grouped into six drawers (PharmacyGuide); a tap on any feeling opens
 * something the reader has not read yet (library, story packs or, on supported phones, a story written fresh).
 */
@Composable
fun PharmacyTabScreen(
    palette: ThemePalette,
    onReadingLogged: (Int, Long) -> Unit,
    onSaveForLater: (String, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val calmMotion = LocalRoomEffects.current.calmMotion
    // v3.2.0: the shelf is a sunlit window by day and a walnut cabinet by night (the room's lighting; dark themes = night).
    val roomFx = LocalRoomEffects.current
    val shelfNight = if (roomFx.isRoom) roomFx.night else palette.isDarkTheme
    var feelings by remember { mutableStateOf<List<PharmacyFeeling>>(emptyList()) }
    var loadFailed by remember { mutableStateOf(false) }
    var freshReady by remember { mutableStateOf(false) }
    var stats by remember { mutableStateOf(PharmacyHomeStats.EMPTY) }
    var statsVersion by remember { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var openGroup by rememberSaveable { mutableStateOf<String?>(null) }
    var doseMode by rememberSaveable { mutableStateOf(false) }
    var reading by remember { mutableStateOf<PharmOpen?>(null) }
    var writingFor by remember { mutableStateOf<PharmacyFeeling?>(null) }
    var showReadList by remember { mutableStateOf(false) }
    var savedTitles by remember { mutableStateOf<Set<String>>(emptySet()) }
    // v3.1.0: shelf tops inside the shelves column (for "Which shelf feels closest?"), the garden, the secret slip.
    var garden by remember { mutableStateOf(LighterGarden.EMPTY) }
    var gardenOpen by rememberSaveable { mutableStateOf(false) }
    var secretOpen by remember { mutableStateOf(false) }
    val busy = remember { booleanArrayOf(false) }
    val writeJob = remember { arrayOfNulls<Job>(1) }
    val listState = rememberLazyListState()
    // The hour behind "Close at hand": read again whenever the app comes back, so a screen left open overnight
    // doesn't keep offering the late-night shelf in the morning.
    var hour by remember { mutableIntStateOf(LocalTime.now().hour) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val h = LocalTime.now().hour
                if (h != hour) hour = h
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        try {
            FreshStories.prepare(context)
        } catch (_: Exception) {
        }
        val loaded: List<PharmacyFeeling> = withContext(Dispatchers.IO) {
            try {
                PharmacyEngine.feelings(context)
            } catch (_: Exception) {
                emptyList()
            }
        }
        if (loaded.isEmpty()) loadFailed = true else feelings = loaded
        freshReady = pharmFreshReady(context)
    }
    LaunchedEffect(Unit) {
        try {
            StoryPacks.refresh(context)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
        val again: List<PharmacyFeeling> = withContext(Dispatchers.IO) {
            try {
                PharmacyEngine.feelings(context)
            } catch (_: Exception) {
                emptyList()
            }
        }
        if (again.isNotEmpty() && again !== feelings) {
            feelings = again
            loadFailed = false
        }
    }
    LaunchedEffect(feelings, statsVersion) {
        if (feelings.isEmpty()) return@LaunchedEffect
        val current = feelings
        val s: PharmacyHomeStats? = withContext(Dispatchers.IO) {
            try {
                PharmacyEngine.homeStats(context, current)
            } catch (_: Exception) {
                null
            }
        }
        if (s != null) stats = s
        val g: LighterGarden = withContext(Dispatchers.IO) { LighterDays.read(context) }
        garden = g
    }
    // The highlighted shelf (chosen from "Which shelf feels closest?") settles back after a moment.
    LaunchedEffect(openGroup) {
        if (openGroup != null) {
            delay(2600L)
            openGroup = null
        }
    }

    val byKey: Map<String, PharmacyFeeling> = remember(feelings) { feelings.associateBy { it.key } }
    val groups: List<PharmacyGroup> = remember(feelings) { PharmacyGuide.arrange(feelings.map { it.key }) }
    val hasDoses: Boolean = remember(feelings) { feelings.any { f -> f.stories.any { it.isDose } } }

    fun startFresh(feeling: PharmacyFeeling, avoidId: String?, book: PharmacyBook?) {
        writingFor = feeling
        writeJob[0] = scope.launch {
            val titles: List<String> = withContext(Dispatchers.IO) {
                try {
                    PharmacyEngine.recentTitles(context, feeling, 20)
                } catch (_: Exception) {
                    emptyList()
                }
            }
            val fresh: FreshStory? = try {
                FreshStories.write(context, feeling.key, feeling.label, titles)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            val story: PharmacyStory? = withContext(Dispatchers.IO) {
                try {
                    val s: PharmacyStory? = if (fresh != null && fresh.paragraphs.any { it.isNotBlank() }) {
                        PharmacyEngine.saveFresh(context, feeling.key, fresh)
                    } else {
                        PharmacyEngine.leastRecentOf(context, feeling, avoidId)
                    }
                    if (s != null) PharmacyEngine.record(context, feeling.key, s, countTap = true)
                    s
                } catch (_: Exception) {
                    null
                }
            }
            writingFor = null
            writeJob[0] = null
            if (story != null) {
                reading = PharmOpen(feeling, story, book)
                statsVersion++
            }
        }
    }

    // "Read one from the shelf instead" (or back) while a fresh story is being written.
    fun cancelWriting() {
        val feeling = writingFor ?: return
        writeJob[0]?.cancel()
        writeJob[0] = null
        writingFor = null
        val avoid = reading?.story?.id
        val book = reading?.book
        scope.launch {
            val s: PharmacyStory? = withContext(Dispatchers.IO) {
                try {
                    val pick = PharmacyEngine.leastRecentOf(context, feeling, avoid)
                    if (pick != null) PharmacyEngine.record(context, feeling.key, pick, countTap = true)
                    pick
                } catch (_: Exception) {
                    null
                }
            }
            if (s != null) {
                reading = PharmOpen(feeling, s, book)
                statsVersion++
            }
        }
    }

    // Every tap = something new: see PharmacyEngine.plan.
    fun tapFeeling(feeling: PharmacyFeeling, doseOnly: Boolean, avoidId: String?, fromHome: Boolean, origin: Rect? = null) {
        if (busy[0] || writingFor != null) return
        busy[0] = true
        focus.clearFocus()
        preloadPharmacyArt(context, feeling.key)
        val keepBook = if (fromHome) null else reading?.book
        scope.launch {
            try {
                val ready = pharmFreshReady(context)
                freshReady = ready
                val book: PharmacyBook? = if (fromHome) {
                    withContext(Dispatchers.IO) {
                        try {
                            PharmacyLibrary.nextLater(context, feeling)
                        } catch (_: Exception) {
                            null
                        }
                    }
                } else {
                    keepBook
                }
                val plan: PharmacyPlan? = withContext(Dispatchers.IO) {
                    try {
                        val p = PharmacyEngine.plan(context, feeling, ready, doseOnly, avoidId)
                        val s = p.story
                        if (s != null) PharmacyEngine.record(context, feeling.key, s, countTap = true)
                        p
                    } catch (_: Exception) {
                        null
                    }
                }
                val picked = plan?.story
                if (plan != null && plan.writeFresh) {
                    startFresh(feeling, avoidId, book)
                } else if (picked != null) {
                    reading = PharmOpen(feeling, picked, book, origin)
                    statsVersion++
                }
            } finally {
                busy[0] = false
            }
        }
    }

    fun openFromList(item: PharmacyReadItem) {
        val feeling = byKey[item.feelingKey] ?: PharmacyFeeling(item.feelingKey, item.feelingLabel, emptyList(), emptyList())
        preloadPharmacyArt(context, feeling.key)
        reading = PharmOpen(feeling, item.story, null)
        scope.launch {
            withContext(Dispatchers.IO) {
                try {
                    PharmacyEngine.record(context, feeling.key, item.story, countTap = false)
                } catch (_: Exception) {
                }
            }
        }
    }

    fun toggleFavourite(feelingKey: String, id: String) {
        val set = PharmacyEngine.toggleFavourite(context, feelingKey, id)
        val old = stats
        stats = PharmacyHomeStats(old.recent, old.totalRead, set)
        statsVersion++
    }

    // v3.4.0: a lazy list (the painted bays compose only near the screen; sprites come from PharmSprites' cache), laid
    // out for the window: two bays side by side on wide screens and in short landscape (smaller bottles there so a bay
    // fits the height), a shorter hero in short landscape, everything centred in a column of at most 1000 dp.
    BoxWithConstraints(modifier.fillMaxSize()) {
        val wide = maxWidth >= 600.dp
        val shortLandscape = maxHeight < 480.dp && maxWidth > maxHeight
        // v3.2.0: two painted shelf bays side by side only where each still fits three bottles with readable tags.
        val shelvesSideBySide = maxWidth >= 840.dp || (shortLandscape && maxWidth >= 620.dp)
        val heroHeight = if (shortLandscape) 160.dp else if (wide) 280.dp else 224.dp
        val column = Modifier
            .widthIn(max = 1000.dp)
            .fillMaxWidth()
            .padding(horizontal = if (wide) 24.dp else 16.dp)
        val searching = query.isNotBlank() && feelings.isNotEmpty()
        // v3.2.1: no habit labels ("Your usual" was removed). The app never tells a reader which
        // feeling they pick most; the "Close at hand" row is chosen by the hour alone.
        val rightNow: List<Pair<String, String>> = remember(hour, byKey) {
            val out = ArrayList<Pair<String, String>>()
            for (k in PharmacyGuide.suggestionsForHour(hour)) if (k in byKey) out.add(Pair(k, ""))
            out
        }
        val bayRows: List<List<PharmacyGroup>> = remember(groups, shelvesSideBySide) {
            if (shelvesSideBySide) groups.chunked(2) else groups.map { listOf(it) }
        }
        // Lazy item index of the first bay row: hero, [search], [right now], the drawers' heading.
        val firstBayIndex = 1 + (if (searching) 1 else 0) + (if (rightNow.isNotEmpty()) 1 else 0) + 1
        val onFeeling: (PharmacyFeeling, Rect?) -> Unit = { f, rect ->
            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            tapFeeling(f, doseMode, null, fromHome = true, origin = rect)
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            contentPadding = PaddingValues(top = 12.dp, bottom = 44.dp)
        ) {
            item(key = "hero") {
                Column(column) {
                    PharmHero(
                        palette = palette,
                        calmMotion = calmMotion,
                        wide = wide && !shortLandscape,
                        height = heroHeight,
                        readCount = stats.totalRead,
                        onReadList = {
                            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                            showReadList = true
                        }
                    )
                    Spacer(Modifier.height(if (shortLandscape) 12.dp else 16.dp))
                    PharmFeelField(
                        palette = palette,
                        value = query,
                        onValueChange = { typed ->
                            // v3.1.0 Easter egg: "leafwhirl" unrolls the secret prescription instead of searching.
                            if (isSecretPrescription(typed)) {
                                query = ""
                                focus.clearFocus()
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                secretOpen = true
                            } else {
                                query = typed.take(120)
                            }
                        },
                        onSearch = { focus.clearFocus() },
                        onClear = { query = "" }
                    )
                }
            }
            if (searching) {
                item(key = "search") {
                    Column(column) {
                        val matches: List<PharmacyFeeling> = remember(query, byKey) {
                            PharmacyGuide.match(query, byKey.keys).mapNotNull { byKey[it] }
                        }
                        Spacer(Modifier.height(14.dp))
                        if (matches.isNotEmpty()) {
                            PharmLabel(palette, "SOUNDS LIKE")
                            Spacer(Modifier.height(8.dp))
                            for (f in matches) {
                                PharmBigFeeling(palette, f) { rect ->
                                    view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                    tapFeeling(f, doseMode, null, fromHome = true, origin = rect)
                                }
                                Spacer(Modifier.height(10.dp))
                            }
                        } else {
                            Text(
                                text = "We couldn't place that one. Which shelf feels closest?",
                                color = palette.secondaryText,
                                fontFamily = FontFamily.Serif,
                                fontStyle = FontStyle.Italic,
                                fontSize = 15.sp,
                                lineHeight = 21.sp
                            )
                            Spacer(Modifier.height(8.dp))
                            for (g in groups) {
                                PharmGroupShortcut(palette, g) {
                                    focus.clearFocus()
                                    openGroup = g.id
                                    for (k in g.keys) preloadPharmacyArt(context, k)
                                    val row = bayRows.indexOfFirst { r -> r.any { it.id == g.id } }.coerceAtLeast(0)
                                    scope.launch { listState.animateScrollToItem(firstBayIndex + row) }
                                }
                            }
                        }
                    }
                }
            }

            if (feelings.isEmpty()) {
                item(key = "closed") {
                    Column(column) {
                        Spacer(Modifier.height(28.dp))
                        Text(
                            text = if (loadFailed) "The pharmacy is closed just now." else "Opening the cabinet…",
                            color = palette.secondaryText,
                            fontFamily = FontFamily.Serif,
                            fontStyle = FontStyle.Italic,
                            fontSize = 16.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            } else {
                if (rightNow.isNotEmpty()) {
                    item(key = "now") {
                        Column(column) {
                            Spacer(Modifier.height(if (shortLandscape) 18.dp else 24.dp))
                            // v3.5.2: "Close at hand", not "Right now": a shelf for the hour, never a guess at how the reader feels.
                            PharmLabel(palette, "CLOSE AT HAND  ·  " + PharmacyGuide.partOfDay(hour).uppercase())
                            Spacer(Modifier.height(10.dp))
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (wide) 14.dp else 10.dp)) {
                                for (pair in rightNow) {
                                    val f = byKey[pair.first]
                                    if (f != null) {
                                        PharmNowCard(
                                            palette = palette,
                                            feeling = f,
                                            tag = pair.second,
                                            artHeight = if (shortLandscape) 96.dp else if (wide) 120.dp else 84.dp,
                                            modifier = Modifier.weight(1f)
                                        ) { rect ->
                                            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                            tapFeeling(f, doseMode, null, fromHome = true, origin = rect)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                item(key = "drawers") {
                    Column(column) {
                        Spacer(Modifier.height(if (shortLandscape) 22.dp else 28.dp))
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                PharmLabel(palette, "FIND YOUR FEELING")
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Take down the bottle that sounds like you.",
                                    color = palette.secondaryText,
                                    fontFamily = FontFamily.Serif,
                                    fontStyle = FontStyle.Italic,
                                    fontSize = 14.sp
                                )
                            }
                            if (hasDoses) {
                                Spacer(Modifier.width(10.dp))
                                PharmDoseToggle(palette, doseMode) {
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    doseMode = !doseMode
                                }
                            }
                        }
                        if (doseMode) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Every feeling now hands you a one-minute pocket dose.",
                                color = palette.accentGold,
                                fontFamily = FontFamily.Serif,
                                fontStyle = FontStyle.Italic,
                                fontSize = 13.sp
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                    }
                }

                // v3.1.0: the apothecary shelf (PharmacyShelf.kt), one shelf bay per feeling group (painted in v3.2.0).
                items(items = bayRows, key = { row -> "bay:" + row.joinToString("|") { it.id } }) { row ->
                    Column(column) {
                        if (row.size == 1 && !shelvesSideBySide) {
                            val g = row[0]
                            ApothecaryShelf(
                                group = g,
                                byKey = byKey,
                                highlighted = openGroup == g.id,
                                calmMotion = calmMotion,
                                onFeeling = onFeeling,
                                modifier = Modifier.fillMaxWidth(),
                                night = shelfNight,
                                compact = shortLandscape
                            )
                        } else {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                for (g in row) {
                                    ApothecaryShelf(
                                        group = g,
                                        byKey = byKey,
                                        highlighted = openGroup == g.id,
                                        calmMotion = calmMotion,
                                        onFeeling = onFeeling,
                                        modifier = Modifier.weight(1f),
                                        night = shelfNight,
                                        compact = shortLandscape
                                    )
                                }
                                if (row.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                        Spacer(Modifier.height(if (shelvesSideBySide) 14.dp else 12.dp))
                    }
                }

                if (freshReady) {
                    item(key = "fresh") {
                        Column(column) {
                            Text(
                                text = "✦  Stories never run out here: new ones are written for you on this phone.",
                                color = palette.secondaryText,
                                fontFamily = FontFamily.Serif,
                                fontStyle = FontStyle.Italic,
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp)
                            )
                        }
                    }
                }

                item(key = "garden") {
                    Column(column) {
                        Spacer(Modifier.height(20.dp))
                        // v3.1.0: "Lighter days", one flower per "Yes, thanks" (PharmacyGarden.kt).
                        // v3.3.0: a still view of the hillside garden; a tap opens it (GardenScene.kt).
                        LighterDaysGarden(
                            palette = palette,
                            garden = garden,
                            onOpen = {
                                view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                gardenOpen = true
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                item(key = "readlist") {
                    Column(column) {
                        Spacer(Modifier.height(24.dp))
                        PharmReadListSection(
                            palette = palette,
                            stats = stats,
                            onSeeAll = {
                                view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                showReadList = true
                            },
                            onOpen = { openFromList(it) },
                            onToggleFavourite = { toggleFavourite(it.feelingKey, it.story.id) }
                        )
                    }
                }
                item(key = "care") {
                    Column(column) {
                        Spacer(Modifier.height(22.dp))
                        Text(
                            text = "Stories for comfort, not medical advice. If you are finding things hard, " +
                                "please talk to someone you trust or a qualified professional.",
                            color = palette.secondaryText.copy(alpha = 0.8f),
                            fontFamily = FontFamily.Serif,
                            fontStyle = FontStyle.Italic,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp)
                        )
                    }
                }
            }
        }
    }

    if (showReadList) {
        PharmacyReadListDialog(
            palette = palette,
            refreshKey = statsVersion,
            order = feelings.map { it.key },
            onOpen = { openFromList(it) },
            onToggleFavourite = { toggleFavourite(it.feelingKey, it.story.id) },
            onDismiss = { showReadList = false }
        )
    }

    val open = reading
    if (open != null) {
        val book = open.book
        val feelingHasDoses = open.feeling.stories.any { it.isDose }
        PharmacyStoryReader(
            palette = palette,
            calmMotion = calmMotion,
            kicker = "Book Pharmacy · " + open.feeling.label,
            moodKey = open.feeling.key,
            story = open.story,
            canAnother = true,
            onAnother = { tapFeeling(open.feeling, doseOnly = false, avoidId = open.story.id, fromHome = false) },
            onClose = {
                reading = null
                statsVersion++
            },
            onReadingLogged = onReadingLogged,
            book = book,
            bookSaved = book != null && book.title in savedTitles,
            onSaveBook = {
                if (book != null && book.title !in savedTitles) {
                    onSaveForLater(book.title, book.author)
                    savedTitles = savedTitles + book.title
                }
            },
            artKey = open.feeling.key,
            anotherLabel = "Another one",
            onDose = if (feelingHasDoses && !open.story.isDose) {
                { tapFeeling(open.feeling, doseOnly = true, avoidId = open.story.id, fromHome = false) }
            } else {
                null
            },
            isFavourite = PharmacyEngine.isFavourite(stats.favourites, open.feeling.key, open.story.id),
            onToggleFavourite = { toggleFavourite(open.feeling.key, open.story.id) },
            shareFeelingLabel = open.feeling.label,
            originRect = open.origin
        )
    }

    if (gardenOpen) {
        LighterGardenDialog(
            calmMotion = calmMotion,
            onClose = {
                gardenOpen = false
                statsVersion++
            }
        )
    }

    if (secretOpen) {
        SecretPrescriptionOverlay(calmMotion = calmMotion, onDismiss = { secretOpen = false })
    }

    val writing = writingFor
    if (writing != null) {
        PharmacyWritingOverlay(palette = palette, feeling = writing, calmMotion = calmMotion, onCancel = { cancelWriting() })
    }
}

// ---- Pieces of the home --------------------------------------------------------------------------------------

@Composable
private fun PharmLabel(palette: ThemePalette, text: String) {
    Text(
        text = text,
        color = palette.accentGold,
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        letterSpacing = 1.8.sp
    )
}

@Composable
private fun PharmHero(
    palette: ThemePalette,
    calmMotion: Boolean,
    wide: Boolean,
    height: androidx.compose.ui.unit.Dp,
    readCount: Int,
    onReadList: () -> Unit,
) {
    val shape = RoundedCornerShape(26.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .height(height)
            .clip(shape)
            .border(1.dp, palette.accentGold.copy(alpha = 0.5f), shape)
    ) {
        PharmacyArtHeader(
            key = "hero",
            height = height,
            calmMotion = calmMotion,
            fadeTo = PharmInk
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color(0x00140C06),
                        0.5f to Color(0x14140C06),
                        1f to Color(0x80140C06)
                    )
                )
        )
        Row(
            Modifier
                .align(Alignment.TopEnd)
                // v3.6.4: the same pill in the same place, inside a 48dp touch target.
                .padding(horizontal = 12.dp, vertical = 5.dp)
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xA6140C06))
                .border(1.dp, PharmCream.copy(alpha = 0.35f), RoundedCornerShape(20.dp))
                .clickable(role = Role.Button, onClick = onReadList)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.AutoStories, contentDescription = null, tint = PharmGoldLight, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(7.dp))
            Text(
                text = if (readCount > 0) "Read list · $readCount" else "Read list",
                color = PharmCream,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp
            )
        }
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .padding(horizontal = 22.dp, vertical = 20.dp)
        ) {
            Box(
                Modifier
                    .width(40.dp)
                    .height(2.dp)
                    .background(PharmGoldLight)
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "The Book Pharmacy",
                color = PharmCream,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.SemiBold,
                fontSize = if (wide) 36.sp else 30.sp,
                lineHeight = if (wide) 42.sp else 36.sp
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Tell us how you feel. We'll hand you a story.",
                color = PharmCream.copy(alpha = 0.92f),
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                fontSize = if (wide) 18.sp else 16.sp,
                lineHeight = if (wide) 24.sp else 22.sp
            )
        }
    }
}

@Composable
private fun PharmFeelField(
    palette: ThemePalette,
    value: String,
    onValueChange: (String) -> Unit,
    onSearch: () -> Unit,
    onClear: () -> Unit,
) {
    val shape = RoundedCornerShape(30.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .height(60.dp)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(palette.cardSurface, palette.elevatedSurface)))
            .border(1.5.dp, palette.accentGold.copy(alpha = 0.6f), shape)
            .padding(start = 18.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.Search, contentDescription = null, tint = palette.accentGold, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(12.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) {
                Text(
                    text = "Type how you feel…",
                    color = palette.secondaryText.copy(alpha = 0.85f),
                    fontFamily = FontFamily.Serif,
                    fontStyle = FontStyle.Italic,
                    fontSize = 18.sp,
                    maxLines = 1
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(color = palette.primaryText, fontFamily = FontFamily.Serif, fontSize = 18.sp),
                cursorBrush = SolidColor(palette.accentGold),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (value.isNotEmpty()) {
            Box(
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onClear),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "Clear", tint = palette.secondaryText)
            }
        }
    }
}

/** A large "Sounds like" suggestion: art, the feeling and its hint. */
@Composable
private fun PharmBigFeeling(palette: ThemePalette, feeling: PharmacyFeeling, onClick: (Rect?) -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    val thumb = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val toScreen = rememberScreenRectOf()
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.verticalGradient(listOf(palette.cardSurface, palette.elevatedSurface)))
            .border(1.dp, palette.accentGold.copy(alpha = 0.55f), shape)
            .clickable(role = Role.Button) { onClick(toScreen(thumb[0])) }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PharmacyArtThumb(
            key = feeling.key,
            modifier = Modifier
                .size(64.dp)
                .onGloballyPositioned { thumb[0] = it },
            corner = 14.dp
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = feeling.label,
                color = palette.primaryText,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 22.sp,
                lineHeight = 26.sp
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = PharmacyGuide.hintFor(feeling.key),
                color = palette.secondaryText,
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = palette.accentGold)
    }
}

@Composable
private fun PharmGroupShortcut(palette: ThemePalette, group: PharmacyGroup, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = group.title,
                color = palette.primaryText,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 17.sp
            )
            Text(
                text = group.description,
                color = palette.secondaryText,
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                fontSize = 13.sp
            )
        }
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = palette.accentGold)
    }
}

/** One card of the "Close at hand" row. */
@Composable
private fun PharmNowCard(
    palette: ThemePalette,
    feeling: PharmacyFeeling,
    tag: String,
    artHeight: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
    onClick: (Rect?) -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    val art = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val toScreen = rememberScreenRectOf()
    Column(
        modifier
            .clip(shape)
            .background(palette.cardSurface)
            .border(1.dp, palette.accentGold.copy(alpha = 0.4f), shape)
            .clickable(role = Role.Button) { onClick(toScreen(art[0])) }
    ) {
        PharmacyArtThumb(
            key = feeling.key,
            modifier = Modifier
                .fillMaxWidth()
                .height(artHeight)
                .onGloballyPositioned { art[0] = it },
            corner = 0.dp
        )
        Column(Modifier.padding(horizontal = 10.dp, vertical = 9.dp)) {
            Text(
                text = feeling.label,
                color = palette.primaryText,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                lineHeight = 18.sp,
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = tag.ifBlank { " " },
                color = palette.accentGold,
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                fontSize = 11.sp,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun PharmDoseToggle(palette: ThemePalette, on: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Row(
        Modifier
            .minimumInteractiveComponentSize()
            .clip(shape)
            .background(if (on) palette.accentGold.copy(alpha = 0.16f) else Color.Transparent)
            .border(1.dp, palette.accentGold.copy(alpha = if (on) 0.85f else 0.4f), shape)
            .clickable(role = Role.Switch, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (on) {
            Icon(Icons.Rounded.Check, contentDescription = null, tint = palette.accentGold, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = "Just a pocket dose",
            color = palette.accentGold,
            fontFamily = FontFamily.Serif,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp
        )
    }
}

// ---- Read list -----------------------------------------------------------------------------------------------

@Composable
private fun PharmReadListSection(
    palette: ThemePalette,
    stats: PharmacyHomeStats,
    onSeeAll: () -> Unit,
    onOpen: (PharmacyReadItem) -> Unit,
    onToggleFavourite: (PharmacyReadItem) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            PharmLabel(palette, "YOUR READ LIST")
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Every story you open lands here.",
                color = palette.secondaryText,
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                fontSize = 14.sp
            )
        }
        if (stats.totalRead > 0) {
            Text(
                text = "See all",
                color = palette.accentGold,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(role = Role.Button, onClick = onSeeAll)
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            )
        }
    }
    Spacer(Modifier.height(10.dp))
    if (stats.recent.isEmpty()) {
        Text(
            text = "Nothing here yet. Tap a feeling and your first story will be waiting.",
            color = palette.secondaryText,
            fontFamily = FontFamily.Serif,
            fontStyle = FontStyle.Italic,
            fontSize = 14.sp,
            lineHeight = 20.sp
        )
    } else {
        val shape = RoundedCornerShape(18.dp)
        Column(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(palette.cardSurface)
                .border(1.dp, palette.accentGold.copy(alpha = 0.3f), shape)
                .padding(vertical = 4.dp)
        ) {
            for (item in stats.recent) {
                PharmReadRow(palette, item, onOpen = { onOpen(item) }, onToggleFavourite = { onToggleFavourite(item) })
            }
        }
    }
}

@Composable
private fun PharmReadRow(palette: ThemePalette, item: PharmacyReadItem, onOpen: () -> Unit, onToggleFavourite: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onOpen)
            .padding(start = 12.dp, end = 4.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PharmacyArtThumb(key = item.feelingKey, modifier = Modifier.size(46.dp), corner = 12.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = item.story.title.ifBlank { "A story" },
                color = palette.primaryText,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp,
                lineHeight = 20.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            val kind = when {
                item.story.isFresh -> "Written fresh for you"
                item.story.isDose -> "Pocket dose"
                else -> "Story"
            }
            Text(
                text = item.feelingLabel + "  ·  " + kind,
                color = palette.secondaryText,
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box(
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onToggleFavourite),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Rounded.Favorite,
                contentDescription = if (item.favourite) "Remove from favourites" else "Add to favourites",
                tint = if (item.favourite) palette.accentGold else palette.secondaryText.copy(alpha = 0.3f),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

private fun pharmDayLabel(time: Long, today: LocalDate): String {
    val d = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).toLocalDate()
    return when {
        d == today -> "Today"
        d == today.minusDays(1) -> "Yesterday"
        d.year == today.year -> d.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.ENGLISH))
        else -> d.format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH))
    }
}

/** Everything read, newest first and grouped by day, favourites on top, with a feeling filter. */
@Composable
private fun PharmacyReadListDialog(
    palette: ThemePalette,
    refreshKey: Int,
    order: List<String>,
    onOpen: (PharmacyReadItem) -> Unit,
    onToggleFavourite: (PharmacyReadItem) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var items by remember { mutableStateOf<List<PharmacyReadItem>?>(null) }
    var chosen by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(refreshKey) {
        val loaded: List<PharmacyReadItem> = withContext(Dispatchers.IO) {
            try {
                PharmacyEngine.readList(context)
            } catch (_: Exception) {
                emptyList()
            }
        }
        items = loaded
    }
    val all = items ?: emptyList()
    val present: List<Pair<String, String>> = remember(all, order) {
        val labels = LinkedHashMap<String, String>()
        for (entry in all) if (entry.feelingKey !in labels) labels[entry.feelingKey] = entry.feelingLabel
        val keys = order.filter { it in labels } + labels.keys.filter { it !in order }
        keys.map { Pair(it, labels[it] ?: it) }
    }
    val rows: List<PharmListRow> = remember(all, chosen) {
        val only = chosen
        val shown = if (only == null) all else all.filter { it.feelingKey == only }
        val out = ArrayList<PharmListRow>()
        val favs = shown.filter { it.favourite }
        if (favs.isNotEmpty()) {
            out.add(PharmListRow("h:fav", "Saved favourites", null))
            for (f in favs) out.add(PharmListRow("f:" + f.feelingKey + "|" + f.story.id, null, f))
        }
        val today = LocalDate.now()
        var lastHeader: String? = null
        for (entry in shown) {
            val label = pharmDayLabel(entry.time, today)
            if (label != lastHeader) {
                out.add(PharmListRow("h:d:$label", label, null))
                lastHeader = label
            }
            out.add(PharmListRow("d:" + entry.feelingKey + "|" + entry.story.id, null, entry))
        }
        out
    }

    FoldSafeDialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        // v3.4.0: on wide screens the list stays a comfortable reading column, centred on the page colour.
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(palette.pageSurface, palette.pageSecondary))),
            contentAlignment = Alignment.TopCenter
        ) {
        Column(
            Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize()
        ) {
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
                        .clickable(role = Role.Button, onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = palette.secondaryText)
                }
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Your read list",
                        color = palette.primaryText,
                        fontFamily = FontFamily.Serif,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 22.sp
                    )
                    Text(
                        text = when (all.size) {
                            0 -> "Book Pharmacy"
                            1 -> "Book Pharmacy · 1 story"
                            else -> "Book Pharmacy · ${all.size} stories"
                        },
                        color = palette.secondaryText,
                        fontFamily = FontFamily.Serif,
                        fontStyle = FontStyle.Italic,
                        fontSize = 13.sp
                    )
                }
            }
            if (present.size > 1) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PharmFilterPill(palette, "All", chosen == null) { chosen = null }
                    for (p in present) {
                        PharmFilterPill(palette, p.second, chosen == p.first) {
                            chosen = if (chosen == p.first) null else p.first
                        }
                    }
                }
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(palette.accentGold.copy(alpha = 0.18f))
            )
            if (items != null && rows.isEmpty()) {
                Text(
                    text = "Nothing here yet. Tap a feeling and your first story will be waiting.",
                    color = palette.secondaryText,
                    fontFamily = FontFamily.Serif,
                    fontStyle = FontStyle.Italic,
                    fontSize = 15.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(28.dp)
                )
            }
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                items(rows, key = { it.key }) { row ->
                    val item = row.item
                    Box(
                        Modifier
                            .widthIn(max = 720.dp)
                            .fillMaxWidth()
                    ) {
                        if (item == null) {
                            Text(
                                text = (row.header ?: "").uppercase(),
                                color = palette.accentGold,
                                fontFamily = FontFamily.Serif,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp,
                                letterSpacing = 1.8.sp,
                                modifier = Modifier.padding(start = 12.dp, top = 18.dp, bottom = 4.dp)
                            )
                        } else {
                            PharmReadRow(palette, item, onOpen = { onOpen(item) }, onToggleFavourite = { onToggleFavourite(item) })
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun PharmFilterPill(palette: ThemePalette, label: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(
        Modifier
            .minimumInteractiveComponentSize()
            .clip(shape)
            .background(if (selected) palette.accentGold.copy(alpha = 0.18f) else Color.Transparent)
            .border(1.dp, palette.accentGold.copy(alpha = if (selected) 0.85f else 0.4f), shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) palette.primaryText else palette.secondaryText,
            fontFamily = FontFamily.Serif,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            fontSize = 13.sp,
            maxLines = 1
        )
    }
}

// ---- "Writing something new for you…" ------------------------------------------------------------------------

@Composable
private fun PharmacyWritingOverlay(palette: ThemePalette, feeling: PharmacyFeeling, calmMotion: Boolean, onCancel: () -> Unit) {
    FoldSafeDialog(onDismissRequest = onCancel, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .background(PharmInk)
        ) {
            PharmacyArtHeader(key = feeling.key, height = maxHeight, calmMotion = calmMotion, fadeTo = PharmInk)
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color(0x00140C06),
                            0.45f to Color(0x33140C06),
                            1f to Color(0xEB140C06)
                        )
                    )
            )
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 28.dp, vertical = 44.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = ("For " + feeling.label).uppercase(),
                    color = PharmGoldLight,
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    letterSpacing = 2.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Writing something new for you…",
                    color = PharmCream,
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 26.sp,
                    lineHeight = 32.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "A story no one has read before, just for this feeling.",
                    color = PharmCream.copy(alpha = 0.82f),
                    fontFamily = FontFamily.Serif,
                    fontStyle = FontStyle.Italic,
                    fontSize = 15.sp,
                    lineHeight = 21.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(22.dp))
                PharmQuillLine(calmMotion)
                Spacer(Modifier.height(26.dp))
                Text(
                    text = "Read one from the shelf instead",
                    color = PharmCream,
                    fontFamily = FontFamily.Serif,
                    fontSize = 14.sp,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(22.dp))
                        .border(1.dp, PharmCream.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
                        .clickable(role = Role.Button, onClick = onCancel)
                        .padding(horizontal = 18.dp, vertical = 12.dp)
                )
            }
        }
    }
}

/** A thin gold line with a slow travelling glint (static when calm). */
@Composable
private fun PharmQuillLine(calmMotion: Boolean) {
    Box(
        Modifier
            .width(180.dp)
            .height(2.dp)
            .clip(RoundedCornerShape(1.dp))
            .background(PharmGoldLight.copy(alpha = if (calmMotion) 0.7f else 0.22f))
    ) {
        if (!calmMotion) {
            val transition = rememberInfiniteTransition(label = "pharmQuill")
            val p by transition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 1800, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart
                ),
                label = "pharmQuillP"
            )
            Box(
                Modifier
                    .width(54.dp)
                    .height(2.dp)
                    .graphicsLayer { translationX = (p * (180f + 54f) - 54f) * density }
                    .background(PharmGoldLight)
            )
        }
    }
}
