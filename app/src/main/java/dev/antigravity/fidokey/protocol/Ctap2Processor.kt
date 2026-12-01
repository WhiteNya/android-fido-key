package dev.antigravity.fidokey.protocol

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

class Ctap2Processor(
    private val store: CredentialStore,
    private val pinHandler: ClientPinHandler,
    private val upVerifier: UserPresenceVerifier,
) {
    private data class PendingAssertionState(
        val clientDataHash: ByteArray,
        val credentials: List<CredentialRecord>,
        val userVerified: Boolean,
        var nextIndex: Int = 1,
    )

    private data class RpBucket(
        val rpId: String,
        val rpName: String?,
        val rpIdHash: ByteArray,
        val credentials: List<CredentialRecord>,
    )

    private data class CredentialEnumState(
        val buckets: List<RpBucket>,
        var rpIndex: Int = 0,
        var credIndex: Int = 0,
    )

    private var pendingAssertions: PendingAssertionState? = null
    private var enumState: CredentialEnumState? = null

    suspend fun process(commandBytes: ByteArray, transport: TransportType): ByteArray {
        if (commandBytes.isEmpty()) {
            return byteArrayOf(CtapStatus.ERR_INVALID_COMMAND)
        }
        val cmd = commandBytes[0]
        val payload = commandBytes.copyOfRange(1, commandBytes.size)
        return try {
            val responseMap = when (cmd) {
                CtapCmd.GET_INFO -> handleGetInfo()
                CtapCmd.MAKE_CREDENTIAL -> handleMakeCredential(decodeMap(payload), transport)
                CtapCmd.GET_ASSERTION -> handleGetAssertion(decodeMap(payload), transport)
                CtapCmd.GET_NEXT_ASSERTION -> handleGetNextAssertion()
                CtapCmd.CLIENT_PIN -> pinHandler.handle(decodeMap(payload))
                CtapCmd.CREDENTIAL_MANAGEMENT -> handleCredentialManagement(decodeMap(payload))
                CtapCmd.RESET -> handleReset(transport)
                CtapCmd.SELECTION -> handleSelection(transport)
                else -> throw CtapException(CtapStatus.ERR_INVALID_COMMAND, "Unknown CTAP2 command 0x${cmd.toInt() and 0xFF}")
            }
            if (responseMap == null) {
                byteArrayOf(CtapStatus.OK)
            } else {
                byteArrayOf(CtapStatus.OK) + Cbor.encode(responseMap)
            }
        } catch (e: CtapException) {
            byteArrayOf(e.statusCode)
        } catch (e: CborDecodeException) {
            byteArrayOf(CtapStatus.ERR_INVALID_CBOR)
        } catch (e: Exception) {
            byteArrayOf(CtapStatus.ERR_OTHER)
        }
    }

    private fun decodeMap(payload: ByteArray): CborValue.CborMap {
        if (payload.isEmpty()) throw CtapException(CtapStatus.ERR_MISSING_PARAMETER)
        return try {
            Cbor.decode(payload).asMap()
        } catch (e: CborDecodeException) {
            throw CtapException(CtapStatus.ERR_CBOR_UNEXPECTED_TYPE, e.message ?: "Expected CBOR map")
        }
    }

    private fun handleGetInfo(): CborValue.CborMap {
        val pinSet = store.getPinState().isPinSet
        val versions = CborValue.CborArray(
            listOf(
                CborValue.CborText("FIDO_2_0"),
                CborValue.CborText("FIDO_2_1"),
                CborValue.CborText("U2F_V2"),
            ),
        )
        val extensions = CborValue.CborArray(emptyList())
        val options = Cbor.mapOf(
            CborValue.CborText("rk") to CborValue.CborBool(true),
            CborValue.CborText("up") to CborValue.CborBool(true),
            CborValue.CborText("clientPin") to CborValue.CborBool(pinSet),
            CborValue.CborText("credMgmt") to CborValue.CborBool(true),
            CborValue.CborText("pinUvAuthToken") to CborValue.CborBool(true),
            CborValue.CborText("uv") to CborValue.CborBool(false),
        )
        val pinProtocols = CborValue.CborArray(
            listOf(Cbor.int(2), Cbor.int(1)),
        )
        val transports = CborValue.CborArray(
            listOf(
                CborValue.CborText("usb"),
                CborValue.CborText("nfc"),
            ),
        )
        val algorithms = CborValue.CborArray(
            listOf(
                Cbor.mapOf(
                    CborValue.CborText("type") to CborValue.CborText("public-key"),
                    CborValue.CborText("alg") to Cbor.int(-7),
                ),
            ),
        )
        return Cbor.mapOf(
            Cbor.int(1) to versions,
            Cbor.int(2) to extensions,
            Cbor.int(3) to CborValue.CborBytes(store.getAaguid()),
            Cbor.int(4) to options,
            Cbor.int(5) to Cbor.int(1200), // maxMsgSize
            Cbor.int(6) to pinProtocols,
            Cbor.int(7) to Cbor.int(8), // maxCredentialCountInList
            Cbor.int(8) to Cbor.int(128), // maxCredentialIdLength
            Cbor.int(9) to transports,
            Cbor.int(10) to algorithms,
        )
    }

    private suspend fun handleMakeCredential(
        params: CborValue.CborMap,
        transport: TransportType,
    ): CborValue.CborMap {
        pendingAssertions = null
        val clientDataHash = params[1L]?.asBytes()
            ?: throw CtapException(CtapStatus.ERR_MISSING_PARAMETER)
        val rpMap = params[2L]?.asMap()
            ?: throw CtapException(CtapStatus.ERR_MISSING_PARAMETER)
        val rpId = rpMap["id"]?.asText()
            ?: throw CtapException(CtapStatus.ERR_MISSING_PARAMETER)
        val rpName = rpMap["name"]?.asText()

        val userMap = params[3L]?.asMap()
            ?: throw CtapException(CtapStatus.ERR_MISSING_PARAMETER)
        val userId = userMap["id"]?.asBytes()
            ?: throw CtapException(CtapStatus.ERR_MISSING_PARAMETER)
        val userName = userMap["name"]?.asText()
        val userDisplayName = userMap["displayName"]?.asText()

        val pubKeyCredParams = params[4L]?.asArray()?.items
            ?: throw CtapException(CtapStatus.ERR_MISSING_PARAMETER)
        val supportsEs256 = pubKeyCredParams.any { item ->
            val m = item.asMap()
            m["type"]?.asText() == "public-key" && m["alg"]?.asLong() == -7L
        }
        if (!supportsEs256) {
            throw CtapException(CtapStatus.ERR_UNSUPPORTED_ALGORITHM)
        }

        val optionsMap = params[7L] as? CborValue.CborMap
        val rk = optionsMap?.get("rk")?.asBool() ?: false
        val uvOption = optionsMap?.get("uv")?.asBool() ?: false
        if (uvOption) {
            throw CtapException(CtapStatus.ERR_UNSUPPORTED_OPTION)
        }

        val pinUvAuthParam = params[8L]?.let { it as? CborValue.CborBytes }?.value
        val pinUvAuthProtocol = params[9L]?.asInt()
        if (pinUvAuthParam != null && pinUvAuthParam.isEmpty()) {
            upVerifier.requestApproval(
                ApprovalRequest(
                    action = ApprovalAction.MAKE_CREDENTIAL,
                    rpId = rpId,
                    rpName = rpName,
                    userName = userName ?: userDisplayName,
                    transport = transport,
                ),
            )
            if (store.getPinState().isPinSet) {
                throw CtapException(CtapStatus.ERR_PIN_INVALID)
            } else {
                throw CtapException(CtapStatus.ERR_PIN_NOT_SET)
            }
        }
        pinHandler.verifyPinUvAuthParam(
            protocol = pinUvAuthProtocol,
            pinUvAuthParam = pinUvAuthParam,
            signedData = clientDataHash,
            requiredPermission = PinPermissions.MC,
            rpId = rpId,
        )

        val excludeList = params[5L]?.asArray()?.items.orEmpty()
        for (item in excludeList) {
            val id = item.asMap()["id"]?.asBytes() ?: continue
            val existing = store.findByCredentialId(id)
            if (existing != null && existing.rpId == rpId) {
                throw CtapException(CtapStatus.ERR_CREDENTIAL_EXCLUDED)
            }
        }

        val approved = upVerifier.requestApproval(
            ApprovalRequest(
                action = ApprovalAction.MAKE_CREDENTIAL,
                rpId = rpId,
                rpName = rpName,
                userName = userName ?: userDisplayName,
                transport = transport,
            ),
        )
        if (!approved) {
            store.recordAudit(
                AuditEvent(System.currentTimeMillis(), transport, "註冊 Passkey (已拒絕)", rpId, false, userName.orEmpty()),
            )
            throw CtapException(CtapStatus.ERR_OPERATION_DENIED)
        }

        val keyPair = CtapCrypto.generateEs256KeyPair()
        val credentialId = CtapCrypto.randomBytes(32)
        val now = System.currentTimeMillis()
        val record = CredentialRecord(
            credentialId = credentialId,
            rpId = rpId,
            rpName = rpName,
            userId = userId,
            userName = userName,
            userDisplayName = userDisplayName,
            privateKeyPkcs8 = keyPair.private.encoded,
            publicKeyX509 = keyPair.public.encoded,
            signCount = 1L,
            discoverable = rk,
            createdAtEpochMs = now,
        )
        store.saveCredential(record)
        store.recordAudit(
            AuditEvent(now, transport, "註冊 Passkey", rpId, true, userName ?: userDisplayName ?: ""),
        )

        val coseKey = CtapCrypto.publicKeyToCoseKey(keyPair.public.encoded)
        val coseKeyBytes = Cbor.encode(coseKey)
        val flags = computeFlags(
            up = true,
            uv = pinUvAuthParam != null,
            at = true,
        )
        val authData = buildAttestedAuthData(
            rpIdHash = CtapCrypto.sha256(rpId.toByteArray(Charsets.UTF_8)),
            flags = flags,
            signCount = 1L,
            aaguid = store.getAaguid(),
            credentialId = credentialId,
            coseKeyBytes = coseKeyBytes,
        )
        val sig = CtapCrypto.signEs256(keyPair.private.encoded, authData + clientDataHash)
        val attStmt = Cbor.mapOf(
            CborValue.CborText("alg") to Cbor.int(-7),
            CborValue.CborText("sig") to CborValue.CborBytes(sig),
        )

        return Cbor.mapOf(
            Cbor.int(1) to CborValue.CborText("packed"),
            Cbor.int(2) to CborValue.CborBytes(authData),
            Cbor.int(3) to attStmt,
        )
    }

    private suspend fun handleGetAssertion(
        params: CborValue.CborMap,
        transport: TransportType,
    ): CborValue.CborMap {
        pendingAssertions = null
        val rpId = params[1L]?.asText()
            ?: throw CtapException(CtapStatus.ERR_MISSING_PARAMETER)
        val clientDataHash = params[2L]?.asBytes()
            ?: throw CtapException(CtapStatus.ERR_MISSING_PARAMETER)

        val optionsMap = params[5L] as? CborValue.CborMap
        val up = optionsMap?.get("up")?.asBool() ?: true
        val uvOption = optionsMap?.get("uv")?.asBool() ?: false
        if (uvOption) {
            throw CtapException(CtapStatus.ERR_UNSUPPORTED_OPTION)
        }

        val pinUvAuthParam = params[6L]?.let { it as? CborValue.CborBytes }?.value
        val pinUvAuthProtocol = params[7L]?.asInt()
        if (pinUvAuthParam != null && pinUvAuthParam.isEmpty()) {
            if (up) {
                upVerifier.requestApproval(
                    ApprovalRequest(
                        action = ApprovalAction.GET_ASSERTION,
                        rpId = rpId,
                        rpName = null,
                        userName = null,
                        transport = transport,
                    ),
                )
            }
            if (store.getPinState().isPinSet) {
                throw CtapException(CtapStatus.ERR_PIN_INVALID)
            } else {
                throw CtapException(CtapStatus.ERR_PIN_NOT_SET)
            }
        }
        val pinVerified = pinHandler.verifyPinUvAuthParam(
            protocol = pinUvAuthProtocol,
            pinUvAuthParam = pinUvAuthParam,
            signedData = clientDataHash,
            requiredPermission = PinPermissions.GA,
            rpId = rpId,
        )

        val allowList = params[3L]?.asArray()?.items
        val matched: List<CredentialRecord> = if (allowList != null) {
            allowList.mapNotNull { item ->
                val id = item.asMap()["id"]?.asBytes() ?: return@mapNotNull null
                store.findByCredentialId(id)?.takeIf { it.rpId == rpId }
            }
        } else {
            store.findByRpId(rpId, discoverableOnly = true)
        }

        if (matched.isEmpty()) {
            throw CtapException(CtapStatus.ERR_NO_CREDENTIALS)
        }

        if (up) {
            val approved = upVerifier.requestApproval(
                ApprovalRequest(
                    action = ApprovalAction.GET_ASSERTION,
                    rpId = rpId,
                    rpName = matched.first().rpName,
                    userName = matched.first().userName ?: matched.first().userDisplayName,
                    transport = transport,
                ),
            )
            if (!approved) {
                store.recordAudit(
                    AuditEvent(System.currentTimeMillis(), transport, "驗證登入 (已拒絕)", rpId, false),
                )
                throw CtapException(CtapStatus.ERR_OPERATION_DENIED)
            }
        }

        val first = matched[0]
        if (matched.size > 1) {
            pendingAssertions = PendingAssertionState(
                clientDataHash = clientDataHash,
                credentials = matched,
                userVerified = pinVerified,
                nextIndex = 1,
            )
        }
        store.recordAudit(
            AuditEvent(System.currentTimeMillis(), transport, "登入驗證", rpId, true, first.userName ?: ""),
        )

        return buildAssertionResponse(
            credential = first,
            clientDataHash = clientDataHash,
            up = up,
            uv = pinVerified,
            numberOfCredentials = if (matched.size > 1) matched.size else null,
            includeUser = allowList == null || matched.size > 1 || pinVerified,
        )
    }

    private fun handleGetNextAssertion(): CborValue.CborMap {
        val state = pendingAssertions ?: throw CtapException(CtapStatus.ERR_NOT_ALLOWED)
        if (state.nextIndex >= state.credentials.size) {
            pendingAssertions = null
            throw CtapException(CtapStatus.ERR_NOT_ALLOWED)
        }
        val cred = state.credentials[state.nextIndex]
        state.nextIndex++
        if (state.nextIndex >= state.credentials.size) {
            pendingAssertions = null
        }
        return buildAssertionResponse(
            credential = cred,
            clientDataHash = state.clientDataHash,
            up = true,
            uv = state.userVerified,
            numberOfCredentials = null,
            includeUser = true,
        )
    }

    private fun buildAssertionResponse(
        credential: CredentialRecord,
        clientDataHash: ByteArray,
        up: Boolean,
        uv: Boolean,
        numberOfCredentials: Int?,
        includeUser: Boolean,
    ): CborValue.CborMap {
        val nextSignCount = store.incrementSignCount(credential.credentialId)
        val rpIdHash = CtapCrypto.sha256(credential.rpId.toByteArray(Charsets.UTF_8))
        val flags = computeFlags(up = up, uv = uv, at = false)
        val authData = ByteArrayOutputStream().apply {
            write(rpIdHash)
            write(flags)
            write(uint32Be(nextSignCount))
        }.toByteArray()

        val sig = CtapCrypto.signEs256(credential.privateKeyPkcs8, authData + clientDataHash)

        val entries = linkedMapOf<CborValue, CborValue>(
            Cbor.int(1) to Cbor.mapOf(
                CborValue.CborText("type") to CborValue.CborText("public-key"),
                CborValue.CborText("id") to CborValue.CborBytes(credential.credentialId),
            ),
            Cbor.int(2) to CborValue.CborBytes(authData),
            Cbor.int(3) to CborValue.CborBytes(sig),
        )
        if (includeUser) {
            val userMap = linkedMapOf<CborValue, CborValue>(
                CborValue.CborText("id") to CborValue.CborBytes(credential.userId),
            )
            credential.userName?.let { userMap[CborValue.CborText("name")] = CborValue.CborText(it) }
            credential.userDisplayName?.let { userMap[CborValue.CborText("displayName")] = CborValue.CborText(it) }
            entries[Cbor.int(4)] = CborValue.CborMap(userMap)
        }
        if (numberOfCredentials != null) {
            entries[Cbor.int(5)] = Cbor.int(numberOfCredentials)
        }
        return CborValue.CborMap(entries)
    }

    private fun handleCredentialManagement(params: CborValue.CborMap): CborValue.CborMap? {
        val subCommand = params[1L]?.asInt()
            ?: throw CtapException(CtapStatus.ERR_MISSING_PARAMETER)
        val subParams = params[2L] as? CborValue.CborMap
        val protocol = params[3L]?.asInt()
        val pinUvAuthParam = params[4L]?.asBytes()

        val signedInput = byteArrayOf(subCommand.toByte()) + (subParams?.let { Cbor.encode(it) } ?: ByteArray(0))
        if (store.getPinState().isPinSet) {
            pinHandler.verifyPinUvAuthParam(
                protocol = protocol,
                pinUvAuthParam = pinUvAuthParam,
                signedData = signedInput,
                requiredPermission = PinPermissions.CM,
            )
        }

        return when (subCommand) {
            CM_GET_CREDS_METADATA -> {
                val count = store.listAllCredentials().count { it.discoverable }
                Cbor.mapOf(
                    Cbor.int(1) to Cbor.int(count),
                    Cbor.int(2) to Cbor.int((100 - count).coerceAtLeast(0)),
                )
            }

            CM_ENUMERATE_RPS_BEGIN -> {
                val buckets = buildRpBuckets()
                if (buckets.isEmpty()) throw CtapException(CtapStatus.ERR_NO_CREDENTIALS)
                enumState = CredentialEnumState(buckets = buckets, rpIndex = 1, credIndex = 0)
                val first = buckets[0]
                Cbor.mapOf(
                    Cbor.int(3) to rpCbor(first),
                    Cbor.int(4) to CborValue.CborBytes(first.rpIdHash),
                    Cbor.int(5) to Cbor.int(buckets.size),
                )
            }

            CM_ENUMERATE_RPS_GET_NEXT -> {
                val state = enumState ?: throw CtapException(CtapStatus.ERR_NOT_ALLOWED)
                if (state.rpIndex >= state.buckets.size) throw CtapException(CtapStatus.ERR_NO_CREDENTIALS)
                val bucket = state.buckets[state.rpIndex++]
                Cbor.mapOf(
                    Cbor.int(3) to rpCbor(bucket),
                    Cbor.int(4) to CborValue.CborBytes(bucket.rpIdHash),
                )
            }

            CM_ENUMERATE_CREDENTIALS_BEGIN -> {
                val rpIdHash = subParams?.get(1L)?.asBytes()
                    ?: throw CtapException(CtapStatus.ERR_MISSING_PARAMETER)
                val buckets = buildRpBuckets()
                val matchIdx = buckets.indexOfFirst { it.rpIdHash.contentEquals(rpIdHash) }
                if (matchIdx < 0) throw CtapException(CtapStatus.ERR_NO_CREDENTIALS)
                val bucket = buckets[matchIdx]
                enumState = CredentialEnumState(buckets = listOf(bucket), rpIndex = 0, credIndex = 1)
                credentialInfoResponse(bucket.credentials[0], totalCredentials = bucket.credentials.size)
            }

            CM_ENUMERATE_CREDENTIALS_GET_NEXT -> {
                val state = enumState ?: throw CtapException(CtapStatus.ERR_NOT_ALLOWED)
                val creds = state.buckets.firstOrNull()?.credentials ?: throw CtapException(CtapStatus.ERR_NOT_ALLOWED)
                if (state.credIndex >= creds.size) throw CtapException(CtapStatus.ERR_NO_CREDENTIALS)
                val cred = creds[state.credIndex++]
                credentialInfoResponse(cred, totalCredentials = null)
            }

            CM_DELETE_CREDENTIAL -> {
                val credId = subParams?.get(2L)?.asMap()?.get("id")?.asBytes()
                    ?: throw CtapException(CtapStatus.ERR_MISSING_PARAMETER)
                val deleted = store.deleteCredential(credId)
                if (!deleted) throw CtapException(CtapStatus.ERR_NO_CREDENTIALS)
                null
            }

            else -> throw CtapException(CtapStatus.ERR_INVALID_COMMAND)
        }
    }

    private fun buildRpBuckets(): List<RpBucket> {
        val discoverable = store.listAllCredentials().filter { it.discoverable }
        return discoverable.groupBy { it.rpId }.map { (rpId, creds) ->
            RpBucket(
                rpId = rpId,
                rpName = creds.firstOrNull { it.rpName != null }?.rpName,
                rpIdHash = CtapCrypto.sha256(rpId.toByteArray(Charsets.UTF_8)),
                credentials = creds,
            )
        }
    }

    private fun rpCbor(bucket: RpBucket): CborValue.CborMap {
        val m = linkedMapOf<CborValue, CborValue>(
            CborValue.CborText("id") to CborValue.CborText(bucket.rpId),
        )
        bucket.rpName?.let { m[CborValue.CborText("name")] = CborValue.CborText(it) }
        return CborValue.CborMap(m)
    }

    private fun credentialInfoResponse(cred: CredentialRecord, totalCredentials: Int?): CborValue.CborMap {
        val userMap = linkedMapOf<CborValue, CborValue>(
            CborValue.CborText("id") to CborValue.CborBytes(cred.userId),
        )
        cred.userName?.let { userMap[CborValue.CborText("name")] = CborValue.CborText(it) }
        cred.userDisplayName?.let { userMap[CborValue.CborText("displayName")] = CborValue.CborText(it) }

        val entries = linkedMapOf<CborValue, CborValue>(
            Cbor.int(6) to CborValue.CborMap(userMap),
            Cbor.int(7) to Cbor.mapOf(
                CborValue.CborText("type") to CborValue.CborText("public-key"),
                CborValue.CborText("id") to CborValue.CborBytes(cred.credentialId),
            ),
            Cbor.int(8) to CtapCrypto.publicKeyToCoseKey(cred.publicKeyX509),
            Cbor.int(10) to Cbor.int(2), // credProtect: userVerificationOptionalWithCredentialIDList
        )
        if (totalCredentials != null) {
            entries[Cbor.int(9)] = Cbor.int(totalCredentials)
        }
        return CborValue.CborMap(entries)
    }

    private suspend fun handleReset(transport: TransportType): CborValue.CborMap? {
        val approved = upVerifier.requestApproval(
            ApprovalRequest(
                action = ApprovalAction.RESET,
                rpId = "系統重設",
                rpName = "清除所有 Passkeys 與 PIN",
                userName = null,
                transport = transport,
            ),
        )
        if (!approved) throw CtapException(CtapStatus.ERR_OPERATION_DENIED)
        store.resetAll()
        pinHandler.resetSession()
        pendingAssertions = null
        enumState = null
        store.recordAudit(AuditEvent(System.currentTimeMillis(), transport, "重設金鑰庫", "device", true))
        return null
    }

    private suspend fun handleSelection(transport: TransportType): CborValue.CborMap? {
        val approved = upVerifier.requestApproval(
            ApprovalRequest(
                action = ApprovalAction.GET_ASSERTION,
                rpId = "選擇金鑰",
                rpName = "確認使用此手機作為安全金鑰",
                userName = null,
                transport = transport,
            ),
        )
        if (!approved) throw CtapException(CtapStatus.ERR_OPERATION_DENIED)
        return null
    }

    private fun computeFlags(up: Boolean, uv: Boolean, at: Boolean): Int {
        var flags = 0
        if (up) flags = flags or 0x01
        if (uv) flags = flags or 0x04
        if (at) flags = flags or 0x40
        // Set BS/BE = 1 (backup eligible / backed up) since vault supports encrypted export/restore
        flags = flags or 0x08 or 0x10
        return flags
    }

    private fun buildAttestedAuthData(
        rpIdHash: ByteArray,
        flags: Int,
        signCount: Long,
        aaguid: ByteArray,
        credentialId: ByteArray,
        coseKeyBytes: ByteArray,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(rpIdHash)
        out.write(flags)
        out.write(uint32Be(signCount))
        out.write(aaguid)
        out.write((credentialId.size ushr 8) and 0xFF)
        out.write(credentialId.size and 0xFF)
        out.write(credentialId)
        out.write(coseKeyBytes)
        return out.toByteArray()
    }

    private fun uint32Be(value: Long): ByteArray =
        ByteBuffer.allocate(4).putInt(value.toInt()).array()

    companion object {
        const val CM_GET_CREDS_METADATA = 0x01
        const val CM_ENUMERATE_RPS_BEGIN = 0x02
        const val CM_ENUMERATE_RPS_GET_NEXT = 0x03
        const val CM_ENUMERATE_CREDENTIALS_BEGIN = 0x04
        const val CM_ENUMERATE_CREDENTIALS_GET_NEXT = 0x05
        const val CM_DELETE_CREDENTIAL = 0x06
    }
}
