package com.peppeosmio.lockate.ui.screens.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.domain.anonymous_group.Place
import com.peppeosmio.lockate.domain.history.DayTimeline
import com.peppeosmio.lockate.domain.history.TrackSegment
import com.peppeosmio.lockate.domain.history.buildTimeline
import com.peppeosmio.lockate.domain.history.trackSegments
import com.peppeosmio.lockate.domain.history.withLastKnown
import com.peppeosmio.lockate.service.MapStyleService
import com.peppeosmio.lockate.service.MapStyleUrls
import com.peppeosmio.lockate.service.anonymous_group.AnonymousGroupService
import com.peppeosmio.lockate.ui.screens.map.youFirst
import com.peppeosmio.lockate.ui.theme.memberColorSlots
import com.peppeosmio.lockate.utils.ErrorInfo
import com.peppeosmio.lockate.utils.SnackbarErrorMessage
import com.peppeosmio.lockate.utils.UiText
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

/** How many seconds of the day go by in each second of playback, tapped through in turn */
internal val PLAYBACK_SPEEDS = listOf(60, 300, 900)

private val PLAYBACK_TICK = 50.milliseconds

/** One member's day: where they were and whether they were sharing */
@OptIn(ExperimentalTime::class)
data class MemberDay(
    val id: String,
    val name: String,
    val isMe: Boolean,
    val timeline: DayTimeline,
    val track: List<TrackSegment>,
)

@OptIn(ExperimentalTime::class)
data class GroupHistoryState(
    val isLoading: Boolean = true,
    // the day couldn't be loaded: the sheet offers to try again
    val loadFailed: Boolean = false,
    val groupName: String = "",
    val today: LocalDate? = null,
    val day: LocalDate? = null,
    val dayStart: Instant = Instant.DISTANT_PAST,
    val dayEnd: Instant = Instant.DISTANT_PAST,
    val members: List<MemberDay> = emptyList(),
    val colorSlots: Map<String, Int> = emptyMap(),
    val selectedTime: Instant = Instant.DISTANT_PAST,
    val isPlaying: Boolean = false,
    val speed: Int = PLAYBACK_SPEEDS[1],
    val places: List<Place> = emptyList(),
    val mapStyleUrls: MapStyleUrls = MapStyleUrls(),
) {
    val isToday: Boolean
        get() = day != null && day == today

    /** The first and the last time anyone has a position, or null on a day with none */
    val activeSpan: ClosedRange<Instant>?
        get() {
            val points = members.flatMap { it.timeline.points }
            if (points.isEmpty()) return null
            return points.minOf { it.time }..points.maxOf { it.time }
        }
}

/** Everyone's day on one time line, played back together */
@OptIn(ExperimentalTime::class)
class GroupHistoryViewModel(
    private val anonymousGroupService: AnonymousGroupService,
    mapStyleService: MapStyleService,
    private val timeZone: TimeZone = TimeZone.currentSystemDefault(),
    private val clock: Clock = Clock.System,
) : ViewModel() {
    private val _state = MutableStateFlow(GroupHistoryState())
    val state = _state.asStateFlow()

    private val _snackbarEvents = Channel<SnackbarErrorMessage>(Channel.BUFFERED)
    val snackbarEvents = _snackbarEvents.receiveAsFlow()

    private var groupInternalId = 0L
    private var loaded = false
    private var dayJob: Job? = null
    private var playJob: Job? = null

    init {
        viewModelScope.launch {
            mapStyleService.mapStyleUrls.collect { urls ->
                _state.update { it.copy(mapStyleUrls = urls) }
            }
        }
    }

    fun load(anonymousGroupInternalId: Long) {
        if (loaded) return
        loaded = true
        groupInternalId = anonymousGroupInternalId
        viewModelScope.launch {
            try {
                val group = anonymousGroupService.getAGByInternalId(anonymousGroupInternalId)
                val today = clock.now().toLocalDateTime(timeZone).date
                _state.update {
                    it.copy(
                        groupName = group.name,
                        today = today,
                        places = anonymousGroupService.listPlaces(anonymousGroupInternalId),
                    )
                }
                selectDay(today)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(isLoading = false) }
                _snackbarEvents.send(
                    SnackbarErrorMessage(
                        UiText.Res(R.string.history_load_error),
                        ErrorInfo.fromException(e),
                    )
                )
            }
        }
    }

    fun retryDay() {
        _state.value.day?.let(::selectDay)
    }

    fun selectDay(day: LocalDate) {
        pause()
        val start = day.atStartOfDayIn(timeZone)
        val nextDay = day.plus(DatePeriod(days = 1)).atStartOfDayIn(timeZone)
        val end = minOf(nextDay, clock.now())
        _state.update {
            // the previous day's routes would otherwise stay on the map, against the new day's time
            it.copy(
                isLoading = true,
                loadFailed = false,
                day = day,
                dayStart = start,
                dayEnd = end,
                selectedTime = end,
                members = emptyList(),
            )
        }
        dayJob?.cancel()
        dayJob = viewModelScope.launch {
            try {
                val group = anonymousGroupService.getAGByInternalId(groupInternalId)
                val everyone = anonymousGroupService.getLocalAGMembers(group)
                val people = youFirst(everyone, group.memberId)
                val saved =
                    anonymousGroupService.listGroupHistory(
                        anonymousGroupInternalId = groupInternalId,
                        memberIds = people.map { it.id },
                        from = start,
                        to = nextDay,
                    )
                val places = _state.value.places
                val members = people.map { member ->
                    val records =
                        saved[member.id]
                            .orEmpty()
                            .withLastKnown(member.lastLocationRecord, start, nextDay)
                    val timeline = buildTimeline(records, places)
                    MemberDay(
                        id = member.id,
                        name = member.name.trim(),
                        isMe = member.id == group.memberId,
                        timeline = timeline,
                        track = timeline.trackSegments(start, end),
                    )
                }
                _state.update {
                    it.copy(
                        isLoading = false,
                        members = members,
                        colorSlots = memberColorSlots(everyone),
                        selectedTime = end,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(isLoading = false, loadFailed = true, members = emptyList())
                }
            }
        }
    }

    fun selectTime(time: Instant) {
        pause()
        _state.update { it.copy(selectedTime = time.coerceIn(it.dayStart, it.dayEnd)) }
    }

    fun togglePlay() {
        if (_state.value.isPlaying) pause() else play()
    }

    fun cycleSpeed() {
        _state.update {
            val next = (PLAYBACK_SPEEDS.indexOf(it.speed) + 1) % PLAYBACK_SPEEDS.size
            it.copy(speed = PLAYBACK_SPEEDS[next])
        }
    }

    private fun play() {
        val span = _state.value.activeSpan ?: return
        // from the selected time, or from the start of the day's activity when it's at the end
        val from =
            _state.value.selectedTime.takeIf { it in span.start..<span.endInclusive } ?: span.start
        _state.update { it.copy(isPlaying = true, selectedTime = from) }
        playJob = viewModelScope.launch {
            while (_state.value.selectedTime < span.endInclusive) {
                delay(PLAYBACK_TICK)
                _state.update {
                    val step = PLAYBACK_TICK * it.speed
                    it.copy(selectedTime = minOf(it.selectedTime + step, span.endInclusive))
                }
            }
            _state.update { it.copy(isPlaying = false) }
        }
    }

    private fun pause() {
        playJob?.cancel()
        playJob = null
        _state.update { it.copy(isPlaying = false) }
    }
}
