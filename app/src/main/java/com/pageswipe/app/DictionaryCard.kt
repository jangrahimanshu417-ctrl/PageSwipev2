package com.pageswipe.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor

// ---------------------------------------------------------------------------------------------------
// v2.9.0 "Look up a word": long-press a word in a Morning Edition reader to see its meaning.
// ---------------------------------------------------------------------------------------------------

/**
 * A pressed word: [word] as printed (hyphens kept), [part] the hyphen-free piece under the finger.
 * v3.5.1: [paragraph] / [paraStart] / [paraEnd] place the word in the whole paragraph (-1 when the text is not a
 * numbered paragraph), so the highlight finds it again in the other layout after a fold/unfold. [owner] is null for a
 * request restored from saved state.
 */
internal class WordLookupRequest(
    val word: String,
    val part: String,
    val owner: Any?,
    val start: Int,
    val end: Int,
    val lowerHalf: Boolean,
    val paragraph: Int = -1,
    val paraStart: Int = -1,
    val paraEnd: Int = -1,
)

/**
 * v3.5.2: where the pressed word of [request] sits now, as fractions of the reader's window height ([top], [bottom]);
 * [lowerHalf] says the card belongs above it.
 */
internal class WordPlacement(val request: WordLookupRequest, val lowerHalf: Boolean, val top: Float, val bottom: Float)

/** Shared by one reader: the open request (drives the highlight and the meaning card). */
internal class WordLookupState {
    var request by mutableStateOf<WordLookupRequest?>(null)
    var highlight: Color = Color(0x44C9A24A)

    /** v3.5.2: the word's current place, re-read whenever its text moves (a fold, an unfold, a turn, a new size). */
    var placement by mutableStateOf<WordPlacement?>(null)

    /**
     * Records where [request]'s word now sits ([top], [bottom]: fractions of the reader's window height). A word off
     * screen leaves the card where it is; the card changes sides only once the word is clearly in the other half.
     */
    fun place(request: WordLookupRequest, top: Float, bottom: Float) {
        if (top.isNaN() || bottom.isNaN() || bottom < top || bottom < 0f || top > 1f) return
        val old = placement?.takeIf { it.request === request }
        val wasLower = old?.lowerHalf ?: request.lowerHalf
        val centre = (top + bottom) * 0.5f
        val lower = if (wasLower) centre > 0.42f else centre > 0.58f
        if (old != null && old.lowerHalf == lower && abs(old.top - top) < 0.004f && abs(old.bottom - bottom) < 0.004f) return
        placement = WordPlacement(request, lower, top, bottom)
    }
}

internal val LocalWordLookup = staticCompositionLocalOf<WordLookupState?> { null }

/** v3.5.1: saves only the open word (strings, ints, a boolean); nothing when no card is open. */
private val WordLookupStateSaver: Saver<WordLookupState, Any> = listSaver<WordLookupState, Any>(
    save = { state ->
        val r = state.request
        if (r == null) emptyList<Any>() else listOf<Any>(r.word, r.part, r.lowerHalf, r.paragraph, r.paraStart, r.paraEnd)
    },
    restore = { list ->
        val state = WordLookupState()
        val word = list.getOrNull(0) as? String
        val part = list.getOrNull(1) as? String
        val lowerHalf = list.getOrNull(2) as? Boolean
        val paragraph = list.getOrNull(3) as? Int
        val paraStart = list.getOrNull(4) as? Int
        val paraEnd = list.getOrNull(5) as? Int
        if (word != null && part != null && lowerHalf != null && paragraph != null && paraStart != null && paraEnd != null) {
            state.request = WordLookupRequest(
                word = word,
                part = part,
                owner = null,
                start = -1,
                end = -1,
                lowerHalf = lowerHalf,
                paragraph = paragraph,
                paraStart = paraStart,
                paraEnd = paraEnd
            )
        }
        state
    }
)

/**
 * v3.5.1: one reader's lookup state, owned above its scroll-column / open-book switch so an open meaning card (and
 * its word) survives folding, unfolding and turning; [key] (the story) starts it afresh.
 */
@Composable
internal fun rememberWordLookupState(key: Any?): WordLookupState =
    rememberSaveable(key, saver = WordLookupStateSaver) { WordLookupState() }

/**
 * Wrap reading text in this: every [LookupText] inside becomes long-pressable and the meaning card opens over
 * the reader. [content] is emitted straight into the caller's layout.
 * v3.5.1: with a hoisted [state] the host only provides it; the reader shows the card with [WordLookupCard] above
 * anything a layout change swaps, so the card is never disposed by a fold/unfold.
 */
