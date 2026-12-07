package com.pageswipe.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp

/**
 * v2.9.0 Play Store groundwork: opens the public privacy policy page
 * (docs/privacy-policy.html in the GitHub repo, published with GitHub Pages).
 * Google Play requires a privacy policy link both on the store listing and inside the app.
 */
object PrivacyPolicyLink {
    // =====================================================================================
    // PRIVACY POLICY URL — the ONLY place it is set.
    // TODO(owner): replace <github-username> with your GitHub username once GitHub Pages is on
    //   (repo Settings → Pages → Deploy from a branch → main → /docs). Use the SAME URL in Play Console.
    // =====================================================================================
    const val URL: String = "https://jangrahimanshu417-ctrl.github.io/PageSwipev2/privacy-policy.html"

    /** Opens the policy in the reader's browser. Never crashes: no browser / blocked intent just returns false. */
    fun open(context: Context): Boolean = runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(URL)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }.isSuccess
}

/** The "Privacy policy" row of the top-bar settings menu (same style as the other menu rows). */
@Composable
fun PrivacyPolicyMenuItem(palette: ThemePalette, onOpened: () -> Unit) {
    val context = LocalContext.current
    DropdownMenuItem(
        text = {
            Column {
                Text("Privacy policy", fontSize = 14.sp, color = palette.primaryText)
                Text(
                    "No account, no tracking: your reading stays on this phone",
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    color = palette.secondaryText
                )
            }
        },
        onClick = {
            onOpened()
            PrivacyPolicyLink.open(context)
        },
        leadingIcon = { Icon(Icons.Rounded.Description, contentDescription = null, tint = palette.accentGold) }
    )
}
