package com.pageswipe.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------------------------------------------
// v3.3.0: the garden's hand-painted art (res/drawable-nodpi/lw_g_*.webp). Sprites are decoded once, off the main
// thread, through PharmSprites' cache; the big hillside plates are decoded RGB_565 on demand and never cached (the
// scene keeps only the current plate, plus the next one while it cross-fades). Code only places, turns, scales,
// fades and tints the paintings; the one thing it makes itself is a soft round glow for lantern and firefly light.
// ---------------------------------------------------------------------------------------------------------------

private val FLOWER_RES = intArrayOf(
    R.drawable.lw_g_flower_01, R.drawable.lw_g_flower_02, R.drawable.lw_g_flower_03, R.drawable.lw_g_flower_04,
    R.drawable.lw_g_flower_05, R.drawable.lw_g_flower_06, R.drawable.lw_g_flower_07, R.drawable.lw_g_flower_08,
    R.drawable.lw_g_flower_09, R.drawable.lw_g_flower_10, R.drawable.lw_g_flower_11, R.drawable.lw_g_flower_12,
)

private val PRESSED_RES = intArrayOf(
    R.drawable.lw_g_pressed_01, R.drawable.lw_g_pressed_02, R.drawable.lw_g_pressed_03, R.drawable.lw_g_pressed_04,
    R.drawable.lw_g_pressed_05, R.drawable.lw_g_pressed_06, R.drawable.lw_g_pressed_07, R.drawable.lw_g_pressed_08,
    R.drawable.lw_g_pressed_09, R.drawable.lw_g_pressed_10, R.drawable.lw_g_pressed_11, R.drawable.lw_g_pressed_12,
)

private val STONE_RES = intArrayOf(
    R.drawable.lw_g_stone_1, R.drawable.lw_g_stone_2, R.drawable.lw_g_stone_3, R.drawable.lw_g_stone_4, R.drawable.lw_g_stone_5,
)

private val TUFT_RES = intArrayOf(
    R.drawable.lw_g_tuft_1, R.drawable.lw_g_tuft_2, R.drawable.lw_g_tuft_3, R.drawable.lw_g_tuft_4, R.drawable.lw_g_tuft_5,
    R.drawable.lw_g_tuft_6,
)

internal fun gardenPressedRes(kind: Int): Int = PRESSED_RES[kind.coerceIn(0, PRESSED_RES.size - 1)]

/** Where each painted flower's stem meets the ground (fraction of the sprite's width; the base sits at 98.5 %). */
internal val FLOWER_BASE_X = floatArrayOf(0.544f, 0.609f, 0.506f, 0.696f, 0.482f, 0.414f, 0.510f, 0.658f, 0.453f, 0.551f, 0.469f, 0.481f)
internal const val FLOWER_BASE_Y = 0.985f

/** Centre of each flower's head, as a fraction of its height from the top. */
internal val FLOWER_HEAD_Y = floatArrayOf(0.13f, 0.12f, 0.22f, 0.12f, 0.14f, 0.16f, 0.12f, 0.13f, 0.25f, 0.11f, 0.12f, 0.28f)

/** Where the head ends and the stem begins (fraction from the top): the planting bloom scales the part above. */
internal val FLOWER_HEAD_CUT = floatArrayOf(0.30f, 0.30f, 0.50f, 0.27f, 0.33f, 0.38f, 0.30f, 0.30f, 0.55f, 0.27f, 0.30f, 0.60f)

/** Flowers and milestones: everything the home card's still view needs. */
internal class GardenStaticArt(
    val flowers: Array<ImageBitmap>,
    val stones: Array<ImageBitmap>,
    val lantern: ImageBitmap,
    val tree: ImageBitmap,
    val bench: ImageBitmap,
    val birdbath: ImageBitmap,
    /** Grass tufts drawn in front of each stem, so the flowers grow IN the meadow. */
    val tufts: Array<ImageBitmap>,
    /** A soft dark round shade, squashed into an ellipse under each stem base. */
    val shade: ImageBitmap,
)

