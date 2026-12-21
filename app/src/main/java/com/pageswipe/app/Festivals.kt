package com.pageswipe.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Month
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

// ---------------------------------------------------------------------------
// v2.6 festivals & seasons: light decorations chosen by the local date.
// Festival beats season. "Festival decorations" in the menu turns them off.
// ---------------------------------------------------------------------------

enum class SeasonDecor(val label: String, val animated: Boolean) {
    DIWALI("Diwali", true),
    HOLI("Holi", true),
    CHRISTMAS("Christmas", true),
    EID_AL_FITR("Eid al-Fitr", true),
    NEW_YEAR("New Year", true),
    MONSOON("Monsoon", true),
    WINTER_FROST("Winter", true),
    AUTUMN_LEAVES("Autumn", true)
}

object FestivalCalendar {
    /*
     * Moving festivals, 2026–2035. Years that could not be verified are left out (no decoration rather than a guess).
     * Verified 2026-12-03 against two sources each:
     *  - Diwali (main Lakshmi Puja day): timeanddate.com/holidays/india/diwali (2026–2031),
     *    timeanddate.com/holidays/india/<year> (2028–2035) and
     *    drikpanchang.com/festivals/lakshmipuja/festivals-lakshmipuja-timings.html?year=<year>. All years agree.
     *  - Holi (Rangwali Holi / Dhulandi, the colour day): timeanddate.com/holidays/india/holi (2026–2031),
     *    timeanddate.com/holidays/india/<year> (2028–2035) and
     *    drikpanchang.com/festivals/holi/festivals-holi-rangwali.html?year=<year>. All years agree.
     *  - Eid al-Fitr (India "Ramzan Id"): timeanddate.com (India holiday pages), drikpanchang.com
     *    (calendars/indian/muslim-festivals/eid-al-fitr) and officeholidays.com. Sources differ by one day for
     *    2026 (Mar 20/21), 2032 (Jan 14/15) and 2034 (Dec 12/13); the timeanddate India date is used and the
     *    day-before → two-days-after window covers both. 2033 has two Eid al-Fitr dates (Jan 3 and Dec 24).
     *    All dates after 2026 depend on the moon sighting.
     */
    private val DIWALI: List<LocalDate> = listOf(
        LocalDate.of(2026, 11, 8),
        LocalDate.of(2027, 10, 29),
        LocalDate.of(2028, 10, 17),
        LocalDate.of(2029, 11, 5),
        LocalDate.of(2030, 10, 26),
        LocalDate.of(2031, 11, 14),
        LocalDate.of(2032, 11, 2),
        LocalDate.of(2033, 10, 22),
        LocalDate.of(2034, 11, 10),
        LocalDate.of(2035, 10, 30)
    )

    private val HOLI: List<LocalDate> = listOf(
        LocalDate.of(2026, 3, 4),
        LocalDate.of(2027, 3, 22),
        LocalDate.of(2028, 3, 11),
        LocalDate.of(2029, 3, 1),
        LocalDate.of(2030, 3, 20),
        LocalDate.of(2031, 3, 9),
        LocalDate.of(2032, 3, 27),
        LocalDate.of(2033, 3, 16),
        LocalDate.of(2034, 3, 5),
        LocalDate.of(2035, 3, 24)
    )

    private val EID_AL_FITR: List<LocalDate> = listOf(
        LocalDate.of(2026, 3, 21),
        LocalDate.of(2027, 3, 10),
        LocalDate.of(2028, 2, 27),
        LocalDate.of(2029, 2, 15),
        LocalDate.of(2030, 2, 5),
        LocalDate.of(2031, 1, 25),
        LocalDate.of(2032, 1, 15),
        LocalDate.of(2033, 1, 3),
        LocalDate.of(2033, 12, 24),
        LocalDate.of(2034, 12, 13),
        LocalDate.of(2035, 12, 2)
    )

    private fun within(date: LocalDate, days: List<LocalDate>, before: Long, after: Long): Boolean =
        days.any { d -> !date.isBefore(d.minusDays(before)) && !date.isAfter(d.plusDays(after)) }

