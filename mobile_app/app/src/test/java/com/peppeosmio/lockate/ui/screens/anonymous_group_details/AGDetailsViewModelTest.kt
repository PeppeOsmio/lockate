package com.peppeosmio.lockate.ui.screens.anonymous_group_details

import android.util.Log
import com.peppeosmio.lockate.domain.Coordinates
import com.peppeosmio.lockate.domain.LocationFix
import com.peppeosmio.lockate.domain.LocationRecord
import com.peppeosmio.lockate.domain.UserActivity
import com.peppeosmio.lockate.domain.anonymous_group.AGLocationUpdate
import com.peppeosmio.lockate.domain.anonymous_group.AGMember
import com.peppeosmio.lockate.domain.anonymous_group.AnonymousGroup
import com.peppeosmio.lockate.exceptions.NoPermissionException
import com.peppeosmio.lockate.platform_service.DeviceOrientationService
import com.peppeosmio.lockate.platform_service.LocationService
import com.peppeosmio.lockate.service.anonymous_group.AnonymousGroupService
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkAll
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDateTime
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
            every { getMapLocationUpdates() } returns
                flow {
                    gpsCollectors++
                    try {
                        awaitCancellation()
                    } finally {
                        gpsCollectors--
                    }
                }
        }

    private val someTime = LocalDateTime(2026, 11, 28, 10, 0)
    private val marco =
        AGMember(
            1,
            "marco",
            "Marco",
            someTime,
            LocationRecord(Coordinates(40.85, 14.27), someTime, UserActivity.Still),
            isAGAdmin = false,
        )
    private val anonymousGroupService =
        mockk<AnonymousGroupService>(relaxed = true) {
            every { events } returns MutableSharedFlow()
            coEvery { getAGByInternalId(1) } returns
                mockk<AnonymousGroup>(relaxed = true) { every { memberId } returns "me" }
            coEvery { getLocalAGMembers(any()) } returns listOf(marco)
            coEvery { getMyLastCoordinates() } returns null
        }

    private fun viewModel() =
        AGDetailsViewModel(
            anonymousGroupService,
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
    fun `our location found after a member was picked leaves the camera on them`() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            viewModel.resumeMyLocation()
            viewModel.selectGroup(1, 1)
            runCurrent()
            viewModel.selectMember("marco")
            currentLocation.complete(Coordinates(45.0, 9.0))
            runCurrent()

            val targets = mutableListOf<Coordinates>()
            val camera = launch {
                viewModel.cameraPositionEvents.collect { targets.add(it.coordinates) }
            }
            runCurrent()
            camera.cancel()
            assertEquals(listOf(Coordinates(40.85, 14.27)), targets)
            assertEquals(1, gpsCollectors)
        }

    @Test
    fun `our location followed after a member was picked leaves the camera on them`() =
        runTest(dispatcher) {
            every { locationService.getMapLocationUpdates() } returns
                flowOf(LocationFix(Coordinates(45.0, 9.0), 5f, atMillis = 0))
            val viewModel = viewModel()
            viewModel.resumeMyLocation()
            viewModel.selectGroup(1, 1)
            runCurrent()
            // stopped before the first fix, and back from a tapped notification
            viewModel.pauseMyLocation()
            viewModel.selectMember("marco")
            viewModel.resumeMyLocation()
            runCurrent()

            val targets = mutableListOf<Coordinates>()
            val camera = launch {
                viewModel.cameraPositionEvents.collect { targets.add(it.coordinates) }
            }
            runCurrent()
            camera.cancel()
            assertEquals(listOf(Coordinates(40.85, 14.27)), targets)
        }

    @Test
    fun `our location found after a member was closed leaves the camera where they were`() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            val targets = mutableListOf<Coordinates>()
            val camera = launch {
                viewModel.cameraPositionEvents.collect { targets.add(it.coordinates) }
            }
            viewModel.resumeMyLocation()
            viewModel.selectGroup(1, 1)
            runCurrent()
            viewModel.selectMember("marco")
            runCurrent()
            viewModel.clearSelectedMember()
            currentLocation.complete(Coordinates(45.0, 9.0))
            runCurrent()
            camera.cancel()
            assertEquals(listOf(Coordinates(40.85, 14.27)), targets)
        }

    @Test
    fun `our location found after the group was reloaded leaves the camera on the member`() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            val targets = mutableListOf<Coordinates>()
            val camera = launch {
                viewModel.cameraPositionEvents.collect { targets.add(it.coordinates) }
            }
            viewModel.resumeMyLocation()
            viewModel.selectGroup(1, 1)
            runCurrent()
            viewModel.selectMember("marco")
            runCurrent()
            viewModel.selectGroup(1, 1)
            runCurrent()
            currentLocation.complete(Coordinates(45.0, 9.0))
            runCurrent()
            camera.cancel()
            assertEquals(listOf(Coordinates(40.85, 14.27)), targets)
        }

    @Test
    fun `a member picked while the map looks for us keeps the camera`() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            val targets = mutableListOf<Coordinates>()
            val camera = launch {
                viewModel.cameraPositionEvents.collect { targets.add(it.coordinates) }
            }
            viewModel.resumeMyLocation()
            viewModel.selectGroup(1, 1)
            runCurrent()
            viewModel.onTapMyLocation()
            runCurrent()
            viewModel.selectMember("marco")
            runCurrent()
            currentLocation.complete(Coordinates(45.0, 9.0))
            runCurrent()
            camera.cancel()
            assertEquals(listOf(Coordinates(40.85, 14.27)), targets)
        }

    @Test
    fun `asking for our location after a member moves the camera to us`() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            val targets = mutableListOf<Coordinates>()
            val camera = launch {
                viewModel.cameraPositionEvents.collect { targets.add(it.coordinates) }
            }
            viewModel.resumeMyLocation()
            viewModel.selectGroup(1, 1)
            runCurrent()
            viewModel.selectMember("marco")
            runCurrent()
            viewModel.onTapMyLocation()
            runCurrent()
            currentLocation.complete(Coordinates(45.0, 9.0))
            runCurrent()
            camera.cancel()
            assertEquals(Coordinates(45.0, 9.0), targets.last())
        }

    @Test
    fun `a map opened for a member opens straight on them`() =
        runTest(dispatcher) {
            coEvery { anonymousGroupService.getMyLastCoordinates() } returns Coordinates(41.0, 12.0)
            val viewModel = viewModel()
            val targets = mutableListOf<CameraTarget>()
            val camera = launch { viewModel.cameraPositionEvents.collect { targets.add(it) } }
            viewModel.waitForMember()
            viewModel.resumeMyLocation()
            viewModel.selectGroup(1, 1)
            runCurrent()
            currentLocation.complete(Coordinates(45.0, 9.0))
            runCurrent()
            assertEquals(emptyList<CameraTarget>(), targets)
            viewModel.selectMember("marco")
            runCurrent()
            camera.cancel()
            assertEquals(
                listOf(CameraTarget(Coordinates(40.85, 14.27), isAnimated = false)),
                targets,
            )
        }

    @Test
    fun `a map opened for a member that is gone opens on our last known position`() =
        runTest(dispatcher) {
            coEvery { anonymousGroupService.getMyLastCoordinates() } returns Coordinates(41.0, 12.0)
            val viewModel = viewModel()
            val targets = mutableListOf<CameraTarget>()
            val camera = launch { viewModel.cameraPositionEvents.collect { targets.add(it) } }
            viewModel.waitForMember()
            viewModel.resumeMyLocation()
            viewModel.selectGroup(1, 1)
            runCurrent()
            viewModel.stopWaitingForMember()
            runCurrent()
            camera.cancel()
            assertEquals(listOf(CameraTarget(Coordinates(41.0, 12.0), isAnimated = false)), targets)
        }

    @Test
    fun `a map opened for a member that is gone opens on our GPS position when it has one`() =
        runTest(dispatcher) {
            coEvery { anonymousGroupService.getMyLastCoordinates() } returns Coordinates(41.0, 12.0)
            val viewModel = viewModel()
            val targets = mutableListOf<CameraTarget>()
            val camera = launch { viewModel.cameraPositionEvents.collect { targets.add(it) } }
            viewModel.waitForMember()
            viewModel.resumeMyLocation()
            viewModel.selectGroup(1, 1)
            runCurrent()
            currentLocation.complete(Coordinates(45.0, 9.0))
            runCurrent()
            viewModel.stopWaitingForMember()
            runCurrent()
            camera.cancel()
            assertEquals(listOf(CameraTarget(Coordinates(45.0, 9.0), isAnimated = false)), targets)
        }

    @Test
    fun `a map opened for a member without a position opens on ours`() =
        runTest(dispatcher) {
            coEvery { anonymousGroupService.getMyLastCoordinates() } returns Coordinates(41.0, 12.0)
            coEvery { anonymousGroupService.getLocalAGMembers(any()) } returns
                listOf(marco.copy(lastLocationRecord = null))
            val viewModel = viewModel()
            val targets = mutableListOf<CameraTarget>()
            val camera = launch { viewModel.cameraPositionEvents.collect { targets.add(it) } }
            viewModel.waitForMember()
            viewModel.resumeMyLocation()
            viewModel.selectGroup(1, 1)
            runCurrent()
            viewModel.selectMember("marco")
            runCurrent()
            camera.cancel()
            assertEquals(listOf(CameraTarget(Coordinates(41.0, 12.0), isAnimated = false)), targets)
        }

    @Test
    fun `a map already open moves to the member of a notification`() =
        runTest(dispatcher) {
            coEvery { anonymousGroupService.getMyLastCoordinates() } returns Coordinates(41.0, 12.0)
            val viewModel = viewModel()
            val targets = mutableListOf<CameraTarget>()
            val camera = launch { viewModel.cameraPositionEvents.collect { targets.add(it) } }
            viewModel.resumeMyLocation()
            viewModel.selectGroup(1, 1)
            runCurrent()
            viewModel.waitForMember()
            viewModel.stopWaitingForMember()
            viewModel.selectMember("marco")
            runCurrent()
            camera.cancel()
            assertEquals(
                listOf(
                    CameraTarget(Coordinates(41.0, 12.0), isAnimated = false),
                    CameraTarget(Coordinates(40.85, 14.27)),
                ),
                targets,
            )
        }

    @Test
    fun `our last known position read after the GPS one doesn't move the map back`() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            val targets = mutableListOf<CameraTarget>()
            val camera = launch { viewModel.cameraPositionEvents.collect { targets.add(it) } }
            viewModel.waitForMember()
            viewModel.resumeMyLocation()
            runCurrent()
            val lastPosition = CompletableDeferred<Coordinates?>()
            coEvery { anonymousGroupService.getMyLastCoordinates() } coAnswers
                {
                    lastPosition.await()
                }
            viewModel.stopWaitingForMember()
            runCurrent()
            currentLocation.complete(Coordinates(45.0, 9.0))
            runCurrent()
            lastPosition.complete(Coordinates(41.0, 12.0))
            runCurrent()
            camera.cancel()
            assertEquals(listOf(CameraTarget(Coordinates(45.0, 9.0))), targets)
        }

    @Test
    fun `our location found after a member without a position was closed moves the camera to us`() =
        runTest(dispatcher) {
            coEvery { anonymousGroupService.getLocalAGMembers(any()) } returns
                listOf(marco.copy(lastLocationRecord = null))
            val viewModel = viewModel()
            val targets = mutableListOf<CameraTarget>()
            val camera = launch { viewModel.cameraPositionEvents.collect { targets.add(it) } }
            viewModel.resumeMyLocation()
            viewModel.selectGroup(1, 1)
            runCurrent()
            viewModel.selectMember("marco")
            viewModel.clearSelectedMember()
            currentLocation.complete(Coordinates(45.0, 9.0))
            runCurrent()
            camera.cancel()
            assertEquals(listOf(CameraTarget(Coordinates(45.0, 9.0))), targets)
        }

    @Test
    fun `a map opened for a member whose group can't be loaded opens on our last known position`() =
        runTest(dispatcher) {
            coEvery { anonymousGroupService.getMyLastCoordinates() } returns Coordinates(41.0, 12.0)
            coEvery { anonymousGroupService.getLocalAGMembers(any()) } throws
                IllegalStateException()
            val viewModel = viewModel()
            val targets = mutableListOf<CameraTarget>()
            val camera = launch { viewModel.cameraPositionEvents.collect { targets.add(it) } }
            viewModel.waitForMember()
            viewModel.resumeMyLocation()
            viewModel.selectGroup(1, 1)
            runCurrent()
            camera.cancel()
            assertEquals(listOf(CameraTarget(Coordinates(41.0, 12.0), isAnimated = false)), targets)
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

    @Test
    fun `the map opens on our last known position and moves to the GPS one`() =
        runTest(dispatcher) {
            coEvery { anonymousGroupService.getMyLastCoordinates() } returns Coordinates(41.0, 12.0)
            val viewModel = viewModel()
            val targets = mutableListOf<CameraTarget>()
            val camera = launch { viewModel.cameraPositionEvents.collect { targets.add(it) } }
            viewModel.resumeMyLocation()
            runCurrent()
            assertEquals(listOf(CameraTarget(Coordinates(41.0, 12.0), isAnimated = false)), targets)

            currentLocation.complete(Coordinates(45.0, 9.0))
            runCurrent()
            camera.cancel()
            assertEquals(CameraTarget(Coordinates(45.0, 9.0)), targets.last())
            assertEquals(2, targets.size)
        }

    @Test
    fun `our last known position leaves the camera on a member already picked`() =
        runTest(dispatcher) {
            coEvery { anonymousGroupService.getMyLastCoordinates() } returns Coordinates(41.0, 12.0)
            val viewModel = viewModel()
            viewModel.selectGroup(1, 1)
            runCurrent()
            viewModel.selectMember("marco")
            val targets = mutableListOf<CameraTarget>()
            val camera = launch { viewModel.cameraPositionEvents.collect { targets.add(it) } }
            viewModel.resumeMyLocation()
            runCurrent()
            camera.cancel()
            assertEquals(listOf(CameraTarget(Coordinates(40.85, 14.27))), targets)
        }

    @Test
    fun `the last known position moves the camera only when the map opens`() =
        runTest(dispatcher) {
            coEvery { anonymousGroupService.getMyLastCoordinates() } returns Coordinates(41.0, 12.0)
            coEvery { locationService.getCurrentLocation() } throws NoPermissionException("")
            val viewModel = viewModel()
            val targets = mutableListOf<CameraTarget>()
            val camera = launch { viewModel.cameraPositionEvents.collect { targets.add(it) } }
            viewModel.resumeMyLocation()
            runCurrent()
            // back on the map, still without the permission
            viewModel.pauseMyLocation()
            viewModel.resumeMyLocation()
            runCurrent()
            camera.cancel()
            assertEquals(1, targets.size)
        }

    @Test
    fun `a map left while it reads our last known position opens on it when back`() =
        runTest(dispatcher) {
            val lastPosition = CompletableDeferred<Coordinates?>()
            coEvery { anonymousGroupService.getMyLastCoordinates() } coAnswers
                {
                    lastPosition.await()
                }
            val viewModel = viewModel()
            val targets = mutableListOf<CameraTarget>()
            val camera = launch { viewModel.cameraPositionEvents.collect { targets.add(it) } }
            viewModel.resumeMyLocation()
            runCurrent()
            viewModel.pauseMyLocation()
            runCurrent()
            lastPosition.complete(Coordinates(41.0, 12.0))
            viewModel.resumeMyLocation()
            runCurrent()
            camera.cancel()
            assertEquals(listOf(CameraTarget(Coordinates(41.0, 12.0), isAnimated = false)), targets)
        }

    @Test
    fun `following moves the camera to each newer position, not to one already known`() =
        runTest(dispatcher) {
            val onLocations = slot<(List<AGLocationUpdate>) -> Unit>()
            coEvery {
                anonymousGroupService.holdGroupStream(any(), any(), capture(onLocations))
            } coAnswers { awaitCancellation() }
            val viewModel = viewModel()
            viewModel.selectGroup(1, 1)
            viewModel.startLocationStream()
            runCurrent()
            viewModel.selectMember("marco")
            viewModel.setFollowSelectedMember(true)
            val targets = mutableListOf<CameraTarget>()
            val camera = launch { viewModel.cameraPositionEvents.collect { targets.add(it) } }
            runCurrent()
            targets.clear()

            onLocations.captured(listOf(AGLocationUpdate(marco.lastLocationRecord!!, "marco")))
            runCurrent()
            assertEquals(emptyList<CameraTarget>(), targets)

            val newer =
                LocationRecord(
                    Coordinates(40.86, 14.28),
                    LocalDateTime(2026, 11, 28, 10, 1),
                    UserActivity.Still,
                )
            onLocations.captured(listOf(AGLocationUpdate(newer, "marco")))
            runCurrent()
            camera.cancel()
            assertEquals(listOf(CameraTarget(Coordinates(40.86, 14.28))), targets)
        }
}
