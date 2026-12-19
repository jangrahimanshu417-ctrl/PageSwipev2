package com.pageswipe.app

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.LocalTime

// ---------------------------------------------------------------------------
// Daily mood check-in: a small, skippable card on the first open of each day.
// ---------------------------------------------------------------------------

enum class CheckInMood(val emoji: String, val label: String, val hint: String) {
    COSY("🫖", "Cosy", "Warm, gentle reads"),
    RESTLESS("⚡", "Restless", "Fast, bingeable"),
    CURIOUS("🧠", "Curious", "Mind-benders"),
    FOCUSED("🧭", "Focused", "Ideas & strategy"),
    HEARTBROKEN("💔", "Heartbroken", "Tender & human"),
    SURPRISE("🎁", "Surprise me", "Blind dates on"),
    // v3.5.2: a neutral and a low option. Append-only, like every enum that may be saved.
    STEADY("🌤", "Steady", "A bit of everything"),
    LOW("🌧", "Low", "Gentle & kind")
}

object MoodCheckIn {
    private const val PREFS = "pageswipe_mood_checkin"
    private const val KEY_LAST_DAY = "last_shown_epoch_day"

    /**
     * True on the first open of a calendar day; records today immediately so the check-in
     * is offered once per day even if the reader ignores it.
     */
    fun consumeIfDue(context: Context): Boolean = runCatching {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val today = LocalDate.now().toEpochDay()
        val last = prefs.getLong(KEY_LAST_DAY, Long.MIN_VALUE)
        if (last == today) {
            false
        } else {
            prefs.edit().putLong(KEY_LAST_DAY, today).apply()
            true
        }
    }.getOrDefault(false)

    fun greetingForNow(): String {
        val hour = LocalTime.now().hour
        return when (hour) {
            in 5..11 -> "Good morning. How's the morning feeling?"
            in 12..16 -> "Good afternoon. How's the afternoon feeling?"
            in 17..22 -> "Good evening. How's tonight feeling?"
            // v3.5.2: a plain hello: "Still up?" read as a comment on the reader's sleep.
            else -> "Hello. How's the night feeling?"
        }
    }

    /** Heartbroken: gently lifts tender, character-rich and historical stories without hiding the rest. */
    fun isHeartfelt(book: BookVolume): Boolean =
        book.style == BookThemeStyle.EMOTIONAL_HISTORICAL ||
            (book.style == BookThemeStyle.FICTION && book.socialEmpathyTrait >= 78)

    fun boostHeartfelt(list: List<ReadingDnaEngine.RankedBook>): List<ReadingDnaEngine.RankedBook> {
        if (list.size < 2) return list
        // Stable: heartfelt books move ahead within the top of the deck, everything else keeps its order.
        val window = list.take(40)
        val rest = list.drop(40)
        val (lifted, others) = window.partition { isHeartfelt(it.book) }
        return lifted + others + rest
    }

    fun confirmation(mood: CheckInMood): String = when (mood) {
        CheckInMood.COSY -> "Cosy it is — gentle, warm reads first. Change it anytime in Filters."
        CheckInMood.RESTLESS -> "Restless — fast, bingeable picks first."
        CheckInMood.CURIOUS -> "Curious — late-night mind-benders first."
        CheckInMood.FOCUSED -> "Focused — ideas and strategy first."
        CheckInMood.HEARTBROKEN -> "Be gentle with yourself — tender, human stories are lifted to the top for now."
        CheckInMood.SURPRISE -> "Surprise! Every card arrives wrapped as a blind date. Turn it off from the deck."
        CheckInMood.STEADY -> "Steady. For You stays nicely mixed."
        CheckInMood.LOW -> "Thank you for sharing. Gentle, kind reads come first for now."
    }
}

/** The check-in card itself. It floats over the content and never blocks the app. */
@Composable
fun MoodCheckInCard(
    palette: ThemePalette,
    onPick: (CheckInMood) -> Unit,
    onNotNow: () -> Unit,
    modifier: Modifier = Modifier
) {
    val greeting = remember { MoodCheckIn.greetingForNow() }
    val shape = RoundedCornerShape(24.dp)
    val top = lerp(palette.elevatedSurface, palette.accentGold, if (palette.isDarkTheme) 0.08f else 0.05f)
    // v3.4: a phone held sideways (and any wide window) gets a wider card; it scrolls with very large text.
    val screen = LocalScreenShape.current
    val oneRow = screen.isShortLandscape || screen.isWide
    Column(
        modifier = modifier
            .widthIn(max = if (oneRow) 760.dp else 560.dp)
            .fillMaxWidth()
            .shadow(20.dp, shape)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(top, palette.elevatedSurface)))
            .border(1.dp, palette.hairline(0.5f), shape)
            .verticalScroll(rememberScrollState())
            .padding(start = 18.dp, end = 10.dp, top = if (oneRow) 8.dp else 12.dp, bottom = if (oneRow) 4.dp else 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                SectionLabel("Today's reading mood", palette)
                Text(
                    greeting,
                    fontFamily = FontFamily.Serif,
                    fontSize = 18.sp,
                    lineHeight = 23.sp,
                    color = palette.primaryText,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(50))
                    .clickable(role = Role.Button, onClickLabel = "Not now", onClick = onNotNow),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "Not now", tint = palette.secondaryText, modifier = Modifier.size(18.dp))
            }
        }
        val moods = CheckInMood.entries
        // v3.5.2: eight moods. As many per row as fit at ~96 dp a tile, kept to an even split of eight
        // (8 or 4 per row); narrow cards (a 360 dp phone, a cover screen) keep three per row.
        BoxWithConstraints(modifier = Modifier.fillMaxWidth().padding(end = 8.dp)) {
            val fit = ((maxWidth + 8.dp) / (96.dp + 8.dp)).toInt()
            val perRow = when {
                fit >= moods.size -> moods.size
                fit >= 4 -> 4
                else -> 3
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                moods.chunked(perRow).forEach { rowMoods ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)
                    ) {
                        rowMoods.forEach { mood ->
                            MoodTile(
                                mood = mood,
                                palette = palette,
                                onClick = { onPick(mood) },
                                modifier = Modifier.weight(1f).fillMaxHeight()
                            )
                        }
                        repeat(perRow - rowMoods.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "One tap tunes For You for now.",
                fontSize = 10.sp,
                color = palette.secondaryText,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            TextButton(onClick = onNotNow) {
                Text("Not now", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.accentGold)
            }
        }
    }
}

@Composable
private fun MoodTile(mood: CheckInMood, palette: ThemePalette, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(palette.cardSurface)
            .border(1.dp, palette.hairline(0.38f), shape)
            .clickable(role = Role.Button, onClickLabel = mood.label, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 9.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(mood.emoji, fontSize = 20.sp, lineHeight = 24.sp)
        Text(
            mood.label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.primaryText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
        Text(
            mood.hint,
            fontSize = 9.sp,
            lineHeight = 11.sp,
            color = palette.secondaryText,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}
