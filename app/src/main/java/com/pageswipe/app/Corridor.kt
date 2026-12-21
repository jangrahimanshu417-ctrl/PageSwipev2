package com.pageswipe.app

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sin

// ---------------------------------------------------------------------------
// v2.6 "The Corridor": every theme is a door. Swipe along the corridor, tap a door,
// it swings open on its hinge and you glide through into the room.
// ---------------------------------------------------------------------------

/**
 * v3.1: the four new rooms first, then the rooms, then the simpler themes. AMOLED Night Sky (v2.8.1), the
 * Castle Library and the Grand Library (v3.1) are retired. Ansh's Study is not listed until it is found.
 */
val CORRIDOR_ORDER: List<AppVisualTheme> = listOf(
    AppVisualTheme.MOUNTAIN_CABIN,
    AppVisualTheme.SEASIDE_PORCH,
    AppVisualTheme.KYOTO_TEA_ROOM,
    AppVisualTheme.NIGHT_TRAIN,
    AppVisualTheme.VINTAGE_STUDY,
    AppVisualTheme.ENCHANTED_ARCHIVE,
    AppVisualTheme.MONSOON_HAVELI,
    AppVisualTheme.PARIS_BOOKSHOP,
    AppVisualTheme.SCRIPTORIUM,
    AppVisualTheme.ART_DECO_SALON,
    AppVisualTheme.BOTANICAL,
    AppVisualTheme.CLEAN_MODERN,
    AppVisualTheme.MIDNIGHT
)

/** The corridor's doors; once the secret room has been found, Ansh's Study is the last door. */
fun corridorOrder(unlocked: Boolean): List<AppVisualTheme> =
    if (unlocked) CORRIDOR_ORDER + AppVisualTheme.ANSH_STUDY else CORRIDOR_ORDER

/** Rooms that get a "NEW" tag on their door. */
private val NEW_ROOMS: Set<AppVisualTheme> = setOf(
    AppVisualTheme.MOUNTAIN_CABIN,
    AppVisualTheme.SEASIDE_PORCH,
    AppVisualTheme.KYOTO_TEA_ROOM,
    AppVisualTheme.NIGHT_TRAIN
)

private enum class ArchKind { ROUND, POINTED, STEPPED, SQUARE }

private class DoorStyle(
    val wood: Color,
    val woodDark: Color,
    val trim: Color,
    val surround: Color,
    val arch: ArchKind,
    val cusps: Boolean = false,
    val studs: Boolean = false,
    val sunburst: Boolean = false,
    val pinstripe: Boolean = false,
    val ivy: Boolean = false,
    val stars: Boolean = false,
    val candles: Boolean = true,
    val castle: Boolean = false,
    val snow: Boolean = false,
    val shoji: Boolean = false
)

private fun doorStyleFor(theme: AppVisualTheme): DoorStyle = when (theme) {
    AppVisualTheme.VINTAGE_STUDY -> DoorStyle(Color(0xFF6B4528), Color(0xFF3A2414), Color(0xFFD9B26A), Color(0xFF2A1D14), ArchKind.ROUND)
    AppVisualTheme.BOTANICAL -> DoorStyle(Color(0xFF7E9C78), Color(0xFF4A6446), Color(0xFFD9C58A), Color(0xFFE8E1CF), ArchKind.ROUND, ivy = true)
    AppVisualTheme.GRAND_LIBRARY -> DoorStyle(Color(0xFF6A2A18), Color(0xFF34120A), Color(0xFFE0BC6A), Color(0xFF241109), ArchKind.ROUND, studs = false)
    AppVisualTheme.ENCHANTED_ARCHIVE -> DoorStyle(Color(0xFF3A2C52), Color(0xFF181026), Color(0xFFF0CF7A), Color(0xFF120D22), ArchKind.POINTED, stars = true)
    AppVisualTheme.MONSOON_HAVELI -> DoorStyle(Color(0xFF8A5A30), Color(0xFF4E2F16), Color(0xFFE8B267), Color(0xFFC9784A), ArchKind.POINTED, cusps = true, studs = true)
    AppVisualTheme.PARIS_BOOKSHOP -> DoorStyle(Color(0xFF1F5C43), Color(0xFF0F3324), Color(0xFFE0C374), Color(0xFF173D2D), ArchKind.SQUARE, pinstripe = true)
    AppVisualTheme.SCRIPTORIUM -> DoorStyle(Color(0xFF7A5A36), Color(0xFF45301A), Color(0xFF3A3A3A), Color(0xFFD9C8A0), ArchKind.POINTED, studs = true)
    AppVisualTheme.ART_DECO_SALON -> DoorStyle(Color(0xFF1A1918), Color(0xFF050505), Color(0xFFE0BC5E), Color(0xFF0C0C0C), ArchKind.STEPPED, sunburst = true)
    AppVisualTheme.CLEAN_MODERN -> DoorStyle(Color(0xFFF2EFE8), Color(0xFFD6D0C4), Color(0xFF8A8478), Color(0xFFE2DFD8), ArchKind.SQUARE, candles = false)
    AppVisualTheme.MIDNIGHT -> DoorStyle(Color(0xFF1E3258), Color(0xFF0E1829), Color(0xFFE2B869), Color(0xFF0A111F), ArchKind.ROUND, stars = true, candles = false)
    AppVisualTheme.AMOLED_STARS -> DoorStyle(Color(0xFF111316), Color(0xFF000000), Color(0xFFAFCBFF), Color(0xFF050505), ArchKind.SQUARE, stars = true, candles = false)
    AppVisualTheme.CASTLE_LIBRARY -> DoorStyle(Color(0xFF4A2E1E), Color(0xFF22140C), Color(0xFF8C8680), Color(0xFF3A3436), ArchKind.POINTED, studs = true, castle = true)
    AppVisualTheme.MOUNTAIN_CABIN -> DoorStyle(Color(0xFF8A5A34), Color(0xFF4E301A), Color(0xFFD98C4A), Color(0xFF5A3A22), ArchKind.SQUARE, studs = true, snow = true)
    AppVisualTheme.SEASIDE_PORCH -> DoorStyle(Color(0xFF3E78A8), Color(0xFF1F4E73), Color(0xFFF2EEE4), Color(0xFFF1EEE6), ArchKind.ROUND, candles = false)
    AppVisualTheme.KYOTO_TEA_ROOM -> DoorStyle(Color(0xFFEDE4CC), Color(0xFF6A5232), Color(0xFF3A2E22), Color(0xFF2E2A22), ArchKind.SQUARE, candles = false, shoji = true)
    AppVisualTheme.NIGHT_TRAIN -> DoorStyle(Color(0xFF5A3420), Color(0xFF2E1A0E), Color(0xFFD9B466), Color(0xFF1A2238), ArchKind.SQUARE, pinstripe = true, candles = false)
    AppVisualTheme.ANSH_STUDY -> DoorStyle(Color(0xFF2A3458), Color(0xFF141A30), Color(0xFFE0B35A), Color(0xFF2A1C14), ArchKind.ROUND)
}

