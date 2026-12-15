package com.pageswipe.app

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// ---------------------------------------------------------------------------
// v3.5 Room-view magic: four moments with real motion ("subtle, believable, magical — and WOW").
//  1. A book that opens itself (RoomMagicBook.kt): a rigid 3D cover swings open in perspective, bending
//     leaves turn one after another (Canvas.drawBitmapMesh), the pages glow, it closes and settles.
//  2. A quill that writes a glowing line in the air (RoomMagicAir.kt), the ink then loosens into sparks.
//  3. Light and dust (RoomMagicAir.kt): a sun- or moonbeam brightens and sweeps; motes twinkle in it.
//  4. Floating letters (RoomMagicBook.kt): golden letters peel off the open page, swirl, and stream back.
// Only the four painted lw_m35_* pieces are drawn as images; code adds geometry, light and glyphs.
// Everything is drawn in the draw phase from the room view's clock: no recomposition and no allocation per
// frame (meshes, paints, paths and particle tables are preallocated; bitmaps decode off the main thread).
// Anchors: RoomMagicAnchors.kt (generated). Python preview port: working/v35/magic_work/magic35.py.
// ---------------------------------------------------------------------------

internal const val MAGIC_BOOK = 0
internal const val MAGIC_QUILL = 1
internal const val MAGIC_LIGHT = 2
internal const val MAGIC_LETTERS = 3

/** Seconds into the room view before the first moment (about 3.5 s after the UI has faded away). */
private const val MAGIC35_FIRST = 4.0f

internal fun magicMomentLength(m: Int): Float = when (m) {
    MAGIC_BOOK -> 14f
    MAGIC_QUILL -> 12f
    MAGIC_LIGHT -> 14f
    else -> 16f
}

// ---------------------------------------------------------------------------
// Small math shared by the magic files (same formulas as magic35.py)
// ---------------------------------------------------------------------------

internal fun m35Clamp(x: Float): Float = if (x < 0f) 0f else if (x > 1f) 1f else x

internal fun m35Smooth(x: Float): Float {
    val c = m35Clamp(x)
    return c * c * (3f - 2f * c)
}

internal fun m35Ease(x: Float): Float = 0.5f - 0.5f * cos(PI.toFloat() * m35Clamp(x))

internal fun m35Cubic(x: Float): Float {
    val c = m35Clamp(x)
    return if (c < 0.5f) {
        4f * c * c * c
    } else {
        val k = -2f * c + 2f
        1f - k * k * k / 2f
    }
}

/** A cover swinging open: eases out, overshoots 4.5 % and settles. */
internal fun m35Overshoot(u: Float): Float {
    if (u <= 0f) return 0f
    if (u >= 1f) return 1f
    if (u < 0.78f) return 1.045f * m35Cubic(u / 0.78f)
    return 1.045f - 0.045f * m35Ease((u - 0.78f) / 0.22f)
}

internal fun m35Hash(n: Float): Float {
    val v = sin(n * 78.233f) * 43758.547f
    return v - floor(v)
}

internal fun m35Lerp(a: Float, b: Float, k: Float): Float = a + (b - a) * k

/** Opaque or translucent ARGB int from 0..1 floats (no allocation). */
internal fun m35Argb(a: Float, r: Float, g: Float, b: Float): Int {
    val ai = (m35Clamp(a) * 255f + 0.5f).toInt()
    val ri = (m35Clamp(r) * 255f + 0.5f).toInt()
    val gi = (m35Clamp(g) * 255f + 0.5f).toInt()
    val bi = (m35Clamp(b) * 255f + 0.5f).toInt()
    return (ai shl 24) or (ri shl 16) or (gi shl 8) or bi
}

// ---------------------------------------------------------------------------
// The director: which moment plays (lives in RoomTourState, so a rotation never restarts it)
// ---------------------------------------------------------------------------

/** Mutated in the draw phase only. Each room plays its moments in a shuffled cycle, never one twice in a row. */
internal class MagicDirector {
    var moment = -1
    var startAt = 0f
    var nextAt = MAGIC35_FIRST
    var seq = 0
    var last = -1
    var pos = 99
    var quillPlays = 0
    var variant = 0
    val order = IntArray(4)

    fun reset(visit: Int) {
        moment = -1
        startAt = 0f
        nextAt = MAGIC35_FIRST
        seq = visit * 5
        last = -1
        pos = 99
        variant = 0
        quillPlays = visit
    }

