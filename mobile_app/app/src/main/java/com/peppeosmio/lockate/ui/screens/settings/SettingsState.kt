package com.peppeosmio.lockate.ui.screens.settings

import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.domain.Accent
import com.peppeosmio.lockate.domain.Appearance
import com.peppeosmio.lockate.domain.LanguageChoice
import com.peppeosmio.lockate.domain.languageName
import com.peppeosmio.lockate.ui.screens.appearance.label
import com.peppeosmio.lockate.ui.screens.appearance.summaryLabel
import com.peppeosmio.lockate.utils.LockatePermission
import com.peppeosmio.lockate.utils.UiText

/** A URL the user can point at another service */
enum class SettingsUrl {
    LightStyle,
    DarkStyle,
    PlaceSearch,
}

/** The URL being edited in the dialog. [isError]: the last check failed */
data class UrlDraft(
    val url: SettingsUrl,
    val text: String,
    val isChecking: Boolean = false,
    val isError: Boolean = false,
)

/** Saved URLs: null means the default */
data class SettingsState(
    val appearance: Appearance = Appearance(),
    val urls: Map<SettingsUrl, String?> = emptyMap(),
    val draft: UrlDraft? = null,
    val permissions: Map<LockatePermission, Boolean> = emptyMap(),
    /** Null where the app can't have its own language (Android 12) */
    val language: LanguageChoice? = null,
    val isLanguageDialogOpen: Boolean = false,
)

/** A saved URL as the row shows it: the default's name, or the address without its scheme */
fun urlSummary(url: SettingsUrl, saved: String?): UiText =
    saved?.let { UiText.Raw(it.substringAfter("://").trimEnd('/')) }
        ?: UiText.Res(
            when (url) {
                SettingsUrl.LightStyle -> R.string.settings_url_light_style_default
                SettingsUrl.DarkStyle -> R.string.settings_url_dark_style_default
                SettingsUrl.PlaceSearch -> R.string.settings_url_place_search_default
            }
        )

/** The Permissions row: "Location all the time · notifications on" */
fun permissionsSummary(granted: Map<LockatePermission, Boolean>): UiText {
    val location =
        UiText.Res(
            when {
                granted[LockatePermission.LocationAllTheTime] == true ->
                    R.string.settings_permission_always
                granted[LockatePermission.PreciseLocation] == true ->
                    R.string.settings_permission_while_open
                else -> R.string.settings_permission_none
            }
        )
    val notifications =
        granted[LockatePermission.Notifications]?.let {
            UiText.Res(
                if (it) R.string.settings_permission_notifications_on
                else R.string.settings_permission_notifications_off
            )
        }
    return joinSummary(location, notifications)
}

/** The Appearance row: "System theme · Orange" */
fun appearanceSummary(appearance: Appearance): UiText {
    val accent =
        when (val accent = appearance.accent) {
            is Accent.Preset -> accent.preset.label()
            Accent.System -> UiText.Res(R.string.settings_accent_system_summary)
            is Accent.Custom -> UiText.Res(R.string.settings_accent_custom_summary)
        }
    return joinSummary(appearance.themeMode.summaryLabel(), accent)
}

/** The Language row: "Phone's language · English", or the language chosen: "Italiano" */
fun languageSummary(language: LanguageChoice): UiText =
    language.selected?.let { UiText.Raw(languageName(it)) }
        ?: joinSummary(
            UiText.Res(R.string.settings_language_phone),
            UiText.Raw(languageName(language.phone)),
        )

private fun joinSummary(first: UiText, second: UiText?): UiText =
    second?.let { UiText.Res(R.string.settings_summary_join, first, it) } ?: first
