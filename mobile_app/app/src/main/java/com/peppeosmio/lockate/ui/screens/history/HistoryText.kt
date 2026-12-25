package com.peppeosmio.lockate.ui.screens.history

import androidx.annotation.PluralsRes
import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.domain.UserActivity
import com.peppeosmio.lockate.domain.history.DayTimeline
import com.peppeosmio.lockate.domain.history.Move
import com.peppeosmio.lockate.domain.history.Stay
import com.peppeosmio.lockate.domain.history.TimelineEntry
import com.peppeosmio.lockate.domain.history.TrackKind
import com.peppeosmio.lockate.domain.history.kindAt
import com.peppeosmio.lockate.utils.UiText
import com.peppeosmio.lockate.utils.clockTime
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
internal fun clockTime(time: Instant, timeZone: TimeZone): String =
    clockTime(time.toLocalDateTime(timeZone))

/** A phrase around a clock time, from plurals keyed on the hour; [time] fills its last argument */
@OptIn(ExperimentalTime::class)
private fun atTime(
    @PluralsRes id: Int,
    time: Instant,
    timeZone: TimeZone,
    vararg before: Any,
    after: List<Any> = emptyList(),
): UiText {
    val local = time.toLocalDateTime(timeZone)
    return UiText.Plural(id, local.hour, before.toList() + clockTime(local) + after)
}

internal fun formatDistance(meters: Double, locale: Locale = Locale.getDefault()): UiText =
    when {
        meters < 1000 -> UiText.Res(R.string.history_distance_m, (meters / 10).roundToLong() * 10)
        meters < 100_000 ->
            UiText.Res(R.string.history_distance_km, String.format(locale, "%.1f", meters / 1000))
        else -> UiText.Res(R.string.history_distance_km, (meters / 1000).roundToLong().toString())
    }

internal fun formatDuration(duration: Duration): UiText {
    val minutes = (duration + 30.seconds).inWholeMinutes.coerceAtLeast(1)
    val hours = minutes / 60
    val rest = minutes % 60
    return when {
        hours == 0L -> UiText.Res(R.string.history_duration_min, rest)
        rest == 0L -> UiText.Res(R.string.history_duration_h, hours)
        else -> UiText.Res(R.string.history_duration_h_min, hours, rest)
    }
}

/**
 * An entry's length between its start and end as the list shows them, to the minute, so "8:04 –
 * 13:30" always says 5 h 26 min
 */
@OptIn(ExperimentalTime::class)
internal val TimelineEntry.shownDuration: Duration
    get() = (end.epochSeconds / 60 - start.epochSeconds / 60).minutes

internal val UserActivity.moveLabel: UiText
    get() =
        when (this) {
            UserActivity.OnFoot -> UiText.Res(R.string.history_on_foot)
            UserActivity.OnBicycle -> UiText.Res(R.string.history_bike)
            UserActivity.InVehicle -> UiText.Res(R.string.history_car)
            UserActivity.Unknown,
            UserActivity.Still -> UiText.Res(R.string.history_moving)
        }

private val UserActivity.statusLabel: UiText
    get() =
        when (this) {
            UserActivity.OnFoot -> UiText.Res(R.string.history_on_foot)
            UserActivity.OnBicycle -> UiText.Res(R.string.history_by_bike)
            UserActivity.InVehicle -> UiText.Res(R.string.history_in_vehicle)
            UserActivity.Still -> UiText.Res(R.string.history_still)
            UserActivity.Unknown -> UiText.Res(R.string.history_moving)
        }

internal val Stay.name: UiText
    get() = place?.name?.let { UiText.Raw(it) } ?: UiText.Res(R.string.history_stop)

/** "3 places · 6.9 km", the day at a glance */
internal fun summaryLine(
    timeline: DayTimeline,
    locale: Locale = Locale.getDefault(),
): UiText {
    val places = timeline.placesVisited
    return UiText.Plural(
        R.plurals.history_summary,
        places,
        listOf(places, formatDistance(timeline.distanceMeters, locale)),
    )
}

/** What the member was doing at the selected time: "On foot · left School at 13:30" */
@OptIn(ExperimentalTime::class)
internal fun doingLine(timeline: DayTimeline, entry: TimelineEntry?, timeZone: TimeZone): UiText =
    when (entry) {
        null -> UiText.Res(R.string.history_no_data)
        is Stay ->
            if (entry.place != null)
                atTime(R.plurals.history_at_since, entry.start, timeZone, entry.name)
            else atTime(R.plurals.history_stopped_since, entry.start, timeZone)
        is Move -> {
            val previous = timeline.entries.getOrNull(timeline.entries.indexOf(entry) - 1) as? Stay
            // after a silence nobody knows when they left
            if (previous == null || previous.end < entry.start) entry.activity.moveLabel
            else
                atTime(
                    R.plurals.history_move_left,
                    previous.end,
                    timeZone,
                    entry.activity.moveLabel,
                    previous.place?.name?.let { UiText.Raw(it) }
                        ?: UiText.Res(R.string.history_a_stop),
                )
        }
    }

/** The second line of a stay in the list: when, and for how long */
@OptIn(ExperimentalTime::class)
internal fun stayLine(
    timeline: DayTimeline,
    stay: Stay,
    isGoingOn: Boolean,
    timeZone: TimeZone,
): UiText {
    val start = clockTime(stay.start, timeZone)
    val end = clockTime(stay.end, timeZone)
    val index = timeline.entries.indexOf(stay)
    val isFirst = index == 0
    val isLast = index == timeline.entries.lastIndex
    return when {
        isGoingOn -> atTime(R.plurals.history_stay_since_still_there, stay.start, timeZone)
        stay.place == null -> UiText.Res(R.string.history_stay_no_place, start, end)
        isFirst && !isLast ->
            atTime(
                R.plurals.history_stay_until,
                stay.end,
                timeZone,
                after = listOf(formatDuration(stay.shownDuration)),
            )
        else ->
            UiText.Res(R.string.history_stay_range, start, end, formatDuration(stay.shownDuration))
    }
}

/** A move in the list: "Bike · 3.1 km · 22 min" */
internal fun moveLine(move: Move, locale: Locale = Locale.getDefault()): UiText =
    UiText.Res(
        R.string.history_move_line,
        move.activity.moveLabel,
        formatDistance(move.distanceMeters, locale),
        formatDuration(move.shownDuration),
    )

/** What a member was doing at [time], for the line by their name on the group's history */
@OptIn(ExperimentalTime::class)
internal fun statusAt(member: MemberDay, time: Instant): UiText =
    if (member.track.kindAt(time) == TrackKind.NoData) UiText.Res(R.string.history_no_data)
    else
    // past the last position the member is still where they were, until there is no data
    when (
            val entry =
                member.timeline.entryAt(time)
                    ?: member.timeline.entries.lastOrNull { it.start <= time }
        ) {
            is Move -> entry.activity.statusLabel
            is Stay ->
                entry.place?.let { UiText.Res(R.string.history_at_place, it.name) }
                    ?: UiText.Res(R.string.history_stopped)
            null -> UiText.Res(R.string.history_no_data)
        }
