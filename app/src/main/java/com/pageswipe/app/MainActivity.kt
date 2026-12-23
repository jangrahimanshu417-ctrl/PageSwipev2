package com.pageswipe.app

import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.HourglassBottom
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.LocalCafe
import androidx.compose.material.icons.rounded.LocalLibrary
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import kotlin.math.roundToInt
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Callable
import java.util.concurrent.Future
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

class MainActivity : ComponentActivity() {
    companion object {
        /** v2.7 Scroll Swap: the Quick Settings tile opens a three-minute passage. */
        const val EXTRA_QUICK_READ = "pageswipe.quickread"
        /** v2.7: the daily reminder opens the Morning Edition. */
        const val EXTRA_OPEN_MORNING = "pageswipe.morning"
        /** v3.1: the "Today's dose" widget opens the Pharmacy tab. */
        const val EXTRA_OPEN_PHARMACY = "pageswipe.pharmacy"
    }

    // Bumped by launches that carry an extra (onCreate and onNewIntent); the UI opens the matching screen.
    private val quickReadSignal = mutableIntStateOf(0)
    private val morningSignal = mutableIntStateOf(0)
    private val pharmacySignal = mutableIntStateOf(0)

    private fun handleLaunchExtras(launch: Intent?) {
        if (launch == null) return
        if ((launch.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return
        // v3.6.5: any app can now Share to Leafwhirl; extras that fail to unpack are never worth a crash at launch.
        runCatching {
            if (launch.getBooleanExtra(EXTRA_QUICK_READ, false)) quickReadSignal.intValue += 1
            if (launch.getBooleanExtra(EXTRA_OPEN_MORNING, false)) morningSignal.intValue += 1
            if (launch.getBooleanExtra(EXTRA_OPEN_PHARMACY, false)) pharmacySignal.intValue += 1
            Unit
        }
        // v3.6.4: a backup file opened with Leafwhirl (Open with… / Share) goes to the backup confirm card.
        // v3.6.5: it waits outside composition until the app is ready; getIntent() then stops carrying it.
        if (BackupIncoming.accept(launch)) this.setIntent(BackupIncoming.cleared(launch))
    }

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // v3.6.5: a backup shared or opened from another app starts a copy of this window inside that app's task.
        // It is handed on to Leafwhirl's own window (one shelf; the restore lands where the reader looks).
        if (savedInstanceState == null && !isTaskRoot && BackupIncoming.forwardToOwnTask(this, intent)) {
            finish()
            return
        }
        // v3.5.2: the saved shelf (one large JSON) is read and parsed off the main thread while the window is
        // set up; the first composition takes the result (or reads it itself if that thread failed).
        val vaultPreload = FutureTask(Callable { CompleteProfileVault.loadFromDevice(applicationContext) })
        Thread(vaultPreload, "leafwhirl-vault-load").start()
        applyOrientationPolicy(resources.configuration, isInMultiWindowMode)
        // Leaving split screen can report the new window before the multi-window flag changes: re-check here.
        this.addOnMultiWindowModeChangedListener { info ->
            val newConfig = runCatching { info.newConfig }.getOrNull() ?: resources.configuration
            applyOrientationPolicy(newConfig, info.isInMultiWindowMode)
        }
        enableEdgeToEdge()
        ReadingReminder.ensureChannel(this)
        val freshOpen = savedInstanceState == null
        if (freshOpen) {
            // A focus session cut short by the system must never leave Do Not Disturb on.
            FocusDnd.restoreIfLeftOn(this)
            handleLaunchExtras(intent)
        }
        // Quote of the Open advances once per real app open; rotation / fold / restore keep the same quote.
        // v2.7: if Lock Screen Line's overnight alarm already chose today's quote, the first open shows that one.
        val quoteOfTheOpen: BookQuote? = if (!freshOpen) {
            QuoteOfTheOpen.current(this)
        } else if (LockScreenLine.takeAlarmQuoteForOpen(this)) {
            QuoteOfTheOpen.current(this) ?: QuoteOfTheOpen.advance(this)
        } else {
            QuoteOfTheOpen.advance(this)
        }
        // v2.7 Morning Edition: the first real open of each local day (a tile tap goes straight to its passage).
        val firstOpenToday = freshOpen && quickReadSignal.intValue == 0 && MorningEditionDay.consumeFirstOpenToday(this)
        // v3.1/v3.2: the Leafwhirl opening plays on a cold start only (not on rotation, restore or a warm return);
        // the "3 min read" tile goes straight to its passage.
        val showOpening = freshOpen && quickReadSignal.intValue == 0 && LeafwhirlOpening.claimColdStart()
        // v3.4: light bar icons over the dark opening from the very first frame (no dark-icon flash before Android 12).
        lastNightMode = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        applySystemBarIcons()
        // v3.1: a new day's "Today's dose" for any home-screen widget (background thread, only when stale).
        TodaysDoseWidget.refreshIfStale(applicationContext)
        setContent {
            val windowSizeClass = calculateWindowSizeClass(this)
            val config = LocalConfiguration.current
            // v3.5: one flow for the whole session (a new flow per recomposition restarted the collection).
            val layoutFlow = remember { WindowInfoTracker.getOrCreate(this).windowLayoutInfo(this) }
            val layoutInfo by layoutFlow.collectAsState(initial = null)
            val foldingFeature = layoutInfo?.displayFeatures
                ?.filterIsInstance<FoldingFeature>()
                ?.firstOrNull()

            val isUnfolded = windowSizeClass.widthSizeClass != WindowWidthSizeClass.Compact ||
                config.screenWidthDp >= 600 ||
                foldingFeature?.isSeparating == true

            // v3.4: one shared description of the window (AdaptiveLayout.kt); rotation and folding re-lay out in place.
            val screenShape = rememberScreenShape()
            CompositionLocalProvider(LocalScreenShape provides screenShape) {
                PageSwipeV14App(
                    isUnfolded = isUnfolded,
                    initialState = vaultPreload,
                    quoteOfTheOpen = quoteOfTheOpen,
                    firstOpenToday = firstOpenToday,
                    morningSignal = morningSignal.intValue,
                    quickReadSignal = quickReadSignal.intValue,
                    pharmacySignal = pharmacySignal.intValue,
                    showOpening = showOpening
                )
            }
        }
    }

    // v3.4: rotation, folding and dark-mode changes no longer recreate the activity (manifest configChanges).
    // The system-bar icon colour followed the system's dark mode through recreation; keep it in step here.
    private var lastNightMode = 0

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // v3.5: a fold / unfold can move between a phone-sized and a tablet-sized screen.
        applyOrientationPolicy(newConfig, isInMultiWindowMode)
        val night = newConfig.uiMode and Configuration.UI_MODE_NIGHT_MASK
        if (night != lastNightMode) {
            lastNightMode = night
            enableEdgeToEdge()
            applySystemBarIcons()
        }
    }

    /**
     * v3.5: bar phones, and a foldable's cover screen (smallest width under 600 dp), stay upright: Leafwhirl reads
     * best that way. Tablets and unfolded foldables (600 dp and wider) turn freely, as does any split-screen window.
     * Checked at start and after every configuration change (fold, unfold); only set when it differs, so it never
     * loops. Not in the manifest: a fixed lock there would hold the inner screen too.
     */
    private fun applyOrientationPolicy(config: Configuration, multiWindow: Boolean) {
        val sw = config.smallestScreenWidthDp
        if (sw == Configuration.SMALLEST_SCREEN_WIDTH_DP_UNDEFINED) return
        val want = if (sw < 600 && !multiWindow) {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        } else {
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        if (requestedOrientation != want) requestedOrientation = want
    }

    /**
     * Remembers the resting bar-icon colours and, while the opening plays, shows light icons over it.
     * v3.5.2: PageSwipeV14App then sets the resting colours of the chosen room or theme (and re-applies them
     * after a dark-mode change, which resets them here).
     */
    private fun applySystemBarIcons() {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        LeafwhirlOpening.restingLightStatusBars = controller.isAppearanceLightStatusBars
        LeafwhirlOpening.restingLightNavigationBars = controller.isAppearanceLightNavigationBars
        if (LeafwhirlOpening.isPlaying) {
            controller.isAppearanceLightStatusBars = false
            controller.isAppearanceLightNavigationBars = false
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        this.setIntent(intent)
        handleLaunchExtras(intent)
    }
}

/** v3.5.2: a backup or library file larger than this is refused (it cannot be one, and would not fit in memory). */
private const val MAX_PICKED_FILE_CHARS = 24_000_000

/** Reads a file the reader picked (a backup or a library list) as text; call off the main thread. */
private fun readPickedText(context: android.content.Context, uri: Uri): String {
    val stream = context.contentResolver.openInputStream(uri) ?: error("unable to open that file")
    return stream.bufferedReader().use { reader ->
        val out = StringBuilder()
        val buffer = CharArray(16 * 1024)
        while (true) {
            val n = reader.read(buffer)
            if (n < 0) break
            out.append(buffer, 0, n)
            if (out.length > MAX_PICKED_FILE_CHARS) error("that file is too large")
        }
        out.toString()
    }
}

/**
 * v3.5.2: dark system-bar icons only over a light backdrop. The painted rooms are dark at the top except the
 * Botanical Conservatory, the Enchanted Archive and the Seaside Porch by day (measured on their paintings).
 */
private fun wantsDarkStatusBarIcons(theme: AppVisualTheme, roomNight: Boolean): Boolean =
    if (theme.isRoomTheme) {
        !roomNight && (
            theme == AppVisualTheme.BOTANICAL ||
                theme == AppVisualTheme.ENCHANTED_ARCHIVE ||
                theme == AppVisualTheme.SEASIDE_PORCH
            )
    } else {
        !paletteForTheme(theme).isDarkTheme
    }

/** Navigation bar: the paintings are darker at the bottom; only the Seaside Porch by day is light there. */
private fun wantsDarkNavigationBarIcons(theme: AppVisualTheme, roomNight: Boolean): Boolean =
    if (theme.isRoomTheme) {
        !roomNight && theme == AppVisualTheme.SEASIDE_PORCH
    } else {
        !paletteForTheme(theme).isDarkTheme
    }

/** Shrinks [paint]'s text size (not below [minSize]) until [text] fits in [maxWidth] pixels. */
private fun fitTextSize(paint: Paint, text: String, maxWidth: Float, minSize: Float) {
    while (paint.textSize > minSize && paint.measureText(text) > maxWidth) {
        paint.textSize = (paint.textSize - 2f).coerceAtLeast(minSize)
    }
}

/**
 * The Reading DNA card. v3.5.2: drawn, compressed and saved off the main thread (a 1080 x 1350 PNG took a
 * visible moment on tap); long archetype names shrink to fit the card. Returns false when it could not be shared.
 */
private suspend fun shareExLibrisCardBitmap(
    context: android.content.Context,
    palette: ThemePalette,
    personality: ReadingPersonalityProfile,
    dna: ReadingDnaSnapshot
): Boolean {
    val uri = withContext(Dispatchers.IO) { runCatching {
        val width = 1080
        val height = 1350
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.bookCoverFrame.toArgb()
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        val pagePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.pageSurface.toArgb()
        }
        canvas.drawRoundRect(54f, 54f, width - 54f, height - 54f, 44f, 44f, pagePaint)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.accentGold.toArgb()
            style = Paint.Style.STROKE
            strokeWidth = 6f
        }
        canvas.drawRoundRect(74f, 74f, width - 74f, height - 74f, 36f, 36f, borderPaint)

        val goldText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.accentGold.toArgb()
            textSize = 30f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
            letterSpacing = 0.14f
        }
        val titleText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.primaryText.toArgb()
            textSize = 58f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        }
        val bodyText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.secondaryText.toArgb()
            textSize = 34f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val statText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.primaryText.toArgb()
            textSize = 36f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }

        val blendLine = "Blend: ${personality.secondaryBlend}"
        fitTextSize(titleText, personality.archetypeTitle, width - 240f, 36f)
        val blendText = Paint(bodyText).apply { fitTextSize(this, blendLine, width - 240f, 24f) }
        canvas.drawText("LEAFWHIRL • READING DNA", 120f, 175f, goldText)
        canvas.drawText(personality.archetypeTitle, 120f, 265f, titleText)
        canvas.drawText(blendLine, 120f, 325f, blendText)
        canvas.drawLine(120f, 370f, width - 120f, 370f, borderPaint)

        val rows = listOf(
            "Openness to Experience" to "${dna.openness}%",
            "Need for Cognition" to "${dna.needForCognition}%",
            "Narrative Transportation" to "${dna.narrativeTransportation}%",
            "Social Cognition" to "${dna.socialCognition}%",
            "Pacing Momentum" to "${dna.pacingMomentum}%"
        )
        var y = 470f
        rows.forEach { (label, pct) ->
            canvas.drawText(label, 120f, y, bodyText)
            canvas.drawText(pct, width - 230f, y, statText)
            y += 95f
        }

        canvas.drawLine(120f, 975f, width - 120f, 975f, borderPaint)
        canvas.drawText("Calibrated from ${dna.sampleSize} reading signals", 120f, 1050f, bodyText)
        canvas.drawText("Leafwhirl Clothbound Studio", 120f, 1210f, goldText)

        val shareDir = File(context.cacheDir, "shared_ex_libris").apply { mkdirs() }
        val file = File(shareDir, "Leafwhirl-Reading-DNA-Card.png")
        try {
            FileOutputStream(file).use { out ->
                bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
        } finally {
            bmp.recycle()
        }
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }.getOrNull() } ?: return false
    return runCatching {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share Leafwhirl Reading DNA Card"))
    }.isSuccess
}

