package de.tiktak.grocman.testing

import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking

/**
 * One caller held at a point of a fake until the test releases it: the test waits for the caller itself
 * ([awaitArrival]), lets something else happen meanwhile and goes on with [release]. No sleeps.
 */
class Hold {
    private val arrived = CompletableDeferred<Unit>()
    private val released = CompletableDeferred<Unit>()

    suspend fun awaitArrival() = eventually { arrived.await() }

    fun release() {
        released.complete(Unit)
    }

    internal suspend fun suspendCaller() {
        arrived.complete(Unit)
        released.await()
    }

    /** For callers that are threads (the fake server). */
    internal fun blockCaller() = runBlocking { suspendCaller() }
}

/** A place in a fake where the test can hold the next caller. */
class HoldPoint {
    private val next = AtomicReference<Hold?>()

    fun holdNext(): Hold = Hold().also(next::set)

    internal suspend fun pass() {
        next.getAndSet(null)?.suspendCaller()
    }
}
