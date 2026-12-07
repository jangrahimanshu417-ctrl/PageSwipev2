package com.pageswipe.app

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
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
import java.util.zip.GZIPInputStream

/** One meaning: part of speech, short definition, optional example and synonyms. */
internal class DictSense(val pos: String, val def: String, val example: String, val synonyms: List<String>)

/** The meanings found for [word]; [online] when they came from the online dictionary (Wiktionary). */
internal class DictEntry(val word: String, val senses: List<DictSense>, val online: Boolean)

/** A lookup outcome: [FOUND] with an entry, [OFFER] to download the dictionary first, or [MISSING] with a message. */
internal class DictLookup(val kind: Int, val entry: DictEntry?, val message: String) {
    companion object {
        const val FOUND = 0
        const val OFFER = 1
        const val MISSING = 2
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

    private const val GZ_URL = "https://raw.githubusercontent.com/wordset/wordset-dictionary/master/allwords_wordset.json.gz"
    private const val LETTER_BASE = "https://raw.githubusercontent.com/wordset/wordset-dictionary/master/data/"
    private const val ONLINE_BASE = "https://api.dictionaryapi.dev/api/v2/entries/en/"
    private const val USER_AGENT = "PageSwipe/2.9 (Android; offline dictionary)"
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
     * Blocking lookup (call on Dispatchers.IO): offline table first (exact word, then base forms), then the
     * download offer when nothing is installed and the reader hasn't chosen "online", then the online dictionary.
     */
    fun lookup(context: Context, word: String, part: String, forceOnline: Boolean): DictLookup {
        val candidates = DictionaryWords.lookupCandidates(word, part)
        if (candidates.isEmpty()) return DictLookup(DictLookup.MISSING, null, "No meaning found.")
        val installed = isInstalled(context)
        val local = runCatching { findLocal(context, candidates, installed) }.getOrNull()
        if (local != null) return DictLookup(DictLookup.FOUND, local, "")
        val installing = installJob?.isActive == true
        if (!installed && !installing && !forceOnline && !offerDeclined(context)) {
            return DictLookup(DictLookup.OFFER, null, "")
        }
        var reached = false
        for (cand in candidates.take(4)) {
            val result = runCatching { fetchOnline(cand) }
            if (result.isFailure) break
            reached = true
            val senses = result.getOrNull()
            if (senses != null && senses.length() > 0) {
                runCatching { putOnline(context, cand, senses) }
                val list = decode(senses)
                if (list.isNotEmpty()) return DictLookup(DictLookup.FOUND, DictEntry(cand, list, true), "")
            }
        }
        val shown = DictionaryWords.normalize(word)
        val message = when {
            reached -> "No meaning found for “$shown”."
            installed -> "No meaning found offline."
            else -> "No meaning found offline, and the online dictionary couldn't be reached. Download the dictionary to look words up without a connection."
        }
        return DictLookup(DictLookup.MISSING, null, message)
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
                    val senses = runCatching { decode(JSONArray(c.getString(0))) }.getOrDefault(emptyList())
                    if (senses.isEmpty()) null else DictEntry(cand, senses, c.getString(1) == SRC_ONLINE)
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

    private fun senseJson(pos: String, def: String, example: String, synonyms: List<String>): JSONObject {
        val o = JSONObject()
        if (pos.isNotBlank()) o.put("p", pos.trim())
        o.put("d", def.trim())
        if (example.isNotBlank()) o.put("e", example.trim())
        if (synonyms.isNotEmpty()) o.put("s", JSONArray(synonyms.take(8)))
        return o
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

    /** dictionaryapi.dev: an array of entries → meanings[].partOfSpeech / definitions[] / synonyms. Null on 404. */
    private fun fetchOnline(word: String): JSONArray? {
        val encoded = URLEncoder.encode(word, "UTF-8").replace("+", "%20")
        val conn = openGet(ONLINE_BASE + encoded, identity = false)
        conn.connectTimeout = 10_000
        conn.readTimeout = 15_000
        conn.setRequestProperty("Accept", "application/json")
        try {
            val code = conn.responseCode
            if (code == 404) return null
            if (code != 200) throw IOException("HTTP $code")
            val body = conn.inputStream.use { it.readBytes() }.decodeToString()
            return parseOnline(body)
        } finally {
            conn.disconnect()
        }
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
                    out.put(senseJson(pos, text, def.str("example"), syn))
                    if (out.length() >= MAX_SENSES) return out
                }
            }
        }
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
            if (installJob?.isActive == true) return
            mutableStatus.value = mutableStatus.value.copy(phase = DictStatus.DOWNLOADING, progress = 0f, error = "")
            installJob = scope.launch {
                val alive: () -> Boolean = { isActive }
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

    /** Stops a running download and deletes the offline words (the online cache stays). */
    fun remove(context: Context) {
        val app = context.applicationContext
        scope.launch {
            val running = installJob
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
