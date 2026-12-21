package com.pageswipe.app

import android.app.Activity
import android.content.ClipData
import android.content.ComponentName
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
import java.io.File
import java.util.Collections
import java.util.IdentityHashMap

/**
 * v3.6.4: a file handed to Leafwhirl with Open with… or Share (MainActivity.handleLaunchExtras calls [accept]).
 * The backup screen takes it and shows the one confirm card; a file is never imported silently.
 *
 * v3.6.5: judged by content only, whatever type the sending app gives it (Files apps send .json as
 * application/json, text/plain, application/octet-stream or a wildcard type). The file is read from EXTRA_STREAM,
 * the ClipData or the data uri; a backup shared as text works too. It waits here, outside composition, until the app is on screen and ready (the opening, the
 * first-run check), so it is never dropped, and while its card is up it stays here, so a recreated window shows the
 * card again. A share that lands inside another app's task is first handed to Leafwhirl's own task
 * ([forwardToOwnTask]): one window and one shelf, never a second copy of the app that the restore would miss.
 */
object BackupIncoming {
    /** What was handed in. */
    sealed class Item {
        class Stream(val uri: Uri) : Item()
        class Text(val text: String) : Item()
        /** Already copied into the app's cache (the card was up when the window was recreated). */
        class Copied(val file: File, val shownName: String) : Item()
        /** A share with nothing readable in it. */
        object Empty : Item()
    }

    private const val EXTRA_FORWARDED = "leafwhirl.backup.forwarded"

    /** Waiting to be shown (read by BackupHost; main thread). */
    var pending by mutableStateOf<Item?>(null)
        private set

    /** Taken and on the confirm card; cleared when the card closes. */
    @Volatile
    private var inFlight: Item? = null

    /** The backup hand-off in [intent] (Open with… / Share), or null when the intent is something else. */
    fun itemOf(intent: Intent?): Item? {
        if (intent == null) return null
        val action = intent.action ?: return null
        val send = action == Intent.ACTION_SEND || action == Intent.ACTION_SEND_MULTIPLE
        if (action != Intent.ACTION_VIEW && !send) return null
        // A foreign intent's extras can fail to unpack: that is never worth a crash at launch.
        val uri = runCatching { streamUri(intent, send) }.getOrNull()
        if (uri != null) return Item.Stream(uri)
        if (!send) return null
        val text = runCatching {
            intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
                ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()
        }.getOrNull()
        return if (!text.isNullOrBlank()) Item.Text(text) else Item.Empty
    }

    @Suppress("DEPRECATION")
    private fun streamUri(intent: Intent, send: Boolean): Uri? {
        if (!send) return intent.data ?: clipUri(intent)
        val typed: Uri? = if (intent.action == Intent.ACTION_SEND_MULTIPLE) {
            IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.firstOrNull()
        } else {
            IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
        }
        if (typed != null) return typed
        // Some apps put the stream in as text, or only in the ClipData.
        val raw = runCatching { intent.extras?.get(Intent.EXTRA_STREAM) }.getOrNull()
        val fromText = (raw as? CharSequence)?.toString()?.trim()
            ?.takeIf { it.startsWith("content://") || it.startsWith("file://") }
            ?.let { Uri.parse(it) }
        return fromText ?: clipUri(intent) ?: intent.data
    }

    private fun clipUri(intent: Intent): Uri? {
        val clip = intent.clipData ?: return null
        for (i in 0 until clip.itemCount) {
            val u = clip.getItemAt(i)?.uri
            if (u != null) return u
        }
        return null
    }

    /** Queues the hand-off in [intent]; false when it holds none. Main thread (onCreate / onNewIntent). */
    fun accept(intent: Intent?): Boolean {
        val item = itemOf(intent) ?: return false
        pending = item
        return true
    }

    /** The intent to keep as getIntent() once the hand-off is taken, so it is never handed in twice. */
    fun cleared(intent: Intent): Intent =
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(intent.component)

