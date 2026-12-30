package com.peppeosmio.lockate.ui.screens.map

enum class MapNotice {
    PermissionsMissing,
    LocationOff,
    ServerUnreachable,
}

/**
 * The notice under the top bar. Missing permissions and the phone's location being off only matter
 * while some group shares, on any server, and come first: until they are on nothing is sent,
 * whatever the server does.
 */
fun mapNotice(
    canShare: Boolean,
    isLocationOff: Boolean,
    anyGroupShares: Boolean,
    isOffline: Boolean,
): MapNotice? =
    when {
        anyGroupShares && !canShare -> MapNotice.PermissionsMissing
        anyGroupShares && isLocationOff -> MapNotice.LocationOff
        isOffline -> MapNotice.ServerUnreachable
        else -> null
    }
