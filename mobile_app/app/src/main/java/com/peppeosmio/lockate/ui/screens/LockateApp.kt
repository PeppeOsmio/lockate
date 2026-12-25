package com.peppeosmio.lockate.ui.screens

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.dropUnlessResumed
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.peppeosmio.lockate.domain.Appearance
import com.peppeosmio.lockate.domain.Coordinates
import com.peppeosmio.lockate.service.anonymous_group.AnonymousGroupEvent
import com.peppeosmio.lockate.service.anonymous_group.AnonymousGroupService
import com.peppeosmio.lockate.service.geofence.NotificationTaps
import com.peppeosmio.lockate.ui.routes.AppearanceRoute
import com.peppeosmio.lockate.ui.routes.ConnectionSettingsRoute
import com.peppeosmio.lockate.ui.routes.CreateAnonymousGroupRoute
import com.peppeosmio.lockate.ui.routes.GroupHistoryRoute
import com.peppeosmio.lockate.ui.routes.GroupSettingsRoute
import com.peppeosmio.lockate.ui.routes.HomeRoute
import com.peppeosmio.lockate.ui.routes.InviteRoute
import com.peppeosmio.lockate.ui.routes.JoinAnonymousGroupRoute
import com.peppeosmio.lockate.ui.routes.LoadingRoute
import com.peppeosmio.lockate.ui.routes.MemberHistoryRoute
import com.peppeosmio.lockate.ui.routes.OnboardingRoute
import com.peppeosmio.lockate.ui.routes.PermissionsRoute
import com.peppeosmio.lockate.ui.routes.PlaceDetailRoute
import com.peppeosmio.lockate.ui.routes.PlaceEditorRoute
import com.peppeosmio.lockate.ui.routes.PlacesRoute
import com.peppeosmio.lockate.ui.routes.ServerScreenMode
import com.peppeosmio.lockate.ui.routes.SettingsRoute
import com.peppeosmio.lockate.ui.screens.appearance.AppearanceScreen
import com.peppeosmio.lockate.ui.screens.connection_settings.ConnectionSettingsScreen
import com.peppeosmio.lockate.ui.screens.create_anonymous_group.CreateAnonymousGroupScreen
import com.peppeosmio.lockate.ui.screens.group_settings.GroupSettingsScreen
import com.peppeosmio.lockate.ui.screens.history.GroupHistoryScreen
import com.peppeosmio.lockate.ui.screens.history.MemberHistoryScreen
import com.peppeosmio.lockate.ui.screens.invite.InviteScreen
import com.peppeosmio.lockate.ui.screens.join_anonymous_group.JoinAnonymousGroupScreen
import com.peppeosmio.lockate.ui.screens.join_anonymous_group.NewServerInvite
import com.peppeosmio.lockate.ui.screens.loading.LoadingScreen
import com.peppeosmio.lockate.ui.screens.map.MapScreen
import com.peppeosmio.lockate.ui.screens.onboarding.OnboardingScreen
import com.peppeosmio.lockate.ui.screens.permissions.PermissionsScreen
import com.peppeosmio.lockate.ui.screens.places.PlaceDetailScreen
import com.peppeosmio.lockate.ui.screens.places.PlaceEditorScreen
import com.peppeosmio.lockate.ui.screens.places.PlacesScreen
import com.peppeosmio.lockate.ui.screens.settings.SettingsScreen
import com.peppeosmio.lockate.ui.theme.LockateTheme
import org.koin.compose.koinInject

// the invite link the onboarding fills its server page with, set when a link opens during it
private const val INVITE_LINK_KEY = "invite_link"

// a member the map opens on when it comes back to the front, set by the screen that goes back to it
private const val SHOW_MEMBER_KEY = "showMember"

// a group the map opens on, set by a tapped notification
private const val SHOW_GROUP_KEY = "showGroup"

/**
 * Whether this screen is the one on top: a screen on its way out, while the animation runs, is not.
 * A tap there is dropped, like [dropUnlessResumed] does for the taps that take no argument: a
 * second tap on back would otherwise also take away the screen under it (with nothing left the app
 * shows a blank page), and a second tap on a row would open its screen twice.
 */
private fun NavBackStackEntry.isOnTop() = lifecycle.currentState == Lifecycle.State.RESUMED

