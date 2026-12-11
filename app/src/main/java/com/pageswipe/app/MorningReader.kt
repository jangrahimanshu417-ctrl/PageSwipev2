package com.pageswipe.app

import android.os.SystemClock
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import kotlin.math.roundToInt

/** A text ready for the shared Morning reader. */
internal class MorningText(
    val kicker: String,
    val title: String,
    val byline: String,
    val source: String,
    val paragraphs: List<String>,
) {
    val words: Int = paragraphs.sumOf { morningWordCount(it) }
}

internal const val MORNING_CREDIT = "Public domain · text digitised by Project Gutenberg volunteers"

private const val KEY_TEXT_SIZE = "reader_text_sp"
private const val TEXT_SIZE_DEFAULT = 19f
private const val TEXT_SIZE_MIN = 15f
private const val TEXT_SIZE_MAX = 28f
private const val MIN_LOGGED_MS = 20_000L

private val HEADING_WORD = Regex("^(CHAPTER|Chapter|BOOK|Book|PART|Part|STAVE|Stave|LETTER|Letter|VOLUME|Volume)\\b.*")
private val HEADING_NUMERAL = Regex("^[IVXLC]+\\.?$")

/** Short centred lines such as "CHAPTER IV" or a lone section numeral are set as headings. */
internal fun morningIsHeading(paragraph: String): Boolean {
    val p = paragraph.trim()
    if (p.isEmpty() || p.length > 60 || p.contains('\n')) return false
    if (HEADING_WORD.matches(p)) return true
    if (HEADING_NUMERAL.matches(p)) return true
    val letters = p.filter { it.isLetter() }
    return letters.length >= 3 && letters.all { it.isUpperCase() } && !p.endsWith(",")
}

/**
 * The shared full-screen reader: room palette, serif body, A−/A+ (persisted), progress hairline, minutes left,
 * credit line. Active reading time only counts while the screen is resumed; [onReadingLogged] fires once on
 * close when at least 20 seconds were read. [footer] receives a `finish` action that closes (and logs) first.
 */
