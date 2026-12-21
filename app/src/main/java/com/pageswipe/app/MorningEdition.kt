package com.pageswipe.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.HourglassBottom
import androidx.compose.material.icons.rounded.LocalCafe
import androidx.compose.material.icons.rounded.LocalLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

// ---------------------------------------------------------------------------
// v2.7 The Morning Edition: a calm front page on the first open of each local day.
// Masthead with the day's quote, today's serial instalment, today's short story,
// the Book Pharmacy, a focus session, a calendar slot and the reader's own speed.
// The content cards come from MorningContent / DailySerial / ShortStories / BookPharmacy.
// ---------------------------------------------------------------------------

object MorningEditionDay {
    private const val PREFS = "pageswipe_morning_edition"
    private const val KEY_LAST_OPEN_DAY = "last_open_day"

    /** True once per local day: the first real open. Marks the day as seen. */
    fun consumeFirstOpenToday(context: Context): Boolean = runCatching {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val today = LocalDate.now().toEpochDay()
        if (prefs.getLong(KEY_LAST_OPEN_DAY, -1L) == today) {
            false
        } else {
            prefs.edit().putLong(KEY_LAST_OPEN_DAY, today).apply()
            true
        }
    }.getOrDefault(false)

    /** v2.8.1: the app has already had its first open today (read-only). */
    fun openedToday(context: Context): Boolean = runCatching {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY_LAST_OPEN_DAY, -1L) == LocalDate.now().toEpochDay()
    }.getOrDefault(false)

    /** "Thursday, 3 December" in the phone's language. */
    fun dateLabel(date: LocalDate = LocalDate.now()): String =
        runCatching { date.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.getDefault())) }
            .getOrDefault(date.toString())
}

/** v2.7 Reading Appointment: a 20-minute slot in the phone's own calendar app (no calendar permission). */
object ReadingAppointment {
    const val TITLE = "Reading time · Leafwhirl"

    /** The next round half hour, at least five minutes away. */
    fun nextStart(now: LocalDateTime = LocalDateTime.now()): LocalDateTime {
        val base = now.withSecond(0).withNano(0)
        var start = if (base.minute < 30) base.withMinute(30) else base.withMinute(0).plusHours(1)
        if (java.time.Duration.between(now, start).toMinutes() < 5) start = start.plusMinutes(30)
        return start
    }

    /**
     * Opens the calendar's "new event" screen, naming the book on the desk and today's [headline]
     * (MorningContent.todayHeadline, fetched off the main thread). Returns false when no calendar app can take it.
     */
    fun open(context: Context, bookTitle: String?, headline: String?): Boolean {
        val start = nextStart()
        val zone = ZoneId.systemDefault()
        val begin = start.atZone(zone).toInstant().toEpochMilli()
        val end = start.plusMinutes(20).atZone(zone).toInstant().toEpochMilli()
        val description = buildString {
            if (!bookTitle.isNullOrBlank()) {
                append("Twenty quiet minutes with ")
                append(bookTitle)
                append(".")
            } else {
                append("Twenty quiet minutes with today's Morning Edition in Leafwhirl.")
            }
            if (!headline.isNullOrBlank()) {
                append("\n")
                append("Today's edition: ")
                append(headline)
            }
        }
        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, TITLE)
            putExtra(CalendarContract.Events.DESCRIPTION, description)
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, end)
            putExtra(CalendarContract.Events.AVAILABILITY, CalendarContract.Events.AVAILABILITY_BUSY)
            if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            true
        } catch (e: ActivityNotFoundException) {
            false
        } catch (e: SecurityException) {
            false
        }
    }

    fun timeLabel(start: LocalDateTime = nextStart()): String =
        ReadingReminder.timeLabel(start.hour, start.minute)
}

// ---------------------------------------------------------------------------
// The front page
// ---------------------------------------------------------------------------

