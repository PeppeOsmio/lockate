package com.peppeosmio.lockate.platform_service

import com.peppeosmio.lockate.domain.Coordinates
import com.peppeosmio.lockate.domain.LocationFix
import org.junit.Assert.assertEquals
import org.junit.Test

class UnknownActivityPaceTest {
    private val pace = UnknownActivityPace()

    // a thousandth of a degree of latitude is about 111 m
    private fun intervalAt(minute: Double, thousandths: Double, accuracy: Float = 10f) =
        pace.intervalAfter(
            LocationFix(
                Coordinates(45.0 + thousandths / 1000, 9.0),
                accuracy,
                (minute * 60_000).toLong(),
            )
        )

    @Test
    fun `in one spot for 5 minutes it slows down`() {
        assertEquals(5_000L, intervalAt(0.0, 0.0))
        assertEquals(5_000L, intervalAt(4.9, 0.1))
        assertEquals(60_000L, intervalAt(5.0, 0.0))
        assertEquals(60_000L, intervalAt(30.0, 0.1))
    }

    @Test
    fun `leaving the spot brings the pace back, for another 5 minutes`() {
        intervalAt(0.0, 0.0)
        assertEquals(60_000L, intervalAt(6.0, 0.0))

        assertEquals(5_000L, intervalAt(7.0, 1.0))
        assertEquals(5_000L, intervalAt(11.0, 1.0))
        assertEquals(60_000L, intervalAt(12.0, 1.0))
    }

    @Test
    fun `moving all the time it never slows down`() {
        val intervals = (0..20).map { intervalAt(it.toDouble(), it.toDouble()) }

        assertEquals(setOf(5_000L), intervals.toSet())
    }

    @Test
    fun `a poor fix that jumps isn't a move, and a better one keeps the time we came`() {
        intervalAt(0.0, 0.0, accuracy = 100f)
        assertEquals(5_000L, intervalAt(2.0, 0.8, accuracy = 20f))
        assertEquals(60_000L, intervalAt(5.0, 0.8, accuracy = 20f))
        assertEquals(60_000L, intervalAt(6.0, 1.8, accuracy = 200f))
    }
}
