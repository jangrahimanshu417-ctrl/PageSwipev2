package com.pageswipe.app

import android.graphics.Bitmap
import android.graphics.Canvas
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

// ---------------------------------------------------------------------------
// v3.5 magic: the book that opens itself, and the floating letters (which open the same book).
// A tiny perspective model of a hardback: back board, page block, a front board hinged at the spine,
// bending leaves (12 × 4 mesh, integrated segment by segment so paper never stretches), and the endpaper.
// Book-local coordinates are in book widths: x from the spine to the fore-edge, y toward the viewer,
// z up from the surface. Faces are culled by their projected winding; textures are drawn through
// Canvas.drawBitmapMesh with per-vertex light. Same maths as magic35.py (draw_book / draw_leaf).
// ---------------------------------------------------------------------------

private const val B_TB = 0.024f
private const val B_TP = 0.085f
private const val B_ZR = B_TB + B_TP
private const val B_PW = 0.965f
private const val B_PH2 = 0.725f
private const val B_CH2 = 0.75f
private const val B_FOCAL = 4.2f
private const val B_OPEN = 171f
private const val B_ELEV_OPEN = 60f
private const val B_LIFT = 0.55f
private const val B_CURL = 0.05f
private const val B_NS = 12
private const val B_NV = 4
private const val B_CS = 6
private const val B_CV = 6
private const val DEG = 0.017453292f

private val B_LEAF_S = floatArrayOf(4.5f, 5.3f, 5.85f, 6.35f, 7.0f)
private val B_LEAF_D = floatArrayOf(1.5f, 1.2f, 1.0f, 1.1f, 1.5f)
private val L_LEAF_S = floatArrayOf(3.9f)
private val L_LEAF_D = floatArrayOf(1.3f)

// Floating letters: ribbon font size and page size (book widths), advance and word gap (font sizes), stagger.
private const val L_F = 0.36f
private const val L_F_PAGE = 0.11f
private const val L_ADV = 1.18f
private const val L_GAP = 0.55f
private const val L_IN0 = 4.4f
private const val L_IN_STEP = 0.10f
private const val L_IN_T = 2.2f
private const val L_OUT0 = 9.7f
private const val L_OUT_STEP = 0.10f
private const val L_OUT_T = 1.8f

private const val LIGHT_X = -0.35f / 1.0153f
private const val LIGHT_Y = 0.80f / 1.0153f
private const val LIGHT_Z = 0.49f / 1.0153f

private fun pageCurve(u: Float): Float {
    val c = m35Clamp(1f - u)
    return 1f - c * c * c
}

private fun pageSlope(u: Float): Float {
    val c = m35Clamp(1f - u)
    return atan(B_CURL * 3f * c * c / B_PW)
}

private fun gutter(u: Float): Float = 0.70f + 0.30f * m35Smooth(u / 0.28f)

internal class MagicBook(anchors: MagicAnchors) {
    // --- timeline state ---
    private var alpha = 0f
    private var rise = 0f
    private var cover = 0f
    private var glowK = 0f
    private var landed = 0
    private val leaves = FloatArray(5)
    private var leafN = 0

    // --- pose ---
    private var bw = 0f
    private var ce = 1f
    private var se = 0f
    private var cyw = 1f
    private var syw = 0f
    private var shift = 0f
    private var ax = 0f
    private var ay = 0f
    private var lift = 0f
    private var elev0 = 0f
    private var yaw0 = 0f
    private var openK = 0f

    // the room's light on the book this frame: lamp side brighter, far side darker
    private var grad = 0f

    // projection / normal outputs
    private var ox = 0f
    private var oy = 0f
    private var nx = 0f
    private var ny = 0f
    private var nz = 0f

    // board point output
    private var bx = 0f
    private var by = 0f
    private var bz = 0f

    // colours this frame
    private var tr = 1f
    private var tg = 1f
    private var tb = 1f
    private var pr = 1f
    private var pg = 1f
    private var pb = 1f
    private var toneR = 1f
    private var toneG = 1f
    private var toneB = 1f

    // scratch
    private val flatV = FloatArray(2 * (B_CS + 1) * (B_CV + 1))
    private val flatC = IntArray(2 * (B_CS + 1) * (B_CV + 1))
    private val spineV = FloatArray(2 * 3 * (B_CV + 1))
    private val spineC = IntArray(2 * 3 * (B_CV + 1))
    private val leafSX = FloatArray((B_NS + 1) * (B_NV + 1))
    private val leafSY = FloatArray((B_NS + 1) * (B_NV + 1))
    private val leafA = FloatArray((B_NS + 1) * (B_NV + 1))
    private val leafV = FloatArray(2 * (B_NS + 1) * (B_NV + 1))
    private val leafC = IntArray(2 * (B_NS + 1) * (B_NV + 1))
    private val leafC2 = IntArray(2 * (B_NS + 1) * (B_NV + 1))
    private val qx = FloatArray(4)
    private val qy = FloatArray(4)
    private val order = FloatArray(5)

    // --- room light (set by the painter each frame) ---
    var lightR = 1f
    var lightG = 1f
    var lightB = 1f
    var lightGrad = 0f

