package com.peppeosmio.lockate.ui.screens.loading

import com.peppeosmio.lockate.domain.Connection
import com.peppeosmio.lockate.service.ConnectionService
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LoadingViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(connections: List<Connection>) =
        LoadingViewModel(
            mockk<ConnectionService> { coEvery { listConnectionSettings() } returns connections }
        )

    @Test
    fun `a phone without a server starts on the onboarding`() =
        runTest(dispatcher) {
            val viewModel = viewModel(emptyList())
            runCurrent()
            assertEquals(StartScreen.Onboarding, viewModel.startScreen.value)
        }

    @Test
    fun `a phone with a server starts on the map`() =
        runTest(dispatcher) {
            val viewModel =
                viewModel(
                    listOf(Connection(id = 1, name = "Home", url = "https://a.b", apiKey = null))
                )
            runCurrent()
            assertEquals(StartScreen.Map, viewModel.startScreen.value)
        }
}
