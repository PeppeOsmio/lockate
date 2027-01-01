package com.peppeosmio.lockate.ui.screens.map

enum class MapNotice {
    PermissionsMissing,
    LocationOff,
    ServerUnreachable,
    PowerSaveOn,
    BatteryRestricted,
}

/**
 * The notice under the top bar. All but the server's only matter while some group shares, on any
 * server. Missing permissions and the phone's location being off come first: until they are on
 * nothing is sent, whatever the server does. Battery Saver and the restricted battery use only
 * delay what is sent, so they come last; the restriction may stay for good, as removing it is up to
 * the user, so it must not hide the others.
 */
fun mapNotice(
    canShare: Boolean,
    isLocationOff: Boolean,
    isPowerSaveOn: Boolean,
    isBatteryRestricted: Boolean,
    anyGroupShares: Boolean,
    isOffline: Boolean,
): MapNotice? =
    when {
        anyGroupShares && !canShare -> MapNotice.PermissionsMissing
        anyGroupShares && isLocationOff -> MapNotice.LocationOff
        isOffline -> MapNotice.ServerUnreachable
        anyGroupShares && isPowerSaveOn -> MapNotice.PowerSaveOn
        anyGroupShares && isBatteryRestricted -> MapNotice.BatteryRestricted
        else -> null
    }
