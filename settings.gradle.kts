pluginManagement {
    includeBuild("build-logic")
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

plugins {
    // The toolchain of the build is Java 21; Gradle provisions it when missing.
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "Manna"

include(
    "manna-api",
    "manna-engine",
    "manna-discord",
    "manna-core",
    "manna-plugin",
    "manna-testkit",
    "manna-architecture-tests",
    "manna-benchmarks",
)

dependencyResolutionManagement {
    repositories {
        mavenCentral()
        maven("https://repo.papermc.io/repository/maven-public/")
    }
}
