package com.peppeosmio.lockate.domain.history

import com.peppeosmio.lockate.domain.Coordinates
import com.peppeosmio.lockate.domain.LocationRecord
import com.peppeosmio.lockate.domain.UserActivity
import com.peppeosmio.lockate.domain.anonymous_group.Place
import com.peppeosmio.lockate.domain.anonymous_group.nearestContaining
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

// a stop is where the member stays inside this distance of where it started
private const val STOP_RADIUS_METERS = 150.0
// below this a member with no activity known stays where it is, drifting, rather than walking on
// (about 1.4 m/s); it is measured to a later position, so a stop starts where it was reached
private const val STILL_SPEED_METERS_PER_SECOND = 0.5
private val SPEED_WINDOW = 1.minutes
// shorter stays between moves are traffic lights and places driven through
private val MIN_STAY = 5.minutes

/**
 * [isAfterGap]: the member turned up here after a long silence, by a way and at a time unknown.
 * [isLastKnown]: they were still for [STILL_TIMEOUT] by now, and from here on nothing is known
 */
@OptIn(ExperimentalTime::class)
data class HistoryPoint(
    val coordinates: Coordinates,
    val time: Instant,
    val activity: UserActivity,
    val isAfterGap: Boolean = false,
    val isLastKnown: Boolean = false,
)

@OptIn(ExperimentalTime::class)
sealed interface TimelineEntry {
    val start: Instant
    val end: Instant
    val duration: Duration
        get() = end - start
}

/** Time spent at [place], or at a stop outside every place when it is null */
@OptIn(ExperimentalTime::class)
data class Stay(
    override val start: Instant,
    override val end: Instant,
    val place: Place?,
    val center: Coordinates,
) : TimelineEntry

/**
 * Travel, [path] from where the previous stay ended to where the next began. It doesn't reach
 * across [NO_DATA_TIMEOUT] without positions, and two moves in a row share no time.
 */
@OptIn(ExperimentalTime::class)
data class Move(
    override val start: Instant,
    override val end: Instant,
    val activity: UserActivity,
    val distanceMeters: Double,
    val path: List<HistoryPoint>,
) : TimelineEntry

/** One day of a member's saved positions, as stays and moves */
@OptIn(ExperimentalTime::class)
data class DayTimeline(val entries: List<TimelineEntry>, val points: List<HistoryPoint>) {
    val distanceMeters: Double
        get() = entries.filterIsInstance<Move>().sumOf { it.distanceMeters }

    val movingDuration: Duration
        get() =
            entries.filterIsInstance<Move>().fold(Duration.ZERO) { sum, move ->
                sum + move.duration
            }

    val placesVisited: Int
        get() = entries.mapNotNull { (it as? Stay)?.place?.id }.distinct().size

    fun entryAt(time: Instant): TimelineEntry? = entries.lastOrNull {
        it.start <= time && time <= it.end
    }

    /** Whether the last [entry] of today lasts until now, rather than until we stopped knowing */
    fun isGoingOn(entry: TimelineEntry): Boolean =
        entry == entries.lastOrNull() && points.none { it.isLastKnown && it.time == entry.end }

    /**
     * The stay [positionAt] puts the member in at [time]. Before the day's first position and after
     * its last the member is held at that position, so [time] is held to them too.
     */
    fun stayAt(time: Instant): Stay? {
        if (points.isEmpty()) return null
        val held = time.coerceIn(points.first().time, points.last().time)
        // the old stay lasts until the instant they turned up elsewhere, where they are no more
        if (points.any { it.isAfterGap && it.time == held }) return entryAt(held) as? Stay
        return entries.lastOrNull { it is Stay && it.start <= held && held <= it.end } as Stay?
    }

    /**
     * Where the member was at [time], on the line between the saved positions around it. In a gap
     * no entry covers they are held where they were last seen, since nobody knows the way.
     */
    fun positionAt(time: Instant): Coordinates? {
        // two positions share the instant a held stay ends elsewhere: the last one is the new place
        val before = points.indexOfLast { it.time <= time }
        if (before == -1) return points.firstOrNull()?.coordinates
        val a = points[before]
        val b = points.getOrNull(before + 1)
        if (b == null || entryAt(time) == null) return a.coordinates
        val fraction = (time - a.time) / (b.time - a.time)
        return Coordinates(
            latitude =
                a.coordinates.latitude +
                    (b.coordinates.latitude - a.coordinates.latitude) * fraction,
            longitude =
                a.coordinates.longitude +
                    (b.coordinates.longitude - a.coordinates.longitude) * fraction,
        )
    }
}

private sealed interface Kind {
    data class AtPlace(val place: Place) : Kind

    data object Stopped : Kind

    data class Moving(val activity: UserActivity) : Kind
}