private fun archPath(w: Float, h: Float, kind: ArchKind): Path {
    val p = Path()
    when (kind) {
        ArchKind.ROUND -> {
            p.moveTo(0f, h)
            p.lineTo(0f, w / 2f)
            p.arcTo(Rect(0f, 0f, w, w), 180f, 180f, false)
            p.lineTo(w, h)
            p.close()
        }
        ArchKind.POINTED -> {
            p.moveTo(0f, h)
            p.lineTo(0f, w * 0.62f)
            p.cubicTo(0f, w * 0.26f, w * 0.30f, w * 0.06f, w / 2f, 0f)
            p.cubicTo(w * 0.70f, w * 0.06f, w, w * 0.26f, w, w * 0.62f)
            p.lineTo(w, h)
            p.close()
        }
        ArchKind.STEPPED -> {
            p.moveTo(0f, h)
            p.lineTo(0f, w * 0.34f)
            p.lineTo(w * 0.12f, w * 0.34f)
            p.lineTo(w * 0.12f, w * 0.17f)
            p.lineTo(w * 0.27f, w * 0.17f)
            p.lineTo(w * 0.27f, 0f)
            p.lineTo(w * 0.73f, 0f)
            p.lineTo(w * 0.73f, w * 0.17f)
            p.lineTo(w * 0.88f, w * 0.17f)
            p.lineTo(w * 0.88f, w * 0.34f)
            p.lineTo(w, w * 0.34f)
            p.lineTo(w, h)
            p.close()
        }
        ArchKind.SQUARE -> {
            val r = w * 0.06f
            p.moveTo(0f, h)
            p.lineTo(0f, r)
            p.arcTo(Rect(0f, 0f, 2f * r, 2f * r), 180f, 90f, false)
            p.lineTo(w - r, 0f)
            p.arcTo(Rect(w - 2f * r, 0f, w, 2f * r), 270f, 90f, false)
            p.lineTo(w, h)
            p.close()
        }
    }
    return p
}

private class DoorArchShape(private val kind: ArchKind) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Generic(archPath(size.width, size.height, kind))
}

/** The room as seen through a door: its painted backdrop, or the theme colours for simpler rooms. */
@Composable
private fun RoomView(theme: AppVisualTheme, night: Boolean, frosted: Boolean, modifier: Modifier = Modifier) {
    val res = roomBackdropRes(theme, night && theme.isRoomTheme)
    val context = LocalContext.current
    Box(modifier = modifier) {
        if (res != null) {
            val request = remember(res) { ImageRequest.Builder(context).data(res).crossfade(true).build() }
            val blurMod = if (frosted && Build.VERSION.SDK_INT >= 31) Modifier.blur(7.dp) else Modifier
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().then(blurMod)
            )
        } else {
            val p = remember(theme) { paletteForTheme(theme) }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(listOf(p.outerBackdrop, p.pageSurface, p.pageSecondary)))
            )
        }
        if (frosted) {
            // Frosted glass: a pale veil, stronger where there is no real blur (before Android 12).
            val veil = if (Build.VERSION.SDK_INT >= 31) 0.14f else 0.32f
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.White.copy(alpha = veil))
                    .paperGrain(true, alpha = 0.5f)
            )
        }
    }
}

