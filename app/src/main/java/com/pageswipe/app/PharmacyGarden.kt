package com.pageswipe.app

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------------------------------------------
// v3.1.0 "Lighter days": one small flower for every time the reader answered "Yes, thanks" to "Feeling a little
// lighter?". A quiet garden bed on the Pharmacy home. No streaks, no goals, nothing to beat: it only grows.
// v3.2.0: the flowers are hand-painted (lw_flower_1..6: cosmos, lavender, buttercup, daisy, poppy, forget-me-not).
// ---------------------------------------------------------------------------------------------------------------

/** What the garden knows: how many flowers, the day of the newest one (epoch day, -1 = none) and its feeling. */
internal class LighterGarden(val count: Int, val lastDay: Long, val lastFeeling: String) {
    companion object {
        val EMPTY = LighterGarden(0, -1L, "")
    }
}

/** The "Yes, thanks" count and dates, kept in the Pharmacy's (Morning) prefs so the profile backup carries them. */
internal object LighterDays {
    private const val KEY_COUNT = "pharm_lighter_count"
    private const val KEY_DAYS = "pharm_lighter_days"
    private const val KEY_LAST_FEELING = "pharm_lighter_last"
    private const val MAX_DAYS = 400

    /** Adds one flower for today. Cheap (in-memory prefs + an async write); safe on any thread. */
    fun record(context: Context, feelingKey: String) {
        runCatching {
            val prefs = morningPrefs(context)
            val today = LocalDate.now().toEpochDay()
            val old = prefs.getString(KEY_DAYS, null).orEmpty()
            val days = ArrayList<String>()
            if (old.isNotBlank()) days.addAll(old.split(',').filter { it.isNotBlank() })
            days.add(today.toString())
            while (days.size > MAX_DAYS) days.removeAt(0)
            prefs.edit()
                .putInt(KEY_COUNT, prefs.getInt(KEY_COUNT, 0) + 1)
                .putString(KEY_DAYS, days.joinToString(","))
                .putString(KEY_LAST_FEELING, feelingKey)
                .apply()
        }
    }

    /** Reads the garden (call off the main thread when convenient; it is small). */
    fun read(context: Context): LighterGarden = runCatching {
        val prefs = morningPrefs(context)
        val count = prefs.getInt(KEY_COUNT, 0).coerceAtLeast(0)
        val days = prefs.getString(KEY_DAYS, null).orEmpty()
        val last = days.substringAfterLast(',', days).trim().toLongOrNull() ?: -1L
        LighterGarden(count, last, prefs.getString(KEY_LAST_FEELING, null).orEmpty())
    }.getOrDefault(LighterGarden.EMPTY)
}

private const val GARDEN_MAX_FLOWERS = 60
private const val GARDEN_MAX_EXTRA = 140
private const val GARDEN_KINDS = 6

/**
 * Seeded flower places that never reshuffle as the garden grows: flower i always lands in the same spot with the
 * same kind, size and lean. [depth] 0 is the back of the bed (small, a little hazy), 1 the front (larger). Past
 * [GARDEN_MAX_FLOWERS] the bed fills with small, denser blooms of the same painted flowers instead.
 */
private class GardenBed(count: Int) {
    val n = count.coerceIn(0, GARDEN_MAX_FLOWERS)
    val x = FloatArray(n)
    val depth = FloatArray(n)
    val size = FloatArray(n)
    val tilt = FloatArray(n)
    val kind = IntArray(n)
    val flip = BooleanArray(n)
    val extra = (count - GARDEN_MAX_FLOWERS).coerceIn(0, GARDEN_MAX_EXTRA)
    val ex = FloatArray(extra)
    val ey = FloatArray(extra)
    val es = FloatArray(extra)
    val ek = IntArray(extra)
    val eflip = BooleanArray(extra)
    /** Flowers in drawing order: back rows first. */
    val order: IntArray
    /** The first index in [order] of a front-half flower (drawn after the haze). */
    val frontFrom: Int

    init {
        for (i in 0 until n) {
            val rnd = java.util.Random(7919L * (i + 1) + 17L)
            val golden = (0.5f + i * 0.6180339f) % 1f
            x[i] = (0.04f + 0.92f * golden + (rnd.nextFloat() - 0.5f) * 0.03f).coerceIn(0.03f, 0.97f)
            depth[i] = rnd.nextFloat()
            size[i] = 0.86f + 0.26f * rnd.nextFloat()
            tilt[i] = (rnd.nextFloat() - 0.5f) * 10f
            kind[i] = rnd.nextInt(GARDEN_KINDS)
            flip[i] = rnd.nextBoolean()
        }
        for (j in 0 until extra) {
            val rnd = java.util.Random(104729L * (j + 1) + 3L)
            ex[j] = rnd.nextFloat()
            ey[j] = rnd.nextFloat()
            es[j] = 0.75f + 0.5f * rnd.nextFloat()
            ek[j] = rnd.nextInt(GARDEN_KINDS)
            eflip[j] = rnd.nextBoolean()
        }
        order = (0 until n).sortedBy { depth[it] }.toIntArray()
        var k = 0
        while (k < order.size && depth[order[k]] < 0.5f) k++
        frontFrom = k
    }
}

