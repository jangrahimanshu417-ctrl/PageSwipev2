package com.pageswipe.app

import org.json.JSONArray
import org.json.JSONObject

// ---------------------------------------------------------------------------
// v2.5 reader extras: earned bookplates, saved friends' taste codes, the daily
// reminder, time-of-day lighting. v2.6 adds room lighting, festival decorations,
// calm motion and the one-time Corridor hint. v2.7 adds the Morning Edition, the learned reading
// speed, Lock Screen Line, Focus Session minutes and the one-time Do Not Disturb ask. Stored inside the complete profile vault and
// the backup file; only non-default values are written so old data keeps loading.
// ---------------------------------------------------------------------------

/** A friend's taste code saved on this device. Only the code and a nickname the reader typed. */
data class FriendTaste(
    val code: String,
    val nickname: String = "",
    val addedAt: Long = 0L
)

data class ReaderExtras(
    /** Bookplate id → when it was earned (epoch millis). */
    val bookplates: Map<String, Long> = emptyMap(),
    val friends: List<FriendTaste> = emptyList(),
    val reminderEnabled: Boolean = false,
    val reminderHour: Int = 21,
    val reminderMinute: Int = 0,
    val ambientLighting: Boolean = true,
    /** How many Blind Date parcels the reader has unwrapped (for the bookplate). */
    val blindDatesUnwrapped: Int = 0,
    /** v2.6: room lighting for painted rooms, stored by [RoomLighting] name: AUTO, DAY or NIGHT. */
    val roomLighting: String = "AUTO",
    /** v2.6: festival and season decorations by local date. */
    val festivalDecorations: Boolean = true,
    /** v2.6: static light, no particles, sway or foil motion. */
    val calmMotion: Boolean = false,
    /** v2.6: the one-time "New rooms are open" banner has been seen or dismissed. */
    val corridorHintSeen: Boolean = false,
    /** v2.7: show the Morning Edition on the first open of each local day. */
    val morningEditionOnOpen: Boolean = true,
    /** v2.7: learned reading speed in words a minute; 0 = not learned yet (see [ReadingSpeed]). */
    val readingWpm: Int = 0,
    /** v2.7: how many reading sessions have shaped [readingWpm]. */
    val readingSpeedSamples: Int = 0,
    /** v2.7: today's quote as the lock-screen wallpaper (off by default). */
    val lockScreenLine: Boolean = false,
    /** v2.7: the "this phone doesn't allow it" note for Lock Screen Line has been shown. */
    val lockScreenNoticeShown: Boolean = false,
    /** v2.7: Focus Session has asked once for Do Not Disturb access. */
    val dndAccessAsked: Boolean = false,
    /** v2.7: Focus Session minutes with no book on the desk, by LocalDate.toEpochDay(). */
    val focusLog: Map<Long, Int> = emptyMap(),
    /** v2.8.1: reading days, pages read, rooms used and pending reveals for bookplates (see [PlateLedger]). */
    val plateLedger: PlateLedger = PlateLedger(),
    /** v2.8.1: the daily Morning Edition notification (the evening nudge is [reminderEnabled]). */
    val morningNotify: Boolean = false,
    val morningNotifyHour: Int = 8,
    val morningNotifyMinute: Int = 0,
    /** v2.8.1: the one-time "both notifications on for readers who already allow notifications" step ran. */
    val notifyDefaultsApplied: Boolean = false,
    /** v2.8.2: room depth, tilt and scroll parallax of the painted rooms: 0 = Off, 0.35 = Subtle, 1 = Strong. */
    val parallaxStrength: Float = 0.35f,
    /** v2.8.2: reading glass over the painted rooms: 0 = see the room, 0.55 = frosted, 1 = solid paper. */
    val glassLevel: Float = 0.55f,
    /** v2.8.2 discovery mix ("Comfort ↔ Adventure"): share of wildcards in each new batch; 0.3 = 70% DNA matches. */
    val discoveryAdventure: Float = 0.3f
) {
    fun withPlates(ids: Collection<String>, at: Long): ReaderExtras {
        val fresh = ids.filter { it !in bookplates }
        if (fresh.isEmpty()) return this
        return copy(bookplates = bookplates + fresh.associateWith { at })
    }

    fun withFriend(friend: FriendTaste): ReaderExtras {
        val rest = friends.filterNot { it.code == friend.code }
        return copy(friends = (listOf(friend) + rest).take(MAX_FRIENDS))
    }

    fun withoutFriend(code: String): ReaderExtras = copy(friends = friends.filterNot { it.code == code })

    /** Restoring a backup: its settings win, while earned bookplates and friends from both sides are kept. */
    fun mergedOnto(current: ReaderExtras): ReaderExtras {
        val plates = LinkedHashMap<String, Long>(current.bookplates)
        bookplates.forEach { (id, at) ->
            val existing = plates[id]
            plates[id] = if (existing == null || existing <= 0L) at else if (at > 0L) minOf(existing, at) else existing
        }
        val mergedFriends = (friends + current.friends.filter { c -> friends.none { it.code == c.code } }).take(MAX_FRIENDS)
        return copy(
            bookplates = plates,
            friends = mergedFriends,
            blindDatesUnwrapped = maxOf(blindDatesUnwrapped, current.blindDatesUnwrapped),
            corridorHintSeen = corridorHintSeen || current.corridorHintSeen,
            lockScreenNoticeShown = lockScreenNoticeShown || current.lockScreenNoticeShown,
            dndAccessAsked = dndAccessAsked || current.dndAccessAsked,
            notifyDefaultsApplied = notifyDefaultsApplied || current.notifyDefaultsApplied,
            focusLog = mergedFocusLog(focusLog, current.focusLog),
            plateLedger = plateLedger.mergedWith(current.plateLedger)
        )
    }

    /** Adds Focus Session minutes (no book on the desk) to today's entry; keeps the newest [MAX_FOCUS_DAYS] days. */
    fun withFocusMinutes(day: Long, minutes: Int): ReaderExtras {
        if (minutes <= 0) return this
        val next = LinkedHashMap<Long, Int>(focusLog)
        next[day] = ((next[day] ?: 0) + minutes).coerceAtMost(24 * 60)
        val trimmed = if (next.size > MAX_FOCUS_DAYS) {
            next.entries.sortedByDescending { it.key }.take(MAX_FOCUS_DAYS).associate { it.key to it.value }
        } else {
            next
        }
        return copy(focusLog = trimmed)
    }

    companion object {
        const val MAX_FRIENDS = 8
        const val MAX_FOCUS_DAYS = 400

        fun mergedFocusLog(a: Map<Long, Int>, b: Map<Long, Int>): Map<Long, Int> {
            if (a.isEmpty()) return b
            if (b.isEmpty()) return a
            val out = LinkedHashMap<Long, Int>(b)
            a.forEach { (day, min) -> out[day] = maxOf(min, out[day] ?: 0) }
            return out
        }
    }
}