@Composable
fun PageSwipeV14App(
    isUnfolded: Boolean,
    // v3.5.2: the saved state, being read off the main thread (see MainActivity.onCreate); null reads it here.
    initialState: Future<CompleteProfileVault.AppStateBundle>? = null,
    quoteOfTheOpen: BookQuote? = null,
    firstOpenToday: Boolean = false,
    morningSignal: Int = 0,
    quickReadSignal: Int = 0,
    pharmacySignal: Int = 0,
    showOpening: Boolean = false
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val initialBundle = remember {
        initialState?.let { pending -> runCatching { pending.get(10, TimeUnit.SECONDS) }.getOrNull() }
            ?: CompleteProfileVault.loadFromDevice(context)
    }

    var phase by remember { mutableStateOf(initialBundle.phase) }
    var visualTheme by remember { mutableStateOf(initialBundle.visualTheme) }
    var selectedStyles by remember { mutableStateOf(initialBundle.selectedStyles) }
    var pacingFilter by remember { mutableStateOf(PacingFilter.ALL) }
    var moodFilter by remember { mutableStateOf(MoodContextFilter.ALL) }
    var books by remember { mutableStateOf(initialBundle.books) }
    var baselineDna by remember {
        mutableStateOf(initialBundle.baselineDna ?: ReadingDnaSnapshot.neutralBaseline)
    }
    var tasteOverrides by remember { mutableStateOf(initialBundle.tasteOverrides) }
    // Taste Engine v2: learned once per change of the shelf (likes, skips, DNFs) or of the reader's unmutes.
    // v3.4: always built off the main thread (Dispatchers.Default), the first build included: the UI shows at once
    // with an empty "no signals yet" profile and the deck waits (tasteReady) for the real one, so results are unchanged.
    var tasteProfile by remember { mutableStateOf(TasteEngine.buildProfile(emptyList(), initialBundle.tasteOverrides)) }
    var tasteReady by remember { mutableStateOf(false) }
    LaunchedEffect(books, tasteOverrides) {
        val shelf = books
        val chosen = tasteOverrides
        tasteProfile = withContext(Dispatchers.Default) { TasteEngine.buildProfile(shelf, chosen) }
        tasteReady = true
    }

    // v3.5: the open tab survives anything that recreates the screen.
    var activeTab by rememberSaveable { mutableIntStateOf(0) }
    var discoveryCycle by remember { mutableIntStateOf(0) }
    var isRefreshingDeck by remember { mutableStateOf(false) }
    // v2.8.2 discovery: the latest dealt cards (deck first, then the For You rows) and whether a deal is running.
    var freshDeck by remember { mutableStateOf<List<FreshCard>>(emptyList()) }
    var freshRowCards by remember { mutableStateOf<List<FreshCard>>(emptyList()) }
    var supplyBusy by remember { mutableStateOf(false) }
    val libraryCurate = remember { LibraryCurateState() }
    // v3.5.2: an open rating dialog survives the activity being recreated (its book is found again by id).
    var alreadyReadDialogId by rememberSaveable { mutableStateOf<String?>(null) }
    var alreadyReadDialogPicked by remember { mutableStateOf<BookVolume?>(null) }
    val alreadyReadDialogBook: BookVolume? =
        alreadyReadDialogPicked ?: alreadyReadDialogId?.let { id -> books.firstOrNull { it.id == id } }
    fun showAlreadyRead(book: BookVolume?) {
        alreadyReadDialogPicked = book
        alreadyReadDialogId = book?.id
    }
    var finishedWantPromptId by rememberSaveable { mutableStateOf<String?>(null) }
    var finishedWantPromptPicked by remember { mutableStateOf<BookVolume?>(null) }
    val finishedWantBookPrompt: BookVolume? =
        finishedWantPromptPicked ?: finishedWantPromptId?.let { id -> books.firstOrNull { it.id == id } }
    fun showFinishedWant(book: BookVolume?) {
        finishedWantPromptPicked = book
        finishedWantPromptId = book?.id
    }
    var statusToast by remember { mutableStateOf("") }

    // v2.4 session state: quote card, daily mood check-in, blind dates and the reading desk.
    var quoteCardOpen by remember { mutableStateOf(false) }
    // v2.7: on the day's first open the quote is the Morning Edition's masthead, so it isn't shown twice.
    var quoteInMasthead by rememberSaveable { mutableStateOf(firstOpenToday && (initialBundle.extras?.morningEditionOnOpen ?: true)) }
    var quoteHiddenForSession by rememberSaveable { mutableStateOf(quoteInMasthead) }
    // The day's quote: this open's Quote of the Open, renewed if the app is brought back on a new day.
    var dayQuote by remember(quoteOfTheOpen) { mutableStateOf(quoteOfTheOpen) }
    var moodCheckInVisible by rememberSaveable { mutableStateOf(MoodCheckIn.consumeIfDue(context)) }
    var heartfeltBoost by rememberSaveable { mutableStateOf(false) }
    var blindDateAll by rememberSaveable { mutableStateOf(false) }
    val blindSessionSeed = rememberSaveable { Random.nextInt(1, Int.MAX_VALUE) }
    val blindDeck = remember(blindSessionSeed) { BlindDateDeck(blindSessionSeed) }
    var unwrappedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var deskOpen by rememberSaveable { mutableStateOf(false) }

    // v2.5: reader extras (bookplates, friends, reminder, lighting) and the screens that open over the app.
    var extras by remember { mutableStateOf(initialBundle.extras ?: ReaderExtras()) }
    var yearOpen by rememberSaveable { mutableStateOf(false) }
    var platesOpen by rememberSaveable { mutableStateOf(false) }
    var tasteMatchOpen by rememberSaveable { mutableStateOf(false) }
    var reminderOpen by rememberSaveable { mutableStateOf(false) }
    val yearStats = remember(books) { YearInBooksEngine.compute(books) }

    // v2.7 Morning Edition, Focus Session and Scroll Swap's three-minute passage.
    var morningOpen by rememberSaveable { mutableStateOf(quoteInMasthead) }
    var focusOpen by rememberSaveable { mutableStateOf(false) }
    var quickReadOpen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(morningSignal) {
        if (morningSignal > 0) {
            quickReadOpen = false
            morningOpen = true
        }
    }
    LaunchedEffect(quickReadSignal) {
        if (quickReadSignal > 0) {
            morningOpen = false
            quickReadOpen = true
        }
    }
    // v3.1: "Today's dose" widget → the Pharmacy tab.
    LaunchedEffect(pharmacySignal) {
        if (pharmacySignal > 0) {
            morningOpen = false
            quickReadOpen = false
            activeTab = AppTabs.PHARMACY
        }
    }
    // v3.2: the cold-start "Lamp-lit aisle" opening, drawn over the app while it loads underneath.
    var openingActive by remember { mutableStateOf(showOpening) }
    // v3.6 Pip's tour (PipTour.kt): his welcome question comes right after the opening; the other first-run popups
    // (mood check-in, Morning Edition, bookplate reveals, the rooms banner) wait until it is answered and any tour ends.
    // v3.6.6: Pip first asks for a room (fresh install, or a saved plain theme that has closed); see RoomChoice.kt.
    val pipTour = rememberPipTourState(initialBundle.savedVisualTheme)
    val pipQuiet = pipTour.isQuiet
    // v3.6.4 Pip's monthly letter and the notes he brings back (PipLetter.kt, FutureNotes.kt): after all of the above.
    val pipLetters = rememberPipLetterState()
    // The app was left open overnight and brought back: that is the day's first open too.
    val appLifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(appLifecycleOwner) {
        var catchUpStartSeen = false
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) {
                if (!catchUpStartSeen) {
                    // The first ON_START is the launch itself, already handled in onCreate.
                    catchUpStartSeen = true
                } else if (MorningEditionDay.consumeFirstOpenToday(context)) {
                    val fresh = if (LockScreenLine.takeAlarmQuoteForOpen(context)) {
                        QuoteOfTheOpen.current(context) ?: QuoteOfTheOpen.advance(context)
                    } else {
                        QuoteOfTheOpen.advance(context)
                    }
                    if (fresh != null) dayQuote = fresh
                    if (extras.morningEditionOnOpen) {
                        quoteInMasthead = true
                        quoteHiddenForSession = true
                        morningOpen = true
                    } else {
                        quoteInMasthead = false
                        quoteHiddenForSession = false
                    }
                }
            }
        }
        appLifecycleOwner.lifecycle.addObserver(observer)
        onDispose { appLifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val readingBooks = remember(books) {
        books.filter { it.isCurrentlyReading() }.sortedByDescending { maxOf(it.lastReadAt, it.readingStartedAt) }
    }
    val readingPace = remember(books) { ReadingDeskLogic.pace(books) }
    // v2.7: Focus Session minutes with no book on the desk still count as reading days.
    val readDays = remember(books, extras.focusLog) {
        ReadingDeskLogic.readDays(books) + extras.focusLog.filterValues { it > 0 }.keys
    }

    LaunchedEffect(readingBooks.isEmpty()) {
        if (readingBooks.isEmpty()) deskOpen = false
    }

    fun updateBook(id: String, transform: (BookVolume) -> BookVolume) {
        var gained = 0
        books = books.map {
            if (it.id == id) {
                val next = transform(it)
                gained += (next.currentPage - it.currentPage).coerceAtLeast(0)
                next
            } else {
                it
            }
        }
        // v2.8.1 bookplates: pages read count toward the weekly plate, streaks and page milestones.
        if (gained > 0) {
            extras = extras.copy(
                plateLedger = extras.plateLedger.withPages(ReadingDeskLogic.today(), gained).withRoom(visualTheme.retiredMapped().name)
            )
        }
    }

    /** First time a book is rated as read (Hooked / Worth it / Too slow) its date is kept for Year in Books. */
    fun readDateFor(vibe: ShelfVibe, existing: Long, now: Long): Long =
        if ((vibe == ShelfVibe.LOVED || vibe == ShelfVibe.GOOD || vibe == ShelfVibe.TOO_SLOW) && existing <= 0L) now else existing

    /** v2.7: a finished Morning Edition / Quick Read session teaches the reading speed. */
    fun learnReadingSpeed(words: Int, activeMillis: Long) {
        extras = ReadingSpeed.learn(extras, words, activeMillis)
        // v2.8.1 bookplates: Morning Edition, serial and story reading count as a reading day.
        extras = extras.copy(
            plateLedger = extras.plateLedger.withActivity(ReadingDeskLogic.today()).withRoom(visualTheme.retiredMapped().name)
        )
    }

    /** v2.7 Book Pharmacy: "for later" goes onto the Want-to-read shelf (an existing copy is reused). */
    fun saveForLater(title: String, author: String) {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) return
        val cleanAuthor = author.trim()
        val now = System.currentTimeMillis()
        val existing = books.firstOrNull {
            it.title.trim().equals(cleanTitle, ignoreCase = true) &&
                (cleanAuthor.isEmpty() || it.author.contains(cleanAuthor.substringAfterLast(' '), ignoreCase = true))
        }
        if (existing != null) {
            if (existing.vibe == ShelfVibe.UNRATED) {
                updateBook(existing.id) { it.copy(vibe = ShelfVibe.WANT_TO_READ, savedAt = now, isDismissed = false) }
                statusToast = "${existing.title} is on your Want-to-read shelf."
            } else {
                statusToast = "${existing.title} is already on your shelves."
            }
            return
        }
        val id = "pharmacy_" + (cleanTitle.lowercase() + "|" + cleanAuthor.lowercase()).hashCode().toString(16).replace('-', 'n')
        val book = BookVolume(
            id = id,
            title = cleanTitle,
            author = cleanAuthor.ifEmpty { "Unknown author" },
            style = BookThemeStyle.FICTION,
            pacing = "Classic",
            pages = 0,
            synopsis = "Saved from the Book Pharmacy in the Morning Edition.",
            vibe = ShelfVibe.WANT_TO_READ,
            isUserAdded = true,
            savedAt = now
        )
        books = listOf(book) + books.filterNot { it.id == id }
        statusToast = "$cleanTitle is on your Want-to-read shelf."
    }

    /** v2.7 Focus Session: minutes (and any noted pages) go to the book on the desk, else to the reading days. */
    fun logFocusSession(minutes: Int, pages: Int) {
        val book = readingBooks.firstOrNull()
        val now = System.currentTimeMillis()
        if (book != null) {
            updateBook(book.id) { ReadingDeskLogic.logFocusSession(it, minutes, pages, now) }
        } else if (minutes > 0) {
            extras = extras.withFocusMinutes(ReadingDeskLogic.today(), minutes)
        }
        if (pages > 0) extras = ReadingSpeed.learnFromPages(extras, pages, minutes)
        statusToast = buildString {
            append("$minutes minute")
            if (minutes != 1) append("s")
            append(" of reading logged")
            if (book != null) append(" for ${book.title}")
            if (pages > 0) append(", $pages page${if (pages == 1) "" else "s"}")
            append(".")
        }
    }

    fun scheduleReadingTime() {
        val title = readingBooks.firstOrNull()?.title
        scope.launch {
            val headline = withContext(Dispatchers.IO) { runCatching { MorningContent.todayHeadline(context) }.getOrNull() }
            statusToast = if (ReadingAppointment.open(context, title, headline)) {
                "Pick a calendar and save: 20 minutes from ${ReadingAppointment.timeLabel()}."
            } else {
                "No calendar app on this phone could take the reading slot."
            }
        }
    }

    fun toggleBlindDate() {
        blindDateAll = !blindDateAll
        statusToast = if (blindDateAll) {
            "Blind Date on: every card arrives wrapped. Judge it by its tag."
        } else {
            "Blind Date off: about one card in six still arrives wrapped."
        }
    }

    // Bookplates (v2.8.1): award newly reached plates once (dated today) and queue one reveal for them.
    // The first run on 2.8.1 backfills from existing data into a single combined reveal.
    // Plates earned during a visit are revealed the next time the app comes to the foreground; the start-up
    // check (and the first-run backfill) is shown straight away.
    var plateRevealsReady by remember { mutableIntStateOf(extras.plateLedger.revealQueue.size) }
    var foregroundAt by remember { mutableStateOf(System.currentTimeMillis()) }
    DisposableEffect(appLifecycleOwner) {
        val plateObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) {
                foregroundAt = System.currentTimeMillis()
                plateRevealsReady = extras.plateLedger.revealQueue.size
            }
        }
        appLifecycleOwner.lifecycle.addObserver(plateObserver)
        onDispose { appLifecycleOwner.lifecycle.removeObserver(plateObserver) }
    }
    // Rooms earn their plate once the reader reads in them; on the first 2.8.1 run the current room counts for past reading.
    LaunchedEffect(Unit) {
        if (!extras.plateLedger.backfilled && BookplateAwards.readingDays(books, extras).isNotEmpty()) {
            extras = extras.copy(plateLedger = extras.plateLedger.withRoom(visualTheme.retiredMapped().name))
        }
    }
    LaunchedEffect(books, extras.blindDatesUnwrapped, extras.plateLedger, extras.focusLog) {
        delay(400L)
        // v3.2: never competes with the cold-start opening.
        LeafwhirlOpening.awaitFinished()
        val serialDone = extras.plateLedger.serialFinished ||
            withContext(Dispatchers.IO) { BookplateAwards.serialFinished(context) }
        val wasBackfilled = extras.plateLedger.backfilled
        val next = BookplateAwards.evaluate(books, extras, serialDone, System.currentTimeMillis())
        if (next != extras) {
            extras = next
            if (!wasBackfilled || System.currentTimeMillis() - foregroundAt < 6000L) {
                plateRevealsReady = next.plateLedger.revealQueue.size
            }
        }
    }

    // Daily reminder: keep the alarm in step with the settings, and the message with the desk.
    // v2.8.1: Morning Edition + evening nudge, rescheduled on start and on every change.
    LaunchedEffect(extras.notifyDefaultsApplied) {
        if (!extras.notifyDefaultsApplied) extras = ReadingReminder.withFirstRunDefaults(context, extras)
    }
    LaunchedEffect(
        extras.morningNotify, extras.morningNotifyHour, extras.morningNotifyMinute,
        extras.reminderEnabled, extras.reminderHour, extras.reminderMinute
    ) {
        ReadingReminder.configure(context, DailyNotifySettings.of(extras))
    }
    LaunchedEffect(readingBooks, readDays) {
        val b = readingBooks.firstOrNull()
        ReadingReminder.updateSnapshot(context, b, readDays.maxOrNull() ?: -1L)
    }

    fun applyCheckIn(mood: CheckInMood) {
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        heartfeltBoost = false
        when (mood) {
            CheckInMood.COSY -> {
                pacingFilter = PacingFilter.ALL
                moodFilter = MoodContextFilter.PALETTE_CLEANSER
            }
            CheckInMood.RESTLESS -> {
                pacingFilter = PacingFilter.ALL
                moodFilter = MoodContextFilter.WEEKEND_BINGE
            }
            CheckInMood.CURIOUS -> {
                pacingFilter = PacingFilter.ALL
                moodFilter = MoodContextFilter.MIND_BENDER
                selectedStyles = selectedStyles + BookThemeStyle.THRILLERS_TWISTS + BookThemeStyle.SCIFI_BIG_IDEAS
            }
            CheckInMood.FOCUSED -> {
                pacingFilter = PacingFilter.ALL
                moodFilter = MoodContextFilter.DEEP_NONFICTION
                selectedStyles = selectedStyles + BookThemeStyle.LEADERSHIP_MIND
            }
            CheckInMood.HEARTBROKEN -> {
                pacingFilter = PacingFilter.ALL
                moodFilter = MoodContextFilter.ALL
                heartfeltBoost = true
                selectedStyles = selectedStyles + BookThemeStyle.EMOTIONAL_HISTORICAL
            }
            CheckInMood.SURPRISE -> {
                pacingFilter = PacingFilter.ALL
                moodFilter = MoodContextFilter.ALL
                blindDateAll = true
            }
            CheckInMood.STEADY -> {
                pacingFilter = PacingFilter.ALL
                moodFilter = MoodContextFilter.ALL
            }
            CheckInMood.LOW -> {
                pacingFilter = PacingFilter.ALL
                moodFilter = MoodContextFilter.PALETTE_CLEANSER
                heartfeltBoost = true
            }
        }
        statusToast = MoodCheckIn.confirmation(mood)
        moodCheckInVisible = false
        activeTab = 0
    }

    // v2.6 painted rooms: day / night lighting, calm motion, festivals, the Corridor and the living room clock.
    var corridorOpen by rememberSaveable { mutableStateOf(false) }
    val systemAnimOff = rememberSystemAnimationsOff()
    val calmMotion = extras.calmMotion || systemAnimOff
    val roomLighting = RoomLighting.fromName(extras.roomLighting)
    // v2.8.1: day ↔ night is a blend: a 45-minute dusk and dawn in AUTO, a 1.2 s crossfade when switched by hand.
    val roomLightMix = rememberRoomLightMix(visualTheme, roomLighting, calmMotion)
    val roomNightState = remember(roomLightMix) { derivedStateOf { roomLightMix.backdrop.value >= 0.5f } }
    val roomPaletteStep = remember(roomLightMix) { derivedStateOf { (roomLightMix.palette.value * 12f).roundToInt() } }
    val roomNight = visualTheme.isRoomTheme && roomNightState.value
    // v2.8.1: the page scroll drives a slow parallax of the painted room; each tab starts the room at rest.
    val roomScroll = remember { RoomScrollState() }
    LaunchedEffect(activeTab) { roomScroll.settleHome() }
    val lightWash = rememberLightWashState()
    val seasonDecor = rememberSeasonDecor(extras.festivalDecorations)
    // v2.8.2: reading glass and room depth. Live values are drawn straight from RoomViewState (no
    // recomposition while dragging); they are saved to the reader extras a moment after they settle.
    val roomView = remember { RoomViewState(extras.glassLevel, extras.parallaxStrength) }
    LaunchedEffect(extras.glassLevel, extras.parallaxStrength) {
        // A restored backup moves the live values; the controls' own saves are already in step.
        if (extras.glassLevel != roomView.savedGlass) {
            roomView.glass = extras.glassLevel
            roomView.savedGlass = extras.glassLevel
        }
        if (extras.parallaxStrength != roomView.savedDepth) {
            roomView.depth = extras.parallaxStrength
            roomView.savedDepth = extras.parallaxStrength
        }
    }
    LaunchedEffect(roomView) {
        snapshotFlow { Pair(roomView.glass, roomView.depth) }.collectLatest { (g, d) ->
            delay(350L)
            if (g != roomView.savedGlass || d != roomView.savedDepth) {
                roomView.savedGlass = g
                roomView.savedDepth = d
                extras = extras.copy(glassLevel = g, parallaxStrength = d)
            }
        }
    }
    // Room depth Off (or calm motion): the motion sensor is not registered at all.
    val tiltWanted by remember(roomView) { derivedStateOf { roomView.depth > 0f } }
    // v3.2: the room underneath rests (no sensor, no life clock) while the cold-start opening covers it.
    val tilt = rememberTiltState(enabled = !calmMotion && tiltWanted && !openingActive)
    val roomCovered = corridorOpen || yearOpen || platesOpen || tasteMatchOpen
    // v3.6: windows of the app's own over the screen; Pip's question and hints wait for them to close.
    val pipCovered = roomCovered || reminderOpen || focusOpen || quickReadOpen || quoteCardOpen ||
        alreadyReadDialogBook != null || finishedWantBookPrompt != null || pipLetters.covering
    val lifeClock = rememberLifeClock(
        running = !calmMotion && !roomCovered && !openingActive && (visualTheme.isRoomTheme || seasonDecor?.animated == true)
    )
    val roomEffects = remember(visualTheme, roomNight, calmMotion) { RoomEffects(visualTheme, roomNight, calmMotion) }
    // v3.2 Room View (RoomView.kt): three taps on an empty part of the room show the whole painting, alive.
    val roomTour = rememberRoomTour(
        available = visualTheme.isRoomTheme && phase == AppPhase.MAIN_STUDIO && !roomCovered && !openingActive &&
            !morningOpen && !focusOpen && !quickReadOpen && !reminderOpen && !quoteCardOpen,
        calmMotion = calmMotion
    )

    /** The brass lamp's chain: a wash of light spreads from the lamp and the room turns day ↔ night under it. */
    fun pullLampChain(origin: Offset) {
        val toNight = !roomNight
        scope.launch {
            lightWash.play(origin, toNight, calmMotion) {
                extras = extras.copy(roomLighting = if (toNight) RoomLighting.NIGHT.name else RoomLighting.DAY.name)
            }
        }
    }

    // v3.0: Day / Night / Follow time from the Room panel; the light wash plays only when the look changes.
    fun setRoomLighting(target: RoomLighting) {
        if (target == roomLighting) return
        val goingNight = target.isNight(RoomClock.isNightNow())
        if (goingNight != roomNight) {
            scope.launch {
                lightWash.play(lightWash.lampOrigin, goingNight, calmMotion) {
                    extras = extras.copy(roomLighting = target.name)
                }
            }
        } else {
            extras = extras.copy(roomLighting = target.name)
        }
        if (target == RoomLighting.AUTO) {
            statusToast = "The room follows the time of day again: lamps on from 7 pm to 6 am."
        }
    }

    val paletteStep = roomPaletteStep.value
    val palette = remember(visualTheme, paletteStep) { roomPaletteFor(visualTheme, paletteStep / 12f) }

    // v3.5.2: the status and navigation bar icons follow what is drawn under them (this room or theme), not the
    // phone's dark mode: dark icons on a navy room in light mode, or light icons on a pale page in dark mode, vanished.
    // While the cold-start opening plays it keeps its own light icons and restores these when it leaves.
    val darkStatusIcons = wantsDarkStatusBarIcons(visualTheme, roomNight)
    val darkNavIcons = wantsDarkNavigationBarIcons(visualTheme, roomNight)
    val systemUiMode = LocalConfiguration.current.uiMode
    LaunchedEffect(darkStatusIcons, darkNavIcons, openingActive, systemUiMode) {
        val window = (context as? android.app.Activity)?.window ?: return@LaunchedEffect
        // API 26-28: enableEdgeToEdge paints an opaque light or dark nav-bar scrim chosen by the phone's dark mode,
        // so the nav icons keep the colour it picked for that scrim (API 29+ draws the scrim to match the icons).
        val themeNavIcons = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        LeafwhirlOpening.restingLightStatusBars = darkStatusIcons
        if (themeNavIcons) LeafwhirlOpening.restingLightNavigationBars = darkNavIcons
        if (openingActive) return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.isAppearanceLightStatusBars = darkStatusIcons
        if (themeNavIcons) controller.isAppearanceLightNavigationBars = darkNavIcons
    }

    // v2.7 Lock Screen Line: today's quote on the lock screen in this room's colours (drawn and set off the main thread).
    LaunchedEffect(extras.lockScreenLine, visualTheme, roomNight, dayQuote) {
        LockScreenLine.configure(context, extras.lockScreenLine, visualTheme, roomNight)
        if (!extras.lockScreenLine) return@LaunchedEffect
        delay(900L)
        LeafwhirlOpening.awaitFinished()
        val result = LockScreenLine.refresh(context, dayQuote, visualTheme, roomNight)
        if (result == false && !extras.lockScreenNoticeShown) {
            extras = extras.copy(lockScreenNoticeShown = true)
            statusToast = "Sorry, this phone doesn't let apps change the lock screen, so Lock Screen Line can't appear here."
        }
    }

    fun toggleLockScreenLine() {
        val on = !extras.lockScreenLine
        extras = extras.copy(lockScreenLine = on)
        if (on) {
            statusToast = "Lock Screen Line is on: today's quote goes on your lock screen, in this room's colours, once a day."
        } else {
            statusToast = "Lock Screen Line is off. Your lock screen goes back to your home-screen wallpaper."
            scope.launch { LockScreenLine.turnOff(context) }
        }
    }

    fun addQuickReadTile() {
        val asked = ScrollSwapTile.requestAdd(context) { message -> statusToast = message }
        if (!asked) statusToast = ScrollSwapTile.manualHint()
    }

    // v2.9.1: real blurbs found in the background (SynopsisEnricher) replace generic synopses in the app state,
    // so they are saved with the shelf and included in backups (never while the deck is on screen).
    SynopsisWriteBackEffect(
        deckVisible = activeTab == 0,
        currentBooks = { books },
        onUpgrades = { upgrades -> books = SynopsisEnricher.applyUpgrades(books, upgrades) }
    )

    LaunchedEffect(phase, visualTheme, selectedStyles, books, baselineDna, tasteOverrides, extras) {
        // v3.2: the save waits for the cold-start opening; a newer state restarts this effect.
        // v3.5.2: the JSON is built and written on the vault's own thread (in order, newest state wins),
        // so a slider drag or a run of swipes never serializes the whole shelf on the main thread.
        LeafwhirlOpening.awaitFinished()
        CompleteProfileVault.saveToDeviceAsync(
            context,
            CompleteProfileVault.AppStateBundle(
                phase = phase,
                visualTheme = visualTheme,
                selectedStyles = selectedStyles,
                books = books,
                baselineDna = baselineDna,
                tasteOverrides = tasteOverrides,
                extras = extras
            )
        )
    }
    // v3.5.2: leaving the screen hands any queued save to SharedPreferences first, so Android writes it to disk
    // when the activity stops (a save still being built would otherwise be lost if the process is then ended).
    DisposableEffect(appLifecycleOwner) {
        val saveObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) CompleteProfileVault.awaitPendingSaves(1500L)
        }
        appLifecycleOwner.lifecycle.addObserver(saveObserver)
        onDispose { appLifecycleOwner.lifecycle.removeObserver(saveObserver) }
    }

    fun mergeNewBooksAtTop(incoming: List<BookVolume>): Int {
        val existingKeys = books.map { "${it.title.lowercase().trim()}|${it.author.lowercase().trim()}" }.toMutableSet()
        // v3.5.2: ids stay unique too (an import's row ids can repeat across files; lists are keyed by id).
        val existingIds = books.map { it.id }.toHashSet()
        val additions = mutableListOf<BookVolume>()
        for (item in incoming) {
            val key = "${item.title.lowercase().trim()}|${item.author.lowercase().trim()}"
            if (existingKeys.add(key)) {
                var id = item.id
                var n = 2
                while (!existingIds.add(id)) id = "${item.id}_${n++}"
                additions.add(if (id == item.id) item else item.copy(id = id))
            }
        }
        if (additions.isNotEmpty()) {
            // Prepend newly discovered books so they appear immediately at the top of the deck
            books = additions + books
        }
        return additions.size
    }

    // v2.8.2 discovery: a refresh deals the next DNA-ranked batch from the background pool (BookSupply.kt) at once;
    // the pool is topped up in the background on start, after every ~10 swipes and whenever a batch leaves it short.
    fun mergeSupplyBooks(incoming: List<BookVolume>, keepIds: Set<String>): Int {
        val ids = books.map { it.id }.toHashSet()
        val keys = books.map { SupplyLogic.titleKey(it.title, it.author) }.toHashSet()
        val additions = incoming.filter { ids.add(it.id) && keys.add(SupplyLogic.titleKey(it.title, it.author)) }
        if (additions.isNotEmpty()) {
            val before = books
            val next = BookSupply.pruneBacklog(additions + before, keepIds)
            // v3.6.4: books pruned from the shelf are remembered, so a Merge restore keeps them removed.
            if (next.size < additions.size + before.size) BackupTombstones.recordRemoved(context, before, next)
            books = next
        }
        return additions.size
    }

    fun startSupplyTopUp() {
        val snapshot = books
        val profile = tasteProfile
        val styles = selectedStyles
        val adventure = extras.discoveryAdventure
        scope.launch {
            runCatching { BookSupply.topUp(context, snapshot, profile, styles, adventure) }
        }
    }

    fun revealFreshBatch(
        userAsked: Boolean,
        styleHint: BookThemeStyle? = null,
        paceHint: PacingFilter? = null
    ) {
        if (supplyBusy) {
            if (userAsked) statusToast = "Still picking new books for you…"
            return
        }
        supplyBusy = true
        val styles = selectedStyles
        val adventure = extras.discoveryAdventure
        val profile = tasteProfile
        scope.launch {
            val deckWanted = 12
            val rowsWanted = 10
            val dealtDeck = ArrayList<FreshCard>()
            val dealtRows = ArrayList<FreshCard>()
            val dealtBooks = ArrayList<BookVolume>()
            var askedNetwork = false
            runCatching { BookSupply.warmUp(context) }
            runCatching {
                BookSupply.takeBatch(context, books, profile, styles, adventure, deckWanted, rowsWanted, styleHint, paceHint)
            }.getOrNull()?.let { b ->
                dealtDeck.addAll(b.deck)
                dealtRows.addAll(b.rows)
                dealtBooks.addAll(b.books)
            }
            if (dealtDeck.size < SupplyLogic.MIN_NEW) {
                // The pool ran short: wait for one quick top-up (with timeouts), then deal the rest.
                askedNetwork = true
                if (userAsked) isRefreshingDeck = true
                val snapshot = books + dealtBooks
                BookSupply.topUpQuick(context, snapshot, profile, styles, adventure)
                runCatching {
                    BookSupply.takeBatch(
                        context, snapshot, profile, styles, adventure,
                        (deckWanted - dealtDeck.size).coerceAtLeast(0),
                        (rowsWanted - dealtRows.size).coerceAtLeast(0),
                        styleHint, paceHint
                    )
                }.getOrNull()?.let { b ->
                    dealtDeck.addAll(b.deck)
                    dealtRows.addAll(b.rows)
                    dealtBooks.addAll(b.books)
                }
            }
            val waitingIds = HashSet<String>()
            books.forEach { if (it.vibe == ShelfVibe.UNRATED && !it.isDismissed) waitingIds.add(it.id) }
            val dealtIds = dealtDeck.map { it.id }.toHashSet()
            val stillWaiting = freshDeck.filter { it.id in waitingIds && it.id !in dealtIds }
            val keep = HashSet<String>()
            dealtBooks.forEach { keep.add(it.id) }
            stillWaiting.forEach { keep.add(it.id) }
            freshRowCards.forEach { keep.add(it.id) }
            mergeSupplyBooks(dealtBooks, keep)
            if (dealtDeck.isNotEmpty()) freshDeck = dealtDeck + stillWaiting
            if (dealtRows.isNotEmpty()) freshRowCards = dealtRows
            discoveryCycle += 1
            isRefreshingDeck = false
            supplyBusy = false
            val newCount = dealtDeck.size + dealtRows.size
            if (userAsked) {
                statusToast = SupplyLogic.statusLine(
                    newCount,
                    dealtDeck.count { it.wildcard } + dealtRows.count { it.wildcard },
                    askedNetwork && BookSupply.lastOffline
                )
            }
            startSupplyTopUp()
        }
    }

    LaunchedEffect(Unit) {
        // The local deck appears instantly; after the first frame a fresh batch is dealt and the pool topped up.
        delay(1200L)
        // v3.4: dealing ranks by the taste profile: wait for the first off-main-thread build.
        snapshotFlow { tasteReady }.first { ready -> ready }
        // v3.2: dealing reshapes the shelf (re-rank, save, recomposition): not while the opening plays.
        LeafwhirlOpening.awaitFinished()
        revealFreshBatch(userAsked = false)
    }
    // Every ~10 swipes or ratings the pool is topped up in the background.
    val supplyInteractions = remember(books) {
        books.sumOf { b -> (if (b.vibe != ShelfVibe.UNRATED) 1 else 0) + b.skipCount.coerceAtLeast(0) }
    }
    val supplyTick = remember { intArrayOf(-1) }
    LaunchedEffect(supplyInteractions / 10) {
        val bucket = supplyInteractions / 10
        if (supplyTick[0] >= 0 && bucket != supplyTick[0]) startSupplyTopUp()
        supplyTick[0] = bucket
    }
    // When the dealt cards are nearly used up, the next batch follows on its own.
    val freshWaiting = remember(books, freshDeck) { BookSupply.remaining(freshDeck, books) }
    LaunchedEffect(freshWaiting, freshDeck.isEmpty()) {
        if (freshDeck.isNotEmpty() && freshWaiting <= 2) {
            delay(400L)
            revealFreshBatch(userAsked = false)
        }
    }
    // Moving the Comfort ↔ Adventure slider reshuffles the next picks.
    val mixApplied = remember { floatArrayOf(extras.discoveryAdventure) }
    LaunchedEffect(extras.discoveryAdventure) {
        val now = extras.discoveryAdventure
        if (now == mixApplied[0]) return@LaunchedEffect
        delay(500L)
        mixApplied[0] = now
        statusToast = DiscoveryMixText.toast(now)
        revealFreshBatch(userAsked = false)
    }

    // v3.6.4 Settings › Backup & restore (BackupCenter.kt, BackupScreen.kt, BackupFiles.kt): backups in
    // Internal storage/Backups/Leafwhirl with no system picker, auto backups, and ONE confirm card for every restore.
    // The shelf is read for a backup and set by a restore here, on the main thread; all file work runs off it.
    // A restore never changes this phone's backup settings (their own preferences file).
    val backupCenter = rememberBackupCenter(
        firstRun = remember { !pipTour.asked && books.none { it.vibe != ShelfVibe.UNRATED } },
        currentState = {
            CompleteProfileVault.AppStateBundle(
                phase = phase,
                visualTheme = visualTheme,
                selectedStyles = selectedStyles,
                books = books,
                baselineDna = baselineDna,
                tasteOverrides = tasteOverrides,
                extras = extras
            )
        },
        onRestored = { restored ->
            phase = restored.phase
            visualTheme = restored.visualTheme
            // v3.6.6: a backup on a closed plain theme shows its mapped room and asks Pip's room step once more;
            // a painted one counts as chosen. (A merge keeps this phone's room: no saved theme comes with it.)
            restored.savedVisualTheme?.let { raw -> pipTour.roomAfterRestore(raw) }
            selectedStyles = restored.selectedStyles
            books = restored.books
            baselineDna = restored.baselineDna ?: ReadingDnaSnapshot.neutralBaseline
            tasteOverrides = restored.tasteOverrides
            restored.extras?.let { extras = it }
            activeTab = AppTabs.FOR_YOU
        },
        onStatus = { line -> statusToast = line }
    )
    // Shelf edits since the last backup: 25 ask for an auto backup a couple of minutes later.
    LaunchedEffect(books) { backupCenter.noteShelf(books) }

    val bulkLibraryImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val defaultSt = selectedStyles.firstOrNull() ?: BookThemeStyle.EMOTIONAL_HISTORICAL
            scope.launch {
                val parsedResult = withContext(Dispatchers.IO) {
                    runCatching {
                        val raw = readPickedText(context, uri)
                        if (raw.isBlank()) error("Empty library file")
                        ExternalLibraryImporter.parseImportedBooks(raw, defaultSt)
                    }
                }
                parsedResult.onSuccess { parsed ->
                    val added = mergeNewBooksAtTop(parsed)
                    // v3.6.4: an import is a big change: an auto backup follows in a couple of minutes.
                    if (added > 0) backupCenter.afterImport()
                    statusToast = if (added > 0) {
                        "Imported $added books from your library file!"
                    } else {
                        "All ${parsed.size} books in that file were already in your pool."
                    }
                }.onFailure { err ->
                    statusToast = "Import error: ${err.message ?: "could not parse file"}"
                }
            }
        }
    }

    val colorScheme = remember(palette) { colorSchemeFor(palette) }
    // v3.4 (AdaptiveLayout.kt): a phone held sideways gets a side rail and one-line header instead of top + bottom bars.
    val shortLandscape = LocalScreenShape.current.isShortLandscape
    val containerBrush = remember(palette, visualTheme) {
        if (visualTheme.isRoomTheme) {
            // Translucent over the living painted room; cards keep their own opaque surfaces.
            livingContainerBrush(palette)
        } else {
            Brush.verticalGradient(listOf(palette.pageSurface, lerp(palette.pageSurface, palette.pageSecondary, 0.45f)))
        }
    }

    val tiltOrNull: TiltState? = if (calmMotion || !tiltWanted) null else tilt

    // v2.6 swipes that land somewhere: one overlay at the root, shared with the swipe card and the bottom bar.
    val swipeLanding = remember { SwipeLandingState() }
    val roomTypography = remember(palette, visualTheme) { roomTypographyFor(palette, visualTheme.isRoomTheme) }

    CompositionLocalProvider(
        LocalSwipeLanding provides swipeLanding,
        LocalRoomEffects provides roomEffects,
        LocalTilt provides tiltOrNull,
        LocalRoomView provides roomView,
        LocalReadingWpm provides ReadingSpeed.wpm(extras),
        LocalPipTour provides pipTour
    ) {
    MaterialTheme(colorScheme = colorScheme, typography = roomTypography) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.outerBackdrop)
                .roomTapToEnter(roomTour)
                // v3.6: while Pip's question or tour is up, TalkBack reaches only Pip (PipTour.kt).
                .pipHiddenFromAccessibility(pipTour)
        ) {
            if (visualTheme == AppVisualTheme.AMOLED_STARS) {
                StarFieldOverlay()
            }
            // v2.6: the painted room, breathing, with its own moving life (RoomLife.kt).
            LivingRoom(
                theme = visualTheme,
                night = roomNight,
                palette = palette,
                calmMotion = calmMotion,
                clock = lifeClock,
                nightMix = roomLightMix.backdrop,
                scroll = roomScroll,
                tour = roomTour
            )

            // v3.4: a phone held sideways has very little height: a slimmer frame margin there.
            val frameShape = RoundedCornerShape(if (isUnfolded) 26.dp else 22.dp)
            val frameMargin = if (shortLandscape) 6.dp else if (isUnfolded) 12.dp else 6.dp
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .roomTourFade(roomTour)
                    // v3.4: while the room view shows, the faded UI leaves the accessibility tree (TalkBack).
                    .roomTourHiddenFromAccessibility(roomTour)
                    // v3.4: system bars plus a display cutout on the left or right in landscape.
                    .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))
                    .padding(frameMargin)
                    .clip(frameShape)
                    .then(if (visualTheme.isRoomTheme) Modifier.roomPageScrim(palette, visualTheme, roomView) else Modifier.background(containerBrush))
                    .border(1.dp, palette.hairline(0.38f), frameShape)
            ) {
                if (visualTheme == AppVisualTheme.AMOLED_STARS) {
                    // Night sky stays visible inside the reading room, behind the content.
                    StarFieldOverlay()
                }
                // Festivals & seasons behind the content (powder, confetti, rain on glass, leaves, lanterns…).
                SeasonalDecorations(decor = seasonDecor, front = false, calmMotion = calmMotion, clock = lifeClock)

                when (phase) {
                    AppPhase.MAIN_STUDIO -> {
                        // v3.1: the deck is ranked once synchronously, then re-ranked off the main thread; until a new
                        // ranking lands, books already swiped or rated are filtered out of the previous one.
                        // v3.4: the first ranking runs off the main thread too, once the taste profile is ready
                        // (null until then: the deck shows a quiet loader instead of an empty state).
                        var rankedRecommendations by remember {
                            mutableStateOf<List<ReadingDnaEngine.RankedBook>?>(null)
                        }
                        LaunchedEffect(books, selectedStyles, pacingFilter, moodFilter, baselineDna, discoveryCycle, tasteProfile, tasteReady) {
                            if (!tasteReady) return@LaunchedEffect
                            val shelf = books
                            val styles = selectedStyles
                            val pace = pacingFilter
                            val mood = moodFilter
                            val baseline = baselineDna
                            val seed = discoveryCycle
                            val profile = tasteProfile
                            rankedRecommendations = withContext(Dispatchers.Default) {
                                ReadingDnaEngine.rankRecommendations(
                                    allBooks = shelf,
                                    preferredStyles = styles,
                                    pacingFilter = pace,
                                    moodFilter = mood,
                                    baselineDna = baseline,
                                    discoverySeed = seed,
                                    tasteProfile = profile
                                )
                            }
                        }
                        val deckLoading = rankedRecommendations == null
                        val recommendations = remember(rankedRecommendations, books) {
                            val current = HashMap<String, BookVolume>(books.size * 2)
                            for (b in books) current[b.id] = b
                            (rankedRecommendations ?: emptyList()).mapNotNull { r ->
                                val latest = current[r.book.id] ?: return@mapNotNull null
                                when {
                                    latest.vibe != ShelfVibe.UNRATED || latest.isDismissed -> null
                                    latest === r.book -> r
                                    else -> r.copy(book = latest)
                                }
                            }
                        }
                        // Heartbroken check-in: tender, human stories are lifted for this session only.
                        // v2.8.2: freshly dealt books lead the deck until they are swiped or rated.
                        val deckRecommendations = remember(recommendations, heartfeltBoost, freshDeck, books) {
                            val fronted = BookSupply.frontLoad(recommendations, freshDeck, books) { b ->
                                pacingFilter == PacingFilter.ALL && moodFilter == MoodContextFilter.ALL &&
                                    (selectedStyles.isEmpty() || b.style in selectedStyles)
                            }
                            if (heartfeltBoost) MoodCheckIn.boostHeartfelt(fronted) else fronted
                        }
                        // v2.9.1: warm the next ~20 deck covers (hero size, same URL and cache keys as the card).
                        CoverPrefetchEffect(deckRecommendations.take(20).map { it.book }, large = true)
                        // v2.9.1: the next ~15 cards get their real blurbs looked up in the background.
                        val deckAhead = deckRecommendations.take(15).map { it.book }
                        val deckAheadKey = deckAhead.joinToString("|") { it.id }
                        LaunchedEffect(deckAheadKey) {
                            delay(900L)
                            SynopsisEnricher.prefetch(context, deckAhead)
                        }
                        val mixControl: @Composable () -> Unit = {
                            ComfortAdventurePill(
                                palette = palette,
                                adventure = extras.discoveryAdventure,
                                onChange = { v -> extras = extras.copy(discoveryAdventure = v.coerceIn(0f, 1f)) },
                                calmMotion = calmMotion
                            )
                        }
                        val pageCurl = visualTheme.isRoomTheme
                        val liveDna = remember(books, baselineDna) {
                            ReadingDnaEngine.computeDna(books, baselineDna)
                        }
                        val personality = remember(liveDna) { ReadingDnaEngine.derivePersonality(liveDna) }
                        // Shelf order is kept here; the Library tab applies its own curate sort.
                        val wantList = remember(books) {
                            books.filter { it.vibe == ShelfVibe.WANT_TO_READ }
                        }
                        val myTasteVector = remember(tasteProfile, liveDna) { TasteCode.vectorOf(tasteProfile, liveDna) }

                        // Home-screen widget: the current top pick (kept a secret while Blind Date is on).
                        val tonightTop = if (blindDateAll) null else deckRecommendations.firstOrNull()
                        val latestTonight = rememberUpdatedState(tonightTop)
                        LaunchedEffect(tonightTop?.book?.id, tonightTop?.reason) {
                            val t = tonightTop ?: return@LaunchedEffect
                            delay(1200L)
                            LeafwhirlOpening.awaitFinished()
                            TonightWidget.publish(context, t.book.id, t.book.title, t.book.author, t.reason)
                        }
                        val lifecycleOwner = LocalLifecycleOwner.current
                        DisposableEffect(lifecycleOwner) {
                            val observer = LifecycleEventObserver { _, event ->
                                if (event == Lifecycle.Event.ON_STOP) {
                                    latestTonight.value?.let { t ->
                                        TonightWidget.publish(context, t.book.id, t.book.title, t.book.author, t.reason)
                                    }
                                }
                            }
                            lifecycleOwner.lifecycle.addObserver(observer)
                            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                        }

                        // v3.0: ONE brass "Room" sconce in the top bar (painted rooms). Its panel holds Light
                        // (day / night / follow time, with the pull-chain lamp), Glass (the dial) and Room depth.
                        val brassLamp: @Composable () -> Unit = {
                            RoomControlButton(
                                palette = palette,
                                calmMotion = calmMotion,
                                night = roomNight,
                                lighting = roomLighting,
                                onSetLighting = { target -> setRoomLighting(target) },
                                onPullChain = { pullLampChain(lightWash.lampOrigin) },
                                onPositioned = { centre -> lightWash.lampOrigin = centre }
                            )
                        }
                        Column(modifier = Modifier.fillMaxSize()) {
                            StudioTopBar(
                                palette = palette,
                                isUnfolded = isUnfolded,
                                visualTheme = visualTheme,
                                savedCount = wantList.size,
                                calmMotion = calmMotion,
                                statusMessage = statusToast,
                                onClearStatus = { statusToast = "" },
                                onSelectTheme = { chosen -> visualTheme = chosen },
                                onBackups = { backupCenter.openScreen() },
                                roomMenu = ReadingRoomMenu(
                                    blindDateOn = blindDateAll,
                                    onToggleBlindDate = {
                                        toggleBlindDate()
                                        activeTab = 0
                                    },
                                    onYearInBooks = { yearOpen = true },
                                    onBookplates = { platesOpen = true },
                                    onTasteMatch = { tasteMatchOpen = true },
                                    lightingOn = extras.ambientLighting,
                                    onToggleLighting = {
                                        extras = extras.copy(ambientLighting = !extras.ambientLighting)
                                        statusToast = if (extras.ambientLighting) {
                                            "Lighting follows the clock: ${AmbientLight.description(AmbientLight.phaseAt())} right now."
                                        } else {
                                            "Lighting by time of day is off."
                                        }
                                    },
                                    reminderLabel = ReadingReminder.menuLabel(extras),
                                    onReminder = { reminderOpen = true },
                                    onChangeRoom = {
                                        if (!extras.corridorHintSeen) extras = extras.copy(corridorHintSeen = true)
                                        corridorOpen = true
                                    },
                                    isRoom = visualTheme.isRoomTheme,
                                    followTimeOfDay = roomLighting == RoomLighting.AUTO,
                                    onFollowTimeOfDay = {
                                        if (roomLighting == RoomLighting.AUTO) {
                                            statusToast = "The room already follows the time of day: lamps on from 7 pm to 6 am."
                                        } else {
                                            val goingNight = RoomClock.isNightNow()
                                            if (goingNight != roomNight) {
                                                scope.launch {
                                                    lightWash.play(lightWash.lampOrigin, goingNight, calmMotion) {
                                                        extras = extras.copy(roomLighting = RoomLighting.AUTO.name)
                                                    }
                                                }
                                            } else {
                                                extras = extras.copy(roomLighting = RoomLighting.AUTO.name)
                                            }
                                            statusToast = "The room follows the time of day again: lamps on from 7 pm to 6 am."
                                        }
                                    },
                                    festivalsOn = extras.festivalDecorations,
                                    festivalLabel = FestivalCalendar.today()?.label,
                                    onToggleFestivals = {
                                        extras = extras.copy(festivalDecorations = !extras.festivalDecorations)
                                        statusToast = if (extras.festivalDecorations) {
                                            "Festival and season decorations are on."
                                        } else {
                                            "Festival and season decorations are off."
                                        }
                                    },
                                    onMorningEdition = { morningOpen = true },
                                    morningOnOpen = extras.morningEditionOnOpen,
                                    onToggleMorningOnOpen = {
                                        extras = extras.copy(morningEditionOnOpen = !extras.morningEditionOnOpen)
                                        statusToast = if (extras.morningEditionOnOpen) {
                                            "The Morning Edition will greet you on your first visit each day."
                                        } else {
                                            "Leafwhirl will open straight to your library. The Morning Edition stays in this menu."
                                        }
                                    },
                                    onFocusSession = { focusOpen = true },
                                    onAddBooks = { activeTab = AppTabs.ADD_BOOKS },
                                    lockLineOn = extras.lockScreenLine,
                                    onToggleLockLine = { toggleLockScreenLine() },
                                    onAddQuickTile = { addQuickReadTile() },
                                    discoveryAdventure = extras.discoveryAdventure,
                                    onDiscoveryMix = { v -> extras = extras.copy(discoveryAdventure = v.coerceIn(0f, 1f)) },
                                    calmMotionOn = extras.calmMotion,
                                    systemCalm = systemAnimOff,
                                    onToggleCalmMotion = {
                                        extras = extras.copy(calmMotion = !extras.calmMotion)
                                        statusToast = if (extras.calmMotion) {
                                            "Calm motion on: still light, no drifting particles or sway."
                                        } else if (systemAnimOff) {
                                            "Calm motion off here, but Android's animations are off, so the room stays still."
                                        } else {
                                            "Calm motion off: the room comes alive again."
                                        }
                                    },
                                    // v3.6: replay Pip's tour (hints come back on too).
                                    onPipTour = { pipTour.startTour() },
                                    // v3.6.4: Pip's letters and the notes kept from him.
                                    onPipLetters = { pipLetters.lettersOpen = true }
                                ),
                                lamp = if (visualTheme.isRoomTheme) brassLamp else null,
                                compact = shortLandscape
                            )

                            // v3.4: phone held sideways: the tabs move to a slim rail on the left, the page keeps the height.
                            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            if (shortLandscape) {
                                StudioNavRail(
                                    palette = palette,
                                    activeTab = activeTab,
                                    onSelectTab = { activeTab = it },
                                    forYouCount = recommendations.size,
                                    shelfCount = wantList.size,
                                    modifier = Modifier.pipTarget(PipTargets.BAR)
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .nestedScroll(roomScroll.connection)
                            ) {
                                when (activeTab) {
                                    0 -> ForYouRecommendationsTab(
                                        loading = deckLoading,
                                        calmMotion = calmMotion,
                                        palette = palette,
                                        isUnfolded = isUnfolded,
                                        selectedStyles = selectedStyles,
                                        pacingFilter = pacingFilter,
                                        moodFilter = moodFilter,
                                        onSelectPacing = { pacingFilter = it },
                                        onSelectMood = { moodFilter = it },
                                        onToggleStyle = { st ->
                                            selectedStyles = if (st in selectedStyles && selectedStyles.size > 1) {
                                                selectedStyles - st
                                            } else {
                                                selectedStyles + st
                                            }
                                        },
                                        recommendations = deckRecommendations,
                                        allBooks = books,
                                        tasteProfile = tasteProfile,
                                        baselineDna = baselineDna,
                                        pageCurl = pageCurl,
                                        quote = if (!isUnfolded && !quoteHiddenForSession && !moodCheckInVisible) dayQuote else null,
                                        onOpenQuote = { quoteCardOpen = true },
                                        onHideQuote = { quoteHiddenForSession = true },
                                        continueBook = readingBooks.firstOrNull(),
                                        readingPace = readingPace,
                                        onContinueReading = {
                                            deskOpen = true
                                            activeTab = 4
                                        },
                                        blindDateAll = blindDateAll,
                                        onToggleBlindDate = { toggleBlindDate() },
                                        blindDeck = blindDeck,
                                        blindSessionSeed = blindSessionSeed,
                                        unwrappedIds = unwrappedIds,
                                        onUnwrapped = { id ->
                                            if (id !in unwrappedIds) {
                                                unwrappedIds = unwrappedIds + id
                                                extras = extras.copy(blindDatesUnwrapped = extras.blindDatesUnwrapped + 1)
                                            }
                                        },
                                        heartfeltBoost = heartfeltBoost,
                                        onClearHeartfeltBoost = { heartfeltBoost = false },
                                        isRefreshing = isRefreshingDeck,
                                        onPullRefresh = { revealFreshBatch(userAsked = true) },
                                        freshRows = freshRowCards,
                                        mixControl = mixControl,
                                        onWantToRead = { book ->
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            // v3.1: the shown match % is kept for the DNA accuracy card.
                                            val now = System.currentTimeMillis()
                                            val shown = deckRecommendations.firstOrNull { it.book.id == book.id }?.matchPercent ?: -1
                                            books = books.map {
                                                if (it.id == book.id) DnaEvents.saved(it, now, shown) else it
                                            }
                                        },
                                        onNotInterested = { book ->
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            val now = System.currentTimeMillis()
                                            // v3.1: a quick swipe on the cover weighs little; a pass after reading the details weighs more.
                                            val depth = SwipeDwell.depthFor(book.id, now)
                                            val shown = deckRecommendations.firstOrNull { it.book.id == book.id }?.matchPercent ?: -1
                                            books = books.map {
                                                if (it.id == book.id) DnaEvents.skipped(it, now, depth, shown) else it
                                            }
                                        },
                                        onAlreadyRead = { book ->
                                            showAlreadyRead(book)
                                        },
                                        onResetDismissed = {
                                            // Skipped books become visible again, but their skipCount (the learning) is kept.
                                            books = books.map { if (it.isDismissed) it.copy(isDismissed = false) else it }
                                            discoveryCycle += 1
                                        },
                                        onOpenMorning = { morningOpen = true },
                                        onOpenPharmacy = { activeTab = AppTabs.PHARMACY }
                                    )

                                    1 -> ReadingDnaAndPersonalityTab(
                                        palette = palette,
                                        baselineDna = baselineDna,
                                        onChangeBaseline = { updatedBase ->
                                            baselineDna = updatedBase
                                        },
                                        liveDna = liveDna,
                                        personality = personality,
                                        ratedBooks = remember(books) { books.filter { it.vibe != ShelfVibe.UNRATED } },
                                        tasteProfile = tasteProfile,
                                        dnaAccuracy = remember(books) { DnaAccuracy.of(books) },
                                        onToggleFavourite = { fav ->
                                            val pin = !fav.isAllTimeFavourite
                                            books = books.map { if (it.id == fav.id) it.copy(isAllTimeFavourite = pin) else it }
                                            statusToast = if (pin) {
                                                "${fav.title} is pinned as an all-time favourite. It leads your shelf and never fades from your Reading DNA."
                                            } else {
                                                "${fav.title} is no longer pinned. It stays on your shelf."
                                            }
                                        },
                                        onUnmute = { mute ->
                                            tasteOverrides = tasteOverrides.withUnmute(mute.kind, mute.key, mute.evidence)
                                            statusToast = "${mute.label} is back to normal in your deck."
                                        },
                                        onRemute = { mute ->
                                            tasteOverrides = tasteOverrides.withoutUnmute(mute.kind, mute.key)
                                            statusToast = "Back to learning automatically for ${mute.label}."
                                        },
                                        onShareExLibris = {
                                            val cardPalette = palette
                                            val cardPersonality = personality
                                            val cardDna = liveDna
                                            scope.launch {
                                                if (!shareExLibrisCardBitmap(context, cardPalette, cardPersonality, cardDna)) {
                                                    statusToast = "Couldn't create the Reading DNA card on this device."
                                                }
                                            }
                                        },
                                        onSaveBackup = { backupCenter.quickSave() },
                                        onGoToRecommendations = { activeTab = 0 },
                                        v25Content = {
                                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                                ReadingSkyCard(
                                                    palette = palette,
                                                    books = books,
                                                    calmMotion = calmMotion,
                                                    onShareFailed = {
                                                        statusToast = "Couldn't create the reading sky image on this device."
                                                    }
                                                )
                                                YearInBooksEntryCard(palette = palette, stats = yearStats, onOpen = { yearOpen = true })
                                                BookplatesEntryCard(palette = palette, earned = extras.bookplates.size, onOpen = { platesOpen = true })
                                                TasteMatchEntryCard(palette = palette, friendsSaved = extras.friends.size, onOpen = { tasteMatchOpen = true })
                                            }
                                        }
                                    )

                                    2 -> MatchmakerTab(
                                        freshIds = freshDeck.map { it.id },
                                        onFindMore = { g, p, asked -> revealFreshBatch(userAsked = asked, styleHint = g, paceHint = p) },
                                        finding = supplyBusy,
                                        mixControl = mixControl,
                                        calmMotion = calmMotion,
                                        palette = palette,
                                        isUnfolded = isUnfolded,
                                        pageCurl = pageCurl,
                                        books = books,
                                        tasteProfile = tasteProfile,
                                        onWantToRead = { book ->
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            val now = System.currentTimeMillis()
                                            books = books.map {
                                                if (it.id == book.id) DnaEvents.saved(it, now, -1) else it
                                            }
                                        },
                                        onNotInterested = { book ->
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            val now = System.currentTimeMillis()
                                            val depth = SwipeDwell.depthFor(book.id, now)
                                            books = books.map {
                                                if (it.id == book.id) DnaEvents.skipped(it, now, depth, -1) else it
                                            }
                                        },
                                        onAlreadyRead = { book ->
                                            showAlreadyRead(book)
                                        }
                                    )

                                    3 -> Column(modifier = Modifier.fillMaxSize()) {
                                        // v3.0: Add Books has no tab now; it opens from the Bookshelf "+" and the menu.
                                        AddBooksTopBar(palette = palette, onDone = { activeTab = AppTabs.BOOKSHELF })
                                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                            PostCalibrationSearchAndAddTab(
                                                palette = palette,
                                                existingBooks = books,
                                                defaultStyle = selectedStyles.firstOrNull() ?: BookThemeStyle.FICTION_MAGIC,
                                                onImportCsvOrList = {
                                                    bulkLibraryImportLauncher.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain", "text/html", "*/*"))
                                                },
                                                onAddAndRateBook = { newBook, vibe, dnfPct ->
                                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    // v3.5.2: the same id first (never two books with one id), then the same title.
                                                    val existingIdx = books.indexOfFirst { it.id == newBook.id }
                                                        .takeIf { it >= 0 }
                                                        ?: books.indexOfFirst { it.title.equals(newBook.title, ignoreCase = true) }
                                                    books = if (existingIdx >= 0) {
                                                        books.mapIndexed { idx, b ->
                                                            if (idx == existingIdx) {
                                                                b.copy(
                                                                    vibe = vibe,
                                                                    dnfPercent = dnfPct,
                                                                    isDismissed = false,
                                                                    finishedAt = readDateFor(vibe, b.finishedAt, System.currentTimeMillis()),
                                                                    ratedAt = System.currentTimeMillis()
                                                                )
                                                            } else {
                                                                b
                                                            }
                                                        }
                                                    } else {
                                                        listOf(
                                                            newBook.copy(
                                                                vibe = vibe,
                                                                dnfPercent = dnfPct,
                                                                isUserAdded = true,
                                                                finishedAt = readDateFor(vibe, newBook.finishedAt, System.currentTimeMillis()),
                                                                ratedAt = System.currentTimeMillis()
                                                            )
                                                        ) + books
                                                    }
                                                    statusToast = "Added ${newBook.title} — Reading DNA updated!"
                                                }
                                            )
                                        }
                                    }

                                    4 -> Column(modifier = Modifier.fillMaxSize()) {
                                        // v3.0: Add Books left the bottom bar; its "+" sits here beside the keepsakes.
                                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                                            ShelfKeepsakesStrip(
                                                palette = palette,
                                                year = yearStats.year,
                                                platesEarned = extras.bookplates.size,
                                                onOpenYear = { yearOpen = true },
                                                onOpenPlates = { platesOpen = true },
                                                modifier = Modifier.weight(1f)
                                            )
                                            AddBooksChip(
                                                palette = palette,
                                                onClick = { activeTab = AppTabs.ADD_BOOKS },
                                                modifier = Modifier.padding(end = 14.dp)
                                            )
                                        }
                                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                            WantToReadShelfTab(
                                                palette = palette,
                                                visualTheme = visualTheme,
                                                isUnfolded = isUnfolded,
                                                wantBooks = wantList,
                                                liveDna = liveDna,
                                                curate = libraryCurate,
                                                onTogglePinPriority = { id ->
                                                    books = books.map {
                                                        if (it.id == id) it.copy(isPinnedPriority = !it.isPinnedPriority) else it
                                                    }
                                                },
                                                onMarkFinishedAndRate = { book ->
                                                    showFinishedWant(book)
                                                },
                                                onRemoveFromWant = { id ->
                                                    books = books.map {
                                                        if (it.id == id) {
                                                            it.copy(vibe = ShelfVibe.UNRATED, completed = false, isPinnedPriority = false, readingStartedAt = 0L)
                                                        } else {
                                                            it
                                                        }
                                                    }
                                                },
                                                onOpenInPlayBooks = { book -> openInGooglePlayBooks(context, book) },
                                                readingPace = readingPace,
                                                readDays = readDays,
                                                deskOpen = deskOpen && readingBooks.isNotEmpty(),
                                                onSetDeskOpen = { open -> deskOpen = open },
                                                onStartReading = { id ->
                                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    val now = System.currentTimeMillis()
                                                    updateBook(id) { ReadingDeskLogic.startReading(it, now) }
                                                    statusToast = "On your desk. Update your page as you read — your pace and streak build from there."
                                                },
                                                onStopReading = { id ->
                                                    updateBook(id) { ReadingDeskLogic.stopReading(it) }
                                                    statusToast = "Back on the shelf — your bookmark is kept."
                                                },
                                                onUpdatePage = { id, page ->
                                                    val now = System.currentTimeMillis()
                                                    updateBook(id) { ReadingDeskLogic.applyPage(it, page, now) }
                                                },
                                                onSaveHighlight = { id, highlight ->
                                                    updateBook(id) { b ->
                                                        val exists = b.highlights.any { it.id == highlight.id }
                                                        b.copy(
                                                            highlights = if (exists) {
                                                                b.highlights.map { if (it.id == highlight.id) highlight else it }
                                                            } else {
                                                                b.highlights + highlight
                                                            }
                                                        )
                                                    }
                                                },
                                                onDeleteHighlight = { id, highlightId ->
                                                    updateBook(id) { b -> b.copy(highlights = b.highlights.filterNot { it.id == highlightId }) }
                                                }
                                            )
                                        }
                                    }

                                    // v3.0: the Book Pharmacy, the hero feature, has its own tab (PharmacyHome.kt).
                                    AppTabs.PHARMACY -> PharmacyTabScreen(
                                        palette = palette,
                                        onReadingLogged = { words, millis -> learnReadingSpeed(words, millis) },
                                        onSaveForLater = { title, author -> saveForLater(title, author) },
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }

                                // v2.6 one-time hint: the new rooms and where to find them.
                                androidx.compose.animation.AnimatedVisibility(
                                    visible = !extras.corridorHintSeen && !corridorOpen && pipQuiet,
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    enter = slideInVertically(
                                        animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
                                        initialOffsetY = { -it / 2 }
                                    ) + fadeIn(tween(320)),
                                    exit = slideOutVertically(animationSpec = tween(220), targetOffsetY = { -it / 2 }) + fadeOut(tween(200))
                                ) {
                                    CorridorHintBanner(
                                        palette = palette,
                                        onOpen = {
                                            extras = extras.copy(corridorHintSeen = true)
                                            corridorOpen = true
                                        },
                                        onDismiss = { extras = extras.copy(corridorHintSeen = true) }
                                    )
                                }

                                androidx.compose.animation.AnimatedVisibility(
                                    visible = moodCheckInVisible && pipQuiet,
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    enter = slideInVertically(
                                        animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
                                        initialOffsetY = { it / 2 }
                                    ) + fadeIn(tween(260)),
                                    exit = slideOutVertically(animationSpec = tween(220), targetOffsetY = { it / 2 }) + fadeOut(tween(200))
                                ) {
                                    MoodCheckInCard(
                                        palette = palette,
                                        onPick = { mood -> applyCheckIn(mood) },
                                        onNotNow = { moodCheckInVisible = false }
                                    )
                                }

                                // v3.1 Easter eggs on the shelf edge: the Bunniwell bunny and the midnight owl (RoomEggs.kt).
                                RoomShelfEggs(
                                    palette = palette,
                                    calmMotion = calmMotion,
                                    visible = activeTab == AppTabs.FOR_YOU && !roomCovered && !openingActive,
                                    onReadingLogged = { words, millis -> learnReadingSpeed(words, millis) },
                                    modifier = Modifier.align(Alignment.BottomStart)
                                )

                                // v3.6: Pip's one-time hint the first time the Pharmacy, Matchmaker or Reading DNA opens.
                                PipHintLayer(
                                    id = PipHints.forTab(activeTab),
                                    ready = !pipCovered && !morningOpen && !openingActive && !(moodCheckInVisible && pipQuiet)
                                )
                            }
                            }

                            if (!shortLandscape) StudioBottomBar(
                                palette = palette,
                                isUnfolded = isUnfolded,
                                activeTab = activeTab,
                                onSelectTab = { activeTab = it },
                                forYouCount = recommendations.size,
                                shelfCount = wantList.size,
                                visualTheme = visualTheme,
                                quote = if (quoteInMasthead) null else dayQuote,
                                onOpenQuote = { quoteCardOpen = true }
                            )
                        }

                        if (tasteMatchOpen) {
                            TasteMatchDialog(
                                palette = palette,
                                myVector = myTasteVector,
                                friends = extras.friends,
                                recommendations = deckRecommendations,
                                books = books,
                                onSaveFriend = { friend -> extras = extras.withFriend(friend) },
                                onRemoveFriend = { code -> extras = extras.withoutFriend(code) },
                                onDismiss = { tasteMatchOpen = false },
                                learningNote = TasteEngine.confidenceNote(tasteProfile)
                            )
                        }
                    }
                }

                // Time-of-day lighting: drawn over the room, never takes a touch.
                AmbientLightingOverlay(enabled = extras.ambientLighting, palette = palette, roomLit = visualTheme.isRoomTheme)
                // Festival ornaments that keep to the very edges (fairy lights, diyas, frost).
                SeasonalDecorations(decor = seasonDecor, front = true, calmMotion = calmMotion, clock = lifeClock)
                // Swipe landings fly above the room (covers to the Bookshelf tab, passed books drift away).
                SwipeLandingOverlay(state = swipeLanding, palette = palette)
            }
            // The lamp's wash of light, spreading over the whole screen while the room changes.
            LightWashOverlay(state = lightWash)
            // v3.2 Room View: input shield, double-tap / Back to return, and the first-time hint.
            RoomTourOverlay(tour = roomTour)
        }

        // v3.2: the "Lamp-lit aisle" opening (LeafwhirlOpening.kt) over everything in this window, cold start only.
        if (openingActive) {
            LeafwhirlOpeningOverlay(calmMotion = calmMotion, onFinished = { openingActive = false })
        }

        // v3.6 Pip's welcome question and tour (PipTour.kt), over the whole window once the opening has gone.
        PipTourHost(
            state = pipTour,
            palette = palette,
            calmMotion = calmMotion,
            // v3.6.4: a first-run "Restore your latest backup?" (and any backup card) comes before Pip's question.
            blocked = openingActive || pipCovered || backupCenter.holdsPip,
            // v3.6.6 Pip's room step: each tapped room is switched to at once, behind Pip (a live preview).
            currentTheme = visualTheme,
            onPreviewRoom = { chosen -> visualTheme = chosen },
            onShowForYou = { activeTab = AppTabs.FOR_YOU }
        )

        if (yearOpen) {
            YearInBooksDialog(palette = palette, stats = yearStats, onDismiss = { yearOpen = false })
        }

        // v3.6.4 Settings › Backup & restore, the one restore confirm card and the first-run offer (BackupScreen.kt).
        BackupHost(center = backupCenter, palette = palette, ready = !openingActive)

        if (corridorOpen) {
            CorridorDialog(
                current = visualTheme,
                night = roomNight,
                palette = palette,
                calmMotion = calmMotion,
                onChoose = { chosen -> visualTheme = chosen },
                onDismiss = { corridorOpen = false }
            )
        }

        if (platesOpen) {
            BookplateCollectionDialog(palette = palette, earned = extras.bookplates, onDismiss = { platesOpen = false })
        }

        if (reminderOpen) {
            ReadingReminderDialog(
                palette = palette,
                settings = DailyNotifySettings.of(extras),
                onSave = { chosen ->
                    extras = chosen.applyTo(extras)
                    reminderOpen = false
                    val morning = ReadingReminder.timeLabel(chosen.morningHour, chosen.morningMinute)
                    val evening = ReadingReminder.timeLabel(chosen.eveningHour, chosen.eveningMinute)
                    statusToast = when {
                        chosen.morningOn && chosen.eveningOn -> "Morning Edition around $morning, evening nudge around $evening."
                        chosen.morningOn -> "Your Morning Edition will arrive around $morning each day."
                        chosen.eveningOn -> "A gentle evening nudge will arrive around $evening each day."
                        // v3.6.4: Pip's monthly letter has its own switch in the same window.
                        PipLetters.notifyOn(context) -> "Daily notifications are off. Pip's monthly letter stays on."
                        else -> "Daily notifications are off."
                    }
                },
                onDismiss = { reminderOpen = false }
            )
        }

        // v2.8.1: earned bookplates are revealed one queued reveal at a time, when nothing else is open.
        val revealBatch = extras.plateLedger.revealQueue.firstOrNull()
        if (revealBatch != null && plateRevealsReady > 0 && !corridorOpen && !yearOpen && !platesOpen && !tasteMatchOpen && !reminderOpen &&
            alreadyReadDialogBook == null && finishedWantBookPrompt == null && !quoteCardOpen &&
            !morningOpen && !focusOpen && !quickReadOpen && !openingActive && pipQuiet && !pipLetters.covering
        ) {
            BookplateEnvelopeReveal(
                palette = palette,
                ids = revealBatch,
                earned = extras.bookplates,
                calmMotion = calmMotion,
                onDismiss = {
                    extras = extras.copy(plateLedger = extras.plateLedger.poppedReveal())
                    plateRevealsReady = (plateRevealsReady - 1).coerceAtLeast(0)
                },
                onViewCollection = {
                    extras = extras.copy(plateLedger = extras.plateLedger.poppedReveal())
                    plateRevealsReady = (plateRevealsReady - 1).coerceAtLeast(0)
                    platesOpen = true
                }
            )
        }

        alreadyReadDialogBook?.let { target ->
            RateBookVibeDialog(
                palette = palette,
                headline = "Already Read / Tried: ${target.title}",
                subtitle = "How was it? This immediately updates your Reading DNA & suggestions:",
                book = target,
                onDismiss = { showAlreadyRead(null) },
                onSelectVibe = { chosenVibe, dnfPct ->
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    val now = System.currentTimeMillis()
                    books = books.map {
                        if (it.id == target.id) {
                            it.copy(
                                vibe = chosenVibe,
                                dnfPercent = dnfPct,
                                isDismissed = false,
                                finishedAt = readDateFor(chosenVibe, it.finishedAt, now),
                                ratedAt = now
                            )
                        } else {
                            it
                        }
                    }
                    statusToast = "Reading DNA updated from ${target.title}!"
                    showAlreadyRead(null)
                }
            )
        }

        finishedWantBookPrompt?.let { target ->
            RateBookVibeDialog(
                palette = palette,
                headline = "Finished ${target.title}!",
                subtitle = "Rate how it felt so your Reading DNA evolves with every finished book:",
                book = target,
                onDismiss = { showFinishedWant(null) },
                onSelectVibe = { chosenVibe, dnfPct ->
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    books = books.map {
                        if (it.id == target.id) {
                            val done = chosenVibe != ShelfVibe.DNF
                            it.copy(
                                vibe = chosenVibe,
                                dnfPercent = dnfPct,
                                completed = done,
                                currentPage = if (done && it.pages > 0) it.pages else it.currentPage,
                                readingStartedAt = 0L,
                                finishedAt = if (done) System.currentTimeMillis() else it.finishedAt,
                                ratedAt = System.currentTimeMillis()
                            )
                        } else {
                            it
                        }
                    }
                    statusToast = "Updated shelf & Reading DNA!"
                    showFinishedWant(null)
                }
            )
        }

        val cardQuote = dayQuote
        if (quoteCardOpen && cardQuote != null) {
            QuoteCardDialog(
                quote = cardQuote,
                palette = palette,
                onDismiss = { quoteCardOpen = false }
            )
        }

        // v2.7 Morning Edition: the day's front page, over the room.
        if (morningOpen && !openingActive && pipQuiet && !pipLetters.covering) {
            MorningEditionDialog(
                palette = palette,
                calmMotion = calmMotion,
                quote = dayQuote,
                speedLine = ReadingSpeed.speedLine(extras),
                onReadingLogged = { words, millis -> learnReadingSpeed(words, millis) },
                onSaveForLater = { title, author -> saveForLater(title, author) },
                onStartFocus = {
                    morningOpen = false
                    focusOpen = true
                },
                onSchedule = { scheduleReadingTime() },
                onDismiss = { morningOpen = false },
                onOpenPharmacy = {
                    morningOpen = false
                    activeTab = AppTabs.PHARMACY
                }
            )
        }

        if (focusOpen) {
            FocusSessionDialog(
                palette = palette,
                calmMotion = calmMotion,
                bookTitle = readingBooks.firstOrNull()?.title,
                dndAsked = extras.dndAccessAsked,
                onDndAsked = { if (!extras.dndAccessAsked) extras = extras.copy(dndAccessAsked = true) },
                onSave = { minutes, pages ->
                    focusOpen = false
                    logFocusSession(minutes, pages)
                },
                onDismiss = { focusOpen = false }
            )
        }

        // v2.7 Scroll Swap: the Quick Settings tile's three-minute passage.
        if (quickReadOpen) {
            QuickReadDialog(
                palette = palette,
                onReadingLogged = { words, millis -> learnReadingSpeed(words, millis) },
                onDismiss = { quickReadOpen = false }
            )
        }

        // v3.6.4: Pip's monthly letter / a note coming back (PipLetter.kt), only once nothing else is up: after the
        // opening, Pip's question and tour (and the first-run offers before it), the mood check-in, the Morning
        // Edition, a bookplate reveal, any hint or window. Also hosts Settings › Pip's letters.
        PipLetterHost(
            state = pipLetters,
            palette = palette,
            calmMotion = calmMotion,
            books = books,
            ready = phase == AppPhase.MAIN_STUDIO && !openingActive && pipQuiet && !pipTour.coversApp &&
                pipTour.activeHint == null && !pipCovered && !morningOpen && !moodCheckInVisible && !backupCenter.holdsPip &&
                !(extras.plateLedger.revealQueue.isNotEmpty() && plateRevealsReady > 0)
        )
    }
    }
}

@Composable
fun StudioTopBar(
    palette: ThemePalette,
    isUnfolded: Boolean,
    visualTheme: AppVisualTheme,
    savedCount: Int,
    statusMessage: String,
    onClearStatus: () -> Unit,
    onSelectTheme: (AppVisualTheme) -> Unit,
    onBackups: () -> Unit,
    roomMenu: ReadingRoomMenu? = null,
    lamp: (@Composable () -> Unit)? = null,
    calmMotion: Boolean = false,
    // v3.4: phone held sideways: one slim line (no strap line), so the page keeps its height.
    compact: Boolean = false
) {
    // v3.0 Easter egg: five taps (or a long press) on the wordmark, or the menu signature, open the ex-libris.
    var signatureOpen by remember { mutableStateOf(false) }
    if (signatureOpen) {
        DesignerSignatureMoment(palette = palette, calmMotion = calmMotion, onDismiss = { signatureOpen = false })
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = 18.dp,
                    end = 14.dp,
                    top = if (compact) 5.dp else 14.dp,
                    bottom = if (compact) 5.dp else 12.dp
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                PageSwipeWordmark(
                    palette = palette,
                    fontSize = if (compact) 22.sp else if (isUnfolded) 26.sp else 24.sp,
                    onSecret = { signatureOpen = true }
                )
                if (!compact) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "YOUR PERSONAL READING ROOM",
                        fontSize = 9.sp,
                        letterSpacing = 2.sp,
                        color = palette.accentGold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (isUnfolded) {
                Column(
                    modifier = Modifier.weight(1.4f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        "The next chapter is yours.",
                        fontFamily = FontFamily.Serif,
                        fontSize = if (compact) 17.sp else 21.sp,
                        color = palette.primaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!compact) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "DISCOVER / COLLECT / GET LOST",
                            fontSize = 9.sp,
                            letterSpacing = 2.sp,
                            color = palette.accentGold,
                            maxLines = 1
                        )
                    }
                }
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                    TopBarActions(
                        palette = palette,
                        visualTheme = visualTheme,
                        savedCount = savedCount,
                        onSelectTheme = onSelectTheme,
                        onBackups = onBackups,
                        roomMenu = roomMenu,
                        lamp = lamp,
                        onSignature = { signatureOpen = true }
                    )
                }
            } else {
                TopBarActions(
                    palette = palette,
                    visualTheme = visualTheme,
                    savedCount = savedCount,
                    onSelectTheme = onSelectTheme,
                    onBackups = onBackups,
                    roomMenu = roomMenu,
                    lamp = lamp,
                    onSignature = { signatureOpen = true }
                )
            }
        }

        HorizontalDivider(color = palette.hairline(0.22f))

        if (statusMessage.isNotBlank()) {
            BannerSurface(
                palette = palette,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, top = 8.dp)
            ) {
                Row(
                    modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(palette.accentGold)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        statusMessage,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = palette.primaryText,
                        modifier = Modifier.weight(1f),
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                    TextButton(onClick = onClearStatus) {
                        Text("OK", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = palette.accentGold)
                    }
                }
            }
        }
    }
}

/** v2.5 entries in the top menu: the reading-room extras and comfort settings. */
class ReadingRoomMenu(
    val blindDateOn: Boolean,
    val onToggleBlindDate: () -> Unit,
    val onYearInBooks: () -> Unit,
    val onBookplates: () -> Unit,
    val onTasteMatch: () -> Unit,
    val lightingOn: Boolean,
    val onToggleLighting: () -> Unit,
    val reminderLabel: String,
    val onReminder: () -> Unit,
    // v2.6 rooms
    val onChangeRoom: (() -> Unit)? = null,
    val isRoom: Boolean = false,
    val followTimeOfDay: Boolean = true,
    val onFollowTimeOfDay: () -> Unit = {},
    val festivalsOn: Boolean = true,
    val festivalLabel: String? = null,
    val onToggleFestivals: () -> Unit = {},
    val calmMotionOn: Boolean = false,
    val systemCalm: Boolean = false,
    val onToggleCalmMotion: () -> Unit = {},
    // v2.7 Morning Edition
    val onMorningEdition: (() -> Unit)? = null,
    val morningOnOpen: Boolean = true,
    val onToggleMorningOnOpen: () -> Unit = {},
    val onFocusSession: () -> Unit = {},
    val lockLineOn: Boolean = false,
    val onToggleLockLine: () -> Unit = {},
    val onAddQuickTile: () -> Unit = {},
    // v2.8.2 discovery mix (Comfort ↔ Adventure)
    val discoveryAdventure: Float = 0.3f,
    val onDiscoveryMix: ((Float) -> Unit)? = null,
    // v3.0: Add Books left the bottom bar; it is also here in the menu.
    val onAddBooks: (() -> Unit)? = null,
    // v3.6: "Take the tour with Pip" (PipTour.kt).
    val onPipTour: (() -> Unit)? = null,
    // v3.6.4: "Pip's letters" (PipLetter.kt).
    val onPipLetters: (() -> Unit)? = null
)

@Composable
private fun TopBarActions(
    palette: ThemePalette,
    visualTheme: AppVisualTheme,
    savedCount: Int,
    onSelectTheme: (AppVisualTheme) -> Unit,
    onBackups: () -> Unit,
    roomMenu: ReadingRoomMenu? = null,
    lamp: (@Composable () -> Unit)? = null,
    onSignature: () -> Unit = {}
) {
    var menuOpen by remember { mutableStateOf(false) }
    // v3.0: every top-bar item shares one vertical centre. v3.6.4: the bar is 48dp (TopBarTouchSize) so the 42dp
    // circles get 48dp touch targets.
    Row(modifier = Modifier.height(TopBarTouchSize), verticalAlignment = Alignment.CenterVertically) {
        if (lamp != null) {
            lamp()
            Spacer(Modifier.width(10.dp))
        }
        Box(modifier = Modifier.height(TopBarButtonSize), contentAlignment = Alignment.Center) {
            Text("Saved $savedCount", fontSize = 12.sp, color = palette.secondaryText, maxLines = 1)
        }
        Spacer(Modifier.width(10.dp))
        Box {
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .pipTarget(PipTargets.SETTINGS)
                    .size(TopBarButtonSize)
                    .clip(CircleShape)
                    .background(palette.cardSurface)
                    .border(1.dp, palette.accentGold.copy(alpha = 0.75f), CircleShape)
                    .clickable(role = Role.Button, onClickLabel = "Open settings menu") { menuOpen = true },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.Tune,
                    contentDescription = "Settings: theme and backup",
                    tint = palette.accentGold,
                    modifier = Modifier.size(20.dp)
                )
            }

            // v2.7.1: the menu grew long; cap its height so it always scrolls fully, and the last
            // items (Backups) stay reachable above the navigation bar.
            val menuMaxHeight = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp - 190).coerceAtLeast(260).dp
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                modifier = Modifier
                    .widthIn(min = 236.dp)
                    .heightIn(max = menuMaxHeight)
            ) {
                val rm = roomMenu
                val changeRoom = rm?.onChangeRoom
                SectionLabel(
                    if (changeRoom != null) "Room" else "Theme",
                    palette,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 4.dp)
                )
                if (rm != null && changeRoom != null) {
                    // v2.6: every theme is a door in the Corridor.
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text("Change room", fontSize = 14.sp, color = palette.primaryText, fontWeight = FontWeight.SemiBold)
                                Text(visualTheme.label, fontSize = 12.sp, color = palette.secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        },
                        onClick = {
                            menuOpen = false
                            changeRoom()
                        },
                        leadingIcon = { ThemeDot(visualTheme) },
                        trailingIcon = { Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = palette.accentGold) }
                    )
                    if (rm.isRoom) {
                        DropdownMenuItem(
                            text = { Text("Follow time of day", fontSize = 14.sp, color = palette.primaryText) },
                            onClick = {
                                menuOpen = false
                                rm.onFollowTimeOfDay()
                            },
                            leadingIcon = { Icon(Icons.Rounded.WbSunny, contentDescription = null, tint = palette.accentGold) },
                            trailingIcon = {
                                if (rm.followTimeOfDay) Icon(Icons.Rounded.Check, contentDescription = "On", tint = palette.accentGold)
                            }
                        )
                        // v2.8.2: room depth (tilt / scroll parallax) and reading glass.
                        RoomFeelMenuSliders(palette)
                    }
                }
                if (changeRoom == null) selectableVisualThemesFor(rememberSecretRoomFound()).forEach { theme ->
                    val isCurrent = theme == visualTheme
                    DropdownMenuItem(
                        text = {
                            Text(
                                theme.label,
                                fontSize = 14.sp,
                                color = palette.primaryText,
                                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal
                            )
                        },
                        onClick = {
                            onSelectTheme(theme)
                            menuOpen = false
                        },
                        leadingIcon = { ThemeDot(theme) },
                        trailingIcon = {
                            if (isCurrent) {
                                Icon(Icons.Rounded.Check, contentDescription = "Current theme", tint = palette.accentGold)
                            }
                        }
                    )
                }

                HorizontalDivider(
                    color = palette.hairline(0.25f),
                    modifier = Modifier.padding(vertical = 4.dp)
                )

                val openMorning = roomMenu?.onMorningEdition
                if (roomMenu != null && openMorning != null) {
                    // v2.7: the daily habit, in one place.
                    SectionLabel(
                        "Morning Edition",
                        palette,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 4.dp)
                    )
                    DropdownMenuItem(
                        text = { Text("Morning Edition", fontSize = 14.sp, color = palette.primaryText, fontWeight = FontWeight.SemiBold) },
                        onClick = {
                            menuOpen = false
                            openMorning()
                        },
                        leadingIcon = { Icon(Icons.Rounded.LocalCafe, contentDescription = null, tint = palette.accentGold) },
                        trailingIcon = { Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = palette.accentGold) }
                    )
                    DropdownMenuItem(
                        text = { Text("Open with the Morning Edition", fontSize = 14.sp, color = palette.primaryText) },
                        onClick = {
                            menuOpen = false
                            roomMenu.onToggleMorningOnOpen()
                        },
                        leadingIcon = { Icon(Icons.Rounded.WbSunny, contentDescription = null, tint = palette.accentGold) },
                        trailingIcon = {
                            if (roomMenu.morningOnOpen) Icon(Icons.Rounded.Check, contentDescription = "On", tint = palette.accentGold)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Focus session", fontSize = 14.sp, color = palette.primaryText) },
                        onClick = {
                            menuOpen = false
                            roomMenu.onFocusSession()
                        },
                        leadingIcon = { Icon(Icons.Rounded.LocalLibrary, contentDescription = null, tint = palette.accentGold) }
                    )
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text("Lock Screen Line", fontSize = 14.sp, color = palette.primaryText)
                                Text(
                                    "Today's quote on your lock screen, in your room's colours",
                                    fontSize = 11.sp,
                                    lineHeight = 14.sp,
                                    color = palette.secondaryText
                                )
                            }
                        },
                        onClick = {
                            menuOpen = false
                            roomMenu.onToggleLockLine()
                        },
                        leadingIcon = { Icon(Icons.Rounded.Bookmark, contentDescription = null, tint = palette.accentGold) },
                        trailingIcon = {
                            if (roomMenu.lockLineOn) Icon(Icons.Rounded.Check, contentDescription = "On", tint = palette.accentGold)
                        }
                    )
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text("Add '3 min read' to quick settings", fontSize = 14.sp, color = palette.primaryText)
                                Text(
                                    "One tap from the top of your phone to a short passage",
                                    fontSize = 11.sp,
                                    lineHeight = 14.sp,
                                    color = palette.secondaryText
                                )
                            }
                        },
                        onClick = {
                            menuOpen = false
                            roomMenu.onAddQuickTile()
                        },
                        leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null, tint = palette.accentGold) }
                    )
                    HorizontalDivider(
                        color = palette.hairline(0.25f),
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }

                if (roomMenu != null) {
                    SectionLabel(
                        "Your reading room",
                        palette,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 4.dp)
                    )
                    val addBooks = roomMenu.onAddBooks
                    if (addBooks != null) {
                        DropdownMenuItem(
                            text = { Text("Add books", fontSize = 14.sp, color = palette.primaryText, fontWeight = FontWeight.SemiBold) },
                            onClick = {
                                menuOpen = false
                                addBooks()
                            },
                            leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null, tint = palette.accentGold) },
                            trailingIcon = { Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = palette.accentGold) }
                        )
                    }
                    DropdownMenuItem(
                        text = {
                            Text(
                                if (roomMenu.blindDateOn) "Blind Date with a Book · on" else "Blind Date with a Book",
                                fontSize = 14.sp,
                                color = palette.primaryText
                            )
                        },
                        onClick = {
                            menuOpen = false
                            roomMenu.onToggleBlindDate()
                        },
                        leadingIcon = { Icon(Icons.Rounded.CardGiftcard, contentDescription = null, tint = palette.accentGold) },
                        trailingIcon = {
                            if (roomMenu.blindDateOn) Icon(Icons.Rounded.Check, contentDescription = "On", tint = palette.accentGold)
                        }
                    )
                    val onMix = roomMenu.onDiscoveryMix
                    if (onMix != null) {
                        DiscoveryMixMenuBlock(palette = palette, adventure = roomMenu.discoveryAdventure, onChange = onMix)
                    }
                    DropdownMenuItem(
                        text = { Text("Year in Books", fontSize = 14.sp, color = palette.primaryText) },
                        onClick = {
                            menuOpen = false
                            roomMenu.onYearInBooks()
                        },
                        leadingIcon = { Icon(Icons.Outlined.AutoStories, contentDescription = null, tint = palette.accentGold) }
                    )
                    DropdownMenuItem(
                        text = { Text("Leafwhirl bookplates", fontSize = 14.sp, color = palette.primaryText) },
                        onClick = {
                            menuOpen = false
                            roomMenu.onBookplates()
                        },
                        leadingIcon = { Icon(Icons.Rounded.EmojiEvents, contentDescription = null, tint = palette.accentGold) }
                    )
                    DropdownMenuItem(
                        text = { Text("Taste match with a friend", fontSize = 14.sp, color = palette.primaryText) },
                        onClick = {
                            menuOpen = false
                            roomMenu.onTasteMatch()
                        },
                        leadingIcon = { Icon(Icons.Rounded.People, contentDescription = null, tint = palette.accentGold) }
                    )
                    DropdownMenuItem(
                        text = { Text("Lighting by time of day", fontSize = 14.sp, color = palette.primaryText) },
                        onClick = {
                            menuOpen = false
                            roomMenu.onToggleLighting()
                        },
                        leadingIcon = { Icon(Icons.Rounded.WbSunny, contentDescription = null, tint = palette.accentGold) },
                        trailingIcon = {
                            if (roomMenu.lightingOn) Icon(Icons.Rounded.Check, contentDescription = "On", tint = palette.accentGold)
                        }
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                "Daily notifications · ${roomMenu.reminderLabel}",
                                fontSize = 14.sp,
                                color = palette.primaryText
                            )
                        },
                        onClick = {
                            menuOpen = false
                            roomMenu.onReminder()
                        },
                        leadingIcon = { Icon(Icons.Rounded.Notifications, contentDescription = null, tint = palette.accentGold) }
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                if (roomMenu.festivalLabel != null) "Festival decorations · ${roomMenu.festivalLabel}" else "Festival decorations",
                                fontSize = 14.sp,
                                color = palette.primaryText
                            )
                        },
                        onClick = {
                            menuOpen = false
                            roomMenu.onToggleFestivals()
                        },
                        leadingIcon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = palette.accentGold) },
                        trailingIcon = {
                            if (roomMenu.festivalsOn) Icon(Icons.Rounded.Check, contentDescription = "On", tint = palette.accentGold)
                        }
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                if (roomMenu.systemCalm && !roomMenu.calmMotionOn) "Calm motion · Android animations off" else "Calm motion",
                                fontSize = 14.sp,
                                color = palette.primaryText
                            )
                        },
                        onClick = {
                            menuOpen = false
                            roomMenu.onToggleCalmMotion()
                        },
                        leadingIcon = { Icon(Icons.Rounded.HourglassBottom, contentDescription = null, tint = palette.accentGold) },
                        trailingIcon = {
                            if (roomMenu.calmMotionOn) Icon(Icons.Rounded.Check, contentDescription = "On", tint = palette.accentGold)
                        }
                    )
                    // v3.6: Pip's tour, any time (PipTour.kt).
                    val pipTourStart = roomMenu.onPipTour
                    if (pipTourStart != null) {
                        DropdownMenuItem(
                            text = { Text("Take the tour with Pip", fontSize = 14.sp, color = palette.primaryText) },
                            onClick = {
                                menuOpen = false
                                pipTourStart()
                            },
                            leadingIcon = { PipMenuIcon() }
                        )
                    }
                    // v3.6.4: Pip's monthly letters and "Notes from you" (PipLetter.kt).
                    val pipLettersOpen = roomMenu.onPipLetters
                    if (pipLettersOpen != null) {
                        DropdownMenuItem(
                            text = { Text("Pip's letters", fontSize = 14.sp, color = palette.primaryText) },
                            onClick = {
                                menuOpen = false
                                pipLettersOpen()
                            },
                            leadingIcon = { PipLetterMenuIcon(tint = palette.accentGold) }
                        )
                    }
                    HorizontalDivider(
                        color = palette.hairline(0.25f),
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }

                // v3.6.4: every backup action lives in one "Backup & restore" screen (BackupScreen.kt).
                DropdownMenuItem(
                    text = { Text("Backup & restore", fontSize = 14.sp, color = palette.primaryText) },
                    onClick = {
                        menuOpen = false
                        onBackups()
                    },
                    leadingIcon = {
                        Icon(Icons.Rounded.SaveAlt, contentDescription = null, tint = palette.accentGold)
                    }
                )
                // v2.9.0 Play Store: the privacy policy link Google Play requires inside the app (PrivacyLink.kt).
                PrivacyPolicyMenuItem(palette = palette, onOpened = { menuOpen = false })
                // v3.0: the designer's foil-stamped signature with the version (tap: the ex-libris moment).
                DesignerSignatureMenuLine(
                    palette = palette,
                    onOpen = {
                        menuOpen = false
                        onSignature()
                    }
                )
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
fun StudioBottomBar(
    palette: ThemePalette,
    isUnfolded: Boolean,
    activeTab: Int,
    onSelectTab: (Int) -> Unit,
    forYouCount: Int,
    shelfCount: Int,
    visualTheme: AppVisualTheme,
    quote: BookQuote?,
    onOpenQuote: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        HorizontalDivider(color = palette.hairline(0.18f))
        if (isUnfolded) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 22.dp, top = 16.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Quote of the Open replaces the old music corner: the library stays silent.
                QuoteFooterBlock(
                    quote = quote,
                    palette = palette,
                    onExpand = onOpenQuote,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 10.dp)
                )

                FloatingNavPill(
                    palette = palette,
                    activeTab = activeTab,
                    onSelectTab = onSelectTab,
                    forYouCount = forYouCount,
                    shelfCount = shelfCount,
                    modifier = Modifier
                        .weight(1.7f)
                        .pipTarget(PipTargets.BAR)
                )

                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.End
                ) {
                    Text(
                        "YOUR WORLD. YOUR PACE.",
                        fontSize = 10.sp,
                        letterSpacing = 1.5.sp,
                        color = palette.primaryText.copy(alpha = 0.85f),
                        maxLines = 1,
                        textAlign = TextAlign.End
                    )
                    Text(
                        "${visualTheme.label.uppercase()} EDITION",
                        fontSize = 10.sp,
                        letterSpacing = 1.5.sp,
                        color = palette.accentGold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.End
                    )
                }
            }
        } else {
            FloatingNavPill(
                palette = palette,
                activeTab = activeTab,
                onSelectTab = onSelectTab,
                forYouCount = forYouCount,
                shelfCount = shelfCount,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 10.dp, top = 14.dp, bottom = 8.dp)
                    .pipTarget(PipTargets.BAR)
            )
        }
    }
}

