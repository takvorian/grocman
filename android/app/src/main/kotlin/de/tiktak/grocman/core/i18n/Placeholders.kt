package de.tiktak.grocman.core.i18n

/**
 * Replaces the placeholders `{0}`, `{1}` … of a text literally (D20): the only syntax of a text. No `String.format`,
 * no resource formatting; a placeholder without argument stays as it is, everything else is plain text.
 */
object Placeholders {

    private val PLACEHOLDER = Regex("\\{(0|[1-9]\\d{0,8})}")

    fun fill(text: String, arguments: List<String>): String {
        if (arguments.isEmpty()) {
            return text
        }
        return PLACEHOLDER.replace(text) { match ->
            arguments.getOrNull(match.groupValues[1].toInt()) ?: match.value
        }
    }
}
