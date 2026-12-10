package com.peppeosmio.lockate.service.version

import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.data.version.ServerVersionDto
import com.peppeosmio.lockate.utils.UiText

/** The major of the Lockate API this app speaks: `/api/v1` (docs/versioning.md). */
const val APP_API = 1

enum class ApiCompatibility {
    Compatible,
    ServerTooOld,
    AppTooOld,
}

/**
 * [serverApis] is what the server's `GET /api/version` lists; null when it has no such endpoint,
 * which only servers older than 0.7.0 lack.
 */
fun apiCompatibility(serverApis: List<Int>?): ApiCompatibility =
    when {
        serverApis == null -> ApiCompatibility.ServerTooOld
        APP_API in serverApis -> ApiCompatibility.Compatible
        serverApis.all { it < APP_API } -> ApiCompatibility.ServerTooOld
        else -> ApiCompatibility.AppTooOld
    }

/** What the server list shows about a server's version; [server] is null without `/api/version`. */
fun serverVersionLabel(server: ServerVersionDto?): UiText =
    when (apiCompatibility(server?.apis)) {
        ApiCompatibility.Compatible ->
            UiText.Res(R.string.settings_server_version, server!!.version)
        ApiCompatibility.ServerTooOld ->
            server?.let { UiText.Res(R.string.settings_server_version_old, it.version) }
                ?: UiText.Res(R.string.settings_server_version_unknown)
        ApiCompatibility.AppTooOld ->
            UiText.Res(R.string.settings_server_version_app_old, server!!.version)
    }

/** Why a server can't be added, or null when it speaks our API. */
fun incompatibilityMessage(compatibility: ApiCompatibility): UiText? =
    when (compatibility) {
        ApiCompatibility.Compatible -> null
        ApiCompatibility.ServerTooOld -> UiText.Res(R.string.settings_server_incompatible_old)
        ApiCompatibility.AppTooOld -> UiText.Res(R.string.settings_server_incompatible_app_old)
    }
