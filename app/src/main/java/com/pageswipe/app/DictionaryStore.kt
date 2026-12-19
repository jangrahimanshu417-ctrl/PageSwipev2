package com.pageswipe.app

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.text.Html
import android.util.JsonReader
import android.util.JsonToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.zip.GZIPInputStream

/** One meaning: part of speech, short definition, optional example and synonyms. */
internal class DictSense(val pos: String, val def: String, val example: String, val synonyms: List<String>)

/**
 * The meanings found for [word]; [online] when they came from the internet. [source] (v3.1.0) names where:
 * one of the DictionaryStore.SOURCE_* constants, or "" for the offline Wordset dictionary.
 */
internal class DictEntry(val word: String, val senses: List<DictSense>, val online: Boolean, val source: String = "")

/**
 * A lookup outcome: [FOUND] with an entry, [OFFER] to download the dictionary first, [MISSING] with a message
 * (nothing found anywhere), or [NO_NETWORK] (v3.1.0: the internet couldn't be reached, so nothing is known).
 */
internal class DictLookup(val kind: Int, val entry: DictEntry?, val message: String) {
    companion object {
        const val FOUND = 0
        const val OFFER = 1
        const val MISSING = 2
        const val NO_NETWORK = 3
    }
}

/** What the Dictionary row and the meaning card show about the offline dictionary. */
internal data class DictStatus(
    val known: Boolean = false,
    val installed: Boolean = false,
    val words: Int = 0,
    val bytes: Long = 0L,
    val phase: Int = 0,
    val progress: Float = 0f,
    val error: String = "",
) {
    val busy: Boolean get() = phase != IDLE

    companion object {
        const val IDLE = 0
        const val DOWNLOADING = 1
        const val BUILDING = 2
    }
}

private const val DICT_DB_NAME = "pageswipe_dictionary.db"

/** words(word TEXT PRIMARY KEY, data TEXT, src TEXT): compact JSON meanings, src "w" = Wordset, "o" = online cache. */
private class DictionaryDb(context: Context) : SQLiteOpenHelper(context, DICT_DB_NAME, null, 1) {
    init {
        this.setWriteAheadLoggingEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE words (word TEXT PRIMARY KEY, data TEXT NOT NULL, src TEXT NOT NULL)")
        db.execSQL("CREATE TABLE meta (k TEXT PRIMARY KEY, v TEXT)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Version 1 only.
    }
}

private class DictionaryStopped : Exception("stopped")

/** Counts the bytes read so the "Setting up" step can show progress through the downloaded file. */
private class CountingStream(input: InputStream) : FilterInputStream(input) {
    @Volatile
    var count: Long = 0L

    override fun read(): Int {
        val b = super.read()
        if (b >= 0) count += 1
        return b
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        val n = super.read(b, off, len)
        if (n > 0) count += n.toLong()
        return n
    }

    override fun skip(n: Long): Long {
        val s = super.skip(n)
        if (s > 0) count += s
        return s
    }
}

/**
 * v2.9.0 offline dictionary (Wordset, CC BY-SA 4.0) downloaded once into SQLite, plus the free online
 * dictionary (dictionaryapi.dev, Wiktionary data) as a fallback whose answers are cached in the same table.
 * All database and network work must run off the main thread; every entry point is failure-safe.
 */
internal object DictionaryStore {
    const val DOWNLOAD_MB = 8
    const val WORDSET_CREDIT = "Definitions: Wordset Dictionary (CC BY-SA 4.0)"
    const val ONLINE_CREDIT = "Definitions: Wiktionary (CC BY-SA), via dictionaryapi.dev"
    const val WIKTIONARY_CREDIT = "Definitions: Wiktionary (CC BY-SA)"
    const val WIKIPEDIA_CREDIT = "Summary: Wikipedia (CC BY-SA)"

    // v3.1.0: where an online meaning came from (stored with cached senses as "x").
    const val SOURCE_DICTAPI = "dictapi"
    const val SOURCE_WIKTIONARY = "wiktionary"
    const val SOURCE_WIKIPEDIA = "wikipedia"

