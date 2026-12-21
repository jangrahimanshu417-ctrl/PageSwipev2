package com.pageswipe.app

import android.content.Context
import android.content.SharedPreferences
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

// ---------------------------------------------------------------------------
// v3.1 Easter eggs in the rooms (the wordmark ex-libris stays in EasterEgg.kt):
//  - Secret Room: a hidden door past the last door of the Corridor opens Ansh's Study (Corridor.kt).
//  - Bunniwell bunny: about one cold start in fifty, a tiny bunny hops along the bottom shelf edge.
//  - Midnight owl: opening the app between 00:00 and 00:10 finds a sleepy owl with a bedtime story.
//  - Lamp-chain trick: seven quick pulls of the lamp chain spell ANSH in stars (RoomControl.kt).
// All of them fade only with calm motion, draw their motion in the draw phase and never block a touch
// outside their own small targets.
// ---------------------------------------------------------------------------

object RoomEggs {
    private const val PREFS = "leafwhirl_eggs"
    private const val KEY_SECRET = "secret_room_found"
    private const val KEY_OWL = "owl_night"

    private var secret: MutableState<Boolean>? = null

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Observable "Ansh's Study has been found" flag (read from prefs once per process). */
    fun secretRoomState(context: Context): MutableState<Boolean> {
        val existing = secret
        if (existing != null) return existing
        val loaded = runCatching { prefs(context).getBoolean(KEY_SECRET, false) }.getOrDefault(false)
        val created = mutableStateOf(loaded)
        secret = created
        return created
    }

    fun secretRoomFound(context: Context): Boolean = secretRoomState(context).value

    fun markSecretRoomFound(context: Context) {
        val state = secretRoomState(context)
        if (state.value) return
        state.value = true
        runCatching { prefs(context).edit().putBoolean(KEY_SECRET, true).apply() }
    }

    /** One roll per process: about one app open in fifty meets the bunny. */
    val bunnyRolled: Boolean by lazy { kotlin.random.Random.nextInt(50) == 0 }

    /** Set once the bunny has appeared in this process. */
    @Volatile
    var bunnySeen: Boolean = false

    /** True between 00:00 and 00:10 local time when the owl has not been out tonight. */
    fun owlDue(context: Context, now: LocalDateTime = LocalDateTime.now()): Boolean {
        if (now.hour != 0 || now.minute >= 10) return false
        val tonight = now.toLocalDate().toString()
        return runCatching { prefs(context).getString(KEY_OWL, null) != tonight }.getOrDefault(false)
    }

    fun markOwlShown(context: Context) {
        runCatching { prefs(context).edit().putString(KEY_OWL, LocalDate.now().toString()).apply() }
    }

    /** A pocket dose (else a story) from the Pharmacy's "Can't sleep" shelf. Off the main thread. */
    internal fun sleeplessStory(context: Context): Pair<PharmacyFeeling, PharmacyStory>? {
        val feeling = PharmacyEngine.feelings(context).firstOrNull { it.key == "sleepless" } ?: return null
        if (feeling.stories.isEmpty()) return null
        val plan = PharmacyEngine.plan(context, feeling, freshAvailable = false, doseOnly = true, avoidId = null)
        val story = plan.story ?: feeling.stories.firstOrNull { it.isDose } ?: feeling.stories.first()
        PharmacyEngine.record(context, feeling.key, story, countTap = false)
        return Pair(feeling, story)
    }
}

/** True once Ansh's Study has been found; recomposes the caller when it is found. */
@Composable
fun rememberSecretRoomFound(): Boolean {
    val context = LocalContext.current
    val state = remember(context) { RoomEggs.secretRoomState(context) }
    return state.value
}

// ---------------------------------------------------------------------------
// The shelf-edge eggs: Bunniwell bunny and the midnight owl
// ---------------------------------------------------------------------------

/**
 * Draws along the bottom edge of the main room's content (the shelf edge above the bottom bar). Place it in a
 * Box aligned to the bottom; it takes no touches except on the bunny, the owl and their little card.
 * [visible]: the home tab is on screen and nothing covers the room.
 */