/** The living part: visitors, the watering can, drops, petals, leaves, sparkles and the soft glow. */
internal class GardenLifeArt(
    val butterflies: Array<ImageBitmap>,
    val sparrow: ImageBitmap,
    val sparrowFly: ImageBitmap,
    val bunnySit: ImageBitmap,
    val bunnySleep: ImageBitmap,
    val can: ImageBitmap,
    val drop: ImageBitmap,
    val petal: ImageBitmap,
    val leaf: ImageBitmap,
    val sparkle: ImageBitmap,
    val glow: ImageBitmap,
    /** A soft amber round wash: lantern light laid over the grass before the additive glow. */
    val amber: ImageBitmap,
)

internal object GardenArt {
    @Volatile
    private var staticArt: GardenStaticArt? = null

    /** The flowers and milestones, if they were loaded before (the home card draws them at once). */
    fun cachedStatic(): GardenStaticArt? = staticArt

    /** Blocking: call from Dispatchers.IO. Null if anything failed to decode. */
    fun loadStatic(context: Context): GardenStaticArt? {
        val hit = staticArt
        if (hit != null) return hit
        val flowers = arrayOfNulls<ImageBitmap>(FLOWER_RES.size)
        for (i in FLOWER_RES.indices) flowers[i] = PharmSprites.load(context, FLOWER_RES[i]) ?: return null
        val stones = arrayOfNulls<ImageBitmap>(STONE_RES.size)
        for (i in STONE_RES.indices) stones[i] = PharmSprites.load(context, STONE_RES[i]) ?: return null
        val lantern = PharmSprites.load(context, R.drawable.lw_g_lantern) ?: return null
        val tree = PharmSprites.load(context, R.drawable.lw_g_tree) ?: return null
        val bench = PharmSprites.load(context, R.drawable.lw_g_bench) ?: return null
        val birdbath = PharmSprites.load(context, R.drawable.lw_g_birdbath) ?: return null
        val tufts = arrayOfNulls<ImageBitmap>(TUFT_RES.size)
        for (i in TUFT_RES.indices) tufts[i] = PharmSprites.load(context, TUFT_RES[i]) ?: return null
        val shade = makeRadial(
            64,
            intArrayOf(
                android.graphics.Color.argb(255, 10, 14, 6),
                android.graphics.Color.argb(140, 10, 14, 6),
                android.graphics.Color.argb(0, 10, 14, 6)
            ),
            floatArrayOf(0f, 0.5f, 1f)
        ) ?: return null
        val out = GardenStaticArt(
            flowers = Array(flowers.size) { flowers[it]!! },
            stones = Array(stones.size) { stones[it]!! },
            lantern = lantern,
            tree = tree,
            bench = bench,
            birdbath = birdbath,
            tufts = Array(tufts.size) { tufts[it]!! },
            shade = shade
        )
        staticArt = out
        return out
    }

    /** Blocking: call from Dispatchers.IO. */
    fun loadLife(context: Context): GardenLifeArt? {
        val b1 = PharmSprites.load(context, R.drawable.lw_g_butterfly_1) ?: return null
        val b2 = PharmSprites.load(context, R.drawable.lw_g_butterfly_2) ?: return null
        val sparrow = PharmSprites.load(context, R.drawable.lw_g_sparrow) ?: return null
        val sparrowFly = PharmSprites.load(context, R.drawable.lw_g_sparrow_fly) ?: return null
        val bunnySit = PharmSprites.load(context, R.drawable.lw_g_bunny_sit) ?: return null
        val bunnySleep = PharmSprites.load(context, R.drawable.lw_g_bunny_sleep) ?: return null
        val can = PharmSprites.load(context, R.drawable.lw_g_can) ?: return null
        val drop = PharmSprites.load(context, R.drawable.lw_g_drop) ?: return null
        val petal = PharmSprites.load(context, R.drawable.lw_g_petal) ?: return null
        val leaf = PharmSprites.load(context, R.drawable.lw_g_leaf) ?: return null
        val sparkle = PharmSprites.load(context, R.drawable.lw_star_3) ?: return null
        val glow = makeRadial(
            128,
            intArrayOf(
                android.graphics.Color.argb(255, 255, 228, 160),
                android.graphics.Color.argb(170, 255, 196, 100),
                android.graphics.Color.argb(60, 255, 170, 70),
                android.graphics.Color.argb(0, 255, 150, 50)
            ),
            floatArrayOf(0f, 0.22f, 0.55f, 1f)
        ) ?: return null
        val amber = makeRadial(
            128,
            intArrayOf(
                android.graphics.Color.argb(255, 156, 98, 34),
                android.graphics.Color.argb(150, 150, 92, 30),
                android.graphics.Color.argb(0, 140, 85, 25)
            ),
            floatArrayOf(0f, 0.45f, 1f)
        ) ?: return null
        return GardenLifeArt(
            butterflies = arrayOf(b1, b2),
            sparrow = sparrow,
            sparrowFly = sparrowFly,
            bunnySit = bunnySit,
            bunnySleep = bunnySleep,
            can = can,
            drop = drop,
            petal = petal,
            leaf = leaf,
            sparkle = sparkle,
            glow = glow,
            amber = amber
        )
    }

