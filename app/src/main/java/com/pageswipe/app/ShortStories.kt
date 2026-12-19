package com.pageswipe.app

import android.content.Context
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import kotlin.random.Random

/** One bundled public-domain short story (assets/stories/NN.txt, listed in assets/stories/index.json). */
internal class StoryEntry(
    val file: String,
    val title: String,
    val author: String,
    val source: String,
    val year: Int,
    val words: Int,
    val minutes: Int,
)

/** Short Story a Day: a deterministic shuffle, a different story each day, no repeat until every story has had its day. */
internal object StoryLibrary {
    private const val KEY_SEED = "story_seed"
    private const val KEY_TODAY_DAY = "story_today_day"
    private const val KEY_TODAY_FILE = "story_today_file"
    private const val KEY_SEEN = "story_seen"
    private const val KEY_FINISHED = "story_finished"
    private const val BASE_SEED = 20_270_101L

    @Volatile
    private var cachedIndex: List<StoryEntry>? = null

    /** Reads the manifest (small); call off the main thread. */
    fun loadIndex(context: Context): List<StoryEntry> {
        cachedIndex?.let { return it }
        val raw = morningReadAsset(context, "stories/index.json") ?: return emptyList()
        val list = ArrayList<StoryEntry>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val file = o.optString("file")
                if (file.isBlank()) continue
                list.add(
                    StoryEntry(
                        file = file,
                        title = o.optString("title"),
                        author = o.optString("author"),
                        source = o.optString("source"),
                        year = o.optInt("year"),
                        words = o.optInt("words"),
                        minutes = o.optInt("minutes", 10).coerceAtLeast(1),
                    )
                )
            }
        } catch (_: Exception) {
            return emptyList()
        }
        cachedIndex = list
        return list
    }

    private fun pick(context: Context, stories: List<StoryEntry>, persist: Boolean): StoryEntry? {
        if (stories.isEmpty()) return null
        val prefs = morningPrefs(context)
        val today = morningToday()
        val storedFile = prefs.getString(KEY_TODAY_FILE, null)
        if (prefs.getLong(KEY_TODAY_DAY, Long.MIN_VALUE) == today && storedFile != null) {
            stories.firstOrNull { it.file == storedFile }?.let { return it }
        }
        var seed = prefs.getLong(KEY_SEED, BASE_SEED)
        val seen = HashSet<String>(prefs.getStringSet(KEY_SEEN, null) ?: emptySet())
        var candidates = stories.filter { it.file !in seen && it.file != storedFile }
        var newCycle = false
        if (candidates.isEmpty()) {
            // Every story has had its day: start a fresh cycle in a new order.
            seed += 1L
            seen.clear()
            newCycle = true
            candidates = stories.filter { it.file != storedFile }
            if (candidates.isEmpty()) candidates = stories
        }
        val order = stories.shuffled(Random(seed))
        val chosen = order.firstOrNull { c -> candidates.any { it.file == c.file } } ?: candidates.first()
        if (persist) {
            seen.add(chosen.file)
            val e = prefs.edit()
            if (newCycle) e.putLong(KEY_SEED, seed)
            e.putStringSet(KEY_SEEN, seen)
                .putLong(KEY_TODAY_DAY, today)
                .putString(KEY_TODAY_FILE, chosen.file)
                .apply()
        }
        return chosen
    }

    /** Today's story, without saving anything (used by the notification headline). */
    fun peekToday(context: Context, stories: List<StoryEntry>): StoryEntry? = pick(context, stories, persist = false)

    /** Today's story; fixes the choice for the rest of the day. */
    fun today(context: Context, stories: List<StoryEntry>): StoryEntry? = pick(context, stories, persist = true)

    fun markRead(context: Context, entry: StoryEntry) {
        val prefs = morningPrefs(context)
        val finished = HashSet<String>(prefs.getStringSet(KEY_FINISHED, null) ?: emptySet())
        if (finished.add(entry.file)) prefs.edit().putStringSet(KEY_FINISHED, finished).apply()
    }

    fun isRead(context: Context, entry: StoryEntry): Boolean =
        morningPrefs(context).getStringSet(KEY_FINISHED, null)?.contains(entry.file) == true

    /** Loads the full story text; call off the main thread. */
    fun loadText(context: Context, entry: StoryEntry): MorningText? {
        val raw = morningReadAsset(context, "stories/" + entry.file) ?: return null
        val lines = raw.replace("\r\n", "\n").split("\n")
        if (lines.size < 4) return null
        val body = lines.drop(3).joinToString("\n")
        val paragraphs = body.split(Regex("\n\\s*\n")).map { it.trim() }.filter { it.isNotEmpty() }
        if (paragraphs.isEmpty()) return null
        return MorningText(
            kicker = "Short story · about ${entry.minutes} min",
            title = lines[0].trim(),
            byline = lines[1].trim(),
            source = lines[2].trim(),
            paragraphs = paragraphs,
        )
    }

    /** The first sentence (or first line) of a story, for the card teaser. */
    fun teaser(text: MorningText): String {
        val first = text.paragraphs.firstOrNull { !morningIsHeading(it) } ?: return ""
        val match = Regex("^.{20,220}?[.!?](?:[\"”’'])?(?=\\s|$)").find(first)
        val sentence = match?.value ?: first
        return if (sentence.length > 220) sentence.take(217).trimEnd() + "…" else sentence
    }

    /** The opening ~[maxWords] words of today's story, for Quick Read. Call off the main thread. */
    fun quickOpening(context: Context, maxWords: Int): MorningText? {
        val stories = loadIndex(context)
        val entry = today(context, stories) ?: return null
        val full = loadText(context, entry) ?: return null
        val chosen = ArrayList<String>()
        var count = 0
        for (p in full.paragraphs) {
            chosen.add(p)
            count += morningWordCount(p)
            if (count >= maxWords) break
        }
        val more = chosen.size < full.paragraphs.size
        if (more) chosen.add("… the story continues in \"A story for today\".")
        return MorningText(
            kicker = "Three minutes of reading",
            title = full.title,
            byline = full.byline,
            source = full.source,
            paragraphs = chosen,
        )
    }
}

