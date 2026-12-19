package com.peppeosmio.lockate.service.geofence

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The last notification tapped, until the map has shown it. */
class NotificationTaps {
    private val _target = MutableStateFlow<NotificationTarget?>(null)
    val target: StateFlow<NotificationTarget?> = _target.asStateFlow()

    fun tapped(target: NotificationTarget) {
        _target.value = target
    }

    // a tap that came in meanwhile is kept
    fun handled(target: NotificationTarget) {
        _target.compareAndSet(target, null)
    }
}
