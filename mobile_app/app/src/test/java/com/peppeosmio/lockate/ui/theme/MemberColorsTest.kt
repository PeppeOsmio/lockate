package com.peppeosmio.lockate.ui.theme

import com.peppeosmio.lockate.domain.anonymous_group.AGMember
import kotlinx.datetime.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class MemberColorsTest {

    private fun member(id: String, joined: Int) =
        AGMember(
            internalId = 1,
            id = id,
            name = id,
            createdAt = LocalDateTime(2026, 11, joined, 10, 0),
            lastLocationRecord = null,
            isAGAdmin = false,
        )

    @Test
    fun `members get a slot each in the order they joined`() {
        val slots = memberColorSlots(listOf(member("c", 3), member("a", 1), member("b", 2)))
        assertEquals(mapOf("a" to 0, "b" to 1, "c" to 2), slots)
    }

    @Test
    fun `a new member never changes the slot of the others`() {
        val before = memberColorSlots(listOf(member("a", 1), member("b", 2)))
        val after = memberColorSlots(listOf(member("a", 1), member("b", 2), member("c", 3)))
        assertEquals(before, after.filterKeys { it in before })
    }

    @Test
    fun `the id breaks a tie`() {
        val slots = memberColorSlots(listOf(member("b", 1), member("a", 1)))
        assertEquals(mapOf("a" to 0, "b" to 1), slots)
    }
}
