package com.peppeosmio.lockate.ui.screens.group_settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.domain.anonymous_group.AnonymousGroup
import com.peppeosmio.lockate.ui.composables.CheckSwitch
import com.peppeosmio.lockate.ui.composables.PreviewSurface
import com.peppeosmio.lockate.ui.composables.ThemePreviews
import com.peppeosmio.lockate.ui.screens.map.DeleteGroupDialog
import com.peppeosmio.lockate.ui.screens.map.LeaveGroupDialog
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun GroupSettingsScreen(
    anonymousGroupInternalId: Long,
    navigateBack: () -> Unit,
    navigateToPermissions: () -> Unit,
    navigateToMap: () -> Unit,
    viewModel: GroupSettingsViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(anonymousGroupInternalId) { viewModel.load(anonymousGroupInternalId) }
    LaunchedEffect(Unit) {
        viewModel.snackbarEvents.collect {
            snackbarHostState.showSnackbar(it.text.resolve(context))
        }
    }
    LaunchedEffect(Unit) { viewModel.closeEvents.collect { navigateToMap() } }
    LifecycleResumeEffect(viewModel) {
        viewModel.refreshPermissions()
        onPauseOrDispose {}
    }

    val group = state.group
    if (group != null && state.showLeaveDialog) {
        LeaveGroupDialog(
            groupName = group.name,
            onConfirm = viewModel::leave,
            onDismiss = { viewModel.showLeaveDialog(false) },
        )
    }
    if (group != null && state.showDeleteDialog) {
        DeleteGroupDialog(
            groupName = group.name,
            membersCount = state.membersCount,
            onConfirm = viewModel::delete,
            onDismiss = { viewModel.showDeleteDialog(false) },
        )
    }
    if (state.isWorking) {
        Dialog(onDismissRequest = {}) { CircularProgressIndicator() }
    }

    GroupSettingsContent(
        group = group,
        canShare = state.canShare,
        snackbarHostState = snackbarHostState,
        onBack = navigateBack,
        onSendLocationChange = { send ->
            if (send && !state.canShare) navigateToPermissions()
            else viewModel.setSendLocation(send)
        },
        onSendPlaceEventsChange = viewModel::setSendPlaceEvents,
        onNotificationsChange = { on -> viewModel.setNotificationsMuted(!on) },
        onLeave = { viewModel.showLeaveDialog(true) },
        onDelete = { viewModel.showDeleteDialog(true) },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GroupSettingsContent(
    group: AnonymousGroup?,
    canShare: Boolean,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onSendLocationChange: (Boolean) -> Unit,
    onSendPlaceEventsChange: (Boolean) -> Unit,
    onNotificationsChange: (Boolean) -> Unit,
    onLeave: () -> Unit,
    onDelete: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.groups_settings_title))
                        group?.let {
                            Text(
                                it.name,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.common_back),
                        )
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { paddingValues ->
        if (group == null) {
            Box(
                Modifier.fillMaxSize().padding(paddingValues),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }
        // leave and delete sit at the bottom, and the page still scrolls with large text
        BoxWithConstraints(Modifier.fillMaxSize().padding(paddingValues)) {
            GroupSettingsList(
                group = group,
                canShare = canShare,
                minHeight = maxHeight,
                onSendLocationChange = onSendLocationChange,
                onSendPlaceEventsChange = onSendPlaceEventsChange,
                onNotificationsChange = onNotificationsChange,
                onLeave = onLeave,
                onDelete = onDelete,
            )
        }
    }
}

@Composable
private fun GroupSettingsList(
    group: AnonymousGroup,
    canShare: Boolean,
    minHeight: Dp,
    onSendLocationChange: (Boolean) -> Unit,
    onSendPlaceEventsChange: (Boolean) -> Unit,
    onNotificationsChange: (Boolean) -> Unit,
    onLeave: () -> Unit,
    onDelete: () -> Unit,
) {
    Column(Modifier.verticalScroll(rememberScrollState()).heightIn(min = minHeight)) {
        Spacer(Modifier.size(8.dp))
        SwitchRow(
            icon =
                painterResource(
                    if (group.sendLocation) R.drawable.outline_location_searching_24
                    else R.drawable.outline_location_disabled_24
                ),
            highlighted = group.sendLocation,
            title = stringResource(R.string.groups_settings_share_location),
            supporting =
                if (group.sendLocation && !canShare)
                    stringResource(R.string.groups_settings_share_waiting)
                else stringResource(R.string.groups_settings_share_everyone, group.name),
            checked = group.sendLocation,
            onCheckedChange = onSendLocationChange,
        )
        SwitchRow(
            icon = painterResource(R.drawable.baseline_radio_button_checked_24),
            title = stringResource(R.string.groups_settings_place_events),
            supporting = stringResource(R.string.groups_settings_place_events_body),
            checked = group.sendPlaceEvents,
            onCheckedChange = onSendPlaceEventsChange,
        )
        SwitchRow(
            icon =
                if (group.notificationsMuted)
                    painterResource(R.drawable.outline_notifications_off_24)
                else rememberVectorPainter(Icons.Default.Notifications),
            title = stringResource(R.string.groups_settings_notifications, group.name),
            supporting = stringResource(R.string.groups_settings_notifications_body),
            checked = !group.notificationsMuted,
            onCheckedChange = onNotificationsChange,
        )
        Spacer(Modifier.weight(1f))
        HorizontalDivider(Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        ListItem(
            modifier = Modifier.clickable(onClick = onLeave),
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            leadingContent = {
                Icon(painterResource(R.drawable.outline_logout_24), contentDescription = null)
            },
            headlineContent = { Text(stringResource(R.string.groups_settings_leave)) },
        )
        if (group.memberIsAGAdmin) {
            val error = MaterialTheme.colorScheme.error
            ListItem(
                modifier = Modifier.clickable(onClick = onDelete),
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                leadingContent = {
                    Icon(Icons.Default.Delete, contentDescription = null, tint = error)
                },
                headlineContent = {
                    Text(stringResource(R.string.groups_settings_delete), color = error)
                },
                supportingContent = { Text(stringResource(R.string.groups_settings_delete_body)) },
            )
        }
        Spacer(Modifier.size(16.dp))
    }
}

/** A setting with a switch; the whole row toggles it */
@Composable
private fun SwitchRow(
    icon: Painter,
    title: String,
    supporting: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    highlighted: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    ListItem(
        modifier =
            Modifier.toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            ),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = {
            Box(
                modifier =
                    Modifier.size(40.dp)
                        .clip(CircleShape)
                        .background(
                            if (highlighted) scheme.primaryContainer else scheme.secondaryContainer
                        ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = icon,
                    contentDescription = null,
                    tint =
                        if (highlighted) scheme.onPrimaryContainer else scheme.onSecondaryContainer,
                )
            }
        },
        headlineContent = { Text(title) },
        supportingContent = { Text(supporting) },
        trailingContent = { CheckSwitch(checked = checked, onCheckedChange = null) },
    )
}

@ThemePreviews
@Composable
private fun GroupSettingsPreview() {
    PreviewSurface {
        GroupSettingsContent(
            group = previewGroup,
            canShare = true,
            snackbarHostState = remember { SnackbarHostState() },
            onBack = {},
            onSendLocationChange = {},
            onSendPlaceEventsChange = {},
            onNotificationsChange = {},
            onLeave = {},
            onDelete = {},
        )
    }
}

private val previewGroup =
    AnonymousGroup(
        internalId = 1,
        id = "g",
        name = "Family",
        createdAt = kotlinx.datetime.LocalDateTime(2026, 1, 1, 0, 0),
        joinedAt = kotlinx.datetime.LocalDateTime(2026, 1, 1, 0, 0),
        memberName = "Giulia",
        memberId = "m",
        memberToken = ByteArray(0),
        memberIsAGAdmin = true,
        isMember = true,
        existsRemote = true,
        sendLocation = true,
        sendPlaceEvents = false,
        notificationsMuted = false,
        key = ByteArray(0),
        connectionId = 1,
    )
