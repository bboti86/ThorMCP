package com.thormcp.app.service

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.thormcp.app.ThorMcpApplication

class ThorMcpTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    override fun onTileAdded() {
        super.onTileAdded()
        refreshTile()
    }

    override fun onClick() {
        super.onClick()
        val app = application as? ThorMcpApplication ?: return
        val running = app.container.runtimeState.serverStatus.value.isRunning
        if (running) {
            McpForegroundService.stop(this)
            updateTileUi(running = false, port = app.container.runtimeState.serverStatus.value.port)
        } else {
            McpForegroundService.start(this)
            updateTileUi(running = true, port = app.container.runtimeState.serverStatus.value.port)
        }
    }

    private fun refreshTile() {
        val status = (application as? ThorMcpApplication)?.container?.runtimeState?.serverStatus?.value
        updateTileUi(
            running = status?.isRunning == true,
            port = status?.port ?: 8765,
        )
    }

    private fun updateTileUi(running: Boolean, port: Int) {
        val tile = qsTile ?: return
        tile.label = "ThorMCP"
        if (running) {
            tile.state = Tile.STATE_ACTIVE
            tile.subtitle = ":$port"
        } else {
            tile.state = Tile.STATE_INACTIVE
            tile.subtitle = "Stopped"
        }
        tile.updateTile()
    }
}
