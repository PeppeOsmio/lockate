package com.peppeosmio.lockate.ui.composables

import org.junit.Assert.assertEquals
import org.junit.Test

class ListRoomTest {
    @Test
    fun `before the list is placed the room is nothing`() {
        // the group picker cap is 60% of the screen and an expanded sheet starts near 40%
        assertEquals(0f, listRoomPx(0f, 2000, sheetTopPx = 800f, imeBottomPx = 0, capPx = 1200f))
        assertEquals(0f, listRoomPx(300f, 0, sheetTopPx = 800f, imeBottomPx = 0, capPx = 1200f))
    }

    @Test
    fun `the list keeps the cap when the sheet and the keyboard are below it`() {
        assertEquals(
            800f,
            listRoomPx(300f, 2000, sheetTopPx = 1600f, imeBottomPx = 0, capPx = 800f),
        )
    }

    @Test
    fun `the list stops at the keyboard when the keyboard reaches higher than the sheet`() {
        assertEquals(
            800f,
            listRoomPx(300f, 2000, sheetTopPx = 1600f, imeBottomPx = 900, capPx = 2000f),
        )
    }

    @Test
    fun `the list stops at the sheet when the sheet reaches higher than the keyboard`() {
        assertEquals(
            600f,
            listRoomPx(300f, 2000, sheetTopPx = 900f, imeBottomPx = 400, capPx = 2000f),
        )
    }

    @Test
    fun `a keyboard taller than the screen leaves no room`() {
        assertEquals(
            0f,
            listRoomPx(300f, 2000, sheetTopPx = null, imeBottomPx = 2500, capPx = 2000f),
        )
    }
}
