package com.example.domain

/**
 * Result of converting raw NFC UID bytes into the BDS reader chip ID.
 *
 * Example:
 * - Mobile UID bytes: 32:EC:93:CD
 * - Reversed bytes (printed on chip): CD 93 EC 32 (cd93ec32)
 * - Last 3 bytes of reversed order: 93 EC 32
 * - Facility Code (2nd byte of reversed order): 0x93 = 147
 * - Card Number (3rd & 4th byte of reversed order): 0xEC32 = 60466 (padded left with zeros to 5 digits)
 * - Resulting reader string: "147" + "60466" = "14760466"
 */
data class NfcCalculationResult(
    val rawHexColon: String,
    val reversedHexSpaced: String,
    val reversedHexCompact: String,
    val facilityCodeHex: String,
    val facilityCode: Int,
    val cardNumberHex: String,
    val cardNumberPadded: String,
    val calculatedId: String
)

object NfcUidCalculator {

    fun calculateFromBytes(uidBytes: ByteArray): Result<NfcCalculationResult> {
        if (uidBytes.size < 3) {
            return Result.failure(
                IllegalArgumentException("UID čipu musí obsahovat alespoň 3 bajty (zjištěno: ${uidBytes.size}).")
            )
        }

        val rawHexColon = uidBytes.joinToString(":") { byte ->
            "%02X".format(byte.toInt() and 0xFF)
        }

        val reversed = uidBytes.reversedArray()
        val reversedHexSpaced = reversed.joinToString(" ") { byte ->
            "%02X".format(byte.toInt() and 0xFF)
        }
        val reversedHexCompact = reversed.joinToString("") { byte ->
            "%02x".format(byte.toInt() and 0xFF)
        }

        // Last 3 bytes of reversed order
        val lastThreeStart = reversed.size - 3
        val facilityByte = reversed[lastThreeStart].toInt() and 0xFF
        val cardHighByte = reversed[lastThreeStart + 1].toInt() and 0xFF
        val cardLowByte = reversed[lastThreeStart + 2].toInt() and 0xFF

        val facilityCode = facilityByte
        val cardNumber = (cardHighByte shl 8) or cardLowByte
        val cardNumberPadded = cardNumber.toString().padStart(5, '0')
        val calculatedId = "$facilityCode$cardNumberPadded"

        val facilityCodeHex = "0x%02X".format(facilityByte)
        val cardNumberHex = "0x%02X%02X".format(cardHighByte, cardLowByte)

        return Result.success(
            NfcCalculationResult(
                rawHexColon = rawHexColon,
                reversedHexSpaced = reversedHexSpaced,
                reversedHexCompact = reversedHexCompact,
                facilityCodeHex = facilityCodeHex,
                facilityCode = facilityCode,
                cardNumberHex = cardNumberHex,
                cardNumberPadded = cardNumberPadded,
                calculatedId = calculatedId
            )
        )
    }

    /**
     * Parses hex UID input such as "32:EC:93:CD", "32 EC 93 CD", or "32EC93CD".
     * Returns null if the string is not a valid even-length hex byte sequence of >= 3 bytes.
     */
    fun parseHexUid(input: String): ByteArray? {
        val cleaned = input.trim()
            .replace(":", "")
            .replace("-", "")
            .replace(" ", "")
            .uppercase()

        if (cleaned.length < 6 || cleaned.length % 2 != 0) return null
        if (!cleaned.all { it in '0'..'9' || it in 'A'..'F' }) return null

        return ByteArray(cleaned.length / 2) { index ->
            cleaned.substring(index * 2, index * 2 + 2).toInt(16).toByte()
        }
    }
}
