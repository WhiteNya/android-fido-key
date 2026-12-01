package dev.antigravity.fidokey.protocol

enum class TransportType {
    USB,
    NFC,
    INTERNAL,
}

enum class ApprovalAction {
    MAKE_CREDENTIAL,
    GET_ASSERTION,
    RESET,
}

data class ApprovalRequest(
    val action: ApprovalAction,
    val rpId: String,
    val rpName: String?,
    val userName: String?,
    val transport: TransportType,
)

interface UserPresenceVerifier {
    suspend fun requestApproval(request: ApprovalRequest): Boolean
}

object CtapCmd {
    const val MAKE_CREDENTIAL: Byte = 0x01
    const val GET_ASSERTION: Byte = 0x02
    const val GET_INFO: Byte = 0x04
    const val CLIENT_PIN: Byte = 0x06
    const val RESET: Byte = 0x07
    const val GET_NEXT_ASSERTION: Byte = 0x08
    const val CREDENTIAL_MANAGEMENT: Byte = 0x0A
    const val SELECTION: Byte = 0x0B
}

object CtapStatus {
    const val OK: Byte = 0x00
    const val ERR_INVALID_COMMAND: Byte = 0x01
    const val ERR_INVALID_PARAMETER: Byte = 0x02
    const val ERR_INVALID_LENGTH: Byte = 0x03
    const val ERR_INVALID_SEQ: Byte = 0x04
    const val ERR_TIMEOUT: Byte = 0x05
    const val ERR_CHANNEL_BUSY: Byte = 0x06
    const val ERR_INVALID_CHANNEL: Byte = 0x0B
    const val ERR_CBOR_UNEXPECTED_TYPE: Byte = 0x11
    const val ERR_INVALID_CBOR: Byte = 0x12
    const val ERR_MISSING_PARAMETER: Byte = 0x14
    const val ERR_LIMIT_EXCEEDED: Byte = 0x15
    const val ERR_CREDENTIAL_EXCLUDED: Byte = 0x19
    const val ERR_PROCESSING: Byte = 0x21
    const val ERR_INVALID_CREDENTIAL: Byte = 0x22
    const val ERR_UNSUPPORTED_ALGORITHM: Byte = 0x26
    const val ERR_OPERATION_DENIED: Byte = 0x27
    const val ERR_KEY_STORE_FULL: Byte = 0x28
    const val ERR_UNSUPPORTED_OPTION: Byte = 0x2B
    const val ERR_INVALID_OPTION: Byte = 0x2C
    const val ERR_KEEPALIVE_CANCEL: Byte = 0x2D
    const val ERR_NO_CREDENTIALS: Byte = 0x2E
    const val ERR_USER_ACTION_TIMEOUT: Byte = 0x2F
    const val ERR_NOT_ALLOWED: Byte = 0x30
    const val ERR_PIN_INVALID: Byte = 0x31
    const val ERR_PIN_BLOCKED: Byte = 0x32
    const val ERR_PIN_AUTH_INVALID: Byte = 0x33
    const val ERR_PIN_AUTH_BLOCKED: Byte = 0x34
    const val ERR_PIN_NOT_SET: Byte = 0x35
    const val ERR_PIN_REQUIRED: Byte = 0x36
    const val ERR_PIN_POLICY_VIOLATION: Byte = 0x37
    const val ERR_PIN_TOKEN_EXPIRED: Byte = 0x38
    const val ERR_REQUEST_TOO_LARGE: Byte = 0x39
    const val ERR_ACTION_TIMEOUT: Byte = 0x3A
    const val ERR_UP_REQUIRED: Byte = 0x3B
    const val ERR_UV_BLOCKED: Byte = 0x3C
    const val ERR_OTHER: Byte = 0x7F
}

class CtapException(val statusCode: Byte, message: String = "") : Exception(message)

data class CredentialRecord(
    val credentialId: ByteArray,
    val rpId: String,
    val rpName: String?,
    val userId: ByteArray,
    val userName: String?,
    val userDisplayName: String?,
    val privateKeyPkcs8: ByteArray,
    val publicKeyX509: ByteArray,
    val signCount: Long,
    val discoverable: Boolean,
    val createdAtEpochMs: Long,
    val lastUsedAtEpochMs: Long = createdAtEpochMs,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CredentialRecord) return false
        return credentialId.contentEquals(other.credentialId)
    }

    override fun hashCode(): Int = credentialId.contentHashCode()
}

data class PinState(
    val pinHash: ByteArray? = null, // LEFT(SHA-256(pinBytes), 16)
    val pinRetries: Int = 8,
) {
    val isPinSet: Boolean get() = pinHash != null

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PinState) return false
        return pinRetries == other.pinRetries &&
            (pinHash?.contentEquals(other.pinHash) ?: (other.pinHash == null))
    }

    override fun hashCode(): Int = 31 * (pinHash?.contentHashCode() ?: 0) + pinRetries
}

data class AuditEvent(
    val timestampEpochMs: Long,
    val transport: TransportType,
    val action: String,
    val rpId: String,
    val success: Boolean,
    val detail: String = "",
)

data class VaultSnapshot(
    val aaguid: ByteArray,
    val pinState: PinState,
    val credentials: List<CredentialRecord>,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is VaultSnapshot) return false
        return aaguid.contentEquals(other.aaguid) &&
            pinState == other.pinState &&
            credentials == other.credentials
    }

    override fun hashCode(): Int {
        var result = aaguid.contentHashCode()
        result = 31 * result + pinState.hashCode()
        result = 31 * result + credentials.hashCode()
        return result
    }
}
