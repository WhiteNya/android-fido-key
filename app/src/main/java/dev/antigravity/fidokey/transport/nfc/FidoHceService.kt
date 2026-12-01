package dev.antigravity.fidokey.transport.nfc

import android.nfc.cardemulation.HostApduService
import android.os.Bundle
import dev.antigravity.fidokey.FidoApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class FidoHceService : HostApduService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun processCommandApdu(commandApdu: ByteArray, extras: Bundle?): ByteArray? {
        val app = application as FidoApplication
        val handler = app.nfcApduHandler

        // Respond synchronously to SELECT AID for lowest latency
        if (handler.isSelectFidoAid(commandApdu)) {
            return runCatching {
                kotlinx.coroutines.runBlocking { handler.processApdu(commandApdu) }
            }.getOrNull()
        }

        // Dispatch CTAP2/U2F APDUs asynchronously so BiometricPrompt never blocks the NFC main thread
        scope.launch {
            val response = runCatching {
                handler.processApdu(commandApdu)
            }.getOrElse {
                byteArrayOf(0x6F.toByte(), 0x00)
            }
            sendResponseApdu(response)
        }
        return null
    }

    override fun onDeactivated(reason: Int) {
        val app = application as? FidoApplication
        app?.approvalCoordinator?.cancelActive()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