@Composable
fun RoomShelfEggs(
    palette: ThemePalette,
    calmMotion: Boolean,
    visible: Boolean,
    onReadingLogged: (Int, Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var owlDue by remember { mutableStateOf(false) }
    var owlOn by remember { mutableStateOf(false) }
    var bunnyOn by remember { mutableStateOf(false) }
    var story by remember { mutableStateOf<Pair<PharmacyFeeling, PharmacyStory>?>(null) }
    val visibleNow by rememberUpdatedState(visible)

    // The owl is checked each time the app comes to the front (ON_START), once per night.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START && !owlOn && !owlDue && RoomEggs.owlDue(context)) owlDue = true
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(owlDue, visible) {
        if (owlDue && visible && !owlOn) {
            delay(900L)
            if (visibleNow) {
                RoomEggs.markOwlShown(context)
                owlDue = false
                owlOn = true
            }
        }
    }
    LaunchedEffect(visible) {
        if (!visible) {
            bunnyOn = false
            return@LaunchedEffect
        }
        if (!RoomEggs.bunnyRolled || RoomEggs.bunnySeen) return@LaunchedEffect
        delay(4000L)
        if (visibleNow && !owlOn && !RoomEggs.bunnySeen) {
            RoomEggs.bunnySeen = true
            bunnyOn = true
        }
    }

    if (owlOn || bunnyOn) {
        BoxWithConstraints(modifier = modifier.fillMaxWidth().height(150.dp)) {
            val widthPx = constraints.maxWidth.toFloat()
            if (bunnyOn && visible) {
                BunniwellBunny(
                    palette = palette,
                    calmMotion = calmMotion,
                    widthPx = widthPx,
                    onDone = { bunnyOn = false }
                )
            }
            if (owlOn && visible) {
                MidnightOwl(
                    palette = palette,
                    calmMotion = calmMotion,
                    onTap = {
                        owlOn = false
                        scope.launch {
                            val pick = withContext(Dispatchers.IO) {
                                try {
                                    RoomEggs.sleeplessStory(context)
                                } catch (_: Exception) {
                                    null
                                }
                            }
                            if (pick != null) story = pick
                        }
                    },
                    onGone = { owlOn = false },
                    modifier = Modifier.align(Alignment.BottomEnd)
                )
            }
        }
    }

    val open = story
    if (open != null) {
        PharmacyStoryReader(
            palette = palette,
            calmMotion = calmMotion,
            kicker = "A bedtime story · " + open.first.label,
            moodKey = open.first.key,
            story = open.second,
            canAnother = false,
            onAnother = {},
            onClose = { story = null },
            onReadingLogged = onReadingLogged,
            artKey = open.first.key
        )
    }
}

private const val HOP_SECONDS = 6f
private const val HOP_COUNT = 9f
private const val WAVE_SECONDS = 1.8f

// v3.5.2 painted bunny: the Meadow's lw_g_bunny_sit (143 x 240) and lw_g_bunny_hop (384 x 250), both facing left
// and mirrored here (it always travels right). One sprite at a time, hard-swapped: never a cross-fade.
/** Part of every hop spent sitting on the shelf (landing squash, then the crouch before take-off). */
private const val HOP_GROUND = 0.4f
/** Squash at landing and at take-off (the sprite swaps at that peak). */
private const val HOP_SQUASH = 0.09f
/** The sitting sprite's feet line (fraction of its height). */
private const val EGG_SIT_AY = 0.98f
/**
 * The leaping sprite's drawn height for a sitting sprite 1 tall. v3.6.4: 0.84, as in the Meadow
 * (GardenMath.BUNNY_HOP_PER_SIT): the painted body (eye, inner ear) is about 1.24-1.3x bigger in the hop sprite's
 * pixels, so 250 / 240 / 1.24 = 0.84 keeps the bunny the same size mid-hop (it was 250 / 240 x 0.74 = 0.77).
 */
private const val EGG_HOP_PER_SIT = 0.84f
/** The leaping sprite's anchor (under the body, at the line of the hind feet), as in the Meadow. */
private const val EGG_HOP_AX = 0.47f
/** The happy wiggle after a tap: ± degrees, about the feet. */
private const val EGG_WIGGLE_DEG = 6f

/** Effective hop time: the bunny finishes the hop it is in, sits and waves, then hops on. */
private fun bunnyHopTime(t: Float, landAt: Float): Float = when {
    landAt < 0f || t < landAt -> t
    t < landAt + WAVE_SECONDS -> landAt
    else -> t - WAVE_SECONDS
}

@Composable
private fun BunniwellBunny(palette: ThemePalette, calmMotion: Boolean, widthPx: Float, onDone: () -> Unit) {
    val density = LocalDensity.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val sizePx = with(density) { 44.dp.toPx() }
    val hopPx = with(density) { 13.dp.toPx() }
    var gone by remember { mutableStateOf(false) }
    val clock = rememberLifeClock(running = !calmMotion && !gone)
    val landAt = remember { mutableFloatStateOf(-1f) }
    val lanternX = remember { mutableFloatStateOf(0f) }
    val fade = remember { Animatable(if (calmMotion) 0f else 1f) }
    val lantern = remember { Animatable(0f) }
    var tapped by remember { mutableStateOf(false) }
    var lanternLit by remember { mutableStateOf(false) }
    var cardOpen by remember { mutableStateOf(false) }
    val travel = widthPx + 2f * sizePx
    // v3.5: on wide screens (unfolded, tablet, wide paintings) the bunny takes more hops of the same size and
    // the same pace instead of a few giant leaps across the whole width.
    val phoneTravel = with(density) { 411.dp.toPx() } + 2f * sizePx
    val hopCount = max(HOP_COUNT, floor(HOP_COUNT * travel / phoneTravel + 0.5f))
    val hopSeconds = HOP_SECONDS * hopCount / HOP_COUNT
    val calmX = widthPx * 0.30f
    val context = LocalContext.current
    // Painted sprites (sit, hop), decoded off the main thread. Nothing is drawn until they are ready (the bunny
    // starts off screen anyway); the code-drawn bunny is only the fallback if decoding fails.
    val art = remember { mutableStateOf<Array<ImageBitmap>?>(null) }
    val artFailed = remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val res = context.resources
        val loaded = withContext(Dispatchers.Default) {
            decodeRoomSprites(res, intArrayOf(R.drawable.lw_g_bunny_sit, R.drawable.lw_g_bunny_hop))
        }
        if (loaded == null) artFailed.value = true else art.value = loaded
    }

    /** Hops so far (whole part) and progress through the current one (fraction) at hop time [e]. */
    fun hopP(e: Float): Float = (e / hopSeconds).coerceIn(0f, 1f) * hopCount

    /** Progress through the leap of a hop whose local time is [u] (0…1), or -1 while it sits on the shelf. */
    fun airK(u: Float): Float = if (u < HOP_GROUND) -1f else (u - HOP_GROUND) / (1f - HOP_GROUND)

    fun hopX(e: Float): Float {
        val p = hopP(e)
        val i = floor(p)
        val k = airK(p - i)
        val f = if (k < 0f) 0f else 0.5f * k + 0.5f * k * k * (3f - 2f * k)
        return -sizePx + travel * (i + f) / hopCount
    }

    LaunchedEffect(Unit) {
        if (calmMotion) {
            fade.animateTo(1f, tween(450))
            delay(5000L)
            if (tapped) delay(1500L)
            fade.animateTo(0f, tween(450))
        } else {
            snapshotFlow { clock.seconds >= hopSeconds + (if (landAt.floatValue >= 0f) WAVE_SECONDS else 0f) }.first { it }
        }
        gone = true
    }
    LaunchedEffect(gone, lanternLit, cardOpen) {
        if (gone && !lanternLit && !cardOpen) onDone()
    }

    fun onTap() {
        if (tapped || gone) return
        tapped = true
        view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
        if (calmMotion) {
            landAt.floatValue = 0f
            lanternX.floatValue = calmX - sizePx * 0.55f
        } else {
            val t = clock.seconds
            val hopDur = hopSeconds / hopCount
            val p = hopP(t)
            // Sitting: stay right here. In the air: finish the leap and sit where it lands.
            val land = if (airK(p - floor(p)) < 0f) t else min(ceil(t / hopDur) * hopDur, hopSeconds)
            landAt.floatValue = land
            lanternX.floatValue = hopX(land) - sizePx * 0.55f
        }
        lanternLit = true
        cardOpen = true
        scope.launch {
            if (!calmMotion) delay(350L)
            lantern.animateTo(1f, tween(if (calmMotion) 400 else 600, easing = FastOutSlowInEasing))
            delay(1600L)
            lantern.animateTo(0f, tween(2600, easing = LinearEasing))
            lanternLit = false
        }
    }

    // Code-drawn fallback colours (used only if the painted sprites fail to decode).
    val white = Color(0xFFFFFDF8)
    val outline = lerp(Color(0xFFCFC6BA), palette.secondaryText, 0.2f)
    val pink = Color(0xFFF4A6B4)

    Box(modifier = Modifier.fillMaxSize()) {
        // The little lantern left behind.
        if (lanternLit) {
            Box(
                modifier = Modifier
                    .offset { IntOffset(lanternX.floatValue.roundToInt(), 0) }
                    .align(Alignment.BottomStart)
                    .size(26.dp, 40.dp)
                    .graphicsLayer { alpha = lantern.value }
                    .drawWithCache {
                        val halo = Brush.radialGradient(
                            0f to Color(0xFFFFE2A0).copy(alpha = 0.85f),
                            0.45f to Color(0xFFFFC46B).copy(alpha = 0.30f),
                            1f to Color.Transparent,
                            center = Offset(size.width / 2f, size.height * 0.62f),
                            radius = size.width * 1.1f
                        )
                        onDrawBehind { // kt_check:ignore (CacheDrawScope member)
                            drawLittleLantern(halo)
                        }
                    }
            )
        }
        if (!gone) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .offset {
                        if (calmMotion) {
                            IntOffset(calmX.roundToInt(), 0)
                        } else {
                            val e = bunnyHopTime(clock.seconds, landAt.floatValue)
                            val p = hopP(e)
                            val k = airK(p - floor(p))
                            val y = if (e >= hopSeconds || k < 0f) 0f else -sin(k * PI.toFloat()) * hopPx
                            IntOffset(hopX(e).roundToInt(), y.roundToInt())
                        }
                    }
                    .size(44.dp)
                    .graphicsLayer {
                        alpha = fade.value
                        if (!calmMotion) {
                            // Squash and stretch about the feet: a squash on landing and in the crouch before
                            // take-off (the sprite swaps at that peak), a slight stretch through the leap.
                            val e = bunnyHopTime(clock.seconds, landAt.floatValue)
                            val p = hopP(e)
                            val u = p - floor(p)
                            val k = airK(u)
                            if (e >= hopSeconds) {
                                scaleX = 1f
                                scaleY = 1f
                            } else if (k < 0f) {
                                val g = u / HOP_GROUND
                                val land = (1f - g / 0.35f).coerceIn(0f, 1f)
                                val c = ((g - 0.55f) / 0.45f).coerceIn(0f, 1f)
                                var sq = HOP_SQUASH * max(land, c * c * (3f - 2f * c))
                                // Sitting out a tap's wiggle: ease the held squash away, and back just before it hops on.
                                val landT = landAt.floatValue
                                val w = clock.seconds - landT
                                if (landT >= 0f && w >= 0f && w <= WAVE_SECONDS) {
                                    sq *= max(1f - w / 0.25f, (w - WAVE_SECONDS + 0.25f) / 0.25f).coerceIn(0f, 1f)
                                }
                                scaleY = 1f - sq
                                scaleX = 1f + 0.55f * sq
                            } else {
                                val st = sin(k * PI.toFloat())
                                scaleY = 1f + 0.04f * st
                                scaleX = 1f - 0.03f * st
                            }
                            transformOrigin = TransformOrigin(0.5f, 1f)
                        }
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        enabled = !tapped,
                        onClickLabel = "Say hello to the bunny",
                        role = Role.Button
                    ) { onTap() }
                    .drawWithCache {
                        val line = Stroke(width = 1.1f * this@drawWithCache.density)
                        val mouth = Stroke(width = 0.9f * this@drawWithCache.density, cap = StrokeCap.Round)
                        onDrawBehind { // kt_check:ignore (CacheDrawScope member)
                            val land = landAt.floatValue
                            val sprites = art.value
                            if (sprites != null) {
                                // Sitting on the shelf, or one leap: a hard swap between the two, never both.
                                val e = if (calmMotion) 0f else bunnyHopTime(clock.seconds, land)
                                val p = hopP(e)
                                val k = if (calmMotion || e >= hopSeconds) -1f else airK(p - floor(p))
                                // A tap: a soft happy wiggle about the feet while it sits (none with calm motion).
                                val w = clock.seconds - land
                                val tilt = if (calmMotion || land < 0f || k >= 0f || w < 0f || w > WAVE_SECONDS) {
                                    0f
                                } else {
                                    EGG_WIGGLE_DEG * sin(w * 2f * PI.toFloat() * 1.4f) * sin(w / WAVE_SECONDS * PI.toFloat())
                                }
                                val sit = size.height
                                if (k >= 0f) {
                                    drawEggSprite(sprites[1], size.width / 2f, size.height, sit * EGG_HOP_PER_SIT, EGG_HOP_AX, 1f, true, 0f)
                                } else {
                                    drawEggSprite(sprites[0], size.width / 2f, size.height, sit, 0.5f, EGG_SIT_AY, true, tilt)
                                }
                            } else if (artFailed.value) {
                                val wave = when {
                                    land < 0f -> 0f
                                    calmMotion -> 0.6f
                                    else -> {
                                        val k = clock.seconds - land
                                        if (k < 0f || k > WAVE_SECONDS) 0f else 0.55f + 0.45f * sin(k * 2f * PI.toFloat() * 1.6f)
                                    }
                                }
                                drawChibiBunny(white, outline, pink, line, mouth, wave)
                            }
                        }
                    }
            )
        }
        if (cardOpen) {
            BrighterDaysCard(
                palette = palette,
                calmMotion = calmMotion,
                onClose = { cardOpen = false },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 58.dp, start = 24.dp, end = 24.dp)
            )
        }
    }
}

