package com.peppeosmio.lockate.ui.screens.invite

import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.utils.UiText
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/** How long an invite has left, as "Expires in 48 min" */
fun expiresInText(remaining: Duration): UiText =
    when {
        remaining <= Duration.ZERO -> UiText.Res(R.string.groups_invite_expired)
        remaining < 1.minutes -> UiText.Res(R.string.groups_invite_expires_soon)
        else -> UiText.Res(R.string.groups_invite_expires_in_minutes, remaining.inWholeMinutes)
    }

/** Who made an invite, for the list of open invites: "Made by you" or "Made by Marco" */
fun madeByText(inviterMemberId: String?, ownMemberId: String, inviterName: String?): UiText =
    when {
        inviterMemberId == ownMemberId -> UiText.Res(R.string.groups_invite_made_by_you)
        inviterName != null -> UiText.Res(R.string.groups_invite_made_by_name, inviterName)
        else -> UiText.Res(R.string.groups_invite_made_by_member)
    }
