package com.peppeosmio.lockate.ui.screens.invite

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.domain.anonymous_group.AnonymousGroup
import com.peppeosmio.lockate.service.anonymous_group.AnonymousGroupService
import com.peppeosmio.lockate.service.invite.InviteLink
import com.peppeosmio.lockate.service.invite.LinkInviteService
import com.peppeosmio.lockate.utils.SnackbarErrorMessage
import com.peppeosmio.lockate.utils.UiText
import kotlin.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface InvitePhase {
    data object Idle : InvitePhase

    data object Creating : InvitePhase

    /** The link, shown once: the phone doesn't keep its secret */
    data class Ready(val link: InviteLink, val expiresAt: Instant) : InvitePhase

    data class Failed(val exception: Throwable) : InvitePhase
}

data class OpenInvite(val lookupId: String, val madeBy: UiText, val expiresAt: Instant)

data class InviteScreenState(
    val groupName: String? = null,
    val phase: InvitePhase = InvitePhase.Idle,
    val openInvites: List<OpenInvite> = emptyList(),
)

class InviteViewModel(
    private val anonymousGroupService: AnonymousGroupService,
    private val linkInviteService: LinkInviteService,
) : ViewModel() {
    private val _state = MutableStateFlow(InviteScreenState())
    val state = _state.asStateFlow()
    private val _snackbarEvents = Channel<SnackbarErrorMessage>(Channel.BUFFERED)
    val snackbarEvents = _snackbarEvents.receiveAsFlow()
    private var group: AnonymousGroup? = null

    fun load(anonymousGroupInternalId: Long) {
        if (group != null) return
        viewModelScope.launch {
            try {
                val loaded = anonymousGroupService.getAGByInternalId(anonymousGroupInternalId)
                group = loaded
                _state.update { it.copy(groupName = loaded.name) }
                refreshOpenInvites()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(phase = InvitePhase.Failed(e)) }
            }
        }
    }

    fun createLink() {
        val group = group ?: return
        if (state.value.phase == InvitePhase.Creating) return
        viewModelScope.launch {
            _state.update { it.copy(phase = InvitePhase.Creating) }
            try {
                val created = linkInviteService.create(group)
                _state.update {
                    it.copy(phase = InvitePhase.Ready(created.link, created.expiresAt))
                }
                refreshOpenInvites()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(phase = InvitePhase.Failed(e)) }
            }
        }
    }

    fun revoke(lookupId: String) {
        val group = group ?: return
        viewModelScope.launch {
            try {
                linkInviteService.revoke(group, lookupId)
                refreshOpenInvites()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _snackbarEvents.trySend(
                    SnackbarErrorMessage(UiText.Res(R.string.groups_invite_revoke_failed))
                )
            }
        }
    }

    fun dismissFailure() {
        _state.update { it.copy(phase = InvitePhase.Idle) }
    }

    private suspend fun refreshOpenInvites() {
        val group = group ?: return
        try {
            val names =
                anonymousGroupService.getLocalAGMembers(group).associate { it.id to it.name }
            val invites =
                linkInviteService.listOpen(group).map {
                    OpenInvite(
                        it.lookupId,
                        madeByText(it.inviterMemberId, group.memberId, names[it.inviterMemberId]),
                        it.expiresAt,
                    )
                }
            _state.update { it.copy(openInvites = invites) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            _snackbarEvents.trySend(
                SnackbarErrorMessage(UiText.Res(R.string.groups_invite_load_failed))
            )
        }
    }
}