/**
 * A painted sprite whose point ([ax], [ay]) of the image (fractions) lands on (x, y), [h] px tall, turned by [rot]
 * degrees about that point and mirrored there when [flip] (the egg sprites face left). Sub-pixel exact: the sprite is
 * scaled, never placed in a rounded rectangle, so a slowly moving bunny never shimmers.
 */
private fun DrawScope.drawEggSprite(img: ImageBitmap, x: Float, y: Float, h: Float, ax: Float, ay: Float, flip: Boolean, rot: Float) {
    if (h < 0.5f || img.height <= 0) return
    val k = h / img.height
    withTransform({
        translate(left = x, top = y)
        rotate(degrees = rot, pivot = Offset.Zero)
        scale(scaleX = if (flip) -k else k, scaleY = k, pivot = Offset.Zero)
    }) {
        drawImage(img, topLeft = Offset(-ax * img.width, -ay * img.height))
    }
}

/** The code-drawn fallback (if the painted sprites fail to decode): a chibi bunny facing right, 100-unit box. */
private fun DrawScope.drawChibiBunny(white: Color, outline: Color, pink: Color, line: Stroke, mouth: Stroke, wave: Float) {
    val u = size.minDimension / 100f
    fun o(x: Float, y: Float) = Offset(x * u, y * u)
    fun s(w: Float, h: Float) = Size(w * u, h * u)
    drawOval(Color.Black.copy(alpha = 0.13f), topLeft = o(20f, 94f), size = s(60f, 7f))
    // Tail and body.
    drawCircle(white, radius = 8f * u, center = o(26f, 76f))
    drawCircle(outline, radius = 8f * u, center = o(26f, 76f), style = line)
    drawOval(white, topLeft = o(28f, 58f), size = s(46f, 40f))
    drawOval(outline, topLeft = o(28f, 58f), size = s(46f, 40f), style = line)
    drawOval(white, topLeft = o(34f, 89f), size = s(16f, 9f))
    drawOval(white, topLeft = o(56f, 89f), size = s(16f, 9f))
    drawOval(outline, topLeft = o(34f, 89f), size = s(16f, 9f), style = line)
    drawOval(outline, topLeft = o(56f, 89f), size = s(16f, 9f), style = line)
    // Ears.
    rotate(degrees = -12f, pivot = o(44f, 30f)) {
        drawOval(white, topLeft = o(37f, -2f), size = s(14f, 36f))
        drawOval(outline, topLeft = o(37f, -2f), size = s(14f, 36f), style = line)
        drawOval(pink.copy(alpha = 0.7f), topLeft = o(40.5f, 4f), size = s(7f, 24f))
    }
    rotate(degrees = 14f, pivot = o(60f, 30f)) {
        drawOval(white, topLeft = o(53f, -4f), size = s(14f, 36f))
        drawOval(outline, topLeft = o(53f, -4f), size = s(14f, 36f), style = line)
        drawOval(pink.copy(alpha = 0.7f), topLeft = o(56.5f, 2f), size = s(7f, 24f))
    }
    // Head.
    drawCircle(white, radius = 25f * u, center = o(52f, 46f))
    drawCircle(outline, radius = 25f * u, center = o(52f, 46f), style = line)
    // Eyes, cheeks, nose and a small "w" mouth.
    val eye = Color(0xFF2A2230)
    drawOval(eye, topLeft = o(41.5f, 41f), size = s(5.5f, 7.5f))
    drawOval(eye, topLeft = o(60f, 41f), size = s(5.5f, 7.5f))
    drawCircle(Color.White, radius = 1.3f * u, center = o(43.5f, 43f))
    drawCircle(Color.White, radius = 1.3f * u, center = o(62f, 43f))
    drawCircle(pink.copy(alpha = 0.55f), radius = 5.2f * u, center = o(37f, 55f))
    drawCircle(pink.copy(alpha = 0.55f), radius = 5.2f * u, center = o(69f, 55f))
    drawOval(pink, topLeft = o(51f, 50.5f), size = s(4.5f, 3.2f))
    drawArc(eye.copy(alpha = 0.7f), 20f, 140f, false, topLeft = o(48.5f, 52.5f), size = s(5f, 4f), style = mouth)
    drawArc(eye.copy(alpha = 0.7f), 20f, 140f, false, topLeft = o(53f, 52.5f), size = s(5f, 4f), style = mouth)
    // The front paw: resting on the body, or raised and waving.
    val angle = -150f * wave
    rotate(degrees = angle, pivot = o(64f, 66f)) {
        drawOval(white, topLeft = o(60f, 64f), size = s(9f, 14f))
        drawOval(outline, topLeft = o(60f, 64f), size = s(9f, 14f), style = line)
    }
}

