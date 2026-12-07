package com.pageswipe.app

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.platform.LocalConfiguration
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
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale

// ---------------------------------------------------------------------------------------------------
// v2.9.0 "Look up a word": long-press a word in a Morning Edition reader to see its meaning.
// ---------------------------------------------------------------------------------------------------

/** A pressed word: [word] as printed (hyphens kept), [part] the hyphen-free piece under the finger. */
internal class WordLookupRequest(
    val word: String,
    val part: String,
    val owner: Any,
    val start: Int,
    val end: Int,
    val lowerHalf: Boolean,
)

/** Shared by one reader: the open request (drives the highlight and the meaning card). */
internal class WordLookupState {
    var request by mutableStateOf<WordLookupRequest?>(null)
    var highlight: Color = Color(0x44C9A24A)
}

internal val LocalWordLookup = staticCompositionLocalOf<WordLookupState?> { null }

/**
 * Wrap reading text in this: every [LookupText] inside becomes long-pressable and the meaning card opens over
 * the reader. [content] is emitted straight into the caller's layout.
 */
@Composable
internal fun WordLookupHost(palette: ThemePalette, content: @Composable () -> Unit) {
    val state = remember { WordLookupState() }
    state.highlight = palette.accentGold.copy(alpha = if (palette.isDarkTheme) 0.34f else 0.26f)
    CompositionLocalProvider(LocalWordLookup provides state) {
        content()
    }
    val req = state.request
    if (req != null) {
        WordMeaningDialog(palette = palette, request = req, onDismiss = { state.request = null })
    }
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
) {
    val lookup = LocalWordLookup.current
    if (lookup == null) {
        Text(
            text = text,
            color = color,
            fontFamily = fontFamily,
            fontStyle = fontStyle,
            fontSize = fontSize,
            lineHeight = lineHeight,
            modifier = modifier
        )
    } else {
        val view = LocalView.current
        val owner = remember { Any() }
        val layoutHolder = remember { arrayOfNulls<TextLayoutResult>(1) }
        val coordsHolder = remember { arrayOfNulls<LayoutCoordinates>(1) }
        val req = lookup.request
        val shown: AnnotatedString = if (req != null && req.owner === owner && req.start < req.end && req.end <= text.length) {
            buildAnnotatedString {
                this.append(text)
                this.addStyle(SpanStyle(background = lookup.highlight), req.start, req.end)
            }
        } else {
            AnnotatedString(text)
        }
        Text(
            text = shown,
            color = color,
            fontFamily = fontFamily,
            fontStyle = fontStyle,
            fontSize = fontSize,
            lineHeight = lineHeight,
            onTextLayout = { result -> layoutHolder[0] = result },
            modifier = modifier
                .onGloballyPositioned { coords -> coordsHolder[0] = coords }
                .pointerInput(text, lookup) {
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
                                lookup.request = WordLookupRequest(
                                    word = text.substring(start, end),
                                    part = text.substring(partRange.first, partRange.last + 1),
                                    owner = owner,
                                    start = start,
                                    end = end,
                                    lowerHalf = lowerHalf
                                )
                            }
                        }
                    )
                }
        )
    }
}

// ---------------------------------------------------------------------------------------------------
// The meaning card
// ---------------------------------------------------------------------------------------------------