@OptIn(ExperimentalTime::class)
private class Run(var kind: Kind, val points: MutableList<HistoryPoint>) {
    val isStay
        get() = kind !is Kind.Moving

    val duration
        get() = points.last().time - points.first().time
}

/**
 * The timeline of the day from [dayStart] to [dayEnd], now for today. [records] may begin with the
 * member's last position before the day.
 */
@OptIn(ExperimentalTime::class)
fun buildTimeline(
    records: List<LocationRecord>,
    places: List<Place>,
    dayStart: Instant,
    dayEnd: Instant,
): DayTimeline {
    val points =
        records
            .map { HistoryPoint(it.coordinates, it.timestamp.toInstant(TimeZone.UTC), it.activity) }
            .sortedBy { it.time }
            .distinctBy { it.time }
            .holdStays(dayEnd)
            .startingAt(dayStart)
    val runs = absorbShortRuns(classify(points, places))
    return DayTimeline(
        entries = runs.mapIndexed { i, run -> entryOf(runs, i, run) }.withGapMoves(),
        points,
    )
}

/**
 * A still phone sends nothing, so a member stays where they stopped until their next position, or
 * until [dayEnd], but for [STILL_TIMEOUT] at most: their point is repeated at that time. When they
 * turn up elsewhere within [NO_DATA_TIMEOUT] they travelled in between instead, and after longer
 * the next point is one after a gap. A phone that doesn't know its activity was still too if it
 * hasn't moved for longer than that.
 */
@OptIn(ExperimentalTime::class)
private fun List<HistoryPoint>.holdStays(dayEnd: Instant): List<HistoryPoint> = buildList {
    val points = this@holdStays
    var isAfterGap = false
    points.forEachIndexed { i, saved ->
        val point = saved.copy(isAfterGap = isAfterGap)
        isAfterGap = false
        val next = points.getOrNull(i + 1)
        val isStill = point.activity == UserActivity.Still
        val until =
            if (next == null) dayEnd.takeIf { isStill && it > point.time }
            else {
                val isLong = next.time - point.time > NO_DATA_TIMEOUT
                val isNear =
                    point.coordinates.distanceMetersTo(next.coordinates) <= STOP_RADIUS_METERS
                isAfterGap = isStill && isLong && !isNear
                next.time.takeIf {
                    when (point.activity) {
                        UserActivity.Still -> isNear || isLong
                        UserActivity.Unknown -> isNear && isLong
                        else -> false
                    }
                }
            }
        if (until == null) add(point)
        else {
            val still = point.copy(activity = UserActivity.Still)
            val limit = point.time + STILL_TIMEOUT
            // a hole shorter than the one that parts two stays isn't worth showing
            val isLost = until > if (next == null) limit else limit + NO_DATA_TIMEOUT
            add(still)
            add(
                still.copy(
                    time = if (isLost) limit else until,
                    isAfterGap = false,
                    isLastKnown = isLost,
                )
            )
        }
    }
}

/** The last point before [dayStart] says where the day began, if the member was still there */
@OptIn(ExperimentalTime::class)
private fun List<HistoryPoint>.startingAt(dayStart: Instant): List<HistoryPoint> {
    val (before, day) = partition { it.time < dayStart }
    val last = before.lastOrNull() ?: return day
    val first = day.firstOrNull() ?: return day
    return if (last.isKnownUntil(first) && first.time > dayStart)
        listOf(last.copy(time = dayStart)) + day
    else day
}

/** Whoever was still stayed there, until they are lost; whoever moved may have gone anywhere */
@OptIn(ExperimentalTime::class)
private fun HistoryPoint.isKnownUntil(next: HistoryPoint) =
    (activity == UserActivity.Still && !isLastKnown) || next.time - time <= NO_DATA_TIMEOUT

@OptIn(ExperimentalTime::class)
private fun classify(points: List<HistoryPoint>, places: List<Place>): List<Run> {
    val runs = mutableListOf<Run>()
    points.forEachIndexed { i, point ->
        val isStill =
            point.activity == UserActivity.Still ||
                (point.activity == UserActivity.Unknown && isSlow(point, speedReference(points, i)))
        val kind =
            places.nearestContaining(point.coordinates)?.let { Kind.AtPlace(it) }
                ?: if (isStill) Kind.Stopped else Kind.Moving(point.activity)
        val last = runs.lastOrNull()
        val continues =
            last != null &&
                last.kind == kind &&
                (kind != Kind.Stopped ||
                    last.points.first().coordinates.distanceMetersTo(point.coordinates) <=
                        STOP_RADIUS_METERS) &&
                last.points.last().isKnownUntil(point)
        if (continues) last.points.add(point) else runs.add(Run(kind, mutableListOf(point)))
    }
    return runs
}

