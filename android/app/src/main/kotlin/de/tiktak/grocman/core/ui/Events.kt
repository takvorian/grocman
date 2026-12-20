package de.tiktak.grocman.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.tiktak.grocman.core.event.EventQueue

/** Handles every pending event of [queue] once and consumes it (A00.11: never again after unlocking). */
@Composable
fun <T> ConsumeEvents(queue: EventQueue<T>, handle: (T) -> Unit) {
    val events by queue.events.collectAsStateWithLifecycle()
    val next = events.firstOrNull() ?: return
    LaunchedEffect(next.id) {
        handle(next.value)
        queue.consume(next.id)
    }
}
