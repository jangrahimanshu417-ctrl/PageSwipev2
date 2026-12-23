package com.pageswipe.app

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Resources
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateRectAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

// ---------------------------------------------------------------------------------------------------------------
// v3.6 "Pip's tour". After the Leafwhirl opening, Pip the firefly elf asks (once) whether the reader would like to
// be shown around or would rather explore alone. The tour is five stops with a spotlight: a welcome, the book card,
// the tab bar (or the side rail), the Settings button and a goodbye. "Take the tour with Pip" in the Settings menu
// replays it. Afterwards (if the reader took the tour) Pip pops by once, the first time each corner of the app opens
// (PipHintLayer). Pip is painted (res/drawable-nodpi/lw_pip_*.webp): poses change with hard swaps (never two Pips
// crossfading) and he is mirrored with graphicsLayer. Calm motion: no flight, bob, orbit or breathing; he fades in
// place. Placement maths: PipLayout.kt.
// v3.6.6: before his question Pip asks for a reading room (PipRoomPicker, rules in RoomChoice.kt), with a live preview
// of each room behind him and no skipping; readers whose plain theme has closed are asked once too.
// ---------------------------------------------------------------------------------------------------------------

private const val PIP_PREFS = "leafwhirl_tour"
private const val KEY_ASKED = "asked_v1"
private const val KEY_DONE = "tour_done"
private const val KEY_HINTS_ON = "hints_on"
private const val KEY_HINTS_SEEN = "hints_seen"
// v3.6.6 Pip's room step (RoomChoice.kt): absent = not decided yet, false = a pick is pending, true = a room was chosen.
private const val KEY_ROOM_CHOSEN = "room_chosen_v1"
// The plain theme the reader was on (an AppVisualTheme name), for "Midnight Lounge has closed its doors".
private const val KEY_ROOM_FROM = "room_from_v1"

private const val PIP_TAU = 6.2831855f

/** The tour's stops (see [PipSteps]). */
internal const val PIP_STEP_COUNT = 5

private const val POSE_FLY = 0
private const val POSE_POINT = 1
private const val POSE_SIT = 2
private const val SPRITE_FIREFLY = 3

/** Width / height of each painted pose (fly 471 x 554, point 393 x 584, sit 491 x 613). */
private val PoseAspect = floatArrayOf(471f / 554f, 393f / 584f, 491f / 613f)
private const val MAX_POSE_ASPECT = 471f / 554f

/** The lantern's glow in each pose (fractions of the sprite). */
private val LanternX = floatArrayOf(0.87f, 0.40f, 0.80f)
private val LanternY = floatArrayOf(0.36f, 0.74f, 0.61f)

/** The pointing fingertip's height in the point pose (it is at the sprite's right edge). */
private const val FINGER_Y = 0.27f

private val PipAmber = Color(0xFFFFC660)
private val PipAmberDeep = Color(0xFFFF9F2E)

/** Where the tour points (ids for [pipTarget]). */
internal object PipTargets {
    const val CARD = "card"
    const val BAR = "bar"
    const val SETTINGS = "settings"
}

/** The one-time hints: ids, Pip's line for each and his pose. */
internal object PipHints {
    const val PHARMACY = "pharmacy"
    const val MEADOW = "meadow"
    const val READER = "reader"
    const val ROOMS = "rooms"
    const val MATCHMAKER = "matchmaker"
    const val READING_DNA = "reading_dna"
    const val MORNING = "morning"

    /** The hint of a main tab, if it has one. */
    fun forTab(tab: Int): String? = when (tab) {
        AppTabs.PHARMACY -> PHARMACY
        AppTabs.MATCHMAKER -> MATCHMAKER
        AppTabs.READING_DNA -> READING_DNA
        else -> null
    }

    fun line(id: String): String = when (id) {
        PHARMACY -> "This is the Book Pharmacy. Tap a feeling on the shelves and it hands you a short story " +
            "chosen for it; every tap brings something new."
        MEADOW -> "A new flower grows here each time you answer \u201CYes, thanks\u201D after a Pharmacy story. " +
            "Hold the watering can and carry it over the flowers to water them, or tap a flower to see its keepsake."
        READER -> "Press and hold any word to see what it means."
        ROOMS -> "Swipe along the corridor and tap a door to read in that room. In Settings, " +
            "\u201CFollow time of day\u201D lets the room turn from day to night with you."
        MATCHMAKER -> "Choose a pace and a genre, and Matchmaker brings you one book that fits. " +
            "Swipe it just like on For You, or ask for another pick."
        READING_DNA -> "Your Reading DNA grows from the books you keep, pass and rate. Further down, " +
            "the baseline sliders let you nudge your For You picks."
        MORNING -> "This is your Morning Edition, new each day: a serial chapter, a short story and the " +
            "Book Pharmacy. Tap one to start reading."
        else -> ""
    }

    fun pose(id: String): Int = when (id) {
        READER, READING_DNA, MORNING -> POSE_SIT
        else -> POSE_POINT
    }
}

private class PipStep(val target: String?, val title: String?, val body: String)

private val PipSteps = listOf(
    PipStep(null, "Hi! I'm Pip.", "Let me light the way \u2014 it only takes a minute."),
    PipStep(
        PipTargets.CARD,
        null,
        "This is a book picked for you. Swipe right to keep it on your Bookshelf, swipe left to pass. " +
            "A quick flick works too."
    ),
    PipStep(
        PipTargets.BAR,
        null,
        "These are your corners of Leafwhirl: For You, the Book Pharmacy, Matchmaker, Reading DNA and your " +
            "Bookshelf, where kept books land."
    ),
    PipStep(
        PipTargets.SETTINGS,
        null,
        "Rooms, the Morning Edition, backups and more live here. If you ever want this tour again, I'm in here too."
    ),
    PipStep(null, "That's the basics!", "I'll pop by the first time you open something new. Happy reading.")
)

/**
 * The tour's state, shared from the app root through [LocalPipTour]. The welcome question, the tour's progress and
 * the hints seen are kept in SharedPreferences ("leafwhirl_tour"); whether a tour is running and its step survive a
 * recreated screen (rememberSaveable in [rememberPipTourState]).
 */
