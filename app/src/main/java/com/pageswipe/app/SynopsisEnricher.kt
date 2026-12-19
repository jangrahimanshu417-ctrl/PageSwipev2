package com.pageswipe.app

import android.content.Context
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

/** A found blurb ready to be written into one book (only if its synopsis is still [oldSynopsis]). */
class SynopsisUpgrade(val oldSynopsis: String, val synopsis: String, val source: String)

/**
 * v2.9.1: finds a real description online, in the background, for books whose synopsis is generic
 * (an Open Library first sentence, a template, a subject list…). Best first: Google Books, Open Library, Wikipedia.
 *
 * Results are cached in filesDir/synopsis_cache.json by normalised title|author (+ISBN), including misses
 * (retried after 7 days). The app writes found blurbs back into its books (see PageSwipeV14App), so they are
 * saved with the shelf and in backups. At most 3 requests run at once (2 for background prefetch, so an
 * opened detail screen always gets a slot); a source answering 429 is left alone for 10 minutes.
 */
object SynopsisEnricher {
    const val SOURCE_GOOGLE = "Google Books"
    const val SOURCE_OPEN_LIBRARY = "Open Library"
    const val SOURCE_WIKIPEDIA = "Wikipedia (CC BY-SA)"

    private const val FILE_NAME = "synopsis_cache.json"
    private const val MAX_ENTRIES = 2000
    private const val RETRY_AFTER_MS = 7L * 24L * 60L * 60L * 1000L
    private const val BACKOFF_MS = 10L * 60L * 1000L
    private const val REQUEST_GAP_MS = 180L
    private const val FETCH_BUDGET_MS = 25_000L
    private const val TIMEOUT_MS = 6500
    private const val PREFETCH_LIMIT = 40

    private const val HOST_GOOGLE = "google"
    private const val HOST_OPEN_LIBRARY = "openlibrary"
    private const val HOST_WIKIPEDIA = "wikipedia"

    /** [text] empty = a remembered miss. */
    private class Entry(val text: String, val source: String, val isbn: String, val at: Long)

    private class Found(val text: String, val source: String)

    /** Set when a source could not answer (offline, 429, 5xx): such misses are not remembered for 7 days. */
    private class LookupStatus {
        @Volatile var failed: Boolean = false
    }

    private class Reply(val code: Int, val body: String?)

    private val cache = ConcurrentHashMap<String, Entry>()
    private val inFlight = ConcurrentHashMap<String, Boolean>()
    private val retryAt = ConcurrentHashMap<String, Long>()
    private val backoffUntil = ConcurrentHashMap<String, Long>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val allSlots = Semaphore(3)
    private val backgroundSlots = Semaphore(2)
    private val fileLock = Any()

    @Volatile
    private var loaded = false
    private var saveJob: Job? = null

    /** Bumped (on the main thread) whenever a blurb is found or the cache is loaded. */
    val version: MutableIntState = mutableIntStateOf(0)

    /** Normalised keys being looked up right now (drives "Finding the real blurb…"). */
    val fetching: MutableState<Set<String>> = mutableStateOf(emptySet())

    // ------------------------------------------------------------------ public API

    fun keyOf(book: BookVolume): String = SynopsisText.bookKey(book.title, book.author)

    fun isFetching(book: BookVolume): Boolean = keyOf(book) in fetching.value

    /** Loads the cache once and lets the app apply what it already knows. */
    suspend fun warmUp(context: Context) {
        val app = context.applicationContext
        if (loaded) return
        withContext(Dispatchers.IO) { ensureLoaded(app) }
        bump()
    }

