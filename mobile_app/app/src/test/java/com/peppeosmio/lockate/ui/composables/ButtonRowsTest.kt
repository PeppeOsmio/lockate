package com.peppeosmio.lockate.ui.composables

import org.junit.Assert.assertEquals
import org.junit.Test

class ButtonRowsTest {
    @Test
    fun `buttons that fit share the row equally`() {
        assertEquals(listOf(listOf(100, 100, 100)), buttonRows(listOf(80, 100, 90), 10, 320))
    }

    @Test
    fun `a button wider than its share takes room from the others`() {
        assertEquals(listOf(listOf(83, 123, 94)), buttonRows(listOf(80, 120, 91), 10, 320))
    }

    @Test
    fun `buttons that do not fit together go to a new row, which they fill`() {
        assertEquals(
            listOf(listOf(125, 185), listOf(320)),
            buttonRows(listOf(110, 170, 120), 10, 320),
        )
    }

    @Test
    fun `a button wider than the screen gets a row of its own, as wide as the screen`() {
        assertEquals(
            listOf(listOf(320), listOf(320), listOf(320)),
            buttonRows(listOf(100, 400, 100), 10, 320),
        )
    }

    @Test
    fun `a single button fills the row`() {
        assertEquals(listOf(listOf(320)), buttonRows(listOf(80), 10, 320))
    }
}
