package de.tiktak.grocman.buildlogic.texts

import com.android.build.api.variant.AndroidComponentsExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property

/** Settings of the `grocman.texts` plugin. */
interface TextResourcesExtension {
    /** The backend's `i18n` directory with `<module>_<language>.properties`. */
    val textDirectory: DirectoryProperty

    /** Directory with fixture texts (`*.properties`, one language) that only the debug build contains. */
    val fixtureDirectory: DirectoryProperty

    /** Key prefixes the app uses, e.g. `android.` and `common.`. */
    val keyPrefixes: ListProperty<String>

    /** Package of the generated Kotlin sources. */
    val kotlinPackage: Property<String>

    /** Package of the type `TextKey` the generated constants use. */
    val keyTypePackage: Property<String>
}

/** Generates the app's built-in texts from the backend text files for every variant (Q-I18N-4, D20). */
class TextResourcesPlugin : Plugin<Project> {

    override fun apply(project: Project) {
        val settings = project.extensions.create("grocmanTexts", TextResourcesExtension::class.java)
        project.plugins.withId("com.android.application") {
            val components = project.extensions.getByType(AndroidComponentsExtension::class.java)
            components.onVariants { variant ->
                val task = project.tasks.register(
                    "generate${variant.name.replaceFirstChar(Char::titlecase)}TextResources",
                    GenerateTextResources::class.java,
                ) {
                    textFiles.from(settings.textDirectory.asFileTree.matching { include(TEXT_FILES) })
                    if (variant.buildType == DEBUG) {
                        fixtureFiles.from(settings.fixtureDirectory.asFileTree.matching { include(FIXTURE_FILES) })
                    }
                    keyPrefixes.set(settings.keyPrefixes)
                    kotlinPackage.set(settings.kotlinPackage)
                    keyTypePackage.set(settings.keyTypePackage)
                    rPackage.set(variant.namespace)
                }
                variant.sources.res?.addGeneratedSourceDirectory(task, GenerateTextResources::resOutput)
                variant.sources.kotlin?.addGeneratedSourceDirectory(task, GenerateTextResources::kotlinOutput)
            }
        }
    }

    private companion object {
        const val DEBUG = "debug"
        const val TEXT_FILES = "*_*.properties"
        const val FIXTURE_FILES = "*.properties"
    }
}
