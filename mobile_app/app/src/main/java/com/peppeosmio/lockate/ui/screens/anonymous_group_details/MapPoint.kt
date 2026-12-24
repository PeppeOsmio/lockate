package com.peppeosmio.lockate.ui.screens.anonymous_group_details

import com.peppeosmio.lockate.domain.Coordinates
import com.peppeosmio.lockate.domain.UserActivity
import com.peppeosmio.lockate.utils.UiText

/** A member on the map */
data class MapPoint(
    val id: String,
    val name: String,
    val coordinates: Coordinates,
    val isSelected: Boolean,
    val activity: UserActivity = UserActivity.Unknown,
    /** How old the position is, null when it is recent */
    val age: UiText? = null,
    /** Greyed out: nothing is known about them at the time shown */
    val isFaded: Boolean = false,
)
