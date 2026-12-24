package com.peppeosmio.lockate.ui.screens.anonymous_group_details

import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.domain.Coordinates
import com.peppeosmio.lockate.utils.UiText
import kotlin.math.hypot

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
fun groupLabel(names: List<String>): UiText =
    when (names.size) {
        2 -> UiText.Res(R.string.map_group_label_two, names[0], names[1])
        else ->
            UiText.Plural(
                R.plurals.map_group_label_others,
                names.size - 1,
                listOf(names[0], names.size - 1),
            )
    }

fun isSameSpot(positions: List<Coordinates>): Boolean = positions.all { a ->
    positions.all { b -> a.distanceMetersTo(b) <= SAME_SPOT_METERS }
}

private val COVERED_LABEL_DISTANCE = 24.dp

/**
 * Whether the marker at [tip] is right under the [selected] member's: its label would come out from
 * under theirs, and its age would read as theirs
 */
fun isLabelCovered(tip: DpOffset, selected: DpOffset?): Boolean =
    selected != null &&
        hypot((tip.x - selected.x).value, (tip.y - selected.y).value) <=
            COVERED_LABEL_DISTANCE.value