    fun plateRes(band: Int): Int = when (band) {
        GardenMath.BAND_MORNING -> R.drawable.lw_g_plate_morning
        GardenMath.BAND_MIDDAY -> R.drawable.lw_g_plate_midday
        GardenMath.BAND_GOLDEN -> R.drawable.lw_g_plate_golden
        else -> R.drawable.lw_g_plate_night
    }

    /** Decodes a hillside plate (opaque, RGB_565). [sample] 1 = full 1536x1024, 2 = half. Blocking: Dispatchers.IO. */
    fun decodePlate(context: Context, band: Int, sample: Int): ImageBitmap? = try {
        val opts = BitmapFactory.Options()
        opts.inScaled = false
        opts.inPreferredConfig = Bitmap.Config.RGB_565
        opts.inSampleSize = sample.coerceAtLeast(1)
        val bmp: Bitmap? = BitmapFactory.decodeResource(context.resources, plateRes(band), opts)
        if (bmp == null) {
            null
        } else {
            bmp.prepareToDraw()
            bmp.asImageBitmap()
        }
    } catch (_: Throwable) {
        null
    }

    @Volatile
    private var cardPlate: ImageBitmap? = null

    @Volatile
    private var cardPlateBand = -1

    /** The home card's plate for [band], if it was decoded before (kept so the card never flashes). */
    fun cachedCardPlate(band: Int): ImageBitmap? = if (cardPlateBand == band) cardPlate else null

    /**
     * The home card's plate (only the latest band is kept). Full size (RGB_565, ~3 MB): the card shows a close crop
     * of the heart of the garden, which a half-size plate would blur. Blocking: Dispatchers.IO.
     */
    fun cardPlate(context: Context, band: Int): ImageBitmap? {
        val hit = cachedCardPlate(band)
        if (hit != null) return hit
        val img = decodePlate(context, band, 1) ?: return null
        cardPlateBand = -1
        cardPlate = img
        cardPlateBand = band
        return img
    }

    /**
     * A soft round light or shade: a radial gradient of [colors] at [stops], [size] px square. Used for the lantern
     * and firefly glow (drawn additively), the amber lantern wash and the stem shade (drawn normally).
     */
    private fun makeRadial(size: Int, colors: IntArray, stops: FloatArray): ImageBitmap? = try {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        val c = size / 2f
        paint.shader = RadialGradient(c, c, c, colors, stops, Shader.TileMode.CLAMP)
        canvas.drawCircle(c, c, c, paint)
        bmp.prepareToDraw()
        bmp.asImageBitmap()
    } catch (_: Throwable) {
        null
    }
}

/**
 * Night light for a painted sprite (built once per step, never per frame). [moon] 0 … 1: moonlight, darker, a
 * little desaturated and blue (concept 2: nothing outside the lantern's pool keeps its daylight colour). [warm]
 * 0 … 1 then blends that toward the lantern's warm gold at full colour (inside the pool).
 */
internal fun gardenNightFilter(moon: Float, warm: Float): ColorFilter {
    val sat = 1f - 0.45f * moon * (1f - warm)
    val mr = 1f + (0.50f - 1f) * moon
    val mg = 1f + (0.56f - 1f) * moon
    val mb = 1f + (0.80f - 1f) * moon
    val r = mr + (1f - mr) * warm
    val g = mg + (0.80f - mg) * warm
    val b = mb + (0.52f - mb) * warm
    val lr = 0.2126f * (1f - sat)
    val lg = 0.7152f * (1f - sat)
    val lb = 0.0722f * (1f - sat)
    val m = floatArrayOf(
        (lr + sat) * r, lg * r, lb * r, 0f, 0f,
        lr * g, (lg + sat) * g, lb * g, 0f, 0f,
        lr * b, lg * b, (lb + sat) * b, 0f, 0f,
        0f, 0f, 0f, 1f, 0f
    )
    return ColorFilter.colorMatrix(ColorMatrix(m))
}

