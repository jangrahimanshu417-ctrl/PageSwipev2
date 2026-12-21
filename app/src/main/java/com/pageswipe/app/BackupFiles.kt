package com.pageswipe.app

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.BaseColumns
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.charset.StandardCharsets
import java.time.LocalDateTime

// v3.6.4 Backup & restore (the reader's own spec), the file side. Every function here does file work: call it off
// the main thread.
// - Home: Internal storage/Backups/Leafwhirl (/storage/emulated/0/Backups/Leafwhirl). Android 11+: "All files access"
//   (MANAGE_EXTERNAL_STORAGE); Android 8–10: the storage permission (Android 10 with requestLegacyExternalStorage).
// - No access (refused, or a device policy): Documents/Backups/Leafwhirl through MediaStore (Android 10+).
// - No system file or folder picker anywhere: they can open the Work profile ("Can't select personal files").
// - Safe writing: .<name>.part → flush → fd.sync() → size check → rename; then read back, decode and fully parse,
//   and compare the record counts (books, rated). A file that fails is deleted and older backups are kept.
object BackupFiles {
    /** The type every .lwb is shared and saved with (protected or not). */
    const val MIME = "application/octet-stream"
    private const val SHARE_DIR = "shared_backup"
    private const val INCOMING_DIR = "incoming_backup"
    // The same ceiling as the app's other file reads (MAX_PICKED_FILE_CHARS): a real backup is far smaller, and a
    // bigger file read whole (then decoded and parsed) could run a small phone out of memory.
    private const val MAX_BYTES = 24 * 1024 * 1024
    private const val HEAD_BYTES = 8 * 1024
    private const val STALE_PART_MS = 60L * 60L * 1000L
    private val writeLock = Any()

    enum class Place { FOLDER, FALLBACK, OTHER, INCOMING }

    /** One backup file found on the phone (or handed to the app), with what its first bytes say. */
    data class Found(
        val key: String,
        val name: String,
        val place: Place,
        val folderLabel: String,
        val file: File?,
        val uri: Uri?,
        val lastModified: Long,
        val size: Long,
        val encrypted: Boolean,
        val books: Int?,
        val rated: Int?,
        val savedAt: Long,
        val problem: String?
    ) {
        val good: Boolean get() = problem == null
        fun entry(): BackupNaming.Entry = BackupNaming.Entry(key, name, lastModified, size, good)
    }

    // ---- Access ----

    fun hasAccess(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED
        }

    /** Android 10+ can save to Documents/Backups/Leafwhirl through MediaStore when access is refused. */
    val hasFallback: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    /** Android 8–10 ask with the storage permission dialog; Android 11+ open the system's access page instead. */
    val usesPermissionDialog: Boolean get() = Build.VERSION.SDK_INT < Build.VERSION_CODES.R

