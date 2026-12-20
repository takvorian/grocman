package de.tiktak.grocman.buildlogic.texts

/** Writes the generated `strings` resources and Kotlin sources of the texts. */
class TextSourceWriter(private val kotlinPackage: String, private val keyTypePackage: String, private val rPackage: String) {

    /** `<resources>` with one string per key; [translatable] false marks texts that exist in one language only. */
    fun stringsXml(texts: Map<String, String>, translatable: Boolean = true): String = buildString {
        appendLine("<?xml version=\"1.0\" encoding=\"utf-8\"?>")
        appendLine(GENERATED_XML_COMMENT)
        appendLine("<resources>")
        val translatableAttribute = if (translatable) "" else " translatable=\"false\""
        texts.toSortedMap().forEach { (key, text) ->
            append("    <string name=\"").append(TextKeyNames.resourceName(key)).append('"')
            append(" formatted=\"false\"").append(translatableAttribute).append('>')
            append(AndroidStringEscaper.escape(text)).appendLine("</string>")
        }
        appendLine("</resources>")
    }

    /** The object `TextKeys` with one constant per key: a key that is not in the text files does not compile. */
    fun textKeys(keys: Set<String>): String = buildString {
        appendHeader()
        appendLine("import $keyTypePackage.TextKey")
        appendLine()
        appendLine("/** Every text key of the app (Q-I18N-8): a key that is missing in the backend text files does not compile. */")
        appendLine("object TextKeys {")
        keys.sorted().forEach { key ->
            appendLine("    val ${TextKeyNames.constantName(key)}: TextKey = TextKey(\"$key\")")
        }
        appendLine()
        appendLine("    /** Every key by the name of its constant; for the key-consistency test. */")
        appendChunkedMap("byConstantName", "TextKey", keys.sorted().map { TextKeyNames.constantName(it) to it }) {
            (name, _) -> "\"$name\" to $name"
        }
        appendLine("}")
    }

    /** The resource ids of the built-in texts by key, and the built-in languages (Q-I18N-4). */
    fun builtInResources(keys: Set<String>, languages: List<String>): String = buildString {
        appendHeader()
        appendLine("import $rPackage.R")
        appendLine()
        appendLine("/** The texts built into the app as resources (Q-I18N-4). */")
        appendLine("object BuiltInTextResources {")
        appendLine("    /** Languages with built-in texts, English (the fallback) first. */")
        appendLine("    val languages: List<String> = listOf(${languages.joinToString { "\"$it\"" }})")
        appendLine()
        appendLine("    /** String resource id by text key. */")
        appendChunkedMap("ids", "Int", keys.sorted().map { it to it }) { (key, _) ->
            "\"$key\" to R.string.${TextKeyNames.resourceName(key)}"
        }
        appendLine("}")
    }

    private fun StringBuilder.appendHeader() {
        appendLine(GENERATED_KOTLIN_COMMENT)
        appendLine("package $kotlinPackage")
        appendLine()
    }

    /** A map built in chunks, so that no generated method comes near the JVM's size limit. */
    private fun <T> StringBuilder.appendChunkedMap(name: String, valueType: String, entries: List<T>, entry: (T) -> String) {
        val chunks = entries.chunked(CHUNK_SIZE)
        appendLine("    val $name: Map<String, $valueType> =")
        appendLine("        buildMap {")
        chunks.indices.forEach { index -> appendLine("            ${name}Part$index(this)") }
        appendLine("        }")
        chunks.forEachIndexed { index, chunk ->
            appendLine()
            appendLine("    private fun ${name}Part$index(target: MutableMap<String, $valueType>) {")
            appendLine("        target.putAll(")
            appendLine("            listOf(")
            chunk.forEach { appendLine("                ${entry(it)},") }
            appendLine("            ),")
            appendLine("        )")
            appendLine("    }")
        }
    }

    private companion object {
        const val CHUNK_SIZE = 250
        const val GENERATED_XML_COMMENT = "<!-- Generated from the backend text files by the grocman.texts plugin. Do not edit. -->"
        const val GENERATED_KOTLIN_COMMENT = "// Generated from the backend text files by the grocman.texts plugin. Do not edit."
    }
}
