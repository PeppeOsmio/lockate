package com.peppeosmio.lockate.service.geofence

import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.utils.UiText
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Test

class PresenceTextTest {
    private val rome = TimeZone.of("Europe/Rome")

    @Test
    fun `going offline tells the last seen time in the local time zone`() {
        assertEquals(
            UiText.Plural(R.plurals.system_presence_offline_since, 13, listOf("Mario", "13:03")),
            presenceText(
                "Mario",
                online = false,
                lastSeen = LocalDateTime(2026, 11, 8, 12, 3),
                rome,
            ),
        )
    }

    @Test
    fun `coming back online is described`() {
        assertEquals(
            UiText.Res(R.string.system_presence_online, "Mario"),
            presenceText("Mario", online = true, lastSeen = null, rome),
        )
    }
}
