plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.kotlinx.serialization.json)
    // RomM's API (the player's own server): blocking calls, made off the main thread by the app.
    implementation(libs.okhttp)
    // Unpacks .NET for PC games (0BSD).
    implementation(libs.xz)
    testImplementation(kotlin("test"))
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.kotlinx.coroutines.core)
    // Runs the tests written with JUnit 4, which are left out without a word otherwise.
    testRuntimeOnly("org.junit.vintage:junit-vintage-engine:5.10.1")
}

tasks.test {
    useJUnitPlatform()
    // A test class that never ran must not look like one that passed.
    val written = fileTree("src/test/kotlin") { include("**/*Test.kt") }
    val results = reports.junitXml.outputLocation
    val some = (filter as org.gradle.api.internal.tasks.testing.filter.DefaultTestFilter).commandLineIncludePatterns
    doLast {
        if (some.isNotEmpty()) return@doLast
        val ran = results.get().asFile.list().orEmpty().map { it.removeSuffix(".xml").substringAfterLast('.') }.toSet()
        val skipped = written.files.map { it.nameWithoutExtension } - ran
        if (skipped.isNotEmpty()) throw GradleException("Tests that did not run: $skipped")
    }
}