@Composable
internal fun WordLookupHost(palette: ThemePalette, state: WordLookupState? = null, content: @Composable () -> Unit) {
    val own = remember { WordLookupState() }
    val active = state ?: own
    active.highlight = palette.accentGold.copy(alpha = if (palette.isDarkTheme) 0.34f else 0.26f)
    CompositionLocalProvider(LocalWordLookup provides active) {
        content()
    }
    if (state == null) {
        val req = own.request
        if (req != null) {
            WordMeaningDialog(
                palette = palette,
                request = req,
                placement = own.placement?.takeIf { it.request === req },
                onDismiss = {
                    own.request = null
                    own.placement = null
                }
            )
        }
    }
}

/** v3.5.1: the meaning card of a hoisted [WordLookupState] (see [WordLookupHost]). */
@Composable
internal fun WordLookupCard(palette: ThemePalette, state: WordLookupState) {
    state.highlight = palette.accentGold.copy(alpha = if (palette.isDarkTheme) 0.34f else 0.26f)
    val req = state.request
    if (req != null) {
        WordMeaningDialog(
            palette = palette,
            request = req,
            placement = state.placement?.takeIf { it.request === req },
            onDismiss = {
                state.request = null
                state.placement = null
            }
        )
    }
}

/**
 * v3.5.2: reports where the characters [from] until [to] of [layout] sit in the window, as fractions of [windowHeight],
 * to [state] (see [WordLookupState.place]).
 */
private fun placeWord(
    state: WordLookupState,
    request: WordLookupRequest,
    layout: TextLayoutResult,
    coords: LayoutCoordinates,
    from: Int,
    to: Int,
    windowHeight: Int,
) {
    val n = layout.layoutInput.text.length
    if (n <= 0 || windowHeight <= 0 || !coords.isAttached) return
    val a = from.coerceIn(0, n - 1)
    val b = (to - 1).coerceIn(a, n - 1)
    val top = layout.getLineTop(layout.getLineForOffset(a))
    val bottom = layout.getLineBottom(layout.getLineForOffset(b))
    val h = windowHeight.toFloat()
    state.place(request, coords.localToWindow(Offset(0f, top)).y / h, coords.localToWindow(Offset(0f, bottom)).y / h)
}

/** Where a press lands in the text, or null when it is beside the line (margins, short last lines). */
private fun pressOffset(layout: TextLayoutResult, pos: Offset): Int? {
    if (pos.y < 0f || pos.y > layout.size.height.toFloat()) return null
    val line = layout.getLineForVerticalPosition(pos.y)
    val slop = 8f
    if (pos.x < layout.getLineLeft(line) - slop || pos.x > layout.getLineRight(line) + slop) return null
    return layout.getOffsetForPosition(pos)
}

/**
 * A paragraph of reading text. Inside a [WordLookupHost] a long-press picks the word under the finger
 * (soft gold highlight, light haptic) and opens its meaning; taps, scrolls and swipes pass through as before.
 * v3.5: [mark] (with [markColor]) washes a range, the sentence being read aloud, so that text stays long-pressable
 * too; [onLayout] passes the text layout on. In the open book only the visible spread listens for presses
 * ([LocalBookSpreadActive]); the same Text node is kept either way, so turning a page never re-lays the text out.
 */
