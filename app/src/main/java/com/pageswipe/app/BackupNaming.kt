package com.pageswipe.app

import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * v3.6.4: the pure rules of Leafwhirl's backups (no Android types; unit-tested in BackupNamingTest).
 *
 * Backups live in Internal storage/Backups/Leafwhirl (fallback: Documents/Backups/Leafwhirl through MediaStore) as
 * Leafwhirl-backup-yyyy-MM-dd-HHmmss.lwb (local time). A plain .lwb holds exactly the CompleteProfileVault JSON; a
 * protected one starts with the magic "LEAFWHIRL1" (layout in BackupCrypto.kt).
 */
object BackupNaming {
    const val APP_NAME = "Leafwhirl"
    const val PREFIX = "Leafwhirl-backup-"
    const val EXTENSION = ".lwb"

    /** 3.6.2–3.6.3 named their backups Leafwhirl-backup-yyyy-MM-dd-HHmmss.leafwhirl.json. */
    const val OLD_EXTENSION = ".leafwhirl.json"
    const val FOLDER_PATH = "Backups/Leafwhirl"
    const val FALLBACK_PATH = "Documents/Backups/Leafwhirl"
    const val INTERNAL_STORAGE = "Internal storage"

    private val STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmmss", Locale.US)
    private const val STAMP_LENGTH = 17

    /** Exactly this app's own backup names (current and the 3.6.2–3.6.3 ones); nothing else is ever deleted. */
    private val OWN_NAME = Regex("^Leafwhirl-backup-\\d{4}-\\d{2}-\\d{2}-\\d{6}(\\.lwb|\\.leafwhirl\\.json)$")

    /** Leafwhirl-backup-2026-12-21-162000.lwb (local time, with seconds). */
    fun fileName(time: LocalDateTime): String = PREFIX + STAMP.format(time) + EXTENSION

    /** The hidden file a backup is written to before it is renamed: .Leafwhirl-backup-….lwb.part */
    fun partName(finalName: String): String = ".$finalName.part"

    fun isOwnPartName(name: String?): Boolean =
        name != null && name.startsWith(".$PREFIX") && name.endsWith(".part")

    /** The time written in a backup's name ("Leafwhirl-backup-…" in any case, any ending), or null. */
    fun parseTime(name: String?): LocalDateTime? {
        if (name == null || !name.startsWith(PREFIX, ignoreCase = true)) return null
        val stamp = name.substring(PREFIX.length).take(STAMP_LENGTH)
        if (stamp.length < STAMP_LENGTH) return null
        return runCatching { LocalDateTime.parse(stamp, STAMP) }.getOrNull()
    }

    /** One of this app's own backup files (the only names "Clean up old backups" may delete, when ticked). */
    fun isOwnName(name: String?): Boolean = name != null && OWN_NAME.matches(name) && parseTime(name) != null

    private val OWN_LWB_NAME = Regex("^Leafwhirl-backup-\\d{4}-\\d{2}-\\d{2}-\\d{6}\\.lwb$")

    /**
     * v3.6.5: the only files "Replace previous backup", auto backups and "Keep newest N" ever remove: exactly
     * Leafwhirl-backup-yyyy-MM-dd-HHmmss.lwb. Older-format backups (.leafwhirl.json, any non-.lwb file) are never
     * removed automatically; the reader can still tick them in "Clean up old backups".
     */
    fun isAutoRemovableName(name: String?): Boolean =
        name != null && OWN_LWB_NAME.matches(name) && parseTime(name) != null

    /**
     * Any file this app recognises as a backup, old names included: any *.lwb, and *.json named Leafwhirl-…backup…
     * or PageSwipe-…backup… (Leafwhirl-backup-…leafwhirl.json from 3.6.2/3.6.3, Leafwhirl-Backup-2026-12-20.json
     * from 3.6.1, Leafwhirl-ReadingProfile-Backup.json and PageSwipe-ReadingProfile-Backup.json from earlier, with
     * any " (1)" a phone added). Hidden files never count.
     */
    fun isRecognisedName(name: String?): Boolean {
        if (name.isNullOrBlank() || name.startsWith(".")) return false
        val lower = name.lowercase(Locale.ROOT)
        if (lower.endsWith(EXTENSION)) return true
        if (!lower.endsWith(".json")) return false
        val ours = lower.startsWith("leafwhirl-") || lower.startsWith("leafwhirl_") ||
            lower.startsWith("pageswipe-") || lower.startsWith("pageswipe_")
        return ours && lower.contains("backup")
    }