    // --- letters: laid out along the ribbon once the glyph advances are known ---
    private val phrase: String = anchors.letters
    private val letters: CharArray = m35Letters(anchors.letters)
    private val glyphOf: IntArray
    private val centres = FloatArray(letters.size)
    private val slotU = FloatArray(letters.size)
    private val slotV = FloatArray(letters.size)
    private var ribbonW = 0f
    private var laidOutFor: MagicArt? = null
    private val itDep = FloatArray(40)
    private val itX = FloatArray(40)
    private val itY = FloatArray(40)
    private val itS = FloatArray(40)
    private val itSx = FloatArray(40)
    private val itRot = FloatArray(40)
    private val itA = FloatArray(40)
    private val itG = IntArray(40)
    private val itOrder = IntArray(40)

    // ribbon_at outputs
    private var rbX = 0f
    private var rbY = 0f
    private var rbDep = 0f
    private var rbSx = 1f
    private var rbRot = 0f

    init {
        val distinct = m35Distinct(letters)
        glyphOf = IntArray(letters.size) { i ->
            var k = 0
            for (j in distinct.indices) {
                if (distinct[j] == letters[i]) {
                    k = j
                    break
                }
            }
            k
        }
    }

    // ------------------------------------------------------------------
    // Timeline (magic35.book_state)
    // ------------------------------------------------------------------

    private fun state(kind: Int, t: Float) {
        val op: Float
        val cl: Float
        val bounce: Float
        val starts: FloatArray
        val durs: FloatArray
        if (kind == MAGIC_BOOK) {
            alpha = m35Smooth(t / 1.2f) * (1f - m35Smooth((t - 12.9f) / 1.1f))
            rise = m35Ease((t - 1.1f) / 1.9f) * (1f - m35Ease((t - 11.7f) / 1.5f))
            op = m35Overshoot((t - 2.7f) / 1.7f)
            cl = m35Ease((t - 10.4f) / 1.5f)
            val bu = m35Clamp((t - 11.9f) / 0.45f)
            bounce = 5f * sin(PI.toFloat() * bu) * (1f - bu)
            starts = B_LEAF_S
            durs = B_LEAF_D
            glowK = m35Smooth((t - 3.4f) / 1.6f) * (1f - m35Smooth((t - 10.2f) / 1.4f)) *
                (0.65f + 0.35f * sin(PI.toFloat() * m35Clamp((t - 7.9f) / 2.6f)))
        } else {
            alpha = m35Smooth(t / 1.0f) * (1f - m35Smooth((t - 15.0f) / 1.0f))
            rise = m35Ease((t - 0.9f) / 1.7f) * (1f - m35Ease((t - 13.9f) / 1.4f))
            op = m35Overshoot((t - 2.3f) / 1.5f)
            cl = m35Ease((t - 13.1f) / 1.2f)
            val bu = m35Clamp((t - 14.3f) / 0.45f)
            bounce = 5f * sin(PI.toFloat() * bu) * (1f - bu)
            starts = L_LEAF_S
            durs = L_LEAF_D
            glowK = m35Smooth((t - 3.0f) / 1.4f) * (1f - m35Smooth((t - 12.7f) / 1.2f))
        }
        cover = B_OPEN * op * (1f - cl) + max(0f, bounce)
        leafN = 0
        landed = 0
        for (k in starts.indices) {
            val p = m35Clamp((t - starts[k]) / durs[k])
            if (p >= 1f) {
                landed += 1
            } else if (p > 0f && leafN < leaves.size) {
                leaves[leafN] = p
                leafN += 1
            }
        }
    }

    // ------------------------------------------------------------------
    // Pose and projection (magic35.Pose)
    // ------------------------------------------------------------------

    private fun pose(fit: MagicFit, a: FloatArray, t: Float) {
        bw = a[2] * fit.unit
        val r = rise
        val e = m35Lerp(a[4], B_ELEV_OPEN, r) * DEG
        val yw = (a[3] * (1f - 0.55f * r) + r * 2.0f * sin(0.6f * t)) * DEG
        ce = cos(e)
        se = sin(e)
        cyw = cos(yw)
        syw = sin(yw)
        openK = m35Smooth(cover / B_OPEN)
        shift = -0.5f * (1f - openK)
        ax = fit.x(a[0])
        ay = fit.y(a[1])
        lift = bw * (r * B_LIFT + r * 0.03f * sin(1.4f * t + 0.5f))
        elev0 = a[4] * DEG
        yaw0 = a[3] * DEG
    }

    /** The resting pose's projection of a point on the surface (z = 0): the footprint under the book. */
    private fun surfacePoint(x: Float, y: Float) {
        val c0 = cos(elev0)
        val s0 = sin(elev0)
        val cy0 = cos(yaw0)
        val sy0 = sin(yaw0)
        val x1 = x + shift
        val x2 = x1 * cy0 - y * sy0
        val y2 = x1 * sy0 + y * cy0
        val yc = -y2 * s0
        val zc = y2 * c0
        val k = B_FOCAL / (B_FOCAL - zc)
        ox = ax + bw * x2 * k
        oy = ay - bw * yc * k
    }