    /** The decoration for a local date, or null for none. */
    fun decorFor(date: LocalDate): SeasonDecor? {
        val m = date.month
        val day = date.dayOfMonth
        return when {
            within(date, DIWALI, 2, 2) -> SeasonDecor.DIWALI
            within(date, HOLI, 1, 0) -> SeasonDecor.HOLI
            within(date, EID_AL_FITR, 1, 2) -> SeasonDecor.EID_AL_FITR
            m == Month.DECEMBER && day in 20..26 -> SeasonDecor.CHRISTMAS
            (m == Month.DECEMBER && day == 31) || (m == Month.JANUARY && day <= 2) -> SeasonDecor.NEW_YEAR
            m == Month.JUNE || m == Month.JULY || m == Month.AUGUST || m == Month.SEPTEMBER -> SeasonDecor.MONSOON
            m == Month.DECEMBER || m == Month.JANUARY || m == Month.FEBRUARY -> SeasonDecor.WINTER_FROST
            m == Month.OCTOBER || m == Month.NOVEMBER -> SeasonDecor.AUTUMN_LEAVES
            else -> null
        }
    }

    fun today(): SeasonDecor? = decorFor(LocalDate.now())

    /** Until a few seconds past the next local midnight, but never longer than half an hour. */
    fun millisToNextCheck(now: LocalDateTime): Long {
        val midnight = now.toLocalDate().plusDays(1).atStartOfDay()
        val toMidnight = Duration.between(now, midnight).toMillis() + 5_000L
        return toMidnight.coerceIn(5_000L, 30L * 60L * 1000L)
    }
}

/**
 * Today's decoration, re-checked just after local midnight (and at least every half hour, which also picks up a
 * clock or time-zone change). Null when [enabled] is false.
 */
@Composable
fun rememberSeasonDecor(enabled: Boolean): SeasonDecor? {
    var decor by remember { mutableStateOf(FestivalCalendar.today()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(FestivalCalendar.millisToNextCheck(LocalDateTime.now()))
            decor = FestivalCalendar.today()
        }
    }
    return if (enabled) decor else null
}

/**
 * v3.6.4: seamless loops on the shared room clock. [LifeClock] wraps every 16200 s (RoomLife.kt LIFE_CLOCK_WRAP, 4.5 h);
 * a plain `sin(t * w)` or `(t * v) % 1` does not run a whole number of times in that, so every festival particle and
 * flicker jumped once per wrap. Each periodic effect is rounded here to a whole number of cycles per wrap (its period
 * divides 16200 s exactly; the rate changes by under 0.1 % for the flickers and at most ~1 % for the slowest drifts),
 * so the clock's wrap lands on the same phase.
 * Pure (no android.*): unit-tested in FestivalCalendarTest.
 */
internal object FestivalLoop {
    /** The room clock's wrap (seconds); must equal RoomLife.kt LIFE_CLOCK_WRAP. */
    const val WRAP = 16200f

    private const val TAU = 6.2831855f

    /** The whole number of cycles per [WRAP] nearest to [perSecond] cycles a second (at least 1). */
    fun cycles(perSecond: Float): Int {
        val n = (perSecond * WRAP).roundToInt()
        return if (n < 1) 1 else n
    }

    /** How far (0 until 1) a loop that runs [n] whole times per [WRAP] is at clock time [t] (Double: exact phases late in the wrap). */
    fun frac(t: Float, n: Int): Float {
        val u = t.toDouble() * n / WRAP.toDouble()
        val f = (u - floor(u)).toFloat()
        return if (f >= 1f) 0f else f
    }

    /** A drift of about [perSecond] loops a second (0 until 1), seamless at the wrap: for `(start + drift) % 1f`. */
    fun drift(t: Float, perSecond: Float): Float = frac(t, cycles(perSecond))

    /** The angle (radians) of an oscillation of about [radPerSecond], seamless at the wrap: for `sin(angle + phase)`. */
    fun angle(t: Float, radPerSecond: Float): Float = frac(t, cycles(radPerSecond / TAU)) * TAU
}