@Composable
fun LockateApp(
    appearance: Appearance,
    startLocationService: () -> Unit,
    pendingInviteLink: String?,
    onInviteLinkHandled: () -> Unit,
) {
    val appNavController = rememberNavController()
    val currentEntry by appNavController.currentBackStackEntryAsState()
    val starting = currentEntry?.destination?.hasRoute<LoadingRoute>() ?: true
    val anonymousGroupService = koinInject<AnonymousGroupService>()

    // The service runs only while we share with some group and stops by itself when we don't, so
    // it is started again whenever a group starts being shared
    LaunchedEffect(Unit) {
        anonymousGroupService.events.collect { event ->
            when (event) {
                is AnonymousGroupEvent.NewAnonymousGroupEvent,
                is AnonymousGroupEvent.ReaddedToAnonymousGroupEvent,
                is AnonymousGroupEvent.RemoteAGExistsEvent,
                is AnonymousGroupEvent.SendEnabledEvent -> startLocationService()
                else -> Unit
            }
        }
    }

    // A link opened from outside waits for the start-up screen to be gone. The onboarding takes
    // it to its server page; anywhere else the join screen opens over the current one
    LaunchedEffect(pendingInviteLink, starting) {
        val link = pendingInviteLink ?: return@LaunchedEffect
        if (starting) return@LaunchedEffect
        val entry = appNavController.currentBackStackEntry
        if (entry?.destination?.hasRoute<OnboardingRoute>() == true) {
            entry.savedStateHandle[INVITE_LINK_KEY] = link
        } else {
            appNavController.navigate(JoinAnonymousGroupRoute(link))
        }
        onInviteLinkHandled()
    }

    // A tapped notification waits for the start-up screen too, then brings the map back to the
    // front on its group and member. The onboarding has no group to show
    val notificationTaps = koinInject<NotificationTaps>()
    val notificationTarget by notificationTaps.target.collectAsState()
    LaunchedEffect(notificationTarget, starting) {
        val target = notificationTarget ?: return@LaunchedEffect
        if (starting) return@LaunchedEffect
        val home =
            try {
                appNavController.getBackStackEntry<HomeRoute>()
            } catch (e: IllegalArgumentException) {
                null
            }
        if (home != null) {
            // the member first: the map looks at it when it sees the group
            home.savedStateHandle[SHOW_MEMBER_KEY] = target.memberId
            home.savedStateHandle[SHOW_GROUP_KEY] = target.groupInternalId
            appNavController.popBackStack<HomeRoute>(inclusive = false)
        }
        notificationTaps.handled(target)
    }

    LockateTheme(appearance) {
        NavHost(
            navController = appNavController,
            startDestination = LoadingRoute,
            enterTransition = {
                slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Start)
            },
            exitTransition = {
                slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.Start)
            },
            popEnterTransition = {
                slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.End)
            },
            popExitTransition = {
                slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.End)
            },
            predictivePopEnterTransition = {
                slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.End)
            },
            predictivePopExitTransition = {
                slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.End)
            },
        ) {
            composable<LoadingRoute> {
                LoadingScreen(
                    navigateToHome = {
                        appNavController.navigate(HomeRoute) {
                            popUpTo<LoadingRoute>() {
                                inclusive = true
                            }
                        }
                    },
                    navigateToOnboarding = {
                        appNavController.navigate(OnboardingRoute) {
                            popUpTo<LoadingRoute>() {
                                inclusive = true
                            }
                        }
                    },
                )
            }
            composable<OnboardingRoute> { navBackStackEntry ->
                val inviteLink by
                    navBackStackEntry.savedStateHandle
                        .getStateFlow<String?>(INVITE_LINK_KEY, null)
                        .collectAsState()
                OnboardingScreen(
                    inviteLink = inviteLink,
                    navigateToHome = {
                        appNavController.navigate(HomeRoute) { popUpTo(0) { inclusive = true } }
                    },
                    // the map, with the server just added, stays under the join screen
                    navigateToJoin = { link ->
                        appNavController.navigate(HomeRoute) { popUpTo(0) { inclusive = true } }
                        appNavController.navigate(JoinAnonymousGroupRoute(link))
                    },
                )
            }
            composable<HomeRoute> { navBackStackEntry ->
                val groupToShow by
                    navBackStackEntry.savedStateHandle
                        .getStateFlow<Long?>(SHOW_GROUP_KEY, null)
                        .collectAsState()
                val memberToShow by
                    navBackStackEntry.savedStateHandle
                        .getStateFlow<String?>(SHOW_MEMBER_KEY, null)
                        .collectAsState()
                MapScreen(
                    groupToShow = groupToShow,
                    onGroupShown = { groupInternalId, dropMember ->
                        val handle = navBackStackEntry.savedStateHandle
                        // a tap that came in while the group was being shown is left for its turn
                        if (handle.get<Long>(SHOW_GROUP_KEY) == groupInternalId) {
                            handle[SHOW_GROUP_KEY] = null
                            if (dropMember) handle[SHOW_MEMBER_KEY] = null
                        }
                    },
                    memberToShow = memberToShow,
                    onMemberShown = { navBackStackEntry.savedStateHandle[SHOW_MEMBER_KEY] = null },
                    navigateToConnectionSettings = { route -> appNavController.navigate(route) },
                    navigateToOnboarding = {
                        appNavController.navigate(OnboardingRoute) {
                            popUpTo(0) { inclusive = true }
                        }
                    },
                    navigateToCreateAG = { connectionSettingsId ->
                        if (!navBackStackEntry.isOnTop()) return@MapScreen
                        appNavController.navigate(CreateAnonymousGroupRoute(connectionSettingsId))
                    },
                    navigateToJoinAG = {
                        if (!navBackStackEntry.isOnTop()) return@MapScreen
                        appNavController.navigate(JoinAnonymousGroupRoute())
                    },
                    navigateToInvite = { anonymousGroupInternalId ->
                        if (!navBackStackEntry.isOnTop()) return@MapScreen
                        appNavController.navigate(InviteRoute(anonymousGroupInternalId))
                    },
                    navigateToPlaces = { anonymousGroupInternalId ->
                        if (!navBackStackEntry.isOnTop()) return@MapScreen
                        appNavController.navigate(PlacesRoute(anonymousGroupInternalId))
                    },
                    navigateToGroupHistory = { anonymousGroupInternalId ->
                        if (!navBackStackEntry.isOnTop()) return@MapScreen
                        appNavController.navigate(GroupHistoryRoute(anonymousGroupInternalId))
                    },
                    navigateToGroupSettings = { anonymousGroupInternalId ->
                        if (!navBackStackEntry.isOnTop()) return@MapScreen
                        appNavController.navigate(GroupSettingsRoute(anonymousGroupInternalId))
                    },
                    navigateToHistory = { anonymousGroupInternalId, memberId ->
                        if (!navBackStackEntry.isOnTop()) return@MapScreen
                        appNavController.navigate(
                            MemberHistoryRoute(anonymousGroupInternalId, memberId)
                        )
                    },
                    navigateToSettings =
                        dropUnlessResumed { appNavController.navigate(SettingsRoute) },
                    navigateToPermissions = { groupInternalId ->
                        appNavController.navigate(PermissionsRoute(groupInternalId))
                    },
                    startLocationService = startLocationService,
                )
            }
            composable<SettingsRoute> {
                SettingsScreen(
                    navigateBack = dropUnlessResumed { appNavController.popBackStack() },
                    navigateToPermissions =
                        dropUnlessResumed { appNavController.navigate(PermissionsRoute()) },
                    navigateToAppearance =
                        dropUnlessResumed { appNavController.navigate(AppearanceRoute) },
                )
            }
            composable<AppearanceRoute> {
                AppearanceScreen(
                    navigateBack = dropUnlessResumed { appNavController.popBackStack() }
                )
            }
            composable<PermissionsRoute> { navBackStackEntry ->
                PermissionsScreen(
                    groupInternalId = navBackStackEntry.toRoute<PermissionsRoute>().groupInternalId,
                    navigateBack = dropUnlessResumed { appNavController.popBackStack() },
                )
            }
            composable<CreateAnonymousGroupRoute> { navBackStackEntry ->
                val createAnonymousGroupRoute =
                    navBackStackEntry.toRoute<CreateAnonymousGroupRoute>()
                CreateAnonymousGroupScreen(
                    navigateBack = dropUnlessResumed { appNavController.popBackStack() },
                    connectionSettingsId = createAnonymousGroupRoute.connectionSettingsId,
                )
            }
            composable<JoinAnonymousGroupRoute> { navBackStackEntry ->
                val route = navBackStackEntry.toRoute<JoinAnonymousGroupRoute>()
                JoinAnonymousGroupScreen(
                    link = route.link,
                    navigateBack = dropUnlessResumed { appNavController.popBackStack() },
                    navigateToHome = {
                        appNavController.navigate(HomeRoute) { popUpTo(0) { inclusive = true } }
                    },
                    navigateToAddServer = { invite ->
                        appNavController.navigate(
                            ConnectionSettingsRoute(
                                mode = ServerScreenMode.Add,
                                inviteServer = invite.server,
                                inviteLink = invite.link,
                            )
                        )
                    },
                )
            }
            composable<InviteRoute> { navBackStackEntry ->
                val inviteRoute = navBackStackEntry.toRoute<InviteRoute>()
                InviteScreen(
                    anonymousGroupInternalId = inviteRoute.anonymousGroupInternalId,
                    navigateBack = dropUnlessResumed { appNavController.popBackStack() },
                )
            }
            composable<PlacesRoute> { navBackStackEntry ->
                val placesRoute = navBackStackEntry.toRoute<PlacesRoute>()
                PlacesScreen(
                    anonymousGroupInternalId = placesRoute.anonymousGroupInternalId,
                    navigateBack = dropUnlessResumed { appNavController.popBackStack() },
                    navigateToNewPlace =
                        dropUnlessResumed {
                            appNavController.navigate(
                                PlaceEditorRoute(placesRoute.anonymousGroupInternalId)
                            )
                        },
                    navigateToPlace = { placeId ->
                        if (!navBackStackEntry.isOnTop()) return@PlacesScreen
                        appNavController.navigate(
                            PlaceDetailRoute(placesRoute.anonymousGroupInternalId, placeId)
                        )
                    },
                )
            }
            composable<PlaceDetailRoute> { navBackStackEntry ->
                val route = navBackStackEntry.toRoute<PlaceDetailRoute>()
                PlaceDetailScreen(
                    anonymousGroupInternalId = route.anonymousGroupInternalId,
                    placeId = route.placeId,
                    navigateBack = dropUnlessResumed { appNavController.popBackStack() },
                    navigateToEditor =
                        dropUnlessResumed {
                            appNavController.navigate(
                                PlaceEditorRoute(route.anonymousGroupInternalId, route.placeId)
                            )
                        },
                    navigateToMember = { memberId ->
                        if (!navBackStackEntry.isOnTop()) return@PlaceDetailScreen
                        // the map is under the places, on the same group: it opens on the member
                        appNavController
                            .getBackStackEntry<HomeRoute>()
                            .savedStateHandle[SHOW_MEMBER_KEY] = memberId
                        appNavController.popBackStack<HomeRoute>(inclusive = false)
                    },
                )
            }
            composable<PlaceEditorRoute> { navBackStackEntry ->
                val route = navBackStackEntry.toRoute<PlaceEditorRoute>()
                PlaceEditorScreen(
                    anonymousGroupInternalId = route.anonymousGroupInternalId,
                    placeId = route.placeId,
                    start =
                        if (route.startLatitude != null && route.startLongitude != null) {
                            Coordinates(route.startLatitude, route.startLongitude)
                        } else null,
                    navigateBack = dropUnlessResumed { appNavController.popBackStack() },
                )
            }
            composable<GroupSettingsRoute> { navBackStackEntry ->
                val route = navBackStackEntry.toRoute<GroupSettingsRoute>()
                GroupSettingsScreen(
                    anonymousGroupInternalId = route.anonymousGroupInternalId,
                    navigateBack = dropUnlessResumed { appNavController.popBackStack() },
                    navigateToPermissions =
                        dropUnlessResumed {
                            appNavController.navigate(
                                PermissionsRoute(route.anonymousGroupInternalId)
                            )
                        },
                    navigateToMap = {
                        appNavController.popBackStack<HomeRoute>(inclusive = false)
                    },
                )
            }
            composable<GroupHistoryRoute> { navBackStackEntry ->
                val route = navBackStackEntry.toRoute<GroupHistoryRoute>()
                GroupHistoryScreen(
                    anonymousGroupInternalId = route.anonymousGroupInternalId,
                    navigateBack = dropUnlessResumed { appNavController.popBackStack() },
                )
            }
            composable<MemberHistoryRoute> { navBackStackEntry ->
                val route = navBackStackEntry.toRoute<MemberHistoryRoute>()
                MemberHistoryScreen(
                    anonymousGroupInternalId = route.anonymousGroupInternalId,
                    memberId = route.memberId,
                    navigateBack = dropUnlessResumed { appNavController.popBackStack() },
                    navigateToGroupHistory = {
                        if (!navBackStackEntry.isOnTop()) return@MemberHistoryScreen
                        appNavController.navigate(GroupHistoryRoute(route.anonymousGroupInternalId))
                    },
                    navigateToNewPlace = { center ->
                        if (!navBackStackEntry.isOnTop()) return@MemberHistoryScreen
                        appNavController.navigate(
                            PlaceEditorRoute(
                                anonymousGroupInternalId = route.anonymousGroupInternalId,
                                startLatitude = center.latitude,
                                startLongitude = center.longitude,
                            )
                        )
                    },
                )
            }
            composable<ConnectionSettingsRoute> { navBackStackEntry ->
                val route = navBackStackEntry.toRoute<ConnectionSettingsRoute>()
                ConnectionSettingsScreen(
                    mode = route.mode,
                    connectionId = route.connectionId,
                    invite =
                        if (route.inviteServer != null && route.inviteLink != null) {
                            NewServerInvite(route.inviteServer, route.inviteLink)
                        } else null,
                    navigateBack = dropUnlessResumed { appNavController.popBackStack() },
                    navigateToHome = {
                        appNavController.navigate(HomeRoute) { popUpTo(0) { inclusive = true } }
                    },
                    navigateToJoin = { link ->
                        appNavController.navigate(JoinAnonymousGroupRoute(link)) {
                            popUpTo<HomeRoute>()
                        }
                    },
                )
            }
        }
    }
}
