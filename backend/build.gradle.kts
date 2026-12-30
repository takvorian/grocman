import org.springframework.boot.gradle.plugin.SpringBootPlugin

plugins {
    java
    jacoco
    alias(libs.plugins.spring.boot)
}

group = "de.tiktak.grocman"
version = "0.1.0-SNAPSHOT"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

val mockitoAgent: Configuration = configurations.create("mockitoAgent")

repositories {
    mavenCentral()
}

dependencies {
    implementation(platform(SpringBootPlugin.BOM_COORDINATES))
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.springframework.boot:spring-boot-starter-liquibase")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.springframework.boot:spring-boot-starter-security")
    implementation("org.springframework.boot:spring-boot-starter-session-jdbc")
    implementation(libs.springdoc.webmvc.ui)
    // labels (FM-QR): PDF and QR code, both Apache-2.0
    implementation(libs.pdfbox)
    implementation(libs.zxing.core)
    // outbound requests (module barcode): the JDK's client cannot check the address a name resolves to before it
    // connects, this one takes a resolver of its own
    implementation("org.apache.httpcomponents.client5:httpclient5")
    // mails (module notification.domain.SmtpClient): only the SMTP client, because the server is a setting and Spring's
    // JavaMailSender has no time limit for a whole mail (EPL-2.0, GPL-2.0 with Classpath Exception or BSD-3-Clause)
    implementation("org.eclipse.angus:angus-mail")
    // compiled against in one place only (file.persistence.MariaDbBinaryUploads reads the URL with the driver's own
    // parser, ArchitectureTest), shipped like the other drivers
    compileOnly("org.mariadb.jdbc:mariadb-java-client")
    runtimeOnly("org.mariadb.jdbc:mariadb-java-client")
    runtimeOnly("org.postgresql:postgresql")
    runtimeOnly("com.h2database:h2")

    testImplementation(platform(SpringBootPlugin.BOM_COORDINATES))
    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
    testImplementation("org.springframework.boot:spring-boot-starter-security-test")
    testImplementation("org.testcontainers:testcontainers-mariadb")
    testImplementation("org.testcontainers:testcontainers-postgresql")
    testImplementation(libs.archunit.junit5)
    // an SMTP server inside the JVM (Apache-2.0)
    testImplementation(libs.greenmail) {
        exclude(group = "org.eclipse.angus", module = "jakarta.mail") // the same classes as angus-mail
        exclude(group = "junit") // its JUnit 4 rule is not used
    }
    // the ArchitectureTest fixture that depends on the drivers' own classes
    testCompileOnly("org.mariadb.jdbc:mariadb-java-client")
    testCompileOnly("org.postgresql:postgresql")
    testCompileOnly("com.h2database:h2")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    mockitoAgent(platform(SpringBootPlugin.BOM_COORDINATES))
    mockitoAgent("org.mockito:mockito-core") { isTransitive = false }
}

// Q-QA-6: compiler warnings are errors.
tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-Xlint:all", "-Werror"))
}

springBoot {
    buildInfo {
        // A changing timestamp would defeat up-to-date checks; the version is what /system/info reports.
        excludes = setOf("time")
    }
}

// ---------------------------------------------------------------------------------------------
// Test matrix (Q-QA-4): unit tests are *Test, integration tests are *IT.
// `test` runs both against H2; the two other tasks run every *IT against Testcontainers databases.
// The database is selected by the system property `grocman.test.database` (see TestDatabase).
// ---------------------------------------------------------------------------------------------
val testDatabaseProperty = "grocman.test.database"

