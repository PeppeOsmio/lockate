package com.peppeosmio.lockate.ui.screens.history

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
import androidx.compose.ui.input.pointer.pointerInput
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
import com.peppeosmio.lockate.domain.history.NO_DATA_TIMEOUT
import com.peppeosmio.lockate.domain.history.TrackKind
import com.peppeosmio.lockate.domain.history.TrackSegment
import com.peppeosmio.lockate.domain.history.kindAt
import com.peppeosmio.lockate.domain.history.knownEntryAt
import com.peppeosmio.lockate.ui.composables.MemberAvatar
import com.peppeosmio.lockate.ui.screens.anonymous_group_details.MapPoint
import com.peppeosmio.lockate.ui.screens.anonymous_group_details.MemberMarker
import com.peppeosmio.lockate.ui.screens.anonymous_group_details.ProjectedAt
import com.peppeosmio.lockate.ui.theme.LocalMemberColorSlots
import com.peppeosmio.lockate.ui.theme.LockateTheme
import com.peppeosmio.lockate.ui.theme.memberColor
import kotlin.time.Duration
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import org.maplibre.compose.map.MapState

// the member list of the sheet scrolls past this height
private val MAX_TRACKS_HEIGHT = 220.dp
// the avatar and the gap before each bar
private val TRACK_INSET = 32.dp
private val TRACK_HEIGHT = 12.dp

/**
 * Each member's route in their colour, faded after [selectedTime]. A gap in the positions longer
 * than [NO_DATA_TIMEOUT] on the move has no data, and isn't drawn as if they had travelled it.
 */
@OptIn(ExperimentalTime::class)
@Composable
internal fun GroupRoutes(mapState: MapState, members: List<MemberDay>, selectedTime: Instant) {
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
                val color = colors.member(member.id, slots, member.isMe).color
                val offsets = points.map { (time, dp) -> time to Offset(dp.x.toPx(), dp.y.toPx()) }
                val gapEnds =
                    member.timeline.points.filter { it.isAfterGap }.map { it.time }.toSet()
                routeRuns(offsets, selectedTime) { a, b ->
                        b - a > NO_DATA_TIMEOUT || b in gapEnds
                    }
                    .map { RouteStroke(it, color) }
            }
        drawRoutes(strokes, halo, 4.dp)
    }
}

/**
 * The member where they were at [time]; faded while there is no data, from where they were last
 * seen, and not there at all before their first position of the day.
 */
@OptIn(ExperimentalTime::class)
@Composable
internal fun MemberAtTime(
    mapState: MapState,
    member: MemberDay,
    time: Instant,
    onClick: () -> Unit,
) {
    val points = member.timeline.points
    if (points.isEmpty() || time < points.first().time) return
    val isKnown = member.track.kindAt(time) != TrackKind.NoData
    val position = member.timeline.positionAt(time) ?: return
    ProjectedAt(mapState, position) { tip ->
        MemberMarker(
            tip = tip,
            member =
                MapPoint(
                    id = member.id,
                    name = member.name,
                    coordinates = position,
                    isFaded = !isKnown,
                    isMe = member.isMe,
                    isSelected = false,
                    activity =
                        (member.timeline.knownEntryAt(time) as? Move)?.activity
                            ?: UserActivity.Still,
                ),
            onClick = onClick,
            // the avatars and the colours of the time sheet say who is who, and labels would cover
            // each other and the places' names
            showName = false,
        )
    }
}

/** One bar per member on the same time line, with the selected time across all of them */
@OptIn(ExperimentalTime::class)
@Composable
internal fun Tracks(state: HistoryState, timeZone: TimeZone, onSelectTime: (Instant) -> Unit) {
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
    val color = memberColor(member.id, member.isMe).color
    Column(Modifier.padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MemberAvatar(
                name = member.name,
                memberId = member.id,
                isMe = member.isMe,
                size = 24.dp,
            )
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

/** The day: the member's colour while moving, a faint one while still, hatched without data */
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
    val noData = MaterialTheme.colorScheme.surfaceContainerHighest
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
                    TrackKind.NoData ->
                        drawNoData(noData, stripe, Offset(x0, 0f), Size(x1 - x0, size.height))
                }
            }
        }
    }
}

@Composable
internal fun GroupLegend() {
    val stripe = MaterialTheme.colorScheme.outlineVariant
    val noData = MaterialTheme.colorScheme.surfaceContainerHighest
    val grey = MaterialTheme.colorScheme.outline
    FlowRow(
        modifier = Modifier.padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        listOf(
                R.string.history_moving,
                R.string.history_still,
                R.string.history_no_data,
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
                                else -> drawNoData(noData, stripe, stripeSpacing = 4.dp)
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