@Stable
internal class PipTourState(
    private val prefs: SharedPreferences?,
    private val activeState: MutableState<Boolean>,
    private val stepState: MutableIntState
) {
    /** The welcome question was answered (either way, or Back = "I'll explore myself"). Unreadable prefs: never ask. */
    var asked by mutableStateOf(prefs?.getBoolean(KEY_ASKED, false) ?: true)
        private set
    var tourDone by mutableStateOf(prefs?.getBoolean(KEY_DONE, false) ?: false)
        private set
    var hintsOn by mutableStateOf(prefs?.getBoolean(KEY_HINTS_ON, false) ?: false)
        private set
    private var seen by mutableStateOf(readSeen(prefs))

    /** The hint on screen now (one at a time). */
    var activeHint by mutableStateOf<String?>(null)
        private set

    /** Where each target was last laid out (root coordinates); see [pipTarget]. */
    val targets = mutableStateMapOf<String, Rect>()
    private val owners = HashMap<String, Any>()

    /** The app's current colours and calm-motion setting, for hints shown in other windows. */
    var palette by mutableStateOf<ThemePalette?>(null)
    var calmMotion by mutableStateOf(false)

    /** Pip's question or tour is on screen: the app beneath leaves the accessibility tree ([pipHiddenFromAccessibility]). */
    var coversApp by mutableStateOf(false)
        internal set

    val tourActive: Boolean get() = activeState.value
    val step: Int get() = stepState.intValue

    /**
     * v3.6.6: Pip must ask for a room (no skipping) before anything else of his; see [settleRoomChoice]. Unreadable
     * prefs: never ask.
     */
    var roomPickNeeded by mutableStateOf(false)
        private set

    /** The plain theme the reader was on when the room step was needed; null on a fresh install. */
    var roomFrom by mutableStateOf<AppVisualTheme?>(null)
        private set

    /** Counts restores that asked for a room again in this session, so the picker starts afresh on Vintage Study. */
    var roomAsks by mutableIntStateOf(0)
        private set

    /** Nothing of Pip's is pending or showing: the app's other first-run popups may appear. */
    val isQuiet: Boolean get() = asked && !roomPickNeeded && !activeState.value

    /**
     * Decides once per install whether the room step is needed ([savedTheme]: the theme exactly as saved, null when
     * nothing was saved yet) and remembers the decision, so a pick left half-way is asked again after a restart
     * even though the previewed room has been saved meanwhile.
     */
    fun settleRoomChoice(savedTheme: AppVisualTheme?) {
        val p = prefs ?: return
        val flag: Boolean? = runCatching {
            if (p.contains(KEY_ROOM_CHOSEN)) p.getBoolean(KEY_ROOM_CHOSEN, true) else null
        }.getOrDefault(true)
        val need = RoomChoice.needsPick(savedTheme, flag, asked)
        val storedFrom = runCatching { p.getString(KEY_ROOM_FROM, null) }.getOrNull()
            ?.let { name -> AppVisualTheme.entries.firstOrNull { it.name == name } }
        val from = if (need) storedFrom ?: savedTheme?.takeIf { RoomChoice.isPlain(it) } else null
        roomPickNeeded = need
        roomFrom = from
        if (flag == null) {
            save { e ->
                e.putBoolean(KEY_ROOM_CHOSEN, !need)
                if (from != null) e.putString(KEY_ROOM_FROM, from.name)
            }
        }
    }

    /** "Make this my room": the step is done for good on this install. */
    fun chooseRoom() {
        roomPickNeeded = false
        roomFrom = null
        save { e ->
            e.putBoolean(KEY_ROOM_CHOSEN, true)
            e.remove(KEY_ROOM_FROM)
        }
    }

    /**
     * A full restore set the room to [restoredTheme] (as saved in the backup, before mapping): a plain one asks for
     * a room once more; a painted one counts as chosen (a fresh install then goes straight to the tour question).
     */
    fun roomAfterRestore(restoredTheme: AppVisualTheme) {
        if (prefs == null) return
        if (RoomChoice.isPlain(restoredTheme)) {
            roomPickNeeded = true
            roomFrom = restoredTheme
            roomAsks += 1
            save { e ->
                e.putBoolean(KEY_ROOM_CHOSEN, false)
                e.putString(KEY_ROOM_FROM, restoredTheme.name)
            }
        } else if (roomPickNeeded) {
            chooseRoom()
        }
    }

    fun answerQuestion(takeTour: Boolean) {
        asked = true
        hintsOn = takeTour
        save { e ->
            e.putBoolean(KEY_ASKED, true)
            e.putBoolean(KEY_HINTS_ON, takeTour)
        }
        if (takeTour) begin()
    }

    /** From the Settings menu: hints back on, and the tour from its first stop. */
    fun startTour() {
        asked = true
        hintsOn = true
        activeHint = null
        save { e ->
            e.putBoolean(KEY_ASKED, true)
            e.putBoolean(KEY_HINTS_ON, true)
        }
        begin()
    }

    private fun begin() {
        stepState.intValue = 0
        activeState.value = true
    }

    fun next() {
        if (stepState.intValue >= PIP_STEP_COUNT - 1) finishTour() else stepState.intValue += 1
    }

    /** One stop back; Back on the first stop closes the tour. */
    fun back() {
        if (stepState.intValue <= 0) finishTour() else stepState.intValue -= 1
    }

    fun finishTour() {
        activeState.value = false
        stepState.intValue = 0
        tourDone = true
        save { e -> e.putBoolean(KEY_DONE, true) }
    }

    fun canHint(id: String): Boolean {
        val showing = activeHint
        return hintsOn && asked && !roomPickNeeded && !activeState.value && id !in seen && (showing == null || showing == id)
    }

    /** Claims the screen for hint [id] and records it as seen (each hint shows once); false when it may not show. */
    fun showHint(id: String): Boolean {
        if (!canHint(id)) return false
        activeHint = id
        seen = seen + id
        val ids = HashSet(seen)
        save { e -> e.putStringSet(KEY_HINTS_SEEN, ids) }
        return true
    }

    /** "Got it" ([stopAll] false) or "No more hints" ([stopAll] true). */
    fun dismissHint(id: String, stopAll: Boolean) {
        if (activeHint == id) activeHint = null
        if (stopAll) {
            hintsOn = false
            save { e -> e.putBoolean(KEY_HINTS_ON, false) }
        }
    }

    /** The hint's screen closed under it. */
    fun releaseHint(id: String) {
        if (activeHint == id) activeHint = null
    }

    fun registerTarget(id: String, owner: Any, bounds: Rect) {
        owners[id] = owner
        if (targets[id] != bounds) targets[id] = bounds
    }

    fun clearTarget(id: String, owner: Any) {
        if (owners[id] === owner) {
            owners.remove(id)
            targets.remove(id)
        }
    }

    private fun save(block: (SharedPreferences.Editor) -> Unit) {
        val p = prefs ?: return
        runCatching {
            val e = p.edit()
            block(e)
            e.apply()
        }
    }

    private companion object {
        fun readSeen(prefs: SharedPreferences?): Set<String> = runCatching {
            prefs?.getStringSet(KEY_HINTS_SEEN, null)?.toSet() ?: emptySet()
        }.getOrDefault(emptySet())
    }
}

internal val LocalPipTour = staticCompositionLocalOf<PipTourState?> { null }

/** [savedTheme]: the app's theme exactly as saved (before mapping), null when nothing was saved yet (fresh install). */
@Composable
internal fun rememberPipTourState(savedTheme: AppVisualTheme?): PipTourState {
    val context = LocalContext.current
    val active = rememberSaveable { mutableStateOf(false) }
    val step = rememberSaveable { mutableIntStateOf(0) }
    return remember(active, step) {
        val prefs = runCatching {
            context.applicationContext.getSharedPreferences(PIP_PREFS, Context.MODE_PRIVATE)
        }.getOrNull()
        PipTourState(prefs, active, step).also { it.settleRoomChoice(savedTheme) }
    }
}

/**
 * Reports this element's bounds (root coordinates) to the tour as target [id]. Layout is unchanged; leaving the
 * screen removes the report (only this element's own, so a newer element with the same id is kept).
 */
internal fun Modifier.pipTarget(id: String): Modifier = composed {
    val tour = LocalPipTour.current
    if (tour == null) {
        Modifier
    } else {
        val owner = remember { Any() }
        DisposableEffect(tour, id) {
            onDispose { tour.clearTarget(id, owner) }
        }
        Modifier.onGloballyPositioned { coords -> tour.registerTarget(id, owner, coords.boundsInRoot()) }
    }
}

/** While Pip's question or tour covers the window, the app beneath is hidden from TalkBack (only Pip can be reached). */
internal fun Modifier.pipHiddenFromAccessibility(tour: PipTourState): Modifier =
    if (tour.coversApp) this.clearAndSetSemantics { } else this

// ---- Painted sprites ---------------------------------------------------------------------------------------------

/** Pip's decoded sprites (fly, point, sit, firefly); null [sprites] when decoding failed (Pip is then not drawn). */
internal class PipArt(val sprites: Array<ImageBitmap>?)

private object PipSpriteCache {
    @Volatile
    var art: PipArt? = null

