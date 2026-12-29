package com.peppeosmio.lockate.utils

import org.junit.Assert.assertEquals
import org.junit.Test

class LockatePermissionTest {
    @Test
    fun `sharing needs location and physical activity, not notifications nor battery`() {
        assertEquals(
            listOf(LockatePermission.Location, LockatePermission.PhysicalActivity),
            LockatePermission.entries.filter { it.neededToShare },
        )
    }
}