object ReaderExtrasJson {
    /** A saved 0..1 setting, or [fallback] when missing or not a number. */
    private fun unitFloat(v: Double, fallback: Float): Float =
        if (v.isNaN() || v.isInfinite()) fallback else v.toFloat().coerceIn(0f, 1f)

    /** Null when everything is at its default, so nothing new is written for readers who never used v2.5 extras. */
    fun toJson(e: ReaderExtras): JSONObject? {
        val defaults = ReaderExtras()
        if (e == defaults) return null
        val o = JSONObject()
        if (e.bookplates.isNotEmpty()) {
            val plates = JSONObject()
            e.bookplates.forEach { (id, at) -> plates.put(id, at) }
            o.put("bookplates", plates)
        }
        if (e.friends.isNotEmpty()) {
            val arr = JSONArray()
            e.friends.forEach { f ->
                arr.put(JSONObject().apply {
                    put("code", f.code)
                    if (f.nickname.isNotBlank()) put("nickname", f.nickname)
                    if (f.addedAt > 0L) put("at", f.addedAt)
                })
            }
            o.put("friends", arr)
        }
        if (e.reminderEnabled) o.put("reminderEnabled", true)
        if (e.reminderHour != defaults.reminderHour) o.put("reminderHour", e.reminderHour)
        if (e.reminderMinute != defaults.reminderMinute) o.put("reminderMinute", e.reminderMinute)
        if (!e.ambientLighting) o.put("ambientLighting", false)
        if (e.blindDatesUnwrapped > 0) o.put("blindDatesUnwrapped", e.blindDatesUnwrapped)
        if (e.roomLighting != defaults.roomLighting) o.put("roomLighting", e.roomLighting)
        if (!e.festivalDecorations) o.put("festivalDecorations", false)
        if (e.calmMotion) o.put("calmMotion", true)
        if (e.corridorHintSeen) o.put("corridorHintSeen", true)
        if (!e.morningEditionOnOpen) o.put("morningEditionOnOpen", false)
        if (e.readingWpm > 0) o.put("readingWpm", e.readingWpm)
        if (e.readingSpeedSamples > 0) o.put("readingSpeedSamples", e.readingSpeedSamples)
        if (e.lockScreenLine) o.put("lockScreenLine", true)
        if (e.lockScreenNoticeShown) o.put("lockScreenNoticeShown", true)
        if (e.dndAccessAsked) o.put("dndAccessAsked", true)
        if (e.morningNotify) o.put("morningNotify", true)
        if (e.morningNotifyHour != defaults.morningNotifyHour) o.put("morningNotifyHour", e.morningNotifyHour)
        if (e.morningNotifyMinute != defaults.morningNotifyMinute) o.put("morningNotifyMinute", e.morningNotifyMinute)
        if (e.notifyDefaultsApplied) o.put("notifyDefaultsApplied", true)
        if (e.parallaxStrength != defaults.parallaxStrength) o.put("parallaxStrength", e.parallaxStrength.toDouble())
        if (e.glassLevel != defaults.glassLevel) o.put("glassLevel", e.glassLevel.toDouble())
        if (e.discoveryAdventure != defaults.discoveryAdventure) o.put("discoveryAdventure", e.discoveryAdventure.toDouble())
        if (e.focusLog.isNotEmpty()) {
            val focus = JSONObject()
            e.focusLog.forEach { (day, min) -> focus.put(day.toString(), min) }
            o.put("focusLog", focus)
        }
        PlateLedgerJson.toJson(e.plateLedger)?.let { o.put("plateLedger", it) }
        return o
    }