    /**
     * A share opened inside another app's task (the Files app's): hands it to Leafwhirl's own task, with the read
     * grant passed on, and the caller finishes this copy of the window. False when it isn't a hand-off, was already
     * forwarded once, or couldn't be passed on (then it is handled where it is).
     */
    fun forwardToOwnTask(activity: Activity, intent: Intent?): Boolean {
        if (intent == null || itemOf(intent) == null) return false
        if (runCatching { intent.getBooleanExtra(EXTRA_FORWARDED, false) }.getOrDefault(true)) return false
        val moved = runCatching {
            val uri = (itemOf(intent) as? Item.Stream)?.uri
            val forward = Intent(intent).apply {
                component = ComponentName(activity, activity.javaClass)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_GRANT_READ_URI_PERMISSION
                // The read grant follows the ClipData: it always carries exactly the file that will be read (a
                // sender's ClipData may hold only text, or other files this app can't pass on).
                if (uri != null) clipData = ClipData.newRawUri("", uri)
                putExtra(EXTRA_FORWARDED, true)
            }
            activity.startActivity(forward)
        }.isSuccess
        runCatching {
            BackupLog.add(
                activity,
                if (moved) "incoming hand-off moved to Leafwhirl's own window" else "incoming hand-off handled where it landed"
            )
        }
        return moved
    }

    /** Takes the waiting hand-off (main thread); it stays remembered until [finished]. */
    fun take(): Item? {
        val item = pending ?: return null
        pending = null
        inFlight = item
        return item
    }

    /** The hand-off now lives as a copy in the app's cache. */
    fun noteCopied(item: Item.Copied) {
        inFlight = item
    }

    /** Its card closed (restored, cancelled or a problem shown and closed). */
    fun finished() {
        inFlight = null
    }

