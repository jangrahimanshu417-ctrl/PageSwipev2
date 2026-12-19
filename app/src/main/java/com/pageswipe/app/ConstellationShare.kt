package com.pageswipe.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// ---------------------------------------------------------------------------
// v2.8.1 "My Reading Sky" share image: the sky rendered to a portrait PNG
// (night sky or antique chart, matching the room) with the constellation
// names, shared through the existing FileProvider (see ShareImage).
// ---------------------------------------------------------------------------

object ReadingSkyShare {
    suspend fun share(context: Context, sky: ReadingSky, night: Boolean): Boolean {
        val bmp = withContext(Dispatchers.Default) { runCatching { render(sky, night) }.getOrNull() } ?: return false
        return shareRendered(context, bmp)
    }

    /**
     * Shares a sky already painted by [render], then frees its ~7 MB bitmap.
     * v3.5.2: the PNG encode and file write run on Dispatchers.IO; only the share sheet opens on the caller's thread.
     */
    suspend fun shareRendered(context: Context, bmp: Bitmap): Boolean {
        val uri = try {
            withContext(Dispatchers.IO) { ShareImage.writePng(context, bmp, "Leafwhirl-Reading-Sky.png") }
        } finally {
            bmp.recycle()
        }
        return uri != null && ShareImage.openShareSheet(context, uri, "Share my reading sky")
    }

    fun render(sky: ReadingSky, night: Boolean): Bitmap {
        val look = SkyLook(night)
        val width = 1080
        val height = 1680
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val wf = width.toFloat()
        val hf = height.toFloat()

        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, 0f, hf,
                intArrayOf(look.top.toArgb(), look.mid.toArgb(), look.bottom.toArgb()),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, wf, hf, bg)

        // Sky panel.
        val left = 70f
        val top = 300f
        val skyW = wf - 140f
        val skyH = 940f
        val glow = Paint(Paint.ANTI_ALIAS_FLAG)
        if (night) {
            SkyLook.WISPS.forEachIndexed { i, wsp ->
                val c = SkyLook.WISP_COLORS[i]
                val cx = left + wsp[0] * skyW
                val cy = top + wsp[1] * skyH
                val r = wsp[2] * skyW
                glow.shader = RadialGradient(cx, cy, r, intArrayOf(c.toArgb(), c.copy(alpha = 0f).toArgb()), null, Shader.TileMode.CLAMP)
                canvas.save()
                canvas.scale(wsp[3], 1f, cx, cy)
                canvas.drawCircle(cx, cy, r, glow)
                canvas.restore()
            }
        } else {
            for (i in 0 until 7) {
                val fx = ((i * 0.37f + 0.11f) % 1f) * wf
                val fy = ((i * 0.53f + 0.27f) % 1f) * hf
                val r = 90f + (i % 3) * 50f
                glow.shader = RadialGradient(fx, fy, r, intArrayOf(Color(0xFF8A6A3A).copy(alpha = 0.16f).toArgb(), 0), null, Shader.TileMode.CLAMP)
                canvas.drawCircle(fx, fy, r, glow)
            }
        }
        glow.shader = null

        // Dust.
        val dust = Paint(Paint.ANTI_ALIAS_FLAG)
        val rng = Random(11)
        repeat(if (night) 320 else 140) {
            dust.color = look.dust.copy(alpha = (0.12f + rng.nextFloat() * 0.45f) * (if (night) 1f else 0.5f)).toArgb()
            canvas.drawCircle(rng.nextFloat() * wf, rng.nextFloat() * hf, 0.8f + rng.nextFloat() * 2.2f, dust)
        }

