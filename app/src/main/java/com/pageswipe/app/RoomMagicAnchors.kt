package com.pageswipe.app

import androidx.compose.ui.graphics.Color

// ---------------------------------------------------------------------------
// v3.5 room-view magic anchors, GENERATED from working/v35/magic_work/anchors35.py (gen_kotlin35.py).
// Fractions of the portrait (P) / wide (W) painting; sizes in units of 2/3 of the painting height.
//   book  = x, y, size, yaw, elev    quill = x0, y0, x1, y1, h
//   beam  = sx, sy, angle, length, w0, w1, sweep    swirl = cx, cy, r
// ---------------------------------------------------------------------------

internal class MagicAnchors(
    val bookP: FloatArray,
    val bookW: FloatArray,
    val quillP: FloatArray,
    val quillW: FloatArray,
    val beamP: FloatArray,
    val beamW: FloatArray,
    val swirlP: FloatArray,
    val swirlW: FloatArray,
    /** Deeper amber ink by day (the line is written in front of a pale wall). */
    val inkDeepP: Boolean,
    val inkDeepW: Boolean,
    /** Deeper amber floating letters by day. */
    val letterDeepP: Boolean,
    val letterDeepW: Boolean,
    /** Room light on the book, measured around it: r, g, b, side gradient (day), then the same at night. */
    val lightP: FloatArray,
    val lightW: FloatArray,
    val dayTint: Color,
    val nightTint: Color,
    val phrases: Array<String>,
    val letters: String,
    /** The moments this room plays (MAGIC_BOOK, MAGIC_QUILL, MAGIC_LIGHT, MAGIC_LETTERS). */
    val moments: IntArray
)