/**
 * Full-screen corridor of doors. [onChoose] applies the theme (called as the view glides through),
 * then [onDismiss] closes the corridor.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CorridorDialog(
    current: AppVisualTheme,
    night: Boolean,
    palette: ThemePalette,
    calmMotion: Boolean,
    onChoose: (AppVisualTheme) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    // v3.1 Secret Room: until Ansh's Study is found, one hidden page waits past the last door.
    // Read once per visit, so finding it never reshuffles the pages under the reader's finger.
    val unlocked = remember { RoomEggs.secretRoomFound(context) || current == AppVisualTheme.ANSH_STUDY }
    val order = remember(unlocked) { corridorOrder(unlocked) }
    val secretPage = if (unlocked) -1 else order.size
    val startPage = order.indexOf(current.retiredMapped()).coerceAtLeast(0)
    val pagerState = rememberPagerState(initialPage = startPage, pageCount = { if (unlocked) order.size else order.size + 1 })
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    LaunchedEffect(pagerState, secretPage) {
        if (secretPage < 0) return@LaunchedEffect
        snapshotFlow { pagerState.settledPage }.collect { settled ->
            if (settled == secretPage) view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
        }
    }
    var chosen by remember { mutableStateOf<AppVisualTheme?>(null) }
    val swing = remember { Animatable(0f) }
    val glide = remember { Animatable(0f) }
    val time = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(calmMotion) {
        if (calmMotion) return@LaunchedEffect
        var start = -1L
        while (true) {
            withFrameNanos { now ->
                if (start < 0L) start = now
                time.floatValue = ((now - start) / 1_000_000_000.0).toFloat()
            }
        }
    }
    LaunchedEffect(chosen) {
        val target = chosen ?: return@LaunchedEffect
        if (calmMotion) {
            if (target != current) onChoose(target)
            glide.animateTo(1f, tween(220))
        } else {
            swing.animateTo(1f, tween(620, easing = FastOutSlowInEasing))
            if (target != current) onChoose(target)
            glide.animateTo(1f, tween(560, easing = FastOutSlowInEasing))
        }
        onDismiss()
    }
    val ink = Color(0xFFF4ECDD)
    val gold = Color(0xFFE6C77E)

    FoldSafeDialog(
        onDismissRequest = { if (chosen == null) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        // No platform dim: the corridor fades itself out to reveal the new room.
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { dialogWindow?.setDimAmount(0f) }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = 1f - glide.value * glide.value }
        ) {
            CorridorBackdrop(modifier = Modifier.fillMaxSize())
            // v3.4: a phone held sideways gets a one-line header and doors with their plaques beside them; wide
            // windows show neighbouring doors down the corridor instead of one stretched page.
            val screen = LocalScreenShape.current
            val shortWindow = screen.isShortLandscape
            val pageWidthDp = if (shortWindow) 460f else 440f
            val pagerSidePadding = if (screen.isLandscape) {
                ((screen.widthDp - pageWidthDp) / 2f).coerceAtLeast(46f).dp
            } else {
                46.dp
            }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))
                    .padding(vertical = if (shortWindow) 4.dp else 12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "THE CORRIDOR",
                            fontSize = 10.sp,
                            letterSpacing = 3.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = gold
                        )
                        Text(
                            "Choose a room",
                            fontFamily = FontFamily.Serif,
                            fontSize = if (shortWindow) 20.sp else 26.sp,
                            color = ink,
                            style = androidx.compose.material3.LocalTextStyle.current.copy(shadow = inkBleedShadow(ink))
                        )
                    }
                    if (shortWindow) {
                        Text(
                            "Swipe along the corridor. Tap a door to step inside.",
                            fontFamily = FontFamily.Serif,
                            fontStyle = FontStyle.Italic,
                            fontSize = 13.sp,
                            color = ink.copy(alpha = 0.75f),
                            maxLines = 2,
                            modifier = Modifier.weight(1.4f).padding(horizontal = 12.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .border(1.dp, gold.copy(alpha = 0.6f), CircleShape)
                            .clickable(role = Role.Button, onClickLabel = "Close the corridor") { if (chosen == null) onDismiss() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = ink)
                    }
                }
                if (!shortWindow) {
                    Text(
                        "Swipe along the corridor. Tap a door to step inside.",
                        fontFamily = FontFamily.Serif,
                        fontStyle = FontStyle.Italic,
                        fontSize = 13.sp,
                        color = ink.copy(alpha = 0.75f),
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp)
                    )
                }
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = pagerSidePadding),
                    pageSpacing = 12.dp,
                    userScrollEnabled = chosen == null
                ) { page ->
                    val secret = page == secretPage
                    val theme = if (secret) AppVisualTheme.ANSH_STUDY else order[page]
                    val isChosen = chosen == theme
                    val pageModifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val offset = abs((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction)
                                val near = 1f - offset.coerceIn(0f, 1f)
                                val zoom = if (isChosen) 1f + 2.6f * glide.value else 1f
                                if (secret) {
                                    // The hidden door stays in the dark until the reader swipes right up to it.
                                    val base = 0.74f + 0.12f * near
                                    scaleX = base * zoom
                                    scaleY = base * zoom
                                    alpha = near * near * near
                                } else {
                                    val base = 0.86f + 0.14f * near
                                    scaleX = base * zoom
                                    scaleY = base * zoom
                                    alpha = 0.55f + 0.45f * near
                                }
                                transformOrigin = TransformOrigin(0.5f, 0.45f)
                            }
                        val here = theme == current
                    val doorTag: @Composable () -> Unit = {
                            Box(modifier = Modifier.height(30.dp), contentAlignment = Alignment.Center) {
                                if (!here && !secret && theme in NEW_ROOMS) {
                                    Text(
                                        "NEW ROOM",
                                        fontSize = 10.sp,
                                        letterSpacing = 2.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color(0xFFF3E4C0),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .background(Brush.horizontalGradient(listOf(Color(0xFF6E1E28), Color(0xFF8E2A34), Color(0xFF6E1E28))))
                                            .border(1.dp, Color(0xFFE2BE6A).copy(alpha = 0.7f), RoundedCornerShape(50))
                                            .padding(horizontal = 12.dp, vertical = 4.dp)
                                    )
                                }
                                if (here) {
                                    Text(
                                        "YOU ARE HERE",
                                        fontSize = 10.sp,
                                        letterSpacing = 2.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color(0xFF2A1A08),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .background(Brush.horizontalGradient(listOf(Color(0xFFF3D98E), Color(0xFFC9A04E))))
                                            .padding(horizontal = 12.dp, vertical = 4.dp)
                                    )
                                }
                            }
                    }
                    val door: @Composable (Modifier) -> Unit = { doorModifier ->
                            CorridorDoor(
                                theme = theme,
                                night = night,
                                swing = { if (isChosen) swing.value else 0f },
                                calm = calmMotion,
                                timeProvider = { time.floatValue },
                                onTap = {
                                    if (chosen == null) {
                                        if (pagerState.currentPage != page) {
                                            scope.launch { pagerState.animateScrollToPage(page) }
                                        } else {
                                            view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                                            if (secret) RoomEggs.markSecretRoomFound(context)
                                            chosen = theme
                                        }
                                    }
                                },
                                modifier = doorModifier
                            )
                    }
                    val plaque: @Composable () -> Unit = {
                            if (secret) {
                                SecretNameplate(theme = theme, ink = ink)
                            } else {
                                DoorPlaque(theme = theme, ink = ink, gold = gold)
                            }
                            if (theme.isRoomTheme && !secret) {
                                // v2.8.2: the reading glass, one value for every room (kept in step with the lamp).
                                Spacer(Modifier.height(6.dp))
                                CorridorGlassControl(theme = theme, night = night, ink = ink, gold = gold)
                            }
                    }
                    if (shortWindow) {
                        // v3.4 phone held sideways: the door fills the height, its plaque beside it.
                        Row(
                            modifier = pageModifier.padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            door(Modifier.fillMaxHeight().aspectRatio(0.56f))
                            Spacer(Modifier.width(16.dp))
                            Column(
                                modifier = Modifier.widthIn(max = 240.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                doorTag()
                                Spacer(Modifier.height(6.dp))
                                plaque()
                            }
                        }
                    } else {
                        Column(
                            modifier = pageModifier,
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            doorTag()
                            door(
                                Modifier
                                    .weight(1f, fill = false)
                                    .widthIn(max = 300.dp)
                                    .fillMaxWidth()
                                    .aspectRatio(0.56f)
                            )
                            Spacer(Modifier.height(14.dp))
                            plaque()
                        }
                    }
                }
                // Page dots.
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = if (shortWindow) 4.dp else 10.dp),
                    horizontalArrangement = Arrangement.Center
                ) {
                    order.indices.forEach { i ->
                        val on = i == pagerState.currentPage
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 3.dp)
                                .size(if (on) 8.dp else 5.dp)
                                .clip(CircleShape)
                                .background(if (on) gold else ink.copy(alpha = 0.3f))
                        )
                    }
                }
            }
            // v3.6: Pip's one-time hint about the rooms (PipTour.kt).
            PipHintLayer(id = PipHints.ROOMS, ready = chosen == null)
        }
    }
}

/** v3.1: the small brass nameplate on the hidden door at the end of the corridor. */
@Composable
private fun SecretNameplate(theme: AppVisualTheme, ink: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.widthIn(max = 260.dp).fillMaxWidth()) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(3.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFFE9CF8A), Color(0xFFB88E46), Color(0xFF8A6630))))
                .border(1.dp, Color(0xFF5E431C), RoundedCornerShape(3.dp))
                .padding(horizontal = 10.dp, vertical = 3.dp)
        ) {
            Text(
                theme.label,
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                fontSize = 13.sp,
                letterSpacing = 0.6.sp,
                color = Color(0xFF2A1A08),
                maxLines = 1
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "A door at the very end of the corridor. Someone left the lamp on.",
            fontFamily = FontFamily.Serif,
            fontStyle = FontStyle.Italic,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            color = ink.copy(alpha = 0.7f),
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp)
        )
    }
}

