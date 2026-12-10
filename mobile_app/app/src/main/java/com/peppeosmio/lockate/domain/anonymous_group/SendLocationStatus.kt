package com.peppeosmio.lockate.domain.anonymous_group

import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.utils.UiText

/**
 * What the foreground service's notification shows. Whether the posts get through isn't shown: a
 * post fails for a moment in a tunnel or on a network change.
 */
data class SendLocationStatus(val sharedAGCount: Int, val isLocationOff: Boolean)

fun SendLocationStatus.notificationText(): UiText =
    UiText.Res(
        if (isLocationOff) R.string.system_sharing_location_off
        else R.string.system_sharing_location
    )
