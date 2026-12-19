package com.pageswipe.app

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties

// ---------------------------------------------------------------------------
// Quote of the Open: one famous-book quote per app open, never repeated until
// every quote in BookQuoteLibrary has been shown once.
// ---------------------------------------------------------------------------

object QuoteOfTheOpen {
    private const val PREFS = "pageswipe_quotes"
    private const val KEY_SEED = "seed"
    private const val KEY_POS = "pos"
    private const val KEY_SIZE = "size"
    private const val KEY_SHOWN = "shown"
    private const val KEY_LAST = "last_hash"
    private const val KEY_CURRENT = "current_hash"
    private const val MAX_SHOWN_HASHES = 4000

    /** Stable identity of a quote across library versions (text + author). */
    fun quoteHash(q: BookQuote): Int = q.text.trim().hashCode() * 31 + q.author.trim().hashCode()

    /** Deterministic shuffle of 0 until [n] with java.util.Random([seed]). */
    fun shuffledOrder(n: Int, seed: Long): IntArray {
        val order = IntArray(n) { it }
        val rng = java.util.Random(seed)
        for (i in n - 1 downTo 1) {
            val j = rng.nextInt(i + 1)
            val t = order[i]
            order[i] = order[j]
            order[j] = t
        }
        return order
    }

    private fun newSeed(previous: Long): Long {
        var s = System.nanoTime() xor (System.currentTimeMillis() shl 21)
        if (s == 0L || s == previous) s += 7919L
        return s
    }

    private fun parseShown(raw: String?): HashSet<Int> {
        val out = HashSet<Int>()
        if (raw.isNullOrBlank()) return out
        raw.split(',').forEach { part -> part.trim().toIntOrNull()?.let { out.add(it) } }
        return out
    }

    /**
     * Advances to the next quote. Call ONCE per app open (MainActivity.onCreate with a null
     * savedInstanceState). Returns null when the library is empty.
     */
    fun advance(context: Context): BookQuote? = runCatching { advanceInternal(context) }.getOrNull()

    // v3.5.2: the app open, the Morning Edition alarm and the lock-screen alarm can each advance the order (on
    // different threads); one at a time, so two of them never pick the same slot or lose a "shown" entry.
    private val lock = Any()

    private fun advanceInternal(context: Context): BookQuote? = synchronized(lock) { advanceLocked(context) }

    private fun advanceLocked(context: Context): BookQuote? {
        val all = BookQuoteLibrary.all
        if (all.isEmpty()) return null
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        var seed = prefs.getLong(KEY_SEED, 0L)
        var pos = prefs.getInt(KEY_POS, 0)
        val storedSize = prefs.getInt(KEY_SIZE, -1)
        val shown = parseShown(prefs.getString(KEY_SHOWN, null))
        val hasLast = prefs.contains(KEY_LAST)
        val lastHash = prefs.getInt(KEY_LAST, 0)

        if (seed == 0L) {
            seed = newSeed(0L)
            pos = 0
        }
        if (storedSize != all.size) {
            // The library grew or shrank: the old order no longer maps to these indices. Reshuffle,
            // but keep the shown set so every unseen quote comes before any repeat.
            seed = newSeed(seed)
            pos = 0
        }
        val hashes = IntArray(all.size) { quoteHash(all[it]) }
        var order = shuffledOrder(all.size, seed)
        if (pos !in 0..order.size) pos = 0

        var pickedSlot = -1
        for (slot in pos until order.size) {
            if (hashes[order[slot]] !in shown) {
                pickedSlot = slot
                break
            }
        }
        if (pickedSlot < 0) {
            for (slot in 0 until pos.coerceAtMost(order.size)) {
                if (hashes[order[slot]] !in shown) {
                    pickedSlot = slot
                    break
                }
            }
        }
        if (pickedSlot < 0) {
            // Every quote has been shown: start a new cycle with a fresh shuffle whose first quote
            // differs from the last one shown.
            shown.clear()
            var attempts = 0
            do {
                seed = newSeed(seed + attempts)
                order = shuffledOrder(all.size, seed)
                attempts++
            } while (all.size > 1 && hasLast && hashes[order[0]] == lastHash && attempts < 32)
            pickedSlot = 0
            if (all.size > 1 && hasLast && hashes[order[0]] == lastHash) pickedSlot = 1
        }

        val index = order[pickedSlot]
        val quote = all[index]
        val hash = hashes[index]
        shown.add(hash)
        if (shown.size > MAX_SHOWN_HASHES) shown.clear()

        prefs.edit()
            .putLong(KEY_SEED, seed)
            .putInt(KEY_POS, pickedSlot + 1)
            .putInt(KEY_SIZE, all.size)
            .putString(KEY_SHOWN, shown.joinToString(","))
            .putInt(KEY_LAST, hash)
            .putInt(KEY_CURRENT, hash)
            .apply()
        return quote
    }

