package com.peppeosmio.lockate.domain

data class LocationFix(
    val coordinates: Coordinates,
    val accuracyMeters: Float,
    val atMillis: Long,
    // null when the fix has none, as indoors from Wi-Fi
    val speedMetersPerSecond: Float? = null,
)
