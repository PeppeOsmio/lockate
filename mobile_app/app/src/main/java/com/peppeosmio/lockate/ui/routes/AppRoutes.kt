package com.peppeosmio.lockate.ui.routes

import kotlinx.serialization.Serializable

@Serializable sealed interface Route

@Serializable data object LoadingRoute : Route

/** The server screen: adding one, or editing [connectionId] */
@Serializable
enum class ServerScreenMode {
    Add,
    Edit,
}

/**
 * The server screen. [inviteServer] and [inviteLink] come from an invite link on a server this
 * phone doesn't have yet: adding it then goes on to join.
 */
@Serializable
data class ConnectionSettingsRoute(
    val mode: ServerScreenMode,
    val connectionId: Long? = null,
    val inviteServer: String? = null,
    val inviteLink: String? = null,
) : Route

/** Welcome, permissions and the first server, while this phone has no server */
@Serializable data object OnboardingRoute : Route

@Serializable data object HomeRoute : Route

@Serializable data object SettingsRoute : Route

@Serializable data object AppearanceRoute : Route

/** [groupInternalId]: the group to share with once both location permissions are on */
@Serializable data class PermissionsRoute(val groupInternalId: Long? = null) : Route

@Serializable data class CreateAnonymousGroupRoute(val connectionSettingsId: Long) : Route

/** [link] is an invite link already at hand: it was tapped, scanned, or its server just added */
@Serializable data class JoinAnonymousGroupRoute(val link: String? = null) : Route

@Serializable data class InviteRoute(val anonymousGroupInternalId: Long) : Route

@Serializable data class PlacesRoute(val anonymousGroupInternalId: Long) : Route

@Serializable
data class PlaceDetailRoute(val anonymousGroupInternalId: Long, val placeId: String) : Route

@Serializable
data class PlaceEditorRoute(
    val anonymousGroupInternalId: Long,
    val placeId: String? = null,
    // a new place starts here instead of where the phone is
    val startLatitude: Double? = null,
    val startLongitude: Double? = null,
) : Route

@Serializable data class GroupHistoryRoute(val anonymousGroupInternalId: Long) : Route

@Serializable data class GroupSettingsRoute(val anonymousGroupInternalId: Long) : Route

@Serializable
data class MemberHistoryRoute(val anonymousGroupInternalId: Long, val memberId: String) : Route
