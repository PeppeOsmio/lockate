package com.peppeosmio.lockate.domain.history

import com.peppeosmio.lockate.domain.Coordinates
import com.peppeosmio.lockate.domain.LocationRecord
import com.peppeosmio.lockate.domain.UserActivity
import com.peppeosmio.lockate.domain.anonymous_group.Place
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.ExperimentalTime
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalTime::class)
class DayTimelineTest {
    private val home = Place("home", "Home", Coordinates(40.85, 14.27), 100.0)
    private val school = Place("school", "School", Coordinates(40.87, 14.27), 100.0)

    // a thousandth of a degree of latitude north of home is about 111 m
    private fun north(thousandths: Int) = Coordinates(40.85 + thousandths / 1000.0, 14.27)

    private fun at(hour: Int, minute: Int) = LocalDateTime(2026, 11, 28, hour, minute)

    private fun record(hour: Int, minute: Int, coordinates: Coordinates, activity: UserActivity) =
        LocationRecord(coordinates, at(hour, minute), activity)

    private fun instant(hour: Int, minute: Int) = at(hour, minute).toInstant(TimeZone.UTC)

    // up to the last position, so that nothing is held after it unless a test says so
    private fun timelineOf(
        records: List<LocationRecord>,
        places: List<Place>,
        dayEnd: LocalDateTime = records.lastOrNull()?.timestamp ?: at(23, 59),
    ) = buildTimeline(records, places, instant(0, 0), dayEnd.toInstant(TimeZone.UTC))

    private fun yesterday(hour: Int, coordinates: Coordinates, activity: UserActivity) =
        LocationRecord(coordinates, LocalDateTime(2026, 11, 27, hour, 50), activity)

    @Test
    fun `no positions make an empty day`() {
        val timeline = timelineOf(emptyList(), listOf(home))

        assertTrue(timeline.entries.isEmpty())
        assertEquals(0.0, timeline.distanceMeters, 0.0)
        assertEquals(0, timeline.placesVisited)
        assertNull(timeline.positionAt(instant(12, 0)))
    }

    @Test
    fun `a day from home to school is a stay, a move and a stay`() {
        val records =
            listOf(
                record(7, 0, north(0), UserActivity.Still),
                record(7, 40, north(0), UserActivity.Still),
                record(7, 50, north(5), UserActivity.OnBicycle),
                record(7, 55, north(10), UserActivity.OnBicycle),
                record(8, 0, north(15), UserActivity.OnBicycle),
                record(8, 4, north(20), UserActivity.Still),
                record(13, 30, north(20), UserActivity.Still),
            )

        val timeline = timelineOf(records, listOf(home, school))

        assertEquals(3, timeline.entries.size)
        val (first, move, last) = timeline.entries
        first as Stay
        assertEquals(home, first.place)
        assertEquals(instant(7, 0), first.start)
        assertEquals(instant(7, 40), first.end)
        move as Move
        assertEquals(UserActivity.OnBicycle, move.activity)
        assertEquals(instant(7, 40), move.start)
        assertEquals(instant(8, 4), move.end)
        assertEquals(2224.0, move.distanceMeters, 5.0)
        last as Stay
        assertEquals(school, last.place)
        assertEquals(instant(8, 4), last.start)
        assertEquals(instant(13, 30), last.end)
        assertEquals(2, timeline.placesVisited)
        assertEquals(24.minutes, timeline.movingDuration)
        assertEquals(move.distanceMeters, timeline.distanceMeters, 0.0)
    }

    @Test
    fun `standing still outside every place is a stop at its centre`() {
        val records =
            listOf(
                record(13, 0, north(5), UserActivity.OnFoot),
                record(13, 10, Coordinates(40.8597, 14.27), UserActivity.Still),
                record(13, 40, north(10), UserActivity.Still),
                record(14, 0, Coordinates(40.8603, 14.27), UserActivity.Still),
            )

        val timeline = timelineOf(records, listOf(home))

        val stop = timeline.entries.last() as Stay
        assertNull(stop.place)
        assertEquals(north(10).latitude, stop.center.latitude, 1e-9)
        assertEquals(instant(13, 10), stop.start)
        assertEquals(0, timeline.placesVisited)
    }

