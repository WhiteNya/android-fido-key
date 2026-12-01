package dev.antigravity.fidokey.protocol

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.concurrent.CopyOnWriteArrayList

class CtapHidFramerTest {
    private fun createFramer(
        delayMs: Long = 0L,
        keepaliveMs: Long = 20L,
        commandScope: CoroutineScope? = null,
    ): CtapHidFramer {
        val store = InMemoryCredentialStore()
        val pin = ClientPinHandler(store)
        val verifier = object : UserPresenceVerifier {
            override suspend fun requestApproval(request: ApprovalRequest): Boolean {
                if (delayMs > 0) delay(delayMs)
                return true
            }
        }
        val ctap2 = Ctap2Processor(store, pin, verifier)
        val u2f = U2fProcessor(store, verifier)
        return CtapHidFramer(
            ctap2,
            u2f,
            keepaliveIntervalMs = keepaliveMs,
            commandScope = commandScope,
        )
    }

    @Test
    fun initAllocatesCidAndMultiPacketPingRoundTrips() = runBlocking {
        val framer = createFramer()
        val out = mutableListOf<ByteArray>()

        // CTAPHID_INIT on broadcast CID
        val nonce = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)
        val initPkt = ByteArray(64).apply {
            fill(0xFF.toByte(), 0, 4)
            this[4] = CtapHidFramer.CMD_INIT.toByte()
            this[5] = 0
            this[6] = 8
            System.arraycopy(nonce, 0, this, 7, 8)
        }
        framer.onPacketReceived(initPkt) { out.add(it) }
        assertEquals(1, out.size)
        val initResp = out[0]
        assertEquals(CtapHidFramer.CMD_INIT.toByte(), initResp[4])
        assertArrayEquals(nonce, initResp.copyOfRange(7, 15))
        val cidBytes = initResp.copyOfRange(15, 19)

        // Multi-packet PING (120 bytes -> 1 INIT + 2 CONT packets)
        out.clear()
        val pingPayload = ByteArray(120) { (it * 3).toByte() }
        val p0 = ByteArray(64).apply {
            System.arraycopy(cidBytes, 0, this, 0, 4)
            this[4] = CtapHidFramer.CMD_PING.toByte()
            this[5] = 0
            this[6] = 120
            System.arraycopy(pingPayload, 0, this, 7, 57)
        }
        val p1 = ByteArray(64).apply {
            System.arraycopy(cidBytes, 0, this, 0, 4)
            this[4] = 0
            System.arraycopy(pingPayload, 57, this, 5, 59)
        }
        val p2 = ByteArray(64).apply {
            System.arraycopy(cidBytes, 0, this, 0, 4)
            this[4] = 1
            System.arraycopy(pingPayload, 116, this, 5, 4)
        }
        framer.onPacketReceived(p0) { out.add(it) }
        framer.onPacketReceived(p1) { out.add(it) }
        assertEquals(0, out.size)
        framer.onPacketReceived(p2) { out.add(it) }

