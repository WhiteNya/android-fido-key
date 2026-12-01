package dev.antigravity.fidokey.ui

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dev.antigravity.fidokey.transport.usb.UsbFidoService
import dev.antigravity.fidokey.transport.usb.UsbServiceState

class UsbFidoTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    override fun onClick() {
        super.onClick()
        val running = UsbFidoService.stateFlow.value is UsbServiceState.Running ||
            UsbFidoService.stateFlow.value is UsbServiceState.Starting
        if (running) {
            UsbFidoService.stop(this)
        } else {
            UsbFidoService.start(this)
        }
        refreshTile()
    }

    private fun refreshTile() {
        val tile = qsTile ?: return
        val state = UsbFidoService.stateFlow.value
        tile.state = when (state) {
            is UsbServiceState.Running, is UsbServiceState.Starting -> Tile.STATE_ACTIVE
            else -> Tile.STATE_INACTIVE
        }
        tile.label = "USB FIDO 金鑰"
        tile.updateTile()
    }
}