    /** Light across the book: 1 at its centre, brighter toward the room's lamp side. */
    private fun side(x: Float): Float {
        val d = ((x - ax) / max(1f, 1.2f * bw)).coerceIn(-1f, 1f)
        return 1f + grad * d
    }

    private fun proj(x: Float, y: Float, z: Float) {
        val x1 = x + shift
        val x2 = x1 * cyw - y * syw
        val y2 = x1 * syw + y * cyw
        val yc = z * ce - y2 * se
        val zc = z * se + y2 * ce
        val k = B_FOCAL / (B_FOCAL - zc)
        ox = ax + bw * x2 * k
        oy = ay - bw * yc * k - lift
    }

    private fun setNormal(x: Float, y: Float, z: Float) {
        val x2 = x * cyw - y * syw
        val y2 = x * syw + y * cyw
        nx = x2
        ny = z * ce - y2 * se
        nz = z * se + y2 * ce
    }

    /** Diffuse light on the face whose normal was last set by [setNormal], seen from the camera side. */
    private fun shade(): Float {
        var x = nx
        var y = ny
        var z = nz
        if (z < 0f) {
            x = -x
            y = -y
            z = -z
        }
        val d = max(0f, x * LIGHT_X + y * LIGHT_Y + z * LIGHT_Z)
        return min(1f, 0.60f + 0.44f * d)
    }

    private fun tone(r: Float, g: Float, b: Float, k: Float, er: Float, eg: Float, eb: Float) {
        toneR = m35Clamp(r * k * er)
        toneG = m35Clamp(g * k * eg)
        toneB = m35Clamp(b * k * eb)
    }

    private fun toneInt(r: Float, g: Float, b: Float, k: Float, er: Float, eg: Float, eb: Float): Int =
        m35Argb(1f, r * k * er, g * k * eg, b * k * eb)

    private fun boardPoint(c: Float, s: Float, r: Float, y: Float, off: Float) {
        bx = r * c - off * s
        by = y
        bz = B_ZR + r * s + off * c
    }

    private fun cross(i0: Int, i1: Int, i2: Int): Float =
        (qx[i1] - qx[i0]) * (qy[i2] - qy[i0]) - (qy[i1] - qy[i0]) * (qx[i2] - qx[i0])

    // ------------------------------------------------------------------
    // Flat faces (edges of boards and page block)
    // ------------------------------------------------------------------

    private fun quadPoint(i: Int, x: Float, y: Float, z: Float) {
        proj(x, y, z)
        qx[i] = ox
        qy[i] = oy
    }

    /** Fills the quad qx/qy[0..3] (c00, c10, c01, c11) if it faces the camera; returns false when culled. */
    private fun quadVisible(): Boolean = cross(0, 1, 2) > 0f

    private fun fillQuad(c: Canvas, kit: MagicKit, color: Int) {
        val path = kit.path
        path.reset()
        path.moveTo(qx[0], qy[0])
        path.lineTo(qx[1], qy[1])
        path.lineTo(qx[3], qy[3])
        path.lineTo(qx[2], qy[2])
        path.close()
        kit.fill.color = color
        c.drawPath(path, kit.fill)
    }

    private fun leatherFace(c: Canvas, kit: MagicKit, out: Float, nX: Float, nY: Float, nZ: Float) {
        if (!quadVisible()) return
        setNormal(nX, nY, nZ)
        tone(tr, tg, tb, shade() * 0.9f * side((qx[0] + qx[3]) * 0.5f), 0.40f, 0.15f, 0.09f)
        fillQuad(c, kit, m35Argb(alpha * out, toneR, toneG, toneB))
    }

    /** A page-block face: cream, with fine page lines along its length ([alongFirst]: c00→c10 is the length). */
    private fun paperFace(c: Canvas, kit: MagicKit, out: Float, nX: Float, nY: Float, nZ: Float, alongFirst: Boolean) {
        if (!quadVisible()) return
        setNormal(nX, nY, nZ)
        val k = shade() * side((qx[0] + qx[3]) * 0.5f)
        tone(pr, pg, pb, k, 0.80f, 0.72f, 0.58f)
        fillQuad(c, kit, m35Argb(alpha * out, toneR, toneG, toneB))
        tone(pr, pg, pb, k * 0.95f, 0.52f, 0.44f, 0.34f)
        kit.line.color = m35Argb(alpha * out * 0.55f, toneR, toneG, toneB)
        kit.line.strokeWidth = max(0.6f, bw * 0.004f)
        for (fi in 0 until 4) {
            val f = when (fi) {
                0 -> 0.22f
                1 -> 0.45f
                2 -> 0.68f
                else -> 0.86f
            }
            val x0: Float
            val y0: Float
            val x1: Float
            val y1: Float
            if (alongFirst) {
                x0 = m35Lerp(qx[0], qx[2], f)
                y0 = m35Lerp(qy[0], qy[2], f)
                x1 = m35Lerp(qx[1], qx[3], f)
                y1 = m35Lerp(qy[1], qy[3], f)
            } else {
                x0 = m35Lerp(qx[0], qx[1], f)
                y0 = m35Lerp(qy[0], qy[1], f)
                x1 = m35Lerp(qx[2], qx[3], f)
                y1 = m35Lerp(qy[2], qy[3], f)
            }
            c.drawLine(x0, y0, x1, y1, kit.line)
        }
    }