@Composable
internal fun LookupText(
    text: String,
    color: Color,
    fontSize: TextUnit,
    lineHeight: TextUnit,
    modifier: Modifier = Modifier,
    fontFamily: FontFamily? = FontFamily.Serif,
    fontStyle: FontStyle? = null,
    mark: IntRange? = null,
    markColor: Color = Color.Transparent,
    onLayout: ((TextLayoutResult) -> Unit)? = null,
    paragraph: Int = -1,
    paragraphStart: Int = 0,
) {
    val lookup = LocalWordLookup.current
    val spreadActive = LocalBookSpreadActive.current
    val listening = lookup != null && spreadActive
    val view = LocalView.current
    val owner = remember { Any() }
    val layoutHolder = remember { arrayOfNulls<TextLayoutResult>(1) }
    val coordsHolder = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val req = lookup?.request
    // v3.5.1: the pressed word is found by its paragraph place too, so after a fold/unfold (other layout, other
    // text pieces) the highlight stays on the same word.
    // v3.5.2: a numbered paragraph is always matched by its paragraph place, never by the pressed node: the open book
    // re-sets its pages (new size, rotation) inside the same nodes, so a node's old offsets can point into other text.
    // The highlight is only drawn where the text there is still the pressed word.
    val pressedFrom: Int
    val pressedTo: Int
    if (lookup == null || req == null) {
        pressedFrom = -1
        pressedTo = -1
    } else if (paragraph >= 0 && req.paragraph >= 0) {
        val same = req.paragraph == paragraph && req.paraStart >= 0
        pressedFrom = if (same) req.paraStart - paragraphStart else -1
        pressedTo = if (same) req.paraEnd - paragraphStart else -1
    } else if (req.owner === owner) {
        pressedFrom = req.start
        pressedTo = req.end
    } else {
        pressedFrom = -1
        pressedTo = -1
    }
    val pressed = req != null && pressedFrom >= 0 && pressedFrom < pressedTo && pressedTo <= text.length &&
        pressedTo - pressedFrom == req.word.length && text.regionMatches(pressedFrom, req.word, 0, req.word.length)
    val markFrom = if (mark != null) mark.first.coerceIn(0, text.length) else 0
    val markTo = if (mark != null) (mark.last + 1).coerceIn(markFrom, text.length) else 0
    val plain = remember(text) { AnnotatedString(text) }
    val shown: AnnotatedString = if (!pressed && markTo <= markFrom) {
        plain
    } else {
        buildAnnotatedString {
            this.append(text)
            if (markTo > markFrom) this.addStyle(SpanStyle(background = markColor), markFrom, markTo)
            if (pressed && lookup != null) this.addStyle(SpanStyle(background = lookup.highlight), pressedFrom, pressedTo)
        }
    }
    val gestures: Modifier = if (listening && lookup != null) {
        Modifier
            .onGloballyPositioned { coords -> coordsHolder[0] = coords }
            .pointerInput(text, lookup, paragraph, paragraphStart) {
                detectTapGestures(
                    onLongPress = { pos ->
                        val layout = layoutHolder[0]
                        val offset = if (layout != null && layout.layoutInput.text.length == text.length) pressOffset(layout, pos) else null
                        val range = if (offset != null) DictionaryWords.wordRangeAt(text, offset) else null
                        if (layout != null && offset != null && range != null) {
                            val start = range.first
                            val end = range.last + 1
                            val partRange = DictionaryWords.wordRangeAt(text, offset, joinHyphens = false) ?: range
                            val box = layout.getBoundingBox(start.coerceIn(0, text.length - 1))
                            val coords = coordsHolder[0]
                            val windowY = if (coords != null && coords.isAttached) {
                                coords.localToWindow(Offset(0f, box.center.y)).y
                            } else {
                                pos.y
                            }
                            val lowerHalf = view.height > 0 && windowY > view.height * 0.5f
                            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            val made = WordLookupRequest(
                                word = text.substring(start, end),
                                part = text.substring(partRange.first, partRange.last + 1),
                                owner = owner,
                                start = start,
                                end = end,
                                lowerHalf = lowerHalf,
                                paragraph = paragraph,
                                paraStart = if (paragraph >= 0) paragraphStart + start else -1,
                                paraEnd = if (paragraph >= 0) paragraphStart + end else -1
                            )
                            lookup.placement = null
                            lookup.request = made
                            if (coords != null) placeWord(lookup, made, layout, coords, start, end, view.height)
                        }
                    }
                )
            }
    } else {
        Modifier
    }
    // v3.5.2: while its card is open, the word reports where it now sits (after a fold, an unfold, a rotation or a new
    // text size), so the card can move to the other side and never cover it. Only the visible spread reports.
    val placing: Modifier = if (pressed && spreadActive && lookup != null && req != null) {
        Modifier.onGloballyPositioned { coords ->
            val layout = layoutHolder[0]
            if (layout != null && layout.layoutInput.text.length == text.length) {
                placeWord(lookup, req, layout, coords, pressedFrom, pressedTo, view.height)
            }
        }
    } else {
        Modifier
    }
    Text(
        text = shown,
        color = color,
        fontFamily = fontFamily,
        fontStyle = fontStyle,
        fontSize = fontSize,
        lineHeight = lineHeight,
        onTextLayout = { result ->
            layoutHolder[0] = result
            if (onLayout != null) onLayout(result)
        },
        modifier = modifier.then(gestures).then(placing)
    )
}

// ---------------------------------------------------------------------------------------------------
// The meaning card
// ---------------------------------------------------------------------------------------------------

