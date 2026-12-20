package de.tiktak.grocman.core.i18n

import de.tiktak.grocman.testing.MapBuiltInTexts
import org.junit.Assert.assertEquals
import org.junit.Test

/** Q-I18N-4 / A00.5: lookup order server (chosen) → built-in (chosen) → server English → built-in English → key. */
class TextsTest {

    private val key = TextKey("android.a.b")
    private val builtIn = MapBuiltInTexts(mapOf("en" to mapOf("android.a.b" to "built-in en"), "de" to mapOf("android.a.b" to "eingebaut de")))

    @Test
    fun `Q-I18N-4 the server text of the chosen language wins`() {
        assertEquals("Server de", Texts("de", mapOf(key.value to "Server de"), mapOf(key.value to "server en"), builtIn)[key])
    }

    @Test
    fun `Q-I18N-4 then the built-in text of the chosen language`() {
        assertEquals("eingebaut de", Texts("de", emptyMap(), mapOf(key.value to "server en"), builtIn)[key])
    }

    @Test
    fun `Q-I18N-4 a language only the server has falls back to the server's English`() {
        assertEquals("server en", Texts("fr", emptyMap(), mapOf(key.value to "server en"), builtIn)[key])
    }

    @Test
    fun `Q-I18N-4 then built-in English, then the key`() {
        assertEquals("built-in en", Texts("fr", emptyMap(), emptyMap(), builtIn)[key])
        assertEquals("android.x.y", Texts("fr", emptyMap(), emptyMap(), builtIn)[TextKey("android.x.y")])
    }

    @Test
    fun `D20 arguments fill the placeholders`() {
        val texts = Texts("en", mapOf("android.a.c" to "Hello {0}"), emptyMap(), builtIn)
        assertEquals("Hello {1}", texts.get(TextKey("android.a.c"), "{1}"))
        assertEquals("de", Texts("de", emptyMap(), emptyMap(), builtIn).formats.locale.language)
    }
}
