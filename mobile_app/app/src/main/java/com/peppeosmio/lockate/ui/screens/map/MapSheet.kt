package com.peppeosmio.lockate.ui.screens.map

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.domain.UserActivity
import com.peppeosmio.lockate.domain.anonymous_group.AGMember
import com.peppeosmio.lockate.domain.anonymous_group.AnonymousGroup
import com.peppeosmio.lockate.ui.composables.MemberRow
import com.peppeosmio.lockate.ui.screens.anonymous_group_details.AGDetailsState
import com.peppeosmio.lockate.ui.screens.anonymous_group_details.LastSeenFreshness
import com.peppeosmio.lockate.ui.screens.anonymous_group_details.dotColor
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** What the user can do from the sheet, whatever it shows */
class MapSheetActions(
    val onCreateGroup: () -> Unit,
    val onJoinGroup: () -> Unit,
    val onRemoveGroup: () -> Unit,
    val onInvite: () -> Unit,
    val onSelectMember: (memberId: String) -> Unit,
    val onBackToGroup: () -> Unit,
    val onCloseSpot: () -> Unit,
    val onFollow: () -> Unit,
    val onStopFollowing: () -> Unit,
    val onOpenHistory: (memberId: String) -> Unit,
    val onOpenInMaps: (AGMember) -> Unit,
    val onCopyCoordinates: (AGMember) -> Unit,
    val onCopyMemberId: (AGMember) -> Unit,
    val onOpenMemberSettings: () -> Unit,
    val onCloseMemberSettings: () -> Unit,
    val onMakeAdmin: (memberId: String) -> Unit,
    val onMuteMember: (memberId: String, muted: Boolean) -> Unit,
)

// Under the last row; the sheet already keeps clear of the gesture bar
private val SHEET_BODY_BOTTOM_PADDING = 12.dp

/**
 * What stays up when the sheet is collapsed: the member's header, which following shows too. The
 * other contents collapse to the handle.
 */
@OptIn(ExperimentalTime::class)
@Composable
fun MapSheetPeek(
    content: SheetContent,
    details: AGDetailsState,
    now: Instant,
    actions: MapSheetActions,
) {
    val memberId =
        when (content) {
            is SheetContent.Member -> content.memberId
            is SheetContent.Following -> content.memberId
            else -> return
        }
    val member = details.members!![memberId]!!
    MemberHeader(
        member = member,
        isMe = member.id == details.anonymousGroup!!.memberId,
        isFollowing = content is SheetContent.Following,
        status =
            memberStatus(
                member,
                now,
                details.isAskingLocations && member.id != details.anonymousGroup.memberId,
            ),
        freshness = memberFreshness(member, now),
        actions = actions,
    )
}

/** The top of the sheet, under [MapSheetPeek]: what this screen is about */
@OptIn(ExperimentalTime::class)
@Composable
fun MapSheetHeader(
    content: SheetContent,
    selectedGroup: AnonymousGroup?,
    details: AGDetailsState,
    now: Instant,
    actions: MapSheetActions,
) {
    when (content) {
        SheetContent.Loading ->
            Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        SheetContent.NoGroups -> NoGroupsHeader(actions)
        SheetContent.GroupGone -> GroupGoneHeader(selectedGroup!!, actions)
        SheetContent.Alone -> AloneState(actions)
        is SheetContent.Spot ->
            SpotHeader(count = content.memberIds.size, onBack = actions.onCloseSpot)
        is SheetContent.MemberSettings -> {
            val member = details.members!![content.memberId]!!
            MemberSettingsHeader(
                member = member,
                isMe = member.id == details.anonymousGroup!!.memberId,
                freshness = memberFreshness(member, now),
                onBack = actions.onCloseMemberSettings,
            )
        }
        SheetContent.Group,
        is SheetContent.Member,
        is SheetContent.Following -> Unit
    }
}

