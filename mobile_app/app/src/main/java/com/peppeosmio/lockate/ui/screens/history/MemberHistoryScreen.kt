package com.peppeosmio.lockate.ui.screens.history

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.domain.Coordinates
import com.peppeosmio.lockate.domain.UserActivity
import com.peppeosmio.lockate.domain.history.DayTimeline
import com.peppeosmio.lockate.domain.history.Move
import com.peppeosmio.lockate.domain.history.Stay
import com.peppeosmio.lockate.domain.history.TimelineEntry
import com.peppeosmio.lockate.ui.composables.DayChips
import com.peppeosmio.lockate.ui.composables.FloatingTopBar
import com.peppeosmio.lockate.ui.composables.badgeIcon
import com.peppeosmio.lockate.ui.screens.anonymous_group_details.MapPoint
import com.peppeosmio.lockate.ui.screens.anonymous_group_details.MemberMarker
import com.peppeosmio.lockate.ui.screens.anonymous_group_details.PlacePin
import com.peppeosmio.lockate.ui.theme.LocalMemberColorSlots
import com.peppeosmio.lockate.ui.theme.LockateTheme
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import org.koin.compose.viewmodel.koinViewModel
import org.maplibre.compose.map.MapState
import org.maplibre.compose.map.MaplibreMap

/** One member's day: the route on the map with a time to scrub and play, or the day as a list */
@OptIn(ExperimentalTime::class)
@Composable
fun MemberHistoryScreen(
    anonymousGroupInternalId: Long,
    memberId: String,
    navigateBack: () -> Unit,
    navigateToNewPlace: (Coordinates) -> Unit,
    navigateToGroupHistory: () -> Unit,
    viewModel: MemberHistoryViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsState()
    CompositionLocalProvider(LocalMemberColorSlots provides state.colorSlots) {
        val snackbarHostState = remember { SnackbarHostState() }
        val timeZone = remember { TimeZone.currentSystemDefault() }

        LaunchedEffect(anonymousGroupInternalId, memberId) {
            viewModel.load(anonymousGroupInternalId, memberId)
        }
        LifecycleResumeEffect(Unit) {
            viewModel.refreshPlaces()
            onPauseOrDispose {}
        }
        LaunchedEffect(Unit) {
            viewModel.snackbarEvents.collect { snackbarHostState.showSnackbar(it.text) }
        }
        BackHandler(enabled = state.showList) { viewModel.showList(false) }

        val title = if (state.isMe) "Your history" else "${state.memberName}'s history"
        Box(Modifier.fillMaxSize()) {
            if (state.showList) {
                HistoryList(
                    title = title,
                    state = state,
                    timeZone = timeZone,
                    onBack = { viewModel.showList(false) },
                    onSelectDay = viewModel::selectDay,
                    onAddPlace = navigateToNewPlace,
                    onShowOnMap = viewModel::showOnMap,
                )
            } else {
                HistoryMap(
                    title = title,
                    state = state,
                    timeZone = timeZone,
                    onBack = navigateBack,
                    onSelectDay = viewModel::selectDay,
                    onSelectTime = viewModel::selectTime,
                    onTogglePlay = viewModel::togglePlay,
                    onShowList = { viewModel.showList(true) },
                    onShowGroup = navigateToGroupHistory,
                )
            }
            SnackbarHost(snackbarHostState, Modifier.align(Alignment.BottomCenter))
        }
    }
}