    fun load(res: Resources): PipArt {
        val ready = art
        if (ready != null) return ready
        val made = PipArt(
            decodeRoomSprites(
                res,
                intArrayOf(R.drawable.lw_pip_fly, R.drawable.lw_pip_point, R.drawable.lw_pip_sit, R.drawable.lw_pip_firefly)
            )
        )
        // A failed decode (memory pressure) is tried again next time.
        if (made.sprites != null) art = made
        return made
    }
}

/** Pip's sprites, decoded once per process off the main thread; null until they are ready. */
@Composable
internal fun rememberPipArt(): PipArt? {
    val context = LocalContext.current
    val art = remember { mutableStateOf(PipSpriteCache.art) }
    LaunchedEffect(Unit) {
        if (art.value != null) return@LaunchedEffect
        val res = context.resources
        art.value = withContext(Dispatchers.Default) { PipSpriteCache.load(res) }
    }
    return art.value
}

/** Seconds since this composable appeared, ticking every frame; read it only in draw / layer lambdas. */
@Composable
private fun rememberPipClock(): State<Float> {
    val clock = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val start = withFrameNanos { now -> now }
        while (true) {
            withFrameNanos { now -> clock.floatValue = (now - start) / 1_000_000_000f }
        }
    }
    return clock
}

/** A sprite scaled into ([left], [top], [w] x [h]); sub-pixel exact, so a moving sprite never shimmers. */
private fun DrawScope.drawPipSprite(img: ImageBitmap, left: Float, top: Float, w: Float, h: Float, alpha: Float) {
    if (w < 0.5f || h < 0.5f || img.width <= 0 || img.height <= 0 || alpha <= 0.003f) return
    withTransform({
        translate(left = left, top = top)
        scale(scaleX = w / img.width, scaleY = h / img.height, pivot = Offset.Zero)
    }) {
        drawImage(img, alpha = alpha.coerceIn(0f, 1f))
    }
}

private fun DrawScope.drawFireflyGlow(x: Float, y: Float, radius: Float, alpha: Float) {
    if (radius <= 0.5f || alpha <= 0.003f) return
    val c = Offset(x, y)
    drawCircle(
        brush = Brush.radialGradient(
            0f to PipAmber.copy(alpha = (0.42f * alpha).coerceIn(0f, 1f)),
            1f to Color.Transparent,
            center = c,
            radius = radius
        ),
        radius = radius,
        center = c
    )
}

/**
 * Pip in pose [pose] (read at draw time, so a pose change is a hard swap), [height] tall, his lantern glowing and
 * fireflies circling it. The box is [boxAspect] x [height]; the sprite stands at its left edge. [mirror] flips him
 * about the sprite's own centre.
 */
@Composable
private fun PipFigure(
    art: PipArt,
    height: Dp,
    calmMotion: Boolean,
    clock: State<Float>,
    pose: () -> Int,
    mirror: () -> Boolean,
    modifier: Modifier = Modifier,
    boxAspect: Float = MAX_POSE_ASPECT,
    fireflies: Int = 3
) {
    val sprites = art.sprites ?: return
    val bobPx = with(LocalDensity.current) { 4.dp.toPx() }
    Canvas(
        modifier = modifier
            .size(height * boxAspect, height)
            .graphicsLayer {
                val p = pose().coerceIn(POSE_FLY, POSE_SIT)
                val spriteShare = (PoseAspect[p] / boxAspect).coerceIn(0.1f, 1f)
                transformOrigin = TransformOrigin(spriteShare / 2f, 0.5f)
                scaleX = if (mirror()) -1f else 1f
                translationY = if (calmMotion) 0f else sin(clock.value * PIP_TAU / 2.4f) * bobPx
            }
    ) {
        val h = size.height
        if (h < 1f) return@Canvas
        val p = pose().coerceIn(POSE_FLY, POSE_SIT)
        val w = h * PoseAspect[p]
        val t = if (calmMotion) 0f else clock.value
        val lantern = Offset(LanternX[p] * w, LanternY[p] * h)
        val pulse = if (calmMotion) 0.5f else 0.5f + 0.5f * sin(t * PIP_TAU / 2.2f)
        val haloR = h * 0.34f
        drawCircle(
            brush = Brush.radialGradient(
                0f to PipAmber.copy(alpha = 0.30f + 0.14f * pulse),
                0.45f to PipAmberDeep.copy(alpha = 0.10f + 0.06f * pulse),
                1f to Color.Transparent,
                center = lantern,
                radius = haloR
            ),
            radius = haloR,
            center = lantern
        )
        drawPipSprite(sprites[p], 0f, 0f, w, h, 1f)
        val bloomR = h * 0.075f
        drawCircle(
            brush = Brush.radialGradient(
                0f to Color.White.copy(alpha = 0.18f + 0.14f * pulse),
                0.5f to PipAmber.copy(alpha = 0.14f + 0.10f * pulse),
                1f to Color.Transparent,
                center = lantern,
                radius = bloomR
            ),
            radius = bloomR,
            center = lantern
        )
        val bug = sprites[SPRITE_FIREFLY]
        val fh = h * 0.085f
        val fw = fh * 65f / 54f
        for (i in 0 until fireflies) {
            val angle = t * (0.55f + 0.18f * i) + i * 2.1f
            val rx = h * (0.30f + 0.07f * i)
            val ry = rx * 0.55f
            val fx = lantern.x + cos(angle) * rx
            val fy = lantern.y - h * 0.06f + sin(angle) * ry
            val flicker = if (calmMotion) 0.85f else (0.55f + 0.45f * sin(t * (2.6f + 0.7f * i) + i * 1.7f)).coerceIn(0.15f, 1f)
            drawFireflyGlow(fx, fy, fh * 1.5f, flicker)
            drawPipSprite(bug, fx - fw / 2f, fy - fh / 2f, fw, fh, flicker)
        }
    }
}

/**
 * v3.6.4: Pip for his monthly letter and the notes he brings back (PipLetter.kt): [pose] 0 fly, 1 point, 2 sit, read
 * at draw time (a hard swap), [height] tall, in a box wide enough for every pose. Calm motion: no bob, no orbit.
 */
@Composable
internal fun PipPerched(art: PipArt, height: Dp, calmMotion: Boolean, pose: () -> Int, modifier: Modifier = Modifier) {
    // Calm motion reads no clock, so none ticks (no frame every vsync while a letter is read).
    val clock: State<Float> = if (calmMotion) remember { mutableFloatStateOf(0f) } else rememberPipClock()
    PipFigure(
        art = art,
        height = height,
        calmMotion = calmMotion,
        clock = clock,
        pose = pose,
        mirror = { false },
        modifier = modifier,
        boxAspect = MAX_POSE_ASPECT
    )
}

/** Takes every touch on this element (the app beneath gets none) without consuming it, so buttons inside still work. */
private fun Modifier.pipCatchTouches(): Modifier = this.pointerInput(Unit) {
    val lastPass = PointerEventPass.Final
    awaitPointerEventScope { // kt_check:ignore (PointerInputScope member)
        while (true) {
            awaitPointerEvent(lastPass) // kt_check:ignore (AwaitPointerEventScope member)
        }
    }
}

/**
 * Swallows (consumes) every touch that reaches it. Used on a full-size layer BELOW Pip's buttons: a tap or drag that
 * misses them lands here and goes no further, while the buttons (tested first, above it) keep working.
 */
private fun Modifier.pipSwallowTouches(): Modifier = this.pointerInput(Unit) {
    awaitPointerEventScope { // kt_check:ignore (PointerInputScope member)
        while (true) {
            val event = awaitPointerEvent() // kt_check:ignore (AwaitPointerEventScope member)
            event.changes.forEach { change -> change.consume() }
        }
    }
}

/** The bubble's paper: the app's raised surface with a breath of gold, always opaque. */
private fun pipPaper(palette: ThemePalette): Color =
    lerp(palette.elevatedSurface, palette.accentGold, if (palette.isDarkTheme) 0.07f else 0.05f).copy(alpha = 1f)