private val FAIRY_BULBS = listOf(Color(0xFFFFE9B0), Color(0xFFFF6B6B), Color(0xFF7BE495), Color(0xFFFFD166), Color(0xFF7DB7FF))
private val BAUBLE_XY = floatArrayOf(-9f, -12f, 7f, -16f, -4f, -26f, 5f, -34f, -11f, -9f, 12f, -8f)
private val BAUBLE_COLORS = listOf(Color(0xFFE63946), Color(0xFFFFD166), Color(0xFF7DB7FF))
private val CONFETTI_GOLDS = listOf(Color(0xFFF6DC97), Color(0xFFE0B85A), Color(0xFFFFF1C8), Color(0xFFC99A45))
private val LEAF_COLORS = listOf(Color(0xFFC2541B), Color(0xFFD9922E), Color(0xFF8E3B1F), Color(0xFFB8732A))

private class DecorParticles(n: Int, seed: Long) {
    val x = FloatArray(n)
    val y = FloatArray(n)
    val speed = FloatArray(n)
    val phase = FloatArray(n)
    val kind = IntArray(n)

    init {
        val rng = java.util.Random(seed)
        for (i in 0 until n) {
            x[i] = rng.nextFloat()
            y[i] = rng.nextFloat()
            speed[i] = 0.5f + rng.nextFloat()
            phase[i] = rng.nextFloat() * 6.2832f
            kind[i] = rng.nextInt(6)
        }
    }
}

/**
 * Draws [decor]. The back layer (particles, tree, lanterns, rain on glass) sits behind the content;
 * the front layer keeps to the very edges (fairy lights at the top, diyas along the bottom, frost
 * in the corners) at gentle alpha. With [calmMotion] nothing moves and there are no particles.
 * Driven by the shared room [clock], which pauses with the app and under full-screen dialogs.
 */
