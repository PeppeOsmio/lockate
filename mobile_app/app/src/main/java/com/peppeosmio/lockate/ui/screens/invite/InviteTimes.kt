package com.peppeosmio.lockate.ui.screens.invite

import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/** How long an invite has left, as "Expires in 48 min" */
fun expiresInText(remaining: Duration): String =
    when {
        remaining <= Duration.ZERO -> "Expired"
        remaining < 1.minutes -> "Expires in less than a minute"
        else -> "Expires in ${remaining.inWholeMinutes} min"
    }

/** Who made an invite, for the list of open invites: "Made by you" or "Made by Marco" */
fun madeByText(inviterMemberId: String?, ownMemberId: String, inviterName: String?): String =
    when {
        inviterMemberId == ownMemberId -> "Made by you"
        inviterName != null -> "Made by $inviterName"
        else -> "Made by a member"
    }
