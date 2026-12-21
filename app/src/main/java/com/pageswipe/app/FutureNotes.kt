package com.pageswipe.app

import android.content.Context
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.random.Random

// ---------------------------------------------------------------------------------------------------------------
// v3.6.4 "A note to future you". At the end of a Book Pharmacy story the reader may leave one line for later. Pip
// keeps it and, at a random moment 21 to 60 days on, brings it back on an evening open (after 17:00, at most one a
// day, never over another popup, the tour or his question): "You wrote this on <date>:" + the note + the story.
// "Keep it" files it under "Notes from you" (Settings › Pip's letters); "Let it go" deletes it. Offered at most once
// per story; after three "Not now" in a row, only every few days. A note written on a heavy feeling comes back with a
// neutral line that names nothing. Notes live in their own file (filesDir/future_notes.json); the offer pacing in
// SharedPreferences ("leafwhirl_future_notes"). FutureNoteRules is pure Kotlin (unit-tested on the JVM).
// ---------------------------------------------------------------------------------------------------------------

/** One note. [returnedDay]: the epoch day Pip brought it back (-1 = still on its way). */
internal class FutureNote(
    val id: String,
    val feeling: String,
    val title: String,
    val writtenAt: Long,
    val writtenDay: Long,
    val dueDay: Long,
    val text: String,
    val returnedDay: Long = -1L,
) {
    fun returnedOn(day: Long): FutureNote = FutureNote(id, feeling, title, writtenAt, writtenDay, dueDay, text, day)
}

/** The pacing and wording rules (no Android types). */
internal object FutureNoteRules {
    const val MAX_CHARS = 140
    const val MIN_DAYS = 21
    const val MAX_DAYS = 60
    const val EVENING_HOUR = 17
    const val NOT_NOW_LIMIT = 3
    const val QUIET_DAYS = 4

    private val DAYS = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")

    /** A random day 21 to 60 days (both included) after [writtenDay]. */
    fun dueDay(writtenDay: Long, random: Random): Long =
        writtenDay + MIN_DAYS + random.nextInt(MAX_DAYS - MIN_DAYS + 1)

    /**
     * Whether to offer a note after story [storyId]: never twice for one story; after [NOT_NOW_LIMIT] "Not now" in a
     * row, only when the last offer was at least [QUIET_DAYS] days ago.
     */
    fun shouldOffer(storyId: String, offered: Collection<String>, notNowStreak: Int, lastOfferDay: Long, today: Long): Boolean {
        if (storyId.isBlank() || storyId in offered) return false
        if (notNowStreak >= NOT_NOW_LIMIT && lastOfferDay >= 0L && today - lastOfferDay < QUIET_DAYS) return false
        return true
    }

    /** A note may come back on an evening open, at most one a day. */
    fun canReturn(hour: Int, today: Long, lastReturnDay: Long): Boolean = hour >= EVENING_HOUR && today != lastReturnDay

    /** The note to bring back [today]: the longest-due one still on its way, or null. */
    fun pickDue(notes: List<FutureNote>, today: Long): FutureNote? =
        notes.filter { it.returnedDay < 0L && it.dueDay <= today }.minByOrNull { it.dueDay }

    /** One line, no line breaks, at most [MAX_CHARS] characters. */
    fun clean(raw: String): String =
        raw.replace(Regex("\\s+"), " ").trim().take(MAX_CHARS).trim()

    /** "Tuesday, 3 March" (with the year when it is not [todayEpochDay]'s year). */
    fun dateInWords(epochDay: Long, todayEpochDay: Long): String {
        val d = LocalDate.ofEpochDay(epochDay)
        val t = LocalDate.ofEpochDay(todayEpochDay)
        val base = "${DAYS[d.dayOfWeek.value - 1]}, ${d.dayOfMonth} ${PipLetterCalendar.MONTHS[d.monthValue - 1]}"
        return if (d.year != t.year) "$base ${d.year}" else base
    }

    /**
     * The line above a returning note. Only a note left after a good-day story says when it was written; any other
     * feeling (or an unknown one) gets a neutral line that labels nothing.
     */
    fun introLine(feelingKey: String, writtenDay: Long, today: Long): String =
        if (PharmacyGuide.isGoodDay(feelingKey)) "You wrote this on ${dateInWords(writtenDay, today)}:" else "A note you left for yourself:"
}

