plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.room)
    alias(libs.plugins.kover)
    id("grocman.texts")
    id("grocman.api-client")
}

/** The backend of this monorepo: texts (Q-I18N-4) and API contract come from there. */
val backendDirectory: Directory = rootProject.layout.projectDirectory.dir("../backend")

/**
 * Release signing (later from CI secrets): all four environment variables or none. Without them a release build stays
 * unsigned. The repository never contains a keystore or a password.
 */
val releaseSigning: Map<String, String?> =
    listOf("GROCMAN_KEYSTORE_FILE", "GROCMAN_KEYSTORE_PASSWORD", "GROCMAN_KEY_ALIAS", "GROCMAN_KEY_PASSWORD")
        .associateWith { providers.environmentVariable(it).orNull }

android {
    namespace = "de.tiktak.grocman"
    // Compose BOM 2026.12 needs compileSdk 37.1 or later; 37.2 is the current stable minor version.
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "de.tiktak.grocman"
        minSdk = 26
        targetSdk = 37
        // CI sets a growing number so that a phone accepts every new build as an update.
        versionCode = providers.environmentVariable("GROCMAN_VERSION_CODE").orNull?.toInt() ?: 1
        versionName = providers.environmentVariable("GROCMAN_VERSION_NAME").orNull ?: "0.0.1-dev"
    }

    signingConfigs {
        if (releaseSigning.values.all { !it.isNullOrBlank() }) {
            create("release") {
                storeFile = file(releaseSigning.getValue("GROCMAN_KEYSTORE_FILE")!!)
                storePassword = releaseSigning.getValue("GROCMAN_KEYSTORE_PASSWORD")
                keyAlias = releaseSigning.getValue("GROCMAN_KEY_ALIAS")
                keyPassword = releaseSigning.getValue("GROCMAN_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // A00.5: the language is switched inside the app, independent of the system language, so every language must be in
    // the base APK (no language splits of an app bundle).
    bundle {
        language {
            enableSplit = false
        }
    }

    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "/META-INF/LICENSE*.md")
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }

    // Q-QA-6: every Lint warning fails the build; MissingTranslation guards the German texts.
    lint {
        abortOnError = true
        warningsAsErrors = true
        checkDependencies = false
        // The built-in texts are generated resources: without this Lint would not see them (MissingTranslation).
        checkGeneratedSources = true
        error += "MissingTranslation"
        lintConfig = file("lint.xml")
    }
}

kotlin {
    compilerOptions {
        // Q-QA-6: compiler warnings are errors.
        allWarningsAsErrors = true
    }
}

androidComponents {
    // Unit tests run for the debug build only; the release build has the same code.
    beforeVariants(selector().withBuildType("release")) { variant ->
        variant.hostTests[com.android.build.api.variant.HostTestBuilder.UNIT_TEST_TYPE]?.enable = false
    }
}

grocmanTexts {
    textDirectory = backendDirectory.dir("src/main/resources/i18n")
    fixtureDirectory = layout.projectDirectory.dir("src/textFixtures")
    keyPrefixes = listOf("android.", "common.")
    kotlinPackage = "de.tiktak.grocman.core.i18n.generated"
    keyTypePackage = "de.tiktak.grocman.core.i18n"
}

grocmanApiClient {
    contract = backendDirectory.file("openapi/openapi.json")
    packageName = "de.tiktak.grocman.core.network.generated"
}

room {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    openApiGenerator(libs.openapi.generator)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.fragment)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.biometric)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.lifecycle.viewmodel.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.retrofit)
    implementation(libs.retrofit.kotlinx.serialization)
    implementation(libs.okhttp)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.androidx.navigation.testing)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.hilt.android.testing)
    kspTest(libs.hilt.compiler)
    debugImplementation(libs.compose.ui.test.manifest)
}

// ---------------------------------------------------------------------------------------------------------------------
// Tests

/** Test classes that run only on request against a running backend (not part of `check`). */
val contractSmokeTests = "*ContractSmokeTest"

tasks.withType<Test>().configureEach {
    maxHeapSize = "1536m"
    maxParallelForks = 1
    systemProperty("grocman.textDirectory", backendDirectory.dir("src/main/resources/i18n").asFile.absolutePath)
    systemProperty("grocman.sourceDirectory", layout.projectDirectory.dir("src/main/kotlin").asFile.absolutePath)
    systemProperty("grocman.fixtureDirectory", layout.projectDirectory.dir("src/textFixtures").asFile.absolutePath)
    if (name != "contractSmokeTest") {
        filter.excludeTestsMatching(contractSmokeTests)
    }
}

/** `./gradlew :app:contractSmokeTest -PgrocmanServer=http://localhost:18600`: the real API layer against a backend. */
tasks.register<Test>("contractSmokeTest") {
    description = "Runs the API layer against a running backend (-PgrocmanServer=<address>)."
    group = "verification"
    val unitTests = tasks.named<Test>("testDebugUnitTest")
    testClassesDirs = files(unitTests.map { it.testClassesDirs })
    classpath = files(unitTests.map { it.classpath })
    dependsOn(unitTests.map { it.taskDependencies })
    filter.includeTestsMatching(contractSmokeTests)
    systemProperty("grocman.server", providers.gradleProperty("grocmanServer").getOrElse(""))
    outputs.upToDateWhen { false }
}

// ---------------------------------------------------------------------------------------------------------------------
// Coverage (Q-QA-2): ≥ 90 % lines for view models, repositories, business logic and data access.
// Not counted, as Q-QA-2 allows: Compose UI (composable functions, the `ui` packages that hold them), generated code
// (API client, text keys, Hilt, Room, R), the framework entry points and the thin device adapters (`@DeviceAdapter`,
// D7: tested with fakes and on the device). Everything else counts.

kover {
    reports {
        filters {
            excludes {
                annotatedBy(
                    "androidx.compose.runtime.Composable",
                    "dagger.Module",
                    "dagger.hilt.android.AndroidEntryPoint",
                    "dagger.hilt.android.HiltAndroidApp",
                    "de.tiktak.grocman.core.device.DeviceAdapter",
                    // Every class Dagger/Hilt generates (factories of @Provides methods, components, injectors).
                    "dagger.internal.DaggerGenerated",
                )
                packages(
                    "de.tiktak.grocman.core.network.generated",
                    "de.tiktak.grocman.core.i18n.generated",
                    "hilt_aggregated_deps",
                    "dagger.hilt.internal.aggregatedroot.codegen",
                )
                classes(
                    "de.tiktak.grocman.*.ui.*",
                    "*ComposableSingletons*",
                    "*_Factory",
                    "*_Factory\$*",
                    "*_MembersInjector",
                    "*_HiltModules*",
                    "*_GeneratedInjector",
                    "*_ComponentTreeDeps",
                    "*_HiltComponents*",
                    "Hilt_*",
                    "*.Hilt_*",
                    "*_Impl",
                    "*_Impl\$*",
                    "de.tiktak.grocman.BuildConfig",
                    "de.tiktak.grocman.R",
                    "de.tiktak.grocman.R\$*",
                )
            }
        }
        variant("debug") {
            verify {
                rule("Q-QA-2: lines of view models, repositories, business logic and data access") {
                    minBound(90)
                }
            }
        }
    }
}

tasks.named("check") {
    dependsOn("koverVerifyDebug")
}
