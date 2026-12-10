package com.peppeosmio.lockate.ui.screens.group_settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.domain.anonymous_group.AnonymousGroup
import com.peppeosmio.lockate.exceptions.RemoteAGNotFoundException
import com.peppeosmio.lockate.service.PermissionsService
import com.peppeosmio.lockate.service.anonymous_group.AnonymousGroupEvent
import com.peppeosmio.lockate.service.anonymous_group.AnonymousGroupService
import com.peppeosmio.lockate.utils.ErrorInfo
import com.peppeosmio.lockate.utils.SnackbarErrorMessage
import com.peppeosmio.lockate.utils.UiText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class GroupSettingsState(
    val group: AnonymousGroup? = null,
    val membersCount: Int = 1,
    val canShare: Boolean = true,
    val showLeaveDialog: Boolean = false,
    val showDeleteDialog: Boolean = false,
    val isWorking: Boolean = false,
)

class GroupSettingsViewModel(
    private val anonymousGroupService: AnonymousGroupService,
    private val permissionsService: PermissionsService,
) : ViewModel() {

    private val _state = MutableStateFlow(GroupSettingsState())
    val state: StateFlow<GroupSettingsState> = _state.asStateFlow()

    private val _snackbarEvents = Channel<SnackbarErrorMessage>(Channel.BUFFERED)
    val snackbarEvents = _snackbarEvents.receiveAsFlow()

    /** Sent once the group left this phone, left or deleted: the screen goes back to the map */
    private val _closeEvents = Channel<Unit>(Channel.CONFLATED)
    val closeEvents = _closeEvents.receiveAsFlow()

    private var loaded = false

    fun load(anonymousGroupInternalId: Long) {
        if (loaded) return
        loaded = true
        viewModelScope.launch {
            try {
                val group = anonymousGroupService.getAGByInternalId(anonymousGroupInternalId)
                val members = anonymousGroupService.getLocalAGMembers(group)
                _state.update { it.copy(group = group, membersCount = members.size) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _snackbarEvents.trySend(
                    SnackbarErrorMessage(
                        UiText.Res(R.string.groups_settings_load_failed),
                        ErrorInfo.fromException(e),
                    )
                )
            }
        }
        // sharing is turned on by the Permissions screen once the permissions are granted
        viewModelScope.launch {
            anonymousGroupService.events.collect { event ->
                if (
                    event is AnonymousGroupEvent.SendEnabledEvent &&
                        event.anonymousGroupInternalId == anonymousGroupInternalId
                ) {
                    _state.update { it.copy(group = it.group?.copy(sendLocation = true)) }
                }
            }
        }
    }

    fun refreshPermissions() {
        _state.update { it.copy(canShare = permissionsService.canShare()) }
    }

    fun setSendLocation(sendLocation: Boolean) =
        change(
            errorText = UiText.Res(R.string.groups_settings_change_sharing_failed),
            write = { anonymousGroupService.setAGSendLocation(it, sendLocation) },
            apply = { it.copy(sendLocation = sendLocation) },
        )

    fun setSendPlaceEvents(send: Boolean) =
        change(
            errorText = UiText.Res(R.string.groups_settings_change_places_failed),
            write = { anonymousGroupService.setAGSendPlaceEvents(it.internalId, send) },
            apply = { it.copy(sendPlaceEvents = send) },
        )

    fun setNotificationsMuted(muted: Boolean) =
        change(
            errorText = UiText.Res(R.string.groups_settings_change_notifications_failed),
            write = { anonymousGroupService.setAGNotificationsMuted(it.internalId, muted) },
            apply = { it.copy(notificationsMuted = muted) },
        )

    /** Writes the setting, then shows it; a failed write leaves the page as it was */
    private fun change(
        errorText: UiText,
        write: suspend (AnonymousGroup) -> Unit,
        apply: (AnonymousGroup) -> AnonymousGroup,
    ) {
        val group = state.value.group ?: return
        viewModelScope.launch {
            try {
                write(group)
                _state.update { it.copy(group = it.group?.let(apply)) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _snackbarEvents.trySend(SnackbarErrorMessage(errorText, ErrorInfo.fromException(e)))
            }
        }
    }

    fun showLeaveDialog(show: Boolean) {
        _state.update { it.copy(showLeaveDialog = show) }
    }

    fun showDeleteDialog(show: Boolean) {
        _state.update { it.copy(showDeleteDialog = show) }
    }

    fun leave() {
        val group = state.value.group ?: return
        runAndClose(UiText.Res(R.string.groups_settings_leave_failed)) {
            anonymousGroupService.leaveAnonymousGroup(
                anonymousGroupInternalId = group.internalId,
                connectionSettingsId = group.connectionId,
            )
        }
    }

    fun delete() {
        val group = state.value.group ?: return
        runAndClose(UiText.Res(R.string.groups_settings_delete_failed)) {
            anonymousGroupService.deleteAnonymousGroup(
                connectionSettingsId = group.connectionId,
                anonymousGroupInternalId = group.internalId,
            )
        }
    }

    private fun runAndClose(errorText: UiText, action: suspend () -> Unit) {
        viewModelScope.launch {
            _state.update {
                it.copy(isWorking = true, showLeaveDialog = false, showDeleteDialog = false)
            }
            try {
                action()
                _closeEvents.trySend(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: RemoteAGNotFoundException) {
                // the group is already gone from the server: the map says so
                _closeEvents.trySend(Unit)
            } catch (e: Exception) {
                _snackbarEvents.trySend(SnackbarErrorMessage(errorText, ErrorInfo.fromException(e)))
            } finally {
                _state.update { it.copy(isWorking = false) }
            }
        }
    }
}
