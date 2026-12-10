package com.peppeosmio.lockate.ui.screens.create_anonymous_group

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.service.anonymous_group.AnonymousGroupService
import com.peppeosmio.lockate.service.anonymous_group.PayloadCodec
import com.peppeosmio.lockate.utils.ErrorInfo
import com.peppeosmio.lockate.utils.SnackbarErrorMessage
import com.peppeosmio.lockate.utils.UiText
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class CreateAnonymousGroupViewModel(private val anonymousGroupService: AnonymousGroupService) :
    ViewModel() {
    private val _state = MutableStateFlow(CreateAnonymousGroupState())
    val state = _state.asStateFlow()
    private val _snackbarEvents = Channel<SnackbarErrorMessage>(Channel.BUFFERED)
    val snackbarEvents = _snackbarEvents.receiveAsFlow()
    private val _navigateBackEvents = Channel<Unit>(Channel.BUFFERED)
    val navigateBackEvents = _navigateBackEvents.receiveAsFlow()

    fun setGroupNameText(text: String) {
        _state.update { it.copy(groupNameText = text.take(PayloadCodec.MAX_NAME_CHARS)) }
    }

    fun setUserNameText(text: String) {
        _state.update { it.copy(userNameText = text.take(PayloadCodec.MAX_NAME_CHARS)) }
    }

    private fun canConfirm(): Boolean {
        val groupNameBlank = state.value.groupNameText.isBlank()
        val userNameBlank = state.value.userNameText.isBlank()
        if (groupNameBlank) {
            _state.update {
                it.copy(groupNameError = UiText.Res(R.string.groups_create_error_group_name))
            }
        }
        if (userNameBlank) {
            _state.update {
                it.copy(userNameError = UiText.Res(R.string.groups_create_error_user_name))
            }
        }
        return !(groupNameBlank || userNameBlank)
    }

    private fun clearFieldsErrors() {
        _state.update {
            it.copy(
                groupNameError = null,
                userNameError = null,
            )
        }
    }

    fun createAnonymousGroup(connectionSettingsId: Long) {
        if (state.value.showLoadingOverlay) return
        viewModelScope.launch {
            if (!canConfirm()) {
                return@launch
            }
            _state.update { it.copy(showLoadingOverlay = true) }
            clearFieldsErrors()
            try {
                anonymousGroupService.createAnonymousGroup(
                    connectionId = connectionSettingsId,
                    groupName = state.value.groupNameText.trim(),
                    memberName = state.value.userNameText.trim(),
                )
                _state.update { it.copy(showLoadingOverlay = false) }
                _navigateBackEvents.trySend(Unit)
            } catch (e: Exception) {
                e.printStackTrace()
                _snackbarEvents.trySend(
                    SnackbarErrorMessage(
                        text = UiText.Res(R.string.groups_create_failed),
                        errorInfo = ErrorInfo.fromException(e),
                    )
                )
                _state.update { it.copy(showLoadingOverlay = false) }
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