/**
 * The speech bubble's tail, drawn behind the bubble at its left or right edge, [tailY] px from its top (negative:
 * from its bottom).
 */
private fun DrawScope.drawPipTail(onLeft: Boolean, tailY: Float, fill: Color, edge: Color) {
    val len = 12.dp.toPx()
    val half = 9.dp.toPx()
    val wanted = if (tailY < 0f) size.height + tailY else tailY
    val y = wanted.coerceIn(half, (size.height - half).coerceAtLeast(half))
    val baseX = if (onLeft) 2f else size.width - 2f
    val tipX = if (onLeft) -len else size.width + len
    val path = Path().apply {
        moveTo(baseX, y - half)
        lineTo(tipX, y)
        lineTo(baseX, y + half)
        close()
    }
    drawPath(path, fill)
    drawPath(path, edge, style = Stroke(width = 1.dp.toPx()))
}

// ---- The host at the app root ------------------------------------------------------------------------------------

/**
 * Pip's welcome question and the tour, drawn over the whole window (above the bars and the rail). [blocked]: another
 * window or the opening is on screen, so the question waits. [onShowForYou] switches to the For You tab when the
 * tour starts.
 *
 * v3.6.6: before the question (or on its own, for a reader whose plain theme closed or who restored one), Pip asks
 * for a room ([PipRoomPicker]): [currentTheme] is the app's room now, [onPreviewRoom] switches the app's room live.
 */
@Composable
internal fun PipTourHost(
    state: PipTourState,
    palette: ThemePalette,
    calmMotion: Boolean,
    blocked: Boolean,
    currentTheme: AppVisualTheme,
    onPreviewRoom: (AppVisualTheme) -> Unit,
    onShowForYou: () -> Unit
) {
    val art = rememberPipArt()
    val active = state.tourActive
    val roomNow = state.roomPickNeeded && !active && !blocked
    val askNow = !state.asked && !state.roomPickNeeded && !active && !blocked
    val previewRoom by rememberUpdatedState(onPreviewRoom)
    val themeNow by rememberUpdatedState(currentTheme)
    var roomShown by remember { mutableStateOf(false) }
    // The picker starts on Vintage Study once per room step (kept through a recreated screen, so a previewed room
    // is not reset by a rotation); a restore that asks again starts it afresh.
    var roomSeededFor by rememberSaveable { mutableIntStateOf(-1) }
    LaunchedEffect(state.roomPickNeeded) {
        if (!state.roomPickNeeded) roomSeededFor = -1
    }
    LaunchedEffect(roomNow) {
        if (roomNow) {
            if (roomSeededFor > state.roomAsks) {
                // A recreated screen (its restore count starts again at 0): keep the room on show.
                roomSeededFor = state.roomAsks
            } else if (roomSeededFor != state.roomAsks) {
                roomSeededFor = state.roomAsks
                previewRoom(RoomChoice.START_ROOM)
            }
            delay(450L)
            roomShown = true
        } else {
            roomShown = false
        }
    }
    var askShown by remember { mutableStateOf(false) }
    LaunchedEffect(askNow) {
        if (askNow) {
            // A breath after the opening (or whatever covered the screen) has gone.
            delay(450L)
            askShown = true
        } else {
            askShown = false
        }
    }
    val covering = art != null && (active || (askShown && askNow) || (roomShown && roomNow))
    SideEffect {
        state.palette = palette
        state.calmMotion = calmMotion
        state.coversApp = covering
    }
    DisposableEffect(state) {
        onDispose { state.coversApp = false }
    }
    val showForYou by rememberUpdatedState(onShowForYou)
    LaunchedEffect(active) {
        if (active) showForYou()
    }
    if (art == null) return
    if (roomShown && roomNow) {
        PipRoomPicker(
            art = art,
            palette = palette,
            calmMotion = calmMotion,
            from = state.roomFrom,
            current = currentTheme,
            onPreview = { theme -> previewRoom(theme) },
            onChoose = {
                // Never leave the app on a theme the pickers no longer offer.
                if (themeNow.isRetired) previewRoom(RoomChoice.START_ROOM)
                state.chooseRoom()
            }
        )
    }
    if (askShown && askNow) {
        PipWelcomeQuestion(
            art = art,
            palette = palette,
            calmMotion = calmMotion,
            onTour = { state.answerQuestion(takeTour = true) },
            onSelf = { state.answerQuestion(takeTour = false) }
        )
    }
    if (active) {
        PipTourOverlay(state = state, art = art, palette = palette, calmMotion = calmMotion)
    }
}

@Composable
private fun PipWelcomeQuestion(
    art: PipArt,
    palette: ThemePalette,
    calmMotion: Boolean,
    onTour: () -> Unit,
    onSelf: () -> Unit
) {
    BackHandler { onSelf() }
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        appear.animateTo(1f, tween(durationMillis = if (calmMotion) 280 else 560, easing = FastOutSlowInEasing))
    }
    val clock = rememberPipClock()
    val screen = LocalScreenShape.current
    val sideways = screen.isShortLandscape
    val pipH = if (sideways || screen.isWide) 150.dp else 132.dp
    val rise = with(LocalDensity.current) { 18.dp.toPx() }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .pipCatchTouches()
            .drawBehind { drawRect(Color.Black.copy(alpha = 0.52f * appear.value)) }
            .semantics { paneTitle = "Pip asks" }
    ) {
        // Under the card: every stray touch stops here, so nothing beneath is swiped or opened.
        Box(Modifier.fillMaxSize().pipSwallowTouches())
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            val shown = Modifier.graphicsLayer {
                // Alpha per drawing (no offscreen layer), so the fireflies beyond Pip's box are not cut off while fading.
                compositingStrategy = CompositingStrategy.ModulateAlpha
                alpha = appear.value
                translationY = if (calmMotion) 0f else (1f - appear.value) * rise
            }
            if (sideways) {
                Row(modifier = shown, verticalAlignment = Alignment.CenterVertically) {
                    PipFigure(
                        art = art,
                        height = pipH,
                        calmMotion = calmMotion,
                        clock = clock,
                        pose = { POSE_SIT },
                        mirror = { false },
                        boxAspect = PoseAspect[POSE_SIT]
                    )
                    Spacer(Modifier.width(10.dp))
                    PipQuestionCard(palette = palette, onTour = onTour, onSelf = onSelf, modifier = Modifier.widthIn(max = 420.dp))
                }
            } else {
                Column(modifier = shown, horizontalAlignment = Alignment.CenterHorizontally) {
                    // Pip sits on the card's top edge (drawn above it).
                    PipFigure(
                        art = art,
                        height = pipH,
                        calmMotion = calmMotion,
                        clock = clock,
                        pose = { POSE_SIT },
                        mirror = { false },
                        modifier = Modifier
                            .zIndex(1f)
                            .offset(y = 16.dp),
                        boxAspect = PoseAspect[POSE_SIT]
                    )
                    PipQuestionCard(palette = palette, onTour = onTour, onSelf = onSelf, modifier = Modifier.widthIn(max = 400.dp))
                }
            }
        }
    }
}

