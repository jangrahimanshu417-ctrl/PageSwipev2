package com.pageswipe.app

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import coil.decode.DataSource
import coil.imageLoader
import coil.memory.MemoryCache
import coil.request.CachePolicy
import coil.request.ErrorResult
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Precision
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

// ---------------------------------------------------------------------------
// v2.9.1 Covers that feel instant.
//  * One stable URL per book and size class (CoverUrls): Open Library "-M" for tiles, "-L" for the hero,
//    Google thumbnails always https without the page curl.
//  * The working source is remembered on disk (CoverMemory), so a book never re-tries a dead URL, and an
//    ISBN-only book is resolved once to its Open Library cover ID (the ISBN endpoint is rate-limited to
//    100 requests per 5 minutes per IP and returns 403 after that; cover-ID URLs are not limited).
//  * Covers are prefetched for the next deck cards, the visible For You rows and the Book Supply pool
//    (CoverPrefetch) with exactly the same URL and cache keys as the display call (CoverRequests.build).
//  * While a cover loads, the designed clothbound cover is shown, then the real one crossfades in
//    (CachedCoverImage); the hero uses the cached tile as its placeholder.
// ---------------------------------------------------------------------------

/** Pure URL helpers: canonical (size-free) sources and their tile / hero variants. */
object CoverUrls {
    private const val OL_COVERS = "https://covers.openlibrary.org/"
    private const val OL_ID_PREFIX = "https://covers.openlibrary.org/b/id/"
    private val OL_SIZED = Regex("^(https://covers\\.openlibrary\\.org/[ab]/[A-Za-z]+/[^/?#]+)-[SMLsml]\\.jpg(\\?.*)?$")

    /** https, no Google page-curl; null for blank values. Local (content:/file:) URIs are kept as they are. */
    fun normalize(raw: String?): String? {
        val s = raw?.trim().orEmpty()
        if (s.isEmpty() || s == "null") return null
        val https = if (s.startsWith("http://")) "https://" + s.substring(7) else s
        return https.replace("&edge=curl", "")
    }

    /** Open Library covers come in S / M / L: "-M" for tiles, "-L" for the hero. Other URLs are size-free. */
    fun sized(url: String, large: Boolean): String {
        val m = OL_SIZED.matchEntire(url) ?: return url
        val suffix = if (large) "-L.jpg" else "-M.jpg"
        return m.groupValues[1] + suffix + m.groupValues[2]
    }

    fun cleanIsbn(isbn: String): String {
        val clean = isbn.filter { it.isDigit() || it == 'X' || it == 'x' }.uppercase()
        return if (clean.length == 10 || clean.length == 13) clean else ""
    }

    fun isbnSource(isbn: String): String? {
        val clean = cleanIsbn(isbn)
        if (clean.isEmpty()) return null
        return OL_COVERS + "b/isbn/" + clean + "-L.jpg?default=false"
    }

    fun idSource(coverId: Long): String = OL_ID_PREFIX + coverId + "-L.jpg"

    fun isOpenLibraryId(url: String): Boolean = url.startsWith(OL_ID_PREFIX)

    fun memoryKey(book: BookVolume): String = "b:" + book.id

    /** The book's own sources, best first: its stored cover URL, then Open Library by ISBN. */
    fun naturalSources(book: BookVolume): List<String> =
        listOfNotNull(normalize(book.customCoverUrl), isbnSource(book.isbn)).map { sized(it, true) }.distinct()

    /** Changes when the book's own sources change, so an old "no cover" note stops applying. */
    fun signature(book: BookVolume): Int = naturalSources(book).joinToString("|").hashCode()

    /** Canonical sources to try in order: the remembered working one first, then the natural ones. */
    fun sources(book: BookVolume): List<String> {
        val natural = naturalSources(book)
        val remembered = CoverMemory.winner(memoryKey(book))
        if (remembered == null) return natural
        val usable = remembered in natural || isOpenLibraryId(remembered)
        return if (usable) (listOf(remembered) + natural).distinct() else natural
    }