@Composable
private fun DoorPlaque(theme: AppVisualTheme, ink: Color, gold: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.widthIn(max = 300.dp).fillMaxWidth()) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFFF3D98E), Color(0xFFC9A04E), Color(0xFF9A7432))))
                .border(1.dp, Color(0xFF6E5020), RoundedCornerShape(6.dp))
                .padding(horizontal = 16.dp, vertical = 6.dp)
        ) {
            Text(
                theme.label,
                fontFamily = FontFamily.Serif,
                fontSize = 18.sp,
                color = Color(0xFF2A1A08),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            theme.description,
            fontFamily = FontFamily.Serif,
            fontStyle = FontStyle.Italic,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            color = ink.copy(alpha = 0.82f),
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp)
        )
        if (!theme.isRoomTheme) {
            Text(
                "A simpler room: no painting, no lamp",
                fontSize = 11.sp,
                color = gold.copy(alpha = 0.8f),
                modifier = Modifier.padding(top = 2.dp)
            )
        }
    }
}

/** [swing] is read only while drawing (0 = shut, 1 = open), so the opening door never recomposes the page. */
@Composable
private fun CorridorDoor(
    theme: AppVisualTheme,
    night: Boolean,
    swing: () -> Float,
    calm: Boolean,
    timeProvider: () -> Float,
    onTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    val style = remember(theme) { doorStyleFor(theme) }
    val shape = remember(style) { DoorArchShape(style.arch) }
    BoxWithConstraints(modifier = modifier) {
        val w = maxWidth
        val h = maxHeight
        // Stone / plaster surround and trim.
        Canvas(modifier = Modifier.fillMaxSize()) { drawSurround(style) }
        if (style.castle) {
            // Candlelight flickering on the stone around the castle door, and spilling under it.
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawCastleCandlelight(if (calm) 0f else timeProvider(), calm, swing())
            }
        }
        Box(
            modifier = Modifier
                .offset(x = w * 0.09f, y = h * 0.05f)
                .size(w * 0.82f, h * 0.95f)
        ) {
            // The room beyond the door, revealed as it swings open.
            Box(modifier = Modifier.fillMaxSize().clip(shape)) {
                RoomView(theme = theme, night = night, frosted = false, modifier = Modifier.fillMaxSize())
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val open = swing()
                    if (open <= 0.003f) return@Canvas
                    drawRect(
                        Brush.radialGradient(
                            listOf(Color(0xFFFFE2A8).copy(alpha = 0.35f * open), Color.Transparent),
                            center = Offset(size.width / 2f, size.height * 0.45f),
                            radius = size.maxDimension * 0.7f
                        )
                    )
                }
            }
            // The door leaf on its left hinge.
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        rotationY = -104f * swing()
                        transformOrigin = TransformOrigin(0f, 0.5f)
                        cameraDistance = 14f * density
                    }
                    .clip(shape)
                    .clickable(role = Role.Button, onClickLabel = "Enter ${theme.label}", onClick = onTap)
            ) {
                val lw = maxWidth
                val lh = maxHeight
                Canvas(modifier = Modifier.fillMaxSize()) { drawLeaf(style) }
                val glassShape = shape
                Box(
                    modifier = Modifier
                        .offset(x = lw * 0.15f, y = lh * 0.07f)
                        .size(lw * 0.70f, lh * 0.40f)
                        .clip(glassShape)
                ) {
                    RoomView(theme = theme, night = night, frosted = true, modifier = Modifier.fillMaxSize())
                    // A tiny live preview of the room's light through the glass.
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawGlassPreview(style, theme, if (calm) 0f else timeProvider(), calm)
                    }
                    Canvas(modifier = Modifier.fillMaxSize()) { drawGlazingBars(style) }
                }
            }
        }
    }
}