@Composable
private fun FloatingNavPill(
    palette: ThemePalette,
    activeTab: Int,
    onSelectTab: (Int) -> Unit,
    forYouCount: Int,
    shelfCount: Int,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(24.dp)
    Row(
        modifier = modifier
            .height(64.dp)
            .background(palette.elevatedSurface, shape)
            .border(1.dp, palette.hairline(0.42f), shape)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        NavPillItem(
            palette = palette,
            label = "For You",
            icon = Icons.Outlined.AutoStories,
            selected = activeTab == 0,
            badgeCount = forYouCount,
            onClick = { onSelectTab(0) },
            modifier = Modifier.weight(1f)
        )
        // v3.0: the Book Pharmacy is the hero, second in the bar. Add Books moved to the Bookshelf "+" and the menu.
        PharmacyNavItem(
            palette = palette,
            selected = activeTab == AppTabs.PHARMACY,
            onClick = { onSelectTab(AppTabs.PHARMACY) },
            modifier = Modifier.weight(1f)
        )
        MatchmakerNavItem(
            palette = palette,
            selected = activeTab == AppTabs.MATCHMAKER,
            onClick = { onSelectTab(AppTabs.MATCHMAKER) },
            modifier = Modifier.weight(1f)
        )
        NavPillItem(
            palette = palette,
            label = "Reading DNA",
            icon = Icons.Outlined.Psychology,
            selected = activeTab == AppTabs.READING_DNA,
            badgeCount = 0,
            onClick = { onSelectTab(AppTabs.READING_DNA) },
            modifier = Modifier.weight(1f)
        )
        // Right swipes land here: the tab reports its centre, then bounces and fills a gold slot on arrival.
        ShelfLandingSlot(
            state = LocalSwipeLanding.current,
            accent = navSelectedColor(palette),
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        ) {
            NavPillItem(
                palette = palette,
                label = "Bookshelf",
                icon = Icons.Outlined.FavoriteBorder,
                selected = activeTab == AppTabs.BOOKSHELF || activeTab == AppTabs.ADD_BOOKS,
                badgeCount = shelfCount,
                onClick = { onSelectTab(4) },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/**
 * v3.4: the same five tabs as [FloatingNavPill], stacked in a slim rail on the left for a phone held sideways
 * (the page keeps all of its little height). Each item is at least 56 dp tall and the full rail wide.
 */
@Composable
private fun StudioNavRail(
    palette: ThemePalette,
    activeTab: Int,
    onSelectTab: (Int) -> Unit,
    forYouCount: Int,
    shelfCount: Int,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier = modifier
            .fillMaxHeight()
            .width(88.dp)
            .padding(start = 6.dp, end = 2.dp, top = 4.dp, bottom = 6.dp)
            .background(palette.elevatedSurface, shape)
            .border(1.dp, palette.hairline(0.42f), shape)
            .verticalScroll(rememberScrollState())
            .padding(vertical = 4.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val cell = Modifier
            .fillMaxWidth()
            .height(58.dp)
        NavPillItem(
            palette = palette,
            label = "For You",
            icon = Icons.Outlined.AutoStories,
            selected = activeTab == 0,
            badgeCount = forYouCount,
            onClick = { onSelectTab(0) },
            modifier = cell
        )
        PharmacyNavItem(
            palette = palette,
            selected = activeTab == AppTabs.PHARMACY,
            onClick = { onSelectTab(AppTabs.PHARMACY) },
            modifier = cell
        )
        MatchmakerNavItem(
            palette = palette,
            selected = activeTab == AppTabs.MATCHMAKER,
            onClick = { onSelectTab(AppTabs.MATCHMAKER) },
            raised = false,
            modifier = cell
        )
        NavPillItem(
            palette = palette,
            label = "Reading DNA",
            icon = Icons.Outlined.Psychology,
            selected = activeTab == AppTabs.READING_DNA,
            badgeCount = 0,
            onClick = { onSelectTab(AppTabs.READING_DNA) },
            modifier = cell
        )
        ShelfLandingSlot(
            state = LocalSwipeLanding.current,
            accent = navSelectedColor(palette),
            modifier = cell
        ) {
            NavPillItem(
                palette = palette,
                label = "Bookshelf",
                icon = Icons.Outlined.FavoriteBorder,
                selected = activeTab == AppTabs.BOOKSHELF || activeTab == AppTabs.ADD_BOOKS,
                badgeCount = shelfCount,
                onClick = { onSelectTab(4) },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

private fun navSelectedColor(palette: ThemePalette): Color =
    if (palette.isDarkTheme) palette.accentHighlight else palette.accentGold

private val BadgeLightInk = Color(0xFFFFFBF2)

/** Whichever of [darkInk] and a warm white reads better on the opaque [background] (WCAG contrast). */
private fun readableOn(background: Color, darkInk: Color): Color {
    val bg = background.luminance()
    fun contrast(fg: Color): Float {
        val l = fg.luminance()
        return (maxOf(l, bg) + 0.05f) / (minOf(l, bg) + 0.05f)
    }
    return if (contrast(darkInk) >= contrast(BadgeLightInk)) darkInk else BadgeLightInk
}

@Composable
private fun NavPillItem(
    palette: ThemePalette,
    label: String,
    icon: ImageVector,
    selected: Boolean,
    badgeCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tint = if (selected) navSelectedColor(palette) else palette.primaryText.copy(alpha = 0.8f)
    // v3.5.2: the count stays readable on every theme (the dark ink of the light rooms' accent hid dark digits).
    val badgeFill = if (selected) {
        navSelectedColor(palette)
    } else if (palette.isDarkTheme) {
        palette.hairline(0.85f)
    } else {
        palette.accentGold
    }
    val badgeText = remember(badgeFill, palette) { readableOn(badgeFill.compositeOver(palette.elevatedSurface), palette.onAccent) }
    Column(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(16.dp))
            .selectable(selected = selected, role = Role.Tab, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(21.dp))
            if (badgeCount > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 12.dp, y = (-5).dp)
                        .clip(RoundedCornerShape(50))
                        .background(badgeFill)
                        .padding(horizontal = 4.dp)
                ) {
                    Text(
                        if (badgeCount > 99) "99+" else badgeCount.toString(),
                        fontSize = 8.sp,
                        lineHeight = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = badgeText,
                        maxLines = 1
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            label,
            fontSize = 10.sp,
            lineHeight = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(3.dp))
        Box(
            Modifier
                .width(14.dp)
                .height(2.dp)
                .clip(CircleShape)
                .background(if (selected) navSelectedColor(palette) else Color.Transparent)
        )
    }
}

@Composable
private fun MatchmakerNavItem(
    palette: ThemePalette,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    // v3.4: false in the side rail, where the gold square sits in line instead of rising above the bar.
    raised: Boolean = true
) {
    val squareShape = RoundedCornerShape(13.dp)
    val brush = remember(palette) {
        Brush.linearGradient(listOf(palette.goldButtonStart, palette.goldButtonEnd))
    }
    val labelColor = if (selected) navSelectedColor(palette) else palette.primaryText.copy(alpha = 0.8f)
    Column(
        modifier = modifier
            .fillMaxHeight()
            .selectable(selected = selected, role = Role.Tab, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .offset(y = if (raised) (-12).dp else 0.dp)
                .size(if (raised) 44.dp else 36.dp)
                .shadow(8.dp, squareShape)
                .clip(squareShape)
                .background(brush)
                .border(
                    if (selected) 2.dp else 1.dp,
                    if (selected) palette.primaryText.copy(alpha = 0.85f) else palette.accentHighlight.copy(alpha = 0.6f),
                    squareShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = palette.onAccent,
                modifier = Modifier.size(22.dp)
            )
        }
        Text(
            "Matchmaker",
            modifier = Modifier.offset(y = if (raised) (-8).dp else 2.dp),
            fontSize = 10.sp,
            lineHeight = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = labelColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun StarFieldOverlay(modifier: Modifier = Modifier) {
    // Fixed seed keeps the star layout identical on every recomposition.
    val stars = remember {
        val rng = Random(42)
        List(140) {
            floatArrayOf(rng.nextFloat(), rng.nextFloat(), 0.6f + rng.nextFloat() * 1.2f, 0.3f + rng.nextFloat() * 0.7f)
        }
    }
    Canvas(modifier = modifier.fillMaxSize()) {
        stars.forEach { star ->
            drawCircle(
                color = Color.White.copy(alpha = star[3]),
                radius = star[2].dp.toPx(),
                center = Offset(star[0] * size.width, star[1] * size.height)
            )
        }
    }
}

@Composable
fun MatchmakerTab(
    palette: ThemePalette,
    isUnfolded: Boolean,
    books: List<BookVolume>,
    onWantToRead: (BookVolume) -> Unit,
    onNotInterested: (BookVolume) -> Unit,
    onAlreadyRead: (BookVolume) -> Unit,
    tasteProfile: TasteProfile? = null,
    pageCurl: Boolean = false,
    calmMotion: Boolean = false,
    // v2.8.2: freshly dealt books come first; new books can be fetched for this pace and genre.
    freshIds: List<String> = emptyList(),
    onFindMore: ((BookThemeStyle?, PacingFilter, Boolean) -> Unit)? = null,
    finding: Boolean = false,
    mixControl: (@Composable () -> Unit)? = null
) {
    val paces = listOf(PacingFilter.SLOW_BURN, PacingFilter.FAST, PacingFilter.BREAKNECK)
    var pace by remember { mutableStateOf(PacingFilter.FAST) }
    var genre by remember { mutableStateOf<BookThemeStyle?>(null) }
    var shuffleSeed by remember { mutableIntStateOf(0) }

    // v3.4: the pool is scored off the main thread (it runs the Taste Engine over every unrated book). Until a new
    // pool lands, books swiped or rated since are dropped from the previous one.
    var scoredPool by remember { mutableStateOf<List<BookVolume>?>(null) }
    LaunchedEffect(books, pace, genre, tasteProfile) {
        val shelf = books
        val p = pace
        val g = genre
        val profile = tasteProfile
        scoredPool = withContext(Dispatchers.Default) { OnePickMatchmaker.eligible(shelf, p, g, profile) }
    }
    val pool: List<BookVolume> = remember(scoredPool, books) {
        val scored = scoredPool
        if (scored == null) {
            emptyList<BookVolume>()
        } else {
            val current = HashMap<String, BookVolume>(books.size * 2)
            for (b in books) current[b.id] = b
            scored.mapNotNull { b ->
                val latest = current[b.id] ?: return@mapNotNull null
                if (latest.vibe != ShelfVibe.UNRATED || latest.isDismissed) null else latest
            }
        }
    }
    val poolReady = scoredPool != null
    val freshFirst: List<BookVolume> = remember(pool, freshIds) {
        if (freshIds.isEmpty()) {
            emptyList<BookVolume>()
        } else {
            val order = HashMap<String, Int>()
            freshIds.forEachIndexed { i, id -> order[id] = i }
            pool.filter { it.id in order }.sortedBy { order[it.id] ?: 0 }
        }
    }
    // v3.4: the pick on screen stays while it is still in the (re-scored) pool; "another pick" or a rating moves on.
    val pickMemoId = remember { arrayOfNulls<String>(1) }
    val pickMemoSeed = remember { intArrayOf(-1) }
    val pick = remember(pool, freshFirst, shuffleSeed) {
        val keptId = if (pickMemoSeed[0] == shuffleSeed) pickMemoId[0] else null
        val kept = if (keptId != null) pool.firstOrNull { it.id == keptId } else null
        val chosen = kept
            ?: if (freshFirst.isNotEmpty()) freshFirst[shuffleSeed % freshFirst.size] else OnePickMatchmaker.choose(pool, tasteProfile)
        pickMemoId[0] = chosen?.id
        pickMemoSeed[0] = shuffleSeed
        chosen
    }
    // A thin pace + genre fetches new books for it on its own (once per combination).
    val poolThin = poolReady && pool.size < 4
    LaunchedEffect(pace, genre, poolThin) {
        if (poolThin && onFindMore != null) onFindMore(genre, pace, false)
    }

    if (!poolReady) {
        // The first scoring takes a moment: a quiet flipbook instead of an empty "nothing fits" card.
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            FlipbookLoader(palette = palette, size = 40.dp)
        }
    } else if (pick == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (mixControl != null) mixControl()
                MatchmakerControls(
                    palette = palette,
                    paces = paces,
                    pace = pace,
                    onSelectPace = { pace = it },
                    genre = genre,
                    onSelectGenre = { genre = it }
                )
                DossierCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                    EmptyShelfIllustration(palette = palette, height = 96.dp)
                    SectionLabel("01 / The pick", palette)
                    SerifHeading(
                        if (finding) "Finding new books for this pace and genre…" else "No unrated book fits this pace and genre yet.",
                        palette,
                        fontSize = 20
                    )
                    Text(
                        if (onFindMore != null) {
                            "Leafwhirl can fetch new books that fit, picked by your Reading DNA. Or try another combination."
                        } else {
                            "Try another combination, or add more books with the + on your Bookshelf."
                        },
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = palette.secondaryText
                    )
                    if (onFindMore != null) {
                        GoldButton(
                            text = if (finding) "Finding books…" else "Find new books for this",
                            onClick = { onFindMore(genre, pace, true) },
                            palette = palette,
                            icon = Icons.Rounded.AutoAwesome,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    } else {
        BookDiscoveryLayout(
            palette = palette,
            isUnfolded = isUnfolded,
            book = pick,
            // The next pick is drawn at random (OnePickMatchmaker.choose), so no card waits underneath here.
            nextBook = null,
            matchLabel = "One pick • ${pick.pacingCategory().shortTag}",
            reason = OnePickMatchmaker.reason(pick, pace, tasteProfile),
            isNextInSeries = false,
            onWantToRead = { onWantToRead(pick) },
            onNotInterested = { onNotInterested(pick) },
            onAlreadyRead = { onAlreadyRead(pick) },
            pageCurl = pageCurl,
            calmMotion = calmMotion,
            topContent = {
                if (mixControl != null) mixControl()
                MatchmakerControls(
                    palette = palette,
                    paces = paces,
                    pace = pace,
                    onSelectPace = { pace = it },
                    genre = genre,
                    onSelectGenre = { genre = it }
                )
            },
            belowActions = {
                if (pool.size > 1) {
                    OutlineButton(
                        text = "Show me another pick",
                        onClick = { shuffleSeed += 1 },
                        palette = palette,
                        icon = Icons.Rounded.Refresh,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (onFindMore != null) {
                    OutlineButton(
                        text = if (finding) "Finding new books…" else "Bring me new books for this",
                        onClick = { onFindMore(genre, pace, true) },
                        palette = palette,
                        icon = Icons.Rounded.AutoAwesome,
                        modifier = Modifier.fillMaxWidth(),
                        fontSize = 12
                    )
                }
            }
        )
    }
}

@Composable
private fun MatchmakerControls(
    palette: ThemePalette,
    paces: List<PacingFilter>,
    pace: PacingFilter,
    onSelectPace: (PacingFilter) -> Unit,
    genre: BookThemeStyle?,
    onSelectGenre: (BookThemeStyle?) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionLabel("Matchmaker / One pick", palette)
        SerifHeading("Pick your pace and genre", palette, fontSize = 22)
        WrapRow {
            paces.forEach { option ->
                PillChip(
                    label = option.label,
                    palette = palette,
                    selected = option == pace,
                    onClick = { onSelectPace(option) }
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            PillChip(label = "Surprise me", palette = palette, selected = genre == null, onClick = { onSelectGenre(null) })
            BookThemeStyle.entries.forEach { style ->
                PillChip(
                    label = "${style.emoji} ${style.label}",
                    palette = palette,
                    selected = genre == style,
                    onClick = { onSelectGenre(style) }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ForYouRecommendationsTab(
    palette: ThemePalette,
    isUnfolded: Boolean,
    selectedStyles: Set<BookThemeStyle>,
    pacingFilter: PacingFilter,
    moodFilter: MoodContextFilter,
    onSelectPacing: (PacingFilter) -> Unit,
    onSelectMood: (MoodContextFilter) -> Unit,
    onToggleStyle: (BookThemeStyle) -> Unit,
    recommendations: List<ReadingDnaEngine.RankedBook>,
    allBooks: List<BookVolume>,
    tasteProfile: TasteProfile,
    baselineDna: ReadingDnaSnapshot,
    pageCurl: Boolean,
    quote: BookQuote?,
    onOpenQuote: () -> Unit,
    onHideQuote: () -> Unit,
    continueBook: BookVolume?,
    readingPace: ReadingPace,
    onContinueReading: () -> Unit,
    blindDateAll: Boolean,
    onToggleBlindDate: () -> Unit,
    blindDeck: BlindDateDeck,
    blindSessionSeed: Int,
    unwrappedIds: Set<String>,
    onUnwrapped: (String) -> Unit,
    heartfeltBoost: Boolean,
    onClearHeartfeltBoost: () -> Unit,
    isRefreshing: Boolean,
    onPullRefresh: () -> Unit,
    onWantToRead: (BookVolume) -> Unit,
    onNotInterested: (BookVolume) -> Unit,
    onAlreadyRead: (BookVolume) -> Unit,
    onResetDismissed: () -> Unit,
    calmMotion: Boolean = false,
    onOpenMorning: (() -> Unit)? = null,
    // v2.8.2: books dealt to the rows by the latest refresh, and the Comfort ↔ Adventure pill.
    freshRows: List<FreshCard> = emptyList(),
    mixControl: (@Composable () -> Unit)? = null,
    // v3.0: the Book Pharmacy card of the Today strip.
    onOpenPharmacy: (() -> Unit)? = null,
    // v3.4: the first ranking is still on its way (a quiet loader, never the "nothing matches" card).
    loading: Boolean = false
) {
    val top = recommendations.firstOrNull()
    val next = recommendations.getOrNull(1)
    var filtersOpen by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val rows = rememberForYouRows(allBooks, tasteProfile, baselineDna, freshRows)
    var rowDetail by remember { mutableStateOf<ForYouRowItem?>(null) }
    // v2.9.1: the first few books of each For You row get their real blurbs looked up in the background.
    val rowsContext = LocalContext.current
    val rowsAhead = remember(rows) { rows.flatMap { r -> r.items.take(4).map { it.book } }.distinctBy { it.id }.take(28) }
    val rowsAheadKey = rowsAhead.joinToString("|") { it.id }
    LaunchedEffect(rowsAheadKey) {
        delay(2500L)
        SynopsisEnricher.prefetch(rowsContext, rowsAhead)
    }

    // Blind Date: every card when the toggle is on, otherwise ~1 in 6 (per book + session, never two in a row).
    val topId = top?.book?.id
    val topWrapRule = top != null && (blindDateAll || blindDeck.autoWrapped(top.book.id))
    val blindState = remember(topId, topWrapRule, blindSessionSeed) {
        if (top != null && topWrapRule && top.book.id !in unwrappedIds) BlindDateCardState(initiallyWrapped = true) else null
    }
    val hideNextTitle = next != null && (blindDateAll || blindDeck.wouldAutoWrapNext(next.book.id, topWrapRule))

    fun wantTop(book: BookVolume) {
        val wrap = blindState
        if (wrap != null && wrap.wrapped) {
            if (wrap.busy) return
            wrap.busy = true
            scope.launch {
                wrap.unwrap { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                onUnwrapped(book.id)
                delay(750L)
                wrap.busy = false
                onWantToRead(book)
            }
        } else {
            onWantToRead(book)
        }
    }

    // v3.0: ONE calm "Today" strip (Continue reading · Morning Edition with the day's quote · Book Pharmacy)
    // replaces the separate Morning Edition banner, quote line and Continue reading card. On wide screens it
    // spans the full width above the two columns; on phones it heads the page. (onHideQuote is kept for callers.)
    val today: @Composable (Modifier) -> Unit = { m ->
        TodayStrip(
            palette = palette,
            continueBook = continueBook,
            readingPace = readingPace,
            onContinueReading = onContinueReading,
            quote = quote,
            onOpenMorning = onOpenMorning,
            onOpenQuote = onOpenQuote,
            onOpenPharmacy = onOpenPharmacy,
            modifier = m
        )
    }
    // v3.4: a phone held sideways keeps the strip in the scrolling column, never above the card.
    val todayOnTop = isUnfolded && !LocalScreenShape.current.isShortLandscape
    val header: @Composable ColumnScope.() -> Unit = {
        if (!todayOnTop) today(Modifier)
        // v2.6.1: Blind Date is a masquerade-mask toggle in the Filters row (the big card took too much room).
        // v3.0: Comfort ↔ Adventure leads that same tidy row.
        DiscoveryFilterPanel(
            palette = palette,
            selectedStyles = selectedStyles,
            pacingFilter = pacingFilter,
            moodFilter = moodFilter,
            onSelectPacing = onSelectPacing,
            onSelectMood = onSelectMood,
            onToggleStyle = onToggleStyle,
            onNewPicks = onPullRefresh,
            expanded = filtersOpen,
            onToggleExpanded = { filtersOpen = !filtersOpen },
            blindDateAll = blindDateAll,
            onToggleBlindDate = onToggleBlindDate,
            heartfeltBoost = heartfeltBoost,
            onClearHeartfeltBoost = onClearHeartfeltBoost,
            leading = mixControl
        )
    }

    val pullState = rememberPullToRefreshState()
    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onPullRefresh,
        modifier = Modifier.fillMaxSize(),
        state = pullState,
        indicator = {
            // v2.6: a flipbook flicks through its pages instead of a spinner.
            val pulled = pullState.distanceFraction.coerceIn(0f, 1f)
            if (isRefreshing || pulled > 0.02f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 10.dp)
                        .graphicsLayer {
                            alpha = if (isRefreshing) 1f else pulled
                            translationY = if (isRefreshing) 0f else (pulled - 1f) * 24.dp.toPx()
                        }
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.elevatedSurface)
                        .border(1.dp, palette.hairline(0.5f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    FlipbookLoader(palette = palette, size = 30.dp)
                }
            }
        }
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (todayOnTop) today(Modifier.padding(start = 22.dp, end = 22.dp, top = 12.dp, bottom = 2.dp))
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                if (top == null && loading) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        FlipbookLoader(palette = palette, size = 40.dp)
                    }
                } else if (top == null) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                        Column(
                            modifier = Modifier
                                .widthIn(max = 760.dp)
                                .fillMaxWidth()
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 18.dp, vertical = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            header()
                            DossierCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                                EmptyShelfIllustration(palette = palette, height = 104.dp)
                                SectionLabel("01 / The deck", palette)
                                SerifHeading("Swipe down or load new books!", palette, fontSize = 22)
                                Text(
                                    "No remaining books match this exact style + pacing + mood filter right now.",
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp,
                                    color = palette.secondaryText
                                )
                                GoldButton(
                                    text = "Load New Books Online",
                                    onClick = onPullRefresh,
                                    palette = palette,
                                    icon = Icons.Rounded.Refresh,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlineButton(
                                    text = "Reset Filters & Bring Back Skipped",
                                    onClick = {
                                        onSelectPacing(PacingFilter.ALL)
                                        onSelectMood(MoodContextFilter.ALL)
                                        onClearHeartfeltBoost()
                                        onResetDismissed()
                                    },
                                    palette = palette,
                                    modifier = Modifier.fillMaxWidth(),
                                    fontSize = 12
                                )
                            }
                        }
                    }
                } else {
                    BookDiscoveryLayout(
                        palette = palette,
                        isUnfolded = isUnfolded,
                        book = top.book,
                        nextBook = next?.book,
                        matchLabel = TasteEngine.matchLabel(top.matchPercent, tasteProfile),
                        reason = top.reason,
                        isNextInSeries = top.isNextInSeries,
                        onWantToRead = { wantTop(top.book) },
                        onNotInterested = { onNotInterested(top.book) },
                        onAlreadyRead = { onAlreadyRead(top.book) },
                        topContent = header,
                        blind = blindState,
                        onUnwrapped = { onUnwrapped(top.book.id) },
                        hideNextTitle = hideNextTitle,
                        pageCurl = pageCurl,
                        calmMotion = calmMotion,
                        // v3.6: the next card waits underneath the swipe card exactly as it will look on top.
                        nextMatchLabel = next?.let { TasteEngine.matchLabel(it.matchPercent, tasteProfile) },
                        nextIsNextInSeries = next?.isNextInSeries == true,
                        extraContent = {
                            ForYouRowsSection(
                                rows = rows,
                                hiddenIds = setOfNotNull(topId, next?.book?.id),
                                palette = palette,
                                onOpen = { item -> rowDetail = item },
                                modifier = Modifier.padding(top = 10.dp),
                                learningNote = TasteEngine.confidenceNote(tasteProfile)
                            )
                        }
                    )
                }
            }
        }
    }

    rowDetail?.let { item ->
        RowBookDetailDialog(
            item = item,
            palette = palette,
            onDismiss = { rowDetail = null },
            onWantToRead = onWantToRead,
            onNotInterested = onNotInterested,
            onAlreadyRead = onAlreadyRead,
            learningNote = TasteEngine.confidenceNote(tasteProfile)
        )
    }
}

@Composable
private fun DiscoveryFilterPanel(
    palette: ThemePalette,
    selectedStyles: Set<BookThemeStyle>,
    pacingFilter: PacingFilter,
    moodFilter: MoodContextFilter,
    onSelectPacing: (PacingFilter) -> Unit,
    onSelectMood: (MoodContextFilter) -> Unit,
    onToggleStyle: (BookThemeStyle) -> Unit,
    onNewPicks: () -> Unit,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    blindDateAll: Boolean = false,
    onToggleBlindDate: (() -> Unit)? = null,
    heartfeltBoost: Boolean = false,
    onClearHeartfeltBoost: () -> Unit = {},
    leading: (@Composable () -> Unit)? = null
) {
    val activeExtra = (if (pacingFilter != PacingFilter.ALL) 1 else 0) + (if (moodFilter != MoodContextFilter.ALL) 1 else 0)
    val summary = buildString {
        append(if (expanded) "Hide filters" else "Filters")
        append(" • ")
        append(selectedStyles.size)
        append(if (selectedStyles.size == 1) " genre" else " genres")
        if (activeExtra > 0) append(" +$activeExtra")
    }
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        TidyControlsRow(modifier = Modifier.fillMaxWidth(), horizontalSpacing = 8.dp, verticalSpacing = 8.dp) {
            if (leading != null) leading()
            PillChip(
                label = summary,
                palette = palette,
                selected = expanded || activeExtra > 0,
                onClick = onToggleExpanded
            )
            if (onToggleBlindDate != null) {
                BlindDateMaskButton(palette = palette, on = blindDateAll, onToggle = onToggleBlindDate)
            }
            if (heartfeltBoost) {
                // v3.5.2: no broken heart here: the Low check-in lifts the same tender books, and the chip names the books,
                // not the reader's feelings.
                PillChip(label = "♡ Heartfelt first  ✕", palette = palette, selected = true, onClick = onClearHeartfeltBoost)
            }
            PillChip(label = "↻ New picks", palette = palette, onClick = onNewPicks)
        }
        if (expanded) {
            DossierCard(palette = palette, modifier = Modifier.fillMaxWidth(), contentPadding = 14.dp) {
                SectionLabel("Genres", palette)
                WrapRow {
                    BookThemeStyle.entries.forEach { st ->
                        PillChip(
                            label = "${st.emoji} ${st.label}",
                            palette = palette,
                            selected = st in selectedStyles,
                            onClick = { onToggleStyle(st) }
                        )
                    }
                }
                SectionLabel("Pacing", palette)
                WrapRow {
                    PacingFilter.entries.forEach { pf ->
                        PillChip(
                            label = pf.label,
                            palette = palette,
                            selected = pacingFilter == pf,
                            onClick = { onSelectPacing(pf) }
                        )
                    }
                }
                SectionLabel("Mood", palette)
                WrapRow {
                    MoodContextFilter.entries.forEach { mf ->
                        PillChip(
                            label = mf.label,
                            palette = palette,
                            selected = moodFilter == mf,
                            onClick = { onSelectMood(mf) }
                        )
                    }
                }
            }
        }
    }
}

/**
 * Shared book screen: swipeable book block + three buttons, followed by the reading dossier
 * (story, reading fit, ratings desk). Phone = one vertical scroll; unfolded = two columns.
 */
@Composable
fun BookDiscoveryLayout(
    palette: ThemePalette,
    isUnfolded: Boolean,
    book: BookVolume,
    nextBook: BookVolume?,
    matchLabel: String,
    reason: String?,
    isNextInSeries: Boolean,
    onWantToRead: () -> Unit,
    onNotInterested: () -> Unit,
    onAlreadyRead: () -> Unit,
    topContent: @Composable ColumnScope.() -> Unit,
    belowActions: @Composable ColumnScope.() -> Unit = {},
    blind: BlindDateCardState? = null,
    onUnwrapped: () -> Unit = {},
    hideNextTitle: Boolean = false,
    pageCurl: Boolean = false,
    calmMotion: Boolean = false,
    nextMatchLabel: String? = null,
    nextIsNextInSeries: Boolean = false,
    extraContent: @Composable ColumnScope.() -> Unit = {}
) {
    // v3.6: Want to Read / Not interested fly the card off exactly like a swipe (then call the same callbacks);
    // a tap while a card is already flying is ignored, so a swipe is never committed twice.
    val heroSwipe = remember { HeroSwipeController() }
    val wantViaCard: () -> Unit = { if (!heroSwipe.swipe(true)) onWantToRead() }
    val passViaCard: () -> Unit = { if (!heroSwipe.swipe(false)) onNotInterested() }
    // Already Read on a card that is already flying off for a swipe would act on the same book twice.
    val alreadyViaCard: () -> Unit = { if (!heroSwipe.isFlying()) onAlreadyRead() }
    // A wrapped blind date keeps its secrets in the dossier too (the match reason can name the author).
    val isWrapped = blind?.wrapped == true
    val shownReason = if (isWrapped) BlindDate.wrappedReason(matchLabel.substringBefore(" · ").let { if (it.endsWith("match")) it else "$it match" }) else reason
    // v3.1 Reading DNA: how long this card is on top, so a left swipe can be weighed without extra taps.
    LaunchedEffect(book.id) { SwipeDwell.shown(book.id) }
    val shortLandscape = LocalScreenShape.current.isShortLandscape
    if (shortLandscape) {
        // v3.4 phone held sideways: the compact card and its three actions on the left half, always in view
        // (they scroll only with very large text); filters, the dossier and the rows scroll on the right half.
        val leftScroll = rememberScrollState()
        val rightScroll = rememberScrollState()
        LaunchedEffect(book.id) {
            rightScroll.scrollTo(0)
            SwipeDwell.watchDetails(book.id) { rightScroll.value }
        }
        Row(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .weight(0.5f)
                    .fillMaxHeight()
                    .verticalScroll(leftScroll)
                    .padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SwipeableBookHero(
                    palette = palette,
                    modifier = Modifier.pipTarget(PipTargets.CARD),
                    isUnfolded = false,
                    book = book,
                    nextBook = nextBook,
                    matchLabel = matchLabel,
                    isNextInSeries = isNextInSeries,
                    onSwipeRight = onWantToRead,
                    onSwipeLeft = onNotInterested,
                    blind = blind,
                    onUnwrapped = onUnwrapped,
                    hideNextTitle = hideNextTitle,
                    pageCurl = pageCurl,
                    calmMotion = calmMotion,
                    compact = true,
                    nextMatchLabel = nextMatchLabel,
                    nextIsNextInSeries = nextIsNextInSeries,
                    swipeController = heroSwipe
                )
                ThreeOptionActionButtons(
                    palette = palette,
                    onNotInterested = passViaCard,
                    onAlreadyRead = alreadyViaCard,
                    onWantToRead = wantViaCard,
                    height = 48.dp
                )
            }
            Box(
                modifier = Modifier
                    .weight(0.5f)
                    .fillMaxHeight()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rightScroll)
                        .padding(start = 8.dp, end = 20.dp, top = 8.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    topContent()
                    belowActions()
                    DossierHeading(palette = palette, compact = true)
                    StoryCard(palette = palette, book = book, modifier = Modifier.fillMaxWidth())
                    ReadingFitCard(palette = palette, book = book, reason = shownReason, modifier = Modifier.fillMaxWidth())
                    RatingsDeskCard(palette = palette, book = book, stacked = true, modifier = Modifier.fillMaxWidth())
                    if (!isWrapped) {
                        FindOnPlayBooksButton(book = book, palette = palette, modifier = Modifier.fillMaxWidth())
                    }
                    extraContent()
                }
                ScrollRail(
                    state = rightScroll,
                    palette = palette,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 6.dp, top = 10.dp, bottom = 10.dp)
                )
            }
        }
    } else if (isUnfolded) {
        val leftScroll = rememberScrollState()
        val rightScroll = rememberScrollState()
        LaunchedEffect(book.id) {
            rightScroll.scrollTo(0)
            // v3.1: scrolling into the details beside the card counts as reading them.
            SwipeDwell.watchDetails(book.id) { rightScroll.value }
        }
        Row(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .weight(0.38f)
                    .fillMaxHeight()
                    .verticalScroll(leftScroll)
                    .padding(start = 22.dp, end = 12.dp, top = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                topContent()
                SwipeableBookHero(
                    palette = palette,
                    modifier = Modifier.pipTarget(PipTargets.CARD),
                    isUnfolded = true,
                    book = book,
                    nextBook = nextBook,
                    matchLabel = matchLabel,
                    isNextInSeries = isNextInSeries,
                    onSwipeRight = onWantToRead,
                    onSwipeLeft = onNotInterested,
                    blind = blind,
                    onUnwrapped = onUnwrapped,
                    hideNextTitle = hideNextTitle,
                    pageCurl = pageCurl,
                    calmMotion = calmMotion,
                    nextMatchLabel = nextMatchLabel,
                    nextIsNextInSeries = nextIsNextInSeries,
                    swipeController = heroSwipe
                )
                ThreeOptionActionButtons(
                    palette = palette,
                    onNotInterested = passViaCard,
                    onAlreadyRead = alreadyViaCard,
                    onWantToRead = wantViaCard
                )
                belowActions()
            }
            Box(
                modifier = Modifier
                    .weight(0.62f)
                    .fillMaxHeight()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rightScroll)
                        .padding(start = 12.dp, end = 24.dp, top = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    DossierHeading(palette = palette, compact = false)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        StoryCard(
                            palette = palette,
                            book = book,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                        ReadingFitCard(
                            palette = palette,
                            book = book,
                            reason = shownReason,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                    }
                    RatingsDeskCard(
                        palette = palette,
                        book = book,
                        stacked = false,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (!isWrapped) {
                        FindOnPlayBooksButton(book = book, palette = palette, modifier = Modifier.fillMaxWidth())
                    }
                    extraContent()
                }
                ScrollRail(
                    state = rightScroll,
                    palette = palette,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 8.dp, top = 14.dp, bottom = 14.dp)
                )
            }
        }
    } else {
        val scroll = rememberScrollState()
        // v3.1: scrolling into the story and ratings below the card counts as reading its details.
        LaunchedEffect(book.id) { SwipeDwell.watchDetails(book.id) { scroll.value } }
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scroll)
                    .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                topContent()
                SwipeableBookHero(
                    palette = palette,
                    modifier = Modifier.pipTarget(PipTargets.CARD),
                    isUnfolded = false,
                    book = book,
                    nextBook = nextBook,
                    matchLabel = matchLabel,
                    isNextInSeries = isNextInSeries,
                    onSwipeRight = onWantToRead,
                    onSwipeLeft = onNotInterested,
                    blind = blind,
                    onUnwrapped = onUnwrapped,
                    hideNextTitle = hideNextTitle,
                    pageCurl = pageCurl,
                    calmMotion = calmMotion,
                    nextMatchLabel = nextMatchLabel,
                    nextIsNextInSeries = nextIsNextInSeries,
                    swipeController = heroSwipe
                )
                ThreeOptionActionButtons(
                    palette = palette,
                    onNotInterested = passViaCard,
                    onAlreadyRead = alreadyViaCard,
                    onWantToRead = wantViaCard
                )
                belowActions()
                Spacer(Modifier.height(4.dp))
                DossierHeading(palette = palette, compact = true)
                StoryCard(palette = palette, book = book, modifier = Modifier.fillMaxWidth())
                ReadingFitCard(palette = palette, book = book, reason = shownReason, modifier = Modifier.fillMaxWidth())
                RatingsDeskCard(palette = palette, book = book, stacked = true, modifier = Modifier.fillMaxWidth())
                if (!isWrapped) {
                    FindOnPlayBooksButton(book = book, palette = palette, modifier = Modifier.fillMaxWidth())
                }
                extraContent()
            }
            ScrollRail(
                state = scroll,
                palette = palette,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 5.dp, top = 12.dp, bottom = 12.dp)
            )
        }
    }
}

@Composable
private fun DossierHeading(palette: ThemePalette, compact: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            "Inside this book",
            fontFamily = FontFamily.Serif,
            fontSize = if (compact) 25.sp else 28.sp,
            color = palette.primaryText,
            maxLines = 1
        )
        Spacer(Modifier.width(12.dp))
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
            Text(
                "THE READING DOSSIER / 02-04",
                fontSize = 9.sp,
                letterSpacing = if (compact) 1.2.sp else 2.sp,
                color = palette.accentGold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End
            )
        }
    }
}

/** Page-curl progress for a horizontal drag offset (room themes only); drives the paper's opacity. */
private fun pageCurlProgress(x: Float): Float = (abs(x) / 700f).coerceIn(0f, 1f)

// Swipe-card exit hand-off: slots of the card's exit array and its modes.
private const val HERO_EXIT_MODE = 0
/** Offset at release. */
private const val HERO_EXIT_X = 1
/** Offset the exit animation ends at. */
private const val HERO_EXIT_TARGET = 2
/** How far the next card had risen (0..1) at release. */
private const val HERO_EXIT_UNDER = 3
private const val HERO_EXIT_SLOTS = 4
private const val HERO_EXIT_NONE = 0f
/** Left swipe: the card flies off to the left, sinking a little like a leaf. */
private const val HERO_EXIT_DRIFT = 1f
/** Right swipe: the cover lifts off to the shelf while the card flies on and fades. */
private const val HERO_EXIT_GLIDE = 2f
/** Calm motion: a short slide that fades in place. */
private const val HERO_EXIT_FADE = 3f
/** How long the card keeps its own cover under the fading-in flight before hiding it. */
private const val HERO_COVER_HANDOFF_MILLIS = 50L

// Swipe-card feel (v3.6). Distances are shares of the card's measured width, never fixed pixels.
/** A release past this share of the card's width commits the swipe (page-curl rooms keep PAGE_CURL_COMMIT_PX). */
private const val HERO_COMMIT_FRACTION = 0.3f
/** A release faster than this (dp/s) commits the swipe in the flick's direction, however short the drag. */
private const val HERO_FLICK_VELOCITY_DP = 1000f
/** The exit carries the card this many card widths from rest (out of its column), fading as it goes. */
private const val HERO_FLY_DISTANCE_FRACTION = 1.3f
/** The fly-off takes about this multiple of (distance / release speed), clamped to the range below. */
private const val HERO_FLY_TIME_FACTOR = 1.6f
private const val HERO_FLY_MIN_MILLIS = 170
private const val HERO_FLY_MAX_MILLIS = 340
/** End slope of the fly-off curve: still moving as it fades out, never parking in view. */
private const val HERO_FLY_END_SLOPE = 0.6f
/** Calm motion: a short, non-bouncy slide and fade. */
private const val HERO_CALM_EXIT_MILLIS = 200
private const val HERO_CALM_TRAVEL_FRACTION = 0.12f
/** Snap-back when released short: a soft spring that starts at the release velocity. */
private const val HERO_SETTLE_DAMPING = 0.75f
private val HERO_SETTLE_STIFFNESS: Float = Spring.StiffnessMediumLow
/** Tilt (degrees) per card width of travel, and its cap; the 3D turn (rotationY) is gentler still. */
private const val HERO_TILT_DEGREES = 10f
private const val HERO_TILT_MAX_DEGREES = 12f
private const val HERO_TURN_DEGREES = 8f
/** The next card waits underneath at this scale, slightly lowered, and rises to 1 as the top card leaves. */
private const val HERO_UNDER_SCALE = 0.94f
private const val HERO_UNDER_LIFT_DP = 10f
/** Drag (share of width) at which the next card would be fully risen; the exit always completes the rise. */
private const val HERO_UNDER_FULL_FRACTION = 0.6f
private const val HERO_UNDER_FULL_FRACTION_CURL = 0.25f
/**
 * The next card stays invisible until the top card has moved this share of its way off (its width; page curl:
 * the full turn), then fades in (smoothstep) to exactly 1 once the top card has left: never a double image.
 */
private const val HERO_UNDER_REVEAL_START = 0.38f
/** Page curl before the sheet has been measured: a full turn is roughly this many card widths. */
private const val HERO_UNDER_CURL_TURN_WIDTHS = 1.8f
/** The next card is composed this long after the deck changes, so the swap frame itself stays light. */
private const val HERO_UNDER_COMPOSE_DELAY_MILLIS = 160L
/** Hint badges fade in from this share of the width, over the following share. */
private const val HERO_HINT_START_FRACTION = 0.04f
private const val HERO_HINT_RAMP_FRACTION = 0.18f
/** Only until the card has been measured (zero width on the first frame). */
private const val HERO_FALLBACK_WIDTH_PX = 1080f
/** If a committed swipe did not replace the card by then, the card comes back instead of staying invisible. */
private const val HERO_STUCK_RESET_MILLIS = 1500L

@Composable
fun SwipeableBookHero(
    palette: ThemePalette,
    isUnfolded: Boolean,
    book: BookVolume,
    nextBook: BookVolume?,
    matchLabel: String,
    isNextInSeries: Boolean,
    onSwipeRight: () -> Unit,
    onSwipeLeft: () -> Unit,
    modifier: Modifier = Modifier,
    blind: BlindDateCardState? = null,
    onUnwrapped: () -> Unit = {},
    hideNextTitle: Boolean = false,
    pageCurl: Boolean = false,
    calmMotion: Boolean = false,
    // v3.4: phone held sideways: a smaller cover beside the title block, so card and actions fit without scrolling.
    compact: Boolean = false,
    // v3.6: the next card's own chip line, so it can wait underneath exactly as it will look on top.
    nextMatchLabel: String? = null,
    nextIsNextInSeries: Boolean = false,
    // v3.6: lets the Want to Read / Not interested buttons fly the card off like a swipe.
    swipeController: HeroSwipeController? = null
) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val landing = LocalSwipeLanding.current
    // v3.6: the card's offset is written in the pointer callback itself (same frame as the finger) and read only
    // inside graphicsLayer / draw lambdas, so a drag never recomposes the card.
    val motion = remember(book.id) { HeroSwipeMotion() }
    // Exit mode, release offset, exit target and the next card's rise at release (plain array: read by the
    // layers, no recomposition). The exit itself is one animation of the offset.
    val exitState = remember(book.id) { FloatArray(HERO_EXIT_SLOTS) }
    // Set once a swipe commits: later drags, flicks and button taps are ignored so the exit and its callback run once.
    val exitLock = remember(book.id) { booleanArrayOf(false) }
    // Release velocity: fed with the summed horizontal drag, in the card's untransformed (screen-aligned) space.
    val dragVelocity = remember(book.id) { VelocityTracker() }
    val dragSum = remember(book.id) { FloatArray(1) }
    // The first move after touch slop also carries the slop itself, so the card stays under the finger (1:1).
    val firstMove = remember(book.id) { booleanArrayOf(false) }
    // The card's measured width (px): thresholds and travel are shares of it (phone, foldable pane, tablet).
    val cardWidth = remember { FloatArray(1) }
    val currentBookId = rememberUpdatedState(book.id)
    // Haptic tick state for the page curl (plain array: no recomposition while dragging).
    val curlTicked = remember(book.id) { booleanArrayOf(false) }
    // Page curl: sheet size, grab point, vertical finger travel and completion distance (see PageCurl.kt).
    val curlState = remember(book.id) { FloatArray(CURL_SLOTS) }
    val curlGeometry = remember { PageCurlGeometry() }
    // The cover box's coordinates: a right swipe lifts the cover out of the card from exactly where it is.
    // v3.6: kept per book, so the card that rises from underneath already knows where its cover is.
    val coverCoords = remember { HashMap<String, LayoutCoordinates>(4) }
    var coverDeparted by remember(book.id) { mutableStateOf(false) }
    // v2.8.1: tapping the cover opens the book (BookOpening.kt) from exactly where the cover sits.
    var coverOpening by remember(book.id) { mutableStateOf(false) }
    var coverOrigin by remember(book.id) { mutableStateOf<Rect?>(null) }
    val coverToScreen = rememberScreenRectOf()
    val curlPaper = palette.pageSurface
    val curlPaperBack = remember(palette) { lerp(palette.storyCardTop, palette.pageSurface, 0.25f) }

    val isWrapped = blind?.wrapped == true
    val showPaper = blind != null && blind.paperVisible
    val showCover = blind == null || blind.tear.value > 0f
    val coverWidth = if (compact) 100.dp else if (isUnfolded) 168.dp else 150.dp
    val coverHeight = if (compact) 148.dp else if (isUnfolded) 248.dp else 222.dp

    fun unwrapNow() {
        val wrap = blind ?: return
        if (!wrap.wrapped || wrap.busy) return
        wrap.busy = true
        scope.launch {
            wrap.unwrap { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
            onUnwrapped()
            wrap.busy = false
        }
    }

    /** The card's measured width; a fallback until the first measure (never zero or NaN). */
    fun cardWidthPx(): Float {
        val w = cardWidth[0]
        return if (w.isFinite() && w > 1f) w else HERO_FALLBACK_WIDTH_PX
    }

    /** How far the next card has risen from underneath (0..1); read by layers only. */
    fun underProgress(): Float {
        val w = cardWidthPx()
        val x = motion.offset
        val full = w * (if (pageCurl) HERO_UNDER_FULL_FRACTION_CURL else HERO_UNDER_FULL_FRACTION)
        val dragged = (abs(x) / full).coerceIn(0f, 1f)
        if (exitState[HERO_EXIT_MODE] == HERO_EXIT_NONE) return if (dragged.isFinite()) dragged else 0f
        // During the exit the rise completes exactly as the card leaves, so the next card is in place at the swap.
        val x0 = exitState[HERO_EXIT_X]
        val span = abs(exitState[HERO_EXIT_TARGET] - x0).coerceAtLeast(1f)
        val done = (abs(x - x0) / span).coerceIn(0f, 1f)
        val p0 = exitState[HERO_EXIT_UNDER]
        val p = p0 + (1f - p0) * done
        return if (p.isFinite()) p.coerceIn(0f, 1f) else 1f
    }

    /** Share of the exit travelled (0..1); 0 while the card is held or settling. */
    fun exitFraction(): Float {
        if (exitState[HERO_EXIT_MODE] == HERO_EXIT_NONE) return 0f
        val x0 = exitState[HERO_EXIT_X]
        val span = abs(exitState[HERO_EXIT_TARGET] - x0).coerceAtLeast(1f)
        val f = abs(motion.offset - x0) / span
        return if (f.isFinite()) f.coerceIn(0f, 1f) else 1f
    }

    /**
     * The next card's opacity (0..1): 0 at rest and while the top card still covers most of it (the card has no
     * opaque backing, so anything more would show as a double image), smoothstepping to exactly 1 once the top
     * card has left. Calm motion: hidden until the very end of the exit (the frame the top card is gone).
     */
    fun underAlpha(): Float {
        val exiting = exitState[HERO_EXIT_MODE] != HERO_EXIT_NONE
        if (calmMotion) return if (exiting && exitFraction() >= 0.999f) 1f else 0f
        val x = motion.offset
        var full = if (pageCurl) {
            val turn = pageCurlCompletionDistance(
                width = curlState[CURL_W],
                height = curlState[CURL_H],
                movingRight = x >= 0f,
                grabY = curlState[CURL_GRAB_Y],
                dragY = curlState[CURL_DRAG_Y]
            )
            if (turn > 1f) turn else cardWidthPx() * HERO_UNDER_CURL_TURN_WIDTHS
        } else {
            cardWidthPx()
        }
        // During the exit the card always reaches full opacity by the exit's end (|x| = |target| there).
        if (exiting) full = minOf(full, abs(exitState[HERO_EXIT_TARGET]).coerceAtLeast(1f))
        val t = (abs(x) / full - HERO_UNDER_REVEAL_START) / (1f - HERO_UNDER_REVEAL_START)
        if (!t.isFinite()) return if (exiting) 1f else 0f
        val c = t.coerceIn(0f, 1f)
        return c * c * (3f - 2f * c)
    }

    /** Hint badge strength (0..1) for one direction, from how far the card is held that way. */
    fun hintVisibility(positive: Boolean): Float {
        val w = cardWidthPx()
        val toward = if (positive) motion.offset else -motion.offset
        val v = (toward - w * HERO_HINT_START_FRACTION) / (w * HERO_HINT_RAMP_FRACTION)
        return if (v.isFinite()) v.coerceIn(0f, 1f) else 0f
    }

    fun settleBack(velocityX: Float) {
        val v = if (velocityX.isFinite()) velocityX else 0f
        if (pageCurl) {
            // A stiff page lies back down firmly: critically damped, no wobble, never past flat.
            motion.launchTo(
                scope = scope,
                target = 0f,
                initialVelocity = pageCurlSettleVelocity(motion.offset, v),
                spec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = PAGE_CURL_SETTLE_STIFFNESS)
            )
        } else if (calmMotion) {
            // Calm motion: straight home, no overshoot (so no tilt past upright).
            motion.launchTo(
                scope = scope,
                target = 0f,
                initialVelocity = v,
                spec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)
            )
        } else {
            // A soft spring that starts at the release speed: a short, gentle settle instead of a hard stop.
            motion.launchTo(
                scope = scope,
                target = 0f,
                initialVelocity = v,
                spec = spring(dampingRatio = HERO_SETTLE_DAMPING, stiffness = HERO_SETTLE_STIFFNESS)
            )
        }
    }

    /** Where the card animates to when a swipe commits: off-screen, or (page curl) until the whole sheet has turned. */
    fun exitTarget(right: Boolean): Float {
        if (pageCurl) {
            val end = pageCurlCompletionDistance(
                width = curlState[CURL_W],
                height = curlState[CURL_H],
                movingRight = right,
                grabY = curlState[CURL_GRAB_Y],
                dragY = curlState[CURL_DRAG_Y]
            )
            if (end > 0f) {
                curlState[CURL_END] = end
                return if (right) end else -end
            }
        }
        val far = cardWidthPx() * HERO_FLY_DISTANCE_FRACTION
        return if (right) far else -far
    }

    /**
     * Right swipe: the cover lifts out of the card from its exact on-screen place (position, rotation,
     * scale), carrying the release velocity, and arcs into the Bookshelf tab. The flight fades in over
     * the card's own cover for a few frames; then the card hides its cover — one continuous motion.
     */
    fun departCover(velocityX: Float) {
        val target = landing ?: return
        val coords = coverCoords[book.id] ?: return
        if (!coords.isAttached) return
        val w = coords.size.width.toFloat()
        val h = coords.size.height.toFloat()
        if (w <= 0f || h <= 0f) return
        val topLeft = coords.localToRoot(Offset.Zero)
        val topRight = coords.localToRoot(Offset(w, 0f))
        val bottomLeft = coords.localToRoot(Offset(0f, h))
        val acrossX = topRight.x - topLeft.x
        val acrossY = topRight.y - topLeft.y
        val downX = bottomLeft.x - topLeft.x
        val downY = bottomLeft.y - topLeft.y
        target.startLanding(
            book = book,
            wrapped = blind?.wrapped == true,
            startInRoot = coords.localToRoot(Offset(w / 2f, h / 2f)),
            calm = calmMotion,
            coverWidth = coverWidth,
            coverHeight = coverHeight,
            startRotation = Math.toDegrees(atan2(acrossY, acrossX).toDouble()).toFloat(),
            startScaleX = sqrt(acrossX * acrossX + acrossY * acrossY) / w,
            startScaleY = sqrt(downX * downX + downY * downY) / h,
            velocityInRoot = Offset(velocityX, 0f)
        )
        scope.launch {
            delay(HERO_COVER_HANDOFF_MILLIS)
            coverDeparted = true
        }
    }

    /**
     * Carries a committed swipe through to its end with ONE animation of the offset: from exactly where the card
     * was released, at the release speed (VelocityMatchedEasing), out of its column — or, in page-curl rooms,
     * until the page has turned. Tilt, fade and the next card's rise are read from that offset by the layers.
     * Right: the cover departs for the shelf as the card flies on. Calm motion: a short slide that fades.
     */
    suspend fun exitCard(right: Boolean, velocityX: Float) {
        val dir = if (right) 1f else -1f
        val w = cardWidthPx()
        val x0 = motion.offset
        val v = if (velocityX.isFinite()) velocityX else 0f
        exitState[HERO_EXIT_UNDER] = underProgress()
        exitState[HERO_EXIT_X] = x0
        when {
            calmMotion -> {
                val target = x0 + dir * w * HERO_CALM_TRAVEL_FRACTION
                exitState[HERO_EXIT_TARGET] = target
                exitState[HERO_EXIT_MODE] = HERO_EXIT_FADE
                motion.animateTo(
                    target = target,
                    initialVelocity = 0f,
                    spec = tween(durationMillis = HERO_CALM_EXIT_MILLIS, easing = FastOutSlowInEasing)
                )
                if (right) landing?.noteShelfArrival(calm = true)
            }
            pageCurl -> {
                val target = exitTarget(right)
                exitState[HERO_EXIT_TARGET] = target
                exitState[HERO_EXIT_MODE] = if (right) HERO_EXIT_GLIDE else HERO_EXIT_DRIFT
                if (right) departCover(v)
                val slope = velocityMatchedSlope(v, target - x0, PAGE_CURL_TURN_MILLIS)
                motion.animateTo(
                    target = target,
                    initialVelocity = v,
                    spec = tween(durationMillis = PAGE_CURL_TURN_MILLIS, easing = VelocityMatchedEasing(slope, 0f))
                )
            }
            else -> {
                val target = dir * maxOf(w * HERO_FLY_DISTANCE_FRACTION, abs(x0) + w * HERO_COMMIT_FRACTION)
                exitState[HERO_EXIT_TARGET] = target
                exitState[HERO_EXIT_MODE] = if (right) HERO_EXIT_GLIDE else HERO_EXIT_DRIFT
                if (right) departCover(v)
                val distance = target - x0
                val toward = v * dir
                val millis = if (toward > 1f) {
                    (HERO_FLY_TIME_FACTOR * abs(distance) / toward * 1000f).toInt()
                        .coerceIn(HERO_FLY_MIN_MILLIS, HERO_FLY_MAX_MILLIS)
                } else {
                    HERO_FLY_MAX_MILLIS
                }
                val slope = velocityMatchedSlope(v, distance, millis)
                motion.animateTo(
                    target = target,
                    initialVelocity = v,
                    spec = tween(durationMillis = millis, easing = VelocityMatchedEasing(slope, HERO_FLY_END_SLOPE))
                )
            }
        }
    }

    /**
     * Hands the swipe to the deck only once the card has left (the heavy work — saving, re-ranking — never
     * shares a frame with the fly-away). Failsafe: if the deck did not replace the card, it comes back.
     */
    suspend fun commitSwipe(right: Boolean) {
        val id = book.id
        if (right) onSwipeRight() else onSwipeLeft()
        delay(HERO_STUCK_RESET_MILLIS)
        if (currentBookId.value == id && exitLock[0]) {
            exitState.fill(0f)
            motion.snapTo(0f)
            coverDeparted = false
            exitLock[0] = false
        }
    }

    fun flyOff(right: Boolean, velocityX: Float) {
        if (exitLock[0]) return
        // Catch the card wherever it is (mid-settle too) and carry on from there.
        val carried = if (velocityX.isFinite() && velocityX != 0f) velocityX else motion.animatedVelocity
        motion.stop()
        val wrap = blind
        if (right && wrap != null && wrap.wrapped) {
            if (wrap.busy) {
                settleBack(0f)
                return
            }
            // Want to Read on a blind date: settle, tear the paper open, show the book, then carry on.
            wrap.busy = true
            exitLock[0] = true
            scope.launch {
                motion.animateTo(
                    target = 0f,
                    initialVelocity = carried,
                    spec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)
                )
                wrap.unwrap { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                onUnwrapped()
                delay(650L)
                exitCard(right = true, velocityX = 0f)
                wrap.busy = false
                commitSwipe(true)
            }
            return
        }
        exitLock[0] = true
        // Undispatched: the exit (and the cover's lift-off) starts in this very callback, not a frame later.
        scope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
            exitCard(right, carried)
            commitSwipe(right)
        }
    }

    /** Finger lifted: a fast flick commits in its own direction; otherwise far enough commits, else settle back. */
    fun release(velocity: Offset, flickPx: Float) {
        if (exitLock[0]) return
        val vx = if (velocity.x.isFinite()) velocity.x else 0f
        val vy = if (velocity.y.isFinite()) velocity.y else 0f
        val x = motion.offset
        val commitAt = if (pageCurl) PAGE_CURL_COMMIT_PX else cardWidthPx() * HERO_COMMIT_FRACTION
        when {
            abs(vx) > flickPx && abs(vx) > abs(vy) -> flyOff(vx > 0f, vx)
            x > commitAt -> flyOff(true, vx)
            x < -commitAt -> flyOff(false, vx)
            else -> settleBack(vx)
        }
    }

    // The gesture lives across recompositions (keyed by book); it always calls the latest release logic.
    val onRelease: (Offset, Float) -> Unit = { velocity, flickPx -> release(velocity, flickPx) }
    val latestRelease = rememberUpdatedState(onRelease)
    // The action buttons fly the card off exactly like a swipe (and a tap while it is flying is ignored).
    val onButtonSwipe: (Boolean) -> Unit = { right ->
        if (pageCurl && !exitLock[0] && abs(motion.offset) < 1f) {
            // No finger to lean the fold: a button turns the page from the middle of its edge.
            curlState[CURL_GRAB_Y] = curlState[CURL_H] * 0.5f
            curlState[CURL_START_Y] = curlState[CURL_GRAB_Y]
            curlState[CURL_DRAG_Y] = 0f
        }
        flyOff(right, 0f)
    }
    val latestButtonSwipe = rememberUpdatedState(onButtonSwipe)
    val latestExitLock = rememberUpdatedState(exitLock)
    DisposableEffect(swipeController) {
        val controller = swipeController
        val handler: (Boolean) -> Unit = { right -> latestButtonSwipe.value.invoke(right) }
        val flying: () -> Boolean = { latestExitLock.value[0] }
        controller?.handler = handler
        controller?.flying = flying
        onDispose {
            if (controller != null && controller.handler === handler) controller.handler = null
            if (controller != null && controller.flying === flying) controller.flying = null
        }
    }
    // The next card's cover is warmed into memory (deduplicated with the deck's own prefetch).
    CoverPrefetchEffect(books = listOfNotNull(nextBook), large = true)

    val haloSize = if (compact) 164.dp else if (isUnfolded) 300.dp else 272.dp

    // v3.6: the next card waits underneath as the real card (cover already loaded), slightly smaller and
    // invisible, and fades in (underAlpha) only once the top card has mostly moved off it, rising as it leaves. Each card is one composition kept by key, so when the deck
    // moves on, the card underneath simply becomes the top card in place: no reload, no jump. It is composed a
    // moment after the deck changes, so the swap frame stays light.
    val under = nextBook?.takeIf { it.id != book.id }
    var underReadyId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(under?.id) {
        val id = under?.id
        if (id != null && underReadyId != id) {
            delay(HERO_UNDER_COMPOSE_DELAY_MILLIS)
            underReadyId = id
        }
    }
    val deckCards = if (under != null && underReadyId == under.id) listOf(under, book) else listOf(book)

    Box(modifier = modifier.fillMaxWidth()) {
        deckCards.forEach { cardBook ->
        androidx.compose.runtime.key(cardBook.id) {
        val isTop = cardBook.id == book.id
        // The card underneath shows exactly what it will show on top (a predicted blind date stays wrapped).
        val faceWrapped = if (isTop) isWrapped else hideNextTitle
        val faceShowPaper = if (isTop) showPaper else hideNextTitle
        val faceShowCover = if (isTop) showCover else !hideNextTitle
        val faceMatchLabel = if (isTop) matchLabel else nextMatchLabel
        val faceNextInSeries = if (isTop) isNextInSeries else nextIsNextInSeries
        val pacingText = cardBook.pacing.ifBlank { cardBook.pacingCategory().label }
        val pitch = remember(cardBook.id) { pitchLineFor(cardBook) }
        val cardModifier = if (!isTop) {
            Modifier
                .matchParentSize()
                .swipeUnderCardLayout()
                .graphicsLayer {
                    val p = underProgress()
                    if (pageCurl) {
                        // Under a page curl the next card lies flat beneath the lifting sheet.
                        scaleX = 1f
                        scaleY = 1f
                        translationY = 0f
                    } else {
                        val s = HERO_UNDER_SCALE + (1f - HERO_UNDER_SCALE) * p
                        scaleX = s
                        scaleY = s
                        translationY = if (calmMotion) 0f else HERO_UNDER_LIFT_DP.dp.toPx() * (1f - p)
                    }
                    // Scale/lift follow the rise; opacity stays 0 until the top card has mostly moved off it.
                    alpha = underAlpha()
                }
                .drawWithContent {
                    // Nothing to draw until it is revealed (neither card has an opaque backing: no double image).
                    if (underAlpha() > 0.002f) drawContent()
                }
        } else {
            Modifier
                .fillMaxWidth()
                .recordWidthPx(cardWidth)
                // Before the layer: touches are read in the card's resting, screen-aligned space, so the tilted,
                // moving card follows the finger 1:1 and the release velocity is the finger's real speed.
                .pointerInput(book.id, pageCurl, calmMotion) {
                    val slop = viewConfiguration.touchSlop
                    val flickPx = HERO_FLICK_VELOCITY_DP.dp.toPx()
                    detectHorizontalDragGestures(
                        onDragStart = { start ->
                            if (!exitLock[0]) {
                                // Catch the card mid-settle: the drag carries on from wherever it is.
                                motion.stop()
                                curlState[CURL_GRAB_Y] = start.y
                                curlState[CURL_START_Y] = start.y
                                curlState[CURL_DRAG_Y] = 0f
                            }
                            firstMove[0] = true
                            dragVelocity.resetTracking()
                            dragSum[0] = 0f
                        },
                        onDragEnd = {
                            if (!exitLock[0]) latestRelease.value.invoke(dragVelocity.calculateVelocity().let { Offset(it.x, it.y) }, flickPx)
                        },
                        onDragCancel = {
                            if (!exitLock[0]) settleBack(0f)
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            if (!exitLock[0]) {
                                var amount = dragAmount
                                if (firstMove[0]) {
                                    firstMove[0] = false
                                    amount += if (dragAmount > 0f) slop else if (dragAmount < 0f) -slop else 0f
                                }
                                dragSum[0] += amount
                                dragVelocity.addPosition(change.uptimeMillis, Offset(dragSum[0], change.position.y))
                                if (pageCurl) {
                                    curlState[CURL_DRAG_Y] = change.position.y - curlState[CURL_START_Y]
                                }
                                // Same frame as the finger: a plain state write, read only by the layers below.
                                motion.dragBy(amount)
                                if (pageCurl) {
                                    val past = abs(motion.offset) > PAGE_CURL_COMMIT_PX
                                    if (past && !curlTicked[0]) {
                                        curlTicked[0] = true
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    } else if (!past && curlTicked[0]) {
                                        curlTicked[0] = false
                                    }
                                }
                            }
                        }
                    )
                }
                .graphicsLayer {
                    // Everything is read from the one offset (drag, settle or exit): no recomposition while moving.
                    val x = motion.offset
                    val mode = exitState[HERO_EXIT_MODE]
                    val exitT = exitFraction()
                    if (pageCurl) {
                        // Page turn (drawn below): the page stays on the desk; it fades only as the turn completes.
                        translationX = 0f
                        rotationY = 0f
                        rotationZ = 0f
                        val end = curlState[CURL_END]
                        val turned = if (end > 0f) (1f - ((abs(x) / end - 0.8f) / 0.2f)).coerceIn(0f, 1f) else 1f
                        alpha = if (mode == HERO_EXIT_FADE) turned * (1f - exitT) else turned
                    } else {
                        val share = x / cardWidthPx()
                        translationX = x
                        // Subtle tilt tied to the drag (calm motion: no 3D turn).
                        rotationZ = (share * HERO_TILT_DEGREES).coerceIn(-HERO_TILT_MAX_DEGREES, HERO_TILT_MAX_DEGREES)
                        rotationY = if (calmMotion) 0f else (share * HERO_TURN_DEGREES).coerceIn(-HERO_TURN_DEGREES, HERO_TURN_DEGREES)
                        cameraDistance = 13f * density
                        val held = 1f - 0.25f * abs(share).coerceIn(0f, 1f)
                        if (mode == HERO_EXIT_DRIFT) {
                            // Left: flies off, sinking a little like a leaf, shrinking and fading as it goes.
                            translationY = 36.dp.toPx() * exitT * exitT
                            val shrink = 1f - 0.06f * exitT
                            scaleX = shrink
                            scaleY = shrink
                            alpha = held * (1f - exitT * exitT)
                        } else if (mode == HERO_EXIT_GLIDE) {
                            // Right: the cover has lifted off to the shelf; the card flies on and fades.
                            translationY = 0f
                            val shrink = 1f - 0.03f * exitT
                            scaleX = shrink
                            scaleY = shrink
                            alpha = held * (1f - exitT * exitT)
                        } else {
                            translationY = 0f
                            scaleX = 1f
                            scaleY = 1f
                            alpha = if (mode == HERO_EXIT_FADE) held * (1f - exitT) else held
                        }
                    }
                }
                .drawWithContent {
                    if (!pageCurl) {
                        drawContent()
                        return@drawWithContent
                    }
                    val x = motion.offset
                    curlState[CURL_W] = size.width
                    curlState[CURL_H] = size.height
                    curlGeometry.update(size.width, size.height, x, curlState[CURL_GRAB_Y], curlState[CURL_DRAG_Y])
                    if (!curlGeometry.active) {
                        drawContent()
                        return@drawWithContent
                    }
                    drawPageCurl(
                        geometry = curlGeometry,
                        paper = curlPaper,
                        paperBack = curlPaperBack,
                        paperAlpha = (pageCurlProgress(x) * 5f).coerceIn(0f, 1f),
                        cornerRadiusPx = 22.dp.toPx(),
                        shadowStrength = curlGeometry.shadowEnvelope
                    )
                }
        }
        Column(
            modifier = cardModifier,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SectionLabel(if (faceWrapped) "01 / A blind date" else "01 / The book", palette)
                if (faceMatchLabel != null) PillChip(label = faceMatchLabel, palette = palette)
            }

            // v3.4: the cover on its halo, and the title block, are shared by the stacked card and the compact
            // side-by-side card (phone held sideways).
            val coverStage: @Composable (Modifier) -> Unit = { stageModifier ->
            Box(
                modifier = stageModifier
                    .height(haloSize),
                contentAlignment = Alignment.Center
            ) {
                HaloRings(palette = palette, modifier = Modifier.size(haloSize))
                if (faceShowCover) {
                    Box(
                        modifier = Modifier
                            .width(coverWidth)
                            .height(coverHeight)
                            // Before the layer: the cover box as placed in the (moving) card.
                            .onGloballyPositioned { coords ->
                                coverCoords[cardBook.id] = coords
                                if (coverCoords.size > 2) coverCoords.values.removeAll { !it.isAttached }
                            }
                            .graphicsLayer {
                                // Hidden once the cover has lifted off to the shelf (it is flying in the overlay)
                                // and while the opened book is showing.
                                alpha = if (isTop && (coverDeparted || coverOpening)) 0f else 1f
                            }
                            .clickable(enabled = isTop, onClickLabel = "Open the book") {
                                coverOrigin = coverToScreen(coverCoords[book.id])
                                coverOpening = true
                            }
                    ) {
                        HeroBook3D(book = cardBook, modifier = Modifier.fillMaxSize())
                    }
                    if (isTop && coverOpening) {
                        BookOpeningDialog(
                            book = book,
                            palette = palette,
                            onDismiss = { coverOpening = false },
                            origin = coverOrigin
                        )
                    }
                }
                if (faceShowPaper) {
                    val tear = if (isTop) blind?.tear else null
                    KraftWrapping(
                        progress = { tear?.value ?: 0f },
                        seed = cardBook.id.hashCode(),
                        modifier = Modifier
                            .width(coverWidth + 24.dp)
                            .height(coverHeight + 16.dp)
                            .clickable(enabled = isTop, onClickLabel = "Unwrap this blind date") { unwrapNow() }
                    )
                }
                if (isTop) {
                    // Both hints stay composed and fade with the drag in their own layers (no recomposition).
                    SwipeHintBadge(
                        palette = palette,
                        positive = true,
                        modifier = Modifier.align(Alignment.TopCenter),
                        visibility = { hintVisibility(true) }
                    )
                    SwipeHintBadge(
                        palette = palette,
                        positive = false,
                        modifier = Modifier.align(Alignment.TopCenter),
                        visibility = { hintVisibility(false) }
                    )
                }
            }
            }

            val detailsBlock: @Composable () -> Unit = {
            if (faceWrapped) {
                BlindDateTag(book = cardBook, palette = palette)
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        cardBook.title,
                        fontFamily = FontFamily.Serif,
                        fontSize = if (compact) 22.sp else 30.sp,
                        lineHeight = if (compact) 27.sp else 36.sp,
                        color = palette.primaryText,
                        maxLines = if (compact) 2 else 3,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(cardBook.author, fontSize = 13.sp, color = palette.secondaryText, maxLines = 2)
                }

                WrapRow {
                    PillChip(label = cardBook.style.label, palette = palette)
                    if (cardBook.pages > 0) PillChip(label = "${cardBook.pages} pages", palette = palette)
                    PillChip(label = pacingText, palette = palette)
                    if (faceNextInSeries) {
                        PillChip(label = "Next in series", palette = palette, selected = true)
                    }
                }
                // v2.7 Your Time on Cards: this reader's own estimate.
                TimeForYouLine(book = cardBook, palette = palette)

                if (pitch.isNotBlank() && !compact) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(2.dp)
                                .fillMaxHeight()
                                .background(palette.accentGold)
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            pitch,
                            fontSize = 15.sp,
                            lineHeight = 22.sp,
                            color = palette.primaryText.copy(alpha = 0.92f),
                            modifier = Modifier.padding(vertical = 2.dp)
                        )
                    }
                }
            }
            }

            if (compact) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    coverStage(Modifier.width(haloSize))
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (faceWrapped) {
                            OutlineButton(
                                text = "Unwrap",
                                onClick = { if (isTop) unwrapNow() },
                                palette = palette,
                                icon = Icons.Rounded.CardGiftcard,
                                height = 48.dp,
                                fontSize = 12
                            )
                        }
                        detailsBlock()
                    }
                }
            } else {
                coverStage(Modifier.fillMaxWidth())
            if (faceWrapped) {
                OutlineButton(
                    text = "Unwrap",
                    onClick = { if (isTop) unwrapNow() },
                    palette = palette,
                    icon = Icons.Rounded.CardGiftcard,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                    height = 38.dp,
                    fontSize = 12
                )
            } else {
                Row(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(50))
                        .clickable(enabled = isTop, onClickLabel = "Open the book") {
                            coverOrigin = coverToScreen(coverCoords[book.id])
                            coverOpening = true
                        }
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Outlined.AutoStories,
                        contentDescription = null,
                        tint = palette.accentGold,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "Tap the cover to open the book",
                        fontSize = 11.sp,
                        color = palette.secondaryText
                    )
                }
            }

                detailsBlock()
            }
        }
        }
        }
    }
}

