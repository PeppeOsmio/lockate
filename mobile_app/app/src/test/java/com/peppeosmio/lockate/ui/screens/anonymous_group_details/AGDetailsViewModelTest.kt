package com.peppeosmio.lockate.ui.screens.anonymous_group_details

import android.util.Log
import com.peppeosmio.lockate.domain.Coordinates
import com.peppeosmio.lockate.platform_service.DeviceOrientationService
import com.peppeosmio.lockate.platform_service.LocationService
import com.peppeosmio.lockate.service.anonymous_group.AnonymousGroupService
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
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
class AGDetailsViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val currentLocation = CompletableDeferred<Coordinates?>()
    private var gpsCollectors = 0

    private val locationService =
        mockk<LocationService> {
            coEvery { getCurrentLocation() } coAnswers { currentLocation.await() }
            every { getLocationUpdates(any()) } returns
                flow {
                    gpsCollectors++
                    try {
                        awaitCancellation()
                    } finally {
                        gpsCollectors--
                    }
                }
        }

    private fun viewModel() =
        AGDetailsViewModel(
            mockk<AnonymousGroupService> { every { events } returns MutableSharedFlow() },
            locationService,
            mockk(relaxed = true),
            mockk<DeviceOrientationService> {
                every { getOrientationUpdates() } returns emptyFlow()
            },
        )

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        mockkStatic(Log::class)
        every { Log.d(any(), any()) } returns 0
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        unmockkAll()
    }

    @Test
    fun `a map that is never started doesn't use the GPS`() =
        runTest(dispatcher) {
            viewModel()
            currentLocation.complete(Coordinates(45.0, 9.0))
            runCurrent()

            assertEquals(0, gpsCollectors)
            coVerify(exactly = 0) { locationService.getCurrentLocation() }
        }

    @Test
    fun `a map stopped while it looks for our location doesn't follow it in the background`() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            viewModel.resumeMyLocation()
            runCurrent()

            viewModel.pauseMyLocation()
            currentLocation.complete(Coordinates(45.0, 9.0))
            runCurrent()
            assertEquals(0, gpsCollectors)

            viewModel.resumeMyLocation()
            runCurrent()
            assertEquals(1, gpsCollectors)
        }

    @Test
    fun `a map stopped while it follows our location releases the GPS until it is back`() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            viewModel.resumeMyLocation()
            currentLocation.complete(Coordinates(45.0, 9.0))
            runCurrent()
            assertEquals(1, gpsCollectors)

            viewModel.pauseMyLocation()
            runCurrent()
            assertEquals(0, gpsCollectors)

            viewModel.resumeMyLocation()
            runCurrent()
            assertEquals(1, gpsCollectors)
        }
}