    private const val GZ_URL = "https://raw.githubusercontent.com/wordset/wordset-dictionary/master/allwords_wordset.json.gz"
    private const val LETTER_BASE = "https://raw.githubusercontent.com/wordset/wordset-dictionary/master/data/"
    private const val ONLINE_BASE = "https://api.dictionaryapi.dev/api/v2/entries/en/"
    private const val WIKTIONARY_BASE = "https://en.wiktionary.org/api/rest_v1/page/definition/"
    private const val WIKIPEDIA_BASE = "https://en.wikipedia.org/api/rest_v1/page/summary/"
    private const val ONLINE_TIMEOUT_MS = 6_000
    private const val ONLINE_MEMORY_MAX = 120
    private const val USER_AGENT = "Leafwhirl/3.1 (Android; word lookup; https://jangrahimanshu417-ctrl.github.io/PageSwipev2/)"
    private const val SRC_WORDSET = "w"
    private const val SRC_ONLINE = "o"
    private const val PREFS = "pageswipe_dictionary"
    private const val KEY_DECLINED = "offer_declined"
    private const val MIN_WORDS = 50_000
    private const val BATCH = 2000
    private const val MAX_SENSES = 40
    private val LETTER_FILES: List<String> = ('a'..'z').map { it.toString() } + "misc"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()

    @Volatile
    private var helper: DictionaryDb? = null

    @Volatile
    private var installJob: Job? = null

    /** v3.5.2: the running [remove], if any (it holds [installJob] while it deletes). */
    @Volatile
    private var removalJob: Job? = null

    private val mutableStatus = MutableStateFlow(DictStatus())
    val status: StateFlow<DictStatus> = mutableStatus

    private fun db(context: Context): SQLiteDatabase {
        val h = helper ?: synchronized(lock) {
            helper ?: DictionaryDb(context.applicationContext).also { helper = it }
        }
        return h.writableDatabase
    }

    private fun meta(db: SQLiteDatabase, key: String): String? =
        db.rawQuery("SELECT v FROM meta WHERE k = ?", arrayOf(key)).use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }

    private fun setMeta(db: SQLiteDatabase, key: String, value: String) {
        val values = ContentValues(2)
        values.put("k", key)
        values.put("v", value)
        db.insertWithOnConflict("meta", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    private fun dbBytes(context: Context): Long = runCatching {
        val f = context.getDatabasePath(DICT_DB_NAME)
        f.length() + File(f.path + "-wal").length()
    }.getOrDefault(0L)

    /** Re-reads installed / words / size into [status]. Call off the main thread. */
    fun refresh(context: Context) {
        runCatching {
            val d = db(context)
            val installed = meta(d, "wordset") == "1"
            val words = meta(d, "wordset_words")?.toIntOrNull() ?: 0
            val bytes = dbBytes(context)
            mutableStatus.value = mutableStatus.value.copy(known = true, installed = installed, words = words, bytes = bytes)
        }
    }

    fun isInstalled(context: Context): Boolean = runCatching { meta(db(context), "wordset") == "1" }.getOrDefault(false)

    fun offerDeclined(context: Context): Boolean = runCatching {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_DECLINED, false)
    }.getOrDefault(false)

    fun setOfferDeclined(context: Context) {
        runCatching {
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_DECLINED, true).apply()
        }
    }

    // -----------------------------------------------------------------------------------------------
    // Lookup
    // -----------------------------------------------------------------------------------------------

    /**
     * Blocking lookup (call on Dispatchers.IO): [lookupOffline] first, then (v3.1.0) the online chain
     * [lookupOnline]. Kept for callers that want one answer.
     */
    fun lookup(context: Context, word: String, part: String, forceOnline: Boolean): DictLookup =
        lookupOffline(context, word, part, forceOnline) ?: lookupOnline(context, word, part, save = true)

    /**
     * v3.1.0, blocking (Dispatchers.IO): the offline table (exact word, then base forms). Returns FOUND, the
     * download OFFER when nothing is installed and the reader hasn't chosen "online", MISSING when the press held
     * no word, or null when the word should be searched online.
     */
    fun lookupOffline(context: Context, word: String, part: String, forceOnline: Boolean): DictLookup? {
        val candidates = DictionaryWords.lookupCandidates(word, part)
        if (candidates.isEmpty()) return DictLookup(DictLookup.MISSING, null, "No meaning found.")
        val installed = isInstalled(context)
        val local = runCatching { findLocal(context, candidates, installed) }.getOrNull()
        if (local != null) return DictLookup(DictLookup.FOUND, local, "")
        val job = installJob
        // v3.5.2: a running removal also holds installJob; it is not an install.
        val installing = job != null && job.isActive && job !== removalJob
        if (!installed && !installing && !forceOnline && !offerDeclined(context)) {
            return DictLookup(DictLookup.OFFER, null, "")
        }
        return null
    }

