package dev.antigravity.fidokey.vault

import dev.antigravity.fidokey.protocol.CredentialRecord
import dev.antigravity.fidokey.protocol.PinState
import dev.antigravity.fidokey.protocol.VaultSnapshot
import org.json.JSONArray
import org.json.JSONObject
import java.util.Base64

internal object VaultCodec {
    private fun b64(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)
    private fun unb64(str: String): ByteArray = Base64.getDecoder().decode(str)

    fun encodeSnapshot(snapshot: VaultSnapshot): ByteArray {
        val root = JSONObject().apply {
            put("aaguid", b64(snapshot.aaguid))
            put("pinRetries", snapshot.pinState.pinRetries)
            snapshot.pinState.pinHash?.let { put("pinHash", b64(it)) }
            val credsArr = JSONArray()
            for (c in snapshot.credentials) {
                credsArr.put(
                    JSONObject().apply {
                        put("credentialId", b64(c.credentialId))
                        put("rpId", c.rpId)
                        c.rpName?.let { put("rpName", it) }
                        put("userId", b64(c.userId))
                        c.userName?.let { put("userName", it) }
                        c.userDisplayName?.let { put("userDisplayName", it) }
                        put("privateKeyPkcs8", b64(c.privateKeyPkcs8))
                        put("publicKeyX509", b64(c.publicKeyX509))
                        put("signCount", c.signCount)
                        put("discoverable", c.discoverable)
                        put("createdAtEpochMs", c.createdAtEpochMs)
                        put("lastUsedAtEpochMs", c.lastUsedAtEpochMs)
                    },
                )
            }
            put("credentials", credsArr)
        }
        return root.toString().toByteArray(Charsets.UTF_8)
    }

    fun decodeSnapshot(bytes: ByteArray): VaultSnapshot {
        val root = JSONObject(String(bytes, Charsets.UTF_8))
        val aaguid = unb64(root.getString("aaguid"))
        val pinRetries = root.optInt("pinRetries", 8)
        val pinHash = if (root.has("pinHash") && !root.isNull("pinHash")) {
            unb64(root.getString("pinHash"))
        } else {
            null
        }
        val credsArr = root.getJSONArray("credentials")
        val creds = ArrayList<CredentialRecord>(credsArr.length())
        for (i in 0 until credsArr.length()) {
            val obj = credsArr.getJSONObject(i)
            creds.add(
                CredentialRecord(
                    credentialId = unb64(obj.getString("credentialId")),
                    rpId = obj.getString("rpId"),
                    rpName = obj.optStringOrNull("rpName"),
                    userId = unb64(obj.getString("userId")),
                    userName = obj.optStringOrNull("userName"),
                    userDisplayName = obj.optStringOrNull("userDisplayName"),
                    privateKeyPkcs8 = unb64(obj.getString("privateKeyPkcs8")),
                    publicKeyX509 = unb64(obj.getString("publicKeyX509")),
                    signCount = obj.getLong("signCount"),
                    discoverable = obj.getBoolean("discoverable"),
                    createdAtEpochMs = obj.getLong("createdAtEpochMs"),
                    lastUsedAtEpochMs = obj.optLong("lastUsedAtEpochMs", obj.getLong("createdAtEpochMs")),
                ),
            )
        }
        return VaultSnapshot(
            aaguid = aaguid,
            pinState = PinState(pinHash = pinHash, pinRetries = pinRetries),
            credentials = creds,
        )
    }

    private fun JSONObject.optStringOrNull(key: String): String? =
        if (has(key) && !isNull(key)) getString(key) else null
}
