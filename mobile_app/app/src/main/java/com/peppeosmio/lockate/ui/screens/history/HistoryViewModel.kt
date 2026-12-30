package com.peppeosmio.lockate.ui.screens.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.peppeosmio.lockate.domain.LocationRecord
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
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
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

/** How many seconds of the day go by in each second of playback, tapped through in turn */
internal val PLAYBACK_SPEEDS = listOf(60, 300, 900)

private val PLAYBACK_TICK = 50.milliseconds

/** One member's day: where they were and when there is no data. Empty until it is loaded. */
@OptIn(ExperimentalTime::class)
data class MemberDay(
    val id: String,
    val name: String,
    val isMe: Boolean,
    val timeline: DayTimeline = DayTimeline(emptyList(), emptyList()),
    val track: List<TrackSegment> = emptyList(),
)

@OptIn(ExperimentalTime::class)
data class HistoryState(
    val isLoading: Boolean = true,
    // the day couldn't be loaded: the sheet offers to try again
    val loadError: HistoryLoadError? = null,
    val groupName: String = "",
    val today: LocalDate? = null,
    val day: LocalDate? = null,
    val dayStart: Instant = Instant.DISTANT_PAST,
    val dayEnd: Instant = Instant.DISTANT_PAST,
    val members: List<MemberDay> = emptyList(),
    /** Whose history is shown, or null for everyone's */
    val selectedMemberId: String? = null,
    val colorSlots: Map<String, Int> = emptyMap(),
    val selectedTime: Instant = Instant.DISTANT_PAST,
    val isPlaying: Boolean = false,
    val speed: Int = PLAYBACK_SPEEDS[1],
    val showList: Boolean = false,
    val places: List<Place> = emptyList(),
    val mapStyleUrls: MapStyleUrls = MapStyleUrls(),
) {
    val isToday: Boolean
        get() = day != null && day == today

    val selected: MemberDay?
        get() = members.firstOrNull { it.id == selectedMemberId }

    val shown: List<MemberDay>
        get() = selected?.let(::listOf) ?: members

    /** The first and the last time anyone shown has a position, or null on a day with none */
    val activeSpan: ClosedRange<Instant>?
        get() {
            val points = shown.flatMap { it.timeline.points }
            if (points.isEmpty()) return null
            return points.minOf { it.time }..points.maxOf { it.time }
        }
}

/** Everyone's day on one time line, or one member's: choosing whose keeps the day and the time */
@OptIn(ExperimentalTime::class)
class HistoryViewModel(
    private val anonymousGroupService: AnonymousGroupService,
    mapStyleService: MapStyleService,
    private val timeZone: TimeZone = TimeZone.currentSystemDefault(),
    private val clock: Clock = Clock.System,
) : ViewModel() {
    private val _state = MutableStateFlow(HistoryState())
    val state = _state.asStateFlow()

    private var groupInternalId = 0L
    private var dayRecords: Map<String, List<LocationRecord>> = emptyMap()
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

    fun load(anonymousGroupInternalId: Long, memberId: String?) {
        if (loaded) return
        groupInternalId = anonymousGroupInternalId
        _state.update { it.copy(selectedMemberId = memberId) }
        loadGroup()
    }

    private fun loadGroup() {
        loaded = true
        _state.update { it.copy(isLoading = true, loadError = null) }
        viewModelScope.launch {
            try {
                val group = anonymousGroupService.getAGByInternalId(groupInternalId)
                val today = clock.now().toLocalDateTime(timeZone).date
                _state.update {
                    it.copy(
                        groupName = group.name,
                        today = today,
                        places = anonymousGroupService.listPlaces(groupInternalId),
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

    fun retry() {
        val day = _state.value.day
        if (day == null) loadGroup() else selectDay(day)
    }

    fun selectDay(day: LocalDate) {
        pause()
        val start = day.atStartOfDayIn(timeZone)
        val nextDay = day.plus(DatePeriod(days = 1)).atStartOfDayIn(timeZone)
        val end = minOf(nextDay, clock.now())
        dayRecords = emptyMap()
        _state.update {
            // the previous day's routes would otherwise stay on the map, against the new day's time
            it.copy(
                isLoading = true,
                loadError = null,
                day = day,
                dayStart = start,
                dayEnd = end,
                selectedTime = end,
                members =
                    it.members.map { member -> MemberDay(member.id, member.name, member.isMe) },
            )
        }
        dayJob?.cancel()
        dayJob = viewModelScope.launch {
            try {
                val group = anonymousGroupService.getAGByInternalId(groupInternalId)
                val everyone = anonymousGroupService.getLocalAGMembers(group)
                val people = youFirst(everyone, group.memberId)
                _state.update {
                    it.copy(
                        members =
                            people.map { member ->
                                MemberDay(
                                    id = member.id,
                                    name = member.name.trim(),
                                    isMe = member.id == group.memberId,
                                )
                            },
                        colorSlots = memberColorSlots(everyone),
                    )
                }
                val saved =
                    anonymousGroupService.listGroupHistory(
                        anonymousGroupInternalId = groupInternalId,
                        memberIds = people.map { it.id },
                        from = start,
                        to = nextDay,
                    )
                dayRecords = people.associate { member ->
                    member.id to
                        saved[member.id].orEmpty().withLastKnown(member.lastLocationRecord, nextDay)
                }
                _state.update { it.copy(isLoading = false).withDays(it.places) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(isLoading = false, loadError = historyLoadError(e))
                }
            }
        }
    }

    /** The day's [dayRecords] as what each member did, with [places] naming where */
    private fun HistoryState.withDays(places: List<Place>) =
        copy(
            places = places,
            members =
                members.map { member ->
                    val timeline =
                        buildTimeline(dayRecords[member.id].orEmpty(), places, dayStart, dayEnd)
                    member.copy(
                        timeline = timeline,
                        track = timeline.trackSegments(dayStart, dayEnd),
                    )
                },
        )

    /** Places added or changed elsewhere, such as from "Add place here", name the day's stays */
    fun refreshPlaces() {
        if (!loaded) return
        viewModelScope.launch {
            val places = anonymousGroupService.listPlaces(groupInternalId)
            _state.update {
                when {
                    places == it.places -> it
                    dayRecords.isEmpty() -> it.copy(places = places)
                    else -> it.withDays(places)
                }
            }
        }
    }

    /** Shows [memberId]'s history, or everyone's when null */
    fun selectMember(memberId: String?) {
        _state.update { it.copy(selectedMemberId = memberId) }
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
            while (true) {
                delay(PLAYBACK_TICK)
                // another member may be shown meanwhile, whose day ends at another time
                val end = _state.value.activeSpan?.endInclusive ?: break
                if (_state.value.selectedTime >= end) break
                _state.update {
                    it.copy(selectedTime = minOf(it.selectedTime + PLAYBACK_TICK * it.speed, end))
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

    fun showList(show: Boolean) {
        pause()
        _state.update { it.copy(showList = show) }
    }

    /** "On map" from the list: back to the map at [time] */
    fun showOnMap(time: Instant) {
        _state.update { it.copy(showList = false, selectedTime = time) }
    }
}
