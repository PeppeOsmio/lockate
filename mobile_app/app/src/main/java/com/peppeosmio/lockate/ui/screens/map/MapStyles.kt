package com.peppeosmio.lockate.ui.screens.map

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/** The address of the folder inside the app with the styles that `map_style/` generates */
private const val BUNDLED_STYLES_URL = "file:///android_asset/map/"

const val DEFAULT_LIGHT_STYLE_URL = "${BUNDLED_STYLES_URL}map-light.json"
const val DEFAULT_DARK_STYLE_URL = "${BUNDLED_STYLES_URL}map-dark.json"

fun resolveMapStyleUrl(isDarkTheme: Boolean, customLight: String?, customDark: String?): String {
    val custom = (if (isDarkTheme) customDark else customLight)?.trim()
    return custom?.takeIf { it.isNotEmpty() }
        ?: if (isDarkTheme) DEFAULT_DARK_STYLE_URL else DEFAULT_LIGHT_STYLE_URL
}

fun isValidStyleJson(json: String): Boolean {
    val style =
        try {
            Json.parseToJsonElement(json) as? JsonObject
        } catch (_: Exception) {
            null
        } ?: return false
    return "version" in style && "sources" in style
}
