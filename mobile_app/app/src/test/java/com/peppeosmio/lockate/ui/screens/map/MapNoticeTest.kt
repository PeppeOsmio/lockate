package com.peppeosmio.lockate.ui.screens.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MapNoticeTest {
    @Test
    fun `a group shares without the permissions`() {
        assertEquals(
            MapNotice.PermissionsMissing,
            mapNotice(
                canShare = false,
                isLocationOff = false,
                anyGroupShares = true,
                isOffline = false,
            ),
        )
    }

    @Test
    fun `no group shares, so missing permissions say nothing`() {
        assertNull(
            mapNotice(
                canShare = false,
                isLocationOff = false,
                anyGroupShares = false,
                isOffline = false,
            )
        )
    }

    @Test
    fun `the server can't be reached`() {
        assertEquals(
            MapNotice.ServerUnreachable,
            mapNotice(
                canShare = true,
                isLocationOff = false,
                anyGroupShares = true,
                isOffline = true,
            ),
        )
    }

    @Test
    fun `missing permissions come before the server`() {
        assertEquals(
            MapNotice.PermissionsMissing,
            mapNotice(
                canShare = false,
                isLocationOff = false,
                anyGroupShares = true,
                isOffline = true,
            ),
        )
    }

    @Test
    fun `nothing wrong, no notice`() {
        assertNull(
            mapNotice(
                canShare = true,
                isLocationOff = false,
                anyGroupShares = true,
                isOffline = false,
            )
        )
    }

    @Test
    fun `a group shares while the phone's location is off`() {
        assertEquals(
            MapNotice.LocationOff,
            mapNotice(
                canShare = true,
                isLocationOff = true,
                anyGroupShares = true,
                isOffline = true,
            ),
        )
    }

    @Test
    fun `missing permissions come before the location being off`() {
        assertEquals(
            MapNotice.PermissionsMissing,
            mapNotice(
                canShare = false,
                isLocationOff = true,
                anyGroupShares = true,
                isOffline = false,
            ),
        )
    }

    @Test
    fun `no group shares, so the location being off says nothing`() {
        assertNull(
            mapNotice(
                canShare = true,
                isLocationOff = true,
                anyGroupShares = false,
                isOffline = false,
            )
        )
    }
}
