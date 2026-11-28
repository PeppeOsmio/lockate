package com.peppeosmio.lockate.ui.screens.anonymous_group_details

import com.peppeosmio.lockate.domain.Coordinates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MemberGroupsTest {

    private fun point(id: String, name: String = id) =
        MapPoint(
            id = id,
            name = name,
            coordinates = Coordinates(41.89, 12.49),
            isOld = false,
            isSelected = false,
        )

    @Test
    fun `a group is ordered by name, the followed member first`() {
        val members = listOf(point("s", "Sara"), point("m", "Marco"), point("l", "luca"))
        assertEquals(listOf("l", "m", "s"), groupOrder(members, followedId = null).map { it.id })
        assertEquals(listOf("s", "l", "m"), groupOrder(members, followedId = "s").map { it.id })
    }

    @Test
    fun `the label names two people, or the first and how many others`() {
        assertEquals("Marco and Luca", groupLabel(listOf("Marco", "Luca")))
        assertEquals("Marco and 2 others", groupLabel(listOf("Marco", "Luca", "Sara")))
        assertEquals("Marco and 3 others", groupLabel(listOf("Marco", "Luca", "Sara", "Anna")))
    }

    @Test
    fun `positions within 25 m are the same spot`() {
        val home = Coordinates(41.890000, 12.490000)
        // about 11 m north
        val kitchen = Coordinates(41.890100, 12.490000)
        // about 111 m north
        val street = Coordinates(41.891000, 12.490000)
        assertTrue(isSameSpot(listOf(home, kitchen)))
        assertFalse(isSameSpot(listOf(home, kitchen, street)))
    }
}
