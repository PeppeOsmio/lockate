package com.peppeosmio.lockate.ui.screens.anonymous_group_details

import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.domain.UserActivity
import com.peppeosmio.lockate.utils.UiText
import org.junit.Assert.assertEquals
import org.junit.Test

class ActivityLabelTest {

    @Test
    fun `every activity has its own label`() {
        assertEquals(UiText.Res(R.string.map_activity_unknown), UserActivity.Unknown.label)
        assertEquals(UiText.Res(R.string.map_activity_still), UserActivity.Still.label)
        assertEquals(UiText.Res(R.string.map_activity_on_foot), UserActivity.OnFoot.label)
        assertEquals(UiText.Res(R.string.map_activity_on_bicycle), UserActivity.OnBicycle.label)
        assertEquals(UiText.Res(R.string.map_activity_in_vehicle), UserActivity.InVehicle.label)
    }
}
