package com.peppeosmio.lockate.platform_service

import android.Manifest
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.google.android.gms.location.ActivityRecognition
import com.google.android.gms.location.ActivityRecognitionResult
import com.google.android.gms.location.ActivityTransition
import com.google.android.gms.location.ActivityTransitionRequest
import com.google.android.gms.location.ActivityTransitionResult
import com.google.android.gms.location.DetectedActivity
import com.peppeosmio.lockate.domain.UserActivity
import com.peppeosmio.lockate.service.PermissionsService
import com.peppeosmio.lockate.utils.SendLoopLog
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow

internal fun userActivityOf(detectedActivityType: Int): UserActivity =
    when (detectedActivityType) {
        DetectedActivity.STILL -> UserActivity.Still
        DetectedActivity.WALKING,
        DetectedActivity.RUNNING,
        DetectedActivity.ON_FOOT -> UserActivity.OnFoot
        DetectedActivity.ON_BICYCLE -> UserActivity.OnBicycle
        DetectedActivity.IN_VEHICLE -> UserActivity.InVehicle
        else -> UserActivity.Unknown
    }

private const val TRANSITION_WAKE_LOCK_MILLIS = 30_000L

/**
 * The user's activity from the Activity Recognition transitions. They only report changes, so a
 * phone that is still when the updates start would get none until it moves: until a transition
 * comes, Activity Recognition is also asked for its current guess. Stays [UserActivity.Unknown]
 * without the activity recognition permission, so callers behave as if the user were moving.
 */
