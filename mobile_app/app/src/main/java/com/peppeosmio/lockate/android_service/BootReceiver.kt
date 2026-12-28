package com.peppeosmio.lockate.android_service

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat

/**
 * Resumes sharing after a reboot or an app update: both kill the service, and nobody restarts it.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in RESTART_ACTIONS) return

        // Here the app is in the background, where the while-in-use location
        // permission is inactive. A location foreground service is only eligible
        // to start here when background location is also granted; otherwise
        // startForeground(location) throws SecurityException and crashes.
        val hasForegroundLocation =
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION,
            ) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                ) == PackageManager.PERMISSION_GRANTED
        val hasBackgroundLocation =
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_BACKGROUND_LOCATION,
            ) == PackageManager.PERMISSION_GRANTED
        // sharing also needs physical activity, and the service would stop without it
        val hasActivity =
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACTIVITY_RECOGNITION,
            ) == PackageManager.PERMISSION_GRANTED
        if (!hasForegroundLocation || !hasBackgroundLocation || !hasActivity) return

        val serviceIntent =
            Intent(context, AndroidSendLocationService::class.java).apply {
                action = AndroidSendLocationService.ACTION_START
            }
        ContextCompat.startForegroundService(context, serviceIntent)
    }

    private companion object {
        val RESTART_ACTIONS = setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED)
    }
}
