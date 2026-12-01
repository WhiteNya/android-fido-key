package dev.antigravity.fidokey.protocol

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

class U2fProcessor(
    private val store: CredentialStore,
    private val upVerifier: UserPresenceVerifier,
) {
    /**
     * Handles raw U2F / CTAP1 APDU: CLA INS P1 P2 [Lc Data] [Le].
     * Always returns payload + 2-byte status word (SW1 SW2).
     */
    suspend fun processApdu(apdu: ByteArray, transport: TransportType): ByteArray {
        if (apdu.size < 4) return sw(0x6700)
        val ins = apdu[1].toInt() and 0xFF
        val p1 = apdu[2].toInt() and 0xFF
        val data = extractApduData(apdu) ?: return sw(0x6700)

        return when (ins) {
            INS_U2F_VERSION -> "U2F_V2".toByteArray(Charsets.US_ASCII) + sw(0x9000)
            INS_U2F_REGISTER -> handleRegister(data, transport)
            INS_U2F_AUTHENTICATE -> handleAuthenticate(p1, data, transport)
            else -> sw(0x6D00) // INS not supported
        }
    }

    private suspend fun handleRegister(data: ByteArray, transport: TransportType): ByteArray {
        if (data.size != 64) return sw(0x6700)
        val challengeParam = data.copyOfRange(0, 32)
        val appParam = data.copyOfRange(32, 64)
        val appHex = appParam.joinToString("") { "%02x".format(it) }.take(12)

        val approved = upVerifier.requestApproval(
            ApprovalRequest(
                action = ApprovalAction.MAKE_CREDENTIAL,
                rpId = "U2F ($appHex...)",
                rpName = null,
                userName = null,
                transport = transport,
            ),
        )
        if (!approved) return sw(0x6985) // Conditions of use not satisfied

        val kp = CtapCrypto.generateEs256KeyPair()
        val keyHandle = CtapCrypto.randomBytes(32)
        val now = System.currentTimeMillis()
        store.saveCredential(
            CredentialRecord(
                credentialId = keyHandle,
                rpId = appParam.joinToString("") { "%02x".format(it) },
                rpName = "U2F Legacy",
                userId = ByteArray(0),
                userName = null,
                userDisplayName = null,
                privateKeyPkcs8 = kp.private.encoded,
                publicKeyX509 = kp.public.encoded,
                signCount = 1L,
                discoverable = false,
                createdAtEpochMs = now,
            ),
        )
        store.recordAudit(AuditEvent(now, transport, "U2F 註冊", appHex, true))

        val rawPub = CtapCrypto.publicKeyToRawUncompressed(kp.public.encoded)
        val signedPayload = byteArrayOf(0x00) + appParam + challengeParam + keyHandle + rawPub
        val sig = CtapCrypto.signEs256(kp.private.encoded, signedPayload)

        // Self-attestation minimal X.509 certificate or self-signed dummy? Wait: U2F requires an X.509 cert in DER format.
        // We can emit a minimal valid DER-encoded self-signed EC certificate generated deterministically around kp.public!
        val certDer = buildMinimalSelfSignedCert(kp.public.encoded, kp.private.encoded)
        val out = ByteArrayOutputStream().apply {
            write(0x05)
            write(rawPub)
            write(keyHandle.size)
            write(keyHandle)
            write(certDer)
            write(sig)
        }
        return out.toByteArray() + sw(0x9000)
    }

    private suspend fun handleAuthenticate(p1: Int, data: ByteArray, transport: TransportType): ByteArray {
        if (data.size < 65) return sw(0x6700)
        val challengeParam = data.copyOfRange(0, 32)
        val appParam = data.copyOfRange(32, 64)
        val khLen = data[64].toInt() and 0xFF
        if (data.size != 65 + khLen) return sw(0x6700)
        val keyHandle = data.copyOfRange(65, 65 + khLen)
        val appHex = appParam.joinToString("") { "%02x".format(it) }

        val record = store.findByCredentialId(keyHandle) ?: return sw(0x6A80)
        val matchesApp = record.rpId == appHex ||
            CtapCrypto.sha256(record.rpId.toByteArray(Charsets.UTF_8)).contentEquals(appParam)
        if (!matchesApp) {
            return sw(0x6A80) // Wrong data / unknown key handle
        }

        if (p1 == 0x07) { // check-only
            return sw(0x6985) // Test of user presence required (indicates valid key handle)
        }
        if (p1 != 0x03 && p1 != 0x08) {
            return sw(0x6A86)
        }

        if (p1 == 0x03) {
            val approved = upVerifier.requestApproval(
                ApprovalRequest(
                    action = ApprovalAction.GET_ASSERTION,
                    rpId = record.rpId,
                    rpName = record.rpName,
                    userName = record.userName,
                    transport = transport,
                ),
            )
            if (!approved) return sw(0x6985)
        }

        val counter = store.incrementSignCount(record.credentialId)
        val counterBytes = ByteBuffer.allocate(4).putInt(counter.toInt()).array()
        val userPresenceByte: Byte = if (p1 == 0x03) 0x01 else 0x00
        val signedPayload = appParam + byteArrayOf(userPresenceByte) + counterBytes + challengeParam
        val sig = CtapCrypto.signEs256(record.privateKeyPkcs8, signedPayload)

        store.recordAudit(AuditEvent(System.currentTimeMillis(), transport, "U2F 驗證", appHex.take(12), true))
        return byteArrayOf(userPresenceByte) + counterBytes + sig + sw(0x9000)
    }

    private fun extractApduData(apdu: ByteArray): ByteArray? {
        if (apdu.size == 4) return ByteArray(0)
        if (apdu.size == 5) return ByteArray(0) // Le only
        val b4 = apdu[4].toInt() and 0xFF
        if (b4 != 0) {
            // Short APDU
            if (apdu.size == 5 + b4 || apdu.size == 6 + b4) {
                return apdu.copyOfRange(5, 5 + b4)
            }
            return null
        }
        // Extended APDU: 00 Lc1 Lc2 Data [Le1 Le2]
        if (apdu.size == 7) return ByteArray(0) // Extended Le only
        if (apdu.size < 7) return null
        val lc = ((apdu[5].toInt() and 0xFF) shl 8) or (apdu[6].toInt() and 0xFF)
        if (apdu.size == 7 + lc || apdu.size == 9 + lc) {
            return apdu.copyOfRange(7, 7 + lc)
        }
        return null
    }

    /**
     * Builds a minimal DER-encoded X.509 v3 self-signed certificate using pure ASN.1 DER
     * so U2F registration responses carry a syntactically valid attestation certificate without BouncyCastle.
     */
    private fun buildMinimalSelfSignedCert(publicKeyX509: ByteArray, privateKeyPkcs8: ByteArray): ByteArray {
        val oidEcdsaWithSha256 = derSeq(derOid(byteArrayOf(0x2A, 0x86.toByte(), 0x48, 0xCE.toByte(), 0x3D, 0x04, 0x03, 0x02)))
        val cn = derSet(derSeq(derOid(byteArrayOf(0x55, 0x04, 0x03)), derUtf8("AndroidFidoKey")))
        val name = derSeq(cn)
        val validity = derSeq(
            derUtcTime("260101000000Z"),
            derUtcTime("491231235959Z"),
        )
        val tbsCert = derSeq(
            derTag(0xA0, derInt(byteArrayOf(0x02))), // v3
            derInt(byteArrayOf(0x01)), // serial
            oidEcdsaWithSha256,
            name, // issuer
            validity,
            name, // subject
            publicKeyX509, // already SubjectPublicKeyInfo DER SEQUENCE
        )
        val sig = CtapCrypto.signEs256(privateKeyPkcs8, tbsCert)
        return derSeq(
            tbsCert,
            oidEcdsaWithSha256,
            derBitString(sig),
        )
    }

    private fun derTag(tag: Int, content: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(tag)
        writeDerLength(out, content.size)
        out.write(content)
        return out.toByteArray()
    }

    private fun derSeq(vararg parts: ByteArray): ByteArray {
        val body = ByteArrayOutputStream().apply { parts.forEach { write(it) } }.toByteArray()
        return derTag(0x30, body)
    }

    private fun derSet(vararg parts: ByteArray): ByteArray {
        val body = ByteArrayOutputStream().apply { parts.forEach { write(it) } }.toByteArray()
        return derTag(0x31, body)
    }

    private fun derOid(bytes: ByteArray): ByteArray = derTag(0x06, bytes)
    private fun derInt(bytes: ByteArray): ByteArray = derTag(0x02, bytes)
    private fun derUtf8(s: String): ByteArray = derTag(0x0C, s.toByteArray(Charsets.UTF_8))
    private fun derUtcTime(s: String): ByteArray = derTag(0x17, s.toByteArray(Charsets.US_ASCII))
    private fun derBitString(bytes: ByteArray): ByteArray = derTag(0x03, byteArrayOf(0x00) + bytes)

    private fun writeDerLength(out: ByteArrayOutputStream, len: Int) {
        when {
            len < 0x80 -> out.write(len)
            len <= 0xFF -> {
                out.write(0x81)
                out.write(len)
            }
            else -> {
                out.write(0x82)
                out.write((len ushr 8) and 0xFF)
                out.write(len and 0xFF)
            }
        }
    }

    private fun sw(code: Int): ByteArray =
        byteArrayOf(((code ushr 8) and 0xFF).toByte(), (code and 0xFF).toByte())

    companion object {
        const val INS_U2F_REGISTER = 0x01
        const val INS_U2F_AUTHENTICATE = 0x02
        const val INS_U2F_VERSION = 0x03
    }
}
