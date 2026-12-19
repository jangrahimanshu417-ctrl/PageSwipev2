package com.pageswipe.app

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Book Pharmacy story packs: extra stories published on the developer's GitHub Pages site, so new
 * stories arrive without an app update. Format: docs/pharmacy/packs/README.md.
 *
 * Downloaded packs are kept one file per pack in filesDir/pharmacy_packs/, and all of them are merged
 * into ONE JSON object in filesDir/pharmacy_packs.json with the same schema as assets/pharmacy/pharmacy.json
 * (feeling key -> {"label", "stories"}). Nothing about the reader is sent: these are plain file downloads.
 */
internal object StoryPacks {
    private const val BASE_URL = "https://jangrahimanshu417-ctrl.github.io/PageSwipev2/pharmacy/packs/"
    private const val INDEX_FILE = "index.json"
    /** The newest index.json "version" this app understands; a newer index leaves the phone's packs as they are. */
    private const val INDEX_VERSION = 1
    private const val MERGED_FILE = "pharmacy_packs.json"
    private const val PACK_DIR = "pharmacy_packs"
    private const val PREFS = "pageswipe_story_packs"
    private const val KEY_LAST_REFRESH = "last_refresh_ms"
    private const val KEY_LAST_FAILURE = "last_failure_ms"
    private const val REFRESH_EVERY_MS = 24L * 60L * 60L * 1000L
    private const val RETRY_AFTER_FAILURE_MS = 3L * 60L * 60L * 1000L
    private const val MAX_STORIES = 5_000
    private const val MAX_INDEX_BYTES = 256 * 1024
    private const val MAX_PACK_BYTES = 8 * 1024 * 1024
    private const val MAX_PACKS = 200
    private const val USER_AGENT = "Leafwhirl/3.0 (Android; story packs)"

    private val packIdPattern = Regex("^[A-Za-z0-9._-]{1,64}$")
    private val feelingKeyPattern = Regex("^[a-z][a-z0-9_]{0,31}$")
    private val refreshLock = Mutex()
    /** Guards replacing or deleting the merged file (refresh on IO versus [discardMerged] from the engine). */
    private val mergedFileLock = Any()

    @Volatile private var memo: String? = null
    @Volatile private var memoStamp: Long = -1L

    /** The merged packs as a JSON object string (pharmacy.json schema, stories only), or null if none are stored. */
    fun cachedJson(context: Context): String? {
        return try {
            val file = File(context.applicationContext.filesDir, MERGED_FILE)
            if (!file.isFile || file.length() < 2L) return null
            val stamp = file.lastModified() xor file.length()
            val cached = memo
            if (cached != null && memoStamp == stamp) return cached
            val text = file.readBytes().decodeToString()
            if (text.isBlank()) return null
            memo = text
            memoStamp = stamp
            text
        } catch (t: Throwable) {
            null
        }
    }

    /** Checks the pack index at most once per 24 h (a failed attempt may retry after 3 h). Never throws. */
    suspend fun refresh(context: Context) {
        val app = context.applicationContext ?: return
        if (!refreshLock.tryLock()) return
        try {
            withContext(Dispatchers.IO) { refreshBlocking(app) }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            // Never surface pack problems to the reader.
        } finally {
            refreshLock.unlock()
        }
    }

    private fun refreshBlocking(app: Context) {
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val last = prefs.getLong(KEY_LAST_REFRESH, 0L)
        val lastFailure = prefs.getLong(KEY_LAST_FAILURE, 0L)
        // Packs already on the phone always reach the merged file, even without a network check.
        if (!File(app.filesDir, MERGED_FILE).isFile && storedPackFiles(app).isNotEmpty()) rebuildMerged(app, null)
        if (last in 1L..now && now - last < REFRESH_EVERY_MS) return
        if (lastFailure in 1L..now && now - lastFailure < RETRY_AFTER_FAILURE_MS) return

        val indexText = download(BASE_URL + INDEX_FILE, MAX_INDEX_BYTES)
        val index = indexText?.let { parseIndex(it) }
        if (index == null) {
            prefs.edit().putLong(KEY_LAST_FAILURE, now).apply()
            return
        }
        // An index written for a newer app: keep every pack already here (never withdraw on a format we can't read).
        if (index === NEWER_INDEX) {
            prefs.edit().putLong(KEY_LAST_REFRESH, now).remove(KEY_LAST_FAILURE).apply()
            return
        }
        val entries = index.entries

        val dir = File(app.filesDir, PACK_DIR)
        if (!dir.isDirectory) dir.mkdirs()
        var changed = false
        var anyFailed = false
        for (entry in entries) {
            val target = File(dir, entry.id + ".json")
            // A stored pack that no longer parses (a damaged file) is downloaded again.
            if (target.isFile && target.length() > 2L && readPack(target) != null) continue
            val text = download(entry.url, MAX_PACK_BYTES)
            if (text == null) {
                anyFailed = true
                continue
            }
            // A pack with no usable stories is skipped (not retried); the owner publishes a fixed pack under a new id.
            val cleaned = cleanPack(text) ?: continue
            if (writeAtomically(dir, target, cleaned.toString())) {
                changed = true
            } else {
                anyFailed = true
            }
        }

        // A pack removed from index.json is withdrawn from the phone too (a listed pack with a bad url is kept);
        // half-written ".part" files left by an interrupted write are cleared.
        val listed = index.listed.map { "$it.json" }.toHashSet()
        dir.listFiles()?.forEach { file ->
            if (file.isFile && file.name.endsWith(".json") && file.name !in listed) {
                if (file.delete()) changed = true
            } else if (file.isFile && file.name.endsWith(".part")) {
                file.delete()
            }
        }

        if (changed) rebuildMerged(app, entries.map { it.id })
        // A failed pack download is retried after the short failure back-off instead of a whole day.
        if (anyFailed) {
            prefs.edit().putLong(KEY_LAST_FAILURE, now).apply()
        } else {
            prefs.edit().putLong(KEY_LAST_REFRESH, now).remove(KEY_LAST_FAILURE).apply()
        }
    }