    // ---- v3.6.5: which files are worth opening (the content decides, never the name alone) ----

    /** The lower-case extension of [name] ("json", "txt", "lwb"…), or null when it has none ("Leafwhirl-Backup (1)"). */
    fun extensionOf(name: String?): String? {
        if (name.isNullOrBlank()) return null
        val dot = name.lastIndexOf('.')
        if (dot <= 0 || dot == name.length - 1) return null
        val ext = name.substring(dot + 1).lowercase(Locale.ROOT)
        // "Backup 21.12.2026" or "notes. old" have no real extension.
        if (ext.length > 6 || ext.any { !it.isLetterOrDigit() } || ext.none { it.isLetter() }) return null
        return ext
    }

    private val SNIFFABLE_EXTENSIONS = setOf("lwb", "json", "txt", "text", "bak", "backup")

    /**
     * A file the backup list opens to look inside: any *.lwb, *.json, *.txt (also .bak) or a name with no extension,
     * renamed or not. Hidden files and half-written ".part" files never count.
     */
    fun isSniffableName(name: String?): Boolean {
        if (name.isNullOrBlank() || name.startsWith(".")) return false
        if (name.endsWith(".part", ignoreCase = true)) return false
        val ext = extensionOf(name) ?: return true
        return ext in SNIFFABLE_EXTENSIONS
    }

    /** "Show every .json file" in Import a file: every visible .json (and .txt) file, whatever is inside. */
    fun isJsonOrTextName(name: String?): Boolean {
        if (name.isNullOrBlank() || name.startsWith(".")) return false
        val ext = extensionOf(name)
        return ext == "json" || ext == "txt"
    }

    // ---- What a file holds (from its first bytes) ----

    enum class Format { ENCRYPTED, JSON, UNKNOWN }