/** A small brass lantern with a warm glass and a soft halo. */
private fun DrawScope.drawLittleLantern(halo: Brush) {
    val w = size.width
    val h = size.height
    drawRect(halo)
    val brass = Color(0xFFC9A04E)
    val dark = Color(0xFF6E5020)
    drawLine(dark, Offset(w * 0.5f, h * 0.12f), Offset(w * 0.5f, h * 0.30f), strokeWidth = 1.2f * density)
    drawCircle(dark, radius = w * 0.09f, center = Offset(w * 0.5f, h * 0.10f), style = Stroke(width = 1f * density))
    drawRect(brass, topLeft = Offset(w * 0.28f, h * 0.30f), size = Size(w * 0.44f, h * 0.07f))
    drawRect(Color(0xFFFFE6A8).copy(alpha = 0.95f), topLeft = Offset(w * 0.32f, h * 0.37f), size = Size(w * 0.36f, h * 0.44f))
    drawCircle(Color(0xFFFFF4D0), radius = w * 0.08f, center = Offset(w * 0.5f, h * 0.60f))
    drawLine(dark.copy(alpha = 0.7f), Offset(w * 0.32f, h * 0.37f), Offset(w * 0.32f, h * 0.81f), strokeWidth = 1f * density)
    drawLine(dark.copy(alpha = 0.7f), Offset(w * 0.68f, h * 0.37f), Offset(w * 0.68f, h * 0.81f), strokeWidth = 1f * density)
    drawRect(brass, topLeft = Offset(w * 0.24f, h * 0.81f), size = Size(w * 0.52f, h * 0.08f))
}

