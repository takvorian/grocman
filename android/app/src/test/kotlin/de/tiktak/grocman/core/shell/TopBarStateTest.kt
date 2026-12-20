package de.tiktak.grocman.core.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** H8: the shell's top bar shows the screen that declared it last; a leaving screen clears only its own bar. */
class TopBarStateTest {

    private val settings = TopBarContent("Settings", onBack = {}, actions = emptyList())
    private val cooking = TopBarContent("Cooking", onBack = null, actions = listOf(TopBarAction("Scan", 0) {}))

    @Test
    fun `H8 a leaving screen clears only its own bar`() {
        val state = TopBarState()
        val first = Any()
        val second = Any()
        state.show(first, settings)
        state.show(second, cooking)

        state.clear(first)
        assertEquals(cooking, state.content)

        state.clear(second)
        assertNull(state.content)
    }
}
