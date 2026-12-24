package com.peppeosmio.lockate.platform_service

import com.peppeosmio.lockate.domain.LocationFix

private const val MOVED_METERS = 50.0
private const val IDLE_AFTER_MILLIS = 5 * 60_000L
internal const val IDLE_FIX_INTERVAL_MILLIS = 60_000L

/**
 * How often the GPS looks for a fix while the activity is unknown. A phone already still when the
 * sharing starts may never learn that it is, so one that stays in a spot for 5 minutes slows down
 * until it leaves it.
 */
internal class UnknownActivityPace {
    // where we have been since its time
    private var spot: LocationFix? = null

    fun intervalAfter(fix: LocationFix): Long {
        val known = spot
        if (known == null || hasLeft(known, fix)) {
            spot = fix
            return FAST_INTERVAL_MILLIS
        }
        // a better fix of the same spot says where it is, not that we came later
        if (fix.accuracyMeters < known.accuracyMeters) spot = fix.copy(atMillis = known.atMillis)
        return if (fix.atMillis - known.atMillis >= IDLE_AFTER_MILLIS) IDLE_FIX_INTERVAL_MILLIS
        else FAST_INTERVAL_MILLIS
    }

    // a poor fix jumps around without us moving
    private fun hasLeft(spot: LocationFix, fix: LocationFix) =
        spot.coordinates.distanceMetersTo(fix.coordinates) >=
            maxOf(MOVED_METERS, (spot.accuracyMeters + fix.accuracyMeters).toDouble())

    companion object {
        const val FAST_INTERVAL_MILLIS = 5_000L
    }
}
