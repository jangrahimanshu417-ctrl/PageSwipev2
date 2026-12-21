package com.pageswipe.app

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.animation.animateContentSize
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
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
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** A classic on the Daily Serial shelf (Project Gutenberg ebook [id], verified). */
internal class SerialBook(
    val id: Int,
    val title: String,
    val author: String,
    val year: Int,
    val hook: String,
    val approxWords: Int,
)

/** The curated shelf: public-domain classics with strong chapter-end hooks. Hooks are our own words, spoiler-free. */
internal object SerialShelf {
    val books: List<SerialBook> = listOf(
        SerialBook(2852, "The Hound of the Baskervilles", "Arthur Conan Doyle", 1902, "A family curse, a fog-bound moor and something that howls at night.", 59000),
        SerialBook(244, "A Study in Scarlet", "Arthur Conan Doyle", 1887, "Holmes and Watson meet, and a word scrawled on a wall starts everything.", 43000),
        SerialBook(2097, "The Sign of the Four", "Arthur Conan Doyle", 1890, "Every year a single pearl arrives by post, from someone who will not be named.", 43000),
        SerialBook(3289, "The Valley of Fear", "Arthur Conan Doyle", 1915, "A coded warning reaches Baker Street one morning too late.", 58000),
        SerialBook(139, "The Lost World", "Arthur Conan Doyle", 1912, "A reporter joins an expedition to a plateau the modern world forgot.", 75000),
        SerialBook(345, "Dracula", "Bram Stoker", 1897, "A young solicitor travels to a castle whose host is never seen by day.", 160000),
        SerialBook(155, "The Moonstone", "Wilkie Collins", 1868, "A sacred diamond vanishes on a birthday night, and every witness tells it differently.", 196000),
        SerialBook(583, "The Woman in White", "Wilkie Collins", 1859, "A midnight road, a woman dressed all in white, and a secret worth a fortune.", 246000),
        SerialBook(120, "Treasure Island", "Robert Louis Stevenson", 1883, "An old sea captain, a map, and a ship's cook who smiles a little too much.", 67000),
        SerialBook(43, "Strange Case of Dr Jekyll and Mr Hyde", "Robert Louis Stevenson", 1886, "Why does a respected doctor shield a man everyone loathes on sight?", 26000),
        SerialBook(421, "Kidnapped", "Robert Louis Stevenson", 1886, "Cheated of his inheritance, a young man wakes up in chains at sea.", 86000),
        SerialBook(35, "The Time Machine", "H. G. Wells", 1895, "A dinner guest returns from the far future with a strange white flower.", 32000),
        SerialBook(36, "The War of the Worlds", "H. G. Wells", 1898, "Something lands on Horsell Common, and it is still too hot to touch.", 60000),
        SerialBook(5230, "The Invisible Man", "H. G. Wells", 1897, "A stranger wrapped in bandages takes a room at the inn and refuses to be seen.", 49000),
        SerialBook(84, "Frankenstein", "Mary Shelley", 1818, "A student learns how to give life, and then runs from what he has made.", 75000),
        SerialBook(558, "The Thirty-Nine Steps", "John Buchan", 1915, "A stranger is murdered in Hannay's flat, and the whole country hunts Hannay.", 41000),
        SerialBook(98, "A Tale of Two Cities", "Charles Dickens", 1859, "A man recalled to life after eighteen years, and two cities near revolution.", 135000),
        SerialBook(1400, "Great Expectations", "Charles Dickens", 1861, "A frightened boy helps a convict in a churchyard, and his life is quietly rewritten.", 183000),
        SerialBook(60, "The Scarlet Pimpernel", "Baroness Orczy", 1905, "Someone keeps smuggling the condemned out of Paris. Nobody knows who.", 81000),
        SerialBook(103, "Around the World in Eighty Days", "Jules Verne", 1873, "A precise gentleman bets his fortune on circling the globe to the minute.", 63000),
        SerialBook(95, "The Prisoner of Zenda", "Anthony Hope", 1894, "An Englishman who looks exactly like a king is asked to take his place.", 56000),
        SerialBook(175, "The Phantom of the Opera", "Gaston Leroux", 1911, "A voice in the walls of the Paris Opera keeps its own box and makes its own rules.", 85000),
        SerialBook(2166, "King Solomon's Mines", "H. Rider Haggard", 1885, "An old map drawn in blood points across the desert to a fabled treasure.", 80000),
        SerialBook(17455, "The Poison Tree", "Bankim Chandra Chatterjee", 1884, "A storm, a rescued orphan girl, and a happy Bengal household about to change.", 70000),
        SerialBook(7166, "The Home and the World", "Rabindranath Tagore", 1919, "A wife steps out of seclusion and into the orbit of a magnetic patriot.", 80000),
    )

