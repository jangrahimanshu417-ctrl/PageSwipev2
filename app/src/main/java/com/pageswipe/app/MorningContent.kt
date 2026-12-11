package com.pageswipe.app

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/**
 * v2.7 "Morning Edition" library content: Daily Serial, Short Story a Day, Book Pharmacy and Quick Read.
 * Everything persists in its own SharedPreferences file ("pageswipe_morning"); [exportJson]/[importJson]
 * carry all of it in the profile backup (v3.2.0: plus the Easter-egg prefs "leafwhirl_eggs", as "eggs").
 */
object MorningContent {
    internal const val PREFS = "pageswipe_morning"
    private const val EXPORT_VERSION = 1
    private const val EGG_PREFS = "leafwhirl_eggs"
    private const val EGG_SECRET_ROOM = "secret_room_found"
    private const val EGG_OWL_NIGHT = "owl_night"

    /** One short line for the Morning Edition entry card and calendar slot. Never throws; may return null. */
    fun todayHeadline(context: Context): String? {
        return try {
            serialHeadline(context) ?: storyHeadline(context)
        } catch (_: Throwable) {
            null
        }
    }

    private fun serialHeadline(context: Context): String? {
        val prefs = morningPrefs(context)
        val bookId = prefs.getInt(SerialKeys.BOOK, 0)
        if (bookId <= 0) return null
        val book = SerialShelf.byId(bookId) ?: return null
        if (!SerialStore.isDownloaded(context, bookId)) return null
        val total = SerialStore.cachedPartCount(context, bookId)
        val progress = SerialProgress.load(prefs, bookId).effective(morningToday())
        if (total > 0 && progress.part >= total) return null
        if (progress.done) return null
        return "Part ${progress.part + 1} of ${book.title} is waiting."
    }

    /** v2.8.1: today's serial instalment as (book title, 1-based part), or null. Never throws. */
    fun serialToday(context: Context): Pair<String, Int>? = try {
        val prefs = morningPrefs(context)
        val bookId = prefs.getInt(SerialKeys.BOOK, 0)
        val book = if (bookId > 0) SerialShelf.byId(bookId) else null
        if (book == null || !SerialStore.isDownloaded(context, bookId)) {
            null
        } else {
            val total = SerialStore.cachedPartCount(context, bookId)
            val progress = SerialProgress.load(prefs, bookId).effective(morningToday())
            if ((total > 0 && progress.part >= total) || progress.done) null else book.title to (progress.part + 1)
        }
    } catch (_: Throwable) {
        null
    }

    /** v2.8.1: today's short story as (title, author), or null. Reads a small asset: call off the main thread. */
    fun storyToday(context: Context): Pair<String, String>? = try {
        val stories = StoryLibrary.loadIndex(context)
        val story = if (stories.isEmpty()) null else StoryLibrary.peekToday(context, stories)
        if (story == null) null else story.title to story.author
    } catch (_: Throwable) {
        null
    }

    /** v2.8.1: the reader already finished today's short story. Never throws. */
    fun storyReadToday(context: Context): Boolean = try {
        val stories = StoryLibrary.loadIndex(context)
        val story = if (stories.isEmpty()) null else StoryLibrary.peekToday(context, stories)
        story != null && StoryLibrary.isRead(context, story)
    } catch (_: Throwable) {
        false
    }

    private fun storyHeadline(context: Context): String? {
        val stories = StoryLibrary.loadIndex(context)
        if (stories.isEmpty()) return null
        val story = StoryLibrary.peekToday(context, stories) ?: return null
        return "Today's story: ${story.title} by ${story.author}"
    }

    /** Everything Morning content persists (serial choice, part index, last-read day, story history, pharmacy history, text size). */
    fun exportJson(context: Context): JSONObject {
        val out = JSONObject()
        try {
            out.put("version", EXPORT_VERSION)
            val values = JSONObject()
            for ((key, value) in morningPrefs(context).all) {
                val entry = JSONObject()
                when (value) {
                    is Boolean -> entry.put("t", "b").put("v", value)
                    is Int -> entry.put("t", "i").put("v", value)
                    is Long -> entry.put("t", "l").put("v", value)
                    is Float -> entry.put("t", "f").put("v", value.toDouble())
                    is String -> entry.put("t", "s").put("v", value)
                    is Set<*> -> {
                        val arr = JSONArray()
                        for (item in value) if (item is String) arr.put(item)
                        entry.put("t", "ss").put("v", arr)
                    }
                    else -> continue
                }
                values.put(key, entry)
            }
            out.put("prefs", values)
            // v3.0.0: Book Pharmacy stories written on the phone (filesDir/pharmacy_fresh.json).
            PharmacyEngine.exportFreshInto(context, out)
        } catch (_: Exception) {
        }
        try {
            out.put("eggs", exportEggs(context))
        } catch (_: Exception) {
        }
        return out
    }

