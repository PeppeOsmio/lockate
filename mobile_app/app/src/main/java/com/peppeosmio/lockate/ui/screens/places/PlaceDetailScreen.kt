package com.peppeosmio.lockate.ui.screens.places

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.material3.rememberStandardBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.domain.Coordinates
import com.peppeosmio.lockate.domain.UserActivity
import com.peppeosmio.lockate.domain.anonymous_group.AGMember
import com.peppeosmio.lockate.domain.anonymous_group.Place
import com.peppeosmio.lockate.ui.composables.CheckSwitch
import com.peppeosmio.lockate.ui.composables.CollapsibleSheetScaffold
import com.peppeosmio.lockate.ui.composables.FloatingTopBar
import com.peppeosmio.lockate.ui.composables.MemberRow
import com.peppeosmio.lockate.ui.composables.SHEET_DRAG_HANDLE_HEIGHT
import com.peppeosmio.lockate.ui.screens.anonymous_group_details.LastSeenFreshness
import com.peppeosmio.lockate.ui.screens.anonymous_group_details.MemberMarker
import com.peppeosmio.lockate.ui.screens.anonymous_group_details.MyMarker
import com.peppeosmio.lockate.ui.screens.anonymous_group_details.PlaceOverlay
import com.peppeosmio.lockate.ui.screens.anonymous_group_details.PlaceStyle
import com.peppeosmio.lockate.ui.screens.anonymous_group_details.dotColor
import com.peppeosmio.lockate.ui.screens.map.memberFreshness
import com.peppeosmio.lockate.ui.screens.map.memberStatus
import com.peppeosmio.lockate.ui.screens.map.occupiedPlaces
import com.peppeosmio.lockate.ui.screens.map.resolveMapStyleUrl
import com.peppeosmio.lockate.ui.screens.map.youFirst
import com.peppeosmio.lockate.ui.screens.map.zoomToFitPlace
import com.peppeosmio.lockate.ui.theme.LocalMemberColorSlots
import com.peppeosmio.lockate.ui.theme.LockateTheme
import com.peppeosmio.lockate.ui.theme.rememberMemberColorSlots
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlinx.coroutines.delay
import org.koin.compose.viewmodel.koinViewModel
import org.maplibre.compose.camera.CameraPosition
import org.maplibre.compose.map.MapState
import org.maplibre.compose.map.MaplibreMap
import org.maplibre.compose.map.rememberMapState
import org.maplibre.compose.material3.AttributionLinks
import org.maplibre.compose.material3.ExpandingAttributionButton
import org.maplibre.compose.style.BaseStyle
import org.maplibre.compose.util.toDpPadding

// the map left above the open details, status bar included
private val MAP_VISIBLE_HEIGHT = 312.dp
// on a short screen (landscape, split screen) the open details still take this share of it
private const val MIN_OPEN_SHEET_FRACTION = 0.5f
// the place's diameter takes this share of the map's width
private const val PLACE_WIDTH_FRACTION = 0.38

