package dev.antigravity.fidokey.protocol

import java.math.BigInteger
import java.security.AlgorithmParameters
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

object CtapCrypto {
    private val secureRandom = SecureRandom()

    private val p256Spec: ECParameterSpec by lazy {
        val params = AlgorithmParameters.getInstance("EC")
        params.init(ECGenParameterSpec("secp256r1"))
        params.getParameterSpec(ECParameterSpec::class.java)
    }

    fun randomBytes(length: Int): ByteArray = ByteArray(length).also { secureRandom.nextBytes(it) }

    fun generateEs256KeyPair(): KeyPair {
        val gen = KeyPairGenerator.getInstance("EC")
        gen.initialize(ECGenParameterSpec("secp256r1"), secureRandom)
        return gen.generateKeyPair()
    }

    fun decodePrivateKey(pkcs8: ByteArray): PrivateKey =
        KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(pkcs8))

    fun decodePublicKey(x509: ByteArray): PublicKey =
        KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(x509))

    fun signEs256(privateKeyPkcs8: ByteArray, data: ByteArray): ByteArray {
        val privateKey = decodePrivateKey(privateKeyPkcs8)
        val sig = Signature.getInstance("SHA256withECDSA")
        sig.initSign(privateKey, secureRandom)
        sig.update(data)
        return sig.sign()
    }

    fun verifyEs256(publicKeyX509: ByteArray, data: ByteArray, signatureDer: ByteArray): Boolean {
        val publicKey = decodePublicKey(publicKeyX509)
        val sig = Signature.getInstance("SHA256withECDSA")
        sig.initVerify(publicKey)
        sig.update(data)
        return sig.verify(signatureDer)
    }

    fun publicKeyToCoseKey(publicKeyX509: ByteArray): CborValue.CborMap {
        val ecPub = decodePublicKey(publicKeyX509) as ECPublicKey
        return ecPublicKeyToCoseKey(ecPub, alg = -7L)
    }

    fun ecPublicKeyToCoseKey(ecPub: ECPublicKey, alg: Long): CborValue.CborMap {
        val x = bigIntTo32Bytes(ecPub.w.affineX)
        val y = bigIntTo32Bytes(ecPub.w.affineY)
        return Cbor.mapOf(
            Cbor.int(1) to Cbor.int(2),      // kty: EC2
            Cbor.int(3) to Cbor.int(alg),    // alg: -7 (ES256) or -25 (ECDH-ES+HKDF-256)
            Cbor.int(-1) to Cbor.int(1),     // crv: P-256
            Cbor.int(-2) to CborValue.CborBytes(x),
            Cbor.int(-3) to CborValue.CborBytes(y),
        )
    }

    fun publicKeyToRawUncompressed(publicKeyX509: ByteArray): ByteArray {
        val ecPub = decodePublicKey(publicKeyX509) as ECPublicKey
        val x = bigIntTo32Bytes(ecPub.w.affineX)
        val y = bigIntTo32Bytes(ecPub.w.affineY)
        return byteArrayOf(0x04) + x + y
    }

    fun coseKeyToPublicKey(coseMap: CborValue.CborMap): ECPublicKey {
        val kty = coseMap[1L]?.asLong()
            ?: throw IllegalArgumentException("Missing COSE key kty")
        val crv = coseMap[-1L]?.asLong()
            ?: throw IllegalArgumentException("Missing COSE key crv")
        if (kty != 2L || crv != 1L) {
            throw IllegalArgumentException("Unsupported COSE key kty=$kty crv=$crv")
        }
        val x = coseMap[-2L]?.asBytes() ?: throw IllegalArgumentException("Missing COSE x")
        val y = coseMap[-3L]?.asBytes() ?: throw IllegalArgumentException("Missing COSE y")
        if (x.size != 32 || y.size != 32) {
            throw IllegalArgumentException("Invalid P-256 coordinate sizes: x=${x.size}, y=${y.size}")
        }
        val point = ECPoint(BigInteger(1, x), BigInteger(1, y))
        val spec = ECPublicKeySpec(point, p256Spec)
        return KeyFactory.getInstance("EC").generatePublic(spec) as ECPublicKey
    }

    fun ecdhSharedSecret(privateKey: PrivateKey, peerPublicKey: PublicKey): ByteArray {
        val ka = KeyAgreement.getInstance("ECDH")
        ka.init(privateKey)
        ka.doPhase(peerPublicKey, true)
        val secret = ka.generateSecret()
        return padOrTrim32(secret)
    }

    fun sha256(data: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(data)

    fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data)
    }

    fun hkdfSha256(ikm: ByteArray, salt: ByteArray, info: ByteArray, length: Int): ByteArray {
        val actualSalt = if (salt.isEmpty()) ByteArray(32) else salt
        val prk = hmacSha256(actualSalt, ikm)
        val result = ByteArray(length)
        var t = ByteArray(0)
        var offset = 0
        var counter = 1
        while (offset < length) {
            t = hmacSha256(prk, t + info + byteArrayOf(counter.toByte()))
            val copyLen = minOf(t.size, length - offset)
            System.arraycopy(t, 0, result, offset, copyLen)
            offset += copyLen
            counter++
        }
        return result
    }

    fun aes256CbcEncrypt(key: ByteArray, iv: ByteArray, plaintext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/CBC/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        return cipher.doFinal(plaintext)
    }

    fun aes256CbcDecrypt(key: ByteArray, iv: ByteArray, ciphertext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/CBC/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        return cipher.doFinal(ciphertext)
    }

    fun aes256GcmEncrypt(
        key: ByteArray,
        iv: ByteArray,
        plaintext: ByteArray,
        aad: ByteArray? = null,
    ): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        if (aad != null) cipher.updateAAD(aad)
        return cipher.doFinal(plaintext)
    }

    fun aes256GcmDecrypt(
        key: ByteArray,
        iv: ByteArray,
        ciphertextWithTag: ByteArray,
        aad: ByteArray? = null,
    ): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        if (aad != null) cipher.updateAAD(aad)
        return cipher.doFinal(ciphertextWithTag)
    }

    fun pbkdf2HmacSha256(password: CharArray, salt: ByteArray, iterations: Int = 210_000): ByteArray {
        val spec = PBEKeySpec(password, salt, iterations, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    fun bigIntTo32Bytes(value: BigInteger): ByteArray {
        val raw = value.toByteArray()
        return padOrTrim32(raw)
    }

    private fun padOrTrim32(raw: ByteArray): ByteArray {
        if (raw.size == 32) return raw
        if (raw.size > 32) {
            return raw.copyOfRange(raw.size - 32, raw.size)
        }
        val out = ByteArray(32)
        System.arraycopy(raw, 0, out, 32 - raw.size, raw.size)
        return out
    }
}
