package de.tiktak.grocman.core.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** N4: the latest link, opened once, dropped while signed out. */
class PendingLinkTest {

    @Test
    fun `N4 the latest link wins and is taken once`() {
        val link = PendingLink<String>()
        link.offer("grocman:p:7")
        link.offer("grocman:p:42")

        assertEquals("grocman:p:42", link.latest.value)
        assertEquals("grocman:p:42", link.take())
        assertNull(link.take())
        assertNull(link.latest.value)
    }

    @Test
    fun `N4 a dropped link is gone`() {
        val link = PendingLink<String>()
        link.offer("grocman:p:42")

        link.drop()

        assertNull(link.take())
    }
}
