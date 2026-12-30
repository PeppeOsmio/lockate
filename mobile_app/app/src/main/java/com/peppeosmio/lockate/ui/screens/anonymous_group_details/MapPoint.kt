package com.peppeosmio.lockate.ui.screens.anonymous_group_details

import com.peppeosmio.lockate.domain.Coordinates
import com.peppeosmio.lockate.domain.UserActivity
import com.peppeosmio.lockate.domain.anonymous_group.AGMember
import com.peppeosmio.lockate.utils.UiText
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** A member on the map */
data class MapPoint(
    val id: String,
    val name: String,
    val coordinates: Coordinates,
    val isSelected: Boolean,
    val activity: UserActivity = UserActivity.Unknown,
    /** How old the position is, null when it is recent */
    val age: UiText? = null,
    /** We no longer know where they are, or didn't at the time shown */
    val isFaded: Boolean = false,
    val isMe: Boolean = false,
)

/** The other members with a known position, for any map of the group */
@OptIn(ExperimentalTime::class)
fun memberPoints(
    members: Collection<AGMember>,
    myMemberId: String,
    now: Instant,
    selectedMemberId: String? = null,
): List<MapPoint> = members.mapNotNull { member ->
    val record = member.lastLocationRecord
    if (member.id == myMemberId || record == null) return@mapNotNull null
    MapPoint(
        id = member.id,
        name = member.name,
        coordinates = record.coordinates,
        isSelected = member.id == selectedMemberId,
        activity = record.activity,
        age = markerAge(record.timestamp, now),
        isFaded = isPositionOld(record.timestamp, now),
    )
}