@Composable
private fun BrighterDaysCard(palette: ThemePalette, calmMotion: Boolean, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val appear = remember { Animatable(0f) }
    val closeNow by rememberUpdatedState(onClose)
    var closing by remember { mutableStateOf(false) }
    LaunchedEffect(closing) {
        if (!closing) {
            appear.animateTo(1f, tween(if (calmMotion) 300 else 420, easing = FastOutSlowInEasing))
            delay(5200L)
        }
        appear.animateTo(0f, tween(320))
        closeNow()
    }
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .graphicsLayer {
                val a = appear.value
                alpha = a
                if (!calmMotion) translationY = (1f - a) * 10f * density
            }
            .widthIn(max = 320.dp)
            .background(palette.elevatedSurface.copy(alpha = 0.96f), shape)
            .border(1.dp, palette.accentGold.copy(alpha = 0.55f), shape)
            .clickable(role = Role.Button, onClickLabel = "Close") { closing = true }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            "A happier corner for brighter days",
            fontFamily = FontFamily.Serif,
            fontStyle = FontStyle.Italic,
            fontSize = 14.sp,
            lineHeight = 19.sp,
            color = palette.primaryText,
            textAlign = TextAlign.Center
        )
    }
}

/** How long the owl's eyes stay closed in a blink. */
private const val OWL_BLINK_MS = 140L

/** How long the owl dozes, eyes closed, before it fades away. */
private const val OWL_DOZE_HOLD_MS = 2500L

