package com.peppeosmio.lockate.utils

import com.peppeosmio.lockate.R
import java.util.Locale
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalTime::class)
class FriendlyDateTest {
    private val rome = TimeZone.of("Europe/Rome")
    private val now = Instant.parse("2026-11-22T13:42:00Z")

    private fun dateTime(utc: LocalDateTime, locale: Locale = Locale.ENGLISH) =
        friendlyDateTime(utc, now, rome, locale)

    private fun day(utc: LocalDateTime, locale: Locale = Locale.ENGLISH) =
        friendlyDay(utc, now, rome, locale)

    @Test
    fun `today and yesterday by name, in the local time zone`() {
        assertEquals(
            UiText.Plural(R.plurals.map_datetime_today, 14, listOf("14:25")),
            dateTime(LocalDateTime(2026, 11, 22, 13, 25)),
        )
        assertEquals(
            UiText.Plural(R.plurals.map_datetime_yesterday, 9, listOf("9:05")),
            dateTime(LocalDateTime(2026, 11, 21, 8, 5)),
        )
    }

    @Test
    fun `older days by date, with the year only when it isn't this one`() {
        assertEquals(
            UiText.Plural(R.plurals.map_datetime_date, 19, listOf("3 Nov", "19:40")),
            dateTime(LocalDateTime(2026, 11, 3, 18, 40)),
        )
        assertEquals(UiText.Res(R.string.map_day_today), day(LocalDateTime(2026, 11, 22, 0, 30)))
        assertEquals(UiText.Raw("3 Nov 2025"), day(LocalDateTime(2025, 11, 3, 12, 0)))
    }

    @Test
    fun `month names follow the language`() {
        assertEquals(
            UiText.Plural(R.plurals.map_datetime_date, 19, listOf("3 nov", "19:40")),
            dateTime(LocalDateTime(2026, 11, 3, 18, 40), Locale.ITALIAN),
        )
        assertEquals(
            UiText.Raw("3 nov 2025"),
            day(LocalDateTime(2025, 11, 3, 12, 0), Locale.ITALIAN),
        )
        assertEquals(UiText.Raw("14 mar"), day(LocalDateTime(2026, 3, 14, 12, 0), Locale.ITALIAN))
    }

    @Test
    fun `the hour picks the phrase, so Italian can elide the article at one o'clock`() {
        assertEquals(
            UiText.Plural(R.plurals.map_datetime_today, 1, listOf("1:05")),
            dateTime(LocalDateTime(2026, 11, 22, 0, 5)),
        )
    }
}