/** The rest of the sheet, under [MapSheetHeader], for the contents that have more */
@OptIn(ExperimentalTime::class)
@Composable
fun MapSheetBody(
    content: SheetContent,
    details: AGDetailsState,
    now: Instant,
    actions: MapSheetActions,
) {
    // these all come with the group loaded
    if (
        content !is SheetContent.Group &&
            content !is SheetContent.Spot &&
            content !is SheetContent.Member &&
            content !is SheetContent.MemberSettings
    )
        return
    val group = details.anonymousGroup!!
    val members = details.members!!
    val scroll = Modifier.verticalScroll(rememberScrollState())
    when (content) {
        SheetContent.Group ->
            Column(scroll.padding(bottom = SHEET_BODY_BOTTOM_PADDING)) {
                MembersSection(group, details, now, actions)
            }
        is SheetContent.Spot ->
            Column(scroll.padding(bottom = SHEET_BODY_BOTTOM_PADDING)) {
                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                MemberRows(content.memberIds.map { members[it]!! }, group, details, now, actions)
            }
        is SheetContent.Member -> {
            val member = members[content.memberId]!!
            MemberBody(
                modifier = scroll.padding(bottom = SHEET_BODY_BOTTOM_PADDING),
                member = member,
                place = memberPlace(member, details.places),
                now = now,
                actions = actions,
            )
        }
        is SheetContent.MemberSettings -> {
            val member = members[content.memberId]!!
            MemberSettingsBody(
                modifier = scroll.padding(bottom = SHEET_BODY_BOTTOM_PADDING),
                member = member,
                isMe = member.id == group.memberId,
                isMuted = member.id in details.mutedMemberIds,
                canMakeAdmin =
                    group.memberIsAGAdmin && member.id != group.memberId && !member.isAGAdmin,
                joinedThrough = joinedThrough(member, members),
                now = now,
                actions = actions,
            )
        }
        else -> Unit
    }
}

/** [count] follows the title in a quieter colour, e.g. "Members · 3" */
@Composable
private fun SectionHeader(title: String, count: Int? = null, action: @Composable () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            modifier = Modifier.weight(1f),
            text =
                buildAnnotatedString {
                    append(title)
                    if (count != null) {
                        withStyle(
                            SpanStyle(
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.Normal,
                            )
                        ) {
                            append(" · $count")
                        }
                    }
                },
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
        )
        action()
    }
}

@OptIn(ExperimentalTime::class)
@Composable
private fun MembersSection(
    group: AnonymousGroup,
    details: AGDetailsState,
    now: Instant,
    actions: MapSheetActions,
) {
    SectionHeader(stringResource(R.string.map_members), count = details.members!!.size) {
        TextButton(onClick = actions.onInvite) {
            Icon(
                painterResource(R.drawable.baseline_person_add_24),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.size(8.dp))
            Text(stringResource(R.string.map_invite))
        }
    }
    val members =
        details.members!!
            .values
            .sortedWith(
                compareByDescending<AGMember> { it.id == group.memberId }
                    .thenBy { it.name.lowercase() }
            )
    MemberRows(members, group, details, now, actions)
}

/** One row per member, in the order given; a tap opens the member */
@OptIn(ExperimentalTime::class)
@Composable
private fun MemberRows(
    members: List<AGMember>,
    group: AnonymousGroup,
    details: AGDetailsState,
    now: Instant,
    actions: MapSheetActions,
) {
    for (member in members) {
        val isMe = member.id == group.memberId
        val freshness = memberFreshness(member, now)
        MemberRow(
            name = member.name,
            nameSuffix = if (isMe) stringResource(R.string.map_you) else null,
            memberId = member.id,
            supporting = memberStatus(member, now, details.isAskingLocations && !isMe).asString(),
            isMe = isMe,
            activity = member.lastLocationRecord?.activity ?: UserActivity.Unknown,
            paused = freshness == LastSeenFreshness.Stale,
            statusColor = freshness.dotColor(),
            battery = member.lastLocationRecord?.battery,
            onClick = { actions.onSelectMember(member.id) },
            trailing =
                memberPlace(member, details.places)?.let { place -> { PlaceChip(place.name) } },
        )
    }
}

