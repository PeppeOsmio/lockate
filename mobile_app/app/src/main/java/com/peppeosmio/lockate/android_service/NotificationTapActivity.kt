package com.peppeosmio.lockate.android_service

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import com.peppeosmio.lockate.MainActivity
import com.peppeosmio.lockate.service.geofence.NotificationTaps
import com.peppeosmio.lockate.service.geofence.NotificationTarget
import org.koin.android.ext.android.inject

/**
 * Opened by a tapped place notification: hands its target to the app and opens it. It is not
 * exported, so only the app's own notifications can ask the map to show a group, and the exported
 * [MainActivity] reads no extras. It runs in a task of its own, kept out of Recents: in the app's
 * task its intent could become the task's first, which a later tap would only bring to the front,
 * and which Recents would replay.
 */
class NotificationTapActivity : Activity() {
    private val notificationTaps: NotificationTaps by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val groupInternalId = intent.getLongExtra(EXTRA_GROUP_INTERNAL_ID, -1)
        if (groupInternalId != -1L) {
            notificationTaps.tapped(
                NotificationTarget(groupInternalId, intent.getStringExtra(EXTRA_MEMBER_ID))
            )
        }
        // into the app's task; the map already open there gets the tap without a second copy
        startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
        )
        finish()
    }

    companion object {
        private const val EXTRA_GROUP_INTERNAL_ID = "groupInternalId"
        private const val EXTRA_MEMBER_ID = "memberId"

        /**
         * Opens the app on [target]. [identifier] tells the intents of different notifications
         * apart, which their extras don't do for a PendingIntent.
         */
        fun intent(context: Context, target: NotificationTarget, identifier: String): Intent =
            Intent(context, NotificationTapActivity::class.java)
                .setIdentifier(identifier)
                .putExtra(EXTRA_GROUP_INTERNAL_ID, target.groupInternalId)
                .putExtra(EXTRA_MEMBER_ID, target.memberId)
    }
}
