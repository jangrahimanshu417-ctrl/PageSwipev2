package com.pageswipe.app

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream

// ---------------------------------------------------------------------------
// Share cards: drawn straight onto an android.graphics.Canvas, saved as PNG in
// the cache (cache-path "shared_cards/" in res/xml/file_paths.xml) and handed to
// the system share sheet through the app's FileProvider.
// ---------------------------------------------------------------------------

object ShareImage {
    private const val DIR = "shared_cards"

    /** Saves [bitmap] as PNG and opens the share sheet. Returns false if anything failed. */
    fun sharePng(context: Context, bitmap: Bitmap, fileName: String, chooserTitle: String, text: String? = null): Boolean {
        val uri = writePng(context, bitmap, fileName) ?: return false
        return openShareSheet(context, uri, chooserTitle, text)
    }

    /**
     * v3.5.2: the slow half of [sharePng] (PNG encoding and the file write), safe to call on Dispatchers.IO.
     * Returns the FileProvider uri, or null if anything failed.
     */
    fun writePng(context: Context, bitmap: Bitmap, fileName: String): Uri? =
        runCatching {
            val dir = File(context.cacheDir, DIR).apply { mkdirs() }
            val file = File(dir, fileName)
            FileOutputStream(file).use { out ->
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) error("PNG encoding failed")
            }
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }.getOrNull()

    /** v3.5.2: the quick half of [sharePng]: hands a written card to the system share sheet (main thread). */
    fun openShareSheet(context: Context, uri: Uri, chooserTitle: String, text: String? = null): Boolean =
        runCatching {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                if (!text.isNullOrBlank()) putExtra(Intent.EXTRA_TEXT, text)
                // ClipData carries the read grant through the chooser and gives the share sheet its image preview.
                clipData = ClipData.newRawUri(null, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, chooserTitle)
            if (context !is android.app.Activity) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(chooser)
            true
        }.getOrDefault(false)

    fun paint(color: Int, size: Float, serif: Boolean = false, bold: Boolean = false, italic: Boolean = false): Paint {
        val style = when {
            bold && italic -> Typeface.BOLD_ITALIC
            bold -> Typeface.BOLD
            italic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        return Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            textSize = size
            typeface = Typeface.create(if (serif) Typeface.SERIF else Typeface.SANS_SERIF, style)
        }
    }

    /** Word-wraps [text] into at most [maxLines] lines of [maxWidth]; the last line gets an ellipsis if cut. */
    fun wrap(text: String, paint: Paint, maxWidth: Float, maxLines: Int): List<String> {
        val words = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val lines = ArrayList<String>()
        var current = ""
        var cut = false
        for (word in words) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(candidate) <= maxWidth || current.isEmpty()) {
                current = candidate
            } else {
                lines.add(current)
                current = word
                if (lines.size == maxLines) {
                    cut = true
                    break
                }
            }
        }
        if (!cut && current.isNotEmpty()) lines.add(current)
        if (lines.size > maxLines) {
            while (lines.size > maxLines) lines.removeAt(lines.lastIndex)
            cut = true
        }
        if (cut && lines.isNotEmpty()) {
            var last = lines[lines.lastIndex]
            while (last.isNotEmpty() && paint.measureText("$last…") > maxWidth) last = last.dropLast(1)
            lines[lines.lastIndex] = last.trimEnd(' ', ',', ';', '.') + "…"
        }
        // A single word wider than the line is shortened rather than drawn off the card.
        return lines.map { line ->
            var l = line
            if (paint.measureText(l) <= maxWidth) l else {
                while (l.length > 1 && paint.measureText("$l…") > maxWidth) l = l.dropLast(1)
                "$l…"
            }
        }
    }

    /** Draws wrapped text; returns the baseline y after the last line. [centerX] non-null = centred lines. */
    fun drawLines(
        canvas: Canvas,
        lines: List<String>,
        x: Float,
        firstBaseline: Float,
        lineHeight: Float,
        paint: Paint,
        centerX: Float? = null
    ): Float {
        var y = firstBaseline
        lines.forEach { line ->
            val lx = if (centerX != null) centerX - paint.measureText(line) / 2f else x
            canvas.drawText(line, lx, y, paint)
            y += lineHeight
        }
        return y
    }

    fun drawCentered(canvas: Canvas, text: String, centerX: Float, baseline: Float, paint: Paint) {
        canvas.drawText(text, centerX - paint.measureText(text) / 2f, baseline, paint)
    }
}
