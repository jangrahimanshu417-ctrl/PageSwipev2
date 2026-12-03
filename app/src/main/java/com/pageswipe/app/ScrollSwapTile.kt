package com.pageswipe.app

import android.app.PendingIntent
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

// ---------------------------------------------------------------------------
// v2.7 Scroll Swap: a Quick Settings tile, "3 min read". Instead of another scroll
// through a feed, one tap opens a three-minute public-domain passage in PageSwipe
// (MainActivity shows QuickReadDialog for the "pageswipe.quickread" extra).
// ---------------------------------------------------------------------------

class ScrollSwapTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        runCatching {
            val tile = qsTile ?: return
            tile.state = Tile.STATE_INACTIVE
            tile.label = ScrollSwapTile.LABEL
            tile.icon = Icon.createWithResource(this, R.drawable.ic_stat_book)
            if (Build.VERSION.SDK_INT >= 29) tile.subtitle = "PageSwipe"
            tile.updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        if (isLocked) {
            this.unlockAndRun { openQuickRead() }
        } else {
            openQuickRead()
        }
    }

    private fun openQuickRead() {
        val intent = ScrollSwapTile.quickReadIntent(this)
        runCatching {
            if (Build.VERSION.SDK_INT >= 34) {
                val pending = PendingIntent.getActivity(
                    this,
                    ScrollSwapTile.REQUEST_OPEN,
                    intent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                this.startActivityAndCollapse(pending)
            } else {
                startLegacy(intent)
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun startLegacy(intent: Intent) {
        this.startActivityAndCollapse(intent)
    }
}

object ScrollSwapTile {
    const val LABEL = "3 min read"
    const val REQUEST_OPEN = 4131

    fun quickReadIntent(context: Context): Intent =
        Intent(context, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_QUICK_READ, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }

    /**
     * Android 13+: the system's own "Add tile?" prompt. [onResult] gets a short message for the reader.
     * Returns false on older Android, where the reader adds the tile from the Quick Settings editor.
     */
    fun requestAdd(context: Context, onResult: (String) -> Unit): Boolean {
        if (Build.VERSION.SDK_INT < 33) return false
        return runCatching {
            val sbm = context.getSystemService(StatusBarManager::class.java) ?: return@runCatching false
            sbm.requestAddTileService(
                ComponentName(context, ScrollSwapTileService::class.java),
                LABEL,
                Icon.createWithResource(context, R.drawable.ic_stat_book),
                context.mainExecutor
            ) { result ->
                val message = when (result) {
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ->
                        "Added. Swipe down any time and tap '3 min read' for a short passage."
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED ->
                        "'3 min read' is already in your quick settings."
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED ->
                        "No problem. You can add '3 min read' later from the quick settings editor."
                    else -> manualHint()
                }
                onResult(message)
            }
            true
        }.getOrDefault(false)
    }

    fun manualHint(): String =
        "Swipe down twice, tap the pencil to edit your quick settings, and drag PageSwipe's '3 min read' into place."
}