    fun knownMissing(book: BookVolume): Boolean = CoverMemory.isKnownMissing(memoryKey(book), signature(book))

    /** The exact URLs to display for one size class, in order. Empty = show the designed cover only. */
    fun chain(book: BookVolume, large: Boolean): List<String> =
        if (knownMissing(book)) emptyList() else sources(book).map { sized(it, large) }.distinct()

    /** ISBN-only book whose Open Library cover ID is not known yet. */
    fun needsIsbnLookup(book: BookVolume): Boolean {
        if (normalize(book.customCoverUrl) != null) return false
        if (cleanIsbn(book.isbn).isEmpty()) return false
        val remembered = CoverMemory.winner(memoryKey(book))
        return remembered == null || !isOpenLibraryId(remembered)
    }

    /** Coil 2's HttpException reads "HTTP 404: Not Found". Only a real "not found" is remembered. */
    fun isMissing(t: Throwable?): Boolean {
        val msg = t?.message ?: return false
        return msg.startsWith("HTTP 404") || msg.startsWith("HTTP 410")
    }
}

/** The one place cover ImageRequests are built, so display and prefetch share memory and disk cache keys. */
object CoverRequests {
    /** Prefetch decode bounds: a tile is at most ~140 dp tall, the hero cover at most ~400 dp. */
    const val PREFETCH_TILE_PX = 512
    const val PREFETCH_HERO_PX = 1080

    /**
     * [maxPx] > 0 bounds the decode for a request that has no view to size it (prefetch); without it Coil decodes
     * the original image, and an Open Library "-L" scan can be thousands of pixels tall.
     */
    fun build(
        context: Context,
        url: String,
        placeholderKey: String? = null,
        inMemory: Boolean = true,
        maxPx: Int = 0
    ): ImageRequest {
        val builder = ImageRequest.Builder(context)
            .data(url)
            .memoryCacheKey(MemoryCache.Key(url))
            .diskCacheKey(url)
            .precision(Precision.INEXACT)
        if (!inMemory) {
            // Disk-only warm-up: skip the memory cache and decode tiny, the bytes on disk are what matter.
            builder.memoryCachePolicy(CachePolicy.DISABLED)
            builder.size(64) // kt_check:ignore (ImageRequest.Builder.size, a member)
        } else if (maxPx > 0) {
            builder.size(maxPx) // kt_check:ignore (ImageRequest.Builder.size, a member)
        }
        if (placeholderKey != null && placeholderKey != url) builder.placeholderMemoryCacheKey(MemoryCache.Key(placeholderKey))
        return builder.build()
    }
}

/** Persisted map book key → working cover source (or a dated "none found"), capped, not part of the backup. */
object CoverMemory {
    private const val PREFS = "pageswipe_v291_cover_urls"
    private const val KEY_MAP = "map"
    private const val KEY_POOL_WARMED = "pool_warmed"
    private const val CAP = 3000
    private const val MISSING_DAYS = 7L

    private val lock = Any()
    private val map = LinkedHashMap<String, String>(256, 0.75f, true)
    private var appContext: Context? = null

    @Volatile
    private var loaded = false

    @Volatile
    private var saveQueued = false

    fun loadInBackground(context: Context) {
        val app = context.applicationContext
        CoverPrefetch.scope.launch { load(app) }
    }