@Composable
fun SeasonalDecorations(decor: SeasonDecor?, front: Boolean, calmMotion: Boolean, clock: LifeClock, modifier: Modifier = Modifier) {
    if (decor == null) return
    val hasLayer = if (front) {
        decor == SeasonDecor.DIWALI || decor == SeasonDecor.CHRISTMAS || decor == SeasonDecor.WINTER_FROST
    } else {
        decor != SeasonDecor.WINTER_FROST
    }
    if (!hasLayer) return
    val particles = remember(decor) { DecorParticles(32, 4242L + decor.ordinal) }
    key(decor, front, calmMotion) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .drawWithCache {
                    val dp1 = 1.dp.toPx()
                    val w = size.width
                    val holiColors = listOf(
                        Color(0xFFFF4FA3), Color(0xFFFFD23F), Color(0xFF3DDC84),
                        Color(0xFF3FA9F5), Color(0xFFFF8A3D), Color(0xFFA66CFF)
                    )
                    val holiBrushes = holiColors.map { c ->
                        Brush.radialGradient(listOf(c.copy(alpha = 0.16f), c.copy(alpha = 0.06f), Color.Transparent), center = Offset.Zero, radius = 70f * dp1)
                    }
                    val diyaGlow = Brush.radialGradient(
                        listOf(Color(0xFFFFB347).copy(alpha = 0.45f), Color.Transparent),
                        center = Offset.Zero,
                        radius = 22f * dp1
                    )
                    val bulbGlow = Brush.radialGradient(
                        listOf(Color.White.copy(alpha = 0.35f), Color.Transparent),
                        center = Offset.Zero,
                        radius = 7f * dp1
                    )
                    val frost = Brush.radialGradient(
                        listOf(Color(0xFFF2F8FF).copy(alpha = 0.34f), Color(0xFFE2EEFF).copy(alpha = 0.10f), Color.Transparent),
                        center = Offset.Zero,
                        radius = 110f * dp1
                    )
                    val leaf = leafPath(7f * dp1)
                    // Shapes built once per size, drawn under translate / scale every frame.
                    val diyaBowl = Path().apply {
                        moveTo(-7f * dp1, -5f * dp1)
                        lineTo(7f * dp1, -5f * dp1)
                        cubicTo(6f * dp1, -1f * dp1, 3f * dp1, 0f, 0f, 0f)
                        cubicTo(-3f * dp1, 0f, -6f * dp1, -1f * dp1, -7f * dp1, -5f * dp1)
                        close()
                    }
                    val unitFlame = Path().apply {
                        moveTo(0f, -1f)
                        cubicTo(0.37f, -0.45f, 0.31f, 0f, 0f, 0f)
                        cubicTo(-0.31f, 0f, -0.37f, -0.45f, 0f, -1f)
                        close()
                    }
                    val wirePath = Path().apply {
                        val spanW = w / 3f
                        val top = 2f * dp1
                        val sag = 7f * dp1
                        for (sIdx in 0 until 3) {
                            val x0 = sIdx * spanW
                            moveTo(x0, top)
                            cubicTo(x0 + spanW * 0.33f, top + sag * 1.33f, x0 + spanW * 0.66f, top + sag * 1.33f, x0 + spanW, top)
                        }
                    }
                    val wireStroke = Stroke(width = 1f * dp1)
                    val treeLight = Path()
                    val treeDark = Path()
                    for (tier in 0 until 3) {
                        val tw = (20f - tier * 5f) * dp1
                        val bottom = -6f * dp1 - tier * 11f * dp1
                        val target = if (tier % 2 == 0) treeLight else treeDark
                        target.moveTo(-tw, bottom)
                        target.lineTo(tw, bottom)
                        target.lineTo(0f, bottom - 18f * dp1)
                        target.close()
                    }
                    val crescent = crescentPath(13f * dp1)
                    val diwaliWarmth = Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.82f to Color.Transparent,
                        1f to Color(0xFFFFA43A).copy(alpha = 0.12f)
                    )
                    val frostDiamond = Path().apply {
                        val d = 2.6f * dp1
                        moveTo(0f, -d)
                        lineTo(d, 0f)
                        lineTo(0f, d)
                        lineTo(-d, 0f)
                        close()
                    }
                    onDrawBehind { // kt_check:ignore (CacheDrawScope member)
                        val t = if (calmMotion) 0f else clock.seconds
                        val calm = calmMotion
                        if (front) {
                            when (decor) {
                                SeasonDecor.DIWALI -> drawDiyaRow(t, calm, dp1, diyaGlow, diyaBowl, unitFlame)
                                SeasonDecor.CHRISTMAS -> drawFairyLights(t, calm, dp1, bulbGlow, wirePath, wireStroke)
                                SeasonDecor.WINTER_FROST -> drawFrostCorners(dp1, frost, frostDiamond, t, calm)
                                else -> Unit
                            }
                        } else {
                            when (decor) {
                                SeasonDecor.DIWALI -> drawDiwaliSparkles(t, calm, dp1, particles, diwaliWarmth)
                                SeasonDecor.HOLI -> if (!calm) drawHoliPowder(t, dp1, particles, holiBrushes) else drawHoliStill(dp1, holiBrushes)
                                SeasonDecor.CHRISTMAS -> drawChristmasTree(w - 40f * dp1, size.height - 12f * dp1, dp1, t, calm, treeLight, treeDark)
                                SeasonDecor.EID_AL_FITR -> drawEid(t, calm, dp1, crescent)
                                SeasonDecor.NEW_YEAR -> if (!calm) drawConfetti(t, dp1, particles) else Unit
                                SeasonDecor.MONSOON -> if (!calm) drawRainOnGlass(t, dp1, particles) else Unit
                                SeasonDecor.AUTUMN_LEAVES -> drawLeaves(t, calm, dp1, particles, leaf)
                                SeasonDecor.WINTER_FROST -> Unit
                            }
                        }
                    }
                }
        )
    }
}

