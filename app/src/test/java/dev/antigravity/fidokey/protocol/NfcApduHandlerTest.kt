package dev.antigravity.fidokey.protocol

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class NfcApduHandlerTest {
    private fun createHandler(): NfcApduHandler {
        val store = InMemoryCredentialStore()
        val pin = ClientPinHandler(store)
        val verifier = object : UserPresenceVerifier {
            override suspend fun requestApproval(request: ApprovalRequest): Boolean = true
        }
        return NfcApduHandler(Ctap2Processor(store, pin, verifier), U2fProcessor(store, verifier))
    }

    @Test
    fun selectAidAndShortApduChainingWithGetResponse() = runBlocking {
        val nfc = createHandler()

        // 1. SELECT FIDO AID
        val selectApdu = byteArrayOf(0x00, 0xA4.toByte(), 0x04, 0x00, 0x08) + NfcApduHandler.FIDO_AID + byteArrayOf(0x00)
        val selectResp = nfc.processApdu(selectApdu)
        assertEquals("U2F_V2", String(selectResp.copyOfRange(0, selectResp.size - 2), Charsets.US_ASCII))
        assertEquals(0x90.toByte(), selectResp[selectResp.size - 2])

        // 2. Chained MakeCredential (CLA 0x90 + CLA 0x80) with short Le = 64 to force 61 XX + GET RESPONSE
        val mcParams = Cbor.mapOf(
            Cbor.int(1) to CborValue.CborBytes(ByteArray(32)),
            Cbor.int(2) to Cbor.mapOf(CborValue.CborText("id") to CborValue.CborText("nfc.example")),
            Cbor.int(3) to Cbor.mapOf(
                CborValue.CborText("id") to CborValue.CborBytes(byteArrayOf(1, 2, 3)),
                CborValue.CborText("name") to CborValue.CborText("nfc-user"),
            ),
            Cbor.int(4) to CborValue.CborArray(
                listOf(
                    Cbor.mapOf(
                        CborValue.CborText("type") to CborValue.CborText("public-key"),
                        CborValue.CborText("alg") to Cbor.int(-7),
                    ),
                ),
            ),
        )
        val cmd = byteArrayOf(CtapCmd.MAKE_CREDENTIAL) + Cbor.encode(mcParams)
        val half = cmd.size / 2
        val part1 = byteArrayOf(0x90.toByte(), 0x10, 0x00, 0x00, half.toByte()) + cmd.copyOfRange(0, half)
        val r1 = nfc.processApdu(part1)
        assertEquals(0x90.toByte(), r1[0])
        assertEquals(0x00.toByte(), r1[1])

        val part2Len = cmd.size - half
        val part2 = byteArrayOf(0x80.toByte(), 0x10, 0x00, 0x00, part2Len.toByte()) +
            cmd.copyOfRange(half, cmd.size) + byteArrayOf(64)

        val collected = ByteArrayOutputStream()
        var currentResp = nfc.processApdu(part2)
        while (true) {
            val sw1 = currentResp[currentResp.size - 2]
            val sw2 = currentResp[currentResp.size - 1]
            collected.write(currentResp, 0, currentResp.size - 2)
            if (sw1 == 0x90.toByte() && sw2 == 0x00.toByte()) break
            assertEquals(0x61.toByte(), sw1)
            val getNext = byteArrayOf(0x00, 0xC0.toByte(), 0x00, 0x00, 64)
            currentResp = nfc.processApdu(getNext)
        }
        val full = collected.toByteArray()
        assertTrue(full.size > 100)
        assertEquals(CtapStatus.OK, full[0])
    }
}
