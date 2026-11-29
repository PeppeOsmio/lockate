package com.peppeosmio.lockate.domain.history

import com.peppeosmio.lockate.domain.LocationRecord
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

/**
 * The saved positions with the member's [lastKnown] one added when it is from [start] until [end]
 * and newer than all of them: the server saves a position only with the next post after the
 * interval, so the last one isn't in the history yet.
 */
@OptIn(ExperimentalTime::class)
fun List<LocationRecord>.withLastKnown(
    lastKnown: LocationRecord?,
    start: Instant,
    end: Instant,
): List<LocationRecord> {
    lastKnown ?: return this
    val time = lastKnown.timestamp.toInstant(TimeZone.UTC)
    val isNew = time >= start && time < end && none { it.timestamp >= lastKnown.timestamp }
    return if (isNew) this + lastKnown else this
}
