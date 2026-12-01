package dev.antigravity.fidokey.vault

import dev.antigravity.fidokey.protocol.CtapCrypto
import dev.antigravity.fidokey.protocol.VaultSnapshot
import org.json.JSONObject
import java.util.Base64

class InvalidBackupPasswordException(message: String, cause: Throwable? = null) :
    Exception(message, cause)

object BackupManager {
    private const val FORMAT = "fidokey-backup"
    private const val VERSION = 1
    const val DEFAULT_ITERATIONS = 210_000

    fun exportBackup(
        snapshot: VaultSnapshot,
        password: CharArray,
        iterations: Int = DEFAULT_ITERATIONS,
    ): ByteArray {
        require(password.isNotEmpty()) { "Backup password must not be empty" }
        val salt = CtapCrypto.randomBytes(16)
        val iv = CtapCrypto.randomBytes(12)
        val key = CtapCrypto.pbkdf2HmacSha256(password, salt, iterations)
        val plaintext = VaultCodec.encodeSnapshot(snapshot)
        val aad = "$FORMAT:v$VERSION".toByteArray(Charsets.UTF_8)
        val ciphertext = CtapCrypto.aes256GcmEncrypt(key, iv, plaintext, aad = aad)

        val encoder = Base64.getEncoder()
        val envelope = JSONObject().apply {
            put("format", FORMAT)
            put("version", VERSION)
            put("kdf", "PBKDF2WithHmacSHA256")
            put("iterations", iterations)
            put("salt", encoder.encodeToString(salt))
            put("iv", encoder.encodeToString(iv))
            put("ciphertext", encoder.encodeToString(ciphertext))
        }
        return envelope.toString(2).toByteArray(Charsets.UTF_8)
    }

    fun importBackup(data: ByteArray, password: CharArray): VaultSnapshot {
        if (password.isEmpty()) {
            throw InvalidBackupPasswordException("密碼不可為空")
        }
        return try {
            val envelope = JSONObject(String(data, Charsets.UTF_8))
            if (envelope.optString("format") != FORMAT || envelope.optInt("version") != VERSION) {
                throw InvalidBackupPasswordException("不支援的備份檔格式")
            }
            val iterations = envelope.getInt("iterations")
            if (iterations < 1_000 || iterations > 2_000_000) {
                throw InvalidBackupPasswordException("備份檔 KDF 參數異常")
            }
            val decoder = Base64.getDecoder()
            val salt = decoder.decode(envelope.getString("salt"))
            val iv = decoder.decode(envelope.getString("iv"))
            val ciphertext = decoder.decode(envelope.getString("ciphertext"))
            val key = CtapCrypto.pbkdf2HmacSha256(password, salt, iterations)
            val aad = "$FORMAT:v$VERSION".toByteArray(Charsets.UTF_8)
            val plaintext = CtapCrypto.aes256GcmDecrypt(key, iv, ciphertext, aad = aad)
            VaultCodec.decodeSnapshot(plaintext)
        } catch (e: InvalidBackupPasswordException) {
            throw e
        } catch (e: Exception) {
            throw InvalidBackupPasswordException("備份密碼錯誤或檔案已損毀", e)
        }
    }
}
