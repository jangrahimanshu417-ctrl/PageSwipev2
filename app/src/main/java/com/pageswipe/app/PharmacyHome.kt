package com.pageswipe.app

import android.content.Context
import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------
// v3.0.0 The Book Pharmacy tab (the app's hero feature): a painted hero, "Type how you
// feel", a "Right now" row for the hour, six apothecary drawers of feelings and the
// reader's Read list. Every tap on a feeling hands over something new (PharmacyEngine).
// ---------------------------------------------------------------------------

private val PharmCream = Color(0xFFFFF4DE)
private val PharmInk = Color(0xFF140C06)
private val PharmGoldLight = Color(0xFFE2C27A)

/** The story on screen, its feeling and (when opened from the home) a book for later. */
private class PharmOpen(val feeling: PharmacyFeeling, val story: PharmacyStory, val book: PharmacyBook?)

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
    var drawersY by remember { mutableIntStateOf(0) }
    val busy = remember { booleanArrayOf(false) }
    val writeJob = remember { arrayOfNulls<Job>(1) }
    val scroll = rememberScrollState()
    val hour = remember { LocalTime.now().hour }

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
    fun tapFeeling(feeling: PharmacyFeeling, doseOnly: Boolean, avoidId: String?, fromHome: Boolean) {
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
                    reading = PharmOpen(feeling, picked, book)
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
        stats = PharmacyHomeStats(old.readCounts, old.mostChosen, old.recent, old.totalRead, set)
        statsVersion++
    }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val wide = maxWidth >= 600.dp
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(scroll),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                Modifier
                    .widthIn(max = 1000.dp)
                    .fillMaxWidth()
                    .padding(horizontal = if (wide) 24.dp else 16.dp, vertical = 12.dp)
            ) {
                PharmHero(
                    palette = palette,
                    calmMotion = calmMotion,
                    wide = wide,
                    readCount = stats.totalRead,
                    onReadList = {
                        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        showReadList = true
                    }
                )
                Spacer(Modifier.height(16.dp))
                PharmFeelField(
                    palette = palette,
                    value = query,
                    onValueChange = { query = it.take(120) },
                    onSearch = { focus.clearFocus() },
                    onClear = { query = "" }
                )
                if (query.isNotBlank() && feelings.isNotEmpty()) {
                    val matches: List<PharmacyFeeling> = PharmacyGuide.match(query, byKey.keys).mapNotNull { byKey[it] }
                    Spacer(Modifier.height(14.dp))
                    if (matches.isNotEmpty()) {
                        PharmLabel(palette, "SOUNDS LIKE")
                        Spacer(Modifier.height(8.dp))
                        for (f in matches) {
                            PharmBigFeeling(palette, f) {
                                view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                tapFeeling(f, doseMode, null, fromHome = true)
                            }
                            Spacer(Modifier.height(10.dp))
                        }
                    } else {
                        Text(
                            text = "We couldn't place that one. Which drawer feels closest?",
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
                                scope.launch { scroll.animateScrollTo(drawersY) }
                            }
                        }
                    }
                }

                if (feelings.isEmpty()) {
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
                } else {
                    val rightNow: List<Pair<String, String>> = remember(hour, byKey, stats.mostChosen) {
                        val out = ArrayList<Pair<String, String>>()
                        for (k in PharmacyGuide.suggestionsForHour(hour)) if (k in byKey) out.add(Pair(k, ""))
                        val usual = stats.mostChosen
                        if (usual != null && usual in byKey && out.none { it.first == usual }) out.add(Pair(usual, "Your usual"))
                        out
                    }
                    if (rightNow.isNotEmpty()) {
                        Spacer(Modifier.height(24.dp))
                        PharmLabel(palette, "RIGHT NOW  ·  " + PharmacyGuide.partOfDay(hour).uppercase())
                        Spacer(Modifier.height(10.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            for (pair in rightNow) {
                                val f = byKey[pair.first] ?: continue
                                PharmNowCard(
                                    palette = palette,
                                    feeling = f,
                                    tag = pair.second,
                                    artHeight = if (wide) 120.dp else 84.dp,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                    tapFeeling(f, doseMode, null, fromHome = true)
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(28.dp))
                    Column(Modifier.onGloballyPositioned { drawersY = it.positionInParent().y.roundToInt() }) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                PharmLabel(palette, "FIND YOUR FEELING")
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Open the drawer that sounds like you.",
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
                        val onToggle: (PharmacyGroup) -> Unit = { g ->
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            val opening = openGroup != g.id
                            openGroup = if (opening) g.id else null
                            // Warm the paintings of this drawer so the story opening shows them on its first frame.
                            if (opening) {
                                g.keys.forEach { k -> preloadPharmacyArt(context, k) }
                            }
                        }
                        val onFeeling: (PharmacyFeeling) -> Unit = { f ->
                            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                            tapFeeling(f, doseMode, null, fromHome = true)
                        }
                        if (wide) {
                            for (pair in groups.chunked(2)) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    for (g in pair) {
                                        PharmDrawer(
                                            palette = palette,
                                            calmMotion = calmMotion,
                                            group = g,
                                            byKey = byKey,
                                            counts = stats.readCounts,
                                            open = openGroup == g.id,
                                            onToggle = { onToggle(g) },
                                            onFeeling = onFeeling,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                                }
                                Spacer(Modifier.height(14.dp))
                            }
                        } else {
                            for (g in groups) {
                                PharmDrawer(
                                    palette = palette,
                                    calmMotion = calmMotion,
                                    group = g,
                                    byKey = byKey,
                                    counts = stats.readCounts,
                                    open = openGroup == g.id,
                                    onToggle = { onToggle(g) },
                                    onFeeling = onFeeling,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(Modifier.height(12.dp))
                            }
                        }
                        if (freshReady) {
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
                Spacer(Modifier.height(32.dp))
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
            shareFeelingLabel = open.feeling.label
        )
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
private fun PharmHero(palette: ThemePalette, calmMotion: Boolean, wide: Boolean, readCount: Int, onReadList: () -> Unit) {
    val shape = RoundedCornerShape(26.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .height(if (wide) 280.dp else 224.dp)
            .clip(shape)
            .border(1.dp, palette.accentGold.copy(alpha = 0.5f), shape)
    ) {
        PharmacyArtHeader(
            key = "hero",
            height = if (wide) 280.dp else 224.dp,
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
                .padding(12.dp)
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
                    .size(40.dp)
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
private fun PharmBigFeeling(palette: ThemePalette, feeling: PharmacyFeeling, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.verticalGradient(listOf(palette.cardSurface, palette.elevatedSurface)))
            .border(1.dp, palette.accentGold.copy(alpha = 0.55f), shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PharmacyArtThumb(key = feeling.key, modifier = Modifier.size(64.dp), corner = 14.dp)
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

/** One card of the "Right now" row. */
@Composable
private fun PharmNowCard(
    palette: ThemePalette,
    feeling: PharmacyFeeling,
    tag: String,
    artHeight: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier
            .clip(shape)
            .background(palette.cardSurface)
            .border(1.dp, palette.accentGold.copy(alpha = 0.4f), shape)
            .clickable(role = Role.Button, onClick = onClick)
    ) {
        PharmacyArtThumb(
            key = feeling.key,
            modifier = Modifier
                .fillMaxWidth()
                .height(artHeight),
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
            .clip(shape)
            .background(if (on) palette.accentGold.copy(alpha = 0.16f) else Color.Transparent)
            .border(1.dp, palette.accentGold.copy(alpha = if (on) 0.85f else 0.4f), shape)
            .clickable(role = Role.Switch, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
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

/** An apothecary drawer: art of its first feeling, title and plain description; opens to its feelings. */
@Composable
private fun PharmDrawer(
    palette: ThemePalette,
    calmMotion: Boolean,
    group: PharmacyGroup,
    byKey: Map<String, PharmacyFeeling>,
    counts: Map<String, Int>,
    open: Boolean,
    onToggle: () -> Unit,
    onFeeling: (PharmacyFeeling) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(20.dp)
    val feelingsHere = group.keys.mapNotNull { byKey[it] }
    Column(
        modifier
            .clip(shape)
            .background(Brush.verticalGradient(listOf(palette.cardSurface, palette.elevatedSurface)))
            .border(1.dp, palette.accentGold.copy(alpha = if (open) 0.7f else 0.38f), shape)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onToggle)
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PharmacyArtThumb(key = group.keys.firstOrNull() ?: "hero", modifier = Modifier.size(64.dp), corner = 14.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = group.title,
                    color = palette.primaryText,
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 19.sp,
                    lineHeight = 23.sp
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = group.description,
                    color = palette.secondaryText,
                    fontFamily = FontFamily.Serif,
                    fontStyle = FontStyle.Italic,
                    fontSize = 13.5.sp,
                    lineHeight = 18.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = feelingsHere.size.toString() + if (feelingsHere.size == 1) " feeling" else " feelings",
                    color = palette.accentGold,
                    fontFamily = FontFamily.Serif,
                    fontSize = 11.sp,
                    letterSpacing = 0.8.sp
                )
            }
            Icon(
                if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = if (open) "Close drawer" else "Open drawer",
                tint = palette.accentGold
            )
        }
        AnimatedVisibility(
            visible = open,
            enter = if (calmMotion) EnterTransition.None else expandVertically(tween(durationMillis = 260)) + fadeIn(tween(durationMillis = 260)),
            exit = if (calmMotion) ExitTransition.None else shrinkVertically(tween(durationMillis = 200)) + fadeOut(tween(durationMillis = 160))
        ) {
            Column(Modifier.fillMaxWidth()) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(palette.accentGold.copy(alpha = 0.25f))
                )
                for ((i, f) in feelingsHere.withIndex()) {
                    if (i > 0) {
                        Box(
                            Modifier
                                .padding(start = 74.dp, end = 16.dp)
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(palette.accentGold.copy(alpha = 0.14f))
                        )
                    }
                    PharmFeelingRow(palette, f, counts[f.key] ?: 0) { onFeeling(f) }
                }
                Spacer(Modifier.height(6.dp))
            }
        }
    }
}

@Composable
private fun PharmFeelingRow(palette: ThemePalette, feeling: PharmacyFeeling, readCount: Int, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = 16.dp, end = 10.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PharmacyArtThumb(key = feeling.key, modifier = Modifier.size(44.dp), corner = 22.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = feeling.label,
                color = palette.primaryText,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 17.sp,
                lineHeight = 21.sp
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = PharmacyGuide.hintFor(feeling.key),
                color = palette.secondaryText,
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = if (readCount <= 0) "New" else "$readCount read",
            color = palette.accentGold,
            fontFamily = FontFamily.Serif,
            fontStyle = FontStyle.Italic,
            fontSize = 12.sp,
            maxLines = 1
        )
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = palette.accentGold.copy(alpha = 0.8f))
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
                .size(40.dp)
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

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(palette.pageSurface, palette.pageSecondary)))
        ) {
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

@Composable
private fun PharmFilterPill(palette: ThemePalette, label: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(
        Modifier
            .clip(shape)
            .background(if (selected) palette.accentGold.copy(alpha = 0.18f) else Color.Transparent)
            .border(1.dp, palette.accentGold.copy(alpha = if (selected) 0.85f else 0.4f), shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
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
    Dialog(onDismissRequest = onCancel, properties = DialogProperties(usePlatformDefaultWidth = false)) {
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
                        .clip(RoundedCornerShape(22.dp))
                        .border(1.dp, PharmCream.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
                        .clickable(role = Role.Button, onClick = onCancel)
                        .padding(horizontal = 18.dp, vertical = 10.dp)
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
