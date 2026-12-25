package com.peppeosmio.lockate.ui.screens.anonymous_group_details

import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.utils.UiText
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalTime::class)
class MarkerAgeTest {

    private val timestamp = LocalDateTime(2026, 7, 12, 12, 0)

    private fun ageAfter(elapsed: Duration) =
        markerAge(timestamp, timestamp.toInstant(TimeZone.UTC) + elapsed)

    @Test
    fun `a recent position has no age on the map`() {
        assertNull(ageAfter(0.seconds))
        assertNull(ageAfter(10.minutes))
    }

    @Test
    fun `past ten minutes the map says how old it is`() {
        assertEquals(UiText.Res(R.string.map_ago_minutes, 10), ageAfter(10.minutes + 1.seconds))
        assertEquals(UiText.Res(R.string.map_ago_hours, 3), ageAfter(180.minutes))
    }

    @Test
    fun `a phone clock slightly behind the server is recent`() {
        assertNull(ageAfter((-3).seconds))
    }

    @Test
    fun `a position is old from twelve hours, like the silence of a still member`() {
        val instant = timestamp.toInstant(TimeZone.UTC)
        assertFalse(isPositionOld(timestamp, instant + 12.hours - 1.seconds))
        assertTrue(isPositionOld(timestamp, instant + 12.hours))
    }
}