    // ------------------------------------------------------------------
    // Meshes
    // ------------------------------------------------------------------

    /**
     * A board-hinged sheet at angle (cs, sn): columns run from the spine (u = 0) out to [uScale], rows from
     * head to tail over ±[halfH]; [off0] lifts it off the hinge plane, [curl] bows it up from the gutter.
     */
    private fun boardMesh(cs: Float, sn: Float, uScale: Float, halfH: Float, off0: Float, curl: Float) {
        var k = 0
        for (j in 0..B_CV) {
            val y = -halfH + 2f * halfH * j / B_CV
            for (i in 0..B_CS) {
                val u = i.toFloat() / B_CS
                boardPoint(cs, sn, u * uScale, y, off0 + curl * pageCurve(u))
                proj(bx, by, bz)
                flatV[k] = ox
                flatV[k + 1] = oy
                k += 2
            }
        }
    }

    /** Vertex light for a flat mesh: [k] overall, darker toward the gutter by [gutterMix]. */
    private fun flatColours(r: Float, g: Float, b: Float, k: Float, er: Float, eg: Float, eb: Float, gutterMix: Float) {
        var idx = 0
        for (j in 0..B_CV) {
            for (i in 0..B_CS) {
                val gk = m35Lerp(1f, gutter(i.toFloat() / B_CS), gutterMix) * side(flatV[2 * idx])
                flatC[idx] = toneInt(r, g, b, k * gk, er, eg, eb)
                idx += 1
            }
        }
    }

    private fun drawMesh(c: Canvas, kit: MagicKit, bmp: Bitmap, mw: Int, mh: Int, verts: FloatArray, colours: IntArray, a: Float) {
        if (a <= 0.003f) return
        kit.mesh.alpha = (m35Clamp(a) * 255f + 0.5f).toInt()
        c.drawBitmapMesh(bmp, mw, mh, verts, 0, colours, 0, kit.mesh)
    }

    // ------------------------------------------------------------------
    // The front board (and what lies on its inside)
    // ------------------------------------------------------------------

    private fun board(c: Canvas, kit: MagicKit, art: MagicArt, th: Float, out: Float) {
        val cs = cos(th)
        val sn = sin(th)
        // tail edge (outward +y)
        boardPoint(cs, sn, 0f, B_CH2, B_TB); quadPoint(0, bx, by, bz)
        boardPoint(cs, sn, 1f, B_CH2, B_TB); quadPoint(1, bx, by, bz)
        boardPoint(cs, sn, 0f, B_CH2, 0f); quadPoint(2, bx, by, bz)
        boardPoint(cs, sn, 1f, B_CH2, 0f); quadPoint(3, bx, by, bz)
        leatherFace(c, kit, out, 0f, 1f, 0f)
        // fore edge (outward along the board)
        boardPoint(cs, sn, 1f, -B_CH2, 0f); quadPoint(0, bx, by, bz)
        boardPoint(cs, sn, 1f, B_CH2, 0f); quadPoint(1, bx, by, bz)
        boardPoint(cs, sn, 1f, -B_CH2, B_TB); quadPoint(2, bx, by, bz)
        boardPoint(cs, sn, 1f, B_CH2, B_TB); quadPoint(3, bx, by, bz)
        leatherFace(c, kit, out, cs, 0f, sn)
        // which face shows: the cover outside or the endpaper inside
        boardPoint(cs, sn, 0f, -B_CH2, B_TB); quadPoint(0, bx, by, bz)
        boardPoint(cs, sn, 1f, -B_CH2, B_TB); quadPoint(1, bx, by, bz)
        boardPoint(cs, sn, 0f, B_CH2, B_TB); quadPoint(2, bx, by, bz)
        val outside = cross(0, 1, 2) > 0f
        val a = alpha * out
        if (outside) {
            boardMesh(cs, sn, 1f, B_CH2, B_TB, 0f)
            setNormal(-sn, 0f, cs)
            flatColours(tr, tg, tb, shade(), 1f, 1f, 1f, 0f)
            drawMesh(c, kit, art.cover, B_CS, B_CV, flatV, flatC, a)
        } else {
            boardMesh(cs, sn, 1f, B_CH2, 0f, 0f)
            setNormal(sn, 0f, -cs)
            val k = shade()
            flatColours(tr, tg, tb, k * 0.95f, 1f, 1f, 1f, openK)
            drawMesh(c, kit, art.endpaper, B_CS, B_CV, flatV, flatC, a)
            if (landed > 0) {
                boardMesh(cs, sn, B_PW, B_PH2, -0.004f, -B_CURL * openK)
                flatColours(pr, pg, pb, k * 0.96f, toneR0, toneG0, toneB0, openK)
                drawMesh(c, kit, art.pageBack, B_CS, B_CV, flatV, flatC, a)
            }
        }
    }