/** [visibility] (0..1) fades and grows the badge in its own layer, so following the drag never recomposes it. */
@Composable
private fun SwipeHintBadge(
    palette: ThemePalette,
    positive: Boolean,
    modifier: Modifier = Modifier,
    visibility: () -> Float = { 1f }
) {
    val color = if (positive) palette.positiveGreen else palette.negativeCrimson
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .swipeHintFade(visibility)
            .clip(shape)
            .background(palette.elevatedSurface)
            .border(1.5.dp, color, shape)
            .padding(horizontal = 12.dp, vertical = 5.dp)
    ) {
        Text(
            if (positive) "WANT TO READ ♥" else "NOT INTERESTED ✕",
            fontWeight = FontWeight.Black,
            fontSize = 11.sp,
            letterSpacing = 1.sp,
            color = color
        )
    }
}

@Composable
fun StoryCard(palette: ThemePalette, book: BookVolume, modifier: Modifier = Modifier) {
    // v2.9.1: a generic synopsis is looked up online as soon as the card is shown and swaps in with a fade.
    val shown = rememberEnrichedBook(book)
    val sections = remember(shown.id, shown.synopsis) { storySections(shown.synopsis) }
    val tags = remember(book.id) { moodTagsFor(book) }
    val brush = remember(palette) { Brush.linearGradient(listOf(palette.storyCardTop, palette.storyCardBottom)) }
    // v3.5.2: the small capitals on the cream card, nudged toward the ink so they read on its darker end
    // (the raw accent was 3.3–4.4 : 1 there in several rooms; this keeps the hue and passes 4.5 : 1).
    val labelInk = remember(palette) { lerp(palette.storyAccent, palette.storyText, 0.35f) }
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(brush)
            .border(1.dp, palette.storyAccent.copy(alpha = 0.35f), shape)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SectionLabel("02 / The story", palette, color = labelInk)
            Text(
                "SPOILER-FREE",
                fontSize = 9.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.5.sp,
                color = labelInk
            )
        }
        StoryPremiseText(
            palette = palette,
            premise = sections.premise,
            source = shown.synopsisSource,
            fetching = SynopsisEnricher.isFetching(book)
        )
        if (sections.pacing.isNotBlank()) {
            Text("PACING & VIBE", fontSize = 9.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.SemiBold, color = labelInk)
            Text(sections.pacing, fontSize = 12.sp, lineHeight = 18.sp, color = palette.storyText.copy(alpha = 0.85f))
        }
        if (sections.bestFit.isNotBlank()) {
            Text("BEST FIT", fontSize = 9.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.SemiBold, color = labelInk)
            Text(sections.bestFit, fontSize = 12.sp, lineHeight = 18.sp, color = palette.storyText.copy(alpha = 0.85f))
        }
        WrapRow {
            tags.forEach { tag -> StoryTag(text = tag, palette = palette) }
        }
    }
}