    /**
     * v3.1.0, blocking (Dispatchers.IO): searches online, in order dictionaryapi.dev, the Wiktionary REST
     * definitions (English only) and a Wikipedia page summary (names, places, terms). FOUND carries the source;
     * NO_NETWORK when no source could be reached at all; MISSING when the sources answered but none knew the word.
     * Answers are kept in memory for the session; with [save] dictionary meanings are also cached in the table.
     */
    fun lookupOnline(context: Context, word: String, part: String, save: Boolean): DictLookup {
        val candidates = DictionaryWords.lookupCandidates(word, part)
        val shown = DictionaryWords.normalize(word)
        if (candidates.isEmpty()) return DictLookup(DictLookup.MISSING, null, "No meaning found.")
        val memoryKey = candidates.first()
        val remembered = memoryGet(memoryKey)
        if (remembered != null) return DictLookup(DictLookup.FOUND, remembered, "")
        val tries = OnlineTries()

        val dict = trySource(tries, candidates.take(3)) { fetchOnline(it) }
        if (dict != null) {
            if (save) runCatching { putOnline(context, dict.first, dict.second) }
            val list = decode(dict.second)
            if (list.isNotEmpty()) return rememberOnline(memoryKey, DictEntry(dict.first, list, true, SOURCE_DICTAPI))
        }
        if (!tries.offline) {
            val wikt = trySource(tries, candidates.take(2)) { fetchWiktionary(it) }
            if (wikt != null) {
                if (save) runCatching { putOnline(context, wikt.first, wikt.second) }
                val list = decode(wikt.second)
                if (list.isNotEmpty()) return rememberOnline(memoryKey, DictEntry(wikt.first, list, true, SOURCE_WIKTIONARY))
            }
        }
        if (!tries.offline) {
            val title = wikiTitle(word).ifEmpty { candidates.first() }
            val wiki = trySource(tries, listOf(title)) { fetchWikipedia(it) }
            if (wiki != null) {
                val list = decode(wiki.second)
                if (list.isNotEmpty()) {
                    return rememberOnline(memoryKey, DictEntry(shown.ifEmpty { title }, list, true, SOURCE_WIKIPEDIA))
                }
            }
        }
        return if (tries.reached) {
            DictLookup(DictLookup.MISSING, null, "No meaning found for “$shown”, here or online.")
        } else {
            DictLookup(DictLookup.NO_NETWORK, null, "Couldn't reach the internet.")
        }
    }

    /** A small label for an entry's source, e.g. "from Wiktionary"; "" for the offline dictionary. */
    fun sourceLabel(entry: DictEntry): String = when {
        !entry.online -> ""
        entry.source == SOURCE_WIKTIONARY -> "from Wiktionary"
        entry.source == SOURCE_WIKIPEDIA -> "from Wikipedia"
        else -> "from the Free Dictionary"
    }

    /** The licence / credit line for an entry. */
    fun creditFor(entry: DictEntry?): String = when {
        entry == null || !entry.online -> WORDSET_CREDIT
        entry.source == SOURCE_WIKTIONARY -> WIKTIONARY_CREDIT
        entry.source == SOURCE_WIKIPEDIA -> WIKIPEDIA_CREDIT
        else -> ONLINE_CREDIT
    }

    /** How the online search is going: any source answered ([reached]); the device looks offline ([offline]). */
    private class OnlineTries {
        var reached = false
        var offline = false
    }

    private fun isOfflineError(e: Throwable): Boolean =
        e is java.net.UnknownHostException || e is java.net.ConnectException || e is java.net.NoRouteToHostException

    /**
     * Tries [words] in order on one source. The first non-empty answer wins. A failing source is left at once
     * (a timeout or server error doesn't stop the next source; no connection at all stops everything).
     */
    private fun trySource(tries: OnlineTries, words: List<String>, fetch: (String) -> JSONArray?): Pair<String, JSONArray>? {
        for (w in words) {
            if (tries.offline) return null
            val result = runCatching { fetch(w) }
            val error = result.exceptionOrNull()
            if (error != null) {
                if (error is org.json.JSONException) {
                    tries.reached = true
                    continue
                }
                if (isOfflineError(error)) tries.offline = true
                return null
            }
            tries.reached = true
            val arr = result.getOrNull()
            if (arr != null && arr.length() > 0) return Pair(w, arr)
        }
        return null
    }

    private val onlineMemory = LinkedHashMap<String, DictEntry>()

