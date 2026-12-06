import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("jvm") version "2.2.20"
    application
    // Kotlin coding conventions check: `./gradlew ktlintCheck` (also part of `check`), autofix: `./gradlew ktlintFormat`.
    id("org.jlleitschuh.gradle.ktlint") version "14.2.0"
}

group = "battleships"
version = "1.0.0"

repositories {
    mavenCentral()
}

dependencies {
    testImplementation(kotlin("test"))
    // Architecture tests. 1.0 beta on purpose: in 0.18.x `dependsOn` does not reject undeclared layer dependencies.
    testImplementation("com.lemonappdev:konsist:1.0.0-beta.1")
}

// Bytecode for Java 17, so the bot can be dropped into an older tournament runtime.
java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

application {
    mainClass.set("battleships.cli.MainKt")
}

tasks.named<JavaExec>("run") {
    // Logs land in the project root by default, next to README.md.
    workingDir = rootDir
}

ktlint {
    // Pinned: the plugin's default ktlint version may change between its patch releases.
    version = "1.5.0"
}

tasks.test {
    useJUnitPlatform()
}