@Composable
fun MorningEditionDialog(
    palette: ThemePalette,
    calmMotion: Boolean,
    quote: BookQuote?,
    speedLine: String,
    onReadingLogged: (Int, Long) -> Unit,
    onSaveForLater: (String, String) -> Unit,
    onStartFocus: () -> Unit,
    onSchedule: () -> Unit,
    onDismiss: () -> Unit,
    // v3.0: the Book Pharmacy has its own tab; when given, the Edition shows a compact entry that goes there.
    onOpenPharmacy: (() -> Unit)? = null
) {
    val dateLabel = remember { MorningEditionDay.dateLabel() }
    // v3.5: wide screens (the foldable's inner screen, tablets in both orientations) set two newspaper columns.
    val twoColumns = LocalScreenShape.current.isWide
    FoldSafeDialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val entrance = remember { Animatable(if (calmMotion) 1f else 0f) }
        LaunchedEffect(Unit) {
            if (!calmMotion) entrance.animateTo(1f, tween(durationMillis = 900, easing = FastOutSlowInEasing))
        }
        val rise = with(LocalDensity.current) { 18.dp.toPx() }
        val paperTop = lerp(palette.pageSurface, palette.accentGold, if (palette.isDarkTheme) 0.05f else 0.03f)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(paperTop, palette.pageSurface, lerp(palette.pageSurface, palette.pageSecondary, 0.7f))))
                .paperGrain(true, alpha = if (palette.isDarkTheme) 0.18f else 0.28f),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .systemBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = if (twoColumns) 1040.dp else 640.dp)
                        .fillMaxWidth()
                        .graphicsLayer {
                            alpha = entrance.value
                            translationY = (1f - entrance.value) * rise
                        },
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    MorningMasthead(palette = palette, dateLabel = dateLabel, onClose = onDismiss)
                    if (quote != null) MastheadQuote(quote = quote, palette = palette)

                    // v3.4.0: on wide screens (tablets, the foldable's inner screen, landscape >= 840 dp) the front page
                    // sets its sections in two newspaper columns.
                    val serialSection: @Composable () -> Unit = {
                        MorningSection("Today's serial", palette) {
                            DailySerialCard(
                                palette = palette,
                                calmMotion = calmMotion,
                                onReadingLogged = onReadingLogged,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    val storySection: @Composable () -> Unit = {
                        MorningSection("Today's story", palette) {
                            ShortStoryCard(
                                palette = palette,
                                calmMotion = calmMotion,
                                onReadingLogged = onReadingLogged,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    val pharmacySection: @Composable () -> Unit = {
                        MorningSection("Book pharmacy", palette) {
                            if (onOpenPharmacy != null) {
                                PharmacyMorningEntry(palette = palette, onOpen = onOpenPharmacy, modifier = Modifier.fillMaxWidth())
                            } else {
                                BookPharmacyCard(
                                    palette = palette,
                                    onReadingLogged = onReadingLogged,
                                    onSaveForLater = onSaveForLater,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                    val timeSection: @Composable () -> Unit = {
                        MorningSection("Make time", palette) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlineButton(
                                    text = "Start a focus session",
                                    onClick = onStartFocus,
                                    palette = palette,
                                    icon = Icons.Rounded.HourglassBottom,
                                    modifier = Modifier.weight(1f),
                                    height = 52.dp,
                                    fontSize = 12,
                                    maxLines = 2
                                )
                                OutlineButton(
                                    text = "Schedule 20 minutes",
                                    onClick = onSchedule,
                                    palette = palette,
                                    icon = Icons.Rounded.Add,
                                    modifier = Modifier.weight(1f),
                                    height = 52.dp,
                                    fontSize = 12,
                                    maxLines = 2
                                )
                            }
                            Text(
                                speedLine,
                                fontFamily = FontFamily.Serif,
                                fontStyle = FontStyle.Italic,
                                fontSize = 12.sp,
                                lineHeight = 18.sp,
                                color = palette.secondaryText,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                    }
                    val dictionarySection: @Composable () -> Unit = {
                        // v2.9.0: offline dictionary status, size, Download / Remove and attribution.
                        MorningSection("Dictionary", palette) {
                            DictionarySettingsRow(palette = palette, modifier = Modifier.fillMaxWidth())
                        }
                    }
                    // v3.5: the same two columns side by side or stacked (never a different tree), so an open serial or
                    // story, and its reading place, stay open through a fold, an unfold or a rotation.
                    AdaptiveColumns(
                        sideBySide = twoColumns,
                        gap = 28.dp,
                        stackGap = 18.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                            serialSection()
                            storySection()
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                            pharmacySection()
                            timeSection()
                            dictionarySection()
                        }
                    }

                    GoldButton(
                        text = "Open my library",
                        onClick = onDismiss,
                        palette = palette,
                        icon = Icons.Rounded.LocalLibrary,
                        modifier = Modifier
                            .widthIn(max = 520.dp)
                            .fillMaxWidth()
                            .align(Alignment.CenterHorizontally),
                        height = 52.dp,
                        fontSize = 14
                    )
                    Text(
                        "The Morning Edition greets you on your first visit each day and can arrive as a morning notification. Both are in the menu under Daily notifications and Morning Edition.",
                        fontSize = 10.sp,
                        lineHeight = 14.sp,
                        color = palette.secondaryText.copy(alpha = 0.85f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp)
                    )
                }
            }
            // v3.6: Pip's one-time hint about the Morning Edition (PipTour.kt).
            PipHintLayer(id = PipHints.MORNING)
        }
    }
}

@Composable
private fun MorningMasthead(palette: ThemePalette, dateLabel: String, onClose: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "LEAFWHIRL",
                fontSize = 9.sp,
                letterSpacing = 2.5.sp,
                color = palette.accentGold,
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClickLabel = "Close the Morning Edition", onClick = onClose),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "Close", tint = palette.secondaryText, modifier = Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.height(4.dp))
        Box(Modifier.fillMaxWidth().height(2.dp).background(palette.accentGold.copy(alpha = 0.8f)))
        Spacer(Modifier.height(2.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline(0.5f)))
        Spacer(Modifier.height(10.dp))
        SerifHeading(
            "The Morning Edition",
            palette,
            fontSize = 34,
            maxLines = 2,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline(0.5f)))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                dateLabel,
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                fontSize = 13.sp,
                color = palette.primaryText.copy(alpha = 0.9f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                "YOUR READING ROOM",
                fontSize = 9.sp,
                letterSpacing = 1.8.sp,
                color = palette.accentGold,
                maxLines = 1
            )
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline(0.5f)))
        Spacer(Modifier.height(2.dp))
        Box(Modifier.fillMaxWidth().height(2.dp).background(palette.accentGold.copy(alpha = 0.8f)))
    }
}