@Composable
private fun WordMeaningDialog(
    palette: ThemePalette,
    request: WordLookupRequest,
    placement: WordPlacement?,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val calm = LocalRoomEffects.current.calmMotion
    val status by DictionaryStore.status.collectAsState()
    var result by remember(request) { mutableStateOf<DictLookup?>(null) }
    var searching by remember(request) { mutableStateOf(false) }
    var forceOnline by remember(request) { mutableStateOf(false) }
    var attempt by remember(request) { mutableIntStateOf(0) }
    var waitingForInstall by remember(request) { mutableStateOf(false) }
    var expanded by remember(request) { mutableStateOf(false) }
    // v3.1.0 "More online" under an offline meaning: 0 = not asked; each tap / Try again counts up.
    var moreAttempt by remember(request) { mutableIntStateOf(0) }
    var more by remember(request) { mutableStateOf<DictLookup?>(null) }
    var moreExpanded by remember(request) { mutableStateOf(false) }

    LaunchedEffect(request, attempt) {
        result = null
        searching = false
        more = null
        moreAttempt = 0
        val online = forceOnline
        val local: DictLookup? = withContext(Dispatchers.IO) {
            runCatching { DictionaryStore.lookupOffline(context, request.word, request.part, online) }.getOrNull()
        }
        if (local != null) {
            result = local
            return@LaunchedEffect
        }
        // Not in the offline dictionary: search online straight away.
        searching = true
        val found: DictLookup = withContext(Dispatchers.IO) {
            runCatching { DictionaryStore.lookupOnline(context, request.word, request.part, save = true) }
                .getOrElse { DictLookup(DictLookup.NO_NETWORK, null, "Couldn't reach the internet.") }
        }
        searching = false
        result = found
    }
    LaunchedEffect(request, moreAttempt) {
        if (moreAttempt == 0) return@LaunchedEffect
        val base = result?.entry ?: return@LaunchedEffect
        more = null
        val got: DictLookup = withContext(Dispatchers.IO) {
            runCatching { DictionaryStore.lookupOnline(context, base.word, base.word, save = false) }
                .getOrElse { DictLookup(DictLookup.NO_NETWORK, null, "Couldn't reach the internet.") }
        }
        more = got
    }
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { DictionaryStore.refresh(context) }
    }
    // The download finished while the card was open: look the word up again, now offline.
    LaunchedEffect(status.installed, status.busy) {
        if (waitingForInstall && status.installed && !status.busy) {
            waitingForInstall = false
            attempt += 1
        }
    }

    fun download() {
        DictionaryStore.startInstall(context)
        waitingForInstall = true
    }

    fun justOnline() {
        DictionaryStore.setOfferDeclined(context)
        forceOnline = true
        attempt += 1
    }

    FoldSafeDialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { runCatching { dialogWindow?.setDimAmount(0.22f) } }
        val appear = remember { Animatable(if (calm) 1f else 0f) }
        LaunchedEffect(Unit) {
            if (!calm) appear.animateTo(1f, tween(durationMillis = 260, easing = FastOutSlowInEasing))
        }
        val rise = with(LocalDensity.current) { 18.dp.toPx() }
        // v3.5.2: the side follows the word's current place (see [WordLookupState.place]), not only where it was pressed.
        val lowerHalf = placement?.lowerHalf ?: request.lowerHalf
        val direction = if (lowerHalf) -1f else 1f
        val screen = rememberScreenShape()
        // v3.4: a phone held sideways has ~400 dp of height: the card becomes a wide two-column slip that may use
        // most of the height (header + credit on the left, the meanings scrolling on the right), never clipped.
        val split = screen.isShortLandscape
        val cardMaxHeight = if (split) (screen.heightDp - 24f).coerceAtLeast(160f).dp else (screen.heightDp * 0.62f).dp
        val padV = if (split) 8.dp else 16.dp
        val shape = RoundedCornerShape(22.dp)
        val paperTop = lerp(palette.pageSurface, palette.accentGold, if (palette.isDarkTheme) 0.07f else 0.05f)
        val cardTap = remember { MutableInteractionSource() }
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClickLabel = "Close the meaning"
                ) { onDismiss() }
                .padding(horizontal = 12.dp, vertical = padV),
            contentAlignment = if (lowerHalf) Alignment.TopCenter else Alignment.BottomCenter
        ) {
            // v3.5.2: the card stops short of the word (it scrolls inside), so a word near the middle stays in view.
            val fullH = maxHeight + padV * 2
            val room: Dp? = if (placement == null || split || !constraints.hasBoundedHeight) {
                null
            } else if (lowerHalf) {
                fullH * placement.top.coerceIn(0f, 1f) - padV - 10.dp
            } else {
                fullH * (1f - placement.bottom.coerceIn(0f, 1f)) - padV - 10.dp
            }
            val cardCap = if (room == null) cardMaxHeight else cardMaxHeight.coerceAtMost(room.coerceAtLeast(200.dp))
            val cardModifier = Modifier
                .widthIn(max = if (split) 780.dp else 560.dp)
                .fillMaxWidth()
                .heightIn(max = cardCap)
                .graphicsLayer {
                    alpha = appear.value
                    translationY = (1f - appear.value) * rise * direction
                }
                .shadow(14.dp, shape, clip = false)
                .clip(shape)
                .background(Brush.verticalGradient(listOf(paperTop, palette.pageSurface)))
                .border(1.dp, palette.accentGold.copy(alpha = 0.5f), shape)
                .clickable(
                    interactionSource = cardTap,
                    indication = null
                ) { }
            val body: @Composable () -> Unit = {
                MeaningCardBody(
                    palette = palette,
                    calm = calm,
                    request = request,
                    result = result,
                    searching = searching,
                    status = status,
                    expanded = expanded,
                    onToggleExpanded = { expanded = !expanded },
                    onDownload = { download() },
                    onJustOnline = { justOnline() },
                    onRetry = { attempt += 1 },
                    more = more,
                    moreAsked = moreAttempt > 0,
                    moreExpanded = moreExpanded,
                    onToggleMoreExpanded = { moreExpanded = !moreExpanded },
                    onMoreOnline = { moreAttempt += 1 },
                    onOpenWeb = { url -> dictOpenInBrowser(context, url) },
                    split = split
                )
            }
            if (split) {
                val rule = palette.accentGold.copy(alpha = 0.35f)
                Row(cardModifier) {
                    Column(
                        Modifier
                            .weight(0.36f)
                            .verticalScroll(rememberScrollState())
                            .padding(start = 22.dp, end = 14.dp, top = 18.dp, bottom = 16.dp)
                    ) {
                        MeaningHeader(palette, request, result?.entry)
                        Spacer(Modifier.height(4.dp))
                        MeaningCredit(palette, result?.entry, more)
                    }
                    Column(
                        Modifier
                            .weight(0.64f)
                            .drawBehind {
                                val inset = 18.dp.toPx()
                                if (size.height > inset * 2f) {
                                    drawLine(rule, Offset(0f, inset), Offset(0f, size.height - inset), strokeWidth = 1.dp.toPx())
                                }
                            }
                            .verticalScroll(rememberScrollState())
                            .padding(start = 18.dp, end = 22.dp, top = 18.dp, bottom = 16.dp)
                    ) {
                        body()
                    }
                }
            } else {
                Column(
                    cardModifier
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 22.dp, vertical = 18.dp)
                ) {
                    body()
                }
            }
        }
    }
}

