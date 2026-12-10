package com.peppeosmio.lockate.ui.screens.join_anonymous_group

import com.peppeosmio.lockate.service.invite.LinkInvitePreview
import com.peppeosmio.lockate.utils.SnackbarErrorMessage
import com.peppeosmio.lockate.utils.UiText

enum class JoinStage {
    /** Paste link and Scan QR code */
    Entering,
    /** A link was given and the invite is being read */
    Reading,
    /** The invite is read: who invites to what, and the name to join with */
    Confirming,
    Joining,
}

data class JoinAnonymousGroupState(
    val stage: JoinStage = JoinStage.Entering,
    /** The last link tried had expired, was used or was revoked */
    val linkGone: Boolean = false,
    val preview: LinkInvitePreview? = null,
    val memberNameText: String = "",
    val memberNameError: UiText? = null,
    val dialogError: SnackbarErrorMessage? = null,
)
