package com.pageswipe.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ---------------------------------------------------------------------------
// Google Play Books: the only store PageSwipe links to.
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

/** Search URL on Google Play Books: by ISBN when the book has one, else by title + author. */
fun googlePlayBooksUrl(book: BookVolume): String {
    val isbn = cleanIsbnOrNull(book.isbn)
    val query = if (isbn != null) {
        isbn
    } else {
        val title = book.title.substringBefore(" (").trim().ifBlank { book.title.trim() }
        val author = book.author.trim()
        if (author.isBlank() || author.equals("Unknown author", ignoreCase = true)) title else "$title $author"
    }
    return "https://play.google.com/store/search?q=${Uri.encode(query)}&c=books"
}

fun openInGooglePlayBooks(context: Context, book: BookVolume) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(googlePlayBooksUrl(book))).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        // No Play Store or browser able to open it: nothing else to do.
    } catch (e: SecurityException) {
        // Blocked by the device policy.
    }
}

/** Refined "Find on Google Play Books" button with a small drawn play mark. */
@Composable
fun FindOnPlayBooksButton(
    book: BookVolume,
    palette: ThemePalette,
    modifier: Modifier = Modifier,
    height: Dp = 46.dp,
    accent: Color = palette.accentGold
) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(14.dp)
    val viaIsbn = cleanIsbnOrNull(book.isbn) != null
    Row(
        modifier = modifier
            .height(height)
            .clip(shape)
            .background(lerp(palette.cardSurface, accent, if (palette.isDarkTheme) 0.10f else 0.06f))
            .border(1.dp, accent.copy(alpha = 0.55f), shape)
            .clickable(role = Role.Button, onClickLabel = "Find ${book.title} on Google Play Books") {
                openInGooglePlayBooks(context, book)
            }
            .padding(horizontal = 14.dp),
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
            Canvas(modifier = Modifier.size(11.dp)) {
                val p = Path().apply {
                    moveTo(size.width * 0.18f, size.height * 0.08f)
                    lineTo(size.width * 0.92f, size.height * 0.5f)
                    lineTo(size.width * 0.18f, size.height * 0.92f)
                    close()
                }
                drawPath(p, color = accent)
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(verticalArrangement = Arrangement.Center) {
            Text(
                "Find on Google Play Books",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.primaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                if (viaIsbn) "Searches by ISBN" else "Searches by title & author",
                fontSize = 9.sp,
                letterSpacing = 0.6.sp,
                color = palette.secondaryText,
                maxLines = 1
            )
        }
    }
}
