package com.peppeosmio.lockate.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DoubleBytesUtilsTest {

    private val values =
        listOf(
            0.0,
            -0.0,
            1.0,
            -1.0,
            40.8517746,
            -14.2681244,
            Double.MIN_VALUE,
            Double.MAX_VALUE,
            Double.NaN,
            Double.POSITIVE_INFINITY,
            Double.NEGATIVE_INFINITY,
        )

    @Test
    fun `round trip preserves the original value`() {
        for (value in values) {
            val bytes = DoubleBytesUtils.doubleToByteArray(value)
            val roundTripped = DoubleBytesUtils.byteArrayToDouble(bytes)
            assertTrue(
                "expected $value but got $roundTripped",
                value.toRawBits() == roundTripped.toRawBits(),
            )
        }
    }

    @Test
    fun `the first byte is the most significant`() {
        assertEquals(
            listOf<Byte>(0x3F, 0xF0.toByte(), 0, 0, 0, 0, 0, 0),
            DoubleBytesUtils.doubleToByteArray(1.0).toList(),
        )
    }

    @Test
    fun `byteArrayToDouble throws IllegalArgumentException for a 7 byte array`() {
        assertThrows(IllegalArgumentException::class.java) {
            DoubleBytesUtils.byteArrayToDouble(ByteArray(7))
        }
    }

    @Test
    fun `byteArrayToDouble throws IllegalArgumentException for a 9 byte array`() {
        assertThrows(IllegalArgumentException::class.java) {
            DoubleBytesUtils.byteArrayToDouble(ByteArray(9))
        }
    }
}
