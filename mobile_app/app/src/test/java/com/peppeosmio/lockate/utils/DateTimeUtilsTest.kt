package com.peppeosmio.lockate.utils

import com.peppeosmio.lockate.R
import java.util.Locale
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class DateTimeUtilsTest {

    @Test
    fun `DATE_FORMAT formats a known LocalDateTime as expected`() {
        val localDateTime = LocalDateTime(2026, 7, 12, 14, 30, 5)

        val formatted = DateTimeUtils.DATE_FORMAT.format(localDateTime)

        assertEquals("2026-07-12 14:30:05", formatted)
    }

    @OptIn(ExperimentalTime::class)
    @Test
    fun `utcToCurrentTimeZone converts the UTC-interpreted instant to the system default zone`() {
        val localDateTime = LocalDateTime(2026, 7, 12, 14, 30, 5)
        val expected =
            localDateTime.toInstant(TimeZone.UTC).toLocalDateTime(TimeZone.currentSystemDefault())

        val actual = DateTimeUtils.utcToCurrentTimeZone(localDateTime)

        assertEquals(expected, actual)
    }

    @OptIn(ExperimentalTime::class)
    private fun relative(secondsAgo: Long): UiText {
        val now = Instant.parse("2026-07-12T12:00:00Z")
        return DateTimeUtils.formatRelative(now - secondsAgo.seconds, now)
    }

    @Test
    fun `formatRelative says just now under a minute`() {
        assertEquals(UiText.Res(R.string.map_ago_just_now), relative(0))
        assertEquals(UiText.Res(R.string.map_ago_just_now), relative(59))
    }

    @Test
    fun `formatRelative uses minutes under an hour`() {
        assertEquals(UiText.Res(R.string.map_ago_minutes, 1), relative(60))
        assertEquals(UiText.Res(R.string.map_ago_minutes, 59), relative(59 * 60 + 59))
    }

    @Test
    fun `formatRelative uses hours under a day`() {
        assertEquals(UiText.Res(R.string.map_ago_hours, 1), relative(3600))
        assertEquals(UiText.Res(R.string.map_ago_hours, 23), relative(23 * 3600 + 3599))
    }

    @Test
    fun `formatRelative uses days under a week`() {
        assertEquals(UiText.Res(R.string.map_ago_days, 1), relative(24 * 3600))
        assertEquals(UiText.Res(R.string.map_ago_days, 6), relative(6 * 24 * 3600 + 86399))
    }

    @OptIn(ExperimentalTime::class)
    @Test
    fun `formatRelative gives the date and time after a week`() {
        val now = Instant.parse("2026-07-12T12:00:00Z")
        val rome = TimeZone.of("Europe/Rome")

        assertEquals(
            UiText.Plural(R.plurals.map_datetime_date, 14, listOf("5 Jul", "14:00")),
            DateTimeUtils.formatRelative(now - 7.days, now, rome, Locale.ENGLISH),
        )
        assertEquals(
            UiText.Plural(R.plurals.map_datetime_date, 14, listOf("5 lug", "14:00")),
            DateTimeUtils.formatRelative(now - 7.days, now, rome, Locale.ITALIAN),
        )
    }

    @OptIn(ExperimentalTime::class)
    @Test
    fun `formatRelative treats a timestamp slightly in the future as just now`() {
        val now = Instant.parse("2026-07-12T12:00:00Z")

        assertEquals(
            UiText.Res(R.string.map_ago_just_now),
            DateTimeUtils.formatRelative(now + 5.seconds, now),
        )
    }
}