@Composable
fun ReadingFitCard(palette: ThemePalette, book: BookVolume, reason: String?, modifier: Modifier = Modifier) {
    val (greenFlag, redFlag) = remember(book.id) { book.greenAndRedFlags() }
    val reasonText = remember(reason) { stripMatchPrefix(reason) }
    val traits = remember(book.id) {
        listOf(book.opennessTrait, book.cognitionTrait, book.transportationTrait, book.socialEmpathyTrait, book.momentumTrait)
    }
    DossierCard(palette = palette, modifier = modifier) {
        SectionLabel("03 / Your reading fit", palette)
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SerifHeading(fitHeadlineFor(book), palette, fontSize = 20)
                if (reasonText.isNotBlank()) {
                    Text(reasonText, fontSize = 12.sp, lineHeight = 18.sp, color = palette.secondaryText)
                }
            }
            Spacer(Modifier.width(10.dp))
            TraitPentagon(values = traits, palette = palette, modifier = Modifier.size(76.dp))
        }
        TraitBar(
            label = "Pacing",
            value = book.momentumTrait,
            descriptor = if (book.momentumTrait >= 65) "Fast" else "Unhurried",
            palette = palette
        )
        TraitBar(
            label = "Immersion",
            value = book.transportationTrait,
            descriptor = if (book.transportationTrait >= 70) "Deep" else "Light",
            palette = palette
        )
        HorizontalDivider(color = palette.hairline(0.18f))
        FlagLine(symbol = "✓", title = "Love it for", body = greenFlag, color = palette.positiveGreen, palette = palette)
        FlagLine(symbol = "△", title = "Heads-up", body = redFlag, color = palette.negativeCrimson, palette = palette)
        Text(
            "Traits are catalogue estimates, not verified measurements.",
            fontSize = 10.sp,
            color = palette.secondaryText.copy(alpha = 0.85f)
        )
    }
}

