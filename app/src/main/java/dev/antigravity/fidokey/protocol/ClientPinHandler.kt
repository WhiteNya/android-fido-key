package dev.antigravity.fidokey.protocol

import java.security.KeyPair
import java.security.interfaces.ECPublicKey

object PinPermissions {
    const val MC: Int = 0x01
    const val GA: Int = 0x02
    const val CM: Int = 0x04
    const val BE: Int = 0x08
    const val LBW: Int = 0x10
}

class ClientPinHandler(
    private val store: CredentialStore,
) {
    private var keyAgreementPair: KeyPair = CtapCrypto.generateEs256KeyPair()
    private var consecutiveFailures: Int = 0

    data class ActiveToken(
        val token: ByteArray,
        val protocol: Int,
        val permissions: Int,
        val rpId: String?,
        val createdAtMs: Long = System.currentTimeMillis(),
    )

    @Volatile
    private var activeToken: ActiveToken? = null

    fun resetSession() {
        keyAgreementPair = CtapCrypto.generateEs256KeyPair()
        consecutiveFailures = 0
        activeToken = null
    }

    fun handle(params: CborValue.CborMap): CborValue.CborMap {
        val subCommand = params[2L]?.asInt()
            ?: throw CtapException(CtapStatus.ERR_MISSING_PARAMETER, "Missing ClientPIN subCommand")
        val protocol = params[1L]?.asInt()

        return when (subCommand) {
            SUB_GET_PIN_RETRIES -> {
                val state = store.getPinState()
                Cbor.mapOf(Cbor.int(3) to Cbor.int(state.pinRetries))
            }

            SUB_GET_KEY_AGREEMENT -> {
                val pub = keyAgreementPair.public as ECPublicKey
                val cose = CtapCrypto.ecPublicKeyToCoseKey(pub, alg = -25L)
                Cbor.mapOf(Cbor.int(1) to cose)
            }

            SUB_SET_PIN -> {
                val proto = requireProtocol(protocol)
                if (store.getPinState().isPinSet) {
                    throw CtapException(CtapStatus.ERR_PIN_AUTH_INVALID, "PIN is already set")
                }
                val peerCose = params[3L]?.asMap()
                    ?: throw CtapException(CtapStatus.ERR_MISSING_PARAMETER)
                val authParam = params[4L]?.asBytes()
                    ?: throw CtapException(CtapStatus.ERR_MISSING_PARAMETER)
                val newPinEnc = params[5L]?.asBytes()
                    ?: throw CtapException(CtapStatus.ERR_MISSING_PARAMETER)

                val shared = deriveSharedSecret(proto, peerCose)
                verifyAuth(proto, authKey(proto, shared), newPinEnc, authParam)

                val paddedPin = decrypt(proto, shared, newPinEnc)
                val pinBytes = trimTrailingZeros(paddedPin)
                validatePinLength(pinBytes)

                val pinHash = CtapCrypto.sha256(pinBytes).copyOf(16)
                store.updatePinState(PinState(pinHash = pinHash, pinRetries = MAX_PIN_RETRIES))
                Cbor.mapOf()
            }

            SUB_CHANGE_PIN -> {
                val proto = requireProtocol(protocol)
                val state = checkPinAvailableForVerification()
                val peerCose = params[3L]?.asMap()
                    ?: throw CtapException(CtapStatus.ERR_MISSING_PARAMETER)
                val authParam = params[4L]?.asBytes()
                    ?: throw CtapException(CtapStatus.ERR_MISSING_PARAMETER)
                val newPinEnc = params[5L]?.asBytes()
                    ?: throw CtapException(CtapStatus.ERR_MISSING_PARAMETER)
                val pinHashEnc = params[6L]?.asBytes()
                    ?: throw CtapException(CtapStatus.ERR_MISSING_PARAMETER)

                val shared = deriveSharedSecret(proto, peerCose)
                verifyAuth(proto, authKey(proto, shared), newPinEnc + pinHashEnc, authParam)

                val providedHash = decrypt(proto, shared, pinHashEnc).copyOf(16)
                verifyPinHashOrThrow(state, providedHash)

                val newPinBytes = trimTrailingZeros(decrypt(proto, shared, newPinEnc))
                validatePinLength(newPinBytes)

                val newHash = CtapCrypto.sha256(newPinBytes).copyOf(16)
                store.updatePinState(PinState(pinHash = newHash, pinRetries = MAX_PIN_RETRIES))
                activeToken = null
                Cbor.mapOf()
            }

            SUB_GET_PIN_TOKEN, SUB_GET_PIN_UV_AUTH_TOKEN_USING_PIN_WITH_PERMISSIONS -> {
                val proto = requireProtocol(protocol)
                val state = checkPinAvailableForVerification()
                val peerCose = params[3L]?.asMap()
                    ?: throw CtapException(CtapStatus.ERR_MISSING_PARAMETER)
                val pinHashEnc = params[6L]?.asBytes()
                    ?: throw CtapException(CtapStatus.ERR_MISSING_PARAMETER)

                val permissions = if (subCommand == SUB_GET_PIN_TOKEN) {
                    PinPermissions.MC or PinPermissions.GA
                } else {
                    params[9L]?.asInt() ?: throw CtapException(CtapStatus.ERR_MISSING_PARAMETER)
                }
                if (permissions == 0) {
                    throw CtapException(CtapStatus.ERR_INVALID_PARAMETER, "Zero permissions")
                }
                val rpId = params[10L]?.asText()

                val shared = deriveSharedSecret(proto, peerCose)
                val providedHash = decrypt(proto, shared, pinHashEnc).copyOf(16)
                verifyPinHashOrThrow(state, providedHash)

                val tokenBytes = CtapCrypto.randomBytes(32)
                activeToken = ActiveToken(
                    token = tokenBytes,
                    protocol = proto,
                    permissions = permissions,
                    rpId = rpId,
                )
                val encryptedToken = encrypt(proto, shared, tokenBytes)
                Cbor.mapOf(Cbor.int(2) to CborValue.CborBytes(encryptedToken))
            }

            else -> throw CtapException(CtapStatus.ERR_INVALID_COMMAND, "Unsupported ClientPIN subcommand $subCommand")
        }
    }

    fun verifyPinUvAuthParam(
        protocol: Int?,
        pinUvAuthParam: ByteArray?,
        signedData: ByteArray,
        requiredPermission: Int,
        rpId: String? = null,
    ): Boolean {
        val state = store.getPinState()
        if (pinUvAuthParam == null) {
            if (state.isPinSet) {
                throw CtapException(CtapStatus.ERR_PIN_REQUIRED, "PIN is set and pinUvAuthParam is missing")
            }
            return false
        }
        val proto = requireProtocol(protocol)
        if (!state.isPinSet) {
            throw CtapException(CtapStatus.ERR_PIN_NOT_SET)
        }
        val token = activeToken ?: throw CtapException(CtapStatus.ERR_PIN_AUTH_INVALID, "No active pinUvAuthToken")
        if (token.protocol != proto) {
            throw CtapException(CtapStatus.ERR_PIN_AUTH_INVALID, "Protocol mismatch")
        }
        if ((token.permissions and requiredPermission) == 0) {
            throw CtapException(CtapStatus.ERR_PIN_AUTH_INVALID, "Insufficient token permissions")
        }
        if (token.rpId != null && rpId != null && token.rpId != rpId) {
            throw CtapException(CtapStatus.ERR_PIN_AUTH_INVALID, "Token rpId mismatch")
        }
        val expected = authenticate(proto, token.token, signedData)
        if (!expected.contentEquals(pinUvAuthParam)) {
            throw CtapException(CtapStatus.ERR_PIN_AUTH_INVALID, "Invalid pinUvAuthParam MAC")
        }
        return true
    }

    fun setLocalPin(pin: String) {
        val bytes = pin.toByteArray(Charsets.UTF_8)
        validatePinLength(bytes)
        val pinHash = CtapCrypto.sha256(bytes).copyOf(16)
        store.updatePinState(PinState(pinHash = pinHash, pinRetries = MAX_PIN_RETRIES))
        activeToken = null
    }

    fun clearLocalPin() {
        store.updatePinState(PinState(pinHash = null, pinRetries = MAX_PIN_RETRIES))
        activeToken = null
    }

    private fun checkPinAvailableForVerification(): PinState {
        val state = store.getPinState()
        if (!state.isPinSet) throw CtapException(CtapStatus.ERR_PIN_NOT_SET)
        if (state.pinRetries <= 0) throw CtapException(CtapStatus.ERR_PIN_BLOCKED)
        if (consecutiveFailures >= 3) throw CtapException(CtapStatus.ERR_PIN_AUTH_BLOCKED)
        return state
    }

    private fun verifyPinHashOrThrow(state: PinState, providedHash: ByteArray) {
        val expected = state.pinHash ?: throw CtapException(CtapStatus.ERR_PIN_NOT_SET)
        if (!constantTimeEquals(expected, providedHash)) {
            val nextRetries = (state.pinRetries - 1).coerceAtLeast(0)
            store.updatePinState(state.copy(pinRetries = nextRetries))
            consecutiveFailures++
            keyAgreementPair = CtapCrypto.generateEs256KeyPair()
            activeToken = null
            when {
                nextRetries <= 0 -> throw CtapException(CtapStatus.ERR_PIN_BLOCKED)
                consecutiveFailures >= 3 -> throw CtapException(CtapStatus.ERR_PIN_AUTH_BLOCKED)
                else -> throw CtapException(CtapStatus.ERR_PIN_INVALID)
            }
        }
        consecutiveFailures = 0
        if (state.pinRetries != MAX_PIN_RETRIES) {
            store.updatePinState(state.copy(pinRetries = MAX_PIN_RETRIES))
        }
    }

    private fun requireProtocol(protocol: Int?): Int {
        if (protocol == null) throw CtapException(CtapStatus.ERR_MISSING_PARAMETER, "Missing pinUvAuthProtocol")
        if (protocol != 1 && protocol != 2) {
            throw CtapException(CtapStatus.ERR_INVALID_PARAMETER, "Unsupported pinUvAuthProtocol=$protocol")
        }
        return protocol
    }

    private fun deriveSharedSecret(protocol: Int, peerCose: CborValue.CborMap): ByteArray {
        val peerPub = try {
            CtapCrypto.coseKeyToPublicKey(peerCose)
        } catch (e: IllegalArgumentException) {
            throw CtapException(CtapStatus.ERR_INVALID_PARAMETER, e.message ?: "Bad COSE key")
        }
        val z = CtapCrypto.ecdhSharedSecret(keyAgreementPair.private, peerPub)
        return if (protocol == 1) {
            CtapCrypto.sha256(z)
        } else {
            val hmacKey = CtapCrypto.hkdfSha256(
                ikm = z,
                salt = ByteArray(32),
                info = "CTAP2 HMAC key".toByteArray(Charsets.UTF_8),
                length = 32,
            )
            val aesKey = CtapCrypto.hkdfSha256(
                ikm = z,
                salt = ByteArray(32),
                info = "CTAP2 AES key".toByteArray(Charsets.UTF_8),
                length = 32,
            )
            hmacKey + aesKey
        }
    }

    private fun authKey(protocol: Int, sharedSecret: ByteArray): ByteArray =
        if (protocol == 1) sharedSecret else sharedSecret.copyOfRange(0, 32)

    private fun aesKey(protocol: Int, sharedSecret: ByteArray): ByteArray =
        if (protocol == 1) sharedSecret else sharedSecret.copyOfRange(32, 64)

    private fun encrypt(protocol: Int, sharedSecret: ByteArray, plaintext: ByteArray): ByteArray {
        val key = aesKey(protocol, sharedSecret)
        return if (protocol == 1) {
            CtapCrypto.aes256CbcEncrypt(key, ByteArray(16), plaintext)
        } else {
            val iv = CtapCrypto.randomBytes(16)
            iv + CtapCrypto.aes256CbcEncrypt(key, iv, plaintext)
        }
    }

    private fun decrypt(protocol: Int, sharedSecret: ByteArray, ciphertext: ByteArray): ByteArray {
        val key = aesKey(protocol, sharedSecret)
        return try {
            if (protocol == 1) {
                if (ciphertext.isEmpty() || ciphertext.size % 16 != 0) {
                    throw CtapException(CtapStatus.ERR_INVALID_PARAMETER, "Invalid CBC length")
                }
                CtapCrypto.aes256CbcDecrypt(key, ByteArray(16), ciphertext)
            } else {
                if (ciphertext.size < 32 || (ciphertext.size - 16) % 16 != 0) {
                    throw CtapException(CtapStatus.ERR_INVALID_PARAMETER, "Invalid v2 CBC length")
                }
                val iv = ciphertext.copyOfRange(0, 16)
                val body = ciphertext.copyOfRange(16, ciphertext.size)
                CtapCrypto.aes256CbcDecrypt(key, iv, body)
            }
        } catch (e: CtapException) {
            throw e
        } catch (e: Exception) {
            throw CtapException(CtapStatus.ERR_INVALID_PARAMETER, e.message ?: "Decrypt failed")
        }
    }

    private fun authenticate(protocol: Int, key: ByteArray, data: ByteArray): ByteArray {
        val full = CtapCrypto.hmacSha256(key, data)
        return if (protocol == 1) full.copyOf(16) else full
    }

    private fun verifyAuth(protocol: Int, key: ByteArray, data: ByteArray, expectedParam: ByteArray) {
        val actual = authenticate(protocol, key, data)
        if (!constantTimeEquals(actual, expectedParam)) {
            throw CtapException(CtapStatus.ERR_PIN_AUTH_INVALID, "PIN auth MAC mismatch")
        }
    }

    private fun trimTrailingZeros(bytes: ByteArray): ByteArray {
        val firstNull = bytes.indexOf(0.toByte())
        return if (firstNull >= 0) bytes.copyOfRange(0, firstNull) else bytes
    }

    private fun validatePinLength(pinBytes: ByteArray) {
        if (pinBytes.size < 4 || pinBytes.size > 63) {
            throw CtapException(CtapStatus.ERR_PIN_POLICY_VIOLATION, "PIN must be 4..63 UTF-8 bytes")
        }
    }

    private fun constantTimeEquals(a: ByteArray, b: ByteArray): Boolean {
        if (a.size != b.size) return false
        var diff = 0
        for (i in a.indices) {
            diff = diff or ((a[i].toInt() xor b[i].toInt()) and 0xFF)
        }
        return diff == 0
    }

    companion object {
        const val MAX_PIN_RETRIES = 8
        const val SUB_GET_PIN_RETRIES = 0x01
        const val SUB_GET_KEY_AGREEMENT = 0x02
        const val SUB_SET_PIN = 0x03
        const val SUB_CHANGE_PIN = 0x04
        const val SUB_GET_PIN_TOKEN = 0x05
        const val SUB_GET_PIN_UV_AUTH_TOKEN_USING_PIN_WITH_PERMISSIONS = 0x09
    }
}
