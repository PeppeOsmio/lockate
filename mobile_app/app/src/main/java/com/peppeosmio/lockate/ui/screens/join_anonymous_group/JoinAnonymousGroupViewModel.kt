package com.peppeosmio.lockate.ui.screens.join_anonymous_group

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.exceptions.InviteNotFoundException
import com.peppeosmio.lockate.exceptions.LocalAGExistsException
import com.peppeosmio.lockate.exceptions.TooManyRequestsException
import com.peppeosmio.lockate.exceptions.UnauthorizedException
import com.peppeosmio.lockate.service.ConnectionService
import com.peppeosmio.lockate.service.anonymous_group.PayloadCodec
import com.peppeosmio.lockate.service.invite.InviteLink
import com.peppeosmio.lockate.service.invite.LinkInviteService
import com.peppeosmio.lockate.utils.ErrorInfo
import com.peppeosmio.lockate.utils.SnackbarErrorMessage
import com.peppeosmio.lockate.utils.UiText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** A server this phone doesn't have yet, from an invite link: it is added before joining */
data class NewServerInvite(val server: String, val link: String)

class JoinAnonymousGroupViewModel(
    private val linkInviteService: LinkInviteService,
    private val connectionService: ConnectionService,
) : ViewModel() {
    private val _state = MutableStateFlow(JoinAnonymousGroupState())
    val state = _state.asStateFlow()
    private val _snackbarEvents = Channel<SnackbarErrorMessage>(Channel.BUFFERED)
    val snackbarEvents = _snackbarEvents.receiveAsFlow()

    // after joining, the map opens on the group, on whichever server it is
    private val _navigateHomeEvents = Channel<Unit>(Channel.BUFFERED)
    val navigateHomeEvents = _navigateHomeEvents.receiveAsFlow()
    private val _addServerEvents = Channel<NewServerInvite>(Channel.BUFFERED)
    val addServerEvents = _addServerEvents.receiveAsFlow()
    private var job: Job? = null
    private var link: InviteLink? = null
    private var loaded = false

    fun load(link: String?) {
        if (loaded) return
        loaded = true
        link?.let(::onLinkText)
    }

    /** A link tapped, scanned, or pasted alone or inside the message it came in */
    fun onLinkText(text: String) {
        val parsed = InviteLink.parse(text)
        if (parsed == null) {
            _snackbarEvents.trySend(
                SnackbarErrorMessage(UiText.Res(R.string.groups_join_not_invite_link))
            )
            return
        }
        read(parsed)
    }

    fun onScanFailed() {
        _snackbarEvents.trySend(SnackbarErrorMessage(UiText.Res(R.string.groups_join_scan_failed)))
    }

    fun onPasteFailed() {
        _snackbarEvents.trySend(SnackbarErrorMessage(UiText.Res(R.string.groups_join_paste_empty)))
    }

    private fun read(link: InviteLink) {
        if (job?.isActive == true) return
        this.link = link
        job = viewModelScope.launch {
            _state.update { it.copy(stage = JoinStage.Reading, linkGone = false) }
            try {
                val preview = linkInviteService.read(link)
                _state.update { it.copy(stage = JoinStage.Confirming, preview = preview) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: InviteNotFoundException) {
                _state.update { it.copy(stage = JoinStage.Entering, linkGone = true) }
            } catch (e: Exception) {
                _state.update { it.copy(stage = JoinStage.Entering) }
                _snackbarEvents.trySend(
                    SnackbarErrorMessage(
                        text = UiText.Res(R.string.groups_join_read_failed),
                        errorInfo = ErrorInfo.fromException(e),
                    )
                )
            }
        }
    }

    fun setUserNameText(text: String) {
        _state.update {
            it.copy(memberNameText = text.take(PayloadCodec.MAX_NAME_CHARS), memberNameError = null)
        }
    }

    /**
     * Joins on the saved server of the invite, or first adds that server when this phone doesn't
     * have it
     */
    fun join() {
        if (job?.isActive == true) return
        val preview = state.value.preview ?: return
        val link = link ?: return
        val memberName = state.value.memberNameText.trim()
        if (memberName.isEmpty()) {
            _state.update { it.copy(memberNameError = UiText.Res(R.string.groups_join_enter_name)) }
            return
        }
        job = viewModelScope.launch {
            try {
                val saved = connectionService.findByUrl(preview.server)
                if (saved == null) {
                    _addServerEvents.trySend(NewServerInvite(preview.server, link.toUrl()))
                    return@launch
                }
                _state.update { it.copy(stage = JoinStage.Joining) }
                val group = linkInviteService.join(saved.id!!, preview, memberName)
                connectionService.saveSelectedConnectionSettingsId(saved.id)
                connectionService.saveLastAGInternalId(saved.id, group.internalId)
                _navigateHomeEvents.trySend(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                when (e) {
                    is UnauthorizedException ->
                        _state.update {
                            it.copy(stage = JoinStage.Entering, linkGone = true, preview = null)
                        }

                    is TooManyRequestsException ->
                        _snackbarEvents.trySend(
                            SnackbarErrorMessage(UiText.Res(R.string.groups_join_too_many))
                        )

                    is LocalAGExistsException ->
                        _snackbarEvents.trySend(
                            SnackbarErrorMessage(UiText.Res(R.string.groups_join_already))
                        )

                    else ->
                        _snackbarEvents.trySend(
                            SnackbarErrorMessage(
                                text = UiText.Res(R.string.groups_join_failed),
                                errorInfo = ErrorInfo.fromException(e),
                            )
                        )
                }
            } finally {
                _state.update {
                    if (it.stage == JoinStage.Joining) it.copy(stage = JoinStage.Confirming) else it
                }
            }
        }
    }

    fun cancelJoin() {
        job?.cancel()
    }

    fun hideErrorDialog() {
        _state.update { it.copy(dialogError = null) }
    }

    fun showErrorDialog(error: SnackbarErrorMessage) {
        _state.update { it.copy(dialogError = error) }
    }
}
