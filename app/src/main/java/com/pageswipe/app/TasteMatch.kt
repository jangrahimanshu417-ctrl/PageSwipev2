package com.pageswipe.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.util.Base64
import java.util.zip.CRC32
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// ---------------------------------------------------------------------------
// Taste match: a compact, versioned taste code ("PS1-…") built only from the learned
// taste profile (genre / pace / mood leanings and the five Reading DNA traits). No titles,
// names or history leave the device. Shared as text or QR; scanned without camera permission.
// ---------------------------------------------------------------------------

class TasteVector(
    /** -1..1 per genre in [TasteCode.GENRES] order. */
    val genres: FloatArray,
    val paces: FloatArray,
    val moods: FloatArray,
    /** 0..100 Reading DNA traits: openness, cognition, transportation, social, momentum. */
    val traits: IntArray,
    /** Number of learning signals behind the profile (capped at 255). */
    val signals: Int
) {
    fun genre(style: BookThemeStyle): Float {
        val i = TasteCode.GENRES.indexOf(style)
        return if (i >= 0) genres[i] else 0f
    }

    fun pace(p: PacingFilter): Float {
        val i = TasteCode.PACES.indexOf(p)
        return if (i >= 0) paces[i] else 0f
    }
}

object TasteCode {
    const val PREFIX = "PS1-"
    private const val BODY_BYTES = 16

    // Fixed orders: the code layout never depends on enum declaration order.
    val GENRES: List<BookThemeStyle> = listOf(
        BookThemeStyle.FICTION_MAGIC,
        BookThemeStyle.THRILLERS_TWISTS,
        BookThemeStyle.EMOTIONAL_HISTORICAL,
        BookThemeStyle.LEADERSHIP_MIND,
        BookThemeStyle.SCIFI_BIG_IDEAS,
        BookThemeStyle.FICTION,
        BookThemeStyle.SELF_HELP,
        BookThemeStyle.PSYCHOLOGY,
        BookThemeStyle.MENTALISM
    )
    val PACES: List<PacingFilter> = listOf(PacingFilter.SLOW_BURN, PacingFilter.FAST, PacingFilter.BREAKNECK)
    val MOODS: List<MoodContextFilter> = listOf(
        MoodContextFilter.WEEKEND_BINGE,
        MoodContextFilter.MIND_BENDER,
        MoodContextFilter.PALETTE_CLEANSER,
        MoodContextFilter.DEEP_NONFICTION
    )

    private val CODE_REGEX = Regex("[Pp][Ss]1-([A-Za-z0-9_-]{22})")

    fun vectorOf(profile: TasteProfile, dna: ReadingDnaSnapshot): TasteVector = TasteVector(
        genres = FloatArray(GENRES.size) { (profile.genreAffinity[GENRES[it]] ?: 0.0).toFloat().coerceIn(-1f, 1f) },
        paces = FloatArray(PACES.size) { (profile.paceAffinity[PACES[it]] ?: 0.0).toFloat().coerceIn(-1f, 1f) },
        moods = FloatArray(MOODS.size) { (profile.moodAffinity[MOODS[it]] ?: 0.0).toFloat().coerceIn(-1f, 1f) },
        traits = intArrayOf(
            dna.openness, dna.needForCognition, dna.narrativeTransportation, dna.socialCognition, dna.pacingMomentum
        ).map { it.coerceIn(0, 100) }.toIntArray(),
        signals = profile.totalEvents.coerceIn(0, 255)
    )

    private fun quantize(a: Float): Int = ((a * 7f).roundToInt() + 7).coerceIn(0, 14)
    private fun dequantize(q: Int): Float = ((q.coerceIn(0, 14) - 7) / 7f)

