package de.tiktak.grocman.core.navigation

import de.tiktak.grocman.core.security.Permission
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/** A00.2 / A00.8 / Q-SEC-7: the navigation table and what a user sees. */
class NavigationTest {

    private class Feature(override val entry: NavigationEntry) : AppFeature {
        override val startRoute: Any = entry

        override fun register(graph: FeatureGraph) = Unit
    }

    private val all = TopLevelDestination.entries.map(::Feature)

    @Test
    fun `A00_2 the bottom navigation has the order Start, Cooking, Stock, Shopping, More`() {
        assertEquals(
            listOf("START", "COOKING", "STOCK", "SHOPPING", "MORE"),
            TopLevelDestination.entries.map { it.name },
        )
        assertEquals(listOf("INVENTORY", "CREATE_FOOD", "NOTIFICATIONS", "SETTINGS"), MoreEntry.entries.map { it.name })
    }

    @Test
    fun `A00_8 an entry needs its permission`() {
        val visible = Navigation.visible(TopLevelDestination.entries, all, setOf(Permission.STOCK_READ))
        assertEquals(listOf(TopLevelDestination.START, TopLevelDestination.STOCK, TopLevelDestination.MORE), visible)
    }

    @Test
    fun `A00_8 an entry needs its feature`() {
        val features = listOf(Feature(TopLevelDestination.START), Feature(TopLevelDestination.MORE), Feature(MoreEntry.SETTINGS))
        val everything = Permission.entries.toSet()
        assertEquals(
            listOf(TopLevelDestination.START, TopLevelDestination.MORE),
            Navigation.visible(TopLevelDestination.entries, features, everything),
        )
        assertEquals(listOf(MoreEntry.SETTINGS), Navigation.visible(MoreEntry.entries, features, everything))
    }

    @Test
    fun `Q-SEC-7 Q-SEC-5 permissions of the table, cooking needs MEALPLAN_WRITE`() {
        assertEquals(
            listOf(null, Permission.MEALPLAN_WRITE, Permission.STOCK_READ, Permission.SHOPPING_READ, null),
            TopLevelDestination.entries.map { it.requiredPermission },
        )
        assertEquals(
            listOf(Permission.INVENTORY_READ, Permission.MASTERDATA_WRITE, Permission.STOCK_READ, null),
            MoreEntry.entries.map { it.requiredPermission },
        )
    }

    @Test
    fun `the feature of an entry`() {
        assertSame(all[1], Navigation.featureFor(TopLevelDestination.COOKING, all))
        assertNull(Navigation.featureFor(MoreEntry.SETTINGS, all))
        assertEquals("grocman", DeepLinks.SCHEME)
    }

    @Test
    fun `L2 Q-SEC-7 one rule decides access for the bar, More and the guarded screens`() {
        assertTrue(Navigation.isPermitted(TopLevelDestination.START, emptySet()))
        assertFalse(Navigation.isPermitted(TopLevelDestination.COOKING, setOf(Permission.RECIPE_READ)))
        assertTrue(Navigation.isPermitted(TopLevelDestination.COOKING, setOf(Permission.MEALPLAN_WRITE)))
    }
}
