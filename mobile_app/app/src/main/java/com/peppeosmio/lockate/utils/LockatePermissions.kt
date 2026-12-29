package com.peppeosmio.lockate.utils

import android.Manifest
import android.os.Build

val preciseLocationPermissions =
    listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)

/**
 * What Lockate asks for, in the order the Permissions screen shows it. Sharing needs all of them
 * but notifications and battery, which are up to the user.
 */
enum class LockatePermission(val manifestPermissions: List<String>, val neededToShare: Boolean) {
    /** Precise and all the time: Android grants the second only once the first is on */
    Location(
        preciseLocationPermissions + Manifest.permission.ACCESS_BACKGROUND_LOCATION,
        neededToShare = true,
    ),
    Notifications(listOf(Manifest.permission.POST_NOTIFICATIONS), neededToShare = false),
    PhysicalActivity(listOf(Manifest.permission.ACTIVITY_RECOGNITION), neededToShare = true),

    /** Not a runtime permission: an exemption from battery optimization, with its own dialog */
    UnrestrictedBattery(emptyList(), neededToShare = false);

    companion object {
        /** Notifications need asking only from Android 13 on */
        val asked: List<LockatePermission> = entries.filter {
            it != Notifications || Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        }
    }
}
