// Kotlin wrapper over the Java SDK: suspend functions, data classes and a sealed error
// hierarchy, with every request delegated to dev.msgmcp so behaviour stays identical.
plugins {
    kotlin("jvm") version "2.4.20"
    `java-library`
}

group = "io.messag"
version = "0.1.0"

kotlin {
    // The Java SDK targets Java 21 (records, sealed types, pattern matching), so the wrapper does too.
    jvmToolchain(21)
    explicitApi()
    compilerOptions {
        allWarningsAsErrors.set(true)
    }
}

dependencies {
    api(project(":java"))
    api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
    testImplementation(platform("org.junit:junit-bom:5.14.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// The JVM conformance support (fake exchange, vector comparison) is shared with the Java suite:
// the Kotlin harness compiles it from packages/sdk-java so both replay the vectors identically.
sourceSets {
    test {
        java {
            include("dev/msgmcp/sdk/Conformance*.java")
        }
    }
}

tasks.jar {
    archiveBaseName.set("messagio-kotlin")
    manifest { attributes("Automatic-Module-Name" to "dev.msgmcp.sdk.kotlin") }
    from("LICENSE") { into("META-INF") }
}

tasks.test {
    useJUnitPlatform()
    // The CRM vector tests read the shared contracts from the repository.
    systemProperty("msgmcp.contracts", rootDir.resolve("../../contracts/v1").canonicalPath)
    systemProperty("msgmcp.conformance", rootDir.resolve("../../contracts/conformance/v1").canonicalPath)
    testLogging.showStandardStreams = true
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
