package com.pageswipe.app

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// ---------------------------------------------------------------------------
// v2.8.1 bookplate motifs: small engraved line drawings (seasons and festivals
// for weekly plates, a lamp flame for streaks, a compass for new genres and a
// keepsake for each reading room). Everything is drawn in one ink colour so it
// reads like a copperplate print. [r] is the radius of the motif's circle.
// ---------------------------------------------------------------------------

/** The season or festival a weekly plate is decorated with. Derived from the week, never stored. */
enum class WeekSeason(val title: String, val wax: Color) {
    DIWALI("Diwali Lamps", Color(0xFFB5542A)),
    HOLI("Holi Colours", Color(0xFF9C3A6B)),
    EID("Eid Moon", Color(0xFF2F6458)),
    CHRISTMAS("Christmas Candle", Color(0xFF8E2A2A)),
    NEW_YEAR("New Year Pages", Color(0xFF5A4A86)),
    MONSOON("Monsoon Pages", Color(0xFF2F5B6E)),
    WINTER("Winter Pages", Color(0xFF4C5E7A)),
    AUTUMN("Autumn Leaves", Color(0xFF9A5A22)),
    SPRING("Spring Blossom", Color(0xFFA04A62)),
    SUMMER("Summer Light", Color(0xFFB0782A))
}

enum class PlateKind { CLASSIC, WEEK, STREAK, GENRE, ROOM }

private fun DrawScope.line(ink: Color, a: Offset, b: Offset, w: Float, alpha: Float = 1f) =
    drawLine(ink.copy(alpha = ink.alpha * alpha), a, b, strokeWidth = w, cap = StrokeCap.Round)

private fun DrawScope.stroke(ink: Color, path: Path, w: Float, alpha: Float = 1f) =
    drawPath(path, ink.copy(alpha = ink.alpha * alpha), style = Stroke(width = w, cap = StrokeCap.Round))

private fun DrawScope.fill(ink: Color, path: Path, alpha: Float = 1f) =
    drawPath(path, ink.copy(alpha = ink.alpha * alpha))

private fun pt(c: Offset, r: Float, x: Float, y: Float) = Offset(c.x + x * r, c.y + y * r)

private fun DrawScope.leafShape(ink: Color, at: Offset, angle: Float, len: Float, w: Float, filled: Boolean) {
    rotate(degrees = angle, pivot = at) {
        val p = Path()
        p.moveTo(at.x, at.y)
        p.cubicTo(at.x + len * 0.3f, at.y - len * 0.32f, at.x + len * 0.75f, at.y - len * 0.25f, at.x + len, at.y)
        p.cubicTo(at.x + len * 0.75f, at.y + len * 0.25f, at.x + len * 0.3f, at.y + len * 0.32f, at.x, at.y)
        p.close()
        if (filled) fill(ink, p, 0.55f) else stroke(ink, p, w)
        line(ink, at, Offset(at.x + len * 0.92f, at.y), w * 0.6f, 0.7f)
    }
}

private fun DrawScope.flame(ink: Color, base: Offset, h: Float, w: Float, filled: Boolean = true) {
    val p = Path()
    p.moveTo(base.x, base.y)
    p.cubicTo(base.x - h * 0.34f, base.y - h * 0.25f, base.x - h * 0.12f, base.y - h * 0.7f, base.x, base.y - h)
    p.cubicTo(base.x + h * 0.12f, base.y - h * 0.7f, base.x + h * 0.34f, base.y - h * 0.25f, base.x, base.y)
    p.close()
    if (filled) fill(ink, p, 0.75f) else stroke(ink, p, w)
}

private fun DrawScope.diya(ink: Color, c: Offset, s: Float, w: Float) {
    val bowl = Path()
    bowl.moveTo(c.x - s, c.y)
    bowl.cubicTo(c.x - s * 0.8f, c.y + s * 0.7f, c.x + s * 0.8f, c.y + s * 0.7f, c.x + s, c.y)
    bowl.lineTo(c.x + s * 1.25f, c.y - s * 0.12f)
    bowl.lineTo(c.x - s, c.y)
    bowl.close()
    fill(ink, bowl, 0.8f)
    flame(ink, Offset(c.x + s * 0.95f, c.y - s * 0.18f), s * 0.9f, w)
    // Light: a few short engraved rays.
    for (k in 0 until 5) {
        val a = (-PI / 2 + (k - 2) * 0.42).toFloat()
        val o = Offset(c.x + s * 0.95f, c.y - s * 0.65f)
        line(ink, Offset(o.x + cos(a) * s * 0.95f, o.y + sin(a) * s * 0.95f), Offset(o.x + cos(a) * s * 1.3f, o.y + sin(a) * s * 1.3f), w * 0.6f, 0.55f)
    }
}

private fun DrawScope.crescent(ink: Color, c: Offset, r: Float, w: Float) {
    val p = Path()
    p.arcTo(Rect(c.x - r, c.y - r, c.x + r, c.y + r), 300f, -240f, true)
    val inner = r * 0.82f
    val ic = Offset(c.x + r * 0.42f, c.y - r * 0.12f)
    p.arcTo(Rect(ic.x - inner, ic.y - inner, ic.x + inner, ic.y + inner), 105f, 170f, false)
    p.close()
    fill(ink, p, 0.75f)
    stroke(ink, p, w * 0.6f, 0.6f)
}

