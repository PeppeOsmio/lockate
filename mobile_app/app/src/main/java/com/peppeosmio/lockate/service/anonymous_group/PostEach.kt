package com.peppeosmio.lockate.service.anonymous_group

import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Posts each item, one at a time and in order. One whose post failed is posted again until it gets
 * through or a newer item replaces it: once we are still no other comes. Lost offline, it goes as
 * soon as the network returns; with the network there (the server is down), and after every other
 * failure, [waitToRetry] first waits for the given retry, counted from 0.
 */
internal suspend fun <T> Flow<T>.postEach(
    post: suspend (T) -> Boolean,
    isNetworkAvailable: () -> Boolean,
    awaitNetworkAvailable: suspend () -> Unit,
    waitToRetry: suspend (retry: Int) -> Unit,
) = coroutineScope {
    var resend: Job? = null
    collect { item ->
        // stops a resend that is waiting, and lets one already posting finish, so its place events
        // can't go out twice
        resend?.cancelAndJoin()
        if (!post(item)) {
            resend = launch {
                var retries = 0
                if (isNetworkAvailable()) waitToRetry(retries++)
                do {
                    if (!isNetworkAvailable()) awaitNetworkAvailable()
                    val delivered = withContext(NonCancellable) { post(item) }
                    if (!delivered) waitToRetry(retries++)
                } while (!delivered)
            }
        }
    }
}
