package de.tiktak.grocman.core.ui

import androidx.compose.runtime.Composable
import de.tiktak.grocman.core.i18n.TextKey

/**
 * A message a view model wants to show: a text key with its arguments, resolved only when drawn, so that it follows a
 * language switch. [serverText] is a text the server already gave in the chosen language (field errors).
 */
data class UiMessage(val key: TextKey?, val arguments: List<String> = emptyList(), val serverText: String? = null) {
    companion object {
        fun of(key: TextKey, vararg arguments: String) = UiMessage(key, arguments.asList())

        fun server(text: String) = UiMessage(key = null, serverText = text)
    }
}

@Composable
fun UiMessage.resolve(): String = serverText ?: text(requireNotNull(key), *arguments.toTypedArray())
