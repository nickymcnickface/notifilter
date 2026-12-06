package com.donotnotify.donotnotify

import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * F6: quick-settings tile. Active = hiding is on; a tap pauses it until tapped again, or
 * resumes it (also ending a "Pause 1 h"). Only the system can bind it
 * (BIND_QUICK_SETTINGS_TILE in the manifest).
 */
class InboxTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        render()
    }

    override fun onClick() {
        super.onClick()
        if (InboxPause.isPaused(this)) {
            InboxPause.resume(this)
            InboxRefreshWorker.cancel(this)
        } else {
            InboxPause.pauseUntilResumed(this)
        }
        render()
        InboxNotifier.requestRefresh(this)
    }

    private fun render() {
        val tile = qsTile ?: return
        val active = !InboxPause.isPaused(this)
        tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.nf_tile_label)
        if (Build.VERSION.SDK_INT >= 29) {
            tile.subtitle = getString(if (active) R.string.nf_tile_active else R.string.nf_tile_paused)
        }
        tile.updateTile()
    }
}