/** The notes file and the offer pacing. Every call is small; call off the main thread. */
internal object FutureNotes {
    private const val FILE = "future_notes.json"
    private const val PREFS = "leafwhirl_future_notes"
    private const val KEY_OFFERED = "offered_ids"
    private const val KEY_NOT_NOW = "not_now_streak"
    private const val KEY_LAST_OFFER_DAY = "last_offer_day"
    private const val KEY_LAST_RETURN_DAY = "last_return_day"
    private const val KEY_LET_GO = "let_go_ids"
    private const val OFFERED_CAP = 300
    private const val LET_GO_CAP = 400
    private const val MAX_NOTES = 400

    private val lock = Any()

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun file(context: Context) = File(context.applicationContext.filesDir, FILE)

    private fun today(): Long = LocalDate.now().toEpochDay()

    private fun offeredIds(context: Context): ArrayList<String> {
        val out = ArrayList<String>()
        val raw = prefs(context).getString(KEY_OFFERED, null) ?: return out
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val id = arr.optString(i)
                if (id.isNotBlank()) out.add(id)
            }
        } catch (_: Exception) {
        }
        return out
    }

    fun shouldOffer(context: Context, storyId: String): Boolean = runCatching {
        val p = prefs(context)
        FutureNoteRules.shouldOffer(
            storyId,
            offeredIds(context),
            p.getInt(KEY_NOT_NOW, 0),
            p.getLong(KEY_LAST_OFFER_DAY, -1L),
            today()
        )
    }.getOrDefault(false)

    /** The offer was shown for [storyId]: never again for that story. */
    fun markOffered(context: Context, storyId: String) {
        runCatching {
            synchronized(lock) {
                val ids = offeredIds(context)
                ids.remove(storyId)
                ids.add(storyId)
                while (ids.size > OFFERED_CAP) ids.removeAt(0)
                val arr = JSONArray()
                for (id in ids) arr.put(id)
                prefs(context).edit()
                    .putString(KEY_OFFERED, arr.toString())
                    .putLong(KEY_LAST_OFFER_DAY, today())
                    .apply()
            }
        }
    }

    fun notNow(context: Context) {
        runCatching {
            synchronized(lock) {
                val p = prefs(context)
                p.edit().putInt(KEY_NOT_NOW, (p.getInt(KEY_NOT_NOW, 0) + 1).coerceAtMost(1000)).apply()
            }
        }
    }

    /** Keeps a note (blank text: nothing kept, null). Its return day is a secret, 21 to 60 days on. */
    fun save(context: Context, feelingKey: String, storyTitle: String, text: String, random: Random = Random.Default): FutureNote? {
        val clean = FutureNoteRules.clean(text)
        if (clean.isEmpty()) return null
        return runCatching {
            synchronized(lock) {
                val now = System.currentTimeMillis()
                val day = today()
                val note = FutureNote(
                    id = "note-$now-${random.nextInt(1, Int.MAX_VALUE).toString(36)}",
                    feeling = feelingKey.trim(),
                    title = storyTitle.trim().take(200),
                    writtenAt = now,
                    writtenDay = day,
                    dueDay = FutureNoteRules.dueDay(day, random),
                    text = clean
                )
                val notes = read(context)
                notes.add(note)
                while (notes.size > MAX_NOTES) notes.removeAt(0)
                write(context, notes)
                prefs(context).edit().putInt(KEY_NOT_NOW, 0).apply()
                note
            }
        }.getOrNull()
    }

    /**
     * The note Pip brings back on this open, already marked as returned (so it shows once), or null: before 17:00,
     * one already came back today, or none is due.
     */
    fun takeDue(context: Context, now: LocalDateTime = LocalDateTime.now()): FutureNote? = runCatching {
        synchronized(lock) {
            val day = now.toLocalDate().toEpochDay()
            val p = prefs(context)
            if (!FutureNoteRules.canReturn(now.hour, day, p.getLong(KEY_LAST_RETURN_DAY, -1L))) return@synchronized null
            val notes = read(context)
            val due = FutureNoteRules.pickDue(notes, day) ?: return@synchronized null
            val back = due.returnedOn(day)
            val i = notes.indexOfFirst { it.id == due.id }
            if (i >= 0) notes[i] = back
            write(context, notes)
            p.edit().putLong(KEY_LAST_RETURN_DAY, day).apply()
            back
        }
    }.getOrNull()

    /** "Notes from you": every note Pip has brought back and that was kept, newest first. */
    fun kept(context: Context): List<FutureNote> = runCatching {
        synchronized(lock) {
            read(context).filter { it.returnedDay >= 0L }.sortedWith(
                compareByDescending<FutureNote> { it.returnedDay }.thenByDescending { it.writtenAt }
            )
        }
    }.getOrDefault(emptyList())

    /** How many notes are still on their way back. */
    fun waitingCount(context: Context): Int = runCatching {
        synchronized(lock) { read(context).count { it.returnedDay < 0L } }
    }.getOrDefault(0)

    /** "Let it go": the note is deleted, and its id remembered so no backup ever brings it back. */
    fun letGo(context: Context, id: String) {
        runCatching {
            synchronized(lock) {
                val notes = read(context)
                if (notes.removeAll { it.id == id }) write(context, notes)
                val gone = letGoIds(context)
                gone.remove(id)
                gone.add(id)
                writeLetGo(context, gone)
            }
        }
    }

    private fun letGoIds(context: Context): LinkedHashSet<String> {
        val out = LinkedHashSet<String>()
        val raw = prefs(context).getString(KEY_LET_GO, null) ?: return out
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val id = arr.optString(i)
                if (id.isNotBlank()) out.add(id)
            }
        } catch (_: Exception) {
        }
        return out
    }

    private fun writeLetGo(context: Context, ids: Collection<String>) {
        val arr = JSONArray()
        for (id in ids.toList().takeLast(LET_GO_CAP)) arr.put(id)
        prefs(context).edit().putString(KEY_LET_GO, arr.toString()).apply()
    }

    // ---- Backups ("futureNotes" in a v3.6.4 backup file) -----------------------------------------------------------

    /**
     * Every note as JSON (the file's own format) plus "letGo" (the ids let go on this phone, so a Merge elsewhere
     * keeps them gone), or null when there is neither.
     */
    fun exportJson(context: Context): String? = runCatching {
        synchronized(lock) {
            val notes = read(context)
            val gone = letGoIds(context)
            if (notes.isEmpty() && gone.isEmpty()) {
                null
            } else {
                val root = toJson(notes)
                if (gone.isNotEmpty()) {
                    val arr = JSONArray()
                    for (id in gone) arr.put(id)
                    root.put("letGo", arr)
                }
                root.toString()
            }
        }
    }.getOrNull()

    /**
     * Joins the notes in [raw] (from [exportJson]) with this phone's, by id. The same id on both sides keeps this
     * phone's copy, or the backup's when [preferIncoming] (Replace everything). Notes this phone lacks are added and
     * notes the backup lacks are kept, so a restore never loses a note. A note let go on either phone is never brought
     * back. True when it parsed.
     */
    fun importJson(context: Context, raw: String?, preferIncoming: Boolean = false): Boolean {
        if (raw.isNullOrBlank()) return false
        return runCatching {
            synchronized(lock) {
                val root = JSONObject(raw)
                val incoming = parse(root)
                val gone = letGoIds(context)
                val goneBefore = gone.size
                root.optJSONArray("letGo")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val id = arr.optString(i)
                        if (id.isNotBlank()) gone.add(id)
                    }
                }
                val notes = read(context)
                var changed = notes.removeAll { it.id in gone }
                val index = HashMap<String, Int>()
                for (i in notes.indices) index[notes[i].id] = i
                for (n in incoming) {
                    if (n.id in gone) continue
                    val at = index[n.id]
                    if (at == null) {
                        index[n.id] = notes.size
                        notes.add(n)
                        changed = true
                    } else if (preferIncoming) {
                        notes[at] = n
                        changed = true
                    }
                }
                if (changed) {
                    notes.sortBy { it.writtenAt }
                    while (notes.size > MAX_NOTES) notes.removeAt(0)
                    write(context, notes)
                }
                if (gone.size != goneBefore) writeLetGo(context, gone)
                true
            }
        }.getOrDefault(false)
    }

    // ---- File ----------------------------------------------------------------------------------------------------

    private fun read(context: Context): ArrayList<FutureNote> {
        val f = file(context)
        if (!f.isFile) return ArrayList()
        return try {
            parse(JSONObject(f.readText()))
        } catch (_: Exception) {
            ArrayList()
        }
    }

    private fun write(context: Context, notes: List<FutureNote>) {
        val f = file(context)
        val tmp = File(f.parentFile, "$FILE.part")
        tmp.writeText(toJson(notes).toString())
        if (!tmp.renameTo(f)) {
            f.writeText(tmp.readText())
            tmp.delete()
        }
    }

    private fun toJson(notes: List<FutureNote>): JSONObject {
        val arr = JSONArray()
        for (n in notes) {
            val o = JSONObject()
            o.put("id", n.id)
            o.put("feeling", n.feeling)
            o.put("title", n.title)
            o.put("written", n.writtenAt)
            o.put("day", n.writtenDay)
            o.put("due", n.dueDay)
            o.put("text", n.text)
            o.put("returned", n.returnedDay)
            arr.put(o)
        }
        val root = JSONObject()
        root.put("v", 1)
        root.put("notes", arr)
        return root
    }

    private fun parse(root: JSONObject): ArrayList<FutureNote> {
        val out = ArrayList<FutureNote>()
        val arr = root.optJSONArray("notes") ?: return out
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id")
            val text = FutureNoteRules.clean(o.optString("text"))
            if (id.isBlank() || text.isEmpty()) continue
            val day = o.optLong("day", -1L)
            if (day < 0L) continue
            out.add(
                FutureNote(
                    id = id,
                    feeling = o.optString("feeling"),
                    title = o.optString("title"),
                    writtenAt = o.optLong("written", 0L),
                    writtenDay = day,
                    dueDay = o.optLong("due", day + FutureNoteRules.MIN_DAYS),
                    text = text,
                    returnedDay = o.optLong("returned", -1L)
                )
            )
        }
        return out
    }
}

