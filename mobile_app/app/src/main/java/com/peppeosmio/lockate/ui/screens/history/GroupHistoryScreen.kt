package com.peppeosmio.lockate.ui.screens.history

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.domain.UserActivity
import com.peppeosmio.lockate.domain.history.Move
import com.peppeosmio.lockate.domain.history.SHARING_TIMEOUT
import com.peppeosmio.lockate.domain.history.TrackKind
import com.peppeosmio.lockate.domain.history.TrackSegment
import com.peppeosmio.lockate.domain.history.kindAt
import com.peppeosmio.lockate.ui.composables.DayChips
import com.peppeosmio.lockate.ui.composables.FloatingTopBar
import com.peppeosmio.lockate.ui.composables.MemberAvatar
import com.peppeosmio.lockate.ui.screens.anonymous_group_details.MapPoint
import com.peppeosmio.lockate.ui.screens.anonymous_group_details.MemberMarker
import com.peppeosmio.lockate.ui.screens.anonymous_group_details.PlacePin
import com.peppeosmio.lockate.ui.theme.LocalMemberColorSlots
import com.peppeosmio.lockate.ui.theme.LockateTheme
import com.peppeosmio.lockate.ui.theme.memberColor
import kotlin.time.Duration
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import org.koin.compose.viewmodel.koinViewModel
import org.maplibre.compose.map.MapState
import org.maplibre.compose.map.MaplibreMap

// the member list of the sheet scrolls past this height
private val MAX_TRACKS_HEIGHT = 220.dp
// the avatar and the gap before each bar
private val TRACK_INSET = 32.dp
private val TRACK_HEIGHT = 12.dp

/** Everyone's day on one map and one time line: routes in each member's colour, played together */
@OptIn(ExperimentalTime::class)
@Composable
fun GroupHistoryScreen(
    anonymousGroupInternalId: Long,
    navigateBack: () -> Unit,
    viewModel: GroupHistoryViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsState()
    CompositionLocalProvider(LocalMemberColorSlots provides state.colorSlots) {
        val snackbarHostState = remember { SnackbarHostState() }
        val context = LocalContext.current
        val timeZone = remember { TimeZone.currentSystemDefault() }
        val density = LocalDensity.current
        var sheetHeight by remember { mutableStateOf(0.dp) }

        LaunchedEffect(anonymousGroupInternalId) { viewModel.load(anonymousGroupInternalId) }
        LaunchedEffect(Unit) {
            viewModel.snackbarEvents.collect {
                snackbarHostState.showSnackbar(it.text.resolve(context))
            }
        }

        val mapState =
            rememberHistoryMapState(
                mapStyleUrls = state.mapStyleUrls,
                center =
                    state.members
                        .firstNotNullOfOrNull { it.timeline.points.lastOrNull() }
                        ?.coordinates,
            )
        val route =
            remember(state.members) {
                state.members.flatMap { member -> member.timeline.points.map { it.coordinates } }
            }
        FitRouteEffect(mapState, route, sheetHeight)

        Box(Modifier.fillMaxSize()) {
            MaplibreMap(modifier = Modifier.fillMaxSize(), state = mapState) {
                HistoryAttribution(sheetHeight)
            }
            state.places.forEach { place ->
                PlacePin(mapState, place, isSelected = false, onClick = {})
            }
            GroupRoutes(mapState, state.members, state.selectedTime)
            state.members.forEach { member ->
                key(member.id) { MemberAtTime(mapState, member, state.selectedTime) }
            }
            Column(Modifier.statusBarsPadding().padding(top = 8.dp)) {
                FloatingTopBar(
                    title = stringResource(R.string.history_group_title, state.groupName),
                    navigation = {
                        IconButton(onClick = navigateBack) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.common_back),
                            )
                        }
                    },
                    modifier = Modifier.padding(horizontal = 12.dp),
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
                GroupTimeSheet(
                    state = state,
                    timeZone = timeZone,
                    onSelectTime = viewModel::selectTime,
                    onTogglePlay = viewModel::togglePlay,
                    onCycleSpeed = viewModel::cycleSpeed,
                    onRetry = viewModel::retryDay,
                )
            }
            SnackbarHost(snackbarHostState, Modifier.align(Alignment.BottomCenter))
        }
    }
}

/**
 * Each member's route in their colour, faded after [selectedTime]. A gap in the positions longer
 * than [SHARING_TIMEOUT] is time not sharing, and isn't drawn as if they had travelled it.
 */