    /** Background prefetch for books about to be shown (deck top, visible For You rows). */
    fun prefetch(context: Context, books: List<BookVolume>) {
        if (books.isEmpty()) return
        val app = context.applicationContext
        val picked = books.distinctBy { it.id }.take(PREFETCH_LIMIT)
        scope.launch {
            val firstLoad = !loaded
            ensureLoaded(app)
            val now = System.currentTimeMillis()
            var knownButUnapplied = firstLoad
            for (b in picked) {
                val state = runCatching { stateOf(b, now) }.getOrDefault(STATE_SKIP)
                if (state == STATE_KNOWN) knownButUnapplied = true
                if (state == STATE_FETCH) launch { fetchOne(app, b, background = true) }
            }
            if (knownButUnapplied) bump()
        }
    }

    /** A detail screen opened: look this book up right away (it still shares the 3-request limit). */
    fun requestNow(context: Context, book: BookVolume) {
        val app = context.applicationContext
        scope.launch {
            val firstLoad = !loaded
            ensureLoaded(app)
            if (firstLoad) bump()
            val state = runCatching { stateOf(book, System.currentTimeMillis()) }.getOrDefault(STATE_SKIP)
            if (state == STATE_FETCH) fetchOne(app, book, background = false)
        }
    }

    /** The found blurb for [book] if its synopsis is still generic; null otherwise. */
    fun upgradeFor(book: BookVolume): SynopsisUpgrade? {
        if (book.synopsisSource.isNotBlank()) return null
        val e = cache[keyOf(book)] ?: aliasFor(book) ?: return null
        if (e.text.isEmpty()) return null
        if (!SynopsisText.isGeneric(book.synopsis, book.openingHook)) return null
        val subjects = SynopsisText.subjectsFromPlaceholder(book.synopsis)
        val composed = SynopsisText.composeSynopsis(e.text, book.pages, book.pacing, subjects)
        if (composed == book.synopsis) return null
        return SynopsisUpgrade(book.synopsis, composed, e.source)
    }

    /** [book] with its found blurb, or [book] itself. */
    fun upgraded(book: BookVolume): BookVolume {
        val u = runCatching { upgradeFor(book) }.getOrNull() ?: return book
        return book.copy(synopsis = u.synopsis, synopsisSource = u.source)
    }

    /** Off the main thread: which books in the app state can take a found blurb. */
    suspend fun upgradesFor(books: List<BookVolume>): Map<String, SynopsisUpgrade> = withContext(Dispatchers.Default) {
        val out = HashMap<String, SynopsisUpgrade>()
        if (cache.isEmpty()) return@withContext out
        for (b in books) {
            if (b.synopsisSource.isNotBlank()) continue
            val u = runCatching { upgradeFor(b) }.getOrNull() ?: continue
            out[b.id] = u
        }
        out
    }

    /** Applies [upgrades] to the current list; a book whose synopsis changed meanwhile is left alone. */
    fun applyUpgrades(books: List<BookVolume>, upgrades: Map<String, SynopsisUpgrade>): List<BookVolume> {
        if (upgrades.isEmpty()) return books
        var changed = false
        val out = books.map { b ->
            val u = upgrades[b.id]
            if (u != null && b.synopsis == u.oldSynopsis && b.synopsisSource.isBlank()) {
                changed = true
                b.copy(synopsis = u.synopsis, synopsisSource = u.source)
            } else {
                b
            }
        }
        return if (changed) out else books
    }

    // ------------------------------------------------------------------ deciding

    private const val STATE_SKIP = 0
    private const val STATE_KNOWN = 1
    private const val STATE_FETCH = 2

    private fun stateOf(book: BookVolume, now: Long): Int {
        if (book.synopsisSource.isNotBlank() || book.title.isBlank()) return STATE_SKIP
        if (!SynopsisText.isGeneric(book.synopsis, book.openingHook)) return STATE_SKIP
        val key = keyOf(book)
        if (key.startsWith("|")) return STATE_SKIP
        val e = cache[key] ?: aliasFor(book)
        if (e != null && e.text.isNotEmpty()) return STATE_KNOWN
        if (e != null && now - e.at < RETRY_AFTER_MS) return STATE_SKIP
        if ((retryAt[key] ?: 0L) > now) return STATE_SKIP
        if (inFlight.containsKey(key)) return STATE_SKIP
        return STATE_FETCH
    }

