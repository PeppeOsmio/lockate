package com.peppeosmio.lockate.service.geofence

import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.utils.UiText
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

/** The notification text of a member that stopped or started sharing; [lastSeen] is in UTC. */
fun presenceText(
    memberName: String,
    online: Boolean,
    lastSeen: LocalDateTime?,
    timeZone: TimeZone,
): UiText {
    if (online) return UiText.Res(R.string.system_presence_online, memberName)
    val local =
        lastSeen?.toInstant(TimeZone.UTC)?.toLocalDateTime(timeZone)
            ?: return UiText.Res(R.string.system_presence_offline, memberName)
    val time = "%02d:%02d".format(local.hour, local.minute)
    return UiText.Plural(
        R.plurals.system_presence_offline_since,
        local.hour,
        listOf(memberName, time),
    )
}
