package com.pageswipe.app

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------------------------------------------
// v3.1.0 "Lighter days": one flower for every time the reader answered "Yes, thanks" to "Feeling a little
// lighter?". No streaks, no goals, nothing to beat: it only grows.
// v3.3.0: the flowers live on a hand-painted hillside (GardenScene.kt). Each flower remembers its DATE and the
// STORY TITLE that left him lighter (never the feeling). This file keeps the data and the home card, which is now
// a still, cropped view of the same hillside; a tap opens the garden.
// ---------------------------------------------------------------------------------------------------------------

/**
 * What the garden knows: how many flowers, the newest one's day (epoch day, -1 = none), the kept days and story
 * titles (newest last; titles start with v3.3, so older flowers have none) and the highest milestone revealed.
 */
internal class LighterGarden(
    val count: Int,
    val lastDay: Long,
    val days: LongArray,
    val titles: List<String>,
    val milestoneSeen: Int,
) {
    companion object {
        val EMPTY = LighterGarden(0, -1L, LongArray(0), emptyList(), 0)
    }
}

/** The "Yes, thanks" count, days and titles, kept in the Pharmacy's (Morning) prefs so the profile backup carries them. */
internal object LighterDays {
    private const val KEY_COUNT = "pharm_lighter_count"
    private const val KEY_DAYS = "pharm_lighter_days"

    // v3.3.0: no longer written (nothing reads it, and the garden never names a feeling). Older installs and
    // backups may still carry "pharm_lighter_last"; it is left as it is.

    /** v3.3.0: a JSON array of story titles, aligned with the END of the days list (same cap). */
    private const val KEY_TITLES = "pharm_lighter_titles"

    /** v3.3.0: the highest garden milestone already revealed (GardenMath.level). */
    private const val KEY_MILESTONE_SEEN = "pharm_garden_milestone_seen"
    private const val MAX_DAYS = 400

    /**
     * Adds one flower for today, remembering [storyTitle]. [feelingKey] is accepted for the callers' convenience
     * but deliberately not stored. Cheap (in-memory prefs + an async write); safe on any thread.
     */
    @Suppress("UNUSED_PARAMETER")
    fun record(context: Context, feelingKey: String, storyTitle: String) {
        runCatching {
            val prefs = morningPrefs(context)
            val today = LocalDate.now().toEpochDay()
            val days = parseDays(prefs.getString(KEY_DAYS, null))
            days.add(today)
            while (days.size > MAX_DAYS) days.removeAt(0)
            val titles = parseTitles(prefs.getString(KEY_TITLES, null))
            titles.add(storyTitle.trim().take(200))
            while (titles.size > MAX_DAYS) titles.removeAt(0)
            val arr = JSONArray()
            for (t in titles) arr.put(t)
            prefs.edit()
                .putInt(KEY_COUNT, prefs.getInt(KEY_COUNT, 0) + 1)
                .putString(KEY_DAYS, days.joinToString(","))
                .putString(KEY_TITLES, arr.toString())
                .apply()
        }
    }

    /** Reads the garden (call off the main thread when convenient; it is small). */
    fun read(context: Context): LighterGarden = runCatching {
        val prefs = morningPrefs(context)
        val days = parseDays(prefs.getString(KEY_DAYS, null))
        val titles = parseTitles(prefs.getString(KEY_TITLES, null))
        val count = maxOf(prefs.getInt(KEY_COUNT, 0).coerceAtLeast(0), days.size)
        val dayArray = LongArray(days.size) { days[it] }
        val last = if (dayArray.isEmpty()) -1L else dayArray[dayArray.size - 1]
        LighterGarden(count, last, dayArray, titles, prefs.getInt(KEY_MILESTONE_SEEN, 0))
    }.getOrDefault(LighterGarden.EMPTY)

    fun milestoneSeen(context: Context): Int = runCatching {
        morningPrefs(context).getInt(KEY_MILESTONE_SEEN, 0)
    }.getOrDefault(0)