    fun byId(id: Int): SerialBook? = books.firstOrNull { it.id == id }
}

internal object SerialKeys {
    const val BOOK = "serial_book"
    fun part(id: Int) = "serial_part_$id"
    fun done(id: Int) = "serial_done_$id"
    fun day(id: Int) = "serial_day_$id"
    fun scrollPart(id: Int) = "serial_scroll_part_$id"
    fun scroll(id: Int) = "serial_scroll_$id"
}

/** Where the reader is in one book: the current part, whether it was finished, and the day it became current. */
internal class SerialProgress(val part: Int, val done: Boolean, val day: Long) {
    /** A finished part rolls over to the next one on a later day: one new part per day, never skipped. */
    fun effective(today: Long): SerialProgress =
        if (done && today > day) SerialProgress(part + 1, false, today) else this

    fun save(prefs: SharedPreferences, id: Int) {
        val e = prefs.edit()
        if (part > 0) e.putInt(SerialKeys.part(id), part) else e.remove(SerialKeys.part(id))
        if (done) e.putBoolean(SerialKeys.done(id), true) else e.remove(SerialKeys.done(id))
        e.putLong(SerialKeys.day(id), day)
        e.apply()
    }

    companion object {
        fun load(prefs: SharedPreferences, id: Int): SerialProgress = SerialProgress(
            prefs.getInt(SerialKeys.part(id), 0).coerceAtLeast(0),
            prefs.getBoolean(SerialKeys.done(id), false),
            prefs.getLong(SerialKeys.day(id), 0L),
        )
    }
}

/** A downloaded, cleaned book split into ~5-minute parts. */
internal class SerialText(val id: Int, val paragraphs: List<String>, val starts: IntArray) {
    val partCount: Int get() = starts.size

    fun part(index: Int): List<String> {
        if (index < 0 || index >= starts.size) return emptyList()
        val from = starts[index]
        val to = if (index + 1 < starts.size) starts[index + 1] else paragraphs.size
        return paragraphs.subList(from, to)
    }
}

/** Download, cleaning, splitting and caching. Everything here runs on Dispatchers.IO. */
internal object SerialStore {
    private const val USER_AGENT = "Mozilla/5.0 (Linux; Android) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36 Leafwhirl/2.7"
    private const val TARGET_WORDS = 1250
    private const val PARTS_VERSION = 1

    @Volatile
    private var memory: SerialText? = null

    private fun dir(context: Context) = File(context.filesDir, "serial")
    private fun textFile(context: Context, id: Int) = File(dir(context), "$id.txt")
    private fun partsFile(context: Context, id: Int) = File(dir(context), "$id.parts$PARTS_VERSION")

    fun isDownloaded(context: Context, id: Int): Boolean {
        val f = textFile(context, id)
        return f.exists() && f.length() > 2_000L
    }

    fun cachedPartCount(context: Context, id: Int): Int = try {
        val f = partsFile(context, id)
        if (f.exists()) f.readText().split(",").count { it.isNotBlank() } else 0
    } catch (_: Exception) {
        0
    }

    /** Short reason for the last failed download, shown under the retry button (e.g. "HTTP 403 · gutenberg.org"). */
    @Volatile
    var lastError: String = ""

    /** Gutenberg's mirror folder for an ebook number: 2852 -> "2/8/5/2852", 35 -> "3/35", 7 -> "0/7". */
    private fun mirrorDir(id: Int): String {
        val digits = id.toString()
        if (digits.length == 1) return "0/$digits"
        val parents = digits.dropLast(1).toCharArray().joinToString("/")
        return "$parents/$digits"
    }

