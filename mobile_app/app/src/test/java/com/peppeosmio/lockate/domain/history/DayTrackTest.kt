package com.peppeosmio.lockate.domain.history

import com.peppeosmio.lockate.domain.Coordinates
import com.peppeosmio.lockate.domain.LocationRecord
import com.peppeosmio.lockate.domain.UserActivity
import com.peppeosmio.lockate.domain.anonymous_group.Place
import kotlin.time.Duration.Companion.minutes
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

    // on foot until 9:25, silence, a drive that ends at a stop at 11:10
    private val dayWithGap =
        listOf(
            record(9, 0, 0, UserActivity.Still),
            record(9, 10, 0, UserActivity.Still),
            record(9, 20, 5, UserActivity.OnFoot),
            record(9, 25, 10, UserActivity.OnFoot),
            record(11, 0, 40, UserActivity.InVehicle),
            record(11, 5, 60, UserActivity.InVehicle),
            record(11, 10, 80, UserActivity.Still),
        )

    @Test
    fun `on the move the last entry is known for 30 minutes, then there is no data`() {
        val timeline = buildTimeline(dayWithGap, emptyList(), instant(0, 0), instant(12, 0))

        assertEquals(null, timeline.knownEntryAt(instant(8, 59)))
        val walk = timeline.knownEntryAt(instant(9, 22)) as Move
        assertEquals(UserActivity.OnFoot, walk.activity)
        assertEquals(walk, timeline.knownEntryAt(instant(9, 54)))
        assertEquals(instant(9, 55), timeline.knownUntil(walk))
        assertEquals(null, timeline.knownEntryAt(instant(9, 55)))
        assertEquals(null, timeline.knownEntryAt(instant(10, 59)))
        assertEquals(
            UserActivity.InVehicle,
            (timeline.knownEntryAt(instant(11, 0)) as Move).activity,
        )
        assertEquals(true, timeline.knownEntryAt(instant(11, 59)) is Stay)
    }

    @Test
    fun `an entry is known exactly where the track has data`() {
        val start = instant(0, 0)
        val end = instant(12, 0)
        val timeline = buildTimeline(dayWithGap, emptyList(), start, end)
        val track = timeline.trackSegments(start, end)

        for (minute in 0 until 12 * 60) {
            val time = start + minute.minutes
            assertEquals(
                "$time",
                track.kindAt(time) == TrackKind.NoData,
                timeline.knownEntryAt(time) == null,
            )
        }
    }

    @Test
    fun `in a long gap the member stays where they were last seen, with no invented travel`() {
        val timeline = buildTimeline(dayWithGap, emptyList(), instant(0, 0), instant(12, 0))

        // still known for 30 minutes, then without data
        assertEquals(north(10), timeline.positionAt(instant(9, 54)))
        assertEquals(north(10), timeline.positionAt(instant(10, 30)))
        assertEquals(north(40), timeline.positionAt(instant(11, 0)))
    }

    @Test
    fun `when a held stay ends elsewhere the member is where the new entry says`() {
        val records =
            listOf(record(9, 0, 0, UserActivity.Still), record(11, 0, 40, UserActivity.Still))
        val timeline = buildTimeline(records, emptyList(), instant(0, 0), instant(12, 0))

        assertEquals(north(0), timeline.positionAt(instant(10, 59)))
        assertEquals(north(40), timeline.positionAt(instant(11, 0)))
        assertEquals(north(40), timeline.stayAt(instant(11, 0))!!.center)
    }

    @Test
    fun `a stop left during a long silence isn't where the member turns up on the move`() {
        val records =
            listOf(record(9, 0, 0, UserActivity.Still), record(11, 0, 40, UserActivity.InVehicle))
        val timeline = buildTimeline(records, emptyList(), instant(0, 0), instant(11, 30))

        assertEquals(north(40), timeline.positionAt(instant(11, 0)))
        assertEquals(null, timeline.stayAt(instant(11, 0)))
        assertEquals(null, timeline.stayAt(instant(11, 30)))
        assertEquals(north(0), timeline.stayAt(instant(10, 59))!!.center)
    }

    private val home = Place("home", "Home", north(0), 150.0)

    @Test
    fun `a long silence after moving in a place is no stay there`() {
        val records =
            listOf(
                record(8, 0, 0, UserActivity.Still),
                record(9, 0, 0, UserActivity.OnFoot),
                record(18, 0, 0, UserActivity.OnFoot),
                record(18, 10, 0, UserActivity.Still),
            )
        val start = instant(7, 0)
        val end = instant(20, 0)
        val timeline = buildTimeline(records, listOf(home), start, end)

        assertEquals(
            listOf(8 to 9, 18 to 20).map { (from, to) -> instant(from, 0) to instant(to, 0) },
            timeline.entries.map { it.start to it.end },
        )
        assertEquals(
            listOf(
                segment(7 to 0, 8 to 0, TrackKind.NoData),
                segment(8 to 0, 9 to 30, TrackKind.Still),
                segment(9 to 30, 18 to 0, TrackKind.NoData),
                segment(18 to 0, 20 to 0, TrackKind.Still),
            ),
            timeline.trackSegments(start, end),
        )
        assertEquals(1, timeline.placesVisited)
    }

    @Test
    fun `a long silence after stopping in a place is still a stay there`() {
        val records =
            listOf(
                record(8, 0, 0, UserActivity.OnFoot),
                record(8, 10, 0, UserActivity.Still),
                record(18, 0, 0, UserActivity.OnFoot),
            )
        val timeline = buildTimeline(records, listOf(home), instant(7, 0), instant(18, 5))

        val stay = timeline.entries.single() as Stay
        assertEquals(instant(8, 0) to instant(18, 0), stay.start to stay.end)
    }

    private fun yesterday(hour: Int, activity: UserActivity) =
        LocationRecord(north(0), LocalDateTime(2026, 11, 27, hour, 0), activity)

    @Test
    fun `a still member's silence is no data after 12 hours`() {
        val records = listOf(record(6, 0, 0, UserActivity.Still))
        val timeline = buildTimeline(records, listOf(home), instant(0, 0), instant(22, 0))

        assertEquals(
            listOf(
                segment(0 to 0, 6 to 0, TrackKind.NoData),
                segment(6 to 0, 18 to 0, TrackKind.Still),
                segment(18 to 0, 22 to 0, TrackKind.NoData),
            ),
            timeline.trackSegments(instant(0, 0), instant(22, 0)),
        )
        val stay = timeline.entries.single() as Stay
        assertEquals(instant(18, 0), stay.end)
        assertEquals(instant(18, 0), timeline.knownUntil(stay))
        assertEquals(stay, timeline.knownEntryAt(instant(17, 59)))
        assertEquals(null, timeline.knownEntryAt(instant(18, 1)))
        assertEquals(north(0), timeline.positionAt(instant(21, 0)))
        assertEquals(false, timeline.isGoingOn(stay, instant(22, 0)))
    }

    @Test
    fun `a stay seen last on the move goes on for 30 minutes`() {
        val records =
            listOf(record(9, 50, 0, UserActivity.OnFoot), record(10, 0, 0, UserActivity.OnFoot))
        fun isGoingOnAt(now: Instant): Boolean {
            val timeline = buildTimeline(records, listOf(home), instant(0, 0), now)
            return timeline.isGoingOn(timeline.entries.single(), now)
        }

        assertEquals(true, isGoingOnAt(instant(10, 20)))
        assertEquals(false, isGoingOnAt(instant(15, 0)))
    }

    @Test
    fun `the 12 hours of a still member count from the day before`() {
        val records = listOf(yesterday(18, UserActivity.Still))
        val timeline = buildTimeline(records, listOf(home), instant(0, 0), instant(20, 0))

        assertEquals(
            listOf(
                segment(0 to 0, 6 to 0, TrackKind.Still),
                segment(6 to 0, 20 to 0, TrackKind.NoData),
            ),
            timeline.trackSegments(instant(0, 0), instant(20, 0)),
        )
    }

    @Test
    fun `a stillness over before the day says nothing about it`() {
        val before = yesterday(9, UserActivity.Still)
        val alone = trackOf(listOf(before), instant(0, 0), instant(20, 0))
        val withNext =
            trackOf(
                listOf(before, record(10, 0, 0, UserActivity.Still)),
                instant(0, 0),
                instant(20, 0),
            )

        assertEquals(listOf(segment(0 to 0, 20 to 0, TrackKind.NoData)), alone)
        assertEquals(
            listOf(
                segment(0 to 0, 10 to 0, TrackKind.NoData),
                segment(10 to 0, 20 to 0, TrackKind.Still),
            ),
            withNext,
        )
    }

    @Test
    fun `back in the same place after 12 hours of silence there are two stays`() {
        for (activity in listOf(UserActivity.Still, UserActivity.Unknown)) {
            val records = listOf(record(5, 0, 0, activity), record(20, 0, 0, UserActivity.Still))
            val start = instant(5, 0)
            val end = instant(21, 0)
            val timeline = buildTimeline(records, listOf(home), start, end)

            assertEquals(
                listOf(5 to 17, 20 to 21).map { (from, to) -> instant(from, 0) to instant(to, 0) },
                timeline.entries.map { it.start to it.end },
            )
            assertEquals(
                listOf(
                    segment(5 to 0, 17 to 0, TrackKind.Still),
                    segment(17 to 0, 20 to 0, TrackKind.NoData),
                    segment(20 to 0, 21 to 0, TrackKind.Still),
                ),
                timeline.trackSegments(start, end),
            )
            assertEquals(true, timeline.isGoingOn(timeline.entries.last(), end))
        }
    }

    @Test
    fun `turning up elsewhere after 12 hours of silence is no travel`() {
        val records =
            listOf(record(5, 0, 0, UserActivity.Still), record(20, 0, 40, UserActivity.Still))
        val timeline = buildTimeline(records, emptyList(), instant(0, 0), instant(21, 0))

        assertEquals(true, timeline.entries.all { it is Stay })
        assertEquals(instant(17, 0), timeline.entries.first().end)
        assertEquals(north(0), timeline.positionAt(instant(19, 0)))
        assertEquals(north(40), timeline.positionAt(instant(20, 0)))
    }

    @Test
    fun `a silence barely over 12 hours leaves no hole and no invented travel`() {
        for (thousandths in listOf(0, 40)) {
            val records =
                listOf(
                    record(5, 0, 0, UserActivity.Still),
                    record(17, 20, thousandths, UserActivity.Still),
                )
            val start = instant(5, 0)
            val end = instant(18, 0)
            val timeline = buildTimeline(records, emptyList(), start, end)

            assertEquals(true, timeline.entries.all { it is Stay })
            assertEquals(
                listOf(segment(5 to 0, 18 to 0, TrackKind.Still)),
                timeline.trackSegments(start, end),
            )
        }
    }
}
