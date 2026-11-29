package com.peppeosmio.lockate.domain.history

import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** A still phone posts every 10 minutes, and the server says it stopped sharing after 30 */
val SHARING_TIMEOUT: Duration = 30.minutes

enum class TrackKind {
    Moving,
    Still,
    NotSharing,
}

@OptIn(ExperimentalTime::class)
data class TrackSegment(val start: Instant, val end: Instant, val kind: TrackKind)

/**
 * What a member was doing over a day, for the bar of the group's history. The server doesn't know
 * when someone paused sharing, so a member counts as sharing from a position until
 * [SHARING_TIMEOUT] after it, the same rule that says they stopped sharing on the map, and a day
 * before the first position or after the last one is time not sharing.
 */
@OptIn(ExperimentalTime::class)
fun DayTimeline.trackSegments(dayStart: Instant, dayEnd: Instant): List<TrackSegment> {
    val segments = buildList {
        val first = points.firstOrNull()
        add(TrackSegment(dayStart, first?.time ?: dayEnd, TrackKind.NotSharing))
        points.zipWithNext().forEach { (a, b) ->
            val sharingUntil = minOf(b.time, a.time + SHARING_TIMEOUT)
            val middle = a.time + (b.time - a.time) / 2
            add(
                TrackSegment(
                    a.time,
                    sharingUntil,
                    kindOfEntryAt(middle) ?: kindOfEntryAt(a.time) ?: TrackKind.Still,
                )
            )
            add(TrackSegment(sharingUntil, b.time, TrackKind.NotSharing))
        }
        points.lastOrNull()?.let { last ->
            val until = minOf(dayEnd, last.time + SHARING_TIMEOUT)
            add(TrackSegment(last.time, until, kindOfEntryAt(last.time) ?: TrackKind.Still))
            add(TrackSegment(until, dayEnd, TrackKind.NotSharing))
        }
    }
    return segments.filter { it.end > it.start }.mergeNeighbours()
}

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
        ?: TrackKind.NotSharing
