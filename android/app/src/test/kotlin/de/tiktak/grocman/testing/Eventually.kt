package de.tiktak.grocman.testing

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

private const val TIMEOUT_MILLIS = 5_000L
private const val POLL_MILLIS = 10L

/**
 * Waits in real time (not the virtual time of `runTest`) for [block]: answers of the fake server arrive on OkHttp's
 * threads, so a virtual timeout would expire at once.
 */
suspend fun <T> eventually(block: suspend () -> T): T = withContext(Dispatchers.Default) { withTimeout(TIMEOUT_MILLIS) { block() } }

/** Polls [condition] in real time until it holds. */
suspend fun awaitCondition(condition: () -> Boolean) = eventually {
    while (!condition()) {
        delay(POLL_MILLIS)
    }
}

/**
 * Lets coroutines that were queued behind the test body run (an unconfined dispatcher queues nested resumptions until
 * the current one suspends): the test body suspends briefly in real time.
 */
suspend fun settle() = withContext(Dispatchers.Default) { delay(SETTLE_MILLIS) }

private const val SETTLE_MILLIS = 20L