    /** Blocking read of the saved map; call off the main thread. */
    fun load(context: Context) {
        if (loaded) return
        val app = context.applicationContext
        val raw: String? = runCatching {
            app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_MAP, null)
        }.getOrNull()
        synchronized(lock) {
            if (loaded) return
            appContext = app
            if (raw != null) {
                for (line in raw.split('\n')) {
                    val tab = line.indexOf('\t')
                    if (tab > 0 && tab < line.length - 1) map[line.substring(0, tab)] = line.substring(tab + 1)
                }
            }
            loaded = true
        }
    }

    /** Non-blocking: null until the map is loaded. */
    fun winner(key: String): String? {
        if (!loaded) return null
        val v = synchronized(lock) { map[key] } ?: return null
        return if (v.startsWith("https://")) v else null
    }

    fun isKnownMissing(key: String, signature: Int): Boolean {
        if (!loaded) return false
        val v = synchronized(lock) { map[key] } ?: return false
        if (!v.startsWith("!")) return false
        val parts = v.substring(1).split(':')
        val day = parts.getOrNull(0)?.toLongOrNull() ?: return false
        val sig = parts.getOrNull(1)?.toIntOrNull() ?: return false
        return sig == signature && today() - day < MISSING_DAYS
    }

    fun rememberWinner(context: Context, key: String, source: String) {
        if (!source.startsWith("https://")) return
        put(context, key, source)
    }

    fun rememberMissing(context: Context, key: String, signature: Int) {
        put(context, key, "!" + today() + ":" + signature)
    }

    /** True once per install: lets the pool saved by an older version be warmed a single time. */
    fun claimPoolWarm(context: Context): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_POOL_WARMED, false)) return false
        prefs.edit().putBoolean(KEY_POOL_WARMED, true).apply()
        return true
    }

    private fun today(): Long = System.currentTimeMillis() / 86_400_000L

    private fun put(context: Context, key: String, value: String) {
        load(context)
        synchronized(lock) {
            if (map[key] == value) return
            map[key] = value
            val iter = map.entries.iterator()
            while (map.size > CAP && iter.hasNext()) {
                iter.next()
                iter.remove()
            }
        }
        scheduleSave()
    }

    private fun scheduleSave() {
        if (saveQueued) return
        saveQueued = true
        CoverPrefetch.scope.launch {
            delay(1500L)
            saveQueued = false
            save()
        }
    }

    private fun save() {
        val app = appContext ?: return
        val text: String = synchronized(lock) { map.entries.joinToString("\n") { e -> e.key + "\t" + e.value } }
        runCatching {
            app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_MAP, text).apply()
        }
    }
}

/**
 * Low-priority background cover warm-up. Deck and For You covers jump the queue and land in memory;
 * pool covers go to disk only. At most 4 loads at a time (2 for the pool), de-duplicated per session.
 */
object CoverPrefetch {
    private const val MAX_WORKERS = 4
    private const val MAX_LOW_WORKERS = 2
    private const val DONE_CAP = 4000
    private const val POOL_TILE_CAP = 60
    private const val POOL_HERO_CAP = 24

    internal val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private class Task(val book: BookVolume, val large: Boolean, val inMemory: Boolean, val key: String, val low: Boolean)

    private val lock = Any()
    private val high = ArrayList<Task>()
    private val low = ArrayList<Task>()
    private val pending = HashSet<String>()
    private val done = LinkedHashSet<String>()
    private val lookups = HashMap<String, Deferred<String?>>()
    private var running = 0
    private var runningLow = 0

    /** Deck / visible rows: into memory, ahead of pool work. */
    fun prefetchVisible(context: Context, books: List<BookVolume>, large: Boolean) {
        submit(context, books, large, inMemory = true, lowPriority = false)
    }

    /** Book Supply pool: disk only, behind everything visible. Tiles for most, the hero size for the first few. */
    fun prefetchPool(context: Context, books: List<BookVolume>) {
        submit(context, books.take(POOL_TILE_CAP), large = false, inMemory = false, lowPriority = true)
        submit(context, books.take(POOL_HERO_CAP), large = true, inMemory = false, lowPriority = true)
    }

    private fun submit(context: Context, books: List<BookVolume>, large: Boolean, inMemory: Boolean, lowPriority: Boolean) {
        if (books.isEmpty()) return
        val app = context.applicationContext
        synchronized(lock) {
            for (b in books) {
                val key = b.id + "|" + (b.customCoverUrl ?: "") + "|" + b.isbn + (if (large) "|L" else "|M") + (if (inMemory) "|m" else "|d")
                if (key in pending || key in done) continue
                pending.add(key)
                val task = Task(b, large, inMemory, key, lowPriority)
                if (lowPriority) low.add(task) else high.add(task)
            }
        }
        pump(app)
    }

