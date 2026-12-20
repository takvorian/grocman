package de.tiktak.grocman.buildlogic.texts

import kotlin.test.Test
import kotlin.test.assertEquals

/** Q-I18N-4: the resource directory of each language; English is the default resource set. */
class GenerateTextResourcesTest {

    @Test
    fun `Q-I18N-4 English is the default, regions use the BCP 47 form`() {
        assertEquals("values", GenerateTextResources.valuesDirectory("en"))
        assertEquals("values-de", GenerateTextResources.valuesDirectory("de"))
        assertEquals("values-b+pt+BR", GenerateTextResources.valuesDirectory("pt-BR"))
    }
}
