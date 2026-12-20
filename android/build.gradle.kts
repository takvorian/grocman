plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.room) apply false
    alias(libs.plugins.kover) apply false
}

// `check` also runs the tests of the build logic (text resource generation and its escaping).
tasks.register("check") {
    group = "verification"
    description = "Runs all checks of the app and of the build logic."
    dependsOn(":app:check", gradle.includedBuild("build-logic").task(":check"))
}
