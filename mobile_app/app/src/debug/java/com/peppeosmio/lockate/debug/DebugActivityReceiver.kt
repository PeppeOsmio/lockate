package com.peppeosmio.lockate.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import com.google.android.gms.common.internal.safeparcel.SafeParcelableSerializer
import com.google.android.gms.location.ActivityTransition
import com.google.android.gms.location.ActivityTransitionEvent
import com.google.android.gms.location.ActivityTransitionResult
import com.google.android.gms.location.DetectedActivity
import com.peppeosmio.lockate.platform_service.ActivityService

/**
 * Sends [ActivityService] the transition Activity Recognition would, which emulators never do: `adb
 * shell am broadcast -a com.peppeosmio.lockate.DEBUG_ACTIVITY --es activity ON_FOOT -p <package>`.
 * With `--es transition EXIT` the activity ends instead of starting.
 */
class DebugActivityReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val type =
            when (val name = intent.getStringExtra("activity")) {
                "STILL" -> DetectedActivity.STILL
                "ON_FOOT" -> DetectedActivity.WALKING
                "ON_BICYCLE" -> DetectedActivity.ON_BICYCLE
                "IN_VEHICLE" -> DetectedActivity.IN_VEHICLE
                else -> {
                    resultData = "unknown activity $name"
                    return
                }
            }
        val transition =
            if (intent.getStringExtra("transition") == "EXIT")
                ActivityTransition.ACTIVITY_TRANSITION_EXIT
            else ActivityTransition.ACTIVITY_TRANSITION_ENTER
        val result =
            ActivityTransitionResult(
                listOf(
                    ActivityTransitionEvent(type, transition, SystemClock.elapsedRealtimeNanos())
                )
            )
        val transitions = Intent(ActivityService.ACTION_TRANSITIONS).setPackage(context.packageName)
        SafeParcelableSerializer.serializeToIntentExtra(result, transitions, RESULT_EXTRA)
        check(ActivityTransitionResult.hasResult(transitions)) { "Play Services renamed its extra" }
        context.sendBroadcast(transitions)
    }

    private companion object {
        const val RESULT_EXTRA =
            "com.google.android.location.internal.EXTRA_ACTIVITY_TRANSITION_RESULT"
    }
}
