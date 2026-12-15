pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
    }
}

rootProject.name = "messagio-kotlin"

// The Java SDK compiled from its own sources in packages/sdk-java, so the Kotlin wrapper always
// delegates to exactly the code that the Java suite tests. Build output stays under this package.
include(":java")
