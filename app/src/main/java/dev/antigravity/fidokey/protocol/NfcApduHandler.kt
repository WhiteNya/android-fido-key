package dev.antigravity.fidokey.protocol

import java.io.ByteArrayOutputStream

class NfcApduHandler(
    private val ctap2Processor: Ctap2Processor,
    private val u2fProcessor: U2fProcessor,
) {
    private var fidoSelected: Boolean = false
    private val chainedCommandBuffer = ByteArrayOutputStream()
    private var pendingResponseBody: ByteArray = ByteArray(0)
    private var pendingResponseOffset: Int = 0
    private var pendingFinalSw: ByteArray = SW_OK

    fun isSelectFidoAid(apdu: ByteArray): Boolean {
        if (apdu.size < 5) return false
        val cla = apdu[0].toInt() and 0xFF
        val ins = apdu[1].toInt() and 0xFF
        if (cla != 0x00 || ins != 0xA4) return false
        val parsed = parseApdu(apdu) ?: return false
        return parsed.data.contentEquals(FIDO_AID)
    }

    suspend fun processApdu(apdu: ByteArray): ByteArray {
        if (apdu.size < 4) return sw(0x6700)
        val cla = apdu[0].toInt() and 0xFF
        val ins = apdu[1].toInt() and 0xFF

        if (isSelectFidoAid(apdu)) {
            fidoSelected = true
            chainedCommandBuffer.reset()
            clearPendingResponse()
            return "U2F_V2".toByteArray(Charsets.US_ASCII) + SW_OK
        }

        // ISO 7816-4 GET RESPONSE (00 C0 00 00 Le)
        if ((cla == 0x00 || cla == 0x80) && ins == 0xC0) {
            val parsed = parseApdu(apdu) ?: return sw(0x6700)
            return nextResponseChunk(parsed.maxLe)
        }

        val parsed = parseApdu(apdu) ?: return sw(0x6700)

        // CTAP2 over NFC: INS = 0x10 (CLA 0x90 = chained, CLA 0x80 = final)
        if ((cla == 0x80 || cla == 0x90) && ins == 0x10) {
            clearPendingResponse()
            if (parsed.data.isNotEmpty()) {
                chainedCommandBuffer.write(parsed.data)
            }
            if (cla == 0x90) {
                return SW_OK
            }
            val fullCtapCmd = chainedCommandBuffer.toByteArray()
            chainedCommandBuffer.reset()
            val ctapResponse = ctap2Processor.process(fullCtapCmd, TransportType.NFC)
            return prepareChunkedResponse(ctapResponse, SW_OK, parsed.maxLe)
        }

        // Legacy U2F / CTAP1 over NFC: CLA = 0x00, INS = 0x01 / 0x02 / 0x03
        if (cla == 0x00 && ins in 0x01..0x03) {
            clearPendingResponse()
            val u2fFull = u2fProcessor.processApdu(apdu, TransportType.NFC)
            if (u2fFull.size < 2) return sw(0x6F00)
            val body = u2fFull.copyOfRange(0, u2fFull.size - 2)
            val finalSw = u2fFull.copyOfRange(u2fFull.size - 2, u2fFull.size)
            return prepareChunkedResponse(body, finalSw, parsed.maxLe)
        }

        // Any other proprietary or unknown INS
        return if (ins !in setOf(0xA4, 0xC0, 0x10, 0x01, 0x02, 0x03)) {
            sw(0x6D00)
        } else {
            sw(0x6E00)
        }
    }

    private fun prepareChunkedResponse(body: ByteArray, finalSw: ByteArray, maxLe: Int): ByteArray {
        val limit = maxLe.coerceAtLeast(1)
        if (body.size <= limit) {
            clearPendingResponse()
            return body + finalSw
        }
        pendingResponseBody = body
        pendingResponseOffset = limit
        pendingFinalSw = finalSw
        val remaining = body.size - limit
        val sw2 = if (remaining >= 256) 0x00 else remaining
        return body.copyOfRange(0, limit) + byteArrayOf(0x61.toByte(), sw2.toByte())
    }

    private fun nextResponseChunk(maxLe: Int): ByteArray {
        if (pendingResponseOffset >= pendingResponseBody.size) {
            return sw(0x6985)
        }
        val limit = maxLe.coerceAtLeast(1)
        val remaining = pendingResponseBody.size - pendingResponseOffset
        val take = minOf(limit, remaining)
        val chunk = pendingResponseBody.copyOfRange(pendingResponseOffset, pendingResponseOffset + take)
        pendingResponseOffset += take
        val stillLeft = pendingResponseBody.size - pendingResponseOffset
        return if (stillLeft > 0) {
            val sw2 = if (stillLeft >= 256) 0x00 else stillLeft
            chunk + byteArrayOf(0x61.toByte(), sw2.toByte())
        } else {
            val swOut = pendingFinalSw
            clearPendingResponse()
            chunk + swOut
        }
    }

    private fun clearPendingResponse() {
        pendingResponseBody = ByteArray(0)
        pendingResponseOffset = 0
        pendingFinalSw = SW_OK
    }

    private data class ParsedApdu(
        val data: ByteArray,
        val maxLe: Int,
    )

    private fun parseApdu(apdu: ByteArray): ParsedApdu? {
        if (apdu.size < 4) return null
        if (apdu.size == 4) return ParsedApdu(ByteArray(0), 256)
        val b4 = apdu[4].toInt() and 0xFF
        if (apdu.size == 5) {
            val le = if (b4 == 0) 256 else b4
            return ParsedApdu(ByteArray(0), le)
        }
        if (b4 != 0) {
            // Short APDU with Lc = b4
            val lc = b4
            if (apdu.size == 5 + lc) {
                return ParsedApdu(apdu.copyOfRange(5, 5 + lc), 256)
            }
            if (apdu.size == 6 + lc) {
                val leByte = apdu[5 + lc].toInt() and 0xFF
                val le = if (leByte == 0) 256 else leByte
                return ParsedApdu(apdu.copyOfRange(5, 5 + lc), le)
            }
            return null
        }
        // Extended APDU (b4 == 0)
        if (apdu.size == 7) {
            val extLe = ((apdu[5].toInt() and 0xFF) shl 8) or (apdu[6].toInt() and 0xFF)
            return ParsedApdu(ByteArray(0), if (extLe == 0) 65536 else extLe)
        }
        if (apdu.size < 7) return null
        val lc = ((apdu[5].toInt() and 0xFF) shl 8) or (apdu[6].toInt() and 0xFF)
        if (apdu.size == 7 + lc) {
            return ParsedApdu(apdu.copyOfRange(7, 7 + lc), 65536)
        }
        if (apdu.size == 9 + lc) {
            val extLe = ((apdu[7 + lc].toInt() and 0xFF) shl 8) or (apdu[8 + lc].toInt() and 0xFF)
            return ParsedApdu(apdu.copyOfRange(7, 7 + lc), if (extLe == 0) 65536 else extLe)
        }
        return null
    }

    private fun sw(code: Int): ByteArray =
        byteArrayOf(((code ushr 8) and 0xFF).toByte(), (code and 0xFF).toByte())

    companion object {
        val FIDO_AID = byteArrayOf(
            0xA0.toByte(), 0x00, 0x00, 0x06, 0x47, 0x2F, 0x00, 0x01,
        )
        private val SW_OK = byteArrayOf(0x90.toByte(), 0x00.toByte())
    }
}