    /**
     * Every place the book can come from, main site first. The mirrors live on other domains, so the book can still
     * arrive when one network can't reach gutenberg.org. Plain-http mirrors are allowed only for these hosts
     * (res/xml/network_security_config.xml); the texts are public domain and nothing personal is sent.
     */
    private fun sourcesFor(id: Int): List<String> {
        val d = mirrorDir(id)
        return listOf(
            "https://www.gutenberg.org/cache/epub/$id/pg$id.txt",
            "https://www.gutenberg.org/ebooks/$id.txt.utf-8",
            "https://gutenberg.pglaf.org/cache/epub/$id/pg$id.txt",
            "https://gutenberg.pglaf.org/$d/$id-0.txt",
            "https://mirror.cs.odu.edu/gutenberg/cache/epub/$id/pg$id.txt",
            "https://mirror.cs.odu.edu/gutenberg/$d/$id-0.txt",
            "https://mirror.cs.odu.edu/gutenberg/$d/$id.txt",
            "http://aleph.gutenberg.org/cache/epub/$id/pg$id.txt",
            "http://aleph.gutenberg.org/$d/$id-0.txt",
            "http://mirrors.xmission.com/gutenberg/$d/$id-0.txt",
            "http://mirrors.xmission.com/gutenberg/$d/$id.txt",
            "http://www.mirrorservice.org/sites/ftp.ibiblio.org/pub/docs/books/gutenberg/$d/$id-0.txt",
            "http://mirror.csclub.uwaterloo.ca/gutenberg/$d/$id-0.txt",
            "http://gutenberg.readingroo.ms/$d/$id-0.txt",
        )
    }

    /** Short host name for error lines ("gutenberg.org", "pglaf.org"). */
    private fun shortHost(url: String): String = try {
        val h = URL(url).host
        val parts = h.split('.')
        if (parts.size >= 2) parts.takeLast(2).joinToString(".") else h
    } catch (_: Exception) {
        "?"
    }

    /** Downloads the book once from Project Gutenberg, trying several addresses. Returns false when offline or on failure. */
    fun download(context: Context, id: Int): Boolean {
        if (isDownloaded(context, id)) return true
        lastError = ""
        var raw: String? = null
        var firstError = ""
        val failedHosts = LinkedHashSet<String>()
        for ((index, url) in sourcesFor(id).withIndex()) {
            raw = fetch(url)
            if (raw != null && !looksLikeGutenbergText(raw)) {
                lastError = "Not a book file · ${shortHost(url)}"
                raw = null
            }
            if (raw != null) break
            if (firstError.isEmpty()) firstError = lastError
            failedHosts.add(shortHost(url))
            if (index == 0) {
                try {
                    Thread.sleep(600L)
                } catch (_: InterruptedException) {
                    return false
                }
            }
        }
        if (raw == null) {
            val others = failedHosts.size - 1
            lastError = if (others > 0) "$firstError · and $others mirror sites also failed" else firstError
            return false
        }
        val cleaned = try {
            clean(raw)
        } catch (e: Exception) {
            lastError = "Couldn't prepare the text (${e.javaClass.simpleName})"
            return false
        }
        if (cleaned.length < 2_000) {
            lastError = "The downloaded text looked too short"
            return false
        }
        return try {
            val d = dir(context)
            if (!d.exists()) d.mkdirs()
            val tmp = File(d, "$id.tmp")
            tmp.writeText(cleaned)
            val target = textFile(context, id)
            if (!tmp.renameTo(target)) {
                target.writeText(cleaned)
                tmp.delete()
            }
            partsFile(context, id).delete()
            true
        } catch (e: Exception) {
            lastError = "Couldn't save the book on this phone"
            false
        }
    }

    /** A real Gutenberg text has its start marker near the top and is long enough to be a book. */
    private fun looksLikeGutenbergText(text: String): Boolean =
        text.length > 20_000 && (text.contains("*** START OF") || text.contains("***START OF") || text.contains("Project Gutenberg"))

