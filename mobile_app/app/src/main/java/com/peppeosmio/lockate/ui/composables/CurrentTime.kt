package com.peppeosmio.lockate.ui.composables

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.delay

/** The time, moving on while the screen is open, for the ages of the positions it shows */
@Composable
fun currentTime(): State<Instant> =
    produceState(Clock.System.now()) {
        while (true) {
            value = Clock.System.now()
            delay(30.seconds)
        }
    }