    @Test
    fun `a stop is centred on its saved position nearest the average`() {
        val nearest = Coordinates(40.8601, 14.27)
        val records =
            listOf(
                record(13, 0, north(5), UserActivity.OnFoot),
                record(13, 10, Coordinates(40.8596, 14.27), UserActivity.Still),
                record(13, 40, nearest, UserActivity.Still),
                record(14, 0, Coordinates(40.8604, 14.27), UserActivity.Still),
            )

        val timeline = timelineOf(records, emptyList())

        // the average, 40.86003, is where no position was saved
        assertEquals(nearest, (timeline.entries.last() as Stay).center)
    }

    @Test
    fun `the member is at a stay between its first and last position, and past the day's ends`() {
        val stop = north(20)
        val records =
            listOf(
                record(8, 0, home.center, UserActivity.Still),
                record(8, 30, home.center, UserActivity.Still),
                record(8, 45, north(10), UserActivity.OnFoot),
                record(9, 0, stop, UserActivity.Still),
                record(9, 20, stop, UserActivity.Still),
            )

        val timeline = timelineOf(records, listOf(home))

        assertEquals(home, timeline.stayAt(instant(7, 0))?.place)
        assertEquals(home, timeline.stayAt(instant(8, 15))?.place)
        assertNull(timeline.stayAt(instant(8, 40)))
        assertEquals(stop, timeline.stayAt(instant(9, 10))?.center)
        assertEquals(stop, timeline.stayAt(instant(23, 0))?.center)
    }

    @Test
    fun `a short stop between two moves is part of the move`() {
        val records =
            listOf(
                record(9, 0, north(5), UserActivity.InVehicle),
                record(9, 2, north(10), UserActivity.InVehicle),
                record(9, 4, north(11), UserActivity.Still),
                record(9, 6, north(15), UserActivity.InVehicle),
                record(9, 8, north(18), UserActivity.InVehicle),
            )

        val timeline = timelineOf(records, emptyList())

        val move = timeline.entries.single() as Move
        assertEquals(UserActivity.InVehicle, move.activity)
        assertEquals(instant(9, 0), move.start)
        assertEquals(instant(9, 8), move.end)
    }

    @Test
    fun `driving through a place without stopping does not visit it`() {
        val records =
            listOf(
                record(9, 0, north(-10), UserActivity.InVehicle),
                record(9, 2, north(-5), UserActivity.InVehicle),
                record(9, 4, north(0), UserActivity.InVehicle),
                record(9, 6, north(5), UserActivity.InVehicle),
                record(9, 8, north(10), UserActivity.InVehicle),
            )

        val timeline = timelineOf(records, listOf(home))

        assertTrue(timeline.entries.single() is Move)
        assertEquals(0, timeline.placesVisited)
    }

    @Test
    fun `with no activity known, walking pace is a move and drifting in place is a stop`() {
        val records =
            listOf(
                record(9, 0, north(0), UserActivity.Unknown),
                record(9, 2, north(1), UserActivity.Unknown),
                record(9, 4, north(2), UserActivity.Unknown),
                record(9, 6, north(3), UserActivity.Unknown),
                record(9, 16, Coordinates(40.8531, 14.27), UserActivity.Unknown),
                record(9, 26, north(3), UserActivity.Unknown),
            )

        val timeline = timelineOf(records, emptyList())

        val (move, stop) = timeline.entries
        move as Move
        assertEquals(instant(9, 0), move.start)
        assertEquals(instant(9, 6), move.end)
        stop as Stay
        assertNull(stop.place)
        assertEquals(instant(9, 6), stop.start)
        assertEquals(instant(9, 26), stop.end)
    }

