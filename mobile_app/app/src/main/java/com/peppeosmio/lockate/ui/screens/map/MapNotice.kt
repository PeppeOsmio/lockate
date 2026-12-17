package com.peppeosmio.lockate.ui.screens.map

enum class MapNotice {
    PermissionsMissing,
    ServerUnreachable,
}

/**
 * The notice under the top bar. Missing permissions only matter while some group shares, on any
 * server, and come first: until they are on nothing is sent, whatever the server does.
 */
fun mapNotice(canShare: Boolean, anyGroupShares: Boolean, isOffline: Boolean): MapNotice? =
    when {
        anyGroupShares && !canShare -> MapNotice.PermissionsMissing
        isOffline -> MapNotice.ServerUnreachable
        else -> null
    }