/** Opens [url] in the reader's browser; never crashes (no browser just does nothing). */
private fun dictOpenInBrowser(context: Context, url: String) {
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}

private fun dictWiktionaryUrl(word: String): String =
    "https://en.wiktionary.org/wiki/" + Uri.encode(word.trim().replace(' ', '_'))

private fun dictWikipediaUrl(word: String): String =
    "https://en.wikipedia.org/wiki/" + Uri.encode(word.trim().replace(' ', '_'))

private fun dictWebSearchUrl(word: String): String =
    "https://www.google.com/search?q=" + Uri.encode("define " + word.trim())

/** The page to open for an entry: Wikipedia for a Wikipedia summary, else the Wiktionary page. */
private fun dictWebUrlFor(entry: DictEntry): String =
    if (entry.source == DictionaryStore.SOURCE_WIKIPEDIA) dictWikipediaUrl(entry.word) else dictWiktionaryUrl(entry.word)

@Composable
private fun MeaningCardBody(
    palette: ThemePalette,
    calm: Boolean,
    request: WordLookupRequest,
    result: DictLookup?,
    searching: Boolean,
    status: DictStatus,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onDownload: () -> Unit,
    onJustOnline: () -> Unit,
    onRetry: () -> Unit,
    more: DictLookup?,
    moreAsked: Boolean,
    moreExpanded: Boolean,
    onToggleMoreExpanded: () -> Unit,
    onMoreOnline: () -> Unit,
    onOpenWeb: (String) -> Unit,
    split: Boolean = false,
) {
    val asked = DictionaryWords.normalize(request.word)
    val entry = result?.entry
    if (!split) {
        MeaningHeader(palette, request, entry)
        Spacer(Modifier.height(10.dp))
    }
    if (result == null) {
        if (searching) {
            DictSearchingLine(palette, calm)
        } else {
            Text(
                text = "Looking it up…",
                color = palette.secondaryText,
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                fontSize = 15.sp
            )
        }
    } else if (result.kind == DictLookup.FOUND && entry != null) {
        if (entry.online) {
            Text(
                text = "Found online · " + DictionaryStore.sourceLabel(entry),
                color = palette.accentGold,
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                fontSize = 12.sp,
                modifier = Modifier.padding(bottom = 6.dp)
            )
        }
        MeaningList(palette, entry, expanded, onToggleExpanded)
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!entry.online && !moreAsked) {
                DictQuietLink(palette, "More online", onMoreOnline)
            }
            DictQuietLink(palette, "Open on the web ↗") { onOpenWeb(dictWebUrlFor(entry)) }
        }
        if (!entry.online && moreAsked) {
            DictMoreOnline(
                palette = palette,
                calm = calm,
                word = entry.word,
                more = more,
                expanded = moreExpanded,
                onToggleExpanded = onToggleMoreExpanded,
                onRetry = onMoreOnline,
                onOpenWeb = onOpenWeb
            )
        }
        if (entry.online && !status.installed && !status.busy) {
            Spacer(Modifier.height(12.dp))
            Text(
                text = "Download the dictionary to look words up offline (about ${DictionaryStore.DOWNLOAD_MB} MB)",
                color = palette.accentGold,
                fontFamily = FontFamily.Serif,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button, onClick = onDownload)
                    .padding(vertical = 4.dp)
            )
        }
    } else if (result.kind == DictLookup.OFFER) {
        Text(
            text = "Download the dictionary once (about ${DictionaryStore.DOWNLOAD_MB} MB) to look up words offline.",
            color = palette.primaryText,
            fontFamily = FontFamily.Serif,
            fontSize = 16.sp,
            lineHeight = 23.sp
        )
        if (status.error.isNotEmpty() && !status.busy) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = status.error,
                color = palette.secondaryText,
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                fontSize = 13.sp,
                lineHeight = 18.sp
            )
        }
        Spacer(Modifier.height(14.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!status.busy) {
                MorningButton(palette, if (status.error.isNotEmpty()) "Try again" else "Download", filled = true) { onDownload() }
            }
            MorningButton(palette, "Just this word online", filled = false) { onJustOnline() }
        }
    } else if (result.kind == DictLookup.NO_NETWORK) {
        Text(
            text = "Couldn't reach the internet.",
            color = palette.primaryText,
            fontFamily = FontFamily.Serif,
            fontStyle = FontStyle.Italic,
            fontSize = 16.sp,
            lineHeight = 23.sp
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = if (status.installed) {
                "This word isn't in the offline dictionary, so it needs a connection."
            } else {
                "Download the dictionary to look words up without a connection."
            },
            color = palette.secondaryText,
            fontFamily = FontFamily.Serif,
            fontSize = 13.sp,
            lineHeight = 18.sp
        )
        Spacer(Modifier.height(14.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MorningButton(palette, "Try again", filled = true) { onRetry() }
            if (!status.installed && !status.busy) {
                MorningButton(palette, "Download the dictionary", filled = false) { onDownload() }
            }
        }
    } else {
        Text(
            text = result.message.ifBlank { "No meaning found." },
            color = palette.primaryText,
            fontFamily = FontFamily.Serif,
            fontStyle = FontStyle.Italic,
            fontSize = 16.sp,
            lineHeight = 23.sp
        )
        Spacer(Modifier.height(14.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MorningButton(palette, "Search the web", filled = true) { onOpenWeb(dictWebSearchUrl(entry?.word ?: asked)) }
            MorningButton(palette, "Try again", filled = false) { onRetry() }
        }
        if (!status.installed && !status.busy) {
            Spacer(Modifier.height(10.dp))
            DictQuietLink(palette, "Download the dictionary", onDownload)
        }
    }
    if (status.busy) {
        Spacer(Modifier.height(14.dp))
        DictionaryProgress(palette, status)
    }
    if (!split) {
        Spacer(Modifier.height(14.dp))
        MeaningCredit(palette, entry, more)
    }
}

/** v3.4: the card's head (label, word, "from …", gold rule); the left column of the short-landscape card. */
@Composable
private fun MeaningHeader(palette: ThemePalette, request: WordLookupRequest, entry: DictEntry?) {
    val asked = DictionaryWords.normalize(request.word)
    Text(
        text = "DICTIONARY",
        color = palette.accentGold,
        fontFamily = FontFamily.Serif,
        fontSize = 10.sp,
        letterSpacing = 1.8.sp
    )
    Spacer(Modifier.height(4.dp))
    Text(
        text = entry?.word ?: asked,
        color = palette.primaryText,
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 26.sp,
        lineHeight = 31.sp
    )
    if (entry != null && entry.word != asked) {
        Text(
            text = "from “" + request.word + "”",
            color = palette.secondaryText,
            fontFamily = FontFamily.Serif,
            fontStyle = FontStyle.Italic,
            fontSize = 13.sp
        )
    }
    Spacer(Modifier.height(6.dp))
    Box(
        Modifier
            .width(44.dp)
            .height(1.dp)
            .background(palette.accentGold.copy(alpha = 0.55f))
    )
}

/** The sources credit under the meanings (or under the header in the short-landscape card). */
@Composable
private fun MeaningCredit(palette: ThemePalette, entry: DictEntry?, more: DictLookup?) {
    val moreEntry = more?.entry
    val credit = if (moreEntry != null && entry != null && !entry.online) {
        DictionaryStore.creditFor(entry) + " · " + DictionaryStore.creditFor(moreEntry).removePrefix("Definitions: ")
    } else {
        DictionaryStore.creditFor(entry)
    }
    Text(
        text = credit,
        color = palette.secondaryText.copy(alpha = 0.8f),
        fontFamily = FontFamily.Serif,
        fontStyle = FontStyle.Italic,
        fontSize = 11.sp,
        lineHeight = 15.sp
    )
}

/** A quiet gold text action ("More online", "Open on the web"). */
@Composable
private fun DictQuietLink(palette: ThemePalette, label: String, onClick: () -> Unit) {
    Text(
        text = label,
        color = palette.accentGold,
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 6.dp)
    )
}

