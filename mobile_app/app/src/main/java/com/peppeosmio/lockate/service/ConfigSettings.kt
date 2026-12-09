package com.peppeosmio.lockate.service

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "lockate")

object ConfigSettings {
    val SELECTED_CONNECTION_SETTINGS_ID = longPreferencesKey("selected_connection_settings_id")
    val LAST_MAP_LOCATION = stringPreferencesKey("last_map_location")
    val MAP_STYLE_URL_LIGHT = stringPreferencesKey("map_style_url_light")
    val MAP_STYLE_URL_DARK = stringPreferencesKey("map_style_url_dark")
    val GEOCODER_URL = stringPreferencesKey("geocoder_url")
    val THEME_MODE = stringPreferencesKey("theme_mode")
    val ACCENT = stringPreferencesKey("accent")
    val CUSTOM_ACCENT = intPreferencesKey("custom_accent")
    val APP_ICON_FOLLOWS_ACCENT = booleanPreferencesKey("app_icon_follows_accent")

    fun lastAGInternalId(connectionId: Long) =
        longPreferencesKey("last_ag_internal_id_$connectionId")
}
