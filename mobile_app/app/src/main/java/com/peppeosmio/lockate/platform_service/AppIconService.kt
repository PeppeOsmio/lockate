package com.peppeosmio.lockate.platform_service

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import com.peppeosmio.lockate.MainActivity
import com.peppeosmio.lockate.domain.AppIcon

/**
 * Android has no API to recolour a launcher icon: each [AppIcon] has its own launcher entry in the
 * manifest (an activity-alias of MainActivity with its icon), and only one is enabled.
 *
 * Disabling the entry the app was opened from closes its task, so a new icon is only requested
 * while the app is in use and applied when it leaves the screen.
 */
class AppIconService(private val context: Context) {

    @Volatile private var requested: AppIcon? = null

    fun request(icon: AppIcon) {
        requested = icon
    }

    /** Called when the app leaves the screen */
    fun applyRequested() {
        val icon = requested ?: return
        requested = null
        // the new entry comes first, so the app is never without one in the launcher
        setEnabled(icon, true)
        AppIcon.entries.filter { it != icon }.forEach { setEnabled(it, false) }
    }

    private fun setEnabled(icon: AppIcon, enabled: Boolean) {
        val component =
            ComponentName(
                context,
                "${MainActivity::class.java.name.substringBeforeLast('.')}.${icon.launcherName}",
            )
        val state =
            if (enabled) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        val packageManager = context.packageManager
        if (packageManager.getComponentEnabledSetting(component) == state) return
        packageManager.setComponentEnabledSetting(component, state, PackageManager.DONT_KILL_APP)
    }
}
