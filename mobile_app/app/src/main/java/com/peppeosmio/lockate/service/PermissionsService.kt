package com.peppeosmio.lockate.service

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.peppeosmio.lockate.utils.LockatePermission
import com.peppeosmio.lockate.utils.preciseLocationPermissions

class PermissionsService(private val context: Context) {
    fun isPermissionGranted(permission: String): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            permission,
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun isPermissionDenied(permission: String): Boolean {
        return !isPermissionGranted(permission)
    }

    fun isGranted(permission: LockatePermission): Boolean =
        if (permission == LockatePermission.UnrestrictedBattery) {
            context
                .getSystemService(PowerManager::class.java)
                .isIgnoringBatteryOptimizations(context.packageName)
        } else {
            permission.manifestPermissions.all { isPermissionGranted(it) }
        }

    fun isPreciseLocationGranted(): Boolean = preciseLocationPermissions.all {
        isPermissionGranted(it)
    }

    fun isOnlyApproximateLocationGranted(): Boolean =
        isPermissionGranted(Manifest.permission.ACCESS_COARSE_LOCATION) &&
            isPermissionDenied(Manifest.permission.ACCESS_FINE_LOCATION)

    fun granted(): Map<LockatePermission, Boolean> =
        LockatePermission.asked.associateWith { isGranted(it) }

    fun canShare(): Boolean =
        LockatePermission.asked.filter { it.neededToShare }.all { isGranted(it) }
}
