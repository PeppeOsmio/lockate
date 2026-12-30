package com.peppeosmio.lockate.ui.screens.places

import com.peppeosmio.lockate.domain.Coordinates
import com.peppeosmio.lockate.domain.anonymous_group.Place
import com.peppeosmio.lockate.platform_service.LocationService
import com.peppeosmio.lockate.service.SearchResult
import com.peppeosmio.lockate.service.anonymous_group.AnonymousGroupService
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The place is the centre of the map: what moves the map moves the place */
@OptIn(ExperimentalCoroutinesApi::class)
class PlaceEditorCenterTest {

    private val dispatcher = StandardTestDispatcher()
    private val somewhere = Coordinates(45.0, 9.0)
    private val home = Place("home", "Home", Coordinates(41.0, 12.0), 100.0)
    private val anonymousGroupService =
        mockk<AnonymousGroupService>(relaxed = true) {
            coEvery { getMyLastCoordinates() } returns null
            coEvery { getLocalAGMembers(any()) } returns emptyList()
            coEvery { listPlaces(any()) } returns listOf(home)
        }

    @Before fun setUp() = Dispatchers.setMain(dispatcher)

    @After fun tearDown() = Dispatchers.resetMain()

    private fun editor(
        placeId: String?,
        gps: Coordinates? = home.center,
        start: Coordinates? = null,
    ): PlaceEditorViewModel {
        val locationService =
            mockk<LocationService> { coEvery { getCurrentLocation() } returns gps }
        val viewModel =
            PlaceEditorViewModel(
                anonymousGroupService,
                locationService,
                mockk(relaxed = true),
                mockk(),
            )
        viewModel.load(1, placeId, start)
        dispatcher.scheduler.advanceUntilIdle()
        return viewModel
    }

    @Test
    fun `a new place only needs a name`() =
        runTest(dispatcher) {
            val viewModel = editor(placeId = null)
            assertFalse(viewModel.state.value.canSave)
            viewModel.setName("School")
            assertTrue(viewModel.state.value.canSave)
        }

    @Test
    fun `is saved where the centre of the map is`() =
        runTest(dispatcher) {
            val viewModel = editor(placeId = "home")
            assertEquals(home.center, viewModel.state.value.initialCamera)
            viewModel.save(somewhere)
            advanceUntilIdle()
            coVerify {
                anonymousGroupService.upsertPlace(any(), any(), home.copy(center = somewhere))
            }
        }

    @Test
    fun `a search result moves the map and names the place`() =
        runTest(dispatcher) {
            val viewModel = editor(placeId = null)
            viewModel.selectResult(SearchResult("School", "Via Roma", somewhere))
            assertEquals(somewhere, viewModel.cameraEvents.first())
            assertEquals("School", viewModel.state.value.name)
        }

    @Test
    fun `written coordinates move the map`() =
        runTest(dispatcher) {
            val viewModel = editor(placeId = null)
            viewModel.setSearchQuery("45, 9", near = home.center)
            viewModel.selectSearchCoordinates()
            assertEquals(somewhere, viewModel.cameraEvents.first())
        }

    @Test
    fun `a place that couldn't be read can't be saved over`() =
        runTest(dispatcher) {
            coEvery { anonymousGroupService.listPlaces(any()) } throws IllegalStateException()
            val viewModel = editor(placeId = "home")
            viewModel.setName("Home")
            assertFalse(viewModel.state.value.canSave)
        }

    @Test
    fun `without our position a new place can't be saved where the map happens to open`() =
        runTest(dispatcher) {
            val viewModel = editor(placeId = null, gps = null)
            viewModel.setName("School")
            assertFalse(viewModel.state.value.canSave)
            viewModel.choosePoint()
            assertTrue(viewModel.state.value.canSave)
        }

    @Test
    fun `without our position a place with a point can still be saved`() =
        runTest(dispatcher) {
            assertTrue(editor(placeId = "home", gps = null).state.value.canSave)
            val fromHistory = editor(placeId = null, gps = null, start = somewhere)
            fromHistory.setName("School")
            assertTrue(fromHistory.state.value.canSave)
        }
}
