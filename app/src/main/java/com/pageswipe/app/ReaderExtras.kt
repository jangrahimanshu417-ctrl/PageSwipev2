package com.pageswipe.app

import org.json.JSONArray
import org.json.JSONObject

// ---------------------------------------------------------------------------
// v2.5 reader extras: earned bookplates, saved friends' taste codes, the daily
// reminder, time-of-day lighting. v2.6 adds room lighting, festival decorations,
// calm motion and the one-time Corridor hint. Stored inside the complete profile vault and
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
    val corridorHintSeen: Boolean = false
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
            corridorHintSeen = corridorHintSeen || current.corridorHintSeen
        )
    }

    companion object {
        const val MAX_FRIENDS = 8
    }
}

object ReaderExtrasJson {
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
                corridorHintSeen = o.optBoolean("corridorHintSeen", false)
            )
        }.getOrDefault(ReaderExtras())
    }
}
