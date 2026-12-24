package com.peppeosmio.lockate.domain.history

import com.peppeosmio.lockate.domain.Coordinates
import com.peppeosmio.lockate.domain.LocationRecord
import com.peppeosmio.lockate.domain.UserActivity
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalTime::class)
class DayTrackTest {
    // a thousandth of a degree of latitude north is about 111 m
    private fun north(thousandths: Int) = Coordinates(40.85 + thousandths / 1000.0, 14.27)

    private fun at(hour: Int, minute: Int) = LocalDateTime(2026, 11, 28, hour, minute)

    private fun instant(hour: Int, minute: Int): Instant = at(hour, minute).toInstant(TimeZone.UTC)

    private fun record(hour: Int, minute: Int, thousandths: Int, activity: UserActivity) =
        LocationRecord(north(thousandths), at(hour, minute), activity)

    private fun segment(from: Pair<Int, Int>, to: Pair<Int, Int>, kind: TrackKind) =
        TrackSegment(instant(from.first, from.second), instant(to.first, to.second), kind)

    private fun trackOf(records: List<LocationRecord>, dayStart: Instant, dayEnd: Instant) =
        buildTimeline(records, emptyList(), dayStart, dayEnd).trackSegments(dayStart, dayEnd)

    @Test
    fun `a day with no positions has no data`() {
        val track = trackOf(emptyList(), instant(0, 0), instant(12, 0))

        assertEquals(listOf(segment(0 to 0, 12 to 0, TrackKind.NoData)), track)
    }

    @Test
    fun `data goes from the first position to 30 minutes after the last on the move`() {
        val records =
            listOf(
                record(9, 0, 0, UserActivity.Still),
                record(9, 10, 0, UserActivity.Still),
                record(9, 20, 5, UserActivity.OnFoot),
                record(9, 25, 10, UserActivity.OnFoot),
            )

        val track = trackOf(records, instant(0, 0), instant(12, 0))

        assertEquals(
            listOf(
                segment(0 to 0, 9 to 0, TrackKind.NoData),
                segment(9 to 0, 9 to 10, TrackKind.Still),
                segment(9 to 10, 9 to 55, TrackKind.Moving),
                segment(9 to 55, 12 to 0, TrackKind.NoData),
            ),
            track,
        )
    }

    @Test
    fun `a gap of more than 30 minutes on the move has no data`() {
        val records =
            listOf(
                record(9, 0, 0, UserActivity.InVehicle),
                record(9, 10, 10, UserActivity.InVehicle),
                record(11, 0, 50, UserActivity.InVehicle),
            )

        val track = trackOf(records, instant(9, 0), instant(11, 0))

        assertEquals(
            listOf(
                segment(9 to 0, 9 to 40, TrackKind.Moving),
                segment(9 to 40, 11 to 0, TrackKind.NoData),
            ),
            track,
        )
    }

    @Test
    fun `a still member is still until the next position, and until the end of the day`() {
        val records =
            listOf(record(9, 0, 0, UserActivity.Still), record(11, 0, 0, UserActivity.Still))

        val track = trackOf(records, instant(8, 0), instant(20, 0))

        assertEquals(
            listOf(
                segment(8 to 0, 9 to 0, TrackKind.NoData),
                segment(9 to 0, 20 to 0, TrackKind.Still),
            ),
            track,
        )
    }

    @Test
    fun `the kind at a time is that of the segment it falls in`() {
        val track =
            listOf(
                segment(0 to 0, 9 to 0, TrackKind.NoData),
                segment(9 to 0, 12 to 0, TrackKind.Moving),
            )

        assertEquals(TrackKind.NoData, track.kindAt(instant(8, 59)))
        assertEquals(TrackKind.Moving, track.kindAt(instant(9, 0)))
        assertEquals(TrackKind.Moving, track.kindAt(instant(12, 0)))
    }
}
