package dev.antigravity.fidokey.protocol

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

class CborDecodeException(message: String) : IllegalArgumentException(message)

sealed class CborValue {
    data class CborUInt(val value: Long) : CborValue() {
        init {
            require(value >= 0L) { "CborUInt must be non-negative: $value" }
        }
    }

    data class CborNInt(val value: Long) : CborValue() {
        init {
            require(value < 0L) { "CborNInt must be negative: $value" }
        }
    }

    data class CborBytes(val value: ByteArray) : CborValue() {
        override fun equals(other: Any?): Boolean =
            this === other || (other is CborBytes && value.contentEquals(other.value))

        override fun hashCode(): Int = value.contentHashCode()
    }

    data class CborText(val value: String) : CborValue()

    data class CborArray(val items: List<CborValue>) : CborValue()

    data class CborMap(val entries: Map<CborValue, CborValue>) : CborValue() {
        operator fun get(key: Long): CborValue? = entries[Cbor.int(key)]
        operator fun get(key: String): CborValue? = entries[CborText(key)]
    }

    data class CborBool(val value: Boolean) : CborValue()

    data object CborNull : CborValue()
}

fun CborValue.asMap(): CborValue.CborMap =
    this as? CborValue.CborMap ?: throw CborDecodeException("Expected CBOR map, got $this")

fun CborValue.asArray(): CborValue.CborArray =
    this as? CborValue.CborArray ?: throw CborDecodeException("Expected CBOR array, got $this")

fun CborValue.asBytes(): ByteArray =
    (this as? CborValue.CborBytes)?.value ?: throw CborDecodeException("Expected CBOR bytes, got $this")

fun CborValue.asText(): String =
    (this as? CborValue.CborText)?.value ?: throw CborDecodeException("Expected CBOR text, got $this")

fun CborValue.asLong(): Long = when (this) {
    is CborValue.CborUInt -> value
    is CborValue.CborNInt -> value
    else -> throw CborDecodeException("Expected CBOR integer, got $this")
}

fun CborValue.asInt(): Int = asLong().toInt()

fun CborValue.asBool(): Boolean =
    (this as? CborValue.CborBool)?.value ?: throw CborDecodeException("Expected CBOR bool, got $this")

object Cbor {
    fun int(value: Long): CborValue =
        if (value >= 0L) CborValue.CborUInt(value) else CborValue.CborNInt(value)

    fun int(value: Int): CborValue = int(value.toLong())

    fun mapOf(vararg pairs: Pair<CborValue, CborValue>): CborValue.CborMap =
        CborValue.CborMap(linkedMapOf(*pairs))

    fun encode(value: CborValue): ByteArray {
        val out = ByteArrayOutputStream()
        encodeInto(value, out)
        return out.toByteArray()
    }

    fun decode(bytes: ByteArray): CborValue {
        if (bytes.isEmpty()) throw CborDecodeException("Empty CBOR input")
        val reader = Reader(bytes)
        val result = decodeItem(reader)
        if (!reader.isAtEnd()) {
            throw CborDecodeException("Trailing bytes in CBOR input at offset ${reader.pos}")
        }
        return result
    }

    private fun encodeInto(value: CborValue, out: ByteArrayOutputStream) {
        when (value) {
            is CborValue.CborUInt -> writeHeader(out, 0, value.value)
            is CborValue.CborNInt -> writeHeader(out, 1, -1L - value.value)
            is CborValue.CborBytes -> {
                writeHeader(out, 2, value.value.size.toLong())
                out.write(value.value)
            }
            is CborValue.CborText -> {
                val utf8 = value.value.toByteArray(StandardCharsets.UTF_8)
                writeHeader(out, 3, utf8.size.toLong())
                out.write(utf8)
            }
            is CborValue.CborArray -> {
                writeHeader(out, 4, value.items.size.toLong())
                for (item in value.items) {
                    encodeInto(item, out)
                }
            }
            is CborValue.CborMap -> {
                val sorted = value.entries.entries.map { (k, v) ->
                    val kBytes = encode(k)
                    Triple(kBytes, k, v)
                }.sortedWith { a, b -> compareCanonicalKeys(a.first, b.first) }
                writeHeader(out, 5, sorted.size.toLong())
                for ((kBytes, _, v) in sorted) {
                    out.write(kBytes)
                    encodeInto(v, out)
                }
            }
            is CborValue.CborBool -> out.write(if (value.value) 0xF5 else 0xF4)
            CborValue.CborNull -> out.write(0xF6)
        }
    }

    /**
     * CTAP2 canonical CBOR key ordering:
     * 1. Lower major type sorts first.
     * 2. Shorter encoded key byte length sorts first.
     * 3. Lexicographical unsigned byte order.
     */
    private fun compareCanonicalKeys(a: ByteArray, b: ByteArray): Int {
        val majorA = (a[0].toInt() ushr 5) and 0x07
        val majorB = (b[0].toInt() ushr 5) and 0x07
        if (majorA != majorB) return majorA.compareTo(majorB)
        if (a.size != b.size) return a.size.compareTo(b.size)
        for (i in a.indices) {
            val ua = a[i].toInt() and 0xFF
            val ub = b[i].toInt() and 0xFF
            if (ua != ub) return ua.compareTo(ub)
        }
        return 0
    }

