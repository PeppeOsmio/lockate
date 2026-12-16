package com.peppeosmio.lockate.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class LocationFixTest {

    private fun fix(speed: Float?, speedAccuracy: Float?) =
        LocationFix(
            coordinates = Coordinates(45.0, 9.0),
            accuracyMeters = 5f,
            atMillis = 0L,
            speedMetersPerSecond = speed,
            speedAccuracyMetersPerSecond = speedAccuracy,
        )

    @Test
    fun `the log tells the speed and how far off it may be`() {
        assertEquals("speed=3.0 speedAcc=2.8", fix(3.04f, 2.76f).speedForLog())
    }

    @Test
    fun `the log tells a dash for what the fix doesn't have`() {
        assertEquals("speed=- speedAcc=-", fix(null, null).speedForLog())
        assertEquals("speed=0.0 speedAcc=-", fix(0f, null).speedForLog())
    }
}
