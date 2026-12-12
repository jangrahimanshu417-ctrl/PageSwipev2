package com.pageswipe.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

// ---------------------------------------------------------------------------
// v3.0.0 Book Pharmacy rotation engine: every tap on a feeling hands over something
// the reader has not read yet. Three sources, mixed:
//   1. the bundled library (assets/pharmacy/pharmacy.json),
//   2. downloaded story packs (StoryPacks.cachedJson, same schema, de-duplicated by id),
//   3. stories written fresh on the phone (FreshStories), kept in filesDir/pharmacy_fresh.json.
// History lives in the Morning prefs (backed up with MorningContent.exportJson); the fresh
// stories ride along in the same backup block ("pharmFresh").
// ---------------------------------------------------------------------------

/** One line of the Read list. */
internal class PharmacyReadItem(
    val feelingKey: String,
    val feelingLabel: String,
    val story: PharmacyStory,
    val time: Long,
    val favourite: Boolean,
)

/** What to hand over next: a story, or "write a fresh one" ([writeFresh]); both empty = nothing to give. */
internal class PharmacyPlan(val story: PharmacyStory?, val writeFresh: Boolean)

/** Counts and recents for the Pharmacy home. */
internal class PharmacyHomeStats(
    val readCounts: Map<String, Int>,
    val mostChosen: String?,
    val recent: List<PharmacyReadItem>,
    val totalRead: Int,
    val favourites: Set<String>,
) {
    companion object {
        val EMPTY = PharmacyHomeStats(emptyMap(), null, emptyList(), 0, emptySet())
    }
}

internal class PharmacyFreshEntry(val key: String, val story: PharmacyStory, val time: Long)

internal object PharmacyEngine {
    private const val HIST_PREFIX = "pharm_hist_"
    private const val TAPS_PREFIX = "pharm_taps_"
    private const val SEEN_PREFIX = "pharm_story_seen_"
    private const val LAST_PREFIX = "pharm_story_last_"
    private const val KEY_FAV = "pharm_fav"
    private const val HIST_CAP = 300
    private const val FRESH_FILE = "pharmacy_fresh.json"
    private const val FRESH_CAP = 300
    private const val BACKUP_FIELD = "pharmFresh"
    const val FRESH_SOURCE = "Written fresh for you"

    private val lock = Any()

    @Volatile
    private var merged: List<PharmacyFeeling>? = null

    @Volatile
    private var mergedStamp: Long = Long.MIN_VALUE

    @Volatile
    private var freshCache: ArrayList<PharmacyFreshEntry>? = null

    // ---- Sources ----------------------------------------------------------------------------------------------

    private val mergeLock = Any()

    /** Library + downloaded packs in file order, de-duplicated by id. Off the main thread; merged once per pack file. */
    fun feelings(context: Context): List<PharmacyFeeling> = synchronized(mergeLock) { feelingsLocked(context) }

    private fun feelingsLocked(context: Context): List<PharmacyFeeling> {
        val library = PharmacyLibrary.load(context)
        val packs: String? = try {
            StoryPacks.cachedJson(context)
        } catch (_: Exception) {
            null
        }
        val stamp: Long = if (packs == null) 0L else (packs.length.toLong() shl 32) xor (packs.hashCode().toLong() and 0xffffffffL)
        val done = merged
        if (done != null && mergedStamp == stamp) return done
        if (library.isEmpty() && packs == null) return library
        if (packs == null) {
            merged = library
            mergedStamp = stamp
            return library
        }
        val result = try {
            mergePacks(library, JSONObject(packs))
        } catch (_: Exception) {
            library
        }
        merged = result
        mergedStamp = stamp
        return result
    }

