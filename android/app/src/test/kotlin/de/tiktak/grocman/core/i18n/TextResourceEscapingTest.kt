package de.tiktak.grocman.core.i18n

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.tiktak.grocman.core.i18n.generated.BuiltInTextResources
import de.tiktak.grocman.testing.BackendTexts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * D20 / Q-I18N-4: every built-in text comes out of the compiled Android resources exactly as in the backend's text
 * file: apostrophes, quotes, `@`/`?` at the start, backslashes, markup, `]]>`, `%`, blanks, line breaks, emoji (H7).
 */
@RunWith(AndroidJUnit4::class)
class TextResourceEscapingTest {

    private val builtIn = ResourceBuiltInTexts(ApplicationProvider.getApplicationContext())

    @Test
    fun `D20 the escaping fixtures survive the resource compiler literally`() {
        val fixtures = BackendTexts.fixtures()
        assertTrue(fixtures.size >= 25)
        fixtures.forEach { (key, text) -> assertEquals(key, text, builtIn.text("en", key)) }
    }

    @Test
    fun `Q-I18N-4 every English and German text of the app is built in unchanged`() {
        listOf("en", "de").forEach { language ->
            val texts = BackendTexts.texts(language)
            assertTrue(texts.keys.any { it.startsWith("android.") })
            texts.forEach { (key, text) -> assertEquals("$language $key", text, builtIn.text(language, key)) }
        }
    }

    @Test
    fun `Q-I18N-4 the built-in languages are English and German, independent of the system language`() {
        assertEquals(listOf("en", "de"), builtIn.languages)
        assertEquals(BuiltInTextResources.languages, builtIn.languages)
        assertNull(builtIn.text("fr", "android.nav.start"))
        assertNull(builtIn.text("en", "android.no.suchKey"))
        assertEquals(BackendTexts.texts("de")["android.nav.start"], builtIn.text("de", "android.nav.start"))
    }
}