/** "Searching online…" with three softly breathing gold dots (still dots with calm motion). */
@Composable
private fun DictSearchingLine(palette: ThemePalette, calm: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = "Searching online",
            color = palette.secondaryText,
            fontFamily = FontFamily.Serif,
            fontStyle = FontStyle.Italic,
            fontSize = 15.sp
        )
        Spacer(Modifier.width(6.dp))
        val dot = palette.accentGold
        if (calm) {
            Canvas(Modifier.size(width = 26.dp, height = 10.dp)) {
                for (i in 0 until 3) {
                    drawCircle(dot, radius = 2.4.dp.toPx(), center = Offset(size.width * (0.15f + 0.35f * i), size.height * 0.62f), alpha = 0.6f)
                }
            }
        } else {
            val transition = rememberInfiniteTransition(label = "dictSearching")
            val phase = transition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(durationMillis = 1300, easing = LinearEasing), RepeatMode.Restart),
                label = "dictSearchingPhase"
            )
            Canvas(Modifier.size(width = 26.dp, height = 10.dp)) {
                val v = phase.value
                for (i in 0 until 3) {
                    val p = v - i * 0.16f
                    val q = p - floor(p)
                    val a = 0.22f + 0.78f * (0.5f - 0.5f * cos(q * 6.2831855f))
                    drawCircle(dot, radius = 2.4.dp.toPx(), center = Offset(size.width * (0.15f + 0.35f * i), size.height * 0.62f), alpha = a)
                }
            }
        }
    }
}

