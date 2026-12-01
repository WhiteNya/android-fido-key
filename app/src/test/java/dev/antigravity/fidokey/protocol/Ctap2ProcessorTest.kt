package dev.antigravity.fidokey.protocol

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.interfaces.ECPublicKey

class Ctap2ProcessorTest {
    private fun processor(
        approved: Boolean = true,
        store: InMemoryCredentialStore = InMemoryCredentialStore(),
    ): Triple<Ctap2Processor, InMemoryCredentialStore, ClientPinHandler> {
        val pinHandler = ClientPinHandler(store)
        val verifier = object : UserPresenceVerifier {
            override suspend fun requestApproval(request: ApprovalRequest): Boolean = approved
        }
        return Triple(Ctap2Processor(store, pinHandler, verifier), store, pinHandler)
    }

    @Test
    fun getInfoReturnsExpectedVersionsAaguidAndOptions() = runBlocking {
        val (proc, store, _) = processor()
        val resp = proc.process(byteArrayOf(CtapCmd.GET_INFO), TransportType.USB)
        assertEquals(CtapStatus.OK, resp[0])
        val map = Cbor.decode(resp.copyOfRange(1, resp.size)).asMap()
        val versions = map[1L]!!.asArray().items.map { it.asText() }
        assertTrue(versions.contains("FIDO_2_1"))
        assertTrue(versions.contains("U2F_V2"))
        assertArrayEquals(store.getAaguid(), map[3L]!!.asBytes())
        assertTrue(map[2L]!!.asArray().items.isEmpty())
        assertEquals(null, map[15L])
        val options = map[4L]!!.asMap()
        assertEquals(true, options["rk"]?.asBool())
        assertEquals(true, options["credMgmt"]?.asBool())
        assertEquals(true, options["pinUvAuthToken"]?.asBool())
        assertEquals(false, options["clientPin"]?.asBool())
    }

    @Test
    fun makeCredentialAndGetAssertionDiscoverableAndExcludeList() = runBlocking {
        val (proc, _, _) = processor()
        val clientDataHash = CtapCrypto.sha256("clientData".toByteArray())
        val mcParams = Cbor.mapOf(
            Cbor.int(1) to CborValue.CborBytes(clientDataHash),
            Cbor.int(2) to Cbor.mapOf(
                CborValue.CborText("id") to CborValue.CborText("example.com"),
                CborValue.CborText("name") to CborValue.CborText("Example"),
            ),
            Cbor.int(3) to Cbor.mapOf(
                CborValue.CborText("id") to CborValue.CborBytes(byteArrayOf(1, 2, 3, 4)),
                CborValue.CborText("name") to CborValue.CborText("alice@example.com"),
            ),
            Cbor.int(4) to CborValue.CborArray(
                listOf(
                    Cbor.mapOf(
                        CborValue.CborText("type") to CborValue.CborText("public-key"),
                        CborValue.CborText("alg") to Cbor.int(-7),
                    ),
                ),
            ),
            Cbor.int(7) to Cbor.mapOf(CborValue.CborText("rk") to CborValue.CborBool(true)),
        )
        val mcResp = proc.process(byteArrayOf(CtapCmd.MAKE_CREDENTIAL) + Cbor.encode(mcParams), TransportType.USB)
        assertEquals(CtapStatus.OK, mcResp[0])
        val mcMap = Cbor.decode(mcResp.copyOfRange(1, mcResp.size)).asMap()
        assertEquals("packed", mcMap[1L]?.asText())
        val authData = mcMap[2L]!!.asBytes()
        val credIdLen = ((authData[53].toInt() and 0xFF) shl 8) or (authData[54].toInt() and 0xFF)
        val credId = authData.copyOfRange(55, 55 + credIdLen)

        // Exclude list should reject duplicate registration
        val mcExcluded = Cbor.mapOf(
            *mcParams.entries.entries.map { it.key to it.value }.toTypedArray(),
            Cbor.int(5) to CborValue.CborArray(
                listOf(
                    Cbor.mapOf(
                        CborValue.CborText("type") to CborValue.CborText("public-key"),
                        CborValue.CborText("id") to CborValue.CborBytes(credId),
                    ),
                ),
            ),
        )
        val excludedResp = proc.process(byteArrayOf(CtapCmd.MAKE_CREDENTIAL) + Cbor.encode(mcExcluded), TransportType.USB)
        assertEquals(CtapStatus.ERR_CREDENTIAL_EXCLUDED, excludedResp[0])

        // Discoverable GetAssertion without allowList
        val gaParams = Cbor.mapOf(
            Cbor.int(1) to CborValue.CborText("example.com"),
            Cbor.int(2) to CborValue.CborBytes(clientDataHash),
        )
        val gaResp = proc.process(byteArrayOf(CtapCmd.GET_ASSERTION) + Cbor.encode(gaParams), TransportType.NFC)
        assertEquals(CtapStatus.OK, gaResp[0])
        val gaMap = Cbor.decode(gaResp.copyOfRange(1, gaResp.size)).asMap()
        assertArrayEquals(credId, gaMap[1L]!!.asMap()["id"]!!.asBytes())
        assertEquals("alice@example.com", gaMap[4L]!!.asMap()["name"]!!.asText())
    }