@Composable
private fun MidnightOwl(
    palette: ThemePalette,
    calmMotion: Boolean,
    onTap: () -> Unit,
    onGone: () -> Unit,
    modifier: Modifier = Modifier
) {
    val clock = rememberLifeClock(running = !calmMotion)
    val appear = remember { Animatable(0f) }
    val goneNow by rememberUpdatedState(onGone)
    val context = LocalContext.current
    // v3.5.2 painted owl: lw_egg_owl (eyes open) and lw_egg_owl_doze (eyes closed), identical but for the eyes, so a
    // blink or the doze is a hard swap of one sprite (never two owls at once). Decoded off the main thread; nothing
    // is drawn until they are ready, and the code-drawn owl is only the fallback if decoding fails.
    val art = remember { mutableStateOf<Array<ImageBitmap>?>(null) }
    val artFailed = remember { mutableStateOf(false) }
    val dozing = remember { mutableStateOf(false) }
    val blinking = remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val res = context.resources
        val loaded = withContext(Dispatchers.Default) {
            decodeRoomSprites(res, intArrayOf(R.drawable.lw_egg_owl, R.drawable.lw_egg_owl_doze))
        }
        if (loaded == null) artFailed.value = true else art.value = loaded
    }
    LaunchedEffect(Unit) {
        appear.animateTo(1f, tween(if (calmMotion) 400 else 900, easing = FastOutSlowInEasing))
        // The owl dozes off after a minute if nobody comes by: its eyes close, and a moment later it fades.
        delay(60_000L)
        dozing.value = true
        delay(OWL_DOZE_HOLD_MS)
        appear.animateTo(0f, tween(700))
        goneNow()
    }
    LaunchedEffect(calmMotion) {
        // A natural blink every 4–7 s while awake (none with calm motion).
        if (calmMotion) return@LaunchedEffect
        try {
            while (!dozing.value) {
                delay(4000L + kotlin.random.Random.nextLong(3001L))
                if (dozing.value) break
                blinking.value = true
                delay(OWL_BLINK_MS)
                blinking.value = false
            }
        } finally {
            blinking.value = false
        }
    }
    val feathers = lerp(palette.primaryText, palette.cardSurface, if (palette.isDarkTheme) 0.38f else 0.30f)
    val ink = palette.accentGold
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = modifier
            .padding(end = 14.dp)
            .graphicsLayer { alpha = appear.value }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClickLabel = "Read a bedtime story",
                role = Role.Button,
                onClick = onTap
            ),
        horizontalAlignment = Alignment.End
    ) {
        Box(
            modifier = Modifier
                .background(palette.elevatedSurface.copy(alpha = 0.95f), shape)
                .border(1.dp, palette.accentGold.copy(alpha = 0.5f), shape)
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Text(
                "A bedtime story, if you'd like",
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                fontSize = 12.sp,
                color = palette.primaryText,
                maxLines = 1
            )
        }
        Box(
            modifier = Modifier
                .padding(end = 10.dp)
                .size(52.dp, 60.dp)
                .graphicsLayer {
                    if (!calmMotion) {
                        val breath = 0.5f + 0.5f * sin(clock.seconds * 2f * PI.toFloat() / 5.2f)
                        scaleX = 1f + 0.025f * breath
                        scaleY = 1f + 0.035f * breath
                        transformOrigin = TransformOrigin(0.5f, 1f)
                    }
                }
                .drawWithCache {
                    onDrawBehind { // kt_check:ignore (CacheDrawScope member)
                        val sprites = art.value
                        if (sprites != null) {
                            val img = if (dozing.value || blinking.value) sprites[1] else sprites[0]
                            // Fitted into the box at the sprite's own aspect, centred, feet on the base.
                            val k = min(size.width / img.width, size.height / img.height)
                            drawEggSprite(img, size.width / 2f, size.height, img.height * k, 0.5f, 1f, false, 0f)
                        } else if (artFailed.value) {
                            drawSleepingOwl(size.width / 2f, size.height, size.height / 78f, feathers, ink, 0.5f)
                        }
                    }
                }
        )
    }
}

// ---------------------------------------------------------------------------
// Lamp-chain trick: the room darkens and stars join into ANSH, then the light returns
// ---------------------------------------------------------------------------

/** Unit-grid stars for A, N, S, H (x 0..1, y 0..1) and the lines joining them (pairs of star indices). */
private val ANSH_STARS: FloatArray = floatArrayOf(
    // A
    0f, 1f, 0.5f, 0f, 1f, 1f, 0.25f, 0.55f, 0.75f, 0.55f,
    // N
    0f, 1f, 0f, 0f, 1f, 1f, 1f, 0f,
    // S
    0.95f, 0.12f, 0.5f, 0f, 0.05f, 0.22f, 0.5f, 0.5f, 0.95f, 0.78f, 0.5f, 1f, 0.05f, 0.88f,
    // H
    0f, 0f, 0f, 1f, 1f, 0f, 1f, 1f, 0f, 0.5f, 1f, 0.5f
)
private val ANSH_LETTER_OF: IntArray = intArrayOf(0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 2, 2, 2, 2, 2, 3, 3, 3, 3, 3, 3)
private val ANSH_LINES: IntArray = intArrayOf(
    0, 1, 1, 2, 3, 4,
    5, 6, 6, 7, 7, 8,
    9, 10, 10, 11, 11, 12, 12, 13, 13, 14, 14, 15,
    16, 17, 18, 19, 20, 21
)
private const val ANSH_GAP = 0.5f
private const val ANSH_LETTER_W = 0.78f

/** Background dust stars: x, y, size, phase. */
private val ANSH_DUST: FloatArray = run {
    val rng = java.util.Random(4127L)
    FloatArray(40 * 4) { i -> if (i % 4 == 3) rng.nextFloat() * 6.2832f else rng.nextFloat() }
}

/** v3.2: the letter vertices that carry the large eight-ray star (apex, corners, the S's ends). */
private val ANSH_MAJOR: BooleanArray = BooleanArray(22) { i -> i == 1 || i == 6 || i == 7 || i == 10 || i == 14 || i == 16 || i == 19 }

/** v3.2 painted starlight: lw_star_1 (large), lw_star_2 (sparkle), lw_star_3 (twinkle), lw_star_4 (soft orb). */
private val ANSH_SPRITES: IntArray = intArrayOf(
    R.drawable.lw_star_1, R.drawable.lw_star_2, R.drawable.lw_star_3, R.drawable.lw_star_4
)
private val ANSH_GOLD_CORE = Color(0xFFFFEBC0)
private val ANSH_GOLD_GLOW = Color(0xFFFFC56E)