    private fun pump(app: Context) {
        val toRun = ArrayList<Task>()
        synchronized(lock) {
            while (running < MAX_WORKERS) {
                val next: Task? = if (high.isNotEmpty()) {
                    high.removeAt(0)
                } else if (low.isNotEmpty() && runningLow < MAX_LOW_WORKERS) {
                    low.removeAt(0)
                } else {
                    null
                }
                if (next == null) break
                running += 1
                if (next.low) runningLow += 1
                toRun.add(next)
            }
        }
        for (task in toRun) {
            scope.launch {
                val finished: Boolean = runCatching { runTask(app, task) }.getOrDefault(false)
                synchronized(lock) {
                    running -= 1
                    if (task.low) runningLow -= 1
                    pending.remove(task.key)
                    if (finished) {
                        done.add(task.key)
                        val iter = done.iterator()
                        while (done.size > DONE_CAP && iter.hasNext()) {
                            iter.next()
                            iter.remove()
                        }
                    }
                }
                pump(app)
            }
        }
    }

    /** Walks the book's source chain once; remembers the winner or a definite "no cover". False = try again later. */
    private suspend fun runTask(app: Context, task: Task): Boolean {
        CoverMemory.load(app)
        val book = task.book
        if (CoverUrls.needsIsbnLookup(book)) resolveIsbnCover(app, book)
        if (CoverUrls.knownMissing(book)) return true
        val sources = CoverUrls.sources(book)
        if (sources.isEmpty()) return true
        val naturalFirst = CoverUrls.naturalSources(book).firstOrNull()
        val loader = app.imageLoader
        for (source in sources) {
            val url = CoverUrls.sized(source, task.large)
            val maxPx = if (task.large) CoverRequests.PREFETCH_HERO_PX else CoverRequests.PREFETCH_TILE_PX
            val result = loader.execute(CoverRequests.build(app, url, null, task.inMemory, maxPx))
            if (result is SuccessResult) {
                if (source != naturalFirst) CoverMemory.rememberWinner(app, CoverUrls.memoryKey(book), source)
                return true
            }
            // Offline, timeout or rate limit: stop here and let a later pass retry.
            if (!CoverUrls.isMissing((result as? ErrorResult)?.throwable)) return false
        }
        CoverMemory.rememberMissing(app, CoverUrls.memoryKey(book), CoverUrls.signature(book))
        return true
    }

    /** ISBN → Open Library cover ID, once per ISBN per session (shared by display and prefetch). */
    suspend fun resolveIsbnCover(context: Context, book: BookVolume): String? {
        val app = context.applicationContext
        val isbn = CoverUrls.cleanIsbn(book.isbn)
        if (isbn.isEmpty()) return null
        val job: Deferred<String?> = synchronized(lock) {
            lookups.getOrPut(isbn) {
                scope.async {
                    val outcome = runCatching { lookupCoverId(isbn) }
                    // Offline, a timeout or a rate limit is not an answer: forget it so a later look can retry.
                    if (outcome.isFailure) synchronized(lock) { lookups.remove(isbn) }
                    val id: Long? = outcome.getOrNull()
                    if (id != null && id > 0L) CoverUrls.idSource(id) else null
                }
            }
        }
        val source: String? = job.await()
        if (source != null) CoverMemory.rememberWinner(app, CoverUrls.memoryKey(book), source)
        return source
    }

    private fun lookupCoverId(isbn: String): Long? {
        val conn = (URL("https://openlibrary.org/isbn/" + isbn + ".json").openConnection() as HttpURLConnection).apply {
            connectTimeout = 7000
            readTimeout = 7000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "LeafwhirlAndroid/2.9 (covers)")
            setRequestProperty("Accept", "application/json")
        }
        try {
            val code = conn.responseCode
            // 404 = no such edition (a real answer); anything else that is not 2xx is a transient failure.
            if (code == 404) return null
            if (code !in 200..299) throw java.io.IOException("HTTP $code")
            val body = conn.inputStream.use { it.readBytes().decodeToString() }
            val covers = JSONObject(body).optJSONArray("covers") ?: return null
            for (i in 0 until covers.length()) {
                val id = covers.optLong(i, -1L)
                if (id > 0L) return id
            }
            return null
        } finally {
            conn.disconnect()
        }
    }
}

