package com.peppeosmio.lockate

import android.Manifest
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.peppeosmio.lockate.android_service.AndroidSendLocationService
import com.peppeosmio.lockate.platform_service.ActivityService
import com.peppeosmio.lockate.service.PermissionsService
import com.peppeosmio.lockate.ui.screens.LockateApp
import org.koin.android.ext.android.inject

class MainActivity : ComponentActivity() {
    private val activityService: ActivityService by inject()
    private val permissionsService: PermissionsService by inject()

    // an invite link tapped outside the app, until the app has opened it
    private var pendingInviteLink by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) pendingInviteLink = inviteLinkOf(intent)

        setContent {
            LockateApp(
                pendingInviteLink = pendingInviteLink,
                onInviteLinkHandled = { pendingInviteLink = null },
                startLocationService = start@{
                        // a foreground service must call startForeground, which a location service
                        // can't do without the permission: Android would kill the app
                        if (
                            permissionsService.isPermissionDenied(
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            )
                        ) {
                            return@start
                        }
                        val intent =
                            Intent(applicationContext, AndroidSendLocationService::class.java)
                        intent.action = AndroidSendLocationService.ACTION_START
                        startForegroundService(intent)
                    },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        inviteLinkOf(intent)?.let { pendingInviteLink = it }
    }

    private fun inviteLinkOf(intent: Intent): String? =
        if (intent.action == Intent.ACTION_VIEW) intent.dataString else null

    // the permission may have been granted in the system dialog or in the settings
    override fun onResume() {
        super.onResume()
        activityService.onPermissionsChanged()
    }
}
