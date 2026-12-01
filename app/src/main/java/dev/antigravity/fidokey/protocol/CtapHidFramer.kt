package dev.antigravity.fidokey.protocol

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream

class CtapHidFramer(
    private val ctap2Processor: Ctap2Processor,
    private val u2fProcessor: U2fProcessor,
    private val onWink: () -> Unit = {},
    private val onCancel: () -> Unit = {},
    private val keepaliveIntervalMs: Long = 100L,
    private val commandScope: CoroutineScope? = null,
    private val onLog: (String) -> Unit = {},
) {
    private var nextCid: Int = 1

    private var activeCid: Int = 0
    private var activeCmd: Int = 0
    private var expectedLen: Int = 0
    private var expectedSeq: Int = 0
    private var buffer = ByteArrayOutputStream()

    @Volatile
    private var activeCommandJob: Job? = null
    @Volatile
    private var activeCommandCid: Int = 0

    suspend fun onPacketReceived(packet: ByteArray, sendPacket: suspend (ByteArray) -> Unit) {
        if (packet.size != PACKET_SIZE) return
        val cid = readIntBe(packet, 0)
        if (cid == 0) {
            sendError(cid, ERR_INVALID_CHANNEL, sendPacket)
            return
        }

        val byte4 = packet[4].toInt() and 0xFF
        val isInit = (byte4 and 0x80) != 0

        if (isInit) {
            val cmd = byte4
            if (cmd == CMD_CANCEL) {
                onLog("RX CTAPHID_CANCEL cid=0x${cid.toUInt().toString(16)}")
                if (activeCid == cid) {
                    resetAssembly()
                }
                if (activeCommandCid == cid || activeCommandCid == 0) {
                    activeCommandJob?.cancel()
                    activeCommandJob = null
                    activeCommandCid = 0
                    onCancel()
                }
                return
            }
            if (cid == CID_BROADCAST && cmd != CMD_INIT) {
                sendError(cid, ERR_INVALID_CHANNEL, sendPacket)
                return
            }
            val busyCid = when {
                activeCid != 0 -> activeCid
                activeCommandJob?.isActive == true -> activeCommandCid
                else -> 0
            }
            if (busyCid != 0 && busyCid != cid && cmd != CMD_INIT) {
                sendError(cid, ERR_CHANNEL_BUSY, sendPacket)
                return
            }

            val bcnt = ((packet[5].toInt() and 0xFF) shl 8) or (packet[6].toInt() and 0xFF)
            if (bcnt > MAX_PAYLOAD_SIZE) {
                sendError(cid, ERR_INVALID_LEN, sendPacket)
                return
            }
            if (cmd == CMD_INIT && cid != CID_BROADCAST && activeCid == cid) {
                resetAssembly()
            }

            val firstChunkLen = minOf(bcnt, INIT_DATA_SIZE)
            val initPayload = packet.copyOfRange(7, 7 + firstChunkLen)
            if (firstChunkLen == bcnt) {
                resetAssembly()
                dispatchCommand(cid, cmd, initPayload, sendPacket)
            } else {
                activeCid = cid
                activeCmd = cmd
                expectedLen = bcnt
                expectedSeq = 0
                buffer = ByteArrayOutputStream(bcnt)
                buffer.write(initPayload)
            }
        } else {
            val seq = byte4
            if (activeCid == 0 || cid != activeCid) {
                return
            }
            if (seq != expectedSeq) {
                resetAssembly()
                sendError(cid, ERR_INVALID_SEQ, sendPacket)
                return
            }
            val remaining = expectedLen - buffer.size()
            val chunkLen = minOf(remaining, CONT_DATA_SIZE)
            buffer.write(packet, 5, chunkLen)
            expectedSeq++

            if (buffer.size() >= expectedLen) {
                val cmd = activeCmd
                val fullPayload = buffer.toByteArray()
                resetAssembly()
                dispatchCommand(cid, cmd, fullPayload, sendPacket)
            }
        }
    }

    private fun resetAssembly() {
        activeCid = 0
        activeCmd = 0
        expectedLen = 0
        expectedSeq = 0
        buffer = ByteArrayOutputStream()
    }

    private suspend fun dispatchCommand(
        cid: Int,
        cmd: Int,
        payload: ByteArray,
        sendPacket: suspend (ByteArray) -> Unit,
    ) {
        onLog("RX cmd=0x${cmd.toString(16)} cid=0x${cid.toUInt().toString(16)} len=${payload.size}")
        when (cmd) {
            CMD_INIT -> {
                if (payload.size != 8) {
                    sendError(cid, ERR_INVALID_LEN, sendPacket)
                    return
                }
                val allocatedCid = if (cid == CID_BROADCAST) allocateCid() else cid
                val resp = ByteArrayOutputStream(17).apply {
                    write(payload) // 8-byte nonce
                    write(intToBe(allocatedCid))
                    write(2) // CTAPHID protocol version
                    write(1) // major
                    write(0) // minor
                    write(0) // build
                    write(0x05) // CAPABILITY_WINK (0x01) | CAPABILITY_CBOR (0x04); MSG (U2F) supported
                }.toByteArray()
                sendMessage(cid, CMD_INIT, resp, sendPacket)
            }

            CMD_PING -> sendMessage(cid, CMD_PING, payload, sendPacket)

            CMD_WINK -> {
                onWink()
                sendMessage(cid, CMD_WINK, ByteArray(0), sendPacket)
            }

            CMD_MSG -> launchOrRunCommand(cid, CMD_MSG, sendPacket) {
                val resp = runWithKeepalive(cid, sendPacket) {
                    u2fProcessor.processApdu(payload, TransportType.USB)
                }
                sendMessage(cid, CMD_MSG, resp, sendPacket)
            }

            CMD_CBOR -> launchOrRunCommand(cid, CMD_CBOR, sendPacket) {
                val ctapCmdHex = payload.firstOrNull()?.let { "0x${(it.toInt() and 0xFF).toString(16)}" } ?: "empty"
                onLog("CTAP2 req $ctapCmdHex len=${payload.size}")
                val resp = runWithKeepalive(cid, sendPacket) {
                    ctap2Processor.process(payload, TransportType.USB)
                }
                val statusHex = resp.firstOrNull()?.let { "0x${(it.toInt() and 0xFF).toString(16)}" } ?: "empty"
                onLog("CTAP2 resp $ctapCmdHex -> status=$statusHex len=${resp.size}")
                sendMessage(cid, CMD_CBOR, resp, sendPacket)
            }

            else -> sendError(cid, ERR_INVALID_CMD, sendPacket)
        }
    }

    private suspend fun launchOrRunCommand(
        cid: Int,
        cmd: Int,
        sendPacket: suspend (ByteArray) -> Unit,
        block: suspend () -> Unit,
    ) {
        val scope = commandScope
        if (scope == null) {
            block()
            return
        }
        activeCommandCid = cid
        activeCommandJob = scope.launch {
            try {
                block()
            } catch (_: CancellationException) {
                if (cmd == CMD_CBOR) {
                    runCatching {
                        sendMessage(cid, CMD_CBOR, byteArrayOf(CtapStatus.ERR_KEEPALIVE_CANCEL), sendPacket)
                    }
                }
            } finally {
                if (activeCommandCid == cid) {
                    activeCommandCid = 0
                    activeCommandJob = null
                }
            }
        }
    }

    private suspend fun <T> runWithKeepalive(
        cid: Int,
        sendPacket: suspend (ByteArray) -> Unit,
        block: suspend () -> T,
    ): T = coroutineScope {
        val ticker = launch {
            while (isActive) {
                delay(keepaliveIntervalMs)
                sendMessage(cid, CMD_KEEPALIVE, byteArrayOf(KEEPALIVE_UPNEEDED), sendPacket)
            }
        }
        try {
            block()
        } finally {
            ticker.cancel()
        }
    }

    private suspend fun sendError(cid: Int, errCode: Byte, sendPacket: suspend (ByteArray) -> Unit) {
        sendMessage(cid, CMD_ERROR, byteArrayOf(errCode), sendPacket)
    }

    private suspend fun sendMessage(
        cid: Int,
        cmd: Int,
        payload: ByteArray,
        sendPacket: suspend (ByteArray) -> Unit,
    ) {
        val cidBytes = intToBe(cid)
        val firstPkt = ByteArray(PACKET_SIZE)
        System.arraycopy(cidBytes, 0, firstPkt, 0, 4)
        firstPkt[4] = cmd.toByte()
        firstPkt[5] = ((payload.size ushr 8) and 0xFF).toByte()
        firstPkt[6] = (payload.size and 0xFF).toByte()

        val firstChunk = minOf(payload.size, INIT_DATA_SIZE)
        if (firstChunk > 0) {
            System.arraycopy(payload, 0, firstPkt, 7, firstChunk)
        }
        sendPacket(firstPkt)

        var offset = firstChunk
        var seq = 0
        while (offset < payload.size) {
            val contPkt = ByteArray(PACKET_SIZE)
            System.arraycopy(cidBytes, 0, contPkt, 0, 4)
            contPkt[4] = (seq and 0x7F).toByte()
            val chunk = minOf(payload.size - offset, CONT_DATA_SIZE)
            System.arraycopy(payload, offset, contPkt, 5, chunk)
            sendPacket(contPkt)
            offset += chunk
            seq++
        }
    }

    private fun allocateCid(): Int {
        var candidate = nextCid++
        if (candidate == 0 || candidate == CID_BROADCAST) {
            nextCid = 1
            candidate = nextCid++
        }
        return candidate
    }

    private fun readIntBe(b: ByteArray, offset: Int): Int =
        ((b[offset].toInt() and 0xFF) shl 24) or
            ((b[offset + 1].toInt() and 0xFF) shl 16) or
            ((b[offset + 2].toInt() and 0xFF) shl 8) or
            (b[offset + 3].toInt() and 0xFF)

    private fun intToBe(v: Int): ByteArray = byteArrayOf(
        ((v ushr 24) and 0xFF).toByte(),
        ((v ushr 16) and 0xFF).toByte(),
        ((v ushr 8) and 0xFF).toByte(),
        (v and 0xFF).toByte(),
    )

    companion object {
        const val PACKET_SIZE = 64
        const val INIT_DATA_SIZE = 57
        const val CONT_DATA_SIZE = 59
        const val MAX_PAYLOAD_SIZE = 7609
        const val CID_BROADCAST = -1

        const val CMD_PING = 0x81
        const val CMD_MSG = 0x83
        const val CMD_INIT = 0x86
        const val CMD_WINK = 0x88
        const val CMD_CBOR = 0x90
        const val CMD_CANCEL = 0x91
        const val CMD_KEEPALIVE = 0xBB
        const val CMD_ERROR = 0xBF

        const val KEEPALIVE_PROCESSING: Byte = 0x01
        const val KEEPALIVE_UPNEEDED: Byte = 0x02

        const val ERR_INVALID_CMD: Byte = 0x01
        const val ERR_INVALID_PAR: Byte = 0x02
        const val ERR_INVALID_LEN: Byte = 0x03
        const val ERR_INVALID_SEQ: Byte = 0x04
        const val ERR_CHANNEL_BUSY: Byte = 0x06
        const val ERR_INVALID_CHANNEL: Byte = 0x0B
    }
}
