package com.peppeosmio.lockate.service.location

import android.os.SystemClock
import com.peppeosmio.lockate.domain.LocationFix
import com.peppeosmio.lockate.domain.UserActivity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

internal const val GOOD_ACCURACY_METERS = 30f
internal const val STALE_FIX_MILLIS = 60_000L
internal const val STILL_ACQUIRE_MILLIS = 20_000L
internal const val ANSWER_MILLIS = 15_000L

private val LocationFix.isAccurate
    get() = accuracyMeters <= GOOD_ACCURACY_METERS

// an accuracy is the radius the phone is in two times out of three, so twice that is almost always
private fun LocationFix.mayBeAt(other: LocationFix) =
    coordinates.distanceMetersTo(other.coordinates) <= 2 * (accuracyMeters + other.accuracyMeters)

/** The fix to send while still: the newest accurate one, or the best of the last minute */
internal fun pickGoodFix(current: LocationFix?, candidate: LocationFix): LocationFix =
    when {
        current == null -> candidate
        candidate.isAccurate -> candidate
        candidate.atMillis - current.atMillis > STALE_FIX_MILLIS -> candidate
        candidate.accuracyMeters <= current.accuracyMeters -> candidate
        else -> current
    }

/**
 * [isFresh] is false when [fix] is the remembered one and not a new GPS fix. [isRequested]:
 * somebody is looking at the map and asked for it.
 */
data class Position(
    val fix: LocationFix,
    val isFresh: Boolean,
    val activity: UserActivity,
    val isRequested: Boolean = false,
) {
    /** The fix of where we just stopped. A requested one may come after hours of stillness. */
    val isStopFix
        get() = activity == UserActivity.Still && isFresh && !isRequested
}

/**
 * Our positions, led by the activity; the send loops choose which ones to post and look for the
 * places we cross in all of them, so a fix counts for both or for neither. While the user moves,
 * every accurate fix of [gpsFixes] is given, and a poor one only when a minute ([STALE_FIX_MILLIS])
 * has passed without an accurate one: the minute starts when they begin to move or we begin to
 * look, so a poor first fix can't fake a departure. When they stop, the last good fix is given at
 * once if it's recent; on foot it may be some seconds old, so the GPS then takes one accurate fix
 * of where they are, for at most [STILL_ACQUIRE_MILLIS], and goes off: nothing else comes until
 * they move. A change of activity is given at once, with the last good fix.
 */
class PositionProvider(
    private val gpsFixes: (UserActivity) -> Flow<LocationFix>,
    private val passiveFixes: () -> Flow<LocationFix>,
    private val oneShotFixes: () -> Flow<LocationFix>,
    private val activities: () -> Flow<UserActivity>,
    private val log: (String) -> Unit,
    // the clock of LocationFix.atMillis
    private val now: () -> Long = SystemClock::elapsedRealtime,
) {
    // shared by the groups' send loops, so a group that starts later is still right away
    @Volatile private var lastGoodFix: LocationFix? = null
    @Volatile private var lastActivity = UserActivity.Unknown
    private val answering = Mutex()
    // both guarded by answering
    private var lastAnswer: Position? = null
    private var answeredAt = Long.MIN_VALUE

    private fun remember(fix: LocationFix) {
        lastGoodFix = pickGoodFix(lastGoodFix, fix)
    }

    // a fix from before the send loop stopped may be somewhere else
    private fun recentFix() = lastGoodFix?.takeIf { now() - it.atMillis <= STALE_FIX_MILLIS }

    private fun lacksAccurateFix(movingSince: Long) =
        now() - movingSince > STALE_FIX_MILLIS && recentFix()?.isAccurate != true

    @OptIn(ExperimentalCoroutinesApi::class)
    fun positions(): Flow<Position> = flow {
        var previous: UserActivity? = null
        var movingSince = now()
        emitAll(
            activities().distinctUntilChanged().flatMapLatest { activity ->
                val resumedFromStill = previous == UserActivity.Still
                if (resumedFromStill) movingSince = now()
                previous = activity
                lastActivity = activity
                if (activity == UserActivity.Still) stillPositions()
                else movingPositions(activity, resumedFromStill, movingSince)
            }
        )
    }

    /**
     * Where we are, for somebody who asked: the last accurate fix if it's recent, or else one taken
     * now. Without an accurate one within [ANSWER_MILLIS], a still phone gives again the last fix
     * it had, unless the one it got is too far to be the same spot, and a moving one the best it
     * got. Null if there is none.
     */
    suspend fun answer(): Position? {
        val askedAt = now()
        return answering.withLock {
            // the groups are asked together, and one attempt answers all of them
            if (answeredAt >= askedAt) return@withLock lastAnswer
            takeAnswer().also {
                lastAnswer = it
                answeredAt = now()
            }
        }
    }

    private suspend fun takeAnswer(): Position? {
        val known = lastGoodFix
        recentFix()
            ?.takeIf { it.isAccurate }
            ?.let {
                return Position(it, isFresh = false, lastActivity, isRequested = true)
            }
        val oldest = now() - STALE_FIX_MILLIS
        var best: LocationFix? = null
        withTimeoutOrNull(ANSWER_MILLIS) {
            oneShotFixes()
                // Fused may begin with one it had from before
                .filter { it.atMillis >= oldest }
                .onEach { best = pickGoodFix(best, it) }
                .first { it.isAccurate }
        }
        val taken = best
        val isKnownBetter =
            lastActivity == UserActivity.Still &&
                known != null &&
                (taken == null || (!taken.isAccurate && taken.mayBeAt(known)))
        if (isKnownBetter) return Position(known, isFresh = false, lastActivity, isRequested = true)
        taken ?: return null
        remember(taken)
        return Position(taken, isFresh = true, lastActivity, isRequested = true)
    }

    private fun stillPositions(): Flow<Position> = channelFlow {
        val sent = recentFix()?.takeIf { it.isAccurate }
        sent?.let { send(Position(it, isFresh = false, UserActivity.Still)) }

        val fixes = gpsFixes(UserActivity.Still).onEach(::remember)
        val stopFix =
            withTimeoutOrNull(STILL_ACQUIRE_MILLIS) { fixes.first { it.isAccurate && it != sent } }
        if (stopFix != null) {
            send(Position(stopFix, isFresh = true, UserActivity.Still))
        } else if (sent == null) {
            // indoors an accurate one may never come, but the others need some position
            val best = recentFix() ?: fixes.first()
            send(Position(best, isFresh = false, UserActivity.Still))
        }

        // while still a worse fix is only worse, however old the good one is
        passiveFixes().collect { fix ->
            val known = lastGoodFix
            if (known == null || fix.isAccurate || fix.accuracyMeters <= known.accuracyMeters) {
                lastGoodFix = fix
            }
        }
    }

    private fun movingPositions(
        activity: UserActivity,
        resumedFromStill: Boolean,
        movingSince: Long,
    ): Flow<Position> = channelFlow {
        // however old, a still phone hadn't moved from it
        (if (resumedFromStill) lastGoodFix else recentFix())?.let {
            send(Position(it, isFresh = false, activity))
        }
        gpsFixes(activity)
            .filter { fix ->
                (fix.isAccurate || lacksAccurateFix(movingSince)).also { counts ->
                    if (!counts) log("gps fix dropped ${fix.forLog()}")
                }
            }
            .collect { fix ->
                lastGoodFix = fix
                send(Position(fix, isFresh = true, activity))
            }
    }
        // Fused gives a new request the fix we may have just sent
        .distinctUntilChangedBy { it.fix }
}