@Composable
internal fun MorningReader(
    palette: ThemePalette,
    text: MorningText,
    onClose: () -> Unit,
    onReadingLogged: (Int, Long) -> Unit,
    initialScroll: Int = 0,
    onScrollSaved: ((Int) -> Unit)? = null,
    onReachedEnd: (() -> Unit)? = null,
    footer: (@Composable (finish: () -> Unit) -> Unit)? = null,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val prefs = remember { morningPrefs(context) }
    var textSize by remember {
        mutableFloatStateOf(prefs.getFloat(KEY_TEXT_SIZE, TEXT_SIZE_DEFAULT).coerceIn(TEXT_SIZE_MIN, TEXT_SIZE_MAX))
    }
    val scroll = rememberScrollState(initialScroll.coerceAtLeast(0))
    var maxFraction by remember { mutableFloatStateOf(0f) }
    var fraction by remember { mutableFloatStateOf(0f) }
    val activeMs = remember { longArrayOf(0L) }
    val finished = remember { booleanArrayOf(false) }
    val endReported = remember { booleanArrayOf(false) }
    val latestReachedEnd by rememberUpdatedState(onReachedEnd)
    val latestLogged by rememberUpdatedState(onReadingLogged)
    val latestScrollSaved by rememberUpdatedState(onScrollSaved)
    val latestWords by rememberUpdatedState(text.words)

    // v3.1.0: "Read it to me" reads the title, then the text; the sentence being read is softly highlighted
    // and kept in view. Quiet sounds sit beside it.
    val calmMotion = LocalRoomEffects.current.calmMotion
    val readState = rememberReadAloudState()
    val readAloudText = remember(text) { (listOf(text.title) + text.paragraphs).joinToString("\n\n") }
    var readPlan by remember(text) { mutableStateOf<ReadAlongPlan?>(null) }
    LaunchedEffect(text) {
        readPlan = withContext(Dispatchers.Default) { ReadAlongPlan.build(text.title, text.paragraphs) }
    }
    val scope = rememberCoroutineScope()
    val viewport = remember { floatArrayOf(0f, 0f) }
    val follow: (Float, Float) -> Unit = remember(scroll, calmMotion) {
        { top: Float, bottom: Float ->
            val vTop = viewport[0]
            val vHeight = viewport[1]
            if (vHeight > 0f && !scroll.isScrollInProgress) {
                val margin = vHeight * 0.12f
                if (top < vTop + margin || bottom > vTop + vHeight - margin) {
                    val target = (scroll.value + (top - vTop - vHeight * 0.28f)).roundToInt().coerceIn(0, scroll.maxValue)
                    if (target != scroll.value) {
                        scope.launch {
                            if (calmMotion) {
                                scroll.scrollTo(target)
                            } else {
                                scroll.animateScrollTo(target, tween(durationMillis = 520, easing = FastOutSlowInEasing))
                            }
                        }
                    }
                }
            }
        }
    }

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
            if (f > maxFraction) maxFraction = f
            if (f >= 0.985f && !endReported[0]) {
                endReported[0] = true
                latestReachedEnd?.invoke()
            }
        }
    }

    fun finish() {
        if (finished[0]) return
        finished[0] = true
        val ms = activeMs[0]
        if (ms >= MIN_LOGGED_MS) {
            val words = (text.words * maxFraction.coerceIn(0f, 1f)).roundToInt().coerceAtLeast(1)
            onReadingLogged(words, ms)
        }
        onScrollSaved?.invoke(scroll.value)
        onClose()
    }
    DisposableEffect(Unit) {
        onDispose {
            if (!finished[0]) {
                finished[0] = true
                val ms = activeMs[0]
                if (ms >= MIN_LOGGED_MS) {
                    val words = (latestWords * maxFraction.coerceIn(0f, 1f)).roundToInt().coerceAtLeast(1)
                    latestLogged(words, ms)
                }
                latestScrollSaved?.invoke(scroll.value)
            }
        }
    }

    fun setSize(newSize: Float) {
        val s = newSize.coerceIn(TEXT_SIZE_MIN, TEXT_SIZE_MAX)
        if (s == textSize) return
        textSize = s
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        if (s == TEXT_SIZE_DEFAULT) prefs.edit().remove(KEY_TEXT_SIZE).apply() else prefs.edit().putFloat(KEY_TEXT_SIZE, s).apply()
    }

    Dialog(onDismissRequest = { finish() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(listOf(palette.pageSurface, palette.pageSecondary))
                )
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
                            .clickable(role = Role.Button) { finish() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = palette.secondaryText)
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = text.kicker.uppercase(),
                        color = palette.accentGold,
                        fontFamily = FontFamily.Serif,
                        fontSize = 11.sp,
                        letterSpacing = 1.6.sp,
                        maxLines = 1,
                        modifier = Modifier.weight(1f)
                    )
                    MorningSizeButton(palette, "A−", 13) { setSize(textSize - 1.5f) }
                    Spacer(Modifier.width(6.dp))
                    MorningSizeButton(palette, "A+", 17) { setSize(textSize + 1.5f) }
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
                        .onGloballyPositioned { c ->
                            viewport[0] = c.positionInRoot().y
                            viewport[1] = c.size.height.toFloat()
                        }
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
                            Text(
                                text = text.title,
                                color = palette.primaryText,
                                fontFamily = FontFamily.Serif,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = (textSize + 11f).sp,
                                lineHeight = ((textSize + 11f) * 1.2f).sp
                            )
                            if (text.byline.isNotBlank()) {
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = text.byline,
                                    color = palette.secondaryText,
                                    fontFamily = FontFamily.Serif,
                                    fontStyle = FontStyle.Italic,
                                    fontSize = (textSize - 1f).sp
                                )
                            }
                            if (text.source.isNotBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = text.source,
                                    color = palette.secondaryText.copy(alpha = 0.8f),
                                    fontFamily = FontFamily.Serif,
                                    fontSize = 12.sp
                                )
                            }
                            MorningOrnament(palette, Modifier.padding(vertical = 22.dp))
                            // v2.9.0: long-press a word for its meaning (WordLookupHost / LookupText in DictionaryCard.kt).
                            WordLookupHost(palette) {
                                val plan = readPlan
                                for ((index, paragraph) in text.paragraphs.withIndex()) {
                                    if (morningIsHeading(paragraph)) {
                                        Text(
                                            text = paragraph.trim(),
                                            color = palette.accentGold,
                                            fontFamily = FontFamily.Serif,
                                            fontSize = (textSize - 3f).coerceAtLeast(12f).sp,
                                            letterSpacing = 1.4.sp,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 18.dp, bottom = 14.dp)
                                        )
                                    } else {
                                        ReadAlongParagraph(
                                            paragraph = paragraph,
                                            firstSentence = plan?.firstIndex?.getOrNull(index) ?: -1,
                                            spans = plan?.spans?.getOrNull(index),
                                            state = readState,
                                            palette = palette,
                                            textSize = textSize,
                                            onFollow = follow
                                        )
                                    }
                                }
                            }
                            MorningOrnament(palette, Modifier.padding(top = 18.dp, bottom = 18.dp))
                            if (footer != null) {
                                footer { finish() }
                                Spacer(Modifier.height(20.dp))
                            }
                            Text(
                                text = MORNING_CREDIT,
                                color = palette.secondaryText.copy(alpha = 0.75f),
                                fontFamily = FontFamily.Serif,
                                fontStyle = FontStyle.Italic,
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(36.dp))
                        }
                    }
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        Modifier
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ReadAloudControl(text = readAloudText, palette = palette, calmMotion = calmMotion, state = readState)
                        Spacer(Modifier.width(8.dp))
                        QuietSoundsControl(palette = palette)
                    }
                }
                val minutesLeft = ((text.words * (1f - fraction)) / MORNING_WPM.toFloat()).roundToInt()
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
}