    /** A new window (the old one was recreated) shows the card that was up again. */
    fun requeueInFlight() {
        val item = inFlight ?: return
        if (pending == null) pending = item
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
    /** v3.6.5 Import a file › "Show every .json file": lists every .json / .txt file, even when sniffing misses it. */
    var showEveryJson by mutableStateOf(false)
        private set
    /** A file handed in with Open with… / Share is being read (the card follows). */
    private var readingIncoming by mutableStateOf(false)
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
    val holdsPip: Boolean
        get() = firstRunPending || firstRunOffer != null || confirm != null || screenOpen ||
            readingIncoming || BackupIncoming.pending != null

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
        // A card for a shared file that was up when the window was recreated comes back.
        BackupIncoming.requeueInFlight()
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
                runCatching { Pair(BackupFiles.hasAccess(app), BackupFiles.listBackups(app)) }
                    .onFailure { t -> BackupLog.add(app, "backup list failed: ${BackupLog.describe(t)}") }
                    .getOrNull()
            }
            if (found != null) {
                hasAccess = found.first
                backups = found.second
            } else {
                say("Couldn't look through the backup folders just now. Backup diagnostics has the details.")
            }
            listed = true
            scanning = false
        }
    }

    private fun refreshCandidates() {
        val everyJson = showEveryJson
        scope.launch {
            candidatesListed = false
            candidates = withContext(Dispatchers.IO) {
                runCatching { BackupFiles.importCandidates(app, everyJsonFile = everyJson) }
                    .onFailure { t -> BackupLog.add(app, "import list failed: ${BackupLog.describe(t)}") }
                    .getOrDefault(emptyList())
            }
            candidatesListed = true
        }
    }

    /** Import a file › "Show every .json file". */
    fun chooseShowEveryJson(on: Boolean) {
        if (showEveryJson == on) return
        showEveryJson = on
        refreshCandidates()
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

    /**
     * v3.6.5: the lists now also show backups found in Download, Documents and Backups; clean up still works only in
     * the backup folders themselves (Backups/Leafwhirl and the fallback), exactly as before.
     */
    val cleanupList: List<BackupFiles.Found>
        get() = backups.filter { it.place == BackupFiles.Place.FOLDER || it.place == BackupFiles.Place.FALLBACK }

    /** Own-name files that may be ticked (never the newest). */
    fun tickable(f: BackupFiles.Found): Boolean {
        if (!BackupNaming.isOwnName(f.name)) return false
        if (f.place != BackupFiles.Place.FOLDER && f.place != BackupFiles.Place.FALLBACK) return false
        val newest = BackupNaming.newestFirst(cleanupList.map { it.entry() }).firstOrNull()
        return f.key != newest?.key
    }

    fun toggleTick(f: BackupFiles.Found) {
        if (!tickable(f)) return
        cleanupTicked = if (f.key in cleanupTicked) cleanupTicked - f.key else cleanupTicked + f.key
    }

    /** "Keep newest N": ticks every own backup beyond the newest N (nothing is deleted until "Delete ticked"). */
    fun tickBeyond(keep: Int) {
        val plan = BackupNaming.keepNewestPlan(cleanupList.map { it.entry() }, keep)
        cleanupTicked = plan.map { it.key }.toSet()
    }

    fun deleteTicked() {
        if (busy != null) return
        val list = cleanupList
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
            if (again != null) {
                openConfirm(again)
            } else if (!hasAccess) {
                say("Without storage access Leafwhirl only sees the backups it saved itself. Allow access, then try again.")
            } else {
                say("No backups found in Backups, Download or Documents. Import a file › Show every .json file lists every file there.")
            }
        }
    }

    /**
     * The confirm card for [found]. v3.6.5: every file is opened and judged by what it holds, even one the list
     * greyed out, so the card always says exactly why a file can't be restored (never a silent tap).
     */
    fun openConfirm(found: BackupFiles.Found) {
        val card = ConfirmState(found)
        confirm = card
        scope.launch {
            card.opened = withContext(Dispatchers.IO) {
                runCatching { BackupFiles.open(app, found, password = null, tryPhonePassword = true) }
                    .getOrElse { t ->
                        BackupLog.add(app, "open failed: ${BackupLog.describe(t)}")
                        BackupFiles.Opened.Problem("Couldn't read that file: ${BackupFiles.readProblem(t)}.")
                    }
            }
        }
    }

    /** The card with one plain reason (a shared file that couldn't be read at all). */
    private fun showProblem(shownName: String, reason: String) {
        val card = ConfirmState(BackupFiles.incomingPlaceholder(shownName))
        card.opened = BackupFiles.Opened.Problem(reason)
        confirm = card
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
        val card = confirm ?: return
        if (card.working) return
        confirm = null
        if (card.source.place == BackupFiles.Place.INCOMING) BackupIncoming.finished()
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
            if (card.source.place == BackupFiles.Place.INCOMING) BackupIncoming.finished()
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

    /**
     * v3.6.5: shows the card for a file handed in with Open with… / Share. Called by BackupHost once the app is on
     * screen and ready; a hand-off that comes during the opening, Pip's question or the first-run check waits for
     * it. Every outcome is visible: the card with the file's contents, or the card with the reason.
     */
    fun handleIncoming() {
        if (confirm?.working == true || readingIncoming) return
        val item = BackupIncoming.take() ?: return
        firstRunOffer = null
        readingIncoming = true
        scope.launch {
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    when (item) {
                        is BackupIncoming.Item.Stream -> BackupFiles.takeIncoming(app, item.uri)
                        is BackupIncoming.Item.Text -> BackupFiles.takeIncomingText(app, item.text)
                        is BackupIncoming.Item.Copied -> BackupFiles.describeIncoming(item.file, item.shownName)
                        BackupIncoming.Item.Empty -> null
                    }
                }
            }
            readingIncoming = false
            val found = outcome.getOrNull()
            val copy = found?.file
            if (found != null && copy != null && item !is BackupIncoming.Item.Copied) {
                BackupIncoming.noteCopied(BackupIncoming.Item.Copied(copy, found.name))
            }
            val failure = outcome.exceptionOrNull()
            when {
                failure != null -> {
                    BackupLog.add(app, "incoming file couldn't be read: ${BackupLog.describe(failure)}")
                    showProblem("Shared file", "Couldn't read that file: ${BackupFiles.readProblem(failure)}.")
                }
                found == null -> {
                    BackupLog.add(app, "incoming share held no file or text")
                    showProblem(
                        "Shared with Leafwhirl",
                        "Nothing readable came with that share. Share the backup file itself, not a link to it."
                    )
                }
                else -> openConfirm(found)
            }
            // A second file shared while this one was being read: the newest share is shown.
            if (BackupIncoming.pending != null) handleIncoming()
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
                    // A file handed in with Open with… / Share goes first; the offer isn't stacked on its card.
                    val busyWithIncoming = confirm != null || readingIncoming || BackupIncoming.pending != null
                    if (!busyWithIncoming) latest?.let { firstRunOffer = FirstRunOffer.RestoreLatest(it) }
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