private fun DrawScope.drawDiyaRow(t: Float, calm: Boolean, dp1: Float, glow: Brush, bowl: Path, unitFlame: Path) {
    val w = size.width
    val baseY = size.height - 3f * dp1
    val n = (w / (58f * dp1)).toInt().coerceIn(4, 12)
    val flick1 = FestivalLoop.angle(t, 8.3f)
    val flick2 = FestivalLoop.angle(t, 13.1f)
    val swayA = FestivalLoop.angle(t, 2.1f)
    for (i in 0 until n) {
        val x = w * (i + 0.5f) / n
        val f = if (calm) 0.9f else 0.8f + 0.12f * sin(flick1 + i * 1.7f) + 0.08f * sin(flick2 + i)
        val sway = if (calm) 0f else sin(swayA + i * 0.8f) * 5f
        translate(left = x, top = baseY - 8f * dp1) {
            drawCircle(glow, radius = 22f * dp1, center = Offset.Zero, alpha = f.coerceIn(0f, 1f))
        }
        translate(left = x, top = baseY) {
            // Clay bowl.
            drawPath(bowl, Color(0xFFB5562A).copy(alpha = 0.92f))
            drawLine(Color(0xFFF2B36B).copy(alpha = 0.85f), Offset(-7f * dp1, -5f * dp1), Offset(7f * dp1, -5f * dp1), strokeWidth = 1.1f * dp1)
            // Flame.
            translate(top = -5.3f * dp1) {
                rotate(degrees = sway, pivot = Offset.Zero) {
                    scale(scaleX = 7f * dp1, scaleY = 7f * dp1 * f, pivot = Offset.Zero) {
                        drawPath(unitFlame, Color(0xFFFFC65C))
                    }
                }
            }
            drawCircle(Color(0xFFFFF4D2), radius = 1.1f * dp1, center = Offset(0f, -6.6f * dp1))
        }
    }
}

private fun DrawScope.drawDiwaliSparkles(t: Float, calm: Boolean, dp1: Float, p: DecorParticles, warmth: Brush) {
    val w = size.width
    val h = size.height
    // A warm glow rising from the diyas along the bottom.
    drawRect(warmth)
    if (calm) return
    for (i in 0 until 10) {
        val k = abs(sin(FestivalLoop.angle(t, 0.8f * p.speed[i]) + p.phase[i]))
        if (k > 0.8f) {
            val a = (k - 0.8f) / 0.2f
            drawSparkle(p.x[i] * w, h * (0.55f + 0.4f * p.y[i]), 4f * dp1 * a, Color(0xFFFFD88A).copy(alpha = 0.7f * a))
        }
    }
}

private fun DrawScope.drawFairyLights(t: Float, calm: Boolean, dp1: Float, glow: Brush, wirePath: Path, wireStroke: Stroke) {
    val w = size.width
    val top = 2f * dp1
    val sag = 7f * dp1
    val bulbColors = FAIRY_BULBS
    val spanW = w / 3f
    drawPath(wirePath, Color(0xFF3A3A2A).copy(alpha = 0.55f), style = wireStroke)
    // v3.4: never more than ~40 bulbs, however wide the window (tablets, unfolded, landscape).
    val step = maxOf(26f * dp1, w / 40f)
    val twinkle = FestivalLoop.angle(t, 1.3f)
    var i = 0
    var x = step / 2f
    while (x < w) {
        val local = (x % spanW) / spanW
        val y = top + sag * 4f * local * (1f - local) + 3f * dp1
        val c = bulbColors[i % bulbColors.size]
        val tw = if (calm) 0.85f else 0.55f + 0.45f * abs(sin(twinkle + i * 0.9f))
        translate(left = x, top = y) {
            drawCircle(glow, radius = 7f * dp1, center = Offset.Zero, alpha = tw)
        }
        drawOval(c.copy(alpha = 0.95f * tw), topLeft = Offset(x - 2f * dp1, y - 1f * dp1), size = Size(4f * dp1, 5.5f * dp1))
        x += step
        i++
    }
}

