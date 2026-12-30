package com.techsen.multispace.floating

import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.core.content.ContextCompat
import com.techsen.multispace.MainActivity
import com.techsen.multispace.R

class FloatingDockTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        updateTile()
    }

    override fun onClick() {
        super.onClick()
        if (!Settings.canDrawOverlays(this)) {
            val openIntent = Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startActivityAndCollapse(
                    android.app.PendingIntent.getActivity(
                        this,
                        42,
                        openIntent,
                        android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
                    )
                )
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(openIntent)
            }
            updateTile()
            return
        }

        if (FloatingDockService.isRunning.value) {
            stopService(Intent(this, FloatingDockService::class.java))
        } else {
            ContextCompat.startForegroundService(this, Intent(this, FloatingDockService::class.java))
        }
        updateTile(expectedRunning = !FloatingDockService.isRunning.value)
    }

    private fun updateTile(expectedRunning: Boolean? = null) {
        val tile = qsTile ?: return
        val hasPermission = Settings.canDrawOverlays(this)
        val active = expectedRunning ?: FloatingDockService.isRunning.value

        tile.state = when {
            !hasPermission -> Tile.STATE_INACTIVE
            active -> Tile.STATE_ACTIVE
            else -> Tile.STATE_INACTIVE
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = when {
                !hasPermission -> getString(R.string.qs_tile_no_perm)
                active -> getString(R.string.qs_tile_on)
                else -> getString(R.string.qs_tile_off)
            }
        }
        tile.label = getString(R.string.qs_tile_label)
        tile.updateTile()
    }
}