// ---- The offer at the end of a story ----------------------------------------------------------------------------

private const val OFFER_HIDDEN = 0
private const val OFFER_SHOWN = 1
private const val OFFER_WRITING = 2
private const val OFFER_SAVED = 3
private const val OFFER_DONE = 4

/**
 * The offer for one story, held by the story reader above its column / open-book switch, so a fold, unfold or turn
 * keeps an open note (and its words) in place.
 */
@Stable
internal class FutureNoteOfferState(val storyId: String) {
    var allowed by mutableStateOf<Boolean?>(null)
    var stage by mutableIntStateOf(OFFER_HIDDEN)
    var draft by mutableStateOf("")
}

@Composable
internal fun rememberFutureNoteOfferState(storyId: String): FutureNoteOfferState {
    val context = LocalContext.current
    val state = remember(storyId) { FutureNoteOfferState(storyId) }
    LaunchedEffect(state) {
        val app = context.applicationContext
        state.allowed = withContext(Dispatchers.IO) { FutureNotes.shouldOffer(app, state.storyId) }
    }
    return state
}

/**
 * "Write a note to future you?" under a story's closing check-in, once the reader has reached the end ([reached]).
 * Write one → a one-line field (140 characters), Save / Not now. Nothing shows when the story was offered before or
 * the reader has been saying "Not now" lately.
 */