@Composable
private fun PipQuestionCard(palette: ThemePalette, onTour: () -> Unit, onSelf: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(24.dp)
    val paper = pipPaper(palette)
    val plain = LocalTextStyle.current.copy(shadow = null)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .shadow(20.dp, shape)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(paper, palette.elevatedSurface.copy(alpha = 1f))))
            .border(1.dp, palette.hairline(0.5f), shape)
            .verticalScroll(rememberScrollState())
            .padding(start = 22.dp, end = 22.dp, top = 24.dp, bottom = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            "Hello, I'm Pip",
            fontFamily = FontFamily.Serif,
            fontSize = 24.sp,
            lineHeight = 29.sp,
            color = palette.primaryText,
            textAlign = TextAlign.Center,
            style = plain,
            modifier = Modifier.semantics { heading() }
        )
        Text(
            "I look after the fireflies in Leafwhirl. Would you like me to show you around, " +
                "or would you rather explore on your own?",
            fontFamily = FontFamily.Serif,
            fontSize = 16.sp,
            lineHeight = 23.sp,
            color = palette.primaryText,
            textAlign = TextAlign.Center,
            style = plain
        )
        Spacer(Modifier.height(2.dp))
        GoldButton(
            text = "Show me around",
            onClick = onTour,
            palette = palette,
            modifier = Modifier.fillMaxWidth(),
            height = 50.dp,
            fontSize = 15
        )
        OutlineButton(
            text = "I'll explore myself",
            onClick = onSelf,
            palette = palette,
            modifier = Modifier.fillMaxWidth(),
            height = 48.dp,
            fontSize = 14
        )
        Text(
            "You can find me anytime in Settings \u2192 Take the tour with Pip.",
            fontSize = 11.sp,
            lineHeight = 15.sp,
            color = palette.secondaryText,
            textAlign = TextAlign.Center,
            style = plain
        )
    }
}

/**
 * v3.6.6 Pip's room step: Pip perched on a compact card (at the bottom; at the side on wide or sideways screens) with
 * every room offered by the pickers. Tapping a room switches the app behind him at once ([onPreview]), so the reader
 * sees the real room; "Make this my room" ([onChoose]) is the only way on (Back only brings a gentle word).
 */
@Composable
private fun PipRoomPicker(
    art: PipArt,
    palette: ThemePalette,
    calmMotion: Boolean,
    from: AppVisualTheme?,
    current: AppVisualTheme,
    onPreview: (AppVisualTheme) -> Unit,
    onChoose: () -> Unit
) {
    var nudged by remember { mutableStateOf(false) }
    BackHandler { nudged = true }
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        appear.animateTo(1f, tween(durationMillis = if (calmMotion) 280 else 560, easing = FastOutSlowInEasing))
    }
    val rooms = selectableVisualThemesFor(rememberSecretRoomFound())
    val screen = LocalScreenShape.current
    val side = screen.isWide || screen.isShortLandscape
    val pipH = when {
        screen.isShortLandscape -> 84.dp
        screen.isWide -> 120.dp
        else -> 92.dp
    }
    val rise = with(LocalDensity.current) { 18.dp.toPx() }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .pipCatchTouches()
            .drawBehind {
                // A light veil on the card's side only: the room stays in view.
                val veil = Color.Black.copy(alpha = 0.34f * appear.value)
                drawRect(
                    if (side) {
                        Brush.horizontalGradient(0.45f to Color.Transparent, 1f to veil)
                    } else {
                        Brush.verticalGradient(0.4f to Color.Transparent, 1f to veil)
                    }
                )
            }
            .semantics { paneTitle = "Pip asks: choose your room" }
    ) {
        // Under the card: every stray touch stops here, so nothing beneath is swiped or opened.
        Box(Modifier.fillMaxSize().pipSwallowTouches())
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))
                .padding(12.dp),
            contentAlignment = if (side) Alignment.CenterEnd else Alignment.BottomCenter
        ) {
            val shown = Modifier.graphicsLayer {
                compositingStrategy = CompositingStrategy.ModulateAlpha
                alpha = appear.value
                translationY = if (calmMotion) 0f else (1f - appear.value) * rise
            }
            if (side) {
                Row(modifier = shown, verticalAlignment = Alignment.Bottom) {
                    PipPerched(art = art, height = pipH, calmMotion = calmMotion, pose = { POSE_SIT })
                    Spacer(Modifier.width(8.dp))
                    PipRoomCard(
                        palette = palette,
                        from = from,
                        rooms = rooms,
                        current = current,
                        nudged = nudged,
                        onPreview = onPreview,
                        onChoose = onChoose,
                        modifier = Modifier
                            .widthIn(max = 380.dp)
                            .heightIn(max = 640.dp)
                    )
                }
            } else {
                val cardMaxH = maxHeight * 0.5f
                Column(modifier = shown.widthIn(max = 460.dp)) {
                    // Pip sits on the card's top edge (drawn above it).
                    PipPerched(
                        art = art,
                        height = pipH,
                        calmMotion = calmMotion,
                        pose = { POSE_SIT },
                        modifier = Modifier
                            .zIndex(1f)
                            .padding(start = 14.dp)
                            .offset(y = 14.dp)
                    )
                    PipRoomCard(
                        palette = palette,
                        from = from,
                        rooms = rooms,
                        current = current,
                        nudged = nudged,
                        onPreview = onPreview,
                        onChoose = onChoose,
                        modifier = Modifier.heightIn(max = cardMaxH)
                    )
                }
            }
        }
    }
}

