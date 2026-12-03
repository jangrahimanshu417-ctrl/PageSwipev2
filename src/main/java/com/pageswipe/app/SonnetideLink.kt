package com.pageswipe.app

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent

// ---------------------------------------------------------------------------
// v2.8: the bridge to Sonnetide. A focus session can start Sonnetide's Deep Reading
// room and pause it again when the session ends, without leaving PageSwipe.
// ---------------------------------------------------------------------------

object SonnetideLink {
    private const val PACKAGE = "com.sonnetide.app"
    private const val LINK = "com.sonnetide.app.LinkActivity"
    private const val PREFS = "pageswipe_focus"
    private const val KEY_SOUND = "sonnetide_sound"

    fun isInstalled(context: Context): Boolean = runCatching {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(PACKAGE, 0)
        true
    }.getOrDefault(false)

    fun wanted(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_SOUND, true)

    fun setWanted(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_SOUND, on).apply()
    }

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }

    private fun send(context: Context, action: String, mode: String? = null): Boolean = runCatching {
        val intent = Intent(action).setClassName(PACKAGE, LINK)
        if (mode != null) intent.putExtra("mode", mode)
        val activity = context.findActivity()
        if (activity != null) {
            activity.startActivity(intent)
            @Suppress("DEPRECATION")
            activity.overridePendingTransition(0, 0)
        } else {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
        true
    }.getOrDefault(false)

    /** Starts Sonnetide's Deep Reading room (wordless, steady, science-shaped sound). */
    fun playReading(context: Context): Boolean = send(context, "com.sonnetide.action.PLAY", "reading")

    /** Pauses Sonnetide (it fades out gently). */
    fun pause(context: Context): Boolean = send(context, "com.sonnetide.action.PAUSE")
}
