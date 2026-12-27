package com.peppeosmio.lockate.domain.history

import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** On the move the positions come every 25 m, so a longer silence means that we don't know */
val NO_DATA_TIMEOUT: Duration = 30.minutes

/**
 * A still phone sends nothing, and neither does one that is off or no longer shares: after this
 * long we don't know. Longer than a night, and every look at the map makes a still phone answer
 */
val STILL_TIMEOUT: Duration = 12.hours

enum class TrackKind {
    Moving,
    Still,
    NoData,
}

@OptIn(ExperimentalTime::class)
data class TrackSegment(val start: Instant, val end: Instant, val kind: TrackKind)

/**
 * What a member was doing over a day, for the bar of the group's history. There is no data from
 * [STILL_TIMEOUT] after a still position until the next one, and on the move from
 * [NO_DATA_TIMEOUT].
 */
@OptIn(ExperimentalTime::class)
fun DayTimeline.trackSegments(dayStart: Instant, dayEnd: Instant): List<TrackSegment> {
    val segments = buildList {
        val first = points.firstOrNull()
        add(TrackSegment(dayStart, first?.time ?: dayEnd, TrackKind.NoData))
        points.zipWithNext().forEach { (a, b) ->
            val middle = a.time + (b.time - a.time) / 2
            val knownUntil = if (entryAt(middle) is Stay) b.time else minOf(b.time, a.knownUntil)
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
            val until = minOf(dayEnd, last.knownUntil)
            add(TrackSegment(last.time, until, kindOfEntryAt(last.time) ?: TrackKind.Still))
            add(TrackSegment(until, dayEnd, TrackKind.NoData))
        }
    }
    return segments.filter { it.end > it.start }.mergeNeighbours()
}

@OptIn(ExperimentalTime::class)
private val HistoryPoint.knownUntil: Instant
    get() = if (isLastKnown) time else time + NO_DATA_TIMEOUT

/**
 * How long [entry] holds: for [NO_DATA_TIMEOUT] after its last position unless another entry begins
 * before, or it is a stay that already lasted [STILL_TIMEOUT] without one
 */
@OptIn(ExperimentalTime::class)
fun DayTimeline.knownUntil(entry: TimelineEntry): Instant {
    val timeout =
        points.lastOrNull { it.time == entry.end }?.knownUntil ?: (entry.end + NO_DATA_TIMEOUT)
    val next = entries.getOrNull(entries.indexOf(entry) + 1) ?: return timeout
    return minOf(next.start, timeout)
}

/** What the member was doing at [time], or null where [trackSegments] has no data */
@OptIn(ExperimentalTime::class)
fun DayTimeline.knownEntryAt(time: Instant): TimelineEntry? =
    entryAt(time) ?: entries.lastOrNull { it.start <= time }?.takeIf { time < knownUntil(it) }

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
