package dev.antigravity.fidokey.transport.usb

import android.content.Context
import dev.antigravity.fidokey.protocol.CtapHidFramer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.InputStream
import java.io.OutputStream

class HidgBridge(
    private val context: Context,
    private val devicePath: String,
    private val framer: CtapHidFramer,
    private val onError: (String) -> Unit,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writeMutex = Mutex()

    @Volatile
    private var process: Process? = null
    @Volatile
    private var stdinStream: OutputStream? = null
    private var readJob: Job? = null

    fun start() {
        val apkPath = context.packageCodePath
        val cmd = "CLASSPATH='$apkPath' app_process / dev.antigravity.fidokey.transport.usb.HidgRelayMain '$devicePath'"
        val proc = ProcessBuilder("su", "-c", cmd)
            .redirectErrorStream(false)
            .start()
        process = proc
        stdinStream = proc.outputStream

        // Log stderr asynchronously for diagnostics
        scope.launch {
            runCatching {
                proc.errorStream.bufferedReader().forEachLine { line ->
                    if (line.isNotBlank()) {
                        onError(line)
                    }
                }
            }
        }

        readJob = scope.launch {
            val stdout = proc.inputStream
            val packet = ByteArray(CtapHidFramer.PACKET_SIZE)
            try {
                while (readExact(stdout, packet)) {
                    val copy = packet.copyOf()
                    framer.onPacketReceived(copy) { replyPacket ->
                        sendPacket(replyPacket)
                    }
                }
            } catch (e: Exception) {
                onError("USB HID 橋接中斷: ${e.message}")
            }
        }
    }

    private suspend fun sendPacket(packet: ByteArray) {
        writeMutex.withLock {
            val out = stdinStream ?: return
            out.write(packet, 0, CtapHidFramer.PACKET_SIZE)
            out.flush()
        }
    }

    fun stop() {
        readJob?.cancel()
        runCatching { stdinStream?.close() }
        runCatching { process?.destroy() }
        process = null
        stdinStream = null
        scope.cancel()
    }

    private fun readExact(stream: InputStream, dest: ByteArray): Boolean {
        var offset = 0
        while (offset < dest.size) {
            val n = stream.read(dest, offset, dest.size - offset)
            if (n <= 0) return false
            offset += n
        }
        return true
    }
}
