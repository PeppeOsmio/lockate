package com.peppeosmio.lockate.ui.screens.permissions

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.ui.composables.PreviewSurface
import com.peppeosmio.lockate.ui.composables.ThemePreviews
import com.peppeosmio.lockate.utils.LockatePermission
import com.peppeosmio.lockate.utils.preciseLocationPermissions
import org.koin.compose.viewmodel.koinViewModel

/**
 * What Lockate needs and why, one card each. With a [groupInternalId] the screen was opened to
 * share with that group: sharing turns on and the screen closes as soon as every permission sharing
 * needs is on.
 */
@Composable
fun PermissionsScreen(
    groupInternalId: Long?,
    navigateBack: () -> Unit,
    viewModel: PermissionsViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsState()

    LaunchedEffect(groupInternalId) { viewModel.start(groupInternalId) }
    LaunchedEffect(true) { viewModel.doneEvents.collect { navigateBack() } }
    val request = rememberPermissionRequest(viewModel)

    PermissionsContent(state = state, onRequest = request, onBack = navigateBack)
}

/**
 * Asks for a permission with the system dialog, or opens the app's page in the system settings once
 * the dialog was shown. The permissions are read again whenever the screen comes back to the front.
 */
@Composable
fun rememberPermissionRequest(viewModel: PermissionsViewModel): (LockatePermission) -> Unit {
    val context = LocalContext.current
    val activity = LocalActivity.current
    // back from the system settings, or from the system dialog
    LifecycleResumeEffect(viewModel) {
        viewModel.refresh()
        onPauseOrDispose {}
    }
    // whether the user had refused location all the time once, when it was last asked
    var refusedBefore by rememberSaveable { mutableStateOf(false) }
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            results ->
            val allTheTime = Manifest.permission.ACCESS_BACKGROUND_LOCATION
            if (
                results[allTheTime] == false &&
                    activity?.shouldShowRequestPermissionRationale(allTheTime) == false
            ) {
                viewModel.onAsked(LockatePermission.Location)
                // no refusal before nor now: Android ignored the request and showed nothing
                if (!refusedBefore) openAppSettings(context)
            }
            viewModel.refresh()
        }
    return { permission ->
        val state = viewModel.state.value
        if (permission == LockatePermission.UnrestrictedBattery) {
            requestUnrestrictedBattery(context)
        } else if (permission in state.asked) {
            openAppSettings(context)
        } else if (permission == LockatePermission.Location && state.preciseLocation) {
            // the system page is worth opening again until Android stops doing it: see the launcher
            val allTheTime = Manifest.permission.ACCESS_BACKGROUND_LOCATION
            refusedBefore = activity?.shouldShowRequestPermissionRationale(allTheTime) == true
            launcher.launch(arrayOf(allTheTime))
        } else {
            viewModel.onAsked(permission)
            val manifestPermissions =
                if (permission == LockatePermission.Location) preciseLocationPermissions
                else permission.manifestPermissions
            launcher.launch(manifestPermissions.toTypedArray())
        }
    }
}

private fun openAppSettings(context: Context) {
    context.startActivity(
        Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null),
        )
    )
}

// Google Play allows this dialog to few apps, but Lockate isn't released there
@SuppressLint("BatteryLife")
private fun requestUnrestrictedBattery(context: Context) {
    try {
        context.startActivity(
            Intent(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.fromParts("package", context.packageName, null),
            )
        )
    } catch (_: ActivityNotFoundException) {
        // Android doesn't promise that every phone has this dialog
        openAppSettings(context)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PermissionsContent(
    state: PermissionsState,
    onRequest: (LockatePermission) -> Unit,
    onBack: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.common_back),
                        )
                    }
                },
            )
        }
    ) { padding ->
        Column(
            modifier =
                Modifier.fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp)
        ) {
            PermissionsIntro()
            PermissionCards(state, onRequest, Modifier.padding(top = 16.dp))
        }
    }
}

/** The title and why Lockate asks, above [PermissionCards] */
@Composable
fun PermissionsIntro(modifier: Modifier = Modifier) {
    Column(modifier = modifier.padding(horizontal = 8.dp)) {
        Text(
            stringResource(R.string.settings_permissions),
            style = MaterialTheme.typography.headlineMedium,
        )
        Text(
            stringResource(R.string.settings_permissions_intro),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 12.dp),
        )
    }
}

/** A card for each permission Lockate asks for; the next one still off is highlighted */
@Composable
fun PermissionCards(
    state: PermissionsState,
    onRequest: (LockatePermission) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (permission in LockatePermission.asked) {
            PermissionCard(
                permission = permission,
                granted = state.granted[permission] == true,
                highlighted = state.next == permission,
                description = permission.description(state),
                // the system shows location all the time only in its settings
                opensSettings =
                    permission in state.asked ||
                        (permission == LockatePermission.Location && state.preciseLocation),
                onRequest = { onRequest(permission) },
            )
        }
    }
}