    /** The quote chosen for the current open (used after rotation / process restore). */
    fun current(context: Context): BookQuote? = runCatching {
        val all = BookQuoteLibrary.all
        if (all.isEmpty()) return@runCatching null
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.contains(KEY_CURRENT)) return@runCatching advanceInternal(context)
        val wanted = prefs.getInt(KEY_CURRENT, 0)
        all.firstOrNull { quoteHash(it) == wanted } ?: advanceInternal(context)
    }.getOrNull()
}

fun formatQuoteYear(year: Int): String = when {
    year < 0 -> "${-year} BC"
    year == 0 -> ""
    else -> year.toString()
}

fun quoteAttribution(q: BookQuote, withYear: Boolean): String {
    val y = formatQuoteYear(q.year)
    return if (withYear && y.isNotEmpty()) "— ${q.author}, ${q.book} ($y)" else "— ${q.author}, ${q.book}"
}

fun shareBookQuote(context: Context, q: BookQuote) {
    runCatching {
        val body = "“${q.text.trim()}”\n${quoteAttribution(q, withYear = true)}"
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, body)
        }
        context.startActivity(Intent.createChooser(intent, "Share this quote"))
    }
}

// ---------------------------------------------------------------------------
// Quote UI
// ---------------------------------------------------------------------------

/** Phone: a quiet serif line near the top of For You. Two lines collapsed; tap to open the card. */
@Composable
fun QuoteOfTheOpenLine(
    quote: BookQuote,
    palette: ThemePalette,
    onExpand: () -> Unit,
    onHide: () -> Unit,
    modifier: Modifier = Modifier
) {
    val text = remember(quote, palette) {
        buildAnnotatedString {
            withStyle(SpanStyle(fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic, color = palette.primaryText.copy(alpha = 0.9f))) {
                append("“")
                append(quote.text.trim())
                append("”")
            }
            withStyle(SpanStyle(fontSize = 10.sp, color = palette.secondaryText)) {
                append("  ")
                append(quoteAttribution(quote, withYear = false))
            }
        }
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClickLabel = "Open the quote", onClick = onExpand)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(1.5.dp)
                .fillMaxHeight()
                .padding(vertical = 2.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(palette.accentGold.copy(alpha = 0.1f), palette.accentGold, palette.accentGold.copy(alpha = 0.1f))
                    )
                )
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(50))
                .clickable(role = Role.Button, onClickLabel = "Hide the quote for now", onClick = onHide),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Rounded.Close,
                contentDescription = "Hide quote",
                tint = palette.secondaryText.copy(alpha = 0.8f),
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

