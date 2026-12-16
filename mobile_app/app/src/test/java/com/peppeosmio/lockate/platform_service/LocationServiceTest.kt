package com.peppeosmio.lockate.platform_service

import android.content.Context
import android.location.Location
import android.os.Looper
import android.os.PowerManager
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.tasks.OnCompleteListener
import com.google.android.gms.tasks.Task
import com.peppeosmio.lockate.domain.LocationFix
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import java.util.Collections
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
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
import org.junit.Assert.assertTrue
import org.junit.Test

class LocationServiceTest {

    private val registered = Collections.synchronizedSet(mutableSetOf<LocationCallback>())
    private val requests = Collections.synchronizedList(mutableListOf<LocationRequest>())
    private var freshLocation: Location? = null

    private val fusedLocationClient =
        mockk<FusedLocationProviderClient> {
            every {
                requestLocationUpdates(
                    any<LocationRequest>(),
                    any<LocationCallback>(),
                    any<Looper>(),
                )
            } answers
                {
                    // a call into Play Services, which takes a while
                    Thread.sleep(1)
                    requests.add(firstArg())
                    registered.add(secondArg())
                    mockk(relaxed = true)
                }
            every { removeLocationUpdates(any<LocationCallback>()) } answers
                {
                    registered.remove(firstArg())
                    mockk(relaxed = true)
                }
            every { getCurrentLocation(any<CurrentLocationRequest>(), any()) } answers
                {
                    val task = mockk<Task<Location>>()
                    every { task.isSuccessful } returns true
                    every { task.result } returns freshLocation
                    every {
                        task.addOnCompleteListener(any<OnCompleteListener<Location>>())
                    } answers
                        {
                            firstArg<OnCompleteListener<Location>>().onComplete(task)
                            task
                        }
                    task
                }
        }

    private val context =
        mockk<Context> {
            every { getSystemService(PowerManager::class.java) } returns
                mockk<PowerManager> {
                    every { newWakeLock(any(), any()) } returns mockk(relaxed = true)
                }
        }

    private val service =
        LocationService(context, fusedLocationClient, mockk(relaxed = true), mockk(relaxed = true))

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

    private fun location(speed: Float?, speedAccuracy: Float? = null) =
        mockk<Location> {
            every { latitude } returns 45.0
            every { longitude } returns 9.0
            every { accuracy } returns 5f
            every { time } returns 0L
            every { hasSpeed() } returns (speed != null)
            every { getSpeed() } returns (speed ?: 0f)
            every { hasSpeedAccuracy() } returns (speedAccuracy != null)
            every { speedAccuracyMetersPerSecond } returns (speedAccuracy ?: 0f)
        }

    private fun deliver(vararg speeds: Float?) = speeds.forEach { speed ->
        deliver(location(speed))
    }

    private fun deliver(location: Location) =
        registered
            .single()
            .onLocationResult(mockk<LocationResult> { every { lastLocation } returns location })

    private fun interval() = requests.last().intervalMillis

    // undispatched: the collector is counted before launch returns
    private fun CoroutineScope.collector(maxIntervalMillis: Long? = null) =
        launch(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) {
            service.getLocationUpdates(maxIntervalMillis).collect {}
        }

    private fun intervalsOf(vararg speeds: Float?) = speeds.map { speed ->
        deliver(speed)
        interval() / 1_000
    }

    @Test
    fun `a slow fix lengthens the request one step at a time`() = runBlocking {
        val collector = collector()
        assertEquals(2_000L, interval())

        // walking, 1.4 m/s: 50 m in 36 s, rounded down to 30 s
        assertEquals(
            listOf(3L, 5L, 10L, 15L, 20L, 30L, 30L),
            intervalsOf(1.4f, 1.4f, 1.4f, 1.4f, 1.4f, 1.4f, 1.4f),
        )
        collector.cancel()
    }

    @Test
    fun `a fast fix shortens the request at once`() = runBlocking {
        val collector = collector()
        deliver(null, null, null, null, null, null, null, null)
        assertEquals(60_000L, interval())

        // driving, 15 m/s: 50 m in 3.3 s
        deliver(15f)

        assertEquals(3_000L, interval())
        collector.cancel()
    }

    @Test
    fun `fixes without speed count as indoors and lengthen the request up to 60 s`() = runBlocking {
        val collector = collector()

        assertEquals(
            listOf(3L, 5L, 10L, 15L, 20L, 30L, 45L, 60L, 60L),
            intervalsOf(null, null, null, null, null, null, null, null, null),
        )
        collector.cancel()
    }

    @Test
    fun `a collector's longest interval caps the request`() = runBlocking {
        val collector = collector(maxIntervalMillis = 30_000L)

        deliver(null, null, null, null, null, null, null, null)

        assertEquals(30_000L, interval())
        collector.cancel()
    }

    @Test
    fun `while the map collects the request stays at 2 s`() = runBlocking {
        val sendLoop = collector()
        val map = collector(maxIntervalMillis = MIN_FIX_INTERVAL_MILLIS)

        deliver(null, null, null, null, null, null, null, null)
        assertEquals(2_000L, interval())

        map.cancel()
        withTimeoutOrNull(1_000) { while (interval() == 2_000L) delay(5) }
        assertEquals(60_000L, interval())
        sendLoop.cancel()
    }

    @Test
    fun `a fresh fix reaches the collectors and counts for the interval`() = runBlocking {
        val speeds = Collections.synchronizedList(mutableListOf<Float?>())
        val collector =
            launch(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) {
                service.getLocationUpdates().collect { speeds += it.speedMetersPerSecond }
            }
        deliver(1.4f, 1.4f, 1.4f)
        freshLocation = location(15f)

        service.requestFreshFix()

        withTimeoutOrNull(1_000) { while (15f !in speeds) delay(5) }
        assertTrue(15f in speeds)
        assertEquals(3_000L, interval())
        collector.cancel()
    }

    @Test
    fun `a fix carries how far off its speed may be`() = runBlocking {
        val fixes = Collections.synchronizedList(mutableListOf<LocationFix>())
        val collector =
            launch(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) {
                service.getLocationUpdates().collect { fixes += it }
            }
        deliver(location(3f, speedAccuracy = 2.8f))
        deliver(location(1.4f))

        withTimeoutOrNull(1_000) { while (fixes.size < 2) delay(5) }
        assertEquals(listOf(2.8f, null), fixes.map { it.speedAccuracyMetersPerSecond })
        collector.cancel()
    }
}