    /** GET with manual redirects (also across hosts), a browser-like agent, and a check that we got text, not a web page. */
    private fun fetch(startUrl: String): String? {
        var url = startUrl
        var hops = 0
        while (hops < 6) {
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", USER_AGENT)
                    setRequestProperty("Accept", "text/plain,*/*;q=0.8")
                    setRequestProperty("Accept-Language", "en")
                    connectTimeout = 12_000
                    readTimeout = 40_000
                    instanceFollowRedirects = false
                }
                val code = conn.responseCode
                if (code in 300..399) {
                    val loc = conn.getHeaderField("Location")
                    if (loc.isNullOrBlank()) {
                        lastError = "HTTP $code · ${URL(url).host}"
                        return null
                    }
                    var next = URL(URL(url), loc).toString()
                    if (next.startsWith("http://") && URL(next).host.endsWith("gutenberg.org") && !URL(next).host.startsWith("aleph")) {
                        next = "https://" + next.removePrefix("http://")
                    }
                    url = next
                    hops++
                    continue
                }
                if (code != 200) {
                    lastError = "HTTP $code · ${URL(url).host}"
                    return null
                }
                val bytes = conn.inputStream.use { it.readBytes() }
                val text = bytes.decodeToString()
                val head = text.take(600).lowercase()
                if (head.contains("<!doctype html") || head.contains("<html")) {
                    lastError = "Got a web page instead of the book · ${URL(url).host}"
                    return null
                }
                return text
            } catch (e: java.net.UnknownHostException) {
                lastError = "No internet, or this network blocks ${runCatching { URL(url).host }.getOrDefault("the site")}"
                return null
            } catch (e: java.net.SocketTimeoutException) {
                lastError = "The connection timed out · ${runCatching { URL(url).host }.getOrDefault("?")}"
                return null
            } catch (e: javax.net.ssl.SSLException) {
                lastError = "Secure connection failed (${e.javaClass.simpleName}) · ${runCatching { URL(url).host }.getOrDefault("?")}"
                return null
            } catch (e: Exception) {
                lastError = "${e.javaClass.simpleName}${e.message?.let { ": " + it.take(60) } ?: ""} · ${runCatching { URL(url).host }.getOrDefault("?")}"
                return null
            } finally {
                conn?.disconnect()
            }
        }
        lastError = "Too many redirects"
        return null
    }

    private val CREDIT_PREFIXES = listOf(
        "Produced by", "E-text prepared by", "This eBook was produced", "This ebook was produced", "Transcribed from",
        "Transcriber", "[Transcriber", "Updated editions", "Note: Project Gutenberg", "HTML version by", "Etext prepared by",
    )

    /** Strips the Gutenberg header/footer and front-matter credits, and rebuilds paragraphs from wrapped lines. */
    fun clean(raw: String): String {
        val lines = raw.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n').split('\n')
        var start = 0
        for (i in lines.indices) {
            val l = lines[i].trimStart()
            if (l.startsWith("*** START OF") || l.startsWith("***START OF")) {
                start = i + 1
                break
            }
        }
        var end = lines.size
        for (i in start until lines.size) {
            val l = lines[i].trimStart()
            if (l.startsWith("*** END OF") || l.startsWith("***END OF") ||
                l.startsWith("End of the Project Gutenberg") || l.startsWith("End of Project Gutenberg")
            ) {
                end = i
                break
            }
        }
        val paragraphs = ArrayList<String>()
        val block = ArrayList<String>()
        val italics = Regex("_([^_\\n]+)_")
        val spaces = Regex("[ \\t]+")
        fun flush() {
            if (block.isEmpty()) return
            val trimmed = block.map { it.trim() }.filter { it.isNotEmpty() }
            block.clear()
            if (trimmed.isEmpty()) return
            val shortLines = trimmed.size >= 2 && trimmed.all { it.length <= 55 }
            if (shortLines && trimmed.size <= 3 && morningIsHeading(trimmed[0])) {
                for (t in trimmed) paragraphs.add(t.replace(italics, "$1"))
                return
            }
            val joined = if (shortLines) trimmed.joinToString("\n") else trimmed.joinToString(" ")
            val p = joined.replace(italics, "$1").replace(spaces, " ").trim()
            if (p.isEmpty()) return
            if (p.startsWith("[Illustration") && p.endsWith("]")) return
            paragraphs.add(p)
        }
        for (i in start until end) {
            val line = lines[i]
            if (line.isBlank()) flush() else block.add(line)
        }
        flush()
        // Front-matter credits and licence notes.
        var dropped = 0
        while (paragraphs.isNotEmpty() && dropped < 12) {
            val first = paragraphs[0]
            if (CREDIT_PREFIXES.any { first.startsWith(it) } || first.contains("Project Gutenberg") || first.contains("gutenberg.org")) {
                paragraphs.removeAt(0)
                dropped++
            } else {
                break
            }
        }
        // A table of contents near the start reads badly as prose: skip it up to the first heading that opens real text.
        val limit = minOf(paragraphs.size, 80)
        var c = -1
        for (i in 0 until limit) {
            val t = paragraphs[i].trim().trimEnd('.', ':').lowercase()
            if (t == "contents" || t == "table of contents") {
                c = i
                break
            }
        }
        if (c >= 0) {
            var j = c + 1
            while (j < paragraphs.size - 1 && j - c < 200) {
                if (paragraphs[j].length < 80 && paragraphs[j + 1].length >= 200) break
                j++
            }
            if (j < paragraphs.size - 1) {
                var keepFrom = j
                if (j - 1 > c && morningIsHeading(paragraphs[j - 1]) && (j - 2 <= c || !morningIsHeading(paragraphs[j - 2]))) {
                    keepFrom = j - 1
                }
                for (k in (keepFrom - 1) downTo c) paragraphs.removeAt(k)
            }
        }
        return paragraphs.joinToString("\n\n")
    }

    /**
     * Deterministic ~5-minute parts: about [TARGET_WORDS] words, cut only at paragraph ends; when a chapter heading
     * falls within ±30% of the target, the cut goes there instead.
     */
    fun computeStarts(paragraphs: List<String>): IntArray {
        val n = paragraphs.size
        if (n == 0) return IntArray(0)
        val words = IntArray(n) { morningWordCount(paragraphs[it]) }
        val heading = BooleanArray(n) { morningIsHeading(paragraphs[it]) }
        val low = (TARGET_WORDS * 0.7f).toInt()
        val high = (TARGET_WORDS * 1.3f).toInt()
        val starts = ArrayList<Int>()
        starts.add(0)
        var acc = 0
        for (i in 0 until n - 1) {
            acc += words[i]
            val next = i + 1
            var cut = false
            if (acc >= low && heading[next] && !heading[i]) {
                cut = true
            } else if (acc >= TARGET_WORDS) {
                var ahead = acc
                var j = next
                var found = false
                while (j < n && ahead <= high) {
                    if (heading[j] && !heading[j - 1]) {
                        found = true
                        break
                    }
                    ahead += words[j]
                    j++
                }
                if (!found) cut = true
            }
            if (cut) {
                starts.add(next)
                acc = 0
            }
        }
        if (starts.size >= 2) {
            val last = starts[starts.size - 1]
            var tail = 0
            for (k in last until n) tail += words[k]
            if (tail < 350) starts.removeAt(starts.size - 1)
        }
        return starts.toIntArray()
    }

    /** Loads the cleaned text and its cached part boundaries (computing them once). */
    fun load(context: Context, id: Int): SerialText? {
        memory?.let { if (it.id == id) return it }
        if (!isDownloaded(context, id)) return null
        return try {
            val text = textFile(context, id).readText()
            val paragraphs = text.split("\n\n").filter { it.isNotBlank() }
            if (paragraphs.isEmpty()) return null
            val pf = partsFile(context, id)
            var starts: IntArray? = null
            if (pf.exists()) {
                val parsed = pf.readText().split(",").mapNotNull { it.trim().toIntOrNull() }
                if (parsed.isNotEmpty() && parsed[0] == 0 && parsed.all { it in paragraphs.indices }) starts = parsed.toIntArray()
            }
            val finalStarts = starts ?: computeStarts(paragraphs).also { computed ->
                try {
                    pf.writeText(computed.joinToString(","))
                } catch (_: Exception) {
                }
            }
            if (finalStarts.isEmpty()) return null
            SerialText(id, paragraphs, finalStarts).also { memory = it }
        } catch (_: Exception) {
            null
        }
    }
}

