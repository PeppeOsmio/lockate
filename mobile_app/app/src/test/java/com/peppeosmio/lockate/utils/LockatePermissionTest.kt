package com.peppeosmio.lockate.utils

import org.junit.Assert.assertEquals
import org.junit.Test

class LockatePermissionTest {
    @Test
    fun `every permission but notifications is needed to share`() {
        assertEquals(
            listOf(
                LockatePermission.PreciseLocation,
                LockatePermission.LocationAllTheTime,
                LockatePermission.PhysicalActivity,
            ),
            LockatePermission.entries.filter { it.neededToShare },
        )
    }
}