    /** v3.2.0: the Easter-egg prefs (Ansh's Study found, the midnight owl's last night). */
    private fun exportEggs(context: Context): JSONObject {
        val eggs = JSONObject()
        val prefs = context.applicationContext.getSharedPreferences(EGG_PREFS, Context.MODE_PRIVATE)
        if (prefs.contains(EGG_SECRET_ROOM)) {
            eggs.put(EGG_SECRET_ROOM, runCatching { prefs.getBoolean(EGG_SECRET_ROOM, false) }.getOrDefault(false))
        }
        val owl = runCatching { prefs.getString(EGG_OWL_NIGHT, null) }.getOrNull()
        if (owl != null) eggs.put(EGG_OWL_NIGHT, owl)
        return eggs
    }

    /** Older backups have no "eggs": nothing changes. A found secret room is never "un-found" by a restore. */
    private fun importEggs(context: Context, json: JSONObject) {
        val eggs = json.optJSONObject("eggs") ?: return
        val secretFound = eggs.optBoolean(EGG_SECRET_ROOM, false)
        val owl = if (eggs.has(EGG_OWL_NIGHT)) eggs.optString(EGG_OWL_NIGHT, "") else ""
        val editor = context.applicationContext.getSharedPreferences(EGG_PREFS, Context.MODE_PRIVATE).edit()
        if (secretFound) editor.putBoolean(EGG_SECRET_ROOM, true)
        if (owl.isNotEmpty()) editor.putString(EGG_OWL_NIGHT, owl)
        editor.apply()
        if (secretFound) RoomEggs.markSecretRoomFound(context)
    }

    fun importJson(context: Context, json: JSONObject) {
        try {
            importEggs(context, json)
        } catch (_: Exception) {
        }
        try {
            val values = json.optJSONObject("prefs") ?: return
            val editor = morningPrefs(context).edit()
            editor.clear()
            val keys = values.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val entry = values.optJSONObject(key) ?: continue
                when (entry.optString("t")) {
                    "b" -> editor.putBoolean(key, entry.optBoolean("v"))
                    "i" -> editor.putInt(key, entry.optInt("v"))
                    "l" -> editor.putLong(key, entry.optLong("v"))
                    "f" -> editor.putFloat(key, entry.optDouble("v", 0.0).toFloat())
                    "s" -> editor.putString(key, entry.optString("v"))
                    "ss" -> {
                        val arr = entry.optJSONArray("v") ?: JSONArray()
                        val set = HashSet<String>()
                        for (i in 0 until arr.length()) set.add(arr.optString(i))
                        editor.putStringSet(key, set)
                    }
                }
            }
            editor.apply()
            PharmacyEngine.importFreshFrom(context, json)
        } catch (_: Exception) {
        }
    }
}

internal fun morningPrefs(context: Context): SharedPreferences =
    context.applicationContext.getSharedPreferences(MorningContent.PREFS, Context.MODE_PRIVATE)

/** Local calendar day number; a new day starts at local midnight. */
internal fun morningToday(): Long = LocalDate.now().toEpochDay()

/** Reading speed used for all "about N min" labels. */
internal const val MORNING_WPM = 250

internal fun morningMinutes(words: Int): Int = ((words + MORNING_WPM / 2) / MORNING_WPM).coerceAtLeast(1)

internal fun morningWordCount(text: String): Int {
    var count = 0
    var inWord = false
    for (ch in text) {
        if (ch.isWhitespace()) {
            inWord = false
        } else if (!inWord) {
            inWord = true
            count++
        }
    }
    return count
}

/** Reads a small text asset off the main thread (callers use Dispatchers.IO). */
internal fun morningReadAsset(context: Context, path: String): String? = try {
    context.assets.open(path).bufferedReader().use { it.readText() }
} catch (_: Exception) {
    null
}
