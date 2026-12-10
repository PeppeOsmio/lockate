package com.peppeosmio.lockate.ui.screens.invite

import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.utils.UiText
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import org.junit.Assert.assertEquals
import org.junit.Test

class InviteTimesTest {
    @Test
    fun `minutes left are rounded down`() {
        assertEquals(
            UiText.Res(R.string.groups_invite_expires_in_minutes, 48L),
            expiresInText(48.minutes + 30.seconds),
        )
        assertEquals(
            UiText.Res(R.string.groups_invite_expires_in_minutes, 1L),
            expiresInText(1.minutes),
        )
    }

    @Test
    fun `under a minute left says so`() {
        assertEquals(UiText.Res(R.string.groups_invite_expires_soon), expiresInText(40.seconds))
    }

    @Test
    fun `nothing left is expired`() {
        assertEquals(UiText.Res(R.string.groups_invite_expired), expiresInText(0.seconds))
        assertEquals(UiText.Res(R.string.groups_invite_expired), expiresInText((-5).seconds))
    }

    @Test
    fun `an invite made by this member says you`() {
        assertEquals(
            UiText.Res(R.string.groups_invite_made_by_you),
            madeByText("m1", "m1", "Giulia"),
        )
    }

    @Test
    fun `an invite made by someone else names them`() {
        assertEquals(
            UiText.Res(R.string.groups_invite_made_by_name, "Marco"),
            madeByText("m2", "m1", "Marco"),
        )
    }

    @Test
    fun `an inviter who is no longer known is a member`() {
        assertEquals(
            UiText.Res(R.string.groups_invite_made_by_member),
            madeByText("m2", "m1", null),
        )
    }
}