@Composable
private fun FlagLine(symbol: String, title: String, body: String, color: Color, palette: ThemePalette) {
    Row(verticalAlignment = Alignment.Top) {
        Text(symbol, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = color)
        Spacer(Modifier.width(8.dp))
        Column {
            Text(title.uppercase(), fontSize = 9.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.SemiBold, color = color)
            Text(body, fontSize = 12.sp, lineHeight = 17.sp, color = palette.primaryText)
        }
    }
}

@Composable
fun RatingsDeskCard(palette: ThemePalette, book: BookVolume, stacked: Boolean, modifier: Modifier = Modifier) {
    val info = remember(book.id, book.ratingSummary, book.reviewHighlights) { readerRatingInfo(book) }
    var showAll by remember(book.id) { mutableStateOf(false) }
    val notes = if (showAll) info.highlights else info.highlights.take(3)
    val useColumns = !stacked && notes.size in 2..3

    DossierCard(palette = palette, modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SectionLabel("04 / The ratings desk", palette, modifier = Modifier.weight(1f))
            Text(
                "WHAT READERS RATED",
                fontSize = 9.sp,
                letterSpacing = 1.5.sp,
                color = palette.secondaryText,
                maxLines = 1
            )
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            val score = info.score
            if (score != null) {
                Text(
                    formatScore(score),
                    fontFamily = FontFamily.Serif,
                    fontSize = 46.sp,
                    lineHeight = 50.sp,
                    color = palette.primaryText
                )
                Spacer(Modifier.width(14.dp))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(starString(score), fontSize = 16.sp, letterSpacing = 2.sp, color = palette.accentGold)
                    Text("${info.sourceLabel} • out of 5", fontSize = 11.sp, color = palette.secondaryText)
                }
            } else {
                Text(
                    "—",
                    fontFamily = FontFamily.Serif,
                    fontSize = 40.sp,
                    color = palette.secondaryText
                )
                Spacer(Modifier.width(14.dp))
                Text(info.sourceLabel, fontSize = 12.sp, color = palette.secondaryText)
            }
        }
        if (info.descriptor.isNotBlank()) {
            Text(
                info.descriptor,
                fontFamily = FontFamily.Serif,
                fontSize = 15.sp,
                lineHeight = 21.sp,
                color = palette.primaryText.copy(alpha = 0.92f)
            )
        }
        val secondary = info.secondaryLine
        if (secondary != null) {
            Text(secondary, fontSize = 11.sp, color = palette.secondaryText)
        }

        if (notes.isNotEmpty()) {
            HorizontalDivider(color = palette.hairline(0.18f))
            SectionLabel("Reader highlights & notes", palette, color = palette.secondaryText)
            if (useColumns) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    notes.forEachIndexed { idx, note ->
                        HighlightBlock(
                            index = idx,
                            note = note,
                            palette = palette,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    notes.forEachIndexed { idx, note ->
                        HighlightBlock(index = idx, note = note, palette = palette, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
            if (info.highlights.size > 3) {
                Text(
                    if (showAll) "Show fewer" else "Show all ${info.highlights.size} notes",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.accentGold,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { showAll = !showAll }
                        .padding(vertical = 4.dp, horizontal = 2.dp)
                )
            }
        }
        Text(
            "Reader ratings and notes come from this book's catalogue entry or live Google Books / Open Library data. No critic reviews are shown.",
            fontSize = 10.sp,
            lineHeight = 14.sp,
            color = palette.secondaryText.copy(alpha = 0.85f)
        )
    }
}

@Composable
private fun HighlightBlock(index: Int, note: String, palette: ThemePalette, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .border(1.dp, palette.hairline(0.25f), shape)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            "READER NOTE 0${index + 1}",
            fontSize = 9.sp,
            letterSpacing = 1.5.sp,
            color = palette.accentGold
        )
        Text(note, fontSize = 12.sp, lineHeight = 18.sp, color = palette.primaryText)
    }
}