/** The "More online" section under an offline meaning: loading, the online senses, or a gentle failure. */
@Composable
private fun DictMoreOnline(
    palette: ThemePalette,
    calm: Boolean,
    word: String,
    more: DictLookup?,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onRetry: () -> Unit,
    onOpenWeb: (String) -> Unit,
) {
    Spacer(Modifier.height(10.dp))
    Box(
        Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(palette.accentGold.copy(alpha = 0.22f))
    )
    Spacer(Modifier.height(10.dp))
    val moreEntry = more?.entry
    if (more == null) {
        DictSearchingLine(palette, calm)
    } else if (more.kind == DictLookup.FOUND && moreEntry != null) {
        Text(
            text = ("Online · " + DictionaryStore.sourceLabel(moreEntry)).uppercase(),
            color = palette.accentGold,
            fontFamily = FontFamily.Serif,
            fontSize = 10.sp,
            letterSpacing = 1.6.sp,
            modifier = Modifier.padding(bottom = 6.dp)
        )
        MeaningList(palette, moreEntry, expanded, onToggleExpanded)
    } else if (more.kind == DictLookup.NO_NETWORK) {
        Text(
            text = "Couldn't reach the internet.",
            color = palette.secondaryText,
            fontFamily = FontFamily.Serif,
            fontStyle = FontStyle.Italic,
            fontSize = 14.sp
        )
        DictQuietLink(palette, "Try again", onRetry)
    } else {
        Text(
            text = "Nothing more online for this word.",
            color = palette.secondaryText,
            fontFamily = FontFamily.Serif,
            fontStyle = FontStyle.Italic,
            fontSize = 14.sp
        )
        DictQuietLink(palette, "Search the web ↗") { onOpenWeb(dictWebSearchUrl(word)) }
    }
}

/** Up to three numbered meanings, one example, a few synonyms; "More meanings" shows the rest. */
@Composable
private fun MeaningList(palette: ThemePalette, entry: DictEntry, expanded: Boolean, onToggleExpanded: () -> Unit) {
    val senses = entry.senses
    val shown = if (expanded) senses else senses.take(3)
    var lastPos = ""
    var number = 1
    for (sense in shown) {
        if (sense.pos.isNotBlank() && sense.pos != lastPos) {
            Text(
                text = sense.pos,
                color = palette.accentGold,
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                fontSize = 14.sp,
                modifier = Modifier.padding(top = if (number == 1) 0.dp else 8.dp, bottom = 4.dp)
            )
            lastPos = sense.pos
        }
        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
            Text(
                text = "$number.",
                color = palette.accentGold,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                lineHeight = 23.sp,
                modifier = Modifier.width(24.dp)
            )
            Text(
                text = sense.def,
                color = palette.primaryText,
                fontFamily = FontFamily.Serif,
                fontSize = 16.sp,
                lineHeight = 23.sp,
                modifier = Modifier.weight(1f)
            )
        }
        number += 1
    }
    val example = shown.firstOrNull { it.example.isNotBlank() }?.example
    if (example != null) {
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth()) {
            Box(
                Modifier
                    .width(2.dp)
                    .heightIn(min = 20.dp)
                    .background(palette.accentGold.copy(alpha = 0.55f))
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = "“" + example.trim() + "”",
                color = palette.secondaryText,
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                fontSize = 15.sp,
                lineHeight = 22.sp,
                modifier = Modifier.weight(1f)
            )
        }
    }
    val synonyms = LinkedHashSet<String>()
    for (sense in shown) {
        for (s in sense.synonyms) {
            if (synonyms.size < 8 && !s.equals(entry.word, ignoreCase = true)) synonyms.add(s)
        }
    }
    if (synonyms.isNotEmpty()) {
        Spacer(Modifier.height(10.dp))
        Text(
            text = "SIMILAR",
            color = palette.accentGold,
            fontFamily = FontFamily.Serif,
            fontSize = 10.sp,
            letterSpacing = 1.6.sp
        )
        Text(
            text = synonyms.joinToString("  ·  "),
            color = palette.secondaryText,
            fontFamily = FontFamily.Serif,
            fontSize = 13.sp,
            lineHeight = 19.sp
        )
    }
    if (senses.size > 3) {
        Spacer(Modifier.height(8.dp))
        Text(
            text = if (expanded) "Fewer meanings" else "More meanings (${senses.size - 3})",
            color = palette.accentGold,
            fontFamily = FontFamily.Serif,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(8.dp))
                .clickable(role = Role.Button, onClick = onToggleExpanded)
                .padding(vertical = 6.dp)
        )
    }
}

