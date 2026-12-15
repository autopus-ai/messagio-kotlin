// Compiles packages/sdk-java/src/main/java unchanged, with the flags of its build.sh, into the
// automatic module dev.msgmcp.sdk. Nothing here edits or copies the Java sources.
plugins {
    `java-library`
}

group = "io.messag"
version = "0.1.0"

sourceSets {
    main {
        java.setSrcDirs(listOf("src/main/java"))
        resources.setSrcDirs(emptyList<String>())
    }
    test {
        java.setSrcDirs(emptyList<String>())
        resources.setSrcDirs(emptyList<String>())
    }
}

java {
    toolchain { languageVersion.set(JavaLanguageVersion.of(21)) }
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(21)
    options.compilerArgs.addAll(listOf("-Xlint:all", "-Werror"))
}

tasks.jar {
    archiveBaseName.set("messagio-java")
    manifest {
        attributes("Automatic-Module-Name" to "dev.msgmcp.sdk", "Implementation-Version" to "0.1.0")
    }
}