@Composable
fun ThreeOptionActionButtons(
    palette: ThemePalette,
    onNotInterested: () -> Unit,
    onAlreadyRead: () -> Unit,
    onWantToRead: () -> Unit,
    height: Dp = 52.dp
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        OutlineButton(
            text = "Not interested",
            onClick = onNotInterested,
            palette = palette,
            modifier = Modifier.weight(1f),
            height = height,
            fontSize = 12,
            maxLines = 2
        )
        OutlineButton(
            text = "Already Read",
            onClick = onAlreadyRead,
            palette = palette,
            modifier = Modifier.weight(1f),
            height = height,
            fontSize = 12,
            maxLines = 2
        )
        GoldButton(
            text = "Want to Read",
            onClick = onWantToRead,
            palette = palette,
            modifier = Modifier.weight(1f),
            height = height,
            fontSize = 12,
            maxLines = 2
        )
    }
}

@Composable
fun ReadingDnaAndPersonalityTab(
    palette: ThemePalette,
    baselineDna: ReadingDnaSnapshot,
    onChangeBaseline: (ReadingDnaSnapshot) -> Unit,
    liveDna: ReadingDnaSnapshot,
    personality: ReadingPersonalityProfile,
    ratedBooks: List<BookVolume>,
    onShareExLibris: () -> Unit,
    onSaveBackup: () -> Unit,
    onGoToRecommendations: () -> Unit,
    tasteProfile: TasteProfile? = null,
    onUnmute: (TasteMute) -> Unit = {},
    onRemute: (TasteMute) -> Unit = {},
    v25Content: (@Composable () -> Unit)? = null,
    // v3.1: "Of N books rated 85%+, you saved or loved M" and pinning all-time favourites on the shelf (no limit).
    dnaAccuracy: DnaAccuracy? = null,
    onToggleFavourite: ((BookVolume) -> Unit)? = null
) {
    val shelfBooks = remember(ratedBooks) {
        ratedBooks.filter { it.vibe == ShelfVibe.LOVED || it.vibe == ShelfVibe.GOOD || TasteEngine.isFavourite(it) }
            .sortedByDescending { TasteEngine.isFavourite(it) }
    }
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        // v3.4: a comfortable reading column on tablets and unfolded screens (lines stay well under ~80 characters).
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 660.dp)
                .fillMaxWidth()
                .fillMaxHeight(),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                DossierCard(palette = palette, modifier = Modifier.fillMaxWidth(), highlighted = true, contentPadding = 18.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SectionLabel("01 / Your reading personality", palette, modifier = Modifier.weight(1f))
                        Spacer(Modifier.width(8.dp))
                        OutlineButton(
                            text = "DNA Card",
                            onClick = onShareExLibris,
                            palette = palette,
                            icon = Icons.Rounded.Share,
                            height = 34.dp,
                            fontSize = 11,
                            contentColor = palette.accentGold
                        )
                    }
                    SerifHeading(personality.archetypeTitle, palette, fontSize = 26)
                    Text(
                        "Secondary blend: ${personality.secondaryBlend}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.accentGold
                    )
                    HorizontalDivider(color = palette.hairline(0.2f))
                    Text(
                        personality.scientificSummary,
                        fontSize = 13.sp,
                        lineHeight = 20.sp,
                        color = palette.primaryText.copy(alpha = 0.92f)
                    )
                    Text(
                        personality.readerInsight,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = palette.secondaryText
                    )
                }
            }

            if (v25Content != null) {
                item { v25Content() }
            }

            if (tasteProfile != null) {
                item {
                    TasteTurnOffsCard(
                        palette = palette,
                        profile = tasteProfile,
                        onUnmute = onUnmute,
                        onRemute = onRemute
                    )
                }
            }

            // v3.1: how often the strongest matches were kept (shown once 3+ books rated 85%+ were acted on).
            if (dnaAccuracy != null && dnaAccuracy.ready) {
                item(key = "dna_accuracy") {
                    DnaAccuracyCard(palette = palette, accuracy = dnaAccuracy, modifier = Modifier.fillMaxWidth())
                }
            }

            // v2.8.1: the favourites as a real clothbound shelf (ReadingDnaShelf.kt). v3.1: no cap, hold to pin.
            if (shelfBooks.isNotEmpty()) {
                item(key = "clothbound_shelf") {
                    ClothboundShelf(
                        palette = palette,
                        books = shelfBooks,
                        modifier = Modifier.fillMaxWidth(),
                        onToggleFavourite = onToggleFavourite
                    )
                }
            }

            item {
                DossierCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            SectionLabel("04 / Baseline DNA controls", palette)
                            Text(
                                "Adjust baseline sliders to shift DNA & For You rankings live",
                                fontSize = 12.sp,
                                color = palette.secondaryText
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        PillChip(
                            label = "Reset 50%",
                            palette = palette,
                            onClick = { onChangeBaseline(ReadingDnaSnapshot.neutralBaseline) }
                        )
                    }

                    BaselineSliderRow(
                        label = "Baseline Pacing Momentum (Fast vs Slow)",
                        value = baselineDna.pacingMomentum,
                        textColor = palette.primaryText,
                        accentColor = palette.accentGold,
                        onValueChange = { onChangeBaseline(baselineDna.copy(pacingMomentum = it.toInt())) }
                    )
                    BaselineSliderRow(
                        label = "Baseline Need for Cognition (Puzzles & Ideas)",
                        value = baselineDna.needForCognition,
                        textColor = palette.primaryText,
                        accentColor = palette.accentGold,
                        onValueChange = { onChangeBaseline(baselineDna.copy(needForCognition = it.toInt())) }
                    )
                    BaselineSliderRow(
                        label = "Baseline Openness (Novelty & Worlds)",
                        value = baselineDna.openness,
                        textColor = palette.primaryText,
                        accentColor = palette.accentGold,
                        onValueChange = { onChangeBaseline(baselineDna.copy(openness = it.toInt())) }
                    )
                }
            }

            item {
                DossierCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            SectionLabel("05 / Reading DNA • baseline vs live", palette)
                            Text(
                                if (liveDna.sampleSize > 0) {
                                    "Computed from ${ReadingDnaEngine.signalSummary(liveDna)}"
                                } else {
                                    "No reading signals yet — showing your baseline"
                                },
                                fontSize = 12.sp,
                                color = palette.secondaryText
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        PillChip(
                            label = if (liveDna.sampleSize == 1) "1 signal" else "${liveDna.sampleSize} signals",
                            palette = palette,
                            selected = true
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(palette.secondaryText)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Baseline (${baselineDna.pacingMomentum}% mom)", fontSize = 11.sp, color = palette.secondaryText)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(palette.accentGold)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Live Calibrated DNA", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryText)
                        }
                    }

                    ReadingDnaRadarCanvas(
                        baseline = baselineDna,
                        current = liveDna,
                        accentColor = palette.accentGold,
                        gridColor = palette.hairline(0.25f),
                        baselineColor = palette.secondaryText,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(230.dp)
                    )

                    val traits = listOf(
                        Triple("Openness to Experience (Novelty & Worlds)", baselineDna.openness, liveDna.openness),
                        Triple("Need for Cognition (Puzzles & Big Ideas)", baselineDna.needForCognition, liveDna.needForCognition),
                        Triple("Narrative Transportation (Story Immersion)", baselineDna.narrativeTransportation, liveDna.narrativeTransportation),
                        Triple("Social Cognition (Character Motives & Heart)", baselineDna.socialCognition, liveDna.socialCognition),
                        Triple("Pacing Momentum (Fast Drive vs Slow-Burn)", baselineDna.pacingMomentum, liveDna.pacingMomentum)
                    )

                    traits.forEach { (label, beforeVal, afterVal) ->
                        val delta = afterVal - beforeVal
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    label,
                                    fontSize = 11.sp,
                                    color = palette.primaryText,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    "$beforeVal% → $afterVal% (${if (delta >= 0) "+$delta%" else "$delta%"})",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (delta >= 0) palette.positiveGreen else palette.negativeCrimson
                                )
                            }
                            GoldBar(fraction = afterVal / 100f, palette = palette, modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            }

            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GoldButton(
                        text = "See Recommendations",
                        onClick = onGoToRecommendations,
                        palette = palette,
                        modifier = Modifier.weight(1f),
                        fontSize = 12
                    )
                    OutlineButton(
                        text = "Save Local Backup",
                        onClick = onSaveBackup,
                        palette = palette,
                        icon = Icons.Rounded.SaveAlt,
                        modifier = Modifier.weight(1f),
                        fontSize = 12
                    )
                }
            }

            if (ratedBooks.isNotEmpty()) {
                item {
                    SectionLabel("06 / All rated & saved books • ${ratedBooks.size}", palette)
                }
                items(ratedBooks, key = { it.id }) { b ->
                    val shape = RoundedCornerShape(14.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(palette.cardSurface)
                            .border(1.dp, palette.hairline(0.22f), shape)
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Book3DCover(b, Modifier.width(42.dp).height(62.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                b.title,
                                fontFamily = FontFamily.Serif,
                                fontSize = 15.sp,
                                color = palette.primaryText,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "${b.author} • ${b.style.label}",
                                fontSize = 11.sp,
                                color = palette.secondaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        val badgeLabel = if (b.vibe == ShelfVibe.DNF && b.dnfPercent != null) {
                            "DNF @ ${b.dnfPercent}%"
                        } else {
                            b.vibe.shortBadge
                        }
                        PillChip(label = badgeLabel, palette = palette, selected = true, fontSize = 10)
                    }
                }
            }
        }
    }
}