/** "Downloading the dictionary… 42%" with a slim gold bar. */
@Composable
private fun DictionaryProgress(palette: ThemePalette, status: DictStatus) {
    val pct = (status.progress * 100f).toInt().coerceIn(0, 100)
    Text(
        text = if (status.phase == DictStatus.BUILDING) "Setting up the dictionary… $pct%" else "Downloading the dictionary… $pct%",
        color = palette.secondaryText,
        fontFamily = FontFamily.Serif,
        fontStyle = FontStyle.Italic,
        fontSize = 13.sp
    )
    Spacer(Modifier.height(6.dp))
    Box(
        Modifier
            .fillMaxWidth()
            .height(3.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(palette.accentGold.copy(alpha = 0.16f))
    ) {
        Box(
            Modifier
                .fillMaxWidth(status.progress.coerceIn(0.02f, 1f))
                .fillMaxHeight()
                .background(palette.accentGold)
        )
    }
}

// ---------------------------------------------------------------------------------------------------
// The Dictionary row in the Morning Edition
// ---------------------------------------------------------------------------------------------------

/** Status, size, Download / Stop / Remove and the attribution for the offline dictionary. */
@Composable
internal fun DictionarySettingsRow(palette: ThemePalette, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val status by DictionaryStore.status.collectAsState()
    var confirmRemove by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { DictionaryStore.refresh(context) }
    }
    LaunchedEffect(confirmRemove) {
        if (confirmRemove) {
            delay(3500L)
            confirmRemove = false
        }
    }
    MorningCardShell(palette = palette, kicker = "Look up any word", modifier = modifier) {
        Text(
            text = "Long-press a word in the serial, today's story or a Book Pharmacy story to see what it means.",
            color = palette.primaryText,
            fontFamily = FontFamily.Serif,
            fontSize = 15.sp,
            lineHeight = 22.sp
        )
        Spacer(Modifier.height(10.dp))
        if (status.busy) {
            DictionaryProgress(palette, status)
            Spacer(Modifier.height(12.dp))
            MorningButton(palette, "Stop", filled = false) { DictionaryStore.remove(context) }
        } else if (status.installed) {
            val mb = status.bytes / (1024.0 * 1024.0)
            val words = String.format(Locale.US, "%,d", status.words)
            Text(
                text = "Offline dictionary installed · $words words · " + String.format(Locale.US, "%.1f MB", mb) + " on this phone",
                color = palette.secondaryText,
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                fontSize = 13.sp,
                lineHeight = 18.sp
            )
            Spacer(Modifier.height(12.dp))
            MorningButton(palette, if (confirmRemove) "Tap again to remove" else "Remove", filled = false) {
                if (confirmRemove) {
                    confirmRemove = false
                    DictionaryStore.remove(context)
                } else {
                    confirmRemove = true
                }
            }
        } else {
            Text(
                text = "Not downloaded yet: words are looked up online. Download it once (about ${DictionaryStore.DOWNLOAD_MB} MB) to look words up offline.",
                color = palette.secondaryText,
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                fontSize = 13.sp,
                lineHeight = 18.sp
            )
            if (status.error.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = status.error,
                    color = palette.secondaryText,
                    fontFamily = FontFamily.Serif,
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )
            }
            Spacer(Modifier.height(12.dp))
            MorningButton(palette, if (status.error.isNotEmpty()) "Try again" else "Download", filled = true) {
                DictionaryStore.startInstall(context)
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = DictionaryStore.WORDSET_CREDIT + " · online: Wiktionary (CC BY-SA)",
            color = palette.secondaryText.copy(alpha = 0.8f),
            fontFamily = FontFamily.Serif,
            fontStyle = FontStyle.Italic,
            fontSize = 11.sp,
            lineHeight = 15.sp
        )
    }
}