/** Where each paragraph's sentences sit in the read-aloud text (the title's sentences come first). */
private class ReadAlongPlan(val firstIndex: IntArray, val spans: List<List<IntRange>>) {
    companion object {
        fun build(title: String, paragraphs: List<String>): ReadAlongPlan {
            var next = sentenceSpans(title).size
            val first = IntArray(paragraphs.size)
            val all = ArrayList<List<IntRange>>(paragraphs.size)
            for ((i, p) in paragraphs.withIndex()) {
                val s = sentenceSpans(p)
                first[i] = next
                all.add(s)
                next += s.size
            }
            return ReadAlongPlan(first, all)
        }
    }
}

/**
 * A reading paragraph. While Read it to me is on one of its sentences, that sentence gets a soft gold wash
 * and is scrolled into view; otherwise it is the usual [LookupText] (long-press a word for its meaning).
 */
@Composable
private fun ReadAlongParagraph(
    paragraph: String,
    firstSentence: Int,
    spans: List<IntRange>?,
    state: ReadAloudState,
    palette: ThemePalette,
    textSize: Float,
    onFollow: (Float, Float) -> Unit,
) {
    val local by remember(state, firstSentence, spans) {
        derivedStateOf {
            val c = state.currentSentence
            if (spans != null && firstSentence >= 0 && c >= firstSentence && c < firstSentence + spans.size) c - firstSentence else -1
        }
    }
    val spacing = Modifier.padding(bottom = (textSize * 0.75f).dp)
    if (local < 0 || spans == null) {
        LookupText(
            text = paragraph,
            color = palette.primaryText,
            fontFamily = FontFamily.Serif,
            fontSize = textSize.sp,
            lineHeight = (textSize * 1.6f).sp,
            modifier = spacing
        )
    } else {
        val span = spans[local]
        val wash = palette.accentGold.copy(alpha = if (palette.isDarkTheme) 0.22f else 0.18f)
        val shown = remember(paragraph, span, wash) {
            buildAnnotatedString {
                this.append(paragraph)
                if (span.first >= 0 && span.last < paragraph.length) {
                    this.addStyle(SpanStyle(background = wash), span.first, span.last + 1)
                }
            }
        }
        val layoutHolder = remember { arrayOfNulls<TextLayoutResult>(1) }
        val coordsHolder = remember { arrayOfNulls<LayoutCoordinates>(1) }
        Text(
            text = shown,
            color = palette.primaryText,
            fontFamily = FontFamily.Serif,
            fontSize = textSize.sp,
            lineHeight = (textSize * 1.6f).sp,
            onTextLayout = { result -> layoutHolder[0] = result },
            modifier = spacing.onGloballyPositioned { coords -> coordsHolder[0] = coords }
        )
        LaunchedEffect(local, paragraph) {
            withFrameNanos { }
            val coords = coordsHolder[0]
            val layout = layoutHolder[0]
            if (coords != null && coords.isAttached) {
                val y = coords.positionInRoot().y
                val len = layout?.layoutInput?.text?.length ?: 0
                val top = if (layout != null && span.first < len) layout.getLineTop(layout.getLineForOffset(span.first)) else 0f
                val bottom = if (layout != null && span.last < len) {
                    layout.getLineBottom(layout.getLineForOffset(span.last))
                } else {
                    coords.size.height.toFloat()
                }
                onFollow(y + top, y + bottom)
            }
        }
    }
}

