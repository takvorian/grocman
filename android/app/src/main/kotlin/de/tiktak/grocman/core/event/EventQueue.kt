package de.tiktak.grocman.core.event

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** One event for the screen ([value]), told apart by [id]. */
data class Event<T>(val id: Long, val value: T)

/**
 * One-shot events of a view model for its screen (A00.11): "saved", "go to the next screen", a short message. The
 * screen handles each event once and consumes it (`ConsumeEvents` in `core.ui`), so an effect that runs again after
 * unlocking or recreating finds nothing to repeat. Never send events from `LaunchedEffect(Unit)`.
 */
class EventQueue<T> {
    private var nextId = 0L
    private val queue = MutableStateFlow<List<Event<T>>>(emptyList())

    val events: StateFlow<List<Event<T>>> = queue.asStateFlow()

    fun send(value: T) {
        queue.update { it + Event(nextId++, value) }
    }

    fun consume(id: Long) {
        queue.update { events -> events.filterNot { it.id == id } }
    }
}
