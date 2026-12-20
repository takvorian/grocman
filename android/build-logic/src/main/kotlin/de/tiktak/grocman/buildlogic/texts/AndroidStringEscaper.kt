package de.tiktak.grocman.buildlogic.texts

/**
 * Writes a text as the content of an Android `<string>` element so that `getString` returns it unchanged (D20: texts
 * are plain text, the app renders them literally).
 *
 * The resource compiler gives several characters a meaning: `\` starts an escape, `'` and `"` are quotes, a leading `@`
 * or `?` makes a reference, white space is collapsed, `<` and `&` are XML. The text is therefore wrapped in double
 * quotes (keeps every blank and line break), and inside them `\`, `"`, `'`, `@` and `?` are escaped with a backslash,
 * line breaks and tabs become `\n` and `\t`, other control characters `\uXXXX`, `<` and `&` XML entities, and `>` the
 * escape `\u003e`: the resource merger writes `&gt;` back as `>`, and `]]>` is not allowed in XML content (H7).
 * `%` needs no escape because the element is written with `formatted="false"`.
 */
object AndroidStringEscaper {

    private const val QUOTE = '"'
    private const val FIRST_PRINTABLE = 0x20
    private const val DELETE = 0x7F
    private const val HEX_DIGITS = 4

    fun escape(text: String): String = buildString {
        append(QUOTE)
        text.forEach { append(escape(it)) }
        append(QUOTE)
    }

    private fun escape(c: Char): String = when (c) {
        '\\' -> "\\\\"
        '"' -> "\\\""
        '\'' -> "\\'"
        '@' -> "\\@"
        '?' -> "\\?"
        '\n' -> "\\n"
        '\t' -> "\\t"
        '<' -> "&lt;"
        '>' -> unicodeEscape(c)
        '&' -> "&amp;"
        else -> if (c.code < FIRST_PRINTABLE || c.code == DELETE) unicodeEscape(c) else c.toString()
    }

    private fun unicodeEscape(c: Char): String = "\\u" + c.code.toString(radix = 16).padStart(HEX_DIGITS, '0')
}