    private fun mergePacks(library: List<PharmacyFeeling>, root: JSONObject): List<PharmacyFeeling> {
        val seenIds = HashSet<String>()
        for (f in library) for (s in f.stories) seenIds.add(s.id)
        val extra = LinkedHashMap<String, ArrayList<PharmacyStory>>()
        val labels = HashMap<String, String>()
        val iter = root.keys()
        while (iter.hasNext()) {
            val k = iter.next()
            val o = root.optJSONObject(k) ?: continue
            val arr = o.optJSONArray("stories") ?: continue
            val list = extra.getOrPut(k) { ArrayList() }
            for (i in 0 until arr.length()) {
                val s = arr.optJSONObject(i) ?: continue
                val story = PharmacyLibrary.parseStory(s, k, i) ?: continue
                if (story.id.startsWith("fresh-")) continue
                if (!seenIds.add(story.id)) continue
                list.add(
                    PharmacyStory(
                        id = story.id,
                        title = story.title,
                        source = story.source,
                        paragraphs = story.paragraphs,
                        takeaway = story.takeaway,
                        tryThis = story.tryThis,
                        isDose = story.isDose,
                        isArrival = true,
                    )
                )
            }
            val label = o.optString("label").trim()
            if (label.isNotEmpty()) labels[k] = label
        }
        val out = ArrayList<PharmacyFeeling>()
        for (f in library) {
            val more = extra.remove(f.key)
            if (more.isNullOrEmpty()) {
                out.add(f)
            } else {
                out.add(PharmacyFeeling(f.key, f.label, f.stories + more, f.later))
            }
        }
        for ((k, list) in extra) {
            if (list.isEmpty()) continue
            out.add(PharmacyFeeling(k, labels[k] ?: PharmacyGuide.labelFor(k), list, emptyList()))
        }
        return out
    }

    // ---- History ----------------------------------------------------------------------------------------------

