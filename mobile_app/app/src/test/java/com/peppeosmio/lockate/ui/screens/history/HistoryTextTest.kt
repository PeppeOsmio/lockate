package com.peppeosmio.lockate.ui.screens.history

import com.peppeosmio.lockate.domain.Coordinates
import com.peppeosmio.lockate.domain.UserActivity
import com.peppeosmio.lockate.domain.anonymous_group.Place
import com.peppeosmio.lockate.domain.history.DayTimeline
import com.peppeosmio.lockate.domain.history.Move
import com.peppeosmio.lockate.domain.history.Stay
import com.peppeosmio.lockate.domain.history.TrackKind
import com.peppeosmio.lockate.domain.history.TrackSegment
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalTime::class)
class HistoryTextTest {
    private val utc = TimeZone.UTC
    private val school = Place("school", "School", Coordinates(40.87, 14.27), 100.0)

    private fun at(hour: Int, minute: Int) =
        Instant.parse(
            "2026-11-28T${hour.toString().padStart(2, '0')}:${minute.toString().padStart(2, '0')}:00Z"
        )

    private val home =
        Stay(
            at(0, 0),
            at(7, 42),
            Place("home", "Home", Coordinates(40.85, 14.27), 100.0),
            Coordinates(40.85, 14.27),
        )
    private val bike = Move(at(7, 42), at(8, 4), UserActivity.OnBicycle, 3100.0, emptyList())
    private val atSchool = Stay(at(8, 4), at(13, 30), school, school.center)
    private val walk = Move(at(13, 30), at(13, 55), UserActivity.OnFoot, 1200.0, emptyList())
    private val stop = Stay(at(13, 55), at(15, 10), null, Coordinates(40.86, 14.27))
    private val timeline = DayTimeline(listOf(home, bike, atSchool, walk, stop), emptyList())

    @Test
    fun `distances are in metres up to a kilometre, then in kilometres`() {
        assertEquals("850 m", formatDistance(847.0))
        assertEquals("6.9 km", formatDistance(6_900.0))
        assertEquals("123 km", formatDistance(123_400.0))
    }

    @Test
    fun `durations are in hours and minutes, at least a minute`() {
        assertEquals("1 min", formatDuration(20.seconds))
        assertEquals("2 min", formatDuration(100.seconds))
        assertEquals("25 min", formatDuration(25.minutes))
        assertEquals("7 h", formatDuration(7.hours))
        assertEquals("1 h 17 min", formatDuration(77.minutes))
    }

    @Test
    fun `a move says where the member left from`() {
        assertEquals("On foot · left School at 13:30", doingLine(timeline, walk, utc))
        assertEquals("At School since 8:04", doingLine(timeline, atSchool, utc))
        assertEquals("Stopped since 13:55", doingLine(timeline, stop, utc))
        val afterStop = Move(at(15, 10), at(15, 40), UserActivity.InVehicle, 2600.0, emptyList())
        val day = DayTimeline(listOf(stop, afterStop), emptyList())
        assertEquals("Car · left a stop at 15:10", doingLine(day, afterStop, utc))
    }

    @Test
    fun `the list tells the first stay, a stop and the stay still going on`() {
        assertEquals("Until 7:42 · 7 h 42 min", stayLine(timeline, home, isToday = false, utc))
        assertEquals(
            "8:04 – 13:30 · 5 h 26 min",
            stayLine(timeline, atSchool, isToday = false, utc),
        )
        assertEquals(
            "13:55 – 15:10 · no place here",
            stayLine(timeline, stop, isToday = false, utc),
        )
        assertEquals("Since 13:55 · still there", stayLine(timeline, stop, isToday = true, utc))
        assertEquals("Bike · 3.1 km · 22 min", moveLine(bike))
        // 11:25:10 to 11:32:50 reads 11:25 – 11:32, so 7 min, not the 8 it rounds to
        val withSeconds =
            Stay(at(11, 25) + 10.seconds, at(11, 32) + 50.seconds, school, school.center)
        val day = DayTimeline(listOf(bike, withSeconds, walk), emptyList())
        assertEquals("11:25 – 11:32 · 7 min", stayLine(day, withSeconds, isToday = false, utc))
    }

    @Test
    fun `the summary counts places and distance`() {
        val day = DayTimeline(listOf(home, bike, atSchool), emptyList())
        assertEquals("2 places · 3.1 km", summaryLine(day))
    }

    @Test
    fun `a member's status at a time says where they are, how they move or that they aren't sharing`() {
        val track =
            listOf(
                TrackSegment(at(0, 0), at(8, 4), TrackKind.NotSharing),
                TrackSegment(at(8, 4), at(13, 30), TrackKind.Still),
                TrackSegment(at(13, 30), at(13, 55), TrackKind.Moving),
                TrackSegment(at(13, 55), at(15, 10), TrackKind.Still),
                TrackSegment(at(15, 10), at(23, 59), TrackKind.NotSharing),
            )
        val member =
            MemberDay(
                "m",
                "Marco",
                false,
                DayTimeline(listOf(atSchool, walk, stop), emptyList()),
                track,
            )

        assertEquals("Not sharing", statusAt(member, at(7, 0)))
        assertEquals("At School", statusAt(member, at(10, 0)))
        assertEquals("On foot", statusAt(member, at(13, 40)))
        assertEquals("Stopped", statusAt(member, at(14, 0)))
        assertEquals("Not sharing", statusAt(member, at(16, 0)))
        // after the last position, until the member counts as not sharing, they're where they were
        val stillSharing =
            member.copy(
                track = track.dropLast(1) + TrackSegment(at(15, 10), at(15, 40), TrackKind.Still)
            )
        assertEquals("Stopped", statusAt(stillSharing, at(15, 20)))
    }
}