    fun fromJson(o: JSONObject?): ReaderExtras {
        if (o == null) return ReaderExtras()
        return runCatching {
            val plates = LinkedHashMap<String, Long>()
            o.optJSONObject("bookplates")?.let { p ->
                val keys = p.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    if (k.isNotBlank()) plates[k] = p.optLong(k, 0L).coerceAtLeast(0L)
                }
            }
            val friends = ArrayList<FriendTaste>()
            o.optJSONArray("friends")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val f = arr.optJSONObject(i) ?: continue
                    val code = f.optString("code", "").trim()
                    if (code.isBlank()) continue
                    friends.add(
                        FriendTaste(
                            code = code,
                            nickname = f.optString("nickname", "").trim().take(40),
                            addedAt = f.optLong("at", 0L).coerceAtLeast(0L)
                        )
                    )
                }
            }
            val focus = LinkedHashMap<Long, Int>()
            o.optJSONObject("focusLog")?.let { f ->
                val keys = f.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val day = k.toLongOrNull() ?: continue
                    val min = f.optInt(k, 0)
                    if (day >= 0L && min > 0) focus[day] = min.coerceAtMost(24 * 60)
                }
            }
            ReaderExtras(
                bookplates = plates,
                friends = friends.distinctBy { it.code }.take(ReaderExtras.MAX_FRIENDS),
                reminderEnabled = o.optBoolean("reminderEnabled", false),
                reminderHour = o.optInt("reminderHour", 21).coerceIn(0, 23),
                reminderMinute = o.optInt("reminderMinute", 0).coerceIn(0, 59),
                ambientLighting = o.optBoolean("ambientLighting", true),
                blindDatesUnwrapped = o.optInt("blindDatesUnwrapped", 0).coerceIn(0, 100000),
                roomLighting = RoomLighting.fromName(o.optString("roomLighting", "AUTO")).name,
                festivalDecorations = o.optBoolean("festivalDecorations", true),
                calmMotion = o.optBoolean("calmMotion", false),
                corridorHintSeen = o.optBoolean("corridorHintSeen", false),
                morningEditionOnOpen = o.optBoolean("morningEditionOnOpen", true),
                readingWpm = o.optInt("readingWpm", 0).let { if (it in ReadingSpeed.MIN_WPM..ReadingSpeed.MAX_WPM) it else 0 },
                readingSpeedSamples = o.optInt("readingSpeedSamples", 0).coerceIn(0, 100000),
                lockScreenLine = o.optBoolean("lockScreenLine", false),
                lockScreenNoticeShown = o.optBoolean("lockScreenNoticeShown", false),
                dndAccessAsked = o.optBoolean("dndAccessAsked", false),
                focusLog = focus,
                plateLedger = PlateLedgerJson.fromJson(o.optJSONObject("plateLedger")),
                morningNotify = o.optBoolean("morningNotify", false),
                morningNotifyHour = o.optInt("morningNotifyHour", 8).coerceIn(0, 23),
                morningNotifyMinute = o.optInt("morningNotifyMinute", 0).coerceIn(0, 59),
                notifyDefaultsApplied = o.optBoolean("notifyDefaultsApplied", false),
                parallaxStrength = unitFloat(o.optDouble("parallaxStrength", 0.35), 0.35f),
                glassLevel = unitFloat(o.optDouble("glassLevel", 0.55), 0.55f),
                discoveryAdventure = unitFloat(o.optDouble("discoveryAdventure", 0.3), 0.3f)
            )
        }.getOrDefault(ReaderExtras())
    }
}
