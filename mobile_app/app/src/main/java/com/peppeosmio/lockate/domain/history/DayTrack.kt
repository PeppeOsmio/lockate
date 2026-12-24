package com.peppeosmio.lockate.domain.history

import com.peppeosmio.lockate.domain.Coordinates
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** On the move the positions come every 50 m, so a longer silence means that we don't know */
val NO_DATA_TIMEOUT: Duration = 30.minutes

enum class TrackKind {
    Moving,
    Still,
    NoData,
}

@OptIn(ExperimentalTime::class)
data class TrackSegment(val start: Instant, val end: Instant, val kind: TrackKind)

/**
 * What a member was doing over a day, for the bar of the group's history. A stay lasts however long
 * it is, since a still phone sends nothing, while on the move there is no data from
 * [NO_DATA_TIMEOUT] after a position until the next one.
 */
@OptIn(ExperimentalTime::class)
fun DayTimeline.trackSegments(dayStart: Instant, dayEnd: Instant): List<TrackSegment> {
    val segments = buildList {
        val first = points.firstOrNull()
        add(TrackSegment(dayStart, first?.time ?: dayEnd, TrackKind.NoData))
        points.zipWithNext().forEach { (a, b) ->
            val middle = a.time + (b.time - a.time) / 2
            val knownUntil =
                if (entryAt(middle) is Stay) b.time else minOf(b.time, a.time + NO_DATA_TIMEOUT)
            add(
                TrackSegment(
                    a.time,
                    knownUntil,
                    kindOfEntryAt(middle) ?: kindOfEntryAt(a.time) ?: TrackKind.Still,
                )
            )
            add(TrackSegment(knownUntil, b.time, TrackKind.NoData))
        }
        points.lastOrNull()?.let { last ->
            val until = minOf(dayEnd, last.time + NO_DATA_TIMEOUT)
            add(TrackSegment(last.time, until, kindOfEntryAt(last.time) ?: TrackKind.Still))
            add(TrackSegment(until, dayEnd, TrackKind.NoData))
        }
    }
    return segments.filter { it.end > it.start }.mergeNeighbours()
}

/**
 * How long [entry] holds: on the move, for [NO_DATA_TIMEOUT] after its last position unless another
 * entry begins before
 */
@OptIn(ExperimentalTime::class)
fun DayTimeline.knownUntil(entry: TimelineEntry): Instant {
    val timeout = entry.end + NO_DATA_TIMEOUT
    val next = entries.getOrNull(entries.indexOf(entry) + 1) ?: return timeout
    return minOf(next.start, timeout)
}

/** What the member was doing at [time], or null where [trackSegments] has no data */
@OptIn(ExperimentalTime::class)
fun DayTimeline.knownEntryAt(time: Instant): TimelineEntry? =
    entryAt(time) ?: entries.lastOrNull { it.start <= time }?.takeIf { time < knownUntil(it) }

/** The last position saved by [time], where the member is held while there is no data */
@OptIn(ExperimentalTime::class)
fun DayTimeline.lastSeenAt(time: Instant): Coordinates? =
    points.lastOrNull { it.time <= time }?.coordinates

@OptIn(ExperimentalTime::class)
private fun DayTimeline.kindOfEntryAt(time: Instant): TrackKind? =
    when (entryAt(time)) {
        is Move -> TrackKind.Moving
        is Stay -> TrackKind.Still
        null -> null
    }

@OptIn(ExperimentalTime::class)
private fun List<TrackSegment>.mergeNeighbours(): List<TrackSegment> = buildList {
    for (segment in this@mergeNeighbours) {
        val last = lastOrNull()
        if (last != null && last.kind == segment.kind && last.end == segment.start) {
            this[lastIndex] = last.copy(end = segment.end)
        } else add(segment)
    }
}

/** The kind of the segment [time] falls in; the end of the day belongs to the last one */
@OptIn(ExperimentalTime::class)
fun List<TrackSegment>.kindAt(time: Instant): TrackKind =
    firstOrNull { time >= it.start && time < it.end }?.kind
        ?: lastOrNull()?.kind
        ?: TrackKind.NoData