    @Test
    fun `a position repeated a few seconds later doesn't make a walk a stop`() {
        val at = { minute: Int, second: Int ->
            LocalDateTime(2026, 11, 28, 9, minute, second)
        }
        // each position sent twice, 5 s apart, then 111 m further 55 s later
        val records =
            (0..5).flatMap { step ->
                listOf(
                    LocationRecord(north(step), at(step, 0), UserActivity.Unknown),
                    LocationRecord(north(step), at(step, 5), UserActivity.Unknown),
                )
            }

        val timeline = timelineOf(records, emptyList())

        assertTrue(timeline.entries.single() is Move)
    }

    @Test
    fun `the position between two saved ones is on the line between them`() {
        val records =
            listOf(
                record(9, 0, north(0), UserActivity.OnFoot),
                record(9, 10, north(10), UserActivity.OnFoot),
            )

        val timeline = timelineOf(records, emptyList())

        assertEquals(north(5).latitude, timeline.positionAt(instant(9, 5))!!.latitude, 1e-9)
        assertEquals(north(0), timeline.positionAt(instant(8, 0)))
        assertEquals(north(10), timeline.positionAt(instant(10, 0)))
        assertTrue(timeline.entryAt(instant(9, 5)) is Move)
    }

    @Test
    fun `a gap without positions is not counted twice between two moves`() {
        val records =
            listOf(
                record(0, 16, north(0), UserActivity.InVehicle),
                record(0, 30, north(10), UserActivity.InVehicle),
                record(0, 46, north(20), UserActivity.InVehicle),
                record(12, 10, north(21), UserActivity.Unknown),
                record(12, 12, north(22), UserActivity.OnFoot),
                record(12, 20, north(30), UserActivity.OnFoot),
            )

        val timeline = timelineOf(records, emptyList())

        val moves = timeline.entries.filterIsInstance<Move>()
        assertEquals(instant(0, 16), moves[0].start)
        assertEquals(instant(0, 46), moves[0].end)
        moves.zipWithNext().forEach { (a, b) -> assertTrue(a.end <= b.start) }
        assertTrue(timeline.movingDuration < 1.hours)
    }

    @Test
    fun `two moves in a row do not overlap`() {
        val records =
            listOf(
                record(9, 0, north(0), UserActivity.InVehicle),
                record(9, 10, north(10), UserActivity.InVehicle),
                record(9, 20, north(20), UserActivity.OnFoot),
                record(9, 30, north(21), UserActivity.OnFoot),
            )

        val timeline = timelineOf(records, emptyList())

        val (car, foot) = timeline.entries
        assertEquals(instant(9, 20), car.end)
        assertEquals(instant(9, 20), foot.start)
        assertEquals(30.minutes, timeline.movingDuration)
    }

    @Test
    fun `a stay lasts until the member moves, with nothing sent in between`() {
        val records =
            listOf(
                record(9, 0, north(10), UserActivity.OnFoot),
                record(9, 10, north(0), UserActivity.Still),
                record(17, 0, north(0), UserActivity.OnFoot),
                record(17, 5, north(5), UserActivity.OnFoot),
                record(17, 10, north(10), UserActivity.OnFoot),
            )

        val timeline = timelineOf(records, emptyList())

        val (_, stay, move) = timeline.entries
        assertEquals(3, timeline.entries.size)
        assertEquals(instant(9, 10), stay.start)
        assertEquals(instant(17, 0), stay.end)
        assertEquals(instant(17, 0), move.start)
        assertEquals(1112.0, (move as Move).distanceMeters, 5.0)
        assertEquals(north(0), timeline.positionAt(instant(16, 59)))
    }

    @Test
    fun `the last stay lasts until the end of the day`() {
        val records =
            listOf(
                record(9, 0, north(10), UserActivity.OnFoot),
                record(9, 10, north(0), UserActivity.Still),
            )

        val timeline = timelineOf(records, listOf(home), dayEnd = at(20, 0))

        assertEquals(instant(20, 0), timeline.entries.last().end)
        assertEquals(home, (timeline.entries.last() as Stay).place)
    }