    private fun aliasFor(book: BookVolume): Entry? {
        val isbn = SynopsisText.cleanIsbn(book.isbn)
        if (isbn.isEmpty()) return null
        return cache["isbn:$isbn"]
    }

    private suspend fun bump() {
        runCatching { withContext(Dispatchers.Main) { version.intValue = version.intValue + 1 } }
    }

    private suspend fun setFetching(key: String, on: Boolean) {
        runCatching {
            withContext(Dispatchers.Main) {
                val now = fetching.value
                fetching.value = if (on) now + key else now - key
            }
        }
    }

    private suspend fun fetchOne(app: Context, book: BookVolume, background: Boolean) {
        val key = keyOf(book)
        if (inFlight.putIfAbsent(key, true) != null) return
        setFetching(key, true)
        try {
            val status = LookupStatus()
            var result: Found? = null
            var finished = false
            if (background) {
                backgroundSlots.withPermit {
                    allSlots.withPermit {
                        withTimeoutOrNull(FETCH_BUDGET_MS) {
                            result = runCatching { findBlurb(book, status) }.getOrNull()
                            finished = true
                        }
                    }
                }
            } else {
                allSlots.withPermit {
                    withTimeoutOrNull(FETCH_BUDGET_MS) {
                        result = runCatching { findBlurb(book, status) }.getOrNull()
                        finished = true
                    }
                }
            }
            val found: Found? = result
            // A lookup that ran out of time is not remembered as a miss.
            if (!finished && found == null) status.failed = true
            val now = System.currentTimeMillis()
            val isbn = SynopsisText.cleanIsbn(book.isbn)
            if (found != null) {
                store(key, isbn, Entry(found.text, found.source, isbn, now))
                scheduleSave(app)
                bump()
            } else if (!status.failed) {
                store(key, isbn, Entry("", "", isbn, now))
                scheduleSave(app)
            } else {
                retryAt[key] = now + BACKOFF_MS
            }
        } finally {
            inFlight.remove(key)
            setFetching(key, false)
        }
    }

    private fun store(key: String, isbn: String, entry: Entry) {
        cache[key] = entry
        if (isbn.isNotEmpty()) cache["isbn:$isbn"] = entry
    }

    // ------------------------------------------------------------------ sources (blocking; called on IO)

    private fun findBlurb(book: BookVolume, status: LookupStatus): Found? {
        runCatching { fromGoogle(book, status) }.getOrNull()?.let { return it }
        runCatching { fromOpenLibrary(book, status) }.getOrNull()?.let { return it }
        runCatching { fromWikipedia(book, status) }.getOrNull()?.let { return it }
        return null
    }

    /** Cleans, trims to ~900 characters at a sentence, drops spoiler-ish sentences; null when not good enough. */
    private fun finalise(cleaned: String, book: BookVolume): String? {
        if (cleaned.isBlank()) return null
        val trimmed = SynopsisText.trimToSentence(cleaned, SynopsisText.MAX_CHARS)
        val safe = sanitizeSpoilerFreeSynopsis(trimmed, SynopsisText.MAX_CHARS).replace("….", "…").trim()
        return safe.takeIf { SynopsisText.isSensible(it, book.openingHook) && !SynopsisText.isGeneric(it, book.openingHook) }
    }

    private fun searchTitle(book: BookVolume): String =
        book.title.substringBefore(" (").substringBefore(" #").trim().ifBlank { book.title.trim() }

