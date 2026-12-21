package com.pageswipe.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.IntentCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Collections
import java.util.IdentityHashMap

/**
 * v3.6.4: a file handed to Leafwhirl with Open with… or Share (MainActivity.handleLaunchExtras calls [accept]).
 * The backup screen takes it and shows the one confirm card; a file is never imported silently.
 */
object BackupIncoming {
    private var pending: Uri? = null
    val tick = mutableIntStateOf(0)

    fun accept(intent: Intent?): Boolean {
        if (intent == null) return false
        // A foreign intent's extras can fail to unpack: that is never worth a crash at launch.
        val uri: Uri? = runCatching {
            when (intent.action) {
                Intent.ACTION_VIEW -> intent.data
                Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                else -> null
            }
        }.getOrNull()
        if (uri == null) return false
        synchronized(this) { pending = uri }
        tick.intValue += 1
        return true
    }

    fun take(): Uri? = synchronized(this) {
        val u = pending
        pending = null
        u
    }
}

/**
 * v3.6.4 Settings › Backup & restore: the state and actions behind the screen (BackupScreen.kt). All file work runs
 * off the main thread (BackupFiles.kt); the shelf is read and applied on the main thread through [currentState] and
 * [applyRestored]. Every way of restoring (the list, Restore latest, Import a file, Open with…, Share → Leafwhirl and
 * the first-run offer) ends in the same confirm card ([confirm]).
 */
