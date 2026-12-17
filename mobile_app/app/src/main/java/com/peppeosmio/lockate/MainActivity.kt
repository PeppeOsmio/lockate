package com.peppeosmio.lockate

import android.Manifest
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.peppeosmio.lockate.android_service.AndroidSendLocationService
import com.peppeosmio.lockate.platform_service.ActivityService
import com.peppeosmio.lockate.platform_service.AppIconService
import com.peppeosmio.lockate.service.AppearanceService
import com.peppeosmio.lockate.service.PermissionsService
import com.peppeosmio.lockate.ui.screens.LockateApp
import org.koin.android.ext.android.inject

class MainActivity : ComponentActivity() {
    private val activityService: ActivityService by inject()
    private val permissionsService: PermissionsService by inject()
    private val appearanceService: AppearanceService by inject()
    private val appIconService: AppIconService by inject()

    // an invite link tapped outside the app, until the app has opened it
    private var pendingInviteLink by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // a link not opened yet survives a recreation, e.g. a rotation during the start-up screen
        pendingInviteLink =
            if (savedInstanceState == null) inviteLinkOf(intent)
            else savedInstanceState.getString(PENDING_INVITE_LINK)

        setContent {
            // nothing is drawn until the saved appearance is read, so the default never flashes
            val appearance by appearanceService.appearance.collectAsState(initial = null)
            val current = appearance ?: return@setContent
            val dark = current.themeMode.isDark(systemDark = isSystemInDarkTheme())
            // the bars' icons follow the theme chosen in the app, not the system's
            LaunchedEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle =
                        SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
                    navigationBarStyle = SystemBarStyle.auto(LIGHT_SCRIM, DARK_SCRIM) { dark },
                )
            }
            LockateApp(
                appearance = current,
                pendingInviteLink = pendingInviteLink,
                onInviteLinkHandled = { pendingInviteLink = null },
                startLocationService = start@{
                        // a foreground service must call startForeground, which a location service
                        // can't do without the permission: Android would kill the app. Sharing
                        // also needs physical activity, which the service checks too.
                        if (
                            permissionsService.isPermissionDenied(
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            ) ||
                                permissionsService.isPermissionDenied(
                                    Manifest.permission.ACTIVITY_RECOGNITION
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

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(PENDING_INVITE_LINK, pendingInviteLink)
    }

    private fun inviteLinkOf(intent: Intent): String? =
        if (intent.action == Intent.ACTION_VIEW) intent.dataString else null

    private companion object {
        const val PENDING_INVITE_LINK = "pending_invite_link"

        // the navigation bar scrims enableEdgeToEdge uses by default
        val LIGHT_SCRIM = Color.argb(0xe6, 0xFF, 0xFF, 0xFF)
        val DARK_SCRIM = Color.argb(0x80, 0x1b, 0x1b, 0x1b)
    }

    // the permission may have been granted in the system dialog or in the settings
    override fun onStop() {
        super.onStop()
        // a rotation stops the activity too, but the app is still on screen
        if (!isChangingConfigurations) appIconService.applyRequested()
    }

    override fun onResume() {
        super.onResume()
        activityService.onPermissionsChanged()
    }
}
