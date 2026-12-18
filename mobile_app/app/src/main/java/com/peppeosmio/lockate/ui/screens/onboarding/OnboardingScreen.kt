package com.peppeosmio.lockate.ui.screens.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.service.MapStyleService
import com.peppeosmio.lockate.service.MapStyleUrls
import com.peppeosmio.lockate.service.invite.InviteLink
import com.peppeosmio.lockate.ui.composables.ErrorDialog
import com.peppeosmio.lockate.ui.routes.ServerScreenMode
import com.peppeosmio.lockate.ui.screens.connection_settings.ConnectionSettingsState
import com.peppeosmio.lockate.ui.screens.connection_settings.ConnectionSettingsViewModel
import com.peppeosmio.lockate.ui.screens.connection_settings.ServerEvents
import com.peppeosmio.lockate.ui.screens.connection_settings.ServerFields
import com.peppeosmio.lockate.ui.screens.join_anonymous_group.NewServerInvite
import com.peppeosmio.lockate.ui.screens.permissions.PermissionCards
import com.peppeosmio.lockate.ui.screens.permissions.PermissionsIntro
import com.peppeosmio.lockate.ui.screens.permissions.PermissionsViewModel
import com.peppeosmio.lockate.ui.screens.permissions.rememberPermissionRequest
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

private const val PAGES = 3
private const val PERMISSIONS_PAGE = 1
private const val SERVER_PAGE = 2

/**
 * The first launch, while this phone has no server: what Lockate is, the permissions it needs, and
 * the first server. The dots and the main button stay at the bottom while the pages slide; the
 * permissions can wait, since sharing asks for them again. With an [inviteLink] the server page is
 * the invite's, and connecting goes on to join.
 */
@Composable
fun OnboardingScreen(
    inviteLink: String?,
    navigateToHome: () -> Unit,
    navigateToJoin: (link: String) -> Unit,
    permissionsViewModel: PermissionsViewModel = koinViewModel(),
    serverViewModel: ConnectionSettingsViewModel = koinViewModel(),
    mapStyleService: MapStyleService = koinInject(),
) {
    val permissionsState by permissionsViewModel.state.collectAsState()
    val serverState by serverViewModel.state.collectAsState()
    // null until read, so the map never asks the default style of a phone that set its own
    val mapStyleUrls by mapStyleService.mapStyleUrls.collectAsState(initial = null)
    val pagerState = rememberPagerState { PAGES }
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var barHeight by remember { mutableStateOf(0.dp) }
    val density = LocalDensity.current

    LaunchedEffect(true) {
        permissionsViewModel.start(null)
        serverViewModel.load(ServerScreenMode.Add, connectionId = null)
    }
    // a link that isn't an invite leaves the server page as it is
    LaunchedEffect(inviteLink) {
        val invite = inviteLink?.let(InviteLink::parse) ?: return@LaunchedEffect
        serverViewModel.applyInvite(NewServerInvite(invite.server, inviteLink))
    }
    val requestPermission = rememberPermissionRequest(permissionsViewModel)
    ServerEvents(
        viewModel = serverViewModel,
        snackbarHostState = snackbarHostState,
        navigateToHome = navigateToHome,
        navigateToJoin = navigateToJoin,
        navigateBack = {},
    )
    serverState.dialogError?.let { ErrorDialog(it, onDismiss = serverViewModel::hideErrorDialog) }

    fun goTo(page: Int) = coroutineScope.launch { pagerState.animateScrollToPage(page) }
    BackHandler(enabled = pagerState.currentPage > 0) { goTo(pagerState.currentPage - 1) }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        // above the dots and the main button, which the scaffold doesn't know about
        snackbarHost = {
            SnackbarHost(snackbarHostState, Modifier.imePadding().padding(bottom = barHeight))
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).imePadding()) {
            HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
                when (page) {
                    0 -> WelcomePage(barHeight, mapStyleUrls)
                    PERMISSIONS_PAGE ->
                        ScrollingPage(barHeight) {
                            PermissionsIntro()
                            PermissionCards(
                                permissionsState,
                                requestPermission,
                                Modifier.padding(top = 16.dp),
                            )
                        }
                    else ->
                        ScrollingPage(barHeight, horizontal = 24.dp) {
                            ServerPage(serverState, serverViewModel)
                        }
                }
            }
            BottomBar(
                pagerState = pagerState,
                serverState = serverState,
                onNext = {
                    if (pagerState.currentPage == SERVER_PAGE) serverViewModel.connect()
                    else goTo(pagerState.currentPage + 1)
                },
                modifier =
                    Modifier.align(Alignment.BottomCenter).onSizeChanged {
                        barHeight = with(density) { it.height.toDp() }
                    },
            )
        }
    }
}

