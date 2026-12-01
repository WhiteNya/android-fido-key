package dev.antigravity.fidokey.protocol

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class U2fProcessorTest {
    @Test
    fun u2fVersionRegisterAndAuthenticateRoundTrip() = runBlocking {
        val store = InMemoryCredentialStore()
        val verifier = object : UserPresenceVerifier {
            override suspend fun requestApproval(request: ApprovalRequest): Boolean = true
        }
        val u2f = U2fProcessor(store, verifier)

        val verResp = u2f.processApdu(byteArrayOf(0x00, 0x03, 0x00, 0x00), TransportType.USB)
        assertEquals("U2F_V2", String(verResp.copyOfRange(0, verResp.size - 2), Charsets.US_ASCII))
        assertEquals(0x90.toByte(), verResp[verResp.size - 2])
        assertEquals(0x00.toByte(), verResp[verResp.size - 1])

        val challenge = CtapCrypto.randomBytes(32)
        val appParam = CtapCrypto.sha256("https://u2f.example.com".toByteArray())
        val regData = challenge + appParam
        val regApdu = byteArrayOf(0x00, 0x01, 0x03, 0x00, 0x00, 0x00, 64) + regData
        val regResp = u2f.processApdu(regApdu, TransportType.USB)
        assertEquals(0x90.toByte(), regResp[regResp.size - 2])
        assertEquals(0x05.toByte(), regResp[0])
        val khLen = regResp[66].toInt() and 0xFF
        val keyHandle = regResp.copyOfRange(67, 67 + khLen)

        // Check-only authenticate returns 69 85 (test of user presence required)
        val authData = challenge + appParam + byteArrayOf(khLen.toByte()) + keyHandle
        val checkOnlyApdu = byteArrayOf(0x00, 0x02, 0x07, 0x00, authData.size.toByte()) + authData
        val checkResp = u2f.processApdu(checkOnlyApdu, TransportType.NFC)
        assertEquals(0x69.toByte(), checkResp[0])
        assertEquals(0x85.toByte(), checkResp[1])

        // Enforce user presence authenticate succeeds
        val authApdu = byteArrayOf(0x00, 0x02, 0x03, 0x00, authData.size.toByte()) + authData
        val authResp = u2f.processApdu(authApdu, TransportType.NFC)
        assertTrue(authResp.size > 7)
        assertEquals(0x01.toByte(), authResp[0]) // UP bit
        assertEquals(0x90.toByte(), authResp[authResp.size - 2])
        assertEquals(0x00.toByte(), authResp[authResp.size - 1])
    }
}
