package com.peppeosmio.lockate.service.anonymous_group

import com.peppeosmio.lockate.domain.UserActivity
import com.peppeosmio.lockate.service.location.Position

/**
 * Which positions of a group's send loop are worth a post: the GPS gives one every few seconds, and
 * all of them go to the geofence tracker, but the server gets only the ones [SPACING_METERS] from
 * the last one it got, the ones with a place event or a new activity, and those of a stop, since no
 * other follows. A requested one always goes: somebody is waiting for it. After a failed post the
 * next ones wait [RETRY_MILLIS], so a server that is down isn't asked at every fix.
 */
internal class SendFilter {
    private var delivered: Position? = null
    private var failedAt: Long? = null

    @Synchronized
    fun shouldSend(position: Position, hasPlaceEvents: Boolean, nowMillis: Long): Boolean {
        if (position.activity == UserActivity.Still || position.isRequested) return true
        if (failedAt?.let { nowMillis - it < RETRY_MILLIS } == true) return false
        val last = delivered ?: return true
        return hasPlaceEvents ||
            position.activity != last.activity ||
            position.fix.coordinates.distanceMetersTo(last.fix.coordinates) >= SPACING_METERS
    }

    @Synchronized
    fun onPosted(position: Position, delivered: Boolean, nowMillis: Long) {
        if (delivered) this.delivered = position
        failedAt = if (delivered) null else nowMillis
    }

    companion object {
        const val SPACING_METERS = 50.0
        const val RETRY_MILLIS = 10_000L
    }
}