private fun DrawScope.candle(ink: Color, base: Offset, h: Float, w: Float) {
    val cw = h * 0.22f
    drawRect(ink.copy(alpha = ink.alpha * 0.18f), topLeft = Offset(base.x - cw / 2f, base.y - h), size = Size(cw, h))
    drawRect(ink, topLeft = Offset(base.x - cw / 2f, base.y - h), size = Size(cw, h), style = Stroke(width = w))
    line(ink, Offset(base.x, base.y - h), Offset(base.x, base.y - h - h * 0.08f), w * 0.7f)
    flame(ink, Offset(base.x, base.y - h - h * 0.06f), h * 0.32f, w)
}

private fun DrawScope.blossom(ink: Color, c: Offset, s: Float, w: Float) {
    for (k in 0 until 5) {
        val a = (k * 2.0 * PI / 5.0 - PI / 2).toFloat()
        drawCircle(ink, radius = s * 0.42f, center = Offset(c.x + cos(a) * s * 0.5f, c.y + sin(a) * s * 0.5f), style = Stroke(width = w * 0.8f))
    }
    drawCircle(ink, radius = s * 0.16f, center = c)
}

/** Engraved seasonal vignette for a weekly plate. */
fun DrawScope.drawWeekMotif(season: WeekSeason, ink: Color, c: Offset, r: Float) {
    val w = r * 0.05f
    when (season) {
        WeekSeason.DIWALI -> {
            diya(ink, pt(c, r, -0.55f, 0.35f), r * 0.26f, w)
            diya(ink, pt(c, r, 0.05f, 0.05f), r * 0.3f, w)
            diya(ink, pt(c, r, 0.55f, 0.4f), r * 0.24f, w)
            // A rangoli line of dots below.
            for (k in -4..4) drawCircle(ink.copy(alpha = ink.alpha * 0.55f), radius = w * 0.9f, center = pt(c, r, k * 0.16f, 0.78f))
        }
        WeekSeason.HOLI -> {
            val rr = r * 0.36f
            drawCircle(ink, rr, pt(c, r, -0.22f, 0.12f), style = Stroke(width = w))
            drawCircle(ink, rr, pt(c, r, 0.22f, 0.12f), style = Stroke(width = w))
            drawCircle(ink, rr, pt(c, r, 0f, -0.25f), style = Stroke(width = w))
            // Stippled powder drifting outward.
            for (k in 0 until 18) {
                val a = (k * 2.0 * PI / 18.0).toFloat()
                val d = r * (0.72f + (k % 3) * 0.08f)
                drawCircle(ink.copy(alpha = ink.alpha * 0.5f), radius = w * (0.6f + (k % 2) * 0.4f), center = Offset(c.x + cos(a) * d, c.y + sin(a) * d * 0.9f))
            }
        }
        WeekSeason.EID -> {
            crescent(ink, pt(c, r, -0.18f, -0.1f), r * 0.5f, w)
            // A hanging lantern.
            val top = pt(c, r, 0.52f, -0.78f)
            line(ink, top, Offset(top.x, top.y + r * 0.42f), w * 0.7f)
            val body = Path()
            val bx = top.x
            val by = top.y + r * 0.42f
            body.moveTo(bx - r * 0.12f, by)
            body.lineTo(bx + r * 0.12f, by)
            body.lineTo(bx + r * 0.18f, by + r * 0.3f)
            body.lineTo(bx + r * 0.1f, by + r * 0.5f)
            body.lineTo(bx - r * 0.1f, by + r * 0.5f)
            body.lineTo(bx - r * 0.18f, by + r * 0.3f)
            body.close()
            fill(ink, body, 0.25f)
            stroke(ink, body, w)
            drawCircle(ink, radius = w * 1.2f, center = pt(c, r, 0.2f, -0.55f))
            drawCircle(ink, radius = w, center = pt(c, r, -0.62f, 0.55f))
        }
        WeekSeason.CHRISTMAS -> {
            candle(ink, pt(c, r, 0f, 0.62f), r * 0.85f, w)
            leafShape(ink, pt(c, r, -0.12f, 0.62f), 200f, r * 0.42f, w, filled = true)
            leafShape(ink, pt(c, r, 0.12f, 0.62f), -20f, r * 0.42f, w, filled = true)
            drawCircle(ink, radius = r * 0.07f, center = pt(c, r, -0.06f, 0.7f))
            drawCircle(ink, radius = r * 0.07f, center = pt(c, r, 0.08f, 0.72f))
        }
        WeekSeason.NEW_YEAR -> {
            for (k in 0 until 24) {
                val a = (k * 2.0 * PI / 24.0).toFloat()
                val len = if (k % 2 == 0) 0.78f else 0.5f
                line(ink, Offset(c.x + cos(a) * r * 0.2f, c.y + sin(a) * r * 0.2f), Offset(c.x + cos(a) * r * len, c.y + sin(a) * r * len), w * 0.8f, if (k % 2 == 0) 0.9f else 0.6f)
            }
            drawCircle(ink, radius = r * 0.13f, center = c, style = Stroke(width = w))
        }
        WeekSeason.MONSOON -> {
            // Cloud.
            val cloud = Path()
            cloud.moveTo(c.x - r * 0.62f, c.y - r * 0.1f)
            cloud.cubicTo(c.x - r * 0.75f, c.y - r * 0.45f, c.x - r * 0.35f, c.y - r * 0.6f, c.x - r * 0.2f, c.y - r * 0.42f)
            cloud.cubicTo(c.x - r * 0.1f, c.y - r * 0.82f, c.x + r * 0.45f, c.y - r * 0.8f, c.x + r * 0.42f, c.y - r * 0.42f)
            cloud.cubicTo(c.x + r * 0.75f, c.y - r * 0.5f, c.x + r * 0.82f, c.y - r * 0.08f, c.x + r * 0.55f, c.y - r * 0.1f)
            cloud.close()
            fill(ink, cloud, 0.12f)
            stroke(ink, cloud, w)
            for (k in 0 until 7) {
                val x = -0.5f + k * 0.17f
                line(ink, pt(c, r, x, 0.02f), pt(c, r, x - 0.08f, 0.3f), w * 0.7f, 0.65f)
            }
            // Paper boat on a ripple.
            val boat = Path()
            boat.moveTo(c.x - r * 0.3f, c.y + r * 0.52f)
            boat.lineTo(c.x + r * 0.3f, c.y + r * 0.52f)
            boat.lineTo(c.x + r * 0.18f, c.y + r * 0.66f)
            boat.lineTo(c.x - r * 0.18f, c.y + r * 0.66f)
            boat.close()
            fill(ink, boat, 0.7f)
            val sail = Path()
            sail.moveTo(c.x - r * 0.04f, c.y + r * 0.52f)
            sail.lineTo(c.x + r * 0.02f, c.y + r * 0.3f)
            sail.lineTo(c.x + r * 0.16f, c.y + r * 0.52f)
            sail.close()
            stroke(ink, sail, w * 0.8f)
            line(ink, pt(c, r, -0.62f, 0.72f), pt(c, r, 0.62f, 0.72f), w * 0.6f, 0.5f)
        }
        WeekSeason.WINTER -> {
            for (k in 0 until 6) {
                val a = (k * PI / 3.0).toFloat()
                val tip = Offset(c.x + cos(a) * r * 0.75f, c.y + sin(a) * r * 0.75f)
                line(ink, c, tip, w)
                for (j in 1..2) {
                    val m = Offset(c.x + cos(a) * r * 0.25f * (j + 0.6f), c.y + sin(a) * r * 0.25f * (j + 0.6f))
                    val b1 = a + 0.6f
                    val b2 = a - 0.6f
                    val bl = r * 0.16f
                    line(ink, m, Offset(m.x + cos(b1) * bl, m.y + sin(b1) * bl), w * 0.75f, 0.85f)
                    line(ink, m, Offset(m.x + cos(b2) * bl, m.y + sin(b2) * bl), w * 0.75f, 0.85f)
                }
            }
            drawCircle(ink, radius = r * 0.08f, center = c, style = Stroke(width = w * 0.8f))
        }
        WeekSeason.AUTUMN -> {
            leafShape(ink, pt(c, r, -0.55f, -0.35f), 25f, r * 0.55f, w, filled = true)
            leafShape(ink, pt(c, r, -0.1f, 0.1f), -35f, r * 0.62f, w, filled = false)
            leafShape(ink, pt(c, r, -0.35f, 0.5f), 10f, r * 0.45f, w, filled = true)
            for (k in 0 until 4) drawCircle(ink.copy(alpha = ink.alpha * 0.4f), radius = w * 0.8f, center = pt(c, r, 0.5f - k * 0.08f, -0.6f + k * 0.35f))
        }
        WeekSeason.SPRING -> {
            val branch = Path()
            branch.moveTo(c.x - r * 0.8f, c.y + r * 0.55f)
            branch.cubicTo(c.x - r * 0.3f, c.y + r * 0.3f, c.x + r * 0.1f, c.y - r * 0.1f, c.x + r * 0.75f, c.y - r * 0.55f)
            stroke(ink, branch, w * 1.4f)
            val twig = Path()
            twig.moveTo(c.x - r * 0.15f, c.y + r * 0.2f)
            twig.cubicTo(c.x - r * 0.1f, c.y - r * 0.1f, c.x - r * 0.2f, c.y - r * 0.35f, c.x - r * 0.35f, c.y - r * 0.5f)
            stroke(ink, twig, w)
            blossom(ink, pt(c, r, 0.62f, -0.5f), r * 0.2f, w)
            blossom(ink, pt(c, r, 0.2f, -0.15f), r * 0.18f, w)
            blossom(ink, pt(c, r, -0.35f, -0.5f), r * 0.17f, w)
            blossom(ink, pt(c, r, -0.45f, 0.42f), r * 0.15f, w)
            leafShape(ink, pt(c, r, 0.05f, 0.05f), 40f, r * 0.25f, w, filled = true)
        }
        WeekSeason.SUMMER -> {
            drawCircle(ink, radius = r * 0.28f, center = pt(c, r, 0f, -0.05f), style = Stroke(width = w * 1.2f))
            drawCircle(ink.copy(alpha = ink.alpha * 0.15f), radius = r * 0.28f, center = pt(c, r, 0f, -0.05f))
            for (k in 0 until 16) {
                val a = (k * 2.0 * PI / 16.0).toFloat()
                val o = pt(c, r, 0f, -0.05f)
                val l1 = r * 0.38f
                val l2 = r * (if (k % 2 == 0) 0.7f else 0.55f)
                line(ink, Offset(o.x + cos(a) * l1, o.y + sin(a) * l1), Offset(o.x + cos(a) * l2, o.y + sin(a) * l2), w * 0.8f)
            }
            line(ink, pt(c, r, -0.8f, 0.72f), pt(c, r, 0.8f, 0.72f), w, 0.7f)
        }
    }
}