@OptIn(ExperimentalTime::class)
private fun isSlow(point: HistoryPoint, neighbour: HistoryPoint?): Boolean {
    neighbour ?: return true
    val seconds = (point.time - neighbour.time).absoluteValue.inWholeMilliseconds / 1000.0
    if (seconds == 0.0) return true
    return point.coordinates.distanceMetersTo(neighbour.coordinates) / seconds <
        STILL_SPEED_METERS_PER_SECOND
}

/**
 * The position to measure [i]'s speed against: the first one at least [SPEED_WINDOW] later, so a
 * position sent twice in a few seconds doesn't read as standing still; at the end of the day, the
 * one that far before.
 */
@OptIn(ExperimentalTime::class)
private fun speedReference(points: List<HistoryPoint>, i: Int): HistoryPoint? {
    val time = points[i].time
    return points.drop(i + 1).firstOrNull { it.time - time >= SPEED_WINDOW }
        ?: points.take(i).lastOrNull { time - it.time >= SPEED_WINDOW }
        ?: points.getOrNull(i + 1)
        ?: points.getOrNull(i - 1)
}

/**
 * Stays too short to count become part of the move around them, as does the moment before the phone
 * knows how the member moves, then equal neighbours merge
 */
@OptIn(ExperimentalTime::class)
private fun absorbShortRuns(runs: List<Run>): List<Run> {
    runs.zipWithNext().forEach { (run, next) ->
        if (
            run.kind == Kind.Moving(UserActivity.Unknown) &&
                next.kind is Kind.Moving &&
                next.points.first().time - run.points.first().time < MIN_STAY
        ) {
            run.kind = next.kind
        }
    }
    runs.forEachIndexed { i, run ->
        if (!run.isStay || i == 0 || i == runs.lastIndex || run.duration >= MIN_STAY)
            return@forEachIndexed
        val neighbour = (runs[i - 1].kind as? Kind.Moving) ?: (runs[i + 1].kind as? Kind.Moving)
        if (neighbour != null) run.kind = neighbour
    }
    val merged = mutableListOf<Run>()
    for (run in runs) {
        val last = merged.lastOrNull()
        if (
            last != null &&
                last.kind == run.kind &&
                run.kind != Kind.Stopped &&
                last.points.last().isKnownUntil(run.points.first())
        ) {
            last.points.addAll(run.points)
        } else merged.add(run)
    }
    return merged
}

@OptIn(ExperimentalTime::class)
private fun entryOf(runs: List<Run>, i: Int, run: Run): TimelineEntry =
    when (val kind = run.kind) {
        is Kind.Moving -> {
            val first = run.points.first()
            val last = run.points.last()
            val before =
                runs
                    .getOrNull(i - 1)
                    ?.takeIf { it.isStay }
                    ?.points
                    ?.last()
                    ?.takeIf { !first.isAfterGap && first.time - it.time <= NO_DATA_TIMEOUT }
            val after =
                runs.getOrNull(i + 1)?.points?.first()?.takeIf {
                    it.time - last.time <= NO_DATA_TIMEOUT
                }
            val path = listOfNotNull(before) + run.points + listOfNotNull(after)
            Move(
                start = path.first().time,
                end = path.last().time,
                activity = kind.activity,
                distanceMeters = path.map { it.coordinates }.pathLength(),
                path = path,
            )
        }
        is Kind.AtPlace ->
            Stay(run.points.first().time, run.points.last().time, kind.place, kind.place.center)
        Kind.Stopped ->
            Stay(
                start = run.points.first().time,
                end = run.points.last().time,
                place = null,
                center = run.points.map { it.coordinates }.nearestToAverage(),
            )
    }

/** The average can fall where the member never was, across a street or inside a building */
private fun List<Coordinates>.nearestToAverage(): Coordinates {
    val average =
        Coordinates(
            latitude = map { it.latitude }.average(),
            longitude = map { it.longitude }.average(),
        )
    return minBy { it.distanceMetersTo(average) }
}

/**
 * Two stays one after the other were joined by travel no position was saved during. After a long
 * silence it isn't known when they travelled.
 */
@OptIn(ExperimentalTime::class)
private fun List<TimelineEntry>.withGapMoves(): List<TimelineEntry> = buildList {
    for (entry in this@withGapMoves) {
        val previous = lastOrNull()
        if (
            previous is Stay &&
                entry is Stay &&
                entry.start > previous.end &&
                entry.start - previous.end <= NO_DATA_TIMEOUT
        ) {
            val path =
                listOf(
                    HistoryPoint(previous.center, previous.end, UserActivity.Unknown),
                    HistoryPoint(entry.center, entry.start, UserActivity.Unknown),
                )
            val distance = path.map { it.coordinates }.pathLength()
            add(Move(previous.end, entry.start, UserActivity.Unknown, distance, path))
        }
        add(entry)
    }
}

private fun List<Coordinates>.pathLength(): Double =
    zipWithNext().sumOf { (a, b) -> a.distanceMetersTo(b) }
