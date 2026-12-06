package dev.antigravity.fidokey.vault

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import dev.antigravity.fidokey.protocol.AuditEvent
import dev.antigravity.fidokey.protocol.CredentialRecord
import dev.antigravity.fidokey.protocol.CredentialStore
import dev.antigravity.fidokey.protocol.CtapCrypto
import dev.antigravity.fidokey.protocol.InMemoryCredentialStore
import dev.antigravity.fidokey.protocol.PinState
import dev.antigravity.fidokey.protocol.VaultSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.nio.ByteBuffer
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class EncryptedVaultStore(
    context: Context,
    private val onAuditRecorded: ((AuditEvent) -> Unit)? = null,
) : CredentialStore {
    private val vaultFile = File(context.filesDir, "vault.enc")
    private val tempFile = File(context.filesDir, "vault.enc.tmp")
    private val lock = Any()
    private val delegate = InMemoryCredentialStore()

    private val _credentialsFlow = MutableStateFlow<List<CredentialRecord>>(emptyList())
    val credentialsFlow: StateFlow<List<CredentialRecord>> = _credentialsFlow.asStateFlow()

    private val _pinStateFlow = MutableStateFlow(PinState())
    val pinStateFlow: StateFlow<PinState> = _pinStateFlow.asStateFlow()

    private val _auditFlow = MutableStateFlow<List<AuditEvent>>(emptyList())
    val auditFlow: StateFlow<List<AuditEvent>> = _auditFlow.asStateFlow()

    init {
        loadFromDisk()
        publishFlows()
    }

    override fun getAaguid(): ByteArray = delegate.getAaguid()

    override fun getPinState(): PinState = delegate.getPinState()

    override fun updatePinState(pinState: PinState) {
        synchronized(lock) {
            delegate.updatePinState(pinState)
            persistToDiskLocked()
            publishFlows()
        }
    }

    override fun saveCredential(record: CredentialRecord) {
        synchronized(lock) {
            delegate.saveCredential(record)
            persistToDiskLocked()
            publishFlows()
        }
    }

    override fun findByCredentialId(credentialId: ByteArray): CredentialRecord? =
        delegate.findByCredentialId(credentialId)

    override fun findByRpId(rpId: String, discoverableOnly: Boolean): List<CredentialRecord> =
        delegate.findByRpId(rpId, discoverableOnly)

    override fun listAllCredentials(): List<CredentialRecord> =
        delegate.listAllCredentials()

    override fun incrementSignCount(credentialId: ByteArray, usedAtEpochMs: Long): Long {
        synchronized(lock) {
            val next = delegate.incrementSignCount(credentialId, usedAtEpochMs)
            persistToDiskLocked()
            publishFlows()
            return next
        }
    }

    override fun deleteCredential(credentialId: ByteArray): Boolean {
        synchronized(lock) {
            val deleted = delegate.deleteCredential(credentialId)
            if (deleted) {
                persistToDiskLocked()
                publishFlows()
            }
            return deleted
        }
    }

    override fun resetAll(newAaguid: ByteArray) {
        synchronized(lock) {
            delegate.resetAll(newAaguid)
            persistToDiskLocked()
            publishFlows()
        }
    }

    override fun exportSnapshot(): VaultSnapshot = delegate.exportSnapshot()

    override fun importSnapshot(snapshot: VaultSnapshot) {
        synchronized(lock) {
            delegate.importSnapshot(snapshot)
            persistToDiskLocked()
            publishFlows()
        }
    }

    override fun recordAudit(event: AuditEvent) {
        delegate.recordAudit(event)
        _auditFlow.value = delegate.listAuditEvents()
        onAuditRecorded?.invoke(event)
    }

    override fun listAuditEvents(): List<AuditEvent> = delegate.listAuditEvents()

    private fun publishFlows() {
        _credentialsFlow.value = delegate.listAllCredentials().sortedByDescending { it.lastUsedAtEpochMs }
        _pinStateFlow.value = delegate.getPinState()
        _auditFlow.value = delegate.listAuditEvents()
    }

    private fun loadFromDisk() {
        synchronized(lock) {
            if (!vaultFile.exists()) {
                delegate.resetAll(CtapCrypto.randomBytes(16))
                persistToDiskLocked()
                return
            }
            val raw = vaultFile.readBytes()
            if (raw.size <= 16) return
            val buf = ByteBuffer.wrap(raw)
            val ivLen = buf.int
            val iv = ByteArray(ivLen)
            buf.get(iv)
            val ciphertext = ByteArray(buf.remaining())
            buf.get(ciphertext)

            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateMasterKey(), GCMParameterSpec(128, iv))
            val plaintext = cipher.doFinal(ciphertext)
            delegate.importSnapshot(VaultCodec.decodeSnapshot(plaintext))
        }
    }

    private fun persistToDiskLocked() {
        val plaintext = VaultCodec.encodeSnapshot(delegate.exportSnapshot())
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateMasterKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext)

        val out = ByteBuffer.allocate(4 + iv.size + ciphertext.size)
            .putInt(iv.size)
            .put(iv)
            .put(ciphertext)
            .array()

        tempFile.writeBytes(out)
        if (!tempFile.renameTo(vaultFile)) {
            vaultFile.writeBytes(out)
            tempFile.delete()
        }
    }

    private fun getOrCreateMasterKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry
        if (existing != null) return existing.secretKey

        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        gen.init(spec)
        return gen.generateKey()
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "fidokey_vault_master_key_v1"
    }
}
