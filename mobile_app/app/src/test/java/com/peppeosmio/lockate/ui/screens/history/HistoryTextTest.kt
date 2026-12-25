package com.peppeosmio.lockate.ui.screens.history

import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.domain.Coordinates
import com.peppeosmio.lockate.domain.LocationRecord
import com.peppeosmio.lockate.domain.UserActivity
import com.peppeosmio.lockate.domain.anonymous_group.Place
import com.peppeosmio.lockate.domain.history.DayTimeline
import com.peppeosmio.lockate.domain.history.Move
import com.peppeosmio.lockate.domain.history.Stay
import com.peppeosmio.lockate.domain.history.TrackKind
import com.peppeosmio.lockate.domain.history.TrackSegment
import com.peppeosmio.lockate.domain.history.buildTimeline
import com.peppeosmio.lockate.utils.UiText
import java.util.Locale
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlinx.datetime.LocalDateTime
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

    private val onFoot = UiText.Res(R.string.history_on_foot)
    private val bikeLabel = UiText.Res(R.string.history_bike)
    private val noData = UiText.Res(R.string.history_no_data)

    private fun km(value: String) = UiText.Res(R.string.history_distance_km, value)

    private fun minutes(value: Long) = UiText.Res(R.string.history_duration_min, value)

    private fun hoursAndMinutes(hours: Long, minutes: Long) =
        UiText.Res(R.string.history_duration_h_min, hours, minutes)

    @Test
    fun `distances are in metres up to a kilometre, then in kilometres`() {
        assertEquals(UiText.Res(R.string.history_distance_m, 850L), formatDistance(847.0))
        assertEquals(km("6.9"), formatDistance(6_900.0, Locale.ENGLISH))
        assertEquals(km("123"), formatDistance(123_400.0))
    }

    @Test
    fun `kilometres follow the language's decimal separator`() {
        assertEquals(km("6,9"), formatDistance(6_900.0, Locale.ITALIAN))
        assertEquals(km("1,5"), formatDistance(1_500.0, Locale.ITALIAN))
        assertEquals(km("123"), formatDistance(123_400.0, Locale.ITALIAN))
    }

    @Test
    fun `durations are in hours and minutes, at least a minute`() {
        assertEquals(minutes(1), formatDuration(20.seconds))
        assertEquals(minutes(2), formatDuration(100.seconds))
        assertEquals(minutes(25), formatDuration(25.minutes))
        assertEquals(UiText.Res(R.string.history_duration_h, 7L), formatDuration(7.hours))
        assertEquals(hoursAndMinutes(1, 17), formatDuration(77.minutes))
    }

    @Test
    fun `a move says where the member left from`() {
        assertEquals(
            UiText.Plural(
                R.plurals.history_move_left,
                13,
                listOf(onFoot, UiText.Raw("School"), "13:30"),
            ),
            doingLine(timeline, walk, utc),
        )
        assertEquals(
            UiText.Plural(R.plurals.history_at_since, 8, listOf(UiText.Raw("School"), "8:04")),
            doingLine(timeline, atSchool, utc),
        )
        assertEquals(
            UiText.Plural(R.plurals.history_stopped_since, 13, listOf("13:55")),
            doingLine(timeline, stop, utc),
        )
        val afterStop = Move(at(15, 10), at(15, 40), UserActivity.InVehicle, 2600.0, emptyList())
        val day = DayTimeline(listOf(stop, afterStop), emptyList())
        assertEquals(
            UiText.Plural(
                R.plurals.history_move_left,
                15,
                listOf(
                    UiText.Res(R.string.history_car),
                    UiText.Res(R.string.history_a_stop),
                    "15:10",
                ),
            ),
            doingLine(day, afterStop, utc),
        )
        assertEquals(onFoot, doingLine(DayTimeline(listOf(walk), emptyList()), walk, utc))
        assertEquals(noData, doingLine(timeline, null, utc))
    }

    @Test
    fun `the list tells the first stay, a stop and the stay still going on`() {
        assertEquals(
            UiText.Plural(R.plurals.history_stay_until, 7, listOf("7:42", hoursAndMinutes(7, 42))),
            stayLine(timeline, home, isGoingOn = false, utc),
        )
        assertEquals(
            UiText.Res(R.string.history_stay_range, "8:04", "13:30", hoursAndMinutes(5, 26)),
            stayLine(timeline, atSchool, isGoingOn = false, utc),
        )
        assertEquals(
            UiText.Res(R.string.history_stay_no_place, "13:55", "15:10"),
            stayLine(timeline, stop, isGoingOn = false, utc),
        )
        assertEquals(
            UiText.Plural(R.plurals.history_stay_since_still_there, 13, listOf("13:55")),
            stayLine(timeline, stop, isGoingOn = true, utc),
        )
        assertEquals(
            UiText.Res(R.string.history_move_line, bikeLabel, km("3.1"), minutes(22)),
            moveLine(bike, Locale.ENGLISH),
        )
        // 11:25:10 to 11:32:50 reads 11:25 – 11:32, so 7 min, not the 8 it rounds to
        val withSeconds =
            Stay(at(11, 25) + 10.seconds, at(11, 32) + 50.seconds, school, school.center)
        val day = DayTimeline(listOf(bike, withSeconds, walk), emptyList())
        assertEquals(
            UiText.Res(R.string.history_stay_range, "11:25", "11:32", minutes(7)),
            stayLine(day, withSeconds, isGoingOn = false, utc),
        )
    }

    @Test
    fun `a move after a silence doesn't say when the member left`() {
        fun record(hour: Int, minute: Int, thousandths: Int, activity: UserActivity) =
            LocationRecord(
                Coordinates(40.85 + thousandths / 1000.0, 14.27),
                LocalDateTime(2026, 11, 28, hour, minute),
                activity,
            )
        val records =
            listOf(
                record(6, 0, 0, UserActivity.Still),
                record(20, 0, 0, UserActivity.OnFoot),
                record(20, 2, 5, UserActivity.OnFoot),
                record(20, 10, 20, UserActivity.OnFoot),
            )
        val day = buildTimeline(records, listOfNotNull(home.place), at(0, 0), at(20, 15))

        assertEquals(at(18, 0), day.entries.first().end)
        assertEquals(onFoot, doingLine(day, day.entries.last(), utc))
    }

    @Test
    fun `the summary counts places and distance`() {
        val day = DayTimeline(listOf(home, bike, atSchool), emptyList())
        assertEquals(
            UiText.Plural(R.plurals.history_summary, 2, listOf(2, km("3.1"))),
            summaryLine(day, Locale.ENGLISH),
        )
        assertEquals(
            UiText.Plural(R.plurals.history_summary, 2, listOf(2, km("3,1"))),
            summaryLine(day, Locale.ITALIAN),
        )
    }

    @Test
    fun `a member's status at a time says where they are, how they move or that there is no data`() {
        val track =
            listOf(
                TrackSegment(at(0, 0), at(8, 4), TrackKind.NoData),
                TrackSegment(at(8, 4), at(13, 30), TrackKind.Still),
                TrackSegment(at(13, 30), at(13, 55), TrackKind.Moving),
                TrackSegment(at(13, 55), at(15, 10), TrackKind.Still),
                TrackSegment(at(15, 10), at(23, 59), TrackKind.NoData),
            )
        val member =
            MemberDay(
                "m",
                "Marco",
                false,
                DayTimeline(listOf(atSchool, walk, stop), emptyList()),
                track,
            )
        val stopped = UiText.Res(R.string.history_stopped)

        assertEquals(noData, statusAt(member, at(7, 0)))
        assertEquals(UiText.Res(R.string.history_at_place, "School"), statusAt(member, at(10, 0)))
        assertEquals(onFoot, statusAt(member, at(13, 40)))
        assertEquals(stopped, statusAt(member, at(14, 0)))
        assertEquals(noData, statusAt(member, at(16, 0)))
        // after the last position, until there is no data, they're where they were
        val stillKnown =
            member.copy(
                track = track.dropLast(1) + TrackSegment(at(15, 10), at(15, 40), TrackKind.Still)
            )
        assertEquals(stopped, statusAt(stillKnown, at(15, 20)))
    }
}