    @Test
    fun userDenialReturnsOperationDenied() = runBlocking {
        val (proc, _, _) = processor(approved = false)
        val mcParams = Cbor.mapOf(
            Cbor.int(1) to CborValue.CborBytes(ByteArray(32)),
            Cbor.int(2) to Cbor.mapOf(CborValue.CborText("id") to CborValue.CborText("deny.test")),
            Cbor.int(3) to Cbor.mapOf(CborValue.CborText("id") to CborValue.CborBytes(byteArrayOf(9))),
            Cbor.int(4) to CborValue.CborArray(
                listOf(
                    Cbor.mapOf(
                        CborValue.CborText("type") to CborValue.CborText("public-key"),
                        CborValue.CborText("alg") to Cbor.int(-7),
                    ),
                ),
            ),
        )
        val resp = proc.process(byteArrayOf(CtapCmd.MAKE_CREDENTIAL) + Cbor.encode(mcParams), TransportType.USB)
        assertEquals(CtapStatus.ERR_OPERATION_DENIED, resp[0])
    }

    @Test
    fun clientPinProtocolV2FullFlowAndCredentialManagement() = runBlocking {
        val (proc, _, _) = processor()

        // 1. Get KeyAgreement
        val kaCmd = Cbor.mapOf(Cbor.int(1) to Cbor.int(2), Cbor.int(2) to Cbor.int(2))
        val kaResp = proc.process(byteArrayOf(CtapCmd.CLIENT_PIN) + Cbor.encode(kaCmd), TransportType.USB)
        assertEquals(CtapStatus.OK, kaResp[0])
        val authKeyCose = Cbor.decode(kaResp.copyOfRange(1, kaResp.size)).asMap()[1L]!!.asMap()
        val authPub = CtapCrypto.coseKeyToPublicKey(authKeyCose)

        // Client ECDH keypair
        val clientKp = CtapCrypto.generateEs256KeyPair()
        val clientCose = CtapCrypto.ecPublicKeyToCoseKey(clientKp.public as ECPublicKey, -25)
        val z = CtapCrypto.ecdhSharedSecret(clientKp.private, authPub)
        val hmacKey = CtapCrypto.hkdfSha256(z, ByteArray(32), "CTAP2 HMAC key".toByteArray(), 32)
        val aesKey = CtapCrypto.hkdfSha256(z, ByteArray(32), "CTAP2 AES key".toByteArray(), 32)

        // 2. Set PIN = "123456"
        val paddedPin = ByteArray(64).also {
            val pin = "123456".toByteArray()
            System.arraycopy(pin, 0, it, 0, pin.size)
        }
        val iv1 = CtapCrypto.randomBytes(16)
        val newPinEnc = iv1 + CtapCrypto.aes256CbcEncrypt(aesKey, iv1, paddedPin)
        val pinAuth = CtapCrypto.hmacSha256(hmacKey, newPinEnc)
        val setPinCmd = Cbor.mapOf(
            Cbor.int(1) to Cbor.int(2),
            Cbor.int(2) to Cbor.int(3),
            Cbor.int(3) to clientCose,
            Cbor.int(4) to CborValue.CborBytes(pinAuth),
            Cbor.int(5) to CborValue.CborBytes(newPinEnc),
        )
        val setResp = proc.process(byteArrayOf(CtapCmd.CLIENT_PIN) + Cbor.encode(setPinCmd), TransportType.USB)
        assertArrayEquals(byteArrayOf(CtapStatus.OK), setResp)

        // 3. MakeCredential without pinUvAuthParam must fail with ERR_PIN_REQUIRED
        val cdh = CtapCrypto.sha256("cdh".toByteArray())
        val mcNoPin = Cbor.mapOf(
            Cbor.int(1) to CborValue.CborBytes(cdh),
            Cbor.int(2) to Cbor.mapOf(CborValue.CborText("id") to CborValue.CborText("pin.example")),
            Cbor.int(3) to Cbor.mapOf(
                CborValue.CborText("id") to CborValue.CborBytes(byteArrayOf(7, 8)),
                CborValue.CborText("name") to CborValue.CborText("bob"),
            ),
            Cbor.int(4) to CborValue.CborArray(
                listOf(
                    Cbor.mapOf(
                        CborValue.CborText("type") to CborValue.CborText("public-key"),
                        CborValue.CborText("alg") to Cbor.int(-7),
                    ),
                ),
            ),
            Cbor.int(7) to Cbor.mapOf(CborValue.CborText("rk") to CborValue.CborBool(true)),
        )
        assertEquals(
            CtapStatus.ERR_PIN_REQUIRED,
            proc.process(byteArrayOf(CtapCmd.MAKE_CREDENTIAL) + Cbor.encode(mcNoPin), TransportType.USB)[0],
        )

        // 4. Wrong PIN decrements retries
        val wrongHash = CtapCrypto.sha256("wrong".toByteArray()).copyOf(16)
        val ivBad = CtapCrypto.randomBytes(16)
        val badHashEnc = ivBad + CtapCrypto.aes256CbcEncrypt(aesKey, ivBad, wrongHash)
        val badTokenCmd = Cbor.mapOf(
            Cbor.int(1) to Cbor.int(2),
            Cbor.int(2) to Cbor.int(9),
            Cbor.int(3) to clientCose,
            Cbor.int(6) to CborValue.CborBytes(badHashEnc),
            Cbor.int(9) to Cbor.int(PinPermissions.MC or PinPermissions.GA or PinPermissions.CM),
        )
        assertEquals(
            CtapStatus.ERR_PIN_INVALID,
            proc.process(byteArrayOf(CtapCmd.CLIENT_PIN) + Cbor.encode(badTokenCmd), TransportType.USB)[0],
        )
        val retriesResp = proc.process(
            byteArrayOf(CtapCmd.CLIENT_PIN) + Cbor.encode(Cbor.mapOf(Cbor.int(2) to Cbor.int(1))),
            TransportType.USB,
        )
        assertEquals(7L, Cbor.decode(retriesResp.copyOfRange(1, retriesResp.size)).asMap()[3L]?.asLong())

        // 5. Re-fetch KeyAgreement after failed PIN, get valid token, register & enumerate & delete
        val ka2 = Cbor.decode(
            proc.process(byteArrayOf(CtapCmd.CLIENT_PIN) + Cbor.encode(kaCmd), TransportType.USB).drop(1).toByteArray(),
        ).asMap()[1L]!!.asMap()
        val z2 = CtapCrypto.ecdhSharedSecret(clientKp.private, CtapCrypto.coseKeyToPublicKey(ka2))
        val aesKey2 = CtapCrypto.hkdfSha256(z2, ByteArray(32), "CTAP2 AES key".toByteArray(), 32)
        val goodHash = CtapCrypto.sha256("123456".toByteArray()).copyOf(16)
        val iv2 = CtapCrypto.randomBytes(16)
        val goodHashEnc = iv2 + CtapCrypto.aes256CbcEncrypt(aesKey2, iv2, goodHash)
        val tokenCmd = Cbor.mapOf(
            Cbor.int(1) to Cbor.int(2),
            Cbor.int(2) to Cbor.int(9),
            Cbor.int(3) to clientCose,
            Cbor.int(6) to CborValue.CborBytes(goodHashEnc),
            Cbor.int(9) to Cbor.int(PinPermissions.MC or PinPermissions.GA or PinPermissions.CM),
        )
        val tokenResp = proc.process(byteArrayOf(CtapCmd.CLIENT_PIN) + Cbor.encode(tokenCmd), TransportType.USB)
        assertEquals(CtapStatus.OK, tokenResp[0])
        val encToken = Cbor.decode(tokenResp.copyOfRange(1, tokenResp.size)).asMap()[2L]!!.asBytes()
        val pinToken = CtapCrypto.aes256CbcDecrypt(aesKey2, encToken.copyOfRange(0, 16), encToken.copyOfRange(16, encToken.size))

        val mcWithPin = Cbor.mapOf(
            *mcNoPin.entries.entries.map { it.key to it.value }.toTypedArray(),
            Cbor.int(8) to CborValue.CborBytes(CtapCrypto.hmacSha256(pinToken, cdh)),
            Cbor.int(9) to Cbor.int(2),
        )
        val mcOk = proc.process(byteArrayOf(CtapCmd.MAKE_CREDENTIAL) + Cbor.encode(mcWithPin), TransportType.USB)
        assertEquals(CtapStatus.OK, mcOk[0])

        // Enumerate via CredentialManagement
        val metaCmd = Cbor.mapOf(
            Cbor.int(1) to Cbor.int(1),
            Cbor.int(3) to Cbor.int(2),
            Cbor.int(4) to CborValue.CborBytes(CtapCrypto.hmacSha256(pinToken, byteArrayOf(0x01))),
        )
        val metaResp = proc.process(byteArrayOf(CtapCmd.CREDENTIAL_MANAGEMENT) + Cbor.encode(metaCmd), TransportType.USB)
        assertEquals(CtapStatus.OK, metaResp[0])
        assertEquals(1L, Cbor.decode(metaResp.copyOfRange(1, metaResp.size)).asMap()[1L]?.asLong())
    }