    private class PackEntry(val id: String, val url: String)

    /** The packs to fetch ([entries]) and every pack id the index still lists ([listed]; these are never withdrawn). */
    private class PackIndex(val entries: List<PackEntry>, val listed: Set<String>)

    /** Marker for an index.json with a newer "version" than [INDEX_VERSION]. */
    private val NEWER_INDEX = PackIndex(emptyList(), emptySet())

    /**
     * Null when the index is unusable (not JSON, no version, no "packs" list, or a non-empty list in which no entry
     * is valid: a damaged upload must not withdraw every pack from the phone).
     */
    private fun parseIndex(text: String): PackIndex? {
        return try {
            val root = JSONObject(text)
            val version = root.optInt("version", 0)
            if (version < 1) return null
            if (version > INDEX_VERSION) return NEWER_INDEX
            val packs = root.optJSONArray("packs") ?: return null
            val out = ArrayList<PackEntry>()
            val seen = LinkedHashSet<String>()
            for (i in 0 until packs.length()) {
                if (seen.size >= MAX_PACKS) break
                val obj = packs.optJSONObject(i) ?: continue
                val id = cleanString(obj, "id")
                if (!packIdPattern.matches(id) || id.startsWith(".") || !seen.add(id)) continue
                val rel = cleanString(obj, "url").ifBlank { "$id.json" }
                val url = resolvePackUrl(rel) ?: continue
                out.add(PackEntry(id, url))
            }
            if (packs.length() > 0 && seen.isEmpty()) null else PackIndex(out, seen)
        } catch (t: Throwable) {
            null
        }
    }

    /**
     * Drops the merged file when it can no longer be read (PharmacyEngine found it damaged), so the next [refresh]
     * rebuilds it from the stored packs. Never throws.
     */
    fun discardMerged(context: Context, damaged: String) {
        try {
            // Only the damaged text that was read: a refresh may have just written a good file in its place.
            synchronized(mergedFileLock) {
                val file = File(context.applicationContext.filesDir, MERGED_FILE)
                if (file.isFile && file.readBytes().decodeToString() == damaged) file.delete()
            }
        } catch (t: Throwable) {
            // ignore
        }
        memo = null
        memoStamp = -1L
    }

    /** Only files inside the packs folder of the developer's site are ever fetched. */
    private fun resolvePackUrl(rel: String): String? {
        return try {
            val resolved = URL(URL(BASE_URL), rel).toString()
            if (resolved.startsWith(BASE_URL) && !resolved.contains("..") && resolved.endsWith(".json")) resolved else null
        } catch (t: Throwable) {
            null
        }
    }

