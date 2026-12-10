package com.peppeosmio.lockate.ui.screens.anonymous_group_details

import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.domain.UserActivity
import com.peppeosmio.lockate.utils.UiText

internal val UserActivity.label: UiText
    get() =
        UiText.Res(
            when (this) {
                UserActivity.Unknown -> R.string.map_activity_unknown
                UserActivity.Still -> R.string.map_activity_still
                UserActivity.OnFoot -> R.string.map_activity_on_foot
                UserActivity.OnBicycle -> R.string.map_activity_on_bicycle
                UserActivity.InVehicle -> R.string.map_activity_in_vehicle
            }
        )
