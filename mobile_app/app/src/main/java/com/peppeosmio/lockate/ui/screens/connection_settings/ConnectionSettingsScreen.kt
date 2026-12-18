package com.peppeosmio.lockate.ui.screens.connection_settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.domain.anonymous_group.AnonymousGroup
import com.peppeosmio.lockate.ui.composables.ErrorDialog
import com.peppeosmio.lockate.ui.composables.FormField
import com.peppeosmio.lockate.ui.composables.MemberAvatar
import com.peppeosmio.lockate.ui.routes.ServerScreenMode
import com.peppeosmio.lockate.ui.screens.join_anonymous_group.NewServerInvite
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel

// long enough to read "Already added" before the map opens on that server
private val NOTICE_BEFORE_NAVIGATING = 1200.milliseconds

/** Adding a server or editing one: the same fields, two framings */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConnectionSettingsScreen(
    mode: ServerScreenMode,
    connectionId: Long?,
    invite: NewServerInvite?,
    navigateToHome: () -> Unit,
    navigateToJoin: (link: String) -> Unit,
    navigateBack: () -> Unit,
    viewModel: ConnectionSettingsViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(mode, connectionId) { viewModel.load(mode, connectionId, invite) }
    ServerEvents(
        viewModel = viewModel,
        snackbarHostState = snackbarHostState,
        navigateToHome = navigateToHome,
        navigateToJoin = navigateToJoin,
        navigateBack = navigateBack,
    )

    state.dialogError?.let { ErrorDialog(it, onDismiss = viewModel::hideErrorDialog) }
    if (state.showRemoveDialog) {
        RemoveServerDialog(
            serverName = state.savedName,
            groups = state.groups,
            onConfirm = viewModel::remove,
            onDismiss = viewModel::cancelRemove,
        )
    }

    Scaffold(
        topBar = { ServerTopBar(state, navigateBack = navigateBack, onSave = viewModel::connect) },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        if (state.isLoading) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }
        val scrollState = rememberScrollState()
        val imeVisible = WindowInsets.isImeVisible
        // Connect sits under the fields: show it when the keyboard opens. Edit saves from the top
        // bar
        // keyed on maxValue too, which grows while the keyboard slides in
        LaunchedEffect(imeVisible, scrollState.maxValue) {
            if (imeVisible && mode != ServerScreenMode.Edit) {
                scrollState.animateScrollTo(scrollState.maxValue)
            }
        }
        Column(
            modifier =
                Modifier.fillMaxSize()
                    .padding(padding)
                    // the scaffold already pads for the navigation bar, which the keyboard covers
                    .consumeWindowInsets(padding)
                    .imePadding()
        ) {
            Column(
                modifier =
                    Modifier.fillMaxSize().verticalScroll(scrollState).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (state.inviteLink != null) {
                    Text(
                        stringResource(R.string.settings_server_invite_notice),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                ServerFields(state, viewModel)
                if (mode == ServerScreenMode.Edit) EditExtras(state)
                Footer(state, onConnect = viewModel::connect, onRemove = viewModel::askToRemove)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ServerTopBar(
    state: ConnectionSettingsState,
    navigateBack: () -> Unit,
    onSave: () -> Unit,
) {
    TopAppBar(
        title = {
            Text(
                if (state.mode == ServerScreenMode.Edit) state.savedName
                else stringResource(R.string.settings_server_add_title)
            )
        },
        navigationIcon = {
            IconButton(onClick = navigateBack) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.common_back),
                )
            }
        },
        actions = {
            if (state.mode == ServerScreenMode.Edit) {
                TextButton(onClick = onSave, enabled = !state.isWorking) {
                    Text(stringResource(R.string.common_save))
                }
            }
        },
    )
}

/**
 * What the server screen's view model asks the screen to do: go on after connecting, or show what
 * went wrong
 */
@Composable
fun ServerEvents(
    viewModel: ConnectionSettingsViewModel,
    snackbarHostState: SnackbarHostState,
    navigateToHome: () -> Unit,
    navigateToJoin: (link: String) -> Unit,
    navigateBack: () -> Unit,
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    LaunchedEffect(true) { viewModel.navigateToJoinEvents.collect { navigateToJoin(it) } }
    LaunchedEffect(true) {
        viewModel.navigateHomeEvents.collect { notice ->
            if (notice != null) {
                val text = notice.resolve(context)
                coroutineScope.launch { snackbarHostState.showSnackbar(text) }
                delay(NOTICE_BEFORE_NAVIGATING)
            }
            navigateToHome()
        }
    }
    LaunchedEffect(true) { viewModel.navigateBackEvents.collect { navigateBack() } }
    LaunchedEffect(true) {
        viewModel.snackbarEvents.collect { message ->
            if (message.errorInfo != null) {
                viewModel.showErrorDialog(message)
            } else {
                snackbarHostState.showSnackbar(
                    message = message.text.resolve(context),
                    withDismissAction = true,
                )
            }
        }
    }
}

/** Name, address and API key */
@Composable
fun ServerFields(state: ConnectionSettingsState, viewModel: ConnectionSettingsViewModel) {
    FormField(
        value = state.name,
        onValueChange = viewModel::onNameChanged,
        label = stringResource(R.string.settings_server_name),
        supportingText = stringResource(R.string.settings_server_name_hint),
        enabled = !state.isWorking,
    )
    FormField(
        value = state.url,
        onValueChange = viewModel::onUrlChanged,
        label = stringResource(R.string.settings_server_address),
        enabled = !state.isWorking,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
    )
    FormField(
        value = state.apiKey,
        onValueChange = viewModel::onApiKeyChanged,
        label =
            stringResource(
                if (state.mode == ServerScreenMode.Edit) R.string.settings_server_api_key
                else R.string.settings_server_api_key_optional
            ),
        supportingText = stringResource(R.string.settings_server_api_key_hint),
        password = true,
        enabled = !state.isWorking,
    )
}

@Composable
private fun EditExtras(state: ConnectionSettingsState) {
    if (state.groups.isNotEmpty()) {
        Text(
            stringResource(R.string.settings_server_groups),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 16.dp),
        )
        for (group in state.groups) {
            ListItem(
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                leadingContent = { MemberAvatar(name = group.name, memberId = group.id) },
                headlineContent = { Text(group.name) },
                supportingContent = {
                    val members = state.memberCounts[group.id] ?: 0
                    Text(
                        pluralStringResource(
                            if (group.sendLocation) R.plurals.settings_server_group_sharing
                            else R.plurals.settings_server_group_not_sharing,
                            members,
                            members,
                        )
                    )
                },
            )
        }
    }
    state.versionLabel?.let {
        Text(
            it.asString(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

@Composable
private fun Footer(state: ConnectionSettingsState, onConnect: () -> Unit, onRemove: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (state.mode == ServerScreenMode.Edit) {
            OutlinedButton(
                modifier = Modifier.fillMaxWidth().height(48.dp),
                onClick = onRemove,
                enabled = !state.isWorking,
                colors =
                    ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    ),
            ) {
                Icon(Icons.Default.Delete, contentDescription = null, Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.settings_server_remove))
            }
        }
        if (state.mode != ServerScreenMode.Edit) {
            Button(
                modifier = Modifier.fillMaxWidth().height(48.dp),
                onClick = onConnect,
                enabled = !state.isWorking,
            ) {
                Text(
                    stringResource(
                        when {
                            state.isWorking -> R.string.settings_server_connecting
                            state.inviteLink != null -> R.string.settings_server_connect_join
                            else -> R.string.settings_server_connect
                        }
                    )
                )
            }
        }
    }
}

@Composable
private fun RemoveServerDialog(
    serverName: String,
    groups: List<AnonymousGroup>,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        title = { Text(stringResource(R.string.settings_server_remove_title, serverName)) },
        text = {
            Text(
                stringResource(
                    if (groups.isEmpty()) R.string.settings_server_remove_dialog_none
                    else R.string.settings_server_remove_dialog_groups
                )
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors =
                    ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) {
                Text(stringResource(R.string.common_remove))
            }
        },
        onDismissRequest = onDismiss,
    )
}
