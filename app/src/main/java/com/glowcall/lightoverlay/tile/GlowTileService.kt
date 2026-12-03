package com.glowcall.lightoverlay.tile

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.glowcall.lightoverlay.MainActivity
import com.glowcall.lightoverlay.R
import com.glowcall.lightoverlay.data.OverlayRepository
import com.glowcall.lightoverlay.overlay.LightOverlayService

/**
 * Quick Settings tile allowing one-tap toggle of the call light from the shade
 * while in WhatsApp, Zoom, Meet, or any other video call app.
 */
class GlowTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        syncTileUi()
    }

    override fun onClick() {
        super.onClick()
        if (!Settings.canDrawOverlays(this)) {
            openAppForPermission()
            return
        }

        val repo = OverlayRepository.getInstance(this)
        val currentlyActive = repo.serviceRunning.value && repo.lightEnabled.value
        if (currentlyActive) {
            LightOverlayService.stop(this)
        } else {
            LightOverlayService.start(this)
        }
        syncTileUi(overrideActive = !currentlyActive)
    }

    private fun openAppForPermission() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pi = PendingIntent.getActivity(
                this,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            startActivityAndCollapse(pi)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    private fun syncTileUi(overrideActive: Boolean? = null) {
        val tile = qsTile ?: return
        val repo = OverlayRepository.getInstance(this)
        val active = overrideActive ?: (repo.serviceRunning.value && repo.lightEnabled.value)

        tile.state = when {
            !Settings.canDrawOverlays(this) -> Tile.STATE_INACTIVE
            active -> Tile.STATE_ACTIVE
            else -> Tile.STATE_INACTIVE
        }
        tile.label = getString(R.string.tile_label)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = if (active) "On" else "Off"
        }
        tile.updateTile()
    }

    companion object {
        fun requestSync(context: Context) {
            requestListeningState(
                context,
                ComponentName(context, GlowTileService::class.java)
            )
        }
    }
}