    // page tone (warmer paper at night) — set per frame
    private var toneR0 = 1f
    private var toneG0 = 1f
    private var toneB0 = 1f

    // ------------------------------------------------------------------
    // A turning leaf (magic35.draw_leaf)
    // ------------------------------------------------------------------

    private fun leafAngle(p: Float, s: Float, v: Float, t: Float): Float {
        val d = 0.26f * s.pow(1.3f) * (1f - 0.45f * v)
        val q = m35Clamp((p - d) / (1f - 0.26f))
        val a = B_OPEN * m35Ease(q)
        val fl = 7f * sin(PI.toFloat() * p) * s * sin(2f * PI.toFloat() * (1.3f * s - 1.7f * t))
        val rest = pageSlope(s) / DEG * (1f - 2f * m35Ease(p))
        return (a + fl + rest) * DEG
    }

    private fun drawLeaf(c: Canvas, kit: MagicKit, art: MagicArt, p: Float, t: Float, out: Float) {
        val cols = B_NS + 1
        val ds = B_PW / B_NS
        for (j in 0..B_NV) {
            val v = j.toFloat() / B_NV
            val y = -B_PH2 + 2f * B_PH2 * v
            var x = 0f
            var z = B_ZR
            proj(x, y, z)
            leafSX[j * cols] = ox
            leafSY[j * cols] = oy
            leafA[j * cols] = leafAngle(p, 0f, v, t)
            for (i in 1..B_NS) {
                val a = leafAngle(p, (i - 0.5f) / B_NS, v, t)
                x += ds * cos(a)
                z += ds * sin(a)
                proj(x, y, z)
                leafSX[j * cols + i] = ox
                leafSY[j * cols + i] = oy
                leafA[j * cols + i] = leafAngle(p, i.toFloat() / B_NS, v, t)
            }
        }
        // Columns from the spine that show the leaf's back (verso), judged on the middle row.
        val jm = B_NV / 2
        var k = 0
        while (k < B_NS) {
            val i0 = jm * cols + k
            val i1 = jm * cols + k + 1
            val i2 = (jm + 1) * cols + k
            val cr = (leafSX[i1] - leafSX[i0]) * (leafSY[i2] - leafSY[i0]) - (leafSY[i1] - leafSY[i0]) * (leafSX[i2] - leafSX[i0])
            if (cr > 0f) break
            k += 1
        }
        val upK = sin(PI.toFloat() * p)
        for (j in 0..B_NV) {
            for (i in 0..B_NS) {
                val idx = j * cols + i
                val a = leafA[idx]
                setNormal(-sin(a), 0f, cos(a))
                val g = m35Lerp(gutter(i.toFloat() / B_NS), 1f, upK)
                val sh = shade() * g * side(leafSX[idx])
                leafC[idx] = toneInt(pr, pg, pb, sh, toneR0, toneG0, toneB0)
                leafC2[idx] = toneInt(pr, pg, pb, sh * 0.96f, toneR0, toneG0, toneB0)
            }
        }
        val a = alpha * out
        if (k < B_NS) {
            for (j in 0..B_NV) {
                for (i in 0..B_NS) {
                    val src = j * cols + max(i, k)
                    leafV[2 * (j * cols + i)] = leafSX[src]
                    leafV[2 * (j * cols + i) + 1] = leafSY[src]
                }
            }
            drawMesh(c, kit, art.page, B_NS, B_NV, leafV, leafC, a)
        }
        if (k > 0) {
            for (j in 0..B_NV) {
                for (i in 0..B_NS) {
                    val src = j * cols + min(i, k)
                    leafV[2 * (j * cols + i)] = leafSX[src]
                    leafV[2 * (j * cols + i) + 1] = leafSY[src]
                }
            }
            drawMesh(c, kit, art.pageBack, B_NS, B_NV, leafV, leafC2, a)
        }
        // A soft line along the free edge hides the mesh's unsmoothed border.
        kit.line.color = m35Argb(a * 0.35f, 0.55f, 0.47f, 0.38f)
        kit.line.strokeWidth = max(0.8f, bw * 0.006f)
        for (j in 0 until B_NV) {
            val i0 = j * cols + B_NS
            val i1 = (j + 1) * cols + B_NS
            c.drawLine(leafSX[i0], leafSY[i0], leafSX[i1], leafSY[i1], kit.line)
        }
    }

    // ------------------------------------------------------------------
    // The whole book (magic35.draw_book)
    // ------------------------------------------------------------------

