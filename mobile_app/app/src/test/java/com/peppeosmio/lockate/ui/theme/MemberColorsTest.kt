package com.peppeosmio.lockate.ui.theme

import androidx.compose.ui.graphics.Color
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

    @Test
    fun `the first three members get hues a third of the wheel apart`() {
        val (a, b, c) = MEMBER_HUE_TURNS
        assertEquals(setOf(120f), setOf(hueGap(a, b), hueGap(b, c), hueGap(a, c)))
    }

    @Test
    fun `the five colours are five different hues`() {
        assertEquals(5, MEMBER_HUE_TURNS.map { it % 360f }.toSet().size)
    }

    @Test
    fun `this phone's member has their own colour, whatever their slot`() {
        val me = ColorPair(Color.Red, Color.White)
        val others = listOf(Color.Blue, Color.Green).map { ColorPair(it, Color.White) }
        val colors =
            LockateColors(
                still = Color.Gray,
                onFoot = Color.Gray,
                onBicycle = Color.Gray,
                inVehicle = Color.Gray,
                me = me,
                members = others,
            )
        val slots = mapOf("a" to 0, "b" to 1)
        assertEquals(me, colors.member("a", slots, isMe = true))
        assertEquals(others[1], colors.member("b", slots))
    }

    private fun hueGap(a: Float, b: Float): Float {
        val gap = Math.floorMod((a - b).toInt(), 360).toFloat()
        return minOf(gap, 360f - gap)
    }
}
