plugins {
    `kotlin-dsl`
}

kotlin {
    jvmToolchain(21)
    compilerOptions {
        allWarningsAsErrors = true
    }
}

dependencies {
    compileOnly("com.android.tools.build:gradle-api:${libs.versions.agp.get()}")
    // Only for compiling the work action; at build time the generator runs in its own class loader.
    compileOnly(libs.openapi.generator)
    testImplementation(libs.junit)
    testImplementation(kotlin("test-junit"))
}

gradlePlugin {
    plugins {
        register("grocmanTexts") {
            id = "grocman.texts"
            implementationClass = "de.tiktak.grocman.buildlogic.texts.TextResourcesPlugin"
        }
        register("grocmanApiClient") {
            id = "grocman.api-client"
            implementationClass = "de.tiktak.grocman.buildlogic.api.ApiClientPlugin"
        }
    }
}
