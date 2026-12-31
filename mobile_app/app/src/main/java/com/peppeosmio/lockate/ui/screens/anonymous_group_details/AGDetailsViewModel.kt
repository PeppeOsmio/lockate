package com.peppeosmio.lockate.ui.screens.anonymous_group_details

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.domain.Coordinates
import com.peppeosmio.lockate.domain.LocationRecord
import com.peppeosmio.lockate.domain.UserActivity
import com.peppeosmio.lockate.domain.anonymous_group.AGChannelFrame
import com.peppeosmio.lockate.domain.anonymous_group.AGLocationUpdate
import com.peppeosmio.lockate.domain.anonymous_group.AGMember
import com.peppeosmio.lockate.domain.anonymous_group.AnonymousGroup
import com.peppeosmio.lockate.domain.anonymous_group.ChannelState
import com.peppeosmio.lockate.exceptions.AGMemberNotAdminException
import com.peppeosmio.lockate.exceptions.ConnectionSettingsNotFoundException
import com.peppeosmio.lockate.exceptions.LocationDisabledException
import com.peppeosmio.lockate.exceptions.NoPermissionException
import com.peppeosmio.lockate.platform_service.ConnectivityService
import com.peppeosmio.lockate.platform_service.DeviceOrientationService
import com.peppeosmio.lockate.platform_service.LocationService
import com.peppeosmio.lockate.service.anonymous_group.AnonymousGroupEvent
import com.peppeosmio.lockate.service.anonymous_group.AnonymousGroupService
import com.peppeosmio.lockate.utils.ErrorHandler
import com.peppeosmio.lockate.utils.ErrorInfo
import com.peppeosmio.lockate.utils.LoadingState
import com.peppeosmio.lockate.utils.SnackbarErrorMessage
import com.peppeosmio.lockate.utils.UiText
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** Where the map should go, at the zoom it has: moving there, or at once when not [isAnimated] */
data class CameraTarget(val coordinates: Coordinates, val isAnimated: Boolean = true)

