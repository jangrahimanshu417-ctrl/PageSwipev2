package com.pageswipe.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import java.util.Locale
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ---------------------------------------------------------------------------
// Where to get the book: Google Play Books (eBook) and Amazon (paperback).
// Both search by title + author. An ISBN usually belongs to one printed
// edition, so searching by it often finds nothing on the eBook store.
// ---------------------------------------------------------------------------

/** A clean ISBN-10/13 (digits, plus a trailing X for ISBN-10), or null. */
fun cleanIsbnOrNull(raw: String): String? {
    val cleaned = raw.trim().uppercase().filter { it.isDigit() || it == 'X' }
    return when {
        cleaned.length == 13 && cleaned.all { it.isDigit() } -> cleaned
        cleaned.length == 10 && cleaned.dropLast(1).all { it.isDigit() } -> cleaned
        else -> null
    }
}

/** "Title Author" for store searches: subtitle and series notes dropped, first author only. */
fun bookStoreQuery(book: BookVolume): String {
    val full = book.title.trim()
    var title = full.substringBefore(" (").trim().ifBlank { full }
    val beforeColon = title.substringBefore(":").trim()
    if (beforeColon.length >= 3) title = beforeColon
    val firstAuthor = book.author.split(",", ";", " & ", " and ").firstOrNull()?.trim().orEmpty()
    val unknown = firstAuthor.isBlank() || firstAuthor.equals("Unknown author", ignoreCase = true)
    return if (unknown) title else "$title $firstAuthor"
}

/** Search URL on Google Play Books, always by title + author. */
fun googlePlayBooksUrl(book: BookVolume): String =
    "https://play.google.com/store/search?q=${Uri.encode(bookStoreQuery(book))}&c=books"

/** The Amazon store for the phone's region (India uses amazon.in). */
fun amazonDomainForRegion(country: String = Locale.getDefault().country): String =
    when (country.uppercase()) {
        "IN" -> "amazon.in"
        "GB", "UK" -> "amazon.co.uk"
        "CA" -> "amazon.ca"
        "AU" -> "amazon.com.au"
        "DE", "AT" -> "amazon.de"
        "FR" -> "amazon.fr"
        "ES" -> "amazon.es"
        "IT" -> "amazon.it"
        "NL" -> "amazon.nl"
        "JP" -> "amazon.co.jp"
        "AE" -> "amazon.ae"
        "SG" -> "amazon.sg"
        "MX" -> "amazon.com.mx"
        "BR" -> "amazon.com.br"
        else -> "amazon.com"
    }

/** Amazon search in the Books department, by title + author. */
fun amazonBooksUrl(book: BookVolume): String =
    "https://www.${amazonDomainForRegion()}/s?k=${Uri.encode(bookStoreQuery(book))}&i=stripbooks"

private fun openStoreUrl(context: Context, url: String) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        // No store app or browser able to open it: nothing else to do.
    } catch (e: SecurityException) {
        // Blocked by the device policy.
    }
}

fun openInGooglePlayBooks(context: Context, book: BookVolume) = openStoreUrl(context, googlePlayBooksUrl(book))

fun openOnAmazon(context: Context, book: BookVolume) = openStoreUrl(context, amazonBooksUrl(book))

/** v2.7 Try Before You Swipe: the free Google Books preview, when Google said one exists. */
fun hasPagePreview(book: BookVolume): Boolean = book.googlePreviewUrl.startsWith("https://books.google.")

fun openPagePreview(context: Context, book: BookVolume) {
    if (hasPagePreview(book)) openStoreUrl(context, book.googlePreviewUrl)
}

/**
 * "Get this book" pair: Play Books for the eBook, Amazon for the paperback.
 * Kept under its old name so every screen that showed the Play Books button now shows both.
 * v2.7: a quiet "Read page one" beneath them when Google Books has a free preview.
 */
@Composable
fun FindOnPlayBooksButton(
    book: BookVolume,
    palette: ThemePalette,
    modifier: Modifier = Modifier,
    height: Dp = 50.dp,
    accent: Color = palette.accentGold
) {
    val context = LocalContext.current
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StoreButton(
                title = "Play Books",
                subtitle = "EBOOK",
                clickLabel = "Find ${book.title} on Google Play Books",
                palette = palette,
                accent = accent,
                height = height,
                modifier = Modifier.weight(1f),
                mark = { tint ->
                    val p = Path().apply {
                        moveTo(size.width * 0.18f, size.height * 0.08f)
                        lineTo(size.width * 0.92f, size.height * 0.5f)
                        lineTo(size.width * 0.18f, size.height * 0.92f)
                        close()
                    }
                    drawPath(p, color = tint)
                },
                onClick = { openInGooglePlayBooks(context, book) }
            )
            StoreButton(
                title = "Amazon",
                subtitle = "PAPERBACK",
                clickLabel = "Find ${book.title} on Amazon",
                palette = palette,
                accent = accent,
                height = height,
                modifier = Modifier.weight(1f),
                mark = { tint ->
                    // A small closed book: cover, spine line and page edge.
                    val w = size.width
                    val h = size.height
                    val stroke = Stroke(width = w * 0.13f)
                    val cover = Path().apply {
                        moveTo(w * 0.16f, h * 0.06f)
                        lineTo(w * 0.86f, h * 0.06f)
                        lineTo(w * 0.86f, h * 0.94f)
                        lineTo(w * 0.16f, h * 0.94f)
                        close()
                    }
                    drawPath(cover, color = tint, style = stroke)
                    drawLine(tint, androidx.compose.ui.geometry.Offset(w * 0.32f, h * 0.06f), androidx.compose.ui.geometry.Offset(w * 0.32f, h * 0.94f), strokeWidth = w * 0.11f)
                },
                onClick = { openOnAmazon(context, book) }
            )
        }
        if (hasPagePreview(book)) {
            TextButton(onClick = { openPagePreview(context, book) }) {
                Text(
                    "Read page one",
                    fontFamily = FontFamily.Serif,
                    fontStyle = FontStyle.Italic,
                    fontSize = 13.sp,
                    color = accent
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    "FREE PREVIEW",
                    fontSize = 8.sp,
                    letterSpacing = 1.sp,
                    color = palette.secondaryText
                )
            }
        }
    }
}

@Composable
private fun StoreButton(
    title: String,
    subtitle: String,
    clickLabel: String,
    palette: ThemePalette,
    accent: Color,
    height: Dp,
    modifier: Modifier,
    mark: DrawScope.(Color) -> Unit,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = modifier
            .height(height)
            .clip(shape)
            .background(lerp(palette.cardSurface, accent, if (palette.isDarkTheme) 0.10f else 0.06f))
            .border(1.dp, accent.copy(alpha = 0.55f), shape)
            .clickable(role = Role.Button, onClickLabel = clickLabel, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = if (palette.isDarkTheme) 0.22f else 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(11.dp)) { mark(accent) }
        }
        Spacer(Modifier.width(9.dp))
        Column(verticalArrangement = Arrangement.Center) {
            Text(
                title,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.primaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                subtitle,
                fontSize = 9.sp,
                letterSpacing = 0.8.sp,
                color = palette.secondaryText,
                maxLines = 1
            )
        }
    }
}
