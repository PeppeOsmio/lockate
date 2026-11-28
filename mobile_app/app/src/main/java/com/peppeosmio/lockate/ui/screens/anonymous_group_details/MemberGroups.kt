package com.peppeosmio.lockate.ui.screens.anonymous_group_details

import com.peppeosmio.lockate.domain.Coordinates

/**
 * Closer than this, members are at the same spot: zooming in wouldn't pull them apart, so tapping
 * their group lists them instead
 */
internal const val SAME_SPOT_METERS = 25.0

/** Members drawn as one balloon: the followed member first, so they're never in the "+N" */
fun groupOrder(members: List<MapPoint>, followedId: String?): List<MapPoint> =
    members.sortedWith(
        compareByDescending<MapPoint> { it.id == followedId }.thenBy { it.name.lowercase() }
    )

/** Under a group's balloon: "Marco and Luca", "Marco and 2 others" */
fun groupLabel(names: List<String>): String =
    when (names.size) {
        2 -> "${names[0]} and ${names[1]}"
        else -> "${names[0]} and ${names.size - 1} others"
    }

fun isSameSpot(positions: List<Coordinates>): Boolean = positions.all { a ->
    positions.all { b -> a.distanceMetersTo(b) <= SAME_SPOT_METERS }
}
