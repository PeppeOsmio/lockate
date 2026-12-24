package com.peppeosmio.lockate.utils

import com.peppeosmio.lockate.R
import java.util.Locale
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.format.char
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

object DateTimeUtils {
    val DATE_FORMAT = LocalDateTime.Format {
        year()
        char('-')
        monthNumber()
        char('-')
        day()

        char(' ')

        hour()
        char(':')
        minute()
        char(':')
        second()
    }

    @OptIn(ExperimentalTime::class)
    fun utcToCurrentTimeZone(localDateTime: LocalDateTime): LocalDateTime {
        return localDateTime
            .toInstant(TimeZone.UTC)
            .toLocalDateTime(TimeZone.currentSystemDefault())
    }

    @OptIn(ExperimentalTime::class)
    fun formatRelative(
        past: Instant,
        now: Instant,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
        locale: Locale = Locale.getDefault(),
    ): UiText {
        val age = now - past
        return when {
            age < 1.minutes -> UiText.Res(R.string.map_ago_just_now)
            age < 1.hours -> UiText.Res(R.string.map_ago_minutes, age.inWholeMinutes.toInt())
            age < 1.days -> UiText.Res(R.string.map_ago_hours, age.inWholeHours.toInt())
            else -> {
                val day =
                    friendlyDateTime(past.toLocalDateTime(TimeZone.UTC), now, timeZone, locale)
                // the same text, without the capital that starts a sentence
                if (day is UiText.Plural && day.id == R.plurals.map_datetime_yesterday)
                    day.copy(id = R.plurals.map_ago_yesterday)
                else day
            }
        }
    }
}
