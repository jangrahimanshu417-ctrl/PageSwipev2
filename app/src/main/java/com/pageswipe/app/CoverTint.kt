package com.pageswipe.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// ---------------------------------------------------------------------------
// Cover-tinted details: a soft dominant colour from the real cover photo.
// No new dependencies: coil (already used for covers) + a 24x24 downsample.
// ---------------------------------------------------------------------------

private const val COVER_TINT_NONE: Int = 0x00000000

private object CoverTintCache {
    private val map = object : LinkedHashMap<String, Int>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Int>?): Boolean = size > 160
    }

    fun get(key: String): Int? = synchronized(map) { map[key] }

    fun put(key: String, value: Int) {
        synchronized(map) { map[key] = value }
    }
}

/** Saturation-weighted average colour of a bitmap, or null when the cover is essentially grey. */
private fun dominantCoverColor(source: Bitmap): Int? {
    val soft = if (source.config == Bitmap.Config.HARDWARE) {
        source.copy(Bitmap.Config.ARGB_8888, false) ?: return null
    } else {
        source
    }
    val small = Bitmap.createScaledBitmap(soft, 24, 24, true)
    val pixels = IntArray(24 * 24)
    small.getPixels(pixels, 0, 24, 0, 0, 24, 24)
    if (small !== soft && small !== source) small.recycle()
    if (soft !== source) soft.recycle()

    val hsv = FloatArray(3)
    var wSum = 0.0
    var rSum = 0.0
    var gSum = 0.0
    var bSum = 0.0
    for (px in pixels) {
        val a = (px ushr 24) and 0xFF
        if (a < 128) continue
        val r = (px shr 16) and 0xFF
        val g = (px shr 8) and 0xFF
        val b = px and 0xFF
        android.graphics.Color.RGBToHSV(r, g, b, hsv)
        val s = hsv[1]
        val v = hsv[2]
        if (v < 0.12f) continue
        if (s < 0.10f && v > 0.90f) continue
        val w = (s * s * (0.35f + v)).toDouble() + 0.002
        wSum += w
        rSum += r * w
        gSum += g * w
        bSum += b * w
    }
    if (wSum < 0.5) return null
    val r = (rSum / wSum).toInt().coerceIn(0, 255)
    val g = (gSum / wSum).toInt().coerceIn(0, 255)
    val b = (bSum / wSum).toInt().coerceIn(0, 255)
    return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
}

/** The cover's tint, [COVER_TINT_NONE] for a grey cover, or null when the cover could not be loaded (not cached). */
private suspend fun loadCoverTint(context: Context, url: String): Int? {
    // v2.9.1: same disk key as the cover itself; never written to the memory cache, so this small
    // software copy cannot replace the full-size cover there (that caused a re-fade on the detail page).
    val request = ImageRequest.Builder(context)
        .data(url)
        .diskCacheKey(url)
        .memoryCachePolicy(CachePolicy.DISABLED)
        .allowHardware(false)
        .size(96) // kt_check:ignore (ImageRequest.Builder.size, a member)
        .build()
    val result = context.imageLoader.execute(request)
    val drawable = (result as? SuccessResult)?.drawable ?: return null
    return withContext(Dispatchers.Default) {
        val bmp = (drawable as? BitmapDrawable)?.bitmap ?: drawable.toBitmap(48, 72, Bitmap.Config.ARGB_8888)
        dominantCoverColor(bmp) ?: COVER_TINT_NONE
    }
}

/**
 * The dominant colour of the book's real cover once it loads, or null (no cover, failed, or grey).
 * Work happens off the main thread and results are cached per cover URL.
 */
@Composable
fun rememberCoverTint(book: BookVolume): Color? {
    val context = LocalContext.current
    val url = remember(book.id, book.customCoverUrl, book.isbn) { CoverUrls.chain(book, true).firstOrNull() }
    var tint by remember(url) {
        mutableStateOf(url?.let { CoverTintCache.get(it) }?.takeIf { it != COVER_TINT_NONE }?.let { Color(it) })
    }
    LaunchedEffect(url) {
        if (url == null) return@LaunchedEffect
        if (CoverTintCache.get(url) != null) return@LaunchedEffect
        val argb = withContext(Dispatchers.IO) {
            try {
                loadCoverTint(context.applicationContext, url)
            } catch (c: CancellationException) {
                throw c
            } catch (_: Exception) {
                null
            }
        }
        // Only a decoded cover is remembered: an offline or failed load may tint the next time it is shown.
        if (argb != null) CoverTintCache.put(url, argb)
        tint = argb?.takeIf { it != COVER_TINT_NONE }?.let { Color(it) }
    }
    return tint
}

/** Theme-safe accent from a cover colour: never too bright on dark themes, never too pale on light ones. */
fun coverAccentFor(raw: Color?, palette: ThemePalette): Color {
    if (raw == null) return palette.accentGold
    val blended = lerp(raw, palette.accentGold, 0.22f)
    val lum = blended.luminance()
    return if (palette.isDarkTheme) {
        if (lum < 0.18f) lerp(blended, Color.White, 0.35f) else blended
    } else {
        if (lum > 0.55f) lerp(blended, Color.Black, 0.30f) else blended
    }
}

/** Animated cover accent: fades from the theme accent to the cover's colour when it arrives. */
@Composable
fun rememberAnimatedCoverAccent(book: BookVolume, palette: ThemePalette): Color {
    val raw = rememberCoverTint(book)
    val target = coverAccentFor(raw, palette)
    val animated by animateColorAsState(targetValue = target, animationSpec = tween(650), label = "coverAccent")
    return animated
}

/** v2.6 gold-foil sheen colour for a cover: warm gold leaf, nudged toward the cover's own foil colour. */
fun foilSheenTint(foil: Color): Color {
    val gold = Color(0xFFFFE2A0)
    val mixed = lerp(gold, foil, 0.25f)
    return if (mixed.luminance() < 0.45f) lerp(mixed, Color.White, 0.4f) else mixed
}
