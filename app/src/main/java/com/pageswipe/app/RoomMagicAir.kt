package com.pageswipe.app

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LightingColorFilter
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

// ---------------------------------------------------------------------------
// v3.5 magic in the air: the quill that writes a glowing line, and the beam of light with its dust.
// Same maths as magic35.py (draw_quill / draw_light).
// ---------------------------------------------------------------------------

private const val Q_NIB_X = 0.389f
private const val Q_NIB_Y = 0.994f
private const val Q_LEN = 3.0f
private const val Q_W0 = 2.7f
private const val Q_W1 = 7.5f
private const val L_LEN = 14f
private const val N_MOTE = 96
private const val N_BOKEH = 7
private const val TINT_STEPS = 16

internal class MagicAir {
    // nib output
    private var nibX = 0f
    private var nibY = 0f
    private var nibPhase = 0f

    // quill tint filters, built at most once per step of the night blend
    private val quillFilters = arrayOfNulls<ColorFilter>(TINT_STEPS + 1)
    private var quillFilterKey = IntArray(TINT_STEPS + 1)

    // beam mesh: 1 column × 8 rows
    private val beamV = FloatArray(2 * 2 * 9)
    private val beamC = IntArray(2 * 2 * 9)

    // dust motes (magic35.mote_table)
    private val moteA = FloatArray(N_MOTE) { 0.06f + 0.90f * m35Hash(it + 0.11f) }
    private val moteB = FloatArray(N_MOTE) { -1.6f + 3.2f * m35Hash(it + 0.47f) }
    private val moteS = FloatArray(N_MOTE) { 0.5f + m35Hash(it + 0.83f) }
    private val moteF1 = FloatArray(N_MOTE) { 0.6f + 0.8f * m35Hash(it + 1.3f) }
    private val moteF2 = FloatArray(N_MOTE) { 0.6f + 0.8f * m35Hash(it + 2.1f) }
    private val moteP1 = FloatArray(N_MOTE) { 6.283f * m35Hash(it + 3.7f) }
    private val moteP2 = FloatArray(N_MOTE) { 6.283f * m35Hash(it + 4.9f) }
    private val moteTw = FloatArray(N_MOTE) { 2f + 4f * m35Hash(it + 5.3f) }

    // ------------------------------------------------------------------
    // The quill
    // ------------------------------------------------------------------

    /** Where the nib is at writing progress [w] (bitmap px of the baked phrase); sets nibX, nibY, nibPhase. */
    private fun nibAt(ph: MagicPhrase, w: Float) {
        val f = m35Clamp(w) * M35_NWT
        val i = min(M35_NWT - 1, f.toInt())
        val xb = m35Lerp(ph.xs[i], ph.xs[i + 1], f - i)
        val cf = m35Clamp((xb - ph.x0) / max(1f, ph.x1 - ph.x0)) * M35_NC - 0.5f
        val ci = floor(cf).toInt().coerceIn(0, M35_NC - 2)
        val fr = m35Clamp(cf - ci)
        val mid = m35Lerp(ph.midS[ci], ph.midS[ci + 1], fr)
        val amp = m35Lerp(ph.ampS[ci], ph.ampS[ci + 1], fr)
        val phase = 2f * PI.toFloat() * xb / (M35_INK_SIZE * 0.21f)
        nibX = xb
        nibY = mid + amp * sin(phase)
        nibPhase = phase
    }

    private fun quillFilter(kit: MagicKit): ColorFilter {
        val step = (m35Clamp(kit.night) * TINT_STEPS + 0.5f).toInt().coerceIn(0, TINT_STEPS)
        val r = m35Lerp(kit.tintR, 1f, 0.45f)
        val g = m35Lerp(kit.tintG, 1f, 0.45f)
        val b = m35Lerp(kit.tintB, 1f, 0.45f)
        val key = m35Argb(1f, r, g, b)
        val cached = quillFilters[step]
        if (cached != null && quillFilterKey[step] == key) return cached
        val made = LightingColorFilter(key and 0xFFFFFF, 0)
        quillFilters[step] = made
        quillFilterKey[step] = key
        return made
    }