    /**
     * The text of a plain backup's bytes: UTF-8 (a BOM is dropped), or UTF-16 when the file starts with a UTF-16
     * BOM (some text editors save that way).
     */
    fun decodeText(bytes: ByteArray): String {
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16LE)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16BE)
        }
        return String(bytes, StandardCharsets.UTF_8).removePrefix("\uFEFF")
    }

    private val LEADING = charArrayOf('\uFEFF', ' ', '\n', '\r', '\t', '\u0000')

    /** Sniffs the first bytes of a file: the protected magic, a JSON object (a BOM, UTF-16 and spaces allowed), or other. */
    fun sniff(head: ByteArray): Format {
        if (BackupCrypto.hasMagic(head)) return Format.ENCRYPTED
        return if (decodeText(head).trimStart(*LEADING).startsWith("{")) Format.JSON else Format.UNKNOWN
    }

    /**
     * The JSON object inside [text] when something stands before or after it (a stray line pasted above it, a
     * mail footer below): from the first "{" (within the first KB) to the last "}". Null when there is none.
     */
    fun extractJsonObject(text: String): String? {
        val start = text.indexOf('{')
        if (start < 0 || start > 1024) return null
        val end = text.lastIndexOf('}')
        if (end <= start) return null
        return text.substring(start, end + 1)
    }

    /**
     * v3.6.5: true when the first bytes of a file look like a Leafwhirl or PageSwipe backup, whatever the file is
     * called: the protected magic, a v3.6.4 "backupHeader", or the fields every older backup wrote (pretty-printed
     * or compact, with a BOM, UTF-8 or UTF-16, "version" first or anywhere, keys sorted by another tool).
     */
    fun looksLikeBackupHead(head: ByteArray): Boolean {
        if (BackupCrypto.hasMagic(head)) return true
        val text = decodeText(head)
        val start = text.indexOf('{')
        if (start < 0 || start > 1024) return false
        val t = text.substring(start)
        if (HEADER.containsMatchIn(t)) return true
        return looksLikeOldBackupHead(t)
    }

    /** True when a JSON file was cut short: its last non-space byte is not the closing brace. */
    fun jsonLooksCutShort(tail: ByteArray): Boolean {
        var i = tail.size - 1
        while (i >= 0 && isJsonSpace(tail[i])) i--
        return i < 0 || tail[i] != '}'.code.toByte()
    }

    // A NUL counts as space: UTF-16 text ends "}\u0000", and some sync tools pad a file with NULs.
    private fun isJsonSpace(b: Byte): Boolean =
        b == ' '.code.toByte() || b == '\n'.code.toByte() || b == '\r'.code.toByte() || b == '\t'.code.toByte() ||
            b == 0.toByte()

    /** What the "backupHeader" near the top of a v3.6.4 backup says (an older backup has none). */
    data class Summary(val books: Int, val rated: Int, val savedAt: Long)

    private val HEADER = Regex("\"backupHeader\"\\s*:\\s*\\{([^{}]*)\\}")

    /** Reads the header object from the first few KB of a plain backup (no full parse), or null. */
    fun headerSummary(headText: String): Summary? {
        val body = HEADER.find(headText)?.groupValues?.get(1) ?: return null
        fun number(key: String): Long? =
            Regex("\"$key\"\\s*:\\s*(-?\\d+)").find(body)?.groupValues?.get(1)?.toLongOrNull()
        val books = number("books") ?: return null
        if (books < 0L || books > Int.MAX_VALUE) return null
        val rated = (number("rated") ?: 0L).coerceIn(0L, books)
        return Summary(books.toInt(), rated.toInt(), (number("savedAt") ?: 0L).coerceAtLeast(0L))
    }

    // The top-level fields only Leafwhirl / PageSwipe backups write (base363 serializeToJson and earlier).
    private val BACKUP_KEYS = listOf(
        "\"phase\"", "\"visualTheme\"", "\"selectedStyles\"", "\"baselineDna\"", "\"liveReadingDna\"",
        "\"readerExtras\"", "\"tasteOverrides\"", "\"morningContent\"", "\"discoverySupply\""
    )
    private val BOOKS_LIST = Regex("\"books\"\\s*:\\s*\\[")

    /**
     * An older (pre-3.6.4) plain backup, judged from its first bytes: a JSON object with no header holding "version"
     * and one of the fields every Leafwhirl / PageSwipe backup wrote ("phase", "visualTheme", … or the "books" list);
     * or, when another tool moved "version" further down, two of those fields, or a "books" list of rated books.
     */
    fun looksLikeOldBackupHead(headText: String): Boolean {
        val t = headText.trimStart(*LEADING)
        if (!t.startsWith("{")) return false
        if (HEADER.containsMatchIn(t)) return false
        val keys = BACKUP_KEYS.count { t.contains(it) }
        val version = t.contains("\"version\"")
        val books = BOOKS_LIST.containsMatchIn(t)
        val bookFields = books && t.contains("\"vibe\"") && t.contains("\"title\"")
        return (version && (keys >= 1 || books)) || keys >= 2 || bookFields
    }

    // ---- Sorting, Latest and cleanup ----

    /** One file in a backup folder. [size] < 0: unknown. [good]: readable as a backup (unknown counts as good). */
    data class Entry(
        val key: String,
        val name: String,
        val lastModified: Long,
        val size: Long,
        val good: Boolean = true
    )

    /** The time a file was saved: the time in its name when it has one, else when it was last changed. */
    fun savedAt(e: Entry, zone: ZoneId = ZoneId.systemDefault()): Long =
        parseTime(e.name)?.let { t -> runCatching { t.atZone(zone).toInstant().toEpochMilli() }.getOrNull() }
            ?: e.lastModified

    /** Newest first: by the time in the name (else last modified), then last modified, then name. */
    fun newestFirst(entries: List<Entry>, zone: ZoneId = ZoneId.systemDefault()): List<Entry> =
        entries.sortedWith(
            compareByDescending<Entry> { savedAt(it, zone) }
                .thenByDescending { it.lastModified }
                .thenByDescending { it.name.lowercase(Locale.ROOT) }
        )

    /** The newest good, non-empty backup: the one tagged "Latest" and offered by "Restore latest". */
    fun latest(entries: List<Entry>, zone: ZoneId = ZoneId.systemDefault()): Entry? =
        newestFirst(entries.filter { it.good && it.size != 0L }, zone).firstOrNull()

    /**
     * "Replace previous backup": after [justWritten] was written AND verified, every other own .lwb backup in the
     * folder. Never: anything when verification failed, an older-format or other name ([isAutoRemovableName]), the
     * newest file, or [justWritten].
     */
    fun replacePlan(
        entries: List<Entry>,
        justWritten: String,
        verified: Boolean,
        zone: ZoneId = ZoneId.systemDefault()
    ): List<Entry> {
        if (!verified) return emptyList()
        if (entries.none { it.name == justWritten }) return emptyList()
        val newest = newestFirst(entries, zone).firstOrNull()
        return entries.filter { isAutoRemovableName(it.name) && it.name != justWritten && it.key != newest?.key }
    }

    /**
     * Auto backups and "Keep newest N": own .lwb backups beyond the newest [keep] (at least 1). Never after a failed
     * verification, never the newest, never an older-format or other name, and never the only good backup left.
     */
    fun keepNewestPlan(
        entries: List<Entry>,
        keep: Int,
        verified: Boolean = true,
        zone: ZoneId = ZoneId.systemDefault()
    ): List<Entry> {
        if (!verified) return emptyList()
        val own = newestFirst(entries.filter { isAutoRemovableName(it.name) }, zone)
        val n = keep.coerceAtLeast(1)
        if (own.size <= n) return emptyList()
        return protectLastGood(entries, own.drop(n), zone)
    }

    /**
     * "Clean up old backups": the ticked own files (older-format .leafwhirl.json ones too, only when the reader ticks
     * them), minus the newest and minus the only good one left.
     */
    fun manualPlan(entries: List<Entry>, ticked: Set<String>, zone: ZoneId = ZoneId.systemDefault()): List<Entry> {
        val newest = newestFirst(entries, zone).firstOrNull()
        val drop = entries.filter { it.key in ticked && isOwnName(it.name) && it.key != newest?.key }
        return protectLastGood(entries, drop, zone)
    }

    private fun protectLastGood(entries: List<Entry>, drop: List<Entry>, zone: ZoneId): List<Entry> {
        val dropKeys = drop.map { it.key }.toHashSet()
        val goodLeft = entries.any { it.good && it.key !in dropKeys }
        if (goodLeft) return drop
        val keepOne = newestFirst(drop.filter { it.good }, zone).firstOrNull() ?: return drop
        return drop.filter { it.key != keepOne.key }
    }

    // ---- Words ----

    private val MONTHS = arrayOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

    /** "4:20 pm", or "16:20" when the phone uses the 24-hour clock. */
    fun timeLabel(t: LocalDateTime, use24h: Boolean): String {
        val minutes = String.format(Locale.ROOT, "%02d", t.minute)
        if (use24h) return String.format(Locale.ROOT, "%02d", t.hour) + ":" + minutes
        val h = t.hour % 12
        return "${if (h == 0) 12 else h}:$minutes ${if (t.hour < 12) "am" else "pm"}"
    }

    /** "Today, 4:20 pm", "Yesterday, 9:05 am", "21 Dec, 4:20 pm" or, in another year, "21 Dec 2025, 4:20 pm". */
    fun whenInWords(t: LocalDateTime, now: LocalDateTime, use24h: Boolean = false): String {
        val day = t.toLocalDate()
        val today = now.toLocalDate()
        val lead = when {
            day == today -> "Today"
            day == today.minusDays(1) -> "Yesterday"
            day.year == today.year -> "${day.dayOfMonth} ${MONTHS[day.monthValue - 1]}"
            else -> "${day.dayOfMonth} ${MONTHS[day.monthValue - 1]} ${day.year}"
        }
        return "$lead, ${timeLabel(t, use24h)}"
    }

    fun whenInWords(epochMillis: Long, nowMillis: Long, zone: ZoneId = ZoneId.systemDefault(), use24h: Boolean = false): String {
        val t = LocalDateTime.ofInstant(Instant.ofEpochMilli(epochMillis), zone)
        val now = LocalDateTime.ofInstant(Instant.ofEpochMilli(nowMillis), zone)
        return whenInWords(t, now, use24h)
    }

    /** "1,248" */
    fun count(n: Int): String = String.format(Locale.US, "%,d", n)

    /** "840 KB", "1.2 MB" */
    fun sizeLabel(bytes: Long): String = when {
        bytes < 0L -> "size unknown"
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> "${((bytes + 512L) / 1024L).coerceAtLeast(1L)} KB"
        else -> String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024.0))
    }

    /** "86 books · 41 rated · saved 21 Dec, 4:20 pm" */
    fun contentsLine(books: Int, rated: Int, savedWords: String?): String {
        val parts = ArrayList<String>(3)
        parts.add("${count(books)} book${if (books == 1) "" else "s"}")
        parts.add("${count(rated)} rated")
        if (!savedWords.isNullOrBlank()) parts.add("saved $savedWords")
        return parts.joinToString(" · ")
    }

    /**
     * A diagnostics line never holds a path or a uri (no names of the reader's files, folders or books). A path runs
     * to the next colon (file errors read "<path>: open failed: …"), so names with spaces go too.
     */
    fun sanitizeForLog(text: String?): String =
        (text ?: "")
            .replace(Regex("(content|file)://\\S+"), "<uri>")
            .replace(Regex("/(storage|sdcard|data|mnt|emulated)[^:\\n]*"), "<path>")
            .replace('\n', ' ')
            .take(160)
}