    fun encode(v: TasteVector): String {
        val nibbles = IntArray(16)
        var n = 0
        v.genres.forEach { nibbles[n++] = quantize(it) }
        v.paces.forEach { nibbles[n++] = quantize(it) }
        v.moods.forEach { nibbles[n++] = quantize(it) }
        val bytes = ByteArray(BODY_BYTES)
        for (i in 0 until 8) bytes[i] = ((nibbles[2 * i] shl 4) or nibbles[2 * i + 1]).toByte()
        for (i in 0 until 5) bytes[8 + i] = v.traits[i].coerceIn(0, 100).toByte()
        bytes[13] = v.signals.coerceIn(0, 255).toByte()
        val crc = CRC32()
        crc.update(bytes, 0, 14)
        val c = crc.value
        bytes[14] = ((c shr 8) and 0xFFL).toInt().toByte()
        bytes[15] = (c and 0xFFL).toInt().toByte()
        return PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    /** Finds a taste code anywhere in pasted text (e.g. a whole share message). */
    fun extract(raw: String): String? {
        val m = CODE_REGEX.find(raw.replace(Regex("\\s+"), "")) ?: return null
        return PREFIX + m.groupValues[1]
    }

    fun decode(raw: String): TasteVector? {
        val code = extract(raw) ?: return null
        val bytes = runCatching { Base64.getUrlDecoder().decode(code.removePrefix(PREFIX)) }.getOrNull() ?: return null
        if (bytes.size != BODY_BYTES) return null
        val crc = CRC32()
        crc.update(bytes, 0, 14)
        val c = crc.value
        val hi = ((c shr 8) and 0xFFL).toInt()
        val lo = (c and 0xFFL).toInt()
        if ((bytes[14].toInt() and 0xFF) != hi || (bytes[15].toInt() and 0xFF) != lo) return null
        val nibbles = IntArray(16)
        for (i in 0 until 8) {
            val b = bytes[i].toInt() and 0xFF
            nibbles[2 * i] = b shr 4
            nibbles[2 * i + 1] = b and 0x0F
        }
        if (nibbles.any { it > 14 }) return null
        return TasteVector(
            genres = FloatArray(9) { dequantize(nibbles[it]) },
            paces = FloatArray(3) { dequantize(nibbles[9 + it]) },
            moods = FloatArray(4) { dequantize(nibbles[12 + it]) },
            traits = IntArray(5) { (bytes[8 + it].toInt() and 0xFF).coerceIn(0, 100) },
            signals = bytes[13].toInt() and 0xFF
        )
    }
}

data class TasteMatchPick(val book: BookVolume, val why: String)

data class TasteMatchResult(
    val percent: Int,
    val verdict: String,
    val shared: List<String>,
    val differences: List<String>,
    val picks: List<TasteMatchPick>,
    val lowSignal: Boolean
)

object TasteMatch {
    private fun paceName(p: PacingFilter): String = when (p) {
        PacingFilter.SLOW_BURN -> "slow burns"
        PacingFilter.FAST -> "fast reads"
        PacingFilter.BREAKNECK -> "breakneck page-turners"
        PacingFilter.ALL -> "any pace"
    }

    private fun similarity(a: FloatArray, b: FloatArray): Float {
        if (a.isEmpty() || a.size != b.size) return 0.5f
        var dot = 0f
        var na = 0f
        var nb = 0f
        for (i in a.indices) {
            dot += a[i] * b[i]
            na += a[i] * a[i]
            nb += b[i] * b[i]
        }
        if (na < 0.0025f || nb < 0.0025f) return 0.5f
        return ((dot / (sqrt(na) * sqrt(nb)) + 1f) / 2f).coerceIn(0f, 1f)
    }

    private fun closeness(a: FloatArray, b: FloatArray): Float {
        if (a.isEmpty() || a.size != b.size) return 0.5f
        var d = 0f
        for (i in a.indices) d += abs(a[i] - b[i])
        return (1f - d / a.size / 2f).coerceIn(0f, 1f)
    }

    private fun favouritePace(v: TasteVector): PacingFilter? {
        var best = -1
        for (i in v.paces.indices) if (v.paces[i] >= 0.2f && (best < 0 || v.paces[i] > v.paces[best])) best = i
        return if (best >= 0) TasteCode.PACES[best] else null
    }