    fun setMilestoneSeen(context: Context, level: Int) {
        runCatching { morningPrefs(context).edit().putInt(KEY_MILESTONE_SEEN, level.coerceAtLeast(0)).apply() }
    }

    /** v3.4.0: where he left the watering can, "x,y" plate fractions (GardenMath.formatCanPos); a morningPrefs key, so
     *  the profile backup carries it. */
    private const val KEY_CAN_POS = "pharm_garden_can_pos"

    /** The can's spot (x, y plate fractions, on the meadow), or null for the default place. */
    fun canSpot(context: Context): FloatArray? = runCatching {
        GardenMath.parseCanPos(morningPrefs(context).getString(KEY_CAN_POS, null))
    }.getOrNull()

    fun setCanSpot(context: Context, x: Float, y: Float) {
        runCatching { morningPrefs(context).edit().putString(KEY_CAN_POS, GardenMath.formatCanPos(x, y)).apply() }
    }

    private fun parseDays(raw: String?): ArrayList<Long> {
        val out = ArrayList<Long>()
        if (raw.isNullOrBlank()) return out
        for (part in raw.split(',')) {
            val v = part.trim().toLongOrNull()
            if (v != null) out.add(v)
        }
        return out
    }

    private fun parseTitles(raw: String?): ArrayList<String> {
        val out = ArrayList<String>()
        if (raw.isNullOrBlank()) return out
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) out.add(arr.optString(i, ""))
        } catch (_: Exception) {
        }
        return out
    }
}

/**
 * The "Lighter days" card on the Pharmacy home: a still, cropped view of the garden's hillside (the plate for the
 * time of day, every flower in its place, the milestones already revealed), its caption and a gentle line. Drawn
 * once into its own layer (no animation). A tap opens the garden.
 */
