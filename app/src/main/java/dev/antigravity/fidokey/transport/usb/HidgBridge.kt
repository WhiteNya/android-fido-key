package dev.antigravity.fidokey.transport.usb

import android.content.Context
import android.util.Log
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
import java.util.concurrent.TimeUnit

class HidgBridge(
    private val context: Context,
    private val devicePath: String,
    private val framerFactory: (CoroutineScope, (String) -> Unit) -> CtapHidFramer,
    private val onError: (String) -> Unit,
    private val onUnexpectedExit: (Int) -> Unit = {},
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writeMutex = Mutex()
    private val framer = framerFactory(scope) { msg ->
        Log.d(TAG, msg)
    }

    @Volatile
    private var process: Process? = null
    @Volatile
    private var stdinStream: OutputStream? = null
    @Volatile
    private var stopped = false
    private var readJob: Job? = null

    fun start() {
        val apkPath = context.packageCodePath
        val cmd = "CLASSPATH='$apkPath' exec app_process / dev.antigravity.fidokey.transport.usb.HidgRelayMain '$devicePath'"
        Log.d(TAG, "Starting HidgRelayMain on $devicePath")
        val proc = ProcessBuilder("su", "-c", cmd)
            .redirectErrorStream(false)
            .start()
        process = proc
        stdinStream = proc.outputStream

        scope.launch {
            runCatching {
                proc.errorStream.bufferedReader().forEachLine { line ->
                    if (line.isNotBlank() && !stopped) {
                        Log.w(TAG, "relay stderr: $line")
                        onError(line)
                    }
                }
            }
        }

        scope.launch {
            val code = runCatching { proc.waitFor() }.getOrDefault(-1)
            Log.w(TAG, "HidgRelayMain exited with code=$code stopped=$stopped")
            if (!stopped) {
                onUnexpectedExit(code)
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
                if (!stopped) {
                    Log.w(TAG, "readJob stopped: ${e.message}")
                    onError("USB HID 橋接中斷: ${e.message}")
                }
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
        stopped = true
        readJob?.cancel()
        runCatching { stdinStream?.close() }
        val proc = process
        if (proc != null) {
            runCatching {
                proc.destroy()
                if (!proc.waitFor(400, TimeUnit.MILLISECONDS)) {
                    proc.destroyForcibly()
                    proc.waitFor(200, TimeUnit.MILLISECONDS)
                }
            }
        }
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

    companion object {
        private const val TAG = "HidgBridge"
    }
}
