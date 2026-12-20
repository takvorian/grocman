package de.tiktak.grocman.buildlogic.api

import com.android.build.api.variant.AndroidComponentsExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property

/** Settings of the `grocman.api-client` plugin. */
interface ApiClientExtension {
    /** The committed API contract of the backend. */
    val contract: RegularFileProperty

    /** Package of the generated DTOs and interfaces. */
    val packageName: Property<String>
}

/**
 * Generates the API client from the backend contract at build time (not committed) and adds it to every variant. The
 * generator's own dependency comes from the configuration `openApiGenerator`.
 */
class ApiClientPlugin : Plugin<Project> {

    override fun apply(project: Project) {
        val settings = project.extensions.create("grocmanApiClient", ApiClientExtension::class.java)
        val generator = project.configurations.create(CONFIGURATION) {
            isCanBeConsumed = false
            isCanBeResolved = true
            description = "OpenAPI Generator, run in its own class loader."
        }
        project.plugins.withId("com.android.application") {
            project.extensions.getByType(AndroidComponentsExtension::class.java).onVariants { variant ->
                val task = project.tasks.register(
                    "generate${variant.name.replaceFirstChar(Char::titlecase)}ApiClient",
                    GenerateApiClient::class.java,
                ) {
                    description = "Generates DTOs and Retrofit interfaces from the backend API contract."
                    contract.set(settings.contract)
                    packageName.set(settings.packageName)
                    generatorClasspath.from(generator)
                }
                variant.sources.kotlin?.addGeneratedSourceDirectory(task, GenerateApiClient::outputDirectory)
            }
        }
    }

    private companion object {
        const val CONFIGURATION = "openApiGenerator"
    }
}
