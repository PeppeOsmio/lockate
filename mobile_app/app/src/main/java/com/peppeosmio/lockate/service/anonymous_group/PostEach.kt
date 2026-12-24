package com.peppeosmio.lockate.service.anonymous_group

import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** So a network that comes and goes doesn't make a burst of posts */
internal val MIN_RETRY_GAP = 10.seconds

/**
 * Posts each item, one at a time and in order. One whose post failed is posted again until it gets
 * through or a newer item replaces it: once we are still no other comes. Lost offline, it goes as
 * soon as the network returns; with the network there (the server is down), and after every other
 * failure, [waitToRetry] first waits for the given retry, counted from 0. A network that returns
 * meanwhile ([awaitNetworkReturn]) ends the wait, once [MIN_RETRY_GAP] has passed.
 */
internal suspend fun <T> Flow<T>.postEach(
    post: suspend (T) -> Boolean,
    isNetworkAvailable: () -> Boolean,
    awaitNetworkAvailable: suspend () -> Unit,
    awaitNetworkReturn: suspend () -> Unit,
    waitToRetry: suspend (retry: Int) -> Unit,
) = coroutineScope {
    suspend fun waitForRetry(retry: Int) = coroutineScope {
        val wait = launch { waitToRetry(retry) }
        val gap = launch { delay(MIN_RETRY_GAP) }
        val networkReturn = launch {
            awaitNetworkReturn()
            gap.join()
            wait.cancel()
        }
        wait.join()
        networkReturn.cancel()
        gap.cancel()
    }

    var resend: Job? = null
    collect { item ->
        // stops a resend that is waiting, and lets one already posting finish, so its place events
        // can't go out twice
        resend?.cancelAndJoin()
        if (!post(item)) {
            resend = launch {
                var retries = 0
                if (isNetworkAvailable()) waitForRetry(retries++)
                do {
                    if (!isNetworkAvailable()) awaitNetworkAvailable()
                    val delivered = withContext(NonCancellable) { post(item) }
                    if (!delivered) waitForRetry(retries++)
                } while (!delivered)
            }
        }
    }
}