/**
 * Full-screen moment after seven quick pulls of the lamp chain. About 5.4 s (3.4 s with calm motion,
 * which only fades); a tap ends it early. [onDone] is called once it has faded away.
 * v3.2: painted stars (lw_star_*) with a soft bloom and slow twinkle, lines drawn in as thin gold light.
 */
@Composable
fun AnshConstellationMoment(calmMotion: Boolean, onDone: () -> Unit) {
    val context = LocalContext.current
    val progress = remember { Animatable(0f) }
    val out = remember { Animatable(1f) }
    val doneNow by rememberUpdatedState(onDone)
    var finishing by remember { mutableStateOf(false) }
    val total = if (calmMotion) 3400 else 5400
    val stars = remember { mutableStateOf<Array<ImageBitmap>?>(null) }
    LaunchedEffect(Unit) {
        val res = context.resources
        stars.value = withContext(Dispatchers.Default) { decodeRoomSprites(res, ANSH_SPRITES) }
    }
    LaunchedEffect(finishing) {
        if (!finishing) {
            progress.animateTo(1f, tween(total, easing = LinearEasing))
        } else {
            out.animateTo(0f, tween(380))
        }
        doneNow()
    }
    val look = remember { SkyLook(true) }
    val totalSec = total / 1000f

    FoldSafeDialog(
        onDismissRequest = { finishing = true },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { dialogWindow?.setDimAmount(0f) }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = out.value }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClickLabel = "Bring the light back"
                ) { finishing = true }
                .drawWithCache {
                    val glowBrush = Brush.radialGradient(
                        0f to ANSH_GOLD_CORE.copy(alpha = 0.75f),
                        0.3f to ANSH_GOLD_GLOW.copy(alpha = 0.30f),
                        1f to Color.Transparent,
                        center = Offset.Zero,
                        radius = 1f
                    )
                    val veil = Brush.verticalGradient(listOf(look.top, look.mid, look.bottom))
                    onDrawBehind { // kt_check:ignore (CacheDrawScope member)
                        drawAnshSky(progress.value * totalSec, totalSec, calmMotion, look, glowBrush, veil, stars.value)
                    }
                }
        )
    }
}

private fun smooth01(x: Float): Float {
    val c = x.coerceIn(0f, 1f)
    return c * c * (3f - 2f * c)
}

/** A painted star sprite centred on (x, y), [sizePx] tall, turned by [rot] degrees. */
private fun DrawScope.anshSprite(img: ImageBitmap, x: Float, y: Float, sizePx: Float, rot: Float, alpha: Float) {
    if (alpha <= 0.004f || sizePx < 1f || img.height <= 0) return
    val k = sizePx / img.height
    withTransform({
        translate(left = x, top = y)
        rotate(degrees = rot, pivot = Offset.Zero)
        scale(scaleX = k, scaleY = k, pivot = Offset.Zero)
    }) {
        drawImage(img, topLeft = Offset(-img.width / 2f, -img.height / 2f), alpha = alpha.coerceIn(0f, 1f))
    }
}

private fun DrawScope.anshBloom(glowBrush: Brush, x: Float, y: Float, r: Float, alpha: Float) {
    if (alpha <= 0.004f || r <= 0.5f) return
    translate(left = x, top = y) {
        scale(scaleX = r, scaleY = r, pivot = Offset.Zero) {
            drawCircle(glowBrush, radius = 1f, center = Offset.Zero, alpha = alpha.coerceIn(0f, 1f))
        }
    }
}

private fun anshX(i: Int, left: Float, scaleU: Float): Float =
    left + (ANSH_LETTER_OF[i] * (ANSH_LETTER_W + ANSH_GAP) + ANSH_STARS[i * 2] * ANSH_LETTER_W) * scaleU

private fun anshY(i: Int, top: Float, letterH: Float): Float = top + ANSH_STARS[i * 2 + 1] * letterH

