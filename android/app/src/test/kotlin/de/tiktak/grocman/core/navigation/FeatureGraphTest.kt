package de.tiktak.grocman.core.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import java.lang.reflect.Modifier
import org.junit.Assert.assertEquals
import org.junit.Test

/** L2 / Q-SEC-7: a feature cannot add a destination without the permission guard, nor reach the controller. */
class FeatureGraphTest {

    private val hidden = setOf(NavGraphBuilder::class.java, NavController::class.java)

    @Test
    fun `L2 FeatureGraph hands out neither the graph builder nor the navigation controller`() {
        val type = FeatureGraph::class.java
        val leaks = type.methods.filter { it.declaringClass == type }
            .filter { method -> hidden.any { it.isAssignableFrom(method.returnType) } }
            .map { it.name } +
            type.declaredFields.filter { Modifier.isPublic(it.modifiers) && hidden.any { h -> h.isAssignableFrom(it.type) } }.map { it.name }

        assertEquals(emptyList<String>(), leaks)
    }
}
