package com.peppeosmio.lockate.ui.screens.places

import com.peppeosmio.lockate.domain.Coordinates
import com.peppeosmio.lockate.exceptions.LocationDisabledException
import com.peppeosmio.lockate.platform_service.LocationService
import com.peppeosmio.lockate.service.anonymous_group.AnonymousGroupService
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/** Where the map of a new place starts */
@OptIn(ExperimentalCoroutinesApi::class)
class PlaceEditorStartTest {

    private val dispatcher = StandardTestDispatcher()
    private val gps = Coordinates(45.0, 9.0)
    private val lastKnown = Coordinates(41.0, 12.0)
    private val locationService = mockk<LocationService>()
    private val anonymousGroupService =
        mockk<AnonymousGroupService>(relaxed = true) {
            coEvery { getMyLastCoordinates() } returns lastKnown
            coEvery { getLocalAGMembers(any()) } returns emptyList()
            coEvery { listPlaces(any()) } returns emptyList()
        }

    @Before fun setUp() = Dispatchers.setMain(dispatcher)

    @After fun tearDown() = Dispatchers.resetMain()

    private fun newPlace(): PlaceEditorState {
        val viewModel =
            PlaceEditorViewModel(
                anonymousGroupService,
                locationService,
                mockk(relaxed = true),
                mockk(),
            )
        viewModel.load(1, placeId = null)
        dispatcher.scheduler.advanceUntilIdle()
        return viewModel.state.value.also { assertFalse(it.isLoading) }
    }

    @Test
    fun `on the GPS position when there is one`() =
        runTest(dispatcher) {
            coEvery { locationService.getCurrentLocation() } returns gps
            val state = newPlace()
            assertEquals(gps, state.initialCamera)
            assertEquals(gps, state.myLocation)
        }

    @Test
    fun `on our last known position when the GPS is off, without drawing us there`() =
        runTest(dispatcher) {
            coEvery { locationService.getCurrentLocation() } throws LocationDisabledException()
            val state = newPlace()
            assertEquals(lastKnown, state.initialCamera)
            assertNull(state.myLocation)
        }

    @Test
    fun `on our last known position when the GPS takes too long`() =
        runTest(dispatcher) {
            coEvery { locationService.getCurrentLocation() } coAnswers { awaitCancellation() }
            assertEquals(lastKnown, newPlace().initialCamera)
        }

    @Test
    fun `on Naples when no group ever had our position`() =
        runTest(dispatcher) {
            coEvery { locationService.getCurrentLocation() } returns null
            coEvery { anonymousGroupService.getMyLastCoordinates() } returns null
            assertEquals(Coordinates.NAPOLI, newPlace().initialCamera)
        }
}
