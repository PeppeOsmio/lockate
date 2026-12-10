package com.peppeosmio.lockate.ui.composables

import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.utils.UiText
import java.util.Locale
import kotlinx.datetime.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class DayChipsTest {
    private val monday = LocalDate(2026, 11, 23)

    @Test
    fun `today and yesterday by name`() {
        assertEquals(UiText.Res(R.string.map_day_chip_today), dayLabel(monday, 0, Locale.ENGLISH))
        assertEquals(
            UiText.Res(R.string.map_day_chip_yesterday),
            dayLabel(monday, 1, Locale.ENGLISH),
        )
    }

    @Test
    fun `older days by weekday and number, in the language of the phone`() {
        assertEquals(UiText.Raw("Mon 23"), dayLabel(monday, 2, Locale.ENGLISH))
        assertEquals(UiText.Raw("lun 23"), dayLabel(monday, 2, Locale.ITALIAN))
    }
}