    @Test
    fun zeroLengthPinUvAuthParamReturnsPinNotSetOrPinInvalidAfterUp() = runBlocking {
        val (proc, _, pinHandler) = processor(approved = true)
        val mcZeroPin = Cbor.mapOf(
            Cbor.int(1) to CborValue.CborBytes(ByteArray(32)),
            Cbor.int(2) to Cbor.mapOf(CborValue.CborText("id") to CborValue.CborText("zero.test")),
            Cbor.int(3) to Cbor.mapOf(CborValue.CborText("id") to CborValue.CborBytes(byteArrayOf(1))),
            Cbor.int(4) to CborValue.CborArray(
                listOf(
                    Cbor.mapOf(
                        CborValue.CborText("type") to CborValue.CborText("public-key"),
                        CborValue.CborText("alg") to Cbor.int(-7),
                    ),
                ),
            ),
            Cbor.int(8) to CborValue.CborBytes(ByteArray(0)),
            Cbor.int(9) to Cbor.int(2),
        )
        assertEquals(
            CtapStatus.ERR_PIN_NOT_SET,
            proc.process(byteArrayOf(CtapCmd.MAKE_CREDENTIAL) + Cbor.encode(mcZeroPin), TransportType.USB)[0],
        )

        pinHandler.setLocalPin("1234")
        assertEquals(
            CtapStatus.ERR_PIN_INVALID,
            proc.process(byteArrayOf(CtapCmd.MAKE_CREDENTIAL) + Cbor.encode(mcZeroPin), TransportType.USB)[0],
        )
    }
}