    /** Draws [bmp] (alpha mask) at scale [s] with its top-left at (left, top), clipped to x in [x0, x1]. */
    private fun maskClipped(
        c: Canvas, kit: MagicKit, bmp: android.graphics.Bitmap, left: Float, top: Float, s: Float,
        x0: Float, x1: Float, screen: Boolean, colour: Int
    ) {
        if (x1 <= x0) return
        if (((colour ushr 24) and 0xFF) < 1) return
        val save = c.save()
        c.clipRect(x0, top - 2f, x1, top + bmp.height * s + 2f)
        val m = kit.matrix
        m.reset()
        m.setScale(s, s)
        m.postTranslate(left, top)
        val paint = if (screen) kit.spriteScreen else kit.sprite
        paint.color = colour
        c.drawBitmap(bmp, m, paint)
        c.restoreToCount(save)
    }

    fun drawQuill(
        c: Canvas, kit: MagicKit, art: MagicArt, fit: MagicFit, q: FloatArray, ph: MagicPhrase,
        inkDeep: Boolean, t: Float, out: Float
    ) {
        if (q.size < 5) return
        val u = fit.unit
        val s = q[4] * u / M35_INK_SIZE
        val left = fit.x(q[2]) - ph.pad * s
        val top = fit.y(q[3]) - ph.base * s
        val alpha = m35Smooth(t / 0.9f) * (1f - m35Smooth((t - 10.8f) / 1.1f)) * out
        if (alpha <= 0.003f) return
        var w = m35Clamp((t - Q_W0) / (Q_W1 - Q_W0))
        w = 0.5f * w + 0.5f * m35Smooth(w)
        nibAt(ph, 0f)
        val sxStart = left + nibX * s
        val syStart = top + nibY * s
        nibAt(ph, 1f)
        val sxEnd = left + nibX * s
        val syEnd = top + nibY * s
        val ax = fit.x(q[0])
        val ay = fit.y(q[1])
        val qlen = Q_LEN * q[4] * u
        val bob = sin(1.6f * t) * 0.012f * u
        val nx: Float
        val ny: Float
        val tilt: Float
        if (t < Q_W0) {
            val k = m35Ease((t - 0.7f) / (Q_W0 - 0.7f))
            val cxp = (ax + sxStart) / 2f
            val cyp = min(ay, syStart) - 0.10f * u
            nx = (1 - k) * (1 - k) * ax + 2 * (1 - k) * k * cxp + k * k * sxStart
            ny = (1 - k) * (1 - k) * ay + 2 * (1 - k) * k * cyp + k * k * syStart + bob * (1 - k)
            tilt = m35Lerp(8f, 35f, k) + 3f * sin(1.1f * t)
        } else if (t < Q_W1) {
            nibAt(ph, w)
            nx = left + nibX * s
            ny = top + nibY * s
            tilt = 35f + 5f * sin(nibPhase * 0.5f) + 2f * sin(nibPhase)
        } else {
            val k1 = m35Ease((t - Q_W1) / 0.9f)
            val k2 = m35Ease((t - 8.4f) / 3.4f)
            val lx = sxEnd + 0.03f * u * k1
            val ly = syEnd - 0.05f * u * k1
            val cxp = (lx + ax) / 2f + 0.06f * u
            val cyp = min(ly, ay) - 0.06f * u
            nx = (1 - k2) * (1 - k2) * lx + 2 * (1 - k2) * k2 * cxp + k2 * k2 * ax
            ny = (1 - k2) * (1 - k2) * ly + 2 * (1 - k2) * k2 * cyp + k2 * k2 * ay + bob * k2
            tilt = m35Lerp(m35Lerp(35f, 24f, k1), 8f, k2) + 3f * sin(1.1f * t) * k2
        }
        // The ink: revealed exactly up to the nib, glowing, then loosening into sparks from left to right.
        if (t >= Q_W0) {
            val rev = if (t < Q_W1) {
                nibAt(ph, w)
                left + nibX * s
            } else {
                left + ph.ink.width * s
            }
            val pulse = sin(PI.toFloat() * m35Clamp((t - 7.2f) / 1.6f))
            val dis = m35Smooth((t - 8.4f) / 1.7f)
            val front = left + (ph.x0 + (ph.x1 - ph.x0) * dis) * s
            val fadeL = 0.22f * (1f - m35Smooth((t - 9.2f) / 1.6f))
            val n = kit.night
            val ir: Float
            val ig: Float
            val ib: Float
            if (inkDeep) {
                ir = m35Lerp(0.70f, 1f, n) * 1.0f
                ig = m35Lerp(0.44f, 1f, n) * 0.90f
                ib = m35Lerp(0.18f, 1f, n) * 0.62f
            } else {
                ir = 1.0f
                ig = 0.90f
                ib = 0.62f
            }
            val glowA = alpha * (0.75f + 0.25f * pulse)
            if (dis < 1f) {
                val x0 = max(front, left)
                maskClipped(c, kit, ph.glow, left, top, s, x0, rev, true, m35Argb(glowA, 1.0f, 0.86f, 0.52f))
                maskClipped(c, kit, ph.ink, left, top, s, x0, rev, false, m35Argb(alpha, ir, ig, ib))
            }
            if (front > left) {
                val x1 = min(front, rev)
                maskClipped(c, kit, ph.glow, left, top, s, left, x1, true, m35Argb(alpha * fadeL, 1.0f, 0.86f, 0.52f))
                maskClipped(c, kit, ph.ink, left, top, s, left, x1, false, m35Argb(alpha * fadeL, ir, ig, ib))
            }
            if (t < Q_W1) kit.glow(c, art, nx, ny, 0.05f * u, 0.05f * u, 1.0f, 0.88f, 0.55f, alpha * 0.55f)
            // sparks
            val span = max(1f, ph.x1 - ph.x0)
            for (i in 0 until ph.sparkCount) {
                val bx = ph.sparkX[i]
                val by = ph.sparkY[i]
                val r1 = ph.sparkR1[i]
                val r2 = ph.sparkR2[i]
                val ts = 8.4f + 1.5f * (bx - ph.x0) / span + 0.35f * r1
                val life = 1.8f + 0.8f * r2
                val v = (t - ts) / life
                if (v <= 0f || v >= 1f) continue
                val sx = left + bx * s + 0.012f * u * sin(2.1f * t + i) * v
                val sy = top + by * s - (0.03f + 0.05f * r2) * u * (v * (2f - v))
                val tw0 = sin(t * 9f + i * 1.7f)
                val tw = 0.6f + 0.4f * tw0 * tw0
                val a = alpha * tw * (1f - v).pow(1.2f) * m35Smooth(v / 0.12f)
                kit.glow(c, art, sx, sy, 0.007f * u, 0.007f * u, 1.0f, 0.86f, 0.5f, a)
            }
        }
        // The quill itself: lit by the room, with a faint glow of its own.
        kit.glow(c, art, nx, ny - qlen * 0.45f, qlen * 0.28f, qlen * 0.55f, 1.0f, 0.85f, 0.55f, alpha * 0.18f)
        val img = art.quill
        if (img.height <= 0) return
        val k = qlen / img.height
        val m = kit.matrix
        m.reset()
        m.setTranslate(-Q_NIB_X * img.width, -Q_NIB_Y * img.height)
        m.postScale(k, k)
        m.postRotate(tilt)
        m.postTranslate(nx, ny)
        val paint = kit.sprite
        paint.color = m35Argb(alpha, 1f, 1f, 1f)
        paint.colorFilter = quillFilter(kit)
        c.drawBitmap(img, m, paint)
        paint.colorFilter = null
    }

