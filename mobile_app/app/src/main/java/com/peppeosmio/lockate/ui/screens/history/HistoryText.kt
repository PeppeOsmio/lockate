package com.peppeosmio.lockate.ui.screens.history

import com.peppeosmio.lockate.domain.UserActivity
import com.peppeosmio.lockate.domain.history.DayTimeline
import com.peppeosmio.lockate.domain.history.Move
import com.peppeosmio.lockate.domain.history.Stay
import com.peppeosmio.lockate.domain.history.TimelineEntry
import com.peppeosmio.lockate.domain.history.TrackKind
import com.peppeosmio.lockate.domain.history.kindAt
import com.peppeosmio.lockate.ui.screens.anonymous_group_details.label
import java.util.Locale
import kotlin.math.roundToLong
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

@OptIn(ExperimentalTime::class)
internal fun clockTime(time: Instant, timeZone: TimeZone): String {
    val local = time.toLocalDateTime(timeZone)
    return "${local.hour}:${local.minute.toString().padStart(2, '0')}"
}

internal fun formatDistance(meters: Double): String =
    when {
        meters < 1000 -> "${(meters / 10).roundToLong() * 10} m"
        meters < 100_000 -> String.format(Locale.ENGLISH, "%.1f km", meters / 1000)
        else -> "${(meters / 1000).roundToLong()} km"
    }

internal fun formatDuration(duration: Duration): String {
    val minutes = (duration + 30.seconds).inWholeMinutes.coerceAtLeast(1)
    val hours = minutes / 60
    val rest = minutes % 60
    return when {
        hours == 0L -> "$rest min"
        rest == 0L -> "$hours h"
        else -> "$hours h $rest min"
    }
}

/**
 * An entry's length between its start and end as the list shows them, to the minute, so "8:04 –
 * 13:30" always says 5 h 26 min
 */
@OptIn(ExperimentalTime::class)
internal val TimelineEntry.shownDuration: Duration
    get() = (end.epochSeconds / 60 - start.epochSeconds / 60).minutes

internal val UserActivity.moveLabel: String
    get() =
        when (this) {
            UserActivity.OnFoot -> "On foot"
            UserActivity.OnBicycle -> "Bike"
            UserActivity.InVehicle -> "Car"
            UserActivity.Unknown,
            UserActivity.Still -> "Moving"
        }

internal val Stay.name: String
    get() = place?.name ?: "Stop"

/** "3 places · 6.9 km", the day at a glance */
internal fun summaryLine(timeline: DayTimeline): String {
    val places = timeline.placesVisited
    return "$places ${if (places == 1) "place" else "places"} · ${formatDistance(timeline.distanceMeters)}"
}

/** What the member was doing at the selected time: "On foot · left School at 13:30" */
@OptIn(ExperimentalTime::class)
internal fun doingLine(timeline: DayTimeline, entry: TimelineEntry?, timeZone: TimeZone): String =
    when (entry) {
        null -> "No position saved at this time"
        is Stay ->
            if (entry.place != null) "At ${entry.name} since ${clockTime(entry.start, timeZone)}"
            else "Stopped since ${clockTime(entry.start, timeZone)}"
        is Move -> {
            val left =
                timeline.entries
                    .getOrNull(timeline.entries.indexOf(entry) - 1)
                    .let { it as? Stay }
                    ?.let {
                        " · left ${it.place?.name ?: "a stop"} at ${clockTime(it.end, timeZone)}"
                    }
                    .orEmpty()
            entry.activity.moveLabel + left
        }
    }

/** The second line of a stay in the list: when, and for how long */
@OptIn(ExperimentalTime::class)
internal fun stayLine(
    timeline: DayTimeline,
    stay: Stay,
    isToday: Boolean,
    timeZone: TimeZone,
): String {
    val start = clockTime(stay.start, timeZone)
    val end = clockTime(stay.end, timeZone)
    val index = timeline.entries.indexOf(stay)
    val isFirst = index == 0
    val isLast = index == timeline.entries.lastIndex
    return when {
        isLast && isToday -> "Since $start · still there"
        stay.place == null -> "$start – $end · no place here"
        isFirst && !isLast -> "Until $end · ${formatDuration(stay.shownDuration)}"
        else -> "$start – $end · ${formatDuration(stay.shownDuration)}"
    }
}

/** A move in the list: "Bike · 3.1 km · 22 min" */
internal fun moveLine(move: Move): String =
    "${move.activity.moveLabel} · ${formatDistance(move.distanceMeters)} · ${formatDuration(move.shownDuration)}"

/** What a member was doing at [time], for the line by their name on the group's history */
@OptIn(ExperimentalTime::class)
internal fun statusAt(member: MemberDay, time: Instant): String =
    if (member.track.kindAt(time) == TrackKind.NotSharing) "Not sharing"
    else
    // past the last position the member is still where they were, until they count as not
    // sharing
    when (
            val entry =
                member.timeline.entryAt(time)
                    ?: member.timeline.entries.lastOrNull { it.start <= time }
        ) {
            is Move ->
                if (entry.activity == UserActivity.Unknown) "Moving" else entry.activity.label
            is Stay -> entry.place?.let { "At ${it.name}" } ?: "Stopped"
            null -> "Not sharing"
        }
