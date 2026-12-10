package com.peppeosmio.lockate.utils

import com.peppeosmio.lockate.R
import java.time.format.TextStyle
import java.util.Locale
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toJavaMonth
import kotlinx.datetime.toLocalDateTime

/**
 * A clock time as people say it: "9:05", "13:25". Phrases around it are plurals keyed on the hour,
 * since Italian elides the article before one o'clock ("all'1:05", "alle 13:05").
 */
fun clockTime(local: LocalDateTime): String =
    "${local.hour}:${local.minute.toString().padStart(2, '0')}"

/**
 * A UTC time as people say it: "Today at 13:25", "Yesterday at 9:05", "3 Nov at 18:40" (with the
 * year when it isn't this year), in [timeZone].
 */
@OptIn(ExperimentalTime::class)
fun friendlyDateTime(
    utc: LocalDateTime,
    now: Instant,
    timeZone: TimeZone = TimeZone.currentSystemDefault(),
    locale: Locale = Locale.getDefault(),
): UiText {
    val local = utc.toInstant(TimeZone.UTC).toLocalDateTime(timeZone)
    val time = clockTime(local)
    val today = now.toLocalDateTime(timeZone).date
    return when (local.date) {
        today -> UiText.Plural(R.plurals.map_datetime_today, local.hour, listOf(time))
        today.minus(DatePeriod(days = 1)) ->
            UiText.Plural(R.plurals.map_datetime_yesterday, local.hour, listOf(time))
        else ->
            UiText.Plural(
                R.plurals.map_datetime_date,
                local.hour,
                listOf(shortDate(local.date, today, locale), time),
            )
    }
}

/** The day of a UTC time: "today", "yesterday", "3 Nov" or "3 Nov 2025" */
@OptIn(ExperimentalTime::class)
fun friendlyDay(
    utc: LocalDateTime,
    now: Instant,
    timeZone: TimeZone = TimeZone.currentSystemDefault(),
    locale: Locale = Locale.getDefault(),
): UiText {
    val day = utc.toInstant(TimeZone.UTC).toLocalDateTime(timeZone).date
    val today = now.toLocalDateTime(timeZone).date
    return when (day) {
        today -> UiText.Res(R.string.map_day_today)
        today.minus(DatePeriod(days = 1)) -> UiText.Res(R.string.map_day_yesterday)
        else -> UiText.Raw(shortDate(day, today, locale))
    }
}

private fun shortDate(day: LocalDate, today: LocalDate, locale: Locale): String {
    val month = day.month.toJavaMonth().getDisplayName(TextStyle.SHORT, locale)
    return if (day.year == today.year) "${day.day} $month" else "${day.day} $month ${day.year}"
}