        // Astrolabe ring and celestial grid.
        val brass = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = look.brass.toArgb()
        }
        val ringR = skyW * 0.5f
        val rc = floatArrayOf(left + skyW / 2f, top + skyH / 2f)
        brass.strokeWidth = 2f
        brass.alpha = 90
        canvas.drawCircle(rc[0], rc[1], ringR, brass)
        for (i in 0 until 120) {
            val a = (i * 2.0 * PI / 120.0).toFloat()
            val l = if (i % 10 == 0) 22f else if (i % 5 == 0) 14f else 8f
            canvas.drawLine(rc[0] + cos(a) * ringR, rc[1] + sin(a) * ringR, rc[0] + cos(a) * (ringR - l), rc[1] + sin(a) * (ringR - l), brass)
        }

        // Figures.
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = look.line.toArgb()
            strokeWidth = 2.6f
            strokeCap = Paint.Cap.ROUND
            alpha = if (night) 120 else 160
        }
        val stars = sky.stars
        sky.clusters.forEach { cl ->
            var k = 0
            while (k + 1 < cl.links.size) {
                val a = stars[cl.links[k]]
                val b = stars[cl.links[k + 1]]
                canvas.drawLine(left + a.x * skyW, top + a.y * skyH, left + b.x * skyW, top + b.y * skyH, line)
                k += 2
            }
        }

        // Stars.
        val core = Paint(Paint.ANTI_ALIAS_FLAG)
        val ray = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 1.8f }
        stars.forEach { s ->
            val cx = left + s.x * skyW
            val cy = top + s.y * skyH
            val r = 4f + s.size * 7f
            val c = look.starColor(s.color)
            if (night) {
                glow.shader = RadialGradient(
                    cx, cy, r * 5f,
                    intArrayOf(c.copy(alpha = 0.55f).toArgb(), c.copy(alpha = 0.12f).toArgb(), c.copy(alpha = 0f).toArgb()),
                    floatArrayOf(0f, 0.4f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawCircle(cx, cy, r * 5f, glow)
                core.color = lerp(c, Color.White, 0.55f).toArgb()
                canvas.drawCircle(cx, cy, r * 0.62f, core)
            } else {
                core.color = c.toArgb()
                canvas.drawCircle(cx, cy, r * 0.62f, core)
            }
            if (s.loved) {
                ray.color = c.copy(alpha = if (night) 0.35f else 0.7f).toArgb()
                val arm = r * 2.5f
                canvas.drawLine(cx - arm, cy, cx + arm, cy, ray)
                canvas.drawLine(cx, cy - arm, cx, cy + arm, ray)
            }
        }
        glow.shader = null

        // Constellation names on the sky (v2.8.2): the plain genre and count first, the poetic name small beneath.
        val plain = ShareImage.paint(look.label.toArgb(), 30f, serif = true, bold = true).apply {
            letterSpacing = 0.03f
            textAlign = Paint.Align.CENTER
        }
        val halo = ShareImage.paint(look.labelShadow.copy(alpha = if (night) 0.75f else 0.85f).toArgb(), 30f, serif = true, bold = true).apply {
            letterSpacing = 0.03f
            textAlign = Paint.Align.CENTER
            style = Paint.Style.STROKE
            strokeWidth = 7f
            strokeJoin = Paint.Join.ROUND
        }
        val poetic = ShareImage.paint(look.label.copy(alpha = 0.62f).toArgb(), 21f, serif = true, italic = true).apply {
            textAlign = Paint.Align.CENTER
        }
        val poeticHalo = ShareImage.paint(look.labelShadow.copy(alpha = if (night) 0.6f else 0.75f).toArgb(), 21f, serif = true, italic = true).apply {
            textAlign = Paint.Align.CENTER
            style = Paint.Style.STROKE
            strokeWidth = 5f
            strokeJoin = Paint.Join.ROUND
        }
        sky.clusters.forEach { cl ->
            val half = plain.measureText(cl.plainLabel) / 2f
            val lo = left + half + 10f
            val x = (left + cl.labelX * skyW).coerceIn(lo, maxOf(lo, left + skyW - half - 10f))
            val y = top + cl.labelY * skyH - (if (cl.labelAbove) 22f else 0f)
            canvas.drawText(cl.plainLabel, x, y, halo)
            canvas.drawText(cl.plainLabel, x, y, plain)
            canvas.drawText(cl.family.name, x, y + 28f, poeticHalo)
            canvas.drawText(cl.family.name, x, y + 28f, poetic)
        }

        // Frame.
        brass.alpha = 200
        brass.strokeWidth = 3f
        canvas.drawRoundRect(36f, 36f, wf - 36f, hf - 36f, 30f, 30f, brass)
        brass.alpha = 110
        brass.strokeWidth = 1.5f
        canvas.drawRoundRect(52f, 52f, wf - 52f, hf - 52f, 22f, 22f, brass)

        // Title.
        val kicker = ShareImage.paint(look.brass.toArgb(), 26f, bold = true).apply { letterSpacing = 0.24f }
        ShareImage.drawCentered(canvas, "A CELESTIAL ATLAS OF MY BOOKS", wf / 2f, 140f, kicker)
        val titleColor = if (night) Color(0xFFF3EAD7) else Color(0xFF3A2A1B)
        val title = ShareImage.paint(titleColor.toArgb(), 80f, serif = true)
        ShareImage.drawCentered(canvas, "My Reading Sky", wf / 2f, 232f, title)
        val sub = ShareImage.paint(look.label.toArgb(), 34f, serif = true, italic = true)
        ShareImage.drawCentered(canvas, sky.headline, wf / 2f, 280f, sub)

        // The constellations, listed like an atlas index.
        // v2.8.2: plain genre + count, with the poetic name small and dimmer underneath.
        val list = sky.clusters.sortedByDescending { it.stars.size }.take(10)
        val item = ShareImage.paint(titleColor.copy(alpha = 0.92f).toArgb(), 29f, serif = true, bold = true)
        val count = ShareImage.paint(look.label.toArgb(), 25f, serif = true, italic = true)
        val small = ShareImage.paint(look.label.copy(alpha = 0.6f).toArgb(), 20f, serif = true, italic = true)
        val colW = (wf - 200f) / 2f
        list.forEachIndexed { i, cl ->
            val col = i % 2
            val row = i / 2
            val x = 100f + col * colW
            val y = top + skyH + 70f + row * 58f
            val n = cl.stars.size
            val countText = "$n ${if (n == 1) "book" else "books"}"
            val countW = count.measureText(countText)
            val name = ShareImage.wrap(cl.family.plain, item, colW - 60f - countW, 1).firstOrNull() ?: cl.family.plain
            canvas.drawText(name, x, y, item)
            canvas.drawText(countText, x + colW - 40f - countW, y, count)
            val poem = ShareImage.wrap(cl.family.name, small, colW - 50f, 1).firstOrNull() ?: cl.family.name
            canvas.drawText(poem, x, y + 25f, small)
        }

        val footer = ShareImage.paint(look.brass.toArgb(), 24f, serif = true, italic = true).apply { letterSpacing = 0.08f }
        ShareImage.drawCentered(canvas, "Leafwhirl · Books that know you", wf / 2f, hf - 64f, footer)
        return bmp
    }
}
