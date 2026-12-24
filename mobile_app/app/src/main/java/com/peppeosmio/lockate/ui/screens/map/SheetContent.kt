package com.peppeosmio.lockate.ui.screens.map

import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.domain.UserActivity
import com.peppeosmio.lockate.domain.anonymous_group.AGMember
import com.peppeosmio.lockate.domain.anonymous_group.Place
import com.peppeosmio.lockate.domain.anonymous_group.nearestContaining
import com.peppeosmio.lockate.ui.screens.anonymous_group_details.AGDetailsState
import com.peppeosmio.lockate.ui.screens.anonymous_group_details.LastSeenFreshness
import com.peppeosmio.lockate.ui.screens.anonymous_group_details.label
import com.peppeosmio.lockate.ui.screens.anonymous_group_details.lastSeenFreshness
import com.peppeosmio.lockate.utils.DateTimeUtils
import com.peppeosmio.lockate.utils.UiText
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

/** What the map's bottom sheet shows */
sealed interface SheetContent {
    data object Loading : SheetContent

    data object NoGroups : SheetContent

    /** The group no longer exists, or this phone's member was removed from it */
    data object GroupGone : SheetContent

    /** Nobody else is in the group yet */
    data object Alone : SheetContent

    /** Sharing on or off, and the members */
    data object Group : SheetContent

    data class Member(val memberId: String) : SheetContent

    /** The member's notifications, role and id, a page of the member's sheet */
    data class MemberSettings(val memberId: String) : SheetContent

    /** Who is at the spot of a group balloon tapped on the map */
    data class Spot(val memberIds: List<String>) : SheetContent

    /** The camera follows the member; the sheet goes down to the member's header, Follow on */
    data class Following(val memberId: String) : SheetContent
}

fun sheetContent(mapState: MapState, details: AGDetailsState): SheetContent {
    val groups = mapState.groups
    val selectedGroup = mapState.selectedGroup
    val members = details.members
    val selectedMemberId = details.selectedMemberId?.takeIf { members?.containsKey(it) == true }
    // members can leave while their spot is open
    val spotMemberIds =
        details.spotMemberIds?.filter { members?.containsKey(it) == true }?.takeIf { it.size >= 2 }
    return when {
        groups == null || (groups.isNotEmpty() && selectedGroup == null) -> SheetContent.Loading
        groups.isEmpty() -> SheetContent.NoGroups
        !selectedGroup!!.isMember || !selectedGroup.existsRemote -> SheetContent.GroupGone
        members == null || details.anonymousGroup == null -> SheetContent.Loading
        selectedMemberId != null && details.isMemberSettingsOpen ->
            SheetContent.MemberSettings(selectedMemberId)
        selectedMemberId != null && details.isFollowingSelectedMember ->
            SheetContent.Following(selectedMemberId)
        selectedMemberId != null -> SheetContent.Member(selectedMemberId)
        spotMemberIds != null -> SheetContent.Spot(spotMemberIds)
        members.size == 1 -> SheetContent.Alone
        else -> SheetContent.Group
    }
}

/**
 * Whether [next] opens the sheet. A new content does; following brings it down to the member's
 * header, and stopping leaves it there, since the user is looking at the map.
 */
fun opensSheet(previous: SheetContent?, next: SheetContent): Boolean =
    when (next) {
        is SheetContent.Following -> false
        is SheetContent.Member -> previous != SheetContent.Following(next.memberId)
        else -> true
    }

/**
 * One line about a member: how (moving) and how long ago, e.g. "Still · just now" or "On foot · 1
 * min ago". The place is shown apart, at the end of the row or in Last location. An old position
 * reads the same, with its age: the grey dot and avatar say it is old.
 */
@OptIn(ExperimentalTime::class)
fun memberStatus(member: AGMember, now: Instant, isAsking: Boolean = false): UiText {
    val record = member.lastLocationRecord ?: return UiText.Res(R.string.map_no_location_yet)
    val ago =
        if (isAsking && memberFreshness(member, now) != LastSeenFreshness.Live)
            UiText.Res(R.string.map_updating)
        else DateTimeUtils.formatRelative(record.timestamp.toInstant(TimeZone.UTC), now)
    val activity = record.activity.takeIf { it != UserActivity.Unknown }?.label
    return listOfNotNull(activity, ago).reduce { first, second ->
        UiText.Res(R.string.map_join_dot, first, second)
    }
}

/** The place the member's last position is in, if any */
fun memberPlace(member: AGMember, places: List<Place>): Place? =
    member.lastLocationRecord?.let { places.nearestContaining(it.coordinates) }

/** Whether the member's last position is recent, for the dot next to their status */
@OptIn(ExperimentalTime::class)
fun memberFreshness(member: AGMember, now: Instant): LastSeenFreshness =
    lastSeenFreshness(member.lastLocationRecord?.timestamp, now)

/** Who is inside each place, for the places that have someone in them */
fun occupiedPlaces(
    places: List<Place>,
    members: Collection<AGMember>,
): Map<Place, List<AGMember>> =
    members
        .mapNotNull { member ->
            member.lastLocationRecord
                ?.let { places.nearestContaining(it.coordinates) }
                ?.let { it to member }
        }
        .groupBy({ it.first }, { it.second })

/** Who is inside a place, this phone's member first, then by name */
internal fun youFirst(inside: List<AGMember>, myMemberId: String): List<AGMember> =
    inside.sortedWith(compareByDescending<AGMember> { it.id == myMemberId }.thenBy { it.name })

sealed interface PlaceDot {
    data class Avatar(val member: AGMember) : PlaceDot

    data class More(val count: Int) : PlaceDot
}

/** Who is inside a place in two dots at most: one or two avatars, or one avatar and "+N" */
internal fun placeDots(inside: List<AGMember>, myMemberId: String): List<PlaceDot> {
    val sorted = youFirst(inside, myMemberId)
    return if (sorted.size <= 2) sorted.map { PlaceDot.Avatar(it) }
    else listOf(PlaceDot.Avatar(sorted.first()), PlaceDot.More(sorted.size - 1))
}

/** Who is inside a place, as one line: "You're here", "Marco and Sara are here" */
internal fun whoIsHere(inside: List<AGMember>, myMemberId: String): UiText {
    val sorted = youFirst(inside, myMemberId)
    val names: List<Any> = sorted.map {
        if (it.id == myMemberId) UiText.Res(R.string.map_you) else it.name
    }
    return when (names.size) {
        1 ->
            if (sorted[0].id == myMemberId) UiText.Res(R.string.map_here_you)
            else UiText.Res(R.string.map_here_one, names[0])
        2 ->
            if (sorted[0].id == myMemberId) UiText.Res(R.string.map_here_two_you, names[1])
            else UiText.Res(R.string.map_here_two, names[0], names[1])
        else ->
            // "you" changes the verb in some languages: "Tu e Marco siete qui"
            if (sorted[0].id == myMemberId)
                UiText.Plural(
                    R.plurals.map_here_many_you,
                    names.size - 2,
                    listOf(names[1], names.size - 2),
                )
            else
                UiText.Plural(
                    R.plurals.map_here_many,
                    names.size - 2,
                    listOf(names[0], names[1], names.size - 2),
                )
    }
}

/** Whose link a member joined through, as "Anna's link"; null when they didn't join through one */
fun joinedThrough(member: AGMember, members: Map<String, AGMember>): UiText? {
    val inviterId = member.invitedByMemberId ?: return null
    return members[inviterId]?.let { UiText.Res(R.string.map_link_of, it.name) }
        ?: UiText.Res(R.string.map_a_link)
}