    fun compare(
        me: TasteVector,
        friend: TasteVector,
        recommendations: List<ReadingDnaEngine.RankedBook>,
        books: List<BookVolume>
    ): TasteMatchResult {
        val g = similarity(me.genres, friend.genres)
        val p = closeness(me.paces, friend.paces)
        val m = closeness(me.moods, friend.moods)
        var traitDiff = 0
        for (i in 0 until 5) traitDiff += abs(me.traits[i] - friend.traits[i])
        val t = (1f - traitDiff / 500f).coerceIn(0f, 1f)
        val percent = (100f * (0.5f * g + 0.2f * p + 0.1f * m + 0.2f * t)).roundToInt().coerceIn(1, 99)
        val verdict = when {
            percent >= 85 -> "Kindred spirits"
            percent >= 70 -> "Plenty of common shelves"
            percent >= 55 -> "Good reading company"
            percent >= 40 -> "Different shelves, good conversations"
            else -> "Opposite ends of the library"
        }

        val shared = ArrayList<String>()
        TasteCode.GENRES.forEachIndexed { i, style ->
            if (me.genres[i] >= 0.2f && friend.genres[i] >= 0.2f) shared.add("${style.emoji} ${style.label}")
        }
        val myPace = favouritePace(me)
        val theirPace = favouritePace(friend)
        if (myPace != null && myPace == theirPace) shared.add("A shared taste for ${paceName(myPace)}")

        val differences = ArrayList<String>()
        TasteCode.GENRES.forEachIndexed { i, style ->
            val a = me.genres[i]
            val b = friend.genres[i]
            when {
                a >= 0.2f && b <= -0.1f -> differences.add("You lean into ${style.label}; they tend to pass.")
                b >= 0.2f && a <= -0.1f -> differences.add("They love ${style.label}; it's rarely your pick.")
            }
        }
        if (myPace != null && theirPace != null && myPace != theirPace) {
            differences.add("You favour ${paceName(myPace)}; they reach for ${paceName(theirPace)}.")
        }

        // Books you could both enjoy: only from the reader's own deck and shelf, scored against the friend's leanings.
        val lowFriend = friend.signals < 5
        val candidates = LinkedHashMap<String, Triple<BookVolume, Float, String>>()
        recommendations.take(40).forEach { r ->
            candidates.putIfAbsent(r.book.id, Triple(r.book, r.matchPercent / 100f, "On your For You deck, ${r.matchPercent}% match for you"))
        }
        books.filter { it.vibe == ShelfVibe.WANT_TO_READ }.forEach { b ->
            candidates.putIfAbsent(b.id, Triple(b, 0.8f, "On your Want to Read shelf"))
        }
        books.filter { it.vibe == ShelfVibe.LOVED }.forEach { b ->
            candidates.putIfAbsent(b.id, Triple(b, 0.9f, "You gave it Hooked!"))
        }
        val scored = candidates.values.map { (book, mine, source) ->
            val fg = friend.genre(book.style)
            val fp = friend.pace(book.pacingCategory())
            val fs = fg + 0.5f * fp
            Triple(book, 0.5f * mine + 0.5f * ((fs + 1.5f) / 3f), source to fg)
        }
        val threshold = if (lowFriend) -0.05f else 0.05f
        val picks = scored
            .filter { it.third.second >= threshold }
            .sortedByDescending { it.second }
            .distinctBy { it.first.title.lowercase().trim() }
            .take(3)
            .map { (book, _, info) ->
                val (source, fg) = info
                val tail = when {
                    fg >= 0.2f -> " · ${book.style.label}, a genre they lean toward"
                    else -> " · ${book.style.label}"
                }
                TasteMatchPick(book, source + tail)
            }

        return TasteMatchResult(
            percent = percent,
            verdict = verdict,
            shared = shared,
            differences = differences.take(4),
            picks = picks,
            lowSignal = me.signals < 5 || lowFriend
        )
    }
}

object TasteQr {
    fun bitmap(text: String, sizePx: Int, dark: Int, light: Int): Bitmap? = runCatching {
        val hints: Map<EncodeHintType, Any> = mapOf(
            EncodeHintType.MARGIN to 1,
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M
        )
        val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val w = matrix.width
        val h = matrix.height
        val pixels = IntArray(w * h)
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) pixels[row + x] = if (matrix.get(x, y)) dark else light
        }
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.setPixels(pixels, 0, w, 0, 0, w, h)
        bmp
    }.getOrNull()

    /** Google code scanner: no camera permission needed (the scanning UI runs in Google Play services). */
    fun scan(context: Context, onText: (String) -> Unit, onError: (String) -> Unit) {
        val fallback = "Couldn't open the QR scanner on this device. Ask your friend to share their code as text and paste it here."
        try {
            val options = GmsBarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                .build()
            GmsBarcodeScanning.getClient(context, options)
                .startScan()
                .addOnSuccessListener { barcode ->
                    val raw = barcode.rawValue
                    if (raw.isNullOrBlank()) onError("That QR code was empty. Try pasting the code instead.") else onText(raw)
                }
                .addOnCanceledListener { }
                .addOnFailureListener { _ -> onError(fallback) }
        } catch (t: Throwable) {
            onError(fallback)
        }
    }
}

private fun shareTasteCode(context: Context, code: String) {
    runCatching {
        val body = "My Leafwhirl taste code: $code\n\nOpen Leafwhirl → menu → Taste match, paste it (or scan my QR) and see how our reading tastes compare."
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, body)
        }
        context.startActivity(Intent.createChooser(intent, "Share my taste code"))
    }
}