private fun DrawScope.drawFrostCorners(dp1: Float, frost: Brush, diamond: Path, t: Float, calm: Boolean) {
    // v2.7.1: a classy winter corner instead of crystal strokes: a soft frosted haze and a slim
    // antique-gold bracket, like the corner of a fine book plate. No sparkles.
    val w = size.width
    val h = size.height
    val breathe = if (calm) 1f else 0.85f + 0.15f * sin(FestivalLoop.angle(t, 0.25f))
    val gold = Color(0xFFC9A45C)
    val outer = gold.copy(alpha = 0.55f)
    val inner = gold.copy(alpha = 0.32f)
    val inset = 14f * dp1
    val armLong = 46f * dp1
    val armShort = 28f * dp1
    val gap = 4f * dp1
    for (corner in 0 until 4) {
        val c = Offset(if (corner % 2 == 0) 0f else w, if (corner < 2) 0f else h)
        translate(left = c.x, top = c.y) {
            scale(scale = 0.8f * breathe, pivot = Offset.Zero) {
                drawCircle(frost, radius = 110f * dp1, center = Offset.Zero, alpha = 0.55f)
            }
        }
        val sx = if (c.x == 0f) 1f else -1f
        val sy = if (c.y == 0f) 1f else -1f
        val ox = c.x + sx * inset
        val oy = c.y + sy * inset
        // Outer bracket.
        drawLine(outer, Offset(ox, oy), Offset(ox + sx * armLong, oy), strokeWidth = 1.1f * dp1, cap = StrokeCap.Round)
        drawLine(outer, Offset(ox, oy), Offset(ox, oy + sy * armLong), strokeWidth = 1.1f * dp1, cap = StrokeCap.Round)
        // Inner hairline bracket.
        val ix = ox + sx * gap
        val iy = oy + sy * gap
        drawLine(inner, Offset(ix, iy), Offset(ix + sx * armShort, iy), strokeWidth = 0.7f * dp1, cap = StrokeCap.Round)
        drawLine(inner, Offset(ix, iy), Offset(ix, iy + sy * armShort), strokeWidth = 0.7f * dp1, cap = StrokeCap.Round)
        // Small terminal dots and a tiny diamond at the corner.
        drawCircle(outer, radius = 1.4f * dp1, center = Offset(ox + sx * armLong, oy))
        drawCircle(outer, radius = 1.4f * dp1, center = Offset(ox, oy + sy * armLong))
        val d = 2.6f * dp1
        val cx = ix + sx * (gap + d)
        val cy = iy + sy * (gap + d)
        translate(left = cx, top = cy) {
            drawPath(diamond, outer)
        }
    }
}

private fun DrawScope.drawHoliPowder(t: Float, dp1: Float, p: DecorParticles, brushes: List<Brush>) {
    val w = size.width
    val h = size.height
    val bob = FestivalLoop.angle(t, 0.2f)
    for (i in 0 until 9) {
        // Across 1.2 widths (from -0.1 to 1.1) at about 0.008 widths a second.
        val run = (p.x[i] / 1.2f + FestivalLoop.drift(t, 0.008f * p.speed[i] / 1.2f)) % 1f
        val x = (run * 1.2f - 0.1f) * w
        val y = (p.y[i] * 0.9f + 0.05f) * h + sin(bob + p.phase[i]) * 20f * dp1
        val b = brushes[p.kind[i] % brushes.size]
        translate(left = x, top = y) {
            drawCircle(b, radius = 70f * dp1, center = Offset.Zero)
        }
    }
}

private fun DrawScope.drawHoliStill(dp1: Float, brushes: List<Brush>) {
    val w = size.width
    val h = size.height
    for (i in 0 until 4) {
        translate(left = w * (0.15f + i * 0.25f), top = if (i % 2 == 0) h * 0.08f else h * 0.92f) {
            drawCircle(brushes[i % brushes.size], radius = 70f * dp1, center = Offset.Zero)
        }
    }
}