/** A place: where it is, who is in it now, its notifications; editing and deleting start here */
@OptIn(ExperimentalTime::class, ExperimentalMaterial3Api::class)
@Composable
fun PlaceDetailScreen(
    anonymousGroupInternalId: Long,
    placeId: String,
    navigateBack: () -> Unit,
    navigateToEditor: () -> Unit,
    navigateToMember: (memberId: String) -> Unit,
    viewModel: PlacesViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsState()
    CompositionLocalProvider(
        LocalMemberColorSlots provides rememberMemberColorSlots(state.members)
    ) {
        val snackbarHostState = remember { SnackbarHostState() }
        val scaffoldState =
            rememberBottomSheetScaffoldState(
                // open, so the details show from the start; it can go down to the handle
                bottomSheetState =
                    rememberStandardBottomSheetState(
                        initialValue = SheetValue.Expanded,
                        skipHiddenState = true,
                    ),
                snackbarHostState = snackbarHostState,
            )
        val screenHeight = LocalConfiguration.current.screenHeightDp.dp
        // the whole open sheet, its drag handle included
        val openSheetHeight =
            maxOf(screenHeight - MAP_VISIBLE_HEIGHT, screenHeight * MIN_OPEN_SHEET_FRACTION)
        val context = LocalContext.current
        var showDeleteDialog by remember { mutableStateOf(false) }

        LaunchedEffect(anonymousGroupInternalId) { viewModel.load(anonymousGroupInternalId) }
        LaunchedEffect(Unit) {
            viewModel.snackbarEvents.collect {
                snackbarHostState.showSnackbar(it.text.resolve(context))
            }
        }

        val place = state.places.firstOrNull { it.id == placeId }
        // deleted here or by someone else: there is nothing left to show. Going back is dropped
        // while
        // another screen (the editor) is on top, so this waits for the page to be on top again
        val isGone = !state.isLoading && place == null
        val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
        val isOnTop = lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
        LaunchedEffect(isGone, isOnTop) { if (isGone && isOnTop) navigateBack() }

        val now by
            produceState(Clock.System.now()) {
                while (true) {
                    value = Clock.System.now()
                    delay(30.seconds)
                }
            }

        if (place == null) {
            Box(Modifier.fillMaxSize()) {
                CircularProgressIndicator(Modifier.align(Alignment.Center))
            }
            return@CompositionLocalProvider
        }
        val inside =
            youFirst(occupiedPlaces(state.places, state.members)[place].orEmpty(), state.myMemberId)
        CollapsibleSheetScaffold(
            scaffoldState = scaffoldState,
            sheetMaxHeight = openSheetHeight - SHEET_DRAG_HANDLE_HEIGHT,
            sheetContent = {
                Details(
                    place = place,
                    inside = inside,
                    state = state,
                    now = now,
                    onMutedChange = { viewModel.setTargetMuted(place.id, it) },
                    onMember = navigateToMember,
                    onDelete = { showDeleteDialog = true },
                )
            },
        ) { sheetPeekHeight ->
            Box(Modifier.fillMaxSize()) {
                PlaceMap(
                    place = place,
                    inside = inside,
                    state = state,
                    openSheetHeight = openSheetHeight,
                    sheetPeekHeight = sheetPeekHeight,
                    onTapMember = navigateToMember,
                )
                FloatingTopBar(
                    title = place.name,
                    navigation = {
                        IconButton(onClick = navigateBack) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.common_back),
                            )
                        }
                    },
                    modifier =
                        Modifier.statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
                    actions = {
                        IconButton(onClick = navigateToEditor) {
                            Icon(
                                Icons.Default.Edit,
                                contentDescription =
                                    stringResource(R.string.places_edit_named, place.name),
                            )
                        }
                    },
                )
            }
        }
        if (showDeleteDialog) {
            DeleteDialog(
                placeName = place.name,
                groupName = state.groupName,
                onConfirm = {
                    showDeleteDialog = false
                    viewModel.deletePlace(place.id)
                },
                onDismiss = { showDeleteDialog = false },
            )
        }
    }
}

@OptIn(ExperimentalTime::class)
@Composable
private fun PlaceMap(
    place: Place,
    inside: List<AGMember>,
    state: PlacesScreenState,
    openSheetHeight: Dp,
    sheetPeekHeight: Dp,
    onTapMember: (memberId: String) -> Unit,
) {
    val density = LocalDensity.current
    val screenWidthDp = LocalConfiguration.current.screenWidthDp.toDouble()
    val statusBarTop = with(density) { WindowInsets.statusBars.getTop(this).toDp() }
    val mapState =
        rememberMapState(
            baseStyle =
                BaseStyle.Uri(
                    resolveMapStyleUrl(
                        LockateTheme.isDark,
                        state.mapStyleUrls.light,
                        state.mapStyleUrls.dark,
                    )
                ),
            initialCameraPosition =
                CameraPosition(
                    center = place.center.toMapLibreComposePosition(),
                    zoom =
                        zoomToFitPlace(
                            place.center.latitude,
                            place.radiusMeters,
                            screenWidthDp,
                            PLACE_WIDTH_FRACTION,
                        ),
                    // centred between the top bar and the open details
                    padding =
                        PaddingValues(top = statusBarTop + 72.dp, bottom = openSheetHeight)
                            .toDpPadding(LayoutDirection.Ltr),
                ),
        )
    val now = Clock.System.now()
    val others = memberPoints(inside, state.myMemberId, now)
    val me = inside.firstOrNull { it.id == state.myMemberId }

    Box(Modifier.fillMaxSize()) {
        MaplibreMap(modifier = Modifier.fillMaxSize(), state = mapState) {
            // The data licences require showing the attribution declared by the style's sources
            ExpandingAttributionButton(
                modifier =
                    Modifier.align(Alignment.BottomStart)
                        .padding(start = 8.dp, bottom = sheetPeekHeight + 8.dp),
                expandedContent = { attributions, textStyle ->
                    AttributionLinks(
                        attributions,
                        textStyle = textStyle,
                        breakWithinAttribution = true,
                    )
                },
            )
        }
        PlaceOverlay(mapState, place, PlaceStyle.Outline)
        me?.lastLocationRecord?.let { record ->
            MarkerAt(mapState, record.coordinates) {
                MyMarker(center = it, orientation = null, isOld = false)
            }
        }
        others.forEach { member ->
            key(member.id) {
                MarkerAt(mapState, member.coordinates) {
                    MemberMarker(tip = it, member = member, onClick = { onTapMember(member.id) })
                }
            }
        }
    }
}

