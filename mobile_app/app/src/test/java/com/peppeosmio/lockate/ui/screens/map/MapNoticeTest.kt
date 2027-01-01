package com.peppeosmio.lockate.ui.screens.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MapNoticeTest {
    private fun notice(
        canShare: Boolean = true,
        isLocationOff: Boolean = false,
        isPowerSaveOn: Boolean = false,
        isBatteryRestricted: Boolean = false,
        anyGroupShares: Boolean = true,
        isOffline: Boolean = false,
    ) =
        mapNotice(
            canShare = canShare,
            isLocationOff = isLocationOff,
            isPowerSaveOn = isPowerSaveOn,
            isBatteryRestricted = isBatteryRestricted,
            anyGroupShares = anyGroupShares,
            isOffline = isOffline,
        )

    @Test
    fun `nothing wrong, no notice`() {
        assertNull(notice())
    }

    @Test
    fun `a group shares without the permissions`() {
        assertEquals(MapNotice.PermissionsMissing, notice(canShare = false))
    }

    @Test
    fun `a group shares while the phone's location is off`() {
        assertEquals(MapNotice.LocationOff, notice(isLocationOff = true))
    }

    @Test
    fun `the server can't be reached`() {
        assertEquals(MapNotice.ServerUnreachable, notice(isOffline = true))
    }

    @Test
    fun `a group shares while the phone saves power`() {
        assertEquals(MapNotice.PowerSaveOn, notice(isPowerSaveOn = true))
    }

    @Test
    fun `a group shares while Android restricts the battery use`() {
        assertEquals(MapNotice.BatteryRestricted, notice(isBatteryRestricted = true))
    }

    @Test
    fun `missing permissions come before everything else`() {
        assertEquals(
            MapNotice.PermissionsMissing,
            notice(
                canShare = false,
                isLocationOff = true,
                isPowerSaveOn = true,
                isBatteryRestricted = true,
                isOffline = true,
            ),
        )
    }

    @Test
    fun `the location being off comes before the server and the battery`() {
        assertEquals(
            MapNotice.LocationOff,
            notice(
                isLocationOff = true,
                isPowerSaveOn = true,
                isBatteryRestricted = true,
                isOffline = true,
            ),
        )
    }

    @Test
    fun `the server comes before the battery`() {
        assertEquals(
            MapNotice.ServerUnreachable,
            notice(isPowerSaveOn = true, isBatteryRestricted = true, isOffline = true),
        )
    }

    @Test
    fun `saving power comes before the restricted battery use`() {
        assertEquals(
            MapNotice.PowerSaveOn,
            notice(isPowerSaveOn = true, isBatteryRestricted = true),
        )
    }

    @Test
    fun `no group shares, so only the server matters`() {
        assertNull(
            notice(
                canShare = false,
                isLocationOff = true,
                isPowerSaveOn = true,
                isBatteryRestricted = true,
                anyGroupShares = false,
            )
        )
        assertEquals(
            MapNotice.ServerUnreachable,
            notice(anyGroupShares = false, isOffline = true),
        )
    }
}
