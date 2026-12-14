package com.pageswipe.app

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.HourglassBottom
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

// ---------------------------------------------------------------------------
// v2.7 Focus Session: a calm full-screen reading timer. Optional Do Not Disturb
// (asked for once), the screen kept on while it runs, and the minutes logged to
// the Reading Desk at the end. Do Not Disturb is always put back as it was.
// ---------------------------------------------------------------------------

object FocusDnd {
    private const val PREFS = "pageswipe_focus"
    private const val KEY_ACTIVE = "dnd_active"
    private const val KEY_PREV = "dnd_prev_filter"

    private fun manager(context: Context): NotificationManager? =
        runCatching { context.getSystemService(NotificationManager::class.java) }.getOrNull()

    fun hasAccess(context: Context): Boolean =
        runCatching { manager(context)?.isNotificationPolicyAccessGranted == true }.getOrDefault(false)

    /** Android's Do Not Disturb access screen, where the reader can allow PageSwipe. */
    fun openAccessSettings(context: Context): Boolean = runCatching {
        val intent = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
        if (context !is android.app.Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    }.getOrDefault(false)

    /**
     * Turns on priority-only Do Not Disturb and remembers the filter it replaced. Leaves things alone when
     * access is missing or the phone is already in a quieter mode. Returns true while PageSwipe holds DND.
     */
    fun begin(context: Context): Boolean = runCatching {
        val nm = manager(context) ?: return@runCatching false
        if (!nm.isNotificationPolicyAccessGranted) return@runCatching false
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_ACTIVE, false)) return@runCatching true
        val previous = nm.currentInterruptionFilter
        if (previous != NotificationManager.INTERRUPTION_FILTER_ALL && previous != NotificationManager.INTERRUPTION_FILTER_UNKNOWN) {
            return@runCatching false
        }
        prefs.edit().putBoolean(KEY_ACTIVE, true).putInt(KEY_PREV, previous).apply()
        nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
        true
    }.getOrDefault(false)

    /** Puts the previous filter back if PageSwipe changed it. Safe to call any number of times. */
    fun end(context: Context) {
        runCatching {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            if (!prefs.getBoolean(KEY_ACTIVE, false)) return@runCatching
            val previous = prefs.getInt(KEY_PREV, NotificationManager.INTERRUPTION_FILTER_ALL)
            val restoreTo = if (previous == NotificationManager.INTERRUPTION_FILTER_UNKNOWN) {
                NotificationManager.INTERRUPTION_FILTER_ALL
            } else {
                previous
            }
            val nm = manager(context)
            try {
                if (nm != null && nm.isNotificationPolicyAccessGranted) nm.setInterruptionFilter(restoreTo)
            } finally {
                prefs.edit().remove(KEY_ACTIVE).remove(KEY_PREV).apply()
            }
        }
    }

    /** Called on a fresh app start: a session cut short by the system must not leave DND on. */
    fun restoreIfLeftOn(context: Context) = end(context)
}

private const val PHASE_SETUP = "setup"
private const val PHASE_RUNNING = "running"
private const val PHASE_DONE = "done"

private fun clockLabel(totalSeconds: Long): String {
    val s = totalSeconds.coerceAtLeast(0L)
    val h = s / 3600L
    val m = (s % 3600L) / 60L
    val sec = s % 60L
    return if (h > 0L) String.format(Locale.US, "%d:%02d:%02d", h, m, sec) else String.format(Locale.US, "%d:%02d", m, sec)
}

/**
 * [onSave] gets the minutes read and the pages the reader noted (0 = none). [onDismiss] closes without logging.
 * [dndAsked]/[onDndAsked]: the one-time Do Not Disturb ask, kept in ReaderExtras.
 */