/** Short Story a Day card: title, author, "about 11 min", the first line as a teaser; opens the full story. */
@Composable
fun ShortStoryCard(
    palette: ThemePalette,
    calmMotion: Boolean,
    onReadingLogged: (Int, Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var entry by remember { mutableStateOf<StoryEntry?>(null) }
    var text by remember { mutableStateOf<MorningText?>(null) }
    var loadFailed by remember { mutableStateOf(false) }
    // v3.5: an open story stays open if Android recreates the screen.
    var reading by rememberSaveable { mutableStateOf(false) }
    var readToday by remember { mutableStateOf(false) }
    var openCount by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        val result = withContext(Dispatchers.IO) {
            try {
                val stories = StoryLibrary.loadIndex(context)
                val today = StoryLibrary.today(context, stories)
                if (today == null) null else Pair(today, StoryLibrary.loadText(context, today))
            } catch (_: Exception) {
                null
            }
        }
        val loadedText = result?.second
        if (result == null || loadedText == null) {
            loadFailed = true
        } else {
            entry = result.first
            text = loadedText
            readToday = StoryLibrary.isRead(context, result.first)
        }
    }

    val cardModifier = if (calmMotion) modifier else modifier.animateContentSize()
    MorningCardShell(palette, "A story for today", cardModifier) {
        val e = entry
        val t = text
        if (e == null || t == null) {
            Text(
                text = if (loadFailed) "Today's story could not be opened." else "Opening the library…",
                color = palette.secondaryText,
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                fontSize = 15.sp
            )
        } else {
            Text(
                text = e.title,
                color = palette.primaryText,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 22.sp,
                lineHeight = 27.sp
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "${e.author} · about ${e.minutes} min",
                color = palette.secondaryText,
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                fontSize = 14.sp
            )
            val teaser = remember(t) { StoryLibrary.teaser(t) }
            if (teaser.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = teaser,
                    color = palette.primaryText.copy(alpha = 0.86f),
                    fontFamily = FontFamily.Serif,
                    fontStyle = FontStyle.Italic,
                    fontSize = 15.sp,
                    lineHeight = 23.sp,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                // v3.5.2: one plain label whether or not it was opened today (no "again").
                MorningButton(palette, if (readToday) "Open the story" else "Read the story") {
                    openCount += 1
                    reading = true
                }
                if (readToday) {
                    Text(
                        text = "Read today ✓",
                        color = palette.accentGold,
                        fontFamily = FontFamily.Serif,
                        fontSize = 13.sp
                    )
                }
            }
        }
    }

    val e = entry
    val t = text
    if (reading && e != null && t != null) {
        key(openCount) {
            MorningReader(
                palette = palette,
                text = t,
                onClose = { reading = false },
                onReadingLogged = { words, ms ->
                    StoryLibrary.markRead(context, e)
                    readToday = true
                    onReadingLogged(words, ms)
                },
                onReachedEnd = {
                    StoryLibrary.markRead(context, e)
                    readToday = true
                }
            )
        }
    }
}