private fun DrawScope.drawChristmasTree(x: Float, baseY: Float, dp1: Float, t: Float, calm: Boolean, treeLight: Path, treeDark: Path) {
    drawRect(Color(0xFF6B4423).copy(alpha = 0.85f), topLeft = Offset(x - 3f * dp1, baseY - 6f * dp1), size = Size(6f * dp1, 6f * dp1))
    translate(left = x, top = baseY) {
        drawPath(treeLight, Color(0xFF2F6B3A).copy(alpha = 0.85f))
        drawPath(treeDark, Color(0xFF1F4A28).copy(alpha = 0.85f))
    }
    val glint = FestivalLoop.angle(t, 1.1f)
    for (i in 0 until BAUBLE_XY.size / 2) {
        val k = if (calm) 0.9f else 0.6f + 0.4f * abs(sin(glint + i))
        val bc = BAUBLE_COLORS[i % BAUBLE_COLORS.size]
        drawCircle(bc.copy(alpha = k), radius = 1.8f * dp1, center = Offset(x + BAUBLE_XY[i * 2] * dp1, baseY + BAUBLE_XY[i * 2 + 1] * dp1))
    }
    drawSparkle(x, baseY - 6f * dp1 - 2f * 11f * dp1 - 19f * dp1, 4.5f * dp1, Color(0xFFFFE08A))
}

private fun crescentPath(r: Float): Path {
    val path = Path()
    path.arcTo(Rect(-r, -r, r, r), 90f, 180f, true)
    path.arcTo(Rect(-r * 0.42f, -r, r * 0.42f, r), 270f, -180f, false)
    path.close()
    return path
}

private fun DrawScope.drawEid(t: Float, calm: Boolean, dp1: Float, crescent: Path) {
    val w = size.width
    // Crescent moon with a small star.
    translate(left = w * 0.70f, top = 34f * dp1) {
        rotate(degrees = -20f, pivot = Offset.Zero) {
            drawPath(crescent, Color(0xFFF6DC97).copy(alpha = 0.85f))
        }
    }
    drawSparkle(w * 0.70f + 16f * dp1, 26f * dp1, 3.5f * dp1, Color(0xFFFFF1C8))
    // Two hanging lanterns, gently swaying.
    val swingA = FestivalLoop.angle(t, 0.8f)
    for (i in 0 until 2) {
        val lx = if (i == 0) w * 0.12f else w * 0.88f
        val pivot = Offset(lx, 0f)
        val swing = if (calm) 0f else sin(swingA + i * 1.7f) * 4f
        rotate(degrees = swing, pivot = pivot) {
            val x = lx
            val y = if (i == 0) 48f * dp1 else 66f * dp1
            drawLine(Color(0xFFC9A04E).copy(alpha = 0.7f), pivot, Offset(x, y), strokeWidth = 0.9f * dp1)
            drawCircle(Color(0xFFFFC870).copy(alpha = 0.22f), radius = 16f * dp1, center = Offset(x, y + 12f * dp1))
            drawRoundRect(
                Color(0xFFFFD58A).copy(alpha = 0.75f),
                topLeft = Offset(x - 6f * dp1, y + 3f * dp1),
                size = Size(12f * dp1, 18f * dp1),
                cornerRadius = CornerRadius(5f * dp1, 5f * dp1)
            )
            drawRoundRect(
                Color(0xFFB8863A),
                topLeft = Offset(x - 6f * dp1, y + 3f * dp1),
                size = Size(12f * dp1, 18f * dp1),
                cornerRadius = CornerRadius(5f * dp1, 5f * dp1),
                style = Stroke(width = 1.2f * dp1)
            )
            drawLine(Color(0xFFB8863A), Offset(x, y + 3f * dp1), Offset(x, y + 21f * dp1), strokeWidth = 0.8f * dp1)
            drawRect(Color(0xFFB8863A), topLeft = Offset(x - 4f * dp1, y), size = Size(8f * dp1, 3f * dp1))
            drawRect(Color(0xFFB8863A), topLeft = Offset(x - 3f * dp1, y + 21f * dp1), size = Size(6f * dp1, 2.5f * dp1))
        }
    }
}

