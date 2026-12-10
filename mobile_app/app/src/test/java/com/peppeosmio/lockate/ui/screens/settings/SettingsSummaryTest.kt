package com.peppeosmio.lockate.ui.screens.settings

import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.domain.Accent
import com.peppeosmio.lockate.domain.AccentPreset
import com.peppeosmio.lockate.domain.Appearance
import com.peppeosmio.lockate.domain.LanguageChoice
import com.peppeosmio.lockate.domain.ThemeMode
import com.peppeosmio.lockate.utils.LockatePermission
import com.peppeosmio.lockate.utils.UiText
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsSummaryTest {
    private fun joined(first: Int, second: Int) =
        UiText.Res(R.string.settings_summary_join, UiText.Res(first), UiText.Res(second))

    @Test
    fun `the appearance row says the theme and the colour`() {
        assertEquals(
            joined(R.string.settings_theme_system, R.string.settings_accent_orange),
            appearanceSummary(Appearance()),
        )
        assertEquals(
            joined(R.string.settings_theme_dark, R.string.settings_accent_blue),
            appearanceSummary(Appearance(ThemeMode.Dark, Accent.Preset(AccentPreset.Blue))),
        )
        assertEquals(
            joined(R.string.settings_theme_light, R.string.settings_accent_system_summary),
            appearanceSummary(Appearance(ThemeMode.Light, Accent.System)),
        )
        assertEquals(
            joined(R.string.settings_theme_system, R.string.settings_accent_custom_summary),
            appearanceSummary(Appearance(accent = Accent.Custom(0))),
        )
    }

    @Test
    fun `a default url reads as the service's name`() {
        assertEquals(
            UiText.Res(R.string.settings_url_light_style_default),
            urlSummary(SettingsUrl.LightStyle, null),
        )
        assertEquals(
            UiText.Res(R.string.settings_url_place_search_default),
            urlSummary(SettingsUrl.PlaceSearch, null),
        )
    }

    @Test
    fun `a custom url reads without its scheme`() {
        assertEquals(
            UiText.Raw("tiles.mymaps.example/styles/dark"),
            urlSummary(SettingsUrl.DarkStyle, "https://tiles.mymaps.example/styles/dark/"),
        )
    }

    @Test
    fun `the permissions row says how location and notifications are set`() {
        assertEquals(
            joined(
                R.string.settings_permission_always,
                R.string.settings_permission_notifications_on,
            ),
            permissionsSummary(
                mapOf(
                    LockatePermission.PreciseLocation to true,
                    LockatePermission.LocationAllTheTime to true,
                    LockatePermission.Notifications to true,
                )
            ),
        )
        assertEquals(
            joined(
                R.string.settings_permission_while_open,
                R.string.settings_permission_notifications_off,
            ),
            permissionsSummary(
                mapOf(
                    LockatePermission.PreciseLocation to true,
                    LockatePermission.LocationAllTheTime to false,
                    LockatePermission.Notifications to false,
                )
            ),
        )
    }

    @Test
    fun `without the notifications permission to ask, the row says only location`() {
        assertEquals(UiText.Res(R.string.settings_permission_none), permissionsSummary(emptyMap()))
    }

    @Test
    fun `the language row says the phone's language when it follows the phone`() {
        assertEquals(
            UiText.Res(
                R.string.settings_summary_join,
                UiText.Res(R.string.settings_language_phone),
                UiText.Raw("Italiano"),
            ),
            languageSummary(LanguageChoice(null, "it", listOf("en", "it"))),
        )
    }

    @Test
    fun `the language row names the language chosen`() {
        assertEquals(
            UiText.Raw("English"),
            languageSummary(LanguageChoice("en", "it", listOf("en", "it"))),
        )
    }
}
