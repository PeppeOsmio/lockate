package com.peppeosmio.lockate.ui.screens.map

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalContentColor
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.domain.Battery
import com.peppeosmio.lockate.domain.UserActivity
import com.peppeosmio.lockate.domain.anonymous_group.AGMember
import com.peppeosmio.lockate.domain.anonymous_group.Place
import com.peppeosmio.lockate.ui.composables.BatteryIcon
import com.peppeosmio.lockate.ui.composables.CheckSwitch
import com.peppeosmio.lockate.ui.composables.MemberAvatar
import com.peppeosmio.lockate.ui.composables.NameLine
import com.peppeosmio.lockate.utils.UiText
import com.peppeosmio.lockate.utils.friendlyDateTime
import com.peppeosmio.lockate.utils.friendlyDay
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * Back, the member's avatar and what is under the name. The avatar starts at 56 dp, in line with
 * the text of the rows below.
 */
@Composable
private fun MemberTitle(
    member: AGMember,
    isMe: Boolean,
    onBack: () -> Unit,
    backDescription: String,
    text: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier.padding(start = 4.dp, end = 16.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(
                Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = backDescription,
            )
        }
        Spacer(Modifier.size(4.dp))
        MemberAvatar(
            name = member.name,
            memberId = member.id,
            isMe = isMe,
            activity = member.lastLocationRecord?.activity ?: UserActivity.Unknown,
            size = 48.dp,
        )
        Spacer(Modifier.size(16.dp))
        Column(modifier = Modifier.weight(1f)) { text() }
    }
}

/**
 * The top of the member's sheet, which stays up when the sheet is collapsed: who, and the actions
 * that need the map. Following shows the same, with Follow on.
 */
@Composable
fun MemberHeader(
    member: AGMember,
    isMe: Boolean,
    isFollowing: Boolean,
    status: UiText,
    actions: MapSheetActions,
) {
    MemberTitle(
        member,
        isMe,
        onBack = actions.onBackToGroup,
        backDescription = stringResource(R.string.map_back_to_group),
    ) {
        NameLine(
            name = member.name,
            suffix = if (isMe) stringResource(R.string.map_you) else null,
            style = MaterialTheme.typography.titleLarge,
        )
        Text(
            status.asString(),
            modifier = Modifier.padding(top = 2.dp),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
    if (member.lastLocationRecord == null) return
    Row(
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (!isMe) FollowButton(member.name, isFollowing, actions)
        SheetAction(R.drawable.outline_history_24, stringResource(R.string.map_history)) {
            actions.onOpenHistory(member.id)
        }
        SheetAction(R.drawable.outline_map_24, stringResource(R.string.map_action_maps)) {
            actions.onOpenInMaps(member)
        }
    }
}

/**
 * A toggle: tonal when off, filled when on, with the same label and icon, so the row keeps its
 * shape. A check would read as "done".
 */
@Composable
private fun RowScope.FollowButton(name: String, isFollowing: Boolean, actions: MapSheetActions) {
    val stopFollowing = stringResource(R.string.map_stop_following, name)
    val modifier =
        Modifier.weight(1f).semantics {
            selected = isFollowing
            if (isFollowing) contentDescription = stopFollowing
        }
    val content: @Composable RowScope.() -> Unit = {
        SheetActionContent(
            R.drawable.outline_navigation_24,
            stringResource(R.string.map_action_follow),
        )
    }
    if (isFollowing) {
        Button(
            onClick = actions.onStopFollowing,
            modifier = modifier,
            contentPadding = SHEET_ACTION_PADDING,
            content = content,
        )
    } else {
        FilledTonalButton(
            onClick = actions.onFollow,
            modifier = modifier,
            contentPadding = SHEET_ACTION_PADDING,
            content = content,
        )
    }
}

private val SHEET_ACTION_PADDING = PaddingValues(horizontal = 12.dp)

@Composable
private fun RowScope.SheetActionContent(icon: Int, label: String) {
    Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(18.dp))
    Spacer(Modifier.size(8.dp))
    Text(label, maxLines = 1)
}

/** One of the buttons under the member's name: they share the row's width equally */
@Composable
private fun RowScope.SheetAction(icon: Int, label: String, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier.weight(1f),
        contentPadding = SHEET_ACTION_PADDING,
    ) {
        SheetActionContent(icon, label)
    }
}

/** Under [MemberHeader]: where the member was last, and their settings */
@OptIn(ExperimentalTime::class)
@Composable
fun MemberBody(
    member: AGMember,
    place: Place?,
    now: Instant,
    actions: MapSheetActions,
    modifier: Modifier = Modifier,
) {
    val transparent = ListItemDefaults.colors(containerColor = Color.Transparent)
    Column(modifier = modifier) {
        HorizontalDivider(Modifier.padding(horizontal = 16.dp))
        member.lastLocationRecord?.let { record ->
            val time = friendlyDateTime(record.timestamp, now).asString()
            ListItem(
                colors = transparent,
                leadingContent = { Icon(Icons.Filled.Place, contentDescription = null) },
                headlineContent = { Text(stringResource(R.string.map_member_last_location)) },
                supportingContent = {
                    Text(
                        text =
                            buildAnnotatedString {
                                if (place != null) {
                                    withStyle(SpanStyle(fontWeight = FontWeight.Medium)) {
                                        append(place.name)
                                    }
                                    append(" · ")
                                }
                                append(time)
                            },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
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
            record.battery?.let { BatteryItem(it) }
        }
        ListItem(
            modifier = Modifier.clickable(onClick = actions.onOpenMemberSettings),
            colors = transparent,
            leadingContent = { Icon(Icons.Outlined.Settings, contentDescription = null) },
            headlineContent = { Text(stringResource(R.string.map_settings)) },
        )
    }
}

/** The member's battery when their last position was taken, in the error colour when it is low */
@Composable
private fun BatteryItem(battery: Battery) {
    val error = MaterialTheme.colorScheme.error
    ListItem(
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = {
            Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                BatteryIcon(
                    battery.level,
                    if (battery.isLow) error else LocalContentColor.current,
                    size = 24.dp,
                )
            }
        },
        headlineContent = { Text(stringResource(R.string.map_member_battery)) },
        supportingContent = {
            Text(
                stringResource(
                    if (battery.isCharging) R.string.map_member_battery_charging
                    else R.string.map_member_battery_level,
                    battery.level,
                ),
                color = if (battery.isLow) error else Color.Unspecified,
            )
        },
    )
}

/** The top of the member's settings, inside the same sheet: "Marco · Settings" */
@Composable
fun MemberSettingsHeader(
    member: AGMember,
    isMe: Boolean,
    onBack: () -> Unit,
) {
    MemberTitle(
        member,
        isMe,
        onBack = onBack,
        backDescription = stringResource(R.string.common_back),
    ) {
        NameLine(
            name = member.name,
            suffix = stringResource(R.string.map_settings),
            style = MaterialTheme.typography.titleLarge,
        )
    }
}

@OptIn(ExperimentalTime::class)
@Composable
fun MemberSettingsBody(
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
