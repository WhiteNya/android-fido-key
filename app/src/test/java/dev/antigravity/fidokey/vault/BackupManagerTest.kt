package dev.antigravity.fidokey.vault

import dev.antigravity.fidokey.protocol.CredentialRecord
import dev.antigravity.fidokey.protocol.CtapCrypto
import dev.antigravity.fidokey.protocol.PinState
import dev.antigravity.fidokey.protocol.VaultSnapshot
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class BackupManagerTest {
    @Test
    fun exportAndImportRoundTripsSnapshotAndRejectsWrongPasswordOrTampering() {
        val kp = CtapCrypto.generateEs256KeyPair()
        val cred = CredentialRecord(
            credentialId = byteArrayOf(10, 20, 30, 40),
            rpId = "github.com",
            rpName = "GitHub",
            userId = byteArrayOf(1, 2, 3),
            userName = "whitenya",
            userDisplayName = "WhiteNya",
            privateKeyPkcs8 = kp.private.encoded,
            publicKeyX509 = kp.public.encoded,
            signCount = 42L,
            discoverable = true,
            createdAtEpochMs = 1_700_000_000_000L,
        )
        val snapshot = VaultSnapshot(
            aaguid = CtapCrypto.randomBytes(16),
            pinState = PinState(pinHash = CtapCrypto.sha256("2468".toByteArray()).copyOf(16), pinRetries = 7),
            credentials = listOf(cred),
        )

        val backupBytes = BackupManager.exportBackup(snapshot, "StrongPass!123".toCharArray(), iterations = 1_000)
        val restored = BackupManager.importBackup(backupBytes, "StrongPass!123".toCharArray())
        assertEquals(snapshot, restored)
        assertArrayEquals(kp.private.encoded, restored.credentials[0].privateKeyPkcs8)

        assertThrows(InvalidBackupPasswordException::class.java) {
            BackupManager.importBackup(backupBytes, "WrongPass".toCharArray())
        }

        val tampered = backupBytes.copyOf()
        tampered[tampered.size - 10] = (tampered[tampered.size - 10].toInt() xor 0x55).toByte()
        assertThrows(InvalidBackupPasswordException::class.java) {
            BackupManager.importBackup(tampered, "StrongPass!123".toCharArray())
        }
    }
}
