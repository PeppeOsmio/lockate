package com.peppeosmio.lockate.ui.screens.history

import com.peppeosmio.lockate.domain.Coordinates
import com.peppeosmio.lockate.domain.LocationRecord
import com.peppeosmio.lockate.domain.UserActivity
import com.peppeosmio.lockate.domain.anonymous_group.AGMember
import com.peppeosmio.lockate.domain.anonymous_group.AnonymousGroup
import com.peppeosmio.lockate.domain.anonymous_group.Place
import com.peppeosmio.lockate.domain.history.Stay
import com.peppeosmio.lockate.service.MapStyleService
import com.peppeosmio.lockate.service.anonymous_group.AnonymousGroupService
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.net.ConnectException
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalTime::class)
class HistoryViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val home = Coordinates(40.85, 14.27)
    private val today = LocalDate(2026, 11, 28)
    private val yesterday = LocalDate(2026, 11, 27)

    private fun at(hour: Int, day: Int = 28) = LocalDateTime(2026, 11, day, hour, 0)

    private fun instant(hour: Int, day: Int = 28) = at(hour, day).toInstant(TimeZone.UTC)

    private fun positions(vararg times: LocalDateTime) = times.mapIndexed { i, time ->
        LocationRecord(Coordinates(40.85 + i / 100.0, 14.27), time, UserActivity.InVehicle)
    }

    private fun member(id: String, name: String) =
        AGMember(
            internalId = 0,
            id = id,
            name = name,
            createdAt = at(0, 1),
            lastLocationRecord = null,
            isAGAdmin = false,
        )

    private val group =
        AnonymousGroup(
            internalId = 1,
            id = "group",
            name = "Family",
            createdAt = at(0, 1),
            joinedAt = at(0, 1),
            memberName = "Giulia",
            memberId = "me",
            memberToken = ByteArray(0),
            memberIsAGAdmin = false,
            isMember = true,
            existsRemote = true,
            sendLocation = true,
            sendPlaceEvents = false,
            notificationsMuted = false,
            key = ByteArray(0),
            connectionId = 1,
        )

    private val service =
        mockk<AnonymousGroupService> {
            coEvery { getAGByInternalId(1) } returns group
            coEvery { getLocalAGMembers(any()) } returns
                listOf(member("sara", "Sara"), member("marco", "Marco"), member("me", "Giulia"))
            coEvery { listPlaces(1) } returns emptyList()
            coEvery { listGroupHistory(1, any(), any(), any()) } answers
                {
                    val isToday = thirdArg<Instant>() == instant(0)
                    val day = if (isToday) 28 else 27
                    mapOf(
                        "marco" to positions(at(8, day), at(9, day)),
                        "sara" to positions(at(10, day), at(12, day)),
                    )
                }
        }

    private fun viewModel() =
        HistoryViewModel(
            service,
            mockk<MapStyleService> { every { mapStyleUrls } returns emptyFlow() },
            TimeZone.UTC,
            object : Clock {
                override fun now() = instant(15)
            },
        )

    private val HistoryViewModel.shown
        get() = state.value.shown.map { it.id }

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `it opens on the member it was asked for, at the end of today`() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            viewModel.load(1, "marco")
            advanceUntilIdle()

            assertEquals("Marco", viewModel.state.value.selected?.name)
            assertEquals(listOf("marco"), viewModel.shown)
            assertEquals(today, viewModel.state.value.day)
            assertEquals(instant(15), viewModel.state.value.selectedTime)
        }

    @Test
    fun `without a member it opens on everyone, this phone's member first`() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            viewModel.load(1, null)
            advanceUntilIdle()

            assertNull(viewModel.state.value.selected)
            assertEquals(listOf("me", "marco", "sara"), viewModel.shown)
        }

    @Test
    fun `choosing whose history keeps the day and the time`() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            viewModel.load(1, null)
            advanceUntilIdle()
            viewModel.selectDay(yesterday)
            advanceUntilIdle()
            viewModel.selectTime(instant(11, 27))

            viewModel.selectMember("sara")

            assertEquals(listOf("sara"), viewModel.shown)
            assertEquals(yesterday, viewModel.state.value.day)
            assertEquals(instant(11, 27), viewModel.state.value.selectedTime)
            assertFalse(viewModel.state.value.isLoading)

            viewModel.selectMember(null)

            assertEquals(listOf("me", "marco", "sara"), viewModel.shown)
            assertEquals(yesterday, viewModel.state.value.day)
            assertEquals(instant(11, 27), viewModel.state.value.selectedTime)
        }

    @Test
    fun `another day keeps whose history it is`() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            viewModel.load(1, "marco")
            advanceUntilIdle()

            viewModel.selectDay(yesterday)

            assertEquals("Marco", viewModel.state.value.selected?.name)
            advanceUntilIdle()
            assertEquals(listOf("marco"), viewModel.shown)
            assertEquals(2, viewModel.state.value.selected?.timeline?.points?.size)
        }

    @Test
    fun `a member who is no longer in the group leaves everyone's history`() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            viewModel.load(1, "gone")
            advanceUntilIdle()

            assertNull(viewModel.state.value.selected)
            assertEquals(3, viewModel.shown.size)
        }

    @Test
    fun `one member plays at the chosen speed, until their last position`() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            viewModel.load(1, "marco")
            advanceUntilIdle()
            viewModel.cycleSpeed()
            assertEquals(900, viewModel.state.value.speed)

            viewModel.togglePlay()
            assertEquals(instant(8), viewModel.state.value.selectedTime)
            advanceTimeBy(1000.milliseconds)
            runCurrent()

            assertEquals(instant(8) + 15.minutes, viewModel.state.value.selectedTime)
            advanceUntilIdle()
            assertEquals(instant(9), viewModel.state.value.selectedTime)
            assertFalse(viewModel.state.value.isPlaying)
        }

    @Test
    fun `everyone plays until the last position anyone has`() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            viewModel.load(1, null)
            advanceUntilIdle()

            viewModel.togglePlay()

            assertEquals(instant(8), viewModel.state.value.selectedTime)
            advanceUntilIdle()
            assertEquals(instant(12), viewModel.state.value.selectedTime)
        }

    @Test
    fun `choosing a member while playing goes on until their last position`() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            viewModel.load(1, null)
            advanceUntilIdle()
            viewModel.togglePlay()
            advanceTimeBy(1000.milliseconds)

            viewModel.selectMember("marco")

            assertTrue(viewModel.state.value.isPlaying)
            advanceUntilIdle()
            assertEquals(instant(9), viewModel.state.value.selectedTime)
        }

    @Test
    fun `choosing a member whose day ended earlier stops playing without going back`() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            viewModel.load(1, null)
            advanceUntilIdle()
            viewModel.selectTime(instant(11))
            viewModel.togglePlay()

            viewModel.selectMember("marco")
            advanceUntilIdle()

            assertFalse(viewModel.state.value.isPlaying)
            assertEquals(instant(11), viewModel.state.value.selectedTime)
        }

    @Test
    fun `a new place names the stays of the day already shown`() =
        runTest(dispatcher) {
            coEvery { service.listGroupHistory(1, any(), any(), any()) } returns
                mapOf("marco" to listOf(LocationRecord(home, at(8), UserActivity.Still)))
            val viewModel = viewModel()
            viewModel.load(1, "marco")
            advanceUntilIdle()
            val place = Place("home", "Home", home, 100.0)
            coEvery { service.listPlaces(1) } returns listOf(place)

            viewModel.refreshPlaces()
            advanceUntilIdle()

            val stay = viewModel.state.value.selected?.timeline?.entries?.single() as Stay
            assertEquals(place, stay.place)
        }

    @Test
    fun `a day that can't load still says whose it is and can be retried`() =
        runTest(dispatcher) {
            coEvery { service.listGroupHistory(1, any(), any(), any()) } throws ConnectException()
            val viewModel = viewModel()
            viewModel.load(1, "marco")
            advanceUntilIdle()

            assertEquals("Marco", viewModel.state.value.selected?.name)
            assertEquals(historyLoadError(ConnectException()), viewModel.state.value.loadError)

            coEvery { service.listGroupHistory(1, any(), any(), any()) } returns emptyMap()
            viewModel.retry()
            advanceUntilIdle()

            assertNull(viewModel.state.value.loadError)
            assertEquals("Marco", viewModel.state.value.selected?.name)
        }
}