private fun DrawScope.drawConfetti(t: Float, dp1: Float, p: DecorParticles) {
    val w = size.width
    val h = size.height
    val golds = CONFETTI_GOLDS
    for (i in 0 until 30) {
        val fall = (p.y[i] + FestivalLoop.drift(t, 0.035f * p.speed[i])) % 1f
        val x = p.x[i] * w + sin(FestivalLoop.angle(t, 0.9f * p.speed[i]) + p.phase[i]) * 14f * dp1
        val y = fall * (h + 20f * dp1) - 10f * dp1
        val c = golds[p.kind[i] % golds.size].copy(alpha = 0.55f)
        // About 90 degrees a second: whole turns per wrap.
        val spin = FestivalLoop.drift(t, 0.25f * p.speed[i]) * 360f
        rotate(degrees = spin + p.phase[i] * 57f, pivot = Offset(x, y)) {
            drawRect(c, topLeft = Offset(x - 1.6f * dp1, y - 3f * dp1), size = Size(3.2f * dp1, 6f * dp1))
        }
    }
}

private fun DrawScope.drawRainOnGlass(t: Float, dp1: Float, p: DecorParticles) {
    val w = size.width
    val h = size.height
    val creep = FestivalLoop.drift(t, 0.002f)
    for (i in 0 until 24) {
        // Drops cling, then slide: a slow drift with an occasional run.
        val run = (FestivalLoop.drift(t, 0.03f * p.speed[i]) + p.phase[i]) % 1f
        val slide = if (run > 0.7f) (run - 0.7f) / 0.3f else 0f
        val y = ((p.y[i] + slide * 0.35f + creep) % 1f) * h
        val x = p.x[i] * w
        val r = (1.8f + p.speed[i] * 1.6f) * dp1
        if (slide > 0f) {
            drawLine(Color.White.copy(alpha = 0.10f), Offset(x, y - 30f * dp1 * slide), Offset(x, y), strokeWidth = r * 0.6f, cap = StrokeCap.Round)
        }
        drawCircle(Color.White.copy(alpha = 0.10f), radius = r, center = Offset(x, y))
        drawCircle(Color.White.copy(alpha = 0.22f), radius = r, center = Offset(x, y), style = Stroke(width = 0.7f * dp1))
        drawCircle(Color.White.copy(alpha = 0.45f), radius = r * 0.28f, center = Offset(x - r * 0.35f, y - r * 0.35f))
    }
}

private fun leafPath(s: Float): Path = Path().apply {
    moveTo(0f, -s)
    cubicTo(s * 0.9f, -s * 0.5f, s * 0.7f, s * 0.6f, 0f, s)
    cubicTo(-s * 0.7f, s * 0.6f, -s * 0.9f, -s * 0.5f, 0f, -s)
    close()
}

private fun DrawScope.drawLeaves(t: Float, calm: Boolean, dp1: Float, p: DecorParticles, leaf: Path) {
    val w = size.width
    val h = size.height
    val colors = LEAF_COLORS
    val count = if (calm) 4 else 11
    val flutter = FestivalLoop.angle(t, 0.9f)
    for (i in 0 until count) {
        val fall = if (calm) p.y[i] else (p.y[i] + FestivalLoop.drift(t, 0.018f * p.speed[i])) % 1f
        val x = p.x[i] * w + if (calm) 0f else sin(FestivalLoop.angle(t, 0.7f * p.speed[i]) + p.phase[i]) * 24f * dp1
        val y = fall * (h + 30f * dp1) - 15f * dp1
        val angle = if (calm) p.phase[i] * 57f else p.phase[i] * 57f + sin(flutter + p.phase[i]) * 50f
        translate(left = x, top = y) {
            rotate(degrees = angle, pivot = Offset.Zero) {
                drawPath(leaf, colors[p.kind[i] % colors.size].copy(alpha = 0.42f))
                drawLine(Color(0xFF5A2A10).copy(alpha = 0.3f), Offset(0f, -7f * dp1), Offset(0f, 7f * dp1), strokeWidth = 0.6f * dp1)
            }
        }
    }
}
