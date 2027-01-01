package com.peppeosmio.lockate.ui.screens.map

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.rememberStandardBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.domain.Coordinates
import com.peppeosmio.lockate.domain.anonymous_group.AGMember
import com.peppeosmio.lockate.ui.composables.CollapsibleSheetScaffold
import com.peppeosmio.lockate.ui.composables.ErrorDialog
import com.peppeosmio.lockate.ui.composables.MapNoticeCard
import com.peppeosmio.lockate.ui.composables.currentTime
import com.peppeosmio.lockate.ui.routes.ConnectionSettingsRoute
import com.peppeosmio.lockate.ui.routes.ServerScreenMode
import com.peppeosmio.lockate.ui.screens.anonymous_group_details.AGDetailsViewModel
import com.peppeosmio.lockate.ui.screens.anonymous_group_details.LocationStreamState
import com.peppeosmio.lockate.ui.screens.anonymous_group_details.MARKER_MOVE_DURATION_MS
import com.peppeosmio.lockate.ui.screens.anonymous_group_details.MapPoint
import com.peppeosmio.lockate.ui.screens.anonymous_group_details.MembersMap
import com.peppeosmio.lockate.ui.screens.anonymous_group_details.memberPoints
import com.peppeosmio.lockate.ui.screens.permissions.requestUnrestrictedBattery
import com.peppeosmio.lockate.ui.theme.LocalMemberColorSlots
import com.peppeosmio.lockate.ui.theme.LockateTheme
import com.peppeosmio.lockate.ui.theme.rememberMemberColorSlots
import com.peppeosmio.lockate.utils.LoadingState
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.ExperimentalTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel
import org.maplibre.compose.camera.CameraAnimation
import org.maplibre.compose.camera.CameraMoveReason
import org.maplibre.compose.camera.CameraPosition
import org.maplibre.compose.camera.CameraUpdate
import org.maplibre.compose.map.rememberMapState
import org.maplibre.compose.style.BaseStyle

