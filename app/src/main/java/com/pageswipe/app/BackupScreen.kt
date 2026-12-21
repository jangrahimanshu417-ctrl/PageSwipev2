package com.pageswipe.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/**
 * v3.6.4 Settings › Backup & restore, the confirm card, "Ask each time", the password dialog and the first-run
 * offer. Placed once at the app root (MainActivity). [ready]: the cold-start opening has gone, so the first-run
 * offer and a file handed in with Open with… / Share can show.
 */
@Composable
fun BackupHost(center: BackupCenter, palette: ThemePalette, ready: Boolean) {
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ -> center.onPermissionResult() }
    val requestAccess: () -> Unit = {
        if (BackupFiles.usesPermissionDialog) {
            if (runCatching { permissionLauncher.launch(BackupFiles.LEGACY_PERMISSIONS) }.isFailure) center.openSystemAccess()
        } else {
            center.openSystemAccess()
        }
    }

    LaunchedEffect(center) { center.start() }
    val lifecycleOwner = LocalLifecycleOwner.current
    // v3.6.5: only a window on screen takes a handed-in file (a stopped copy of the app must never take it unseen).
    var onScreen by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }
    DisposableEffect(lifecycleOwner, center) {
        val observer = LifecycleEventObserver { _, event ->
            onScreen = event.targetState.isAtLeast(Lifecycle.State.STARTED)
            if (event == Lifecycle.Event.ON_RESUME) center.onResume()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    // Open with… / Share: waits (never dropped) until the opening has gone and the window is on screen; a restore
    // in progress finishes first.
    val incoming = BackupIncoming.pending
    val restoring = center.confirm?.working == true
    LaunchedEffect(incoming, ready, onScreen, restoring) {
        if (incoming != null && ready && onScreen && !restoring) center.handleIncoming()
    }

    if (center.screenOpen) {
        BackupScreen(center = center, palette = palette, onRequestAccess = requestAccess)
    }
    if (center.askSaveOpen) {
        BackupAskDialog(center = center, palette = palette)
    }
    if (center.passwordDialogOpen) {
        BackupPasswordDialog(center = center, palette = palette)
    }
    val offer = center.firstRunOffer
    if (ready && offer != null && center.confirm == null) {
        BackupFirstRunCard(center = center, offer = offer, palette = palette, onRequestAccess = requestAccess)
    }
    val card = center.confirm
    if (card != null) {
        BackupConfirmCard(center = center, card = card, palette = palette)
    }
}

// ---------------------------------------------------------------------------------------------------------------
// The screen
// ---------------------------------------------------------------------------------------------------------------

@Composable
private fun BackupScreen(center: BackupCenter, palette: ThemePalette, onRequestAccess: () -> Unit) {
    FoldSafeDialog(
        onDismissRequest = { center.back() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                // Some room palettes' surfaces are translucent: an opaque backdrop under them keeps the screen solid.
                .background(palette.outerBackdrop.copy(alpha = 1f))
                .background(palette.pageSurface)
                .windowInsetsPadding(WindowInsets.safeDrawing),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { center.back() }, modifier = Modifier.size(48.dp)) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = if (center.page == BackupCenter.Page.MAIN) "Close Backup & restore" else "Back",
                            tint = palette.primaryText
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        SectionLabel("Settings", palette)
                        Text(
                            pageTitle(center.page),
                            fontFamily = FontFamily.Serif,
                            fontSize = 22.sp,
                            lineHeight = 27.sp,
                            color = palette.primaryText
                        )
                    }
                }
                center.busy?.let { BackupNote(it, palette) }
                center.message?.let { BackupNote(it, palette) }
                when (center.page) {
                    BackupCenter.Page.MAIN -> BackupMainPage(center, palette, onRequestAccess)
                    BackupCenter.Page.ALL -> BackupListPage(center, palette)
                    BackupCenter.Page.CLEANUP -> BackupCleanupPage(center, palette)
                    BackupCenter.Page.IMPORT -> BackupImportPage(center, palette, onRequestAccess)
                    BackupCenter.Page.DIAGNOSTICS -> BackupDiagnosticsPage(center, palette)
                }
                Spacer(Modifier.size(12.dp))
            }
        }
    }
}