    private fun memoryGet(key: String): DictEntry? = synchronized(onlineMemory) { onlineMemory[key] }

    private fun rememberOnline(key: String, entry: DictEntry): DictLookup {
        synchronized(onlineMemory) {
            onlineMemory[key] = entry
            while (onlineMemory.size > ONLINE_MEMORY_MAX) {
                val first = onlineMemory.keys.iterator().next()
                onlineMemory.remove(first)
            }
        }
        return DictLookup(DictLookup.FOUND, entry, "")
    }

    /** The word as printed, for a Wikipedia title (case kept; surrounding punctuation dropped). */
    private fun wikiTitle(word: String): String {
        val sb = StringBuilder(word.length)
        for (c in word.trim()) {
            when (c) {
                '’', 'ʼ', '‘' -> sb.append('\'')
                '‐', '‑' -> sb.append('-')
                '\u00AD' -> Unit
                else -> sb.append(c)
            }
        }
        return sb.toString().trim('\'', '-', ' ', '"', '“', '”', '.', ',', ';', ':', '!', '?', '(', ')', '[', ']')
    }

    private fun findLocal(context: Context, candidates: List<String>, installed: Boolean): DictEntry? {
        val d = db(context)
        val sql = if (installed) {
            "SELECT data, src FROM words WHERE word = ? LIMIT 1"
        } else {
            "SELECT data, src FROM words WHERE word = ? AND src = 'o' LIMIT 1"
        }
        for (cand in candidates) {
            val hit: DictEntry? = d.rawQuery(sql, arrayOf(cand)).use { c ->
                if (c.moveToFirst()) {
                    val arr: JSONArray? = runCatching { JSONArray(c.getString(0)) }.getOrNull()
                    val senses: List<DictSense> = if (arr == null) emptyList() else runCatching { decode(arr) }.getOrDefault(emptyList())
                    val online = c.getString(1) == SRC_ONLINE
                    val source = if (!online) "" else sourceOf(arr).ifEmpty { SOURCE_DICTAPI }
                    if (senses.isEmpty()) null else DictEntry(cand, senses, online, source)
                } else {
                    null
                }
            }
            if (hit != null) return hit
        }
        return null
    }

    private fun putOnline(context: Context, word: String, senses: JSONArray) {
        val values = ContentValues(3)
        values.put("word", word)
        values.put("data", senses.toString())
        values.put("src", SRC_ONLINE)
        db(context).insertWithOnConflict("words", null, values, SQLiteDatabase.CONFLICT_IGNORE)
    }

    private fun JSONObject.str(name: String): String = if (this.isNull(name)) "" else this.optString(name, "")