    /** Validates a pack and returns a cleaned copy (only well-formed stories), or null when nothing usable is in it. */
    private fun cleanPack(text: String): JSONObject? {
        return try {
            val root = JSONObject(text)
            val out = JSONObject()
            var count = 0
            val keys = root.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                if (!feelingKeyPattern.matches(key)) continue
                val feeling = root.optJSONObject(key) ?: continue
                val stories = feeling.optJSONArray("stories") ?: continue
                val clean = JSONArray()
                for (i in 0 until stories.length()) {
                    val story = stories.optJSONObject(i) ?: continue
                    val ok = cleanStory(story) ?: continue
                    clean.put(ok)
                }
                if (clean.length() == 0) continue
                val label = cleanString(feeling, "label")
                val entry = JSONObject()
                if (label.isNotBlank()) entry.put("label", label)
                entry.put("stories", clean)
                out.put(key, entry)
                count += clean.length()
            }
            if (count == 0) null else out
        } catch (t: Throwable) {
            null
        }
    }

    private fun cleanStory(story: JSONObject): JSONObject? {
        val id = cleanString(story, "id")
        val title = cleanString(story, "title")
        val take = cleanString(story, "take")
        val tryThis = cleanString(story, "try")
        if (id.isBlank() || id.length > 80 || title.isBlank() || take.isBlank() || tryThis.isBlank()) return null
        val paragraphsIn = story.optJSONArray("paragraphs") ?: return null
        val paragraphs = JSONArray()
        var words = 0
        for (i in 0 until paragraphsIn.length()) {
            val p = if (paragraphsIn.isNull(i)) "" else paragraphsIn.optString(i, "").trim()
            if (p.isBlank()) continue
            paragraphs.put(p)
            words += p.split(' ', '\n', '\t').count { it.isNotBlank() }
        }
        if (paragraphs.length() == 0 || words < 30) return null
        val out = JSONObject()
        out.put("id", id)
        out.put("title", title)
        val source = cleanString(story, "source")
        if (source.isNotBlank()) out.put("source", source)
        out.put("paragraphs", paragraphs)
        out.put("take", take)
        out.put("try", tryThis)
        val kind = cleanString(story, "kind")
        if (kind == "dose" || kind == "story") out.put("kind", kind)
        return out
    }

    /** JSONObject.optString turns a JSON null into the text "null"; this does not. */
    private fun cleanString(obj: JSONObject, name: String): String =
        if (!obj.has(name) || obj.isNull(name)) "" else obj.optString(name, "").trim()

    private fun storedPackFiles(app: Context): List<File> {
        val dir = File(app.filesDir, PACK_DIR)
        val files = dir.listFiles() ?: return emptyList()
        return files.filter { it.isFile && it.name.endsWith(".json") && it.length() > 2L }
    }

    /**
     * Merges every stored pack into one object. Packs listed later in index.json count as newer and are
     * merged first, so they win when the 5,000-story cap is reached. Story ids are de-duplicated across packs.
     */
    private fun rebuildMerged(app: Context, order: List<String>?) {
        val files = storedPackFiles(app)
        val rank = HashMap<String, Int>()
        order?.forEachIndexed { index, id -> rank[id + ".json"] = index }
        val sorted = files.sortedWith(
            compareByDescending<File> { rank[it.name] ?: -1 }.thenByDescending { it.lastModified() }
        )
        val labels = LinkedHashMap<String, String>()
        val stories = LinkedHashMap<String, JSONArray>()
        val seenIds = HashSet<String>()
        var total = 0
        for (file in sorted) {
            if (total >= MAX_STORIES) break
            val pack = readPack(file) ?: continue
            val keys = pack.keys()
            while (keys.hasNext() && total < MAX_STORIES) {
                val key = keys.next()
                val feeling = pack.optJSONObject(key) ?: continue
                val arr = feeling.optJSONArray("stories") ?: continue
                val label = cleanString(feeling, "label")
                if (label.isNotBlank() && !labels.containsKey(key)) labels[key] = label
                val target = stories.getOrPut(key) { JSONArray() }
                for (i in 0 until arr.length()) {
                    if (total >= MAX_STORIES) break
                    val story = arr.optJSONObject(i) ?: continue
                    val id = cleanString(story, "id")
                    if (id.isBlank() || !seenIds.add(id)) continue
                    target.put(story)
                    total++
                }
            }
        }
        val merged = JSONObject()
        for ((key, arr) in stories) {
            if (arr.length() == 0) continue
            val entry = JSONObject()
            entry.put("label", labels[key] ?: key)
            entry.put("stories", arr)
            merged.put(key, entry)
        }
        val target = File(app.filesDir, MERGED_FILE)
        if (merged.length() == 0) {
            synchronized(mergedFileLock) { target.delete() }
            memo = null
            memoStamp = -1L
            return
        }
        val text = merged.toString()
        if (synchronized(mergedFileLock) { writeAtomically(app.filesDir, target, text) }) {
            memo = null
            memoStamp = -1L
        }
    }

    private fun readPack(file: File): JSONObject? =
        try {
            JSONObject(file.readBytes().decodeToString())
        } catch (t: Throwable) {
            null
        }

    private fun writeAtomically(dir: File, target: File, text: String): Boolean {
        return try {
            val tmp = File(dir, target.name + ".part")
            tmp.writeBytes(text.encodeToByteArray())
            // rename replaces the old file in one step, so a reader never finds it missing; delete first only if needed.
            if (tmp.renameTo(target)) {
                true
            } else {
                if (target.exists()) target.delete()
                if (tmp.renameTo(target)) {
                    true
                } else {
                    tmp.delete()
                    false
                }
            }
        } catch (t: Throwable) {
            false
        }
    }

    private fun download(url: String, maxBytes: Int): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/json,*/*;q=0.5")
                connectTimeout = 10_000
                readTimeout = 20_000
                useCaches = false
                instanceFollowRedirects = true
            }
            if (conn.responseCode != 200) return null
            val declared = conn.contentLength
            if (declared > maxBytes) return null
            val bytes = conn.inputStream.use { readCapped(it, maxBytes) } ?: return null
            val text = bytes.decodeToString().trim().removePrefix("\uFEFF")
            if (!text.startsWith("{")) null else text
        } catch (t: Throwable) {
            null
        } finally {
            try {
                conn?.disconnect()
            } catch (t: Throwable) {
                // ignore
            }
        }
    }

    private fun readCapped(input: InputStream, maxBytes: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            total += n
            if (total > maxBytes) return null
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }
}
