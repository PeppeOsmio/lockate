package com.peppeosmio.lockate.service.anonymous_group

import com.peppeosmio.lockate.domain.Coordinates
import com.peppeosmio.lockate.domain.LocationFix
import com.peppeosmio.lockate.domain.UserActivity
import com.peppeosmio.lockate.domain.anonymous_group.Place
import com.peppeosmio.lockate.domain.anonymous_group.PlaceTransition
import com.peppeosmio.lockate.domain.anonymous_group.TransitionKind
import com.peppeosmio.lockate.service.geofence.GeofenceTracker
import com.peppeosmio.lockate.service.location.Position
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SendFilterTest {
    private val origin = Coordinates(40.0, 14.0)
    private val filter = SendFilter()

    private fun position(
        metersNorth: Double,
        activity: UserActivity = UserActivity.OnFoot,
        at: Long = 0,
        isFresh: Boolean = true,
    ) =
        Position(
            LocationFix(
                Coordinates(origin.latitude + metersNorth / 111_195.0, origin.longitude),
                10f,
                at,
            ),
            isFresh,
            activity,
        )

    private fun shouldSend(position: Position, at: Long = 0, hasPlaceEvents: Boolean = false) =
        filter.shouldSend(position, hasPlaceEvents, at)

    @Test
    fun `the first position is sent`() {
        assertTrue(shouldSend(position(0.0)))
    }

    @Test
    fun `moving, positions are sent 25 m from the last one the server got`() {
        filter.onPosted(position(0.0), delivered = true, 0)

        assertFalse(shouldSend(position(20.0)))
        assertFalse(shouldSend(position(-20.0)))
        assertTrue(shouldSend(position(26.0)))
    }

    @Test
    fun `a requested position is sent without moving, also right after a failed post`() {
        filter.onPosted(position(0.0), delivered = true, 0)
        filter.onPosted(position(0.0), delivered = false, 0)

        assertTrue(shouldSend(position(0.0).copy(isRequested = true), at = 1_000))
        assertFalse(shouldSend(position(60.0), at = 1_000))
    }

    @Test
    fun `a place event is sent without moving 25 m`() {
        filter.onPosted(position(0.0), delivered = true, 0)

        assertTrue(shouldSend(position(5.0), hasPlaceEvents = true))
    }

    @Test
    fun `a new activity is sent without moving 25 m`() {
        filter.onPosted(position(0.0), delivered = true, 0)

        assertTrue(shouldSend(position(0.0, UserActivity.InVehicle, isFresh = false)))
    }

    @Test
    fun `both positions of a stop are sent`() {
        filter.onPosted(position(0.0), delivered = true, 0)
        val last = position(5.0, UserActivity.Still, isFresh = false)
        assertTrue(shouldSend(last))
        filter.onPosted(last, delivered = true, 0)

        assertTrue(shouldSend(position(10.0, UserActivity.Still)))
    }

    @Test
    fun `a failed post is tried again without another 25 m, but not at every fix`() {
        filter.onPosted(position(0.0), delivered = true, 0)
        filter.onPosted(position(60.0), delivered = false, 0)

        assertFalse(shouldSend(position(62.0), at = 2_000))
        assertTrue(shouldSend(position(64.0), at = SendFilter.RETRY_MILLIS))

        filter.onPosted(position(64.0), delivered = true, SendFilter.RETRY_MILLIS)
        assertFalse(shouldSend(position(66.0), at = 60_000))
    }

    @Test
    fun `stopping right after a failed post is sent at once`() {
        filter.onPosted(position(0.0), delivered = false, 0)

        assertTrue(shouldSend(position(5.0, UserActivity.Still), at = 1_000))
    }

    @Test
    fun `walking around home for long announces the arrival a minute after entering`() {
        val home = Place(id = "home", name = "Home", center = origin, radiusMeters = 100.0)
        val tracker = GeofenceTracker().also { it.replacePlaces(listOf(home)) }
        val sent = mutableListOf<Pair<Long, List<PlaceTransition>>>()
        fun fix(metersNorth: Double, at: Long) {
            val position = position(metersNorth, at = at)
            val transitions = tracker.update(position.fix, position.activity, at)
            if (!filter.shouldSend(position, transitions.isNotEmpty(), at)) return
            sent += at / 1_000 to transitions
            tracker.confirm(transitions, at)
            filter.onPosted(position, delivered = true, at)
        }

        fix(130.0, 0)
        fix(60.0, 15_000)
        for (seconds in 30L..600L step 15) {
            fix(if (seconds % 2 == 0L) 50.0 else 70.0, seconds * 1_000)
        }

        assertEquals(
            listOf(
                0L to emptyList(),
                15L to emptyList(),
                75L to listOf(PlaceTransition("home", TransitionKind.Enter)),
            ),
            sent,
        )
    }
}
