package de.tiktak.grocman.core.i18n

import java.text.Collator
import java.util.Locale

/** A language the user can choose (A00.5): built into the app or offered by the server. */
data class Language(val code: String, val name: String)

/** Builds the list of selectable languages. */
object Languages {

    /**
     * The built-in languages plus the server's, sorted by name; the server's name wins (it is data the administrator
     * maintains, W25), a built-in language is named in its own language (`Deutsch`). The order follows the rules of
     * [sortLanguage], the language in use (H7: `Österreichisch` next to `Norsk`, not after `Zulu`).
     */
    fun merge(builtIn: List<String>, server: List<Language>, sortLanguage: String): List<Language> {
        val byCode = linkedMapOf<String, Language>()
        builtIn.forEach { code -> byCode[code] = Language(code, nativeName(code)) }
        server.forEach { byCode[it.code] = it }
        val collator = Collator.getInstance(Locale.forLanguageTag(sortLanguage))
        return byCode.values.sortedWith(compareBy(collator) { it.name })
    }

    /**
     * The language to use: the chosen one if it can be shown, else the system language if it is built in, else
     * English (Q-I18N-2).
     */
    fun effective(chosen: String?, systemLanguage: String, builtIn: List<String>): String = when {
        chosen != null -> chosen
        systemLanguage in builtIn -> systemLanguage
        else -> Texts.ENGLISH
    }

    fun nativeName(code: String): String {
        val locale = Locale.forLanguageTag(code)
        return locale.getDisplayName(locale).replaceFirstChar { it.titlecase(locale) }.ifEmpty { code }
    }
}
