package com.peppeosmio.lockate.platform_service

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import com.peppeosmio.lockate.MainActivity
import com.peppeosmio.lockate.domain.AccentPreset

/**
 * Android has no API to recolour a launcher icon: each preset has its own launcher entry in the
 * manifest (an activity-alias of MainActivity with its icon), and only one is enabled.
 *
 * Disabling the entry the app was opened from closes its task, so a new icon is only requested
 * while the app is in use and applied when it leaves the screen.
 */
class AppIconService(private val context: Context) {

    @Volatile private var requested: AccentPreset? = null

    fun request(preset: AccentPreset) {
        requested = preset
    }

    /** Called when the app leaves the screen */
    fun applyRequested() {
        val preset = requested ?: return
        requested = null
        // the new entry comes first, so the app is never without one in the launcher
        setEnabled(preset, true)
        AccentPreset.entries.filter { it != preset }.forEach { setEnabled(it, false) }
    }

    private fun setEnabled(preset: AccentPreset, enabled: Boolean) {
        val component = ComponentName(context, launcherAliasOf(preset))
        val state =
            if (enabled) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        val packageManager = context.packageManager
        if (packageManager.getComponentEnabledSetting(component) == state) return
        packageManager.setComponentEnabledSetting(component, state, PackageManager.DONT_KILL_APP)
    }
}

/** The activity-alias in the manifest, `.LauncherOrange` and so on */
fun launcherAliasOf(preset: AccentPreset): String =
    "${MainActivity::class.java.name.substringBeforeLast('.')}.Launcher${preset.name}"
