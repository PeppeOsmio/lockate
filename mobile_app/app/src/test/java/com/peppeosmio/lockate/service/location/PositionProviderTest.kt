package com.peppeosmio.lockate.service.location

import com.peppeosmio.lockate.domain.Coordinates
import com.peppeosmio.lockate.domain.LocationFix
import com.peppeosmio.lockate.domain.UserActivity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PositionProviderTest {

    private fun fix(lat: Double, accuracy: Float, at: Long) =
        LocationFix(Coordinates(lat, 0.0), accuracy, at)

    @Test
    fun `an accurate fix replaces the remembered one`() {
        val old = fix(1.0, 5f, 0)
        val new = fix(2.0, 25f, 1000)
        assertEquals(new, pickGoodFix(old, new))
    }

    @Test
    fun `an inaccurate fix doesn't replace a recent better one`() {
        val old = fix(1.0, 50f, 0)
        assertEquals(old, pickGoodFix(old, fix(2.0, 80f, 1000)))
    }

    @Test
    fun `an inaccurate fix replaces a worse one`() {
        val new = fix(2.0, 40f, 1000)
        assertEquals(new, pickGoodFix(fix(1.0, 80f, 0), new))
    }

    @Test
    fun `an inaccurate fix replaces a stale one`() {
        val new = fix(2.0, 80f, 61_000)
        assertEquals(new, pickGoodFix(fix(1.0, 5f, 0), new))
    }

    private class Fakes {
        val gps = MutableSharedFlow<LocationFix>()
        val passive = MutableSharedFlow<LocationFix>()
        val oneShot = MutableSharedFlow<LocationFix>()
        val activity = MutableStateFlow(UserActivity.Unknown)
        var gpsCollectors = 0
        val gpsActivities = mutableListOf<UserActivity>()
        val log = mutableListOf<String>()

        fun provider(scope: TestScope) =
            PositionProvider(
                gpsFixes = { activity ->
                    gpsActivities += activity
                    gps.onStart { gpsCollectors++ }.onCompletion { gpsCollectors-- }
                },
                passiveFixes = { passive },
                oneShotFixes = { oneShot },
                activities = { activity },
                log = { log += it },
                now = { scope.testScheduler.currentTime },
            )
    }

    private fun TestScope.collect(flow: Flow<Position>): MutableList<Position> {
        val positions = mutableListOf<Position>()
        backgroundScope.launch { flow.collect { positions += it } }
        runCurrent()
        return positions
    }

    @Test
    fun `the GPS is asked for the fixes of each activity`() = runTest {
        val fakes = Fakes()
        collect(fakes.provider(this).positions())

        for (activity in listOf(UserActivity.OnFoot, UserActivity.InVehicle, UserActivity.Still)) {
            fakes.activity.value = activity
            runCurrent()
        }

        assertEquals(
            listOf(
                UserActivity.Unknown,
                UserActivity.OnFoot,
                UserActivity.InVehicle,
                UserActivity.Still,
            ),
            fakes.gpsActivities,
        )
    }

    @Test
    fun `stopping sends the last good fix, then the one of where we stopped`() = runTest {
        val fakes = Fakes()
        val positions = collect(fakes.provider(this).positions())
        fakes.gps.emit(fix(1.0, 5f, 0))
        // about 110 m off, as a poor fix may be without us moving
        fakes.gps.emit(fix(1.001, 80f, 0))
        runCurrent()
        positions.clear()

        fakes.activity.value = UserActivity.Still
        runCurrent()
        fakes.gps.emit(fix(3.0, 80f, 1_000))
        fakes.gps.emit(fix(4.0, 5f, 2_000))
        runCurrent()

        assertEquals(listOf(1.0, 4.0), positions.map { it.fix.coordinates.latitude })
        assertEquals(listOf(false, true), positions.map { it.isFresh })
        assertTrue(positions.all { it.activity == UserActivity.Still })
    }

    @Test
    fun `once stopped the GPS is off and nothing is sent, however long we stay`() = runTest {
        val fakes = Fakes()
        val positions = collect(fakes.provider(this).positions())
        fakes.activity.value = UserActivity.Still
        runCurrent()
        fakes.gps.emit(fix(1.0, 5f, 0))
        runCurrent()
        positions.clear()

        fakes.passive.emit(fix(2.0, 5f, 1_000))
        advanceTimeBy(24 * 60 * 60_000L)
        runCurrent()

        assertEquals(0, fakes.gpsCollectors)
        assertTrue(positions.isEmpty())
    }

    @Test
    fun `stopping where no accurate fix comes turns the GPS off and sends nothing more`() =
        runTest {
            val fakes = Fakes()
            val positions = collect(fakes.provider(this).positions())
            fakes.gps.emit(fix(1.0, 5f, 0))
            runCurrent()
            fakes.activity.value = UserActivity.Still
            runCurrent()
            positions.clear()

            fakes.gps.emit(fix(2.0, 80f, 1_000))
            // no other fix comes to end it: the time alone must
            advanceTimeBy(STILL_ACQUIRE_MILLIS + 1)
            runCurrent()

            assertEquals(0, fakes.gpsCollectors)
            assertTrue(positions.isEmpty())
        }

    @Test
    fun `stopping within a minute of an accurate fix sends it, whatever the poor ones say`() =
        runTest {
            val fakes = Fakes()
            val positions = collect(fakes.provider(this).positions())
            fakes.gps.emit(fix(1.0, 5f, 0))
            advanceTimeBy(30_000)
            fakes.gps.emit(fix(1.005, 80f, currentTime))
            runCurrent()
            positions.clear()

            fakes.activity.value = UserActivity.Still
            advanceTimeBy(STILL_ACQUIRE_MILLIS + 1)
            runCurrent()

            assertEquals(listOf(1.0), positions.map { it.fix.coordinates.latitude })
        }

    @Test
    fun `starting still with only inaccurate fixes sends the best one`() = runTest {
        val fakes = Fakes()
        fakes.activity.value = UserActivity.Still
        val positions = collect(fakes.provider(this).positions())

        fakes.gps.emit(fix(1.0, 60f, 0))
        fakes.gps.emit(fix(2.0, 90f, 1_000))
        advanceTimeBy(STILL_ACQUIRE_MILLIS + 1)
        runCurrent()

        assertEquals(0, fakes.gpsCollectors)
        assertEquals(listOf(1.0), positions.map { it.fix.coordinates.latitude })
        assertFalse(positions.single().isFresh)
    }

    @Test
    fun `starting still without any fix keeps the GPS on until the first one`() = runTest {
        val fakes = Fakes()
        fakes.activity.value = UserActivity.Still
        val positions = collect(fakes.provider(this).positions())
        advanceTimeBy(STILL_ACQUIRE_MILLIS + 1)
        runCurrent()
        assertEquals(1, fakes.gpsCollectors)

        fakes.gps.emit(fix(1.0, 80f, currentTime))
        runCurrent()

        assertEquals(0, fakes.gpsCollectors)
        assertEquals(listOf(1.0), positions.map { it.fix.coordinates.latitude })
    }

    @Test
    fun `the map's fixes seen while still are where we resume from`() = runTest {
        val fakes = Fakes()
        val positions = collect(fakes.provider(this).positions())
        fakes.activity.value = UserActivity.Still
        runCurrent()
        fakes.gps.emit(fix(1.0, 5f, 0))
        runCurrent()
        fakes.passive.emit(fix(3.0, 5f, 1_000))
        runCurrent()

        fakes.activity.value = UserActivity.OnFoot
        runCurrent()

        assertEquals(3.0, positions.last().fix.coordinates.latitude, 0.0)
        assertEquals(UserActivity.OnFoot, positions.last().activity)
    }

    @Test
    fun `while moving every accurate fix is given`() = runTest {
        val fakes = Fakes()
        val positions = collect(fakes.provider(this).positions())

        fakes.gps.emit(fix(1.0, 5f, 0))
        fakes.gps.emit(fix(2.0, 30f, 0))
        runCurrent()

        assertEquals(listOf(1.0, 2.0), positions.map { it.fix.coordinates.latitude })
        assertTrue(positions.all { it.isFresh })
    }

    @Test
    fun `while moving the poor fixes count only after a minute without an accurate one`() =
        runTest {
            val fakes = Fakes()
            val positions = collect(fakes.provider(this).positions())
            advanceTimeBy(100_000)
            fakes.gps.emit(fix(1.0, 5f, currentTime))
            advanceTimeBy(STALE_FIX_MILLIS)
            fakes.gps.emit(fix(2.0, 31f, currentTime))
            runCurrent()
            assertEquals(listOf(1.0), positions.map { it.fix.coordinates.latitude })

            advanceTimeBy(1)
            fakes.gps.emit(fix(3.0, 60f, currentTime))
            // also a worse one: we move, so the newest says where we are
            fakes.gps.emit(fix(4.0, 90f, currentTime))
            fakes.gps.emit(fix(5.0, 5f, currentTime))
            fakes.gps.emit(fix(6.0, 60f, currentTime))
            runCurrent()

            assertEquals(
                listOf(1.0, 3.0, 4.0, 5.0),
                positions.map { it.fix.coordinates.latitude },
            )
        }

    @Test
    fun `starting, the poor fixes count only after a minute`() = runTest {
        val fakes = Fakes()
        val positions = collect(fakes.provider(this).positions())

        fakes.gps.emit(fix(1.0, 80f, 0))
        runCurrent()
        assertTrue(positions.isEmpty())
        assertEquals(listOf("gps fix dropped accuracy=80 speed=- speedAcc=-"), fakes.log)

        advanceTimeBy(STALE_FIX_MILLIS + 1)
        fakes.gps.emit(fix(2.0, 80f, currentTime))
        runCurrent()
        assertEquals(listOf(2.0), positions.map { it.fix.coordinates.latitude })
    }

    @Test
    fun `asked while moving, the accurate fix given again is the newest the others saw`() =
        runTest {
            val fakes = Fakes()
            val provider = fakes.provider(this)
            val positions = collect(provider.positions())
            fakes.gps.emit(fix(1.0, 5f, 0))
            advanceTimeBy(10_000)
            fakes.gps.emit(fix(2.0, 45f, currentTime))
            runCurrent()

            val answer = ask(provider).await()!!

            assertEquals(positions.last().fix, answer.fix)
        }

    @Test
    fun `after being still the poor fixes are dropped until an accurate one`() = runTest {
        val fakes = Fakes()
        val positions = collect(fakes.provider(this).positions())
        fakes.gps.emit(fix(1.0, 5f, 0))
        runCurrent()
        fakes.activity.value = UserActivity.Still
        runCurrent()
        fakes.activity.value = UserActivity.OnFoot
        runCurrent()
        positions.clear()

        fakes.gps.emit(fix(2.0, 80f, 0))
        fakes.gps.emit(fix(3.0, 10f, 0))
        fakes.gps.emit(fix(4.0, 80f, 0))
        runCurrent()

        assertEquals(listOf(3.0), positions.map { it.fix.coordinates.latitude })
        assertTrue(positions.all { it.isFresh })
        assertTrue(positions.all { it.activity == UserActivity.OnFoot })
    }

    @Test
    fun `after being still the activity change is sent at once and the fix is not repeated`() =
        runTest {
            val fakes = Fakes()
            val positions = collect(fakes.provider(this).positions())
            fakes.gps.emit(fix(1.0, 5f, 0))
            runCurrent()
            fakes.activity.value = UserActivity.Still
            runCurrent()
            fakes.activity.value = UserActivity.OnFoot
            runCurrent()
            positions.clear()

            assertTrue(positions.isEmpty())

            fakes.gps.emit(fix(2.0, 5f, 0))
            runCurrent()
            assertEquals(listOf(2.0), positions.map { it.fix.coordinates.latitude })
        }

    @Test
    fun `stopping is sent at once`() = runTest {
        val fakes = Fakes()
        val positions = collect(fakes.provider(this).positions())
        fakes.gps.emit(fix(1.0, 5f, 0))
        runCurrent()

        fakes.activity.value = UserActivity.Still
        runCurrent()

        assertEquals(UserActivity.Still, positions.last().activity)
    }

    @Test
    fun `a fix the GPS gives again to a new request is not sent twice`() = runTest {
        val fakes = Fakes()
        val positions = collect(fakes.provider(this).positions())
        fakes.gps.emit(fix(1.0, 5f, 0))
        runCurrent()
        fakes.activity.value = UserActivity.InVehicle
        runCurrent()
        positions.clear()

        fakes.gps.emit(fix(1.0, 5f, 0))
        fakes.gps.emit(fix(2.0, 5f, 1_000))
        runCurrent()

        assertEquals(listOf(2.0), positions.map { it.fix.coordinates.latitude })
    }

    @Test
    fun `switching between moving activities sends the last fix at once`() = runTest {
        val fakes = Fakes()
        val positions = collect(fakes.provider(this).positions())
        fakes.gps.emit(fix(1.0, 5f, 0))
        runCurrent()
        fakes.activity.value = UserActivity.InVehicle
        runCurrent()

        assertEquals(1.0, positions.last().fix.coordinates.latitude, 0.0)
        assertEquals(UserActivity.InVehicle, positions.last().activity)
    }

    @Test
    fun `without a recent fix nothing is sent before the GPS answers`() = runTest {
        val fakes = Fakes()
        val positions = collect(fakes.provider(this).positions())
        fakes.gps.emit(fix(1.0, 5f, 0))
        runCurrent()
        advanceTimeBy(STALE_FIX_MILLIS + 1)
        fakes.activity.value = UserActivity.InVehicle
        runCurrent()

        assertEquals(1, positions.size)
    }

    @Test
    fun `after being still the poor fixes count after a minute without an accurate one`() =
        runTest {
            val fakes = Fakes()
            val positions = collect(fakes.provider(this).positions())
            fakes.gps.emit(fix(1.0, 5f, 0))
            runCurrent()
            fakes.activity.value = UserActivity.Still
            runCurrent()
            advanceTimeBy(3_600_000)
            fakes.activity.value = UserActivity.InVehicle
            runCurrent()
            positions.clear()

            fakes.gps.emit(fix(2.0, 80f, currentTime))
            runCurrent()
            assertTrue(positions.isEmpty())

            advanceTimeBy(STALE_FIX_MILLIS + 1)
            fakes.gps.emit(fix(3.0, 80f, currentTime))
            runCurrent()
            assertEquals(listOf(3.0), positions.map { it.fix.coordinates.latitude })
            assertTrue(positions.last().isFresh)
        }

    @Test
    fun `switching between moving activities doesn't start the minute again`() = runTest {
        val fakes = Fakes()
        val positions = collect(fakes.provider(this).positions())
        advanceTimeBy(40_000)
        fakes.activity.value = UserActivity.InVehicle
        runCurrent()

        advanceTimeBy(20_001)
        fakes.gps.emit(fix(2.0, 80f, currentTime))
        runCurrent()

        assertEquals(listOf(2.0), positions.map { it.fix.coordinates.latitude })
    }

    private fun TestScope.ask(provider: PositionProvider) =
        backgroundScope.async { provider.answer() }.also { runCurrent() }

    /** Still since the start, with an accurate fix at latitude 1 taken then */
    private fun TestScope.stillSince(fakes: Fakes, elapsedMillis: Long): PositionProvider {
        val provider = fakes.provider(this)
        fakes.activity.value = UserActivity.Still
        collect(provider.positions())
        backgroundScope.launch { fakes.gps.emit(fix(1.0, 5f, 0)) }
        runCurrent()
        advanceTimeBy(elapsedMillis)
        return provider
    }

    @Test
    fun `asked soon after an accurate fix, it is given again`() = runTest {
        val fakes = Fakes()
        val provider = stillSince(fakes, 30_000)

        val answer = ask(provider).await()!!

        assertEquals(1.0, answer.fix.coordinates.latitude, 0.0)
        assertEquals(UserActivity.Still, answer.activity)
        assertTrue(answer.isRequested)
        assertFalse(answer.isFresh)
    }

    @Test
    fun `asked after hours of stillness, an accurate fix is taken and is no stop`() = runTest {
        val fakes = Fakes()
        val provider = stillSince(fakes, 3_600_000)

        val answer = ask(provider)
        // what Fused had from before, and a poor one
        fakes.oneShot.emit(fix(9.0, 5f, currentTime - 61_000))
        fakes.oneShot.emit(fix(8.0, 80f, currentTime))
        fakes.oneShot.emit(fix(2.0, 5f, currentTime))

        val position = answer.await()!!
        assertEquals(2.0, position.fix.coordinates.latitude, 0.0)
        assertTrue(position.isFresh)
        assertFalse(position.isStopFix)
    }

    @Test
    fun `asked while still without an accurate fix, the last good one is given every time`() =
        runTest {
            val fakes = Fakes()
            val provider = stillSince(fakes, 3_600_000)

            repeat(2) {
                val answer = ask(provider)
                val poor = fix(1.0005, 80f, currentTime)
                fakes.passive.emit(poor)
                fakes.oneShot.emit(poor)
                advanceTimeBy(ANSWER_MILLIS + 1)

                assertEquals(1.0, answer.await()!!.fix.coordinates.latitude, 0.0)
                advanceTimeBy(300_000)
            }
        }

    @Test
    fun `asked while moving without an accurate fix, the best one is given`() = runTest {
        val fakes = Fakes()
        val provider = fakes.provider(this)
        fakes.activity.value = UserActivity.OnFoot
        collect(provider.positions())

        val answer = ask(provider)
        fakes.oneShot.emit(fix(8.0, 60f, 0))
        fakes.oneShot.emit(fix(9.0, 80f, 1_000))
        advanceTimeBy(ANSWER_MILLIS + 1)

        assertEquals(8.0, answer.await()!!.fix.coordinates.latitude, 0.0)
    }

    @Test
    fun `asked without any fix, there is no answer`() = runTest {
        val answer = ask(Fakes().provider(this))
        advanceTimeBy(ANSWER_MILLIS + 1)

        assertEquals(null, answer.await())
    }

    @Test
    fun `two groups asking together share one fix`() = runTest {
        val fakes = Fakes()
        val provider = fakes.provider(this)
        val first = ask(provider)
        val second = ask(provider)

        fakes.oneShot.emit(fix(2.0, 5f, 0))
        runCurrent()

        assertEquals(first.await()!!.fix, second.await()!!.fix)
    }

    @Test
    fun `asked while still, a poor fix too far to be the same spot is given`() = runTest {
        val fakes = Fakes()
        val provider = stillSince(fakes, 3_600_000)

        val answer = ask(provider)
        // the train nobody noticed: a degree is 111 km
        fakes.oneShot.emit(fix(2.0, 60f, currentTime))
        advanceTimeBy(ANSWER_MILLIS + 1)

        val position = answer.await()!!
        assertEquals(2.0, position.fix.coordinates.latitude, 0.0)
        assertTrue(position.isFresh)
    }

    @Test
    fun `groups asking together wait once when no accurate fix comes`() = runTest {
        val fakes = Fakes()
        val provider = stillSince(fakes, 3_600_000)

        val answers = List(3) { ask(provider) }
        advanceTimeBy(ANSWER_MILLIS + 1)

        assertTrue(answers.all { it.isCompleted })
    }
}