class ActivityService(
    private val context: Context,
    private val permissionsService: PermissionsService,
    private val sendLoopLog: SendLoopLog,
    private val now: () -> Long = SystemClock::elapsedRealtime,
) {
    private val activity = MutableStateFlow(UserActivity.Unknown)

    // The collectors of getActivityUpdates. A plain Int is enough: only the synchronized
    // onCollectorAdded, onCollectorRemoved and onPermissionsChanged use it.
    private var activeCollectors = 0
    private var receiver: BroadcastReceiver? = null
    private var sampling = false
    private var samplingSince = 0L

    // The CPU may sleep as soon as onReceive returns, before the send loops take the new activity
    // and their own lock for the post, or before the GPS finds where we stopped (at most 20 s),
    // and nothing would wake it again. Nothing knows when they did, so it times out. Taken only
    // when the activity
    // changes: nothing else wakes the send loops.
    private val transitionWakeLock =
        context
            .getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "lockate:activity-transition")
            .apply { setReferenceCounted(false) }

    private val pendingIntent by lazy { broadcast(TRANSITIONS_REQUEST_CODE) }
    private val samplesPendingIntent by lazy { broadcast(SAMPLES_REQUEST_CODE) }

    // FLAG_MUTABLE: Play Services adds the result to the intent
    private fun broadcast(requestCode: Int) =
        PendingIntent.getBroadcast(
            context,
            requestCode,
            Intent(ACTION_TRANSITIONS).setPackage(context.packageName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )

    fun getActivityUpdates(): Flow<UserActivity> = flow {
        onCollectorAdded()
        try {
            emitAll(activity)
        } finally {
            onCollectorRemoved()
        }
    }

    @Synchronized
    private fun onCollectorAdded() {
        if (activeCollectors == 0) {
            startActivityUpdates()
        }
        activeCollectors++
    }

    @Synchronized
    private fun onCollectorRemoved() {
        activeCollectors--
        if (activeCollectors == 0) {
            stopActivityUpdates()
        }
    }

    /** Starts the updates that the missing permission didn't allow when the collectors came */
    @Synchronized
    fun onPermissionsChanged() {
        if (activeCollectors > 0) startActivityUpdates()
    }

    @Synchronized
    private fun startActivityUpdates() {
        if (receiver != null) return
        if (permissionsService.isPermissionDenied(Manifest.permission.ACTIVITY_RECOGNITION)) {
            sendLoopLog.log("activity updates not started: permission denied")
            return
        }
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    intent?.let { receive(it) }
                }
            }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(ACTION_TRANSITIONS),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        this.receiver = receiver
        val transitions = TRACKED_ACTIVITIES.flatMap { type ->
            listOf(
                    ActivityTransition.ACTIVITY_TRANSITION_ENTER,
                    ActivityTransition.ACTIVITY_TRANSITION_EXIT,
                )
                .map {
                    ActivityTransition.Builder()
                        .setActivityType(type)
                        .setActivityTransition(it)
                        .build()
                }
        }
        try {
            ActivityRecognition.getClient(context)
                .requestActivityTransitionUpdates(
                    ActivityTransitionRequest(transitions),
                    pendingIntent,
                )
                .addOnSuccessListener { sendLoopLog.log("activity updates registered") }
                .addOnFailureListener { e ->
                    sendLoopLog.log("activity updates failed ${e::class.simpleName}: ${e.message}")
                }
            ActivityRecognition.getClient(context)
                .requestActivityUpdates(SAMPLE_INTERVAL_MILLIS, samplesPendingIntent)
                .addOnFailureListener { e ->
                    sendLoopLog.log("activity samples failed ${e::class.simpleName}: ${e.message}")
                }
            sampling = true
            samplingSince = now()
        } catch (e: SecurityException) {
            e.printStackTrace()
        }
    }

    @Synchronized
    private fun receive(intent: Intent) {
        val transitions = ActivityTransitionResult.extractResult(intent)
        val sample = ActivityRecognitionResult.extractResult(intent)
        if (transitions == null && sample == null) return
        val before = activity.value
        transitions?.transitionEvents?.forEach { event ->
            val eventActivity = userActivityOf(event.activityType)
            sendLoopLog.log(
                "activity transition type=${event.activityType} transition=${event.transitionType}"
            )
            when (event.transitionType) {
                ActivityTransition.ACTIVITY_TRANSITION_ENTER -> activity.value = eventActivity
                ActivityTransition.ACTIVITY_TRANSITION_EXIT ->
                    activity.compareAndSet(eventActivity, UserActivity.Unknown)
            }
        }
        sample?.mostProbableActivity?.let { guess ->
            sendLoopLog.log("activity sample type=${guess.type} confidence=${guess.confidence}")
            if (!sampling) return@let
            val guessed = userActivityOf(guess.type)
            if (guessed != UserActivity.Unknown && guess.confidence >= minConfidence(guessed))
                activity.compareAndSet(UserActivity.Unknown, guessed)
        }
        if (activity.value != before) transitionWakeLock.acquire(TRANSITION_WAKE_LOCK_MILLIS)
        if (
            transitions != null ||
                activity.value != UserActivity.Unknown ||
                now() - samplingSince >= MAX_SAMPLING_MILLIS
        )
            stopSampling()
    }

    // a wrong still turns the GPS off while moving, a wrong moving only costs battery as Unknown
    private fun minConfidence(guessed: UserActivity) =
        if (guessed == UserActivity.Still) STILL_MIN_CONFIDENCE else MOVING_MIN_CONFIDENCE

    private fun stopSampling() {
        if (!sampling) return
        sampling = false
        try {
            ActivityRecognition.getClient(context).removeActivityUpdates(samplesPendingIntent)
        } catch (e: SecurityException) {
            e.printStackTrace()
        }
    }

    @Synchronized
    private fun stopActivityUpdates() {
        stopSampling()
        receiver?.let {
            try {
                ActivityRecognition.getClient(context)
                    .removeActivityTransitionUpdates(pendingIntent)
            } catch (e: SecurityException) {
                e.printStackTrace()
            }
            context.unregisterReceiver(it)
        }
        receiver = null
        activity.value = UserActivity.Unknown
    }

    companion object {
        // samples come with the same action, so one receiver takes both
        internal const val ACTION_TRANSITIONS = "com.peppeosmio.lockate.ACTIVITY_TRANSITIONS"
        private const val TRANSITIONS_REQUEST_CODE = 0
        private const val SAMPLES_REQUEST_CODE = 1
        private const val SAMPLE_INTERVAL_MILLIS = 10_000L
        private const val MAX_SAMPLING_MILLIS = 5 * 60_000L
        private const val STILL_MIN_CONFIDENCE = 75
        // at 50 or less another activity may be as likely
        private const val MOVING_MIN_CONFIDENCE = 51
        private val TRACKED_ACTIVITIES =
            listOf(
                DetectedActivity.STILL,
                DetectedActivity.WALKING,
                DetectedActivity.RUNNING,
                DetectedActivity.ON_BICYCLE,
                DetectedActivity.IN_VEHICLE,
            )
    }
}
