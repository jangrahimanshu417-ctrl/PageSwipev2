package com.pageswipe.app
import androidx.compose.material.icons.rounded.Explore
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Typeface
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.BookmarkAdded
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FlipToBack
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemColors
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import coil.compose.SubcomposeAsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

data class ThemePalette(
    val outerBackdrop: Color,
    val bookCoverFrame: Color,
    val pageSurface: Color,
    val pageSecondary: Color,
    val pageEdgeStack: Color,
    val primaryText: Color,
    val secondaryText: Color,
    val accentGold: Color,
    val accentHighlight: Color,
    val positiveGreen: Color,
    val negativeCrimson: Color
)

fun paletteForTheme(theme: AppVisualTheme): ThemePalette = when (theme) {
    AppVisualTheme.CLEAN_MODERN -> ThemePalette(
        outerBackdrop = Color(0xFFE7E5E0),
        bookCoverFrame = Color(0xFF17253B),
        pageSurface = Color(0xFFFAF8F3),
        pageSecondary = Color(0xFFF0ECE1),
        pageEdgeStack = Color(0xFFD8D0BE),
        primaryText = Color(0xFF18181B),
        secondaryText = Color(0xFF52525B),
        accentGold = Color(0xFFB48327),
        accentHighlight = Color(0xFFE8C468),
        positiveGreen = Color(0xFF166534),
        negativeCrimson = Color(0xFF991B1B)
    )
    AppVisualTheme.VINTAGE_STUDY -> ThemePalette(
        outerBackdrop = Color(0xFF1E1D1B),
        bookCoverFrame = Color(0xFF2B2620),
        pageSurface = Color(0xFFE7E2D8),
        pageSecondary = Color(0xFFD7D0C2),
        pageEdgeStack = Color(0xFFBDB4A2),
        primaryText = Color(0xFF231F1A),
        secondaryText = Color(0xFF544C42),
        accentGold = Color(0xFFA67828),
        accentHighlight = Color(0xFFE5BD66),
        positiveGreen = Color(0xFF1E5631),
        negativeCrimson = Color(0xFF881B1B)
    )
    AppVisualTheme.BOTANICAL -> ThemePalette(
        outerBackdrop = Color(0xFFDDE6D5),
        bookCoverFrame = Color(0xFF2F4A34),
        pageSurface = Color(0xFFF4F7EF),
        pageSecondary = Color(0xFFE4ECDA),
        pageEdgeStack = Color(0xFFC6D4BA),
        primaryText = Color(0xFF1D2B1F),
        secondaryText = Color(0xFF4E6052),
        accentGold = Color(0xFF6B8E3D),
        accentHighlight = Color(0xFFA8C77A),
        positiveGreen = Color(0xFF166534),
        negativeCrimson = Color(0xFF991B1B)
    )
    AppVisualTheme.MIDNIGHT -> ThemePalette(
        outerBackdrop = Color(0xFF0B1220),
        bookCoverFrame = Color(0xFF16233B),
        pageSurface = Color(0xFF1B2A44),
        pageSecondary = Color(0xFF223457),
        pageEdgeStack = Color(0xFF0F1A2E),
        primaryText = Color(0xFFE6ECF7),
        secondaryText = Color(0xFFA9B8D3),
        accentGold = Color(0xFFE2B869),
        accentHighlight = Color(0xFFF4D58A),
        positiveGreen = Color(0xFF4ADE80),
        negativeCrimson = Color(0xFFF87171)
    )
    AppVisualTheme.AMOLED_STARS -> ThemePalette(
        outerBackdrop = Color.Black,
        bookCoverFrame = Color(0xFF0A0A0A),
        pageSurface = Color(0xD90A0A0A),
        pageSecondary = Color(0xFF121212),
        pageEdgeStack = Color(0xFF1A1A1A),
        primaryText = Color(0xFFF5F5F5),
        secondaryText = Color(0xFFA3A3A3),
        accentGold = Color(0xFFAFCBFF),
        accentHighlight = Color(0xFFD6E4FF),
        positiveGreen = Color(0xFF4ADE80),
        negativeCrimson = Color(0xFFF87171)
    )
}

/**
 * Bottom menu colours. Light themes (Vintage Study, Clean & Modern, Botanical) keep the
 * standard look they already had. Dark themes (Midnight Lounge, AMOLED Stars) get bright,
 * high-contrast icons and labels plus an accent-coloured pill behind the selected tab,
 * so the menu no longer disappears into the dark background.
 */
fun isDarkPalette(palette: ThemePalette): Boolean = palette.pageSecondary.luminance() < 0.4f

@Composable
fun bottomNavItemColors(palette: ThemePalette): NavigationBarItemColors =
    if (isDarkPalette(palette)) {
        NavigationBarItemDefaults.colors(
            selectedIconColor = palette.outerBackdrop,
            selectedTextColor = palette.accentHighlight,
            indicatorColor = palette.accentGold,
            unselectedIconColor = palette.primaryText.copy(alpha = 0.82f),
            unselectedTextColor = palette.primaryText.copy(alpha = 0.82f)
        )
    } else {
        NavigationBarItemDefaults.colors()
    }

class MainActivity : ComponentActivity() {
    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val windowSizeClass = calculateWindowSizeClass(this)
            val config = LocalConfiguration.current
            val layoutInfo by WindowInfoTracker.getOrCreate(this)
                .windowLayoutInfo(this)
                .collectAsState(initial = null)
            val foldingFeature = layoutInfo?.displayFeatures
                ?.filterIsInstance<FoldingFeature>()
                ?.firstOrNull()

            val isUnfolded = windowSizeClass.widthSizeClass != WindowWidthSizeClass.Compact ||
                config.screenWidthDp >= 600 ||
                foldingFeature?.isSeparating == true

            PageSwipeV14App(isUnfolded = isUnfolded)
        }
    }
}

@Composable
fun AmbientRainSoundscapeEffect(enabled: Boolean) {
    DisposableEffect(enabled) {
        if (!enabled) {
            onDispose { }
        } else {
            var running = true
            val sampleRate = 16000
            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(2048)

            val track = runCatching {
                @Suppress("DEPRECATION")
                AudioTrack(
                    AudioManager.STREAM_MUSIC,
                    sampleRate,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf,
                    AudioTrack.MODE_STREAM
                )
            }.getOrNull()

            val thread = Thread {
                try {
                    track?.play()
                    val buffer = ShortArray(minBuf / 2)
                    val rng = Random(42)
                    var lowPass = 0.0
                    var phase = 0.0
                    while (running && track != null) {
                        for (i in buffer.indices) {
                            val white = rng.nextDouble(-1.0, 1.0)
                            lowPass = 0.92 * lowPass + 0.08 * white
                            phase += 2.0 * Math.PI * 174.0 / sampleRate
                            val warmHum = sin(phase) * 0.035
                            val sample = ((lowPass * 0.24 + warmHum) * Short.MAX_VALUE)
                                .toInt()
                                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                            buffer[i] = sample.toShort()
                        }
                        track.write(buffer, 0, buffer.size)
                    }
                } catch (_: Exception) {
                }
            }.apply {
                isDaemon = true
                start()
            }

            onDispose {
                running = false
                runCatching {
                    track?.stop()
                    track?.release()
                }
                runCatching { thread.interrupt() }
            }
        }
    }
}

private fun shareExLibrisCardBitmap(
    context: android.content.Context,
    palette: ThemePalette,
    personality: ReadingPersonalityProfile,
    dna: ReadingDnaSnapshot
) {
    runCatching {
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

        canvas.drawText("EX LIBRIS • PAGESWIPE READING DNA", 120f, 175f, goldText)
        canvas.drawText(personality.archetypeTitle, 120f, 265f, titleText)
        canvas.drawText("Blend: ${personality.secondaryBlend}", 120f, 325f, bodyText)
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
        canvas.drawText("Calibrated across ${dna.sampleSize} rated books", 120f, 1050f, bodyText)
        canvas.drawText("PageSwipe Clothbound Studio", 120f, 1210f, goldText)

        val shareDir = File(context.cacheDir, "shared_ex_libris").apply { mkdirs() }
        val file = File(shareDir, "PageSwipe-ExLibris-Card.png")
        FileOutputStream(file).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share Ex Libris Reading DNA Card"))
    }
}