    @Test
    fun `a last position on the move is not held`() {
        val records =
            listOf(
                record(9, 0, north(10), UserActivity.OnFoot),
                record(9, 10, north(20), UserActivity.OnFoot),
            )

        val timeline = timelineOf(records, emptyList(), dayEnd = at(20, 0))

        assertEquals(instant(9, 10), timeline.entries.single().end)
    }

    @Test
    fun `a day at home begins with the stay of the day before`() {
        val records = listOf(yesterday(21, north(0), UserActivity.Still))

        val timeline = timelineOf(records, listOf(home), dayEnd = at(20, 0))

        val stay = timeline.entries.single() as Stay
        assertEquals(home, stay.place)
        assertEquals(instant(0, 0), stay.start)
        assertEquals(instant(20, 0), stay.end)
    }

    @Test
    fun `a position of the day before, on the move and long ago, says nothing about the day`() {
        val records =
            listOf(
                yesterday(21, north(0), UserActivity.InVehicle),
                record(9, 0, north(50), UserActivity.OnFoot),
                record(9, 10, north(55), UserActivity.OnFoot),
            )

        val timeline = timelineOf(records, emptyList())

        assertEquals(instant(9, 0), timeline.points.first().time)
        assertEquals(instant(9, 0), timeline.entries.single().start)
    }

    @Test
    fun `a phone that doesn't know its activity and hasn't moved for long was still`() {
        val records =
            listOf(
                record(9, 0, north(0), UserActivity.Unknown),
                record(13, 0, north(1), UserActivity.Unknown),
                record(13, 2, north(5), UserActivity.Unknown),
                record(13, 4, north(10), UserActivity.Unknown),
            )

        val timeline = timelineOf(records, emptyList())

        val stay = timeline.entries.first() as Stay
        assertEquals(instant(9, 0), stay.start)
        assertEquals(instant(13, 0), stay.end)
    }

    @Test
    fun `turning up elsewhere after a long silence is no travel of its own`() {
        val records =
            listOf(
                record(9, 0, home.center, UserActivity.Still),
                record(15, 0, school.center, UserActivity.Still),
            )

        val timeline = timelineOf(records, listOf(home, school))

        assertEquals(listOf(home, school), timeline.entries.map { (it as Stay).place })
        assertEquals(instant(15, 0), timeline.entries.first().end)
    }

    @Test
    fun `the unknown activity of who starts moving is part of the move that follows`() {
        val records =
            listOf(
                record(9, 0, north(0), UserActivity.Still),
                record(12, 0, north(0), UserActivity.Unknown),
                record(12, 1, north(2), UserActivity.InVehicle),
                record(12, 5, north(20), UserActivity.InVehicle),
            )

        val timeline = timelineOf(records, emptyList())

        val (_, move) = timeline.entries
        assertEquals(2, timeline.entries.size)
        assertEquals(UserActivity.InVehicle, (move as Move).activity)
        assertEquals(instant(12, 0), move.start)
    }

    @Test
    fun `a move begun during a long silence doesn't start from the stay before it`() {
        val records =
            listOf(
                record(9, 0, north(0), UserActivity.Still),
                record(15, 0, north(5000), UserActivity.InVehicle),
                record(15, 5, north(5100), UserActivity.InVehicle),
            )

        val timeline = timelineOf(records, emptyList())

        val (stay, move) = timeline.entries
        assertEquals(instant(15, 0), stay.end)
        assertEquals(
            north(5000).distanceMetersTo(north(5100)),
            (move as Move).distanceMeters,
            1.0,
        )
        assertEquals(
            listOf(instant(15, 0)),
            timeline.points.filter { it.isAfterGap }.map { it.time },
        )
    }

    @Test
    fun `a long silence on the move is no stay even when it ends nearby`() {
        val records =
            listOf(
                record(9, 0, north(0), UserActivity.InVehicle),
                record(11, 0, north(1), UserActivity.InVehicle),
                record(11, 5, north(50), UserActivity.InVehicle),
            )

        val timeline = timelineOf(records, emptyList())

        assertTrue(timeline.entries.none { it is Stay })
    }
}
