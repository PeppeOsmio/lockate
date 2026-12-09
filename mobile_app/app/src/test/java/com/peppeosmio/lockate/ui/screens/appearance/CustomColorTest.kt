package com.peppeosmio.lockate.ui.screens.appearance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CustomColorTest {

    @Test
    fun `a hex code is read with or without the hash, in any case`() {
        val raspberry = 0xFFC2185B.toInt()
        assertEquals(raspberry, parseHex("C2185B"))
        assertEquals(raspberry, parseHex("#c2185b"))
        assertEquals(raspberry, parseHex(" #C2185B "))
    }

    @Test
    fun `anything else isn't a colour`() {
        assertNull(parseHex(""))
        assertNull(parseHex("C2185"))
        assertNull(parseHex("C2185BFF"))
        assertNull(parseHex("XYZXYZ"))
    }

    @Test
    fun `a sign isn't a digit`() {
        assertNull(parseHex("+12345"))
        assertNull(parseHex("-12345"))
    }

    @Test
    fun `a colour is written as six upper case digits`() {
        assertEquals("C2185B", hexOf(0xFFC2185B.toInt()))
        assertEquals("00897B", hexOf(0xFF00897B.toInt()))
    }

    @Test
    fun `hue and vividness are read back from the colour they make`() {
        val color = CustomColor(hue = 340f, chroma = 40f, tone = 50f)
        val back = CustomColor.of(color.argb)
        assertEquals(340f, back.hue, 1f)
        assertEquals(40f, back.chroma, 1f)
        assertEquals(50f, back.tone, 1f)
    }
}
