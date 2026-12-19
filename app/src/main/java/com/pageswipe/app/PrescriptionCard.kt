package com.pageswipe.app

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ---------------------------------------------------------------------------
// v3.0.0 "Share as prescription": a parchment Rx slip with the feeling's painted art,
// "Rx for <Feeling>", the story title, the takeaway in large serif, the "Try this now"
// line and a small footer. Drawn on an android.graphics.Canvas off-screen (like
// ConstellationShare) and shared through ShareImage's FileProvider.
// ---------------------------------------------------------------------------

internal object PrescriptionCard {
    private val INK = 0xFF2A1D10.toInt()
    private val INK_SOFT = 0xFF4A3720.toInt()
    private val BROWN = 0xFF5A3E1E.toInt()
    private val RX_RED = 0xFF8A2E1F.toInt()
    private val GOLD = 0xFFB08A3E.toInt()
    private val GOLD_DEEP = 0xFF8C6A2C.toInt()
    private val PAPER_TOP = 0xFFFBF4E4.toInt()
    private val PAPER_BOTTOM = 0xFFF1E3C4.toInt()

    /** Renders the slip: 1080×1920 (Status, 9:16) or 1080×1080 ([square]). Call off the main thread. */
    fun render(context: Context, feelingKey: String, feelingLabel: String, story: PharmacyStory, square: Boolean): Bitmap {
        val w = 1080
        val h = if (square) 1080 else 1920
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val wf = w.toFloat()
        val hf = h.toFloat()

        // Leather backdrop with a soft lamp glow.
        val bg = Paint(Paint.ANTI_ALIAS_FLAG)
        bg.shader = LinearGradient(0f, 0f, 0f, hf, intArrayOf(0xFF3E2917.toInt(), 0xFF1E140B.toInt()), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, wf, hf, bg)
        bg.shader = RadialGradient(wf * 0.5f, hf * 0.3f, hf * 0.7f, intArrayOf(0x33F3D9A0, 0x00F3D9A0), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, wf, hf, bg)

        // The parchment slip.
        val m = if (square) 44f else 60f
        val slip = RectF(m, m, wf - m, hf - m)
        val paper = Paint(Paint.ANTI_ALIAS_FLAG)
        paper.shader = LinearGradient(0f, slip.top, 0f, slip.bottom, intArrayOf(PAPER_TOP, PAPER_BOTTOM), null, Shader.TileMode.CLAMP)
        c.drawRoundRect(slip, 34f, 34f, paper)
        val border = Paint(Paint.ANTI_ALIAS_FLAG)
        border.style = Paint.Style.STROKE
        border.color = GOLD
        border.strokeWidth = 3f
        c.drawRoundRect(slip, 34f, 34f, border)
        border.strokeWidth = 1.2f
        border.alpha = 140
        val inner = RectF(slip.left + 14f, slip.top + 14f, slip.right - 14f, slip.bottom - 14f)
        c.drawRoundRect(inner, 24f, 24f, border)

        // Painted art on top of the slip.
        val pad = if (square) 30f else 34f
        val art = RectF(slip.left + pad, slip.top + pad, slip.right - pad, slip.top + pad + (if (square) 300f else 800f))
        drawArt(context, c, feelingKey, art)

        val left = slip.left + (if (square) 64f else 76f)
        val right = slip.right - (if (square) 64f else 76f)
        val textW = right - left
        var y = art.bottom + (if (square) 78f else 120f)

        // "Rx for <Feeling>"
        val rx = ShareImage.paint(RX_RED, if (square) 84f else 112f, serif = true, bold = true, italic = true)
        c.drawText("Rx", left, y, rx)
        val rxW = rx.measureText("Rx")
        val forPaint = ShareImage.paint(BROWN, if (square) 42f else 52f, serif = true, italic = true)
        val forLine = ShareImage.wrap("for $feelingLabel", forPaint, textW - rxW - 24f, 1)
        if (forLine.isNotEmpty()) c.drawText(forLine[0], left + rxW + 22f, y, forPaint)
        y += if (square) 50f else 74f

        // Title.
        if (story.title.isNotBlank()) {
            val titlePaint = ShareImage.paint(INK_SOFT, if (square) 36f else 44f, serif = true, bold = true)
            val lh = if (square) 44f else 54f
            val lines = ShareImage.wrap(story.title, titlePaint, textW, 2)
            y = ShareImage.drawLines(c, lines, left, y, lh, titlePaint)
            y += if (square) 4f else 10f
        }

        // A thin gold rule with a diamond.
        val rule = Paint(Paint.ANTI_ALIAS_FLAG)
        rule.color = GOLD
        rule.strokeWidth = 2f
        val cx = wf / 2f
        c.drawLine(left, y, cx - 22f, y, rule)
        c.drawLine(cx + 22f, y, right, y, rule)
        val diamond = Path()
        diamond.moveTo(cx, y - 9f)
        diamond.lineTo(cx + 9f, y)
        diamond.lineTo(cx, y + 9f)
        diamond.lineTo(cx - 9f, y)
        diamond.close()
        c.drawPath(diamond, rule)
        y += if (square) 30f else 50f

        // Footer first, so the takeaway knows how much room it has.
        val footerPaint = ShareImage.paint(GOLD_DEEP, if (square) 24f else 30f, serif = true, italic = true)
        val footerBase = slip.bottom - (if (square) 40f else 56f)
        ShareImage.drawCentered(c, "Book Pharmacy · Leafwhirl", cx, footerBase, footerPaint)
        val footerRule = footerBase - (if (square) 42f else 56f)
        rule.strokeWidth = 1.2f
        c.drawLine(cx - 70f, footerRule, cx + 70f, footerRule, rule)

        // "Try this now" block above the footer.
        val tryLabel = ShareImage.paint(GOLD_DEEP, if (square) 22f else 26f, serif = true, bold = true)
        tryLabel.letterSpacing = 0.18f
        val tryPaint = ShareImage.paint(INK_SOFT, if (square) 30f else 36f, serif = true)
        val tryLh = if (square) 40f else 50f
        val tryLines = if (story.tryThis.isNotBlank()) ShareImage.wrap(story.tryThis, tryPaint, textW, if (square) 2 else 3) else emptyList()
        val tryBlock = if (tryLines.isEmpty()) 0f else (if (square) 40f else 50f) + tryLines.size * tryLh
        val tryTop = footerRule - (if (square) 34f else 56f) - tryBlock

        // The takeaway, as large as fits.
        val available = tryTop - y - (if (square) 24f else 40f)
        val sizes = if (square) floatArrayOf(52f, 48f, 44f, 40f, 36f, 32f) else floatArrayOf(68f, 62f, 56f, 52f, 48f, 44f, 40f)
        var takePaint = ShareImage.paint(INK, sizes[sizes.size - 1], serif = true)
        var takeLh = sizes[sizes.size - 1] * 1.32f
        var takeLines: List<String> = emptyList()
        val takeaway = story.takeaway.trim()
        if (takeaway.isNotEmpty() && available > 0f) {
            var fitted = false
            for (size in sizes) {
                val p = ShareImage.paint(INK, size, serif = true)
                val lh = size * 1.32f
                val lines = ShareImage.wrap(takeaway, p, textW, 40)
                if (lines.size * lh <= available) {
                    takePaint = p
                    takeLh = lh
                    takeLines = lines
                    fitted = true
                    break
                }
            }
            if (!fitted) {
                val maxLines = (available / takeLh).toInt().coerceAtLeast(1)
                takeLines = ShareImage.wrap(takeaway, takePaint, textW, maxLines)
            }
            val used = takeLines.size * takeLh
            val top = y + ((available - used) / 2f).coerceAtLeast(0f)
            ShareImage.drawLines(c, takeLines, left, top + takePaint.textSize, takeLh, takePaint)
        }

        if (tryLines.isNotEmpty()) {
            var ty = tryTop + tryLabel.textSize
            c.drawText("TRY THIS NOW", left, ty, tryLabel)
            ty += if (square) 44f else 56f
            ShareImage.drawLines(c, tryLines, left, ty, tryLh, tryPaint)
        }
        return bmp
    }