    private fun drawBook(c: Canvas, kit: MagicKit, art: MagicArt, t: Float, out: Float) {
        val a = alpha * out
        if (a <= 0.003f) return
        val n = kit.night
        tr = lightR
        tg = lightG
        tb = lightB
        grad = lightGrad
        val warmPage = 0.5f * n
        toneR0 = 1f
        toneG0 = m35Lerp(1f, 0.95f, warmPage)
        toneB0 = m35Lerp(1f, 0.86f, warmPage)
        // The paper takes the room's light; only the magical glow from the pages is bright.
        pr = tr
        pg = tg
        pb = tb
        val th = cover * DEG
        val r = rise
        // 1. contact shadow, a cushion of warm light under the floating book, the room's glow
        // The footprint on the surface (the resting pose, even while the book floats above it).
        val fx0 = -0.03f - openK
        var minX = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        for (corner in 0 until 4) {
            val fx = if (corner % 2 == 0) fx0 else 1.03f
            val fy = if (corner < 2) -0.78f else 0.78f
            surfacePoint(fx, fy)
            if (ox < minX) minX = ox
            if (ox > maxX) maxX = ox
            if (oy < minY) minY = oy
            if (oy > maxY) maxY = oy
        }
        val fcx = (minX + maxX) / 2f
        val fcy = (minY + maxY) / 2f
        val frx = (maxX - minX) / 2f
        val fry = (maxY - minY) / 2f
        val resting = 1f - m35Smooth(r * 3f)
        kit.contactShadow(c, art, fcx, fcy, frx * (1.45f + 0.40f * r), fry * (1.6f + 0.5f * r), a * (0.46f - 0.24f * r))
        kit.contactShadow(c, art, fcx, fcy + fry * 0.05f, frx * 1.06f, fry * 1.12f, a * 0.70f * resting)
        kit.glow(c, art, ax, ay - bw * 0.05f, bw * 1.1f, bw * 0.55f, 1.0f, 0.78f, 0.45f, a * 0.32f * r)
        proj(0f, 0f, B_ZR)
        kit.glow(c, art, ox, oy, bw * 2.8f, bw * 2.3f, 1.0f, 0.78f, 0.46f, a * glowK * (0.16f + 0.36f * n))
        val leftFirst = cover >= 90f
        if (leftFirst) board(c, kit, art, th, out)
        // 2. the right half: back board edges, spine, page block
        quadPoint(0, 0f, B_CH2, B_TB)
        quadPoint(1, 1f, B_CH2, B_TB)
        quadPoint(2, 0f, B_CH2, 0f)
        quadPoint(3, 1f, B_CH2, 0f)
        leatherFace(c, kit, out, 0f, 1f, 0f)
        quadPoint(0, 1f, -B_CH2, 0f)
        quadPoint(1, 1f, B_CH2, 0f)
        quadPoint(2, 1f, -B_CH2, B_TB)
        quadPoint(3, 1f, B_CH2, B_TB)
        leatherFace(c, kit, out, 1f, 0f, 0f)
        if (cover < 90f) {
            quadPoint(0, -0.012f, -B_CH2, 0f)
            quadPoint(1, -0.012f, -B_CH2, B_ZR + B_TB)
            quadPoint(2, -0.012f, B_CH2, 0f)
            if (cross(0, 1, 2) > 0f) {
                var idx = 0
                for (j in 0..B_CV) {
                    val y = -B_CH2 + 2f * B_CH2 * j / B_CV
                    for (i in 0..2) {
                        val u = i / 2f
                        proj(-0.012f - 0.02f * sin(PI.toFloat() * u), y, (B_ZR + B_TB) * (1f - u))
                        spineV[idx] = ox
                        spineV[idx + 1] = oy
                        idx += 2
                    }
                }
                setNormal(-1f, 0f, 0f)
                val col = toneInt(tr, tg, tb, shade() * 0.95f * side(spineV[0]), 1f, 1f, 1f)
                for (i in 0 until 3 * (B_CV + 1)) spineC[i] = col
                drawMesh(c, kit, art.spine, 2, B_CV, spineV, spineC, a)
            }
        }
        quadPoint(0, 0f, B_PH2, B_TB)
        quadPoint(1, 0f, B_PH2, B_ZR)
        quadPoint(2, B_PW, B_PH2, B_TB)
        quadPoint(3, B_PW, B_PH2, B_ZR)
        paperFace(c, kit, out, 0f, 1f, 0f, false)
        quadPoint(0, B_PW, -B_PH2, B_TB)
        quadPoint(1, B_PW, B_PH2, B_TB)
        quadPoint(2, B_PW, -B_PH2, B_ZR)
        quadPoint(3, B_PW, B_PH2, B_ZR)
        paperFace(c, kit, out, 1f, 0f, 0f, true)
        if (cover > 0.5f || leafN > 0) {
            boardMesh(1f, 0f, B_PW, B_PH2, 0f, B_CURL * openK)
            setNormal(0f, 0f, 1f)
            val dim = 1f - 0.06f * leafN
            flatColours(pr, pg, pb, shade() * dim, toneR0, toneG0, toneB0, openK)
            drawMesh(c, kit, art.page, B_CS, B_CV, flatV, flatC, a)
        }
        if (!leftFirst) board(c, kit, art, th, out)
        // 3. turning leaves, the furthest from upright first
        for (i in 0 until leafN) order[i] = leaves[i]
        for (i in 0 until leafN) {
            var best = i
            for (j in i + 1 until leafN) {
                if (abs(order[j] * B_OPEN - 90f) > abs(order[best] * B_OPEN - 90f)) best = j
            }
            val tmp = order[i]
            order[i] = order[best]
            order[best] = tmp
            drawLeaf(c, kit, art, order[i], t, out)
        }
        // 4. the open pages give off a little warm light
        proj(0f, -0.1f, B_ZR + 0.25f)
        kit.glow(c, art, ox, oy, bw * 1.2f, bw * 0.9f, 1.0f, 0.82f, 0.50f, a * glowK * (0.16f + 0.30f * n))
    }