/** By day the stepping stones take a gentle tint of the light, so they sit in the painting. */
internal fun gardenStoneDayFilter(band: Int): ColorFilter = when (band) {
    GardenMath.BAND_MORNING -> ColorFilter.lighting(Color(0.90f, 0.95f, 0.86f), Color.Black)
    GardenMath.BAND_MIDDAY -> ColorFilter.lighting(Color(0.92f, 0.97f, 0.80f), Color.Black)
    else -> ColorFilter.lighting(Color(1f, 0.95f, 0.84f), Color.Black)
}

/**
 * Draws [img] [h] px tall so that its point ([ax], [ay]) (fractions of the sprite) lands on ([x], [y]), turned
 * [rot] degrees and scaled ([sx], [sy]) about that point, mirrored when [flip]. No allocation.
 */
internal fun DrawScope.drawGardenSprite(
    img: ImageBitmap,
    x: Float,
    y: Float,
    h: Float,
    ax: Float,
    ay: Float,
    rot: Float,
    flip: Boolean,
    sx: Float,
    sy: Float,
    alpha: Float,
    filter: ColorFilter?,
    blend: BlendMode = BlendMode.SrcOver,
) {
    if (alpha <= 0.004f || h < 0.5f) return
    val w = h * img.width.toFloat() / img.height.toFloat()
    val left = (x - w * ax).roundToInt()
    val top = (y - h * ay).roundToInt()
    val dw = w.roundToInt().coerceAtLeast(1)
    val dh = h.roundToInt().coerceAtLeast(1)
    val a = if (alpha > 1f) 1f else alpha
    if (rot == 0f && !flip && sx == 1f && sy == 1f) {
        drawImage(
            image = img,
            srcOffset = IntOffset.Zero,
            srcSize = IntSize(img.width, img.height),
            dstOffset = IntOffset(left, top),
            dstSize = IntSize(dw, dh),
            alpha = a,
            colorFilter = filter,
            blendMode = blend,
            filterQuality = FilterQuality.Medium
        )
    } else {
        withTransform({
            rotate(rot, Offset(x, y))
            scale(if (flip) -sx else sx, sy, Offset(x, y))
        }) {
            drawImage(
                image = img,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(img.width, img.height),
                dstOffset = IntOffset(left, top),
                dstSize = IntSize(dw, dh),
                alpha = a,
                colorFilter = filter,
                blendMode = blend,
                filterQuality = FilterQuality.Medium
            )
        }
    }
}

/** A soft glow of radius [r] at ([x], [y]), added to what is below. */
internal fun DrawScope.drawGardenGlow(glow: ImageBitmap, x: Float, y: Float, r: Float, alpha: Float) {
    if (alpha <= 0.004f || r < 0.5f) return
    val d = (2f * r).roundToInt().coerceAtLeast(1)
    drawImage(
        image = glow,
        srcOffset = IntOffset.Zero,
        srcSize = IntSize(glow.width, glow.height),
        dstOffset = IntOffset((x - r).roundToInt(), (y - r).roundToInt()),
        dstSize = IntSize(d, d),
        alpha = if (alpha > 1f) 1f else alpha,
        blendMode = BlendMode.Plus,
        filterQuality = FilterQuality.Low
    )
}

/** A soft ellipse of [img] (radii [rx], [ry]) centred on ([x], [y]); added when [add], else laid over normally. */
internal fun DrawScope.drawGardenEllipse(img: ImageBitmap, x: Float, y: Float, rx: Float, ry: Float, alpha: Float, add: Boolean) {
    if (alpha <= 0.004f || rx < 0.5f || ry < 0.5f) return
    drawImage(
        image = img,
        srcOffset = IntOffset.Zero,
        srcSize = IntSize(img.width, img.height),
        dstOffset = IntOffset((x - rx).roundToInt(), (y - ry).roundToInt()),
        dstSize = IntSize((2f * rx).roundToInt().coerceAtLeast(1), (2f * ry).roundToInt().coerceAtLeast(1)),
        alpha = if (alpha > 1f) 1f else alpha,
        blendMode = if (add) BlendMode.Plus else BlendMode.SrcOver,
        filterQuality = FilterQuality.Low
    )
}
