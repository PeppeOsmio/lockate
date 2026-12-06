package com.peppeosmio.lockate.ui.screens.invite

import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import org.junit.Assert.assertEquals
import org.junit.Test

class InviteTimesTest {
    @Test
    fun `minutes left are rounded down`() {
        assertEquals("Expires in 48 min", expiresInText(48.minutes + 30.seconds))
        assertEquals("Expires in 1 min", expiresInText(1.minutes))
    }

    @Test
    fun `under a minute left says so`() {
        assertEquals("Expires in less than a minute", expiresInText(40.seconds))
    }

    @Test
    fun `nothing left is expired`() {
        assertEquals("Expired", expiresInText(0.seconds))
        assertEquals("Expired", expiresInText((-5).seconds))
    }

    @Test
    fun `an invite made by this member says you`() {
        assertEquals("Made by you", madeByText("m1", "m1", "Giulia"))
    }

    @Test
    fun `an invite made by someone else names them`() {
        assertEquals("Made by Marco", madeByText("m2", "m1", "Marco"))
    }

    @Test
    fun `an inviter who is no longer known is a member`() {
        assertEquals("Made by a member", madeByText("m2", "m1", null))
    }
}
