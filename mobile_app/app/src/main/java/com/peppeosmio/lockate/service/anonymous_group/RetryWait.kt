package com.peppeosmio.lockate.service.anonymous_group

import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay

private val FIRST_RETRIES = listOf(10.seconds, 30.seconds, 1.minutes, 5.minutes)
private val LATER_RETRIES = 10.minutes
private val CLOCK_CHECK = 5.seconds

/** The retries worth keeping the CPU on for: a server that restarts is back within them */
internal const val AWAKE_RETRIES = 3

/** How long to wait before the [retry]-th retry of a post, from 0 */
internal fun retryDelay(retry: Int): Duration = FIRST_RETRIES.getOrElse(retry) { LATER_RETRIES }

/**
 * Waits [duration] of [elapsedMillis], a clock that goes on while the phone sleeps. [delay] alone
 * stops with the CPU, and ten minutes would last hours; this ends the first time that something
 * else keeps the phone awake for a few seconds after them.
 */
internal suspend fun delayWhileAsleep(duration: Duration, elapsedMillis: () -> Long) {
    val end = elapsedMillis() + duration.inWholeMilliseconds
    while (true) {
        val left = (end - elapsedMillis()).milliseconds
        if (!left.isPositive()) return
        delay(minOf(left, CLOCK_CHECK))
    }
}
