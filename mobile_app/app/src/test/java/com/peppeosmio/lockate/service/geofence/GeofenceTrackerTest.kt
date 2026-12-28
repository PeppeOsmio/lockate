package com.peppeosmio.lockate.service.geofence

import com.peppeosmio.lockate.domain.Coordinates
import com.peppeosmio.lockate.domain.LocationFix
import com.peppeosmio.lockate.domain.UserActivity
import com.peppeosmio.lockate.domain.anonymous_group.Place
import com.peppeosmio.lockate.domain.anonymous_group.PlaceTransition
import com.peppeosmio.lockate.domain.anonymous_group.TransitionKind
import com.peppeosmio.lockate.platform_service.fixIntervalMillis
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GeofenceTrackerTest {

    private val home =
        Place(
            id = "home",
            name = "Home",
            center = Coordinates(40.0, 14.0),
            radiusMeters = 100.0,
        )

    private val work = home.copy(id = "work", center = north(1_000.0))

    // the time of the last fix
    private var now = 0L

    // meters north of the center of home
    private fun north(meters: Double) =
        Coordinates(home.center.latitude + meters / 111_195.0, home.center.longitude)

    private fun tracker(vararg places: Place) =
        GeofenceTracker().also {
            it.replacePlaces(places.toList())
        }

    // a fix, by default a second after the last one, whose transitions the server gets at once
    private fun GeofenceTracker.update(
        position: Coordinates,
        accuracy: Float = 10f,
        at: Long = now + 1_000,
        activity: UserActivity = UserActivity.OnFoot,
    ) =
        update(LocationFix(position, accuracy, at), activity, at).also {
            now = at
            confirm(it, at)
        }

    private fun GeofenceTracker.unsent(
        position: Coordinates,
        at: Long = now + 1_000,
        activity: UserActivity = UserActivity.OnFoot,
    ) = update(LocationFix(position, 10f, at), activity, at).also { now = at }

    // a fix at [position] and another one there [SETTLE_MILLIS] later, which settles a crossing
    private fun GeofenceTracker.settle(position: Coordinates): List<PlaceTransition> {
        update(position)
        return update(position, at = now + GeofenceTracker.SETTLE_MILLIS)
    }

    private fun enter(place: String) = PlaceTransition(place, TransitionKind.Enter)

    private fun exit(place: String) = PlaceTransition(place, TransitionKind.Exit)

    @Test
    fun `the first position sets the state without a transition`() {
        val tracker = tracker(home)

        assertTrue(tracker.update(north(10.0)).isEmpty())
        assertEquals(listOf(exit("home")), tracker.settle(north(300.0)))
    }

    @Test
    fun `the first position outside sets the state to outside without a transition`() {
        val tracker = tracker(home)

        assertTrue(tracker.update(north(500.0)).isEmpty())
        assertEquals(listOf(enter("home")), tracker.settle(north(50.0)))
    }

    @Test
    fun `a crossing is announced once a fix 15 s later is on the same side`() {
        val tracker = tracker(home)
        tracker.update(north(10.0))
        val crossedAt = now + 1_000

        assertTrue(tracker.unsent(north(300.0), at = crossedAt).isEmpty())
        assertTrue(tracker.unsent(north(310.0), at = crossedAt + 14_999).isEmpty())
        assertEquals(
            listOf(exit("home")),
            tracker.unsent(north(320.0), at = crossedAt + 15_000),
        )
    }

    @Test
    fun `on foot the third fix across announces the crossing, also when fixes come early`() {
        val tracker = tracker(home)
        tracker.update(north(10.0))
        val crossedAt = now + 1_000
        val interval = fixIntervalMillis(UserActivity.OnFoot) - 500

        assertTrue(tracker.unsent(north(300.0), at = crossedAt).isEmpty())
        assertTrue(tracker.unsent(north(310.0), at = crossedAt + interval).isEmpty())
        assertEquals(
            listOf(exit("home")),
            tracker.unsent(north(320.0), at = crossedAt + 2 * interval),
        )
    }

    @Test
    fun `a jump out and back at the next fix is never announced`() {
        val tracker = tracker(home)
        tracker.update(north(10.0))

        assertTrue(tracker.update(north(300.0)).isEmpty())
        assertTrue(tracker.update(north(10.0), at = now + 10_000).isEmpty())
        assertTrue(tracker.update(north(10.0), at = now + GeofenceTracker.SETTLE_MILLIS).isEmpty())
    }

    @Test
    fun `a quick pass through a place is never announced`() {
        val tracker = tracker(home)
        tracker.update(north(500.0))

        assertTrue(tracker.update(north(0.0)).isEmpty())
        assertTrue(tracker.update(north(-500.0), at = now + 10_000).isEmpty())
        assertTrue(
            tracker.update(north(-600.0), at = now + GeofenceTracker.SETTLE_MILLIS).isEmpty()
        )
    }

    @Test
    fun `an inaccurate fix doesn't settle a crossing`() {
        val tracker = tracker(home)
        tracker.update(north(10.0))
        tracker.unsent(north(300.0))

        assertTrue(
            tracker
                .update(north(300.0), accuracy = 80f, at = now + GeofenceTracker.SETTLE_MILLIS)
                .isEmpty()
        )
        assertEquals(listOf(exit("home")), tracker.update(north(300.0)))
    }

    @Test
    fun `while still a fix across the edge crosses nothing`() {
        val tracker = tracker(home)
        tracker.update(north(10.0))

        assertTrue(tracker.update(north(300.0), activity = UserActivity.Still).isEmpty())
        assertTrue(
            tracker
                .update(north(300.0), at = now + 10 * 60_000, activity = UserActivity.Still)
                .isEmpty()
        )
        assertTrue(tracker.settle(north(10.0)).isEmpty())
    }

    @Test
    fun `the fix of where we stopped announces an arrival no moving fix saw`() {
        val tracker = tracker(home)
        tracker.update(north(125.0))
        val at = now + 1_000

        assertEquals(
            listOf(enter("home")),
            tracker.update(
                LocationFix(north(75.0), 10f, at),
                UserActivity.Still,
                at,
                isStopFix = true,
            ),
        )
    }

    @Test
    fun `turning still announces the pending crossings at once`() {
        val tracker = tracker(home, work)
        tracker.update(north(10.0))
        tracker.unsent(work.center)

        assertEquals(
            setOf(exit("home"), enter("work")),
            tracker.unsent(work.center, activity = UserActivity.Still).toSet(),
        )
    }

    @Test
    fun `the first position seeds the state also while still`() {
        val tracker = tracker(home)

        assertTrue(tracker.update(north(10.0), activity = UserActivity.Still).isEmpty())
        assertEquals(listOf(exit("home")), tracker.settle(north(300.0)))
    }

    @Test
    fun `entering announces an arrival once`() {
        val tracker = tracker(home)
        tracker.update(north(500.0))

        assertEquals(listOf(enter("home")), tracker.settle(north(50.0)))
        assertTrue(tracker.update(north(40.0)).isEmpty())
    }

    @Test
    fun `leaving announces a departure once`() {
        val tracker = tracker(home)
        tracker.update(north(10.0))

        assertEquals(listOf(exit("home")), tracker.settle(north(300.0)))
        assertTrue(tracker.update(north(400.0)).isEmpty())
    }

    @Test
    fun `wobbling on the edge doesn't produce transitions`() {
        val tracker = tracker(home)
        tracker.update(north(50.0))

        val fixes = listOf(95.0, 105.0, 98.0, 110.0, 99.0, 101.0)

        assertTrue(
            fixes
                .flatMap {
                    tracker.update(north(it), at = now + GeofenceTracker.SETTLE_MILLIS)
                }
                .isEmpty()
        )
    }

    @Test
    fun `the hysteresis margin never exceeds a fifth of the radius`() {
        val small = home.copy(id = "small", radiusMeters = 30.0)
        val tracker = tracker(small)
        tracker.update(north(10.0))

        // 30 m radius: margin is 6 m, so 37 m is outside
        assertEquals(listOf(exit("small")), tracker.settle(north(37.0)))
    }

    @Test
    fun `a place created while inside doesn't announce an arrival`() {
        val tracker = tracker()
        tracker.update(north(10.0))

        tracker.upsertPlace(home)

        assertTrue(tracker.update(north(10.0)).isEmpty())
        assertEquals(listOf(exit("home")), tracker.settle(north(300.0)))
    }

    @Test
    fun `a place learned after the fix that crossed it announces the crossing once settled`() {
        val tracker = tracker()
        tracker.update(north(500.0))
        tracker.unsent(north(50.0))

        tracker.upsertPlace(home)

        assertTrue(tracker.unsent(north(50.0)).isEmpty())
        assertEquals(
            listOf(enter("home")),
            tracker.unsent(north(50.0), at = now + GeofenceTracker.SETTLE_MILLIS),
        )
    }

    @Test
    fun `a place crossed while the posts failed is announced when we learn of it`() {
        val tracker = tracker()
        tracker.update(north(500.0))
        tracker.unsent(north(300.0))
        tracker.unsent(north(50.0))
        tracker.unsent(north(40.0))

        tracker.upsertPlace(home)

        tracker.unsent(north(40.0))
        assertEquals(
            listOf(enter("home")),
            tracker.unsent(north(40.0), at = now + GeofenceTracker.SETTLE_MILLIS),
        )
    }

    @Test
    fun `a place created around us while we stand still announces nothing`() {
        val tracker = tracker()
        tracker.update(north(10.0))
        tracker.unsent(north(10.0))

        tracker.upsertPlace(home)

        assertTrue(tracker.unsent(north(10.0)).isEmpty())
        assertTrue(tracker.unsent(north(10.0), at = now + GeofenceTracker.SETTLE_MILLIS).isEmpty())
    }

    @Test
    fun `a crossing older than the pending limit isn't announced`() {
        val tracker = tracker()
        tracker.update(north(500.0))
        val confirmedAt = now
        tracker.unsent(north(50.0), at = confirmedAt + GeofenceTracker.MAX_PENDING_MILLIS)

        tracker.upsertPlace(home)

        assertTrue(tracker.unsent(north(50.0)).isEmpty())
        assertTrue(tracker.unsent(north(50.0), at = now + GeofenceTracker.SETTLE_MILLIS).isEmpty())
    }

    @Test
    fun `a place moved onto us takes us as inside silently`() {
        val tracker = tracker(home)
        tracker.update(north(1_000.0))

        tracker.upsertPlace(home.copy(center = north(1_000.0)))

        assertTrue(tracker.update(north(1_010.0)).isEmpty())
        assertEquals(listOf(exit("home")), tracker.settle(north(1_500.0)))
    }

    @Test
    fun `a place renamed keeps its state`() {
        val tracker = tracker(home)
        tracker.update(north(10.0))
        // inside the margin: still inside, though a fresh look would say outside
        tracker.update(north(110.0))

        tracker.upsertPlace(home.copy(name = "Casa"))

        assertTrue(tracker.update(north(110.0)).isEmpty())
        assertEquals(listOf(exit("home")), tracker.settle(north(300.0)))
    }

    @Test
    fun `a replaced place list drops the missing places`() {
        val tracker = tracker(home, work)
        tracker.update(north(10.0))

        tracker.replacePlaces(listOf(work))

        assertEquals(listOf(enter("work")), tracker.settle(work.center))
    }

    @Test
    fun `removed places are forgotten`() {
        val tracker = tracker(home)
        tracker.update(north(10.0))

        tracker.removePlace("home")

        assertTrue(tracker.settle(north(300.0)).isEmpty())
    }

    @Test
    fun `several places report their own transitions`() {
        val tracker = tracker(home, work)
        tracker.update(north(10.0))

        assertEquals(setOf(exit("home"), enter("work")), tracker.settle(work.center).toSet())
    }

    @Test
    fun `inaccurate fixes are ignored`() {
        val tracker = tracker(home)
        tracker.update(north(10.0))

        assertTrue(tracker.update(north(300.0), accuracy = 80f).isEmpty())
        assertTrue(
            tracker
                .update(north(300.0), accuracy = 80f, at = now + GeofenceTracker.SETTLE_MILLIS)
                .isEmpty()
        )
        assertEquals(listOf(exit("home")), tracker.settle(north(300.0)))
    }

    @Test
    fun `an inaccurate first fix doesn't seed the state`() {
        val tracker = tracker(home)
        tracker.update(north(10.0), accuracy = 80f)

        assertTrue(tracker.update(north(300.0)).isEmpty())
        assertEquals(listOf(enter("home")), tracker.settle(north(10.0)))
    }

    @Test
    fun `after forgetting the position the next fix seeds silently`() {
        val tracker = tracker(home)
        tracker.update(north(10.0))

        tracker.forgetPosition()

        assertTrue(tracker.update(north(300.0)).isEmpty())
        assertEquals(listOf(enter("home")), tracker.settle(north(10.0)))
    }

    @Test
    fun `an unconfirmed transition comes back with the next fix`() {
        val tracker = tracker(home)
        tracker.update(north(10.0))
        tracker.unsent(north(300.0))

        assertEquals(
            listOf(exit("home")),
            tracker.unsent(north(300.0), at = now + GeofenceTracker.SETTLE_MILLIS),
        )
        assertEquals(listOf(exit("home")), tracker.unsent(north(310.0)))
    }

    @Test
    fun `an inaccurate fix still returns the unconfirmed transitions`() {
        val tracker = tracker(home)
        tracker.update(north(10.0))
        tracker.unsent(north(300.0))
        tracker.unsent(north(300.0), at = now + GeofenceTracker.SETTLE_MILLIS)

        assertEquals(
            listOf(exit("home")),
            tracker.update(
                LocationFix(north(10.0), 80f, now + 1_000),
                UserActivity.OnFoot,
                now + 1_000,
            ),
        )
    }

    @Test
    fun `an exit and an entry both unconfirmed cancel out`() {
        val tracker = tracker(home)
        tracker.update(north(10.0))
        tracker.unsent(north(300.0))
        tracker.unsent(north(300.0), at = now + GeofenceTracker.SETTLE_MILLIS)

        assertTrue(tracker.unsent(north(10.0)).isEmpty())
    }

    @Test
    fun `a transition unconfirmed for too long is dropped`() {
        val tracker = tracker(home)
        tracker.update(north(10.0))
        val crossedAt = now + 1_000
        tracker.unsent(north(300.0), at = crossedAt)
        tracker.unsent(north(300.0), at = crossedAt + GeofenceTracker.SETTLE_MILLIS)

        assertTrue(
            tracker
                .unsent(north(310.0), at = crossedAt + GeofenceTracker.MAX_PENDING_MILLIS)
                .isEmpty()
        )
        tracker.unsent(north(10.0))
        assertEquals(
            listOf(enter("home")),
            tracker.unsent(north(10.0), at = now + GeofenceTracker.SETTLE_MILLIS),
        )
    }

    @Test
    fun `a confirmation that a later fix overtook leaves the new transition pending`() {
        val tracker = tracker(home)
        tracker.update(north(10.0))
        tracker.unsent(north(300.0))
        val sent = tracker.unsent(north(300.0), at = now + GeofenceTracker.SETTLE_MILLIS)
        tracker.unsent(north(10.0))

        tracker.confirm(sent, nowMillis = now)

        assertTrue(tracker.unsent(north(10.0)).isEmpty())
        assertEquals(
            listOf(enter("home")),
            tracker.unsent(north(10.0), at = now + GeofenceTracker.SETTLE_MILLIS),
        )
    }

    @Test
    fun `confirming a removed place does nothing`() {
        val tracker = tracker(home)
        tracker.update(north(10.0))
        tracker.unsent(north(300.0))
        val sent = tracker.unsent(north(300.0), at = now + GeofenceTracker.SETTLE_MILLIS)
        tracker.removePlace("home")

        tracker.confirm(sent, nowMillis = now)

        assertTrue(tracker.settle(north(10.0)).isEmpty())
    }
}