/** The map of a made-up group, with what Lockate is in a sheet over it */
@Composable
private fun WelcomePage(barHeight: Dp, mapStyleUrls: MapStyleUrls?) {
    var sheetHeight by remember { mutableStateOf(0.dp) }
    val density = LocalDensity.current
    Box(Modifier.fillMaxSize()) {
        mapStyleUrls?.let {
            WelcomeMap(
                Modifier.fillMaxSize(),
                styleUrls = it,
                bottomPadding = 360.dp,
                coveredHeight = sheetHeight,
            )
        }
        Surface(
            modifier =
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().onSizeChanged {
                    sheetHeight = with(density) { it.height.toDp() }
                },
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(
                modifier =
                    Modifier.padding(start = 24.dp, end = 24.dp, top = 32.dp, bottom = barHeight),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                AppMark()
                Text(
                    stringResource(R.string.onboarding_welcome_title),
                    style = MaterialTheme.typography.headlineLarge,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 20.dp),
                )
                Text(
                    stringResource(R.string.onboarding_welcome_text),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }
    }
}

/**
 * A page that scrolls between the status bar and the bottom bar, with a hairline over the bar while
 * there is more below
 */
@Composable
private fun ScrollingPage(
    barHeight: Dp,
    horizontal: Dp = 16.dp,
    content: @Composable () -> Unit,
) {
    val scrollState = rememberScrollState()
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Column(
            modifier =
                Modifier.weight(1f)
                    .verticalScroll(scrollState)
                    .padding(start = horizontal, end = horizontal, top = 24.dp, bottom = 16.dp)
        ) {
            content()
        }
        if (scrollState.canScrollForward) HorizontalDivider()
        Spacer(Modifier.height(barHeight))
    }
}

@Composable
private fun ServerPage(state: ConnectionSettingsState, viewModel: ConnectionSettingsViewModel) {
    Text(
        stringResource(R.string.onboarding_server_title),
        style = MaterialTheme.typography.headlineMedium,
    )
    Text(
        stringResource(
            if (state.inviteLink != null) R.string.settings_server_invite_notice
            else R.string.onboarding_server_text
        ),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp, bottom = 16.dp),
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { ServerFields(state, viewModel) }
}

@Composable
private fun BottomBar(
    pagerState: PagerState,
    serverState: ConnectionSettingsState,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val onServerPage = pagerState.currentPage == SERVER_PAGE
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        PageDots(current = pagerState.currentPage)
        Button(
            onClick = onNext,
            enabled = !(onServerPage && serverState.isWorking),
            modifier = Modifier.padding(top = 16.dp).fillMaxWidth().height(48.dp),
        ) {
            Text(
                stringResource(
                    when {
                        !onServerPage -> R.string.onboarding_next
                        serverState.isWorking -> R.string.settings_server_connecting
                        serverState.inviteLink != null -> R.string.settings_server_connect_join
                        else -> R.string.settings_server_connect
                    }
                )
            )
        }
    }
}

/** Where the first launch is: a dot per page, the current one stretched */
@Composable
private fun PageDots(current: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(PAGES) { page ->
            val width by animateDpAsState(if (page == current) 24.dp else 8.dp)
            val color by
                animateColorAsState(
                    if (page == current) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.outlineVariant
                )
            Box(
                Modifier.size(width = width, height = 8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(color)
            )
        }
    }
}