    private fun shuffle(moments: IntArray) {
        val n = min(moments.size, order.size)
        for (i in 0 until n) order[i] = moments[i]
        for (i in n - 1 downTo 1) {
            val j = (m35Hash(seq * 1.37f + i * 0.71f + 0.19f) * (i + 1)).toInt().coerceIn(0, i)
            val tmp = order[i]
            order[i] = order[j]
            order[j] = tmp
        }
        if (n > 1 && order[0] == last) {
            val tmp = order[0]
            order[0] = order[1]
            order[1] = tmp
        }
        pos = 0
    }

    /** Ends the current moment, waits a calm 5–12 s, then starts the next one of the cycle. */
    fun update(moments: IntArray, t: Float) {
        if (moments.isEmpty()) return
        if (moment >= 0 && t >= startAt + magicMomentLength(moment)) {
            last = moment
            moment = -1
            nextAt = t + 5f + 7f * m35Hash(seq + 0.37f)
            seq += 1
        }
        if (moment < 0 && t >= nextAt) {
            if (pos >= min(moments.size, order.size)) shuffle(moments)
            moment = order[pos]
            pos += 1
            startAt = t
            if (moment == MAGIC_QUILL) {
                variant = quillPlays
                quillPlays += 1
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Painted pieces and baked light (decoded / baked once per visit, off the main thread)
// ---------------------------------------------------------------------------

internal const val M35_INK_SIZE = 96f
internal const val M35_NC = 96
internal const val M35_NWT = 64
internal const val M35_SPARKS = 72
internal const val M35_GLYPH = 72f

/** One phrase written by the quill: alpha masks of the ink and its glow, and the nib's path over it. */
internal class MagicPhrase(
    val ink: Bitmap,
    val glow: Bitmap,
    val pad: Float,
    val base: Float,
    val x0: Float,
    val x1: Float,
    val midS: FloatArray,
    val ampS: FloatArray,
    val xs: FloatArray,
    val sparkX: FloatArray,
    val sparkY: FloatArray,
    val sparkR1: FloatArray,
    val sparkR2: FloatArray,
    val sparkCount: Int
)

internal class MagicArt(
    val cover: Bitmap,
    val endpaper: Bitmap,
    val page: Bitmap,
    val pageBack: Bitmap,
    val spine: Bitmap,
    val quill: Bitmap,
    /** Alpha masks: soft round glow ((1 - r)^2) and contact shadow ((1 - r)^1.6). */
    val glow: Bitmap,
    val shadow: Bitmap,
    /** White beam texture: soft across, fading along (ARGB, tinted by vertex colours). */
    val beam: Bitmap,
    val phrases: Array<MagicPhrase>,
    /** Glyph masks for the floating letters (index = distinct letter), ink and glow. */
    val glyphInk: Array<Bitmap>,
    val glyphGlow: Array<Bitmap>,
    /** Advance of each glyph, in font sizes (spaces the letters along the ribbon). */
    val glyphAdv: FloatArray,
    val glyphCell: Float
)

private fun m35Decode(res: Resources, id: Int, mip: Boolean): Bitmap {
    val bmp = BitmapFactory.decodeResource(res, id) ?: throw IllegalStateException("magic art")
    if (mip) bmp.setHasMipMap(true)
    bmp.prepareToDraw()
    return bmp
}

/** A bitmap baked in software (BlurMaskFilter is fine here) and kept only as an alpha mask. */
private fun m35Mask(src: Bitmap): Bitmap {
    val a = src.extractAlpha()
    src.recycle()
    a.prepareToDraw()
    return a
}

internal fun m35GlowProfile(r: Float): Float {
    val k = m35Clamp(1f - r)
    return k * k
}

internal fun m35BeamAcross(b: Float): Float = kotlin.math.exp(-(b * b) * 2.2f)

internal fun m35BeamAlong(v: Float): Float = m35Smooth(v / 0.06f) * (1f - m35Smooth((v - 0.45f) / 0.55f))

private fun m35RadialMask(size: Int, power: Float): Bitmap {
    val px = IntArray(size * size)
    val c = size / 2f
    for (y in 0 until size) {
        for (x in 0 until size) {
            val dx = (x + 0.5f - c) / c
            val dy = (y + 0.5f - c) / c
            val r = kotlin.math.sqrt(dx * dx + dy * dy)
            val k = m35Clamp(1f - r)
            val a = if (power == 2f) k * k else Math.pow(k.toDouble(), power.toDouble()).toFloat()
            px[y * size + x] = m35Argb(a, 1f, 1f, 1f)
        }
    }
    val bmp = Bitmap.createBitmap(px, size, size, Bitmap.Config.ARGB_8888)
    return m35Mask(bmp)
}

private fun m35BeamTexture(): Bitmap {
    val w = 32
    val h = 128
    val px = IntArray(w * h)
    for (y in 0 until h) {
        for (x in 0 until w) {
            val b = (x + 0.5f) / w * 2f - 1f
            val v = (y + 0.5f) / h
            px[y * w + x] = m35Argb(m35BeamAcross(b) * m35BeamAlong(v), 1f, 1f, 1f)
        }
    }
    val bmp = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    bmp.prepareToDraw()
    return bmp
}

/** Writes [phrase] once in the cursive face and measures where the ink runs, column by column. */
private fun m35BakePhrase(phrase: String, seed: Int): MagicPhrase {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.textSize = M35_INK_SIZE
    paint.typeface = Typeface.create("cursive", Typeface.NORMAL)
    paint.color = android.graphics.Color.WHITE
    val fm = paint.fontMetrics
    val asc = -fm.ascent
    val desc = fm.descent
    val pad = M35_INK_SIZE * 0.45f
    val tw = paint.measureText(phrase)
    val w = max(8, (tw + 2f * pad).toInt() + 1)
    val h = max(8, (asc + desc + 2f * pad).toInt() + 1)
    val base = pad + asc
    val inkArgb = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    android.graphics.Canvas(inkArgb).drawText(phrase, pad, base, paint)
    val alphas = IntArray(w * h)
    inkArgb.getPixels(alphas, 0, w, 0, 0, w, h)
    val glowArgb = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val gc = android.graphics.Canvas(glowArgb)
    val gp = Paint(Paint.ANTI_ALIAS_FLAG)
    gp.textSize = M35_INK_SIZE
    gp.typeface = paint.typeface
    gp.color = android.graphics.Color.WHITE
    gp.maskFilter = BlurMaskFilter(M35_INK_SIZE * 0.15f, BlurMaskFilter.Blur.NORMAL)
    gc.drawText(phrase, pad, base, gp)
    gc.drawText(phrase, pad, base, gp)
    // Ink extent and the nib's profile (ink rows per column, smoothed; gaps carry the lifted pen).
    var x0 = w
    var x1 = 0
    for (y in 0 until h) {
        for (x in 0 until w) {
            if (((alphas[y * w + x] ushr 24) and 0xFF) > 97) {
                if (x < x0) x0 = x
                if (x > x1) x1 = x
            }
        }
    }
    if (x1 <= x0) {
        x0 = pad.toInt()
        x1 = max(x0 + 1, (pad + tw).toInt())
    }
    val top = FloatArray(M35_NC)
    val bot = FloatArray(M35_NC)
    val mid = FloatArray(M35_NC)
    val has = BooleanArray(M35_NC)
    for (c in 0 until M35_NC) {
        val cx0 = (x0 + (x1 - x0) * c / M35_NC.toFloat()).toInt()
        val cx1 = min(w - 1, (x0 + (x1 - x0) * (c + 1) / M35_NC.toFloat()).toInt() + 1)
        var tp = -1
        var bt = -1
        var sum = 0f
        var cnt = 0
        for (y in 0 until h) {
            var on = false
            for (x in cx0 until cx1) {
                if (((alphas[y * w + x] ushr 24) and 0xFF) > 97) {
                    on = true
                    break
                }
            }
            if (on) {
                if (tp < 0) tp = y
                bt = y
                sum += y
                cnt += 1
            }
        }
        if (cnt > 0) {
            top[c] = tp.toFloat()
            bot[c] = bt.toFloat()
            mid[c] = sum / cnt
            has[c] = true
        } else {
            top[c] = base
            bot[c] = base
            mid[c] = base - M35_INK_SIZE * 0.2f
            has[c] = false
        }
    }
    var midS = FloatArray(M35_NC) { mid[it] }
    var ampS = FloatArray(M35_NC) { if (has[it]) (bot[it] - top[it]) * 0.42f else 0f }
    for (pass in 0 until 2) {
        val m2 = FloatArray(M35_NC)
        val a2 = FloatArray(M35_NC)
        for (c in 0 until M35_NC) {
            val l = max(0, c - 1)
            val r = min(M35_NC - 1, c + 1)
            m2[c] = (midS[l] + 2f * midS[c] + midS[r]) / 4f
            a2[c] = (ampS[l] + 2f * ampS[c] + ampS[r]) / 4f
        }
        midS = m2
        ampS = a2
    }
    // Nib progress -> ink x: the pen spends its time on ink and hurries over the gaps.
    val cum = FloatArray(M35_NC + 1)
    for (c in 0 until M35_NC) cum[c + 1] = cum[c] + if (has[c]) 1f else 0.3f
    val tot = cum[M35_NC]
    val xs = FloatArray(M35_NWT + 1)
    var c = 0
    for (k in 0..M35_NWT) {
        val target = tot * k / M35_NWT
        while (c < M35_NC - 1 && cum[c + 1] < target) c += 1
        val span = max(1e-6f, cum[c + 1] - cum[c])
        val f = m35Clamp((target - cum[c]) / span)
        xs[k] = x0 + (x1 - x0) * (c + f) / M35_NC
    }
    // Sparks start where there is ink.
    val rng = java.util.Random(phrase.length * 7L + 3L + seed)
    val sx = FloatArray(M35_SPARKS)
    val sy = FloatArray(M35_SPARKS)
    val r1 = FloatArray(M35_SPARKS)
    val r2 = FloatArray(M35_SPARKS)
    var n = 0
    var tries = 0
    while (n < M35_SPARKS && tries < 4000) {
        tries += 1
        val px = x0 + rng.nextInt(max(1, x1 - x0 + 1))
        val py = rng.nextInt(h)
        if (((alphas[py * w + px] ushr 24) and 0xFF) > 127) {
            sx[n] = px.toFloat()
            sy[n] = py.toFloat()
            r1[n] = rng.nextFloat()
            r2[n] = rng.nextFloat()
            n += 1
        }
    }
    return MagicPhrase(
        ink = m35Mask(inkArgb),
        glow = m35Mask(glowArgb),
        pad = pad,
        base = base,
        x0 = x0.toFloat(),
        x1 = x1.toFloat(),
        midS = midS,
        ampS = ampS,
        xs = xs,
        sparkX = sx,
        sparkY = sy,
        sparkR1 = r1,
        sparkR2 = r2,
        sparkCount = n
    )
}

/** The distinct letters of the floating-letters phrase (no spaces, at most 40 letters). */
internal fun m35Letters(phrase: String): CharArray {
    val out = StringBuilder()
    for (ch in phrase) {
        if (ch != ' ' && out.length < 40) out.append(ch)
    }
    return out.toString().toCharArray()
}

internal fun m35Distinct(letters: CharArray): CharArray {
    val out = StringBuilder()
    for (ch in letters) {
        if (out.indexOf(ch.toString()) < 0) out.append(ch)
    }
    return out.toString().toCharArray()
}

private fun m35BakeGlyphs(distinct: CharArray, ink: Array<Bitmap?>, glow: Array<Bitmap?>, adv: FloatArray): Float {
    val cell = (M35_GLYPH * 1.5f).toInt()
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.textSize = M35_GLYPH
    paint.typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
    paint.color = android.graphics.Color.WHITE
    val gp = Paint(paint)
    gp.maskFilter = BlurMaskFilter(12f, BlurMaskFilter.Blur.NORMAL)
    val bounds = Rect()
    for (i in distinct.indices) {
        val s = distinct[i].toString()
        adv[i] = paint.measureText(s) / M35_GLYPH
        paint.getTextBounds(s, 0, 1, bounds)
        val x = (cell - bounds.width()) / 2f - bounds.left // kt_check:ignore (Rect method)
        val y = (cell - bounds.height()) / 2f - bounds.top // kt_check:ignore (Rect method)
        val a = Bitmap.createBitmap(cell, cell, Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(a).drawText(s, x, y, paint)
        val g = Bitmap.createBitmap(cell, cell, Bitmap.Config.ARGB_8888)
        val gc = android.graphics.Canvas(g)
        gc.drawText(s, x, y, gp)
        gc.drawText(s, x, y, gp)
        ink[i] = m35Mask(a)
        glow[i] = m35Mask(g)
    }
    return M35_GLYPH
}

/** Decodes and bakes everything a room's magic needs. Call off the main thread; null if anything fails. */
internal fun loadMagicArt(res: Resources, anchors: MagicAnchors): MagicArt? = try {
    val cover = m35Decode(res, R.drawable.lw_m35_cover, true)
    val page = m35Decode(res, R.drawable.lw_m35_page, true)
    val flip = Matrix()
    flip.preScale(-1f, 1f)
    val back = Bitmap.createBitmap(page, 0, 0, page.width, page.height, flip, true) // kt_check:ignore (Bitmap properties)
    back.setHasMipMap(true)
    back.prepareToDraw()
    val spine = Bitmap.createBitmap(cover, 0, 0, max(2, (cover.width * 0.07f).toInt()), cover.height) // kt_check:ignore (Bitmap properties)
    spine.prepareToDraw()
    val distinct = m35Distinct(m35Letters(anchors.letters))
    val ink = arrayOfNulls<Bitmap>(distinct.size)
    val glow = arrayOfNulls<Bitmap>(distinct.size)
    val adv = FloatArray(distinct.size)
    val cell = m35BakeGlyphs(distinct, ink, glow, adv)
    MagicArt(
        cover = cover,
        endpaper = m35Decode(res, R.drawable.lw_m35_endpaper, true),
        page = page,
        pageBack = back,
        spine = spine,
        quill = m35Decode(res, R.drawable.lw_m35_quill, false),
        glow = m35RadialMask(64, 2f),
        shadow = m35RadialMask(64, 1.6f),
        beam = m35BeamTexture(),
        phrases = Array(anchors.phrases.size) { m35BakePhrase(anchors.phrases[it], it) },
        glyphInk = Array(distinct.size) { ink[it] ?: throw IllegalStateException("glyph") },
        glyphGlow = Array(distinct.size) { glow[it] ?: throw IllegalStateException("glyph") },
        glyphAdv = adv,
        glyphCell = cell
    )
} catch (e: Throwable) {
    // Out of memory or a missing face: the room simply shows no magic this visit.
    null
}

// ---------------------------------------------------------------------------
// Fit, paints and shared light
// ---------------------------------------------------------------------------

/** Cover-fit mapping of the painting onto a layer of w × h px (same as RoomFrame / RoomLife's Fit). */
internal class MagicFit(w: Float, h: Float, frame: RoomFrame) {
    val pw = frame.paintW(w, h)
    val ph = frame.paintH(w, h)
    val unit = ph * 2f / 3f
    val offX = frame.offX(w, h)
    val offY = frame.offY(w, h)
    val wide = frame.wide
    fun x(f: Float): Float = offX + f * pw
    fun y(f: Float): Float = offY + f * ph
}

/** Paints and scratch shared by the moments; nothing here is created while drawing. */
internal class MagicKit {
    val mesh = Paint(Paint.FILTER_BITMAP_FLAG)
    val meshScreen = Paint(Paint.FILTER_BITMAP_FLAG)
    val glowPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    val shadowPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    val line = Paint(Paint.ANTI_ALIAS_FLAG)
    val sprite = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    val spriteScreen = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    val rect = RectF()
    val matrix = Matrix()
    val path = Path()

    /** Room light on the magic this frame (day / night tint blended by the night mix). */
    var tintR = 1f
    var tintG = 1f
    var tintB = 1f
    var night = 0f

    init {
        meshScreen.xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        glowPaint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        spriteScreen.xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        fill.style = Paint.Style.FILL
        line.style = Paint.Style.STROKE
        line.strokeCap = Paint.Cap.ROUND
    }

    /** A soft light (SCREEN-blended round glow stretched to rx × ry). */
    fun glow(c: android.graphics.Canvas, art: MagicArt, x: Float, y: Float, rx: Float, ry: Float, r: Float, g: Float, b: Float, alpha: Float) {
        if (alpha <= 0.003f || rx < 0.3f || ry < 0.3f) return
        glowPaint.color = m35Argb(alpha, r, g, b)
        rect.set(x - rx, y - ry, x + rx, y + ry)
        c.drawBitmap(art.glow, null, rect, glowPaint)
    }

    /** A soft contact shadow on a surface. */
    fun contactShadow(c: android.graphics.Canvas, art: MagicArt, x: Float, y: Float, rx: Float, ry: Float, alpha: Float) {
        if (alpha <= 0.003f || rx < 0.3f || ry < 0.3f) return
        shadowPaint.color = m35Argb(alpha, 0f, 0f, 0f)
        rect.set(x - rx, y - ry, x + rx, y + ry)
        c.drawBitmap(art.shadow, null, rect, shadowPaint)
    }
}

/** Draws whichever moment the director is playing. Lives as long as the layer (one room). */
internal class MagicPainter(private val anchors: MagicAnchors) {
    private val kit = MagicKit()
    private val book = MagicBook(anchors)
    private val air = MagicAir()

    fun draw(c: android.graphics.Canvas, art: MagicArt, fit: MagicFit, tour: RoomTourState, n: Float, fade: Float) {
        val out = tour.magic * fade
        val t = tour.seconds
        val director = tour.director
        director.update(anchors.moments, t)
        val m = director.moment
        if (m < 0 || out <= 0.003f) return
        val local = t - director.startAt
        val nm = m35Clamp(n)
        kit.night = nm
        kit.tintR = m35Lerp(anchors.dayTint.red, anchors.nightTint.red, nm)
        kit.tintG = m35Lerp(anchors.dayTint.green, anchors.nightTint.green, nm)
        kit.tintB = m35Lerp(anchors.dayTint.blue, anchors.nightTint.blue, nm)
        val wide = fit.wide
        when (m) {
            MAGIC_BOOK, MAGIC_LETTERS -> {
                // The room's own light on the book (measured around it in each painting), day blended to night.
                val lt = if (wide) anchors.lightW else anchors.lightP
                if (lt.size >= 8) {
                    book.lightR = m35Lerp(lt[0], lt[4], nm)
                    book.lightG = m35Lerp(lt[1], lt[5], nm)
                    book.lightB = m35Lerp(lt[2], lt[6], nm)
                    book.lightGrad = m35Lerp(lt[3], lt[7], nm)
                } else {
                    book.lightR = kit.tintR
                    book.lightG = kit.tintG
                    book.lightB = kit.tintB
                    book.lightGrad = 0f
                }
                val deep = if (if (wide) anchors.letterDeepW else anchors.letterDeepP) 1f - nm else 0f
                book.draw(
                    c, kit, art, fit, if (wide) anchors.bookW else anchors.bookP,
                    if (wide) anchors.swirlW else anchors.swirlP, m, local, out, deep
                )
            }
            MAGIC_QUILL -> {
                val phrases = art.phrases
                if (phrases.isNotEmpty()) {
                    val ph = phrases[((director.variant % phrases.size) + phrases.size) % phrases.size]
                    air.drawQuill(
                        c, kit, art, fit, if (wide) anchors.quillW else anchors.quillP, ph,
                        if (wide) anchors.inkDeepW else anchors.inkDeepP, local, out
                    )
                }
            }
            else -> air.drawLight(c, kit, art, fit, if (wide) anchors.beamW else anchors.beamP, local, out)
        }
    }
}

/**
 * The room view's magic layer (composed only while the room view shows, never with calm motion).
 * [fade] follows the painting's rotation cross-fade so the magic never snaps to the new painting.
 */
@Composable
internal fun RoomMagicLayer(
    theme: AppVisualTheme,
    frame: RoomFrame,
    tour: RoomTourState,
    nightMix: State<Float>,
    fade: State<Float>,
    modifier: Modifier = Modifier
) {
    val anchors = remember(theme) { magicAnchorsFor(theme) } ?: return
    val context = LocalContext.current
    val art = remember(theme) { mutableStateOf<MagicArt?>(null) }
    LaunchedEffect(anchors) {
        val res = context.resources
        val loaded = withContext(Dispatchers.Default) { loadMagicArt(res, anchors) }
        art.value = loaded
    }
    val painter = remember(theme) { MagicPainter(anchors) }
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                // Rebuilt whenever the layer's size or the painting's frame changes (rotation, fold, unfold).
                val fit = MagicFit(size.width, size.height, frame)
                onDrawBehind { // kt_check:ignore (CacheDrawScope member)
                    val loaded = art.value
                    if (loaded != null) {
                        drawIntoCanvas { canvas ->
                            painter.draw(canvas.nativeCanvas, loaded, fit, tour, nightMix.value, fade.value)
                        }
                    }
                }
            }
    )
}