private fun DrawScope.drawSurround(style: DoorStyle) {
    val w = size.width
    val h = size.height
    val outer = archPath(w, h, style.arch)
    drawPath(outer, brush = Brush.verticalGradient(listOf(lerp(style.surround, Color.White, 0.12f), style.surround, lerp(style.surround, Color.Black, 0.3f))))
    drawPath(outer, color = style.trim.copy(alpha = 0.75f), style = Stroke(width = 1.5f * density))
    if (style.cusps) {
        // Carved jharokha cusps along the arch.
        val cx = w / 2f
        for (i in 0..8) {
            val a = Math.PI * (1.0 + i / 8.0)
            val r = w * 0.43f
            val x = cx + (r * kotlin.math.cos(a)).toFloat()
            val y = w * 0.62f + (r * 1.25f * kotlin.math.sin(a)).toFloat()
            drawCircle(style.trim.copy(alpha = 0.55f), radius = w * 0.025f, center = Offset(x, y.coerceAtLeast(w * 0.03f)))
        }
    }
    if (style.ivy) {
        val leaf = Color(0xFF3F6B33)
        for (i in 0 until 9) {
            val x = if (i % 2 == 0) w * 0.04f else w * 0.96f
            val y = h * (0.12f + i * 0.09f)
            drawOval(leaf.copy(alpha = 0.85f), topLeft = Offset(x - 5f * density, y), size = Size(10f * density, 6f * density))
        }
    }
    if (style.castle) {
        // Dressed stone blocks around the arch.
        val mortar = Color.Black.copy(alpha = 0.28f)
        val rows = 12
        for (r in 0 until rows) {
            val y = h * (0.30f + 0.7f * r / rows)
            drawLine(mortar, Offset(0f, y), Offset(w * 0.09f, y), strokeWidth = 0.8f * density)
            drawLine(mortar, Offset(w * 0.91f, y), Offset(w, y), strokeWidth = 0.8f * density)
            val jx = if (r % 2 == 0) w * 0.045f else w * 0.955f
            drawLine(mortar, Offset(jx, y), Offset(jx, y + h * 0.7f / rows), strokeWidth = 0.8f * density)
        }
    }
    // Threshold.
    drawRect(lerp(style.surround, Color.Black, 0.45f), topLeft = Offset(0f, h - 4f * density), size = Size(w, 4f * density))
    if (style.snow) {
        // Log-cabin walls with snow drifted against the step and along the lintel.
        val log = Color.Black.copy(alpha = 0.22f)
        for (r in 0 until 10) {
            val y = h * (0.08f + 0.09f * r)
            drawLine(log, Offset(0f, y), Offset(w * 0.09f, y), strokeWidth = 1.2f * density)
            drawLine(log, Offset(w * 0.91f, y), Offset(w, y), strokeWidth = 1.2f * density)
        }
        val snow = Color(0xFFF4F7FA)
        drawOval(snow, topLeft = Offset(-w * 0.06f, h - 12f * density), size = Size(w * 0.34f, 18f * density))
        drawOval(snow, topLeft = Offset(w * 0.72f, h - 10f * density), size = Size(w * 0.36f, 16f * density))
        drawRect(snow.copy(alpha = 0.9f), topLeft = Offset(w * 0.06f, 0f), size = Size(w * 0.88f, 3.5f * density))
    }
}