/** A lamp flame over a small oil lamp: the streak motif (the number is set as type by the plate). */
fun DrawScope.drawStreakMotif(ink: Color, c: Offset, r: Float) {
    val w = r * 0.05f
    flame(ink, pt(c, r, 0f, -0.05f), r * 0.75f, w, filled = false)
    flame(ink, pt(c, r, 0f, -0.12f), r * 0.42f, w, filled = true)
    val lamp = Path()
    lamp.moveTo(c.x - r * 0.55f, c.y)
    lamp.cubicTo(c.x - r * 0.45f, c.y + r * 0.45f, c.x + r * 0.45f, c.y + r * 0.45f, c.x + r * 0.55f, c.y)
    lamp.close()
    fill(ink, lamp, 0.2f)
    stroke(ink, lamp, w)
    line(ink, pt(c, r, -0.3f, 0.55f), pt(c, r, 0.3f, 0.55f), w, 0.8f)
    line(ink, pt(c, r, 0f, 0.34f), pt(c, r, 0f, 0.55f), w, 0.8f)
}

/** Compass rose: a new genre on the reader's map. */
fun DrawScope.drawCompassMotif(ink: Color, c: Offset, r: Float) {
    val w = r * 0.045f
    drawCircle(ink, radius = r * 0.72f, center = c, style = Stroke(width = w))
    drawCircle(ink, radius = r * 0.62f, center = c, style = Stroke(width = w * 0.6f))
    for (k in 0 until 32) {
        val a = (k * 2.0 * PI / 32.0).toFloat()
        val l = if (k % 4 == 0) 0.52f else 0.58f
        line(ink, Offset(c.x + cos(a) * r * l, c.y + sin(a) * r * l), Offset(c.x + cos(a) * r * 0.62f, c.y + sin(a) * r * 0.62f), w * 0.6f, 0.7f)
    }
    for (k in 0 until 8) {
        val a = (k * PI / 4.0 - PI / 2).toFloat()
        val len = if (k % 2 == 0) 0.85f else 0.45f
        val side = 0.12f
        val tip = Offset(c.x + cos(a) * r * len, c.y + sin(a) * r * len)
        val l = Offset(c.x + cos(a - PI.toFloat() / 2f) * r * side, c.y + sin(a - PI.toFloat() / 2f) * r * side)
        val rr = Offset(c.x + cos(a + PI.toFloat() / 2f) * r * side, c.y + sin(a + PI.toFloat() / 2f) * r * side)
        val half = Path()
        half.moveTo(c.x, c.y)
        half.lineTo(l.x, l.y)
        half.lineTo(tip.x, tip.y)
        half.close()
        fill(ink, half, if (k % 2 == 0) 0.8f else 0.45f)
        val other = Path()
        other.moveTo(c.x, c.y)
        other.lineTo(rr.x, rr.y)
        other.lineTo(tip.x, tip.y)
        other.close()
        stroke(ink, other, w * 0.7f)
    }
    drawCircle(ink, radius = r * 0.06f, center = c)
}