@Composable
fun FocusSessionDialog(
    palette: ThemePalette,
    calmMotion: Boolean,
    bookTitle: String?,
    dndAsked: Boolean,
    onDndAsked: () -> Unit,
    onSave: (minutes: Int, pages: Int) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    var phase by rememberSaveable { mutableStateOf(PHASE_SETUP) }
    var targetMinutes by rememberSaveable { mutableStateOf(25) }
    var dndGranted by remember { mutableStateOf(FocusDnd.hasAccess(context)) }
    var wantDnd by rememberSaveable { mutableStateOf(FocusDnd.hasAccess(context) || !dndAsked) }
    var showDndAsk by rememberSaveable { mutableStateOf(false) }
    var startedAt by rememberSaveable { mutableStateOf(0L) }
    var sessionMillis by rememberSaveable { mutableStateOf(0L) }
    var pagesText by rememberSaveable { mutableStateOf("") }
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }

    // Re-check Do Not Disturb access whenever the reader comes back from Android's settings.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val granted = FocusDnd.hasAccess(context)
                if (granted && !dndGranted) wantDnd = true
                dndGranted = granted
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val running = phase == PHASE_RUNNING

    fun start() {
        showDndAsk = false
        startedAt = SystemClock.elapsedRealtime()
        now = startedAt
        sessionMillis = 0L
        phase = PHASE_RUNNING
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    fun finish() {
        val elapsed = (SystemClock.elapsedRealtime() - startedAt).coerceAtLeast(0L)
        sessionMillis = if (targetMinutes > 0) elapsed.coerceAtMost(targetMinutes * 60_000L) else elapsed
        phase = PHASE_DONE
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    val minutesRead = ((sessionMillis + 30_000L) / 60_000L).toInt()

    fun saveAndClose() {
        val pages = pagesText.toIntOrNull() ?: 0
        if (minutesRead >= 1 || pages > 0) onSave(minutesRead.coerceAtLeast(0), pages.coerceAtLeast(0)) else onDismiss()
    }

    // The clock: computed from elapsedRealtime, so it stays right in the background and across rotation.
    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        while (true) {
            now = SystemClock.elapsedRealtime()
            if (targetMinutes > 0 && now - startedAt >= targetMinutes * 60_000L) {
                finish()
                break
            }
            delay(if (calmMotion) 1000L else 250L)
        }
    }

    // Do Not Disturb only while the session runs; restored on finish, close, rotation or disposal.
    val holdDnd = running && wantDnd && dndGranted
    DisposableEffect(holdDnd) {
        if (holdDnd) FocusDnd.begin(context)
        onDispose { FocusDnd.end(context) }
    }

    // Keep the screen awake while reading.
    val view = LocalView.current
    DisposableEffect(running) {
        view.keepScreenOn = running
        onDispose { view.keepScreenOn = false }
    }

    // v3.4: a phone held sideways lays each phase out in two columns (clock on the left, words and buttons on the
    // right) so the main button is on screen without scrolling; the clock ring shrinks to the height.
    val screen = LocalScreenShape.current
    val twoCol = screen.isShortLandscape
    val ringSize = if (twoCol) (screen.heightDp - 96f).coerceIn(170f, 270f).dp else 270.dp

    Dialog(
        onDismissRequest = {
            when (phase) {
                PHASE_RUNNING -> finish()
                PHASE_DONE -> saveAndClose()
                else -> onDismiss()
            }
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            lerp(palette.pageSurface, palette.outerBackdrop, 0.25f),
                            palette.pageSurface,
                            lerp(palette.pageSurface, palette.outerBackdrop, 0.55f)
                        )
                    )
                )
                .paperGrain(true, alpha = if (palette.isDarkTheme) 0.16f else 0.26f),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp, vertical = if (twoCol) 8.dp else 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = if (twoCol) 900.dp else 520.dp)
                        .fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(if (twoCol) 10.dp else 16.dp)
                ) {
                    SectionLabel("Focus session", palette)
                    when (phase) {
                        PHASE_RUNNING -> FocusRunning(
                            palette = palette,
                            calmMotion = calmMotion,
                            elapsedMillis = (now - startedAt).coerceAtLeast(0L),
                            targetMinutes = targetMinutes,
                            bookTitle = bookTitle,
                            dndOn = holdDnd,
                            onEnd = { finish() },
                            twoCol = twoCol,
                            ringSize = ringSize
                        )
                        PHASE_DONE -> FocusDone(
                            palette = palette,
                            minutes = minutesRead,
                            bookTitle = bookTitle,
                            pagesText = pagesText,
                            onPagesText = { raw -> pagesText = raw.filter { it.isDigit() }.take(4) },
                            onSave = { saveAndClose() },
                            onDiscard = onDismiss,
                            twoCol = twoCol
                        )
                        else -> FocusSetup(
                            palette = palette,
                            bookTitle = bookTitle,
                            targetMinutes = targetMinutes,
                            onTarget = { targetMinutes = it },
                            wantDnd = wantDnd,
                            dndGranted = dndGranted,
                            dndAsked = dndAsked,
                            onToggleDnd = { on ->
                                if (!on) {
                                    wantDnd = false
                                } else if (dndGranted) {
                                    wantDnd = true
                                } else {
                                    wantDnd = true
                                    if (!dndAsked) onDndAsked()
                                    FocusDnd.openAccessSettings(context)
                                }
                            },
                            showDndAsk = showDndAsk,
                            onAllowDnd = {
                                onDndAsked()
                                showDndAsk = false
                                if (!FocusDnd.openAccessSettings(context)) {
                                    wantDnd = false
                                    start()
                                }
                            },
                            onSkipDnd = {
                                onDndAsked()
                                wantDnd = false
                                start()
                            },
                            onBegin = {
                                if (wantDnd && !dndGranted && !dndAsked) {
                                    showDndAsk = true
                                } else {
                                    start()
                                }
                            },
                            onClose = onDismiss,
                            twoCol = twoCol
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FocusSetup(
    palette: ThemePalette,
    bookTitle: String?,
    targetMinutes: Int,
    onTarget: (Int) -> Unit,
    wantDnd: Boolean,
    dndGranted: Boolean,
    dndAsked: Boolean,
    onToggleDnd: (Boolean) -> Unit,
    showDndAsk: Boolean,
    onAllowDnd: () -> Unit,
    onSkipDnd: () -> Unit,
    onBegin: () -> Unit,
    onClose: () -> Unit,
    twoCol: Boolean = false
) {
    FocusSpread(twoCol, left = {
        SerifHeading("A quiet stretch of reading", palette, fontSize = if (twoCol) 22 else 26, textAlign = TextAlign.Center)
        Text(
            if (!bookTitle.isNullOrBlank()) {
                "With $bookTitle. The minutes go into your Reading Desk log when you finish."
            } else {
                "No book on your desk right now. The minutes still count toward your reading days."
            },
            fontFamily = FontFamily.Serif,
            fontStyle = FontStyle.Italic,
            fontSize = 14.sp,
            lineHeight = 22.sp,
            color = palette.secondaryText,
            textAlign = TextAlign.Center
        )
        WrapRow {
            listOf(15, 25, 45, 0).forEach { m ->
                PillChip(
                    label = if (m > 0) "$m min" else "Open-ended",
                    palette = palette,
                    selected = targetMinutes == m,
                    onClick = { onTarget(m) },
                    fontSize = 13
                )
            }
        }
    }, right = {
        val shape = RoundedCornerShape(16.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(palette.cardSurface)
                .border(1.dp, palette.hairline(0.3f), shape)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Do Not Disturb while I read", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryText)
                Text(
                    when {
                        dndGranted -> "Only priority calls and alarms come through. Your usual setting returns when the session ends."
                        dndAsked -> "Leafwhirl needs Do Not Disturb access for this. Turn it on to open Android's settings, or read without it."
                        else -> "Leafwhirl will ask Android for Do Not Disturb access once."
                    },
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    color = palette.secondaryText
                )
            }
            Spacer(Modifier.width(10.dp))
            Switch(
                checked = wantDnd && (dndGranted || !dndAsked),
                onCheckedChange = onToggleDnd,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = palette.onAccent,
                    checkedTrackColor = palette.accentGold,
                    uncheckedThumbColor = palette.secondaryText,
                    uncheckedTrackColor = palette.cardSurface,
                    uncheckedBorderColor = palette.hairline(0.5f)
                )
            )
        }

        if (showDndAsk) {
            DossierCard(palette = palette, highlighted = true, modifier = Modifier.fillMaxWidth()) {
                Text("Allow Do Not Disturb?", fontFamily = FontFamily.Serif, fontSize = 18.sp, color = palette.primaryText)
                Text(
                    "Android will open its Do Not Disturb access list. Switch Leafwhirl on there, then come back and begin. " +
                        "Leafwhirl only uses it during a focus session and always restores your setting afterwards.",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = palette.secondaryText
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlineButton(text = "Read without it", onClick = onSkipDnd, palette = palette, modifier = Modifier.weight(1f), height = 44.dp, fontSize = 12)
                    GoldButton(text = "Open settings", onClick = onAllowDnd, palette = palette, modifier = Modifier.weight(1f), height = 44.dp, fontSize = 12)
                }
            }
        }

        GoldButton(
            text = if (targetMinutes > 0) "Begin $targetMinutes minutes" else "Begin reading",
            onClick = onBegin,
            palette = palette,
            icon = Icons.Rounded.HourglassBottom,
            modifier = Modifier.fillMaxWidth(),
            height = 52.dp,
            fontSize = 14
        )
        OutlineButton(text = "Not now", onClick = onClose, palette = palette, modifier = Modifier.fillMaxWidth(), height = 48.dp, fontSize = 12)
    })
}

/**
 * v3.4: [left] then [right] stacked in the caller's column, or side by side (two centred columns) on a phone
 * held sideways.
 */
@Composable
private fun FocusSpread(twoCol: Boolean, left: @Composable () -> Unit, right: @Composable () -> Unit) {
    if (twoCol) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(28.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) { left() }
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) { right() }
        }
    } else {
        left()
        right()
    }
}

