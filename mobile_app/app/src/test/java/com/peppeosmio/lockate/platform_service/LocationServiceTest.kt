package com.peppeosmio.lockate.platform_service

import android.content.Context
import android.location.Location
import android.os.Looper
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.peppeosmio.lockate.domain.LocationFix
import com.peppeosmio.lockate.domain.UserActivity
import com.peppeosmio.lockate.exceptions.NoPermissionException
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import java.util.Collections
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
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
    private val requestOf =
        Collections.synchronizedMap(mutableMapOf<LocationCallback, LocationRequest>())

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
                    requestOf[secondArg()] = firstArg()
                    mockk(relaxed = true)
                }
            every { removeLocationUpdates(any<LocationCallback>()) } answers
                {
                    registered.remove(firstArg())
                    mockk(relaxed = true)
                }
        }

    private val service =
        LocationService(
            mockk<Context>(),
            fusedLocationClient,
            mockk(relaxed = true),
            mockk(relaxed = true),
        )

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
                        withTimeoutOrNull(1) {
                            service.getLocationUpdates(UserActivity.OnFoot).first()
                        }
                        yield()
                    }
                }
            }
        }
        assertEquals(0, registered.size)
        val collector =
            launch(Dispatchers.IO) { service.getLocationUpdates(UserActivity.OnFoot).collect {} }
        delay(200)
        assertEquals(1, registered.size)
        collector.cancel()
    }

    private fun location(speed: Float?, speedAccuracy: Float? = null, atMillis: Long = 0) =
        mockk<Location> {
            every { latitude } returns 45.0
            every { longitude } returns 9.0
            every { accuracy } returns 5f
            every { elapsedRealtimeNanos } returns atMillis * 1_000_000
            every { hasSpeed() } returns (speed != null)
            every { getSpeed() } returns (speed ?: 0f)
            every { hasSpeedAccuracy() } returns (speedAccuracy != null)
            every { speedAccuracyMetersPerSecond } returns (speedAccuracy ?: 0f)
        }

    private fun deliver(location: Location) =
        registered
            .single()
            .onLocationResult(mockk<LocationResult> { every { lastLocation } returns location })

    // undispatched: the collector is counted before launch returns
    private fun CoroutineScope.collector(activity: UserActivity) =
        launch(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) {
            service.getLocationUpdates(activity).collect {}
        }

    @Test
    fun `moving, the activity sets the interval and every fix comes, however close`() =
        runBlocking {
            val seconds =
                listOf(
                        UserActivity.InVehicle,
                        UserActivity.OnBicycle,
                        UserActivity.OnFoot,
                        UserActivity.Unknown,
                    )
                    .map { activity ->
                        val collector = collector(activity)
                        val request = requests.last()
                        assertEquals(0f, request.minUpdateDistanceMeters)
                        collector.cancelAndJoin()
                        request.intervalMillis / 1_000
                    }

            assertEquals(listOf(2L, 2L, 10L, 5L), seconds)
            assertEquals(0, registered.size)
        }

    @Test
    fun `stopped, a fix is looked for every 2 s`() = runBlocking {
        val collector = collector(UserActivity.Still)

        assertEquals(2_000L, requests.last().intervalMillis)
        collector.cancel()
    }

    @Test
    fun `the groups share one request, replaced when one of them sees a new activity`() =
        runBlocking {
            val first = collector(UserActivity.OnFoot)
            val second = collector(UserActivity.OnFoot)
            assertEquals(1, requests.size)

            val third = collector(UserActivity.InVehicle)

            assertEquals(listOf(10_000L, 2_000L), requests.map { it.intervalMillis })
            assertEquals(1, registered.size)
            first.cancelAndJoin()
            second.cancelAndJoin()
            assertEquals(1, registered.size)
            third.cancelAndJoin()
            assertEquals(0, registered.size)
        }

    @Test
    fun `with an unknown activity a phone that stays put is looked for less often`() = runBlocking {
        val first = collector(UserActivity.Unknown)
        deliver(location(null, atMillis = 0))
        assertEquals(1, requests.size)

        deliver(location(null, atMillis = 5 * 60_000L))
        deliver(location(null, atMillis = 6 * 60_000L))
        // another group that starts keeps the pace
        val second = collector(UserActivity.Unknown)

        assertEquals(listOf(5_000L, 60_000L), requests.map { it.intervalMillis })
        assertEquals(1, registered.size)

        val onFoot = collector(UserActivity.OnFoot)
        deliver(location(null, atMillis = 60 * 60_000L))
        assertEquals(10_000L, requests.last().intervalMillis)
        first.cancelAndJoin()
        second.cancelAndJoin()
        onFoot.cancelAndJoin()
        assertEquals(0, registered.size)
    }

    // the send loop's callback: the request that isn't the map's 2 s one
    private fun sendLoopCallback(map: LocationCallback) = registered.single { it != map }

    private fun mapCallback(before: Set<LocationCallback>) = (registered - before).single()

    private fun LocationCallback.deliver(speed: Float?) =
        onLocationResult(mockk<LocationResult> { every { lastLocation } returns location(speed) })

    @Test
    fun `the map has a request of its own, and its fixes don't reach the send loop`() =
        runBlocking {
            val sent = Collections.synchronizedList(mutableListOf<Float?>())
            val shown = Collections.synchronizedList(mutableListOf<Float?>())
            val sendLoop =
                launch(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) {
                    service.getLocationUpdates(UserActivity.OnFoot).collect {
                        sent += it.speedMetersPerSecond
                    }
                }
            val before = registered.toSet()
            val map =
                launch(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) {
                    service.getMapLocationUpdates().collect { shown += it.speedMetersPerSecond }
                }
            withTimeoutOrNull(1_000) { while (registered.size < 2) delay(5) }
            val mapCallback = mapCallback(before)
            assertEquals(2_000L, requestOf[mapCallback]!!.intervalMillis)

            mapCallback.deliver(7f)
            sendLoopCallback(mapCallback).deliver(1f)

            withTimeoutOrNull(1_000) { while (7f !in shown || 1f !in sent) delay(5) }
            assertEquals(listOf(7f), shown.toList())
            assertEquals(listOf(1f), sent.toList())
            map.cancel()
            sendLoop.cancel()
        }

    @Test
    fun `opening the map leaves the send loop's interval as it was`() = runBlocking {
        val sendLoop = collector(UserActivity.OnFoot)
        val sendLoopCallback = registered.single()

        val before = registered.toSet()
        val map =
            launch(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) {
                service.getMapLocationUpdates().collect {}
            }
        withTimeoutOrNull(1_000) { while (registered.size < 2) delay(5) }
        mapCallback(before).deliver(null)

        assertEquals(10_000L, requestOf[sendLoopCallback]!!.intervalMillis)
        map.cancel()
        withTimeoutOrNull(1_000) { while (registered.size > 1) delay(5) }
        assertEquals(setOf(sendLoopCallback), registered.toSet())
        sendLoop.cancel()
    }

    @Test
    fun `the map's fixes are passive fixes too, for the still mode to remember`() = runBlocking {
        val passive = Collections.synchronizedList(mutableListOf<Float?>())
        val listener =
            launch(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) {
                service.getPassiveLocationUpdates().collect { passive += it.speedMetersPerSecond }
            }
        val map =
            launch(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) {
                service.getMapLocationUpdates().collect {}
            }
        withTimeoutOrNull(1_000) { while (registered.isEmpty()) delay(5) }

        registered.single().deliver(4f)

        withTimeoutOrNull(1_000) { while (4f !in passive) delay(5) }
        assertEquals(listOf(4f), passive.toList())
        map.cancel()
        listener.cancel()
    }

    @Test
    fun `the map without the location permission fails with NoPermissionException`() = runBlocking {
        every {
            fusedLocationClient.requestLocationUpdates(
                any<LocationRequest>(),
                any<LocationCallback>(),
                any<Looper>(),
            )
        } throws SecurityException()

        val error = runCatching { service.getMapLocationUpdates().first() }.exceptionOrNull()

        assertTrue(error is NoPermissionException)
    }

    @Test
    fun `a fix has the time since boot, whatever the phone's clock says`() = runBlocking {
        val fixes = Collections.synchronizedList(mutableListOf<LocationFix>())
        val collector =
            launch(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) {
                service.getLocationUpdates(UserActivity.OnFoot).collect { fixes += it }
            }
        deliver(location(null, atMillis = 42_000))

        withTimeoutOrNull(1_000) { while (fixes.isEmpty()) delay(5) }
        assertEquals(42_000L, fixes.single().atMillis)
        collector.cancel()
    }

    @Test
    fun `a fix carries how far off its speed may be`() = runBlocking {
        val fixes = Collections.synchronizedList(mutableListOf<LocationFix>())
        val collector =
            launch(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) {
                service.getLocationUpdates(UserActivity.OnFoot).collect { fixes += it }
            }
        deliver(location(3f, speedAccuracy = 2.8f))
        deliver(location(1.4f))

        withTimeoutOrNull(1_000) { while (fixes.size < 2) delay(5) }
        assertEquals(listOf(2.8f, null), fixes.map { it.speedAccuracyMetersPerSecond })
        collector.cancel()
    }
}
