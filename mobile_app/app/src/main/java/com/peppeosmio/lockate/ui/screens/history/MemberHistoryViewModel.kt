package com.peppeosmio.lockate.ui.screens.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.peppeosmio.lockate.domain.LocationRecord
import com.peppeosmio.lockate.domain.anonymous_group.Place
import com.peppeosmio.lockate.domain.history.DayTimeline
import com.peppeosmio.lockate.domain.history.buildTimeline
import com.peppeosmio.lockate.domain.history.withLastKnown
import com.peppeosmio.lockate.service.MapStyleService
import com.peppeosmio.lockate.service.MapStyleUrls
import com.peppeosmio.lockate.service.anonymous_group.AnonymousGroupService
import com.peppeosmio.lockate.ui.theme.memberColorSlots
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

// playing back a whole day takes this long, whatever stretch of it has positions
private val PLAYBACK_DURATION = 20.seconds
private val PLAYBACK_TICK = 50.milliseconds

@OptIn(ExperimentalTime::class)
data class MemberHistoryState(
    val isLoading: Boolean = true,
    // the day couldn't be loaded: the sheet offers to try again
    val loadError: HistoryLoadError? = null,
    val memberId: String = "",
    val memberName: String = "",
    val colorSlots: Map<String, Int> = emptyMap(),
    val isMe: Boolean = false,
    val today: LocalDate? = null,
    val day: LocalDate? = null,
    val dayStart: Instant = Instant.DISTANT_PAST,
    val dayEnd: Instant = Instant.DISTANT_PAST,
    val timeline: DayTimeline = DayTimeline(emptyList(), emptyList()),
    val selectedTime: Instant = Instant.DISTANT_PAST,
    val isPlaying: Boolean = false,
    val showList: Boolean = false,
    val places: List<Place> = emptyList(),
    val mapStyleUrls: MapStyleUrls = MapStyleUrls(),
) {
    val isToday: Boolean
        get() = day != null && day == today
}

@OptIn(ExperimentalTime::class)
class MemberHistoryViewModel(
    private val anonymousGroupService: AnonymousGroupService,
    mapStyleService: MapStyleService,
    private val timeZone: TimeZone = TimeZone.currentSystemDefault(),
    private val clock: Clock = Clock.System,
) : ViewModel() {
    private val _state = MutableStateFlow(MemberHistoryState())
    val state = _state.asStateFlow()

    private var groupInternalId = 0L
    private var memberId = ""
    private var lastKnown: LocationRecord? = null
    private var dayRecords: List<LocationRecord> = emptyList()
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

    fun load(anonymousGroupInternalId: Long, memberId: String) {
        if (loaded) return
        loaded = true
        groupInternalId = anonymousGroupInternalId
        this.memberId = memberId
        _state.update { it.copy(isLoading = true, loadError = null) }
        viewModelScope.launch {
            try {
                val group = anonymousGroupService.getAGByInternalId(anonymousGroupInternalId)
                val members = anonymousGroupService.getLocalAGMembers(group)
                val member = members.firstOrNull { it.id == memberId }
                lastKnown = member?.lastLocationRecord
                val today = clock.now().toLocalDateTime(timeZone).date
                _state.update {
                    it.copy(
                        memberId = memberId,
                        memberName = member?.name?.trim() ?: "",
                        colorSlots = memberColorSlots(members),
                        isMe = memberId == group.memberId,
                        today = today,
                        places = anonymousGroupService.listPlaces(anonymousGroupInternalId),
                    )
                }
                selectDay(today)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                loaded = false
                _state.update { it.copy(isLoading = false, loadError = historyLoadError(e)) }
            }
        }
    }

    fun selectDay(day: LocalDate) {
        pause()
        val start = day.atStartOfDayIn(timeZone)
        val nextDay = day.plus(DatePeriod(days = 1)).atStartOfDayIn(timeZone)
        val end = minOf(nextDay, clock.now())
        dayRecords = emptyList()
        _state.update {
            it.copy(
                isLoading = true,
                loadError = null,
                timeline = DayTimeline(emptyList(), emptyList()),
                day = day,
                dayStart = start,
                dayEnd = end,
                selectedTime = end,
            )
        }
        dayJob?.cancel()
        dayJob = viewModelScope.launch {
            try {
                val saved =
                    anonymousGroupService.listMemberHistory(
                        anonymousGroupInternalId = groupInternalId,
                        memberId = _state.value.memberId,
                        from = start,
                        to = nextDay,
                    )
                val records = saved.withLastKnown(lastKnown, nextDay)
                dayRecords = records
                val timeline = buildTimeline(records, _state.value.places, start, end)
                _state.update {
                    it.copy(
                        isLoading = false,
                        timeline = timeline,
                        selectedTime = timeline.points.lastOrNull()?.time ?: end,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isLoading = false,
                        loadError = historyLoadError(e),
                    )
                }
            }
        }
    }

    fun retry() {
        val day = _state.value.day
        if (day == null) load(groupInternalId, memberId) else selectDay(day)
    }

    /** Places added or changed elsewhere, such as from "Add place here", name the day's stays */
    fun refreshPlaces() {
        if (!loaded) return
        viewModelScope.launch {
            val places = anonymousGroupService.listPlaces(groupInternalId)
            if (places == _state.value.places) return@launch
            _state.update {
                it.copy(
                    places = places,
                    timeline = buildTimeline(dayRecords, places, it.dayStart, it.dayEnd),
                )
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

    private fun play() {
        val current = _state.value
        val points = current.timeline.points
        if (points.isEmpty()) return
        val first = points.first().time
        val last = points.last().time
        val from = if (current.selectedTime in first..<last) current.selectedTime else first
        val step = (last - first) * (PLAYBACK_TICK / PLAYBACK_DURATION)
        _state.update { it.copy(isPlaying = true, selectedTime = from) }
        playJob = viewModelScope.launch {
            while (_state.value.selectedTime < last) {
                delay(PLAYBACK_TICK)
                _state.update { it.copy(selectedTime = minOf(it.selectedTime + step, last)) }
            }
            _state.update { it.copy(isPlaying = false) }
        }
    }

    private fun pause() {
        playJob?.cancel()
        playJob = null
        _state.update { it.copy(isPlaying = false) }
    }

    fun showList(show: Boolean) {
        pause()
        _state.update { it.copy(showList = show) }
    }

    /** "On map" from the list: back to the map at [time] */
    fun showOnMap(time: Instant) {
        _state.update { it.copy(showList = false, selectedTime = time) }
    }
}