    /** A few motes of golden dust lift off the cover as the book appears. */
    private fun drawShimmer(c: Canvas, kit: MagicKit, art: MagicArt, t: Float, out: Float) {
        for (i in 0 until 14) {
            val h1 = m35Hash(i + 0.13f)
            val h2 = m35Hash(i + 0.57f)
            val h3 = m35Hash(i + 0.91f)
            val t0 = 0.2f + 1.6f * h1
            val u = (t - t0) / 2.2f
            if (u <= 0f || u >= 1f) continue
            proj(0.1f + 0.8f * h2, -0.6f + 1.2f * h3, B_ZR + B_TB)
            val x = ox + bw * 0.08f * sin(3f * u + i)
            val y = oy - bw * 0.55f * u
            val tw = sin(t * 7f + i * 2.1f)
            val a = sin(PI.toFloat() * u) * alpha * out * (0.5f + 0.5f * tw * tw)
            kit.glow(c, art, x, y, bw * 0.035f, bw * 0.035f, 1.0f, 0.86f, 0.55f, a * 0.9f)
        }
    }

    // ------------------------------------------------------------------
    // Floating letters (magic35.letter_layout / ribbon_at / draw_letters)
    // ------------------------------------------------------------------

    /** Spaces the letters by their real advances along the ribbon and gives each a slot on the right page. */
    private fun layout(art: MagicArt) {
        laidOutFor = art
        val n = letters.size
        var x = 0f
        var li = 0
        for (ch in phrase) {
            if (ch == ' ') {
                x += L_GAP
                continue
            }
            if (li >= n) break
            val g = glyphOf[li]
            val adv = (if (g >= 0 && g < art.glyphAdv.size) art.glyphAdv[g] else 0.6f) * L_ADV
            centres[li] = x + adv / 2f
            x += adv
            li += 1
        }
        ribbonW = x
        // Two text lines on the page, broken at the word gap nearest the middle.
        var brk = n
        var best = 1e9f
        var k = 0
        for (ch in phrase) {
            if (ch == ' ') {
                val d = abs(k - n / 2f)
                if (d < best) {
                    best = d
                    brk = k
                }
            } else {
                k += 1
            }
        }
        // The ribbon holds at most 40 letters; a break counted past them would index beyond the layout.
        if (brk > n) brk = n
        for (i in 0 until n) {
            val line = if (i < brk) 0 else 1
            val lo = if (line == 0) 0 else brk
            val hi = if (line == 0) brk else n
            if (hi <= lo) {
                slotU[i] = 0.5f
                slotV[i] = 0.30f
                continue
            }
            val s0 = centres[lo] - 0.4f
            val s1 = centres[hi - 1] + 0.4f
            val span = max(1e-3f, s1 - s0)
            slotU[i] = 0.16f + 0.68f * (centres[i] - s0) / span * min(1f, span / 7f)
            slotV[i] = 0.30f + 0.12f * line
        }
    }

    private fun ribbonY(cy: Float, wp: Float, f: Float, dd: Float, t: Float): Float {
        val q = 2f * dd / max(1f, wp)
        return cy + 0.07f * wp * q * q + 0.45f * f * sin(2f * PI.toFloat() * (dd / max(1f, wp)) - 1.2f * t)
    }

    /** Where the letter at ribbon position [sc] hangs (rbX, rbY, rbDep, rbSx, rbRot). */
    private fun ribbonAt(cx: Float, cy: Float, f: Float, sc: Float, t: Float) {
        val yaw = 0.40f * sin(0.5f * (t - 7f))
        val c0 = cos(yaw)
        val wp = ribbonW * f
        val d = (sc - ribbonW / 2f) * f
        val xc = cx + 0.05f * wp * sin(0.33f * t)
        rbX = xc + d * c0
        rbY = ribbonY(cy, wp, f, d, t)
        val slope = (ribbonY(cy, wp, f, d + 1f, t) - ribbonY(cy, wp, f, d - 1f, t)) / (2f * max(0.2f, c0))
        rbDep = (2f * d / max(1f, wp)) * sin(yaw)
        rbSx = c0
        rbRot = atan(slope) / DEG * 0.6f
    }