    // ------------------------------------------------------------------
    // Light and dust
    // ------------------------------------------------------------------

    fun drawLight(c: Canvas, kit: MagicKit, art: MagicArt, fit: MagicFit, b: FloatArray, t: Float, out: Float) {
        if (b.size < 7) return
        val u = fit.unit
        val sx = fit.x(b[0])
        val sy = fit.y(b[1])
        val len = b[3] * u
        val w0 = b[4]
        val w1 = b[5]
        val env = m35Smooth(t / 3.5f) * (1f - m35Smooth((t - 9.5f) / 4.0f)) * out
        if (env <= 0.002f) return
        val n = kit.night
        val al = (b[2] + b[6] * (m35Ease(t / L_LEN) - 0.5f)) * 0.017453292f
        val dx = cos(al)
        val dy = sin(al)
        val px = -dy
        val py = dx
        val cr = m35Lerp(1.0f, 0.84f, n)
        val cg = m35Lerp(0.84f, 0.89f, n)
        val cb = m35Lerp(0.56f, 1.0f, n)
        val col = m35Argb(1f, cr, cg, cb)
        // The beam: a soft quad from the source, twice (a broad shaft and a brighter core).
        for (pass in 0 until 2) {
            val scale = if (pass == 0) 1.0f else 0.42f
            val a = if (pass == 0) env * (0.42f - 0.06f * n) else env * (0.30f - 0.06f * n)
            var k = 0
            for (row in 0..8) {
                val v = row / 8f
                val hw = (w0 + (w1 - w0) * v) * u * 0.5f * scale
                val cx = sx + dx * len * v
                val cy = sy + dy * len * v
                beamV[k] = cx - px * hw
                beamV[k + 1] = cy - py * hw
                beamV[k + 2] = cx + px * hw
                beamV[k + 3] = cy + py * hw
                k += 4
            }
            for (i in 0 until 18) beamC[i] = col
            kit.meshScreen.alpha = (m35Clamp(a) * 255f + 0.5f).toInt()
            c.drawBitmapMesh(art.beam, 1, 8, beamV, 0, beamC, 0, kit.meshScreen)
        }
        kit.glow(c, art, sx, sy, 0.14f * u, 0.14f * u, cr, cg, cb, env * 0.22f)
        // Dust: motes drift on slow currents in the room; only those inside the beam catch the light.
        val al0 = b[2] * 0.017453292f
        val d0x = cos(al0)
        val d0y = sin(al0)
        val p0x = -d0y
        val p0y = d0x
        for (i in 0 until N_MOTE) {
            val near = i >= N_MOTE - N_BOKEH
            val hw0 = (w0 + (w1 - w0) * moteA[i]) * u * 0.5f
            val amp = if (near) 2f else 1f
            var bx = sx + d0x * len * moteA[i] + p0x * hw0 * moteB[i]
            var by = sy + d0y * len * moteA[i] + p0y * hw0 * moteB[i]
            bx += amp * u * (0.010f * sin(0.31f * t * moteF1[i] + moteP1[i]) + 0.006f * sin(0.73f * t * moteF2[i] + moteP2[i]))
            by += amp * u * (0.008f * sin(0.27f * t * moteF2[i] + moteP2[i]) + 0.005f * sin(0.61f * t * moteF1[i] + moteP1[i])) +
                u * 0.0025f * t * (moteS[i] - 0.8f)
            val rx = bx - sx
            val ry = by - sy
            val along = (rx * dx + ry * dy) / len
            val hw = (w0 + (w1 - w0) * m35Clamp(along)) * u * 0.5f
            val across = (rx * px + ry * py) / max(1f, hw)
            val prof = m35BeamAcross(across) * m35BeamAlong(along)
            if (prof < 0.01f) continue
            val tws = sin(t * moteTw[i] + moteP1[i])
            val twk = 0.55f + 0.45f * tws * tws
            val sp = across * 3.2f
            val spark = 1f + 0.8f * exp(-(sp * sp))
            if (near) {
                val r = u * (0.018f + 0.018f * moteS[i])
                kit.glow(c, art, bx, by, r, r, cr, cg, cb, env * prof * 0.16f)
            } else {
                val r = u * (0.0042f + 0.0036f * moteS[i])
                val a = min(1f, env * prof.pow(1.1f) * twk * spark)
                if (n < 0.5f) {
                    kit.glow(c, art, bx, by, r, r, 1f, 1f, 1f, a)
                } else {
                    kit.glow(c, art, bx, by, r, r, cr, cg, cb, a)
                }
            }
        }
    }
}
