package com.peppeosmio.lockate.service.location

import com.peppeosmio.lockate.domain.LocationFix
import com.peppeosmio.lockate.domain.UserActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.launch

internal const val GOOD_ACCURACY_METERS = 30f
internal const val STALE_FIX_MILLIS = 60_000L
// see docs/architecture/sending.md for why 10 minutes
const val STILL_FIX_INTERVAL_MILLIS = 10 * 60_000L
internal const val WARM_UP_MILLIS = 20_000L
internal const val STILL_ACQUIRE_MILLIS = 20_000L
// see docs/architecture/sending.md: a car or a bike sets off fast after a stop
internal const val VEHICLE_MAX_FIX_INTERVAL_MILLIS = 30_000L

private val LocationFix.isAccurate
    get() = accuracyMeters <= GOOD_ACCURACY_METERS

/** The fix to send while still: the newest accurate one, or the best of the last minute */
internal fun pickGoodFix(current: LocationFix?, candidate: LocationFix): LocationFix =
    when {
        current == null -> candidate
        candidate.isAccurate -> candidate
        candidate.atMillis - current.atMillis > STALE_FIX_MILLIS -> candidate
        candidate.accuracyMeters <= current.accuracyMeters -> candidate
        else -> current
    }

/** [isFresh] is false when [fix] is the remembered one and not a new GPS fix */
data class Position(val fix: LocationFix, val isFresh: Boolean, val activity: UserActivity)

/**
 * The positions to send. While the user is still the 2 s GPS requests are released, the last good
 * fix is sent at once and then again on every fix of [stillFixes], a high-accuracy request every
 * [STILL_FIX_INTERVAL_MILLIS] that also wakes the phone in Doze; without a recent accurate fix the
 * GPS stays on until one arrives, or for at most [STILL_ACQUIRE_MILLIS] if any fix came, since
 * indoors an accurate one may never come. When the user moves again the GPS is back, and the last
 * good fix is held until an accurate one arrives (at most [WARM_UP_MILLIS]). A change of activity
 * is sent at once, with the last good fix if the GPS hasn't answered yet; between two different
 * moving activities, even with Unknown in between, [freshFix] also asks the GPS for a new fix,
 * since its interval follows the speed and may be a minute long; in a car or on a bike it is at
 * most [VEHICLE_MAX_FIX_INTERVAL_MILLIS]. Every group's send loop collects [positions], and they
 * all share one [stillFixes] request, which runs only while one of them is still.
 */
class PositionProvider(
    private val gpsFixes: (maxIntervalMillis: Long?) -> Flow<LocationFix>,
    stillFixes: () -> Flow<LocationFix>,
    private val passiveFixes: () -> Flow<LocationFix>,
    private val activities: () -> Flow<UserActivity>,
    private val freshFix: () -> Unit,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val sharedStillFixes =
        stillFixes().shareIn(scope, SharingStarted.WhileSubscribed(), replay = 0)

    // shared by the groups' send loops, so a group that starts later is still right away
    @Volatile private var lastGoodFix: LocationFix? = null

    private fun remember(fix: LocationFix) {
        lastGoodFix = pickGoodFix(lastGoodFix, fix)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun positions(): Flow<Position> = flow {
        var previous: UserActivity? = null
        // a change arrives as the exit of one activity, as Unknown, then the enter of the next
        var lastKnown: UserActivity? = null
        emitAll(
            activities().distinctUntilChanged().flatMapLatest { activity ->
                val resumedFromStill = previous == UserActivity.Still
                if (activity != UserActivity.Unknown) {
                    // moving at another pace: the request may be a minute apart
                    if (
                        lastKnown != null &&
                            lastKnown != UserActivity.Still &&
                            activity != UserActivity.Still &&
                            activity != lastKnown
                    ) {
                        freshFix()
                    }
                    lastKnown = activity
                }
                previous = activity
                if (activity == UserActivity.Still) stillPositions()
                else
                    movingPositions(
                        activity,
                        resumedFromStill,
                    )
            }
        )
    }

    // a fix from before the send loop stopped may be somewhere else
    private fun hasRecentAccurateFix() =
        lastGoodFix?.let { it.isAccurate && now() - it.atMillis <= STALE_FIX_MILLIS } == true

    private fun stillPositions(): Flow<Position> = flow {
        if (!hasRecentAccurateFix()) {
            val giveUpAt = now() + STILL_ACQUIRE_MILLIS
            emitAll(
                gpsFixes(null).transformWhile { fix ->
                    remember(fix)
                    emit(Position(fix, isFresh = true, UserActivity.Still))
                    !fix.isAccurate && now() < giveUpAt
                }
            )
        }
        emitAll(
            channelFlow {
                launch { passiveFixes().collect { remember(it) } }
                send(Position(lastGoodFix!!, isFresh = false, UserActivity.Still))
                sharedStillFixes.collect { fix ->
                    remember(fix)
                    val good = lastGoodFix!!
                    send(Position(good, isFresh = good == fix, UserActivity.Still))
                }
            }
        )
    }

    private fun movingPositions(activity: UserActivity, resumedFromStill: Boolean): Flow<Position> =
        channelFlow {
            val warmUpEnd = now() + WARM_UP_MILLIS
            // captured now: after a long stillness the first inaccurate fix replaces the stale one
            var held = if (resumedFromStill) lastGoodFix else null
            (held ?: lastGoodFix?.takeIf { now() - it.atMillis <= STALE_FIX_MILLIS })?.let {
                send(Position(it, isFresh = false, activity))
            }
            val maxIntervalMillis =
                when (activity) {
                    UserActivity.InVehicle,
                    UserActivity.OnBicycle -> VEHICLE_MAX_FIX_INTERVAL_MILLIS
                    else -> null
                }
            gpsFixes(maxIntervalMillis).collect { fix ->
                remember(fix)
                if (fix.isAccurate || now() >= warmUpEnd) held = null
                send(
                    held?.let { Position(it, isFresh = false, activity) }
                        ?: Position(fix, isFresh = true, activity)
                )
            }
        }
}
