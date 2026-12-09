package com.peppeosmio.lockate.ui.screens.map

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.domain.UserActivity
import com.peppeosmio.lockate.domain.anonymous_group.AGMember
import com.peppeosmio.lockate.ui.composables.CheckSwitch
import com.peppeosmio.lockate.ui.composables.MemberAvatar
import com.peppeosmio.lockate.ui.composables.NameLine
import com.peppeosmio.lockate.ui.composables.StatusLine
import com.peppeosmio.lockate.ui.screens.anonymous_group_details.LastSeenFreshness
import com.peppeosmio.lockate.ui.screens.anonymous_group_details.dotColor
import com.peppeosmio.lockate.utils.UiText
import com.peppeosmio.lockate.utils.friendlyDateTime
import com.peppeosmio.lockate.utils.friendlyDay
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** Avatar, name and status, the row both the member details and Following start with */
@Composable
private fun MemberTitle(
    member: AGMember,
    isMe: Boolean,
    status: UiText,
    freshness: LastSeenFreshness,
    onBack: () -> Unit,
) {
    Row(
        modifier = Modifier.padding(start = 4.dp, end = 16.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(
                Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.map_back_to_group),
            )
        }
        MemberAvatar(
            name = member.name,
            memberId = member.id,
            isMe = isMe,
            activity = member.lastLocationRecord?.activity ?: UserActivity.Unknown,
            paused = freshness == LastSeenFreshness.Stale,
            size = 48.dp,
        )
        Spacer(Modifier.size(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            NameLine(
                name = member.name,
                suffix = if (isMe) stringResource(R.string.map_you) else null,
                style = MaterialTheme.typography.titleLarge,
            )
            StatusLine(
                text = status.asString(),
                dotColor = freshness.dotColor(),
                modifier = Modifier.padding(top = 2.dp),
                maxLines = 2,
                battery = member.lastLocationRecord?.battery,
            )
        }
    }
}

/** Collapsed member details: who, and the actions that need the map (follow, open elsewhere) */
@Composable
fun MemberHeader(
    member: AGMember,
    isMe: Boolean,
    status: UiText,
    freshness: LastSeenFreshness,
    actions: MapSheetActions,
) {
    MemberTitle(member, isMe, status, freshness, onBack = actions.onBackToGroup)
    if (member.lastLocationRecord == null) return
    Row(
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (!isMe) {
            SheetAction(
                R.drawable.outline_navigation_24,
                stringResource(R.string.map_action_follow),
                main = true,
                actions.onFollow,
            )
        }
        SheetAction(R.drawable.outline_map_24, stringResource(R.string.map_action_maps)) {
            actions.onOpenInMaps(member)
        }
        SheetAction(R.drawable.outline_history_24, stringResource(R.string.map_history)) {
            actions.onOpenHistory(member.id)
        }
    }
}

/**
 * One of the buttons under the member's name: they share the row's width equally. Only the [main]
 * one, Follow, is tonal, so the accent marks one action and not the whole row
 */
@Composable
private fun RowScope.SheetAction(
    icon: Int,
    label: String,
    main: Boolean = false,
    onClick: () -> Unit,
) {
    val content: @Composable RowScope.() -> Unit = {
        Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.size(8.dp))
        Text(label, maxLines = 1)
    }
    val modifier = Modifier.weight(1f)
    val padding = PaddingValues(horizontal = 12.dp)
    if (main) {
        FilledTonalButton(onClick, modifier, contentPadding = padding, content = content)
    } else {
        OutlinedButton(onClick, modifier, contentPadding = padding, content = content)
    }
}

/** While following, the sheet stays collapsed on who is followed */
@Composable
fun FollowingHeader(
    member: AGMember,
    status: UiText,
    freshness: LastSeenFreshness,
    onBack: () -> Unit,
) {
    MemberTitle(member, isMe = false, status, freshness, onBack = onBack)
}

@OptIn(ExperimentalTime::class)
@Composable
fun MemberBody(
    member: AGMember,
    isMe: Boolean,
    isMuted: Boolean,
    canMakeAdmin: Boolean,
    joinedThrough: UiText?,
    now: Instant,
    actions: MapSheetActions,
    modifier: Modifier = Modifier,
) {
    val transparent = ListItemDefaults.colors(containerColor = Color.Transparent)
    Column(modifier = modifier) {
        HorizontalDivider(Modifier.padding(horizontal = 16.dp))
        if (!isMe) {
            ListItem(
                modifier =
                    Modifier.toggleable(
                        value = !isMuted,
                        role = Role.Switch,
                        onValueChange = { actions.onMuteMember(member.id, !it) },
                    ),
                colors = transparent,
                leadingContent = { Icon(Icons.Outlined.Notifications, contentDescription = null) },
                headlineContent = {
                    Text(stringResource(R.string.map_member_notifications, member.name))
                },
                supportingContent = {
                    Text(stringResource(R.string.map_member_notifications_hint))
                },
                trailingContent = { CheckSwitch(checked = !isMuted, onCheckedChange = null) },
            )
        }
        member.lastLocationRecord?.let { record ->
            ListItem(
                colors = transparent,
                leadingContent = { Icon(Icons.Outlined.Place, contentDescription = null) },
                headlineContent = { Text(stringResource(R.string.map_member_last_location)) },
                supportingContent = { Text(friendlyDateTime(record.timestamp, now).asString()) },
                trailingContent = {
                    IconButton(onClick = { actions.onCopyCoordinates(member) }) {
                        Icon(
                            painterResource(R.drawable.outline_content_copy_24),
                            contentDescription =
                                stringResource(R.string.map_member_copy_coordinates),
                        )
                    }
                },
            )
        }
        ListItem(
            colors = transparent,
            leadingContent = {
                Icon(painterResource(R.drawable.baseline_security_24), contentDescription = null)
            },
            headlineContent = {
                Text(
                    stringResource(
                        if (member.isAGAdmin) R.string.map_member_role_admin
                        else R.string.map_member_role_member
                    )
                )
            },
            supportingContent = {
                val joined = friendlyDay(member.createdAt, now)
                Text(
                    if (joinedThrough == null) {
                        stringResource(R.string.map_member_joined, joined.asString())
                    } else {
                        stringResource(
                            R.string.map_member_joined_through,
                            joined.asString(),
                            joinedThrough.asString(),
                        )
                    }
                )
            },
            trailingContent =
                if (canMakeAdmin) {
                    {
                        TextButton(onClick = { actions.onMakeAdmin(member.id) }) {
                            Text(stringResource(R.string.map_make_admin))
                        }
                    }
                } else null,
        )
        ListItem(
            colors = transparent,
            leadingContent = { Icon(Icons.Outlined.Info, contentDescription = null) },
            headlineContent = { Text(stringResource(R.string.map_member_id)) },
            supportingContent = {
                Text(member.id, maxLines = 1, overflow = TextOverflow.Ellipsis)
            },
            trailingContent = {
                IconButton(onClick = { actions.onCopyMemberId(member) }) {
                    Icon(
                        painterResource(R.drawable.outline_content_copy_24),
                        contentDescription = stringResource(R.string.map_member_copy_id),
                    )
                }
            },
        )
    }
}
