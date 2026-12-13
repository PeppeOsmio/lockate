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
import com.google.android.gms.location.ActivityTransitionRequest
import com.google.android.gms.tasks.Task
import com.peppeosmio.lockate.service.PermissionsService
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkConstructor
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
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

    private val context =
        mockk<Context>(relaxed = true) {
            every { packageName } returns "com.peppeosmio.lockate"
            every { getSystemService(PowerManager::class.java) } returns
                mockk<PowerManager> {
                    every { newWakeLock(any(), any()) } returns mockk(relaxed = true)
                }
            every { unregisterReceiver(any()) } answers { registered.remove(firstArg()) }
        }

    private val permissionsService =
        mockk<PermissionsService> { every { isPermissionDenied(any()) } returns false }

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
        val client =
            mockk<ActivityRecognitionClient> {
                every {
                    requestActivityTransitionUpdates(
                        any<ActivityTransitionRequest>(),
                        any<PendingIntent>(),
                    )
                } answers
                    {
                        // a call into Play Services, which takes a while
                        Thread.sleep(1)
                        task
                    }
                every { removeActivityTransitionUpdates(any<PendingIntent>()) } returns task
            }
        every { ActivityRecognition.getClient(any<Context>()) } returns client
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    @Test
    fun `while a send loop listens the activity updates are on`() = runBlocking {
        val service = ActivityService(context, permissionsService, mockk(relaxed = true))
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
