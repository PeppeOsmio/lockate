package com.peppeosmio.lockate.service.anonymous_group

import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RetryWaitTest {
    @Test
    fun `retries get further apart, up to every 10 minutes`() {
        assertEquals(
            listOf(10.seconds, 30.seconds, 1.minutes, 5.minutes, 10.minutes, 10.minutes),
            (0..5).map(::retryDelay),
        )
    }

    @Test
    fun `awake it waits exactly as long as asked`() = runTest {
        delayWhileAsleep(12.seconds) { currentTime }

        assertEquals(12_000L, currentTime)
    }

    @Test
    fun `the time the phone sleeps counts, soon after it wakes`() = runTest {
        var asleepMillis = 0L
        val wait = launch { delayWhileAsleep(10.minutes) { currentTime + asleepMillis } }
        advanceTimeBy(2_000)
        assertTrue(wait.isActive)

        // timers stand still meanwhile
        asleepMillis = 60 * 60_000L
        advanceTimeBy(5_000)

        assertFalse(wait.isActive)
    }
}
