package de.tiktak.grocman.buildlogic.texts

import java.io.File
import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

/**
 * Generates the built-in texts of the app (Q-I18N-4) from the backend's text files: `values/` (English) and
 * `values-<language>/` string resources, the key constants `TextKeys` and the resource table `BuiltInTextResources`.
 * Fixture files (debug only) add texts in one language that prove the escaping in a test.
 */
@CacheableTask
abstract class GenerateTextResources : DefaultTask() {

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val textFiles: ConfigurableFileCollection

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val fixtureFiles: ConfigurableFileCollection

    @get:Input
    abstract val keyPrefixes: ListProperty<String>

    @get:Input
    abstract val kotlinPackage: Property<String>

    @get:Input
    abstract val keyTypePackage: Property<String>

    @get:Input
    abstract val rPackage: Property<String>

    @get:OutputDirectory
    abstract val resOutput: DirectoryProperty

    @get:OutputDirectory
    abstract val kotlinOutput: DirectoryProperty

    @TaskAction
    fun generate() {
        val catalog = TextCatalog.read(textFiles.files, keyPrefixes.get())
        val fixtures = fixtureFiles.files.flatMap { TextCatalog.parse(it).entries }.associate { it.key to it.value }
        val duplicates = fixtures.keys.intersect(catalog.allKeys)
        check(duplicates.isEmpty()) { "Fixture keys $duplicates are real text keys" }
        TextKeyNames.requireDistinct(catalog.allKeys + fixtures.keys)
        val writer = TextSourceWriter(kotlinPackage.get(), keyTypePackage.get(), rPackage.get())
        val res = resOutput.get().asFile.also { it.deleteRecursively() }
        catalog.texts.forEach { (language, texts) ->
            write(File(res, "${valuesDirectory(language)}/$STRINGS_FILE"), writer.stringsXml(texts))
        }
        if (fixtures.isNotEmpty()) {
            write(File(res, "values/$FIXTURES_FILE"), writer.stringsXml(fixtures, translatable = false))
        }
        val kotlin = kotlinOutput.get().asFile.also { it.deleteRecursively() }
        val packageDirectory = File(kotlin, kotlinPackage.get().replace('.', '/'))
        write(File(packageDirectory, "TextKeys.kt"), writer.textKeys(catalog.allKeys))
        write(
            File(packageDirectory, "BuiltInTextResources.kt"),
            writer.builtInResources(catalog.allKeys + fixtures.keys, catalog.languages),
        )
    }

    private fun write(file: File, content: String) {
        file.parentFile.mkdirs()
        file.writeText(content, Charsets.UTF_8)
    }

    companion object {
        private const val STRINGS_FILE = "texts.xml"
        private const val FIXTURES_FILE = "text_fixtures.xml"

        /** `en` → `values`, `de` → `values-de`, `pt-BR` → `values-b+pt+BR`. */
        fun valuesDirectory(language: String): String = when {
            language == TextCatalog.FALLBACK_LANGUAGE -> "values"
            '-' in language -> "values-b+" + language.replace('-', '+')
            else -> "values-$language"
        }
    }
}
