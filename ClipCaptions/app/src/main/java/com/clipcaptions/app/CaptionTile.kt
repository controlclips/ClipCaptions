package com.clipcaptions.app

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * The Quick Settings button: starts captions from anywhere, or stops them. Android still asks what to
 * share each time, and only an app's own screen may ask, so starting opens the app for a moment.
 */
class CaptionTile : TileService() {

    override fun onTileAdded() = remember(true)

    override fun onTileRemoved() = remember(false)

    private fun remember(added: Boolean) {
        getSharedPreferences("settings", MODE_PRIVATE).edit().putBoolean("tile_added", added).apply()
    }

    override fun onStartListening() = show()

    private fun show() {
        val tile = qsTile ?: return
        val on = CaptionService.isRunning
        tile.state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.tile_label)
        tile.contentDescription = if (on) "Captions are on. Tap to stop." else "Captions are off. Tap to start."
        tile.updateTile()
    }

    override fun onClick() {
        if (CaptionService.isRunning) {
            stopService(Intent(this, CaptionService::class.java))
            CaptionService.isRunning = false
            show()
        } else if (isLocked) {
            unlockAndRun { start() }
        } else {
            start()
        }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun start() {
        val intent = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(MainActivity.EXTRA_START, true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(
                PendingIntent.getActivity(this, 3, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT),
            )
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    companion object {
        fun component(context: Context) = ComponentName(context, CaptionTile::class.java)

        /** Captions started or stopped: lets the button show it. */
        fun refresh(context: Context) {
            try {
                requestListeningState(context, component(context))
            } catch (ignored: Exception) {
                // The button hasn't been added.
            }
        }
    }
}
