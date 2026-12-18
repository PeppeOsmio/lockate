package com.peppeosmio.lockate.ui.screens.permissions

import android.content.Intent
import android.net.Uri
import android.provider.Settings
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
    // back from the system settings, or from the system dialog
    LifecycleResumeEffect(viewModel) {
        viewModel.refresh()
        onPauseOrDispose {}
    }
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            viewModel.refresh()
        }
    return { permission ->
        if (permission in viewModel.state.value.asked) {
            context.startActivity(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", context.packageName, null),
                )
            )
        } else {
            viewModel.onAsked(permission)
            launcher.launch(permission.manifestPermissions.toTypedArray())
        }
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
        val precise = state.granted[LockatePermission.PreciseLocation] == true
        for (permission in LockatePermission.asked) {
            PermissionCard(
                permission = permission,
                granted = state.granted[permission] == true,
                highlighted = state.next == permission,
                // Android asks for location all the time only once precise location is on
                canRequest = permission != LockatePermission.LocationAllTheTime || precise,
                asked = permission in state.asked,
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
    canRequest: Boolean,
    asked: Boolean,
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
                        permission.description(),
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
            if (!granted && canRequest) {
                // the system shows location all the time only in its settings
                val label =
                    stringResource(
                        if (asked || permission == LockatePermission.LocationAllTheTime)
                            R.string.settings_permissions_open_settings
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
            LockatePermission.PreciseLocation -> R.string.settings_permission_precise
            LockatePermission.LocationAllTheTime -> R.string.settings_permission_always
            LockatePermission.Notifications -> R.string.settings_permission_notifications
            LockatePermission.PhysicalActivity -> R.string.settings_permission_activity
        }
    )

@Composable
private fun LockatePermission.description(): AnnotatedString =
    when (this) {
        LockatePermission.PreciseLocation ->
            AnnotatedString(stringResource(R.string.settings_permission_precise_description))
        LockatePermission.LocationAllTheTime -> {
            val option = stringResource(R.string.settings_permission_always_option)
            val text = stringResource(R.string.settings_permission_always_description, option)
            buildAnnotatedString {
                append(text)
                val start = text.indexOf(option)
                if (start >= 0) {
                    addStyle(SpanStyle(fontWeight = FontWeight.Bold), start, start + option.length)
                }
            }
        }
        LockatePermission.Notifications ->
            AnnotatedString(stringResource(R.string.settings_permission_notifications_description))
        LockatePermission.PhysicalActivity ->
            AnnotatedString(stringResource(R.string.settings_permission_activity_description))
    }

@Composable
private fun LockatePermission.icon(): Painter =
    when (this) {
        LockatePermission.PreciseLocation -> rememberVectorPainter(Icons.Outlined.LocationOn)
        LockatePermission.LocationAllTheTime -> painterResource(R.drawable.outline_schedule_24)
        LockatePermission.Notifications -> rememberVectorPainter(Icons.Outlined.Notifications)
        LockatePermission.PhysicalActivity ->
            painterResource(R.drawable.baseline_directions_walk_24)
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
                            LockatePermission.PreciseLocation to true,
                            LockatePermission.LocationAllTheTime to false,
                            LockatePermission.Notifications to false,
                            LockatePermission.PhysicalActivity to true,
                        )
                ),
            onRequest = {},
            onBack = {},
        )
    }
}
