package de.tiktak.grocman.core.navigation

import kotlinx.serialization.Serializable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** L2: the navigator's own options become the navigation library's, nothing else. */
class NavigationOptionsTest {

    @Serializable
    data object Target

    @Test
    fun `L2 single top and pop up to are passed on`() {
        val options = navOptionsOf(NavigationOptions(popUpTo = PopUpTo(Target::class, inclusive = true), singleTop = true))

        assertTrue(options.shouldLaunchSingleTop())
        assertTrue(options.isPopUpToInclusive())
        assertEquals(Target::class, options.popUpToRouteClass)
    }

    @Test
    fun `L2 the default options change nothing`() {
        val options = navOptionsOf(NavigationOptions())

        assertFalse(options.shouldLaunchSingleTop())
        assertEquals(null, options.popUpToRouteClass)
    }
}