@OptIn(ExperimentalTime::class)
@Composable
private fun HistoryMap(
    title: String,
    state: MemberHistoryState,
    timeZone: TimeZone,
    onBack: () -> Unit,
    onSelectDay: (kotlinx.datetime.LocalDate) -> Unit,
    onSelectTime: (Instant) -> Unit,
    onTogglePlay: () -> Unit,
    onShowList: () -> Unit,
    onShowGroup: () -> Unit,
) {
    val density = LocalDensity.current
    var sheetHeight by remember { mutableStateOf(0.dp) }
    val mapState =
        rememberHistoryMapState(
            mapStyleUrls = state.mapStyleUrls,
            center = state.timeline.points.lastOrNull()?.coordinates,
        )
    val route = remember(state.timeline) { state.timeline.points.map { it.coordinates } }
    FitRouteEffect(mapState, route, sheetHeight)

    Box(Modifier.fillMaxSize()) {
        MaplibreMap(modifier = Modifier.fillMaxSize(), state = mapState) {
            HistoryAttribution(sheetHeight)
        }
        state.places.forEach { place ->
            PlacePin(mapState, place, isSelected = false, onClick = {})
        }
        RouteOverlay(mapState, state.timeline, state.selectedTime)
        state.timeline.positionAt(state.selectedTime)?.let { position ->
            ProjectedAt(mapState, position) { tip ->
                MemberMarker(
                    tip = tip,
                    member =
                        MapPoint(
                            id = state.memberId,
                            name = state.memberName,
                            coordinates = position,
                            isOld = false,
                            isSelected = true,
                            activity =
                                (state.timeline.entryAt(state.selectedTime) as? Move)?.activity
                                    ?: UserActivity.Still,
                        ),
                    onClick = {},
                )
            }
        }
        Column(Modifier.statusBarsPadding().padding(top = 8.dp)) {
            FloatingTopBar(
                title = title,
                navigation = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                modifier = Modifier.padding(horizontal = 12.dp),
                actions = {
                    IconButton(onClick = onShowGroup) {
                        Icon(
                            painterResource(R.drawable.baseline_group_24),
                            contentDescription = "Whole group",
                        )
                    }
                },
            )
            state.today?.let { today ->
                DayChips(
                    today = today,
                    selected = state.day ?: today,
                    onSelect = onSelectDay,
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
            TimeSheet(
                state = state,
                timeZone = timeZone,
                onSelectTime = onSelectTime,
                onTogglePlay = onTogglePlay,
                onShowList = onShowList,
            )
        }
    }
}

/**
 * The day's moves in their activity's colour, faded after [selectedTime], and a ring on every stop
 * outside the places.
 */
@OptIn(ExperimentalTime::class)
@Composable
private fun RouteOverlay(mapState: MapState, timeline: DayTimeline, selectedTime: Instant) {
    val colors = LockateTheme.colors
    val halo = MaterialTheme.colorScheme.surface
    val projected by
        remember(mapState.cameraPosition, timeline) {
            derivedStateOf {
                timeline.entries.map { entry ->
                    when (entry) {
                        is Move ->
                            entry.path.mapNotNull { point ->
                                mapState
                                    .screenLocationFromPosition(
                                        point.coordinates.toMapLibreComposePosition()
                                    )
                                    ?.let { point.time to it }
                            }
                        is Stay ->
                            listOfNotNull(
                                mapState
                                    .screenLocationFromPosition(
                                        entry.center.toMapLibreComposePosition()
                                    )
                                    ?.let { entry.start to it }
                            )
                    }
                }
            }
        }
    Canvas(Modifier.fillMaxSize()) {
        timeline.entries.zip(projected).forEach { (entry, points) ->
            val offsets = points.map { (time, dp) -> time to Offset(dp.x.toPx(), dp.y.toPx()) }
            when (entry) {
                is Move -> {
                    if (offsets.size < 2) return@forEach
                    val color = colors.activity(entry.activity)
                    offsets.zipWithNext().forEach { (a, b) ->
                        val alpha = if (b.first <= selectedTime) 1f else FUTURE_ALPHA
                        drawLine(
                            halo.copy(alpha = alpha),
                            a.second,
                            b.second,
                            9.dp.toPx(),
                            StrokeCap.Round,
                        )
                        drawLine(
                            color.copy(alpha = alpha),
                            a.second,
                            b.second,
                            5.dp.toPx(),
                            StrokeCap.Round,
                        )
                    }
                }
                is Stay -> {
                    if (entry.place != null) return@forEach
                    val center = offsets.firstOrNull()?.second ?: return@forEach
                    val alpha = if (entry.start <= selectedTime) 1f else FUTURE_ALPHA
                    drawCircle(halo.copy(alpha = alpha), 7.dp.toPx(), center)
                    drawCircle(
                        colors.still.copy(alpha = alpha),
                        7.dp.toPx(),
                        center,
                        style = Stroke(3.dp.toPx()),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalTime::class)
@Composable
private fun TimeSheet(
    state: MemberHistoryState,
    timeZone: TimeZone,
    onSelectTime: (Instant) -> Unit,
    onTogglePlay: () -> Unit,
    onShowList: () -> Unit,
) {
    val timeline = state.timeline
    val entry = timeline.entryAt(state.selectedTime)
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
        if (timeline.points.isEmpty()) {
            Text(
                if (state.isToday) "No positions saved today yet"
                else "No positions saved this day",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 32.dp),
            )
            KeptFor()
            return@Column
        }
        Row(
            modifier = Modifier.padding(top = 10.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    clockTime(state.selectedTime, timeZone),
                    style = MaterialTheme.typography.titleLarge,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val activity = (entry as? Move)?.activity
                    activity?.badgeIcon()?.let { icon ->
                        Icon(
                            painterResource(icon),
                            contentDescription = null,
                            tint = LockateTheme.colors.activity(activity),
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        doingLine(timeline, entry, timeZone),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            FilledIconButton(onClick = onTogglePlay, modifier = Modifier.size(48.dp)) {
                if (state.isPlaying) {
                    Icon(
                        painterResource(R.drawable.baseline_pause_24),
                        contentDescription = "Pause",
                    )
                } else {
                    Icon(Icons.Filled.PlayArrow, contentDescription = "Play the day")
                }
            }
        }
        ActivityBar(state, timeZone, onSelectTime)
        Legend()
        HorizontalDivider(Modifier.padding(top = 16.dp))
        Row(
            modifier =
                Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = onShowList),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(summaryLine(timeline), style = MaterialTheme.typography.bodyLarge)
                Text(
                    "${formatDuration(timeline.movingDuration)} moving",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                "See as list",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/** The day as a bar coloured by activity, with the selected time on it; drag or tap to move it */
@OptIn(ExperimentalTime::class)
@Composable
private fun ActivityBar(
    state: MemberHistoryState,
    timeZone: TimeZone,
    onSelectTime: (Instant) -> Unit,
) {
    val start = state.dayStart
    val span = state.dayEnd - start
    if (!span.isPositive()) return
    val colors = LockateTheme.colors
    val empty = MaterialTheme.colorScheme.surfaceContainerHighest
    val cursor = MaterialTheme.colorScheme.onSurface
    val cursorRing = MaterialTheme.colorScheme.surfaceContainerLow
    fun fractionOf(time: Instant) = ((time - start) / span).toFloat().coerceIn(0f, 1f)
    val selectedFraction = fractionOf(state.selectedTime)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = maxWidth
        fun timeAt(x: Float) =
            start + span * (x / constraints.maxWidth).toDouble().coerceIn(0.0, 1.0)
        Canvas(
            Modifier.fillMaxWidth()
                .height(40.dp)
                .semantics {
                    contentDescription = "Time of day"
                    stateDescription = clockTime(state.selectedTime, timeZone)
                    progressBarRangeInfo = ProgressBarRangeInfo(selectedFraction, 0f..1f)
                    setProgress { fraction ->
                        onSelectTime(start + span * fraction.toDouble())
                        true
                    }
                }
                .pointerInput(start, span) { detectTapGestures { onSelectTime(timeAt(it.x)) } }
                .pointerInput(start, span) {
                    detectHorizontalDragGestures { change, _ ->
                        onSelectTime(timeAt(change.position.x))
                    }
                }
        ) {
            val top = 10.dp.toPx()
            val barHeight = 20.dp.toPx()
            val radius = androidx.compose.ui.geometry.CornerRadius(barHeight / 2)
            val clip =
                Path().apply {
                    addRoundRect(
                        androidx.compose.ui.geometry.RoundRect(
                            0f,
                            top,
                            size.width,
                            top + barHeight,
                            radius,
                        )
                    )
                }
            clipPath(clip) {
                drawRect(
                    empty,
                    Offset(0f, top),
                    androidx.compose.ui.geometry.Size(size.width, barHeight),
                )
                state.timeline.entries.forEach { entry ->
                    val x0 = fractionOf(entry.start) * size.width
                    // a stay of a minute still shows
                    val x1 = maxOf(fractionOf(entry.end) * size.width, x0 + 2.dp.toPx())
                    drawRect(
                        entryColor(entry, colors),
                        Offset(x0, top),
                        androidx.compose.ui.geometry.Size(x1 - x0, barHeight),
                    )
                }
            }
            val x = selectedFraction * size.width
            drawLine(
                cursorRing,
                Offset(x, 0f),
                Offset(x, size.height),
                8.dp.toPx(),
                StrokeCap.Round,
            )
            drawLine(cursor, Offset(x, 0f), Offset(x, size.height), 4.dp.toPx(), StrokeCap.Round)
        }
        HourLabels(
            dayStart = state.dayStart,
            dayEnd = state.dayEnd,
            isToday = state.isToday,
            timeZone = timeZone,
            width = width,
            modifier = Modifier.padding(top = 40.dp),
        )
    }
}

private fun entryColor(
    entry: TimelineEntry,
    colors: com.peppeosmio.lockate.ui.theme.LockateColors,
): Color =
    when (entry) {
        is Move -> colors.activity(entry.activity)
        is Stay -> colors.still.copy(alpha = 0.5f)
    }

@Composable
private fun Legend() {
    val colors = LockateTheme.colors
    Row(
        modifier = Modifier.padding(top = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        listOf(
                "Still" to colors.still,
                UserActivity.OnFoot.moveLabel to colors.onFoot,
                UserActivity.OnBicycle.moveLabel to colors.onBicycle,
                UserActivity.InVehicle.moveLabel to colors.inVehicle,
            )
            .forEach { (label, color) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).background(color, CircleShape))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        label,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
    }
}

@Composable
internal fun KeptFor(modifier: Modifier = Modifier) {
    Text(
        "History is kept for 7 days",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.fillMaxWidth().padding(bottom = 20.dp),
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
    )
}
