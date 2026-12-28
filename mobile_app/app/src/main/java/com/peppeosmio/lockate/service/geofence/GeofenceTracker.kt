package com.peppeosmio.lockate.service.geofence

import com.peppeosmio.lockate.domain.Coordinates
import com.peppeosmio.lockate.domain.LocationFix
import com.peppeosmio.lockate.domain.UserActivity
import com.peppeosmio.lockate.domain.anonymous_group.Place
import com.peppeosmio.lockate.domain.anonymous_group.PlaceTransition
import com.peppeosmio.lockate.domain.anonymous_group.TransitionKind
import kotlin.math.min

/**
 * Tells when we enter or leave the places of a group, from our own fixes. Entering needs to get
 * [HYSTERESIS_MAX_METERS] (at most a fifth of the radius) inside the place and leaving that far
 * outside, so a GPS jittering on the edge doesn't produce a burst of events.
 *
 * Only accurate fixes count. The map takes a poor one when there is nothing better, but here it
 * would send the others annoying and false notifications, that we left home while we sit in it:
 * better a late event, or none, than a false one.
 *
 * Indoors even a fix that says it is accurate can be far outside the building, so one fix isn't
 * enough: a crossing is announced once a fix at least [SETTLE_MILLIS] later is still on the new
 * side, and a jump out and back or a quick pass by a place announces nothing. While Activity
 * Recognition says we are still, fixes cross nothing, since we can't have left: a still phone
 * indoors is where most jumps happen. The one exception is the accurate fix taken as we stop: the
 * moving ones come seconds apart, so it may be the first inside the place. Turning still settles
 * the crossings waiting for a later fix instead, because we stopped on their side: arriving home
 * and sitting down at once is announced, and no other fix would come.
 *
 * The first fix takes the state of our position without announcing anything, so nobody is told
 * about an arrival that happened hours ago. A place that is new, moved or resized takes the state
 * of the last position the server got from us (the last [confirm]), if that is less than
 * [MAX_PENDING_MILLIS] old, else of our position: updating again then announces a crossing made
 * since, also while the posts failed, while a place created around us stays silent. The send loop
 * learns of a changed place only from a post's answer (see `docs/architecture/sending.md`).
 *
 * The transitions are computed against the state the server confirmed, not the last one seen: they
 * are returned by every [update] until [confirm] is called with them, so a post that failed is
 * repeated by the next one, an entry and an exit both made meanwhile cancel out, and one waiting
 * for more than [MAX_PENDING_MILLIS] is dropped, since the receivers would take it as just
 * happened.
 */
class GeofenceTracker {
    private val places = mutableMapOf<String, Place>()
    private var position: Coordinates? = null
    // the last position the server got from us, and when
    private var confirmedPosition: Coordinates? = null
    private var confirmedAt = 0L
    private val inside = mutableMapOf<String, Boolean>()
    private val confirmed = mutableMapOf<String, Boolean>()
    private val divergedAt = mutableMapOf<String, Long>()
    // the crossings waiting for a fix SETTLE_MILLIS later on the same side, with the time of the
    // fix that crossed: the fixes' own times, so a late fix can't settle one, while divergedAt and
    // confirmedAt are the times of the updates
    private val unsettledSince = mutableMapOf<String, Long>()

    @Synchronized
    fun replacePlaces(newPlaces: List<Place>) {
        places.keys.filter { id -> newPlaces.none { it.id == id } }.forEach { removePlace(it) }
        newPlaces.forEach { upsertPlace(it) }
    }

    @Synchronized
    fun upsertPlace(place: Place) {
        val old = places.put(place.id, place)
        if (old == null || old.center != place.center || old.radiusMeters != place.radiusMeters) {
            (confirmedPosition ?: position)?.let { seed(place.id, place.contains(it)) }
        }
    }

    @Synchronized
    fun removePlace(placeId: String) {
        places.remove(placeId)
        inside.remove(placeId)
        confirmed.remove(placeId)
        divergedAt.remove(placeId)
        unsettledSince.remove(placeId)
    }