@Composable
private fun PipRoomCard(
    palette: ThemePalette,
    from: AppVisualTheme?,
    rooms: List<AppVisualTheme>,
    current: AppVisualTheme,
    nudged: Boolean,
    onPreview: (AppVisualTheme) -> Unit,
    onChoose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(24.dp)
    val paper = pipPaper(palette)
    val plain = LocalTextStyle.current.copy(shadow = null)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .shadow(20.dp, shape)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(paper, palette.elevatedSurface.copy(alpha = 1f))))
            .border(1.dp, palette.hairline(0.5f), shape)
            .padding(start = 14.dp, end = 14.dp, top = 18.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            if (from == null) "Your reading room" else "A new reading room",
            fontFamily = FontFamily.Serif,
            fontSize = 21.sp,
            lineHeight = 26.sp,
            color = palette.primaryText,
            style = plain,
            modifier = Modifier
                .padding(horizontal = 6.dp)
                .semantics { heading() }
        )
        Text(
            RoomChoice.openingLine(from),
            fontFamily = FontFamily.Serif,
            fontSize = 15.sp,
            lineHeight = 21.sp,
            color = palette.primaryText,
            style = plain,
            modifier = Modifier.padding(horizontal = 6.dp)
        )
        // The rooms scroll inside the card; the button below always stays in reach.
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            rooms.forEach { theme ->
                PipRoomRow(
                    theme = theme,
                    selected = theme == current,
                    palette = palette,
                    onClick = { onPreview(theme) }
                )
            }
        }
        if (nudged) {
            Text(
                "Pick any room for now \u2014 you can move whenever you like.",
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = palette.primaryText,
                style = plain,
                modifier = Modifier
                    .padding(horizontal = 6.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
        GoldButton(
            text = "Make this my room",
            onClick = onChoose,
            palette = palette,
            modifier = Modifier.fillMaxWidth(),
            height = 50.dp,
            fontSize = 15
        )
        Text(
            "Tap a room to step inside. You can change it any time in Settings.",
            fontSize = 11.sp,
            lineHeight = 15.sp,
            color = palette.secondaryText,
            textAlign = TextAlign.Center,
            style = plain,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun PipRoomRow(theme: AppVisualTheme, selected: Boolean, palette: ThemePalette, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    val plain = LocalTextStyle.current.copy(shadow = null)
    // The room on show is the app's room, so the palette's accent is that room's own.
    val accent = palette.accentGold
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(shape)
            .background(if (selected) accent.copy(alpha = 0.16f) else Color.Transparent)
            .border(if (selected) 1.5.dp else 1.dp, if (selected) accent else palette.hairline(0.25f), shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ThemeDot(theme)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                theme.label,
                fontFamily = FontFamily.Serif,
                fontSize = 15.sp,
                lineHeight = 19.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = palette.primaryText,
                style = plain
            )
            Text(
                theme.description,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                color = palette.secondaryText,
                style = plain
            )
        }
        if (selected) {
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Rounded.Check, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
        }
    }
}

/** Pip's position on his flight from [from] to [to] at progress [p]: a soft arc. */
private fun pipArcPos(from: Offset, to: Offset, p: Float): Offset {
    val lift = PipLayout.arcLift(from.x, from.y, to.x, to.y)
    return Offset(PipLayout.arcX(from.x, to.x, p), PipLayout.arcY(from.y, to.y, p, lift))
}

/** Ping-pong order of the firefly's hops along the five tabs. */
private val HopOrder = intArrayOf(0, 1, 2, 3, 4, 3, 2, 1)

@Composable
private fun PipTourOverlay(state: PipTourState, art: PipArt, palette: ThemePalette, calmMotion: Boolean) {
    val step = state.step.coerceIn(0, PIP_STEP_COUNT - 1)
    val spec = PipSteps[step]
    val last = step == PIP_STEP_COUNT - 1
    BackHandler { state.back() }
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val screen = LocalScreenShape.current
    val clock = rememberPipClock()
    val insets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    var origin by remember { mutableStateOf(Offset.Zero) }
    var bubbleSize by remember { mutableStateOf(IntSize.Zero) }
    val fullPipH = when {
        screen.isShortLandscape -> 96.dp
        screen.isWide -> 120.dp
        else -> 108.dp
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { coords -> origin = coords.positionInRoot() }
            .pipCatchTouches()
            .semantics { paneTitle = "Tour with Pip" }
    ) {
        val winW = constraints.maxWidth.toFloat()
        val winH = constraints.maxHeight.toFloat()
        val edge = with(density) { 12.dp.toPx() }
        val gap = with(density) { 14.dp.toPx() }
        val holePad = with(density) { 8.dp.toPx() }
        val minTarget = with(density) { 40.dp.toPx() }
        val minBubbleW = with(density) { 200.dp.toPx() }
        val safeL = insets.getLeft(density, layoutDirection) + edge
        val safeT = insets.getTop(density) + edge
        val safeR = winW - insets.getRight(density, layoutDirection) - edge
        val safeB = winH - insets.getBottom(density) - edge
        val fullPipHPx = with(density) { fullPipH.toPx() }
        val fullPipWPx = fullPipHPx * MAX_POSE_ASPECT

        // The target in this overlay's coordinates; missing, tiny or mostly off screen: a centred bubble instead.
        val raw: Rect? = spec.target?.let { id -> state.targets[id] }
        val target: Rect? = raw?.translate(-origin.x, -origin.y)?.takeIf { r ->
            PipLayout.targetUsable(r.left, r.top, r.right, r.bottom, winW, winH, minTarget)
        }
        val hole: Rect? = target?.inflate(holePad)

        // Pip shrinks (never below 60%) on a narrow window, so he and a readable bubble still stand side by side, and
        // beside a target filling most of the height (a phone's book card) with no room at its sides: the group then
        // settles low over the card (PipLayout) and should cover as little of it as it can.
        val narrowScale = ((safeR - safeL - gap - minBubbleW) / fullPipWPx).coerceIn(0.6f, 1f)
        val crowded = hole != null && hole.height > 0.5f * (safeB - safeT) &&
            maxOf(safeR - hole.right, hole.left - safeL) < fullPipWPx + 2f * gap + minBubbleW
        val pipHPx = fullPipHPx * (if (crowded) minOf(narrowScale, 0.75f) else narrowScale)
        val pipH = with(density) { pipHPx.toDp() }
        // v3.6.0: a size change between stops (the smaller Pip over a tall card) eases with his flight, never jumps.
        val pipHShown by animateDpAsState(
            targetValue = pipH,
            animationSpec = if (calmMotion) snap<Dp>() else tween<Dp>(durationMillis = 650, easing = FastOutSlowInEasing),
            label = "pipTourHeight"
        )

        val bubbleMaxW = PipLayout.bubbleMaxWidth(
            safeR - safeL,
            pipHPx * MAX_POSE_ASPECT,
            gap,
            with(density) { 320.dp.toPx() },
            minBubbleW
        )
        val bubbleMaxH = (safeB - safeT).coerceAtLeast(1f)
        val measured = bubbleSize.width > 0 && bubbleSize.height > 0
        val bw = if (measured) bubbleSize.width.toFloat() else bubbleMaxW
        val bh = if (measured) bubbleSize.height.toFloat() else with(density) { 190.dp.toPx() }

        fun place(pose: Int): PipLayout.Placement = PipLayout.placeBubble(
            safeL, safeT, safeR, safeB,
            hole != null,
            hole?.left ?: 0f, hole?.top ?: 0f, hole?.right ?: 0f, hole?.bottom ?: 0f,
            bw, bh,
            pipHPx * PoseAspect[pose], pipHPx,
            gap,
            if (pose == POSE_POINT) FINGER_Y else LanternY[pose]
        )

        // Beside a target he points at it; above or below it (the bar, Settings, a phone's tall card) he points nowhere
        // useful, so he lifts his lantern instead.
        var pose = if (hole != null && step in 1..3) POSE_POINT else POSE_FLY
        var placement = place(pose)
        if (pose == POSE_POINT &&
            placement.side != PipLayout.SIDE_RIGHT && placement.side != PipLayout.SIDE_LEFT
        ) {
            pose = POSE_FLY
            placement = place(pose)
        }
        val restPose = pose
        val restMirror = placement.mirror

        // ---- Pip's flight between stops (calm motion: he fades out and in, in place) ----
        val pipGoal = Offset(placement.pipX, placement.pipY)
        val flight = remember { Animatable(1f) }
        val pipAlpha = remember { Animatable(0f) }
        val from = remember { mutableStateOf(Offset.Zero) }
        val to = remember { mutableStateOf<Offset?>(null) }
        val goalKey = IntOffset(pipGoal.x.roundToInt(), pipGoal.y.roundToInt())
        LaunchedEffect(goalKey, measured) {
            if (!measured) return@LaunchedEffect
            val previous = to.value
            if (previous != null && previous == pipGoal && pipAlpha.value >= 1f) return@LaunchedEffect
            if (calmMotion) {
                if (previous != null && pipAlpha.value > 0f) pipAlpha.animateTo(0f, tween(durationMillis = 150))
                from.value = pipGoal
                to.value = pipGoal
                flight.snapTo(1f)
                pipAlpha.animateTo(1f, tween(durationMillis = 260))
            } else {
                val start = if (previous == null) {
                    // First stop: he flies in from the lower left, off screen.
                    Offset(-pipHPx, safeB - pipHPx * 0.5f)
                } else {
                    pipArcPos(from.value, previous, flight.value)
                }
                from.value = start
                to.value = pipGoal
                pipAlpha.snapTo(1f)
                flight.snapTo(0f)
                flight.animateTo(
                    1f,
                    tween(durationMillis = if (previous == null) 1100 else 650, easing = FastOutSlowInEasing)
                )
            }
        }

        // ---- The bubble: hidden while it moves, shown once Pip is (nearly) there ----
        val bubbleAlpha = remember { Animatable(0f) }
        val shownStep = remember { mutableIntStateOf(-1) }
        val introDone = remember { booleanArrayOf(false) }
        LaunchedEffect(step, measured) {
            if (!measured) return@LaunchedEffect
            bubbleAlpha.snapTo(0f)
            shownStep.intValue = step
            val wait = when {
                calmMotion -> 160L
                !introDone[0] -> 950L
                else -> 430L
            }
            introDone[0] = true
            delay(wait)
            bubbleAlpha.animateTo(1f, tween(durationMillis = 240))
        }
        val bubbleReady: () -> Boolean = { shownStep.intValue == step && bubbleAlpha.value > 0.5f }

        // ---- Scrim with the spotlight, its breathing ring and the fireflies that show how things work ----
        val centre = Offset(winW / 2f, winH / 2f)
        val holeSpec: AnimationSpec<Rect> = if (calmMotion) snap() else tween(durationMillis = 560, easing = FastOutSlowInEasing)
        val holeAnim = animateRectAsState(targetValue = hole ?: Rect(centre, centre), animationSpec = holeSpec, label = "pipHole")
        val ringPx = with(density) { 2.dp.toPx() }
        val glowPx = with(density) { 10.dp.toPx() }
        val featherPx = with(density) { 10.dp.toPx() }
        val maxCorner = with(density) { 26.dp.toPx() }
        val bugPx = with(density) { 16.dp.toPx() }
        val hopPx = with(density) { 18.dp.toPx() }
        val barPad = with(density) { 6.dp.toPx() }
        val railPad = with(density) { 8.dp.toPx() }
        val railCell = with(density) { 58.dp.toPx() }
        val bug: ImageBitmap? = art.sprites?.get(SPRITE_FIREFLY)
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                // Below the bubble: any touch that misses its buttons (in the hole too) stops here.
                .pipSwallowTouches()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        ) {
            drawRect(Color.Black.copy(alpha = 0.58f))
            val r = holeAnim.value
            val t = clock.value
            if (r.width > 1f && r.height > 1f) {
                val corner = minOf(minOf(r.width, r.height) / 2f, maxCorner)
                for (k in 1..4) {
                    val grow = featherPx * k / 4f
                    drawRoundRect(
                        color = Color.Black.copy(alpha = 0.16f),
                        topLeft = Offset(r.left - grow, r.top - grow),
                        size = Size(r.width + 2f * grow, r.height + 2f * grow),
                        cornerRadius = CornerRadius(corner + grow),
                        blendMode = BlendMode.DstOut
                    )
                }
                drawRoundRect(
                    color = Color.Black,
                    topLeft = r.topLeft,
                    size = r.size,
                    cornerRadius = CornerRadius(corner),
                    blendMode = BlendMode.DstOut
                )
                val breath = if (calmMotion) 0.6f else 0.5f + 0.5f * sin(t * PIP_TAU / 3.2f)
                drawRoundRect(
                    color = PipAmber.copy(alpha = 0.10f + 0.12f * breath),
                    topLeft = r.topLeft,
                    size = r.size,
                    cornerRadius = CornerRadius(corner),
                    style = Stroke(width = glowPx * (0.8f + 0.4f * breath))
                )
                drawRoundRect(
                    color = PipAmber.copy(alpha = 0.55f + 0.30f * breath),
                    topLeft = r.topLeft,
                    size = r.size,
                    cornerRadius = CornerRadius(corner),
                    style = Stroke(width = ringPx)
                )
            }
            val landed = flight.value >= 0.999f
            val tgt = target
            if (bug != null && landed && tgt != null && step == 1) {
                // The swipe, shown by a firefly gliding right, then left, across the card (the card never moves).
                val cycle = t % 3.6f
                val right = cycle < 1.8f
                val local = if (right) cycle else cycle - 1.8f
                val reach = tgt.width * 0.34f * (if (right) 1f else -1f)
                val y = tgt.top + tgt.height * 0.42f
                val x: Float
                val a: Float
                if (calmMotion) {
                    x = tgt.center.x + reach
                    a = 1f
                } else {
                    val k = ((local - 0.25f) / 1.2f).coerceIn(0f, 1f)
                    x = tgt.center.x + reach * (k * k * (3f - 2f * k))
                    a = when {
                        local < 0.25f -> local / 0.25f
                        local > 1.5f -> ((1.8f - local) / 0.3f).coerceIn(0f, 1f)
                        else -> 1f
                    }
                }
                drawFireflyGlow(x, y, bugPx * 2.2f, a)
                drawPipSprite(bug, x - bugPx * 0.6f, y - bugPx * 0.5f, bugPx * 1.2f, bugPx, a)
            }
            if (bug != null && landed && tgt != null && step == 2) {
                // A firefly hops from tab to tab (calm motion: it simply moves on, no hop).
                val vertical = tgt.height > tgt.width
                val pad = if (vertical) railPad else barPad
                val n = floor(t / 0.8f).toInt().coerceAtLeast(0)
                val i = HopOrder[n % HopOrder.size]
                val prev = HopOrder[(n + HopOrder.size - 1) % HopOrder.size]
                val u = (t - n * 0.8f) / 0.8f
                val b = PipLayout.tabCentre(i, 5, tgt.left, tgt.top, tgt.right, tgt.bottom, pad, railCell)
                val lift = bugPx * 0.7f
                val x: Float
                val y: Float
                if (calmMotion || n == 0 || u >= 0.45f) {
                    x = b.first
                    y = b.second - lift
                } else {
                    val a0 = PipLayout.tabCentre(prev, 5, tgt.left, tgt.top, tgt.right, tgt.bottom, pad, railCell)
                    val k = u / 0.45f
                    x = a0.first + (b.first - a0.first) * k
                    y = a0.second + (b.second - a0.second) * k - lift - hopPx * 4f * k * (1f - k)
                }
                drawFireflyGlow(x, y, bugPx * 2f, 1f)
                drawPipSprite(bug, x - bugPx * 0.6f, y - bugPx * 0.5f, bugPx * 1.2f, bugPx, 1f)
            }
            val dest = to.value
            if (bug != null && !calmMotion && !landed && dest != null) {
                // A soft trail of fireflies behind his lantern while he flies.
                val src = from.value
                val p = flight.value
                val facingLeft = dest.x < src.x
                val lx = (if (facingLeft) 1f - LanternX[POSE_FLY] else LanternX[POSE_FLY]) * pipHPx * PoseAspect[POSE_FLY]
                val ly = LanternY[POSE_FLY] * pipHPx
                for (k in 1..6) {
                    val pk = p - k * 0.05f
                    if (pk <= 0f) break
                    val at = pipArcPos(src, dest, pk)
                    val a = (1f - k / 7f) * 0.75f
                    val s = bugPx * (1f - k * 0.1f)
                    drawFireflyGlow(at.x + lx, at.y + ly, s * 1.6f, a)
                    drawPipSprite(bug, at.x + lx - s * 0.6f, at.y + ly - s * 0.5f, s * 1.2f, s, a)
                }
            }
        }

        PipFigure(
            art = art,
            height = pipHShown,
            calmMotion = calmMotion,
            clock = clock,
            pose = { if (flight.value < 0.999f) POSE_FLY else restPose },
            mirror = {
                if (flight.value < 0.999f) {
                    val dest = to.value
                    dest != null && dest.x < from.value.x
                } else {
                    restMirror
                }
            },
            modifier = Modifier.graphicsLayer {
                val dest = to.value
                val at = if (dest == null) Offset(-10_000f, -10_000f) else pipArcPos(from.value, dest, flight.value)
                translationX = at.x
                translationY = at.y
                compositingStrategy = CompositingStrategy.ModulateAlpha
                alpha = pipAlpha.value
            }
        )

        val bx = placement.bubbleX
        val by = placement.bubbleY
        PipBubble(
            palette = palette,
            title = spec.title,
            body = spec.body,
            step = step,
            tailOnLeft = placement.tailOnLeft,
            tailY = placement.tailY,
            showBack = step > 0,
            nextLabel = if (last) "Start reading" else "Next",
            showSkip = !last,
            onBack = { if (bubbleReady()) state.back() },
            onNext = { if (bubbleReady()) state.next() },
            onSkip = { state.finishTour() },
            modifier = Modifier
                .offset { IntOffset(bx.roundToInt(), by.roundToInt()) }
                .graphicsLayer {
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                    alpha = if (shownStep.intValue == step) bubbleAlpha.value else 0f
                }
                .width(with(density) { bubbleMaxW.toDp() })
                // A very large font on a short window: the bubble scrolls instead of running off screen.
                .heightIn(max = with(density) { bubbleMaxH.toDp() })
                .onSizeChanged { s -> bubbleSize = s }
        )
    }
}

@Composable
private fun PipBubble(
    palette: ThemePalette,
    title: String?,
    body: String,
    step: Int,
    tailOnLeft: Boolean,
    tailY: Float,
    showBack: Boolean,
    nextLabel: String,
    showSkip: Boolean,
    onBack: () -> Unit,
    onNext: () -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(20.dp)
    val paper = pipPaper(palette)
    val edge = palette.hairline(0.55f)
    val plain = LocalTextStyle.current.copy(shadow = null)
    Column(
        modifier = modifier
            .drawBehind { drawPipTail(tailOnLeft, tailY, paper, edge) }
            .shadow(14.dp, shape)
            .clip(shape)
            .background(paper)
            .border(1.dp, edge, shape)
            .verticalScroll(rememberScrollState())
            .padding(start = 18.dp, end = 10.dp, top = 4.dp, bottom = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PipStepDots(palette = palette, step = step, modifier = Modifier.weight(1f))
            if (showSkip) {
                TextButton(onClick = onSkip, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Skip tour", fontSize = 12.sp, color = palette.secondaryText, style = plain)
                }
            } else {
                Spacer(Modifier.height(48.dp))
            }
        }
        Column(
            modifier = Modifier
                .padding(end = 8.dp)
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (title != null) {
                Text(
                    title,
                    fontFamily = FontFamily.Serif,
                    fontSize = 20.sp,
                    lineHeight = 25.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.primaryText,
                    style = plain
                )
            }
            Text(
                body,
                fontFamily = FontFamily.Serif,
                fontSize = 16.sp,
                lineHeight = 22.sp,
                color = palette.primaryText,
                style = plain
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(end = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (showBack) {
                OutlineButton(
                    text = "Back",
                    onClick = onBack,
                    palette = palette,
                    modifier = Modifier.widthIn(min = 88.dp),
                    height = 48.dp,
                    fontSize = 13
                )
            }
            GoldButton(
                text = nextLabel,
                onClick = onNext,
                palette = palette,
                modifier = Modifier.widthIn(min = 112.dp),
                height = 48.dp,
                fontSize = 14
            )
        }
    }
}

@Composable
private fun PipStepDots(palette: ThemePalette, step: Int, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.semantics(mergeDescendants = true) {
            contentDescription = "Step ${step + 1} of $PIP_STEP_COUNT"
        },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (i in 0 until PIP_STEP_COUNT) {
            val on = i == step
            Box(
                Modifier
                    .size(if (on) 8.dp else 6.dp)
                    .clip(CircleShape)
                    .background(if (on) palette.accentGold else palette.hairline(0.4f))
            )
        }
    }
}

// ---- One-time hints -----------------------------------------------------------------------------------------------

/**
 * Pip's one-time hint [id] (see [PipHints]) over the screen it is placed in (as the last child of a full-size Box, in
 * the app window or in a dialog's own window). It appears ~600 ms after the screen settles, only when the reader took
 * the tour (or started it from Settings), the hint has not been shown before and nothing else of Pip's is showing;
 * [ready] false keeps it away (another window or card is up). Null [id]: nothing.
 */
@Composable
internal fun PipHintLayer(id: String?, ready: Boolean = true) {
    val tour = LocalPipTour.current
    if (id == null || tour == null) return
    val art = rememberPipArt()
    var showing by remember(id) { mutableStateOf(false) }
    // Only in the window the reader is using: a dialog, a menu or another app's window on top keeps it waiting.
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    val allowed = ready && windowFocused && tour.canHint(id)
    LaunchedEffect(id, allowed) {
        if (!allowed) return@LaunchedEffect
        delay(600L)
        if (tour.showHint(id)) showing = true
    }
    LaunchedEffect(id, ready) {
        if (!ready && showing) {
            showing = false
            tour.releaseHint(id)
        }
    }
    DisposableEffect(tour, id) {
        onDispose { tour.releaseHint(id) }
    }
    val palette = tour.palette
    // The tour started from Settings takes the screen back (it clears the active hint).
    if (!showing || art == null || palette == null || tour.tourActive || tour.activeHint != id) return
    PipHintCard(
        art = art,
        palette = palette,
        calmMotion = tour.calmMotion,
        text = PipHints.line(id),
        pose = PipHints.pose(id),
        onGotIt = {
            showing = false
            tour.dismissHint(id, stopAll = false)
        },
        onNoMore = {
            showing = false
            tour.dismissHint(id, stopAll = true)
        }
    )
}

@Composable
private fun PipHintCard(
    art: PipArt,
    palette: ThemePalette,
    calmMotion: Boolean,
    text: String,
    pose: Int,
    onGotIt: () -> Unit,
    onNoMore: () -> Unit
) {
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        appear.animateTo(1f, tween(durationMillis = if (calmMotion) 260 else 620, easing = FastOutSlowInEasing))
    }
    val clock = rememberPipClock()
    val screen = LocalScreenShape.current
    val pipH = when {
        screen.isShortLandscape -> 84.dp
        screen.isWide -> 112.dp
        else -> 100.dp
    }
    val slide = with(LocalDensity.current) { 120.dp.toPx() }
    val shape = RoundedCornerShape(18.dp)
    val paper = pipPaper(palette)
    val edge = palette.hairline(0.55f)
    val plain = LocalTextStyle.current.copy(shadow = null)
    Box(modifier = Modifier.fillMaxSize()) {
        // A light veil along the bottom only; it takes no touches.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    drawRect(
                        Brush.verticalGradient(
                            0.5f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.28f * appear.value)
                        )
                    )
                }
        )
        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))
                .padding(start = 10.dp, end = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            PipFigure(
                art = art,
                height = pipH,
                calmMotion = calmMotion,
                clock = clock,
                pose = { pose },
                mirror = { false },
                modifier = Modifier
                    .pipCatchTouches()
                    .graphicsLayer {
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                        alpha = appear.value
                        translationX = if (calmMotion) 0f else -(1f - appear.value) * slide
                    },
                boxAspect = PoseAspect[pose.coerceIn(POSE_FLY, POSE_SIT)],
                fireflies = 2
            )
            Spacer(Modifier.width(8.dp))
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .widthIn(max = 300.dp)
                    .padding(bottom = pipH * 0.3f)
                    .graphicsLayer {
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                        alpha = ((appear.value - 0.3f) / 0.7f).coerceIn(0f, 1f)
                    }
                    .pipCatchTouches()
                    .drawBehind { drawPipTail(true, -26.dp.toPx(), paper, edge) }
                    .shadow(12.dp, shape)
                    .clip(shape)
                    .background(paper)
                    .border(1.dp, edge, shape)
                    .padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 6.dp)
            ) {
                Text(
                    text,
                    fontFamily = FontFamily.Serif,
                    fontSize = 15.sp,
                    lineHeight = 21.sp,
                    color = palette.primaryText,
                    style = plain,
                    modifier = Modifier
                        .padding(end = 8.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite }
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onNoMore, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("No more hints", fontSize = 12.sp, color = palette.secondaryText, style = plain)
                    }
                    Spacer(Modifier.width(4.dp))
                    GoldButton(
                        text = "Got it",
                        onClick = onGotIt,
                        palette = palette,
                        modifier = Modifier
                            .padding(vertical = 6.dp)
                            .widthIn(min = 88.dp),
                        height = 48.dp,
                        fontSize = 13
                    )
                }
            }
        }
    }
}

/** The small firefly for the "Take the tour with Pip" menu line. */
@Composable
internal fun PipMenuIcon() {
    Image(
        painter = painterResource(R.drawable.lw_pip_firefly),
        contentDescription = null,
        modifier = Modifier.size(20.dp)
    )
}
