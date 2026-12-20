package de.tiktak.grocman.buildlogic.api

import java.io.File
import javax.inject.Inject
import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.workers.WorkAction
import org.gradle.workers.WorkParameters
import org.gradle.workers.WorkerExecutor
import org.openapitools.codegen.DefaultGenerator
import org.openapitools.codegen.config.CodegenConfigurator

/**
 * Generates the DTOs and Retrofit interfaces from the backend's committed API contract (`backend/openapi/openapi.json`)
 * with OpenAPI Generator (`kotlin`, library `jvm-retrofit2`, kotlinx.serialization). The generator runs in a class
 * loader of its own, so that its dependencies never meet those of the Android Gradle plugin.
 */
@CacheableTask
abstract class GenerateApiClient @Inject constructor(private val workers: WorkerExecutor) : DefaultTask() {

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val contract: RegularFileProperty

    @get:Classpath
    abstract val generatorClasspath: ConfigurableFileCollection

    @get:Input
    abstract val packageName: Property<String>

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun generate() {
        workers.classLoaderIsolation { classpath.from(generatorClasspath) }
            .submit(GenerateApiClientAction::class.java) {
                contract.set(this@GenerateApiClient.contract)
                packageName.set(this@GenerateApiClient.packageName)
                outputDirectory.set(this@GenerateApiClient.outputDirectory)
                workDirectory.set(temporaryDir)
            }
    }
}

interface GenerateApiClientParameters : WorkParameters {
    val contract: RegularFileProperty
    val packageName: Property<String>
    val outputDirectory: DirectoryProperty
    val workDirectory: Property<File>
}

/** Runs OpenAPI Generator and keeps only the Kotlin sources. */
abstract class GenerateApiClientAction : WorkAction<GenerateApiClientParameters> {

    override fun execute() {
        val work = parameters.workDirectory.get().also { it.deleteRecursively() }
        val configurator = CodegenConfigurator()
            .setGeneratorName(GENERATOR)
            .setLibrary(LIBRARY)
            .setInputSpec(parameters.contract.get().asFile.absolutePath)
            .setOutputDir(work.absolutePath)
            .setPackageName(parameters.packageName.get())
            .setValidateSpec(true)
        OPTIONS.forEach { (name, value) -> configurator.addAdditionalProperty(name, value) }
        TYPE_MAPPINGS.forEach { (name, value) -> configurator.addTypeMapping(name, value) }
        GLOBAL_PROPERTIES.forEach { (name, value) -> configurator.addGlobalProperty(name, value) }
        DefaultGenerator().opts(configurator.toClientOptInput()).generate()

        val output = parameters.outputDirectory.get().asFile.also { it.deleteRecursively() }
        File(work, SOURCE_FOLDER).copyRecursively(output)
    }

    private companion object {
        const val GENERATOR = "kotlin"
        const val LIBRARY = "jvm-retrofit2"
        const val SOURCE_FOLDER = "src/main/kotlin"
        val OPTIONS = mapOf(
            "serializationLibrary" to "kotlinx_serialization",
            "useCoroutines" to true,
            // A permission or other enum value that a newer server adds must not break an older app.
            "enumUnknownDefaultCase" to true,
            "sourceFolder" to SOURCE_FOLDER,
        )
        /** The server sends instants (UTC, ISO-8601); the app works with `java.time.Instant` (API 26+). */
        val TYPE_MAPPINGS = mapOf("DateTime" to "java.time.Instant")
        /** Models, interfaces and the one support file they need; no docs, tests, build files or HTTP client. */
        val GLOBAL_PROPERTIES = mapOf(
            "models" to "",
            "apis" to "",
            "supportingFiles" to "CollectionFormats.kt",
            "modelDocs" to "false",
            "apiDocs" to "false",
            "modelTests" to "false",
            "apiTests" to "false",
        )
    }
}
