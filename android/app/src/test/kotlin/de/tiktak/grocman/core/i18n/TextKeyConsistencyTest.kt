package de.tiktak.grocman.core.i18n

import de.tiktak.grocman.core.i18n.generated.TextKeys
import de.tiktak.grocman.core.security.Permission
import de.tiktak.grocman.testing.BackendTexts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Q-I18N-8 for the app: every key the app uses exists in English and German in the backend's text files. A key that
 * exists in no file does not compile (`TextKeys` is generated from them); this test catches a key that exists in
 * one language only, and texts that are needed before sign-in but would not be delivered anonymously.
 */
class TextKeyConsistencyTest {

    private val usage = Regex("""TextKeys\.([A-Z][A-Z0-9_]*)""")

    private fun usedKeys(): Set<String> = BackendTexts.sourceDirectory.walkTopDown()
        .filter { it.isFile && it.extension == "kt" }
        .flatMap { file -> usage.findAll(file.readText()).map { it.groupValues[1] } }
        .map { constant -> requireNotNull(TextKeys.byConstantName[constant]) { "Unknown constant $constant" }.value }
        .toSet()

    @Test
    fun `Q-I18N-8 every key used in the app exists in English and German`() {
        val used = usedKeys()
        assertTrue(used.size > 50)
        listOf("en", "de").forEach { language ->
            val missing = used - BackendTexts.texts(language).keys
            assertEquals("Keys missing in $language", emptySet<String>(), missing)
        }
    }

    @Test
    fun `H7 Q-I18N-8 every value of every labelled server enum has a text in English and German`() {
        val keys = EnumLabels.all.flatMap { label -> label.keys().map { it.value } }
        assertTrue(keys.size >= 17)
        listOf("en", "de").forEach { language ->
            assertEquals("Enum labels missing in $language", emptySet<String>(), keys.toSet() - BackendTexts.texts(language).keys)
        }
        assertEquals(TextKey("common.enum.Permission.STOCK_READ"), enumKey(EnumLabels.PERMISSION, Permission.STOCK_READ))
    }

    @Test
    fun `Q-I18N-8 the app's own texts exist in both languages with the same placeholders`() {
        val english = BackendTexts.texts("en").filterKeys { it.startsWith("android.") }
        val german = BackendTexts.texts("de").filterKeys { it.startsWith("android.") }
        assertEquals(english.keys, german.keys)
        val placeholder = Regex("""\{\d+}""")
        english.forEach { (key, text) ->
            assertEquals(key, placeholder.findAll(text).map { it.value }.toSet(), placeholder.findAll(german.getValue(key)).map { it.value }.toSet())
        }
    }

    @Test
    fun `Q-I18N-8 the app's German texts quote with German quotation marks`() {
        val straight = BackendTexts.texts("de").filter { (key, text) -> key.startsWith("android.") && text.contains('"') }
        assertEquals("German texts with straight quotes (use „…“)", emptySet<String>(), straight.keys)
    }

    @Test
    fun `Q-I18N-5 texts shown before sign-in are delivered anonymously`() {
        val beforeSignIn = listOf("feature/login/", "feature/unlock/")
        val files = BackendTexts.sourceDirectory.walkTopDown().filter { file ->
            file.isFile && beforeSignIn.any { file.invariantSeparatorsPath.contains(it) } && !file.name.contains("Offer")
        }
        val keys = files.flatMap { file -> usage.findAll(file.readText()).map { TextKeys.byConstantName.getValue(it.groupValues[1]).value } }
            .filterNot { it.startsWith("android.unlock.") }
            .toSet()
        assertTrue(keys.isNotEmpty())
        keys.forEach { key -> assertTrue(key, key.startsWith("android.login.") || key.startsWith("common.app.")) }
    }
}
