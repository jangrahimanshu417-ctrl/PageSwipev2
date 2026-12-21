package com.pageswipe.app

import android.content.Context
import android.os.Looper
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** "When I save" (v3.6.4). Stored by [key]; never rename a key. */
enum class BackupSaveMode(val key: String, val label: String) {
    REPLACE("replace", "Replace previous backup"),
    KEEP("keep", "Keep a new copy each time"),
    ASK("ask", "Ask each time");

    companion object {
        fun fromKey(key: String?): BackupSaveMode = entries.firstOrNull { it.key == key } ?: REPLACE
    }
}

/**
 * v3.6.4: this phone's backup settings, in their OWN preferences file ("leafwhirl_backup_settings"): never written
 * into a backup and never changed by a restore. The old 3.6.2/3.6.3 folder-picker file
 * ("leafwhirl_backup_location") is simply no longer read.
 */
object BackupPrefs {
    private const val PREFS = "leafwhirl_backup_settings"
    private const val KEY_MODE = "save_mode"
    private const val KEY_AUTO = "auto_on"
    private const val KEY_KEEP = "auto_keep"
    private const val KEY_PROTECT = "protect_on"
    private const val KEY_PW = "pw_wrapped"
    private const val KEY_PW_IV = "pw_iv"
    private const val KEY_ACCESS_PROMPT_DONE = "access_prompt_done"
    private const val KEY_EDITS = "edits_since_backup"
    private const val KEY_LAST_AT = "last_backup_at"
    private const val KEY_LAST_WHERE = "last_backup_where"
    private const val KEY_NOTICE = "pending_notice"
    private const val KEY_FAIL_KIND = "last_fail_kind"
    private const val KEY_FAIL_AT = "last_fail_notified_at"
    private const val KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "leafwhirl_backup_password_key"

    val KEEP_CHOICES = listOf(7, 14, 30)
    const val DEFAULT_KEEP = 14

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun saveMode(context: Context): BackupSaveMode = BackupSaveMode.fromKey(prefs(context).getString(KEY_MODE, null))
    fun setSaveMode(context: Context, mode: BackupSaveMode) {
        prefs(context).edit().putString(KEY_MODE, mode.key).apply()
    }

