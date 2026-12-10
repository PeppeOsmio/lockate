package com.peppeosmio.lockate.service.version

import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.data.version.ServerVersionDto
import com.peppeosmio.lockate.utils.UiText
import org.junit.Assert.assertEquals
import org.junit.Test

class ApiCompatibilityTest {

    @Test
    fun `a server serving our API is compatible`() {
        assertEquals(ApiCompatibility.Compatible, apiCompatibility(listOf(APP_API)))
        assertEquals(ApiCompatibility.Compatible, apiCompatibility(listOf(APP_API, APP_API + 1)))
    }

    @Test
    fun `a server without the version endpoint is older than 1_0`() {
        assertEquals(ApiCompatibility.ServerTooOld, apiCompatibility(null))
    }

    @Test
    fun `a server serving only older APIs needs an update`() {
        assertEquals(ApiCompatibility.ServerTooOld, apiCompatibility(listOf(APP_API - 1)))
    }

    @Test
    fun `a server serving only newer APIs needs a newer app`() {
        assertEquals(ApiCompatibility.AppTooOld, apiCompatibility(listOf(APP_API + 1)))
    }

    @Test
    fun `the server list shows the version and what to update`() {
        assertEquals(
            UiText.Res(R.string.settings_server_version, "1.2.0"),
            serverVersionLabel(ServerVersionDto("1.2.0", listOf(APP_API))),
        )
        assertEquals(
            UiText.Res(R.string.settings_server_version_unknown),
            serverVersionLabel(null),
        )
        assertEquals(
            UiText.Res(R.string.settings_server_version_old, "0.9.0"),
            serverVersionLabel(ServerVersionDto("0.9.0", listOf(APP_API - 1))),
        )
        assertEquals(
            UiText.Res(R.string.settings_server_version_app_old, "2.0.0"),
            serverVersionLabel(ServerVersionDto("2.0.0", listOf(APP_API + 1))),
        )
    }

    @Test
    fun `only an incompatible server is refused, saying what to update`() {
        assertEquals(null, incompatibilityMessage(ApiCompatibility.Compatible))
        assertEquals(
            UiText.Res(R.string.settings_server_incompatible_old),
            incompatibilityMessage(ApiCompatibility.ServerTooOld),
        )
        assertEquals(
            UiText.Res(R.string.settings_server_incompatible_app_old),
            incompatibilityMessage(ApiCompatibility.AppTooOld),
        )
    }
}
