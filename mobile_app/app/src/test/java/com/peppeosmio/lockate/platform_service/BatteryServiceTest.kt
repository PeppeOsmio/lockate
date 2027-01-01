package com.peppeosmio.lockate.platform_service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager
import androidx.core.content.ContextCompat
import io.mockk.EqMatcher
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkConstructor
import io.mockk.mockkStatic
import io.mockk.unmockkConstructor
import io.mockk.unmockkStatic
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BatteryServiceTest {
    private val receivers = mutableListOf<BroadcastReceiver>()
    private var isPowerSaveMode = false
    private var onRegister = {}
    private val context =
        mockk<Context> {
            every { getSystemService(BatteryManager::class.java) } returns mockk()
            every { getSystemService(PowerManager::class.java) } returns
                mockk {
                    every { isPowerSaveMode } answers { this@BatteryServiceTest.isPowerSaveMode }
                }
            every { unregisterReceiver(any()) } answers { receivers.remove(firstArg()) }
        }

    @Before
    fun setUp() {
        // the unit tests' IntentFilter is a stub that forgets its action
        mockkConstructor(IntentFilter::class)
        every {
            constructedWith<IntentFilter>(EqMatcher(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED))
                .getAction(0)
        } returns PowerManager.ACTION_POWER_SAVE_MODE_CHANGED
        mockkStatic(ContextCompat::class)
        every {
            ContextCompat.registerReceiver(any(), any<BroadcastReceiver>(), any(), any<Int>())
        } answers
            {
                onRegister()
                if (
                    thirdArg<IntentFilter>().getAction(0) ==
                        PowerManager.ACTION_POWER_SAVE_MODE_CHANGED
                ) {
                    receivers += secondArg<BroadcastReceiver>()
                }
                null
            }
    }

    @After
    fun tearDown() {
        unmockkStatic(ContextCompat::class)
        unmockkConstructor(IntentFilter::class)
    }

    @Test
    fun `tells whether Battery Saver is on, now and at every change`() =
        runTest(UnconfinedTestDispatcher()) {
            isPowerSaveMode = true
            val seen = mutableListOf<Boolean>()
            val job = launch { BatteryService(context).powerSaveOn().toList(seen) }
            assertEquals(listOf(true), seen)

            isPowerSaveMode = false
            receivers.single().onReceive(context, null)
            assertEquals(listOf(true, false), seen)

            job.cancel()
            assertTrue(receivers.isEmpty())
        }

    @Test
    fun `sees Battery Saver turned on while it starts listening`() =
        runTest(UnconfinedTestDispatcher()) {
            onRegister = { isPowerSaveMode = true }
            val seen = mutableListOf<Boolean>()
            val job = launch { BatteryService(context).powerSaveOn().toList(seen) }
            assertEquals(true, seen.last())
            job.cancel()
        }
}
