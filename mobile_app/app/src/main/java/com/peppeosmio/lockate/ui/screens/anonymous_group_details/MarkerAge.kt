package com.peppeosmio.lockate.ui.screens.anonymous_group_details

import com.peppeosmio.lockate.domain.history.STILL_TIMEOUT
import com.peppeosmio.lockate.utils.DateTimeUtils
import com.peppeosmio.lockate.utils.UiText
import kotlin.time.Duration.Companion.minutes
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

private val RECENT_WINDOW = 10.minutes

/** How old a position is, to write under a member's name on the map; null while it is recent */
@OptIn(ExperimentalTime::class)
fun markerAge(timestamp: LocalDateTime, now: Instant): UiText? {
    val instant = timestamp.toInstant(TimeZone.UTC)
    return if (now - instant <= RECENT_WINDOW) null else DateTimeUtils.formatRelative(instant, now)
}

/** Whether we no longer know where a member is, by the same limit as the history's */
@OptIn(ExperimentalTime::class)
fun isPositionOld(timestamp: LocalDateTime, now: Instant): Boolean =
    now - timestamp.toInstant(TimeZone.UTC) >= STILL_TIMEOUT
