package com.peppeosmio.lockate.ui.screens.history

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.domain.Coordinates
import com.peppeosmio.lockate.domain.history.Move
import com.peppeosmio.lockate.domain.history.Stay
import com.peppeosmio.lockate.ui.composables.DayChips
import com.peppeosmio.lockate.ui.composables.badgeIcon
import com.peppeosmio.lockate.ui.theme.LockateTheme
import com.peppeosmio.lockate.ui.theme.memberColor
import com.peppeosmio.lockate.utils.UiText
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

private val TIME_COLUMN_WIDTH = 44.dp
private val STAY_ICON_SIZE = 40.dp
private val STAY_GAP = 12.dp

/** The day as places, stops and the moves between them, in order */
@OptIn(ExperimentalTime::class)
@Composable
internal fun HistoryList(
    title: String,
    state: HistoryState,
    member: MemberDay,
    timeZone: TimeZone,
    onBack: () -> Unit,
    onSelectDay: (LocalDate) -> Unit,
    onAddPlace: (Coordinates) -> Unit,
    onShowOnMap: (Instant) -> Unit,
    onRetry: () -> Unit,
) {
    val timeline = member.timeline
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(
                Modifier.height(64.dp).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.history_back_to_map),
                    )
                }
                Text(
                    title,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
            state.today?.let { today ->
                DayChips(today = today, selected = state.day ?: today, onSelect = onSelectDay)
            }
            if (state.isLoading) {
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                return@Column
            }
            state.loadError?.let { error ->
                LoadFailedRow(
                    error,
                    onRetry,
                    Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
                return@Column
            }
            LazyColumn(Modifier.weight(1f).padding(top = 12.dp)) {
                if (timeline.entries.isEmpty()) {
                    item {
                        Text(
                            if (state.isToday) stringResource(R.string.history_empty_today)
                            else stringResource(R.string.history_empty_day),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                } else {
                    item {
                        Row(
                            Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            StatCard(
                                formatDistance(timeline.distanceMeters).asString(),
                                stringResource(R.string.history_travelled),
                                Modifier.weight(1f),
                            )
                            StatCard(
                                formatDuration(timeline.movingDuration).asString(),
                                stringResource(R.string.history_moving_label),
                                Modifier.weight(1f),
                            )
                        }
                    }
                }
                items(timeline.entries) { entry ->
                    val index = timeline.entries.indexOf(entry)
                    // today ends now
                    val isGoingOn = state.isToday && timeline.isGoingOn(entry, state.dayEnd)
                    when (entry) {
                        is Stay ->
                            StayRow(
                                stay = entry,
                                time = if (index == 0) "" else clockTime(entry.start, timeZone),
                                line = stayLine(timeline, entry, isGoingOn, timeZone),
                                isFirst = index == 0,
                                isLast = index == timeline.entries.lastIndex,
                                isNow = isGoingOn,
                                nowRing = memberColor(member.id, member.isMe).color,
                                onAddPlace = { onAddPlace(entry.center) },
                                onShowOnMap = { onShowOnMap(entry.start) },
                            )
                        is Move -> MoveRow(entry, clockTime(entry.start, timeZone))
                    }
                }
            }
            KeptFor(Modifier.padding(top = 8.dp))
        }
    }
}

@Composable
private fun StatCard(value: String, label: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .background(MaterialTheme.colorScheme.surfaceContainerLow, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(value, style = MaterialTheme.typography.titleLarge)
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun TimeColumn(time: String) {
    Text(
        time,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.End,
        modifier = Modifier.width(TIME_COLUMN_WIDTH),
    )
}

@OptIn(ExperimentalTime::class)
@Composable
private fun StayRow(
    stay: Stay,
    time: String,
    line: UiText,
    isFirst: Boolean,
    isLast: Boolean,
    isNow: Boolean,
    nowRing: Color,
    onAddPlace: () -> Unit,
    onShowOnMap: () -> Unit,
) {
    val rail = MaterialTheme.colorScheme.outlineVariant
    Row(Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(end = 16.dp)) {
        Box(Modifier.padding(top = 22.dp)) { TimeColumn(time) }
        Box(
            Modifier.width(STAY_ICON_SIZE + STAY_GAP * 2)
                .fillMaxHeight()
                .rail(rail, isFirst, isLast)
        ) {
            Box(
                Modifier.padding(start = STAY_GAP, top = 12.dp)
                    .size(STAY_ICON_SIZE)
                    .then(
                        if (isNow) Modifier.background(nowRing, CircleShape).padding(3.dp)
                        else Modifier
                    )
                    .background(
                        if (stay.place != null) MaterialTheme.colorScheme.tertiaryContainer
                        else MaterialTheme.colorScheme.surfaceContainerHighest,
                        CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (stay.place != null) Icons.Filled.Place else Icons.Outlined.Place,
                    contentDescription = null,
                    tint =
                        if (stay.place != null) MaterialTheme.colorScheme.onTertiaryContainer
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        Column(Modifier.weight(1f).padding(top = 12.dp, bottom = 12.dp)) {
            Text(
                if (stay.place == null)
                    stringResource(
                        R.string.history_stop_duration,
                        formatDuration(stay.shownDuration).asString(),
                    )
                else stay.name.asString(),
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                line.asString(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (stay.place == null) {
                Row(
                    Modifier.padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AssistChip(
                        onClick = onAddPlace,
                        label = { Text(stringResource(R.string.history_add_place_here)) },
                        leadingIcon = {
                            Icon(
                                Icons.Filled.Add,
                                contentDescription = null,
                                modifier = Modifier.size(AssistChipDefaults.IconSize),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        },
                    )
                    AssistChip(
                        onClick = onShowOnMap,
                        label = { Text(stringResource(R.string.history_on_map)) },
                    )
                }
            }
        }
    }
}

/** The thin line joining the stays, cut above the first and below the last */
private fun Modifier.rail(color: Color, isFirst: Boolean, isLast: Boolean): Modifier = drawBehind {
    val x = STAY_GAP.toPx() + STAY_ICON_SIZE.toPx() / 2
    val iconCenter = 12.dp.toPx() + STAY_ICON_SIZE.toPx() / 2
    drawLine(
        color,
        Offset(x, if (isFirst) iconCenter else 0f),
        Offset(x, if (isLast) iconCenter else size.height),
        2.dp.toPx(),
    )
}

@OptIn(ExperimentalTime::class)
@Composable
private fun MoveRow(move: Move, time: String) {
    val color = LockateTheme.colors.activity(move.activity)
    Row(
        Modifier.fillMaxWidth().height(48.dp).padding(end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TimeColumn(time)
        Box(Modifier.width(STAY_ICON_SIZE + STAY_GAP * 2).fillMaxHeight()) {
            Box(
                Modifier.align(Alignment.TopStart)
                    .padding(start = STAY_GAP + STAY_ICON_SIZE / 2 - 3.dp)
                    .width(6.dp)
                    .fillMaxHeight()
                    .background(color, RoundedCornerShape(3.dp))
            )
        }
        move.activity.badgeIcon()?.let { icon ->
            Icon(
                painterResource(icon),
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(
            moveLine(move).asString(),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
