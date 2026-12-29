package com.peppeosmio.lockate.ui.screens.permissions

import com.peppeosmio.lockate.utils.LockatePermission
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PermissionsStateTest {
    @Test
    fun `the next permission is the first one still off, in screen order`() {
        val state =
            PermissionsState(
                granted =
                    mapOf(
                        LockatePermission.Location to true,
                        LockatePermission.Notifications to true,
                        LockatePermission.PhysicalActivity to false,
                        LockatePermission.UnrestrictedBattery to false,
                    )
            )
        assertEquals(LockatePermission.PhysicalActivity, state.next)
    }

    @Test
    fun `battery is next once everything else is on`() {
        val state =
            PermissionsState(
                granted =
                    LockatePermission.entries.associateWith {
                        it != LockatePermission.UnrestrictedBattery
                    }
            )
        assertEquals(LockatePermission.UnrestrictedBattery, state.next)
    }

    @Test
    fun `nothing is highlighted when everything is on`() {
        assertNull(
            PermissionsState(granted = LockatePermission.entries.associateWith { true }).next
        )
    }
}
