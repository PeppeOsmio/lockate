package com.peppeosmio.lockate.domain

import java.util.Locale
import kotlin.math.roundToInt

private const val ACCURATE_METERS = 30f

data class LocationFix(
    val coordinates: Coordinates,
    val accuracyMeters: Float,
    // since the phone booted: the time of day may be set wrong, and then a new fix looks old
    val atMillis: Long,
    // null when the fix has none, as indoors from Wi-Fi
    val speedMetersPerSecond: Float? = null,
    // how far off the speed may be; only logged, to see how noisy the speed is
    val speedAccuracyMetersPerSecond: Float? = null,
) {
    val isAccurate
        get() = accuracyMeters <= ACCURATE_METERS

    fun forLog(): String {
        fun format(value: Float?) = value?.let { String.format(Locale.ROOT, "%.1f", it) } ?: "-"
        return "accuracy=${accuracyMeters.roundToInt()} speed=${format(speedMetersPerSecond)} speedAcc=${format(speedAccuracyMetersPerSecond)}"
    }
}
