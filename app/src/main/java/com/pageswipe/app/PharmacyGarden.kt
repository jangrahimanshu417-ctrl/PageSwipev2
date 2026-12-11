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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import kotlin.math.cos
import kotlin.math.sin

// ---------------------------------------------------------------------------------------------------------------
// v3.1.0 "Lighter days": one small flower for every time the reader answered "Yes, thanks" to "Feeling a little
// lighter?". A quiet garden bed on the Pharmacy home. No streaks, no goals, nothing to beat: it only grows.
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

private val GardenPetals: Array<Color> = arrayOf(
    Color(0xFFF2A13B), Color(0xFFE07A7A), Color(0xFFA98FD6), Color(0xFFFFF3D6),
    Color(0xFF8FB8E0), Color(0xFFF4C842), Color(0xFFF08A6C), Color(0xFFF2A7C3)
)

/**
 * Seeded flower places (normalised 0..1) that never reshuffle as the garden grows: flower i always lands in the
 * same spot with the same look. Past [GARDEN_MAX_FLOWERS] the bed fills with small, denser blooms instead.
 */
private class GardenBed(count: Int) {
    val n = count.coerceIn(0, GARDEN_MAX_FLOWERS)
    val x = FloatArray(n)
    val ground = FloatArray(n)
    val tall = FloatArray(n)
    val tilt = FloatArray(n)
    val petals = IntArray(n)
    val color = IntArray(n)
    val bloom = FloatArray(n)
    val leaf = FloatArray(n)
    val extra = (count - GARDEN_MAX_FLOWERS).coerceIn(0, GARDEN_MAX_EXTRA)
    val ex = FloatArray(extra)
    val ey = FloatArray(extra)
    val er = FloatArray(extra)
    val ec = IntArray(extra)

    init {
        for (i in 0 until n) {
            val rnd = java.util.Random(7919L * (i + 1) + 17L)
            val golden = (0.5f + i * 0.6180339f) % 1f
            x[i] = (0.04f + 0.92f * golden + (rnd.nextFloat() - 0.5f) * 0.03f).coerceIn(0.03f, 0.97f)
            ground[i] = rnd.nextFloat()
            tall[i] = 0.35f + 0.45f * rnd.nextFloat()
            tilt[i] = (rnd.nextFloat() - 0.5f) * 14f
            petals[i] = 5 + rnd.nextInt(3)
            color[i] = rnd.nextInt(GardenPetals.size)
            bloom[i] = 0.75f + 0.5f * rnd.nextFloat()
            leaf[i] = if (rnd.nextBoolean()) 1f else -1f
        }
        for (j in 0 until extra) {
            val rnd = java.util.Random(104729L * (j + 1) + 3L)
            ex[j] = rnd.nextFloat()
            ey[j] = rnd.nextFloat()
            er[j] = 0.6f + 0.6f * rnd.nextFloat()
            ec[j] = rnd.nextInt(GardenPetals.size)
        }
    }
}

/**
 * The "Lighter days" card: a small painted garden bed (one flower per "Yes, thanks"), its caption and a gentle line.
 * Static drawing (no animation), cached per size and count.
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
                .height(104.dp)
                .semantics { contentDescription = if (count == 0) "An empty garden bed" else "A garden bed with $count flowers" }
                .drawWithCache {
                    val w = size.width
                    val h = size.height
                    val sky = Brush.verticalGradient(listOf(Color(0xFFF7E2B8), Color(0xFFEFCB8E), Color(0xFFE2B57A)))
                    val sun = Brush.radialGradient(
                        0f to Color(0x99FFF4D6),
                        1f to Color(0x00FFF4D6),
                        center = Offset(w * 0.82f, h * 0.2f),
                        radius = h * 0.9f
                    )
                    val hillTop = h * 0.5f
                    val hills = Path()
                    hills.moveTo(0f, h * 0.62f)
                    hills.cubicTo(w * 0.2f, hillTop - h * 0.06f, w * 0.38f, hillTop + h * 0.08f, w * 0.55f, h * 0.56f)
                    hills.cubicTo(w * 0.72f, hillTop - h * 0.04f, w * 0.86f, hillTop + h * 0.02f, w, h * 0.58f)
                    hills.lineTo(w, h)
                    hills.lineTo(0f, h)
                    hills.close()
                    val soilTop = h * 0.78f
                    val soil = Brush.verticalGradient(listOf(Color(0xFF7A5232), Color(0xFF4E321D)), startY = soilTop, endY = h)
                    val stemW = 1.4.dp.toPx()
                    val petalBase = 3.2.dp.toPx()
                    val leafLen = 5.dp.toPx()
                    onDrawBehind { // kt_check:ignore (CacheDrawScope member)
                        drawRect(brush = sky)
                        drawRect(brush = sun)
                        drawPath(hills, Color(0xFF9DB07A), alpha = 0.55f)
                        drawRect(Color(0xFF7E9A5A), topLeft = Offset(0f, h * 0.7f), size = Size(w, soilTop - h * 0.7f))
                        drawRect(brush = soil, topLeft = Offset(0f, soilTop), size = Size(w, h - soilTop))
                        // Dense little blooms once the bed is full.
                        for (j in 0 until bed.extra) {
                            val c = Offset(w * bed.ex[j], h * 0.7f + (soilTop - h * 0.7f) * 0.2f + (h - soilTop) * 0.7f * bed.ey[j])
                            drawCircle(GardenPetals[bed.ec[j]], radius = 1.8.dp.toPx() * bed.er[j], center = c, alpha = 0.9f)
                        }
                        for (i in 0 until bed.n) {
                            val baseX = w * bed.x[i]
                            val baseY = soilTop + (h - soilTop) * (0.15f + 0.6f * bed.ground[i])
                            val stemH = (baseY - h * 0.16f) * bed.tall[i]
                            val tipX = baseX + stemH * sin(Math.toRadians(bed.tilt[i].toDouble())).toFloat()
                            val tipY = baseY - stemH
                            drawLine(Color(0xFF557A3A), Offset(baseX, baseY), Offset(tipX, tipY), strokeWidth = stemW, cap = StrokeCap.Round)
                            val midX = (baseX + tipX) * 0.5f
                            val midY = (baseY + tipY) * 0.5f + stemH * 0.12f
                            rotate(degrees = 35f * bed.leaf[i], pivot = Offset(midX, midY)) {
                                drawOval(
                                    Color(0xFF6E9448),
                                    topLeft = Offset(midX - (if (bed.leaf[i] > 0f) 0f else leafLen), midY - leafLen * 0.28f),
                                    size = Size(leafLen, leafLen * 0.56f)
                                )
                            }
                            val pr = petalBase * bed.bloom[i]
                            val petalColor = GardenPetals[bed.color[i]]
                            val k = bed.petals[i]
                            for (q in 0 until k) {
                                val a = q * (6.2831855f / k) + bed.tilt[i] * 0.05f
                                drawCircle(petalColor, radius = pr, center = Offset(tipX + cos(a) * pr * 0.95f, tipY + sin(a) * pr * 0.95f))
                            }
                            drawCircle(Color(0xFF8A5A1E), radius = pr * 0.62f, center = Offset(tipX, tipY))
                            drawCircle(Color(0xFFF7D77A), radius = pr * 0.28f, center = Offset(tipX - pr * 0.15f, tipY - pr * 0.15f), alpha = 0.8f)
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
