plugins {
    java
    alias(libs.plugins.paperweight)
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(25)
}

repositories {
    mavenCentral()
}

dependencies {
    // The whole server, not only its API: unloading has to reach Paper's own plugin lists.
    paperweight.paperDevBundle(libs.versions.paper.get())

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.launcher)
}

tasks {
    withType<JavaCompile>().configureEach {
        options.encoding = "UTF-8"
        options.release = 25
        options.compilerArgs.addAll(listOf("-Xlint:all,-processing,-classfile,-removal,-restricted", "-Werror"))
    }

    processResources {
        val properties = mapOf("version" to project.version.toString())
        inputs.properties(properties)
        filteringCharset = "UTF-8"
        filesMatching("paper-plugin.yml") {
            expand(properties)
        }
    }

    // Reproducible jars: the same source always gives the same hash.
    withType<AbstractArchiveTask>().configureEach {
        isPreserveFileTimestamps = false
        isReproducibleFileOrder = true
    }

    test {
        useJUnitPlatform()
        jvmArgs("--enable-native-access=ALL-UNNAMED")
    }
}
