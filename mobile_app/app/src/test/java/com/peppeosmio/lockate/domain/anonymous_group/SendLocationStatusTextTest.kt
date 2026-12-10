package com.peppeosmio.lockate.domain.anonymous_group

import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.utils.UiText
import org.junit.Assert.assertEquals
import org.junit.Test

class SendLocationStatusTextTest {

    @Test
    fun `sharing says so, whatever the posts do`() {
        assertEquals(
            UiText.Res(R.string.system_sharing_location),
            SendLocationStatus(sharedAGCount = 3, isLocationOff = false).notificationText(),
        )
    }

    @Test
    fun `location off is shown, as sharing can't work then`() {
        assertEquals(
            UiText.Res(R.string.system_sharing_location_off),
            SendLocationStatus(sharedAGCount = 1, isLocationOff = true).notificationText(),
        )
    }
}