@Composable
private fun MastheadQuote(quote: BookQuote, palette: ThemePalette) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(role = Role.Button, onClickLabel = "Share this quote") { shareBookQuote(context, quote) }
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            "“",
            fontFamily = FontFamily.Serif,
            fontSize = 44.sp,
            lineHeight = 30.sp,
            color = palette.accentGold.copy(alpha = 0.8f)
        )
        Text(
            quote.text.trim(),
            fontFamily = FontFamily.Serif,
            fontStyle = FontStyle.Italic,
            fontSize = 19.sp,
            lineHeight = 30.sp,
            color = palette.primaryText,
            textAlign = TextAlign.Center
        )
        Text(
            quoteAttribution(quote, withYear = true),
            fontSize = 11.sp,
            letterSpacing = 0.4.sp,
            color = palette.secondaryText,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun MorningSection(title: String, palette: ThemePalette, content: @Composable () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionLabel(title, palette)
            Spacer(Modifier.width(10.dp))
            Box(
                Modifier
                    .weight(1f)
                    .height(1.dp)
                    .background(palette.hairline(0.35f))
            )
        }
        content()
    }
}

// ---------------------------------------------------------------------------
// v3.0: the compact Book Pharmacy entry (the Pharmacy is its own tab now)
// ---------------------------------------------------------------------------