/** Two wall candles beside the castle door, their light breathing on the stone, and a glow under the door. */
private fun DrawScope.drawCastleCandlelight(t: Float, calm: Boolean, swing: Float) {
    val w = size.width
    val h = size.height
    for (side in 0 until 2) {
        val x = if (side == 0) w * 0.035f else w * 0.965f
        val y = h * 0.42f
        val f = if (calm) 0.88f else 0.80f + 0.10f * sin(t * 8.3f + side * 2f) + 0.06f * sin(t * 13.7f + side)
        drawCircle(
            Brush.radialGradient(
                listOf(Color(0xFFFFC46B).copy(alpha = 0.42f * f), Color(0xFFFF9F43).copy(alpha = 0.12f * f), Color.Transparent),
                center = Offset(x, y),
                radius = w * 0.30f
            ),
            radius = w * 0.30f,
            center = Offset(x, y)
        )
        // Iron sconce and candle.
        drawRect(Color(0xFF2A2624), topLeft = Offset(x - 3f * density, y + 6f * density), size = Size(6f * density, 2.2f * density))
        drawRect(Color(0xFFF1E4C6), topLeft = Offset(x - 1.6f * density, y - 2f * density), size = Size(3.2f * density, 8f * density))
        drawCircle(Color(0xFFFFE6A8).copy(alpha = 0.95f), radius = 1.7f * density * f, center = Offset(x, y - 4f * density))
    }
    // Warm light under the door, brighter as it opens.
    val glow = (0.35f + 0.65f * swing) * (if (calm) 0.9f else 0.85f + 0.15f * sin(t * 3.1f))
    drawRect(
        Brush.verticalGradient(listOf(Color.Transparent, Color(0xFFFFC46B).copy(alpha = 0.35f * glow)), startY = h * 0.90f, endY = h),
        topLeft = Offset(w * 0.09f, h * 0.90f),
        size = Size(w * 0.82f, h * 0.10f)
    )
}

private fun DrawScope.drawLeaf(style: DoorStyle) {
    val w = size.width
    val h = size.height
    drawRect(Brush.horizontalGradient(listOf(style.woodDark, style.wood, lerp(style.wood, Color.White, 0.08f), style.wood, style.woodDark)))
    // Grain.
    val rng = java.util.Random(style.wood.hashCode().toLong())
    for (i in 0 until 14) {
        val x = w * rng.nextFloat()
        drawLine(style.woodDark.copy(alpha = 0.18f), Offset(x, 0f), Offset(x + w * 0.02f * (rng.nextFloat() - 0.5f), h), strokeWidth = 0.8f * density)
    }
    // Two raised lower panels.
    val stroke = Stroke(width = 1.4f * density)
    val px = w * 0.14f
    val pw = w * 0.72f
    val top1 = h * 0.52f
    val ph = h * 0.19f
    for (k in 0 until (if (style.shoji) 0 else 2)) {
        val y = top1 + k * (ph + h * 0.04f)
        drawRect(lerp(style.wood, Color.Black, 0.12f), topLeft = Offset(px, y), size = Size(pw, ph))
        drawRect(style.woodDark, topLeft = Offset(px, y), size = Size(pw, ph), style = stroke)
        drawLine(lerp(style.wood, Color.White, 0.25f).copy(alpha = 0.6f), Offset(px + 2f, y + ph - 2f), Offset(px + pw - 2f, y + ph - 2f), strokeWidth = 1f)
        if (style.sunburst) {
            val c = Offset(px + pw / 2f, y + ph)
            for (r in 0 until 9) {
                val a = Math.PI * (1.0 + (r + 0.5) / 9.0)
                drawLine(style.trim.copy(alpha = 0.8f), c, Offset(c.x + (pw * 0.45f * kotlin.math.cos(a)).toFloat(), c.y + (ph * 0.9f * kotlin.math.sin(a)).toFloat()), strokeWidth = 1f * density)
            }
        }
        if (style.pinstripe) {
            drawRect(style.trim.copy(alpha = 0.8f), topLeft = Offset(px + 4f * density, y + 4f * density), size = Size(pw - 8f * density, ph - 8f * density), style = Stroke(width = 0.8f * density))
        }
    }
    if (style.castle) {
        // Black iron strap hinges with curled ends.
        val iron = Color(0xFF1E1B1A)
        for (k in 0 until 3) {
            val y = h * (0.24f + k * 0.27f)
            drawRect(iron, topLeft = Offset(0f, y - 2.2f * density), size = Size(w * 0.78f, 4.4f * density))
            drawCircle(iron, radius = 4f * density, center = Offset(w * 0.78f, y))
            drawCircle(style.wood, radius = 1.8f * density, center = Offset(w * 0.78f, y))
            for (c in 0 until 5) {
                drawCircle(Color(0xFF6E6A66), radius = 1.3f * density, center = Offset(w * (0.08f + c * 0.15f), y))
            }
        }
    }
    if (style.shoji) {
        // Paper screen: a fine dark-wood lattice over washi, a deeper rail near the foot.
        val lattice = style.woodDark.copy(alpha = 0.85f)
        val lw = 1.3f * density
        for (c in 1 until 4) {
            val x = w * c / 4f
            drawLine(lattice, Offset(x, h * 0.50f), Offset(x, h * 0.86f), strokeWidth = lw)
        }
        for (r in 0 until 5) {
            val y = h * (0.50f + r * 0.09f)
            drawLine(lattice, Offset(0f, y), Offset(w, y), strokeWidth = lw)
        }
        drawRect(style.woodDark, topLeft = Offset(0f, h * 0.88f), size = Size(w, h * 0.12f))
    }
    if (style.studs && !style.castle) {
        for (r in 0 until 4) {
            for (c in 0 until 3) {
                drawCircle(style.trim.copy(alpha = 0.9f), radius = 2f * density, center = Offset(w * (0.25f + c * 0.25f), h * (0.54f + r * 0.11f)))
            }
        }
    }
    // Brass handle and keyhole.
    val hx = w * 0.86f
    val hy = h * 0.56f
    drawCircle(Brush.radialGradient(listOf(Color(0xFFFFF0B8), style.trim, lerp(style.trim, Color.Black, 0.4f)), center = Offset(hx - 1.5f * density, hy - 1.5f * density), radius = 6f * density), radius = 5f * density, center = Offset(hx, hy))
    drawCircle(lerp(style.trim, Color.Black, 0.6f), radius = 1.3f * density, center = Offset(hx, hy + 11f * density))
    // Edge shadow along the opening side.
    drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.25f)), startX = w * 0.9f, endX = w))
}