private fun copyToClipboard(context: Context, code: String): Boolean = runCatching {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("Leafwhirl taste code", code))
    true
}.getOrDefault(false)

@Composable
fun TasteMatchDialog(
    palette: ThemePalette,
    myVector: TasteVector,
    friends: List<FriendTaste>,
    recommendations: List<ReadingDnaEngine.RankedBook>,
    books: List<BookVolume>,
    onSaveFriend: (FriendTaste) -> Unit,
    onRemoveFriend: (String) -> Unit,
    onDismiss: () -> Unit,
    // v3.4: "Still learning · n ratings" (TasteEngine.confidenceNote) while the reader has few ratings; null once learned.
    learningNote: String? = null
) {
    val context = LocalContext.current
    val myCode = remember(myVector) { TasteCode.encode(myVector) }
    // v3.4: the QR is drawn and the match scored off the main thread; the dialog opens at once.
    var qr by remember { mutableStateOf<Bitmap?>(null) }
    var qrDone by remember { mutableStateOf(false) }
    LaunchedEffect(myCode) {
        val code = myCode
        qr = withContext(Dispatchers.Default) {
            TasteQr.bitmap(code, 512, Color(0xFF2A2119).toArgb(), Color(0xFFFBF6EA).toArgb())
        }
        qrDone = true
    }
    var input by remember { mutableStateOf("") }
    var nickname by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var activeCode by remember { mutableStateOf<String?>(null) }
    val friendVector = remember(activeCode) { activeCode?.let { TasteCode.decode(it) } }
    // The scored match and the code it belongs to (a result never shows under another friend's code).
    var scored by remember { mutableStateOf<Pair<String, TasteMatchResult>?>(null) }
    LaunchedEffect(friendVector, myVector, recommendations, books) {
        val code = activeCode
        val friend = friendVector
        if (code == null || friend == null) {
            scored = null
            return@LaunchedEffect
        }
        val me = myVector
        val deck = recommendations
        val shelf = books
        val computed = withContext(Dispatchers.Default) { TasteMatch.compare(me, friend, deck, shelf) }
        scored = code to computed
    }
    val result = scored?.let { if (it.first == activeCode) it.second else null }
    val activeSaved = friends.firstOrNull { it.code == activeCode }

    fun compare(raw: String) {
        val code = TasteCode.extract(raw)
        if (code == null || TasteCode.decode(code) == null) {
            message = "That doesn't look like a Leafwhirl taste code. It starts with PS1- and has 22 more characters."
            return
        }
        if (code == myCode) {
            message = "That's your own code. A perfect match, but not much of a surprise."
        } else {
            message = ""
        }
        activeCode = code
        input = code
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                ),
            contentAlignment = Alignment.Center
        ) {
            val shape = RoundedCornerShape(24.dp)
            // v3.4: a phone held sideways: slimmer margins so more of the card shows; it always scrolls.
            val short = LocalScreenShape.current.isShortLandscape
            Column(
                modifier = Modifier
                    .padding(horizontal = 14.dp, vertical = if (short) 6.dp else 14.dp)
                    .widthIn(max = if (short) 680.dp else 600.dp)
                    .fillMaxWidth()
                    .heightIn(max = 880.dp)
                    .shadow(24.dp, shape)
                    .clip(shape)
                    .background(palette.elevatedSurface)
                    .border(1.dp, palette.hairline(0.55f), shape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        SectionLabel("Taste match", palette)
                        SerifHeading("Compare shelves with a friend", palette, fontSize = 22)
                    }
                    OutlineButton(text = "Close", onClick = onDismiss, palette = palette, height = 48.dp, fontSize = 12)
                }
                Text(
                    "Your code holds only your learned leanings (genres, pace, mood and the five Reading DNA traits). No titles, names or reading history.",
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    color = palette.secondaryText
                )
                if (learningNote != null || myVector.signals < 5) {
                    StillLearningNote(palette = palette, note = learningNote ?: "Still learning")
                }

                DossierCard(palette = palette, modifier = Modifier.fillMaxWidth(), highlighted = true) {
                    SectionLabel("My taste code", palette)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(132.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFFFBF6EA))
                                .padding(6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            val qrBitmap = qr
                            if (qrBitmap != null) {
                                Image(
                                    bitmap = remember(qrBitmap) { qrBitmap.asImageBitmap() },
                                    contentDescription = "QR code of your taste code",
                                    filterQuality = FilterQuality.None,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else if (qrDone) {
                                Text("QR unavailable", fontSize = 10.sp, color = Color(0xFF2A2119))
                            }
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                myCode,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                                color = palette.primaryText
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlineButton(
                                    text = "Copy",
                                    onClick = {
                                        message = if (copyToClipboard(context, myCode)) "Copied your taste code." else "Couldn't copy. Long-press the code instead."
                                    },
                                    palette = palette,
                                    icon = Icons.Rounded.ContentCopy,
                                    modifier = Modifier.weight(1f),
                                    height = 48.dp,
                                    fontSize = 12
                                )
                                GoldButton(
                                    text = "Share",
                                    onClick = { shareTasteCode(context, myCode) },
                                    palette = palette,
                                    icon = Icons.Rounded.Share,
                                    modifier = Modifier.weight(1f),
                                    height = 48.dp,
                                    fontSize = 12
                                )
                            }
                        }
                    }
                }

                SectionLabel("A friend's code", palette)
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it.take(400) },
                    label = { Text("Paste a PS1- code or their whole message") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GoldButton(
                        text = "Compare",
                        onClick = { compare(input) },
                        palette = palette,
                        modifier = Modifier.weight(1f),
                        height = 48.dp,
                        fontSize = 12
                    )
                    OutlineButton(
                        text = "Scan QR",
                        onClick = {
                            TasteQr.scan(
                                context,
                                onText = { raw -> compare(raw) },
                                onError = { err -> message = err }
                            )
                        },
                        palette = palette,
                        icon = Icons.Rounded.CropFree,
                        modifier = Modifier.weight(1f),
                        height = 48.dp,
                        fontSize = 12
                    )
                }
                if (message.isNotBlank()) {
                    Text(message, fontSize = 12.sp, lineHeight = 16.sp, color = palette.accentGold)
                }
                if (friends.isNotEmpty()) {
                    SectionLabel("Saved friends", palette)
                    WrapRow(horizontalSpacing = 8.dp, verticalSpacing = 8.dp) {
                        friends.forEach { f ->
                            PillChip(
                                label = f.nickname.ifBlank { "Friend · ${f.code.removePrefix(TasteCode.PREFIX).take(5)}…" },
                                palette = palette,
                                selected = f.code == activeCode,
                                onClick = {
                                    message = ""
                                    activeCode = f.code
                                    input = f.code
                                }
                            )
                        }
                    }
                }

                if (result != null && activeCode != null) {
                    HorizontalDivider(color = palette.hairline(0.25f))
                    MatchResultBlock(palette = palette, result = result, name = activeSaved?.nickname?.ifBlank { null })
                    if (activeSaved == null) {
                        OutlinedTextField(
                            value = nickname,
                            onValueChange = { nickname = it.take(40) },
                            label = { Text("Nickname (optional)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlineButton(
                            text = "Save this friend",
                            onClick = {
                                val code = activeCode
                                if (code != null) {
                                    onSaveFriend(FriendTaste(code = code, nickname = nickname.trim(), addedAt = System.currentTimeMillis()))
                                    message = "Saved. Their code is kept on this device and in your backup."
                                }
                            },
                            palette = palette,
                            modifier = Modifier.fillMaxWidth(),
                            height = 48.dp,
                            fontSize = 12
                        )
                    } else {
                        OutlineButton(
                            text = "Forget this friend",
                            onClick = {
                                onRemoveFriend(activeSaved.code)
                                activeCode = null
                                message = "Removed."
                            },
                            palette = palette,
                            modifier = Modifier.fillMaxWidth(),
                            height = 48.dp,
                            fontSize = 12,
                            contentColor = palette.secondaryText
                        )
                    }
                }
            }
        }
    }
}