@Composable
private fun MorningSizeButton(palette: ThemePalette, label: String, size: Int, onClick: () -> Unit) {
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

/** A thin gold rule with a small diamond, used between title and text. */
@Composable
internal fun MorningOrnament(palette: ThemePalette, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Box(
            Modifier
                .width(56.dp)
                .height(1.dp)
                .background(palette.accentGold.copy(alpha = 0.5f))
        )
        Text("  ◆  ", color = palette.accentGold, fontSize = 9.sp)
        Box(
            Modifier
                .width(56.dp)
                .height(1.dp)
                .background(palette.accentGold.copy(alpha = 0.5f))
        )
    }
}

/** A gold pill button used by the Morning cards and reader footers. */
@Composable
internal fun MorningButton(
    palette: ThemePalette,
    label: String,
    modifier: Modifier = Modifier,
    filled: Boolean = true,
    onClick: () -> Unit,
) {
    val view = LocalView.current
    val shape = RoundedCornerShape(22.dp)
    val base = modifier
        .clip(shape)
        .then(
            if (filled) Modifier.background(Brush.horizontalGradient(listOf(palette.goldButtonStart, palette.goldButtonEnd)))
            else Modifier.border(1.dp, palette.accentGold.copy(alpha = 0.6f), shape)
        )
        .clickable(role = Role.Button) {
            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            onClick()
        }
        .padding(horizontal = 18.dp, vertical = 10.dp)
    Box(base, contentAlignment = Alignment.Center) {
        Text(
            text = label,
            color = if (filled) palette.onAccent else palette.accentGold,
            fontFamily = FontFamily.Serif,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
            textAlign = TextAlign.Center
        )
    }
}

/** Card shell shared by the three Morning cards: parchment surface, hairline gold border, small-caps kicker. */
@Composable
internal fun MorningCardShell(
    palette: ThemePalette,
    kicker: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.verticalGradient(listOf(palette.cardSurface, palette.elevatedSurface)))
            .border(1.dp, palette.accentGold.copy(alpha = 0.35f), shape)
            .padding(horizontal = 20.dp, vertical = 18.dp)
    ) {
        Text(
            text = kicker.uppercase(),
            color = palette.accentGold,
            fontFamily = FontFamily.Serif,
            fontSize = 11.sp,
            letterSpacing = 1.8.sp
        )
        Spacer(Modifier.height(8.dp))
        content()
    }
}

// v2.8.1: QuickReadDialog ("Scroll Swap") now lives in BookPharmacy.kt and opens a Book Pharmacy story.
