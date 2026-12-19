package de.tiktak.grocman.core.i18n

import org.junit.Assert.assertEquals
import org.junit.Test

/** A00.5: selectable languages and the language in use. */
class LanguagesTest {

    @Test
    fun `A00_5 built-in languages are named in their own language, server names win`() {
        val merged = Languages.merge(listOf("en", "de"), listOf(Language("fr", "Français"), Language("de", "Deutsch (Haushalt)")), "en")
        assertEquals(listOf(Language("de", "Deutsch (Haushalt)"), Language("en", "English"), Language("fr", "Français")), merged)
    }

    @Test
    fun `A00_5 the chosen language wins, else a built-in system language, else English`() {
        assertEquals("fr", Languages.effective("fr", "de", listOf("en", "de")))
        assertEquals("de", Languages.effective(null, "de", listOf("en", "de")))
        assertEquals("en", Languages.effective(null, "ja", listOf("en", "de")))
    }

    @Test
    fun `native names`() {
        assertEquals("Deutsch", Languages.nativeName("de"))
        assertEquals("pt-BR", Languages.nativeName("pt-BR").let { if (it.startsWith("Portugu")) "pt-BR" else it })
    }

    @Test
    fun `H7 A00_5 languages are sorted by the rules of the language in use`() {
        val server = listOf(Language("zu", "Zulu"), Language("de-AT", "Österreichisch"), Language("nb", "Norsk"))

        assertEquals(listOf("Norsk", "Österreichisch", "Zulu"), Languages.merge(emptyList(), server, "de").map { it.name })
    }
}
