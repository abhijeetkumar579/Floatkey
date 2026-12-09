package com.example.floatingkeyboard

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast

/** Quick Settings tile: turns the floating ball on or off without opening the app. */
class ToggleTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        render(FloatingService.running)
    }

    override fun onClick() {
        super.onClick()
        if (FloatingService.running) {
            FloatingService.stop(this)
            render(false)
            return
        }
        if (!Settings.canDrawOverlays(this)) {
            openApp()
            return
        }
        try {
            FloatingService.start(this)
            render(true)
        } catch (e: Exception) {
            Toast.makeText(this, R.string.toast_cannot_start, Toast.LENGTH_LONG).show()
            render(false)
        }
    }

    private fun render(active: Boolean) {
        val tile = qsTile ?: return
        tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.tile_label)
        tile.updateTile()
    }

    private fun openApp() {
        val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            val pi = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE)
            startActivityAndCollapse(pi)
        } else {
            legacyStartActivityAndCollapse(intent)
        }
    }

    @Suppress("DEPRECATION")
    private fun legacyStartActivityAndCollapse(intent: Intent) {
        startActivityAndCollapse(intent)
    }
}
