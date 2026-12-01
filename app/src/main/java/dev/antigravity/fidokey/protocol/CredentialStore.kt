package dev.antigravity.fidokey.protocol

interface CredentialStore {
    fun getAaguid(): ByteArray
    fun getPinState(): PinState
    fun updatePinState(pinState: PinState)
    fun saveCredential(record: CredentialRecord)
    fun findByCredentialId(credentialId: ByteArray): CredentialRecord?
    fun findByRpId(rpId: String, discoverableOnly: Boolean = false): List<CredentialRecord>
    fun listAllCredentials(): List<CredentialRecord>
    fun incrementSignCount(credentialId: ByteArray, usedAtEpochMs: Long = System.currentTimeMillis()): Long
    fun deleteCredential(credentialId: ByteArray): Boolean
    fun resetAll(newAaguid: ByteArray = CtapCrypto.randomBytes(16))
    fun exportSnapshot(): VaultSnapshot
    fun importSnapshot(snapshot: VaultSnapshot)
    fun recordAudit(event: AuditEvent)
    fun listAuditEvents(): List<AuditEvent>
}

class InMemoryCredentialStore(
    initialAaguid: ByteArray = DEFAULT_TEST_AAGUID.copyOf(),
) : CredentialStore {
    private val lock = Any()
    private var aaguid: ByteArray = initialAaguid.copyOf()
    private var pinState: PinState = PinState()
    private val credentials = mutableListOf<CredentialRecord>()
    private val auditEvents = mutableListOf<AuditEvent>()

    override fun getAaguid(): ByteArray = synchronized(lock) { aaguid.copyOf() }

    override fun getPinState(): PinState = synchronized(lock) {
        pinState.copy(pinHash = pinState.pinHash?.copyOf())
    }

    override fun updatePinState(pinState: PinState) {
        synchronized(lock) {
            this.pinState = pinState.copy(pinHash = pinState.pinHash?.copyOf())
        }
    }

    override fun saveCredential(record: CredentialRecord) {
        synchronized(lock) {
            if (record.discoverable) {
                credentials.removeAll {
                    it.discoverable && it.rpId == record.rpId && it.userId.contentEquals(record.userId)
                }
            }
            credentials.removeAll { it.credentialId.contentEquals(record.credentialId) }
            credentials.add(record)
        }
    }

    override fun findByCredentialId(credentialId: ByteArray): CredentialRecord? = synchronized(lock) {
        credentials.firstOrNull { it.credentialId.contentEquals(credentialId) }
    }

    override fun findByRpId(rpId: String, discoverableOnly: Boolean): List<CredentialRecord> = synchronized(lock) {
        credentials.filter { it.rpId == rpId && (!discoverableOnly || it.discoverable) }
    }

    override fun listAllCredentials(): List<CredentialRecord> = synchronized(lock) {
        credentials.toList()
    }

    override fun incrementSignCount(credentialId: ByteArray, usedAtEpochMs: Long): Long = synchronized(lock) {
        val idx = credentials.indexOfFirst { it.credentialId.contentEquals(credentialId) }
        if (idx < 0) return 0L
        val old = credentials[idx]
        val nextCount = old.signCount + 1L
        credentials[idx] = old.copy(signCount = nextCount, lastUsedAtEpochMs = usedAtEpochMs)
        nextCount
    }

    override fun deleteCredential(credentialId: ByteArray): Boolean = synchronized(lock) {
        credentials.removeAll { it.credentialId.contentEquals(credentialId) }
    }

    override fun resetAll(newAaguid: ByteArray) {
        synchronized(lock) {
            credentials.clear()
            pinState = PinState()
            aaguid = newAaguid.copyOf()
        }
    }

    override fun exportSnapshot(): VaultSnapshot = synchronized(lock) {
        VaultSnapshot(
            aaguid = aaguid.copyOf(),
            pinState = getPinState(),
            credentials = credentials.toList(),
        )
    }

    override fun importSnapshot(snapshot: VaultSnapshot) {
        synchronized(lock) {
            aaguid = snapshot.aaguid.copyOf()
            pinState = snapshot.pinState.copy(pinHash = snapshot.pinState.pinHash?.copyOf())
            credentials.clear()
            credentials.addAll(snapshot.credentials)
        }
    }

    override fun recordAudit(event: AuditEvent) {
        synchronized(lock) {
            auditEvents.add(0, event)
            if (auditEvents.size > 100) {
                auditEvents.removeAt(auditEvents.lastIndex)
            }
        }
    }

    override fun listAuditEvents(): List<AuditEvent> = synchronized(lock) {
        auditEvents.toList()
    }

    companion object {
        // 16-byte AAGUID identifying Android FIDO Key
        val DEFAULT_TEST_AAGUID = byteArrayOf(
            0x41, 0x4E, 0x44, 0x52, 0x4F, 0x49, 0x44, 0x46,
            0x49, 0x44, 0x4F, 0x32, 0x4B, 0x45, 0x59, 0x01,
        )
    }
}
