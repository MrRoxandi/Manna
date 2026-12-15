// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jlleitschuh.gradle.ktlint")
    id("dev.detekt")
}

val libs = the<VersionCatalogsExtension>().named("libs")

// The bytecode is always Java 21, so one jar runs on Paper 1.21.x (Java 21) and 26.x (Java 25).
// -PjavaToolchain=25 only changes the JDK that compiles, for checks against Paper built for Java 25.
val javaToolchain = providers.gradleProperty("javaToolchain").orNull?.toInt() ?: 21

kotlin {
    jvmToolchain(javaToolchain)
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21
        allWarningsAsErrors = true
        freeCompilerArgs.add("-Xjsr305=strict")
    }
}

// A compatibility check compiles against libraries built for a newer Java than the bytecode it emits.
// The default build keeps Gradle's check, so a Java 25 dependency never slips into the plugin.
if (javaToolchain > 21) extensions.getByType<JavaPluginExtension>().disableAutoTargetJvm()

tasks.withType<JavaCompile>().configureEach {
    options.release = 21
}

ktlint {
    version = libs.findVersion("ktlintEngine").get().requiredVersion
}

detekt {
    buildUponDefaultConfig = true
    config.setFrom(rootProject.file("config/detekt.yml"))
}

tasks.withType<Jar>().configureEach {
    from(rootProject.file("LICENSE")) { into("META-INF") }
    manifest {
        attributes(
            "Implementation-Title" to project.name,
            "Implementation-Version" to project.version,
            "Implementation-Vendor" to "Roxandi",
        )
    }
}
