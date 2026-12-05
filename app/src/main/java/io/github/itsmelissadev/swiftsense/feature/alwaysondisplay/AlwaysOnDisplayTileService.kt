package io.github.itsmelissadev.swiftsense.feature.alwaysondisplay

import android.app.PendingIntent
import android.content.Intent
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.core.service.quicksettings.PendingIntentActivityWrapper
import androidx.core.service.quicksettings.TileServiceCompat
import io.github.itsmelissadev.swiftsense.MainActivity
import io.github.itsmelissadev.swiftsense.R

class AlwaysOnDisplayTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        val isEnabled = AccessibilityUtil.isAccessibilityServiceEnabled(this, AlwaysOnDisplayService::class.java)
        updateTile(isEnabled)
    }

    override fun onClick() {
        super.onClick()
        val isEnabled = AccessibilityUtil.isAccessibilityServiceEnabled(this, AlwaysOnDisplayService::class.java)
        val intent = if (isEnabled) {
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
        }

        val wrapper = PendingIntentActivityWrapper(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT,
            false
        )
        TileServiceCompat.startActivityAndCollapse(this, wrapper)
    }

    private fun updateTile(isEnabled: Boolean) {
        val tile = qsTile ?: return
        tile.state = if (isEnabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.subtitle = getString(if (isEnabled) R.string.aod_status_active else R.string.aod_status_inactive)
        tile.updateTile()
    }
}
