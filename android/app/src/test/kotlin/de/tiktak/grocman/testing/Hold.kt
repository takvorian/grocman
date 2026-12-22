package de.tiktak.grocman.testing

import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine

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
        suspendCancellableCoroutine { caller ->
            val registration = released.invokeOnCompletion { caller.resume(Unit) }
            caller.invokeOnCancellation { registration.dispose() }
            // Last: whoever sees the arrival can cancel the waiting caller, a release then comes too late.
            arrived.complete(Unit)
        }
    }

    /** For callers that are threads (the fake server). */
    internal fun blockCaller() = runBlocking { suspendCaller() }
}

/** A place in a fake where the test can hold the next caller. */
class HoldPoint {
    private val next = AtomicReference<Hold?>()

    private val issued = ConcurrentLinkedQueue<Hold>()

    private val toSkip = AtomicInteger()

    /** Holds the next caller, or the one after [skip] more. */
    fun holdNext(skip: Int = 0): Hold = Hold().also(issued::add).also {
        toSkip.set(skip)
        next.set(it)
    }

    /** At the end of a test: one that failed while a caller was held must fail, not wait for that caller for ever. */
    fun releaseAll() = issued.forEach(Hold::release)

    internal suspend fun pass() {
        if (toSkip.getAndUpdate { maxOf(0, it - 1) } == 0) {
            next.getAndSet(null)?.suspendCaller()
        }
    }
}
