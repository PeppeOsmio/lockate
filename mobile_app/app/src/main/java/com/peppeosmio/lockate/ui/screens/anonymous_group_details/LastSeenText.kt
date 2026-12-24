package com.peppeosmio.lockate.ui.screens.anonymous_group_details

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import kotlin.time.Duration.Companion.minutes
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

enum class LastSeenFreshness {
    Live,
    Stale,
}

private val LIVE_WINDOW = 10.minutes

@OptIn(ExperimentalTime::class)
fun lastSeenFreshness(lastSeen: LocalDateTime?, now: Instant): LastSeenFreshness {
    if (lastSeen == null) return LastSeenFreshness.Stale
    val age = now - lastSeen.toInstant(TimeZone.UTC)
    return if (age <= LIVE_WINDOW) LastSeenFreshness.Live else LastSeenFreshness.Stale
}

/** The dot next to a member's status: green, then grey once their last position is old */
@Composable
fun LastSeenFreshness.dotColor(): Color =
    when (this) {
        LastSeenFreshness.Live -> Color(0xFF4CAF50)
        LastSeenFreshness.Stale -> MaterialTheme.colorScheme.outline
    }