    private fun writeHeader(out: ByteArrayOutputStream, majorType: Int, arg: Long) {
        val prefix = majorType shl 5
        when {
            arg < 0L -> throw IllegalArgumentException("Negative CBOR header argument: $arg")
            arg <= 23L -> out.write(prefix or arg.toInt())
            arg <= 0xFFL -> {
                out.write(prefix or 24)
                out.write(arg.toInt() and 0xFF)
            }
            arg <= 0xFFFFL -> {
                out.write(prefix or 25)
                out.write((arg ushr 8).toInt() and 0xFF)
                out.write(arg.toInt() and 0xFF)
            }
            arg <= 0xFFFFFFFFL -> {
                out.write(prefix or 26)
                out.write((arg ushr 24).toInt() and 0xFF)
                out.write((arg ushr 16).toInt() and 0xFF)
                out.write((arg ushr 8).toInt() and 0xFF)
                out.write(arg.toInt() and 0xFF)
            }
            else -> {
                out.write(prefix or 27)
                for (shift in 56 downTo 0 step 8) {
                    out.write((arg ushr shift).toInt() and 0xFF)
                }
            }
        }
    }

    private fun decodeItem(reader: Reader): CborValue {
        val initial = reader.readByte()
        val major = (initial ushr 5) and 0x07
        val addl = initial and 0x1F
        return when (major) {
            0 -> CborValue.CborUInt(readArg(reader, addl))
            1 -> {
                val raw = readArg(reader, addl)
                if (raw == Long.MAX_VALUE) {
                    throw CborDecodeException("CBOR negative integer overflow")
                }
                CborValue.CborNInt(-1L - raw)
            }
            2 -> {
                val len = readLength(reader, addl)
                CborValue.CborBytes(reader.readBytes(len))
            }
            3 -> {
                val len = readLength(reader, addl)
                val bytes = reader.readBytes(len)
                CborValue.CborText(String(bytes, StandardCharsets.UTF_8))
            }
            4 -> {
                val count = readLength(reader, addl)
                val list = ArrayList<CborValue>(minOf(count, 1024))
                repeat(count) {
                    list.add(decodeItem(reader))
                }
                CborValue.CborArray(list)
            }
            5 -> {
                val count = readLength(reader, addl)
                val map = LinkedHashMap<CborValue, CborValue>(minOf(count, 1024))
                repeat(count) {
                    val k = decodeItem(reader)
                    val v = decodeItem(reader)
                    map[k] = v
                }
                CborValue.CborMap(map)
            }
            7 -> when (addl) {
                20 -> CborValue.CborBool(false)
                21 -> CborValue.CborBool(true)
                22 -> CborValue.CborNull
                else -> throw CborDecodeException("Unsupported simple/float CBOR value: 0x${initial.toString(16)}")
            }
            else -> throw CborDecodeException("Unsupported CBOR major type: $major")
        }
    }

    private fun readLength(reader: Reader, addl: Int): Int {
        val len = readArg(reader, addl)
        if (len < 0L || len > Int.MAX_VALUE.toLong() || len > reader.remaining().toLong()) {
            // For arrays/maps len is item count, which still cannot exceed remaining bytes
            throw CborDecodeException("CBOR length out of bounds: $len (remaining=${reader.remaining()})")
        }
        return len.toInt()
    }

    private fun readArg(reader: Reader, addl: Int): Long = when {
        addl <= 23 -> addl.toLong()
        addl == 24 -> reader.readByte().toLong()
        addl == 25 -> {
            val b0 = reader.readByte().toLong()
            val b1 = reader.readByte().toLong()
            (b0 shl 8) or b1
        }
        addl == 26 -> {
            var acc = 0L
            repeat(4) { acc = (acc shl 8) or reader.readByte().toLong() }
            acc
        }
        addl == 27 -> {
            var acc = 0L
            repeat(8) { acc = (acc shl 8) or reader.readByte().toLong() }
            if (acc < 0L) throw CborDecodeException("CBOR uint64 exceeds signed Long range")
            acc
        }
        else -> throw CborDecodeException("Indefinite or invalid CBOR additional info: $addl")
    }

    private class Reader(private val data: ByteArray) {
        var pos: Int = 0
            private set

        fun isAtEnd(): Boolean = pos >= data.size
        fun remaining(): Int = data.size - pos

        fun readByte(): Int {
            if (pos >= data.size) throw CborDecodeException("Unexpected end of CBOR input at $pos")
            return data[pos++].toInt() and 0xFF
        }

        fun readBytes(len: Int): ByteArray {
            if (len < 0 || pos + len > data.size) {
                throw CborDecodeException("Unexpected end of CBOR bytes: need $len at $pos (size=${data.size})")
            }
            val slice = data.copyOfRange(pos, pos + len)
            pos += len
            return slice
        }
    }
}
