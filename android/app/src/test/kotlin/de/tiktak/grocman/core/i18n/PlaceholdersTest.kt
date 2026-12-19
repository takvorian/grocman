package de.tiktak.grocman.core.i18n

import org.junit.Assert.assertEquals
import org.junit.Test

/** D20 / Q-I18N: the only syntax of a text is `{n}`, replaced literally. */
class PlaceholdersTest {

    @Test
    fun `D20 placeholders are replaced by their argument`() {
        assertEquals("Locked for 5 minutes at example.org", Placeholders.fill("Locked for {0} minutes at {1}", listOf("5", "example.org")))
        assertEquals("b a b", Placeholders.fill("{1} {0} {1}", listOf("a", "b")))
    }

    @Test
    fun `D20 arguments are inserted literally, never interpreted`() {
        assertEquals("x {1} \$1 %s 'q' @r", Placeholders.fill("x {0}", listOf("{1} \$1 %s 'q' @r")))
    }

    @Test
    fun `D20 everything else stays plain text`() {
        assertEquals("it's 100 % {x} {01} {} | @a", Placeholders.fill("it's 100 % {x} {01} {} | @a", listOf("unused")))
    }

    @Test
    fun `a placeholder without argument stays`() {
        assertEquals("a {1}", Placeholders.fill("{0} {1}", listOf("a")))
        assertEquals("{0}", Placeholders.fill("{0}", emptyList()))
        assertEquals("{9999999999}", Placeholders.fill("{9999999999}", listOf("a")))
    }
}