/** The place a member is in, at the end of their row */
@Composable
private fun PlaceChip(name: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            Icons.Filled.Place,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.size(4.dp))
        Text(
            name,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The top of the sheet for the people at one spot, e.g. "2 people here" */
@Composable
private fun SpotHeader(count: Int, onBack: () -> Unit) {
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
        Spacer(Modifier.size(4.dp))
        Text(
            pluralStringResource(R.plurals.map_spot_people, count, count),
            style = MaterialTheme.typography.titleLarge,
        )
    }
}

@Composable
private fun SheetEmptyState(
    iconBackground: Color,
    iconGap: Dp,
    title: String,
    titleStyle: TextStyle,
    text: String,
    icon: @Composable () -> Unit,
    below: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier =
            Modifier.fillMaxWidth()
                .padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier.size(56.dp).clip(CircleShape).background(iconBackground),
            contentAlignment = Alignment.Center,
        ) {
            icon()
        }
        Spacer(Modifier.size(iconGap))
        Text(title, style = titleStyle, textAlign = TextAlign.Center)
        Spacer(Modifier.size(8.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        below()
    }
}

@Composable
private fun AloneState(actions: MapSheetActions) {
    SheetEmptyState(
        iconBackground = MaterialTheme.colorScheme.primaryContainer,
        iconGap = 16.dp,
        title = stringResource(R.string.map_alone_title),
        titleStyle = MaterialTheme.typography.titleMedium,
        text = stringResource(R.string.map_alone_text),
        icon = {
            Icon(
                painterResource(R.drawable.baseline_person_add_24),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        },
    ) {
        Spacer(Modifier.size(24.dp))
        Button(modifier = Modifier.fillMaxWidth(), onClick = actions.onInvite) {
            Icon(
                painterResource(R.drawable.baseline_person_add_24),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.size(8.dp))
            Text(stringResource(R.string.map_alone_invite))
        }
    }
}

@Composable
private fun NoGroupsHeader(actions: MapSheetActions) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            stringResource(R.string.map_nogroups_title),
            style = MaterialTheme.typography.titleLarge,
        )
        Text(
            stringResource(R.string.map_nogroups_text),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.size(4.dp))
        Button(modifier = Modifier.fillMaxWidth(), onClick = actions.onCreateGroup) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text(stringResource(R.string.map_nogroups_create))
        }
        FilledTonalButton(modifier = Modifier.fillMaxWidth(), onClick = actions.onJoinGroup) {
            Text(stringResource(R.string.map_nogroups_join))
        }
    }
}

@Composable
private fun GroupGoneHeader(group: AnonymousGroup, actions: MapSheetActions) {
    val error = MaterialTheme.colorScheme.error
    SheetEmptyState(
        iconBackground = MaterialTheme.colorScheme.errorContainer,
        iconGap = 8.dp,
        title =
            if (group.existsRemote) stringResource(R.string.map_gone_removed_title, group.name)
            else stringResource(R.string.map_gone_deleted_title, group.name),
        titleStyle = MaterialTheme.typography.titleLarge,
        text =
            if (group.existsRemote) stringResource(R.string.map_gone_removed_text)
            else stringResource(R.string.map_gone_deleted_text),
        icon = {
            Icon(
                painterResource(R.drawable.baseline_person_remove_24),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
            )
        },
    ) {
        Spacer(Modifier.size(16.dp))
        OutlinedButton(
            modifier = Modifier.fillMaxWidth().height(48.dp),
            onClick = actions.onRemoveGroup,
            border = BorderStroke(1.dp, error),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = error),
        ) {
            Text(stringResource(R.string.map_remove_from_phone))
        }
    }
}
