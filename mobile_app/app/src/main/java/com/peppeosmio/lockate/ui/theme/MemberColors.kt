package com.peppeosmio.lockate.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import com.peppeosmio.lockate.domain.anonymous_group.AGMember

/** The colour slot of each member of the group on screen, provided by the screens of a group */
val LocalMemberColorSlots = staticCompositionLocalOf<Map<String, Int>> { emptyMap() }

/**
 * A slot for each of [members], by the order they joined (their id breaks a tie). Every phone sees
 * the same members, so every phone gives the same colours, and a new member never changes the
 * colour of the others. Only a member leaving moves the ones that joined after them.
 */
fun memberColorSlots(members: Collection<AGMember>): Map<String, Int> =
    members.sortedWith(compareBy({ it.createdAt }, { it.id })).withIndex().associate {
        (slot, member) ->
        member.id to slot
    }

/**
 * [memberColorSlots], worked out again only when someone joins or leaves, not at each position of a
 * member, which is when the list of members is replaced.
 */
@Composable
fun rememberMemberColorSlots(members: Collection<AGMember>): Map<String, Int> {
    val joined = members.map { it.id to it.createdAt }
    return remember(joined) { memberColorSlots(members) }
}

@Composable
fun memberColor(memberId: String, isMe: Boolean = false) =
    LockateTheme.colors.member(memberId, LocalMemberColorSlots.current, isMe)
