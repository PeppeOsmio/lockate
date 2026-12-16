package com.peppeosmio.lockate.platform_service

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.google.android.gms.location.ActivityRecognition
import com.google.android.gms.location.ActivityRecognitionClient
import com.google.android.gms.location.ActivityRecognitionResult
import com.google.android.gms.location.ActivityTransition
import com.google.android.gms.location.ActivityTransitionEvent
import com.google.android.gms.location.ActivityTransitionRequest
import com.google.android.gms.location.ActivityTransitionResult
import com.google.android.gms.location.DetectedActivity
import com.google.android.gms.tasks.Task
import com.peppeosmio.lockate.domain.UserActivity
import com.peppeosmio.lockate.service.PermissionsService
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkConstructor
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.mockk.verify
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class ActivityServiceTest {

    private val registered = Collections.synchronizedSet(mutableSetOf<BroadcastReceiver>())

    private val wakeLock = mockk<PowerManager.WakeLock>(relaxed = true)

    private val context =
        mockk<Context>(relaxed = true) {
            every { packageName } returns "com.peppeosmio.lockate"
            every { getSystemService(PowerManager::class.java) } returns
                mockk<PowerManager> {
                    every { newWakeLock(any(), any()) } returns wakeLock
                }
            every { unregisterReceiver(any()) } answers { registered.remove(firstArg()) }
        }

    private val permissionsService =
        mockk<PermissionsService> { every { isPermissionDenied(any()) } returns false }

    private val client = mockk<ActivityRecognitionClient>()

    init {
        mockkConstructor(Intent::class, IntentFilter::class)
        every { anyConstructed<Intent>().setPackage(any()) } answers { self as Intent }
        mockkStatic(PendingIntent::class, ContextCompat::class, ActivityRecognition::class)
        every { PendingIntent.getBroadcast(any(), any(), any(), any()) } returns mockk()
        every {
            ContextCompat.registerReceiver(any(), any<BroadcastReceiver>(), any(), any<Int>())
        } answers
            {
                registered.add(secondArg())
                null
            }
        val task = mockk<Task<Void>>()
        every { task.addOnSuccessListener(any()) } returns task
        every { task.addOnFailureListener(any()) } returns task
        every {
            client.requestActivityTransitionUpdates(
                any<ActivityTransitionRequest>(),
                any<PendingIntent>(),
            )
        } answers
            {
                // a call into Play Services, which takes a while
                Thread.sleep(1)
                task
            }
        every { client.removeActivityTransitionUpdates(any<PendingIntent>()) } returns task
        every { client.requestActivityUpdates(any<Long>(), any<PendingIntent>()) } returns task
        every { client.removeActivityUpdates(any<PendingIntent>()) } returns task
        every { ActivityRecognition.getClient(any<Context>()) } returns client
        mockkStatic(ActivityTransitionResult::class, ActivityRecognitionResult::class)
        every { ActivityTransitionResult.extractResult(any()) } returns null
        every { ActivityRecognitionResult.extractResult(any()) } returns null
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    private suspend fun receiver(): BroadcastReceiver {
        while (registered.isEmpty()) delay(1)
        return registered.single()
    }

    private var nowMillis = 0L

    private fun service() =
        ActivityService(context, permissionsService, mockk(relaxed = true), now = { nowMillis })

    private fun BroadcastReceiver.sample(activityType: Int, confidence: Int = 90) {
        val intent = mockk<Intent>()
        val activity =
            mockk<DetectedActivity> {
                every { type } returns activityType
                every { this@mockk.confidence } returns confidence
            }
        every { ActivityRecognitionResult.extractResult(intent) } returns
            mockk { every { mostProbableActivity } returns activity }
        onReceive(context, intent)
    }

    private fun BroadcastReceiver.enter(activityType: Int) {
        val intent = mockk<Intent>()
        val event =
            mockk<ActivityTransitionEvent> {
                every { this@mockk.activityType } returns activityType
                every { transitionType } returns ActivityTransition.ACTIVITY_TRANSITION_ENTER
            }
        every { ActivityTransitionResult.extractResult(intent) } returns
            mockk { every { transitionEvents } returns listOf(event) }
        onReceive(context, intent)
    }

    @Test
    fun `a phone that is already still learns it when the updates start`() = runBlocking {
        val service = service()
        val listening = launch(Dispatchers.Default) { service.getActivityUpdates().collect {} }
        val receiver = receiver()
        receiver.sample(DetectedActivity.TILTING)
        assertEquals(UserActivity.Unknown, service.getActivityUpdates().first())
        verify(exactly = 0) { client.removeActivityUpdates(any<PendingIntent>()) }
        receiver.sample(DetectedActivity.STILL)
        assertEquals(UserActivity.Still, service.getActivityUpdates().first())
        verify(exactly = 1) { client.requestActivityUpdates(any<Long>(), any<PendingIntent>()) }
        verify(exactly = 1) { client.removeActivityUpdates(any<PendingIntent>()) }
        listening.cancelAndJoin()
    }

    @Test
    fun `a transition stops the samples and a late one doesn't replace it`() = runBlocking {
        val service = service()
        val listening = launch(Dispatchers.Default) { service.getActivityUpdates().collect {} }
        val receiver = receiver()
        receiver.enter(DetectedActivity.IN_VEHICLE)
        assertEquals(UserActivity.InVehicle, service.getActivityUpdates().first())
        verify(exactly = 1) { client.removeActivityUpdates(any<PendingIntent>()) }
        receiver.sample(DetectedActivity.STILL)
        assertEquals(UserActivity.InVehicle, service.getActivityUpdates().first())
        listening.cancelAndJoin()
    }

    @Test
    fun `a guess counts only when it is sure enough`() = runBlocking {
        val service = service()
        val listening = launch(Dispatchers.Default) { service.getActivityUpdates().collect {} }
        val receiver = receiver()
        receiver.sample(DetectedActivity.STILL, confidence = 74)
        receiver.sample(DetectedActivity.WALKING, confidence = 50)
        assertEquals(UserActivity.Unknown, service.getActivityUpdates().first())
        verify(exactly = 0) { client.removeActivityUpdates(any<PendingIntent>()) }
        receiver.sample(DetectedActivity.STILL, confidence = 75)
        assertEquals(UserActivity.Still, service.getActivityUpdates().first())
        verify(exactly = 1) { client.removeActivityUpdates(any<PendingIntent>()) }
        listening.cancelAndJoin()
    }

    @Test
    fun `a moving guess needs more than half the confidence`() = runBlocking {
        val service = service()
        val listening = launch(Dispatchers.Default) { service.getActivityUpdates().collect {} }
        receiver().sample(DetectedActivity.IN_VEHICLE, confidence = 51)
        assertEquals(UserActivity.InVehicle, service.getActivityUpdates().first())
        listening.cancelAndJoin()
    }

    @Test
    fun `the samples stop after five minutes without a sure guess`() = runBlocking {
        val service = service()
        val listening = launch(Dispatchers.Default) { service.getActivityUpdates().collect {} }
        val receiver = receiver()
        // waits for the updates to have started
        receiver.sample(DetectedActivity.STILL, confidence = 40)
        nowMillis = 5 * 60_000L - 1
        receiver.sample(DetectedActivity.STILL, confidence = 40)
        verify(exactly = 0) { client.removeActivityUpdates(any<PendingIntent>()) }
        nowMillis = 5 * 60_000L
        receiver.sample(DetectedActivity.STILL, confidence = 40)
        verify(exactly = 1) { client.removeActivityUpdates(any<PendingIntent>()) }
        receiver.sample(DetectedActivity.STILL, confidence = 90)
        assertEquals(UserActivity.Unknown, service.getActivityUpdates().first())
        listening.cancelAndJoin()
    }

    @Test
    fun `a restart asks for the activity again`() = runBlocking {
        val service = service()
        var listening = launch(Dispatchers.Default) { service.getActivityUpdates().collect {} }
        receiver().sample(DetectedActivity.STILL)
        assertEquals(UserActivity.Still, service.getActivityUpdates().first())
        listening.cancelAndJoin()
        listening = launch(Dispatchers.Default) { service.getActivityUpdates().collect {} }
        val receiver = receiver()
        assertEquals(UserActivity.Unknown, service.getActivityUpdates().first())
        receiver.sample(DetectedActivity.STILL)
        assertEquals(UserActivity.Still, service.getActivityUpdates().first())
        verify(exactly = 2) { client.requestActivityUpdates(any<Long>(), any<PendingIntent>()) }
        verify(exactly = 2) { client.removeActivityUpdates(any<PendingIntent>()) }
        listening.cancelAndJoin()
    }

    @Test
    fun `only a change of activity keeps the phone awake`() = runBlocking {
        val service = service()
        val listening = launch(Dispatchers.Default) { service.getActivityUpdates().collect {} }
        val receiver = receiver()
        receiver.sample(DetectedActivity.TILTING)
        verify(exactly = 0) { wakeLock.acquire(any()) }
        receiver.sample(DetectedActivity.STILL)
        verify(exactly = 1) { wakeLock.acquire(any()) }
        receiver.enter(DetectedActivity.STILL)
        verify(exactly = 1) { wakeLock.acquire(any()) }
        receiver.enter(DetectedActivity.IN_VEHICLE)
        verify(exactly = 2) { wakeLock.acquire(any()) }
        listening.cancelAndJoin()
    }

    @Test
    fun `stopping before the activity is known stops the samples`() = runBlocking {
        val service = service()
        val listening = launch(Dispatchers.Default) { service.getActivityUpdates().collect {} }
        receiver()
        listening.cancelAndJoin()
        verify(exactly = 1) { client.removeActivityUpdates(any<PendingIntent>()) }
        assertEquals(0, registered.size)
    }

    @Test
    fun `while a send loop listens the activity updates are on`() = runBlocking {
        val service = service()
        val listeningWithoutUpdates = AtomicInteger()
        // the send loops of four groups starting and stopping again and again, on the IO threads
        List(4) {
                launch(Dispatchers.IO) {
                    repeat(500) {
                        service
                            .getActivityUpdates()
                            .onEach {
                                delay(2)
                                if (registered.isEmpty()) listeningWithoutUpdates.incrementAndGet()
                            }
                            .first()
                    }
                }
            }
            .joinAll()
        assertEquals(0, listeningWithoutUpdates.get())
        assertEquals(0, registered.size)
    }
}
