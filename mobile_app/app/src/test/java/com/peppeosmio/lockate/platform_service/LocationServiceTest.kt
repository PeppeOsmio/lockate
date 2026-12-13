package com.peppeosmio.lockate.platform_service

import android.content.Context
import android.os.Looper
import android.os.PowerManager
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import java.util.Collections
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class LocationServiceTest {

    private val registered = Collections.synchronizedSet(mutableSetOf<LocationCallback>())

    private val fusedLocationClient =
        mockk<FusedLocationProviderClient> {
            every {
                requestLocationUpdates(
                    any<com.google.android.gms.location.LocationRequest>(),
                    any<LocationCallback>(),
                    any<Looper>(),
                )
            } answers
                {
                    // a call into Play Services, which takes a while
                    Thread.sleep(1)
                    registered.add(secondArg())
                    mockk(relaxed = true)
                }
            every { removeLocationUpdates(any<LocationCallback>()) } answers
                {
                    registered.remove(firstArg())
                    mockk(relaxed = true)
                }
        }

    private val context =
        mockk<Context> {
            every { getSystemService(PowerManager::class.java) } returns
                mockk<PowerManager> {
                    every { newWakeLock(any(), any()) } returns mockk(relaxed = true)
                }
        }

    private val service = LocationService(context, fusedLocationClient, mockk(relaxed = true))

    init {
        mockkStatic(Looper::class)
        every { Looper.getMainLooper() } returns mockk()
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    @Test
    fun `collectors coming and going at once leave no request behind`() = runBlocking {
        // the send loops of four groups switching mode again and again, on the IO threads
        coroutineScope {
            repeat(4) {
                launch(Dispatchers.IO) {
                    repeat(500) {
                        withTimeoutOrNull(1) { service.getLocationUpdates().first() }
                        yield()
                    }
                }
            }
        }
        assertEquals(0, registered.size)
        val collector = launch(Dispatchers.IO) { service.getLocationUpdates().collect {} }
        delay(200)
        assertEquals(1, registered.size)
        collector.cancel()
    }
}
