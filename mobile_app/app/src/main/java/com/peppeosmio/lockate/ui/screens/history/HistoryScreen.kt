package com.peppeosmio.lockate.ui.screens.history

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.domain.Coordinates
import com.peppeosmio.lockate.ui.composables.DayChips
import com.peppeosmio.lockate.ui.composables.FloatingTopBar
import com.peppeosmio.lockate.ui.composables.MemberAvatar
import com.peppeosmio.lockate.ui.screens.anonymous_group_details.PlacePin
import com.peppeosmio.lockate.ui.theme.LocalMemberColorSlots
import kotlin.time.ExperimentalTime
import kotlinx.datetime.TimeZone
import org.koin.compose.viewmodel.koinViewModel
import org.maplibre.compose.map.MaplibreMap

/**
 * One day on the map, with a time to scrub and play: everyone's routes in each member's colour, or
 * one member's in the colour of how they moved, also as a list. The menu chooses whose.
 */
@OptIn(ExperimentalTime::class)
@Composable
fun HistoryScreen(
    anonymousGroupInternalId: Long,
    memberId: String?,
    navigateBack: () -> Unit,
    navigateToNewPlace: (Coordinates) -> Unit,
    viewModel: HistoryViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsState()
    CompositionLocalProvider(LocalMemberColorSlots provides state.colorSlots) {
        val timeZone = remember { TimeZone.currentSystemDefault() }

        LaunchedEffect(anonymousGroupInternalId, memberId) {
            viewModel.load(anonymousGroupInternalId, memberId)
        }
        LifecycleResumeEffect(Unit) {
            viewModel.refreshPlaces()
            onPauseOrDispose {}
        }

        val selected = state.selected
        val title =
            when {
                selected == null && state.groupName.isEmpty() -> ""
                selected == null -> stringResource(R.string.history_group_title, state.groupName)
                selected.isMe -> stringResource(R.string.history_your_title)
                else -> stringResource(R.string.history_member_title, selected.name)
            }
        if (state.showList && selected != null) {
            BackHandler { viewModel.showList(false) }
            HistoryList(
                title = title,
                state = state,
                member = selected,
                timeZone = timeZone,
                onBack = { viewModel.showList(false) },
                onSelectDay = viewModel::selectDay,
                onAddPlace = navigateToNewPlace,
                onShowOnMap = viewModel::showOnMap,
                onRetry = viewModel::retry,
            )
        } else {
            HistoryMap(title, state, timeZone, navigateBack, viewModel)
        }
    }
}

@OptIn(ExperimentalTime::class)
@Composable
private fun HistoryMap(
    title: String,
    state: HistoryState,
    timeZone: TimeZone,
    onBack: () -> Unit,
    viewModel: HistoryViewModel,
) {
    val density = LocalDensity.current
    var sheetHeight by remember { mutableStateOf(0.dp) }
    val selected = state.selected
    val route =
        remember(state.members, state.selectedMemberId) {
            state.shown.flatMap { member -> member.timeline.points.map { it.coordinates } }
        }
    val mapState =
        rememberHistoryMapState(mapStyleUrls = state.mapStyleUrls, center = route.lastOrNull())
    FitRouteEffect(mapState, route, sheetHeight)

    Box(Modifier.fillMaxSize()) {
        MaplibreMap(modifier = Modifier.fillMaxSize(), state = mapState) {
            HistoryAttribution(sheetHeight)
        }
        state.places.forEach { place ->
            PlacePin(mapState, place, isSelected = false, onClick = {})
        }
        if (selected != null) {
            RouteOverlay(mapState, selected.timeline, state.selectedTime)
            SelectedMemberAtTime(mapState, selected, state.selectedTime)
        } else {
            GroupRoutes(mapState, state.members, state.selectedTime)
            state.members.forEach { member ->
                key(member.id) {
                    MemberAtTime(mapState, member, state.selectedTime) {
                        viewModel.selectMember(member.id)
                    }
                }
            }
        }
        Column(Modifier.statusBarsPadding().padding(top = 8.dp)) {
            FloatingTopBar(
                title = title,
                navigation = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.common_back),
                        )
                    }
                },
                modifier = Modifier.padding(horizontal = 12.dp),
                actions = { WhoseHistoryMenu(state, viewModel::selectMember) },
            )
            state.today?.let { today ->
                DayChips(
                    today = today,
                    selected = state.day ?: today,
                    onSelect = viewModel::selectDay,
                    modifier = Modifier.padding(top = 12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                )
            }
        }
        Surface(
            modifier =
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().onSizeChanged {
                    sheetHeight = with(density) { it.height.toDp() }
                },
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shadowElevation = 3.dp,
        ) {
            TimeSheet(state, timeZone, viewModel)
        }
    }
}