    fun autoOn(context: Context): Boolean = prefs(context).getBoolean(KEY_AUTO, true)
    fun setAutoOn(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTO, on).apply()
    }

    fun autoKeep(context: Context): Int =
        prefs(context).getInt(KEY_KEEP, DEFAULT_KEEP).let { if (it in KEEP_CHOICES) it else DEFAULT_KEEP }

    fun setAutoKeep(context: Context, keep: Int) {
        prefs(context).edit().putInt(KEY_KEEP, if (keep in KEEP_CHOICES) keep else DEFAULT_KEEP).apply()
    }

    /** "Allow access" was answered (granted once, or "Not now"): the card isn't shown again, only Settings asks. */
    fun accessPromptDone(context: Context): Boolean = prefs(context).getBoolean(KEY_ACCESS_PROMPT_DONE, false)
    fun setAccessPromptDone(context: Context) {
        prefs(context).edit().putBoolean(KEY_ACCESS_PROMPT_DONE, true).apply()
    }

    fun lastBackupAt(context: Context): Long = prefs(context).getLong(KEY_LAST_AT, 0L)
    fun lastBackupWhere(context: Context): String? = prefs(context).getString(KEY_LAST_WHERE, null)
    fun noteBackupSaved(context: Context, where: String) {
        prefs(context).edit()
            .putLong(KEY_LAST_AT, System.currentTimeMillis())
            .putString(KEY_LAST_WHERE, where)
            .putInt(KEY_EDITS, 0)
            .remove(KEY_NOTICE)
            .remove(KEY_FAIL_KIND)
            .apply()
    }

    /** Shelf edits since the last backup (a run of 25 asks for an auto backup soon). Returns the new count. */
    fun addEdits(context: Context, n: Int): Int {
        val p = prefs(context)
        val next = (p.getInt(KEY_EDITS, 0) + n).coerceIn(0, 1_000_000)
        p.edit().putInt(KEY_EDITS, next).apply()
        return next
    }

    fun resetEdits(context: Context) {
        prefs(context).edit().putInt(KEY_EDITS, 0).apply()
    }

    /** One plain line about an auto backup that didn't save, shown the next time the app opens. */
    fun pendingNotice(context: Context): String? = prefs(context).getString(KEY_NOTICE, null)
    fun setPendingNotice(context: Context, line: String) {
        prefs(context).edit().putString(KEY_NOTICE, line).apply()
    }

    fun clearPendingNotice(context: Context) {
        prefs(context).edit().remove(KEY_NOTICE).apply()
    }

    /** True when a notification about [kind] may be shown (not the same problem within the last three days). */
    fun claimFailureNotice(context: Context, kind: String, now: Long = System.currentTimeMillis()): Boolean {
        val p = prefs(context)
        val sameKind = p.getString(KEY_FAIL_KIND, null) == kind
        if (sameKind && now - p.getLong(KEY_FAIL_AT, 0L) in 0L until 3L * 24 * 60 * 60 * 1000) return false
        p.edit().putString(KEY_FAIL_KIND, kind).putLong(KEY_FAIL_AT, now).apply()
        return true
    }

    // ---- Protect with a password ----

    fun protectOn(context: Context): Boolean = prefs(context).getBoolean(KEY_PROTECT, false)

    /**
     * Turns protection on with [password]. The password is never stored as text: it is kept only encrypted by an
     * AES key that lives inside this phone's Android Keystore (it can't be read out of the phone), so auto backups
     * can protect files without asking. Returns false (protection stays off) if the Keystore can't do that.
     */
    fun enableProtection(context: Context, password: CharArray): Boolean {
        if (password.isEmpty()) return false
        val wrapped = runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, keystoreKey())
            val plain = utf8(password)
            try {
                Pair(cipher.doFinal(plain), cipher.iv)
            } finally {
                plain.fill(0)
            }
        }.getOrNull() ?: return false
        val enc = Base64.getEncoder()
        prefs(context).edit()
            .putBoolean(KEY_PROTECT, true)
            .putString(KEY_PW, enc.encodeToString(wrapped.first))
            .putString(KEY_PW_IV, enc.encodeToString(wrapped.second))
            .commit()
        return rememberedPassword(context)?.let { back -> back.contentEquals(password).also { back.fill(' ') } } ?: false
    }

    fun disableProtection(context: Context) {
        prefs(context).edit().putBoolean(KEY_PROTECT, false).remove(KEY_PW).remove(KEY_PW_IV).apply()
        runCatching {
            val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
            if (ks.containsAlias(KEY_ALIAS)) ks.deleteEntry(KEY_ALIAS)
        }
    }

    /** The password kept for this phone's backups (null when protection is off or the Keystore lost its key). */
    fun rememberedPassword(context: Context): CharArray? = runCatching {
        val p = prefs(context)
        val dec = Base64.getDecoder()
        val wrapped = dec.decode(p.getString(KEY_PW, null) ?: return null)
        val iv = dec.decode(p.getString(KEY_PW_IV, null) ?: return null)
        val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        val key = ks.getKey(KEY_ALIAS, null) as? SecretKey ?: return null
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        val plain = cipher.doFinal(wrapped)
        try {
            val chars = StandardCharsets.UTF_8.decode(ByteBuffer.wrap(plain))
            CharArray(chars.remaining()).also { chars.get(it) }
        } finally {
            plain.fill(0)
        }
    }.getOrNull()

    private fun keystoreKey(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    private fun utf8(chars: CharArray): ByteArray {
        val buffer = StandardCharsets.UTF_8.encode(CharBuffer.wrap(chars))
        return ByteArray(buffer.remaining()).also { buffer.get(it) }
    }
}

