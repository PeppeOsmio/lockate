package com.peppeosmio.lockate.ui.screens.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MapNoticeTest {
    @Test
    fun `a group shares without the permissions`() {
        assertEquals(
            MapNotice.PermissionsMissing,
            mapNotice(canShare = false, anyGroupShares = true, isOffline = false),
        )
    }

    @Test
    fun `no group shares, so missing permissions say nothing`() {
        assertNull(mapNotice(canShare = false, anyGroupShares = false, isOffline = false))
    }

    @Test
    fun `the server can't be reached`() {
        assertEquals(
            MapNotice.ServerUnreachable,
            mapNotice(canShare = true, anyGroupShares = true, isOffline = true),
        )
    }

    @Test
    fun `missing permissions come before the server`() {
        assertEquals(
            MapNotice.PermissionsMissing,
            mapNotice(canShare = false, anyGroupShares = true, isOffline = true),
        )
    }

    @Test
    fun `nothing wrong, no notice`() {
        assertNull(mapNotice(canShare = true, anyGroupShares = true, isOffline = false))
    }
}
