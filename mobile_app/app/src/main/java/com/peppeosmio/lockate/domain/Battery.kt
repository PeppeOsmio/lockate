package com.peppeosmio.lockate.domain

/** A phone's battery: [level] from 0 to 100 */
data class Battery(val level: Int, val isCharging: Boolean) {
    val isLow: Boolean
        get() = level <= LOW_LEVEL

    companion object {
        const val LOW_LEVEL = 15
    }
}
