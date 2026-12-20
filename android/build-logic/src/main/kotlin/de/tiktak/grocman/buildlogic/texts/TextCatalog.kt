package de.tiktak.grocman.buildlogic.texts

import java.io.File
import java.io.StringReader
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.util.Properties

/**
 * The shipped texts of the backend (`<module>_<language>.properties`, UTF-8) restricted to the key prefixes the app
 * uses (`android.`, `common.`): language → key → text. English is the fallback language (Q-I18N-2).
 */
class TextCatalog private constructor(val texts: Map<String, Map<String, String>>) {

    /** The languages found, English first. */
    val languages: List<String> = texts.keys.sortedWith(compareBy<String> { it != FALLBACK_LANGUAGE }.thenBy { it })

    /** Every key of any language, sorted. */
    val allKeys: Set<String> = texts.values.flatMapTo(sortedSetOf()) { it.keys }

    companion object {
        const val FALLBACK_LANGUAGE = "en"
        private val FILE_NAME = Regex("^([a-z0-9-]+)_([A-Za-z0-9-]+)\\.properties$")

        /** Reads every text file in [files] and keeps the keys starting with one of [prefixes]. */
        fun read(files: Iterable<File>, prefixes: List<String>): TextCatalog {
            val texts = sortedMapOf<String, MutableMap<String, String>>()
            val fileOfKey = mutableMapOf<String, String>()
            files.sortedBy { it.name }.forEach { file ->
                val match = FILE_NAME.matchEntire(file.name) ?: error("Unexpected text file name ${file.name}")
                val language = match.groupValues[2]
                val entries = texts.getOrPut(language) { sortedMapOf() }
                parse(file).filterKeys { key -> prefixes.any(key::startsWith) }.forEach { (key, text) ->
                    val previous = fileOfKey.putIfAbsent("$language:$key", file.name)
                    check(previous == null) { "Key $key is defined in ${file.name} and $previous" }
                    entries[key] = text
                }
            }
            check(FALLBACK_LANGUAGE in texts) { "No English texts found" }
            return TextCatalog(texts)
        }

        /** Parses one properties file as strict UTF-8, like the backend does. */
        fun parse(file: File): Map<String, String> = parse(decodeUtf8(file.readBytes()), file.name)

        internal fun parse(content: String, name: String): Map<String, String> {
            val properties = Properties()
            try {
                properties.load(StringReader(content))
            } catch (malformed: IllegalArgumentException) {
                throw IllegalStateException("Malformed escape in $name: ${malformed.message}", malformed)
            }
            return properties.stringPropertyNames().associateWith(properties::getProperty)
        }

        private fun decodeUtf8(bytes: ByteArray): String =
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
                .removePrefix("\uFEFF")
    }
}