        assertEquals(3, out.size)
        val reassembled = ByteArrayOutputStream().apply {
            write(out[0], 7, 57)
            write(out[1], 5, 59)
            write(out[2], 5, 4)
        }.toByteArray()
        assertArrayEquals(pingPayload, reassembled)
    }

    @Test
    fun emitsKeepaliveWhileWaitingForApprovalAndSegmentsGetInfo() = runBlocking {
        val framer = createFramer(delayMs = 70L, keepaliveMs = 20L)
        val out = mutableListOf<ByteArray>()
        val cid = byteArrayOf(0, 0, 0, 1)

        // Send MakeCredential to trigger keepalive while verifier sleeps 70ms
        val mcParams = Cbor.mapOf(
            Cbor.int(1) to CborValue.CborBytes(ByteArray(32)),
            Cbor.int(2) to Cbor.mapOf(CborValue.CborText("id") to CborValue.CborText("keepalive.test")),
            Cbor.int(3) to Cbor.mapOf(CborValue.CborText("id") to CborValue.CborBytes(byteArrayOf(1, 2))),
            Cbor.int(4) to CborValue.CborArray(
                listOf(
                    Cbor.mapOf(
                        CborValue.CborText("type") to CborValue.CborText("public-key"),
                        CborValue.CborText("alg") to Cbor.int(-7),
                    ),
                ),
            ),
        )
        val cmdPayload = byteArrayOf(CtapCmd.MAKE_CREDENTIAL) + Cbor.encode(mcParams)
        // Segment cmdPayload across packets
        val p0 = ByteArray(64).apply {
            System.arraycopy(cid, 0, this, 0, 4)
            this[4] = CtapHidFramer.CMD_CBOR.toByte()
            this[5] = ((cmdPayload.size ushr 8) and 0xFF).toByte()
            this[6] = (cmdPayload.size and 0xFF).toByte()
            System.arraycopy(cmdPayload, 0, this, 7, minOf(57, cmdPayload.size))
        }
        framer.onPacketReceived(p0) { out.add(it) }
        var offset = minOf(57, cmdPayload.size)
        var seq = 0
        while (offset < cmdPayload.size) {
            val chunk = minOf(59, cmdPayload.size - offset)
            val pk = ByteArray(64).apply {
                System.arraycopy(cid, 0, this, 0, 4)
                this[4] = seq.toByte()
                System.arraycopy(cmdPayload, offset, this, 5, chunk)
            }
            framer.onPacketReceived(pk) { out.add(it) }
            offset += chunk
            seq++
        }

        assertTrue(out.any { it[4] == CtapHidFramer.CMD_KEEPALIVE.toByte() && it[7] == CtapHidFramer.KEEPALIVE_UPNEEDED })
        assertTrue(out.any { it[4] == CtapHidFramer.CMD_CBOR.toByte() })
    }

    @Test
    fun asyncCommandScopeCancelsPendingApprovalOnCtapHidCancel() = runBlocking {
        val cmdScope = CoroutineScope(SupervisorJob())
        try {
            val framer = createFramer(delayMs = 5_000L, keepaliveMs = 20L, commandScope = cmdScope)
            val out = CopyOnWriteArrayList<ByteArray>()
            val cid = byteArrayOf(0, 0, 0, 2)

            val mcParams = Cbor.mapOf(
                Cbor.int(1) to CborValue.CborBytes(ByteArray(32)),
                Cbor.int(2) to Cbor.mapOf(CborValue.CborText("id") to CborValue.CborText("cancel.test")),
                Cbor.int(3) to Cbor.mapOf(CborValue.CborText("id") to CborValue.CborBytes(byteArrayOf(1))),
                Cbor.int(4) to CborValue.CborArray(
                    listOf(
                        Cbor.mapOf(
                            CborValue.CborText("type") to CborValue.CborText("public-key"),
                            CborValue.CborText("alg") to Cbor.int(-7),
                        ),
                    ),
                ),
            )
            val cmdPayload = byteArrayOf(CtapCmd.MAKE_CREDENTIAL) + Cbor.encode(mcParams)
            var offset = 0
            val firstChunk = minOf(57, cmdPayload.size)
            val p0 = ByteArray(64).apply {
                System.arraycopy(cid, 0, this, 0, 4)
                this[4] = CtapHidFramer.CMD_CBOR.toByte()
                this[5] = ((cmdPayload.size ushr 8) and 0xFF).toByte()
                this[6] = (cmdPayload.size and 0xFF).toByte()
                System.arraycopy(cmdPayload, 0, this, 7, firstChunk)
            }
            framer.onPacketReceived(p0) { out.add(it) }
            offset += firstChunk
            var seq = 0
            while (offset < cmdPayload.size) {
                val chunk = minOf(59, cmdPayload.size - offset)
                val pk = ByteArray(64).apply {
                    System.arraycopy(cid, 0, this, 0, 4)
                    this[4] = seq.toByte()
                    System.arraycopy(cmdPayload, offset, this, 5, chunk)
                }
                framer.onPacketReceived(pk) { out.add(it) }
                offset += chunk
                seq++
            }

            delay(40L)
            val cancelPkt = ByteArray(64).apply {
                System.arraycopy(cid, 0, this, 0, 4)
                this[4] = CtapHidFramer.CMD_CANCEL.toByte()
            }
            framer.onPacketReceived(cancelPkt) { out.add(it) }
            delay(50L)

            val cborReply = out.firstOrNull { it[4] == CtapHidFramer.CMD_CBOR.toByte() }
            assertTrue(cborReply != null)
            assertEquals(CtapStatus.ERR_KEEPALIVE_CANCEL, cborReply!![7])
        } finally {
            cmdScope.cancel()
        }
    }
}