/** Soft light blotches on the bed (seeded, drawn once): they give the earth and moss a painted, uneven feel. */
private class GardenWash {
    val n = 9
    val x = FloatArray(n)
    val y = FloatArray(n)
    val r = FloatArray(n)
    val light = BooleanArray(n)

    init {
        val rnd = java.util.Random(4242L)
        for (i in 0 until n) {
            x[i] = rnd.nextFloat()
            y[i] = rnd.nextFloat()
            r[i] = 0.12f + 0.16f * rnd.nextFloat()
            light[i] = i % 3 == 0
        }
    }
}

private fun gardenFlowerRes(kind: Int): Int = when (kind) {
    0 -> R.drawable.lw_flower_1
    1 -> R.drawable.lw_flower_2
    2 -> R.drawable.lw_flower_3
    3 -> R.drawable.lw_flower_4
    4 -> R.drawable.lw_flower_5
    else -> R.drawable.lw_flower_6
}

/** One painted flower standing on (baseX, baseY), [h] px tall, mirrored when [flip], leaning [tilt] degrees. */
private fun DrawScope.drawGardenFlower(image: ImageBitmap, baseX: Float, baseY: Float, h: Float, tilt: Float, flip: Boolean, alpha: Float) {
    val w = h * image.width.toFloat() / image.height.toFloat()
    val left = (baseX - w / 2f).roundToInt()
    val top = (baseY - h).roundToInt()
    val dst = IntSize(w.roundToInt().coerceAtLeast(1), h.roundToInt().coerceAtLeast(1))
    withTransform({
        rotate(tilt, Offset(baseX, baseY))
        if (flip) scale(-1f, 1f, Offset(baseX, baseY))
    }) {
        drawImage(
            image = image,
            srcOffset = IntOffset.Zero,
            srcSize = IntSize(image.width, image.height),
            dstOffset = IntOffset(left, top),
            dstSize = dst,
            alpha = alpha,
            filterQuality = FilterQuality.Medium
        )
    }
}

/**
 * The "Lighter days" card: a small painted garden bed (one hand-painted flower per "Yes, thanks"), its caption and
 * a gentle line. Static drawing (no animation), cached per size, count and decoded flowers.
 */