    private fun fromGoogle(book: BookVolume, status: LookupStatus): Found? {
        if (blocked(HOST_GOOGLE)) {
            status.failed = true
            return null
        }
        val queries = ArrayList<String>()
        val isbn = SynopsisText.cleanIsbn(book.isbn)
        if (isbn.isNotEmpty()) queries.add("isbn:$isbn")
        val title = searchTitle(book).replace("\"", "")
        val surname = SynopsisText.surname(book.author)
        if (title.isNotEmpty()) {
            queries.add(
                if (SynopsisText.isPlaceholderAuthor(book.author) || surname.isEmpty()) "intitle:\"$title\""
                else "intitle:\"$title\" inauthor:\"$surname\""
            )
        }
        for (q in queries) {
            val reply = get(
                "https://www.googleapis.com/books/v1/volumes?q=${enc(q)}&maxResults=3&printType=books",
                HOST_GOOGLE,
                status
            )
            val body = reply.body ?: continue
            val items = runCatching { JSONObject(body).optJSONArray("items") }.getOrNull() ?: continue
            var best: String? = null
            for (i in 0 until minOf(items.length(), 3)) {
                val info = items.optJSONObject(i)?.optJSONObject("volumeInfo") ?: continue
                val lang = info.optString("language", "")
                if (lang.isNotEmpty() && lang != "en") continue
                val foundTitle = info.optString("title", "")
                val authors = ArrayList<String>()
                info.optJSONArray("authors")?.let { arr -> for (j in 0 until arr.length()) authors.add(arr.optString(j, "")) }
                if (!SynopsisText.titlesMatch(book.title, foundTitle)) continue
                if (!q.startsWith("isbn:") && !SynopsisText.authorsMatch(book.author, authors)) continue
                val text = finalise(SynopsisText.cleanHtml(info.optString("description", "")), book) ?: continue
                if (best == null || text.length > best.length) best = text
            }
            if (best != null) return Found(best, SOURCE_GOOGLE)
        }
        return null
    }

    private fun workKeyFromId(id: String): String? {
        val raw = when {
            id.startsWith("sp_ol_") -> id.removePrefix("sp_ol_")
            id.startsWith("ol_") -> id.removePrefix("ol_").substringBeforeLast('_')
            else -> return null
        }
        return raw.takeIf { it.length in 3..20 && it.all { c -> c.isLetterOrDigit() } && it.endsWith("W") }
    }

    private fun fromOpenLibrary(book: BookVolume, status: LookupStatus): Found? {
        if (blocked(HOST_OPEN_LIBRARY)) {
            status.failed = true
            return null
        }
        val keys = ArrayList<String>()
        workKeyFromId(book.id)?.let { keys.add(it) }
        if (keys.isEmpty()) {
            val title = searchTitle(book)
            if (title.isEmpty()) return null
            val authorPart = if (SynopsisText.isPlaceholderAuthor(book.author)) "" else "&author=${enc(book.author.trim())}"
            val reply = get(
                "https://openlibrary.org/search.json?title=${enc(title)}$authorPart&limit=3&fields=key,title,author_name",
                HOST_OPEN_LIBRARY,
                status
            )
            val docs = reply.body?.let { b -> runCatching { JSONObject(b).optJSONArray("docs") }.getOrNull() }
            if (docs != null) {
                for (i in 0 until minOf(docs.length(), 3)) {
                    val doc = docs.optJSONObject(i) ?: continue
                    val k = doc.optString("key", "").removePrefix("/works/").trim()
                    if (k.isEmpty() || !k.all { it.isLetterOrDigit() } || !k.endsWith("W")) continue
                    val authors = ArrayList<String>()
                    doc.optJSONArray("author_name")?.let { arr -> for (j in 0 until arr.length()) authors.add(arr.optString(j, "")) }
                    if (!SynopsisText.titlesMatch(book.title, doc.optString("title", ""))) continue
                    if (!SynopsisText.authorsMatch(book.author, authors)) continue
                    keys.add(k)
                    if (keys.size >= 2) break
                }
            }
        }
        for (k in keys) {
            val reply = get("https://openlibrary.org/works/$k.json", HOST_OPEN_LIBRARY, status)
            val body = reply.body ?: continue
            val obj = runCatching { JSONObject(body) }.getOrNull() ?: continue
            val raw = when (val field = obj.opt("description")) {
                is String -> field
                is JSONObject -> field.optString("value", "")
                else -> ""
            }
            val text = finalise(SynopsisText.cleanOpenLibrary(raw), book) ?: continue
            return Found(text, SOURCE_OPEN_LIBRARY)
        }
        return null
    }

