package com.peppeosmio.lockate.ui.screens.connection_settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.domain.Connection
import com.peppeosmio.lockate.domain.ServerUrl
import com.peppeosmio.lockate.exceptions.InvalidApiKeyException
import com.peppeosmio.lockate.exceptions.ServerAlreadyAddedException
import com.peppeosmio.lockate.service.ConnectionService
import com.peppeosmio.lockate.service.anonymous_group.AnonymousGroupService
import com.peppeosmio.lockate.service.version.apiCompatibility
import com.peppeosmio.lockate.service.version.incompatibilityMessage
import com.peppeosmio.lockate.service.version.serverVersionLabel
import com.peppeosmio.lockate.ui.routes.ServerScreenMode
import com.peppeosmio.lockate.ui.screens.join_anonymous_group.NewServerInvite
import com.peppeosmio.lockate.utils.ErrorHandler
import com.peppeosmio.lockate.utils.ErrorInfo
import com.peppeosmio.lockate.utils.SnackbarErrorMessage
import com.peppeosmio.lockate.utils.UiText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class ConnectionSettingsViewModel(
    private val connectionService: ConnectionService,
    private val anonymousGroupService: AnonymousGroupService,
) : ViewModel() {

    private val _state = MutableStateFlow(ConnectionSettingsState())
    val state: StateFlow<ConnectionSettingsState> = _state
    private val _snackbarEvents = Channel<SnackbarErrorMessage>(Channel.BUFFERED)
    val snackbarEvents = _snackbarEvents.receiveAsFlow()

    // after adding a server, or picking the one already saved, the map opens on it; the message
    // says why when it isn't a new server
    private val _navigateHomeEvents = Channel<UiText?>(Channel.BUFFERED)
    val navigateHomeEvents = _navigateHomeEvents.receiveAsFlow()

    // after adding the server of an invite link: the join goes on with that link
    private val _navigateToJoinEvents = Channel<String>(Channel.BUFFERED)
    val navigateToJoinEvents = _navigateToJoinEvents.receiveAsFlow()

    // after saving or removing the server being edited
    private val _navigateBackEvents = Channel<Unit>(Channel.BUFFERED)
    val navigateBackEvents = _navigateBackEvents.receiveAsFlow()

    private var connectionId: Long? = null
    private var loaded = false

    fun load(mode: ServerScreenMode, connectionId: Long?, invite: NewServerInvite? = null) {
        if (loaded) return
        loaded = true
        this.connectionId = connectionId
        _state.update { it.copy(mode = mode) }
        invite?.let(::applyInvite)
        if (mode != ServerScreenMode.Edit || connectionId == null) {
            _state.update { it.copy(isLoading = false) }
            return
        }
        viewModelScope.launch {
            try {
                val connection = connectionService.getConnectionSettingsById(connectionId)
                val groups =
                    anonymousGroupService.listLocalAnonymousGroups(connectionId).sortedBy {
                        it.name.lowercase()
                    }
                val counts = anonymousGroupService.countMembers()
                val memberCounts = groups.associate { it.id to (counts[it.internalId] ?: 0) }
                _state.update {
                    it.copy(
                        isLoading = false,
                        savedName = connection.name,
                        name = connection.name,
                        isNameEdited = true,
                        url = connection.url,
                        apiKey = connection.apiKey ?: "",
                        groups = groups,
                        memberCounts = memberCounts,
                    )
                }
                loadVersionLabel(connection)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(isLoading = false) }
                _snackbarEvents.trySend(
                    SnackbarErrorMessage(
                        UiText.Res(R.string.settings_server_error_load),
                        ErrorInfo.fromException(e),
                    )
                )
            }
        }
    }

    private suspend fun loadVersionLabel(connection: Connection) {
        val label =
            try {
                serverVersionLabel(
                    connectionService.getServerVersion(connection.url, connection.apiKey)
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                return
            }
        _state.update { it.copy(versionLabel = label) }
    }

    /** The server of an invite link this phone doesn't have yet: connecting goes on to join */
    fun applyInvite(invite: NewServerInvite) {
        _state.update {
            it.copy(
                url = invite.server,
                name = if (it.isNameEdited) it.name else ServerUrl.host(invite.server).orEmpty(),
                inviteLink = invite.link,
            )
        }
    }

    fun onNameChanged(name: String) {
        _state.update { it.copy(name = name, isNameEdited = true) }
    }

    fun onUrlChanged(url: String) {
        _state.update {
            it.copy(
                url = url,
                name = if (it.isNameEdited) it.name else ServerUrl.host(url).orEmpty(),
            )
        }
    }

    fun onApiKeyChanged(apiKey: String) {
        _state.update { it.copy(apiKey = apiKey) }
    }

    /** Checks the server and the API key, then adds the server or saves the one being edited */
    fun connect() {
        val current = state.value
        if (current.isWorking) return
        if (current.url.isBlank()) {
            _snackbarEvents.trySend(
                SnackbarErrorMessage(UiText.Res(R.string.settings_server_error_address))
            )
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(isWorking = true) }
            val connection = checkServer(current)
            if (connection == null) {
                _state.update { it.copy(isWorking = false) }
                return@launch
            }
            try {
                if (current.mode == ServerScreenMode.Edit) {
                    connectionService.updateConnection(connection)
                    _navigateBackEvents.trySend(Unit)
                } else {
                    val saved = connectionService.saveConnectionSettings(connection)
                    connectionService.saveSelectedConnectionSettingsId(saved.id!!)
                    current.inviteLink?.let { _navigateToJoinEvents.trySend(it) }
                        ?: _navigateHomeEvents.trySend(null)
                }
            } catch (e: ServerAlreadyAddedException) {
                if (current.mode == ServerScreenMode.Edit) {
                    _snackbarEvents.trySend(
                        SnackbarErrorMessage(UiText.Res(R.string.settings_server_error_duplicate))
                    )
                } else {
                    connectionService.saveSelectedConnectionSettingsId(e.connectionId)
                    current.inviteLink?.let { _navigateToJoinEvents.trySend(it) }
                        ?: _navigateHomeEvents.trySend(
                            UiText.Res(R.string.settings_server_already_added)
                        )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _snackbarEvents.trySend(
                    SnackbarErrorMessage(
                        UiText.Res(R.string.settings_server_error_save),
                        ErrorInfo.fromException(e),
                    )
                )
            }
            _state.update { it.copy(isWorking = false) }
        }
    }

    /**
     * The server to save, once it answers with our API and accepts the API key; null after telling
     * the user why not.
     */
    private suspend fun checkServer(current: ConnectionSettingsState): Connection? {
        val url = ServerUrl.normalize(current.url)
        // First, as a server speaking another API may not have the other endpoints below
        val compatibility = ErrorHandler.runAndHandleException {
            apiCompatibility(connectionService.getServerVersion(url, null)?.apis)
        }
        if (compatibility.errorInfo != null) {
            _snackbarEvents.trySend(
                SnackbarErrorMessage(
                    UiText.Res(R.string.settings_server_error_reach),
                    errorInfo = compatibility.errorInfo,
                )
            )
            return null
        }
        incompatibilityMessage(compatibility.value!!)?.let { message ->
            _snackbarEvents.trySend(SnackbarErrorMessage(message))
            return null
        }
        val required = ErrorHandler.runAndHandleException {
            connectionService.checkRequireApiKey(url)
        }
        if (required.errorInfo != null) {
            _snackbarEvents.trySend(
                SnackbarErrorMessage(
                    UiText.Res(R.string.settings_server_error_reach),
                    errorInfo = required.errorInfo,
                )
            )
            return null
        }
        val apiKey = current.apiKey.trim().ifEmpty { null }
        if (required.value!! && apiKey == null) {
            _snackbarEvents.trySend(
                SnackbarErrorMessage(UiText.Res(R.string.settings_server_error_needs_key))
            )
            return null
        }
        val connection =
            Connection(
                id = connectionId.takeIf { current.mode == ServerScreenMode.Edit },
                name = current.name.trim().ifEmpty { ServerUrl.host(url) ?: url },
                url = url,
                apiKey = apiKey,
            )
        try {
            connectionService.testConnectionSettings(connection)
        } catch (e: CancellationException) {
            throw e
        } catch (e: InvalidApiKeyException) {
            _snackbarEvents.trySend(
                SnackbarErrorMessage(
                    UiText.Res(R.string.settings_server_error_invalid_key),
                    ErrorInfo.fromException(e),
                )
            )
            return null
        } catch (e: Exception) {
            _snackbarEvents.trySend(
                SnackbarErrorMessage(
                    UiText.Res(R.string.settings_server_error_reach),
                    ErrorInfo.fromException(e),
                )
            )
            return null
        }
        return connection
    }

    fun askToRemove() {
        _state.update { it.copy(showRemoveDialog = true) }
    }

    fun cancelRemove() {
        _state.update { it.copy(showRemoveDialog = false) }
    }

    /** Leaves the server's groups (or drops them, when it can't be reached) and forgets it */
    fun remove() {
        val id = connectionId ?: return
        viewModelScope.launch {
            _state.update { it.copy(showRemoveDialog = false, isWorking = true) }
            try {
                try {
                    anonymousGroupService.leaveAllAG(connectionSettingsId = id)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    anonymousGroupService.deleteAllAG(connectionSettingsId = id)
                }
                connectionService.deleteConnection(id)
                _navigateBackEvents.trySend(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(isWorking = false) }
                _snackbarEvents.trySend(
                    SnackbarErrorMessage(
                        UiText.Res(R.string.settings_server_error_remove),
                        ErrorInfo.fromException(e),
                    )
                )
            }
        }
    }

    fun hideErrorDialog() {
        _state.update { it.copy(dialogError = null) }
    }

    fun showErrorDialog(error: SnackbarErrorMessage) {
        _state.update { it.copy(dialogError = error) }
    }
}
