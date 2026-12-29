package com.peppeosmio.lockate.service

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.peppeosmio.lockate.utils.LockatePermission
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PermissionsServiceTest {
    private val on = mutableSetOf<String>()
    private var ignoresBatteryOptimizations = false
    private val context =
        mockk<Context> {
            every { packageName } returns "app"
            every { getSystemService(PowerManager::class.java) } returns
                mockk {
                    every { isIgnoringBatteryOptimizations("app") } answers
                        {
                            ignoresBatteryOptimizations
                        }
                }
        }
    private val service = PermissionsService(context)

    @Before
    fun setUp() {
        mockkStatic(ContextCompat::class)
        every { ContextCompat.checkSelfPermission(context, any()) } answers
            {
                if (secondArg<String>() in on) PackageManager.PERMISSION_GRANTED
                else PackageManager.PERMISSION_DENIED
            }
    }

    @After
    fun tearDown() {
        unmockkStatic(ContextCompat::class)
    }

    private val precise =
        setOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)

    @Test
    fun `location is on only when precise and all the time`() {
        on += precise
        assertTrue(service.isPreciseLocationGranted())
        assertFalse(service.isGranted(LockatePermission.Location))
        on += Manifest.permission.ACCESS_BACKGROUND_LOCATION
        assertTrue(service.isGranted(LockatePermission.Location))
    }

    @Test
    fun `an approximate location is not precise`() {
        assertFalse(service.isOnlyApproximateLocationGranted())
        on += Manifest.permission.ACCESS_COARSE_LOCATION
        assertFalse(service.isPreciseLocationGranted())
        assertTrue(service.isOnlyApproximateLocationGranted())
        on += Manifest.permission.ACCESS_FINE_LOCATION
        assertFalse(service.isOnlyApproximateLocationGranted())
    }

    @Test
    fun `battery is on when the phone doesn't optimize Lockate`() {
        assertFalse(service.isGranted(LockatePermission.UnrestrictedBattery))
        ignoresBatteryOptimizations = true
        assertTrue(service.isGranted(LockatePermission.UnrestrictedBattery))
    }

    @Test
    fun `sharing works with the battery still optimized`() {
        on += precise
        on += Manifest.permission.ACCESS_BACKGROUND_LOCATION
        assertFalse(service.canShare())
        on += Manifest.permission.ACTIVITY_RECOGNITION
        assertTrue(service.canShare())
    }
}
