package dev.antigravity.fidokey.transport.usb

import android.system.Os
import java.io.FileDescriptor
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.system.exitProcess

/**
 * Executed under KernelSU root (`u:r:ksu:s0`) via `app_process` so SELinux Enforcing
 * stays intact while granting raw binary read/write access to `/dev/hidg0`.
 */
object HidgRelayMain {
    private const val PACKET_SIZE = 64
    const val EXIT_REOPEN_NEEDED = 10

    @JvmStatic
    fun main(args: Array<String>) {
        val devicePath = args.firstOrNull() ?: "/dev/hidg0"
        val devIn = openWithRetry("read", devicePath) { FileInputStream(devicePath) }
        val devOut = openWithRetry("write", devicePath) { FileOutputStream(devicePath) }
        val initialStat = runCatching { Os.stat(devicePath) }.getOrNull()

        val pipeOut = FileOutputStream(FileDescriptor.out)
        val pipeIn = FileInputStream(FileDescriptor.`in`)

        val shuttingDown = AtomicBoolean(false)

        // Watchdog detects /dev/hidg0 node replacement (inode/rdev change) on USB replug
        if (initialStat != null) {
            thread(name = "hidg-watchdog", isDaemon = true) {
                while (!shuttingDown.get()) {
                    try {
                        Thread.sleep(1000L)
                        if (shuttingDown.get()) break
                        val cur = Os.stat(devicePath)
                        if (cur.st_ino != initialStat.st_ino || cur.st_rdev != initialStat.st_rdev) {
                            System.err.println("HidgRelayMain: $devicePath replaced (ino ${initialStat.st_ino} -> ${cur.st_ino}), reopening")
                            shuttingDown.set(true)
                            runCatching { devIn.close() }
                            runCatching { devOut.close() }
                            exitProcess(EXIT_REOPEN_NEEDED)
                        }
                    } catch (e: Exception) {
                        if (!shuttingDown.get()) {
                            System.err.println("HidgRelayMain: $devicePath stat failed: ${e.message}")
                            shuttingDown.set(true)
                            runCatching { devIn.close() }
                            runCatching { devOut.close() }
                            exitProcess(EXIT_REOPEN_NEEDED)
                        }
                        break
                    }
                }
            }
        }

        // Host -> Device (/dev/hidg0 -> stdout)
        val readerThread = thread(name = "hidg-reader", isDaemon = true) {
            val buf = ByteArray(PACKET_SIZE)
            try {
                while (true) {
                    val n = devIn.read(buf)
                    if (n <= 0) break
                    if (n == PACKET_SIZE) {
                        synchronized(pipeOut) {
                            pipeOut.write(buf, 0, PACKET_SIZE)
                            pipeOut.flush()
                        }
                    } else {
                        val padded = ByteArray(PACKET_SIZE)
                        System.arraycopy(buf, 0, padded, 0, minOf(n, PACKET_SIZE))
                        synchronized(pipeOut) {
                            pipeOut.write(padded, 0, PACKET_SIZE)
                            pipeOut.flush()
                        }
                    }
                }
                if (!shuttingDown.get()) {
                    System.err.println("HidgRelayMain: EOF reading $devicePath")
                    exitProcess(EXIT_REOPEN_NEEDED)
                }
            } catch (e: Exception) {
                if (!shuttingDown.get()) {
                    System.err.println("HidgRelayMain reader stopped: ${e.message}")
                    exitProcess(EXIT_REOPEN_NEEDED)
                }
            } finally {
                runCatching { devIn.close() }
            }
            exitProcess(0)
        }

        // Device -> Host (stdin -> /dev/hidg0)
        val inBuf = ByteArray(PACKET_SIZE)
        try {
            while (true) {
                if (!readExact(pipeIn, inBuf)) break
                devOut.write(inBuf, 0, PACKET_SIZE)
                devOut.flush()
            }
        } catch (e: Exception) {
            if (!shuttingDown.get()) {
                System.err.println("HidgRelayMain writer stopped: ${e.message}")
                shuttingDown.set(true)
                runCatching { devOut.close() }
                runCatching { devIn.close() }
                exitProcess(EXIT_REOPEN_NEEDED)
            }
        } finally {
            shuttingDown.set(true)
            runCatching { devOut.close() }
            runCatching { devIn.close() }
            readerThread.interrupt()
            exitProcess(0)
        }
    }

    private fun <T> openWithRetry(
        mode: String,
        devicePath: String,
        maxAttempts: Int = 30,
        delayMs: Long = 150L,
        opener: () -> T,
    ): T {
        var lastError: Exception? = null
        repeat(maxAttempts) { attempt ->
            try {
                return opener()
            } catch (e: Exception) {
                lastError = e
                if (attempt + 1 < maxAttempts) {
                    Thread.sleep(delayMs)
                }
            }
        }
        System.err.println("HidgRelayMain: cannot open $devicePath for $mode: ${lastError?.message}")
        exitProcess(if (mode == "read") 2 else 3)
    }

    private fun readExact(stream: FileInputStream, dest: ByteArray): Boolean {
        var offset = 0
        while (offset < dest.size) {
            val n = stream.read(dest, offset, dest.size - offset)
            if (n <= 0) return false
            offset += n
        }
        return true
    }
}
