package com.peppeosmio.lockate.ui.screens.connection_settings

import com.peppeosmio.lockate.ui.routes.ServerScreenMode
import com.peppeosmio.lockate.ui.screens.join_anonymous_group.NewServerInvite
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Test

class ConnectionSettingsInviteTest {

    private val invite = NewServerInvite("https://lockate.rossi.it", "https://join.lockate.org/#x")

    private fun viewModel() =
        ConnectionSettingsViewModel(mockk(relaxed = true), mockk(relaxed = true)).apply {
            load(ServerScreenMode.Add, connectionId = null)
        }

    @Test
    fun `an invite fills the address, the name and the link`() {
        val viewModel = viewModel()
        viewModel.applyInvite(invite)
        val state = viewModel.state.value
        assertEquals("https://lockate.rossi.it", state.url)
        assertEquals("lockate.rossi.it", state.name)
        assertEquals("https://join.lockate.org/#x", state.inviteLink)
    }

    @Test
    fun `an invite keeps a name the user wrote`() {
        val viewModel = viewModel()
        viewModel.onNameChanged("Rossi family")
        viewModel.applyInvite(invite)
        assertEquals("Rossi family", viewModel.state.value.name)
    }
}
