package de.tiktak.grocman.core.i18n

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import de.tiktak.grocman.core.i18n.generated.BuiltInTextResources
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/** The default texts built into the app (Q-I18N-4): readable without server, e.g. for the sign-in. */
interface BuiltInTexts {
    /** Languages with built-in texts, English first. */
    val languages: List<String>

    /** The built-in text of [key] in [language], `null` when the language or the key is not built in. */
    fun text(language: String, key: String): String?
}

/**
 * Built-in texts from the generated string resources: read with a configuration of the requested language, never of
 * the system language (A00.5).
 */
class ResourceBuiltInTexts(private val context: Context) : BuiltInTexts {

    override val languages: List<String> = BuiltInTextResources.languages

    private val resources = ConcurrentHashMap<String, Resources>()

    override fun text(language: String, key: String): String? {
        val id = BuiltInTextResources.ids[key] ?: return null
        if (language !in languages) {
            return null
        }
        return resources.getOrPut(language) { resourcesFor(language) }.getString(id)
    }

    private fun resourcesFor(language: String): Resources {
        val configuration = Configuration(context.resources.configuration)
        configuration.setLocale(Locale.forLanguageTag(language))
        return context.createConfigurationContext(configuration).resources
    }
}