    val LEGACY_PERMISSIONS: Array<String> =
        arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE, Manifest.permission.READ_EXTERNAL_STORAGE)

    /** Android 11+: Settings › "All files access" for Leafwhirl (or the list, or app info). False if none opened. */
    fun openAccessSettings(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        val pkg = Uri.parse("package:${context.packageName}")
        val tries = listOf(
            Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, pkg),
            Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg)
        )
        for (intent in tries) {
            if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(intent) }.isSuccess) return true
        }
        return false
    }

    @Suppress("DEPRECATION")
    private fun storageRoot(): File = Environment.getExternalStorageDirectory()

    fun folder(): File = File(storageRoot(), BackupNaming.FOLDER_PATH)

    private fun fallbackFolder(): File = File(storageRoot(), BackupNaming.FALLBACK_PATH)

    /** True when an earlier install left a Backups/Leafwhirl folder (visible even before access is granted). */
    fun folderExists(): Boolean = runCatching { folder().isDirectory }.getOrDefault(false)

    // ---- The backup itself ----

    /** One backup's content, with the record counts it must have when read back. */
    class Snapshot(val json: String, val books: Int, val rated: Int)

    /** The backup JSON of [state], with the Morning Edition's and discovery's own data and this phone's removals. */
    fun snapshot(context: Context, state: CompleteProfileVault.AppStateBundle): Snapshot {
        val app = context.applicationContext
        val morning = runCatching { MorningContent.exportJson(app) }.getOrNull()
        val supply = runCatching { BookSupply.exportJson(app) }.getOrNull()
        // v3.6.4: Pip's letters and the notes to future you (files on this phone; read from Context only).
        val letters = runCatching { PipLetters.exportJson(app)?.let { JSONObject(it) } }.getOrNull()
        val notes = runCatching { FutureNotes.exportJson(app)?.let { JSONObject(it) } }.getOrNull()
        val json = CompleteProfileVault.serializeToJson(
            state,
            morningContent = morning,
            discoverySupply = supply,
            pretty = true,
            backupHeader = true,
            deletedBooks = BackupTombstones.all(app),
            pipLetters = letters,
            futureNotes = notes
        )
        return Snapshot(json, state.books.size, state.books.count { it.vibe != ShelfVibe.UNRATED })
    }

    private fun encode(json: String, password: CharArray?): ByteArray {
        val plain = json.toByteArray(StandardCharsets.UTF_8)
        return if (password != null) BackupCrypto.encrypt(plain, password) else plain
    }

    /** Thrown when a protected file is opened with no password. */
    class PasswordNeededException : Exception("this backup is protected with a password")

    /** The JSON text of a backup file's bytes (plain or protected). */
    fun decodeText(bytes: ByteArray, password: CharArray?): String {
        if (BackupCrypto.hasMagic(bytes)) {
            if (password == null) throw PasswordNeededException()
            return String(BackupCrypto.decrypt(bytes, password), StandardCharsets.UTF_8)
        }
        return BackupNaming.decodeText(bytes)
    }

    /** (books, rated) in a backup's JSON, or null when it has no "books" list. */
    fun countsOf(text: String): Pair<Int, Int>? = runCatching {
        val arr = JSONObject(text.trim()).optJSONArray("books") ?: return null
        var rated = 0
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optString("vibe", ShelfVibe.UNRATED.name) != ShelfVibe.UNRATED.name) rated += 1
        }
        Pair(arr.length(), rated)
    }.getOrNull()

    /** Null when [written] opens, fully parses and holds the counts of [snap]; else the reason, in plain words. */
    fun verify(written: ByteArray, snap: Snapshot, password: CharArray?): String? {
        val text = runCatching { decodeText(written, password) }.getOrNull() ?: return "it couldn't be opened again"
        val counts = countsOf(text) ?: return "it couldn't be read back"
        if (counts.first != snap.books || counts.second != snap.rated) return "the record counts didn't match"
        if (CompleteProfileVault.deserializeFromJson(text) == null) return "it didn't read back as a backup"
        return null
    }

    sealed class SaveResult {
        data class Saved(val fileName: String, val where: String, val fallback: Boolean, val removed: Int) : SaveResult()
        data class Failed(val reason: String, val kind: String) : SaveResult()
    }

    /**
     * Saves [snap] as a new backup (protected when [password] is given) and verifies it. Then [replace] deletes this
     * app's older backups in that folder, or [keepNewest] keeps only the newest N; nothing is deleted after a
     * failure. One save at a time (Quick save and the auto backup never write together).
     */
    fun save(
        context: Context,
        snap: Snapshot,
        replace: Boolean,
        keepNewest: Int?,
        password: CharArray?,
        trigger: String
    ): SaveResult = synchronized(writeLock) {
        val app = context.applicationContext
        val bytes = try {
            encode(snap.json, password)
        } catch (t: Throwable) {
            BackupLog.add(app, "$trigger save failed: protect ${BackupLog.describe(t)}")
            return SaveResult.Failed("the backup couldn't be protected with your password", "protect")
        }
        var folderProblem: String? = null
        if (hasAccess(app)) {
            try {
                return saveToFolder(app, bytes, snap, password, replace, keepNewest, trigger)
            } catch (e: FolderUnusable) {
                folderProblem = e.message
                BackupLog.add(app, "$trigger save: ${BackupNaming.FOLDER_PATH} unusable (${e.detail})")
            } catch (t: Throwable) {
                BackupLog.add(app, "$trigger save failed: ${BackupLog.describe(t)}")
                return SaveResult.Failed("the backup couldn't be saved", "error")
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return saveToMediaStore(app, bytes, snap, password, replace, keepNewest, trigger)
        }
        BackupLog.add(app, "$trigger save failed: no storage access (Android ${Build.VERSION.SDK_INT})")
        return if (folderProblem != null) {
            SaveResult.Failed("Leafwhirl couldn't write to ${BackupNaming.FOLDER_PATH} ($folderProblem)", "folder")
        } else {
            SaveResult.Failed("Leafwhirl needs storage access to save backups on this phone", "access")
        }
    }

    private class FolderUnusable(reason: String, val detail: String) : Exception(reason)

    private fun freeName(taken: (String) -> Boolean): String {
        var t = LocalDateTime.now().withNano(0)
        repeat(60) {
            val name = BackupNaming.fileName(t)
            if (!taken(name)) return name
            t = t.plusSeconds(1)
        }
        return BackupNaming.fileName(t)
    }

    private fun saveToFolder(
        context: Context,
        bytes: ByteArray,
        snap: Snapshot,
        password: CharArray?,
        replace: Boolean,
        keepNewest: Int?,
        trigger: String
    ): SaveResult {
        val dir = folder()
        if (!dir.isDirectory && !dir.mkdirs() && !dir.isDirectory) {
            throw FolderUnusable("the folder couldn't be made", "mkdirs failed")
        }
        sweepStaleParts(dir)
        val name = freeName { n -> File(dir, n).exists() }
        val part = File(dir, BackupNaming.partName(name))
        val target = File(dir, name)
        try {
            FileOutputStream(part).use { out ->
                out.write(bytes)
                out.flush()
                out.fd.sync()
            }
            if (part.length() != bytes.size.toLong()) error("size mismatch")
            if (!part.renameTo(target)) error("rename failed")
        } catch (t: Throwable) {
            runCatching { part.delete() }
            throw FolderUnusable("the file couldn't be written", BackupLog.describe(t))
        }
        val problem = runCatching { verify(readFileCapped(target), snap, password) }.getOrElse { "it couldn't be read back" }
        if (problem != null) {
            runCatching { target.delete() }
            BackupLog.add(context, "$trigger save failed verification: $problem; new file removed, older kept")
            return SaveResult.Failed("the new backup didn't check out ($problem), so it was removed. Your older backups are untouched", "verify")
        }
        scan(context, target)
        val entries = listDir(dir).map { f -> BackupNaming.Entry(f.absolutePath, f.name, f.lastModified(), f.length()) }
        val plan = when {
            replace -> BackupNaming.replacePlan(entries, name, verified = true)
            keepNewest != null -> BackupNaming.keepNewestPlan(entries, keepNewest)
            else -> emptyList()
        }
        var removed = 0
        for (e in plan) {
            // v3.6.5: only Leafwhirl-backup-….lwb is ever removed automatically (older formats are always kept).
            if (!BackupNaming.isAutoRemovableName(e.name)) continue
            val f = File(e.key)
            if (runCatching { f.delete() }.getOrDefault(false)) {
                removed += 1
                scan(context, f)
            }
        }
        BackupLog.add(
            context,
            "$trigger save ok: ${BackupNaming.FOLDER_PATH}, ${bytes.size} bytes, books=${snap.books} rated=${snap.rated}" +
                (if (password != null) ", protected" else "") + ", removed $removed older"
        )
        return SaveResult.Saved(name, BackupNaming.FOLDER_PATH, fallback = false, removed = removed)
    }

    /** Leftovers of a write that was cut off (the app was ended mid-write) are removed after an hour. */
    private fun sweepStaleParts(dir: File) {
        val now = System.currentTimeMillis()
        dir.listFiles()?.forEach { f ->
            if (f.isFile && BackupNaming.isOwnPartName(f.name) && now - f.lastModified() > STALE_PART_MS) {
                runCatching { f.delete() }
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun saveToMediaStore(
        context: Context,
        bytes: ByteArray,
        snap: Snapshot,
        password: CharArray?,
        replace: Boolean,
        keepNewest: Int?,
        trigger: String
    ): SaveResult {
        val resolver = context.contentResolver
        val collection = MediaStore.Files.getContentUri("external")
        val existing = runCatching { queryFallbackRows(context) }.getOrDefault(emptyList())
        val name = freeName { n -> existing.any { it.name == n } }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, MIME)
            put(MediaStore.MediaColumns.RELATIVE_PATH, BackupNaming.FALLBACK_PATH + "/")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = runCatching { resolver.insert(collection, values) }.getOrNull()
        if (uri == null) {
            BackupLog.add(context, "$trigger save failed: fallback refused a new file")
            return SaveResult.Failed("this phone refused a new file in ${BackupNaming.FALLBACK_PATH}", "fallback")
        }
        try {
            val pfd = resolver.openFileDescriptor(uri, "w") ?: error("no descriptor")
            ParcelFileDescriptor.AutoCloseOutputStream(pfd).use { out ->
                out.write(bytes)
                out.flush()
                out.fd.sync()
            }
            val back = resolver.openInputStream(uri)?.use { readCapped(it) } ?: error("no read-back")
            if (back.size != bytes.size) error("size mismatch")
            val problem = verify(back, snap, password)
            if (problem != null) throw VerifyFailed(problem)
            val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
        } catch (t: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            return if (t is VerifyFailed) {
                BackupLog.add(context, "$trigger fallback save failed verification: ${t.message}; new file removed")
                SaveResult.Failed("the new backup didn't check out (${t.message}), so it was removed. Your older backups are untouched", "verify")
            } else {
                BackupLog.add(context, "$trigger fallback save failed: ${BackupLog.describe(t)}")
                SaveResult.Failed("the backup couldn't be written to ${BackupNaming.FALLBACK_PATH}", "fallback")
            }
        }
        val savedName = queryName(resolver, uri) ?: name
        var removed = 0
        if (replace || keepNewest != null) {
            val rows = runCatching { queryFallbackRows(context) }.getOrDefault(emptyList())
            val entries = rows.map { r -> BackupNaming.Entry(r.uri.toString(), r.name, r.lastModified, r.size) }
            val plan = if (replace) {
                BackupNaming.replacePlan(entries, savedName, verified = true)
            } else {
                BackupNaming.keepNewestPlan(entries, keepNewest ?: BackupPrefs.DEFAULT_KEEP)
            }
            for (e in plan) {
                if (!BackupNaming.isAutoRemovableName(e.name)) continue
                if (runCatching { resolver.delete(Uri.parse(e.key), null, null) }.getOrDefault(0) > 0) removed += 1
            }
        }
        BackupLog.add(
            context,
            "$trigger save ok: ${BackupNaming.FALLBACK_PATH} (fallback), ${bytes.size} bytes, books=${snap.books} " +
                "rated=${snap.rated}" + (if (password != null) ", protected" else "") + ", removed $removed older"
        )
        return SaveResult.Saved(savedName, BackupNaming.FALLBACK_PATH, fallback = true, removed = removed)
    }

    private class VerifyFailed(reason: String) : Exception(reason)

    // ---- Finding backups ----

    private class Row(val uri: Uri, val name: String, val lastModified: Long, val size: Long)

    /** Documents/Backups/Leafwhirl through MediaStore (without access: only the files this install wrote). */
    @RequiresApi(Build.VERSION_CODES.Q)
    private fun queryFallbackRows(context: Context): List<Row> {
        val collection = MediaStore.Files.getContentUri("external")
        val columns = arrayOf(
            BaseColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.SIZE
        )
        val selection = "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?"
        val args = arrayOf(BackupNaming.FALLBACK_PATH + "%")
        val out = ArrayList<Row>()
        context.contentResolver.query(collection, columns, selection, args, null)?.use { c ->
            while (c.moveToNext()) {
                val name: String = (if (c.isNull(1)) null else c.getString(1)) ?: continue
                if (!BackupNaming.isRecognisedName(name)) continue
                out.add(
                    Row(
                        uri = ContentUris.withAppendedId(collection, c.getLong(0)),
                        name = name,
                        // DATE_MODIFIED is in seconds.
                        lastModified = if (c.isNull(2)) 0L else c.getLong(2) * 1000L,
                        size = if (c.isNull(3)) -1L else c.getLong(3)
                    )
                )
            }
        }
        return out
    }

    private fun listDir(dir: File): List<File> =
        dir.listFiles()?.filter { it.isFile && BackupNaming.isRecognisedName(it.name) }.orEmpty()

    /** One folder the backup lists look in; [subfolders]: its visible subfolders too (one level, no deeper). */
    private class ScanPlace(val rel: String, val place: Place, val subfolders: Boolean)

    // v3.6.5: every place a Leafwhirl / PageSwipe backup has ever been saved: 3.6.4 (Backups/Leafwhirl and the
    // fallback), 3.6.3 (the folder picked once: Backups, Download, Documents or the top of the storage, each with a
    // Leafwhirl subfolder), 3.6.1 (Download/Leafwhirl) and the old "Save to" picker (anywhere, often Download or
    // Documents, sometimes a subfolder of them). The first place that lists a file names it.
    private fun scanPlaces(): List<ScanPlace> = listOf(
        ScanPlace(BackupNaming.FOLDER_PATH, Place.FOLDER, false),
        ScanPlace(BackupNaming.FALLBACK_PATH, Place.FALLBACK, false),
        ScanPlace("Backups", Place.OTHER, true),
        ScanPlace(Environment.DIRECTORY_DOWNLOADS + "/Leafwhirl", Place.OTHER, false),
        ScanPlace(Environment.DIRECTORY_DOWNLOADS, Place.OTHER, true),
        ScanPlace(Environment.DIRECTORY_DOCUMENTS + "/Leafwhirl", Place.OTHER, false),
        ScanPlace(Environment.DIRECTORY_DOCUMENTS, Place.OTHER, true),
        ScanPlace("Leafwhirl", Place.OTHER, false),
        ScanPlace("", Place.OTHER, false)
    )

    private const val MAX_SCANNED_FILES = 600

    /**
     * v3.6.5: every backup in the scanned places, judged by what is inside, never by the name alone: any *.lwb, and
     * any *.json / *.txt / extension-less file up to 24 MB whose first bytes look like a Leafwhirl or PageSwipe backup
     * (a renamed "my books.json" counts). Files with a backup's name are listed even when damaged, greyed out with
     * the reason. [everyJsonFile]: "Show every .json file", so a file is listed even when the sniffing misses it (the
     * confirm card then says exactly what is wrong with it). Needs storage access; newest first.
     */
    private fun scanForBackups(everyJsonFile: Boolean): List<Found> {
        val root = storageRoot()
        val seen = HashSet<String>()
        val out = ArrayList<Found>()
        var examined = 0
        fun consider(f: File, place: Place, label: String) {
            if (examined >= MAX_SCANNED_FILES) return
            val name = f.name
            val recognised = BackupNaming.isRecognisedName(name)
            val listAnyway = everyJsonFile && BackupNaming.isJsonOrTextName(name)
            if (!recognised && !listAnyway && !BackupNaming.isSniffableName(name)) return
            val key = runCatching { f.canonicalPath }.getOrDefault(f.absolutePath)
            if (!seen.add(key)) return
            examined += 1
            val size = runCatching { f.length() }.getOrDefault(-1L)
            if (!recognised && !listAnyway) {
                if (size <= 0L || size > MAX_BYTES) return
                val head = runCatching { f.inputStream().use { readUpTo(it, HEAD_BYTES) } }.getOrNull() ?: return
                if (!BackupNaming.looksLikeBackupHead(head)) return
            }
            out.add(describeFile(f, place, label, name))
        }
        for (p in scanPlaces()) {
            val dir = if (p.rel.isEmpty()) root else File(root, p.rel)
            val label = if (p.rel.isEmpty()) BackupNaming.INTERNAL_STORAGE else p.rel
            val children = runCatching { dir.listFiles() }.getOrNull() ?: continue
            children.filter { it.isFile }.forEach { consider(it, p.place, label) }
            if (!p.subfolders) continue
            children.filter { it.isDirectory && !it.name.startsWith(".") }.sortedBy { it.name }.forEach { sub ->
                val inner = runCatching { sub.listFiles() }.getOrNull() ?: return@forEach
                inner.filter { it.isFile }.forEach { consider(it, Place.OTHER, "${p.rel}/${sub.name}") }
            }
        }
        return newestFirst(out)
    }

    /**
     * "All backups" and "Restore latest": with access, every backup in the scanned places (Backups/Leafwhirl,
     * Backups, Download, Documents, … see [scanPlaces]); without it, the fallback files this install made.
     */
    fun listBackups(context: Context): List<Found> {
        val app = context.applicationContext
        if (hasAccess(app)) return scanForBackups(everyJsonFile = false)
        val out = ArrayList<Found>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { queryFallbackRows(app) }.getOrDefault(emptyList()).forEach { r ->
                out.add(describeUri(app, r.uri, r.name, Place.FALLBACK, BackupNaming.FALLBACK_PATH, r.lastModified, r.size))
            }
        }
        return newestFirst(out)
    }

    /** "Import a file": the same places; [everyJsonFile] also lists every .json / .txt file there. Needs access. */
    fun importCandidates(context: Context, everyJsonFile: Boolean = false): List<Found> {
        if (!hasAccess(context.applicationContext)) return emptyList()
        return scanForBackups(everyJsonFile)
    }

    private fun newestFirst(list: List<Found>): List<Found> {
        val byKey = list.associateBy { it.key }
        return BackupNaming.newestFirst(list.map { it.entry() }).mapNotNull { byKey[it.key] }
    }

    private val describeCache = LinkedHashMap<String, Found>()

    private fun cached(key: String, build: () -> Found): Found {
        synchronized(describeCache) { describeCache[key]?.let { return it } }
        val made = build()
        synchronized(describeCache) {
            if (describeCache.size > 200) describeCache.clear()
            describeCache[key] = made
        }
        return made
    }

    private fun describeFile(f: File, place: Place, label: String, displayName: String): Found {
        val size = f.length()
        val modified = f.lastModified()
        return cached("${f.absolutePath}|$size|$modified|$displayName") {
            describe(
                key = f.absolutePath, name = displayName, place = place, label = label, file = f, uri = null,
                lastModified = modified, size = size,
                head = { runCatching { f.inputStream().use { readUpTo(it, HEAD_BYTES) } }.getOrNull() },
                tail = { runCatching { readTail(f, 64) }.getOrNull() },
                whole = { runCatching { readFileCapped(f) }.getOrNull() }
            )
        }
    }

    private fun describeUri(
        context: Context,
        uri: Uri,
        name: String,
        place: Place,
        label: String,
        lastModified: Long,
        size: Long
    ): Found = cached("$uri|$size|$lastModified") {
        val whole = runCatching { context.contentResolver.openInputStream(uri)?.use { readCapped(it) } }.getOrNull()
        describe(
            key = uri.toString(), name = name, place = place, label = label, file = null, uri = uri,
            lastModified = lastModified, size = if (size >= 0L) size else (whole?.size?.toLong() ?: -1L),
            head = { whole?.let { w -> w.copyOf(minOf(w.size, HEAD_BYTES)) } },
            tail = { whole?.let { w -> w.copyOfRange(maxOf(0, w.size - 64), w.size) } },
            whole = { whole }
        )
    }

    private fun describe(
        key: String,
        name: String,
        place: Place,
        label: String,
        file: File?,
        uri: Uri?,
        lastModified: Long,
        size: Long,
        head: () -> ByteArray?,
        tail: () -> ByteArray?,
        whole: () -> ByteArray?
    ): Found {
        val entryTime = BackupNaming.savedAt(BackupNaming.Entry(key, name, lastModified, size))
        fun result(encrypted: Boolean, books: Int?, rated: Int?, savedAt: Long, problem: String?) =
            Found(key, name, place, label, file, uri, lastModified, size, encrypted, books, rated, savedAt, problem)
        if (size == 0L) return result(false, null, null, entryTime, "empty file")
        if (size > MAX_BYTES) return result(false, null, null, entryTime, "too large to be a Leafwhirl backup")
        val first = head() ?: return result(false, null, null, entryTime, "couldn't be opened")
        val format = BackupNaming.sniff(first)
        if (format == BackupNaming.Format.ENCRYPTED) {
            val h = BackupCrypto.readHeader(first)
            val damaged = h == null || (size >= 0L && size < h.length + BackupCrypto.TAG_BITS / 8)
            return result(true, null, null, entryTime, if (damaged) "damaged (the file is cut short)" else null)
        }
        // v3.6.5: judged by content (a BOM, UTF-16 or a stray line above the JSON is fine).
        if (format != BackupNaming.Format.JSON && !BackupNaming.looksLikeBackupHead(first)) {
            return result(false, null, null, entryTime, "isn't a Leafwhirl backup (it doesn't hold backup data)")
        }
        val summary = BackupNaming.headerSummary(BackupNaming.decodeText(first))
        if (summary != null) {
            val cutShort = tail()?.let { BackupNaming.jsonLooksCutShort(it) } ?: false
            if (cutShort) return result(false, null, null, entryTime, "damaged (the file is cut short)")
            val saved = if (summary.savedAt > 0L) summary.savedAt else entryTime
            return result(false, summary.books, summary.rated, saved, null)
        }
        // Any backup before 3.6.4 has no header: the whole file is read once and judged exactly as a restore reads it.
        val bytes = whole() ?: return result(false, null, null, entryTime, "couldn't be read")
        return when (val j = judgePlain(bytes)) {
            is Judged.Ok -> result(false, j.books, j.rated, entryTime, null)
            is Judged.Bad -> result(false, null, null, entryTime, j.reason)
        }
    }

    /** What a plain (unprotected) backup holds, judged exactly as the confirm card and the restore read it. */
    private sealed class Judged {
        class Ok(val text: String, val books: Int, val rated: Int) : Judged()
        class Bad(val reason: String) : Judged()
    }

    /**
     * v3.6.5: a plain backup's bytes judged by content only (never the name): UTF-8 or UTF-16, a BOM, pretty or
     * compact, any field order, and a JSON object with something stray before or after it all restore. The reason
     * a file isn't one is said in plain words.
     */
    private fun judgePlain(bytes: ByteArray): Judged {
        val text = BackupNaming.decodeText(bytes)
        if (text.isBlank()) return Judged.Bad("it's empty")
        val inner = BackupNaming.extractJsonObject(text)
        val tries = ArrayList<String>(2)
        tries.add(text)
        if (inner != null && inner != text.trim()) tries.add(inner)
        for (t in tries) {
            if (!CompleteProfileVault.looksLikeBackup(t)) continue
            val counts = countsOf(t) ?: continue
            return Judged.Ok(t, counts.first, counts.second)
        }
        val parsed = inner != null && runCatching { JSONObject(inner) }.isSuccess
        val tail = bytes.copyOfRange(maxOf(0, bytes.size - 64), bytes.size)
        // A photo or other binary file often holds a stray "{" byte: it must not read as a damaged backup.
        val head = bytes.copyOf(minOf(bytes.size, HEAD_BYTES))
        val jsonLike = BackupNaming.sniff(head) == BackupNaming.Format.JSON || BackupNaming.looksLikeBackupHead(head)
        return when {
            !jsonLike || (inner == null && !text.contains('{')) ->
                Judged.Bad("it isn't a Leafwhirl backup (it holds no backup data)")
            parsed -> Judged.Bad("it's a JSON file, but not a Leafwhirl backup (it has no list of books)")
            BackupNaming.jsonLooksCutShort(tail) -> Judged.Bad("damaged (the file is cut short)")
            else -> Judged.Bad("damaged (its contents can't be read as a backup)")
        }
    }

    // ---- Opening one for the confirm card ----

    sealed class Opened {
        class Ready(val text: String, val books: Int, val rated: Int, val savedAt: Long, val usedPhonePassword: Boolean) : Opened()
        object NeedsPassword : Opened()
        object WrongPassword : Opened()
        class Problem(val reason: String) : Opened()
    }

    /**
     * Reads and checks [f] for a restore. A protected file is opened with [password], else (when [tryPhonePassword])
     * with this phone's own backup password; with neither it [Opened.NeedsPassword].
     */
    fun open(context: Context, f: Found, password: CharArray?, tryPhonePassword: Boolean): Opened {
        val app = context.applicationContext
        val bytes = try {
            readBytes(app, f)
        } catch (t: Throwable) {
            BackupLog.add(app, "open failed: read ${BackupLog.describe(t)}")
            return Opened.Problem("Couldn't read that file: ${readProblem(t)}.")
        }
        if (bytes.isEmpty()) return Opened.Problem("That file is empty, so it can't be a Leafwhirl backup.")
        var usedPhonePassword = false
        val plainBytes: ByteArray = if (BackupCrypto.hasMagic(bytes)) {
            val phone = if (password == null && tryPhonePassword) BackupPrefs.rememberedPassword(app) else null
            val pw = password ?: phone ?: return Opened.NeedsPassword
            val plain = try {
                BackupCrypto.decrypt(bytes, pw)
            } catch (e: BackupCrypto.WrongPasswordException) {
                BackupLog.add(app, "open: protected file not opened (password didn't match)")
                return if (phone != null) Opened.NeedsPassword else Opened.WrongPassword
            } catch (t: Throwable) {
                BackupLog.add(app, "open failed: protected file ${BackupLog.describe(t)}")
                return Opened.Problem("This protected backup is damaged and can't be opened.")
            } finally {
                phone?.fill(' ')
            }
            usedPhonePassword = phone != null
            plain
        } else {
            bytes
        }
        // v3.6.5: judged by content only; the file's name and type play no part.
        val judged = judgePlain(plainBytes)
        if (judged is Judged.Bad) {
            BackupLog.add(
                app,
                "open: not restorable (${judged.reason}; ${BackupNaming.sniff(bytes.copyOf(minOf(bytes.size, 64)))}, " +
                    "${bytes.size} bytes)"
            )
            return Opened.Problem("Can't restore that file: ${judged.reason}.")
        }
        val ok = judged as Judged.Ok
        val header = BackupNaming.headerSummary(ok.text.take(HEAD_BYTES))
        val savedAt = header?.savedAt?.takeIf { it > 0L } ?: f.savedAt
        BackupLog.add(app, "open ok: ${bytes.size} bytes, books=${ok.books} rated=${ok.rated}" + if (header == null) ", older format" else "")
        return Opened.Ready(ok.text, ok.books, ok.rated, savedAt, usedPhonePassword)
    }

    /** Why a file couldn't be read, in plain words (never a path or a uri). */
    fun readProblem(t: Throwable): String {
        val msg = t.message.orEmpty()
        return when {
            msg.contains("too large", ignoreCase = true) -> "it's larger than 24 MB, too large to be a Leafwhirl backup"
            t is SecurityException -> "Leafwhirl wasn't given permission to open it"
            t is java.io.FileNotFoundException -> "it isn't there any more, or Leafwhirl isn't allowed to open it"
            msg.isNotBlank() -> BackupNaming.sanitizeForLog(msg).take(80)
            else -> t.javaClass.simpleName
        }
    }

    private fun readBytes(context: Context, f: Found): ByteArray {
        val file = f.file
        if (file != null) return readFileCapped(file)
        val uri = f.uri ?: error("nothing to read")
        return context.contentResolver.openInputStream(uri)?.use { readCapped(it) } ?: error("couldn't open")
    }

    // ---- Cleanup ----

    /** Deletes [targets] (already filtered by BackupNaming's plans). Returns how many went. */
    fun delete(context: Context, targets: List<Found>): Int {
        val app = context.applicationContext
        var n = 0
        for (f in targets) {
            if (!BackupNaming.isOwnName(f.name)) continue
            // v3.6.5: the lists also show Download / Documents; clean up only ever touches the backup folders.
            if (f.place != Place.FOLDER && f.place != Place.FALLBACK) continue
            val ok = runCatching {
                val file = f.file
                val uri = f.uri
                when {
                    file != null -> file.delete().also { if (it) scan(app, file) }
                    uri != null -> app.contentResolver.delete(uri, null, null) > 0
                    else -> false
                }
            }.getOrDefault(false)
            if (ok) n += 1
        }
        synchronized(describeCache) { describeCache.clear() }
        BackupLog.add(app, "cleanup: removed $n of ${targets.size} ticked")
        return n
    }

    // ---- Share a copy ----

    /** Writes a fresh, verified backup into the app's share folder and returns its FileProvider uri, or null. */
    fun writeForShare(context: Context, snap: Snapshot, password: CharArray?): Uri? = runCatching {
        val dir = File(context.cacheDir, SHARE_DIR).apply { mkdirs() }
        dir.listFiles()?.forEach { old -> runCatching { old.delete() } }
        val file = File(dir, BackupNaming.fileName(LocalDateTime.now().withNano(0)))
        file.writeBytes(encode(snap.json, password))
        if (verify(file.readBytes(), snap, password) != null) error("share copy didn't verify")
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }.onFailure { t -> BackupLog.add(context, "share failed: ${BackupLog.describe(t)}") }.getOrNull()

    /** The Android share sheet for a backup file. False when nothing could open. */
    fun openShareSheet(context: Context, uri: Uri): Boolean = runCatching {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = MIME
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Leafwhirl backup")
            clipData = ClipData.newRawUri(null, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, "Share a copy of your Leafwhirl backup")
        if (context !is Activity) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(chooser)
        true
    }.getOrDefault(false)

    // ---- Open with… / Share → Leafwhirl ----

    /**
     * Copies a file handed to the app into its own cache (the sender's grant may not last) and describes it. v3.6.5:
     * any type and any name (content: or file:); only what is inside decides.
     */
    fun takeIncoming(context: Context, uri: Uri): Found {
        val app = context.applicationContext
        val resolver = context.contentResolver
        val shown = queryName(resolver, uri)?.takeIf { it.isNotBlank() }
            ?: (if (uri.scheme == "file") uri.lastPathSegment else null)?.takeIf { it.isNotBlank() }
            ?: "Shared file"
        val bytes = resolver.openInputStream(uri)?.use { readCapped(it) }
            ?: error("the app that shared it didn't hand the file over")
        return keepIncoming(app, bytes, shown)
    }

    /** v3.6.5: a backup shared as text (some apps share a file's contents instead of the file). */
    fun takeIncomingText(context: Context, text: String): Found =
        keepIncoming(context.applicationContext, text.toByteArray(StandardCharsets.UTF_8), "Shared text")

    private fun keepIncoming(app: Context, bytes: ByteArray, shown: String): Found {
        val dir = File(app.cacheDir, INCOMING_DIR).apply { mkdirs() }
        dir.listFiles()?.forEach { old -> runCatching { old.delete() } }
        val copy = File(dir, "incoming-${System.currentTimeMillis()}.bin")
        copy.writeBytes(bytes)
        BackupLog.add(
            app,
            "incoming file received: ${bytes.size} bytes, ${BackupNaming.sniff(bytes.copyOf(minOf(bytes.size, HEAD_BYTES)))}, " +
                "looks like a backup: ${BackupNaming.looksLikeBackupHead(bytes.copyOf(minOf(bytes.size, HEAD_BYTES)))}"
        )
        return describeIncoming(copy, shown)
    }

    /** The app's cached copy of a handed-in file, described (again after a recreated window). */
    fun describeIncoming(copy: File, shownName: String): Found {
        if (!copy.isFile) error("the shared file's copy is gone; share it again")
        return describeFile(copy, Place.INCOMING, "Shared with Leafwhirl", shownName)
    }

    /** The card's source line for a hand-off that couldn't be read at all. */
    fun incomingPlaceholder(shownName: String): Found = Found(
        key = "incoming:$shownName", name = shownName, place = Place.INCOMING, folderLabel = "Shared with Leafwhirl",
        file = null, uri = null, lastModified = 0L, size = -1L, encrypted = false, books = null, rated = null,
        savedAt = 0L, problem = "couldn't be read"
    )

    // ---- Small helpers ----

    private fun scan(context: Context, f: File) {
        runCatching { MediaScannerConnection.scanFile(context.applicationContext, arrayOf(f.absolutePath), null, null) }
    }

    private fun queryName(resolver: ContentResolver, uri: Uri): String? = runCatching {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getString(0) else null
        }
    }.getOrNull()

    private fun readUpTo(input: InputStream, max: Int): ByteArray {
        val buffer = ByteArray(max)
        var total = 0
        while (total < max) {
            val n = input.read(buffer, total, max - total)
            if (n < 0) break
            total += n
        }
        return buffer.copyOf(total)
    }

    private fun readCapped(input: InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            out.write(buffer, 0, n)
            total += n
            if (total > MAX_BYTES) error("that file is too large to be a Leafwhirl backup")
        }
        return out.toByteArray()
    }

    private fun readFileCapped(f: File): ByteArray {
        if (f.length() > MAX_BYTES) error("that file is too large to be a Leafwhirl backup")
        return f.inputStream().use { readCapped(it) }
    }

    private fun readTail(f: File, n: Int): ByteArray = RandomAccessFile(f, "r").use { raf ->
        val len = raf.length()
        val take = minOf(n.toLong(), len).toInt()
        val out = ByteArray(take)
        raf.seek(len - take)
        raf.readFully(out)
        out
    }
}
