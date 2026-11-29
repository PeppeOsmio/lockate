package com.peppeosmio.lockate.domain.history

import com.peppeosmio.lockate.domain.Coordinates
import com.peppeosmio.lockate.domain.LocationRecord
import com.peppeosmio.lockate.domain.UserActivity
import kotlin.time.ExperimentalTime
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalTime::class)
class WithLastKnownTest {
    private fun record(hour: Int, minute: Int) =
        LocationRecord(
            Coordinates(40.85, 14.27),
            LocalDateTime(2026, 11, 28, hour, minute),
            UserActivity.Still,
        )

    private val start = LocalDateTime(2026, 11, 28, 0, 0).toInstant(TimeZone.UTC)
    private val end = LocalDateTime(2026, 11, 29, 0, 0).toInstant(TimeZone.UTC)
    private val saved = listOf(record(9, 0), record(9, 10))

    @Test
    fun `a position newer than the saved ones is added`() {
        val last = record(9, 14)

        assertEquals(saved + last, saved.withLastKnown(last, start, end))
    }

    @Test
    fun `a position the server has already saved is not added twice`() {
        assertEquals(saved, saved.withLastKnown(record(9, 10), start, end))
    }

    @Test
    fun `a position from another day is left out`() {
        val yesterday =
            LocationRecord(
                Coordinates(40.85, 14.27),
                LocalDateTime(2026, 11, 27, 23, 0),
                UserActivity.Still,
            )

        assertEquals(saved, saved.withLastKnown(yesterday, start, end))
        assertEquals(saved, saved.withLastKnown(null, start, end))
    }
}