private fun DrawScope.drawGlazingBars(style: DoorStyle) {
    val w = size.width
    val h = size.height
    val bar = style.woodDark
    val sw = 2.2f * density
    drawLine(bar, Offset(w / 2f, 0f), Offset(w / 2f, h), strokeWidth = sw)
    drawLine(bar, Offset(0f, h * 0.62f), Offset(w, h * 0.62f), strokeWidth = sw)
    drawPath(archPath(w, h, style.arch), color = style.trim.copy(alpha = 0.85f), style = Stroke(width = 2.4f * density))
}

private fun DrawScope.drawGlassPreview(style: DoorStyle, theme: AppVisualTheme, t: Float, calm: Boolean) {
    val w = size.width
    val h = size.height
    if (style.castle) {
        // Floating candles drifting up and down behind the glass.
        for (i in 0 until 6) {
            val bob = if (calm) 0f else sin(t * (0.8f + 0.15f * i) + i * 1.9f) * 3f * density
            val x = w * (0.15f + 0.14f * i)
            val y = h * (0.25f + 0.22f * ((i * 3) % 4) / 3f) + bob
            val f = if (calm) 0.85f else 0.78f + 0.14f * sin(t * 8.1f + i * 2.3f)
            drawCircle(Color(0xFFFFC56E).copy(alpha = 0.32f * f), radius = 7f * density * f, center = Offset(x, y - 2f * density))
            drawRect(Color(0xFFF1E4C6).copy(alpha = 0.9f), topLeft = Offset(x - 1.2f * density, y), size = Size(2.4f * density, 6.5f * density))
            drawCircle(Color(0xFFFFF1C8).copy(alpha = 0.95f * f), radius = 1.3f * density, center = Offset(x, y - 1.6f * density))
        }
    } else if (style.candles) {
        for (i in 0 until 3) {
            val f = if (calm) 0.85f else 0.75f + 0.15f * sin(t * 8.7f + i * 2.1f) + 0.1f * sin(t * 14.3f + i)
            val x = w * (0.25f + i * 0.25f)
            val y = h * (0.78f - (i % 2) * 0.12f)
            drawCircle(Color(0xFFFFC56E).copy(alpha = 0.35f * f), radius = 7f * density * f, center = Offset(x, y))
            drawCircle(Color(0xFFFFF1C8).copy(alpha = 0.9f * f), radius = 1.6f * density, center = Offset(x, y))
        }
    }
    if (style.stars || theme == AppVisualTheme.ENCHANTED_ARCHIVE) {
        for (i in 0 until 7) {
            val k = if (calm) 0.6f else abs(sin(t * 0.9f + i * 1.3f))
            drawSparkle(w * ((i * 0.37f + 0.1f) % 1f), h * ((i * 0.23f + 0.12f) % 0.6f), 2.6f * density * (0.4f + 0.6f * k), Color(0xFFFFF1C8).copy(alpha = 0.8f * k))
        }
    }
    if (theme == AppVisualTheme.MOUNTAIN_CABIN && !calm) {
        // Snow drifting past the glass.
        for (i in 0 until 10) {
            val fall = (i * 0.11f + t * 0.12f) % 1f
            val x = w * ((i * 0.31f + 0.05f) % 1f) + sin(t * 0.8f + i) * 3f * density
            drawCircle(Color.White.copy(alpha = 0.75f), radius = (1.1f + (i % 3) * 0.4f) * density, center = Offset(x, fall * h))
        }
    }
    if (theme == AppVisualTheme.SEASIDE_PORCH && !calm) {
        // Sun glitter on the sea.
        for (i in 0 until 9) {
            val k = abs(sin(t * 1.3f + i * 1.7f))
            val x = w * ((i * 0.29f + 0.08f) % 1f)
            val y = h * (0.62f + 0.06f * (i % 3))
            drawLine(Color.White.copy(alpha = 0.55f * k), Offset(x - 3f * density, y), Offset(x + 3f * density, y), strokeWidth = 0.9f * density)
        }
    }
    if (theme == AppVisualTheme.KYOTO_TEA_ROOM && !calm) {
        for (i in 0 until 7) {
            val fall = (i * 0.17f + t * 0.45f) % 1f
            val x = w * ((i * 0.37f + 0.06f) % 1f)
            drawLine(Color.White.copy(alpha = 0.28f), Offset(x, fall * h), Offset(x, fall * h + 8f * density), strokeWidth = 0.7f * density)
        }
    }
    if (theme == AppVisualTheme.NIGHT_TRAIN && !calm) {
        // Lights of a passing town sliding by.
        for (i in 0 until 4) {
            val u = (t * 0.35f + i * 0.27f) % 1f
            val x = w * (1.2f - 1.4f * u)
            val y = h * (0.35f + 0.12f * (i % 3))
            drawLine(Color(0xFFFFD58A).copy(alpha = 0.6f), Offset(x, y), Offset(x + w * 0.25f, y), strokeWidth = 1.4f * density)
        }
    }
    if (theme == AppVisualTheme.MONSOON_HAVELI && !calm) {
        for (i in 0 until 8) {
            val fall = (i * 0.13f + t * 0.6f) % 1f
            val x = w * ((i * 0.29f) % 1f)
            drawLine(Color.White.copy(alpha = 0.35f), Offset(x, fall * h), Offset(x - 2f * density, fall * h + 7f * density), strokeWidth = 0.8f * density)
        }
    }
}

