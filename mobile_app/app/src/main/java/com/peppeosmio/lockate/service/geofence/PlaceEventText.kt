package com.peppeosmio.lockate.service.geofence

import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.domain.anonymous_group.Place
import com.peppeosmio.lockate.domain.anonymous_group.PlaceTransition
import com.peppeosmio.lockate.domain.anonymous_group.TransitionKind
import com.peppeosmio.lockate.utils.UiText

/** The notification texts of a member's transitions, skipping the muted places and members. */
fun placeEventTexts(
    memberId: String,
    memberName: String,
    transitions: List<PlaceTransition>,
    places: Map<String, Place>,
    mutedTargets: Set<String>,
): List<UiText> {
    if (memberId in mutedTargets) return emptyList()
    return transitions.mapNotNull { transition ->
        val place = places[transition.placeId] ?: return@mapNotNull null
        if (place.id in mutedTargets) return@mapNotNull null
        when (transition.kind) {
            TransitionKind.Enter ->
                UiText.Res(R.string.system_place_arrived, memberName, place.name)
            TransitionKind.Exit -> UiText.Res(R.string.system_place_left, memberName, place.name)
        }
    }
}