@Composable
internal fun LighterDaysGarden(
    palette: ThemePalette,
    garden: LighterGarden,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current.applicationContext
    val count = garden.count
    val band = remember { GardenMath.band(LocalTime.now().hour) }
    var plate by remember { mutableStateOf<ImageBitmap?>(GardenArt.cachedCardPlate(band)) }
    var art by remember { mutableStateOf<GardenStaticArt?>(GardenArt.cachedStatic()) }
    var layout by remember { mutableStateOf<GardenLayout?>(GardenLayouts.peek(count)) }
    LaunchedEffect(band) {
        if (plate == null) {
            val img: ImageBitmap? = withContext(Dispatchers.IO) { GardenArt.cardPlate(context, band) }
            if (img != null) plate = img
        }
    }
    LaunchedEffect(count > 0) {
        if (count > 0 && art == null) {
            val a: GardenStaticArt? = withContext(Dispatchers.IO) { GardenArt.loadStatic(context) }
            if (a != null) art = a
        }
    }
    LaunchedEffect(count) {
        if (layout?.n != count.coerceAtMost(GardenMath.MAX_PLACED)) {
            val l: GardenLayout = withContext(Dispatchers.Default) { GardenLayouts.get(count) }
            layout = l
        }
    }
    val moon = remember(band) {
        if (band == GardenMath.BAND_NIGHT) gardenNightFilter(1f, 0f) else null
    }
    val stoneTint = remember(band) { if (band == GardenMath.BAND_NIGHT) moon else gardenStoneDayFilter(band) }
    // The painted tufts are golden; morning and midday grass is greener (same tints as the garden).
    val tuftTint = remember(band) {
        when (band) {
            GardenMath.BAND_MORNING -> ColorFilter.lighting(Color(0.88f, 1f, 0.86f), Color.Black)
            GardenMath.BAND_MIDDAY -> ColorFilter.lighting(Color(0.80f, 1f, 0.70f), Color.Black)
            GardenMath.BAND_NIGHT -> moon
            else -> null
        }
    }
    val shape = RoundedCornerShape(20.dp)
    val today = remember { LocalDate.now().toEpochDay() }
    val caption = when (count) {
        0 -> "Lighter days"
        1 -> "Lighter days · 1 flower"
        else -> "Lighter days · $count flowers"
    }
    val line = when {
        count == 0 -> "Each time a story leaves you a little lighter, a small flower grows here."
        // v3.2.1: the home screen never names a feeling the reader chose.
        garden.lastDay == today -> "The newest bloomed today."
        else -> "One flower for each time a story left you a little lighter."
    }
    Column(
        modifier
            .clip(shape)
            .background(palette.cardSurface)
            .border(1.dp, palette.accentGold.copy(alpha = 0.35f), shape)
            .clickable(role = Role.Button, onClickLabel = "Visit your garden") { onOpen() }
    ) {
        // v3.4: a wider card (tablets, landscape) shows a wider crop of the same heart, a little taller, never stretched.
        val screenH = rememberScreenShape().heightDp
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val wantH = (maxWidth * 0.51f).coerceIn(176.dp, 260.dp)
            val cardH = if (wantH > (screenH * 0.42f).dp) maxOf((screenH * 0.42f).dp, 150.dp) else wantH
            Spacer(
                Modifier
                    .fillMaxWidth()
                    .height(cardH)
                    .semantics {
                        contentDescription = when (count) {
                            0 -> "Your garden, waiting for its first flower"
                            1 -> "Your garden, 1 flower"
                            else -> "Your garden, $count flowers"
                        }
                    }
                    .graphicsLayer { alpha = 1f }
                    .drawWithCache {
                        val img = plate
                        val a = art
                        val lay = layout
                        val cw = size.width
                        val chh = size.height
                        // A close crop of the heart of the garden (the first flowers and the path), like the garden opens:
                        // at most 46 % of the plate's height and 90 % of its width, so a wide card sees more of the meadow.
                        val sc = gardenCardScale(cw, chh)
                        val pw = 1536f * sc
                        val ph = 1024f * sc
                        val ox = (cw / 2f - (GardenMath.HEART_X - 0.07f) * pw).coerceIn(cw - pw, 0f)
                        val oy = (chh - gardenCardBottom(chh / ph) * ph).coerceIn(chh - ph, 0f)
                        val seen = garden.milestoneSeen.coerceAtMost(GardenMath.level(count))
                        onDrawBehind { // kt_check:ignore (CacheDrawScope member)
                            if (img == null) {
                                drawRect(Color(0xFF55683E))
                            } else {
                                drawImage(
                                    image = img,
                                    srcOffset = IntOffset.Zero,
                                    srcSize = IntSize(img.width, img.height),
                                    dstOffset = IntOffset(ox.roundToInt(), oy.roundToInt()),
                                    dstSize = IntSize(pw.roundToInt(), ph.roundToInt()),
                                    filterQuality = FilterQuality.Medium
                                )
                            }
                            if (a != null && lay != null && img != null) {
                                translate(ox, oy) {
                                    drawGardenStill(a, lay, pw, ph, seen, moon, tuftTint, stoneTint, ox, cw)
                                }
                            }
                        }
                    }
            )
        }
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Text(
                text = caption.uppercase(),
                color = palette.accentGold,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp,
                letterSpacing = 1.8.sp
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = line,
                color = palette.secondaryText,
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                fontSize = 13.sp,
                lineHeight = 18.sp
            )
        }
    }
}

/** The home card's plate scale: at most 46 % of the plate's height and 90 % of its width in view (never stretched). */
internal fun gardenCardScale(cw: Float, chh: Float): Float = maxOf(chh / (0.46f * 1024f), cw / (0.9f * 1536f))

/** The plate y at the home card's bottom edge for a card showing [visible] of the plate's height: the front of the
 *  meadow; a thin strip (a very wide card) is lifted toward the heart so the flower heads stay in view. */