tasks.withType<Test>().configureEach {
    // The cached Spring contexts stay alive for the whole run. Measured on 2026-12-29 (H2 run, 4,224 tests): about
    // 870 MB of live objects from the sixth minute on, of which the shared in-memory database held about 35 MB at the
    // end; most of the rest are the 12 contexts (roughly 55 MB each, growing with every module) and what ArchUnit
    // imported. With 1 GB the larger tests (40,000 journal rows, the 10 MiB uploads) ran out of memory in two runs of
    // three.
    maxHeapSize = "1536m"
    // Spring's default of 32 contexts fills any heap; most of them serve one test class only, and the shared one stays,
    // because it is the one used most recently.
    systemProperty("spring.test.context.cache.maxSize", "12")
    // The application must not depend on the JVM time zone; CI runs in UTC, so tests run in a zone with DST.
    systemProperty("user.timezone", "Europe/Berlin")
    // Load Mockito as agent instead of dynamically at run time (JDK 21+ warns about dynamic agents).
    jvmArgumentProviders.add(CommandLineArgumentProvider { listOf("-javaagent:${mockitoAgent.singleFile}") })
}

tasks.test {
    useJUnitPlatform()
    filter {
        includeTestsMatching("*Test")
        includeTestsMatching("*IT")
    }
    systemProperty(testDatabaseProperty, "h2")
}

fun registerDatabaseIntegrationTest(taskName: String, database: String) =
    tasks.register<Test>(taskName) {
        description = "Runs all *IT integration tests against $database (Testcontainers)."
        group = LifecycleBasePlugin.VERIFICATION_GROUP
        testClassesDirs = sourceSets.test.get().output.classesDirs
        classpath = sourceSets.test.get().runtimeClasspath
        useJUnitPlatform()
        filter { includeTestsMatching("*IT") }
        systemProperty(testDatabaseProperty, database)
        shouldRunAfter(tasks.test)
    }

val integrationTestMariadb = registerDatabaseIntegrationTest("integrationTestMariadb", "mariadb")
val integrationTestPostgres = registerDatabaseIntegrationTest("integrationTestPostgres", "postgres")

// API-C-12: regenerates backend/openapi/openapi.json from the running application context.
tasks.register<Test>("updateOpenApi") {
    description = "Rewrites openapi/openapi.json from the current code."
    group = "documentation"
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    useJUnitPlatform()
    filter { includeTestsMatching("*OpenApiContractTest") }
    systemProperty(testDatabaseProperty, "h2")
    systemProperty("grocman.openapi.update", "true")
    outputs.upToDateWhen { false }
}

// ---------------------------------------------------------------------------------------------
// Coverage (Q-QA-2): >= 90 % lines, >= 80 % branches over all three test runs.
// Excluded only: the main class and pure configuration classes: *Config in a config package, containing only
// @Bean methods and no nested classes (enforced by ArchitectureTest).
// ---------------------------------------------------------------------------------------------
jacoco {
    toolVersion = libs.versions.jacoco.get()
}

val coverageExclusions = listOf(
    "de/tiktak/grocman/GrocmanApplication.class",
    "de/tiktak/grocman/*/config/*Config.class",
)
val coveredTestTasks = listOf(tasks.test, integrationTestMariadb, integrationTestPostgres)

fun JacocoReportBase.useAllTestRuns() {
    coveredTestTasks.forEach { executionData(it.get()) }
    sourceSets(sourceSets.main.get())
    classDirectories.setFrom(sourceSets.main.get().output.classesDirs.map { dir ->
        fileTree(dir) { exclude(coverageExclusions) }
    })
}

tasks.jacocoTestReport {
    dependsOn(coveredTestTasks)
    useAllTestRuns()
    reports {
        xml.required = true
        html.required = true
    }
}

tasks.jacocoTestCoverageVerification {
    dependsOn(coveredTestTasks)
    useAllTestRuns()
    violationRules {
        rule {
            limit {
                counter = "LINE"
                minimum = "0.90".toBigDecimal()
            }
            limit {
                counter = "BRANCH"
                minimum = "0.80".toBigDecimal()
            }
        }
    }
}

tasks.check {
    dependsOn(integrationTestMariadb, integrationTestPostgres, tasks.jacocoTestReport, tasks.jacocoTestCoverageVerification)
}