/** Three of the Pharmacy's 24 feelings for the time of day, shown as small pills: examples, never a guess at the reader's mood. */
internal class PharmacyMoment(val title: String, val feelings: List<String>)

internal object PharmacyMoments {
    fun at(hour: Int): PharmacyMoment = when (hour) {
        in 5..10 -> PharmacyMoment("this morning", listOf("Just woke up", "Before a big day", "Grateful"))
        in 11..16 -> PharmacyMoment("this afternoon", listOf("Overwhelmed", "Uncertain", "Hopeful"))
        in 17..21 -> PharmacyMoment("this evening", listOf("Burnt out", "Lonely", "Hopeful"))
        else -> PharmacyMoment("tonight", listOf("Can't sleep", "Anxious", "Restless"))
    }

    fun now(): PharmacyMoment = at(LocalDateTime.now().hour)
}

@Composable
fun PharmacyMorningEntry(palette: ThemePalette, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val moment = remember { PharmacyMoments.now() }
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(lerp(palette.cardSurface, palette.accentGold, if (palette.isDarkTheme) 0.07f else 0.04f))
            .border(1.dp, palette.hairline(0.4f), shape)
            .clickable(role = Role.Button, onClickLabel = "Open the Book Pharmacy", onClick = onOpen)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.accentGold.copy(alpha = if (palette.isDarkTheme) 0.2f else 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                androidx.compose.foundation.Canvas(modifier = Modifier.size(24.dp)) {
                    drawApothecaryBottle(palette.accentGold, palette.negativeCrimson.copy(alpha = 0.85f), false)
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Book Pharmacy — how are you feeling?",
                    fontFamily = FontFamily.Serif,
                    fontSize = 16.sp,
                    lineHeight = 20.sp,
                    color = palette.primaryText,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "A new story for whatever you feel.",
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    color = palette.secondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = palette.accentGold, modifier = Modifier.size(20.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            moment.feelings.forEach { label ->
                val pill = RoundedCornerShape(50)
                Text(
                    label,
                    fontSize = 11.sp,
                    color = palette.primaryText.copy(alpha = 0.9f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .minimumInteractiveComponentSize()
                        .clip(pill)
                        .border(1.dp, palette.accentGold.copy(alpha = 0.45f), pill)
                        .clickable(role = Role.Button, onClickLabel = "Open the Book Pharmacy for $label", onClick = onOpen)
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// The slim entry card at the top of For You
// ---------------------------------------------------------------------------

@Composable
fun MorningEditionEntryCard(palette: ThemePalette, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var headline by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        headline = withContext(Dispatchers.IO) { runCatching { MorningContent.todayHeadline(context) }.getOrNull() }
    }
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(lerp(palette.cardSurface, palette.accentGold, if (palette.isDarkTheme) 0.07f else 0.04f))
            .border(1.dp, palette.hairline(0.4f), shape)
            .clickable(role = Role.Button, onClickLabel = "Open the Morning Edition", onClick = onOpen)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(palette.accentGold.copy(alpha = if (palette.isDarkTheme) 0.2f else 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.LocalCafe, contentDescription = null, tint = palette.accentGold, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                "The Morning Edition",
                fontFamily = FontFamily.Serif,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = palette.primaryText,
                maxLines = 1
            )
            Text(
                headline ?: "Today's serial, a short story and the Book Pharmacy",
                fontSize = 11.sp,
                lineHeight = 14.sp,
                color = palette.secondaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = palette.accentGold, modifier = Modifier.size(18.dp))
    }
}