    /** Makes the next fix seed the state silently, for when we haven't been tracked for a while. */
    @Synchronized
    fun forgetPosition() {
        position = null
        confirmedPosition = null
        inside.clear()
        confirmed.clear()
        divergedAt.clear()
        unsettledSince.clear()
    }

    /**
     * The transitions the server hasn't confirmed yet, after taking [fix] into account. While
     * [activity] is still, [fix] only sets the state when there is none yet, and the crossings
     * waiting for a later fix are settled at once. [isStopFix]: [fix] is the one of where we just
     * stopped, which can cross.
     */
    @Synchronized
    fun update(
        fix: LocationFix,
        activity: UserActivity,
        nowMillis: Long,
        isStopFix: Boolean = false,
    ): List<PlaceTransition> {
        val isStill = activity == UserActivity.Still
        if (fix.isAccurate && (!isStill || isStopFix || position == null)) see(fix, nowMillis)
        if (isStill) unsettledSince.clear()
        return pending(nowMillis)
    }

    /** The server got our position and [transitions]: they are no longer returned. */
    @Synchronized
    fun confirm(transitions: List<PlaceTransition>, nowMillis: Long) {
        confirmedPosition = position
        confirmedAt = nowMillis
        transitions
            .filter { it.placeId in places }
            .forEach {
                confirmed[it.placeId] = it.kind == TransitionKind.Enter
                track(it.placeId, nowMillis)
            }
    }

    private fun see(fix: LocationFix, nowMillis: Long) {
        val coordinates = fix.coordinates
        if (position == null) {
            position = coordinates
            places.values.forEach { seed(it.id, it.contains(coordinates)) }
            return
        }
        position = coordinates
        places.values.forEach { place ->
            val distance = coordinates.distanceMetersTo(place.center)
            val margin = min(HYSTERESIS_MAX_METERS, place.radiusMeters * 0.2)
            val wasInside = inside.getValue(place.id)
            val isInside =
                if (wasInside) {
                    distance <= place.radiusMeters + margin
                } else {
                    distance < place.radiusMeters - margin
                }
            if (isInside != wasInside) {
                inside[place.id] = isInside
                unsettledSince[place.id] = fix.atMillis
                track(place.id, nowMillis)
            } else if (
                unsettledSince[place.id]?.let { fix.atMillis - it >= SETTLE_MILLIS } == true
            ) {
                unsettledSince.remove(place.id)
            }
        }
    }

    private fun pending(nowMillis: Long): List<PlaceTransition> {
        if (nowMillis - confirmedAt >= MAX_PENDING_MILLIS) confirmedPosition = null
        divergedAt.entries.removeAll { (id, since) ->
            (nowMillis - since >= MAX_PENDING_MILLIS).also { stale ->
                if (stale) confirmed[id] = inside.getValue(id)
            }
        }
        return divergedAt.keys
            .filter { it !in unsettledSince }
            .map { id ->
                PlaceTransition(
                    id,
                    if (inside.getValue(id)) TransitionKind.Enter else TransitionKind.Exit,
                )
            }
    }

    private fun seed(placeId: String, isInside: Boolean) {
        inside[placeId] = isInside
        confirmed[placeId] = isInside
        divergedAt.remove(placeId)
        unsettledSince.remove(placeId)
    }

    private fun track(placeId: String, nowMillis: Long) {
        if (inside[placeId] == confirmed[placeId]) {
            divergedAt.remove(placeId)
        } else {
            divergedAt.putIfAbsent(placeId, nowMillis)
        }
    }

    private fun Place.contains(position: Coordinates) =
        position.distanceMetersTo(center) <= radiusMeters

    companion object {
        private const val HYSTERESIS_MAX_METERS = 20.0
        const val MAX_PENDING_MILLIS = 5 * 60_000L
        // two or three fixes more on foot; much less would announce a car driving past a place
        const val SETTLE_MILLIS = 20_000L
    }
}