@OptIn(ExperimentalTime::class)
@Composable
private fun GroupRoutes(mapState: MapState, members: List<MemberDay>, selectedTime: Instant) {
    val halo = MaterialTheme.colorScheme.surface
    val colors = LockateTheme.colors
    val slots = LocalMemberColorSlots.current
    val projected by
        remember(mapState.cameraPosition, members) {
            derivedStateOf {
                members.map { member ->
                    member.timeline.points.mapNotNull { point ->
                        mapState
                            .screenLocationFromPosition(
                                point.coordinates.toMapLibreComposePosition()
                            )
                            ?.let { point.time to it }
                    }
                }
            }
        }
    Canvas(Modifier.fillMaxSize()) {
        val strokes =
            members.zip(projected).flatMap { (member, points) ->
                val color = colors.member(member.id, slots).color
                val offsets = points.map { (time, dp) -> time to Offset(dp.x.toPx(), dp.y.toPx()) }
                routeRuns(offsets, selectedTime) { a, b -> b - a > SHARING_TIMEOUT }
                    .map { RouteStroke(it, color) }
            }
        drawRoutes(strokes, halo, 4.dp)
    }
}

/**
 * The member where they were at [time]; faded while they weren't sharing, from where they were last
 * seen, and not there at all before their first position of the day.
 */
@OptIn(ExperimentalTime::class)
@Composable
private fun MemberAtTime(mapState: MapState, member: MemberDay, time: Instant) {
    val points = member.timeline.points
    if (points.isEmpty() || time < points.first().time) return
    val isSharing = member.track.kindAt(time) != TrackKind.NotSharing
    val position =
        (if (isSharing) member.timeline.positionAt(time)
        else points.lastOrNull { it.time <= time }?.coordinates) ?: return
    ProjectedAt(mapState, position) { tip ->
        MemberMarker(
            tip = tip,
            member =
                MapPoint(
                    id = member.id,
                    name = member.name,
                    coordinates = position,
                    isOld = !isSharing,
                    isSelected = false,
                    activity =
                        (member.timeline.entryAt(time) as? Move)?.activity ?: UserActivity.Still,
                ),
            onClick = {},
            // the avatars and the colours of the time sheet say who is who, and labels would cover
            // each other and the places' names
            showName = false,
        )
    }
}

@OptIn(ExperimentalTime::class)
@Composable
private fun GroupTimeSheet(
    state: GroupHistoryState,
    timeZone: TimeZone,
    onSelectTime: (Instant) -> Unit,
    onTogglePlay: () -> Unit,
    onCycleSpeed: () -> Unit,
    onRetry: () -> Unit,
) {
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
        if (state.loadFailed) {
            LoadFailedRow(onRetry)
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
        Row(
            modifier = Modifier.padding(top = 8.dp, bottom = 8.dp),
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
                modifier =
                    Modifier.height(32.dp).semantics { contentDescription = speedDescription },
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
        Tracks(state, timeZone, onSelectTime)
        Legend()
        KeptFor(Modifier.padding(top = 12.dp))
    }
}

/** One bar per member on the same time line, with the selected time across all of them */
@OptIn(ExperimentalTime::class)
@Composable
private fun Tracks(state: GroupHistoryState, timeZone: TimeZone, onSelectTime: (Instant) -> Unit) {
    val start = state.dayStart
    val span = state.dayEnd - start
    if (!span.isPositive()) return
    val timeOfDay = stringResource(R.string.history_time_of_day)
    val cursor = MaterialTheme.colorScheme.onSurface
    val cursorRing = MaterialTheme.colorScheme.surfaceContainerLow
    val fraction = ((state.selectedTime - start) / span).toFloat().coerceIn(0f, 1f)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val barWidth = maxWidth - TRACK_INSET
        Column {
            Box(Modifier.heightIn(max = MAX_TRACKS_HEIGHT).verticalScroll(rememberScrollState())) {
                Column {
                    state.members.forEach { member ->
                        MemberTrack(member, state.selectedTime, start, span)
                    }
                }
                Canvas(
                    Modifier.matchParentSize()
                        .semantics {
                            contentDescription = timeOfDay
                            stateDescription = clockTime(state.selectedTime, timeZone)
                            progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                            setProgress { value ->
                                onSelectTime(start + span * value.toDouble())
                                true
                            }
                        }
                        .pointerInput(start, span) {
                            val inset = TRACK_INSET.toPx()
                            fun timeAt(x: Float) =
                                start +
                                    span *
                                        ((x - inset) / (size.width - inset))
                                            .toDouble()
                                            .coerceIn(0.0, 1.0)
                            detectTapGestures { onSelectTime(timeAt(it.x)) }
                        }
                        .pointerInput(start, span) {
                            val inset = TRACK_INSET.toPx()
                            detectHorizontalDragGestures { change, _ ->
                                val value = ((change.position.x - inset) / (size.width - inset))
                                onSelectTime(start + span * value.toDouble().coerceIn(0.0, 1.0))
                            }
                        }
                ) {
                    val x = TRACK_INSET.toPx() + fraction * (size.width - TRACK_INSET.toPx())
                    drawLine(
                        cursorRing,
                        Offset(x, 0f),
                        Offset(x, size.height),
                        7.dp.toPx(),
                        StrokeCap.Round,
                    )
                    drawLine(
                        cursor,
                        Offset(x, 0f),
                        Offset(x, size.height),
                        3.dp.toPx(),
                        StrokeCap.Round,
                    )
                }
            }
            HourLabels(
                dayStart = state.dayStart,
                dayEnd = state.dayEnd,
                isToday = state.isToday,
                timeZone = timeZone,
                width = barWidth,
                modifier = Modifier.padding(start = TRACK_INSET, top = 2.dp),
            )
        }
    }
}

