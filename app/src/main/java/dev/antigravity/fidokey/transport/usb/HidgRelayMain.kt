package dev.antigravity.fidokey.transport.usb

import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import java.io.FileDescriptor
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.system.exitProcess

/**
 * Executed under KernelSU root (`u:r:ksu:s0`) via `app_process` so SELinux Enforcing
 * stays intact while granting raw binary read/write access to `/dev/hidg0`.
 *
 * Uses O_NONBLOCK single-FD I/O so no thread ever blocks inside Linux 6.1 `f_hidg_read()`
 * wait queues (`prepare_to_wait_event` / `list_del corruption` panic on USB disconnect).
 */
object HidgRelayMain {
    private const val PACKET_SIZE = 64
    private const val READ_POLL_MS = 5L
    private const val WRITE_RETRY_MS = 2L
    private const val MAX_WRITE_RETRIES = 200
    const val EXIT_REOPEN_NEEDED = 10

    private val fdClosed = AtomicBoolean(false)

    @JvmStatic
    fun main(args: Array<String>) {
        val devicePath = args.firstOrNull() ?: "/dev/hidg0"
        val deviceFd = openWithRetry(devicePath)
        val initialStat = runCatching { Os.stat(devicePath) }.getOrNull()

        val pipeOut = FileOutputStream(FileDescriptor.out)
        val pipeIn = FileInputStream(FileDescriptor.`in`)

        val shuttingDown = AtomicBoolean(false)

        // Watchdog detects /dev/hidg0 node replacement (inode/rdev change) on USB replug
        if (initialStat != null) {
            thread(name = "hidg-watchdog", isDaemon = true) {
                while (!shuttingDown.get()) {
                    try {
                        Thread.sleep(500L)
                        if (shuttingDown.get()) break
                        val cur = Os.stat(devicePath)
                        if (cur.st_ino != initialStat.st_ino || cur.st_rdev != initialStat.st_rdev) {
                            System.err.println("HidgRelayMain: $devicePath replaced (ino ${initialStat.st_ino} -> ${cur.st_ino}), reopening")
                            shuttingDown.set(true)
                            Thread.sleep(20L)
                            closeDeviceFd(deviceFd)
                            exitProcess(EXIT_REOPEN_NEEDED)
                        }
                    } catch (e: Exception) {
                        if (!shuttingDown.get()) {
                            System.err.println("HidgRelayMain: $devicePath stat failed: ${e.message}")
                            shuttingDown.set(true)
                            runCatching { Thread.sleep(20L) }
                            closeDeviceFd(deviceFd)
                            exitProcess(EXIT_REOPEN_NEEDED)
                        }
                        break
                    }
                }
            }
        }

        // Host -> Device (/dev/hidg0 -> stdout) using non-blocking Os.read
        val readerThread = thread(name = "hidg-reader", isDaemon = true) {
            val buf = ByteArray(PACKET_SIZE)
            try {
                while (!shuttingDown.get()) {
                    val n = try {
                        Os.read(deviceFd, buf, 0, PACKET_SIZE)
                    } catch (e: ErrnoException) {
                        if (e.errno == OsConstants.EAGAIN ||
                            e.errno == OsConstants.EINTR
                        ) {
                            Thread.sleep(READ_POLL_MS)
                            continue
                        }
                        if (!shuttingDown.get()) {
                            System.err.println("HidgRelayMain reader errno=${e.errno}: ${e.message}")
                            shuttingDown.set(true)
                            closeDeviceFd(deviceFd)
                            exitProcess(EXIT_REOPEN_NEEDED)
                        }
                        break
                    }
                    if (n <= 0) {
                        if (!shuttingDown.get()) {
                            System.err.println("HidgRelayMain: EOF reading $devicePath")
                            shuttingDown.set(true)
                            closeDeviceFd(deviceFd)
                            exitProcess(EXIT_REOPEN_NEEDED)
                        }
                        break
                    }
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
            } catch (_: InterruptedException) {
                // Clean shutdown
            } catch (e: Exception) {
                if (!shuttingDown.get()) {
                    System.err.println("HidgRelayMain reader stopped: ${e.message}")
                    shuttingDown.set(true)
                    closeDeviceFd(deviceFd)
                    exitProcess(EXIT_REOPEN_NEEDED)
                }
            } finally {
                closeDeviceFd(deviceFd)
            }
        }

        // Device -> Host (stdin -> /dev/hidg0) using non-blocking Os.write
        val inBuf = ByteArray(PACKET_SIZE)
        try {
            while (!shuttingDown.get()) {
                if (!readExact(pipeIn, inBuf)) break
                writeNonBlocking(deviceFd, inBuf, shuttingDown)
            }
        } catch (e: ErrnoException) {
            if (!shuttingDown.get()) {
                System.err.println("HidgRelayMain writer errno=${e.errno}: ${e.message}")
                shuttingDown.set(true)
                closeDeviceFd(deviceFd)
                exitProcess(EXIT_REOPEN_NEEDED)
            }
        } catch (e: Exception) {
            if (!shuttingDown.get()) {
                System.err.println("HidgRelayMain writer stopped: ${e.message}")
                shuttingDown.set(true)
                closeDeviceFd(deviceFd)
                exitProcess(EXIT_REOPEN_NEEDED)
            }
        } finally {
            shuttingDown.set(true)
            readerThread.interrupt()
            runCatching { readerThread.join(100L) }
            closeDeviceFd(deviceFd)
            exitProcess(0)
        }
    }

    private fun writeNonBlocking(
        fd: FileDescriptor,
        data: ByteArray,
        shuttingDown: AtomicBoolean,
    ) {
        var offset = 0
        var retries = 0
        while (offset < PACKET_SIZE && !shuttingDown.get()) {
            try {
                val written = Os.write(fd, data, offset, PACKET_SIZE - offset)
                if (written <= 0) {
                    throw ErrnoException("write", OsConstants.EIO)
                }
                offset += written
                retries = 0
            } catch (e: ErrnoException) {
                if (e.errno == OsConstants.EAGAIN ||
                    e.errno == OsConstants.EINTR
                ) {
                    retries++
                    if (retries >= MAX_WRITE_RETRIES) {
                        throw e
                    }
                    Thread.sleep(WRITE_RETRY_MS)
                } else {
                    throw e
                }
            }
        }
    }

    private fun closeDeviceFd(fd: FileDescriptor) {
        if (fdClosed.compareAndSet(false, true)) {
            runCatching { Os.close(fd) }
        }
    }

    private fun openWithRetry(
        devicePath: String,
        maxAttempts: Int = 30,
        delayMs: Long = 150L,
    ): FileDescriptor {
        var lastError: Exception? = null
        val flags = OsConstants.O_RDWR or OsConstants.O_NONBLOCK
        repeat(maxAttempts) { attempt ->
            try {
                return Os.open(devicePath, flags, 0)
            } catch (e: Exception) {
                lastError = e
                if (attempt + 1 < maxAttempts) {
                    Thread.sleep(delayMs)
                }
            }
        }
        System.err.println("HidgRelayMain: cannot open $devicePath: ${lastError?.message}")
        exitProcess(2)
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