@Composable
internal fun LighterDaysGarden(
    palette: ThemePalette,
    garden: LighterGarden,
    lastFeelingLabel: String?,
    modifier: Modifier = Modifier,
) {
    val count = garden.count
    val bed = remember(count) { GardenBed(count) }
    val wash = remember { GardenWash() }
    val wanted = count > 0
    val f1 = rememberPharmSprite(R.drawable.lw_flower_1, enabled = wanted)
    val f2 = rememberPharmSprite(R.drawable.lw_flower_2, enabled = wanted)
    val f3 = rememberPharmSprite(R.drawable.lw_flower_3, enabled = wanted)
    val f4 = rememberPharmSprite(R.drawable.lw_flower_4, enabled = wanted)
    val f5 = rememberPharmSprite(R.drawable.lw_flower_5, enabled = wanted)
    val f6 = rememberPharmSprite(R.drawable.lw_flower_6, enabled = wanted)
    val flowers: Array<ImageBitmap?> = remember(f1, f2, f3, f4, f5, f6) { arrayOf(f1, f2, f3, f4, f5, f6) }
    val shape = RoundedCornerShape(20.dp)
    val today = remember { LocalDate.now().toEpochDay() }
    val caption = when (count) {
        0 -> "Lighter days"
        1 -> "Lighter days · 1 flower"
        else -> "Lighter days · $count flowers"
    }
    val line = when {
        count == 0 -> "Each time a story leaves you a little lighter, a small flower grows here."
        garden.lastDay == today && !lastFeelingLabel.isNullOrBlank() -> "The newest bloomed today, after “$lastFeelingLabel”."
        garden.lastDay == today -> "The newest bloomed today."
        else -> "One flower for each time a story left you a little lighter."
    }
    Column(
        modifier
            .clip(shape)
            .background(palette.cardSurface)
            .border(1.dp, palette.accentGold.copy(alpha = 0.35f), shape)
    ) {
        Spacer(
            Modifier
                .fillMaxWidth()
                .height(124.dp)
                .semantics { contentDescription = if (count == 0) "An empty garden bed" else "A garden bed with $count flowers" }
                .drawWithCache {
                    val w = size.width
                    val h = size.height
                    val groundTop = h * 0.58f
                    val sky = Brush.verticalGradient(
                        0f to Color(0xFFF8E9C6),
                        0.45f to Color(0xFFF1D6A4),
                        1f to Color(0xFFE6C08A),
                        startY = 0f,
                        endY = groundTop + 8.dp.toPx()
                    )
                    val sun = Brush.radialGradient(
                        0f to Color(0xA6FFF6DC),
                        1f to Color(0x00FFF6DC),
                        center = Offset(w * 0.82f, h * 0.12f),
                        radius = h * 1.1f
                    )
                    // The bed: a soft hint of moss melting into warm earth (no hard edges).
                    val earthTop = groundTop - 12.dp.toPx()
                    val earth = Brush.verticalGradient(
                        0f to Color(0x0096A766),
                        0.16f to Color(0xE696A766),
                        0.3f to Color(0xFF8C8A55),
                        0.52f to Color(0xFF86683F),
                        1f to Color(0xFF5E4026),
                        startY = earthTop,
                        endY = h
                    )
                    val haze = Brush.verticalGradient(
                        0f to Color(0x00F6E4BE),
                        0.5f to Color(0x2EF6E4BE),
                        1f to Color(0x00F6E4BE),
                        startY = groundTop - h * 0.3f,
                        endY = groundTop + (h - groundTop) * 0.5f
                    )
                    val washes = Array(wash.n) { i ->
                        val c = Offset(w * wash.x[i], groundTop + (h - groundTop) * wash.y[i])
                        val tone = if (wash.light[i]) Color(0x33F3DDA8) else Color(0x2E2A1A0C)
                        Brush.radialGradient(listOf(tone, tone.copy(alpha = 0f)), center = c, radius = w * wash.r[i])
                    }
                    val washCenters = Array(wash.n) { i -> Offset(w * wash.x[i], groundTop + (h - groundTop) * wash.y[i]) }
                    val bedDepth = h - groundTop - 4.dp.toPx()
                    val backH = h * 0.34f
                    val frontH = h * 0.62f
                    val budH = 15.dp.toPx()
                    onDrawBehind { // kt_check:ignore (CacheDrawScope member)
                        drawRect(brush = sky)
                        drawRect(brush = sun)
                        drawRect(brush = earth, topLeft = Offset(0f, earthTop), size = Size(w, h - earthTop))
                        clipRect(top = groundTop - 2.dp.toPx()) {
                            for (i in washes.indices) {
                                val rr = w * wash.r[i]
                                scale(scaleX = 1f, scaleY = 0.35f, pivot = washCenters[i]) {
                                    drawCircle(washes[i], radius = rr, center = washCenters[i])
                                }
                            }
                        }
                        // Back half of the bed: smaller, a little hazy.
                        for (k in 0 until bed.frontFrom) {
                            val i = bed.order[k]
                            val img = flowers[bed.kind[i]] ?: continue
                            val d = bed.depth[i]
                            val baseY = groundTop + bedDepth * (0.08f + 0.9f * d)
                            val fh = (backH + (frontH - backH) * d) * bed.size[i]
                            drawGardenFlower(img, w * bed.x[i], baseY, fh, bed.tilt[i], bed.flip[i], 0.78f + 0.22f * d)
                        }
                        drawRect(brush = haze)
                        // Past the sixtieth flower: small blooms of the same flowers, close to the earth.
                        for (j in 0 until bed.extra) {
                            val img = flowers[bed.ek[j]] ?: continue
                            val baseY = groundTop + bedDepth * (0.25f + 0.75f * bed.ey[j])
                            drawGardenFlower(img, w * bed.ex[j], baseY, budH * bed.es[j] * (0.8f + 0.4f * bed.ey[j]), 0f, bed.eflip[j], 0.95f)
                        }
                        for (k in bed.frontFrom until bed.order.size) {
                            val i = bed.order[k]
                            val img = flowers[bed.kind[i]] ?: continue
                            val d = bed.depth[i]
                            val baseY = groundTop + bedDepth * (0.08f + 0.9f * d)
                            val fh = (backH + (frontH - backH) * d) * bed.size[i]
                            drawGardenFlower(img, w * bed.x[i], baseY, fh, bed.tilt[i], bed.flip[i], 1f)
                        }
                    }
                }
        )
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