/** A keepsake for each reading room. */
fun DrawScope.drawRoomMotif(theme: AppVisualTheme, ink: Color, c: Offset, r: Float) {
    val w = r * 0.05f
    when (theme) {
        AppVisualTheme.VINTAGE_STUDY -> {
            // Banker's lamp.
            val shade = Path()
            shade.moveTo(c.x - r * 0.6f, c.y - r * 0.05f)
            shade.cubicTo(c.x - r * 0.55f, c.y - r * 0.45f, c.x + r * 0.55f, c.y - r * 0.45f, c.x + r * 0.6f, c.y - r * 0.05f)
            shade.close()
            fill(ink, shade, 0.35f)
            stroke(ink, shade, w)
            line(ink, pt(c, r, 0f, -0.05f), pt(c, r, 0f, 0.55f), w * 1.3f)
            drawOval(ink.copy(alpha = ink.alpha * 0.4f), topLeft = pt(c, r, -0.35f, 0.5f), size = Size(r * 0.7f, r * 0.16f))
            drawOval(ink, topLeft = pt(c, r, -0.35f, 0.5f), size = Size(r * 0.7f, r * 0.16f), style = Stroke(width = w))
            for (k in -2..2) line(ink, pt(c, r, k * 0.18f, 0.02f), pt(c, r, k * 0.3f, 0.32f), w * 0.5f, 0.35f)
        }
        AppVisualTheme.CLEAN_MODERN -> {
            for (k in 0 until 3) {
                val y = 0.4f - k * 0.3f
                val wd = 1.2f - k * 0.18f
                drawRect(ink.copy(alpha = ink.alpha * (0.15f + k * 0.1f)), topLeft = pt(c, r, -wd / 2f, y - 0.22f), size = Size(r * wd, r * 0.22f))
                drawRect(ink, topLeft = pt(c, r, -wd / 2f, y - 0.22f), size = Size(r * wd, r * 0.22f), style = Stroke(width = w))
            }
        }
        AppVisualTheme.BOTANICAL -> {
            val stem = Path()
            stem.moveTo(c.x - r * 0.1f, c.y + r * 0.8f)
            stem.cubicTo(c.x, c.y + r * 0.2f, c.x + r * 0.05f, c.y - r * 0.3f, c.x + r * 0.25f, c.y - r * 0.8f)
            stroke(ink, stem, w * 1.2f)
            for (k in 0 until 6) {
                val t = 0.15f + k * 0.13f
                val x = c.x - r * 0.1f + (r * 0.35f) * t
                val y = c.y + r * 0.8f - r * 1.6f * t
                val len = r * (0.5f - k * 0.05f)
                leafShape(ink, Offset(x, y), -150f + k * 4f, len, w, filled = k % 2 == 0)
                leafShape(ink, Offset(x, y), -30f - k * 4f, len, w, filled = k % 2 == 1)
            }
        }
        AppVisualTheme.MIDNIGHT, AppVisualTheme.AMOLED_STARS -> {
            crescent(ink, pt(c, r, -0.12f, -0.05f), r * 0.55f, w)
            listOf(Offset(0.55f, -0.55f), Offset(0.62f, 0.3f), Offset(0.25f, 0.62f), Offset(-0.6f, 0.6f)).forEach { o ->
                val p = pt(c, r, o.x, o.y)
                line(ink, Offset(p.x - r * 0.08f, p.y), Offset(p.x + r * 0.08f, p.y), w * 0.8f)
                line(ink, Offset(p.x, p.y - r * 0.08f), Offset(p.x, p.y + r * 0.08f), w * 0.8f)
            }
        }
        AppVisualTheme.GRAND_LIBRARY -> {
            for (k in 0 until 4) line(ink, pt(c, r, -0.8f, -0.6f + k * 0.42f), pt(c, r, 0.3f, -0.6f + k * 0.42f), w)
            for (k in 0 until 3) {
                for (j in 0 until 5) {
                    val x = -0.75f + j * 0.2f
                    val y = -0.6f + k * 0.42f
                    drawRect(ink.copy(alpha = ink.alpha * 0.35f), topLeft = pt(c, r, x, y + 0.06f), size = Size(r * 0.14f, r * 0.34f))
                }
            }
            line(ink, pt(c, r, 0.2f, 0.75f), pt(c, r, 0.45f, -0.75f), w * 1.2f)
            line(ink, pt(c, r, 0.45f, 0.75f), pt(c, r, 0.7f, -0.75f), w * 1.2f)
            for (k in 0 until 6) {
                val t = k / 5f
                line(ink, pt(c, r, 0.2f + 0.25f * t, 0.75f - 1.5f * t), pt(c, r, 0.45f + 0.25f * t, 0.75f - 1.5f * t), w * 0.8f)
            }
        }
        AppVisualTheme.ENCHANTED_ARCHIVE -> {
            candle(ink, pt(c, r, -0.45f, 0.35f), r * 0.6f, w)
            candle(ink, pt(c, r, 0.05f, 0.1f), r * 0.75f, w)
            candle(ink, pt(c, r, 0.5f, 0.45f), r * 0.5f, w)
            for (k in 0 until 3) drawCircle(ink.copy(alpha = ink.alpha * 0.45f), radius = w, center = pt(c, r, -0.6f + k * 0.55f, -0.7f + (k % 2) * 0.12f))
        }
        AppVisualTheme.MONSOON_HAVELI -> {
            val arch = Path()
            arch.moveTo(c.x - r * 0.55f, c.y + r * 0.7f)
            arch.lineTo(c.x - r * 0.55f, c.y - r * 0.1f)
            arch.cubicTo(c.x - r * 0.55f, c.y - r * 0.5f, c.x - r * 0.25f, c.y - r * 0.6f, c.x, c.y - r * 0.85f)
            arch.cubicTo(c.x + r * 0.25f, c.y - r * 0.6f, c.x + r * 0.55f, c.y - r * 0.5f, c.x + r * 0.55f, c.y - r * 0.1f)
            arch.lineTo(c.x + r * 0.55f, c.y + r * 0.7f)
            stroke(ink, arch, w * 1.2f)
            // Lattice and rain.
            for (k in -2..2) line(ink, pt(c, r, k * 0.18f, -0.25f), pt(c, r, k * 0.18f, 0.7f), w * 0.5f, 0.45f)
            line(ink, pt(c, r, -0.55f, 0.2f), pt(c, r, 0.55f, 0.2f), w * 0.6f, 0.6f)
            drawOval(ink.copy(alpha = ink.alpha * 0.6f), topLeft = pt(c, r, -0.7f, 0.68f), size = Size(r * 1.4f, r * 0.14f), style = Stroke(width = w))
        }
        AppVisualTheme.PARIS_BOOKSHOP -> {
            val awning = Path()
            awning.moveTo(c.x - r * 0.75f, c.y - r * 0.55f)
            awning.lineTo(c.x + r * 0.75f, c.y - r * 0.55f)
            awning.lineTo(c.x + r * 0.75f, c.y - r * 0.3f)
            for (k in 0 until 6) {
                val x0 = c.x + r * 0.75f - k * r * 0.25f
                awning.cubicTo(x0 - r * 0.04f, c.y - r * 0.18f, x0 - r * 0.21f, c.y - r * 0.18f, x0 - r * 0.25f, c.y - r * 0.3f)
            }
            awning.close()
            fill(ink, awning, 0.3f)
            stroke(ink, awning, w)
            for (k in 0 until 6) line(ink, pt(c, r, -0.75f + k * 0.25f + 0.125f, -0.55f), pt(c, r, -0.75f + k * 0.25f + 0.125f, -0.3f), w * 0.6f, 0.6f)
            drawRect(ink, topLeft = pt(c, r, -0.65f, -0.15f), size = Size(r * 1.3f, r * 0.85f), style = Stroke(width = w))
            line(ink, pt(c, r, 0f, -0.15f), pt(c, r, 0f, 0.7f), w * 0.8f)
            for (k in 0 until 5) drawRect(ink.copy(alpha = ink.alpha * 0.4f), topLeft = pt(c, r, -0.58f + k * 0.11f, 0.28f), size = Size(r * 0.08f, r * 0.38f))
        }
        AppVisualTheme.SCRIPTORIUM -> {
            val quill = Path()
            quill.moveTo(c.x - r * 0.5f, c.y + r * 0.7f)
            quill.cubicTo(c.x - r * 0.1f, c.y + r * 0.1f, c.x + r * 0.3f, c.y - r * 0.4f, c.x + r * 0.62f, c.y - r * 0.78f)
            stroke(ink, quill, w * 1.1f)
            for (k in 0 until 10) {
                val t = 0.3f + k * 0.065f
                val x = c.x - r * 0.5f + r * 1.12f * t
                val y = c.y + r * 0.7f - r * 1.48f * t
                line(ink, Offset(x, y), Offset(x - r * 0.28f, y - r * 0.08f), w * 0.6f, 0.7f)
                line(ink, Offset(x, y), Offset(x + r * 0.1f, y + r * 0.22f), w * 0.6f, 0.7f)
            }
            drawOval(ink.copy(alpha = ink.alpha * 0.55f), topLeft = pt(c, r, -0.78f, 0.55f), size = Size(r * 0.5f, r * 0.3f))
            drawOval(ink, topLeft = pt(c, r, -0.78f, 0.55f), size = Size(r * 0.5f, r * 0.3f), style = Stroke(width = w))
        }
        AppVisualTheme.ART_DECO_SALON -> {
            for (k in 0..12) {
                val a = (PI + k * PI / 12.0).toFloat()
                line(ink, pt(c, r, 0f, 0.45f), Offset(c.x + cos(a) * r * 0.85f, c.y + r * 0.45f + sin(a) * r * 0.85f), w * (if (k % 2 == 0) 1f else 0.6f))
            }
            drawArc(ink, 180f, 180f, false, topLeft = pt(c, r, -0.85f, -0.4f), size = Size(r * 1.7f, r * 1.7f), style = Stroke(width = w))
            drawArc(ink, 180f, 180f, false, topLeft = pt(c, r, -0.3f, 0.15f), size = Size(r * 0.6f, r * 0.6f), style = Stroke(width = w))
            line(ink, pt(c, r, -0.9f, 0.47f), pt(c, r, 0.9f, 0.47f), w)
            line(ink, pt(c, r, -0.7f, 0.6f), pt(c, r, 0.7f, 0.6f), w * 0.6f)
        }
        AppVisualTheme.CASTLE_LIBRARY -> {
            val tower = Path()
            tower.moveTo(c.x - r * 0.3f, c.y + r * 0.75f)
            tower.lineTo(c.x - r * 0.3f, c.y - r * 0.2f)
            tower.lineTo(c.x, c.y - r * 0.82f)
            tower.lineTo(c.x + r * 0.3f, c.y - r * 0.2f)
            tower.lineTo(c.x + r * 0.3f, c.y + r * 0.75f)
            stroke(ink, tower, w * 1.1f)
            line(ink, pt(c, r, -0.3f, -0.2f), pt(c, r, 0.3f, -0.2f), w)
            val wall = Path()
            wall.moveTo(c.x - r * 0.85f, c.y + r * 0.75f)
            wall.lineTo(c.x - r * 0.85f, c.y + r * 0.2f)
            var x = -0.85f
            while (x < -0.31f) {
                wall.lineTo(c.x + r * x, c.y + r * 0.1f)
                wall.lineTo(c.x + r * (x + 0.09f), c.y + r * 0.1f)
                wall.lineTo(c.x + r * (x + 0.09f), c.y + r * 0.2f)
                wall.lineTo(c.x + r * (x + 0.18f), c.y + r * 0.2f)
                x += 0.18f
            }
            stroke(ink, wall, w * 0.8f)
            val arched = Path()
            arched.moveTo(c.x - r * 0.1f, c.y + r * 0.2f)
            arched.lineTo(c.x - r * 0.1f, c.y)
            arched.cubicTo(c.x - r * 0.1f, c.y - r * 0.12f, c.x + r * 0.1f, c.y - r * 0.12f, c.x + r * 0.1f, c.y)
            arched.lineTo(c.x + r * 0.1f, c.y + r * 0.2f)
            arched.close()
            fill(ink, arched, 0.55f)
            line(ink, pt(c, r, 0f, -0.82f), pt(c, r, 0f, -0.98f), w * 0.8f)
            line(ink, pt(c, r, -0.9f, 0.75f), pt(c, r, 0.9f, 0.75f), w)
        }
        AppVisualTheme.MOUNTAIN_CABIN -> {
            // Snow peaks over a little cabin with a smoking chimney.
            val peaks = Path()
            peaks.moveTo(c.x - r * 0.9f, c.y + r * 0.1f)
            peaks.lineTo(c.x - r * 0.4f, c.y - r * 0.6f)
            peaks.lineTo(c.x - r * 0.1f, c.y - r * 0.2f)
            peaks.lineTo(c.x + r * 0.3f, c.y - r * 0.8f)
            peaks.lineTo(c.x + r * 0.9f, c.y + r * 0.1f)
            stroke(ink, peaks, w)
            line(ink, pt(c, r, -0.52f, -0.43f), pt(c, r, -0.28f, -0.43f), w * 0.7f, 0.6f)
            line(ink, pt(c, r, 0.16f, -0.60f), pt(c, r, 0.44f, -0.60f), w * 0.7f, 0.6f)
            val roof = Path()
            roof.moveTo(c.x - r * 0.45f, c.y + r * 0.3f)
            roof.lineTo(c.x, c.y - r * 0.05f)
            roof.lineTo(c.x + r * 0.45f, c.y + r * 0.3f)
            roof.close()
            fill(ink, roof, 0.35f)
            stroke(ink, roof, w)
            drawRect(ink, topLeft = pt(c, r, -0.35f, 0.3f), size = Size(r * 0.7f, r * 0.45f), style = Stroke(width = w))
            drawRect(ink.copy(alpha = ink.alpha * 0.6f), topLeft = pt(c, r, -0.08f, 0.45f), size = Size(r * 0.16f, r * 0.3f))
            line(ink, pt(c, r, 0.22f, 0.04f), pt(c, r, 0.22f, 0.2f), w)
            drawCircle(ink.copy(alpha = ink.alpha * 0.35f), radius = r * 0.06f, center = pt(c, r, 0.28f, -0.06f))
            line(ink, pt(c, r, -0.9f, 0.75f), pt(c, r, 0.9f, 0.75f), w)
        }
        AppVisualTheme.SEASIDE_PORCH -> {
            // A low sun over the sea, seen past the porch railing.
            drawArc(ink, 180f, 180f, false, topLeft = pt(c, r, -0.3f, -0.62f), size = Size(r * 0.6f, r * 0.6f), style = Stroke(width = w))
            line(ink, pt(c, r, -0.9f, -0.32f), pt(c, r, 0.9f, -0.32f), w)
            for (row in 0 until 2) {
                for (k in 0 until 4) {
                    drawArc(
                        ink.copy(alpha = ink.alpha * 0.7f),
                        200f,
                        140f,
                        false,
                        topLeft = pt(c, r, -0.9f + k * 0.45f, -0.22f + row * 0.22f),
                        size = Size(r * 0.45f, r * 0.2f),
                        style = Stroke(width = w * 0.8f)
                    )
                }
            }
            line(ink, pt(c, r, -0.9f, 0.32f), pt(c, r, 0.9f, 0.32f), w * 1.2f)
            for (k in 0 until 7) line(ink, pt(c, r, -0.84f + k * 0.28f, 0.32f), pt(c, r, -0.84f + k * 0.28f, 0.75f), w * 0.8f)
            line(ink, pt(c, r, -0.9f, 0.75f), pt(c, r, 0.9f, 0.75f), w)
        }
        AppVisualTheme.KYOTO_TEA_ROOM -> {
            // A paper screen with a round window and a falling line of rain.
            drawRect(ink, topLeft = pt(c, r, -0.7f, -0.75f), size = Size(r * 1.4f, r * 1.5f), style = Stroke(width = w))
            for (k in 1..3) line(ink, pt(c, r, -0.7f + k * 0.35f, -0.75f), pt(c, r, -0.7f + k * 0.35f, 0.75f), w * 0.55f, 0.7f)
            for (k in 1..4) line(ink, pt(c, r, -0.7f, -0.75f + k * 0.3f), pt(c, r, 0.7f, -0.75f + k * 0.3f), w * 0.55f, 0.7f)
            drawCircle(ink.copy(alpha = ink.alpha * 0.3f), radius = r * 0.26f, center = pt(c, r, 0.2f, -0.28f))
            drawCircle(ink, radius = r * 0.26f, center = pt(c, r, 0.2f, -0.28f), style = Stroke(width = w * 0.8f))
            for (k in 0 until 3) line(ink, pt(c, r, -0.5f + k * 0.12f, 0.2f + k * 0.1f), pt(c, r, -0.53f + k * 0.12f, 0.36f + k * 0.1f), w * 0.6f, 0.6f)
        }
        AppVisualTheme.NIGHT_TRAIN -> {
            // A carriage window with a crescent moon and passing lights, over the rails.
            drawRect(ink, topLeft = pt(c, r, -0.75f, -0.65f), size = Size(r * 1.5f, r * 0.95f), style = Stroke(width = w))
            crescent(ink, pt(c, r, 0.35f, -0.36f), r * 0.18f, w)
            for (k in 0 until 3) line(ink, pt(c, r, -0.62f, -0.42f + k * 0.18f), pt(c, r, -0.62f + 0.5f - k * 0.1f, -0.42f + k * 0.18f), w * 0.7f, 0.6f)
            line(ink, pt(c, r, -0.9f, 0.55f), pt(c, r, 0.9f, 0.55f), w)
            line(ink, pt(c, r, -0.9f, 0.72f), pt(c, r, 0.9f, 0.72f), w)
            for (k in 0 until 7) line(ink, pt(c, r, -0.84f + k * 0.28f, 0.50f), pt(c, r, -0.84f + k * 0.28f, 0.77f), w * 0.6f, 0.7f)
        }
        AppVisualTheme.ANSH_STUDY -> {
            // A fountain-pen nib, lit from above.
            val nib = Path()
            nib.moveTo(c.x, c.y + r * 0.8f)
            nib.lineTo(c.x - r * 0.35f, c.y - r * 0.05f)
            nib.cubicTo(c.x - r * 0.35f, c.y - r * 0.5f, c.x - r * 0.15f, c.y - r * 0.75f, c.x, c.y - r * 0.85f)
            nib.cubicTo(c.x + r * 0.15f, c.y - r * 0.75f, c.x + r * 0.35f, c.y - r * 0.5f, c.x + r * 0.35f, c.y - r * 0.05f)
            nib.close()
            fill(ink, nib, 0.25f)
            stroke(ink, nib, w)
            line(ink, pt(c, r, 0f, 0.8f), pt(c, r, 0f, 0.05f), w * 0.8f)
            drawCircle(ink, radius = r * 0.07f, center = pt(c, r, 0f, -0.02f))
            for (k in 0 until 3) {
                val a = (PI * (1.15 + k * 0.35)).toFloat()
                line(ink, Offset(c.x + cos(a) * r * 0.62f, c.y - r * 0.2f + sin(a) * r * 0.62f), Offset(c.x + cos(a) * r * 0.82f, c.y - r * 0.2f + sin(a) * r * 0.82f), w * 0.7f, 0.6f)
            }
        }
        else -> {
            // An open book.
            val left = Path()
            left.moveTo(c.x, c.y + r * 0.45f)
            left.cubicTo(c.x - r * 0.3f, c.y + r * 0.3f, c.x - r * 0.6f, c.y + r * 0.35f, c.x - r * 0.8f, c.y + r * 0.45f)
            left.lineTo(c.x - r * 0.8f, c.y - r * 0.35f)
            left.cubicTo(c.x - r * 0.6f, c.y - r * 0.45f, c.x - r * 0.3f, c.y - r * 0.5f, c.x, c.y - r * 0.35f)
            left.close()
            stroke(ink, left, w)
            val right = Path()
            right.moveTo(c.x, c.y + r * 0.45f)
            right.cubicTo(c.x + r * 0.3f, c.y + r * 0.3f, c.x + r * 0.6f, c.y + r * 0.35f, c.x + r * 0.8f, c.y + r * 0.45f)
            right.lineTo(c.x + r * 0.8f, c.y - r * 0.35f)
            right.cubicTo(c.x + r * 0.6f, c.y - r * 0.45f, c.x + r * 0.3f, c.y - r * 0.5f, c.x, c.y - r * 0.35f)
            right.close()
            stroke(ink, right, w)
        }
    }
}

/** Draws the right motif for [def]; false when the plate uses its icon instead (classic plates). */
fun DrawScope.drawPlateMotif(def: BookplateDef, ink: Color, c: Offset, r: Float): Boolean {
    when (def.kind) {
        PlateKind.CLASSIC -> return false
        PlateKind.WEEK -> {
            val season = WeekSeason.entries.firstOrNull { it.name == def.motif } ?: WeekSeason.SPRING
            drawWeekMotif(season, ink, c, r)
        }
        PlateKind.STREAK -> drawStreakMotif(ink, c, r)
        PlateKind.GENRE -> drawCompassMotif(ink, c, r)
        PlateKind.ROOM -> {
            val theme = AppVisualTheme.entries.firstOrNull { it.name == def.motif } ?: AppVisualTheme.VINTAGE_STUDY
            drawRoomMotif(theme, ink, c, r)
        }
    }
    return true
}