@Composable
fun PageSwipeV14App(isUnfolded: Boolean) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val initialBundle = remember { CompleteProfileVault.loadFromDevice(context) }

    var phase by remember { mutableStateOf(initialBundle.phase) }
    var visualTheme by remember { mutableStateOf(initialBundle.visualTheme) }
    var selectedStyles by remember { mutableStateOf(initialBundle.selectedStyles) }
    var pacingFilter by remember { mutableStateOf(PacingFilter.ALL) }
    var moodFilter by remember { mutableStateOf(MoodContextFilter.ALL) }
    var books by remember { mutableStateOf(initialBundle.books) }
    var baselineDna by remember {
        mutableStateOf(initialBundle.baselineDna ?: ReadingDnaSnapshot.neutralBaseline)
    }

    var activeTab by remember { mutableIntStateOf(0) }
    var discoveryCycle by remember { mutableIntStateOf(0) }
    var isRefreshingDeck by remember { mutableStateOf(false) }
    var ambientAudioEnabled by remember { mutableStateOf(false) }
    var alreadyReadDialogBook by remember { mutableStateOf<BookVolume?>(null) }
    var finishedWantBookPrompt by remember { mutableStateOf<BookVolume?>(null) }
    var statusToast by remember { mutableStateOf("") }

    val palette = remember(visualTheme) { paletteForTheme(visualTheme) }

    AmbientRainSoundscapeEffect(enabled = ambientAudioEnabled)

    LaunchedEffect(phase, visualTheme, selectedStyles, books, baselineDna) {
        CompleteProfileVault.saveToDevice(
            context,
            CompleteProfileVault.AppStateBundle(
                phase = phase,
                visualTheme = visualTheme,
                selectedStyles = selectedStyles,
                books = books,
                baselineDna = baselineDna
            )
        )
    }

    fun mergeNewBooksAtTop(incoming: List<BookVolume>): Int {
        val existingKeys = books.map { "${it.title.lowercase().trim()}|${it.author.lowercase().trim()}" }.toMutableSet()
        val additions = mutableListOf<BookVolume>()
        for (item in incoming) {
            val key = "${item.title.lowercase().trim()}|${item.author.lowercase().trim()}"
            if (existingKeys.add(key)) {
                additions.add(item)
            }
        }
        if (additions.isNotEmpty()) {
            // Prepend newly discovered books so they appear immediately at the top of the deck
            books = additions + books
        }
        return additions.size
    }

    fun loadMoreBooksFromWeb(targetPacing: PacingFilter = pacingFilter) {
        scope.launch {
            isRefreshingDeck = true
            val styleList = selectedStyles.toList().ifEmpty { BookThemeStyle.entries }
            val activeStyle = styleList[discoveryCycle % styleList.size]
            val (queryStr, startOffset) = PublicBookSearchService.nextDiscoveryQuery(
                style = activeStyle,
                pacing = targetPacing,
                cycle = discoveryCycle
            )
            discoveryCycle += 1

            val fetched = PublicBookSearchService.searchBooks(
                query = queryStr,
                defaultStyle = activeStyle,
                startIndex = startOffset,
                maxResults = 16
            )
            val addedCount = mergeNewBooksAtTop(fetched)
            isRefreshingDeck = false
            statusToast = if (addedCount > 0) {
                "Loaded $addedCount fresh books ($queryStr) to top of deck!"
            } else {
                "Refreshed & shuffled top picks in your pool!"
            }
        }
    }

    LaunchedEffect(Unit) {
        // Open Library titles load after the first frame, so the local deck appears instantly.
        delay(1500L)
        if (books.count { it.vibe == ShelfVibe.UNRATED } < 40) {
            loadMoreBooksFromWeb()
        }
    }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                val json = CompleteProfileVault.serializeToJson(
                    CompleteProfileVault.AppStateBundle(
                        phase = phase,
                        visualTheme = visualTheme,
                        selectedStyles = selectedStyles,
                        books = books,
                        baselineDna = baselineDna
                    )
                )
                context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(json) }
                statusToast = "Saved complete Reading Profile & DNA backup!"
            }.onFailure { err ->
                statusToast = "Backup failed: ${err.message ?: "unable to write file"}"
            }
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: error("Empty file")
                val restored = CompleteProfileVault.deserializeFromJson(raw)
                    ?: error("Unrecognized PageSwipe backup format")
                phase = restored.phase
                visualTheme = restored.visualTheme
                selectedStyles = restored.selectedStyles
                books = restored.books
                baselineDna = restored.baselineDna ?: ReadingDnaSnapshot.neutralBaseline
                CompleteProfileVault.saveToDevice(context, restored)
                statusToast = "Restored backup: ${restored.books.count { it.vibe != ShelfVibe.UNRATED }} rated books loaded."
            }.onFailure { err ->
                statusToast = "Restore failed: ${err.message ?: "unable to read file"}"
            }
        }
    }

    val bulkLibraryImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: error("Empty library file")
                val defaultSt = selectedStyles.firstOrNull() ?: BookThemeStyle.EMOTIONAL_HISTORICAL
                val parsed = ExternalLibraryImporter.parseImportedBooks(raw, defaultSt)
                val added = mergeNewBooksAtTop(parsed)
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.outerBackdrop)
    ) {
        if (visualTheme == AppVisualTheme.VINTAGE_STUDY) {
            VintageStudyAtmosphereOverlay()
        }
        if (visualTheme == AppVisualTheme.AMOLED_STARS) {
            StarFieldOverlay()
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(if (isUnfolded) 12.dp else 6.dp)
                .shadow(20.dp, RoundedCornerShape(24.dp))
                .clip(RoundedCornerShape(24.dp))
                .background(palette.bookCoverFrame)
                .border(2.dp, palette.accentGold.copy(alpha = 0.75f), RoundedCornerShape(24.dp))
                .padding(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(end = 3.dp, bottom = 4.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(palette.pageEdgeStack)
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(end = 4.dp, bottom = 5.dp)
                    .shadow(10.dp, RoundedCornerShape(20.dp))
                    .clip(RoundedCornerShape(20.dp))
                    .background(palette.pageSurface)
                    .border(1.dp, palette.accentGold.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
            ) {
                when (phase) {
                    AppPhase.MAIN_STUDIO -> {
                        val recommendations = remember(books, selectedStyles, pacingFilter, moodFilter, baselineDna, discoveryCycle) {
                            ReadingDnaEngine.rankRecommendations(
                                allBooks = books,
                                preferredStyles = selectedStyles,
                                pacingFilter = pacingFilter,
                                moodFilter = moodFilter,
                                baselineDna = baselineDna,
                                discoverySeed = discoveryCycle
                            )
                        }
                        val liveDna = remember(books, baselineDna) {
                            ReadingDnaEngine.computeDna(books, baselineDna)
                        }
                        val personality = remember(liveDna) { ReadingDnaEngine.derivePersonality(liveDna) }
                        val wantList = remember(books) {
                            books.filter { it.vibe == ShelfVibe.WANT_TO_READ }
                                .sortedByDescending { it.isPinnedPriority }
                        }

                        Scaffold(
                            containerColor = Color.Transparent,
                            topBar = {
                                StudioTopBar(
                                    palette = palette,
                                    visualTheme = visualTheme,
                                    ambientAudioEnabled = ambientAudioEnabled,
                                    statusMessage = statusToast,
                                    onClearStatus = { statusToast = "" },
                                    onToggleAmbientAudio = {
                                        ambientAudioEnabled = !ambientAudioEnabled
                                        statusToast = if (ambientAudioEnabled) {
                                            "Ambient rain soundscape active"
                                        } else {
                                            "Ambient soundscape paused"
                                        }
                                    },
                                    onCycleTheme = {
                                        visualTheme = AppVisualTheme.entries[(visualTheme.ordinal + 1) % AppVisualTheme.entries.size]
                                    },
                                    onSaveBackup = {
                                        exportBackupLauncher.launch("PageSwipe-ReadingProfile-Backup.json")
                                    },
                                    onLoadBackup = {
                                        importBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                                    }
                                )
                            },
                            bottomBar = {
                                NavigationBar(containerColor = palette.pageSecondary) {
                                    val navColors = bottomNavItemColors(palette)
                                    NavigationBarItem(
                                        selected = activeTab == 0,
                                        colors = navColors,
                                        onClick = { activeTab = 0 },
                                        icon = { Icon(Icons.Rounded.AutoStories, contentDescription = null) },
                                        label = { Text("For You (${recommendations.size})", fontWeight = FontWeight.Bold, fontSize = 11.sp) }
                                    )
                                    NavigationBarItem(
                                        selected = activeTab == 1,
                                        colors = navColors,
                                        onClick = { activeTab = 1 },
                                        icon = { Icon(Icons.Rounded.Psychology, contentDescription = null) },
                                        label = { Text("Reading DNA", fontWeight = FontWeight.Bold, fontSize = 11.sp) }
                                    )
                                    NavigationBarItem(
                                        selected = activeTab == 2,
                                        colors = navColors,
                                        onClick = { activeTab = 2 },
                                        icon = { Icon(Icons.Rounded.Explore, contentDescription = null) },
                                        label = { Text("Matchmaker", fontWeight = FontWeight.Bold, fontSize = 11.sp) }
                                    )
                                    NavigationBarItem(
                                        selected = activeTab == 3,
                                        colors = navColors,
                                        onClick = { activeTab = 3 },
                                        icon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                                        label = { Text("Add Books", fontWeight = FontWeight.Bold, fontSize = 11.sp) }
                                    )
                                    NavigationBarItem(
                                        selected = activeTab == 4,
                                        colors = navColors,
                                        onClick = { activeTab = 4 },
                                        icon = { Icon(Icons.Rounded.BookmarkAdded, contentDescription = null) },
                                        label = { Text("Bookshelf (${wantList.size})", fontWeight = FontWeight.Bold, fontSize = 11.sp) }
                                    )
                                }
                            }
                        ) { innerPadding ->
                            Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                                when (activeTab) {
                                    0 -> ForYouRecommendationsTab(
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
                                        recommendations = recommendations,
                                        isRefreshing = isRefreshingDeck,
                                        onPullRefresh = { loadMoreBooksFromWeb(pacingFilter) },
                                        onWantToRead = { book ->
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            books = books.map {
                                                if (it.id == book.id) it.copy(vibe = ShelfVibe.WANT_TO_READ) else it
                                            }
                                        },
                                        onNotInterested = { book ->
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            books = books.map {
                                                if (it.id == book.id) it.copy(isDismissed = true) else it
                                            }
                                        },
                                        onAlreadyRead = { book ->
                                            alreadyReadDialogBook = book
                                        },
                                        onResetDismissed = {
                                            books = books.map { it.copy(isDismissed = false) }
                                            discoveryCycle += 1
                                        }
                                    )

                                    1 -> ReadingDnaAndPersonalityTab(
                                        palette = palette,
                                        baselineDna = baselineDna,
                                        onChangeBaseline = { updatedBase ->
                                            baselineDna = updatedBase
                                        },
                                        liveDna = liveDna,
                                        personality = personality,
                                        ratedBooks = books.filter { it.vibe != ShelfVibe.UNRATED },
                                        onShareExLibris = {
                                            shareExLibrisCardBitmap(context, palette, personality, liveDna)
                                        },
                                        onSaveBackup = {
                                            exportBackupLauncher.launch("PageSwipe-ReadingProfile-Backup.json")
                                        },
                                        onGoToRecommendations = { activeTab = 0 }
                                    )

                                    2 -> MatchmakerTab(
                                        palette = palette,
                                        isUnfolded = isUnfolded,
                                        books = books,
                                        onWantToRead = { book ->
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            books = books.map {
                                                if (it.id == book.id) it.copy(vibe = ShelfVibe.WANT_TO_READ) else it
                                            }
                                        },
                                        onNotInterested = { book ->
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            books = books.map {
                                                if (it.id == book.id) it.copy(isDismissed = true) else it
                                            }
                                        },
                                        onAlreadyRead = { book ->
                                            alreadyReadDialogBook = book
                                        }
                                    )

                                    3 -> PostCalibrationSearchAndAddTab(
                                        palette = palette,
                                        existingBooks = books,
                                        defaultStyle = selectedStyles.firstOrNull() ?: BookThemeStyle.FICTION_MAGIC,
                                        onImportCsvOrList = {
                                            bulkLibraryImportLauncher.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain", "text/html", "*/*"))
                                        },
                                        onAddAndRateBook = { newBook, vibe, dnfPct ->
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            val existingIdx = books.indexOfFirst {
                                                it.title.equals(newBook.title, ignoreCase = true)
                                            }
                                            books = if (existingIdx >= 0) {
                                                books.mapIndexed { idx, b ->
                                                    if (idx == existingIdx) b.copy(vibe = vibe, dnfPercent = dnfPct, isDismissed = false) else b
                                                }
                                            } else {
                                                listOf(newBook.copy(vibe = vibe, dnfPercent = dnfPct, isUserAdded = true)) + books
                                            }
                                            statusToast = "Added ${newBook.title} — Reading DNA updated!"
                                        }
                                    )

                                    4 -> WantToReadShelfTab(
                                        palette = palette,
                                        wantBooks = wantList,
                                        onTogglePinPriority = { id ->
                                            books = books.map {
                                                if (it.id == id) it.copy(isPinnedPriority = !it.isPinnedPriority) else it
                                            }
                                        },
                                        onMarkFinishedAndRate = { book ->
                                            finishedWantBookPrompt = book
                                        },
                                        onRemoveFromWant = { id ->
                                            books = books.map {
                                                if (it.id == id) it.copy(vibe = ShelfVibe.UNRATED, completed = false, isPinnedPriority = false) else it
                                            }
                                        },
                                        onOpenInPlayBooks = { book ->
                                            val q = Uri.encode("${book.title} ${book.author}")
                                            context.startActivity(
                                                Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/search?q=$q&c=books"))
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    alreadyReadDialogBook?.let { target ->
        RateBookVibeDialog(
            palette = palette,
            headline = "Already Read / Tried: ${target.title}",
            subtitle = "How was it? This immediately updates your Reading DNA & suggestions:",
            onDismiss = { alreadyReadDialogBook = null },
            onSelectVibe = { chosenVibe, dnfPct ->
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                books = books.map {
                    if (it.id == target.id) it.copy(vibe = chosenVibe, dnfPercent = dnfPct, isDismissed = false) else it
                }
                statusToast = "Reading DNA updated from ${target.title}!"
                alreadyReadDialogBook = null
            }
        )
    }

    finishedWantBookPrompt?.let { target ->
        RateBookVibeDialog(
            palette = palette,
            headline = "Finished ${target.title}!",
            subtitle = "Rate how it felt so your Reading DNA evolves with every finished book:",
            onDismiss = { finishedWantBookPrompt = null },
            onSelectVibe = { chosenVibe, dnfPct ->
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                books = books.map {
                    if (it.id == target.id) it.copy(vibe = chosenVibe, dnfPercent = dnfPct, completed = chosenVibe != ShelfVibe.DNF) else it
                }
                statusToast = "Updated shelf & Reading DNA!"
                finishedWantBookPrompt = null
            }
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
fun VintageStudyAtmosphereOverlay() {
    Canvas(modifier = Modifier.fillMaxSize()) {
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0x55F59E0B), Color(0x22B45309), Color.Transparent),
                center = Offset(size.width * 0.15f, size.height * 0.12f),
                radius = size.width * 0.55f
            ),
            radius = size.width * 0.55f,
            center = Offset(size.width * 0.15f, size.height * 0.12f)
        )
        val vinylCenter = Offset(size.width * 0.88f, size.height * 0.88f)
        for (r in 40..180 step 18) {
            drawCircle(
                color = Color(0x28D6D3D1),
                radius = r.dp.toPx(),
                center = vinylCenter,
                style = Stroke(width = 1.dp.toPx())
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MatchmakerTab(
    palette: ThemePalette,
    isUnfolded: Boolean,
    books: List<BookVolume>,
    onWantToRead: (BookVolume) -> Unit,
    onNotInterested: (BookVolume) -> Unit,
    onAlreadyRead: (BookVolume) -> Unit
) {
    val paces = listOf(PacingFilter.SLOW_BURN, PacingFilter.FAST, PacingFilter.BREAKNECK)
    var pace by remember { mutableStateOf(PacingFilter.FAST) }
    var genre by remember { mutableStateOf<BookThemeStyle?>(null) }
    var shuffleSeed by remember { mutableIntStateOf(0) }

    val pool = remember(books, pace, genre) { OnePickMatchmaker.eligible(books, pace, genre) }
    val pick = remember(pool, shuffleSeed) { pool.randomOrNull() }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("MATCHMAKER • ONE PICK", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = palette.accentGold, letterSpacing = 1.sp)
        Text("Pick your pace and genre", fontFamily = FontFamily.Serif, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = palette.primaryText)

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            paces.forEach { option ->
                MatchmakerChip(
                    label = option.label,
                    selected = option == pace,
                    palette = palette,
                    onClick = { pace = option }
                )
            }
        }

        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            MatchmakerChip(label = "Surprise me", selected = genre == null, palette = palette, onClick = { genre = null })
            BookThemeStyle.entries.forEach { style ->
                MatchmakerChip(
                    label = "${style.emoji} ${style.label}",
                    selected = genre == style,
                    palette = palette,
                    onClick = { genre = style }
                )
            }
        }

        if (pick == null) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text("No unrated book fits this pace and genre yet.", fontFamily = FontFamily.Serif, fontSize = 18.sp, color = palette.primaryText)
                Spacer(Modifier.height(6.dp))
                Text("Try another combination, or load more books from Add Books.", fontSize = 12.sp, color = palette.secondaryText)
            }
        } else {
            Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                BookSwipe3DDeckCard(
                    palette = palette,
                    isUnfolded = isUnfolded,
                    book = pick,
                    nextBook = pool.firstOrNull { it.id != pick.id },
                    badgeText = "${pick.style.emoji} ${pick.style.label} • ${pick.pacingCategory().shortTag}",
                    matchNote = OnePickMatchmaker.reason(pick, pace),
                    onSwipeRight = { onWantToRead(pick) },
                    onSwipeLeft = { onNotInterested(pick) },
                    modifier = Modifier.weight(1f).fillMaxWidth()
                )

                ThreeOptionActionButtons(
                    palette = palette,
                    onNotInterested = { onNotInterested(pick) },
                    onAlreadyRead = { onAlreadyRead(pick) },
                    onWantToRead = { onWantToRead(pick) }
                )

                if (pool.size > 1) {
                    OutlinedButton(
                        onClick = { shuffleSeed += 1 },
                        border = BorderStroke(1.dp, palette.accentGold),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Show me another pick", color = palette.primaryText, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun MatchmakerChip(label: String, selected: Boolean, palette: ThemePalette, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        color = if (selected) palette.bookCoverFrame else palette.pageSecondary,
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, if (selected) palette.accentHighlight else palette.accentGold.copy(alpha = 0.35f))
    ) {
        Text(
            label,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) palette.accentHighlight else palette.primaryText
        )
    }
}

@Composable
fun StudioTopBar(
    palette: ThemePalette,
    visualTheme: AppVisualTheme,
    ambientAudioEnabled: Boolean,
    statusMessage: String,
    onClearStatus: () -> Unit,
    onToggleAmbientAudio: () -> Unit,
    onCycleTheme: () -> Unit,
    onSaveBackup: () -> Unit,
    onLoadBackup: () -> Unit
) {
    Column {
        Surface(color = palette.pageSecondary, shadowElevation = 3.dp) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("PageSwipe", fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 19.sp, color = palette.primaryText)
                    Text(visualTheme.label, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = palette.accentGold)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onToggleAmbientAudio, modifier = Modifier.size(34.dp)) {
                        Icon(
                            if (ambientAudioEnabled) Icons.Rounded.Headphones else Icons.Rounded.VolumeOff,
                            contentDescription = "Ambient Reading Rain",
                            tint = if (ambientAudioEnabled) palette.positiveGreen else palette.primaryText,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(onClick = onCycleTheme, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Rounded.Palette, contentDescription = "Switch Theme", tint = palette.primaryText, modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onSaveBackup, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Rounded.SaveAlt, contentDescription = "Save Local Backup", tint = palette.primaryText, modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onLoadBackup, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Rounded.UploadFile, contentDescription = "Restore Backup", tint = palette.primaryText, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        if (statusMessage.isNotBlank()) {
            Surface(color = Color(0xFFFEF3C7), modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(statusMessage, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF92400E), modifier = Modifier.weight(1f))
                    TextButton(onClick = onClearStatus, contentPadding = PaddingValues(0.dp)) {
                        Text("OK", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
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
    isRefreshing: Boolean,
    onPullRefresh: () -> Unit,
    onWantToRead: (BookVolume) -> Unit,
    onNotInterested: (BookVolume) -> Unit,
    onAlreadyRead: (BookVolume) -> Unit,
    onResetDismissed: () -> Unit
) {
    val top = recommendations.firstOrNull()
    val next = recommendations.getOrNull(1)

    Column(
        modifier = Modifier.fillMaxSize().padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BookThemeStyle.entries.forEach { st ->
                val active = st in selectedStyles
                FilterChip(
                    selected = active,
                    onClick = { onToggleStyle(st) },
                    label = { Text("${st.emoji} ${st.label}", fontSize = 11.sp, fontWeight = FontWeight.SemiBold) }
                )
            }
            OutlinedButton(
                onClick = onPullRefresh,
                border = BorderStroke(1.dp, palette.accentGold),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                modifier = Modifier.height(32.dp)
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(14.dp), tint = palette.primaryText)
                Spacer(Modifier.width(4.dp))
                Text("New Picks", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = palette.primaryText)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Pacing:", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = palette.secondaryText)
            PacingFilter.entries.forEach { pf ->
                FilterChip(
                    selected = pacingFilter == pf,
                    onClick = { onSelectPacing(pf) },
                    label = { Text(pf.label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold) }
                )
            }
            Spacer(Modifier.width(6.dp))
            Text("Mood:", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = palette.secondaryText)
            MoodContextFilter.entries.forEach { mf ->
                FilterChip(
                    selected = moodFilter == mf,
                    onClick = { onSelectMood(mf) },
                    label = { Text(mf.label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold) }
                )
            }
        }

        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onPullRefresh,
            modifier = Modifier.weight(1f).fillMaxWidth()
        ) {
            if (top == null) {
                Column(
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text("Swipe down or load new books!", fontFamily = FontFamily.Serif, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = palette.primaryText)
                    Spacer(Modifier.height(6.dp))
                    Text("No remaining books match this exact style + pacing + mood filter right now.", fontSize = 12.sp, color = palette.secondaryText)
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = onPullRefresh,
                        colors = ButtonDefaults.buttonColors(containerColor = palette.bookCoverFrame, contentColor = palette.accentHighlight)
                    ) {
                        Text("Load New Books Online", fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = {
                            onSelectPacing(PacingFilter.ALL)
                            onSelectMood(MoodContextFilter.ALL)
                            onResetDismissed()
                        },
                        border = BorderStroke(1.dp, palette.accentGold)
                    ) {
                        Text("Reset Filters & Bring Back Skipped", fontWeight = FontWeight.Bold, fontSize = 11.sp, color = palette.primaryText)
                    }
                }
            } else {
                Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val seriesTag = if (top.isNextInSeries) " • Next in Series" else ""
                    BookSwipe3DDeckCard(
                        palette = palette,
                        isUnfolded = isUnfolded,
                        book = top.book,
                        nextBook = next?.book,
                        badgeText = "${top.book.style.emoji} ${top.book.pacingCategory().shortTag} • ${top.matchPercent}% Match$seriesTag",
                        matchNote = top.reason,
                        onSwipeRight = { onWantToRead(top.book) },
                        onSwipeLeft = { onNotInterested(top.book) },
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    )

                    ThreeOptionActionButtons(
                        palette = palette,
                        onNotInterested = { onNotInterested(top.book) },
                        onAlreadyRead = { onAlreadyRead(top.book) },
                        onWantToRead = { onWantToRead(top.book) }
                    )
                }
            }
        }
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
    onGoToRecommendations: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Surface(
                color = palette.bookCoverFrame,
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.5.dp, palette.accentGold),
                modifier = Modifier.fillMaxWidth().shadow(8.dp, RoundedCornerShape(20.dp))
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("YOUR READING PERSONALITY", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = palette.accentHighlight, letterSpacing = 1.4.sp)
                        OutlinedButton(
                            onClick = onShareExLibris,
                            border = BorderStroke(1.dp, palette.accentHighlight),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                            modifier = Modifier.height(28.dp)
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null, tint = palette.accentHighlight, modifier = Modifier.size(13.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Ex Libris Card", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = palette.accentHighlight)
                        }
                    }
                    Text(personality.archetypeTitle, fontFamily = FontFamily.Serif, fontSize = 23.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Text("Secondary Blend: ${personality.secondaryBlend}", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.accentHighlight)
                    HorizontalDivider(color = Color.White.copy(alpha = 0.15f))
                    Text(personality.scientificSummary, fontSize = 13.sp, lineHeight = 19.sp, color = Color.White.copy(alpha = 0.92f))
                    Text(personality.readerInsight, fontSize = 11.sp, lineHeight = 16.sp, color = Color.White.copy(alpha = 0.7f))
                }
            }
        }

        // Visual Mini-Spine Bookshelf of Loved & Liked Books
        val shelfBooks = ratedBooks.filter { it.vibe == ShelfVibe.LOVED || it.vibe == ShelfVibe.GOOD }
        if (shelfBooks.isNotEmpty()) {
            item {
                Surface(
                    color = palette.pageSecondary,
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, palette.accentGold.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("YOUR CLOTHBOUND BOOKSHELF (${shelfBooks.size} FAVORITES)", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = palette.accentGold, letterSpacing = 1.1.sp)
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.Bottom
                        ) {
                            shelfBooks.take(24).forEach { sb ->
                                val spineHeight = (88 + (sb.pages / 22)).coerceIn(92, 126).dp
                                Box(
                                    modifier = Modifier
                                        .width(26.dp)
                                        .height(spineHeight)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(sb.bindingColor)
                                        .border(1.dp, sb.foilColor.copy(alpha = 0.8f), RoundedCornerShape(4.dp))
                                        .padding(vertical = 6.dp, horizontal = 2.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        sb.title.take(14),
                                        fontSize = 8.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = sb.foilColor,
                                        maxLines = 4,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Surface(
                color = palette.pageSecondary,
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, palette.accentGold.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            Text("BASELINE DNA CONTROLS", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = palette.accentGold, letterSpacing = 1.1.sp)
                            Text("Adjust baseline sliders to shift DNA & For You rankings live", fontSize = 11.sp, color = palette.secondaryText)
                        }
                        TextButton(onClick = { onChangeBaseline(ReadingDnaSnapshot.neutralBaseline) }) {
                            Text("Reset 50%", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = palette.accentGold)
                        }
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
        }

        item {
            Surface(
                color = palette.pageSecondary,
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, palette.accentGold.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            Text("YOUR READING DNA (BASELINE VS. LIVE)", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = palette.accentGold, letterSpacing = 1.1.sp)
                            Text("Calculated across all ${liveDna.sampleSize} rated books", fontSize = 12.sp, color = palette.secondaryText)
                        }
                        Surface(color = palette.bookCoverFrame, shape = CircleShape) {
                            Text(
                                "${liveDna.sampleSize} Rated",
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = palette.accentHighlight
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(10.dp).clip(CircleShape).background(Color.Gray))
                            Spacer(Modifier.width(6.dp))
                            Text("Baseline (${baselineDna.pacingMomentum}% mom)", fontSize = 11.sp, color = palette.secondaryText)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(10.dp).clip(CircleShape).background(palette.positiveGreen))
                            Spacer(Modifier.width(6.dp))
                            Text("Live Calibrated DNA", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = palette.primaryText)
                        }
                    }

                    ReadingDnaRadarCanvas(
                        baseline = baselineDna,
                        current = liveDna,
                        accentColor = palette.positiveGreen,
                        gridColor = palette.primaryText.copy(alpha = 0.2f),
                        modifier = Modifier.fillMaxWidth().height(230.dp)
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
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryText, modifier = Modifier.weight(1f))
                                Text(
                                    "$beforeVal% -> $afterVal% (${if (delta >= 0) "+$delta%" else "$delta%"})",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (delta >= 0) palette.positiveGreen else palette.negativeCrimson
                                )
                            }
                            LinearProgressIndicator(
                                progress = { afterVal / 100f },
                                color = palette.positiveGreen,
                                trackColor = palette.pageSurface,
                                modifier = Modifier.fillMaxWidth().height(7.dp).clip(CircleShape)
                            )
                        }
                    }
                }
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onGoToRecommendations,
                    colors = ButtonDefaults.buttonColors(containerColor = palette.bookCoverFrame, contentColor = palette.accentHighlight),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Text("See Recommendations", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = onSaveBackup,
                    border = BorderStroke(1.5.dp, palette.accentGold),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Icon(Icons.Rounded.SaveAlt, contentDescription = null, modifier = Modifier.size(16.dp), tint = palette.primaryText)
                    Spacer(Modifier.width(6.dp))
                    Text("Save Local Backup", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = palette.primaryText)
                }
            }
        }

        if (ratedBooks.isNotEmpty()) {
            item {
                Text("ALL RATED & SAVED BOOKS (${ratedBooks.size})", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = palette.accentGold, letterSpacing = 1.sp)
            }
            items(ratedBooks, key = { it.id }) { b ->
                Surface(
                    color = palette.pageSecondary,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Book3DCover(b, Modifier.width(42.dp).height(62.dp))
                        Column(Modifier.weight(1f)) {
                            Text(b.title, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = palette.primaryText)
                            Text("${b.author} • ${b.style.label}", fontSize = 11.sp, color = palette.secondaryText)
                        }
                        val badgeLabel = if (b.vibe == ShelfVibe.DNF && b.dnfPercent != null) {
                            "DNF @ ${b.dnfPercent}%"
                        } else {
                            b.vibe.shortBadge
                        }
                        Surface(color = Color(0xFFFEF3C7), shape = RoundedCornerShape(8.dp)) {
                            Text(
                                badgeLabel,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF92400E)
                            )
                        }
                    }
                }
            }
        }
    }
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
            Text(label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = textColor)
            Text("$value%", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = accentColor)
        }
        Slider(
            value = value.toFloat(),
            onValueChange = onValueChange,
            valueRange = 15f..95f
        )
    }
}

@Composable
fun ReadingDnaRadarCanvas(
    baseline: ReadingDnaSnapshot,
    current: ReadingDnaSnapshot,
    accentColor: Color,
    gridColor: Color,
    modifier: Modifier = Modifier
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
        drawPath(basePath, color = Color.Gray.copy(alpha = 0.25f))
        drawPath(basePath, color = Color.Gray, style = Stroke(width = 2.dp.toPx()))

        val curPath = polygonFor(current)
        drawPath(curPath, color = accentColor.copy(alpha = 0.30f))
        drawPath(curPath, color = accentColor, style = Stroke(width = 3.dp.toPx()))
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
    var query by remember { mutableStateOf("") }
    var isSearching by remember { mutableStateOf(false) }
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

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("SEARCH ANY BOOK (MULTI-SOURCE)", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = palette.accentGold, letterSpacing = 1.2.sp)
                Text(
                    "Searches Google Books & Open Library in parallel with spoiler-free synopses.",
                    fontSize = 11.sp,
                    color = palette.secondaryText
                )
            }
            OutlinedButton(
                onClick = onImportCsvOrList,
                border = BorderStroke(1.dp, palette.accentGold),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                shape = RoundedCornerShape(10.dp)
            ) {
                Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(14.dp), tint = palette.primaryText)
                Spacer(Modifier.width(4.dp))
                Text("Import CSV/List", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = palette.primaryText)
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("e.g., The Vegetarian, Han Kang, Blake Crouch...", fontSize = 13.sp) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = {
                    scope.launch {
                        isSearching = true
                        searchResults = PublicBookSearchService.searchBooks(query, defaultStyle, 0, 18)
                        isSearching = false
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = palette.bookCoverFrame, contentColor = palette.accentHighlight),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.height(54.dp)
            ) {
                Icon(Icons.Rounded.Search, contentDescription = null)
            }
        }

        if (isSearching) {
            LinearProgressIndicator(color = palette.accentGold, modifier = Modifier.fillMaxWidth())
        }

        val combined = remember(localMatches, searchResults) {
            val seenKeys = mutableSetOf<String>()
            val out = mutableListOf<BookVolume>()
            (localMatches + searchResults).forEach { b ->
                val key = "${b.title.lowercase().trim()}|${b.author.lowercase().trim()}"
                if (seenKeys.add(key)) out.add(b)
            }
            out
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(combined, key = { it.id }) { book ->
                Surface(
                    color = palette.pageSecondary,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, palette.accentGold.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Book3DCover(book, Modifier.width(52.dp).height(76.dp))
                        Column(Modifier.weight(1f)) {
                            Text(book.title, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = palette.primaryText)
                            Text("${book.author} • ${book.style.label} • ${book.pacingCategory().shortTag}", fontSize = 11.sp, color = palette.secondaryText)
                            if (book.ratingSummary.isNotBlank()) {
                                Text(book.ratingSummary, fontSize = 10.sp, color = palette.accentGold, fontWeight = FontWeight.SemiBold)
                            }
                            if (book.vibe != ShelfVibe.UNRATED) {
                                Text("Current rating: ${book.vibe.shortBadge}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = palette.positiveGreen)
                            }
                        }
                        Button(
                            onClick = { bookToRate = book },
                            colors = ButtonDefaults.buttonColors(containerColor = palette.bookCoverFrame, contentColor = palette.accentHighlight),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(if (book.vibe == ShelfVibe.UNRATED) "+ Rate Read" else "Update", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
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
            onDismiss = { bookToRate = null },
            onSelectVibe = { chosenVibe, dnfPct ->
                onAddAndRateBook(target, chosenVibe, dnfPct)
                bookToRate = null
            }
        )
    }
}

@Composable
fun WantToReadShelfTab(
    palette: ThemePalette,
    wantBooks: List<BookVolume>,
    onTogglePinPriority: (String) -> Unit,
    onMarkFinishedAndRate: (BookVolume) -> Unit,
    onRemoveFromWant: (String) -> Unit,
    onOpenInPlayBooks: (BookVolume) -> Unit
) {
    if (wantBooks.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text(
                "Swipe right (Want to Read) on any book in the deck or For You to save it here.",
                color = palette.secondaryText,
                fontSize = 14.sp
            )
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(wantBooks, key = { it.id }) { b ->
            val estHours = "%.1f".format((b.pages / 48.0).coerceAtLeast(1.0))
            Surface(
                color = if (b.isPinnedPriority) Color(0xFFFEF3C7) else palette.pageSecondary,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(if (b.isPinnedPriority) 1.5.dp else 1.dp, palette.accentGold.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth().shadow(4.dp, RoundedCornerShape(14.dp))
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Book3DCover(b, Modifier.width(56.dp).height(84.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (b.isPinnedPriority) {
                            Text("UP NEXT • PINNED", fontSize = 9.sp, fontWeight = FontWeight.Black, color = Color(0xFF92400E), letterSpacing = 1.sp)
                        }
                        Text(
                            b.title,
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = palette.primaryText,
                            textDecoration = if (b.completed) TextDecoration.LineThrough else null
                        )
                        Text("${b.author} • ${b.pages}p (~${estHours}h) • ${b.pacingCategory().label}", fontSize = 11.sp, color = palette.secondaryText)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Button(
                                onClick = { onMarkFinishedAndRate(b) },
                                colors = ButtonDefaults.buttonColors(containerColor = palette.positiveGreen, contentColor = Color.White),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text("Finished & Rate", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = { onOpenInPlayBooks(b) },
                                border = BorderStroke(1.dp, palette.accentGold),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text("Find Book", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = palette.primaryText)
                            }
                        }
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        IconButton(onClick = { onTogglePinPriority(b.id) }, modifier = Modifier.size(34.dp)) {
                            Icon(
                                Icons.Rounded.PushPin,
                                contentDescription = "Pin Up Next",
                                tint = if (b.isPinnedPriority) palette.accentGold else palette.secondaryText,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(onClick = { onRemoveFromWant(b.id) }, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = palette.secondaryText, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ThreeOptionActionButtons(
    palette: ThemePalette,
    onNotInterested: () -> Unit,
    onAlreadyRead: () -> Unit,
    onWantToRead: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
    ) {
        OutlinedButton(
            onClick = onNotInterested,
            border = BorderStroke(1.5.dp, palette.negativeCrimson),
            shape = RoundedCornerShape(14.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
            modifier = Modifier.height(50.dp)
        ) {
            Text("Not Interested", color = palette.negativeCrimson, fontWeight = FontWeight.Bold, fontSize = 11.sp, maxLines = 1)
        }

        OutlinedButton(
            onClick = onAlreadyRead,
            border = BorderStroke(1.5.dp, palette.accentGold),
            colors = ButtonDefaults.outlinedButtonColors(containerColor = Color(0xFFFEF3C7)),
            shape = RoundedCornerShape(14.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
            modifier = Modifier.height(50.dp)
        ) {
            Text("Already Read", color = Color(0xFF92400E), fontWeight = FontWeight.Bold, fontSize = 11.sp, maxLines = 1)
        }

        Button(
            onClick = onWantToRead,
            colors = ButtonDefaults.buttonColors(containerColor = palette.bookCoverFrame, contentColor = palette.accentHighlight),
            shape = RoundedCornerShape(14.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            modifier = Modifier.height(50.dp)
        ) {
            Text("Want to Read", fontWeight = FontWeight.Bold, fontSize = 11.sp, maxLines = 1)
        }
    }
}

@Composable
fun RateBookVibeDialog(
    palette: ThemePalette,
    headline: String,
    subtitle: String,
    onDismiss: () -> Unit,
    onSelectVibe: (ShelfVibe, Int?) -> Unit
) {
    var showDnfSlider by remember { mutableStateOf(false) }
    var dnfPercent by remember { mutableIntStateOf(30) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.pageSurface,
        title = { Text(headline, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, color = palette.primaryText) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(subtitle, fontSize = 12.sp, color = palette.secondaryText)
                listOf(
                    ShelfVibe.LOVED to "🔥 Hooked! — couldn't put it down",
                    ShelfVibe.GOOD to "☕ Worth It! — solid read",
                    ShelfVibe.TOO_SLOW to "🐢 Too Slow for Me!"
                ).forEach { (vibe, label) ->
                    OutlinedButton(
                        onClick = { onSelectVibe(vibe, null) },
                        border = BorderStroke(1.dp, palette.accentGold),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.primaryText)
                    }
                }

                OutlinedButton(
                    onClick = { showDnfSlider = !showDnfSlider },
                    border = BorderStroke(1.dp, palette.negativeCrimson),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("🛑 Stopped Midway (Log DNF %)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.negativeCrimson)
                }

                if (showDnfSlider) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(palette.pageSecondary, RoundedCornerShape(10.dp))
                            .padding(10.dp)
                    ) {
                        Text("Stopped reading around $dnfPercent%:", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = palette.primaryText)
                        Slider(
                            value = dnfPercent.toFloat(),
                            onValueChange = { dnfPercent = it.toInt() },
                            valueRange = 5f..85f
                        )
                        Button(
                            onClick = { onSelectVibe(ShelfVibe.DNF, dnfPercent) },
                            colors = ButtonDefaults.buttonColors(containerColor = palette.negativeCrimson, contentColor = Color.White),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Save DNF @ $dnfPercent%", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = palette.secondaryText) }
        }
    )
}

@Composable
fun Book3DCover(
    book: BookVolume,
    modifier: Modifier = Modifier,
    sheenProgress: Float = 0.25f
) {
    val coverUrl = remember(book.id, book.customCoverUrl, book.isbn) { book.resolvedCoverUrl() }
    val pageThickness = (4 + (book.pages / 140)).coerceIn(4, 10).dp
    Box(
        modifier = modifier.shadow(12.dp, RoundedCornerShape(topStart = 4.dp, bottomStart = 4.dp, topEnd = 10.dp, bottomEnd = 10.dp))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = pageThickness, top = 2.dp)
                .clip(RoundedCornerShape(topEnd = 10.dp, bottomEnd = 10.dp))
                .background(Brush.horizontalGradient(listOf(Color(0xFFC4B596), Color(0xFFF7F1E3), Color(0xFFD9CCB0))))
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(end = pageThickness + 1.dp, bottom = 3.dp)
                .clip(RoundedCornerShape(topStart = 4.dp, bottomStart = 4.dp, topEnd = 8.dp, bottomEnd = 8.dp))
                .background(book.bindingColor)
                .border(1.dp, book.foilColor.copy(alpha = 0.75f), RoundedCornerShape(topStart = 4.dp, bottomStart = 4.dp, topEnd = 8.dp, bottomEnd = 8.dp))
        ) {
            if (coverUrl != null) {
                SubcomposeAsyncImage(
                    model = coverUrl,
                    contentDescription = book.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    loading = { FallbackSpine(book) },
                    error = { FallbackSpine(book) }
                )
            } else {
                FallbackSpine(book)
            }
            val sheenCenter = sheenProgress.coerceIn(0.15f, 0.85f)
            Box(
                modifier = Modifier.fillMaxSize().background(
                    Brush.horizontalGradient(
                        0.0f to Color.Black.copy(alpha = 0.45f),
                        0.08f to Color.White.copy(alpha = 0.22f),
                        0.14f to Color.Black.copy(alpha = 0.25f),
                        sheenCenter to Color.White.copy(alpha = 0.14f),
                        1.0f to Color.Black.copy(alpha = 0.22f)
                    )
                )
            )
        }
    }
}

@Composable
fun FallbackSpine(book: BookVolume) {
    Column(
        modifier = Modifier.fillMaxSize().background(book.bindingColor).padding(10.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Text(book.title, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color(0xFFF7F1E3), maxLines = 4, overflow = TextOverflow.Ellipsis)
        Text(book.author, fontSize = 10.sp, color = book.foilColor, maxLines = 2)
    }
}

@Composable
fun BookSwipe3DDeckCard(
    palette: ThemePalette,
    isUnfolded: Boolean,
    book: BookVolume,
    nextBook: BookVolume?,
    badgeText: String,
    matchNote: String?,
    onSwipeRight: () -> Unit,
    onSwipeLeft: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val offsetX = remember(book.id) { Animatable(0f) }
    var showReviews by remember(book.id) { mutableStateOf(false) }
    var isCoverFlipped by remember(book.id) { mutableStateOf(false) }
    val flipAngle by animateFloatAsState(
        targetValue = if (isCoverFlipped) 180f else 0f,
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "coverFlip"
    )

    fun flyOff(right: Boolean) {
        scope.launch {
            offsetX.animateTo(
                targetValue = if (right) 1450f else -1450f,
                animationSpec = tween(durationMillis = 310, easing = FastOutSlowInEasing)
            )
            if (right) onSwipeRight() else onSwipeLeft()
        }
    }

    val x = offsetX.value
    val ratio = (kotlin.math.abs(x) / 550f).coerceIn(0f, 1f)
    val (greenFlag, redFlag) = remember(book.id) { book.greenAndRedFlags() }

    Box(modifier = modifier) {
        if (nextBook != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .graphicsLayer {
                        val s = 0.94f + (ratio * 0.06f)
                        scaleX = s
                        scaleY = s
                        translationY = 14f * (1f - ratio)
                    }
                    .shadow(6.dp, RoundedCornerShape(22.dp))
                    .clip(RoundedCornerShape(22.dp))
                    .background(palette.pageSecondary)
                    .border(1.dp, palette.accentGold.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationX = x
                    rotationY = (x / 20f).coerceIn(-48f, 48f)
                    rotationZ = (x / 34f).coerceIn(-16f, 16f)
                    alpha = (1f - ratio * 0.4f).coerceIn(0.35f, 1f)
                    cameraDistance = 13f * density
                }
                .shadow(16.dp, RoundedCornerShape(22.dp))
                .clip(RoundedCornerShape(22.dp))
                .background(palette.pageSurface)
                .border(1.5.dp, palette.accentGold.copy(alpha = 0.8f), RoundedCornerShape(22.dp))
                .pointerInput(book.id) {
                    detectDragGestures(
                        onDragEnd = {
                            when {
                                offsetX.value > 145f -> flyOff(true)
                                offsetX.value < -145f -> flyOff(false)
                                else -> scope.launch {
                                    offsetX.animateTo(0f, spring(dampingRatio = Spring.DampingRatioMediumBouncy))
                                }
                            }
                        },
                        onDrag = { change, amount ->
                            change.consume()
                            scope.launch { offsetX.snapTo(offsetX.value + amount.x) }
                        }
                    )
                }
        ) {
            if (isUnfolded) {
                // Foldable Two-Page Open Book Spread with Central Gutter Shadow
                Row(modifier = Modifier.fillMaxSize()) {
                    // Left Page: Tactile Cover + Flip-to-First-Page Preview + Title Metadata
                    Column(
                        modifier = Modifier
                            .weight(0.42f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState())
                            .padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(color = palette.bookCoverFrame, shape = CircleShape) {
                                Text(badgeText, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp), fontSize = 10.sp, color = palette.accentHighlight, fontWeight = FontWeight.Bold)
                            }
                        }

                        Box(
                            modifier = Modifier
                                .width(156.dp)
                                .height(228.dp)
                                .graphicsLayer {
                                    rotationY = flipAngle
                                    cameraDistance = 12f * density
                                }
                                .clickable { isCoverFlipped = !isCoverFlipped }
                        ) {
                            if (flipAngle <= 90f) {
                                Book3DCover(
                                    book = book,
                                    sheenProgress = 0.35f + (x / 1000f),
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Surface(
                                    color = palette.pageSecondary,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, palette.accentGold),
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer { rotationY = 180f }
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("FIRST PAGE HOOK", fontSize = 9.sp, fontWeight = FontWeight.Black, color = palette.accentGold, letterSpacing = 1.sp)
                                        Text(
                                            book.effectiveOpeningHook(),
                                            fontFamily = FontFamily.Serif,
                                            fontStyle = FontStyle.Italic,
                                            fontSize = 11.sp,
                                            lineHeight = 16.sp,
                                            color = palette.primaryText,
                                            maxLines = 8,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text("Tap to flip back", fontSize = 9.sp, color = palette.secondaryText)
                                    }
                                }
                            }
                        }

                        TextButton(
                            onClick = { isCoverFlipped = !isCoverFlipped },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                            modifier = Modifier.height(26.dp)
                        ) {
                            Icon(Icons.Rounded.FlipToBack, contentDescription = null, modifier = Modifier.size(14.dp), tint = palette.accentGold)
                            Spacer(Modifier.width(4.dp))
                            Text(if (isCoverFlipped) "Show Front Cover" else "Flip Cover for First Page", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = palette.primaryText)
                        }

                        Text(book.title, fontFamily = FontFamily.Serif, fontSize = 20.sp, fontWeight = FontWeight.Bold, lineHeight = 25.sp, color = palette.primaryText)
                        Text("by ${book.author}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.secondaryText)
                        Text("${book.pages} pages • ${book.pacing}", fontSize = 11.sp, color = palette.positiveGreen, fontWeight = FontWeight.Bold)
                    }

                    // Central Spine Gutter Shadow
                    Box(
                        modifier = Modifier
                            .width(14.dp)
                            .fillMaxHeight()
                            .background(
                                Brush.horizontalGradient(
                                    listOf(
                                        Color.Transparent,
                                        Color.Black.copy(alpha = 0.14f),
                                        Color.Black.copy(alpha = 0.22f),
                                        Color.Black.copy(alpha = 0.10f),
                                        Color.Transparent
                                    )
                                )
                            )
                    )

                    // Right Page: Spoiler-Free Synopsis, Green/Red Flag Split, Reviews & Match Note
                    Column(
                        modifier = Modifier
                            .weight(0.58f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState())
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (x > 30f) {
                            Surface(color = Color(0xFFDCFCE7), border = BorderStroke(1.5.dp, palette.positiveGreen), shape = RoundedCornerShape(8.dp)) {
                                Text("WANT TO READ ♥", modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp), fontWeight = FontWeight.Black, fontSize = 11.sp, color = palette.positiveGreen)
                            }
                        } else if (x < -30f) {
                            Surface(color = Color(0xFFFFE4E6), border = BorderStroke(1.5.dp, palette.negativeCrimson), shape = RoundedCornerShape(8.dp)) {
                                Text("NOT INTERESTED ✕", modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp), fontWeight = FontWeight.Black, fontSize = 11.sp, color = palette.negativeCrimson)
                            }
                        }

                        Text("SYNOPSIS & FIT (SPOILER-FREE)", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = palette.accentGold, letterSpacing = 1.sp)
                        Text(book.synopsis, fontSize = 13.sp, lineHeight = 19.sp, color = palette.primaryText)

                        GreenRedFlagBox(palette = palette, greenFlag = greenFlag, redFlag = redFlag)

                        ReaderReviewsBox(
                            palette = palette,
                            book = book,
                            showReviews = showReviews,
                            onToggleReviews = { showReviews = !showReviews }
                        )

                        if (!matchNote.isNullOrBlank()) {
                            Surface(
                                color = Color(0xFFFEF3C7),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, palette.accentGold.copy(alpha = 0.5f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(matchNote, modifier = Modifier.padding(12.dp), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF92400E))
                            }
                        }
                    }
                }
            } else {
                // Compact Phone Single-Page Clothbound Layout
                Column(
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(11.dp)
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(color = palette.bookCoverFrame, shape = CircleShape) {
                            Text(badgeText, modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp), fontSize = 11.sp, color = palette.accentHighlight, fontWeight = FontWeight.Bold)
                        }
                        if (x > 30f) {
                            Surface(color = Color(0xFFDCFCE7), border = BorderStroke(1.5.dp, palette.positiveGreen), shape = RoundedCornerShape(8.dp)) {
                                Text("WANT TO READ ♥", modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp), fontWeight = FontWeight.Black, fontSize = 11.sp, color = palette.positiveGreen)
                            }
                        } else if (x < -30f) {
                            Surface(color = Color(0xFFFFE4E6), border = BorderStroke(1.5.dp, palette.negativeCrimson), shape = RoundedCornerShape(8.dp)) {
                                Text("NOT INTERESTED ✕", modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp), fontWeight = FontWeight.Black, fontSize = 11.sp, color = palette.negativeCrimson)
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(
                            modifier = Modifier
                                .width(114.dp)
                                .height(168.dp)
                                .graphicsLayer {
                                    rotationY = flipAngle
                                    cameraDistance = 12f * density
                                }
                                .clickable { isCoverFlipped = !isCoverFlipped }
                        ) {
                            if (flipAngle <= 90f) {
                                Book3DCover(
                                    book = book,
                                    sheenProgress = 0.35f + (x / 1000f),
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Surface(
                                    color = palette.pageSecondary,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, palette.accentGold),
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer { rotationY = 180f }
                                ) {
                                    Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.SpaceBetween) {
                                        Text("FIRST PAGE", fontSize = 8.sp, fontWeight = FontWeight.Black, color = palette.accentGold)
                                        Text(
                                            book.effectiveOpeningHook(),
                                            fontFamily = FontFamily.Serif,
                                            fontStyle = FontStyle.Italic,
                                            fontSize = 9.sp,
                                            lineHeight = 13.sp,
                                            color = palette.primaryText,
                                            maxLines = 7,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }

                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(book.title, fontFamily = FontFamily.Serif, fontSize = 19.sp, fontWeight = FontWeight.Bold, lineHeight = 24.sp, color = palette.primaryText)
                            Text("by ${book.author}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.secondaryText)
                            Text("${book.pages} pages • ${book.pacing}", fontSize = 11.sp, color = palette.positiveGreen, fontWeight = FontWeight.Bold)
                            if (book.ratingSummary.isNotBlank()) {
                                Text(book.ratingSummary, fontSize = 11.sp, color = palette.accentGold, fontWeight = FontWeight.SemiBold)
                            }
                            TextButton(
                                onClick = { isCoverFlipped = !isCoverFlipped },
                                contentPadding = PaddingValues(0.dp),
                                modifier = Modifier.height(24.dp)
                            ) {
                                Icon(Icons.Rounded.FlipToBack, contentDescription = null, modifier = Modifier.size(13.dp), tint = palette.accentGold)
                                Spacer(Modifier.width(4.dp))
                                Text(if (isCoverFlipped) "Show Cover" else "Tap Cover: First Page Hook", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = palette.primaryText)
                            }
                        }
                    }

                    HorizontalDivider(color = palette.accentGold.copy(alpha = 0.35f))

                    Text("SYNOPSIS & FIT (SPOILER-FREE)", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = palette.accentGold, letterSpacing = 1.sp)
                    Text(book.synopsis, fontSize = 13.sp, lineHeight = 19.sp, color = palette.primaryText)

                    GreenRedFlagBox(palette = palette, greenFlag = greenFlag, redFlag = redFlag)

                    ReaderReviewsBox(
                        palette = palette,
                        book = book,
                        showReviews = showReviews,
                        onToggleReviews = { showReviews = !showReviews }
                    )

                    if (!matchNote.isNullOrBlank()) {
                        Surface(
                            color = Color(0xFFFEF3C7),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, palette.accentGold.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(matchNote, modifier = Modifier.padding(12.dp), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF92400E))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GreenRedFlagBox(
    palette: ThemePalette,
    greenFlag: String,
    redFlag: String
) {
    Surface(
        color = palette.pageSecondary,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, palette.accentGold.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("WHY YOU'LL LOVE / MIGHT SKIP", fontSize = 9.sp, fontWeight = FontWeight.Black, color = palette.accentGold, letterSpacing = 0.9.sp)
            Text("✓ Love It For: $greenFlag", fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold, color = palette.positiveGreen)
            Text("△ Heads-Up: $redFlag", fontSize = 11.sp, lineHeight = 16.sp, color = palette.secondaryText)
        }
    }
}

@Composable
private fun ReaderReviewsBox(
    palette: ThemePalette,
    book: BookVolume,
    showReviews: Boolean,
    onToggleReviews: () -> Unit
) {
    Surface(
        color = palette.pageSecondary,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, palette.accentGold.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("READER REVIEWS & NOTES", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = palette.accentGold, letterSpacing = 0.8.sp)
                TextButton(
                    onClick = onToggleReviews,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                    modifier = Modifier.height(26.dp)
                ) {
                    Text(if (showReviews) "Hide" else "Show Reviews", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = palette.primaryText)
                }
            }

            val notes = book.effectiveReviewHighlights()
            if (showReviews) {
                notes.forEach { note ->
                    Text("• $note", fontSize = 12.sp, lineHeight = 17.sp, color = palette.primaryText)
                }
            } else {
                Text("• ${notes.first()}", fontSize = 12.sp, lineHeight = 17.sp, color = palette.secondaryText, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