private fun pageTitle(page: BackupCenter.Page): String = when (page) {
    BackupCenter.Page.MAIN -> "Backup & restore"
    BackupCenter.Page.ALL -> "All backups"
    BackupCenter.Page.CLEANUP -> "Clean up old backups"
    BackupCenter.Page.IMPORT -> "Import a file"
    BackupCenter.Page.DIAGNOSTICS -> "Backup diagnostics"
}

@Composable
private fun ColumnScope.BackupMainPage(center: BackupCenter, palette: ThemePalette, onRequestAccess: () -> Unit) {
    // 1. Status line.
    Text(center.statusLine, fontSize = 14.sp, lineHeight = 19.sp, color = palette.primaryText)
    if (center.listed && center.usingFallback) {
        Text(
            if (!BackupFiles.hasFallback) {
                "Leafwhirl needs storage access to save backups on this phone."
            } else {
                "Without access, backups are saved in ${BackupNaming.FALLBACK_PATH} instead."
            },
            fontSize = 12.sp,
            lineHeight = 16.sp,
            color = palette.secondaryText
        )
    }

    // 2. Allow access (one time; gone once granted or after "Not now").
    if (!center.hasAccess && !center.accessPromptDone) {
        BackupAccessCard(palette = palette, onAllow = onRequestAccess, onNotNow = { center.notNow() })
    }

    // 3. Quick save.
    GoldButton(
        text = "Quick save",
        onClick = { center.quickSave() },
        palette = palette,
        icon = Icons.Rounded.SaveAlt,
        modifier = Modifier.fillMaxWidth()
    )

    // 4. Restore latest.
    val latest = center.latest
    OutlineButton(
        text = "Restore latest",
        onClick = { center.restoreLatest() },
        palette = palette,
        icon = Icons.Rounded.Restore,
        modifier = Modifier.fillMaxWidth()
    )
    if (latest != null) {
        BackupHint(
            "Latest: ${center.words(latest.savedAt)} · " +
                (if (latest.encrypted) "protected" else countLine(latest)) + " · ${latest.folderLabel}",
            palette
        )
    }

    // 5. All backups.
    OutlineButton(
        text = if (center.listed) "All backups (${center.backups.size})" else "All backups",
        onClick = { center.showPage(BackupCenter.Page.ALL) },
        palette = palette,
        icon = Icons.Rounded.FolderOpen,
        modifier = Modifier.fillMaxWidth()
    )

    BackupDivider(palette)

    // 6. When I save.
    BackupSectionTitle("When I save", palette)
    BackupSaveMode.entries.forEach { mode ->
        BackupRadioRow(
            label = mode.label,
            selected = center.saveMode == mode,
            palette = palette,
            onClick = { center.setMode(mode) }
        )
    }

    BackupDivider(palette)

    // 7. Auto backup on/off (+ keep N).
    BackupToggleRow(
        title = "Auto backup",
        subtitle = "Every day, and soon after big changes. Silent unless it fails.",
        on = center.autoOn,
        palette = palette,
        onToggle = { on -> center.setAuto(on) }
    )
    if (center.autoOn) {
        Text("Keep the newest", fontSize = 12.sp, color = palette.secondaryText)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BackupPrefs.KEEP_CHOICES.forEach { n ->
                BackupChip(
                    text = "$n",
                    selected = center.autoKeep == n,
                    palette = palette,
                    onClick = { center.setKeep(n) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    // 8. Protect with a password.
    BackupToggleRow(
        title = "Protect backups with a password",
        subtitle = if (center.protectOn) {
            "New backups need your password to open. Without it they can't be restored."
        } else {
            "Off: backups are plain files anyone with the file can open."
        },
        on = center.protectOn,
        palette = palette,
        onToggle = { on -> if (on) center.passwordDialogOpen = true else center.turnProtectionOff() }
    )

    BackupDivider(palette)

    // 9. Clean up, 10. Share a copy, 11. Import a file.
    OutlineButton(
        text = "Clean up old backups",
        onClick = { center.showPage(BackupCenter.Page.CLEANUP) },
        palette = palette,
        icon = Icons.Rounded.DeleteOutline,
        modifier = Modifier.fillMaxWidth()
    )
    OutlineButton(
        text = "Share a copy",
        onClick = { center.shareCopy() },
        palette = palette,
        icon = Icons.Rounded.Share,
        modifier = Modifier.fillMaxWidth()
    )
    OutlineButton(
        text = "Import a file",
        onClick = { center.showPage(BackupCenter.Page.IMPORT) },
        palette = palette,
        icon = Icons.Rounded.UploadFile,
        modifier = Modifier.fillMaxWidth()
    )

    // After "Not now", access is only asked for from here.
    if (!center.hasAccess && center.accessPromptDone) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Storage access is off.",
                fontSize = 12.sp,
                color = palette.secondaryText,
                modifier = Modifier.weight(1f)
            )
            OutlineButton(text = "Allow access", onClick = onRequestAccess, palette = palette, fontSize = 12)
        }
    }

    Text(
        "Backups are files named Leafwhirl-backup-date-time.lwb in ${BackupNaming.INTERNAL_STORAGE}/" +
            "${BackupNaming.FOLDER_PATH}. Replace and Auto backup only ever remove these .lwb files; older backups " +
            "(.leafwhirl.json and others) are always kept. These settings belong to this phone and are never " +
            "changed by a restore.",
        fontSize = 11.sp,
        lineHeight = 15.sp,
        color = palette.secondaryText
    )
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button) { center.showPage(BackupCenter.Page.DIAGNOSTICS) },
        contentAlignment = Alignment.CenterStart
    ) {
        Text(
            "Backup diagnostics",
            fontSize = 12.sp,
            color = palette.accentGold,
            textDecoration = TextDecoration.Underline
        )
    }
}

