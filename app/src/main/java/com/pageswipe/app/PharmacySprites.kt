package com.pageswipe.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------------------------------------------
// v3.2.0: the Pharmacy's hand-painted sprites (res/drawable-nodpi/lw_*.webp). Each is decoded once, off the main
// thread, into a small process-wide cache, and drawn with DrawScope.drawImage from precomputed rects. A few pieces
// (the luggage tag, the parchment card, the brass plaque) are drawn "sliced": their corners, loop and screws keep
// their painted proportions while the plain middle stretches to fit the text.
// ---------------------------------------------------------------------------------------------------------------

internal object PharmSprites {
    private val cache: LruCache<Int, ImageBitmap> = object : LruCache<Int, ImageBitmap>(cacheBudget()) {
        override fun sizeOf(key: Int, value: ImageBitmap): Int = value.width * value.height * 4
    }

    private fun cacheBudget(): Int {
        val max = java.lang.Runtime.getRuntime().maxMemory()
        // v3.4.0: the home is a lazy list and recomposes bays as they scroll back in; the floor keeps the shelf
        // backdrops and every bottle resident so nothing is decoded again mid-scroll.
        return (max / 8L).coerceIn(20L * 1024L * 1024L, 40L * 1024L * 1024L).toInt()
    }

    // One lock per sprite, so many bottles / bays asking for the same sprite at once decode it only once.
    private val locks = ConcurrentHashMap<Int, Any>()

    fun cached(res: Int): ImageBitmap? = cache.get(res)

    /** Decodes [res] at full size (ARGB_8888). Blocking: call from Dispatchers.IO. */
    fun load(context: Context, res: Int): ImageBitmap? {
        val hit = cache.get(res)
        if (hit != null) return hit
        val lock: Any = locks.getOrPut(res) { Any() }
        synchronized(lock) {
            val again = cache.get(res)
            if (again != null) return again
            val decoded: Bitmap? = try {
                val opts = BitmapFactory.Options()
                opts.inScaled = false
                opts.inPreferredConfig = Bitmap.Config.ARGB_8888
                BitmapFactory.decodeResource(context.resources, res, opts)
            } catch (_: Throwable) {
                null
            }
            val bitmap: Bitmap = decoded ?: return null
            bitmap.prepareToDraw()
            val image = bitmap.asImageBitmap()
            cache.put(res, image)
            return image
        }
    }
}

/** The sprite [res], decoded off the main thread (null until ready). Nothing is decoded while [enabled] is false. */
@Composable
internal fun rememberPharmSprite(res: Int, enabled: Boolean = true): ImageBitmap? {
    val context = LocalContext.current.applicationContext
    val state = remember(res) { mutableStateOf(PharmSprites.cached(res)) }
    LaunchedEffect(res, enabled) {
        if (enabled && state.value == null) {
            val image: ImageBitmap? = withContext(Dispatchers.IO) { PharmSprites.load(context, res) }
            if (image != null) state.value = image
        }
    }
    return state.value
}

/** Source and destination rects of a sliced sprite, made once per size. */
internal class PharmSlices(
    val srcOffsets: Array<IntOffset>,
    val srcSizes: Array<IntSize>,
    val dstOffsets: Array<IntOffset>,
    val dstSizes: Array<IntSize>,
)

/**
 * Cuts a sprite along source boundaries [sx] / [sy] (pixels, first 0, last the sprite's width / height) and maps
 * each piece onto the destination boundaries [dx] / [dy] (pixels, same counts), shifted by [ox], [oy].
 */
internal fun pharmSlices(sx: IntArray, sy: IntArray, dx: FloatArray, dy: FloatArray, ox: Float = 0f, oy: Float = 0f): PharmSlices {
    val so = ArrayList<IntOffset>()
    val ss = ArrayList<IntSize>()
    val dof = ArrayList<IntOffset>()
    val ds = ArrayList<IntSize>()
    val cols = minOf(sx.size, dx.size) - 1
    val rows = minOf(sy.size, dy.size) - 1
    for (r in 0 until rows) {
        val top = (oy + dy[r]).roundToInt()
        val bottom = (oy + dy[r + 1]).roundToInt()
        val sh = sy[r + 1] - sy[r]
        if (sh <= 0 || bottom - top <= 0) continue
        for (c in 0 until cols) {
            val left = (ox + dx[c]).roundToInt()
            val right = (ox + dx[c + 1]).roundToInt()
            val sw = sx[c + 1] - sx[c]
            if (sw <= 0 || right - left <= 0) continue
            so.add(IntOffset(sx[c], sy[r]))
            ss.add(IntSize(sw, sh))
            dof.add(IntOffset(left, top))
            ds.add(IntSize(right - left, bottom - top))
        }
    }
    return PharmSlices(so.toTypedArray(), ss.toTypedArray(), dof.toTypedArray(), ds.toTypedArray())
}

internal fun DrawScope.drawPharmSlices(image: ImageBitmap, slices: PharmSlices, alpha: Float = 1f) {
    if (alpha <= 0.003f) return
    for (i in slices.srcOffsets.indices) {
        drawImage(
            image = image,
            srcOffset = slices.srcOffsets[i],
            srcSize = slices.srcSizes[i],
            dstOffset = slices.dstOffsets[i],
            dstSize = slices.dstSizes[i],
            alpha = alpha,
            filterQuality = FilterQuality.Medium
        )
    }
}

/** Cumulative boundaries from piece lengths (pixels): [0, a, a+b, ...]. */
internal fun pharmEdges(vararg lengths: Float): FloatArray {
    val out = FloatArray(lengths.size + 1)
    var acc = 0f
    for (i in lengths.indices) {
        acc += lengths[i]
        out[i + 1] = acc
    }
    return out
}
