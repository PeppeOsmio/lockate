package com.peppeosmio.lockate.ui.screens.map

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.domain.anonymous_group.AnonymousGroup
import com.peppeosmio.lockate.exceptions.ConnectionSettingsNotFoundException
import com.peppeosmio.lockate.exceptions.LocalAGNotFoundException
import com.peppeosmio.lockate.exceptions.RemoteAGNotFoundException
import com.peppeosmio.lockate.exceptions.UnauthorizedException
import com.peppeosmio.lockate.platform_service.BatteryService
import com.peppeosmio.lockate.platform_service.LocationService
import com.peppeosmio.lockate.service.ConnectionEvent
import com.peppeosmio.lockate.service.ConnectionService
import com.peppeosmio.lockate.service.MapStyleService
import com.peppeosmio.lockate.service.PermissionsService
import com.peppeosmio.lockate.service.anonymous_group.AnonymousGroupEvent
import com.peppeosmio.lockate.service.anonymous_group.AnonymousGroupService
import com.peppeosmio.lockate.utils.ErrorInfo
import com.peppeosmio.lockate.utils.LockatePermission
import com.peppeosmio.lockate.utils.SnackbarErrorMessage
import com.peppeosmio.lockate.utils.UiText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class MapViewModel(
    private val connectionService: ConnectionService,
    private val anonymousGroupService: AnonymousGroupService,
    private val permissionsService: PermissionsService,
    private val mapStyleService: MapStyleService,
    private val locationService: LocationService,
    private val batteryService: BatteryService,
) : ViewModel() {

    private val _state = MutableStateFlow(MapState())
    val state: StateFlow<MapState> = _state.asStateFlow()
    private val _snackbarEvents = Channel<SnackbarErrorMessage>(Channel.BUFFERED)
    val snackbarEvents = _snackbarEvents.receiveAsFlow()
    // this phone has no server left, or never had one
    private val _noServerEvents = Channel<Unit>(Channel.BUFFERED)
    val noServerEvents = _noServerEvents.receiveAsFlow()
    private var loadGroupsJob: Job? = null
    private var verifyJob: Job? = null
    private val loadConnectionsJob: Job

    init {
        loadConnectionsJob = viewModelScope.launch { loadConnections() }
        viewModelScope.launch { collectConnectionEvents() }
        viewModelScope.launch { collectAGEvents() }
        viewModelScope.launch {
            locationService.locationEnabled().collect { isEnabled ->
                _state.update { it.copy(isLocationOff = !isEnabled) }
            }
        }
        viewModelScope.launch {
            batteryService.powerSaveOn().collect { isOn ->
                _state.update { it.copy(isPowerSaveOn = isOn) }
            }
        }
        viewModelScope.launch {
            mapStyleService.mapStyleUrls.collect { urls ->
                _state.update { it.copy(mapStyleUrls = urls) }
            }
        }
    }

    suspend fun hasNoServer(): Boolean = connectionService.listConnectionSettings().isEmpty()

    private suspend fun loadConnections() {
        val connections = connectionService.listConnectionSettings()
        if (connections.isEmpty()) {
            _noServerEvents.send(Unit)
            return
        }
        val selectedConnectionId =
            try {
                connectionService.getSelectedConnectionSettings().id
            } catch (e: ConnectionSettingsNotFoundException) {
                _snackbarEvents.trySend(
                    SnackbarErrorMessage(UiText.Res(R.string.map_error_no_connection_settings))
                )
                return
            }
        _state.update {
            it.copy(
                connections = connections.associateBy { connection -> connection.id!! },
                selectedConnectionId = selectedConnectionId,
            )
        }
        selectedConnectionId?.let { loadGroups(it) }
    }

    private suspend fun collectConnectionEvents() {
        connectionService.events.collect { event ->
            when (event) {
                is ConnectionEvent.ConnectionDeletedEvent -> {
                    val currentState = state.value
                    val connections = currentState.connections
                    if (connections == null || event.connectionId !in connections) {
                        return@collect
                    }
                    val newConnections = connections - event.connectionId
                    _state.update {
                        it.copy(connections = newConnections)
                    }
                    if (newConnections.isEmpty()) {
                        _noServerEvents.send(Unit)
                    } else if (event.connectionId == currentState.selectedConnectionId) {
                        selectConnection(newConnections.keys.first(), force = true)
                    }
                }
            }
        }
    }

    private suspend fun collectAGEvents() {
        anonymousGroupService.events.collect { event ->
            when (event) {
                is AnonymousGroupEvent.NewAnonymousGroupEvent -> {
                    if (
                        event.connectionId != state.value.selectedConnectionId ||
                            state.value.groups == null
                    ) {
                        return@collect
                    }
                    val created =
                        anonymousGroupService.getAGByInternalId(event.anonymousGroupInternalId)
                    _state.update { it.copy(groups = (it.groups ?: emptyList()) + created) }
                    selectGroup(created.internalId)
                }

                is AnonymousGroupEvent.DeleteAnonymousGroupEvent -> {
                    val groups = state.value.groups ?: return@collect
                    val remaining = groups.filterNot { it.id == event.anonymousGroupId }
                    if (remaining.size == groups.size) {
                        return@collect
                    }
                    _state.update { it.copy(groups = remaining) }
                    if (state.value.selectedGroup == null) {
                        selectGroup(pickInitialGroup(remaining, lastInternalId = null)?.internalId)
                    }
                }

                is AnonymousGroupEvent.RemoteAGDoesntExistEvent ->
                    updateGroup(event.anonymousGroupId) { it.copy(existsRemote = false) }

                is AnonymousGroupEvent.RemoteAGExistsEvent ->
                    updateGroup(event.anonymousGroupId) { it.copy(existsRemote = true) }

                is AnonymousGroupEvent.RemovedFromAnonymousGroupEvent ->
                    updateGroup(event.anonymousGroupId) { it.copy(isMember = false) }

                is AnonymousGroupEvent.ReaddedToAnonymousGroupEvent ->
                    updateGroup(event.anonymousGroupId) { it.copy(isMember = true) }

                is AnonymousGroupEvent.SendEnabledEvent ->
                    updateGroup(event.anonymousGroupId) { it.copy(sendLocation = true) }

                is AnonymousGroupEvent.SendDisabledEvent ->
                    updateGroup(event.anonymousGroupId) { it.copy(sendLocation = false) }

                else -> Unit
            }
        }
    }

    private fun updateGroup(
        anonymousGroupId: String,
        transform: (AnonymousGroup) -> AnonymousGroup,
    ) {
        _state.update { current ->
            current.copy(
                groups =
                    current.groups?.map { if (it.id == anonymousGroupId) transform(it) else it }
            )
        }
    }

    private fun loadGroups(connectionId: Long) {
        loadGroupsJob?.cancel()
        verifyJob?.cancel()
        loadGroupsJob = viewModelScope.launch {
            _state.update { it.copy(isServerUnreachable = false) }
            val groups =
                try {
                    anonymousGroupService.listLocalAnonymousGroups(connectionId)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _snackbarEvents.trySend(
                        SnackbarErrorMessage(
                            text = UiText.Res(R.string.map_error_get_local_groups),
                            errorInfo = ErrorInfo.fromException(e),
                        )
                    )
                    emptyList()
                }
            val initial =
                pickInitialGroup(groups, connectionService.getLastAGInternalId(connectionId))
            _state.update {
                it.copy(groups = groups, selectedGroupInternalId = initial?.internalId)
            }
            verifyGroups(connectionId)
        }
    }

    private suspend fun verifyGroups(connectionId: Long) {
        for (group in state.value.groups ?: return) {
            try {
                anonymousGroupService.verifyMemberAuth(
                    connectionSettingsId = connectionId,
                    anonymousGroupInternalId = group.internalId,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                when (e) {
                    is UnauthorizedException,
                    is RemoteAGNotFoundException -> Unit
                    else -> {
                        val errorInfo = ErrorInfo.fromException(e)
                        if (errorInfo.isConnectionError) {
                            _state.update { it.copy(isServerUnreachable = true) }
                        } else {
                            _snackbarEvents.trySend(
                                SnackbarErrorMessage(
                                    text = UiText.Res(R.string.error_connection),
                                    errorInfo = errorInfo,
                                )
                            )
                        }
                        return
                    }
                }
            }
        }
    }

    fun retryServer() {
        val connectionId = state.value.selectedConnectionId ?: return
        verifyJob?.cancel()
        verifyJob = viewModelScope.launch {
            _state.update { it.copy(isServerUnreachable = false) }
            verifyGroups(connectionId)
        }
    }

    fun selectConnection(connectionId: Long, force: Boolean = false) {
        if (!force && connectionId == state.value.selectedConnectionId) {
            return
        }
        _state.update {
            it.copy(
                selectedConnectionId = connectionId,
                groups = null,
                selectedGroupInternalId = null,
                isGroupPickerOpen = false,
                groupQuery = "",
                // it was about the previous server
                dialogError = null,
            )
        }
        viewModelScope.launch { connectionService.saveSelectedConnectionSettingsId(connectionId) }
        loadGroups(connectionId)
    }

    fun selectGroup(anonymousGroupInternalId: Long?) {
        val connectionId = state.value.selectedConnectionId ?: return
        _state.update {
            it.copy(
                selectedGroupInternalId = anonymousGroupInternalId,
                isGroupPickerOpen = false,
                groupQuery = "",
            )
        }
        if (anonymousGroupInternalId != null) {
            viewModelScope.launch {
                connectionService.saveLastAGInternalId(connectionId, anonymousGroupInternalId)
            }
        }
    }

    /**
     * Shows the group, switching server if it is on another one: what a tapped notification asks.
     * Runs in the caller's scope, so a newer tap cancels it. Returns whether the group's members
     * will show: false for a group gone from the phone since, left or deleted for everyone, which
     * is not opened.
     */
    suspend fun showGroup(anonymousGroupInternalId: Long): Boolean {
        // the server loaded at start would otherwise replace the one picked here
        loadConnectionsJob.join()
        val group =
            try {
                anonymousGroupService.getAGByInternalId(anonymousGroupInternalId)
            } catch (e: LocalAGNotFoundException) {
                return false
            }
        if (!group.isMember || !group.existsRemote) return false
        // loading a server's groups opens its last group, so this one is opened however the
        // groups are still loading
        connectionService.saveLastAGInternalId(group.connectionId, group.internalId)
        val current = state.value
        if (current.selectedConnectionId == group.connectionId && current.groups != null) {
            selectGroup(group.internalId)
        } else {
            selectConnection(group.connectionId, force = true)
        }
        return true
    }

    fun removeLocalGroup() {
        val group = state.value.selectedGroup ?: return
        viewModelScope.launch {
            _state.update { it.copy(showLoadingOverlay = true) }
            try {
                anonymousGroupService.deleteLocalAnonymousGroup(group)
            } catch (e: Exception) {
                _snackbarEvents.trySend(
                    SnackbarErrorMessage(
                        text = UiText.Res(R.string.map_error_remove_group),
                        errorInfo = ErrorInfo.fromException(e),
                    )
                )
            }
            _state.update { it.copy(showLoadingOverlay = false) }
        }
    }

    /** Reloads the servers, which may have been edited, and their group counts */
    fun refreshServers() {
        viewModelScope.launch {
            val connections = connectionService.listConnectionSettings()
            val groupCounts = connectionService.countGroupsByServer()
            _state.update {
                it.copy(
                    connections = connections.associateBy { connection -> connection.id!! },
                    groupCounts = groupCounts,
                )
            }
        }
    }

    fun openGroupPicker() {
        _state.update { it.copy(isGroupPickerOpen = true) }
        viewModelScope.launch {
            val counts = anonymousGroupService.countMembers()
            _state.update { it.copy(memberCounts = counts) }
        }
    }

    fun closeGroupPicker() {
        _state.update { it.copy(isGroupPickerOpen = false, groupQuery = "") }
    }

    fun setGroupQuery(query: String) {
        _state.update { it.copy(groupQuery = query) }
    }

    private var hasPromptedPermissions = false

    /** Reads the permissions again, and whether any group on any server shares */
    fun refreshPermissions() {
        _state.update {
            it.copy(
                canShare = permissionsService.canShare(),
                isBatteryRestricted =
                    !permissionsService.isGranted(LockatePermission.UnrestrictedBattery),
            )
        }
        viewModelScope.launch {
            val anyGroupShares = anonymousGroupService.isAnyGroupSharing()
            _state.update { it.copy(anyGroupShares = anyGroupShares) }
        }
    }

    /**
     * Whether to open the Permissions screen by itself: once per launch, when the group shares but
     * the location permissions are missing (e.g. a group just created on a new phone)
     */
    fun shouldPromptPermissions(): Boolean {
        val group = state.value.selectedGroup ?: return false
        if (hasPromptedPermissions || !group.sendLocation || permissionsService.canShare()) {
            return false
        }
        hasPromptedPermissions = true
        return true
    }

    fun showSnackbar(message: SnackbarErrorMessage) {
        _snackbarEvents.trySend(message)
    }

    fun showErrorDialog(error: SnackbarErrorMessage) {
        _state.update { it.copy(dialogError = error) }
    }

    fun hideErrorDialog() {
        _state.update { it.copy(dialogError = null) }
    }
}
