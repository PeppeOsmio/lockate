package com.peppeosmio.lockate.ui.screens.settings

import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.service.PermissionsService
import com.peppeosmio.lockate.utils.LockatePermission
import com.peppeosmio.lockate.utils.UiText
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `the permissions row is right as soon as the screen opens`() {
        val viewModel =
            SettingsViewModel(
                mockk { every { appearance } returns emptyFlow() },
                mockk { every { mapStyleUrls } returns emptyFlow() },
                mockk { every { geocoderUrl } returns emptyFlow() },
                mockk<PermissionsService> {
                    every { granted() } returns
                        LockatePermission.asked.associateWith {
                            it != LockatePermission.PhysicalActivity
                        }
                },
                mockk(relaxed = true),
            )
        assertEquals(
            UiText.Res(R.string.settings_permissions_some_missing),
            permissionsSummary(viewModel.state.value.permissions),
        )
    }
}