internal fun magicAnchorsFor(theme: AppVisualTheme): MagicAnchors? = when (theme) {
    AppVisualTheme.VINTAGE_STUDY -> MagicAnchors(
        bookP = floatArrayOf(0.31f, 0.8f, 0.1f, -14.0f, 30.0f), bookW = floatArrayOf(0.18f, 0.745f, 0.11f, 12.0f, 28.0f),
        quillP = floatArrayOf(0.22f, 0.73f, 0.31f, 0.585f, 0.062f), quillW = floatArrayOf(0.33f, 0.655f, 0.4f, 0.5f, 0.05f),
        beamP = floatArrayOf(0.18f, 0.16f, 58.0f, 0.95f, 0.1f, 0.32f, 7.0f),
        beamW = floatArrayOf(0.28f, 0.2f, 50.0f, 0.85f, 0.08f, 0.26f, 7.0f),
        swirlP = floatArrayOf(0.45f, 0.44f), swirlW = floatArrayOf(0.4f, 0.44f),
        inkDeepP = false, inkDeepW = false,
        letterDeepP = false, letterDeepW = false,
        lightP = floatArrayOf(0.851f, 0.741f, 0.598f, 0.29f, 0.688f, 0.593f, 0.504f, 0.022f),
        lightW = floatArrayOf(0.724f, 0.57f, 0.473f, 0.066f, 0.624f, 0.475f, 0.405f, -0.02f),
        dayTint = Color(1.0f, 0.93f, 0.84f), nightTint = Color(0.8f, 0.7f, 0.62f),
        phrases = arrayOf("once upon a time", "stay a while"),
        letters = "once upon a time",
        moments = intArrayOf(0, 1, 2, 3)
    )
    AppVisualTheme.BOTANICAL -> MagicAnchors(
        bookP = floatArrayOf(0.52f, 0.935f, 0.13f, 8.0f, 42.0f), bookW = floatArrayOf(0.5f, 0.9f, 0.11f, -6.0f, 40.0f),
        quillP = floatArrayOf(0.45f, 0.8f, 0.35f, 0.5f, 0.062f), quillW = floatArrayOf(0.4f, 0.8f, 0.42f, 0.62f, 0.05f),
        beamP = floatArrayOf(0.55f, 0.05f, 100.0f, 1.05f, 0.12f, 0.36f, 6.0f),
        beamW = floatArrayOf(0.5f, 0.04f, 95.0f, 0.95f, 0.1f, 0.3f, 6.0f),
        swirlP = floatArrayOf(0.51f, 0.52f), swirlW = floatArrayOf(0.5f, 0.58f),
        inkDeepP = true, inkDeepW = false,
        letterDeepP = true, letterDeepW = false,
        lightP = floatArrayOf(1.0f, 0.982f, 0.83f, -0.01f, 0.806f, 0.833f, 0.779f, 0.007f),
        lightW = floatArrayOf(1.0f, 0.983f, 0.832f, -0.033f, 0.781f, 0.821f, 0.795f, -0.052f),
        dayTint = Color(1.0f, 0.97f, 0.9f), nightTint = Color(0.76f, 0.82f, 0.8f),
        phrases = arrayOf("every book, a door", "read on, softly"),
        letters = "a garden of words",
        moments = intArrayOf(0, 1, 2, 3)
    )
    AppVisualTheme.ENCHANTED_ARCHIVE -> MagicAnchors(
        bookP = floatArrayOf(0.5f, 0.94f, 0.12f, 6.0f, 36.0f), bookW = floatArrayOf(0.5f, 0.92f, 0.11f, -5.0f, 34.0f),
        quillP = floatArrayOf(0.45f, 0.86f, 0.33f, 0.58f, 0.062f), quillW = floatArrayOf(0.45f, 0.82f, 0.4f, 0.55f, 0.05f),
        beamP = floatArrayOf(0.5f, 0.12f, 98.0f, 1.1f, 0.12f, 0.34f, 6.0f),
        beamW = floatArrayOf(0.5f, 0.1f, 95.0f, 1.0f, 0.12f, 0.32f, 6.0f),
        swirlP = floatArrayOf(0.5f, 0.768f), swirlW = floatArrayOf(0.5f, 0.7623f),
        inkDeepP = false, inkDeepW = false,
        letterDeepP = false, letterDeepW = false,
        lightP = floatArrayOf(0.935f, 0.823f, 0.78f, 0.059f, 0.808f, 0.676f, 0.649f, 0.097f),
        lightW = floatArrayOf(1.0f, 0.873f, 0.818f, 0.004f, 0.882f, 0.744f, 0.69f, -0.003f),
        dayTint = Color(1.0f, 0.95f, 0.88f), nightTint = Color(0.9f, 0.8f, 0.7f),
        phrases = arrayOf("turn the page", "and then\u2026"),
        letters = "the pages sing",
        moments = intArrayOf(0, 1, 2, 3)
    )
    AppVisualTheme.MONSOON_HAVELI -> MagicAnchors(
        bookP = floatArrayOf(0.56f, 0.705f, 0.12f, -6.0f, 25.0f), bookW = floatArrayOf(0.5f, 0.69f, 0.11f, 6.0f, 24.0f),
        quillP = floatArrayOf(0.47f, 0.7f, 0.32f, 0.5f, 0.062f), quillW = floatArrayOf(0.45f, 0.66f, 0.4f, 0.48f, 0.05f),
        beamP = floatArrayOf(0.6f, 0.15f, 105.0f, 0.9f, 0.1f, 0.3f, 6.0f),
        beamW = floatArrayOf(0.62f, 0.12f, 100.0f, 0.85f, 0.1f, 0.28f, 6.0f),
        swirlP = floatArrayOf(0.55f, 0.42f), swirlW = floatArrayOf(0.47f, 0.57f),
        inkDeepP = false, inkDeepW = false,
        letterDeepP = false, letterDeepW = false,
        lightP = floatArrayOf(0.928f, 0.898f, 0.794f, -0.097f, 0.803f, 0.7f, 0.58f, -0.057f),
        lightW = floatArrayOf(0.929f, 0.882f, 0.781f, -0.127f, 0.754f, 0.656f, 0.555f, -0.161f),
        dayTint = Color(1.0f, 0.94f, 0.84f), nightTint = Color(0.9f, 0.72f, 0.52f),
        phrases = arrayOf("stay a while", "read on, softly"),
        letters = "songs of the rain",
        moments = intArrayOf(0, 1, 2, 3)
    )
    AppVisualTheme.PARIS_BOOKSHOP -> MagicAnchors(
        bookP = floatArrayOf(0.52f, 0.44f, 0.12f, 8.0f, 22.0f), bookW = floatArrayOf(0.55f, 0.445f, 0.11f, -8.0f, 22.0f),
        quillP = floatArrayOf(0.45f, 0.66f, 0.32f, 0.56f, 0.062f), quillW = floatArrayOf(0.47f, 0.62f, 0.4f, 0.55f, 0.05f),
        beamP = floatArrayOf(0.6f, 0.25f, 118.0f, 0.9f, 0.12f, 0.34f, 7.0f),
        beamW = floatArrayOf(0.55f, 0.25f, 115.0f, 0.85f, 0.1f, 0.3f, 7.0f),
        swirlP = floatArrayOf(0.52f, 0.268f), swirlW = floatArrayOf(0.55f, 0.2873f),
        inkDeepP = false, inkDeepW = false,
        letterDeepP = false, letterDeepW = false,
        lightP = floatArrayOf(0.974f, 0.938f, 0.869f, 0.113f, 0.834f, 0.733f, 0.619f, 0.098f),
        lightW = floatArrayOf(1.0f, 0.993f, 0.932f, -0.001f, 0.872f, 0.765f, 0.638f, 0.039f),
        dayTint = Color(1.0f, 0.94f, 0.84f), nightTint = Color(0.9f, 0.72f, 0.52f),
        phrases = arrayOf("every book, a door", "once upon a time"),
        letters = "every book a door",
        moments = intArrayOf(0, 1, 2, 3)
    )
    AppVisualTheme.SCRIPTORIUM -> MagicAnchors(
        bookP = floatArrayOf(0.52f, 0.78f, 0.13f, 10.0f, 38.0f), bookW = floatArrayOf(0.57f, 0.7f, 0.11f, -10.0f, 36.0f),
        quillP = floatArrayOf(0.84f, 0.7f, 0.35f, 0.55f, 0.062f), quillW = floatArrayOf(0.66f, 0.62f, 0.31f, 0.42f, 0.05f),
        beamP = floatArrayOf(0.48f, 0.16f, 120.0f, 0.95f, 0.1f, 0.34f, 6.0f),
        beamW = floatArrayOf(0.43f, 0.16f, 115.0f, 0.9f, 0.1f, 0.3f, 6.0f),
        swirlP = floatArrayOf(0.42f, 0.4f), swirlW = floatArrayOf(0.4f, 0.5f),
        inkDeepP = false, inkDeepW = false,
        letterDeepP = false, letterDeepW = false,
        lightP = floatArrayOf(0.91f, 0.767f, 0.685f, 0.327f, 0.773f, 0.63f, 0.553f, 0.35f),
        lightW = floatArrayOf(0.946f, 0.812f, 0.716f, -0.023f, 0.793f, 0.675f, 0.606f, 0.084f),
        dayTint = Color(1.0f, 0.94f, 0.86f), nightTint = Color(0.84f, 0.72f, 0.62f),
        phrases = arrayOf("and then\u2026", "turn the page"),
        letters = "in the beginning",
        moments = intArrayOf(0, 1, 2, 3)
    )
    AppVisualTheme.ART_DECO_SALON -> MagicAnchors(
        bookP = floatArrayOf(0.7f, 0.815f, 0.1f, -10.0f, 30.0f), bookW = floatArrayOf(0.73f, 0.76f, 0.11f, -8.0f, 30.0f),
        quillP = floatArrayOf(0.62f, 0.75f, 0.22f, 0.32f, 0.062f), quillW = floatArrayOf(0.66f, 0.7f, 0.3f, 0.42f, 0.05f),
        beamP = floatArrayOf(0.8f, 0.22f, 140.0f, 0.85f, 0.1f, 0.3f, 6.0f),
        beamW = floatArrayOf(0.88f, 0.22f, 145.0f, 0.85f, 0.1f, 0.3f, 6.0f),
        swirlP = floatArrayOf(0.47f, 0.135f), swirlW = floatArrayOf(0.5f, 0.16f),
        inkDeepP = true, inkDeepW = true,
        letterDeepP = false, letterDeepW = false,
        lightP = floatArrayOf(0.769f, 0.775f, 0.675f, -0.118f, 0.639f, 0.631f, 0.51f, -0.16f),
        lightW = floatArrayOf(0.714f, 0.71f, 0.586f, -0.065f, 0.638f, 0.604f, 0.476f, 0.055f),
        dayTint = Color(1.0f, 0.95f, 0.86f), nightTint = Color(0.9f, 0.8f, 0.62f),
        phrases = arrayOf("read on, softly", "stay a while"),
        letters = "a gold story",
        moments = intArrayOf(0, 1, 2, 3)
    )
    AppVisualTheme.MOUNTAIN_CABIN -> MagicAnchors(
        bookP = floatArrayOf(0.62f, 0.93f, 0.12f, 6.0f, 40.0f), bookW = floatArrayOf(0.62f, 0.86f, 0.11f, -6.0f, 36.0f),
        quillP = floatArrayOf(0.3f, 0.7f, 0.38f, 0.45f, 0.062f), quillW = floatArrayOf(0.37f, 0.62f, 0.45f, 0.35f, 0.05f),
        beamP = floatArrayOf(0.32f, 0.25f, 30.0f, 0.9f, 0.1f, 0.3f, 7.0f),
        beamW = floatArrayOf(0.4f, 0.25f, 30.0f, 0.85f, 0.1f, 0.28f, 7.0f),
        swirlP = floatArrayOf(0.5f, 0.5f), swirlW = floatArrayOf(0.55f, 0.52f),
        inkDeepP = true, inkDeepW = true,
        letterDeepP = true, letterDeepW = true,
        lightP = floatArrayOf(0.791f, 0.622f, 0.512f, 0.208f, 0.671f, 0.485f, 0.399f, 0.23f),
        lightW = floatArrayOf(0.889f, 0.722f, 0.583f, -0.096f, 0.725f, 0.548f, 0.441f, -0.037f),
        dayTint = Color(1.0f, 0.92f, 0.82f), nightTint = Color(0.86f, 0.66f, 0.5f),
        phrases = arrayOf("stay a while", "once upon a time"),
        letters = "stay by the fire",
        moments = intArrayOf(0, 1, 2, 3)
    )
    AppVisualTheme.SEASIDE_PORCH -> MagicAnchors(
        bookP = floatArrayOf(0.29f, 0.91f, 0.11f, 8.0f, 40.0f), bookW = floatArrayOf(0.57f, 0.83f, 0.11f, -6.0f, 36.0f),
        quillP = floatArrayOf(0.3f, 0.62f, 0.32f, 0.45f, 0.062f), quillW = floatArrayOf(0.42f, 0.56f, 0.24f, 0.42f, 0.05f),
        beamP = floatArrayOf(0.22f, 0.12f, 45.0f, 0.85f, 0.1f, 0.3f, 7.0f),
        beamW = floatArrayOf(0.45f, 0.12f, 60.0f, 0.8f, 0.1f, 0.28f, 7.0f),
        swirlP = floatArrayOf(0.52f, 0.3f), swirlW = floatArrayOf(0.36f, 0.4f),
        inkDeepP = true, inkDeepW = false,
        letterDeepP = true, letterDeepW = false,
        lightP = floatArrayOf(0.964f, 0.984f, 1.0f, 0.226f, 0.853f, 0.84f, 0.87f, 0.202f),
        lightW = floatArrayOf(0.99f, 0.999f, 1.0f, 0.001f, 0.966f, 0.909f, 0.863f, 0.066f),
        dayTint = Color(1.0f, 0.97f, 0.92f), nightTint = Color(0.78f, 0.8f, 0.92f),
        phrases = arrayOf("read on, softly", "every book, a door"),
        letters = "the sea reads too",
        moments = intArrayOf(0, 1, 2, 3)
    )
    AppVisualTheme.KYOTO_TEA_ROOM -> MagicAnchors(
        bookP = floatArrayOf(0.7f, 0.805f, 0.11f, -8.0f, 32.0f), bookW = floatArrayOf(0.81f, 0.79f, 0.1f, -10.0f, 34.0f),
        quillP = floatArrayOf(0.55f, 0.74f, 0.38f, 0.35f, 0.062f), quillW = floatArrayOf(0.45f, 0.65f, 0.45f, 0.3f, 0.05f),
        beamP = floatArrayOf(0.28f, 0.25f, 20.0f, 0.8f, 0.1f, 0.28f, 6.0f),
        beamW = floatArrayOf(0.2f, 0.3f, 15.0f, 0.8f, 0.1f, 0.26f, 6.0f),
        swirlP = floatArrayOf(0.55f, 0.3f), swirlW = floatArrayOf(0.52f, 0.36f),
        inkDeepP = true, inkDeepW = true,
        letterDeepP = true, letterDeepW = true,
        lightP = floatArrayOf(0.975f, 0.852f, 0.686f, -0.036f, 0.807f, 0.654f, 0.508f, -0.094f),
        lightW = floatArrayOf(1.0f, 0.891f, 0.709f, -0.065f, 0.954f, 0.784f, 0.602f, -0.048f),
        dayTint = Color(1.0f, 0.95f, 0.86f), nightTint = Color(0.9f, 0.74f, 0.56f),
        phrases = arrayOf("stay a while", "turn the page"),
        letters = "a quiet page",
        moments = intArrayOf(0, 1, 2, 3)
    )
    AppVisualTheme.NIGHT_TRAIN -> MagicAnchors(
        bookP = floatArrayOf(0.7f, 0.858f, 0.1f, -16.0f, 30.0f), bookW = floatArrayOf(0.68f, 0.8f, 0.11f, -8.0f, 30.0f),
        quillP = floatArrayOf(0.35f, 0.8f, 0.3f, 0.45f, 0.062f), quillW = floatArrayOf(0.45f, 0.74f, 0.45f, 0.4f, 0.05f),
        beamP = floatArrayOf(0.12f, 0.3f, 15.0f, 0.9f, 0.1f, 0.3f, 6.0f),
        beamW = floatArrayOf(0.25f, 0.3f, 20.0f, 0.85f, 0.1f, 0.28f, 6.0f),
        swirlP = floatArrayOf(0.5f, 0.5f), swirlW = floatArrayOf(0.55f, 0.45f),
        inkDeepP = false, inkDeepW = false,
        letterDeepP = false, letterDeepW = false,
        lightP = floatArrayOf(0.67f, 0.495f, 0.426f, 0.078f, 0.578f, 0.404f, 0.352f, 0.141f),
        lightW = floatArrayOf(0.65f, 0.483f, 0.421f, 0.046f, 0.57f, 0.407f, 0.36f, 0.047f),
        dayTint = Color(1.0f, 0.94f, 0.84f), nightTint = Color(0.92f, 0.82f, 0.58f),
        phrases = arrayOf("and then\u2026", "read on, softly"),
        letters = "every story home",
        moments = intArrayOf(0, 1, 2, 3)
    )
    AppVisualTheme.ANSH_STUDY -> MagicAnchors(
        bookP = floatArrayOf(0.5f, 0.893f, 0.1f, -8.0f, 36.0f), bookW = floatArrayOf(0.465f, 0.83f, 0.1f, 6.0f, 30.0f),
        quillP = floatArrayOf(0.72f, 0.81f, 0.33f, 0.49f, 0.055f), quillW = floatArrayOf(0.6f, 0.76f, 0.4f, 0.42f, 0.05f),
        beamP = floatArrayOf(0.78f, 0.2f, 150.0f, 0.9f, 0.1f, 0.3f, 6.0f),
        beamW = floatArrayOf(0.68f, 0.22f, 150.0f, 0.85f, 0.1f, 0.28f, 6.0f),
        swirlP = floatArrayOf(0.5f, 0.42f), swirlW = floatArrayOf(0.42f, 0.42f),
        inkDeepP = false, inkDeepW = false,
        letterDeepP = false, letterDeepW = false,
        lightP = floatArrayOf(0.95f, 0.823f, 0.698f, -0.151f, 0.905f, 0.759f, 0.615f, -0.247f),
        lightW = floatArrayOf(0.964f, 0.842f, 0.712f, -0.118f, 0.938f, 0.802f, 0.656f, -0.169f),
        dayTint = Color(1.0f, 0.94f, 0.86f), nightTint = Color(0.86f, 0.74f, 0.6f),
        phrases = arrayOf("once upon a time", "every book, a door"),
        letters = "a single word",
        moments = intArrayOf(0, 1, 2, 3)
    )
    else -> null
}