/** "What I've learned": signals used, leanings, and every "show less often" item with a one-tap undo. */
@Composable
private fun TasteTurnOffsCard(
    palette: ThemePalette,
    profile: TasteProfile,
    onUnmute: (TasteMute) -> Unit,
    onRemute: (TasteMute) -> Unit
) {
    val signals = profile.signalPhrase()
    val genres = profile.mutes.filter { it.kind == TasteMuteKind.GENRE }
    val authors = profile.mutes.filter { it.kind == TasteMuteKind.AUTHOR }
    val series = profile.mutes.filter { it.kind == TasteMuteKind.SERIES }
    val themes = profile.turnOffThemes
    val nothingMuted = profile.mutes.isEmpty() && themes.isEmpty()

    DossierCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
        SectionLabel("02 / What I've learned • turn-offs", palette)
        SerifHeading(
            if (nothingMuted) "Nothing turned down yet" else "Shown less often",
            palette,
            fontSize = 20
        )
        Text(
            if (signals.isNotEmpty()) {
                "Learning from $signals. Left swipes count too: one skip is a gentle nudge, repeated skips of similar books add up."
            } else {
                "No signals yet. Swipe right on books you want and left on ones that aren't for you — both teach your Reading DNA."
            },
            fontSize = 12.sp,
            lineHeight = 18.sp,
            color = palette.secondaryText
        )
        if (profile.leanings.isNotEmpty()) {
            TasteChipGroup(title = "Drawn to", palette = palette) {
                profile.leanings.forEach { PillChip(label = it, palette = palette, selected = true, fontSize = 10) }
            }
        }
        if (profile.avoidances.isNotEmpty()) {
            Text(
                "Ranked lower: " + profile.avoidances.joinToString(" · "),
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = palette.primaryText.copy(alpha = 0.85f)
            )
        }
        if (nothingMuted) {
            Text(
                "When the evidence is clear — e.g. 3 skips in a genre with no likes yet, or two books by an author that didn't work — " +
                    "I'll show that kind of book less often and list it here so you can undo it. Nothing is ever blocked.",
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = palette.secondaryText
            )
        } else {
            Text(
                "You'll still see standout books from these, just rarely — and anything close to a book you loved always gets through. Tap a chip to show it normally again.",
                fontSize = 11.sp,
                lineHeight = 16.sp,
                color = palette.secondaryText
            )
        }
        if (genres.isNotEmpty()) {
            TasteChipGroup(title = "Genres · show less often", palette = palette) {
                genres.forEach { m -> MuteChip(mute = m, palette = palette, onClick = { onUnmute(m) }) }
            }
        }
        if (authors.isNotEmpty()) {
            TasteChipGroup(title = "Authors · show less often", palette = palette) {
                authors.forEach { m -> MuteChip(mute = m, palette = palette, onClick = { onUnmute(m) }) }
            }
        }
        if (series.isNotEmpty()) {
            TasteChipGroup(title = "Series · show less often", palette = palette) {
                series.forEach { m -> MuteChip(mute = m, palette = palette, onClick = { onUnmute(m) }) }
            }
        }
        if (themes.isNotEmpty()) {
            TasteChipGroup(title = "Themes passed on more than once (ranked lower)", palette = palette) {
                themes.forEach { m -> MuteChip(mute = m, palette = palette, onClick = { onUnmute(m) }) }
            }
        }
        if (profile.unmutedByUser.isNotEmpty()) {
            TasteChipGroup(title = "Back to normal by you • tap to let me learn again", palette = palette) {
                profile.unmutedByUser.take(12).forEach { m ->
                    PillChip(
                        label = "↺ ${m.label}",
                        palette = palette,
                        onClick = { onRemute(m) },
                        fontSize = 10
                    )
                }
            }
        }
    }
}

@Composable
private fun TasteChipGroup(
    title: String,
    palette: ThemePalette,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            title,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.primaryText
        )
        WrapRow(content = content)
    }
}

@Composable
private fun MuteChip(mute: TasteMute, palette: ThemePalette, onClick: () -> Unit) {
    val detail = if (mute.why.isNotBlank()) " · ${mute.why}" else ""
    PillChip(
        label = "↓ ${mute.label}$detail · Show normally",
        palette = palette,
        selected = true,
        onClick = onClick,
        fontSize = 10
    )
}

@Composable
fun BaselineSliderRow(
    label: String,
    value: Int,
    textColor: Color,
    accentColor: Color,
    onValueChange: (Float) -> Unit
) {
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, fontSize = 12.sp, color = textColor, modifier = Modifier.weight(1f))
            Text("$value%", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = accentColor)
        }
        Slider(
            value = value.toFloat(),
            onValueChange = onValueChange,
            valueRange = 15f..95f,
            colors = SliderDefaults.colors(
                thumbColor = accentColor,
                activeTrackColor = accentColor,
                inactiveTrackColor = accentColor.copy(alpha = 0.2f)
            )
        )
    }
}

@Composable
fun ReadingDnaRadarCanvas(
    baseline: ReadingDnaSnapshot,
    current: ReadingDnaSnapshot,
    accentColor: Color,
    gridColor: Color,
    modifier: Modifier = Modifier,
    baselineColor: Color = Color.Gray
) {
    Canvas(modifier = modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val radius = size.minDimension * 0.38f

        fun polygonFor(snap: ReadingDnaSnapshot): Path {
            val vals = listOf(
                snap.openness / 100f,
                snap.needForCognition / 100f,
                snap.narrativeTransportation / 100f,
                snap.socialCognition / 100f,
                snap.pacingMomentum / 100f
            )
            val path = Path()
            vals.forEachIndexed { idx, v ->
                val angle = Math.toRadians((idx * 72.0) - 90.0)
                val x = cx + (radius * v * cos(angle)).toFloat()
                val y = cy + (radius * v * sin(angle)).toFloat()
                if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            return path
        }

        for (ring in 1..4) {
            val r = radius * (ring / 4f)
            drawCircle(color = gridColor, radius = r, center = Offset(cx, cy), style = Stroke(width = 1.dp.toPx()))
        }
        for (i in 0 until 5) {
            val angle = Math.toRadians((i * 72.0) - 90.0)
            drawLine(
                color = gridColor,
                start = Offset(cx, cy),
                end = Offset(cx + (radius * cos(angle)).toFloat(), cy + (radius * sin(angle)).toFloat()),
                strokeWidth = 1.dp.toPx()
            )
        }

        val basePath = polygonFor(baseline)
        drawPath(basePath, color = baselineColor.copy(alpha = 0.18f))
        drawPath(basePath, color = baselineColor.copy(alpha = 0.8f), style = Stroke(width = 1.5.dp.toPx()))

        val curPath = polygonFor(current)
        drawPath(curPath, color = accentColor.copy(alpha = 0.28f))
        drawPath(curPath, color = accentColor, style = Stroke(width = 2.5.dp.toPx()))
    }
}

@Composable
fun PostCalibrationSearchAndAddTab(
    palette: ThemePalette,
    existingBooks: List<BookVolume>,
    defaultStyle: BookThemeStyle,
    onImportCsvOrList: () -> Unit,
    onAddAndRateBook: (BookVolume, ShelfVibe, Int?) -> Unit
) {
    val scope = rememberCoroutineScope()
    // v3.5.2: the typed search survives anything that recreates the screen.
    var query by rememberSaveable { mutableStateOf("") }
    var isSearching by remember { mutableStateOf(false) }
    val searchJob = remember { arrayOfNulls<Job>(1) }
    val searchToken = remember { arrayOfNulls<Any>(1) }
    val keyboard = LocalSoftwareKeyboardController.current
    // A long wait turns the flipbook into an hourglass.
    var longSearch by remember { mutableStateOf(false) }
    LaunchedEffect(isSearching) {
        longSearch = false
        if (isSearching) {
            delay(4000L)
            longSearch = true
        }
    }
    var searchResults by remember { mutableStateOf<List<BookVolume>>(emptyList()) }
    var bookToRate by remember { mutableStateOf<BookVolume?>(null) }

    val localMatches = remember(query, existingBooks) {
        if (query.isBlank()) emptyList()
        else existingBooks.filter {
            it.title.contains(query, ignoreCase = true) ||
                it.author.contains(query, ignoreCase = true) ||
                it.style.label.contains(query, ignoreCase = true)
        }
    }

    val combined = remember(localMatches, searchResults) {
        val seenKeys = mutableSetOf<String>()
        val seenIds = HashSet<String>()
        val out = mutableListOf<BookVolume>()
        (localMatches + searchResults).forEach { b ->
            val key = "${b.title.lowercase().trim()}|${b.author.lowercase().trim()}"
            // The list below is keyed by id: a repeated id would crash it.
            if (seenKeys.add(key) && seenIds.add(b.id)) out.add(b)
        }
        out
    }

    // v3.5.2: one search at a time (a new one replaces the last), never stuck "searching", and the keyboard's
    // own Search key works too.
    fun runSearch() {
        if (query.isBlank()) return
        keyboard?.hide()
        searchJob[0]?.cancel()
        val asked = query
        val token = Any()
        searchToken[0] = token
        searchJob[0] = scope.launch {
            isSearching = true
            try {
                searchResults = PublicBookSearchService.searchBooks(asked, defaultStyle, 0, 18)
            } finally {
                // A replaced search finishes later; only the newest one ends the loader.
                if (searchToken[0] === token) isSearching = false
            }
        }
    }

    // v3.4: a phone held sideways keeps the search header to one short block so results have room.
    val shortLandscape = LocalScreenShape.current.isShortLandscape
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxWidth()
                .fillMaxHeight()
                .padding(horizontal = 18.dp, vertical = if (shortLandscape) 8.dp else 16.dp),
            verticalArrangement = Arrangement.spacedBy(if (shortLandscape) 8.dp else 14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    SectionLabel("Add books / Multi-source search", palette)
                    SerifHeading("Search any book", palette, fontSize = if (shortLandscape) 20 else 24)
                    if (!shortLandscape) {
                        Text(
                            "Searches Google Books & Open Library in parallel with spoiler-free synopses.",
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            color = palette.secondaryText
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                OutlineButton(
                    text = "Import CSV/List",
                    onClick = onImportCsvOrList,
                    palette = palette,
                    icon = Icons.Rounded.UploadFile,
                    height = 48.dp,
                    fontSize = 11
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("e.g., The Vegetarian, Han Kang, Blake Crouch...", fontSize = 13.sp) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { runSearch() }),
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = palette.primaryText,
                        unfocusedTextColor = palette.primaryText,
                        focusedContainerColor = palette.cardSurface,
                        unfocusedContainerColor = palette.cardSurface,
                        cursorColor = palette.accentGold,
                        focusedBorderColor = palette.accentGold,
                        unfocusedBorderColor = palette.hairline(0.4f),
                        focusedPlaceholderColor = palette.secondaryText,
                        unfocusedPlaceholderColor = palette.secondaryText
                    ),
                    modifier = Modifier.weight(1f)
                )
                GoldIconButton(
                    icon = Icons.Rounded.Search,
                    contentDescription = "Search books",
                    onClick = { runSearch() },
                    palette = palette
                )
            }

            if (isSearching) {
                // v2.6: a little flipbook instead of a progress bar; an hourglass if it takes a while.
                if (longSearch) {
                    HourglassLoader(
                        palette = palette,
                        label = "Still searching the stacks…",
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
                    )
                } else {
                    FlipbookLoader(
                        palette = palette,
                        label = "Leafing through the catalogues…",
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                // v3.5.2: with the keyboard up (edge-to-edge does not resize the window) the last results can
                // still be scrolled above it.
                contentPadding = WindowInsets.ime.asPaddingValues(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (combined.isEmpty() && !isSearching) {
                    item {
                        DossierCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                            EmptyShelfIllustration(palette = palette, height = 84.dp)
                            SectionLabel("How it works", palette)
                            Text(
                                if (query.isBlank()) {
                                    "Type a title, author or genre and tap search. Rate a book you've read and your Reading DNA updates instantly."
                                } else {
                                    "Tap the search button to look this up online."
                                },
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                color = palette.secondaryText
                            )
                        }
                    }
                }
                items(combined, key = { it.id }) { book ->
                    val shape = RoundedCornerShape(16.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(palette.cardSurface)
                            .border(1.dp, palette.hairline(0.28f), shape)
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Book3DCover(book, Modifier.width(52.dp).height(76.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                book.title,
                                fontFamily = FontFamily.Serif,
                                fontSize = 15.sp,
                                color = palette.primaryText,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "${book.author} • ${book.style.label} • ${book.pacingCategory().shortTag}",
                                fontSize = 11.sp,
                                color = palette.secondaryText,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (book.ratingSummary.isNotBlank()) {
                                Text(
                                    book.ratingSummary,
                                    fontSize = 10.sp,
                                    color = palette.accentGold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (book.vibe != ShelfVibe.UNRATED) {
                                VerdictSealChip(vibe = book.vibe, palette = palette, modifier = Modifier.padding(top = 2.dp))
                            }
                        }
                        GoldButton(
                            text = if (book.vibe == ShelfVibe.UNRATED) "+ Rate Read" else "Update",
                            onClick = { bookToRate = book },
                            palette = palette,
                            height = 36.dp,
                            fontSize = 11
                        )
                    }
                }
            }
        }
    }

    bookToRate?.let { target ->
        RateBookVibeDialog(
            palette = palette,
            headline = "Rate ${target.title}",
            subtitle = "Adding this rating updates your Reading DNA & recommendations:",
            book = target,
            onDismiss = { bookToRate = null },
            onSelectVibe = { chosenVibe, dnfPct ->
                onAddAndRateBook(target, chosenVibe, dnfPct)
                bookToRate = null
            }
        )
    }
}