private fun countLine(f: BackupFiles.Found): String {
    val books = f.books ?: return "contents unknown"
    return "${BackupNaming.count(books)} book${if (books == 1) "" else "s"} · ${BackupNaming.count(f.rated ?: 0)} rated"
}

@Composable
private fun BackupAccessCard(palette: ThemePalette, onAllow: () -> Unit, onNotNow: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.cardSurface)
            .border(1.dp, palette.hairline(0.55f), shape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            "Allow access",
            fontFamily = FontFamily.Serif,
            fontSize = 17.sp,
            color = palette.primaryText
        )
        Text(
            "Leafwhirl keeps its backups in ${BackupNaming.INTERNAL_STORAGE}/${BackupNaming.FOLDER_PATH}, where they " +
                "stay even if the app is removed. Android asks you once to allow this.",
            fontSize = 12.sp,
            lineHeight = 17.sp,
            color = palette.secondaryText
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlineButton(text = "Not now", onClick = onNotNow, palette = palette, modifier = Modifier.weight(1f))
            GoldButton(text = "Allow access", onClick = onAllow, palette = palette, modifier = Modifier.weight(1f))
        }
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Sub-pages
// ---------------------------------------------------------------------------------------------------------------

@Composable
private fun ColumnScope.BackupListPage(center: BackupCenter, palette: ThemePalette) {
    Text(center.statusLine, fontSize = 13.sp, color = palette.secondaryText)
    val list = center.backups
    if (center.scanning && !center.listed) {
        BackupHint("Looking for backups…", palette)
        return
    }
    if (list.isEmpty()) {
        BackupHint("No backups yet. Quick save makes your first one.", palette)
        return
    }
    val latestKey = center.latest?.key
    list.forEach { f ->
        BackupFileRow(
            f = f,
            isLatest = f.key == latestKey,
            center = center,
            palette = palette,
            onClick = { center.openConfirm(f) }
        )
    }
}

