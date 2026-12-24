package com.peppeosmio.lockate.service.anonymous_group

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.consumeAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

private const val RETRY_MILLIS = 1_000L

@OptIn(ExperimentalCoroutinesApi::class)
class PostEachTest {
    private var online = true
    private var networkBack = CompletableDeferred<Unit>()
    private val posted = mutableListOf<String>()

    private fun goOnline() {
        online = true
        networkBack.complete(Unit)
    }

    private val retries = mutableListOf<Int>()

    private suspend fun waitToRetry(retry: Int) {
        retries += retry
        delay(RETRY_MILLIS)
    }

    private suspend fun post(item: String): Boolean {
        posted += item
        return online
    }

    @Test
    fun `an item that failed while offline is posted again when the network returns`() = runTest {
        online = false
        val items = Channel<String>()
        val job = launch {
            items
                .consumeAsFlow()
                .postEach(::post, { online }, { networkBack.await() }, ::waitToRetry)
        }
        items.send("still")
        runCurrent()
        assertEquals(listOf("still"), posted)

        goOnline()
        runCurrent()

        assertEquals(listOf("still", "still"), posted)
        job.cancel()
    }

    @Test
    fun `an item that failed with the network there is posted until it gets through`() = runTest {
        var failures = 3
        val items = Channel<String>()
        val job = launch {
            items
                .consumeAsFlow()
                .postEach(
                    {
                        posted += it
                        failures-- <= 0
                    },
                    { true },
                    { networkBack.await() },
                    ::waitToRetry,
                )
        }
        items.send("still")
        runCurrent()
        assertEquals(listOf("still"), posted)

        advanceTimeBy(10 * RETRY_MILLIS)

        assertEquals(List(4) { "still" }, posted)
        assertEquals(listOf(0, 1, 2), retries)
        job.cancel()
    }

    @Test
    fun `a newer item replaces the one waiting to be retried, and starts its own retries`() =
        runTest {
            val items = Channel<String>()
            val job = launch {
                items
                    .consumeAsFlow()
                    .postEach(
                        {
                            posted += it
                            false
                        },
                        { true },
                        { networkBack.await() },
                        ::waitToRetry,
                    )
            }
            items.send("old")
            advanceTimeBy(RETRY_MILLIS + 1)
            items.send("new")
            advanceTimeBy(RETRY_MILLIS + 1)

            assertEquals(listOf("old", "old", "new", "new"), posted)
            assertEquals(listOf(0, 1, 0, 1), retries)
            job.cancel()
        }

    @Test
    fun `a network that comes back without reaching the server doesn't make a burst`() = runTest {
        online = false
        // says it is back at once every time
        networkBack.complete(Unit)
        val items = Channel<String>()
        val job = launch {
            items
                .consumeAsFlow()
                .postEach(::post, { online }, { networkBack.await() }, ::waitToRetry)
        }
        items.send("still")
        advanceTimeBy(3 * RETRY_MILLIS + 1)

        // the first post, the one at the network's return, then one per wait
        assertEquals(5, posted.size)
        job.cancel()
    }

    @Test
    fun `a newer item replaces the one waiting for the network`() = runTest {
        online = false
        val items = Channel<String>()
        val job = launch {
            items
                .consumeAsFlow()
                .postEach(::post, { online }, { networkBack.await() }, ::waitToRetry)
        }
        items.send("old")
        runCurrent()
        online = true
        items.send("new")
        runCurrent()

        goOnline()
        runCurrent()

        assertEquals(listOf("old", "new"), posted)
        job.cancel()
    }

    @Test
    fun `a newer item waits for the resend already posting`() = runTest {
        online = false
        val items = Channel<String>()
        val job = launch {
            items
                .consumeAsFlow()
                .postEach(
                    { item ->
                        posted += "start $item"
                        if (item == "old" && online) delay(1_000)
                        posted += "end $item"
                        online
                    },
                    { online },
                    { networkBack.await() },
                    ::waitToRetry,
                )
        }
        items.send("old")
        runCurrent()
        goOnline()
        runCurrent()
        items.send("new")
        runCurrent()
        delay(2_000)

        assertEquals(
            listOf("start old", "end old", "start old", "end old", "start new", "end new"),
            posted,
        )
        job.cancel()
    }
}