private enum class SerialStatus { NONE, LOADING, FAILED, READY }

/** Daily Serial card: today's ~5-minute part of a chosen classic, downloaded once and read offline. */
@Composable
fun DailySerialCard(
    palette: ThemePalette,
    calmMotion: Boolean,
    onReadingLogged: (Int, Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val prefs = remember { morningPrefs(context) }
    var bookId by remember { mutableIntStateOf(prefs.getInt(SerialKeys.BOOK, 0)) }
    var status by remember { mutableStateOf(SerialStatus.NONE) }
    var serial by remember { mutableStateOf<SerialText?>(null) }
    var progress by remember { mutableStateOf(SerialProgress(0, false, 0L)) }
    var reloadTick by remember { mutableIntStateOf(0) }
    var showShelf by remember { mutableStateOf(false) }
    // v3.5: an open story stays open if Android recreates the screen.
    var reading by rememberSaveable { mutableStateOf(false) }
    var openCount by remember { mutableIntStateOf(0) }
    var firstDownload by remember { mutableStateOf(false) }

    LaunchedEffect(bookId, reloadTick) {
        if (bookId <= 0) {
            status = SerialStatus.NONE
            serial = null
            return@LaunchedEffect
        }
        status = SerialStatus.LOADING
        val id = bookId
        firstDownload = withContext(Dispatchers.IO) { !SerialStore.isDownloaded(context, id) }
        val loaded = withContext(Dispatchers.IO) {
            try {
                if (SerialStore.download(context, id)) SerialStore.load(context, id) else null
            } catch (_: Exception) {
                null
            }
        }
        if (loaded == null) {
            status = SerialStatus.FAILED
            serial = null
        } else {
            val today = morningToday()
            val stored = SerialProgress.load(prefs, id)
            val eff = if (stored.day == 0L) SerialProgress(stored.part, stored.done, today) else stored.effective(today)
            if (eff !== stored) eff.save(prefs, id)
            progress = eff
            serial = loaded
            status = SerialStatus.READY
        }
    }

    val book = SerialShelf.byId(bookId)
    val cardModifier = if (calmMotion) modifier else modifier.animateContentSize()
    MorningCardShell(palette, "Daily serial", cardModifier) {
        val s = serial
        if (book == null) {
            Text(
                text = "A classic, five minutes a day",
                color = palette.primaryText,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 21.sp
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Pick a book with a cliffhanger at every turn. A new part arrives each morning.",
                color = palette.secondaryText,
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                fontSize = 14.sp,
                lineHeight = 20.sp
            )
            Spacer(Modifier.height(14.dp))
            MorningButton(palette, "Choose a classic") { showShelf = true }
        } else {
            Text(
                text = book.title,
                color = palette.primaryText,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 21.sp,
                lineHeight = 26.sp
            )
            Text(
                text = book.author,
                color = palette.secondaryText,
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                fontSize = 14.sp
            )
            Spacer(Modifier.height(10.dp))
            when (status) {
                SerialStatus.NONE, SerialStatus.LOADING -> {
                    Text(
                        text = if (firstDownload) "Fetching the book from Project Gutenberg (first time only)…" else "Opening your book…",
                        color = palette.secondaryText,
                        fontFamily = FontFamily.Serif,
                        fontStyle = FontStyle.Italic,
                        fontSize = 14.sp
                    )
                }
                SerialStatus.FAILED -> {
                    Text(
                        text = "We couldn't fetch the book just now. Check your connection and try again — it only needs downloading once.",
                        color = palette.secondaryText,
                        fontFamily = FontFamily.Serif,
                        fontSize = 14.sp,
                        lineHeight = 20.sp
                    )
                    val reason = SerialStore.lastError
                    if (reason.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Details: $reason",
                            color = palette.secondaryText.copy(alpha = 0.75f),
                            fontSize = 11.sp,
                            lineHeight = 15.sp
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MorningButton(palette, "Try again") { reloadTick += 1 }
                        MorningButton(palette, "Change book", filled = false) { showShelf = true }
                    }
                }
                SerialStatus.READY -> {
                    if (s != null) {
                        val total = s.partCount
                        if (progress.part >= total) {
                            Text(
                                text = "You've read every part. What a finish!",
                                color = palette.primaryText,
                                fontFamily = FontFamily.Serif,
                                fontSize = 15.sp
                            )
                            Spacer(Modifier.height(12.dp))
                            MorningButton(palette, "Choose your next classic") { showShelf = true }
                        } else {
                            val partParas = remember(s, progress.part) { s.part(progress.part) }
                            val partWords = remember(partParas) { partParas.sumOf { morningWordCount(it) } }
                            val teaser = remember(partParas) {
                                val first = partParas.firstOrNull { !morningIsHeading(it) && it.length > 40 } ?: ""
                                if (first.length > 200) first.take(197).trimEnd() + "…" else first
                            }
                            Text(
                                text = "Part ${progress.part + 1} of $total · about ${morningMinutes(partWords)} min",
                                color = palette.accentGold,
                                fontFamily = FontFamily.Serif,
                                fontSize = 13.sp
                            )
                            if (teaser.isNotEmpty()) {
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = teaser,
                                    color = palette.primaryText.copy(alpha = 0.86f),
                                    fontFamily = FontFamily.Serif,
                                    fontStyle = FontStyle.Italic,
                                    fontSize = 15.sp,
                                    lineHeight = 23.sp,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.height(14.dp))
                            if (!progress.done) {
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    MorningButton(palette, if (progress.part == 0) "Start reading" else "Read today's part") {
                                        openCount += 1
                                        reading = true
                                    }
                                    MorningButton(palette, "Change book", filled = false) { showShelf = true }
                                }
                            } else {
                                val hasNext = progress.part + 1 < total
                                Text(
                                    text = if (hasNext) "Part ${progress.part + 2} arrives tomorrow" else "That was the final part.",
                                    color = palette.secondaryText,
                                    fontFamily = FontFamily.Serif,
                                    fontStyle = FontStyle.Italic,
                                    fontSize = 14.sp
                                )
                                Spacer(Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    if (hasNext) {
                                        MorningButton(palette, "Can't wait? Read the next part", filled = false) {
                                            val next = SerialProgress(progress.part + 1, false, morningToday())
                                            next.save(prefs, book.id)
                                            progress = next
                                            openCount += 1
                                            reading = true
                                        }
                                    } else {
                                        MorningButton(palette, "Choose your next classic") { showShelf = true }
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = "Change book",
                                    color = palette.accentGold,
                                    fontFamily = FontFamily.Serif,
                                    fontSize = 13.sp,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable(role = Role.Button) { showShelf = true }
                                        .padding(vertical = 6.dp, horizontal = 2.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    val s = serial
    if (reading && book != null && s != null && progress.part < s.partCount) {
        val partIndex = progress.part
        val total = s.partCount
        val paragraphs = s.part(partIndex)
        val savedScroll = if (prefs.getInt(SerialKeys.scrollPart(book.id), -1) == partIndex) prefs.getInt(SerialKeys.scroll(book.id), 0) else 0
        key(openCount, partIndex) {
            MorningReader(
                palette = palette,
                text = MorningText(
                    kicker = "Daily serial · Part ${partIndex + 1} of $total",
                    title = book.title,
                    byline = book.author,
                    source = "Part ${partIndex + 1} of $total · about ${morningMinutes(paragraphs.sumOf { morningWordCount(it) })} min",
                    paragraphs = paragraphs,
                ),
                onClose = { reading = false },
                onReadingLogged = onReadingLogged,
                initialScroll = savedScroll,
                onScrollSaved = { px ->
                    if (progress.done && progress.part == partIndex) {
                        prefs.edit().remove(SerialKeys.scrollPart(book.id)).remove(SerialKeys.scroll(book.id)).apply()
                    } else {
                        prefs.edit().putInt(SerialKeys.scrollPart(book.id), partIndex).putInt(SerialKeys.scroll(book.id), px).apply()
                    }
                },
                onReachedEnd = {
                    if (progress.part == partIndex && !progress.done) {
                        val finished = SerialProgress(partIndex, true, morningToday())
                        finished.save(prefs, book.id)
                        progress = finished
                    }
                },
                footer = { finish ->
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        if (partIndex + 1 < total) {
                            Text(
                                text = "Part ${partIndex + 2} arrives tomorrow",
                                color = palette.secondaryText,
                                fontFamily = FontFamily.Serif,
                                fontStyle = FontStyle.Italic,
                                fontSize = 15.sp,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(12.dp))
                            MorningButton(palette, "Can't wait? Read the next part", filled = false) {
                                finish()
                                val next = SerialProgress(partIndex + 1, false, morningToday())
                                next.save(prefs, book.id)
                                progress = next
                                openCount += 1
                                reading = true
                            }
                        } else {
                            Text(
                                text = "The end of ${book.title}.",
                                color = palette.primaryText,
                                fontFamily = FontFamily.Serif,
                                fontSize = 16.sp,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(12.dp))
                            MorningButton(palette, "Choose your next classic") {
                                finish()
                                showShelf = true
                            }
                        }
                    }
                }
            )
        }
    }

    if (showShelf) {
        SerialShelfDialog(
            palette = palette,
            currentId = bookId,
            onPick = { picked ->
                showShelf = false
                if (picked.id != bookId) {
                    prefs.edit().putInt(SerialKeys.BOOK, picked.id).apply()
                    serial = null
                    bookId = picked.id
                } else {
                    reloadTick += 1
                }
            },
            onDismiss = { showShelf = false }
        )
    }
}

@Composable
private fun SerialShelfDialog(
    palette: ThemePalette,
    currentId: Int,
    onPick: (SerialBook) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val prefs = remember { morningPrefs(context) }
    var partCounts by remember { mutableStateOf<Map<Int, Int>>(emptyMap()) }
    LaunchedEffect(Unit) {
        partCounts = withContext(Dispatchers.IO) {
            val m = HashMap<Int, Int>()
            for (b in SerialShelf.books) {
                val c = SerialStore.cachedPartCount(context, b.id)
                if (c > 0) m[b.id] = c
            }
            m
        }
    }
    // v3.4: landscape and wide windows set the shelf in two columns (a short phone screen sees twice as many books).
    val screen = LocalScreenShape.current
    val twoCol = screen.isLandscape && screen.widthDp >= 700f
    FoldSafeDialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(palette.pageSurface, palette.pageSecondary)))
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Column(
                    Modifier
                        .widthIn(max = if (twoCol) 1040.dp else 640.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = if (screen.isShortLandscape) 8.dp else 16.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "The serial shelf",
                            color = palette.primaryText,
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 24.sp,
                            modifier = Modifier.weight(1f)
                        )
                        Box(
                            Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable(role = Role.Button, onClick = onDismiss),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close", tint = palette.secondaryText)
                        }
                    }
                    Text(
                        text = "Public-domain classics, five minutes a day. Your place in each book is kept if you switch.",
                        color = palette.secondaryText,
                        fontFamily = FontFamily.Serif,
                        fontStyle = FontStyle.Italic,
                        fontSize = 14.sp,
                        lineHeight = 20.sp
                    )
                    Spacer(Modifier.height(14.dp))
                    val bookCard: @Composable (SerialBook, Modifier) -> Unit = { b, cardModifier ->
                        val started = prefs.getInt(SerialKeys.part(b.id), 0)
                        val partsKnown = partCounts[b.id] ?: 0
                        val approxParts = ((b.approxWords + 625) / 1250).coerceAtLeast(1)
                        val status = when {
                            b.id == currentId && partsKnown > 0 -> "Reading now · part ${(started + 1).coerceAtMost(partsKnown)} of $partsKnown"
                            started > 0 && partsKnown > 0 -> "Part ${(started + 1).coerceAtMost(partsKnown)} of $partsKnown"
                            else -> "About $approxParts parts"
                        }
                        val shape = RoundedCornerShape(16.dp)
                        Column(
                            cardModifier
                                .padding(bottom = 10.dp)
                                .clip(shape)
                                .background(palette.cardSurface)
                                .border(
                                    1.dp,
                                    if (b.id == currentId) palette.accentGold else palette.accentGold.copy(alpha = 0.25f),
                                    shape
                                )
                                .clickable(role = Role.Button) { onPick(b) }
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                        ) {
                            Text(
                                text = b.title,
                                color = palette.primaryText,
                                fontFamily = FontFamily.Serif,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 17.sp
                            )
                            Text(
                                text = "${b.author} · ${b.year}",
                                color = palette.secondaryText,
                                fontFamily = FontFamily.Serif,
                                fontSize = 13.sp
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = b.hook,
                                color = palette.primaryText.copy(alpha = 0.85f),
                                fontFamily = FontFamily.Serif,
                                fontStyle = FontStyle.Italic,
                                fontSize = 14.sp,
                                lineHeight = 20.sp
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = status,
                                color = palette.accentGold,
                                fontFamily = FontFamily.Serif,
                                fontSize = 12.sp
                            )
                        }
                    }
                    if (twoCol) {
                        for (pair in SerialShelf.books.chunked(2)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                for (b in pair) bookCard(b, Modifier.weight(1f))
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    } else {
                        for (b in SerialShelf.books) bookCard(b, Modifier.fillMaxWidth())
                    }
                    Text(
                        text = MORNING_CREDIT,
                        color = palette.secondaryText.copy(alpha = 0.75f),
                        fontFamily = FontFamily.Serif,
                        fontStyle = FontStyle.Italic,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 16.dp)
                    )
                }
            }
        }
    }
}