@OptIn(ExperimentalMaterial3Api::class, ExperimentalTime::class)
@Composable
fun MapScreen(
    // a group to show, from a tapped notification; once shown, [onGroupShown] drops it, and its
    // member too when the group can't be shown
    groupToShow: Long?,
    onGroupShown: (groupInternalId: Long, dropMember: Boolean) -> Unit,
    // a member to show, from another screen: opened once the group's members are loaded
    memberToShow: String?,
    onMemberShown: () -> Unit,
    navigateToConnectionSettings: (route: ConnectionSettingsRoute) -> Unit,
    navigateToOnboarding: () -> Unit,
    navigateToCreateAG: (connectionSettingsId: Long) -> Unit,
    navigateToJoinAG: () -> Unit,
    navigateToInvite: (anonymousGroupInternalId: Long) -> Unit,
    navigateToPlaces: (anonymousGroupInternalId: Long) -> Unit,
    navigateToHistory: (anonymousGroupInternalId: Long, memberId: String) -> Unit,
    navigateToGroupHistory: (anonymousGroupInternalId: Long) -> Unit,
    navigateToGroupSettings: (anonymousGroupInternalId: Long) -> Unit,
    navigateToSettings: () -> Unit,
    navigateToPermissions: (groupInternalId: Long?) -> Unit,
    startLocationService: () -> Unit,
    viewModel: MapViewModel = koinViewModel(),
    detailsViewModel: AGDetailsViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val details by detailsViewModel.state.collectAsState()
    CompositionLocalProvider(
        LocalMemberColorSlots provides rememberMemberColorSlots(details.members.orEmpty().values)
    ) {
        val coroutineScope = rememberCoroutineScope()
        val snackbarHostState = remember { SnackbarHostState() }
        val drawerState = rememberDrawerState(DrawerValue.Closed)
        val sheetState =
            rememberStandardBottomSheetState(
                initialValue = SheetValue.Expanded,
                skipHiddenState = true,
            )
        val scaffoldState =
            rememberBottomSheetScaffoldState(
                bottomSheetState = sheetState,
                snackbarHostState = snackbarHostState,
            )
        val clipboard = LocalClipboard.current
        val context = LocalContext.current

        // the same clock for the markers and the rows of the sheet
        val now by currentTime()
        var isMyLocationOld by remember { mutableStateOf(false) }
        var isMyLocationOldJob = remember<Job?> { null }

        val selectedGroup = state.selectedGroup
        val activeGroupInternalId =
            selectedGroup?.takeIf { it.isMember && it.existsRemote }?.internalId

        LaunchedEffect(state.selectedConnectionId, activeGroupInternalId) {
            state.selectedConnectionId?.let {
                detailsViewModel.selectGroup(it, activeGroupInternalId)
            }
        }

        // a tapped notification's group; its member, once the group's members are in, below. A
        // group that can't be shown has no members to wait for
        LaunchedEffect(groupToShow) {
            groupToShow ?: return@LaunchedEffect
            val shown = viewModel.showGroup(groupToShow)
            if (shown) {
                // the group itself, which may be on the map already with one of its members open
                if (memberToShow == null) {
                    detailsViewModel.clearSelectedMember()
                    detailsViewModel.closeSpot()
                }
                coroutineScope.launch { drawerState.close() }
            }
            onGroupShown(groupToShow, !shown)
        }

        // coming back to the map reloads the group, which clears the members first: the current
        // state, not this composition's, says when they are back
        LaunchedEffect(memberToShow, groupToShow, details.members, state.groups) {
            val current = detailsViewModel.state.value
            val members = current.members
            if (memberToShow == null) return@LaunchedEffect
            if (members == null) {
                // the groups couldn't be read
                if (groupToShow == null && viewModel.state.value.groups?.isEmpty() == true) {
                    detailsViewModel.stopWaitingForMember()
                }
                return@LaunchedEffect
            }
            if (memberToShow !in members) {
                // gone from the group; the members may still be those of the previous one
                if (
                    groupToShow == null &&
                        current.anonymousGroup?.internalId ==
                            viewModel.state.value.selectedGroupInternalId
                ) {
                    detailsViewModel.stopWaitingForMember()
                }
                return@LaunchedEffect
            }
            detailsViewModel.selectMember(memberToShow)
            onMemberShown()
        }

        // The check at launch may have run while the server was down: the group's channel
        // connecting means it's back, so check again rather than keep the banner until Retry is
        // tapped
        LaunchedEffect(details.remoteDataLoadingState) {
            if (
                state.isServerUnreachable && details.remoteDataLoadingState == LoadingState.Success
            ) {
                viewModel.retryServer()
            }
        }

        LaunchedEffect(drawerState.currentValue) {
            if (drawerState.currentValue == DrawerValue.Open) {
                viewModel.refreshServers()
            }
        }

        LaunchedEffect(true) {
            viewModel.snackbarEvents.collect { message ->
                if (message.errorInfo != null) {
                    viewModel.showErrorDialog(message)
                } else {
                    snackbarHostState.showSnackbar(
                        message = message.text.resolve(context),
                        withDismissAction = true,
                    )
                }
            }
        }
        LaunchedEffect(true) {
            detailsViewModel.snackbarEvents.collect { message ->
                if (message.errorInfo != null) {
                    detailsViewModel.showErrorDialog(message)
                } else {
                    snackbarHostState.showSnackbar(
                        message = message.text.resolve(context),
                        withDismissAction = true,
                    )
                }
            }
        }
        // only while the map is on top, and only if no server came back meanwhile: the event can
        // wait under a join screen that goes on to add one
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        LaunchedEffect(lifecycle) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                viewModel.noServerEvents.collect {
                    if (viewModel.hasNoServer()) navigateToOnboarding()
                }
            }
        }

        // rememberMapState owns the base style, so switching theme or style setting updates it on
        // recomposition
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
                        center = Coordinates.NAPOLI.toMapLibreComposePosition(),
                        zoom = 15.0,
                    ),
            )
        LaunchedEffect(true) {
            detailsViewModel.cameraPositionEvents.collect { target ->
                // moving the camera would take the map from the finger that holds it
                snapshotFlow {
                    mapState.isCameraMoving && mapState.cameraMoveReason == CameraMoveReason.Gesture
                }
                    .first { isHeld -> !isHeld }
                val center = target.coordinates.toMapLibreComposePosition()
                if (!target.isAnimated) {
                    mapState.setCameraPosition(mapState.cameraPosition.copy(center = center))
                    return@collect
                }
                // a map gesture cancels the animation by throwing, which would otherwise end this
                // collector
                try {
                    mapState.animateCamera(
                        CameraUpdate(center = center),
                        CameraAnimation.Ease { duration = MARKER_MOVE_DURATION_MS.milliseconds },
                    )
                } catch (_: CancellationException) {
                    currentCoroutineContext().ensureActive()
                }
            }
        }

        val membersPoints =
            remember(details.members, now, details.anonymousGroup, details.selectedMemberId) {
                val group = details.anonymousGroup ?: return@remember null
                details.members?.let {
                    memberPoints(it.values, group.memberId, now, details.selectedMemberId)
                }
            }

        val youLabel = stringResource(R.string.map_you)
        val myPoint =
            remember(
                details.myLocationRecordFromGPS,
                details.anonymousGroup,
                isMyLocationOld,
                youLabel,
            ) {
                val record = details.myLocationRecordFromGPS ?: return@remember null
                MapPoint(
                    coordinates = record.coordinates,
                    name = youLabel,
                    isFaded = isMyLocationOld,
                    isSelected = false,
                    id = details.anonymousGroup?.memberId ?: "me",
                )
            }

        LaunchedEffect(details.myLocationRecordFromGPS) {
            details.myLocationRecordFromGPS?.let {
                isMyLocationOldJob?.cancel()
                isMyLocationOld = false
                isMyLocationOldJob = launch {
                    delay(60000L)
                    isMyLocationOld = true
                }
            }
        }

        // before the map starts, below, which would open it on us
        DisposableEffect(memberToShow) {
            if (memberToShow != null) detailsViewModel.waitForMember()
            // shown, or dropped: its group can't be shown, or a group's notification was tapped
            else detailsViewModel.stopWaitingForMember()
            onDispose {}
        }

        LifecycleStartEffect(detailsViewModel) {
            detailsViewModel.resumeMyLocation()
            detailsViewModel.startLocationStream()
            onStopOrDispose {
                detailsViewModel.pauseMyLocation()
                detailsViewModel.stopLocationStream()
            }
        }

        // the service stops by itself when no group shares; it can start only with the permissions
        LaunchedEffect(state.canShare) { startLocationService() }

        LifecycleResumeEffect(viewModel) {
            viewModel.refreshPermissions()
            onPauseOrDispose {}
        }

        LaunchedEffect(selectedGroup?.internalId, selectedGroup?.sendLocation) {
            viewModel.refreshPermissions()
            if (viewModel.shouldPromptPermissions())
                navigateToPermissions(selectedGroup!!.internalId)
        }

        BackHandler(
            enabled =
                state.isGroupPickerOpen ||
                    details.selectedMemberId != null ||
                    details.spotMemberIds != null
        ) {
            when {
                state.isGroupPickerOpen -> viewModel.closeGroupPicker()
                details.isMemberSettingsOpen -> detailsViewModel.setMemberSettingsOpen(false)
                details.selectedMemberId != null -> detailsViewModel.clearSelectedMember()
                else -> detailsViewModel.closeSpot()
            }
        }

        BackHandler(enabled = drawerState.isOpen) {
            coroutineScope.launch { drawerState.close() }
        }

        val coordinatesCopied = stringResource(R.string.map_coordinates_copied)
        val memberIdCopied = stringResource(R.string.map_member_id_copied)
        val noMapsApp = stringResource(R.string.map_no_maps_app)

        fun copyToClipboard(label: String, text: String, confirmation: String) {
            coroutineScope.launch {
                clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(label, text)))
                snackbarHostState.showSnackbar(confirmation)
            }
        }

        fun copyCoordinates(member: AGMember) {
            val coordinates = member.lastLocationRecord?.coordinates ?: return
            copyToClipboard(
                "coordinates",
                coordinates.toShareableString(),
                coordinatesCopied,
            )
        }

        // The geo label is a fixed string, not the member name, so the decrypted name
        // is never handed to a third-party app
        fun openInMaps(member: AGMember) {
            val geoUri = member.lastLocationRecord?.coordinates?.toGeoUri() ?: return
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, geoUri.toUri()))
            } catch (_: ActivityNotFoundException) {
                coroutineScope.launch { snackbarHostState.showSnackbar(noMapsApp) }
            }
        }

        fun selectMember(memberId: String) {
            detailsViewModel.selectMember(memberId)
        }

        if (state.showLoadingOverlay || details.showLoadingOverlay) {
            Dialog(onDismissRequest = {}) { CircularProgressIndicator() }
        }
        state.dialogError?.let { ErrorDialog(it, onDismiss = viewModel::hideErrorDialog) }
        details.dialogError?.let { ErrorDialog(it, onDismiss = detailsViewModel::hideErrorDialog) }

        details.makeAdminDialogMemberId?.let { memberId ->
            MakeAdminDialog(
                memberName =
                    details.members?.get(memberId)?.name
                        ?: stringResource(R.string.map_this_member),
                onConfirm = detailsViewModel::makeMemberAdmin,
                onDismiss = detailsViewModel::hideMakeAdminDialog,
            )
        }

        val connectionId = state.selectedConnectionId
        val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val content = sheetContent(state, details)
        val isOffline =
            state.isServerUnreachable ||
                details.remoteDataLoadingState == LoadingState.Failed ||
                details.locationStreamState == LocationStreamState.Reconnecting
        val sheetActions =
            MapSheetActions(
                onCreateGroup = { connectionId?.let(navigateToCreateAG) },
                onJoinGroup = navigateToJoinAG,
                onRemoveGroup = viewModel::removeLocalGroup,
                onInvite = { selectedGroup?.let { navigateToInvite(it.internalId) } },
                onPlaces = { selectedGroup?.let { navigateToPlaces(it.internalId) } },
                onSelectMember = ::selectMember,
                onBackToGroup = detailsViewModel::clearSelectedMember,
                onCloseSpot = detailsViewModel::closeSpot,
                onFollow = {
                    coroutineScope.launch {
                        sheetState.partialExpand()
                        detailsViewModel.setFollowSelectedMember(true)
                    }
                },
                onStopFollowing = { detailsViewModel.setFollowSelectedMember(false) },
                onOpenInMaps = ::openInMaps,
                onOpenHistory = { memberId ->
                    selectedGroup?.let { navigateToHistory(it.internalId, memberId) }
                },
                onCopyCoordinates = ::copyCoordinates,
                onCopyMemberId = { member ->
                    copyToClipboard("memberId", member.id, memberIdCopied)
                },
                onOpenMemberSettings = { detailsViewModel.setMemberSettingsOpen(true) },
                onCloseMemberSettings = { detailsViewModel.setMemberSettingsOpen(false) },
                onMakeAdmin = detailsViewModel::showMakeAdminDialog,
                onMuteMember = detailsViewModel::setMemberMuted,
            )

        ModalNavigationDrawer(
            drawerState = drawerState,
            gesturesEnabled = drawerState.isOpen,
            drawerContent = {
                ServerDrawer(
                    connections =
                        state.connections?.values?.sortedBy { it.name.lowercase() }.orEmpty(),
                    selectedConnectionId = connectionId,
                    groupCounts = state.groupCounts,
                    onSelectConnection = {
                        viewModel.selectConnection(it)
                        coroutineScope.launch { drawerState.close() }
                    },
                    onEditServer = { id ->
                        coroutineScope.launch { drawerState.close() }
                        navigateToConnectionSettings(
                            ConnectionSettingsRoute(ServerScreenMode.Edit, connectionId = id)
                        )
                    },
                    onAddServer = {
                        coroutineScope.launch { drawerState.close() }
                        navigateToConnectionSettings(ConnectionSettingsRoute(ServerScreenMode.Add))
                    },
                    onSettings = {
                        coroutineScope.launch { drawerState.close() }
                        navigateToSettings()
                    },
                )
            },
        ) {
            var previousContent by remember { mutableStateOf<SheetContent?>(null) }
            // set by the locate button: it leaves the member for the group, and the map it
            // centres must stay in sight
            var keepSheetDown by remember { mutableStateOf(false) }
            LaunchedEffect(content) {
                val opens = opensSheet(previousContent, content) && !keepSheetDown
                previousContent = content
                keepSheetDown = false
                if (opens) sheetState.expand() else sheetState.partialExpand()
            }
            CollapsibleSheetScaffold(
                scaffoldState = scaffoldState,
                sheetMaxHeight = LocalConfiguration.current.screenHeightDp.dp * 0.6f,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                peekContent = {
                    MapSheetPeek(
                        content = content,
                        details = details,
                        now = now,
                        actions = sheetActions,
                    )
                },
                sheetContent = {
                    MapSheetHeader(
                        content = content,
                        selectedGroup = selectedGroup,
                        details = details,
                        now = now,
                        actions = sheetActions,
                    )
                    MapSheetBody(
                        content = content,
                        details = details,
                        now = now,
                        actions = sheetActions,
                    )
                },
            ) { sheetPeekHeight ->
                var contentTopInRootPx by remember { mutableFloatStateOf(0f) }
                var contentHeightPx by remember { mutableIntStateOf(0) }
                var topBarsBottomPx by remember { mutableIntStateOf(0) }
                val density = LocalDensity.current
                Box(
                    modifier =
                        Modifier.fillMaxSize().onGloballyPositioned {
                            contentHeightPx = it.size.height
                            contentTopInRootPx = it.boundsInRoot().top
                        }
                ) {
                    MembersMap(
                        modifier = Modifier.fillMaxSize(),
                        mapState = mapState,
                        membersPoints = membersPoints,
                        places = details.places,
                        selectedPlaceId = details.selectedPlaceId,
                        onTapPlace = detailsViewModel::togglePlace,
                        myPoint = myPoint,
                        myDeviceOrientation = details.myDeviceOrientation,
                        compassTopPadding = statusBarTop + 72.dp,
                        bottomPadding = sheetPeekHeight,
                        topBarsBottom = { with(density) { topBarsBottomPx.toDp() } },
                        followedMemberId =
                            details.selectedMemberId.takeIf { details.isFollowingSelectedMember },
                        onTapMember = {
                            // a balloon on the map, not a row of the spot: back goes to the group
                            detailsViewModel.closeSpot()
                            selectMember(it)
                        },
                        onTapSpot = detailsViewModel::showSpot,
                        // an open sheet could cover the members the map fits
                        onFitGroup = { coroutineScope.launch { sheetState.partialExpand() } },
                    )

                    // under the group picker and its scrim
                    FloatingActionButton(
                        modifier =
                            Modifier.align(Alignment.BottomEnd)
                                .offset {
                                    val sheetTopPx =
                                        runCatching { sheetState.requireOffset() }.getOrNull()
                                            ?: (contentHeightPx - sheetPeekHeight.toPx())
                                    IntOffset(0, sheetTopPx.roundToInt() - contentHeightPx)
                                }
                                .padding(16.dp),
                        onClick = {
                            if (state.canShare) {
                                keepSheetDown =
                                    content is SheetContent.Member ||
                                        content is SheetContent.Following ||
                                        content is SheetContent.MemberSettings
                                // an open sheet could cover the position the map centres
                                coroutineScope.launch { sheetState.partialExpand() }
                                detailsViewModel.onTapMyLocation()
                            } else navigateToPermissions(null)
                        },
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.outline_location_searching_24),
                            contentDescription = stringResource(R.string.map_center_on_me),
                        )
                    }

                    if (state.isGroupPickerOpen) {
                        Box(
                            modifier =
                                Modifier.fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.32f))
                                    .clickable(interactionSource = null, indication = null) {
                                        viewModel.closeGroupPicker()
                                    }
                        )
                    }

                    Column(
                        modifier =
                            Modifier.align(Alignment.TopCenter).onSizeChanged {
                                topBarsBottomPx = it.height
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        FloatingGroupBar(
                            selectedGroup = selectedGroup,
                            isRemoved =
                                selectedGroup != null &&
                                    (!selectedGroup.isMember || !selectedGroup.existsRemote),
                            groups =
                                filterGroups(
                                    sortGroups(state.groups ?: emptyList()),
                                    state.groupQuery,
                                ),
                            memberCounts = state.memberCounts,
                            isPickerOpen = state.isGroupPickerOpen,
                            query = state.groupQuery,
                            onQueryChange = viewModel::setGroupQuery,
                            onOpenDrawer = { coroutineScope.launch { drawerState.open() } },
                            onOpenPicker = viewModel::openGroupPicker,
                            onClosePicker = viewModel::closeGroupPicker,
                            onSelectGroup = viewModel::selectGroup,
                            onCreateGroup = {
                                viewModel.closeGroupPicker()
                                connectionId?.let(navigateToCreateAG)
                            },
                            onJoinGroup = {
                                viewModel.closeGroupPicker()
                                navigateToJoinAG()
                            },
                            contentTopInRootPx = contentTopInRootPx,
                            contentHeightPx = contentHeightPx,
                            sheetTopPx = {
                                runCatching { scaffoldState.bottomSheetState.requireOffset() }
                                    .getOrNull()
                            },
                            groupMenu = { dismiss ->
                                selectedGroup?.let { group ->
                                    GroupMenuItems(
                                        group = group,
                                        onInvite = {
                                            dismiss()
                                            navigateToInvite(group.internalId)
                                        },
                                        onPlaces = {
                                            dismiss()
                                            navigateToPlaces(group.internalId)
                                        },
                                        onHistory = {
                                            dismiss()
                                            navigateToGroupHistory(group.internalId)
                                        },
                                        onSettings = {
                                            dismiss()
                                            navigateToGroupSettings(group.internalId)
                                        },
                                        onRemove = {
                                            dismiss()
                                            viewModel.removeLocalGroup()
                                        },
                                    )
                                }
                            },
                        )
                        val notice =
                            mapNotice(
                                canShare = state.canShare,
                                isLocationOff = state.isLocationOff,
                                isPowerSaveOn = state.isPowerSaveOn,
                                isBatteryRestricted = state.isBatteryRestricted,
                                anyGroupShares = state.anyGroupShares,
                                isOffline = isOffline,
                            )
                        if (!state.isGroupPickerOpen && notice != null) {
                            when (notice) {
                                MapNotice.PermissionsMissing ->
                                    MapNoticeCard(
                                        icon = R.drawable.outline_location_disabled_24,
                                        title =
                                            stringResource(R.string.map_notice_permissions_title),
                                        text = stringResource(R.string.map_notice_permissions_text),
                                        actionLabel =
                                            stringResource(R.string.map_notice_permissions_allow),
                                        onAction = { navigateToPermissions(null) },
                                        modifier = Modifier.padding(horizontal = 12.dp),
                                    )
                                MapNotice.LocationOff ->
                                    MapNoticeCard(
                                        icon = R.drawable.outline_location_disabled_24,
                                        title =
                                            stringResource(R.string.map_notice_location_off_title),
                                        text =
                                            stringResource(R.string.map_notice_location_off_text),
                                        actionLabel =
                                            stringResource(
                                                R.string.map_notice_location_off_turn_on
                                            ),
                                        onAction = {
                                            context.startActivity(
                                                Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
                                            )
                                        },
                                        modifier = Modifier.padding(horizontal = 12.dp),
                                    )
                                MapNotice.ServerUnreachable ->
                                    MapNoticeCard(
                                        icon = R.drawable.outline_cloud_off_24,
                                        title =
                                            stringResource(R.string.map_notice_unreachable_title),
                                        text = stringResource(R.string.map_notice_unreachable_text),
                                        actionLabel = stringResource(R.string.map_notice_retry),
                                        onAction = {
                                            viewModel.retryServer()
                                            detailsViewModel.remoteOperations()
                                        },
                                        modifier = Modifier.padding(horizontal = 12.dp),
                                    )
                                MapNotice.PowerSaveOn ->
                                    MapNoticeCard(
                                        icon = R.drawable.outline_battery_saver_24,
                                        title =
                                            stringResource(R.string.map_notice_power_save_title),
                                        text = stringResource(R.string.map_notice_power_save_text),
                                        actionLabel =
                                            stringResource(R.string.map_notice_power_save_open),
                                        onAction = { openBatterySaverSettings(context) },
                                        modifier = Modifier.padding(horizontal = 12.dp),
                                    )
                                MapNotice.BatteryRestricted ->
                                    MapNoticeCard(
                                        icon = R.drawable.outline_battery_alert_24,
                                        title =
                                            stringResource(
                                                R.string.map_notice_battery_restricted_title
                                            ),
                                        text =
                                            stringResource(
                                                R.string.map_notice_battery_restricted_text
                                            ),
                                        actionLabel =
                                            stringResource(
                                                R.string.map_notice_battery_restricted_remove
                                            ),
                                        onAction = { requestUnrestrictedBattery(context) },
                                        modifier = Modifier.padding(horizontal = 12.dp),
                                    )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun openBatterySaverSettings(context: Context) {
    try {
        context.startActivity(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS))
    } catch (_: ActivityNotFoundException) {
        // Android doesn't promise that every phone has this page
        context.startActivity(Intent(Settings.ACTION_SETTINGS))
    }
}
