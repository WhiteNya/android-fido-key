package dev.antigravity.fidokey.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CtapCryptoTest {
    @Test
    fun es256SignAndCoseRoundTrip() {
        val kp = CtapCrypto.generateEs256KeyPair()
        val payload = "fido2-test-payload".toByteArray()
        val sig = CtapCrypto.signEs256(kp.private.encoded, payload)
        assertTrue(CtapCrypto.verifyEs256(kp.public.encoded, payload, sig))

        val cose = CtapCrypto.publicKeyToCoseKey(kp.public.encoded)
        assertEquals(2L, cose[1L]?.asLong())
        assertEquals(-7L, cose[3L]?.asLong())
        assertEquals(1L, cose[-1L]?.asLong())
        assertEquals(32, cose[-2L]?.asBytes()?.size)
        assertEquals(32, cose[-3L]?.asBytes()?.size)

        val reconstructed = CtapCrypto.coseKeyToPublicKey(cose)
        assertArrayEquals(kp.public.encoded, reconstructed.encoded)

        val raw = CtapCrypto.publicKeyToRawUncompressed(kp.public.encoded)
        assertEquals(65, raw.size)
        assertEquals(0x04.toByte(), raw[0])
    }

    @Test
    fun ecdhSharedSecretsMatchOnBothSides() {
        val alice = CtapCrypto.generateEs256KeyPair()
        val bob = CtapCrypto.generateEs256KeyPair()
        val s1 = CtapCrypto.ecdhSharedSecret(alice.private, bob.public)
        val s2 = CtapCrypto.ecdhSharedSecret(bob.private, alice.public)
        assertEquals(32, s1.size)
        assertArrayEquals(s1, s2)
    }

    @Test
    fun aesGcmAndPbkdf2RoundTrip() {
        val key = CtapCrypto.pbkdf2HmacSha256("hunter2".toCharArray(), ByteArray(16) { 0x2A }, iterations = 1_000)
        assertEquals(32, key.size)
        val iv = CtapCrypto.randomBytes(12)
        val pt = "secret-vault-data".toByteArray()
        val ct = CtapCrypto.aes256GcmEncrypt(key, iv, pt, aad = "v1".toByteArray())
        val decrypted = CtapCrypto.aes256GcmDecrypt(key, iv, ct, aad = "v1".toByteArray())
        assertArrayEquals(pt, decrypted)
    }
}
