package com.pageswipe.app

import android.content.Context
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal class PharmacyPassage(
    val source: String,
    val author: String,
    val translator: String,
    val passage: String,
    val words: Int,
)

internal class PharmacyBook(val title: String, val author: String, val why: String)

internal class PharmacyFeeling(
    val key: String,
    val label: String,
    val passages: List<PharmacyPassage>,
    val later: List<PharmacyBook>,
)

/** Book Pharmacy: verified public-domain passages per feeling (assets/pharmacy/pharmacy.json). */
internal object PharmacyLibrary {
    private val ORDER = listOf(
        "anxious", "overwhelmed", "sleepless", "lonely", "heartbroken",
        "grieving", "angry", "unmotivated", "stuck", "restless",
    )
    private const val KEY_RECENT = "pharm_recent"
    private const val RECENT_LIMIT = 8

    @Volatile
    private var cached: List<PharmacyFeeling>? = null

    /** Reads the bundled JSON; call off the main thread. */
    fun load(context: Context): List<PharmacyFeeling> {
        cached?.let { return it }
        val raw = morningReadAsset(context, "pharmacy/pharmacy.json") ?: return emptyList()
        val result = ArrayList<PharmacyFeeling>()
        try {
            val root = JSONObject(raw)
            val keys = ArrayList<String>()
            for (k in ORDER) if (root.has(k)) keys.add(k)
            val iter = root.keys()
            while (iter.hasNext()) {
                val k = iter.next()
                if (k !in keys) keys.add(k)
            }
            for (k in keys) {
                val o = root.optJSONObject(k) ?: continue
                val passages = ArrayList<PharmacyPassage>()
                val pArr = o.optJSONArray("passages")
                if (pArr != null) {
                    for (i in 0 until pArr.length()) {
                        val p = pArr.optJSONObject(i) ?: continue
                        val text = p.optString("passage")
                        if (text.isBlank()) continue
                        passages.add(
                            PharmacyPassage(
                                source = p.optString("source"),
                                author = p.optString("author"),
                                translator = p.optString("translator"),
                                passage = text,
                                words = p.optInt("words", morningWordCount(text)),
                            )
                        )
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
                if (passages.isNotEmpty()) {
                    result.add(PharmacyFeeling(k, o.optString("label", k), passages, later))
                }
            }
        } catch (_: Exception) {
            return emptyList()
        }
        cached = result
        return result
    }

    private fun seenKey(feeling: PharmacyFeeling) = "pharm_seen_" + feeling.key
    private fun lastKey(feeling: PharmacyFeeling) = "pharm_last_" + feeling.key
    private fun laterKey(feeling: PharmacyFeeling) = "pharm_later_" + feeling.key

    /** Picks the next passage for a feeling (no repeat until all were shown) and records it as shown. */
    fun nextPassage(context: Context, feeling: PharmacyFeeling): Int {
        val prefs = morningPrefs(context)
        val n = feeling.passages.size
        if (n <= 1) {
            noteRecent(context, feeling, 0)
            return 0
        }
        val seen = HashSet<String>(prefs.getStringSet(seenKey(feeling), null) ?: emptySet())
        var unseen = (0 until n).filter { it.toString() !in seen }
        if (unseen.isEmpty()) {
            seen.clear()
            val last = prefs.getInt(lastKey(feeling), -1)
            unseen = (0 until n).filter { it != last }
        }
        val choice = unseen[kotlin.random.Random.nextInt(unseen.size)]
        seen.add(choice.toString())
        prefs.edit()
            .putStringSet(seenKey(feeling), seen)
            .putInt(lastKey(feeling), choice)
            .apply()
        noteRecent(context, feeling, choice)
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

    private fun noteRecent(context: Context, feeling: PharmacyFeeling, index: Int) {
        val prefs = morningPrefs(context)
        val tag = feeling.key + ":" + index
        val recent = (prefs.getString(KEY_RECENT, "") ?: "").split(",").filter { it.isNotBlank() && it != tag }
        val updated = (recent + tag).takeLast(RECENT_LIMIT)
        prefs.edit().putString(KEY_RECENT, updated.joinToString(",")).apply()
    }

    fun toText(feeling: PharmacyFeeling, passage: PharmacyPassage, kicker: String? = null): MorningText {
        val by = if (passage.translator.isNotBlank()) "${passage.author} · translated by ${passage.translator}" else passage.author
        return MorningText(
            kicker = kicker ?: ("Book Pharmacy · " + feeling.label),
            title = passage.source,
            byline = by,
            source = "",
            paragraphs = passage.passage.split(Regex("\n\\s*\n")).map { it.trim() }.filter { it.isNotEmpty() },
        )
    }

    /** A random passage not shown recently, for Quick Read; null when nothing is available. Off the main thread. */
    fun quickPassage(context: Context): MorningText? {
        val feelings = load(context)
        if (feelings.isEmpty()) return null
        val recent = (morningPrefs(context).getString(KEY_RECENT, "") ?: "").split(",").toSet()
        val pool = ArrayList<Pair<PharmacyFeeling, Int>>()
        for (f in feelings) for (i in f.passages.indices) if ((f.key + ":" + i) !in recent) pool.add(Pair(f, i))
        if (pool.isEmpty()) return null
        val pick = pool[kotlin.random.Random.nextInt(pool.size)]
        noteRecent(context, pick.first, pick.second)
        return toText(pick.first, pick.first.passages[pick.second], "Three minutes of reading")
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

/** Book Pharmacy card: "How are you feeling?" chips; each opens a two-minute passage and a book for later. */
@Composable
fun BookPharmacyCard(
    palette: ThemePalette,
    onReadingLogged: (Int, Long) -> Unit,
    onSaveForLater: (String, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val view = LocalView.current
    var feelings by remember { mutableStateOf<List<PharmacyFeeling>>(emptyList()) }
    var loadFailed by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf<PharmacyFeeling?>(null) }
    var passageIndex by remember { mutableIntStateOf(0) }
    var laterBook by remember { mutableStateOf<PharmacyBook?>(null) }
    var openCount by remember { mutableIntStateOf(0) }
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

    fun openFeeling(feeling: PharmacyFeeling) {
        passageIndex = PharmacyLibrary.nextPassage(context, feeling)
        laterBook = PharmacyLibrary.nextLater(context, feeling)
        open = feeling
        openCount += 1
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
            text = "Two minutes of words that have helped readers for centuries, and a book for later.",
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
    if (feeling != null && passageIndex in feeling.passages.indices) {
        val passage = feeling.passages[passageIndex]
        val book = laterBook
        key(openCount) {
            MorningReader(
                palette = palette,
                text = PharmacyLibrary.toText(feeling, passage),
                onClose = { open = null },
                onReadingLogged = onReadingLogged,
                footer = { finish ->
                    Column(Modifier.fillMaxWidth()) {
                        if (book != null) {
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
                                fontSize = 19.sp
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
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (book != null) {
                                val saved = book.title in savedTitles
                                MorningButton(palette, if (saved) "Saved ✓" else "Save for later", filled = !saved) {
                                    if (!saved) {
                                        onSaveForLater(book.title, book.author)
                                        savedTitles = savedTitles + book.title
                                    }
                                }
                            }
                            if (feeling.passages.size > 1) {
                                MorningButton(palette, "Another passage", filled = false) {
                                    finish()
                                    openFeeling(feeling)
                                }
                            }
                        }
                    }
                }
            )
        }
    }
}