@Composable
private fun PermissionCard(
    permission: LockatePermission,
    granted: Boolean,
    highlighted: Boolean,
    description: AnnotatedString,
    opensSettings: Boolean,
    onRequest: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.large,
        color = scheme.surfaceContainerLow,
        border = if (highlighted) BorderStroke(1.5.dp, scheme.primary) else null,
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Box(
                    modifier =
                        Modifier.size(40.dp).clip(CircleShape).background(scheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        permission.icon(),
                        contentDescription = null,
                        tint = scheme.onPrimaryContainer,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.size(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(permission.title(), style = MaterialTheme.typography.titleMedium)
                    Text(
                        description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                if (granted) {
                    Row(
                        modifier = Modifier.padding(start = 8.dp, top = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Filled.Check,
                            contentDescription = null,
                            tint = scheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.size(4.dp))
                        Text(
                            stringResource(R.string.settings_permissions_on),
                            style = MaterialTheme.typography.labelLarge,
                            color = scheme.primary,
                        )
                    }
                }
            }
            if (!granted) {
                val label =
                    stringResource(
                        if (opensSettings) R.string.settings_permissions_open_settings
                        else R.string.settings_permissions_allow
                    )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    if (highlighted) {
                        Button(onClick = onRequest) { Text(label) }
                    } else {
                        FilledTonalButton(onClick = onRequest) { Text(label) }
                    }
                }
            }
        }
    }
}

@Composable
private fun LockatePermission.title(): String =
    stringResource(
        when (this) {
            LockatePermission.Location -> R.string.settings_permission_location
            LockatePermission.Notifications -> R.string.settings_permission_notifications
            LockatePermission.PhysicalActivity -> R.string.settings_permission_activity
            LockatePermission.UnrestrictedBattery -> R.string.settings_permission_battery
        }
    )

@Composable
private fun LockatePermission.description(state: PermissionsState): AnnotatedString =
    when (this) {
        LockatePermission.Location -> locationDescription(state)
        LockatePermission.Notifications ->
            AnnotatedString(stringResource(R.string.settings_permission_notifications_description))
        LockatePermission.PhysicalActivity ->
            AnnotatedString(stringResource(R.string.settings_permission_activity_description))
        LockatePermission.UnrestrictedBattery ->
            AnnotatedString(stringResource(R.string.settings_permission_battery_description))
    }

/** What location is for and, once a dialog can't grant it, what to pick in the system settings */
@Composable
private fun locationDescription(state: PermissionsState): AnnotatedString {
    val asked = LockatePermission.Location in state.asked
    val allTheTime = stringResource(R.string.settings_permission_location_option)
    val precise = stringResource(R.string.settings_permission_location_precise_option)
    val text =
        when {
            state.granted[LockatePermission.Location] == true ||
                (!asked && !state.preciseLocation) ->
                stringResource(R.string.settings_permission_location_description)
            !asked -> stringResource(R.string.settings_permission_location_pick, allTheTime)
            state.onlyApproximateLocation ->
                stringResource(
                    R.string.settings_permission_location_find_precise,
                    allTheTime,
                    precise,
                )
            else -> stringResource(R.string.settings_permission_location_find, allTheTime)
        }
    return buildAnnotatedString {
        append(text)
        for (option in listOf(allTheTime, precise)) {
            val start = text.indexOf(option)
            if (start >= 0) {
                addStyle(SpanStyle(fontWeight = FontWeight.Bold), start, start + option.length)
            }
        }
    }
}

@Composable
private fun LockatePermission.icon(): Painter =
    when (this) {
        LockatePermission.Location -> rememberVectorPainter(Icons.Outlined.LocationOn)
        LockatePermission.Notifications -> rememberVectorPainter(Icons.Outlined.Notifications)
        LockatePermission.PhysicalActivity ->
            painterResource(R.drawable.baseline_directions_walk_24)
        LockatePermission.UnrestrictedBattery ->
            painterResource(R.drawable.baseline_battery_full_24)
    }

@ThemePreviews
@Composable
private fun PermissionsPreview() {
    PreviewSurface {
        PermissionsContent(
            state =
                PermissionsState(
                    granted =
                        mapOf(
                            LockatePermission.Location to false,
                            LockatePermission.Notifications to true,
                            LockatePermission.PhysicalActivity to false,
                            LockatePermission.UnrestrictedBattery to false,
                        ),
                    preciseLocation = true,
                ),
            onRequest = {},
            onBack = {},
        )
    }
}