    private fun stringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val out = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            val s = if (arr.isNull(i)) "" else arr.optString(i, "").trim()
            if (s.isNotEmpty() && s !in out) out.add(s)
        }
        return out
    }

    private fun senseJson(pos: String, def: String, example: String, synonyms: List<String>, source: String = ""): JSONObject {
        val o = JSONObject()
        if (pos.isNotBlank()) o.put("p", pos.trim())
        o.put("d", def.trim())
        if (example.isNotBlank()) o.put("e", example.trim())
        if (synonyms.isNotEmpty()) o.put("s", JSONArray(synonyms.take(8)))
        if (source.isNotEmpty()) o.put("x", source)
        return o
    }

    private fun sourceOf(arr: JSONArray?): String {
        if (arr == null || arr.length() == 0) return ""
        val first = arr.optJSONObject(0) ?: return ""
        return first.str("x")
    }

    private fun decode(arr: JSONArray): List<DictSense> {
        val out = ArrayList<DictSense>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val def = o.str("d").trim()
            if (def.isEmpty()) continue
            out.add(DictSense(o.str("p"), def, o.str("e"), stringList(o.optJSONArray("s"))))
        }
        return out
    }

    private fun openGet(url: String, identity: Boolean): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.requestMethod = "GET"
        conn.connectTimeout = 15_000
        conn.readTimeout = 30_000
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("User-Agent", USER_AGENT)
        if (identity) conn.setRequestProperty("Accept-Encoding", "identity")
        return conn
    }

    /** A page title or word made safe for a URL path (spaces as "_" when [underscores], else "%20"). */
    private fun pathEncode(word: String, underscores: Boolean): String {
        val raw = if (underscores) word.trim().replace(' ', '_') else word.trim()
        return URLEncoder.encode(raw, "UTF-8").replace("+", "%20")
    }

    /** GET with the short online timeouts: the body on 200, null on 404, an IOException otherwise. */
    private fun getBody(url: String): String? {
        val conn = openGet(url, identity = false)
        conn.connectTimeout = ONLINE_TIMEOUT_MS
        conn.readTimeout = ONLINE_TIMEOUT_MS
        conn.setRequestProperty("Accept", "application/json")
        try {
            val code = conn.responseCode
            if (code == 404) return null
            if (code != 200) throw IOException("HTTP $code")
            return conn.inputStream.use { it.readBytes() }.decodeToString()
        } finally {
            conn.disconnect()
        }
    }

    /** dictionaryapi.dev: an array of entries → meanings[].partOfSpeech / definitions[] / synonyms. Null on 404. */
    private fun fetchOnline(word: String): JSONArray? {
        val body = getBody(ONLINE_BASE + pathEncode(word, underscores = false)) ?: return null
        return parseOnline(body)
    }

    private fun parseOnline(body: String): JSONArray {
        val out = JSONArray()
        val entries = JSONArray(body)
        for (i in 0 until entries.length()) {
            val entry = entries.optJSONObject(i) ?: continue
            val meanings = entry.optJSONArray("meanings") ?: continue
            for (m in 0 until meanings.length()) {
                val meaning = meanings.optJSONObject(m) ?: continue
                val pos = meaning.str("partOfSpeech")
                val shared = stringList(meaning.optJSONArray("synonyms"))
                val defs = meaning.optJSONArray("definitions") ?: continue
                for (d in 0 until defs.length()) {
                    val def = defs.optJSONObject(d) ?: continue
                    val text = def.str("definition").trim()
                    if (text.isEmpty()) continue
                    val syn = ArrayList<String>(stringList(def.optJSONArray("synonyms")))
                    if (d == 0) {
                        for (s in shared) if (s !in syn) syn.add(s)
                    }
                    out.put(senseJson(pos, text, def.str("example"), syn, SOURCE_DICTAPI))
                    if (out.length() >= MAX_SENSES) return out
                }
            }
        }
        return out
    }

    private val htmlTag = Regex("<[^>]*>")
    private val spaces = Regex("\\s+")

    /** Wiktionary definitions are HTML: drop the tags, decode entities, tidy the spaces. */
    private fun cleanHtml(html: String): String {
        if (html.isBlank()) return ""
        val noTags = htmlTag.replace(html, "")
        val decoded = Html.fromHtml(noTags, Html.FROM_HTML_MODE_LEGACY).toString()
        return spaces.replace(decoded, " ").trim()
    }

    /** Wiktionary REST definitions, English section only: en[].partOfSpeech / definitions[].definition (HTML). */
    private fun fetchWiktionary(word: String): JSONArray? {
        val body = getBody(WIKTIONARY_BASE + pathEncode(word, underscores = true)) ?: return null
        return parseWiktionary(body)
    }

    private fun parseWiktionary(body: String): JSONArray {
        val out = JSONArray()
        val root = JSONObject(body)
        val english = root.optJSONArray("en") ?: return out
        for (i in 0 until english.length()) {
            val usage = english.optJSONObject(i) ?: continue
            val pos = usage.str("partOfSpeech").lowercase(Locale.ROOT)
            val defs = usage.optJSONArray("definitions") ?: continue
            for (d in 0 until defs.length()) {
                val def = defs.optJSONObject(d) ?: continue
                val text = cleanHtml(def.str("definition"))
                if (text.isEmpty()) continue
                var example = ""
                val parsed = def.optJSONArray("parsedExamples")
                if (parsed != null && parsed.length() > 0) {
                    val first = parsed.optJSONObject(0)
                    if (first != null) example = cleanHtml(first.str("example"))
                }
                if (example.isEmpty()) {
                    val plain = def.optJSONArray("examples")
                    if (plain != null && plain.length() > 0 && !plain.isNull(0)) example = cleanHtml(plain.optString(0, ""))
                }
                out.put(senseJson(pos, text, if (example.length > 240) "" else example, emptyList(), SOURCE_WIKTIONARY))
                if (out.length() >= MAX_SENSES) return out
            }
        }
        return out
    }

    /** Wikipedia page summary (names, places, terms): one "sense" with the short description and the extract. */
    private fun fetchWikipedia(title: String): JSONArray? {
        val body = getBody(WIKIPEDIA_BASE + pathEncode(title, underscores = true)) ?: return null
        val o = JSONObject(body)
        val type = o.str("type")
        if (type == "disambiguation" || type == "no-extract" || type == "mainpage") return null
        var extract = spaces.replace(o.str("extract"), " ").trim()
        if (extract.isEmpty()) return null
        if (extract.length > 520) {
            val cut = extract.lastIndexOf(". ", 520)
            extract = if (cut > 120) extract.substring(0, cut + 1) else extract.substring(0, 520).trimEnd() + "…"
        }
        val out = JSONArray()
        out.put(senseJson(o.str("description"), extract, "", emptyList(), SOURCE_WIKIPEDIA))
        return out
    }

    // -----------------------------------------------------------------------------------------------
    // Download and install
    // -----------------------------------------------------------------------------------------------

    private fun setPhase(phase: Int, progress: Float) {
        val cur = mutableStatus.value
        val p = progress.coerceIn(0f, 1f)
        if (cur.phase == phase && kotlin.math.abs(cur.progress - p) < 0.01f && cur.error.isEmpty()) return
        mutableStatus.value = cur.copy(phase = phase, progress = p, error = "")
    }

    /** Starts (or restarts) the one-time download in the background; it keeps going if the card is closed. */
    fun startInstall(context: Context) {
        val app = context.applicationContext
        synchronized(lock) {
            val previous = installJob
            if (previous?.isActive == true && previous !== removalJob) return
            mutableStatus.value = mutableStatus.value.copy(phase = DictStatus.DOWNLOADING, progress = 0f, error = "")
            installJob = scope.launch {
                val alive: () -> Boolean = { isActive }
                // v3.5.2: a removal still under way finishes first (it would delete the words being written).
                if (previous != null && previous.isActive) {
                    runCatching { previous.join() }
                    mutableStatus.value = mutableStatus.value.copy(phase = DictStatus.DOWNLOADING, progress = 0f, error = "")
                }
                val outcome = runCatching { install(app, alive) }
                val error = outcome.exceptionOrNull()
                if (error != null) {
                    runCatching {
                        val d = db(app)
                        setMeta(d, "wordset", "0")
                        clearWordset(d)
                    }
                }
                mutableStatus.value = mutableStatus.value.copy(
                    phase = DictStatus.IDLE,
                    progress = 0f,
                    error = if (error == null || error is DictionaryStopped || !alive()) "" else describe(error)
                )
                refresh(app)
            }
        }
    }

    /**
     * Stops a running download and deletes the offline words (the online cache stays).
     * v3.5.2: the removal holds [installJob] until it is done, so a Download tapped meanwhile can't start an install
     * whose words the removal would then delete.
     */
    fun remove(context: Context) {
        val app = context.applicationContext
        synchronized(lock) {
            val running = installJob
            val removal = scope.launch {
                if (running != null) {
                    running.cancel()
                    runCatching { running.join() }
                }
                runCatching {
                    val d = db(app)
                    setMeta(d, "wordset", "0")
                    setMeta(d, "wordset_words", "0")
                    clearWordset(d)
                    d.execSQL("VACUUM")
                }
                runCatching {
                    File(app.noBackupFilesDir, "wordset.json.gz.part").delete()
                    File(app.noBackupFilesDir, "wordset.json.gz").delete()
                }
                mutableStatus.value = mutableStatus.value.copy(phase = DictStatus.IDLE, progress = 0f, error = "")
                refresh(app)
            }
            removalJob = removal
            installJob = removal
        }
    }

    private fun describe(e: Throwable): String = when (e) {
        is java.net.UnknownHostException -> "No internet connection. Try again when you're online."
        is java.net.SocketTimeoutException -> "The connection timed out. Try again."
        is javax.net.ssl.SSLException -> "A secure connection couldn't be made on this network."
        is IOException -> "The download didn't finish (${e.message ?: e.javaClass.simpleName}). Try again."
        else -> "The dictionary couldn't be set up (${e.javaClass.simpleName}). Try again."
    }

    private fun clearWordset(db: SQLiteDatabase) {
        db.delete("words", "src = ?", arrayOf(SRC_WORDSET))
    }

    private fun install(context: Context, alive: () -> Boolean): Int {
        val d = db(context)
        setMeta(d, "wordset", "0")
        clearWordset(d)
        var count = 0
        val download = runCatching { downloadGz(context, alive) }
        if (!alive()) throw DictionaryStopped()
        val file = download.getOrNull()
        if (file != null) {
            setPhase(DictStatus.BUILDING, 0f)
            val imported = runCatching { importFile(d, file, alive) }
            count = imported.getOrDefault(0)
            if (count < MIN_WORDS) {
                // Unexpected file: drop it and read the per-letter files instead.
                runCatching { file.delete() }
                runCatching { clearWordset(d) }
                count = 0
            }
        }
        if (!alive()) throw DictionaryStopped()
        if (count < MIN_WORDS) {
            count = importLetters(d, alive)
            if (count < MIN_WORDS) throw IllegalStateException("Only $count words")
        }
        setMeta(d, "wordset_words", count.toString())
        setMeta(d, "wordset", "1")
        runCatching { File(context.noBackupFilesDir, "wordset.json.gz").delete() }
        return count
    }

    /** Downloads the 8 MB gzip into noBackupFilesDir, resuming a partial file with an HTTP Range request. */
    private fun downloadGz(context: Context, alive: () -> Boolean): File {
        val dir = context.noBackupFilesDir
        val part = File(dir, "wordset.json.gz.part")
        val done = File(dir, "wordset.json.gz")
        if (done.exists() && done.length() > 1_000_000L) return done
        val have = if (part.exists()) part.length() else 0L
        val conn = openGet(GZ_URL, identity = true)
        if (have > 0L) conn.setRequestProperty("Range", "bytes=$have-")
        try {
            val code = conn.responseCode
            if (code == 416 && have > 1_000_000L) {
                done.delete()
                if (!part.renameTo(done)) throw IOException("Couldn't save the download")
                return done
            }
            if (code != 200 && code != 206) throw IOException("HTTP $code")
            val append = code == 206 && have > 0L
            val length = conn.contentLengthLong
            val total = if (length > 0L) (if (append) have + length else length) else -1L
            var written = if (append) have else 0L
            conn.inputStream.use { input ->
                FileOutputStream(part, append).use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        if (!alive()) throw DictionaryStopped()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        written += n.toLong()
                        if (total > 0L) setPhase(DictStatus.DOWNLOADING, written.toFloat() / total.toFloat())
                    }
                }
            }
            if (total > 0L && written < total) throw IOException("The download stopped early")
            done.delete()
            if (!part.renameTo(done)) throw IOException("Couldn't save the download")
            return done
        } finally {
            conn.disconnect()
        }
    }

    private fun isGzip(file: File): Boolean = FileInputStream(file).use { s ->
        val a = s.read()
        val b = s.read()
        a == 0x1f && b == 0x8b
    }

    private fun importFile(d: SQLiteDatabase, file: File, alive: () -> Boolean): Int {
        val total = file.length().coerceAtLeast(1L)
        val counting = CountingStream(BufferedInputStream(FileInputStream(file), 64 * 1024))
        val gz = isGzip(file)
        val importer = Importer(d, alive) {
            setPhase(DictStatus.BUILDING, counting.count.toFloat() / total.toFloat())
        }
        try {
            val input: InputStream = if (gz) GZIPInputStream(counting, 64 * 1024) else counting
            input.use { parseStream(it, importer) }
            importer.finish()
        } catch (e: Exception) {
            importer.abort()
            runCatching { counting.close() }
            throw e
        }
        return importer.count
    }

    /** Fallback: the 27 per-letter JSON files, streamed straight into the table. */
    private fun importLetters(d: SQLiteDatabase, alive: () -> Boolean): Int {
        val importer = Importer(d, alive) {}
        try {
            for ((i, name) in LETTER_FILES.withIndex()) {
                if (!alive()) throw DictionaryStopped()
                setPhase(DictStatus.DOWNLOADING, i.toFloat() / LETTER_FILES.size.toFloat())
                val conn = openGet(LETTER_BASE + name + ".json", identity = false)
                try {
                    val code = conn.responseCode
                    if (code != 200) throw IOException("HTTP $code")
                    conn.inputStream.use { input -> parseStream(BufferedInputStream(input, 64 * 1024), importer) }
                } finally {
                    conn.disconnect()
                }
            }
            importer.finish()
        } catch (e: Exception) {
            importer.abort()
            throw e
        }
        return importer.count
    }

    /** Writes entries in transactions of [BATCH] rows; a word met twice (case variants) gets its meanings merged. */
    private class Importer(val db: SQLiteDatabase, val alive: () -> Boolean, val onBatch: () -> Unit) {
        private val seen = HashSet<String>(200_000)
        private var pending = 0
        private var open = false
        var count = 0

        private fun ensureOpen() {
            if (!open) {
                db.beginTransactionNonExclusive()
                open = true
            }
        }

        fun put(word: String, senses: JSONArray) {
            ensureOpen()
            if (seen.add(word)) {
                val values = ContentValues(3)
                values.put("word", word)
                values.put("data", senses.toString())
                values.put("src", SRC_WORDSET)
                db.insertWithOnConflict("words", null, values, SQLiteDatabase.CONFLICT_REPLACE)
                count += 1
            } else {
                val old: String? = db.rawQuery("SELECT data FROM words WHERE word = ?", arrayOf(word)).use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                }
                val merged = runCatching { JSONArray(old ?: "[]") }.getOrDefault(JSONArray())
                for (i in 0 until senses.length()) {
                    if (merged.length() >= MAX_SENSES) break
                    merged.put(senses.opt(i))
                }
                val values = ContentValues(1)
                values.put("data", merged.toString())
                db.update("words", values, "word = ?", arrayOf(word))
            }
            pending += 1
            if (pending >= BATCH) {
                db.setTransactionSuccessful()
                db.endTransaction()
                open = false
                pending = 0
                onBatch()
                if (!alive()) throw DictionaryStopped()
            }
        }

        fun finish() {
            if (open) {
                db.setTransactionSuccessful()
                db.endTransaction()
                open = false
            }
        }

        fun abort() {
            if (open) {
                runCatching { db.endTransaction() }
                open = false
            }
        }
    }

    /**
     * Streams any Wordset layout with android.util.JsonReader (never the whole file in memory): an object keyed
     * by word, an array of entries, or several top-level values. An entry is any object with a "meanings" array.
     */
    private fun parseStream(input: InputStream, importer: Importer) {
        val reader = JsonReader(InputStreamReader(input, "UTF-8"))
        reader.setLenient(true)
        while (reader.peek() != JsonToken.END_DOCUMENT) {
            walk(reader, null, importer)
        }
    }

    private fun walk(reader: JsonReader, nameHint: String?, importer: Importer) {
        val token = reader.peek()
        if (token == JsonToken.BEGIN_OBJECT) {
            reader.beginObject()
            var word: String? = null
            var senses: JSONArray? = null
            while (reader.hasNext()) {
                val name = reader.nextName()
                val next = reader.peek()
                if (name == "word" && next == JsonToken.STRING) {
                    word = reader.nextString()
                } else if (name == "meanings" && next == JsonToken.BEGIN_ARRAY) {
                    senses = readMeanings(reader)
                } else if (next == JsonToken.BEGIN_OBJECT || next == JsonToken.BEGIN_ARRAY) {
                    walk(reader, name, importer)
                } else {
                    reader.skipValue()
                }
            }
            reader.endObject()
            val s = senses
            if (s != null && s.length() > 0) {
                val w = DictionaryWords.normalize(word ?: nameHint ?: "")
                if (w.isNotEmpty() && w.length <= 64) importer.put(w, s)
            }
        } else if (token == JsonToken.BEGIN_ARRAY) {
            reader.beginArray()
            while (reader.hasNext()) walk(reader, null, importer)
            reader.endArray()
        } else {
            reader.skipValue()
        }
    }

    private fun readMeanings(reader: JsonReader): JSONArray {
        val out = JSONArray()
        reader.beginArray()
        while (reader.hasNext()) {
            if (reader.peek() != JsonToken.BEGIN_OBJECT) {
                reader.skipValue()
                continue
            }
            reader.beginObject()
            var def = ""
            var example = ""
            var pos = ""
            val syn = ArrayList<String>()
            while (reader.hasNext()) {
                val name = reader.nextName()
                val next = reader.peek()
                if (next == JsonToken.STRING && name == "def") {
                    def = reader.nextString()
                } else if (next == JsonToken.STRING && name == "example") {
                    example = reader.nextString()
                } else if (next == JsonToken.STRING && name == "speech_part") {
                    pos = reader.nextString()
                } else if (next == JsonToken.BEGIN_ARRAY && name == "synonyms") {
                    reader.beginArray()
                    while (reader.hasNext()) {
                        if (reader.peek() == JsonToken.STRING) {
                            val s = reader.nextString().trim()
                            if (s.isNotEmpty() && s !in syn) syn.add(s)
                        } else {
                            reader.skipValue()
                        }
                    }
                    reader.endArray()
                } else {
                    reader.skipValue()
                }
            }
            reader.endObject()
            if (def.isNotBlank() && out.length() < MAX_SENSES) out.put(senseJson(pos, def, example, syn))
        }
        reader.endArray()
        return out
    }
}