/** v3.4: a gentle note while the Reading DNA has only a few ratings behind it. */
@Composable
private fun StillLearningNote(palette: ThemePalette, note: String) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.accentGold.copy(alpha = if (palette.isDarkTheme) 0.10f else 0.08f))
            .border(1.dp, palette.accentGold.copy(alpha = 0.35f), shape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text("🌱", fontSize = 15.sp, lineHeight = 19.sp)
        Spacer(Modifier.width(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                note,
                fontSize = 13.sp,
                lineHeight = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.primaryText
            )
            Text(
                "Your code and matches are a first sketch. Rate, save or skip a few more books and they grow sharper on their own.",
                fontSize = 12.sp,
                lineHeight = 16.sp,
                color = palette.secondaryText
            )
        }
    }
}

@Composable
private fun MatchResultBlock(palette: ThemePalette, result: TasteMatchResult, name: String?) {
    val sweep = remember(result.percent) { Animatable(0f) }
    LaunchedEffect(result.percent) {
        sweep.animateTo(result.percent / 100f, tween(durationMillis = 1100, easing = FastOutSlowInEasing))
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.size(96.dp), contentAlignment = Alignment.Center) {
                val track = palette.hairline(0.18f)
                val gold = palette.accentGold
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val stroke = 7.dp.toPx()
                    val inset = stroke / 2f
                    val arcSize = Size(size.width - stroke, size.height - stroke)
                    drawArc(track, 0f, 360f, false, topLeft = Offset(inset, inset), size = arcSize, style = Stroke(width = stroke))
                    drawArc(
                        gold,
                        -90f,
                        360f * sweep.value,
                        false,
                        topLeft = Offset(inset, inset),
                        size = arcSize,
                        style = Stroke(width = stroke, cap = StrokeCap.Round)
                    )
                }
                Text(
                    "${(sweep.value * 100f).roundToInt()}%",
                    fontFamily = FontFamily.Serif,
                    fontSize = 24.sp,
                    color = palette.primaryText
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                SectionLabel(if (name != null) "You & $name" else "Your match", palette)
                SerifHeading(result.verdict, palette, fontSize = 20)
                if (result.lowSignal) {
                    Text(
                        "Based on only a few ratings so far; it sharpens as you both swipe and rate.",
                        fontSize = 10.sp,
                        lineHeight = 13.sp,
                        fontStyle = FontStyle.Italic,
                        color = palette.secondaryText
                    )
                }
            }
        }
        SectionLabel("Shared loves", palette)
        if (result.shared.isEmpty()) {
            Text("No strong shared genre yet: a chance to swap recommendations.", fontSize = 12.sp, color = palette.secondaryText)
        } else {
            WrapRow(horizontalSpacing = 6.dp, verticalSpacing = 6.dp) {
                result.shared.forEach { PillChip(label = it, palette = palette, selected = true) }
            }
        }
        if (result.differences.isNotEmpty()) {
            SectionLabel("Where you differ", palette)
            result.differences.forEach {
                Text("· $it", fontSize = 12.sp, lineHeight = 17.sp, color = palette.primaryText)
            }
        }
        SectionLabel("Books you could both enjoy", palette)
        if (result.picks.isEmpty()) {
            IllustratedEmptyState(
                palette = palette,
                title = "No shared pick yet",
                body = "Nothing on your deck or shelf fits both of you yet. Pull to refresh For You for new picks, then compare again.",
                modifier = Modifier.fillMaxWidth(),
                illustrationHeight = 80.dp
            )
        } else {
            result.picks.forEach { pick ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Book3DCover(pick.book, Modifier.width(38.dp).heightIn(min = 56.dp, max = 56.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            pick.book.title,
                            fontFamily = FontFamily.Serif,
                            fontSize = 15.sp,
                            color = palette.primaryText,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "${pick.book.author} · ${pick.why}",
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            color = palette.secondaryText,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
        Text(
            "Match is worked out on this phone from both codes: genre leanings count most, then pace, Reading DNA traits and mood.",
            fontSize = 10.sp,
            lineHeight = 13.sp,
            color = palette.secondaryText,
            textAlign = TextAlign.Start
        )
    }
}

/** Entry card on the Reading DNA tab. */
@Composable
fun TasteMatchEntryCard(palette: ThemePalette, friendsSaved: Int, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.cardSurface)
            .border(1.dp, palette.hairline(0.45f), shape)
            .clickable(role = Role.Button, onClickLabel = "Open taste match", onClick = onOpen)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(50))
                .background(palette.accentGold.copy(alpha = 0.16f))
                .border(1.dp, palette.accentGold.copy(alpha = 0.7f), RoundedCornerShape(50)),
            contentAlignment = Alignment.Center
        ) {
            Text("⇄", fontSize = 16.sp, color = palette.accentGold)
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            SectionLabel("Taste match", palette)
            Text(
                if (friendsSaved > 0) {
                    "Compare with a friend · $friendsSaved saved"
                } else {
                    "Share a code or QR and compare shelves with a friend"
                },
                fontFamily = FontFamily.Serif,
                fontSize = 14.sp,
                color = palette.primaryText,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text("›", fontSize = 26.sp, color = palette.accentGold)
    }
}