@OptIn(ExperimentalTime::class)
@Composable
private fun MemberTrack(member: MemberDay, time: Instant, start: Instant, span: Duration) {
    val color = memberColor(member.id).color
    Column(Modifier.padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MemberAvatar(name = member.name, memberId = member.id, size = 24.dp)
            Spacer(Modifier.width(8.dp))
            Text(
                if (member.isMe) stringResource(R.string.history_member_you, member.name)
                else member.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
            Text(
                " · ${statusAt(member, time).asString()}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        TrackBar(
            track = member.track,
            color = color,
            start = start,
            span = span,
            modifier = Modifier.padding(start = TRACK_INSET, top = 6.dp),
        )
    }
}

/** The day: the member's colour while moving, a faint one while still, hatched while not sharing */
@OptIn(ExperimentalTime::class)
@Composable
private fun TrackBar(
    track: List<TrackSegment>,
    color: Color,
    start: Instant,
    span: Duration,
    modifier: Modifier = Modifier,
) {
    val still = color.copy(alpha = 0.22f)
    val notSharing = MaterialTheme.colorScheme.surfaceContainerHighest
    val stripe = MaterialTheme.colorScheme.outlineVariant
    Canvas(modifier.fillMaxWidth().height(TRACK_HEIGHT)) {
        val rounded =
            Path().apply {
                addRoundRect(
                    RoundRect(0f, 0f, size.width, size.height, CornerRadius(size.height / 2))
                )
            }
        clipPath(rounded) {
            track.forEach { segment ->
                val x0 = ((segment.start - start) / span).toFloat() * size.width
                val x1 = ((segment.end - start) / span).toFloat() * size.width
                when (segment.kind) {
                    // a few minutes of travel still show
                    TrackKind.Moving ->
                        drawRect(
                            color,
                            Offset(x0, 0f),
                            Size(maxOf(x1 - x0, 2.dp.toPx()), size.height),
                        )
                    TrackKind.Still -> drawRect(still, Offset(x0, 0f), Size(x1 - x0, size.height))
                    TrackKind.NotSharing -> {
                        drawRect(notSharing, Offset(x0, 0f), Size(x1 - x0, size.height))
                        clipRect(x0, 0f, x1, size.height) {
                            var x = x0 - size.height
                            while (x < x1) {
                                drawLine(
                                    stripe,
                                    Offset(x, size.height),
                                    Offset(x + size.height, 0f),
                                    2.dp.toPx(),
                                )
                                x += 6.dp.toPx()
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Legend() {
    val stripe = MaterialTheme.colorScheme.outlineVariant
    val notSharing = MaterialTheme.colorScheme.surfaceContainerHighest
    val grey = MaterialTheme.colorScheme.outline
    Row(
        modifier = Modifier.padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        listOf(
                R.string.history_moving,
                R.string.history_still,
                R.string.history_not_sharing,
            )
            .forEachIndexed { i, label ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Canvas(Modifier.size(width = 16.dp, height = 8.dp)) {
                        val rounded =
                            Path().apply {
                                addRoundRect(
                                    RoundRect(
                                        0f,
                                        0f,
                                        size.width,
                                        size.height,
                                        CornerRadius(size.height / 2),
                                    )
                                )
                            }
                        clipPath(rounded) {
                            when (i) {
                                0 -> drawRect(grey)
                                1 -> drawRect(grey.copy(alpha = 0.22f))
                                else -> {
                                    drawRect(notSharing)
                                    var x = -size.height
                                    while (x < size.width) {
                                        drawLine(
                                            stripe,
                                            Offset(x, size.height),
                                            Offset(x + size.height, 0f),
                                            2.dp.toPx(),
                                        )
                                        x += 4.dp.toPx()
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        stringResource(label),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
    }
}