@Composable
private fun FocusRunning(
    palette: ThemePalette,
    calmMotion: Boolean,
    elapsedMillis: Long,
    targetMinutes: Int,
    bookTitle: String?,
    dndOn: Boolean,
    onEnd: () -> Unit,
    twoCol: Boolean = false,
    ringSize: Dp = 270.dp
) {
    val targetMillis = targetMinutes * 60_000L
    val rawProgress = if (targetMillis > 0L) {
        (elapsedMillis.toFloat() / targetMillis.toFloat()).coerceIn(0f, 1f)
    } else {
        ((elapsedMillis % 3_600_000L).toFloat() / 3_600_000f).coerceIn(0f, 1f)
    }
    val progress by animateFloatAsState(
        targetValue = rawProgress,
        animationSpec = if (calmMotion) tween<Float>(durationMillis = 0) else tween<Float>(durationMillis = 260, easing = LinearEasing),
        label = "focusRing"
    )
    val glow = if (calmMotion) {
        0.5f
    } else {
        val breathing = rememberInfiniteTransition(label = "focusBreath")
        val g by breathing.animateFloat(
            initialValue = 0.35f,
            targetValue = 0.75f,
            animationSpec = infiniteRepeatable(tween(durationMillis = 4000, easing = LinearEasing), RepeatMode.Reverse),
            label = "focusGlow"
        )
        g
    }
    val shownSeconds = if (targetMillis > 0L) (targetMillis - elapsedMillis + 999L) / 1000L else elapsedMillis / 1000L

    FocusSpread(twoCol, left = {
        if (!twoCol) Spacer(Modifier.height(8.dp))
        Box(modifier = Modifier.size(ringSize), contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokeW = 7.dp.toPx()
                val inset = strokeW * 2.2f
                val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
                val topLeft = Offset(inset, inset)
                val r = arcSize.width / 2f
                val c = Offset(size.width / 2f, size.height / 2f)
                // Soft halo, a quiet track and twelve hour-marks like a desk clock.
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(palette.accentGold.copy(alpha = 0.16f * glow), palette.accentGold.copy(alpha = 0f)),
                        center = c,
                        radius = size.width / 2f
                    ),
                    radius = size.width / 2f,
                    center = c
                )
                drawArc(
                    color = palette.hairline(0.28f),
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeW * 0.45f)
                )
                for (i in 0 until 12) {
                    val a = Math.toRadians(i * 30.0 - 90.0)
                    val outer = r - strokeW * 1.4f
                    val inner = outer - (if (i % 3 == 0) 9.dp.toPx() else 5.dp.toPx())
                    drawLine(
                        color = palette.accentGold.copy(alpha = if (i % 3 == 0) 0.55f else 0.3f),
                        start = Offset(c.x + (cos(a) * inner).toFloat(), c.y + (sin(a) * inner).toFloat()),
                        end = Offset(c.x + (cos(a) * outer).toFloat(), c.y + (sin(a) * outer).toFloat()),
                        strokeWidth = 1.5.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }
                if (progress > 0f) {
                    drawArc(
                        brush = Brush.sweepGradient(
                            listOf(palette.goldButtonStart, palette.accentGold, palette.goldButtonEnd, palette.goldButtonStart),
                            center = c
                        ),
                        startAngle = -90f,
                        sweepAngle = 360f * progress,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeW, cap = StrokeCap.Round)
                    )
                    val tipA = Math.toRadians(360.0 * progress - 90.0)
                    val tip = Offset(c.x + (cos(tipA) * r).toFloat(), c.y + (sin(tipA) * r).toFloat())
                    drawCircle(color = palette.accentGold.copy(alpha = 0.25f + 0.35f * glow), radius = strokeW * 1.5f, center = tip)
                    drawCircle(color = palette.accentHighlight, radius = strokeW * 0.45f, center = tip)
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    clockLabel(shownSeconds),
                    fontFamily = FontFamily.Serif,
                    fontSize = 46.sp,
                    color = palette.primaryText
                )
                Text(
                    if (targetMillis > 0L) "OF $targetMinutes MINUTES" else "READING",
                    fontSize = 10.sp,
                    letterSpacing = 2.sp,
                    color = palette.accentGold
                )
            }
        }
    }, right = {
        if (!bookTitle.isNullOrBlank()) {
            Text(
                bookTitle,
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                fontSize = 17.sp,
                lineHeight = 24.sp,
                color = palette.primaryText.copy(alpha = 0.9f),
                textAlign = TextAlign.Center,
                maxLines = 2
            )
        }
        Text(
            if (dndOn) "Do Not Disturb is on. Your usual setting returns when you finish." else "The screen stays awake while you read.",
            fontSize = 11.sp,
            lineHeight = 15.sp,
            color = palette.secondaryText,
            textAlign = TextAlign.Center
        )
        OutlineButton(
            text = if (targetMillis > 0L) "End early" else "Finish",
            onClick = onEnd,
            palette = palette,
            icon = Icons.Rounded.Check,
            modifier = Modifier.widthIn(min = 180.dp),
            height = 48.dp,
            fontSize = 13
        )
    })
}