    private fun fromWikipedia(book: BookVolume, status: LookupStatus): Found? {
        if (blocked(HOST_WIKIPEDIA)) {
            status.failed = true
            return null
        }
        val base = book.title.substringBefore(" (").substringBefore(":").trim()
        if (base.length < 2) return null
        for (candidate in listOf("$base (novel)", base)) {
            val path = enc(candidate.replace(' ', '_'))
            val reply = get("https://en.wikipedia.org/api/rest_v1/page/summary/$path", HOST_WIKIPEDIA, status)
            val body = reply.body ?: continue
            val obj = runCatching { JSONObject(body) }.getOrNull() ?: continue
            val type = obj.optString("type", "")
            val extract = obj.optString("extract", "")
            if (!SynopsisText.wikipediaAcceptable(type, extract, book.author)) continue
            val text = finalise(SynopsisText.cleanHtml(extract), book) ?: continue
            return Found(text, SOURCE_WIKIPEDIA)
        }
        return null
    }

    // ------------------------------------------------------------------ http

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    private fun blocked(host: String): Boolean = (backoffUntil[host] ?: 0L) > System.currentTimeMillis()

    private fun get(url: String, host: String, status: LookupStatus): Reply {
        if (blocked(host)) {
            status.failed = true
            return Reply(-1, null)
        }
        var conn: HttpURLConnection? = null
        val reply = try {
            val c = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("User-Agent", "LeafwhirlAndroid/2.9.1 (BookDiscovery; synopsis lookup)")
                setRequestProperty("Accept", "application/json")
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
            }
            conn = c
            val code = c.responseCode
            val body = if (code == 200) c.inputStream.bufferedReader().use { it.readText() } else null
            Reply(code, body)
        } catch (_: Exception) {
            Reply(-1, null)
        } finally {
            runCatching { conn?.disconnect() }
        }
        if (reply.code == 429) backoffUntil[host] = System.currentTimeMillis() + BACKOFF_MS
        if (reply.code == 429 || reply.code == 403 || reply.code < 0 || reply.code >= 500) status.failed = true
        runCatching { Thread.sleep(REQUEST_GAP_MS) }
        return reply
    }

    // ------------------------------------------------------------------ cache file

    private fun ensureLoaded(app: Context) {
        if (loaded) return
        synchronized(fileLock) {
            if (loaded) return
            runCatching {
                val f = File(app.filesDir, FILE_NAME)
                if (f.exists()) {
                    val root = JSONObject(f.readBytes().decodeToString())
                    val arr = root.optJSONArray("e") ?: JSONArray()
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val k = o.optString("k", "")
                        if (k.isEmpty()) continue
                        cache[k] = Entry(o.optString("t", ""), o.optString("s", ""), o.optString("i", ""), o.optLong("at", 0L))
                    }
                }
            }
            loaded = true
        }
    }

    private fun scheduleSave(app: Context) {
        synchronized(fileLock) {
            saveJob?.cancel()
            saveJob = scope.launch {
                delay(1500L)
                writeFile(app)
            }
        }
    }

    private fun writeFile(app: Context) {
        synchronized(fileLock) {
            runCatching {
                val kept = cache.entries.map { it.key to it.value }.sortedByDescending { it.second.at }.take(MAX_ENTRIES)
                if (cache.size > MAX_ENTRIES) {
                    val keep = kept.map { it.first }.toHashSet()
                    cache.keys.retainAll(keep)
                }
                val arr = JSONArray()
                for ((k, e) in kept) {
                    val o = JSONObject()
                    o.put("k", k)
                    if (e.text.isNotEmpty()) o.put("t", e.text)
                    if (e.source.isNotEmpty()) o.put("s", e.source)
                    if (e.isbn.isNotEmpty()) o.put("i", e.isbn)
                    o.put("at", e.at)
                    arr.put(o)
                }
                val root = JSONObject()
                root.put("v", 1)
                root.put("e", arr)
                val f = File(app.filesDir, FILE_NAME)
                val tmp = File(app.filesDir, "$FILE_NAME.tmp")
                tmp.writeBytes(root.toString().encodeToByteArray())
                if (!tmp.renameTo(f)) {
                    f.writeBytes(root.toString().encodeToByteArray())
                    tmp.delete()
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// UI hooks
// ---------------------------------------------------------------------------

/**
 * [book] with any real blurb already found for it; when [fetchNow] the lookup starts as soon as the screen opens.
 * Recomposes when a blurb arrives.
 */
@Composable
fun rememberEnrichedBook(book: BookVolume, fetchNow: Boolean = true): BookVolume {
    val context = LocalContext.current
    if (fetchNow) {
        LaunchedEffect(book.id) { SynopsisEnricher.requestNow(context, book) }
    }
    val ver = SynopsisEnricher.version.intValue
    return remember(book, ver) { SynopsisEnricher.upgraded(book) }
}

/**
 * Writes found blurbs into the app's books (so they are saved with the shelf and in backups) only at quiet
 * moments: once on start, whenever the For You deck is not on screen, and when the app goes to the background.
 * While the deck is showing, cards read the blurbs straight from the cache, so the deck never re-ranks under
 * the reader's finger.
 */
@Composable
fun SynopsisWriteBackEffect(
    deckVisible: Boolean,
    currentBooks: () -> List<BookVolume>,
    onUpgrades: (Map<String, SynopsisUpgrade>) -> Unit
) {
    val context = LocalContext.current
    val latestBooks = rememberUpdatedState(currentBooks)
    val latestApply = rememberUpdatedState(onUpgrades)
    val deckShown = rememberUpdatedState(deckVisible)
    val stopTick = remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                stopTick.intValue = stopTick.intValue + 1
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(Unit) {
        runCatching { SynopsisEnricher.warmUp(context) }
        var first = true
        var seenStop = stopTick.intValue
        snapshotFlow { Triple(SynopsisEnricher.version.intValue, deckShown.value, stopTick.intValue) }.collect { t ->
            val stopped = t.third != seenStop
            seenStop = t.third
            if (first || stopped || !t.second) {
                first = false
                val upgrades = runCatching { SynopsisEnricher.upgradesFor(latestBooks.value()) }
                    .getOrDefault(emptyMap<String, SynopsisUpgrade>())
                if (upgrades.isNotEmpty()) latestApply.value(upgrades)
            }
        }
    }
}

/** The story text (fading gently to the real blurb when it arrives), a quiet lookup note and the source credit. */
@Composable
fun StoryPremiseText(palette: ThemePalette, premise: String, source: String, fetching: Boolean) {
    val premiseText: @Composable (String) -> Unit = { text ->
        Text(
            text,
            fontFamily = FontFamily.Serif,
            fontSize = 16.sp,
            lineHeight = 24.sp,
            color = palette.storyText
        )
    }
    if (LocalRoomEffects.current.calmMotion) {
        premiseText(premise)
    } else {
        Crossfade(targetState = premise, animationSpec = tween(durationMillis = 450), label = "storyPremise") { text ->
            premiseText(text)
        }
    }
    if (fetching && source.isBlank()) {
        Text(
            "Finding the real blurb…",
            fontSize = 11.sp,
            fontStyle = FontStyle.Italic,
            color = palette.storyText.copy(alpha = 0.62f)
        )
    }
    if (source.isNotBlank()) {
        Text(
            "Description: $source",
            fontSize = 10.sp,
            letterSpacing = 0.4.sp,
            color = palette.storyText.copy(alpha = 0.6f)
        )
    }
}