    /** (id, time) pairs, oldest first; each id at most once (its latest reading). */
    private fun history(context: Context, key: String): ArrayList<Pair<String, Long>> {
        val out = ArrayList<Pair<String, Long>>()
        val raw = morningPrefs(context).getString(HIST_PREFIX + key, null) ?: return out
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val e = arr.optJSONArray(i) ?: continue
                val id = e.optString(0)
                if (id.isBlank()) continue
                out.add(Pair(id, e.optLong(1, 0L)))
            }
        } catch (_: Exception) {
        }
        return out
    }

    private fun historyKeys(context: Context): List<String> {
        val out = ArrayList<String>()
        for (k in morningPrefs(context).all.keys) if (k.startsWith(HIST_PREFIX)) out.add(k.removePrefix(HIST_PREFIX))
        return out
    }

    /**
     * Records a reading: the Read list, the "already read" set (library and pack items) and, when [countTap], the
     * tap counter that paces stories, pocket doses and fresh stories.
     */
    fun record(context: Context, feelingKey: String, story: PharmacyStory, countTap: Boolean) {
        synchronized(lock) {
            val prefs = morningPrefs(context)
            val hist = history(context, feelingKey)
            hist.removeAll { it.first == story.id }
            hist.add(Pair(story.id, System.currentTimeMillis()))
            while (hist.size > HIST_CAP) hist.removeAt(0)
            val arr = JSONArray()
            for (h in hist) {
                val e = JSONArray()
                e.put(h.first)
                e.put(h.second)
                arr.put(e)
            }
            val editor = prefs.edit()
            editor.putString(HIST_PREFIX + feelingKey, arr.toString())
            if (!story.isFresh) {
                val seen = HashSet<String>(prefs.getStringSet(SEEN_PREFIX + feelingKey, null) ?: emptySet())
                seen.add(story.id)
                editor.putStringSet(SEEN_PREFIX + feelingKey, seen)
            }
            editor.putString(LAST_PREFIX + feelingKey, story.id)
            if (countTap) editor.putInt(TAPS_PREFIX + feelingKey, prefs.getInt(TAPS_PREFIX + feelingKey, 0) + 1)
            // Pre-2.8.1 passage history (indices into the old passages); no longer meaningful.
            editor.remove("pharm_seen_$feelingKey").remove("pharm_last_$feelingKey")
            editor.apply()
        }
        PharmacyLibrary.noteRecent(context, story.id)
    }

    // v3.2.1: ids of pack stories handed over while still unread in this app session ("New arrival" line).
    private val newArrivals: MutableSet<String> = java.util.Collections.synchronizedSet(HashSet<String>())

    /** True while a downloaded-pack story is being read for the first time (this session). */
    fun isNewArrival(id: String): Boolean = id in newArrivals

    private fun arrivalPlan(story: PharmacyStory): PharmacyPlan {
        if (story.isArrival) newArrivals.add(story.id)
        return PharmacyPlan(story, false)
    }

    /**
     * The plan for the next tap on [feeling]:
     * - unread items first (never a repeat until every library and pack item of the feeling was read);
     * - taps run in threes: a full story, then a fresh story when [freshAvailable] (else another full story),
     *   then a pocket dose; [doseOnly] asks for a pocket dose now;
     * - everything read: a fresh story when available, else the least recently read item.
     */
    fun plan(context: Context, feeling: PharmacyFeeling, freshAvailable: Boolean, doseOnly: Boolean, avoidId: String?): PharmacyPlan {
        val prefs = morningPrefs(context)
        val taps = prefs.getInt(TAPS_PREFIX + feeling.key, 0)
        val seen: Set<String> = prefs.getStringSet(SEEN_PREFIX + feeling.key, null) ?: emptySet()
        val last = prefs.getString(LAST_PREFIX + feeling.key, null)
        val unread = feeling.stories.filter { it.id !in seen && it.id != avoidId && it.id != last }
        // v3.2.1: unread stories from downloaded packs come first, so a new month's stories are met straight away.
        val arrivals = unread.filter { it.isArrival }
        if (doseOnly) {
            val arrivalDoses = arrivals.filter { it.isDose }
            if (arrivalDoses.isNotEmpty()) return arrivalPlan(arrivalDoses[kotlin.random.Random.nextInt(arrivalDoses.size)])
            val doses = unread.filter { it.isDose }
            if (doses.isNotEmpty()) return PharmacyPlan(doses[kotlin.random.Random.nextInt(doses.size)], false)
            val lruDose = leastRecent(context, feeling, feeling.stories.filter { it.isDose }, avoidId)
            if (lruDose != null) return PharmacyPlan(lruDose, false)
        }
        if (unread.isEmpty()) {
            return if (freshAvailable) PharmacyPlan(null, true) else PharmacyPlan(leastRecent(context, feeling, feeling.stories, avoidId), false)
        }
        val slot = taps % 3
        val wantDose = slot == 2
        if (arrivals.isNotEmpty()) {
            var fresh = arrivals.filter { it.isDose == wantDose }
            if (fresh.isEmpty()) fresh = arrivals
            return arrivalPlan(fresh[kotlin.random.Random.nextInt(fresh.size)])
        }
        if (freshAvailable && slot == 1 && !doseOnly) return PharmacyPlan(null, true)
        var pool = unread.filter { it.isDose == wantDose }
        if (pool.isEmpty()) pool = unread
        return PharmacyPlan(pool[kotlin.random.Random.nextInt(pool.size)], false)
    }

    /** The least recently read item of [feeling] (never-read items first), avoiding [avoidId] when possible. */
    fun leastRecentOf(context: Context, feeling: PharmacyFeeling, avoidId: String?): PharmacyStory? =
        leastRecent(context, feeling, feeling.stories, avoidId)

    private fun leastRecent(context: Context, feeling: PharmacyFeeling, candidates: List<PharmacyStory>, avoidId: String?): PharmacyStory? {
        if (candidates.isEmpty()) return null
        val times = HashMap<String, Long>()
        for (h in history(context, feeling.key)) times[h.first] = h.second
        val last = morningPrefs(context).getString(LAST_PREFIX + feeling.key, null)
        var pool = candidates.filter { it.id != avoidId && it.id != last }
        if (pool.isEmpty()) pool = candidates.filter { it.id != avoidId }
        if (pool.isEmpty()) pool = candidates
        var best: PharmacyStory? = null
        var bestTime = Long.MAX_VALUE
        for (s in pool.shuffled()) {
            val t = times[s.id] ?: 0L
            if (t < bestTime) {
                bestTime = t
                best = s
            }
        }
        return best
    }

    /** Titles of the last [limit] readings in a feeling, newest first (for FreshStories avoidTitles). */
    fun recentTitles(context: Context, feeling: PharmacyFeeling, limit: Int): List<String> {
        val hist = history(context, feeling.key)
        val out = ArrayList<String>()
        for (i in hist.indices.reversed()) {
            if (out.size >= limit) break
            val s = find(context, feeling.key, hist[i].first) ?: continue
            if (s.title.isNotBlank()) out.add(s.title)
        }
        return out
    }

    /** A story by id in a feeling: library, packs or the fresh store. */
    fun find(context: Context, feelingKey: String, id: String): PharmacyStory? {
        if (id.startsWith("fresh-")) {
            val fresh = freshEntries(context)
            for (e in fresh) if (e.story.id == id) return e.story
            return null
        }
        val f = feelings(context).firstOrNull { it.key == feelingKey } ?: return null
        return f.stories.firstOrNull { it.id == id }
    }

    // ---- Favourites ------------------------------------------------------------------------------------------

    private fun favToken(feelingKey: String, id: String) = "$feelingKey|$id"

    fun favourites(context: Context): Set<String> = morningPrefs(context).getStringSet(KEY_FAV, null)?.toSet() ?: emptySet()

    fun isFavourite(favs: Set<String>, feelingKey: String, id: String): Boolean = favToken(feelingKey, id) in favs

    /** Toggles the heart; returns the new set. */
    fun toggleFavourite(context: Context, feelingKey: String, id: String): Set<String> {
        val prefs = morningPrefs(context)
        val set = HashSet<String>(prefs.getStringSet(KEY_FAV, null) ?: emptySet())
        val token = favToken(feelingKey, id)
        if (!set.remove(token)) set.add(token)
        if (set.isEmpty()) prefs.edit().remove(KEY_FAV).apply() else prefs.edit().putStringSet(KEY_FAV, set).apply()
        return set
    }

    // ---- Read list and home stats ----------------------------------------------------------------------------

    /** Everything read, newest first (one line per story). Off the main thread. */
    fun readList(context: Context): List<PharmacyReadItem> {
        val feelings = feelings(context)
        val byKey = HashMap<String, PharmacyFeeling>()
        for (f in feelings) byKey[f.key] = f
        val fresh = HashMap<String, PharmacyStory>()
        for (e in freshEntries(context)) fresh[e.story.id] = e.story
        val favs = favourites(context)
        val out = ArrayList<PharmacyReadItem>()
        for (key in historyKeys(context)) {
            val f = byKey[key]
            val label = f?.label ?: PharmacyGuide.labelFor(key)
            val ids = HashMap<String, PharmacyStory>()
            if (f != null) for (s in f.stories) ids[s.id] = s
            for (h in history(context, key)) {
                val story = (if (h.first.startsWith("fresh-")) fresh[h.first] else ids[h.first]) ?: continue
                out.add(PharmacyReadItem(key, label, story, h.second, isFavourite(favs, key, story.id)))
            }
        }
        out.sortByDescending { it.time }
        return out
    }

    fun homeStats(context: Context, feelings: List<PharmacyFeeling>): PharmacyHomeStats {
        val prefs = morningPrefs(context)
        val counts = HashMap<String, Int>()
        var best: String? = null
        var bestCount = 0
        for (f in feelings) {
            val hist = history(context, f.key)
            val ids = HashSet<String>()
            for (h in hist) ids.add(h.first)
            val seen = prefs.getStringSet(SEEN_PREFIX + f.key, null)
            if (seen != null) ids.addAll(seen)
            counts[f.key] = ids.size
            val chosen = prefs.getInt(TAPS_PREFIX + f.key, 0) + hist.size
            if (chosen > bestCount) {
                bestCount = chosen
                best = f.key
            }
        }
        val all = readList(context)
        return PharmacyHomeStats(counts, if (bestCount >= 2) best else null, all.take(4), all.size, favourites(context))
    }

    // ---- Fresh store -----------------------------------------------------------------------------------------

    private fun freshFile(context: Context) = File(context.applicationContext.filesDir, FRESH_FILE)

    private fun freshEntries(context: Context): List<PharmacyFreshEntry> {
        synchronized(lock) {
            freshCache?.let { return ArrayList(it) }
            val list = ArrayList<PharmacyFreshEntry>()
            try {
                val file = freshFile(context)
                if (file.isFile) parseFresh(JSONArray(file.readBytes().decodeToString()), list)
            } catch (_: Exception) {
            }
            freshCache = list
            return ArrayList(list)
        }
    }

    private fun parseFresh(arr: JSONArray, into: ArrayList<PharmacyFreshEntry>) {
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id")
            val key = o.optString("key")
            if (!id.startsWith("fresh-") || key.isBlank()) continue
            val pArr = o.optJSONArray("paragraphs") ?: continue
            val paragraphs = ArrayList<String>()
            for (j in 0 until pArr.length()) {
                val p = pArr.optString(j).trim()
                if (p.isNotEmpty()) paragraphs.add(p)
            }
            if (paragraphs.isEmpty()) continue
            val story = PharmacyStory(
                id = id,
                title = o.optString("title"),
                source = FRESH_SOURCE,
                paragraphs = paragraphs,
                takeaway = o.optString("take"),
                tryThis = o.optString("try"),
                isDose = false,
                isFresh = true,
            )
            into.add(PharmacyFreshEntry(key, story, o.optLong("t", 0L)))
        }
    }

    private fun freshToJson(list: List<PharmacyFreshEntry>): JSONArray {
        val arr = JSONArray()
        for (e in list) {
            val o = JSONObject()
            o.put("id", e.story.id)
            o.put("key", e.key)
            o.put("title", e.story.title)
            val p = JSONArray()
            for (s in e.story.paragraphs) p.put(s)
            o.put("paragraphs", p)
            o.put("take", e.story.takeaway)
            o.put("try", e.story.tryThis)
            o.put("t", e.time)
            arr.put(o)
        }
        return arr
    }

    private fun writeFresh(context: Context, list: List<PharmacyFreshEntry>) {
        try {
            val file = freshFile(context)
            if (list.isEmpty()) {
                file.delete()
                return
            }
            val tmp = File(file.parentFile, "$FRESH_FILE.tmp")
            tmp.writeBytes(freshToJson(list).toString().encodeToByteArray())
            if (!tmp.renameTo(file)) {
                file.writeBytes(tmp.readBytes())
                tmp.delete()
            }
        } catch (_: Exception) {
        }
    }

    /** Keeps a freshly written story (id "fresh-<feeling>-<timestamp>") so it stays in the Read list. Off the main thread. */
    fun saveFresh(context: Context, feelingKey: String, fresh: FreshStory): PharmacyStory {
        val now = System.currentTimeMillis()
        val story = PharmacyStory(
            id = "fresh-$feelingKey-$now",
            title = fresh.title,
            source = FRESH_SOURCE,
            paragraphs = fresh.paragraphs.map { it.trim() }.filter { it.isNotEmpty() },
            takeaway = fresh.take,
            tryThis = fresh.tryThis,
            isDose = false,
            isFresh = true,
        )
        synchronized(lock) {
            val list = ArrayList(freshEntries(context))
            list.add(PharmacyFreshEntry(feelingKey, story, now))
            if (list.size > FRESH_CAP) {
                val favs = favourites(context)
                val iter = list.iterator()
                var extra = list.size - FRESH_CAP
                while (iter.hasNext() && extra > 0) {
                    val e = iter.next()
                    if (e.story.id != story.id && !isFavourite(favs, e.key, e.story.id)) {
                        iter.remove()
                        extra--
                    }
                }
            }
            freshCache = list
            writeFresh(context, list)
        }
        return story
    }

    /** Backup hook (MorningContent.exportJson): the fresh stories ride in the Morning block. */
    fun exportFreshInto(context: Context, out: JSONObject) {
        try {
            val list = freshEntries(context)
            if (list.isNotEmpty()) out.put(BACKUP_FIELD, freshToJson(list))
        } catch (_: Exception) {
        }
    }

    /** Restore hook (MorningContent.importJson). A backup without fresh stories leaves the device's own untouched. */
    fun importFreshFrom(context: Context, json: JSONObject) {
        try {
            val arr = json.optJSONArray(BACKUP_FIELD) ?: return
            val list = ArrayList<PharmacyFreshEntry>()
            parseFresh(arr, list)
            synchronized(lock) {
                freshCache = list
                writeFresh(context, list)
            }
        } catch (_: Exception) {
        }
    }
}