    /** The feeling's painting, centre-cropped into [dst] with rounded corners and a soft fade into the paper. */
    private fun drawArt(context: Context, c: Canvas, feelingKey: String, dst: RectF) {
        val clip = Path()
        clip.addRoundRect(dst, 24f, 24f, Path.Direction.CW)
        c.save()
        c.clipPath(clip)
        val art: Bitmap? = try {
            val res = pharmacyArtFor(feelingKey)
            val bounds = BitmapFactory.Options()
            bounds.inJustDecodeBounds = true
            BitmapFactory.decodeResource(context.resources, res, bounds)
            var sample = 1
            while (bounds.outWidth > 0 && bounds.outWidth / (sample * 2) >= (dst.right - dst.left).toInt()) sample *= 2
            val opts = BitmapFactory.Options()
            opts.inSampleSize = sample
            BitmapFactory.decodeResource(context.resources, res, opts)
        } catch (_: Throwable) {
            null
        }
        if (art != null && art.width > 0 && art.height > 0) {
            val srcRatio = art.width.toFloat() / art.height.toFloat()
            val dstRatio = (dst.right - dst.left) / (dst.bottom - dst.top)
            val src = if (srcRatio > dstRatio) {
                val sw = (art.height * dstRatio).toInt().coerceIn(1, art.width)
                val sx = (art.width - sw) / 2
                Rect(sx, 0, sx + sw, art.height)
            } else {
                val sh = (art.width / dstRatio).toInt().coerceIn(1, art.height)
                val sy = ((art.height - sh) * 0.4f).toInt()
                Rect(0, sy, art.width, sy + sh)
            }
            c.drawBitmap(art, src, dst, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        } else {
            val ph = Paint(Paint.ANTI_ALIAS_FLAG)
            ph.shader = LinearGradient(0f, dst.top, 0f, dst.bottom, intArrayOf(0xFF6B4E2E.toInt(), 0xFF3A2A1A.toInt()), null, Shader.TileMode.CLAMP)
            c.drawRect(dst, ph)
        }
        // The decoded painting is only needed for this one draw.
        art?.recycle()
        val fadeH = (dst.bottom - dst.top) * 0.22f
        val fade = Paint(Paint.ANTI_ALIAS_FLAG)
        fade.shader = LinearGradient(
            0f, dst.bottom - fadeH, 0f, dst.bottom,
            intArrayOf(PAPER_TOP and 0x00FFFFFF, PAPER_TOP),
            null,
            Shader.TileMode.CLAMP
        )
        c.drawRect(dst.left, dst.bottom - fadeH, dst.right, dst.bottom, fade)
        c.restore()
        val edge = Paint(Paint.ANTI_ALIAS_FLAG)
        edge.style = Paint.Style.STROKE
        edge.strokeWidth = 1.5f
        edge.color = GOLD
        edge.alpha = 120
        c.drawRoundRect(dst, 24f, 24f, edge)
    }
}

/** "Share as prescription": choose Status (9:16) or Square, then the slip goes to the share sheet. */
@Composable
internal fun PrescriptionShareDialog(
    palette: ThemePalette,
    feelingKey: String,
    feelingLabel: String,
    story: PharmacyStory,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }

    // v3.5.2: the slip is drawn AND saved as PNG off the main thread (a 1080x1920 PNG takes long enough to stutter),
    // its bitmap freed once saved; only the share sheet opens on the main thread. Same folder and FileProvider as
    // ShareImage.sharePng.
    fun go(square: Boolean) {
        if (busy) return
        busy = true
        failed = false
        scope.launch {
            val uri: Uri? = withContext(Dispatchers.IO) {
                var bmp: Bitmap? = null
                try {
                    val drawn = PrescriptionCard.render(context, feelingKey, feelingLabel, story, square)
                    bmp = drawn
                    val dir = File(context.cacheDir, "shared_cards").apply { mkdirs() }
                    val file = File(dir, if (square) "Leafwhirl-Rx-Square.png" else "Leafwhirl-Rx-Status.png")
                    FileOutputStream(file).use { out -> drawn.compress(Bitmap.CompressFormat.PNG, 100, out) }
                    FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
                } catch (_: Throwable) {
                    null
                } finally {
                    bmp?.recycle()
                }
            }
            val ok = uri != null && try {
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "image/png"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                val chooser = Intent.createChooser(intent, "Share your prescription")
                if (context !is android.app.Activity) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(chooser)
                true
            } catch (_: Throwable) {
                false
            }
            busy = false
            if (ok) {
                onDismiss()
            } else {
                failed = true
            }
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        val shape = RoundedCornerShape(24.dp)
        Column(
            Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .clip(shape)
                .background(Brush.verticalGradient(listOf(palette.cardSurface, palette.elevatedSurface)))
                .border(1.dp, palette.accentGold.copy(alpha = 0.5f), shape)
                // v3.4.0: a phone held sideways has less height than this card: it scrolls instead of clipping.
                .verticalScroll(rememberScrollState())
                .padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "SHARE AS PRESCRIPTION",
                color = palette.accentGold,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp,
                letterSpacing = 1.8.sp
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Rx for $feelingLabel",
                color = palette.primaryText,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 22.sp,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Pick a shape for your slip.",
                color = palette.secondaryText,
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                fontSize = 14.sp
            )
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                PrescriptionShapeOption(palette, "Status", "9:16", 9f / 16f, Modifier.weight(1f)) { go(false) }
                PrescriptionShapeOption(palette, "Square", "1:1", 1f, Modifier.weight(1f)) { go(true) }
            }
            if (busy || failed) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = if (busy) "Preparing your slip…" else "Couldn't share just now. Try again in a moment.",
                    color = palette.secondaryText,
                    fontFamily = FontFamily.Serif,
                    fontStyle = FontStyle.Italic,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center
                )
            }
            Spacer(Modifier.height(16.dp))
            MorningButton(palette, "Not now", filled = false) { onDismiss() }
        }
    }
}

@Composable
private fun PrescriptionShapeOption(
    palette: ThemePalette,
    label: String,
    ratioLabel: String,
    ratio: Float,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier
            .clip(shape)
            .border(1.dp, palette.accentGold.copy(alpha = 0.45f), shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 14.dp, horizontal = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier
                .height(96.dp)
                .aspectRatio(ratio)
                .clip(RoundedCornerShape(6.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFFFBF4E4), Color(0xFFF1E3C4))))
                .border(1.dp, Color(0xFFB08A3E), RoundedCornerShape(6.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Rx",
                color = Color(0xFF8A2E1F),
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Bold,
                fontStyle = FontStyle.Italic,
                fontSize = 18.sp
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = label,
            color = palette.primaryText,
            fontFamily = FontFamily.Serif,
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp
        )
        Text(
            text = ratioLabel,
            color = palette.secondaryText,
            fontFamily = FontFamily.Serif,
            fontStyle = FontStyle.Italic,
            fontSize = 12.sp
        )
    }
}