/**
 * v3.6.4 "deleted items stay deleted": ids of books this phone removed from its shelf (the discovery backlog's
 * oldest untouched cards), with when. Saved per phone, written into every backup ("deletedBooks") and honoured by
 * Merge. At most [MAX] newest are kept.
 */
object BackupTombstones {
    private const val PREFS = "leafwhirl_backup_tombstones"
    private const val KEY = "removed"
    private const val MAX = 3000

    @Volatile
    private var cache: Map<String, Long>? = null

    fun all(context: Context): Map<String, Long> {
        cache?.let { return it }
        val raw = runCatching {
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
        }.getOrNull()
        val out = LinkedHashMap<String, Long>()
        raw?.split('\n')?.forEach { line ->
            val tab = line.lastIndexOf('\t')
            if (tab > 0) {
                val at = line.substring(tab + 1).toLongOrNull()
                if (at != null && at > 0L) out[line.substring(0, tab)] = at
            }
        }
        cache = out
        return out
    }

    /** Records the ids in [before] that are no longer in [after]. Cheap; call on the main thread. */
    fun recordRemoved(context: Context, before: List<BookVolume>, after: List<BookVolume>) {
        val keep = HashSet<String>(after.size * 2)
        after.forEach { keep.add(it.id) }
        val gone = before.filter { it.id !in keep }.map { it.id }
        if (gone.isEmpty()) return
        val now = System.currentTimeMillis()
        val next = LinkedHashMap(all(context))
        gone.forEach { next[it] = now }
        replace(context, next)
    }

    /** After a restore: this phone's list becomes [map] (ids now on the shelf are dropped by the caller). */
    fun replace(context: Context, map: Map<String, Long>) {
        val trimmed = if (map.size > MAX) {
            map.entries.sortedByDescending { it.value }.take(MAX).associate { it.key to it.value }
        } else {
            map
        }
        cache = LinkedHashMap(trimmed)
        val text = trimmed.entries.joinToString("\n") { "${it.key}\t${it.value}" }
        runCatching {
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, text).apply()
        }
    }
}

/**
 * v3.6.4 "Backup diagnostics": the last 50 lines about backups, in app-private storage. No personal data: no book
 * titles, no file or folder names beyond Backups/Leafwhirl, never a password (callers pass reason words and counts;
 * every line also goes through [BackupNaming.sanitizeForLog]).
 */
object BackupLog {
    private const val FILE = "backup_diagnostics.txt"
    private const val MAX_LINES = 50
    private val lock = Any()
    private val STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.US)

    /** Off the main thread a line is written at once; from the main thread it is handed to one quiet writer thread. */
    fun add(context: Context, line: String) {
        val app = context.applicationContext
        val entry = STAMP.format(LocalDateTime.now()) + "  " + BackupNaming.sanitizeForLog(line)
        if (Looper.myLooper() == Looper.getMainLooper()) {
            runCatching { writer.execute { append(app, entry) } }
        } else {
            append(app, entry)
        }
    }

    private val writer: ExecutorService by lazy {
        Executors.newSingleThreadExecutor { r -> Thread(r, "leafwhirl-backup-log").apply { isDaemon = true } }
    }

    private fun append(app: Context, entry: String) {
        runCatching {
            synchronized(lock) {
                val f = File(app.filesDir, FILE)
                val old = if (f.exists()) f.readLines() else emptyList()
                val next = (old + entry).takeLast(MAX_LINES)
                f.writeText(next.joinToString("\n") + "\n")
            }
        }
    }

    fun read(context: Context): String = runCatching {
        synchronized(lock) {
            val f = File(context.applicationContext.filesDir, FILE)
            if (f.exists()) f.readText() else ""
        }
    }.getOrDefault("")

    /** The words of a failure for the log: the exception's kind, and for file errors its sanitized message. */
    fun describe(t: Throwable): String {
        val kind = t.javaClass.simpleName.ifBlank { "Error" }
        val io = t is java.io.IOException || t is SecurityException
        return if (io) "$kind: ${BackupNaming.sanitizeForLog(t.message)}" else kind
    }
}
