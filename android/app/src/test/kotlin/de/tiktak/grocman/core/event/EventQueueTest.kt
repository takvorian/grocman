package de.tiktak.grocman.core.event

import org.junit.Assert.assertEquals
import org.junit.Test

/** A00.11: one-shot events are handled once. */
class EventQueueTest {

    @Test
    fun `A00_11 a consumed event is gone, the others stay in order`() {
        val queue = EventQueue<String>()
        queue.send("saved")
        queue.send("next")

        queue.consume(queue.events.value.first().id)

        assertEquals(listOf("next"), queue.events.value.map { it.value })
    }
}
