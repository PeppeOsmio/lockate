package com.peppeosmio.lockate.domain

import kotlinx.datetime.LocalDateTime

data class LocationRecord(
    val coordinates: Coordinates,
    val timestamp: LocalDateTime,
    val activity: UserActivity,
    /** Null when unknown, and in the history, which keeps no battery */
    val battery: Battery? = null,
)