@Composable
private fun ColumnScope.BackupCleanupPage(center: BackupCenter, palette: ThemePalette) {
    var confirmDelete by remember { mutableStateOf(false) }
    val list = center.cleanupList
    BackupHint(
        "Tick the backups to delete. The newest backup, the only good one and files with other names are always kept. " +
            "Older-format backups (.leafwhirl.json) are only deleted if you tick them here.",
        palette
    )
    Text("Keep newest", fontSize = 12.sp, color = palette.secondaryText)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(1, 3, 7, 14).forEach { n ->
            BackupChip(
                text = "$n",
                selected = false,
                palette = palette,
                onClick = {
                    confirmDelete = false
                    center.tickBeyond(n)
                },
                modifier = Modifier.weight(1f)
            )
        }
    }
    if (list.isEmpty()) {
        BackupHint(if (center.listed) "No backups yet." else "Looking for backups…", palette)
        return
    }
    val latestKey = center.latest?.key
    list.forEach { f ->
        val canTick = center.tickable(f)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .then(
                    if (canTick) {
                        Modifier.toggleable(
                            value = f.key in center.cleanupTicked,
                            role = Role.Checkbox,
                            onValueChange = {
                                confirmDelete = false
                                center.toggleTick(f)
                            }
                        )
                    } else {
                        Modifier
                    }
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = f.key in center.cleanupTicked,
                onCheckedChange = null,
                enabled = canTick,
                colors = CheckboxDefaults.colors(
                    checkedColor = palette.accentGold,
                    uncheckedColor = palette.hairline(0.7f),
                    checkmarkColor = palette.onAccent,
                    disabledUncheckedColor = palette.hairline(0.25f),
                    disabledCheckedColor = palette.hairline(0.25f)
                )
            )
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    f.name,
                    fontSize = 13.sp,
                    color = if (canTick) palette.primaryText else palette.secondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val why = when {
                    f.key == latestKey -> "Latest · always kept"
                    !BackupNaming.isOwnName(f.name) -> "Other name · not removed here"
                    !canTick -> "Newest · always kept"
                    !BackupNaming.isAutoRemovableName(f.name) -> "Older format · deleted only if you tick it"
                    else -> null
                }
                Text(
                    listOfNotNull(center.words(f.savedAt), BackupNaming.sizeLabel(f.size), why, f.folderLabel)
                        .joinToString(" · "),
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    color = palette.secondaryText
                )
            }
        }
    }
    val ticked = center.cleanupTicked.size
    if (!confirmDelete) {
        GoldButton(
            text = if (ticked == 0) "Delete ticked" else "Delete ticked ($ticked)",
            onClick = { if (ticked > 0) confirmDelete = true },
            palette = palette,
            icon = Icons.Rounded.DeleteOutline,
            modifier = Modifier.fillMaxWidth()
        )
    } else {
        Text(
            "Delete $ticked backup${if (ticked == 1) "" else "s"}? This can't be undone.",
            fontSize = 13.sp,
            color = palette.primaryText
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlineButton(text = "Cancel", onClick = { confirmDelete = false }, palette = palette, modifier = Modifier.weight(1f))
            GoldButton(
                text = "Delete",
                onClick = {
                    confirmDelete = false
                    center.deleteTicked()
                },
                palette = palette,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun ColumnScope.BackupImportPage(center: BackupCenter, palette: ThemePalette, onRequestAccess: () -> Unit) {
    BackupHint(
        "Backups found in Backups, Download and Documents (and one folder down), whatever they are called: " +
            "Leafwhirl looks inside each .json, .txt and .lwb file. Tap one to see what's inside first.",
        palette
    )
    if (!center.hasAccess) {
        BackupHint("Allow access so Leafwhirl can look in Download and Documents.", palette)
        GoldButton(text = "Allow access", onClick = onRequestAccess, palette = palette, modifier = Modifier.fillMaxWidth())
        return
    }
    BackupToggleRow(
        title = "Show every .json file",
        subtitle = "Also lists .json and .txt files that don't look like a backup, so you can pick yours by name.",
        on = center.showEveryJson,
        palette = palette,
        onToggle = { on -> center.chooseShowEveryJson(on) }
    )
    if (!center.candidatesListed) {
        BackupHint("Looking…", palette)
        return
    }
    if (center.candidates.isEmpty()) {
        BackupHint(
            if (center.showEveryJson) {
                "No .json, .txt or .lwb files found in Backups, Download or Documents."
            } else {
                "No backup files found in Backups, Download or Documents. Turn on Show every .json file to see them all."
            },
            palette
        )
        return
    }
    center.candidates.forEach { f ->
        BackupFileRow(f = f, isLatest = false, center = center, palette = palette, onClick = { center.openConfirm(f) })
    }
}

@Composable
private fun ColumnScope.BackupDiagnosticsPage(center: BackupCenter, palette: ThemePalette) {
    BackupHint("The last 50 backup events on this phone. No book titles, file names or passwords are kept.", palette)
    val shape = RoundedCornerShape(12.dp)
    Text(
        center.diagnostics.ifBlank { "Nothing logged yet." },
        fontFamily = FontFamily.Monospace,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        color = palette.primaryText,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.cardSurface)
            .border(1.dp, palette.hairline(0.35f), shape)
            .padding(12.dp)
    )
}

@Composable
private fun BackupFileRow(
    f: BackupFiles.Found,
    isLatest: Boolean,
    center: BackupCenter,
    palette: ThemePalette,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(14.dp)
    val faded = !f.good
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(shape)
            .background(palette.cardSurface.copy(alpha = if (faded) 0.45f else 1f))
            .border(1.dp, palette.hairline(if (isLatest) 0.8f else 0.3f), shape)
            // v3.6.5: a greyed-out file can still be tapped: its card says exactly why it can't be restored.
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                center.words(f.savedAt),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (faded) palette.secondaryText else palette.primaryText,
                modifier = Modifier.weight(1f)
            )
            if (isLatest) {
                Text(
                    "Latest",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.onAccent,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.accentGold)
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }
        val detail = when {
            f.problem != null -> "Can't be restored: ${f.problem}"
            f.encrypted -> "Locked · enter password to see"
            else -> countLine(f)
        }
        Text(
            "$detail · ${BackupNaming.sizeLabel(f.size)}",
            fontSize = 12.sp,
            lineHeight = 16.sp,
            color = if (faded) palette.secondaryText.copy(alpha = 0.8f) else palette.secondaryText
        )
        Text(
            "${f.name} · ${f.folderLabel}",
            fontSize = 10.sp,
            lineHeight = 14.sp,
            color = palette.secondaryText.copy(alpha = 0.85f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

// ---------------------------------------------------------------------------------------------------------------
// The one confirm card
// ---------------------------------------------------------------------------------------------------------------

@Composable
private fun BackupConfirmCard(center: BackupCenter, card: BackupCenter.ConfirmState, palette: ThemePalette) {
    BackupCardDialog(palette = palette, onDismiss = { center.cancelConfirm() }) {
        SectionLabel("Restore", palette)
        Text(
            "Restore this backup?",
            fontFamily = FontFamily.Serif,
            fontSize = 21.sp,
            lineHeight = 26.sp,
            color = palette.primaryText
        )
        Text(
            "${card.source.name} · ${card.source.folderLabel}",
            fontSize = 11.sp,
            lineHeight = 15.sp,
            color = palette.secondaryText,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        when (val opened = card.opened) {
            null -> BackupHint("Reading the file…", palette)
            is BackupFiles.Opened.Ready -> {
                Text(
                    BackupNaming.contentsLine(opened.books, opened.rated, center.words(opened.savedAt)),
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.primaryText
                )
                if (opened.usedPhonePassword) BackupHint("Opened with this phone's backup password.", palette)
                card.error?.let { BackupHint(it, palette, color = palette.negativeCrimson) }
                if (card.working) {
                    BackupHint("Restoring…", palette)
                } else {
                    GoldButton(
                        text = "Replace everything",
                        onClick = { center.restore(merge = false) },
                        palette = palette,
                        icon = Icons.Rounded.Restore,
                        modifier = Modifier.fillMaxWidth()
                    )
                    BackupHint("This phone's shelf becomes exactly what's in the backup.", palette)
                    OutlineButton(
                        text = "Merge",
                        onClick = { center.restore(merge = true) },
                        palette = palette,
                        modifier = Modifier.fillMaxWidth()
                    )
                    BackupHint("Keeps both: the newest version of each book wins, and removed books stay removed.", palette)
                    OutlineButton(text = "Cancel", onClick = { center.cancelConfirm() }, palette = palette, modifier = Modifier.fillMaxWidth())
                }
            }
            is BackupFiles.Opened.NeedsPassword, is BackupFiles.Opened.WrongPassword -> {
                Text(
                    "Locked · this backup is protected with a password.",
                    fontSize = 14.sp,
                    lineHeight = 19.sp,
                    color = palette.primaryText
                )
                BackupPasswordField(
                    value = card.password,
                    onValueChange = { v ->
                        card.password = v
                        card.error = null
                    },
                    label = "Backup password",
                    palette = palette,
                    onDone = { center.unlock() }
                )
                val err = card.error ?: if (opened is BackupFiles.Opened.WrongPassword) "That password didn't open this backup." else null
                err?.let { BackupHint(it, palette, color = palette.negativeCrimson) }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlineButton(text = "Cancel", onClick = { center.cancelConfirm() }, palette = palette, modifier = Modifier.weight(1f))
                    GoldButton(
                        text = if (card.working) "Opening…" else "Unlock",
                        onClick = { center.unlock() },
                        palette = palette,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            is BackupFiles.Opened.Problem -> {
                BackupHint(opened.reason, palette, color = palette.negativeCrimson)
                BackupHint("Nothing on this phone was changed.", palette)
                OutlineButton(text = "Close", onClick = { center.cancelConfirm() }, palette = palette, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Small dialogs
// ---------------------------------------------------------------------------------------------------------------

@Composable
private fun BackupAskDialog(center: BackupCenter, palette: ThemePalette) {
    BackupCardDialog(palette = palette, onDismiss = { center.askSaveOpen = false }) {
        Text("Save a backup", fontFamily = FontFamily.Serif, fontSize = 20.sp, color = palette.primaryText)
        BackupHint(
            "Replace your previous .lwb backups with this one, or keep a new copy? Older-format backups are always kept.",
            palette
        )
        GoldButton(text = "Replace", onClick = { center.save(replace = true) }, palette = palette, modifier = Modifier.fillMaxWidth())
        OutlineButton(text = "Keep a new copy", onClick = { center.save(replace = false) }, palette = palette, modifier = Modifier.fillMaxWidth())
        OutlineButton(text = "Cancel", onClick = { center.askSaveOpen = false }, palette = palette, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun BackupPasswordDialog(center: BackupCenter, palette: ThemePalette) {
    var first by remember { mutableStateOf("") }
    var second by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<String?>(null) }
    val submit: () -> Unit = {
        problem = when {
            first.length < 6 -> "Use at least 6 characters."
            first != second -> "The two passwords don't match."
            else -> null
        }
        if (problem == null) {
            center.turnProtectionOn(first)
            first = ""
            second = ""
        }
    }
    BackupCardDialog(palette = palette, onDismiss = { center.passwordDialogOpen = false }) {
        Text("Protect with a password", fontFamily = FontFamily.Serif, fontSize = 20.sp, color = palette.primaryText)
        BackupHint(
            "New backups (and auto backups) will need this password to open. Leafwhirl keeps it locked in this phone's " +
                "secure storage, never as text. If you forget it, protected backups can't be opened.",
            palette
        )
        BackupPasswordField(
            value = first,
            onValueChange = {
                first = it
                problem = null
            },
            label = "Password",
            palette = palette,
            onDone = {}
        )
        BackupPasswordField(
            value = second,
            onValueChange = {
                second = it
                problem = null
            },
            label = "Type it again",
            palette = palette,
            onDone = submit
        )
        problem?.let { BackupHint(it, palette, color = palette.negativeCrimson) }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlineButton(
                text = "Cancel",
                onClick = { center.passwordDialogOpen = false },
                palette = palette,
                modifier = Modifier.weight(1f)
            )
            GoldButton(text = "Protect", onClick = submit, palette = palette, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun BackupFirstRunCard(
    center: BackupCenter,
    offer: BackupCenter.FirstRunOffer,
    palette: ThemePalette,
    onRequestAccess: () -> Unit
) {
    BackupCardDialog(palette = palette, onDismiss = { center.dismissFirstRun() }) {
        SectionLabel("Welcome back", palette)
        when (offer) {
            is BackupCenter.FirstRunOffer.RestoreLatest -> {
                Text(
                    "Restore your latest backup?",
                    fontFamily = FontFamily.Serif,
                    fontSize = 21.sp,
                    lineHeight = 26.sp,
                    color = palette.primaryText
                )
                val f = offer.found
                BackupHint(
                    "Leafwhirl found a backup from ${center.words(f.savedAt)} in ${f.folderLabel}" +
                        (if (f.encrypted) " (protected with a password)." else " (${countLine(f)})."),
                    palette
                )
                GoldButton(
                    text = "Restore…",
                    onClick = { center.acceptFirstRun() },
                    palette = palette,
                    icon = Icons.Rounded.Restore,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlineButton(text = "Not now", onClick = { center.dismissFirstRun() }, palette = palette, modifier = Modifier.fillMaxWidth())
            }
            is BackupCenter.FirstRunOffer.AskAccess -> {
                Text(
                    "Restore your latest backup?",
                    fontFamily = FontFamily.Serif,
                    fontSize = 21.sp,
                    lineHeight = 26.sp,
                    color = palette.primaryText
                )
                BackupHint(
                    "There's a ${BackupNaming.FOLDER_PATH} folder on this phone. Allow access so Leafwhirl can look " +
                        "inside and offer your latest backup.",
                    palette
                )
                GoldButton(text = "Allow access", onClick = onRequestAccess, palette = palette, modifier = Modifier.fillMaxWidth())
                OutlineButton(text = "Not now", onClick = { center.dismissFirstRun() }, palette = palette, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

/** A centred card over a dimmed window, the app's own style (as the Verdict and the old Backups dialog). */
@Composable
private fun BackupCardDialog(palette: ThemePalette, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    FoldSafeDialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = if (palette.isDarkTheme) 0.55f else 0.38f))
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                ),
            contentAlignment = Alignment.Center
        ) {
            val shape = RoundedCornerShape(24.dp)
            Column(
                modifier = Modifier
                    .padding(14.dp)
                    .widthIn(max = 480.dp)
                    .fillMaxWidth()
                    .clip(shape)
                    .background(palette.outerBackdrop.copy(alpha = 1f))
                    .background(palette.elevatedSurface)
                    .border(1.dp, palette.hairline(0.55f), shape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                content = content
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Building blocks
// ---------------------------------------------------------------------------------------------------------------

@Composable
private fun BackupNote(text: String, palette: ThemePalette) {
    val shape = RoundedCornerShape(12.dp)
    Text(
        text,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        color = palette.primaryText,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.cardSurface)
            .border(1.dp, palette.hairline(0.45f), shape)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    )
}

@Composable
private fun BackupHint(text: String, palette: ThemePalette, color: Color = palette.secondaryText) {
    Text(text, fontSize = 12.sp, lineHeight = 17.sp, color = color)
}

@Composable
private fun BackupSectionTitle(text: String, palette: ThemePalette) {
    Text(text, fontFamily = FontFamily.Serif, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = palette.primaryText)
}

@Composable
private fun BackupDivider(palette: ThemePalette) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .heightIn(min = 1.dp, max = 1.dp)
            .background(palette.hairline(0.3f))
    )
}

@Composable
private fun BackupRadioRow(label: String, selected: Boolean, palette: ThemePalette, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            colors = RadioButtonDefaults.colors(selectedColor = palette.accentGold, unselectedColor = palette.hairline(0.7f))
        )
        Spacer(Modifier.width(10.dp))
        Text(label, fontSize = 14.sp, color = palette.primaryText)
    }
}

@Composable
private fun BackupToggleRow(
    title: String,
    subtitle: String,
    on: Boolean,
    palette: ThemePalette,
    onToggle: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(value = on, role = Role.Switch, onValueChange = onToggle),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                fontFamily = FontFamily.Serif,
                fontSize = 16.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Medium,
                color = palette.primaryText
            )
            Text(subtitle, fontSize = 11.sp, lineHeight = 15.sp, color = palette.secondaryText)
        }
        Spacer(Modifier.width(10.dp))
        Switch(
            checked = on,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = palette.onAccent,
                checkedTrackColor = palette.accentGold,
                uncheckedThumbColor = palette.secondaryText,
                uncheckedTrackColor = palette.cardSurface,
                uncheckedBorderColor = palette.hairline(0.5f)
            )
        )
    }
}

@Composable
private fun BackupChip(
    text: String,
    selected: Boolean,
    palette: ThemePalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(if (selected) palette.accentGold else palette.cardSurface)
            .border(1.dp, palette.hairline(if (selected) 0.9f else 0.4f), shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) palette.onAccent else palette.primaryText
        )
    }
}

@Composable
private fun BackupPasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    palette: ThemePalette,
    onDone: () -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = palette.primaryText,
            unfocusedTextColor = palette.primaryText,
            focusedContainerColor = palette.cardSurface,
            unfocusedContainerColor = palette.cardSurface,
            cursorColor = palette.accentGold,
            focusedBorderColor = palette.accentGold,
            unfocusedBorderColor = palette.hairline(0.4f),
            focusedLabelColor = palette.accentGold,
            unfocusedLabelColor = palette.secondaryText
        ),
        modifier = Modifier.fillMaxWidth()
    )
}