/** Warms the given covers once the list settles (keyed on the book ids, so recompositions are free). */
@Composable
fun CoverPrefetchEffect(books: List<BookVolume>, large: Boolean) {
    val context = LocalContext.current
    val key = books.joinToString("|") { it.id }
    LaunchedEffect(key, large) {
        if (books.isEmpty()) return@LaunchedEffect
        delay(350L)
        CoverPrefetch.prefetchVisible(context, books, large)
    }
}

/**
 * The real cover over the designed one: the designed cover is drawn at once, the photo crossfades in on
 * top (instantly from the memory cache), and the designed layer is dropped once the photo is settled.
 * A failing URL moves on to the next source once; an ISBN-only book is resolved to its cover ID.
 */
@Composable
fun CachedCoverImage(
    book: BookVolume,
    large: Boolean,
    modifier: Modifier = Modifier,
    designed: @Composable () -> Unit
) {
    val context = LocalContext.current
    val chain: List<String> = remember(book.id, book.customCoverUrl, book.isbn, large) { CoverUrls.chain(book, large) }
    var tried by remember(chain) { mutableIntStateOf(0) }
    var missingCount by remember(chain) { mutableIntStateOf(0) }
    var extra by remember(chain) { mutableStateOf<String?>(null) }
    var askResolve by remember(chain) { mutableStateOf(false) }
    var revealed by remember(chain) { mutableStateOf(false) }
    var settled by remember(chain) { mutableStateOf(false) }
    val candidates: List<String> = remember(chain, extra) {
        val e = extra
        if (e == null || e in chain) chain else chain + e
    }
    val url: String? = candidates.getOrNull(tried)

    Box(modifier = modifier) {
        if (!settled) designed()
        if (url != null) {
            val placeholderKey: String? = if (large) CoverUrls.sized(url, false).takeIf { it != url } else null
            val request = remember(url, placeholderKey) { CoverRequests.build(context, url, placeholderKey) }
            AsyncImage(
                model = request,
                contentDescription = book.title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                onSuccess = { state ->
                    if (state.result.dataSource == DataSource.MEMORY_CACHE) settled = true else revealed = true
                    val canonical = CoverUrls.sized(url, true)
                    if (canonical != CoverUrls.naturalSources(book).firstOrNull()) {
                        val app = context.applicationContext
                        val memKey = CoverUrls.memoryKey(book)
                        CoverPrefetch.scope.launch { CoverMemory.rememberWinner(app, memKey, canonical) }
                    }
                },
                onError = { state ->
                    if (CoverUrls.isMissing(state.result.throwable)) missingCount += 1
                    if (tried + 1 < candidates.size) {
                        tried += 1
                    } else if (!askResolve && extra == null && CoverUrls.cleanIsbn(book.isbn).isNotEmpty()) {
                        askResolve = true
                    } else if (missingCount >= candidates.size) {
                        val app = context.applicationContext
                        val memKey = CoverUrls.memoryKey(book)
                        val sig = CoverUrls.signature(book)
                        CoverPrefetch.scope.launch { CoverMemory.rememberMissing(app, memKey, sig) }
                    }
                }
            )
        }
    }

    LaunchedEffect(askResolve) {
        if (!askResolve) return@LaunchedEffect
        val source = CoverPrefetch.resolveIsbnCover(context, book)
        if (source != null) {
            val sized = CoverUrls.sized(source, large)
            if (sized !in chain) {
                extra = sized
                tried = chain.size
            }
        } else if (missingCount >= chain.size && chain.isNotEmpty()) {
            val app = context.applicationContext
            val memKey = CoverUrls.memoryKey(book)
            val sig = CoverUrls.signature(book)
            CoverPrefetch.scope.launch { CoverMemory.rememberMissing(app, memKey, sig) }
        }
    }
    LaunchedEffect(revealed) {
        if (revealed) {
            delay(450L)
            settled = true
        }
    }
}
