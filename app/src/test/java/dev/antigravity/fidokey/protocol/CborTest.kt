package dev.antigravity.fidokey.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class CborTest {
    @Test
    fun canonicalMapKeyOrderingMatchesCtap2Spec() {
        val map = Cbor.mapOf(
            CborValue.CborText("zz") to Cbor.int(1),
            CborValue.CborText("a") to Cbor.int(2),
            Cbor.int(-7) to Cbor.int(3),
            Cbor.int(-1) to Cbor.int(4),
            Cbor.int(10) to Cbor.int(5),
            Cbor.int(1) to Cbor.int(6),
        )
        val encoded = Cbor.encode(map)
        val decoded = Cbor.decode(encoded).asMap()

        val keysOrder = decoded.entries.keys.toList()
        // Major type 0 (1, 10) -> Major type 1 (-1 [0x20], -7 [0x26]) -> Major type 3 ("a", "zz")
        assertEquals(
            listOf(
                Cbor.int(1),
                Cbor.int(10),
                Cbor.int(-1),
                Cbor.int(-7),
                CborValue.CborText("a"),
                CborValue.CborText("zz"),
            ),
            keysOrder,
        )
    }

    @Test
    fun roundTripsAllPrimitivesAndNestedStructures() {
        val original = Cbor.mapOf(
            Cbor.int(1) to CborValue.CborText("hello"),
            Cbor.int(2) to CborValue.CborBytes(byteArrayOf(0x01, 0x02, 0xFF.toByte())),
            Cbor.int(3) to CborValue.CborArray(
                listOf(
                    CborValue.CborBool(true),
                    CborValue.CborBool(false),
                    CborValue.CborNull,
                    Cbor.int(-256),
                    Cbor.int(70_000),
                ),
            ),
        )
        val encoded = Cbor.encode(original)
        val decoded = Cbor.decode(encoded).asMap()
        assertEquals("hello", decoded[1L]?.asText())
        assertArrayEquals(byteArrayOf(0x01, 0x02, 0xFF.toByte()), decoded[2L]?.asBytes())
        val arr = decoded[3L]?.asArray()?.items!!
        assertEquals(true, arr[0].asBool())
        assertEquals(false, arr[1].asBool())
        assertEquals(CborValue.CborNull, arr[2])
        assertEquals(-256L, arr[3].asLong())
        assertEquals(70_000L, arr[4].asLong())
    }

    @Test
    fun rejectsTruncatedAndTrailingInputs() {
        assertThrows(CborDecodeException::class.java) {
            Cbor.decode(byteArrayOf())
        }
        assertThrows(CborDecodeException::class.java) {
            Cbor.decode(byteArrayOf(0x44, 0x01, 0x02)) // 4-byte bstr with only 2 bytes
        }
        assertThrows(CborDecodeException::class.java) {
            Cbor.decode(byteArrayOf(0x01, 0x02)) // trailing byte
        }
    }
}