@Composable
private fun WordMeaningDialog(palette: ThemePalette, request: WordLookupRequest, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val calm = LocalRoomEffects.current.calmMotion
    val status by DictionaryStore.status.collectAsState()
    var result by remember(request) { mutableStateOf<DictLookup?>(null) }
    var forceOnline by remember(request) { mutableStateOf(false) }
    var attempt by remember(request) { mutableIntStateOf(0) }
    var waitingForInstall by remember(request) { mutableStateOf(false) }
    var expanded by remember(request) { mutableStateOf(false) }

    LaunchedEffect(request, attempt) {
        result = null
        val online = forceOnline
        val found = withContext(Dispatchers.IO) {
            runCatching { DictionaryStore.lookup(context, request.word, request.part, online) }
                .getOrElse { DictLookup(DictLookup.MISSING, null, "No meaning found.") }
        }
        result = found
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

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { runCatching { dialogWindow?.setDimAmount(0.22f) } }
        val appear = remember { Animatable(if (calm) 1f else 0f) }
        LaunchedEffect(Unit) {
            if (!calm) appear.animateTo(1f, tween(durationMillis = 260, easing = FastOutSlowInEasing))
        }
        val rise = with(LocalDensity.current) { 18.dp.toPx() }
        val direction = if (request.lowerHalf) -1f else 1f
        val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.62f).dp
        val shape = RoundedCornerShape(22.dp)
        val paperTop = lerp(palette.pageSurface, palette.accentGold, if (palette.isDarkTheme) 0.07f else 0.05f)
        Box(
            Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClickLabel = "Close the meaning"
                ) { onDismiss() }
                .padding(horizontal = 12.dp, vertical = 16.dp),
            contentAlignment = if (request.lowerHalf) Alignment.TopCenter else Alignment.BottomCenter
        ) {
            Column(
                Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .heightIn(max = maxHeight)
                    .graphicsLayer {
                        alpha = appear.value
                        translationY = (1f - appear.value) * rise * direction
                    }
                    .shadow(14.dp, shape, clip = false)
                    .clip(shape)
                    .background(Brush.verticalGradient(listOf(paperTop, palette.pageSurface)))
                    .border(1.dp, palette.accentGold.copy(alpha = 0.5f), shape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { }
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp, vertical = 18.dp)
            ) {
                MeaningCardBody(
                    palette = palette,
                    request = request,
                    result = result,
                    status = status,
                    expanded = expanded,
                    onToggleExpanded = { expanded = !expanded },
                    onDownload = { download() },
                    onJustOnline = { justOnline() }
                )
            }
        }
    }
}

@Composable
private fun MeaningCardBody(
    palette: ThemePalette,
    request: WordLookupRequest,
    result: DictLookup?,
    status: DictStatus,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onDownload: () -> Unit,
    onJustOnline: () -> Unit,
) {
    val asked = DictionaryWords.normalize(request.word)
    val entry = result?.entry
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
    Spacer(Modifier.height(10.dp))
    if (result == null) {
        Text(
            text = "Looking it up…",
            color = palette.secondaryText,
            fontFamily = FontFamily.Serif,
            fontStyle = FontStyle.Italic,
            fontSize = 15.sp
        )
    } else if (result.kind == DictLookup.FOUND && entry != null) {
        MeaningList(palette, entry, expanded, onToggleExpanded)
        if (entry.online && !status.installed && !status.busy) {
            Spacer(Modifier.height(12.dp))
            Text(
                text = "Download the dictionary to look words up offline (about ${DictionaryStore.DOWNLOAD_MB} MB)",
                color = palette.accentGold,
                fontFamily = FontFamily.Serif,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                modifier = Modifier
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
    } else {
        Text(
            text = result.message.ifBlank { "No meaning found." },
            color = palette.primaryText,
            fontFamily = FontFamily.Serif,
            fontStyle = FontStyle.Italic,
            fontSize = 16.sp,
            lineHeight = 23.sp
        )
        if (!status.installed && !status.busy) {
            Spacer(Modifier.height(14.dp))
            MorningButton(palette, "Download the dictionary", filled = false) { onDownload() }
        }
    }
    if (status.busy) {
        Spacer(Modifier.height(14.dp))
        DictionaryProgress(palette, status)
    }
    Spacer(Modifier.height(14.dp))
    Text(
        text = if (entry != null && entry.online) DictionaryStore.ONLINE_CREDIT else DictionaryStore.WORDSET_CREDIT,
        color = palette.secondaryText.copy(alpha = 0.8f),
        fontFamily = FontFamily.Serif,
        fontStyle = FontStyle.Italic,
        fontSize = 11.sp,
        lineHeight = 15.sp
    )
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