internal fun gardenCardBottom(visible: Float): Float = if (visible >= 0.4f) 0.975f else 0.975f - (0.4f - visible) * 0.6f

/** The garden without motion: flowers, stones, lantern, tree, bench and birdbath in depth order (home card). */
private fun DrawScope.drawGardenStill(
    art: GardenStaticArt,
    lay: GardenLayout,
    pw: Float,
    ph: Float,
    level: Int,
    filter: ColorFilter?,
    tuftFilter: ColorFilter?,
    stoneFilter: ColorFilter?,
    ox: Float,
    cw: Float,
) {
    val left = -ox - 0.05f * cw
    val right = -ox + 1.05f * cw
    for (k in lay.order.indices) {
        val id = lay.order[k]
        if (id >= 0) {
            val bx = lay.x[id] * pw
            if (bx < left || bx > right) continue
            val kind = lay.kind[id]
            val by = lay.y[id] * ph
            val fh = lay.h[id] * ph
            drawGardenEllipse(art.shade, bx, by, 0.17f * fh, 0.045f * fh, 0.3f, false)
            drawGardenSprite(art.flowers[kind], bx, by, fh, FLOWER_BASE_X[kind], FLOWER_BASE_Y, lay.lean[id], lay.flip[id], 1f, 1f, 1f, filter)
            val tuft = art.tufts[lay.tuft[id]]
            val tw = lay.tuftW[id] * fh
            drawGardenSprite(tuft, bx, by + 0.02f * fh, tw * tuft.height / tuft.width, 0.5f, 0.88f, 0f, lay.tuftFlip[id], 1f, 1f, 1f, tuftFilter)
            continue
        }
        val e = -1 - id
        if (e < GardenLayout.EXTRA_LANTERN) {
            if (level < GardenMath.LEVEL_PATH) continue
            val x = GardenMath.STONE_X[e]
            val y = GardenMath.STONE_Y[e]
            val img = art.stones[e % art.stones.size]
            val sw = GardenMath.stoneW(y) * ph
            val sh = sw * img.height / img.width
            drawGardenEllipse(art.shade, x * pw, y * ph + 0.26f * sh, 0.56f * sw, 0.32f * sh, 0.38f, false)
            drawGardenSprite(img, x * pw, y * ph, sh, 0.5f, 0.62f, GardenMath.STONE_ROT[e], e % 2 == 1, 1f, 1f, 1f, stoneFilter)
        } else if (e == GardenLayout.EXTRA_LANTERN && level >= GardenMath.LEVEL_LANTERN) {
            drawGardenSprite(art.lantern, GardenMath.LANTERN_X * pw, GardenMath.LANTERN_Y * ph, GardenMath.lanternH() * ph, 0.14f, 0.99f, 0f, false, 1f, 1f, 1f, filter)
        } else if (e == GardenLayout.EXTRA_TREE && level >= GardenMath.LEVEL_TREE) {
            drawGardenSprite(art.tree, GardenMath.TREE_X * pw, GardenMath.TREE_Y * ph, GardenMath.treeH() * ph, 0.49f, 0.99f, 0f, false, 1f, 1f, 1f, filter)
        } else if (e == GardenLayout.EXTRA_BENCH && level >= GardenMath.LEVEL_TREE) {
            drawGardenSprite(art.bench, GardenMath.BENCH_X * pw, GardenMath.BENCH_Y * ph, GardenMath.benchH() * ph, 0.5f, 0.97f, 0f, false, 1f, 1f, 1f, filter)
        } else if (e == GardenLayout.EXTRA_BIRDBATH && level >= GardenMath.LEVEL_BIRDBATH) {
            drawGardenSprite(art.birdbath, GardenMath.BIRDBATH_X * pw, GardenMath.BIRDBATH_Y * ph, GardenMath.birdbathH() * ph, 0.53f, 0.99f, 0f, false, 1f, 1f, 1f, filter)
        }
    }
}
