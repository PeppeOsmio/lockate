package com.peppeosmio.lockate.ui.screens.history

import androidx.compose.ui.geometry.Offset
import kotlin.time.Duration.Companion.minutes
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalTime::class)
class RouteRunsTest {
    private val start = Instant.parse("2026-12-07T10:00:00Z")

    private fun at(minute: Int) = start + minute.minutes

    private fun p(x: Int) = Offset(x.toFloat(), 0f)

    private val noBreaks: (Instant, Instant) -> Boolean = { _, _ -> false }

    @Test
    fun `an unbroken route reached by the time is one run through every point`() {
        val points = listOf(at(0) to p(0), at(1) to p(1), at(2) to p(2), at(3) to p(3))
        assertEquals(
            listOf(RouteRun(listOf(p(0), p(1), p(2), p(3)), isReached = true)),
            routeRuns(points, at(10), noBreaks),
        )
    }

    @Test
    fun `the route splits at the time into a reached run and one after it`() {
        val points = listOf(at(0) to p(0), at(1) to p(1), at(2) to p(2), at(3) to p(3))
        assertEquals(
            listOf(
                RouteRun(listOf(p(0), p(1), p(2)), isReached = true),
                RouteRun(listOf(p(2), p(3)), isReached = false),
            ),
            routeRuns(points, at(2), noBreaks),
        )
    }

    @Test
    fun `a break isn't drawn and starts a new run`() {
        val points = listOf(at(0) to p(0), at(1) to p(1), at(40) to p(2), at(41) to p(3))
        assertEquals(
            listOf(
                RouteRun(listOf(p(0), p(1)), isReached = true),
                RouteRun(listOf(p(2), p(3)), isReached = true),
            ),
            routeRuns(points, at(50)) { a, b -> b - a > 30.minutes },
        )
    }

    @Test
    fun `fewer than two points make no run`() {
        assertEquals(emptyList<RouteRun>(), routeRuns(emptyList(), at(10), noBreaks))
        assertEquals(emptyList<RouteRun>(), routeRuns(listOf(at(0) to p(0)), at(10), noBreaks))
    }

    @Test
    fun `a time before every point leaves the whole route not reached`() {
        val points = listOf(at(5) to p(0), at(6) to p(1), at(7) to p(2))
        assertEquals(
            listOf(RouteRun(listOf(p(0), p(1), p(2)), isReached = false)),
            routeRuns(points, at(0), noBreaks),
        )
    }

    @Test
    fun `a break after the time splits the part not reached`() {
        val points =
            listOf(at(0) to p(0), at(1) to p(1), at(2) to p(2), at(40) to p(3), at(41) to p(4))
        assertEquals(
            listOf(
                RouteRun(listOf(p(0), p(1)), isReached = true),
                RouteRun(listOf(p(1), p(2)), isReached = false),
                RouteRun(listOf(p(3), p(4)), isReached = false),
            ),
            routeRuns(points, at(1)) { a, b -> b - a > 30.minutes },
        )
    }

    @Test
    fun `a run starts after a break even when the time falls on it`() {
        val points = listOf(at(0) to p(0), at(1) to p(1), at(40) to p(2), at(41) to p(3))
        assertEquals(
            listOf(
                RouteRun(listOf(p(0), p(1)), isReached = true),
                RouteRun(listOf(p(2), p(3)), isReached = false),
            ),
            routeRuns(points, at(40)) { a, b -> b - a > 30.minutes },
        )
    }
}