/** Unfolded footer: the quote replaces the old music corner. */
@Composable
fun QuoteFooterBlock(
    quote: BookQuote?,
    palette: ThemePalette,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (quote == null) {
        Row(modifier = modifier.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
            RingMark(palette = palette, active = false)
            Spacer(Modifier.width(10.dp))
            Column {
                Text("The reading room", fontSize = 12.sp, color = palette.primaryText, maxLines = 1)
                Text("QUIET PAGES", fontSize = 9.sp, letterSpacing = 1.5.sp, color = palette.accentGold, maxLines = 1)
            }
        }
        return
    }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClickLabel = "Open the quote", onClick = onExpand)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            "“${quote.text.trim()}”",
            fontFamily = FontFamily.Serif,
            fontStyle = FontStyle.Italic,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            color = palette.primaryText.copy(alpha = 0.92f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            quoteAttribution(quote, withYear = false),
            fontSize = 9.sp,
            letterSpacing = 0.5.sp,
            color = palette.secondaryText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** The expanded quote: an elegant paper card with Share. */
@Composable
fun QuoteCardDialog(quote: BookQuote, palette: ThemePalette, onDismiss: () -> Unit) {
    val context = LocalContext.current
    FoldSafeDialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClickLabel = "Close the quote",
                    onClick = onDismiss
                ),
            contentAlignment = Alignment.Center
        ) {
            // v2.6: hand-torn deckled paper edges and fine grain.
            val shape: Shape = remember { DeckledEdgeShape(seed = 23, depth = 2.5.dp, step = 5.dp) }
            val paperTop = lerp(palette.elevatedSurface, palette.accentGold, if (palette.isDarkTheme) 0.08f else 0.05f)
            // v3.4: a phone held sideways: a wider, shorter card (it still scrolls if the quote is long).
            val short = LocalScreenShape.current.isShortLandscape
            Column(
                modifier = Modifier
                    .padding(horizontal = 22.dp, vertical = if (short) 10.dp else 22.dp)
                    .widthIn(max = if (short) 640.dp else 520.dp)
                    .fillMaxWidth()
                    .heightIn(max = 620.dp)
                    .shadow(24.dp, shape)
                    .clip(shape)
                    .background(Brush.verticalGradient(listOf(paperTop, palette.elevatedSurface)))
                    .paperGrain(true, alpha = if (palette.isDarkTheme) 0.22f else 0.32f)
                    .border(1.dp, palette.hairline(0.55f), shape)
                    // Swallow taps on the card so only the backdrop closes it.
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 26.dp, vertical = if (short) 16.dp else 24.dp),
                verticalArrangement = Arrangement.spacedBy(if (short) 10.dp else 14.dp)
            ) {
                SectionLabel("Quote of the open", palette)
                Text(
                    "“",
                    fontFamily = FontFamily.Serif,
                    fontSize = 54.sp,
                    lineHeight = 40.sp,
                    color = palette.accentGold.copy(alpha = 0.8f)
                )
                Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                    Box(
                        modifier = Modifier
                            .width(2.dp)
                            .fillMaxHeight()
                            .background(palette.accentGold.copy(alpha = 0.75f))
                    )
                    Spacer(Modifier.width(14.dp))
                    Text(
                        quote.text.trim(),
                        fontFamily = FontFamily.Serif,
                        fontStyle = FontStyle.Italic,
                        fontSize = 20.sp,
                        lineHeight = 29.sp,
                        color = palette.primaryText
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        "— ${quote.author}",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.primaryText.copy(alpha = 0.92f)
                    )
                    val year = formatQuoteYear(quote.year)
                    Text(
                        if (year.isNotEmpty()) "${quote.book} · $year" else quote.book,
                        fontFamily = FontFamily.Serif,
                        fontStyle = FontStyle.Italic,
                        fontSize = 13.sp,
                        color = palette.secondaryText
                    )
                }
                Text(
                    "A new quote greets you each time you open Leafwhirl — none repeats until you've seen them all.",
                    fontSize = 10.sp,
                    lineHeight = 14.sp,
                    color = palette.secondaryText.copy(alpha = 0.85f),
                    textAlign = TextAlign.Start
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlineButton(
                        text = "Close",
                        onClick = onDismiss,
                        palette = palette,
                        icon = Icons.Rounded.Close,
                        modifier = Modifier.weight(1f),
                        height = 48.dp,
                        fontSize = 12
                    )
                    GoldButton(
                        text = "Share",
                        onClick = { shareBookQuote(context, quote) },
                        palette = palette,
                        icon = Icons.Rounded.Share,
                        modifier = Modifier.weight(1f),
                        height = 48.dp,
                        fontSize = 12
                    )
                }
            }
        }
    }
}
