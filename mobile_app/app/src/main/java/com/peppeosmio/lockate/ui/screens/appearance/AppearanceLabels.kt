package com.peppeosmio.lockate.ui.screens.appearance

import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.domain.AccentPreset
import com.peppeosmio.lockate.domain.ThemeMode
import com.peppeosmio.lockate.utils.UiText

/** "Dark": the segmented button */
fun ThemeMode.label(): UiText =
    UiText.Res(
        when (this) {
            ThemeMode.System -> R.string.settings_theme_mode_system
            ThemeMode.Light -> R.string.settings_theme_mode_light
            ThemeMode.Dark -> R.string.settings_theme_mode_dark
        }
    )

/** "Dark theme": the Appearance row */
fun ThemeMode.summaryLabel(): UiText =
    UiText.Res(
        when (this) {
            ThemeMode.System -> R.string.settings_theme_system
            ThemeMode.Light -> R.string.settings_theme_light
            ThemeMode.Dark -> R.string.settings_theme_dark
        }
    )

fun AccentPreset.label(): UiText =
    UiText.Res(
        when (this) {
            AccentPreset.Orange -> R.string.settings_accent_orange
            AccentPreset.Red -> R.string.settings_accent_red
            AccentPreset.Pink -> R.string.settings_accent_pink
            AccentPreset.Purple -> R.string.settings_accent_purple
            AccentPreset.Blue -> R.string.settings_accent_blue
            AccentPreset.Teal -> R.string.settings_accent_teal
            AccentPreset.Green -> R.string.settings_accent_green
        }
    )