    private fun drawLetters(c: Canvas, kit: MagicKit, art: MagicArt, fit: MagicFit, sw: FloatArray, t: Float, out: Float, deep: Float) {
        val n = letters.size
        if (n == 0) return
        if (laidOutFor !== art) layout(art)
        val cx = fit.x(sw[0])
        val cy = fit.y(sw[1])
        val f = bw * L_F
        var count = 0
        for (i in 0 until n) {
            val tin = L_IN0 + L_IN_STEP * i
            val tout = L_OUT0 + L_OUT_STEP * i
            if (t < tin || t > tout + L_OUT_T + 0.7f) continue
            proj(slotU[i] * B_PW, -B_PH2 + 2f * B_PH2 * slotV[i], B_ZR + 0.01f)
            val px = ox
            val py = oy
            ribbonAt(cx, cy, f, centres[i], t)
            val dd = max(bw * 0.6f, py - rbY)
            val ui = m35Clamp((t - tin) / L_IN_T)
            val uo = m35Clamp((t - tout) / L_OUT_T)
            val e: Float
            val k: Float
            var al: Float
            val p0x: Float
            val p0y: Float
            val p1x: Float
            val p1y: Float
            val p2x: Float
            val p2y: Float
            val p3x: Float
            val p3y: Float
            if (uo <= 0f) {
                e = m35Ease(ui)
                p0x = px; p0y = py
                p1x = px; p1y = py - 0.55f * dd
                p2x = rbX; p2y = rbY + 0.5f * dd
                p3x = rbX; p3y = rbY
                k = e
                al = m35Smooth(ui / 0.15f)
            } else {
                e = m35Ease(uo)
                p0x = rbX; p0y = rbY
                p1x = rbX; p1y = rbY + 0.5f * dd
                p2x = px; p2y = py - 0.55f * dd
                p3x = px; p3y = py
                k = 1f - e
                al = 1f - m35Smooth((uo - 0.82f) / 0.18f)
            }
            val ie = 1f - e
            val b0 = ie * ie * ie
            val b1 = 3f * ie * ie * e
            val b2 = 3f * ie * e * e
            val b3 = e * e * e
            val x = b0 * p0x + b1 * p1x + b2 * p2x + b3 * p3x
            val y = b0 * p0y + b1 * p1y + b2 * p2y + b3 * p3y
            val dep = rbDep * k
            val size = m35Lerp(bw * L_F_PAGE, f, m35Smooth(k)) * (1f + 0.10f * dep)
            al *= alpha * out * (0.88f + 0.12f * dep)
            if (uo >= 0.8f) {
                val land = (uo - 0.8f) / 0.2f
                kit.glow(c, art, px, py, bw * 0.10f, bw * 0.06f, 1.0f, 0.85f, 0.5f, alpha * out * 0.6f * sin(PI.toFloat() * m35Clamp(land)))
            }
            if ((ui > 0f && ui < 1f && uo <= 0f) || (uo > 0f && uo < 1f)) {
                kit.glow(c, art, x, y, size * 0.9f, size * 0.9f, 1.0f, 0.82f, 0.48f, al * 0.22f)
            }
            itDep[count] = dep
            itX[count] = x
            itY[count] = y
            itS[count] = size
            itSx[count] = m35Lerp(1f, rbSx, k)
            itRot[count] = rbRot * k
            itA[count] = al
            itG[count] = glyphOf[i]
            itOrder[count] = count
            count += 1
        }
        // back of the ribbon first
        for (i in 1 until count) {
            val key = itOrder[i]
            var j = i - 1
            while (j >= 0 && itDep[itOrder[j]] > itDep[key]) {
                itOrder[j + 1] = itOrder[j]
                j -= 1
            }
            itOrder[j + 1] = key
        }
        val half = art.glyphCell * 1.5f / 2f
        val inkR = m35Lerp(1f, 0.72f, deep)
        val inkG = 0.88f * m35Lerp(1f, 0.50f, deep)
        val inkB = 0.58f * m35Lerp(1f, 0.30f, deep)
        for (o in 0 until count) {
            val i = itOrder[o]
            val gi = itG[i]
            if (gi < 0 || gi >= art.glyphInk.size) continue
            val al = itA[i]
            if (al <= 0.003f) continue
            val kk = itS[i] / art.glyphCell
            val m = kit.matrix
            m.reset()
            m.setTranslate(-half, -half)
            m.postScale(kk * itSx[i], kk)
            m.postRotate(itRot[i])
            m.postTranslate(itX[i], itY[i])
            kit.spriteScreen.color = m35Argb(al * 0.9f * (1f - 0.35f * deep), 1.0f, 0.78f, 0.40f)
            c.drawBitmap(art.glyphGlow[gi], m, kit.spriteScreen)
            kit.sprite.color = m35Argb(al, inkR, inkG, inkB)
            c.drawBitmap(art.glyphInk[gi], m, kit.sprite)
        }
    }

    fun draw(
        c: Canvas, kit: MagicKit, art: MagicArt, fit: MagicFit, a: FloatArray, sw: FloatArray, kind: Int, t: Float, out: Float,
        letterDeep: Float
    ) {
        if (a.size < 5 || sw.size < 2) return
        state(kind, t)
        pose(fit, a, t)
        drawBook(c, kit, art, t, out)
        if (t < 3f) drawShimmer(c, kit, art, t, out)
        if (kind == MAGIC_LETTERS) drawLetters(c, kit, art, fit, sw, t, out, letterDeep)
    }
}
