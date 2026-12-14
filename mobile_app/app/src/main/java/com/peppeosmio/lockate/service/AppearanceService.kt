package com.peppeosmio.lockate.service

import android.app.UiModeManager
import android.content.Context
import android.os.Build
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.peppeosmio.lockate.domain.Accent
import com.peppeosmio.lockate.domain.Appearance
import com.peppeosmio.lockate.domain.ThemeMode
import com.peppeosmio.lockate.domain.appearanceOf
import com.peppeosmio.lockate.platform_service.AppIconService
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** The theme and the accent chosen on this phone, and the launcher icon that goes with them */
class AppearanceService(
    private val context: Context,
    private val appIconService: AppIconService,
) {

    val appearance: Flow<Appearance> = context.dataStore.data.map { it.appearance() }

    /** The last custom colour, kept while another accent is in use so the dialog opens on it */
    val customAccent: Flow<Int?> = context.dataStore.data.map { it[ConfigSettings.CUSTOM_ACCENT] }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[ConfigSettings.THEME_MODE] = mode.name }
        // Android 12+ keeps it too, so the window it draws before the app's first frame already
        // has the right background
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        context
            .getSystemService(UiModeManager::class.java)
            .setApplicationNightMode(
                when (mode) {
                    ThemeMode.System -> UiModeManager.MODE_NIGHT_AUTO
                    ThemeMode.Light -> UiModeManager.MODE_NIGHT_NO
                    ThemeMode.Dark -> UiModeManager.MODE_NIGHT_YES
                }
            )
    }

    suspend fun setAccent(accent: Accent) {
        val prefs =
            context.dataStore.edit {
                it[ConfigSettings.ACCENT] = accent.key
                if (accent is Accent.Custom) it[ConfigSettings.CUSTOM_ACCENT] = accent.argb
            }
        appIconService.request(prefs.appearance().iconPreset)
    }

    suspend fun setIconFollowsAccent(follows: Boolean) {
        val prefs = context.dataStore.edit { it[ConfigSettings.APP_ICON_FOLLOWS_ACCENT] = follows }
        appIconService.request(prefs.appearance().iconPreset)
    }

    private fun Preferences.appearance(): Appearance =
        appearanceOf(
            themeMode = this[ConfigSettings.THEME_MODE],
            accent = this[ConfigSettings.ACCENT],
            customAccent = this[ConfigSettings.CUSTOM_ACCENT],
            iconFollowsAccent = this[ConfigSettings.APP_ICON_FOLLOWS_ACCENT],
        )
}