/** Warm corridor: panelled walls converging on a lit end, floorboards and a runner. */
@Composable
private fun CorridorBackdrop(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        drawRect(Brush.verticalGradient(listOf(Color(0xFF1C140E), Color(0xFF120C08), Color(0xFF0B0705))))
        val vp = Offset(w / 2f, h * 0.42f)
        // Light at the far end.
        drawCircle(
            Brush.radialGradient(listOf(Color(0xFFFFD58A).copy(alpha = 0.22f), Color.Transparent), center = vp, radius = w * 0.8f),
            radius = w * 0.8f,
            center = vp
        )
        // Floor.
        val floor = Path().apply {
            moveTo(0f, h)
            lineTo(w, h)
            lineTo(vp.x + w * 0.08f, vp.y + h * 0.06f)
            lineTo(vp.x - w * 0.08f, vp.y + h * 0.06f)
            close()
        }
        drawPath(floor, Brush.verticalGradient(listOf(Color(0xFF2A1A10), Color(0xFF4A2E1A)), startY = vp.y, endY = h))
        for (i in 0..8) {
            val fx = w * i / 8f
            drawLine(Color.Black.copy(alpha = 0.25f), Offset(fx, h), Offset(vp.x + (fx - w / 2f) * 0.16f, vp.y + h * 0.06f), strokeWidth = 1f)
        }
        val runner = Path().apply {
            moveTo(w * 0.28f, h)
            lineTo(w * 0.72f, h)
            lineTo(vp.x + w * 0.035f, vp.y + h * 0.06f)
            lineTo(vp.x - w * 0.035f, vp.y + h * 0.06f)
            close()
        }
        drawPath(runner, Color(0xFF5E1F24).copy(alpha = 0.8f))
        drawPath(runner, Color(0xFFC9A04E).copy(alpha = 0.35f), style = Stroke(width = 1.5f))
        // Wall sconces.
        for (side in 0 until 2) {
            for (k in 0 until 3) {
                val f = 1f - k * 0.3f
                val x = if (side == 0) w * (0.04f + k * 0.12f) else w * (0.96f - k * 0.12f)
                val y = vp.y - h * 0.14f * f
                drawCircle(
                    Brush.radialGradient(listOf(Color(0xFFFFC46B).copy(alpha = 0.30f * f), Color.Transparent), center = Offset(x, y), radius = 40f * density * f),
                    radius = 40f * density * f,
                    center = Offset(x, y)
                )
            }
        }
    }
}

/** One-time banner: "New rooms are open". */
@Composable
fun CorridorHintBanner(palette: ThemePalette, onOpen: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = modifier
            .widthIn(max = 520.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.horizontalGradient(listOf(palette.elevatedSurface, lerp(palette.elevatedSurface, palette.accentGold, 0.12f))))
            .border(1.dp, palette.accentGold.copy(alpha = 0.7f), shape)
            .clickable(role = Role.Button, onClickLabel = "Open the corridor of rooms", onClick = onOpen)
            .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Canvas(modifier = Modifier.size(26.dp, 34.dp)) {
            val path = archPath(size.width, size.height, ArchKind.ROUND)
            drawPath(path, Brush.verticalGradient(listOf(Color(0xFF8A5A30), Color(0xFF4E2F16))))
            drawPath(path, palette.accentGold, style = Stroke(width = 1.5f * density))
            drawCircle(Color(0xFFFFE2A0), radius = 2f * density, center = Offset(size.width * 0.78f, size.height * 0.6f))
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                "New rooms are open",
                fontFamily = FontFamily.Serif,
                fontSize = 16.sp,
                color = palette.primaryText
            )
            Text(
                "Tap the menu at the top right → Change room",
                fontSize = 12.sp,
                lineHeight = 16.sp,
                color = palette.secondaryText
            )
        }
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClickLabel = "Dismiss", onClick = onDismiss),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.Close, contentDescription = "Dismiss", tint = palette.secondaryText, modifier = Modifier.size(18.dp))
        }
    }
}
