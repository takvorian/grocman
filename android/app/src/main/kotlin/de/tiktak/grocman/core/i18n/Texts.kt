package de.tiktak.grocman.core.i18n

/**
 * The texts of the chosen language at one moment (A00.5, Q-I18N-4). Lookup order: server text of the chosen language →
 * built-in text of that language → server text in English → built-in English → the key itself.
 *
 * A new [Texts] is published when the language or the server texts change; every screen reads it from the composition
 * and is redrawn at once, without restarting the activity.
 */
class Texts(
    val language: String,
    private val serverTexts: Map<String, String>,
    private val serverEnglish: Map<String, String>,
    private val builtIn: BuiltInTexts,
) {
    val formats: Formats = Formats.forLanguage(language)

    operator fun get(key: TextKey): String = lookup(key.value)

    /** The text with its placeholders replaced literally by [arguments] (`{0}` = first argument). */
    fun get(key: TextKey, vararg arguments: String): String = Placeholders.fill(lookup(key.value), arguments.asList())

    private fun lookup(key: String): String = serverTexts[key]
        ?: builtIn.text(language, key)
        ?: serverEnglish[key]
        ?: builtIn.text(ENGLISH, key)
        ?: key

    companion object {
        const val ENGLISH = "en"
    }
}