class AGDetailsViewModel(
    private val anonymousGroupService: AnonymousGroupService,
    private val locationService: LocationService,
    private val connectivityService: ConnectivityService,
    private val deviceOrientationService: DeviceOrientationService,
) : ViewModel() {

    private val _state = MutableStateFlow(AGDetailsState())
    val state = _state.asStateFlow()
    private val _snackbarEvents = Channel<SnackbarErrorMessage>(Channel.BUFFERED)
    val snackbarEvents = _snackbarEvents.receiveAsFlow()

    // conflated so that a camera move requested before the map starts collecting isn't lost
    private val _cameraPositionEvents = Channel<CameraTarget>(Channel.CONFLATED)
    val cameraPositionEvents = _cameraPositionEvents.receiveAsFlow()
    private var listenForUserLocationJob: Job? = null
    private var listenForDeviceOrientationJob: Job? = null
    private var groupJob: Job? = null
    private var remoteJob: Job? = null
    private var locationStreamJob: Job? = null
    private var isMapStarted = false
    private var connectionId: Long? = null

    init {
        viewModelScope.launch {
            collectAGEvents()
        }
    }

    private var startMyLocationJob: Job? = null
    private var isOpenedOnLastPosition = false

    // our position can come seconds late: a member shown meanwhile, as by a tapped notification,
    // keeps the camera even once closed, until our position is asked for
    private var isCameraForMe = true

    private var isWaitingForMember = false

    /** The map is opening for a member, as from a tapped notification: it goes straight to them. */
    fun waitForMember() {
        // already on a position, so it moves from there
        if (isOpenedOnLastPosition) return
        isWaitingForMember = true
        isCameraForMe = false
    }

    /** The member can't be shown, so the map opens on us after all */
    fun stopWaitingForMember() {
        if (!isWaitingForMember) return
        isWaitingForMember = false
        isCameraForMe = true
        val myPosition = state.value.myLocationRecordFromGPS
        if (myPosition != null) {
            _cameraPositionEvents.trySend(CameraTarget(myPosition.coordinates, isAnimated = false))
        } else {
            viewModelScope.launch { openOnMyLastPosition() }
        }
    }

    // only from resumeMyLocation: the map may be created behind the lock screen and never started
    private fun startMyLocation() {
        startMyLocationJob = viewModelScope.launch {
            if (!isOpenedOnLastPosition) {
                openOnMyLastPosition()
                isOpenedOnLastPosition = true
            }
            runCatching { getAndMoveToMyLocation() }
        }
    }

    // a fix can take seconds, or never come
    private suspend fun openOnMyLastPosition() {
        val coordinates = anonymousGroupService.getMyLastCoordinates() ?: return
        if (isCameraForMe && state.value.myLocationRecordFromGPS == null) {
            _cameraPositionEvents.trySend(CameraTarget(coordinates, isAnimated = false))
        }
    }

    private var isMyLocationPaused = false

    /** Releases the GPS and the compass while the map isn't visible */
    fun pauseMyLocation() {
        // the start job follows our location once it has the first fix
        if (startMyLocationJob?.isActive != true && listenForUserLocationJob?.isActive != true)
            return
        startMyLocationJob?.cancel()
        listenForUserLocationJob?.cancel()
        listenForDeviceOrientationJob?.cancel()
        isMyLocationPaused = true
    }

    fun resumeMyLocation() {
        // never started: the map's first start, or the location permission came on in the
        // Permissions screen
        if (!isMyLocationPaused) {
            if (
                startMyLocationJob?.isActive != true && listenForUserLocationJob?.isActive != true
            ) {
                startMyLocation()
            }
            return
        }
        isMyLocationPaused = false
        // paused before the camera got to our last position
        if (!isOpenedOnLastPosition) startMyLocation() else listenForUserLocation()
    }

    /** The group streams only while the map is on screen, so the radio can rest */
    fun startLocationStream() {
        isMapStarted = true
        state.value.anonymousGroup?.let { holdLocationStream(it) }
    }

    fun stopLocationStream() {
        isMapStarted = false
        locationStreamJob?.cancel()
    }

    /**
     * Loads the given group, cancelling any work done for the previously selected one. A null
     * [anonymousGroupInternalId] means no group is selected.
     */
    fun selectGroup(connectionId: Long, anonymousGroupInternalId: Long?) {
        groupJob?.cancel()
        remoteJob?.cancel()
        locationStreamJob?.cancel()
        this.connectionId = connectionId
        _state.update {
            it.copy(
                anonymousGroup = null,
                members = null,
                places = emptyList(),
                selectedPlaceId = null,
                selectedMemberId = null,
                isFollowingSelectedMember = false,
                isMemberSettingsOpen = false,
                spotMemberIds = null,
                makeAdminDialogMemberId = null,
                mutedMemberIds = emptySet(),
                remoteDataLoadingState = LoadingState.IsLoading,
                locationStreamState = LocationStreamState.Connecting,
            )
        }
        if (anonymousGroupInternalId == null) {
            return
        }
        groupJob = viewModelScope.launch {
            try {
                getLocalAG(anonymousGroupInternalId)
                getLocalMembers()
                getLocalPlaces()
                _state.update {
                    it.copy(
                        mutedMemberIds =
                            anonymousGroupService.listMutedTargets(anonymousGroupInternalId)
                    )
                }
                remoteOperations()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {}
        }
    }

    private suspend fun collectAGEvents() {
        anonymousGroupService.events.collect { event ->
            when (event) {
                is AnonymousGroupEvent.AGLocationSentEvent -> {
                    if (state.value.members == null || state.value.anonymousGroup == null) {
                        return@collect
                    }
                    if (event.anonymousGroupId != state.value.anonymousGroup!!.id) {
                        return@collect
                    }
                    val myId = state.value.anonymousGroup!!.memberId
                    val me = state.value.members!![myId] ?: return@collect
                    _state.update {
                        it.copy(
                            members =
                                it.members!! +
                                    (myId to me.copy(lastLocationRecord = event.locationRecord))
                        )
                    }
                }

                // sharing can be turned on elsewhere, e.g. by the Permissions screen
                is AnonymousGroupEvent.SendEnabledEvent -> {
                    _state.update {
                        val group = it.anonymousGroup
                        if (group?.internalId != event.anonymousGroupInternalId) it
                        else it.copy(anonymousGroup = group.copy(sendLocation = true))
                    }
                }

                else -> Unit
            }
        }
    }

    private fun holdLocationStream(anonymousGroup: AnonymousGroup) {
        locationStreamJob?.cancel()
        locationStreamJob = viewModelScope.launch {
            // the group's server can be removed while the map is in the background: its stream
            // then just stops, as the map moves to another server or to the first launch
            try {
                holdGroupStream(anonymousGroup)
            } catch (e: ConnectionSettingsNotFoundException) {
                _state.update { it.copy(locationStreamState = LocationStreamState.Stopped) }
            }
        }
    }

    private suspend fun holdGroupStream(anonymousGroup: AnonymousGroup) {
        anonymousGroupService.holdGroupStream(
            anonymousGroup,
            onState = { streamState ->
                _state.update {
                    it.copy(
                        remoteDataLoadingState =
                            when (streamState) {
                                ChannelState.Connecting -> it.remoteDataLoadingState
                                ChannelState.Connected -> LoadingState.Success
                                ChannelState.Reconnecting ->
                                    if (it.remoteDataLoadingState == LoadingState.IsLoading)
                                        LoadingState.Failed
                                    else it.remoteDataLoadingState
                                ChannelState.Stopped -> LoadingState.Failed
                            },
                        locationStreamState =
                            when (streamState) {
                                ChannelState.Connecting -> LocationStreamState.Connecting
                                ChannelState.Connected -> LocationStreamState.Connected
                                ChannelState.Reconnecting -> LocationStreamState.Reconnecting
                                ChannelState.Stopped -> LocationStreamState.Stopped
                            },
                    )
                }
            },
            onLocations = { applyLocations(it) },
        )
    }

    fun remoteOperations() {
        val anonymousGroup = state.value.anonymousGroup ?: return
        remoteJob?.cancel()
        remoteJob = viewModelScope.launch {
            _state.update {
                it.copy(
                    remoteDataLoadingState = LoadingState.IsLoading,
                    locationStreamState = LocationStreamState.Connecting,
                )
            }
            // subscribed before the stream is held, so the snapshot of a new connection isn't
            // missed
            launch(start = CoroutineStart.UNDISPATCHED) {
                anonymousGroupService.groupFrames
                    .filter { it.anonymousGroupInternalId == anonymousGroup.internalId }
                    .collect { applyFrame(it.frame) }
            }
            if (isMapStarted) holdLocationStream(anonymousGroup)
        }
    }

    /** Keeps the newer record of each member, so a reconnect's snapshot can't rewind one. */
    private fun applyLocations(updates: List<AGLocationUpdate>) {
        val previousPosition = followedPosition()
        _state.update {
            val members = it.members ?: return@update it
            it.copy(
                members =
                    members +
                        updates.mapNotNull { update ->
                            val member = members[update.agMemberId] ?: return@mapNotNull null
                            val known = member.lastLocationRecord
                            if (known != null && known.timestamp >= update.locationRecord.timestamp)
                                return@mapNotNull null
                            member.id to member.copy(lastLocationRecord = update.locationRecord)
                        }
            )
        }
        // a reconnect sends the known position again, which must not undo a move of the map
        val newPosition = followedPosition()?.takeIf { it != previousPosition } ?: return
        _cameraPositionEvents.trySend(CameraTarget(newPosition.coordinates))
    }

    private fun followedPosition(): LocationRecord? =
        state.value.run {
            members?.get(selectedMemberId)?.lastLocationRecord.takeIf { isFollowingSelectedMember }
        }

    private fun applyFrame(frame: AGChannelFrame) {
        when (frame) {
            is AGChannelFrame.Snapshot -> {
                val members =
                    handleMembersWithSameName(frame.members).associateBy { it.id }.toMutableMap()
                for (memberId in members.keys) {
                    val oldRecord =
                        state.value.members?.get(memberId)?.lastLocationRecord ?: continue
                    val newRecord = members[memberId]!!.lastLocationRecord
                    if (newRecord == null || oldRecord.timestamp >= newRecord.timestamp) {
                        members[memberId] = members[memberId]!!.copy(lastLocationRecord = oldRecord)
                    }
                }
                _state.update {
                    it.copy(
                        members = members,
                        places = frame.places,
                        anonymousGroup =
                            it.anonymousGroup?.let { group ->
                                members[group.memberId]?.let { me ->
                                    group.copy(memberIsAGAdmin = me.isAGAdmin)
                                } ?: group
                            },
                    )
                }
            }

            is AGChannelFrame.PlaceEvent -> Unit

            is AGChannelFrame.MemberJoined ->
                _state.update {
                    val members = it.members ?: return@update it
                    it.copy(
                        members =
                            handleMembersWithSameName(members.values.toList() + frame.member)
                                .associateBy { member -> member.id }
                    )
                }

            is AGChannelFrame.MemberLeft ->
                _state.update {
                    it.copy(
                        members = it.members?.minus(frame.memberId),
                        selectedMemberId =
                            it.selectedMemberId.takeIf { id -> id != frame.memberId },
                        isFollowingSelectedMember =
                            it.isFollowingSelectedMember && it.selectedMemberId != frame.memberId,
                        isMemberSettingsOpen =
                            it.isMemberSettingsOpen && it.selectedMemberId != frame.memberId,
                    )
                }

            is AGChannelFrame.MemberUpdated ->
                _state.update {
                    it.copy(
                        members =
                            it.members?.let { members ->
                                members[frame.memberId]?.let { member ->
                                    members +
                                        (member.id to member.copy(isAGAdmin = frame.isAGAdmin))
                                } ?: members
                            },
                        anonymousGroup =
                            it.anonymousGroup?.let { group ->
                                if (group.memberId == frame.memberId)
                                    group.copy(memberIsAGAdmin = frame.isAGAdmin)
                                else group
                            },
                    )
                }

            is AGChannelFrame.PlaceUpserted ->
                _state.update {
                    it.copy(
                        places =
                            if (it.places.any { c -> c.id == frame.place.id })
                                it.places.map { c ->
                                    if (c.id == frame.place.id) frame.place else c
                                }
                            else it.places + frame.place
                    )
                }

            is AGChannelFrame.PlaceDeleted ->
                _state.update {
                    it.copy(
                        places = it.places.filter { c -> c.id != frame.placeId },
                        selectedPlaceId = it.selectedPlaceId.takeIf { id -> id != frame.placeId },
                    )
                }
        }
    }

    private fun listenForDeviceOrientation() {
        listenForDeviceOrientationJob?.cancel()
        listenForDeviceOrientationJob = viewModelScope.launch {
            deviceOrientationService.getOrientationUpdates().collect { deviceOrientation ->
                _state.update { it.copy(myDeviceOrientation = deviceOrientation) }
            }
        }
    }

    /** Listens for the user's location, if called multiple times the previous job is canceled */
    @OptIn(ExperimentalTime::class)
    private fun listenForUserLocation() {
        listenForDeviceOrientation()
        listenForUserLocationJob?.cancel()
        listenForUserLocationJob = viewModelScope.launch {
            try {
                Log.d("", "Streaming my position")
                locationService.getMapLocationUpdates().collect { fix ->
                    val coordinates = fix.coordinates
                    if (state.value.myLocationRecordFromGPS == null && isCameraForMe) {
                        _cameraPositionEvents.trySend(CameraTarget(coordinates))
                    }
                    _state.update {
                        it.copy(
                            myLocationRecordFromGPS =
                                LocationRecord(
                                    coordinates = coordinates,
                                    timestamp = Clock.System.now().toLocalDateTime(TimeZone.UTC),
                                    activity = UserActivity.Unknown,
                                )
                        )
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    /**
     * Get the newest current location if possible otherwise move to the old one if available. If
     * there is an exception propagate it.
     */
    @OptIn(ExperimentalTime::class)
    @Throws
    private suspend fun getAndMoveToMyLocation() {
        Log.d("", "Getting my location")
        try {
            val coordinates = locationService.getCurrentLocation()
            if (coordinates != null) {
                _state.update {
                    it.copy(
                        myLocationRecordFromGPS =
                            LocationRecord(
                                coordinates = coordinates,
                                timestamp =
                                    Clock.System.now().toLocalDateTime(timeZone = TimeZone.UTC),
                                activity = UserActivity.Unknown,
                            )
                    )
                }
                if (isCameraForMe) _cameraPositionEvents.trySend(CameraTarget(coordinates))
            } else if (isCameraForMe && state.value.myLocationRecordFromGPS != null) {
                _cameraPositionEvents.trySend(
                    CameraTarget(state.value.myLocationRecordFromGPS!!.coordinates)
                )
            }
        } catch (e: Exception) {
            if (isCameraForMe && state.value.myLocationRecordFromGPS != null) {
                _cameraPositionEvents.trySend(
                    CameraTarget(state.value.myLocationRecordFromGPS!!.coordinates)
                )
            }
            throw e
        }
        listenForUserLocation()
    }

    fun onTapMyLocation() {
        clearSelectedMember()
        moveToMyLocation()
    }

    private fun moveToMyLocation() {
        isWaitingForMember = false
        isCameraForMe = true
        viewModelScope.launch {
            try {
                getAndMoveToMyLocation()
            } catch (e: LocationDisabledException) {
                _snackbarEvents.trySend(
                    SnackbarErrorMessage(UiText.Res(R.string.map_error_location_disabled))
                )
            } catch (e: NoPermissionException) {
                _snackbarEvents.trySend(
                    SnackbarErrorMessage(UiText.Res(R.string.map_error_no_location_permission))
                )
            } catch (e: Exception) {
                _snackbarEvents.trySend(
                    SnackbarErrorMessage(
                        UiText.Res(R.string.map_error_get_location),
                        errorInfo = ErrorInfo.fromException(e),
                    )
                )
            }
        }
    }

    @Throws
    private suspend fun getLocalAG(anonymousGroupInternalId: Long) {
        val result = ErrorHandler.runAndHandleException {
            anonymousGroupService.getAGByInternalId(anonymousGroupInternalId)
        }
        if (result.errorInfo != null) {
            if (result.errorInfo.exception is CancellationException) {
                throw result.errorInfo.exception
            }
            _snackbarEvents.trySend(
                SnackbarErrorMessage(
                    text = UiText.Res(R.string.map_error_get_local_group),
                    errorInfo = result.errorInfo,
                )
            )
            result.errorInfo.exception?.let { throw it }
        } else {
            _state.update {
                it.copy(anonymousGroup = result.value)
            }
        }
    }

    /** Sets state.members to the local members */
    @Throws
    private suspend fun getLocalMembers() {
        if (state.value.anonymousGroup == null) {
            return
        }
        Log.d("", "Fetching local members...")
        try {
            val members =
                handleMembersWithSameName(
                    anonymousGroupService.getLocalAGMembers(state.value.anonymousGroup!!)
                )
            Log.d("", "Local members: $members")
            val membersMap = members.associateBy { it.id }
            _state.update {
                it.copy(members = membersMap)
            }
            return
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _snackbarEvents.trySend(
                SnackbarErrorMessage(
                    text = UiText.Res(R.string.map_error_get_local_members),
                    errorInfo = ErrorInfo.fromException(e),
                )
            )
            throw e
        }
    }

    private fun handleMembersWithSameName(members: List<AGMember>): List<AGMember> {
        val counts = mutableMapOf<String, Int>()
        return members.map { member ->
            val count = counts.getOrDefault(member.name, 0)
            counts[member.name] = count + 1
            if (count == 0) {
                member // first occurrence, keep as is
            } else {
                member.copy(name = "${member.name} ($count)") // subsequent occurrences
            }
        }
    }

    fun setAdminPasswordText(text: String) {
        _state.update { it.copy(adminPasswordText = text) }
    }

    fun showMakeAdminDialog(agMemberId: String) {
        _state.update { it.copy(makeAdminDialogMemberId = agMemberId) }
    }

    fun hideMakeAdminDialog() {
        _state.update { it.copy(makeAdminDialogMemberId = null) }
    }

    fun makeMemberAdmin() {
        val connectionSettingsId = connectionId ?: return
        val anonymousGroupInternalId = state.value.anonymousGroup?.internalId ?: return
        val agMemberId = state.value.makeAdminDialogMemberId ?: return
        viewModelScope.launch {
            _state.update { it.copy(showLoadingOverlay = true) }
            try {
                anonymousGroupService.promoteMember(
                    connectionSettingsId = connectionSettingsId,
                    anonymousGroupInternalId = anonymousGroupInternalId,
                    agMemberId = agMemberId,
                )
                _state.update {
                    it.copy(
                        showLoadingOverlay = false,
                        makeAdminDialogMemberId = null,
                        members =
                            it.members?.let { members ->
                                members[agMemberId]?.let { member ->
                                    members + (agMemberId to member.copy(isAGAdmin = true))
                                } ?: members
                            },
                    )
                }
            } catch (e: AGMemberNotAdminException) {
                _state.update {
                    it.copy(
                        showLoadingOverlay = false,
                        makeAdminDialogMemberId = null,
                        anonymousGroup = it.anonymousGroup?.copy(memberIsAGAdmin = false),
                    )
                }
                _snackbarEvents.trySend(
                    SnackbarErrorMessage(
                        text = UiText.Res(R.string.map_error_not_admin_anymore),
                        errorInfo = ErrorInfo.fromException(e),
                    )
                )
            } catch (e: Exception) {
                _state.update {
                    it.copy(showLoadingOverlay = false, makeAdminDialogMemberId = null)
                }
                _snackbarEvents.trySend(
                    SnackbarErrorMessage(
                        text = UiText.Res(R.string.map_error_make_admin),
                        errorInfo = ErrorInfo.fromException(e),
                    )
                )
            }
        }
    }

    fun hideErrorDialog() {
        _state.update { it.copy(dialogError = null) }
    }

    fun showErrorDialog(error: SnackbarErrorMessage) {
        _state.update { it.copy(dialogError = error) }
    }

    fun selectMember(agMemberId: String) {
        val anonymousGroup = state.value.anonymousGroup ?: return
        val member = state.value.members?.get(agMemberId) ?: return
        if (agMemberId == anonymousGroup.memberId) {
            _state.update {
                it.copy(
                    selectedMemberId = agMemberId,
                    isFollowingSelectedMember = false,
                    isMemberSettingsOpen = false,
                )
            }
            moveToMyLocation()
            return
        }
        _state.update {
            it.copy(
                selectedMemberId = agMemberId,
                isFollowingSelectedMember = false,
                isMemberSettingsOpen = false,
            )
        }
        val position = member.lastLocationRecord
        if (position == null && isWaitingForMember) {
            stopWaitingForMember()
            return
        }
        isCameraForMe = false
        if (position == null) return
        _cameraPositionEvents.trySend(
            CameraTarget(position.coordinates, isAnimated = !isWaitingForMember)
        )
        isWaitingForMember = false
    }

    /** Turns the place notifications about a member off or on, on this phone only */
    fun setMemberMuted(agMemberId: String, muted: Boolean) {
        val internalId = state.value.anonymousGroup?.internalId ?: return
        viewModelScope.launch {
            anonymousGroupService.setTargetMuted(internalId, agMemberId, muted)
            _state.update {
                it.copy(
                    mutedMemberIds =
                        if (muted) it.mutedMemberIds + agMemberId
                        else it.mutedMemberIds - agMemberId
                )
            }
        }
    }

    fun setFollowSelectedMember(follow: Boolean) {
        _state.update { it.copy(isFollowingSelectedMember = follow) }
        if (follow) {
            val selectedMemberId = state.value.selectedMemberId ?: return
            state.value.members?.get(selectedMemberId)?.lastLocationRecord?.let {
                _cameraPositionEvents.trySend(CameraTarget(it.coordinates))
            }
        }
    }

    fun togglePlace(placeId: String) {
        _state.update {
            it.copy(selectedPlaceId = if (it.selectedPlaceId == placeId) null else placeId)
        }
    }

    /** Back from a member: to the spot they were opened from, if any, else to the group */
    fun clearSelectedMember() {
        _state.update {
            it.copy(
                selectedMemberId = null,
                isFollowingSelectedMember = false,
                isMemberSettingsOpen = false,
            )
        }
    }

    /** The selected member's settings, in the same sheet; following stops, the sheet opens */
    fun setMemberSettingsOpen(open: Boolean) {
        _state.update { it.copy(isMemberSettingsOpen = open, isFollowingSelectedMember = false) }
    }

    /** Lists the members of a group balloon, at the same spot, in the sheet */
    fun showSpot(memberIds: List<String>) {
        _state.update {
            it.copy(
                spotMemberIds = memberIds,
                selectedMemberId = null,
                isFollowingSelectedMember = false,
                isMemberSettingsOpen = false,
            )
        }
    }

    fun closeSpot() {
        _state.update { it.copy(spotMemberIds = null) }
    }

    private suspend fun getLocalPlaces() {
        val internalId = state.value.anonymousGroup?.internalId ?: return
        _state.update { it.copy(places = anonymousGroupService.listPlaces(internalId)) }
    }
}