@Composable
private fun MarkerAt(
    mapState: MapState,
    coordinates: Coordinates,
    content: @Composable (DpOffset) -> Unit,
) {
    val projection by
        remember(mapState.cameraPosition, coordinates) {
            derivedStateOf {
                mapState.screenLocationFromPosition(coordinates.toMapLibreComposePosition())
            }
        }
    projection?.let { content(it) }
}

@OptIn(ExperimentalTime::class)
@Composable
private fun Details(
    place: Place,
    inside: List<AGMember>,
    state: PlacesScreenState,
    now: Instant,
    onMutedChange: (Boolean) -> Unit,
    onMember: (memberId: String) -> Unit,
    onDelete: () -> Unit,
) {
    val transparent = ListItemDefaults.colors(containerColor = Color.Transparent)
    val isMuted = place.id in state.mutedTargets
    Column(Modifier.verticalScroll(rememberScrollState())) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)) {
            Text(place.name, style = MaterialTheme.typography.titleLarge)
            Text(
                stringResource(
                    R.string.places_radius_visibility,
                    formatRadius(place.radiusMeters).asString(),
                    state.groupName,
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        ListItem(
            modifier =
                Modifier.toggleable(
                    value = !isMuted,
                    role = Role.Switch,
                    onValueChange = { onMutedChange(!it) },
                ),
            colors = transparent,
            leadingContent = { Icon(Icons.Outlined.Notifications, contentDescription = null) },
            headlineContent = { Text(stringResource(R.string.places_notifications)) },
            supportingContent = { Text(stringResource(R.string.places_notifications_summary)) },
            trailingContent = { CheckSwitch(checked = !isMuted, onCheckedChange = null) },
        )
        HorizontalDivider(Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        val hereNow = stringResource(R.string.places_here_now)
        Text(
            buildAnnotatedString {
                append(hereNow)
                withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant)) {
                    append(" · ${inside.size}")
                }
            },
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        )
        if (inside.isEmpty()) {
            Text(
                stringResource(R.string.places_nobody_here),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        for (member in inside) {
            val isMe = member.id == state.myMemberId
            val you = stringResource(R.string.places_you)
            val freshness = memberFreshness(member, now)
            MemberRow(
                name = member.name,
                nameSuffix = if (isMe) you else null,
                memberId = member.id,
                // the place is this page's own, so the status leaves it out
                supporting = memberStatus(member, emptyList(), now).asString(),
                isMe = isMe,
                activity = member.lastLocationRecord?.activity ?: UserActivity.Unknown,
                paused = freshness == LastSeenFreshness.Stale,
                statusColor = freshness.dotColor(),
                battery = member.lastLocationRecord?.battery,
                onClick = { onMember(member.id) },
                trailing = {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                },
            )
        }
        TextButton(
            onClick = onDelete,
            enabled = !state.isDeleting,
            modifier = Modifier.padding(start = 4.dp, top = 16.dp, bottom = 16.dp),
            colors =
                ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
        ) {
            Icon(Icons.Default.Delete, contentDescription = null, Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text(stringResource(R.string.places_delete))
        }
    }
}

@Composable
private fun DeleteDialog(
    placeName: String,
    groupName: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        title = { Text(stringResource(R.string.places_delete_title, placeName)) },
        text = { Text(stringResource(R.string.places_delete_body, groupName)) },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors =
                    ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) {
                Text(stringResource(R.string.common_delete))
            }
        },
        onDismissRequest = onDismiss,
    )
}