@Composable
private fun FocusDone(
    palette: ThemePalette,
    minutes: Int,
    bookTitle: String?,
    pagesText: String,
    onPagesText: (String) -> Unit,
    onSave: () -> Unit,
    onDiscard: () -> Unit,
    twoCol: Boolean = false
) {
    SerifHeading("Well read.", palette, fontSize = if (twoCol) 26 else 30, textAlign = TextAlign.Center)
    if (minutes < 1) {
        Text(
            "That was under a minute, so there is nothing to log this time.",
            fontSize = 14.sp,
            lineHeight = 21.sp,
            color = palette.secondaryText,
            textAlign = TextAlign.Center
        )
        GoldButton(text = "Close", onClick = onDiscard, palette = palette, modifier = Modifier.fillMaxWidth(), height = 48.dp)
        return
    }
    Text(
        buildString {
            append("You read for $minutes minute")
            if (minutes != 1) append("s")
            if (!bookTitle.isNullOrBlank()) {
                append(" with ")
                append(bookTitle)
            }
            append(".")
        },
        fontFamily = FontFamily.Serif,
        fontStyle = FontStyle.Italic,
        fontSize = 16.sp,
        lineHeight = 25.sp,
        color = palette.primaryText,
        textAlign = TextAlign.Center
    )
    FocusSpread(twoCol, left = {
        OutlinedTextField(
            value = pagesText,
            onValueChange = onPagesText,
            label = { Text("Pages read (optional)", fontSize = 12.sp) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = palette.primaryText,
                unfocusedTextColor = palette.primaryText,
                focusedContainerColor = palette.cardSurface,
                unfocusedContainerColor = palette.cardSurface,
                cursorColor = palette.accentGold,
                focusedBorderColor = palette.accentGold,
                unfocusedBorderColor = palette.hairline(0.45f),
                focusedLabelColor = palette.accentGold,
                unfocusedLabelColor = palette.secondaryText
            ),
            modifier = Modifier.width(220.dp)
        )
        Text(
            if (!bookTitle.isNullOrBlank()) {
                "Noting pages moves your bookmark and teaches Leafwhirl your reading speed."
            } else {
                "Noting pages teaches Leafwhirl your reading speed."
            },
            fontSize = 11.sp,
            lineHeight = 15.sp,
            color = palette.secondaryText,
            textAlign = TextAlign.Center
        )
    }, right = {
        GoldButton(
            text = if (!bookTitle.isNullOrBlank()) "Save to my Reading Desk" else "Save my reading time",
            onClick = onSave,
            palette = palette,
            icon = Icons.Rounded.Check,
            modifier = Modifier.fillMaxWidth(),
            height = 50.dp,
            fontSize = 14
        )
        OutlineButton(text = "Don't log this one", onClick = onDiscard, palette = palette, modifier = Modifier.fillMaxWidth(), height = 48.dp, fontSize = 12)
    })
}