/** Everyone, or one member: the day and the time stay the same */
@Composable
private fun WhoseHistoryMenu(state: HistoryState, onSelect: (memberId: String?) -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    val selected = state.selected
    fun select(memberId: String?) {
        isOpen = false
        onSelect(memberId)
    }
    Box {
        IconButton(onClick = { isOpen = true }) {
            Icon(
                painterResource(R.drawable.baseline_group_24),
                contentDescription = stringResource(R.string.history_whose),
            )
        }
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            WhoseHistoryItem(
                name = stringResource(R.string.history_whole_group),
                isSelected = selected == null,
                onClick = { select(null) },
            ) {
                Icon(painterResource(R.drawable.baseline_group_24), contentDescription = null)
            }
            state.members.forEach { member ->
                WhoseHistoryItem(
                    name =
                        if (member.isMe) stringResource(R.string.history_member_you, member.name)
                        else member.name,
                    isSelected = member.id == selected?.id,
                    onClick = { select(member.id) },
                ) {
                    MemberAvatar(
                        name = member.name,
                        memberId = member.id,
                        isMe = member.isMe,
                        size = 24.dp,
                    )
                }
            }
        }
    }
}

@Composable
private fun WhoseHistoryItem(
    name: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
) {
    DropdownMenuItem(
        modifier = Modifier.semantics { this.selected = isSelected },
        leadingIcon = icon,
        text = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        trailingIcon =
            if (isSelected) {
                { Icon(Icons.Default.Check, contentDescription = null) }
            } else null,
        onClick = onClick,
    )
}

@OptIn(ExperimentalTime::class)
@Composable
private fun TimeSheet(state: HistoryState, timeZone: TimeZone, viewModel: HistoryViewModel) {
    val selected = state.selected
    Column(Modifier.navigationBarsPadding().padding(horizontal = 16.dp)) {
        Box(Modifier.fillMaxWidth().padding(top = 10.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier.size(width = 32.dp, height = 4.dp)
                    .background(
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                        CircleShape,
                    )
            )
        }
        if (state.isLoading) {
            Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Column
        }
        state.loadError?.let { error ->
            LoadFailedRow(error, viewModel::retry)
            return@Column
        }
        if (state.activeSpan == null) {
            Text(
                if (state.isToday) stringResource(R.string.history_empty_today)
                else stringResource(R.string.history_empty_day),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 32.dp),
            )
            KeptFor()
            return@Column
        }
        PlaybackRow(
            state = state,
            timeZone = timeZone,
            onTogglePlay = viewModel::togglePlay,
            onCycleSpeed = viewModel::cycleSpeed,
        )
        if (selected != null) {
            DoingLine(selected.timeline, state.selectedTime, timeZone)
            ActivityBar(state, selected.timeline, timeZone, viewModel::selectTime)
            MemberLegend()
            HorizontalDivider(Modifier.padding(top = 16.dp))
            SummaryRow(selected.timeline, onShowList = { viewModel.showList(true) })
        } else {
            Tracks(state, timeZone, viewModel::selectTime)
            GroupLegend()
            KeptFor(Modifier.padding(top = 12.dp))
        }
    }
}

/** The selected time, the playback speed and play */
@OptIn(ExperimentalTime::class)
@Composable
private fun PlaybackRow(
    state: HistoryState,
    timeZone: TimeZone,
    onTogglePlay: () -> Unit,
    onCycleSpeed: () -> Unit,
) {
    Row(
        modifier =
            Modifier.padding(top = 8.dp, bottom = if (state.selected == null) 8.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            clockTime(state.selectedTime, timeZone),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.weight(1f),
        )
        val speedDescription = stringResource(R.string.history_playback_speed, state.speed)
        OutlinedButton(
            onClick = onCycleSpeed,
            modifier = Modifier.height(32.dp).semantics { contentDescription = speedDescription },
            contentPadding = PaddingValues(horizontal = 12.dp),
        ) {
            Text("×${state.speed}", style = MaterialTheme.typography.labelLarge)
        }
        FilledIconButton(onClick = onTogglePlay, modifier = Modifier.size(48.dp)) {
            if (state.isPlaying) {
                Icon(
                    painterResource(R.drawable.baseline_pause_24),
                    contentDescription = stringResource(R.string.history_pause),
                )
            } else {
                Icon(
                    Icons.Filled.PlayArrow,
                    contentDescription = stringResource(R.string.history_play_day),
                )
            }
        }
    }
}
