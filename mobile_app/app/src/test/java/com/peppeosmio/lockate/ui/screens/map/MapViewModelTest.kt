package com.peppeosmio.lockate.ui.screens.map

import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.service.ConnectionService
import com.peppeosmio.lockate.service.MapStyleService
import com.peppeosmio.lockate.service.anonymous_group.AnonymousGroupService
import com.peppeosmio.lockate.utils.SnackbarErrorMessage
import com.peppeosmio.lockate.utils.UiText
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MapViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    private fun viewModel() =
        MapViewModel(
            mockk<ConnectionService>(relaxed = true) {
                every { events } returns MutableSharedFlow()
                coEvery { listConnectionSettings() } returns emptyList()
                coEvery { getLastAGInternalId(any()) } returns null
            },
            mockk<AnonymousGroupService>(relaxed = true) {
                every { events } returns MutableSharedFlow()
                coEvery { listLocalAnonymousGroups(any()) } returns emptyList()
            },
            mockk(relaxed = true),
            mockk<MapStyleService> { every { mapStyleUrls } returns emptyFlow() },
        )

    private val error = SnackbarErrorMessage(UiText.Res(R.string.error_connection))

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `switching server closes the error dialog of the previous one`() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            runCurrent()
            viewModel.selectConnection(1)
            runCurrent()
            viewModel.showErrorDialog(error)

            viewModel.selectConnection(2)
            runCurrent()

            assertNull(viewModel.state.value.dialogError)
            assertEquals(2L, viewModel.state.value.selectedConnectionId)
        }

    @Test
    fun `picking the server already shown keeps its error dialog`() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            runCurrent()
            viewModel.selectConnection(1)
            runCurrent()
            viewModel.showErrorDialog(error)

            viewModel.selectConnection(1)
            runCurrent()

            assertEquals(error, viewModel.state.value.dialogError)
        }
}
