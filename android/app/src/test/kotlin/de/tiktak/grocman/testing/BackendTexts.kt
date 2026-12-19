package de.tiktak.grocman.testing

import java.io.File
import java.util.Properties

/** The backend's text files as the build reads them (system properties set by the Gradle test task). */
object BackendTexts {
    private val PREFIXES = listOf("android.", "common.")

    val textDirectory: File get() = File(requireNotNull(System.getProperty("grocman.textDirectory")))
    val sourceDirectory: File get() = File(requireNotNull(System.getProperty("grocman.sourceDirectory")))
    val fixtureDirectory: File get() = File(requireNotNull(System.getProperty("grocman.fixtureDirectory")))

    /** Key → text of every `*_<language>.properties` file, limited to the app's prefixes. */
    fun texts(language: String): Map<String, String> = textDirectory.listFiles { file -> file.name.endsWith("_$language.properties") }
        .orEmpty()
        .flatMap { read(it).entries }
        .filter { entry -> PREFIXES.any(entry.key::startsWith) }
        .associate { it.key to it.value }

    fun fixtures(): Map<String, String> = fixtureDirectory.listFiles().orEmpty().flatMap { read(it).entries }.associate { it.key to it.value }

    fun read(file: File): Map<String, String> {
        val properties = Properties()
        file.reader(Charsets.UTF_8).use(properties::load)
        return properties.stringPropertyNames().associateWith(properties::getProperty)
    }
}