@Stable
class BackupCenter internal constructor(
    private val context: Context,
    private val scope: CoroutineScope,
    private val currentState: () -> CompleteProfileVault.AppStateBundle,
    private val applyRestored: (CompleteProfileVault.AppStateBundle) -> Unit,
    private val status: (String) -> Unit,
    firstRun: Boolean
) {
    private val app: Context = context.applicationContext

    enum class Page { MAIN, ALL, CLEANUP, IMPORT, DIAGNOSTICS }

    /** The first-run offer, shown before Pip's welcome question. */
    sealed class FirstRunOffer {
        class RestoreLatest(val found: BackupFiles.Found) : FirstRunOffer()
        object AskAccess : FirstRunOffer()
    }

    /** The one confirm card. [opened] is null while the file is being read. */
    @Stable
    class ConfirmState(val source: BackupFiles.Found) {
        var opened by mutableStateOf<BackupFiles.Opened?>(null)
        var password by mutableStateOf("")
        var error by mutableStateOf<String?>(null)
        var working by mutableStateOf(false)
    }

    var screenOpen by mutableStateOf(false)
        private set
    var page by mutableStateOf(Page.MAIN)
    var hasAccess by mutableStateOf(false)
        private set
    var accessPromptDone by mutableStateOf(true)
        private set
    var backups by mutableStateOf<List<BackupFiles.Found>>(emptyList())
        private set
    var listed by mutableStateOf(false)
        private set
    var scanning by mutableStateOf(false)
        private set
    var candidates by mutableStateOf<List<BackupFiles.Found>>(emptyList())
        private set
    var candidatesListed by mutableStateOf(false)
        private set
    var saveMode by mutableStateOf(BackupSaveMode.REPLACE)
        private set
    var autoOn by mutableStateOf(true)
        private set
    var autoKeep by mutableIntStateOf(BackupPrefs.DEFAULT_KEEP)
        private set
    var protectOn by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
        private set
    var busy by mutableStateOf<String?>(null)
        private set
    var askSaveOpen by mutableStateOf(false)
    var passwordDialogOpen by mutableStateOf(false)
    var diagnostics by mutableStateOf("")
        private set
    var confirm by mutableStateOf<ConfirmState?>(null)
        private set
    var firstRunOffer by mutableStateOf<FirstRunOffer?>(null)
        private set
    var firstRunPending by mutableStateOf(firstRun)
        private set
    var cleanupTicked by mutableStateOf<Set<String>>(emptySet())
    private var lastSavedAt by mutableStateOf(0L)
    private var lastSavedWhere by mutableStateOf<String?>(null)
    private var started = false
    private var loadedOnce = false

    /** Pip's welcome question waits while the first-run offer, the confirm card or this screen is up. */
    val holdsPip: Boolean get() = firstRunPending || firstRunOffer != null || confirm != null || screenOpen

    private fun use24h(): Boolean = runCatching { DateFormat.is24HourFormat(context) }.getOrDefault(false)

    fun words(epochMillis: Long): String =
        BackupNaming.whenInWords(epochMillis, System.currentTimeMillis(), use24h = use24h())

    /** The newest good backup (tagged "Latest"). */
    val latest: BackupFiles.Found?
        get() {
            val list = backups
            val pick = BackupNaming.latest(list.map { it.entry() }) ?: return null
            return list.firstOrNull { it.key == pick.key }
        }

    /** "Last backup: Today, 4:20 pm · Backups/Leafwhirl" or "No backups yet". */
    val statusLine: String
        get() {
            val newest = latest
            if (newest != null) return "Last backup: ${words(newest.savedAt)} · ${newest.folderLabel}"
            if (!listed && lastSavedAt > 0L) return "Last backup: ${words(lastSavedAt)} · ${lastSavedWhere ?: BackupNaming.FOLDER_PATH}"
            return if (listed) "No backups yet" else "Checking your backups…"
        }

    /** True when backups go to the fallback folder (no access): said in one plain line. */
    val usingFallback: Boolean get() = !hasAccess

    // ---- Start, resume ----

    fun start() {
        if (started) return
        started = true
        scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    BackupSchedule.sync(app)
                    val access = BackupFiles.hasAccess(app)
                    // Granted once: the "Allow access" card never comes back (only this screen asks again).
                    if (access) BackupPrefs.setAccessPromptDone(app)
                    Loaded(
                        access = access,
                        promptDone = BackupPrefs.accessPromptDone(app),
                        mode = BackupPrefs.saveMode(app),
                        auto = BackupPrefs.autoOn(app),
                        keep = BackupPrefs.autoKeep(app),
                        protect = BackupPrefs.protectOn(app),
                        lastAt = BackupPrefs.lastBackupAt(app),
                        lastWhere = BackupPrefs.lastBackupWhere(app),
                        notice = BackupPrefs.pendingNotice(app)?.also { BackupPrefs.clearPendingNotice(app) }
                    )
                }.getOrNull()
            }
            loadedOnce = true
            if (loaded != null) {
                hasAccess = loaded.access
                accessPromptDone = loaded.promptDone || loaded.access
                saveMode = loaded.mode
                autoOn = loaded.auto
                autoKeep = loaded.keep
                protectOn = loaded.protect
                lastSavedAt = loaded.lastAt
                lastSavedWhere = loaded.lastWhere
                loaded.notice?.let { line ->
                    delay(1500L)
                    status(line)
                }
            }
        }
        if (firstRunPending) runFirstRunCheck()
    }

    private class Loaded(
        val access: Boolean,
        val promptDone: Boolean,
        val mode: BackupSaveMode,
        val auto: Boolean,
        val keep: Int,
        val protect: Boolean,
        val lastAt: Long,
        val lastWhere: String?,
        val notice: String?
    )

    /** Back from Android's access page (or any return to the app): access is checked again. */
    fun onResume() {
        if (!loadedOnce) return
        scope.launch {
            val now = withContext(Dispatchers.IO) { runCatching { BackupFiles.hasAccess(app) }.getOrDefault(false) }
            val changed = now != hasAccess
            hasAccess = now
            if (now && !accessPromptDone) {
                accessPromptDone = true
                withContext(Dispatchers.IO) { BackupPrefs.setAccessPromptDone(app) }
            }
            if (!changed) return@launch
            BackupLog.add(app, "storage access is now ${if (now) "on" else "off"}")
            if (now && firstRunOffer is FirstRunOffer.AskAccess) {
                firstRunOffer = null
                firstRunPending = true
                runFirstRunCheck()
            }
            if (screenOpen) {
                refresh()
                if (page == Page.IMPORT) refreshCandidates()
            }
        }
    }

    /** Android 8–10: the storage permission dialog answered. */
    fun onPermissionResult() {
        onResume()
        scope.launch {
            val now = withContext(Dispatchers.IO) {
                BackupPrefs.setAccessPromptDone(app)
                runCatching { BackupFiles.hasAccess(app) }.getOrDefault(false)
            }
            accessPromptDone = true
            if (!now) {
                say(
                    if (BackupFiles.hasFallback) {
                        "Storage access wasn't allowed, so backups are saved in ${BackupNaming.FALLBACK_PATH}."
                    } else {
                        "Storage access wasn't allowed. You can allow it in Settings › Apps › Leafwhirl › Permissions."
                    }
                )
            }
        }
    }

    /** Android 11+: opens Settings › All files access for Leafwhirl. */
    fun openSystemAccess() {
        if (!BackupFiles.openAccessSettings(context)) {
            say("This phone couldn't open its access settings. You can allow it in Settings › Apps › Leafwhirl.")
        }
    }

    /** "Not now": the card goes away; access can still be allowed from this screen. */
    fun notNow() {
        accessPromptDone = true
        if (firstRunOffer is FirstRunOffer.AskAccess) firstRunOffer = null
        scope.launch { withContext(Dispatchers.IO) { BackupPrefs.setAccessPromptDone(app) } }
    }

    // ---- The screen ----

    fun openScreen() {
        page = Page.MAIN
        message = null
        screenOpen = true
        refresh()
    }

    fun closeScreen() {
        screenOpen = false
        page = Page.MAIN
        cleanupTicked = emptySet()
    }

    /** System Back: a sub-page goes back to the main page, the main page closes the screen. */
    fun back() {
        if (page != Page.MAIN) page = Page.MAIN else closeScreen()
    }

    fun showPage(p: Page) {
        page = p
        when (p) {
            Page.IMPORT -> refreshCandidates()
            Page.DIAGNOSTICS -> scope.launch { diagnostics = withContext(Dispatchers.IO) { BackupLog.read(app) } }
            Page.CLEANUP -> cleanupTicked = emptySet()
            else -> {}
        }
    }

    fun refresh() {
        scope.launch {
            scanning = true
            val found = withContext(Dispatchers.IO) {
                runCatching { Pair(BackupFiles.hasAccess(app), BackupFiles.listBackups(app)) }.getOrNull()
            }
            if (found != null) {
                hasAccess = found.first
                backups = found.second
            }
            listed = true
            scanning = false
        }
    }

    private fun refreshCandidates() {
        scope.launch {
            candidatesListed = false
            candidates = withContext(Dispatchers.IO) {
                runCatching { BackupFiles.importCandidates(app) }.getOrDefault(emptyList())
            }
            candidatesListed = true
        }
    }

    private fun say(line: String) {
        message = line
        status(line)
    }

    // ---- Saving ----

    /** Quick save (the screen and the Reading DNA tab's "Save Local Backup"): one tap, no dialog unless "Ask". */
    fun quickSave() {
        if (busy != null) return
        if (saveMode == BackupSaveMode.ASK) {
            askSaveOpen = true
            return
        }
        save(replace = saveMode == BackupSaveMode.REPLACE)
    }

    fun save(replace: Boolean) {
        askSaveOpen = false
        if (busy != null) return
        val state = currentState()
        val protect = protectOn
        busy = "Saving…"
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val password = if (protect) BackupPrefs.rememberedPassword(app) else null
                    if (protect && password == null) {
                        BackupFiles.SaveResult.Failed(
                            "Leafwhirl no longer has your backup password. Turn Protect backups with a password off and on again",
                            "password"
                        )
                    } else {
                        try {
                            val snap = BackupFiles.snapshot(app, state)
                            BackupFiles.save(app, snap, replace = replace, keepNewest = null, password = password, trigger = "quick save")
                        } finally {
                            password?.fill(' ')
                        }
                    }
                }.getOrElse { t ->
                    BackupLog.add(app, "quick save failed: ${BackupLog.describe(t)}")
                    BackupFiles.SaveResult.Failed("the backup couldn't be saved", "error")
                }
            }
            busy = null
            when (result) {
                is BackupFiles.SaveResult.Saved -> {
                    withContext(Dispatchers.IO) { BackupPrefs.noteBackupSaved(app, result.where) }
                    lastSavedAt = System.currentTimeMillis()
                    lastSavedWhere = result.where
                    val removed = if (result.removed > 0) {
                        " Removed ${result.removed} older backup${if (result.removed == 1) "" else "s"}."
                    } else {
                        ""
                    }
                    val fallback = if (result.fallback) {
                        " Leafwhirl can't use ${BackupNaming.FOLDER_PATH} without access, so it saved here instead."
                    } else {
                        ""
                    }
                    say("Saved ${result.fileName} in ${result.where}.$fallback$removed")
                }
                is BackupFiles.SaveResult.Failed -> say("Backup not saved: ${result.reason}.")
            }
            if (screenOpen) refresh()
        }
    }

    fun setMode(mode: BackupSaveMode) {
        saveMode = mode
        scope.launch { withContext(Dispatchers.IO) { BackupPrefs.setSaveMode(app, mode) } }
    }

    fun setAuto(on: Boolean) {
        autoOn = on
        scope.launch {
            withContext(Dispatchers.IO) {
                BackupPrefs.setAutoOn(app, on)
                BackupSchedule.sync(app)
            }
        }
    }

    fun setKeep(keep: Int) {
        autoKeep = keep
        scope.launch { withContext(Dispatchers.IO) { BackupPrefs.setAutoKeep(app, keep) } }
    }

    fun turnProtectionOn(password: String) {
        val chars = password.toCharArray()
        passwordDialogOpen = false
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                try {
                    runCatching { BackupPrefs.enableProtection(app, chars) }.getOrDefault(false)
                } finally {
                    chars.fill(' ')
                }
            }
            if (!ok) withContext(Dispatchers.IO) { BackupPrefs.disableProtection(app) }
            protectOn = ok
            BackupLog.add(app, if (ok) "protection turned on" else "protection couldn't be turned on (keystore)")
            say(
                if (ok) {
                    "New backups are protected with your password. Keep it somewhere safe: without it they can't be opened."
                } else {
                    "This phone couldn't keep the password safely, so protection stays off."
                }
            )
        }
    }

    fun turnProtectionOff() {
        protectOn = false
        scope.launch {
            withContext(Dispatchers.IO) { BackupPrefs.disableProtection(app) }
            BackupLog.add(app, "protection turned off")
            say("New backups are saved without a password. Protected backups still open with their password.")
        }
    }

    // ---- Share a copy ----

    fun shareCopy() {
        if (busy != null) return
        val state = currentState()
        val protect = protectOn
        busy = "Preparing a copy…"
        scope.launch {
            val uri = withContext(Dispatchers.IO) {
                runCatching {
                    val password = if (protect) BackupPrefs.rememberedPassword(app) else null
                    try {
                        if (protect && password == null) null else BackupFiles.writeForShare(app, BackupFiles.snapshot(app, state), password)
                    } finally {
                        password?.fill(' ')
                    }
                }.getOrNull()
            }
            busy = null
            if (uri == null || !BackupFiles.openShareSheet(context, uri)) {
                say("Couldn't prepare a copy to share.")
            }
        }
    }

    // ---- Cleanup ----

    /** Own-name files that may be ticked (never the newest). */
    fun tickable(f: BackupFiles.Found): Boolean {
        if (!BackupNaming.isOwnName(f.name)) return false
        val newest = BackupNaming.newestFirst(backups.map { it.entry() }).firstOrNull()
        return f.key != newest?.key
    }

    fun toggleTick(f: BackupFiles.Found) {
        if (!tickable(f)) return
        cleanupTicked = if (f.key in cleanupTicked) cleanupTicked - f.key else cleanupTicked + f.key
    }

    /** "Keep newest N": ticks every own backup beyond the newest N (nothing is deleted until "Delete ticked"). */
    fun tickBeyond(keep: Int) {
        val plan = BackupNaming.keepNewestPlan(backups.map { it.entry() }, keep)
        cleanupTicked = plan.map { it.key }.toSet()
    }

    fun deleteTicked() {
        if (busy != null) return
        val list = backups
        val plan = BackupNaming.manualPlan(list.map { it.entry() }, cleanupTicked)
        val keys = plan.map { it.key }.toHashSet()
        val targets = list.filter { it.key in keys }
        if (targets.isEmpty()) {
            say("Nothing to delete: the newest backup and the only good one are always kept.")
            return
        }
        busy = "Deleting…"
        scope.launch {
            val n = withContext(Dispatchers.IO) { runCatching { BackupFiles.delete(app, targets) }.getOrDefault(0) }
            busy = null
            cleanupTicked = emptySet()
            say(if (n == 1) "Deleted 1 old backup." else "Deleted $n old backups.")
            refresh()
        }
    }

    // ---- Restore: the one confirm card ----

    fun restoreLatest() {
        val pick = latest
        if (pick != null) {
            openConfirm(pick)
            return
        }
        scope.launch {
            val list = withContext(Dispatchers.IO) { runCatching { BackupFiles.listBackups(app) }.getOrDefault(emptyList()) }
            backups = list
            listed = true
            val again = latest
            if (again != null) openConfirm(again) else say("No backups found yet. Quick save makes your first one.")
        }
    }

    fun openConfirm(found: BackupFiles.Found) {
        if (!found.good) {
            say("That file can't be restored: ${found.problem}.")
            return
        }
        val card = ConfirmState(found)
        confirm = card
        scope.launch {
            card.opened = withContext(Dispatchers.IO) {
                runCatching { BackupFiles.open(app, found, password = null, tryPhonePassword = true) }
                    .getOrElse { BackupFiles.Opened.Problem("That file couldn't be read.") }
            }
        }
    }

    fun unlock() {
        val card = confirm ?: return
        if (card.working) return
        val chars = card.password.toCharArray()
        if (chars.isEmpty()) {
            card.error = "Type the password this backup was saved with."
            return
        }
        card.working = true
        card.error = null
        scope.launch {
            val opened = withContext(Dispatchers.IO) {
                try {
                    runCatching { BackupFiles.open(app, card.source, password = chars, tryPhonePassword = false) }
                        .getOrElse { BackupFiles.Opened.Problem("That file couldn't be read.") }
                } finally {
                    chars.fill(' ')
                }
            }
            card.working = false
            if (opened is BackupFiles.Opened.WrongPassword) {
                card.error = "That password didn't open this backup."
            } else {
                card.password = ""
                card.opened = opened
            }
        }
    }

    fun cancelConfirm() {
        if (confirm?.working == true) return
        confirm = null
    }

    private class Prepared(
        val bundle: CompleteProfileVault.AppStateBundle,
        val tombstones: Map<String, Long>,
        val morning: org.json.JSONObject?,
        val supply: org.json.JSONObject?,
        val line: String,
        val letters: String? = null,
        val notes: String? = null
    )

    /** Replace everything ([merge] false) or Merge with this phone's shelf. Never touches this phone's backup settings. */
    fun restore(merge: Boolean) {
        val card = confirm ?: return
        val ready = card.opened as? BackupFiles.Opened.Ready ?: return
        if (card.working) return
        card.working = true
        val now = currentState()
        scope.launch {
            val prepared = withContext(Dispatchers.Default) { runCatching { prepare(ready, now, merge) } }
            val p = prepared.getOrNull()
            if (p == null) {
                card.working = false
                BackupLog.add(app, "restore failed: ${prepared.exceptionOrNull()?.let { BackupLog.describe(it) } ?: "unknown"}")
                card.error = "This backup couldn't be restored. Nothing on this phone was changed."
                return@launch
            }
            // The reader extras are joined on the main thread with the live ones (older backups have none). Both
            // modes keep the bookplates and friends of both sides; Replace takes the backup's reader settings
            // (reminder, lighting…), Merge keeps this phone's.
            val live = currentState().extras ?: ReaderExtras()
            val incomingExtras = p.bundle.extras
            val finalExtras = when {
                incomingExtras == null -> live
                merge -> live.mergedOnto(incomingExtras)
                else -> incomingExtras.mergedOnto(live)
            }
            val finalBundle = p.bundle.copy(extras = finalExtras)
            val applied = runCatching { applyRestored(finalBundle) }
            if (applied.isFailure) {
                card.working = false
                BackupLog.add(app, "restore failed while applying: ${BackupLog.describe(applied.exceptionOrNull() ?: Exception())}")
                card.error = "This backup couldn't be restored."
                return@launch
            }
            withContext(Dispatchers.IO) {
                runCatching {
                    // v2.7: the Morning Edition's place and history (a Merge keeps this phone's own).
                    if (!merge) p.morning?.let { m -> MorningContent.importJson(app, m) }
                    // v2.8.2: books already seen in discovery stay seen (always a union).
                    p.supply?.let { d -> BookSupply.importJson(app, d) }
                    BackupTombstones.replace(app, p.tombstones)
                    CompleteProfileVault.saveToDeviceAsync(app, finalBundle)
                }
                // v3.6.4: Pip's letters and the notes to future you (older backups have neither). Both modes join
                // them with this phone's by id, so a restore never loses one and a let-go note stays gone; Replace
                // prefers the backup's copy of the same letter or note, Merge keeps this phone's.
                runCatching { p.letters?.let { l -> PipLetters.importJson(app, l, preferIncoming = !merge) } }
                runCatching { p.notes?.let { n -> FutureNotes.importJson(app, n, preferIncoming = !merge) } }
            }
            BackupLog.add(
                app,
                "restore ok (${if (merge) "merge" else "replace"}): books=${finalBundle.books.size} " +
                    "rated=${finalBundle.books.count { it.vibe != ShelfVibe.UNRATED }}"
            )
            if (merge) withContext(Dispatchers.IO) { BackupSchedule.afterBigChange(app, "merge") }
            confirm = null
            firstRunOffer = null
            closeScreen()
            status(p.line)
        }
    }

    private fun prepare(
        ready: BackupFiles.Opened.Ready,
        now: CompleteProfileVault.AppStateBundle,
        merge: Boolean
    ): Prepared {
        val text = ready.text
        val restored = CompleteProfileVault.deserializeFromJson(text) ?: error("unreadable backup")
        val theirDeleted = CompleteProfileVault.deletedBooksOf(text)
        val myDeleted = BackupTombstones.all(app)
        val morning = CompleteProfileVault.morningContentOf(text)
        val supply = CompleteProfileVault.discoverySupplyOf(text)
        val letters = CompleteProfileVault.pipLettersOf(text)
        val notes = CompleteProfileVault.futureNotesOf(text)
        if (!merge) {
            val ids = restored.books.map { it.id }.toHashSet()
            val tombs = LinkedHashMap<String, Long>()
            for ((id, at) in myDeleted) if (id !in ids) tombs[id] = at
            for ((id, at) in theirDeleted) if (id !in ids) tombs[id] = maxOf(at, tombs[id] ?: 0L)
            val rated = restored.books.count { it.vibe != ShelfVibe.UNRATED }
            val line = "Restored your backup: ${BackupNaming.count(restored.books.size)} books · ${BackupNaming.count(rated)} rated."
            return Prepared(restored, tombs, morning, supply, line, letters, notes)
        }
        // Ratings in backups older than 3.1 carry no date (they read back as "now"): never newer than this phone's.
        val undated = CompleteProfileVault.undatedRatingIdsOf(text)
        val undatedCopies: MutableSet<BookVolume> = Collections.newSetFromMap(IdentityHashMap<BookVolume, Boolean>())
        restored.books.forEach { if (it.id in undated) undatedCopies.add(it) }
        val outcome = BackupMerge.merge(
            local = now.books,
            incoming = restored.books,
            idOf = { it.id },
            changedAt = { b -> changedAt(b, ignoreRatedAt = b in undatedCopies) },
            localDeleted = myDeleted,
            incomingDeleted = theirDeleted
        )
        val merged = now.copy(
            books = outcome.items,
            tasteOverrides = unionOverrides(now.tasteOverrides, restored.tasteOverrides),
            extras = restored.extras
        )
        val parts = ArrayList<String>(3)
        parts.add("${outcome.added} book${if (outcome.added == 1) "" else "s"} added")
        parts.add("${outcome.updated} updated")
        if (outcome.removed > 0) parts.add("${outcome.removed} kept removed")
        return Prepared(merged, outcome.tombstones, null, supply, "Merged your backup: ${parts.joinToString(" · ")}.", letters, notes)
    }

    /** The latest change a book carries (rating, saving, reading, finishing, a highlight, dismissing). */
    private fun changedAt(b: BookVolume, ignoreRatedAt: Boolean): Long {
        var t = maxOf(b.savedAt, b.finishedAt, b.lastReadAt)
        t = maxOf(t, b.readingStartedAt, b.dismissedAt)
        if (!ignoreRatedAt) {
            t = maxOf(t, b.ratedAt)
        } else if (b.vibe != ShelfVibe.UNRATED) {
            // An undated (pre-3.1) rating still beats an untouched copy, but never a dated change.
            t = maxOf(t, 1L)
        }
        for (h in b.highlights) if (h.createdAt > t) t = h.createdAt
        return t
    }

    private fun unionOverrides(a: TasteOverrides, b: TasteOverrides): TasteOverrides {
        fun join(x: Map<String, Int>, y: Map<String, Int>): Map<String, Int> {
            val out = LinkedHashMap(x)
            y.forEach { (k, v) -> out[k] = maxOf(v, out[k] ?: 0) }
            return out
        }
        return TasteOverrides(
            unmutedGenres = join(a.unmutedGenres, b.unmutedGenres),
            unmutedAuthors = join(a.unmutedAuthors, b.unmutedAuthors),
            unmutedSeries = join(a.unmutedSeries, b.unmutedSeries),
            unmutedThemes = join(a.unmutedThemes, b.unmutedThemes)
        )
    }

    // ---- Import a file, Open with…, Share → Leafwhirl ----

    fun handleIncoming() {
        val uri = BackupIncoming.take() ?: return
        scope.launch {
            val found = withContext(Dispatchers.IO) {
                runCatching { BackupFiles.takeIncoming(app, uri) }
                    .onFailure { t -> BackupLog.add(app, "incoming file couldn't be read: ${BackupLog.describe(t)}") }
                    .getOrNull()
            }
            if (found == null) {
                say("That file couldn't be opened. If it's in your storage, try Backup & restore › Import a file.")
            } else if (!found.good) {
                say("That file can't be restored: ${found.problem}.")
            } else {
                openConfirm(found)
            }
        }
    }

    // ---- First run ----

    private fun runFirstRunCheck() {
        scope.launch {
            try {
                delay(300L)
                val access = withContext(Dispatchers.IO) { runCatching { BackupFiles.hasAccess(app) }.getOrDefault(false) }
                hasAccess = access
                if (access) {
                    val list = withContext(Dispatchers.IO) { runCatching { BackupFiles.listBackups(app) }.getOrDefault(emptyList()) }
                    backups = list
                    listed = true
                    latest?.let { firstRunOffer = FirstRunOffer.RestoreLatest(it) }
                } else {
                    val folder = withContext(Dispatchers.IO) { BackupFiles.folderExists() }
                    val asked = withContext(Dispatchers.IO) { BackupPrefs.accessPromptDone(app) }
                    if (folder && !asked) firstRunOffer = FirstRunOffer.AskAccess
                }
            } finally {
                firstRunPending = false
            }
        }
    }

    fun dismissFirstRun() {
        if (firstRunOffer is FirstRunOffer.AskAccess) notNow()
        firstRunOffer = null
    }

    fun acceptFirstRun() {
        val offer = firstRunOffer as? FirstRunOffer.RestoreLatest ?: return
        firstRunOffer = null
        openConfirm(offer.found)
    }

    // ---- Edits since the last backup ----

    private var shelfPrints: HashMap<String, Int>? = null

    /**
     * Counts shelf edits (a rating, a save, a page, a highlight…); 25 since the last backup ask for an auto backup in
     * about two minutes. Called from a LaunchedEffect keyed on the shelf, so a newer shelf cancels an older count.
     */
    suspend fun noteShelf(books: List<BookVolume>) {
        delay(1500L)
        val prints = withContext(Dispatchers.Default) {
            val m = HashMap<String, Int>(books.size * 2)
            for (b in books) m[b.id] = fingerprint(b)
            m
        }
        val before = shelfPrints
        shelfPrints = prints
        if (before == null) return
        var changed = 0
        for ((id, p) in prints) {
            val old = before[id]
            if (old == null) {
                if (p != UNTOUCHED) changed += 1
            } else if (old != p) {
                changed += 1
            }
        }
        if (changed == 0) return
        withContext(Dispatchers.IO) {
            runCatching {
                if (BackupPrefs.addEdits(app, changed) >= BackupSchedule.BIG_CHANGE_EDITS) {
                    BackupSchedule.afterBigChange(app, "edits")
                }
            }
        }
    }

    /** An import of books (a library file) is a big change: an auto backup follows in about two minutes. */
    fun afterImport() {
        scope.launch { withContext(Dispatchers.IO) { BackupSchedule.afterBigChange(app, "import") } }
    }

    private fun fingerprint(b: BookVolume): Int {
        val untouched = b.vibe == ShelfVibe.UNRATED && !b.isDismissed && b.skipCount == 0 && !b.isPinnedPriority &&
            b.readingStartedAt == 0L && b.currentPage == 0 && b.highlights.isEmpty() && !b.isAllTimeFavourite
        if (untouched) return UNTOUCHED
        var h = b.vibe.ordinal
        h = h * 31 + (b.dnfPercent ?: -1)
        h = h * 31 + (if (b.isPinnedPriority) 1 else 0)
        h = h * 31 + (if (b.isDismissed) 1 else 0)
        h = h * 31 + (if (b.completed) 1 else 0)
        h = h * 31 + (if (b.isAllTimeFavourite) 1 else 0)
        h = h * 31 + b.skipCount
        h = h * 31 + b.currentPage
        h = h * 31 + b.highlights.size
        h = h * 31 + b.savedAt.hashCode()
        h = h * 31 + b.ratedAt.hashCode()
        h = h * 31 + b.finishedAt.hashCode()
        h = h * 31 + b.readingStartedAt.hashCode()
        return if (h == UNTOUCHED) h + 1 else h
    }

    private companion object {
        const val UNTOUCHED = 0
    }
}

/**
 * v3.6.4: the backup centre for the app root. [currentState] and [onRestored] read and set the live shelf (main
 * thread); [onStatus] shows one line in the app's status bar. [firstRun]: nothing of the reader's yet and Pip hasn't
 * asked his welcome question, so a found backup is offered first.
 */
@Composable
fun rememberBackupCenter(
    firstRun: Boolean,
    currentState: () -> CompleteProfileVault.AppStateBundle,
    onRestored: (CompleteProfileVault.AppStateBundle) -> Unit,
    onStatus: (String) -> Unit
): BackupCenter {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val stateRef = rememberUpdatedState(currentState)
    val restoredRef = rememberUpdatedState(onRestored)
    val statusRef = rememberUpdatedState(onStatus)
    return remember {
        BackupCenter(
            context = context,
            scope = scope,
            currentState = { stateRef.value() },
            applyRestored = { b -> restoredRef.value(b) },
            status = { line -> statusRef.value(line) },
            firstRun = firstRun
        )
    }
}