private fun DrawScope.drawAnshSky(
    t: Float,
    total: Float,
    calm: Boolean,
    look: SkyLook,
    glowBrush: Brush,
    veil: Brush,
    stars: Array<ImageBitmap>?
) {
    val w = size.width
    val h = size.height
    val dp = this.density
    // Dim in, hold, and let the light return.
    val dimIn = if (calm) 0.35f else 0.6f
    val fadeOut = if (calm) 0.5f else 0.8f
    val dim = smooth01(t / dimIn) * (1f - smooth01((t - (total - fadeOut)) / fadeOut))
    if (dim <= 0.002f) return
    drawRect(veil, alpha = 0.88f * dim)
    val life = (t / total).coerceIn(0f, 1f)

    // Background dust: small, faint painted twinkles and orbs, slower than the word.
    val dustZoom = if (calm) 1f else 1f + 0.02f * life
    scale(scaleX = dustZoom, scaleY = dustZoom, pivot = Offset(w / 2f, h / 2f)) {
        for (i in 0 until 40) {
            val x = ANSH_DUST[i * 4] * w
            val y = ANSH_DUST[i * 4 + 1] * h
            val sz = ANSH_DUST[i * 4 + 2]
            val ph = ANSH_DUST[i * 4 + 3]
            val tw = if (calm) 0.7f else 0.4f + 0.6f * abs(sin(t * (0.6f + 0.5f * sz) + ph))
            val a = (0.20f + 0.25f * sz) * tw * dim
            if (stars != null) {
                val img = if (i % 3 == 0) stars[2] else stars[3]
                anshSprite(img, x, y, (5f + 8f * sz) * dp, 0f, a)
            } else {
                drawCircle(look.dust.copy(alpha = (0.5f * a).coerceIn(0f, 1f)), radius = (0.6f + 1.1f * sz) * dp, center = Offset(x, y))
            }
        }
    }

    // Layout of the word: four letters, centred, drifting very slightly closer as it forms.
    val unitsW = 4f * ANSH_LETTER_W + 3f * ANSH_GAP
    val scaleU = min(w * 0.76f / unitsW, h * 0.20f)
    val letterH = scaleU * 1.25f
    val left = (w - unitsW * scaleU) / 2f
    val top = h * 0.42f - letterH / 2f
    val starsAt = if (calm) 0.2f else 0.5f
    val linesAt = if (calm) 0.2f else 1.5f
    val linesDur = if (calm) 0.01f else 1.2f
    val count = ANSH_LETTER_OF.size
    val zoom = if (calm) 1f else 0.97f + 0.05f * smooth01(life * 1.3f)
    scale(scaleX = zoom, scaleY = zoom, pivot = Offset(w / 2f, h * 0.42f)) {
        // Lines first, under the stars: a wide low glow and a thin bright core, fading out at the moving tip.
        val glowW = 5.5f * dp
        val coreW = 1.3f * dp
        val tipLen = 30f * dp
        var k = 0
        val lineCount = ANSH_LINES.size / 2
        while (k < lineCount) {
            val a = ANSH_LINES[k * 2]
            val b = ANSH_LINES[k * 2 + 1]
            val start = linesAt + linesDur * k / lineCount
            val grow = if (calm) smooth01(t / 0.35f) else smooth01((t - start) / 0.45f)
            if (grow > 0f) {
                val ax = anshX(a, left, scaleU)
                val ay = anshY(a, top, letterH)
                val bx = anshX(b, left, scaleU)
                val by = anshY(b, top, letterH)
                val ex = ax + (bx - ax) * grow
                val ey = ay + (by - ay) * grow
                drawLine(
                    ANSH_GOLD_GLOW.copy(alpha = (0.16f * dim).coerceIn(0f, 1f)),
                    Offset(ax, ay), Offset(ex, ey), strokeWidth = glowW, cap = StrokeCap.Round
                )
                val len = kotlin.math.sqrt((ex - ax) * (ex - ax) + (ey - ay) * (ey - ay))
                val coreA = 0.85f * dim
                if (grow >= 0.999f || calm || len <= 0.5f) {
                    drawLine(ANSH_GOLD_CORE.copy(alpha = coreA.coerceIn(0f, 1f)), Offset(ax, ay), Offset(ex, ey), strokeWidth = coreW, cap = StrokeCap.Round)
                } else {
                    // Solid up to the tip, then four steps fading to nothing, and a small spark riding the tip.
                    val tip = min(tipLen, len)
                    val ux = (ex - ax) / len
                    val uy = (ey - ay) / len
                    val sx = ex - ux * tip
                    val sy = ey - uy * tip
                    if (len - tip > 0.5f) {
                        drawLine(ANSH_GOLD_CORE.copy(alpha = coreA.coerceIn(0f, 1f)), Offset(ax, ay), Offset(sx, sy), strokeWidth = coreW, cap = StrokeCap.Round)
                    }
                    for (j in 0 until 4) {
                        val f0 = j / 4f
                        val f1 = (j + 1) / 4f
                        drawLine(
                            ANSH_GOLD_CORE.copy(alpha = (coreA * (1f - (j + 0.5f) / 4f)).coerceIn(0f, 1f)),
                            Offset(sx + ux * tip * f0, sy + uy * tip * f0),
                            Offset(sx + ux * tip * f1, sy + uy * tip * f1),
                            strokeWidth = coreW,
                            cap = StrokeCap.Butt
                        )
                    }
                    anshBloom(glowBrush, ex, ey, 9f * dp, 0.55f * dim)
                    if (stars != null) anshSprite(stars[2], ex, ey, 13f * dp, 0f, 0.9f * dim)
                }
            }
            k++
        }
        // The stars at the letters' vertices: painted starlight with a soft bloom and its own slow twinkle.
        for (i in 0 until count) {
            val appear = if (calm) smooth01(t / 0.35f) else smooth01((t - starsAt - 0.05f * i) / 0.55f)
            if (appear <= 0f) continue
            val x = anshX(i, left, scaleU)
            val y = anshY(i, top, letterH)
            val major = ANSH_MAJOR[i]
            val tw = if (calm) 1f else 0.5f + 0.5f * sin(t * (1.1f + 0.23f * (i % 5)) + i * 1.7f)
            val a = (0.78f + 0.22f * tw) * dim * appear
            val grow = 0.6f + 0.4f * appear
            anshBloom(glowBrush, x, y, (if (major) 20f else 14f) * dp * grow * (0.92f + 0.08f * tw), 0.42f * a)
            if (stars != null) {
                val img = if (major) stars[0] else stars[1]
                val sz = (if (major) 34f else 22f) * dp * grow * (0.93f + 0.09f * tw)
                val rot = if (calm) 0f else (if (major) 5f else 9f) * sin(t * 0.35f + i * 0.9f)
                anshSprite(img, x, y, sz, rot, a)
            } else {
                drawSparkle(x, y, 4.2f * dp * appear, look.label.copy(alpha = a.coerceIn(0f, 1f)))
            }
        }
    }
}