@Composable
internal fun FutureNoteOffer(
    palette: ThemePalette,
    state: FutureNoteOfferState,
    feelingKey: String,
    storyTitle: String,
    reached: () -> Boolean,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val latestReached by rememberUpdatedState(reached)
    val atEnd by remember { derivedStateOf { latestReached() } }
    LaunchedEffect(state, atEnd, state.allowed) {
        if (atEnd && state.allowed == true && state.stage == OFFER_HIDDEN) {
            state.stage = OFFER_SHOWN
            val app = context.applicationContext
            val id = state.storyId
            withContext(Dispatchers.IO) { FutureNotes.markOffered(app, id) }
        }
    }
    val stage = state.stage
    if (stage == OFFER_HIDDEN || stage == OFFER_DONE) return

    val plain = LocalTextStyle.current.copy(shadow = null)
    val appear = remember(state) { Animatable(0f) }
    LaunchedEffect(state) {
        appear.animateTo(1f, tween(durationMillis = 420, easing = FastOutSlowInEasing))
    }

    fun notNow() {
        state.stage = OFFER_DONE
        val app = context.applicationContext
        scope.launch { withContext(Dispatchers.IO) { FutureNotes.notNow(app) } }
    }

    fun save() {
        val text = FutureNoteRules.clean(state.draft)
        if (text.isEmpty()) return
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        state.stage = OFFER_SAVED
        val app = context.applicationContext
        val feeling = feelingKey
        val title = storyTitle
        scope.launch { withContext(Dispatchers.IO) { FutureNotes.save(app, feeling, title, text) } }
    }

    val shape = RoundedCornerShape(18.dp)
    Column(
        Modifier
            .padding(top = 26.dp)
            .fillMaxWidth()
            .graphicsLayer { alpha = appear.value }
            .border(1.dp, palette.accentGold.copy(alpha = 0.32f), shape)
            .background(palette.cardSurface.copy(alpha = 0.55f), shape)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        when (stage) {
            OFFER_SHOWN -> {
                Text(
                    "Write a note to future you?",
                    color = palette.primaryText,
                    fontFamily = FontFamily.Serif,
                    fontStyle = FontStyle.Italic,
                    fontSize = 17.sp,
                    textAlign = TextAlign.Center,
                    style = plain,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "One line. Pip will keep it and bring it back one day.",
                    color = palette.secondaryText,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    textAlign = TextAlign.Center,
                    style = plain,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), modifier = Modifier.fillMaxWidth()) {
                    MorningButton(palette, "Write one", filled = true) { state.stage = OFFER_WRITING }
                    MorningButton(palette, "Not now", filled = false) { notNow() }
                }
            }
            OFFER_WRITING -> {
                Text(
                    "A note to future you",
                    color = palette.accentGold,
                    fontFamily = FontFamily.Serif,
                    fontSize = 15.sp,
                    textAlign = TextAlign.Center,
                    style = plain,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = state.draft,
                    onValueChange = { raw -> state.draft = raw.replace('\n', ' ').take(FutureNoteRules.MAX_CHARS) },
                    placeholder = { Text("Something you'd like to remember…", fontSize = 14.sp) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { save() }),
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = palette.primaryText,
                        unfocusedTextColor = palette.primaryText,
                        focusedContainerColor = palette.cardSurface,
                        unfocusedContainerColor = palette.cardSurface,
                        cursorColor = palette.accentGold,
                        focusedBorderColor = palette.accentGold,
                        unfocusedBorderColor = palette.hairline(0.45f),
                        focusedPlaceholderColor = palette.secondaryText,
                        unfocusedPlaceholderColor = palette.secondaryText
                    ),
                    modifier = Modifier
                        .widthIn(max = 520.dp)
                        .fillMaxWidth()
                )
                Text(
                    "${state.draft.length} / ${FutureNoteRules.MAX_CHARS}",
                    color = palette.secondaryText,
                    fontSize = 11.sp,
                    textAlign = TextAlign.End,
                    style = plain,
                    modifier = Modifier
                        .widthIn(max = 520.dp)
                        .fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), modifier = Modifier.fillMaxWidth()) {
                    MorningButton(palette, "Save", filled = true) { save() }
                    MorningButton(palette, "Not now", filled = false) { notNow() }
                }
            }
            else -> {
                Text(
                    "Pip is keeping it safe. One day, it will find its way back to you.",
                    color = palette.secondaryText,
                    fontFamily = FontFamily.Serif,
                    fontStyle = FontStyle.Italic,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    textAlign = TextAlign.Center,
                    style = plain,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

// ---- Pip brings a note back ---------------------------------------------------------------------------------------

/** The returning note on Pip's parchment: the intro line, the note, the story, Keep it / Let it go. */
@Composable
internal fun FutureNoteReturnCard(
    note: FutureNote,
    today: Long,
    onKeep: () -> Unit,
    onLetGo: () -> Unit,
    palette: ThemePalette,
    modifier: Modifier = Modifier,
) {
    BackHandler { onKeep() }
    val plain = LocalTextStyle.current.copy(shadow = null)
    LetterPaperColumn(modifier = modifier) {
        Text(
            "A NOTE FROM YOU",
            color = LetterGold,
            fontFamily = FontFamily.Serif,
            fontSize = 11.sp,
            letterSpacing = 1.8.sp,
            style = plain,
            modifier = Modifier.semantics { heading() }
        )
        Spacer(Modifier.height(10.dp))
        Text(
            FutureNoteRules.introLine(note.feeling, note.writtenDay, today),
            color = LetterInkSoft,
            fontFamily = FontFamily.Serif,
            fontSize = 15.sp,
            lineHeight = 21.sp,
            style = plain
        )
        Spacer(Modifier.height(10.dp))
        Text(
            "“${note.text}”",
            color = LetterInk,
            fontFamily = FontFamily.Serif,
            fontStyle = FontStyle.Italic,
            fontSize = 19.sp,
            lineHeight = 27.sp,
            style = plain
        )
        if (note.title.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(
                "After reading “${note.title}”",
                color = LetterInkSoft,
                fontFamily = FontFamily.Serif,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                style = plain
            )
        }
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            GoldButton(text = "Keep it", onClick = onKeep, palette = palette, modifier = Modifier.weight(1f), height = 48.dp, fontSize = 14)
            OutlineButton(
                text = "Let it go",
                onClick = onLetGo,
                palette = palette,
                modifier = Modifier.weight(1f),
                height = 48.dp,
                fontSize = 14,
                contentColor = LetterInk,
                borderColor = LetterEdge
            )
        }
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text(
                "Kept notes stay in Settings › Pip's letters.",
                color = LetterInkSoft,
                fontSize = 11.sp,
                textAlign = TextAlign.Center,
                style = plain
            )
        }
    }
}
