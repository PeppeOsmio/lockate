package com.peppeosmio.lockate.ui.screens.anonymous_group_details

import com.peppeosmio.lockate.domain.Coordinates
import com.peppeosmio.lockate.domain.LocationRecord
import com.peppeosmio.lockate.domain.anonymous_group.AGMember
import com.peppeosmio.lockate.domain.anonymous_group.AnonymousGroup
import com.peppeosmio.lockate.domain.anonymous_group.Place
import com.peppeosmio.lockate.utils.LoadingState
import com.peppeosmio.lockate.utils.SnackbarErrorMessage

enum class LocationStreamState {
    Connecting,
    Connected,
    Reconnecting,
    Stopped,
}

data class AGDetailsState(
    val anonymousGroup: AnonymousGroup? = null,
    val members: Map<String, AGMember>? = null,
    val membersCoordinates: Map<String, Coordinates>? = null,
    val places: List<Place> = emptyList(),
    // the place whose edge is drawn on the map
    val selectedPlaceId: String? = null,
    val showLoadingOverlay: Boolean = false,
    val adminPasswordText: String = "",
    val dialogError: SnackbarErrorMessage? = null,
    val remoteDataLoadingState: LoadingState = LoadingState.IsLoading,
    val locationStreamState: LocationStreamState = LocationStreamState.Connecting,
    // the map has just opened, and the phones of the silent members may still answer
    val isAskingLocations: Boolean = false,
    // this is LocationRecord and not Coordinates so that we can understand if the
    // coordinates are newer even if they are equal to the previous ones
    val myLocationRecordFromGPS: LocationRecord? = null,
    val myDeviceOrientation: Float? = null,
    val selectedMemberId: String? = null,
    val isFollowingSelectedMember: Boolean = false,
    // the selected member's settings, a page of the same sheet
    val isMemberSettingsOpen: Boolean = false,
    // the members of a balloon tapped on the map, at the same spot: the sheet lists them
    val spotMemberIds: List<String>? = null,
    val makeAdminDialogMemberId: String? = null,
    // members whose place notifications are off on this phone
    val mutedMemberIds: Set<String> = emptySet(),
)
