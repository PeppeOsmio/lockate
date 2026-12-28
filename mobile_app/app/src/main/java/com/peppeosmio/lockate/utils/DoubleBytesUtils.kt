package com.peppeosmio.lockate.utils

object DoubleBytesUtils {
    /** The IEEE 754 bits of [value], big endian */
    fun doubleToByteArray(value: Double): ByteArray {
        val bits = value.toBits()
        return ByteArray(8) { i -> (bits ushr ((7 - i) * 8)).toByte() }
    }

    @Throws(IllegalArgumentException::class)
    fun byteArrayToDouble(bytes: ByteArray): Double {
        if (bytes.size != 8) {
            throw IllegalArgumentException("Byte array must be exactly 8 bytes long")
        }
        var bits = 0L
        for (i in 0..7) {
            val bitsUnsigned = bytes[i].toLong() and 0xFF
            bits = bits or (bitsUnsigned shl ((7 - i) * 8))
        }
        return Double.fromBits(bits)
    }
}
